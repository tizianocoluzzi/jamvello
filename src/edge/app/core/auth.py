import re
from dataclasses import dataclass
from typing import Annotated

import firebase_admin
from fastapi import Depends, Request
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from firebase_admin import auth, exceptions
from google.auth.exceptions import GoogleAuthError

from app.core.errors import fail

bearer_scheme = HTTPBearer(
    auto_error=False,
    description="Firebase ID token; in dev mode use 'dev' (or 'dev-<id>' for multi-client tests)",
)
_DEV_TOKEN_RE = re.compile(r"^dev(?:-[a-z0-9_]{1,32})?$")


@dataclass(frozen=True)
class AuthUser:
    user_id: str
    firebase_uid: str
    username: str
    display_name: str
    avatar_url: str | None = None
    status: str | None = None
    token_expires_at: float | None = None


def _dev_user_for_token(token: str) -> AuthUser | None:
    """Resolve 'dev' or 'dev-<id>' into a generic local development user."""
    if not _DEV_TOKEN_RE.match(token):
        return None
    suffix = token[4:] if token.startswith("dev-") else "user"
    return AuthUser(
        user_id=f"u-{token}",
        firebase_uid=f"dev:{token}",
        username=token,
        display_name=f"Dev {suffix.capitalize()}",
    )


class FirebaseVerifier:
    def __init__(self, project_id: str):
        self.app = firebase_admin.initialize_app(
            options={"projectId": project_id},
            name=f"jamvello-edge-{id(self)}",
        )

    def verify(self, token: str) -> AuthUser:
        try:
            decoded = auth.verify_id_token(token, app=self.app, check_revoked=True)
        except (
            auth.InvalidIdTokenError,
            auth.RevokedIdTokenError,
            auth.UserDisabledError,
            auth.UserNotFoundError,
            ValueError,
        ):
            fail(401, "UNAUTHENTICATED", "Invalid or expired Firebase ID token")
        except (exceptions.FirebaseError, GoogleAuthError):
            fail(503, "AUTH_UNAVAILABLE", "Firebase verification is temporarily unavailable")

        uid = decoded["uid"]
        name = decoded.get("name") or uid
        exp = decoded.get("exp")
        return AuthUser(
            user_id=uid,
            firebase_uid=uid,
            username=uid,
            display_name=name,
            avatar_url=decoded.get("picture"),
            token_expires_at=float(exp) if isinstance(exp, (int, float)) else None,
        )

    def ready(self):
        try:
            self.app.credential.get_credential()
        except (GoogleAuthError, ValueError, OSError):
            fail(503, "AUTH_NOT_CONFIGURED", "Firebase application credentials are unavailable")

    def close(self):
        firebase_admin.delete_app(self.app)


def verify_raw_token(app, token: str | None) -> AuthUser:
    """Verify a raw Bearer token string (shared by REST dependencies and WebSocket handshakes)."""
    if not token:
        fail(401, "UNAUTHENTICATED", "A Bearer token is required")

    config = app.state.config
    if config.auth_mode == "dev":
        user = _dev_user_for_token(token)
        if user is None:
            fail(401, "UNAUTHENTICATED", "Invalid dev token; use 'dev' or 'dev-<id>'")
        return user

    verifier: FirebaseVerifier | None = app.state.verifier
    if verifier is None:
        fail(503, "AUTH_NOT_CONFIGURED", "Configure Firebase project and application credentials")
    return verifier.verify(token)


def extract_bearer_token(auth_header: str | None) -> str | None:
    if not auth_header:
        return None
    scheme, _, token = auth_header.partition(" ")
    if scheme.lower() != "bearer" or not token.strip():
        return None
    return token.strip()


def get_current_user(
    request: Request,
    credentials: Annotated[HTTPAuthorizationCredentials | None, Depends(bearer_scheme)],
) -> AuthUser:
    token = credentials.credentials if credentials else None
    return verify_raw_token(request.app, token)


CurrentUser = Annotated[AuthUser, Depends(get_current_user)]

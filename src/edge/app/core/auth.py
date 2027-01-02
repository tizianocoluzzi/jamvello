import re
from dataclasses import dataclass, field, replace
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
    discovery_enabled: bool = True
    profile_visibility: str = "PUBLIC"
    friend_ids: frozenset[str] = frozenset()
    raw_token: str = field(default="", repr=False)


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
        raw_token=token,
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
            raw_token=token,
        )

    def ready(self):
        try:
            self.app.credential.get_credential()
        except (GoogleAuthError, ValueError, OSError):
            fail(503, "AUTH_NOT_CONFIGURED", "Firebase application credentials are unavailable")

    def close(self):
        firebase_admin.delete_app(self.app)


def verify_raw_token(app, token: str | None) -> AuthUser:
    """Verify a raw Bearer token locally (dev mode or Firebase ID token)."""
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


async def resolve_authenticated_user(app, token: str | None) -> AuthUser:
    """Verify token locally, then hydrate authoritative profile/consent/friends from Cloud."""
    user = verify_raw_token(app, token)
    cloud = getattr(app.state, "cloud", None)
    if cloud is not None and cloud.enabled and token:
        resolved = await cloud.resolve_user(token)
        if resolved is not None:
            return replace(
                user,
                user_id=resolved.user_id,
                username=resolved.username,
                display_name=resolved.display_name,
                avatar_url=resolved.avatar_url,
                status=resolved.status,
                discovery_enabled=resolved.discovery_enabled,
                profile_visibility=resolved.profile_visibility,
                friend_ids=frozenset(resolved.friend_ids),
            )
    return user


def extract_bearer_token(auth_header: str | None) -> str | None:
    if not auth_header:
        return None
    scheme, _, token = auth_header.partition(" ")
    if scheme.lower() != "bearer" or not token.strip():
        return None
    return token.strip()


async def get_current_user(
    request: Request,
    credentials: Annotated[HTTPAuthorizationCredentials | None, Depends(bearer_scheme)],
) -> AuthUser:
    token = credentials.credentials if credentials else None
    return await resolve_authenticated_user(request.app, token)


CurrentUser = Annotated[AuthUser, Depends(get_current_user)]

from typing import Annotated

import firebase_admin
from fastapi import Depends, Request
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from firebase_admin import auth, exceptions
from google.auth.exceptions import GoogleAuthError

from app.errors import fail

bearer = HTTPBearer(
    auto_error=False, description="Firebase ID token; local dev tokens only in dev mode"
)
DEV_TOKENS = {f"dev-{name}": f"demo:{name}" for name in ("chrision", "tiziano", "aldo")}


class FirebaseVerifier:
    def __init__(self, project_id):
        self.app = firebase_admin.initialize_app(
            options={"projectId": project_id}, name=f"jamvello-{id(self)}"
        )

    def verify(self, token):
        try:
            return auth.verify_id_token(token, app=self.app, check_revoked=True)["uid"]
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

    def ready(self):
        try:
            self.app.credential.get_credential()
        except (GoogleAuthError, ValueError, OSError):
            fail(503, "AUTH_NOT_CONFIGURED", "Firebase application credentials are unavailable")

    def close(self):
        firebase_admin.delete_app(self.app)


def identity(
    request: Request, credentials: Annotated[HTTPAuthorizationCredentials | None, Depends(bearer)]
):
    if credentials is None:
        fail(401, "UNAUTHENTICATED", "A Bearer token is required")
    if request.app.state.config.auth_mode == "dev":
        uid = DEV_TOKENS.get(credentials.credentials)
        if uid is None:
            fail(401, "UNAUTHENTICATED", "Unknown local development token")
        return uid
    verifier = request.app.state.verifier
    if verifier is None:
        fail(503, "AUTH_NOT_CONFIGURED", "Configure Firebase project and application credentials")
    return verifier.verify(credentials.credentials)


Identity = Annotated[str, Depends(identity)]

from unittest.mock import Mock

import pytest
from firebase_admin import auth, exceptions
from google.auth.exceptions import DefaultCredentialsError
from pydantic import ValidationError

from app.auth import FirebaseVerifier
from app.config import Config
from app.errors import APIError


@pytest.fixture
def verifier():
    value = FirebaseVerifier("jamvello-test")
    yield value
    value.close()


def test_firebase_verifier_uses_admin_sdk_and_revocation_check(verifier, monkeypatch):
    verify = Mock(return_value={"uid": "verified-firebase-uid"})
    monkeypatch.setattr(auth, "verify_id_token", verify)
    assert verifier.verify("client-id-token") == "verified-firebase-uid"
    verify.assert_called_once_with("client-id-token", app=verifier.app, check_revoked=True)


@pytest.mark.parametrize(
    "error",
    [
        auth.InvalidIdTokenError("invalid"),
        auth.ExpiredIdTokenError("expired", None),
        auth.RevokedIdTokenError("revoked"),
        auth.UserDisabledError("disabled"),
        auth.UserNotFoundError("deleted"),
    ],
)
def test_identity_failures_return_401(verifier, monkeypatch, error):
    monkeypatch.setattr(auth, "verify_id_token", Mock(side_effect=error))
    with pytest.raises(APIError) as result:
        verifier.verify("invalid-token")
    assert result.value.status == 401


@pytest.mark.parametrize(
    "error",
    [
        DefaultCredentialsError("missing"),
        exceptions.UnavailableError("offline"),
        auth.CertificateFetchError("offline", None),
    ],
)
def test_auth_dependency_failures_return_503(verifier, monkeypatch, error):
    monkeypatch.setattr(auth, "verify_id_token", Mock(side_effect=error))
    with pytest.raises(APIError) as result:
        verifier.verify("client-token")
    assert result.value.status == 503


def test_missing_credentials_fail_readiness(verifier, monkeypatch):
    monkeypatch.setattr(
        verifier.app.credential,
        "get_credential",
        Mock(side_effect=DefaultCredentialsError("missing")),
    )
    with pytest.raises(APIError) as result:
        verifier.ready()
    assert result.value.status == 503


def test_emulator_cannot_change_normal_firebase_verification(monkeypatch):
    monkeypatch.setenv("FIREBASE_AUTH_EMULATOR_HOST", "localhost:9099")
    with pytest.raises(ValidationError):
        Config(_env_file=None, app_env="development", auth_mode="firebase")

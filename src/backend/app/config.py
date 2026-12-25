import os
from typing import Literal
from urllib.parse import urlparse

from pydantic import Field, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


class Config(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")

    app_env: Literal["development", "test", "production"] = "development"
    auth_mode: Literal["firebase", "dev"] = "firebase"
    database_url: str = "sqlite:///./jamvello.db"
    firebase_project_id: str | None = None
    redis_url: str | None = None
    redis_key_prefix: str = "jamvello:listening"
    listening_ttl_seconds: int = 75
    gcs_bucket: str | None = None
    gcs_signing_service_account: str | None = None
    playback_ttl_seconds: int = Field(default=600, ge=1, le=600)
    fallback_url: str | None = None
    edge_id: str | None = None
    edge_url: str | None = None
    edge_region: str | None = None
    cors_origins: list[str] = []

    @model_validator(mode="after")
    def validate_deployment(self):
        if self.app_env != "test" and os.getenv("FIREBASE_AUTH_EMULATOR_HOST"):
            raise ValueError("Firebase Auth emulator is allowed only in tests")
        if os.getenv("STORAGE_EMULATOR_HOST"):
            raise ValueError("Playback must use the real GCS endpoint")
        if self.listening_ttl_seconds < 1:
            raise ValueError("listening_ttl_seconds must be positive")
        if bool(self.edge_id) != bool(self.edge_url):
            raise ValueError("EDGE_ID and EDGE_URL must be configured together")
        for url in (self.edge_url, self.fallback_url):
            if url:
                parsed = urlparse(url)
                if (
                    parsed.scheme not in {"http", "https"}
                    or not parsed.hostname
                    or parsed.username
                    or parsed.password
                    or parsed.query
                    or parsed.fragment
                    or not parsed.path.endswith("/api/v1")
                ):
                    raise ValueError("Service URLs must be HTTP(S) API bases ending in /api/v1")
                if self.app_env == "production" and parsed.scheme != "https":
                    raise ValueError("Production service URLs require HTTPS")
        if self.app_env == "production":
            if self.auth_mode != "firebase" or not self.firebase_project_id:
                raise ValueError("Production requires Firebase authentication and project ID")
            if not self.database_url.startswith("postgresql+psycopg://") or not self.redis_url:
                raise ValueError("Production requires PostgreSQL and Redis")
        return self

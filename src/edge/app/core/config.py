from typing import Literal

from pydantic import Field, field_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


class EdgeConfig(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")

    app_env: Literal["development", "test", "production"] = "development"
    auth_mode: Literal["firebase", "dev"] = "dev"
    edge_id: str = "edge-01"
    edge_role: Literal["edge", "fallback"] = "edge"
    redis_url: str = "redis://localhost:6379/0"
    redis_key_prefix: str = "jamvello:edge"
    presence_ttl_seconds: int = Field(default=60, ge=5, le=600)
    ws_ping_interval_seconds: float = Field(default=20.0, gt=0.0, le=120.0)
    ws_pong_timeout_seconds: float = Field(default=10.0, gt=0.0, le=60.0)
    firebase_project_id: str | None = None

    # Cloud backend (src/backend) connection & recovery sync settings
    cloud_base_url: str | None = None
    cloud_sync_mode: Literal["off", "best_effort", "strict"] = "best_effort"
    cloud_checkpoint_mode: Literal["sync", "async"] = "async"
    cloud_service_token: str | None = None
    cloud_timeout_seconds: float = Field(default=3.0, gt=0.1, le=30.0)
    cloud_profile_ttl_seconds: int = Field(default=30, ge=1, le=300)
    cloud_catalog_ttl_seconds: int = Field(default=300, ge=5, le=3600)

    cors_origins: list[str] = []

    @field_validator("cloud_base_url", "cloud_service_token", "firebase_project_id", mode="before")
    @classmethod
    def _blank_to_none(cls, value):
        if isinstance(value, str) and not value.strip():
            return None
        return value

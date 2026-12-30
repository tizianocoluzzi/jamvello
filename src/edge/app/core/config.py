from typing import Literal

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class EdgeConfig(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")

    app_env: Literal["development", "test", "production"] = "development"
    auth_mode: Literal["firebase", "dev"] = "dev"
    edge_id: str = "edge-01"
    redis_url: str = "redis://localhost:6379/0"
    redis_key_prefix: str = "jamvello:edge"
    presence_ttl_seconds: int = Field(default=60, ge=5, le=600)
    ws_ping_interval_seconds: float = Field(default=20.0, gt=0.0, le=120.0)
    ws_pong_timeout_seconds: float = Field(default=10.0, gt=0.0, le=60.0)
    firebase_project_id: str | None = None
    cloud_base_url: str | None = None
    cors_origins: list[str] = []

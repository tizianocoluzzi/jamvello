from datetime import datetime
from typing import Annotated, Literal

from pydantic import BaseModel, ConfigDict, Field

from app.jams.schemas import JamSummary

DistanceBucket = Literal["UNDER_500M", "500M_TO_1KM", "1KM_TO_3KM"]


class StrictInput(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)


class PresenceInput(StrictInput):
    lat: Annotated[float, Field(ge=-90.0, le=90.0, allow_inf_nan=False)]
    lon: Annotated[float, Field(ge=-180.0, le=180.0, allow_inf_nan=False)]
    observed_at: datetime
    current_song_id: Annotated[str, Field(min_length=1, max_length=128)] | None = None


class PresenceResponse(BaseModel):
    expires_at: datetime


class PublicUser(BaseModel):
    user_id: str
    username: str
    display_name: str
    avatar_url: str | None
    status: str | None


class NearbyListener(BaseModel):
    user: PublicUser
    distance_bucket: DistanceBucket
    current_song_id: str | None


class NearbyJam(BaseModel):
    jam: JamSummary
    distance_bucket: DistanceBucket


class NearbyResponse(BaseModel):
    listeners: list[NearbyListener]
    jams: list[NearbyJam]
    radius_m: int

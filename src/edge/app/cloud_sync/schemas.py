from datetime import datetime
from typing import Literal

from pydantic import BaseModel

from app.jams.schemas import QueuePolicy, RoomSnapshot

ProfileVisibility = Literal["PRIVATE", "PUBLIC", "FRIENDS_ONLY"]
JamVisibility = Literal["PRIVATE", "NEARBY_PUBLIC", "FRIENDS_ONLY", "GLOBAL_PUBLIC"]


class CloudUserProfile(BaseModel):
    """Matches src/backend/app/schemas.py -> User."""

    user_id: str
    username: str
    display_name: str
    avatar_url: str | None = None
    status: str | None = None


class CloudUserSettings(BaseModel):
    """Matches src/backend/app/schemas.py -> Settings."""

    discovery_enabled: bool = False
    profile_visibility: ProfileVisibility = "PRIVATE"
    default_jam_visibility: JamVisibility = "PRIVATE"
    queue_policy: QueuePolicy = "HOST_ONLY"
    share_listening_with_friends: bool = False
    collect_listening_statistics: bool = False


class CloudFriendView(BaseModel):
    """Subset of src/backend/app/schemas.py -> FriendView needed by Edge ACLs."""

    profile: CloudUserProfile


class CloudFriendPage(BaseModel):
    items: list[CloudFriendView] = []
    next_cursor: str | None = None


class CloudMeResponse(BaseModel):
    """Matches src/backend/app/schemas.py -> Me (GET /api/v1/users/me)."""

    profile: CloudUserProfile
    settings: CloudUserSettings
    friends: CloudFriendPage = CloudFriendPage()


class CloudSong(BaseModel):
    """Matches src/backend/app/schemas.py -> Song (GET /api/v1/songs/{id})."""

    song_id: str
    title: str
    artist_id: str
    artist: str
    album_id: str | None = None
    album: str | None = None
    genres: list[str] = []
    duration_ms: int
    album_cover_url: str | None = None


class ResolvedCloudIdentity(BaseModel):
    """Cached Edge representation of a Cloud user's profile, consent, and friends."""

    user_id: str
    username: str
    display_name: str
    avatar_url: str | None = None
    status: str | None = None
    discovery_enabled: bool = False
    profile_visibility: ProfileVisibility = "PRIVATE"
    friend_ids: list[str] = []


class RoomRoute(BaseModel):
    """Matches src/backend/app/schemas.py -> RoomRoute."""

    jam_id: str
    service_url: str
    fallback_url: str
    epoch: int
    expires_at: datetime


class CheckpointResponse(BaseModel):
    """Response from Cloud PUT /internal/jams/{id}/checkpoint."""

    epoch: int
    version: int


class ClaimJamResponse(BaseModel):
    """Response from Cloud POST /internal/jams/{id}/claim for failover hydration."""

    route: RoomRoute
    snapshot: RoomSnapshot | None = None

from datetime import datetime
from typing import Annotated, Generic, Literal, TypeVar

from pydantic import BaseModel, ConfigDict, Field, model_validator

Visibility = Literal["PRIVATE", "PUBLIC", "FRIENDS_ONLY"]
JamVisibility = Literal["PRIVATE", "NEARBY_PUBLIC", "FRIENDS_ONLY", "GLOBAL_PUBLIC"]
QueuePolicy = Literal["HOST_ONLY", "PARTICIPANTS"]
FriendStatus = Literal["PENDING", "ACCEPTED", "DECLINED"]
Username = Annotated[str, Field(pattern=r"^[a-z0-9_]{3,30}$")]
Name = Annotated[str, Field(min_length=1, max_length=80)]
ID = Annotated[str, Field(min_length=1, max_length=128)]
T = TypeVar("T")


class DTO(BaseModel):
    model_config = ConfigDict(from_attributes=True)


class Input(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True, strict=True)


def patch_schema(schema):
    """Describe optional-but-nonnullable PATCH fields accurately for generated clients."""
    schema["minProperties"] = 1
    for name, field in schema.get("properties", {}).items():
        if name in {"avatar_key", "status", "description"}:
            continue
        choices = [choice for choice in field.get("anyOf", []) if choice.get("type") != "null"]
        if choices:
            field.pop("anyOf")
            field.pop("default", None)
            field.update(choices[0] if len(choices) == 1 else {"anyOf": choices})


class Partial(Input):
    model_config = ConfigDict(json_schema_extra=patch_schema)

    @model_validator(mode="after")
    def valid_patch(self):
        if not self.model_fields_set:
            raise ValueError("At least one editable field is required")
        nullable = {"avatar_key", "status", "description"}
        for field in self.model_fields_set - nullable:
            if getattr(self, field) is None:
                raise ValueError(f"{field} cannot be null")
        return self


class Page(DTO, Generic[T]):
    items: list[T]
    next_cursor: str | None


class Song(DTO):
    song_id: str
    title: str
    artist_id: str
    artist: str
    album_id: str | None
    album: str | None
    genres: list[str]
    duration_ms: int
    album_cover_url: str | None


class Artist(DTO):
    artist_id: str
    name: str
    image_url: str | None


class AlbumSummary(DTO):
    album_id: str
    title: str
    artist_id: str
    artist: str
    cover_url: str | None
    song_count: int


class AlbumDetail(DTO):
    album: AlbumSummary
    songs: list[Song]


class User(DTO):
    user_id: str
    username: str
    display_name: str
    avatar_url: str | None
    status: str | None


class Settings(DTO):
    discovery_enabled: bool
    profile_visibility: Visibility
    default_jam_visibility: JamVisibility
    queue_policy: QueuePolicy
    share_listening_with_friends: bool
    collect_listening_statistics: bool


class SettingsPatch(Partial):
    discovery_enabled: bool | None = None
    profile_visibility: Visibility | None = None
    default_jam_visibility: JamVisibility | None = None
    queue_policy: QueuePolicy | None = None
    share_listening_with_friends: bool | None = None
    collect_listening_statistics: bool | None = None


class ProfileCreate(Input):
    username: Username
    display_name: Name
    avatar_key: str | None = None
    status: Annotated[str, Field(max_length=200)] | None = None


class ProfilePatch(Partial):
    username: Username | None = None
    display_name: Name | None = None
    avatar_key: str | None = None
    status: Annotated[str, Field(max_length=200)] | None = None


class ListeningInput(Input):
    song_id: ID
    state: Literal["PLAYING", "PAUSED"]
    position_ms: Annotated[int, Field(ge=0, strict=True)]


class NowListening(DTO):
    song: Song
    state: Literal["PLAYING", "PAUSED"]
    position_ms: int
    updated_at: datetime


class UserStats(DTO):
    window_days: int
    listening_ms: int
    play_count: int
    unique_songs: int


class Friendship(DTO):
    friendship_id: str
    requester_id: str
    recipient_id: str
    status: FriendStatus
    updated_at: datetime


class FriendView(DTO):
    friendship: Friendship
    profile: User
    currently_listening: NowListening | None


class Me(DTO):
    profile: User
    settings: Settings
    currently_listening: NowListening | None
    statistics: UserStats | None
    friends: Page[FriendView]


class ProfileView(DTO):
    profile: User
    relationship: Literal["SELF", "FRIEND", "PENDING_INCOMING", "PENDING_OUTGOING", "NONE"]
    currently_listening: NowListening | None


class FriendRequest(Input):
    target_user_id: ID


class FriendDecision(Input):
    status: Literal["ACCEPTED", "DECLINED"]


class Playlist(DTO):
    playlist_id: str
    owner_id: str
    name: str
    description: str | None
    visibility: Visibility
    item_count: int
    updated_at: datetime


class PlaylistItem(DTO):
    item_id: str
    song: Song
    position: int


class PlaylistDetail(DTO):
    playlist: Playlist
    items: list[PlaylistItem]


class PlaylistCreate(Input):
    name: Name
    description: Annotated[str, Field(max_length=1000)] | None = None
    visibility: Visibility = "PRIVATE"


class PlaylistPatch(Partial):
    name: Name | None = None
    description: Annotated[str, Field(max_length=1000)] | None = None
    visibility: Visibility | None = None
    item_ids: Annotated[list[ID], Field(max_length=500)] | None = None


class AddSong(Input):
    song_id: ID


class EdgeDiscover(Input):
    region: Annotated[str, Field(min_length=1, max_length=80)] | None = None
    lat: Annotated[float, Field(ge=-90, le=90, allow_inf_nan=False)] | None = None
    lon: Annotated[float, Field(ge=-180, le=180, allow_inf_nan=False)] | None = None

    @model_validator(mode="after")
    def coordinates(self):
        if (self.lat is None) != (self.lon is None):
            raise ValueError("lat and lon must be supplied together")
        if self.region is not None and self.lat is not None:
            raise ValueError("Supply region or coordinates, not both")
        return self


class EdgeAssignment(DTO):
    edge_id: str | None
    edge_url: str | None
    fallback_url: str
    expires_at: datetime


class RoomRoute(DTO):
    jam_id: str
    service_url: str
    fallback_url: str
    epoch: int
    expires_at: datetime


class PlaybackGrant(DTO):
    song_id: str
    asset_version: str
    protocol: Literal["HTTPS_PROGRESSIVE"]
    source: Literal["EDGE", "CLOUD"]
    url: str
    fallback_url: str | None
    expires_at: datetime
    mime_type: Literal["audio/mp4"]
    codec: Literal["aac-lc"]
    content_length: int
    range_supported: bool

from datetime import datetime
from typing import Annotated, Any, Literal

from pydantic import BaseModel, ConfigDict, Field, field_validator

JamVisibility = Literal["PRIVATE", "NEARBY_PUBLIC", "FRIENDS_ONLY", "GLOBAL_PUBLIC"]
QueuePolicy = Literal["HOST_ONLY", "PARTICIPANTS"]
MemberRole = Literal["HOST", "PARTICIPANT"]
PlaybackMode = Literal["IDLE", "PLAYING", "PAUSED"]
ID = Annotated[str, Field(min_length=1, max_length=128)]


class StrictInput(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)


class JamSummary(BaseModel):
    jam_id: str
    name: str
    host_id: str
    visibility: JamVisibility
    participant_count: int
    current_song_id: str | None


class Member(BaseModel):
    user_id: str
    role: MemberRole


class QueueItem(BaseModel):
    item_id: str
    song_id: str
    added_by: str


class PlaybackState(BaseModel):
    song_id: str | None
    state: PlaybackMode
    position_ms: int
    updated_at: datetime


class RoomSnapshot(BaseModel):
    jam: JamSummary
    epoch: int
    version: int
    queue_policy: QueuePolicy
    members: list[Member]
    queue: list[QueueItem]
    playback: PlaybackState

    @field_validator("members", "queue", mode="before")
    @classmethod
    def _empty_lua_table_to_list(cls, value: Any) -> Any:
        # Redis Lua cjson encodes empty tables as `{}`; normalize to `[]`.
        return [] if value == {} else value


class JamCreate(StrictInput):
    name: Annotated[str, Field(min_length=1, max_length=80)]
    visibility: JamVisibility = "NEARBY_PUBLIC"
    queue_policy: QueuePolicy = "PARTICIPANTS"
    initial_song_ids: Annotated[list[ID], Field(max_length=100)] = []


class WSCommand(StrictInput):
    type: Literal["queue.add", "queue.remove"]
    op_id: ID
    epoch: Annotated[int, Field(ge=1)]
    version: Annotated[int, Field(ge=1)]
    payload: dict[str, Any]


class WSEvent(BaseModel):
    type: str
    op_id: str | None
    epoch: int
    version: int
    payload: dict[str, Any]

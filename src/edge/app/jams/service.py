import json
from datetime import UTC, datetime
from uuid import uuid4

from redis.exceptions import RedisError

from app.core.auth import AuthUser
from app.core.errors import fail
from app.core.redis_client import EdgeRedis
from app.jams.schemas import (
    JamCreate,
    JamSummary,
    Member,
    PlaybackState,
    QueueItem,
    RoomSnapshot,
    WSCommand,
    WSEvent,
)

# Atomic Redis Lua script: guarantees serialized, race-free queue edits,
# epoch/version fencing, server-side permission checks, and op_id deduplication.
_MUTATION_LUA = """
local state_key = KEYS[1]
local ops_key = KEYS[2]

local op_id = ARGV[1]
local expected_epoch = tonumber(ARGV[2])
local expected_version = tonumber(ARGV[3])
local cmd_type = ARGV[4]
local actor_id = ARGV[5]
local arg_value = ARGV[6]
local new_item_id = ARGV[7]

local raw = redis.call('GET', state_key)
if not raw then
    return cjson.encode({status = 'NOT_FOUND'})
end

local snap = cjson.decode(raw)

if redis.call('HEXISTS', ops_key, op_id) == 1 then
    return cjson.encode({status = 'DUPLICATE', snapshot = snap})
end

if snap.epoch ~= expected_epoch then
    return cjson.encode({status = 'EPOCH_CONFLICT', epoch = snap.epoch, version = snap.version})
end

if snap.version ~= expected_version then
    return cjson.encode({status = 'VERSION_CONFLICT', epoch = snap.epoch, version = snap.version})
end

local actor_role = nil
for _, m in ipairs(snap.members) do
    if m.user_id == actor_id then
        actor_role = m.role
        break
    end
end

if not actor_role then
    return cjson.encode({status = 'FORBIDDEN', epoch = snap.epoch, version = snap.version})
end

if actor_role ~= 'HOST' and snap.queue_policy ~= 'PARTICIPANTS' then
    return cjson.encode({status = 'FORBIDDEN', epoch = snap.epoch, version = snap.version})
end

if cmd_type == 'queue.add' then
    table.insert(snap.queue, {
        item_id = new_item_id,
        song_id = arg_value,
        added_by = actor_id,
    })
elseif cmd_type == 'queue.remove' then
    local removed = false
    for idx, item in ipairs(snap.queue) do
        if item.item_id == arg_value then
            table.remove(snap.queue, idx)
            removed = true
            break
        end
    end
    if not removed then
        return cjson.encode({status = 'ITEM_NOT_FOUND', epoch = snap.epoch, version = snap.version})
    end
else
    return cjson.encode({status = 'UNSUPPORTED', epoch = snap.epoch, version = snap.version})
end

snap.version = snap.version + 1
redis.call('SET', state_key, cjson.encode(snap))
redis.call('HSET', ops_key, op_id, snap.version)
redis.call('EXPIRE', ops_key, 600)

return cjson.encode({status = 'OK', snapshot = snap})
"""


def _now_utc() -> datetime:
    return datetime.now(UTC).replace(microsecond=0)


class JamService:
    """Minimal Redis-backed live Jam state and Pub/Sub coordinator."""

    def __init__(self, redis: EdgeRedis):
        self.redis = redis
        self._mutate_script = self.redis.client.register_script(_MUTATION_LUA)

    def _state_key(self, jam_id: str) -> str:
        return self.redis.key("jam", jam_id, "state")

    def _ops_key(self, jam_id: str) -> str:
        return self.redis.key("jam", jam_id, "ops")

    def events_channel(self, jam_id: str) -> str:
        return self.redis.key("jam", jam_id, "events")

    async def create_jam(self, user: AuthUser, body: JamCreate) -> RoomSnapshot:
        jam_id = f"jam-{uuid4().hex[:10]}"
        queue = [
            QueueItem(item_id=f"q-{uuid4().hex[:8]}", song_id=song_id, added_by=user.user_id)
            for song_id in body.initial_song_ids
        ]
        snapshot = RoomSnapshot(
            jam=JamSummary(
                jam_id=jam_id,
                name=body.name,
                host_id=user.user_id,
                visibility=body.visibility,
                participant_count=1,
                current_song_id=None,
            ),
            epoch=1,
            version=1,
            queue_policy=body.queue_policy,
            members=[Member(user_id=user.user_id, role="HOST")],
            queue=queue,
            playback=PlaybackState(
                song_id=None,
                state="IDLE",
                position_ms=0,
                updated_at=_now_utc(),
            ),
        )
        try:
            await self.redis.client.set(self._state_key(jam_id), snapshot.model_dump_json())
        except RedisError:
            fail(503, "JAM_STORE_UNAVAILABLE", "Edge Jam store is unavailable")
        return snapshot

    async def get_jam(self, jam_id: str) -> RoomSnapshot:
        try:
            raw = await self.redis.client.get(self._state_key(jam_id))
        except RedisError:
            fail(503, "JAM_STORE_UNAVAILABLE", "Edge Jam store is unavailable")
        if raw is None:
            fail(404, "NOT_FOUND", "Jam room not found")
        return RoomSnapshot.model_validate_json(raw)

    async def join_jam(self, jam_id: str, user: AuthUser) -> RoomSnapshot:
        snapshot = await self.get_jam(jam_id)
        if any(m.user_id == user.user_id for m in snapshot.members):
            return snapshot

        if snapshot.jam.visibility == "PRIVATE":
            fail(403, "FORBIDDEN", "Private Jam requires an explicit invite")

        snapshot.members.append(Member(user_id=user.user_id, role="PARTICIPANT"))
        snapshot.jam.participant_count = len(snapshot.members)
        snapshot.version += 1

        try:
            await self.redis.client.set(self._state_key(jam_id), snapshot.model_dump_json())
            event = WSEvent(
                type="room.updated",
                op_id=None,
                epoch=snapshot.epoch,
                version=snapshot.version,
                payload=snapshot.model_dump(mode="json"),
            )
            await self.redis.client.publish(self.events_channel(jam_id), event.model_dump_json())
        except RedisError:
            fail(503, "JAM_STORE_UNAVAILABLE", "Edge Jam store is unavailable")
        return snapshot

    async def apply_ws_command(
        self, jam_id: str, user: AuthUser, command: WSCommand, request_id: str
    ) -> tuple[str, WSEvent]:
        """Execute an atomic Jam mutation.

        Returns `(outcome, event)`:
          - `"BROADCAST"`: mutation committed & already published to Redis Pub/Sub.
          - `"DIRECT"`: duplicate or error event to be sent only to the requesting socket.
        """
        if command.type == "queue.add":
            arg_value = command.payload.get("song_id")
            if not isinstance(arg_value, str) or not arg_value.strip():
                snap = await self.get_jam(jam_id)
                return "DIRECT", self._error_event(
                    command.op_id,
                    snap.epoch,
                    snap.version,
                    "VALIDATION_ERROR",
                    "queue.add requires a non-empty string song_id",
                    request_id,
                )
        elif command.type == "queue.remove":
            arg_value = command.payload.get("item_id")
            if not isinstance(arg_value, str) or not arg_value.strip():
                snap = await self.get_jam(jam_id)
                return "DIRECT", self._error_event(
                    command.op_id,
                    snap.epoch,
                    snap.version,
                    "VALIDATION_ERROR",
                    "queue.remove requires a non-empty string item_id",
                    request_id,
                )
        else:
            snap = await self.get_jam(jam_id)
            return "DIRECT", self._error_event(
                command.op_id,
                snap.epoch,
                snap.version,
                "UNSUPPORTED_COMMAND",
                f"Unsupported command type: {command.type}",
                request_id,
            )

        new_item_id = f"q-{uuid4().hex[:8]}"
        try:
            raw_result = await self._mutate_script(
                keys=[self._state_key(jam_id), self._ops_key(jam_id)],
                args=[
                    command.op_id,
                    command.epoch,
                    command.version,
                    command.type,
                    user.user_id,
                    arg_value.strip(),
                    new_item_id,
                ],
            )
        except RedisError:
            fail(503, "JAM_STORE_UNAVAILABLE", "Edge Jam store is unavailable")

        result = json.loads(raw_result)
        status = result["status"]

        if status == "OK":
            snapshot = RoomSnapshot.model_validate(result["snapshot"])
            event = WSEvent(
                type="queue.updated",
                op_id=command.op_id,
                epoch=snapshot.epoch,
                version=snapshot.version,
                payload=snapshot.model_dump(mode="json"),
            )
            await self.redis.client.publish(self.events_channel(jam_id), event.model_dump_json())
            return "BROADCAST", event

        if status == "DUPLICATE":
            snapshot = RoomSnapshot.model_validate(result["snapshot"])
            event = WSEvent(
                type="queue.updated",
                op_id=command.op_id,
                epoch=snapshot.epoch,
                version=snapshot.version,
                payload=snapshot.model_dump(mode="json"),
            )
            return "DIRECT", event

        error_messages = {
            "NOT_FOUND": ("NOT_FOUND", "Jam room not found"),
            "EPOCH_CONFLICT": ("EPOCH_CONFLICT", "Stale room epoch; refresh route and reconnect"),
            "VERSION_CONFLICT": ("VERSION_CONFLICT", "Stale room version; resync before retrying"),
            "FORBIDDEN": ("FORBIDDEN", "Queue editing is not allowed"),
            "ITEM_NOT_FOUND": ("NOT_FOUND", "Queue item not found"),
        }
        code, message = error_messages.get(status, ("INTERNAL_ERROR", "Mutation failed"))
        return "DIRECT", self._error_event(
            command.op_id,
            result.get("epoch", command.epoch),
            result.get("version", command.version),
            code,
            message,
            request_id,
        )

    @staticmethod
    def _error_event(
        op_id: str | None,
        epoch: int,
        version: int,
        code: str,
        message: str,
        request_id: str,
    ) -> WSEvent:
        return WSEvent(
            type="error",
            op_id=op_id,
            epoch=epoch,
            version=version,
            payload={"error": {"code": code, "message": message, "request_id": request_id}},
        )

import asyncio
import json
from contextlib import suppress
from datetime import UTC, datetime
from uuid import uuid4

from redis.exceptions import RedisError

from app.cloud_sync.client import CloudSyncClient
from app.core.auth import AuthUser
from app.core.errors import fail
from app.core.redis_client import EdgeRedis
from app.jams.schemas import (
    JamCreate,
    JamPatch,
    JamSummary,
    Member,
    PlaybackState,
    QueueItem,
    RoomSnapshot,
    WSCommand,
    WSEvent,
)
from app.presence.service import NEARBY_MAX_RADIUS_M, PresenceService

_JOIN_LUA = """
local state_key = KEYS[1]
local user_id = ARGV[1]

local raw = redis.call('GET', state_key)
if not raw then
    return cjson.encode({status = 'NOT_FOUND'})
end

local snap = cjson.decode(raw)
for _, m in ipairs(snap.members) do
    if m.user_id == user_id then
        return cjson.encode({status = 'ALREADY_MEMBER', snapshot = snap})
    end
end

if snap.jam.visibility == 'PRIVATE' then
    return cjson.encode({status = 'FORBIDDEN'})
end

table.insert(snap.members, {user_id = user_id, role = 'PARTICIPANT'})
snap.jam.participant_count = #snap.members
snap.version = snap.version + 1
redis.call('SET', state_key, cjson.encode(snap))
return cjson.encode({status = 'OK', snapshot = snap})
"""

_LEAVE_LUA = """
local state_key = KEYS[1]
local user_id = ARGV[1]

local raw = redis.call('GET', state_key)
if not raw then
    return cjson.encode({status = 'NOT_FOUND'})
end

local snap = cjson.decode(raw)
local idx_found = nil
local role_found = nil
for idx, m in ipairs(snap.members) do
    if m.user_id == user_id then
        idx_found = idx
        role_found = m.role
        break
    end
end

if not idx_found then
    return cjson.encode({status = 'FORBIDDEN'})
end
if role_found == 'HOST' then
    return cjson.encode({status = 'HOST_MUST_END_ROOM'})
end

table.remove(snap.members, idx_found)
snap.jam.participant_count = #snap.members
snap.version = snap.version + 1
redis.call('SET', state_key, cjson.encode(snap))
return cjson.encode({status = 'OK', snapshot = snap})
"""

_PATCH_LUA = """
local state_key = KEYS[1]
local actor_id = ARGV[1]
local expected_version = tonumber(ARGV[2])
local patch = cjson.decode(ARGV[3])

local raw = redis.call('GET', state_key)
if not raw then
    return cjson.encode({status = 'NOT_FOUND'})
end

local snap = cjson.decode(raw)
if snap.jam.host_id ~= actor_id then
    return cjson.encode({status = 'FORBIDDEN'})
end
if snap.version ~= expected_version then
    return cjson.encode({status = 'VERSION_CONFLICT', version = snap.version})
end

local prev_visibility = snap.jam.visibility
if patch.name ~= nil then
    snap.jam.name = patch.name
end
if patch.visibility ~= nil then
    snap.jam.visibility = patch.visibility
end
if patch.queue_policy ~= nil then
    snap.queue_policy = patch.queue_policy
end

snap.version = snap.version + 1
redis.call('SET', state_key, cjson.encode(snap))
return cjson.encode({
    status = 'OK',
    prev_visibility = prev_visibility,
    snapshot = snap,
})
"""

# Atomic Redis Lua script for all live WebSocket commands:
# guarantees serialized edits, epoch/version fencing, ACL enforcement, and op_id deduplication.
_MUTATION_LUA = """
local state_key = KEYS[1]
local ops_key = KEYS[2]

local op_id = ARGV[1]
local expected_epoch = tonumber(ARGV[2])
local expected_version = tonumber(ARGV[3])
local cmd_type = ARGV[4]
local actor_id = ARGV[5]
local payload = cjson.decode(ARGV[6])
local new_item_id = ARGV[7]
local now_iso = ARGV[8]

local raw = redis.call('GET', state_key)
if not raw then
    return cjson.encode({status = 'NOT_FOUND'})
end

local snap = cjson.decode(raw)

local dup_event_type = redis.call('HGET', ops_key, op_id)
if dup_event_type then
    return cjson.encode({status = 'DUPLICATE', event_type = dup_event_type, snapshot = snap})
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

local is_queue_cmd = string.sub(cmd_type, 1, 6) == 'queue.'
local is_playback_cmd = string.sub(cmd_type, 1, 9) == 'playback.'

if is_queue_cmd and actor_role ~= 'HOST' and snap.queue_policy ~= 'PARTICIPANTS' then
    return cjson.encode({status = 'FORBIDDEN', epoch = snap.epoch, version = snap.version})
end

if is_playback_cmd and actor_role ~= 'HOST' then
    return cjson.encode({status = 'FORBIDDEN', epoch = snap.epoch, version = snap.version})
end

local event_type = 'queue.updated'

if cmd_type == 'queue.add' then
    table.insert(snap.queue, {
        item_id = new_item_id,
        song_id = payload.song_id,
        added_by = actor_id,
    })

elseif cmd_type == 'queue.remove' then
    local removed = false
    for idx, item in ipairs(snap.queue) do
        if item.item_id == payload.item_id then
            table.remove(snap.queue, idx)
            removed = true
            break
        end
    end
    if not removed then
        return cjson.encode({status = 'ITEM_NOT_FOUND', epoch = snap.epoch, version = snap.version})
    end

elseif cmd_type == 'queue.reorder' then
    local new_ids = payload.item_ids
    if #new_ids ~= #snap.queue then
        return cjson.encode({status = 'INVALID_ORDER', epoch = snap.epoch, version = snap.version})
    end
    local by_id = {}
    for _, item in ipairs(snap.queue) do
        by_id[item.item_id] = item
    end
    local seen = {}
    local reordered = {}
    for _, id in ipairs(new_ids) do
        if seen[id] or not by_id[id] then
            return cjson.encode({
                status = 'INVALID_ORDER',
                epoch = snap.epoch,
                version = snap.version,
            })
        end
        seen[id] = true
        table.insert(reordered, by_id[id])
    end
    snap.queue = reordered

elseif cmd_type == 'playback.play' then
    event_type = 'playback.updated'
    local target_id = payload.item_id
    if target_id ~= nil and target_id ~= cjson.null then
        local found = nil
        for _, item in ipairs(snap.queue) do
            if item.item_id == target_id then
                found = item
                break
            end
        end
        if not found then
            return cjson.encode({
                status = 'ITEM_NOT_FOUND',
                epoch = snap.epoch,
                version = snap.version,
            })
        end
        snap.playback.song_id = found.song_id
        snap.jam.current_song_id = found.song_id
        snap.playback.state = 'PLAYING'
        snap.playback.position_ms = 0
        snap.playback.updated_at = now_iso
    else
        local has_current = snap.playback.song_id ~= nil and snap.playback.song_id ~= cjson.null
        if has_current then
            snap.playback.state = 'PLAYING'
            snap.playback.updated_at = now_iso
        elseif #snap.queue > 0 then
            snap.playback.song_id = snap.queue[1].song_id
            snap.jam.current_song_id = snap.queue[1].song_id
            snap.playback.state = 'PLAYING'
            snap.playback.position_ms = 0
            snap.playback.updated_at = now_iso
        else
            return cjson.encode({
                status = 'QUEUE_EMPTY',
                epoch = snap.epoch,
                version = snap.version,
            })
        end
    end

elseif cmd_type == 'playback.pause' then
    event_type = 'playback.updated'
    if snap.playback.song_id == nil or snap.playback.song_id == cjson.null then
        return cjson.encode({status = 'INVALID_STATE', epoch = snap.epoch, version = snap.version})
    end
    snap.playback.state = 'PAUSED'
    snap.playback.updated_at = now_iso

elseif cmd_type == 'playback.next' then
    event_type = 'playback.updated'
    local cur = snap.playback.song_id
    local has_cur = cur ~= nil and cur ~= cjson.null
    local cur_idx = nil
    if has_cur then
        for idx, item in ipairs(snap.queue) do
            if item.song_id == cur then
                cur_idx = idx
                break
            end
        end
    end

    if cur_idx and cur_idx < #snap.queue then
        local nxt = snap.queue[cur_idx + 1]
        snap.playback.song_id = nxt.song_id
        snap.jam.current_song_id = nxt.song_id
        snap.playback.state = 'PLAYING'
        snap.playback.position_ms = 0
    elseif (not has_cur) and #snap.queue > 0 then
        local first = snap.queue[1]
        snap.playback.song_id = first.song_id
        snap.jam.current_song_id = first.song_id
        snap.playback.state = 'PLAYING'
        snap.playback.position_ms = 0
    else
        snap.playback.song_id = cjson.null
        snap.jam.current_song_id = cjson.null
        snap.playback.state = 'IDLE'
        snap.playback.position_ms = 0
    end
    snap.playback.updated_at = now_iso

elseif cmd_type == 'playback.seek' then
    event_type = 'playback.updated'
    if snap.playback.song_id == nil or snap.playback.song_id == cjson.null then
        return cjson.encode({status = 'INVALID_STATE', epoch = snap.epoch, version = snap.version})
    end
    snap.playback.position_ms = payload.position_ms
    snap.playback.updated_at = now_iso

else
    return cjson.encode({status = 'UNSUPPORTED', epoch = snap.epoch, version = snap.version})
end

snap.version = snap.version + 1
redis.call('SET', state_key, cjson.encode(snap))
redis.call('HSET', ops_key, op_id, event_type)
redis.call('EXPIRE', ops_key, 600)

return cjson.encode({status = 'OK', event_type = event_type, snapshot = snap})
"""


def _now_utc() -> datetime:
    return datetime.now(UTC).replace(microsecond=0)


def _now_iso() -> str:
    return _now_utc().isoformat().replace("+00:00", "Z")


class JamService:
    """Redis-backed live Jam room lifecycle, ACLs, atomic Lua mutations, and Cloud sync."""

    def __init__(
        self,
        redis: EdgeRedis,
        presence: PresenceService,
        cloud: CloudSyncClient | None = None,
    ):
        self.redis = redis
        self.presence = presence
        self.cloud = cloud
        self._bg_tasks: set[asyncio.Task] = set()
        self._join_script = self.redis.client.register_script(_JOIN_LUA)
        self._leave_script = self.redis.client.register_script(_LEAVE_LUA)
        self._patch_script = self.redis.client.register_script(_PATCH_LUA)
        self._mutate_script = self.redis.client.register_script(_MUTATION_LUA)

    def _state_key(self, jam_id: str) -> str:
        return self.redis.key("jam", jam_id, "state")

    def _ops_key(self, jam_id: str) -> str:
        return self.redis.key("jam", jam_id, "ops")

    def events_channel(self, jam_id: str) -> str:
        return self.redis.key("jam", jam_id, "events")

    async def close(self) -> None:
        """Drain or cancel any in-flight asynchronous Cloud checkpoint tasks on shutdown."""
        if not self._bg_tasks:
            return
        tasks = list(self._bg_tasks)
        for task in tasks:
            task.cancel()
        with suppress(asyncio.CancelledError):
            await asyncio.gather(*tasks, return_exceptions=True)

    async def create_jam(self, user: AuthUser, body: JamCreate) -> RoomSnapshot:
        host_coords: tuple[float, float] | None = None
        if body.visibility == "NEARBY_PUBLIC":
            host_coords = await self.presence.get_fresh_coords(user.user_id)
            if host_coords is None:
                fail(
                    409,
                    "LOCATION_REQUIRED",
                    "Send PUT /api/v1/presence/me before creating a NEARBY_PUBLIC Jam",
                )

        if self.cloud and self.cloud.enabled and body.initial_song_ids:
            for song_id in body.initial_song_ids:
                song_status, _ = await self.cloud.get_song(song_id, user.raw_token)
                if song_status == "NOT_FOUND":
                    fail(404, "NOT_FOUND", f"Song {song_id} not found in Cloud catalog")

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

        if self.cloud and self.cloud.enabled:
            route = await self.cloud.register_jam(snapshot)
            if route is not None:
                snapshot.epoch = route.epoch

        try:
            await self.redis.client.set(self._state_key(jam_id), snapshot.model_dump_json())
        except RedisError:
            fail(503, "JAM_STORE_UNAVAILABLE", "Edge Jam store is unavailable")

        if host_coords is not None:
            await self.presence.index_jam(jam_id, host_coords[0], host_coords[1])

        return snapshot

    async def get_jam(self, jam_id: str, viewer: AuthUser | None = None) -> RoomSnapshot:
        try:
            raw = await self.redis.client.get(self._state_key(jam_id))
        except RedisError:
            fail(503, "JAM_STORE_UNAVAILABLE", "Edge Jam store is unavailable")

        snapshot: RoomSnapshot | None = RoomSnapshot.model_validate_json(raw) if raw else None

        # Cloud Fallback recovery: when running as EDGE_ROLE=fallback and a room is not yet
        # in local Redis, claim ownership from Cloud (bumping epoch) and hydrate local state.
        if snapshot is None and self.cloud and self.cloud.should_claim_on_miss:
            claimed = await self.cloud.claim_jam(jam_id)
            if claimed is not None and claimed.snapshot is not None:
                snapshot = claimed.snapshot
                snapshot.epoch = claimed.route.epoch
                try:
                    await self.redis.client.set(
                        self._state_key(jam_id), snapshot.model_dump_json()
                    )
                except RedisError:
                    fail(503, "JAM_STORE_UNAVAILABLE", "Edge Jam store is unavailable")

        if snapshot is None:
            fail(404, "NOT_FOUND", "Jam room not found")

        if viewer is not None:
            is_member = any(m.user_id == viewer.user_id for m in snapshot.members)
            if not is_member and snapshot.jam.visibility == "PRIVATE":
                fail(404, "NOT_FOUND", "Jam room not found")
            if (
                not is_member
                and snapshot.jam.visibility == "FRIENDS_ONLY"
                and self.cloud
                and self.cloud.enabled
                and snapshot.jam.host_id not in viewer.friend_ids
            ):
                fail(404, "NOT_FOUND", "Jam room not found")
        return snapshot

    async def patch_jam(self, jam_id: str, user: AuthUser, body: JamPatch) -> RoomSnapshot:
        patch_data = body.model_dump(exclude_unset=True, exclude={"expected_version"})
        host_coords: tuple[float, float] | None = None
        if patch_data.get("visibility") == "NEARBY_PUBLIC":
            host_coords = await self.presence.get_fresh_coords(user.user_id)
            if host_coords is None:
                fail(
                    409,
                    "LOCATION_REQUIRED",
                    "Send PUT /api/v1/presence/me before switching Jam to NEARBY_PUBLIC",
                )

        try:
            raw_result = await self._patch_script(
                keys=[self._state_key(jam_id)],
                args=[user.user_id, body.expected_version, json.dumps(patch_data)],
            )
        except RedisError:
            fail(503, "JAM_STORE_UNAVAILABLE", "Edge Jam store is unavailable")

        result = json.loads(raw_result)
        status = result["status"]
        if status == "NOT_FOUND":
            fail(404, "NOT_FOUND", "Jam room not found")
        if status == "FORBIDDEN":
            fail(403, "FORBIDDEN", "Only the Jam host can update room settings")
        if status == "VERSION_CONFLICT":
            fail(
                409,
                "VERSION_CONFLICT",
                f"Stale expected_version; current version is {result['version']}",
            )

        snapshot = RoomSnapshot.model_validate(result["snapshot"])
        if snapshot.jam.visibility == "NEARBY_PUBLIC" and host_coords is not None:
            await self.presence.index_jam(jam_id, host_coords[0], host_coords[1])
        elif result.get("prev_visibility") == "NEARBY_PUBLIC" and (
            snapshot.jam.visibility != "NEARBY_PUBLIC"
        ):
            await self.presence.remove_jam(jam_id)

        fenced = await self._sync_checkpoint(snapshot)
        if fenced:
            fail(409, "EPOCH_CONFLICT", "Room ownership moved to another service; refresh route")

        await self._publish_event(jam_id, "room.updated", snapshot)
        return snapshot

    async def join_jam(self, jam_id: str, user: AuthUser) -> RoomSnapshot:
        current = await self.get_jam(jam_id)
        if any(m.user_id == user.user_id for m in current.members):
            return current

        if current.jam.visibility == "PRIVATE":
            fail(403, "FORBIDDEN", "Private Jam requires an explicit invite")

        if (
            current.jam.visibility == "FRIENDS_ONLY"
            and self.cloud
            and self.cloud.enabled
            and current.jam.host_id not in user.friend_ids
        ):
            fail(403, "FORBIDDEN", "Only accepted friends of the host can join this Jam")

        if current.jam.visibility == "NEARBY_PUBLIC":
            user_coords = await self.presence.get_fresh_coords(user.user_id)
            if user_coords is None:
                fail(
                    409,
                    "LOCATION_REQUIRED",
                    "Send PUT /api/v1/presence/me before joining a NEARBY_PUBLIC Jam",
                )
            distance_m = await self.presence.jam_distance_m(user.user_id, jam_id)
            if distance_m is not None and distance_m > NEARBY_MAX_RADIUS_M:
                fail(403, "OUT_OF_RANGE", "You must be within 3 km to join this nearby Jam")

        try:
            raw_result = await self._join_script(
                keys=[self._state_key(jam_id)],
                args=[user.user_id],
            )
        except RedisError:
            fail(503, "JAM_STORE_UNAVAILABLE", "Edge Jam store is unavailable")

        result = json.loads(raw_result)
        status = result["status"]
        if status == "NOT_FOUND":
            fail(404, "NOT_FOUND", "Jam room not found")
        if status == "FORBIDDEN":
            fail(403, "FORBIDDEN", "Private Jam requires an explicit invite")

        snapshot = RoomSnapshot.model_validate(result["snapshot"])
        if status == "OK":
            fenced = await self._sync_checkpoint(snapshot)
            if fenced:
                fail(
                    409,
                    "EPOCH_CONFLICT",
                    "Room ownership moved to another service; refresh route",
                )
            await self._publish_event(jam_id, "room.updated", snapshot)
        return snapshot

    async def leave_jam(self, jam_id: str, user: AuthUser) -> None:
        try:
            raw_result = await self._leave_script(
                keys=[self._state_key(jam_id)],
                args=[user.user_id],
            )
        except RedisError:
            fail(503, "JAM_STORE_UNAVAILABLE", "Edge Jam store is unavailable")

        result = json.loads(raw_result)
        status = result["status"]
        if status == "NOT_FOUND":
            fail(404, "NOT_FOUND", "Jam room not found")
        if status == "FORBIDDEN":
            fail(403, "FORBIDDEN", "You are not a member of this Jam")
        if status == "HOST_MUST_END_ROOM":
            fail(409, "HOST_MUST_END_ROOM", "Host must end the Jam with DELETE /api/v1/jams/{id}")

        snapshot = RoomSnapshot.model_validate(result["snapshot"])
        fenced = await self._sync_checkpoint(snapshot)
        if fenced:
            fail(409, "EPOCH_CONFLICT", "Room ownership moved to another service; refresh route")
        await self._publish_event(jam_id, "room.updated", snapshot)

    async def delete_jam(self, jam_id: str, user: AuthUser) -> None:
        snapshot = await self.get_jam(jam_id)
        if snapshot.jam.host_id != user.user_id:
            fail(403, "FORBIDDEN", "Only the Jam host can end this room")

        closed_event = WSEvent(
            type="room.closed",
            op_id=None,
            epoch=snapshot.epoch,
            version=snapshot.version,
            payload={"jam_id": jam_id},
        )
        try:
            pipe = self.redis.client.pipeline()
            pipe.delete(self._state_key(jam_id), self._ops_key(jam_id))
            pipe.publish(self.events_channel(jam_id), closed_event.model_dump_json())
            await pipe.execute()
        except RedisError:
            fail(503, "JAM_STORE_UNAVAILABLE", "Edge Jam store is unavailable")

        await self.presence.remove_jam(jam_id)

    async def _evict_stale_room(self, jam_id: str, epoch: int, version: int) -> None:
        """Zombie Edge fencing: drop local state and force stray WS clients to re-route."""
        fencing_event = self.build_error_event(
            None,
            epoch,
            version,
            "EPOCH_CONFLICT",
            "Room ownership transferred to another service; refresh route and reconnect",
            "fencing",
        )
        try:
            pipe = self.redis.client.pipeline()
            pipe.delete(self._state_key(jam_id), self._ops_key(jam_id))
            pipe.publish(self.events_channel(jam_id), fencing_event.model_dump_json())
            await pipe.execute()
        except RedisError:
            pass
        await self.presence.remove_jam(jam_id)

    async def _checkpoint_and_fence(self, snapshot: RoomSnapshot) -> bool:
        """Send a Cloud checkpoint and evict local room if Cloud returns 409 EPOCH_CONFLICT."""
        if not self.cloud or not self.cloud.enabled:
            return False
        result = await self.cloud.checkpoint_jam(snapshot)
        if result.status == "EPOCH_CONFLICT":
            await self._evict_stale_room(snapshot.jam.jam_id, snapshot.epoch, snapshot.version)
            return True
        if result.status == "UNAVAILABLE" and self.cloud.strict:
            fail(503, "CLOUD_CHECKPOINT_UNAVAILABLE", "Cloud checkpoint failed in strict mode")
        return False

    async def _sync_checkpoint(self, snapshot: RoomSnapshot) -> bool:
        """Dispatch Cloud checkpoint either synchronously or as a tracked background task."""
        if not self.cloud or not self.cloud.enabled:
            return False
        if self.cloud.strict or self.cloud.config.cloud_checkpoint_mode == "sync":
            return await self._checkpoint_and_fence(snapshot)

        task = asyncio.create_task(self._checkpoint_and_fence(snapshot))
        self._bg_tasks.add(task)
        task.add_done_callback(self._bg_tasks.discard)
        return False

    async def _publish_event(self, jam_id: str, event_type: str, snapshot: RoomSnapshot) -> None:
        event = WSEvent(
            type=event_type,
            op_id=None,
            epoch=snapshot.epoch,
            version=snapshot.version,
            payload=snapshot.model_dump(mode="json"),
        )
        try:
            await self.redis.client.publish(self.events_channel(jam_id), event.model_dump_json())
        except RedisError:
            fail(503, "JAM_STORE_UNAVAILABLE", "Edge Jam store is unavailable")

    @staticmethod
    def _validate_ws_payload(command: WSCommand) -> tuple[dict | None, str | None]:
        """Validate command-specific payload fields before invoking Redis Lua."""
        p = command.payload
        if command.type == "queue.add":
            song_id = p.get("song_id")
            if not isinstance(song_id, str) or not song_id.strip():
                return None, "queue.add requires a non-empty string song_id"
            return {"song_id": song_id.strip()}, None

        if command.type == "queue.remove":
            item_id = p.get("item_id")
            if not isinstance(item_id, str) or not item_id.strip():
                return None, "queue.remove requires a non-empty string item_id"
            return {"item_id": item_id.strip()}, None

        if command.type == "queue.reorder":
            item_ids = p.get("item_ids")
            if not isinstance(item_ids, list) or not all(
                isinstance(i, str) and i.strip() for i in item_ids
            ):
                return None, "queue.reorder requires item_ids as a list of non-empty strings"
            return {"item_ids": [i.strip() for i in item_ids]}, None

        if command.type == "playback.play":
            item_id = p.get("item_id")
            if item_id is not None and (not isinstance(item_id, str) or not item_id.strip()):
                return None, "playback.play item_id must be a non-empty string when provided"
            return {"item_id": item_id.strip() if isinstance(item_id, str) else None}, None

        if command.type in ("playback.pause", "playback.next"):
            return {}, None

        if command.type == "playback.seek":
            pos = p.get("position_ms")
            if isinstance(pos, bool) or not isinstance(pos, int) or pos < 0:
                return None, "playback.seek requires a non-negative integer position_ms"
            return {"position_ms": pos}, None

        return None, f"Unsupported command type: {command.type}"

    async def apply_ws_command(
        self, jam_id: str, user: AuthUser, command: WSCommand, request_id: str
    ) -> tuple[str, WSEvent]:
        """Execute an atomic Jam mutation via Redis Lua, with Cloud catalog & checkpoint sync.

        Returns `(outcome, event)`:
          - `"BROADCAST"`: mutation committed & already published to Redis Pub/Sub.
          - `"DIRECT"`: duplicate or error event to be sent only to the requesting socket.
        """
        clean_payload, err_msg = self._validate_ws_payload(command)
        if err_msg is not None:
            snap = await self.get_jam(jam_id)
            return "DIRECT", self.build_error_event(
                command.op_id,
                snap.epoch,
                snap.version,
                "VALIDATION_ERROR",
                err_msg,
                request_id,
            )

        # Optional Cloud catalog validation (song existence & seek duration bounds)
        if self.cloud and self.cloud.enabled:
            if command.type == "queue.add":
                song_status, _ = await self.cloud.get_song(
                    clean_payload["song_id"], user.raw_token
                )
                if song_status == "NOT_FOUND":
                    snap = await self.get_jam(jam_id)
                    return "DIRECT", self.build_error_event(
                        command.op_id,
                        snap.epoch,
                        snap.version,
                        "NOT_FOUND",
                        "Song not found in Cloud catalog",
                        request_id,
                    )
            elif command.type == "playback.seek":
                snap = await self.get_jam(jam_id)
                if snap.playback.song_id is not None:
                    song_status, song = await self.cloud.get_song(
                        snap.playback.song_id, user.raw_token
                    )
                    if (
                        song_status == "FOUND"
                        and song is not None
                        and clean_payload["position_ms"] > song.duration_ms
                    ):
                        return "DIRECT", self.build_error_event(
                            command.op_id,
                            snap.epoch,
                            snap.version,
                            "INVALID_POSITION",
                            "position_ms exceeds the song duration",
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
                    json.dumps(clean_payload),
                    new_item_id,
                    _now_iso(),
                ],
            )
        except RedisError:
            fail(503, "JAM_STORE_UNAVAILABLE", "Edge Jam store is unavailable")

        result = json.loads(raw_result)
        status = result["status"]

        if status == "OK":
            snapshot = RoomSnapshot.model_validate(result["snapshot"])
            fenced = await self._sync_checkpoint(snapshot)
            if fenced:
                return "DIRECT", self.build_error_event(
                    command.op_id,
                    snapshot.epoch,
                    snapshot.version,
                    "EPOCH_CONFLICT",
                    "Room ownership transferred to another service; refresh route and reconnect",
                    request_id,
                )

            event = WSEvent(
                type=result["event_type"],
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
                type=result.get("event_type", "queue.updated"),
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
            "FORBIDDEN": ("FORBIDDEN", "Operation is not permitted for your role or room policy"),
            "ITEM_NOT_FOUND": ("NOT_FOUND", "Queue item not found"),
            "INVALID_ORDER": ("INVALID_ORDER", "item_ids must contain every queue item once"),
            "QUEUE_EMPTY": ("QUEUE_EMPTY", "Cannot start playback on an empty queue"),
            "INVALID_STATE": ("INVALID_STATE", "No active track selected for playback"),
        }
        code, message = error_messages.get(status, ("INTERNAL_ERROR", "Mutation failed"))
        return "DIRECT", self.build_error_event(
            command.op_id,
            result.get("epoch", command.epoch),
            result.get("version", command.version),
            code,
            message,
            request_id,
        )

    @staticmethod
    def build_error_event(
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

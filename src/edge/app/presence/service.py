import json
import math
from datetime import UTC, datetime, timedelta

from redis.exceptions import RedisError

from app.core.auth import AuthUser
from app.core.errors import fail
from app.core.redis_client import EdgeRedis
from app.jams.schemas import RoomSnapshot
from app.presence.schemas import (
    DistanceBucket,
    NearbyJam,
    NearbyListener,
    NearbyResponse,
    PresenceInput,
    PresenceResponse,
    PublicUser,
)

NEARBY_MAX_RADIUS_M = 3000.0


def to_distance_bucket(distance_m: float) -> DistanceBucket:
    if distance_m < 500.0:
        return "UNDER_500M"
    if distance_m < 1000.0:
        return "500M_TO_1KM"
    return "1KM_TO_3KM"


def haversine_m(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    """Great-circle distance in meters between two WGS84 coordinates."""
    r = 6_371_000.0
    phi1, phi2 = math.radians(lat1), math.radians(lat2)
    dphi = math.radians(lat2 - lat1)
    dlambda = math.radians(lon2 - lon1)
    a = math.sin(dphi / 2) ** 2 + math.cos(phi1) * math.cos(phi2) * math.sin(dlambda / 2) ** 2
    return 2 * r * math.atan2(math.sqrt(a), math.sqrt(1 - a))


class PresenceService:
    """Consented ephemeral GPS presence & nearby Jam index backed by Redis GEO."""

    def __init__(self, redis: EdgeRedis, ttl_seconds: int):
        self.redis = redis
        self.ttl_seconds = ttl_seconds

    @property
    def _geo_key(self) -> str:
        return self.redis.key("presence", "geo")

    @property
    def _jams_geo_key(self) -> str:
        return self.redis.key("presence", "jams", "geo")

    @property
    def _exp_key(self) -> str:
        return self.redis.key("presence", "exp")

    def _meta_key(self, user_id: str) -> str:
        return self.redis.key("presence", "meta", user_id)

    async def put_presence(self, user: AuthUser, body: PresenceInput) -> PresenceResponse:
        if not user.discovery_enabled:
            fail(
                403,
                "DISCOVERY_DISABLED",
                "Enable discovery in Cloud settings before sending location",
            )

        now = datetime.now(UTC)
        expires_at = (now + timedelta(seconds=self.ttl_seconds)).replace(microsecond=0)
        metadata = {
            "user": {
                "user_id": user.user_id,
                "username": user.username,
                "display_name": user.display_name,
                "avatar_url": user.avatar_url,
                "status": user.status,
            },
            "profile_visibility": user.profile_visibility,
            "current_song_id": body.current_song_id,
            "observed_at": body.observed_at.astimezone(UTC).isoformat().replace("+00:00", "Z"),
        }
        try:
            pipe = self.redis.client.pipeline()
            pipe.geoadd(self._geo_key, (body.lon, body.lat, user.user_id))
            pipe.set(self._meta_key(user.user_id), json.dumps(metadata), ex=self.ttl_seconds)
            pipe.zadd(self._exp_key, {user.user_id: expires_at.timestamp()})
            await pipe.execute()
        except RedisError:
            fail(503, "PRESENCE_UNAVAILABLE", "Edge presence store is unavailable")

        return PresenceResponse(expires_at=expires_at)

    async def delete_presence(self, user_id: str) -> None:
        try:
            pipe = self.redis.client.pipeline()
            pipe.zrem(self._geo_key, user_id)
            pipe.zrem(self._exp_key, user_id)
            pipe.delete(self._meta_key(user_id))
            await pipe.execute()
        except RedisError:
            fail(503, "PRESENCE_UNAVAILABLE", "Edge presence store is unavailable")

    async def get_fresh_coords(self, user_id: str) -> tuple[float, float] | None:
        """Return `(lon, lat)` if the user has a non-expired presence heartbeat."""
        try:
            own_meta = await self.redis.client.get(self._meta_key(user_id))
            if own_meta is None:
                return None
            positions = await self.redis.client.geopos(self._geo_key, user_id)
        except RedisError:
            fail(503, "PRESENCE_UNAVAILABLE", "Edge presence store is unavailable")
        if not positions or positions[0] is None:
            return None
        lon, lat = positions[0]
        return float(lon), float(lat)

    async def index_jam(self, jam_id: str, lon: float, lat: float) -> None:
        try:
            await self.redis.client.geoadd(self._jams_geo_key, (lon, lat, jam_id))
        except RedisError:
            fail(503, "PRESENCE_UNAVAILABLE", "Edge presence store is unavailable")

    async def remove_jam(self, jam_id: str) -> None:
        try:
            await self.redis.client.zrem(self._jams_geo_key, jam_id)
        except RedisError:
            fail(503, "PRESENCE_UNAVAILABLE", "Edge presence store is unavailable")

    async def jam_distance_m(self, user_id: str, jam_id: str) -> float | None:
        """Return distance in meters from user's fresh presence to an indexed Jam, or None."""
        user_coords = await self.get_fresh_coords(user_id)
        if user_coords is None:
            return None
        try:
            jam_positions = await self.redis.client.geopos(self._jams_geo_key, jam_id)
        except RedisError:
            fail(503, "PRESENCE_UNAVAILABLE", "Edge presence store is unavailable")
        if not jam_positions or jam_positions[0] is None:
            return None
        u_lon, u_lat = user_coords
        j_lon, j_lat = jam_positions[0]
        return haversine_m(u_lat, u_lon, float(j_lat), float(j_lon))

    async def _prune_expired(self) -> None:
        now_ts = datetime.now(UTC).timestamp()
        expired_ids = await self.redis.client.zrangebyscore(self._exp_key, "-inf", now_ts)
        if expired_ids:
            pipe = self.redis.client.pipeline()
            pipe.zrem(self._geo_key, *expired_ids)
            pipe.zrem(self._exp_key, *expired_ids)
            await pipe.execute()

    async def find_nearby(self, viewer: AuthUser, radius_m: int) -> NearbyResponse:
        if not viewer.discovery_enabled:
            fail(
                403,
                "DISCOVERY_DISABLED",
                "Enable discovery in Cloud settings before querying nearby users",
            )

        try:
            await self._prune_expired()
            user_coords = await self.get_fresh_coords(viewer.user_id)
            if user_coords is None:
                fail(
                    409,
                    "LOCATION_REQUIRED",
                    "Fresh presence is required; send PUT /api/v1/presence/me first",
                )
            u_lon, u_lat = user_coords

            # 1. Nearby listeners within radius (filtered by Cloud profile visibility)
            listener_matches = await self.redis.client.geosearch(
                self._geo_key,
                member=viewer.user_id,
                radius=radius_m,
                unit="m",
                withdist=True,
                sort="ASC",
            )
            listeners: list[NearbyListener] = []
            for member_id, distance_m in listener_matches:
                if member_id == viewer.user_id:
                    continue
                raw_meta = await self.redis.client.get(self._meta_key(member_id))
                if raw_meta is None:
                    continue
                meta = json.loads(raw_meta)
                visibility = meta.get("profile_visibility", "PUBLIC")
                if visibility == "PRIVATE":
                    continue
                if visibility == "FRIENDS_ONLY" and member_id not in viewer.friend_ids:
                    continue
                listeners.append(
                    NearbyListener(
                        user=PublicUser.model_validate(meta["user"]),
                        distance_bucket=to_distance_bucket(float(distance_m)),
                        current_song_id=meta.get("current_song_id"),
                    )
                )

            # 2. Nearby NEARBY_PUBLIC Jams within radius
            jam_matches = await self.redis.client.geosearch(
                self._jams_geo_key,
                longitude=u_lon,
                latitude=u_lat,
                radius=radius_m,
                unit="m",
                withdist=True,
                sort="ASC",
            )
            jams: list[NearbyJam] = []
            stale_jams: list[str] = []
            for jam_id, distance_m in jam_matches:
                raw_state = await self.redis.client.get(self.redis.key("jam", jam_id, "state"))
                if raw_state is None:
                    stale_jams.append(jam_id)
                    continue
                snap = RoomSnapshot.model_validate_json(raw_state)
                if snap.jam.visibility != "NEARBY_PUBLIC":
                    stale_jams.append(jam_id)
                    continue
                jams.append(
                    NearbyJam(
                        jam=snap.jam,
                        distance_bucket=to_distance_bucket(float(distance_m)),
                    )
                )
            if stale_jams:
                await self.redis.client.zrem(self._jams_geo_key, *stale_jams)
        except RedisError:
            fail(503, "PRESENCE_UNAVAILABLE", "Edge presence store is unavailable")

        return NearbyResponse(listeners=listeners, jams=jams, radius_m=radius_m)

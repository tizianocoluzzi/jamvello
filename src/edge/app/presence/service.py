import json
from datetime import UTC, datetime, timedelta

from redis.exceptions import RedisError

from app.core.auth import AuthUser
from app.core.errors import fail
from app.core.redis_client import EdgeRedis
from app.presence.schemas import (
    DistanceBucket,
    NearbyListener,
    NearbyResponse,
    PresenceInput,
    PresenceResponse,
    PublicUser,
)


def to_distance_bucket(distance_m: float) -> DistanceBucket:
    if distance_m < 500.0:
        return "UNDER_500M"
    if distance_m < 1000.0:
        return "500M_TO_1KM"
    return "1KM_TO_3KM"


class PresenceService:
    """Consented ephemeral GPS presence backed by Redis GEO + expiring metadata keys."""

    def __init__(self, redis: EdgeRedis, ttl_seconds: int):
        self.redis = redis
        self.ttl_seconds = ttl_seconds

    @property
    def _geo_key(self) -> str:
        return self.redis.key("presence", "geo")

    @property
    def _exp_key(self) -> str:
        return self.redis.key("presence", "exp")

    def _meta_key(self, user_id: str) -> str:
        return self.redis.key("presence", "meta", user_id)

    async def put_presence(self, user: AuthUser, body: PresenceInput) -> PresenceResponse:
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

    async def _prune_expired(self) -> None:
        now_ts = datetime.now(UTC).timestamp()
        expired_ids = await self.redis.client.zrangebyscore(self._exp_key, "-inf", now_ts)
        if expired_ids:
            pipe = self.redis.client.pipeline()
            pipe.zrem(self._geo_key, *expired_ids)
            pipe.zrem(self._exp_key, *expired_ids)
            await pipe.execute()

    async def find_nearby(self, user_id: str, radius_m: int) -> NearbyResponse:
        try:
            await self._prune_expired()
            own_meta = await self.redis.client.get(self._meta_key(user_id))
            if own_meta is None:
                fail(
                    409,
                    "LOCATION_REQUIRED",
                    "Fresh presence is required; send PUT /api/v1/presence/me first",
                )

            matches = await self.redis.client.geosearch(
                self._geo_key,
                member=user_id,
                radius=radius_m,
                unit="m",
                withdist=True,
                sort="ASC",
            )
            listeners: list[NearbyListener] = []
            for member_id, distance_m in matches:
                if member_id == user_id:
                    continue
                raw_meta = await self.redis.client.get(self._meta_key(member_id))
                if raw_meta is None:
                    continue
                meta = json.loads(raw_meta)
                listeners.append(
                    NearbyListener(
                        user=PublicUser.model_validate(meta["user"]),
                        distance_bucket=to_distance_bucket(float(distance_m)),
                        current_song_id=meta.get("current_song_id"),
                    )
                )
        except RedisError:
            fail(503, "PRESENCE_UNAVAILABLE", "Edge presence store is unavailable")

        return NearbyResponse(listeners=listeners, jams=[], radius_m=radius_m)

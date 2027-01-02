from redis.asyncio import Redis
from redis.exceptions import RedisError

from app.core.errors import fail


class EdgeRedis:
    """Async Redis wrapper with key-prefix isolation and unified 503 error handling."""

    def __init__(self, url: str, prefix: str = "jamvello:edge"):
        self.prefix = prefix
        self.client = Redis.from_url(
            url,
            decode_responses=True,
            socket_connect_timeout=2,
            socket_timeout=5,
        )

    def key(self, *parts: str) -> str:
        return ":".join((self.prefix, *parts))

    async def ping(self) -> bool:
        try:
            return bool(await self.client.ping())
        except RedisError:
            fail(503, "REDIS_UNAVAILABLE", "Edge state store (Redis) is unavailable")

    async def close(self):
        await self.client.aclose()

import json
from threading import Lock
from time import monotonic

from redis import Redis
from redis.exceptions import RedisError

from app.errors import fail


class MemoryListening:
    """Single-process development store. Redis is required in production."""

    def __init__(self, ttl):
        self.ttl, self.values, self.lock = ttl, {}, Lock()

    def put(self, user_id, value):
        with self.lock:
            current = monotonic()
            self.values = {k: v for k, v in self.values.items() if v[0] > current}
            self.values[user_id] = (current + self.ttl, value)

    def get(self, user_id):
        with self.lock:
            expires, value = self.values.get(user_id, (0, None))
            if expires <= monotonic():
                self.values.pop(user_id, None)
                return None
            return value

    def delete(self, user_id):
        with self.lock:
            self.values.pop(user_id, None)

    def ping(self):
        return True

    def close(self):
        pass


class RedisListening:
    def __init__(self, url, ttl, prefix="jamvello:listening"):
        self.client = Redis.from_url(
            url, decode_responses=True, socket_connect_timeout=2, socket_timeout=2
        )
        self.ttl = ttl
        self.prefix = prefix

    def key(self, user_id):
        return f"{self.prefix}:{user_id}"

    def call(self, operation, *args, **kwargs):
        try:
            return operation(*args, **kwargs)
        except RedisError:
            fail(503, "LISTENING_UNAVAILABLE", "Listening state store is unavailable")

    def put(self, user_id, value):
        self.call(self.client.set, self.key(user_id), json.dumps(value), ex=self.ttl)

    def get(self, user_id):
        value = self.call(self.client.get, self.key(user_id))
        return json.loads(value) if value else None

    def delete(self, user_id):
        self.call(self.client.delete, self.key(user_id))

    def ping(self):
        return self.call(self.client.ping)

    def close(self):
        self.client.close()

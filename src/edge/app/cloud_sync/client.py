import hashlib
import logging
from dataclasses import dataclass
from typing import Literal

import httpx
from pydantic import ValidationError
from redis.exceptions import RedisError

from app.cloud_sync.schemas import (
    CheckpointResponse,
    ClaimJamResponse,
    CloudFriendPage,
    CloudMeResponse,
    CloudSong,
    ResolvedCloudIdentity,
    RoomRoute,
)
from app.core.config import EdgeConfig
from app.core.errors import fail
from app.core.redis_client import EdgeRedis
from app.jams.schemas import RoomSnapshot

logger = logging.getLogger("jamvello.edge.cloud_sync")


@dataclass(frozen=True)
class CheckpointResult:
    status: Literal["OK", "SKIPPED", "EPOCH_CONFLICT", "UNAVAILABLE"]
    epoch: int | None = None
    version: int | None = None


class CloudSyncClient:
    """Async client connecting Edge to the JamVello Cloud API (src/backend).

    Handles two categories of Cloud traffic:
      1. User-authenticated Cloud API calls (implemented in src/backend today):
         - GET /api/v1/users/me (+ /api/v1/friends pagination) for real user IDs,
           discovery consent, profile visibility, and accepted friend lists.
         - GET /api/v1/songs/{song_id} for catalog existence and duration_ms checks.
      2. Service-authenticated internal recovery calls (Cloud control-plane contract):
         - POST /internal/jams/register
         - PUT  /internal/jams/{jam_id}/checkpoint
         - POST /internal/jams/{jam_id}/claim
    """

    def __init__(self, config: EdgeConfig, redis: EdgeRedis):
        self.config = config
        self.redis = redis
        self._base_url = config.cloud_base_url.rstrip("/") if config.cloud_base_url else None
        self._client: httpx.AsyncClient | None = (
            httpx.AsyncClient(
                base_url=self._base_url,
                timeout=httpx.Timeout(config.cloud_timeout_seconds),
            )
            if self.enabled
            else None
        )

    @property
    def enabled(self) -> bool:
        return bool(self._base_url) and self.config.cloud_sync_mode != "off"

    @property
    def strict(self) -> bool:
        return self.enabled and self.config.cloud_sync_mode == "strict"

    @property
    def should_claim_on_miss(self) -> bool:
        return self.enabled and self.config.edge_role == "fallback"

    def _service_headers(self) -> dict[str, str]:
        headers = {"X-Edge-Service-ID": self.config.edge_id}
        if self.config.cloud_service_token:
            headers["Authorization"] = f"Bearer {self.config.cloud_service_token}"
        return headers

    @staticmethod
    def _token_fingerprint(token: str) -> str:
        # Hash tokens before using them as Redis cache keys; never persist raw tokens.
        return hashlib.sha256(token.encode("utf-8")).hexdigest()[:24]

    def _profile_cache_key(self, token: str) -> str:
        return self.redis.key("cloud", "profile", self._token_fingerprint(token))

    def _song_cache_key(self, song_id: str) -> str:
        return self.redis.key("cloud", "song", song_id)

    async def health_check(self) -> bool:
        if not self._client:
            return True
        try:
            resp = await self._client.get("/healthz")
            return resp.status_code == 200
        except httpx.HTTPError:
            return False

    async def resolve_user(self, token: str) -> ResolvedCloudIdentity | None:
        """Fetch and short-TTL cache user profile, consent, and friend IDs from Cloud."""
        if not self._client:
            return None

        cache_key = self._profile_cache_key(token)
        try:
            cached = await self.redis.client.get(cache_key)
            if cached:
                return ResolvedCloudIdentity.model_validate_json(cached)
        except (RedisError, ValidationError):
            pass

        headers = {"Authorization": f"Bearer {token}"}
        try:
            resp = await self._client.get("/api/v1/users/me", headers=headers)
        except httpx.HTTPError as exc:
            logger.warning("Cloud /api/v1/users/me unreachable: %s", type(exc).__name__)
            if self.strict:
                fail(503, "CLOUD_UNAVAILABLE", "Cloud identity service is unavailable")
            return None

        if resp.status_code == 401:
            fail(401, "UNAUTHENTICATED", "Cloud rejected the authentication token")
        if resp.status_code == 404:
            fail(404, "PROFILE_REQUIRED", "Create your profile in Cloud with PUT /api/v1/users/me")
        if resp.status_code != 200:
            logger.warning("Cloud /api/v1/users/me returned %s", resp.status_code)
            if self.strict:
                fail(503, "CLOUD_UNAVAILABLE", "Cloud identity lookup failed")
            return None

        try:
            me = CloudMeResponse.model_validate(resp.json())
        except (ValueError, ValidationError):
            logger.warning("Unexpected payload from Cloud /api/v1/users/me")
            if self.strict:
                fail(503, "CLOUD_INVALID_RESPONSE", "Cloud returned an unexpected profile schema")
            return None

        friend_ids = [item.profile.user_id for item in me.friends.items]
        cursor = me.friends.next_cursor
        while cursor:
            try:
                page_resp = await self._client.get(
                    "/api/v1/friends",
                    params={"status": "ACCEPTED", "cursor": cursor, "limit": 100},
                    headers=headers,
                )
                if page_resp.status_code != 200:
                    break
                page = CloudFriendPage.model_validate(page_resp.json())
                friend_ids.extend(item.profile.user_id for item in page.items)
                cursor = page.next_cursor
            except (httpx.HTTPError, ValueError, ValidationError):
                break

        identity = ResolvedCloudIdentity(
            user_id=me.profile.user_id,
            username=me.profile.username,
            display_name=me.profile.display_name,
            avatar_url=me.profile.avatar_url,
            status=me.profile.status,
            discovery_enabled=me.settings.discovery_enabled,
            profile_visibility=me.settings.profile_visibility,
            friend_ids=sorted(set(friend_ids)),
        )
        try:
            await self.redis.client.set(
                cache_key,
                identity.model_dump_json(),
                ex=self.config.cloud_profile_ttl_seconds,
            )
        except RedisError:
            pass
        return identity

    async def get_song(
        self, song_id: str, token: str
    ) -> tuple[Literal["FOUND", "NOT_FOUND", "SKIPPED"], CloudSong | None]:
        """Look up song metadata (existence + duration_ms) via Cloud catalog with Redis caching."""
        if not self._client or not token:
            return "SKIPPED", None

        cache_key = self._song_cache_key(song_id)
        try:
            cached = await self.redis.client.get(cache_key)
            if cached:
                return "FOUND", CloudSong.model_validate_json(cached)
        except (RedisError, ValidationError):
            pass

        try:
            resp = await self._client.get(
                f"/api/v1/songs/{song_id}",
                headers={"Authorization": f"Bearer {token}"},
            )
        except httpx.HTTPError as exc:
            logger.warning("Cloud catalog lookup failed for %s: %s", song_id, type(exc).__name__)
            if self.strict:
                fail(503, "CLOUD_UNAVAILABLE", "Cloud catalog service is unavailable")
            return "SKIPPED", None

        if resp.status_code == 404:
            return "NOT_FOUND", None
        if resp.status_code != 200:
            if self.strict:
                fail(503, "CLOUD_UNAVAILABLE", "Cloud catalog lookup failed")
            return "SKIPPED", None

        try:
            song = CloudSong.model_validate(resp.json())
        except (ValueError, ValidationError):
            return "SKIPPED", None

        try:
            await self.redis.client.set(
                cache_key,
                song.model_dump_json(),
                ex=self.config.cloud_catalog_ttl_seconds,
            )
        except RedisError:
            pass
        return "FOUND", song

    async def register_jam(self, snapshot: RoomSnapshot) -> RoomRoute | None:
        """Register a newly created Jam in the Cloud recovery registry."""
        if not self._client:
            return None

        payload = {
            "snapshot": snapshot.model_dump(mode="json"),
            "service_id": self.config.edge_id,
        }
        try:
            resp = await self._client.post(
                "/internal/jams/register",
                json=payload,
                headers=self._service_headers(),
            )
        except httpx.HTTPError as exc:
            logger.warning("Cloud register_jam unreachable: %s", type(exc).__name__)
            if self.strict:
                fail(503, "CLOUD_REGISTRY_UNAVAILABLE", "Cloud Jam registry is unavailable")
            return None

        if resp.status_code in (200, 201):
            try:
                return RoomRoute.model_validate(resp.json())
            except (ValueError, ValidationError):
                logger.warning("Unexpected register_jam payload from Cloud")
                return None

        logger.warning("Cloud register_jam returned %s", resp.status_code)
        if self.strict:
            fail(503, "CLOUD_REGISTRY_UNAVAILABLE", "Cloud rejected Jam registration")
        return None

    async def checkpoint_jam(self, snapshot: RoomSnapshot) -> CheckpointResult:
        """Push a durable RoomSnapshot checkpoint to Cloud and detect EPOCH_CONFLICT fencing."""
        if not self._client:
            return CheckpointResult(status="SKIPPED")

        jam_id = snapshot.jam.jam_id
        payload = {"snapshot": snapshot.model_dump(mode="json")}
        try:
            resp = await self._client.put(
                f"/internal/jams/{jam_id}/checkpoint",
                json=payload,
                headers=self._service_headers(),
            )
        except httpx.HTTPError as exc:
            logger.warning("Cloud checkpoint failed for %s: %s", jam_id, type(exc).__name__)
            return CheckpointResult(status="UNAVAILABLE")

        if resp.status_code == 200:
            try:
                parsed = CheckpointResponse.model_validate(resp.json())
                return CheckpointResult(status="OK", epoch=parsed.epoch, version=parsed.version)
            except (ValueError, ValidationError):
                return CheckpointResult(status="OK", epoch=snapshot.epoch, version=snapshot.version)

        if resp.status_code == 409:
            logger.warning("Cloud rejected checkpoint for %s with 409 EPOCH_CONFLICT", jam_id)
            return CheckpointResult(status="EPOCH_CONFLICT", epoch=snapshot.epoch)

        logger.warning("Cloud checkpoint for %s returned %s", jam_id, resp.status_code)
        return CheckpointResult(status="UNAVAILABLE")

    async def claim_jam(
        self, jam_id: str, expected_epoch: int | None = None
    ) -> ClaimJamResponse | None:
        """Claim authoritative Jam ownership from Cloud (used by Cloud Fallback on Edge outage)."""
        if not self._client:
            return None

        payload: dict[str, str | int] = {"service_id": self.config.edge_id}
        if expected_epoch is not None:
            payload["expected_epoch"] = expected_epoch

        try:
            resp = await self._client.post(
                f"/internal/jams/{jam_id}/claim",
                json=payload,
                headers=self._service_headers(),
            )
        except httpx.HTTPError as exc:
            logger.warning("Cloud claim_jam unreachable for %s: %s", jam_id, type(exc).__name__)
            if self.strict:
                fail(503, "CLOUD_REGISTRY_UNAVAILABLE", "Cloud Jam registry is unavailable")
            return None

        if resp.status_code == 200:
            try:
                data = resp.json()
                # Support either {route, snapshot} or direct RoomRoute + optional snapshot
                if "route" in data:
                    return ClaimJamResponse.model_validate(data)
                route = RoomRoute.model_validate(data)
                snapshot = (
                    RoomSnapshot.model_validate(data["snapshot"])
                    if isinstance(data.get("snapshot"), dict)
                    else None
                )
                return ClaimJamResponse(route=route, snapshot=snapshot)
            except (ValueError, ValidationError):
                logger.warning("Unexpected claim_jam payload from Cloud for %s", jam_id)
                return None

        if resp.status_code == 409:
            fail(409, "EPOCH_CONFLICT", "Jam ownership transfer conflict; retry route discovery")
        if resp.status_code == 404:
            return None

        logger.warning("Cloud claim_jam for %s returned %s", jam_id, resp.status_code)
        return None

    async def close(self) -> None:
        if self._client:
            await self._client.aclose()

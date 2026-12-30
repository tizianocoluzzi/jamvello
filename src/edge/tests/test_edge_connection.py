import os
from datetime import UTC, datetime
from uuid import uuid4

import pytest
from fastapi.testclient import TestClient
from starlette.websockets import WebSocketDisconnect

from app.core.config import EdgeConfig
from app.main import create_app


@pytest.fixture()
def client():
    prefix = f"jamvello:edge:test:{uuid4().hex[:8]}"
    config = EdgeConfig(
        app_env="test",
        auth_mode="dev",
        edge_id="edge-test",
        redis_url=os.getenv("REDIS_URL", "redis://localhost:6379/0"),
        redis_key_prefix=prefix,
        presence_ttl_seconds=60,
    )
    app = create_app(config)
    with TestClient(app) as test_client:
        yield test_client


def _auth(token: str) -> dict[str, str]:
    return {"Authorization": f"Bearer {token}"}


def test_health_and_readiness(client: TestClient):
    health = client.get("/healthz")
    assert health.status_code == 200
    assert health.json() == {"status": "ok", "edge_id": "edge-test"}
    assert "X-Request-ID" in health.headers
    assert health.headers["Cache-Control"] == "no-store"

    ready = client.get("/readyz")
    assert ready.status_code == 200
    assert ready.json() == {"status": "ready", "edge_id": "edge-test"}


def test_auth_required(client: TestClient):
    resp = client.get("/api/v1/nearby")
    assert resp.status_code == 401
    body = resp.json()
    assert body["error"]["code"] == "UNAUTHENTICATED"
    assert body["error"]["request_id"] == resp.headers["X-Request-ID"]

    # Plain "dev" token works for quick single-user testing
    now = datetime.now(UTC).isoformat().replace("+00:00", "Z")
    ok = client.put(
        "/api/v1/presence/me",
        headers=_auth("dev"),
        json={"lat": 41.9033, "lon": 12.5145, "observed_at": now},
    )
    assert ok.status_code == 200


def test_presence_and_nearby_distance_buckets(client: TestClient):
    now = datetime.now(UTC).isoformat().replace("+00:00", "Z")

    # User 1 at Sapienza, User 2 ~180m away, User 3 ~5.2km away
    r1 = client.put(
        "/api/v1/presence/me",
        headers=_auth("dev-1"),
        json={"lat": 41.9033, "lon": 12.5145, "observed_at": now, "current_song_id": "s42"},
    )
    assert r1.status_code == 200
    assert "expires_at" in r1.json()

    r2 = client.put(
        "/api/v1/presence/me",
        headers=_auth("dev-2"),
        json={"lat": 41.9045, "lon": 12.5160, "observed_at": now, "current_song_id": "s43"},
    )
    assert r2.status_code == 200

    r3 = client.put(
        "/api/v1/presence/me",
        headers=_auth("dev-3"),
        json={"lat": 41.9500, "lon": 12.5145, "observed_at": now},
    )
    assert r3.status_code == 200

    nearby = client.get("/api/v1/nearby?radius_m=3000", headers=_auth("dev-1"))
    assert nearby.status_code == 200
    payload = nearby.json()
    assert payload["radius_m"] == 3000
    assert len(payload["listeners"]) == 1
    listener = payload["listeners"][0]
    assert listener["user"]["username"] == "dev-2"
    assert listener["distance_bucket"] == "UNDER_500M"
    assert listener["current_song_id"] == "s43"
    assert "lat" not in listener and "lon" not in listener

    # Opt-out removes presence immediately
    deleted = client.delete("/api/v1/presence/me", headers=_auth("dev-2"))
    assert deleted.status_code == 204

    after = client.get("/api/v1/nearby?radius_m=3000", headers=_auth("dev-1"))
    assert after.status_code == 200
    assert after.json()["listeners"] == []

    stale = client.get("/api/v1/nearby?radius_m=3000", headers=_auth("dev-2"))
    assert stale.status_code == 409
    assert stale.json()["error"]["code"] == "LOCATION_REQUIRED"


def test_live_jam_websocket_flow_idempotency_and_permissions(client: TestClient):
    # 1. Host (dev-1) creates a PARTICIPANTS-editable Jam
    created = client.post(
        "/api/v1/jams",
        headers=_auth("dev-1"),
        json={
            "name": "Sapienza Evening Jam",
            "visibility": "NEARBY_PUBLIC",
            "queue_policy": "PARTICIPANTS",
            "initial_song_ids": ["s42"],
        },
    )
    assert created.status_code == 201
    jam_id = created.json()["jam"]["jam_id"]
    assert created.json()["epoch"] == 1
    assert created.json()["version"] == 1

    # 2. Guest (dev-2) joins via REST (version -> 2)
    joined = client.post(f"/api/v1/jams/{jam_id}/join", headers=_auth("dev-2"))
    assert joined.status_code == 200
    assert joined.json()["version"] == 2
    assert len(joined.json()["members"]) == 2

    # 3. Unauthenticated WebSocket connection is rejected
    with pytest.raises(WebSocketDisconnect):
        with client.websocket_connect(f"/api/v1/jams/{jam_id}/ws"):
            pass

    # 4. Both users connect over WebSocket and sync live via Redis Pub/Sub
    with (
        client.websocket_connect(f"/api/v1/jams/{jam_id}/ws", headers=_auth("dev-1")) as ws_host,
        client.websocket_connect(
            f"/api/v1/jams/{jam_id}/ws", headers=_auth("dev-2")
        ) as ws_guest,
    ):
        snap_host = ws_host.receive_json()
        snap_guest = ws_guest.receive_json()
        assert snap_host["type"] == "snapshot"
        assert snap_host["version"] == 2
        assert snap_guest["type"] == "snapshot"
        assert snap_guest["version"] == 2

        # Liveness ping/pong
        ws_guest.send_json({"type": "ping"})
        assert ws_guest.receive_json() == {"type": "pong"}

        # Participant adds song s43 -> broadcast to BOTH clients
        ws_guest.send_json(
            {
                "type": "queue.add",
                "op_id": "op-100",
                "epoch": 1,
                "version": 2,
                "payload": {"song_id": "s43"},
            }
        )
        ev_guest = ws_guest.receive_json()
        ev_host = ws_host.receive_json()
        for ev in (ev_guest, ev_host):
            assert ev["type"] == "queue.updated"
            assert ev["op_id"] == "op-100"
            assert ev["version"] == 3
            assert [item["song_id"] for item in ev["payload"]["queue"]] == ["s42", "s43"]

        # Duplicate op_id retry -> deduplicated, no second song added
        ws_guest.send_json(
            {
                "type": "queue.add",
                "op_id": "op-100",
                "epoch": 1,
                "version": 2,
                "payload": {"song_id": "s43"},
            }
        )
        dup = ws_guest.receive_json()
        assert dup["type"] == "queue.updated"
        assert dup["op_id"] == "op-100"
        assert dup["version"] == 3
        assert len(dup["payload"]["queue"]) == 2

        # Stale version conflict -> rejected with VERSION_CONFLICT
        ws_guest.send_json(
            {
                "type": "queue.add",
                "op_id": "op-101",
                "epoch": 1,
                "version": 2,
                "payload": {"song_id": "s44"},
            }
        )
        conflict = ws_guest.receive_json()
        assert conflict["type"] == "error"
        assert conflict["op_id"] == "op-101"
        assert conflict["version"] == 3
        assert conflict["payload"]["error"]["code"] == "VERSION_CONFLICT"

    # 5. HOST_ONLY Jam rejects participant queue edit with FORBIDDEN
    host_only = client.post(
        "/api/v1/jams",
        headers=_auth("dev-1"),
        json={
            "name": "Host Controlled",
            "visibility": "NEARBY_PUBLIC",
            "queue_policy": "HOST_ONLY",
        },
    )
    ho_id = host_only.json()["jam"]["jam_id"]
    client.post(f"/api/v1/jams/{ho_id}/join", headers=_auth("dev-2"))
    with client.websocket_connect(
        f"/api/v1/jams/{ho_id}/ws", headers=_auth("dev-2")
    ) as ws_guest:
        snap = ws_guest.receive_json()
        ws_guest.send_json(
            {
                "type": "queue.add",
                "op_id": "op-forbid",
                "epoch": 1,
                "version": snap["version"],
                "payload": {"song_id": "s44"},
            }
        )
        err = ws_guest.receive_json()
        assert err["type"] == "error"
        assert err["payload"]["error"]["code"] == "FORBIDDEN"

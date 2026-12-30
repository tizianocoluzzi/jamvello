import os
from datetime import UTC, datetime
from uuid import uuid4

import pytest
from fastapi.testclient import TestClient
from starlette.websockets import WebSocketDisconnect

from app.core.config import EdgeConfig
from app.main import create_app


def _make_client(**overrides) -> TestClient:
    prefix = f"jamvello:edge:test:{uuid4().hex[:8]}"
    config = EdgeConfig(
        app_env="test",
        auth_mode="dev",
        edge_id="edge-test",
        redis_url=os.getenv("REDIS_URL", "redis://localhost:6379/0"),
        redis_key_prefix=prefix,
        presence_ttl_seconds=60,
        **overrides,
    )
    return TestClient(create_app(config))


@pytest.fixture()
def client():
    with _make_client() as test_client:
        yield test_client


def _auth(token: str) -> dict[str, str]:
    return {"Authorization": f"Bearer {token}"}


def _put_presence(
    client: TestClient, token: str, lat: float, lon: float, song_id: str | None = None
):
    now = datetime.now(UTC).isoformat().replace("+00:00", "Z")
    payload = {"lat": lat, "lon": lon, "observed_at": now}
    if song_id is not None:
        payload["current_song_id"] = song_id
    return client.put("/api/v1/presence/me", headers=_auth(token), json=payload)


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
    ok = _put_presence(client, "dev", 41.9033, 12.5145)
    assert ok.status_code == 200


def test_presence_nearby_listeners_and_jams_with_radius_enforcement(client: TestClient):
    # User 1 at Sapienza, User 2 ~180m away, User 3 ~5.2km away
    assert _put_presence(client, "dev-1", 41.9033, 12.5145, "s42").status_code == 200
    assert _put_presence(client, "dev-2", 41.9045, 12.5160, "s43").status_code == 200
    assert _put_presence(client, "dev-3", 41.9500, 12.5145).status_code == 200

    # Creating a NEARBY_PUBLIC Jam without presence fails with 409 LOCATION_REQUIRED
    no_loc = client.post(
        "/api/v1/jams",
        headers=_auth("dev-4"),
        json={"name": "No GPS Jam", "visibility": "NEARBY_PUBLIC", "queue_policy": "PARTICIPANTS"},
    )
    assert no_loc.status_code == 409
    assert no_loc.json()["error"]["code"] == "LOCATION_REQUIRED"

    # dev-1 creates a NEARBY_PUBLIC Jam
    jam_resp = client.post(
        "/api/v1/jams",
        headers=_auth("dev-1"),
        json={
            "name": "Sapienza Nearby Jam",
            "visibility": "NEARBY_PUBLIC",
            "queue_policy": "PARTICIPANTS",
            "initial_song_ids": ["s42"],
        },
    )
    assert jam_resp.status_code == 201
    jam_id = jam_resp.json()["jam"]["jam_id"]

    # dev-2 discovers both dev-1 (listener) and the nearby Jam within 3 km
    nearby = client.get("/api/v1/nearby?radius_m=3000", headers=_auth("dev-2"))
    assert nearby.status_code == 200
    payload = nearby.json()
    assert payload["radius_m"] == 3000
    assert len(payload["listeners"]) == 1
    assert payload["listeners"][0]["user"]["username"] == "dev-1"
    assert payload["listeners"][0]["distance_bucket"] == "UNDER_500M"
    assert "lat" not in payload["listeners"][0] and "lon" not in payload["listeners"][0]

    assert len(payload["jams"]) == 1
    assert payload["jams"][0]["jam"]["jam_id"] == jam_id
    assert payload["jams"][0]["distance_bucket"] == "UNDER_500M"

    # dev-3 (> 3 km away) is blocked from joining the NEARBY_PUBLIC Jam
    far_join = client.post(f"/api/v1/jams/{jam_id}/join", headers=_auth("dev-3"))
    assert far_join.status_code == 403
    assert far_join.json()["error"]["code"] == "OUT_OF_RANGE"

    # dev-4 (no presence) gets 409 LOCATION_REQUIRED
    noloc_join = client.post(f"/api/v1/jams/{jam_id}/join", headers=_auth("dev-4"))
    assert noloc_join.status_code == 409
    assert noloc_join.json()["error"]["code"] == "LOCATION_REQUIRED"

    # Opt-out removes presence immediately
    assert client.delete("/api/v1/presence/me", headers=_auth("dev-2")).status_code == 204
    stale = client.get("/api/v1/nearby?radius_m=3000", headers=_auth("dev-2"))
    assert stale.status_code == 409
    assert stale.json()["error"]["code"] == "LOCATION_REQUIRED"


def test_jam_lifecycle_patch_leave_and_delete_closes_ws(client: TestClient):
    assert _put_presence(client, "dev-1", 41.9033, 12.5145).status_code == 200
    assert _put_presence(client, "dev-2", 41.9040, 12.5150).status_code == 200

    created = client.post(
        "/api/v1/jams",
        headers=_auth("dev-1"),
        json={
            "name": "Original Jam",
            "visibility": "NEARBY_PUBLIC",
            "queue_policy": "PARTICIPANTS",
        },
    )
    assert created.status_code == 201
    jam_id = created.json()["jam"]["jam_id"]

    joined = client.post(f"/api/v1/jams/{jam_id}/join", headers=_auth("dev-2"))
    assert joined.status_code == 200
    assert joined.json()["version"] == 2

    # Non-host cannot PATCH
    forbid_patch = client.patch(
        f"/api/v1/jams/{jam_id}",
        headers=_auth("dev-2"),
        json={"expected_version": 2, "name": "Hijacked"},
    )
    assert forbid_patch.status_code == 403

    # Stale expected_version returns 409 VERSION_CONFLICT
    stale_patch = client.patch(
        f"/api/v1/jams/{jam_id}",
        headers=_auth("dev-1"),
        json={"expected_version": 1, "name": "Stale Name"},
    )
    assert stale_patch.status_code == 409
    assert stale_patch.json()["error"]["code"] == "VERSION_CONFLICT"

    # Host PATCH broadcasts room.updated to connected WS clients
    with client.websocket_connect(
        f"/api/v1/jams/{jam_id}/ws", headers=_auth("dev-2")
    ) as ws_guest:
        snap = ws_guest.receive_json()
        assert snap["type"] == "snapshot"

        patched = client.patch(
            f"/api/v1/jams/{jam_id}",
            headers=_auth("dev-1"),
            json={"expected_version": 2, "name": "Renamed Jam", "queue_policy": "HOST_ONLY"},
        )
        assert patched.status_code == 200
        assert patched.json()["version"] == 3
        assert patched.json()["jam"]["name"] == "Renamed Jam"
        assert patched.json()["queue_policy"] == "HOST_ONLY"

        ev = ws_guest.receive_json()
        assert ev["type"] == "room.updated"
        assert ev["version"] == 3
        assert ev["payload"]["jam"]["name"] == "Renamed Jam"

        # Host cannot leave without ending the room
        host_leave = client.post(f"/api/v1/jams/{jam_id}/leave", headers=_auth("dev-1"))
        assert host_leave.status_code == 409
        assert host_leave.json()["error"]["code"] == "HOST_MUST_END_ROOM"

        # Participant leaves -> receives room.updated and WS is closed (4403 LEFT_ROOM)
        guest_leave = client.post(f"/api/v1/jams/{jam_id}/leave", headers=_auth("dev-2"))
        assert guest_leave.status_code == 204
        left_ev = ws_guest.receive_json()
        assert left_ev["type"] == "room.updated"
        assert left_ev["payload"]["jam"]["participant_count"] == 1
        with pytest.raises(WebSocketDisconnect) as exc_info:
            ws_guest.receive_json()
        assert exc_info.value.code == 4403

    # Rejoin then host DELETEs room -> WS receives room.closed and closes cleanly (1000)
    assert client.post(f"/api/v1/jams/{jam_id}/join", headers=_auth("dev-2")).status_code == 200
    assert client.delete(f"/api/v1/jams/{jam_id}", headers=_auth("dev-2")).status_code == 403

    with client.websocket_connect(
        f"/api/v1/jams/{jam_id}/ws", headers=_auth("dev-2")
    ) as ws_guest:
        assert ws_guest.receive_json()["type"] == "snapshot"
        assert client.delete(f"/api/v1/jams/{jam_id}", headers=_auth("dev-1")).status_code == 204

        closed_ev = ws_guest.receive_json()
        assert closed_ev["type"] == "room.closed"
        assert closed_ev["payload"] == {"jam_id": jam_id}
        with pytest.raises(WebSocketDisconnect) as exc_info:
            ws_guest.receive_json()
        assert exc_info.value.code == 1000

    # Deleted Jam is gone from both GET /jams/{id} and GET /nearby
    assert client.get(f"/api/v1/jams/{jam_id}", headers=_auth("dev-1")).status_code == 404
    assert client.get("/api/v1/nearby?radius_m=3000", headers=_auth("dev-2")).json()["jams"] == []


def test_ws_queue_reorder_remove_playback_and_idempotency(client: TestClient):
    assert _put_presence(client, "dev-1", 41.9033, 12.5145).status_code == 200
    assert _put_presence(client, "dev-2", 41.9040, 12.5150).status_code == 200

    created = client.post(
        "/api/v1/jams",
        headers=_auth("dev-1"),
        json={
            "name": "Playback Jam",
            "visibility": "NEARBY_PUBLIC",
            "queue_policy": "PARTICIPANTS",
            "initial_song_ids": ["s42", "s43"],
        },
    )
    assert created.status_code == 201
    jam_id = created.json()["jam"]["jam_id"]
    assert client.post(f"/api/v1/jams/{jam_id}/join", headers=_auth("dev-2")).status_code == 200

    # Unauthenticated WS is rejected
    with pytest.raises(WebSocketDisconnect):
        with client.websocket_connect(f"/api/v1/jams/{jam_id}/ws"):
            pass

    with (
        client.websocket_connect(f"/api/v1/jams/{jam_id}/ws", headers=_auth("dev-1")) as ws_host,
        client.websocket_connect(
            f"/api/v1/jams/{jam_id}/ws", headers=_auth("dev-2")
        ) as ws_guest,
    ):
        snap_h = ws_host.receive_json()
        snap_g = ws_guest.receive_json()
        assert snap_h["version"] == 2 and snap_g["version"] == 2

        # 1. queue.add by participant -> v3
        ws_guest.send_json(
            {
                "type": "queue.add",
                "op_id": "op-add",
                "epoch": 1,
                "version": 2,
                "payload": {"song_id": "s44"},
            }
        )
        ev_g = ws_guest.receive_json()
        ev_h = ws_host.receive_json()
        assert ev_g["type"] == "queue.updated" and ev_h["version"] == 3
        items = ev_g["payload"]["queue"]
        assert [i["song_id"] for i in items] == ["s42", "s43", "s44"]

        # 2. queue.reorder (reverse order) -> v4
        reversed_ids = [items[2]["item_id"], items[1]["item_id"], items[0]["item_id"]]
        ws_guest.send_json(
            {
                "type": "queue.reorder",
                "op_id": "op-reorder",
                "epoch": 1,
                "version": 3,
                "payload": {"item_ids": reversed_ids},
            }
        )
        ev_g = ws_guest.receive_json()
        ev_h = ws_host.receive_json()
        assert ev_g["version"] == 4 and ev_h["version"] == 4
        assert [i["song_id"] for i in ev_g["payload"]["queue"]] == ["s44", "s43", "s42"]

        # Invalid reorder (missing item) -> INVALID_ORDER
        ws_guest.send_json(
            {
                "type": "queue.reorder",
                "op_id": "op-bad-order",
                "epoch": 1,
                "version": 4,
                "payload": {"item_ids": [reversed_ids[0]]},
            }
        )
        bad_order = ws_guest.receive_json()
        assert bad_order["type"] == "error"
        assert bad_order["payload"]["error"]["code"] == "INVALID_ORDER"

        # 3. queue.remove middle item (s43) -> v5
        ws_guest.send_json(
            {
                "type": "queue.remove",
                "op_id": "op-rem",
                "epoch": 1,
                "version": 4,
                "payload": {"item_id": items[1]["item_id"]},
            }
        )
        ev_g = ws_guest.receive_json()
        ev_h = ws_host.receive_json()
        assert ev_g["version"] == 5 and ev_h["version"] == 5
        assert [i["song_id"] for i in ev_g["payload"]["queue"]] == ["s44", "s42"]

        # 4. Participant cannot issue playback commands -> FORBIDDEN
        ws_guest.send_json(
            {
                "type": "playback.play",
                "op_id": "op-guest-play",
                "epoch": 1,
                "version": 5,
                "payload": {},
            }
        )
        forbid = ws_guest.receive_json()
        assert forbid["type"] == "error"
        assert forbid["payload"]["error"]["code"] == "FORBIDDEN"

        # 5. Host playback.play -> starts first item (s44), v6
        ws_host.send_json(
            {
                "type": "playback.play",
                "op_id": "op-play",
                "epoch": 1,
                "version": 5,
                "payload": {},
            }
        )
        pb_h = ws_host.receive_json()
        pb_g = ws_guest.receive_json()
        assert pb_h["type"] == "playback.updated" and pb_g["version"] == 6
        assert pb_g["payload"]["playback"]["state"] == "PLAYING"
        assert pb_g["payload"]["playback"]["song_id"] == "s44"
        assert pb_g["payload"]["jam"]["current_song_id"] == "s44"

        # 6. Host playback.seek -> v7
        ws_host.send_json(
            {
                "type": "playback.seek",
                "op_id": "op-seek",
                "epoch": 1,
                "version": 6,
                "payload": {"position_ms": 45000},
            }
        )
        pb_h = ws_host.receive_json()
        pb_g = ws_guest.receive_json()
        assert pb_h["version"] == 7 and pb_g["payload"]["playback"]["position_ms"] == 45000

        # Duplicate op_id replay returns playback.updated at v7 without mutating
        ws_host.send_json(
            {
                "type": "playback.seek",
                "op_id": "op-seek",
                "epoch": 1,
                "version": 6,
                "payload": {"position_ms": 45000},
            }
        )
        dup = ws_host.receive_json()
        assert dup["type"] == "playback.updated"
        assert dup["op_id"] == "op-seek"
        assert dup["version"] == 7

        # 7. Host playback.pause -> v8
        ws_host.send_json(
            {
                "type": "playback.pause",
                "op_id": "op-pause",
                "epoch": 1,
                "version": 7,
                "payload": {},
            }
        )
        pb_h = ws_host.receive_json()
        pb_g = ws_guest.receive_json()
        assert pb_h["version"] == 8 and pb_g["payload"]["playback"]["state"] == "PAUSED"

        # 8. Host playback.next -> advances to s42 (v9), then end-of-queue -> IDLE (v10)
        ws_host.send_json(
            {
                "type": "playback.next",
                "op_id": "op-next-1",
                "epoch": 1,
                "version": 8,
                "payload": {},
            }
        )
        pb_h = ws_host.receive_json()
        pb_g = ws_guest.receive_json()
        assert pb_h["version"] == 9 and pb_g["payload"]["playback"]["song_id"] == "s42"
        assert pb_g["payload"]["playback"]["state"] == "PLAYING"

        ws_host.send_json(
            {
                "type": "playback.next",
                "op_id": "op-next-2",
                "epoch": 1,
                "version": 9,
                "payload": {},
            }
        )
        pb_h = ws_host.receive_json()
        pb_g = ws_guest.receive_json()
        assert pb_h["version"] == 10
        assert pb_g["payload"]["playback"]["state"] == "IDLE"
        assert pb_g["payload"]["playback"]["song_id"] is None
        assert pb_g["payload"]["jam"]["current_song_id"] is None

        # Stale version conflict check
        ws_host.send_json(
            {
                "type": "playback.pause",
                "op_id": "op-stale",
                "epoch": 1,
                "version": 5,
                "payload": {},
            }
        )
        stale = ws_host.receive_json()
        assert stale["type"] == "error"
        assert stale["version"] == 10
        assert stale["payload"]["error"]["code"] == "VERSION_CONFLICT"


def test_ws_heartbeat_watchdog_evicts_silent_client():
    with _make_client(ws_ping_interval_seconds=0.15, ws_pong_timeout_seconds=0.2) as fast_client:
        assert _put_presence(fast_client, "dev-1", 41.9033, 12.5145).status_code == 200
        created = fast_client.post(
            "/api/v1/jams",
            headers=_auth("dev-1"),
            json={
                "name": "Watchdog Jam",
                "visibility": "NEARBY_PUBLIC",
                "queue_policy": "HOST_ONLY",
            },
        )
        jam_id = created.json()["jam"]["jam_id"]

        # 1. Responding with pong keeps socket alive across a heartbeat cycle
        with fast_client.websocket_connect(
            f"/api/v1/jams/{jam_id}/ws", headers=_auth("dev-1")
        ) as ws:
            assert ws.receive_json()["type"] == "snapshot"
            ping_msg = ws.receive_json()
            assert ping_msg == {"type": "ping"}
            ws.send_json({"type": "pong"})
            # Wait for the next ping to prove the socket stayed open
            second_ping = ws.receive_json()
            assert second_ping == {"type": "ping"}

        # 2. Staying silent after ping triggers server close 4408 (PING_TIMEOUT)
        with fast_client.websocket_connect(
            f"/api/v1/jams/{jam_id}/ws", headers=_auth("dev-1")
        ) as ws:
            assert ws.receive_json()["type"] == "snapshot"
            assert ws.receive_json() == {"type": "ping"}
            with pytest.raises(WebSocketDisconnect) as exc_info:
                ws.receive_json()
            assert exc_info.value.code == 4408

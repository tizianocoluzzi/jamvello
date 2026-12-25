import json
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import pytest
from alembic import command
from alembic.config import Config as AlembicConfig
from fastapi.testclient import TestClient
from pydantic import ValidationError

from app.config import Config
from app.main import create_app
from tests.conftest import headers, register

API = "/api/v1"


def test_health_auth_and_error_contract(client):
    assert client.get("/healthz").json() == {"status": "ok"}
    assert client.get("/readyz").json() == {"status": "ready"}
    for auth in ({}, {"Authorization": "Bearer nonsense"}, {"Authorization": "Basic abc"}):
        response = client.get(f"{API}/songs", headers=auth)
        assert response.status_code == 401
        assert response.headers["www-authenticate"] == "Bearer"
        assert response.json()["error"]["request_id"] == response.headers["x-request-id"]
    assert (
        client.get(f"{API}/users/me", headers=headers()).json()["error"]["code"]
        == "PROFILE_REQUIRED"
    )
    response = client.put(
        f"{API}/users/me", headers=headers() | {"Content-Type": "application/json"}, content="{"
    )
    assert response.status_code == 400
    assert response.json()["error"]["code"] == "MALFORMED_JSON"


def test_profile_bootstrap_patch_defaults_and_privacy(client):
    first = client.put(
        f"{API}/users/me",
        headers=headers(),
        json={"username": "chrision", "display_name": "Chrision"},
    )
    assert first.status_code == 201
    data = first.json()
    assert data["currently_listening"] is None and data["statistics"] is None
    assert data["profile"]["avatar_url"] is None
    assert data["settings"] == {
        "discovery_enabled": False,
        "profile_visibility": "PRIVATE",
        "default_jam_visibility": "PRIVATE",
        "queue_policy": "HOST_ONLY",
        "share_listening_with_friends": False,
        "collect_listening_statistics": False,
    }
    again = client.put(
        f"{API}/users/me",
        headers=headers(),
        json={"username": "changed", "display_name": "Changed"},
    )
    assert again.status_code == 200 and again.json()["profile"] == data["profile"]
    register(client, "tiziano")
    assert (
        client.get(
            f"{API}/users/{data['profile']['user_id']}", headers=headers("tiziano")
        ).status_code
        == 404
    )
    for body in (
        {},
        {"display_name": None},
        {"display_name": "  "},
        {"surprise": "value"},
        {"avatar_key": "someone-elses/object"},
    ):
        assert client.patch(f"{API}/users/me", headers=headers(), json=body).status_code == 422
    for body in ({}, {"discovery_enabled": None}, {"unknown": True}):
        assert (
            client.patch(f"{API}/users/me/settings", headers=headers(), json=body).status_code
            == 422
        )
    changed = client.patch(f"{API}/users/me", headers=headers(), json={"status": "Listening"})
    assert changed.status_code == 200 and changed.json()["profile"]["status"] == "Listening"
    conflict = client.patch(f"{API}/users/me", headers=headers(), json={"username": "tiziano"})
    assert conflict.status_code == 409
    assert (
        client.get(f"{API}/users/me", headers=headers()).json()["profile"]["username"] == "chrision"
    )


def test_catalog_navigation_and_pagination(client):
    auth = headers()
    song = client.get(f"{API}/songs/s42", headers=auth).json()
    assert song == {
        "song_id": "s42",
        "title": "Night Drive",
        "artist_id": "a12",
        "artist": "Demo Artist",
        "album_id": "al5",
        "album": "City Lights",
        "genres": ["electronic", "ambient"],
        "duration_ms": 228000,
        "album_cover_url": None,
    }
    album = client.get(f"{API}/albums/al5", headers=auth).json()
    assert album["album"]["song_count"] == 2
    assert [s["song_id"] for s in album["songs"]] == ["s42", "s43"]
    assert album["songs"][0] == song
    assert client.get(f"{API}/songs/s44", headers=auth).json()["album_id"] is None
    assert client.get(f"{API}/artists/a12", headers=auth).json()["name"] == "Demo Artist"
    assert len(client.get(f"{API}/artists/a12/albums", headers=auth).json()["items"]) == 1
    assert len(client.get(f"{API}/artists/a12/songs", headers=auth).json()["items"]) == 2
    assert (
        len(client.get(f"{API}/songs?q=NIGHT&genre=electronic", headers=auth).json()["items"]) == 1
    )
    first = client.get(f"{API}/songs?limit=1", headers=auth).json()
    second = client.get(
        f"{API}/songs", headers=auth, params={"cursor": first["next_cursor"], "limit": 2}
    ).json()
    assert [v["song_id"] for v in first["items"] + second["items"]] == ["s42", "s43", "s44"]
    assert second["next_cursor"] is None
    for params in (
        {"limit": 0},
        {"limit": 101},
        {"cursor": "bad!"},
        {"cursor": first["next_cursor"], "q": "changed"},
    ):
        assert client.get(f"{API}/songs", headers=auth, params=params).status_code == 422
    assert client.get(f"{API}/songs?q=missing", headers=auth).json() == {
        "items": [],
        "next_cursor": None,
    }
    assert client.get(f"{API}/songs/missing", headers=auth).status_code == 404
    assert client.get(f"{API}/artists/missing/albums", headers=auth).status_code == 404
    media = client.get(f"{API}/songs/s42/playback", headers=auth)
    assert media.status_code == 503 and media.json()["error"]["code"] == "MEDIA_NOT_CONFIGURED"
    assert media.headers["cache-control"] == "no-store"


def test_playlist_duplicate_songs_reorder_and_ownership(client):
    register(client)
    register(client, "tiziano")
    created = client.post(f"{API}/playlists", headers=headers(), json={"name": "Evening"})
    assert created.status_code == 201 and created.json()["items"] == []
    playlist_id = created.json()["playlist"]["playlist_id"]
    path = f"{API}/playlists/{playlist_id}"
    assert client.get(path, headers=headers("tiziano")).status_code == 404
    assert (
        client.post(path + "/items", headers=headers(), json={"song_id": "missing"}).status_code
        == 404
    )
    added = [
        client.post(path + "/items", headers=headers(), json={"song_id": "s42"}) for _ in range(2)
    ]
    assert all(r.status_code == 201 for r in added)
    ids = [r.json()["item_id"] for r in added]
    assert ids[0] != ids[1]
    assert client.patch(path, headers=headers(), json={"item_ids": ids * 2}).status_code == 422
    assert client.patch(path, headers=headers(), json={"item_ids": ids[:1]}).status_code == 422
    reordered = client.patch(
        path, headers=headers(), json={"item_ids": ids[::-1], "visibility": "PUBLIC"}
    ).json()
    assert [v["item_id"] for v in reordered["items"]] == ids[::-1]
    assert [v["position"] for v in reordered["items"]] == [0, 1]
    assert client.get(path, headers=headers("tiziano")).status_code == 200
    for method, suffix, body in [
        ("patch", "", {"name": "Stolen"}),
        ("post", "/items", {"song_id": "s43"}),
        ("delete", "", None),
    ]:
        result = client.request(method, path + suffix, headers=headers("tiziano"), json=body)
        assert result.status_code == 403
    assert client.get(f"{API}/playlists", headers=headers("tiziano")).json()["items"] == []
    assert client.delete(path + f"/items/{ids[1]}", headers=headers()).status_code == 204
    detail = client.get(path, headers=headers()).json()
    assert detail["playlist"]["item_count"] == 1 and detail["items"][0]["position"] == 0
    assert client.delete(path, headers=headers()).content == b""
    assert client.get(path, headers=headers()).status_code == 404


def test_friends_and_listening_permissions(client, monkeypatch):
    owner = register(client)
    recipient = register(client, "tiziano")
    register(client, "aldo")
    assert (
        client.post(
            f"{API}/friends/requests", headers=headers(), json={"target_user_id": owner}
        ).status_code
        == 422
    )
    request = client.post(
        f"{API}/friends/requests", headers=headers(), json={"target_user_id": recipient}
    )
    assert request.status_code == 201
    fid = request.json()["friendship_id"]
    assert (
        client.post(
            f"{API}/friends/requests", headers=headers("tiziano"), json={"target_user_id": owner}
        ).json()["friendship_id"]
        == fid
    )
    result = client.put(
        f"{API}/users/me/listening",
        headers=headers(),
        json={"song_id": "s42", "state": "PLAYING", "position_ms": 12000},
    )
    assert result.status_code == 200
    assert (
        client.get(f"{API}/users/me", headers=headers()).json()["currently_listening"] is not None
    )
    client.patch(
        f"{API}/users/me/settings", headers=headers(), json={"share_listening_with_friends": True}
    )
    path = f"{API}/users/{owner}"
    assert client.get(path, headers=headers("tiziano")).json()["currently_listening"] is None
    assert (
        client.patch(
            f"{API}/friends/requests/{fid}", headers=headers(), json={"status": "ACCEPTED"}
        ).status_code
        == 403
    )
    assert (
        client.patch(
            f"{API}/friends/requests/{fid}", headers=headers("aldo"), json={"status": "ACCEPTED"}
        ).status_code
        == 404
    )
    assert (
        client.patch(
            f"{API}/friends/requests/{fid}", headers=headers("tiziano"), json={"status": "ACCEPTED"}
        ).status_code
        == 200
    )
    profile = client.get(path, headers=headers("tiziano")).json()
    assert (
        profile["relationship"] == "FRIEND"
        and profile["currently_listening"]["position_ms"] == 12000
    )
    assert client.get(path, headers=headers("aldo")).json()["currently_listening"] is None
    assert len(client.get(f"{API}/friends", headers=headers()).json()["items"]) == 1
    assert len(client.get(f"{API}/users/me", headers=headers()).json()["friends"]["items"]) == 1
    assert (
        client.patch(
            f"{API}/friends/requests/{fid}", headers=headers("tiziano"), json={"status": "DECLINED"}
        ).status_code
        == 409
    )
    for pos in (-1, 228001, 1.5, True):
        assert (
            client.put(
                f"{API}/users/me/listening",
                headers=headers(),
                json={"song_id": "s42", "state": "PLAYING", "position_ms": pos},
            ).status_code
            == 422
        )
    client.patch(
        f"{API}/users/me/settings", headers=headers(), json={"profile_visibility": "PRIVATE"}
    )
    assert client.get(f"{API}/friends", headers=headers("tiziano")).json()["items"] == []
    client.patch(
        f"{API}/users/me/settings", headers=headers(), json={"profile_visibility": "FRIENDS_ONLY"}
    )
    assert client.get(path, headers=headers("tiziano")).status_code == 200
    assert client.get(path, headers=headers("aldo")).status_code == 404
    store = client.app.state.listening
    if hasattr(store, "client"):
        store.client.pexpire(store.key(owner), 1)
        time.sleep(0.02)
    else:
        monkeypatch.setattr("app.listening.monotonic", lambda: float("inf"))
    assert client.get(path, headers=headers("tiziano")).json()["currently_listening"] is None
    assert client.delete(f"{API}/users/me/listening", headers=headers()).content == b""
    assert client.delete(f"{API}/friends/{fid}", headers=headers("aldo")).status_code == 404
    assert client.delete(f"{API}/friends/{fid}", headers=headers()).status_code == 204
    assert client.get(path, headers=headers("tiziano")).status_code == 404


def test_routing_consent_and_explicit_unavailable(client, settings):
    register(client)
    path = f"{API}/edge/discover"
    assert (
        client.post(path, headers=headers(), json={}).json()["error"]["code"]
        == "LIVE_SERVICE_NOT_CONFIGURED"
    )
    assert client.post(path, headers=headers(), json={"lat": 41.9, "lon": 12.5}).status_code == 403
    for body in ({"lat": 100, "lon": 12}, {"lat": 41}, {"region": "rome", "lat": 41, "lon": 12}):
        assert client.post(path, headers=headers(), json=body).status_code == 422
    client.patch(f"{API}/users/me/settings", headers=headers(), json={"discovery_enabled": True})
    settings.fallback_url = "http://localhost:8001/api/v1"
    response = client.post(path, headers=headers(), json={"lat": 41.9, "lon": 12.5}).json()
    assert response["edge_id"] is None and response["edge_url"] is None
    assert response["fallback_url"] == settings.fallback_url
    settings.edge_id, settings.edge_url, settings.edge_region = (
        "edge-01",
        "http://localhost:8002/api/v1",
        "rome",
    )
    assert (
        client.post(path, headers=headers(), json={"region": "rome"}).json()["edge_id"] == "edge-01"
    )
    assert client.post(path, headers=headers(), json={"region": "milan"}).json()["edge_id"] is None
    assert (
        client.get(f"{API}/jams/j10/route", headers=headers()).json()["error"]["code"]
        == "REGISTRY_NOT_CONFIGURED"
    )


def test_persistence_and_migration_round_trip(client, settings):
    user_id = register(client)
    client.post(f"{API}/playlists", headers=headers(), json={"name": "Persisted"})
    with TestClient(create_app(settings)) as second:
        assert (
            second.get(f"{API}/users/me", headers=headers()).json()["profile"]["user_id"] == user_id
        )
        assert (
            second.get(f"{API}/playlists", headers=headers()).json()["items"][0]["name"]
            == "Persisted"
        )
    cfg = AlembicConfig(str(Path(__file__).resolve().parents[1] / "alembic.ini"))
    command.check(cfg)
    command.downgrade(cfg, "base")
    assert client.get("/readyz").status_code == 503
    command.upgrade(cfg, "head")
    assert client.get("/readyz").status_code == 200


def test_parallel_playlist_additions_have_unique_positions(client):
    register(client)
    playlist_id = client.post(
        f"{API}/playlists", headers=headers(), json={"name": "Concurrent"}
    ).json()["playlist"]["playlist_id"]
    path = f"{API}/playlists/{playlist_id}"

    def add(_):
        return client.post(path + "/items", headers=headers(), json={"song_id": "s42"})

    with ThreadPoolExecutor(max_workers=4) as executor:
        results = list(executor.map(add, range(8)))
    assert all(r.status_code == 201 for r in results)
    assert [i["position"] for i in client.get(path, headers=headers()).json()["items"]] == list(
        range(8)
    )


def test_production_cannot_use_dev_auth():
    with pytest.raises(ValidationError):
        Config(_env_file=None, app_env="production", auth_mode="dev")
    with pytest.raises(ValidationError):
        Config(
            _env_file=None, app_env="production", auth_mode="firebase", firebase_project_id="test"
        )


def test_firebase_mode_never_accepts_dev_tokens(settings):
    config = settings.model_copy(update={"auth_mode": "firebase"})
    with TestClient(create_app(config)) as client:
        assert client.get("/readyz").status_code == 503
        result = client.get(f"{API}/songs", headers=headers())
        assert result.status_code == 503 and result.json()["error"]["code"] == "AUTH_NOT_CONFIGURED"


def test_firebase_dependency_uses_verified_uid(settings):
    class Verifier:
        def verify(self, token):
            assert token == "firebase-test-token"
            return "firebase-test-uid"

        def close(self):
            pass

    config = settings.model_copy(update={"auth_mode": "firebase"})
    with TestClient(create_app(config)) as client:
        client.app.state.verifier = Verifier()
        auth = {"Authorization": "Bearer firebase-test-token"}
        result = client.put(
            f"{API}/users/me",
            headers=auth,
            json={"username": "firebase_user", "display_name": "Verified"},
        )
        assert result.status_code == 201
        assert (
            client.get(f"{API}/users/me", headers=auth).json()["profile"]
            == result.json()["profile"]
        )


def test_published_contract_matches_app_and_patch_semantics(client):
    schema = client.get("/openapi.json").json()
    published = Path(__file__).resolve().parents[1] / "openapi.json"
    assert schema == json.loads(published.read_text())
    definitions = schema["components"]["schemas"]
    profile_patch = definitions["ProfilePatch"]
    assert profile_patch["minProperties"] == 1
    assert profile_patch["additionalProperties"] is False
    assert profile_patch["properties"]["display_name"]["type"] == "string"
    assert {"type": "null"} in profile_patch["properties"]["status"]["anyOf"]
    song = definitions["Song"]
    assert set(song["required"]) == set(song["properties"])

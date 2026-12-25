import time
from concurrent.futures import ThreadPoolExecutor

import pytest
from fastapi.testclient import TestClient

from app.main import create_app
from tests.conftest import headers, register

pytestmark = pytest.mark.integration
API = "/api/v1"


def test_redis_shares_state_across_api_instances_and_expires(client, settings):
    register(client)
    client.app.state.listening.ttl = 1
    result = client.put(
        f"{API}/users/me/listening",
        headers=headers(),
        json={"song_id": "s42", "state": "PLAYING", "position_ms": 1000},
    )
    assert result.status_code == 200
    with TestClient(create_app(settings)) as other:
        assert (
            other.get(f"{API}/users/me", headers=headers()).json()["currently_listening"]["song"][
                "song_id"
            ]
            == "s42"
        )
        time.sleep(1.05)
        assert other.get(f"{API}/users/me", headers=headers()).json()["currently_listening"] is None
        client.put(
            f"{API}/users/me/listening",
            headers=headers(),
            json={"song_id": "s43", "state": "PAUSED", "position_ms": 0},
        )
        assert other.delete(f"{API}/users/me/listening", headers=headers()).status_code == 204
        assert (
            client.get(f"{API}/users/me", headers=headers()).json()["currently_listening"] is None
        )


def test_concurrent_profile_bootstrap_uses_one_identity(client):
    def create(_):
        return client.put(
            f"{API}/users/me",
            headers=headers(),
            json={"username": "chrision", "display_name": "Chrision"},
        )

    with ThreadPoolExecutor(max_workers=4) as executor:
        results = list(executor.map(create, range(4)))
    assert [r.status_code for r in results].count(201) == 1
    assert all(r.status_code in (200, 201) for r in results)
    assert len({r.json()["profile"]["user_id"] for r in results}) == 1


def test_concurrent_friend_requests_are_idempotent(client):
    register(client)
    recipient = register(client, "tiziano")

    def create(_):
        return client.post(
            f"{API}/friends/requests", headers=headers(), json={"target_user_id": recipient}
        )

    with ThreadPoolExecutor(max_workers=4) as executor:
        results = list(executor.map(create, range(4)))
    assert [r.status_code for r in results].count(201) == 1
    assert all(r.status_code in (200, 201) for r in results)
    assert len({r.json()["friendship_id"] for r in results}) == 1

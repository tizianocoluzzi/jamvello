"""Opt-in end-to-end check using a dedicated Firebase user and registered licensed track."""

import os
import time
from datetime import UTC, datetime
from pathlib import Path
from tempfile import TemporaryFile
from urllib.parse import urlparse
from uuid import uuid4

import httpx
import pytest

pytestmark = pytest.mark.live_cloud


def test_firebase_playlist_and_gcs_range_playback():
    base = os.environ.get("JAMVELLO_LIVE_API_URL", "").rstrip("/")
    token_file = os.environ.get("JAMVELLO_LIVE_TOKEN_FILE")
    song_id = os.environ.get("JAMVELLO_LIVE_SONG_ID")
    if not base or not token_file or not song_id:
        pytest.fail("Set JAMVELLO_LIVE_API_URL, JAMVELLO_LIVE_TOKEN_FILE and JAMVELLO_LIVE_SONG_ID")
    parsed = urlparse(base)
    if parsed.scheme != "https" and not (
        parsed.scheme == "http" and parsed.hostname in {"localhost", "127.0.0.1"}
    ):
        pytest.fail("Use HTTPS or a loopback API URL")
    token = Path(token_file).read_text().strip()
    if not token or token.startswith("dev-"):
        pytest.fail("Use a Firebase ID token for a dedicated integration-test user")
    playlist_id = None
    try:
        with httpx.Client(base_url=base + "/", timeout=30) as api:
            assert api.get("songs").status_code == 401
            api.headers["Authorization"] = f"Bearer {token}"
            result = api.put(
                "users/me",
                json={
                    "username": f"cloudtest_{uuid4().hex[:8]}",
                    "display_name": "Cloud integration test",
                },
            )
            assert result.status_code in (200, 201)
            user_id = result.json()["profile"]["user_id"]
            assert api.get("users/me").json()["profile"]["user_id"] == user_id
            assert api.get(f"songs/{song_id}").status_code == 200
            try:
                result = api.post("playlists", json={"name": "Cloud integration test"})
                assert result.status_code == 201
                playlist_id = result.json()["playlist"]["playlist_id"]
                assert (
                    api.post(
                        f"playlists/{playlist_id}/items", json={"song_id": song_id}
                    ).status_code
                    == 201
                )
                response = api.get(f"songs/{song_id}/playback")
                assert response.status_code == 200
                assert response.headers["cache-control"] == "no-store"
                grant = response.json()
                assert grant["source"] == "CLOUD" and grant["fallback_url"] is None
                assert grant["protocol"] == "HTTPS_PROGRESSIVE" and grant["range_supported"]
                assert urlparse(grant["url"]).scheme == "https"
                assert urlparse(grant["url"]).hostname == "storage.googleapis.com"
                assert 0 < grant["content_length"] <= 100 * 1024 * 1024
                # Separate client: the Firebase bearer token must never reach the media origin.
                with httpx.Client(timeout=30) as origin, TemporaryFile() as audio:
                    with origin.stream("GET", grant["url"]) as full:
                        assert full.status_code == 200
                        assert full.headers["content-type"].split(";")[0] == "audio/mp4"
                        for chunk in full.iter_bytes():
                            audio.write(chunk)
                            assert audio.tell() <= grant["content_length"]
                    total = audio.tell()
                    assert total == grant["content_length"]
                    for start in (0, total // 2, max(0, total - 128), 0):
                        end = min(start + 127, total - 1)
                        part = origin.get(grant["url"], headers={"Range": f"bytes={start}-{end}"})
                        assert part.status_code == 206
                        assert part.headers["content-range"] == f"bytes {start}-{end}/{total}"
                        audio.seek(start)
                        assert part.content == audio.read(end - start + 1)
                    outside = origin.get(grant["url"], headers={"Range": f"bytes={total}-"})
                    assert outside.status_code == 416
                    assert outside.headers["content-range"] == f"bytes */{total}"
                    if os.environ.get("JAMVELLO_TEST_EXPIRY") == "1":
                        expiry = datetime.fromisoformat(grant["expires_at"].replace("Z", "+00:00"))
                        remaining = (expiry - datetime.now(UTC)).total_seconds()
                        assert remaining <= 5, "Start the test API with PLAYBACK_TTL_SECONDS=5"
                        time.sleep(max(0, remaining) + 1)
                        assert origin.get(grant["url"]).status_code in (401, 403)
            finally:
                if playlist_id:
                    assert api.delete(f"playlists/{playlist_id}").status_code == 204
    except httpx.HTTPError:
        # HTTP exceptions may embed the signed URL; keep credentials out of test output.
        pytest.fail("Live HTTP request failed; check API/storage connectivity", pytrace=False)

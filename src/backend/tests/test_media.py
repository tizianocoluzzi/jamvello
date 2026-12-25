from datetime import UTC, datetime, timedelta
from io import BytesIO
from pathlib import Path
from unittest.mock import Mock
from urllib.parse import parse_qs, urlparse

import pytest
from google.api_core.exceptions import NotFound, ServiceUnavailable
from google.auth.credentials import AnonymousCredentials, Signing
from google.auth.exceptions import DefaultCredentialsError
from google.cloud import storage

from app import models as m
from app.db import session_for
from app.media import GCSMedia
from scripts.media import inspect_m4a
from scripts.media import register as register_media
from tests.conftest import headers

TONE = Path(__file__).parent / "fixtures" / "tone.m4a"


@pytest.fixture
def storage_blob():
    data = TONE.read_bytes()
    blob = Mock(
        size=len(data), generation=1234567890123456, content_type="audio/mp4", content_encoding=None
    )
    blob.generate_signed_url.return_value = (
        "https://storage.googleapis.com/test-bucket/tone.m4a?test-grant"
    )
    blob.download_to_file.side_effect = lambda file, **kwargs: file.write(data)
    return blob


@pytest.fixture
def media_store(client, settings, storage_blob):
    settings.gcs_bucket = "test-bucket"
    store = GCSMedia(settings)
    store.client = Mock()
    store.client.bucket.return_value.blob.return_value = storage_blob
    client.app.state.media = store
    return store


def approve_media(client, media_store):
    with session_for(client.app.state.engine) as db:
        return register_media(db, media_store, "s42", "tracks/tone.m4a", "Generated test tone")


def test_registration_checks_real_m4a_and_is_idempotent(client, media_store, storage_blob):
    first = approve_media(client, media_store)
    second = approve_media(client, media_store)
    assert first.asset_version == second.asset_version
    assert first.object_generation == storage_blob.generation
    assert first.content_length == TONE.stat().st_size
    with session_for(client.app.state.engine) as db:
        assert 1000 <= db.get(m.Song, "s42").duration_ms < 1200
    storage_blob.generation += 1
    changed = approve_media(client, media_store)
    assert changed.asset_version != first.asset_version
    assert (
        storage_blob.download_to_file.call_args.kwargs["if_generation_match"]
        == storage_blob.generation
    )


def test_playback_grant_is_versioned_cloud_get_without_signed_range(
    client, media_store, storage_blob
):
    asset = approve_media(client, media_store)
    result = client.get("/api/v1/songs/s42/playback?edge_id=edge-01", headers=headers())
    assert result.status_code == 200
    grant = result.json()
    assert grant["song_id"] == "s42" and grant["asset_version"] == asset.asset_version
    assert grant["source"] == "CLOUD" and grant["fallback_url"] is None
    assert grant["mime_type"] == "audio/mp4" and grant["codec"] == "aac-lc"
    assert grant["range_supported"] and grant["content_length"] == storage_blob.size
    assert result.headers["cache-control"] == "no-store"
    expiry = datetime.fromisoformat(grant["expires_at"].replace("Z", "+00:00"))
    assert 0 < (expiry - datetime.now(UTC)).total_seconds() <= 600
    storage_blob.generate_signed_url.assert_called_once_with(
        version="v4",
        expiration=expiry,
        method="GET",
        generation=asset.object_generation,
        response_type="audio/mp4",
    )
    assert media_store.client.bucket.call_args.args == ("test-bucket",)
    assert (
        media_store.client.bucket.return_value.blob.call_args.kwargs["generation"]
        == asset.object_generation
    )
    assert client.get("/api/v1/songs/s42/playback").status_code == 401


@pytest.mark.parametrize(
    "changes, expected",
    [
        ({"distribution_allowed": False}, 403),
        ({"rights_reference": ""}, 403),
        ({"rights_expires_at": datetime.now(UTC) - timedelta(seconds=1)}, 403),
        ({"available": False}, 404),
        ({"bucket": "another-bucket"}, 503),
    ],
)
def test_media_policy_blocks_signing(client, media_store, storage_blob, changes, expected):
    approve_media(client, media_store)
    with session_for(client.app.state.engine) as db:
        media = db.get(m.SongMedia, "s42")
        for key, value in changes.items():
            setattr(media, key, value)
        db.commit()
    result = client.get("/api/v1/songs/s42/playback", headers=headers())
    assert result.status_code == expected
    storage_blob.generate_signed_url.assert_not_called()


def test_grant_cannot_outlive_distribution_rights(client, media_store, storage_blob):
    expiry = (datetime.now(UTC) + timedelta(seconds=20)).replace(microsecond=0)
    with session_for(client.app.state.engine) as db:
        register_media(db, media_store, "s42", "tracks/tone.m4a", "Test rights", expiry)
    response = client.get("/api/v1/songs/s42/playback", headers=headers())
    assert response.status_code == 200
    assert storage_blob.generate_signed_url.call_args.kwargs["expiration"] == expiry


@pytest.mark.parametrize(
    "error, expected",
    [
        (NotFound("missing version"), 404),
        (ServiceUnavailable("offline"), 503),
        (DefaultCredentialsError("missing"), 503),
    ],
)
def test_storage_failures_do_not_leak_details(client, media_store, storage_blob, error, expected):
    approve_media(client, media_store)
    storage_blob.reload.side_effect = error
    result = client.get("/api/v1/songs/s42/playback", headers=headers())
    assert result.status_code == expected
    assert "test-bucket" not in result.text
    storage_blob.generate_signed_url.assert_not_called()


@pytest.mark.parametrize(
    "attribute, value",
    [
        ("content_encoding", "gzip"),
        ("content_type", "audio/mpeg"),
        ("size", 1),
    ],
)
def test_storage_metadata_must_match_registered_media(
    client, media_store, storage_blob, attribute, value
):
    approve_media(client, media_store)
    setattr(storage_blob, attribute, value)
    assert client.get("/api/v1/songs/s42/playback", headers=headers()).status_code == 503
    storage_blob.generate_signed_url.assert_not_called()


def test_registration_rejects_invalid_audio_and_rights(client, media_store, storage_blob):
    with pytest.raises(ValueError):
        inspect_m4a(BytesIO(b"not audio"))
    with session_for(client.app.state.engine) as db:
        for reference, expiry in [
            ("", None),
            ("Approved", datetime.now(UTC) - timedelta(days=1)),
            ("Approved", datetime.now()),
        ]:
            with pytest.raises(ValueError):
                register_media(db, media_store, "s42", "tone.m4a", reference, expiry)
        assert db.get(m.SongMedia, "s42") is None


def test_index_at_end_is_not_approved():
    # Real AAC fixture with top-level boxes reordered to exercise progressive-playback validation.
    data = TONE.read_bytes()
    boxes, offset = [], 0
    while offset < len(data):
        size = int.from_bytes(data[offset : offset + 4])
        boxes.append(data[offset : offset + size])
        offset += size
    reordered = b"".join(b for b in boxes if b[4:8] != b"moov")
    reordered += b"".join(b for b in boxes if b[4:8] == b"moov")
    with pytest.raises(ValueError, match="index to the front"):
        inspect_m4a(BytesIO(reordered))


def test_real_google_url_builder_preserves_version_and_range_freedom(client, media_store):
    class TestCredentials(AnonymousCredentials, Signing):
        def sign_bytes(self, message):
            return b"test-only-signature"

        @property
        def signer_email(self):
            return "signer@test.iam.gserviceaccount.com"

        @property
        def signer(self):
            return self

    asset = approve_media(client, media_store)
    sdk_client = storage.Client(project="test", credentials=TestCredentials())
    blob = sdk_client.bucket("test-bucket").blob(
        asset.object_name, generation=asset.object_generation
    )
    blob._properties.update(size=str(asset.content_length), contentType="audio/mp4")
    media_store.object = Mock(return_value=blob)
    try:
        response = client.get("/api/v1/songs/s42/playback", headers=headers())
        assert response.status_code == 200
        parsed = urlparse(response.json()["url"])
        query = parse_qs(parsed.query)
        assert parsed.scheme == "https" and parsed.hostname == "storage.googleapis.com"
        assert query["generation"] == [str(asset.object_generation)]
        assert query["X-Goog-SignedHeaders"] == ["host"]
        assert query["response-content-type"] == ["audio/mp4"]
        assert 0 < int(query["X-Goog-Expires"][0]) <= 600
    finally:
        sdk_client.close()

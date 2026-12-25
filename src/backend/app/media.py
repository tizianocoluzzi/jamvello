from datetime import UTC, datetime, timedelta
from functools import cached_property

import google.auth
from google.api_core.exceptions import GoogleAPIError, NotFound
from google.api_core.retry import Retry
from google.auth import impersonated_credentials
from google.auth.credentials import Signing
from google.auth.exceptions import GoogleAuthError
from google.cloud import storage
from requests.exceptions import RequestException

from app.errors import fail
from app.schemas import PlaybackGrant


def as_utc(value):
    # SQLite drops the timezone from DateTime columns; PostgreSQL retains it.
    return value.replace(tzinfo=UTC) if value.tzinfo is None else value.astimezone(UTC)


class GCSMedia:
    def __init__(self, config):
        self.config = config

    @cached_property
    def client(self):
        credentials, project = google.auth.default(
            scopes=["https://www.googleapis.com/auth/cloud-platform"]
        )
        if self.config.gcs_signing_service_account:
            credentials = impersonated_credentials.Credentials(
                source_credentials=credentials,
                target_principal=self.config.gcs_signing_service_account,
                target_scopes=["https://www.googleapis.com/auth/devstorage.read_only"],
            )
        if not isinstance(credentials, Signing):
            fail(503, "MEDIA_SIGNING_NOT_CONFIGURED", "Configure a GCS signing service account")
        return storage.Client(
            project=self.config.firebase_project_id or project, credentials=credentials
        )

    def object(self, object_name, generation=None):
        blob = self.client.bucket(self.config.gcs_bucket).blob(object_name, generation=generation)
        blob.reload(timeout=5, retry=Retry(deadline=5))
        return blob

    @staticmethod
    def validate_object(blob):
        if blob.content_type != "audio/mp4" or blob.content_encoding:
            fail(503, "INVALID_MEDIA", "Media must be uncompressed audio/mp4")
        if not blob.size or not blob.generation:
            fail(503, "INVALID_MEDIA", "Media object has no content or generation")

    def grant(self, media):
        now = datetime.now(UTC)
        if not media.distribution_allowed or not media.rights_reference.strip():
            fail(403, "PLAYBACK_FORBIDDEN", "This track is not approved for distribution")
        if media.rights_expires_at and as_utc(media.rights_expires_at) <= now:
            fail(403, "PLAYBACK_FORBIDDEN", "Distribution rights have expired")
        if not media.available:
            fail(404, "TRACK_UNAVAILABLE", "This track is unavailable")
        if media.bucket != self.config.gcs_bucket:
            fail(503, "MEDIA_NOT_CONFIGURED", "The registered media bucket is not configured")
        try:
            blob = self.object(media.object_name, media.object_generation)
            self.validate_object(blob)
            if blob.size != media.content_length or int(blob.generation) != media.object_generation:
                fail(503, "INVALID_MEDIA", "Registered media metadata does not match storage")
            now = datetime.now(UTC)
            expires = now + timedelta(seconds=self.config.playback_ttl_seconds)
            if media.rights_expires_at:
                expires = min(expires, as_utc(media.rights_expires_at))
            expires = expires.replace(microsecond=0)
            if expires <= now:
                fail(403, "PLAYBACK_FORBIDDEN", "Distribution rights are expiring")
            url = blob.generate_signed_url(
                version="v4",
                expiration=expires,
                method="GET",
                generation=media.object_generation,
                response_type="audio/mp4",
            )
            if expires <= datetime.now(UTC):
                fail(
                    503, "MEDIA_UNAVAILABLE", "Media signing took too long; retry for a fresh grant"
                )
        except NotFound:
            fail(404, "TRACK_UNAVAILABLE", "The registered media version is unavailable")
        except (GoogleAPIError, GoogleAuthError, RequestException, ValueError, TypeError):
            fail(503, "MEDIA_UNAVAILABLE", "Media storage or signing is unavailable")
        return PlaybackGrant(
            song_id=media.song_id,
            asset_version=media.asset_version,
            protocol="HTTPS_PROGRESSIVE",
            source="CLOUD",
            url=url,
            fallback_url=None,
            expires_at=expires,
            mime_type="audio/mp4",
            codec="aac-lc",
            content_length=media.content_length,
            range_supported=True,
        )

    def close(self):
        if client := self.__dict__.get("client"):
            client.close()

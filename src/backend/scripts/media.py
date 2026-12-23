"""Register approved, immutable GCS audio; this is an operator command, not a public API."""

import argparse
import struct
from datetime import UTC, datetime
from tempfile import TemporaryFile

from google.api_core.retry import Retry
from mutagen import MutagenError
from mutagen.mp4 import MP4

from app.config import Config
from app.db import make_engine, session_for
from app.errors import APIError
from app.media import GCSMedia
from app.models import Song, SongMedia, new_id


def inspect_m4a(file):
    file.seek(0, 2)
    length = file.tell()
    position, atoms = 0, []
    while position < length:
        file.seek(position)
        header = file.read(8)
        if len(header) != 8:
            raise ValueError("Invalid M4A atom header")
        size, kind = struct.unpack(">I4s", header)
        header_length = 8
        if size == 1:
            extended = file.read(8)
            if len(extended) != 8:
                raise ValueError("Invalid extended M4A atom")
            size, header_length = struct.unpack(">Q", extended)[0], 16
        elif size == 0:
            size = length - position
        if size < header_length or position + size > length:
            raise ValueError("Invalid M4A atom size")
        atoms.append(kind)
        position += size
    if b"moov" not in atoms or b"mdat" not in atoms or b"moof" in atoms:
        raise ValueError("Expected a non-fragmented M4A with an index and audio data")
    if atoms.index(b"moov") > atoms.index(b"mdat"):
        raise ValueError("Move the M4A index to the front (ffmpeg -movflags +faststart)")
    file.seek(0)
    try:
        info = MP4(file).info
    except MutagenError as exc:
        raise ValueError("Invalid M4A audio") from exc
    if info.codec != "mp4a.40.2" or info.length <= 0:
        raise ValueError("Expected AAC-LC audio with a positive duration")
    return round(info.length * 1000)


def register(db, media_store, song_id, object_name, rights_reference, rights_expires_at=None):
    song = db.get(Song, song_id)
    if song is None:
        raise ValueError("Song not found; create catalog metadata first")
    if not rights_reference.strip():
        raise ValueError("A distribution-rights reference is required")
    if rights_expires_at and (
        rights_expires_at.tzinfo is None or rights_expires_at <= datetime.now(UTC)
    ):
        raise ValueError("Rights expiry must be a future timestamp with a timezone")
    blob = media_store.object(object_name)
    media_store.validate_object(blob)
    if blob.size > 100 * 1024 * 1024:
        raise ValueError("Media registration is limited to 100 MiB per track")
    with TemporaryFile() as file:
        blob.download_to_file(
            file,
            if_generation_match=int(blob.generation),
            raw_download=True,
            timeout=30,
            retry=Retry(deadline=30),
        )
        if file.tell() != blob.size:
            raise ValueError("Downloaded media length differs from storage metadata")
        duration_ms = inspect_m4a(file)
    media = db.get(SongMedia, song_id)
    identity = (media_store.config.gcs_bucket, object_name, int(blob.generation))
    if media is None:
        media = SongMedia(song_id=song_id)
        db.add(media)
    if (media.bucket, media.object_name, media.object_generation) != identity:
        media.asset_version = new_id()
    media.bucket, media.object_name, media.object_generation = identity
    media.content_length = blob.size
    media.rights_reference = rights_reference.strip()
    media.rights_expires_at = rights_expires_at
    media.distribution_allowed = True
    media.available = True
    song.duration_ms = duration_ms
    db.commit()
    return media


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    subcommands = parser.add_subparsers(dest="command", required=True)
    add = subcommands.add_parser("register")
    add.add_argument("--song-id", required=True)
    add.add_argument("--object-name", required=True)
    add.add_argument("--rights-reference", required=True)
    add.add_argument("--approve-distribution", action="store_true", required=True)
    add.add_argument("--rights-expires-at", type=datetime.fromisoformat)
    disable = subcommands.add_parser("disable")
    disable.add_argument("--song-id", required=True)
    args = parser.parse_args()
    config = Config()
    engine = make_engine(config.database_url)
    store = GCSMedia(config)
    try:
        with session_for(engine) as db:
            if args.command == "disable":
                media = db.get(SongMedia, args.song_id)
                if media is None:
                    raise ValueError("No media registered for this song")
                media.available = media.distribution_allowed = False
                db.commit()
                print(
                    "Track disabled; previously issued URLs expire within their original lifetime"
                )
            else:
                if not config.gcs_bucket:
                    raise ValueError("Set GCS_BUCKET before registering media")
                media = register(
                    db,
                    store,
                    args.song_id,
                    args.object_name,
                    args.rights_reference,
                    args.rights_expires_at,
                )
                print(
                    f"Registered {media.song_id}, version {media.asset_version}, "
                    f"{media.content_length} bytes"
                )
    except APIError as exc:
        parser.exit(1, f"{exc.code}: {exc.message}\n")
    except ValueError as exc:
        parser.exit(1, f"{exc}\n")
    finally:
        store.close()
        engine.dispose()


if __name__ == "__main__":
    main()

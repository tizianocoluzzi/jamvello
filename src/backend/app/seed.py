"""Opt-in, idempotent development metadata. No copyrighted audio or fake playback URLs."""

from app import models as m
from app.config import Config
from app.db import make_engine, session_for


def seed(db):
    if not db.get(m.Artist, "a12"):
        db.add(m.Artist(artist_id="a12", name="Demo Artist", image_url=None))
    if not db.get(m.Artist, "a13"):
        db.add(m.Artist(artist_id="a13", name="JamVello Ensemble", image_url=None))
    db.flush()
    if not db.get(m.Album, "al5"):
        db.add(m.Album(album_id="al5", title="City Lights", artist_id="a12", cover_url=None))
    db.flush()
    for values in [
        dict(
            song_id="s42",
            title="Night Drive",
            artist_id="a12",
            album_id="al5",
            genres=["electronic", "ambient"],
            duration_ms=228000,
            track_number=1,
        ),
        dict(
            song_id="s43",
            title="First Light",
            artist_id="a12",
            album_id="al5",
            genres=["ambient"],
            duration_ms=192000,
            track_number=2,
        ),
        dict(
            song_id="s44",
            title="Open Road",
            artist_id="a13",
            album_id=None,
            genres=[],
            duration_ms=180000,
            track_number=1,
        ),
    ]:
        if not db.get(m.Song, values["song_id"]):
            db.add(m.Song(**values))
    db.commit()


def main():
    config = Config()
    if config.app_env == "production":
        raise SystemExit("Demo metadata seeding is disabled in production")
    engine = make_engine(config.database_url)
    with session_for(engine) as db:
        seed(db)
    engine.dispose()
    print("Demo catalog ready: artists a12/a13, album al5, songs s42/s43/s44")


if __name__ == "__main__":
    main()

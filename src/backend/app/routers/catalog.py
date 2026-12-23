from typing import Annotated

from fastapi import APIRouter, Depends, Query, Request
from sqlalchemy import select

from app import models as m
from app import schemas as s
from app.auth import identity
from app.dependencies import DB, Paging
from app.errors import fail
from app.services import album_dto, page, require, song_dto

router = APIRouter(tags=["Catalog"], dependencies=[Depends(identity)])
Search = Annotated[str | None, Query(max_length=200)]


@router.get("/songs", response_model=s.Page[s.Song])
def songs(db: DB, paging: Paging, q: Search = None, genre: Search = None):
    values = db.scalars(select(m.Song)).all()
    if q:
        values = [
            v
            for v in values
            if q.casefold()
            in f"{v.title} {v.artist.name} {v.album.title if v.album else ''}".casefold()
        ]
    if genre:
        values = [v for v in values if genre.casefold() in [g.casefold() for g in v.genres]]
    result = page(values, lambda v: v.song_id, paging, f"songs:{q}:{genre}")
    result["items"] = [song_dto(v) for v in result["items"]]
    return result


@router.get("/songs/{song_id}", response_model=s.Song)
def song(song_id: str, db: DB):
    return song_dto(require(db, m.Song, song_id))


@router.get(
    "/songs/{song_id}/playback",
    response_model=s.PlaybackGrant,
    description=(
        "Authorizes a registered track and returns a short-lived GCS URL. "
        "Edge hints currently use Cloud."
    ),
)
def playback(
    song_id: str,
    request: Request,
    db: DB,
    edge_id: Annotated[str | None, Query(max_length=128)] = None,
):
    require(db, m.Song, song_id)
    media = db.get(m.SongMedia, song_id)
    if request.app.state.media is None or media is None:
        fail(503, "MEDIA_NOT_CONFIGURED", "No media is configured for this track")
    return request.app.state.media.grant(media)


@router.get("/albums", response_model=s.Page[s.AlbumSummary])
def albums(db: DB, paging: Paging, q: Search = None):
    values = db.scalars(select(m.Album)).all()
    if q:
        values = [v for v in values if q.casefold() in f"{v.title} {v.artist.name}".casefold()]
    result = page(values, lambda v: v.album_id, paging, f"albums:{q}")
    result["items"] = [album_dto(v) for v in result["items"]]
    return result


@router.get("/albums/{album_id}", response_model=s.AlbumDetail)
def album(album_id: str, db: DB):
    value = require(db, m.Album, album_id)
    return s.AlbumDetail(
        album=album_dto(value),
        songs=[
            song_dto(v)
            for v in sorted(value.songs, key=lambda v: (v.disc_number, v.track_number, v.song_id))
        ],
    )


@router.get("/artists", response_model=s.Page[s.Artist])
def artists(db: DB, paging: Paging, q: Search = None):
    values = db.scalars(select(m.Artist)).all()
    if q:
        values = [v for v in values if q.casefold() in v.name.casefold()]
    return page(values, lambda v: v.artist_id, paging, f"artists:{q}")


@router.get("/artists/{artist_id}", response_model=s.Artist)
def artist(artist_id: str, db: DB):
    return require(db, m.Artist, artist_id)


@router.get("/artists/{artist_id}/albums", response_model=s.Page[s.AlbumSummary])
def artist_albums(artist_id: str, db: DB, paging: Paging):
    require(db, m.Artist, artist_id)
    values = db.scalars(select(m.Album).where(m.Album.artist_id == artist_id)).all()
    result = page(values, lambda v: v.album_id, paging, f"artist-albums:{artist_id}")
    result["items"] = [album_dto(v) for v in result["items"]]
    return result


@router.get("/artists/{artist_id}/songs", response_model=s.Page[s.Song])
def artist_songs(artist_id: str, db: DB, paging: Paging):
    require(db, m.Artist, artist_id)
    values = db.scalars(select(m.Song).where(m.Song.artist_id == artist_id)).all()
    result = page(values, lambda v: v.song_id, paging, f"artist-songs:{artist_id}")
    result["items"] = [song_dto(v) for v in result["items"]]
    return result

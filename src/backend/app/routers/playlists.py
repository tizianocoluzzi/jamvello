from fastapi import APIRouter, Response
from sqlalchemy import select

from app import models as m
from app import schemas as s
from app.dependencies import DB, CurrentUser, Paging
from app.errors import fail
from app.services import get_playlist, item_dto, page, playlist_detail, playlist_dto, require

router = APIRouter(prefix="/playlists", tags=["Playlists"])


@router.get("", response_model=s.Page[s.Playlist])
def playlists(db: DB, me: CurrentUser, paging: Paging):
    values = db.scalars(select(m.Playlist).where(m.Playlist.owner_id == me.user_id)).all()
    result = page(values, lambda p: p.playlist_id, paging, f"playlists:{me.user_id}")
    result["items"] = [playlist_dto(p) for p in result["items"]]
    return result


@router.post("", response_model=s.PlaylistDetail, status_code=201)
def create_playlist(body: s.PlaylistCreate, db: DB, me: CurrentUser):
    playlist = m.Playlist(owner_id=me.user_id, **body.model_dump())
    db.add(playlist)
    db.commit()
    return playlist_detail(playlist)


@router.get("/{playlist_id}", response_model=s.PlaylistDetail)
def get_detail(playlist_id: str, db: DB, me: CurrentUser):
    return playlist_detail(get_playlist(db, me, playlist_id))


@router.patch("/{playlist_id}", response_model=s.PlaylistDetail)
def patch_playlist(playlist_id: str, body: s.PlaylistPatch, db: DB, me: CurrentUser):
    playlist = get_playlist(db, me, playlist_id, write=True)
    values = body.model_dump(exclude_unset=True)
    if "item_ids" in values:
        order = values.pop("item_ids")
        items = {i.item_id: i for i in playlist.items}
        if len(order) != len(set(order)) or set(order) != set(items):
            fail(422, "INVALID_ORDER", "item_ids must contain every playlist item exactly once")
        for position, item_id in enumerate(order):
            items[item_id].position = position
    for key, value in values.items():
        setattr(playlist, key, value)
    playlist.updated_at = m.now()
    db.commit()
    return playlist_detail(playlist)


@router.delete("/{playlist_id}", status_code=204)
def delete_playlist(playlist_id: str, db: DB, me: CurrentUser):
    db.delete(get_playlist(db, me, playlist_id, write=True))
    db.commit()
    return Response(status_code=204)


@router.post("/{playlist_id}/items", response_model=s.PlaylistItem, status_code=201)
def add_item(playlist_id: str, body: s.AddSong, db: DB, me: CurrentUser):
    playlist = get_playlist(db, me, playlist_id, write=True)
    if len(playlist.items) >= 500:
        fail(409, "PLAYLIST_FULL", "Starter playlists are limited to 500 items")
    song = require(db, m.Song, body.song_id)
    item = m.PlaylistItem(song=song, position=len(playlist.items))
    playlist.items.append(item)
    playlist.updated_at = m.now()
    db.commit()
    return item_dto(item)


@router.delete("/{playlist_id}/items/{item_id}", status_code=204)
def remove_item(playlist_id: str, item_id: str, db: DB, me: CurrentUser):
    playlist = get_playlist(db, me, playlist_id, write=True)
    item = next((i for i in playlist.items if i.item_id == item_id), None)
    if item is None:
        fail(404, "NOT_FOUND", "Playlist item not found")
    playlist.items.remove(item)
    for position, remaining in enumerate(sorted(playlist.items, key=lambda i: i.position)):
        remaining.position = position
    playlist.updated_at = m.now()
    db.commit()
    return Response(status_code=204)

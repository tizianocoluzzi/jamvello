import base64
import binascii
import json

from sqlalchemy import or_, select

from app import models as m
from app import schemas as s
from app.dependencies import Pagination
from app.errors import fail


def require(db, model, resource_id):
    value = db.get(model, resource_id)
    if value is None:
        fail(404, "NOT_FOUND", "Resource not found")
    return value


def song_dto(song):
    return s.Song(
        song_id=song.song_id,
        title=song.title,
        artist_id=song.artist_id,
        artist=song.artist.name,
        album_id=song.album_id,
        album=song.album.title if song.album else None,
        genres=song.genres,
        duration_ms=song.duration_ms,
        album_cover_url=song.album.cover_url if song.album else None,
    )


def album_dto(album):
    return s.AlbumSummary(
        album_id=album.album_id,
        title=album.title,
        artist_id=album.artist_id,
        artist=album.artist.name,
        cover_url=album.cover_url,
        song_count=len(album.songs),
    )


def page(values, key, paging, scope):
    """Stable keyset cursors for the bounded starter catalog / per-user collections."""
    after = None
    if paging.cursor:
        try:
            data = json.loads(base64.b64decode(paging.cursor, altchars=b"-_", validate=True))
            if not isinstance(data, dict) or data.get("scope") != scope:
                raise ValueError()
            after = data["after"]
            if not isinstance(after, str):
                raise ValueError()
        except (ValueError, KeyError, TypeError, binascii.Error, UnicodeError):
            fail(422, "INVALID_CURSOR", "Cursor does not belong to this collection or filter")
    values = sorted((v for v in values if after is None or key(v) > after), key=key)
    selected = values[: paging.limit]
    cursor = None
    if len(values) > paging.limit:
        cursor = base64.urlsafe_b64encode(
            json.dumps({"scope": scope, "after": key(selected[-1])}).encode()
        ).decode()
    return {"items": selected, "next_cursor": cursor}


def friendship(db, first, second):
    low, high = sorted([first, second])
    return db.scalar(
        select(m.Friendship).where(m.Friendship.pair_low == low, m.Friendship.pair_high == high)
    )


def are_friends(db, first, second):
    relation = friendship(db, first, second)
    return relation is not None and relation.status == "ACCEPTED"


def visible(db, viewer, owner, visibility):
    return (
        viewer == owner
        or visibility == "PUBLIC"
        or visibility == "FRIENDS_ONLY"
        and are_friends(db, viewer, owner)
    )


def listening(request, db, owner, viewer):
    if owner.user_id != viewer.user_id:
        if (
            not owner.share_listening_with_friends
            or not visible(db, viewer.user_id, owner.user_id, owner.profile_visibility)
            or not are_friends(db, owner.user_id, viewer.user_id)
        ):
            return None
    value = request.app.state.listening.get(owner.user_id)
    if value is None:
        return None
    song = db.get(m.Song, value["song_id"])
    return (
        s.NowListening(song=song_dto(song), **{k: v for k, v in value.items() if k != "song_id"})
        if song
        else None
    )


def friend_page(request, db, me, status, paging):
    relations = db.scalars(
        select(m.Friendship).where(
            or_(m.Friendship.requester_id == me.user_id, m.Friendship.recipient_id == me.user_id),
            m.Friendship.status == status,
        )
    ).all()
    views = []
    for relation in relations:
        other_id = (
            relation.recipient_id if relation.requester_id == me.user_id else relation.requester_id
        )
        other = db.get(m.User, other_id)
        if visible(db, me.user_id, other_id, other.profile_visibility):
            views.append(
                s.FriendView(
                    friendship=s.Friendship.model_validate(relation),
                    profile=s.User.model_validate(other),
                    currently_listening=listening(request, db, other, me),
                )
            )
    return page(
        views, lambda v: v.friendship.friendship_id, paging, f"friends:{me.user_id}:{status}"
    )


def me_dto(request, db, me):
    return s.Me(
        profile=s.User.model_validate(me),
        settings=s.Settings.model_validate(me),
        currently_listening=listening(request, db, me, me),
        statistics=None,
        friends=friend_page(request, db, me, "ACCEPTED", Pagination()),
    )


def apply_profile(user, body):
    values = body.model_dump(exclude_unset=True)
    if "avatar_key" in values:
        # No approved object registry exists yet; reject foreign keys instead of trusting URLs.
        if values.pop("avatar_key") is not None:
            fail(422, "AVATAR_NOT_APPROVED", "No avatar assets are approved yet; use null")
        user.avatar_url = None
    for key, value in values.items():
        setattr(user, key, value)


def playlist_dto(playlist):
    return s.Playlist(
        playlist_id=playlist.playlist_id,
        owner_id=playlist.owner_id,
        name=playlist.name,
        description=playlist.description,
        visibility=playlist.visibility,
        item_count=len(playlist.items),
        updated_at=playlist.updated_at,
    )


def item_dto(item):
    return s.PlaylistItem(item_id=item.item_id, song=song_dto(item.song), position=item.position)


def playlist_detail(playlist):
    return s.PlaylistDetail(
        playlist=playlist_dto(playlist),
        items=[item_dto(i) for i in sorted(playlist.items, key=lambda i: i.position)],
    )


def get_playlist(db, me, playlist_id, write=False):
    statement = select(m.Playlist).where(m.Playlist.playlist_id == playlist_id)
    if write:
        # PostgreSQL serializes all queue edits on the parent row, even when it has no items.
        statement = statement.with_for_update()
    playlist = db.scalar(statement)
    if playlist is None or not visible(db, me.user_id, playlist.owner_id, playlist.visibility):
        fail(404, "NOT_FOUND", "Playlist not found")
    if write and playlist.owner_id != me.user_id:
        fail(403, "FORBIDDEN", "Only the playlist owner can edit")
    return playlist

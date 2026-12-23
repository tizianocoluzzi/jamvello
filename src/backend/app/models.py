from datetime import UTC, datetime
from uuid import uuid4

from sqlalchemy import (
    JSON,
    BigInteger,
    CheckConstraint,
    DateTime,
    ForeignKey,
    String,
    UniqueConstraint,
)
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db import Base


def new_id():
    return str(uuid4())


def now():
    return datetime.now(UTC).isoformat().replace("+00:00", "Z")


class User(Base):
    __tablename__ = "users"
    user_id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_id)
    firebase_uid: Mapped[str] = mapped_column(String(128), unique=True)
    username: Mapped[str] = mapped_column(String(30), unique=True)
    display_name: Mapped[str] = mapped_column(String(80))
    avatar_url: Mapped[str | None]
    status: Mapped[str | None] = mapped_column(String(200))
    discovery_enabled: Mapped[bool] = mapped_column(default=False)
    profile_visibility: Mapped[str] = mapped_column(default="PRIVATE")
    default_jam_visibility: Mapped[str] = mapped_column(default="PRIVATE")
    queue_policy: Mapped[str] = mapped_column(default="HOST_ONLY")
    share_listening_with_friends: Mapped[bool] = mapped_column(default=False)
    collect_listening_statistics: Mapped[bool] = mapped_column(default=False)


class Artist(Base):
    __tablename__ = "artists"
    artist_id: Mapped[str] = mapped_column(String(36), primary_key=True)
    name: Mapped[str]
    image_url: Mapped[str | None]


class Album(Base):
    __tablename__ = "albums"
    album_id: Mapped[str] = mapped_column(String(36), primary_key=True)
    title: Mapped[str]
    artist_id: Mapped[str] = mapped_column(ForeignKey("artists.artist_id"))
    cover_url: Mapped[str | None]
    artist: Mapped[Artist] = relationship()
    songs: Mapped[list["Song"]] = relationship(back_populates="album")


class Song(Base):
    __tablename__ = "songs"
    __table_args__ = (CheckConstraint("duration_ms >= 0"),)
    song_id: Mapped[str] = mapped_column(String(36), primary_key=True)
    title: Mapped[str]
    artist_id: Mapped[str] = mapped_column(ForeignKey("artists.artist_id"))
    album_id: Mapped[str | None] = mapped_column(ForeignKey("albums.album_id"))
    genres: Mapped[list[str]] = mapped_column(JSON, default=list)
    duration_ms: Mapped[int]
    disc_number: Mapped[int] = mapped_column(default=1)
    track_number: Mapped[int] = mapped_column(default=1)
    artist: Mapped[Artist] = relationship()
    album: Mapped[Album | None] = relationship(back_populates="songs")


class SongMedia(Base):
    __tablename__ = "song_media"
    __table_args__ = (
        CheckConstraint("content_length > 0"),
        CheckConstraint("object_generation > 0"),
    )
    song_id: Mapped[str] = mapped_column(ForeignKey("songs.song_id"), primary_key=True)
    asset_version: Mapped[str] = mapped_column(String(36), default=new_id)
    bucket: Mapped[str]
    object_name: Mapped[str]
    object_generation: Mapped[int] = mapped_column(BigInteger)
    content_length: Mapped[int] = mapped_column(BigInteger)
    rights_reference: Mapped[str]
    distribution_allowed: Mapped[bool] = mapped_column(default=False)
    available: Mapped[bool] = mapped_column(default=False)
    rights_expires_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))


class Playlist(Base):
    __tablename__ = "playlists"
    playlist_id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_id)
    owner_id: Mapped[str] = mapped_column(ForeignKey("users.user_id"), index=True)
    name: Mapped[str]
    description: Mapped[str | None]
    visibility: Mapped[str] = mapped_column(default="PRIVATE")
    updated_at: Mapped[str] = mapped_column(default=now)
    items: Mapped[list["PlaylistItem"]] = relationship(
        cascade="all, delete-orphan", order_by="PlaylistItem.position"
    )


class PlaylistItem(Base):
    __tablename__ = "playlist_items"
    item_id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_id)
    playlist_id: Mapped[str] = mapped_column(
        ForeignKey("playlists.playlist_id", ondelete="CASCADE"), index=True
    )
    song_id: Mapped[str] = mapped_column(ForeignKey("songs.song_id"))
    position: Mapped[int]
    song: Mapped[Song] = relationship()


class Friendship(Base):
    __tablename__ = "friendships"
    __table_args__ = (
        UniqueConstraint("pair_low", "pair_high"),
        CheckConstraint("requester_id <> recipient_id"),
    )
    friendship_id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_id)
    requester_id: Mapped[str] = mapped_column(ForeignKey("users.user_id"), index=True)
    recipient_id: Mapped[str] = mapped_column(ForeignKey("users.user_id"), index=True)
    pair_low: Mapped[str] = mapped_column(String(36))
    pair_high: Mapped[str] = mapped_column(String(36))
    status: Mapped[str] = mapped_column(default="PENDING")
    updated_at: Mapped[str] = mapped_column(default=now)

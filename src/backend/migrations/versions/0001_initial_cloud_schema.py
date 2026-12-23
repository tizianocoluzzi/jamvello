"""initial_cloud_schema"""

import sqlalchemy as sa
from alembic import op

revision = "0001"
down_revision = None
branch_labels = None
depends_on = None


def upgrade():
    op.create_table(
        "artists",
        sa.Column("artist_id", sa.String(length=36), nullable=False),
        sa.Column("name", sa.String(), nullable=False),
        sa.Column("image_url", sa.String(), nullable=True),
        sa.PrimaryKeyConstraint("artist_id"),
    )
    op.create_table(
        "users",
        sa.Column("user_id", sa.String(length=36), nullable=False),
        sa.Column("firebase_uid", sa.String(length=128), nullable=False),
        sa.Column("username", sa.String(length=30), nullable=False),
        sa.Column("display_name", sa.String(length=80), nullable=False),
        sa.Column("avatar_url", sa.String(), nullable=True),
        sa.Column("status", sa.String(length=200), nullable=True),
        sa.Column("discovery_enabled", sa.Boolean(), nullable=False),
        sa.Column("profile_visibility", sa.String(), nullable=False),
        sa.Column("default_jam_visibility", sa.String(), nullable=False),
        sa.Column("queue_policy", sa.String(), nullable=False),
        sa.Column("share_listening_with_friends", sa.Boolean(), nullable=False),
        sa.Column("collect_listening_statistics", sa.Boolean(), nullable=False),
        sa.PrimaryKeyConstraint("user_id"),
        sa.UniqueConstraint("firebase_uid"),
        sa.UniqueConstraint("username"),
    )
    op.create_table(
        "albums",
        sa.Column("album_id", sa.String(length=36), nullable=False),
        sa.Column("title", sa.String(), nullable=False),
        sa.Column("artist_id", sa.String(length=36), nullable=False),
        sa.Column("cover_url", sa.String(), nullable=True),
        sa.ForeignKeyConstraint(
            ["artist_id"],
            ["artists.artist_id"],
        ),
        sa.PrimaryKeyConstraint("album_id"),
    )
    op.create_table(
        "friendships",
        sa.Column("friendship_id", sa.String(length=36), nullable=False),
        sa.Column("requester_id", sa.String(length=36), nullable=False),
        sa.Column("recipient_id", sa.String(length=36), nullable=False),
        sa.Column("pair_low", sa.String(length=36), nullable=False),
        sa.Column("pair_high", sa.String(length=36), nullable=False),
        sa.Column("status", sa.String(), nullable=False),
        sa.Column("updated_at", sa.String(), nullable=False),
        sa.CheckConstraint("requester_id <> recipient_id"),
        sa.ForeignKeyConstraint(
            ["recipient_id"],
            ["users.user_id"],
        ),
        sa.ForeignKeyConstraint(
            ["requester_id"],
            ["users.user_id"],
        ),
        sa.PrimaryKeyConstraint("friendship_id"),
        sa.UniqueConstraint("pair_low", "pair_high"),
    )
    with op.batch_alter_table("friendships", schema=None) as batch_op:
        batch_op.create_index(
            batch_op.f("ix_friendships_recipient_id"), ["recipient_id"], unique=False
        )
        batch_op.create_index(
            batch_op.f("ix_friendships_requester_id"), ["requester_id"], unique=False
        )

    op.create_table(
        "playlists",
        sa.Column("playlist_id", sa.String(length=36), nullable=False),
        sa.Column("owner_id", sa.String(length=36), nullable=False),
        sa.Column("name", sa.String(), nullable=False),
        sa.Column("description", sa.String(), nullable=True),
        sa.Column("visibility", sa.String(), nullable=False),
        sa.Column("updated_at", sa.String(), nullable=False),
        sa.ForeignKeyConstraint(
            ["owner_id"],
            ["users.user_id"],
        ),
        sa.PrimaryKeyConstraint("playlist_id"),
    )
    with op.batch_alter_table("playlists", schema=None) as batch_op:
        batch_op.create_index(batch_op.f("ix_playlists_owner_id"), ["owner_id"], unique=False)

    op.create_table(
        "songs",
        sa.Column("song_id", sa.String(length=36), nullable=False),
        sa.Column("title", sa.String(), nullable=False),
        sa.Column("artist_id", sa.String(length=36), nullable=False),
        sa.Column("album_id", sa.String(length=36), nullable=True),
        sa.Column("genres", sa.JSON(), nullable=False),
        sa.Column("duration_ms", sa.Integer(), nullable=False),
        sa.Column("disc_number", sa.Integer(), nullable=False),
        sa.Column("track_number", sa.Integer(), nullable=False),
        sa.CheckConstraint("duration_ms >= 0"),
        sa.ForeignKeyConstraint(
            ["album_id"],
            ["albums.album_id"],
        ),
        sa.ForeignKeyConstraint(
            ["artist_id"],
            ["artists.artist_id"],
        ),
        sa.PrimaryKeyConstraint("song_id"),
    )
    op.create_table(
        "playlist_items",
        sa.Column("item_id", sa.String(length=36), nullable=False),
        sa.Column("playlist_id", sa.String(length=36), nullable=False),
        sa.Column("song_id", sa.String(length=36), nullable=False),
        sa.Column("position", sa.Integer(), nullable=False),
        sa.ForeignKeyConstraint(["playlist_id"], ["playlists.playlist_id"], ondelete="CASCADE"),
        sa.ForeignKeyConstraint(
            ["song_id"],
            ["songs.song_id"],
        ),
        sa.PrimaryKeyConstraint("item_id"),
    )
    with op.batch_alter_table("playlist_items", schema=None) as batch_op:
        batch_op.create_index(
            batch_op.f("ix_playlist_items_playlist_id"), ["playlist_id"], unique=False
        )


def downgrade():
    with op.batch_alter_table("playlist_items", schema=None) as batch_op:
        batch_op.drop_index(batch_op.f("ix_playlist_items_playlist_id"))

    op.drop_table("playlist_items")
    op.drop_table("songs")
    with op.batch_alter_table("playlists", schema=None) as batch_op:
        batch_op.drop_index(batch_op.f("ix_playlists_owner_id"))

    op.drop_table("playlists")
    with op.batch_alter_table("friendships", schema=None) as batch_op:
        batch_op.drop_index(batch_op.f("ix_friendships_requester_id"))
        batch_op.drop_index(batch_op.f("ix_friendships_recipient_id"))

    op.drop_table("friendships")
    op.drop_table("albums")
    op.drop_table("users")
    op.drop_table("artists")

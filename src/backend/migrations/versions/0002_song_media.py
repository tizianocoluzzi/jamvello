"""song_media"""

import sqlalchemy as sa
from alembic import op

revision = "0002"
down_revision = "0001"
branch_labels = None
depends_on = None


def upgrade():
    op.create_table(
        "song_media",
        sa.Column("song_id", sa.String(length=36), nullable=False),
        sa.Column("asset_version", sa.String(length=36), nullable=False),
        sa.Column("bucket", sa.String(), nullable=False),
        sa.Column("object_name", sa.String(), nullable=False),
        sa.Column("object_generation", sa.BigInteger(), nullable=False),
        sa.Column("content_length", sa.BigInteger(), nullable=False),
        sa.Column("rights_reference", sa.String(), nullable=False),
        sa.Column("distribution_allowed", sa.Boolean(), nullable=False),
        sa.Column("available", sa.Boolean(), nullable=False),
        sa.Column("rights_expires_at", sa.DateTime(timezone=True), nullable=True),
        sa.CheckConstraint("content_length > 0"),
        sa.CheckConstraint("object_generation > 0"),
        sa.ForeignKeyConstraint(
            ["song_id"],
            ["songs.song_id"],
        ),
        sa.PrimaryKeyConstraint("song_id"),
    )


def downgrade():
    op.drop_table("song_media")

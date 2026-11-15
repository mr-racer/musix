"""Lyrics quality ladder (spec `lyrics-sources-design` §5, §6, §11): the rung a stored text
came from, whether its match was checked, the sanitizer version it was cleaned with, and
the Yandex Music track each file was matched to.

Revision ID: 0032
Revises: 0031
"""

import sqlalchemy as sa
from alembic import op

revision = "0032"
down_revision = "0031"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.add_column("lyrics", sa.Column("tier", sa.SmallInteger, nullable=False, server_default="8"))
    op.add_column(
        "lyrics", sa.Column("verified", sa.Boolean, nullable=False, server_default="false")
    )
    op.add_column(
        "lyrics",
        sa.Column("sanitizer_version", sa.SmallInteger, nullable=False, server_default="1"),
    )
    # the rung of what is stored: the old chain's lrclib could take another song's lyrics
    # (its fuzzy search took the first hit), so none of these rows is `verified`
    op.execute("""
        UPDATE lyrics SET tier = CASE
            WHEN source = 'lrclib' AND synced_lrc IS NOT NULL THEN 3
            WHEN source = 'lrclib' THEN 6
            WHEN source = 'tag' THEN 5
            WHEN source = 'lyrics.ovh' THEN 7
            ELSE 8 END
    """)
    op.create_table(
        "yandex_matches",
        sa.Column(
            "media_file_id",
            sa.dialects.postgresql.UUID(as_uuid=True),
            sa.ForeignKey("media_files.id", ondelete="CASCADE"),
            primary_key=True,
        ),
        sa.Column("yandex_track_id", sa.Text),  # NULL: searched, no such song on Yandex
        sa.Column("has_sync", sa.Boolean, nullable=False, server_default="false"),
        sa.Column("has_text", sa.Boolean, nullable=False, server_default="false"),
        sa.Column(
            "checked_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()
        ),
    )
    op.add_column("yandex_links", sa.Column("lyrics_ok", sa.Boolean))


def downgrade() -> None:
    op.drop_column("yandex_links", "lyrics_ok")
    op.drop_table("yandex_matches")
    for c in ("sanitizer_version", "verified", "tier"):
        op.drop_column("lyrics", c)

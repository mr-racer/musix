"""The sound field (design/proposals/sound-2026-12-26): what the player draws instead of the old
stage. Measured by ml-sound v3 next to the stage frames, NULL until a track is measured again;
the clients keep the stage for those. Already gzipped, so Postgres need not try to compress it.

Revision ID: 0037
Revises: 0036
Create Date: 2026-12-26
"""

from alembic import op

revision = "0037"
down_revision = "0036"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.execute("ALTER TABLE sound_analysis ADD COLUMN field bytea")
    op.execute("ALTER TABLE sound_analysis ALTER COLUMN field SET STORAGE EXTERNAL")


def downgrade() -> None:
    op.execute("ALTER TABLE sound_analysis DROP COLUMN field")

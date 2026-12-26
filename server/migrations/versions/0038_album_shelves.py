"""The library's shelf (design/proposals/android-2026-12-26/library-shelf): five albums for
what is playing now, renewed a few times a day. The last rows stay, so an album does not come
back too soon; `items` hold the numbers as they stood when the shelf was made.

Revision ID: 0038
Revises: 0037
Create Date: 2026-12-26
"""

from alembic import op

revision = "0038"
down_revision = "0037"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.execute("""
    CREATE TABLE album_shelves (
        id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
        account_id uuid NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
        made_at timestamptz NOT NULL,
        vibe_track text NOT NULL,
        vibe_name text,
        after text[] NOT NULL,
        recent boolean NOT NULL,
        key bytea NOT NULL,
        items jsonb NOT NULL,
        sky jsonb,
        texts_at timestamptz
    )""")
    op.execute("CREATE INDEX album_shelves_account_idx ON album_shelves (account_id, id DESC)")


def downgrade() -> None:
    op.execute("DROP TABLE album_shelves")

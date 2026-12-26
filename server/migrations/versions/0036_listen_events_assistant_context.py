"""Allow context_type='assistant' in listen_events.

Commit 93157b13 added 'assistant' to ListenIn.context_type in Pydantic without
updating the PostgreSQL CHECK constraint, causing listens:batch to fail with 500
whenever a batch included a track played from an assistant answer.

Revision ID: 0036
Revises: 0035
"""

from alembic import op

revision = "0036"
down_revision = "0035"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.execute("""
    ALTER TABLE listen_events DROP CONSTRAINT IF EXISTS listen_events_context_type_check;
    ALTER TABLE listen_events ADD CONSTRAINT listen_events_context_type_check
        CHECK (context_type IN ('stream', 'album', 'playlist', 'search', 'artist', 'queue', 'legacy', 'assistant'));
    """)


def downgrade() -> None:
    op.execute("""
    ALTER TABLE listen_events DROP CONSTRAINT IF EXISTS listen_events_context_type_check;
    ALTER TABLE listen_events ADD CONSTRAINT listen_events_context_type_check
        CHECK (context_type IN ('stream', 'album', 'playlist', 'search', 'artist', 'queue', 'legacy'));
    """)

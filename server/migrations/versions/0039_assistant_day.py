"""The assistant's new page (design/reference/android-assistant): the game of the day and
the stock of facts worded for it.

`fact_hooks` is one fact turned by the model, at night, into a card's headline and a quiz
question; it belongs to the fact, so every listener who has that song shares it. A fact the
model could make nothing of stays as `no`, so it is not asked about again.
`quiz_days` is one listener's game of one day: ten questions as they were dealt, and the
answers. The streak is read from it, nothing else is stored.

Revision ID: 0039
Revises: 0038
Create Date: 2026-12-30
"""

from alembic import op

revision = "0039"
down_revision = "0038"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.execute("""
    CREATE TABLE fact_hooks (
        fact_id bigint NOT NULL REFERENCES facts(id) ON DELETE CASCADE,
        lang text NOT NULL,
        state text NOT NULL CHECK (state IN ('ok', 'no')),
        headline text,
        body text,
        question jsonb,
        model text,
        made_at timestamptz NOT NULL DEFAULT now(),
        PRIMARY KEY (fact_id, lang)
    )""")
    op.execute("""
    CREATE TABLE quiz_days (
        account_id uuid NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
        day date NOT NULL,
        questions jsonb NOT NULL,
        answers jsonb NOT NULL DEFAULT '[]'::jsonb,
        score smallint,
        created_at timestamptz NOT NULL DEFAULT now(),
        finished_at timestamptz,
        PRIMARY KEY (account_id, day)
    )""")


def downgrade() -> None:
    op.execute("DROP TABLE quiz_days")
    op.execute("DROP TABLE fact_hooks")

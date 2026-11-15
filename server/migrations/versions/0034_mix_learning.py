"""«Микс», который учится (mix-learning design §5): the account's sound space, the bandit's
closed sessions, and what each serve was decided with.

- `stream_regions`: one row per account, written nightly — the library's
  `sound_profiles.feat` in z-scores (float16), its k-means regions, felt BPM and raw
  vocal share, the jump quantiles (the skip cliff, the «аккуратно» bound) and each
  region's share of the last 30 days of serves.
- `stream_bandit_sessions`: one row per closed «Поток» session that ran under the bandit
  — its knob positions, reward and length. The bandit's statistics are read from here.
- `stream_decisions`: + the session's knob positions (`arms`) and their probability,
  the compass region at serve time, and whether an unplayed pick was by an artist the
  listener had never heard (`stranger`).

Revision ID: 0034
Revises: 0033
"""

from alembic import op

revision = "0034"
down_revision = "0033"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.execute("""
    CREATE TABLE stream_regions (
        account_id uuid PRIMARY KEY REFERENCES accounts(id) ON DELETE CASCADE,
        track_ids uuid[] NOT NULL,
        z bytea NOT NULL,
        regions bytea NOT NULL,
        bpm bytea NOT NULL,
        vocal bytea NOT NULL,
        centroids bytea NOT NULL,
        dim integer NOT NULL,
        cliff double precision NOT NULL,
        careful double precision NOT NULL,
        served_share double precision[] NOT NULL,
        updated_at timestamptz NOT NULL DEFAULT now()
    );
    CREATE TABLE stream_bandit_sessions (
        account_id uuid NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
        session_id text NOT NULL,
        arms jsonb NOT NULL,
        reward double precision,
        length integer NOT NULL,
        closed_at timestamptz NOT NULL DEFAULT now(),
        PRIMARY KEY (account_id, session_id)
    );
    ALTER TABLE stream_decisions
        ADD COLUMN arms jsonb,
        ADD COLUMN arm_propensity double precision,
        ADD COLUMN compass smallint,
        ADD COLUMN stranger boolean;
    """)


def downgrade() -> None:
    op.execute("""
    ALTER TABLE stream_decisions
        DROP COLUMN stranger, DROP COLUMN compass, DROP COLUMN arm_propensity, DROP COLUMN arms;
    DROP TABLE stream_bandit_sessions;
    DROP TABLE stream_regions;
    """)

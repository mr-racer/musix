"""Analyze the job queue often: a burst of deferred jobs must not meet stale statistics.

On 2026-11-15 the lyrics upgrade pass deferred 8000 jobs 30 s after an autoanalyze that
had seen no `todo` rows. The planner then estimated one candidate in
`procrastinate_fetch_job_v2` and chose a nested-loop anti-join: 11 s per fetch (67M rows
compared), so the 4-slot worker ran one job at a time. With the default scale factor
(10 % of ~160k rows) the next autoanalyze was ~16k changes away; 1 % brings it to ~1.6k.

Revision ID: 0033
Revises: 0032
"""

from alembic import op

revision = "0033"
down_revision = "0032"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.execute(
        "ALTER TABLE procrastinate_jobs SET "
        "(autovacuum_analyze_scale_factor = 0.01, autovacuum_analyze_threshold = 200)"
    )


def downgrade() -> None:
    op.execute(
        "ALTER TABLE procrastinate_jobs RESET "
        "(autovacuum_analyze_scale_factor, autovacuum_analyze_threshold)"
    )

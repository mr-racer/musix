"""Honest sound presets and the listener's sound taste (sound-presets design §4–5).

- `stream_regions`: + each track's mood bits (`moods`: «Спокойное», «Бодрое», «Живой
  звук» by CLAP energy, the track's drive and how it is played), the sound-taste model
  and its held-out AUC. Written by the nightly `stream:regions`; NULL until it runs, and
  until then the presets keep today's energy band.
- `stream_presets`: + «Живой звук» in the sound row. Clients draw the row from
  `/stream/presets`, so it appears without a client release.

Revision ID: 0035
Revises: 0034
"""

from alembic import op

revision = "0035"
down_revision = "0034"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.execute("""
    ALTER TABLE stream_regions
        ADD COLUMN moods bytea,
        ADD COLUMN taste bytea,
        ADD COLUMN taste_auc double precision;
    INSERT INTO stream_presets (id, row, position, label_ru, label_en, icon, shares, energy_band)
    VALUES ('live', 'sound', 2, 'Живой звук', 'Live sound', 'guitar', NULL, 'live')
    ON CONFLICT (id) DO NOTHING;
    """)


def downgrade() -> None:
    op.execute("""
    DELETE FROM stream_presets WHERE id = 'live';
    ALTER TABLE stream_regions DROP COLUMN taste_auc, DROP COLUMN taste, DROP COLUMN moods;
    """)

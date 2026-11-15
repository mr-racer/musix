"""The account's sound space in the database (mix-learning design §5.2): the nightly
`stream:regions` job writes one `stream_regions` row, the online path and the training
replay read it through a process cache keyed by `updated_at` (like co-listen).

The same row carries each track's mood bits for the sound presets and the listener's
sound-taste model with its held-out AUC (sound-presets design §4–5); the taste is used
only when that AUC passes `taste.MIN_AUC`."""

from __future__ import annotations

import datetime as dt
import uuid
from typing import Any

import numpy as np
import sqlalchemy as sa
from sqlalchemy.dialects.postgresql import insert as pg_insert
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from musix.contexts.stream.models import stream_regions
from musix.recsys import taste
from musix.recsys.outcome import outcome
from musix.recsys.session import sessions
from musix.recsys.soundspace import Space, fit, moods

SESSIONS_DAYS, SERVED_DAYS, TASTE_DAYS = 90, 30, 365
_cache: dict[uuid.UUID, tuple[dt.datetime, Space]] = {}

_LIBRARY = sa.text("""
SELECT t.id, p.feat, p.felt_bpm, p.traits, p.drums,
       (m.axes->>'energy')::float8 AS energy, (m.axes->>'acousticness')::float8 AS acoustic
FROM tracks t JOIN sound_profiles p ON p.media_file_id = t.media_file_id
LEFT JOIN media_files m ON m.id = t.media_file_id
WHERE t.account_id = :a AND t.deleted_at IS NULL AND cardinality(p.feat) > 0
ORDER BY t.id""")


def to_row(
    account: uuid.UUID, sp: Space, theta: np.ndarray | None = None, auc: float | None = None
) -> dict[str, Any]:
    return {
        "account_id": account,
        "track_ids": [uuid.UUID(t) for t in sp.track_ids],
        "z": sp.Z.astype(np.float16).tobytes(),
        "regions": sp.regions.astype(np.int16).tobytes(),
        "bpm": sp.bpm.astype(np.float32).tobytes(),
        "vocal": sp.vocal.astype(np.float32).tobytes(),
        "centroids": sp.centroids.astype(np.float32).tobytes(),
        "dim": int(sp.Z.shape[1]),
        "cliff": sp.cliff,
        "careful": sp.careful,
        "served_share": [float(x) for x in sp.served_share],
        "moods": None if sp.moods is None else sp.moods.astype(np.uint8).tobytes(),
        "taste": None if theta is None else theta.astype(np.float32).tobytes(),
        "taste_auc": auc,
        "updated_at": dt.datetime.now(dt.UTC),
    }


def from_row(r: Any) -> Space:
    n, d = len(r.track_ids), r.dim
    sp = Space(
        [str(t) for t in r.track_ids],
        np.frombuffer(r.z, np.float16).astype(np.float32).reshape(n, d),
        np.frombuffer(r.regions, np.int16).copy(),
        np.frombuffer(r.bpm, np.float32).copy(),
        np.frombuffer(r.vocal, np.float32).copy(),
        np.frombuffer(r.centroids, np.float32).reshape(-1, d).copy(),
        float(r.cliff),
        float(r.careful),
        np.asarray(r.served_share, np.float32),
        np.frombuffer(r.moods, np.uint8).copy() if r.moods is not None else None,
    )
    if r.taste is not None and r.taste_auc is not None and r.taste_auc >= taste.MIN_AUC:
        sp.taste = taste.scores(sp.Z, np.frombuffer(r.taste, np.float32).astype(np.float64))
    return sp


async def load(s: AsyncSession, account: uuid.UUID) -> Space | None:
    at = await s.scalar(
        sa.select(stream_regions.c.updated_at).where(stream_regions.c.account_id == account)
    )
    if at is None:
        return None
    hit = _cache.get(account)
    if hit is None or hit[0] != at:
        row = (
            await s.execute(sa.select(stream_regions).where(stream_regions.c.account_id == account))
        ).one()
        hit = (at, from_row(row))
        _cache[account] = hit
    return hit[1]


async def build(sm: async_sessionmaker[AsyncSession], account: uuid.UUID) -> Space | None:
    """Nightly: the library's profiles, the listener's recent sessions and «Поток» serves →
    the space; no row is written for a library too small to cut into regions."""
    from musix.contexts.stream.jobs import listens

    now = dt.datetime.now(dt.UTC)
    async with sm() as s:
        lib = (await s.execute(_LIBRARY, {"a": account})).all()
        year = await listens(s, account, since=now - dt.timedelta(days=TASTE_DAYS))
        ls = [x for x in year if x.at >= now - dt.timedelta(days=SESSIONS_DAYS)]
        served = [
            str(t)
            for t in await s.scalars(
                sa.text(
                    "SELECT track_id FROM stream_decisions"
                    " WHERE account_id = :a AND served_at > :since"
                ),
                {"a": account, "since": now - dt.timedelta(days=SERVED_DAYS)},
            )
        ]
    if not lib:
        return None
    dims = {len(r.feat) for r in lib}
    d = max(dims, key=lambda k: sum(len(r.feat) == k for r in lib))  # one derive version
    lib = [r for r in lib if len(r.feat) == d]
    sp = fit(
        [str(r.id) for r in lib],
        np.asarray([r.feat for r in lib], np.float32),
        np.asarray([np.nan if r.felt_bpm is None else r.felt_bpm for r in lib], np.float32),
        [[x.track_id for x in sess] for sess in sessions(ls)],
        served,
    )
    if sp is None:
        return None
    sp.moods = moods(
        sp.Z,
        [r.energy for r in lib],
        [r.acoustic for r in lib],
        [r.traits or [] for r in lib],
        [r.drums for r in lib],
    )
    rows, labels = [], []
    for x in year:  # the decisive listens, in time order
        i = sp.index.get(x.track_id)
        qskip, full = outcome(x.played_ms, x.duration_ms)
        if i is not None and (qskip or full):
            rows.append(i)
            labels.append(int(full))
    got = taste.fit(sp.Z, rows, labels)
    theta, auc = got if got is not None else (None, None)
    if theta is not None and auc is not None and auc >= taste.MIN_AUC:
        sp.taste = taste.scores(sp.Z, theta)
    row = to_row(account, sp, theta, auc)
    async with sm() as s:
        await s.execute(
            pg_insert(stream_regions)
            .values(**row)
            .on_conflict_do_update(index_elements=["account_id"], set_=row)
        )
        await s.commit()
    return sp

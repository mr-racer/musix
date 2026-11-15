"""The account's sound space in the database (mix-learning design §5.2): the nightly
`stream:regions` job writes one `stream_regions` row, the online path and the training
replay read it through a process cache keyed by `updated_at` (like co-listen)."""

from __future__ import annotations

import datetime as dt
import uuid
from typing import Any

import numpy as np
import sqlalchemy as sa
from sqlalchemy.dialects.postgresql import insert as pg_insert
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from musix.contexts.stream.models import stream_regions
from musix.recsys.session import sessions
from musix.recsys.soundspace import Space, fit

SESSIONS_DAYS, SERVED_DAYS = 90, 30
_cache: dict[uuid.UUID, tuple[dt.datetime, Space]] = {}

_LIBRARY = sa.text("""
SELECT t.id, p.feat, p.felt_bpm
FROM tracks t JOIN sound_profiles p ON p.media_file_id = t.media_file_id
WHERE t.account_id = :a AND t.deleted_at IS NULL AND cardinality(p.feat) > 0
ORDER BY t.id""")


def to_row(account: uuid.UUID, sp: Space) -> dict[str, Any]:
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
        "updated_at": dt.datetime.now(dt.UTC),
    }


def from_row(r: Any) -> Space:
    n, d = len(r.track_ids), r.dim
    return Space(
        [str(t) for t in r.track_ids],
        np.frombuffer(r.z, np.float16).astype(np.float32).reshape(n, d),
        np.frombuffer(r.regions, np.int16).copy(),
        np.frombuffer(r.bpm, np.float32).copy(),
        np.frombuffer(r.vocal, np.float32).copy(),
        np.frombuffer(r.centroids, np.float32).reshape(-1, d).copy(),
        float(r.cliff),
        float(r.careful),
        np.asarray(r.served_share, np.float32),
    )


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
        ls = await listens(s, account, since=now - dt.timedelta(days=SESSIONS_DAYS))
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
    row = to_row(account, sp)
    async with sm() as s:
        await s.execute(
            pg_insert(stream_regions)
            .values(**row)
            .on_conflict_do_update(index_elements=["account_id"], set_=row)
        )
        await s.commit()
    return sp

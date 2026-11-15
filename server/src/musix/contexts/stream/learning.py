"""The «Микс» bandit against the database (mix-learning design §5.5): the knob positions
of a new session, and the job that closes finished sessions into
`stream_bandit_sessions` (reward and length), the statistics the next choice reads."""

from __future__ import annotations

import datetime as dt
import json
import uuid
from collections import defaultdict
from typing import Any

import numpy as np
import sqlalchemy as sa
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from musix.recsys import bandit
from musix.recsys.session import GAP

LOOKBACK = dt.timedelta(days=2)  # a session still open after this is closed as it is


async def arms_for(
    s: AsyncSession, account: uuid.UUID, rng: np.random.Generator
) -> tuple[dict[str, int], float]:
    """A new session's knob positions and the probability of that pair."""
    rows = list(
        await s.execute(
            sa.text("SELECT account_id, arms, reward, length FROM stream_bandit_sessions")
        )
    )
    every = [(r.arms, r.reward, r.length) for r in rows]
    own = [(r.arms, r.reward, r.length) for r in rows if r.account_id == account]
    arms: dict[str, int] = {}
    prop = 1.0
    for knob in bandit.KNOBS:
        j, p = bandit.choose(bandit.stats_of(every, knob), bandit.stats_of(own, knob), rng)
        arms[knob] = j
        prop *= p
    return arms, prop


_OPEN = sa.text("""
SELECT d.account_id, d.session_id, (array_agg(d.arms ORDER BY d.served_at))[1] AS arms,
       min(d.served_at) AS first_at, max(d.served_at) AS last_at,
       array_agg(DISTINCT d.track_id) AS tracks
FROM stream_decisions d
WHERE d.arms IS NOT NULL AND d.served_at > :since
  AND NOT EXISTS (SELECT 1 FROM stream_bandit_sessions b
                  WHERE b.account_id = d.account_id AND b.session_id = d.session_id)
GROUP BY d.account_id, d.session_id
HAVING max(d.served_at) < :closed_before""")

_HEARD = sa.text("""
SELECT e.track_id, e.started_at, e.played_ms,
       coalesce(nullif(e.duration_ms, 0), t.duration_ms) AS dur
FROM listen_events e JOIN tracks t ON t.id = e.track_id
WHERE e.account_id = :a AND e.track_id = ANY(:tracks)
  AND e.started_at BETWEEN :first_at AND :until
ORDER BY e.started_at""")

_SIGNALS = sa.text("""
SELECT track_id, kind FROM taste_signals
WHERE account_id = :a AND track_id = ANY(:tracks) AND created_at BETWEEN :first_at AND :until""")


async def close_sessions(
    sm: async_sessionmaker[AsyncSession], now: dt.datetime | None = None
) -> int:
    """Every session served under the bandit and silent for 30 min: the first hearing of
    each served track → its reward (bandit.track_reward); the session's reward is their
    mean, its length the number heard."""
    now = now or dt.datetime.now(dt.UTC)
    async with sm() as s:
        open_ = list(await s.execute(_OPEN, {"since": now - LOOKBACK, "closed_before": now - GAP}))
        out: list[dict[str, Any]] = []
        for o in open_:
            p = {
                "a": o.account_id,
                "tracks": list(o.tracks),
                "first_at": o.first_at,
                "until": o.last_at + GAP,
            }
            heard: dict[str, tuple[int, int | None]] = {}
            for r in await s.execute(_HEARD, p):
                heard.setdefault(str(r.track_id), (r.played_ms, r.dur))
            kinds: dict[str, set[str]] = defaultdict(set)
            for r in await s.execute(_SIGNALS, p):
                kinds[str(r.track_id)].add(r.kind)
            rewards = [
                bandit.track_reward(pm, dur, "fire" in kinds[t], "water" in kinds[t])
                for t, (pm, dur) in heard.items()
            ]
            out.append(
                {
                    "account_id": o.account_id,
                    "session_id": o.session_id,
                    "arms": o.arms,
                    "reward": bandit.session_reward(rewards),
                    "length": len(rewards),
                }
            )
        if out:
            await s.execute(
                sa.text("""
                INSERT INTO stream_bandit_sessions (account_id, session_id, arms, reward, length)
                SELECT account_id, session_id, arms, reward, length
                FROM jsonb_to_recordset(:rows) AS x(account_id uuid, session_id text, arms jsonb,
                                                    reward float8, length int)
                ON CONFLICT DO NOTHING"""),
                {"rows": json.dumps(out, default=str)},
            )
            await s.commit()
    return len(out)

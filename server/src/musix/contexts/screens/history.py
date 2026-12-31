"""«История» of the phone's library: what has been playing, by days and sittings. Thirty
quiet minutes part two sittings; a sitting belongs to the local day it began in, also when
it runs past midnight. Songs skipped early are not listed, but their seconds count as
listened. Pages go by days that have something in them, the newest first."""

from __future__ import annotations

import datetime as dt
import uuid
from collections import Counter
from collections.abc import Iterable, Sequence
from dataclasses import dataclass, field
from typing import Any

import sqlalchemy as sa

from musix.contexts.screens import schemas as S
from musix.contexts.screens.service import Ctx

QUIET = dt.timedelta(minutes=30)
SOURCES = ("stream", "album", "playlist", "artist", "search", "queue", "assistant")

_DAYS = sa.text("""
SELECT DISTINCT ((started_at AT TIME ZONE 'UTC') + make_interval(mins => :tz))::date AS d
FROM listen_events WHERE account_id = :a AND NOT skipped_early AND started_at < :before
ORDER BY d DESC LIMIT :n
""")
_EVENTS = sa.text("""
SELECT track_id, started_at, played_ms, skipped_early, context_type FROM listen_events
WHERE account_id = :a AND started_at >= :since AND started_at < :before ORDER BY started_at
""")


@dataclass(frozen=True)
class Listen:
    track_id: uuid.UUID
    at: dt.datetime
    played_ms: int
    skipped: bool
    context: str | None


@dataclass
class Sitting:
    listens: list[Listen] = field(default_factory=list)

    @property
    def start(self) -> dt.datetime:
        return self.listens[0].at

    @property
    def end(self) -> dt.datetime:
        return max(x.at + dt.timedelta(milliseconds=x.played_ms) for x in self.listens)

    @property
    def heard(self) -> list[Listen]:
        """In the order played, repeats included."""
        return [x for x in self.listens if not x.skipped]

    @property
    def tracks(self) -> list[uuid.UUID]:
        return [x.track_id for x in self.heard]

    @property
    def source(self) -> str | None:
        got = Counter(x.context for x in self.listens if x.context in SOURCES)
        return got.most_common(1)[0][0] if got else None


def sittings(listens: Iterable[Listen]) -> list[Sitting]:
    """Oldest first; a sitting of nothing but skips is no sitting."""
    out: list[Sitting] = []
    for x in listens:
        if not out or x.at - out[-1].end > QUIET:
            out.append(Sitting())
        out[-1].listens.append(x)
    return [s for s in out if s.tracks]


def local_day(at: dt.datetime, tz: int) -> dt.date:
    return (at.astimezone(dt.UTC) + dt.timedelta(minutes=tz)).date()


def day_start(day: dt.date, tz: int) -> dt.datetime:
    return dt.datetime.combine(day, dt.time(), tzinfo=dt.UTC) - dt.timedelta(minutes=tz)


def by_day(
    found: Sequence[Sitting], tz: int, first: dt.date, last: dt.date
) -> list[tuple[dt.date, list[Sitting]]]:
    """The days first..last that have sittings, the newest day and sitting first."""
    days: dict[dt.date, list[Sitting]] = {}
    for s in reversed(found):
        d = local_day(s.start, tz)
        if first <= d <= last:
            days.setdefault(d, []).append(s)
    return list(days.items())


async def page(c: Ctx, tz: int, before: dt.date | None, days: int) -> S.HistoryOut:
    """`before`: only days earlier than this one."""
    now = dt.datetime.now(dt.UTC)
    end = day_start(before, tz) if before else now + dt.timedelta(days=1)
    args: dict[str, Any] = {"a": c.account_id, "tz": tz, "before": end, "n": days + 1}
    got = list(await c.run(lambda s: s.scalars(_DAYS, args)))
    if not got:
        return S.HistoryOut(days=[], next=None, tracks={}, images={})
    shown = got[:days]
    # a day earlier: a sitting that began before midnight takes its tail with it; a day
    # later: the last day's sitting may run past the page's end
    rows = await c.run(
        lambda s: s.execute(
            _EVENTS,
            {
                "a": c.account_id,
                "since": day_start(shown[-1], tz) - dt.timedelta(days=1),
                "before": end + dt.timedelta(hours=12),
            },
        )
    )
    found = sittings(
        Listen(r.track_id, r.started_at, r.played_ms, r.skipped_early, r.context_type) for r in rows
    )
    out = by_day(found, tz, shown[-1], shown[0])
    ids = list(dict.fromkeys(t for _, ss in out for s in ss for t in s.tracks))
    have = {t.id: t for t in await c.tracks(ids)}
    result = []
    for d, ss in out:
        listed = [
            S.HistorySitting(
                started_at=s.start,
                ended_at=s.end,
                source=s.source,  # type: ignore[arg-type]
                track_ids=[x.track_id for x in s.heard if x.track_id in have],
                played_at=[x.at for x in s.heard if x.track_id in have],
            )
            for s in ss
        ]
        listed = [s for s in listed if s.track_ids]  # its songs may be gone from the library
        if listed:
            ms = sum(x.played_ms for s in ss for x in s.listens)
            result.append(
                S.HistoryDay(day=d, listened_min=max(1, round(ms / 60_000)), sittings=listed)
            )
    return S.HistoryOut(
        days=result,
        next=shown[-1] if len(got) > days else None,
        tracks={str(k): v for k, v in have.items()},
        images=await c.images([t.cover_image_id for t in have.values()]),
    )

"""The ready requests of the assistant's front page: from a tap to a list, without a model.

A tile says «Вечер под снег» or «Твой июль»; its key («snow», «month:7», «like:<artist>»)
comes back as the turn's hint, and the songs are chosen here from what the server has
already measured: the sound profile, the CLAP vectors, the genre tags and the listener's
own history. Nothing is computed before the tap (the owner, 2026-12-30).

Each rule returns how well a track fits, 0..1. The rest is common: what the listener should
not get is dropped, taste moves the order a little, a random share keeps two taps on one
tile from giving one list, and what this tile gave lately steps back."""

from __future__ import annotations

import datetime as dt
import logging
import re
import uuid
from collections import Counter
from collections.abc import Awaitable, Callable
from dataclasses import dataclass, field
from typing import Any

import numpy as np
import sqlalchemy as sa
from qdrant_client import AsyncQdrantClient
from sqlalchemy.ext.asyncio import AsyncSession

from musix.contexts.assistant import listener
from musix.contexts.assistant import words as W
from musix.contexts.assistant.assemble import (
    Cand,
    Listener,
    drop_reason,
    penalty,
    personal_score,
    smooth,
)
from musix.contexts.assistant.knobs import Knobs
from musix.contexts.sound import query as SQ
from musix.infra import vectors as V
from musix.recsys.soundspace import DRIVE

log = logging.getLogger(__name__)
Fit = dict[str, float]

MIN_LIST = 6  # fewer songs than this is not a list: the tile is not offered
STALE_DAYS = 30  # «давно»: not heard for a month
AGAIN_DAYS = 7  # what the page gave in the last week steps back
SAME, OTHER = 0.5, 0.15  # … by this much, for the same request and for another one

_TRACKS = sa.text("""
SELECT t.id, t.media_file_id AS mf, t.song_id AS sid, t.primary_artist_id AS pid, t.duration_ms AS ms,
       coalesce(t.title_display, t.title) AS title, coalesce(pa.name, t.artist_display) AS artist,
       coalesce(al.original_year, al.year, t.year) AS year, p.felt_bpm AS bpm,
       coalesce(st.listens, 0) AS listens, coalesce(st.fulls, 0) AS fulls,
       coalesce(st.quick_skips, 0) AS skips, st.last_played_at AS last, coalesce(sa.fulls, 0) AS artist_fulls
FROM tracks t
LEFT JOIN artists pa ON pa.id = t.primary_artist_id
LEFT JOIN albums al ON al.id = t.album_id
LEFT JOIN sound_profiles p ON p.media_file_id = t.media_file_id
LEFT JOIN account_track_stats st ON st.track_id = t.id AND st.account_id = :a
LEFT JOIN account_artist_stats sa ON sa.artist_id = t.primary_artist_id AND sa.account_id = :a
WHERE t.account_id = :a AND t.deleted_at IS NULL""")
_TAGS = sa.text("""
SELECT g.song_id, lower(g.tag) FROM song_tags g
WHERE g.song_id IN (SELECT song_id FROM tracks WHERE account_id = :a AND deleted_at IS NULL)""")
# A listen that counts, as the shelves count it: not a quick skip, at least 45 s of it.
_HEARD = (
    """listen_events e WHERE e.account_id = :a AND NOT e.skipped_early AND e.played_ms > 45000"""
)
_MONTH = sa.text(f"""
SELECT e.track_id, count(*) FROM {_HEARD}
  AND e.started_at >= :since AND e.started_at < :until GROUP BY 1 HAVING count(*) >= 2""")
_BURST = sa.text(f"""
SELECT track_id, max(n) FROM (
  SELECT e.track_id, count(*) OVER (PARTITION BY e.track_id ORDER BY e.started_at
    RANGE BETWEEN CURRENT ROW AND interval '7 days' FOLLOWING) AS n FROM {_HEARD}) x
GROUP BY 1 HAVING max(n) >= 4""")
_PART = sa.text(f"""
SELECT e.track_id, extract(hour FROM e.started_at + make_interval(mins => :tz))::int AS h
FROM {_HEARD}""")
_GIVEN = sa.text("""
SELECT request->'hint'->>'name' AS key, result->'slots'->'last_playlist_ids' AS ids
FROM assistant_turns
WHERE account_id = :a AND kind = 'assistant' AND status = 'done' AND result IS NOT NULL
  AND created_at > now() - make_interval(days => :days)
ORDER BY created_at DESC LIMIT 24""")

# What the moment sounds like, said to CLAP. The vectors never change: one call per process.
PROMPTS = {
    "calm": "A calm, soft and gentle slow song, relaxing and quiet",
    "work": "A steady mellow groove, smooth background music for focus, soft vocals",
    "morning": "An upbeat bright happy pop song with energetic drums",
    "night": "A quiet dark late night song, atmospheric and intimate",
    "snow": "A dreamy wintry atmospheric song, warm and cozy",
}
_text_vectors: dict[str, np.ndarray] = {}

RAP = {"rap", "hip-hop", "trap", "hardcore rap", "pop rap", "gangsta rap", "рэп", "хип-хоп"}
DANCE = {
    "house", "disco", "nu disco", "electro house", "french house", "edm", "big beat", "dance",
    "eurodance", "funky house", "deep house",
}  # fmt: skip
METAL = {
    "metal", "hard rock", "alternative metal", "nu metal", "industrial metal", "heavy metal",
    "industrial", "hardcore", "metalcore",
}  # fmt: skip
SUNNY = {
    "funk", "disco", "nu disco", "funk-pop", "soul pop", "reggae", "reggae fusion",
    "tropical house", "summer", "dancehall", "indie pop", "dance-pop", "latin pop", "sunshine pop",
}  # fmt: skip
HEAVY = RAP | METAL | {
    "drum & bass", "ballad", "soundtrack", "downtempo", "ambient", "trip-hop", "dream pop",
    "breakup", "sad", "art pop", "neo-psychedelia", "soft rock", "adult contemporary", "remix",
}  # fmt: skip
GUITARS = {
    "alternative rock", "indie rock", "hard rock", "post-punk revival", "garage rock", "uk rock",
    "русский рок",
}  # fmt: skip
FRENCH = {"in french", "france", "french pop", "en français"}

# words of a title that is not the song itself
_NOT_A_SONG = re.compile(
    r"\b(?:skit|interlude|intro|outro|instrumental|karaoke|commentary|acapella|a cappella|скит|интерлюдия|караоке)\b",
    re.I,
)
_REMIX = re.compile(r"\bremix\b|\brework\b|\bmix\)|ремикс", re.I)
_BRACKETS = re.compile(r"\s*[\(\[].*")


@dataclass
class Ctx:
    """Everything a rule may look at, read once per turn."""

    account: uuid.UUID
    now: dt.datetime
    tz: int
    meta: dict[str, Any]
    prof: dict[str, SQ.Profile]
    tags: dict[Any, set[str]]
    L: Listener
    cand: dict[str, Cand]
    s: AsyncSession
    q: AsyncQdrantClient
    ml: Any = None
    en: Fit = field(default_factory=dict)  # energy and calm as places in the library, 0..1
    ca: Fit = field(default_factory=dict)
    by_mf: dict[str, str] = field(default_factory=dict)

    def tag(self, t: str) -> set[str]:
        return self.tags.get(self.meta[t].sid, set())

    def stale(self, t: str) -> bool:
        last = self.meta[t].last
        return last is None or last < self.now - dt.timedelta(days=STALE_DAYS)

    @property
    def base(self) -> list[str]:
        """The library's songs: no skits, no karaoke, nothing under 100 seconds."""
        return [
            t
            for t, m in self.meta.items()
            if t in self.cand and (m.ms or 0) > 100_000 and not _NOT_A_SONG.search(m.title or "")
        ]


def _place(d: Fit) -> Fit:
    """A measure as the track's place in the library: 0 the least, 1 the most."""
    order = sorted(d, key=lambda t: d[t])
    n = max(1, len(order) - 1)
    return {t: i / n for i, t in enumerate(order)}


def _gate(rel: Fit, share: int) -> Fit:
    """The best `share` tracks, stretched over 0..1."""
    order = sorted(rel, key=lambda t: -rel[t])[:share]
    if not order:
        return {}
    lo, hi = rel[order[-1]], rel[order[0]]
    return {t: (rel[t] - lo) / (hi - lo) if hi > lo else 1.0 for t in order}


def _mix(*parts: tuple[Fit, float]) -> Fit:
    """A weighted sum over the tracks every part knows."""
    keys = set.intersection(*(set(d) for d, _ in parts))
    return {t: sum(w * d[t] for d, w in parts) for t in keys}


async def load(
    s: AsyncSession,
    q: AsyncQdrantClient,
    ml: Any,
    account: uuid.UUID,
    tz: int,
    exclude: list[str] = (),  # type: ignore[assignment]
) -> Ctx:
    a = {"a": account}
    meta = {str(r.id): r for r in (await s.execute(_TRACKS, a)).all()}
    prof: dict[str, SQ.Profile] = {}
    for row in (await s.execute(SQ.profile_select(account))).all():
        p = SQ.Profile.from_row(row)
        prof[p.track_id] = p
    tags: dict[Any, set[str]] = {}
    for sid, tag in (await s.execute(_TAGS, a)).all():
        tags.setdefault(sid, set()).add(tag)
    L, cand = await listener.load(s, account, list(meta), extra_recent=exclude)

    def soft(key: str) -> Fit:
        k = SQ.SoundKey(key)
        return _place({t: x for t, p in prof.items() if (x := SQ.score(p, k)) is not None})

    return Ctx(
        account, dt.datetime.now(dt.UTC), tz, meta, prof, tags, L, cand, s, q, ml,
        en=soft("energetic"), ca=soft("calm"), by_mf={str(m.mf): t for t, m in meta.items()},
    )  # fmt: skip


# ── the sound space of CLAP ───────────────────────────────────────────────


async def _near(c: Ctx, vector: list[float], limit: int) -> Fit:
    res = await c.q.query_points(
        V.TRACKS, query=vector, using="clap", limit=limit, query_filter=V.owned_by(c.account, [])
    )
    return _place({c.by_mf[str(p.id)]: p.score for p in res.points if str(p.id) in c.by_mf})


async def _said(c: Ctx, key: str) -> Fit | None:
    """How close every track is to the words of PROMPTS; None when the model is down."""
    if key not in _text_vectors and c.ml is not None:
        try:
            got = await c.ml.clap_text(list(PROMPTS.values()), priority="interactive")
            _text_vectors.update(dict(zip(PROMPTS, got, strict=True)))
        except Exception:
            log.warning("[ready] CLAP is unavailable, only the measured sound is used")
    v = _text_vectors.get(key)
    return None if v is None else await _near(c, v.tolist(), max(200, len(c.meta)))


async def _centre(c: Ctx, artist: str) -> tuple[np.ndarray | None, set[str]]:
    """The middle of an artist's songs in CLAP, and the songs."""
    mine = {t for t, m in c.meta.items() if str(m.pid) == artist}
    if not mine:
        return None, mine
    pts = await c.q.retrieve(
        V.TRACKS, ids=[str(c.meta[t].mf) for t in mine], with_vectors=["clap"], with_payload=False
    )
    vs = [np.asarray(p.vector["clap"], np.float32) for p in pts if isinstance(p.vector, dict)]
    vs = [v / n for v in vs if (n := float(np.linalg.norm(v))) > 0]
    return (np.mean(vs, axis=0) if vs else None), mine


# ── the rules ─────────────────────────────────────────────────────────────


async def _mood(
    c: Ctx, key: str, measured: Fit, w: float, share: int, without: set[str] = RAP | METAL
) -> Fit:
    said = await _said(c, key)
    base = {t for t in c.base if not c.tag(t) & without}
    rel = measured if said is None else _mix((measured, w), (said, 1 - w))
    return _gate({t: x for t, x in rel.items() if t in base}, share)


def _drive(c: Ctx, t: str) -> float:
    sp = c.L.space
    i = sp.index.get(t) if sp is not None else None
    return 0.0 if sp is None or i is None else float(sp.Z[i][list(DRIVE)].mean())


async def r_calm(c: Ctx, _: list[str]) -> Fit:
    return await _mood(c, "calm", c.ca, 0.5, 450)


async def r_rain(c: Ctx, _: list[str]) -> Fit:
    """Soft and slow, but not the very quietest: rain is not a lullaby."""
    rel = await _mood(c, "calm", c.ca, 0.6, 520)
    return {t: 1 - abs(x - 0.55) for t, x in rel.items() if "electronic" not in c.tag(t)}


async def r_night(c: Ctx, _: list[str]) -> Fit:
    return await _mood(c, "night", c.ca, 0.4, 400)


async def r_snow(c: Ctx, _: list[str]) -> Fit:
    return await _mood(c, "snow", c.ca, 0.3, 400)


async def r_work(c: Ctx, _: list[str]) -> Fit:
    rel = await _mood(c, "work", c.ca, 0.3, 900)
    return _gate({t: x for t, x in rel.items() if -0.6 < _drive(c, t) < 0.35}, 450)


async def r_morning(c: Ctx, _: list[str]) -> Fit:
    return await _mood(c, "morning", c.en, 0.45, 450)


async def r_friday(c: Ctx, _: list[str]) -> Fit:
    """Two dance tags and the measured energy: CLAP alone gave a list nobody would dance to."""
    return {
        t: c.en[t]
        for t in c.base
        if c.en.get(t, 0) > 0.6 and len(c.tag(t) & DANCE) >= 2 and not c.tag(t) & HEAVY
    }


async def r_sun(c: Ctx, _: list[str]) -> Fit:
    return {
        t: 1 - abs(c.en[t] - 0.7)
        for t in c.base
        if 0.45 < c.en.get(t, 0) < 0.92 and len(c.tag(t) & SUNNY) >= 2 and not c.tag(t) & HEAVY
    }


async def r_habit(c: Ctx, args: list[str]) -> Fit:
    """Artists this part of the day has more of than the rest of the day does."""
    names = dict(await habit(c.s, c.account, c.tz, args[0] if args else "evening", 8))
    return {
        t: min(1.0, 0.35 + 0.65 * names[str(m.pid)] / max(names.values()))
        for t in c.base
        if str((m := c.meta[t]).pid) in names and m.skips <= m.fulls + 1
    }


async def r_month(c: Ctx, args: list[str]) -> Fit:
    since, until = month_range(int(args[0]), c.now, c.tz)
    got = {
        str(t): n
        for t, n in (
            await c.s.execute(_MONTH, {"a": c.account, "since": since, "until": until})
        ).all()
    }
    return {t: min(1.0, got[t] / 4) for t in c.base if t in got and c.stale(t)}


async def r_repeat(c: Ctx, _: list[str]) -> Fit:
    got = {str(t): n for t, n in (await c.s.execute(_BURST, {"a": c.account})).all()}
    return {t: min(1.0, got[t] / 7) for t in c.base if t in got and c.stale(t)}


async def r_forgot(c: Ctx, _: list[str]) -> Fit:
    cut = c.now - dt.timedelta(days=45)
    return {
        t: min(1.0, m.fulls / 8)
        for t in c.base
        if (m := c.meta[t]).fulls >= 2 and m.fulls > 2 * m.skips and m.last and m.last < cut
    }


async def r_chance(c: Ctx, _: list[str]) -> Fit:
    return {
        t: min(1.0, m.artist_fulls / 80)
        for t in c.base
        if (m := c.meta[t]).skips >= 1 and m.fulls == 0 and m.listens <= 2 and m.artist_fulls >= 20
    }


async def r_never(c: Ctx, _: list[str]) -> Fit:
    return {
        t: min(1.0, 0.3 + m.artist_fulls / 60)
        for t in c.base
        if (m := c.meta[t]).listens == 0 and m.artist_fulls >= 5
    }


async def r_zeros(c: Ctx, _: list[str]) -> Fit:
    return {
        t: min(1.0, 0.4 + m.fulls / 6)
        for t in c.base
        if 2000 <= ((m := c.meta[t]).year or 0) <= 2009
        and m.fulls >= 1
        and c.stale(t)
        and not c.tag(t) & RAP
    }


async def r_eight(c: Ctx, _: list[str]) -> Fit:
    return {
        t: min(1.0, 0.4 + m.fulls / 4)
        for t in c.base
        if 1980 <= ((m := c.meta[t]).year or 0) <= 1989
    }


async def _like(c: Ctx, artists: list[str]) -> Fit:
    """The nearest songs of other artists to the middle of one artist's sound, or of two."""
    got = [await _centre(c, a) for a in artists]
    centres = [v / np.linalg.norm(v) for v, _ in got if v is not None]
    if len(centres) != len(artists):
        return {}
    near = await _near(c, np.mean(centres, axis=0).tolist(), 420)
    own = {(c.meta[t].artist or "").lower() for _, mine in got for t in mine}
    base = set(c.base)
    return {
        t: x for t, x in near.items() if t in base and (c.meta[t].artist or "").lower() not in own
    }


async def r_like(c: Ctx, args: list[str]) -> Fit:
    return await _like(c, args[:1])


async def r_between(c: Ctx, args: list[str]) -> Fit:
    return await _like(c, args[:2]) if len(args) >= 2 else {}


async def r_untouched(c: Ctx, args: list[str]) -> Fit:
    return {
        t: 0.5 for t in c.base if str((m := c.meta[t]).pid) == args[0] and m.listens == 0
    }  # nothing to choose by: they are all new here


async def r_rare(c: Ctx, args: list[str]) -> Fit:
    return {t: 0.5 for t in c.base if str((m := c.meta[t]).pid) == args[0] and m.listens <= 1}


async def r_french(c: Ctx, _: list[str]) -> Fit:
    return {t: 0.6 for t in c.base if c.tag(t) & FRENCH and "in english" not in c.tag(t)}


async def r_guitar(c: Ctx, _: list[str]) -> Fit:
    return {
        t: c.en[t]
        for t in c.base
        if c.en.get(t, 0) > 0.55
        and len(c.tag(t) & GUITARS) >= 2
        and (p := c.prof.get(t)) is not None
        and p.drums == "live"
        and c.meta[t].artist_fulls >= 4
    }


async def r_instr(c: Ctx, _: list[str]) -> Fit:
    return {
        t: 1 - abs(c.en[t] - 0.45)
        for t in c.base
        if (p := c.prof.get(t)) is not None
        and p.vocal_share is not None
        and p.vocal_share < 0.22
        and 0.15 < c.en.get(t, 0) < 0.8
        and not c.tag(t) & {"metal", "hard rock"}
    }


async def r_sing(c: Ctx, _: list[str]) -> Fit:
    return {
        t: min(1.0, c.meta[t].fulls / 6)
        for t in c.base
        if c.meta[t].fulls >= 3
        and (p := c.prof.get(t)) is not None
        and (p.vocal_share or 0) > 0.72
        and c.en.get(t, 0) > 0.4
        and not c.tag(t) & RAP
    }


async def r_long(c: Ctx, _: list[str]) -> Fit:
    return {
        t: min(1.0, 0.3 + m.artist_fulls / 60)
        for t in c.base
        if ((m := c.meta[t]).ms or 0) >= 390_000 and m.artist_fulls >= 6
    }


async def r_remix(c: Ctx, _: list[str]) -> Fit:
    heard: dict[tuple[Any, str], int] = {}

    def key(m: Any) -> tuple[Any, str]:
        return m.pid, _BRACKETS.sub("", (m.title or "").lower()).strip()

    for m in c.meta.values():
        if not _REMIX.search(m.title or ""):
            heard[key(m)] = max(heard.get(key(m), 0), m.listens)
    return {
        t: min(1.0, n / 8)
        for t in c.base
        if _REMIX.search(c.meta[t].title or "") and (n := heard.get(key(c.meta[t]), 0)) >= 2
    }


@dataclass(frozen=True)
class Rule:
    fit: Callable[[Ctx, list[str]], Awaitable[Fit]]
    per_artist: int = 1
    # the rule is about the listener's own history, so their taste and habits do not
    # re-order it and a song skipped once may still be in it («Второй шанс»)
    history: bool = False


RULES: dict[str, Rule] = {
    "snow": Rule(r_snow), "rain": Rule(r_rain), "night": Rule(r_night), "morning": Rule(r_morning),
    "work": Rule(r_work), "friday": Rule(r_friday), "sun": Rule(r_sun), "calm": Rule(r_calm),
    "habit": Rule(r_habit, per_artist=3),
    "month": Rule(r_month, per_artist=2, history=True),
    "repeat": Rule(r_repeat, per_artist=2, history=True),
    "forgot": Rule(r_forgot, history=True), "chance": Rule(r_chance, history=True),
    "never": Rule(r_never), "zeros": Rule(r_zeros),
    "like": Rule(r_like), "between": Rule(r_between),
    "untouched": Rule(r_untouched, per_artist=99, history=True),
    "rare": Rule(r_rare, per_artist=99, history=True),
    "french": Rule(r_french, per_artist=3),
    "guitar": Rule(r_guitar), "instr": Rule(r_instr), "sing": Rule(r_sing), "long": Rule(r_long),
    "remix": Rule(r_remix), "eight": Rule(r_eight, per_artist=2),
}  # fmt: skip


def parse(key: str) -> tuple[str, list[str]] | None:
    """«like:<artist id>» → the rule and its arguments; None for anything unknown."""
    kind, *args = (key or "").split(":")
    if kind not in RULES:
        return None
    need = {"like": 1, "between": 2, "untouched": 1, "rare": 1, "month": 1, "habit": 1}.get(kind, 0)
    if len(args) != need:
        return None
    if kind == "month" and not (args[0].isdigit() and 1 <= int(args[0]) <= 12):
        return None
    if kind == "habit" and args[0] not in W.PARTS:
        return None
    if kind in ("like", "between", "untouched", "rare"):
        try:
            args = [str(uuid.UUID(x)) for x in args]
        except ValueError:
            return None
    return kind, args


def month_range(month: int, now: dt.datetime, tz: int) -> tuple[dt.datetime, dt.datetime]:
    """The last such month that is over, in the listener's own time, as UTC moments."""
    here = now + dt.timedelta(minutes=tz)
    year = here.year if month < here.month else here.year - 1
    since = dt.datetime(year, month, 1, tzinfo=dt.UTC)
    until = dt.datetime(year + month // 12, month % 12 + 1, 1, tzinfo=dt.UTC)
    off = dt.timedelta(minutes=tz)
    return since - off, until - off


PART_HOURS = {
    "morning": range(5, 11), "day": range(11, 17), "evening": range(17, 23), "night": (23, 0, 1, 2, 3, 4),
}  # fmt: skip


def part_of(hour: int) -> str:
    return next(p for p, hs in PART_HOURS.items() if hour in hs)


async def habit(
    s: AsyncSession, account: uuid.UUID, tz: int, part: str, n: int
) -> list[tuple[str, float]]:
    """Artists that sound in this part of the day clearly more than over the whole day:
    (artist id, how many times more), the most characteristic first."""
    artist = {
        str(r.id): str(r.pid)
        for r in (
            await s.execute(
                sa.text(
                    "SELECT id, primary_artist_id AS pid FROM tracks"
                    " WHERE account_id = :a AND deleted_at IS NULL AND primary_artist_id IS NOT NULL"
                ),
                {"a": account},
            )
        ).all()
    }
    here: Counter[str] = Counter()
    total: Counter[str] = Counter()
    hours = set(PART_HOURS[part])
    for t, h in (await s.execute(_PART, {"a": account, "tz": tz})).all():
        who = artist.get(str(t))
        if who:
            total[who] += 1
            here[who] += h in hours
    share = sum(here.values()) / max(1, sum(total.values()))
    if not share:
        return []
    out = [
        (who, k / total[who] / share)
        for who, k in here.items()
        # enough listens to call it a habit, and clearly above the listener's usual share
        if k >= 6 and k / total[who] / share >= 1.25
    ]
    # the lift says «чаще», the count says it is worth naming
    return sorted(out, key=lambda x: -x[1] * min(1.0, here[x[0]] / 20))[:n]


def choose(
    rel: Fit,
    c: Ctx,
    rule: Rule,
    want: int,
    seen: dict[str, float],
    rng: np.random.Generator,
) -> list[str]:
    """`want` songs: the best fit, moved by taste, shaken a little, without repeats."""
    k = Knobs()
    keep_out = {"water", "short"} if rule.history else None

    def allowed(t: str) -> bool:
        why = drop_reason(c.cand[t], c.L, k)
        return why is None or (keep_out is not None and why not in keep_out)

    score: Fit = {}
    for t, x in rel.items():
        if t not in c.cand or not allowed(t):
            continue
        if rule.history:
            own = 0.65 * x
        else:
            own = 0.65 * x + 0.35 * personal_score(c.cand[t], c.L)[0] - penalty(c.cand[t], c.L)
        score[t] = own - seen.get(t, 0.0) + 0.09 * float(rng.gumbel())
    got: list[str] = []
    held: list[str] = []
    artists: Counter[Any] = Counter()
    songs: set[Any] = set()
    for t in sorted(score, key=lambda t: -score[t]):
        m = c.meta[t]
        if m.sid is not None and m.sid in songs:
            continue
        if m.pid is not None and artists[m.pid] >= rule.per_artist:
            held.append(t)
            continue
        got.append(t)
        artists[m.pid] += 1
        songs.add(m.sid)
        if len(got) == want:
            break
    for t in held:  # a thin library: a second song of an artist is better than a short list
        if len(got) >= MIN_LIST:
            break
        if c.meta[t].sid not in songs:
            got.append(t)
            songs.add(c.meta[t].sid)
    return [x.track_id for x in smooth([c.cand[t] for t in got], c.L)]


async def collect(
    s: AsyncSession,
    q: AsyncQdrantClient,
    ml: Any,
    account: uuid.UUID,
    key: str,
    want: int,
    tz: int,
    exclude: list[str],
    say: Callable[[str], None] | None = None,
) -> tuple[list[str], int] | None:
    """The songs of a ready request and how many the library had to choose from. `exclude`
    is what this chat has already shown («Другие»). `say` reports what is being done."""
    from musix.assistant.humanize import plural_ru

    got = parse(key)
    if got is None:
        return None
    kind, args = got
    rule = RULES[kind]
    c = await load(s, q, ml, account, tz)
    rel = await rule.fit(c, args)
    if say is not None and rel:
        n = len(rel)
        say(f"Подходит {n} {plural_ru(n, 'песня', 'песни', 'песен')}, выбираю")
    seen: dict[str, float] = {}
    for name, ids in (await s.execute(_GIVEN, {"a": account, "days": AGAIN_DAYS})).all():
        for t in ids or []:
            seen[str(t)] = max(seen.get(str(t), 0.0), SAME if name == key else OTHER)
    # «Другие» asks for other songs; when they run out, the first ones may come back
    fresh = {t: x for t, x in rel.items() if t not in set(exclude)}
    rng = np.random.default_rng()
    picked = choose(fresh, c, rule, want, seen, rng)
    if len(picked) < MIN_LIST:
        picked = choose(rel, c, rule, want, seen, rng)
    log.info("[ready] %s: %d of %d", key, len(picked), len(rel))
    return picked, len(rel)

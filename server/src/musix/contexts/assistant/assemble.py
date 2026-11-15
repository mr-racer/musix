"""The assistant's one assembler (assistant-personal design §2, §4, §7): a branch hands
over a POOL — the tracks that fit the request, best first — and this decides which of
them the listener gets and in what order.

Pure: the listener arrives as plain data (`Listener`, loaded by `listener.load`), so the
whole thing is arithmetic a unit test can drive.

What it does, in order:
1. drops what the listener should not get again: heard in the last days, marked «вода»,
   quickly skipped more often than finished, and (with `known`) the heard or the new;
2. scores what is left: the branch's relevance, plus — weighted by the `taste` knob and
   by how much history there is — closeness to «огонь», the nightly sound taste and the
   love of the artist; minus closeness to «вода» and «меньше такого» artists;
3. picks `want` tracks, at most two per artist and two per album;
4. orders them: the energy arc, a bridge from what is playing now (`moment = shift`),
   and no step past the listener's skip cliff between neighbours.

Personal weight only ever RE-ORDERS inside the pool: the branch decided what fits, so a
favourite that is not calm cannot be voted into «спокойное»."""

from __future__ import annotations

import math
from collections import Counter
from dataclasses import dataclass, field

import numpy as np

from musix.contexts.assistant.knobs import Knobs
from musix.recsys.soundspace import DRIVE, Space, ema_point

TASTE_WEIGHT = {"off": 0.0, "light": 0.3, "strong": 0.6}
FULL_HISTORY = 300  # listens after which the personal weight is at full strength
PER_ARTIST = PER_ALBUM = 2
BRIDGE_MIN, BRIDGE_MAX = 2, 4  # owner, 2026-11-15: a bridge of 3–4 tracks at most
WATER_PENALTY = 0.35
LESS_PENALTY = 0.25
LONG_UNHEARD_DAYS = 30


@dataclass(frozen=True)
class Cand:
    """One pool track, in the branch's order (`rank` 0 = most relevant)."""

    track_id: str
    rank: int
    song_id: str | None = None
    artist_id: str | None = None
    album_id: str | None = None
    duration_s: float | None = None
    # a skit, an interlude, anything under a minute and a half: not a song to be given
    short: bool = False


@dataclass
class TrackStat:
    listens: int = 0
    fulls: int = 0
    quick_skips: int = 0
    days_since: float | None = None  # since the last play; None — never played


@dataclass
class Listener:
    """What the assembler knows of the listener for one turn."""

    listens_seen: int = 0
    recent_tracks: frozenset[str] = frozenset()
    recent_songs: frozenset[str] = frozenset()
    fire: frozenset[str] = frozenset()  # tracks whose latest mark is «огонь»
    water: frozenset[str] = frozenset()  # … «вода»
    water_songs: frozenset[str] = frozenset()
    less_artists: frozenset[str] = frozenset()  # «меньше такого» in the stream
    stats: dict[str, TrackStat] = field(default_factory=dict)
    artists: dict[str, TrackStat] = field(default_factory=dict)  # by artist id
    space: Space | None = None
    session: tuple[str, ...] = ()  # the last hour's tracks, oldest first; () — no session

    @property
    def confidence(self) -> float:
        return min(1.0, self.listens_seen / FULL_HISTORY)


@dataclass
class Assembly:
    track_ids: list[str]
    reasons: dict[str, list[str]]
    dropped: Counter[str]
    bridge: int = 0  # how many of the first tracks lead from the session to the request
    moment: str = "ignore"  # what was actually done: ignore | follow | shift
    weight: float = 0.0  # the personal weight that was applied


# ------------------------------------------------------------------ geometry


def _z(space: Space | None, tid: str) -> np.ndarray | None:
    if space is None:
        return None
    i = space.index.get(tid)
    return None if i is None else space.Z[i]


def _drive(z: np.ndarray | None) -> float:
    """How hard a track pushes, in the account's z-scores (the «Спокойное» drive)."""
    return 0.0 if z is None else float(z[list(DRIVE)].mean())


def _near(z: np.ndarray | None, points: list[np.ndarray], scale: float) -> float:
    """1 on top of the nearest point, falling off with distance; 0 with nothing to measure."""
    if z is None or not points or scale <= 0:
        return 0.0
    d = min(float(np.linalg.norm(z - p)) for p in points)
    return math.exp(-d / scale)


def _dist(a: np.ndarray | None, b: np.ndarray | None) -> float | None:
    return None if a is None or b is None else float(np.linalg.norm(a - b))


# ------------------------------------------------------------------ steps


def drop_reason(c: Cand, L: Listener, k: Knobs) -> str | None:
    if c.short and k.pick != "source":  # a tracklist in its own order keeps its interludes
        return "short"
    if c.track_id in L.recent_tracks or (c.song_id and c.song_id in L.recent_songs):
        return "recent"
    if c.track_id in L.water or (c.song_id and c.song_id in L.water_songs):
        return "water"
    st = L.stats.get(c.track_id)
    if st and st.quick_skips >= 2 and st.quick_skips > st.fulls and c.track_id not in L.fire:
        return "skipped"
    heard = bool(st and st.listens > 0)
    if k.known == "heard" and not heard:
        return "known"
    if k.known == "new" and heard:
        return "known"
    return None


def _artist_love(L: Listener, artist_id: str | None) -> float:
    """0..1: half is «no opinion»; finished plays push up, quick skips twice as hard down."""
    a = L.artists.get(artist_id or "")
    if a is None or a.listens <= 0:
        return 0.5
    v = (a.fulls - 2 * a.quick_skips) / (a.listens + 5)
    return 0.5 + 0.5 * max(-1.0, min(1.0, v))


def personal_score(c: Cand, L: Listener) -> tuple[float, list[str]]:
    """0..1 taste of one track and the reasons that carried it."""
    sp = L.space
    z = _z(sp, c.track_id)
    scale = sp.careful if sp is not None else 1.0
    fire_pts = [p for t in L.fire if (p := _z(sp, t)) is not None]
    parts: list[tuple[float, float]] = []  # (weight, value)
    reasons: list[str] = []
    if fire_pts and z is not None:
        f = _near(z, fire_pts, scale)
        parts.append((0.5, f))
        if f >= 0.55:
            reasons.append("fire_near")
    if sp is not None and sp.taste is not None and z is not None:
        t = float(sp.taste[sp.index[c.track_id]])
        parts.append((0.3, t))
        if t >= 0.65:
            reasons.append("your_sound")
    love = _artist_love(L, c.artist_id)
    parts.append((0.2, love))
    a = L.artists.get(c.artist_id or "")
    if love >= 0.75 and a is not None and a.listens >= 10:
        reasons.append("artist_loved")
    st = L.stats.get(c.track_id)
    if st is None or st.listens == 0:
        reasons.append("new_from_known" if love >= 0.65 else "new")
    elif st.days_since is not None and st.days_since >= LONG_UNHEARD_DAYS and st.fulls > 0:
        reasons.append("long_unheard")
    total = sum(w for w, _ in parts)
    return (sum(w * v for w, v in parts) / total if total else 0.5), reasons


def penalty(c: Cand, L: Listener) -> float:
    sp = L.space
    p = 0.0
    if c.artist_id and c.artist_id in L.less_artists:
        p += LESS_PENALTY
    z = _z(sp, c.track_id)
    if sp is not None and z is not None and L.water:
        pts = [q for t in L.water if (q := _z(sp, t)) is not None]
        d = min((float(np.linalg.norm(z - q)) for q in pts), default=None)
        if d is not None and d < sp.careful:
            p += WATER_PENALTY * (1 - d / sp.careful)
    return p


def pick(ranked: list[Cand], want: int, *, caps: bool, minutes: int | None = None) -> list[Cand]:
    """`want` tracks (or `minutes` of music) in score order, ≤ 2 per artist and per album;
    the caps give way only when the pool runs out before the list is full."""
    full = (
        (lambda got: sum(c.duration_s or 210.0 for c in got) >= minutes * 60)
        if minutes
        else (lambda got: len(got) >= want)
    )
    got: list[Cand] = []
    held: list[Cand] = []
    per_artist: Counter[str] = Counter()
    per_album: Counter[str] = Counter()
    for c in ranked:
        if full(got):
            break
        if caps and (
            (c.artist_id and per_artist[c.artist_id] >= PER_ARTIST)
            or (c.album_id and per_album[c.album_id] >= PER_ALBUM)
        ):
            held.append(c)
            continue
        got.append(c)
        if c.artist_id:
            per_artist[c.artist_id] += 1
        if c.album_id:
            per_album[c.album_id] += 1
    for c in held:
        if full(got):
            break
        got.append(c)
    return got


def arc_order(items: list[Cand], arc: str, L: Listener) -> list[Cand]:
    """`rise` / `fall` / `wave` by drive; `flat` keeps the score order."""
    if arc == "flat" or len(items) < 3:
        return list(items)
    e = {c.track_id: _drive(_z(L.space, c.track_id)) for c in items}
    asc = sorted(items, key=lambda c: e[c.track_id])
    if arc == "rise":
        return asc
    if arc == "fall":
        return asc[::-1]
    # wave: two climbs — each half rises on its even picks and falls back on the odd ones
    half = (len(asc) + 1) // 2
    out: list[Cand] = []
    for part in (asc[:half], asc[half:]):
        out += part[0::2] + part[1::2][::-1]
    return out


def smooth(items: list[Cand], L: Listener) -> list[Cand]:
    """No step past the listener's skip cliff where a later track can take that place."""
    sp = L.space
    if sp is None or len(items) < 3:
        return list(items)
    out = list(items)
    for i in range(1, len(out) - 1):
        a = _z(sp, out[i - 1].track_id)
        d = _dist(a, _z(sp, out[i].track_id))
        if d is None or d <= sp.cliff:
            continue
        for j in range(i + 1, len(out)):
            dj = _dist(a, _z(sp, out[j].track_id))
            if dj is not None and dj <= sp.cliff:
                out[i], out[j] = out[j], out[i]
                break
    return out


def session_point(L: Listener) -> np.ndarray | None:
    if L.space is None or not L.session:
        return None
    return ema_point([L.space.snd(t) for t in L.session])


def bridge(
    now: np.ndarray, chosen: list[Cand], spare: list[Cand], want: int, L: Listener
) -> tuple[list[Cand], list[Cand]]:
    """`moment = shift`: up to four tracks that walk from the session's point to the
    request's centre, each the pool track nearest its step on the straight line, none a
    jump past the cliff. Returns (bridge, the rest of the list without it)."""
    sp = L.space
    assert sp is not None
    pts = [z for c in chosen[:5] if (z := _z(sp, c.track_id)) is not None]
    if not pts:
        return [], chosen
    target = np.mean(pts, axis=0)
    gap = float(np.linalg.norm(target - now))
    if gap <= sp.careful:  # the request already sounds like the session: nothing to cross
        return [], chosen
    steps = max(BRIDGE_MIN, min(BRIDGE_MAX, math.ceil(gap / sp.careful), want // 3))
    if want // 3 < BRIDGE_MIN:
        steps = min(steps, max(0, want // 3))
    used: set[str] = set()
    out: list[Cand] = []
    prev = now
    pool = chosen + spare
    for i in range(1, steps + 1):
        p = now + (i / (steps + 1)) * (target - now)
        best, best_d = None, float("inf")
        for c in pool:
            z = _z(sp, c.track_id)
            if z is None or c.track_id in used:
                continue
            if float(np.linalg.norm(z - prev)) > sp.cliff:
                continue
            d = float(np.linalg.norm(z - p))
            if d < best_d:
                best, best_d = c, d
        if best is None:  # nothing walks on from here: a shorter bridge, not a forced one
            break
        out.append(best)
        used.add(best.track_id)
        prev = _z(sp, best.track_id)  # type: ignore[assignment]
    rest = [c for c in chosen if c.track_id not in used]
    return out, rest[: max(0, want - len(out))]


def nearest_first(items: list[Cand], point: np.ndarray, L: Listener) -> list[Cand]:
    if not items:
        return items
    d = [_dist(point, _z(L.space, c.track_id)) for c in items]
    known = [(x, i) for i, x in enumerate(d) if x is not None]
    if not known:
        return items
    i = min(known)[1]
    return [items[i], *items[:i], *items[i + 1 :]]


# ------------------------------------------------------------------ the whole


def assemble(
    pool: list[Cand],
    L: Listener,
    k: Knobs,
    want: int,
    *,
    artist_named: bool = False,
) -> Assembly:
    dropped: Counter[str] = Counter()
    kept: list[Cand] = []
    for c in sorted(pool, key=lambda c: c.rank):
        why = drop_reason(c, L, k)
        if why:
            dropped[why] += 1
        else:
            kept.append(c)

    reasons: dict[str, list[str]] = {}
    if k.pick == "source":
        # the source's own list, in its own order: only what must not come back is gone
        got = kept[:want] if not k.minutes else pick(kept, want, caps=False, minutes=k.minutes)
        return Assembly([c.track_id for c in got], reasons, dropped, moment="ignore")

    w = TASTE_WEIGHT.get(k.taste, 0.3) * L.confidence
    n = max(1, len(kept))
    score: dict[str, float] = {}
    for i, c in enumerate(kept):
        rel = 1.0 - i / n
        taste, why = personal_score(c, L)
        reasons[c.track_id] = why
        score[c.track_id] = (1 - w) * rel + w * taste - penalty(c, L)
    ranked = sorted(kept, key=lambda c: -score[c.track_id])
    chosen = pick(ranked, want, caps=not artist_named, minutes=k.minutes)
    spare = [c for c in ranked if c not in chosen]

    now = session_point(L) if k.moment != "ignore" else None
    moment = "ignore"
    lead: list[Cand] = []
    if now is not None and k.moment in ("shift", "auto"):
        lead, chosen = bridge(now, chosen, spare, len(chosen), L)
        moment = "shift" if lead else ("follow" if k.moment == "auto" else "ignore")
    elif now is not None and k.moment == "follow":
        moment = "follow"

    body = arc_order(chosen, k.arc, L)
    if k.arc == "flat":
        anchor = _z(L.space, lead[-1].track_id) if lead else (now if moment == "follow" else None)
        if anchor is not None:
            body = nearest_first(body, anchor, L)
        body = smooth(body, L)
    for c in lead:
        reasons.setdefault(c.track_id, []).insert(0, "bridge")
    order = lead + body
    return Assembly(
        [c.track_id for c in order], reasons, dropped, bridge=len(lead), moment=moment, weight=w
    )

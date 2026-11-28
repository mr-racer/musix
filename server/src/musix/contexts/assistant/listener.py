"""What the assistant reads of the listener for one turn (assistant-personal design §4):
a handful of indexed SELECTs, scoped to the account, turned into the plain `Listener` the
assembler works on — and the step that runs the assembler over a finished payload."""

from __future__ import annotations

import contextlib
import logging
import re
import uuid
from typing import Any

import sqlalchemy as sa
from sqlalchemy.ext.asyncio import AsyncSession

from musix.contexts.assistant.assemble import Assembly, Cand, Listener, TrackStat, assemble
from musix.contexts.assistant.knobs import Knobs, as_dict

log = logging.getLogger(__name__)

RECENT_DAYS = 3  # owner, 2026-11-15: what was heard in the last three days does not come back
SESSION_MIN = 60  # the session is the last hour; older than that there is no «now»
SESSION_TRACKS = 8
POOL_FACTOR = 3  # a branch hands over three times what is shown, the assembler picks
POOL_MAX = 60
NEXT_ALBUM_HEARD = 0.8  # an album is «heard whole» at 80 % of its tracks finished
MENTION = 3  # the line names «огонь» or new songs only when there are a few of them

_RECENT = sa.text("""
SELECT DISTINCT le.track_id, t.song_id FROM listen_events le JOIN tracks t ON t.id = le.track_id
WHERE le.account_id = :a AND le.started_at > now() - make_interval(days => :days)""")
_MARKS = sa.text("""
SELECT DISTINCT ON (ts.track_id) ts.track_id, ts.kind, t.song_id
FROM taste_signals ts JOIN tracks t ON t.id = ts.track_id
WHERE ts.account_id = :a AND ts.kind IN ('fire', 'water')
ORDER BY ts.track_id, ts.created_at DESC""")
_LESS = sa.text("""
SELECT DISTINCT artist_id FROM stream_feedback
WHERE account_id = :a AND kind = 'less_like_this' AND artist_id IS NOT NULL""")
_META = sa.text("""
SELECT t.id, t.song_id, t.primary_artist_id, t.album_id, t.duration_ms, t.title FROM tracks t
WHERE t.account_id = :a AND t.id = ANY(:ids)""")
_STATS = sa.text("""
SELECT track_id, listens, fulls, quick_skips,
       EXTRACT(EPOCH FROM now() - last_played_at) / 86400 AS days
FROM account_track_stats WHERE account_id = :a AND track_id = ANY(:ids)""")
_ARTISTS = sa.text("""
SELECT artist_id, listens, fulls, quick_skips FROM account_artist_stats
WHERE account_id = :a AND artist_id = ANY(:ids)""")
_SEEN = sa.text("SELECT count(*) FROM listen_events WHERE account_id = :a")
_SESSION = sa.text("""
SELECT track_id FROM listen_events
WHERE account_id = :a AND started_at > now() - make_interval(mins => :mins)
ORDER BY started_at DESC LIMIT :n""")
_PLAYING = sa.text("""
SELECT state FROM playback_sessions
WHERE account_id = :a AND updated_at > now() - make_interval(mins => 15)
ORDER BY updated_at DESC LIMIT 1""")
_ALBUMS = sa.text("""
SELECT al.id, al.title, coalesce(ar.name, '') AS artist,
       al.cover_image_id, coalesce(al.original_year, al.year) AS year,
       count(t.id) AS n,
       count(t.id) FILTER (WHERE s.fulls > 0) AS heard
FROM albums al
JOIN tracks t ON t.album_id = al.id AND t.account_id = :a AND t.deleted_at IS NULL
LEFT JOIN artists ar ON ar.id = al.album_artist_id
LEFT JOIN account_track_stats s ON s.account_id = :a AND s.track_id = t.id
WHERE al.id = ANY(:ids)
GROUP BY al.id, al.title, ar.name, al.cover_image_id, al.original_year, al.year""")


SHORT_S = 90  # as contexts.sound.query.MIN_SONG_S
_SKIT = re.compile(r"\b(?:skit|interlude|интерлюдия|скит)\b", re.I)


def _short(duration_ms: int | None, title: str | None) -> bool:
    return bool((duration_ms and duration_ms < SHORT_S * 1000) or _SKIT.search(title or ""))


def pool_size(want: int) -> int:
    return max(want, min(want * POOL_FACTOR, POOL_MAX))


def _uuids(ids: list[str]) -> list[uuid.UUID]:
    out = []
    for i in ids:
        with contextlib.suppress(ValueError, TypeError):
            out.append(uuid.UUID(str(i)))
    return out


async def load(
    s: AsyncSession, account: uuid.UUID, pool_ids: list[str], *, extra_recent: list[str] = ()
) -> tuple[Listener, dict[str, Cand]]:
    """The listener for this turn and the pool's tracks as candidates (metadata attached)."""
    from musix.contexts.stream import regions

    a = {"a": account}
    ids = _uuids(pool_ids)
    recent = (await s.execute(_RECENT, {**a, "days": RECENT_DAYS})).all()
    marks = (await s.execute(_MARKS, a)).all()
    less = {str(r[0]) for r in (await s.execute(_LESS, a)).all()}
    meta = {str(r.id): r for r in (await s.execute(_META, {**a, "ids": ids})).all()}
    stats = {
        str(r.track_id): TrackStat(
            r.listens or 0,
            r.fulls or 0,
            r.quick_skips or 0,
            None if r.days is None else float(r.days),
        )
        for r in (await s.execute(_STATS, {**a, "ids": ids})).all()
    }
    artist_ids = list({r.primary_artist_id for r in meta.values() if r.primary_artist_id})
    artists = {
        str(r.artist_id): TrackStat(r.listens or 0, r.fulls or 0, r.quick_skips or 0)
        for r in (await s.execute(_ARTISTS, {**a, "ids": artist_ids})).all()
    }
    seen = int(await s.scalar(_SEEN, a) or 0)
    session = [
        str(r[0])
        for r in (await s.execute(_SESSION, {**a, "mins": SESSION_MIN, "n": SESSION_TRACKS})).all()
    ][::-1]
    playing = await s.scalar(_PLAYING, a)
    if isinstance(playing, dict):
        # the track on the player now has no listen event yet: it is the session's tip
        with contextlib.suppress(IndexError, TypeError, ValueError):
            cur = str(playing["trackIds"][int(playing.get("index") or 0)])
            if not session or session[-1] != cur:
                session.append(cur)
    space = None
    try:
        space = await regions.load(s, account)
    except Exception:  # a missing space only means no sound in the personal part
        log.warning("[assistant] sound space unavailable", exc_info=True)

    fire = frozenset(str(r.track_id) for r in marks if r.kind == "fire")
    water_rows = [r for r in marks if r.kind == "water"]
    L = Listener(
        listens_seen=seen,
        recent_tracks=frozenset([str(r.track_id) for r in recent] + [str(x) for x in extra_recent]),
        recent_songs=frozenset(str(r.song_id) for r in recent if r.song_id),
        fire=fire,
        water=frozenset(str(r.track_id) for r in water_rows),
        water_songs=frozenset(str(r.song_id) for r in water_rows if r.song_id),
        less_artists=frozenset(less),
        stats=stats,
        artists=artists,
        space=space,
        session=tuple(session),
    )
    cands = {
        tid: Cand(
            track_id=tid,
            rank=n,
            song_id=str(m.song_id) if m.song_id else None,
            artist_id=str(m.primary_artist_id) if m.primary_artist_id else None,
            album_id=str(m.album_id) if m.album_id else None,
            duration_s=(m.duration_ms / 1000.0) if m.duration_ms else None,
            short=_short(m.duration_ms, m.title),
        )
        for n, tid in enumerate(pool_ids)
        if (m := meta.get(tid)) is not None
    }
    return L, cands


async def next_album(
    s: AsyncSession, account: uuid.UUID, picked: list[Cand]
) -> dict[str, Any] | None:
    """An album to hear whole after the list: the one most of the list comes from (two
    tracks at least), else the first track's, if the listener has not finished it yet."""
    from collections import Counter

    count = Counter(c.album_id for c in picked if c.album_id)
    if not count:
        return None
    order = [al for al, n in count.most_common() if n >= 2]
    first = next((c.album_id for c in picked if c.album_id), None)
    if first and first not in order:
        order.append(first)
    rows = {
        str(r.id): r for r in (await s.execute(_ALBUMS, {"a": account, "ids": _uuids(order)})).all()
    }
    for al in order:
        r = rows.get(al)
        if r is None or r.n < 4:  # a single or an EP is not an album to sit with
            continue
        if r.heard / r.n >= NEXT_ALBUM_HEARD:
            continue
        return {
            "album_id": al,
            "title": r.title,
            "artist": r.artist,
            "tracks": r.n,
            "year": r.year,
            "cover_image_id": str(r.cover_image_id) if r.cover_image_id else None,
        }
    return None


async def apply(
    s: AsyncSession,
    account: uuid.UUID,
    tracks: list[dict[str, Any]],
    knobs: Knobs,
    want: int,
    *,
    artist_named: bool = False,
    extra_recent: list[str] = (),
) -> tuple[list[dict[str, Any]], Assembly, dict[str, Any] | None]:
    """Run the assembler over a payload's track rows (pool order = relevance). Returns the
    new rows (each with `why`), the assembly, and the album to hear next."""
    ids = [str(t.get("track_id")) for t in tracks if t.get("track_id")]
    L, cands = await load(s, account, ids, extra_recent=extra_recent)
    pool = [cands[t] for t in ids if t in cands]
    asm = assemble(pool, L, knobs, want, artist_named=artist_named)
    by_id = {str(t.get("track_id")): t for t in tracks}
    rows = []
    for tid in asm.track_ids:
        row = dict(by_id[tid])
        row["why"] = asm.reasons.get(tid, [])
        rows.append(row)
    nxt = await next_album(s, account, [cands[t] for t in asm.track_ids if t in cands])
    log.info(
        "[assistant] assembled %d of %d (dropped %s) knobs=%s weight=%.2f moment=%s bridge=%d",
        len(rows),
        len(ids),
        dict(asm.dropped),
        as_dict(knobs),
        asm.weight,
        asm.moment,
        asm.bridge,
    )
    return rows, asm, nxt


async def prefilter(
    s: AsyncSession,
    account: uuid.UUID,
    ids: list[str],
    cap: int,
    knobs: Knobs,
    *,
    extra_recent: list[str] = (),
) -> list[str]:
    """Before a model curates a big source (a soundtrack of 300): drop what this listener
    must not get, and with `pick = taste` keep the 2·cap that suit them best, in the
    source's own order — so the model's picks are not spent on what would be dropped."""
    from musix.contexts.assistant.assemble import drop_reason, personal_score

    L, cands = await load(s, account, ids, extra_recent=extra_recent)
    keep = [t for t in ids if t in cands and drop_reason(cands[t], L, knobs) is None]
    if knobs.pick != "taste" or len(keep) <= 2 * cap:
        return keep
    w = 0.5 * L.confidence
    n = len(keep)
    score = {
        t: (1 - w) * (1 - i / n) + w * personal_score(cands[t], L)[0] for i, t in enumerate(keep)
    }
    top = set(sorted(keep, key=lambda t: -score[t])[: 2 * cap])
    return [t for t in keep if t in top]


def _n(n: int, one: str, few: str, many: str) -> str:
    from musix.assistant.humanize import plural_ru

    return f"{n} {plural_ru(n, one, few, many)}"


def note(asm: Assembly, nxt: dict[str, Any] | None, lang: str = "ru") -> str:
    """What the assembler did, in a sentence or three — written by code from what it
    measured, so there is nothing to invent (design §8)."""
    shown = len(asm.track_ids)
    why = [asm.reasons.get(t, []) for t in asm.track_ids]
    fire = sum("fire_near" in w for w in why)
    new = sum(("new" in w or "new_from_known" in w) for w in why)
    if lang != "ru":
        parts = []
        if asm.bridge == 1:
            parts.append("The first track eases in from what's playing now.")
        elif asm.bridge > 1:
            parts.append(
                "Started with a couple of tracks closer to what's playing for a smoother transition."
            )
        if fire >= MENTION and asm.weight > 0:
            parts.append(f"{fire} of {shown} sit close to what you marked with fire.")
        if asm.dropped.get("recent"):
            parts.append("What you heard in the last three days is left out.")
        return " ".join(parts)
    parts = []
    if asm.bridge == 1:
        parts.append("Первый трек — мягкий переход от того, что сейчас играет.")
    elif asm.bridge == 2:
        parts.append(
            "В начале — пара треков поближе к твоему текущему звуку, чтобы переход был мягче."
        )
    elif asm.bridge > 2:
        parts.append(
            f"В начале — {_n(asm.bridge, 'трек', 'трека', 'треков')} поближе к твоему текущему"
            " звуку, чтобы переход был мягче."
        )
    if asm.weight > 0 and fire >= MENTION:
        parts.append(f"{fire} из {shown} — рядом с тем, что ты отметил огнём.")
    if asm.weight > 0 and MENTION <= new < shown:
        parts.append(f"{_n(new, 'песня', 'песни', 'песен').capitalize()} ты ещё не слушал.")
    if asm.dropped.get("recent"):
        parts.append("Слышанное за последние три дня убрал.")
    return " ".join(parts)


# ---------------------------------------------------------------- open playlists (§6 в)

# «собери мне что-нибудь на вечер», «плейлист на час для дороги»: a list asked for an
# occasion or for the listener themself, with nothing to search for
_OPEN = re.compile(
    r"\b(?:на вечер|на утро|на ночь|на выходные|в дорогу|для дороги|в машину|за рул\w*"
    r"|на работу|для работы|для учеб\w*|на прогулку|для прогулки|для вечеринки|на вечеринку"
    r"|для меня|под меня|мне что[ ]?(?:то|нибудь)|что[ ]?нибудь|на мой вкус"
    r"|на \d+ (?:минут\w*|мин|час\w*)|на час|на полчаса)\b"
)
_FAME = re.compile(r"\b(?:хит\w*|популярн\w*|известн\w*|лучш\w*|топ\w*|чарт\w*|главн\w*)\b")

# shares of the pool by `known` (design §6 в): loved & forgotten, heard nearby, new nearby,
# new from loved artists
BASKETS = {
    "any": (0.4, 0.3, 0.3, 0.0),
    "heard": (0.7, 0.3, 0.0, 0.0),
    "new": (0.0, 0.0, 0.7, 0.3),
}

_LOVED_FORGOTTEN = sa.text("""
SELECT s.track_id FROM account_track_stats s JOIN tracks t ON t.id = s.track_id
WHERE s.account_id = :a AND t.deleted_at IS NULL AND s.fulls >= 2
  AND s.fulls > 2 * s.quick_skips AND s.last_played_at < now() - interval '30 days'
ORDER BY s.fulls DESC LIMIT :n""")
_HEARD = sa.text("""
SELECT s.track_id FROM account_track_stats s JOIN tracks t ON t.id = s.track_id
WHERE s.account_id = :a AND t.deleted_at IS NULL AND s.fulls >= 1
  AND s.fulls >= s.quick_skips
ORDER BY random() LIMIT :n""")
_UNHEARD_OF_LOVED = sa.text("""
SELECT t.id FROM tracks t
JOIN account_artist_stats ar ON ar.account_id = :a AND ar.artist_id = t.primary_artist_id
LEFT JOIN account_track_stats s ON s.account_id = :a AND s.track_id = t.id
WHERE t.account_id = :a AND t.deleted_at IS NULL AND coalesce(s.listens, 0) = 0
  AND ar.fulls >= 5 AND ar.fulls > 2 * ar.quick_skips
ORDER BY ar.fulls DESC, random() LIMIT :n""")
_UNHEARD = sa.text("""
SELECT t.id FROM tracks t
LEFT JOIN account_track_stats s ON s.account_id = :a AND s.track_id = t.id
WHERE t.account_id = :a AND t.deleted_at IS NULL AND coalesce(s.listens, 0) = 0""")
_MF = sa.text("SELECT id, media_file_id FROM tracks WHERE account_id = :a AND id = ANY(:ids)")


def is_open(message: str, plan: Any) -> bool:
    """A playlist request with nothing to search for: no artist, work, era, song or sound,
    no fame word, and an occasion or «для меня» in the words."""
    from musix.contexts.search.normalize import fold

    f = getattr(plan, "filters", None)
    if f is None or any((f.artist, f.work, f.era, f.song, f.sound, f.style)):
        return False
    t = fold(message)
    return bool(_OPEN.search(t)) and not _FAME.search(t)


async def open_pool(
    s: AsyncSession, account: uuid.UUID, want: int, knobs: Knobs
) -> list[tuple[str, str]]:
    """The pool of an open playlist from the listener's own taste, baskets interleaved by
    their shares; (track_id, media_file_id), best first. The assembler takes it from here."""
    from musix.contexts.stream import regions

    n = pool_size(want)
    shares = BASKETS.get(knobs.known, BASKETS["any"])
    a = {"a": account}
    loved = [str(r[0]) for r in (await s.execute(_LOVED_FORGOTTEN, {**a, "n": n})).all()]
    heard = [str(r[0]) for r in (await s.execute(_HEARD, {**a, "n": 3 * n})).all()]
    of_loved = [str(r[0]) for r in (await s.execute(_UNHEARD_OF_LOVED, {**a, "n": n})).all()]
    new: list[str] = []
    space = await regions.load(s, account)
    if shares[2] and space is not None:
        unheard = {str(r[0]) for r in (await s.execute(_UNHEARD, a)).all()}
        idx = [i for i, t in enumerate(space.track_ids) if t in unheard]
        if idx:
            if space.taste is not None:  # the nightly P(heard to the end)
                order = sorted(idx, key=lambda i: -float(space.taste[i]))  # type: ignore[index]
            else:  # else: nearest to the regions the listener is served most
                c = space.centroids[int(space.served_share.argmax())]
                order = sorted(idx, key=lambda i: float(((space.Z[i] - c) ** 2).sum()))
            new = [space.track_ids[i] for i in order[: 3 * n]]
    if space is not None and space.taste is not None:  # heard, best for the sound taste first
        heard.sort(key=lambda t: -float(space.taste[space.index[t]]) if t in space.index else 0.0)
    baskets = [loved, heard, new, of_loved]
    quota = [round(sh * n) for sh in shares]
    out: list[str] = []
    seen: set[str] = set()
    took = [0] * 4
    pos = [0] * 4
    while len(out) < n and any(took[b] < quota[b] and pos[b] < len(baskets[b]) for b in range(4)):
        for b in range(4):
            while took[b] < quota[b] and pos[b] < len(baskets[b]):
                t = baskets[b][pos[b]]
                pos[b] += 1
                if t not in seen:
                    seen.add(t)
                    out.append(t)
                    took[b] += 1
                    break
    mf = {
        str(r.id): str(r.media_file_id)
        for r in (await s.execute(_MF, {**a, "ids": _uuids(out)})).all()
    }
    return [(t, mf[t]) for t in out if t in mf]

"""«Полка» of the phone's library: loading, storing and showing it. What goes on it is
`shelf_pick.py`, its words are `shelf_texts.py`.

A shelf is made ahead of time by `shelf:refresh` (every ten minutes, when one is due), so
the library opens with it ready; the request path only reads the last row. Its numbers
stand as they were when it was made: playing an album from the shelf does not change the
reason it is there. The listener's «другая полка» is made on the spot for the next vibe,
its words follow from the `ai` queue."""

from __future__ import annotations

import datetime as dt
import logging
import uuid
from collections import defaultdict
from dataclasses import dataclass
from typing import Any

import numpy as np
import sqlalchemy as sa
from qdrant_client import AsyncQdrantClient
from sqlalchemy.dialects.postgresql import JSONB
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from musix.contexts.library.models import albums
from musix.contexts.screens import schemas as S
from musix.contexts.screens import shelf_pick as P
from musix.contexts.screens import shelf_texts as X
from musix.contexts.screens import weather
from musix.contexts.screens.service import Ctx, album_cards
from musix.infra.changelog import notify
from musix.infra.llm import Llm
from musix.infra.ml_client import MlClient

log = logging.getLogger(__name__)
SM = async_sessionmaker[AsyncSession]

KEPT_ROWS = 20  # per account; the picking looks back KEEP_SHELVES
HEARD_SHARE = 0.5  # of a song: it counts as what is playing now
SKIT_MS = 60_000

_prompts: np.ndarray | None = None  # the sky's text vectors, once per process


@dataclass(frozen=True)
class Place:
    """Where the listener is: the weather's coordinates and the clock."""

    latlon: str | None
    proxy: str | None
    tz: int  # minutes


_TRACKS = sa.text("""
SELECT t.id, t.media_file_id, t.album_id, coalesce(nullif(t.title_display, ''), t.title) AS title,
       t.artist_display, coalesce(t.duration_ms, 0) <= :skit AS skit,
       coalesce(st.plays, 0) AS plays, CASE WHEN st.plays > 0 THEN st.last_played_at END AS last,
       coalesce(ar.name, t.artist_display) AS artist
FROM tracks t
LEFT JOIN albums al ON al.id = t.album_id
LEFT JOIN artists ar ON ar.id = al.album_artist_id
LEFT JOIN account_track_stats st ON st.track_id = t.id AND st.account_id = t.account_id
WHERE t.account_id = :a AND t.deleted_at IS NULL
""")
_HEARD = sa.text("""
SELECT e.track_id, t.media_file_id, e.started_at, a.name AS artist FROM listen_events e
JOIN tracks t ON t.id = e.track_id AND t.deleted_at IS NULL
LEFT JOIN artists a ON a.id = t.primary_artist_id
WHERE e.account_id = :a AND e.started_at > :since AND e.started_at <= :now
  AND e.played_ms >= :share * coalesce(nullif(e.duration_ms, 0), t.duration_ms)
ORDER BY e.started_at DESC
""")
_LAST_ROWS = sa.text("SELECT * FROM album_shelves WHERE account_id = :a ORDER BY id DESC LIMIT :n")
_VIBES = sa.text("SELECT vibes FROM taste_profile WHERE account_id = :a")
_FACTS = sa.text("""
SELECT t.album_id, coalesce(nullif(t.title_display, ''), t.title) AS title, v.phrase,
       (SELECT r.target_text FROM song_relations r WHERE r.song_id = t.song_id
          AND r.kind = 'sample' AND r.verified IS NOT FALSE ORDER BY r.id LIMIT 1) AS sample
FROM tracks t LEFT JOIN song_vibes v ON v.song_id = t.song_id AND v.lang = 'ru'
WHERE t.account_id = :a AND t.deleted_at IS NULL AND t.album_id = ANY(:albums)
ORDER BY t.album_id, t.disc_no NULLS FIRST, t.track_no NULLS LAST
""")


async def last_row(sm: SM, account_id: uuid.UUID) -> Any | None:
    async with sm() as s:
        return (await s.execute(_LAST_ROWS, {"a": account_id, "n": 1})).one_or_none()


def key_vec(row: Any | None) -> np.ndarray | None:
    return None if row is None else np.frombuffer(row.key, np.float32)


async def _vectors(
    q: AsyncQdrantClient, account_id: uuid.UUID, only: list[str] | None = None
) -> dict[str, np.ndarray]:
    """media file id → unit CLAP: the whole library, or `only` these files."""
    from musix.contexts.screens.picks import _clap
    from musix.contexts.stream.jobs import clap_of

    if only is None:
        got = await clap_of(q, account_id)
    else:
        got = {str(k): v for k, v in (await _clap(q, [uuid.UUID(x) for x in only])).items()}
    return {k: u for k, v in got.items() if (u := P.unit(v)) is not None}


async def heard_now(
    sm: SM, q: AsyncQdrantClient, account_id: uuid.UUID, now: dt.datetime
) -> np.ndarray | None:
    """The sound of the last hours: the cheap half of «is a shelf due»."""
    async with sm() as s:
        rows = (
            await s.execute(
                _HEARD,
                {"a": account_id, "since": now - P.RECENT, "now": now, "share": HEARD_SHARE},
            )
        ).all()
    if len(rows) < P.RECENT_MIN:
        return None
    vecs = await _vectors(q, account_id, list({str(r.media_file_id) for r in rows}))
    return P.now_vibe(
        [(r.started_at, vecs[m]) for r in rows if (m := str(r.media_file_id)) in vecs], now
    )


async def _prompt_vecs(ml: MlClient | None) -> np.ndarray | None:
    global _prompts
    if _prompts is None and ml is not None:
        try:
            _prompts = await ml.clap_text(list(P.PROMPTS), priority="interactive")
        except Exception:  # no ml-clap: a shelf without the weather
            log.warning("[shelf] no text vectors for the sky", exc_info=True)
    return _prompts


async def make(
    sm: SM,
    q: AsyncQdrantClient,
    ml: MlClient | None,
    account_id: uuid.UUID,
    place: Place,
    now: dt.datetime | None = None,
    other: bool = False,
) -> int | None:
    """A new shelf; its id, or None when there is nothing to make it of. `other`: the
    listener turned the shelf over, so it is for the vibe after the current one."""
    row = await plan(sm, q, ml, account_id, place, now or dt.datetime.now(dt.UTC), other)
    return None if row is None else await _save(sm, account_id, row)


async def plan(
    sm: SM,
    q: AsyncQdrantClient,
    ml: MlClient | None,
    account_id: uuid.UUID,
    place: Place,
    now: dt.datetime,
    other: bool,
) -> dict[str, Any] | None:
    """What the new shelf would be: `album_shelves`' values. Only reads."""
    async with sm() as s:
        rows = (await s.execute(_TRACKS, {"a": account_id, "skit": SKIT_MS})).all()
        heard = (
            await s.execute(
                _HEARD,
                {"a": account_id, "since": now - P.RECENT, "now": now, "share": HEARD_SHARE},
            )
        ).all()
        before = (await s.execute(_LAST_ROWS, {"a": account_id, "n": P.KEEP_SHELVES})).all()
        vibes = list(await s.scalar(_VIBES, {"a": account_id}) or [])
    if not vibes:
        return None
    clap = await _vectors(q, account_id)
    of_track = {str(r.id): clap[m] for r in rows if (m := str(r.media_file_id)) in clap}
    names = {str(r.id): r.artist_display for r in rows}

    moods = []  # (vibe, its centroid)
    for v in vibes:
        c = P.centroid(of_track[m] for m in v.get("members") or [] if m in of_track)
        if c is not None:
            moods.append((v, c))
    if not moods:
        return None

    by: dict[uuid.UUID, list[Any]] = defaultdict(list)
    for r in rows:
        if r.album_id is not None:
            by[r.album_id].append(r)
    library = P.eligible(
        P.Album(
            id=a,
            artist=rs[0].artist or "",
            songs=[
                P.Song(r.id, r.title, int(r.plays), of_track.get(str(r.id)), bool(r.skit))
                for r in rs
            ],
            last=max((r.last for r in rs if r.last is not None), default=None),
        )
        for a, rs in by.items()
    )

    sound = P.now_vibe(
        [(r.started_at, v) for r in heard if (v := of_track.get(str(r.track_id))) is not None], now
    )
    tracks_of = [str(v.get("track")) for v, _ in moods]
    prev = before[0].vibe_track if before else None
    at = tracks_of.index(prev) if other and prev in tracks_of else (0 if other else None)
    i = P.choose_vibe([c for _, c in moods], None if other else sound, at)
    vibe, centre = moods[i]
    key = P.key_of(centre, None if other else sound)
    turn = next((c for j, (_, c) in enumerate(moods) if j != i and float(c @ key) < 0.8), None)
    shown = {uuid.UUID(x["album"]) for b in before for x in b.items}
    picks = P.pick(library, key, now, shown, turn)
    if len(picks) < 2:  # a small library: nothing to choose from without repeats
        picks = P.pick(library, key, now, set(), turn)
    if not picks:
        return None

    items = [_item(p) for p in picks]
    sky = await _sky(ml, place, picks, library, key, now, shown)
    if sky is not None:
        sp = sky[1]
        if sp.swapped:
            role: P.Role = "never" if sp.album.plays == 0 else "hit"
            if sp.album.last is not None and now - sp.album.last > P.LEFT:
                role = "left"
            items[sp.index] = _item(P.Pick(sp.album, role, sp.song))
    recent = not other and sound is not None
    after = _artists([r.artist for r in heard] if recent else
                     [names.get(m, "") for m in vibe.get("members") or []])  # fmt: skip
    return {
        "now": now,
        "vt": str(vibe.get("track")),
        "vn": vibe.get("name"),
        "after": after,
        "recent": recent,
        "key": key.astype(np.float32).tobytes(),
        "items": items,
        "sky": {"kind": sky[0], "index": sky[1].index, "song": sky[1].song.title} if sky else None,
    }


_INSERT = sa.text("""
INSERT INTO album_shelves
    (account_id, made_at, vibe_track, vibe_name, after, recent, key, items, sky)
VALUES (:a, :now, :vt, :vn, :after, :recent, :key, :items, :sky) RETURNING id
""").bindparams(
    sa.bindparam("items", type_=JSONB), sa.bindparam("sky", type_=JSONB(none_as_null=True))
)
_TRIM = sa.text("""
DELETE FROM album_shelves WHERE account_id = :a AND id NOT IN
    (SELECT id FROM album_shelves WHERE account_id = :a ORDER BY id DESC LIMIT :n)
""")


async def _save(sm: SM, account_id: uuid.UUID, row: dict[str, Any]) -> int:
    async with sm() as s:
        new = await s.scalar(_INSERT, {"a": account_id, **row})
        await s.execute(_TRIM, {"a": account_id, "n": KEPT_ROWS})
        await s.commit()
    return int(new)


def _item(p: P.Pick) -> dict[str, Any]:
    a = p.album
    return {
        "album": str(a.id),
        "role": p.role,
        "plays": a.plays,
        "songs": len(a.full),
        "heard": a.heard,
        "last": a.last.isoformat() if a.last else None,
        "song": p.song.title if p.song else None,
        "songPlays": p.song.plays if p.song else 0,
        "text": None,
    }


def _artists(names: list[str]) -> list[str]:
    """The first two, each once; «A, B feat. C» counts as A."""
    import re

    first = [re.split(r",| feat\.? | ft\.? ", n or "")[0].strip() for n in names]
    return [n for n in dict.fromkeys(first) if n][:2]


async def _sky(
    ml: MlClient | None,
    place: Place,
    picks: list[P.Pick],
    library: list[P.Album],
    key: np.ndarray,
    now: dt.datetime,
    shown: set[uuid.UUID],
) -> tuple[P.Sky, P.SkyPick] | None:
    kind = P.steady(*await weather.day(place.latlon, place.proxy))
    if kind is None or (prompts := await _prompt_vecs(ml)) is None:
        return None
    got = P.for_sky(picks, library, key, P.sky_scores(library, prompts, kind), now, shown)
    return (kind, got) if got else None


async def sources_of(sm: SM, account_id: uuid.UUID, ids: list[uuid.UUID]) -> list[X.Source]:
    """The checked facts of every album, in the order given: one-liners first, then samples."""
    async with sm() as s:
        facts = (await s.execute(_FACTS, {"a": account_id, "albums": ids})).all()
        cards = {
            r.id: r
            for r in await s.execute(
                sa.text("""
                SELECT al.id, al.title, ar.name AS artist FROM albums al
                LEFT JOIN artists ar ON ar.id = al.album_artist_id WHERE al.id = ANY(:i)"""),
                {"i": ids},
            )
        }
    lines: dict[uuid.UUID, list[tuple[str, str]]] = defaultdict(list)
    for r in facts:
        if r.phrase:
            lines[r.album_id].append((r.title, r.phrase))
    for r in facts:
        if r.sample:
            lines[r.album_id].append((r.title, f"взят сэмпл из {r.sample}"))
    return [
        X.Source(cards[i].artist or "", cards[i].title, X.usable(lines[i]))
        if i in cards
        else X.Source("", "", ())
        for i in ids
    ]


async def write_texts(sm: SM, llm: Llm, account_id: uuid.UUID) -> int:
    """Muse's phrases for the last shelf, when it has none yet; how many came."""
    row = await last_row(sm, account_id)
    if row is None or row.texts_at is not None:
        return 0
    sources = await sources_of(sm, account_id, [uuid.UUID(x["album"]) for x in row.items])
    texts = await X.write(llm, sources, turn=int(row.id))
    items = [{**x, "text": texts.get(n)} for n, x in enumerate(row.items)]
    async with sm() as s:
        await s.execute(
            sa.text(
                "UPDATE album_shelves SET items = :items, texts_at = now() WHERE id = :id"
            ).bindparams(sa.bindparam("items", type_=JSONB)),
            {"items": items, "id": row.id},
        )
        await notify(s, account_id, "shelf")
        await s.commit()
    return len(texts)


def next_at(made: dt.datetime, tz: int) -> dt.datetime:
    """When the next shelf comes by the clock (the music may bring it sooner): never at night."""
    shift = dt.timedelta(minutes=tz)
    local = made + P.LIFE + shift
    if local.hour < P.MORNING:
        local = local.replace(hour=P.MORNING, minute=0, second=0, microsecond=0)
    return local - shift


async def show(c: Ctx, place: Place) -> S.ShelfOut | None:
    row = await last_row(c.sm, c.account_id)
    if row is None:
        return None
    ids = [uuid.UUID(x["album"]) for x in row.items]
    cards = {a.id: a for a in await album_cards(c, albums.c.id.in_(ids))}
    items = [
        (n, S.ShelfItem(
            album=cards[a], role=x["role"], plays=x["plays"], songs=x["songs"], heard=x["heard"],
            last_played_at=x["last"], song=x["song"], song_plays=x["songPlays"], text=x["text"],
        ))
        for n, (a, x) in enumerate(zip(ids, row.items, strict=True))
        if a in cards
    ]  # fmt: skip
    if not items:
        return None
    name = row.vibe_name
    if name is None:  # the vibe may have got its name after the shelf was made
        vibes = await c.run(lambda s: s.scalar(_VIBES, {"a": c.account_id}))
        name = next((v.get("name") for v in vibes or [] if v.get("track") == row.vibe_track), None)
    # the window is spoken of only while it is what it was
    sky = None
    if row.sky and P.steady(*await weather.day(place.latlon, place.proxy)) == row.sky["kind"]:
        at = next((i for i, (n, _) in enumerate(items) if n == row.sky["index"]), None)
        if at is not None:
            sky = S.ShelfSky(kind=row.sky["kind"], index=at, song=row.sky["song"])
    return S.ShelfOut(
        id=row.id,
        made_at=row.made_at,
        next_at=next_at(row.made_at, place.tz),
        name=name,
        after=list(row.after),
        recent=row.recent,
        items=[x for _, x in items],
        sky=sky,
        writing=row.texts_at is None,
        images=await c.images([x.album.cover_image_id for _, x in items]),
    )

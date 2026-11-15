"""Online lyrics on a quality ladder (spec `lyrics-sources-design` §5): every source says
which rung its answer stands on, and the best answer wins — lower is better.

    1 Yandex LRC            synced lines (+ Yandex's plain text for the stanzas)
    2 lrclib exact match    synced, matched on the length
    3 lrclib search         synced, checked by `matching.same_song`
    4 Yandex text
    5 the file's own tag    (read at ingest, not here)
    6 lrclib plain
    7 lyrics.ovh
    8 syncedlyrics          Megalobiz plain only (NetEase is gone: its CJK lines)

Sources are asked in order of the best rung they can give and the walk stops as soon as
no later source can beat what is in hand, or what is stored already (`below`). Every
source runs inside its shared budget and breaker (`infra/ratelimit`); a source that fails
or finds nothing hands over to the next."""

from __future__ import annotations

import asyncio
import uuid
from collections.abc import Awaitable, Callable
from contextvars import ContextVar
from dataclasses import dataclass, replace

import httpx
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from musix.contexts.intel import yandex_lyrics
from musix.contexts.intel.matching import same_song
from musix.contexts.library.sanitizer import lrc_text, sanitize_lrc, sanitize_lyrics
from musix.errors import Unavailable
from musix.infra.ratelimit import NotApplicable, Source, guard

YANDEX = Source("yandex-lyrics", rate=0.2, burst=2)  # ≤ 5 requests a song: ≤ 1 req/s
LRCLIB = Source("lrclib", rate=2.0, burst=4)
OVH = Source("lyrics.ovh", rate=2.5, burst=2)
SYNCED = Source("syncedlyrics", rate=0.5, burst=1)
UA = {"User-Agent": "MusiX/2 (self-hosted music player)"}
WORST = 9  # a stored text nobody could vouch for: any source replaces it
# a synced answer whose timing did not survive cleaning stands on the plain rung
_PLAIN = {1: 4, 2: 6, 3: 6}


@dataclass(frozen=True)
class Query:
    title: str
    artist: str
    album: str | None
    duration_s: float | None
    media_file_id: uuid.UUID | None = None
    yandex_track_id: str | None = None  # the imported file's own id
    account_id: uuid.UUID | None = None  # whose Yandex login to try first


@dataclass(frozen=True)
class Found:
    text: str
    source: str
    synced_lrc: str | None = None
    tier: int = 8
    verified: bool = True


Fetch = Callable[[Query], Awaitable[Found | None]]


# the pool `find` was given, for the sources that read the database (Yandex: its logins)
_sm: ContextVar[async_sessionmaker[AsyncSession]] = ContextVar("lyrics_sm")


async def yandex(q: Query) -> Found | None:
    got = await yandex_lyrics.lyrics(
        _sm.get(),
        prefer=q.account_id,
        mf_id=q.media_file_id,
        known_id=q.yandex_track_id,
        title=q.title,
        artist=q.artist,
        duration_s=q.duration_s,
    )
    if got is None or not (got.text or got.lrc):
        return None
    if got.lrc:
        return Found(got.text or lrc_text(got.lrc), "yandex", got.lrc, tier=1)
    return Found(got.text or "", "yandex", None, tier=4)


async def lrclib(q: Query) -> Found | None:
    params = {"track_name": q.title, "artist_name": q.artist}
    async with httpx.AsyncClient(timeout=8, headers=UA) as h:
        exact = bool(q.duration_s)
        r = await h.get(
            "https://lrclib.net/api/get",
            params={
                **params,
                **({"album_name": q.album} if q.album else {}),
                **({"duration": round(q.duration_s)} if q.duration_s else {}),
            },
        )
        if r.status_code == 404:  # exact match missed: the search, every hit checked
            exact = False
            r = await h.get("https://lrclib.net/api/search", params=params)
            hits = r.json() if r.status_code == 200 else []
            d = next(
                (
                    x
                    for x in hits
                    if x.get("plainLyrics")
                    and same_song(
                        q.title,
                        q.artist,
                        q.duration_s,
                        x.get("trackName"),
                        [x.get("artistName")],
                        x.get("duration"),
                    )
                ),
                None,
            )
        else:
            r.raise_for_status()
            d = r.json()
    if not d or d.get("instrumental") or not d.get("plainLyrics"):
        return None
    synced = d.get("syncedLyrics") or None
    tier = (2 if exact else 3) if synced else 6
    return Found(d["plainLyrics"], "lrclib", synced, tier=tier)


async def ovh(q: Query) -> Found | None:
    async with httpx.AsyncClient(timeout=8, headers=UA) as h:
        r = await h.get(f"https://api.lyrics.ovh/v1/{q.artist}/{q.title}")
    if r.status_code != 200:
        return None
    text = (r.json().get("lyrics") or "").replace("\\n", "\n").strip()
    return Found(text, "lyrics.ovh", tier=7, verified=False) if text else None


async def synced(q: Query) -> Found | None:
    import syncedlyrics  # blocking requests inside: run it off the loop

    text = await asyncio.to_thread(
        syncedlyrics.search,
        f"{q.title} {q.artist}",
        providers=["Megalobiz"],
        plain_only=True,
    )
    text = (text or "").strip()
    return Found(text, "syncedlyrics", tier=8, verified=False) if text else None


# (source, fetch, the best rung it can give), in the order they are asked
Link = tuple[Source, Fetch, int]
CHAIN: tuple[Link, ...] = (
    (YANDEX, yandex, 1),
    (LRCLIB, lrclib, 2),
    (OVH, ovh, 7),
    (SYNCED, synced, 8),
)


def clean(found: Found) -> Found | None:
    """The answer after the sanitizer, on the rung it still deserves; None when empty."""
    lrc = sanitize_lrc(found.synced_lrc)
    text = sanitize_lyrics(found.text) or (sanitize_lyrics(lrc_text(lrc)) if lrc else None)
    if not text:
        return None
    tier = found.tier if lrc or not found.synced_lrc else _PLAIN.get(found.tier, found.tier)
    return replace(found, text=text, synced_lrc=lrc, tier=tier)


async def find(
    sm: async_sessionmaker[AsyncSession],
    q: Query,
    chain: tuple[Link, ...] = CHAIN,
    below: int = WORST + 1,
) -> Found | None:
    """The best answer on a rung better than `below`; None when a source answered and
    none had one. Raises Unavailable when no source answered at all: «not found» then
    would be a guess, and it was taken for the truth — 399 of the owner's Yandex imports
    were left without lyrics by one evening of network trouble (2026-10-14..15). A
    source that cannot be asked (`NotApplicable`: no Yandex login) is not an answer."""
    _sm.set(sm)
    answered = False
    best: Found | None = None
    for src, fetch, top in chain:
        if top >= min(below, best.tier if best else below):
            continue  # this source cannot beat what is in hand
        try:
            got = await guard(sm, src, lambda fetch=fetch: fetch(q))  # type: ignore[misc]
        except NotApplicable:
            continue
        except (Unavailable, httpx.HTTPError, ValueError, OSError):
            continue  # an open breaker, a network error, a bad body: the next source
        except Exception as e:  # the Yandex client's own errors
            if type(e).__module__.startswith("yandex_music"):
                continue
            raise
        answered = True
        if got and (c := clean(got)) and c.tier < min(below, best.tier if best else below):
            best = c
    if best is None and not answered and below > WORST:
        raise Unavailable("lyrics: no source answered")
    return best

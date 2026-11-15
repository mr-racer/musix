"""Yandex Music as a lyrics source (spec `lyrics-sources-design` §6): synced LRC and plain
text without downloading the audio — but only with a login: the lyrics endpoint answers
`not-authenticated` to an anonymous client (checked 2026-11-15).

- The token: the asking account's own link first, then any other (the owner, 2026-11-15:
  one login improves the lyrics of the whole library). A token Yandex refuses the lyrics
  to is marked `lyrics_ok = false` and skipped from then on.
- The song: the imported file's own Yandex id, else a cached match, else a search checked
  by `matching.same_song`. The search's `lyrics_info` says whether `/lyrics` is worth a
  call at all. A miss is cached for `RECHECK` (a network failure never is).
- No usable token: `NotApplicable` — the chain moves on without counting a failure."""

from __future__ import annotations

import asyncio
import datetime as dt
import uuid
from dataclasses import dataclass
from typing import Any

import sqlalchemy as sa
import structlog
from sqlalchemy.dialects.postgresql import insert as pg_insert
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from musix.contexts.imports.models import yandex_links
from musix.contexts.intel.matching import same_song
from musix.contexts.library.models import yandex_matches
from musix.infra.ratelimit import NotApplicable

log = structlog.get_logger()
SM = async_sessionmaker[AsyncSession]
TIMEOUT = (10, 30)  # the import's: the host's tunnel stalls for a moment under load
RECHECK = dt.timedelta(days=30)
_clients: dict[str, Any] = {}


@dataclass(frozen=True)
class Lyrics:
    text: str | None
    lrc: str | None


@dataclass(frozen=True)
class Match:
    track_id: str | None
    has_sync: bool
    has_text: bool


def _fernet() -> Any:
    from musix.infra.secrets import fernet_only
    from musix.workers.context import settings

    return fernet_only(settings().secrets_dir)


async def tokens(sm: SM, prefer: uuid.UUID | None) -> list[tuple[uuid.UUID, str]]:
    """(account, token) to try, the asking account's first. Empty: nobody is logged in."""
    L = yandex_links.c
    async with sm() as s:
        rows = (
            await s.execute(
                sa.select(L.account_id, L.token_enc)
                .where(L.lyrics_ok.is_not(False))
                .order_by(
                    (L.account_id == prefer).desc() if prefer else sa.true(), L.linked_at.desc()
                )
            )
        ).all()
    if not rows:
        return []
    fernet = _fernet()
    if fernet is None:
        return []
    out = []
    for acct, enc in rows:
        try:
            out.append((acct, fernet.decrypt(enc.encode()).decode()))
        except Exception:  # a key rotated under an old link: that link is useless, not fatal
            log.warning("yandex_lyrics.bad_token", account=str(acct))
    return out


def _client(token: str | None) -> Any:
    from yandex_music import Client
    from yandex_music.utils.request import Request

    key = token or ""
    if key not in _clients:
        _clients[key] = Client(token, request=Request(timeout=TIMEOUT))
    return _clients[key]


def _info(t: Any) -> tuple[bool, bool]:
    li = getattr(t, "lyrics_info", None)
    return (
        bool(getattr(li, "has_available_sync_lyrics", False)),
        bool(getattr(li, "has_available_text_lyrics", False)),
    )


def _search(token: str, title: str, artist: str, duration_s: float | None) -> Match:
    from yandex_music.exceptions import UnauthorizedError

    try:
        res = _client(token).search(f"{artist} {title}", type_="track")
    except UnauthorizedError:  # search needs no login: an expired token must not stop it
        res = _client(None).search(f"{artist} {title}", type_="track")
    hits = (res.tracks.results if res and res.tracks else None) or []
    for t in hits[:5]:
        if same_song(
            title,
            artist,
            duration_s,
            t.title,
            [a.name for a in (t.artists or [])],
            (t.duration_ms or 0) / 1000 or None,
            getattr(t, "version", None),
        ):
            return Match(str(t.id), *_info(t))
    return Match(None, False, False)


def _by_id(token: str, track_id: str) -> Match:
    got = _client(token).tracks([track_id])
    if not got:
        return Match(None, False, False)
    return Match(track_id, *_info(got[0]))


async def resolve(
    sm: SM,
    token: str,
    mf_id: uuid.UUID | None,
    known_id: str | None,
    title: str,
    artist: str,
    duration_s: float | None,
) -> Match:
    """The file's Yandex song, from the cache when it is fresh."""
    Y = yandex_matches.c
    if mf_id is not None:
        async with sm() as s:
            row = (
                await s.execute(
                    sa.select(Y.yandex_track_id, Y.has_sync, Y.has_text, Y.checked_at).where(
                        Y.media_file_id == mf_id
                    )
                )
            ).first()
        if row is not None and (
            row.yandex_track_id is not None or row.checked_at > dt.datetime.now(dt.UTC) - RECHECK
        ):
            return Match(row.yandex_track_id, row.has_sync, row.has_text)
    if known_id:
        m = await asyncio.to_thread(_by_id, token, known_id)
    else:
        m = await asyncio.to_thread(_search, token, title, artist, duration_s)
    if mf_id is not None:
        values = {
            "media_file_id": mf_id,
            "yandex_track_id": m.track_id,
            "has_sync": m.has_sync,
            "has_text": m.has_text,
            "checked_at": sa.func.now(),
        }
        async with sm() as s:
            await s.execute(
                pg_insert(yandex_matches)
                .values(**values)
                .on_conflict_do_update(index_elements=["media_file_id"], set_=values)
            )
            await s.commit()
    return m


def _fetch(token: str, m: Match) -> Lyrics:
    """LRC for the timing, TEXT for the stanzas (Yandex's LRC has no blank lines)."""
    from yandex_music.exceptions import NotFoundError

    c = _client(token)
    out: dict[str, str | None] = {"LRC": None, "TEXT": None}
    for fmt, wanted in (("LRC", m.has_sync), ("TEXT", m.has_text)):
        if not wanted:
            continue
        try:
            tl = c.tracks_lyrics(m.track_id, fmt)
        except NotFoundError:
            continue
        out[fmt] = (tl.fetch_lyrics() or "").strip() or None if tl else None
    return Lyrics(out["TEXT"], out["LRC"])


def _refused(e: Exception) -> bool:
    msg = str(e).casefold()
    return "not-allowed" in msg or "forbidden" in msg or "403" in msg


async def lyrics(
    sm: SM,
    *,
    prefer: uuid.UUID | None,
    mf_id: uuid.UUID | None,
    known_id: str | None,
    title: str,
    artist: str,
    duration_s: float | None,
) -> Lyrics | None:
    """Yandex's lyrics of one song. None: Yandex has none (an answer). Raises
    NotApplicable when no login can ask, a network error when Yandex did not answer."""
    from yandex_music.exceptions import UnauthorizedError

    toks = await tokens(sm, prefer)
    if not toks:
        raise NotApplicable("yandex: nobody is logged in")
    m = await resolve(sm, toks[0][1], mf_id, known_id, title, artist, duration_s)
    if m.track_id is None or not (m.has_sync or m.has_text):
        return None
    for acct, token in toks:
        try:
            return await asyncio.to_thread(_fetch, token, m)
        except UnauthorizedError:
            continue  # an expired link: the import screen asks for it again
        except Exception as e:  # «not-allowed» comes as a plain request error
            if not _refused(e):
                raise
        log.warning("yandex_lyrics.refused", account=str(acct))
        async with sm() as s:
            await s.execute(
                sa.update(yandex_links)
                .where(yandex_links.c.account_id == acct)
                .values(lyrics_ok=False)
            )
            await s.commit()
    raise NotApplicable("yandex: no login may read lyrics")

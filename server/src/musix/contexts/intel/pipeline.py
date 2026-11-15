"""The ingest intelligence chain (spec §2), after `register`, keyed by content: every
step reads and writes `media_files` (one row per sha256), so a second account owning the
same file costs a payload update, not a second pass.

    intel:start ─┬─ indexed already → owners only
                 ├─ intel:lyrics (net) → intel:embed (ml: text + CLAP + axes + upsert)
                 └─ intel:envelope (media: ffmpeg → 4-band RMS at 10 Hz)
                 └─ intel:spectrum (media: ffmpeg → 16-band RMS at 10 Hz)
"""

from __future__ import annotations

import contextlib
import uuid
from dataclasses import dataclass
from typing import Any

import numpy as np
import sqlalchemy as sa
import structlog
from qdrant_client import AsyncQdrantClient, models
from qdrant_client.http.exceptions import UnexpectedResponse
from sqlalchemy.dialects.postgresql import insert as pg_insert
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from musix.contexts.intel import envelope, sonic
from musix.contexts.intel import lyrics as online
from musix.contexts.intel.text import text_for_embedding
from musix.contexts.library.models import (
    albums,
    artists,
    lyrics,
    media_files,
    track_artists,
    tracks,
)
from musix.contexts.library.sanitizer import SANITIZER_VERSION, sanitize_lrc, sanitize_lyrics
from musix.contexts.sound.rows import queue_row
from musix.errors import Unavailable
from musix.infra.changelog import notify, record_change
from musix.infra.ml_client import MlClient
from musix.infra.vectors import BM25, TRACKS, ensure

log = structlog.get_logger()
SM = async_sessionmaker[AsyncSession]
T, M = tracks.c, media_files.c
_prompt_cache: dict[str, np.ndarray] = {}


@dataclass(frozen=True)
class Meta:
    """The canonical (first registration's) metadata of one file."""

    path: str
    title: str
    artist: str  # the primary artist, for lyrics lookups
    artist_display: str
    album: str | None
    album_id: uuid.UUID | None
    genre: str | None
    year: int | None
    duration_ms: int | None
    artist_ids: list[str]
    lyrics: str | None
    lyrics_tier: int | None = None


async def owners(s: AsyncSession, mf_id: uuid.UUID) -> list[str]:
    rows: Any = await s.scalars(
        sa.select(T.account_id).where(T.media_file_id == mf_id, T.deleted_at.is_(None)).distinct()
    )
    return sorted(str(a) for a in rows)


async def meta(s: AsyncSession, mf_id: uuid.UUID) -> Meta | None:
    first = (
        await s.execute(
            sa.select(
                T.id,
                T.title,
                T.title_display,
                T.artist_display,
                T.album_id,
                T.genre,
                T.year,
                T.duration_ms,
                M.path,
                albums.c.title.label("album"),
                lyrics.c.text,
                lyrics.c.tier,
            )
            .join(media_files, M.id == T.media_file_id)
            .outerjoin(albums, albums.c.id == T.album_id)
            .outerjoin(lyrics, lyrics.c.media_file_id == M.id)
            .where(T.media_file_id == mf_id)
            .order_by(T.added_at)
            .limit(1)
        )
    ).first()
    if first is None:
        return None
    arts = (
        await s.execute(
            sa.select(artists.c.id, artists.c.name)
            .join(track_artists, track_artists.c.artist_id == artists.c.id)
            .where(track_artists.c.track_id == first.id)
            .order_by(
                track_artists.c.role != "main", track_artists.c.position
            )  # main first, then feat
        )
    ).all()
    return Meta(
        path=first.path,
        title=first.title_display or first.title,
        artist=arts[0].name if arts else first.artist_display,
        artist_display=first.artist_display,
        album=first.album,
        album_id=first.album_id,
        genre=first.genre,
        year=first.year,
        duration_ms=first.duration_ms,
        artist_ids=[str(a.id) for a in arts],
        lyrics=first.text,
        lyrics_tier=first.tier,
    )


async def set_owners(q: AsyncQdrantClient, mf_id: uuid.UUID, own: list[str]) -> None:
    """Library membership is a payload write, never a re-index (spec §3)."""
    await q.set_payload(TRACKS, payload={"owners": own}, points=[str(mf_id)], wait=True)


LYRICS_MISS = "lyrics"  # source_fetch_log: every source answered «no lyrics» for this file


async def _query(
    s: AsyncSession, mf_id: uuid.UUID, m: Meta, account_id: uuid.UUID | None
) -> online.Query:
    from musix.contexts.imports.models import yandex_imports

    ytid = await s.scalar(
        sa.select(yandex_imports.c.yandex_track_id)
        .where(yandex_imports.c.media_file_id == mf_id)
        .limit(1)
    )
    return online.Query(
        m.title,
        m.artist,
        m.album,
        (m.duration_ms or 0) / 1000 or None,
        media_file_id=mf_id,
        yandex_track_id=ytid,
        account_id=account_id,
    )


async def store(s: AsyncSession, mf_id: uuid.UUID, found: online.Found) -> bool:
    """Write an answer by the ladder: a better or equal rung replaces what is stored, a
    worse one never does — in SQL, so no race between two jobs can break the rule
    (spec lyrics-sources-design §5). → whether it was written."""
    values = {
        "text": found.text,
        "source": found.source,
        "synced_lrc": found.synced_lrc,
        "tier": found.tier,
        "verified": found.verified,
        "sanitizer_version": SANITIZER_VERSION,
        "sanitized_at": sa.func.now(),
    }
    ins = pg_insert(lyrics).values(media_file_id=mf_id, **values)
    res = await s.execute(
        ins.on_conflict_do_update(
            index_elements=["media_file_id"],
            set_=values,
            where=(lyrics.c.tier >= ins.excluded.tier)
            & (
                (lyrics.c.text != ins.excluded.text)
                | lyrics.c.synced_lrc.is_distinct_from(ins.excluded.synced_lrc)
                | (lyrics.c.tier != ins.excluded.tier)
            ),
        ).returning(lyrics.c.media_file_id)
    )
    return res.first() is not None


async def _lookup(
    sm: SM,
    mf_id: uuid.UUID,
    m: Meta,
    below: int = online.WORST + 1,
    account_id: uuid.UUID | None = None,
) -> bool:
    """The online chain for one file: stores what it finds, logs a real miss. → whether
    the stored lyrics changed. Raises Unavailable when no source answered (online.find)."""
    from musix.contexts.knowledge.models import source_fetch_log

    async with sm() as s:
        query = await _query(s, mf_id, m, account_id)
    found = await online.find(sm, query, below=below)
    written = False
    async with sm() as s:
        if found:
            written = await store(s, mf_id, found)
        elif below > online.WORST:
            row = {"source": LYRICS_MISS, "key": str(mf_id), "status": "miss"}
            await s.execute(
                pg_insert(source_fetch_log)
                .values(**row)
                .on_conflict_do_update(
                    index_elements=["source", "key"], set_={"fetched_at": sa.func.now()}
                )
            )
        await s.commit()
    return written


async def lyrics_step(sm: SM, mf_id: uuid.UUID) -> bool:
    """The lyrics before the embedding. → True when no source answered: the song goes on
    to be ready without them, and `late_lyrics_step` asks again later."""
    async with sm() as s:
        m = await meta(s, mf_id)
    if m is None:
        return False
    late = False
    if not m.lyrics:
        try:
            await _lookup(sm, mf_id, m)
        except Unavailable:
            late = True
    elif (m.lyrics_tier or online.WORST) > 1:  # the tag's text: a better rung may exist
        with contextlib.suppress(Unavailable):  # it has lyrics; the upgrade pass asks again
            await _lookup(sm, mf_id, m, below=m.lyrics_tier or online.WORST)
    async with sm() as s:
        await s.execute(
            sa.update(media_files)
            .where(M.id == mf_id, M.intel_state == "pending")
            .values(intel_state="lyrics")
        )
        await s.commit()
    return late


async def late_lyrics_step(sm: SM, q: AsyncQdrantClient, mf_id: uuid.UUID) -> bool:
    """Lyrics the sources could not give at ingest (Unavailable again = retry later). When
    they come, the lyrics part of the search vectors is rebuilt (BM25 here, the dense one
    by `text_step`), and the file's tracks are marked changed so players fetch them.
    → whether lyrics came (the caller then queues the dense vector)."""
    async with sm() as s:
        m = await meta(s, mf_id)
        own = await owners(s, mf_id)
    if m is None or m.lyrics or not own:
        return False
    if not await _lookup(sm, mf_id, m):
        return False
    await refresh_text_vectors(sm, q, mf_id)
    return True


async def refresh_text_vectors(sm: SM, q: AsyncQdrantClient, mf_id: uuid.UUID) -> None:
    """The lyrics changed: BM25 rebuilt here (the dense vector is `text_step`'s, queued by
    the caller), and the file's tracks marked changed so players fetch them."""
    async with sm() as s:
        m = await meta(s, mf_id)
    assert m is not None
    text = text_for_embedding(m.title, m.artist_display, m.album, m.genre, m.lyrics)
    try:
        await q.update_vectors(
            TRACKS,
            [
                models.PointVectors(
                    id=str(mf_id), vector={"bm25": models.Document(text=text, model=BM25)}
                )
            ],
            wait=True,
        )
    except UnexpectedResponse as e:  # not embedded yet: `embed_step` reads the lyrics itself
        if e.status_code != 404:
            raise
    async with sm() as s:
        for acct, tid in await s.execute(
            sa.select(T.account_id, T.id).where(T.media_file_id == mf_id, T.deleted_at.is_(None))
        ):
            await record_change(s, acct, "track", tid)
        await s.commit()


async def upgrade_step(
    sm: SM, q: AsyncQdrantClient, mf_id: uuid.UUID, account_id: uuid.UUID | None = None
) -> bool:
    """One file of the lyrics upgrade pass (spec lyrics-sources-design §9): what is stored
    is cleaned again by the current rules, then the sources better than its rung are
    asked. → whether the lyrics changed (the caller then queues the dense vector)."""
    async with sm() as s:
        m = await meta(s, mf_id)
        row = (
            await s.execute(
                sa.select(lyrics.c.text, lyrics.c.synced_lrc, lyrics.c.tier).where(
                    lyrics.c.media_file_id == mf_id
                )
            )
        ).first()
    if m is None:
        return False
    changed = False
    below = online.WORST + 1
    if row is not None:
        text, lrc = sanitize_lyrics(row.text), sanitize_lrc(row.synced_lrc)
        async with sm() as s:
            if not text:  # nothing sung was left: the chain starts from the top
                await s.execute(sa.delete(lyrics).where(lyrics.c.media_file_id == mf_id))
                changed = True
            else:
                changed = (text, lrc) != (row.text, row.synced_lrc)
                await s.execute(
                    sa.update(lyrics)
                    .where(lyrics.c.media_file_id == mf_id)
                    .values(
                        text=text,
                        synced_lrc=lrc,
                        sanitizer_version=SANITIZER_VERSION,
                        sanitized_at=sa.func.now(),
                    )
                )
                below = row.tier
            await s.commit()
    if below > 1:
        try:
            await _lookup(sm, mf_id, m, below=below, account_id=account_id)
        except Unavailable:
            if not changed:
                raise  # no lyrics and no source answered: ask again later
        async with sm() as s:  # a better rung with the same words re-embeds nothing
            now = await s.scalar(sa.select(lyrics.c.text).where(lyrics.c.media_file_id == mf_id))
        changed = now != (row.text if row is not None else None)
    if changed:
        await refresh_text_vectors(sm, q, mf_id)
    return changed


async def _prompts(ml: MlClient, key: str, texts: tuple[str, ...]) -> np.ndarray:
    if key not in _prompt_cache:
        _prompt_cache[key] = await ml.clap_text(list(texts), priority="bulk")
    return _prompt_cache[key]


async def embed_step(sm: SM, ml: MlClient, q: AsyncQdrantClient, mf_id: uuid.UUID) -> None:
    """CLAP (CPU) + BM25: everything a song needs to be ready, with the GPU host off.
    The dense lyrics vector is `text_step`'s, added later (the owner's rule, 2026-10-10:
    uploads made while the GPU `ml` was off never got indexed at all)."""
    async with sm() as s:
        m = await meta(s, mf_id)
        own = await owners(s, mf_id)
    if m is None:
        return
    text = text_for_embedding(m.title, m.artist_display, m.album, m.genre, m.lyrics)
    audio = await ml.clap_audio(m.path, priority="bulk")
    vectors: dict[str, Any] = {"bm25": models.Document(text=text, model=BM25)}
    axes: dict[str, float] = {}
    tags: list[dict[str, Any]] = []
    if audio is not None:
        mean, chunks = audio
        vectors["clap"], vectors["clap_chunks"] = mean.tolist(), chunks.tolist()
        axes = sonic.axes(mean, await _prompts(ml, "axes", tuple(sonic.AXIS_PROMPTS.values())))
        tags = sonic.tags(mean, await _prompts(ml, "tags", sonic.TAG_VOCAB))
    payload = {
        "owners": own,
        "artist_ids": m.artist_ids,
        "album_id": str(m.album_id) if m.album_id else None,
        "genre": m.genre,
        "year": m.year,
        "duration_ms": m.duration_ms,
        **axes,
    }
    await ensure(q)
    await q.upsert(
        TRACKS, [models.PointStruct(id=str(mf_id), vector=vectors, payload=payload)], wait=True
    )
    async with sm() as s:
        await s.execute(
            sa.update(media_files)
            .where(M.id == mf_id)
            .values(
                axes=axes or None, sonic_tags=tags or None, intel_state="indexed", intel_error=None
            )
        )
        await queue_row(s, mf_id, m.duration_ms)  # the sound analysis; it never gates ready
        await _progress(s, own)
        await s.commit()


async def text_step(sm: SM, ml: MlClient, q: AsyncQdrantClient, mf_id: uuid.UUID) -> None:
    """The dense lyrics vector on the GPU host, onto the point `embed_step` wrote. Until
    it lands, lyrics search finds the song through BM25 alone."""
    async with sm() as s:
        m = await meta(s, mf_id)
    if m is None:
        return
    text = text_for_embedding(m.title, m.artist_display, m.album, m.genre, m.lyrics)
    dense = (await ml.embed_text([text], is_query=False, priority="bulk"))[0]
    try:
        await q.update_vectors(
            TRACKS, [models.PointVectors(id=str(mf_id), vector={"text": dense.tolist()})], wait=True
        )
    except UnexpectedResponse as e:  # the point is gone (file deleted meanwhile)
        if e.status_code != 404:
            raise


async def _progress(s: AsyncSession, own: list[str]) -> None:
    """One "indexing n / N" stream per account (spec §2), every 25 files and at the end."""
    for acct in own:
        done, total = (
            await s.execute(
                sa.select(sa.func.count().filter(M.intel_state == "indexed"), sa.func.count())
                .select_from(tracks.join(media_files, M.id == T.media_file_id))
                .where(T.account_id == uuid.UUID(acct), T.deleted_at.is_(None))
            )
        ).one()
        if done == total or done % 25 == 0:
            await notify(
                s,
                uuid.UUID(acct),
                "job",
                job="index",
                done=done,
                total=total,
                **({"state": "done"} if done == total else {}),
            )


async def envelope_step(sm: SM, mf_id: uuid.UUID) -> None:
    async with sm() as s:
        path = await s.scalar(sa.select(M.path).where(M.id == mf_id, M.envelope.is_(None)))
    if path is None:
        return
    env = envelope.compute(await envelope.decode(path))
    async with sm() as s:
        await s.execute(
            sa.update(media_files).where(M.id == mf_id).values(envelope=envelope.pack(env))
        )
        await s.commit()


# no spectrum, or one of the first format (10 frames a second, no magic): to be computed
SPECTRUM_STALE = sa.or_(
    M.spectrum.is_(None), sa.func.substring(M.spectrum, 1, 4) != envelope.SPEC_MAGIC
)


async def spectrum_step(sm: SM, mf_id: uuid.UUID) -> None:
    async with sm() as s:
        path = await s.scalar(sa.select(M.path).where(M.id == mf_id, SPECTRUM_STALE))
    if path is None:
        return
    spec = envelope.spectrum(await envelope.decode(path, sr=envelope.SPEC_SR))
    async with sm() as s:
        await s.execute(
            sa.update(media_files)
            .where(M.id == mf_id)
            .values(spectrum=envelope.pack_spectrum(spec))
        )
        await s.commit()


async def fail(sm: SM, mf_id: uuid.UUID, error: str) -> None:
    async with sm() as s:
        await s.execute(
            sa.update(media_files)
            .where(M.id == mf_id)
            .values(intel_state="failed", intel_error=error[:500])
        )
        await s.commit()

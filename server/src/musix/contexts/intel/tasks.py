"""Worker tasks of the intel chain. Queues: `net` (outbound sources), `ml` (CLAP on its CPU
host: its executor serialises anyway, so a small concurrency), `gpu` (the optional GPU
host's dense vectors), `media` (ffmpeg)."""

from __future__ import annotations

import contextlib
import uuid
from typing import Any

import procrastinate
import sqlalchemy as sa
from procrastinate.exceptions import AlreadyEnqueued
from qdrant_client.http.exceptions import UnexpectedResponse

from musix.contexts.intel import pipeline
from musix.contexts.library.models import media_files
from musix.errors import Unavailable
from musix.workers.context import ml, qdrant, sessionmaker

# only a busy or unreachable dependency is retried (10 s + 2^n); a broken file fails once
RETRY = procrastinate.RetryStrategy(
    max_attempts=6, wait=10, exponential_wait=2, retry_exceptions={Unavailable}
)
# the GPU host is optional (the owner turns it off): its jobs wait for it, every 10 min, forever
GPU_RETRY = procrastinate.RetryStrategy(wait=600, retry_exceptions={Unavailable})
# lyrics no source could give at ingest: asked again over ~11 h (10 min, then 10 min more each
# time), so an evening of a choking network does not leave a song without them for good
LATE_RETRY = procrastinate.RetryStrategy(
    max_attempts=12, wait=600, linear_wait=600, retry_exceptions={Unavailable}
)


async def _defer(name: str, mf: str) -> None:
    from musix.workers.app import app

    await app.configure_task(name, queueing_lock=f"{name}:{mf}").defer_async(media_file_id=mf)


async def start(media_file_id: str) -> None:
    mf = uuid.UUID(media_file_id)
    async with sessionmaker()() as s:
        state = await s.scalar(sa.select(media_files.c.intel_state).where(media_files.c.id == mf))
        own = await pipeline.owners(s, mf)
    if state == "indexed":  # another account's file: membership only
        await pipeline.set_owners(await qdrant(), mf, own)
        return
    await _defer("intel:lyrics", media_file_id)
    await _defer("intel:envelope", media_file_id)
    await _defer("intel:spectrum", media_file_id)


async def lyrics(media_file_id: str) -> None:
    late = await pipeline.lyrics_step(sessionmaker(), uuid.UUID(media_file_id))
    await _defer("intel:embed", media_file_id)
    if late:
        await _later_lyrics(media_file_id, schedule_in={"minutes": 10})


async def _later_lyrics(mf: str, **kw: Any) -> None:
    from musix.workers.app import app

    task = app.configure_task(
        "intel:lyrics_late", queueing_lock=f"intel:lyrics_late:{mf}", priority=-10, **kw
    )
    with contextlib.suppress(AlreadyEnqueued):
        await task.defer_async(media_file_id=mf)


async def lyrics_late(media_file_id: str) -> None:
    if await pipeline.late_lyrics_step(sessionmaker(), await qdrant(), uuid.UUID(media_file_id)):
        with contextlib.suppress(AlreadyEnqueued):  # already waiting for the GPU: it reads them
            await _defer("intel:embed_text", media_file_id)


async def lyrics_backfill() -> int:
    """Lyrics for every indexed file that has none and was never a real miss (every source
    said «no lyrics»): the files whose lookups failed on the network before
    `intel:lyrics_late` existed. `procrastinate defer intel:lyrics_backfill {}`."""
    from musix.contexts.knowledge.models import source_fetch_log
    from musix.contexts.library.models import lyrics as lyrics_t
    from musix.contexts.library.models import tracks

    M = media_files.c
    q = sa.select(M.id).where(
        M.intel_state == "indexed",
        sa.exists().where(tracks.c.media_file_id == M.id, tracks.c.deleted_at.is_(None)),
        ~sa.exists().where(lyrics_t.c.media_file_id == M.id),
        ~sa.exists().where(
            source_fetch_log.c.source == pipeline.LYRICS_MISS,
            source_fetch_log.c.key == sa.cast(M.id, sa.Text),
        ),
    )
    async with sessionmaker()() as s:
        ids: list[uuid.UUID] = list(await s.scalars(q))
    for mf in ids:
        await _later_lyrics(str(mf))
    return len(ids)


async def lyrics_upgrade(account_id: str | None = None, limit: int | None = None) -> int:
    """The lyrics upgrade pass (spec lyrics-sources-design §9): every file of the account
    (or of the library) whose lyrics are missing, below the top rung or cleaned by older
    rules, one low-priority `intel:lyrics_upgrade_one` each. Queued after a Yandex login;
    by hand: `procrastinate defer intel:lyrics_upgrade '{"account_id": "…"}'`."""
    from musix.contexts.library.models import lyrics as lyrics_t
    from musix.contexts.library.models import tracks
    from musix.contexts.library.sanitizer import SANITIZER_VERSION

    M, L = media_files.c, lyrics_t.c
    owned = sa.exists().where(
        tracks.c.media_file_id == M.id,
        tracks.c.deleted_at.is_(None),
        *([tracks.c.account_id == uuid.UUID(account_id)] if account_id else []),
    )
    q = (
        sa.select(M.id)
        .outerjoin(lyrics_t, L.media_file_id == M.id)
        .where(
            M.intel_state == "indexed",
            owned,
            sa.or_(L.media_file_id.is_(None), L.tier > 1, L.sanitizer_version < SANITIZER_VERSION),
        )
        .order_by(sa.func.coalesce(L.tier, 99).desc(), M.id)  # no lyrics first, then the worst
        .limit(limit)
    )
    async with sessionmaker()() as s:
        ids: list[uuid.UUID] = list(await s.scalars(q))
    from musix.workers.app import app

    for mf in ids:
        task = app.configure_task(
            "intel:lyrics_upgrade_one",
            queueing_lock=f"intel:lyrics_upgrade_one:{mf}",
            priority=-20,
        )
        with contextlib.suppress(AlreadyEnqueued):
            await task.defer_async(media_file_id=str(mf), account_id=account_id)
    return len(ids)


async def lyrics_upgrade_one(media_file_id: str, account_id: str | None = None) -> None:
    acct = uuid.UUID(account_id) if account_id else None
    if await pipeline.upgrade_step(sessionmaker(), await qdrant(), uuid.UUID(media_file_id), acct):
        with contextlib.suppress(AlreadyEnqueued):  # the dense vector of the new text
            await _defer("intel:embed_text", media_file_id)


async def embed(media_file_id: str) -> None:
    mf = uuid.UUID(media_file_id)
    try:
        await pipeline.embed_step(sessionmaker(), ml(), await qdrant(), mf)
    except Unavailable:
        raise  # the model host is busy or down: the retry strategy waits it out
    except Exception as e:
        await pipeline.fail(sessionmaker(), mf, f"{type(e).__name__}: {e}")
        raise
    await _defer("intel:embed_text", media_file_id)
    await _defer(
        "knowledge:start", media_file_id
    )  # sonic tags exist now (the vibe line reads them)


async def embed_text(media_file_id: str) -> None:
    await pipeline.text_step(sessionmaker(), ml(), await qdrant(), uuid.UUID(media_file_id))


async def envelope(media_file_id: str) -> None:
    await pipeline.envelope_step(sessionmaker(), uuid.UUID(media_file_id))


async def spectrum(media_file_id: str) -> None:
    await pipeline.spectrum_step(sessionmaker(), uuid.UUID(media_file_id))


async def backfill(account_id: str | None = None) -> int:
    """Start the chain for every file not indexed yet (optionally one account's).
    `procrastinate defer intel:backfill '{"account_id": "…"}'`."""
    from musix.contexts.library.models import tracks

    q = sa.select(media_files.c.id).where(media_files.c.intel_state != "indexed")
    if account_id:
        own = sa.select(tracks.c.media_file_id).where(tracks.c.account_id == uuid.UUID(account_id))
        q = q.where(media_files.c.id.in_(own))
    async with sessionmaker()() as s:
        ids: list[uuid.UUID] = list(await s.scalars(q))
    for mf in ids:
        await _defer("intel:start", str(mf))
    return len(ids)


async def envelope_backfill() -> int:
    """Envelopes for files that have none (the migration copies v1's vectors, not its
    audio analysis): one low-priority job each, so live ingest always goes first."""
    from musix.workers.app import app

    q = sa.select(media_files.c.id).where(media_files.c.envelope.is_(None))
    async with sessionmaker()() as s:
        ids: list[uuid.UUID] = list(await s.scalars(q))
    for mf in ids:
        task = app.configure_task(
            "intel:envelope", queueing_lock=f"intel:envelope:{mf}", priority=-10
        )
        with contextlib.suppress(AlreadyEnqueued):  # a listener asked for it meanwhile
            await task.defer_async(media_file_id=str(mf))
    return len(ids)


async def spectrum_backfill() -> int:
    """Spectra for files that have none, or one of the first format: one low-priority job
    each, like the envelopes. `procrastinate defer intel:spectrum_backfill {}`."""
    from musix.workers.app import app

    q = sa.select(media_files.c.id).where(pipeline.SPECTRUM_STALE)
    async with sessionmaker()() as s:
        ids: list[uuid.UUID] = list(await s.scalars(q))
    for mf in ids:
        task = app.configure_task(
            "intel:spectrum", queueing_lock=f"intel:spectrum:{mf}", priority=-10
        )
        with contextlib.suppress(AlreadyEnqueued):  # a listener asked for it meanwhile
            await task.defer_async(media_file_id=str(mf))
    return len(ids)


async def reown(media_file_ids: list[str]) -> int:
    """Re-derive the vector `owners` of files whose tracks changed hands in bulk (an
    account delete): membership is a payload write, never a re-index."""
    q = await qdrant()
    for m in media_file_ids:
        mf = uuid.UUID(m)
        async with sessionmaker()() as s:
            own = await pipeline.owners(s, mf)
        try:
            await pipeline.set_owners(q, mf, own)
        except UnexpectedResponse as e:  # a file never embedded has no point to update
            if e.status_code != 404:
                raise
    return len(media_file_ids)


def register(app: procrastinate.App) -> None:
    app.task(name="intel:start", queue="default")(start)
    app.task(name="intel:reown", queue="default")(reown)
    app.task(name="intel:lyrics", queue="net", retry=RETRY)(lyrics)
    app.task(name="intel:lyrics_late", queue="net", retry=LATE_RETRY)(lyrics_late)
    app.task(name="intel:lyrics_backfill", queue="default")(lyrics_backfill)
    app.task(name="intel:lyrics_upgrade", queue="default")(lyrics_upgrade)
    app.task(name="intel:lyrics_upgrade_one", queue="net", retry=LATE_RETRY)(lyrics_upgrade_one)
    app.task(name="intel:embed", queue="ml", retry=RETRY)(embed)
    app.task(name="intel:embed_text", queue="gpu", retry=GPU_RETRY)(embed_text)
    app.task(name="intel:envelope", queue="media", retry=2)(envelope)
    app.task(name="intel:backfill", queue="default")(backfill)
    app.task(name="intel:envelope_backfill", queue="default")(envelope_backfill)
    app.task(name="intel:spectrum", queue="media", retry=2)(spectrum)
    app.task(name="intel:spectrum_backfill", queue="default")(spectrum_backfill)

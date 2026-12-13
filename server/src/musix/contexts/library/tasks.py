"""Worker tasks of the library context — thin wrappers over `ingest` (queue `ingest`).

Plain functions, registered per App by `register`: a Blueprint binds its tasks to the
first App it is added to, and the API and the worker (and tests) each build their own."""

from __future__ import annotations

import uuid
from collections.abc import Awaitable, Callable
from pathlib import Path
from typing import Any

import procrastinate

from musix.contexts.library import demo as demo_catalog
from musix.contexts.library import ingest
from musix.contexts.media.tasks import enqueue as media
from musix.workers.context import qdrant, sessionmaker, settings


async def scan_folder(
    account_id: str, root: str, job_id: str | None = None, watcher: str | None = None
) -> dict[str, int]:
    return await ingest.scan_folder(
        sessionmaker(),
        uuid.UUID(account_id),
        Path(root),
        on_registered=media,
        job_id=uuid.UUID(job_id) if job_id else None,
        watcher=uuid.UUID(watcher) if watcher else None,
    )


async def ingest_file(account_id: str, path: str, storage: str = "reference") -> str | None:
    t = await ingest.ingest_file(
        sessionmaker(), uuid.UUID(account_id), Path(path), storage, on_registered=media
    )
    return str(t) if t else None


async def register_existing(
    account_id: str, media_file_id: str, upload_id: str | None = None
) -> str | None:
    """A second account adds content the server already has: tags are re-read from the
    stored file, nothing is re-encoded. The upload row (if the client made one) learns
    the track, so the library's inbox can follow it."""
    import sqlalchemy as sa

    from musix.contexts.library.models import media_files, uploads

    sm = sessionmaker()
    async with sm() as s:
        path = await s.scalar(
            sa.select(media_files.c.path).where(media_files.c.id == uuid.UUID(media_file_id))
        )
    t = await ingest.ingest_file(sm, uuid.UUID(account_id), Path(str(path)), on_registered=media)
    if upload_id:
        async with sm() as s:
            await s.execute(
                sa.update(uploads)
                .where(uploads.c.id == uuid.UUID(upload_id))
                .values(state="done" if t else "failed", track_id=t, updated_at=sa.func.now())
            )
            await s.commit()
    return str(t) if t else None


async def finalize_upload(upload_id: str) -> str | None:
    t = await ingest.finalize_upload(
        sessionmaker(), settings().managed_audio_dir, uuid.UUID(upload_id), on_registered=media
    )
    return str(t) if t else None


async def sync_demo_owners(account_id: str) -> int:
    return await demo_catalog.sync_demo_owners_qdrant(
        sessionmaker(), await qdrant(), uuid.UUID(account_id)
    )


TASKS: dict[str, Callable[..., Awaitable[Any]]] = {
    "scan_folder": scan_folder,
    "ingest_file": ingest_file,
    "register_existing": register_existing,
    "finalize_upload": finalize_upload,
}


def register(app: procrastinate.App) -> None:
    for name, fn in TASKS.items():
        app.task(name=f"library:{name}", queue="ingest")(fn)
    app.task(name="library:sync_demo_owners", queue="default")(sync_demo_owners)

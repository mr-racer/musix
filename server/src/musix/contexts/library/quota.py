"""Per-account track quota and storage free-space guards.

Demo/shared reference tracks (`media_files.storage == "reference"`) are excluded from the
per-user limit: only tracks pointing to `managed` storage plus in-flight uploads count.
Owner and admin accounts are exempt.
"""

from __future__ import annotations

import shutil
import uuid
from dataclasses import dataclass
from pathlib import Path

import sqlalchemy as sa
from sqlalchemy.ext.asyncio import AsyncSession

from musix.contexts.identity.models import accounts
from musix.contexts.library.demo import DEMO_ACCOUNT_EMAIL
from musix.contexts.library.models import media_files, tracks, uploads

EXEMPT_ROLES = frozenset({"owner", "admin"})
ACTIVE_UPLOAD_STATES = ("receiving", "verifying")


@dataclass(frozen=True)
class QuotaStatus:
    used: int
    limit: int
    remaining: int | None
    exempt: bool


async def check_quota(s: AsyncSession, account_id: uuid.UUID, max_tracks: int) -> QuotaStatus:
    role = await s.scalar(sa.select(accounts.c.role).where(accounts.c.id == account_id))
    dt = tracks.alias("dt")
    da = accounts.alias("da")
    in_demo = sa.exists().where(
        dt.c.account_id == da.c.id,
        da.c.email == DEMO_ACCOUNT_EMAIL,
        dt.c.media_file_id == tracks.c.media_file_id,
        dt.c.deleted_at.is_(None),
    )
    used_tracks = int(
        await s.scalar(
            sa.select(sa.func.count())
            .select_from(tracks.join(media_files, media_files.c.id == tracks.c.media_file_id))
            .where(
                tracks.c.account_id == account_id,
                tracks.c.deleted_at.is_(None),
                media_files.c.storage == "managed",
                ~in_demo,
            )
        )
        or 0
    )
    active_uploads = int(
        await s.scalar(
            sa.select(sa.func.count())
            .select_from(uploads)
            .where(
                uploads.c.account_id == account_id,
                uploads.c.state.in_(ACTIVE_UPLOAD_STATES),
            )
        )
        or 0
    )
    used = used_tracks + active_uploads
    exempt = (role in EXEMPT_ROLES) or (max_tracks <= 0)
    remaining = None if exempt else max(0, max_tracks - used)
    return QuotaStatus(used=used, limit=max_tracks, remaining=remaining, exempt=exempt)


def check_free_space(path: Path, min_free_gb: int) -> tuple[bool, int]:
    """Return `(enough_space, free_bytes)` for the filesystem holding `path` (or its nearest
    existing ancestor)."""
    probe = path
    while not probe.exists() and probe.parent != probe:
        probe = probe.parent
    free = shutil.disk_usage(probe).free
    if min_free_gb <= 0:
        return True, free
    return free >= min_free_gb * 1024**3, free

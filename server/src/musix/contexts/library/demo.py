"""Zero-byte shared demo catalog (Variant B: owner catalog minus Yandex-linked tracks).

Clones rows in `tracks` and `track_artists` for the template account into a listener's
account without copying audio files, emits sync change_log rows, and refreshes Qdrant
payload `owners` in batches.
"""

from __future__ import annotations

import uuid
from collections import defaultdict
from typing import Any

import sqlalchemy as sa
from sqlalchemy.dialects.postgresql import insert as pg_insert
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from musix.contexts.identity.models import account_settings, accounts
from musix.contexts.imports.models import yandex_imports
from musix.contexts.library.models import albums, track_artists, tracks, uploads
from musix.errors import NotFound
from musix.infra.changelog import notify
from musix.infra.tables import change_log

DEMO_ACCOUNT_EMAIL = "demo-catalog@musix.internal"
DISABLED_PASSWORD_HASH = "!disabled-template"  # noqa: S105

_TRACK_COLS = [
    "account_id",
    "media_file_id",
    "song_id",
    "album_id",
    "title",
    "title_display",
    "artist_display",
    "disc_no",
    "track_no",
    "year",
    "genre",
    "duration_ms",
    "cover_image_id",
    "primary_artist_id",
]


async def demo_account_id(s: AsyncSession) -> uuid.UUID | None:
    aid = await s.scalar(sa.select(accounts.c.id).where(accounts.c.email == DEMO_ACCOUNT_EMAIL))
    return uuid.UUID(str(aid)) if aid else None


async def _is_demo_enabled(s: AsyncSession, account_id: uuid.UUID) -> bool:
    val = await s.scalar(
        sa.select(account_settings.c.value).where(account_settings.c.account_id == account_id)
    )
    return isinstance(val, dict) and bool(val.get("demoCatalogEnabled"))


async def _set_demo_enabled(s: AsyncSession, account_id: uuid.UUID, enabled: bool) -> None:
    existing = await s.scalar(
        sa.select(account_settings.c.value).where(account_settings.c.account_id == account_id)
    )
    nxt = dict(existing) if isinstance(existing, dict) else {}
    nxt["demoCatalogEnabled"] = enabled
    await s.execute(
        pg_insert(account_settings)
        .values(account_id=account_id, value=nxt)
        .on_conflict_do_update(
            index_elements=["account_id"],
            set_={"value": nxt, "updated_at": sa.func.now()},
        )
    )


def _removable_demo_filter(account_id: uuid.UUID, demo_id: uuid.UUID) -> sa.ColumnElement[bool]:
    """Predicate matching cloned demo tracks for `account_id`, excluding anything
    uploaded manually or imported/matched via Yandex."""
    dt_t = tracks.alias("dt_ref")
    ym = yandex_imports.c
    up = uploads.c
    return sa.and_(
        tracks.c.account_id == account_id,
        tracks.c.deleted_at.is_(None),
        sa.exists().where(
            dt_t.c.account_id == demo_id,
            dt_t.c.media_file_id == tracks.c.media_file_id,
            dt_t.c.deleted_at.is_(None),
        ),
        ~sa.exists().where(
            ym.account_id == account_id,
            ym.media_file_id == tracks.c.media_file_id,
            ym.status.in_(("downloaded", "matched")),
        ),
        ~sa.exists().where(
            up.account_id == account_id,
            up.track_id == tracks.c.id,
        ),
    )


async def account_demo_track_count(s: AsyncSession, account_id: uuid.UUID) -> int:
    """Count live demo tracks active on `account_id` if demo mode was opted into."""
    if not await _is_demo_enabled(s, account_id):
        return 0
    demo_id = await demo_account_id(s)
    if demo_id is None or account_id == demo_id:
        return 0
    return int(
        await s.scalar(
            sa.select(sa.func.count())
            .select_from(tracks)
            .where(_removable_demo_filter(account_id, demo_id))
        )
        or 0
    )


async def demo_track_count(s: AsyncSession) -> int:
    aid = await demo_account_id(s)
    if aid is None:
        return 0
    return int(
        await s.scalar(
            sa.select(sa.func.count())
            .select_from(tracks)
            .where(tracks.c.account_id == aid, tracks.c.deleted_at.is_(None))
        )
        or 0
    )


async def seed_template_from_account(s: AsyncSession, source_email: str = "vanya@sus.com") -> int:
    """Create/top up `demo-catalog@musix.internal` with Variant B (live tracks of
    `source_email` excluding any media_file downloaded or matched via Yandex)."""
    src_id = await s.scalar(sa.select(accounts.c.id).where(accounts.c.email == source_email))
    if src_id is None:
        raise NotFound(f"source account {source_email} not found")

    demo_id = await demo_account_id(s)
    if demo_id is None:
        demo_id = uuid.UUID(
            str(
                await s.scalar(
                    sa.insert(accounts)
                    .values(
                        email=DEMO_ACCOUNT_EMAIL,
                        password_hash=DISABLED_PASSWORD_HASH,
                        role="member",
                    )
                    .returning(accounts.c.id)
                )
            )
        )
        await s.execute(
            pg_insert(account_settings)
            .values(account_id=demo_id, value={})
            .on_conflict_do_nothing(index_elements=["account_id"])
        )

    ym = yandex_imports.c
    src_tracks = (
        sa.select(
            sa.literal(demo_id),
            tracks.c.media_file_id,
            tracks.c.song_id,
            tracks.c.album_id,
            tracks.c.title,
            tracks.c.title_display,
            tracks.c.artist_display,
            tracks.c.disc_no,
            tracks.c.track_no,
            tracks.c.year,
            tracks.c.genre,
            tracks.c.duration_ms,
            tracks.c.cover_image_id,
            tracks.c.primary_artist_id,
        )
        .select_from(tracks)
        .where(
            tracks.c.account_id == src_id,
            tracks.c.deleted_at.is_(None),
            ~sa.exists().where(
                ym.account_id == tracks.c.account_id,
                ym.media_file_id == tracks.c.media_file_id,
                ym.status.in_(("downloaded", "matched")),
            ),
        )
    )
    await s.execute(
        pg_insert(tracks)
        .from_select(_TRACK_COLS, src_tracks)
        .on_conflict_do_nothing(index_elements=["account_id", "media_file_id"])
    )

    # Mirror track_artists from source tracks onto template tracks
    t_src = tracks.alias("t_src")
    t_dst = tracks.alias("t_dst")
    ta_rows = (
        sa.select(
            t_dst.c.id,
            track_artists.c.artist_id,
            track_artists.c.role,
            track_artists.c.position,
        )
        .select_from(
            t_dst.join(
                t_src,
                sa.and_(
                    t_src.c.account_id == src_id,
                    t_src.c.media_file_id == t_dst.c.media_file_id,
                    t_src.c.deleted_at.is_(None),
                ),
            ).join(track_artists, track_artists.c.track_id == t_src.c.id)
        )
        .where(t_dst.c.account_id == demo_id, t_dst.c.deleted_at.is_(None))
    )
    await s.execute(
        pg_insert(track_artists)
        .from_select(["track_id", "artist_id", "role", "position"], ta_rows)
        .on_conflict_do_nothing(index_elements=["track_id", "artist_id", "role"])
    )
    count = await demo_track_count(s)
    await s.commit()
    return count


async def clone_demo_to_account(s: AsyncSession, account_id: uuid.UUID) -> tuple[int, int]:
    """Copy demo catalog rows into `account_id` and record change_log entries."""
    demo_id = await demo_account_id(s)
    if demo_id is None:
        raise NotFound("demo catalog is not configured")

    src = tracks.alias("src")
    sel = (
        sa.select(
            sa.literal(account_id),
            src.c.media_file_id,
            src.c.song_id,
            src.c.album_id,
            src.c.title,
            src.c.title_display,
            src.c.artist_display,
            src.c.disc_no,
            src.c.track_no,
            src.c.year,
            src.c.genre,
            src.c.duration_ms,
            src.c.cover_image_id,
            src.c.primary_artist_id,
        )
        .select_from(src)
        .where(src.c.account_id == demo_id, src.c.deleted_at.is_(None))
    )
    inserted_ids = list(
        await s.scalars(
            pg_insert(tracks)
            .from_select(_TRACK_COLS, sel)
            .on_conflict_do_nothing(index_elements=["account_id", "media_file_id"])
            .returning(tracks.c.id)
        )
    )

    added = len(inserted_ids)
    if added > 0:
        t_src = tracks.alias("t_src")
        t_dst = tracks.alias("t_dst")
        ta_sel = (
            sa.select(
                t_dst.c.id,
                track_artists.c.artist_id,
                track_artists.c.role,
                track_artists.c.position,
            )
            .select_from(
                t_dst.join(
                    t_src,
                    sa.and_(
                        t_src.c.account_id == demo_id,
                        t_src.c.media_file_id == t_dst.c.media_file_id,
                        t_src.c.deleted_at.is_(None),
                    ),
                ).join(track_artists, track_artists.c.track_id == t_src.c.id)
            )
            .where(t_dst.c.account_id == account_id, t_dst.c.id.in_(inserted_ids))
        )
        await s.execute(
            pg_insert(track_artists)
            .from_select(["track_id", "artist_id", "role", "position"], ta_sel)
            .on_conflict_do_nothing(index_elements=["track_id", "artist_id", "role"])
        )

        # Bulk-write change_log entries so delta or full sync picks up artists, albums, tracks.
        art_sel = (
            sa.select(
                sa.literal(account_id),
                sa.literal("artist"),
                sa.cast(track_artists.c.artist_id, sa.Text),
                sa.literal("upsert"),
            )
            .where(track_artists.c.track_id.in_(inserted_ids))
            .distinct()
        )
        await s.execute(
            sa.insert(change_log).from_select(["account_id", "entity", "entity_id", "op"], art_sel)
        )

        alb_art_sel = (
            sa.select(
                sa.literal(account_id),
                sa.literal("artist"),
                sa.cast(albums.c.album_artist_id, sa.Text),
                sa.literal("upsert"),
            )
            .select_from(tracks.join(albums, albums.c.id == tracks.c.album_id))
            .where(tracks.c.id.in_(inserted_ids), albums.c.album_artist_id.is_not(None))
            .distinct()
        )
        await s.execute(
            sa.insert(change_log).from_select(
                ["account_id", "entity", "entity_id", "op"], alb_art_sel
            )
        )

        alb_sel = (
            sa.select(
                sa.literal(account_id),
                sa.literal("album"),
                sa.cast(tracks.c.album_id, sa.Text),
                sa.literal("upsert"),
            )
            .where(tracks.c.id.in_(inserted_ids), tracks.c.album_id.is_not(None))
            .distinct()
        )
        await s.execute(
            sa.insert(change_log).from_select(["account_id", "entity", "entity_id", "op"], alb_sel)
        )

        trk_sel = sa.select(
            sa.literal(account_id),
            sa.literal("track"),
            sa.cast(tracks.c.id, sa.Text),
            sa.literal("upsert"),
        ).where(tracks.c.id.in_(inserted_ids))
        seqs = list(
            await s.scalars(
                sa.insert(change_log)
                .from_select(["account_id", "entity", "entity_id", "op"], trk_sel)
                .returning(change_log.c.seq)
            )
        )
        await notify(s, account_id, "sync", seq=max(seqs) if seqs else 0)

    await _set_demo_enabled(s, account_id, True)
    total = int(
        await s.scalar(
            sa.select(sa.func.count())
            .select_from(tracks)
            .where(tracks.c.account_id == account_id, tracks.c.deleted_at.is_(None))
        )
        or 0
    )
    return added, total


async def remove_demo_from_account(s: AsyncSession, account_id: uuid.UUID) -> tuple[int, int]:
    """Soft-delete cloned demo tracks for `account_id`, preserving own/Yandex tracks,
    and emit sync `delete` entries so Web/Android mirrors remove them immediately."""
    demo_id = await demo_account_id(s)
    removed = 0
    if demo_id is not None and account_id != demo_id and await _is_demo_enabled(s, account_id):
        rm_ids: list[uuid.UUID] = list(
            await s.scalars(
                sa.select(tracks.c.id).where(_removable_demo_filter(account_id, demo_id))
            )
        )
        if rm_ids:
            await s.execute(
                sa.update(tracks)
                .where(tracks.c.id.in_(rm_ids), tracks.c.account_id == account_id)
                .values(deleted_at=sa.func.now())
            )
            del_sel = sa.select(
                sa.literal(account_id),
                sa.literal("track"),
                sa.cast(tracks.c.id, sa.Text),
                sa.literal("delete"),
            ).where(tracks.c.id.in_(rm_ids))
            seqs = list(
                await s.scalars(
                    sa.insert(change_log)
                    .from_select(["account_id", "entity", "entity_id", "op"], del_sel)
                    .returning(change_log.c.seq)
                )
            )
            await notify(s, account_id, "sync", seq=max(seqs) if seqs else 0)
            removed = len(rm_ids)
        await _set_demo_enabled(s, account_id, False)

    total = int(
        await s.scalar(
            sa.select(sa.func.count())
            .select_from(tracks)
            .where(tracks.c.account_id == account_id, tracks.c.deleted_at.is_(None))
        )
        or 0
    )
    return removed, total


async def sync_demo_owners_qdrant(
    sm: async_sessionmaker[AsyncSession], q: Any, account_id: uuid.UUID
) -> int:
    """Refresh Qdrant `tracks.owners` payload in grouped batches for all demo tracks."""
    from musix.infra.vectors import TRACKS

    async with sm() as s:
        demo_id = await demo_account_id(s)
        if demo_id is None:
            return 0
        mfs = sa.select(tracks.c.media_file_id).where(
            tracks.c.account_id == demo_id, tracks.c.deleted_at.is_(None)
        )
        rows = (
            await s.execute(
                sa.select(tracks.c.media_file_id, tracks.c.account_id)
                .where(tracks.c.media_file_id.in_(mfs), tracks.c.deleted_at.is_(None))
                .distinct()
            )
        ).all()

    by_mf: dict[str, list[str]] = defaultdict(list)
    for r in rows:
        by_mf[str(r.media_file_id)].append(str(r.account_id))

    by_owners: dict[tuple[str, ...], list[str]] = defaultdict(list)
    for mf_id, own in by_mf.items():
        by_owners[tuple(sorted(own))].append(mf_id)

    updated = 0
    groups = list(by_owners.items())
    for g_idx, (own_tup, pt_ids) in enumerate(groups):
        own_list = list(own_tup)
        for start in range(0, len(pt_ids), 256):
            batch = pt_ids[start : start + 256]
            is_last = g_idx == len(groups) - 1 and start + 256 >= len(pt_ids)
            await q.set_payload(
                TRACKS,
                payload={"owners": own_list},
                points=batch,
                wait=is_last,
            )
            updated += len(batch)
    return updated

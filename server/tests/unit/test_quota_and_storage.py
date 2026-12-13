from __future__ import annotations

import uuid
from contextlib import asynccontextmanager
from pathlib import Path
from types import SimpleNamespace
from typing import Any

import pytest

from musix.contexts.imports import yandex
from musix.contexts.library import quota
from musix.contexts.library import schemas as lib_schemas
from musix.contexts.library import service as lib_service
from musix.errors import Forbidden, StorageFull
from musix.settings import Settings


def test_settings_managed_audio_dir_fallback_and_override() -> None:
    s1 = Settings(_env_file=None, media_dir="/mnt/data/musix-v2-media")  # type: ignore[call-arg]
    assert s1.managed_audio_dir == Path("/mnt/data/musix-v2-media")
    assert s1.max_tracks_per_account == 1000
    assert s1.min_free_gb == 30

    s2 = Settings(  # type: ignore[call-arg]
        _env_file=None,
        media_dir="/mnt/data/musix-v2-media",
        upload_dir="/srv/share/musix_data",
    )
    assert s2.managed_audio_dir == Path("/srv/share/musix_data")


def test_check_free_space_uses_existing_ancestor(tmp_path: Path) -> None:
    missing = tmp_path / "nested" / "musix_data"
    ok, free = quota.check_free_space(missing, min_free_gb=0)
    assert ok is True
    assert free > 0
    low_ok, _ = quota.check_free_space(missing, min_free_gb=10_000_000)
    assert low_ok is False


class _FakeQuotaSession:
    def __init__(self, role: str, managed_count: int, active_uploads: int) -> None:
        self._role = role
        self._managed_count = managed_count
        self._active_uploads = active_uploads

    async def scalar(self, stmt: Any) -> Any:
        sql = str(stmt)
        if "FROM accounts" in sql:
            return self._role
        if "FROM tracks" in sql:
            assert "storage = :storage_1" in sql
            return self._managed_count
        if "FROM uploads" in sql:
            return self._active_uploads
        return None


@pytest.mark.asyncio
async def test_check_quota_excludes_reference_and_exempts_owner() -> None:
    # Member with 998 managed tracks + 2 active uploads = 1000 (0 remaining)
    s_member = _FakeQuotaSession("member", managed_count=998, active_uploads=2)
    q = await quota.check_quota(s_member, uuid.uuid4(), max_tracks=1000)  # type: ignore[arg-type]
    assert q.used == 1000
    assert q.remaining == 0
    assert q.exempt is False

    # Owner with 6000 tracks is exempt
    s_owner = _FakeQuotaSession("owner", managed_count=6000, active_uploads=0)
    q_owner = await quota.check_quota(s_owner, uuid.uuid4(), max_tracks=1000)  # type: ignore[arg-type]
    assert q_owner.exempt is True
    assert q_owner.remaining is None


@pytest.mark.asyncio
async def test_start_upload_blocks_at_limit_and_low_space(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    class FakeSession:
        async def scalar(self, _stmt: Any) -> Any:
            return None  # unknown sha

        async def commit(self) -> None:
            pass

    body = lib_schemas.UploadIn(sha256="a" * 64, size=1024, filename="song.flac")

    async def limit_hit(_s: Any, _a: uuid.UUID, max_tracks: int) -> quota.QuotaStatus:
        return quota.QuotaStatus(used=1000, limit=max_tracks, remaining=0, exempt=False)

    monkeypatch.setattr(lib_service, "check_quota", limit_hit)
    fs: Any = FakeSession()
    with pytest.raises(Forbidden) as exc_info:
        await lib_service.start_upload(fs, uuid.uuid4(), body, upload_dir=tmp_path, max_tracks=1000)
    assert exc_info.value.extra["code"] == "track_limit_reached"
    assert exc_info.value.extra["limit"] == 1000

    async def has_room(_s: Any, _a: uuid.UUID, max_tracks: int) -> quota.QuotaStatus:
        return quota.QuotaStatus(used=10, limit=max_tracks, remaining=990, exempt=False)

    monkeypatch.setattr(lib_service, "check_quota", has_room)
    monkeypatch.setattr(lib_service, "check_free_space", lambda _p, _g: (False, 1234))
    with pytest.raises(StorageFull) as space_err:
        await lib_service.start_upload(fs, uuid.uuid4(), body, upload_dir=tmp_path, min_free_gb=30)
    assert space_err.value.extra["code"] == "storage_full"


@pytest.mark.asyncio
async def test_yandex_import_stops_gracefully_at_track_limit_and_uses_upload_dir(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    media_dir = tmp_path / "media"
    upload_dir = tmp_path / "share_musix"
    media_dir.mkdir()
    upload_dir.mkdir()

    # Fake yandex module inside musix.yandex
    import sys
    import types

    fake_tracks = [
        SimpleNamespace(id=f"yt{i}", title=f"Song {i}", artists=[SimpleNamespace(name="Artist")])
        for i in range(3)
    ]

    def fake_resolve(_client: Any, _src: Any) -> tuple[str, list[Any]]:
        return "Likes", fake_tracks

    def fake_download(t: Any, tmp: Path, **_kw: Any) -> dict[str, Any]:
        tmp.mkdir(parents=True, exist_ok=True)
        p = tmp / f"{t.id}.mp3"
        p.write_bytes(b"ID3-fake")
        return {"ok": True, "path": str(p)}

    monkeypatch.setitem(
        sys.modules,
        "musix.yandex.playlists",
        types.SimpleNamespace(resolve_source=fake_resolve),
    )
    monkeypatch.setitem(
        sys.modules,
        "musix.yandex.downloader",
        types.SimpleNamespace(download_track=fake_download),
    )

    class FakeSession:
        async def execute(self, _stmt: Any) -> Any:
            return SimpleNamespace(all=lambda: [], scalars=lambda: [])

        async def scalar(self, _stmt: Any) -> Any:
            return None

        async def commit(self) -> None:
            pass

    @asynccontextmanager
    async def fake_sm() -> Any:
        yield FakeSession()

    async def fake_client(_s: Any, _f: Any, _a: uuid.UUID) -> object:
        return object()

    async def fake_states(_s: Any, _a: uuid.UUID, ts: list[Any]) -> dict[str, dict[str, Any]]:
        return {str(t.id): {"state": "new", "track_id": None} for t in ts}

    stored_dirs: list[Path] = []

    async def fake_store(
        _sm: Any, target_dir: Path, _acc: uuid.UUID, _path: Path, _cb: Any = None
    ) -> tuple[uuid.UUID, uuid.UUID]:
        stored_dirs.append(target_dir)
        return uuid.uuid4(), uuid.uuid4()

    notified: list[dict[str, Any]] = []

    async def fake_notify(_s: Any, _a: uuid.UUID | None, kind: str, **fields: object) -> None:
        notified.append({"kind": kind, **fields})

    # Allow 1 track, then hit limit on track #2
    calls = 0

    async def fake_quota(_s: Any, _a: uuid.UUID, max_tracks: int) -> quota.QuotaStatus:
        nonlocal calls
        calls += 1
        rem = 1 if calls == 1 else 0
        return quota.QuotaStatus(
            used=max_tracks - rem, limit=max_tracks, remaining=rem, exempt=False
        )

    async def fake_place(*_a: Any, **_k: Any) -> tuple[uuid.UUID, int]:
        return uuid.uuid4(), 1

    monkeypatch.setattr(yandex, "_client", fake_client)
    monkeypatch.setattr(yandex, "_states", fake_states)
    monkeypatch.setattr(yandex, "store", fake_store)
    monkeypatch.setattr(yandex, "notify", fake_notify)
    monkeypatch.setattr(yandex, "_place", fake_place)
    monkeypatch.setattr(quota, "check_quota", fake_quota)
    monkeypatch.setattr(quota, "check_free_space", lambda _p, _g: (True, 100 * 1024**3))

    report = await yandex.run_import(
        fake_sm,  # type: ignore[arg-type]
        None,  # type: ignore[arg-type]
        media_dir,
        uuid.uuid4(),
        "yandex:test",
        ["likes"],
        upload_dir=upload_dir,
        max_tracks=1000,
        min_free_gb=30,
    )
    assert stored_dirs == [upload_dir]
    assert report["downloaded"] == 1
    assert report["limit_reached"] is True
    assert report["skipped_limit"] == 2
    assert report["stopped"] == "account track limit"
    done_evt = [n for n in notified if n.get("state") == "done"][-1]
    assert done_evt["limit_reached"] is True
    assert done_evt["skipped_limit"] == 2

from __future__ import annotations

import hashlib
import os
import time
import uuid
from contextlib import asynccontextmanager
from pathlib import Path
from typing import Any

import pytest
from fastapi import FastAPI
from fastapi.testclient import TestClient
from pydantic import ValidationError

from musix.api.deps import session as db_session
from musix.contexts.library import ingest
from musix.contexts.library import schemas as lib_schemas
from musix.contexts.quiz import router as quiz_router
from musix.contexts.quiz import service as quiz_service


def test_upload_max_size_is_500_mib() -> None:
    sha = "a" * 64
    ok = lib_schemas.UploadIn(sha256=sha, size=500 * 1024**2, filename="song.flac")
    assert ok.size == 500 * 1024**2
    with pytest.raises(ValidationError):
        lib_schemas.UploadIn(sha256=sha, size=500 * 1024**2 + 1, filename="huge.flac")


def test_validate_audio_probe_canonical_extensions_and_rejections() -> None:
    assert (
        ingest.validate_audio_probe(
            {
                "format": {"format_name": "mp3"},
                "streams": [
                    {"codec_type": "audio", "codec_name": "mp3"},
                    {"codec_type": "video", "disposition": {"attached_pic": 1}},
                ],
            }
        )
        == ".mp3"
    )
    assert (
        ingest.validate_audio_probe(
            {
                "format": {"format_name": "ogg"},
                "streams": [{"codec_type": "audio", "codec_name": "opus"}],
            }
        )
        == ".opus"
    )
    assert (
        ingest.validate_audio_probe(
            {
                "format": {"format_name": "mov,mp4,m4a,3gp,3g2,mj2"},
                "streams": [{"codec_type": "audio", "codec_name": "alac"}],
            }
        )
        == ".m4a"
    )
    with pytest.raises(ValueError, match="video stream"):
        ingest.validate_audio_probe(
            {
                "format": {"format_name": "mov,mp4,m4a,3gp,3g2,mj2"},
                "streams": [
                    {"codec_type": "audio", "codec_name": "aac"},
                    {"codec_type": "video", "disposition": {"attached_pic": 0}},
                ],
            }
        )
    for bad in ("hls", "concat", "tty", "image2", "matroska,webm"):
        with pytest.raises(ValueError, match="container"):
            ingest.validate_audio_probe(
                {
                    "format": {"format_name": bad},
                    "streams": [{"codec_type": "audio", "codec_name": "aac"}],
                }
            )


@pytest.mark.asyncio
async def test_finalize_upload_ignores_client_html_extension_and_deletes_bad_parts(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    up_id = uuid.uuid4()
    acc_id = uuid.uuid4()
    up_dir = tmp_path / "uploads"
    up_dir.mkdir(parents=True)

    payload = b"fLaC-fake-bytes"
    sha = hashlib.sha256(payload).hexdigest()
    part = up_dir / f"{up_id}.part"
    part.write_bytes(payload)

    class FakeUp:
        id = up_id
        account_id = acc_id
        sha256 = sha
        filename = "evil.html"

    class FakeResult:
        def __init__(self, row: Any) -> None:
            self._row = row

        def one(self) -> Any:
            return self._row

    class FakeSession:
        def __init__(self, row: Any) -> None:
            self._row = row
            self.updates: list[Any] = []

        async def execute(self, stmt: Any) -> FakeResult:
            self.updates.append(stmt)
            return FakeResult(self._row)

        async def commit(self) -> None:
            pass

    @asynccontextmanager
    async def fake_sm() -> Any:
        yield FakeSession(FakeUp())

    async def fake_ffprobe(_p: Path) -> dict[str, Any]:
        return {
            "format": {"format_name": "flac"},
            "streams": [{"codec_type": "audio", "codec_name": "flac"}],
        }

    ingested_paths: list[Path] = []
    tid = uuid.uuid4()

    async def fake_ingest(_sm: Any, _acc: uuid.UUID, path: Path, **_kw: Any) -> uuid.UUID:
        ingested_paths.append(path)
        return tid

    monkeypatch.setattr(ingest, "ffprobe", fake_ffprobe)
    monkeypatch.setattr(ingest, "ingest_file", fake_ingest)

    res = await ingest.finalize_upload(fake_sm, tmp_path, up_id)  # type: ignore[arg-type]
    assert res == tid
    assert len(ingested_paths) == 1
    assert ingested_paths[0].suffix == ".flac"
    assert ingested_paths[0].exists()

    # Rejected probe (e.g. non-audio HTML) deletes .part and fails
    up_id2 = uuid.uuid4()
    bad_payload = b"<script>alert(1)</script>"
    bad_sha = hashlib.sha256(bad_payload).hexdigest()
    part2 = up_dir / f"{up_id2}.part"
    part2.write_bytes(bad_payload)

    class BadUp:
        id = up_id2
        account_id = acc_id
        sha256 = bad_sha
        filename = "xss.svg"

    @asynccontextmanager
    async def fake_sm_bad() -> Any:
        yield FakeSession(BadUp())

    async def fail_probe(_p: Path) -> dict[str, Any]:
        raise ValueError("ffprobe failed")

    monkeypatch.setattr(ingest, "ffprobe", fail_probe)
    res2 = await ingest.finalize_upload(fake_sm_bad, tmp_path, up_id2)  # type: ignore[arg-type]
    assert res2 is None
    assert not part2.exists()


def test_cleanup_stale_parts(tmp_path: Path) -> None:
    up_dir = tmp_path / "uploads"
    up_dir.mkdir()
    old_p = up_dir / "old.part"
    new_p = up_dir / "new.part"
    old_p.write_bytes(b"1")
    new_p.write_bytes(b"2")
    old_ts = time.time() - 90000
    os.utime(old_p, (old_ts, old_ts))
    assert ingest.cleanup_stale_parts(tmp_path, max_age_s=86400) == 1
    assert not old_p.exists()
    assert new_p.exists()


def test_quiz_audio_headers_block_sniffing(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> None:
    audio_file = tmp_path / "snippet.flac"
    audio_file.write_bytes(b"fLaC")
    weird_file = tmp_path / "snippet.html"
    weird_file.write_bytes(b"<html>")

    async def fake_round_audio(_s: Any, _a: Any, r: uuid.UUID, _o: Any) -> str:
        return str(weird_file if r.int % 2 else audio_file)

    monkeypatch.setattr(quiz_service, "round_audio", fake_round_audio)
    monkeypatch.setattr(quiz_router, "_check", lambda *_a, **_k: None)

    app = FastAPI()
    app.include_router(quiz_router.public)

    async def fake_db() -> Any:
        yield None

    app.dependency_overrides[db_session] = fake_db
    client = TestClient(app)

    even_id = uuid.UUID(int=2)
    r1 = client.get(f"/quiz/rounds/{even_id}/audio/{uuid.uuid4()}?e=9999999999&s=x")
    assert r1.status_code == 200
    assert r1.headers["content-type"] == "audio/flac"
    assert r1.headers["x-content-type-options"] == "nosniff"
    assert r1.headers["content-security-policy"] == "sandbox; default-src 'none'"

    odd_id = uuid.UUID(int=1)
    r2 = client.get(f"/quiz/rounds/{odd_id}/audio/{uuid.uuid4()}?e=9999999999&s=x")
    assert r2.status_code == 200
    assert r2.headers["content-type"] == "application/octet-stream"
    assert r2.headers["x-content-type-options"] == "nosniff"
    assert r2.headers["content-security-policy"] == "sandbox; default-src 'none'"

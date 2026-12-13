from __future__ import annotations

import hashlib
import uuid
from types import SimpleNamespace
from typing import Any

import pytest

from musix.contexts.identity import pow as pow_guard
from musix.contexts.identity import schemas as id_schemas
from musix.contexts.identity import service as id_service
from musix.contexts.library import quota
from musix.errors import Forbidden, Invalid, Unauthorized


def _solve(token: str, difficulty: int) -> str:
    n = 0
    while True:
        nonce = format(n, "x")
        digest = hashlib.sha256(f"{token}:{nonce}".encode()).digest()
        bits = 0
        for b in digest:
            if b == 0:
                bits += 8
            else:
                bits += 8 - b.bit_length()
                break
        if bits >= difficulty:
            return nonce
        n += 1


def test_pow_issue_verify_and_single_use() -> None:
    secret = b"test-pow-secret-key"
    token, diff, ttl = pow_guard.issue(secret, now_ts=1_000_000)
    assert diff == pow_guard.DIFFICULTY
    assert ttl == pow_guard.TTL_S
    nonce = _solve(token, diff)
    assert pow_guard.verify(secret, token, nonce, now_ts=1_000_010) is True
    # Single-use replay is rejected
    assert pow_guard.verify(secret, token, nonce, now_ts=1_000_011) is False
    # Wrong secret / wrong nonce / expired are rejected
    assert pow_guard.verify(b"other", token, nonce, now_ts=1_000_012) is False
    assert pow_guard.verify(secret, token, "bad", now_ts=1_000_012) is False
    assert pow_guard.verify(secret, token, nonce, now_ts=1_000_999) is False


@pytest.mark.asyncio
async def test_login_rejects_disabled_template_hash_without_500() -> None:
    class _FakeRow:
        id = uuid.uuid4()
        password_hash = "!disabled-template"
        role = "member"

    class _FakeResult:
        def first(self) -> _FakeRow:
            return _FakeRow()

    class _FakeSession:
        async def execute(self, _stmt: Any) -> _FakeResult:
            return _FakeResult()

    body = id_schemas.LoginIn(
        email="demo-catalog@musix.internal",
        password="anything",
        device=id_schemas.DeviceIn(name="t", platform="web"),
    )
    with pytest.raises(Unauthorized):
        await id_service.login(_FakeSession(), SimpleNamespace(), body)  # type: ignore[arg-type]


@pytest.mark.asyncio
async def test_register_modes_closed_and_open_pow(monkeypatch: pytest.MonkeyPatch) -> None:
    async def _closed(_s: Any) -> str:
        return "closed"

    monkeypatch.setattr("musix.contexts.admin.service.registration_mode", _closed)
    body = id_schemas.RegisterIn(
        email="u@example.com",
        password="longpassword",
        device=id_schemas.DeviceIn(name="t", platform="web"),
    )
    with pytest.raises(Forbidden):
        await id_service.register(SimpleNamespace(), SimpleNamespace(pow_key=b"k"), body)  # type: ignore[arg-type]

    async def _open(_s: Any) -> str:
        return "open"

    monkeypatch.setattr("musix.contexts.admin.service.registration_mode", _open)
    with pytest.raises(Invalid):
        await id_service.register(SimpleNamespace(), SimpleNamespace(pow_key=b"k"), body)  # type: ignore[arg-type]


@pytest.mark.asyncio
async def test_quota_query_excludes_demo_catalog() -> None:
    seen_sql: list[str] = []

    class _FakeSession:
        async def scalar(self, stmt: Any) -> Any:
            sql = str(stmt)
            seen_sql.append(sql)
            if "FROM accounts" in sql:
                return "member"
            if "FROM tracks" in sql:
                return 0
            return 0

    q = await quota.check_quota(_FakeSession(), uuid.uuid4(), 1000)  # type: ignore[arg-type]
    assert q.used == 0
    assert any("EXISTS" in sql and "tracks AS dt" in sql for sql in seen_sql)

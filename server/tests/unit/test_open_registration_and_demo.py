from __future__ import annotations

import hashlib
import uuid
from types import SimpleNamespace
from typing import Any

import pytest

from musix.contexts.identity import pow as pow_guard
from musix.contexts.identity import schemas as id_schemas
from musix.contexts.identity import service as id_service
from musix.contexts.library import demo as demo_catalog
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


def test_pow_difficulty_is_15() -> None:
    assert pow_guard.DIFFICULTY == 15


@pytest.mark.asyncio
async def test_demo_remove_guard_and_filter(monkeypatch: pytest.MonkeyPatch) -> None:
    account_id = uuid.uuid4()
    demo_id = uuid.uuid4()
    demo_track_id = uuid.uuid4()

    async def _demo_id(_s: Any) -> uuid.UUID:
        return demo_id

    monkeypatch.setattr(demo_catalog, "demo_account_id", _demo_id)

    # Guard 1: account without demoCatalogEnabled=True never removes anything
    class _GuardSession:
        def __init__(self) -> None:
            self.executed: list[str] = []

        async def scalar(self, stmt: Any) -> Any:
            sql = str(stmt)
            if "FROM account_settings" in sql:
                return None
            return 6908

        async def scalars(self, _stmt: Any) -> list[Any]:
            raise AssertionError("should not query removable ids when not opted in")

        async def execute(self, stmt: Any) -> None:
            self.executed.append(str(stmt))

    gs = _GuardSession()
    assert await demo_catalog.account_demo_track_count(gs, account_id) == 0  # type: ignore[arg-type]
    removed, total = await demo_catalog.remove_demo_from_account(gs, account_id)  # type: ignore[arg-type]
    assert (removed, total) == (0, 6908)
    assert gs.executed == []

    # Guard 2: opted-in account runs safe filter excluding yandex_imports & uploads
    notified: list[tuple[Any, str, dict[str, Any]]] = []

    async def _fake_notify(_s: Any, acc: Any, kind: str, **fields: Any) -> None:
        notified.append((acc, kind, fields))

    monkeypatch.setattr(demo_catalog, "notify", _fake_notify)

    class _OptedSession:
        def __init__(self) -> None:
            self.sql_log: list[str] = []
            self.demo_enabled = True

        async def scalar(self, stmt: Any) -> Any:
            sql = str(stmt)
            self.sql_log.append(sql)
            if "FROM account_settings" in sql:
                return {"demoCatalogEnabled": self.demo_enabled}
            if "count(*)" in sql.lower():
                return 3  # remaining own tracks after removal
            return 0

        async def scalars(self, stmt: Any) -> list[Any]:
            sql = str(stmt)
            self.sql_log.append(sql)
            if "INSERT INTO change_log" in sql:
                return [42]
            return [demo_track_id]

        async def execute(self, stmt: Any) -> None:
            sql = str(stmt)
            self.sql_log.append(sql)
            if "account_settings" in sql:
                self.demo_enabled = False

    osess = _OptedSession()
    removed2, total2 = await demo_catalog.remove_demo_from_account(osess, account_id)  # type: ignore[arg-type]
    assert (removed2, total2) == (1, 3)
    assert notified == [(account_id, "sync", {"seq": 42})]
    assert any("yandex_imports" in s and "uploads" in s for s in osess.sql_log)
    assert osess.demo_enabled is False

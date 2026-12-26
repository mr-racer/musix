"""One account, several devices: the wave's settings and its session are shared."""

import datetime as dt
import uuid

import pytest
import sqlalchemy as sa
from fastapi.testclient import TestClient

from musix.contexts.stream import state
from tests.integration.conftest import bearer

pytestmark = pytest.mark.integration


def _settings(client: TestClient, h: dict[str, str]) -> dict:  # type: ignore[type-arg]
    return dict(client.get("/api/v2/settings", headers=h).json()["value"])


def test_an_old_copy_of_the_settings_keeps_the_wave(client: TestClient, listener) -> None:  # type: ignore[no-untyped-def]
    h = bearer(listener[0])
    old = {"theme": "dark", "stream": {"familiarity": "mix", "sound": None}}
    # with no settings yet, the general write does not set the wave either
    assert client.put("/api/v2/settings", headers=h, json={"value": old}).json()["value"] == {
        "theme": "dark"
    }
    wave = {"familiarity": "favorites", "sound": "calm"}
    assert client.put("/api/v2/stream/settings", headers=h, json=wave).status_code == 200
    assert _settings(client, h) == {"theme": "dark", "stream": wave}

    r = client.put("/api/v2/settings", headers=h, json={"value": {**old, "theme": "light"}})
    assert r.json()["value"] == {"theme": "light", "stream": wave}
    assert _settings(client, h) == {"theme": "light", "stream": wave}
    # still a replace for everything else
    client.put("/api/v2/settings", headers=h, json={"value": {}})
    assert _settings(client, h) == {"stream": wave}


async def _serve(sm, acct, track, session: str, at: dt.datetime) -> None:  # type: ignore[no-untyped-def]
    async with sm() as s:
        await s.execute(
            sa.text("""
            INSERT INTO stream_decisions (account_id, session_id, track_id, served_at, pool,
                                          sources, top, reason, policy_version)
            VALUES (:a, :s, :t, :at, 'familiar', '{}', '[]', 'x', 'test')"""),
            {"a": acct, "s": session, "t": track, "at": at},
        )
        await s.commit()


async def test_a_second_device_continues_the_live_session(sm, client: TestClient, listener) -> None:  # type: ignore[no-untyped-def]
    tok, acct, ids = listener
    now = dt.datetime.now(dt.UTC)

    async def session(client_id: str, at: dt.datetime = now, account: uuid.UUID = acct) -> str:
        async with sm() as s:
            return await state.wave_session(s, account, client_id, at)

    assert await session("phone") == "phone"  # nothing served yet
    await _serve(sm, acct, ids[0], "phone", now - dt.timedelta(minutes=50))
    assert await session("web") == "web"  # silent for longer than the gap
    r = client.post(
        "/api/v2/events/listens:batch",
        headers=bearer(tok),
        json={
            "events": [
                {
                    "clientEventId": str(uuid.uuid4()),
                    "sessionId": "phone",
                    "trackId": str(ids[0]),
                    "startedAt": (now - dt.timedelta(minutes=20)).isoformat(),
                    "playedMs": 60_000,
                    "endReason": "stopped",
                }
            ]
        },
    )
    assert r.json()["accepted"] == 1
    assert await session("web") == "phone"  # still being heard: the web continues it
    assert await session("web", now + dt.timedelta(minutes=11)) == "web"
    assert await session("web", account=uuid.uuid4()) == "web"  # never another account's


async def test_the_wave_and_its_feedback_use_the_shared_session(
    sm,  # type: ignore[no-untyped-def]
    client: TestClient,
    listener,
) -> None:
    tok, acct, ids = listener
    h = bearer(tok)
    await _serve(sm, acct, ids[0], "phone", dt.datetime.now(dt.UTC))
    r = client.get("/api/v2/stream/next", headers=h, params={"sessionId": "web", "n": 1})
    assert r.status_code == 200, r.text
    assert r.json()["items"]
    r = client.post(
        "/api/v2/stream/feedback",
        headers=h,
        json={"sessionId": "web", "trackId": str(ids[0]), "kind": "less_like_this"},
    )
    assert r.status_code == 204
    async with sm() as s:
        for table in ("stream_decisions", "stream_feedback"):
            got = await s.scalars(
                sa.text(f"SELECT DISTINCT session_id FROM {table} WHERE account_id = :a"),  # noqa: S608
                {"a": acct},
            )
            assert list(got) == ["phone"], table

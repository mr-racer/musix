# ruff: noqa: E501
"""The library's shelf and the listening history over HTTP, on a real database."""

import datetime as dt
import json
import uuid

import numpy as np
import pytest
import sqlalchemy as sa
from fastapi.testclient import TestClient

from musix.contexts.library.models import tracks
from musix.contexts.screens import shelf, shelf_pick, weather
from tests.integration.conftest import bearer

pytestmark = pytest.mark.integration


async def _one_album(sm, acct) -> uuid.UUID:  # type: ignore[no-untyped-def]
    T = tracks.c
    async with sm() as s:
        album = await s.scalar(
            sa.select(T.album_id).where(T.account_id == acct, T.album_id.is_not(None)).limit(1)
        )
        await s.execute(
            sa.update(tracks)
            .where(T.account_id == acct)
            .values(album_id=album, duration_ms=200_000)
        )
        await s.commit()
    return album  # type: ignore[no-any-return]


def _ev(track: uuid.UUID, at: dt.datetime, ms: int = 200_000, ctx: str = "stream") -> dict:  # type: ignore[type-arg]
    return {
        "clientEventId": str(uuid.uuid4()), "sessionId": "s", "trackId": str(track),
        "startedAt": at.isoformat(), "playedMs": ms, "durationMs": 200_000,
        "endReason": "completed" if ms == 200_000 else "skipped", "contextType": ctx,
        "skippedEarly": ms < 10_000,
    }  # fmt: skip


async def test_the_shelf_is_made_worded_and_shown(
    sm, client: TestClient, listener, monkeypatch
) -> None:  # type: ignore[no-untyped-def]
    tok, acct, ids = listener
    h = bearer(tok)
    assert client.get("/api/v2/library/shelf", headers=h).json() == {
        "shelf": None
    }  # nothing made yet

    album = await _one_album(sm, acct)
    monkeypatch.setattr(shelf_pick, "MIN_SONGS", 3)
    async with sm() as s:
        files = {
            str(r.media_file_id): np.array([1.0, 0.1 * i], np.float32)
            for i, r in enumerate(
                await s.execute(
                    sa.select(tracks.c.media_file_id).where(tracks.c.account_id == acct)
                )
            )
        }
        vibe = [
            {"track": str(ids[0]), "weight": 1, "members": [str(i) for i in ids], "name": "Фанк"}
        ]
        await s.execute(
            sa.text("""INSERT INTO taste_profile (account_id, long_positives, genre_tolerance,
                listens_seen, updated_at, vibes) VALUES (:a, '[]', 3, 0, now(), CAST(:v AS jsonb))"""),
            {"a": acct, "v": json.dumps(vibe)},
        )
        await s.commit()

    async def vectors(q, account_id, only=None):  # type: ignore[no-untyped-def]
        return {k: v / np.linalg.norm(v) for k, v in files.items()}

    async def rain(latlon, proxy):  # type: ignore[no-untyped-def]
        return [(x, "rain") for x in range(24)], "rain"

    monkeypatch.setattr(shelf, "_vectors", vectors)
    monkeypatch.setattr(shelf, "_prompts", np.random.default_rng(1).normal(size=(10, 2)))
    monkeypatch.setattr(weather, "day", rain)

    r = client.post("/api/v2/library/shelf/next", headers=h)
    assert r.status_code == 200, r.text
    got = r.json()["shelf"]
    assert got["name"] == "Фанк"
    assert got["writing"] is True
    [item] = got["items"]
    assert (item["album"]["id"], item["role"], item["plays"]) == (str(album), "never", 0)
    assert item["song"]
    assert got["sky"] == {"kind": "rain", "index": 0, "song": got["sky"]["song"]}

    class NoFacts:
        async def chat(self, *a, **k):  # type: ignore[no-untyped-def]
            raise AssertionError("no facts: nothing to ask")

    tag = client.get("/api/v2/library/shelf", headers=h).headers["etag"]
    same = client.get("/api/v2/library/shelf", headers={**h, "If-None-Match": tag})
    assert same.status_code == 304
    assert await shelf.write_texts(sm, NoFacts(), acct) == 0
    after = client.get("/api/v2/library/shelf", headers={**h, "If-None-Match": tag})
    assert after.status_code == 200
    assert after.json()["shelf"]["writing"] is False

    async def dry(latlon, proxy):  # type: ignore[no-untyped-def]
        return [(x, "rain") for x in range(24)], "cloudy"

    monkeypatch.setattr(weather, "day", dry)  # the rain is over: the reason is gone at once
    assert client.get("/api/v2/library/shelf", headers=h).json()["shelf"]["sky"] is None


async def test_an_account_without_vibes_has_no_shelf(sm, listener) -> None:  # type: ignore[no-untyped-def]
    _, acct, _ = listener
    assert await shelf.last_row(sm, acct) is None
    assert await shelf.make(sm, None, None, acct, shelf.Place(None, None, 0)) is None  # type: ignore[arg-type]


async def test_history_goes_by_days_and_sittings(client: TestClient, listener) -> None:  # type: ignore[no-untyped-def]
    tok, _, (a, b, c) = listener
    h = bearer(tok)
    empty = client.get("/api/v2/history", headers=h).json()
    assert (empty["days"], empty["next"]) == ([], None)

    now = dt.datetime.now(dt.UTC)
    tz = 720 - (now.hour * 60 + now.minute)  # local noon: far from midnight
    m = dt.timedelta(minutes=1)
    old = now - dt.timedelta(days=3)
    events = [
        _ev(a, old), _ev(b, old + 4 * m),
        _ev(a, now - 120 * m, ctx="album"),
        _ev(a, now - 30 * m), _ev(b, now - 26 * m), _ev(a, now - 22 * m), _ev(c, now - 18 * m, 3_000),
    ]  # fmt: skip
    r = client.post("/api/v2/events/listens:batch", json={"events": events}, headers=h)
    assert r.is_success, r.text
    q = {"tzOffsetMinutes": tz, "days": 1}
    got = client.get("/api/v2/history", params=q, headers=h).json()
    [today] = got["days"]
    assert [(s["source"], s["trackIds"]) for s in today["sittings"]] == [
        ("stream", [str(a), str(b), str(a)]),  # as played; the skip is not listed
        ("album", [str(a)]),
    ]
    assert [len(s["playedAt"]) for s in today["sittings"]] == [3, 1]  # one for each song
    assert today["listenedMin"] == 13
    assert set(got["tracks"]) == {str(a), str(b)}
    assert got["next"] == today["day"]
    more = client.get("/api/v2/history", params={**q, "before": got["next"]}, headers=h).json()
    assert [len(d["sittings"]) for d in more["days"]] == [1]
    assert more["next"] is None


async def test_a_listener_sees_only_their_own_history(client: TestClient, owner) -> None:  # type: ignore[no-untyped-def]
    assert client.get("/api/v2/history", headers=bearer(owner)).json()["days"] == []
    assert client.get("/api/v2/history").status_code == 401

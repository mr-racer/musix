"""The assistant's page, its ready requests, its history and the game of the day, end to end
on a small made-up library (forty songs by eight artists)."""

import datetime as dt
import gzip
import json
import uuid

import numpy as np
import pytest
import sqlalchemy as sa
from fastapi.testclient import TestClient

from tests.integration.conftest import bearer

pytestmark = pytest.mark.integration
ARTISTS, SONGS = 8, 40


async def _library(sm, acct: uuid.UUID, media: str) -> list[uuid.UUID]:  # type: ignore[no-untyped-def]
    """Songs heard two to nine times, half of them last played long ago, each with a cover."""
    tag = uuid.uuid4().hex[:6]
    frames = np.zeros((2000, 9, 2), np.int8)
    frames[:, :, 0] = -40
    parts = [{"kind": k, "start": a, "end": b} for k, a, b in (
        ("intro", 0, 12), ("verse", 12, 50), ("chorus", 50, 80), ("verse", 80, 190))]  # fmt: skip
    out: list[uuid.UUID] = []
    async with sm() as s:

        async def one(sql: str, **kw: object) -> uuid.UUID:
            got: uuid.UUID = await s.scalar(sa.text(sql), kw)
            return got

        await s.execute(
            sa.text(
                "INSERT INTO images (id, kind, width, height, variants) VALUES (:i, 'cover', 10, 10, '{}')"
                " ON CONFLICT DO NOTHING"
            ),
            {"i": f"img-{tag}"},
        )
        artists = [
            await one(
                "INSERT INTO artists (slug, name, photo_id) VALUES (:s, :n, :i) RETURNING id",
                s=f"day-{tag}-{i}", n=f"Band {tag} {i}", i=f"img-{tag}",
            )
            for i in range(ARTISTS)
        ]  # fmt: skip
        albums = [
            await one(
                "INSERT INTO albums (title, norm_title, album_artist_id, year, cover_image_id)"
                " VALUES (:t, :t, :a, :y, :i) RETURNING id",
                t=f"record {tag} {i}", a=a, y=1998 + 3 * i, i=f"img-{tag}",
            )
            for i, a in enumerate(artists)
        ]  # fmt: skip
        for n in range(SONGS):
            i = n % ARTISTS
            title = f"Tune {'abcdefghijklmnopqrstuvwxyz'[n % 26]}{n}"
            song = await one(
                "INSERT INTO songs (slug, title, primary_artist_id) VALUES (:s, :t, :a) RETURNING id",
                s=f"day-{tag}-song-{n}", t=title, a=artists[i],
            )  # fmt: skip
            mf = await one(
                "INSERT INTO media_files (sha256, storage, path, size_bytes, duration_ms, state)"
                " VALUES (:h, 'reference', :p, 1, 200000, 'media_done') RETURNING id",
                h=uuid.uuid4().hex + uuid.uuid4().hex, p=f"{media}/{tag}-{n}.flac",
            )  # fmt: skip
            t = await one(
                "INSERT INTO tracks (account_id, media_file_id, song_id, album_id, title, artist_display,"
                " primary_artist_id, cover_image_id, duration_ms) VALUES (:a, :m, :s, :l, :t, :n, :p, :i,"
                " 200000) RETURNING id",
                a=acct, m=mf, s=song, l=albums[i], t=title, n=f"Band {tag} {i}", p=artists[i],
                i=f"img-{tag}",
            )  # fmt: skip
            out.append(t)
            ago = 60 if n % 2 else 3
            await s.execute(
                sa.text(
                    "INSERT INTO account_track_stats (account_id, track_id, plays, completes, listens,"
                    " fulls, last_played_at) VALUES (:a, :t, :f, :f, :f, :f, now() - :d * interval '1 day')"
                ),
                {"a": acct, "t": t, "f": 2 + n % 8, "d": ago},
            )
            await s.execute(
                sa.text(
                    "INSERT INTO sound_analysis (media_file_id, state, measures, stage_frames)"
                    " VALUES (:m, 'done', CAST(:x AS jsonb), :f)"
                ),
                {
                    "m": mf,
                    "x": json.dumps({"extra": {"downbeats": [2.0 * k for k in range(100)]}}),
                    "f": gzip.compress(frames.tobytes()),
                },
            )
            await s.execute(
                sa.text(
                    "INSERT INTO sound_profiles (media_file_id, derive_ver, facets, evidence, stems, feat,"
                    " sections, moments) VALUES (:m, 1, '{}', '{}', '{}', ARRAY[0.0], CAST(:p AS jsonb), '[]')"
                ),
                {"m": mf, "p": json.dumps(parts)},
            )
        for i, a in enumerate(artists):
            await s.execute(
                sa.text(
                    "INSERT INTO account_artist_stats (account_id, artist_id, listens, fulls)"
                    " VALUES (:a, :b, :n, :n)"
                ),
                {"a": acct, "b": a, "n": 30 - i},
            )
        await s.commit()
    return out


class Sink:
    def __init__(self) -> None:
        self.frames: list[dict[str, object]] = []

    def on_status(self, e: dict[str, object]) -> None:
        self.frames.append(e)


async def _turn(sm, acct: uuid.UUID, key: str, name: str, prev: list[str] | None = None):  # type: ignore[no-untyped-def]
    from musix.contexts.assistant import fast

    class NoLlm:
        def __getattr__(self, name: str) -> object:
            raise AssertionError("a ready request must not ask the model")

    sink = Sink()
    req = {"message": name, "hint": {"kind": "ready", "name": key}, "tz": 180, "limit": 15,
           "slots": {"last_playlist_ids": prev or []}}  # fmt: skip
    got = await fast.answer(sm, None, NoLlm(), acct, req, sink, None)  # type: ignore[arg-type]
    return got, sink.frames


async def test_the_page_offers_what_the_library_can_answer(
    sm, client: TestClient, listener, settings
) -> None:  # type: ignore[no-untyped-def]
    tok, acct, _ = listener
    await _library(sm, acct, settings.media_dir)
    day = dt.datetime.now(dt.UTC).date().isoformat()
    r = client.get(
        f"/api/v2/assistant/front?day={day}&hour=20&tz=180&sky=snow", headers=bearer(tok)
    )
    assert r.status_code == 200, r.text
    page = r.json()
    assert page["part"] == "evening"
    assert page["greeting"]["text"]
    keys = [t["key"] for four in page["deals"] for t in four]
    assert "forgot" in keys
    assert len(keys) == len(set(keys))
    for t in (t for four in page["deals"] for t in four):
        assert t["name"]
        assert t["icon"] == "orb" or t["images"]
        assert set(t["images"]) <= set(page["images"])
    again = client.get(
        f"/api/v2/assistant/front?day={day}&hour=20&tz=180&sky=snow", headers=bearer(tok)
    ).json()
    assert again["deals"] == page["deals"]  # coming back must not shuffle what was seen


async def test_a_ready_request_is_answered_without_the_model_and_not_twice_the_same(
    sm, listener, settings
) -> None:  # type: ignore[no-untyped-def]
    _, acct, _ = listener
    ids = {str(t) for t in await _library(sm, acct, settings.media_dir)}
    got, frames = await _turn(sm, acct, "forgot", "Забытое, но любимое")
    assert got is not None
    first = [t["track_id"] for t in got["playlist"]["tracks"]]
    assert len(first) >= 6
    assert set(first) <= ids
    assert len(first) == len(set(first))
    assert got["playlist"]["title"] == "Забытое, но любимое"
    assert got["playlist"]["blurb"]
    # what it is doing is said while it is done, and the first line comes at once
    assert frames[0]["stage"] == "plan"
    assert all(f["human"] for f in frames)
    more, _ = await _turn(sm, acct, "forgot", "Другие", got["slots"]["last_playlist_ids"])
    assert not set(first) & {t["track_id"] for t in more["playlist"]["tracks"]}
    none, _ = await _turn(sm, acct, "drop table", "x")
    assert none is None


async def test_the_history_keeps_answers_and_opens_them_as_they_were(
    sm, client: TestClient, listener, owner, settings
) -> None:  # type: ignore[no-untyped-def]
    from musix.contexts.assistant import tasks

    tok, acct, _ = listener
    await _library(sm, acct, settings.media_dir)
    got, _ = await _turn(sm, acct, "forgot", "С дальней полки")
    said = {"intent": "general", "answer": {"answer": "Потому что в припеве хор."}, "clarify": []}
    put = sa.text(
        "INSERT INTO assistant_turns (account_id, kind, status, request, result, created_at)"
        " VALUES (:a, :k, :st, CAST(:q AS jsonb), CAST(:r AS jsonb), now() - :d * interval '1 day')"
        " RETURNING id"
    )
    async with sm() as s:

        async def add(q: str, r: object, d: int, k: str = "assistant", st: str = "done") -> str:
            v = {
                "a": acct,
                "k": k,
                "st": st,
                "q": json.dumps({"message": q}),
                "r": json.dumps(r),
                "d": d,
            }
            return str(await s.scalar(put, v))

        old = await add("С дальней полки", got, 40)
        await add("Почему припев такой большой?", said, 20)
        failed = await add("не вышло", None, 20, st="error")
        chat = await add("про эту песню", said, 20, k="track_chat")
        await s.commit()
    await tasks.prune(0)
    page = client.get("/api/v2/assistant/history?limit=1", headers=bearer(tok)).json()
    assert [x["q"] for x in page["items"]] == ["Почему припев такой большой?"]
    assert page["items"][0]["said"] == "Потому что в припеве хор."
    r = client.get(
        "/api/v2/assistant/history", params={"before": page["more"]}, headers=bearer(tok)
    )
    assert r.status_code == 200, r.text
    rest = r.json()
    assert [x["turnId"] for x in rest["items"]] == [old]  # forty days old and still here
    assert rest["items"][0]["songs"] == len(got["playlist"]["tracks"])
    assert rest["items"][0]["covers"]
    assert rest["more"] is None
    async with sm() as s:
        left = {
            str(x)
            for x in await s.scalars(
                sa.text("SELECT id FROM assistant_turns WHERE account_id = :a"), {"a": acct}
            )
        }
    assert not {failed, chat} & left
    opened = client.get(f"/api/v2/assistant/turns/{old}", headers=bearer(tok)).json()
    assert opened["result"]["playlist"]["tracks"] == [
        x | {} for x in opened["result"]["playlist"]["tracks"]
    ]
    assert len(opened["result"]["playlist"]["tracks"]) == rest["items"][0]["songs"]
    other = client.get("/api/v2/assistant/history", headers=bearer(owner)).json()
    assert old not in {x["turnId"] for x in other["items"]}


async def test_a_day_is_played_once_in_order_and_makes_a_row(
    sm, client: TestClient, listener, settings
) -> None:  # type: ignore[no-untyped-def]
    tok, acct, _ = listener
    await _library(sm, acct, settings.media_dir)
    h, day = bearer(tok), dt.datetime.now(dt.UTC).date()
    q = f"/api/v2/quiz/daily?day={day}"
    before = client.get(f"/api/v2/quiz/daily/status?day={day}", headers=h).json()
    assert before["available"]
    assert (before["answered"], before["streak"], before["finished"]) == (0, 0, False)
    game = client.get(q, headers=h).json()
    qs = game["questions"]
    assert len(qs) >= 6
    assert sum(x["kind"] == "sound" for x in qs) >= 2
    for x in qs:
        assert "right" not in json.dumps(x)  # nothing on the wire tells the answer
        assert (x["clipUrl"] is not None) == (x["kind"] == "sound")
        titles = [(o["title"], o["subtitle"]) for o in x["options"]]
        assert len(titles) == len(set(titles))
        assert len(titles) == {"years": 0, "pair": 2}.get(x["kind"], 4)
    assert client.get(q, headers=h).json()["questions"][0]["ask"] == qs[0]["ask"]

    # the clip opens by its signature alone, and only by it
    ear = next(x for x in qs if x["kind"] == "sound")
    path = ear["clipUrl"][ear["clipUrl"].index("/api/") :]
    assert client.get(path.replace("s=", "s=0")).status_code == 401
    post = f"/api/v2/quiz/daily/{day}/answers"
    assert client.post(post, json={"n": 1, "option": 0}, headers=h).status_code == 409

    async with sm() as s:
        stored = await s.scalar(
            sa.text("SELECT questions FROM quiz_days WHERE account_id = :a"), {"a": acct}
        )
    for n, x in enumerate(stored):  # all right but the first
        a: dict[str, object] = {"n": n}
        if x["kind"] == "years":
            a["value"] = x["value"] + (1 if n else 9)  # a year off is still right
        else:
            a["option"] = x["right"] if n else (x["right"] + 1) % len(x["options"])
        got = client.post(post, json=a, headers=h).json()
        assert got["reveal"]["correct"] is (n > 0), x["kind"]
        if n == 0:  # the reply was lost and the phone asks again
            assert client.post(post, json={"n": 0, "option": x["right"]}, headers=h).json() == got
    end = got["status"]
    assert end["finished"]
    assert (end["score"], end["streak"], end["best"]) == (len(stored) - 1, 1, 1)
    assert end["week"][-1] == {"day": str(day), "score": len(stored) - 1}
    assert (
        client.get(f"/api/v2/quiz/daily?day={day - dt.timedelta(days=9)}", headers=h).status_code
        == 400
    )
    async with sm() as s:  # I-1/I-2: a game is not listening
        assert not await s.scalar(
            sa.text("SELECT count(*) FROM listen_events WHERE account_id = :a"), {"a": acct}
        )


async def test_a_library_nobody_has_listened_to_has_no_game(client: TestClient, listener) -> None:  # type: ignore[no-untyped-def]
    tok, _, _ = listener
    day = dt.datetime.now(dt.UTC).date()
    h = bearer(tok)
    assert not client.get(f"/api/v2/quiz/daily/status?day={day}", headers=h).json()["available"]
    assert client.get(f"/api/v2/quiz/daily?day={day}", headers=h).status_code == 409


async def test_a_clip_is_ten_seconds_with_no_name_in_it(tmp_path) -> None:  # type: ignore[no-untyped-def]
    from musix.contexts.media.audio import run
    from musix.contexts.quiz.daily import _encode

    src = tmp_path / "s.flac"
    await run("ffmpeg", "-v", "error", "-f", "lavfi", "-i", "sine=440:duration=30",
              "-metadata", "title=The Answer", str(src))  # fmt: skip
    out = tmp_path / "c.m4a"
    out.write_bytes(await _encode(str(src), 12.5, -3.0))
    got = await run("ffprobe", "-v", "error", "-show_format", str(out))
    assert "The Answer" not in got
    length = float(next(x for x in got.splitlines() if x.startswith("duration=")).split("=")[1])
    assert 9.8 <= length <= 10.2

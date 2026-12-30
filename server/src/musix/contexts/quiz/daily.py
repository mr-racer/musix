"""The game of the day: ten questions about the listener's own music, once a day, and how
many days in a row (the owner, 2026-12-30: the only reward is «серия дней и счёт»).

A day is dealt when it is first opened and stays as dealt. Three questions are by ear, the
rest are read: the stock of facts the nights have worded (`assistant/hooks`), which album is
older, how old one is, who the guest is, which song sounds inside another. What was asked in
the last two months does not come back. The right answer never leaves the server before the
listener's own.

Like the rounds of `service.py`, nothing here writes a listen or a signal (I-1/I-2)."""

from __future__ import annotations

import asyncio
import datetime as dt
import json
import re
import tempfile
import uuid
from collections import Counter, OrderedDict
from collections.abc import Callable
from pathlib import Path
from random import Random
from typing import Any

import sqlalchemy as sa
from sqlalchemy.ext.asyncio import AsyncSession

from musix.assistant.humanize import plural_ru
from musix.contexts.quiz import clip
from musix.contexts.quiz.models import quiz_days
from musix.contexts.search.normalize import fold
from musix.errors import Conflict, Invalid, NotFound

TOTAL = 10
MIN_QUESTIONS = 6  # a thin library plays a shorter game; below this it is not offered
MIN_HEARD = 30  # songs heard to the end before there is anything to ask about
FORGET_DAYS = 60
# easy to hard, by ear and by reading in turn; the last one is by ear
PLAN = (
    "sound:easy", "hook", "duo", "hook", "sound:medium", "sample", "age", "hook", "guest",
    "sound:hard",
)  # fmt: skip
SPARE = ("hook", "guest", "duo", "sample", "age", "sound:medium", "sound:easy")

_LIBRARY = sa.text("""
SELECT t.id, t.song_id, t.album_id, t.media_file_id AS mf, t.primary_artist_id AS pid,
       coalesce(t.title_display, t.title) AS title, coalesce(pa.name, t.artist_display) AS artist,
       pa.photo_id AS photo, t.cover_image_id AS cover,
       al.title AS album, coalesce(al.original_year, al.year) AS year, al.cover_image_id AS album_cover,
       al.album_artist_id AS owner,
       t.duration_ms AS ms, coalesce(st.fulls, 0) AS fulls, coalesce(st.listens, 0) AS listens,
       st.last_played_at AS last, coalesce(sar.fulls, 0) AS love
FROM tracks t
LEFT JOIN artists pa ON pa.id = t.primary_artist_id
LEFT JOIN albums al ON al.id = t.album_id
LEFT JOIN account_track_stats st ON st.track_id = t.id AND st.account_id = :a
LEFT JOIN account_artist_stats sar ON sar.artist_id = t.primary_artist_id AND sar.account_id = :a
WHERE t.account_id = :a AND t.deleted_at IS NULL""")
_TAGS = sa.text("""
SELECT g.song_id, array_agg(lower(g.tag)) FROM song_tags g
WHERE g.song_id IN (SELECT song_id FROM tracks WHERE account_id = :a AND deleted_at IS NULL)
GROUP BY 1""")
_MEASURED = sa.text("""
SELECT p.sections, a.measures->'extra'->'downbeats' AS downbeats, a.stage_frames AS frames,
       ly.synced_lrc AS lrc
FROM sound_profiles p JOIN sound_analysis a ON a.media_file_id = p.media_file_id
LEFT JOIN lyrics ly ON ly.media_file_id = p.media_file_id
WHERE p.media_file_id = :mf AND a.stage_frames IS NOT NULL""")
_HOOKS = sa.text("""
SELECT h.fact_id, h.headline, h.body, h.question, f.subject_kind AS kind, f.subject_id AS sid
FROM fact_hooks h JOIN facts f ON f.id = h.fact_id
WHERE h.lang = :lang AND h.state = 'ok' AND h.question IS NOT NULL AND (
  (f.subject_kind = 'song' AND f.subject_id IN
    (SELECT song_id FROM tracks WHERE account_id = :a AND deleted_at IS NULL))
  OR (f.subject_kind = 'artist' AND f.subject_id IN
    (SELECT artist_id FROM account_artist_stats WHERE account_id = :a AND fulls >= 3)))""")
_GUESTS = sa.text("""
SELECT ta.track_id, g.id, g.name, g.photo_id AS photo,
  EXISTS (SELECT 1 FROM tracks o WHERE o.account_id = :a AND o.deleted_at IS NULL
          AND o.primary_artist_id = g.id) AS own
FROM track_artists ta JOIN tracks t ON t.id = ta.track_id JOIN artists g ON g.id = ta.artist_id
WHERE t.account_id = :a AND t.deleted_at IS NULL AND ta.role = 'feat'
  AND ta.artist_id <> t.primary_artist_id""")
# as the deck's pairs: only what a fact's text says, where two readings of it agree
_PAIRS = sa.text("""
SELECT song_id, target_song_id FROM song_relations
WHERE kind IN ('sample', 'interpolation') AND target_song_id <> song_id
  AND source IN ('facts', 'extract')
GROUP BY 1, 2 HAVING count(DISTINCT source) = 2""")

_BRACKETS = re.compile(r"\s*[\(\[].*")
_VERSION = re.compile(
    r"\b(?:remix|live|acoustic|instrumental|demo|karaoke|skit|interlude|intro|outro|edit|mix)\b",
    re.I,
)
# a reissue's year is not the album's age, and a collection has none
_COLLECTION = re.compile(
    r"\b(?:best|greatest|hits|collection|anthology|live|remix\w*|deluxe|singles|b-sides|soundtrack|ost"
    r"|edition|anniversary|reissue|remaster\w*|expanded|extended|reload\w*|gold|version|complete)\b", re.I
)  # fmt: skip
CAP = {"duo": 2, "age": 2, "guest": 2, "sample": 2, "hook": 4, "sound": 5}  # of one kind in a day


def core(title: str) -> str:
    return _BRACKETS.sub("", title or "").strip() or (title or "")


class Deal:
    """One day's questions in the making: the library, what was asked before, the dice."""

    def __init__(
        self,
        s: AsyncSession,
        account: uuid.UUID,
        day: dt.date,
        rows: list[Any],
        tags: dict[Any, set[str]],
        asked: set[str],
        lang: str,
    ) -> None:
        self.s, self.account, self.day, self.lang = s, account, day, lang
        self.rng = Random(f"{account}:{day.isoformat()}")
        self.rows, self.tags, self.asked = rows, tags, asked
        self.used_songs: set[Any] = set()
        self.used_artists: set[Any] = set()
        self.songs: dict[Any, Any] = {}
        for r in sorted(rows, key=lambda r: -r.listens):
            self.songs.setdefault(r.song_id, r)
        self.heard = [
            r
            for r in self.songs.values()
            if r.fulls >= 1 and r.cover and r.artist and not _VERSION.search(r.title or "")
        ]
        self.guests: list[Any] | None = None

    # ── what the questions share ──────────────────────────────────────────
    def free(self, ref: str) -> bool:
        return ref not in self.asked

    def like(self, r: Any, n: int, *, same_artist: bool = False) -> list[Any]:
        """Wrong answers that could be right: heard, of about the same years and genres."""
        mine = self.tags.get(r.song_id, set())

        def far(x: Any) -> float:
            years = abs((x.year or 2005) - (r.year or 2005))
            shared = len(mine & self.tags.get(x.song_id, set()))
            return float(years / 6 - shared + self.rng.random() * 2.5)

        title = fold(core(r.title))
        pool = [
            x
            for x in self.heard
            if x.song_id != r.song_id
            and fold(core(x.title)) != title
            and (x.pid == r.pid if same_artist else x.pid != r.pid)
        ]
        out: list[Any] = []
        artists: set[Any] = set()
        for x in sorted(pool, key=far):
            if not same_artist and x.pid in artists:
                continue
            if fold(core(x.title)) in {fold(core(y.title)) for y in out}:
                continue
            out.append(x)
            artists.add(x.pid)
            if len(out) == n:
                break
        return out

    def artists_like(self, pid: Any, year: int | None, n: int) -> list[Any]:
        """Other artists the listener knows, with a photo, around the same years."""
        by: dict[Any, Any] = {}
        for r in self.heard:
            if r.photo and r.pid != pid and r.pid not in by:
                by[r.pid] = r
        near = sorted(
            by.values(),
            key=lambda r: (
                abs((r.year or 2005) - (year or 2005)) / 6
                - min(r.love, 60) / 30
                + self.rng.random() * 3
            ),
        )
        return near[:n]

    def shuffled(self, right: dict[str, Any], wrong: list[dict[str, Any]]) -> dict[str, Any]:
        options = [right, *wrong]
        order = list(range(len(options)))
        self.rng.shuffle(order)
        return {"options": [options[i] for i in order], "right": order.index(0)}

    @staticmethod
    def song(r: Any) -> dict[str, Any]:
        return {"title": core(r.title), "subtitle": r.artist, "image": str(r.cover)}

    @staticmethod
    def album(r: Any) -> str | None:
        """The album as a note may name it: the song's own, not a collection it was put on."""
        if not (r.album and r.year) or r.owner != r.pid or _COLLECTION.search(r.album):
            return None
        return f"«{r.album}», {r.year} год."

    @staticmethod
    def about(r: Any) -> dict[str, Any]:
        """The question's own song, as the result names it."""
        return {
            "title": core(r.title),
            "subtitle": r.artist,
            "image": str(r.cover) if r.cover else None,
            "track_id": str(r.id),
        }

    # ── the questions ─────────────────────────────────────────────────────
    async def sound(self, level: str) -> dict[str, Any] | None:
        least, most = {"easy": (8, 10**6), "medium": (3, 7), "hard": (1, 3)}[level]
        now = dt.datetime.now(dt.UTC)
        pool = [
            r
            for r in self.heard
            if least <= r.fulls <= most
            and r.song_id not in self.used_songs
            and r.pid not in self.used_artists
            and (r.ms or 0) > 90_000
            and self.free(f"sound:{r.song_id}")
            and not (r.last and now - r.last < dt.timedelta(hours=20))  # still in the ears
        ]
        if not pool:  # a young library has no favourites yet: any song that was heard
            pool = [r for r in self.heard if r.song_id not in self.used_songs]
        self.rng.shuffle(pool)
        for r in pool[:12]:
            m = (await self.s.execute(_MEASURED, {"mf": r.mf})).first()
            wrong = self.like(r, 3)
            if m is None or len(wrong) < 3:
                continue
            at = clip.place(
                clip.Song(
                    r.title, r.ms / 1000, m.sections or [], m.downbeats or [], m.frames, m.lrc
                ),
                level,
                self.rng,
            )
            if at is None:
                continue
            opts = self.shuffled(self.song(r), [self.song(x) for x in wrong])
            for o in opts["options"]:
                o["image"] = None  # a cover is easier to know than a sound
            self.take(r)
            album = self.album(r)
            return {
                "kind": "sound", "ask": "Что сейчас играет?", **opts, "clip": {"mf": str(r.mf), "start": at},
                "note": f"Альбом {album}" if album else None, "ref": f"sound:{r.song_id}", **self.about(r),
            }  # fmt: skip
        return None

    async def hook(self) -> dict[str, Any] | None:
        if not hasattr(self, "_hooks"):
            got = (await self.s.execute(_HOOKS, {"a": self.account, "lang": self.lang})).all()
            self._hooks = sorted(got, key=lambda h: h.fact_id)
            self.rng.shuffle(self._hooks)
        while self._hooks:
            h = self._hooks.pop()
            q = h.question if isinstance(h.question, dict) else json.loads(h.question)
            ref = f"hook:{h.fact_id}"
            if not self.free(ref):
                continue
            base = {"kind": "choice", "ask": q["ask"], "note": h.body, "ref": ref}
            if h.kind == "song":
                r = self.songs.get(h.sid)
                if r is None or not r.cover or r.song_id in self.used_songs:
                    continue
                if q["answer"] == "song":
                    wrong = self.like(r, 3, same_artist=bool(q.get("same_artist")))
                    if len(wrong) < 3:
                        continue
                    opts = self.shuffled(self.song(r), [self.song(x) for x in wrong])
                else:
                    if not r.photo:
                        continue
                    others = self.artists_like(r.pid, r.year, 3)
                    if len(others) < 3:
                        continue
                    opts = self.shuffled(self.face(r), [self.face(x) for x in others])
                self.take(r)
                return base | opts | self.about(r)
            r = next((x for x in self.heard if x.pid == h.sid and x.photo), None)
            if r is None or q["answer"] != "artist" or r.pid in self.used_artists:
                continue
            others = self.artists_like(r.pid, r.year, 3)
            if len(others) < 3:
                continue
            opts = self.shuffled(self.face(r), [self.face(x) for x in others])
            self.used_artists.add(r.pid)
            who = {
                "title": r.artist,
                "subtitle": h.headline,
                "image": str(r.photo),
                "track_id": str(r.id),
            }
            return base | opts | who
        return None

    @staticmethod
    def face(r: Any) -> dict[str, Any]:
        return {"title": r.artist, "subtitle": None, "image": str(r.photo)}

    def albums(self) -> list[Any]:
        """Albums the listener knows, with a year: one row for each."""
        by: dict[Any, list[Any]] = {}
        for r in self.rows:
            if r.album_id and r.year and r.album_cover and r.album:
                by.setdefault(r.album_id, []).append(r)
        out = []
        for rows in by.values():
            r = max(rows, key=lambda r: r.fulls)
            known = sum(x.fulls > 0 for x in rows) >= 2
            if len(rows) >= 5 and known and not _COLLECTION.search(r.album):
                out.append(r)
        self.rng.shuffle(out)
        return out

    async def duo(self) -> dict[str, Any] | None:
        rows = [r for r in self.albums() if r.pid not in self.used_artists]
        for a in rows:
            if not self.free(f"album:{a.album_id}"):
                continue
            for b in rows:
                gap = abs(a.year - b.year)
                if a.pid == b.pid or not 1 <= gap <= 6 or not self.free(f"album:{b.album_id}"):
                    continue
                first = a if a.year < b.year else b
                pair = [
                    {"title": r.album, "subtitle": r.artist, "image": str(r.album_cover)}
                    for r in (a, b)
                ]
                self.used_artists |= {a.pid, b.pid}
                years = f"{gap} {plural_ru(gap, 'год', 'года', 'лет')}"
                return {
                    "kind": "pair", "ask": "Какой альбом вышел раньше?", "options": pair,
                    "right": 0 if first is a else 1,
                    "note": f"Между ними {years}.", "years": [a.year, b.year],
                    "ref": f"album:{first.album_id}", "title": first.album, "subtitle": first.artist,
                    "image": str(first.album_cover), "track_id": str(first.id),
                }  # fmt: skip
        return None

    async def age(self) -> dict[str, Any] | None:
        for r in self.albums():
            old = self.day.year - r.year
            if old < 2 or r.pid in self.used_artists or not self.free(f"album:{r.album_id}"):
                continue
            self.used_artists.add(r.pid)
            lo = max(0, old - self.rng.randint(6, 18))
            return {
                "kind": "years", "ask": f"Сколько лет альбому «{r.album}»?",
                "sub": f"{r.artist}. Промах на год засчитаю.", "options": [], "right": None,
                "value": old, "lo": lo, "hi": lo + 28, "cover": str(r.album_cover),
                "note": f"Он вышел в {r.year} году.", "ref": f"album:{r.album_id}", "title": r.album,
                "subtitle": r.artist, "image": str(r.album_cover), "track_id": str(r.id),
            }  # fmt: skip
        return None

    async def guest(self) -> dict[str, Any] | None:
        if self.guests is None:
            self.guests = list((await self.s.execute(_GUESTS, {"a": self.account})).all())
            self.rng.shuffle(self.guests)
        by_id = {r.id: r for r in self.heard}
        # the faces are artists of the listener's own shelf: a guest met once is a guess
        faces = {g.id: g for g in self.guests if g.own and g.photo}
        crowd: dict[Any, int] = {}
        for g in self.guests:
            crowd[g.track_id] = crowd.get(g.track_id, 0) + 1
        for g in self.guests:
            r = by_id.get(g.track_id)
            # two guests would make two right answers; a title that names the guest, none
            if r is None or crowd[g.track_id] != 1 or r.song_id in self.used_songs:
                continue
            if (
                g.id not in faces
                or r.fulls < 2
                or not self.free(f"guest:{r.song_id}")
                or fold(g.name) in fold(core(r.title))
            ):
                continue
            wrong = [x for x in faces.values() if x.id not in (g.id, r.pid)]
            self.rng.shuffle(wrong)
            if len(wrong) < 3:
                return None
            opts = self.shuffled(
                {"title": g.name, "subtitle": None, "image": str(g.photo)},
                [{"title": x.name, "subtitle": None, "image": str(x.photo)} for x in wrong[:3]],
            )
            self.take(r)
            album = self.album(r)
            note = f"Песня с альбома {album}" if album else None
            return {
                "kind": "choice", "ask": f"Кто в гостях у {r.artist} в «{core(r.title)}»?", **opts,
                "note": note, "ref": f"guest:{r.song_id}", **self.about(r),
            }  # fmt: skip
        return None

    async def sample(self) -> dict[str, Any] | None:
        pairs = [
            (self.songs[a], self.songs[b])
            for a, b in (await self.s.execute(_PAIRS)).all()
            if a in self.songs and b in self.songs
        ]
        pairs.sort(key=lambda p: str(p[0].id))
        self.rng.shuffle(pairs)
        for song, source in pairs:
            ref = f"sample:{song.song_id}"
            if not (song.cover and source.cover and self.free(ref)) or song.pid == source.pid:
                continue
            named = {w for w in fold(core(song.title)).split() if len(w) >= 4}
            if song.song_id in self.used_songs or named & set(fold(core(source.title)).split()):
                continue  # «Same Ol' Mistakes» inside «Same Old Mistakes» is no question
            wrong = [x for x in self.like(source, 6) if x.pid != song.pid][:3]
            if len(wrong) < 3:
                continue
            opts = self.shuffled(self.song(source), [self.song(x) for x in wrong])
            self.take(song)
            year = f", {source.year} год" if source.year else ""
            return {
                "kind": "inside", "ask": f"Какая песня спрятана внутри «{core(song.title)}»?",
                "sub": song.artist, **opts, "cover": str(song.cover),
                "note": f"«{core(source.title)}», {source.artist}{year}.", "ref": ref,
                **self.about(song),
            }  # fmt: skip
        return None

    def take(self, r: Any) -> None:
        self.used_songs.add(r.song_id)
        self.used_artists.add(r.pid)

    async def ask(self, what: str) -> dict[str, Any] | None:
        kind, _, level = what.partition(":")
        make: dict[str, Callable[[], Any]] = {
            "hook": self.hook, "duo": self.duo, "age": self.age, "guest": self.guest,
            "sample": self.sample, "sound": lambda: self.sound(level or "medium"),
        }  # fmt: skip
        got: dict[str, Any] | None = await make[kind]()
        return got


async def _deal(
    s: AsyncSession, account: uuid.UUID, day: dt.date, lang: str
) -> list[dict[str, Any]]:
    a = {"a": account}
    rows = list((await s.execute(_LIBRARY, a)).all())
    tags = {sid: set(t) for sid, t in (await s.execute(_TAGS, a)).all()}
    asked: set[str] = set(
        (
            await s.execute(
                sa.text(
                    "SELECT q->>'ref' FROM quiz_days, jsonb_array_elements(questions) AS q"
                    " WHERE account_id = :a AND day > :since"
                ),
                {**a, "since": day - dt.timedelta(days=FORGET_DAYS)},
            )
        ).scalars()
    )
    d = Deal(s, account, day, rows, tags, asked, lang)
    out: list[dict[str, Any]] = []
    dealt: Counter[str] = Counter()
    for what in PLAN:
        for kind in (what, *SPARE):  # nothing of this kind today: another one takes the place
            name = kind.split(":")[0]
            if dealt[name] >= CAP[name]:
                continue
            q = await d.ask(kind)
            if q is not None:
                out.append(q)
                dealt[name] += 1
                break
    ears = [q for q in out if q["kind"] == "sound"]
    for q in ears[1:-1]:
        q["ask"] = "А это что?"
    if len(ears) > 1:
        ears[-1]["ask"] = "Последняя на слух. Что это?"
    return out


# ── the day's state ───────────────────────────────────────────────────────


def _checked(day: dt.date) -> dt.date:
    """The listener's own date: a day either side of the server's covers every time zone."""
    today = dt.datetime.now(dt.UTC).date()
    if abs((day - today).days) > 1:
        raise Invalid("the game is only of today")
    return day


async def _row(s: AsyncSession, account: uuid.UUID, day: dt.date, *, lock: bool = False) -> Any:
    q = sa.select(quiz_days).where(quiz_days.c.account_id == account, quiz_days.c.day == day)
    return (await s.execute(q.with_for_update() if lock else q)).first()


def streaks(days: list[dt.date], today: dt.date) -> tuple[int, int]:
    """(days in a row up to today, the best row ever). Today not played yet does not break
    the row: there is still time."""
    have = set(days)
    best = run = 0
    last: dt.date | None = None
    for d in sorted(have):
        run = run + 1 if last is not None and (d - last).days == 1 else 1
        best, last = max(best, run), d
    at = today if today in have else today - dt.timedelta(days=1)
    now = 0
    while at in have:
        now += 1
        at -= dt.timedelta(days=1)
    return now, best


async def status(s: AsyncSession, account: uuid.UUID, day: dt.date) -> dict[str, Any]:
    """What the card on the page shows; deals nothing."""
    day = _checked(day)
    past = await s.execute(
        sa.select(quiz_days.c.day, quiz_days.c.score).where(
            quiz_days.c.account_id == account, quiz_days.c.finished_at.is_not(None)
        )
    )
    done: dict[dt.date, int | None] = {r.day: r.score for r in past}
    row = await _row(s, account, day)
    heard = await s.scalar(
        sa.text("SELECT count(*) FROM account_track_stats WHERE account_id = :a AND fulls >= 1"),
        {"a": account},
    )
    streak, best = streaks(list(done), day)
    return {
        "day": day,
        "available": row is not None or int(heard or 0) >= MIN_HEARD,
        "total": len(row.questions) if row is not None else TOTAL,
        "answered": len(row.answers) if row is not None else 0,
        "finished": row is not None and row.finished_at is not None,
        "score": sum(bool(x["ok"]) for x in row.answers) if row is not None else 0,
        "streak": streak,
        "best": best,
        "week": [
            {"day": d, "score": done.get(d)}
            for d in (day - dt.timedelta(days=6 - i) for i in range(7))
        ],
    }


async def open_day(
    s: AsyncSession, account: uuid.UUID, day: dt.date, lang: str = "ru"
) -> dict[str, Any]:
    """The day's questions (dealt on the first opening) and what has been answered so far."""
    day = _checked(day)
    row = await _row(s, account, day)
    if row is None:
        qs = await _deal(s, account, day, lang)
        if len(qs) < MIN_QUESTIONS:
            raise Conflict("not enough heard music for a game yet")
        await s.execute(
            sa.text(
                "INSERT INTO quiz_days (account_id, day, questions) VALUES (:a, :d, CAST(:q AS jsonb))"
                " ON CONFLICT DO NOTHING"
            ),
            {"a": account, "d": day, "q": json.dumps(qs, ensure_ascii=False)},
        )
        await s.commit()
        row = await _row(s, account, day)
    questions = []
    for n, q in enumerate(row.questions):
        questions.append(
            {k: q.get(k) for k in ("kind", "ask", "sub", "options", "cover", "lo", "hi")}
            | {"n": n, "has_audio": "clip" in q}
        )
    return {
        "status": await status(s, account, day),
        "questions": questions,
        "answers": [reveal(row.questions[x["n"]], x) for x in row.answers],
    }


def reveal(q: dict[str, Any], a: dict[str, Any]) -> dict[str, Any]:
    return {
        "n": a["n"],
        "correct": bool(a["ok"]),
        "option": a.get("option"),
        "value": a.get("value"),
        "right": q.get("right"),
        "right_value": q.get("value"),
        "note": q.get("note"),
        "title": q.get("title"),
        "subtitle": q.get("subtitle"),
        "image": q.get("image"),
        "track_id": q.get("track_id"),
        "years": q.get("years") or [],
    }


async def answer(
    s: AsyncSession, account: uuid.UUID, day: dt.date, n: int, option: int | None, value: int | None
) -> dict[str, Any]:
    """One answer, in order. The same question asked again returns what was answered: a lost
    reply must not cost the listener a question."""
    row = await _row(s, account, _checked(day), lock=True)
    if row is None or not 0 <= n < len(row.questions):
        raise NotFound("question")
    answers = list(row.answers)
    q = row.questions[n]
    if n < len(answers):
        return {"reveal": reveal(q, answers[n]), "status": await status(s, account, day)}
    if n != len(answers):
        raise Conflict("answer the questions in order")
    if q["kind"] == "years":
        ok = value is not None and abs(value - int(q["value"])) <= 1
    else:
        ok = option is not None and option == q["right"]
    answers.append({"n": n, "option": option, "value": value, "ok": ok})
    last = len(answers) == len(row.questions)
    await s.execute(
        sa.text(
            "UPDATE quiz_days SET answers = CAST(:x AS jsonb), score = :score,"
            " finished_at = CASE WHEN :last THEN now() END WHERE account_id = :a AND day = :d"
        ),
        {
            "x": json.dumps(answers),
            "score": sum(bool(x["ok"]) for x in answers),
            "last": last,
            "a": account,
            "d": day,
        },
    )
    await s.commit()
    return {"reveal": reveal(q, answers[-1]), "status": await status(s, account, day)}


_CLIPS: OrderedDict[tuple[uuid.UUID, dt.date, int], bytes] = OrderedDict()
_CLIPS_MAX = 24  # about 330 KB each


async def sound_of(s: AsyncSession, account: uuid.UUID, day: dt.date, n: int) -> bytes:
    """The ten seconds themselves, cut out of the file: the whole song would give the length
    away and weigh a hundred times more on a phone's network."""
    key = (account, day, n)
    if (kept := _CLIPS.get(key)) is not None:
        _CLIPS.move_to_end(key)
        return kept
    path, start, gain = await _cut(s, account, day, n)
    out = await _encode(path, start, gain)
    _CLIPS[key] = out
    while len(_CLIPS) > _CLIPS_MAX:
        _CLIPS.popitem(last=False)
    return out


async def _encode(path: str, start: float, gain: float) -> bytes:
    from musix.contexts.media.audio import run

    fades = f"volume={gain}dB,afade=t=in:d=0.03,afade=t=out:st={clip.LENGTH - 0.6:.2f}:d=0.6"
    with tempfile.TemporaryDirectory() as tmp:
        dst = Path(tmp) / "clip.m4a"
        await run(
            "ffmpeg", "-nostdin", "-v", "error", "-protocol_whitelist", "file",
            "-ss", f"{start:.3f}", "-t", f"{clip.LENGTH:.2f}", "-i", path,
            "-map", "0:a:0", "-vn", "-map_metadata", "-1", "-map_chapters", "-1",
            "-af", fades, "-ac", "2", "-ar", "44100", "-c:a", "aac", "-b:a", "256k",
            "-movflags", "+faststart", str(dst), limit_s=30,
        )  # fmt: skip
        return await asyncio.to_thread(dst.read_bytes)


async def _cut(
    s: AsyncSession, account: uuid.UUID, day: dt.date, n: int
) -> tuple[str, float, float]:
    """(the song's file, the second its ten seconds start at, its gain in dB)."""
    from musix.contexts.media.audio import gains

    row = await _row(s, account, day)
    c = row.questions[n].get("clip") if row is not None and 0 <= n < len(row.questions) else None
    if c is None:
        raise NotFound("clip")
    f = (
        await s.execute(
            sa.text(
                "SELECT path, lufs_integrated AS lufs, true_peak_dbtp AS peak FROM media_files WHERE id = :mf"
            ),
            {"mf": uuid.UUID(c["mf"])},
        )
    ).first()
    if f is None or not f.path:
        raise NotFound("clip")
    return str(f.path), float(c["start"]), gains(f.lufs, f.peak) or 0.0

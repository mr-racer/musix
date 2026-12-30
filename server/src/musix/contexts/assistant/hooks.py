"""The stock of facts worth telling: at night the model reads a dozen facts about songs the
listeners play, keeps the few that make one say «серьёзно?», and words each as a card of the
assistant's deck and as a question of the game of the day (the owner, 2026-12-30: «понемногу
ночью в запас»). By day nothing here asks the model.

The model never supplies a fact and never names the answer: the answer is the fact's own song
or artist, known to the code, and every name and number it writes must stand in the fact."""

from __future__ import annotations

import datetime as dt
import logging
import re
from collections.abc import Sequence
from dataclasses import dataclass
from typing import Any

import sqlalchemy as sa
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from musix.contexts.search.normalize import fold

log = logging.getLogger(__name__)
SM = async_sessionmaker[AsyncSession]

BATCH = 12  # facts in one call: enough to choose from, few enough to read closely
CALLS = 3  # calls in one night
STOCK = 150  # untold cards one listener has ahead of them; then the nights are quiet

LABELS = [
    "creation", "title_origin", "name_origin", "sound", "trouble", "personal", "sample", "record",
]  # fmt: skip
# «в каком фильме звучало» is what nobody knows and nobody cares about (the owner, 2026-12-30)
HIDDEN = ["placement", "other", "gate:junk", "gate:roster"]

_CANDIDATES = sa.text("""
WITH active AS (
  SELECT account_id FROM listen_events WHERE started_at > now() - interval '14 days' GROUP BY 1),
songs_of AS (
  SELECT t.song_id AS id, sum(coalesce(st.fulls, 0)) AS love
  FROM tracks t JOIN active USING (account_id)
  LEFT JOIN account_track_stats st ON st.track_id = t.id AND st.account_id = t.account_id
  WHERE t.deleted_at IS NULL AND t.song_id IS NOT NULL GROUP BY 1 HAVING sum(coalesce(st.fulls, 0)) >= 1),
artists_of AS (
  SELECT artist_id AS id, sum(fulls) AS love FROM account_artist_stats JOIN active USING (account_id)
  GROUP BY 1 HAVING sum(fulls) >= 5),
pool AS (
  SELECT f.id, f.subject_kind AS kind, r.text, s.title AS song, ar.name AS artist,
         ln(1 + coalesce(so.love, ao.love)) AS love
  FROM fact_refinements r JOIN facts f ON f.id = r.fact_id
  LEFT JOIN songs s ON f.subject_kind = 'song' AND s.id = f.subject_id
  LEFT JOIN songs_of so ON f.subject_kind = 'song' AND so.id = f.subject_id
  LEFT JOIN artists_of ao ON f.subject_kind = 'artist' AND ao.id = f.subject_id
  LEFT JOIN artists ar ON ar.id = CASE WHEN f.subject_kind = 'artist' THEN f.subject_id ELSE s.primary_artist_id END
  WHERE r.lang = :lang AND r.confirmed AND length(r.text) BETWEEN 60 AND 420
    AND r.labels ?| CAST(:labels AS text[]) AND NOT r.labels ?| CAST(:hidden AS text[])
    AND (so.id IS NOT NULL OR ao.id IS NOT NULL) AND ar.name IS NOT NULL
    AND NOT EXISTS (SELECT 1 FROM fact_hooks h WHERE h.fact_id = f.id AND h.lang = r.lang))
SELECT id, kind, text, song, artist FROM (
  SELECT p.*, row_number() OVER (PARTITION BY artist ORDER BY random()) AS turn FROM pool p) x
WHERE turn <= 2 ORDER BY -ln(random()) / love LIMIT :n""")
_LEFT = sa.text("""
SELECT count(*) FROM fact_hooks WHERE lang = :lang AND state = 'ok'
  AND made_at > now() - interval '60 days'""")
_SAVE = sa.text("""
INSERT INTO fact_hooks (fact_id, lang, state, headline, body, question, model)
VALUES (:id, :lang, :state, :headline, :body, CAST(:question AS jsonb), :model)
ON CONFLICT (fact_id, lang) DO UPDATE SET state = excluded.state, headline = excluded.headline,
  body = excluded.body, question = excluded.question, model = excluded.model, made_at = now()""")

SYSTEM = """You pick stories for a music lover: small cards in their player and a daily music quiz. Write in Russian, relaxed, like a friend who knows a lot about records and does not show off.
SOURCE: numbered facts, each about one song or one artist. Write ONLY what stands in the fact. Add nothing of your own, however sure you are.
PICK at most 5 facts out of all that make one say «серьёзно?»: a strange source of a sound, a funny accident, a hidden meaning of a name, an unexpected guest. Skip credits, chart places, prizes, lists of names, release dates, films and series, and anything only a fan would understand. If a fact is dull, leave it out. It is fine to pick two.
For each picked fact write:
- "headline": 2-5 words, up to 32 characters, the most surprising thing in it. Not the song's title alone, not a question.
- "body": one or two short sentences, 50-150 characters, that finish the headline. Name the song or the artist in it.
- "answer": "song" or "artist": what the question below asks for.
- "question": one sentence up to 95 characters ending with «?». Its answer is exactly the song (or the artist) of this fact and nobody else. NEVER name that song or that artist in the question, not even a part. Start in different ways: «В какой песне…», «О какой песне…», «Кто…», «Чей…», «Какую песню…».
NAMES: exactly as in the fact, in their own script, never declined. Numbers: only from the fact.
NO: exclamation marks, long dashes, «легендарный», «культовый», «вайб», «атмосфера», «знаменитый», «настоящий».
EXAMPLE (an invented song, do not copy the wording):
fact 4, song «Paper Moon», Artist Ann Vale: Гитарное соло записали в лифте студии, потому что там была самая длинная реверберация.
{"n":4,"headline":"Соло из лифта","body":"Гитару для «Paper Moon» записали в лифте студии: там было самое длинное эхо.","answer":"song","question":"В какой песне гитарное соло записали в лифте?"}
Return ONLY JSON: {"picks":[{"n": number of the fact, "headline":"...","body":"...","answer":"song","question":"..."}]}"""


@dataclass(frozen=True)
class Fact:
    id: int
    kind: str  # song | artist
    text: str
    artist: str
    song: str | None


_LATIN = re.compile(r"[A-Za-zÀ-ÿ][\w'’.$&-]*")
_NUMBER = re.compile(r"\d+")
_BAD = re.compile(
    r"[!—]|легендарн|культов|вайб|атмосфер|знаменит|настоящ|нейросет|\bИИ\b|согласно факт", re.I
)
_FILM = re.compile(r"фильм|сериал|кинокартин|саундтрек", re.I)
_BRACKETS = re.compile(r"\s*[\(\[].*")


def core(title: str) -> str:
    """«Heavy Hitters (ft. GLC)» → «Heavy Hitters»."""
    return _BRACKETS.sub("", title or "").strip()


def _words(text: str) -> set[str]:
    return set(fold(text).split())


def grounded(text: str, f: Fact) -> bool:
    """Every Latin name and every number stands in the fact, its song or its artist."""
    source = f"{f.text} {f.artist} {f.song or ''}"
    known = _words(source)
    names = all(w in known for m in _LATIN.findall(text) for w in fold(m).split())
    return names and set(_NUMBER.findall(text)) <= set(_NUMBER.findall(source))


def gives_away(question: str, answer: str) -> bool:
    """The question holds a word of its own answer («the», «of» and the like aside)."""
    asked = _words(question)
    own = {w for w in _words(core(answer)) if len(w) >= 3 and w not in {"the", "and", "you"}}
    return bool(asked & own) or fold(core(answer)) in fold(question)


def check(pick: Any, facts: Sequence[Fact]) -> tuple[Fact, dict[str, Any]] | None:
    """One pick as it may be kept, or None. A card survives a bad question, not the reverse."""
    if not isinstance(pick, dict) or not isinstance(pick.get("n"), int):
        return None
    if not 1 <= pick["n"] <= len(facts):
        return None
    f = facts[pick["n"] - 1]
    head, body = (" ".join(str(pick.get(k) or "").split()) for k in ("headline", "body"))
    head = head.rstrip(".")
    if not (4 <= len(head) <= 36 and 40 <= len(body) <= 175) or "?" in head:
        return None
    if _BAD.search(head + body) or _FILM.search(head + body):
        return None
    if not grounded(head, f) or not grounded(body, f):
        return None
    out: dict[str, Any] = {"headline": head, "body": body, "question": None}
    asked = " ".join(str(pick.get("question") or "").split())
    kind = pick.get("answer")
    answer = f.song if kind == "song" else f.artist if kind == "artist" else None
    if (
        answer
        and 18 <= len(asked) <= 110
        and asked.endswith("?")
        and asked.count("?") == 1
        and not _BAD.search(asked)
        and not _FILM.search(asked)
        and grounded(asked, f)
        and not gives_away(asked, answer)
    ):
        out["question"] = {
            "ask": asked,
            "answer": kind,
            # a question that names the artist is about their songs: so must the wrong ones be
            "same_artist": kind == "song" and bool(_words(f.artist) & _words(asked)),
        }
    return f, out


def prompt(facts: Sequence[Fact]) -> str:
    rows = []
    for i, f in enumerate(facts, 1):
        about = f"song «{core(f.song)}», artist {f.artist}" if f.song else f"artist {f.artist}"
        rows.append(f"fact {i}, {about}: {f.text}")
    return "\n".join(rows)


async def word(llm: Any, facts: Sequence[Fact]) -> list[tuple[Fact, dict[str, Any]]]:
    """One call over a batch of facts → what may be kept."""
    import json

    from musix.assistant.llm import extract_json_object

    raw = await llm.chat(
        [{"role": "system", "content": SYSTEM}, {"role": "user", "content": prompt(facts)}],
        kind="fact_hooks",
        temperature=0.5,
        max_tokens=4000,  # Muse thinks inside this budget
        cache=False,
    )
    obj = extract_json_object(raw) or {}
    out: dict[int, tuple[Fact, dict[str, Any]]] = {}
    for pick in obj.get("picks") or []:
        got = check(pick, facts)
        if got is None:
            log.info("[hooks] refused: %s", json.dumps(pick, ensure_ascii=False)[:300])
        else:
            out[got[0].id] = got
    return list(out.values())


async def night(sm: SM, llm: Any, *, lang: str = "ru", calls: int = CALLS) -> int:
    """The night's share of the stock; how many cards it gained."""
    import json

    async with sm() as s:
        if int(await s.scalar(_LEFT, {"lang": lang}) or 0) >= STOCK:
            return 0
        rows = (
            await s.execute(
                _CANDIDATES,
                {"lang": lang, "labels": LABELS, "hidden": HIDDEN, "n": BATCH * calls},
            )
        ).all()
    facts = [Fact(r.id, r.kind, r.text, r.artist, r.song) for r in rows]
    model = (await llm.config()).model
    made = 0
    for at in range(0, len(facts), BATCH):
        batch = facts[at : at + BATCH]
        if len(batch) < 3:
            break
        kept = {f.id: x for f, x in await word(llm, batch)}
        async with sm() as s:
            for f in batch:  # what was passed over is not asked about again
                x = kept.get(f.id) or {"headline": None, "body": None, "question": None}
                await s.execute(
                    _SAVE,
                    {
                        "id": f.id,
                        "lang": lang,
                        "state": "ok" if f.id in kept else "no",
                        "headline": x["headline"],
                        "body": x["body"],
                        "question": json.dumps(x["question"], ensure_ascii=False)
                        if x["question"]
                        else None,
                        "model": model,
                    },
                )
            await s.commit()
        made += len(kept)
    log.info("[hooks] %s: %d cards from %d facts", dt.date.today(), made, len(facts))
    return made

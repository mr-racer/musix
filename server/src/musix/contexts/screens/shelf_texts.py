# ruff: noqa: E501 — the prompt reads as it is sent
"""The words on the shelf's albums. The model only picks ONE checked fact per album and says
it out loud: asked from its own knowledge it was wrong or unsupported in 8 of 14 phrases
while 75–92 % sure of them (2026-12-26). The facts are the player's own one-liners
(`song_vibes`) and samples; charts, awards and private life never reach the prompt.

An answer is taken only when it names the album's number, quotes that album's own fact and
says nothing the fact does not: with plain positions the model skipped an album and shifted
every text after it. An album without a text gets the client's own line."""

from __future__ import annotations

import json
import logging
import re
from collections.abc import Sequence
from dataclasses import dataclass
from typing import Any

from musix.contexts.search.normalize import fold
from musix.errors import Unavailable
from musix.infra.llm import Llm, strip_fences

log = logging.getLogger(__name__)

FACTS_MAX = 6  # per album
LEN_MIN, LEN_MAX = 20, 170
_NO = re.compile(
    r"чарт|топ-|hot 100|сингл|продаж|преми|грэмми|наград|номинац|лучш|хит|недел|радио|суицид"
    r"|травм|болезн|развод|расстава|смерт|умер|погиб|наркот|жен[аеуы]\b|дочер|издани|магазин"
    r"|тираж",
    re.I,
)
# words the owner does not want to read, numbers and periods of time
_BAD = re.compile(
    r"[0-9!—«»\"“”*]|(?<![а-яё])(?:идеальн\w*|вайб\w*|атмосфер\w*|энерги\w*|ждёт своего часа"
    r"|две|два|три|четыре|пять|шесть|семь|восемь|девять|десять|двадцать|тридцать|сорок"
    r"|недел[юяи]|месяц\w*)(?![а-яё])",
    re.I,
)
_LATIN = re.compile(r"[a-z][a-z'’.-]*[a-z]", re.I)

TONE = (
    ("fact: Paper Boats: барабаны записали в пустом бассейне",
     "Барабаны в Paper Boats писали в пустом бассейне. Прислушайся."),
    ("fact: Second Window: вокал записан с первого дубля",
     "В Second Window поют с первого дубля, переписывать не стали."),
    ("fact: Glass Hour: припев придумали по телефону",
     "Припев Glass Hour сочинили по телефону, представь этот звонок."),
    ("fact: Slow Fuse: соло сыграл сосед по студии",
     "Соло в Slow Fuse играет сосед по студии, просто зашёл."),
    ("fact: Low Tide: взят сэмпл из Veld, Salt Road",
     "Узнаешь в Low Tide кусочек Veld? Он там не случайно."),
    ("fact: Kitchen Radio: шум в начале это настоящий чайник",
     "Шум в начале Kitchen Radio это чайник, самый настоящий."),
)  # fmt: skip

_SYSTEM = """You write the short notes on a listener's album shelf in his music player: a few of his own albums, chosen for this moment. Write in Russian, as a friend who digs through his records with him: relaxed, on «ты», a little teasing, never salesy.
SOURCE: every album has checked facts about its songs. Write ONLY what stands there. Add nothing of your own about sound, people, dates or fame, however sure you are.
PICK: for each album the ONE fact that makes a person want to press play: how a sound was made, a strange source, who dropped in, a hidden reference. If no fact is worth it, leave the album out.
HOW: 7-16 words, one or two short sentences a person would say aloud, not the fact's own wording. The artist and the album are printed above, never repeat them. Name the song the fact belongs to. Keep who did what exactly as in the fact. Different constructions and openings.
NAMES of songs and people: exactly as given, in their own script, no quotes, never declined.
NO: numbers, dates, periods of time, exclamation marks, long dashes, «идеально», «вайб», «атмосфера», «энергия», «ждёт своего часа».
TONE (invented songs, do not copy the wording):
{tone}
Return ONLY JSON: {{"notes":[{{"n": album number, "text":"...","fact":"the fact used, copied exactly"}}]}}"""


@dataclass(frozen=True)
class Source:
    """An album and what is known about its songs: «song: fact» lines."""

    artist: str
    title: str
    facts: tuple[str, ...]


def usable(facts: Sequence[tuple[str, str]]) -> tuple[str, ...]:
    """(song, phrase) → the lines the model may see."""
    return tuple(f"{song}: {p}" for song, p in facts if p and not _NO.search(p))[:FACTS_MAX]


def _flat(s: str) -> str:
    return re.sub(r"^(?:fact|факт):\s*", "", " ".join(s.split()), flags=re.I)


def check(text: Any, fact: Any, src: Source) -> str | None:
    """The text when it may be shown: it quotes this album's fact and adds no name of its own."""
    if not isinstance(text, str) or not isinstance(fact, str):
        return None
    text, quoted = " ".join(text.split()), _flat(fact)
    if not LEN_MIN <= len(text) <= LEN_MAX or _BAD.search(text) or len(quoted) < 8:
        return None
    own = next((f for f in src.facts if _flat(f)[:40] == quoted[:40]), None)
    if own is None:
        return None
    known: set[str] = set(fold(f"{own} {src.artist} {src.title}").split())
    if any(w not in known for m in _LATIN.findall(text) for w in fold(m).split()):
        return None  # a name the fact does not have
    return str(text) if text[-1] in ".?…" else f"{text}."


def parse(raw: str, group: Sequence[Source]) -> dict[int, str]:
    """index in the group → its text."""
    body = strip_fences(raw)
    body = body[body.find("{") :]
    try:
        notes = json.loads(body).get("notes")
    except (ValueError, AttributeError):
        return {}
    out: dict[int, str] = {}
    for x in notes if isinstance(notes, list) else []:
        n = x.get("n") if isinstance(x, dict) else None
        if not isinstance(n, int) or not 1 <= n <= len(group) or n - 1 in out:
            continue
        if (ok := check(x.get("text"), x.get("fact"), group[n - 1])) is not None:
            out[n - 1] = ok
    return out


def prompt(group: Sequence[Source], turn: int) -> list[dict[str, str]]:
    tone = [TONE[(turn * 3 + j) % len(TONE)] for j in range(3)]
    system = _SYSTEM.format(tone="\n".join(f"{a}\nphrase: {b}" for a, b in tone))
    user = "Альбомы:\n" + "\n".join(
        f"{i}. {s.artist}, {s.title}\n" + "\n".join(f"   fact: {f}" for f in s.facts)
        for i, s in enumerate(group, 1)
    )
    return [{"role": "system", "content": system}, {"role": "user", "content": user}]


async def write(llm: Llm, sources: Sequence[Source], turn: int = 0) -> dict[int, str]:
    """index in `sources` → its text. Two rounds: the second asks only for what is missing."""
    out: dict[int, str] = {}
    for attempt in range(2):
        left = [i for i, s in enumerate(sources) if s.facts and i not in out]
        if not left:
            break
        group = [sources[i] for i in left]
        try:
            raw = await llm.chat(
                prompt(group, turn + attempt),
                kind="shelf",
                temperature=0.7,
                max_tokens=3000,  # Muse thinks inside this budget
                cache=False,
            )
        except Unavailable:
            log.info("[shelf] no LLM: the client writes the lines")
            break
        out |= {left[j]: t for j, t in parse(raw, group).items()}
    return out

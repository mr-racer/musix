"""The knobs the model may turn for one assistant turn (assistant-personal design §5).

Two kinds, because a wrong value costs very different things:
- knobs that RE-ORDER (`taste`, `moment`, `arc`) — the model's call; a slip there moves a
  track a few places;
- knobs that NARROW (`known`, `pick = source`, `minutes`) — they change which tracks may
  appear at all, so they hold only when the listener's own words say so. The same words
  set them on the fast path, where no model runs.

Everything here is a closed set: whatever the model writes outside it is the default."""

from __future__ import annotations

import re
from dataclasses import dataclass, replace
from typing import Any

from musix.contexts.search.normalize import fold

TASTE = ("off", "light", "strong")
MOMENT = ("auto", "ignore", "follow", "shift")
ARC = ("flat", "rise", "fall", "wave")
KNOWN = ("any", "heard", "new")
PICK = ("taste", "source")


@dataclass(frozen=True)
class Knobs:
    taste: str = "light"
    # auto: the code decides from what is playing — a bridge when the request sounds far
    # from it, else start next to it
    moment: str = "auto"
    arc: str = "flat"
    known: str = "any"
    pick: str = "taste"
    minutes: int | None = None


# what the listener says, folded (ё→е, lower case)
_NEW = re.compile(
    r"\b(?:нов(?:ое|ых|ые|ую|ая|инк\w*)|свеж\w*|незнаком\w*|неизвестн\w*|не слышал\w*"
    r"|ещ[её] не слушал\w*|new|unfamiliar|fresh)\b"
)
_HEARD = re.compile(
    r"\b(?:знаком\w*|из любим\w*|мо[иё]\w* любим\w*|что я люблю|из моего|из моих"
    r"|заслушанн\w*|familiar|my favou?rites?)\b"
)
_SOURCE = re.compile(
    r"\b(?:все песни|все треки|полн\w*|официальн\w*|по порядку|целиком"
    r"|в порядке|full|complete|official|in order)\b"
)
_RISE = re.compile(
    r"\b(?:трениров\w*|пробеж\w*|бег\w*|спортзал\w*|зал[ае]?|разогн\w*|раскач\w*|"
    r"взбодр\w*|workout|gym|running|run)\b"
)
_FALL = re.compile(
    r"\b(?:перед сном|на ночь|засыпа\w*|усну\w*|сна|успоко\w*|расслаб\w*|"
    r"sleep|wind down|bedtime)\b"
)
_SHIFT = re.compile(r"\b(?:смени\w* настроени\w*|сменить вайб|что[- ]то другое|по[- ]другому)\b")
_FOLLOW = re.compile(r"\b(?:в том же духе|ещ[её] такого|ещ[её] такое|продолж\w*|more like this)\b")
_OBJECTIVE = re.compile(
    r"\b(?:хит\w*|популярн\w*|известн\w*|топ\w*|чарт\w*|саундтрек\w*|ost|из фильма|из игры|из сериала"
    r"|продюс\w*|спродюсир\w*|фит\w*|с участием|featuring|hits|popular|chart|soundtrack)\b"
)


def is_objective(message: str) -> bool:
    """Objective/reference list where current playing track should not reorder the result."""
    t = fold(message)
    return bool(_OBJECTIVE.search(t))
_MINUTES = re.compile(r"\bна\s+(\d{1,3})\s*(минут\w*|мин\b|час\w*|ч\b)|\bна\s+(час|полчаса)\b")


def from_words(message: str) -> dict[str, Any]:
    """The knobs the sentence itself sets — what holds without any model."""
    t = fold(message)
    out: dict[str, Any] = {}
    if _NEW.search(t):
        out["known"] = "new"
    elif _HEARD.search(t):
        out["known"] = "heard"
    if _SOURCE.search(t):
        out["pick"] = "source"
    if _RISE.search(t):
        out["arc"] = "rise"
    elif _FALL.search(t):
        out["arc"] = "fall"
    if _SHIFT.search(t):
        out["moment"] = "shift"
    elif _FOLLOW.search(t):
        out["moment"] = "follow"
    m = _MINUTES.search(t)
    if m:
        if m.group(3):
            out["minutes"] = 60 if m.group(3) == "час" else 30
        else:
            n = int(m.group(1))
            out["minutes"] = n * 60 if m.group(2).startswith(("час", "ч")) else n
        out["minutes"] = max(10, min(out["minutes"], 240))
    return out


def resolve(message: str, model: Any = None, *, objective: bool = False) -> Knobs:
    """The turn's knobs: the sentence's own, then the model's re-ordering ones, then the
    model's narrowing ones only where the sentence carries them too."""
    words = from_words(message)
    k = Knobs()
    m = model if isinstance(model, dict) else {}

    def one(key: str, allowed: tuple[str, ...]) -> str | None:
        v = m.get(key)
        return v if isinstance(v, str) and v in allowed else None

    k = replace(
        k,
        taste=one("taste", TASTE) or k.taste,
        arc=words.get("arc") or one("arc", ARC) or k.arc,
        moment=words.get("moment") or one("moment", MOMENT) or k.moment,
    )
    # narrowing: the words decide; the model may only agree
    k = replace(
        k,
        known=words.get("known", "any"),
        pick=words.get("pick", "taste"),
        minutes=words.get("minutes"),
    )
    if k.pick == "source":
        k = replace(k, taste="off", moment="ignore")
    elif (objective or is_objective(message)) and "moment" not in words:
        k = replace(
            k,
            moment="ignore",
            taste="off" if one("taste", TASTE) != "strong" else k.taste,
        )
    return k


def as_dict(k: Knobs) -> dict[str, Any]:
    return {
        "taste": k.taste,
        "moment": k.moment,
        "arc": k.arc,
        "known": k.known,
        "pick": k.pick,
        "minutes": k.minutes,
    }

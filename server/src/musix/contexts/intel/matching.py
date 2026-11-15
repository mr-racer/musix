"""Is a lyrics source's song the same recording as ours? (spec `lyrics-sources-design` §5–6)

A fuzzy search that takes the first hit gave songs another song's lyrics. A candidate is
taken only when the artist and the title agree after normalising (case, «ё», feat., the
edition in brackets) and the length agrees within `DURATION_SLACK_S`; a live, acoustic or
remixed take is never the studio one, whatever its title says."""

from __future__ import annotations

import re
from collections.abc import Iterable

DURATION_SLACK_S = 3.0

_FEAT = re.compile(r"\s+(?:feat\.?|ft\.?|featuring|при уч\.?|при участии)\s+.*$", re.IGNORECASE)
_BRACKETS = re.compile(r"[\(\[\{][^\)\]\}]*[\)\]\}]")
_PUNCT = re.compile(r"[^\w]+", re.UNICODE)
# a take whose words differ from the studio one: kept apart even if the title is the same
_VARIANT = re.compile(
    r"\b(?:live|acoustic|unplugged|remix|rmx|instrumental|karaoke|cover|demo|"
    r"концерт|живьём|живьем|акустика|акустическая|ремикс|инструментал|минус)\b",
    re.IGNORECASE,
)


def norm(s: str | None) -> str:
    """Casefolded words only: brackets, «feat.» tails and punctuation out, «ё» as «е»."""
    s = (s or "").casefold().replace("ё", "е")
    s = _BRACKETS.sub(" ", _FEAT.sub("", s))
    return " ".join(_PUNCT.sub(" ", s).split())


def variant(*parts: str | None) -> bool:
    return any(_VARIANT.search(p or "") for p in parts)


def same_song(
    title: str,
    artist: str,
    duration_s: float | None,
    cand_title: str | None,
    cand_artists: Iterable[str | None],
    cand_duration_s: float | None,
    cand_version: str | None = None,
) -> bool:
    if norm(title) != norm(cand_title) or not norm(title):
        return False
    if variant(title) != variant(cand_title, cand_version):
        return False
    ours = norm(artist)
    if ours not in {norm(a) for a in cand_artists}:
        return False
    if duration_s and cand_duration_s:
        return abs(duration_s - cand_duration_s) <= DURATION_SLACK_S
    return True

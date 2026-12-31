"""One song, one row. The same sample reaches `song_relations` by several roads — Genius
lists it, the facts mention it, one calls it a sample and the other an interpolation, one
writes the title with «(Live at …)» — and each road keeps a row of its own, since the text is
the key. The readers fold them: nothing is lost in the base, and a new road needs no backfill."""

from __future__ import annotations

import re
import unicodedata
from collections.abc import Iterable
from typing import Any

from musix.knowledge.facts_v2.sample_links import norm

# what may follow a title without making it another song: «Main Title» / «Main Title from Scarface»
_VERSION = re.compile(
    r"^(from|live|version|remix|edit|mix|instrumental|acapella|demo|remaster(ed)?|original"
    r"|single|lp|album|theme)\b"
)


def _key(text: str) -> str:
    plain = "".join(c for c in unicodedata.normalize("NFKD", text) if not unicodedata.combining(c))
    return norm(plain) or plain.strip().lower()  # a title in a script `norm` does not know


def _split(text: str) -> tuple[str, str]:
    artist, dash, title = text.partition(" — ")
    return (_key(artist), _key(title)) if dash else ("", _key(text))


def _same(a: Any, b: Any) -> bool:
    if a.target_song_id is not None and a.target_song_id == b.target_song_id:
        return True
    (who, what), (who2, what2) = _split(a.target_text), _split(b.target_text)
    if what == what2:
        # one title under two names (a group and its singer) is one song when one of the two was
        # never checked; a single word («Intro») is too common a title to say so
        return who == who2 or (" " in what and not (a.verified and b.verified))
    short, long = sorted((what, what2), key=len)
    return (
        who == who2
        and bool(short)
        and long.startswith(short + " ")
        and _VERSION.match(long[len(short) + 1 :]) is not None
    )


def _rank(r: Any) -> tuple[bool, bool, bool, bool, int]:
    """The row to show: it plays, it is a known song, it was checked, a sample, said shortly."""
    return (
        r.track_id is None,
        r.target_song_id is None,
        not r.verified,
        r.kind not in ("sample", "sampled_by"),
        len(r.target_text),
    )


def one_each(rows: Iterable[Any]) -> list[Any]:
    """The rows without their twins, each song where its first row stood."""
    groups: list[list[Any]] = []
    for r in rows:
        home = next((g for g in groups if any(_same(r, x) for x in g)), None)
        if home is None:
            groups.append([r])
        else:
            home.append(r)
    return [min(g, key=_rank) for g in groups]

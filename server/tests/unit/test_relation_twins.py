"""One sampled song is one row, whichever roads brought it."""

import uuid
from types import SimpleNamespace as Row
from typing import Any

from musix.contexts.knowledge.twins import one_each

LONG_RED = uuid.uuid4()


def rel(
    text: str, kind: str = "sample", song: Any = None, track: Any = None, ok: Any = None
) -> Row:
    return Row(target_text=text, kind=kind, target_song_id=song, track_id=track, verified=ok)


def shown(*rows: Row) -> list[str]:
    return [r.target_text for r in one_each(rows)]


def test_a_song_told_twice_is_shown_once() -> None:
    a = rel("Mountain — Long Red (Live)", "interpolation", LONG_RED)
    b = rel("Leslie West — Long Red", song=LONG_RED, ok=True)
    assert shown(a, b) == ["Leslie West — Long Red"]  # one known song, whatever it is called
    assert shown(
        rel("Mountain — Long Red"), rel("Mountain — Long Red (Live at Woodstock, 1969)")
    ) == ["Mountain — Long Red"]
    assert shown(
        rel("Giorgio Moroder — Main Title from Scarface"), rel("Giorgio Moroder — Main Title")
    ) == ["Giorgio Moroder — Main Title"]
    assert shown(
        rel("KRS-One — 9mm Goes Bang"), rel("Boogie Down Productions — 9mm Goes Bang", ok=True)
    ) == ["Boogie Down Productions — 9mm Goes Bang"]
    assert shown(rel("Beyoncé — Halo"), rel("Beyonce — Halo")) == ["Beyoncé — Halo"]


def test_the_row_that_plays_is_kept() -> None:
    track = uuid.uuid4()
    got = one_each([rel("A — One Song", ok=True), rel("A — One Song (Live)", track=track)])
    assert [r.track_id for r in got] == [track]


def test_different_songs_stay_apart() -> None:
    texts = [
        "James Brown — Get Up",
        "James Brown — Get Up Get Into It Get Involved",
        "Mobb Deep — Intro",
        "Nas — Intro",
        "久石譲 — 風",
        "久石譲 — 海",
    ]
    assert shown(*map(rel, texts)) == texts
    both = [rel("The Shadows — Apache Beat", ok=True), rel("Bongo Band — Apache Beat", ok=True)]
    assert len(one_each(both)) == 2

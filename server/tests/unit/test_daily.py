"""The game of the day: where ten seconds start, and what counts as a row of days."""

from __future__ import annotations

import datetime as dt
import gzip
from random import Random

import numpy as np

from musix.contexts.quiz import clip
from musix.contexts.quiz.daily import streaks

DUR = 200.0
PARTS = [
    {"kind": "intro", "start": 0, "end": 12},
    {"kind": "verse", "start": 12, "end": 50},
    {"kind": "chorus", "start": 50, "end": 80},
    {"kind": "verse", "start": 80, "end": 120},
    {"kind": "chorus", "start": 120, "end": 150},
    {"kind": "outro", "start": 150, "end": 200},
]


def _frames(quiet: tuple[float, float] | None = None) -> bytes:
    """Nine parts at −20 dB, ten times a second; silence in [quiet]."""
    a = np.zeros((int(DUR * 10), 9, 2), np.int8)
    a[:, :, 0] = -40  # half decibels
    if quiet:
        a[int(quiet[0] * 10) : int(quiet[1] * 10), :, 0] = -120
    return gzip.compress(a.tobytes())


def _song(**kw: object) -> clip.Song:
    base: dict[str, object] = {
        "title": "Paper Moon (feat. Someone)", "duration": DUR, "sections": PARTS,
        "downbeats": [2.0 * i for i in range(100)], "frames": _frames(),
        "lrc": "[00:14.00] first words\n[00:52.00] oh paper moon\n[00:58.00] and again",
    }  # fmt: skip
    return clip.Song(**(base | kw))  # type: ignore[arg-type]


def _part(at: float | None) -> str:
    assert at is not None
    return str(next(p["kind"] for p in PARTS if p["start"] <= at + 1 < p["end"]))  # type: ignore[operator]


def test_easy_is_a_chorus_and_hard_is_not() -> None:
    for seed in range(8):
        easy, hard = (clip.place(_song(), x, Random(seed)) for x in ("easy", "hard"))
        assert _part(easy) == "chorus"
        assert _part(hard) == "verse"


def test_it_starts_on_a_downbeat_and_never_sings_the_title() -> None:
    for seed in range(8):
        for level in clip.FIT:
            at = clip.place(_song(), level, Random(seed))
            assert at is not None
            assert at % 2 == 0
            assert not 52 - clip.LENGTH < at < 58  # «paper moon» is sung from 52 to 58


def test_a_hole_is_walked_around_and_a_silent_song_is_not_asked() -> None:
    for seed in range(8):
        at = clip.place(_song(frames=_frames((60, 78))), "easy", Random(seed))
        assert at is not None
        assert not 50 < at < 78
    assert clip.place(_song(frames=None), "easy", Random(1)) is None
    assert clip.place(_song(duration=40.0), "easy", Random(1)) is None


def test_the_same_dice_give_the_same_second() -> None:
    assert clip.place(_song(), "medium", Random(3)) == clip.place(_song(), "medium", Random(3))


def test_a_row_of_days_waits_for_today() -> None:
    d = dt.date(2026, 12, 30)
    back = [d - dt.timedelta(days=i) for i in range(5)]
    assert streaks([], d) == (0, 0)
    assert streaks(back, d) == (5, 5)
    assert streaks(back[1:], d) == (4, 4)  # not played yet today: the row still stands
    assert streaks(back[2:], d) == (0, 3)  # a whole day missed: it does not
    assert streaks([back[0], *back[2:]], d) == (1, 3)

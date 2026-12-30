"""The assistant's page: its words, its ready requests and the nightly cards, without a base."""

from __future__ import annotations

import datetime as dt
import uuid
from types import SimpleNamespace

import pytest

from musix.contexts.assistant import front as F
from musix.contexts.assistant import hooks as H
from musix.contexts.assistant import ready as R
from musix.contexts.assistant import words as W


def _known(**counts: int) -> F.Known:
    artists = [
        SimpleNamespace(
            id=uuid.uuid4(), name=f"Artist {i}", fulls=40 - i, untouched=30, rare=20, songs=60,
            image_id=f"i{i}", cover_id=None, heard=20,
        )
        for i in range(12)
    ]  # fmt: skip
    base = dict.fromkeys(R.RULES, 100) | {"measured": 5000}
    return F.Known(artists, {}, {}, base | counts, {}, 8, [])


def test_every_request_has_a_rule_and_words_for_everything_it_shows() -> None:
    assert set(W.REQUESTS) == set(R.RULES)
    for key, r in W.REQUESTS.items():
        assert len(r.names) >= 2, key
        assert all((r.lines, r.about, r.first)), key
        assert "—" not in "".join((*r.names, *r.lines, *r.about, r.first)), key


@pytest.mark.parametrize(
    "key",
    ["", "nope", "like", "like:x", "month:13", "month:0", "habit:noon", "calm:1", "between:1:2"],
)
def test_a_made_up_key_is_refused(key: str) -> None:
    assert R.parse(key) is None


def test_a_key_holds_its_arguments() -> None:
    a, b = uuid.uuid4(), uuid.uuid4()
    assert R.parse(f"between:{a}:{b}") == ("between", [str(a), str(b)])
    assert R.parse("month:8") == ("month", ["8"])


def test_a_month_is_the_last_one_that_is_over_by_the_listeners_clock() -> None:
    # 1 January, 01:30 in Moscow is still December in UTC: «декабрь» is the one just over
    now = dt.datetime(2026, 12, 31, 22, 30, tzinfo=dt.UTC)
    since, until = R.month_range(12, now, 180)
    assert since == dt.datetime(2026, 11, 30, 21, tzinfo=dt.UTC)
    assert until == dt.datetime(2026, 12, 31, 21, tzinfo=dt.UTC)
    assert R.month_range(8, now, 180)[0].year == 2026


def test_every_hour_has_a_part_of_the_day() -> None:
    assert [R.part_of(h) for h in (0, 4, 5, 10, 11, 16, 17, 22, 23)] == [
        "night", "night", "morning", "morning", "day", "day", "evening", "evening", "night",
    ]  # fmt: skip


@pytest.mark.parametrize("sky", ["", "clear", "rain", "snow"])
@pytest.mark.parametrize("part", list(W.PARTS))
def test_a_deal_is_four_and_nothing_comes_twice(part: str, sky: str) -> None:
    for n in range(14):
        got = F.deals(_known(), part, n % 7, sky, n)
        flat = [k for four in got for k in four]
        assert all(len(four) == 4 for four in got)
        assert len(flat) == len(set(flat))
        assert all(R.parse(k) for k in flat), flat
        if part == "night":  # nothing loud is offered to the one who does not sleep
            assert not {"guitar", "sing", "morning"} & set(flat)


def test_a_thin_library_still_fills_the_first_four() -> None:
    k = _known(
        **(dict.fromkeys(R.RULES, 0) | {"measured": 0, "never": 40, "forgot": 20, "guitar": 30})
    )
    got = F.deals(k, "evening", 2, "snow", 5)
    assert len(got[0]) >= 3
    assert "snow" not in got[0]  # no measured sound: nothing to choose «холодное» by


def test_a_cyrillic_artist_is_never_declined() -> None:
    v = W.Vars(a="Земфира", b="Сплин")
    for n in range(24):
        for key in ("like", "between", "untouched", "rare"):
            for text in (W.name_of(key, v, n), W.line_of(key, v, n), W.about_of(key, v, n)):
                for word in ("у Земфира", "с Земфира", "в духе Земфира", "как у Земфира"):
                    assert word not in text.lower().replace("земфира", "Земфира"), text


def test_the_same_day_reads_the_same_and_another_day_differently() -> None:
    v = W.Vars(month=8)
    assert W.name_of("month", v, 3) == W.name_of("month", v, 3)
    assert len({W.name_of("month", v, n) for n in range(12)}) >= 3


# ── the nightly cards ─────────────────────────────────────────────────────

FACT = H.Fact(
    7, "song", "Барабанный луп взят без изменений из библиотеки GarageBand: Vintage Funk Kit 03.",
    "Rihanna", "Umbrella (ft. JAY-Z)",
)  # fmt: skip
GOOD = {
    "n": 1,
    "headline": "Барабаны из GarageBand",
    "body": "Для «Umbrella» взяли готовый луп Vintage Funk Kit 03 и ничего в нём не меняли.",
    "answer": "song",
    "question": "В какой песне звучит готовый барабанный луп из GarageBand?",
}


def test_a_card_that_quotes_its_fact_is_kept_with_its_question() -> None:
    got = H.check(GOOD, [FACT])
    assert got is not None
    assert got[1]["question"]["answer"] == "song"
    assert got[1]["question"]["same_artist"] is False


@pytest.mark.parametrize(
    "bad",
    [
        {
            "body": "Для «Umbrella» взяли луп Kanye West и ничего в нём не меняли, вот так."
        },  # a name
        {"body": "Для «Umbrella» в 2007 взяли готовый луп и ничего в нём не меняли."},  # a year
        {"headline": "Легендарный луп"},
        {"headline": "Песня из фильма"},
        {"n": 5},
        {"n": "1"},
    ],
)
def test_a_card_with_anything_of_its_own_is_not(bad: dict[str, object]) -> None:
    assert H.check(GOOD | bad, [FACT]) is None


@pytest.mark.parametrize(
    "ask",
    [
        "В какой песне Umbrella звучит луп из GarageBand?",  # names itself
        "Звучит ли луп из GarageBand",
        "В какой песне звучит луп? А кто её поёт?",
    ],
)
def test_a_bad_question_costs_only_the_question(ask: str) -> None:
    got = H.check(GOOD | {"question": ask}, [FACT])
    assert got is not None
    assert got[1]["question"] is None

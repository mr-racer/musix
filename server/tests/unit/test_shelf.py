"""«Полка» of the library: what goes on it, when it is due, the window, and the words."""

import datetime as dt
import json
import uuid

import numpy as np

from musix.contexts.screens import shelf
from musix.contexts.screens import shelf_pick as P
from musix.contexts.screens import shelf_texts as X

NOW = dt.datetime(2026, 12, 26, 16, 0, tzinfo=dt.UTC)


def vec(deg: float) -> np.ndarray:
    a = np.deg2rad(deg)
    return np.array([np.cos(a), np.sin(a), 0.0], np.float32)


def album(
    name: str, deg: float, plays: int = 0, days: float | None = None, songs: int = 5, heard: int = 5
) -> P.Album:
    """`plays` go to the first song, one more to each other heard one."""
    each = [0] * songs
    if plays:
        each = [plays if i == 0 else 1 if i < heard else 0 for i in range(songs)]
    return P.Album(
        id=uuid.uuid5(uuid.NAMESPACE_DNS, name),
        artist=name,
        songs=[
            P.Song(uuid.uuid4(), f"{name}{i}", n, vec(deg + i * 0.1)) for i, n in enumerate(each)
        ],
        last=NOW - dt.timedelta(days=days) if days is not None else None,
    )


def far(n: int) -> list[P.Album]:
    return [album(f"far{i}", 90 + i, plays=1, days=100, heard=5) for i in range(n)]


def library() -> list[P.Album]:
    return P.eligible(
        [
            album("hit", 1, plays=20, days=10),
            album("left", 2, plays=20, days=60),
            album("never", 3),
            album("part", 4, plays=2, days=20, heard=2),
            album("turn", 80, plays=9, days=20),
            *far(20),
        ]
    )


def roles(picks: list[P.Pick]) -> dict[str, str]:
    return {p.role: p.album.artist for p in picks}


def test_every_role_gets_the_nearest_album_that_fits_it() -> None:
    got = P.pick(library(), vec(0), NOW, set(), turn=vec(80))
    assert roles(got) == {k: k for k in ("hit", "left", "never", "part", "turn")}
    assert len(got) == P.SIZE
    by = {p.role: p for p in got}
    assert by["hit"].song is not None
    assert by["hit"].song.title == "hit0"  # the most played
    assert by["part"].song is not None
    assert by["part"].song.plays == 0  # a song not heard yet


def test_what_was_just_played_or_just_shown_does_not_come_back() -> None:
    lib = library()
    hit = next(a for a in lib if a.artist == "hit")
    assert hit.id not in {p.album.id for p in P.pick(lib, vec(0), NOW, {hit.id})}
    fresh = P.eligible([album("hit", 1, plays=20, days=1), *far(8)])
    assert "hit" not in roles(P.pick(fresh, vec(0), NOW, set())).values()


def test_one_album_per_artist_and_singles_stay_out() -> None:
    twin = album("hit", 1.5, plays=30, days=60)
    twin.id = uuid.uuid4()
    lib = P.eligible([album("hit", 1, plays=20, days=10), twin, album("ep", 0, songs=2), *far(9)])
    got = [p.album.artist for p in P.pick(lib, vec(0), NOW, set())]
    assert got.count("hit") == 1
    assert "ep" not in got


def test_the_vibe_is_the_one_the_last_hours_sound_like() -> None:
    vibes = [vec(0), vec(60), vec(120)]
    heard = [(NOW - dt.timedelta(minutes=5 * i), vec(58)) for i in range(4)]
    assert P.choose_vibe(vibes, P.now_vibe(heard, NOW)) == 1
    assert P.choose_vibe(vibes, P.now_vibe(heard[:2], NOW)) == 0  # two songs say nothing
    assert P.now_vibe([(NOW - dt.timedelta(hours=9), vec(1))] * 5, NOW) is None
    assert [P.choose_vibe(vibes, None, i) for i in (0, 1, 2)] == [1, 2, 0]  # turned over


def test_when_a_shelf_is_due() -> None:
    h = dt.timedelta(hours=1)
    a, b = vec(0), vec(60)
    assert P.due(None, None, NOW, 19, NOW, None)
    assert not P.due(None, None, NOW, 19, None, None)  # an account nobody listens on
    assert not P.due(NOW - 9 * h, a, NOW, 19, NOW - 100 * h, None)
    assert not P.due(NOW - 5 * h, a, NOW, 19, NOW, a)
    assert P.due(NOW - 6 * h, a, NOW, 19, NOW, a)
    assert not P.due(NOW - 6 * h, a, NOW, 3, NOW, a)  # not at night
    assert P.due(NOW - 3 * h, a, NOW, 19, NOW, b)  # another mood
    assert not P.due(NOW - h, a, NOW, 19, NOW, b)  # but not every hour


def test_the_next_shelf_never_comes_at_night() -> None:
    made = dt.datetime(2026, 12, 26, 9, 0, tzinfo=dt.UTC)
    assert shelf.next_at(made, 180) == made + dt.timedelta(hours=6)
    late = dt.datetime(2026, 12, 26, 19, 30, tzinfo=dt.UTC)  # 22:30 there
    assert shelf.next_at(late, 180) == dt.datetime(2026, 12, 27, 4, 0, tzinfo=dt.UTC)


def test_the_sky_counts_only_when_it_held_all_day() -> None:
    def day(kind: str, n: int) -> list[tuple[int, str]]:
        return [(h, kind if 8 <= h < 8 + n else "cloudy") for h in range(24)]

    assert P.steady(day("rain", 8), "rain") == "rain"
    assert P.steady(day("rain", 7), "rain") is None
    assert P.steady(day("rain", 9), "cloudy") is None  # it is over
    assert P.steady(day("clear", 9), "clear") is None
    assert P.steady(day("clear", 10), "clear") == "clear"
    assert P.steady([(h, "rain") for h in range(8)], "rain") is None  # a night's rain
    assert P.steady([], "") is None


def _scores(lib: list[P.Album], good: str) -> dict[uuid.UUID, float]:
    return {
        s.id: (5.0 if a.artist == good else 1.0 if a.artist.startswith("far") else 0.0) + i * 0.1
        for a in lib
        for i, s in enumerate(a.songs)
    }


def test_the_sky_takes_one_place_or_marks_an_album_already_there() -> None:
    lib = P.eligible([*library(), album("rainy", 6, plays=3, days=200)])
    picks = P.pick(lib, vec(0), NOW, set(), turn=vec(80))
    own = P.for_sky(picks, lib, vec(0), _scores(lib, "left"), NOW, set())
    assert own is not None
    assert (own.album.artist, own.swapped) == ("left", False)
    assert own.song.title == "left4"
    new = P.for_sky(picks, lib, vec(0), _scores(lib, "rainy"), NOW, set())
    assert new is not None
    assert (new.album.artist, new.swapped, new.index) == ("rainy", True, P.SKY_PLACE)
    # an album that suits the rain but not the vibe stays on the wall
    gone = [a for a in lib if a.artist != "rainy"]
    only = {k: v for k, v in _scores(gone, "far15").items()}
    got = P.for_sky(picks, gone, vec(0), only, NOW, set())
    assert got is None or got.album.artist != "far15"


def test_the_axis_reads_the_prompts_against_the_library() -> None:
    lib = P.eligible([album("calm", 0), album("loud", 90)])
    prompts = np.stack([vec(0)] * 3 + [vec(90)] * 2 + [vec(45)] * 5)
    s = P.sky_scores(lib, prompts, "rain")
    calm, loud = ([s[x.id] for x in a.songs] for a in lib)
    assert min(calm) > max(loud)


SRC = X.Source(
    "Radiohead", "OK Computer", ("Airbag: ударные собрали из трёх секунд игры Phil Selway",)
)
OTHER = X.Source("Air", "Moon Safari", ("La femme d'argent: записана в замке под Paris",))


def test_a_text_is_taken_only_with_its_own_albums_fact() -> None:
    ok = "Барабаны в Airbag склеили из крошечного куска, а играл Phil Selway"
    fact = "fact: " + SRC.facts[0]
    assert X.check(ok, fact, SRC) == ok + "."
    assert X.check(ok, fact, OTHER) is None  # another album's fact
    assert X.check("Барабаны в Airbag играл сам Ringo Starr, представь себе.", fact, SRC) is None
    assert X.check("Барабаны в Airbag собрали из 3 секунд записи.", fact, SRC) is None
    assert X.check("Барабаны в Airbag собрали, идеально на вечер.", fact, SRC) is None
    assert X.check(None, fact, SRC) is None


def test_the_answer_goes_by_numbers_not_by_places() -> None:
    raw = "```json\n" + json.dumps(
        {"notes": [
            {"n": 2, "text": "La femme d'argent писали в настоящем замке под Paris.",
             "fact": OTHER.facts[0]},
            {"n": 7, "text": "Мимо.", "fact": "x"},
        ]}, ensure_ascii=False) + "\n```"  # fmt: skip
    got = X.parse(raw, [SRC, OTHER])
    assert list(got) == [1]
    assert X.parse("не JSON", [SRC]) == {}
    assert X.parse("[1]", [SRC]) == {}


def test_charts_and_private_life_never_reach_the_prompt() -> None:
    lines = X.usable(
        [
            ("A", "Попала в чарты Британии"),
            ("B", "Посвящена жене певца"),
            ("C", "Соло на терменвоксе"),
        ]
    )
    assert lines == ("C: Соло на терменвоксе",)


class _Llm:
    def __init__(self, *answers: str) -> None:
        self.answers, self.asked = list(answers), []

    async def chat(self, messages, **kw) -> str:  # type: ignore[no-untyped-def]
        self.asked.append(messages[1]["content"])
        return self.answers.pop(0)


async def test_the_second_round_asks_only_for_what_is_missing() -> None:
    def note(n: int, text: str, s: X.Source) -> str:
        return json.dumps({"notes": [{"n": n, "text": text, "fact": s.facts[0]}]})

    llm = _Llm(
        note(2, "La femme d'argent писали в настоящем замке.", OTHER),
        note(1, "Барабаны в Airbag склеены из крошечного куска.", SRC),
    )
    nothing = X.Source("X", "Y", ())
    got = await X.write(llm, [SRC, OTHER, nothing])  # type: ignore[arg-type]
    assert sorted(got) == [0, 1]
    assert "Moon Safari" not in llm.asked[1]
    assert "Y" not in llm.asked[0]

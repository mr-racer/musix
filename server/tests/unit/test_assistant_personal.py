"""The assistant's assembler and knobs (assistant-personal design §4, §5, §7)."""

import numpy as np

from musix.contexts.assistant import knobs as K
from musix.contexts.assistant.assemble import (
    Cand,
    Listener,
    TrackStat,
    arc_order,
    assemble,
    pick,
)
from musix.contexts.assistant.knobs import Knobs
from musix.recsys.soundspace import DRIVE, Space

D = 34


def _space(points: dict[str, np.ndarray], *, cliff: float = 3.0, careful: float = 1.5) -> Space:
    ids = list(points)
    Z = np.stack([points[t] for t in ids]).astype(np.float32)
    n = len(ids)
    return Space(
        ids,
        Z,
        np.zeros(n, np.int16),
        np.full(n, np.nan, np.float32),
        np.zeros(n, np.float32),
        np.zeros((1, D), np.float32),
        cliff,
        careful,
        np.ones(1, np.float32),
    )


def _at(x: float) -> np.ndarray:
    """A track whose whole sound sits at `x` on one axis — its drive included."""
    z = np.zeros(D, np.float32)
    z[0] = x
    z[list(DRIVE)] = x
    return z


def _pool(n: int) -> list[Cand]:
    return [
        Cand(f"t{i}", i, song_id=f"s{i}", artist_id=f"a{i}", album_id=f"al{i}") for i in range(n)
    ]


# ------------------------------------------------------------------ what never comes back


def test_recent_water_and_skips_are_dropped() -> None:
    pool = _pool(6)
    L = Listener(
        recent_tracks=frozenset({"t0"}),
        recent_songs=frozenset({"s1"}),  # another version of a song heard this week
        water=frozenset({"t2"}),
        stats={"t3": TrackStat(listens=3, fulls=0, quick_skips=3)},
    )
    a = assemble(pool, L, Knobs(), 6)
    assert a.track_ids == ["t4", "t5"]
    assert a.dropped == {"recent": 2, "water": 1, "skipped": 1}


def test_recent_is_not_refilled_when_the_pool_runs_short() -> None:
    pool = _pool(4)
    L = Listener(recent_tracks=frozenset({"t0", "t1", "t2"}))
    assert assemble(pool, L, Knobs(), 4).track_ids == ["t3"]


def test_a_fire_track_skipped_twice_stays() -> None:
    L = Listener(fire=frozenset({"t0"}), stats={"t0": TrackStat(5, 1, 3)})
    assert "t0" in assemble(_pool(2), L, Knobs(), 2).track_ids


def test_known_narrows_by_history() -> None:
    L = Listener(stats={"t0": TrackStat(4, 4, 0), "t1": TrackStat(1, 1, 0)})
    assert assemble(_pool(4), L, Knobs(known="heard"), 4).track_ids == ["t0", "t1"]
    assert assemble(_pool(4), L, Knobs(known="new"), 4).track_ids == ["t2", "t3"]


# ------------------------------------------------------------------ taste


def test_without_history_the_branch_order_holds() -> None:
    L = Listener(listens_seen=10, fire=frozenset({"t5"}))
    L.space = _space({f"t{i}": _at(i) for i in range(6)})
    assert assemble(_pool(6), L, Knobs(taste="strong"), 6).track_ids[0] == "t0"


def test_fire_pulls_its_neighbours_up() -> None:
    pts = {f"t{i}": _at(0.0) for i in range(5)} | {"t5": _at(9.0), "f": _at(9.0)}
    L = Listener(listens_seen=1000, fire=frozenset({"f"}), space=_space(pts, cliff=99))
    a = assemble(_pool(6), L, Knobs(taste="strong", moment="ignore"), 3)
    assert a.track_ids[0] == "t5"  # last in relevance, next to «огонь»
    assert "fire_near" in a.reasons["t5"]


def test_water_pushes_its_neighbours_down() -> None:
    pts = {f"t{i}": _at(0.0) for i in range(10)} | {"t0": _at(5.0), "w": _at(5.0)}
    L = Listener(listens_seen=1000, water=frozenset({"w"}), space=_space(pts, cliff=99))
    a = assemble(_pool(10), L, Knobs(taste="off", moment="ignore"), 10)
    assert a.track_ids.index("t0") >= 3  # first by relevance, sounds like «вода»


def test_taste_off_keeps_relevance() -> None:
    pts = {f"t{i}": _at(0.0) for i in range(4)} | {"f": _at(0.0)}
    L = Listener(listens_seen=1000, fire=frozenset({"t3"}), space=_space(pts, cliff=99))
    a = assemble(_pool(4), L, Knobs(taste="off", moment="ignore"), 4)
    assert a.track_ids == ["t0", "t1", "t2", "t3"]


# ------------------------------------------------------------------ picking and order


def test_two_per_artist_unless_the_pool_runs_out() -> None:
    pool = [Cand(f"t{i}", i, artist_id="x" if i < 4 else f"y{i}") for i in range(6)]
    got = [c.track_id for c in pick(pool, 4, caps=True)]
    assert got == ["t0", "t1", "t4", "t5"]
    got = [c.track_id for c in pick(pool, 5, caps=True)]
    assert got == ["t0", "t1", "t4", "t5", "t2"]


def test_minutes_fill_by_duration() -> None:
    pool = [Cand(f"t{i}", i, duration_s=600.0) for i in range(10)]
    assert len(pick(pool, 99, caps=False, minutes=30)) == 3


def test_arc_rise_and_fall_follow_drive() -> None:
    pts = {"a": _at(2.0), "b": _at(-1.0), "c": _at(0.5)}
    L = Listener(space=_space(pts))
    items = [Cand(t, i) for i, t in enumerate(pts)]
    assert [c.track_id for c in arc_order(items, "rise", L)] == ["b", "c", "a"]
    assert [c.track_id for c in arc_order(items, "fall", L)] == ["a", "c", "b"]


def test_source_order_is_kept() -> None:
    pts = {f"t{i}": _at(0.0) for i in range(5)}
    L = Listener(listens_seen=1000, fire=frozenset({"t4"}), space=_space(pts))
    a = assemble(_pool(5), L, Knobs(pick="source", taste="off"), 5)
    assert a.track_ids == ["t0", "t1", "t2", "t3", "t4"]


# ------------------------------------------------------------------ the bridge


def _bridge_case() -> Listener:
    # the session sits at 10 (driven rap); the request («спокойное») at 0; the pool has
    # calm tracks and a few on the way. `_at` moves 7 axes, so a step of 2 is 2·√7 ≈ 5.3
    pts = {f"c{i}": _at(0.0 + 0.1 * i) for i in range(10)}
    pts |= {"m8": _at(8.0), "m6": _at(6.0), "m4": _at(4.0), "m2": _at(2.0)}
    pts |= {"s1": _at(10.0), "s2": _at(10.0)}
    space = _space(pts, cliff=5.5, careful=4.0)
    return Listener(listens_seen=1000, space=space, session=("s1", "s2"))


def test_shift_walks_from_the_session_to_the_request() -> None:
    L = _bridge_case()
    calm = [Cand(f"c{i}", i) for i in range(10)]
    way = [Cand(t, 10 + n) for n, t in enumerate(["m2", "m4", "m6", "m8"])]
    a = assemble(calm + way, L, Knobs(moment="shift", taste="off"), 12)
    assert 2 <= a.bridge <= 4
    lead = a.track_ids[: a.bridge]
    drives = [float(L.space.Z[L.space.index[t]][0]) for t in lead]
    assert drives == sorted(drives, reverse=True)  # each step closer to the request
    assert lead[0] in ("m8", "m6")
    assert len(a.track_ids) == 12
    assert all("bridge" in a.reasons[t] for t in lead)


def test_no_bridge_when_the_request_already_sounds_like_the_session() -> None:
    L = _bridge_case()
    L.session = ("c0", "c1")
    a = assemble([Cand(f"c{i}", i) for i in range(10)], L, Knobs(moment="auto", taste="off"), 6)
    assert a.bridge == 0
    assert a.moment == "follow"


def test_bridge_never_jumps_past_the_cliff() -> None:
    L = _bridge_case()
    calm = [Cand(f"c{i}", i) for i in range(10)]  # nothing on the way: no forced bridge
    a = assemble(calm, L, Knobs(moment="shift", taste="off"), 6)
    assert a.bridge == 0


def test_no_session_no_moment() -> None:
    L = _bridge_case()
    L.session = ()
    a = assemble([Cand(f"c{i}", i) for i in range(10)], L, Knobs(moment="shift"), 6)
    assert a.bridge == 0
    assert a.moment == "ignore"


# ------------------------------------------------------------------ knobs


def test_narrowing_knobs_need_the_words() -> None:
    k = K.resolve("спокойные песни", {"known": "new", "pick": "source", "taste": "strong"})
    assert (k.known, k.pick, k.taste) == ("any", "taste", "strong")
    assert K.resolve("что-нибудь новое и спокойное").known == "new"
    assert K.resolve("из моих любимых, но бодрое").known == "heard"
    assert K.resolve("незнакомое спокойное").known == "new"


def test_reordering_knobs_come_from_words_or_the_model() -> None:
    assert K.resolve("музыка для тренировки").arc == "rise"
    assert K.resolve("что-то перед сном").arc == "fall"
    assert K.resolve("спокойное", {"arc": "wave", "moment": "follow"}).arc == "wave"
    assert K.resolve("спокойное", {"arc": "zigzag", "taste": 3}).arc == "flat"
    assert K.resolve("смени настроение на спокойное").moment == "shift"


def test_source_and_minutes() -> None:
    k = K.resolve("все песни из GTA 4 по порядку")
    assert k.pick == "source"
    assert k.taste == "off"
    assert K.resolve("плейлист на час").minutes == 60
    assert K.resolve("собери на 40 минут").minutes == 40
    assert K.resolve("на весь вечер спокойное").pick == "taste"


# ------------------------------------------------------------------ skits, open playlists


def test_skits_are_dropped_but_not_from_a_tracklist() -> None:
    pool = [Cand("t0", 0, short=True), Cand("t1", 1)]
    assert assemble(pool, Listener(), Knobs(), 2).track_ids == ["t1"]
    assert assemble(pool, Listener(), Knobs(pick="source"), 2).track_ids == ["t0", "t1"]


def _plan(**f):
    from types import SimpleNamespace

    base = dict(artist=None, work=None, era=None, song=None, sound=(), style=None)
    return SimpleNamespace(filters=SimpleNamespace(**(base | f)))


def test_open_playlist_needs_an_occasion_and_nothing_to_search() -> None:
    from musix.contexts.assistant.listener import is_open

    assert is_open("плейлист на час для дороги", _plan())
    assert is_open("собери мне что-нибудь на вечер", _plan())
    assert not is_open("хиты на вечер", _plan())  # fame: the web knows hits
    assert not is_open("песни из гта на вечер", _plan(work="Grand Theft Auto"))
    assert not is_open("песни про любовь", _plan())  # a topic, not an occasion

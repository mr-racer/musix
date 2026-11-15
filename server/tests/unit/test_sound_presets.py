"""Honest sound presets, «Живой звук», the sound taste and supply-aware shares
(sound-presets design §3–5)."""

import uuid
from types import SimpleNamespace

import numpy as np
import pytest

from musix.contexts.stream import regions
from musix.recsys import policy, soundspace, taste
from musix.recsys.policy import Ctx, Item
from musix.recsys.soundspace import CALM, ENERGETIC, LIVE, Snd

RNG = np.random.default_rng(0)
D = 34


def _z(drive: float, n: int = 1) -> np.ndarray:
    z = np.zeros((n, D), np.float32)
    z[:, list(soundspace.DRIVE)] = drive
    return z


def test_calm_needs_low_energy_and_low_drive() -> None:
    # four tracks × 25: soft & still, soft but driven (the rap case), loud & driven, loud & still
    Z = np.vstack([_z(-1, 25), _z(2, 25), _z(1, 25), _z(-2, 25)])
    energy = [0.1] * 25 + [0.1] * 25 + [0.95] * 25 + [0.9] * 25
    energy = [e + i * 1e-4 for i, e in enumerate(energy)]
    m = soundspace.moods(Z, energy, [None] * 100, [[]] * 100, [None] * 100)
    assert (m[:25] & CALM).all()
    assert not (m[25:50] & CALM).any()  # soft timbre, driven: not «Спокойное»
    assert (m[50:75] & ENERGETIC).all()
    assert not (m[75:] & ENERGETIC).any()  # loud but still: not «Бодрое»
    assert not (m & LIVE).any()  # no acousticness known: no live bit


def test_live_is_played_not_programmed() -> None:
    traits = [
        ["drums_live", "guitar"],  # a band
        ["guitar", "piano"],  # no drums, played
        ["drums_live", "synth_bass"],  # programmed bass
        ["guitar"],  # drum machine (drums="machine")
        [],  # no drums, nothing played
    ]
    drums: list[str | None] = ["live", None, "live", "machine", None]
    # + ten synthetic tracks, so the five above are the library's most acoustic third
    m = soundspace.moods(
        np.zeros((15, D), np.float32),
        [0.5] * 15,
        [0.9 + i / 100 for i in range(5)] + [i / 100 for i in range(10)],
        traits + [["synth_bass"]] * 10,
        drums + ["machine"] * 10,
    )
    assert [bool(x & LIVE) for x in m[:5]] == [True, True, False, False, False]
    low = soundspace.moods(
        np.zeros((2, D), np.float32), [0.5] * 2, [0.0, 1.0], traits[:2], drums[:2]
    )
    assert not low[0] & LIVE  # the least acoustic of the library: CLAP disagrees
    assert low[1] & LIVE


def _item(i: int, mood: int, energy: float | None = 0.5, snd: bool = True) -> Item:
    s = Snd(np.zeros(2, np.float32), 0, 0.5, 120.0, mood) if snd else None
    return Item(f"t{i}", f"A{i}", "Rock", energy, frozenset({"familiar"}), 1.0 - i / 100, snd=s)


def _ctx(**kw: object) -> Ctx:
    base: dict[str, object] = {
        "shares": {"familiar": 1.0},
        "recent": [],
        "pool_log": [],
        "excluded": set(),
    }
    return Ctx(**{**base, **kw})  # type: ignore[arg-type]


def test_the_band_reads_the_mood_bit_and_falls_back_to_energy() -> None:
    items = [_item(i, ENERGETIC) for i in range(3)] + [_item(i, CALM) for i in range(3, 9)]
    items.append(_item(9, 0, energy=0.1, snd=False))  # no profile: by energy
    c = _ctx(sound="low", moods=True, energy_p40=0.3, energy_p60=0.7)
    got = policy.pick(items, c, RNG)
    assert got is not None
    assert items[got.index].track == "t3"  # the best-scored calm one, not t0
    ok = policy._band(items, np.ones(len(items), bool), c)
    assert ok.tolist() == [False] * 3 + [True] * 7
    live = policy._band(items, np.ones(len(items), bool), _ctx(sound="live", moods=True))
    assert live.all()  # nobody live: fewer than 5 → the band is relaxed
    quiet = [_item(i, ENERGETIC, energy=0.1) for i in range(6)] + [_item(6, CALM, energy=0.9)]
    old = policy._band(quiet, np.ones(7, bool), _ctx(sound="low", energy_p40=0.3))
    assert old.tolist() == [True] * 6 + [False]  # no space: today's energy band
    assert policy._band(quiet, np.ones(7, bool), _ctx(sound="live")).all()  # no space: no band


def test_effective_shares_follow_the_supply() -> None:
    mix = {"familiar": 0.5, "unplayed": 0.3, "rediscover": 0.2}
    full = {"familiar": 300, "unplayed": 200, "rediscover": 90}
    assert policy.effective_shares(mix, full) == pytest.approx(mix)
    dry = policy.effective_shares(mix, {"familiar": 300, "unplayed": 200, "rediscover": 10})
    assert dry["rediscover"] == pytest.approx(0.05 / 0.85)
    assert sum(dry.values()) == pytest.approx(1.0)
    assert policy.effective_shares(mix, {}) == mix


def test_auc_by_ranks() -> None:
    y = np.array([0, 0, 1, 1])
    assert taste.auc(y, np.array([0.1, 0.2, 0.3, 0.4])) == 1.0
    assert taste.auc(y, np.array([0.4, 0.3, 0.2, 0.1])) == 0.0
    assert taste.auc(y, np.ones(4)) == 0.5


def test_taste_learns_what_the_listener_finishes() -> None:
    rng = np.random.default_rng(4)
    Z = rng.normal(size=(600, D)).astype(np.float32)
    rows = rng.integers(600, size=3000).tolist()
    p = 1 / (1 + np.exp(-2 * Z[rows, 3]))
    labels = (rng.random(3000) < p).astype(int).tolist()
    got = taste.fit(Z, rows, labels)
    assert got is not None
    theta, held = got
    assert held > 0.7
    s = taste.scores(Z, theta)
    assert s[np.argmax(Z[:, 3])] > s[np.argmin(Z[:, 3])]
    assert taste.fit(Z, rows[:50], labels[:50]) is None  # too little to learn from
    assert taste.fit(Z, rows, [1] * 3000) is None  # never skips: nothing to tell apart


def test_taste_pulls_only_among_unplayed() -> None:
    def it(name: str, pool: str, t: float | None) -> Item:
        s = Snd(np.zeros(2, np.float32), 0, 0.5, 120.0, 0, t)
        return Item(name, name, "Rock", 0.5, frozenset({pool}), 0.5, snd=s)

    items = [it("a", "unplayed", 0.2), it("b", "unplayed", 0.8), it("c", "familiar", 0.9)]
    b = policy._taste(items)
    assert b[1] > 0 > b[0]
    assert b[2] == 0
    assert policy._taste([it("a", "unplayed", None), it("b", "unplayed", 0.8)]).tolist() == [0, 0]


def test_the_row_keeps_moods_and_gates_the_taste() -> None:
    rng = np.random.default_rng(1)
    feats = rng.normal(size=(300, D))
    ids = [str(uuid.UUID(int=i + 1)) for i in range(300)]
    sp = soundspace.fit(ids, feats, np.full(300, 120.0), [], [])
    assert sp is not None
    sp.moods = np.full(300, CALM | LIVE, np.uint8)
    theta = np.zeros(D + 1)
    theta[0] = 1.0
    for auc, kept in ((0.61, True), (0.52, False)):
        row = SimpleNamespace(**regions.to_row(uuid.uuid4(), sp, theta, auc))
        back = regions.from_row(row)
        s = back.snd(ids[0])
        assert s is not None
        assert s.mood == CALM | LIVE
        assert (s.taste is not None) is kept
    bare = SimpleNamespace(**{**regions.to_row(uuid.uuid4(), sp), "moods": None})
    s = regions.from_row(bare).snd(ids[0])
    assert s is not None
    assert s.mood == 0
    assert s.taste is None

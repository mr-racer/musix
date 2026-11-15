"""«Микс», который учится (mix-learning design): the sound space, the transition features,
the drift and novelty rules of the policy, the bandit, the session's compass."""

import datetime as dt

import numpy as np
import pytest

from musix.contexts.stream.mix import Mix
from musix.contexts.stream.state import Served, Snapshot
from musix.recsys import bandit, features, policy, soundspace
from musix.recsys.features import FEATURES, Account, Cand, SessItem
from musix.recsys.policy import Ctx, Drift, Item, Novelty
from musix.recsys.soundspace import Snd

RNG = np.random.default_rng(0)


def _space(n: int = 2000, d: int = 34, seed: int = 1) -> soundspace.Space:
    rng = np.random.default_rng(seed)
    centres = rng.normal(0, 3, size=(10, d))
    feats = centres[rng.integers(10, size=n)] + rng.normal(0, 0.5, size=(n, d))
    ids = [f"t{i}" for i in range(n)]
    bpm = rng.uniform(70, 160, size=n)
    sess = [ids[i : i + 8] for i in range(0, 400, 8)]
    sp = soundspace.fit(ids, feats, bpm, sess, served=ids[:300])
    assert sp is not None
    return sp


def _snd(z: list[float], region: int = 0, vocal: float = 0.5, bpm: float | None = 120) -> Snd:
    return Snd(np.asarray(z, np.float32), region, vocal, bpm)


def test_space_regions_thresholds_and_lookup() -> None:
    sp = _space()
    assert soundspace.K_MIN <= sp.k <= soundspace.K_DEFAULT
    assert np.bincount(sp.regions).min() >= soundspace.REGION_MIN
    assert 0 < sp.careful < sp.cliff  # median below p80
    assert sp.served_share.sum() == pytest.approx(1.0)
    s = sp.snd("t5")
    assert s is not None
    assert s.region == sp.region_of(s.z)
    assert sp.snd("nope") is None
    near = sp.nearest(sp.Z[5], 3)
    assert near[0] == "t5"


def test_space_needs_a_library() -> None:
    assert soundspace.fit(["a", "b"], np.zeros((2, 34)), np.zeros(2), [], []) is None


def test_a_small_library_gets_fewer_regions_without_specks() -> None:
    rng = np.random.default_rng(2)
    feats = np.vstack(
        [rng.normal(c, 0.3, size=(m, 34)) for c, m in ((0, 150), (5, 120), (-5, 130), (9, 18))]
    )
    sp = soundspace.fit([f"t{i}" for i in range(len(feats))], feats, np.zeros(len(feats)), [], [])
    assert sp is not None
    assert 2 <= sp.k <= 3  # the 18-track speck never stays a region of its own
    assert np.bincount(sp.regions).min() >= len(feats) // (3 * sp.k)


def test_bpm_delta_hears_half_and_double_time_as_one_pulse() -> None:
    assert soundspace.bpm_delta(140, 70) == 0
    assert soundspace.bpm_delta(120, 125) == 5
    assert soundspace.bpm_delta(None, 120) is None


def test_transition_features() -> None:
    cand = Cand("c", None, None, "Rock", 200.0, None, {}, snd=_snd([3, 4], region=2, vocal=0.9))
    sess = [
        SessItem("a", None, None, "Rock", 0.4, None, _snd([0, 0], region=1, vocal=0.2)),
        SessItem("b", None, None, "Rock", -0.6, None, _snd([9, 9], region=1)),  # a quick skip
        SessItem("l", None, None, "Rock", 0.4, None, _snd([0, 0], region=1, vocal=0.4, bpm=60)),
    ]
    X = features.matrix(Account(10, 5), sess, [cand])
    col = {f: i for i, f in enumerate(FEATURES)}
    assert X[0, col["s_jump"]] == pytest.approx(5.0)
    assert X[0, col["s_center"]] == pytest.approx(5.0)  # the skipped track did not move the point
    assert X[0, col["s_bpm_delta"]] == 0  # 120 over 60: double time
    assert X[0, col["s_vocal_delta"]] == pytest.approx(0.5)
    assert X[0, col["s_new_region"]] == 1
    bare = features.matrix(Account(10, 5), sess, [Cand("x", None, None, "Rock", 1.0, None, {})])
    assert np.isnan(bare[0, col["s_jump"] :]).all()  # no profile: neutral


def test_a_model_from_before_the_new_features_reads_its_own_columns() -> None:
    from musix.recsys.train import Model

    class Booster:
        def num_feature(self) -> int:
            return len(FEATURES) - 5

        def predict(self, X: np.ndarray, **kw: object) -> np.ndarray:
            assert X.shape[1] == len(FEATURES) - 5
            return np.zeros(len(X))

    Model(Booster()).predict(np.zeros((3, len(FEATURES))))


def _items(*snds: Snd | None, **kw: object) -> list[Item]:
    return [
        Item(f"t{i}", f"A{i}", "Rock", 0.0, frozenset({"familiar"}), 0.5, snd=s, **kw)  # type: ignore[arg-type]
        for i, s in enumerate(snds)
    ]


def _ctx(**kw: object) -> Ctx:
    base: dict[str, object] = {
        "shares": {"familiar": 1.0},
        "recent": [],
        "pool_log": [],
        "excluded": set(),
    }
    return Ctx(**{**base, **kw})  # type: ignore[arg-type]


def test_drift_leans_toward_the_compass_and_away_from_the_cliff() -> None:
    here, there = np.zeros(2, np.float32), np.array([10, 0], np.float32)
    cands = _items(_snd([1, 0]), _snd([4, 0]), _snd([-2, 0]))
    d = Drift(0.1, 0.1, cliff=5.0, point=here, compass=there, last=_snd([0, 0]))
    got = policy.pick(cands, _ctx(drift=d), RNG)
    assert got is not None
    assert cands[got.index].track == "t1"  # the closest to the compass, within the cliff
    far = _items(_snd([1, 0]), _snd([30, 0]))
    got = policy.pick(far, _ctx(drift=Drift(0.1, 0.1, 5.0, here, there, _snd([0, 0]))), RNG)
    assert got is not None
    assert far[got.index].track == "t0"  # 30 is far past the cliff: the penalty wins
    got = policy.pick(cands, _ctx(), RNG)
    assert got is not None
    assert got.index == 0  # no drift: today's argmax (ties → the first)


def _unplayed(snd: Snd, artist_listens: int, shows: int = 0, name: str = "") -> Item:
    return Item(
        name,
        name,
        "Rock",
        0.0,
        frozenset({"unplayed"}),
        0.5,
        snd=snd,
        a_listens=artist_listens,
        shows=shows,
    )


def test_strangers_get_their_share_only_on_a_careful_jump() -> None:
    last = _snd([0, 0])
    known = _unplayed(_snd([1, 0]), 12, name="known")
    near = _unplayed(_snd([2, 0]), 0, name="near")
    far = _unplayed(_snd([20, 0]), 0, name="far")
    c = _ctx(shares={"unplayed": 1.0})
    c.novelty = Novelty(share=1 / 3, careful=3.0, last=last, log=[False, False])
    got = policy.pick([known, near, far], c, RNG)
    assert got is not None
    assert got.stranger is True
    assert [known, near, far][got.index].track == "near"  # due, and only «near» is careful
    c.novelty = Novelty(share=1 / 3, careful=3.0, last=last, log=[True])
    got = policy.pick([known, near, far], c, RNG)
    assert got is not None
    assert [known, near, far][got.index].track == "known"  # not due: a known artist first
    assert got.stranger is False
    c.novelty = Novelty(share=1 / 3, careful=3.0, last=last, log=[False, False])
    got = policy.pick([known, far], c, RNG)
    assert got is not None
    assert [known, far][got.index].track == "known"  # the only stranger jumps too far


def test_optimism_fades_with_every_serve() -> None:
    n = Novelty(share=0.0, careful=1.0, last=None)
    fresh = _unplayed(_snd([0, 0]), 0, shows=0)
    shown = _unplayed(_snd([0, 0]), 0, shows=8)
    heard = Item("h", "h", "Rock", 0.0, frozenset({"familiar"}), 0.5)
    b = policy._optimism([fresh, shown, heard], n)
    assert b[0] > b[1] > 0
    assert b[2] == 0


def test_bandit_reward_and_guardrail() -> None:
    assert bandit.track_reward(200_000, 200_000, False, False) == 1.0
    assert bandit.track_reward(5_000, 200_000, True, False) == 0.5  # a skip with a fire
    assert bandit.track_reward(200_000, 200_000, False, True) == 0.0
    ctl = bandit.Stats(n=20, reward=12, length=400)
    short = bandit.Stats(n=20, reward=19, length=200)  # rewarded but half as long
    ok = bandit.Stats(n=20, reward=13, length=390)
    assert bandit.allowed([ctl, short, ok]) == [True, False, True]
    rng = np.random.default_rng(3)
    picks = [bandit.choose([bandit.Stats()] * 3, [ctl, short, ok], rng) for _ in range(300)]
    assert all(j != 1 for j, _ in picks)
    assert all(0 < p <= 1 for _, p in picks)
    assert {j for j, _ in picks} == {0, 2}  # the floor keeps the control alive


def test_bandit_learns_the_better_position() -> None:
    rng = np.random.default_rng(5)
    own = [bandit.Stats(n=40, reward=40 * m, length=40 * 20) for m in (0.5, 0.55, 0.7, 0.5)]
    picks = [bandit.choose([bandit.Stats()] * 4, own, rng)[0] for _ in range(400)]
    assert np.bincount(picks, minlength=4).argmax() == 2


def test_stats_skip_short_sessions() -> None:
    rows = [({"bold": 1}, 0.8, 10), ({"bold": 1}, 0.1, 2), ({"strangers": 2}, 0.5, 9)]
    st = bandit.stats_of(rows, "bold")
    assert st[1].n == 1
    assert st[1].mean == pytest.approx(0.8)


def _snap(space: soundspace.Space, served: list[Served] | None = None) -> Snapshot:
    now = dt.datetime(2026, 11, 15, tzinfo=dt.UTC)
    sess = [SessItem(t, None, None, "Rock", 0.4, None, space.snd(t)) for t in ("t1", "t2")]
    return Snapshot(
        now=now,
        acc=Account(),
        sess=sess,
        sess_tracks=["t1", "t2"],
        sess_fired=set(),
        served=served or [],
        pending=[],
        today=set(),
        locked=set(),
        long_positives=[],
        space=space,
    )


def test_the_compass_travels_every_m_serves_and_is_rebuilt_from_the_log() -> None:
    sp = _space()
    m = Mix.start(_snap(sp), sp, {"bold": 3, "strangers": 0}, 0.2)
    start = m.compass
    assert start == sp.region_of(m.point)  # type: ignore[arg-type]
    assert m.drift() is not None
    assert m.novelty() is None
    assert m.near() is None  # strangers knob at the control
    every = bandit.BOLD[3][1]
    log = []
    for _ in range(every):
        log.append(m.compass)
        m.advance(sp.snd("t3"), None, np.random.default_rng(1))
    assert m.compass != start
    assert m.since_move == 0
    now = dt.datetime(2026, 11, 15, tzinfo=dt.UTC)
    served = [
        Served(f"s{i}", "familiar", now, None, m.arms, 0.2, c, None) for i, c in enumerate(log)
    ]
    again = Mix.start(_snap(sp, served), sp, m.arms, 0.2, np.random.default_rng(1))
    assert again.compass != start  # the log ended on a move: the next chunk travels first
    assert again.since_move == 0
    assert start in again.visited
    assert len(again.visited) == 2


def test_control_positions_change_nothing() -> None:
    sp = _space()
    m = Mix.start(_snap(sp), sp, {"bold": 0, "strangers": 0}, 1.0)
    assert m.drift() is None
    assert m.novelty() is None
    assert m.near() is None
    m2 = Mix.start(_snap(sp), sp, {"bold": 0, "strangers": 2}, 1.0)
    assert m2.novelty() is not None
    assert m2.near() is not None

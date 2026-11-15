"""The account's sound space for «Микс» (mix-learning design §5.2): the library's
`sound_profiles.feat` in z-scores, cut into regions by k-means, with the two jump
thresholds learnt from the listener's own sessions.

Pure: `fit` is the nightly job's maths, `Space` is what the online path and the
training replay read (one row of `stream_regions`), so both see the same numbers."""

from __future__ import annotations

import itertools
from collections.abc import Sequence
from dataclasses import dataclass, field

import numpy as np

# regions: 10, down to 8 while one is under 100 tracks; a smaller library goes down to 2,
# each region at least a third of an even share; under MIN_LIBRARY tracks — no space
K_DEFAULT, K_MIN, REGION_MIN, MIN_LIBRARY = 10, 8, 100, 200
CLIFF_Q, CAREFUL_Q = 0.8, 0.5  # jump quantiles: the skip cliff, the «аккуратно» bound
POINT_ALPHA = 0.3  # the session point: an EMA over the heard tracks
VOCAL = 17  # index of "vocal_share" in sound.derive.FEAT_NAMES


@dataclass(frozen=True)
class Snd:
    """A track as the stream sees its sound."""

    z: np.ndarray  # feat in the account's z-scores
    region: int
    vocal: float  # raw vocal_share, 0..1
    bpm: float | None  # felt_bpm


@dataclass
class Space:
    track_ids: list[str]
    Z: np.ndarray  # (n, d) float32
    regions: np.ndarray  # (n,) int16
    bpm: np.ndarray  # (n,) float32, NaN where unknown
    vocal: np.ndarray  # (n,) float32
    centroids: np.ndarray  # (k, d) float32
    cliff: float
    careful: float
    served_share: np.ndarray  # (k,) the region's share of «Поток» serves, 30 days
    index: dict[str, int] = field(default_factory=dict)

    def __post_init__(self) -> None:
        if not self.index:
            self.index = {t: i for i, t in enumerate(self.track_ids)}

    @property
    def k(self) -> int:
        return len(self.centroids)

    def snd(self, track: str) -> Snd | None:
        i = self.index.get(track)
        if i is None:
            return None
        b = float(self.bpm[i])
        return Snd(self.Z[i], int(self.regions[i]), float(self.vocal[i]), None if b != b else b)

    def region_of(self, z: np.ndarray) -> int:
        return int(np.argmin(((self.centroids - z) ** 2).sum(axis=1)))

    def nearest(self, z: np.ndarray, k: int) -> list[str]:
        d = ((self.Z - z) ** 2).sum(axis=1)
        k = min(k, len(d))
        idx = np.argpartition(d, k - 1)[:k] if k else np.array([], int)
        return [self.track_ids[i] for i in idx[np.argsort(d[idx])]]


def jump(a: Snd, b: Snd) -> float:
    return float(np.linalg.norm(a.z - b.z))


def bpm_delta(a: float | None, b: float | None) -> float | None:
    """The tempo change a listener hears: half and double time count as the same pulse."""
    if a is None or b is None:
        return None
    return float(min(abs(a - b * f) for f in (0.5, 1.0, 2.0)))


def ema_point(snds: Sequence[Snd | None]) -> np.ndarray | None:
    """Where the session is now: an EMA of the tracks' z (None entries are skipped)."""
    p: np.ndarray | None = None
    for s in snds:
        if s is None:
            continue
        p = s.z.copy() if p is None else (1 - POINT_ALPHA) * p + POINT_ALPHA * s.z
    return p


def kmeans(X: np.ndarray, k: int, rng: np.random.Generator, iters: int = 60) -> np.ndarray:
    """k-means++ seeding, then Lloyd; deterministic for a given rng."""
    C = [X[int(rng.integers(len(X)))]]
    for _ in range(1, k):
        d = np.min(((X[:, None, :] - np.asarray(C)[None]) ** 2).sum(-1), axis=1)
        C.append(X[int(rng.choice(len(X), p=d / d.sum()))] if d.sum() > 0 else X[0])
    cent = np.asarray(C, np.float32)
    for _ in range(iters):
        lab = ((X[:, None, :] - cent[None]) ** 2).sum(-1).argmin(1)
        new = np.stack([X[lab == j].mean(0) if (lab == j).any() else cent[j] for j in range(k)])
        if np.allclose(new, cent, atol=1e-5):
            break
        cent = new.astype(np.float32)
    return cent


def fit(
    track_ids: list[str],
    feats: np.ndarray,
    bpm: np.ndarray,
    sessions: Sequence[Sequence[str]],
    served: Sequence[str],
    seed: int = 7,
) -> Space | None:
    """The nightly space: z-scores, regions, the jump quantiles over consecutive tracks of
    the listener's sessions (≥ 30 transitions, else the library's own pair distances), and
    each region's share of what «Поток» served."""
    if len(track_ids) < MIN_LIBRARY:
        return None
    feats = np.asarray(feats, np.float32)
    mu, sd = feats.mean(0), feats.std(0) + 1e-6
    Z = ((feats - mu) / sd).astype(np.float32)
    rng = np.random.default_rng(seed)
    k = min(K_DEFAULT, max(2, len(Z) // REGION_MIN))
    floor = K_MIN if len(Z) >= K_MIN * REGION_MIN else 2
    while True:
        C = kmeans(Z, k, np.random.default_rng(seed))
        lab = ((Z[:, None, :] - C[None]) ** 2).sum(-1).argmin(1)
        need = min(REGION_MIN, len(Z) // (3 * k))
        if k <= floor or np.bincount(lab, minlength=k).min() >= need:
            break
        k -= 1
    index = {t: i for i, t in enumerate(track_ids)}
    jumps = [
        float(np.linalg.norm(Z[index[a]] - Z[index[b]]))
        for s in sessions
        for a, b in itertools.pairwise(s)
        if a in index and b in index
    ]
    if len(jumps) < 30:
        pairs = rng.integers(len(Z), size=(2000, 2))
        jumps = [float(np.linalg.norm(Z[a] - Z[b])) for a, b in pairs if a != b]
    cliff, careful = np.quantile(jumps, [CLIFF_Q, CAREFUL_Q]).tolist()
    counts = np.bincount([lab[index[t]] for t in served if t in index], minlength=k)
    share = counts / max(1, int(counts.sum()))
    vocal = feats[:, VOCAL] if feats.shape[1] > VOCAL else np.zeros(len(feats), np.float32)
    return Space(
        list(track_ids),
        Z,
        lab.astype(np.int16),
        np.asarray(bpm, np.float32),
        np.asarray(vocal, np.float32),
        C,
        float(cliff),
        float(careful),
        share.astype(np.float32),
    )


def move_compass(space: Space, current: int, visited: set[int], rng: np.random.Generator) -> int:
    """The next region to travel to: one of the 3 nearest not yet visited this session,
    the less «Поток» has served it lately the likelier."""
    d = ((space.centroids - space.centroids[current]) ** 2).sum(axis=1)
    options = [int(j) for j in np.argsort(d) if j != current and int(j) not in visited][:3]
    if not options:
        options = [int(j) for j in np.argsort(d) if j != current][:3]
    if not options:
        return current
    w = np.array([1.0 / (0.05 + float(space.served_share[j])) for j in options])
    return options[int(rng.choice(len(options), p=w / w.sum()))]

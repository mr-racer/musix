"""The «Микс» bandit (mix-learning design §5.5): two knobs, each position picked once per
«Поток» session by Thompson sampling over the mean session reward.

- `bold`: 0 «как сейчас» · 1 «мягко» · 2 «средне» · 3 «смело» — the drift (BOLD);
- `strangers`: 0 «как сейчас» · 1 ⅓ · 2 ⅔ of the unplayed slots for never-heard artists.
Position 0 of both is today's «Поток» exactly: the control.

The posterior of a position's mean reward is Gaussian: the global mean (every account)
weighted as PRIOR_N pseudo-sessions, plus this account's own sessions. A position whose
sessions run more than 25 % shorter than the control's (both ≥ GUARD_N sessions) is off;
every position keeps ≥ FLOOR of the sessions so none freezes. Pure: the service and the
jobs call it with statistics read from `stream_bandit_sessions`."""

from __future__ import annotations

from collections.abc import Iterable, Sequence
from dataclasses import dataclass

import numpy as np

from musix.recsys.outcome import outcome

KNOBS: dict[str, int] = {"bold": 4, "strangers": 3}
# position → (β, compass move every M serves, γ); 0 is the control
BOLD: dict[int, tuple[float, int, float]] = {
    0: (0.0, 0, 0.0),
    1: (0.03, 10, 0.10),
    2: (0.06, 7, 0.10),
    3: (0.10, 5, 0.10),
}
STRANGERS: dict[int, float | None] = {0: None, 1: 1 / 3, 2: 2 / 3}
PRIOR_N, PRIOR_MEAN, SIGMA = 5.0, 0.6, 0.25
GUARD_N, GUARD_SHORTER, FLOOR, MIN_LENGTH = 15, 0.25, 0.05, 3
MC = 400  # draws for the propensity


@dataclass
class Stats:
    n: int = 0
    reward: float = 0.0  # sum of session rewards
    length: float = 0.0  # sum of session lengths

    @property
    def mean(self) -> float | None:
        return self.reward / self.n if self.n else None

    @property
    def mean_length(self) -> float | None:
        return self.length / self.n if self.n else None


def track_reward(played_ms: int, duration_ms: int | None, fired: bool, watered: bool) -> float:
    """1 heard to the end, 0.5 past 65 %, 0 a quick skip or a «вода»; «огонёк» +0.5."""
    if watered:
        return 0.0
    skip, full = outcome(played_ms, duration_ms)
    ratio = played_ms / duration_ms if duration_ms else 0.0
    r = 0.0 if skip else 1.0 if full else 0.5 if ratio >= 0.65 else 0.0
    return min(1.0, r + (0.5 if fired else 0.0))


def session_reward(rewards: Sequence[float]) -> float | None:
    return float(np.mean(rewards)) if rewards else None


def _posterior(glob: Stats, own: Stats) -> tuple[float, float]:
    g = glob.mean if glob.mean is not None else PRIOR_MEAN
    n = PRIOR_N + own.n
    mean = (PRIOR_N * g + own.reward) / n
    return mean, SIGMA / np.sqrt(n)


def allowed(own: Sequence[Stats]) -> list[bool]:
    """The guardrail: off when its sessions are clearly shorter than the control's."""
    ctl = own[0]
    out = [True] * len(own)
    if ctl.n >= GUARD_N and ctl.mean_length:
        for j in range(1, len(own)):
            ml = own[j].mean_length
            if (
                own[j].n >= GUARD_N
                and ml is not None
                and ml < (1 - GUARD_SHORTER) * ctl.mean_length
            ):
                out[j] = False
    return out


def choose(
    glob: Sequence[Stats], own: Sequence[Stats], rng: np.random.Generator
) -> tuple[int, float]:
    """(position, its probability): FLOOR-uniform over the allowed positions, else Thompson."""
    k = len(own)
    ok = np.array(allowed(own))
    post = [_posterior(glob[j], own[j]) for j in range(k)]
    mu = np.array([m for m, _ in post])
    sd = np.array([s for _, s in post])
    draws = rng.normal(mu, sd, size=(MC, k))
    draws[:, ~ok] = -np.inf
    p_ts = np.bincount(draws.argmax(1), minlength=k) / MC
    floor = FLOOR * ok  # every allowed position keeps FLOOR
    p = floor + (1 - floor.sum()) * p_ts
    p /= p.sum()
    j = int(rng.choice(k, p=p))
    return j, float(p[j])


def stats_of(rows: Iterable[tuple[dict[str, int], float | None, int]], knob: str) -> list[Stats]:
    """(arms, reward, length) rows of closed sessions → per-position statistics."""
    out = [Stats() for _ in range(KNOBS[knob])]
    for arms, reward, length in rows:
        j = arms.get(knob)
        if j is None or reward is None or length < MIN_LENGTH or not 0 <= j < len(out):
            continue
        out[j].n += 1
        out[j].reward += reward
        out[j].length += length
    return out

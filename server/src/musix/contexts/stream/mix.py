"""One «Микс» session as the policy steers it (mix-learning design §5.2–5.5): the knob
positions, the session point, the compass and its travels, the strangers log — rebuilt
from the snapshot on every chunk (the served log keeps `arms`, `compass`, `stranger`)."""

from __future__ import annotations

from dataclasses import dataclass, field

import numpy as np

from musix.contexts.stream.state import Snapshot
from musix.recsys import bandit, policy
from musix.recsys.soundspace import POINT_ALPHA, Snd, Space, ema_point, move_compass


@dataclass
class Mix:
    space: Space
    arms: dict[str, int]
    arm_propensity: float | None
    point: np.ndarray | None = None
    compass: int | None = None
    since_move: int = 0
    visited: set[int] = field(default_factory=set)
    last: Snd | None = None
    stranger_log: list[bool] = field(default_factory=list)

    @classmethod
    def start(
        cls,
        snap: Snapshot,
        space: Space,
        arms: dict[str, int],
        arm_propensity: float | None,
        rng: np.random.Generator | None = None,
    ) -> Mix:
        snd = space.snd
        heard = [x.snd for x in snap.sess if x.w >= 0] + [snd(t) for t in snap.pending]
        seq = [*snap.sess_tracks, *snap.pending]
        m = cls(space, arms, arm_propensity, point=ema_point(heard))
        m.last = next((s for t in reversed(seq) if (s := snd(t)) is not None), None)
        served = [d for d in snap.served if d.compass is not None]
        if served:
            m.compass = served[-1].compass
            m.visited = {d.compass for d in served if d.compass is not None}
            for d in reversed(served):
                if d.compass != m.compass:
                    break
                m.since_move += 1
        m._settle()
        m._travel(rng or np.random.default_rng())  # the last chunk ended on a move
        m.stranger_log = [
            d.stranger for d in snap.served[-policy.WINDOW :] if d.stranger is not None
        ]
        return m

    def _settle(self) -> None:
        if self.compass is None and self.point is not None:
            self.compass = self.space.region_of(self.point)
            self.visited.add(self.compass)

    @property
    def bold(self) -> tuple[float, int, float]:
        return bandit.BOLD[self.arms.get("bold", 0)]

    @property
    def share(self) -> float | None:
        return bandit.STRANGERS[self.arms.get("strangers", 0)]

    def centroid(self) -> np.ndarray | None:
        return None if self.compass is None else self.space.centroids[self.compass]

    def drift(self) -> policy.Drift | None:
        beta, _, gamma = self.bold
        if not beta and not gamma:
            return None
        return policy.Drift(beta, gamma, self.space.cliff, self.point, self.centroid(), self.last)

    def novelty(self) -> policy.Novelty | None:
        if self.share is None:
            return None
        return policy.Novelty(self.share, self.space.careful, self.last, list(self.stranger_log))

    def near(self) -> list[np.ndarray] | None:
        """Where the near_new source looks: the point and the compass (strangers knob on)."""
        if self.share is None:
            return None
        return [z for z in (self.point, self.centroid()) if z is not None] or None

    def toward_compass(self, snd: Snd | None) -> bool:
        """The pick lands in the compass region the session is not in yet (for the reason)."""
        if snd is None or self.compass is None or self.drift() is None or not self.bold[0]:
            return False
        here = None if self.point is None else self.space.region_of(self.point)
        return snd.region == self.compass and here != self.compass

    def advance(self, snd: Snd | None, stranger: bool | None, rng: np.random.Generator) -> None:
        """After a pick: the point moves (the pick will be heard next), the compass counts."""
        if snd is not None:
            self.point = (
                snd.z.copy()
                if self.point is None
                else (1 - POINT_ALPHA) * self.point + POINT_ALPHA * snd.z
            )
            self.last = snd
        self._settle()
        if stranger is not None:
            self.stranger_log = [*self.stranger_log, stranger][-policy.WINDOW :]
        self.since_move += 1
        self._travel(rng)

    def _travel(self, rng: np.random.Generator) -> None:
        every = self.bold[1]
        if every and self.compass is not None and self.since_move >= every:
            self.compass = move_compass(self.space, self.compass, self.visited, rng)
            self.visited.add(self.compass)
            self.since_move = 0

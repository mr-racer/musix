"""«Полка»: five albums for what is playing now, above the wall of the phone's library
(design/proposals/android-2026-12-26/library-shelf). Pure functions: what to pick, when a
shelf is due, which album suits the window. The database and the queue are `shelf.py`.

The vibe is one of the profile's «вайбики»: the one the last hours sound like, else the
strongest. Every album of the account is ranked by how close its mean CLAP is to it, and
five roles take the nearest album that fits them, one per artist:

- «hit»: played a lot and lately, sounds like now;
- «left»: played a lot, untouched for over a month;
- «never»: never played;
- «part»: half of it at most has been heard;
- «turn»: another current vibe, for when the listener wants out.

The thresholds were fitted on the owner's library on 2026-12-26. The reasons on the
screen are the client's words, written from the numbers here."""

from __future__ import annotations

import datetime as dt
import math
import uuid
from collections.abc import Callable, Iterable, Mapping, Sequence
from dataclasses import dataclass, field, replace
from typing import Literal

import numpy as np

Role = Literal["hit", "left", "never", "part", "turn"]
Sky = Literal["rain", "clear", "snow"]
Vec = np.ndarray

SIZE = 5
MIN_SONGS = 4  # songs over a minute: an album, not a single
LOVED = 8  # plays
LEFT = dt.timedelta(days=30)
REST = dt.timedelta(days=3)  # an album played in the last days needs no reminding
RECENT = dt.timedelta(hours=6)  # «now»
RECENT_MIN = 3  # songs of the last hours that make a «now»
OTHER_VIBE = 0.8  # below this cosine it is another mood
KEEP_SHELVES = 7  # albums of the last shelves do not come back

LIFE = dt.timedelta(hours=6)
LIFE_MIN = dt.timedelta(hours=2)  # a drifted vibe renews the shelf no sooner
AWAY = dt.timedelta(days=3)  # nobody listens: the shelf waits
MORNING, NIGHT = 7, 24  # local hours a new shelf may come


@dataclass(frozen=True)
class Song:
    id: uuid.UUID
    title: str
    plays: int
    vec: Vec | None  # unit CLAP
    skit: bool = False  # a minute or less


@dataclass
class Album:
    id: uuid.UUID
    artist: str
    songs: list[Song]
    last: dt.datetime | None = None
    vec: Vec = field(default_factory=lambda: np.zeros(0, np.float32))

    @property
    def full(self) -> list[Song]:
        return [s for s in self.songs if not s.skit]

    @property
    def plays(self) -> int:
        return sum(s.plays for s in self.songs)

    @property
    def heard(self) -> int:
        return sum(1 for s in self.full if s.plays > 0)


@dataclass(frozen=True)
class Pick:
    album: Album
    role: Role
    song: Song | None  # where to start: the most played, else the nearest to the vibe


@dataclass(frozen=True)
class SkyPick:
    index: int
    album: Album
    song: Song
    swapped: bool  # the album came for the sky; False: it already stood on the shelf


def unit(v: Vec) -> Vec | None:
    n = float(np.linalg.norm(v))
    return v / n if n > 0 else None


def centroid(vs: Iterable[Vec]) -> Vec | None:
    got = list(vs)
    return unit(np.sum(np.stack(got), axis=0)) if got else None


def now_vibe(heard: Sequence[tuple[dt.datetime, Vec]], now: dt.datetime) -> Vec | None:
    """The sound of the last hours, the newest song the heaviest; None when too little played."""
    got = [(at, v) for at, v in heard if dt.timedelta() <= now - at < RECENT]
    if len(got) < RECENT_MIN:
        return None
    w = [math.exp(-(now - at).total_seconds() / 7200) for at, _ in got]
    return unit(np.sum([k * v for k, (_, v) in zip(w, got, strict=True)], axis=0))


def choose_vibe(vibes: Sequence[Vec], now: Vec | None, last: int | None = None) -> int:
    """Which vibe the shelf is for. `last`: the listener asked for another one than that,
    so the next in strength follows, round and round."""
    if last is not None and 0 <= last < len(vibes):
        return (last + 1) % len(vibes)
    return int(np.argmax([float(v @ now) for v in vibes])) if now is not None else 0


def key_of(vibe: Vec, now: Vec | None) -> Vec:
    mixed = unit(vibe + now) if now is not None else None
    return vibe if mixed is None else mixed


def eligible(albums: Iterable[Album]) -> list[Album]:
    """Albums with a sound and enough songs; fills `vec`."""
    out = []
    for a in albums:
        if len(a.full) < MIN_SONGS:
            continue
        c = centroid(s.vec for s in a.songs if s.vec is not None)
        if c is not None:
            out.append(replace(a, vec=c))
    return out


def _start(a: Album, role: Role, key: Vec) -> Song | None:
    songs = a.full
    if role in ("never", "part"):  # the nearest song not heard yet
        fresh = [s for s in songs if s.plays == 0 and s.vec is not None]
        return max(fresh, key=lambda s: float(s.vec @ key), default=None)
    top = max(songs, key=lambda s: s.plays, default=None)
    return top if top is not None and top.plays > 0 else None


def pick(
    albums: Sequence[Album],
    key: Vec,
    now: dt.datetime,
    shown: set[uuid.UUID],
    turn: Vec | None = None,
) -> list[Pick]:
    """Up to SIZE albums, one per artist. `shown`: albums that must not come back yet;
    `turn`: another vibe of the listener's, when there is one far enough."""
    ranked = sorted(albums, key=lambda a: (-float(a.vec @ key), a.id))
    n = len(ranked)
    place = {a.id: 1 - i / n for i, a in enumerate(ranked)}  # 1 = the nearest
    out: list[Pick] = []
    used: set[str] = set()

    def ago(a: Album) -> dt.timedelta:
        return now - a.last if a.last is not None else dt.timedelta.max

    def free(a: Album) -> bool:
        return a.artist not in used and a.id not in shown and ago(a) > REST

    def take(role: Role, a: Album | None) -> None:
        if a is None or len(out) >= SIZE:
            return
        used.add(a.artist)
        out.append(Pick(a, role, _start(a, role, key)))

    fits: dict[Role, Callable[[Album], bool]] = {
        "hit": lambda a: a.plays >= LOVED and ago(a) <= LEFT and place[a.id] > 0.75,
        "left": lambda a: a.plays >= LOVED and ago(a) > LEFT and place[a.id] > 0.6,
        "never": lambda a: a.plays == 0 and place[a.id] > 0.6,
        "part": lambda a: a.plays > 0 and 2 * a.heard <= len(a.full) and place[a.id] > 0.8,
    }
    for role, ok in fits.items():
        take(role, next((a for a in ranked if free(a) and ok(a)), None))
    if turn is not None and float(turn @ key) < OTHER_VIBE:
        near = sorted(albums, key=lambda a: (-float(a.vec @ turn), a.id))
        take("turn", next((a for a in near if free(a) and a.plays >= 3), None))
    for a in ranked:  # a role with nobody to fill it leaves its place to the nearest
        if len(out) >= SIZE:
            break
        if free(a):
            take("never" if a.plays == 0 else "left" if ago(a) > LEFT else "hit", a)
    return out


# ── the window: an album whose sound suits a day of rain, sun or snow ──
# CLAP reads text too, so each axis is «sounds like these words, not like those». The raw
# cosines of the prompts have their own levels, so every prompt is a z-score over the library.
PROMPTS = (
    "calm melancholic song for a rainy day",
    "slow sad music, soft and quiet",
    "mellow, gentle, intimate acoustic song",
    "energetic upbeat party music",
    "loud aggressive driving music",
    "bright cheerful sunny summer song",
    "happy feel-good music for a sunny day",
    "warm cozy winter evening music",
    "cold, icy, atmospheric, spacious music",
    "dark gloomy music for a night storm",
)
_AXES: dict[Sky, tuple[tuple[int, ...], tuple[int, ...]]] = {
    "rain": ((0, 1, 2), (3, 4)),
    "clear": ((5, 6), (1, 9)),
    "snow": ((7, 8), (5, 3)),
}
SKY_TOP = 0.15  # of the library's albums suit a sky
SKY_NEAR = 0.4  # of the albums are near enough to the vibe
SKY_PLACE = 2  # the place it takes on the shelf
STEADY_WET, STEADY_CLEAR = 8, 10  # hours of the waking day
DAY_FROM, DAY_TO = 8, 23


def steady(hours: Sequence[tuple[int, str]], current: str) -> Sky | None:
    """The sky that held the whole local day: `hours` are (local hour, kind) of today."""
    n = sum(1 for h, k in hours if DAY_FROM <= h < DAY_TO and k == current)
    if current == "rain" and n >= STEADY_WET:
        return "rain"
    if current == "snow" and n >= STEADY_WET:
        return "snow"
    if current == "clear" and n >= STEADY_CLEAR:
        return "clear"
    return None


def sky_scores(albums: Sequence[Album], prompts: np.ndarray, sky: Sky) -> dict[uuid.UUID, float]:
    """song id → how much it suits the sky."""
    songs = [s for a in albums for s in a.songs if s.vec is not None]
    if not songs:
        return {}
    p = prompts / np.linalg.norm(prompts, axis=1, keepdims=True)
    raw = np.stack([s.vec for s in songs if s.vec is not None]) @ p.T
    z = (raw - raw.mean(axis=0)) / np.maximum(raw.std(axis=0), 1e-6)
    plus, minus = _AXES[sky]
    score = z[:, list(plus)].mean(axis=1) - z[:, list(minus)].mean(axis=1)
    return {s.id: float(x) for s, x in zip(songs, score, strict=True)}


def for_sky(
    picks: Sequence[Pick],
    albums: Sequence[Album],
    key: Vec,
    scores: Mapping[uuid.UUID, float],
    now: dt.datetime,
    shown: set[uuid.UUID],
) -> SkyPick | None:
    """One place of the five, no more: an album of the shelf that suits the window already,
    else the nearest to the vibe among those that do."""

    def of(a: Album) -> float:
        got = [scores[s.id] for s in a.songs if s.id in scores]
        return sum(got) / len(got) if got else -math.inf

    def best(a: Album) -> Song | None:
        got = [s for s in a.full if s.id in scores]
        return max(got, key=lambda s: scores[s.id], default=None)

    if not picks or not albums:
        return None
    ordered = sorted((of(a) for a in albums), reverse=True)
    bar = ordered[max(0, math.ceil(len(ordered) * SKY_TOP) - 1)]
    i = max(range(len(picks)), key=lambda j: of(picks[j].album))
    song = best(picks[i].album)
    if of(picks[i].album) >= bar and song is not None:
        return SkyPick(i, picks[i].album, song, swapped=False)
    near = sorted(albums, key=lambda a: (-float(a.vec @ key), a.id))
    near = near[: math.ceil(len(near) * SKY_NEAR)]
    used = {p.album.artist for p in picks}
    for a in near:
        if a.artist in used or a.id in shown or (a.last is not None and now - a.last <= REST):
            continue
        if of(a) >= bar and (song := best(a)) is not None:
            return SkyPick(min(SKY_PLACE, len(picks) - 1), a, song, swapped=True)
    return None


def due(
    made: dt.datetime | None,
    key: Vec | None,
    now: dt.datetime,
    hour: int,
    last_listen: dt.datetime | None,
    heard: Vec | None,
) -> bool:
    """Is it time for the next shelf? Every six hours of the waking day, sooner when the
    music has moved to another mood; never for an account nobody listens on."""
    if last_listen is None or now - last_listen > AWAY:
        return False
    if made is None:
        return True
    if not MORNING <= hour < NIGHT:
        return False
    if now - made >= LIFE:
        return True
    drifted = heard is not None and key is not None and float(heard @ key) < OTHER_VIBE
    return drifted and now - made >= LIFE_MIN

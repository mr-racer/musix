"""Where the ten seconds of a question start (the owner, 2026-12-30: «стабильный алгоритм»).

The old rule drew a random point between 15 and 70 % of the song: in 29 % of cases the
window sang the song's own title, 6 % were nearly silent and 90 % began off the beat
(682 songs, 2026-12-30). This one reads what the server has measured: the song's parts, the
downbeats, the loudness over time and the synced lyrics. It starts on a downbeat near the
start of a part or of a line, never where the title is sung, never in a hole, and takes the
part that suits the difficulty: the chorus for an easy question, a verse or an instrumental
for a hard one.

Pure: the measured data comes in, a second comes out."""

from __future__ import annotations

import gzip
import re
import unicodedata
from dataclasses import dataclass, field
from random import Random
from typing import Any

import numpy as np

LENGTH = 10.0
_FPS = 10  # the stage frames' rate
_FLOOR = -60.0  # dB: silence of a part

# How much each part of a song suits a difficulty.
FIT: dict[str, dict[str, float]] = {
    "easy": {"chorus": 1.0, "prechorus": 0.45, "bridge": 0.35, "verse": 0.3},
    "medium": {"prechorus": 1.0, "verse": 0.8, "bridge": 0.8, "chorus": 0.45},
    "hard": {
        "verse": 1.0, "bridge": 0.95, "inst": 0.9, "solo": 0.9, "prechorus": 0.55, "chorus": 0.1,
    },
}  # fmt: skip

_STAMP = re.compile(r"\[(\d+):(\d+(?:\.\d+)?)\]")
_MARKUP = re.compile(r"\[[^\]]*\]|<[^>]*>")
_EXTRA = re.compile(r"\s*[\(\[].*|\s+(?:feat|ft)\.?\s.*", re.I)


@dataclass
class Song:
    title: str
    duration: float
    sections: list[dict[str, Any]] = field(default_factory=list)  # kind, start, end
    downbeats: list[float] = field(default_factory=list)
    frames: bytes | None = None  # sound_analysis.stage_frames
    lrc: str | None = None


def _norm(text: str) -> list[str]:
    t = unicodedata.normalize("NFKD", (text or "").lower().replace("’", "").replace("'", ""))
    return re.sub(r"[^\w ]+", " ", t).split()


def lines_of(lrc: str | None) -> list[tuple[float, str]]:
    out = []
    for raw in (lrc or "").splitlines():
        words = _MARKUP.sub("", raw).strip()
        out += [(int(m) * 60 + float(s), words) for m, s in _STAMP.findall(raw)]
    return sorted(out)


def names_itself(title: str, lines: list[tuple[float, str]], start: float, end: float) -> bool:
    """The title is sung inside the window. Only starts of lines are known: a line lasts to
    the next one, eight seconds at most."""
    want = _norm(_EXTRA.sub("", title))
    if not want:
        return False
    sung: list[str] = []
    for i, (at, words) in enumerate(lines):
        until = lines[i + 1][0] if i + 1 < len(lines) else at + 6
        if at < end + 0.3 and min(until, at + 8) > start - 0.3:
            sung += _norm(words)
    n = len(want)
    return any(sung[i : i + n] == want for i in range(len(sung) - n + 1))


def loudness(frames: bytes) -> tuple[np.ndarray, np.ndarray]:
    """(dB of the whole, smoothed over 0.8 s; dB of every part), ten times a second."""
    raw = np.frombuffer(gzip.decompress(frames), np.int8).reshape(-1, 9, 2)
    parts = raw[:, :, 0].astype(np.float32) / 2
    power = np.where(parts <= _FLOOR, 0.0, 10 ** (parts / 10))
    whole = 10 * np.log10(power.sum(axis=1) + 1e-6)
    return np.convolve(whole, np.ones(8) / 8, "same"), parts


def place(song: Song, level: str, rng: Random) -> float | None:
    """Second to start at; None when the song has no ten seconds worth asking about."""
    dur, lines, fit = song.duration, lines_of(song.lrc), FIT[level]
    if song.frames is None or dur < 60:
        return None
    whole, parts = loudness(song.frames)
    if len(whole) < 300:
        return None
    loud = float(np.percentile(whole, 90))
    first = song.sections[0] if song.sections else None
    lo = 0.15 * dur
    if first is not None:
        lo = max(8.0, float(first["end"]) - 2 if first.get("kind") == "intro" else 0.0)
    hi = min(dur - LENGTH - 10, 0.9 * dur)
    grid = [d for d in song.downbeats if lo <= d <= hi] or [
        float(x) for x in np.arange(lo, max(lo, hi), 0.5)
    ]
    found: list[tuple[float, float]] = []
    for start in grid:
        end = start + LENGTH
        i, j = int(start * _FPS), int(end * _FPS)
        w = whole[i:j]
        # no hole in the middle, and it speaks from the first moment
        if len(w) < LENGTH * _FPS - 2 or w.min() < loud - 14 or w[:6].mean() < loud - 11:
            continue
        if names_itself(song.title, lines, start, end):
            continue
        kinds: dict[str, float] = {}
        for x in song.sections:
            k = str(x.get("kind"))
            kinds[k] = kinds.get(k, 0.0) + max(
                0.0, min(end, float(x["end"])) - max(start, float(x["start"]))
            )
        suits = sum(fit.get(k, 0.0) * v for k, v in kinds.items()) / LENGTH if kinds else 0.4
        voice = float((parts[i:j, 0] > -30).mean())
        full = float((parts[i:j].max(axis=0) > -26).sum()) / 9
        at_part = any(abs(start - float(x["start"])) < 1.2 for x in song.sections)
        at_line = any(-0.25 <= at - start <= 0.9 for at, words in lines if words)
        z = suits + 0.25 * at_part + 0.2 * at_line + 0.25 * full
        z += 0.2 * voice if level != "hard" else -0.15 * voice
        z -= 0.02 * max(0.0, loud - float(w.mean()))
        found.append((z, start))
    if not found:
        return None
    found.sort(reverse=True)
    best = [s for z, s in found if z > found[0][0] - 0.12][:4]
    return round(rng.choice(best), 3)

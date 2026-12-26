"""The sound field of a song (design/code/screens/player.md, «Звук»): for every part, 20 times a
second, how loud it is to the ear and how its sound is spread between the ears (five zones); how
high it sits by pitch; when it can be heard at all under the other parts; the hits of the drums.

The live stage (measure.stage_frames) knew one level and one balance number per part, 10 times a
second: a wide part and a centred one looked the same, and a part that nobody can hear under the
rest had a place of its own. Checked with the owner on nine songs (design/proposals/sound-2026-12-26).

Like the rest of the service this only measures. What is a phantom, what a part is called and when
it has a lane is decided on the server (contexts/sound/field.py), so those rules can change without
another GPU pass; every phrase of a part therefore carries the numbers they need."""

from __future__ import annotations

import gzip
import json
import os
from collections.abc import Callable
from itertools import pairwise
from typing import Any

import numpy as np

from musix_sound.proto import stage

SR = stage.SR
FINE = 60  # fps of the envelopes: a hit is timed to 17 ms
FPS = 20
HOP = SR // FINE
WIN = 2048
BANDS = 30
CHANNELS = 6  # per part and frame: light, then the five zones from the left ear to the right
ZONES = np.array([-0.8, -0.4, 0, 0.4, 0.8], np.float32)
PARTS = {
    "vocals": ["vocals"],
    "kick": ["dr_kick"],
    "snare": ["dr_snare"],
    "toms": ["dr_toms"],
    "hh": ["dr_hh"],
    "cym": ["dr_crash", "dr_ride"],
    "bass": ["bass"],
    "guitar": ["guitar"],
    "piano": ["piano"],
    "other": ["other"],
}
DRUMS = ("kick", "snare", "toms", "hh", "cym", "drums")
HEARD = 0.34  # a part is heard where a third of all the sound of some band is its own
PHRASE_GAP = 2.0  # s: closer runs of a part are one phrase
COH_HOP = 1102  # 40 fps: the coherence frames of a phrase
COH_FRAMES = 400  # and at most so many of them


def _k_weight(f: np.ndarray) -> np.ndarray:
    """|H|² of the K-weighting of ITU-R BS.1770 at 44.1 kHz: the ear is keener up high."""
    z = np.exp(-2j * np.pi * f / SR)

    def h(b: list[float], a: list[float]) -> np.ndarray:
        num = b[0] + b[1] * z + b[2] * z**2
        return np.asarray(num / (a[0] + a[1] * z + a[2] * z**2))

    shelf = h([1.53512485958697, -2.69169618940638, 1.19839281085285], [1, -1.69065929318241, 0.73248077421585])
    high = h([1, -2, 1], [1, -1.99004745483398, 0.99007225036621])
    return np.asarray(np.abs(shelf * high) ** 2, np.float32)


def _bands(f: np.ndarray) -> np.ndarray:
    edge = np.geomspace(35, 16000, BANDS + 1)
    m = np.stack([(f >= a) & (f < b) for a, b in pairwise(edge)]).astype(np.float32)
    for i in range(BANDS):  # the lowest bands are narrower than a bin
        if not m[i].any():
            m[i, np.argmin(abs(f - np.sqrt(edge[i] * edge[i + 1])))] = 1
    return m


FREQ = np.fft.rfftfreq(WIN, 1 / SR)
K = _k_weight(FREQ)
BAND = _bands(FREQ)
HANN = (0.5 - 0.5 * np.cos(2 * np.pi * np.arange(WIN) / WIN)).astype(np.float32)
HANN /= HANN.sum()


def _fft(x: np.ndarray, starts: np.ndarray) -> np.ndarray:
    """[bins, frames] of a mono signal at the given sample positions; an int16 copy is scaled."""
    fr = np.lib.stride_tricks.sliding_window_view(x, WIN)[starts]
    if x.dtype == np.int16:
        fr = fr.astype(np.float32) / 32768
    return np.asarray(np.fft.rfft(fr * HANN, axis=1).T, np.complex64)


def _spectra(x: np.ndarray, n: int) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    """→ power by band [30, n], by zone [5, n], both ear-weighted, and by band at 60 fps."""
    k = FINE // FPS
    bands = np.zeros((BANDS, n * k), np.float32)
    zones = np.zeros((len(ZONES), n * k), np.float32)
    last = (x.shape[1] - WIN) // HOP + 1  # whole windows in the stem
    for a in range(0, min(n * k, max(0, last)), 1800):  # half a minute at a time
        at = np.arange(a, min(a + 1800, n * k, last))
        left, right = (np.abs(_fft(ch, at * HOP)) for ch in x)
        e = (left * left + right * right) * K[:, None]
        pan = np.clip((right - left) / (right + left + 1e-9), -0.8, 0.8)
        bands[:, at] = BAND @ e
        for j, c in enumerate(ZONES):
            zones[j, at] = (e * np.maximum(0, 1 - np.abs(pan - c) / 0.4)).sum(0)
    return bands.reshape(BANDS, n, k).mean(2), zones.reshape(len(ZONES), n, k).mean(2), bands


def _db(p: Any) -> Any:
    return 10 * np.log10(p + 1e-12)


def _runs(on: np.ndarray, gap: int, least: int) -> list[list[int]]:
    out: list[list[int]] = []
    for f in np.flatnonzero(on):
        if out and f - out[-1][1] <= gap:
            out[-1][1] = int(f) + 1
        else:
            out.append([int(f), int(f) + 1])
    return [s for s in out if s[1] - s[0] >= least]


def _phrases(segs: list[list[float]]) -> list[list[list[float]]]:
    out: list[list[list[float]]] = []
    for s in segs:
        if out and s[0] - out[-1][-1][1] < PHRASE_GAP:
            out[-1].append(s)
        else:
            out.append([s])
    return out


def _doubt(k: str, phrase: list[list[float]], mono: dict[str, np.ndarray]) -> tuple[float, float] | None:
    """What tells a leak of the separation from a part that plays: how loud the phrase is under
    the mix (dB), and how much its signal repeats another part's (coherence, 1 = the same sound)."""
    fr = SR / COH_HOP
    idx = np.unique(np.concatenate([np.arange(int(a * fr), max(int(a * fr) + 1, int(b * fr))) for a, b in phrase]))
    at = idx * COH_HOP
    at = at[at + WIN <= min(len(x) for x in mono.values())]
    if len(at) < 2:
        return None
    if len(at) > COH_FRAMES:
        at = at[:: len(at) // COH_FRAMES + 1]
    w = np.sqrt(K)[:, None]
    spec = {j: _fft(x, at) * w for j, x in mono.items()}
    power = {j: np.abs(z) ** 2 for j, z in spec.items()}
    level = _db(power[k].sum(0)) - _db(sum(p.sum(0) for p in power.values()))
    blocks = np.arange(0, len(at), 8)
    if len(at) - blocks[-1] < 3 and len(blocks) > 1:
        cut = int(blocks[-1])
        blocks = blocks[:-1]
    else:
        cut = len(at)

    def by_block(m: np.ndarray) -> np.ndarray:
        return np.asarray(np.add.reduceat((BAND @ m)[:, :cut], blocks, axis=1))

    mine = by_block(power[k])
    total = float(mine.sum())
    best = 0.0
    if total > 0 and cut >= 3:
        for j, z in spec.items():
            if j == k:
                continue
            c = spec[k] * z.conj()
            cross = by_block(c.real) ** 2 + by_block(c.imag) ** 2
            best = max(best, float((mine * cross / (mine * by_block(power[j]) + 1e-20)).sum()) / total)
    return float(np.percentile(level, 90)), best


def analyse(
    load: Callable[[str], np.ndarray | None], names: list[str], dur: float
) -> tuple[dict[str, Any], np.ndarray]:
    """→ (header, light[parts, 6, n] as uint8). `load(part)` gives a part's stereo samples; they
    are asked for one at a time and only a mono int16 copy stays, or a long song would not fit."""
    from scipy.ndimage import uniform_filter1d
    from scipy.signal import find_peaks

    n = int(dur * FPS)
    band: dict[str, np.ndarray] = {}
    zone: dict[str, np.ndarray] = {}
    env: dict[str, np.ndarray] = {}
    mono: dict[str, np.ndarray] = {}
    for k in names:
        x = load(k)
        if x is None:
            continue
        band[k], zone[k], fine = _spectra(x, n)
        if k in DRUMS:  # the cymbals' envelope is read above the bleed of the drums
            env[k] = _db(fine[(8 if k in ("hh", "cym") else 0) :].sum(0))
        mono[k] = np.clip(x.mean(0) * 32768, -32768, 32767).astype(np.int16)
    head: dict[str, Any] = dict(v=1, fps=FPS, n=n, parts=[])
    if not band or n < FPS:
        return head, np.zeros((0, CHANNELS, n), np.uint8)
    total = np.sum(list(band.values()), axis=0) + 1e-12
    ref = max(float(_db(b.sum(0).max())) for b in band.values())
    audible_floor = _db(total) > _db(total.max()) - 48
    light = []
    for k, b in band.items():
        lv = _db(b.sum(0)) - ref
        some = lv[lv > -60]
        top = float(np.percentile(some, 96)) if len(some) > FPS else -99.0
        if top < -45:
            continue
        drum = k in DRUMS
        share = uniform_filter1d(np.where(audible_floor, b / total, 0), 3, axis=1).max(0)
        hits = []
        if drum:
            loud = float(np.percentile(env[k], 99))
            peaks, _ = find_peaks(env[k], height=loud - 20, distance=4, prominence=5)
            for q in peaks:
                f = min(n - 1, int(q) // (FINE // FPS))
                if share[max(0, f - 1) : f + 2].max() >= HEARD:
                    z = zone[k][:, f]
                    pan = float((z * ZONES).sum() / (z.sum() + 1e-12) / 0.8)
                    force = float(np.clip((env[k][q] - loud + 20) / 20, 0.15, 1))
                    hits.append([round(int(q) / FINE, 3), round(force, 2), round(pan, 2)])
        runs = _runs((share >= HEARD) & (lv > top - 26), int(FPS * (1.2 if drum else 0.8)), 3)
        sec = sum(y - x for x, y in runs) / FPS
        if (drum and len(hits) < 4) or (not drum and sec < 3):
            continue
        on = np.zeros(n, bool)
        for x0, x1 in runs:
            on[x0:x1] = True
        if on.sum() < 10:
            continue
        shape = (b * on).sum(1)
        y = float((shape * np.arange(BANDS)).sum() / shape.sum() / (BANDS - 1))
        act = lv[on]
        hi = float(np.percentile(act, 97))
        lo = min(max(float(np.percentile(act, 8)), hi - 20), hi - 5)
        lit = np.where(on, 0.06 + 0.94 * np.clip((lv - lo) / (hi - lo), 0, 1) ** 1.25, 0) * np.clip(share / HEARD, 0, 1)
        place = zone[k] / (zone[k].sum(0) + 1e-12)
        whole = (zone[k] * on).sum(1)
        segs = [[round(x0 / FPS, 2), round(x1 / FPS, 2)] for x0, x1 in runs]
        phrases = []
        for ph in _phrases(segs):
            d = _doubt(k, ph, mono)
            if d is not None:
                secs = round(sum(y1 - y0 for y0, y1 in ph), 2)
                phrases.append([ph[0][0], ph[-1][1], secs, round(d[0], 1), round(d[1], 2)])
        head["parts"].append(dict(
            k=k, y=round(y, 3), lvl=round(top, 1), zones=[round(float(v), 2) for v in whole / whole.sum()],
            segs=segs, hits=hits, phrases=phrases,
        ))  # fmt: skip
        light.append(_pack(lit, place))
    return head, np.stack(light) if light else np.zeros((0, CHANNELS, n), np.uint8)


def _pack(lit: np.ndarray, place: np.ndarray) -> np.ndarray:
    """uint8[6, n]. The place is kept in 32 steps and stands still while the part is silent: the
    eye cannot tell, and the file is several times smaller."""
    out = np.empty((CHANNELS, len(lit)), np.uint8)
    out[0] = np.round(lit * 255)
    heard = np.flatnonzero(out[0])
    last = np.zeros(len(lit), int)
    if len(heard):
        last[heard] = heard
        last = np.maximum.accumulate(last)
        last[: heard[0]] = heard[0]
    out[1:] = np.round(np.round(place[:, last] * 32) * 255 / 32)
    return out


def pack(head: dict[str, Any], light: np.ndarray) -> bytes:
    """gzip(header as one line of JSON, a line feed, uint8[parts][6][n])."""
    line = json.dumps(head, ensure_ascii=False, separators=(",", ":")).encode()
    return gzip.compress(line + b"\n" + light.tobytes(), 6, mtime=0)  # the same track, the same bytes


def sound_field(work: str, dur: float) -> bytes:
    """The packed field of a track from the stems in `work` (after measure.move_808)."""
    parts = dict(PARTS)
    if not os.path.exists(os.path.join(work, "dr_kick.flac")):  # DrumSep failed: the drums as one part
        parts = {k: v for k, v in PARTS.items() if k not in DRUMS} | {"drums": ["drums"]}

    def load(k: str) -> np.ndarray | None:
        xs = [stage.load(p) for s in parts[k] if os.path.exists(p := os.path.join(work, f"{s}.flac"))]
        if not xs:
            return None
        m = min(x.shape[1] for x in xs)
        return np.asarray(sum(x[:, :m] for x in xs))

    head, light = analyse(load, list(parts), dur)
    p = os.path.join(work, "dense.json")
    if os.path.exists(p):
        with open(p) as f:
            head["synth"] = json.load(f)["synth"]
    return pack(head, light)

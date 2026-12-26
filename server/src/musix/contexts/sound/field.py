"""The sound field as a client draws it: the measured field (ml-sound's field.py) with the leaks
taken out, every part under an honest name, and the lanes: when each part stands on the screen.

The service only measures; these are the rules, settled with the owner on nine songs
(design/proposals/sound-2026-12-26), so a change here needs no new GPU pass:

- a flash of a part that is quiet and repeats another part is a leak of the separation, not
  music: it is not shown («всплывают на полсекунды» — 145 of 664 phrases were such);
- never a false name: a part the profile could not name is «высокий звук», not a guess;
- a lane stands exactly while its part plays: it opens just before the sound, closes after it,
  and is not opened for a stray hit."""

from __future__ import annotations

import gzip
import json
from collections.abc import Sequence
from dataclasses import dataclass
from typing import Any, Literal

import numpy as np
import numpy.typing as npt

from musix.contexts.sound import words as W

VIEW_VER = 1  # bump when these rules change: it is in the ETag
Cast = Literal["wide", "compact"]
Span = list[float]

SYNTH_SURE = 0.10  # the tagger on the packed "other" stem: under it «синты» is a guess
MIN_SEC = 3.5  # s a part plays in the whole song to be shown
MIN_LEVEL, MIN_TOMS = -34, -28  # dB under the loudest part
SEEN = 0.2  # a stroke lower than this does not read as sound
GAP = 3.0  # s: a pause shorter than this does not close the lane
LEAD, TAIL = 0.35, 0.8  # s: in place when the sound comes, gone after it has faded
SNAP = 1.2  # s: lanes that open or close this close to each other do it together
DRUMS = {"kick", "snare", "toms", "hh", "cym", "drums"}


@dataclass
class Part:
    k: str
    key: str
    label: str
    sure: bool  # False: heard, but only described
    y: float  # 0..1, low to high
    lvl: float
    zones: list[float]
    segs: list[Span]
    hits: list[list[float]]  # [t, force]
    lit: npt.NDArray[np.uint8]  # [n]
    place: npt.NDArray[np.uint8]  # [5, n]
    lanes: list[Span]


def _phantom(on: float, mix: float, coh: float) -> bool:
    """A leak: how long it sounds, how loud under the mix (dB), how much it repeats another part."""
    if on < 2:  # a flash has to prove itself
        return (
            mix < -20
            or (mix < -12 and (coh >= 0.5 or on < 0.3))
            or (on < 0.5 and mix < -9 and coh >= 0.5)
        )
    if on < 6:
        return mix < -24 or (mix < -16 and coh >= 0.5)
    return mix < -20 and coh >= 0.5  # quiet, but a sound of its own: stays


def _name(
    k: str, y: float, stage: dict[str, list[str]], synth: float | None
) -> tuple[str, str, bool]:
    """(key, label, sure): the profile's own name of the part, or a plain word for how it sounds."""
    names = stage.get("hats" if k in ("hh", "cym") else k)
    if k == "vocals":
        return "voice", W.NAMES["voice"], True
    if names and k == "other" and names == ["synths"] and (synth or 0) < SYNTH_SURE:
        names = None
    if names:
        if k in ("hh", "cym"):
            names = ["hihat" if k == "hh" else "cymbals"]
        return names[0], " и ".join(W.NAMES[n] for n in names), True
    if k in DRUMS:
        return "perc", W.HEARD["perc_high" if y >= 0.6 else "perc"], False
    return "sound", W.HEARD["high" if y >= 0.6 else "mid" if y >= 0.33 else "low"], False


def _runs(lit: npt.NDArray[np.uint8], fps: int) -> list[Span]:
    """The stretches of visible sound, joined over pauses under GAP: [start, end, s of sound]."""
    f = np.flatnonzero((lit / 255) ** 0.85 > SEEN)
    if not len(f):
        return []
    cut = np.flatnonzero(np.diff(f) - 1 >= GAP * fps) + 1
    return [[float(g[0]) / fps, float(g[-1] + 1) / fps, len(g) / fps] for g in np.split(f, cut)]


def _worth(k: str, r: Span) -> bool:
    """A drum has to keep playing; a voice or a melody may say one phrase."""
    long = r[1] - r[0]
    return long >= 4 if k in DRUMS else long >= 1.5 and r[2] >= 0.8


def _sparse(p: Part, fps: int) -> bool:
    r = _runs(p.lit, fps)
    stray = sum(x[2] for x in r if not _worth(p.k, x))
    return stray >= 0.2 * max(0.01, sum(x[2] for x in r))


def _merge(ps: Sequence[Part], key: str, label: str, k: str, y: float) -> Part:
    """One lane for several parts, each weighing in the place by how loud it is."""
    w = np.stack([p.lit * 10 ** (p.lvl / 40) for p in ps])  # [parts, n]
    place = (np.stack([p.place for p in ps]) * w[:, None]).sum(0) / (w.sum(0) + 1e-9)
    silent = w.sum(0) == 0
    place[:, silent] = ps[0].place[:, silent]
    return Part(
        k=k,
        key=key,
        label=label,
        sure=all(p.sure for p in ps),
        y=y,
        lvl=max(p.lvl for p in ps),
        zones=ps[-1].zones,
        segs=sorted(s for p in ps for s in p.segs),
        hits=sorted(h for p in ps for h in p.hits),
        lit=np.stack([p.lit for p in ps]).max(0),
        place=np.round(place).astype(np.uint8),
        lanes=[],
    )


def _drums(ps: list[Part]) -> tuple[str, str]:
    """The common name of several drums, true for each of them."""
    return ("snare", W.NAMES["drums"]) if all(p.sure for p in ps) else ("perc", W.HEARD["drums"])


def _join(parts: list[Part], fps: int) -> list[Part]:
    """A drum heard only in stray hits shares a lane with its kin."""
    for a, b in (("cym", "hh"), ("toms", "snare")):
        by = {p.k: p for p in parts}
        if a not in by or b not in by or not (_sparse(by[a], fps) or _sparse(by[b], fps)):
            continue
        two = [by[a], by[b]]
        if b == "hh":
            sure = all(p.sure for p in two)
            key, label = ("cymbals", W.NAMES["cymbals"]) if sure else ("perc", W.HEARD["drums"])
            one = _merge(two, key, label, b, max(p.y for p in two))
        else:
            one = _merge(two, *_drums(two), b, by[b].y)
        parts = [one if p is by[b] else p for p in parts if p is not by[a]]
    return parts


def _fold(parts: list[Part]) -> list[Part]:
    """The cast for a phone, at most seven rows: the kit is one, the cymbals are one, and two
    parts under one name are one."""
    kit = [p for p in parts if p.k in ("kick", "snare", "toms")]
    metal = [p for p in parts if p.k in ("hh", "cym")]
    same: dict[str, list[Part]] = {}
    for p in parts:
        if p.k not in DRUMS:
            same.setdefault(p.label, []).append(p)
    out = []
    for p in parts:
        g = kit if p in kit else metal if p in metal else same.get(p.label, [p])
        if len(g) < 2:
            out.append(p)
        elif p is g[0]:
            y = round(sum(q.y for q in g) / len(g), 3)
            if g is kit:
                out.append(_merge(g, *_drums(g), "snare", y))
            elif g is metal:
                key = "cymbals" if all(q.sure for q in g) else "perc"
                out.append(_merge(g, key, W.NAMES["cymbals"], "cym", y))
            else:
                out.append(_merge(g, p.key, p.label, p.k, y))
    return out


def _lanes(parts: list[Part], fps: int, dur: float) -> list[Part]:
    """Sets `lanes`; the parts that never earn one are left out."""
    for p in parts:
        p.lanes = [
            [max(0.0, r[0] - LEAD), min(dur, r[1] + TAIL)]
            for r in _runs(p.lit, fps)
            if _worth(p.k, r)
        ]
    # changes close to each other happen together: a lane may open a little early or close a
    # little late, never cut a sound
    ev = np.array(sorted({round(t, 2) for p in parts for x in p.lanes for t in x}))
    for p in parts:
        for x in p.lanes:
            x[0] = float(min(ev[(ev >= x[0] - SNAP) & (ev <= x[0])], default=x[0]))
            x[1] = float(max(ev[(ev >= x[1]) & (ev <= x[1] + SNAP)], default=x[1]))
        joined: list[Span] = []
        for a, b in p.lanes:
            if joined and a - joined[-1][1] < 0.8:
                joined[-1][1] = b
            else:
                joined.append([a, b])
        p.lanes = [[round(a, 2), round(b, 2)] for a, b in joined]
    return [p for p in parts if p.lanes]


def _parts(head: dict[str, Any], light: npt.NDArray[np.uint8], stage: list[Any]) -> list[Part]:
    fps = head["fps"]
    names = {x["stem"]: list(x["names"]) for x in stage}
    out = []
    for i, p in enumerate(head["parts"]):
        lit, segs, hits = light[i, 0].copy(), p["segs"], p["hits"]
        for a, b, on, mix, coh in p["phrases"]:
            if _phantom(on, mix, coh):
                lit[max(0, int(a * fps) - 1) : int(b * fps) + 2] = 0
                segs = [s for s in segs if s[1] <= a or s[0] >= b]
                hits = [h for h in hits if not a - 0.1 <= h[0] <= b + 0.1]
        if sum(b - a for a, b in segs) < MIN_SEC:
            continue
        if p["lvl"] <= (MIN_TOMS if p["k"] == "toms" else MIN_LEVEL):
            continue
        key, label, sure = _name(p["k"], p["y"], names, head.get("synth"))
        out.append(
            Part(
                k=p["k"],
                key=key,
                label=label,
                sure=sure,
                y=p["y"],
                lvl=p["lvl"],
                zones=p["zones"],
                segs=segs,
                hits=[h[:2] for h in hits],
                lit=lit,
                place=light[i, 1:],
                lanes=[],
            )
        )
    return out


def view(blob: bytes, stage: list[Any], cast: Cast) -> bytes:
    """What `/tracks/{id}/sound/field` serves: gzip(one line of JSON, a line feed,
    uint8[parts][6][n]) — per part its light and its five zones from the left ear to the right."""
    line, body = gzip.decompress(blob).split(b"\n", 1)
    head = json.loads(line)
    fps, n = head["fps"], head["n"]
    light = np.frombuffer(body, np.uint8).reshape(len(head["parts"]), 6, n)
    parts = _lanes(_join(_parts(head, light, stage), fps), fps, n / fps)
    if cast == "compact":
        parts = _lanes(_fold(parts), fps, n / fps)
    out = dict(
        fps=fps,
        n=n,
        parts=[
            dict(
                k=p.k,
                key=p.key,
                label=p.label,
                sure=p.sure,
                y=p.y,
                zones=p.zones,
                since=p.segs[0][0],
                lanes=p.lanes,
                hits=p.hits,
            )
            for p in parts
        ],
    )
    data = b"".join(p.lit.tobytes() + p.place.tobytes() for p in parts)
    head_line = json.dumps(out, ensure_ascii=False, separators=(",", ":")).encode()
    return gzip.compress(head_line + b"\n" + data, 6, mtime=0)

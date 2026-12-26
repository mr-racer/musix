"""Measures → the sound profile (spec §8). A pure function of `sound_analysis.measures`,
the Genius page data and nothing else: no GPU, no audio, milliseconds per track, so every
threshold here changes with a server deploy and a `sound:derive_backfill`.

It is the research prototype's word and scale logic, ported line for line so prod says
what the owner reviewed (`/mnt/data/tmp/sound-stage/`):
- `report3.describe` / `report3.run` → `view()`: placement numbers, width/echo words, lanes;
- `demo4/features5.py` → `features()`: the three scales with facets, calibrated instrument
  claims, tempo words, moments, traits. Where features5 read a stem or the mix, it reads
  the number ml-sound stored in `measures.extra` under the same name.

`features()` keeps the prototype's Russian strings, so its output can be compared with the
prototype's `feat5/<k>.json` as it is; `profile()` turns them into the stored keys."""

from __future__ import annotations

import base64
import itertools
import math
import re
from dataclasses import dataclass, field
from typing import Any

import numpy as np

from musix.contexts.sound import words as W

# v2: the stage's names (owner's per-stem review, 2026-10-25), bass rules, no vocal gender
# v3: moments are the turns of the whole mix, no instrument entries (2026-12-26)
# v4: instruments are heard by several tags at once and checked against the credits (2026-12-26)
DERIVE_VER = 4


@dataclass(frozen=True)
class Genius:
    """What derive reads of the Genius song page (song_tags / song_credits / song_relations)."""

    tags: list[str] = field(default_factory=list)
    credits: dict[str, list[str]] = field(default_factory=dict)
    samples: list[str] = field(default_factory=list)
    remix: bool = False  # the page credits the players of the original, not of this recording


def _f16(s: str) -> np.ndarray:
    return np.frombuffer(base64.b64decode(s), "<f2").astype(np.float32)


def _f32(s: str) -> np.ndarray:
    return np.frombuffer(base64.b64decode(s), "<f4").astype(np.float32)


def clip01(x: float) -> float:
    return float(min(1.0, max(0.0, x)))


def lin(x: float, lo: float, hi: float) -> float:
    """Fixed linear map: lo -> 0, hi -> 1 (bounds are constants, never fitted to the library)."""
    return clip01((x - lo) / (hi - lo))


# ── report3: placement numbers and the scene words ───────────────────────────

STEMS = ["vocals", "drums", "bass", "guitar", "piano", "other"]
STEM_NAMES = {
    "vocals": "голос",
    "drums": "барабаны",
    "bass": "бас",
    "guitar": "гитара",
    "piano": "клавишные",
    "other": "синты и прочее",
}
TAIL_REF = {"vocals": (-34, -20), "drums": (-40, -26), "bass": (-70, -40)}
TAIL_DEF = (-38, -22)
# typical 85 % roll-off of a close, bright hit per drum voice (Hz): duller reads as farther away
ROLL_REF = {"snare": 9000, "hh": 13000, "cym": 12000, "toms": 5000, "vocals": 7000}


def _onset_depth(o: dict[str, Any] | None, part: str) -> tuple[float | None, float | None]:
    """0..1 from the attack measures; None when there were too few clean hits to trust."""
    if not o or o["n_hits"] < 6 or o["tail_db"] is None:
        return None, None
    tail = clip01(
        (o["tail_db"] + 32) / 20
    )  # -32 dB after 150 ms = dry, -12 dB = rings on in a room
    dull = 1 - clip01(((o["crest_db"] or 8) - 8) / 10)  # 18 dB crest = sharp, close; 8 dB = smeared
    ref = ROLL_REF.get(part)
    dark = clip01((ref - o["rolloff"]) / ref * 2) if ref else 0.0
    return 0.55 * tail + 0.25 * dull + 0.2 * dark, tail


def _merge_segs(segs: list[list[float]], gap: float = 1.0) -> list[list[float]]:
    out: list[list[float]] = []
    for a, b in sorted(segs):
        if out and a - out[-1][1] <= gap:
            out[-1][1] = max(out[-1][1], b)
        else:
            out.append([a, b])
    return [[round(a, 1), round(b, 1)] for a, b in out]


def describe(an: dict[str, Any]) -> dict[str, Any]:
    """report3.describe without the sentences (the review page's prose): the numbers and the
    word choices the profile keeps."""
    st, parts = an["st"], an["parts"]
    stems = [s for s in STEMS if s in st and s != "drums"] + (
        ["drums"] if "drums" in st and not parts else []
    )
    voices = stems + list(parts)
    loud = {s: st[s]["loud_a_db"] for s in stems}
    loud.update({p: parts[p]["st"]["loud_a_db"] for p in parts})
    nb = [v for v in voices if v != "bass"]
    ref = max(loud[v] for v in nb) if nb else 0
    place = {}
    for v in voices:
        p = st[v] if v in st else parts[v]["st"]
        quiet = clip01((ref - p["loud_a_db"]) / 15)
        dry, wetr = TAIL_REF.get(v if v in st else "drums", TAIL_DEF)
        rev = clip01((p["tail_db"] - dry) / (wetr - dry))
        conf = clip01(p["release_frames"] / 200)
        rev = conf * rev + (1 - conf) * clip01((p["steady_amb"] - 0.03) / 0.25)
        od, tail = _onset_depth(p.get("onset"), v)
        if v == "vocals" and an["vwet"] is not None:
            depth = 0.65 * clip01((an["vwet"] - 0.1) / 0.8) + 0.35 * quiet
            echo_v = clip01((an["vwet"] - 0.1) / 0.8)
        elif v in parts:
            # a drum voice: the hit tells more than the stereo tail (claps ring in a mono reverb)
            depth = (
                (0.55 * od + 0.2 * rev + 0.25 * quiet)
                if od is not None
                else (0.45 * rev + 0.1 * clip01((p["steady_amb"] - 0.03) / 0.3) + 0.45 * quiet)
            )
            echo_v = max(rev, tail or 0)
        else:
            base = 0.45 * rev + 0.1 * clip01((p["steady_amb"] - 0.03) / 0.3) + 0.45 * quiet
            depth = 0.75 * base + 0.25 * od if od is not None else base
            echo_v = max(rev, 0.8 * (tail or 0))
        ms = p.get("ms") or {}
        side = clip01(((ms.get("high", 0) + ms.get("air", 0)) / 2 - 0.05) / 0.3)
        # the side signal widens pads, guitars, cymbals; a voice and a kick keep the v2 measure
        width = p["spread"] + 0.5 * p["steady_amb"]
        if v not in ("vocals", "kick", "bass"):
            width = max(width, 0.8 * side)
        width = min(1.0, width)
        prt = p.get("parts", [])
        prom = clip01(1 + (p["loud_a_db"] - ref) / 22) if v != "bass" else 0.5
        ext = min(
            1.0,
            max(
                abs(p["center"]) + 1.4 * p["spread"],
                2 * p["steady_amb"],
                side,
                max([abs(q["pan"]) * min(1.0, 0.5 + q["presence"]) for q in prt] or [0]),
            ),
        )
        place[v] = dict(
            pan=prt[0]["pan"] if prt else p["center"],
            depth=float(depth),
            width=width,
            parts=prt,
            rev=echo_v,
            prom=prom,
            ext=ext,
        )
    if nb:
        pans = [
            q["pan"]
            for v in nb
            if place[v]["prom"] >= 0.4
            for q in (place[v]["parts"] or [{"pan": place[v]["pan"]}])
        ]
        span = clip01((max(pans) - min(pans)) / 2) if pans else 0.0
        mms = an["mix_ms"]
        sidew = clip01(((mms["high"] + mms["air"]) / 2 - 0.05) / 0.3)
        emax = max(place[v]["ext"] * (0.35 + 0.65 * place[v]["prom"]) for v in nb)
        width10 = 10 * (0.4 * span + 0.35 * sidew + 0.25 * emax)
        dd = np.array([place[v]["depth"] for v in nb])
        depth10 = 10 * (
            0.5 * clip01((dd.max() - dd.min()) / 0.8) + 0.5 * clip01(float(dd.mean()) / 0.4)
        )
    else:
        width10 = depth10 = 0.0
    others = [place[v]["rev"] for v in nb if v != "vocals"]
    vrev = place["vocals"]["rev"] if "vocals" in place else (np.mean(others) if others else 0)
    echo = 0.6 * vrev + 0.4 * (float(np.mean(others)) if others else vrev)
    echo_w = (
        "почти без эха"
        if echo < 0.2
        else "немного эха"
        if echo < 0.4
        else "заметное эхо"
        if echo < 0.6
        else "много эха, как в зале"
    )
    space = 0.5 * width10 / 10 + 0.5 * depth10 / 10
    width_w = (
        "узкая, почти моно"
        if width10 < 2.5
        else "средняя"
        if width10 < 4.5
        else "широкая"
        if width10 < 7
        else "очень широкая, от колонки до колонки"
    )
    names, pn = an["names"], an["part_names"]
    out_stems = []
    for v in voices:
        p = place[v]
        nm = pn[v] if v in parts else (names.get(v) or STEM_NAMES[v])
        out_stems.append(
            dict(
                stem=v, name=nm, pan=p["pan"], depth=p["depth"], width=p["width"], parts=p["parts"]
            )
        )
    return dict(
        width10=round(width10, 1),
        depth10=round(depth10, 1),
        width_w=width_w,
        echo=round(float(echo), 2),
        echo_w=echo_w,
        space=round(space, 2),
        stems=out_stems,
    )


def view(an: dict[str, Any]) -> dict[str, Any]:
    """report3.run: the analysis plus describe(), with the lanes the review page drew."""
    L, names, pn = an["lanes"], an["names"], an["part_names"]
    lanes = [("vocals", names["vocals"], L["vocals"])]
    lanes += [
        ("kick", "бочка", L["kick"]),
        ("snare", pn.get("snare", "малый барабан"), L["snare"]),
        ("hh", "тарелки", L["hats"]),
    ]
    lanes += [("bass", names["bass"], L["bass_all"])]
    for s in ("guitar", "piano", "other"):
        fl = an["inst_lanes"].get(s) or {}
        if fl:
            for fam, segs in fl.items():
                lanes.append((s, fam, _merge_segs(segs, 2.6)))
        else:
            lanes.append((s, names[s], L.get(s, [])))
    return dict(
        dur=an["res"]["dur"],
        tempo=an["tempo"],
        sections=an["sections"],
        sec_source=an["sec_source"],
        lanes=[
            dict(stem=s, name=n, segs=[[round(a, 1), round(b, 1)] for a, b in segs])
            for s, n, segs in lanes
            if segs
        ],
        loud=an["loud"],
        vwet=an["vwet"],
        per_section=an["per_section"],
        names=dict(names),
        **describe(an),
    )


# ── features5: helpers ────────────────────────────────────────────────────────

DRUM_LANES = ("kick", "snare", "hh")
MELODIC = ("guitar", "piano", "other")
GENERIC = {"синты и прочее", "клавишные", "лид-партия", "бас", "вокал", "голос", "барабаны"}

# AudioSet classes that are not instruments or voices: a confident one inside a song is an
# unusual sound (bury a friend's dentist drill). 10 s windows only (3 s windows give garbage).
ODD_SOUNDS = [
    "Dental drill, dentist's drill",
    "Drill",
    "Power tool",
    "Breathing",
    "Whispering",
    "Gasp",
    "Laughter",
    "Baby cry, infant cry",
    "Siren",
    "Gunshot, gunfire",
    "Explosion",
    "Glass",
    "Shatter",
    "Clock",
    "Tick-tock",
    "Tick",
    "Typing",
    "Camera",
    "Door",
    "Knock",
    "Footsteps",
    "Water",
    "Rain",
    "Thunder",
    "Wind noise (microphone)",
    "Bird",
    "Dog",
    "Car",
    "Vehicle",
    "Telephone",
    "Ringtone",
    "Alarm",
    "Static",
    "White noise",
    "Pink noise",
    "Sine wave",
    "Chirp tone",
    "Beep, bleep",
    "Heart sounds, heartbeat",
    "Whoosh, swoosh, swish",
    "Zipper (clothing)",
    "Coin (dropping)",
    "Cash register",
    "Slam",
    "Squeak",
    "Creak",
    "Mechanisms",
    "Ratchet, pawl",
    "Chainsaw",
    "Hammer",
    "Crumpling, crinkling",
    "Television",
    "Radio",
    "Cough",
    "Sneeze",
    "Snoring",
    "Burping, eructation",
    "Crowd",
    "Applause",
    "Cheering",
    "Children shouting",
    "Screaming",
    "Arrow",
    "Boing",
    "Writing",
    "Frog",
    "Cricket",
    "Insect",
    "Horse",
    "Cat",
]
ODD_RU = {
    "Dental drill, dentist's drill": "бормашина",
    "Drill": "дрель",
    "Power tool": "электроинструмент",
    "Breathing": "дыхание",
    "Whispering": "шёпот",
    "Gasp": "вздох",
    "Laughter": "смех",
    "Siren": "сирена",
    "Gunshot, gunfire": "выстрелы",
    "Explosion": "взрыв",
    "Glass": "стекло",
    "Shatter": "звон бьющегося",
    "Clock": "часы",
    "Tick-tock": "тиканье",
    "Tick": "щелчки",
    "Typing": "печать на клавиатуре",
    "Camera": "затвор камеры",
    "Door": "дверь",
    "Knock": "стук",
    "Footsteps": "шаги",
    "Water": "вода",
    "Rain": "дождь",
    "Thunder": "гром",
    "Bird": "птицы",
    "Dog": "собака",
    "Car": "машина",
    "Vehicle": "транспорт",
    "Telephone": "телефон",
    "Ringtone": "рингтон",
    "Alarm": "сигнал",
    "Static": "радиошум",
    "White noise": "шум",
    "Pink noise": "шум",
    "Sine wave": "чистый тон",
    "Chirp tone": "свист тона",
    "Beep, bleep": "писк",
    "Heart sounds, heartbeat": "сердцебиение",
    "Whoosh, swoosh, swish": "свист пролёта",
    "Cash register": "касса",
    "Coin (dropping)": "монеты",
    "Slam": "хлопок двери",
    "Squeak": "скрип",
    "Creak": "скрип",
    "Mechanisms": "механизм",
    "Crowd": "толпа",
    "Applause": "аплодисменты",
    "Cheering": "крики толпы",
    "Screaming": "крик",
    "Cough": "кашель",
    "Television": "телевизор",
    "Radio": "радио",
}
MASS_RU = {
    "Groan": "стоны",
    "Sigh": "вздохи",
    "Gasp": "вздохи",
    "Breathing": "дыхание",
    "Whispering": "шёпот",
    "Throbbing": "пульсирующий гул",
    "Heart murmur": "звук сердцебиения",
    "Heart sounds, heartbeat": "звук сердцебиения",
    "Sine wave": "чистый тон",
    "Ringtone": "писк как у рингтона",
    "Fire alarm": "сирена",
    "Siren": "сирена",
    "Smoke detector, smoke alarm": "сирена",
    "Vehicle": "шум мотора",
    "Laughter": "смех",
    "Grunt": "кряхтение",
    "Zing": "свист",
    "Electronic tuner": "писк",
    "Battle cry": "крики",
    "Basketball bounce": "удары мяча",
    "Gunshot, gunfire": "выстрелы",
    "Explosion": "взрыв",
    "Glass": "стекло",
    "Clock": "часы",
    "Tick-tock": "тиканье",
}


def _lane_mask(segs: list[list[float]], dur: float, fps: int = 2) -> np.ndarray:
    m = np.zeros(int(dur * fps) + 1, bool)
    for a, b in segs:
        m[int(a * fps) : int(b * fps) + 1] = True
    return m


def _clean(
    segs: list[list[float]], gap: float = 4.0, min_len: float = 4.0
) -> list[tuple[float, float]]:
    """Merge lane pieces closer than `gap`, drop pieces shorter than `min_len`."""
    out: list[list[float]] = []
    for a, b in sorted(segs):
        if out and a - out[-1][1] < gap:
            out[-1][1] = max(out[-1][1], b)
        else:
            out.append([a, b])
    return [(a, b) for a, b in out if b - a >= min_len]


def _inner_section_loud(o: dict[str, Any]) -> list[tuple[dict[str, Any], float]]:
    """(section, median loudness dB) for sections of 6+ s, without intro/outro and the first
    and last section (a quiet intro going into verse 1 is not a "turn")."""
    loud = np.array(o["loud"], float)
    out = []
    for s in o["sections"][1:-1]:
        if s["kind"] in ("intro", "outro") or s["end"] - s["start"] < 6:
            continue
        seg = loud[int(s["start"] * 2) : int(s["end"] * 2)]
        if len(seg):
            out.append((s, float(np.median(seg))))
    return out


def tempo_words(t: dict[str, Any]) -> str:
    """Speed in words from the felt pulse AND how busy the beat is: a slow pulse with 2+ drum
    hits a beat feels brisk (Power, 75 BPM pulse, 2.8 hits a beat, is «бодрый, напористый»,
    the owner 2026-10-18). Sheet-music bands: «быстрый» from 140."""
    felt, hpb, sync = t.get("felt") or 0, t.get("hits_per_beat") or 0, t.get("sync") or 0
    if not felt:
        return str(t.get("words") or "без чёткого ритма")
    if (t.get("words") or "").startswith("свободный"):
        return str(t["words"])
    pace = felt * (1.5 if hpb >= 2.0 else 1.0)
    speed = (
        "медленный"
        if pace < 70
        else "неспешный"
        if pace < 90
        else "средний"
        if pace < 110
        else "бодрый"
        if pace < 140
        else "быстрый"
    )
    # a second word only on clear evidence: the hit count behind «размеренный» misses rock hi-hats
    feel = "напористый" if pace >= 100 and hpb >= 1.8 else "качающий" if sync > 0.35 else ""
    return f"{speed}, {feel}" if feel else speed


# An instrument is named when the tagger hears it; the credits only move the bar, never name
# alone. Guitar and piano: the tagger's p95 on their stem (gt.json, precision >= 90 %, 2026-10-18).
# Strings and winds: one tag was not enough — of the songs with a full line-up on Genius it
# named strings right in 46 % and winds in 56 %. HEAR adds what else the tagger hears in the
# song (1661 line-ups, artists held out, 2026-12-26): 69 % and 66 % at a like number of names,
# and more in truth, since Genius leaves players out (the sax of Smooth Operator).
CLAIM = {"guitar": 0.205, "brass": 0.392, "piano": 0.255, "woodwind": 0.113}
CREDITED = {"guitar": 0.05, "piano": 0.12}  # the bar when the credits name a player
HEAR: dict[str, tuple[float, dict[str, float]]] = {
    "strings": (
        1.192,
        {
            "str95": 0.44,
            "str95_mix": 0.185,
            "str75": 0.429,
            "ww95": -0.236,
            "gtr": -0.248,
            "keys": 0.152,
        },
    ),
    "winds": (
        -0.131,
        {"br95": 0.513, "ww95": 0.082, "gtr_mix": -0.257, "wind95": 0.292, "gtr": 0.126},
    ),
}
# P(credited | sound) that names the family: the credits name a player / say nothing certain /
# list a full line-up without one
HEAR_BAR = {"strings": (0.12, 0.45, 0.6), "winds": (0.12, 0.4, 0.5)}
FULL_LINEUP = 4  # instrument families in the credits: a missing one is probably not there
# kit tags minus machine tags; between the bars just «барабаны». (machine, live) bars: a credited
# drummer needs a clear machine sound to be overruled (SexyBack, not Brothers in Arms), and
# programming without a drummer a clear kit
DRUMS_BARS = {"kit": (-0.2, 0.0), "none": (-0.065, 0.069), "programmed": (-0.03, 0.15)}
FAM_STEM = {
    "guitar": "guitar",
    "piano": "piano",
    "organ": "other",
    "strings": "other",
    "brass": "other",
    "woodwind": "other",
    "synth": "other",
    "bass_guitar": "bass",
}


def _claim_score(ev: dict[str, Any], shares: dict[str, float], fam: str) -> float:
    """calib.score(mode='stem')."""
    gate = shares.get(FAM_STEM[fam], 1.0)
    return float(ev[fam][1] * (1.0 if gate >= 0.01 else 0.3))


@dataclass(frozen=True)
class LineUp:
    """Who the credits say plays: families of CREDIT_FAMILY and what is known of the drums."""

    families: frozenset[str] = frozenset()
    drums: str = "none"  # kit | programmed | none

    @property
    def full(self) -> bool:
        return len(self.families & PLAYERS) >= FULL_LINEUP

    def level(self, *fam: str) -> int:
        """Index of the bar: 0 credited, 1 unknown, 2 a full line-up without it."""
        return 0 if self.families & set(fam) else 2 if self.full else 1


def line_up(g: Genius) -> LineUp:
    if g.remix:
        return LineUp()
    roles = [
        r
        for r in (x.lower() for x in g.credits if x)
        if "engineer" not in r and "producer" not in r
    ]
    kit = any(
        re.fullmatch(r"((live|acoustic|additional) )?drums|drum kit|drummer", r) for r in roles
    )
    prog = any(re.search(r"program|drum machine|808|beat|sampl|electronics", r) for r in roles)
    drums = "kit" if kit and not prog else "programmed" if prog and not kit else "none"
    return LineUp(frozenset(credit_families(g)), drums)


def heard(ev: dict[str, Any], win: dict[str, dict[str, np.ndarray]]) -> dict[str, float]:
    """P(family | the tags of the whole song) for HEAR's families."""

    def w(stem: str, group: str) -> float:
        x = win.get(stem, {}).get(group)
        return float(np.percentile(x, 75)) if x is not None and len(x) else 0.0

    x = {
        "str75": ev["strings"][0],
        "str95": ev["strings"][1],
        "str95_mix": ev["strings"][3],
        "br95": ev["brass"][1],
        "ww95": ev["woodwind"][1],
        "wind95": max(ev["brass"][1], ev["woodwind"][1]),
        "gtr": w("other", "guitar"),
        "gtr_mix": w("mix", "guitar"),
        "keys": w("other", "kb"),
    }
    lg = {k: math.log(max(float(v), 1e-4)) for k, v in x.items()}
    return {
        f: 1 / (1 + math.exp(-(b + sum(c * lg[k] for k, c in cs.items()))))
        for f, (b, cs) in HEAR.items()
    }


def calibrated_names(
    o: dict[str, Any],
    ev: dict[str, Any],
    shares: dict[str, float],
    win: dict[str, dict[str, np.ndarray]],
    who: LineUp,
) -> list[str]:
    n = o["names"]
    sc = {f: _claim_score(ev, shares, f) for f in ("guitar", "brass", "piano", "woodwind")}
    # the raw score stays the ranker's feature (claim.strings); the name goes by `p`
    sc["strings"] = max(_claim_score(ev, shares, "strings"), ev["strings"][3] * 0.6)
    p = heard(ev, win)
    if shares.get("other", 1.0) < 0.01:
        p = dict.fromkeys(p, 0.0)
    fam = who.families
    n["guitar"] = (
        "гитара" if sc["guitar"] >= (CREDITED if "гитара" in fam else CLAIM)["guitar"] else None
    )
    if n.get("piano") in ("пианино", "электропиано", "клавишные"):
        n["piano"] = (
            n["piano"]
            if sc["piano"] >= (CREDITED if "клавишные" in fam else CLAIM)["piano"]
            else None
        )
    strings = p["strings"] >= HEAR_BAR["strings"][who.level("струнные")]
    winds = p["winds"] >= HEAR_BAR["winds"][who.level("медные", "деревянные")]
    if "деревянные" in fam and sc["woodwind"] >= CLAIM["woodwind"]:
        winds = True  # a credited sax the tagger hears; HEAR leans on the brass tag
    colours = ["струнные"] if strings else []
    if winds:
        # which winds: the credits where they tell, else the tags; woodwind alone is never
        # claimed by ear (synth leads tag as woodwind)
        brass, wood = "медные" in fam, "деревянные" in fam
        if brass == wood:
            wood = sc["woodwind"] >= CLAIM["woodwind"]
            brass = True
        colours.append(
            "духовые" if brass and wood else "медные духовые" if brass else "деревянные духовые"
        )
    n["other"] = " и ".join(colours) if colours else ("синты и прочее" if n.get("other") else None)
    d = (ev["drums_live"][0] + ev["drums_live"][1]) / 2
    machine, live = DRUMS_BARS[who.drums]
    n["drums"] = "живые барабаны" if d >= live else "драм-машина" if d <= machine else "барабаны"
    o["claim_scores"] = {f: round(v, 3) for f, v in sc.items()} | {"drums_live": round(d, 3)}
    return [f for f, on in (("strings", strings), ("brass", winds)) if on]


class WindowTags:
    """Per-stem tag groups on 10 s windows (hop 2.5 s): what a stem sounds like at a moment."""

    def __init__(self, extra: dict[str, Any]) -> None:
        self.starts = np.asarray(extra["win_starts"], float)
        self.z = {s: {g: _f16(v) for g, v in gs.items()} for s, gs in extra["win"].items()}

    def ev(self, stem: str, group: str, t0: float, t1: float) -> float:
        """Strongest probability of the group on `stem` over the windows starting in [t0, t1]."""
        w = np.where((self.starts >= t0) & (self.starts <= t1))[0]
        if not len(w) or stem not in self.z or group not in self.z[stem]:
            return 0.0
        return float(self.z[stem][group][w].max())


ORCH_RU = {"strings": "струнные", "brass": "духовые"}


def orchestral_peaks(
    wt: WindowTags, lanes: dict[str, Any], claimed: list[str], thr: float = 0.15
) -> list[dict[str, Any]]:
    """When a claimed colour (strings, brass) comes in: the first 10 s window where its family
    reaches `thr` on the mix or the "other" stem, moved to the start of an "other" lane piece
    inside that window when there is one."""
    out = []
    for fam in claimed:
        cols = [wt.z[s][fam] for s in ("mix", "other") if s in wt.z and fam in wt.z[s]]
        if not cols:
            continue
        col = np.maximum(*cols) if len(cols) == 2 else cols[0]
        hit = np.where(col >= thr)[0]
        if not len(hit):
            continue
        t0 = float(wt.starts[int(hit[0])])
        inside = [a for a, b in lanes.get("other", []) if t0 <= a <= t0 + 10]
        out.append(
            dict(t=inside[0] if inside else t0 + 5, ru=ORCH_RU[fam], p=round(float(col.max()), 2))
        )
    return out[:2]


def _attack_rate(counts: list[int] | None, mask: np.ndarray, fps: int = 2) -> float:
    """Clear attacks per second while the stem plays (features5.attack_rate on binned onsets)."""
    if counts is None or mask.sum() < 20:
        return 0.0
    c = np.asarray(counts)[: len(mask)]
    return float(c[mask[: len(c)]].sum() / (mask.sum() / fps))


# ── features5: the three scales ──────────────────────────────────────────────


def spaciousness(o: dict[str, Any], active: set[str]) -> tuple[int, dict[str, int]]:
    width = o["width10"] / 10.0
    pans = [
        s["pan"]
        for s in o["stems"]
        if s["stem"] in active and s["stem"] not in ("vocals", "bass", "kick")
    ]
    spread = lin((max(pans) - min(pans)) if len(pans) >= 2 else 0.0, 0.1, 1.0)
    space = clip01(0.5 * o["space"] + 0.5 * o["echo"])
    facets = {"width": width, "spread": spread, "echo": space}
    total = 0.4 * width + 0.2 * spread + 0.4 * space
    return round(100 * total), {k: round(100 * v) for k, v in facets.items()}


# Genius credit roles -> instrument family (only roles that put a sound on the record)
CREDIT_FAMILY = [
    (r"vocal samples", "семплы голоса"),
    (r"keyboard|piano|synth|organ", "клавишные"),
    (r"guitar", "гитара"),
    (r"^bass$|bass guitar", "бас"),
    (r"drum|percussion|handclap", "ударные"),
    (r"cello|violin|viola|string|orchestra|conductor", "струнные"),
    (r"brass|trumpet|trombone|horn", "медные"),
    (r"woodwind|flute|sax|clarinet", "деревянные"),
    (r"scratch|turntable", "скретчи"),
    (r"background vocals|additional vocals", "бэк-вокал"),
]


PLAYERS = frozenset({"клавишные", "гитара", "бас", "ударные", "струнные", "медные", "деревянные"})


def credit_families(g: Genius) -> list[str]:
    fam: list[str] = []
    for role in g.credits:
        r = (role or "").lower()
        if r.startswith("video") or "engineer" in r or "producer" in r:
            continue
        for rx, name in CREDIT_FAMILY:
            if re.search(rx, r) and name not in fam:
                fam.append(name)
    return fam


def technicality(
    o: dict[str, Any], extra: dict[str, Any], lanes: dict[str, Any], dur: float, g: Genius
) -> tuple[int, dict[str, int], dict[str, Any], float]:
    fps = 2
    fill = extra.get("fill")
    masks = {s: _lane_mask(segs, dur, fps) for s, segs in lanes.items()}
    layer_lanes = [
        s for s in masks if s in ("vocals", "bass", "guitar", "piano", "other", *DRUM_LANES)
    ]
    count = np.zeros(int(dur * fps) + 1, int)
    for s in layer_lanes:
        count += masks[s]
    playing = count > 0
    mean_layers = float(count[playing].mean()) if np.any(playing) else 0.0
    distinct = len([s for s in layer_lanes if masks[s].sum() / fps >= 8])
    named = len({n for s, n in o["names"].items() if n not in GENERIC and s != "vocals"})
    # layers: stems that play at once tell only part of it; the density of the spectrum (owner
    # on Power: "плотность всего в звуке") and the credited line-up add what stems cannot count
    fams = credit_families(g)
    parts = [
        (0.35, lin(mean_layers, 2.5, 6.5)),
        (0.15, lin(distinct, 5, 9)),
        (0.1, lin(named, 0, 5)),
    ]
    if fill is not None:
        parts.append((0.2, lin(fill, 0.15, 0.38)))
    if fams:
        parts.append((0.2, lin(len(fams), 2, 7)))
    layers = sum(w * v for w, v in parts) / sum(w for w, _ in parts)
    samples = len(g.samples)

    # sound work: different treatment per part and movement between sections
    st = [s for s in o["stems"] if s["stem"] in masks and masks[s["stem"]].sum() / fps >= 8]
    wstd = float(np.std([s["width"] for s in st])) if len(st) > 2 else 0.0
    dstd = float(np.std([s["depth"] for s in st])) if len(st) > 2 else 0.0
    ps = o["per_section"]
    # `and wets`: 3+ sections with no wet reading at all gave np.std([]) = NaN, which Postgres
    # refuses in jsonb (one track looped through 28 batches); every other track keeps its number
    wets = [p["wet"] for p in ps if p.get("wet") is not None]
    wet_std = float(np.std(wets)) if len(ps) > 2 and wets else 0.0
    move = (
        float(np.std([p["center"] for p in ps]) + np.std([p["spread"] for p in ps]))
        if len(ps) > 2
        else 0.0
    )
    sound_work = (
        0.3 * lin(wstd, 0.1, 0.4)
        + 0.25 * lin(dstd, 0.08, 0.3)
        + 0.3 * lin(wet_std, 0.05, 0.45)
        + 0.15 * lin(move, 0.03, 0.4)
    )
    # building a track out of several samples is sound work too (Power: 4 samples)
    if samples:
        sound_work = 0.75 * sound_work + 0.25 * lin(samples, 0, 4)

    # performance: how busy the playing is, and the groove
    rates = {}
    for s in ("bass", *MELODIC):
        if s in masks:
            rates[s] = _attack_rate(extra["onsets2"].get(s), masks[s], fps)
    t = o["tempo"]
    drums_hps = (t.get("hits_per_beat") or 0) * (t.get("felt") or 0) / 60.0
    top_mel = max(rates.values()) if rates else 0.0
    perf = (
        0.4 * lin(drums_hps, 0.7, 3.5)
        + 0.4 * lin(top_mel, 0.5, 3.5)
        + 0.2 * lin(t.get("sync") or 0, 0.05, 0.35)
    )

    # development: part kinds, entries per minute on cleaned lanes, loudness contrast
    kinds = len({s["kind"] for s in o["sections"]})
    edges = sum(len(_clean(segs)) for s, segs in lanes.items() if s in layer_lanes)
    edges_pm = edges / max(1.0, dur / 60)
    sl = [v for _, v in _inner_section_loud(o)]
    loud_std = float(np.std(sl)) if len(sl) > 2 else 0.0
    develop = (
        0.3 * lin(kinds, 3, 7) + 0.35 * lin(edges_pm, 1.0, 5.0) + 0.35 * lin(loud_std, 1.0, 6.0)
    )

    facets = {"layers": layers, "sound_work": sound_work, "playing": perf, "development": develop}
    # songs are technical each in their own way: the two strongest sides weigh most
    vals = sorted(facets.values(), reverse=True)
    total = 0.7 * (vals[0] + vals[1]) / 2 + 0.3 * (vals[2] + vals[3]) / 2
    raw = dict(
        mean_layers=round(mean_layers, 2),
        distinct=distinct,
        named=named,
        wstd=round(wstd, 3),
        dstd=round(dstd, 3),
        wet_std=round(wet_std, 3),
        move=round(move, 3),
        drums_hps=round(drums_hps, 2),
        attack_rates={k: round(v, 2) for k, v in rates.items()},
        kinds=kinds,
        edges_pm=round(edges_pm, 2),
        loud_std=round(loud_std, 2),
        fill=round(fill, 3) if fill is not None else None,
        credits=fams,
        samples=samples,
    )
    return round(100 * total), {k: round(100 * v) for k, v in facets.items()}, raw, mean_layers


def odd_sounds(m527: dict[str, Any] | None) -> list[dict[str, Any]]:
    """Unusual non-musical sounds: two windows at 0.3+ (~12 s of evidence) or one at 0.6+."""
    if not m527:
        return []
    hits = []
    for c in ODD_SOUNDS:
        h = m527["classes"].get(c)
        if h is None:
            continue
        strong = h["strong_t"]
        if len(strong) >= 2 or h["max"] >= 0.6:
            t = strong[0] if strong else h["argmax_t"]
            hits.append(dict(cls=c, ru=ODD_RU.get(c, c), t=float(t), p=round(float(h["max"]), 2)))
    return sorted(hits, key=lambda x: -x["p"])


STYLE_STRONG = ("experiment", "avant", "industrial", "abstract", "deconstruct", "glitch", "noise")


def style_tags(g: Genius) -> list[str]:
    """Genius style tags that mark a song as unusual for its genre. Art Rock / Art Pop are left
    out: Exits is tagged Art Rock and the owner confirmed its unusualness at 0."""
    return [t for t in g.tags if any(w in t.lower() for w in STYLE_STRONG)]


RARE_WORDS = ("духовые", "струнные", "орган", "аккордеон", "арфа", "ситар", "терменвокс", "волынка")


def unusualness(
    o: dict[str, Any],
    extra: dict[str, Any],
    mean_layers: float,
    lanes: dict[str, Any],
    dur: float,
    g: Genius,
) -> tuple[int, dict[str, int], dict[str, Any], list[dict[str, Any]]]:
    m527 = extra.get("mix527")
    odd = odd_sounds(m527)
    rare_inst = [n for n in o["names"].values() if n and any(w in n for w in RARE_WORDS)]
    mass, best = 0.0, []
    if m527:
        mass = float(np.percentile(_f32(m527["top3"]), 90))
        best = [(c, p) for c, p in m527["best"]]
    heard = [MASS_RU[c] for c, pr in best if pr >= 0.25 and c in MASS_RU]
    sounds = clip01(0.75 * lin(mass, 0.06, 0.25) + 0.15 * len(odd) + 0.1 * len(rare_inst))

    loud = np.array(o["loud"], float)
    body = loud[loud > -29]
    dyn = float(np.percentile(body, 95) - np.percentile(body, 10)) if len(body) > 20 else 10.0
    extremes = []
    if o["width10"] >= 9:
        extremes.append("very_wide")
    if o["width10"] <= 2:
        extremes.append("near_mono")
    if o["space"] <= 0.1 and o["echo"] <= 0.15:
        extremes.append("bone_dry")
    if o["space"] >= 0.92 and o["echo"] >= 0.7:
        extremes.append("drowned_in_echo")
    if mean_layers <= 2.2:
        extremes.append("sparse")
    if dyn >= 20:
        extremes.append("sharp_dynamics")
    if (o.get("vwet") or 0) >= 0.8:
        extremes.append("voice_in_echo")
    if (
        o["names"].get("bass") == "808-бас"
        and o["names"].get("drums") == "драм-машина"
        and mean_layers <= 3
    ):
        extremes.append("bare_808")
    extreme = clip01(0.34 * len(extremes))

    form: list[str] = []
    secs = o["sections"]
    if (
        o.get("sec_source") == "songformer"
        and secs
        and not any(s["kind"] == "chorus" for s in secs)
    ):
        form.append("no_chorus")
    sl = [v for _, v in _inner_section_loud(o)]
    jumps = [abs(b - a) for a, b in itertools.pairwise(sl)]
    if jumps and max(jumps) >= 12:
        form.append("sharp_turn")
    # a real tempo change: two neighbouring thirds, each steady (beat spacing varies < 6 %),
    # differ by 12 %+ (a half-vs-half 8 % test fired on beat-tracker drift)
    b = np.array(extra["beats"], float)
    if len(b) > 60:
        th = np.array_split(np.diff(b), 3)
        med = [float(np.median(x)) for x in th]
        steady = [float(np.std(x) / np.median(x)) < 0.06 for x in th]
        if any(
            steady[i]
            and steady[i + 1]
            and abs(med[i] - med[i + 1]) / min(med[i], med[i + 1]) >= 0.12
            for i in range(2)
        ):
            form.append("tempo_change")
    # a long calm start: the beat comes in only after a minute (Frozen: 1:11)
    drum_runs = sorted(
        seg for s in DRUM_LANES for seg in _clean(lanes.get(s, [])) if seg[1] - seg[0] >= 8
    )
    first_beat = drum_runs[0][0] if drum_runs else None
    if first_beat is not None and first_beat >= 60 and first_beat >= 0.15 * dur:
        form.append("late_beat")
    if len({s["kind"] for s in secs}) >= 7:
        form.append("many_parts")
    form_s = clip01(0.4 * len(form))

    facets = {"sounds": sounds, "mix_extremes": extreme, "form": form_s}
    # style: what listeners and editors call the song on Genius (audio detectors and CLAP
    # zero-shot only reach AUC ~0.7 against these tags); one tag 0.5, up to 0.8
    style = style_tags(g)
    if style:
        facets["style"] = min(0.8, 0.4 + 0.1 * len(style))
    # one strong oddity is enough: the strongest side dominates
    vals = sorted(facets.values(), reverse=True)
    total = 0.75 * vals[0] + 0.25 * sum(vals[1:]) / len(vals[1:])
    why = dict(
        odd=[dict(cls=h["cls"], t=h["t"]) for h in odd[:3]],
        heard=heard,
        rare=rare_inst,
        extremes=extremes,
        form=form,
        first_beat=first_beat,
        dyn_db=round(dyn, 1),
        nonmusic=round(mass, 3),
        style=style,
    )
    return round(100 * total), {k: round(100 * v) for k, v in facets.items()}, why, odd


# ── moments: the turns of the whole mix, traits ─────────────────────────────

# v3 (the owner, 2026-12-26: «зачастую бесполезные … понять не можешь, что там вылезло»): no
# instrument entries any more. A stem lane starts where the separation leaks or a part played
# since the intro crosses its gate (Karma Police: «вступает пианино» at 1:24, it plays from 0:00).
# What stays is what is heard without being told: the beat cuts out, or lands, and the loudness
# of the whole mix turns with it. Most songs have none, and that is the right answer.
MOMENT_KINDS = ("beat_first", "beat_lands", "beat_cuts")
# the mix, 8 s after against 8 s before. At 5 dB a tenth of 76 marks checked on the files moved it
# by under 3 dB, all of them 5.1-6.6 here
TURN_DB = 6.5
GAP_S, HELD_S = 6.0, 12.0  # no drums for this long; the beat holds this long after
FIRST_S = 15.0  # a beat that is there sooner is just the start of the song,
EARLY_S, EARLY_DB = 30.0, 9.0  # and one before 0:30 must really land


def moment_ru(m: dict[str, Any]) -> str:
    """The sentence of a moment (the read API renders the same from the keys)."""
    if m["kind"] == "beat_first":
        return "вступает бит"
    if m["kind"] == "beat_lands":
        return "бит возвращается"
    if m["kind"] == "beat_cuts":
        return "бит обрывается" + (", остаётся один голос" if m.get("left") == ["voice"] else "")
    raise ValueError(m["kind"])


def _runs(x: np.ndarray) -> list[tuple[int, int]]:
    e = np.flatnonzero(np.diff(np.r_[0, x.astype(int), 0]))
    return [(int(a), int(b)) for a, b in zip(e[::2], e[1::2], strict=True)]


def moments(
    o: dict[str, Any], lanes: dict[str, Any], drums_db: np.ndarray | None
) -> list[dict[str, Any]]:
    """The strongest turn of each kind, in time order; of a cut and the landing that ends it,
    only the stronger one."""
    if drums_db is None:
        return []
    fps = 2
    loud = np.array(o["loud"], float)
    n = min(len(loud), len(drums_db))
    loud, drums = loud[:n], drums_db[:n].astype(float)
    if n < 60 * fps:
        return []
    ref = float(np.percentile(drums, 90))
    on = drums > ref - 15
    for a, b in _runs(~on):  # a pause under 2 s is not a gap
        if b - a < 2 * fps:
            on[a:b] = True
    for a, b in _runs(on):  # a fill under 3 s is not a beat
        if b - a < 3 * fps:
            on[a:b] = False
    beat = _runs(on)
    if not beat:
        return []

    def level(db: np.ndarray, a: int, b: int) -> float:
        return float(10 * np.log10(np.mean(10 ** (db[max(0, a) : min(n, b)] / 10)) + 1e-12))

    w, held = 8 * fps, int(HELD_S * fps)
    out: list[dict[str, Any]] = []
    prev = (0, 0)
    for gap, (start, end) in enumerate(beat):
        a, b = prev[1], start
        # quiet drums are still a beat: in a gap they must be gone
        if b - a >= GAP_S * fps and np.median(drums[a:b]) <= ref - 24:
            if a > 0 and a - prev[0] >= held and n - a > 30 * fps:
                fall = level(loud, a - w, a) - level(loud, a + 1, min(b, a + 1 + w))
                if fall >= TURN_DB:
                    mask = {s: _lane_mask(segs, n / fps)[a:b].mean() for s, segs in lanes.items()}
                    alone = mask.get("vocals", 0) >= 0.6 and all(
                        mask.get(s, 0) < 0.2 for s in ("bass", *MELODIC)
                    )
                    out.append(
                        dict(t=a / fps, kind="beat_cuts", db=fall, gap=gap)
                        | (dict(left=["voice"]) if alone else {})
                    )
            if b >= FIRST_S * fps and end - start >= held:
                rise = level(loud, b, b + w) - level(loud, max(a, b - w), b)
                if rise >= (EARLY_DB if not a and b < EARLY_S * fps else TURN_DB):
                    kind = "beat_lands" if a else "beat_first"
                    out.append(dict(t=b / fps, kind=kind, db=rise, gap=gap))
        prev = (start, end)

    kept: list[dict[str, Any]] = []
    seen: set[str] = set()
    for m in sorted(out, key=lambda m: -m["db"]):
        # a weaker repeat never takes the place of a strongest one left out for its gap
        if m["kind"] not in seen and all(m["gap"] != k["gap"] for k in kept):
            kept.append(m)
        seen.add(m["kind"])
    kept.sort(key=lambda m: m["t"])
    for m in kept:
        sec = next((s for s in o["sections"] if s["start"] <= m["t"] < s["end"]), None)
        m["section_i"] = o["sections"].index(sec) if sec else None
        m["t"], m["db"] = round(float(m["t"]), 1), round(m["db"], 1)
        m.pop("gap")
    return kept


def traits(
    o: dict[str, Any], lanes: dict[str, Any], dur: float, orch: list[dict[str, Any]]
) -> list[str]:
    t = []
    n = o["names"]
    if n.get("drums") in ("живые барабаны", "драм-машина"):
        t.append(n["drums"])
    if n.get("bass") and n["bass"] in ("808-бас", "синт-бас", "бас-гитара"):
        t.append(n["bass"])
    for s in MELODIC:
        nm = n.get(s)
        cover = sum(b - a for a, b in lanes.get(s, [])) / dur
        if nm and nm not in GENERIC and cover >= 0.15:
            t.append(nm)
    for h in orch:
        if h["ru"] not in " ".join(t) and "духовые" not in " ".join(t):
            t.append(f"{h['ru']} местами")
    vcover = sum(b - a for a, b in lanes.get("vocals", [])) / dur
    if vcover < 0.25:
        t.append("почти без голоса")
    t.append(o["echo_w"])
    return t[:5]


def features(measures: dict[str, Any], g: Genius) -> dict[str, Any]:
    """features5.run on the stored measures: the prototype's output, Russian strings and all."""
    o = view(measures["an"])
    extra = measures["extra"]
    dur = o["dur"]
    lanes = {ln["stem"]: ln["segs"] for ln in o["lanes"]}
    o["tempo"] = dict(o["tempo"], words_v3=o["tempo"].get("words"), words=tempo_words(o["tempo"]))
    # Frozen: SW left the bass stem empty (the synth sub went elsewhere) and the 808 rule named
    # "808-бас" from the drums stem: a near-silent bass stem means nothing is said of the bass
    shares = extra["shares"]
    if shares.get("bass", 1.0) < 0.01:
        o["names"]["bass"] = None
        lanes.pop("bass", None)
        o["lanes"] = [ln for ln in o["lanes"] if ln["stem"] != "bass"]
    wt = WindowTags(extra)
    claimed = calibrated_names(o, extra["claim_ev"], shares, wt.z, line_up(g))
    if o["names"].get("bass"):
        o["names"]["bass"] = bass_name(measures["an"], extra, o["names"].get("drums"), g)
    # sample-based songs: a "new part" on the guitar/other stem is often a sample, and voice
    # samples come out as strings or synths (owner, Power): stricter naming, a 0.5 strings bar
    rap = any("rap" in t.lower() or "hip-hop" in t.lower() for t in g.tags)
    vocal_samples = "Vocal Samples" in g.credits or (bool(g.samples) and rap)
    orch = orchestral_peaks(wt, lanes, claimed, thr=0.5 if vocal_samples else 0.15)
    active = {s for s, segs in lanes.items() if sum(b - a for a, b in segs) >= 0.1 * dur}
    sp, sp_f = spaciousness(o, active)
    te, te_f, te_raw, mean_layers = technicality(o, extra, lanes, dur, g)
    un, un_f, un_why, odd = unusualness(o, extra, mean_layers, lanes, dur, g)
    ddb = _f32(extra["drums_db"]) if extra.get("drums_db") else None
    moms = moments(o, lanes, ddb)
    return dict(
        dur=dur,
        tempo=o["tempo"],
        scales=dict(
            space=dict(value=sp, facets=sp_f),
            tech=dict(value=te, facets=te_f, raw=te_raw),
            odd=dict(value=un, facets=un_f, why=un_why),
        ),
        traits=traits(o, lanes, dur, orch),
        sections=o["sections"],
        moments=moms,
        names=o["names"],
        echo=o["echo"],
        echo_w=o["echo_w"],
        width_w=o["width_w"],
        width10=o["width10"],
        stems=o["stems"],
        lanes=lanes,
        lane_list=o["lanes"],
        claim_scores=o["claim_scores"],
        orch=orch,
        odd=odd,
        vocal_samples=vocal_samples,
        credits=credit_families(g),
        style=style_tags(g),
        samples=list(g.samples),
        shares=shares,
    )


# ── the live stage: which parts stand on it, under what name ──────────────────
# The owner's per-stem review (2026-10-25, 57 demo tracks against liner notes and his ear):
# the player put every stem that crossed its gate on the stage and named the ones the profile
# did not list by the stem («гитара», «клавишные») — all five false guitars (Stronger, bad guy,
# Amazing, Good Morning, Promiscuous) and keys in songs without keys came from there. Now a
# part is named from the tags of the very stretches it stands on the stage, and a part the
# evidence cannot name is left off: «лучше неуверенное скипнуть, чем ложное дать».
STAGE_V1 = ["vocals", "drums", "bass", "guitar", "piano", "other"]
DRUM_PART = {"kick": ["kick"], "snare": ["snare"], "hats": ["hh", "cym"], "toms": ["toms"]}
KEYS_ON, SYNTH_ON, VOICE_ON, SYNTH_TOO = 0.25, 0.06, 0.2, 0.08
ENTRY_EDGE = (
    3.0  # s: a part entry inside a stem counts only at a section edge (45 % vs 17-25 % random)
)
BASS_808_RING, BASS_808_DB, BASS_PURE_SUB = 0.10, -10.0, -58.0


def _stage_windows(extra: dict[str, Any], segs: list[list[float]] | None) -> np.ndarray:
    """measure.window_active over the stage stretches: a 10 s window counts when its middle 5 s
    overlap them by more than a second. No stretches (v1 rows): every window."""
    st = np.asarray(extra["win_starts"], float)
    if not segs:
        return np.ones(len(st), bool)
    return np.array(
        [any(min(a + 7.5, y) - max(a + 2.5, x) > 1.0 for x, y in segs) for a in st], bool
    )


def _tag_means(extra: dict[str, Any], stem: str, act: np.ndarray) -> dict[str, float]:
    gs = extra.get("win", {}).get(stem) or {}
    out = {}
    for g, b in gs.items():
        v = _f16(b)
        out[g] = float(v[act[: len(v)]].mean()) if act[: len(v)].any() else 0.0
    return out


def melodic_stage_name(
    stem: str, n: dict[str, Any], tg: dict[str, float]
) -> str | list[str] | None:
    """A melodic stem's stage name key, or None to leave it off the stage. The calibrated claim
    names guitar, piano and the orchestral families; past that only clear tags of its own
    stretches: keys >= 0.25, synths >= 0.06 and above guitar and keys, a voice >= 0.2 above any
    instrument (Bound 2's soul sample was «синты»). The "other" stem stays «синты» without a
    claim: synth tags on stems are weak (0.05-0.14) and hiding it lost real synths."""
    inst = {k: v for k, v in tg.items() if k != "voice"}
    best = max(inst.values(), default=0.0)
    keys, syn, gtr = tg.get("keys", 0.0), tg.get("synth", 0.0), tg.get("guitar", 0.0)
    if tg.get("voice", 0.0) >= VOICE_ON and tg["voice"] > best:
        return "vocal_sample"
    if stem == "other":
        cal = n.get("other")
        if cal and cal != "синты и прочее":
            keys_ = W.name_keys(cal)
            return keys_ + (["synths"] if syn >= SYNTH_TOO and "synths" not in keys_ else [])
        return "synths"
    if stem == "guitar" and n.get("guitar"):
        return "guitar"
    if stem == "piano" and n.get("piano"):
        return W.name_keys(n["piano"])[0]
    if keys >= KEYS_ON and keys >= gtr:
        return "keys"
    if syn >= SYNTH_ON and syn >= gtr and syn >= keys:
        return "synths"
    return None


def bass_name(
    an: dict[str, Any], extra: dict[str, Any], drums: str | None, g: Genius
) -> str | None:
    """The bass by evidence, else plain «бас». An 808 is the kick tails measure moved into the
    bass (ringing on >= 10 % of the hits, the tails within 10 dB of the bass stem); a pure sub
    with no overtones (< -58 dB) is a synth bass or an 808; «бас-гитара» only where the tagger
    says so and a band plays it (live drums) or the credits name a bass player — the tagger
    said bass guitar for bad guy, Niggas in Paris and Rockstar."""
    cur = an["names"].get("bass")
    b808, harm = extra.get("b808"), extra.get("bass_harm")
    if b808 is not None:
        hits = max(1, b808.get("hits") or 0)
        if (
            b808.get("ring", 0) / hits >= BASS_808_RING
            and (b808.get("tail_db") or -99) >= BASS_808_DB
        ):
            return "808-бас"
        if cur == "808-бас":
            cur = "бас"  # the drums-stem rule fired on rock (Death Valley, How Many More Times)
    if harm is not None and harm < BASS_PURE_SUB:
        return "808-бас" if cur == "808-бас" else "синт-бас"
    if cur == "бас-гитара":
        band = drums == "живые барабаны" or "бас" in line_up(g).families
        return cur if band and (harm is None or harm >= BASS_PURE_SUB) else "бас"
    return cur


def stage_parts(f: dict[str, Any], measures: dict[str, Any]) -> list[dict[str, Any]]:
    """[{stem, names, entries}] in the stage frames' stem order, only the parts the stage shows
    (names: one key, or two for an "other" stem with an orchestral claim and clear synths)."""
    extra = measures["extra"]
    order = extra.get("stage_stems") or STAGE_V1
    on = extra.get("stage_on") or {}
    names = f["names"]
    shown = {s["stem"]: s for s in f["stems"]}
    edges = [s["start"] for s in f["sections"][1:]]
    out = []
    for stem in order:
        if "stage_on" in extra and stem not in on:
            continue  # v2 rows know what the player shows; a part it never puts up needs no name
        if stem in MELODIC:
            nm = melodic_stage_name(
                stem, names, _tag_means(extra, stem, _stage_windows(extra, on.get(stem)))
            )
        elif stem == "vocals":
            nm = "voice"
        elif stem == "bass":
            nm = W.name_keys(names.get("bass") or "бас")[0]
        elif stem == "drums":
            nm = {"живые барабаны": "drums_live", "драм-машина": "drum_machine"}.get(
                names.get("drums") or "", "drums"
            )
        else:  # a DrumSep part: only where describe() kept it (phantom snare/toms, owner's v3 marks)
            parts = [p for p in DRUM_PART[stem] if p in shown]
            if not parts:
                continue
            nm = W.name_keys(shown[parts[0]]["name"])[0] if len(parts) == 1 else "cymbals"
        if nm is None:
            continue
        ent = [
            t
            for t in (extra.get("part_entries") or {}).get(stem, [])
            if any(abs(t - e) <= ENTRY_EDGE for e in edges)
        ][:2]
        out.append(dict(stem=stem, names=[nm] if isinstance(nm, str) else nm, entries=ent))
    return out


# ── the stored profile (sound_profiles row): keys, not words ─────────────────

# the ranker's sound features (spec §7 `feat`): fixed order, absolute bounds, 0..1
FEAT_NAMES = (
    "space",
    "tech",
    "odd",
    "space.width",
    "space.spread",
    "space.echo",
    "tech.layers",
    "tech.sound_work",
    "tech.playing",
    "tech.development",
    "odd.sounds",
    "odd.mix_extremes",
    "odd.form",
    "odd.style",
    "pace",
    "hits_per_beat",
    "sync",
    "vocal_share",
    "mean_layers",
    "fill",
    "drums_live",
    "claim.guitar",
    "claim.piano",
    "claim.strings",
    "claim.brass",
    "share.vocals",
    "share.drums",
    "share.bass",
    "share.guitar",
    "share.piano",
    "share.other",
    "nonmusic",
    "dyn",
    "edges_pm",
)
SECTION_KEYS = (
    "intro",
    "verse",
    "prechorus",
    "chorus",
    "bridge",
    "break",
    "outro",
    "silence",
    "part",
)
MONO_CORR = 0.995  # L/R correlation of the mix above this: no stereo picture to measure


def _side_key(pan: float) -> str:
    return "left" if pan < -0.25 else "right" if pan > 0.25 else "center"


def _tempo_keys(words: str) -> tuple[str | None, str | None]:
    if words in W.FEEL.values():  # «без чёткого ритма», «свободный, без ударных»
        return None, W.key("feel", words)
    speed, _, feel = words.partition(", ")
    return W.key("pace", speed), (W.key("feel", feel) if feel else None)


def _sections(secs: list[dict[str, Any]]) -> list[dict[str, Any]]:
    out = []
    for s in secs:
        n = int(s["label"].rsplit(" ", 1)[1]) if s["kind"] == "verse" else None
        last = s["kind"] == "chorus" and s["label"] == "последний припев"
        assert W.section_label(s["kind"], n, last) == s["label"], s
        out.append(dict(start=s["start"], end=s["end"], kind=s["kind"], n=n, last=last))
    return out


def _traits(f: dict[str, Any]) -> list[str]:
    out = []
    for t in f["traits"]:
        if t in W.ECHO.values():
            out.append("echo." + W.key("echo", t))
        elif t in W.TRAITS.values():
            out.append(next(k for k, v in W.TRAITS.items() if v == t))
        elif t.endswith(W.SUFFIX_IN_PLACES):
            out += [k + ".in_places" for k in W.name_keys(t.removesuffix(W.SUFFIX_IN_PLACES))]
        else:
            out += W.name_keys(t)
    return out


def _stem_name(s: dict[str, Any], names: dict[str, Any]) -> str:
    """The stage label of a stem. The melodic stems take the calibrated claim (report3 named
    them before calibration: Frozen's "other" said «синты и прочее» next to claimed strings);
    a stem whose instrument was not confirmed is just «партия»."""
    if s["stem"] in MELODIC:
        return W.name_keys(names[s["stem"]])[0] if names.get(s["stem"]) else "part"
    if s["stem"] == "vocals":
        return "voice"
    if s["stem"] == "bass":
        return W.name_keys(names.get("bass") or "бас")[0]
    return W.name_keys(s["name"])[0]


def profile(f: dict[str, Any], measures: dict[str, Any]) -> dict[str, Any]:
    """The sound_profiles row (without the key and the timestamps)."""
    an = measures["an"]
    stage = stage_parts(f, measures)
    staged = {p["stem"]: p["names"][0] for p in stage}
    sc = f["scales"]
    names = f["names"]
    mono = an["mix_ms"]["corr"] >= MONO_CORR
    instruments: list[str] = []
    for s in ("bass", *MELODIC):
        nm = names.get(s)
        if nm and nm not in GENERIC:
            instruments += [k for k in W.name_keys(nm) if k not in instruments]
    for h in f["orch"]:
        instruments += [k for k in W.name_keys(h["ru"]) if k not in instruments]
    drums = {"живые барабаны": "live", "драм-машина": "machine"}.get(names.get("drums") or "")
    dur = f["dur"]
    vshare = sum(b - a for a, b in f["lanes"].get("vocals", [])) / dur if dur else 0.0
    # no gender, no rap/singing: the tagger had them wrong on 10 of 50 songs (Sultans of Swing
    # «рэп», Genesis «мужской», Death Valley «женский»); the owner: «голос и есть голос»
    vocals = "none" if vshare < 0.05 else "voice"
    pace, feel = _tempo_keys(f["tempo"]["words"])
    t = f["tempo"]
    why, raw = sc["odd"]["why"], sc["tech"]["raw"]
    ce = f["claim_scores"]
    sh = f["shares"]
    vals = {
        "space": sc["space"]["value"] / 100,
        "tech": sc["tech"]["value"] / 100,
        "odd": sc["odd"]["value"] / 100,
        **{
            f"{k}.{x}": v / 100
            for k in ("space", "tech", "odd")
            for x, v in sc[k]["facets"].items()
        },
        "pace": lin(
            (t.get("felt") or 0) * (1.5 if (t.get("hits_per_beat") or 0) >= 2 else 1), 50, 160
        ),
        "hits_per_beat": lin(t.get("hits_per_beat") or 0, 0, 4),
        "sync": clip01(t.get("sync") or 0),
        "vocal_share": clip01(vshare),
        "mean_layers": lin(raw["mean_layers"], 0, 8),
        "fill": lin(raw["fill"] or 0, 0, 0.5),
        "drums_live": lin(ce["drums_live"], -0.5, 0.5),
        **{f"claim.{x}": clip01(ce[x]) for x in ("guitar", "piano", "strings", "brass")},
        **{f"share.{s}": clip01(sh.get(s, 0.0)) for s in STEMS},
        "nonmusic": lin(why["nonmusic"], 0, 0.4),
        "dyn": lin(why["dyn_db"], 0, 30),
        "edges_pm": lin(raw["edges_pm"], 0, 8),
    }
    return dict(
        derive_ver=DERIVE_VER,
        space=None if mono else sc["space"]["value"],
        tech=sc["tech"]["value"],
        odd=sc["odd"]["value"],
        facets={k: sc[k]["facets"] for k in ("space", "tech", "odd")}
        | ({"space": {}} if mono else {}),
        evidence=dict(
            odd=why,
            tech=raw,
            claims=ce,
            orch=f["orch"],
            vocal_samples=f["vocal_samples"],
            credits=f["credits"],
            style=f["style"],
            samples=f["samples"],
        ),
        instruments=instruments,
        drums=drums,
        vocals=vocals,
        vocal_share=round(vshare, 3),
        pace=pace,
        feel=feel,
        felt_bpm=t.get("felt"),
        echo=W.key("echo", f["echo_w"]),
        width=None if mono else W.key("width", f["width_w"]),
        # the «Звук» window says what the stage shows: a melodic part the stage leaves off
        # is not described either
        stems=[
            dict(
                stem=s["stem"],
                name=staged.get(s["stem"]) or _stem_name(s, names),
                side=_side_key(s["pan"]),
                pan=round(s["pan"], 2),
                width=round(s["width"], 2),
            )
            for s in f["stems"]
            if s["stem"] not in MELODIC or s["stem"] in staged
        ],
        stage=stage,
        traits=_traits(f),
        feat=[round(float(vals.get(n, 0.0)), 4) for n in FEAT_NAMES],
        sections=_sections(f["sections"]),
        moments=f["moments"],
    )


def derive(measures: dict[str, Any], g: Genius) -> dict[str, Any]:
    return profile(features(measures, g), measures)

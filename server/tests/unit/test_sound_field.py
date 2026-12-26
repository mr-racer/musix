"""The rules that turn the measured sound field into what the player draws (sound/field.py)."""

from __future__ import annotations

import gzip
import json
from typing import Any

import numpy as np
import pytest

from musix.contexts.sound import field as F

FPS, N = 20, 20 * 60  # a minute


def part(
    k: str,
    spans: list[tuple[float, float]],
    y: float = 0.5,
    lvl: float = -6,
    zone: int = 2,
    phrases: list[list[float]] | None = None,
    hits: list[list[float]] | None = None,
) -> dict[str, Any]:
    if phrases is None:
        phrases = [[a, b, b - a, -3, 0.1] for a, b in spans]
    return dict(
        k=k, y=y, lvl=lvl, zones=[0, 0, 1, 0, 0], segs=[list(s) for s in spans],
        hits=hits or [], phrases=phrases, zone=zone,
    )  # fmt: skip


def blob(*parts: dict[str, Any], synth: float | None = None) -> bytes:
    light = np.zeros((len(parts), 6, N), np.uint8)
    for i, p in enumerate(parts):
        for a, b in p["segs"]:
            light[i, 0, int(a * FPS) : int(b * FPS)] = 200
        light[i, 1 + p.pop("zone")] = 255
    head = dict(v=1, fps=FPS, n=N, parts=list(parts)) | ({"synth": synth} if synth else {})
    return gzip.compress(json.dumps(head).encode() + b"\n" + light.tobytes())


def view(b: bytes, stage: dict[str, list[str]], cast: F.Cast = "wide") -> tuple[Any, Any]:
    out = F.view(b, [dict(stem=k, names=v, entries=[]) for k, v in stage.items()], cast)
    line, body = gzip.decompress(out).split(b"\n", 1)
    head = json.loads(line)
    return head, np.frombuffer(body, np.uint8).reshape(len(head["parts"]), 6, head["n"])


def test_a_name_is_the_profiles_or_an_honest_description() -> None:
    b = blob(
        part("vocals", [(0, 20)]),
        part("guitar", [(0, 20)], y=0.7),
        part("piano", [(0, 20)], y=0.5),
        part("bass", [(0, 20)], y=0.1),
        part("hh", [(0, 20)], y=0.9),
        part("other", [(0, 20)], y=0.4),
        synth=0.05,
    )
    head, _ = view(b, {"bass": ["bass_808"], "guitar": ["guitar"], "other": ["synths"]})
    names = {p["k"]: (p["label"], p["sure"]) for p in head["parts"]}
    assert names == {
        "vocals": ("голос", True),
        "guitar": ("гитара", True),
        "piano": ("средний звук", False),  # not on the profile's stage: no guess
        "bass": ("808-бас", True),
        "hh": ("звонкая перкуссия", False),
        "other": ("средний звук", False),  # «синты» that the tagger does not hear
    }


def test_clear_synths_and_two_names_stand() -> None:
    other = [part("other", [(0, 20)])]
    assert view(blob(*other, synth=0.2), {"other": ["synths"]})[0]["parts"][0]["label"] == "синты"
    other = [part("other", [(0, 20)])]
    head, _ = view(blob(*other), {"other": ["strings", "synths"]})
    assert head["parts"][0]["label"] == "струнные и синты"


@pytest.mark.parametrize(
    ("on", "mix", "coh", "leak"),
    [
        (0.2, -13, 0.1, True),  # a quiet flash
        (0.4, -10, 0.6, True),  # louder, but it repeats another part
        (1.0, -10, 0.1, False),
        (4.0, -17, 0.6, True),
        (4.0, -17, 0.2, False),
        (30, -25, 0.2, False),  # quiet for long, a sound of its own
        (30, -21, 0.7, True),
    ],
)
def test_leaks(on: float, mix: float, coh: float, leak: bool) -> None:
    assert F._phantom(on, mix, coh) is leak


def test_a_leak_leaves_no_light_no_hits_and_no_lane() -> None:
    p = part(
        "piano", [(0, 20), (40, 40.4)], phrases=[[0, 20, 20, -3, 0.1], [40, 40.4, 0.4, -20, 0.8]]
    )
    head, light = view(blob(p), {"piano": ["piano"]})
    assert head["parts"][0]["lanes"] == [[0, 20.8]]
    assert light[0, 0, 38 * FPS :].max() == 0


def test_a_lane_stands_while_the_part_plays() -> None:
    b = blob(
        part("vocals", [(5, 12), (14, 20), (30, 40)]),
        part("guitar", [(4.2, 12), (55, 55.5)]),
        part("snare", [(0, 30), (50, 52)]),  # two seconds of a drum are a stray
    )
    head, _ = view(b, {"guitar": ["guitar"], "snare": ["snare"]})
    lanes = {p["k"]: p["lanes"] for p in head["parts"]}
    # a 2 s breath does not close it; it opens together with the guitar that comes in 0.8 s earlier
    assert lanes["vocals"] == [[3.85, 20.8], [29.65, 40.8]]
    assert lanes["guitar"] == [[3.85, 12.8]]
    assert lanes["snare"] == [[0, 30.8]]


def test_stray_drums_share_a_lane_and_the_phone_folds_the_kit() -> None:
    def parts() -> bytes:
        return blob(
            part("kick", [(0, 50)], y=0.1, zone=2, hits=[[1, 0.5, 0]]),
            part("snare", [(0, 50)], y=0.4, zone=2, hits=[[2, 0.9, 0]]),
            part("hh", [(0, 50)], y=0.9, zone=0),
            part("cym", [(0, 1), (10, 11), (20, 21), (30, 31)], y=0.8, zone=4),
            part("guitar", [(0, 50)], y=0.5),
            part("other", [(0, 50)], y=0.6),
        )

    stage = {
        "kick": ["kick"],
        "snare": ["snare"],
        "hats": ["hihat"],
        "guitar": ["guitar"],
        "other": ["guitar"],
    }
    head, light = view(parts(), stage)
    assert [p["label"] for p in head["parts"]] == [
        "бочка", "малый барабан", "тарелки", "гитара", "гитара",
    ]  # fmt: skip
    cymbals = light[2]
    assert list(cymbals[1:, 5 * FPS]) == [255, 0, 0, 0, 0]  # the hi-hat alone, on the left
    assert cymbals[1, 10] == cymbals[5, 10] > 100  # both at once: both places

    head, light = view(parts(), stage, "compact")
    assert [p["label"] for p in head["parts"]] == ["барабаны", "тарелки", "гитара"]
    assert head["parts"][0]["hits"] == [[1, 0.5], [2, 0.9]]
    assert light.shape == (3, 6, N)


def test_an_empty_field_is_empty() -> None:
    head, light = view(blob(), {})
    assert head == {"fps": FPS, "n": N, "parts": []}
    assert light.size == 0

"""The sound field on made-up stems: places, loudness, what is heard, leaks, the packed file."""

from __future__ import annotations

import gzip
import json

import numpy as np

from musix_sound import field as F

DUR = 12.0
T = np.arange(int(DUR * F.SR)) / F.SR


def tone(hz: float, left: float, right: float, a: float = 0.0, b: float = DUR, amp: float = 0.2) -> np.ndarray:
    x = amp * np.sin(2 * np.pi * hz * T) * ((a <= T) & (b > T))
    return np.stack([x * left, x * right]).astype(np.float32)


def clicks(at: list[float], hz: float = 6000) -> np.ndarray:
    x = np.zeros(len(T))
    for t in at:
        i = int(t * F.SR)
        n = F.SR // 10
        x[i : i + n] += np.sin(2 * np.pi * hz * np.arange(n) / F.SR) * np.exp(-np.arange(n) / (0.015 * F.SR))
    return np.stack([x, x]).astype(np.float32) * 0.5


def run(**stems: np.ndarray) -> tuple[dict, dict[str, np.ndarray]]:
    head, light = F.analyse(stems.get, list(F.PARTS), DUR)
    return head, {p["k"]: light[i] for i, p in enumerate(head["parts"])}


def part(head: dict, k: str) -> dict:
    return next(p for p in head["parts"] if p["k"] == k)


def test_places_pitch_and_presence() -> None:
    head, light = run(
        vocals=tone(1000, 1, 0.02, a=3, b=9),
        bass=tone(60, 1, 1),
        guitar=tone(3000, 0.02, 1),
        other=tone(9000, 1, 1, a=0, b=2),
    )
    assert [p["k"] for p in head["parts"]] == ["vocals", "bass", "guitar"]  # 2 s of a part is no part
    n = head["n"]
    assert n == DUR * F.FPS and all(v.shape == (F.CHANNELS, n) for v in light.values())
    mid = n // 2
    assert light["vocals"][1:, mid].argmax() == 0  # the left ear
    assert light["bass"][1:, mid].argmax() == 2
    assert light["guitar"][1:, mid].argmax() == 4
    assert part(head, "bass")["y"] < part(head, "vocals")["y"] < part(head, "guitar")["y"]
    (seg,) = part(head, "vocals")["segs"]
    assert abs(seg[0] - 3) < 0.15 and abs(seg[1] - 9) < 0.15
    lit = light["vocals"][0]
    assert lit[: 2 * F.FPS].max() == 0 and lit[5 * F.FPS] > 150
    # the place stands still while the part is silent
    assert (light["vocals"][1:, 0] == light["vocals"][1:, int(3.2 * F.FPS)]).all()


def test_a_part_nobody_can_hear_has_no_place() -> None:
    head, _ = run(guitar=tone(1000, 1, 1, amp=0.3), piano=tone(1000, 1, 1, amp=0.05))
    assert [p["k"] for p in head["parts"]] == ["guitar"]


def test_hits_are_timed_and_a_few_strays_are_not_a_drum() -> None:
    at = [1.0, 1.5, 2.0, 2.75, 3.5, 4.0, 5.0, 8.0, 8.5, 9.0]
    head, _ = run(bass=tone(60, 1, 1), hh=clicks(at), snare=clicks([5.0], 1500))
    assert [p["k"] for p in head["parts"]] == ["hh", "bass"]
    hits = part(head, "hh")["hits"]
    assert len(hits) == len(at) and all(abs(h[0] - t) < 0.03 for h, t in zip(hits, at, strict=True))


def test_a_leak_repeats_its_source_and_a_part_of_its_own_does_not() -> None:
    rng = np.random.default_rng(1)
    noise = rng.normal(0, 0.1, (1, len(T))).astype(np.float32)
    src = np.concatenate([noise, noise])
    own = rng.normal(0, 0.1, (1, len(T))).astype(np.float32)
    _, leak = F._doubt("other", [[2.0, 6.0]], {k: _mono(v) for k, v in dict(vocals=src, other=src * 0.05).items()})  # type: ignore[misc]
    mix, true = F._doubt("other", [[2.0, 6.0]], {k: _mono(v) for k, v in dict(vocals=src, other=own * 0.05).items()})  # type: ignore[misc]
    assert leak > 0.95 and true < 0.3
    assert -29 < mix < -23


def _mono(x: np.ndarray) -> np.ndarray:
    return np.asarray(np.clip(x.mean(0) * 32768, -32768, 32767), np.int16)


def test_the_packed_file_reads_back_and_silence_is_empty() -> None:
    head, light = F.analyse(dict(bass=tone(60, 1, 1), vocals=tone(900, 1, 1)).get, list(F.PARTS), DUR)
    blob = F.pack(head, light)
    assert blob == F.pack(head, light)
    line, body = gzip.decompress(blob).split(b"\n", 1)
    assert json.loads(line) == head
    assert (np.frombuffer(body, np.uint8).reshape(light.shape) == light).all()
    head, light = F.analyse(dict(bass=tone(60, 0, 0)).get, list(F.PARTS), DUR)
    assert head["parts"] == [] and light.size == 0

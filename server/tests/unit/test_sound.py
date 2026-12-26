"""The sound engine's pure parts: derive against the research prototype's own output, and the
GPU lease policy (spec sound-engine §4, §8, §14)."""

import json
from pathlib import Path

import numpy as np
import pytest

from musix.contexts.sound import derive as D
from musix.contexts.sound.lease import World, decide

FIX = Path(__file__).parent.parent / "fixtures" / "sound"


@pytest.mark.parametrize("name", ["power", "exits", "frozen"])
def test_derive_says_what_the_prototype_said(name: str) -> None:
    """Measures of three demo tracks (stored by ml-sound's measure() from the prototype's
    stems); `expected` is the prototype's feat5 output the owner reviewed."""
    fx = json.loads((FIX / f"{name}.json").read_text())
    f = D.features(fx["measures"], D.Genius(**fx["genius"]))
    exp = fx["expected"]
    assert {s: f["scales"][s]["value"] for s in ("space", "tech", "odd")} == exp["scales"]
    assert f["tempo"]["words"] == exp["tempo"]
    assert f["traits"] == exp["traits"]
    assert f["names"] == exp["names"]
    assert [[s["start"], s["label"]] for s in f["sections"]] == exp["sections"]

    row = D.profile(f, fx["measures"])
    assert len(row["feat"]) == len(D.FEAT_NAMES)
    assert all(0 <= x <= 1 for x in row["feat"])
    json.dumps(row)  # the row is plain JSON


def test_power_keeps_the_owners_rulings() -> None:
    """Power (2026-10-18 marks): brisk and driving, not «неспешный»; its strings are a claim,
    its 1:15 / 2:40 voice samples are no moments."""
    fx = json.loads((FIX / "power.json").read_text())
    row = D.derive(fx["measures"], D.Genius(**fx["genius"]))
    assert (row["pace"], row["feel"]) == ("brisk", "driving")
    assert "strings" in row["instruments"]
    assert row["drums"] == "machine"
    assert [(m["t"], m["kind"]) for m in row["moments"]] == [(199.5, "beat_cuts")]


def _turns(
    drums: list[tuple[int, float]], loud: list[tuple[int, float]]
) -> list[tuple[float, str]]:
    """Moments of a made-up song: (seconds, dB) stretches of the drums and of the whole mix."""
    d, x = (np.concatenate([np.full(s * 2, db) for s, db in p]) for p in (drums, loud))
    ms = D.moments(dict(loud=x.tolist(), sections=[]), {}, d)
    return [(m["t"], m["kind"]) for m in ms]


def test_moments_are_turns_of_the_whole_mix() -> None:
    """The owner, 2026-12-26: a mark only for what is heard without being told."""
    late = [(60, -80.0), (120, -20.0)]
    assert _turns(late, [(60, -14.0), (120, -4.0)]) == [(60.0, "beat_first")]
    assert _turns(late, [(180, -4.0)]) == []  # the drums came in, the mix did not move
    # the same break three times: one mark, at the strongest
    brk = [(40, -20.0), (10, -80.0)] * 3 + [(60, -20.0)]
    mix = [(40, -4.0), (10, -12.0), (40, -4.0), (10, -20.0), (40, -4.0), (10, -12.0), (60, -4.0)]
    assert _turns(brk, mix) in ([(90.0, "beat_cuts")], [(100.0, "beat_lands")])
    # quiet drums are still a beat
    quiet = [(60, -20.0), (20, -38.0), (60, -20.0)]
    assert _turns(quiet, [(60, -4.0), (20, -14.0), (60, -4.0)]) == []


def _names(
    who: dict[str, list[str]], remix: bool = False, **ev: list[float]
) -> dict[str, str | None]:
    """The names of a made-up song: the tags are quiet except the given ones."""
    quiet = [0.001, 0.005, 0.001, 0.002]
    e = {f: ev.get(f, quiet) for f in ("guitar", "piano", "strings", "brass", "woodwind")}
    o = {"names": {"guitar": "гитара", "piano": "клавишные", "other": "синты", "drums": "барабаны"}}
    win = {s: {g: np.full(8, 0.01) for g in ("guitar", "kb")} for s in ("mix", "other")}
    d = ev.get("drums", [0.0, 0.0])
    D.calibrated_names(
        o, {**e, "drums_live": d}, {}, win, D.line_up(D.Genius(credits=who, remix=remix))
    )
    return o["names"]


def test_credits_move_the_bar_but_never_name_alone() -> None:
    """2026-12-26: the credits decide in doubt; the sound has the last word both ways."""
    band = {"Drums": ["a"], "Bass": ["b"], "Guitar": ["c"], "Keyboards": ["d"]}
    faint = [0.03, 0.1, 0.003, 0.01]
    clear = [0.3, 0.6, 0.1, 0.3]
    assert _names({}, strings=faint)["other"] == "синты и прочее"  # was «струнные»
    assert _names({"Violin": ["v"]}, strings=faint)["other"] == "струнные"
    assert _names({"Violin": ["v"]})["other"] == "синты и прочее"  # credited, not heard
    assert _names(band, strings=clear)["other"] == "струнные"  # heard, Genius forgot it
    assert _names({"Violin": ["v"]}, remix=True, strings=faint)["other"] == "синты и прочее"
    sax = {"Saxophone": ["s"]}
    assert _names(sax, woodwind=clear)["other"] == "деревянные духовые"
    assert _names({"Trumpet": ["t"]}, brass=clear, woodwind=clear)["other"] == "медные духовые"
    assert _names({}, guitar=[0.05, 0.1, 0, 0])["guitar"] is None
    assert _names(band, guitar=[0.05, 0.1, 0, 0])["guitar"] == "гитара"


def test_a_credited_drummer_is_no_drum_machine_unless_it_plainly_sounds_so() -> None:
    kit, prog = {"Drums": ["a"]}, {"Drum Programmer": ["a"]}
    assert _names({}, drums=[-0.12, -0.12])["drums"] == "драм-машина"
    assert _names(kit, drums=[-0.12, -0.12])["drums"] == "барабаны"  # Brothers in Arms
    assert _names(kit, drums=[-0.38, -0.38])["drums"] == "драм-машина"  # SexyBack
    assert _names(kit, drums=[0.03, 0.03])["drums"] == "живые барабаны"
    assert _names(prog, drums=[0.1, 0.1])["drums"] == "барабаны"
    assert _names({**kit, **prog}, drums=[-0.12, -0.12])["drums"] == "драм-машина"


def test_stage_names_only_what_the_evidence_says() -> None:
    """The owner's per-stem review (2026-10-25): no claim and no clear tags — off the stage
    (Stronger's "guitar" stem); a voice in the "other" stem is a vocal sample (Bound 2); the
    "other" stem stays «синты» on weak synth tags; a claim plus clear synths names both."""
    msn = D.melodic_stage_name
    assert msn("guitar", {"guitar": None}, {"guitar": 0.22, "voice": 0.05, "keys": 0.01}) is None
    assert msn("guitar", {"guitar": "гитара"}, {"guitar": 0.6}) == "guitar"
    assert (
        msn("other", {"other": "синты и прочее"}, {"voice": 0.4, "synth": 0.02}) == "vocal_sample"
    )
    assert msn("other", {"other": "синты и прочее"}, {"synth": 0.05}) == "synths"
    assert msn("other", {"other": "струнные"}, {"synth": 0.09, "strings": 0.05}) == [
        "strings",
        "synths",
    ]
    assert msn("piano", {"piano": None}, {"keys": 0.02}) is None
    assert msn("piano", {"piano": None}, {"keys": 0.45, "guitar": 0.1}) == "keys"


def test_bass_by_evidence() -> None:
    """808 tails moved from the kick name an 808; the tagger's «бас-гитара» over a drum machine
    is only «бас» (bad guy, Niggas in Paris); a pure sub is a synth bass (Rockstar)."""
    g = D.Genius(tags=[], credits={}, samples=[])
    an = {"names": {"bass": "бас-гитара"}}
    assert (
        D.bass_name(an, {"b808": {"hits": 593, "ring": 170, "tail_db": 4.5}}, "драм-машина", g)
        == "808-бас"
    )
    assert (
        D.bass_name(
            an,
            {"b808": {"hits": 300, "ring": 0, "tail_db": None}, "bass_harm": -24.0},
            "драм-машина",
            g,
        )
        == "бас"
    )
    assert D.bass_name(an, {"bass_harm": -63.5}, "драм-машина", g) == "синт-бас"
    assert D.bass_name(an, {"bass_harm": -20.0}, "живые барабаны", g) == "бас-гитара"


def _w(**kw: object) -> World:
    base: dict[str, object] = dict(
        holder="ml", ml_gpu="loaded", sound_up=True, sound_batch=None, batch_job=False,
        uploads=0, backfill=0, ingest_busy=False, gpu_waiting=0,
    )  # fmt: skip
    return World(**(base | kw))  # type: ignore[arg-type]


@pytest.mark.parametrize(
    ("world", "acts"),
    [
        (_w(), []),
        (_w(uploads=3), ["to_sound"]),
        (_w(uploads=3, ingest_busy=True), []),  # the upload's CPU work first
        (_w(uploads=3, sound_up=False), []),
        (_w(uploads=3, vram_short=True), []),  # the card was full: ml-sound rests half an hour
        (_w(backfill=500, gpu_waiting=2), []),  # new songs' text vectors first
        (_w(backfill=500, gpu_waiting=2, ml_gpu=None), ["to_sound"]),  # ml off: they'd wait forever
        (_w(ml_gpu="lent"), ["acquire_ml"]),  # a swap back died halfway
        (_w(holder="sound", uploads=1, ml_gpu="lent"), ["start_batch"]),
        (_w(holder="sound", ml_gpu="loaded", uploads=1), ["release_ml", "start_batch"]),
        (_w(holder="sound", ml_gpu="lent", sound_batch="b1", batch_job=True), []),
        (_w(holder="sound", ml_gpu="lent", sound_batch="b1"), ["reattach"]),
        (_w(holder="sound", ml_gpu="lent", backfill=9, gpu_waiting=1), ["to_ml"]),
        (_w(holder="sound", ml_gpu="lent"), ["to_ml"]),
        (_w(holder="sound", ml_gpu="lent", uploads=2, sound_up=False), ["to_ml"]),
    ],
)
def test_lease_policy(world: World, acts: list[str]) -> None:
    assert decide(world) == acts

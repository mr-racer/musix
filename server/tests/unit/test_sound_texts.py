"""The song's phrase: what code refuses before anyone reads it (the owner, 2026-12-26)."""

import json
from pathlib import Path
from typing import Any

import pytest

from musix.contexts.sound import derive as D
from musix.contexts.sound import texts as X

FIX = Path(__file__).parent.parent / "fixtures" / "sound"
FACTS = (
    "Факты о песне:\n- [форма] больше минуты бита нет, только: голос, гитара; потом вступает бит\n"
    "- [состав записи] живые духовые: саксофон\n- [фон] темп средний; гитара: заметно справа"
)


@pytest.mark.parametrize(
    "phrase",
    [
        "Минута без бита. Голос и гитара никуда не спешат.",
        "Гитара устроилась справа и ведёт разговор с саксофоном.",
        "Поют мало, зато саксофон за всех договорит, это правда.",
    ],
)
def test_a_true_phrase_passes(phrase: str) -> None:
    assert X.check_signature(phrase, FACTS) == []


@pytest.mark.parametrize(
    ("phrase", "why"),
    [
        ("Саксофон гуляет за левое ухо и обратно.", "стороны нет"),
        ("Саксофон слева, а гитара его слушает.", "стороны нет"),
        ("Виолончель тянет нить, а гитара молча слушает.", "инструмента нет"),
        ("Минута без бита, только голос с гитарой. Спокойно.", "обрывок"),
        ("Саксофон создаёт атмосферу позднего вечера на кухне.", "слово"),
        ("Бит пропадает, и остаётся один голос с гитарой.", "бит не пропадает"),
        ("Саксофон с хрипотцой, живая. С такой и дождь за окном.", "взято из примера"),
        ("Полминуты голос с гитарой ждут бит у двери.", "времени нет"),
    ],
)
def test_a_wrong_or_stale_phrase_is_refused(phrase: str, why: str) -> None:
    assert any(why in p for p in X.check_signature(phrase, FACTS))


def test_wind_players_are_named_as_credited() -> None:
    """«трубы, валторны» was said of every sax."""
    fx = json.loads((FIX / "power.json").read_text())
    g = D.Genius(credits={"Tenor Saxophone": ["a"]}, tags=["Rap"])
    facts = " ".join(t for _, t in X.signature_facts(D.features(fx["measures"], g), g))
    assert "живые духовые: саксофон" in facts
    assert "труб" not in facts


class _Llm:
    def __init__(self, *answers: Any) -> None:
        self.answers = list(answers)

    async def ask(self, prompt: str, **_: Any) -> str:
        return json.dumps(self.answers.pop(0), ensure_ascii=False)


async def test_the_judged_draft_is_kept_when_the_proof_rewrites_it() -> None:
    fl = [("состав записи", "живые духовые: саксофон"), ("фон", "темп средний; бас")]
    drafts = [
        "Саксофон никуда не торопится, и правильно делает.",
        "Бас внизу ворчит, саксофон ему поддакивает.",
        "Саксофон живой, бас довольный, вечер удался.",
    ]
    llm = _Llm(
        {"phrases": drafts}, {"best": 1}, {"text": "Совсем другая фраза про саксофон и бас."}
    )
    assert await X.signature(llm, fl, []) == ("ok", drafts[1])  # type: ignore[arg-type]
    llm = _Llm({"phrases": drafts}, {"best": -1})
    assert await X.signature(llm, fl, []) == ("rejected", None)  # type: ignore[arg-type]

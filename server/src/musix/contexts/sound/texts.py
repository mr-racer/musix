"""LLM texts about the sound (spec §9): code builds the facts, the LLM writes drafts, a judge
picks one, an editor pass rewrites it against the facts, code applies only the owner's
explicit lines. A text is saved only when every step passes; otherwise the row says `none`
(no strong fact) or `rejected`, and nothing is generated again until the facts change.

The song «изюминка» keeps demo4/signature6.py's choice of facts; its voice is a music lover's
since 2026-12-26 (the owner: the old phrases were watery and read like an AI): sound only, no
names or titles, no timecodes, never "the beat drops"; what is rare for the genre is the trick,
and that rarity is marked by code from the Genius tags.
Not ported: the Genius description sentences (prod keeps the page's facts, not its text)."""

from __future__ import annotations

import hashlib
import json
import logging
import random
import re
from typing import Any

from musix.contexts.sound import derive as D
from musix.infra.llm import Llm, strip_fences

log = logging.getLogger("musix.sound")
NO_THINK = {"chat_template_kwargs": {"enable_thinking": False}}
SIGNATURE_VER = 2  # part of facts_hash: a prompt change regenerates

# ── facts ─────────────────────────────────────────────────────────────────────

STRING_ROLES = (
    "Cello",
    "Violin",
    "Viola",
    "Strings",
    "Strings Arranger",
    "Orchestra Arranger",
    "Conductor",
    "Cello Arranger",
)
# the wind players by name: «трубы, валторны» was said of every sax (The Working Hour, 2026-12-26)
WINDS_RU = (
    ("sax", "саксофон"),
    ("trumpet", "труба"),
    ("trombone", "тромбон"),
    ("french horn", "валторна"),
    ("tuba", "туба"),
    ("flugelhorn", "флюгельгорн"),
    ("flute", "флейта"),
    ("clarinet", "кларнет"),
    ("oboe", "гобой"),
)
WIND_ROLES = re.compile(r"brass|horn|woodwind|" + "|".join(k for k, _ in WINDS_RU))
CROWD = re.compile(r"толпа|крики толпы|аплодисменты")
GENRE_WORDS = {
    "хип-хоп": {"rap", "hip-hop", "hip", "trap"},
    "рок": {"rock", "punk", "metal", "grunge"},
    "электроника": {"house", "edm", "techno", "electronic", "electronica", "trance"},
    "поп": {"pop"},
}
FORM_RU = {
    "no_chorus": "нет припева",
    "sharp_turn": "резкий поворот посреди песни",
    "tempo_change": "меняется темп",
    "many_parts": "много разных частей",
}
EXTREMES_RU = {
    "very_wide": "всё разведено далеко в стороны, во всю ширину",
    "near_mono": "всё собрано в одну точку посередине",
    "bone_dry": "никакого эха, всё вплотную к уху",
    "drowned_in_echo": "всё тонет в эхе",
    "sparse": "играет мало что, почти пусто",
    "sharp_dynamics": "резкие перепады громкости",
    "voice_in_echo": "голос в сильном эхе",
    "bare_808": "голый 808 под голос",
}


def where(t: float, dur: float) -> str:
    x = t / max(dur, 1)
    return (
        "в самом начале"
        if x < 0.08
        else "в начале"
        if x < 0.25
        else "в середине"
        if x < 0.65
        else "ближе к концу"
        if x < 0.9
        else "в самом конце"
    )


def how_long(sec: float) -> str:
    return (
        "почти минуту"
        if sec < 55
        else "целую минуту"
        if sec < 70
        else "больше минуты"
        if sec < 85
        else "почти полторы минуты"
        if sec < 100
        else "около двух минут"
        if sec < 135
        else "больше двух минут"
    )


def genre(tags: list[str]) -> str:
    """The genre by a vote of the Genius tags, whole words: «Electronic Trap» is not rap
    (Billie Eilish came out hip-hop by a substring), Fall Out Boy's rock tags outvote one
    «Rap» for the featured rapper."""
    votes = dict.fromkeys(GENRE_WORDS, 0)
    for t in tags:
        words = set(
            re.split(r"[\s/]+", t.lower().replace("-pop", " pop").replace("-punk", " punk"))
        )
        for k, ws in GENRE_WORDS.items():
            if words & ws and not (k == "хип-хоп" and words == {"electronic", "trap"}):
                votes[k] += 1
    best = max(votes, key=lambda k: votes[k])
    return best if votes[best] else ""


VIOLINS = (
    "скрипка", "две скрипки", "три скрипки", "четыре скрипки", "пять скрипок", "шесть скрипок",
    "семь скрипок", "восемь скрипок", "девять скрипок", "десять скрипок",
)  # fmt: skip


def violins(n: int) -> str:
    return VIOLINS[n - 1] if n <= len(VIOLINS) else "больше десяти скрипок"


def background(f: dict[str, Any]) -> str:
    """What the phrase may take one touch of colour from: pace, parts, echo, what stands aside."""
    n = f["names"]
    out = [f"темп {f['tempo']['words']}"] if f["tempo"].get("words") else []
    for k in ("drums", "bass", "guitar", "piano", "other"):
        v = n.get(k)
        if v and v != "синты и прочее":
            out.append("бас" if k == "bass" and v != "808-бас" else v)
    if f.get("echo_w"):
        out.append(f["echo_w"])
    for st in f["stems"]:
        who = {"guitar": n.get("guitar"), "piano": n.get("piano"), "other": n.get("other")}
        v, pan = who.get(st["stem"]), st.get("pan") or 0.0
        if v and v != "синты и прочее" and abs(pan) >= 0.5:
            out.append(f"{v}: заметно {'слева' if pan < 0 else 'справа'}")
    sung = sum(b - a for a, b in f["lanes"].get("vocals", [])) / f["dur"]
    if 0.05 <= sung < 0.4:
        out.append("поют мало, больше играют")
    return "; ".join(out)


def credit_people(g: D.Genius) -> dict[str, list[str]]:
    """The credits that put a sound on the record (features5's credit_people)."""
    return {
        r: v
        for r, v in g.credits.items()
        if any(re.search(rx, (r or "").lower()) for rx, _ in D.CREDIT_FAMILY)
        and not (r or "").lower().startswith("video")
    }


def signature_facts(f: dict[str, Any], g: D.Genius) -> list[tuple[str, str]]:
    """(kind, text), the four most distinctive, or [] when nothing is distinctive enough:
    no phrase rather than a recap of traits (17 of 57 demo tracks had none)."""
    out: list[tuple[int, str, str]] = []
    why = f["scales"]["odd"]["why"]
    dur = f["dur"]
    gen = genre(g.tags)

    def rare(what: tuple[str, ...]) -> str:
        return f" (для жанра «{gen}» такое нечасто)" if gen in what else ""

    cp = credit_people(g)
    for o in why.get("odd", [])[:2]:  # an unusual sound with its place; a crowd is rare anywhere
        name = D.ODD_RU.get(o["cls"], o["cls"])
        name = {"телефон": "телефонный звонок"}.get(name, name)
        crowd = bool(CROWD.search(name))
        out.append(
            (
                10 if crowd else 9,
                "необычный звук",
                f"{where(o['t'], dur)} слышно: {name}"
                + (" (в студийной записи такое нечасто)" if crowd else ""),
            )
        )
    for form in why.get("form", []):
        if form == "late_beat":
            t0 = why["first_beat"]
            names = f.get("names") or {}
            ru = {
                "vocals": "голос",
                "bass": "бас",
                "guitar": names.get("guitar"),
                "piano": names.get("piano"),
                "other": names.get("other"),
            }
            before = [
                ru[ln["stem"]]
                for ln in f["lane_list"]
                if ln["stem"] in ru
                and ru[ln["stem"]]
                and any(a < t0 - 5 and b - a >= 4 for a, b in ln["segs"])
            ]
            alone = [str(x) for x in dict.fromkeys(before) if x != "синты и прочее"]
            out.append(
                (
                    10,
                    "форма",
                    f"{how_long(t0)} бита нет"
                    + (f", только: {', '.join(alone)}" if alone else "")
                    + "; потом вступает бит",
                )
            )
        elif form != "many_parts":
            out.append((6, "форма", FORM_RU[form]))
    strings = [r for r in STRING_ROLES if cp.get(r)]
    if strings:
        n_vln = len(cp.get("Violin") or [])
        parts = ([violins(n_vln)] if n_vln else []) + (["виолончель"] if cp.get("Cello") else [])
        arr = (
            any(r in cp for r in ("Strings Arranger", "Orchestra Arranger", "Conductor"))
            or n_vln >= 3
        )
        txt = ("играет живой струнный оркестр" if arr else "живые струнные") + (
            f": {', '.join(parts)}" if parts else ""
        )
        # an orchestra in hip-hop is the trick (owner ✓); one cello under a wall of sound is not
        out.append(
            (
                (9 if gen in ("хип-хоп", "рок") else 7) if arr else 5,
                "состав записи",
                txt + (rare(("хип-хоп", "рок")) if arr else ""),
            )
        )
    winds = [r.lower() for r, v in cp.items() if v and WIND_ROLES.search(r.lower())]
    if winds:
        named = [ru for k, ru in WINDS_RU if any(k in r for r in winds)]
        out.append(
            (
                8 if gen in ("хип-хоп", "рок") else 6,
                "состав записи",
                "живые духовые"
                + (f": {', '.join(named)}" if named else "")
                + rare(("хип-хоп", "рок")),
            )
        )
    backing = {n for r in ("Additional Vocals", "Background Vocals") for n in (cp.get(r) or [])}
    claps = cp.get("Handclaps") or []
    if len(claps) >= 3:
        out.append((7, "состав записи", f"живые хлопки: хлопают {len(claps)} человека"))
    if cp.get("Scratches") or cp.get("Turntables"):
        out.append((7, "состав записи", "скретчи диджея"))
    if g.credits.get("Vocal Samples"):
        out.append((5, "семпл", "чужой голос из семпла"))
    elif g.samples:
        out.append((4, "семпл", "в треке есть семпл"))
    fill = f["scales"]["tech"]["raw"]["fill"]
    if fill is not None and fill >= 0.36:
        # what the wall is made of, where the credits say; for rock a wall of guitars is the norm
        parts = (
            ([f"живые хлопки ({len(claps)} человека)"] if len(claps) >= 3 else [])
            + ([f"бэк-вокал ({len(backing)} человека)"] if len(backing) >= 3 else [])
            + (["чужой голос из семпла"] if g.credits.get("Vocal Samples") else [])
        )
        out.append(
            (
                6 if gen == "рок" else 9,
                "плотность",
                "всё забито под завязку, свободного места почти нет"
                + (f"; среди прочего {', '.join(parts)}" if parts else ""),
            )
        )
    if fill is not None and fill <= 0.12:
        out.append((8, "плотность", "очень пусто: играет мало что, между нотами тишина"))
    # traits only where the naming was calibrated; the bass type never was, so it is just «бас»
    tr = [
        ("бас" if t in ("808-бас", "синт-бас", "бас-гитара") else t)
        for t in f["traits"]
        if "эх" not in t and "сух" not in t
    ]
    for e in why.get("extremes", []):
        said = EXTREMES_RU[e]
        extra = (
            f" ({', '.join(x for x in tr if x in ('живые барабаны', 'гитара', 'бас-гитара'))})"
            if e == "very_wide" and any(x in tr for x in ("живые барабаны", "гитара"))
            else ""
        )
        out.append((7, "сведение", said + extra))
    if tr:
        out.append((1, "черты", ", ".join(tr)))
    out.sort(key=lambda r: -r[0])
    if not out or out[0][0] < 7:
        return []
    top = [(k, t) for _, k, t in out[:4] if k != "черты"]
    # width says little next to a player or a strange sound
    if any(k in ("состав записи", "необычный звук", "форма") for k, _ in top):
        top = [x for x in top if x[1] != EXTREMES_RU["very_wide"] and x[1] != "в треке есть семпл"]
    return [*top, ("фон", background(f))]


# ── the LLM passes ───────────────────────────────────────────────────────────

RULES = (
    "Ты пишешь подпись под песней в музыкальном приложении. Её читают, пока песня играет: "
    "взглянул, улыбнулся, слушаешь дальше.\n"
    "Голос: меломан, который вечером ставит другу пластинку. Тепло, спокойно, чуть с ленцой, "
    "разговорно. 8–16 слов: одна мысль и маленький поворот к ней, наблюдение или улыбка. Оба "
    "предложения, если их два, полные: хвост из одного слова («Спокойно.», «Непривычно.») не "
    "годится.\n"
    "Выбери в фактах то, что реально услышать и о чём приятно сказать: живые музыканты, странный "
    "призвук, долгое вступление без бита. Плотность и ширина годятся, когда больше ничего нет. Из "
    "«фона» можно взять одну деталь или ничего. Не перечисляй.\n"
    "Правда: только инструменты, числа и события из фактов. Слева и справа только то, про что это "
    "сказано в фактах. Не объясняй причин. Если факт помечен как нечастый для жанра, обыграй "
    "соседство (что рядом с чем играет), а не саму редкость.\n"
    "Язык: простой русский, фраза складная и понятная с первого раза, такая, какую человек "
    "скажет вслух. Без восклицаний и вопросов, имён, названий, латиницы, времени цифрами. Без "
    "слов «звучит», «звук», «сцена», «частоты», «аранжировка», «микс», «атмосфера», "
    "«пространство», «словно», «будто», «живое дыхание», «живая ткань», «цепляет», «ощущение». Не "
    "говори, что бит пропадает или молчит. 808 пиши цифрами.\n"
    "Напиши ШЕСТЬ разных вариантов: разные слова в начале, разный ход мысли, хотя бы два с лёгкой "
    "улыбкой.\n"
)
# the tone; four are drawn per song, so three thousand phrases do not share one template
TONE = (
    "Полторы минуты одно пианино с голосом. Бит подождёт, спешить некуда.",
    "Труба с хрипотцой, живая. С такой и дождь за окном к месту.",
    "Гитары разошлись по углам, голос остался посередине один.",
    "Вроде драм-машина, а рядом целый ряд смычков. И ведь уживаются.",
    "Контрабас ворчит где-то внизу, никому не мешает. Хорошо устроился.",
    "Поют тут мало, зато играют так, что и не надо.",
    "Эха столько, что голос приходит к тебе дважды.",
    "Хор подкрался под конец, как соседи на запах пирога.",
    "Никакого эха: поют прямо в ухо, как по секрету.",
    "Скретчи в середине, как привет из другого десятилетия.",
    "Припева так и не дождёшься. Да и бог с ним, без него хорошо сидим.",
    "Играют втроём, а места на диване ещё полно.",
)
JUDGE = (
    "Ты редактор с хорошим вкусом. Ниже факты о песне и варианты подписи к ней. Выбери один, "
    "который не стыдно показать: он правдив (ничего сверх фактов), складный по-русски, "
    "осмысленный и с характером. Не бери голый пересказ факта, вымученные шутки, странные "
    "сочетания слов и пафос. Если таких нет, ответь -1.\n"
    'Ответ — только JSON: {"best": номер_с_0_или_-1}'
)
PROOF = (
    "Ты корректор. Исправь в подписи только ошибки русского языка: падежи, согласование, "
    "опечатки, пунктуацию. Слова, тон и смысл не меняй. Если ошибок нет, верни как есть.\n"
    'Ответ — только JSON: {"text": "..."}'
)
EDITOR = (
    "Ты редактор коротких текстов о звуке музыки для внимательных слушателей. Ниже факты и "
    "черновик. Перепиши "
    "черновик, сохранив смысл и примерную длину:\n"
    "- убери всё, чего нет в фактах: имена, названия, инструменты, сравнения с другими записями, "
    "события, время;\n"
    "- не придумывай связей между фактами: «A, поэтому B» или «редкость для трека с A» — только "
    "если так сказано в "
    "фактах;\n"
    "- образные сравнения, которые не добавляют фактов («как удар», «как стена», «будто в одной "
    "комнате»), оставь: "
    "они делают текст живым;\n"
    "- исправь грамматику, согласование и слова, которых нет в русском языке;\n"
    "- убери штампы и обороты, по которым видно нейросеть («создаёт атмосферу», «это не просто…, "
    "а…», «звучание "
    "альбома», «бросается в глаза», «переплетаются», «растворяется», «прорастает», "
    "«характеризуется»), канцелярит "
    "и повторы;\n"
    "- пусть звучит живо и просто, как рассказ знакомого меломана, без восклицаний.\n"
    "{extra}"
    'Ответ — только JSON: {{"text": "..."}}'
)
STALE = re.compile(
    r"будто|словно|\bзвук|звучи|звучан|сцен|частот|аранжиров|микс|атмосфер|пространств|дыхани|"
    r"живая ткань|редк|нечаст|непривычн|необычн|цепля|ощущен|"
    r"создаё|погружа|раствор|перепл|наушник|\bслушай|[!?]",
    re.I,
)
GONE = re.compile(r"\b(бит|ритм|ударн|барабан)\w*[^.]*\b(исчез|пропа|молч|замолк|обрыва)", re.I)


# an instrument the phrase names has to be in the facts: (in the phrase, any of these in the facts)
PLAYED = (
    ("скрип", "скрип|струнн"),
    ("смычк", "скрип|струнн|виолонч"),
    ("виолонч", "виолонч"),
    ("оркестр", "оркестр"),
    ("гитар", "гитар"),
    ("рифф", "гитар"),
    ("клавиш", "клавиш|пиан|орган"),
    ("пиан", "пиан"),
    ("роял", "пиан"),
    ("орган", "орган"),
    ("синт", "синт"),
    ("сакс", "саксоф"),
    ("труб", "труб"),
    ("тромб", "тромб"),
    ("духов", "духов|сакс|труб"),
    ("флейт", "флейт"),
    (r"\bбас", "бас"),
    ("контрабас", "контрабас"),
    ("бочк", "бочк"),
    ("тарел", "тарел"),
    (r"\bхор", r"\bхор|бэк-вокал"),
    ("драм-машин", "драм-машин"),
    ("живые барабан", "живые барабан"),
    ("семпл", "семпл"),
    ("хлоп", "хлоп"),
    ("гол[оа]с", "голос|вокал|поют"),
)


def _words(t: str) -> list[str]:
    return re.findall(r"[а-яё0-9]+", t.lower())


def _threes(t: str) -> set[tuple[str, ...]]:
    w = _words(t)
    return {tuple(w[i : i + 3]) for i in range(len(w) - 2)}


def check_signature(phrase: str, facts_text: str) -> list[str]:
    """What code can tell: the owner's lines, words that give the machine away, a side or a time
    the facts do not name, a line lifted from the examples."""
    problems = []
    p, facts = phrase.lower(), facts_text.lower()
    if re.search(r"[A-Za-z]{2,}", phrase):
        problems.append("имена и названия нельзя")
    if re.search(r"\b\d{1,2}:\d\d\b", phrase):
        problems.append("таймкод")
    if m := STALE.search(p):
        problems.append(f"слово «{m[0]}»")
    if GONE.search(p):
        problems.append("бит не пропадает")
    if re.search(r"полминут|секунд", p) or ("минут" in p and "минут" not in facts):
        problems.append("времени нет в фактах")
    if "тишин" in p and "тишин" not in facts:
        problems.append("тишины нет в фактах")
    for part in re.split(r"[.,;]", p):
        for side in ("лев", "прав"):
            if re.search(
                rf"\b(с|в|по)?{side}(а|о|ую|ой|ом|ый|ая|ое|ого|ему|ее|ей|ые|ых)\b", part
            ) and not any(
                w in part and re.search(rf"{w}[^;]*: заметно с{side}", facts)
                for w in ("гитар", "клавиш", "пиан", "струнн", "духов")
            ):
                problems.append("стороны нет в фактах")
    if any(re.search(a, p) and not re.search(b, facts) for a, b in PLAYED):
        problems.append("инструмента нет в фактах")
    said = [_words(x) for x in re.split(r"[.…]+", p) if _words(x)]
    if len(_words(p)) < 6 or any(len(x) < 3 for x in said[1:]):
        problems.append("обрывок")
    if any(_threes(p) & _threes(t) for t in TONE):
        problems.append("взято из примера")
    return problems


async def _json(llm: Llm, prompt: str, key: str, kind: str, temperature: float, cache: bool) -> Any:
    raw = await llm.ask(
        prompt, kind=kind, temperature=temperature, extra_body=NO_THINK, cache=cache
    )
    raw = strip_fences(raw)
    return json.loads(raw[raw.index("{") : raw.rindex("}") + 1])[key]


async def edit(llm: Llm, facts_text: str, draft: str, extra: str = "") -> str:
    """The draft edited against the facts; the draft itself if the editor fails or wanders."""
    prompt = EDITOR.format(extra=(extra.strip() + "\n") if extra else "") + (
        f"\n\nФакты:\n{facts_text}\n\nЧерновик:\n{draft}"
    )
    try:
        out = str(await _json(llm, prompt, "text", "sound_edit", 0.2, True)).strip()
    except Exception:
        log.warning("sound editor pass failed", exc_info=True)
        return draft
    return out if 0.5 < len(out) / max(1, len(draft)) < 1.6 else draft


def facts_hash(facts: Any, ver: int) -> str:
    return hashlib.sha256(json.dumps([ver, facts], ensure_ascii=False).encode()).hexdigest()[:32]


async def signature(llm: Llm, fl: list[tuple[str, str]], used: list[str]) -> tuple[str, str | None]:
    """(state, text): ok + the phrase, none (no strong fact), rejected (nothing passed)."""
    if not fl:
        return "none", None
    facts_text = "Факты о песне:\n" + "\n".join(f"- [{k}] {t}" for k, t in fl)
    tone = random.Random(facts_text).sample(TONE, 4)  # noqa: S311 (a draw, not a secret)
    prompt = (
        RULES
        + "Примеры только для тона, их слова и шутки не бери:\n"
        + "\n".join(f"«{t}»" for t in tone)
        + (
            "\nУ других песен подписи начинались так, начни иначе: " + " | ".join(used[-12:])
            if used
            else ""
        )
        + '\nОтвет — только JSON: {"phrases": ["...", "...", "...", "...", "...", "..."]}'
        + f"\n\n{facts_text}"
    )
    good: list[str] = []
    for _ in range(3):  # six at a time until three pass the checks
        if len(good) >= 3:
            break
        try:
            drafts = await _json(llm, prompt, "phrases", "sound_signature", 0.8, False)
        except (ValueError, KeyError):  # bad JSON; an unreachable LLM raises Unavailable
            continue
        for d in drafts if isinstance(drafts, list) else []:
            phrase = str(d).strip().strip("«»")
            if phrase and phrase not in good and not check_signature(phrase, facts_text):
                good.append(phrase)
    if not good:
        return "rejected", None  # no phrase beats a bad one
    opts = "\n".join(f"{i}. {c}" for i, c in enumerate(good))
    try:
        best = int(
            await _json(
                llm,
                f"{JUDGE}\n\n{facts_text}\n\nВарианты:\n{opts}",
                "best",
                "sound_judge",
                0.0,
                True,
            )
        )
    except (ValueError, KeyError, TypeError):
        best = 0
    if not 0 <= best < len(good):
        return "rejected", None  # the judge found them all dull
    return "ok", await _proofread(llm, good[best], facts_text)


async def _proofread(llm: Llm, phrase: str, facts_text: str) -> str:
    """Grammar only: a proof that rewrote the phrase is dropped."""
    try:
        out = str(
            await _json(llm, f"{PROOF}\n\nПодпись:\n{phrase}", "text", "sound_edit", 0.0, True)
        ).strip()
    except (ValueError, KeyError):
        return phrase
    a, b = {w[:4] for w in _words(phrase)}, {w[:4] for w in _words(out)}
    same = len(a & b) >= 0.8 * max(len(a), len(b), 1)
    return out if same and not check_signature(out, facts_text) else phrase


# ── album and artist timeline (demo4/album6.py) ──────────────────────────────

ALBUM_VER = 1  # part of facts_hash: a prompt change regenerates
ALBUM_RULES = (
    "Пиши по-русски для человека, который слушает музыку внимательно. 2–3 связных предложения "
    "живым языком, как знакомый меломан рассказывает другу. Сначала — чем узнаётся звук этого "
    "альбома (поле «характер»), потом — что изменилось по сравнению с предыдущим альбомом "
    "артиста (поле «после_предыдущего», назови его и год и ВСЕ пункты из «изменения»). Если "
    "поля «после_предыдущего» нет — просто опиши звук альбома и не упоминай никакие другие "
    "альбомы. Слова «чуть» и «заметно» бери ровно из фактов, не усиливай. Метки слушателей "
    "перескажи как звук (электро-хоп — клубный, качающий; синти-поп — много синтов), не "
    "перечисляй их списком. Если предыдущего альбома нет — не сравнивай ни с чем. Никаких "
    "чисел, оценок, ударов в минуту.\n"
    "Нельзя: «звучание альбома», «характеризуется», «варьируется», «создавая», «атмосфера», "
    "«бросается в глаза», «дымка», «тонкий слой», «прозрачн», «привычн», «чем его другие "
    "работы», «где обычно», «это не просто», «пластинка», «Послушай», восклицания; не "
    "выдумывай инструменты и истории, которых нет в фактах.\n"
    "Образец тона (выдуманный альбом, бери манеру): «После камерного дебюта всё разрослось: "
    "струнные и хор, бас стал главным, и музыка навалилась плотной стеной. По сравнению с "
    "прошлым альбомом звук чуть шире — много эха, как в большом зале.»\n"
    'Ответ — только JSON: {"text": "..."}'
)
TIMELINE_RULES = (
    "Перескажи эти строки о том, как менялся звук {artist} от альбома к альбому, живым языком "
    "для меломана, 3–4 предложения, по порядку и с годами. Слова «чуть» и «заметно» бери как "
    "есть, не усиливай. Не добавляй фактов, не называй числа и не пиши слово «оценки». "
    'Ответ — только JSON: {{"text": "..."}}'
)
NUMBERS = re.compile(r"\d:\d\d|\d+\s*(bpm|удар)", re.IGNORECASE)
LATIN = re.compile(r"[A-Za-z][\w'’&.]*(?:\s+[A-Za-z0-9&][\w'’&.]*)*")


def latin_not_in(text: str, known: str) -> list[str]:
    """Latin names in the text that the facts don't carry (an album the model brought in from
    its own memory)."""
    k = known.lower()
    return [n for n in LATIN.findall(text) if n.lower().rstrip(".") not in k]


def check_album(text: str, known: str) -> list[str]:
    """The owner's lines for album texts: no album or name from outside the facts, no numbers;
    everything else is the editor's job."""
    problems = [f"чужое имя: {n}" for n in latin_not_in(text, known)]
    if NUMBERS.search(text):
        problems.append("числа и таймкоды нельзя")
    return problems


async def album_text(
    llm: Llm, artist: str, facts: dict[str, Any], used: list[str]
) -> tuple[str, str | None]:
    """(state, text): three drafts at rising temperature, each edited and checked."""
    known = json.dumps(facts, ensure_ascii=False)
    prompt = f"Альбом {artist} — «{facts['альбом']}». {ALBUM_RULES}\n\nФакты:\n{known}"
    avoid = ("Начни иначе, чем другие альбомы: " + " | ".join(used[-12:])) if used else ""
    for i in range(3):
        try:
            draft = str(
                await _json(llm, prompt, "text", "sound_album", 0.6 + 0.1 * i, False)
            ).strip()
        except (ValueError, KeyError):
            continue
        text = await edit(llm, known, draft, avoid)
        if not check_album(text, f"{known} {artist}"):
            return "ok", text
    return "rejected", None


async def timeline_text(llm: Llm, artist: str, rows: list[str]) -> tuple[str, str | None]:
    rows_text = "\n".join(rows)
    prompt = TIMELINE_RULES.format(artist=artist) + "\nСтроки:\n" + rows_text
    for i in range(3):
        try:
            draft = str(
                await _json(llm, prompt, "text", "sound_timeline", 0.5 + 0.1 * i, False)
            ).strip()
        except (ValueError, KeyError):
            continue
        text = await edit(llm, rows_text, draft)
        if not check_album(text, f"{rows_text} {artist}"):
            return "ok", text
    return "rejected", None

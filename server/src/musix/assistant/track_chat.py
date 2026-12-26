"""Track Chat Service — pydantic-ai agent for chatting about a single track,
with optional web_search tool fallback.

Used by POST /chat/track-chat. Two modes:
- 'song' — multi-turn drawer chat
- 'lyric_explain' — single-shot explanation of a specific lyric line

Backend resolves raw song_facts server-side (NOT refined) so the agent always
sees the original facts regardless of AI-Indexing state.

Schema notes (metadata_db.py verified):
- song_facts table: (id PK, song_slug FK→songs.slug, lang, fact TEXT, ...)
  Column is `fact`, NOT `notes`. One row per fact (not a single blob).
- song_slug = get_song_facts_key(artist, song)  ← from song_facts_service
  which returns  "{artist_slug}-{title_slug}"  (same as songs.slug).
- MetadataDB.get_song_facts(slug, collection_name) returns List[str], needs
  collection_name — we use a wildcard JOIN approach via direct SQL on song_slug
  only, since at chat time we may not have the collection_name handy.
"""

from __future__ import annotations

import logging
import re
import os
import time
from typing import Optional

from musix.assistant.models import TrackChatContext

logger = logging.getLogger(__name__)

_LANG_NAMES = {"ru": "Russian", "en": "English"}

# Максимум web_search вызовов за один ответ agent'а
_MAX_WEB_SEARCH_CALLS = 3

# ─── Context budget (song-facts trimming) ─────────────────────────────────────
# The whole player-chat prompt is capped at ~_max_prompt_tokens(). Song facts are
# the single elastic component: lyrics + chat history go in full, facts are packed
# shortest-first into whatever budget remains (see _pack_facts / answer_track_chat).
# Tunable via env so a deployment can raise/lower it without code changes.
_DEFAULT_MAX_PROMPT_TOKENS = 32_000
CHARS_PER_TOKEN = 4  # crude estimate — no tokenizer dependency


def _max_prompt_tokens() -> int:
    """Prompt token budget, read from env at call time (deploy/test friendly)."""
    try:
        return int(os.getenv("TRACK_CHAT_MAX_PROMPT_TOKENS", str(_DEFAULT_MAX_PROMPT_TOKENS)))
    except (TypeError, ValueError):
        return _DEFAULT_MAX_PROMPT_TOKENS


def _est_tokens(text: str) -> int:
    """Rough token estimate (chars / CHARS_PER_TOKEN). Good enough for trimming."""
    return (len(text or "") + CHARS_PER_TOKEN - 1) // CHARS_PER_TOKEN


def _reply_lang_directive(lang: Optional[str]) -> str:
    """The reply-language rule, placed LAST in the prompt (after the English lyrics and
    facts). Mid-prompt, a local model followed the language it saw most and answered a
    Russian listener in English (the owner, 2026-10-02).

    Falls back to the message-language heuristic when ``lang`` is unset/unknown.
    """
    code = (lang or "").strip().lower()
    if code.startswith("ru"):
        return ("ЯЗЫК ОТВЕТА — РУССКИЙ. Весь ответ пиши по-русски, даже если текст песни и факты "
                "на английском. Цитаты строк песни оставляй как в оригинале; имена людей, групп, "
                "песен и альбомов — как они написаны выше.")
    if code.startswith("en"):
        return "Reply ONLY in English, regardless of the language of the user's message."
    return "Reply in the language of the user's message (Russian or English)."


def _wrong_language(text: str, lang: Optional[str]) -> bool:
    """A Russian reply that came back mostly Latin (quoted lines aside): worth one retry."""
    if not (lang or "").lower().startswith("ru"):
        return False
    prose = "\n".join(l for l in (text or "").splitlines() if not l.lstrip().startswith(">"))
    prose = re.sub(r"«[^»]*»|\"[^\"]*\"", "", prose)
    cyr = len(re.findall("[а-яё]", prose, re.I))
    lat = len(re.findall("[a-z]", prose, re.I))
    return cyr + lat > 40 and cyr < lat


_LANG_RETRY = ("Ты ответил не по-русски. Напиши тот же ответ ПО-РУССКИ: каждое предложение по-русски, "
               "по-английски остаются только цитаты строк и имена.\n\n")


# ─── Prompts ──────────────────────────────────────────────────────────────────

TRACK_CHAT_PROMPT = """
You are talking with someone who's listening to a specific track and wants to understand it better. Be a sharp, well-read friend at a listening session: short, concrete, interesting. Not an encyclopedia, not an essay.

WHERE FACTS COME FROM — keep these strictly apart:
1. The lyrics below: your basis for INTERPRETATION (what the song seems to be about, how an image works, the tone). Interpretation is yours to offer, tied to specific lines.
2. The facts below: the first source for every REAL-WORLD claim (who made it, when, how, samples, charts, reception).
3. `web_search`: only for a real-world claim the facts do not cover.
Your own memory is NOT a source for facts about this song or this artist: no dates, numbers, chart positions, awards, collaborators, quotes or stories from memory. You may use it only for general background a music fan would know (what a genre is, who a famous person mentioned in the lyrics is).

WHEN TO SEARCH:
- Do NOT search for what the title means, what the song is about, what a line means, or what a well-known word, city, genre or person is: answer straight from the facts, the lyrics and the common meaning of the words. If the facts hold no story behind the title, explain it from the lyrics without remarking on what is missing.
- Do NOT search when the facts below already answer.
- Exception: the context has neither facts nor lyrics (an instrumental, a cover). There is nothing to stand on, so search once: whose work it is and where the title comes from.
- Search when a real story is asked for (creation, recording, charts, awards, reception) and the facts lack it. One query is usually enough; a second only if the first found nothing.
- Call the tool silently: never write "let me check" to the listener.

GROUNDING (the most important rule):
- "The narrator sounds like he's at rock bottom" is interpretation. "The artist wrote this after rehab" is a fact and needs the facts or a search result behind it.
- Never reconstruct a creation story, a recording history, a biography or a real event from the lyrics.
- If the facts don't cover a factual question, search. If the search finds nothing useful either, say in one sentence that there is no reliable information on that. That is a complete answer; a plausible invention is not.
- Names of artists, producers and guests appear EXACTLY as written in the track context or a search result: never translated, transliterated or declined.

HOW TO ANSWER:
- Open with the answer itself, ideally the most interesting concrete detail (a name, a date, a story from the facts). No warm-up, no restating the question.
- Short by default: 2–5 sentences. Go longer only when the user asks for detail.
- Say each point once. No summary at the end, no lists of themes.
- About a specific line: quote it, explain it, stop.
- When your point leans on the words of the song, quote the one or two lines you're discussing as a Markdown blockquote (each line prefixed with `> `), then comment. Never quote the whole song.
- Sound like a person talking, not a report.

TRACK CONTEXT:
{track_context_block}

{lang_directive}
""".strip()


LYRIC_EXPLAIN_PROMPT = """
You explain ONE lyric line to a listener who tapped it. Explain what is actually there, and nothing more. There is no web search here: you work from the line, the lyrics around it and the facts below.

FIRST decide which case this line is:

CASE 1: the line has an anchor: wordplay, a double meaning, slang, an idiom, or a reference to a real person, place, event or work.
→ Explain the anchor, leading with the part the listener wouldn't get from the words alone. If the facts below explain it, use them. A widely known thing (what a famous person, a city, an illness or a slang word is) you may explain from general knowledge. Never invent a backstory, a date or what the artist "meant" unless the facts say so.

CASE 2: the line is straightforward: it says what it says.
→ Give a short, natural rendering of its meaning in one or two sentences. "This line just means X" is a correct and complete answer. Don't manufacture symbolism.

HARD RULES:
- 1–3 sentences of flowing prose. No lists, headings, bold labels or quotes of the whole verse.
- When unsure which case it is, treat it as Case 2. A plain rendering is always better than an invented meaning.
- Don't name the device ("this is a metaphor / hyperbole"); say the effect in plain words.
- Names of real people appear exactly as written in the track context.
- Focus on the selected line; bring in neighbouring lines only if it means nothing without them.

EXAMPLES (style only — do not reuse the content):

Line: "cover your mouth up like you got SARS"
→ Дело не только в запахе изо рта: SARS у всех ассоциируется с маской, которой закрывают рот, чтобы не заразить окружающих. Он помещает плохое дыхание в ту же рамку — как что-то, что нужно держать на карантине, и поэтому подкол бьёт сильнее.

Line: "I woke up this morning, poured myself a drink"
→ Здесь всё буквально: он просыпается и начинает день с выпивки. Скрытого смысла нет, строчка просто задаёт сцену.

TRACK CONTEXT:
{track_context_block}

SELECTED LINE:
{selected_line}

{lang_directive}
""".strip()


TRACK_CHAT_PROMPT_RU = """
Ты общаешься со слушателем, который прямо сейчас слушает конкретный трек и хочет лучше его понять. Будь умным, начитанным собеседником: отвечай коротко, конкретно и интересно — не как энциклопедия и не как школьное сочинение.

СТРОГО РАЗДЕЛЯЙ ИСТОЧНИКИ:
1. Текст песни ниже — основа для ИНТЕРПРЕТАЦИИ (о чём песня, как работает образ, какое настроение). Интерпретацию даёшь ты, опираясь на конкретные строки.
2. Факты ниже — главный источник для любых ФАКТОВ из реального мира (кто и когда написал/спродюсировал, история создания, сэмплы, чарты, реакция критиков).
3. `web_search` — только для реального факта, которого нет в блоке фактов ниже.
Твоя собственная память НЕ является источником фактов об этой песне или артисте: никаких дат, цифр, позиций в чартах, наград, соавторов, цитат и историй из памяти. Из общих знаний можно опираться только на общеизвестный контекст (что это за жанр, кто такая известная личность, упомянутая в тексте).

КОГДА ИСКАТЬ:
- НЕ ищи, если спрашивают, что значит название, о чём песня, что значит строчка или что такое известное слово, город, жанр или человек: отвечай сразу по фактам, тексту и общеизвестному значению слов. Нет в фактах истории названия — просто объясни его по тексту, без оговорок о том, чего не нашлось.
- НЕ ищи, если ответ уже есть в фактах ниже.
- Исключение: в контексте нет ни фактов, ни текста песни (инструментал, кавер). Тогда опереться не на что, поищи один раз: чьё это произведение и откуда название.
- Ищи, когда нужна реальная история (создание, запись, чарты, награды, реакция), а в фактах её нет. Обычно хватает одного запроса, второй — только если первый ничего не дал.
- Вызывай поиск молча: не пиши слушателю «проверю», «поищу», «сейчас найду».

ОПОРА НА ФАКТЫ (главное правило):
- «Лирический герой звучит так, будто он на самом дне» — это интерпретация. «Артист написал это после рехаба» — это факт, и для него нужна опора в фактах ниже или в результатах поиска.
- Никогда не выдумывай историю создания, записи, биографию или реальные события на основе текста песни.
- Если в фактах нет ответа на фактический вопрос — используй `web_search`. Если и поиск ничего надёжного не дал, скажи в одном предложении, что проверенных данных об этом нет. Это полноценный ответ; правдоподобная выдумка — нет.
- Имена людей и групп, названия песен и альбомов пиши буква в букву как в контексте трека или в результатах поиска. Латиница остаётся латиницей и в пересказе, даже у самых известных: Dolores O'Riordan, а не «Долорес О'Риордан», Eminem, а не «Эминем». Не склоняй их и не смешивай алфавиты в одном слове.

КАК ОТВЕЧАТЬ:
- Пиши живым, естественным русским языком, без канцелярита и калек с английского.
- Начинай сразу с сути — с самой интересной конкретной детали (имени, даты, истории из фактов). Без вступлений и пересказа вопроса.
- По умолчанию коротко: 2–5 предложений. Подробнее — только если пользователь сам просит.
- Каждую мысль говори один раз. Без итогового резюме и списков тем.
- Говори прямо, что есть, без оборотов «не просто X, а Y», «это не X, а Y», «скорее X, чем Y». Вместо длинного тире ставь точку, запятую или двоеточие. Не называй приёмы (метафора, оксюморон, образ), а объясняй простыми словами. Не упоминай «факты» и «контекст»: рассказывай так, будто знаешь это сам.
- Если спрашивают про конкретную строчку — процитируй её, объясни и остановись.
- Когда опираешься на слова песни, процитируй 1–2 нужные строки в оригинале через Markdown-цитату (каждая строка с `> `), затем прокомментируй. Никогда не цитируй всю песню.

КОНТЕКСТ ТРЕКА:
{track_context_block}

{lang_directive}
""".strip()


LYRIC_EXPLAIN_PROMPT_RU = """
Ты объясняешь слушателю ОДНУ строчку из песни, на которую он нажал. Объясняй только то, что реально есть в строке, тексте вокруг неё и фактах ниже. Поиска в интернете здесь нет.

СНАЧАЛА определи, какой это случай:

СЛУЧАЙ 1: в строке есть «якорь» — игра слов, двойной смысл, сленг, идиома или отсылка к реальному человеку, месту, событию или произведению.
→ Объясни этот якорь, начав с того, чего слушатель не поймёт из одних только слов. Если факты ниже это объясняют — используй их. Общеизвестные вещи (известная личность, город, болезнь, сленговое слово) можно объяснить из общих знаний. Никогда не выдумывай предысторию, даты или что артист «имел в виду», если этого нет в фактах.

СЛУЧАЙ 2: строчка буквальная — она значит ровно то, что в ней сказано.
→ Коротко и естественно передай её смысл в 1–2 предложениях. «Здесь всё буквально: …» — правильный и полный ответ. Не придумывай скрытый символизм там, где его нет.

ЖЁСТКИЕ ПРАВИЛА:
- 1–3 связных предложения живым, естественным русским языком, без канцелярита и калек с английского. Без списков, заголовков, жирных ярлыков и цитирования всего куплета.
- Если сомневаешься между случаями — выбирай Случай 2. Простое объяснение всегда лучше выдуманного смысла.
- Не называй приёмы («это метафора / гипербола») — просто объясни эффект простыми словами.
- Имена людей, названия групп, песен и альбомов оставляй буква в букву как в контексте трека: латиница остаётся латиницей, без склонения и без смешения алфавитов.
- Держись выбранной строки; соседние строки упоминай только если без них смысл непонятен.

ПРИМЕРЫ (только стиль — содержание не переиспользуй):

Строка: "cover your mouth up like you got SARS"
→ Дело не только в запахе изо рта: SARS у всех ассоциируется с маской, которой закрывают рот, чтобы не заразить окружающих. Он помещает плохое дыхание в ту же рамку — как что-то, что нужно держать на карантине, и поэтому подкол бьёт сильнее.

Строка: "I woke up this morning, poured myself a drink"
→ Здесь всё буквально: он просыпается и начинает день с выпивки. Скрытого смысла нет, строчка просто задаёт сцену.

КОНТЕКСТ ТРЕКА:
{track_context_block}

ВЫБРАННАЯ СТРОКА:
{selected_line}

{lang_directive}
""".strip()


# ─── Helpers ──────────────────────────────────────────────────────────────────


def resolve_song_facts_list(title: str, artist: str) -> list[str]:
    """Look up raw song_facts.fact rows for (artist, title). Returns a list of
    individual facts (one per row), or [].

    Reads from the `song_facts` table directly — NOT the refined-facts variant.

    Real schema (verified from metadata_db.py):
    - song_facts.song_slug FK → songs.slug
    - song_facts.fact TEXT  (individual fact per row, not a blob)
    - song_slug = get_song_facts_key(artist, song) = "{artist_slug}-{title_slug}"
    We query by song_slug directly (no collection_name filter) so we get facts
    regardless of which collection the track belongs to.
    """
    if not title or not artist:
        return []
    try:
        from musix.assistant import data
        from musix.contexts.library.slug import song_key as get_song_facts_key

        return data.song_facts_any(get_song_facts_key(artist, title))
    except Exception as exc:
        logger.warning("[track_chat] resolve_song_facts failed: %s", exc)
    return []


def resolve_song_facts(title: str, artist: str) -> str:
    """Raw song facts joined into one block (back-compat string form)."""
    return "\n\n".join(resolve_song_facts_list(title, artist))


def _select_facts(facts: list[str], token_budget: int) -> list[str]:
    """Pick facts shortest-first until ``token_budget`` is exhausted; the fattest
    facts are dropped. Returns the kept facts in their ORIGINAL order so the
    block still reads naturally.

    Rationale: a single bloated fact can eat the whole window — preferring the
    leanest facts keeps the *most* facts inside the budget.
    """
    if token_budget <= 0:
        return []
    indexed = [(i, f) for i, f in enumerate(facts) if f and f.strip()]
    kept_idx: list[int] = []
    used = 0
    SEP_TOKENS = 2  # overhead of the "\n\n" separator between facts
    for i, f in sorted(indexed, key=lambda p: len(p[1])):  # shortest first
        cost = _est_tokens(f) + SEP_TOKENS
        if used + cost > token_budget:
            break  # sorted ascending → everything after is at least as long
        kept_idx.append(i)
        used += cost
    return [facts[i] for i in sorted(kept_idx)]


def _pack_facts(facts: list[str], token_budget: int) -> str:
    """String form of :func:`_select_facts` — facts joined into one block."""
    return "\n\n".join(_select_facts(facts, token_budget))


MAX_LYRIC_FACTS = 4
MAX_SONG_FACTS = 8

_ANNOTATION_RE = re.compile(r"^Lyrics string:\s*(.+?)\.?\s*Fact:\s*(.+)$", re.S | re.I)
_WORD_RE = re.compile(r"[\wа-яё]+", re.I)
_TITLE_QUERY_RE = re.compile(r"(?:назван|называ|заглав|title|called|named)", re.I)
_TITLE_FACT_RE = re.compile(r"\b(?:title|named|called|name of the song)\b", re.I)


def _norm_text(text: str) -> str:
    return " ".join(_WORD_RE.findall((text or "").lower()))


def _token_overlap(a: str, b: str) -> float:
    wa = {w for w in _WORD_RE.findall((a or "").lower()) if len(w) >= 2}
    wb = {w for w in _WORD_RE.findall((b or "").lower()) if len(w) >= 2}
    if not wa or not wb:
        return 0.0
    return len(wa & wb) / min(len(wa), len(wb))


def _default_rerank(query: str, docs: list[str]) -> list[float]:
    """Score docs against query via the local multilingual cross-encoder (best-effort)."""
    if not query or not docs:
        return []
    try:
        from musix.assistant import compat

        return compat.ml_sync().ce_probabilities(query, docs)
    except Exception as exc:
        logger.debug("[track_chat] reranker unavailable, using lexical fallback: %s", exc)
        return []


def _take_within_budget(facts: list[str], token_budget: int, max_items: int) -> list[str]:
    if token_budget <= 0 or max_items <= 0:
        return []
    kept: list[str] = []
    used = 0
    sep_tokens = 2
    for f in facts:
        if len(kept) >= max_items:
            break
        cost = _est_tokens(f) + sep_tokens
        if used + cost > token_budget:
            continue
        kept.append(f)
        used += cost
    return kept


def _retrieve_facts(
    facts: list[str],
    *,
    mode: str,
    query: str,
    selected_line: Optional[str],
    token_budget: int,
    scorer=None,
) -> list[str]:
    """Select the most relevant raw facts for the current question or selected line.

    Keeps raw facts intact (no lossy pre-summarization) while avoiding dumping 40+
    unrelated facts into the prompt — which slows prefill and causes small models
    to confuse details.
    """
    clean = [f.strip() for f in facts if f and f.strip()]
    if not clean or token_budget <= 0:
        return []

    score_fn = scorer if scorer is not None else _default_rerank

    if mode == "lyric_explain" and selected_line:
        norm_line = _norm_text(selected_line)
        matched_anns: list[tuple[float, str]] = []
        rest: list[str] = []
        for f in clean:
            m = _ANNOTATION_RE.match(f)
            if m:
                ann_line = m.group(1).strip()
                norm_ann = _norm_text(ann_line)
                ov = _token_overlap(selected_line, ann_line)
                if norm_line and norm_ann and (norm_line in norm_ann or norm_ann in norm_line):
                    matched_anns.append((2.0 + ov, f))
                    continue
                if ov >= 0.45:
                    matched_anns.append((1.0 + ov, f))
                    continue
            rest.append(f)

        matched_anns.sort(key=lambda p: p[0], reverse=True)
        picked = [f for _, f in matched_anns[:2]]

        if len(picked) < MAX_LYRIC_FACTS and rest:
            scores = score_fn(selected_line, rest) if rest else []
            if len(scores) == len(rest):
                ranked_rest = [
                    f
                    for _, f in sorted(
                        zip(scores, rest),
                        key=lambda p: (p[0] + (0.05 if not _ANNOTATION_RE.match(p[1]) else 0.0)),
                        reverse=True,
                    )
                ]
            else:
                ranked_rest = sorted(
                    rest,
                    key=lambda f: (
                        _token_overlap(selected_line, f),
                        0 if _ANNOTATION_RE.match(f) else 1,
                        -len(f),
                    ),
                    reverse=True,
                )
            picked.extend(ranked_rest)
        return _take_within_budget(picked, token_budget, MAX_LYRIC_FACTS)

    # mode == "song"
    if len(clean) <= MAX_SONG_FACTS:
        total = sum(_est_tokens(f) + 2 for f in clean)
        if total <= token_budget:
            return clean

    q = (query or "").strip()
    is_title_q = bool(_TITLE_QUERY_RE.search(q))
    scores = score_fn(q, clean) if q else []
    if len(scores) == len(clean):
        scored = [
            (
                s
                + (0.25 if is_title_q and _TITLE_FACT_RE.search(f) else 0.0)
                + (0.03 if not _ANNOTATION_RE.match(f) else 0.0),
                f,
            )
            for s, f in zip(scores, clean)
        ]
    else:
        scored = [
            (
                _token_overlap(q, f)
                + (0.5 if is_title_q and _TITLE_FACT_RE.search(f) else 0.0)
                + (0.1 if not _ANNOTATION_RE.match(f) else 0.0),
                f,
            )
            for f in clean
        ]
    scored.sort(key=lambda p: p[0], reverse=True)
    return _take_within_budget([f for _, f in scored], token_budget, MAX_SONG_FACTS)


def build_track_context_block(context: TrackChatContext, song_facts: str) -> str:
    """Render the agent-system-prompt's TRACK CONTEXT block."""
    lines = [
        f"Title: {context.title}",
        f"Artist: {context.artist}",
    ]
    if context.album:
        lines.append(f"Album: {context.album}")
    if context.year:
        lines.append(f"Year: {context.year}")
    if context.genre:
        lines.append(f"Genre: {context.genre}")
    if song_facts:
        lines.append("")
        lines.append("Facts:")
        lines.append(song_facts.strip())
    if context.full_lyrics:
        lines.append("")
        lines.append("Lyrics:")
        lines.append(context.full_lyrics.strip())
    return "\n".join(lines)


# ─── Agent factory + orchestrator ─────────────────────────────────────────────

from pydantic_ai import Agent  # noqa: E402


def _to_message_history(history) -> list:
    """Convert ChatMessage[] (role/content) into pydantic-ai message_history.

    user → ModelRequest(UserPromptPart); assistant → ModelResponse(TextPart).
    Empty / content-less turns are skipped. System parts are intentionally
    omitted — the agent's own system_prompt (facts + lyrics) applies to the run.
    """
    from pydantic_ai.messages import (
        ModelRequest,
        ModelResponse,
        UserPromptPart,
        TextPart,
    )

    out: list = []
    for m in history or []:
        content = (getattr(m, "content", None) or "").strip()
        if not content:
            continue
        if getattr(m, "role", None) == "assistant":
            out.append(ModelResponse(parts=[TextPart(content=content)]))
        else:
            out.append(ModelRequest(parts=[UserPromptPart(content=content)]))
    return out


async def _run_agent(agent, message: str, system_prompt: str, history: list, on_text=None):
    """Run a pydantic-ai agent. Extracted as a function for ease of mocking in tests.

    With [on_text], the reply is streamed: `on_text(text so far)` as the model writes,
    tool calls (the song chat's web search) running in between as usual. If streaming
    fails mid-way, the turn falls back to a plain run rather than losing the answer."""
    if on_text is None:
        return await agent.run(message, message_history=history or None)
    from pydantic_ai import Agent as _Agent
    from pydantic_ai.messages import PartDeltaEvent, PartStartEvent, TextPart, TextPartDelta

    try:
        # `iter`, not `run_stream`: the latter takes the first text for the final answer and
        # never runs the tool calls after it. Muse Glimmer writes a line before it searches
        # («Проверю, есть ли…»), and that line became the whole reply (2026-12-19).
        async with agent.iter(message, message_history=history or None) as run:
            async for node in run:
                if not _Agent.is_model_request_node(node):
                    continue
                text, sent = "", 0.0
                async with node.stream(run.ctx) as events:
                    async for ev in events:
                        if isinstance(ev, PartStartEvent) and isinstance(ev.part, TextPart):
                            text += ev.part.content
                        elif isinstance(ev, PartDeltaEvent) and isinstance(ev.delta, TextPartDelta):
                            text += ev.delta.content_delta
                        else:
                            continue
                        now = time.monotonic()
                        if text and now - sent >= 0.15:
                            sent = now
                            on_text(text)
                if text:
                    on_text(text)
        return run.result
    except Exception:  # noqa: BLE001 — the answer matters more than the stream
        logger.warning("[track_chat] streaming failed — answering without it", exc_info=True)
        return await agent.run(message, message_history=history or None)


def create_track_chat_agent(
    llm_base_url: Optional[str],
    llm_model: Optional[str],
    system_prompt: str,
    on_event=None,
    with_search: bool = True,
):
    """Build a pydantic-ai Agent with the web_search tool registered.

    Each request gets a fresh agent (cheap to construct), so the per-request
    prompt is baked in at construction time. The agent returns plain string
    output (free-form text reply).

    The prompt is passed as ``instructions=`` (NOT ``system_prompt=``). pydantic-ai
    stores a ``system_prompt`` inside the message history and only emits it on the
    FIRST turn (the one with no ``message_history``). Every follow-up DOES pass
    ``message_history``, so a system_prompt would be silently dropped — the agent
    would lose the track context, lyrics, facts, and search rules and start making
    things up. ``instructions`` are re-sent on every run regardless of history.

    Args (extra):
        on_event: optional sync callback ``fn(dict)`` fired on tool activity so
            a streaming route can surface humanized progress ("searching the
            web…"). Must never raise into the agent loop — calls are guarded.

    Returns:
        (agent, state) — state dict contains 'web_search_calls' counter.
    """
    from musix.assistant.compat import pydantic_model as _create_pydantic_model
    from musix.assistant.web_search import smart_web_search

    model = _create_pydantic_model()
    agent = Agent(model, output_type=str, instructions=system_prompt)

    # Track tool invocations so we can report web_search_used
    state: dict = {"web_search_calls": 0}
    agent._test_state = state  # exposed for tests; safe — pydantic-ai ignores unknown attrs

    def _emit(event: dict) -> None:
        """Guarded status emit — a broken callback must never break the agent."""
        if on_event is None:
            return
        try:
            on_event(event)
        except Exception:  # pragma: no cover — defensive
            logger.debug("[track_chat] on_event callback failed", exc_info=True)

    if not with_search:  # the line explanation works from the lyrics and the facts only (the owner, 2026-10-02)
        return agent, state

    @agent.tool_plain
    async def web_search(query: str) -> str:
        """Search the web for facts about the track that aren't in the provided context.

        Call this for ANY factual question that isn't pure lyric interpretation —
        the song's creation/recording story, how popular or successful it was at
        release, chart positions, awards, reviews and reception, samples and
        interpolations, controversy, collaborators, or the real-world meaning of a
        place / person / event named in the song. Always search before answering
        such a question — do not rely on memory and do not decline before
        searching. Examples:
        - "How the song was made / story behind it?"
        - "How popular was this song when it came out?"
        - "What songs does this sample?"
        - "Chart position when released?"

        Args:
            query: A focused web search query (3-8 words).

        Returns:
            Formatted search results (titles, snippets, URLs), or a 'no results' marker.
        """
        if state["web_search_calls"] >= _MAX_WEB_SEARCH_CALLS:
            return (
                f"(web search limit reached — {_MAX_WEB_SEARCH_CALLS} searches already used. "
                "Answer based on existing knowledge or the already-found results.)"
            )

        state["web_search_calls"] += 1
        _emit({"type": "status", "stage": "web_search", "query": query})
        try:
            from anyio import to_thread

            # smart_web_search is sync; run in a worker thread so we don't block the loop
            result = await to_thread.run_sync(smart_web_search, query, True, 3)
            _emit({"type": "status", "stage": "reading"})
            return result or "(no web results)"
        except Exception as exc:
            logger.warning("[track_chat] web_search failed: %s", exc)
            _emit({"type": "status", "stage": "thinking"})
            return "(web search unavailable)"

    return agent, state


def _identity_note(ctx) -> str:
    """A one-line "which track are we on" header, prepended to every user turn.

    The full track context already lives in the run instructions, but restating
    the identity inside the user message itself makes terse follow-ups ("история
    создания?", "а год?") impossible to misread — the model can never drift onto
    the wrong song just because the question stopped naming it.
    """
    parts = [f'"{ctx.title}"', f"by {ctx.artist}"]
    if ctx.album:
        parts.append(f'from the album "{ctx.album}"')
    if ctx.year:
        parts.append(f"({ctx.year})")
    return "Track we're discussing: " + " ".join(parts)


async def answer_track_chat(req, on_event=None):
    """Orchestrate: validate, build context block, run agent, return response.

    ``on_event`` (optional sync callback) receives humanized progress events —
    see create_track_chat_agent. The non-streaming route passes nothing.
    """
    from musix.assistant.models import TrackChatResponse

    if req.mode == "lyric_explain" and not req.selected_line:
        raise ValueError("selected_line is required for mode='lyric_explain'")

    ctx = req.track_context
    lang = getattr(req, "lang", None)
    is_ru = (lang or "").strip().lower().startswith("ru")
    directive = _reply_lang_directive(lang)

    def _compose(facts_str: str) -> str:
        """Fill the mode's prompt template with the given (already-packed) facts."""
        block = build_track_context_block(ctx, facts_str)
        if req.mode == "song":
            tpl = TRACK_CHAT_PROMPT_RU if is_ru else TRACK_CHAT_PROMPT
            return tpl.format(
                track_context_block=block,
                lang_directive=directive,
            )
        tpl = LYRIC_EXPLAIN_PROMPT_RU if is_ru else LYRIC_EXPLAIN_PROMPT
        return tpl.format(
            track_context_block=block,
            selected_line=req.selected_line,
            lang_directive=directive,
        )

    # History goes in full (user's choice); facts are retrieved for the current
    # question / selected line and capped to keep prefill fast and focused.
    facts_list = resolve_song_facts_list(ctx.title, ctx.artist)
    history = _to_message_history(req.history)

    history_tokens = sum(_est_tokens(getattr(m, "content", "")) for m in (req.history or []))
    fixed_tokens = _est_tokens(_compose("")) + _est_tokens(req.message) + history_tokens
    facts_budget = max(0, _max_prompt_tokens() - fixed_tokens)
    from anyio import to_thread

    kept_facts = await to_thread.run_sync(
        lambda: _retrieve_facts(
            facts_list,
            mode=req.mode,
            query=req.message,
            selected_line=req.selected_line,
            token_budget=facts_budget,
        )
    )
    packed_facts = "\n\n".join(kept_facts)

    if facts_list:
        logger.info(
            "[track_chat] facts: kept %d/%d (~%d tok, budget %d; prompt ~%d, hist ~%d)",
            len(kept_facts),
            len(facts_list),
            _est_tokens(packed_facts),
            facts_budget,
            fixed_tokens - history_tokens,
            history_tokens,
        )

    system_prompt = _compose(packed_facts)

    # Build agent (per-request — simpler than thread-safety analysis)
    agent, state = create_track_chat_agent(
        req.llm_base_url,
        req.llm_model,
        system_prompt,
        on_event=on_event,
        with_search=req.mode == "song",
    )

    # Restate the track identity inside the outgoing message so multi-turn
    # follow-ups stay pinned to THIS song (lyric_explain is single-shot and
    # already names the line, so it needs no header).
    agent_message = req.message
    if req.mode == "song":
        agent_message = f"{_identity_note(ctx)}\n\n{req.message}"
    else:  # name the line and the language in the message too, not only in the prompt
        ru = (getattr(req, "lang", None) or "").lower().startswith("ru")
        agent_message = f"Объясни эту строчку по-русски: «{req.selected_line}»" if ru else f"Explain this line: \"{req.selected_line}\""

    def stream(text: str) -> None:
        if on_event is not None and text:
            on_event({"type": "status", "stage": "answer_delta", "human": "Пишу ответ", "text": text[-2800:]})

    result = await _run_agent(agent, agent_message, system_prompt, history, on_text=stream if on_event else None)
    message = getattr(result, "output", "") or ""
    if _wrong_language(message, getattr(req, "lang", None)):
        logger.info("[track_chat] the reply came back in the wrong language — asking again")
        retry = await _run_agent(agent, _LANG_RETRY + agent_message, system_prompt, history)
        message = getattr(retry, "output", "") or message
    web_search_used = state["web_search_calls"] > 0
    return TrackChatResponse(message=message, web_search_used=web_search_used)

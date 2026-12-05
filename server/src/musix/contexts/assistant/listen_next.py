"""«Что послушать после?» inside track chat: code/recsys picks 4 real library tracks,
the LLM only explains why they fit after the current song (no hallucinated titles)."""

from __future__ import annotations

import logging
import re
import uuid
from typing import Any

import sqlalchemy as sa
from qdrant_client import AsyncQdrantClient
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from musix.contexts.assistant import listener
from musix.contexts.assistant.assemble import drop_reason, personal_score
from musix.contexts.assistant.knobs import Knobs
from musix.contexts.search.normalize import fold
from musix.infra.llm import Llm
from musix.infra.vectors import TRACKS, owned_by

log = logging.getLogger(__name__)
SM = async_sessionmaker[AsyncSession]
WANT = 4

_LISTEN_NEXT_RX = re.compile(
    r"(?:что\s+(?:послушать|включить)\s+(?:после|дальше|следующ\w*)"
    r"|что\s+дальше\s+(?:послушать|включить)"
    r"|похож\w*\s+после\s+эт\w*"
    r"|what\s+to\s+(?:listen|play)\s+next)",
    re.I,
)

_TRACK_SQL = """
SELECT t.id, t.title, t.title_display, t.artist_display, t.year, t.duration_ms,
       t.media_file_id, t.song_id, t.primary_artist_id, t.album_id,
       al.title AS album, coalesce(st.listens, 0) AS listens, st.last_played_at
FROM tracks t
LEFT JOIN albums al ON al.id = t.album_id
LEFT JOIN account_track_stats st ON st.track_id = t.id AND st.account_id = :a
WHERE t.account_id = :a AND t.deleted_at IS NULL
"""

_SEED = sa.text(_TRACK_SQL + " AND t.id = :id")
_BY_MF = sa.text(_TRACK_SQL + " AND t.media_file_id = ANY(:mfs)")
_SAME_ALBUM = sa.text(
    _TRACK_SQL + " AND t.album_id = :album AND t.id <> :seed"
    " ORDER BY coalesce(st.listens, 0) ASC, st.last_played_at ASC NULLS FIRST LIMIT 12"
)
_SHARED_PRODUCER = sa.text(
    _TRACK_SQL + """
    AND t.id <> :seed
    AND t.song_id IN (
        SELECT r2.song_id FROM song_relations r1
        JOIN song_relations r2 ON lower(r1.target_text) = lower(r2.target_text)
          AND r2.kind = 'producer'
        WHERE r1.kind = 'producer' AND r1.song_id = :song AND r2.song_id <> :song
    )
    ORDER BY coalesce(st.listens, 0) DESC LIMIT 12"""  # noqa: S608
)
_SEED_PRODUCERS = sa.text(
    "SELECT DISTINCT target_text FROM song_relations WHERE kind = 'producer' AND song_id = :song"
)
_SAME_ARTIST = sa.text(
    _TRACK_SQL + " AND t.primary_artist_id = :artist AND t.id <> :seed"
    " ORDER BY coalesce(st.listens, 0) DESC LIMIT 12"
)


def is_listen_next(message: str) -> bool:
    return bool(_LISTEN_NEXT_RX.search(fold(message or "")))


async def _pick_candidates(
    s: AsyncSession, q: AsyncQdrantClient, account_id: uuid.UUID, seed: dict[str, Any]
) -> list[tuple[dict[str, Any], str]]:
    """Return up to WANT (row, reason) pairs from the listener's own library."""
    a = {"a": account_id}
    seed_id = str(seed["id"])
    seed_song = seed.get("song_id")
    seed_artist = seed.get("primary_artist_id")

    # 1. Sound similarity pool (CLAP via Qdrant)
    clap_rows: list[dict[str, Any]] = []
    try:
        res = await q.query_points(
            TRACKS,
            query=str(seed["media_file_id"]),
            using="clap",
            limit=40,
            query_filter=owned_by(account_id, []),
        )
        mfs = [str(p.id) for p in res.points if str(p.id) != str(seed["media_file_id"])]
        if mfs:
            by_mf = {
                str(r["media_file_id"]): dict(r)
                for r in (
                    await s.execute(_BY_MF, {**a, "mfs": [uuid.UUID(m) for m in mfs]})
                ).mappings()
            }
            seen_s = {seed_song}
            for mf in mfs:
                r = by_mf.get(mf)
                if r is None or str(r["id"]) == seed_id or r["song_id"] in seen_s:
                    continue
                seen_s.add(r["song_id"])
                clap_rows.append(r)
    except Exception:
        log.warning("[listen_next] CLAP query unavailable", exc_info=True)

    # 2. Meaningful connection candidates (shared producer / same album / fallback same artist)
    conn_rows: list[tuple[dict[str, Any], str]] = []
    if seed_song:
        producers = [
            str(r[0]) for r in (await s.execute(_SEED_PRODUCERS, {"song": seed_song})).all() if r[0]
        ]
        if producers:
            prod_hits = [
                dict(r)
                for r in (
                    await s.execute(_SHARED_PRODUCER, {**a, "seed": seed["id"], "song": seed_song})
                ).mappings()
            ]
            label = f"общий продюсер ({producers[0]})"
            for r in prod_hits:
                if r.get("primary_artist_id") != seed_artist:
                    conn_rows.append((r, label))
    if seed.get("album_id"):
        alb_hits = [
            dict(r)
            for r in (
                await s.execute(_SAME_ALBUM, {**a, "seed": seed["id"], "album": seed["album_id"]})
            ).mappings()
        ]
        alb_title = seed.get("album") or "того же альбома"
        for r in alb_hits:
            conn_rows.append((r, f"с того же альбома «{alb_title}»"))

    fallback_rows: list[dict[str, Any]] = []
    if len(clap_rows) < WANT and seed_artist:
        fallback_rows = [
            dict(r)
            for r in (
                await s.execute(_SAME_ARTIST, {**a, "seed": seed["id"], "artist": seed_artist})
            ).mappings()
        ]

    all_ids = list(
        dict.fromkeys(
            [str(r["id"]) for r in clap_rows]
            + [str(r["id"]) for r, _ in conn_rows]
            + [str(r["id"]) for r in fallback_rows]
        )
    )
    if not all_ids:
        return []

    L, cands = await listener.load(s, account_id, all_ids, extra_recent=[seed_id])
    knobs = Knobs(taste="light", moment="ignore")

    def allowed(r: dict[str, Any]) -> bool:
        tid = str(r["id"])
        c = cands.get(tid)
        if c is None or tid == seed_id or r["song_id"] == seed_song:
            return False
        return drop_reason(c, L, knobs) is None

    # Score CLAP pool by relevance + personal taste
    scored_sound: list[tuple[float, dict[str, Any], list[str]]] = []
    n_clap = max(1, len(clap_rows))
    for i, r in enumerate(clap_rows):
        if not allowed(r):
            continue
        c = cands[str(r["id"])]
        rel = 1.0 - i / n_clap
        taste, why = personal_score(c, L)
        w = 0.3 * L.confidence
        # Small bonus for exploring beyond the exact same artist
        div = 0.08 if r.get("primary_artist_id") != seed_artist else 0.0
        scored_sound.append(((1 - w) * rel + w * taste + div, r, why))
    scored_sound.sort(key=lambda x: -x[0])

    picked: list[tuple[dict[str, Any], str]] = []
    used_ids: set[str] = {seed_id}
    used_songs: set[Any] = {seed_song}
    used_artists: set[Any] = set()

    # Reserve 1 slot for a connection track if available
    conn_pick: tuple[dict[str, Any], str] | None = None
    for r, label in conn_rows:
        if allowed(r) and str(r["id"]) not in used_ids:
            conn_pick = (r, label)
            break

    sound_target = WANT - (1 if conn_pick else 0)
    for _, r, why in scored_sound:
        if len(picked) >= sound_target:
            break
        tid = str(r["id"])
        aid = r.get("primary_artist_id")
        if tid in used_ids or r["song_id"] in used_songs:
            continue
        if aid is not None and aid in used_artists:
            continue
        reason = "похожее звучание и близко к твоему вкусу" if "fire_near" in why else "похожее звучание"
        picked.append((r, reason))
        used_ids.add(tid)
        used_songs.add(r["song_id"])
        if aid is not None:
            used_artists.add(aid)

    if conn_pick is not None and str(conn_pick[0]["id"]) not in used_ids:
        picked.append(conn_pick)
        used_ids.add(str(conn_pick[0]["id"]))
        used_songs.add(conn_pick[0]["song_id"])

    # Fill any remaining slots (relaxing artist uniqueness, then fallback)
    for _, r, _ in scored_sound:
        if len(picked) >= WANT:
            break
        tid = str(r["id"])
        if tid not in used_ids and r["song_id"] not in used_songs:
            picked.append((r, "похожее звучание"))
            used_ids.add(tid)
            used_songs.add(r["song_id"])
    for r, label in conn_rows:
        if len(picked) >= WANT:
            break
        tid = str(r["id"])
        if allowed(r) and tid not in used_ids and r["song_id"] not in used_songs:
            picked.append((r, label))
            used_ids.add(tid)
            used_songs.add(r["song_id"])
    for r in fallback_rows:
        if len(picked) >= WANT:
            break
        tid = str(r["id"])
        if allowed(r) and tid not in used_ids and r["song_id"] not in used_songs:
            picked.append((r, "от того же артиста"))
            used_ids.add(tid)
            used_songs.add(r["song_id"])

    return picked[:WANT]


_MARKER_RX = re.compile(r"\[\[(\d{1,2})]]")


def pick_marker(n: int) -> str:
    """The place of pick [n] (1-based) in the text: the client puts the track's card there,
    at the end of the paragraph about it, and the paragraphs part around the cards."""
    return f"[[{n}]]"


def place_markers(text: str, n: int) -> str:
    """Keep only the first marker of each of picks 1..n; markers the model dropped are left out —
    the client lays those cards after the text."""
    seen: set[int] = set()

    def keep(m: re.Match[str]) -> str:
        k = int(m.group(1))
        if k < 1 or k > n or k in seen:
            return ""
        seen.add(k)
        return m.group(0)

    out = _MARKER_RX.sub(keep, text)
    return re.sub(r"\n{3,}", "\n\n", out).strip()


def _fallback_text(picked: list[tuple[dict[str, Any], str]], lang: str) -> str:
    paras = []
    for i, (r, why) in enumerate(picked):
        t = r.get("title_display") or r["title"]
        paras.append(f"**{t}** — {r['artist_display']}: {why}.\n{pick_marker(i + 1)}")
    if lang.startswith("en"):
        return "Here is what fits well next from your library:\n\n" + "\n\n".join(paras)
    return "Вот что хорошо встанет следом из твоей библиотеки:\n\n" + "\n\n".join(paras)


async def answer_listen_next(
    sm: SM,
    q: AsyncQdrantClient,
    llm: Llm,
    account_id: uuid.UUID,
    track_id: uuid.UUID,
    lang: str,
    sink: Any,
) -> dict[str, Any] | None:
    sink.on_status({"stage": "library", "human": "Подбираю треки из твоей библиотеки"})
    async with sm() as s:
        seed_row = (await s.execute(_SEED, {"a": account_id, "id": track_id})).mappings().first()
        if seed_row is None:
            return None
        seed = dict(seed_row)
        picked = await _pick_candidates(s, q, account_id, seed)
    if not picked:
        return None

    seed_title = seed.get("title_display") or seed["title"]
    listing = "\n".join(
        f"{i + 1}. {r['artist_display']} — {r.get('title_display') or r['title']}"
        + (f" (альбом «{r['album']}»)" if r.get("album") else "")
        + f" — причина: {why}"
        for i, (r, why) in enumerate(picked)
    )
    is_ru = (lang or "ru").lower().startswith("ru")
    n = len(picked)
    marks = ", ".join(pick_marker(i + 1) for i in range(n))
    system = (
        "Ты музыкальный помощник. Слушатель спросил, что послушать после текущей песни. "
        "Треки из его библиотеки УЖЕ подобраны ниже. "
        "Напиши короткий живой ответ, объяснив, почему именно эти треки хорошо продолжат настроение.\n"
        "ФОРМАТ:\n"
        "- Можно начать одной короткой фразой-подводкой (не обязательно).\n"
        "- Затем по одному короткому абзацу (1–2 предложения) на каждый трек, строго в порядке списка. "
        "В абзаце назови трек и выдели его название **жирным**; объясни, чем он продолжит текущую "
        "песню (звучание, настроение, общий продюсер или альбом — опирайся на причину из списка).\n"
        f"- Каждый абзац заканчивай отдельной строкой с меткой его трека: {marks}. "
        "Метка — ровно одна на трек и только в конце его абзаца; на её место приложение поставит "
        "карточку трека, поэтому не перечисляй треки ещё раз в конце.\n"
        "- Без заголовков, списков и итогового резюме.\n"
        "СТРОГО: упоминай ТОЛЬКО треки из списка ниже, не придумывай и не добавляй никаких других песен. "
        "Отвечай по-русски."
        if is_ru
        else "You are a music assistant. The listener asked what to play next. "
        "The tracks from their library are ALREADY chosen below. "
        "Explain briefly and naturally why these tracks follow well.\n"
        "FORMAT:\n"
        "- You may open with one short lead-in sentence (optional).\n"
        "- Then one short paragraph (1–2 sentences) per track, in the list's order. Name the track "
        "with its title in **bold** and say why it follows the current song (sound, mood, shared "
        "producer or album — lean on the listed reason).\n"
        f"- End each paragraph with a line holding its track's marker: {marks}. Exactly one marker "
        "per track, only at the end of its paragraph: the app puts the track's card there, so do not "
        "list the tracks again at the end.\n"
        "- No headings, lists or closing summary.\n"
        "STRICT: mention ONLY the tracks listed below; never invent or name any other song."
    )
    prompt = (
        f"Сейчас играет: {seed['artist_display']} — «{seed_title}»\n\n"
        f"Подобранные треки из библиотеки:\n{listing}"
    )

    # the picks before the words: the client lays each card where the text reaches its marker,
    # while the answer is still streaming (it finds covers in its own library mirror)
    sink.on_status(
        {
            "stage": "picks",
            "human": "Объясняю выбор",
            "tracks": [
                {
                    "track_id": str(r["id"]),
                    "title": r.get("title_display") or r["title"],
                    "artist": r["artist_display"],
                }
                for r, _ in picked
            ],
        }
    )
    sink.on_status({"stage": "writing", "human": "Объясняю выбор"})
    try:
        text = (
            await llm.chat(
                [{"role": "system", "content": system}, {"role": "user", "content": prompt}],
                kind="track_chat_listen_next",
                temperature=0.35,
                max_tokens=560,
                cache=False,
                on_delta=lambda chunk: sink.on_status({"stage": "answer_delta", "text": chunk}),
            )
        ).strip()
    except Exception:
        log.warning("[listen_next] LLM explain failed, using fallback", exc_info=True)
        text = ""

    text = place_markers(text, n) if text else ""
    if not text:
        text = _fallback_text(picked, lang or "ru")

    return {
        "message": text,
        "web_search_used": False,
        "tracks": [
            {
                "track_id": str(r["id"]),
                "title": r.get("title_display") or r["title"],
                "artist": r["artist_display"],
                "why": why,
            }
            for r, why in picked
        ],
    }

"""«Что послушать после?» inside track chat: code/recsys picks 4 real library tracks,
the LLM only explains why they fit after the current song (no hallucinated titles)."""

from __future__ import annotations

import logging
import random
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


_SOUND = sa.text(
    "SELECT media_file_id, pace, echo, traits, evidence FROM sound_profiles"
    " WHERE media_file_id = ANY(:mfs)"
)
_VIBES = sa.text(
    "SELECT song_id, phrase FROM song_vibes WHERE song_id = ANY(:songs) AND lang = :lang AND phrase <> ''"
)
_SAMPLED = sa.text(
    "SELECT song_id, target_song_id, kind FROM song_relations"
    " WHERE kind IN ('sample', 'interpolation', 'sampled_by', 'interpolated_by')"
    " AND ((song_id = :song AND target_song_id = ANY(:songs))"
    " OR (target_song_id = :song AND song_id = ANY(:songs)))"
)
_SHARED_NAMES = sa.text(
    "SELECT r2.song_id, min(r2.target_text) FROM song_relations r1"
    " JOIN song_relations r2 ON lower(r2.target_text) = lower(r1.target_text)"
    " AND r2.kind = 'producer'"
    " WHERE r1.kind = 'producer' AND r1.song_id = :song AND r2.song_id = ANY(:songs)"
    " GROUP BY r2.song_id"
)
_PACES = ("slow", "unhurried", "medium", "brisk", "fast")
_YEARS_APART = 15  # a jump worth a word
# parts worth naming to a listener: a bass is in every second song
_TELLING = {
    "guitar": ("гитара", "guitar"),
    "piano": ("пианино", "piano"),
    "electric_piano": ("электропиано", "electric piano"),
    "strings": ("струнные", "strings"),
    "brass": ("медные духовые", "brass"),
    "winds": ("духовые", "winds"),
    "organ": ("орган", "organ"),
}


async def _name_producers(
    s: AsyncSession, seed: dict[str, Any], picked: list[tuple[dict[str, Any], str]]
) -> list[tuple[dict[str, Any], str]]:
    """Name the producer the two songs really share. The label carried the current song's
    first producer whoever the shared one was: wrong for 44% of the pairs in the library."""
    songs = [r["song_id"] for r, _ in picked if r.get("song_id")]
    rows = await s.execute(_SHARED_NAMES, {"song": seed.get("song_id"), "songs": songs})
    names = {k: v for k, v in rows.all()}
    return [
        (r, f"общий продюсер ({names[r['song_id']]})")
        if why.startswith("общий продюсер") and r.get("song_id") in names
        else (r, why)
        for r, why in picked
    ]


async def _context(
    s: AsyncSession, seed: dict[str, Any], rows: list[dict[str, Any]], ru: bool
) -> dict[str, Any]:
    """What the notes are made of: sound profiles, the player's checked one-line facts,
    samples between the current song and a pick, the current song's producers."""
    mfs = [r["media_file_id"] for r in (seed, *rows) if r.get("media_file_id")]
    songs = [r["song_id"] for r in rows if r.get("song_id")]
    song = seed.get("song_id")
    sound = (await s.execute(_SOUND, {"mfs": mfs})).mappings().all()
    vibes = (await s.execute(_VIBES, {"songs": songs, "lang": "ru" if ru else "en"})).all()
    sampled: dict[str, bool] = {}  # pick's song -> True when the pick took from the current one
    producers: list[str] = []
    if song:
        for sid, tid, kind in (await s.execute(_SAMPLED, {"song": song, "songs": songs})).all():
            took = kind in ("sample", "interpolation")  # song_id took from target_song_id
            sampled[str(tid if sid == song else sid)] = took != (sid == song)
        producers = [str(r[0]) for r in (await s.execute(_SEED_PRODUCERS, {"song": song})).all()]
    return {
        "sound": {str(r["media_file_id"]): dict(r) for r in sound},
        "vibes": {str(k): v for k, v in vibes},
        "sampled": sampled,
        "producers": [x for x in producers if x],
    }


def _about_current(phrase: str, seed: dict[str, Any], producers: list[str]) -> bool:
    """A story belongs here only when it leads back to the current song: it names the song,
    its artist or its producer. Any other fact, however good, fell out of nowhere (the
    owner, 2026-12-26)."""
    hay = f" {fold(phrase)} "
    title = fold(re.sub(r"\s*[\(\[].*", "", seed.get("title_display") or seed["title"]))
    names = [fold(x) for x in re.split(r",|&| feat\.? ", seed["artist_display"] or "")]
    names += [fold(x) for x in producers]
    if len(title.split()) > 1:  # «Naive» and «Stars» are also plain words
        names.append(title)
    return any(len(n) >= 3 and f" {n} " in hay for n in (x.strip() for x in names))


def _sound_diff(a: dict[str, Any], b: dict[str, Any], ru: bool) -> tuple[list[str], list[str]]:
    """(what stays, what changes) from the current song `a` to the pick `b`, the most
    audible first. Only calibrated traits and measured numbers."""
    from musix.contexts.sound import derive as D
    from musix.contexts.sound import words as W

    i = 0 if ru else 1
    ta, tb = set(a["traits"] or []), set(b["traits"] or [])
    ea, eb = a["evidence"] or {}, b["evidence"] or {}
    stays: list[str] = []
    changes: list[str] = []
    odd = eb.get("odd") or {}
    for o in (odd.get("odd") or [])[:1]:
        if ru and o.get("cls") in D.ODD_RU:
            changes.append(f"в записи слышно: {D.ODD_RU[o['cls']]}")
    if "late_beat" in (odd.get("form") or []) and (odd.get("first_beat") or 0) >= 25:
        t = int(round(odd["first_beat"], -1))
        changes.append((f"около {t} секунд играет без бита", f"no beat for about {t} seconds")[i])
    if "drums_live" in tb and "drum_machine" in ta:
        changes.append(("вместо драм-машины живые барабаны", "live drums instead of a machine")[i])
    elif "drum_machine" in tb and "drums_live" in ta:
        changes.append(("вместо живых барабанов драм-машина", "a drum machine, not live drums")[i])
    elif "drums_live" in tb and "drums_live" in ta:
        stays.append(("живые барабаны", "live drums")[i])
    new = [n[i] for k, n in _TELLING.items() if k in tb and k not in ta]
    if new:
        changes.append(("добавляется: ", "adds: ")[i] + ", ".join(new[:2]))
    stays += [n[i] for k, n in _TELLING.items() if k in tb and k in ta][:2]
    if a["pace"] in _PACES and b["pace"] in _PACES:
        d = _PACES.index(b["pace"]) - _PACES.index(a["pace"])
        if d == 0:
            stays.append((f"{W.PACE[b['pace']]} темп", f"{b['pace']} pace")[i])
        else:
            word = (("быстрее", "faster") if d > 0 else ("медленнее", "slower"))[i]
            changes.append((("заметно ", "much ") if abs(d) > 1 else ("чуть ", "a bit "))[i] + word)
    fa, fb = ((e.get("tech") or {}).get("fill") for e in (ea, eb))
    if fa is not None and fb is not None and abs(fb - fa) >= 0.12:
        changes.append(
            (("плотнее", "denser") if fb > fa else ("просторнее, играет меньше всего", "sparser"))[
                i
            ]
        )
    if b["echo"] == "hall" and a["echo"] in ("dry", "little"):
        changes.append(("много эха, как в зале", "a lot of echo, like a hall")[i])
    elif b["echo"] == "dry" and a["echo"] in ("noticeable", "hall"):
        changes.append(("почти без эха, вплотную", "almost no echo, close up")[i])
    if "few_vocals" in tb and "few_vocals" not in ta:
        changes.append(("почти без голоса", "hardly any vocals")[i])
    return stays[:2], changes[:3]


def notes(seed: dict[str, Any], r: dict[str, Any], why: str, ctx: dict[str, Any], ru: bool) -> str:
    """What there is to say about this pick next to the current song. Worked out by code, the
    model only words it: asked to compare by itself it read the table out."""
    i = 0 if ru else 1
    out = []
    took = ctx["sampled"].get(str(r.get("song_id")))
    if took is not None:
        out.append(
            (
                (
                    "связь: взяла сэмпл из текущей песни"
                    if took
                    else "связь: из неё взят сэмпл для текущей"
                ),
                ("link: samples the current song" if took else "link: the current song samples it"),
            )[i]
        )
    if "звучание" not in why:
        out.append(("связь: ", "link: ")[i] + why)
    vibe = ctx["vibes"].get(str(r.get("song_id")))
    if vibe and _about_current(vibe, seed, ctx["producers"]):
        out.append(("связь с текущей: ", "story: ")[i] + vibe)
    a = ctx["sound"].get(str(seed["media_file_id"]))
    b = ctx["sound"].get(str(r["media_file_id"]))
    if a and b:
        stays, changes = _sound_diff(a, b, ru)
        if stays:
            out.append(("остаётся: ", "stays: ")[i] + ", ".join(stays))
        if changes:
            out.append(("меняется: ", "changes: ")[i] + "; ".join(changes))
    y0, y1 = seed.get("year"), r.get("year")
    if y0 and y1 and abs(y1 - y0) >= _YEARS_APART:
        out.append((f"вышла в {y1}, текущая в {y0}", f"from {y1}, the current one from {y0}")[i])
    return " | ".join(out) or ("близка по звуку", "sounds close")[i]


# the tone, note → phrase (invented songs); three are drawn per song, so that the answers do
# not share one template: Muse copies an example's opening word for word
TONE = (
    ("остаётся: неспешный темп | меняется: вместо драм-машины живые барабаны",
     "Темп тот же, ленивый, только за установкой теперь живой человек: Nora Bell, **Paper Boats**."),
    ("меняется: добавляется: медные духовые; чуть быстрее",
     "Veld в **Glass Hour** прибавляют ходу и зовут медные."),
    ("остаётся: гитара | меняется: почти без голоса",
     "Гитара никуда не денется, а вот петь почти не будут: **Night Ferry** у The Lanes."),
    ("меняется: около 40 секунд играет без бита",
     "**Low Tide** у Ida Moss долго раскачивается, бита придётся подождать секунд сорок."),
    ("связь: общий продюсер (Tom Hale) | меняется: заметно медленнее",
     "За пультом снова Tom Hale, но Mark Dune в **Slow Fuse** никуда не торопится."),
    ("меняется: просторнее, играет меньше всего; много эха, как в зале",
     "После такой плотности у Oda Finn просторно, вся **Salt Road** утопает в эхе."),
    ("связь: с того же альбома | остаётся: струнные",
     "Пластинку можно не менять: **Second Window** Nora Bell отсюда же, и струнные на месте."),
    ("меняется: почти без эха, вплотную",
     "**Kitchen Radio** у Pale Horses суше и ближе, играют почти над ухом."),
)  # fmt: skip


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
        is_ru = (lang or "ru").lower().startswith("ru")
        picked = await _name_producers(s, seed, picked)
        ctx = await _context(s, seed, [r for r, _ in picked], is_ru)
    if not picked:
        return None

    seed_title = seed.get("title_display") or seed["title"]
    listing = "\n".join(
        f"{i + 1}. песня: {r.get('title_display') or r['title']} | артист: {r['artist_display']}"
        f" | заметка: {notes(seed, r, why, ctx, is_ru)}"
        for i, (r, why) in enumerate(picked)
    )
    n = len(picked)
    marks = ", ".join(pick_marker(i + 1) for i in range(n))
    system = (
        "Слушатель спросил, что поставить после текущей песни. Треки из его библиотеки УЖЕ "
        "подобраны ниже, у каждого есть заметка: что остаётся от текущей песни и что меняется. "
        "Скажи про каждый одну фразу, как друг за вертушкой: что сейчас услышишь на переходе.\n"
        "О ЧЁМ: выбери из заметки одну-две детали, самые слышные, остальное пропусти. Если есть "
        "связь с текущей песней, начни с неё. Сверх заметки ничего: ты этих песен не слышал, "
        "поэтому молчи про голос, настроение, смысл текста и известность. Если деталь в заметке "
        "одна, скажи только её, без добавок вроде «остальное как сейчас».\n"
        "КАК: разговорно и складно, 8–20 слов, законченная фраза. Слова заметки переводи на "
        "человеческий: «меняется», «добавляется», «текущая» в ответе не пиши. Четыре фразы "
        "строятся по-разному и не повторяют обороты друг друга. Порядковых слов («сначала», "
        "«потом», «далее», «завершает») нет.\n"
        "ПРИМЕРЫ (песни выдуманы; бери манеру, а не слова):\n"
        + "".join(f"{n} → {t}\n" for n, t in random.Random(str(seed["id"])).sample(TONE, 3))  # noqa: S311
        + "ФОРМАТ:\n"
        "- По абзацу на трек, в порядке списка. Артист и песня буква в букву как в списке, название "
        "песни **жирным**, без кавычек.\n"
        f"- После каждого абзаца отдельной строкой метка его трека: {marks}. Ровно одна метка на "
        "трек: на её место приложение поставит карточку, поэтому не перечисляй треки ещё раз.\n"
        "- Без вступления, заголовков, списков, итога, восклицаний и длинных тире. Без слов "
        "«идеально», «органично», «атмосфера», «вайб», «энергия», «волна», «звучание».\n"
        "СТРОГО: только треки из списка, никаких других песен. Отвечай по-русски."
        if is_ru
        else "The listener asked what to play after the current song. The tracks from their library "
        "are ALREADY chosen below; after the colon is what is notable about each next to the current "
        "one. Introduce each in one phrase, like a friend flipping through records.\n"
        "ABOUT: take one detail from the note, the most curious, two at most. Nothing beyond the "
        "note: you have not heard these songs, so stay silent on voice, mood, lyrics and fame.\n"
        "HOW: plain and spoken, 8-18 words, not the note's own wording. Build the phrases "
        "differently: the artist first in one, the song in another, the detail in a third. No "
        "ordinal openers ('first', 'then', 'finally').\n"
        "FORMAT:\n"
        "- One paragraph per track, in the list's order. The artist and the song exactly as listed, "
        "the title in **bold**, no quotes.\n"
        f"- After each paragraph a line holding its track's marker: {marks}. Exactly one marker per "
        "track: the app puts the track's card there, so do not list the tracks again.\n"
        "- No lead-in, headings, lists, closing summary, exclamation marks or long dashes. No "
        "'perfect', 'vibe', 'energy'.\n"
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
                temperature=0.7,
                max_tokens=2000,  # a reasoning model's thoughts count too: 560 cut Muse off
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

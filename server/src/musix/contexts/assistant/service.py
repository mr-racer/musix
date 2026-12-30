"""Turns: the API writes a row and defers a job; the `ai` worker runs v1's assistant
(or track chat) against the account, streams its progress frames over the WebSocket
(`assistant.stage`), stores the result and says `assistant.done`.

Frames go out through ONE pump task, in order: v1's `EventSink` is already the queue
that orders events coming from worker threads and from the loop."""

from __future__ import annotations

import asyncio
import contextlib
import datetime as dt
import json
import logging
import uuid
from types import SimpleNamespace
from typing import Any

import sqlalchemy as sa
from qdrant_client import AsyncQdrantClient
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from musix.contexts.assistant import schemas as S
from musix.contexts.assistant.models import assistant_turns
from musix.contexts.library.models import albums, lyrics, tracks
from musix.errors import NotFound
from musix.infra.changelog import notify
from musix.infra.llm import Llm
from musix.infra.ml_client import MlClient

SM = async_sessionmaker[AsyncSession]
log = logging.getLogger(__name__)
FRAME_MAX = 6000  # NOTIFY carries ≤ 8000 bytes; a progress frame never needs more


async def create(
    s: AsyncSession, account_id: uuid.UUID, kind: str, request: dict[str, Any]
) -> uuid.UUID:
    tid = await s.scalar(
        sa.insert(assistant_turns)
        .values(account_id=account_id, kind=kind, request=request)
        .returning(assistant_turns.c.id)
    )
    return uuid.UUID(str(tid))


async def get(
    s: AsyncSession, base_url: str, secret: bytes, account_id: uuid.UUID, turn_id: uuid.UUID
) -> S.TurnOut:
    from musix.contexts.library.service import get_tracks
    from musix.contexts.media.delivery import load_images

    row = (
        await s.execute(
            sa.select(assistant_turns).where(
                assistant_turns.c.id == turn_id, assistant_turns.c.account_id == account_id
            )
        )
    ).first()
    if row is None:
        raise NotFound("turn")
    ids = _track_ids(row.result) if row.result else []
    ts = await get_tracks(s, account_id, ids) if ids else []
    subject = ((row.result or {}).get("answer") or {}).get("subject") or {}
    next_album = ((row.result or {}).get("playlist") or {}).get("next_album") or {}
    return S.TurnOut(
        id=row.id,
        kind=row.kind,
        status=row.status,
        result=row.result,
        error=row.error,
        tracks={str(t.id): t for t in ts},
        images=await load_images(
            s,
            base_url,
            secret,
            [t.cover_image_id for t in ts]
            + [subject.get("image_id"), next_album.get("cover_image_id")]
            + [
                e.get("image_id")
                for e in ((row.result or {}).get("entities") or [])
                if isinstance(e, dict)
            ],
        ),
        created_at=row.created_at,
        finished_at=row.finished_at,
    )


async def with_tracks(
    s: AsyncSession,
    base_url: str,
    secret: bytes,
    account_id: uuid.UUID,
    cards: list[dict[str, Any]],
) -> S.DiscoveriesOut:
    from musix.contexts.library.service import get_tracks
    from musix.contexts.media.delivery import load_images

    ids = _track_ids(cards)
    ts = await get_tracks(s, account_id, ids) if ids else []
    return S.DiscoveriesOut(
        cards=cards,
        tracks={str(t.id): t for t in ts},
        images=await load_images(s, base_url, secret, [t.cover_image_id for t in ts]),
    )


def _track_ids(result: Any) -> list[uuid.UUID]:
    """Every `track_id` anywhere in a v1 payload."""
    out: dict[uuid.UUID, None] = {}

    def walk(x: Any) -> None:
        if isinstance(x, dict):
            for k, v in x.items():
                if k in ("track_id", "last_track_id") and isinstance(v, str):
                    with contextlib.suppress(ValueError):
                        out[uuid.UUID(v)] = None
                else:
                    walk(v)
        elif isinstance(x, list):
            for v in x:
                walk(v)

    walk(result)
    return list(out)[:200]


class _Pump:
    """Drains v1's EventSink queue into NOTIFYs, one at a time, in order."""

    def __init__(
        self, sm: SM, account_id: uuid.UUID, turn_id: uuid.UUID, queue: asyncio.Queue[Any]
    ) -> None:
        self.sm, self.account_id, self.turn_id, self.queue = sm, account_id, turn_id, queue

    async def run(self) -> None:
        while True:
            frame = await self.queue.get()
            if frame is None:
                return
            body = json.loads(json.dumps(frame, ensure_ascii=False, default=str))
            if len(json.dumps(body, ensure_ascii=False).encode()) > FRAME_MAX:
                body = {k: v for k, v in body.items() if k in ("type", "stage", "human", "intent")}
            try:
                async with self.sm() as s:
                    await notify(
                        s, self.account_id, "assistant.stage", turn=str(self.turn_id), frame=body
                    )
                    await s.commit()
            except Exception:  # a lost progress frame is not a lost answer
                log.warning("[assistant] frame not delivered", exc_info=True)


def bind(sm: SM, llm: Llm, conninfo: str, loop: asyncio.AbstractEventLoop) -> None:
    from musix.assistant import compat, data

    compat.bind_loop(loop)
    compat.set_llm(llm)
    compat.set_sessionmaker(sm)
    data.configure(conninfo)


async def run(
    sm: SM, llm: Llm, q: AsyncQdrantClient, ml: MlClient, conninfo: str, turn_id: uuid.UUID
) -> str:
    from musix.assistant import compat
    from musix.assistant.service import EventSink

    async with sm() as s:
        row = (
            await s.execute(
                sa.select(assistant_turns).where(assistant_turns.c.id == turn_id).with_for_update()
            )
        ).first()
        if row is None or row.status != "queued":
            return "skipped"
        await s.execute(
            sa.update(assistant_turns)
            .where(assistant_turns.c.id == turn_id)
            .values(status="running")
        )
        await s.commit()
    from musix.assistant import data
    from musix.infra.llm import turn_lock

    if row.created_at is not None:
        # what the listener waited before the turn even started: the queue's share
        log.info(
            "[assistant] turn %s started after %.1fs in the queue",
            turn_id,
            (dt.datetime.now(dt.UTC) - row.created_at).total_seconds(),
        )
    bind(sm, llm, conninfo, asyncio.get_running_loop())
    compat.set_config(await llm.config())
    req = dict(row.request)
    sink = EventSink(req.get("lang"))
    pump = asyncio.create_task(_Pump(sm, row.account_id, turn_id, sink.queue).run())
    status, result, error = "done", None, None
    data.turn_started()
    try:
        async with turn_lock(sm):
            if row.kind == "track_chat":
                result = await _track_chat(sm, q, llm, row.account_id, req, sink)
            else:
                result = await _assistant(sm, q, ml, llm, row.account_id, req, sink)
    except Exception as e:
        log.exception("[assistant] turn %s failed", turn_id)
        status, error = "error", f"{type(e).__name__}: {e}"[:500]
    finally:
        sink.queue.put_nowait(None)
        await pump
        # turns run side by side now: the connections close when the LAST one ends
        await asyncio.to_thread(data.turn_finished)
    async with sm() as s:
        await s.execute(
            sa.update(assistant_turns)
            .where(assistant_turns.c.id == turn_id)
            .values(status=status, result=result, error=error, finished_at=dt.datetime.now(dt.UTC))
        )
        await notify(s, row.account_id, "assistant.done", turn=str(turn_id), status=status)
        await s.commit()
    return status


async def _assistant(
    sm: SM,
    q: AsyncQdrantClient,
    ml: MlClient,
    llm: Llm,
    account_id: uuid.UUID,
    req: dict[str, Any],
    sink: Any,
) -> dict[str, Any]:
    from musix.assistant.models import AssistantRequest, AssistantResponse
    from musix.assistant.search_adapter import SearchAdapter
    from musix.assistant.service import run_assistant
    from musix.contexts.assistant import fast, listener
    from musix.contexts.assistant import knobs as K

    # what this chat already gave is not given again («ещё» means other songs)
    prev = [str(t) for t in ((req.get("slots") or {}).get("last_playlist_ids") or [])]

    try:
        quick = await fast.answer(sm, q, llm, account_id, req, sink, ml)
    except Exception:  # the library path is a shortcut: the agent still answers
        log.warning("[assistant] fast path failed — the agent takes the turn", exc_info=True)
        quick = None
    if quick is not None:
        return AssistantResponse(**quick).model_dump(mode="json")

    async def personal_filter(ids: list[str], cap: int, model: Any) -> list[str]:
        async with sm() as s:
            return await listener.prefilter(
                s,
                account_id,
                ids,
                cap,
                K.resolve(req.get("message", ""), model),
                extra_recent=prev,
            )

    hint = req.get("hint") or {}
    if hint.get("kind") == "about_artist" and hint.get("artist_slug"):
        req = {**req, "subject_artist_slug": req.get("subject_artist_slug") or hint["artist_slug"]}
    if hint.get("kind") == "about_song" and hint.get("track_id"):
        req = {**req, "subject_track_id": req.get("subject_track_id") or hint["track_id"]}
    body = {k: (str(v) if isinstance(v, uuid.UUID) else v) for k, v in req.items() if v is not None}
    areq = AssistantRequest.model_validate(body)
    adapter = SearchAdapter(sm, q, ml, account_id)

    async def open_playlist(message: str, plan: Any) -> Any:
        """«плейлист на час для дороги»: nothing to search the web for — the pool is the
        listener's own taste (design §6 в), the assembler orders it."""
        import math

        from musix.assistant.contracts import AudioResult

        if not listener.is_open(message, plan):
            return None
        k = K.resolve(message, plan.personal)
        want = plan.filters.count or req.get("limit") or 15
        if k.minutes:
            want = max(want, math.ceil(k.minutes * 60 / 210))
        sink.on_status({"stage": "library", "human": "Собираю из того, что ты любишь"})
        async with sm() as s:
            pairs = await listener.open_pool(s, account_id, want, k)
        if len(pairs) < 5:  # too little history to stand on: the web branch takes it
            return None
        hits = await adapter.track_hits([mf for _, mf in pairs])
        at = {t: i for i, (t, _) in enumerate(pairs)}
        hits.sort(key=lambda h: at.get(h.track.track_id, len(at)))
        return AudioResult(
            title="Для тебя",
            comment="",
            tracks=hits,
            want=want,
            notes=["open playlist from the listener's taste"],
        )

    result = await run_assistant(
        areq,
        search_service=adapter,
        qdrant=None,
        collection_name=str(account_id),
        current_user=SimpleNamespace(id=account_id),
        sink=sink,
        personal_filter=personal_filter,
        open_playlist=open_playlist,
    )
    meta = result.pop("_personal", None)
    out = AssistantResponse(**result).model_dump(mode="json")
    if meta is not None:
        try:
            await _personal(sm, account_id, req, out, meta, prev)
        except Exception:  # the branch's own list is still a good answer
            log.warning("[assistant] personal assembly failed", exc_info=True)
    try:
        await _enrich(sm, llm, account_id, req, out)
    except Exception:  # the extras are decoration: never cost the answer
        log.warning("[assistant] enrich failed", exc_info=True)
    return out


async def _personal(
    sm: SM,
    account_id: uuid.UUID,
    req: dict[str, Any],
    out: dict[str, Any],
    meta: dict[str, Any],
    prev: list[str],
) -> None:
    """The assembler over the agent's list (assistant-personal design §2): which of the
    pool the listener gets, in what order, and the code-written line saying so."""
    from musix.contexts.assistant import knobs as K
    from musix.contexts.assistant import listener

    pl = out.get("playlist") or {}
    tracks = pl.get("tracks") or []
    if not tracks:
        return
    message = req.get("message", "")
    k = K.resolve(message, meta.get("model"), objective=bool(meta.get("work")))
    want = int(meta.get("want") or len(tracks))
    named = bool((req.get("hint") or {}).get("artist_slug")) or bool(meta.get("artist"))
    async with sm() as s:
        rows, asm, nxt = await listener.apply(
            s, account_id, tracks, k, want, artist_named=named, extra_recent=prev
        )
    pl["tracks"] = rows
    pl["next_album"] = nxt
    pl["personal"] = {
        "knobs": K.as_dict(k),
        "moment": asm.moment,
        "bridge": asm.bridge,
        "weight": round(asm.weight, 2),
        "dropped": dict(asm.dropped),
    }
    line = listener.note(asm, nxt, req.get("lang") or "ru")
    if line:
        pl["blurb"] = f"{pl['blurb']} {line}" if pl.get("blurb") else line
    slots = out.get("slots") or {}
    slots["last_playlist_ids"] = [r["track_id"] for r in rows] or None
    out["slots"] = slots


_SOURCE_LABEL = {
    "genius": "Genius",
    "songfacts": "Songfacts",
    "wikipedia": "Википедия",
    "lastfm": "Last.fm",
}


async def _enrich(
    sm: SM, llm: Llm, account_id: uuid.UUID, req: dict[str, Any], out: dict[str, Any]
) -> None:
    """What the v2 page shows around an agent's answer: the subject's picture, links to
    the library's artists it names, its sources, what to ask next, and the few words
    under a web-built playlist."""
    from urllib.parse import urlparse

    from musix.contexts.assistant import fast
    from musix.contexts.library.models import artists
    from musix.contexts.search.normalize import fold

    ans = out.get("answer")
    pl = out.get("playlist")
    rows: list[dict[str, Any]] = []
    facts: list[str] = []
    async with sm() as s:
        if ans and ans.get("answer"):
            subj = ans.get("subject") or {}
            my_albums = (
                (
                    await s.execute(
                        sa.text(
                            "SELECT DISTINCT al.id, al.title, coalesce(al.original_year, al.year) AS year,"
                            " coalesce(ar.name, '') AS artist, al.cover_image_id"
                            " FROM albums al JOIN tracks t ON t.album_id = al.id"
                            " LEFT JOIN artists ar ON ar.id = al.album_artist_id"
                            " WHERE t.account_id = :a AND t.deleted_at IS NULL"
                        ),
                        {"a": account_id},
                    )
                )
                .mappings()
                .all()
            )
            q_fold = f" {fold(req.get('message', ''))} "
            # If the listener asked about an album in their library, attach it as the subject card.
            if subj.get("kind") != "song":
                matched_album = None
                if subj.get("kind") == "album" and subj.get("album_id"):
                    matched_album = next(
                        (al for al in my_albums if str(al["id"]) == str(subj["album_id"])), None
                    )
                if matched_album is None:
                    cands_al = [
                        al
                        for al in my_albums
                        if len(fold(al["title"])) >= 3 and f" {fold(al['title'])} " in q_fold
                    ]
                    if cands_al:
                        matched_album = max(cands_al, key=lambda al: len(fold(al["title"])))
                if matched_album is not None:
                    sub_parts = [p for p in (matched_album["artist"], matched_album["year"]) if p]
                    subj = {
                        "kind": "album",
                        "album_id": str(matched_album["id"]),
                        "title": matched_album["title"],
                        "subtitle": " · ".join(str(p) for p in sub_parts) or "альбом",
                        "image_id": str(matched_album["cover_image_id"])
                        if matched_album["cover_image_id"]
                        else None,
                    }
                    ans["subject"] = subj
            if subj.get("track_id"):
                with contextlib.suppress(ValueError):
                    subj["image_id"] = await s.scalar(
                        sa.select(tracks.c.cover_image_id).where(
                            tracks.c.id == uuid.UUID(subj["track_id"]),
                            tracks.c.account_id == account_id,
                        )
                    )
            elif subj.get("kind") == "album" and subj.get("album_id") and not subj.get("image_id"):
                with contextlib.suppress(ValueError):
                    img = await s.scalar(
                        sa.select(albums.c.cover_image_id).where(
                            albums.c.id == uuid.UUID(str(subj["album_id"]))
                        )
                    )
                    subj["image_id"] = str(img) if img else None
            elif subj.get("artist_slug"):
                a = artists.c
                subj["image_id"] = await s.scalar(
                    sa.select(sa.func.coalesce(a.photo_id, a.image_id, a.cutout_id)).where(
                        a.slug == subj["artist_slug"]
                    )
                )
            raw_ans = ans["answer"]
            text = f" {fold(raw_ans)} "
            mine = (
                await s.execute(
                    sa.text(
                        "SELECT DISTINCT ar.name, ar.slug FROM artists ar JOIN tracks t ON t.primary_artist_id = ar.id"
                        " WHERE t.account_id = :a AND t.deleted_at IS NULL"
                    ),
                    {"a": account_id},
                )
            ).all()
            links: list[dict[str, Any]] = [
                {"kind": "artist", "name": n, "slug": sl}
                for n, sl in mine
                if len(fold(n)) >= 3 and f" {fold(n)} " in text
            ][:8]
            seen_names = {fold(x["name"]) for x in links}
            # Library albums mentioned in the answer (prefer quoted or >= 5 chars to avoid false hits)
            for al in sorted(my_albums, key=lambda r: -len(r["title"])):
                ft = fold(al["title"])
                if len(ft) < 4 or ft in seen_names:
                    continue
                quoted = f"«{al['title']}»" in raw_ans or f'"{al["title"]}"' in raw_ans
                if quoted or (len(ft) >= 5 and f" {ft} " in text):
                    links.append({"kind": "album", "name": al["title"], "album_id": str(al["id"])})
                    seen_names.add(ft)
                if len(links) >= 14:
                    break
            # Library songs mentioned in quotes in the answer
            if len(links) < 16:
                my_songs = (
                    await s.execute(
                        sa.text(
                            "SELECT DISTINCT ON (lower(t.title)) t.id, t.title"
                            " FROM tracks t LEFT JOIN account_track_stats s"
                            "   ON s.track_id = t.id AND s.account_id = :a"
                            " WHERE t.account_id = :a AND t.deleted_at IS NULL"
                            " ORDER BY lower(t.title), coalesce(s.listens, 0) DESC"
                        ),
                        {"a": account_id},
                    )
                ).all()
                for tid, title in my_songs:
                    ft = fold(title)
                    if len(ft) < 4 or ft in seen_names:
                        continue
                    if f"«{title}»" in raw_ans or f'"{title}"' in raw_ans:
                        links.append({"kind": "song", "name": title, "track_id": str(tid)})
                        seen_names.add(ft)
                    if len(links) >= 18:
                        break
            entities = await _resolve_entities(s, account_id, raw_ans, ans.get("mentions") or [])
            if entities:
                out["entities"] = entities
                # Keep `links` populated in exact v2 shape so both web and older clients work seamlessly
                out["links"] = [
                    (
                        {
                            "kind": "artist",
                            "name": e["name"],
                            "slug": e["slug"],
                            "artist_id": e["artist_id"],
                        }
                        if e["kind"] == "artist"
                        else {"kind": "album", "name": e["name"], "album_id": e["album_id"]}
                        if e["kind"] == "album"
                        else {"kind": "song", "name": e["name"], "track_id": e["track_id"]}
                    )
                    for e in entities
                ]
            else:
                out["links"] = links
            labels: list[str] = []
            for e in ans.get("evidence") or []:
                if not e.get("used"):
                    continue
                if e.get("url"):
                    host = urlparse(e["url"]).netloc.removeprefix("www.")
                    label = (
                        "Википедия"
                        if "wikipedia.org" in host
                        else _SOURCE_LABEL.get(host.split(".")[0], host)
                    )
                else:
                    label = _SOURCE_LABEL.get(
                        str(e.get("source") or "").lower(), "Факты библиотеки"
                    )
                if label not in labels:
                    labels.append(label)
            out["sources"] = labels[:4]
            nxt: list[dict[str, Any]] = []
            if subj.get("kind") == "song" and subj.get("track_id"):
                t = subj.get("title") or ""
                nxt.append(
                    {
                        "q": f"Похожее по звуку на «{t}»",
                        "intent": "audio_search",
                        "hint": {"kind": "similar", "track_id": subj["track_id"]},
                    }
                )
            if subj.get("artist_slug") and subj.get("kind") == "artist":
                nxt.append(
                    {
                        "q": f"Хиты {subj.get('title')}",
                        "intent": "playlist",
                        "hint": {"kind": "hits", "artist_slug": subj["artist_slug"]},
                    }
                )
            about = (
                {"kind": "about_song", "track_id": subj["track_id"]}
                if subj.get("track_id")
                else {"kind": "about_artist", "artist_slug": subj["artist_slug"]}
                if subj.get("artist_slug")
                else None
            )
            for f in (ans.get("follow_ups") or [])[:2]:
                nxt.append({"q": f, "intent": "general", "hint": about})
            out["next"] = nxt
        if pl and pl.get("tracks") and not pl.get("blurb") and out.get("intent") == "playlist":
            ids = []
            for t in pl["tracks"]:
                with contextlib.suppress(ValueError, KeyError):
                    ids.append(uuid.UUID(t["track_id"]))
            rows = [
                dict(r)
                for r in (
                    await s.execute(
                        sa.text(f"{fast._TRACK} AND t.id = ANY(:ids)"),
                        {"a": account_id, "ids": ids},
                    )
                ).mappings()
            ]
            order = {i: n for n, i in enumerate(ids)}
            rows.sort(key=lambda r: order.get(r["id"], 0))
            facts = await fast._facts(s, rows, req.get("lang") or "ru")
            pl["source"] = pl.get("source") or "web"
    if pl and pl.get("tracks") and not pl.get("blurb") and out.get("intent") == "playlist" and rows:
        pl["blurb"] = await fast.write_blurb(
            llm,
            req.get("message", ""),
            pl.get("title") or "",
            rows,
            facts,
            "web",
            req.get("lang") or "ru",
        )


async def _track_chat(
    sm: SM,
    q: AsyncQdrantClient,
    llm: Llm,
    account_id: uuid.UUID,
    req: dict[str, Any],
    sink: Any,
) -> dict[str, Any]:
    from musix.assistant.models import ChatMessage, TrackChatContext, TrackChatRequest
    from musix.assistant.track_chat import answer_track_chat
    from musix.contexts.assistant import listen_next

    tid = uuid.UUID(str(req["track_id"]))
    if req.get("mode") == "song" and listen_next.is_listen_next(req.get("message", "")):
        nxt = await listen_next.answer_listen_next(
            sm, q, llm, account_id, tid, req.get("lang") or "ru", sink
        )
        if nxt is not None:
            return nxt
    async with sm() as s:
        t = (
            await s.execute(
                sa.select(
                    tracks.c.title,
                    tracks.c.artist_display,
                    tracks.c.year,
                    tracks.c.genre,
                    albums.c.title.label("album"),
                    lyrics.c.text.label("lyrics"),
                )
                .outerjoin(albums, albums.c.id == tracks.c.album_id)
                .outerjoin(lyrics, lyrics.c.media_file_id == tracks.c.media_file_id)
                .where(
                    tracks.c.id == tid,
                    tracks.c.account_id == account_id,
                    tracks.c.deleted_at.is_(None),
                )
            )
        ).first()
    if t is None:
        raise NotFound("track")
    treq = TrackChatRequest(
        track_context=TrackChatContext(
            title=t.title,
            artist=t.artist_display,
            album=t.album,
            year=t.year,
            genre=t.genre,
            full_lyrics=t.lyrics or "",
        ),
        mode=req["mode"],
        selected_line=req.get("selected_line"),
        history=[ChatMessage(**m) for m in req.get("history") or []],
        message=req["message"],
        lang=req.get("lang"),
    )

    def on_event(event: dict[str, Any]) -> None:
        sink.on_status(event)

    sink.on_status({"type": "status", "stage": "thinking"})
    res: Any = await answer_track_chat(treq, on_event=on_event)  # type: ignore[no-untyped-call]
    return dict(res.model_dump(mode="json"))


# v1 MetadataDB.HIDDEN_LABELS (+ the gate's rejects): what the strip must not show
_HIDDEN = ["other", "about_artist", "about_song", "gate:junk", "gate:roster"]
_IDEAS = sa.text("""
WITH mine AS (SELECT t.id, t.song_id, t.cover_image_id FROM tracks t
              WHERE t.account_id = :a AND t.deleted_at IS NULL),
     artists_mine AS (SELECT DISTINCT ta.artist_id FROM track_artists ta JOIN mine ON mine.id = ta.track_id)
SELECT f.subject_kind, f.subject_id, r.text
FROM fact_refinements r JOIN facts f ON f.id = r.fact_id
WHERE r.lang = :lang AND r.text IS NOT NULL AND length(r.text) <= 220
  AND NOT (r.labels ?| CAST(:hidden AS text[]))
  AND ((f.subject_kind = 'song' AND f.subject_id IN (SELECT song_id FROM mine))
    OR (f.subject_kind = 'artist' AND f.subject_id IN (SELECT artist_id FROM artists_mine)))
ORDER BY random() LIMIT :n
""")


async def ideas(
    s: AsyncSession, base: str, secret: bytes, account_id: uuid.UUID, lang: str, limit: int
) -> S.IdeasOut:
    from musix.contexts.library.models import artists, songs, tracks
    from musix.contexts.media.delivery import load_images

    rows = (
        await s.execute(_IDEAS, {"a": account_id, "lang": lang, "hidden": _HIDDEN, "n": limit * 4})
    ).all()
    picked: list[tuple[str, uuid.UUID, str]] = []
    seen: set[tuple[str, uuid.UUID]] = set()
    for kind, sid, text in rows:  # one fact per subject, so the picks never share one
        if (kind, sid) not in seen:
            seen.add((kind, sid))
            picked.append((kind, sid, text))
        if len(picked) >= limit:
            break
    song_ids = [sid for k, sid, _ in picked if k == "song"]
    artist_ids = [sid for k, sid, _ in picked if k == "artist"]
    by_song: dict[uuid.UUID, Any] = {}
    if song_ids:
        T, So, Ar = tracks.c, songs.c, artists.c
        q = (
            sa.select(So.id, So.title, Ar.name, T.id.label("track_id"), T.cover_image_id)
            .join(tracks, T.song_id == So.id)
            .outerjoin(artists, Ar.id == So.primary_artist_id)
            .where(So.id.in_(song_ids), T.account_id == account_id, T.deleted_at.is_(None))
            .order_by(So.id, T.cover_image_id.is_(None), T.added_at)
            .distinct(So.id)
        )
        by_song = {r.id: r for r in (await s.execute(q)).all()}
    by_artist: dict[uuid.UUID, Any] = {}
    if artist_ids:
        Ar = artists.c
        q2 = sa.select(Ar.id, Ar.name, Ar.slug, Ar.image_id, Ar.cutout_id).where(
            Ar.id.in_(artist_ids)
        )
        by_artist = {r.id: r for r in (await s.execute(q2)).all()}
    out: list[S.Idea] = []
    for kind, sid, text in picked:
        if kind == "song" and (r := by_song.get(sid)) is not None:
            out.append(
                S.Idea(
                    fact=text,
                    kind="song",
                    title=r.title,
                    artist=r.name,
                    track_id=r.track_id,
                    artist_slug=None,
                    image_id=r.cover_image_id,
                )
            )
        elif kind == "artist" and (a := by_artist.get(sid)) is not None:
            out.append(
                S.Idea(
                    fact=text,
                    kind="artist",
                    title=None,
                    artist=a.name,
                    track_id=None,
                    artist_slug=a.slug,
                    image_id=a.image_id or a.cutout_id,
                )
            )
    imgs = await load_images(s, base, secret, [i.image_id for i in out])
    return S.IdeasOut(ideas=out, images=imgs)


async def home(
    s: AsyncSession, base: str, secret: bytes, account_id: uuid.UUID, lang: str, hour: int | None
) -> S.AssistantHomeOut:
    from musix.contexts.assistant import home as H
    from musix.contexts.media.delivery import load_images

    got = await H.build(s, account_id, lang, hour)
    return S.AssistantHomeOut(
        orbit=got["orbit"],
        cards=got["cards"],
        sky=got["sky"],
        images=await load_images(s, base, secret, got["image_ids"]),
    )


async def front(
    s: AsyncSession,
    base: str,
    secret: bytes,
    account_id: uuid.UUID,
    *,
    lang: str,
    day: dt.date,
    hour: int,
    tz: int,
    sky: str,
) -> S.AssistantFrontOut:
    from musix.contexts.assistant import front as F
    from musix.contexts.library.service import get_tracks
    from musix.contexts.media.delivery import load_images

    got = await F.build(s, account_id, lang=lang, day=day, hour=hour, tz=tz, sky=sky)
    ts = await get_tracks(s, account_id, _track_ids(got["cards"]))
    images = [i for d in got["deals"] for t in d for i in t["images"]]
    images += (got["greeting"]["request"] or {}).get("images") or []
    images += [i for c in got["cards"] for i in c.get("images") or []]
    images += [t.cover_image_id for t in ts]
    return S.AssistantFrontOut(
        **got,
        tracks={str(t.id): t for t in ts},
        images=await load_images(s, base, secret, images),
    )


_HISTORY = sa.text("""
SELECT id, request->>'message' AS q, result->>'intent' AS intent, result->>'fast' AS fast, created_at,
       CASE WHEN request->'hint'->>'kind' = 'ready' THEN request->'hint'->>'name' END AS key,
       CASE WHEN jsonb_typeof(result->'playlist'->'tracks') = 'array'
            THEN jsonb_array_length(result->'playlist'->'tracks') ELSE 0 END AS songs,
       (SELECT array_agg(x->>'track_id') FROM (
          SELECT x FROM jsonb_path_query(result, '$.playlist.tracks[0 to 11]') AS x) y) AS first,
       left(result->'answer'->>'answer', 200) AS said
FROM assistant_turns
WHERE account_id = :a AND kind = 'assistant' AND status = 'done' AND result->>'intent' IS NOT NULL
  AND (CAST(:before AS timestamptz) IS NULL OR created_at < :before)
  AND coalesce(result->'clarify', '[]') IN ('null'::jsonb, '[]'::jsonb)
ORDER BY created_at DESC LIMIT :n""")


async def history(
    s: AsyncSession,
    base: str,
    secret: bytes,
    account_id: uuid.UUID,
    before: dt.datetime | None,
    limit: int,
) -> S.PastTurnsOut:
    """Past turns with something to show for them: a list shows three of its covers, an
    answer its first words. The turn itself opens by `GET /assistant/turns/{id}`."""
    from musix.contexts.media.delivery import load_images

    rows = (await s.execute(_HISTORY, {"a": account_id, "before": before, "n": limit + 1})).all()
    wanted = {uuid.UUID(t) for r in rows for t in r.first or [] if t}
    pictured = await s.execute(
        sa.select(tracks.c.id, tracks.c.cover_image_id).where(
            tracks.c.account_id == account_id, tracks.c.id.in_(wanted)
        )
    )
    cover: dict[uuid.UUID, str | None] = {t.id: t.cover_image_id for t in pictured}
    items = []
    for r in rows[:limit]:
        if not r.songs and not r.said:
            continue
        seen = dict.fromkeys(c for t in r.first or [] if t and (c := cover.get(uuid.UUID(t))))
        items.append(
            S.PastTurn(
                turn_id=r.id,
                q=r.q or "",
                intent=r.intent,
                fast=r.fast,
                key=r.key,
                at=r.created_at,
                songs=r.songs,
                covers=[str(c) for c in list(seen)[:3]],
                said=" ".join(r.said.split()) if r.said and not r.songs else None,
            )
        )
    return S.PastTurnsOut(
        items=items,
        more=rows[limit - 1].created_at if len(rows) > limit else None,
        images=await load_images(s, base, secret, [c for i in items for c in i.covers]),
    )


async def _resolve_entities(
    s: AsyncSession, account_id: uuid.UUID, answer_text: str, raw_mentions: list[dict[str, Any]]
) -> list[dict[str, Any]]:
    """Resolve LLM-declared entity mentions (artists, albums, songs) against the
    listener's library, returning enriched objects with cover/photo image_ids."""
    from musix.contexts.search.normalize import fold

    folded_answer = f" {fold(answer_text)} "
    lower_answer = answer_text.lower()

    artist_rows = (
        (
            await s.execute(
                sa.text(
                    "SELECT DISTINCT ar.id, ar.name, ar.slug,"
                    " COALESCE(ar.photo_id, ar.image_id, ar.cutout_id) AS image_id"
                    " FROM artists ar JOIN tracks t ON t.primary_artist_id = ar.id"
                    " WHERE t.account_id = :a AND t.deleted_at IS NULL"
                ),
                {"a": account_id},
            )
        )
        .mappings()
        .all()
    )

    by_artist: dict[str, dict[str, Any]] = {}
    for r in artist_rows:
        k = fold(r["name"])
        if k and k not in by_artist:
            by_artist[k] = dict(r)

    album_rows = (
        (
            await s.execute(
                sa.text(
                    "SELECT al.id, al.title, COALESCE(al.original_year, al.year) AS year, al.cover_image_id,"
                    " COALESCE(ar.name, MIN(t.artist_display)) AS artist_name"
                    " FROM albums al"
                    " JOIN tracks t ON t.album_id = al.id"
                    " LEFT JOIN artists ar ON ar.id = al.album_artist_id"
                    " WHERE t.account_id = :a AND t.deleted_at IS NULL"
                    " GROUP BY al.id, al.title, al.original_year, al.year, al.cover_image_id, ar.name"
                ),
                {"a": account_id},
            )
        )
        .mappings()
        .all()
    )

    by_album: dict[str, list[dict[str, Any]]] = {}
    for r in album_rows:
        k = fold(r["title"])
        if k:
            by_album.setdefault(k, []).append(dict(r))

    track_rows = (
        (
            await s.execute(
                sa.text(
                    "SELECT t.id, t.title, COALESCE(t.title_display, t.title) AS title_display,"
                    " t.artist_display, t.cover_image_id"
                    " FROM tracks t"
                    " WHERE t.account_id = :a AND t.deleted_at IS NULL"
                ),
                {"a": account_id},
            )
        )
        .mappings()
        .all()
    )

    by_track: dict[str, list[dict[str, Any]]] = {}
    for r in track_rows:
        d = dict(r)
        for cand in (r["title"], r["title_display"]):
            k = fold(cand or "")
            if k:
                by_track.setdefault(k, []).append(d)

    def _pick_by_artist(
        cands: list[dict[str, Any]], artist_hint: str | None, key: str
    ) -> dict[str, Any] | None:
        if not cands:
            return None
        if artist_hint:
            fh = fold(artist_hint)
            if fh:
                for c in cands:
                    fa = fold(c.get(key) or "")
                    if fa and (fh == fa or fh in fa or fa in fh):
                        return c
        for c in cands:
            fa = fold(c.get(key) or "")
            if fa and len(fa) >= 3 and f" {fa} " in folded_answer:
                return c
        return cands[0] if len(cands) == 1 else None

    resolved: list[dict[str, Any]] = []
    seen: set[tuple[str, str]] = set()

    def _add(item: dict[str, Any], uid: str) -> None:
        key = (item["kind"], uid)
        if key in seen:
            return
        seen.add(key)
        resolved.append(item)

    for m in raw_mentions or []:
        if not isinstance(m, dict):
            continue
        kind = str(m.get("kind") or "").strip().lower()
        raw_name = str(m.get("name") or "").strip()
        artist_hint = str(m.get("artist") or "").strip() or None
        if not raw_name:
            continue
        fn = fold(raw_name)
        if not fn:
            continue

        if kind == "artist":
            hit = by_artist.get(fn)
            if hit:
                aid = str(hit["id"])
                _add(
                    {
                        "kind": "artist",
                        "id": aid,
                        "artist_id": aid,
                        "slug": hit["slug"],
                        "name": hit["name"],
                        "mention": raw_name,
                        "image_id": hit["image_id"],
                    },
                    aid,
                )
        elif kind == "album":
            hit = _pick_by_artist(by_album.get(fn) or [], artist_hint, "artist_name")
            if hit:
                alid = str(hit["id"])
                sub = hit["artist_name"] or ""
                if hit.get("year"):
                    sub = f"{sub} · {hit['year']}" if sub else str(hit["year"])
                _add(
                    {
                        "kind": "album",
                        "id": alid,
                        "album_id": alid,
                        "name": hit["title"],
                        "subtitle": sub or None,
                        "mention": raw_name,
                        "image_id": hit["cover_image_id"],
                    },
                    alid,
                )
        elif kind == "song":
            hit = _pick_by_artist(by_track.get(fn) or [], artist_hint, "artist_display")
            if hit:
                tid = str(hit["id"])
                _add(
                    {
                        "kind": "song",
                        "id": tid,
                        "track_id": tid,
                        "name": hit["title_display"] or hit["title"],
                        "subtitle": hit["artist_display"] or None,
                        "mention": raw_name,
                        "image_id": hit["cover_image_id"],
                    },
                    tid,
                )

    def _pos(e: dict[str, Any]) -> int:
        for needle in (e.get("mention") or "", e.get("name") or ""):
            if needle:
                i = lower_answer.find(needle.lower())
                if i >= 0:
                    return i
        return 10**9

    resolved.sort(key=_pos)
    return resolved[:10]

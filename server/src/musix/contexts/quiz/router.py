import datetime as dt
import hashlib
import hmac
import time
import uuid
from pathlib import Path
from typing import Any

from fastapi import APIRouter, Request, Response
from fastapi.responses import FileResponse

from musix.api.deps import Auth, Session
from musix.contexts.media.delivery import load_images, sign
from musix.contexts.quiz import daily, service
from musix.contexts.quiz import schemas as S
from musix.errors import Conflict, NotFound, Unauthorized
from musix.quiz.errors import AlreadyAnswered, NoRoundAvailable, RoundNotFound

router = APIRouter(prefix="/quiz", tags=["quiz"])
# <audio> sends no Authorization header: the snippet route checks a signature instead
public = APIRouter(prefix="/quiz", tags=["quiz"])
AUDIO_TTL = int(service.ROUND_TTL_SEC) + 60
CLIP_TTL = 36 * 3600  # a day's game may be opened in the morning and finished at night


def _audio(
    request: Request, account_id: uuid.UUID, round_id: uuid.UUID, option_id: str | None = None
) -> str:
    st = request.app.state
    path = f"/api/v2/quiz/rounds/{round_id}/audio/{account_id}" + (
        f"/{option_id}" if option_id else ""
    )
    return str(st.settings.public_base_url) + sign(st.secrets.media_hmac, path, AUDIO_TTL)


@router.get("/modes", response_model=list[S.QuizMode])
async def modes(p: Auth, s: Session) -> Any:
    """Every mode with its pool size; an unavailable one is listed, not hidden."""
    return await service.list_modes(s, p.account_id)


@router.post("/rounds", response_model=S.RoundOut)
async def create_round(body: S.RoundIn, p: Auth, s: Session, request: Request) -> Any:
    try:
        built = await service.build_round(
            s, p.account_id, body.mode, body.snippet_sec, artist_id=body.artist_id
        )
    except NoRoundAvailable as e:
        raise Conflict(str(e)) from e  # a thin library is a normal state, said in plain words
    rid = built["round_id"]
    if built["option_audio"]:
        for o in built["options"]:
            o["audioUrl"] = _audio(request, p.account_id, rid, o.get("option_id"))
    built["audio_url"] = _audio(request, p.account_id, rid) if built["has_audio"] else None
    prompt = (built.get("meta") or {}).get("prompt") or {}
    covers = [o.get("cover_art_path") for o in built["options"]] + [prompt.get("cover_art_path")]
    built["images"] = await _images(request, s, covers)
    return built


async def _images(request: Request, s: Any, ids: list[Any]) -> dict[str, Any]:
    st = request.app.state
    wanted = [i for i in ids if isinstance(i, str) and i]
    return await load_images(s, str(st.settings.public_base_url), st.secrets.media_hmac, wanted)


@router.post("/rounds/{round_id}/answer", response_model=S.AnswerOut)
async def answer(
    round_id: uuid.UUID, body: S.AnswerIn, p: Auth, s: Session, request: Request
) -> Any:
    """Single-use. Writes no listen and no signal (I-1/I-2)."""
    try:
        out = await service.submit_answer(
            s, p.account_id, round_id, body.model_dump(exclude_none=True)
        )
    except RoundNotFound as e:
        raise NotFound("round") from e
    except AlreadyAnswered as e:
        raise Conflict("round already answered") from e
    out["images"] = await _images(request, s, [out["truth"].get("cover_art_path")])
    return out


@router.get("/daily/status", response_model=S.DailyStatus)
async def daily_status(p: Auth, s: Session, day: dt.date) -> Any:
    """`day` is the listener's own date."""
    return await daily.status(s, p.account_id, day)


@router.get("/daily", response_model=S.DailyOut)
async def daily_game(p: Auth, s: Session, request: Request, day: dt.date, lang: str = "ru") -> Any:
    """The day's questions, dealt when first opened, and what has been answered so far."""
    st = request.app.state
    out = await daily.open_day(s, p.account_id, day, lang if lang in ("ru", "en") else "ru")
    for q in out["questions"]:
        path = f"/api/v2/quiz/daily/{day.isoformat()}/clip/{p.account_id}/{q['n']}"
        q["clip_url"] = (
            str(st.settings.public_base_url) + sign(st.secrets.media_hmac, path, CLIP_TTL)
            if q.pop("has_audio")
            else None
        )
        q["options"] = q["options"] or []
    seen = [o["image"] for q in out["questions"] for o in q["options"]]
    seen += [q["cover"] for q in out["questions"]] + [a["image"] for a in out["answers"]]
    out["images"] = await _images(request, s, seen)
    return out


@router.post("/daily/{day}/answers", response_model=S.DailyAnswerOut)
async def daily_answer(
    day: dt.date, body: S.DailyAnswerIn, p: Auth, s: Session, request: Request
) -> Any:
    """In order, once each; sent again, it returns what was answered. Writes no listen and
    no signal (I-1/I-2)."""
    out = await daily.answer(s, p.account_id, day, body.n, body.option, body.value)
    out["images"] = await _images(request, s, [out["reveal"]["image"]])
    return out


def _check(request: Request, e: int, sig: str) -> None:
    secret = request.app.state.secrets.media_hmac
    want = hmac.new(secret, f"{request.url.path}{e}".encode(), hashlib.sha256).hexdigest()
    if e < time.time() or not hmac.compare_digest(want, sig):
        raise Unauthorized("bad or expired audio signature")


AUDIO_MIME = {
    ".flac": "audio/flac",
    ".mp3": "audio/mpeg",
    ".m4a": "audio/mp4",
    ".alac": "audio/mp4",
    ".aac": "audio/aac",
    ".ogg": "audio/ogg",
    ".opus": "audio/opus",
    ".wav": "audio/wav",
    ".aif": "audio/aiff",
    ".aiff": "audio/aiff",
    ".wv": "audio/wavpack",
    ".ape": "audio/x-ape",
    ".wma": "audio/x-ms-wma",
}


async def _serve(
    s: Any, account_id: uuid.UUID, round_id: uuid.UUID, option_id: str | None
) -> FileResponse:
    try:
        path = await service.round_audio(s, account_id, round_id, option_id)
    except RoundNotFound as e:
        raise NotFound("round") from e
    media_type = AUDIO_MIME.get(Path(path).suffix.lower(), "application/octet-stream")
    # no filename: "Artist - Title.flac" in Content-Disposition would give the answer away (v1)
    return FileResponse(
        path,
        media_type=media_type,
        headers={
            "X-Content-Type-Options": "nosniff",
            "Content-Security-Policy": "sandbox; default-src 'none'",
        },
    )


@public.get("/rounds/{round_id}/audio/{account_id}", include_in_schema=False)
async def round_audio(
    round_id: uuid.UUID, account_id: uuid.UUID, e: int, s: str, db: Session, request: Request
) -> Any:
    _check(request, e, s)
    return await _serve(db, account_id, round_id, None)


@public.get("/rounds/{round_id}/audio/{account_id}/{option_id}", include_in_schema=False)
async def option_audio(
    round_id: uuid.UUID,
    account_id: uuid.UUID,
    option_id: str,
    e: int,
    s: str,
    db: Session,
    request: Request,
) -> Any:
    _check(request, e, s)
    return await _serve(db, account_id, round_id, option_id)


@public.get("/daily/{day}/clip/{account_id}/{n}", include_in_schema=False)
async def daily_clip(
    day: dt.date, account_id: uuid.UUID, n: int, e: int, s: str, db: Session, request: Request
) -> Response:
    _check(request, e, s)
    return Response(
        await daily.sound_of(db, account_id, day, n),
        media_type="audio/mp4",
        headers={"X-Content-Type-Options": "nosniff", "Cache-Control": "private, max-age=86400"},
    )

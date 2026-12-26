import uuid
from typing import Any

from fastapi import APIRouter, Request, Response

from musix.api import etag
from musix.api.deps import Auth, Owner, Session
from musix.contexts.sound import field as F
from musix.contexts.sound import schemas as S
from musix.contexts.sound import service
from musix.contexts.sound.client import SoundClient
from musix.errors import NotFound

router = APIRouter(tags=["sound"])
STAGE_FPS = 10
# the frames' stems by extractor version: v2 stands the drums as their DrumSep parts
STAGE_STEMS = {
    1: "vocals,drums,bass,guitar,piano,other",
    2: "vocals,kick,snare,hats,toms,bass,guitar,piano,other",
}


@router.get(
    "/tracks/{track_id}/sound",
    response_model=S.TrackSound,
    responses={**etag.NOT_MODIFIED, 404: {"description": "No analysis yet; `state` says why"}},
)
async def get_track_sound(
    track_id: uuid.UUID, p: Auth, s: Session, request: Request, response: Response
) -> Any:
    """The sound of a track (spec sound-engine §10): the three ratings with facets, the
    certain instruments, tempo words, echo and width, sections, moments worth hearing, where
    each part sits, and the validated «изюминка». A 404 carries `state`: pending | running |
    failed | skipped | none."""
    mf = await service.media_file_of(s, p.account_id, track_id)
    if mf is None:
        raise NotFound("no such track")
    body, state, ver = await service.track_sound(s, mf)
    if body is None:
        raise NotFound("no sound analysis for this track yet", state=state)
    tag = etag.make("sound", mf, *ver)

    async def build() -> S.TrackSound:
        return body

    return await etag.conditional(request, response, tag, build)


@router.get(
    "/tracks/{track_id}/sound/stage",
    response_class=Response,
    responses={
        200: {
            "content": {"application/octet-stream": {}},
            "description": "gzip(int8[frames][stems][level, pan]) at 10 fps; level in half-dB "
            "below the loudest stem frame (0..-120), pan -100..100; stems in X-Stage-Stems order",
        },
        **etag.NOT_MODIFIED,
    },
)
async def get_track_stage(track_id: uuid.UUID, p: Auth, s: Session, request: Request) -> Response:
    """The live stage frames: where each stem sits and how loud, 10 times a second."""
    mf = await service.media_file_of(s, p.account_id, track_id)
    row = await service.stage_frames(s, mf) if mf else None
    if row is None:
        raise NotFound("no stage for this track yet")
    blob, at, ver = row
    tag = etag.make("stage", mf, at)
    headers = {
        "ETag": tag,
        "Cache-Control": "private, max-age=31536000, immutable",
        "X-Stage-Fps": str(STAGE_FPS),
        "X-Stage-Stems": STAGE_STEMS.get(ver, STAGE_STEMS[max(STAGE_STEMS)]),
    }
    if etag.matches(request, tag):
        return Response(status_code=304, headers=headers)
    return Response(blob, media_type="application/octet-stream", headers=headers)


@router.get(
    "/tracks/{track_id}/sound/field",
    response_class=Response,
    responses={
        200: {
            "content": {"application/octet-stream": {}},
            "description": "gzip(one line of JSON, a line feed, uint8[parts][6][n]). The JSON: "
            "fps, n and the parts low to high as they are named, each with y (pitch 0..1), sure "
            "(false: heard but only described), zones, since (s), lanes [from, to] (s) and the "
            "drums' hits [t, force]. The bytes: per part and frame its light, then its five "
            "zones from the left ear to the right, 0..255",
        },
        **etag.NOT_MODIFIED,
    },
)
async def get_track_field(
    track_id: uuid.UUID, p: Auth, s: Session, request: Request, cast: F.Cast = "wide"
) -> Response:
    """The sound field: which parts are heard, where between the ears and how loud, 20 times a
    second. `cast=compact` folds it to at most seven rows for a phone."""
    mf = await service.media_file_of(s, p.account_id, track_id)
    ver = await service.field_version(s, mf) if mf else None
    if mf is None or ver is None:
        raise NotFound("no sound field for this track yet")
    tag = etag.make("field", mf, *ver, F.VIEW_VER, cast)
    headers = {
        "ETag": tag,
        "Cache-Control": "private, max-age=3600",
    }  # names can change: revalidate
    if etag.matches(request, tag):
        return Response(status_code=304, headers=headers)
    blob = await service.field(s, mf, cast)
    return Response(blob, media_type="application/octet-stream", headers=headers)


@router.get(
    "/albums/{album_id}/sound",
    response_model=S.AlbumSound,
    responses={**etag.NOT_MODIFIED, 404: {"description": "Fewer than 3 analysed recordings"}},
)
async def get_album_sound(
    album_id: uuid.UUID, p: Auth, s: Session, request: Request, response: Response
) -> Any:
    """The album's sound pooled over its analysed recordings (≥3) and the album text."""
    if not await service.has_album(s, p.account_id, album_id):
        raise NotFound("no such album")
    body, ver = await service.album_sound(s, album_id)
    if body is None:
        raise NotFound("too few analysed recordings on this album", state="too_few")
    tag = etag.make("album_sound", album_id, *ver)

    async def build() -> S.AlbumSound:
        return body

    return await etag.conditional(request, response, tag, build)


@router.get(
    "/artists/{artist_id}/sound",
    response_model=S.ArtistSound,
    responses={**etag.NOT_MODIFIED, 404: {"description": "No album with ≥3 analysed recordings"}},
)
async def get_artist_sound(
    artist_id: uuid.UUID, p: Auth, s: Session, request: Request, response: Response
) -> Any:
    """The artist's pooled albums by year and how the sound moved between them."""
    if not await service.has_artist(s, p.account_id, artist_id):
        raise NotFound("no such artist")
    body, ver = await service.artist_sound(s, artist_id)
    if body is None:
        raise NotFound("no album with enough analysed recordings", state="too_few")
    tag = etag.make("artist_sound", artist_id, *ver)

    async def build() -> S.ArtistSound:
        return body

    return await etag.conditional(request, response, tag, build)


@router.get("/admin/sound/status", response_model=S.SoundStatus)
async def get_sound_status(p: Owner, s: Session, request: Request) -> S.SoundStatus:
    """The engine at a glance (owner): who holds the card, the batch on ml-sound, the queue."""
    st = request.app.state.settings
    health = None
    if st.ml_sound_url:
        c = SoundClient(st.ml_sound_url, st.ml_url)
        try:
            health = await c.sound_health()
        finally:
            await c.close()
    return await service.status(s, health)

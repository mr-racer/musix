import datetime as dt
import uuid
from typing import Annotated, Any, Literal

import sqlalchemy as sa
from fastapi import APIRouter, Query, Request, Response

from musix.api import etag
from musix.api.deps import Auth
from musix.contexts.identity.security import Principal
from musix.contexts.identity.service import get_settings
from musix.contexts.knowledge.service import knowledge_version
from musix.contexts.screens import achievements, history, service, shelf, shelf_pick, stats, weather
from musix.contexts.screens import schemas as S
from musix.contexts.screens.tasks import defer_texts
from musix.contexts.stream.models import taste_maps, taste_profile
from musix.errors import Invalid, NotFound
from musix.schemas import ID_LIST

router = APIRouter(tags=["screens"])


def _ctx(request: Request, p: Principal) -> service.Ctx:
    st = request.app.state
    return service.Ctx(
        st.sessionmaker, p.account_id, st.settings.public_base_url, st.secrets.media_hmac
    )


async def _tag(request: Request, p: Principal, shape: str, with_plays: bool = False) -> str:
    return await etag.tag_for(request, p.account_id, shape, with_plays)


def _uuids(raw: str) -> list[uuid.UUID]:
    try:
        return [uuid.UUID(x) for x in raw.split(",") if x][:200]
    except ValueError as e:
        raise Invalid("ids must be uuids") from e


TzOffset = Annotated[
    int, Query(alias="tzOffsetMinutes", ge=-840, le=840, description="UTC+3 → 180")
]


def _profile_version(account_id: uuid.UUID) -> Any:
    return (
        sa.select(taste_profile.c.updated_at)
        .where(taste_profile.c.account_id == account_id)
        .scalar_subquery()
    )


@router.get("/home", response_model=S.HomeOut, responses=etag.NOT_MODIFIED)
async def home(p: Auth, request: Request, response: Response, tz: TzOffset = 0) -> Any:
    # the pulse moves with the local day; «вайбики» change when the profile job runs; the
    # sky changes with the weather (a cached reading; a stale one refreshes in the background)
    st = request.app.state
    prefs = await _ctx(request, p).run(lambda s: get_settings(s, p.account_id))
    wx = await weather.peek(
        weather.latlon_of(prefs, st.settings.weather_latlon), st.settings.proxy_url
    )
    await achievements.remember_tz(st.sessionmaker, p.account_id, tz)
    shape = f"home:{tz}:{stats.local_today(tz)}:{wx.kind if wx else '-'}:{wx.sunset if wx else '-'}"
    tag, head = await etag.versioned_tag(
        request, p.account_id, shape, with_plays=True, also=(_profile_version(p.account_id),)
    )
    return await etag.conditional(
        request,
        response,
        tag,
        lambda: service.home(_ctx(request, p), head, tz, qdrant=st.qdrant, weather=wx),
    )


@router.get("/weather/places", response_model=list[S.PlaceOut])
async def weather_places(
    p: Auth, request: Request, q: str = Query(min_length=2, max_length=80)
) -> Any:
    """Cities for the settings' weather place (the home's sky): Open-Meteo's geocoding."""
    return await weather.places(q, request.app.state.settings.proxy_url)


@router.get("/stats", response_model=S.StatsOut, responses=etag.NOT_MODIFIED)
async def stats_tab(p: Auth, request: Request, response: Response, tz: TzOffset = 0) -> Any:
    """Listening summary, rhythm and engagement (the current streak moves with the day)."""
    await achievements.remember_tz(request.app.state.sessionmaker, p.account_id, tz)
    tag = await _tag(request, p, f"stats:{tz}:{stats.local_today(tz)}", with_plays=True)
    return await etag.conditional(request, response, tag, lambda: stats.stats(_ctx(request, p), tz))


@router.get("/stats/map", response_model=S.TasteMapOut, responses=etag.NOT_MODIFIED)
async def taste_map(p: Auth, request: Request, response: Response) -> Any:
    """«Сонар вкуса»: a separate shape — ~300 KB for a big library, rebuilt nightly."""
    at = _map_version(p.account_id)
    tag, _ = await etag.versioned_tag(request, p.account_id, "map", also=(at,))
    return await etag.conditional(request, response, tag, lambda: stats.taste_map(_ctx(request, p)))


def _map_version(account_id: uuid.UUID) -> Any:
    return (
        sa.select(taste_maps.c.updated_at)
        .where(taste_maps.c.account_id == account_id)
        .scalar_subquery()
    )


@router.get("/library/summary", response_model=S.LibrarySummaryOut, responses=etag.NOT_MODIFIED)
async def library_summary(p: Auth, request: Request, response: Response) -> Any:
    # «Пластинка дня» moves with the day, the albums' sound clusters with the nightly taste map
    tag, head = await etag.versioned_tag(
        request,
        p.account_id,
        f"summary:{dt.date.today()}",
        with_plays=True,
        also=(_map_version(p.account_id),),
    )
    return await etag.conditional(
        request, response, tag, lambda: service.library_summary(_ctx(request, p), head)
    )


async def _place(request: Request, p: Principal, tz: int) -> shelf.Place:
    st = request.app.state
    prefs = await _ctx(request, p).run(lambda s: get_settings(s, p.account_id))
    return shelf.Place(
        weather.latlon_of(prefs, st.settings.weather_latlon), st.settings.proxy_url, tz
    )


async def _shelf(request: Request, p: Principal, place: shelf.Place) -> S.LibraryShelfOut:
    return S.LibraryShelfOut(shelf=await shelf.show(_ctx(request, p), place))


@router.get("/library/shelf", response_model=S.LibraryShelfOut, responses=etag.NOT_MODIFIED)
async def library_shelf(p: Auth, request: Request, response: Response, tz: TzOffset = 0) -> Any:
    """«Полка»: the last one made."""
    place = await _place(request, p, tz)
    sky = shelf_pick.steady(*await weather.day(place.latlon, place.proxy))
    last = sa.text(
        "(SELECT (id, texts_at)::text FROM album_shelves WHERE account_id = :shelf_a"
        " ORDER BY id DESC LIMIT 1)"
    ).bindparams(shelf_a=p.account_id)
    tag, _ = await etag.versioned_tag(
        request, p.account_id, f"shelf:{tz}:{sky}", also=(last, _profile_version(p.account_id))
    )
    return await etag.conditional(request, response, tag, lambda: _shelf(request, p, place))


@router.post("/library/shelf/next", response_model=S.LibraryShelfOut)
async def library_shelf_next(p: Auth, request: Request, tz: TzOffset = 0) -> Any:
    """«Другая полка»: a new one for the listener's next vibe; its texts follow."""
    st = request.app.state
    place = await _place(request, p, tz)
    made = await shelf.make(st.sessionmaker, st.qdrant, st.ml, p.account_id, place, other=True)
    if made is not None:
        await defer_texts(st.queue, p.account_id)
    return await _shelf(request, p, place)


@router.get("/history", response_model=S.HistoryOut, responses=etag.NOT_MODIFIED)
async def listening_history(
    p: Auth,
    request: Request,
    response: Response,
    tz: TzOffset = 0,
    before: Annotated[dt.date | None, Query(description="only earlier local days")] = None,
    days: Annotated[int, Query(ge=1, le=31)] = 7,
) -> Any:
    """What has been playing, by days and sittings, the newest first."""
    seen = sa.text("(SELECT max(id) FROM listen_events WHERE account_id = :hist_a)").bindparams(
        hist_a=p.account_id
    )
    shape = f"history:{tz}:{before}:{days}"
    tag, _ = await etag.versioned_tag(request, p.account_id, shape, also=(seen,))
    return await etag.conditional(
        request, response, tag, lambda: history.page(_ctx(request, p), tz, before, days)
    )


@router.get("/albums/{album_id}", response_model=S.AlbumPageOut, responses=etag.NOT_MODIFIED)
async def album_page(album_id: uuid.UUID, p: Auth, request: Request, response: Response) -> Any:
    tag = await _tag(request, p, f"album:{album_id}", with_plays=True)
    return await etag.conditional(
        request, response, tag, lambda: service.album_page(_ctx(request, p), album_id)
    )


@router.get(
    "/artists/{artist_id}/page", response_model=S.ArtistPageOut, responses=etag.NOT_MODIFIED
)
async def artist_page(artist_id: uuid.UUID, p: Auth, request: Request, response: Response) -> Any:
    tag = await _tag(request, p, f"artist:{artist_id}", with_plays=True)
    return await etag.conditional(
        request, response, tag, lambda: service.artist_page(_ctx(request, p), artist_id)
    )


@router.get(
    "/player/context/{track_id}", response_model=S.PlayerContextOut, responses=etag.NOT_MODIFIED
)
async def player_context(
    track_id: uuid.UUID,
    p: Auth,
    request: Request,
    response: Response,
    lang: Annotated[Literal["ru", "en"], Query()] = "ru",
) -> Any:
    tag, _ = await etag.versioned_tag(
        request,
        p.account_id,
        f"player:{track_id}:{lang}",
        with_plays=True,
        also=knowledge_version(p.account_id, track_id),
    )
    return await etag.conditional(
        request, response, tag, lambda: service.player_context(_ctx(request, p), track_id, lang)
    )


@router.get("/albums", response_model=list[S.AlbumOut], responses=etag.NOT_MODIFIED)
async def albums(
    p: Auth,
    request: Request,
    response: Response,
    ids: Annotated[str, Query(description="comma-separated, ≤ 200", **ID_LIST)],
) -> Any:
    parsed = _uuids(ids)
    tag = await _tag(request, p, f"albums:{sorted(parsed)}")
    return await etag.conditional(
        request, response, tag, lambda: service.albums_by_ids(_ctx(request, p), parsed)
    )


@router.get("/artists/by-slug/{slug}", response_model=S.ArtistOut)
async def artist_by_slug(slug: str, p: Auth, request: Request) -> Any:
    """The assistant names artists by slug (v1's key); clients open pages by id."""
    import sqlalchemy as sa

    from musix.contexts.library.models import artists

    c = _ctx(request, p)
    aid = await c.run(lambda s: s.scalar(sa.select(artists.c.id).where(artists.c.slug == slug)))
    found = await service.artists_by_ids(c, [aid]) if aid else []
    if not found:
        raise NotFound("artist")
    return found[0]


@router.get("/artists", response_model=list[S.ArtistOut], responses=etag.NOT_MODIFIED)
async def artists(
    p: Auth,
    request: Request,
    response: Response,
    ids: Annotated[str, Query(description="comma-separated, ≤ 200", **ID_LIST)],
) -> Any:
    parsed = _uuids(ids)
    tag = await _tag(request, p, f"artists:{sorted(parsed)}")
    return await etag.conditional(
        request, response, tag, lambda: service.artists_by_ids(_ctx(request, p), parsed)
    )

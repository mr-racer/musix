import datetime as dt
import uuid
from typing import Any, Literal

from pydantic import Field

from musix.contexts.library.schemas import TrackOut
from musix.contexts.media.schemas import ImageData
from musix.schemas import Model


class ChatTurn(Model):
    role: Literal["user", "assistant"]
    content: str = Field(max_length=12000)


class TurnHint(Model):
    """What the page knows about a question it built (`GET /assistant/home`)."""

    kind: Literal[
        "hits",
        "best",
        "producer",
        "guest",
        "similar",
        "mood",
        "lyrics",
        "about_artist",
        "about_song",
        "ready",
    ]
    artist_slug: str | None = Field(default=None, max_length=200)
    track_id: uuid.UUID | None = None
    name: str | None = Field(default=None, max_length=200)


class AssistantTurnIn(Model):
    """v1 `AssistantRequest`, minus the per-request LLM overrides (the instance's LLM
    is the admin's setting)."""

    # «объясни: <факт>» carries the whole fact: a quarter of the facts are over 600
    # chars and the longest is ~9k, so the old 1000/600 caps turned a tap on one of the
    # assistant's own suggestions into a 422, shown as «ничего не найдено» (2026-10-02)
    message: str = Field(min_length=1, max_length=10000)
    history: list[ChatTurn] = Field(default_factory=list, max_length=40)
    slots: dict[str, Any] = Field(default_factory=dict)
    intent: Literal["lyrics_search", "audio_search", "playlist", "general"] | None = None
    subject_track_id: uuid.UUID | None = None
    subject_artist_slug: str | None = Field(default=None, max_length=200)
    focus_fact: str | None = Field(default=None, max_length=10000)
    focus_kind: Literal["samples"] | None = None
    context_id: str | None = Field(default=None, max_length=64)
    allow_web: bool | None = None
    now_playing_track_id: uuid.UUID | None = None
    hint: TurnHint | None = None
    # minutes east of UTC on the listener's phone: «вечер» and «июль» are theirs, not the server's
    tz: int = Field(default=180, ge=-840, le=840)
    limit: int = Field(default=15, ge=1, le=40)
    lang: Literal["ru", "en"] = "ru"


class TrackChatIn(Model):
    """v1 `TrackChatRequest`: the drawer chat about one track, or «explain this line»."""

    track_id: uuid.UUID
    mode: Literal["song", "lyric_explain"]
    selected_line: str | None = Field(default=None, max_length=1000)
    history: list[ChatTurn] = Field(default_factory=list, max_length=40)
    message: str = Field(min_length=1, max_length=2000)
    lang: Literal["ru", "en"] | None = None


class TurnAccepted(Model):
    turn_id: uuid.UUID


class TurnOut(Model):
    """`result` is v1's payload shape (AssistantResponse / TrackChatResponse); every
    track id it names is also in `tracks` as a v2 TrackOut, images in `images`."""

    id: uuid.UUID
    kind: str
    status: Literal["queued", "running", "done", "error"]
    result: dict[str, Any] | None
    error: str | None
    tracks: dict[str, TrackOut]
    images: dict[str, ImageData]
    created_at: dt.datetime
    finished_at: dt.datetime | None


class DiscoveriesOut(Model):
    """The assistant page's «связи в библиотеке» rail — v1's cards (each a turn to
    send), with the tracks they name as v2 TrackOut."""

    cards: list[dict[str, Any]]
    tracks: dict[str, TrackOut]
    images: dict[str, ImageData]


class Idea(Model):
    """One «Интересное в вашей музыке» line: a refined fact about a song or an artist
    in the library, with what pins the assistant to its subject when it is explained."""

    fact: str
    kind: Literal["song", "artist"]
    title: str | None  # the song, for song facts
    artist: str | None
    track_id: uuid.UUID | None  # one of the listener's tracks of that song
    artist_slug: str | None  # for artist facts
    image_id: str | None


class IdeasOut(Model):
    ideas: list[Idea]
    images: dict[str, ImageData]


class AssistantHomeOut(Model):
    """The assistant page at rest, built without an LLM: questions on the orbit and the
    carousel's cards (each echoes its `hint` back in `POST /assistant/turns`), and the
    sky of questions asked this week."""

    orbit: list[dict[str, Any]]
    cards: list[dict[str, Any]]
    sky: list[dict[str, Any]]
    images: dict[str, ImageData]


class ReadyRequest(Model):
    """One tile. A tap sends `name` as the message with `hint: {kind: "ready", name: key}`."""

    key: str
    name: str
    line: str
    icon: Literal["orb", "covers", "artist"]
    orb: str  # the state of the orb it works in (DotOrbState's name)
    images: list[str]


class FrontGreeting(Model):
    """`text` + `link` (tappable, opens `request`) + `tail` read as one sentence."""

    title: str
    text: str
    link: str | None
    tail: str
    request: ReadyRequest | None


class FrontYear(Model):
    name: str
    year: int


class FrontCard(Model):
    kind: Literal["line", "sample", "years", "song", "artist"]
    title: str | None = None
    text: str | None = None
    line: str | None = None
    track_id: uuid.UUID | None = None
    artist_slug: str | None = None
    images: list[str] = Field(default_factory=list)
    years: list[FrontYear] = Field(default_factory=list)


class AssistantFrontOut(Model):
    """The assistant's page for this hour, this weather and this listener, without an LLM."""

    greeting: FrontGreeting
    part: Literal["morning", "day", "evening", "night"]
    sky: str
    deals: list[list[ReadyRequest]]
    cards: list[FrontCard]
    placeholder: str
    examples: dict[str, list[str]]
    tracks: dict[str, TrackOut]
    images: dict[str, ImageData]


class PastTurn(Model):
    turn_id: uuid.UUID
    q: str
    intent: str | None
    fast: str | None
    key: str | None  # the ready request it was, to ask for other songs of it
    at: dt.datetime
    songs: int
    covers: list[str]
    said: str | None


class PastTurnsOut(Model):
    items: list[PastTurn]
    more: dt.datetime | None  # `before` of the next page
    images: dict[str, ImageData]

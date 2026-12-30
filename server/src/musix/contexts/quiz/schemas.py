import datetime as dt
import uuid
from typing import Any, Literal

from pydantic import Field

from musix.contexts.media.schemas import ImageData
from musix.schemas import Model


class QuizMode(Model):
    key: str
    pool_size: int
    available: bool  # I-5: at least 20 rounds' worth of material
    has_audio: bool
    option_audio: bool
    input_kind: str  # options | year


class RoundIn(Model):
    mode: str = Field(max_length=40)
    snippet_sec: int = 3  # 3 | 5 | 10
    artist_id: uuid.UUID | None = None  # artist_snippet: whose songs


class RoundOut(Model):
    """The question — never the track or the correct option. `audioUrl` (and each
    option's `audioUrl`) is signed and lives as long as the round."""

    round_id: uuid.UUID
    mode: str
    options: list[dict[str, Any]]
    start_sec: float
    length_sec: float
    expires_at: dt.datetime
    has_audio: bool
    option_audio: bool
    input_kind: str
    meta: dict[str, Any]
    audio_url: str | None
    images: dict[str, ImageData] = Field(default_factory=dict)  # option/prompt covers, by id


class AnswerIn(Model):
    option_id: str | None = Field(default=None, max_length=64)
    year: int | None = Field(default=None, ge=1800, le=2200)


class AnswerOut(Model):
    correct: bool
    score: float
    expired: bool
    correct_option_id: str | None
    reveal: dict[str, Any]
    truth: dict[str, Any]
    images: dict[str, ImageData] = Field(default_factory=dict)  # the truth cover, for the reveal


# ── the game of the day ───────────────────────────────────────────────────


class DailyDay(Model):
    day: dt.date
    score: int | None  # None: not played to the end


class DailyStatus(Model):
    """The card on the assistant's page: dealing nothing, one read."""

    day: dt.date
    available: bool  # false while too little music has been heard to ask about
    total: int
    answered: int
    finished: bool
    score: int
    streak: int  # days in a row up to today; a day not played yet does not break it
    best: int
    week: list[DailyDay]  # the last seven days, today last


class DailyOption(Model):
    title: str
    subtitle: str | None = None
    image: str | None = None


class DailyQuestion(Model):
    """What is asked, never what is right. `clipUrl` is ten seconds of sound and nothing
    else: no tags, no name, signed for a day."""

    n: int
    kind: Literal["sound", "choice", "pair", "years", "inside"]
    ask: str
    sub: str | None = None
    options: list[DailyOption] = Field(default_factory=list)
    cover: str | None = None
    lo: int | None = None  # kind = years: the scale
    hi: int | None = None
    clip_url: str | None = None


class DailyReveal(Model):
    n: int
    correct: bool
    option: int | None  # what was answered
    value: int | None
    right: int | None
    right_value: int | None
    note: str | None
    title: str | None  # the song, album or artist the question was about
    subtitle: str | None
    image: str | None
    track_id: uuid.UUID | None  # a song to hear afterwards: the one asked about, or the artist's
    years: list[int] = Field(default_factory=list)  # kind = pair: when each of the two came out


class DailyOut(Model):
    status: DailyStatus
    questions: list[DailyQuestion]
    answers: list[DailyReveal]
    images: dict[str, ImageData] = Field(default_factory=dict)


class DailyAnswerIn(Model):
    n: int = Field(ge=0, le=30)
    option: int | None = Field(default=None, ge=0, le=9)
    value: int | None = Field(default=None, ge=0, le=300)


class DailyAnswerOut(Model):
    reveal: DailyReveal
    status: DailyStatus
    images: dict[str, ImageData] = Field(default_factory=dict)

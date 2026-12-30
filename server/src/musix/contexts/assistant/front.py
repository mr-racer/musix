"""The assistant's front page as the owner approved it (design/reference/android-assistant,
2026-12-30): a greeting that knows the hour, the weather and the listener's habit; ready
requests four at a time; a deck of things worth knowing about their own music.

Only names, counts and pictures are read here. No list is computed and no model is called
before a tap. The same day gives the same page; the next day other names, other artists and
other cards, and nothing comes back until everything has been shown."""

from __future__ import annotations

import datetime as dt
import hashlib
import uuid
from dataclasses import dataclass, field
from typing import Any

import sqlalchemy as sa
from sqlalchemy.dialects.postgresql import ARRAY, UUID
from sqlalchemy.ext.asyncio import AsyncSession

from musix.assistant.humanize import plural_ru
from musix.contexts.assistant import ready as R
from musix.contexts.assistant import words as W
from musix.contexts.assistant.home import lyric_line

ENOUGH = 12  # songs to choose from before a request is worth offering
DEALS = 5
CARDS = 5

_MINE = """mine AS (
  SELECT t.id, t.song_id, t.album_id, t.media_file_id, t.primary_artist_id AS pid,
         t.cover_image_id AS cover, t.duration_ms AS ms, coalesce(t.title_display, t.title) AS title,
         pa.name AS artist, coalesce(al.original_year, al.year, t.year) AS year,
         coalesce(st.listens, 0) AS listens, coalesce(st.fulls, 0) AS fulls,
         coalesce(st.quick_skips, 0) AS skips, st.last_played_at AS last,
         coalesce(sar.fulls, 0) AS artist_fulls
  FROM tracks t
  LEFT JOIN artists pa ON pa.id = t.primary_artist_id
  LEFT JOIN albums al ON al.id = t.album_id
  LEFT JOIN account_track_stats st ON st.track_id = t.id AND st.account_id = :a
  LEFT JOIN account_artist_stats sar ON sar.artist_id = t.primary_artist_id AND sar.account_id = :a
  WHERE t.account_id = :a AND t.deleted_at IS NULL)"""

_ARTISTS = sa.text(f"""WITH {_MINE}
SELECT ar.id, ar.name, coalesce(ar.photo_id, ar.image_id, ar.cutout_id) AS image_id,
       count(*) AS songs, count(*) FILTER (WHERE m.listens = 0 AND m.ms > 100000) AS untouched,
       count(*) FILTER (WHERE m.listens <= 1 AND m.ms > 100000) AS rare, max(m.artist_fulls) AS fulls,
       (array_agg(m.cover ORDER BY m.listens DESC) FILTER (WHERE m.cover IS NOT NULL))[1] AS cover_id
FROM mine m JOIN artists ar ON ar.id = m.pid
WHERE m.artist_fulls > 0
GROUP BY ar.id ORDER BY max(m.artist_fulls) DESC LIMIT 40""")

# How many songs each request about sound or years has to choose from (roughly: the rules of
# `ready` are finer), and what artists stand for it.
_POOLS = sa.text(f"""WITH {_MINE},
tag AS (SELECT song_id, array_agg(lower(tag)) AS tags FROM song_tags
        WHERE song_id IN (SELECT song_id FROM mine) GROUP BY song_id),
x AS (SELECT m.*, coalesce(tag.tags, '{{}}') AS tags, p.drums, p.vocal_share, p.media_file_id AS measured
      FROM mine m LEFT JOIN tag ON tag.song_id = m.song_id
      LEFT JOIN sound_profiles p ON p.media_file_id = m.media_file_id WHERE m.ms > 100000),
y AS (
  SELECT 'measured' AS key, pid, artist, artist_fulls FROM x WHERE measured IS NOT NULL
  UNION ALL SELECT 'eight', pid, artist, artist_fulls FROM x WHERE year BETWEEN 1980 AND 1989
  UNION ALL SELECT 'long', pid, artist, artist_fulls FROM x WHERE ms >= 390000 AND artist_fulls >= 6
  UNION ALL SELECT 'french', pid, artist, artist_fulls FROM x
    WHERE tags && CAST(:french AS text[]) AND NOT 'in english' = ANY(tags)
  UNION ALL SELECT 'guitar', pid, artist, artist_fulls FROM x
    WHERE tags && CAST(:guitars AS text[]) AND drums = 'live' AND artist_fulls >= 4
  UNION ALL SELECT 'instr', pid, artist, artist_fulls FROM x WHERE vocal_share < 0.22
  UNION ALL SELECT 'sing', pid, artist, artist_fulls FROM x WHERE vocal_share > 0.72 AND fulls >= 3
  UNION ALL SELECT 'sun', pid, artist, artist_fulls FROM x WHERE tags && CAST(:sunny AS text[])
  UNION ALL SELECT 'friday', pid, artist, artist_fulls FROM x WHERE tags && CAST(:dance AS text[])
  UNION ALL SELECT 'remix', pid, artist, artist_fulls FROM x WHERE title ~* '(\\mremix\\M|\\mrework\\M|ремикс)'
  UNION ALL SELECT 'never', pid, artist, artist_fulls FROM x WHERE listens = 0 AND artist_fulls >= 5
  UNION ALL SELECT 'chance', pid, artist, artist_fulls FROM x
    WHERE skips >= 1 AND fulls = 0 AND listens <= 2 AND artist_fulls >= 20)
SELECT key, sum(n)::int AS n, (array_agg(artist ORDER BY love DESC, n DESC))[1:3] AS artists,
       (array_agg(pid ORDER BY love DESC, n DESC))[1:3] AS ids
FROM (SELECT key, pid, artist, max(artist_fulls) AS love, count(*) AS n FROM y GROUP BY 1, 2, 3) z
GROUP BY key""")

# The requests that show covers: their songs' own pictures, the strongest first.
_COVERED = sa.text(f"""WITH {_MINE}
SELECT 'forgot' AS key, id, cover, artist, fulls AS n FROM mine
  WHERE fulls >= 2 AND fulls > 2 * skips AND last < now() - interval '45 days'
UNION ALL SELECT 'zeros', id, cover, artist, fulls FROM mine
  WHERE year BETWEEN 2000 AND 2009 AND fulls >= 1 AND last < now() - interval '30 days'
    AND NOT EXISTS (SELECT 1 FROM song_tags g WHERE g.song_id = mine.song_id AND lower(g.tag) = ANY(:rap))""")
_LISTENS = sa.text(f"""WITH {_MINE}
SELECT e.track_id AS id, m.cover, m.artist, date_trunc('month', e.started_at + make_interval(mins => :tz))::date AS month,
       count(*) AS n
FROM listen_events e JOIN mine m ON m.id = e.track_id
WHERE e.account_id = :a AND NOT e.skipped_early AND e.played_ms > 45000
  AND e.started_at > now() - interval '12 months' AND m.last < now() - interval '30 days'
GROUP BY 1, 2, 3, 4""")
_REPEATED = sa.text(f"""WITH {_MINE}, b AS (
  SELECT e.track_id, count(*) OVER (PARTITION BY e.track_id ORDER BY e.started_at
    RANGE BETWEEN CURRENT ROW AND interval '7 days' FOLLOWING) AS n
  FROM listen_events e WHERE e.account_id = :a AND NOT e.skipped_early AND e.played_ms > 45000)
SELECT m.id, m.cover, max(b.n) AS n FROM b JOIN mine m ON m.id = b.track_id
WHERE b.n >= 4 AND m.last < now() - interval '30 days' GROUP BY 1, 2""")

# ── the deck ──────────────────────────────────────────────────────────────
_LYRICS = sa.text(f"""WITH {_MINE}
SELECT m.id, m.title, ly.text FROM mine m JOIN lyrics ly ON ly.media_file_id = m.media_file_id
WHERE length(ly.text) > 200 AND m.fulls BETWEEN 1 AND 12
ORDER BY md5(m.id::text || :day) LIMIT 24""")
# Only what a fact's text says, and only where two different readings of that text agree
# (`facts` and `extract`). Genius' own relation lists are no source for this: they call any
# nod in the lyrics an interpolation, and name pairs that share nothing (checked 2026-12-30).
_SAMPLES = sa.text(f"""WITH {_MINE}, r AS (
  SELECT song_id, target_song_id, bool_or(kind = 'sample' AND source = 'facts') AS sample
  FROM song_relations WHERE kind IN ('sample', 'interpolation') AND target_song_id <> song_id
    AND source IN ('facts', 'extract')
  GROUP BY 1, 2 HAVING count(DISTINCT source) = 2)
SELECT DISTINCT ON (r.song_id) a.id AS id, a.title AS title, a.artist AS artist, a.cover AS cover,
       b.id AS from_id, b.title AS from_title, b.artist AS from_artist, b.cover AS from_cover, r.sample
FROM r JOIN mine a ON a.song_id = r.song_id JOIN mine b ON b.song_id = r.target_song_id
WHERE a.cover IS NOT NULL AND b.cover IS NOT NULL AND a.pid IS DISTINCT FROM b.pid
ORDER BY r.song_id, a.listens DESC, b.listens DESC""")
_YEARS = sa.text(f"""WITH {_MINE}
SELECT CASE WHEN h < 5 THEN 'night' WHEN h BETWEEN 9 AND 17 THEN 'day' END AS part,
       avg(year)::int AS year, count(*) AS n
FROM (SELECT extract(hour FROM e.started_at + make_interval(mins => :tz))::int AS h, m.year
      FROM listen_events e JOIN mine m ON m.id = e.track_id
      WHERE e.account_id = :a AND NOT e.skipped_early AND e.played_ms > 45000 AND m.year > 1950) x
WHERE h < 5 OR h BETWEEN 9 AND 17 GROUP BY 1""")
_HOOKS = sa.text(f"""WITH {_MINE}, top AS (SELECT DISTINCT pid FROM mine WHERE artist_fulls >= 3)
SELECT h.fact_id, h.headline, h.body, f.subject_kind AS kind, f.subject_id AS sid,
       m.id AS track_id, m.cover, ar.slug, coalesce(ar.photo_id, ar.image_id) AS image_id
FROM fact_hooks h JOIN facts f ON f.id = h.fact_id
LEFT JOIN LATERAL (SELECT id, cover FROM mine WHERE f.subject_kind = 'song' AND song_id = f.subject_id
                   ORDER BY listens DESC LIMIT 1) m ON true
LEFT JOIN artists ar ON f.subject_kind = 'artist' AND ar.id = f.subject_id
WHERE h.lang = :lang AND h.state = 'ok' AND h.headline IS NOT NULL
  AND ((f.subject_kind = 'song' AND m.cover IS NOT NULL)
    OR (f.subject_kind = 'artist' AND ar.id IN (SELECT pid FROM top) AND coalesce(ar.photo_id, ar.image_id) IS NOT NULL))""")
# Until the nights have filled the stock: the refined facts as they are, under the song's title.
_FACTS = sa.text(f"""WITH {_MINE}
SELECT DISTINCT ON (m.song_id) f.id AS fact_id, m.title AS headline, r.text AS body, 'song' AS kind,
       m.id AS track_id, m.cover, NULL AS slug, NULL AS image_id
FROM fact_refinements r JOIN facts f ON f.id = r.fact_id AND f.subject_kind = 'song'
JOIN mine m ON m.song_id = f.subject_id
WHERE r.lang = :lang AND r.confirmed AND length(r.text) BETWEEN 50 AND 170 AND m.cover IS NOT NULL
  AND m.fulls >= 1 AND r.labels ?| ARRAY['creation', 'sound', 'title_origin', 'video', 'trouble']
  -- a list of names is not worth a card
  AND r.text !~* '(продюс|написал[аи]? песню|песню написал|соавтор|сведен|записан[аы]? на студ|режисс[её]р|клип снял)'
  AND NOT r.labels ?| ARRAY['placement', 'other', 'gate:junk', 'gate:roster']
ORDER BY m.song_id, m.listens DESC, length(r.text)""")


@dataclass
class Tile:
    key: str
    name: str
    line: str
    icon: str
    orb: str
    images: list[Any] = field(default_factory=list)

    def out(self) -> dict[str, Any]:
        return {
            "key": self.key,
            "name": self.name,
            "line": self.line,
            "icon": self.icon,
            "orb": self.orb,
            "images": [str(i) for i in self.images if i],
        }


@dataclass
class Known:
    """What the page found out about the listener, as the phrases and the tiles need it."""

    artists: list[Any]
    pools: dict[str, Any]
    covers: dict[str, list[Any]]  # key → pictures
    counts: dict[str, int]
    names: dict[str, list[str]]  # key → artists that stand for it
    month: int  # 0 when no month is quiet enough
    habit: list[Any]
    french: Any = None  # the picture of the French request: its artists may be far from the top


def _distinct(xs: list[Any], n: int) -> list[Any]:
    return list(dict.fromkeys(x for x in xs if x))[:n]


async def known(s: AsyncSession, account: uuid.UUID, tz: int, part: str) -> Known:
    a = {"a": account}
    artists = list((await s.execute(_ARTISTS, a)).all())
    sets = {"french": R.FRENCH, "guitars": R.GUITARS, "sunny": R.SUNNY, "dance": R.DANCE}
    pools = {
        r.key: r
        for r in (await s.execute(_POOLS, {**a, **{k: sorted(v) for k, v in sets.items()}})).all()
    }
    covers: dict[str, list[Any]] = {}
    counts = {k: r.n for k, r in pools.items()}
    names = {k: [x for x in r.artists if x] for k, r in pools.items()}
    grouped: dict[str, list[Any]] = {}
    for r in (await s.execute(_COVERED, {**a, "rap": sorted(R.RAP)})).all():
        grouped.setdefault(r.key, []).append(r)
    grouped["repeat"] = list((await s.execute(_REPEATED, a)).all())
    here = (dt.datetime.now(dt.UTC) + dt.timedelta(minutes=tz)).date().replace(day=1)
    months: dict[dt.date, list[Any]] = {}
    for r in (await s.execute(_LISTENS, {**a, "tz": tz})).all():
        if r.n >= 2 and r.month < here:
            months.setdefault(r.month, []).append(r)
    month = 0
    # the month before last at the latest: the last one has not been forgotten yet
    past = {m: rows for m, rows in months.items() if (here - m).days > 45 and len(rows) >= ENOUGH}
    if past:
        best = max(past, key=lambda m: len(past[m]))
        month, grouped["month"] = best.month, past[best]
    for key, rows in grouped.items():
        rows.sort(key=lambda r: -r.n)
        counts[key] = len(rows)
        covers[key] = _distinct([r.cover for r in rows], 9)
        if key == "zeros":
            names[key] = _distinct([r.artist for r in rows], 2)
    by_id = {str(x.id): x for x in artists}
    lead = [by_id[who] for who, _ in await R.habit(s, account, tz, part, 6) if who in by_id]
    french = None
    if "french" in pools:
        french = await s.scalar(
            sa.text(
                "SELECT coalesce(photo_id, image_id) FROM artists WHERE id = ANY(:ids)"
                " AND coalesce(photo_id, image_id) IS NOT NULL ORDER BY array_position(:ids, id) LIMIT 1"
            ).bindparams(sa.bindparam("ids", type_=ARRAY(UUID(as_uuid=True)))),
            {"ids": pools["french"].ids},
        )
    return Known(artists, pools, covers, counts, names, month, lead, french)


def _moment(part: str, weekday: int, sky: str, k: Known) -> str:
    """The one request the hour asks for. `weekday`: 0 Monday."""
    dance = k.counts.get("friday", 0) >= ENOUGH
    if part == "night":
        return "night"
    if part == "evening" and weekday in (4, 5) and dance:
        return "friday"
    if sky == "clear" and part != "evening" and k.counts.get("sun", 0) >= ENOUGH:
        return "sun"
    if part == "morning":
        return "morning"
    if part == "day":
        return "rain" if sky == "rain" else "work"
    if sky in ("snow", "rain"):
        return sky
    return f"habit:{part}" if len(k.habit) >= 2 else "calm"


def _people(k: Known, n: int) -> list[str]:
    """The requests about artists: each about somebody else, the cast changing by the day."""
    loved = [x for x in k.artists[:14] if x.songs >= 4 and x.image_id]
    used: set[Any] = set()
    out: list[str] = []

    def take(rows: list[Any]) -> Any:
        free = [x for x in rows if x.id not in used]
        if not free:
            return None
        got = free[n % len(free)]
        used.add(got.id)
        return got

    measured = k.counts.get("measured", 0) >= 100
    if measured and (x := take(loved)):
        out.append(f"like:{x.id}")
    if measured and len(loved) >= 6:
        a, b = take(loved[:8]), take(loved)
        if a and b:
            out.append(f"between:{a.id}:{b.id}")
    if x := take([x for x in k.artists[:30] if x.untouched >= 8 and x.image_id]):
        out.append(f"untouched:{x.id}")
    if k.counts.get("french", 0) >= ENOUGH:
        out.append("french")
    if measured and (x := take(loved)):
        out.append(f"like:{x.id}")
    if x := take([x for x in k.artists[:20] if x.rare >= 10 and x.image_id]):
        out.append(f"rare:{x.id}")
    turn = n % max(1, len(out))
    return out[turn:] + out[:turn]


def deals(k: Known, part: str, weekday: int, sky: str, n: int) -> list[list[str]]:
    """Four at a time: the hour, the listener's history, an artist, a sound. A request does
    not come twice until every one of its kind has been shown."""
    night = part == "night"
    measured = k.counts.get("measured", 0) >= 100
    loud = {"guitar", "sing", "friday", "morning"}
    enough = {key for key, c in k.counts.items() if c >= ENOUGH}
    past: list[str] = [
        x for x in ("month", "repeat", "forgot", "chance", "zeros", "never") if x in enough
    ]
    past = [f"month:{k.month}" if x == "month" else x for x in past]
    how: list[str] = [
        x for x in ("guitar", "instr", "eight", "sing", "remix", "long", "sun") if x in enough
    ]
    how += (["calm", "work"] if measured else []) + (["friday"] if "friday" in enough else [])
    how += ["morning"] if measured else []
    how = [x for x in how if not (night and x in loud)]
    who = _people(k, n)
    used: set[str] = set()

    def take(options: list[str], i: int) -> str | None:
        for j in range(len(options)):
            key = options[(n + i + j) % len(options)]
            if key not in used:
                used.add(key)
                return key
        return None

    now = _moment(part, weekday, sky, k)
    if not measured and R.parse(now) and now.split(":")[0] not in ("habit", "sun", "friday"):
        now = next((x for x in past if x not in used), now)
    used.add(now)
    out: list[list[str]] = []
    for i in range(DEALS):
        first = now if i == 0 else take(how, i + 5)
        four = [first, take(past, i), take(who, i), take(how, i)]
        for spare in (past, how, who):  # a thin library: another kind fills the empty place
            four = [x or take(spare, i) for x in four]
        got = [x for x in four if x]
        if len(got) < 4 and out:
            break
        out.append(got)
    return out


def variables(key: str, k: Known, part: str) -> W.Vars:
    kind, args = R.parse(key) or (key, [])
    by_id = {str(x.id): x for x in k.artists}
    v = W.Vars(
        month=int(args[0]) if kind == "month" else 0, part=args[0] if kind == "habit" else part
    )
    people = [by_id[a] for a in args if a in by_id] if kind not in ("month", "habit") else []
    if people:
        v.a = people[0].name
        v.b = people[1].name if len(people) > 1 else ""
    if kind in ("untouched", "rare") and people:
        c = getattr(people[0], kind)
        v.songs = f"{c} {plural_ru(c, 'песня', 'песни', 'песен')}"
    if kind == "habit":
        v.artists = ", ".join(x.name for x in k.habit[:2])
    elif names := k.names.get(kind):
        v.artists = ", ".join(names[:2])
    return v


def tile(key: str, k: Known, part: str, n: int, *, own: bool) -> Tile:
    kind, args = R.parse(key) or (key, [])
    r = W.REQUESTS[kind]
    v = variables(key, k, part)
    by_id = {str(x.id): x for x in k.artists}
    images: list[Any] = []
    if r.icon == "covers":
        images = (k.covers.get(kind) or [])[:3]
    elif kind == "habit":
        images = [x.image_id or x.cover_id for x in k.habit[:1]]
    elif kind == "french":
        images = [k.french]
    elif r.icon == "artist":
        images = [by_id[a].image_id or by_id[a].cover_id for a in args if a in by_id]
    # a picture that is missing would leave a hole: an orb stands in for it
    icon = r.icon if any(images) or r.icon == "orb" else "orb"
    return Tile(key, W.name_of(kind, v, n, own=own), W.line_of(kind, v, n), icon, r.orb, images)


def greeting(k: Known, part: str, weekday: int, sky: str, n: int) -> dict[str, Any]:
    dark = part in ("evening", "night")
    weather = W.WEATHER.get("clear_night" if sky == "clear" and dark else sky)
    head = weather[(n + W.salt("wx")) % len(weather)] if weather else ""
    v = W.Vars(part=part, month=k.month)
    options: list[tuple[str, str, str, str]] = []
    if len(k.habit) >= 2:
        v.a, v.b = k.habit[0].name, k.habit[1].name
        cased = W.needs_case(v.a, v.b)
        options += [x for x in W.HABIT if not (cased and x[0].endswith("за "))]
    for key, phrases in W.REMIND.items():
        if k.counts.get(key, 0) >= ENOUGH and (key != "long" or part == "night"):
            options += phrases
    out: dict[str, Any] = {
        "title": f"{W.DAYS[weekday]}, {W.PARTS[part][0]}",
        "text": head,
        "link": None,
        "tail": "",
        "request": None,
    }
    if options:
        before, link, tail, key = options[(n + W.salt("hab" + part)) % len(options)]
        full = {"habit": f"habit:{part}", "month": f"month:{k.month}"}.get(key, key)
        out["text"] = f"{head} {W.fill(before, v)}".lstrip()
        out["link"] = W.fill(link, v)
        out["tail"] = tail
        out["request"] = tile(full, k, part, n, own=True).out()
    return out


async def cards(
    s: AsyncSession, account: uuid.UUID, lang: str, tz: int, n: int
) -> list[dict[str, Any]]:
    """The deck «Из твоей музыки»: facts and one's own numbers, never «послушай это»: the
    tiles above already do that. The pictures and texts change with the day."""
    a = {"a": account}
    by_kind: dict[str, list[dict[str, Any]]] = {}

    def turn(rows: list[Any], step: int = 1) -> list[Any]:
        """The day's place in a fixed shuffle: nothing repeats until the row is over."""
        rows = sorted(rows, key=lambda r: hash_of(account, r))
        at = n * step % max(1, len(rows))
        return rows[at:] + rows[:at]

    lyr = (await s.execute(_LYRICS, {**a, "day": str(n)})).all()
    for r in lyr:
        if line := lyric_line(r.title, r.text):
            by_kind["line"] = [{"kind": "line", "line": line, "track_id": str(r.id)}]
            break
    for r in turn(list((await s.execute(_SAMPLES, a)).all()))[:2]:
        verb = "звучит в" if r.sample else "слышна в"
        by_kind.setdefault("sample", []).append(
            {
                "kind": "sample",
                "title": "Одна песня внутри другой",
                "text": f"«{r.from_title}» {r.from_artist} {verb} «{r.title}» {r.artist}.",
                "track_id": str(r.id),
                "images": [str(r.from_cover), str(r.cover)],
            }
        )
    yr = {r.part: r for r in (await s.execute(_YEARS, {**a, "tz": tz})).all()}
    if len(yr) == 2 and min(r.n for r in yr.values()) >= 60:
        day, night = yr["day"].year, yr["night"].year
        if abs(day - night) >= 3 and n % 3 == 0:  # the numbers move slowly: now and then is enough
            by_kind["years"] = [
                {
                    "kind": "years",
                    "title": f"Ночью ты слушаешь {'старше' if night < day else 'новее'}",
                    "text": "Это средний год альбомов, которые у тебя играют.",
                    "years": [{"name": "днём", "year": day}, {"name": "ночью", "year": night}],
                }
            ]
    facts = list((await s.execute(_HOOKS, {**a, "lang": lang})).all())
    if len(facts) < 4 * CARDS:
        have = {r.fact_id for r in facts}
        plain = (await s.execute(_FACTS, {**a, "lang": lang})).all()
        facts += [r for r in plain if r.fact_id not in have]
    for r in turn(facts, 3)[:4]:
        song = r.kind == "song"
        by_kind.setdefault("fact", []).append(
            {
                "kind": "song" if song else "artist",
                "title": r.headline,
                "text": r.body,
                "track_id": str(r.track_id) if r.track_id else None,
                "artist_slug": r.slug,
                "images": [str(r.cover if song else r.image_id)],
            }
        )
    out: list[dict[str, Any]] = []
    for kind in ("line", "fact", "sample", "fact", "years", "fact", "sample", "fact"):
        if by_kind.get(kind):
            out.append(by_kind[kind].pop(0))
        if len(out) == CARDS:
            break
    return out


def hash_of(account: uuid.UUID, row: Any) -> str:
    ident = getattr(row, "fact_id", None) or getattr(row, "id", None)
    return hashlib.md5(f"{account}{ident}".encode(), usedforsecurity=False).hexdigest()


async def build(
    s: AsyncSession,
    account: uuid.UUID,
    *,
    lang: str,
    day: dt.date,
    hour: int,
    tz: int,
    sky: str,
) -> dict[str, Any]:
    n = day.toordinal()
    part = R.part_of(hour)
    weekday = day.weekday()
    if hour < 5:  # after midnight it is still the evening's day: «Среда, ночь» till dawn
        weekday = (weekday - 1) % 7
    k = await known(s, account, tz, part)
    now = _moment(part, weekday, sky, k)
    rows = [
        [
            tile(key, k, part, n, own=key == now or key not in ("friday", "morning")).out()
            for key in d
        ]
        for d in deals(k, part, weekday, sky, n)
    ]
    v = W.Vars(month=k.month)
    loved = [x for x in k.artists[:8] if not W.needs_case(x.name)]
    if loved:
        v.a = loved[n % len(loved)].name
    return {
        "greeting": greeting(k, part, weekday, sky, n),
        "part": part,
        "sky": sky,
        "deals": [d for d in rows if d],
        "cards": await cards(s, account, lang, tz, n),
        "placeholder": W.pick(W.PLACEHOLDERS, v, n, "ask"),
        "examples": {
            mode: [W.fill(x, v) for x in xs if W.fits(x, v)] for mode, xs in W.EXAMPLES.items()
        },
    }


async def about(s: AsyncSession, account: uuid.UUID, key: str, n: int) -> dict[str, str]:
    """The words of one request outside the page: its sentence and what the first stage
    line says. A turn needs nothing else from here, so only the named artists are read."""
    kind, args = R.parse(key) or ("calm", [])
    v = W.Vars(
        month=int(args[0]) if kind == "month" else 0, part=args[0] if kind == "habit" else ""
    )
    if kind in ("like", "between", "untouched", "rare"):
        names = dict(
            (str(i), name)
            for i, name in (
                await s.execute(
                    sa.text("SELECT id, name FROM artists WHERE id = ANY(:ids)"),
                    {"ids": [uuid.UUID(x) for x in args]},
                )
            ).all()
        )
        v.a = names.get(args[0], "")
        v.b = names.get(args[1], "") if len(args) > 1 else ""
    return {
        "name": W.name_of(kind, v, n),
        "about": W.about_of(kind, v, n),
        "first": W.first_of(kind, v),
    }

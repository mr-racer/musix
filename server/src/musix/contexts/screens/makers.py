"""Who made the song, for the player's «О песне»: each producer with their other songs in the
listener's own library. Most producers have no picture (one in seven has), so the covers of those
songs stand for them; the songs are what one opens under the name."""

from __future__ import annotations

import uuid
from collections.abc import Iterable
from dataclasses import dataclass, field

import sqlalchemy as sa
from sqlalchemy.ext.asyncio import AsyncSession

from musix.knowledge.facts_v2.sample_links import norm

SONGS = 12  # songs sent with each: four turns of three

_MAKERS = sa.text("""
WITH me AS (SELECT song_id FROM tracks WHERE id = :t AND account_id = :a),
p AS MATERIALIZED (  -- once for a name, not for each of its songs
  SELECT r.id AS ord, r.target_text AS name,
    -- only an artist of this library: their page is there to open
    (SELECT ar.id FROM artists ar
     WHERE (ar.id = r.target_artist_id OR lower(ar.name) = lower(r.target_text))
       AND EXISTS (SELECT 1 FROM track_artists ta JOIN tracks x ON x.id = ta.track_id
                   WHERE ta.artist_id = ar.id AND x.account_id = :a AND x.deleted_at IS NULL)
     ORDER BY (ar.id = r.target_artist_id) DESC NULLS LAST LIMIT 1) AS artist_id
  FROM song_relations r JOIN me ON me.song_id = r.song_id WHERE r.kind = 'producer'
)
SELECT p.name, p.artist_id, m.id AS track_id, m.title, m.cover_image_id AS cover
FROM p
LEFT JOIN song_relations o ON o.kind = 'producer' AND lower(o.target_text) = lower(p.name)
  AND o.song_id <> (SELECT song_id FROM me)
LEFT JOIN tracks m ON m.song_id = o.song_id AND m.account_id = :a AND m.deleted_at IS NULL
LEFT JOIN account_track_stats st ON st.account_id = :a AND st.track_id = m.id
ORDER BY p.ord, coalesce(st.plays, 0) DESC, m.id
""")


@dataclass
class Song:
    id: uuid.UUID
    title: str
    cover: str | None


@dataclass
class Maker:
    name: str
    artist_id: uuid.UUID | None
    songs: list[Song] = field(default_factory=list)  # the most played first

    @property
    def shown(self) -> list[Song]:
        """One of each album first: three songs of one record say less than three records."""
        seen: set[str | None] = set()
        first: list[Song] = []
        more: list[Song] = []
        for x in self.songs:
            (more if x.cover in seen else first).append(x)
            seen.add(x.cover)
        return (first + more)[:SONGS]


def in_order(found: Iterable[Maker], artist: str) -> list[Maker]:
    """Those with the most songs here first, the song's own artist last: that they made it says
    the least. Fragments of a name («West» beside «Kanye West») are dropped: the parser's noise."""
    makers = list(found)
    me = artist.casefold()
    names = [m.name.casefold() for m in makers] + [me]

    def fragment(name: str) -> bool:
        return " " not in name and any(name != n and name in n.split() for n in names)

    kept = [m for m in makers if not fragment(m.name.casefold()) or m.name.casefold() == me]
    return sorted(kept, key=lambda m: (m.name.casefold() in me, -len(m.songs)))


async def makers(
    s: AsyncSession, account_id: uuid.UUID, track_id: uuid.UUID, artist: str
) -> list[Maker]:
    out: dict[str, Maker] = {}
    titles: dict[str, set[str]] = {}
    for r in await s.execute(_MAKERS, {"a": account_id, "t": track_id}):
        key = r.name.casefold()
        m = out.setdefault(key, Maker(r.name, r.artist_id))
        if r.track_id is None:
            continue
        title = norm(r.title) or r.title.casefold()  # a remaster is the same song
        if title not in titles.setdefault(key, set()):
            titles[key].add(title)
            m.songs.append(Song(r.track_id, r.title, r.cover))
    return in_order(out.values(), artist)

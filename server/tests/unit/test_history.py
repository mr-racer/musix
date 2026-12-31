"""«История»: sittings and the days they belong to."""

import datetime as dt
import uuid

from musix.contexts.screens import history as H

DAY = dt.datetime(2026, 12, 26, 18, 0, tzinfo=dt.UTC)
MIN = dt.timedelta(minutes=1)


def ls(
    at: dt.datetime, minutes: float = 3, skipped: bool = False, ctx: str | None = None
) -> H.Listen:
    return H.Listen(uuid.uuid4(), at, int(minutes * 60_000), skipped, ctx)


def test_half_an_hour_of_quiet_parts_two_sittings() -> None:
    a = [ls(DAY), ls(DAY + 33 * MIN), ls(DAY + 67 * MIN)]  # 30 min of quiet, then 31
    got = H.sittings(a)
    assert [len(s.listens) for s in got] == [2, 1]
    assert got[0].end == DAY + 36 * MIN


def test_skips_are_not_listed_and_make_no_sitting() -> None:
    got = H.sittings([ls(DAY, 0.1, True), ls(DAY + MIN), ls(DAY + 90 * MIN, 0.1, True)])
    assert len(got) == 1
    assert len(got[0].tracks) == 1
    assert [x.at for x in got[0].heard] == [DAY + MIN]


def test_the_source_is_where_most_songs_came_from() -> None:
    s = H.Sitting([ls(DAY, ctx="album"), ls(DAY, ctx="stream"), ls(DAY, ctx="stream")])
    assert s.source == "stream"
    assert H.Sitting([ls(DAY, ctx="legacy"), ls(DAY)]).source is None


def test_a_sitting_past_midnight_stays_in_its_day() -> None:
    late = dt.datetime(2026, 12, 26, 20, 40, tzinfo=dt.UTC)  # 23:40 at +3
    one = [ls(late + i * 10 * MIN, 9) for i in range(5)]
    noon = [ls(late + dt.timedelta(hours=12))]
    days = H.by_day(H.sittings([*one, *noon]), 180, dt.date(2026, 12, 26), dt.date(2026, 12, 27))
    assert [(d, [len(s.tracks) for s in ss]) for d, ss in days] == [
        (dt.date(2026, 12, 27), [1]),
        (dt.date(2026, 12, 26), [5]),
    ]
    assert H.by_day(H.sittings(one), 180, dt.date(2026, 12, 27), dt.date(2026, 12, 27)) == []

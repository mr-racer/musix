"""Queue jobs of the screens: the library's shelf, made ahead of the listener's visit."""

from __future__ import annotations

import contextlib
import datetime as dt
import uuid
from typing import Any

import procrastinate
import sqlalchemy as sa

from musix.contexts.screens import shelf, shelf_pick, weather
from musix.workers.context import llm, ml, qdrant, sessionmaker, settings

TEXTS = "shelf:texts"

_LISTENERS = sa.text("""
SELECT e.account_id, max(e.started_at) AS last, coalesce(max(st.tz_minutes), 0) AS tz,
       (SELECT value FROM account_settings x WHERE x.account_id = e.account_id) AS prefs
FROM listen_events e LEFT JOIN account_achievement_state st ON st.account_id = e.account_id
WHERE e.started_at > :since GROUP BY e.account_id
""")


def texts_job(app: procrastinate.App, account_id: object) -> Any:
    """One waiting job per account: it writes for whatever shelf is the last by then."""
    return app.configure_task(TEXTS, queueing_lock=f"{TEXTS}:{account_id}")


async def refresh(timestamp: int | None = None) -> int:
    """Every ten minutes: the shelves that are due, for whoever listened in the last days."""
    from musix.workers.app import app

    sm, q, now = sessionmaker(), await qdrant(), dt.datetime.now(dt.UTC)
    async with sm() as s:
        rows = (await s.execute(_LISTENERS, {"since": now - shelf_pick.AWAY})).all()
    made = 0
    for r in rows:
        last = await shelf.last_row(sm, r.account_id)
        heard = await shelf.heard_now(sm, q, r.account_id, now) if last is not None else None
        hour = (now + dt.timedelta(minutes=r.tz)).hour
        at = last.made_at if last is not None else None
        if not shelf_pick.due(at, shelf.key_vec(last), now, hour, r.last, heard):
            continue
        cfg = settings()
        place = shelf.Place(weather.latlon_of(r.prefs, cfg.weather_latlon), cfg.proxy_url, r.tz)
        if await shelf.make(sm, q, ml(), r.account_id, place, now) is not None:
            made += 1
            await defer_texts(app, r.account_id)
    return made


async def defer_texts(app: procrastinate.App, account_id: uuid.UUID) -> None:
    # a waiting job writes for the newest shelf anyway
    with contextlib.suppress(procrastinate.exceptions.AlreadyEnqueued):
        await texts_job(app, account_id).defer_async(account_id=str(account_id))


async def texts(account_id: str) -> int:
    return await shelf.write_texts(sessionmaker(), llm(), uuid.UUID(account_id))


def register(app: procrastinate.App) -> None:
    app.task(name=TEXTS, queue="ai")(texts)
    r = app.task(name="shelf:refresh", queue="default")(refresh)
    app.periodic(cron="5-59/10 * * * *", periodic_id="shelf_refresh")(r)

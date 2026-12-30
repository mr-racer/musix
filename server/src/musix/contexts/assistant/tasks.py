"""The turn job, on its own `assistant` queue (worker-assistant, several turns at once).

It used to share the single-slot `ai` worker with bulk enrichment, where priority only
reorders the queue: a turn waited out a running bio («minutes») whole, and then held
the slot for a minute of mostly network waits. Now the turns run beside the bulk jobs
and the LLM is shared through `infra.llm.turn_lock`: bulk calls hold off while a turn
runs."""

from __future__ import annotations

import uuid

import procrastinate

from musix.contexts.assistant import service
from musix.contexts.knowledge.tasks import LLM_RETRY
from musix.workers.context import llm, ml, qdrant, sessionmaker, settings

INTERACTIVE = 10
KEEP_TURNS = 500


async def turn(turn_id: str) -> str:
    return await service.run(
        sessionmaker(),
        llm(),
        await qdrant(),
        ml(),
        settings().procrastinate_conninfo,
        uuid.UUID(turn_id),
    )


async def prune(timestamp: int) -> int:
    """The page's history keeps its answers (the owner, 2026-12-30: «вернуться к своему
    запросу в любой момент»): the last KEEP_TURNS of a listener stay, about 2 KB each. The
    rest, the track chats and the turns that failed go after a week."""
    import sqlalchemy as sa

    async with sessionmaker()() as s:
        n = await s.scalar(
            sa.text(
                "WITH kept AS (SELECT id FROM (SELECT id, row_number() OVER"
                " (PARTITION BY account_id ORDER BY created_at DESC) AS n FROM assistant_turns"
                " WHERE kind = 'assistant' AND status = 'done') x WHERE n <= :keep),"
                " d AS (DELETE FROM assistant_turns WHERE created_at < now() - interval '7 days'"
                " AND id NOT IN (SELECT id FROM kept) RETURNING 1) SELECT count(*) FROM d"
            ),
            {"keep": KEEP_TURNS},
        )
        await s.execute(
            sa.text("DELETE FROM web_pages WHERE fetched_at < now() - interval '7 days'")
        )
        await s.commit()
    return int(n or 0)


async def hooks_night(timestamp: int) -> int:
    """A few facts a night become cards and questions of the day (`hooks.py`). It waits its
    turn on the bulk `ai` queue, below everything a listener or an import is waiting for."""
    from musix.contexts.assistant import hooks

    return await hooks.night(sessionmaker(), llm())


async def defer(turn_id: uuid.UUID) -> None:
    from musix.workers.app import app

    await app.configure_task("assistant:turn", priority=INTERACTIVE).defer_async(
        turn_id=str(turn_id)
    )


def register(app: procrastinate.App) -> None:
    app.task(name="assistant:turn", queue="assistant")(turn)
    p = app.task(name="assistant:prune", queue="default")(prune)
    app.periodic(cron="17 4 * * *", periodic_id="assistant_prune")(p)
    h = app.task(name="assistant:hooks", queue="ai", priority=-20, retry=LLM_RETRY)(hooks_night)
    app.periodic(cron="40 1 * * *", periodic_id="assistant_hooks")(h)

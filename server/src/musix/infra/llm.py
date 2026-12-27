"""The LLM client: any OpenAI-compatible Chat Completions endpoint (llama-server, LM
Studio, Ollama, OpenAI) — v1 `llm_client`, reduced to one httpx call.

Configuration, highest first: the admin's `instance_settings["llm"]` row, then env
(`MUSIX_LLM_*`), then defaults. The API key is stored Fernet-encrypted (`apiKeyEnc`)
and never leaves this module: responses and logs get `public_view`.

Every answer is cached by the hash of what determines it (model, messages, temperature,
extra body) in `llm_cache` — the v1 `recsys_llm_texts` idea generalized. A rerun of an
enrichment job, or the same question twice, costs a PK lookup instead of a generation.

Concurrency and priority are the queue's job: LLM work runs on the `ai` queue, whose
worker has concurrency 1 (one local model); interactive jobs defer with a higher
priority than bulk enrichment. This module never retries on its own; the one wait
is the bulk side of `turn_lock` (a bulk call holds off while an assistant turn runs)."""

from __future__ import annotations

import asyncio
import contextlib
import hashlib
import json
import logging
import os
import re
import time
from collections.abc import AsyncIterator, Callable
from dataclasses import dataclass, field
from typing import Any

import httpx
import sqlalchemy as sa
from cryptography.fernet import Fernet, InvalidToken
from sqlalchemy.dialects.postgresql import insert as pg_insert
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from musix.contexts.identity.models import instance_settings
from musix.contexts.knowledge.models import llm_cache
from musix.errors import Unavailable

AUTO_MODEL = "auto"
DEFAULT_MODEL = AUTO_MODEL
DEFAULT_KEY = "lm-studio"  # v1's: local servers want *a* key
TIMEOUT = httpx.Timeout(600.0, connect=5.0)  # a 27b model writes a bio in minutes
MODEL_PROBE_TIMEOUT = 3.0
CONFIG_TTL = 5.0
# The turn lock: an assistant turn holds it SHARED for its whole run, a bulk call
# (MUSIX_LLM_YIELD_TO_TURNS=1) waits until nobody does. Any constant works: it only
# has to be the same in every process.
TURN_LOCK_KEY = 0x6D75_7369  # "musi"
TURN_POLL = 1.0
TURN_WAIT_MAX = 300.0


@contextlib.asynccontextmanager
async def turn_lock(sm: async_sessionmaker[AsyncSession]) -> AsyncIterator[None]:
    """Hold the turn lock (shared) for the block. On an AUTOCOMMIT connection of its
    own: a session-level advisory lock outlives transactions, and nothing sits idle
    in a transaction for the minute a turn takes. Never fails the turn."""
    engine = sm.kw.get("bind")
    conn = None
    try:
        if engine is not None:
            conn = await engine.connect()
            conn = await conn.execution_options(isolation_level="AUTOCOMMIT")
            await conn.execute(sa.text("SELECT pg_advisory_lock_shared(:k)"), {"k": TURN_LOCK_KEY})
    except Exception:  # without the lock bulk work simply does not yield
        log.warning("[llm] turn lock not taken", exc_info=True)
        if conn is not None:
            await conn.close()
        conn = None
    try:
        yield
    finally:
        if conn is not None:
            with contextlib.suppress(Exception):
                await conn.execute(
                    sa.text("SELECT pg_advisory_unlock_shared(:k)"), {"k": TURN_LOCK_KEY}
                )
            await conn.close()


class LlmRejected(Unavailable):
    """The LLM answered and refused this request (a 4xx: the prompt overflows the context,
    a bad parameter): asking again later gets the same answer. Still an Unavailable, so
    every caller that degrades on «no LLM» degrades the same; only the knowledge queue's
    wait-for-the-LLM retry tells the two apart."""


@dataclass(frozen=True)
class LlmConfig:
    base_url: str | None
    model: str
    api_key: str = field(repr=False)  # never in a repr, a log line or a response

    def public_view(self) -> dict[str, Any]:
        return {
            "baseUrl": self.base_url,
            "model": self.model,
            "hasKey": self.api_key != DEFAULT_KEY,
        }


def normalize_base_url(url: str) -> str:
    url = url.strip().rstrip("/")
    return url if url.endswith("/v1") else url + "/v1"


def _is_auto_model(model: str) -> bool:
    return model.strip().lower() in ("", AUTO_MODEL)


def _first_model_id(payload: Any) -> str | None:
    """First model id from an OpenAI `/v1/models` response (llama-server, LM Studio, Ollama)."""
    if not isinstance(payload, dict):
        return None
    for key, fields in (("data", ("id",)), ("models", ("model", "name", "id"))):
        items = payload.get(key)
        if not isinstance(items, list):
            continue
        for item in items:
            if not isinstance(item, dict):
                continue
            for f in fields:
                val = item.get(f)
                if isinstance(val, str) and val.strip():
                    return val.strip()
    return None


async def config(
    s: AsyncSession,
    fernet: Fernet | None,
    env_base: str | None,
    env_model: str | None,
    env_key: str | None,
) -> LlmConfig:
    row: dict[str, Any] = (
        await s.scalar(sa.select(instance_settings.c.value).where(instance_settings.c.key == "llm"))
        or {}
    )
    key = None
    if row.get("apiKeyEnc") and fernet is not None:
        try:
            key = fernet.decrypt(row["apiKeyEnc"].encode()).decode()
        except InvalidToken:
            key = None  # a rotated Fernet key: the admin re-enters it
    base = row.get("baseUrl") or env_base
    return LlmConfig(
        base_url=normalize_base_url(base) if base else None,
        model=(row.get("model") or env_model or DEFAULT_MODEL).strip(),
        api_key=(key or env_key or DEFAULT_KEY).strip(),
    )


def encrypt_key(fernet: Fernet, key: str) -> str:
    return fernet.encrypt(key.encode()).decode()


def cache_key(
    model: str, messages: list[dict[str, str]], temperature: float, extra: dict[str, Any] | None
) -> str:
    blob = json.dumps(
        {"m": model, "msg": messages, "t": temperature, "x": extra or {}},
        sort_keys=True,
        ensure_ascii=False,
    )
    return hashlib.sha256(blob.encode()).hexdigest()


def strip_fences(content: str) -> str:
    """v1 `ask_llm(parse_json=True)`: drop the ``` fences a model adds despite instructions."""
    clean = content.strip()
    for fence in ("```json", "```"):
        if clean.startswith(fence):
            clean = clean[len(fence) :].lstrip()
    if clean.endswith("```"):
        clean = clean[:-3].rstrip()
    return clean.strip()


log = logging.getLogger(__name__)

_THINK = re.compile(r"^\s*<think>.*?</think>\s*", re.S)


class Llm:
    """One per process. `ask` is the v1 `ask_llm` signature, minus per-call endpoints."""

    def __init__(
        self,
        sm: async_sessionmaker[AsyncSession],
        fernet: Fernet | None,
        env_base: str | None = None,
        env_model: str | None = None,
        env_key: str | None = None,
        transport: httpx.AsyncBaseTransport | None = None,
    ) -> None:
        self.sm, self.fernet = sm, fernet
        self.env = (env_base, env_model, env_key)
        # trust_env=False: never route the (usually LAN) endpoint through a shell proxy
        self.http = httpx.AsyncClient(timeout=TIMEOUT, trust_env=False, transport=transport)
        self._cfg: tuple[float, LlmConfig, bool] | None = None
        # The `ai` worker's bulk enrichment sets this: its calls wait while an
        # assistant turn is running (they share one single-slot llama-server), so a
        # turn's next call is not stuck behind a bio that takes minutes.
        self.yield_to_turns = os.environ.get("MUSIX_LLM_YIELD_TO_TURNS") == "1"

    async def close(self) -> None:
        await self.http.aclose()

    async def _detect_model(self, base_url: str, api_key: str) -> str | None:
        try:
            r = await self.http.get(
                base_url + "/models",
                headers={"Authorization": f"Bearer {api_key}"},
                timeout=MODEL_PROBE_TIMEOUT,
            )
            r.raise_for_status()
            return _first_model_id(r.json())
        except (httpx.HTTPError, ValueError):
            log.debug("[llm] /models probe failed for %s", base_url, exc_info=True)
            return None

    async def config(self) -> LlmConfig:
        """The admin's row, re-read at most every few seconds: a turn makes a dozen
        calls, and the setting changes once a month. When `model` is `auto` (or empty),
        the loaded model is discovered via `GET /models` so model swaps need no edits."""
        now = time.monotonic()
        if self._cfg is not None and now < self._cfg[0]:
            return self._cfg[1]
        async with self.sm() as s:
            cfg = await config(s, self.fernet, *self.env)
        auto = _is_auto_model(cfg.model)
        if auto and cfg.base_url is not None:
            detected = await self._detect_model(cfg.base_url, cfg.api_key)
            if detected is None:
                self._cfg = None
                return cfg
            cfg = LlmConfig(base_url=cfg.base_url, model=detected, api_key=cfg.api_key)
        self._cfg = (now + CONFIG_TTL, cfg, auto)
        return cfg

    async def _wait_for_turns(self) -> None:
        """Bulk side of the turn lock: hold off while any turn holds it shared.

        A try-lock poll, never a blocking request — a queued exclusive request would
        make every NEW turn queue behind it. Bounded, so bulk work cannot starve."""
        waited = 0.0
        while waited < TURN_WAIT_MAX:
            try:
                async with self.sm() as s:
                    free = await s.scalar(
                        sa.text("SELECT pg_try_advisory_xact_lock(:k)"), {"k": TURN_LOCK_KEY}
                    )
                    await s.commit()
            except Exception:  # no lock table is no priority, not no LLM
                log.debug("[llm] turn lock unreadable", exc_info=True)
                return
            if free:
                if waited:
                    log.info("[llm] bulk call waited %.0fs for assistant turns", waited)
                return
            await asyncio.sleep(TURN_POLL)
            waited += TURN_POLL

    async def ask(
        self,
        prompt: str,
        *,
        kind: str,
        system: str | None = None,
        temperature: float = 0.3,
        extra_body: dict[str, Any] | None = None,
        cache: bool = True,
    ) -> str:
        messages = ([{"role": "system", "content": system}] if system else []) + [
            {"role": "user", "content": prompt}
        ]
        return await self.chat(
            messages, kind=kind, temperature=temperature, extra_body=extra_body, cache=cache
        )

    async def chat(
        self,
        messages: list[dict[str, str]],
        *,
        kind: str,
        temperature: float = 0.3,
        max_tokens: int | None = None,
        request_timeout: float | None = None,
        extra_body: dict[str, Any] | None = None,
        cache: bool = True,
        on_delta: Callable[[str], None] | None = None,
    ) -> str:
        """A message list (the assistant's repair rounds need one). Raises Unavailable.

        With [on_delta], the completion is streamed (SSE) and `on_delta(text so far)` is
        called as tokens arrive, so the answer appears while the model is still writing.
        A cache hit is reported once, whole."""
        cfg = await self.config()
        if cfg.base_url is None:
            raise Unavailable("LLM is not configured")
        if _is_auto_model(cfg.model):
            raise Unavailable("LLM: no models loaded")
        was_auto = self._cfg is not None and self._cfg[2]
        extra = {**(extra_body or {}), **({"max_tokens": max_tokens} if max_tokens else {})}
        key = cache_key(cfg.model, messages, temperature, extra or None)
        if cache:
            async with self.sm() as s:
                hit = await s.scalar(sa.select(llm_cache.c.response).where(llm_cache.c.key == key))
            if hit is not None:
                if on_delta is not None:
                    on_delta(str(hit))
                return str(hit)
        if self.yield_to_turns:
            await self._wait_for_turns()
        body: dict[str, Any] = {
            "model": cfg.model,
            "messages": messages,
            "temperature": temperature,
        }
        body.update(extra)
        for attempt in range(2):
            try:
                if on_delta is None:
                    r = await self.http.post(
                        cfg.base_url + "/chat/completions",
                        json=body,
                        headers={"Authorization": f"Bearer {cfg.api_key}"},
                        timeout=request_timeout or httpx.USE_CLIENT_DEFAULT,
                    )
                    r.raise_for_status()
                    raw = r.json()["choices"][0]["message"].get("content") or ""
                else:
                    raw = await self._stream(cfg, body, request_timeout, on_delta)
                break
            except httpx.HTTPStatusError as e:
                code = e.response.status_code
                if attempt == 0 and was_auto and code == 404:
                    self._cfg = None
                    fresh = await self.config()
                    if (
                        fresh.base_url is not None
                        and not _is_auto_model(fresh.model)
                        and fresh.model != cfg.model
                    ):
                        cfg = fresh
                        key = cache_key(cfg.model, messages, temperature, extra or None)
                        body["model"] = cfg.model
                        continue
                err = Unavailable if code >= 500 or code in (408, 429) else LlmRejected
                raise err(f"LLM: HTTP {code}") from e  # the key is in headers, never in str(e)
            except httpx.HTTPError as e:
                raise Unavailable(
                    f"LLM: {type(e).__name__}"
                ) from e  # the key is in headers, never in str(e)
        content = _THINK.sub("", raw).strip()
        if cache and content:
            async with self.sm() as s:
                await s.execute(
                    pg_insert(llm_cache)
                    .values(key=key, kind=kind, model=cfg.model, response=content)
                    .on_conflict_do_nothing()
                )
                await s.commit()
        return content

    async def _stream(
        self,
        cfg: LlmConfig,
        body: dict[str, Any],
        request_timeout: float | None,
        on_delta: Callable[[str], None],
    ) -> str:
        """`stream: true` over SSE: the deltas joined, `on_delta(text so far)` after each.
        A `<think>` preamble is held back until it closes; a broken callback never stops
        the answer."""
        parts: list[str] = []
        async with self.http.stream(
            "POST",
            cfg.base_url + "/chat/completions",
            json={**body, "stream": True},
            headers={"Authorization": f"Bearer {cfg.api_key}"},
            timeout=request_timeout or httpx.USE_CLIENT_DEFAULT,
        ) as r:
            r.raise_for_status()
            async for line in r.aiter_lines():
                if not line.startswith("data:"):
                    continue
                data = line[5:].strip()
                if data == "[DONE]":
                    break
                try:
                    delta = (json.loads(data)["choices"][0].get("delta") or {}).get("content")
                except (ValueError, KeyError, IndexError):
                    continue
                if not delta:
                    continue
                parts.append(delta)
                text = "".join(parts)
                if text.lstrip().startswith("<think>") and "</think>" not in text:
                    continue
                try:
                    on_delta(_THINK.sub("", text))
                except Exception:
                    log.debug("[llm] on_delta failed", exc_info=True)
        return "".join(parts)

    async def ask_json(self, prompt: str, **kw: Any) -> Any:
        return json.loads(strip_fences(await self.ask(prompt, **kw)))

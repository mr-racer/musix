"""The assistant itself: one plan, four branches, every stop decided by code.

The model is called at known points — plan, answer/extract, triage, curate — and
everything between those calls is code. There is no loop the model can steer, no
tool it can decide to reach for, and no place where "should I keep going?" is
settled by prose.

This module owns construction and dispatch and nothing else. Each branch is
readable on its own; what they share lives in ``branches/base.py``.

One instance per user message. The budgets (searches, iterations, pages) live on
the instance, so reusing one across turns would silently hand the second question
a spent budget.
"""

from __future__ import annotations

import asyncio
import logging
from typing import Optional

from musix.assistant.chunking import MarkdownChunker
from musix.assistant.clarify import AbbreviationResolver
from musix.assistant.config import AgentConfig
from musix.assistant.contracts import GeneralResult, Plan, Subject
from musix.assistant.events import AgentSink
from musix.assistant.facts_source import FactsRetriever, MetadataFactSource
from musix.assistant.fetcher import PageFetcher
from musix.assistant.llm import LLMClient, as_str
from musix.assistant.planner import Planner, plan_for_focus, plan_for_followup, quote_work
from musix.assistant.timing import Timings
from musix.assistant.web_sources import SearchSources
from musix.assistant.retrieval import DEFAULT_HUB
from musix.contexts.search.normalize import fold

logger = logging.getLogger(__name__)


def audio_search_available() -> bool:
    """Whether the CLAP branch can run: v2's ml service always serves CLAP."""
    return True


class Assistant:
    """One instance per user message; one :meth:`run` per instance."""

    def __init__(
        self,
        collection_name: str,
        *,
        config: Optional[AgentConfig] = None,
        sink: Optional[AgentSink] = None,
        search_service=None,
        on_clarify=None,
    ):
        self.cfg = config or AgentConfig()
        self.collection_name = collection_name
        self.sink = sink or AgentSink()
        self.timings = Timings()
        self.hub = DEFAULT_HUB
        self.llm = LLMClient(self.cfg)
        self.search_service = search_service
        self.on_clarify = on_clarify
        self.planner = Planner(
            self.llm, self.cfg, self.sink, audio_available=audio_search_available()
        )
        self.chunker = MarkdownChunker(self.cfg)
        # The subject the last run settled on, so the route can echo it back to
        # the card without resolving it a second time.
        self.last_subject: Optional[Subject] = None
        # The plan of the last run, for the assembler's knobs (plan.personal).
        self.last_plan = None
        # Set by the v2 turn: async (track_ids, cap, personal) -> track_ids — drops what
        # this listener must not get and, for a big source, keeps what suits them best.
        self.personal_filter = None
        # Set by the v2 turn: async (message, plan) -> AudioResult | None — a playlist asked
        # for an occasion or «для меня», built from the listener's taste instead of the web.
        self.open_playlist = None
        # The branch that ran, so the caller can save its chunks as a turn
        # context without reaching back through the result contract.
        self.last_branch = None

        self.catalog = None
        try:
            from musix.assistant.library_catalog import get_catalog

            self.catalog = get_catalog(collection_name)
        except Exception:  # noqa: BLE001 — the web branch works without it
            logger.warning("[assistant] catalog unavailable for %s", collection_name, exc_info=True)

        self.facts = FactsRetriever(
            MetadataFactSource(
                collection_name, use_refined=self.cfg.facts_use_refined, lang=self.cfg.lang
            ),
            hub=self.hub,
            config=self.cfg,
        )

    # ── entry point ───────────────────────────────────────────────────────

    async def run(
        self,
        message: str,
        *,
        focus_fact: Optional[str] = None,
        focus_kind: Optional[str] = None,
        subject_track_id: Optional[str] = None,
        subject_artist_slug: Optional[str] = None,
        forced_intent: Optional[str] = None,
        allow_web: Optional[bool] = None,
        context=None,
        context_id: Optional[str] = None,
        hint: Optional[dict] = None,
    ):
        """Answer ``message``. Returns one of the four result contracts."""
        with self.timings.measure():
            result = await self._run(
                message,
                hint=hint,
                focus_fact=focus_fact,
                focus_kind=focus_kind,
                subject_track_id=subject_track_id,
                subject_artist_slug=subject_artist_slug,
                forced_intent=forced_intent,
                allow_web=allow_web,
                context=context,
                context_id=context_id,
            )
        logger.info("[assistant] %s", self.timings.report())
        return result

    async def _run(
        self,
        message: str,
        *,
        focus_fact: Optional[str],
        subject_track_id: Optional[str],
        subject_artist_slug: Optional[str],
        forced_intent: Optional[str] = None,
        focus_kind: Optional[str] = None,
        allow_web: Optional[bool] = None,
        context=None,
        context_id: Optional[str] = None,
        hint: Optional[dict] = None,
    ):
        self.sink.put("start", message=message)

        pinned = self._pinned_subject(subject_track_id, subject_artist_slug)

        # ── the tap-through entries ───────────────────────────────────────
        # None of these is a question to classify: the branch is known, the
        # subject is pinned by id, and the request text itself is the best
        # cross-encoder query there is. Asking the planner would spend a call to
        # re-derive facts the caller already supplied — and its intent would be
        # overwritten a few lines later anyway.
        #
        # Note what is NOT here: a `clarify` frame re-asks the user's original
        # free-text query with a forced intent, and genuinely needs a plan for
        # its era/style/work filters. It carries no focus and no context, so it
        # falls through to the planner as before.
        if focus_kind == "samples":
            plan = plan_for_followup(message, pinned)
            self.sink.put("plan", intent="general", focus="samples", queries=plan.web_queries)
            return await self._general(
                message, plan, subject=pinned, focus_kind="samples", allow_web=allow_web
            )

        if focus_fact:
            # "Explain THIS statement": the statement is the exact text a useful
            # passage has to be about.
            plan = plan_for_focus(focus_fact, pinned, message)
            self.sink.put("plan", intent="general", focus=True, queries=plan.web_queries)
            return await self._general(
                message,
                plan,
                focus_fact=focus_fact,
                subject=pinned,
                allow_web=allow_web,
                context=context,
            )

        if context_id:
            # A follow-up chip. The rule is about the field being PRESENT, not
            # about the lookup succeeding: an expired context still means the
            # caller knew the branch, so an expired tab degrades into today's
            # behaviour minus one wasted planner call.
            plan = plan_for_followup(message, pinned)
            self.sink.put(
                "plan",
                intent="general",
                followup=True,
                carried=bool(context is not None),
                queries=plan.web_queries,
            )
            return await self._general(
                message, plan, subject=pinned, allow_web=allow_web, context=context
            )

        # A question the page built itself (the orbit, a card) already knows its kind
        # and subject: the planner would spend 2–5 s re-deriving them from the sentence.
        hinted = self._hinted_plan(message, hint, pinned)
        if hinted is not None:
            self.sink.put("plan", intent=hinted.intent, hint=(hint or {}).get("kind"))
            if hinted.intent == "lyrics_search":
                from musix.assistant.branches.lyrics import LyricsBranch

                return await LyricsBranch(self).run(message, hinted, subject=pinned)
            if hinted.intent == "audio_search":
                from musix.assistant.branches.audio import AudioBranch

                return await AudioBranch(self).run(message, hinted)
            return await self._general(message, hinted, subject=pinned, allow_web=allow_web)

        with self.timings.span("llm.plan"):
            plan = await self.planner.plan(message)
        self.last_plan = plan
        if plan is None:
            why = self.planner.last_failure or "the planner returned nothing usable"
            return GeneralResult(
                answer="",
                evidence=[],
                used=[],
                grounded=False,
                iterations=0,
                notes=[f"no plan: {why}"],
            )

        if forced_intent and forced_intent != plan.intent:
            # The caller already knows the branch: a follow-up chip, a discovery
            # card, or a button the user tapped. Their choice outranks the
            # planner's reading of the sentence — but it still goes through the
            # same settle step, so an audio request on an instance without CLAP
            # falls back like any other.
            logger.info(
                "[assistant] intent forced to %r (planner said %r)", forced_intent, plan.intent
            )
            plan.intent = self.planner.settle_intent(forced_intent, plan.filters)

        if plan.intent == "lyrics_search":
            from musix.assistant.branches.lyrics import LyricsBranch

            return await LyricsBranch(self).run(message, plan, subject=pinned)
        if plan.intent == "audio_search":
            from musix.assistant.branches.audio import AudioBranch

            return await AudioBranch(self).run(message, plan)

        sources = SearchSources(self.cfg, self.sink)
        if plan.abbreviation is not None:
            resolver = AbbreviationResolver(sources, self.cfg, self.sink, self.on_clarify)
            expansion, clarify = await resolver.resolve(plan.abbreviation)
            if clarify is not None:
                return GeneralResult(
                    answer="", evidence=[], used=[], grounded=False, iterations=0, clarify=clarify
                )
            if expansion:
                plan.filters.work = expansion
                plan.web_queries = [
                    quote_work(_strip(q, plan.abbreviation.raw), expansion)
                    for q in plan.web_queries
                ]

        fetcher = PageFetcher(self.cfg, self.sink)
        if plan.intent == "playlist" and self.open_playlist is not None:
            try:
                mine = await self.open_playlist(message, plan)
            except Exception:  # noqa: BLE001 — the web branch still answers
                logger.warning("[assistant] open playlist failed", exc_info=True)
                mine = None
            if mine is not None:
                return mine
        if plan.intent == "playlist":
            from musix.assistant.branches.playlist import PlaylistBranch

            return await PlaylistBranch(self, sources, fetcher).run(message, plan)
        return await self._general(
            message, plan, subject=pinned, sources=sources, fetcher=fetcher, allow_web=allow_web
        )

    async def _general(
        self,
        message: str,
        plan: Plan,
        *,
        focus_fact: Optional[str] = None,
        subject: Optional[Subject] = None,
        focus_kind: Optional[str] = None,
        allow_web: Optional[bool] = None,
        context=None,
        sources=None,
        fetcher=None,
    ):
        from musix.assistant.branches.general import GeneralBranch

        branch = GeneralBranch(
            self,
            sources or SearchSources(self.cfg, self.sink),
            fetcher or PageFetcher(self.cfg, self.sink),
        )
        self.last_branch = branch
        result = await branch.run(
            message,
            plan,
            focus_fact=focus_fact,
            subject=subject,
            focus_kind=focus_kind,
            allow_web=allow_web,
            context=context,
        )
        if result.grounded and result.answer:
            from musix.assistant.editor import edit

            material = "\n\n".join(f"[{e.n}] {e.text}" for e in result.evidence)
            self.sink.put("editing")
            with self.timings.span("llm.edit"):
                text, follow_ups = await edit(
                    self.llm, self.cfg.lang, material, result.answer, result.follow_ups
                )
            if text:
                result.answer, result.follow_ups = text, follow_ups
            else:
                result.notes.append("the editor found nothing in the draft supported")
                result.answer, result.grounded = "", False
        return result

    def _hinted_plan(self, message: str, hint: Optional[dict], pinned: Optional[Subject]):
        """The plan for a page-built question, or None when the hint does not settle it."""
        import re

        from musix.assistant.contracts import Filters

        kind = (hint or {}).get("kind")
        if kind in ("about_artist", "about_song") and pinned is not None:
            return plan_for_followup(message, pinned)
        if kind == "mood":
            return Plan(intent="audio_search", filters=Filters(), web_queries=[], ce_query=message)
        if kind == "lyrics":
            m = re.search(r"[«\"“](.+?)[»\"”]", message)
            if m:
                line = m.group(1)
                return Plan(
                    intent="lyrics_search",
                    filters=Filters(),
                    web_queries=[],
                    ce_query=line,
                    lyrics_query=line,
                )
        return None

    # ── shared machinery ──────────────────────────────────────────────────

    def chunks_of(self, pages: list, start_id: int) -> list:
        out: list = []
        for page in pages:
            out.extend(self.chunker.split_page(page, start_id=start_id + len(out)))
        return out

    def library_artist(self, raw: Optional[str]) -> Optional[str]:
        """The artist as the LIBRARY spells it, best effort.

        A best guess is acceptable here, unlike when choosing whose FACTS to read:
        the name is used as a FILTER, so a wrong guess yields no tracks rather
        than the wrong ones.
        """
        return self.library_artist_ref(raw)[0]

    def library_artist_ref(self, raw: Optional[str]) -> tuple:
        """``(name, slug)`` — how the library spells the artist, and its identity.

        The name is for captions and for filters that can only compare strings.
        The slug is worth more: every Qdrant point carries ``artist_slugs`` for
        all of its participants, so a caller holding a slug can narrow the SEARCH
        to that artist rather than search the whole library and discard what did
        not belong to them. ``None`` when the name did not resolve structurally —
        an ambiguous shortlist is not an identity, and guessing one here would
        silently return another artist's tracks.
        """
        if not raw or self.catalog is None:
            return raw, None
        subject = self.catalog.resolve_subject(artist=raw)
        best = subject.candidates[0]["artist"] if subject.candidates else None
        return (subject.artist_name or best or raw), subject.artist_slug

    def _pinned_subject(
        self, track_id: Optional[str], artist_slug: Optional[str]
    ) -> Optional[Subject]:
        """The subject the CALLER identified, resolved structurally.

        No name matching happens and none may: the id came from a card the user
        tapped. Re-deriving the artist from a string is what once resolved
        "Amerie" to "Fergie" and loaded a stranger's biography.
        """
        if self.catalog is None:
            return None
        subject = None
        if track_id:
            subject = self.catalog.subject_for_track(track_id)
        if subject is None and artist_slug:
            subject = self.catalog.subject_for_artist(artist_slug)
        if subject is not None:
            self.last_subject = subject
            self.sink.put(
                "subject", how=subject.how, artist=subject.artist_slug, song=subject.song_slug
            )
        return subject

    async def resolve_subject(self, plan: Plan, message: str, *, subject: Optional[Subject] = None):
        """Who the question is about, as far as the library can tell.

        ``None`` is a perfectly good outcome. The web branch answers either way,
        and loading the wrong artist's biography is a worse failure than loading
        none: it is invisible, and it makes the answer confidently about someone
        else.

        Split out of the old ``subject_facts`` because the two halves have
        different callers now — the material comes from ``local_material``, which
        reads more than facts, while resolution is still one decision made once.
        """
        if subject is not None:
            self.last_subject = subject
            return subject
        if self.catalog is None:
            return None

        artist, song = plan.filters.artist, plan.filters.song
        if not artist and not song:
            return None
        subject = self.catalog.resolve_subject(song=song, artist=artist)
        if subject.how == "shortlist":
            subject = await self._pick_from_shortlist(subject, message)
        self.sink.put(
            "subject", how=subject.how, artist=subject.artist_slug, song=subject.song_slug
        )
        self.last_subject = subject
        if not subject.resolved:
            logger.info("[assistant] no confident subject — answering from the web alone")
        return subject

    async def local_material(self, subject: Optional[Subject], query: str):
        """Everything the library has about ``subject``, ranked and numbered.

        SQLite only — facts, the facts of structurally related songs, sample
        links, credits, gems. Off the event loop because every one of those is a
        blocking read, and a blocking read inside a coroutine is what "the
        assistant hangs on Qdrant" has meant every previous time.
        """
        from musix.assistant import local_pack

        with self.timings.span("facts.local"):
            pack = await asyncio.to_thread(
                local_pack.build,
                self.collection_name,
                subject,
                query,
                lang=self.cfg.lang,
                ranker=self.facts.rank,
            )
        self.sink.put("facts_done", kept=len(pack.items), links=len(pack.links))
        return pack

    async def _pick_from_shortlist(self, subject: Subject, message: str) -> Subject:
        """Let the model choose between candidates code could not separate.

        The same division of labour as everywhere else: code builds the list (the
        model never sees the catalog and so cannot invent a name), the model
        judges, and code checks the answer against the list before acting on it.
        The model is worth asking here because it has what the similarity score
        structurally lacks — it knows that "1 Thing" is an Amerie song, and no
        spelling distance ever will.
        """
        from musix.assistant.prompts import PICK_ARTIST_SYSTEM

        listing = [{"artist": c["artist"], "score": c.get("score")} for c in subject.candidates]
        self.sink.put("disambiguate", candidates=[c["artist"] for c in listing])
        with self.timings.span("llm.pick_artist"):
            raw = await self.llm.ask_json(
                [
                    {"role": "system", "content": PICK_ARTIST_SYSTEM},
                    {"role": "user", "content": f"Question: {message}\nCandidates: {listing}"},
                ],
                required=("artist",),
            )

        picked = as_str((raw or {}).get("artist"), 160)
        chosen = (
            next((c for c in subject.candidates if fold(c["artist"]) == fold(picked)), None)
            if picked
            else None
        )
        if chosen is None:
            logger.info("[assistant] shortlist unresolved (model said %r)", picked)
            return Subject(how="none", candidates=subject.candidates)
        logger.info(
            "[assistant] shortlist resolved to %r: %s",
            chosen["artist"],
            as_str((raw or {}).get("why"), 120),
        )
        return Subject(
            song_slug=chosen.get("song_slug"),
            artist_slug=chosen.get("slug") or None,
            artist_name=chosen["artist"],
            how="model-pick",
        )


def _strip(text: str, token: str) -> str:
    import re

    if not token:
        return text
    return " ".join(re.sub(re.escape(token), " ", text, flags=re.I).split())

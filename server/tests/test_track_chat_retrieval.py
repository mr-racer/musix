from __future__ import annotations

from types import SimpleNamespace
from unittest.mock import AsyncMock, patch

import pytest

from musix.assistant import track_chat as tc


def test_retrieve_facts_lyric_explain_prioritizes_matching_annotation():
    long_target_ann = (
        "Lyrics string: Been waitin' a long time for this shit (Ah) "
        "Fact: " + ("Slim Shady returns on this album after 2020. " * 20)
    )
    filler = [f"Short unrelated fact #{i}." for i in range(25)]
    facts = [*filler, long_target_ann]

    picked = tc._retrieve_facts(
        facts,
        mode="lyric_explain",
        query="",
        selected_line="Been waitin' a long time for this shit (Ah)",
        token_budget=3000,
        scorer=lambda q, docs: [],
    )
    assert picked[0] == long_target_ann.strip()
    assert len(picked) <= tc.MAX_LYRIC_FACTS


def test_retrieve_facts_song_boosts_title_fact_on_title_question():
    title_fact = "The title of the song refers to an old addiction metaphor."
    filler = [f"Filler fact number {i} about charts and touring." for i in range(20)]
    facts = [*filler, title_fact]

    picked = tc._retrieve_facts(
        facts,
        mode="song",
        query="Почему песня так называется?",
        selected_line=None,
        token_budget=3000,
        scorer=lambda q, docs: [0.1] * len(docs),
    )
    assert picked[0] == title_fact
    assert len(picked) == tc.MAX_SONG_FACTS


def test_retrieve_facts_song_uses_reranker_scores():
    facts = [f"Fact {i}" for i in range(12)]
    scores = [0.05] * 12
    scores[9] = 0.95
    scores[3] = 0.80

    picked = tc._retrieve_facts(
        facts,
        mode="song",
        query="Кто спродюсировал трек?",
        selected_line=None,
        token_budget=3000,
        scorer=lambda q, docs: scores,
    )
    assert picked[0] == "Fact 9"
    assert picked[1] == "Fact 3"
    assert len(picked) == tc.MAX_SONG_FACTS


@pytest.mark.asyncio
async def test_answer_track_chat_uses_ru_prompt_for_ru_lang():
    captured_prompts: list[str] = []

    def fake_create_agent(base_url, model, system_prompt, on_event=None, with_search=True):
        captured_prompts.append(system_prompt)
        return object(), {"web_search_calls": 0}

    req = SimpleNamespace(
        mode="lyric_explain",
        selected_line="cover your mouth up like you got SARS",
        message="",
        lang="ru",
        history=[],
        llm_base_url=None,
        llm_model=None,
        track_context=SimpleNamespace(
            title="Test Song",
            artist="Test Artist",
            album=None,
            year=2024,
            genre=None,
            full_lyrics="cover your mouth up like you got SARS",
        ),
    )

    with (
        patch.object(tc, "resolve_song_facts_list", return_value=[]),
        patch.object(tc, "create_track_chat_agent", side_effect=fake_create_agent),
        patch.object(
            tc, "_run_agent", new=AsyncMock(return_value=SimpleNamespace(output="Ответ по-русски."))
        ),
    ):
        resp = await tc.answer_track_chat(req)

    assert resp.message == "Ответ по-русски."
    assert "ВЫБРАННАЯ СТРОКА:" in captured_prompts[0]
    assert "SELECTED LINE:" not in captured_prompts[0]

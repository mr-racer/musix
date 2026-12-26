"""What the «что послушать после» text is made of, and the streamed player reply."""

from types import SimpleNamespace

import pytest
from pydantic_ai import Agent
from pydantic_ai.messages import ModelMessage, ToolReturnPart
from pydantic_ai.models.function import AgentInfo, DeltaToolCall, FunctionModel

from musix.assistant.track_chat import _run_agent
from musix.contexts.assistant import listen_next as ln

SEED = {
    "id": "s",
    "media_file_id": "m0",
    "song_id": "s0",
    "title": "Let It Happen",
    "artist_display": "Tame Impala",
    "year": 2015,
}
PICK = {"media_file_id": "m1", "song_id": "s1", "year": 2016}


def _profile(pace: str, traits: list[str], **kw: object) -> dict[str, object]:
    return {"pace": pace, "echo": "little", "traits": traits, "evidence": {}, **kw}


def _ctx(**kw: object) -> dict[str, object]:
    return {"sound": {}, "vibes": {}, "sampled": {}, "producers": [], **kw}


def test_note_says_what_stays_and_what_changes_in_sound():
    sound = {
        "m0": _profile("unhurried", ["drum_machine", "guitar"]),
        "m1": _profile("brisk", ["drums_live", "guitar", "strings"]),
    }
    note = ln.notes(SEED, PICK, "похожее звучание", _ctx(sound=sound), True)
    assert "остаётся: гитара" in note
    assert "вместо драм-машины живые барабаны" in note
    assert "добавляется: струнные" in note
    assert "заметно быстрее" in note
    assert "похожее звучание" not in note  # says nothing, so it is not passed on


def test_story_is_kept_only_when_it_leads_to_the_current_song():
    off = _ctx(vibes={"s1": "Бит записали в отеле за двадцать минут"})
    assert "отеле" not in ln.notes(SEED, PICK, "похожее звучание", off, True)
    on = _ctx(vibes={"s1": "Это кавер на Tame Impala, сделанный за неделю"})
    assert "кавер на Tame Impala" in ln.notes(SEED, PICK, "похожее звучание", on, True)
    by_producer = _ctx(vibes={"s1": "Max Martin принёс демо"}, producers=["Max Martin"])
    assert "принёс демо" in ln.notes(SEED, PICK, "похожее звучание", by_producer, True)


def test_note_without_any_data_is_still_a_note():
    assert ln.notes(SEED, PICK, "похожее звучание", _ctx(), True) == "близка по звуку"


async def test_shared_producer_is_the_shared_one():
    """The label named the current song's first producer, whoever the shared one was."""

    class Session:
        async def execute(self, *_: object) -> object:
            return SimpleNamespace(all=lambda: [("s1", "Quincy Jones")])

    same = ({"song_id": "s2"}, "похожее звучание")
    got = await ln._name_producers(
        Session(),  # type: ignore[arg-type]
        SEED,
        [({"song_id": "s1"}, "общий продюсер (Michael Jackson)"), same],
    )
    assert [why for _, why in got] == ["общий продюсер (Quincy Jones)", "похожее звучание"]


async def test_streamed_reply_goes_on_after_text_before_a_tool_call():
    """Muse writes a line, then calls the search: that line must not become the answer."""

    async def model(messages: list[ModelMessage], _: AgentInfo):
        if any(isinstance(p, ToolReturnPart) for p in messages[-1].parts):
            yield "Песня написана "
            yield "в 1998 году."
        else:
            yield "Проверю, есть ли подробности."
            yield {1: DeltaToolCall(name="look", json_args="{}", tool_call_id="c1")}

    calls: list[int] = []
    agent = Agent(FunctionModel(stream_function=model), output_type=str)

    @agent.tool_plain
    def look() -> str:
        calls.append(1)
        return "1998"

    seen: list[str] = []
    result = await _run_agent(agent, "расскажи", "", [], on_text=seen.append)
    assert calls == [1]
    assert result.output == "Песня написана в 1998 году."
    assert seen[-1] == "Песня написана в 1998 году."


@pytest.mark.parametrize("lang", ["ru", "en"])
def test_player_prompt_says_when_to_search(lang: str):
    from musix.assistant import track_chat as tc

    prompt = tc.TRACK_CHAT_PROMPT_RU if lang == "ru" else tc.TRACK_CHAT_PROMPT
    assert ("КОГДА ИСКАТЬ" if lang == "ru" else "WHEN TO SEARCH") in prompt

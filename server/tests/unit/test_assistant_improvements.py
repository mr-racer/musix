"""Unit tests for assistant personalization rules, blurb wording, and listen-next detection."""

from __future__ import annotations

from collections import Counter

from musix.contexts.assistant import fast, listen_next, listener
from musix.contexts.assistant import knobs as K
from musix.contexts.assistant.assemble import Assembly


def test_objective_queries_ignore_moment_and_taste():
    for q in (
        "популярные песни Radiohead",
        "Хиты The Weeknd",
        "саундтрек к Drive",
        "песни с продюсером Max Martin",
        "фиты с Kendrick Lamar",
    ):
        k = K.resolve(q)
        assert k.moment == "ignore", q
        assert k.taste == "off", q


def test_mood_and_open_queries_keep_personalization():
    k1 = K.resolve("спокойные песни Radiohead")
    assert k1.moment == "auto"
    assert k1.taste == "light"

    k2 = K.resolve("собери что-нибудь на вечер")
    assert k2.moment == "auto"
    assert k2.taste == "light"

    k3 = K.resolve("хиты Radiohead, но в том же духе")
    assert k3.moment == "follow"


def test_fast_hits_regex_matches_popular_without_samye():
    m = fast._RX["hits"].search("популярные песни Radiohead")
    assert m is not None
    assert m.group(1) == "Radiohead"

    m2 = fast._RX["hits"].search("топ 10 треков Daft Punk")
    assert m2 is not None
    assert m2.group(1) == "Daft Punk"


def test_note_omits_follow_and_next_album_and_rewrites_bridge():
    # follow must be silent
    asm_follow = Assembly(
        track_ids=["a", "b"],
        reasons={"a": [], "b": []},
        dropped=Counter(),
        bridge=0,
        moment="follow",
        weight=0.3,
    )
    nxt = {"album_id": "al1", "title": "OK Computer", "artist": "Radiohead", "tracks": 12}
    assert listener.note(asm_follow, nxt, "ru") == ""

    # bridge uses natural wording
    asm_bridge = Assembly(
        track_ids=["a", "b", "c"],
        reasons={"a": ["bridge"], "b": ["bridge"], "c": []},
        dropped=Counter(),
        bridge=2,
        moment="shift",
        weight=0.3,
    )
    txt = listener.note(asm_bridge, nxt, "ru")
    assert "пара треков поближе к твоему текущему звуку" in txt
    assert "мостик" not in txt
    assert "OK Computer" not in txt  # next_album is now a UI card, not blurb prose


def test_is_listen_next_patterns():
    assert listen_next.is_listen_next("Что послушать после?")
    assert listen_next.is_listen_next("что включить дальше")
    assert listen_next.is_listen_next("What to listen next?")
    assert not listen_next.is_listen_next("О чём эта песня?")
    assert not listen_next.is_listen_next("Какие семплы использованы?")


def test_listen_next_markers_keep_one_per_pick():
    text = (
        "Подводка.\n\n**A** звучит так же. [[1]]\n\n"
        "**B** — с того же альбома.\n[[2]]\n[[2]]\n\n[[7]] **C**."
    )
    out = listen_next.place_markers(text, 3)
    assert out.count("[[1]]") == 1
    assert out.count("[[2]]") == 1
    assert "[[7]]" not in out
    assert "\n\n\n" not in out


def test_listen_next_fallback_marks_every_pick():
    picked = [
        ({"title": "One", "artist_display": "X"}, "похожее звучание"),
        (
            {"title": "Two", "title_display": "Two (Live)", "artist_display": "Y"},
            "от того же артиста",
        ),
    ]
    txt = listen_next._fallback_text(picked, "ru")
    assert "**One** — X: похожее звучание.\n[[1]]" in txt
    assert "**Two (Live)** — Y: от того же артиста.\n[[2]]" in txt

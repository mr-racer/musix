# ruff: noqa: E501  (fixture lyrics read better on one line)
"""Lyrics cleaning v2 (spec `lyrics-sources-design` §8): CJK in non-Asian songs, aggregator
junk, one form for section labels — and the synced form keeps its timestamps."""

import pytest

from musix.contexts.library.sanitizer import (
    lrc_text,
    sanitize_lrc,
    sanitize_lyrics,
    section_label,
)


@pytest.mark.parametrize(
    ("line", "label"),
    [
        ("[Verse 1]", "[Куплет 1]"),
        ("[Verse 2: Eminem]", "[Куплет 2: Eminem]"),
        ("(Chorus)", "[Припев]"),
        ("{Hook}", "[Припев]"),
        ("Припев:", "[Припев]"),
        ("[ПРИПЕВ]", "[Припев]"),
        ("[Pre-Chorus]", "[Предприпев]"),
        ("[Chorus x2]", "[Припев ×2]"),
        ("[Bridge - Rihanna]", "[Бридж: Rihanna]"),
        ("[Outro]", "[Концовка]"),
        ("Chorus: Dido", "[Припев: Dido]"),
        ("[Куплет 3]", "[Куплет 3]"),
    ],
)
def test_section_labels_take_one_form(line: str, label: str) -> None:
    assert section_label(line) == label


@pytest.mark.parametrize(
    "line",
    ["(ooh-ooh)", "Chorus girls are dancing", "Hook me up", "[Verse 1)", "Intro", "[Interlude?]"],
)
def test_sung_lines_are_not_labels(line: str) -> None:
    assert section_label(line) is None


def test_cjk_lines_leave_a_song_that_is_not_asian() -> None:
    dirty = "作词 : Billie Joe Armstrong\nI walk a lonely road\n我走在一条孤独的路上\nThe only one that I have ever known\n只有我知道"
    assert sanitize_lyrics(dirty) == "I walk a lonely road\nThe only one that I have ever known"


def test_an_asian_song_keeps_its_lines() -> None:
    song = "夜に駆ける\n沈むように溶けてゆくように\nYeah\n二人だけの空が広がる夜に"
    assert sanitize_lyrics(song) == song


def test_aggregator_junk_goes() -> None:
    dirty = (
        "Creep Lyrics\n[Verse 1]\nWhen you were here before\nYou might also like\n"
        "Couldn't look you in the eye\n\n\n(Chorus)\nBut I'm a creep\nI'm a weirdo123Embed"
    )
    assert sanitize_lyrics(dirty) == (
        "[Куплет 1]\nWhen you were here before\nCouldn't look you in the eye\n\n"
        "[Припев]\nBut I'm a creep\nI'm a weirdo"
    )


def test_old_rules_still_hold() -> None:
    assert sanitize_lyrics("a\r\nb\rc") == "a\nb\nc"
    assert sanitize_lyrics("[00:12.34]Hello") == "Hello"
    assert sanitize_lyrics("作曲：X") is None
    assert sanitize_lyrics("") == ""
    assert sanitize_lyrics(None) is None


def test_synced_lyrics_keep_their_stamps() -> None:
    lrc = (
        "[ar:Radiohead]\n[ti:Creep]\n[00:01.00] 作词 : Thom Yorke\n[00:19.99] When you were here before\n"
        "[00:24.10] 你在这里的时候\n[00:30.00]\n[00:31.50] (Chorus)\n[00:32.00][01:40.00] But I'm a creep"
    )
    assert sanitize_lrc(lrc) == (
        "[00:19.99] When you were here before\n[00:30.00]\n[00:31.50] [Припев]\n"
        "[00:32.00][01:40.00] But I'm a creep"
    )
    assert lrc_text(sanitize_lrc(lrc) or "") == (
        "When you were here before\n\n[Припев]\nBut I'm a creep"
    )


def test_synced_lyrics_with_nothing_sung_are_none() -> None:
    assert sanitize_lrc("[ar:X]\n[00:01.00]\n[00:02.00] 作词：Y") is None
    assert sanitize_lrc(None) is None

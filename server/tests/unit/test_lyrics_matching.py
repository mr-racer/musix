"""A lyrics source's song is ours only when artist, title, take and length agree."""

from musix.contexts.intel.matching import norm, same_song


def test_norm_drops_editions_and_feats() -> None:
    assert norm("Группа крови (Remastered 2019)") == "группа крови"
    assert norm("Ёлка feat. Кто-то") == "елка"
    assert norm("Don't Stop Me Now") == "don t stop me now"


def test_the_same_recording_matches() -> None:
    assert same_song("Creep", "Radiohead", 238.6, "Creep", ["Radiohead"], 236.0)
    assert same_song("Группа крови", "КИНО", None, "Группа крови", ["Кино"], 285.0)


def test_another_length_or_artist_or_take_does_not() -> None:
    assert not same_song("Creep", "Radiohead", 238.6, "Creep", ["Radiohead"], 250.0)
    assert not same_song("Creep", "Radiohead", 238.6, "Creep", ["TLC"], 238.0)
    assert not same_song("Creep", "Radiohead", 238.6, "Creep", ["Radiohead"], 238.0, "Live")
    assert not same_song("Creep (Live)", "Radiohead", 238.6, "Creep", ["Radiohead"], 238.0)
    assert not same_song("Creep", "Radiohead", 238.6, "Creep Acoustic", ["Radiohead"], 238.0)

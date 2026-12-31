"""The producers of a song as «О песне» shows them."""

import uuid

from musix.contexts.screens.makers import Maker, Song, in_order


def maker(name: str, *covers: str) -> Maker:
    return Maker(name, None, [Song(uuid.uuid4(), f"s{i}", c) for i, c in enumerate(covers)])


def test_the_most_telling_first_and_no_fragments() -> None:
    got = in_order(
        [
            maker("Kanye West", "a", "b", "c"),
            maker("Hemz"),
            maker("West", "a"),
            maker("Mike Dean", "a"),
        ],
        "Fivio Foreign, Kanye West",
    )
    assert [m.name for m in got] == ["Mike Dean", "Hemz", "Kanye West"]
    assert [m.name for m in in_order([maker("Eminem", "a"), maker("Luis Resto")], "Eminem")] == [
        "Luis Resto",
        "Eminem",
    ]


def test_one_of_each_album_first() -> None:
    assert [x.title for x in maker("X", "a", "a", "b", "a", "c").shown] == [
        "s0",
        "s2",
        "s4",
        "s1",
        "s3",
    ]

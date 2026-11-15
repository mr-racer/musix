"""Strip provider artifacts from lyrics at ingestion. Pure stdlib.

Lyrics arrive from several places — the file's own tags (often written by the
Yandex import downloader), Yandex Music, lrclib, lyrics.ovh and the syncedlyrics
provider chain — and every one of them mixes non-lyric text into the payload.
Cleaning it once, here, is worth far more than cleaning it in each consumer: the
stored text is what the dense vectors encode, what the player renders, what the
track chat reads and what the gems pipeline mines.

Measured on the 2026-07-26 production snapshot (5474 tracks with lyrics in the
main library):

  1115  bare ``\\r`` line separators   (20%)
   112  CJK credit headers            ("作词 : Billie Joe Armstrong/Mike Dirnt")
    91  ``[mm:ss.xx]`` timestamps

Version 2 (2026-11-15, spec `lyrics-sources-design` §8) adds: CJK lines dropped from
songs that are not Asian (translations and credits the Chinese providers mix in),
aggregator junk ("You might also like", "123Embed", "Lyrics provided by …"), and one
form for section labels — ``[Verse 1]``, ``(Припев)``, ``{Chorus: X}`` and ``Припев:``
all become ``[Куплет 1]``, ``[Припев]``, ``[Припев: X]`` on a line of their own.
``sanitize_lrc`` applies the same rules to synced lyrics and keeps their timestamps.
"""

from __future__ import annotations

import re

SANITIZER_VERSION = 2

# "[00:12.34]", "[1:05]", "[00:01:02.500]" — LRC timing, never lyrics in plain text.
_TIMESTAMP = re.compile(r"\[\s*\d{1,2}:\d{2}(?::\d{2})?(?:[.,]\d{1,3})?\s*\]")
# the leading run of stamps of one LRC line, and LRC id tags ("[ar:Artist]", "[by:…]")
_LRC_STAMPS = re.compile(r"^\s*((?:\[\s*\d{1,2}:\d{2}(?:[.:,]\d{1,3})?\s*\])+)(.*)$")
_LRC_ID_TAG = re.compile(r"^\s*\[[a-zA-Z]{2,8}:[^\]]*\]\s*$")

# Credit headers from Chinese lyric providers: 1-8 CJK characters naming a role
# followed by a colon (作词, 作曲, 编曲, 制作人, 混音师 …). The shape identifies them.
_CJK_CREDIT_LINE = re.compile("^\\s*[一-鿿]{1,8}\\s*[:：]")
# Han, kana, hangul. A song is Asian when most of its sung lines carry them: a provider's
# line-by-line translation is about half the lines, an Asian song with an English hook more
_CJK = re.compile("[぀-ヿ㐀-䶿一-鿿가-힯豈-﫿]")
_ASIAN_SHARE = 0.6

# whole lines that are aggregator furniture, never sung
_JUNK = tuple(
    re.compile(p, re.IGNORECASE)
    for p in (
        r"^\s*lyrics\s+(?:provided|licensed|powered)\s+by\b.*$",
        r"^\s*you\s+might\s+also\s+like\s*$",
        r"^\s*\d*\s*embed\s*$",
        r"^\s*see\s+.{1,60}\s+live\s*$",
        r"^\s*get\s+tickets\s+as\s+low\s+as\b.*$",
        r"^\s*\d+\s+contributors?\b.*$",
        r"^\s*\*+\s*this\s+lyrics\s+is\s+not\s+for\s+commercial\s+use\s*\*+\s*$",
        r"^\s*\(?\s*\d+\s*\)?\s*$",  # a stray counter ("1234")
    )
)
# Genius glues its footer onto the last sung line: "…and I love you123Embed"
_TRAILING_EMBED = re.compile(r"(?:You might also like)?(?:\d+Embed|(?<=[a-z.!?,])Embed)\s*$")
# a first line that only titles the page: "Creep Lyrics", "Текст песни Creep"
_HEADER = re.compile(r"^\s*(?:.{1,120}\s+lyrics|текст\s+песни\b.*|paroles\s+de\b.*)\s*$", re.I)

# section labels: the canonical (Russian, the UI's language) name ← its spellings.
# Order matters: "pre-chorus" must be tried before "chorus".
_LABELS: tuple[tuple[str, str], ...] = (
    ("Предприпев", r"pre[- ]?chorus|пред[- ]?припев"),
    ("Постприпев", r"post[- ]?chorus|пост[- ]?припев"),
    ("Куплет", r"verse|куплет|couplet|strophe"),
    ("Припев", r"chorus|hook|refrain|припев|рефрен|хук"),
    ("Бридж", r"bridge|бридж|мост"),
    ("Вступление", r"intro|вступление|интро"),
    ("Концовка", r"outro|концовка|аутро|coda|кода"),
    ("Проигрыш", r"interlude|instrumental|проигрыш|инструментал"),
)
_CANON = {name: re.compile(f"^(?:{pat})$", re.IGNORECASE) for name, pat in _LABELS}
_ANY_LABEL = "|".join(pat for _, pat in _LABELS)
_SECTION = re.compile(
    r"^\s*(?P<open>[\[\(\{])?\s*"
    rf"(?P<label>{_ANY_LABEL})"
    r"(?:\s*(?P<num>\d{1,2}))?"
    r"(?:\s*[xх×]\s*(?P<times>\d))?"
    r"(?:\s*[:\-–—]\s*(?P<who>[^\]\)\}\n]*?))?"
    r"\s*(?P<close>[\]\)\}])?\s*(?P<colon>:)?\s*$",
    re.IGNORECASE,
)
_PAIRS = {"[": "]", "(": ")", "{": "}"}
_BLANK_RUN = re.compile(r"\n{3,}")


def section_label(line: str) -> str | None:
    """``[Название N: исполнитель]`` when the whole line is a section label, else None.

    A label is a dictionary word in matching brackets, or without brackets but ending in a
    colon ("Припев:"); "(ooh-ooh)" or "Chorus girls are dancing" are sung and stay."""
    m = _SECTION.match(line)
    if m is None:
        return None
    o, c = m["open"], m["close"]
    if o or c:
        if not (o and c and _PAIRS[o] == c):
            return None
    elif not (m["colon"] or m["who"] is not None):
        return None
    name = next(n for n, rx in _CANON.items() if rx.match(m["label"].replace("  ", " ")))
    out = name + (f" {m['num']}" if m["num"] else "") + (f" ×{m['times']}" if m["times"] else "")
    who = (m["who"] or "").strip()
    return f"[{out}: {who}]" if who else f"[{out}]"


def _asian(lines: list[str]) -> bool:
    sung = [
        ln
        for ln in lines
        if ln.strip() and section_label(ln) is None and not _CJK_CREDIT_LINE.match(ln)
    ]
    if not sung:
        return False
    return sum(1 for ln in sung if _CJK.search(ln)) / len(sung) >= _ASIAN_SHARE


def _clean_line(line: str, asian: bool) -> str | None:
    """One sung line cleaned, "" for a blank line, None when the line is dropped."""
    if not line.strip():
        return ""
    if _CJK_CREDIT_LINE.match(line) or any(rx.match(line) for rx in _JUNK):
        return None
    if not asian and _CJK.search(line):
        return None
    if (label := section_label(line)) is not None:
        return label
    return line.rstrip()


def _normalize(text: str) -> str:
    return text.replace("\r\n", "\n").replace("\r", "\n")


def sanitize_lyrics(text: str | None) -> str | None:
    """Provider artifacts out, lyrics untouched. ``None``/empty passes through.

    Returns ``None`` when nothing is left, so callers keep their existing
    "no lyrics" fallbacks.
    """
    if not text:
        return text
    raw = [_TIMESTAMP.sub("", ln) for ln in _normalize(text).split("\n")]
    asian = _asian(raw)
    first = next((i for i, ln in enumerate(raw) if ln.strip()), None)
    if first is not None and _HEADER.match(raw[first]) and section_label(raw[first]) is None:
        raw[first] = ""
    kept = [c for ln in raw if (c := _clean_line(ln, asian)) is not None]
    while kept and not kept[-1].strip():
        kept.pop()
    if kept:
        kept[-1] = _TRAILING_EMBED.sub("", kept[-1]).rstrip()
    cleaned = _BLANK_RUN.sub("\n\n", "\n".join(kept)).strip()
    return cleaned or None


def sanitize_lrc(lrc: str | None) -> str | None:
    """The same rules for synced lyrics, timestamps kept: id tags (``[ar:…]``) and lines
    without a stamp dropped, a stamped line whose words are junk dropped, a stamped empty
    line (an instrumental gap) kept. ``None`` when no sung line is left."""
    if not lrc:
        return None
    timed: list[tuple[str, str]] = []
    for ln in _normalize(lrc).split("\n"):
        if _LRC_ID_TAG.match(ln):
            continue
        m = _LRC_STAMPS.match(ln)
        if m:
            timed.append((m[1].replace(" ", ""), m[2].strip()))
    asian = _asian([words for _, words in timed])
    out: list[str] = []
    sung = 0
    for stamps, words in timed:
        c = _clean_line(words, asian)
        if c is None:
            continue
        sung += bool(c)
        out.append(f"{stamps} {c}" if c else stamps)
    return "\n".join(out) if sung else None


def lrc_text(lrc: str) -> str:
    """The words of synced lyrics, one line each (for a source that gives no plain text)."""
    return "\n".join(
        m[2].strip() for ln in _normalize(lrc).split("\n") if (m := _LRC_STAMPS.match(ln))
    ).strip()

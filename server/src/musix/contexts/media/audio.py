"""Loudness (EBU R128) and renditions (spec §5.4), run by the `media` worker queue.

All tiers of a file live under <media>/m/<sha[:2]>/<sha>/ so nginx serves them by path:
  lossless.<ext>, a symlink to the original (the file itself is never copied), and
  lossless_compat.<ext> where a client cannot play the original (ALAC, Dolby/DTS).
  The lossy high (AAC 320) / economy (AAC 128) tiers were dropped on 2026-10-12 (the
  owner: one copy of each song, the original, on every network).
"""

from __future__ import annotations

import asyncio
import re
from dataclasses import dataclass
from pathlib import Path

# Codecs every client decodes natively; anything else gets a lossless_compat rendition.
NATIVE_LOSSLESS = {"flac", "mp3", "aac"}
DOLBY_DTS = {"ac3", "eac3", "dts", "truehd", "mlp"}
# The service's absolute loudness: the median of the owner's library (7272 files,
# measured 2026-10-02; the middle 70% sit between −13.5 and −7.2 LUFS). It was −14
# (the streaming norm), but this library is mastered loud: the median track lost ~5 dB,
# and the quiet ones could not be raised to compensate (a typical true peak is +0.4 dBTP,
# so there's no headroom). Everything played quieter. Now the loud tracks come down to
# the library's typical level, and that level stays where it was.
TARGET_LUFS = -9.2


@dataclass
class Loudness:
    lufs: float
    true_peak: float
    lra: float


async def run(*args: str, limit_s: float = 1800) -> str:
    proc = await asyncio.create_subprocess_exec(
        *args, stdout=asyncio.subprocess.PIPE, stderr=asyncio.subprocess.PIPE
    )
    out, err = await asyncio.wait_for(proc.communicate(), timeout=limit_s)
    if proc.returncode != 0:
        raise RuntimeError(f"{args[0]} failed: {err.decode(errors='replace')[-300:]}")
    return (out + err).decode(errors="replace")


async def loudness(src: Path) -> Loudness:
    log = await run(
        "ffmpeg",
        "-nostdin",
        "-hide_banner",
        "-nostats",
        "-protocol_whitelist",
        "file",
        "-i",
        str(src),
        "-map",
        "0:a:0",
        "-filter:a",
        "ebur128=peak=true",
        "-f",
        "null",
        "-",
    )
    summary = log[log.rfind("Summary:") :]

    def get(pat: str) -> float:
        m = re.search(pat, summary, re.S)
        if m is None:
            raise RuntimeError(f"ebur128 summary lacks {pat!r}")
        return float(m.group(1))

    return Loudness(
        lufs=get(r"I:\s+(-?[\d.]+) LUFS"),
        lra=get(r"LRA:\s+(-?[\d.]+) LU"),
        true_peak=get(r"True peak:\s+Peak:\s+(-?[\d.]+|-inf) dBFS"),
    )


def gains(lufs: float | None, true_peak: float | None) -> float | None:
    """dB to apply for TARGET_LUFS. Attenuation freely; a boost only within the true-peak
    headroom (to −1 dBTP), so normalization never clips."""
    if lufs is None:
        return None
    g = TARGET_LUFS - lufs
    if g > 0 and true_peak is not None:
        g = min(g, max(0.0, -1.0 - true_peak))
    return round(g, 2)


def tier_dir(media_dir: Path, sha: str) -> Path:
    return media_dir / "m" / sha[:2] / sha


def _rate(sample_rate: int | None) -> str:
    return "48000" if sample_rate and sample_rate % 48000 == 0 else "44100"


async def encode_aac(src: Path, dst: Path, kbps: int, sample_rate: int | None) -> None:
    tmp = dst.with_suffix(".tmp.m4a")
    await run(
        "ffmpeg",
        "-nostdin",
        "-v",
        "error",
        "-y",
        "-protocol_whitelist",
        "file",
        "-i",
        str(src),
        "-map",
        "0:a:0",
        "-vn",
        "-c:a",
        "aac",
        "-b:a",
        f"{kbps}k",
        "-ac",
        "2",
        "-ar",
        _rate(sample_rate),
        "-movflags",
        "+faststart",
        str(tmp),
    )
    tmp.replace(dst)  # atomic: a half-written rendition is never visible


async def encode_flac(src: Path, dst: Path) -> None:
    tmp = dst.with_suffix(".tmp.flac")
    await run(
        "ffmpeg",
        "-nostdin",
        "-v",
        "error",
        "-y",
        "-protocol_whitelist",
        "file",
        "-i",
        str(src),
        "-map",
        "0:a:0",
        "-vn",
        "-c:a",
        "flac",
        str(tmp),
    )
    tmp.replace(dst)


def compat_kind(codec: str | None) -> str | None:
    """Which lossless_compat rendition a codec needs: FLAC for ALAC (the web), AAC for
    Dolby/DTS (v1's 2026-09-28 decision); None when the original plays everywhere."""
    if codec in NATIVE_LOSSLESS or codec is None:
        return None
    if codec == "alac":
        return "flac"
    return "aac"

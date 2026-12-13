"""Lightweight browser Proof-of-Work challenge for open public registration.

Prevents unattended script mass-signup without requiring outbound email or third-party
CAPTCHA services. One challenge token can be spent only once within its TTL.
"""

from __future__ import annotations

import hashlib
import hmac
import secrets
import time
from threading import Lock

DIFFICULTY = 18  # ~262k SHA-256 checks (~120-350 ms in a modern browser)
TTL_S = 300

_lock = Lock()
_spent: dict[str, int] = {}


def _sign(secret: bytes, payload: str) -> str:
    return hmac.new(secret, payload.encode(), hashlib.sha256).hexdigest()


def _leading_zero_bits(digest: bytes) -> int:
    bits = 0
    for b in digest:
        if b == 0:
            bits += 8
        else:
            bits += 8 - b.bit_length()
            break
    return bits


def issue(secret: bytes, *, now_ts: int | None = None) -> tuple[str, int, int]:
    """Return `(token, difficulty, expires_in_s)`."""
    ts = int(now_ts if now_ts is not None else time.time())
    exp = ts + TTL_S
    rnd = secrets.token_hex(12)
    payload = f"{exp}.{rnd}"
    sig = _sign(secret, payload)
    return f"{payload}.{sig}", DIFFICULTY, TTL_S


def verify(
    secret: bytes,
    token: str | None,
    nonce: str | None,
    *,
    now_ts: int | None = None,
) -> bool:
    """Validate signature, expiration, single-use replay guard, and SHA-256 zero bits."""
    if not token or not nonce or len(nonce) > 64:
        return False
    parts = token.split(".")
    if len(parts) != 3:
        return False
    exp_s, rnd, sig = parts
    if not exp_s.isdigit() or not rnd:
        return False
    ts = int(now_ts if now_ts is not None else time.time())
    exp = int(exp_s)
    if exp < ts or exp > ts + TTL_S + 60:
        return False
    expected_sig = _sign(secret, f"{exp_s}.{rnd}")
    if not hmac.compare_digest(sig, expected_sig):
        return False
    digest = hashlib.sha256(f"{token}:{nonce}".encode()).digest()
    if _leading_zero_bits(digest) < DIFFICULTY:
        return False
    with _lock:
        expired = [k for k, v in _spent.items() if v < ts]
        for k in expired:
            _spent.pop(k, None)
        if sig in _spent:
            return False
        _spent[sig] = exp
    return True

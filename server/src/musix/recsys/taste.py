"""The listener's own taste in sound (sound-presets design §4): a logistic regression on the
library's z-scored `sound_profiles.feat`, label = heard to the end (1) or quickly skipped
(0), fitted nightly with `stream:regions`.

It is trusted only when it predicts the future: the last 20 % of the decisive listens (by
time) are held out, and the model is kept only if its AUC there reaches `MIN_AUC`; the
kept weights are then refitted on everything. A listener whose skips do not follow the
sound (a small or shared library) gets no model, and the stream behaves as before.

Pure numpy: a few thousand rows of 34 features fit in milliseconds."""

from __future__ import annotations

from collections.abc import Sequence

import numpy as np

MIN_LABELS, MIN_EACH, HOLDOUT = 200, 30, 0.2
MIN_AUC = 0.56  # the owner's held-out AUC was 0.60 (first listens 0.64); chance is 0.50
L2, ITERS, LR = 1.0, 300, 0.5


def _sigmoid(x: np.ndarray) -> np.ndarray:
    out: np.ndarray = 1.0 / (1.0 + np.exp(-np.clip(x, -30, 30)))
    return out


def _fit(X: np.ndarray, y: np.ndarray, w: np.ndarray) -> np.ndarray:
    """Weighted L2 logistic regression by gradient descent; returns [coef..., bias]."""
    n, d = X.shape
    theta = np.zeros(d + 1)
    ws = w / w.sum()
    for _ in range(ITERS):
        p = _sigmoid(X @ theta[:d] + theta[d])
        g = p - y
        grad = np.empty(d + 1)
        grad[:d] = X.T @ (ws * g) + L2 * theta[:d] / n
        grad[d] = float(ws @ g)
        theta -= LR * grad
    return theta


def auc(y: np.ndarray, s: np.ndarray) -> float:
    """ROC AUC by ranks (ties averaged)."""
    order = np.argsort(s, kind="mergesort")
    ranks = np.empty(len(s))
    ranks[order] = np.arange(1, len(s) + 1)
    for v in np.unique(s):  # average tied ranks
        m = s == v
        if m.sum() > 1:
            ranks[m] = ranks[m].mean()
    pos = y == 1
    n1, n0 = int(pos.sum()), int((~pos).sum())
    if not n1 or not n0:
        return 0.5
    return float((ranks[pos].sum() - n1 * (n1 + 1) / 2) / (n1 * n0))


def fit(
    Z: np.ndarray, rows: Sequence[int], labels: Sequence[int]
) -> tuple[np.ndarray, float] | None:
    """`rows[i]` is the library row of the i-th decisive listen (time order), `labels[i]`
    1 for a full hearing, 0 for a quick skip. Returns (theta, held-out AUC) or None when
    there is too little to learn from. Each track weighs the same in total, so a song on
    repeat does not become the taste."""
    if len(rows) < MIN_LABELS:
        return None
    r = np.asarray(rows, int)
    y = np.asarray(labels, float)
    if min(int(y.sum()), int(len(y) - y.sum())) < MIN_EACH:
        return None
    X = Z[r].astype(np.float64)
    cut = int(len(r) * (1 - HOLDOUT))

    def weights(rr: np.ndarray) -> np.ndarray:
        _, inv, cnt = np.unique(rr, return_inverse=True, return_counts=True)
        out: np.ndarray = 1.0 / cnt[inv]
        return out

    head = _fit(X[:cut], y[:cut], weights(r[:cut]))
    held = auc(y[cut:], X[cut:] @ head[:-1] + head[-1])
    return _fit(X, y, weights(r)), held


def scores(Z: np.ndarray, theta: np.ndarray) -> np.ndarray:
    """P(heard to the end) for every library row."""
    out: np.ndarray = _sigmoid(Z.astype(np.float64) @ theta[:-1] + theta[-1]).astype(np.float32)
    return out

"""ml-sound without models: the guard's decision and the HTTP surface over a fake runner
(spec sound-engine §5, §6.2)."""

from __future__ import annotations

import pytest
from fastapi.testclient import TestClient

from musix_sound import guard
from musix_sound.app import create_app
from musix_sound.batch import Batch


@pytest.mark.parametrize(
    ("kind", "cpu", "gpu", "ok"),
    [
        ("gpu", 0.10, 0.99, True),  # the GPU item minds only the rest of the CPU
        ("gpu", 0.50, 0.00, False),  # a transcode or another service is busy: wait
        ("cpu", 0.99, 0.05, True),  # the CPU track minds only the GPU
        ("cpu", 0.00, 0.60, False),  # llama-server or ml is on the card: wait
    ],
)
def test_guard_never_lets_the_two_lanes_overlap(kind: str, cpu: float, gpu: float, ok: bool) -> None:
    assert guard.may_start(kind, cpu, gpu) is ok


class FakeRunner:
    def __init__(self) -> None:
        self.current: Batch | None = None
        self.last: Batch | None = None

    def start(self, b: Batch) -> None:
        self.current = b


def test_one_batch_at_a_time_and_paths_stay_in_the_media_roots() -> None:
    r = FakeRunner()
    c = TestClient(create_app(r))  # type: ignore[arg-type]
    item = {"id": "0a1b", "path": "/mnt/data/music/a.flac"}

    bad = c.post("/v1/batches", json={"items": [{**item, "path": "/mnt/data/music/../../etc/passwd"}]})
    assert bad.status_code == 400
    assert c.post("/v1/batches", json={"items": [{**item, "path": "/etc/passwd"}]}).status_code == 400

    first = c.post("/v1/batches", json={"items": [item]})
    assert first.status_code == 202
    bid = first.json()["batch_id"]
    busy = c.post("/v1/batches", json={"items": [item]})
    assert busy.status_code == 409 and busy.json()["batch_id"] == bid
    assert c.get("/health").json()["batch"] == bid

    assert r.current is not None
    r.current.done.append({"id": "0a1b", "measures": {}})
    v = c.get(f"/v1/batches/{bid}", params={"since": 0}).json()
    assert [d["id"] for d in v["done"]] == ["0a1b"]
    assert c.get(f"/v1/batches/{bid}", params={"since": 1}).json()["done"] == []
    assert c.get("/v1/batches/nope").status_code == 404


def test_a_full_card_is_refused_before_any_work(tmp_path, monkeypatch) -> None:
    """2026-12-26: separation ran for eight minutes, then the last stage had no room."""
    from musix_sound import batch as B

    monkeypatch.setattr(B.G, "nvml_ok", lambda: True)
    monkeypatch.setattr(B.G, "gpu_free_mb", lambda: 4000)
    monkeypatch.setattr(B, "Stages", lambda *a, **k: (_ for _ in ()).throw(AssertionError("work started")))
    r = B.Runner(str(tmp_path), str(tmp_path / "s"), str(tmp_path / "e"), "cuda")
    b = B.Batch([B.BatchItem(id="a", path="/a.flac")])
    assert r._gpu_phase(b) == []
    assert b.failed[0]["retryable"] and b.failed[0]["error"].startswith("vram: 4000 MB free, struct")


def _threads() -> int:
    import numpy as np

    np.ones((600, 600)) @ np.ones((600, 600))
    with open("/proc/self/status") as f:
        return next(int(ln.split()[1]) for ln in f if ln.startswith("Threads:"))


def test_a_measuring_worker_has_one_thread(monkeypatch, tmp_path) -> None:
    """Four workers with a BLAS pool each spent their time spinning (2026-12-26)."""
    import multiprocessing
    import os
    from concurrent.futures import ProcessPoolExecutor

    from musix_sound import batch as B

    monkeypatch.setenv("NUMBA_CACHE_DIR", str(tmp_path))
    monkeypatch.delenv("OPENBLAS_NUM_THREADS", raising=False)
    ctx = multiprocessing.get_context("spawn")
    with B._one_thread(), ProcessPoolExecutor(1, mp_context=ctx, initializer=B._pool_init) as ex:
        assert ex.submit(_threads).result() == 1
    assert "OPENBLAS_NUM_THREADS" not in os.environ

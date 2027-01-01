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
    monkeypatch.setattr(B.G, "gpu_free_mb", lambda: 2000)
    monkeypatch.setattr(B, "Stages", lambda *a, **k: (_ for _ in ()).throw(AssertionError("work started")))
    r = B.Runner(str(tmp_path), str(tmp_path / "s"), str(tmp_path / "e"), "cuda")
    b = B.Batch([B.BatchItem(id="a", path="/a.flac")])
    assert r._gpu_phase(b) == []
    assert b.failed[0]["retryable"] and b.failed[0]["error"].startswith("vram: 2000 MB free, struct")


def _fake_measure(src: str, work: str, lrc: str | None) -> tuple[dict, bytes, bytes, int]:
    """A long song kills its worker when another is measured next to it, a broken one always."""
    import os
    import time
    from pathlib import Path

    here = Path(src).parent / f"{os.getpid()}.on"
    here.touch()
    try:
        time.sleep(0.3)
        others = sum(Path(f"/proc/{f.stem}").exists() for f in here.parent.glob("*.on")) - 1
        if src.endswith("broken") or (src.endswith("long") and others):
            os._exit(9)
    finally:
        here.unlink(missing_ok=True)
    return {"src": src}, b"", b"", 1


def _cpu_phase(tmp_path, monkeypatch, names: list[str], mb: int, ram: int):  # type: ignore[no-untyped-def]
    from musix_sound import batch as B

    monkeypatch.setenv("NUMBA_CACHE_DIR", str(tmp_path / "numba"))
    monkeypatch.setattr(B, "_measure_one", _fake_measure)
    monkeypatch.setattr(B, "_need_mb", lambda work: mb)
    monkeypatch.setattr(B.G, "ram_free_mb", lambda: ram)
    r = B.Runner("", str(tmp_path / "s"), "", "cpu")
    monkeypatch.setattr(r.guard, "wait", lambda kind: None)
    b = B.Batch([B.BatchItem(id=n, path=str(tmp_path / n)) for n in names])
    r._cpu_phase(b, [B.Item(n, str(tmp_path / n), "") for n in names])
    return b


def test_a_killed_worker_costs_only_its_own_song(tmp_path, monkeypatch) -> None:
    """483 songs failed because a neighbour in the pool ran out of memory (2026-12-31)."""
    b = _cpu_phase(tmp_path, monkeypatch, ["a", "long", "broken", "c"], mb=1, ram=10_000)
    assert sorted(d["id"] for d in b.done) == ["a", "c", "long"]
    assert [f["id"] for f in b.failed] == ["broken"]


def test_songs_that_do_not_fit_together_are_measured_apart(tmp_path, monkeypatch) -> None:
    from musix_sound import batch as B

    alone = []
    monkeypatch.setattr(B.log, "warning", lambda *a: alone.append(a))
    b = _cpu_phase(tmp_path, monkeypatch, ["a", "long"], mb=6000, ram=10_000)
    assert sorted(d["id"] for d in b.done) == ["a", "long"] and not b.failed
    assert not alone  # the pool never died: they did not meet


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

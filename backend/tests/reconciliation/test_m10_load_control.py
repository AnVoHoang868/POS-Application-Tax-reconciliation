"""M10-4: file read inside the analysis slot, bounded waiting line (429), analysis timeout, gate per event loop."""
from __future__ import annotations

import asyncio
import gc
import threading
import uuid

import pytest

from app.core.errors import AppError
from app.modules.reconciliation import importer
from app.modules.reconciliation.importer import ImportRequest, _analyze_in_slot, _gate


class Probe:
    """A data loader and a fake analysis that record what happened and can be held open."""

    def __init__(self):
        self.loaded = 0
        self.started = 0
        self.release = threading.Event()
        self.finished = 0

    async def loader(self) -> bytes:
        self.loaded += 1
        return b"data"

    def analyze(self, data, account_number, override, saved=None):
        self.started += 1
        self.release.wait(5)
        self.finished += 1
        return "analysis-result"


def request_for(probe: Probe) -> ImportRequest:
    return ImportRequest(account_id=uuid.uuid4(), data_loader=probe.loader, import_batch_id=None,
                         override=None, dry_run=True)


@pytest.fixture
def probe(monkeypatch):
    p = Probe()
    monkeypatch.setattr(importer, "analyze", p.analyze)
    yield p
    p.release.set()


async def wait_until(predicate, timeout=3.0):
    loop = asyncio.get_running_loop()
    end = loop.time() + timeout
    while not predicate():
        assert loop.time() < end, "condition not reached"
        await asyncio.sleep(0.01)


async def test_limits_are_the_agreed_ones():
    assert importer.MAX_PARALLEL_ANALYSES == 2
    assert importer.MAX_QUEUED_ANALYSES >= 1 and importer.ANALYSIS_TIMEOUT_SECONDS > 0


async def test_a_normal_analysis_returns_and_frees_its_slot(probe):
    probe.release.set()
    assert await _analyze_in_slot(request_for(probe), "123") == "analysis-result"
    assert not _gate().saturated


async def test_the_file_is_read_only_after_a_slot_is_free(probe):
    running = [asyncio.create_task(_analyze_in_slot(request_for(probe), None)) for _ in range(2)]
    await wait_until(lambda: probe.started == 2)
    waiting_probe = Probe()
    waiting = asyncio.create_task(_analyze_in_slot(request_for(waiting_probe), None))
    await asyncio.sleep(0.2)
    assert probe.loaded == 2 and waiting_probe.loaded == 0     # the third request holds no file bytes yet
    probe.release.set()
    await asyncio.gather(*running)
    waiting_probe.release.set()
    await waiting
    assert waiting_probe.loaded == 1


async def test_a_full_waiting_line_answers_429(probe, monkeypatch):
    monkeypatch.setattr(importer, "MAX_QUEUED_ANALYSES", 2)
    held = [asyncio.create_task(_analyze_in_slot(request_for(probe), None)) for _ in range(2)]
    await wait_until(lambda: probe.started == 2)
    queued = [asyncio.create_task(_analyze_in_slot(request_for(Probe()), None)) for _ in range(2)]
    await asyncio.sleep(0.1)
    with pytest.raises(AppError) as exc:
        await _analyze_in_slot(request_for(probe), None)
    assert (exc.value.code, exc.value.status_code) == ("RATE_LIMITED", 429)
    assert exc.value.details == {"reason": "IMPORT_QUEUE_FULL"}
    assert probe.loaded == 2                                   # the rejected request never read its file
    for task in queued:
        task.cancel()
    probe.release.set()
    await asyncio.gather(*held, *queued, return_exceptions=True)


async def test_a_cancelled_waiter_does_not_leak_queue_room(probe, monkeypatch):
    monkeypatch.setattr(importer, "MAX_QUEUED_ANALYSES", 1)
    held = [asyncio.create_task(_analyze_in_slot(request_for(probe), None)) for _ in range(2)]
    await wait_until(lambda: probe.started == 2)
    for _ in range(3):
        waiter = asyncio.create_task(_analyze_in_slot(request_for(Probe()), None))
        await asyncio.sleep(0.05)
        waiter.cancel()
        await asyncio.gather(waiter, return_exceptions=True)
    assert _gate().waiting == 0
    probe.release.set()
    await asyncio.gather(*held)


async def test_timeout_is_422_and_the_slot_is_freed_only_when_the_thread_ends(probe, monkeypatch):
    monkeypatch.setattr(importer, "ANALYSIS_TIMEOUT_SECONDS", 0.1)
    with pytest.raises(AppError) as exc:
        await _analyze_in_slot(request_for(probe), None)
    assert (exc.value.code, exc.value.status_code) == ("IMPORT_FILE_INVALID", 422)
    assert exc.value.details == {"reason": "ANALYSIS_TIMEOUT"}
    assert probe.started == 1 and probe.finished == 0
    assert _gate().running == 1      # the stuck thread still owns its slot
    probe.release.set()
    await wait_until(lambda: _gate().running == 0)
    assert probe.finished == 1


async def test_two_timed_out_threads_block_new_analyses_until_they_end(probe, monkeypatch):
    monkeypatch.setattr(importer, "ANALYSIS_TIMEOUT_SECONDS", 0.1)
    for _ in range(2):
        with pytest.raises(AppError):
            await _analyze_in_slot(request_for(probe), None)
    assert _gate().saturated                             # parallelism is still bounded by real threads
    fresh = Probe()
    fresh.release.set()
    task = asyncio.create_task(_analyze_in_slot(request_for(fresh), None))
    await asyncio.sleep(0.2)
    assert not task.done() and fresh.loaded == 0
    probe.release.set()
    assert await task == "analysis-result"


async def test_loader_error_frees_the_slot(probe):
    async def failing():
        raise AppError("IMPORT_FILE_TOO_LARGE", "too big", 413)

    request = ImportRequest(account_id=uuid.uuid4(), data_loader=failing, import_batch_id=None,
                            override=None, dry_run=True)
    with pytest.raises(AppError):
        await _analyze_in_slot(request, None)
    assert not _gate().saturated and _gate().running == 0


def test_each_event_loop_gets_its_own_gate_and_closed_loops_are_dropped():
    gates = []

    async def grab():
        gates.append(_gate())
        assert _gate() is gates[-1]

    for _ in range(2):
        loop = asyncio.new_event_loop()
        loop.run_until_complete(grab())
        loop.close()
        del loop
    assert gates[0] is not gates[1]
    before = len(importer._gates)
    del gates
    gc.collect()
    assert len(importer._gates) <= before
    assert not any(lp.is_closed() for lp in importer._gates.keys())


async def test_waiters_run_once_the_holders_finish_and_running_never_exceeds_the_cap(probe):
    held = [asyncio.create_task(_analyze_in_slot(request_for(probe), None)) for _ in range(2)]
    await wait_until(lambda: probe.started == 2)
    waiters = [asyncio.create_task(_analyze_in_slot(request_for(probe), None)) for _ in range(4)]
    await wait_until(lambda: _gate().waiting == 4)
    assert _gate().running == 2 and probe.started == 2          # nobody ran past the cap
    probe.release.set()
    assert await asyncio.gather(*held, *waiters) == ["analysis-result"] * 6
    assert _gate().running == 0 and _gate().waiting == 0 and probe.started == 6


# ------------------------------------------------------------------ R2-02: one analysis per store
async def test_one_store_cannot_hold_more_than_one_analysis(probe):
    store = uuid.uuid4()
    first = asyncio.create_task(_analyze_in_slot(request_for(probe), None, store_id=store))
    await wait_until(lambda: probe.started == 1)
    with pytest.raises(AppError) as exc:
        await _analyze_in_slot(request_for(Probe()), None, store_id=store)
    assert (exc.value.code, exc.value.status_code) == ("RATE_LIMITED", 429)
    assert exc.value.details == {"reason": "IMPORT_STORE_BUSY"}
    # another store is not affected
    other = Probe()
    other.release.set()
    assert await _analyze_in_slot(request_for(other), None, store_id=uuid.uuid4()) == "analysis-result"
    probe.release.set()
    await first
    assert store not in _gate().stores


async def test_store_claim_is_kept_until_a_timed_out_thread_really_ends(probe, monkeypatch):
    monkeypatch.setattr(importer, "ANALYSIS_TIMEOUT_SECONDS", 0.1)
    store = uuid.uuid4()
    with pytest.raises(AppError) as exc:
        await _analyze_in_slot(request_for(probe), None, store_id=store)
    assert exc.value.details == {"reason": "ANALYSIS_TIMEOUT"}
    with pytest.raises(AppError) as busy:
        await _analyze_in_slot(request_for(Probe()), None, store_id=store)
    assert busy.value.details == {"reason": "IMPORT_STORE_BUSY"}
    probe.release.set()
    await wait_until(lambda: store not in _gate().stores)


async def test_store_claim_is_freed_after_loader_error_and_cancelled_wait(probe):
    store = uuid.uuid4()

    async def failing():
        raise AppError("IMPORT_FILE_TOO_LARGE", "too big", 413)

    bad = ImportRequest(account_id=uuid.uuid4(), data_loader=failing, import_batch_id=None, override=None, dry_run=True)
    with pytest.raises(AppError):
        await _analyze_in_slot(bad, None, store_id=store)
    assert store not in _gate().stores
    held = [asyncio.create_task(_analyze_in_slot(request_for(probe), None)) for _ in range(2)]
    await wait_until(lambda: probe.started == 2)
    waiter = asyncio.create_task(_analyze_in_slot(request_for(Probe()), None, store_id=store))
    await wait_until(lambda: _gate().waiting == 1)
    assert store in _gate().stores
    waiter.cancel()
    await asyncio.gather(waiter, return_exceptions=True)
    assert store not in _gate().stores
    probe.release.set()
    await asyncio.gather(*held)

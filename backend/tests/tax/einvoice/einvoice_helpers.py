"""Helpers for the e-invoice tests: scriptable fake provider, in-process mock loader, shop setup."""
from __future__ import annotations

import asyncio
import importlib
import importlib.util
import os
import random
import sys
import uuid
from collections import deque
from dataclasses import dataclass, field
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Any

import httpx
import pytest

from app.modules.tax.einvoice.http_provider import HttpEinvoiceProvider
from app.modules.tax.einvoice.provider import (
    ProviderOk, ProviderRejected, ProviderResult, ProviderTransient, RegistrationOk,
)
from tests.helpers import db_execute
from tests.returns.return_helpers import item, make_product, new_shop, pay, sell

MOCK_KEY = "test-mock-key"
NOW = datetime(2026, 11, 16, 3, 0, 0, tzinfo=timezone.utc)


def utcnow() -> datetime:
    return datetime.now(timezone.utc)


@dataclass
class Call:
    op: str
    key: uuid.UUID | None
    payload: dict
    ref: str | None = None


@dataclass
class FakeProvider:
    """Scriptable provider. `script` items are consumed one per write call:
    a ProviderTransient/ProviderRejected is returned WITHOUT storing anything (request never arrived);
    "LOST" stores the document, then answers ProviderTransient (answer lost, like a timeout after processing).
    Like a real provider it dedupes by Idempotency-Key. `receive_only` answers RECEIVED instead of ISSUED."""
    script: deque = field(default_factory=deque)
    calls: list[Call] = field(default_factory=list)
    stored: dict[uuid.UUID, ProviderOk] = field(default_factory=dict)
    receive_only: bool = False
    delay: float = 0.0
    status_answers: dict[str, ProviderResult] = field(default_factory=dict)
    listing: list[dict] = field(default_factory=list)  # answer of list_issued
    listed_with: list[str] = field(default_factory=list)  # tax codes list_issued was asked for
    _counter: int = 0
    tag: str = field(default_factory=lambda: uuid.uuid4().hex[:8])  # refs must be unique across tests (shared DB)

    def ref(self, n: int) -> str:
        return f"FAKE-{self.tag}-{n}"

    def will(self, *items: Any) -> None:
        self.script.extend(items)

    def _new(self, key: uuid.UUID | None) -> ProviderOk:
        self._counter += 1
        n = self._counter
        if self.receive_only:
            ok = ProviderOk("RECEIVED", self.ref(n))
        else:
            ok = ProviderOk("ISSUED", self.ref(n), "FK26", n, f"CODE-{self.tag}-{n}", utcnow())
        if key is not None:
            self.stored[key] = ok
        return ok

    async def _answer(self, op: str, key: uuid.UUID | None, payload: dict, ref: str | None = None) -> ProviderResult:
        self.calls.append(Call(op, key, payload, ref))
        if self.delay:
            await asyncio.sleep(self.delay)
        step = self.script.popleft() if self.script else None
        if isinstance(step, Exception):
            raise step
        if isinstance(step, (ProviderTransient, ProviderRejected)):
            return step
        if key in self.stored:
            result = self.stored[key]
        else:
            result = self._new(key)
        return ProviderTransient("timeout") if step == "LOST" else result

    async def aclose(self):
        return None

    async def register(self, store_tax_code, payload):
        self.calls.append(Call("register", None, {"tax_code": store_tax_code, **payload}))
        return RegistrationOk("FAKE-REG", utcnow())

    async def issue(self, payload, idempotency_key):
        return await self._answer("issue", idempotency_key, payload)

    async def adjust(self, original_ref, payload, idempotency_key):
        return await self._answer("adjust", idempotency_key, payload, original_ref)

    async def replace(self, original_ref, payload, idempotency_key):
        return await self._answer("replace", idempotency_key, payload, original_ref)

    async def notify_error(self, original_ref, payload, idempotency_key):
        return await self._answer("notify_error", idempotency_key, payload, original_ref)

    async def status(self, provider_ref):
        if provider_ref in self.status_answers:
            return self.status_answers[provider_ref]
        return ProviderOk("ISSUED", provider_ref, "FK26", 1, f"CODE-{provider_ref}", utcnow())

    async def list_issued(self, store_tax_code, start, end, limit=5000):
        self.listed_with.append(store_tax_code)
        return list(self.listing)

    def ops(self, op: str) -> list[Call]:
        return [c for c in self.calls if c.op == op]


# --- the real mock, in-process -------------------------------------------------------------------------------

def _mock_root() -> Path:
    # host: <repo>/backend/tests/tax/einvoice -> parents[4] = repo; container: /app/tests/tax/einvoice -> "/"
    return Path(__file__).resolve().parents[4] / "einvoice-mock"


def load_mock_modules():
    """Import the mock's `app` package under another name (the backend has its own `app`)."""
    root = _mock_root()
    if not (root / "app" / "__init__.py").exists():
        if os.environ.get("SKIP_MOCK_TESTS") == "1":  # explicit opt-out only: a missing mock must not hide failures
            pytest.skip("einvoice-mock không có trong môi trường chạy test (SKIP_MOCK_TESTS=1)")
        pytest.fail(f"Không thấy einvoice-mock tại {root}; mount thư mục này hoặc đặt SKIP_MOCK_TESTS=1 để bỏ qua")
    name = "einvoice_mock_pkg"
    os.environ.setdefault("MOCK_ALLOW_DEV_KEY", "1")  # the mock builds its app at import; the dev key is allowed in tests
    if name not in sys.modules:
        spec = importlib.util.spec_from_file_location(
            name, root / "app" / "__init__.py", submodule_search_locations=[str(root / "app")])
        module = importlib.util.module_from_spec(spec)
        sys.modules[name] = module
        spec.loader.exec_module(module)
    return (importlib.import_module(f"{name}.main"), importlib.import_module(f"{name}.runtime"),
            importlib.import_module(f"{name}.db"))


class _ForwardThenTimeout(httpx.AsyncBaseTransport):
    """Delivers requests to the mock, then raises ReadTimeout for the first `lose_next` answers (lost response)."""

    def __init__(self, inner: httpx.AsyncBaseTransport):
        self.inner, self.lose_next = inner, 0

    async def handle_async_request(self, request: httpx.Request) -> httpx.Response:
        response = await self.inner.handle_async_request(request)
        if self.lose_next and request.method == "POST" and request.url.path.startswith("/v1/invoices"):
            self.lose_next -= 1
            await response.aread()
            raise httpx.ReadTimeout("simulated lost answer", request=request)
        return response


@dataclass
class InProcessMock:
    provider: HttpEinvoiceProvider
    http: httpx.AsyncClient
    transport: _ForwardThenTimeout
    runtime: Any

    async def faults(self, **profile) -> None:
        res = await self.http.put("/v1/admin/fault-profile", json=profile, headers={"X-Api-Key": MOCK_KEY})
        assert res.status_code == 200, res.text

    async def invoices(self, **params) -> list[dict]:
        res = await self.http.get("/v1/invoices", params=params, headers={"X-Api-Key": MOCK_KEY})
        assert res.status_code == 200, res.text
        return res.json()["items"]


async def make_mock(tmp_path, api_key: str = MOCK_KEY) -> InProcessMock:
    main, runtime_mod, db_mod = load_mock_modules()
    runtime = runtime_mod.Runtime(db=db_mod.Database(str(tmp_path / "mock.db")), api_key=MOCK_KEY,
                                  rng=random.Random(7))

    async def no_sleep(_seconds: float) -> None:
        return None

    runtime.sleep = no_sleep
    transport = _ForwardThenTimeout(httpx.ASGITransport(app=main.create_app(runtime)))
    http = httpx.AsyncClient(transport=transport, base_url="http://mock")
    return InProcessMock(HttpEinvoiceProvider("http://mock", api_key, client=http), http, transport, runtime)


# --- store and data setup --------------------------------------------------------------------------------------

def new_tax_code() -> str:
    return f"03{random.randint(10_000_000, 99_999_999)}"


async def shop_with_tax_code(client, *, cash: int = 100_000_000) -> dict:
    shop = await new_shop(client, cash_opening=cash)
    shop["tax_code"] = new_tax_code()
    await db_execute("UPDATE stores SET tax_code = :t, address = :a, name = :n WHERE id = :s",
                     t=shop["tax_code"], a="1 Lê Lợi, Hà Nội", n="Hộ kinh doanh Test", s=shop["store_id"])
    return shop


async def register_directly(store_id: str, registered_at: datetime | None = None) -> datetime:
    """Mark the store as registered (ACCEPTED) without calling any provider; default: one hour ago."""
    at = registered_at or utcnow() - timedelta(hours=1)
    await db_execute(
        "INSERT INTO einvoice_provider_configs (store_id, provider_code, config_json, registration_status, "
        "registered_at, registration_ref, registered_tax_code) VALUES (:s, 'MOCK', '{}'::jsonb, 'ACCEPTED', :at, "
        "'REG-TEST', (SELECT btrim(tax_code) FROM stores WHERE id = :s))",
        s=store_id, at=at)
    return at


async def sell_one(client, shop: dict, product: dict | None = None, quantity: str = "1", **extra) -> dict:
    product = product or await make_product(client, shop["admin"], price=100_000, stock="50")
    total = int(product["selling_price"]) * int(quantity)
    return await sell(client, shop["staff"], [item(product, quantity)], [pay("CASH", shop["cash"], total)], **extra)


async def einvoices_of(store_id: str, kind: str | None = None) -> list[dict]:
    rows = await db_execute(
        "SELECT id, invoice_id, kind, status, amount_total, vat_reduction_noted, provider_ref, original_id, "
        "return_order_id, error_code, error_message, first_failed_at, series, number, tax_authority_code "
        "FROM invoice_einvoices WHERE store_id = :s AND (CAST(:k AS text) IS NULL OR kind = :k) "
        "ORDER BY created_at, id", s=store_id, k=kind)
    keys = ("id", "invoice_id", "kind", "status", "amount_total", "vat_reduction_noted", "provider_ref", "original_id",
            "return_order_id", "error_code", "error_message", "first_failed_at", "series", "number",
            "tax_authority_code")
    return [dict(zip(keys, r)) for r in rows]


async def outbox_of(store_id: str, einvoice_id=None) -> list[dict]:
    rows = await db_execute(
        "SELECT id, einvoice_id, operation, state, attempt, next_attempt_at, locked_until, last_error, payload "
        "FROM einvoice_outbox WHERE store_id = :s AND (CAST(:e AS uuid) IS NULL OR einvoice_id = :e) "
        "ORDER BY created_at, id", s=store_id, e=einvoice_id)
    keys = ("id", "einvoice_id", "operation", "state", "attempt", "next_attempt_at", "locked_until", "last_error",
            "payload")
    return [dict(zip(keys, r)) for r in rows]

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
    Capabilities, ProviderAccepted, ProviderAccountBlocked, ProviderContext, ProviderOk, ProviderPending,
    ProviderRejected, ProviderResult, ProviderTransient, ProviderUnknown, RegistrationOk, SubmitResult,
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
    ctx: ProviderContext | None = None
    reference_code: str | None = None


_RESULT_TYPES = (ProviderOk, ProviderAccepted, ProviderPending, ProviderRejected, ProviderTransient, ProviderUnknown,
                 ProviderAccountBlocked)


@dataclass
class FakeProvider:
    """Scriptable provider implementing the context-based `EinvoiceProvider` (ADR-M11-0002 3.2).

    `script` items are consumed one per write call (issue/adjust/replace/notify_error):
    a result object (ProviderTransient, ProviderRejected, ProviderUnknown, ProviderAccountBlocked, ProviderAccepted,
    ProviderOk) is returned WITHOUT storing anything (the request never arrived); an Exception is raised;
    "LOST" stores the document, then answers ProviderTransient (answer lost, like a timeout after processing).
    Like a real provider it dedupes by `reference_code`. `receive_only` answers RECEIVED instead of ISSUED.

    `async_mode` imitates SePay: a new document is answered with `ProviderAccepted(reference, tracking)` and stays pending
    until `check` finds it; a resent reference is answered like a 409 followed by a lookup (the stored document: ISSUED or
    still pending), never stored twice. `check_script[tracking_code]` (or `check_script["*"]`) holds the answers of the
    next `check` calls (result objects; the string "SUCCESS" or an empty script confirms the document).
    `lookup_script[reference_code]` overrides `lookup`."""
    script: deque = field(default_factory=deque)
    calls: list[Call] = field(default_factory=list)
    stored: dict[uuid.UUID, ProviderOk] = field(default_factory=dict)
    receive_only: bool = False
    delay: float = 0.0
    async_mode: bool = False
    status_answers: dict[str, ProviderResult] = field(default_factory=dict)
    check_script: dict[str, deque] = field(default_factory=dict)
    lookup_script: dict[str, deque] = field(default_factory=dict)
    listing: list[dict] = field(default_factory=list)  # answer of list_issued
    listed_with: list[str] = field(default_factory=list)  # tax codes list_issued was asked for
    _counter: int = 0
    tag: str = field(default_factory=lambda: uuid.uuid4().hex[:8])  # refs must be unique across tests (shared DB)
    _issued: dict[str, ProviderOk] = field(default_factory=dict)       # reference_code -> confirmed document
    _pending: dict[str, tuple[str, dict]] = field(default_factory=dict)  # reference_code -> (tracking, doc)
    _tracking: dict[str, str] = field(default_factory=dict)            # tracking_code -> reference_code

    @property
    def capabilities(self) -> Capabilities:
        return Capabilities(async_issue=self.async_mode, error_notice=True, replace=True, sync_registration=True,
                            files=False)

    def ref(self, n: int) -> str:
        return f"FAKE-{self.tag}-{n}"

    def will(self, *items: Any) -> None:
        self.script.extend(items)

    def will_check(self, tracking_code: str, *items: Any) -> None:
        self.check_script.setdefault(tracking_code, deque()).extend(items)

    def confirm(self, reference_code: str | None = None) -> None:
        """Test helper: the provider finished processing a pending document (all of them when no reference is given)."""
        for reference in ([reference_code] if reference_code else list(self._pending)):
            self._confirm(reference)

    def tracking_codes(self) -> list[str]:
        return list(self._tracking)

    def _new(self, key: uuid.UUID, reference_code: str, doc: dict) -> ProviderOk | ProviderAccepted:
        self._counter += 1
        n = self._counter
        if self.async_mode:
            tracking = f"TRK-{self.tag}-{n}"
            self._pending[reference_code] = (tracking, doc)
            self._tracking[tracking] = reference_code
            self.stored[key] = ProviderOk("ISSUED", reference_code, "FK26", n, None, utcnow(), doc.get("total_amount"))
            return ProviderAccepted(reference_code, tracking)
        if self.receive_only:
            ok = ProviderOk("RECEIVED", self.ref(n))
        else:
            ok = ProviderOk("ISSUED", self.ref(n), "FK26", n, f"CODE-{self.tag}-{n}", utcnow())
        self.stored[key] = ok
        return ok

    def _confirm(self, reference_code: str) -> ProviderOk:
        if reference_code not in self._issued:
            _tracking, doc = self._pending.pop(reference_code)
            self._issued[reference_code] = self.stored[uuid.UUID(reference_code)]._replace(
                issued_at=utcnow(), total_amount=doc.get("total_amount"))
        return self._issued[reference_code]

    def _existing(self, reference_code: str) -> ProviderOk | ProviderPending:
        """A resent reference: SePay answers 409 and the provider looks the document up."""
        if reference_code in self._pending:
            return ProviderPending()
        return self._issued[reference_code]

    async def _answer(
        self, op: str, ctx: ProviderContext, reference_code: str, doc: dict, ref: str | None = None,
    ) -> SubmitResult:
        key = uuid.UUID(reference_code)
        self.calls.append(Call(op, key, doc, ref, ctx, reference_code))
        if self.delay:
            await asyncio.sleep(self.delay)
        step = self.script.popleft() if self.script else None
        if isinstance(step, Exception):
            raise step
        if isinstance(step, _RESULT_TYPES):
            return step
        if self.async_mode and (reference_code in self._pending or reference_code in self._issued):
            existing = self._existing(reference_code)
            result: SubmitResult = existing
        elif key in self.stored:
            result = self.stored[key]
        else:
            result = self._new(key, reference_code, doc)
        return ProviderTransient("timeout") if step == "LOST" else result

    async def aclose(self):
        return None

    async def register(self, store_tax_code, payload):
        self.calls.append(Call("register", None, {"tax_code": store_tax_code, **payload}))
        return RegistrationOk("FAKE-REG", utcnow())

    async def issue(self, ctx, doc, reference_code):
        return await self._answer("issue", ctx, reference_code, doc)

    async def adjust(self, ctx, original_ref, doc, reference_code):
        return await self._answer("adjust", ctx, reference_code, doc, original_ref)

    async def replace(self, ctx, original_ref, doc, reference_code):
        return await self._answer("replace", ctx, reference_code, doc, original_ref)

    async def notify_error(self, ctx, original_ref, doc, reference_code):
        return await self._answer("notify_error", ctx, reference_code, doc, original_ref)

    async def check(self, ctx, operation, tracking_code, tracking_path=None):
        self.calls.append(Call("check", None, {"operation": operation, "tracking_code": tracking_code,
                                               "tracking_path": tracking_path}, None, ctx))
        queue = self.check_script.get(tracking_code) or self.check_script.get("*")
        step = queue.popleft() if queue else "SUCCESS"
        if isinstance(step, Exception):
            raise step
        if isinstance(step, _RESULT_TYPES):
            return step
        reference_code = self._tracking.get(tracking_code)
        if reference_code is None:
            return ProviderRejected("PROVIDER_FAILED", "Không có mã tra cứu này")
        return self._confirm(reference_code)

    async def lookup(self, ctx, reference_code):
        self.calls.append(Call("lookup", None, {"reference_code": reference_code}, None, ctx, reference_code))
        queue = self.lookup_script.get(reference_code)
        if queue:
            return queue.popleft()
        if reference_code in self._issued:
            return self._issued[reference_code]
        if reference_code in self._pending:
            return ProviderPending()
        return None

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


async def register_sepay(store_id: str, registered_at: datetime | None = None,
                         issuing_since: datetime | None = None) -> datetime:
    """Mark the store as registered with the SePay provider (ACCEPTED, account, template and series set) without
    calling anything; default: one hour ago."""
    at = registered_at or utcnow() - timedelta(hours=1)
    await db_execute(
        "INSERT INTO einvoice_provider_configs (store_id, provider_code, config_json, registration_status, "
        "registered_at, registration_ref, registered_tax_code, issuing_since, provider_account_id, template_code, "
        "invoice_series) VALUES (:s, 'SEPAY', '{}'::jsonb, 'ACCEPTED', :at, 'REG-SEPAY', "
        "(SELECT btrim(tax_code) FROM stores WHERE id = :s), :since, :acc, '2', 'C26TSE')",
        s=store_id, at=at, since=issuing_since or at, acc=f"acc-{uuid.uuid4().hex[:12]}")
    return at


async def einvoice_columns(store_id: str) -> list[dict]:
    """The columns ADR-M11-0002 adds to invoice_einvoices, per row (oldest first)."""
    rows = await db_execute(
        "SELECT status, provider_code, provider_ref, tracking_code, provider_total_amount, tax_authority_code, "
        "error_code, error_message, first_failed_at FROM invoice_einvoices WHERE store_id = :s ORDER BY created_at, id",
        s=store_id)
    keys = ("status", "provider_code", "provider_ref", "tracking_code", "provider_total_amount", "tax_authority_code",
            "error_code", "error_message", "first_failed_at")
    return [dict(zip(keys, r)) for r in rows]


async def outbox_polling_columns(store_id: str) -> list[dict]:
    rows = await db_execute(
        "SELECT id, state, attempt, tracking_code, submitted_at, next_attempt_at, last_error, locked_until "
        "FROM einvoice_outbox WHERE store_id = :s ORDER BY created_at, id", s=store_id)
    keys = ("id", "state", "attempt", "tracking_code", "submitted_at", "next_attempt_at", "last_error", "locked_until")
    return [dict(zip(keys, r)) for r in rows]

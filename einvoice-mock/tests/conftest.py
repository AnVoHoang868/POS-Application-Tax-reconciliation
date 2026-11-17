"""Fixtures: app on a throw-away SQLite file, controllable clock/sleep/randomness, one TestClient per test."""
from __future__ import annotations

import os
import random
import uuid
from dataclasses import dataclass, field
from datetime import datetime, timezone

import pytest
from fastapi.testclient import TestClient

os.environ.setdefault("MOCK_ALLOW_DEV_KEY", "1")  # `app.main` builds its app at import; the dev key is allowed in tests

from app.db import Database  # noqa: E402
from app.main import create_app  # noqa: E402
from app.runtime import Runtime  # noqa: E402

API_KEY = "test-key"
TAX_CODE = "0312345678"
HEADERS = {"X-Api-Key": API_KEY}


@dataclass
class Mock:
    client: TestClient
    runtime: Runtime
    sleeps: list = field(default_factory=list)
    now: datetime = datetime(2026, 11, 16, 3, 0, 0, tzinfo=timezone.utc)

    def post(self, path, body=None, key=None, headers=None):
        hdrs = {**HEADERS, **(headers or {})}
        if key is not None:
            hdrs["Idempotency-Key"] = key
        return self.client.post(path, json=body, headers=hdrs)

    def get(self, path, **params):
        return self.client.get(path, params=params, headers=HEADERS)

    def set_faults(self, **profile):
        res = self.client.put("/v1/admin/fault-profile", json=profile, headers=HEADERS)
        assert res.status_code == 200, res.text

    def register(self, code=TAX_CODE):
        res = self.post("/v1/registrations", {"store_tax_code": code, "name": "Hộ kinh doanh A", "address": "1 Lê Lợi"})
        assert res.status_code in (200, 201) and res.json()["status"] == "ACCEPTED", res.text

    def issue(self, key=None, **override):
        res = self.post("/v1/invoices", sale_body(**override), key or str(uuid.uuid4()))
        return res


def sale_body(**override) -> dict:
    body = {
        "store_tax_code": TAX_CODE, "kind": "ORIGINAL", "pos_invoice_id": str(uuid.uuid4()),
        "pos_invoice_code": "HD000123", "sold_at": "2026-11-16T03:00:00Z",
        "seller": {"name": "Hộ kinh doanh A", "address": "1 Lê Lợi", "tax_code": TAX_CODE}, "buyer": None,
        "lines": [{"line_no": 1, "name": "Nước suối", "unit": "chai", "quantity": "2.000", "unit_price": 12000,
                   "amount": 24000, "vat_reduced": False}],
        "total_amount": 24000, "vat_reduction_note": None, "late_reason": None,
    }
    body.update(override)
    return body


@pytest.fixture
def mock(tmp_path):
    runtime = Runtime(db=Database(str(tmp_path / "mock.db")), api_key=API_KEY, rng=random.Random(1))
    state = Mock(client=None, runtime=runtime)  # type: ignore[arg-type]

    async def fake_sleep(seconds: float) -> None:
        state.sleeps.append(seconds)

    runtime.sleep = fake_sleep
    runtime.clock = lambda: state.now
    with TestClient(create_app(runtime)) as client:
        state.client = client
        yield state


@pytest.fixture
def registered(mock):
    mock.register()
    return mock

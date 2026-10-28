"""
QA M7: lấp khoảng trống độ phủ của `app/modules/supplier_debts` (schemas, nhánh IntegrityError của `pay`,
nhánh phòng thủ của `_payment_result`) và vài bất biến bổ sung. Chỉ thêm test, không sửa test cũ.
"""
import uuid
from types import SimpleNamespace

import pytest
from httpx import AsyncClient
from sqlalchemy.exc import IntegrityError

from app.core.ids import new_uuid7
from app.modules.supplier_debts.schemas import SupplierDebtPaymentCreate
from app.modules.supplier_debts.service import SupplierDebtService
from tests.m3_helpers import (
    assert_invariants,
    create_account,
    create_product,
    create_receipt,
    create_supplier,
    error_code,
    fetch_rows,
    line,
    receipt_payload,
    register_admin,
)


def _payload(amount, account_id, pid=None, **extra):
    return {"id": pid or str(new_uuid7()), "amount": amount, "account_id": account_id, **extra}


async def _pay(client, headers, debt_id, payload):
    return await client.post(f"/api/v1/supplier-debts/{debt_id}/payments", json=payload, headers=headers)


async def _debt(client, h, supplier_id, total):
    product = await create_product(client, h)
    receipt = await create_receipt(client, h, receipt_payload(supplier_id, [line(product["id"], "1.000", total)]))
    return receipt["supplier_debt_id"]


async def _setup(client, opening=10_000_000):
    admin = await register_admin(client)
    h = admin["headers"]
    cash = await create_account(client, h, opening_balance=opening)
    supplier = await create_supplier(client, h)
    return SimpleNamespace(admin=admin, h=h, cash=cash, supplier=supplier)


# ---------------- schema (validator) ----------------
def test_m7_schema_validators():
    base = {"amount": 1, "account_id": str(uuid.uuid4())}
    with pytest.raises(ValueError):  # id UUIDv4 không phải v7
        SupplierDebtPaymentCreate(id=str(uuid.uuid4()), **base)
    ok = SupplierDebtPaymentCreate(id=str(new_uuid7()), note=None, payment_time=None, **base)
    assert ok.note is None and ok.payment_time is None
    with pytest.raises(ValueError):  # thiếu múi giờ
        SupplierDebtPaymentCreate(id=str(new_uuid7()), payment_time="2026-10-01T08:00:00", **base)
    with pytest.raises(ValueError):  # astimezone tràn phạm vi datetime
        SupplierDebtPaymentCreate(id=str(new_uuid7()), payment_time="0001-01-01T00:00:00+14:00", **base)
    assert SupplierDebtPaymentCreate(id=str(new_uuid7()), note="  \t ", **base).note is None
    assert SupplierDebtPaymentCreate(id=str(new_uuid7()), note="  ghi chú  ", **base).note == "ghi chú"
    for bad in (0, -1, 10**13 + 1, 2**63):
        with pytest.raises(ValueError):
            SupplierDebtPaymentCreate(id=str(new_uuid7()), amount=bad, account_id=base["account_id"])
    # biên trên hợp lệ của schema
    assert SupplierDebtPaymentCreate(id=str(new_uuid7()), amount=10**13, account_id=base["account_id"]).amount == 10**13


@pytest.mark.asyncio
async def test_m7_http_non_v7_id_and_overflow_rejected(client: AsyncClient):
    s = await _setup(client)
    debt_id = await _debt(client, s.h, s.supplier["id"], 100_000)
    for payload in (
        _payload(1000, s.cash["id"], pid=str(uuid.uuid4())),
        _payload(1000, s.cash["id"], payment_time="0001-01-01T00:00:00+14:00"),
        _payload(2**63, s.cash["id"]),
        _payload(0, s.cash["id"]),
        _payload(-5, s.cash["id"]),
    ):
        res = await _pay(client, s.h, debt_id, payload)
        assert res.status_code in (400, 422), res.text
    assert await fetch_rows("SELECT 1 FROM supplier_debt_payments WHERE debt_id = :d", d=uuid.UUID(debt_id)) == []
    await assert_invariants(s.admin["store_id"])


# ---------------- nhánh IntegrityError của pay() ----------------
@pytest.mark.asyncio
async def test_m7_same_id_race_on_other_debt_returns_duplicate_request(client: AsyncClient, monkeypatch):
    """Cùng id gửi cho khoản nợ khác (khóa NCC khác nhau): flush báo trùng khóa → đọc lại thấy khác nội dung → 409."""
    s = await _setup(client)
    d1 = await _debt(client, s.h, s.supplier["id"], 100_000)
    sup2 = await create_supplier(client, s.h)
    d2 = await _debt(client, s.h, sup2["id"], 100_000)
    pid = str(new_uuid7())
    assert (await _pay(client, s.h, d1, _payload(1000, s.cash["id"], pid=pid))).status_code == 201

    real = SupplierDebtService._find_replay
    calls = {"n": 0}

    async def fake(db, store_id, debt_id, payload):
        calls["n"] += 1
        if calls["n"] <= 2:  # hai lần kiểm trước khi ghi: giả lập request kia chưa commit
            return None
        return await real(db, store_id, debt_id, payload)

    monkeypatch.setattr(SupplierDebtService, "_find_replay", staticmethod(fake))
    res = await _pay(client, s.h, d2, _payload(1000, s.cash["id"], pid=pid))
    assert res.status_code == 409 and error_code(res) == "DUPLICATE_REQUEST", res.text
    monkeypatch.undo()
    rows = await fetch_rows("SELECT debt_id FROM supplier_debt_payments WHERE id = :i", i=uuid.UUID(pid))
    assert len(rows) == 1
    bal = (await client.get(f"/api/v1/accounts/{s.cash['id']}", headers=s.h)).json()["current_balance"]
    assert bal == 10_000_000 - 1000
    await assert_invariants(s.admin["store_id"])


@pytest.mark.asyncio
async def test_m7_integrity_error_without_replay_gives_state_conflict(client: AsyncClient, monkeypatch):
    """Trùng khóa nhưng đọc lại không thấy bản ghi (đã bị xóa): STATE_CONFLICT 409, không ghi gì."""
    s = await _setup(client)
    d1 = await _debt(client, s.h, s.supplier["id"], 100_000)
    d2 = await _debt(client, s.h, (await create_supplier(client, s.h))["id"], 100_000)
    pid = str(new_uuid7())
    assert (await _pay(client, s.h, d1, _payload(1000, s.cash["id"], pid=pid))).status_code == 201

    async def always_none(db, store_id, debt_id, payload):
        return None

    monkeypatch.setattr(SupplierDebtService, "_find_replay", staticmethod(always_none))
    res = await _pay(client, s.h, d2, _payload(1000, s.cash["id"], pid=pid))
    assert res.status_code == 409 and error_code(res) == "STATE_CONFLICT", res.text
    monkeypatch.undo()
    await assert_invariants(s.admin["store_id"])


@pytest.mark.asyncio
async def test_m7_non_unique_integrity_error_is_not_swallowed(client: AsyncClient, monkeypatch):
    """IntegrityError không phải trùng khóa phải được ném lại (không bị nuốt thành 409)."""
    s = await _setup(client)
    d1 = await _debt(client, s.h, s.supplier["id"], 100_000)

    async def boom(*a, **k):
        raise IntegrityError("stmt", {}, Exception("not unique"))

    monkeypatch.setattr(SupplierDebtService, "_pay", staticmethod(boom))
    with pytest.raises(IntegrityError):
        await _pay(client, s.h, d1, _payload(1000, s.cash["id"]))
    monkeypatch.undo()
    await assert_invariants(s.admin["store_id"])


@pytest.mark.asyncio
async def test_m7_payment_result_missing_row_is_not_found(client: AsyncClient, monkeypatch):
    """Nhánh phòng thủ: `_pay` báo đã ghi nhưng không có đợt trả → 404, không 500."""
    s = await _setup(client)
    d1 = await _debt(client, s.h, s.supplier["id"], 100_000)

    async def fake_pay(*a, **k):
        return True

    monkeypatch.setattr(SupplierDebtService, "_pay", staticmethod(fake_pay))
    res = await _pay(client, s.h, d1, _payload(1000, s.cash["id"]))
    assert res.status_code == 404, res.text
    monkeypatch.undo()


# ---------------- bất biến bổ sung ----------------
@pytest.mark.asyncio
async def test_m7_many_partial_payments_keep_invariants_and_ledger(client: AsyncClient):
    """Trả 10 đợt 1.000, đợt cuối trả nốt: Σ đợt = total, sổ cái mỗi đợt một dòng âm, TK giảm đúng total."""
    s = await _setup(client, opening=1_000_000)
    debt_id = await _debt(client, s.h, s.supplier["id"], 10_000)
    ids = []
    for _ in range(10):
        pid = str(new_uuid7())
        ids.append(pid)
        res = await _pay(client, s.h, debt_id, _payload(1000, s.cash["id"], pid=pid))
        assert res.status_code == 201, res.text
    last = (await client.get(f"/api/v1/supplier-debts/{debt_id}", headers=s.h)).json()
    assert last["status"] == "PAID" and last["remain_amount"] == 0 and last["paid_amount"] == 10_000
    assert [p["id"] for p in last["payments"]] == ids or sorted(p["id"] for p in last["payments"]) == sorted(ids)
    rows = await fetch_rows(
        "SELECT signed_amount, balance_after, txn_type, ref_type FROM account_transactions "
        "WHERE ref_type = 'SUPPLIER_DEBT_PAYMENT' AND account_id = :a ORDER BY created_at, occurred_at",
        a=uuid.UUID(s.cash["id"]),
    )
    assert len(rows) == 10 and all(r[0] == -1000 for r in rows)
    assert [r[1] for r in rows] == [1_000_000 - 1000 * (i + 1) for i in range(10)]
    sup = (await client.get(f"/api/v1/suppliers/{s.supplier['id']}", headers=s.h)).json()
    assert sup["current_debt"] == 0
    await assert_invariants(s.admin["store_id"])


@pytest.mark.asyncio
async def test_m7_same_id_same_debt_race_replays_original(client: AsyncClient, monkeypatch):
    """Cùng id, cùng khoản nợ, cùng nội dung nhưng kiểm replay trước khi ghi chưa thấy: flush trùng khóa → trả bản cũ (200)."""
    s = await _setup(client)
    d1 = await _debt(client, s.h, s.supplier["id"], 100_000)
    pid = str(new_uuid7())
    assert (await _pay(client, s.h, d1, _payload(1000, s.cash["id"], pid=pid, note="x"))).status_code == 201

    real = SupplierDebtService._find_replay
    calls = {"n": 0}

    async def fake(db, store_id, debt_id, payload):
        calls["n"] += 1
        return None if calls["n"] <= 2 else await real(db, store_id, debt_id, payload)

    monkeypatch.setattr(SupplierDebtService, "_find_replay", staticmethod(fake))
    res = await _pay(client, s.h, d1, _payload(1000, s.cash["id"], pid=pid, note="x"))
    monkeypatch.undo()
    assert res.status_code == 200, res.text
    assert res.json()["payment"]["id"] == pid and res.json()["debt"]["remain_amount"] == 99_000
    assert len(await fetch_rows("SELECT 1 FROM account_transactions WHERE ref_id = :i", i=uuid.UUID(pid))) == 1
    await assert_invariants(s.admin["store_id"])

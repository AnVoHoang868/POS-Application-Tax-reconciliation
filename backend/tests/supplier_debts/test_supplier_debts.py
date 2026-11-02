"""
Module M7: nợ nhà cung cấp và trả nợ (tiêu chuẩn nghiệm thu roadmap 6.7 mục 10 và các trường hợp biên).
"""
import asyncio
import uuid
from datetime import datetime, time, timedelta
from types import SimpleNamespace
from typing import Optional

import pytest
from httpx import AsyncClient

from app.core.ids import new_uuid7
from app.modules.supplier_debts.service import today_vn
from app.services.ledger import VN_TZ, utcnow

from tests.m3_helpers import (
    register_admin,
    create_staff,
    create_account,
    get_account,
    create_supplier,
    get_supplier,
    create_product,
    receipt_payload,
    create_receipt,
    line,
    fetch_rows,
    error_code,
    error_details,
    assert_invariants,
)


def pay_payload(amount: int, account_id: str, payment_id: Optional[str] = None, **extra) -> dict:
    return {"id": payment_id or str(new_uuid7()), "amount": amount, "account_id": account_id, **extra}


async def _pay(client: AsyncClient, headers: dict, debt_id: str, payload: dict):
    return await client.post(f"/api/v1/supplier-debts/{debt_id}/payments", json=payload, headers=headers)


async def _get_debt(client: AsyncClient, headers: dict, debt_id: str) -> dict:
    res = await client.get(f"/api/v1/supplier-debts/{debt_id}", headers=headers)
    assert res.status_code == 200, res.text
    return res.json()


async def _list(client: AsyncClient, headers: dict, **params) -> dict:
    res = await client.get("/api/v1/supplier-debts", params=params, headers=headers)
    assert res.status_code == 200, res.text
    return res.json()


async def _new_debt(client: AsyncClient, h: dict, supplier_id: str, total: int, **extra) -> str:
    """Phiếu nhập không trả ngay đồng nào: khoản nợ bằng đúng tổng phiếu."""
    product = await create_product(client, h)
    receipt = await create_receipt(
        client, h, receipt_payload(supplier_id, [line(product["id"], "10.000", total // 10)], **extra)
    )
    assert receipt["debt_amount"] == total
    return receipt["supplier_debt_id"]


async def _setup(client: AsyncClient, *, total: int = 6_000_000, opening: int = 10_000_000, **extra):
    admin = await register_admin(client)
    h = admin["headers"]
    cash = await create_account(client, h, opening_balance=opening)
    supplier = await create_supplier(client, h)
    debt_id = await _new_debt(client, h, supplier["id"], total, **extra)
    return SimpleNamespace(admin=admin, h=h, cash=cash, supplier=supplier, debt_id=debt_id)


async def _payment_rows(debt_id: str) -> list:
    return await fetch_rows("SELECT id FROM supplier_debt_payments WHERE debt_id = :d", d=uuid.UUID(debt_id))


@pytest.mark.asyncio
async def test_pay_in_installments(client: AsyncClient):
    """Nghiệm thu 1, 2: nợ 6.000.000 trả 2.000.000 rồi trả nốt; trả vượt và trả khi đã hết nợ bị từ chối."""
    s = await _setup(client)

    payload = pay_payload(2_000_000, s.cash["id"], note="  Trả đợt 1  ")
    res = await _pay(client, s.h, s.debt_id, payload)
    assert res.status_code == 201, res.text
    body = res.json()
    assert body["payment"]["id"] == payload["id"]
    assert body["payment"]["amount"] == 2_000_000
    assert body["payment"]["payment_method"] == "CASH"
    assert body["payment"]["account"]["id"] == s.cash["id"]
    assert body["payment"]["note"] == "Trả đợt 1"
    assert body["debt"]["paid_amount"] == 2_000_000
    assert body["debt"]["remain_amount"] == 4_000_000
    assert body["debt"]["status"] == "PARTIAL"
    assert (await get_account(client, s.h, s.cash["id"]))["current_balance"] == 8_000_000
    assert (await get_supplier(client, s.h, s.supplier["id"]))["current_debt"] == 4_000_000

    ledger = await fetch_rows(
        "SELECT txn_type, signed_amount, account_id FROM account_transactions WHERE ref_type = :t AND ref_id = :r",
        t="SUPPLIER_DEBT_PAYMENT", r=uuid.UUID(payload["id"]),
    )
    assert [(r.txn_type, r.signed_amount, str(r.account_id)) for r in ledger] == [
        ("SUPPLIER_PAYMENT_OUT", -2_000_000, s.cash["id"])
    ]

    res = await _pay(client, s.h, s.debt_id, pay_payload(4_000_001, s.cash["id"]))
    assert res.status_code == 422
    assert error_code(res) == "DEBT_PAYMENT_EXCEEDS_REMAIN"
    assert error_details(res)["remain_amount"] == 4_000_000

    res = await _pay(client, s.h, s.debt_id, pay_payload(4_000_000, s.cash["id"]))
    assert res.status_code == 201, res.text
    assert res.json()["debt"]["status"] == "PAID"
    assert res.json()["debt"]["remain_amount"] == 0
    assert (await get_supplier(client, s.h, s.supplier["id"]))["current_debt"] == 0

    res = await _pay(client, s.h, s.debt_id, pay_payload(1, s.cash["id"]))
    assert res.status_code == 409
    assert error_code(res) == "DEBT_ALREADY_PAID"

    detail = await _get_debt(client, s.h, s.debt_id)
    assert [p["amount"] for p in detail["payments"]] == [2_000_000, 4_000_000]
    assert detail["import_receipt"]["receipt_code"] == "PN000001"
    assert detail["import_receipt"]["total_amount"] == 6_000_000
    assert (await get_account(client, s.h, s.cash["id"]))["current_balance"] == 4_000_000
    await assert_invariants(s.admin["store_id"])


@pytest.mark.asyncio
async def test_overdue_list_and_summary(client: AsyncClient):
    """Nghiệm thu 3: khoản nợ hạn hôm qua còn nợ nằm trong bộ lọc quá hạn và trong summary."""
    admin = await register_admin(client)
    h = admin["headers"]
    cash = await create_account(client, h, opening_balance=10_000_000)
    big = await create_supplier(client, h)
    small = await create_supplier(client, h)
    today = today_vn()
    backdated = (utcnow() - timedelta(days=3)).isoformat()

    overdue_id = await _new_debt(client, h, big["id"], 3_000_000, import_time=backdated,
                                 due_date=(today - timedelta(days=1)).isoformat())
    due_today_id = await _new_debt(client, h, big["id"], 2_000_000, due_date=today.isoformat())
    no_due_id = await _new_debt(client, h, small["id"], 1_000_000)
    paid_id = await _new_debt(client, h, small["id"], 500_000, import_time=backdated,
                              due_date=(today - timedelta(days=2)).isoformat())
    assert (await _pay(client, h, paid_id, pay_payload(500_000, cash["id"]))).status_code == 201
    # Trả một phần vẫn quá hạn
    assert (await _pay(client, h, overdue_id, pay_payload(1_000_000, cash["id"]))).status_code == 201

    page = await _list(client, h, overdue="true")
    assert [d["id"] for d in page["items"]] == [overdue_id]
    item = page["items"][0]
    assert item["is_overdue"] is True and item["overdue_days"] == 1
    assert item["status"] == "PARTIAL" and item["remain_amount"] == 2_000_000

    # Không quá hạn gồm cả khoản chưa đặt hạn trả và khoản đã trả hết
    not_overdue = await _list(client, h, overdue="false")
    assert sorted(d["id"] for d in not_overdue["items"]) == sorted([due_today_id, no_due_id, paid_id])
    assert all(d["is_overdue"] is False and d["overdue_days"] == 0 for d in not_overdue["items"])

    # Quá hạn đứng đầu, rồi tới khoản còn nợ (hạn gần trước, chưa đặt hạn sau cùng), cuối cùng là đã trả
    all_debts = await _list(client, h)
    assert [d["id"] for d in all_debts["items"]] == [overdue_id, due_today_id, no_due_id, paid_id]
    assert all_debts["total"] == 4

    summary = (await client.get("/api/v1/supplier-debts/summary", headers=h)).json()
    assert summary["total_remain"] == 2_000_000 + 2_000_000 + 1_000_000
    assert summary["overdue_remain"] == 2_000_000
    assert summary["open_debt_count"] == 3
    assert summary["overdue_debt_count"] == 1
    assert summary["supplier_count"] == 2
    assert [(t["supplier_id"], t["remain_amount"], t["overdue_amount"], t["debt_count"])
            for t in summary["top_suppliers"]] == [
        (big["id"], 4_000_000, 2_000_000, 2),
        (small["id"], 1_000_000, 0, 1),
    ]
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_list_filters_and_pagination(client: AsyncClient):
    admin = await register_admin(client)
    h = admin["headers"]
    a = await create_supplier(client, h)
    b = await create_supplier(client, h)
    today = today_vn()
    d1 = await _new_debt(client, h, a["id"], 1_000_000, due_date=(today + timedelta(days=5)).isoformat())
    d2 = await _new_debt(client, h, a["id"], 2_000_000, due_date=(today + timedelta(days=10)).isoformat())
    d3 = await _new_debt(client, h, b["id"], 3_000_000)

    assert sorted(d["id"] for d in (await _list(client, h, supplier_id=a["id"]))["items"]) == sorted([d1, d2])
    assert [d["id"] for d in (await _list(client, h, status="UNPAID", supplier_id=b["id"]))["items"]] == [d3]
    assert (await _list(client, h, status="PAID"))["items"] == []
    ranged = await _list(client, h, due_from=(today + timedelta(days=6)).isoformat(),
                         due_to=(today + timedelta(days=10)).isoformat())
    assert [d["id"] for d in ranged["items"]] == [d2]

    first = await _list(client, h, limit=2)
    assert len(first["items"]) == 2 and first["next_cursor"] and first["total"] == 3
    second = await _list(client, h, limit=2, cursor=first["next_cursor"])
    assert len(second["items"]) == 1 and second["next_cursor"] is None
    assert {d["id"] for d in first["items"] + second["items"]} == {d1, d2, d3}


@pytest.mark.asyncio
async def test_insufficient_balance_changes_nothing(client: AsyncClient):
    """Nghiệm thu 4: tài khoản chi không đủ số dư và không cho phép âm → không thay đổi dữ liệu nào."""
    s = await _setup(client, opening=1_000_000)

    res = await _pay(client, s.h, s.debt_id, pay_payload(2_000_000, s.cash["id"]))
    assert res.status_code == 422
    assert error_code(res) == "ACCOUNT_BALANCE_INSUFFICIENT"
    assert "balance" not in error_details(res)

    debt = await _get_debt(client, s.h, s.debt_id)
    assert (debt["status"], debt["paid_amount"], debt["remain_amount"], debt["payments"]) == ("UNPAID", 0, 6_000_000, [])
    assert (await get_supplier(client, s.h, s.supplier["id"]))["current_debt"] == 6_000_000
    assert (await get_account(client, s.h, s.cash["id"]))["current_balance"] == 1_000_000
    assert await _payment_rows(s.debt_id) == []

    # Tài khoản ngân hàng cho phép âm thì trả được, ghi nhận là chuyển khoản
    bank = await create_account(client, s.h, account_type="BANK", allow_negative=True)
    res = await _pay(client, s.h, s.debt_id, pay_payload(2_000_000, bank["id"]))
    assert res.status_code == 201, res.text
    assert res.json()["payment"]["payment_method"] == "BANK_TRANSFER"
    assert (await get_account(client, s.h, bank["id"]))["current_balance"] == -2_000_000
    await assert_invariants(s.admin["store_id"])


@pytest.mark.asyncio
async def test_idempotent_replay(client: AsyncClient):
    """Nghiệm thu 5: gửi lại cùng id chỉ trừ tiền một lần; cùng id khác nội dung → 409."""
    s = await _setup(client, import_time=(utcnow() - timedelta(hours=1)).isoformat())
    when = (utcnow() - timedelta(minutes=10)).isoformat()
    payload = pay_payload(1_500_000, s.cash["id"], payment_time=when, note="Đợt 1")

    first = await _pay(client, s.h, s.debt_id, payload)
    assert first.status_code == 201, first.text
    again = await _pay(client, s.h, s.debt_id, payload)
    assert again.status_code == 200, again.text
    assert again.json() == first.json()
    # Không gửi payment_time khi gửi lại: máy chủ không so trường này
    without_time = {k: v for k, v in payload.items() if k != "payment_time"}
    assert (await _pay(client, s.h, s.debt_id, without_time)).status_code == 200

    for changed in (
        {**payload, "amount": 1_500_001},
        {**payload, "note": "Đợt khác"},
        {**payload, "payment_time": utcnow().isoformat()},
    ):
        res = await _pay(client, s.h, s.debt_id, changed)
        assert res.status_code == 409
        assert error_code(res) == "DUPLICATE_REQUEST"

    other_debt = await _new_debt(client, s.h, s.supplier["id"], 1_000_000)
    res = await _pay(client, s.h, other_debt, payload)
    assert res.status_code == 409
    assert error_code(res) == "DUPLICATE_REQUEST"

    assert len(await _payment_rows(s.debt_id)) == 1
    assert (await get_account(client, s.h, s.cash["id"]))["current_balance"] == 8_500_000
    assert (await _get_debt(client, s.h, s.debt_id))["remain_amount"] == 4_500_000
    await assert_invariants(s.admin["store_id"])


@pytest.mark.asyncio
async def test_concurrent_payments(client: AsyncClient):
    """Cùng id gửi đồng thời chỉ ghi một lần; hai đợt khác nhau cùng lúc không trả vượt số còn nợ."""
    s = await _setup(client)

    same = pay_payload(1_000_000, s.cash["id"])
    results = await asyncio.gather(*[_pay(client, s.h, s.debt_id, same) for _ in range(3)])
    assert sorted(r.status_code for r in results) == [200, 200, 201]
    assert len({r.json()["payment"]["id"] for r in results}) == 1

    racing = await asyncio.gather(*[
        _pay(client, s.h, s.debt_id, pay_payload(3_000_000, s.cash["id"])) for _ in range(2)
    ])
    assert sorted(r.status_code for r in racing) == [201, 422]
    assert {error_code(r) for r in racing if r.status_code == 422} == {"DEBT_PAYMENT_EXCEEDS_REMAIN"}

    debt = await _get_debt(client, s.h, s.debt_id)
    assert (debt["paid_amount"], debt["remain_amount"], debt["status"]) == (4_000_000, 2_000_000, "PARTIAL")
    assert (await get_account(client, s.h, s.cash["id"]))["current_balance"] == 6_000_000
    await assert_invariants(s.admin["store_id"])


@pytest.mark.asyncio
async def test_permissions(client: AsyncClient):
    """`debt.pay` (ADMIN, MANAGER); STAFF và MANAGER bị thu quyền không truy cập."""
    s = await _setup(client)
    staff = await create_staff(client, s.h)
    no_debt = await create_staff(client, s.h, role="MANAGER", revoke=["debt.pay"])
    manager = await create_staff(client, s.h, role="MANAGER")

    for user in (staff, no_debt):
        for res in (
            await client.get("/api/v1/supplier-debts", headers=user["headers"]),
            await client.get("/api/v1/supplier-debts/summary", headers=user["headers"]),
            await client.get("/api/v1/supplier-debts/payment-accounts", headers=user["headers"]),
            await client.get(f"/api/v1/supplier-debts/{s.debt_id}", headers=user["headers"]),
            await _pay(client, user["headers"], s.debt_id, pay_payload(1_000, s.cash["id"])),
        ):
            assert res.status_code == 403
            assert error_code(res) == "PERMISSION_DENIED"

    assert [d["id"] for d in (await _list(client, manager["headers"]))["items"]] == [s.debt_id]
    res = await _pay(client, manager["headers"], s.debt_id, pay_payload(1_000, s.cash["id"]))
    assert res.status_code == 201, res.text
    assert res.json()["payment"]["created_by"] == manager["user_id"]
    assert await _payment_rows(s.debt_id) != []


@pytest.mark.asyncio
async def test_store_isolation(client: AsyncClient):
    """Khoản nợ và tài khoản của cửa hàng khác trả 404 như không tồn tại."""
    s = await _setup(client)
    other = await register_admin(client)
    other_cash = await create_account(client, other["headers"], opening_balance=10_000_000)

    assert (await client.get(f"/api/v1/supplier-debts/{s.debt_id}", headers=other["headers"])).status_code == 404
    res = await _pay(client, other["headers"], s.debt_id, pay_payload(1_000, other_cash["id"]))
    assert res.status_code == 404 and error_code(res) == "NOT_FOUND"
    assert (await _list(client, other["headers"]))["items"] == []
    assert (await client.get("/api/v1/supplier-debts/summary", headers=other["headers"])).json()["total_remain"] == 0

    res = await _pay(client, s.h, s.debt_id, pay_payload(1_000, other_cash["id"]))
    assert res.status_code == 404 and error_code(res) == "NOT_FOUND"
    assert await _payment_rows(s.debt_id) == []
    assert (await client.get(f"/api/v1/supplier-debts/{uuid.uuid4()}", headers=s.h)).status_code == 404
    await assert_invariants(s.admin["store_id"])
    await assert_invariants(other["store_id"])


@pytest.mark.asyncio
async def test_cancelled_receipt_and_paid_debt_block_each_other(client: AsyncClient):
    """Phiếu nhập đã hủy thì không trả nợ được; đã trả một đợt thì không hủy phiếu được (M3-R6)."""
    admin = await register_admin(client)
    h = admin["headers"]
    cash = await create_account(client, h, opening_balance=10_000_000)
    supplier = await create_supplier(client, h)
    product = await create_product(client, h)
    cancelled = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "5.000", 100_000)]))
    kept = await create_receipt(client, h, receipt_payload(supplier["id"], [line(product["id"], "5.000", 100_000)]))

    res = await client.post(f"/api/v1/import-receipts/{cancelled['id']}/cancel", json={"reason": "Nhập nhầm"}, headers=h)
    assert res.status_code == 200, res.text
    res = await _pay(client, h, cancelled["supplier_debt_id"], pay_payload(1_000, cash["id"]))
    assert res.status_code == 409 and error_code(res) == "STATE_CONFLICT"

    assert [d["id"] for d in (await _list(client, h))["items"]] == [kept["supplier_debt_id"]]
    assert [d["id"] for d in (await _list(client, h, status="CANCELLED"))["items"]] == [cancelled["supplier_debt_id"]]

    assert (await _pay(client, h, kept["supplier_debt_id"], pay_payload(100_000, cash["id"]))).status_code == 201
    res = await client.post(f"/api/v1/import-receipts/{kept['id']}/cancel", json={"reason": "Nhập nhầm"}, headers=h)
    assert res.status_code == 422
    assert error_code(res) == "IMPORT_CANNOT_CANCEL" and error_details(res)["reason"] == "DEBT_PAID"
    assert (await get_supplier(client, h, supplier["id"]))["current_debt"] == 400_000
    await assert_invariants(admin["store_id"])


@pytest.mark.asyncio
async def test_closed_account_and_inactive_supplier(client: AsyncClient):
    """Tài khoản đã đóng không chi được; NCC ngừng hợp tác vẫn trả nợ được (D-M3-01)."""
    s = await _setup(client)
    bank = await create_account(client, s.h, account_type="BANK")
    assert (await client.post(f"/api/v1/accounts/{bank['id']}/close", headers=s.h)).status_code == 200
    res = await _pay(client, s.h, s.debt_id, pay_payload(1_000, bank["id"]))
    assert res.status_code == 422 and error_code(res) == "ACCOUNT_CLOSED"

    res = await client.patch(f"/api/v1/suppliers/{s.supplier['id']}", json={"status": "INACTIVE"}, headers=s.h)
    assert res.status_code == 200, res.text
    assert (await _pay(client, s.h, s.debt_id, pay_payload(6_000_000, s.cash["id"]))).status_code == 201
    assert (await get_supplier(client, s.h, s.supplier["id"]))["current_debt"] == 0
    await assert_invariants(s.admin["store_id"])


@pytest.mark.asyncio
async def test_payment_time_rules(client: AsyncClient):
    """Ngày trả không ở tương lai, không trước ngày nhập hàng (theo ngày Việt Nam) và phải kèm múi giờ."""
    imported_at = utcnow() - timedelta(days=5)
    s = await _setup(client, import_time=imported_at.isoformat())

    cases = [
        ((utcnow() + timedelta(days=1)).isoformat(), "in_future"),
        ((imported_at - timedelta(days=1)).isoformat(), "before_import_time"),
    ]
    for when, reason in cases:
        res = await _pay(client, s.h, s.debt_id, pay_payload(1_000, s.cash["id"], payment_time=when))
        assert res.status_code == 400, res.text
        assert error_details(res)["fields"] == [{"field": "payment_time", "message": reason}]
    res = await _pay(client, s.h, s.debt_id, pay_payload(1_000, s.cash["id"], payment_time="2026-10-01T08:00:00"))
    assert res.status_code == 400 and error_code(res) == "VALIDATION_FAILED"

    when = imported_at + timedelta(days=1)
    res = await _pay(client, s.h, s.debt_id, pay_payload(1_000, s.cash["id"], payment_time=when.isoformat()))
    assert res.status_code == 201, res.text
    assert res.json()["payment"]["payment_time"].replace("Z", "+00:00") == when.isoformat()

    # Cùng ngày nhập (giờ Việt Nam) nhưng sớm hơn giờ nhập vẫn hợp lệ
    day_start = datetime.combine(imported_at.astimezone(VN_TZ).date(), time.min, VN_TZ)
    res = await _pay(client, s.h, s.debt_id, pay_payload(1_000, s.cash["id"], payment_time=day_start.isoformat()))
    assert res.status_code == 201, res.text
    assert len(await _payment_rows(s.debt_id)) == 2


@pytest.mark.asyncio
async def test_default_payment_time_with_import_slightly_ahead(client: AsyncClient):
    """Không gửi payment_time: trả được ngay cả khi import_time của phiếu lệch vài phút sau giờ máy chủ."""
    s = await _setup(client, import_time=(utcnow() + timedelta(minutes=4)).isoformat())
    res = await _pay(client, s.h, s.debt_id, pay_payload(1_000, s.cash["id"]))
    assert res.status_code == 201, res.text


@pytest.mark.asyncio
async def test_input_validation(client: AsyncClient):
    s = await _setup(client)
    bad_payloads = [
        pay_payload(0, s.cash["id"]),
        pay_payload(-1, s.cash["id"]),
        pay_payload(10_000_000_000_001, s.cash["id"]),
        pay_payload(1_000, s.cash["id"], payment_id=str(uuid.uuid4())),  # không phải UUIDv7
        pay_payload(1_000, s.cash["id"], payment_method="CASH"),  # trường lạ
        {"id": str(new_uuid7()), "amount": 1_000},  # thiếu tài khoản
    ]
    for payload in bad_payloads:
        res = await _pay(client, s.h, s.debt_id, payload)
        assert res.status_code == 400, payload
        assert error_code(res) == "VALIDATION_FAILED"
    assert (await client.get("/api/v1/supplier-debts/not-a-uuid", headers=s.h)).status_code == 400
    assert (await client.get("/api/v1/supplier-debts", params={"status": "OPEN"}, headers=s.h)).status_code == 400
    assert await _payment_rows(s.debt_id) == []


@pytest.mark.asyncio
async def test_payment_accounts_for_debt_payer(client: AsyncClient):
    """`debt.pay` thấy tài khoản đang hoạt động (không kèm số dư), tài khoản đã đóng bị loại."""
    s = await _setup(client)
    manager = await create_staff(client, s.h, role="MANAGER")
    bank = await create_account(client, s.h, account_type="BANK")
    closed = await create_account(client, s.h, account_type="BANK")
    assert (await client.post(f"/api/v1/accounts/{closed['id']}/close", headers=s.h)).status_code == 200

    res = await client.get("/api/v1/supplier-debts/payment-accounts", headers=manager["headers"])
    assert res.status_code == 200, res.text
    items = res.json()
    ids = {a["id"] for a in items}
    assert s.cash["id"] in ids and bank["id"] in ids and closed["id"] not in ids
    for item in items:
        assert set(item) == {"id", "name", "account_type", "bank_name"}


@pytest.mark.asyncio
async def test_import_receipt_shows_current_debt_after_payments(client: AsyncClient):
    """Phiếu nhập hiện nợ còn lại theo khoản nợ NCC; `debt_amount` vẫn là nợ phát sinh ban đầu."""
    s = await _setup(client)
    receipt_id = (await _get_debt(client, s.h, s.debt_id))["import_receipt"]["id"]

    async def receipt_views() -> list[dict]:
        detail = await client.get(f"/api/v1/import-receipts/{receipt_id}", headers=s.h)
        assert detail.status_code == 200, detail.text
        listing = await client.get("/api/v1/import-receipts", headers=s.h)
        assert listing.status_code == 200, listing.text
        item = next(r for r in listing.json()["items"] if r["id"] == receipt_id)
        return [detail.json(), item]

    for view in await receipt_views():
        assert (view["debt_amount"], view["debt_remain_amount"], view["debt_status"]) == (6_000_000, 6_000_000, "UNPAID")

    assert (await _pay(client, s.h, s.debt_id, pay_payload(2_000_000, s.cash["id"]))).status_code == 201
    for view in await receipt_views():
        assert (view["debt_amount"], view["debt_remain_amount"], view["debt_status"]) == (6_000_000, 4_000_000, "PARTIAL")
    detail = await client.get(f"/api/v1/suppliers/{s.supplier['id']}", headers=s.h)
    brief = next(r for r in detail.json()["recent_receipts"] if r["id"] == receipt_id)
    assert (brief["debt_amount"], brief["debt_remain_amount"], brief["debt_status"]) == (6_000_000, 4_000_000, "PARTIAL")

    assert (await _pay(client, s.h, s.debt_id, pay_payload(4_000_000, s.cash["id"]))).status_code == 201
    for view in await receipt_views():
        assert (view["debt_amount"], view["debt_remain_amount"], view["debt_status"]) == (6_000_000, 0, "PAID")


@pytest.mark.asyncio
async def test_import_receipt_without_debt_or_cancelled(client: AsyncClient):
    """Phiếu trả đủ ngay: không có nợ (status null); phiếu hủy: không còn nợ."""
    s = await _setup(client)
    product = await create_product(client, s.h)
    paid = await create_receipt(
        client, s.h,
        receipt_payload(s.supplier["id"], [line(product["id"], "1.000", 100_000)],
                        paid_amount=100_000, account_id=s.cash["id"]),
    )
    assert (paid["debt_amount"], paid["debt_remain_amount"], paid["debt_status"]) == (0, 0, None)

    receipt_id = (await _get_debt(client, s.h, s.debt_id))["import_receipt"]["id"]
    res = await client.post(f"/api/v1/import-receipts/{receipt_id}/cancel", json={"reason": "Nhập nhầm"}, headers=s.h)
    assert res.status_code == 200, res.text
    assert res.json()["debt_remain_amount"] == 0
    assert res.json()["debt_status"] == "CANCELLED"

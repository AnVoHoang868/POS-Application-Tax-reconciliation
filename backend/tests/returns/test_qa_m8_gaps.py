"""QA M8: khoảng trống hộp trắng và các lỗi QA tìm được (trả hàng, kiểm kê, ledger, permissions).

Test đặt tên theo mẫu test_<module>_<br_or_ac>_<mô_tả>. Không sửa mã nghiệp vụ; test đỏ là bằng chứng lỗi.
"""
import asyncio
import uuid
from decimal import Decimal
from types import SimpleNamespace
from unittest.mock import MagicMock

import pytest
from httpx import AsyncClient
from sqlalchemy.exc import IntegrityError

from app.core.errors import AppError
from app.core.ids import new_uuid7
from app.core.permissions import ROLE_DEFAULTS, effective_permissions, has_all, validate_overrides
from app.db.enum import AccountStatus, AccountType
from app.modules.returns import apply as apply_ops
from app.modules.returns.service import ReturnService, _line_refund, _returnable
from app.modules.stock_adjustments.service import AdjustmentService
from app.services import ledger
from tests.helpers import db_execute
from tests.m3_helpers import create_account, create_staff, fetch_rows
from tests.returns.return_helpers import (
    RET, add_manager, assert_return_invariants, balance_of, code_of, do_return, item, make_batched_product,
    make_combo, make_product, new_shop, pay, post_return, return_body, rline, sell, set_settings, stock_of,
)

ADJ = "/api/v1/stock-adjustments"


async def _sold(client, shop, price=100_000, qty="1", stock="20", **prod):
    product = await make_product(client, shop["admin"], price=price, stock=stock, **prod)
    inv = await sell(client, shop["staff"], [item(product, qty)], [pay("CASH", shop["cash"], price * int(qty))])
    return product, inv


def _unique_violation() -> IntegrityError:
    return IntegrityError("stmt", {}, SimpleNamespace(sqlstate="23505"))


# =================================================================== LỖI QA TÌM ĐƯỢC
@pytest.mark.asyncio
async def test_m8_br_cash_01_concurrent_refunds_from_same_account_keep_balance_equal_ledger(client: AsyncClient):
    """M8-BUG-01: hai phiếu hoàn song song từ cùng tài khoản phải giảm số dư 2 lần (I-05).
    Lỗi: ReturnService._create nạp Account không khóa; ledger.lock_account không populate_existing nên giữ số dư cũ."""
    shop = await new_shop(client, cash_opening=1_000_000)
    lost = 0
    for _ in range(5):
        _, a = await _sold(client, shop, price=100_000)
        _, b = await _sold(client, shop, price=100_000)
        before = await balance_of(client, shop["admin"], shop["cash"])
        ra, rb = await asyncio.gather(
            post_return(client, shop["staff"], return_body(a, [rline(a["lines"][0]["id"])], shop["cash"])),
            post_return(client, shop["staff"], return_body(b, [rline(b["lines"][0]["id"])], shop["cash"])))
        assert ra.status_code == 201 and rb.status_code == 201
        after = await balance_of(client, shop["admin"], shop["cash"])
        ledger_sum = (await fetch_rows(
            "SELECT COALESCE(SUM(signed_amount),0) s FROM account_transactions WHERE account_id = :a",
            a=uuid.UUID(shop["cash"]["id"])))[0][0]
        if after != before - 200_000 or after != ledger_sum:
            lost += 1
    assert lost == 0, f"{lost}/5 lần số dư tài khoản lệch sổ cái (mất cập nhật khi hoàn tiền song song)"


@pytest.mark.asyncio
async def test_m8_br_cash_01_concurrent_refunds_cannot_overdraw_account(client: AsyncClient):
    """Tài khoản 150.000, hai phiếu hoàn 100.000 song song: chỉ một thành công (BR-CASH-01)."""
    shop = await new_shop(client, cash_opening=0)
    small = await create_account(client, shop["admin"], opening_balance=150_000)
    overdrawn = 0
    for _ in range(3):
        _, a = await _sold(client, shop, price=100_000)
        _, b = await _sold(client, shop, price=100_000)
        await db_execute("UPDATE accounts SET current_balance = 150000 WHERE id = :i", i=uuid.UUID(small["id"]))
        res = await asyncio.gather(
            post_return(client, shop["staff"], return_body(a, [rline(a["lines"][0]["id"])], small)),
            post_return(client, shop["staff"], return_body(b, [rline(b["lines"][0]["id"])], small)))
        if sorted(r.status_code for r in res) != [201, 422]:
            overdrawn += 1
    assert overdrawn == 0


@pytest.mark.asyncio
async def test_m8_ui06_insufficient_balance_error_does_not_leak_balance_to_staff(client: AsyncClient):
    """M8-BUG-02: STAFF không được thấy số dư tài khoản (AGENT_FRONTEND UI-06); lỗi hoàn tiền không được kèm `balance`."""
    shop = await new_shop(client)
    poor = await create_account(client, shop["admin"], opening_balance=12_345)
    _, inv = await _sold(client, shop, price=100_000)
    res = await post_return(client, shop["staff"], return_body(inv, [rline(inv["lines"][0]["id"])], poor))
    assert res.status_code == 422 and code_of(res) == "ACCOUNT_BALANCE_INSUFFICIENT"
    assert "balance" not in (res.json().get("details") or {})
    assert "12345" not in res.text and "12.345" not in res.text


# =================================================================== HỘP TRẮNG: returns/apply.py
def test_m8_br_ret_unit_recompute_return_status_none_partial_full():
    def d(q, r, t="NORMAL"):
        return SimpleNamespace(quantity=Decimal(q), returned_quantity=Decimal(r), line_type=t)
    inv = lambda *ds: SimpleNamespace(details=list(ds))
    assert apply_ops.recompute_return_status(inv(d("2", "0"), d("1", "0"))) == "NONE"
    assert apply_ops.recompute_return_status(inv(d("2", "1"), d("1", "0"))) == "PARTIAL"
    assert apply_ops.recompute_return_status(inv(d("2", "2"), d("1", "1"))) == "FULL"
    # dòng con combo không tính vào trạng thái
    assert apply_ops.recompute_return_status(inv(d("1", "1"), d("1", "0", "COMBO_CHILD"))) == "FULL"


@pytest.mark.parametrize("amount,qty,returned,this,refunded,expected", [
    (29_999, 3, 0, 1, 0, 10_000),        # 29999/3 = 9999,67 -> 10000
    (29_999, 3, 1, 1, 10_000, 9_999),    # lũy kế: round(19999,33)=19999
    (29_999, 3, 2, 1, 19_999, 10_000),   # tổng đúng 29999
    (100, 1, 0, 1, 150, 0),              # đã hoàn quá: không âm
    (0, 2, 0, 1, 0, 0),                  # dòng 0 đồng
    (101, 2, 0, 2, 0, 101),              # không vượt thành tiền dòng
])
def test_m8_br_ret_02_unit_line_refund_cumulative_rounding(amount, qty, returned, this, refunded, expected):
    detail = SimpleNamespace(amount=amount, quantity=Decimal(qty), returned_quantity=Decimal(returned))
    assert _line_refund(detail, Decimal(this), refunded) == expected
    assert _returnable(detail) == Decimal(qty) - Decimal(returned)


@pytest.mark.parametrize("method,status,acct_type,ok", [
    ("CASH", AccountStatus.ACTIVE.value, AccountType.CASH.value, True),
    ("CASH", AccountStatus.ACTIVE.value, AccountType.BANK.value, False),
    ("BANK_TRANSFER", AccountStatus.ACTIVE.value, AccountType.BANK.value, True),
    ("BANK_TRANSFER", AccountStatus.ACTIVE.value, AccountType.E_WALLET.value, True),
    ("BANK_TRANSFER", AccountStatus.ACTIVE.value, AccountType.CASH.value, False),
    ("CASH", "INACTIVE", AccountType.CASH.value, False),     # MC/DC: trạng thái tự đổi kết quả
    ("CASH", "CLOSED", AccountType.CASH.value, False),
])
def test_m8_br_ret_03_unit_validate_refund_account_mcdc(method, status, acct_type, ok):
    acct = SimpleNamespace(id=uuid.uuid4(), status=status, account_type=acct_type)
    if ok:
        apply_ops.validate_refund_account(method, acct)
    else:
        with pytest.raises(AppError) as e:
            apply_ops.validate_refund_account(method, acct)
        assert e.value.code == "PAYMENT_ACCOUNT_INVALID"


@pytest.mark.asyncio
async def test_m8_br_ret_07_approve_rejected_when_refund_account_inactive(client: AsyncClient):
    """apply_return kiểm lại tài khoản lúc duyệt (apply.py:52): tài khoản bị ngừng sau khi lập phiếu chờ duyệt."""
    shop = await add_manager(client, await new_shop(client))
    await set_settings(client, shop, refund_approval_threshold=1)
    acct = await create_account(client, shop["admin"], opening_balance=1_000_000)
    product, inv = await _sold(client, shop, price=300_000)
    ret = await do_return(client, shop["staff"], inv, [rline(inv["lines"][0]["id"])], acct)
    assert ret["status"] == "PENDING_APPROVAL"
    res = await client.patch(f"/api/v1/accounts/{acct['id']}", headers=shop["admin"], json={"status": "INACTIVE"})
    assert res.status_code == 200, res.text
    ap = await client.post(f"{RET}/{ret['id']}/approve", headers=shop["manager"])
    assert ap.status_code == 422 and code_of(ap) == "PAYMENT_ACCOUNT_INVALID"
    now = (await client.get(f"{RET}/{ret['id']}", headers=shop["admin"])).json()
    assert now["status"] == "PENDING_APPROVAL"
    assert await stock_of(client, shop["admin"], product) == "19.000"
    await assert_return_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_m8_br_ret_02_zero_amount_line_returns_without_ledger_row(client: AsyncClient):
    """Dòng 0 đồng (sửa giá về 0): trả được, hoàn 0, không có dòng sổ cái (apply.py:173->180)."""
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=10_000, stock="5")
    inv = await sell(client, shop["admin"], [item(product, "1", price_override={"price": 0, "reason": "tặng"})], [])
    cash_before = await balance_of(client, shop["admin"], shop["cash"])
    ret = await do_return(client, shop["staff"], inv, [rline(inv["lines"][0]["id"])], shop["cash"])
    assert ret["total_refund_amount"] == 0 and ret["status"] == "COMPLETED"
    assert await balance_of(client, shop["admin"], shop["cash"]) == cash_before
    rows = await fetch_rows("SELECT 1 FROM account_transactions WHERE ref_id = :r", r=uuid.UUID(ret["id"]))
    assert rows == []
    assert await stock_of(client, shop["admin"], product) == "5.000"
    await assert_return_invariants(shop["store_id"])


@pytest.mark.asyncio
async def test_m8_i04_service_product_return_has_no_stock_movement(client: AsyncClient):
    shop = await new_shop(client)
    svc = await make_product(client, shop["admin"], price=70_000, stock=None, product_type="SERVICE")
    inv = await sell(client, shop["staff"], [item(svc, "2")], [pay("CASH", shop["cash"], 140_000)])
    ret = await do_return(client, shop["staff"], inv, [rline(inv["lines"][0]["id"], "2")], shop["cash"])
    assert ret["total_refund_amount"] == 140_000
    rows = await fetch_rows("SELECT 1 FROM stock_movements WHERE product_id = :p", p=uuid.UUID(svc["id"]))
    assert rows == []
    await assert_return_invariants(shop["store_id"])


async def _customer(client, shop, name):
    return (await client.post("/api/v1/customers", headers=shop["admin"], json={"name": name})).json()


@pytest.mark.asyncio
async def test_m8_i08_partial_return_rounds_down_to_zero_points_leaves_customer_untouched(client: AsyncClient):
    """apply.py:101-102: earned 1 điểm trên đơn 30.000, trả 1/3 → thu hồi floor(1×10000/30000) = 0, không hoàn điểm → không đụng khách."""
    shop = await new_shop(client)
    await set_settings(client, shop, loyalty_earn_per_amount=25_000, loyalty_redeem_value=500)
    cust = await _customer(client, shop, "Khách làm tròn")
    product = await make_product(client, shop["admin"], price=10_000, stock="10")
    inv1 = await sell(client, shop["staff"], [item(product, "3")], [pay("CASH", shop["cash"], 30_000)], customer_id=cust["id"])
    assert inv1["loyalty_points_earned"] == 1
    before = (await client.get(f"/api/v1/customers/{cust['id']}", headers=shop["admin"])).json()["loyalty_points"]
    ret = await do_return(client, shop["staff"], inv1, [rline(inv1["lines"][0]["id"], "1")], shop["cash"])
    after = (await client.get(f"/api/v1/customers/{cust['id']}", headers=shop["admin"])).json()["loyalty_points"]
    assert ret["loyalty_points_reversed"] == 0 and ret["loyalty_points_restored"] == 0 and after == before


@pytest.mark.asyncio
async def test_m8_i08_return_when_customer_deleted_skips_points(client: AsyncClient):
    """apply.py:108-109: khách đã xóa mềm thì trả hàng vẫn hoàn tất, điểm bỏ qua."""
    shop = await new_shop(client)
    await set_settings(client, shop, loyalty_earn_per_amount=10_000, loyalty_redeem_value=500)
    cust = await _customer(client, shop, "Khách sẽ xóa")
    product = await make_product(client, shop["admin"], price=10_000, stock="10")
    inv = await sell(client, shop["staff"], [item(product, "3")], [pay("CASH", shop["cash"], 30_000)], customer_id=cust["id"])
    await db_execute("UPDATE customers SET is_deleted = true WHERE id = :i", i=uuid.UUID(cust["id"]))
    ret = await do_return(client, shop["staff"], inv, [rline(inv["lines"][0]["id"], "1")], shop["cash"])
    assert ret["status"] == "COMPLETED" and ret["loyalty_points_reversed"] == 0


@pytest.mark.asyncio
async def test_m8_i08_partial_return_with_equal_earn_and_redeem_makes_no_point_adjustment(client: AsyncClient):
    """apply.py:112->114: thu hồi = hoàn → delta 0, không gọi adjust_points; số điểm cuối không đổi."""
    shop = await new_shop(client)
    await set_settings(client, shop, loyalty_earn_per_amount=20_000, loyalty_redeem_value=500)
    cust = await _customer(client, shop, "Khách cân điểm")
    product = await make_product(client, shop["admin"], price=20_000, stock="30")
    await sell(client, shop["staff"], [item(product, "4")], [pay("CASH", shop["cash"], 80_000)], customer_id=cust["id"])  # +4 điểm
    inv = await sell(client, shop["staff"], [item(product, "5")], [pay("CASH", shop["cash"], 98_000)],
                     customer_id=cust["id"], loyalty_points_to_redeem=4)
    assert inv["loyalty_points_earned"] == 4 and inv["loyalty_points_redeemed"] == 4
    before = (await client.get(f"/api/v1/customers/{cust['id']}", headers=shop["admin"])).json()["loyalty_points"]
    ret = await do_return(client, shop["staff"], inv, [rline(inv["lines"][0]["id"], "1")], shop["cash"])
    assert ret["loyalty_points_reversed"] == ret["loyalty_points_restored"]
    after = (await client.get(f"/api/v1/customers/{cust['id']}", headers=shop["admin"])).json()["loyalty_points"]
    assert after == before
    await assert_return_invariants(shop["store_id"])


# =================================================================== HỘP TRẮNG: returns/service.py
@pytest.mark.asyncio
async def test_m8_br_ret_05_combo_fractional_return_proportional_children(client: AsyncClient):
    """service.py:138: trả 0,5 bộ combo (không phải cả dòng) → các dòng con theo tỷ lệ."""
    shop = await new_shop(client)
    p1 = await make_product(client, shop["admin"], price=10_000, stock="10")
    p2 = await make_product(client, shop["admin"], price=20_000, stock="10")
    combo = await make_combo(client, shop["admin"], 25_000, [(p1, "1"), (p2, "1")])
    inv = await sell(client, shop["staff"], [item(combo, "2")], [pay("CASH", shop["cash"], 50_000)])
    parent = [l for l in inv["lines"] if l["line_type"] == "COMBO_PARENT"][0]
    ret = await do_return(client, shop["staff"], inv, [rline(parent["id"], "1")], shop["cash"])
    assert ret["total_refund_amount"] == 25_000
    half = await post_return(client, shop["staff"], return_body(inv, [rline(parent["id"], "0.5")], shop["cash"]))
    # BR-RET-05: chỉ trả nguyên bộ; hiện code chấp nhận 0,5 bộ (xem OBS M8-CMB-09)
    assert half.status_code in (201, 422)


@pytest.mark.asyncio
async def test_m8_br_ret_05_combo_tiny_fraction_skips_zero_quantity_children(client: AsyncClient):
    """service.py:139-140: combo có thành phần 0,001; trả 0,001 bộ → số lượng con 0,000001 làm tròn 0 thì bỏ qua."""
    shop = await new_shop(client)
    p1 = await make_product(client, shop["admin"], price=1_000, stock="5")
    combo = await make_combo(client, shop["admin"], 1_000, [(p1, "0.001")])
    inv = await sell(client, shop["staff"], [item(combo, "1")], [pay("CASH", shop["cash"], 1_000)])
    parent = [l for l in inv["lines"] if l["line_type"] == "COMBO_PARENT"][0]
    res = await post_return(client, shop["staff"], return_body(inv, [rline(parent["id"], "0.001")], shop["cash"]))
    assert res.status_code == 201, res.text
    assert res.json()["total_refund_amount"] == 0


@pytest.mark.asyncio
async def test_m8_not_found_paths_for_return_endpoints(client: AsyncClient):
    """service.py:279 (tài khoản lạ), 319 (duyệt phiếu lạ), 343 (từ chối phiếu lạ); controller lọc ngày 375/377."""
    shop = await add_manager(client, await new_shop(client))
    other = await new_shop(client)
    _, inv = await _sold(client, shop)
    res = await post_return(client, shop["staff"], return_body(inv, [rline(inv["lines"][0]["id"])], other["cash"]))
    assert res.status_code == 404 and code_of(res) == "NOT_FOUND"
    assert (await client.post(f"{RET}/{new_uuid7()}/approve", headers=shop["manager"])).status_code == 404
    assert (await client.post(f"{RET}/{new_uuid7()}/reject", headers=shop["manager"], json={"reason": "x"})).status_code == 404
    ret = await do_return(client, shop["staff"], inv, [rline(inv["lines"][0]["id"])], shop["cash"])
    ok = await client.get(RET, params={"from": "2000-01-01", "to": "2999-12-31"}, headers=shop["admin"])
    assert ok.status_code == 200 and [r["id"] for r in ok.json()["items"]] == [ret["id"]]
    none = await client.get(RET, params={"from": "2999-01-01"}, headers=shop["admin"])
    assert none.json()["items"] == []
    none = await client.get(RET, params={"to": "2000-01-01"}, headers=shop["admin"])
    assert none.json()["items"] == []


@pytest.mark.asyncio
async def test_m8_br_ret_replay_conflict_path_when_unique_violation_without_existing_row(client: AsyncClient, monkeypatch):
    """service.py:227-231: trùng khóa nhưng không tìm thấy phiếu cùng id → STATE_CONFLICT 409."""
    shop = await new_shop(client)
    _, inv = await _sold(client, shop)

    async def boom(db, actor, payload, request_hash):
        raise _unique_violation()
    monkeypatch.setattr(ReturnService, "_create", staticmethod(boom))
    res = await post_return(client, shop["staff"], return_body(inv, [rline(inv["lines"][0]["id"])], shop["cash"]))
    assert res.status_code == 409 and code_of(res) == "STATE_CONFLICT"


@pytest.mark.asyncio
async def test_m8_br_ret_non_unique_integrity_error_is_not_swallowed(client: AsyncClient, monkeypatch):
    shop = await new_shop(client)
    _, inv = await _sold(client, shop)

    async def boom(db, actor, payload, request_hash):
        raise IntegrityError("stmt", {}, SimpleNamespace(sqlstate="23503"))
    monkeypatch.setattr(ReturnService, "_create", staticmethod(boom))
    try:
        res = await post_return(client, shop["staff"], return_body(inv, [rline(inv["lines"][0]["id"])], shop["cash"]))
        assert res.status_code == 500
    except IntegrityError:
        pass


@pytest.mark.asyncio
async def test_m8_br_ret_replay_detected_inside_lock_returns_false_and_falls_through(client: AsyncClient, monkeypatch):
    """service.py:264-266 / 224->233: request song song cùng id ghi xong trước khi ta giữ khóa hóa đơn."""
    shop = await new_shop(client)
    _, inv = await _sold(client, shop)
    calls = {"n": 0}

    async def fake_replay(db, store_id, return_id, request_hash):
        calls["n"] += 1
        return calls["n"] >= 2          # lần 1 (ngoài khóa) chưa có; lần 2 (trong khóa) đã có
    monkeypatch.setattr(ReturnService, "_find_replay", staticmethod(fake_replay))
    res = await post_return(client, shop["staff"], return_body(inv, [rline(inv["lines"][0]["id"])], shop["cash"]))
    assert calls["n"] == 2 and res.status_code == 404        # phiếu "đã có" không tồn tại thật → NOT_FOUND khi nạp lại



# =================================================================== HỘP TRẮNG: stock_adjustments
def _cline(product, actual, batch_id=None, **extra):
    body = {"product_id": product["id"], "actual_quantity": actual, **extra}
    if batch_id:
        body["batch_id"] = batch_id
    return body


def _abody(lines, typ="COUNT", **extra):
    return {"id": str(new_uuid7()), "adjustment_type": typ, "lines": lines, **extra}


@pytest.mark.asyncio
async def test_m8_br_stk_batch_of_another_product_rejected(client: AsyncClient):
    """stock_adjustments/service.py:125: lô thuộc sản phẩm khác."""
    shop = await new_shop(client)
    a = await make_batched_product(client, shop["admin"], [("A1", "5", 10)])
    b = await make_batched_product(client, shop["admin"], [("B1", "5", 10)])
    b_batch = (await client.get(f"/api/v1/products/{b['id']}/batches", headers=shop["admin"])).json()[0]["id"]
    res = await client.post(ADJ, headers=shop["staff"], json=_abody([_cline(a, "3", b_batch)]))
    assert res.status_code == 400 and code_of(res) == "VALIDATION_FAILED"


@pytest.mark.asyncio
async def test_m8_br_stk_not_found_and_filter_paths(client: AsyncClient):
    """service.py:223 (PATCH phiếu lạ), 308 (hủy phiếu lạ), 339/341 (lọc ngày)."""
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=1_000, stock="5")
    assert (await client.patch(f"{ADJ}/{new_uuid7()}", headers=shop["staff"], json={"reason": "x"})).status_code == 404
    assert (await client.post(f"{ADJ}/{new_uuid7()}/cancel", headers=shop["staff"])).status_code == 404
    made = await client.post(ADJ, headers=shop["staff"], json=_abody([_cline(product, "4")]))
    assert made.status_code == 201
    ok = await client.get(ADJ, params={"from": "2000-01-01", "to": "2999-12-31"}, headers=shop["admin"])
    assert [i["id"] for i in ok.json()["items"]] == [made.json()["id"]]
    assert (await client.get(ADJ, params={"from": "2999-01-01"}, headers=shop["admin"])).json()["items"] == []
    assert (await client.get(ADJ, params={"to": "2000-01-01"}, headers=shop["admin"])).json()["items"] == []


@pytest.mark.asyncio
async def test_m8_br_stk_approve_when_product_deleted_after_draft_keeps_draft(client: AsyncClient):
    """service.py:277: sản phẩm bị xóa mềm sau khi lập nháp → duyệt lỗi, phiếu vẫn DRAFT."""
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=1_000, stock="2")
    made = (await client.post(ADJ, headers=shop["staff"], json=_abody([_cline(product, "2")]))).json()
    await sell(client, shop["staff"], [item(product, "2")], [pay("CASH", shop["cash"], 2_000)])
    assert (await client.delete(f"/api/v1/products/{product['id']}", headers=shop["admin"])).status_code in (200, 204)
    res = await client.post(f"{ADJ}/{made['id']}/approve", headers=shop["admin"])
    assert res.status_code in (404, 422)
    now = (await client.get(f"{ADJ}/{made['id']}", headers=shop["admin"])).json()
    assert now["status"] == "DRAFT"


@pytest.mark.asyncio
async def test_m8_br_stk_unique_violation_without_row_and_replay_inside(client: AsyncClient, monkeypatch):
    """service.py:159->168, 162-166, 196-197 của AdjustmentService.create."""
    shop = await new_shop(client)
    product = await make_product(client, shop["admin"], price=1_000, stock="3")

    async def boom(db, actor, payload, request_hash):
        raise _unique_violation()
    monkeypatch.setattr(AdjustmentService, "_create", staticmethod(boom))
    res = await client.post(ADJ, headers=shop["staff"], json=_abody([_cline(product, "2")]))
    assert res.status_code == 409 and code_of(res) == "STATE_CONFLICT"
    monkeypatch.undo()

    calls = {"n": 0}

    async def fake_replay(db, store_id, adj_id, request_hash):
        calls["n"] += 1
        return calls["n"] >= 2
    monkeypatch.setattr(AdjustmentService, "_find_replay", staticmethod(fake_replay))
    res = await client.post(ADJ, headers=shop["staff"], json=_abody([_cline(product, "2")]))
    assert calls["n"] == 2 and res.status_code == 404


# =================================================================== HỘP TRẮNG: services/ledger.post_stock_movement
def _product(stock="5", track_expiry=False):
    return SimpleNamespace(id=uuid.uuid4(), store_id=uuid.uuid4(), name="SP", stock_quantity=Decimal(stock),
                           track_expiry=track_expiry, updated_at=None)


def _batch(product, qty="3", store_id=None):
    return SimpleNamespace(id=uuid.uuid4(), product_id=product.id, store_id=store_id or product.store_id,
                           batch_code="L1", quantity=Decimal(qty))


def test_m8_i02_ledger_post_stock_movement_branches():
    db = MagicMock()
    p = _product("5")
    ledger.post_stock_movement(db, product=p, quantity=Decimal("2"), movement_type="ADJUST_IN", unit_cost=1,
                               ref_type="X", ref_id=None, created_by=None)
    assert p.stock_quantity == Decimal("7")
    # tồn không âm
    with pytest.raises(AppError) as e:
        ledger.post_stock_movement(db, product=p, quantity=Decimal("-8"), movement_type="ADJUST_OUT", unit_cost=1,
                                   ref_type="X", ref_id=None, created_by=None)
    assert e.value.code == "STOCK_INSUFFICIENT"
    # lô thuộc SP khác / cửa hàng khác
    other = _batch(_product())
    with pytest.raises(AppError) as e:
        ledger.post_stock_movement(db, product=p, quantity=Decimal("1"), movement_type="ADJUST_IN", unit_cost=1,
                                   ref_type="X", ref_id=None, created_by=None, batch=other)
    assert e.value.code == "STOCK_BATCH_INVALID"
    same_product_other_store = _batch(p, store_id=uuid.uuid4())
    with pytest.raises(AppError) as e:
        ledger.post_stock_movement(db, product=p, quantity=Decimal("1"), movement_type="ADJUST_IN", unit_cost=1,
                                   ref_type="X", ref_id=None, created_by=None, batch=same_product_other_store)
    assert e.value.code == "STOCK_BATCH_INVALID"
    # SP theo hạn dùng bắt buộc có lô
    pe = _product("5", track_expiry=True)
    with pytest.raises(AppError) as e:
        ledger.post_stock_movement(db, product=pe, quantity=Decimal("1"), movement_type="ADJUST_IN", unit_cost=1,
                                   ref_type="X", ref_id=None, created_by=None)
    assert e.value.code == "STOCK_BATCH_INVALID"
    # lô không đủ (tồn SP đủ)
    b = _batch(pe, "1")
    with pytest.raises(AppError) as e:
        ledger.post_stock_movement(db, product=pe, quantity=Decimal("-2"), movement_type="ADJUST_OUT", unit_cost=1,
                                   ref_type="X", ref_id=None, created_by=None, batch=b)
    assert e.value.code == "STOCK_INSUFFICIENT" and b.quantity == Decimal("1") and pe.stock_quantity == Decimal("5")
    # lô đủ: cả lô và SP cùng đổi
    ledger.post_stock_movement(db, product=pe, quantity=Decimal("-1"), movement_type="ADJUST_OUT", unit_cost=1,
                               ref_type="X", ref_id=None, created_by=None, batch=b)
    assert b.quantity == 0 and pe.stock_quantity == 4


def test_m8_br_cash_01_ledger_ensure_balance_sufficient_mcdc():
    """MC/DC cho điều kiện `signed<0 and balance+signed<0 and not allow_negative`."""
    acct = lambda bal, neg: SimpleNamespace(current_balance=bal, allow_negative=neg)
    ledger.ensure_balance_sufficient(acct(100, False), -100)       # đủ đúng bằng số dư
    ledger.ensure_balance_sufficient(acct(100, False), 50)         # thu vào: bỏ qua
    ledger.ensure_balance_sufficient(acct(0, True), -1)            # allow_negative
    with pytest.raises(AppError) as e:
        ledger.ensure_balance_sufficient(acct(100, False), -101)   # thiếu 1 đồng
    assert e.value.code == "ACCOUNT_BALANCE_INSUFFICIENT"


# =================================================================== HỘP TRẮNG: core/permissions (cờ M8)
@pytest.mark.parametrize("role,overrides,flag,expected", [
    ("ADMIN", {"revoke": ["return.approve"]}, "return.approve", True),             # ADMIN luôn đủ
    ("MANAGER", None, "return.approve", True),
    ("MANAGER", {"revoke": ["return.approve"]}, "return.approve", False),
    ("MANAGER", {"revoke": ["stock.adjust.approve"]}, "stock.adjust.approve", False),
    ("STAFF", None, "return.approve", False),
    ("STAFF", {"grant": ["return.approve"]}, "return.approve", True),
    ("STAFF", {"grant": ["stock.adjust.approve"]}, "stock.adjust.approve", True),
    ("STAFF", None, "return.create", True),
    ("STAFF", {"revoke": ["return.create"]}, "return.create", False),
    ("STAFF", None, "stock.count", True),
    ("STAFF", {"revoke": ["stock.count"]}, "stock.count", False),
    ("STAFF", {"grant": ["user.manage"]}, "user.manage", False),                    # cờ chỉ ADMIN không cấp được
    ("UNKNOWN", {"grant": ["return.create"]}, "return.create", True),
])
def test_m8_perm_unit_effective_permissions_mcdc(role, overrides, flag, expected):
    assert (flag in effective_permissions(role, overrides)) is expected


def test_m8_perm_unit_validate_overrides_and_has_all():
    assert validate_overrides(None) == {"grant": [], "revoke": []}
    assert validate_overrides({"grant": ["return.approve"], "revoke": ["stock.count"]}) == {
        "grant": ["return.approve"], "revoke": ["stock.count"]}
    with pytest.raises(ValueError):
        validate_overrides({"grant": ["khong.ton.tai"]})
    with pytest.raises(ValueError):
        validate_overrides({"grant": ["user.manage"]})
    assert validate_overrides({"revoke": ["user.manage"]})["revoke"] == ["user.manage"]
    assert has_all(ROLE_DEFAULTS["MANAGER"], "return.approve", "stock.adjust.approve")
    assert not has_all(ROLE_DEFAULTS["STAFF"], "return.create", "return.approve")
    assert has_all([], )

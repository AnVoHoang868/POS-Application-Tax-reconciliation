"""Thông báo: tạo theo luồng nghiệp vụ, đọc/đánh dấu đã đọc, token FCM và worker đẩy (FCM giả)."""
import uuid
from datetime import datetime, timedelta, timezone

import pytest
from httpx import AsyncClient

from app.core.config import settings
from app.core.ids import new_uuid7
from sqlalchemy.ext.asyncio import async_sessionmaker, create_async_engine
from sqlalchemy.pool import NullPool
from app.modules.notifications.fcm import FcmResult, reset_fcm_client, set_fcm_client
from app.modules.notifications.worker import send_due_once
from tests.m3_helpers import create_staff, fetch_rows
from tests.pos import pos_helpers
from tests.reconciliation.m10_helpers import csv_file, import_file, line
from tests.returns.return_helpers import (
    RET, add_manager, do_return, item, make_product, pay, rline, sell,
)
from tests.stock_adjustments.test_stock_adjustments import adj_body, cline, create

NOTI = "/api/v1/notifications"
TOKEN_A = "token-device-a-" + "x" * 40
TOKEN_B = "token-device-b-" + "y" * 40


class FakeFcm:
    """FCM giả: ghi lại các lần gửi và trả kết quả theo từng token."""

    def __init__(self, default: FcmResult = FcmResult.OK):
        self.default, self.by_token, self.sent = default, {}, []

    async def send(self, token, title, body, data):
        self.sent.append({"token": token, "title": title, "body": body, "data": data})
        return self.by_token.get(token, self.default)


@pytest.fixture
async def session_factory():
    """Own engine without a pool: each test runs in its own event loop, so a shared pool would hand out connections of a
    closed loop."""
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    yield async_sessionmaker(engine, expire_on_commit=False)
    await engine.dispose()


@pytest.fixture(autouse=True)
def _no_push_by_default():
    set_fcm_client(None)
    yield
    reset_fcm_client()


async def _shop_with_sale(client: AsyncClient):
    shop = await add_manager(client, await pos_helpers.new_shop(client))
    product = await make_product(client, shop["admin"], price=200_000, stock="5")
    inv = await sell(client, shop["staff"], [item(product, "1")], [pay("CASH", shop["cash"], 200_000)])
    return shop, product, inv


async def _mine(client, headers, **params) -> list[dict]:
    res = await client.get(NOTI, headers=headers, params=params)
    assert res.status_code == 200, res.text
    return res.json()["items"]


async def _staff_return(client, shop, inv) -> dict:
    return await do_return(client, shop["staff"], inv, [rline(inv["lines"][0]["id"], "1")], shop["cash"])


# ----------------------------------------------------------------------------- tạo thông báo theo luồng
@pytest.mark.asyncio
async def test_pending_return_notifies_approvers_but_not_the_cashier(client: AsyncClient):
    shop, _, inv = await _shop_with_sale(client)
    ret = await _staff_return(client, shop, inv)
    assert ret["status"] == "PENDING_APPROVAL"

    for approver in (shop["manager"], shop["admin"]):
        items = await _mine(client, approver)
        assert [i["event_type"] for i in items] == ["RETURN_PENDING"]
        assert items[0]["entity_type"] == "return" and items[0]["entity_id"] == ret["id"]
        assert items[0]["read_at"] is None
    assert await _mine(client, shop["staff"]) == []


@pytest.mark.asyncio
async def test_notification_text_has_no_personal_data(client: AsyncClient):
    shop, _, inv = await _shop_with_sale(client)
    await _staff_return(client, shop, inv)
    n = (await _mine(client, shop["manager"]))[0]
    text = f"{n['title']} {n['body']} {n['data']}"
    assert "200" not in text and shop["cash"]["id"] not in text and inv["id"] not in text


@pytest.mark.asyncio
async def test_approval_and_rejection_notify_the_cashier(client: AsyncClient):
    shop, product, inv = await _shop_with_sale(client)
    ret = await _staff_return(client, shop, inv)
    ok = await client.post(f"{RET}/{ret['id']}/approve", headers=shop["manager"])
    assert ok.status_code == 200
    assert [i["event_type"] for i in await _mine(client, shop["staff"])] == ["RETURN_APPROVED"]

    # a second sale and return, this time rejected
    inv2 = await sell(client, shop["staff"], [item(product, "1")], [pay("CASH", shop["cash"], 200_000)])
    ret2 = await _staff_return(client, shop, inv2)
    bad = await client.post(f"{RET}/{ret2['id']}/reject", headers=shop["manager"], json={"reason": "Hàng đã dùng"})
    assert bad.status_code == 200
    types = [i["event_type"] for i in await _mine(client, shop["staff"])]
    assert types == ["RETURN_REJECTED", "RETURN_APPROVED"]  # newest first


@pytest.mark.asyncio
async def test_resending_the_same_return_does_not_notify_twice(client: AsyncClient):
    shop, _, inv = await _shop_with_sale(client)
    body = {"id": str(new_uuid7()), "invoice_id": inv["id"], "refund_method": "CASH", "account_id": shop["cash"]["id"],
            "lines": [rline(inv["lines"][0]["id"], "1")]}
    first = await client.post(RET, json=body, headers=shop["staff"])
    again = await client.post(RET, json=body, headers=shop["staff"])
    assert first.status_code == 201 and again.status_code == 200
    assert len(await _mine(client, shop["manager"])) == 1


@pytest.mark.asyncio
async def test_stock_count_draft_notifies_approvers_and_approval_notifies_the_author(client: AsyncClient):
    shop = await add_manager(client, await pos_helpers.new_shop(client))
    product = await make_product(client, shop["admin"], stock="10")
    adj = await create(client, shop["staff"], adj_body([cline(product, "8")]))
    assert [i["event_type"] for i in await _mine(client, shop["manager"])] == ["STOCK_COUNT_PENDING"]
    assert await _mine(client, shop["staff"]) == []

    res = await client.post(f"/api/v1/stock-adjustments/{adj['id']}/approve", headers=shop["manager"])
    assert res.status_code == 200, res.text
    assert [i["event_type"] for i in await _mine(client, shop["staff"])] == ["STOCK_COUNT_APPROVED"]


@pytest.mark.asyncio
async def test_statement_import_with_unmatched_credit_notifies_other_reconciliation_managers(client: AsyncClient):
    shop = await pos_helpers.new_shop(client)
    manager = await create_staff(client, shop["admin"], role="MANAGER", grant=["reconciliation.manage"])
    res = await import_file(client, shop["admin"], shop["bank"], csv_file(line(150_000, "Khách chuyển khoản lạ")))
    assert res.status_code == 200, res.text
    items = await _mine(client, manager["headers"])
    assert [i["event_type"] for i in items] == ["BANK_TRANSFER_REVIEW"]
    assert items[0]["entity_type"] == "bank_import" and items[0]["data"]["count"] == 1
    assert await _mine(client, shop["admin"]) == []            # the importer already knows

    # a dry run writes nothing, so it notifies nobody
    dry = await import_file(client, shop["admin"], shop["bank"], csv_file(line(99_000, "Thử")), dry_run=True)
    assert dry.status_code == 200 and len(await _mine(client, manager["headers"])) == 1


# ----------------------------------------------------------------------------- đọc, đánh dấu đã đọc
@pytest.mark.asyncio
async def test_unread_count_and_mark_read(client: AsyncClient):
    shop, product, inv = await _shop_with_sale(client)
    await _staff_return(client, shop, inv)
    inv2 = await sell(client, shop["staff"], [item(product, "1")], [pay("CASH", shop["cash"], 200_000)])
    await _staff_return(client, shop, inv2)

    h = shop["manager"]
    assert (await client.get(f"{NOTI}/unread-count", headers=h)).json() == {"unread": 2}
    items = await _mine(client, h)
    one = await client.post(f"{NOTI}/read", headers=h, json={"ids": [items[0]["id"]]})
    assert one.status_code == 200 and one.json() == {"updated": 1}
    assert (await client.get(f"{NOTI}/unread-count", headers=h)).json() == {"unread": 1}
    assert len(await _mine(client, h, unread_only="true")) == 1

    everything = await client.post(f"{NOTI}/read", headers=h, json={"all": True})
    assert everything.json() == {"updated": 1}
    assert (await client.get(f"{NOTI}/unread-count", headers=h)).json() == {"unread": 0}


@pytest.mark.asyncio
async def test_a_user_cannot_mark_someone_elses_notifications(client: AsyncClient):
    shop, _, inv = await _shop_with_sale(client)
    await _staff_return(client, shop, inv)
    theirs = (await _mine(client, shop["manager"]))[0]
    res = await client.post(f"{NOTI}/read", headers=shop["admin"], json={"ids": [theirs["id"]]})
    assert res.json() == {"updated": 0}
    assert (await _mine(client, shop["manager"]))[0]["read_at"] is None


@pytest.mark.asyncio
async def test_mark_read_needs_ids_or_all_and_pagination(client: AsyncClient):
    shop, _, _ = await _shop_with_sale(client)
    assert (await client.post(f"{NOTI}/read", headers=shop["manager"], json={})).status_code == 400
    assert (await client.get(NOTI, headers=shop["manager"], params={"limit": 0})).status_code == 400
    assert (await client.get(NOTI)).status_code == 401


# ----------------------------------------------------------------------------- token thiết bị
@pytest.mark.asyncio
async def test_register_token_moves_it_to_the_latest_user_and_remove_is_scoped(client: AsyncClient):
    shop = await add_manager(client, await pos_helpers.new_shop(client))
    reg = lambda h, t=TOKEN_A: client.post("/api/v1/devices/push-token", headers=h, json={"token": t, "device_id": "d1"})
    assert (await reg(shop["staff"])).status_code == 204
    assert (await reg(shop["manager"])).status_code == 204          # same phone, other user: token changes owner
    rows = await fetch_rows("SELECT user_id FROM device_tokens WHERE token = :t", t=TOKEN_A)
    assert len(rows) == 1 and str(rows[0][0]) == shop["manager_id"]

    # removing with the wrong user does nothing; the owner can remove it
    other = await client.post("/api/v1/devices/push-token/remove", headers=shop["staff"], json={"token": TOKEN_A})
    assert other.status_code == 204
    assert len(await fetch_rows("SELECT 1 FROM device_tokens WHERE token = :t", t=TOKEN_A)) == 1
    mine = await client.post("/api/v1/devices/push-token/remove", headers=shop["manager"], json={"token": TOKEN_A})
    assert mine.status_code == 204
    assert await fetch_rows("SELECT 1 FROM device_tokens WHERE token = :t", t=TOKEN_A) == []


@pytest.mark.asyncio
async def test_token_validation(client: AsyncClient):
    shop = await pos_helpers.new_shop(client)
    res = await client.post("/api/v1/devices/push-token", headers=shop["admin"], json={"token": "short"})
    assert res.status_code == 400


# ----------------------------------------------------------------------------- push và worker
async def _pending_push_for_manager(client, fake: FakeFcm):
    set_fcm_client(fake)
    shop, _, inv = await _shop_with_sale(client)
    await client.post("/api/v1/devices/push-token", headers=shop["manager"], json={"token": TOKEN_A})
    await _staff_return(client, shop, inv)
    return shop


async def _states(shop) -> list:
    return await fetch_rows(
        "SELECT push_state, push_attempts, next_attempt_at FROM notifications WHERE store_id = :s ORDER BY created_at",
        s=uuid.UUID(shop["store_id"]))


@pytest.mark.asyncio
async def test_without_fcm_configured_notifications_are_skipped_not_queued(client: AsyncClient):
    shop, _, inv = await _shop_with_sale(client)
    await _staff_return(client, shop, inv)
    assert {r[0] for r in await _states(shop)} == {"SKIPPED"}


@pytest.mark.asyncio
async def test_worker_sends_to_the_recipients_device_and_marks_sent(client: AsyncClient, session_factory):
    fake = FakeFcm()
    shop = await _pending_push_for_manager(client, fake)
    await send_due_once(session_factory, fake)                         # the shared test DB may hold other rows too
    mine = [x for x in fake.sent if x["token"] == TOKEN_A]              # only the manager has a device
    assert len(mine) == 1
    sent = mine[0]
    assert sent["title"] == "Phiếu trả chờ duyệt" and sent["data"]["event"] == "RETURN_PENDING"
    assert "notification_id" in sent["data"] and "entity_id" in sent["data"]
    assert sorted(r[0] for r in await _states(shop)) == ["SENT", "SKIPPED"]  # admin has no device: skipped
    before = len(fake.sent)
    await send_due_once(session_factory, fake)
    assert len([x for x in fake.sent[before:] if x["token"] == TOKEN_A]) == 0   # nothing of this shop is sent twice


@pytest.mark.asyncio
async def test_unregistered_token_is_deleted(client: AsyncClient, session_factory):
    fake = FakeFcm(default=FcmResult.UNREGISTERED)
    shop = await _pending_push_for_manager(client, fake)
    await send_due_once(session_factory, fake)
    assert await fetch_rows("SELECT 1 FROM device_tokens WHERE token = :t", t=TOKEN_A) == []
    assert {r[0] for r in await _states(shop)} == {"SKIPPED"}


@pytest.mark.asyncio
async def test_transient_failure_is_retried_later_then_gives_up(client: AsyncClient, session_factory):
    fake = FakeFcm(default=FcmResult.TRANSIENT)
    shop = await _pending_push_for_manager(client, fake)
    now = datetime.now(timezone.utc)
    await send_due_once(session_factory, fake, now=now)
    row = next(r for r in await _states(shop) if r[1] == 1)
    assert row[0] == "PENDING" and row[2] > now                          # scheduled for later, not lost
    await send_due_once(session_factory, fake, now=now)                  # not due again before the retry time
    assert [r[1] for r in await _states(shop)].count(1) == 1             # still one attempt for the manager's row

    later = now
    for _ in range(settings.FCM_MAX_ATTEMPTS):
        later += timedelta(hours=2)
        await send_due_once(session_factory, fake, now=later)
    assert "FAILED" in {r[0] for r in await _states(shop)}


@pytest.mark.asyncio
async def test_rejected_message_fails_without_retry(client: AsyncClient, session_factory):
    fake = FakeFcm(default=FcmResult.REJECTED)
    shop = await _pending_push_for_manager(client, fake)
    await send_due_once(session_factory, fake)
    assert "FAILED" in {r[0] for r in await _states(shop)}
    assert {r[1] for r in await _states(shop)} <= {0}  # no retry was counted

import uuid

import pytest
from httpx import AsyncClient

from tests.helpers import db_execute, ready_staff, register_store

API = "/api/v1/accounts"


async def make_account(client, headers, **kw):
    body = {"name": f"Acc {uuid.uuid4().hex[:6]}", "account_type": "CASH", **kw}
    res = await client.post(API, headers=headers, json=body)
    assert res.status_code == 201, res.text
    return res.json()


async def ledger_sum(account_id):
    rows = await db_execute(
        "SELECT a.opening_balance, a.current_balance, COALESCE(SUM(t.signed_amount), 0) "
        "FROM accounts a LEFT JOIN account_transactions t ON t.account_id = a.id "
        "WHERE a.id = :i GROUP BY a.id", i=account_id)
    opening, current, total = rows[0]
    return int(opening), int(current), int(total)


@pytest.mark.asyncio
async def test_opening_balance_writes_opening_ledger_row_and_invariant(client: AsyncClient):
    o = await register_store(client)
    acc = await make_account(client, o["headers"], opening_balance=5_000_000)
    assert acc["opening_balance"] == 5_000_000 and acc["current_balance"] == 5_000_000
    tx = (await client.get(f"{API}/{acc['id']}/transactions", headers=o["headers"])).json()
    assert tx["total"] == 1
    row = tx["items"][0]
    assert row["txn_type"] == "OPENING" and row["signed_amount"] == 5_000_000 and row["balance_after"] == 5_000_000
    opening, current, total = await ledger_sum(acc["id"])
    assert current == opening  # OPENING row is the opening balance itself
    # zero opening balance writes no row
    zero = await make_account(client, o["headers"])
    assert (await client.get(f"{API}/{zero['id']}/transactions", headers=o["headers"])).json()["total"] == 0


@pytest.mark.asyncio
async def test_adjust_writes_adjustment_row_is_idempotent_and_rejects_noop(client: AsyncClient):
    o = await register_store(client)
    acc = await make_account(client, o["headers"], opening_balance=3_500_000)
    adj_id = str(uuid.uuid4())
    body = {"id": adj_id, "actual_balance": 3_400_000, "reason": "Lệch tiền lẻ cuối ca"}
    res = await client.post(f"{API}/{acc['id']}/adjust", headers=o["headers"], json=body)
    assert res.status_code == 201
    t = res.json()
    assert t["txn_type"] == "ADJUSTMENT" and t["signed_amount"] == -100_000 and t["balance_after"] == 3_400_000
    assert t["note"] == body["reason"]

    replay = await client.post(f"{API}/{acc['id']}/adjust", headers=o["headers"], json=body)
    assert replay.status_code == 200 and replay.json()["id"] == t["id"]
    clash = await client.post(f"{API}/{acc['id']}/adjust", headers=o["headers"],
                              json={**body, "actual_balance": 1})
    assert clash.status_code == 409 and clash.json()["code"] == "DUPLICATE_REQUEST"

    same = await client.post(f"{API}/{acc['id']}/adjust", headers=o["headers"],
                             json={"id": str(uuid.uuid4()), "actual_balance": 3_400_000, "reason": "no change"})
    assert same.status_code == 409 and same.json()["code"] == "STATE_CONFLICT"

    cur = (await client.get(f"{API}/{acc['id']}", headers=o["headers"])).json()
    assert cur["current_balance"] == 3_400_000
    opening, current, total = await ledger_sum(acc["id"])
    assert current == total  # OPENING + ADJUSTMENT rows sum to the balance (I-05)
    audit = await db_execute("SELECT count(*) FROM audit_logs WHERE function_module='ACCOUNT' AND action_type='ADJUST' AND store_id=:s",
                             s=o["store_id"])
    assert audit[0][0] == 1


@pytest.mark.asyncio
async def test_transfer_moves_money_between_accounts_with_two_linked_rows(client: AsyncClient):
    o = await register_store(client)
    cash = await make_account(client, o["headers"], opening_balance=5_000_000)
    bank = await make_account(client, o["headers"], account_type="BANK", opening_balance=1_000_000,
                              bank_code="MB", account_number=f"9{uuid.uuid4().int % 10**9}")
    tid = str(uuid.uuid4())
    body = {"id": tid, "from_account_id": cash["id"], "to_account_id": bank["id"], "amount": 2_000_000, "note": "nộp ngân hàng"}
    res = await client.post(f"{API}/transfer", headers=o["headers"], json=body)
    assert res.status_code == 201
    out, inn = res.json()["transactions"]
    assert out["txn_type"] == "TRANSFER_OUT" and out["signed_amount"] == -2_000_000
    assert inn["txn_type"] == "TRANSFER_IN" and inn["signed_amount"] == 2_000_000
    assert out["ref_id"] == inn["ref_id"] == tid and out["ref_type"] == "ACCOUNT_TRANSFER"

    summary = (await client.get(f"{API}/summary", headers=o["headers"])).json()
    assert summary["cash_balance"] == 3_000_000 and summary["bank_balance"] == 3_000_000
    assert summary["total_balance"] == 6_000_000  # unchanged by the transfer

    replay = await client.post(f"{API}/transfer", headers=o["headers"], json=body)
    assert replay.status_code == 200
    again = (await client.get(f"{API}/{cash['id']}", headers=o["headers"])).json()
    assert again["current_balance"] == 3_000_000  # not applied twice
    clash = await client.post(f"{API}/transfer", headers=o["headers"], json={**body, "amount": 5})
    assert clash.json()["code"] == "DUPLICATE_REQUEST"

    for a in (cash, bank):
        opening, current, total = await ledger_sum(a["id"])
        assert current == total


@pytest.mark.asyncio
async def test_transfer_validations(client: AsyncClient):
    o = await register_store(client)
    a = await make_account(client, o["headers"], opening_balance=1000)
    b = await make_account(client, o["headers"])
    same = await client.post(f"{API}/transfer", headers=o["headers"], json={
        "id": str(uuid.uuid4()), "from_account_id": a["id"], "to_account_id": a["id"], "amount": 1})
    assert same.status_code == 422 and same.json()["code"] == "ACCOUNT_SAME_TRANSFER"
    short = await client.post(f"{API}/transfer", headers=o["headers"], json={
        "id": str(uuid.uuid4()), "from_account_id": a["id"], "to_account_id": b["id"], "amount": 5000})
    assert short.status_code == 422 and short.json()["code"] == "ACCOUNT_BALANCE_INSUFFICIENT"
    zero = await client.post(f"{API}/transfer", headers=o["headers"], json={
        "id": str(uuid.uuid4()), "from_account_id": a["id"], "to_account_id": b["id"], "amount": 0})
    assert zero.status_code == 400
    # allow_negative lets a ledger go below zero
    neg = await make_account(client, o["headers"], allow_negative=True)
    ok = await client.post(f"{API}/transfer", headers=o["headers"], json={
        "id": str(uuid.uuid4()), "from_account_id": neg["id"], "to_account_id": b["id"], "amount": 700})
    assert ok.status_code == 201
    assert (await client.get(f"{API}/{neg['id']}", headers=o["headers"])).json()["current_balance"] == -700


@pytest.mark.asyncio
async def test_close_account_rules(client: AsyncClient):
    o = await register_store(client)
    cash = (await client.get(API, headers=o["headers"])).json()[0]
    # last active cash account cannot be closed
    last = await client.post(f"{API}/{cash['id']}/close", headers=o["headers"])
    assert last.status_code == 409 and last.json()["code"] == "STATE_CONFLICT"

    wallet = await make_account(client, o["headers"], account_type="E_WALLET", opening_balance=100)
    full = await client.post(f"{API}/{wallet['id']}/close", headers=o["headers"])
    assert full.status_code == 422 and full.json()["code"] == "ACCOUNT_NOT_EMPTY"
    await client.post(f"{API}/{wallet['id']}/adjust", headers=o["headers"],
                      json={"id": str(uuid.uuid4()), "actual_balance": 0, "reason": "rút hết"})
    closed = await client.post(f"{API}/{wallet['id']}/close", headers=o["headers"])
    assert closed.status_code == 200 and closed.json()["status"] == "CLOSED" and closed.json()["closed_at"]

    again = await client.post(f"{API}/{wallet['id']}/close", headers=o["headers"])
    assert again.json()["code"] == "ACCOUNT_CLOSED"
    patch = await client.patch(f"{API}/{wallet['id']}", headers=o["headers"], json={"name": "x"})
    assert patch.json()["code"] == "ACCOUNT_CLOSED"
    adj = await client.post(f"{API}/{wallet['id']}/adjust", headers=o["headers"],
                            json={"id": str(uuid.uuid4()), "actual_balance": 5, "reason": "closed acct"})
    assert adj.json()["code"] == "ACCOUNT_CLOSED"
    other = await make_account(client, o["headers"])
    tr = await client.post(f"{API}/transfer", headers=o["headers"], json={
        "id": str(uuid.uuid4()), "from_account_id": other["id"], "to_account_id": wallet["id"], "amount": 1})
    assert tr.json()["code"] == "ACCOUNT_CLOSED"


@pytest.mark.asyncio
async def test_bank_account_rules(client: AsyncClient):
    a = await register_store(client, "a")
    b = await register_store(client, "b")
    number = f"7{uuid.uuid4().int % 10**9}"
    miss = await client.post(API, headers=a["headers"], json={"name": "NoCode", "account_type": "BANK"})
    assert miss.status_code == 400
    first = await make_account(client, a["headers"], account_type="BANK", bank_code="VCB", account_number=number)
    dup = await client.post(API, headers=b["headers"], json={
        "name": "Mine", "account_type": "BANK", "bank_code": "VCB", "account_number": number})
    assert dup.status_code == 409 and dup.json()["code"] == "BANK_ACCOUNT_DUPLICATE"
    # closing frees the number
    await client.post(f"{API}/{first['id']}/close", headers=a["headers"])
    reuse = await client.post(API, headers=b["headers"], json={
        "name": "Mine", "account_type": "BANK", "bank_code": "VCB", "account_number": number})
    assert reuse.status_code == 201


@pytest.mark.asyncio
async def test_account_permissions_by_role(client: AsyncClient):
    o = await register_store(client)
    mgr = await ready_staff(client, o["headers"], "MANAGER", "mgr")
    staff = await ready_staff(client, o["headers"], "STAFF", "st")
    acc = (await client.get(API, headers=o["headers"])).json()[0]
    # STAFF: nothing
    for r in (await client.get(API, headers=staff["headers"]),
              await client.get(f"{API}/summary", headers=staff["headers"]),
              await client.get(f"{API}/{acc['id']}/transactions", headers=staff["headers"])):
        assert r.status_code == 403 and r.json()["code"] == "PERMISSION_DENIED"
    # MANAGER: view yes, mutate no (transfer allowed via cashbook.write)
    assert (await client.get(API, headers=mgr["headers"])).status_code == 200
    assert (await client.get(f"{API}/summary", headers=mgr["headers"])).status_code == 200
    assert (await client.post(API, headers=mgr["headers"], json={"name": "m"})).status_code == 403
    assert (await client.patch(f"{API}/{acc['id']}", headers=mgr["headers"], json={"name": "m"})).status_code == 403
    assert (await client.post(f"{API}/{acc['id']}/close", headers=mgr["headers"])).status_code == 403
    assert (await client.post(f"{API}/{acc['id']}/adjust", headers=mgr["headers"],
                              json={"id": str(uuid.uuid4()), "actual_balance": 9, "reason": "nope"})).status_code == 403
    other = await make_account(client, o["headers"], opening_balance=50)
    tr = await client.post(f"{API}/transfer", headers=mgr["headers"], json={
        "id": str(uuid.uuid4()), "from_account_id": other["id"], "to_account_id": acc["id"], "amount": 10})
    assert tr.status_code == 201
    # STAFF cannot transfer
    nope = await client.post(f"{API}/transfer", headers=staff["headers"], json={
        "id": str(uuid.uuid4()), "from_account_id": other["id"], "to_account_id": acc["id"], "amount": 10})
    assert nope.status_code == 403


@pytest.mark.asyncio
async def test_account_tenant_isolation(client: AsyncClient):
    a = await register_store(client, "a")
    b = await register_store(client, "b")
    victim = await make_account(client, b["headers"], opening_balance=100)
    mine = await make_account(client, a["headers"], opening_balance=100)
    for method, path, body in [
        ("get", f"{API}/{victim['id']}", None),
        ("get", f"{API}/{victim['id']}/transactions", None),
        ("patch", f"{API}/{victim['id']}", {"name": "pwn"}),
        ("post", f"{API}/{victim['id']}/close", None),
        ("post", f"{API}/{victim['id']}/adjust", {"id": str(uuid.uuid4()), "actual_balance": 0, "reason": "pwn"}),
        ("post", f"{API}/transfer", {"id": str(uuid.uuid4()), "from_account_id": mine["id"],
                                      "to_account_id": victim["id"], "amount": 1}),
    ]:
        r = await getattr(client, method)(path, headers=a["headers"], **({"json": body} if body else {}))
        assert r.status_code == 404 and r.json()["code"] == "NOT_FOUND", (method, path)
    assert (await client.get(f"{API}/{victim['id']}", headers=b["headers"])).json()["current_balance"] == 100
    assert (await client.get(f"{API}/{mine['id']}", headers=a["headers"])).json()["current_balance"] == 100


@pytest.mark.asyncio
async def test_transactions_filters_and_cursor(client: AsyncClient):
    o = await register_store(client)
    acc = await make_account(client, o["headers"], opening_balance=1000)
    for i, target in enumerate([900, 1500, 1200]):
        await client.post(f"{API}/{acc['id']}/adjust", headers=o["headers"],
                          json={"id": str(uuid.uuid4()), "actual_balance": target, "reason": f"adj {i}"})
    allrows = (await client.get(f"{API}/{acc['id']}/transactions", headers=o["headers"])).json()
    assert allrows["total"] == 4
    assert [r["balance_after"] for r in allrows["items"]] == [1200, 1500, 900, 1000]  # newest first
    adj_only = (await client.get(f"{API}/{acc['id']}/transactions?txn_type=ADJUSTMENT", headers=o["headers"])).json()
    assert adj_only["total"] == 3

    p1 = (await client.get(f"{API}/{acc['id']}/transactions?limit=3", headers=o["headers"])).json()
    assert len(p1["items"]) == 3 and p1["next_cursor"]
    p2 = (await client.get(f"{API}/{acc['id']}/transactions?limit=3&cursor={p1['next_cursor']}", headers=o["headers"])).json()
    assert len(p2["items"]) == 1 and p2["next_cursor"] is None

    # dates are Vietnam business days: today is included, a past window is not
    from datetime import datetime, timedelta
    from zoneinfo import ZoneInfo
    today = datetime.now(ZoneInfo("Asia/Ho_Chi_Minh")).date()
    inc = (await client.get(f"{API}/{acc['id']}/transactions?from={today}&to={today}", headers=o["headers"])).json()
    assert inc["total"] == 4
    old = today - timedelta(days=10)
    exc = (await client.get(f"{API}/{acc['id']}/transactions?from={old}&to={old}", headers=o["headers"])).json()
    assert exc["total"] == 0


@pytest.mark.asyncio
async def test_account_update_default_flag_and_duplicate_names(client: AsyncClient):
    o = await register_store(client)
    a = await make_account(client, o["headers"], name="Két 2", is_default=True)
    default_cash = [x for x in (await client.get(API, headers=o["headers"])).json() if x["is_default"]]
    assert [x["id"] for x in default_cash] == [a["id"]]  # the original default was cleared
    dup = await client.post(API, headers=o["headers"], json={"name": "Két 2"})
    assert dup.status_code == 409
    upd = await client.patch(f"{API}/{a['id']}", headers=o["headers"], json={"name": "Két chính", "fee_rate": "0.005"})
    assert upd.status_code == 200 and upd.json()["name"] == "Két chính"
    off = await client.patch(f"{API}/{a['id']}", headers=o["headers"], json={"status": "INACTIVE"})
    assert off.json()["status"] == "INACTIVE" and off.json()["is_default"] is False
    bad = await client.patch(f"{API}/{a['id']}", headers=o["headers"], json={"status": "CLOSED"})
    assert bad.status_code == 400  # closing goes through POST /close

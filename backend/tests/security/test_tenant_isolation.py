"""Multi-store isolation: a user of store B can never read, change or reference data of store A.

Every resource below is created in store A (the victim). Store B (the attacker) then calls every by-id endpoint with
A's ids, searches for A's data, and tries to reference A's ids from B's own writes. Expected: 404/403 and no change.
Rows of another store are reported as "not found" (404) so ids cannot even be probed for existence.
"""
import uuid
from datetime import datetime, timedelta, timezone

import jwt
import pytest
from httpx import AsyncClient

from app.core.config import settings
from app.core.ids import new_uuid7
from tests.m3_helpers import create_receipt, create_supplier, line, receipt_payload, unique_code
from tests.pos.pos_helpers import checkout, checkout_body, item, make_product, new_shop, pay, sell
from tests.returns.return_helpers import rline, return_body

DENIED = (403, 404)


def _iso(days: float) -> str:
    return (datetime.now(timezone.utc) + timedelta(days=days)).isoformat()


async def _victim(client: AsyncClient) -> dict:
    """Store A with one of each business object the attacker will try to reach."""
    a = await new_shop(client, cash_opening=1_000_000)
    h = a["admin"]
    a["product"] = await make_product(client, h, price=100_000, stock="20")
    a["supplier"] = await create_supplier(client, h)
    res = await client.post("/api/v1/customers", headers=h, json={"name": "Khách của A", "phone": "0912345678"})
    assert res.status_code == 201, res.text
    a["customer"] = res.json()
    res = await client.post("/api/v1/vouchers", headers=h, json={
        "code": unique_code("KM"), "name": "Voucher A", "discount_type": "PERCENT", "discount_value": 10,
        "start_date": _iso(-1), "end_date": _iso(30)})
    assert res.status_code == 201, res.text
    a["voucher"] = res.json()
    a["invoice"] = await sell(client, h, [item(a["product"], "2")], [pay("CASH", a["cash"], 200_000)])
    a["receipt"] = await create_receipt(client, h, receipt_payload(
        a["supplier"]["id"], [line(a["product"]["id"], "5", 10_000)]))
    res = await client.post("/api/v1/returns", headers=h, json=return_body(
        a["invoice"], [rline(a["invoice"]["lines"][0]["id"], "1")], a["cash"]))
    assert res.status_code == 201, res.text
    a["return"] = res.json()
    return a


def _attacks(a: dict) -> list[tuple[str, str, dict | None]]:
    """(method, path, json) for every by-id endpoint, using store A's ids."""
    p, c, s = a["product"]["id"], a["customer"]["id"], a["supplier"]["id"]
    acc, v, inv, rec, staff = a["cash"]["id"], a["voucher"]["id"], a["invoice"]["id"], a["receipt"]["id"], a["staff_id"]
    api = "/api/v1"
    out = [
        ("GET", f"{api}/products/{p}", None), ("GET", f"{api}/products/{p}/batches", None),
        ("PATCH", f"{api}/products/{p}", {"name": "bi doi ten"}), ("DELETE", f"{api}/products/{p}", None),
        ("GET", f"{api}/customers/{c}", None), ("GET", f"{api}/customers/{c}/invoices", None),
        ("PATCH", f"{api}/customers/{c}", {"name": "bi doi ten"}), ("DELETE", f"{api}/customers/{c}", None),
        ("GET", f"{api}/suppliers/{s}", None), ("PATCH", f"{api}/suppliers/{s}", {"name": "bi doi ten"}),
        ("DELETE", f"{api}/suppliers/{s}", None),
        ("GET", f"{api}/accounts/{acc}", None), ("GET", f"{api}/accounts/{acc}/transactions", None),
        ("PATCH", f"{api}/accounts/{acc}", {"name": "bi doi ten"}),
        ("POST", f"{api}/accounts/{acc}/adjust", {"id": str(new_uuid7()), "actual_balance": 1, "reason": "tan cong"}),
        ("POST", f"{api}/accounts/{acc}/close", {}),
        ("GET", f"{api}/vouchers/{v}", None), ("PATCH", f"{api}/vouchers/{v}", {"name": "bi doi ten"}),
        ("DELETE", f"{api}/vouchers/{v}", None),
        ("GET", f"{api}/pos/invoices/{inv}", None), ("GET", f"{api}/pos/invoices/{inv}/receipt", None),
        ("POST", f"{api}/pos/invoices/{inv}/cancel-pending", {"reason": "tan cong"}),
        ("GET", f"{api}/import-receipts/{rec}", None), ("POST", f"{api}/import-receipts/{rec}/cancel", {"reason": "tan cong"}),
        ("GET", f"{api}/users/{staff}", None), ("PATCH", f"{api}/users/{staff}", {"full_name": "bi doi ten"}),
        ("POST", f"{api}/users/{staff}/lock", {}), ("POST", f"{api}/users/{staff}/reset-password", {"new_password": "Hacked12345"}),
        ("DELETE", f"{api}/users/{staff}", None),
    ]
    r = a["return"]["id"]
    out += [("GET", f"{api}/returns/{r}", None), ("POST", f"{api}/returns/{r}/approve", {}),
            ("POST", f"{api}/returns/{r}/reject", {"reason": "tan cong"})]
    return out


@pytest.mark.asyncio
async def test_attack_requests_are_well_formed_for_the_owner(client: AsyncClient):
    """Control: the same requests are valid when sent by the owner (never a validation error), so a 404 in the
    isolation test really means "not your store" and not "malformed body"."""
    a = await _victim(client)
    for method, path, body in _attacks(a):
        res = await client.request(method, path, headers=a["admin"], json=body)
        data = res.json()
        code = data.get("code") if isinstance(data, dict) else None
        assert code != "VALIDATION_FAILED", f"{method} {path} is malformed: {data}"


@pytest.mark.asyncio
async def test_other_store_cannot_touch_any_by_id_resource(client: AsyncClient):
    a = await _victim(client)
    b = await new_shop(client, with_staff=False)

    leaks = []
    for method, path, body in _attacks(a):
        res = await client.request(method, path, headers=b["admin"], json=body)
        if res.status_code not in DENIED:
            leaks.append(f"{method} {path} -> {res.status_code}")
    assert not leaks, "store B reached store A through:\n" + "\n".join(leaks)

    # The attempts changed nothing: every A object is intact and still readable by its owner.
    h = a["admin"]
    assert (await client.get(f"/api/v1/products/{a['product']['id']}", headers=h)).json()["name"] == a["product"]["name"]
    assert (await client.get(f"/api/v1/customers/{a['customer']['id']}", headers=h)).json()["name"] == "Khách của A"
    assert (await client.get(f"/api/v1/suppliers/{a['supplier']['id']}", headers=h)).json()["name"] == a["supplier"]["name"]
    assert (await client.get(f"/api/v1/vouchers/{a['voucher']['id']}", headers=h)).json()["name"] == "Voucher A"
    assert (await client.get(f"/api/v1/accounts/{a['cash']['id']}", headers=h)).status_code == 200
    staff = (await client.get(f"/api/v1/users/{a['staff_id']}", headers=h)).json()
    assert staff["status"] == "ACTIVE" and staff["full_name"] != "bi doi ten"
    assert (await client.get(f"/api/v1/pos/invoices/{a['invoice']['id']}", headers=h)).status_code == 200


@pytest.mark.asyncio
async def test_lists_and_searches_never_return_other_store_data(client: AsyncClient):
    a = await _victim(client)
    b = await new_shop(client, with_staff=False)
    secrets = [a["product"]["id"], a["product"]["name"], a["product"]["sku"], a["customer"]["id"], "0912345678",
               a["supplier"]["id"], a["supplier"]["name"], a["voucher"]["code"], a["invoice"]["id"],
               a["receipt"]["id"], a["staff_id"]]
    lists = ["/api/v1/products", "/api/v1/customers", "/api/v1/suppliers", "/api/v1/accounts", "/api/v1/vouchers",
             "/api/v1/pos/invoices", "/api/v1/import-receipts", "/api/v1/users", "/api/v1/supplier-debts"]
    for path in lists:
        res = await client.get(path, headers=b["admin"])
        assert res.status_code == 200, f"{path}: {res.status_code}"
        for secret in secrets:
            assert secret not in res.text, f"{path} leaks {secret!r} of another store"

    searches = [("/api/v1/products", a["product"]["sku"]), ("/api/v1/products", a["product"]["name"]),
                ("/api/v1/customers", "0912345678"), ("/api/v1/customers", "Khách của A"),
                ("/api/v1/suppliers", a["supplier"]["name"]), ("/api/v1/vouchers", a["voucher"]["code"]),
                ("/api/v1/pos/invoices", a["invoice"]["id"])]
    for path, term in searches:
        res = await client.get(path, headers=b["admin"], params={"q": term})
        assert res.status_code == 200, f"{path}?q={term}: {res.status_code}"
        assert a["product"]["id"] not in res.text and a["customer"]["id"] not in res.text, f"{path}?q= leaks data"
        assert res.json()["items"] == [] if isinstance(res.json(), dict) and "items" in res.json() else True


@pytest.mark.asyncio
async def test_other_store_cannot_reference_foreign_ids_in_its_own_writes(client: AsyncClient):
    """The attacker owns the request but names A's product / account / supplier / invoice inside it."""
    a = await _victim(client)
    b = await new_shop(client, cash_opening=500_000, with_staff=False)
    hb = b["admin"]
    balance_a = (await client.get(f"/api/v1/accounts/{a['cash']['id']}", headers=a["admin"])).json()["current_balance"]

    # Sell A's product, paying into B's own account.
    res = await checkout(client, hb, checkout_body([item(a["product"], "1")], [pay("CASH", b["cash"], 100_000)]))
    assert res.status_code in (400, 404, 422), res.text
    # Sell B's own product but route the money into A's account.
    own = await make_product(client, hb, price=100_000, stock="5")
    res = await checkout(client, hb, checkout_body([item(own, "1")], [pay("CASH", a["cash"], 100_000)]))
    assert res.status_code in (400, 404, 422), res.text
    # Goods receipt from A's supplier, for A's product, paid from A's account.
    res = await client.post("/api/v1/import-receipts", headers=hb, json=receipt_payload(
        a["supplier"]["id"], [line(a["product"]["id"], "1", 1_000)], paid_amount=1_000, account_id=a["cash"]["id"]))
    assert res.status_code in (400, 404, 422), res.text
    # Move money out of A's account into B's.
    res = await client.post("/api/v1/accounts/transfer", headers=hb, json={
        "id": str(new_uuid7()), "from_account_id": a["cash"]["id"], "to_account_id": b["cash"]["id"], "amount": 10_000})
    assert res.status_code in (400, 404, 422), res.text
    # Return goods of A's invoice.
    res = await client.post("/api/v1/returns", headers=hb, json=return_body(
        a["invoice"], [rline(a["invoice"]["lines"][0]["id"], "1")], b["cash"]))
    assert res.status_code in (400, 404, 422), res.text

    assert (await client.get(f"/api/v1/accounts/{a['cash']['id']}", headers=a["admin"])).json()["current_balance"] == balance_a


@pytest.mark.asyncio
async def test_token_claims_cannot_move_a_user_into_another_store(client: AsyncClient):
    """Even a correctly signed token claiming store A for a store-B user is resolved by the database, not the claim."""
    a = await _victim(client)
    b = await new_shop(client, with_staff=False)
    me = (await client.get("/api/v1/auth/me", headers=b["admin"])).json()
    forged = jwt.encode({"sub": me["user"]["id"], "store_id": a["store_id"], "role": "ADMIN", "tv": 0,
                         "exp": datetime.now(timezone.utc) + timedelta(minutes=5)},
                        settings.JWT_SECRET_KEY, algorithm=settings.JWT_ALGORITHM)
    res = await client.get(f"/api/v1/products/{a['product']['id']}", headers={"Authorization": f"Bearer {forged}"})
    assert res.status_code in (401, 403, 404), f"forged store_id claim reached store A data: {res.status_code}"


@pytest.mark.asyncio
@pytest.mark.parametrize("make_token", [
    lambda uid, sid: jwt.encode({"sub": uid, "store_id": sid, "role": "ADMIN", "tv": 0}, "wrong-key" * 6, algorithm="HS256"),
    lambda uid, sid: jwt.encode({"sub": uid, "store_id": sid, "role": "ADMIN", "tv": 0}, None, algorithm="none"),
    lambda uid, sid: "not.a.jwt",
])
async def test_forged_or_unsigned_tokens_are_rejected(client: AsyncClient, make_token):
    a = await new_shop(client, with_staff=False)
    token = make_token(a["admin_id"], a["store_id"])
    res = await client.get("/api/v1/products", headers={"Authorization": f"Bearer {token}"})
    assert res.status_code == 401, res.text


@pytest.mark.asyncio
async def test_requests_without_a_token_are_rejected_everywhere(client: AsyncClient):
    a = await _victim(client)
    for method, path, body in _attacks(a):
        res = await client.request(method, path, json=body)
        assert res.status_code == 401, f"{method} {path} answered {res.status_code} without a token"

"""S5: permission matrix (no flag, tax.view read only, delegated tax.manage), store isolation, EXPIRED read-only mode,
request validation and the keyset list of declarations."""
import uuid

import pytest

from app.core.config import settings
from tests.helpers import db_execute, ready_staff, register_store
from tests.tax.declaration_api_helpers import (
    DECL, PERCENT, body, clock, create, finalize, preview, put_profile, quarter, seed_case_b,
)
from tests.tax.source_helpers import shop_with_cash

__all__ = ["clock"]
SUBMIT = {"submitted_at": "2026-12-15T05:00:00Z", "submission_ref": "HTKK-1"}


async def _shop_with_draft(client) -> tuple[dict, dict]:
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await seed_case_b(client, shop)
    return shop, (await create(client, shop["admin"], quarter(1))).json()


async def _writes(client, headers: dict, declaration_id: str) -> list:
    url = f"{DECL}/{declaration_id}"
    return [
        await client.post(DECL, headers=headers, json=quarter(1)),
        await client.post(f"{url}/finalize", headers=headers, json={"inputs_hash": "a" * 64}),
        await client.post(f"{url}/amend", headers=headers),
        await client.post(f"{url}/submitted", headers=headers, json=SUBMIT),
    ]


async def _reads(client, headers: dict, declaration_id: str) -> list:
    return [
        await client.post(f"{DECL}/preview", headers=headers, json=quarter(1)),
        await client.get(DECL, headers=headers),
        await client.get(f"{DECL}/{declaration_id}", headers=headers),
    ]


@pytest.mark.parametrize("role", ["MANAGER", "STAFF"])
async def test_role_without_flags_is_denied_everywhere(client, role):
    shop, draft = await _shop_with_draft(client)
    staff = await ready_staff(client, shop["admin"], role=role)

    for res in [*await _reads(client, staff["headers"], draft["id"]), *await _writes(client, staff["headers"],
                                                                                     draft["id"])]:
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED", res.text


async def test_tax_view_reads_but_cannot_write(client):
    shop, draft = await _shop_with_draft(client)
    viewer = await ready_staff(client, shop["admin"], role="STAFF", permissions={"grant": ["tax.view"]})

    assert [r.status_code for r in await _reads(client, viewer["headers"], draft["id"])] == [200, 200, 200]
    for res in await _writes(client, viewer["headers"], draft["id"]):
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"
    assert (await client.get(f"{DECL}/{draft['id']}", headers=shop["admin"])).json()["status"] == "DRAFT"


async def test_staff_with_delegated_tax_manage_can_run_the_whole_flow(client):
    shop, _ = await _shop_with_draft(client)
    staff = await ready_staff(client, shop["admin"], role="STAFF", permissions={"grant": ["tax.manage"]})
    seen = await preview(client, staff["headers"], quarter(2))
    made = await create(client, staff["headers"], quarter(2))
    done = await finalize(client, staff["headers"], made.json()["id"], seen.json()["inputs_hash"])
    submitted = await client.post(f"{DECL}/{made.json()['id']}/submitted", headers=staff["headers"], json=SUBMIT)
    amended = await client.post(f"{DECL}/{made.json()['id']}/amend", headers=staff["headers"])

    assert [r.status_code for r in (seen, made, done, submitted, amended)] == [200, 201, 200, 200, 201]
    audit = await db_execute("SELECT action_type FROM audit_logs WHERE store_id = :s AND user_id::text = :u AND action_type "
                             "LIKE 'DECLARATION_%' ORDER BY id", s=shop["store_id"], u=staff["id"])
    assert [a[0] for a in audit] == ["DECLARATION_DRAFT", "DECLARATION_FINALIZE", "DECLARATION_SUBMITTED",
                                  "DECLARATION_AMEND"]


async def test_missing_token_is_401(client):
    for res in (await client.get(DECL), await client.post(DECL, json=quarter(1)),
                await client.post(f"{DECL}/preview", json=quarter(1))):
        assert res.status_code == 401


async def test_other_store_gets_404_everywhere_and_sees_nothing(client):
    shop, draft = await _shop_with_draft(client)
    other = await shop_with_cash(client)
    await put_profile(client, other, PERCENT)

    url = f"{DECL}/{draft['id']}"
    for res in (await client.get(url, headers=other["admin"]),
                await client.post(f"{url}/finalize", headers=other["admin"], json={"inputs_hash": "a" * 64}),
                await client.post(f"{url}/amend", headers=other["admin"]),
                await client.post(f"{url}/submitted", headers=other["admin"], json=SUBMIT)):
        assert res.status_code == 404 and res.json()["code"] == "NOT_FOUND", res.text
    missing = await client.get(f"{DECL}/{uuid.uuid4()}", headers=shop["admin"])
    assert missing.status_code == 404
    assert (await client.get(DECL, headers=other["admin"])).json()["items"] == []
    assert (await client.get(url, headers=shop["admin"])).json()["status"] == "DRAFT"
    own = await create(client, other["admin"], quarter(1))                         # same period, own data
    assert own.status_code == 201 and own.json()["id"] != draft["id"] and own.json()["revenue_total"] == 0


async def test_expired_subscription_reads_and_previews_but_writes_are_blocked(client, monkeypatch):
    shop, draft = await _shop_with_draft(client)
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    await db_execute("UPDATE store_subscriptions SET status = 'EXPIRED' WHERE store_id = :s", s=shop["store_id"])

    assert [r.status_code for r in await _reads(client, shop["admin"], draft["id"])] == [200, 200, 200]
    for res in await _writes(client, shop["admin"], draft["id"]):
        assert res.status_code == 403 and res.json()["code"] == "SUBSCRIPTION_READ_ONLY", res.text


@pytest.mark.parametrize("payload", [
    {"tax_year": 2025, "period_type": "QUARTER", "period_no": 1},
    {"tax_year": 2101, "period_type": "QUARTER", "period_no": 1},
    {"tax_year": 2026, "period_type": "QUARTER", "period_no": 0},
    {"tax_year": 2026, "period_type": "QUARTER", "period_no": 5},
    {"tax_year": 2026, "period_type": "ANNUAL_NOTICE", "period_no": 1},
    {"tax_year": 2026, "period_type": "ANNUAL_SETTLEMENT", "period_no": 4},
])
async def test_invalid_period_is_400(client, payload):
    shop = await shop_with_cash(client)
    for call in (preview, create):
        res = await call(client, shop["admin"], payload)
        assert res.status_code == 400 and res.json()["code"] == "TAX_PERIOD_INVALID", res.text


@pytest.mark.parametrize("payload", [
    {"tax_year": 2026, "period_type": "MONTH", "period_no": 1},
    {"tax_year": "2026", "period_type": "QUARTER", "period_no": 1},
    {"period_type": "QUARTER", "period_no": 1},
    {**quarter(1), "store_id": str(uuid.uuid4())},                                 # storeId never from the body
    {**quarter(1), "status": "FINALIZED"},
    {**quarter(1), "manual_inputs": {"pit_provisional_paid": 5}},                  # only the settlement reads them
    {**body("ANNUAL_SETTLEMENT"), "manual_inputs": {"pit_provisional_paid": -1}},
    {**body("ANNUAL_SETTLEMENT"), "manual_inputs": {"pit_provisional_paid": 1.5}},
    {**body("ANNUAL_SETTLEMENT"), "manual_inputs": {"extra": 1}},
])
async def test_bad_body_is_400_validation_failed(client, payload):
    shop = await shop_with_cash(client)
    for call in (preview, create):
        res = await call(client, shop["admin"], payload)
        assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED", res.text


async def test_preview_writes_nothing_and_unknown_id_formats(client):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)

    res = await preview(client, shop["admin"], quarter(1))

    assert res.status_code == 200
    assert (await db_execute("SELECT count(*) FROM tax_declarations WHERE store_id = :s", s=shop["store_id"]))[0][0] == 0
    assert (await client.get(f"{DECL}/not-a-uuid", headers=shop["admin"])).status_code == 400


async def test_list_filters_and_keyset_pagination(client):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await seed_case_b(client, shop)
    for no in (1, 2, 3):
        await create(client, shop["admin"], quarter(no))
    first = (await preview(client, shop["admin"], quarter(1))).json()
    await finalize(client, shop["admin"], (await client.get(f"{DECL}?period_type=QUARTER&limit=200",
                                                            headers=shop["admin"])).json()["items"][-1]["id"],
                   first["inputs_hash"])

    page1 = (await client.get(f"{DECL}?limit=2", headers=shop["admin"])).json()
    page2 = (await client.get(f"{DECL}?limit=2&cursor={page1['next_cursor']}", headers=shop["admin"])).json()
    finalized = (await client.get(f"{DECL}?status=FINALIZED", headers=shop["admin"])).json()["items"]
    other_year = (await client.get(f"{DECL}?tax_year=2027", headers=shop["admin"])).json()
    bad_cursor = await client.get(f"{DECL}?cursor=zzz", headers=shop["admin"])

    assert [i["period_no"] for i in page1["items"]] == [3, 2] and page1["next_cursor"] is not None
    assert [i["period_no"] for i in page2["items"]] == [1] and page2["next_cursor"] is None
    assert [(i["period_no"], i["status"]) for i in finalized] == [(1, "FINALIZED")]
    assert other_year["items"] == [] and "result" not in page1["items"][0] and "lines" not in page1["items"][0]
    assert bad_cursor.status_code == 400 and bad_cursor.json()["code"] == "VALIDATION_FAILED"
    for query in ("limit=0", "limit=201", "period_type=X", "status=X"):
        assert (await client.get(f"{DECL}?{query}", headers=shop["admin"])).status_code == 400


async def test_new_store_owner_without_profile_cannot_create(client):
    owner = await register_store(client)

    res = await client.post(DECL, headers=owner["headers"], json=quarter(1))

    assert res.status_code == 422 and res.json()["code"] == "TAX_PROFILE_REQUIRED"

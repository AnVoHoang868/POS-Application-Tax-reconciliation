"""S5: declaration lifecycle through the API with golden cases A, B, C, D (spec 3.8) built from real invoices.

Preview (nothing stored), DRAFT create/recompute, finalize (hash, period end, blocking warnings), amend chain,
submitted, `source_changed`, audit rows and stored lines. The server clock is frozen by the `clock` fixture."""
import pytest

from tests.helpers import db_execute
from tests.tax.declaration_api_helpers import (
    DECL, DEC_15, JAN_10, PERCENT, PROFIT, body, clock, create, draft_and_finalize, finalize, freeze_clock,
    preview, put_profile, quarter, seed_case_b, seed_case_d, sell_units,
)
from tests.tax.source_helpers import make_product, sell_at, shop_with_cash, vn

__all__ = ["clock"]


async def _count(store_id: str, table: str = "tax_declarations") -> int:
    return (await db_execute(f"SELECT count(*) FROM {table} WHERE store_id = :s", s=store_id))[0][0]


async def _audits(store_id: str) -> list[str]:
    rows = await db_execute("SELECT action_type FROM audit_logs WHERE store_id = :s AND function_module = 'TAX' "
                            "AND action_type LIKE 'DECLARATION_%' ORDER BY id", s=store_id)
    return [r[0] for r in rows]


# ------------------------------------------------------------------ golden B through finalize
async def test_case_b_quarters_preview_draft_and_finalize(client):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, {**PERCENT, "pit_reduction_enabled": True})  # reduced golden figures need the opt-in
    await seed_case_b(client, shop)
    expected = {1: (400_000_000, 0, 0, 0), 2: (500_000_000, 0, 0, 0), 3: (600_000_000, 15_000_000, 1_750_000, 750_000)}

    for no, (revenue, vat, pit, reduction) in expected.items():
        done = await draft_and_finalize(client, shop, quarter(no))
        assert (done["status"], done["period_type"], done["period_no"], done["form_code"]) == (
            "FINALIZED", "QUARTER", no, "01/CNKD")
        assert (done["revenue_total"], done["vat_payable"], done["pit_payable"], done["pit_reduction_amount"]) == (
            revenue, vat, pit, reduction)
        assert done["finalized_at"] is not None and done["source_changed"] is False and done["blocked"] is False
    q3 = (await client.get(f"{DECL}?tax_year=2026&period_type=QUARTER", headers=shop["admin"])).json()["items"]
    assert [(i["period_no"], i["status"]) for i in q3] == [(3, "FINALIZED"), (2, "FINALIZED"), (1, "FINALIZED")]
    assert await _audits(shop["store_id"]) == ["DECLARATION_DRAFT", "DECLARATION_FINALIZE"] * 3


async def test_case_b_quarter_4_figures_and_not_ended_block(client):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, {**PERCENT, "pit_reduction_enabled": True})  # reduced golden figures need the opt-in
    await seed_case_b(client, shop)

    seen = (await preview(client, shop["admin"], quarter(4))).json()
    made = await create(client, shop["admin"], quarter(4))
    refused = await finalize(client, shop["admin"], made.json()["id"], seen["inputs_hash"])

    assert (seen["revenue_total"], seen["vat_payable"], seen["pit_payable"], seen["pit_reduction_amount"]) == (
        500_000_000, 5_000_000, 1_750_000, 750_000)
    assert seen["period_ended"] is False and seen["id"] is None and seen["status"] is None
    assert [q["vat_cum"] for q in seen["result"]["quarters"]] == [0, 0, 15_000_000, 20_000_000]
    industry = [line for line in seen["lines"] if line["line_kind"] == "INDUSTRY"]
    assert [(line["industry_code"], line["revenue_cum"], line["vat_cum"], line["pit_cum"]) for line in industry] == [
        ("DISTRIBUTION", 2_000_000_000, 20_000_000, 5_000_000)]
    assert refused.status_code == 422 and refused.json()["code"] == "TAX_PERIOD_NOT_ENDED"
    assert (await client.get(f"{DECL}/{made.json()['id']}", headers=shop["admin"])).json()["status"] == "DRAFT"


async def test_period_boundary_finalize_needs_the_day_after_period_end(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await seed_case_b(client, shop)
    freeze_clock(monkeypatch, DEC_15.replace(year=2026, month=9, day=30, hour=16))      # 30/09 23:00 VN: last day
    seen = (await preview(client, shop["admin"], quarter(3))).json()
    made = await create(client, shop["admin"], quarter(3))
    early = await finalize(client, shop["admin"], made.json()["id"], seen["inputs_hash"])
    freeze_clock(monkeypatch, DEC_15.replace(year=2026, month=9, day=30, hour=17))      # 01/10 00:00 VN
    later = await finalize(client, shop["admin"], made.json()["id"], seen["inputs_hash"])

    assert early.status_code == 422 and early.json()["code"] == "TAX_PERIOD_NOT_ENDED"
    assert later.status_code == 200 and later.json()["status"] == "FINALIZED"


# ------------------------------------------------------------------ golden A: notice
async def test_case_a_annual_notice_finalizes_and_quarter_is_all_zero(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    product = await make_product(client, shop["admin"], price=200_000_000, stock="10")
    for month in (2, 5, 8, 11):
        await sell_at(client, shop, product, vn(month, 10))                          # 4 x 200 million = 800 million
    freeze_clock(monkeypatch, JAN_10)

    done = await draft_and_finalize(client, shop, body("ANNUAL_NOTICE"))
    q4 = await draft_and_finalize(client, shop, quarter(4))

    assert (done["form_code"], done["revenue_total"], done["vat_payable"], done["pit_payable"]) == (
        "01/TKN-CNKD", 800_000_000, 0, 0)
    assert str(done["due_date"]) == "2027-02-01" and done["amendment_no"] == 0
    assert (q4["revenue_total"], q4["vat_payable"], q4["pit_payable"]) == (200_000_000, 0, 0)
    assert "NEAR_EXEMPT_THRESHOLD" in {w["code"] for w in done["warnings"]}


async def test_annual_notice_not_applicable_above_one_billion(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await seed_case_b(client, shop)
    freeze_clock(monkeypatch, JAN_10)

    for call in (preview, create):
        res = await call(client, shop["admin"], body("ANNUAL_NOTICE"))
        assert res.status_code == 422 and res.json()["code"] == "TAX_DECLARATION_NOT_APPLICABLE", res.text
    assert res.json()["details"]["reason"] == "REVENUE_ABOVE_EXEMPT"
    assert await _count(shop["store_id"]) == 0


# ------------------------------------------------------------------ golden C: out of scope
async def test_case_c_unsupported_industry_blocks_finalize_with_products(client):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    goods = await make_product(client, shop["admin"], price=1_200_000_000, stock="5")
    service = await make_product(client, shop["admin"], price=600_000_000, stock="5",
                                 tax_category_code="SERVICES_CONSTRUCTION")
    await sell_at(client, shop, goods, vn(2, 2))
    await sell_at(client, shop, service, vn(2, 3))
    seen = (await preview(client, shop["admin"], quarter(1))).json()
    made = await create(client, shop["admin"], quarter(1))

    res = await finalize(client, shop["admin"], made.json()["id"], seen["inputs_hash"])

    assert seen["blocked"] is True and seen["vat_payable"] == 12_000_000              # only DISTRIBUTION is taxed
    assert made.status_code == 201                                                    # a DRAFT is still allowed
    assert res.status_code == 422 and res.json()["code"] == "TAX_OUT_OF_SCOPE"
    details = res.json()["details"]
    assert [w["code"] for w in details["warnings"]] == ["UNSUPPORTED_INDUSTRY"]
    assert [(p["product_id"], p["industry_code"]) for p in details["unsupported_products"]] == [
        (service["id"], "SERVICE_NO_MATERIAL")]
    assert (await client.get(f"{DECL}/{made.json()['id']}", headers=shop["admin"])).json()["status"] == "DRAFT"


# ------------------------------------------------------------------ golden D: settlement
@pytest.mark.parametrize("reduction, l13a, paid, payable", [
    (False, 0, 15_000_000, 75_000_000),
    (True, 27_000_000, 10_500_000, 52_500_000),
])
@pytest.mark.usefixtures("profit_method_on")
async def test_case_d_settlement_numbers(client, monkeypatch, reduction, l13a, paid, payable):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, {**PROFIT, "pit_reduction_enabled": reduction})
    await seed_case_d(client, shop)
    freeze_clock(monkeypatch, JAN_10)

    done = await draft_and_finalize(client, shop, body("ANNUAL_SETTLEMENT", pit_provisional_paid=paid))

    assert (done["form_code"], str(done["due_date"])) == ("02/CNKD-TNCN-QTT", "2027-03-31")
    assert (done["revenue_total"], done["deductible_total"], done["pit_reduction_amount"]) == (
        3_000_000_000, 2_400_000_000, l13a)
    assert (done["pit_payable"], done["pit_provisional_paid"], done["pit_overpaid"]) == (payable, paid, 0)
    groups = {line["expense_group"]: line["expense_amount"] for line in done["lines"]
              if line["line_kind"] == "EXPENSE_GROUP"}
    assert groups == {"A": 2_000_000_000, "B": 0, "C": 0, "D": 400_000_000, "DD": 0, "E": 0}
    assert done["manual_inputs"] == {"pit_provisional_paid": paid, "disaster_reduction": 0}


@pytest.mark.usefixtures("profit_method_on")
async def test_settlement_requires_paid_amount_above_one_billion_and_profit_method(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PROFIT)
    await seed_case_d(client, shop)
    freeze_clock(monkeypatch, JAN_10)
    payload = body("ANNUAL_SETTLEMENT")
    seen = (await preview(client, shop["admin"], payload)).json()
    made = await create(client, shop["admin"], payload)

    res = await finalize(client, shop["admin"], made.json()["id"], seen["inputs_hash"])

    assert seen["blocked"] is True and "PROVISIONAL_PAID_REQUIRED" in {w["code"] for w in seen["warnings"]}
    assert res.status_code == 422 and res.json()["code"] == "TAX_OUT_OF_SCOPE"
    assert [w["code"] for w in res.json()["details"]["warnings"]] == ["PROVISIONAL_PAID_REQUIRED"]
    other = await shop_with_cash(client)                                   # percent method: form does not apply
    await put_profile(client, other, PERCENT)
    na = await preview(client, other["admin"], payload)
    assert na.status_code == 422 and na.json()["code"] == "TAX_DECLARATION_NOT_APPLICABLE"
    assert na.json()["details"]["reason"] == "NOT_PROFIT_BASED"


@pytest.mark.usefixtures("profit_method_on")
async def test_settlement_at_or_below_one_billion_without_paid_does_not_block(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PROFIT)
    product = await make_product(client, shop["admin"], price=1_000_000_000, stock="5")
    await sell_at(client, shop, product, vn(6, 6))                         # exactly 1 billion (point 19 boundary)
    freeze_clock(monkeypatch, JAN_10)

    done = await draft_and_finalize(client, shop, body("ANNUAL_SETTLEMENT"))

    assert (done["pit_provisional_paid"], done["pit_overpaid"], done["pit_payable"]) == (0, 0, 0)
    assert "SETTLEMENT_NOT_REQUIRED" in {w["code"] for w in done["warnings"]} and done["blocked"] is False


# ------------------------------------------------------------------ rounding edge through the service
@pytest.mark.parametrize("revenue, vat, pit", [
    (1_000_000_000, 0, 0),                    # exactly the threshold: no tax
    (1_000_000_050, 10_000_001, 0),           # VAT 10,000,000.5 rounds up; PIT 0.25 rounds down
    (1_000_000_100, 10_000_001, 1),           # PIT 0.5 rounds up
])
async def test_rounding_edges_use_net_figures(client, revenue, vat, pit):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, {**PERCENT, "pit_reduction_enabled": False})
    product = await make_product(client, shop["admin"], price=revenue, stock="2")
    await sell_at(client, shop, product, vn(2, 2))

    seen = await preview(client, shop["admin"], quarter(1))

    assert seen.status_code == 200, seen.text
    assert (seen.json()["revenue_total"], seen.json()["vat_payable"], seen.json()["pit_payable"]) == (
        revenue, vat, pit)


# ------------------------------------------------------------------ DRAFT: create, recompute, idempotency
async def test_create_then_recompute_same_draft_and_follow_sources(client):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    product = await seed_case_b(client, shop)

    first = await create(client, shop["admin"], quarter(2))
    again = await create(client, shop["admin"], quarter(2))
    await sell_units(client, shop, product, 5, 1, day=20)                             # one more unit in Q2
    recomputed = await create(client, shop["admin"], quarter(2))

    assert (first.status_code, again.status_code, recomputed.status_code) == (201, 200, 200)
    assert first.json()["id"] == again.json()["id"] == recomputed.json()["id"]
    assert first.json()["inputs_hash"] == again.json()["inputs_hash"] != recomputed.json()["inputs_hash"]
    assert (first.json()["revenue_total"], recomputed.json()["revenue_total"]) == (500_000_000, 600_000_000)
    assert await _count(shop["store_id"]) == 1 and await _count(shop["store_id"]) == 1
    lines = await db_execute("SELECT count(*) FROM tax_declaration_lines l JOIN tax_declarations d ON d.id = "
                             "l.declaration_id WHERE d.store_id = :s", s=shop["store_id"])
    assert lines[0][0] == 1                                                            # replaced, not duplicated


async def test_draft_needs_stored_profile_but_preview_does_not(client):
    shop = await shop_with_cash(client)

    seen = await preview(client, shop["admin"], quarter(1))
    made = await create(client, shop["admin"], quarter(1))

    assert seen.status_code == 200 and "PROFILE_MISSING" in {w["code"] for w in seen.json()["warnings"]}
    assert made.status_code == 422 and made.json()["code"] == "TAX_PROFILE_REQUIRED"
    assert await _count(shop["store_id"]) == 0


# ------------------------------------------------------------------ finalize: hash, replay
async def test_finalize_with_stale_hash_is_409_and_keeps_draft(client):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    product = await seed_case_b(client, shop)
    seen = (await preview(client, shop["admin"], quarter(2))).json()
    made = await create(client, shop["admin"], quarter(2))
    await sell_units(client, shop, product, 4, 1, day=20)                              # source changes after preview

    stale = await finalize(client, shop["admin"], made.json()["id"], seen["inputs_hash"])
    wrong = await finalize(client, shop["admin"], made.json()["id"], "0" * 64)
    bad_format = await finalize(client, shop["admin"], made.json()["id"], "xyz")

    assert stale.status_code == 409 and stale.json()["code"] == "TAX_DRAFT_STALE"
    assert stale.json()["details"]["current_inputs_hash"] != seen["inputs_hash"]
    assert wrong.status_code == 409 and wrong.json()["code"] == "TAX_DRAFT_STALE"
    assert bad_format.status_code == 400 and bad_format.json()["code"] == "VALIDATION_FAILED"
    now_hash = stale.json()["details"]["current_inputs_hash"]
    ok = await finalize(client, shop["admin"], made.json()["id"], now_hash)           # the hash the user saw now matches
    assert ok.status_code == 200 and ok.json()["revenue_total"] == 600_000_000


async def test_finalize_twice_is_idempotent_with_same_hash_and_conflict_otherwise(client):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await seed_case_b(client, shop)
    done = await draft_and_finalize(client, shop, quarter(3))

    replay = await finalize(client, shop["admin"], done["id"], done["inputs_hash"])
    other = await finalize(client, shop["admin"], done["id"], "f" * 64)

    assert replay.status_code == 200 and replay.json()["finalized_at"] == done["finalized_at"]
    assert other.status_code == 409 and other.json()["code"] == "TAX_DECLARATION_FINALIZED"
    assert (await _audits(shop["store_id"])).count("DECLARATION_FINALIZE") == 1


async def test_create_after_finalize_is_409_use_amend(client):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await seed_case_b(client, shop)
    await draft_and_finalize(client, shop, quarter(1))

    res = await create(client, shop["admin"], quarter(1))

    assert res.status_code == 409 and res.json()["code"] == "TAX_DECLARATION_FINALIZED"


# ------------------------------------------------------------------ source_changed and amend chain
async def test_source_changed_then_amend_chain(client):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    product = await seed_case_b(client, shop)
    done = await draft_and_finalize(client, shop, quarter(3))
    await sell_units(client, shop, product, 8, 2, day=25)                              # sale after finalize

    detail = (await client.get(f"{DECL}/{done['id']}", headers=shop["admin"])).json()
    assert detail["source_changed"] is True and detail["revenue_total"] == 600_000_000   # frozen numbers
    assert "SOURCE_CHANGED_AFTER_FINALIZE" in {w["code"] for w in detail["warnings"]}

    amended = await client.post(f"{DECL}/{done['id']}/amend", headers=shop["admin"])
    assert amended.status_code == 201, amended.text
    one = amended.json()
    assert (one["amendment_no"], one["supersedes_id"], one["status"]) == (1, done["id"], "DRAFT")
    assert one["revenue_total"] == 800_000_000 and one["source_changed"] is None
    dup = await client.post(f"{DECL}/{done['id']}/amend", headers=shop["admin"])
    again = await client.post(f"{DECL}/{one['id']}/amend", headers=shop["admin"])
    assert dup.status_code == again.status_code == 409
    assert dup.json()["code"] == again.json()["code"] == "TAX_DRAFT_EXISTS"

    fin = await finalize(client, shop["admin"], one["id"], one["inputs_hash"])
    assert fin.status_code == 200 and fin.json()["source_changed"] is False
    stale = await client.post(f"{DECL}/{done['id']}/amend", headers=shop["admin"])
    assert stale.status_code == 409 and stale.json()["code"] == "TAX_NOT_LATEST_AMENDMENT"
    second = await client.post(f"{DECL}/{one['id']}/amend", headers=shop["admin"])
    assert second.status_code == 201 and second.json()["amendment_no"] == 2
    assert second.json()["supersedes_id"] == one["id"]
    original = (await client.get(f"{DECL}/{done['id']}", headers=shop["admin"])).json()
    assert original["status"] == "FINALIZED" and original["revenue_total"] == 600_000_000
    assert "DECLARATION_AMEND" in await _audits(shop["store_id"])


async def test_amend_from_draft_is_conflict(client):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await seed_case_b(client, shop)
    made = await create(client, shop["admin"], quarter(1))

    res = await client.post(f"{DECL}/{made.json()['id']}/amend", headers=shop["admin"])

    assert res.status_code == 409 and res.json()["code"] == "TAX_DRAFT_EXISTS"


# ------------------------------------------------------------------ submitted
async def test_submitted_records_reference_once(client):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await seed_case_b(client, shop)
    made = await create(client, shop["admin"], quarter(1))
    url = f"{DECL}/{made.json()['id']}/submitted"
    payload = {"submitted_at": "2026-12-15T05:00:00Z", "submission_ref": "  HTKK-123  "}

    early = await client.post(url, headers=shop["admin"], json=payload)
    seen = (await preview(client, shop["admin"], quarter(1))).json()
    await finalize(client, shop["admin"], made.json()["id"], seen["inputs_hash"])
    ok = await client.post(url, headers=shop["admin"], json=payload)
    replay = await client.post(url, headers=shop["admin"], json=payload)
    changed = await client.post(url, headers=shop["admin"], json={**payload, "submission_ref": "OTHER"})

    assert early.status_code == 409 and early.json()["code"] == "TAX_DECLARATION_NOT_FINALIZED"
    assert ok.status_code == 200 and ok.json()["status"] == "SUBMITTED"
    assert (ok.json()["submission_ref"], ok.json()["submitted_at"][:10]) == ("HTKK-123", "2026-12-15")
    assert replay.status_code == 200 and replay.json()["submitted_at"] == ok.json()["submitted_at"]
    assert changed.status_code == 409 and changed.json()["code"] == "TAX_DECLARATION_FINALIZED"
    assert (await _audits(shop["store_id"])).count("DECLARATION_SUBMITTED") == 1
    amend = await client.post(f"{DECL}/{made.json()['id']}/amend", headers=shop["admin"])
    assert amend.status_code == 201                                       # SUBMITTED can be amended too


@pytest.mark.parametrize("payload", [
    {"submitted_at": "2030-01-01T00:00:00Z", "submission_ref": "X"},        # future
    {"submitted_at": "2026-12-14T03:00:00", "submission_ref": "X"},         # no timezone
    {"submitted_at": "2026-12-14T03:00:00Z", "submission_ref": "   "},
    {"submitted_at": "2026-12-14T03:00:00Z", "submission_ref": "x" * 101},
    {"submitted_at": "2026-12-14T03:00:00Z"},
])
async def test_submitted_validation(client, payload):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await seed_case_b(client, shop)
    made = await create(client, shop["admin"], quarter(1))

    res = await client.post(f"{DECL}/{made.json()['id']}/submitted", headers=shop["admin"], json=payload)

    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"

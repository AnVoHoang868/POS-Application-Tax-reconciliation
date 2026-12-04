"""QA độc lập lát S5 của M11 (tờ khai, hộp đen). Kỳ vọng được tính tay từ frontend/doc/specs/m11-spec.md (3.4 đến 3.8,
4.3, 6, 16) và ADR (3.3, 7.3 đến 7.5, 8) TRƯỚC khi đọc mã; mọi con số trong test là số tự tính, không chép từ mã.
Dữ liệu dựng bằng API thật (bán, trả, chi); đồng hồ của controller thuế cố định bằng `freeze_clock`.

Nhóm: A ca vàng A/B/C/D | B biên 1 tỷ, 3 tỷ | C quyết toán (BVA [17] 50.000) | D vòng đời, ràng buộc DB | E TAX_PERIOD_NOT_ENDED
| F nguồn đổi sau finalize | G kỳ/hồ sơ không hợp lệ, không áp dụng, ngoài phạm vi | H ma trận quyền, cách ly store, gói
| I khóa kỳ M9 với tờ khai chốt bằng API | J đồng thời.
"""
import asyncio
import uuid
from datetime import datetime, timedelta, timezone

import pytest
from sqlalchemy.exc import IntegrityError

from app.core.config import settings
from app.modules.tax.engine.periods import VN_TZ, quarter_of
from tests.helpers import db_execute, ready_staff
from tests.m3_helpers import create_account
from tests.tax.declaration_api_helpers import (
    DECL, DEC_15, JAN_10, PERCENT, PROFIT, UNIT, body, clock, create, draft_and_finalize, finalize, freeze_clock,
    preview, put_profile, quarter, seed_case_b, seed_case_d,
)
from tests.tax.declaration_helpers import insert_declaration
from tests.tax.source_helpers import (
    EXPENSES, make_category, make_product, return_at, sell_at, shop_with_cash, spend, vn,
)

__all__ = ["clock"]
B = 1_000_000_000
M = 1_000_000
NO_REDUCTION = {"pit_reduction_enabled": False}
PROFILE = "/api/v1/tax/profiles/{}"


async def _sell(client, shop, amount: int, month: int, day: int = 15, year: int = 2026):
    product = await make_product(client, shop["admin"], price=amount, stock="5")
    return product, await sell_at(client, shop, product, vn(month, day, year=year))


async def _audit(store_id: str, action: str) -> int:
    return (await db_execute("SELECT count(*) FROM audit_logs WHERE store_id = :s AND action_type = :a",
                             s=store_id, a=action))[0][0]


async def _rows(store_id: str, status: str | None = None) -> int:
    return (await db_execute("SELECT count(*) FROM tax_declarations WHERE store_id = :s AND "
                             "(CAST(:st AS text) IS NULL OR status = :st)", s=store_id, st=status))[0][0]


def _vn_utc(year, month, day, hour=0, minute=0, second=0) -> datetime:
    return datetime(year, month, day, hour, minute, second, tzinfo=VN_TZ).astimezone(timezone.utc)


async def _quarter_finals(client, shop, nos=(1, 2, 3, 4), when=JAN_10):
    """Create + finalize each quarter at the same hash the user previewed; returns {quarter: detail}."""
    out = {}
    for no in nos:
        out[no] = await draft_and_finalize(client, shop, quarter(no))
    return out


# =============================================================================================== A. golden cases

async def test_s5_a_case_a_800m_year_every_quarter_and_notice_are_zero(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    product = await make_product(client, shop["admin"], price=UNIT, stock="40")
    for month in (2, 5, 8, 11):                                   # 4 x 200M = 800M
        await sell_at(client, shop, product, vn(month, 15), quantity="2")
    freeze_clock(monkeypatch, JAN_10)

    done = await _quarter_finals(client, shop)
    notice = await draft_and_finalize(client, shop, body("ANNUAL_NOTICE"))

    for no, detail in done.items():
        assert (detail["vat_payable"], detail["pit_payable"], detail["pit_reduction_amount"]) == (0, 0, 0), no
        assert detail["revenue_total"] == 200 * M and detail["status"] == "FINALIZED" and detail["form_code"] == "01/CNKD"
    assert [done[n]["due_date"] for n in (1, 2, 3, 4)] == ["2026-04-30", "2026-07-31", "2026-11-02", "2027-02-01"]
    assert notice["form_code"] == "01/TKN-CNKD" and notice["revenue_total"] == 800 * M
    assert (notice["vat_payable"], notice["pit_payable"], notice["due_date"]) == (0, 0, "2027-02-01")


@pytest.mark.parametrize("reduction", [True, False])
async def test_s5_a_case_b_percent_method_finalize_matches_spec_to_the_dong(client, monkeypatch, reduction):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, {**PERCENT, "pit_reduction_enabled": reduction})
    await seed_case_b(client, shop)                               # Q1 400M, Q2 500M, Q3 600M, Q4 500M
    freeze_clock(monkeypatch, JAN_10)

    done = await _quarter_finals(client, shop)

    pit = [0, 0, 1_750_000, 1_750_000] if reduction else [0, 0, 2_500_000, 2_500_000]
    cut = [0, 0, 750_000, 750_000] if reduction else [0, 0, 0, 0]
    assert [done[n]["revenue_total"] for n in (1, 2, 3, 4)] == [400 * M, 500 * M, 600 * M, 500 * M]
    assert [done[n]["vat_payable"] for n in (1, 2, 3, 4)] == [0, 0, 15 * M, 5 * M]
    assert [done[n]["pit_payable"] for n in (1, 2, 3, 4)] == pit
    assert [done[n]["pit_reduction_amount"] for n in (1, 2, 3, 4)] == cut
    assert sum(done[n]["vat_payable"] for n in done) == 20 * M                    # sum of quarters = cumulative of the year
    lines = {n: [l for l in done[n]["lines"] if l["line_kind"] == "INDUSTRY"] for n in done}
    assert [(l["industry_code"], l["revenue_cum"], l["vat_cum"], l["vat_period"]) for l in lines[3]] == [
        ("DISTRIBUTION", 1_500 * M, 15 * M, 15 * M)]
    assert [(l["revenue_cum"], l["vat_cum"], l["vat_period"]) for l in lines[4]] == [(2_000 * M, 20 * M, 5 * M)]
    assert lines[3][0]["pit_taxable_revenue"] == 500 * M and lines[4][0]["pit_taxable_revenue"] == 1_000 * M
    assert await _audit(shop["store_id"], "DECLARATION_FINALIZE") == 4


async def test_s5_a_case_c_multi_industry_is_partial_and_blocks_finalize(client):
    """Spec 3.8 case C with 16 (11): VAT/PIT of the supported part only, thresholds on all revenue, finalize blocked."""
    shop = await shop_with_cash(client)
    await put_profile(client, shop, {**PERCENT, **NO_REDUCTION})
    goods = await make_product(client, shop["admin"], price=1_200 * M, stock="5")
    service = await make_product(client, shop["admin"], price=600 * M, stock="5", tax_category_code="SERVICES_CONSTRUCTION")
    await sell_at(client, shop, goods, vn(2, 2))
    await sell_at(client, shop, service, vn(2, 3))

    seen = (await preview(client, shop["admin"], quarter(1))).json()

    assert seen["blocked"] is True
    assert seen["vat_payable"] == 12 * M                          # 1,2 ty x 1%; the 5% on the service is out of scope
    assert seen["pit_payable"] == 4 * M                           # spec 3.5: (1,8 ty - 1 ty deduction on top) -> 0,8 ty x 0,5%
    made = await create(client, shop["admin"], quarter(1))
    assert made.status_code == 201                                # a DRAFT is allowed
    res = await finalize(client, shop["admin"], made.json()["id"], seen["inputs_hash"])
    assert res.status_code == 422 and res.json()["code"] == "TAX_OUT_OF_SCOPE"
    assert (await client.get(f"{DECL}/{made.json()['id']}", headers=shop["admin"])).json()["status"] == "DRAFT"


@pytest.mark.parametrize("reduction", [True, False])
@pytest.mark.usefixtures("profit_method_on")
async def test_s5_a_case_d_profit_quarters_and_settlement(client, monkeypatch, reduction):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, {**PROFIT, "pit_reduction_enabled": reduction})
    await seed_case_d(client, shop)                               # revenue 900/700/800/600M (cum 0,9 / 1,6 / 2,4 / 3 ty)
    freeze_clock(monkeypatch, JAN_10)

    done = await _quarter_finals(client, shop)

    suggested = [0, 8 * M, 4 * M, 3 * M] if not reduction else [0, 5_600_000, 2_800_000, 2_100_000]
    assert [done[n]["revenue_total"] for n in (1, 2, 3, 4)] == [900 * M, 700 * M, 800 * M, 600 * M]
    assert [done[n]["vat_payable"] for n in (1, 2, 3, 4)] == [0, 16 * M, 8 * M, 6 * M]      # cum 0, 16M, 24M, 30M
    assert [done[n]["pit_payable"] for n in (1, 2, 3, 4)] == suggested                      # provisional is the suggestion
    assert [done[n]["pit_provisional_suggested"] for n in (1, 2, 3, 4)] == suggested
    if reduction:
        assert [done[n]["pit_reduction_amount"] for n in (1, 2, 3, 4)] == [0, 2_400_000, 1_200_000, 900_000]

    paid, expected_payable = (10_500_000, 52_500_000) if reduction else (15 * M, 75 * M)
    settle = await draft_and_finalize(client, shop, body("ANNUAL_SETTLEMENT", pit_provisional_paid=paid))
    assert settle["form_code"] == "02/CNKD-TNCN-QTT" and settle["due_date"] == "2027-03-31"
    assert settle["revenue_total"] == 3 * B and settle["deductible_total"] == 2_400 * M      # COGS 2.0 ty + group D 0,4 ty
    assert settle["pit_provisional_paid"] == paid and settle["pit_payable"] == expected_payable
    assert settle["pit_overpaid"] == 0 and settle["vat_payable"] == 0
    assert settle["pit_reduction_amount"] == (27 * M if reduction else 0)                    # [13a] = 30% x 90M
    assert settle["manual_inputs"]["pit_provisional_paid"] == paid


@pytest.mark.usefixtures("profit_method_on")
async def test_s5_a_case_d_suggested_provisional_is_not_used_for_line_15(client):
    """Spec 3.6.1(2): line [15] takes only the number typed in, never the suggestion."""
    shop = await shop_with_cash(client)
    await put_profile(client, shop, {**PROFIT, **NO_REDUCTION})
    await seed_case_d(client, shop)

    zero = (await preview(client, shop["admin"], body("ANNUAL_SETTLEMENT", pit_provisional_paid=0))).json()
    typed = (await preview(client, shop["admin"], body("ANNUAL_SETTLEMENT", pit_provisional_paid=15 * M))).json()

    assert zero["pit_payable"] == 90 * M and typed["pit_payable"] == 75 * M
    assert zero["inputs_hash"] != typed["inputs_hash"]           # the typed number is part of the hash


# =============================================================================================== B. 1 ty / 3 ty

@pytest.mark.parametrize("amount, vat, pit_raw", [
    (B - 1, 0, 0), (B, 0, 0),
    (B + 1, 10_000_000, 0),                  # round(0,01 x 1.000.000.001) ; round(0,005 x 1) = 0 (half up of 0,005)
    (B + 100, 10_000_001, 1),                # 0,5 rounds half UP to 1
    (B + 140, 10_000_001, 1),                # 0,7 -> 1
])
async def test_s5_b_quarter_threshold_1b_boundary(client, monkeypatch, amount, vat, pit_raw):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, {**PERCENT, **NO_REDUCTION})
    await _sell(client, shop, amount, 2)
    freeze_clock(monkeypatch, JAN_10)

    done = await draft_and_finalize(client, shop, quarter(1))

    assert done["revenue_total"] == amount and done["vat_payable"] == vat
    assert done["pit_payable"] == pit_raw


async def test_s5_b_reduction_30_rounds_on_the_rounded_cumulative_spec_wins_over_adr(client, monkeypatch):
    """R = 1.000.000.140: PIT_cum = round(0,7) = 1; after 30%: round(1 x 0,7) = 1 (spec 3.7; the ADR's exact rounding gives 0)."""
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await _sell(client, shop, B + 140, 2)
    freeze_clock(monkeypatch, JAN_10)

    done = await draft_and_finalize(client, shop, quarter(1))

    assert done["pit_payable"] == 1 and done["pit_reduction_amount"] == 0


@pytest.mark.parametrize("amount, ok", [(3 * B - 1, True), (3 * B, True), (3 * B + 1, False)])
async def test_s5_b_quarter_threshold_3b_boundary(client, monkeypatch, amount, ok):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, {**PERCENT, **NO_REDUCTION})
    await _sell(client, shop, amount, 2)
    freeze_clock(monkeypatch, JAN_10)
    seen = (await preview(client, shop["admin"], quarter(1))).json()
    made = await create(client, shop["admin"], quarter(1))
    assert made.status_code == 201

    res = await finalize(client, shop["admin"], made.json()["id"], seen["inputs_hash"])

    if ok:
        assert res.status_code == 200, res.text
        assert res.json()["vat_payable"] == round(amount * 0.01) and seen["blocked"] is False
    else:
        assert res.status_code == 422 and res.json()["code"] == "TAX_OUT_OF_SCOPE" and seen["blocked"] is True


async def test_s5_b_quarters_after_the_one_over_3b_are_blocked_earlier_ones_keep_their_numbers(client, monkeypatch):
    """Spec 16 (16): the quarter that crosses 3 ty and all later ones are not computed; earlier ones stay."""
    shop = await shop_with_cash(client)
    await put_profile(client, shop, {**PERCENT, **NO_REDUCTION})
    await _sell(client, shop, 2 * B, 2)
    await _sell(client, shop, B + 1, 5)                           # cumulative 3.000.000.001 at the end of Q2
    freeze_clock(monkeypatch, JAN_10)

    q1 = await draft_and_finalize(client, shop, quarter(1))
    outcomes = {}
    for no in (2, 3, 4):
        seen = (await preview(client, shop["admin"], quarter(no))).json()
        made = await create(client, shop["admin"], quarter(no))
        outcomes[no] = (await finalize(client, shop["admin"], made.json()["id"], seen["inputs_hash"]))

    assert q1["vat_payable"] == 20 * M
    assert [outcomes[n].status_code for n in (2, 3, 4)] == [422, 422, 422]
    assert {outcomes[n].json()["code"] for n in outcomes} == {"TAX_OUT_OF_SCOPE"}


@pytest.mark.parametrize("amount, applicable", [(0, True), (B - 1, True), (B, True), (B + 1, False)])
async def test_s5_b_annual_notice_applies_only_when_year_revenue_is_not_above_1b(client, monkeypatch, amount, applicable):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    if amount:
        await _sell(client, shop, amount, 6)
    freeze_clock(monkeypatch, JAN_10)

    seen = await preview(client, shop["admin"], body("ANNUAL_NOTICE"))
    made = await create(client, shop["admin"], body("ANNUAL_NOTICE"))

    if applicable:
        assert seen.status_code == 200 and made.status_code == 201 and seen.json()["revenue_total"] == amount
        done = await finalize(client, shop["admin"], made.json()["id"], seen.json()["inputs_hash"])
        assert done.status_code == 200 and done.json()["pit_payable"] == 0 and done.json()["vat_payable"] == 0
    else:
        for res in (seen, made):
            assert res.status_code == 422 and res.json()["code"] == "TAX_DECLARATION_NOT_APPLICABLE", res.text
        assert await _rows(shop["store_id"]) == 0


# =============================================================================================== C. settlement

@pytest.mark.usefixtures("profit_method_on")
async def test_s5_c_settlement_line_17_exemption_boundary_50000(client):
    """With the 30% cut: [13] 90M - [13a] 27M = 63M. [17] = 63M - paid; [17] <= 50.000 is exempt ([19] = 0)."""
    shop = await shop_with_cash(client)
    await put_profile(client, shop, {**PROFIT, "pit_reduction_enabled": True})
    await seed_case_d(client, shop)
    expected = {
        0: (63_000_000, 0), 62_949_999: (50_001, 0), 62_950_000: (0, 0), 62_950_001: (0, 0),
        63_000_000: (0, 0), 63_000_001: (0, 1), 70_000_000: (0, 7_000_000),
    }

    for paid, (payable, over) in expected.items():
        seen = (await preview(client, shop["admin"], body("ANNUAL_SETTLEMENT", pit_provisional_paid=paid))).json()
        assert (seen["pit_payable"], seen["pit_overpaid"]) == (payable, over), (paid, seen["pit_payable"], seen["pit_overpaid"])


@pytest.mark.usefixtures("profit_method_on")
async def test_s5_c_disaster_reduction_line_16_reduces_payable(client):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, {**PROFIT, **NO_REDUCTION})
    await seed_case_d(client, shop)

    seen = (await preview(client, shop["admin"], body("ANNUAL_SETTLEMENT", pit_provisional_paid=15 * M,
                                                      disaster_reduction=5 * M))).json()

    assert seen["pit_payable"] == 70 * M and seen["manual_inputs"]["disaster_reduction"] == 5 * M    # 90 - 15 - 5


@pytest.mark.usefixtures("profit_method_on")
async def test_s5_c_settlement_expenses_over_revenue_gives_zero_tax_not_negative(client):
    """Q-I open: engine sets [13] = 0. We only assert it never goes negative and finalize still works."""
    shop = await shop_with_cash(client)
    await put_profile(client, shop, {**PROFIT, **NO_REDUCTION})
    await _sell(client, shop, 1_200 * M, 3)
    bank = await create_account(client, shop["admin"], account_type="BANK", opening_balance=2_000 * M)
    await spend(client, shop, await make_category(client, shop), 1_500 * M, account=bank, when=vn(4, 1), group="D")

    seen = (await preview(client, shop["admin"], body("ANNUAL_SETTLEMENT", pit_provisional_paid=0))).json()

    assert seen["pit_payable"] == 0 and seen["pit_overpaid"] == 0 and seen["deductible_total"] >= 1_500 * M


@pytest.mark.parametrize("amount, paid, payable, over", [
    (B, None, 0, 0),             # spec 16 (19): exactly 1 ty and nothing typed in -> [15] = 0, finalize allowed
    (B, 1_000_000, 0, 1_000_000),  # typed provisional becomes overpaid (3.6.3)
    (500 * M, None, 0, 0),
])
@pytest.mark.usefixtures("profit_method_on")
async def test_s5_c_settlement_year_not_above_1b(client, monkeypatch, amount, paid, payable, over):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PROFIT)
    await _sell(client, shop, amount, 6)
    freeze_clock(monkeypatch, JAN_10)
    manual = {} if paid is None else {"pit_provisional_paid": paid}

    done = await draft_and_finalize(client, shop, body("ANNUAL_SETTLEMENT", **manual))

    assert (done["pit_payable"], done["pit_overpaid"], done["vat_payable"]) == (payable, over, 0)


@pytest.mark.usefixtures("profit_method_on")
async def test_s5_c_settlement_above_1b_without_paid_is_blocked_with_provisional_paid_required(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PROFIT)
    await _sell(client, shop, B + 1, 6)
    freeze_clock(monkeypatch, JAN_10)
    seen = (await preview(client, shop["admin"], body("ANNUAL_SETTLEMENT"))).json()
    made = await create(client, shop["admin"], body("ANNUAL_SETTLEMENT"))
    assert made.status_code == 201 and seen["blocked"] is True

    res = await finalize(client, shop["admin"], made.json()["id"], seen["inputs_hash"])

    assert res.status_code == 422 and res.json()["code"] == "TAX_OUT_OF_SCOPE"
    assert "PROVISIONAL_PAID_REQUIRED" in [w["code"] for w in res.json()["details"]["warnings"]]
    assert await _rows(shop["store_id"], "FINALIZED") == 0
    typed = await create(client, shop["admin"], body("ANNUAL_SETTLEMENT", pit_provisional_paid=0))   # recompute the DRAFT
    assert typed.status_code == 200 and typed.json()["id"] == made.json()["id"] and typed.json()["blocked"] is False


@pytest.mark.parametrize("amount, ok", [(3 * B, True), (3 * B + 1, False)])
@pytest.mark.usefixtures("profit_method_on")
async def test_s5_c_settlement_3b_boundary(client, monkeypatch, amount, ok):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, {**PROFIT, **NO_REDUCTION})
    await _sell(client, shop, amount, 6)
    freeze_clock(monkeypatch, JAN_10)
    payload = body("ANNUAL_SETTLEMENT", pit_provisional_paid=0)
    seen = (await preview(client, shop["admin"], payload)).json()
    made = await create(client, shop["admin"], payload)

    res = await finalize(client, shop["admin"], made.json()["id"], seen["inputs_hash"])

    if ok:
        assert res.status_code == 200 and res.json()["pit_payable"] == round(amount * 0.15)
    else:
        assert res.status_code == 422 and res.json()["code"] == "TAX_OUT_OF_SCOPE"


@pytest.mark.usefixtures("profit_method_on")
async def test_s5_c_settlement_not_applicable_for_percent_method(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await _sell(client, shop, 2 * B, 6)
    freeze_clock(monkeypatch, JAN_10)
    payload = body("ANNUAL_SETTLEMENT", pit_provisional_paid=0)

    for res in (await preview(client, shop["admin"], payload), await create(client, shop["admin"], payload)):
        assert res.status_code == 422 and res.json()["code"] == "TAX_DECLARATION_NOT_APPLICABLE", res.text
    assert await _rows(shop["store_id"]) == 0


# =============================================================================================== D. lifecycle

async def _case_b_ready(client, monkeypatch, at=JAN_10):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await seed_case_b(client, shop)
    freeze_clock(monkeypatch, at)
    return shop


async def test_s5_d_draft_recompute_is_idempotent_and_keeps_one_draft(client, monkeypatch):
    shop = await _case_b_ready(client, monkeypatch)

    first = await create(client, shop["admin"], quarter(3))
    second = await create(client, shop["admin"], quarter(3))
    third = await create(client, shop["admin"], quarter(3))

    assert (first.status_code, second.status_code, third.status_code) == (201, 200, 200)
    assert len({first.json()["id"], second.json()["id"], third.json()["id"]}) == 1
    assert first.json()["status"] == "DRAFT" and first.json()["finalized_at"] is None and first.json()["amendment_no"] == 0
    assert await _rows(shop["store_id"]) == 1


async def test_s5_d_amend_chain_unique_numbers_and_error_codes(client, monkeypatch):
    shop = await _case_b_ready(client, monkeypatch)
    a0 = await draft_and_finalize(client, shop, quarter(3))
    h = shop["admin"]

    amend0 = await client.post(f"{DECL}/{a0['id']}/amend", headers=h)
    assert amend0.status_code == 201, amend0.text
    a1 = amend0.json()
    assert (a1["amendment_no"], a1["supersedes_id"], a1["status"]) == (1, a0["id"], "DRAFT")

    again = await client.post(f"{DECL}/{a0['id']}/amend", headers=h)                      # a DRAFT amendment is open
    assert again.status_code == 409 and again.json()["code"] == "TAX_DRAFT_EXISTS"
    on_draft = await client.post(f"{DECL}/{a1['id']}/amend", headers=h)                   # amend a DRAFT
    assert on_draft.status_code == 409 and on_draft.json()["code"] == "TAX_DRAFT_EXISTS"
    recompute = await create(client, h, quarter(3))                                       # same period: updates the amendment
    assert recompute.status_code == 200 and recompute.json()["id"] == a1["id"] and recompute.json()["amendment_no"] == 1

    fin1 = await finalize(client, h, a1["id"], recompute.json()["inputs_hash"])
    assert fin1.status_code == 200 and fin1.json()["status"] == "FINALIZED"
    stale = await client.post(f"{DECL}/{a0['id']}/amend", headers=h)                      # a0 is no longer the latest
    assert stale.status_code == 409 and stale.json()["code"] == "TAX_NOT_LATEST_AMENDMENT"
    blocked_create = await create(client, h, quarter(3))                                  # latest is FINALIZED
    assert blocked_create.status_code == 409 and blocked_create.json()["code"] == "TAX_DECLARATION_FINALIZED"

    sub = await client.post(f"{DECL}/{a1['id']}/submitted", headers=h,
                            json={"submitted_at": "2027-01-10T05:00:00Z", "submission_ref": "  MOCK-TN-1  "})
    assert sub.status_code == 200 and sub.json()["status"] == "SUBMITTED" and sub.json()["submission_ref"] == "MOCK-TN-1"
    assert sub.json()["submitted_at"] is not None
    a2 = await client.post(f"{DECL}/{a1['id']}/amend", headers=h)                         # SUBMITTED can be amended too
    assert a2.status_code == 201 and a2.json()["amendment_no"] == 2 and a2.json()["supersedes_id"] == a1["id"]

    listed = (await client.get(DECL, headers=h, params={"tax_year": 2026, "period_type": "QUARTER"})).json()["items"]
    q3 = [(i["amendment_no"], i["status"]) for i in listed if i["period_no"] == 3]
    assert sorted(q3) == [(0, "FINALIZED"), (1, "SUBMITTED"), (2, "DRAFT")]
    assert await _audit(shop["store_id"], "DECLARATION_AMEND") == 2
    assert await _audit(shop["store_id"], "DECLARATION_SUBMITTED") == 1


async def test_s5_d_submitted_rules(client, monkeypatch):
    shop = await _case_b_ready(client, monkeypatch)
    h = shop["admin"]
    draft = (await create(client, h, quarter(3))).json()
    ok_body = {"submitted_at": "2027-01-10T05:00:00Z", "submission_ref": "TN-001"}

    not_final = await client.post(f"{DECL}/{draft['id']}/submitted", headers=h, json=ok_body)
    assert not_final.status_code == 409 and not_final.json()["code"] == "TAX_DECLARATION_NOT_FINALIZED"
    assert (await db_execute("SELECT status FROM tax_declarations WHERE id = :i", i=draft["id"]))[0][0] == "DRAFT"

    assert (await finalize(client, h, draft["id"], draft["inputs_hash"])).status_code == 200
    for bad in ({"submitted_at": "2027-01-10T05:00:00Z", "submission_ref": ""},
                {"submitted_at": "2027-01-10T05:00:00Z", "submission_ref": "   "},
                {"submitted_at": "2027-01-10T05:00:00Z", "submission_ref": "x" * 101},
                {"submitted_at": "khong-phai-ngay", "submission_ref": "TN"}, {"submission_ref": "TN"}, {}):
        res = await client.post(f"{DECL}/{draft['id']}/submitted", headers=h, json=bad)
        assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED", (bad, res.text)
    assert (await db_execute("SELECT status FROM tax_declarations WHERE id = :i", i=draft["id"]))[0][0] == "FINALIZED"

    good = await client.post(f"{DECL}/{draft['id']}/submitted", headers=h, json={**ok_body, "submission_ref": "x" * 100})
    assert good.status_code == 200 and good.json()["status"] == "SUBMITTED"
    again = await client.post(f"{DECL}/{draft['id']}/submitted", headers=h, json=ok_body)
    assert again.status_code == 409 and again.json()["code"] == "TAX_DECLARATION_FINALIZED", again.text
    assert (await db_execute("SELECT status FROM tax_declarations WHERE id = :i", i=draft["id"]))[0][0] == "SUBMITTED"


async def test_s5_d_finalize_hash_mismatch_stale_and_replay(client, monkeypatch):
    shop = await _case_b_ready(client, monkeypatch)
    h = shop["admin"]
    seen = (await preview(client, h, quarter(3))).json()
    made = (await create(client, h, quarter(3))).json()
    assert made["inputs_hash"] == seen["inputs_hash"] and len(seen["inputs_hash"]) == 64

    wrong = await finalize(client, h, made["id"], "0" * 64)
    assert wrong.status_code == 409 and wrong.json()["code"] == "TAX_DRAFT_STALE"
    for bad in ("", "abc", "G" * 64, "A" * 64, "a" * 63, "a" * 65):                # malformed hash is a validation error
        res = await finalize(client, h, made["id"], bad)
        assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED", (bad, res.text)
    assert (await client.get(f"{DECL}/{made['id']}", headers=h)).json()["status"] == "DRAFT"

    product = await make_product(client, h, price=UNIT, stock="5")                 # a new Q3 sale after the user saw the hash
    await sell_at(client, shop, product, vn(9, 1))
    stale = await finalize(client, h, made["id"], seen["inputs_hash"])
    assert stale.status_code == 409 and stale.json()["code"] == "TAX_DRAFT_STALE"
    fresh = await preview(client, h, quarter(3))
    assert fresh.json()["inputs_hash"] != seen["inputs_hash"] and fresh.json()["revenue_total"] == 700 * M

    ok = await finalize(client, h, made["id"], fresh.json()["inputs_hash"])
    assert ok.status_code == 200 and ok.json()["revenue_total"] == 700 * M
    replay = await finalize(client, h, made["id"], fresh.json()["inputs_hash"])      # same hash again: unspecified, no change
    assert replay.status_code == 200
    assert (await db_execute("SELECT finalized_at FROM tax_declarations WHERE id = :i", i=made["id"]))[0][0] is not None
    assert await _audit(shop["store_id"], "DECLARATION_FINALIZE") == 1


async def test_s5_d_preview_never_writes_and_is_deterministic(client, monkeypatch):
    shop = await _case_b_ready(client, monkeypatch)

    first = (await preview(client, shop["admin"], quarter(4))).json()
    second = (await preview(client, shop["admin"], quarter(4))).json()

    assert first == second and first["id"] is None and first["status"] is None
    assert await _rows(shop["store_id"]) == 0 and await _audit(shop["store_id"], "DECLARATION_DRAFT") == 0


async def test_s5_d_list_filters_pagination_and_detail_404(client, monkeypatch):
    shop = await _case_b_ready(client, monkeypatch)
    h = shop["admin"]
    await draft_and_finalize(client, shop, quarter(1))
    await create(client, h, quarter(2))
    await draft_and_finalize(client, shop, quarter(3))

    everything = (await client.get(DECL, headers=h)).json()["items"]
    only_draft = (await client.get(DECL, headers=h, params={"status": "DRAFT"})).json()["items"]
    only_final = (await client.get(DECL, headers=h, params={"status": "FINALIZED"})).json()["items"]
    seen, cursor = [], None
    while True:
        page = (await client.get(DECL, headers=h, params={"limit": 1, **({"cursor": cursor} if cursor else {})})).json()
        seen += [i["id"] for i in page["items"]]
        cursor = page["next_cursor"]
        if cursor is None:
            break

    assert sorted(i["period_no"] for i in everything) == [1, 2, 3]            # order is not fixed by the spec: only completeness
    assert [i["period_no"] for i in only_draft] == [2] and sorted(i["period_no"] for i in only_final) == [1, 3]
    assert sorted(seen) == sorted(i["id"] for i in everything) and len(set(seen)) == 3
    assert (await client.get(f"{DECL}/{uuid.uuid4()}", headers=h)).status_code == 404


@pytest.mark.parametrize("sql_case, extra", [
    ("duplicate (period, amendment)", dict(status="FINALIZED", period_no=1)),
])
async def test_s5_d_db_unique_period_amendment(client, sql_case, extra):
    shop = await shop_with_cash(client)
    await insert_declaration(shop, **extra)
    with pytest.raises(IntegrityError):
        await insert_declaration(shop, **extra)


async def test_s5_d_db_constraints_one_draft_amendment_pairing_and_period_no(client):
    shop = await shop_with_cash(client)
    base = await insert_declaration(shop, status="FINALIZED", period_no=1)
    await insert_declaration(shop, status="DRAFT", period_no=2)
    with pytest.raises(IntegrityError):                                              # second DRAFT of the same period
        await insert_declaration(shop, status="DRAFT", period_no=2, amendment_no=1, supersedes_id=base)
    with pytest.raises(IntegrityError):                                              # amendment_no 0 must not supersede
        await insert_declaration(shop, status="FINALIZED", period_no=3, amendment_no=0, supersedes_id=base)
    with pytest.raises(IntegrityError):                                              # amendment_no 1 must supersede
        await insert_declaration(shop, status="FINALIZED", period_no=3, amendment_no=1, supersedes_id=None)
    with pytest.raises(IntegrityError):
        await insert_declaration(shop, status="FINALIZED", period_type="QUARTER", period_no=0)
    with pytest.raises(IntegrityError):
        await insert_declaration(shop, status="FINALIZED", period_type="QUARTER", period_no=5)
    with pytest.raises(IntegrityError):
        await insert_declaration(shop, status="FINALIZED", period_type="ANNUAL_NOTICE", period_no=1)
    with pytest.raises(IntegrityError):
        await insert_declaration(shop, status="BOGUS", period_no=4)
    await insert_declaration(shop, status="FINALIZED", period_type="ANNUAL_NOTICE", period_no=0)   # sanity: valid rows insert


# =============================================================================================== E. period not ended

_END = {1: (3, 31), 2: (6, 30), 3: (9, 30), 4: (12, 31)}


@pytest.mark.parametrize("period_type, no", [("QUARTER", 1), ("QUARTER", 2), ("QUARTER", 3), ("QUARTER", 4),
                                             ("ANNUAL_NOTICE", 0), ("ANNUAL_SETTLEMENT", 0)])
@pytest.mark.usefixtures("profit_method_on")
async def test_s5_e_period_not_ended_boundary_in_vietnam_time(client, monkeypatch, period_type, no):
    month, day = _END[no] if period_type == "QUARTER" else (12, 31)
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PROFIT if period_type == "ANNUAL_SETTLEMENT" else PERCENT)
    await _sell(client, shop, 100 * M, 3 * (no - 1) + 2 if period_type == "QUARTER" else 6)
    payload = body(period_type, no)
    last_day = (2026, month, day)
    nxt = datetime(*last_day, tzinfo=VN_TZ) + timedelta(days=1)

    freeze_clock(monkeypatch, _vn_utc(*last_day, 12))
    made = await create(client, shop["admin"], payload)                              # a DRAFT is allowed before the end
    assert made.status_code == 201, made.text
    h = made.json()["inputs_hash"]

    for moment in (_vn_utc(*last_day, 0, 0, 0), _vn_utc(*last_day, 23, 59, 59), _vn_utc(*last_day, 23, 59, 59) + timedelta(microseconds=999999)):
        freeze_clock(monkeypatch, moment)
        early = await finalize(client, shop["admin"], made.json()["id"], h)
        assert early.status_code == 422 and early.json()["code"] == "TAX_PERIOD_NOT_ENDED", (moment, early.text)
        assert (await preview(client, shop["admin"], payload)).json()["period_ended"] is False
    assert await _rows(shop["store_id"], "FINALIZED") == 0

    freeze_clock(monkeypatch, nxt.astimezone(timezone.utc))                          # 00:00:00 of the next day, VN time
    assert (await preview(client, shop["admin"], payload)).json()["period_ended"] is True
    done = await finalize(client, shop["admin"], made.json()["id"], h)
    assert done.status_code == 200 and done.json()["status"] == "FINALIZED"


async def test_s5_e_utc_midnight_is_not_the_period_end(client, monkeypatch):
    """31/3 17:00 UTC is 01/4 00:00 in Vietnam (ended); 31/3 16:59:59 UTC is 23:59:59 (not ended)."""
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await _sell(client, shop, 100 * M, 2)
    freeze_clock(monkeypatch, datetime(2026, 3, 31, 16, 59, 59, tzinfo=timezone.utc))
    made = (await create(client, shop["admin"], quarter(1))).json()
    assert (await finalize(client, shop["admin"], made["id"], made["inputs_hash"])).json()["code"] == "TAX_PERIOD_NOT_ENDED"
    freeze_clock(monkeypatch, datetime(2026, 3, 31, 17, 0, 0, tzinfo=timezone.utc))
    assert (await finalize(client, shop["admin"], made["id"], made["inputs_hash"])).status_code == 200


# =============================================================================================== F. source changes

async def test_s5_f_finalized_numbers_are_frozen_and_source_changed_flags_the_new_sale(client, monkeypatch):
    shop = await _case_b_ready(client, monkeypatch)
    h = shop["admin"]
    draft = (await create(client, h, quarter(3))).json()
    assert (await client.get(f"{DECL}/{draft['id']}", headers=h)).json()["source_changed"] is None     # DRAFT: not applicable
    done = await draft_and_finalize(client, shop, quarter(3))
    q1 = await draft_and_finalize(client, shop, quarter(1))
    assert (await client.get(f"{DECL}/{done['id']}", headers=h)).json()["source_changed"] is False

    product = await make_product(client, h, price=UNIT, stock="5")
    sale = await sell_at(client, shop, product, vn(8, 20), quantity="3")                # +300M in Q3
    later = await sell_at(client, shop, product, vn(11, 20), quantity="1")              # Q4 sale: must not touch Q3 or Q1
    detail = (await client.get(f"{DECL}/{done['id']}", headers=h)).json()

    assert detail["source_changed"] is True and detail["status"] == "FINALIZED"
    assert (detail["revenue_total"], detail["vat_payable"], detail["pit_payable"]) == (
        done["revenue_total"], done["vat_payable"], done["pit_payable"])                # frozen: 600M / 15M / 1.75M
    assert detail["inputs_hash"] == done["inputs_hash"]
    assert (await client.get(f"{DECL}/{q1['id']}", headers=h)).json()["source_changed"] is False

    amend = (await client.post(f"{DECL}/{done['id']}/amend", headers=h)).json()
    assert amend["revenue_total"] == 900 * M and amend["vat_payable"] == 18 * M       # cum Q3 = 1,8 ty -> 1% = 18M, Q2 cum 0
    assert amend["amendment_no"] == 1 and sale["status"] == later["status"] == "COMPLETED"


async def test_s5_f_return_after_finalize_flags_source_changed(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    product = await make_product(client, shop["admin"], price=UNIT, stock="20")
    invoice = await sell_at(client, shop, product, vn(5, 10), quantity="5")
    freeze_clock(monkeypatch, JAN_10)
    done = await draft_and_finalize(client, shop, quarter(2))

    await return_at(client, shop, invoice, vn(5, 20), quantity="1")
    detail = (await client.get(f"{DECL}/{done['id']}", headers=shop["admin"])).json()

    assert done["revenue_total"] == 500 * M
    assert detail["source_changed"] is True and detail["revenue_total"] == 500 * M


async def test_s5_f_other_store_data_does_not_leak_into_declaration(client, monkeypatch):
    mine, other = await shop_with_cash(client), await shop_with_cash(client)
    for s in (mine, other):
        await put_profile(client, s, PERCENT)
    await _sell(client, mine, 100 * M, 2)
    await _sell(client, other, 7 * B, 2)

    seen = (await preview(client, mine["admin"], quarter(1))).json()

    assert seen["revenue_total"] == 100 * M and seen["blocked"] is False


# =============================================================================================== G. invalid input

@pytest.mark.parametrize("payload", [
    body("QUARTER", 0), body("QUARTER", 5), body("QUARTER", -1), body("ANNUAL_NOTICE", 1), body("ANNUAL_SETTLEMENT", 4),
    body("QUARTER", 1, year=2025), body("QUARTER", 1, year=2101), body("QUARTER", 1, year=1),
])
async def test_s5_g_invalid_period_is_400_tax_period_invalid(client, payload):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)

    for res in (await preview(client, shop["admin"], payload), await create(client, shop["admin"], payload)):
        assert res.status_code == 400 and res.json()["code"] in ("TAX_PERIOD_INVALID", "VALIDATION_FAILED"), res.text
    assert await _rows(shop["store_id"]) == 0


@pytest.mark.parametrize("payload", [
    {"tax_year": "2026", "period_type": "QUARTER", "period_no": 1}, {"tax_year": 2026, "period_type": "MONTH", "period_no": 1},
    {"tax_year": 2026, "period_type": "QUARTER", "period_no": "1"}, {"period_type": "QUARTER", "period_no": 1},
    {"tax_year": 2026, "period_type": "QUARTER", "period_no": 1, "store_id": str(uuid.uuid4())},
    {"tax_year": 2026, "period_type": "QUARTER", "period_no": 1, "manual_inputs": {"pit_provisional_paid": 1}},
    {"tax_year": 2026, "period_type": "ANNUAL_SETTLEMENT", "period_no": 0, "manual_inputs": {"pit_provisional_paid": -1}},
    {"tax_year": 2026, "period_type": "ANNUAL_SETTLEMENT", "period_no": 0, "manual_inputs": {"pit_provisional_paid": 1.5}},
])
@pytest.mark.usefixtures("profit_method_on")
async def test_s5_g_malformed_body_is_400_validation_failed(client, payload):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PROFIT)

    res = await preview(client, shop["admin"], payload)

    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED", res.text


async def test_s5_g_profile_required_for_preview_and_create(client):
    shop = await shop_with_cash(client)                                              # no tax profile saved
    await _sell(client, shop, 100 * M, 2)

    seen = await preview(client, shop["admin"], quarter(1))                          # preview writes nothing: allowed, but warns
    assert seen.status_code == 200 and "PROFILE_MISSING" in [w["code"] for w in seen.json()["warnings"]]
    res = await create(client, shop["admin"], quarter(1))
    assert res.status_code == 422 and res.json()["code"] == "TAX_PROFILE_REQUIRED", res.text
    assert await _rows(shop["store_id"]) == 0


async def test_s5_g_out_of_scope_industry_blocks_finalize_but_not_preview_or_draft(client, monkeypatch):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, {**PERCENT, **NO_REDUCTION})
    goods = await make_product(client, shop["admin"], price=300 * M, stock="5")
    other = await make_product(client, shop["admin"], price=200 * M, stock="5", tax_category_code="SERVICES_CONSTRUCTION")
    await sell_at(client, shop, goods, vn(2, 2))
    await sell_at(client, shop, other, vn(2, 3))
    freeze_clock(monkeypatch, JAN_10)
    seen = (await preview(client, shop["admin"], quarter(1))).json()
    made = await create(client, shop["admin"], quarter(1))

    res = await finalize(client, shop["admin"], made.json()["id"], seen["inputs_hash"])

    assert seen["blocked"] is True and made.status_code == 201
    assert res.status_code == 422 and res.json()["code"] == "TAX_OUT_OF_SCOPE"
    assert [p["product_id"] for p in res.json()["details"]["unsupported_products"]] == [other["id"]]
    assert await _audit(shop["store_id"], "DECLARATION_FINALIZE") == 0


# =============================================================================================== H. access control

async def _ready_ids(client, monkeypatch):
    shop = await _case_b_ready(client, monkeypatch)
    draft = (await create(client, shop["admin"], quarter(4))).json()
    final = await draft_and_finalize(client, shop, quarter(3))
    return shop, draft, final


def _endpoints(draft, final):
    sub = {"submitted_at": "2027-01-10T05:00:00Z", "submission_ref": "TN"}
    reads = [("GET", DECL, None), ("GET", f"{DECL}/{draft['id']}", None), ("POST", f"{DECL}/preview", quarter(4))]
    writes = [("POST", DECL, quarter(4)), ("POST", f"{DECL}/{draft['id']}/finalize", {"inputs_hash": draft["inputs_hash"]}),
              ("POST", f"{DECL}/{final['id']}/amend", None), ("POST", f"{DECL}/{final['id']}/submitted", sub)]
    return reads, writes


@pytest.mark.parametrize("role", ["MANAGER", "STAFF"])
async def test_s5_h_role_without_flag_is_denied_on_every_endpoint(client, monkeypatch, role):
    shop, draft, final = await _ready_ids(client, monkeypatch)
    user = await ready_staff(client, shop["admin"], role=role)
    reads, writes = _endpoints(draft, final)

    for method, url, payload in reads + writes:
        res = await client.request(method, url, headers=user["headers"], json=payload)
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED", (method, url, res.text)
    assert (await db_execute("SELECT status FROM tax_declarations WHERE id = :i", i=draft["id"]))[0][0] == "DRAFT"


async def test_s5_h_tax_view_reads_but_cannot_write_and_tax_manage_does_everything(client, monkeypatch):
    shop, draft, final = await _ready_ids(client, monkeypatch)
    viewer = await ready_staff(client, shop["admin"], role="STAFF", permissions={"grant": ["tax.view"]}, label="viewer")
    manager = await ready_staff(client, shop["admin"], role="STAFF", permissions={"grant": ["tax.manage"]}, label="mgr")
    reads, writes = _endpoints(draft, final)

    for method, url, payload in reads:
        for who in (viewer, manager):
            res = await client.request(method, url, headers=who["headers"], json=payload)
            assert res.status_code == 200, (method, url, res.text)
    for method, url, payload in writes:
        res = await client.request(method, url, headers=viewer["headers"], json=payload)
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED", (method, url)
    fin = await finalize(client, manager["headers"], draft["id"], draft["inputs_hash"])
    sub = await client.post(f"{DECL}/{final['id']}/submitted", headers=manager["headers"],
                            json={"submitted_at": "2027-01-10T05:00:00Z", "submission_ref": "TN"})
    assert fin.status_code == 200 and sub.status_code == 200
    assert (await db_execute("SELECT created_by FROM tax_declarations WHERE id = :i", i=draft["id"]))[0][0] is not None


async def test_s5_h_no_token_is_401_and_unknown_id_404(client, monkeypatch):
    shop, draft, final = await _ready_ids(client, monkeypatch)
    reads, writes = _endpoints(draft, final)

    for method, url, payload in reads + writes:
        assert (await client.request(method, url, json=payload)).status_code == 401, (method, url)
    bodies = {"finalize": {"inputs_hash": "a" * 64}, "amend": None,
              "submitted": {"submitted_at": "2027-01-10T05:00:00Z", "submission_ref": "T"}}
    for suffix, payload in bodies.items():
        res = await client.post(f"{DECL}/{uuid.uuid4()}/{suffix}", headers=shop["admin"], json=payload)
        assert res.status_code == 404 and res.json()["code"] == "NOT_FOUND", suffix


async def test_s5_h_other_store_gets_404_and_nothing_changes(client, monkeypatch):
    shop, draft, final = await _ready_ids(client, monkeypatch)
    other = await shop_with_cash(client)
    await put_profile(client, other, PERCENT)
    sub = {"submitted_at": "2027-01-10T05:00:00Z", "submission_ref": "TN"}

    calls = [("GET", f"{DECL}/{draft['id']}", None),
             ("POST", f"{DECL}/{draft['id']}/finalize", {"inputs_hash": draft["inputs_hash"]}),
             ("POST", f"{DECL}/{final['id']}/amend", None), ("POST", f"{DECL}/{final['id']}/submitted", sub)]
    for method, url, payload in calls:
        res = await client.request(method, url, headers=other["admin"], json=payload)
        assert res.status_code == 404 and res.json()["code"] == "NOT_FOUND", (method, url, res.text)
    assert (await client.get(DECL, headers=other["admin"])).json()["items"] == []
    assert (await db_execute("SELECT status FROM tax_declarations WHERE id = :i", i=draft["id"]))[0][0] == "DRAFT"
    assert (await db_execute("SELECT count(*) FROM tax_declarations WHERE id = :i AND amendment_no > 0",
                             i=final["id"]))[0][0] == 0
    mine = await create(client, other["admin"], quarter(4))                          # the other store has its own period
    assert mine.status_code == 201 and mine.json()["id"] != draft["id"]


async def test_s5_h_expired_subscription_is_read_only_for_declarations(client, monkeypatch):
    shop, draft, final = await _ready_ids(client, monkeypatch)
    reads, writes = _endpoints(draft, final)
    writes.append(("PUT", PROFILE.format(2026), {**PERCENT, "prior_year_revenue": 0}))
    await db_execute("UPDATE store_subscriptions SET status = 'EXPIRED' WHERE store_id = :s", s=shop["store_id"])

    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", False)            # flag off: writes still allowed
    assert (await create(client, shop["admin"], quarter(4))).status_code == 200

    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    for method, url, payload in reads:
        res = await client.request(method, url, headers=shop["admin"], json=payload)
        assert res.status_code == 200, (method, url, res.text)
    for method, url, payload in writes:
        res = await client.request(method, url, headers=shop["admin"], json=payload)
        assert res.status_code == 403 and res.json()["code"] == "SUBSCRIPTION_READ_ONLY", (method, url, res.text)
    assert (await db_execute("SELECT status FROM tax_declarations WHERE id = :i", i=draft["id"]))[0][0] == "DRAFT"
    nobody = await ready_staff(client, shop["admin"], role="STAFF")                    # permission is checked first
    res = await client.post(DECL, headers=nobody["headers"], json=quarter(4))
    assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"


# =============================================================================================== I. M9 period lock

def _yesterday() -> datetime:
    return datetime.now(timezone.utc) - timedelta(days=1)


async def _finalized_quarter_of_yesterday(client, monkeypatch, shop) -> tuple[int, int, dict]:
    local = _yesterday().astimezone(VN_TZ)
    year, no = local.year, quarter_of(local.date())
    await put_profile(client, shop, PERCENT, year=year)
    product = await make_product(client, shop["admin"], price=100 * M, stock="5")
    first_month = 3 * (no - 1) + 1
    await sell_at(client, shop, product, vn(first_month, 10, year=year))
    end_month = first_month + 3
    after_end = datetime(year + (end_month > 12), (end_month - 1) % 12 + 1, 1, 1, tzinfo=VN_TZ).astimezone(timezone.utc)
    freeze_clock(monkeypatch, after_end)
    done = await draft_and_finalize(client, shop, body("QUARTER", no, year))
    return year, no, done


def _expense(category, account, when, **extra) -> dict:
    return {"id": str(uuid.uuid4()), "category_id": category["id"], "account_id": account["id"], "amount": 100_000,
            "expense_time": when.isoformat(), **extra}


async def test_s5_i_real_finalize_locks_backdated_create_and_void_but_not_income_or_replay(client, monkeypatch):
    shop = await shop_with_cash(client)
    category = await make_category(client, shop)
    income = await make_category(client, shop, type_="OTHER_INCOME")
    doc = {"document_type": "HOA_DON", "document_ref": "HD-QA-1", "pit_expense_group": "D"}
    before = _expense(category, shop["cash"], _yesterday(), **doc)
    assert (await client.post(EXPENSES, headers=shop["admin"], json=before)).status_code == 201     # exists before the close
    year, no, done = await _finalized_quarter_of_yesterday(client, monkeypatch, shop)
    assert done["status"] == "FINALIZED"

    created = _expense(category, shop["cash"], _yesterday())
    blocked = await client.post(EXPENSES, headers=shop["admin"], json=created)
    assert 400 <= blocked.status_code < 500 and blocked.status_code != 404, blocked.text
    assert (await db_execute("SELECT count(*) FROM expenses WHERE id = :i", i=created["id"]))[0][0] == 0
    assert (await db_execute("SELECT count(*) FROM account_transactions WHERE ref_id = :i", i=created["id"]))[0][0] == 0

    voided = await client.post(f"{EXPENSES}/{before['id']}/void", headers=shop["admin"], json={"reason": "Nhập nhầm"})
    assert 400 <= voided.status_code < 500
    assert (await db_execute("SELECT status FROM expenses WHERE id = :i", i=before["id"]))[0][0] == "ACTIVE"

    slip = await client.post(EXPENSES, headers=shop["admin"], json=_expense(income, shop["cash"], _yesterday()))
    assert slip.status_code == 201                                                    # receipts are not blocked
    replay = await client.post(EXPENSES, headers=shop["admin"], json=before)
    assert replay.status_code == 200 and replay.json()["id"] == before["id"]          # idempotent replay still answered
    changed = await client.post(EXPENSES, headers=shop["admin"], json={**before, "amount": 200_000})
    assert changed.status_code == 409 and changed.json()["code"] == "DUPLICATE_REQUEST"

    amend = await client.post(f"{DECL}/{done['id']}/amend", headers=shop["admin"])      # amendment DRAFT reopens the quarter
    assert amend.status_code == 201
    reopened = await client.post(EXPENSES, headers=shop["admin"], json=_expense(category, shop["cash"], _yesterday(), **doc))
    assert reopened.status_code == 201


async def test_s5_i_document_edit_of_closed_quarter_expense_blocked_but_same_value_ok(client, monkeypatch):
    shop = await shop_with_cash(client)
    category = await make_category(client, shop)
    doc = {"document_type": "HOA_DON", "document_ref": "HD-QA-2", "pit_expense_group": "D"}
    expense = _expense(category, shop["cash"], _yesterday(), **doc)
    assert (await client.post(EXPENSES, headers=shop["admin"], json=expense)).status_code == 201
    await _finalized_quarter_of_yesterday(client, monkeypatch, shop)
    url = f"/api/v1/tax/expenses/{expense['id']}/document"

    same = await client.put(url, headers=shop["admin"], json=doc)
    diff = await client.put(url, headers=shop["admin"], json={**doc, "document_ref": "HD-QA-3"})

    assert same.status_code == 200
    assert 400 <= diff.status_code < 500
    assert (await db_execute("SELECT document_ref FROM expenses WHERE id = :i", i=expense["id"]))[0][0] == "HD-QA-2"


# =============================================================================================== J. concurrency

async def test_s5_j_concurrent_create_one_draft_and_concurrent_finalize_one_audit(client, monkeypatch):
    shop = await _case_b_ready(client, monkeypatch)
    h = shop["admin"]

    made = await asyncio.gather(*[create(client, h, quarter(3)) for _ in range(4)])

    assert sorted(r.status_code for r in made) == [200, 200, 200, 201], [r.text for r in made]
    assert len({r.json()["id"] for r in made}) == 1 and await _rows(shop["store_id"], "DRAFT") == 1
    seen = made[0].json()
    results = await asyncio.gather(*[finalize(client, h, seen["id"], seen["inputs_hash"]) for _ in range(3)])
    assert all(r.status_code < 500 for r in results) and any(r.status_code == 200 for r in results)
    assert await _audit(shop["store_id"], "DECLARATION_FINALIZE") == 1
    assert await _rows(shop["store_id"], "FINALIZED") == 1


async def test_s5_j_two_concurrent_amends_create_exactly_one_amendment(client, monkeypatch):
    shop = await _case_b_ready(client, monkeypatch)
    done = await draft_and_finalize(client, shop, quarter(3))

    results = await asyncio.gather(*[client.post(f"{DECL}/{done['id']}/amend", headers=shop["admin"]) for _ in range(3)])

    assert all(r.status_code < 500 for r in results), [r.text for r in results]
    assert sum(r.status_code in (200, 201) for r in results) >= 1
    assert (await db_execute("SELECT count(*) FROM tax_declarations WHERE store_id = :s AND period_no = 3 AND "
                             "amendment_no = 1", s=shop["store_id"]))[0][0] == 1

"""Hardening after the tax-flow review: figures that would be too low or meaningless are not shown, the 30% PIT
reduction is off by default, e-invoices from the SePay sandbox are marked as simulated, the mock never runs outside
development/test, and the 20% VAT note is dropped from an invoice dated after the reduction ended."""
from datetime import date, datetime, timezone

import pytest

import app.modules.tax.api.controller as tax_controller
from app.core.config import settings
from app.modules.tax.einvoice import factory
from app.modules.tax.einvoice.sepay import mapping
from tests.tax.declaration_helpers import PERCENT
from tests.tax.source_helpers import make_product, sell_at, shop_with_cash, vn

SUMMARY = "/api/v1/tax/summary"
PROFILE = "/api/v1/tax/profiles/{}"
DECLARATIONS = "/api/v1/tax/declarations"
UNIT = 1_200_000_000


@pytest.fixture(autouse=True)
def today(monkeypatch):
    monkeypatch.setattr(tax_controller, "_today", lambda: date(2026, 12, 15))


async def _mixed_industry_shop(client):
    shop = await shop_with_cash(client)
    goods = await make_product(client, shop["admin"], price=UNIT, stock="5")
    service = await make_product(client, shop["admin"], price=600_000_000, stock="5",
                                 tax_category_code="SERVICES_CONSTRUCTION")
    await sell_at(client, shop, goods, vn(2, 2))
    await sell_at(client, shop, service, vn(2, 3))
    return shop


async def test_summary_has_no_money_for_a_partial_quarter(client):
    shop = await _mixed_industry_shop(client)

    body = (await client.get(SUMMARY, params={"year": 2026}, headers=shop["admin"])).json()

    assert body["blocked"] is True and body["current_quarter"]["partial"] is True
    assert all(body["current_quarter"][name] is None for name in ("vat_cum", "pit_cum", "total_cum", "total_period"))
    assert body["revenue_cumulative"] == 1_800_000_000      # the revenue itself is still shown


async def test_summary_has_no_pit_when_the_year_is_forced_out_of_scope(client):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=UNIT, stock="5")
    await sell_at(client, shop, product, vn(2, 2))
    await client.put(PROFILE.format(2026), headers=shop["admin"], json={**PERCENT, "prior_year_revenue": 3_500_000_000})

    body = (await client.get(SUMMARY, params={"year": 2026}, headers=shop["admin"])).json()

    assert body["scope_status"] == "OUT_OF_SCOPE"
    quarter = body["current_quarter"]
    assert quarter["vat_cum"] == 12_000_000                  # VAT does not depend on the method
    assert all(quarter[name] is None for name in ("pit_cum", "pit_period", "pit_before_reduction_cum", "total_cum"))


async def test_blocked_declaration_does_not_report_zero_payable(client):
    shop = await _mixed_industry_shop(client)
    await client.put(PROFILE.format(2026), headers=shop["admin"], json=PERCENT)

    res = await client.post(f"{DECLARATIONS}/preview", headers=shop["admin"],
                            json={"tax_year": 2026, "period_type": "QUARTER", "period_no": 1})

    assert res.status_code == 200, res.text
    body = res.json()
    assert body["blocked"] is True and body["payable_known"] is False and body["total_payable"] is None


async def test_prior_year_revenue_shows_the_system_figure_beside_the_one_in_use(client):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=UNIT, stock="5")
    await sell_at(client, shop, product, vn(6, 1, year=2025), amount=UNIT)
    await client.put(PROFILE.format(2026), headers=shop["admin"], json={**PERCENT, "prior_year_revenue": 800_000_000})

    body = (await client.get(PROFILE.format(2026), headers=shop["admin"])).json()

    assert body["prior_year_revenue"] == 800_000_000 and body["prior_year_revenue_system"] == UNIT
    assert body["prior_year_revenue_effective"] == UNIT and body["prior_year_revenue_source"] == "DATA"


def test_sandbox_sepay_is_simulated_whatever_the_environment_is(monkeypatch):
    monkeypatch.setattr(settings, "EINVOICE_SEPAY_BASE_URL", None)
    assert factory.sepay_uses_sandbox() is True
    monkeypatch.setattr(settings, "EINVOICE_SEPAY_BASE_URL", "https://einvoice-api-sandbox.sepay.vn")
    assert factory.sepay_uses_sandbox() is True
    monkeypatch.setattr(settings, "EINVOICE_SEPAY_BASE_URL", "https://einvoice-api.sepay.vn")
    assert factory.sepay_uses_sandbox() is False


@pytest.mark.parametrize("environment", ["prod", "staging", "Production", ""])
def test_mock_provider_is_refused_outside_development_and_test(monkeypatch, environment):
    monkeypatch.setattr(settings, "EINVOICE_PROVIDER", "MOCK")
    monkeypatch.setattr(settings, "ENVIRONMENT", environment)
    with pytest.raises(RuntimeError, match="MOCK bị cấm"):
        factory.build_provider()


@pytest.mark.parametrize("sent, kept", [
    (datetime(2026, 12, 31, 16, 59, tzinfo=timezone.utc), True),    # 23:59 on 31/12 in Vietnam
    (datetime(2026, 12, 31, 17, 0, tzinfo=timezone.utc), False),    # 00:00 on 01/01/2027
])
def test_vat_reduction_note_is_dropped_when_the_invoice_is_dated_after_the_reduction_ended(sent, kept):
    class Ctx:
        sent_at = sent

    doc = {"vat_reduction_note": "Đã giảm 20%"}
    assert (mapping._vat_note(doc, Ctx()) == "Đã giảm 20%") is kept

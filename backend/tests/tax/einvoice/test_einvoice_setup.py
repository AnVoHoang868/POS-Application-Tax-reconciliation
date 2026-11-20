"""S10d: setup of the SePay account (ADR-M11-0002 5.1-5.4, 6.2, 8.1 row S10d, O-06).

Part 1 is pure (`decide`, `setup_status`, the rate guard). Part 2 runs the API on a real DB against `FakeSepay`:
every transition of the state machine 5.1, the 409s, a refused key saving nothing, 429, the audit log without keys, the
scanner bound `max(registered_at, issuing_since)` and the unchanged mock registration. Keys here are dummies."""
from __future__ import annotations

import logging
import uuid
from dataclasses import dataclass, field
from datetime import date, datetime, timedelta, timezone

import httpx
import pytest
import pytest_asyncio

from app.core.config import settings
from app.modules.tax.einvoice import setup, suspension
from app.modules.tax.einvoice.codes import SetupStatus
from app.modules.tax.einvoice.provider import ProviderAccount, ProviderTemplate
from app.modules.tax.einvoice.scanner import scan_once
from app.modules.tax.einvoice.secrets import credentials_loader
from app.modules.tax.einvoice.sepay.client import SepayClient
from app.modules.tax.einvoice.sepay.provider import SepayEinvoiceProvider
from app.modules.tax.einvoice.setup import Decision, Selection, SelectionError
from app.modules.tax.einvoice.worker import drain_outbox_once
from app.services.ledger import VN_TZ
from tests.helpers import db_execute, ready_staff
from tests.tax.declaration_helpers import PERCENT
from tests.tax.einvoice.einvoice_helpers import (
    einvoices_of, outbox_of, register_directly, register_sepay, sell_one, shop_with_tax_code, utcnow,
)
from tests.tax.einvoice.sepay_fake import BASE, CLIENT_ID, CLIENT_SECRET, FakeSepay

EI = "/api/v1/tax/einvoices"
CREDS = f"{EI}/registration/credentials"
YY = f"{utcnow().astimezone(VN_TZ).year % 100:02d}"
SERIES = f"C{YY}TSE"
OLD_SERIES = f"C{int(YY) - 1:02d}TSE"
APPROVED = "2020-01-05"
TODAY = date(2026, 11, 20)


def T(code: str, series: str = SERIES) -> ProviderTemplate:
    return ProviderTemplate(code, series, f"Mẫu {code}")


def acc(account_id: str = "acc-1", *, active: bool = True, approved: date | None = date(2020, 1, 5),
        templates: tuple = (T("1"), T("2"))) -> ProviderAccount:
    return ProviderAccount(account_id, "MATBAO", active, approved, templates)


def fake_account(account_id: str = "acc-1", *, active: bool = True, templates=(("1", SERIES), ("2", SERIES)),
                 approved: str | None = None) -> dict:
    item = {"id": account_id, "provider": "MATBAO", "active": active,
            "templates": [{"template_code": c, "invoice_series": s, "invoice_label": f"Mẫu {c}"} for c, s in templates]}
    if approved:
        item["tax_authority_approved_date"] = approved
    return item


# ------------------------------------------------------------------------------------------------ part 1: pure

def test_decide_follows_the_state_machine_of_adr_5_1():
    assert decide_status([]) == SetupStatus.WAITING_TAX_APPROVAL                                # no account
    assert decide_status([acc(active=False)]) == SetupStatus.WAITING_TAX_APPROVAL               # not active yet
    assert decide_status([acc(approved=None)]) == SetupStatus.WAITING_TAX_APPROVAL              # no approval date
    assert decide_status([acc(approved=TODAY + timedelta(days=1))]) == SetupStatus.WAITING_TAX_APPROVAL
    assert decide_status([acc(templates=())]) == SetupStatus.WAITING_TAX_APPROVAL               # nothing to issue with
    assert decide_status([acc()]) == SetupStatus.READY                                          # sandbox shape: mau 1 and 2
    assert decide_status([acc("a"), acc("b")]) == SetupStatus.NEEDS_SELECTION                   # two accounts
    assert decide_status([acc(templates=(T("2"), T("2", "C26TSF")))]) == SetupStatus.NEEDS_SELECTION  # two pairs
    assert decide_status([acc(templates=(T("1"),))]) == SetupStatus.NEEDS_SELECTION             # no mau 2: a person picks
    assert decide_status([acc(templates=(T("2", "C25TSE"),))]) == SetupStatus.NEEDS_SELECTION   # only last year's series
    only_one_eligible = [acc("a"), acc("b", active=False)]
    assert decide_status(only_one_eligible) == SetupStatus.READY


def decide_status(accounts, selection=None, current=None, today=TODAY):
    return setup.decide(accounts, today, selection, current).status


def test_decide_picks_the_sales_template_of_the_current_year():
    decision = setup.decide([acc(templates=(T("1"), T("2"), T("2", "C25TSE")))], date(2026, 11, 20))
    assert decision.template == T("2") and decision.account.id == "acc-1"
    assert setup.decide([acc()], date(2027, 1, 1)).status == SetupStatus.NEEDS_SELECTION  # C26 expired on 1 January


def test_decide_with_a_choice_and_a_stored_choice():
    accounts = [acc("a"), acc("b", templates=(T("2"), T("2", "C26TSF")))]
    ready = setup.decide(accounts, TODAY, Selection("b", "2", "C26TSF"))
    assert ready.status == SetupStatus.READY and ready.account.id == "b" and ready.template.invoice_series == "C26TSF"
    assert setup.decide(accounts, TODAY, Selection("a")).status == SetupStatus.READY             # account only: auto template
    assert setup.decide(accounts, TODAY, Selection("b")).status == SetupStatus.NEEDS_SELECTION   # still ambiguous
    waiting = setup.decide([acc("a", approved=None)], TODAY, Selection("a"))
    assert waiting.status == SetupStatus.WAITING_TAX_APPROVAL and waiting.account.id == "a"      # chosen, not approved yet
    for bad in (Selection("zzz"), Selection("a", "9", "C26TSE"), Selection("a", "2", "C99XXX"), Selection("a", "2")):
        with pytest.raises(SelectionError):
            setup.decide(accounts, TODAY, bad)
    # a READY store keeps its pair while the account still lists it (saving the same key again changes nothing) ...
    kept = setup.decide(accounts, TODAY, None, ("b", "2", "C26TSF"))
    assert kept.status == SetupStatus.READY and kept.template.invoice_series == "C26TSF"
    # ... and still when the approval date is not reported any more; otherwise the normal rules apply again
    assert setup.decide([acc("b", approved=None, templates=(T("2", "C26TSF"),))], TODAY, None, ("b", "2", "C26TSF")).status \
        == SetupStatus.READY
    assert setup.decide([acc("a")], TODAY, None, ("b", "2", "C26TSF")).account.id == "a"


def test_series_year_and_expiry():
    assert setup.series_year("C26TSE") == "26" and setup.series_year("") is None and setup.series_year("CXXTSE") is None
    assert setup.series_expired("C25TSE", date(2026, 1, 1)) and not setup.series_expired("C26TSE", date(2026, 12, 31))
    assert not setup.series_expired("???", TODAY)


def test_resumable_needs_active_approved_account_with_quota():
    assert setup.resumable(acc(), 5) and setup.resumable(acc(), None)          # an unreported quota is not "exhausted"
    assert not setup.resumable(acc(), 0) and not setup.resumable(acc(active=False), 5)
    assert not setup.resumable(acc(approved=None), 5) and not setup.resumable(None, 5)


def test_setup_status_is_computed_from_the_row_and_the_saved_key():
    class Cfg:
        provider_code, registration_status, suspended_reason, config_json = "SEPAY", "NONE", None, {}

    cfg = Cfg()
    assert setup.setup_status(None, False) == SetupStatus.NOT_CONNECTED
    assert setup.setup_status(cfg, False) == SetupStatus.NOT_CONNECTED
    cfg.registration_status = "PENDING"
    assert setup.setup_status(cfg, True) == SetupStatus.WAITING_TAX_APPROVAL
    cfg.config_json = {setup.PENDING_REASON: "NEEDS_SELECTION"}
    assert setup.setup_status(cfg, True) == SetupStatus.NEEDS_SELECTION
    cfg.registration_status = "ACCEPTED"
    assert setup.setup_status(cfg, True) == SetupStatus.READY
    cfg.suspended_reason = "BILLING_UNPAID"
    assert setup.setup_status(cfg, True) == SetupStatus.SUSPENDED
    assert setup.setup_status(cfg, False) == SetupStatus.NOT_CONNECTED          # key deleted: not connected any more
    cfg.provider_code, cfg.registration_status = "MOCK", "REJECTED"
    assert setup.setup_status(cfg, False) == SetupStatus.REJECTED
    cfg.registration_status = "ACCEPTED"
    assert setup.setup_status(cfg, False) == SetupStatus.SUSPENDED              # the mock has no key to lose


def test_vn_midnight_is_the_start_of_the_approval_day():
    assert setup.vn_midnight_utc(date(2026, 1, 5)) == datetime(2026, 1, 4, 17, 0, tzinfo=timezone.utc)


def test_rate_guard_allows_five_checks_per_ten_minutes_then_429():
    setup._attempts.clear()
    store, start = uuid.uuid4(), datetime(2026, 11, 20, 3, 0, tzinfo=timezone.utc)
    for n in range(5):
        setup.check_credentials_rate(store, start + timedelta(seconds=n))
    with pytest.raises(setup.AppError) as caught:
        setup.check_credentials_rate(store, start + timedelta(minutes=9))
    assert caught.value.status_code == 429 and caught.value.code == "RATE_LIMITED"
    setup.check_credentials_rate(uuid.uuid4(), start)                                   # another store is not affected
    setup.check_credentials_rate(store, start + timedelta(minutes=10, seconds=1))       # the window slides
    setup._attempts.clear()


# ------------------------------------------------------------------------------------------------ part 2: API

@dataclass
class Sepay:
    fake: FakeSepay
    provider: SepayEinvoiceProvider
    # provider_account_id is unique over the whole (shared) test database: every test gets its own account ids
    a1: str = field(default_factory=lambda: f"acc-{uuid.uuid4().hex[:10]}")
    a2: str = field(default_factory=lambda: f"acc-{uuid.uuid4().hex[:10]}")
    a3: str = field(default_factory=lambda: f"acc-{uuid.uuid4().hex[:10]}")


@pytest_asyncio.fixture(autouse=True)
async def _clean_state():
    setup._attempts.clear()
    setup._last_refresh.clear()
    yield
    setup._attempts.clear()
    setup._last_refresh.clear()


@pytest_asyncio.fixture
async def sepay(session_factory, use_provider):
    """The real `SepayEinvoiceProvider` over `FakeSepay`: one account `acc-1` with mau 1 and 2, approved 2020-01-05 (the
    sandbox gives the date through /v1/usage, not on the account)."""
    state = Sepay(None, None)
    fake = FakeSepay(accounts=[fake_account(state.a1)], usage={"quota_remaining": 50, "tax_authority_approved_date": APPROVED})
    client = SepayClient(BASE, credentials_loader(session_factory), transport=fake.transport(), max_rps=1000)
    provider = SepayEinvoiceProvider(client)
    use_provider(provider)
    state.fake, state.provider = fake, provider
    yield state
    await provider.aclose()


async def put(client, shop, *, secret: str = CLIENT_SECRET, headers=None, **extra):
    return await client.put(CREDS, headers=headers or shop["admin"],
                            json={"client_id": CLIENT_ID, "client_secret": secret, **extra})


async def cfg_of(store_id: str) -> dict | None:
    rows = await db_execute(
        "SELECT provider_code, registration_status, registered_at, issuing_since, provider_account_id, template_code, "
        "invoice_series, suspended_reason, registered_tax_code, config_json FROM einvoice_provider_configs WHERE store_id = :s",
        s=store_id)
    keys = ("provider_code", "registration_status", "registered_at", "issuing_since", "provider_account_id", "template_code",
            "invoice_series", "suspended_reason", "registered_tax_code", "config_json")
    return dict(zip(keys, rows[0])) if rows else None


async def secret_rows(store_id: str) -> list:
    return await db_execute("SELECT client_id, key_id, client_secret_enc FROM einvoice_provider_secrets WHERE store_id = :s",
                            s=store_id)


async def audit_actions(store_id: str) -> list[str]:
    return [r[0] for r in await db_execute("SELECT action_type FROM audit_logs WHERE store_id = :s AND action_type LIKE 'EINVOICE%' ORDER BY id", s=store_id)]


async def get_registration(client, shop) -> dict:
    res = await client.get(f"{EI}/registration", headers=shop["admin"])
    assert res.status_code == 200, res.text
    return res.json()


# --- NOT_CONNECTED -> READY / WAITING_TAX_APPROVAL / NEEDS_SELECTION ------------------------------------------------

async def test_put_credentials_with_one_approved_account_is_ready_at_once(client, shop, sepay, caplog):
    caplog.set_level(logging.DEBUG)
    assert (await get_registration(client, shop))["setup_status"] == "NOT_CONNECTED"
    before = utcnow()

    res = await put(client, shop)

    assert res.status_code == 200, res.text
    body = res.json()
    assert body["setup_status"] == "READY" and body["registration_status"] == "ACCEPTED" and body["provider_code"] == "SEPAY"
    assert body["credentials_saved"] is True and body["client_id_masked"] == "****" + CLIENT_ID[-4:]
    assert body["provider_account_id"] == sepay.a1 and body["template_code"] == "2" and body["invoice_series"] == SERIES
    assert body["tax_authority_approved_date"] == APPROVED and body["setup_url"] == settings.EINVOICE_SETUP_URL
    assert body["suspended_reason"] is None and body["accounts"] == [] and body["issuing_since"] is not None
    cfg = await cfg_of(shop["store_id"])
    assert cfg["registered_at"] == datetime(2020, 1, 5, tzinfo=VN_TZ) and cfg["issuing_since"] >= before
    assert cfg["registered_tax_code"] == shop["tax_code"] and cfg["config_json"] == {}
    assert sepay.fake.paths("GET") == ["/v1/provider-accounts", f"/v1/provider-accounts/{sepay.a1}", "/v1/usage"]
    assert await audit_actions(shop["store_id"]) == ["EINVOICE_CREDENTIALS_UPDATE", "EINVOICE_REGISTER"]
    # no key anywhere: not in the answer, not in the logs, and the stored secret is encrypted
    assert CLIENT_SECRET not in res.text and CLIENT_ID not in res.text
    assert CLIENT_SECRET not in caplog.text and "tok-" not in caplog.text
    ((client_id, key_id, blob),) = await secret_rows(shop["store_id"])
    assert client_id == CLIENT_ID and CLIENT_SECRET.encode() not in bytes(blob) and key_id


async def test_waiting_for_the_tax_authority_then_ready_when_approved(client, shop, sepay):
    sepay.fake.usage["tax_authority_approved_date"] = None           # not yet approved (a production-like answer)
    sepay.provider._client.base_url = "https://einvoice-api.sepay.vn"    # the sandbox rule below does not apply

    res = await put(client, shop)

    body = res.json()
    assert res.status_code == 200 and body["setup_status"] == "WAITING_TAX_APPROVAL" and body["registration_status"] == "PENDING"
    assert body["credentials_saved"] is True and body["registered_at"] is None and body["issuing_since"] is None
    assert body["provider_account_id"] == sepay.a1 and body["template_code"] is None
    cfg = await cfg_of(shop["store_id"])
    assert cfg["registered_tax_code"] is None and cfg["config_json"] == {"pending_reason": "WAITING_TAX_APPROVAL"}
    assert await audit_actions(shop["store_id"]) == ["EINVOICE_CREDENTIALS_UPDATE"]

    sepay.fake.usage["tax_authority_approved_date"] = APPROVED       # SePay reports the approval; an old app posts no body
    again = await client.post(f"{EI}/registration", headers=shop["admin"])

    assert again.status_code == 200 and again.json()["setup_status"] == "READY"
    cfg = await cfg_of(shop["store_id"])
    assert cfg["registration_status"] == "ACCEPTED" and cfg["registered_tax_code"] == shop["tax_code"]
    assert cfg["issuing_since"] is not None and cfg["config_json"] == {}
    assert (await audit_actions(shop["store_id"]))[-1] == "EINVOICE_REGISTER"


async def test_sandbox_without_an_approval_date_counts_as_approved_today(client, shop, sepay):
    sepay.fake.usage["tax_authority_approved_date"] = None           # the real sandbox answer; BASE is the sandbox URL

    body = (await put(client, shop)).json()

    today = utcnow().astimezone(VN_TZ).date().isoformat()
    assert body["setup_status"] == "READY" and body["tax_authority_approved_date"] == today


async def test_an_approval_date_after_today_keeps_waiting(client, shop, sepay):
    tomorrow = (utcnow().astimezone(VN_TZ).date() + timedelta(days=1)).isoformat()
    sepay.fake.usage["tax_authority_approved_date"] = tomorrow

    body = (await put(client, shop)).json()

    assert body["setup_status"] == "WAITING_TAX_APPROVAL" and body["registration_status"] == "PENDING"


async def test_an_inactive_account_waits_and_the_account_date_beats_the_usage_date(client, shop, sepay):
    sepay.fake.accounts[:] = [fake_account(sepay.a1, active=False)]
    assert (await put(client, shop)).json()["setup_status"] == "WAITING_TAX_APPROVAL"

    other = await shop_with_tax_code(client)
    sepay.fake.accounts[:] = [fake_account(sepay.a3, approved="2021-03-04")]       # date on the account itself
    sepay.fake.usage["tax_authority_approved_date"] = None
    sepay.provider._client.base_url = "https://einvoice-api.sepay.vn"
    body = (await put(client, other)).json()
    assert body["setup_status"] == "READY" and body["tax_authority_approved_date"] == "2021-03-04"


async def test_several_accounts_need_a_choice_then_ready_with_it(client, shop, sepay):
    sepay.fake.accounts[:] = [fake_account(sepay.a1), fake_account(sepay.a2)]

    res = await put(client, shop)

    body = res.json()
    assert res.status_code == 200 and body["setup_status"] == "NEEDS_SELECTION" and body["registration_status"] == "PENDING"
    assert [a["id"] for a in body["accounts"]] == [sepay.a1, sepay.a2]
    assert body["accounts"][0]["templates"][1] == {"template_code": "2", "invoice_series": SERIES, "invoice_label": "Mẫu 2"}
    assert body["accounts"][0]["active"] is True and body["provider_account_id"] is None
    listed = await client.get(f"{EI}/registration/provider-accounts", headers=shop["admin"])
    assert listed.status_code == 200 and len(listed.json()["accounts"]) == 2 and listed.json()["quota_remaining"] == 50
    assert (await get_registration(client, shop))["setup_status"] == "NEEDS_SELECTION"

    bad = await client.post(f"{EI}/registration", headers=shop["admin"], json={"provider_account_id": "nope"})
    assert bad.status_code == 400 and bad.json()["code"] == "VALIDATION_FAILED"
    assert (await get_registration(client, shop))["setup_status"] == "NEEDS_SELECTION"

    chosen = await client.post(f"{EI}/registration", headers=shop["admin"], json={
        "provider_account_id": sepay.a2, "template_code": "2", "invoice_series": SERIES, "seller_store_xid": "loc-7"})
    body = chosen.json()
    assert chosen.status_code == 200 and body["setup_status"] == "READY" and body["provider_account_id"] == sepay.a2
    assert body["seller_store_xid"] == "loc-7" and body["accounts"] == []


async def test_one_account_with_two_series_needs_a_choice(client, shop, sepay):
    sepay.fake.accounts[:] = [fake_account(sepay.a1, templates=(("2", SERIES), ("2", f"C{YY}TSF")))]

    assert (await put(client, shop)).json()["setup_status"] == "NEEDS_SELECTION"
    res = await client.post(f"{EI}/registration", headers=shop["admin"], json={"template_code": "2", "invoice_series": f"C{YY}TSF"})
    assert res.json()["setup_status"] == "READY" and res.json()["invoice_series"] == f"C{YY}TSF"


# --- READY -> SUSPENDED -> READY, DELETE ------------------------------------------------------------------------------

async def test_suspended_store_resumes_by_the_account_refresh_only_when_quota_is_left(client, shop, sepay, session_factory):
    await put(client, shop)
    store = uuid.UUID(shop["store_id"])
    now = utcnow()
    assert await suspension.suspend_store(session_factory, store, "QUOTA_EXHAUSTED", "hết hạn ngạch", now)
    body = await get_registration(client, shop)
    assert body["setup_status"] == "SUSPENDED" and body["suspended_reason"] == "QUOTA_EXHAUSTED"

    sepay.fake.usage["quota_remaining"] = 0
    assert await setup.refresh_accounts_once(session_factory, sepay.provider, now=now, store_id=store) == 0
    assert (await get_registration(client, shop))["setup_status"] == "SUSPENDED"

    sepay.fake.accounts[:] = [fake_account(sepay.a1, active=False)]            # the account was switched off: still suspended
    sepay.fake.usage["quota_remaining"] = 9
    assert await setup.refresh_accounts_once(session_factory, sepay.provider, now=now, store_id=store) == 0
    assert (await cfg_of(shop["store_id"]))["suspended_reason"] is not None

    sepay.fake.accounts[:] = [fake_account(sepay.a1)]
    assert await setup.refresh_accounts_once(session_factory, sepay.provider, now=now, store_id=store) == 1
    body = await get_registration(client, shop)
    assert body["setup_status"] == "READY" and body["suspended_reason"] is None
    assert (await audit_actions(shop["store_id"])).count("EINVOICE_SUSPEND") == 2        # suspend, then resume


async def test_refresh_is_throttled_per_store_and_skips_stores_that_need_nothing(client, shop, sepay, session_factory):
    await put(client, shop)
    now = utcnow()
    assert await setup.refresh_accounts_once(session_factory, sepay.provider, now=now) == 0       # READY: nothing to do
    reads = len(sepay.fake.seen)
    await suspension.suspend_store(session_factory, uuid.UUID(shop["store_id"]), "BILLING_UNPAID", "chưa thanh toán", now)

    assert await setup.refresh_accounts_once(session_factory, sepay.provider, now=now) == 1       # reads SePay, resumes
    await suspension.suspend_store(session_factory, uuid.UUID(shop["store_id"]), "BILLING_UNPAID", "lại nợ", now)
    reads = len(sepay.fake.seen)
    assert await setup.refresh_accounts_once(session_factory, sepay.provider, now=now + timedelta(minutes=5)) == 0
    assert len(sepay.fake.seen) == reads                                                             # inside the 30 minutes
    assert await setup.refresh_accounts_once(session_factory, sepay.provider, now=now + timedelta(minutes=31)) == 1


async def test_refresh_ignores_providers_without_accounts_and_failed_reads(client, shop, sepay, session_factory, fake):
    await put(client, shop)
    store = uuid.UUID(shop["store_id"])
    await suspension.suspend_store(session_factory, store, "BILLING_UNPAID", "x", utcnow())
    assert await setup.refresh_accounts_once(session_factory, fake, now=utcnow(), store_id=store) == 0   # mock provider
    original = sepay.fake._route
    sepay.fake._route = lambda request, body: (httpx.Response(500, json={}) if request.url.path == "/v1/provider-accounts"
                                               else original(request, body))
    assert await setup.refresh_accounts_once(session_factory, sepay.provider, now=utcnow(), store_id=store) == 0
    assert (await cfg_of(shop["store_id"]))["suspended_reason"] == "BILLING_UNPAID"                      # a failed read changes nothing
    sepay.fake._route = original
    sepay.fake.accounts[:] = []                                                                           # no account at all
    assert await setup.refresh_accounts_once(session_factory, sepay.provider, now=utcnow(), store_id=store) == 0
    assert (await cfg_of(shop["store_id"]))["suspended_reason"] == "ACCOUNT_NOT_FOUND"


async def test_post_registration_resumes_a_suspended_store_when_quota_is_back(client, shop, sepay, session_factory):
    await put(client, shop)
    await suspension.suspend_store(session_factory, uuid.UUID(shop["store_id"]), "QUOTA_EXHAUSTED", "x", utcnow())
    sepay.fake.usage["quota_remaining"] = 0
    assert (await client.post(f"{EI}/registration", headers=shop["admin"])).json()["setup_status"] == "SUSPENDED"
    sepay.fake.usage["quota_remaining"] = 20

    res = await client.post(f"{EI}/registration", headers=shop["admin"])

    assert res.status_code == 200 and res.json()["setup_status"] == "READY"
    assert (await cfg_of(shop["store_id"]))["suspended_reason"] is None


async def test_delete_credentials_keeps_the_registration_but_suspends_and_forgets_the_token(client, shop, sepay):
    await put(client, shop)
    issuing = (await cfg_of(shop["store_id"]))["issuing_since"]
    await client.get(f"{EI}/registration/provider-accounts", headers=shop["admin"])      # PUT checked the key without caching
    cached = sepay.fake.token_calls                                                        # this call fetched (and cached) a token
    await client.get(f"{EI}/registration/provider-accounts", headers=shop["admin"])
    assert sepay.fake.token_calls == cached

    res = await client.delete(CREDS, headers=shop["admin"])

    body = res.json()
    assert res.status_code == 200 and body["setup_status"] == "NOT_CONNECTED" and body["credentials_saved"] is False
    assert body["client_id_masked"] is None and body["registration_status"] == "ACCEPTED"
    assert body["suspended_reason"] == "INVALID_CREDENTIALS" and body["provider_account_id"] == sepay.a1
    assert await secret_rows(shop["store_id"]) == []
    assert (await audit_actions(shop["store_id"]))[-1] == "EINVOICE_CREDENTIALS_DELETE"
    assert (await client.delete(CREDS, headers=shop["admin"])).status_code == 404                  # nothing left to delete
    nokey = await client.get(f"{EI}/registration/provider-accounts", headers=shop["admin"])
    assert nokey.status_code == 422 and nokey.json()["code"] == "EINVOICE_CREDENTIALS_REQUIRED"

    again = await put(client, shop)                                                                 # same account again
    assert again.json()["setup_status"] == "READY" and again.json()["suspended_reason"] is None
    assert (await cfg_of(shop["store_id"]))["issuing_since"] == issuing                           # no gap, nothing lost
    await client.get(f"{EI}/registration/provider-accounts", headers=shop["admin"])
    assert sepay.fake.token_calls == cached + 2                  # PUT checked the new key, then the cache had been dropped


async def test_delete_credentials_of_a_suspended_store_and_of_a_waiting_store(client, shop, sepay, session_factory):
    await put(client, shop)
    await suspension.suspend_store(session_factory, uuid.UUID(shop["store_id"]), "BILLING_UNPAID", "x", utcnow())
    body = (await client.delete(CREDS, headers=shop["admin"])).json()
    assert body["setup_status"] == "NOT_CONNECTED" and body["suspended_reason"] == "INVALID_CREDENTIALS"

    other = await shop_with_tax_code(client)
    sepay.fake.accounts[:] = [fake_account(sepay.a3, active=False)]
    await put(client, other)
    assert (await cfg_of(other["store_id"]))["provider_account_id"] == sepay.a3
    res = await client.delete(CREDS, headers=other["admin"])
    cfg = await cfg_of(other["store_id"])
    assert res.json()["setup_status"] == "NOT_CONNECTED"
    assert cfg["registration_status"] == "NONE" and cfg["provider_account_id"] is None and cfg["suspended_reason"] is None


# --- the key is checked before anything is saved ---------------------------------------------------------------------

async def test_a_refused_key_is_422_and_saves_nothing(client, shop, sepay):
    res = await put(client, shop, secret="wrong-secret")

    assert res.status_code == 422 and res.json()["code"] == "EINVOICE_CREDENTIALS_INVALID"
    assert "wrong-secret" not in res.text
    assert await cfg_of(shop["store_id"]) is None and await secret_rows(shop["store_id"]) == []
    assert await audit_actions(shop["store_id"]) == []
    assert sepay.fake.paths("GET") == []                               # the accounts were never read
    assert (await get_registration(client, shop))["setup_status"] == "NOT_CONNECTED"


async def test_a_refused_key_does_not_replace_the_saved_one(client, shop, sepay):
    await put(client, shop)

    res = await put(client, shop, secret="wrong-secret")

    assert res.status_code == 422
    ((_, _, blob),) = await secret_rows(shop["store_id"])
    sepay.fake.expire_tokens()
    still = await client.get(f"{EI}/registration/provider-accounts", headers=shop["admin"])
    assert still.status_code == 200                                    # the old key still opens the account
    assert (await cfg_of(shop["store_id"]))["registration_status"] == "ACCEPTED"


async def test_an_unreachable_provider_is_503_and_saves_nothing(client, shop, session_factory, use_provider):
    def boom(request: httpx.Request):
        raise httpx.ConnectError("down")

    provider = SepayEinvoiceProvider(SepayClient(BASE, credentials_loader(session_factory),
                                                 transport=httpx.MockTransport(boom), max_rps=1000))
    use_provider(provider)

    res = await put(client, shop)

    assert res.status_code == 503 and res.json()["code"] == "EINVOICE_PROVIDER_UNAVAILABLE"
    assert await cfg_of(shop["store_id"]) is None and await secret_rows(shop["store_id"]) == []
    await provider.aclose()


async def test_a_store_without_a_tax_code_gets_422(client, sepay):
    from tests.returns.return_helpers import new_shop

    bare = await new_shop(client, cash_opening=1_000_000)
    res = await client.put(CREDS, headers=bare["admin"], json={"client_id": CLIENT_ID, "client_secret": CLIENT_SECRET})
    assert res.status_code == 422 and res.json()["code"] == "TAX_CODE_REQUIRED"
    assert sepay.fake.token_calls == 0


async def test_body_is_validated_and_never_takes_the_store_id(client, shop, sepay):
    for body in ({}, {"client_id": "", "client_secret": "x"}, {"client_id": CLIENT_ID},
                 {"client_id": CLIENT_ID, "client_secret": "x", "store_id": str(uuid.uuid4())}):
        res = await client.put(CREDS, headers=shop["admin"], json=body)
        assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED", body
    assert sepay.fake.token_calls == 0
    bad = await client.post(f"{EI}/registration", headers=shop["admin"], json={"store_id": str(uuid.uuid4())})
    assert bad.status_code == 400


async def test_six_checks_in_ten_minutes_get_429(client, shop, sepay):
    for _ in range(5):
        assert (await put(client, shop, secret="wrong-secret")).status_code == 422
    res = await put(client, shop)                                       # even a good key: the guard comes first

    assert res.status_code == 429 and res.json()["code"] == "RATE_LIMITED"
    assert sepay.fake.token_calls == 0 and await secret_rows(shop["store_id"]) == []
    other = await shop_with_tax_code(client)
    assert (await put(client, other)).status_code == 200                # the limit is per store


async def test_credentials_are_https_only_in_production(client, shop, sepay, monkeypatch):
    monkeypatch.setattr(settings, "ENVIRONMENT", "production")

    res = await put(client, shop)
    assert res.status_code == 400 and res.json()["code"] == "EINVOICE_HTTPS_REQUIRED"
    assert sepay.fake.token_calls == 0

    via_proxy = await client.put(CREDS, headers={**shop["admin"], "X-Forwarded-Proto": "https"},
                                 json={"client_id": CLIENT_ID, "client_secret": "wrong-secret"})
    assert via_proxy.status_code == 422                                  # passed the HTTPS gate, refused by SePay
    plain = await client.put(CREDS, headers={**shop["admin"], "X-Forwarded-Proto": "http"},
                             json={"client_id": CLIENT_ID, "client_secret": CLIENT_SECRET})
    assert plain.status_code == 400


# --- 409: tax code and provider account ----------------------------------------------------------------------------

async def test_tax_code_taken_by_another_store_is_409_before_sepay_is_called(client, shop, sepay):
    assert (await put(client, shop)).status_code == 200
    other = await shop_with_tax_code(client)
    await db_execute("UPDATE stores SET tax_code = :t WHERE id = :s", t=shop["tax_code"], s=other["store_id"])
    calls = sepay.fake.token_calls

    res = await put(client, other)

    assert res.status_code == 409 and res.json()["code"] == "TAX_CODE_TAKEN"
    assert sepay.fake.token_calls == calls
    assert await cfg_of(other["store_id"]) is None and await secret_rows(other["store_id"]) == []


async def test_the_same_provider_account_cannot_serve_two_stores(client, shop, sepay):
    assert (await put(client, shop)).status_code == 200
    second = await shop_with_tax_code(client)

    res = await put(client, second)

    assert res.status_code == 409 and res.json()["code"] == "EINVOICE_PROVIDER_ACCOUNT_TAKEN"
    assert await cfg_of(second["store_id"]) is None and await secret_rows(second["store_id"]) == []
    assert await audit_actions(second["store_id"]) == []
    assert (await get_registration(client, shop))["provider_account_id"] == sepay.a1          # the first store is untouched


async def test_choosing_an_account_of_another_store_is_409(client, shop, sepay):
    await put(client, shop)                                              # takes acc-1
    second = await shop_with_tax_code(client)
    sepay.fake.accounts[:] = [fake_account(sepay.a1), fake_account(sepay.a2)]
    assert (await put(client, second)).json()["setup_status"] == "NEEDS_SELECTION"

    res = await client.post(f"{EI}/registration", headers=second["admin"], json={"provider_account_id": sepay.a1})
    assert res.status_code == 409 and res.json()["code"] == "EINVOICE_PROVIDER_ACCOUNT_TAKEN"
    ok = await client.post(f"{EI}/registration", headers=second["admin"], json={"provider_account_id": sepay.a2})
    assert ok.status_code == 200 and ok.json()["setup_status"] == "READY"


# --- audit, permissions, plan, provider --------------------------------------------------------------------------------

async def test_audit_rows_never_contain_a_key(client, shop, sepay):
    await put(client, shop)
    await put(client, shop)
    await client.delete(CREDS, headers=shop["admin"])

    rows = await db_execute(
        "SELECT action_type, coalesce(changes_summary, '') || coalesce(before_data::text, '') || coalesce(after_data::text, '') "
        "FROM audit_logs WHERE store_id = :s AND action_type LIKE 'EINVOICE%' ORDER BY id", s=shop["store_id"])
    text = " ".join(r[1] for r in rows)
    assert [r[0] for r in rows].count("EINVOICE_CREDENTIALS_UPDATE") == 2 and "EINVOICE_CREDENTIALS_DELETE" in {r[0] for r in rows}
    assert CLIENT_SECRET not in text and CLIENT_ID not in text and "tok-" not in text
    assert "****" + CLIENT_ID[-4:] in text and sepay.a1 in text


@pytest.mark.parametrize("role", ["MANAGER", "STAFF"])
async def test_roles_without_the_flag_are_denied_on_every_setup_endpoint(client, shop, sepay, role):
    staff = await ready_staff(client, shop["admin"], role=role)
    for method, url, body in (("PUT", CREDS, {"client_id": CLIENT_ID, "client_secret": CLIENT_SECRET}), ("DELETE", CREDS, None),
                              ("GET", f"{EI}/registration/provider-accounts", None), ("POST", f"{EI}/registration", None)):
        res = await client.request(method, url, headers=staff["headers"], json=body)
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED", (method, url)
    assert sepay.fake.token_calls == 0


async def test_view_flag_cannot_change_the_setup_but_manage_flag_can(client, shop, sepay):
    viewer = await ready_staff(client, shop["admin"], role="STAFF", permissions={"grant": ["tax.view"]})
    manager = await ready_staff(client, shop["admin"], role="STAFF", permissions={"grant": ["tax.manage"]})
    for method, url, body in (("PUT", CREDS, {"client_id": CLIENT_ID, "client_secret": CLIENT_SECRET}), ("DELETE", CREDS, None),
                              ("GET", f"{EI}/registration/provider-accounts", None), ("POST", f"{EI}/registration", None)):
        res = await client.request(method, url, headers=viewer["headers"], json=body)
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED", (method, url)
    assert (await client.get(f"{EI}/registration", headers=viewer["headers"])).status_code == 200   # reads stay open

    assert (await put(client, shop, headers=manager["headers"])).status_code == 200
    assert (await client.get(f"{EI}/registration/provider-accounts", headers=manager["headers"])).status_code == 200
    assert (await client.post(f"{EI}/registration", headers=manager["headers"])).status_code == 200
    assert (await client.delete(CREDS, headers=manager["headers"])).status_code == 200


async def test_other_store_sees_nothing_and_cannot_delete(client, shop, sepay):
    await put(client, shop)
    other = await shop_with_tax_code(client)

    body = await get_registration(client, other)
    assert body["credentials_saved"] is False and body["client_id_masked"] is None and body["setup_status"] == "NOT_CONNECTED"
    res = await client.delete(CREDS, headers=other["admin"])
    assert res.status_code == 404 and res.json()["code"] == "NOT_FOUND"
    assert len(await secret_rows(shop["store_id"])) == 1
    nokey = await client.get(f"{EI}/registration/provider-accounts", headers=other["admin"])
    assert nokey.status_code == 422 and nokey.json()["code"] == "EINVOICE_CREDENTIALS_REQUIRED"
    assert (await client.post(f"{EI}/registration", headers=other["admin"])).json()["code"] == "EINVOICE_CREDENTIALS_REQUIRED"


async def test_unauthenticated_calls_are_401(client):
    for method, url in (("PUT", CREDS), ("DELETE", CREDS), ("GET", f"{EI}/registration/provider-accounts")):
        assert (await client.request(method, url)).status_code == 401


async def test_an_expired_plan_can_still_enter_and_fix_the_key_o06(client, shop, sepay, monkeypatch):
    monkeypatch.setattr(settings, "ENFORCE_SUBSCRIPTION_READ_ONLY", True)
    await db_execute("UPDATE store_subscriptions SET status = 'EXPIRED' WHERE store_id = :s", s=shop["store_id"])

    assert (await put(client, shop)).status_code == 200
    assert (await client.get(f"{EI}/registration/provider-accounts", headers=shop["admin"])).status_code == 200
    assert (await client.post(f"{EI}/registration", headers=shop["admin"])).status_code == 200
    assert (await client.delete(CREDS, headers=shop["admin"])).status_code == 200


async def test_setup_needs_the_sepay_provider(client, shop, fake, use_provider):
    for provider in (fake, None):
        use_provider(provider)
        for method, url, body in (("PUT", CREDS, {"client_id": CLIENT_ID, "client_secret": CLIENT_SECRET}),
                                  ("GET", f"{EI}/registration/provider-accounts", None)):
            res = await client.request(method, url, headers=shop["admin"], json=body)
            assert res.status_code == 422 and res.json()["code"] == "EINVOICE_PROVIDER_NOT_SEPAY", (provider, method)
    assert await cfg_of(shop["store_id"]) is None


async def test_post_registration_without_a_key_is_422_with_the_sepay_provider(client, shop, sepay):
    res = await client.post(f"{EI}/registration", headers=shop["admin"])
    assert res.status_code == 422 and res.json()["code"] == "EINVOICE_CREDENTIALS_REQUIRED"


async def test_post_registration_with_the_mock_provider_is_unchanged(client, shop, fake, use_provider):
    use_provider(fake)

    res = await client.post(f"{EI}/registration", headers=shop["admin"])          # an old app: no body

    body = res.json()
    assert res.status_code == 200 and body["registration_status"] == "ACCEPTED" and body["provider_code"] == "MOCK"
    assert body["setup_status"] == "READY" and body["credentials_saved"] is False and body["client_id_masked"] is None
    assert len(fake.ops("register")) == 1
    other = await shop_with_tax_code(client)
    res = await client.post(f"{EI}/registration", headers=other["admin"], json={})  # a body is accepted and ignored
    assert res.status_code == 200 and res.json()["setup_status"] == "READY"


async def test_moving_a_store_from_the_mock_to_sepay_cancels_the_simulated_queue(client, shop, sepay, session_factory, fake):
    store = uuid.UUID(shop["store_id"])
    await register_directly(shop["store_id"])
    await sell_one(client, shop)
    await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=store)
    await drain_outbox_once(session_factory, fake, now=utcnow() + timedelta(seconds=1), batch_size=50, store_id=store)
    await sell_one(client, shop)
    await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=store)
    issued, queued = await einvoices_of(shop["store_id"])
    assert issued["status"] == "ISSUED" and queued["status"] == "PENDING"

    res = await put(client, shop)

    assert res.status_code == 200 and res.json()["provider_code"] == "SEPAY" and res.json()["setup_status"] == "READY"
    after = {e["id"]: e for e in await einvoices_of(shop["store_id"])}
    assert after[issued["id"]]["status"] == "ISSUED"                                   # history stays
    assert after[queued["id"]]["status"] == "CANCELLED" and after[queued["id"]]["error_code"] == "PROVIDER_SWITCHED"
    (outbox,) = await outbox_of(shop["store_id"], queued["id"])
    assert outbox["state"] == "DEAD" and "mô phỏng" in outbox["last_error"]
    switch = await db_execute("SELECT after_data FROM audit_logs WHERE store_id = :s AND action_type = 'EINVOICE_PROVIDER_SWITCH'",
                              s=shop["store_id"])
    assert switch[0][0]["cancelled_outbox"] == 1 and switch[0][0]["cancelled_einvoices"] == 1
    assert (await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=store)).originals == 0


# --- series of a new year -------------------------------------------------------------------------------------------

async def test_a_new_year_series_is_taken_over_when_it_is_unique(client, shop, sepay, session_factory):
    await put(client, shop)
    await db_execute("UPDATE einvoice_provider_configs SET invoice_series = :s WHERE store_id = :i", s=OLD_SERIES, i=shop["store_id"])

    assert await setup.refresh_accounts_once(session_factory, sepay.provider, now=utcnow(), store_id=uuid.UUID(shop["store_id"])) == 0

    cfg = await cfg_of(shop["store_id"])
    assert cfg["invoice_series"] == SERIES and cfg["suspended_reason"] is None
    assert "EINVOICE_SERIES_UPDATE" in await audit_actions(shop["store_id"])


async def test_an_ambiguous_new_series_suspends_until_a_person_chooses(client, shop, sepay, session_factory):
    sepay.fake.accounts[:] = [fake_account(sepay.a1, templates=(("2", SERIES), ("2", f"C{YY}TSF")))]
    await put(client, shop)
    await client.post(f"{EI}/registration", headers=shop["admin"], json={"template_code": "2", "invoice_series": SERIES})
    await db_execute("UPDATE einvoice_provider_configs SET invoice_series = :s WHERE store_id = :i", s=OLD_SERIES, i=shop["store_id"])

    await setup.refresh_accounts_once(session_factory, sepay.provider, now=utcnow(), store_id=uuid.UUID(shop["store_id"]))
    body = await get_registration(client, shop)
    assert body["setup_status"] == "SUSPENDED" and body["suspended_reason"] == "SERIES_EXPIRED"

    chosen = await client.post(f"{EI}/registration", headers=shop["admin"], json={
        "provider_account_id": sepay.a1, "template_code": "2", "invoice_series": f"C{YY}TSF"})
    assert chosen.json()["setup_status"] == "READY" and chosen.json()["invoice_series"] == f"C{YY}TSF"
    assert chosen.json()["suspended_reason"] is None


# --- scanner bound: max(registered_at, issuing_since) -------------------------------------------------------------------

async def _required(client, shop):
    res = await client.put("/api/v1/tax/profiles/2026", headers=shop["admin"],
                           json={**PERCENT, "prior_year_revenue": 2_000_000_000})
    assert res.status_code == 200, res.text


async def test_sales_before_issuing_since_get_no_einvoice_and_show_as_missing(client, shop, session_factory):
    await _required(client, shop)
    before = await sell_one(client, shop)
    since = utcnow()
    after = await sell_one(client, shop)
    await register_sepay(shop["store_id"], registered_at=utcnow() - timedelta(days=30), issuing_since=since)

    result = await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=uuid.UUID(shop["store_id"]))

    assert result.originals == 1
    assert [e["invoice_id"] for e in await einvoices_of(shop["store_id"])] == [uuid.UUID(after["id"])]
    missing = (await client.get(f"{EI}/missing", headers=shop["admin"])).json()
    reasons = {i["invoice_id"]: i["reason"] for i in missing["items"]}
    assert reasons[before["id"]] == "NO_EINVOICE" and reasons[after["id"]] == "PENDING"


async def test_registered_at_after_issuing_since_is_the_bound_when_it_is_later(client, shop, session_factory):
    old = await sell_one(client, shop)
    approved = utcnow()
    new = await sell_one(client, shop)
    await register_sepay(shop["store_id"], registered_at=approved, issuing_since=approved - timedelta(days=3))

    await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=uuid.UUID(shop["store_id"]))

    assert [e["invoice_id"] for e in await einvoices_of(shop["store_id"])] == [uuid.UUID(new["id"])] and old["id"] != new["id"]


async def test_a_row_without_issuing_since_still_uses_registered_at(client, shop, session_factory):
    old = await sell_one(client, shop)
    registered = await register_directly(shop["store_id"], utcnow() + timedelta(seconds=0))
    new = await sell_one(client, shop)

    result = await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=uuid.UUID(shop["store_id"]))

    assert result.originals == 1 and registered is not None and old["id"] != new["id"]
    assert [e["invoice_id"] for e in await einvoices_of(shop["store_id"])] == [uuid.UUID(new["id"])]


async def test_connecting_sets_issuing_since_so_older_sales_are_not_issued_in_bulk(client, shop, sepay, session_factory):
    await sell_one(client, shop)                                         # sold before the store is connected
    assert (await put(client, shop)).status_code == 200
    kept = await sell_one(client, shop)

    result = await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=uuid.UUID(shop["store_id"]))

    assert result.originals == 1
    assert [e["invoice_id"] for e in await einvoices_of(shop["store_id"])] == [uuid.UUID(kept["id"])]

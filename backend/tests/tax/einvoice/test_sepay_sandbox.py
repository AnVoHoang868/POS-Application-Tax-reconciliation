"""Contract tests against the REAL SePay sandbox (ADR-M11-0002 8.2, S10h will run them nightly). Skipped unless

    SEPAY_SANDBOX_TESTS=1  SEPAY_SANDBOX_CLIENT_ID=...  SEPAY_SANDBOX_CLIENT_SECRET=...

are in the environment (never commit keys; `scripts/run_tests.sh` does not forward them, run pytest directly). Optional:
SEPAY_SANDBOX_BASE_URL (default: the sandbox URL), SEPAY_SANDBOX_ACCOUNT_ID, SEPAY_SANDBOX_TEMPLATE_CODE,
SEPAY_SANDBOX_INVOICE_SERIES. The tests create invoices in the sandbox only.
Flow: token, provider accounts, create -> poll -> Success, the same reference_code again (409 -> lookup), decrease
adjustment, usage, PDF/XML. Answers that the notes call [XÁC MINH] are asserted loosely; a failure here is a finding to
report to SePay, not necessarily a bug."""
from __future__ import annotations

import asyncio
import os
import uuid
from datetime import datetime, timezone

import pytest

from app.modules.tax.einvoice.provider import (
    ProviderAccepted, ProviderAccountBlocked, ProviderContext, ProviderOk, ProviderPending, ProviderTransient,
)
from app.modules.tax.einvoice.secrets import SecretValue, SepayCredentials
from app.modules.tax.einvoice.sepay.client import SepayClient
from app.modules.tax.einvoice.sepay.provider import SepayEinvoiceProvider
from tests.tax.einvoice.test_sepay_provider import adjust_doc, sale_doc

pytestmark = [
    pytest.mark.sepay_sandbox,
    pytest.mark.skipif(os.environ.get("SEPAY_SANDBOX_TESTS") != "1", reason="SEPAY_SANDBOX_TESTS=1 để chạy với sandbox SePay"),
]
STORE = uuid.uuid4()
POLL_SECONDS, POLL_ROUNDS = 5, 24


def _credentials():
    client_id, secret = os.environ.get("SEPAY_SANDBOX_CLIENT_ID"), os.environ.get("SEPAY_SANDBOX_CLIENT_SECRET")
    if not client_id or not secret:
        pytest.skip("thiếu SEPAY_SANDBOX_CLIENT_ID / SEPAY_SANDBOX_CLIENT_SECRET")

    async def load(_store_id):
        return SepayCredentials(client_id, SecretValue(secret))
    return load


@pytest.fixture
async def provider():
    base = os.environ.get("SEPAY_SANDBOX_BASE_URL", "https://einvoice-api-sandbox.sepay.vn")
    assert "sandbox" in base, "bộ test này chỉ được chạy với sandbox"
    instance = SepayEinvoiceProvider(SepayClient(base, _credentials()))
    yield instance
    await instance.aclose()


@pytest.fixture
async def ctx(provider):
    anchor = ProviderContext(STORE, "SEPAY", "0000000000", sent_at=datetime.now(timezone.utc))
    account_id = os.environ.get("SEPAY_SANDBOX_ACCOUNT_ID")
    accounts = await provider.provider_accounts(anchor)
    assert isinstance(accounts, list), accounts
    chosen = next((a for a in accounts if str(a.get("id")) == account_id), None) if account_id else \
        next((a for a in accounts if a.get("active")), None)
    if chosen is None:
        pytest.skip("không có tài khoản nhà cung cấp đang hoạt động trong sandbox")
    template = os.environ.get("SEPAY_SANDBOX_TEMPLATE_CODE", "2")
    series = os.environ.get("SEPAY_SANDBOX_INVOICE_SERIES")
    if not series:
        # Discover the series from the account detail (templates[].invoice_series).
        detail = await provider.provider_account(anchor, str(chosen["id"]))
        templates = detail.get("templates") if isinstance(detail, dict) else None
        if isinstance(detail, dict) and not templates and isinstance(detail.get("data"), dict):
            templates = detail["data"].get("templates")
        match = next((t for t in templates or [] if str(t.get("template_code")) == template), None)
        series = match.get("invoice_series") if match else None
    if not series:
        pytest.skip("không tìm thấy ký hiệu hóa đơn; đặt SEPAY_SANDBOX_INVOICE_SERIES")
    return anchor._replace(provider_account_id=str(chosen["id"]), template_code=template, invoice_series=series)


async def _until_final(provider, ctx, operation, tracking_code):
    for _ in range(POLL_ROUNDS):
        result = await provider.check(ctx._replace(sent_at=datetime.now(timezone.utc)), operation, tracking_code)
        if not isinstance(result, (ProviderPending, ProviderTransient)):
            return result
        await asyncio.sleep(POLL_SECONDS)
    pytest.fail("SePay chưa trả kết quả cuối trong thời gian chờ")


async def test_token_accounts_and_usage(provider, ctx):
    assert isinstance(await provider.provider_account(ctx, ctx.provider_account_id), dict)
    assert isinstance(await provider.business_locations(ctx), (list, ProviderTransient, ProviderAccountBlocked))
    assert isinstance(await provider.usage(ctx), (dict, ProviderTransient, ProviderAccountBlocked))


async def test_create_poll_duplicate_adjust_and_files(provider, ctx):
    reference = str(uuid.uuid4())
    now = ctx._replace(sent_at=datetime.now(timezone.utc))

    accepted = await provider.issue(now, sale_doc(sold_at=now.sent_at.isoformat()), reference)
    assert isinstance(accepted, ProviderAccepted), accepted
    done = await _until_final(provider, ctx, "ISSUE", accepted.tracking_code)
    assert isinstance(done, ProviderOk) and done.provider_ref == reference

    again = await provider.issue(now, sale_doc(sold_at=now.sent_at.isoformat()), reference)       # 409 -> lookup
    assert isinstance(again, ProviderOk) and again.provider_ref == reference
    assert (await provider.lookup(now, str(uuid.uuid4()))) is None

    doc = adjust_doc()
    doc["sold_at"] = now.sent_at.isoformat()
    adjustment = await provider.adjust(now, reference, doc, str(uuid.uuid4()))
    assert isinstance(adjustment, ProviderAccepted), adjustment
    assert not isinstance(await _until_final(provider, ctx, "ADJUST", adjustment.tracking_code), ProviderAccountBlocked)

    for kind in ("pdf", "xml"):
        file = await provider.download(now, accepted.tracking_code, kind)
        assert isinstance(file, ProviderTransient) or file.content            # shape of the file answer is [XÁC MINH]


async def test_two_partial_decrease_adjustments_in_a_row_on_one_invoice(provider, ctx):
    """S10f: Q-S13 on the real sandbox. Two returns of one invoice, each a partial `decrease` with positive amounts: both
    must be accepted, the check path SePay returned must work, and the original must stay readable (it turns `adjusted`)."""
    now = ctx._replace(sent_at=datetime.now(timezone.utc))
    original_ref = str(uuid.uuid4())
    issued = await provider.issue(now, sale_doc(sold_at=now.sent_at.isoformat()), original_ref)
    assert isinstance(issued, ProviderAccepted), issued
    assert isinstance(await _until_final(provider, ctx, "ISSUE", issued.tracking_code), ProviderOk)

    for round_number in (1, 2):
        doc = adjust_doc()
        doc["sold_at"] = now.sent_at.isoformat()
        reference = str(uuid.uuid4())
        accepted = await provider.adjust(now, original_ref, doc, reference)
        assert isinstance(accepted, ProviderAccepted), (round_number, accepted)
        print(f"sandbox adjust #{round_number}: tracking_path={accepted.tracking_path}")        # no secrets in it
        final = await provider.check(ctx._replace(sent_at=now.sent_at), "ADJUST", accepted.tracking_code, accepted.tracking_path)
        if not isinstance(final, (ProviderOk, ProviderPending, ProviderTransient)):
            pytest.fail(f"adjust #{round_number}: {final}")
        if not isinstance(final, ProviderOk):
            final = await _until_final(provider, ctx, "ADJUST", accepted.tracking_code)
        assert isinstance(final, ProviderOk), (round_number, final)
    detail = await provider.invoice(now, original_ref)
    assert isinstance(detail, dict) and detail                         # status after adjustments is reported by the test log
    print(f"sandbox original status after two adjustments: {detail.get('status') or (detail.get('invoice') or {}).get('status')}")


async def test_probe_accounts_checks_a_key_before_it_is_saved(provider, ctx):
    from app.modules.tax.einvoice.provider import AccountSnapshot

    creds = _credentials()
    loaded = await creds(STORE)
    snapshot = await provider.probe_accounts(loaded.client_id, loaded.client_secret.reveal())
    assert isinstance(snapshot, AccountSnapshot), snapshot
    assert any(a.id == ctx.provider_account_id and a.active for a in snapshot.accounts)
    mine = next(a for a in snapshot.accounts if a.id == ctx.provider_account_id)
    assert all(t.template_code and t.invoice_series for t in mine.templates)       # verified 2026-11-20: mau 1 and 2, C26TSE
    assert snapshot.quota_remaining is None or isinstance(snapshot.quota_remaining, int)
    bad = await provider.probe_accounts(loaded.client_id, "khong-phai-khoa-that")
    assert isinstance(bad, ProviderAccountBlocked) and bad.reason == "INVALID_CREDENTIALS"


async def test_end_to_end_store_key_sale_drain_poll_issued(client, shop, session_factory, use_provider):
    """S10e, the whole path on the real sandbox: a store saves the key (PUT credentials), a sale is made, the scanner queues it,
    the worker sends it and polls until SePay answers. Needs the database of the test run (like every API test), so run it
    with pytest directly with the three SEPAY_SANDBOX_* variables set. The key is read from the environment only."""
    from app.modules.tax.einvoice.scanner import scan_once
    from app.modules.tax.einvoice.secrets import credentials_loader
    from app.modules.tax.einvoice.worker import drain_outbox_once
    from tests.helpers import db_execute
    from tests.tax.einvoice.einvoice_helpers import einvoice_columns, outbox_polling_columns, sell_one, utcnow

    client_id, secret = os.environ.get("SEPAY_SANDBOX_CLIENT_ID"), os.environ.get("SEPAY_SANDBOX_CLIENT_SECRET")
    if not client_id or not secret:
        pytest.skip("thiếu SEPAY_SANDBOX_CLIENT_ID / SEPAY_SANDBOX_CLIENT_SECRET")
    base = os.environ.get("SEPAY_SANDBOX_BASE_URL", "https://einvoice-api-sandbox.sepay.vn")
    assert "sandbox" in base, "bộ test này chỉ được chạy với sandbox"
    sandbox_provider = SepayEinvoiceProvider(SepayClient(base, credentials_loader(session_factory)))
    use_provider(sandbox_provider)
    try:
        put = await client.put("/api/v1/tax/einvoices/registration/credentials", headers=shop["admin"],
                               json={"client_id": client_id, "client_secret": secret})
        assert put.status_code == 200, put.status_code
        if put.json()["setup_status"] != "READY":
            pytest.skip(f"tài khoản sandbox chưa sẵn sàng phát hành: {put.json()['setup_status']}")
        await sell_one(client, shop)
        store = uuid.UUID(shop["store_id"])
        await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=store)

        for _ in range(POLL_ROUNDS):
            await drain_outbox_once(session_factory, sandbox_provider, now=utcnow(), batch_size=50, store_id=store,
                                    fast_checks=2)
            (einvoice,) = await einvoice_columns(shop["store_id"])
            if einvoice["status"] != "PENDING":
                break
            await asyncio.sleep(POLL_SECONDS)

        (einvoice,), (row,) = await einvoice_columns(shop["store_id"]), await outbox_polling_columns(shop["store_id"])
        assert einvoice["status"] == "ISSUED", (einvoice["status"], einvoice["error_code"], row["state"])
        assert einvoice["provider_ref"] == str(row["id"]) and einvoice["tracking_code"] and einvoice["provider_total_amount"] == 100_000
        assert row["state"] == "DONE"
        path = (await db_execute("SELECT tracking_path FROM einvoice_outbox WHERE store_id = :s", s=shop["store_id"]))[0][0]
        assert path is None or path.startswith("/v1/")                           # the check path SePay gave, host stripped
    finally:
        await sandbox_provider.aclose()

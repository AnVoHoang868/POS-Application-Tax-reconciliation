"""S10h (ADR-M11-0002 O-05, O-07, runbook): platform-admin CLI. Real PostgreSQL, no provider. Time is passed in."""
from __future__ import annotations

import asyncio
import uuid
from datetime import timedelta

import pytest
from sqlalchemy import text

from app.db.models.einvoice import EinvoiceProviderConfig
from app.db.models.store import Store
from app.modules.tax.einvoice import admin_cli, secrets
from app.modules.tax.einvoice.admin_cli import AdminError, list_unknown, release_tax_code, rotate_keys
from app.modules.tax.einvoice.scanner import scan_once
from tests.helpers import db_execute
from tests.tax.einvoice.einvoice_helpers import register_sepay, sell_one, utcnow
from tests.tax.einvoice.test_einvoice_secrets import ring

OPERATOR, REASON = "Nguyen Van A", "Hộ cũ bán lại cửa hàng, đã xác nhận với chủ mới"


async def registered_store(client, shop, session_factory, *, outbox: bool = False) -> dict:
    """A store registered with SePay (tax code, account, template, series). `outbox=True` also leaves one queued row."""
    await register_sepay(shop["store_id"])
    if outbox:
        await sell_one(client, shop)
        await scan_once(session_factory, now=utcnow(), batch_size=50, store_id=uuid.UUID(shop["store_id"]))
    return shop


async def config_row(store_id) -> dict:
    row = (await db_execute(
        "SELECT registration_status, registered_at, registered_tax_code, registration_ref, issuing_since, "
        "provider_account_id, template_code, invoice_series, suspended_reason, suspended_at, config_json "
        "FROM einvoice_provider_configs WHERE store_id = :s", s=store_id))[0]
    return dict(zip(("status", "registered_at", "tax_code", "ref", "issuing_since", "account", "template", "series",
                     "suspended_reason", "suspended_at", "config_json"), row))


async def audit_rows(action: str) -> list[tuple]:
    return await db_execute("SELECT store_id, user_id, changes_summary, before_data, after_data FROM audit_logs "
                            "WHERE action_type = :a ORDER BY id", a=action)


async def release(session_factory, shop, **overrides):
    args = dict(store_id=uuid.UUID(shop["store_id"]), tax_code=shop["tax_code"], operator=OPERATOR, reason=REASON, apply=True)
    args.update(overrides)
    return await release_tax_code(session_factory, **args)


# --- release-tax-code ------------------------------------------------------------------------------------------------

async def test_dry_run_changes_nothing_and_writes_no_audit(client, shop, session_factory):
    await registered_store(client, shop, session_factory)
    before = await config_row(shop["store_id"])
    audits = len(await audit_rows(admin_cli.RELEASE_ACTION))

    plan = await release(session_factory, shop, apply=False)

    assert plan.applied is False and plan.released_provider_account is True
    assert await config_row(shop["store_id"]) == before
    assert len(await audit_rows(admin_cli.RELEASE_ACTION)) == audits


async def test_apply_frees_the_tax_code_for_another_store_and_audits(client, shop, session_factory):
    await registered_store(client, shop, session_factory)
    await db_execute("UPDATE einvoice_provider_configs SET suspended_reason = 'BILLING_UNPAID', suspended_at = now(), "
                     "config_json = '{\"pending_reason\": \"X\", \"keep\": 1}'::jsonb WHERE store_id = :s", s=shop["store_id"])

    plan = await release(session_factory, shop)

    assert plan.applied is True
    row = await config_row(shop["store_id"])
    assert row["status"] == "NONE" and row["registered_at"] is None and row["tax_code"] is None
    assert row["issuing_since"] is None and row["account"] is None and row["template"] is None and row["series"] is None
    assert row["suspended_reason"] is None and row["suspended_at"] is None and row["ref"] is None
    assert row["config_json"] == {"keep": 1}
    (audit_row,) = [r for r in await audit_rows(admin_cli.RELEASE_ACTION) if str(r[0]) == shop["store_id"]]
    assert audit_row[1] is None and OPERATOR in audit_row[2] and REASON in audit_row[2]
    assert shop["tax_code"] not in str(audit_row)                       # only the masked form is recorded
    assert admin_cli.mask_tax_code(shop["tax_code"]) in audit_row[2]


async def test_after_release_another_store_can_register_the_same_tax_code(client, shop, session_factory):
    other = await _second_shop(client)
    await registered_store(client, shop, session_factory)
    await db_execute("UPDATE stores SET tax_code = :t WHERE id = :s", t=shop["tax_code"], s=other["store_id"])
    with pytest.raises(Exception, match="uq_einvoice_provider_configs_tax_code"):
        await register_sepay(other["store_id"])                          # the unique index guards the tax code

    await release(session_factory, shop)
    await register_sepay(other["store_id"])

    assert (await config_row(other["store_id"]))["tax_code"] == shop["tax_code"]


async def _second_shop(client) -> dict:
    from tests.tax.einvoice.einvoice_helpers import shop_with_tax_code
    return await shop_with_tax_code(client)


@pytest.mark.parametrize("override,code", [
    ({"tax_code": "0000000000"}, "TAX_CODE_MISMATCH"),
    ({"operator": "  "}, "OPERATOR_REQUIRED"),
    ({"reason": "ngắn"}, "REASON_REQUIRED"),
    ({"store_id": uuid.uuid4()}, "STORE_NOT_FOUND"),
])
async def test_refused_input_changes_nothing(client, shop, session_factory, override, code):
    await registered_store(client, shop, session_factory)
    before = await config_row(shop["store_id"])
    audits = len(await audit_rows(admin_cli.RELEASE_ACTION))

    with pytest.raises(AdminError) as refused:
        await release(session_factory, shop, **override)

    assert refused.value.code == code
    assert await config_row(shop["store_id"]) == before
    assert len(await audit_rows(admin_cli.RELEASE_ACTION)) == audits


async def test_refused_while_credentials_are_saved(client, shop, session_factory):
    await registered_store(client, shop, session_factory)
    async with session_factory() as db:
        await secrets.save_credentials(db, uuid.UUID(shop["store_id"]), "client-1234", "secret-value", keyring=ring())
        await db.commit()

    with pytest.raises(AdminError) as refused:
        await release(session_factory, shop)

    assert refused.value.code == "CREDENTIALS_PRESENT"
    assert (await config_row(shop["store_id"]))["tax_code"] == shop["tax_code"]


async def test_refused_with_live_outbox_then_allowed_when_done(client, shop, session_factory):
    await registered_store(client, shop, session_factory, outbox=True)
    (state,) = (await db_execute("SELECT state FROM einvoice_outbox WHERE store_id = :s", s=shop["store_id"]))[0]
    assert state == "PENDING"

    with pytest.raises(AdminError) as refused:
        await release(session_factory, shop)
    assert refused.value.code == "LIVE_OUTBOX"

    await db_execute("UPDATE einvoice_outbox SET state = 'DEAD' WHERE store_id = :s", s=shop["store_id"])
    await release(session_factory, shop)
    assert (await config_row(shop["store_id"]))["tax_code"] is None


async def test_refused_with_unknown_outbox(client, shop, session_factory):
    await registered_store(client, shop, session_factory, outbox=True)
    await db_execute("UPDATE einvoice_outbox SET state = 'UNKNOWN', unknown_since = now() WHERE store_id = :s", s=shop["store_id"])

    with pytest.raises(AdminError) as refused:
        await release(session_factory, shop)

    assert refused.value.code == "UNKNOWN_OUTBOX"


async def test_store_without_a_tax_code_cannot_be_released(client, shop, session_factory):
    await registered_store(client, shop, session_factory)
    await release(session_factory, shop)

    with pytest.raises(AdminError) as refused:
        await release(session_factory, shop)

    assert refused.value.code == "NO_TAX_CODE"


# --- rotate-keys -----------------------------------------------------------------------------------------------------

async def _store_with_key(session_factory, keyring) -> uuid.UUID:
    async with session_factory() as db:
        store = Store(name="Cửa hàng xoay khóa", tax_code=f"03{uuid.uuid4().int % 10**8:08d}")
        db.add(store)
        await db.flush()
        db.add(EinvoiceProviderConfig(store_id=store.id, provider_code="SEPAY"))
        await db.flush()
        await secrets.save_credentials(db, store.id, "client-0001", "super-secret-value", keyring=keyring)
        await db.commit()
        return store.id


async def test_rotate_keys_runs_in_batches_until_zero_and_audits(session_factory):
    await db_execute("DELETE FROM einvoice_provider_secrets")             # rows left by other tests would be rotated too
    old, new = ring("k1", 1), ring("k2", 2, k1=1)
    stores = [await _store_with_key(session_factory, old) for _ in range(3)]
    audits = len(await audit_rows(admin_cli.ROTATE_ACTION))

    done = await rotate_keys(session_factory, batch=2, keyring=new)

    assert done == 3
    assert await rotate_keys(session_factory, batch=2, keyring=new) == 0     # nothing left: the old key can go
    only_new = ring("k2", 2)
    async with session_factory() as db:
        for store_id in stores:
            credentials = await secrets.load_credentials(db, store_id, only_new)
            assert credentials.client_secret.reveal() == "super-secret-value"
        assert (await secrets.audit_keys(db, only_new)).not_current == 0
    rows = await audit_rows(admin_cli.ROTATE_ACTION)
    assert len(rows) == audits + 1 and "super-secret-value" not in str(rows[-1])


async def test_rotate_keys_without_the_old_key_fails_and_changes_nothing(session_factory):
    await db_execute("DELETE FROM einvoice_provider_secrets")
    store = await _store_with_key(session_factory, ring("k1", 1))

    with pytest.raises(secrets.SecretError):
        await rotate_keys(session_factory, batch=10, keyring=ring("k2", 2))   # k1 was not kept in KEYS_OLD

    async with session_factory() as db:
        row = await db.scalar(text("SELECT key_id FROM einvoice_provider_secrets WHERE store_id = :s"), {"s": store})
    assert row == "k1"


# --- list-unknown ----------------------------------------------------------------------------------------------------

async def test_list_unknown_is_read_only_and_quotes_the_reference_code(client, shop, session_factory):
    await registered_store(client, shop, session_factory, outbox=True)
    since = utcnow() - timedelta(hours=5)
    await db_execute("UPDATE einvoice_outbox SET state = 'UNKNOWN', unknown_since = :t, tracking_code = 'TRK-1' "
                     "WHERE store_id = :s", t=since, s=shop["store_id"])
    (outbox_id,) = (await db_execute("SELECT id FROM einvoice_outbox WHERE store_id = :s", s=shop["store_id"]))[0]

    rows = [r for r in await list_unknown(session_factory, utcnow()) if str(r.store_id) == shop["store_id"]]

    (row,) = rows
    assert row.outbox_id == outbox_id and row.tracking_code == "TRK-1" and 4.9 <= row.age_hours <= 5.2
    (state,) = (await db_execute("SELECT state FROM einvoice_outbox WHERE id = :i", i=outbox_id))[0]
    assert state == "UNKNOWN"


# --- command line ----------------------------------------------------------------------------------------------------

def test_parser_requires_every_release_argument():
    parser = admin_cli._parser()
    with pytest.raises(SystemExit):
        parser.parse_args(["release-tax-code", "--store-id", str(uuid.uuid4())])
    args = parser.parse_args(["release-tax-code", "--store-id", str(uuid.uuid4()), "--tax-code", "0312345678",
                              "--operator", "A", "--reason", "một lý do dài đủ"])
    assert args.apply is False                                                # dry run by default


async def test_main_prints_a_dry_run_and_reports_refusals(client, shop, session_factory, capsys):
    await registered_store(client, shop, session_factory)
    base = ["release-tax-code", "--store-id", shop["store_id"], "--operator", OPERATOR, "--reason", REASON]

    code = await asyncio.to_thread(admin_cli.main, base + ["--tax-code", shop["tax_code"]])
    out = capsys.readouterr()
    assert code == 0 and "CHẠY THỬ" in out.out and shop["tax_code"] not in out.out

    code = await asyncio.to_thread(admin_cli.main, base + ["--tax-code", "0000000000"])
    err = capsys.readouterr().err
    assert code == 1 and "TAX_CODE_MISMATCH" in err
    assert (await config_row(shop["store_id"]))["tax_code"] == shop["tax_code"]


async def test_delete_credentials_flag_removes_the_keys_in_the_same_transaction_and_audits(client, shop, session_factory):
    await registered_store(client, shop, session_factory)
    async with session_factory() as db:
        await secrets.save_credentials(db, uuid.UUID(shop["store_id"]), "client-1234", "secret-value", keyring=ring())
        await db.commit()

    dry = await release(session_factory, shop, apply=False, delete_credentials=True)
    assert dry.deleted_credentials is True
    assert await db_execute("SELECT 1 FROM einvoice_provider_secrets WHERE store_id = :s", s=shop["store_id"])

    await release(session_factory, shop, delete_credentials=True)

    assert not await db_execute("SELECT 1 FROM einvoice_provider_secrets WHERE store_id = :s", s=shop["store_id"])
    assert (await config_row(shop["store_id"]))["tax_code"] is None
    (audit_row,) = [r for r in await audit_rows(admin_cli.RELEASE_ACTION) if str(r[0]) == shop["store_id"]]
    assert "xóa khóa SePay" in audit_row[2] and "secret-value" not in str(audit_row)


async def test_delete_credentials_flag_does_not_bypass_the_outbox_guard(client, shop, session_factory):
    await registered_store(client, shop, session_factory, outbox=True)
    async with session_factory() as db:
        await secrets.save_credentials(db, uuid.UUID(shop["store_id"]), "client-1234", "secret-value", keyring=ring())
        await db.commit()

    with pytest.raises(AdminError) as refused:
        await release(session_factory, shop, delete_credentials=True)

    assert refused.value.code == "LIVE_OUTBOX"
    assert await db_execute("SELECT 1 FROM einvoice_provider_secrets WHERE store_id = :s", s=shop["store_id"])

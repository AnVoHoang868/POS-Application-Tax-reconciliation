"""Review round 2 for the declarations (S5): `submitted` rules, repeated finalize, `source_changed` when the answer is
unknown, expenses read once, missing rule set, the neutral period lock, and the e-invoice digest of `inputs_hash`."""
import ast
import uuid
from datetime import datetime, timedelta
from pathlib import Path

import pytest

import app.modules.tax.service.declaration_calc as calc
import app.modules.tax.service.declaration_queries as queries
from app.core.errors import AppError
from app.modules.tax.collector import collect_source_digests
from tests.helpers import db_execute
from tests.tax.declaration_api_helpers import (
    DECL, JAN_10, PERCENT, PROFIT, clock, create, draft_and_finalize, finalize, freeze_clock, preview, put_profile,
    quarter, seed_case_b, seed_case_d, body,
)
from tests.tax.source_helpers import add_einvoice, make_product, sell_at, shop_with_cash, vn

__all__ = ["clock"]


async def _final_quarter(client, quarter_no: int = 1):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await seed_case_b(client, shop)
    final = await draft_and_finalize(client, shop, quarter(quarter_no))
    return shop, final


def _submit(client, shop, declaration_id, submitted_at, ref="TN-001"):
    return client.post(f"{DECL}/{declaration_id}/submitted", headers=shop["admin"],
                       json={"submitted_at": submitted_at, "submission_ref": ref})


# ------------------------------------------------------------------------------------------------ submitted

async def test_submitted_before_finalized_at_is_400_and_at_or_after_is_accepted(client):
    shop, final = await _final_quarter(client)
    finalized_at = datetime.fromisoformat(final["finalized_at"])

    early = await _submit(client, shop, final["id"], (finalized_at - timedelta(seconds=1)).isoformat())
    exact = await _submit(client, shop, final["id"], finalized_at.isoformat())

    assert early.status_code == 400 and early.json()["code"] == "VALIDATION_FAILED"
    assert early.json()["details"]["fields"][0]["field"] == "submitted_at"
    assert exact.status_code == 200 and exact.json()["status"] == "SUBMITTED"


async def test_submitted_only_for_the_latest_amendment_of_the_period(client):
    shop, final = await _final_quarter(client)
    amended = await client.post(f"{DECL}/{final['id']}/amend", headers=shop["admin"])
    assert amended.status_code == 201
    seen = (await preview(client, shop["admin"], quarter(1))).json()
    second = await finalize(client, shop["admin"], amended.json()["id"], seen["inputs_hash"])
    assert second.status_code == 200
    later = datetime.fromisoformat(second.json()["finalized_at"]).isoformat()

    old = await _submit(client, shop, final["id"], later)
    new = await _submit(client, shop, amended.json()["id"], later)

    assert old.status_code == 409 and old.json()["code"] == "TAX_NOT_LATEST_AMENDMENT"
    assert new.status_code == 200 and new.json()["amendment_no"] == 1
    assert (await client.get(f"{DECL}/{final['id']}", headers=shop["admin"])).json()["status"] == "FINALIZED"


async def test_submitted_replay_still_works_after_a_newer_amendment_exists(client):
    shop, final = await _final_quarter(client)
    at = datetime.fromisoformat(final["finalized_at"]).isoformat()
    assert (await _submit(client, shop, final["id"], at)).status_code == 200
    assert (await client.post(f"{DECL}/{final['id']}/amend", headers=shop["admin"])).status_code == 201

    replay = await _submit(client, shop, final["id"], at)

    assert replay.status_code == 200 and replay.json()["status"] == "SUBMITTED"


async def test_submitted_with_a_naive_time_is_400(client):
    shop, final = await _final_quarter(client)

    res = await _submit(client, shop, final["id"], "2026-12-16T03:00:00")

    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"


# ------------------------------------------------------------------------------------------------ finalize replay

async def test_finalize_again_on_a_submitted_declaration_replays_with_the_same_hash_and_refuses_another(client):
    shop, final = await _final_quarter(client)
    at = datetime.fromisoformat(final["finalized_at"]).isoformat()
    assert (await _submit(client, shop, final["id"], at)).status_code == 200

    same = await finalize(client, shop["admin"], final["id"], final["inputs_hash"])
    other = await finalize(client, shop["admin"], final["id"], "f" * 64)

    assert same.status_code == 200 and same.json()["status"] == "SUBMITTED"
    assert other.status_code == 409 and other.json()["code"] == "TAX_DECLARATION_FINALIZED"
    audits = await db_execute("SELECT count(*) FROM audit_logs WHERE store_id = :s AND action_type = "
                              "'DECLARATION_FINALIZE'", s=shop["store_id"])
    assert audits[0][0] == 1


# ------------------------------------------------------------------------------------------------ source_changed

async def test_source_changed_is_unknown_not_a_500_when_the_recompute_fails_for_another_reason(client, monkeypatch):
    shop, final = await _final_quarter(client)

    async def broken(*_args, **_kwargs):
        raise AppError("TAX_RULE_SET_NOT_FOUND", "Không có bộ luật", 404)

    monkeypatch.setattr(queries, "evaluate", broken)

    res = await client.get(f"{DECL}/{final['id']}", headers=shop["admin"])

    assert res.status_code == 200 and res.json()["source_changed"] is None
    assert all(w["code"] != "SOURCE_CHANGED_AFTER_FINALIZE" for w in res.json()["warnings"])


async def test_source_changed_still_true_when_the_form_no_longer_applies(client, monkeypatch):
    shop, final = await _final_quarter(client)

    async def not_applicable(*_args, **_kwargs):
        raise AppError("TAX_DECLARATION_NOT_APPLICABLE", "x", 422)

    monkeypatch.setattr(queries, "evaluate", not_applicable)

    res = await client.get(f"{DECL}/{final['id']}", headers=shop["admin"])

    assert res.json()["source_changed"] is True
    assert any(w["code"] == "SOURCE_CHANGED_AFTER_FINALIZE" for w in res.json()["warnings"])


# ------------------------------------------------------------------------------------------------ expenses read once

@pytest.fixture
def expense_reads(monkeypatch):
    import app.modules.tax.collector.settlement as settlement_module
    import app.modules.tax.service.warnings as warnings_module
    calls = []
    for module in (settlement_module, warnings_module):
        original = module.collect_expense_groups

        async def counting(*args, _original=original, **kwargs):
            calls.append(1)
            return await _original(*args, **kwargs)

        monkeypatch.setattr(module, "collect_expense_groups", counting)
    return calls


async def test_a_quarter_declaration_does_not_read_expenses(client, expense_reads):
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PERCENT)
    await seed_case_b(client, shop)

    res = await preview(client, shop["admin"], quarter(1))

    assert res.status_code == 200 and expense_reads == []


async def test_the_annual_settlement_reads_expenses_exactly_once(client, expense_reads, monkeypatch):
    freeze_clock(monkeypatch, JAN_10)
    shop = await shop_with_cash(client)
    await put_profile(client, shop, PROFIT)
    await seed_case_d(client, shop)

    res = await preview(client, shop["admin"], body("ANNUAL_SETTLEMENT", 0, pit_provisional_paid=0))

    assert res.status_code == 200 and len(expense_reads) == 1


# ------------------------------------------------------------------------------------------------ rule set missing

async def test_a_missing_rule_set_row_is_a_server_error_with_its_own_code():
    class NoRows:
        async def scalar(self, *_args, **_kwargs):
            return None

    with pytest.raises(AppError) as err:
        await calc._rule_set_id(NoRows(), "HKD_2026_V1")

    assert err.value.code == "TAX_RULE_SET_MISSING" and err.value.status_code == 500


# ------------------------------------------------------------------------------------------------ neutral period lock

APP = Path(__file__).resolve().parents[2] / "app"


def _imports(path: Path) -> set[str]:
    found = set()
    for node in ast.walk(ast.parse(path.read_text(encoding="utf-8"))):
        if isinstance(node, ast.Import):
            found.update(alias.name for alias in node.names)
        elif isinstance(node, ast.ImportFrom) and node.module:
            found.add(node.module)
    return found


def test_expenses_module_never_imports_the_tax_module():
    offenders = {str(path.relative_to(APP)): sorted(m for m in _imports(path) if m.startswith("app.modules.tax"))
                 for path in (APP / "modules" / "expenses").rglob("*.py")}
    assert {k: v for k, v in offenders.items() if v} == {}


def test_both_modules_use_the_neutral_period_lock_with_no_lazy_import():
    expenses = (APP / "modules" / "expenses" / "service.py").read_text(encoding="utf-8")
    tax_lock = (APP / "modules" / "tax" / "service" / "period_lock.py").read_text(encoding="utf-8")

    assert "from app.services.tax_period_lock import ensure_quarter_open" in expenses
    assert "app.services.tax_period_lock" in tax_lock
    neutral = _imports(APP / "services" / "tax_period_lock.py")
    assert {m for m in neutral if m.startswith("app.modules")} == set()


# ------------------------------------------------------------------------------------------------ e-invoice digest

async def _digest(db_session, shop):
    digests = await collect_source_digests(db_session, uuid.UUID(shop["store_id"]), 2026, 4, with_expenses=False,
                                           with_einvoices=True)
    await db_session.rollback()
    return digests["einvoices"]


async def _issue(einvoice_id: str) -> None:
    await db_execute("UPDATE invoice_einvoices SET status = 'ISSUED', issued_at = now(), "
                     "provider_ref = 'MOCK-' || replace(id::text, '-', ''), tax_authority_code = 'C' WHERE id = :i",
                     i=einvoice_id)


async def test_digest_ignores_status_changes_of_an_invoice_without_the_vat_note(client, db_session):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="5")
    invoice = await sell_at(client, shop, product, vn(11, 11))
    einvoice_id = await add_einvoice(shop, invoice, status="PENDING", noted=False)
    before = await _digest(db_session, shop)

    await db_execute("UPDATE invoice_einvoices SET status = 'FAILED', error_code = 'X' WHERE id = :i", i=einvoice_id)
    failed = await _digest(db_session, shop)
    await _issue(einvoice_id)
    issued = await _digest(db_session, shop)

    assert before == failed == issued


async def test_digest_changes_when_a_noted_invoice_becomes_issued(client, db_session):
    shop = await shop_with_cash(client)
    product = await make_product(client, shop["admin"], price=100_000, stock="5")
    invoice = await sell_at(client, shop, product, vn(11, 11))
    einvoice_id = await add_einvoice(shop, invoice, status="PENDING", noted=True)
    pending = await _digest(db_session, shop)

    await _issue(einvoice_id)

    assert await _digest(db_session, shop) != pending


def test_the_neutral_lock_keeps_the_engine_constant():
    from app.modules.tax.engine.codes import PeriodType
    from app.services import tax_period_lock

    assert tax_period_lock.QUARTER == PeriodType.QUARTER.value


@pytest.mark.parametrize("module", ["app.modules.expenses.service", "app.services.tax_period_lock",
                                    "app.modules.tax", "app.modules.tax.service.document"])
def test_each_module_imports_first_without_a_cycle(module):
    """The neutral lock exists to remove the import cycle: any of them must import in a fresh interpreter."""
    import subprocess
    import sys
    done = subprocess.run([sys.executable, "-c", f"import {module}"], cwd=APP.parent, capture_output=True, text=True)

    assert done.returncode == 0, done.stderr[-600:]


# Legacy PROFIT_BASED coverage: the method is off by default (spec 16 point 51), these tests need it on.
import pytest as _pytest  # noqa: E402

pytestmark = _pytest.mark.usefixtures("profit_method_on")

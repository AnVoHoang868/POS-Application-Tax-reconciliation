"""M10 round C code-review items: W-8 (linear row/id map), W-9 (no dead code, no unused import), W-1 (shared enums),
W-2 (ResultCounts.from_counter), N-5 (one source-code normaliser), R2-03 (SQL parameters never in an error text)."""
from __future__ import annotations

import ast
import pathlib
import time
import uuid
from collections import Counter

import pytest
from sqlalchemy import text
from sqlalchemy.exc import DBAPIError

from app.db import enum as db_enum
from app.db import session as db_session_module
from app.modules.reconciliation import importer, manual, matching, queries, rules, schemas, settle
from app.modules.reconciliation.schemas import ResultCounts
from app.modules.reconciliation.statement import values
from app.modules.reconciliation.statement.profiles import base as profile_base

from m10_b2b_helpers import import_rows, manual_body, mb_row, post_manual

MODULE_DIR = pathlib.Path(importer.__file__).parent


# ------------------------------------------------------------------ W-8
class _Row:
    def __init__(self, n: int, counter: list):
        self._source = f"SRC{n}"
        self.row_number = n
        self._counter = counter

    @property
    def source_transaction_id(self) -> str:
        self._counter.append(1)
        return self._source


def test_id_of_row_is_linear_and_correct_for_5000_rows():
    accesses: list = []
    fresh = [_Row(i, accesses) for i in range(1, 5001)]
    inserted = {uuid.uuid4(): f"SRC{i}" for i in range(5000, 0, -1)}        # any order
    started = time.perf_counter()
    mapping = importer._id_of_row(fresh, inserted)
    elapsed = time.perf_counter() - started
    assert len(mapping) == 5000 and len(accesses) == 5000                  # one pass over the rows, no n x n scan
    assert elapsed < 1.0                                                   # n x n would be ~25 million accesses
    by_source = {txn: src for txn, src in inserted.items()}
    assert all(f"SRC{row}" == by_source[txn] for row, txn in mapping.items())


def test_id_of_row_ignores_rows_that_lost_the_conflict():
    fresh = [_Row(1, []), _Row(2, [])]
    won = uuid.uuid4()
    assert importer._id_of_row(fresh, {won: "SRC2"}) == {2: won}


# ------------------------------------------------------------------ W-9
def _unused_imports(path: pathlib.Path) -> list[str]:
    source = path.read_text(encoding="utf-8")
    tree = ast.parse(source)
    imported: dict[str, int] = {}
    for node in ast.walk(tree):
        if isinstance(node, ast.Import):
            for alias in node.names:
                imported[(alias.asname or alias.name).split(".")[0]] = node.lineno
        elif isinstance(node, ast.ImportFrom) and node.module != "__future__":
            for alias in node.names:
                imported[alias.asname or alias.name] = node.lineno
    used = {n.id for n in ast.walk(tree) if isinstance(n, ast.Name)}
    return [name for name in imported if name not in used]


@pytest.mark.parametrize("name", ["importer", "resolution", "settle", "rematch", "manual", "queries", "matching",
                                  "rules", "upload_limit", "txn_guard"])
def test_no_unused_import(name):
    assert _unused_imports(MODULE_DIR / f"{name}.py") == []


def test_dead_code_is_gone():
    for dead in ("_sqlstate", "_match_on_snapshots"):
        assert not hasattr(importer, dead)
    for dead in ("_decide_and_lock", "_confirm_all"):
        assert not hasattr(importer.StatementImportService, dead)
    assert not hasattr(settle, "with_key")
    assert not hasattr(schemas, "ExpectedResults") and not hasattr(schemas, "DashboardCountsByResult")


# ------------------------------------------------------------------ W-1 / W-2
def test_the_module_uses_the_shared_enums():
    assert matching.MatchResult is db_enum.ReconciliationResult and matching.Reason is db_enum.DiscrepancyReason
    assert rules.Action is db_enum.ResolutionAction and profile_base.TxnType is db_enum.BankTxnType
    assert schemas.ResolveRequest.model_fields["action"].annotation is db_enum.ResolutionAction
    assert set(queries.SETTLING) == {"MATCHED", "OVERPAID", "MANUAL_CONFIRMED"}
    assert set(queries.RESULTS) == {r.value for r in db_enum.ReconciliationResult}


def test_json_values_of_the_enums_did_not_change():
    assert sorted(a.value for a in db_enum.ResolutionAction) == sorted(
        ["MATCH_TO_PAYMENT", "REFUND_CUSTOMER", "RECORD_OTHER_INCOME", "COLLECT_REMAINDER", "IGNORE"])
    assert sorted(r.value for r in db_enum.ReconciliationResult) == sorted(
        ["MATCHED", "UNDERPAID", "OVERPAID", "UNMATCHED", "DUPLICATE", "MANUAL_CONFIRMED"])
    assert [t.value for t in db_enum.BankTxnType] == ["CREDIT", "DEBIT"]


def test_result_counts_from_counter():
    counts = ResultCounts.from_counter(Counter({db_enum.ReconciliationResult.MATCHED: 2, "UNMATCHED": 3,
                                                "matched": 1, "DUPLICATE": 9, "MANUAL_CONFIRMED": 4}))
    assert counts.model_dump() == {"matched": 3, "manual_confirmed": 4, "underpaid": 0, "overpaid": 0, "unmatched": 3}
    assert ResultCounts.from_counter({}).model_dump() == {k: 0 for k in ResultCounts.model_fields}


# ------------------------------------------------------------------ N-5
class TestSourceCode:
    def test_normalizer(self):
        norm = values.normalize_source_code
        assert norm("FT 123\t45") == "FT12345" and norm("  FT1 \n2 ") == "FT12"
        assert norm("FT​123") == "FT123" and norm("FT\x0012") == "FT12"      # format / control characters
        assert norm(None) == "" and norm("   ") == ""

    def test_manual_uses_the_same_function(self):
        body = type("B", (), {"source_transaction_id": "FT​ 123\t4"})()
        assert manual.source_code_of(body) == "FT1234"
        assert manual.source_code_of(type("B", (), {"source_transaction_id": None})()) is None

    async def test_the_same_code_typed_by_hand_is_a_duplicate_of_a_statement_row(self, client, rs):
        res = await import_rows(client, rs, [mb_row(50_000, "khong co ma", ref="FT987654")])
        assert res.status_code == 200, res.text
        for typed in ("FT 98 7654", "FT\t987654", "FT​987654"):
            dup = await post_manual(client, rs, manual_body(rs, amount=50_000, desc="khong co ma",
                                                            source_transaction_id=typed))
            assert dup.status_code == 409, (typed, dup.text)
            assert dup.json()["code"] == "DUPLICATE_REQUEST" and dup.json()["details"]["reason"] == "SOURCE_ID_EXISTS"

    async def test_a_statement_row_with_the_same_code_as_a_manual_one_is_a_duplicate_row(self, client, rs):
        ok = await post_manual(client, rs, manual_body(rs, amount=50_000, desc="khong co ma",
                                                       source_transaction_id="FT\t5551 234"))
        assert ok.status_code == 201, ok.text
        assert ok.json()["source_transaction_id"] == "FT5551234"
        res = await import_rows(client, rs, [mb_row(50_000, "khong co ma", ref="FT5551234")])
        assert res.status_code == 200 and res.json()["duplicate_rows"] == 1 and res.json()["new_rows"] == 0


# ------------------------------------------------------------------ R2-03
class TestEngineLogging:
    def test_parameters_are_hidden_and_echo_is_opt_in(self, monkeypatch):
        assert db_session_module.engine.sync_engine.hide_parameters is True
        monkeypatch.delenv("SQL_ECHO", raising=False)
        assert db_session_module.sql_echo_enabled() is False
        monkeypatch.setattr(db_session_module.settings, "ENVIRONMENT", "development")
        assert db_session_module.sql_echo_enabled() is False                  # not tied to ENVIRONMENT
        monkeypatch.setenv("SQL_ECHO", "1")
        assert db_session_module.sql_echo_enabled() is True
        monkeypatch.setenv("SQL_ECHO", "0")
        assert db_session_module.sql_echo_enabled() is False

    async def test_a_database_error_text_holds_no_bound_value(self):
        secret = "NGUYEN-VAN-KIEM-THU-0123456789"
        async with db_session_module.AsyncSessionLocal() as db:
            with pytest.raises(DBAPIError) as exc:
                await db.execute(text("SELECT :s AS note, 1 / CAST(:z AS int)"), {"s": secret, "z": 0})
            await db.rollback()
        assert secret not in str(exc.value) and secret not in repr(exc.value)
        await db_session_module.engine.dispose()

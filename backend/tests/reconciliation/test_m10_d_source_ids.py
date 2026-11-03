"""M10 round D, R3-09: a bank / typed code may not start with a prefix the system generates (`H:`, `MANUAL-`)."""
from __future__ import annotations

import pytest

from app.modules.reconciliation.statement import dedup
from app.modules.reconciliation.statement.analysis import analyze
from app.modules.reconciliation.statement.issues import RowIssue
from app.modules.reconciliation.statement.values import is_reserved_source_code

from m10_b2b_helpers import import_rows, manual_body, mb_row, post_manual
from statement_builders import FAKE_ACCOUNT_MB, Txn, mb_grid, to_xlsx


class TestReservedPrefix:
    @pytest.mark.parametrize("code", ["H:abc", "h:abc", "H:", "MANUAL-1", "manual-1", "MANUAL-"])
    def test_reserved(self, code):
        assert is_reserved_source_code(code) is True

    @pytest.mark.parametrize("code", [None, "", "FT123", "XH:1", "HX:1", "MAN-1", "MANUAL1", "H1:2"])
    def test_not_reserved(self, code):
        assert is_reserved_source_code(code) is False


class TestStatementRows:
    def test_a_reference_that_looks_like_a_generated_hash_is_a_row_error(self):
        clash = "H:" + "a" * 64
        txns = [Txn("08/06/2026 09:30:00", credit=500_000, ref=clash, desc="a"),
                Txn("08/06/2026 10:00:00", debit=120_000, ref="MANUAL-0190", desc="b"),
                Txn("09/06/2026 08:15:30", credit=2_300_000, ref="FT26000000000003", desc="c")]
        a = analyze(to_xlsx(mb_grid(txns)), FAKE_ACCOUNT_MB)
        assert [r.issues for r in a.rows] == [[RowIssue.SOURCE_ID_RESERVED], [RowIssue.SOURCE_ID_RESERVED], []]
        assert a.rows[0].txn is None and a.rows[2].source_transaction_id == "FT26000000000003"
        assert a.integrity.balance_check == "PASSED"        # the money of a rejected row still feeds the chain
        assert RowIssue.SOURCE_ID_RESERVED.value == "SOURCE_ID_RESERVED"

    def test_a_row_without_a_reference_still_gets_its_generated_hash(self):
        txns = [Txn("08/06/2026 09:30:00", credit=500_000, ref=None, desc="a")]
        a = analyze(to_xlsx(mb_grid(txns)), FAKE_ACCOUNT_MB)
        assert a.rows[0].issues == [] and a.rows[0].source_transaction_id.startswith("H:")

    def test_generated_ids_and_codes_share_one_duplicate_check(self):
        txns = [Txn("08/06/2026 09:30:00", credit=500_000, ref=None, desc="a"),
                Txn("08/06/2026 09:30:00", credit=500_000, ref=None, desc="a")]       # identical: ordinal keeps them apart
        a = analyze(to_xlsx(mb_grid(txns)), FAKE_ACCOUNT_MB)
        ids = [r.source_transaction_id for r in a.rows]
        assert len(set(ids)) == 2 and all(i.startswith("H:") for i in ids)

    def test_defensive_clash_between_a_generated_id_and_a_taken_one(self, monkeypatch):
        txns = [Txn("08/06/2026 09:30:00", credit=500_000, ref=None, desc="a"),
                Txn("08/06/2026 10:30:00", credit=500_000, ref=None, desc="b")]
        monkeypatch.setattr(dedup, "_hash_id", lambda txn, ordinal: "H:same")
        a = analyze(to_xlsx(mb_grid(txns)), FAKE_ACCOUNT_MB)
        assert a.rows[0].source_transaction_id == "H:same" and a.rows[1].issues == [RowIssue.SOURCE_ID_CONFLICT]

    async def test_end_to_end_import_reports_the_row(self, client, rs):
        res = await import_rows(client, rs, [mb_row(50_000, "khong ma", ref="H:" + "b" * 64),
                                             mb_row(51_000, "co ma", minute=1)], dry_run=True)
        assert res.status_code == 200, res.text
        invalid = res.json()["invalid_rows"]
        assert [r["reason"] for r in invalid] == ["SOURCE_ID_RESERVED"]


class TestManualEntry:
    @pytest.mark.parametrize("code", ["H:" + "c" * 64, "h:x", "MANUAL-123", "manual-abc", " H: 1 "])
    async def test_reserved_code_is_400_on_source_transaction_id(self, client, rs, code):
        res = await post_manual(client, rs, manual_body(rs, source_transaction_id=code))
        assert res.status_code == 400, res.text
        body = res.json()
        assert body["code"] == "VALIDATION_FAILED"
        assert [f["field"] for f in body["details"]["fields"]] == ["source_transaction_id"]

    async def test_an_ordinary_code_and_no_code_still_work(self, client, rs):
        ok = await post_manual(client, rs, manual_body(rs, source_transaction_id="FT-OK-1"))
        assert ok.status_code == 201 and ok.json()["source_transaction_id"] == "FT-OK-1"
        generated = await post_manual(client, rs, manual_body(rs))
        assert generated.status_code == 201 and generated.json()["source_transaction_id"].startswith("MANUAL-")

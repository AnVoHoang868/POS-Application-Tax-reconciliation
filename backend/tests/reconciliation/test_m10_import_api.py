"""M10 round A: POST /api/v1/reconciliation/imports (dry-run only). Real PostgreSQL via the shared fixtures.

Covers M10-R1/R3 (dry run), BR-M10-03/04/08/09/10, AC-M10-7, 10 (roles), 13, 14, 17, 18, 19, 20.
Statements are synthetic (see statement_builders).
"""
from __future__ import annotations

import logging
import random
import uuid

import pytest

from tests.helpers import db_execute, ready_staff, register_store
from m10_helpers import URL, counts, insert_bank_txn, make_bank_account, upload
from statement_builders import (
    Txn, big_csv, generic_grid, mb_grid, to_csv, to_xlsx, vtb_grid,
)


# ------------------------------------------------------------------ success + shape (spec 7.3)
async def test_dry_run_returns_the_spec_shape(client, shop):
    store, account, number = shop
    res = await upload(client, store["headers"], account["id"], to_xlsx(mb_grid(account=number)))
    assert res.status_code == 200, res.text
    body = res.json()
    assert body["dry_run"] is True and body["account_id"] == account["id"]
    assert body["profile_code"] == "MB"
    assert body["date_range"] == {"from": "2026-06-08", "to": "2026-06-10"}
    assert (body["total_rows"], body["credit_rows"], body["debit_rows"]) == (4, 2, 2)
    assert (body["new_rows"], body["duplicate_rows"], body["invalid_rows"]) == (4, 0, [])
    assert body["balance_check"] == "PASSED"
    assert (body["opening_balance"], body["closing_balance"], body["statement_end_balance"]) == (
        1_000_000, 2_980_000, 2_980_000)
    assert body["expected_results"] == {"matched": 0, "manual_confirmed": 0, "underpaid": 0, "overpaid": 0,
                                        "unmatched": 2}          # two credit rows, no payment waiting
    assert "results" not in body and body["replayed"] is False
    uuid.UUID(body["import_batch_id"])
    assert res.envelope["success"] is True and res.envelope["request_id"]


async def test_import_batch_id_is_echoed(client, shop):
    store, account, number = shop
    batch = uuid.uuid4()
    res = await upload(client, store["headers"], account["id"], to_xlsx(mb_grid(account=number)),
                       import_batch_id=batch)
    assert res.json()["import_batch_id"] == str(batch)


async def test_csv_upload(client, shop):
    store, account, number = shop
    res = await client.post(URL, headers=store["headers"], data={"account_id": account["id"]},
                            files={"file": ("sao_ke.csv", to_csv(mb_grid(account=number)), "text/csv")})
    assert res.status_code == 200 and res.json()["total_rows"] == 4


async def test_vietinbank_profile(client, shop):
    store, account, number = shop
    res = await upload(client, store["headers"], account["id"], to_xlsx(vtb_grid(account=number)))
    body = res.json()
    assert res.status_code == 200 and body["profile_code"] == "VIETINBANK"
    assert (body["total_rows"], body["new_rows"], body["balance_check"]) == (5, 5, "PASSED")
    assert body["date_range"] == {"from": "2026-09-30", "to": "2026-10-05"}


async def test_response_never_echoes_cell_contents(client, shop):
    store, account, number = shop
    txns = [Txn("08/06/2026 09:30:00", credit=500_000, ref="FT26000000000001", desc="NOTE 0911222333",
                name="TRAN THI GIA LAP", acct="5566778899001")]
    res = await upload(client, store["headers"], account["id"], to_xlsx(mb_grid(txns, account=number)))
    raw = res.text
    for secret in ("TRAN THI GIA LAP", "0911222333", "5566778899001", "8899001", "FT26000000000001"):
        assert secret not in raw


# ------------------------------------------------------------------ AC-M10-7: dry run writes nothing
async def test_dry_run_creates_no_records(client, shop):
    store, account, number = shop
    before = await counts()
    for data in (to_xlsx(mb_grid(account=number)), to_xlsx(mb_grid(account=number, tamper_balance_row=2))):
        await upload(client, store["headers"], account["id"], data)
    res = await upload(client, store["headers"], account["id"], to_xlsx(mb_grid(account=number)), dry_run="true")
    assert res.status_code == 200
    assert await counts() == before


async def test_dry_run_leaves_account_balance_untouched(client, shop):
    store, account, number = shop
    await upload(client, store["headers"], account["id"], to_xlsx(mb_grid(account=number)))
    rows = await db_execute("SELECT current_balance FROM accounts WHERE id = :i", i=uuid.UUID(account["id"]))
    assert rows[0][0] == 0


async def test_write_without_import_batch_id_is_400_and_writes_nothing(client, shop):
    store, account, number = shop
    before = await counts()
    res = await upload(client, store["headers"], account["id"], to_xlsx(mb_grid(account=number)), dry_run="false")
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"
    assert res.json()["details"]["fields"][0]["field"] == "import_batch_id"
    assert await counts() == before


# ------------------------------------------------------------------ duplicates against stored data (BR-M10-08)
async def test_rows_already_stored_are_counted_as_duplicates(client, shop):
    store, account, number = shop
    await insert_bank_txn(store, account, "FT26000000000001")
    before = await counts()
    res = await upload(client, store["headers"], account["id"], to_xlsx(mb_grid(account=number)))
    body = res.json()
    assert (body["total_rows"], body["new_rows"], body["duplicate_rows"]) == (4, 3, 1)
    assert await counts() == before


async def test_same_code_on_another_account_is_not_a_duplicate(client, shop):
    store, account, number = shop
    other = await make_bank_account(client, store, "".join(random.choices("0123456789", k=13)))
    await insert_bank_txn(store, other, "FT26000000000001")
    res = await upload(client, store["headers"], account["id"], to_xlsx(mb_grid(account=number)))
    assert res.json()["duplicate_rows"] == 0


async def test_in_file_repeat_is_a_duplicate_row(client, shop):
    store, account, number = shop
    txns = [Txn("08/06/2026 09:30:00", credit=1000, ref="FT1"), Txn("08/06/2026 09:30:00", credit=1000, ref="FT1")]
    res = await upload(client, store["headers"], account["id"], to_xlsx(generic_grid(txns, with_balance=False)))
    body = res.json()
    assert res.status_code == 200, res.text
    assert (body["total_rows"], body["new_rows"], body["duplicate_rows"]) == (2, 1, 1)


# ------------------------------------------------------------------ rejections (spec 7.2)
async def test_balance_mismatch_422(client, shop):
    store, account, number = shop
    res = await upload(client, store["headers"], account["id"],
                       to_xlsx(mb_grid(account=number, tamper_balance_row=3)))
    assert res.status_code == 422 and res.json()["code"] == "IMPORT_BALANCE_MISMATCH"
    assert res.json()["details"]["row"] == 12 and res.json()["details"]["check"] == "CHAIN"


async def test_account_mismatch_422(client, shop):
    store, account, number = shop
    res = await upload(client, store["headers"], account["id"], to_xlsx(mb_grid(account="1111111111")))
    assert res.status_code == 422 and res.json()["code"] == "IMPORT_ACCOUNT_MISMATCH"


async def test_account_not_bank_422(client, shop):
    store, _, number = shop
    cash = await make_bank_account(client, store, account_type="CASH")
    res = await upload(client, store["headers"], cash["id"], to_xlsx(mb_grid(account=number)))
    assert res.status_code == 422 and res.json()["code"] == "IMPORT_ACCOUNT_NOT_BANK"


async def test_mapping_required_422(client, shop):
    store, account, _ = shop
    grid = [["Báo cáo"], ["Thời điểm", "Rút", "Nạp", "Diễn tả"], ["01/01/2026 10:00:00", None, "5,000", "x"]]
    res = await upload(client, store["headers"], account["id"], to_xlsx(grid))
    assert res.status_code == 422 and res.json()["code"] == "IMPORT_MAPPING_REQUIRED"
    assert res.json()["details"]["headers"] == ["Thời điểm", "Rút", "Nạp", "Diễn tả"]


async def test_mapping_form_field_resolves_it(client, shop):
    store, account, _ = shop
    grid = [["Báo cáo"], ["Thời điểm", "Rút", "Nạp", "Diễn tả", "Mã"],
            ["01/01/2026 10:00:00", None, "5,000", "x", "R1"]]
    mapping = ('{"profile": "GENERIC", "columns": {"date": "Thời điểm", "debit": "Rút", "credit": "Nạp", '
               '"content": "Diễn tả", "source_id": "Mã"}}')
    res = await upload(client, store["headers"], account["id"], to_xlsx(grid), mapping=mapping)
    assert res.status_code == 200, res.text
    assert res.json()["profile_code"] == "GENERIC" and res.json()["credit_rows"] == 1


@pytest.mark.parametrize("mapping,field", [
    ("not json", "mapping"), ('{"profile": "NOPE"}', "mapping.profile"),
    ('{"columns": {"zzz": "a"}}', "mapping.columns"), ('{"columns": {"date": "  "}}', "mapping.columns"),
    ('{"extra": 1}', "mapping.extra"), ('{"date_formats": ["MM/dd/yyyy"]}', "mapping.date_formats"),
    ('{"date_formats": []}', "mapping.date_formats"), ('{"thousand_separator": ";"}', "mapping.thousand_separator"),
    ('{"amount_mode": "WHATEVER"}', "mapping.amount_mode"), ("[]", "mapping"),
])
async def test_bad_mapping_is_400_and_names_the_wrong_field(client, shop, mapping, field):
    store, account, number = shop
    res = await upload(client, store["headers"], account["id"], to_xlsx(mb_grid(account=number)), mapping=mapping)
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"
    assert [f["field"] for f in res.json()["details"]["fields"]] == [field]
    assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"


async def test_invalid_file_422(client, shop):
    store, account, _ = shop
    res = await upload(client, store["headers"], account["id"], b"\xff\xfe\x00garbage", "x.csv")
    assert res.status_code == 422 and res.json()["code"] == "IMPORT_FILE_INVALID"


async def test_file_over_5_mb_413(client, shop):
    store, account, number = shop
    res = await upload(client, store["headers"], account["id"], b"a" * (5 * 1024 * 1024 + 1), "big.csv")
    assert res.status_code == 413 and res.json()["code"] == "IMPORT_FILE_TOO_LARGE"
    assert res.json()["details"]["max_bytes"] == 5242880


async def test_5001_rows_413_and_5000_ok(client, shop):
    store, account, _ = shop
    ok = await upload(client, store["headers"], account["id"], big_csv(5000), "a.csv")
    assert ok.status_code == 200 and ok.json()["total_rows"] == 5000 and ok.json()["new_rows"] == 5000
    over = await upload(client, store["headers"], account["id"], big_csv(5001), "b.csv")
    assert over.status_code == 413 and over.json()["code"] == "IMPORT_FILE_TOO_LARGE"
    assert over.json()["details"]["max_rows"] == 5000


async def test_invalid_rows_are_listed_with_codes(client, shop):
    store, account, number = shop
    grid = mb_grid(account=number)
    grid[10][1] = "99/99/2026 10:00:00"        # row 11 (money still readable)
    res = await upload(client, store["headers"], account["id"], to_xlsx(grid))
    body = res.json()
    assert res.status_code == 200
    assert body["invalid_rows"] == [{"row": 11, "reason": "DATE_INVALID"}]
    assert (body["total_rows"], body["new_rows"], body["balance_check"]) == (4, 3, "PASSED")


async def test_missing_file_or_account_id_is_400(client, shop):
    store, account, _ = shop
    no_file = await client.post(URL, headers=store["headers"], data={"account_id": account["id"]})
    assert no_file.status_code == 400 and no_file.json()["code"] == "VALIDATION_FAILED"
    no_acc = await client.post(URL, headers=store["headers"], files={"file": ("a.csv", b"x", "text/csv")})
    assert no_acc.status_code == 400
    bad = await client.post(URL, headers=store["headers"], data={"account_id": "not-a-uuid"},
                            files={"file": ("a.csv", b"x", "text/csv")})
    assert bad.status_code == 400


# ------------------------------------------------------------------ permissions and store isolation (AC-M10-10, 19)
async def test_unauthenticated_is_401(client, shop):
    _, account, number = shop
    res = await upload(client, {}, account["id"], to_xlsx(mb_grid(account=number)))
    assert res.status_code == 401


@pytest.mark.parametrize("role", ["MANAGER", "STAFF"])
async def test_manager_and_staff_get_403_permission_denied(client, shop, role):
    store, account, number = shop
    user = await ready_staff(client, store["headers"], role=role, label=role.lower())
    before = await counts()
    res = await upload(client, user["headers"], account["id"], to_xlsx(mb_grid(account=number)))
    assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"
    assert await counts() == before


async def test_admin_is_allowed(client, shop):
    store, account, number = shop
    res = await upload(client, store["headers"], account["id"], to_xlsx(mb_grid(account=number)))
    assert res.status_code == 200


async def test_other_store_account_is_404_not_403(client, shop):
    store, account, number = shop
    intruder = await register_store(client, "intruder")
    res = await upload(client, intruder["headers"], account["id"], to_xlsx(mb_grid(account=number)))
    assert res.status_code == 404 and res.json()["code"] == "NOT_FOUND"


async def test_store_id_in_form_is_ignored(client, shop):
    store, account, number = shop
    intruder = await register_store(client, "intruder2")
    res = await upload(client, intruder["headers"], account["id"], to_xlsx(mb_grid(account=number)),
                       store_id=store["store_id"])
    assert res.status_code == 404


async def test_permission_checked_before_validation(client, shop):
    store, _, _ = shop
    user = await ready_staff(client, store["headers"], role="STAFF", label="staff")
    res = await client.post(URL, headers=user["headers"], data={"account_id": "bad"})   # no file, bad id
    assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"


# ------------------------------------------------------------------ privacy (AC-M10-17)
async def test_logs_contain_no_cell_values_or_numbers(client, shop, caplog):
    store, account, number = shop
    txns = [Txn("08/06/2026 09:30:00", credit=500_000, ref="FT26000000000001", desc="NOTE 0911222333",
                name="TRAN THI GIA LAP", acct="5566778899001")]
    with caplog.at_level(logging.DEBUG):
        await upload(client, store["headers"], account["id"], to_xlsx(mb_grid(txns, account=number)))
        await upload(client, store["headers"], account["id"], to_xlsx(mb_grid(txns, account="1111111111")))
    text = caplog.text
    for secret in ("TRAN THI GIA LAP", "0911222333", "5566778899001", number, "FT26000000000001", "sao_ke"):
        assert secret not in text
    assert "m10 import preview" in text


# ------------------------------------------------------------------ counters and money rows (Q-M10-02, suspicion #6)
async def test_credit_and_debit_rows_count_valid_rows_only(client, shop):
    store, account, number = shop
    grid = mb_grid(account=number)
    grid[10][1] = "99/99/2026 10:00:00"        # row 11 (a DEBIT row) has a bad date: invalid, not counted as debit
    body = (await upload(client, store["headers"], account["id"], to_xlsx(grid))).json()
    assert (body["total_rows"], body["credit_rows"], body["debit_rows"], len(body["invalid_rows"])) == (4, 2, 1, 1)
    assert body["total_rows"] == body["credit_rows"] + body["debit_rows"] + len(body["invalid_rows"])


async def test_counters_add_up_with_duplicates_and_invalid_rows(client, shop):
    store, account, number = shop
    await insert_bank_txn(store, account, "FT26000000000001")            # already stored: a duplicate
    grid = mb_grid(account=number)
    grid[11][1] = "bad"                                                  # row 12 invalid
    body = (await upload(client, store["headers"], account["id"], to_xlsx(grid))).json()
    assert body["total_rows"] == body["credit_rows"] + body["debit_rows"] + len(body["invalid_rows"])
    assert body["new_rows"] + body["duplicate_rows"] == body["credit_rows"] + body["debit_rows"]
    assert (body["duplicate_rows"], body["new_rows"]) == (1, 2)


async def test_unreadable_money_rejects_the_file_with_rows_and_reasons(client, shop):
    store, account, number = shop
    grid = mb_grid(account=number)
    grid[10][4] = "12x"
    before = await counts()
    res = await upload(client, store["headers"], account["id"], to_xlsx(grid))
    assert res.status_code == 422 and res.json()["code"] == "IMPORT_FILE_INVALID"
    assert res.json()["details"] == {"reason": "ROW_MONEY_UNREADABLE",
                                     "rows": [{"row": 11, "reason": "AMOUNT_INVALID"}], "total_bad_rows": 1}
    assert "12x" not in res.text
    assert await counts() == before


async def test_balance_check_is_never_partial(client, shop):
    store, account, number = shop
    body = (await upload(client, store["headers"], account["id"], to_xlsx(mb_grid(account=number)))).json()
    assert body["balance_check"] in ("PASSED", "SKIPPED") and "BALANCE_CHECK_PARTIAL" not in body["warnings"]

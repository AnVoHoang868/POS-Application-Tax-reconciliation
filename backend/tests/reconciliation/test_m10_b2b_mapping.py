"""M10 round B2b, group 2: GET / PUT /reconciliation/import-mapping and the choice order of ADR-M10-0001 D-02.

Choice order when a statement is read: mapping in the request > profile recognised by signature > configuration saved
for the account > 422 IMPORT_MAPPING_REQUIRED. Only this endpoint writes `bank_import_mapping`.
"""
from __future__ import annotations

import asyncio
import json
import uuid

import pytest
from sqlalchemy import text

from app.core.errors import AppError
from app.modules.reconciliation import mapping as mapping_module
from app.services import store_settings
from tests.helpers import db_execute, ready_staff, register_store
from tests.m3_helpers import db_session, fetch_rows

from m10_b2b_helpers import RECON, audit_rows, dumps
from m10_b2b_helpers import new_bank
from m10_helpers import counts, make_bank_account, upload
from statement_builders import Txn, mb_grid, to_xlsx

URL = f"{RECON}/import-mapping"
GOOD = {"profile": "GENERIC", "columns": {"date": "Ngày GD", "content": "Diễn giải", "amount": "Số tiền"},
        "amount_mode": "SIGNED", "thousand_separator": ","}
ODD = {"profile": "GENERIC", "columns": {"date": "Thời điểm", "debit": "Rút", "credit": "Nạp",
                                           "content": "Diễn tả", "source_id": "Số ref"}}


def odd_grid(extra_row: bool = False):
    grid = [["Báo cáo"], ["Thời điểm", "Rút", "Nạp", "Diễn tả", "Số ref"],
            ["01/01/2026 10:00:00", None, "5,000", "nap tien", "R1"],
            ["02/01/2026 10:00:00", "1,000", None, "rut tien", "R2"]]
    if extra_row:
        grid.append(["03/01/2026 10:00:00", None, "7,000", "nap them", "R3"])
    return grid


async def put(client, store, account, mapping, **extra):
    return await client.put(URL, headers=store["headers"], json={"account_id": account["id"], "mapping": mapping, **extra})


async def get(client, store, account_id):
    return await client.get(URL, headers=store["headers"], params={"account_id": account_id})


async def stored_block(store) -> dict:
    rows = await fetch_rows("SELECT settings -> 'bank_import_mapping' FROM stores WHERE id = CAST(:s AS uuid)",
                            s=store["store_id"])
    return rows[0][0]


# ------------------------------------------------------------------ GET / PUT
class TestGetPut:
    async def test_get_is_null_without_a_saved_configuration(self, client, shop):
        store, account, _ = shop
        res = await get(client, store, account["id"])
        assert res.status_code == 200 and res.json() is None

    async def test_put_saves_and_get_returns_it(self, client, shop):
        store, account, _ = shop
        res = await put(client, store, account, GOOD)
        assert res.status_code == 200, res.text
        saved = res.json()
        assert saved["account_id"] == account["id"] and saved["profile"] == "GENERIC"
        assert saved["columns"] == GOOD["columns"] and saved["amount_mode"] == "SIGNED"
        assert saved["thousand_separator"] == "," and saved["date_formats"] is None
        assert saved["confirmed_by"] == store["user"]["id"] and saved["confirmed_at"].endswith("+07:00")
        again = await get(client, store, account["id"])
        assert again.status_code == 200 and again.json() == saved
        assert len(await audit_rows(store, "SAVE_IMPORT_MAPPING")) == 1

    async def test_put_again_replaces_and_audits_each_change(self, client, shop):
        store, account, _ = shop
        await put(client, store, account, GOOD)
        res = await put(client, store, account, {**GOOD, "thousand_separator": "."})
        assert res.status_code == 200 and res.json()["thousand_separator"] == "."
        assert (await get(client, store, account["id"])).json()["thousand_separator"] == "."
        assert len(await audit_rows(store, "SAVE_IMPORT_MAPPING")) == 2

    async def test_named_profile_stores_only_the_code(self, client, shop):
        store, account, _ = shop
        res = await put(client, store, account, {"profile": "MB"})
        assert res.status_code == 200
        assert res.json()["profile"] == "MB" and res.json()["columns"] is None

    async def test_audit_has_no_label_text(self, client, shop):
        store, account, _ = shop
        await put(client, store, account, GOOD)
        [row] = await audit_rows(store, "SAVE_IMPORT_MAPPING")
        blob = json.dumps(row[3], ensure_ascii=False)
        assert "Ngày GD" not in blob and "Diễn giải" not in blob
        assert row[4] == uuid.UUID(store["user"]["id"])

    @pytest.mark.parametrize("mapping,field", [
        ({"profile": "GENERIC", "columns": {"content": "Diễn giải", "amount": "Số tiền"}, "amount_mode": "SIGNED"},
         "mapping.columns"),                                                   # GENERIC without `date`
        ({"profile": "GENERIC", "columns": {"date": "A", "content": "B", "debit": "C"}}, "mapping.columns"),
        ({"profile": "GENERIC", "columns": {"date": "A", "content": "B", "amount": "C"},
          "amount_mode": "AMOUNT_WITH_DIRECTION"}, "mapping.columns"),         # needs `direction` too
        ({"profile": "GENERIC", "columns": {"date": "A", "content": "B", "amount": "C", "foo": "D"},
          "amount_mode": "SIGNED"}, "mapping.columns"),                         # unknown standard field
        ({**GOOD, "date_formats": ["dd/MM/yy"]}, "mapping.date_formats"),
        ({**GOOD, "date_formats": []}, "mapping.date_formats"),
        ({**GOOD, "profile": "NOPE"}, "mapping.profile"),
        ({**GOOD, "amount_mode": "WEIRD"}, "mapping.amount_mode"),
        ({**GOOD, "thousand_separator": ";"}, "mapping.thousand_separator"),
        ({**GOOD, "extra": 1}, "mapping.extra"),
        ({**GOOD, "columns": {**GOOD["columns"], "date": "x" * 101}}, "mapping.columns"),
        ({**GOOD, "columns": {**GOOD["columns"], "date": "   "}}, "mapping.columns"),
    ])
    async def test_invalid_mapping_is_400_and_saves_nothing(self, client, shop, mapping, field):
        store, account, _ = shop
        before = await counts()
        res = await put(client, store, account, mapping)
        assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED", res.text
        assert field in [f["field"] for f in res.json()["details"]["fields"]]
        assert (await get(client, store, account["id"])).json() is None
        assert await counts() == before

    async def test_label_of_100_characters_is_accepted(self, client, shop):
        store, account, _ = shop
        res = await put(client, store, account, {**GOOD, "columns": {**GOOD["columns"], "date": "x" * 100}})
        assert res.status_code == 200

    def test_size_boundary_8192_and_8193_bytes(self):
        def payload(total: int) -> dict:
            base = {"profile": "MB", "pad": ""}
            overhead = len(json.dumps(base, separators=(",", ":")).encode())
            return {"profile": "MB", "pad": "x" * (total - overhead)}
        mapping_module.check_size(payload(8192))                                # exactly 8,192 bytes: not too big
        with pytest.raises(AppError) as exc:
            mapping_module.check_size(payload(8193))
        assert exc.value.code == "VALIDATION_FAILED"
        assert exc.value.details["fields"][0]["field"] == "mapping"

    async def test_oversized_mapping_is_400_on_field_mapping(self, client, shop):
        store, account, _ = shop
        res = await put(client, store, account, {"profile": "MB", "pad": "x" * 9000})
        assert res.status_code == 400
        assert [f["field"] for f in res.json()["details"]["fields"]] == ["mapping"]

    async def test_body_rules(self, client, shop):
        store, account, _ = shop
        for body in ({"mapping": GOOD}, {"account_id": account["id"]}, {"account_id": "nope", "mapping": GOOD},
                     {"account_id": account["id"], "mapping": GOOD, "store_id": str(uuid.uuid4())},
                     {"account_id": account["id"], "mapping": [1]}):
            res = await client.put(URL, headers=store["headers"], json=body)
            assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED", body

    async def test_get_needs_account_id(self, client, shop):
        res = await client.get(URL, headers=shop[0]["headers"])
        assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"

    async def test_put_for_a_cash_account_is_422(self, client, shop):
        store, _, _ = shop
        cash = await make_bank_account(client, store, account_type="CASH")
        before = await counts()
        res = await put(client, store, cash, GOOD)
        assert res.status_code == 422 and res.json()["code"] == "IMPORT_ACCOUNT_NOT_BANK"
        assert await counts() == before
        got = await get(client, store, cash["id"])
        assert got.status_code == 200 and got.json() is None

    async def test_other_stores_account_is_404_and_leaves_no_trace(self, client, shop):
        store, account, _ = shop
        other = await register_store(client, "m10map")
        foreign = await new_bank(client, other)
        before = await counts()
        res = await put(client, store, foreign, GOOD)
        assert res.status_code == 404 and res.json()["code"] == "NOT_FOUND"
        assert (await get(client, store, foreign["id"])).status_code == 404
        assert (await get(client, store, str(uuid.uuid4()))).status_code == 404
        assert await counts() == before
        assert await stored_block(other) is None and await stored_block(store) is None

    @pytest.mark.parametrize("role", ["MANAGER", "STAFF"])
    async def test_only_admin(self, client, shop, role):
        store, account, _ = shop
        user = await ready_staff(client, store["headers"], role=role, label=role.lower())
        before = await counts()
        res = await client.put(URL, headers=user["headers"], json={"account_id": account["id"], "mapping": GOOD})
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"
        res = await client.get(URL, headers=user["headers"], params={"account_id": account["id"]})
        assert res.status_code == 403 and res.json()["code"] == "PERMISSION_DENIED"
        assert await counts() == before and await stored_block(store) is None

    async def test_a_value_saved_in_the_old_free_form_is_ignored(self, client, shop):
        """Before M10 owned the key, PUT /store/settings could store anything: GET and import must not trust it."""
        store, account, _ = shop
        await db_execute(
            "UPDATE stores SET settings = jsonb_set(settings, '{bank_import_mapping}', CAST(:v AS jsonb)) "
            "WHERE id = CAST(:s AS uuid)", v=dumps({account["id"]: {"columns": ["bad"], "profile": 7}}),
            s=store["store_id"])
        res = await get(client, store, account["id"])
        assert res.status_code == 200 and res.json() is None
        async with db_session() as db:
            assert await mapping_module.load_saved_override(db, uuid.UUID(store["store_id"]),
                                                            uuid.UUID(account["id"])) is None
        res = await put(client, store, account, GOOD)                          # a good PUT replaces it
        assert res.status_code == 200 and (await get(client, store, account["id"])).json() is not None


class TestStoreSettingsNoLongerWritesTheKey:
    async def test_put_store_settings_refuses_the_key(self, client, shop):
        store, account, _ = shop
        res = await client.put("/api/v1/store/settings", headers=store["headers"],
                               json={"bank_import_mapping": {account["id"]: {"profile": "MB"}}})
        assert res.status_code == 400 and res.json()["code"] == "VALIDATION_FAILED"
        assert res.json()["details"]["fields"] == [{"field": "bank_import_mapping", "message": "unknown_key"}]
        assert await stored_block(store) is None

    async def test_other_keys_still_work_and_keep_the_mapping(self, client, shop):
        store, account, _ = shop
        await put(client, store, account, GOOD)
        res = await client.put("/api/v1/store/settings", headers=store["headers"],
                               json={"manual_confirm_review_hours": 24})
        assert res.status_code == 200 and res.json()["manual_confirm_review_hours"] == 24
        assert (await get(client, store, account["id"])).json()["profile"] == "GENERIC"

    async def test_refusal_is_all_or_nothing(self, client, shop):
        store, _, _ = shop
        res = await client.put("/api/v1/store/settings", headers=store["headers"],
                               json={"near_expiry_days": 10, "bank_import_mapping": {}})
        assert res.status_code == 400
        assert (await client.get("/api/v1/store/settings", headers=store["headers"])).json()["near_expiry_days"] == 30


# ------------------------------------------------------------------ atomic update (M1 set_nested)
class TestAtomicWrite:
    async def test_concurrent_puts_for_different_accounts_keep_every_entry(self, client, shop):
        store, _, _ = shop
        accounts = [await new_bank(client, store) for _ in range(6)]
        results = await asyncio.gather(*[put(client, store, a, {**GOOD, "thousand_separator": ","}) for a in accounts])
        assert all(r.status_code == 200 for r in results)
        block = await stored_block(store)
        assert sorted(block) == sorted(a["id"] for a in accounts)

    async def test_put_and_store_settings_update_do_not_lose_each_other(self, client, shop):
        store, account, _ = shop
        other = await new_bank(client, store)
        for round_no in range(5):
            hours = 10 + round_no
            results = await asyncio.gather(
                put(client, store, account, {**GOOD, "thousand_separator": ","}),
                put(client, store, other, GOOD),
                client.put("/api/v1/store/settings", headers=store["headers"],
                           json={"manual_confirm_review_hours": hours}))
            assert all(r.status_code == 200 for r in results), [r.text for r in results]
            settings = (await client.get("/api/v1/store/settings", headers=store["headers"])).json()
            assert settings["manual_confirm_review_hours"] == hours
            assert sorted(settings["bank_import_mapping"]) == sorted([account["id"], other["id"]])

    async def test_set_nested_keeps_siblings_and_repairs_a_non_object(self, client, shop):
        store, _, _ = shop
        store_id = uuid.UUID(store["store_id"])
        async with db_session() as db:
            assert await store_settings.set_nested(db, store_id, "k", "a", {"x": 1}) is True
            assert await store_settings.set_nested(db, store_id, "k", "b", [1, 2]) is True
            await db.commit()
            assert (await store_settings.get(db, store_id))["k"] == {"a": {"x": 1}, "b": [1, 2]}
            await db.execute(text(
                "UPDATE stores SET settings = jsonb_set(settings, '{k}', '\"text\"') WHERE id = :i"), {"i": store_id})
            assert await store_settings.set_nested(db, store_id, "k", "c", 5) is True
            await db.commit()
            assert (await store_settings.get(db, store_id))["k"] == {"c": 5}
            assert await store_settings.set_nested(db, uuid.uuid4(), "k", "c", 5) is False


# ------------------------------------------------------------------ choice order (D-02)
class TestChoiceOrder:
    async def preview(self, client, store, account, grid, **form):
        return await upload(client, store["headers"], account["id"], to_xlsx(grid), dry_run="true", **form)

    async def test_without_any_mapping_it_asks_for_columns(self, client, shop):
        store, account, _ = shop
        res = await self.preview(client, store, account, odd_grid())
        assert res.status_code == 422 and res.json()["code"] == "IMPORT_MAPPING_REQUIRED"

    async def test_saved_configuration_is_used_and_later_imports_need_no_choice(self, client, shop):
        store, account, _ = shop
        assert (await put(client, store, account, ODD)).status_code == 200
        first = await self.preview(client, store, account, odd_grid())
        assert first.status_code == 200, first.text
        assert (first.json()["credit_rows"], first.json()["debit_rows"]) == (1, 1)
        for batch_no in range(2):                          # two real imports, none of them sends a mapping
            res = await upload(client, store["headers"], account["id"], to_xlsx(odd_grid(extra_row=bool(batch_no))),
                               dry_run="false", import_batch_id=uuid.uuid4())
            assert res.status_code == 200, res.text
        rows = await fetch_rows("SELECT count(*) FROM bank_transactions WHERE account_id = CAST(:a AS uuid)",
                                a=account["id"])
        assert rows[0][0] == 3                              # R1, R2, then only R3 is new

    async def test_request_mapping_beats_the_saved_one(self, client, shop):
        store, account, _ = shop
        bogus = {"profile": "GENERIC", "columns": {"date": "Cột không có", "debit": "Cột không có 2",
                                                   "credit": "Cột không có 3", "content": "Cột không có 4"}}
        assert (await put(client, store, account, bogus)).status_code == 200
        # saved only: its labels are not in the file -> still asks for columns (the saved one WAS applied)
        res = await self.preview(client, store, account, odd_grid())
        assert res.status_code == 422 and res.json()["code"] == "IMPORT_MAPPING_REQUIRED"
        # the request mapping wins over the saved one
        res = await self.preview(client, store, account, odd_grid(), mapping=json.dumps(ODD))
        assert res.status_code == 200, res.text

    async def test_recognised_signature_beats_the_saved_configuration(self, client, shop):
        store, account, number = shop
        bogus = {"profile": "GENERIC", "columns": {"date": "Cột không có", "debit": "Cột không có 2",
                                                   "credit": "Cột không có 3", "content": "Cột không có 4"}}
        assert (await put(client, store, account, bogus)).status_code == 200
        txns = [Txn("05/11/2026 09:00:00", credit=50_000, desc="CK thu nghiem", ref="FT100")]
        res = await self.preview(client, store, account, mb_grid(txns, account=number))
        assert res.status_code == 200 and res.json()["profile_code"] == "MB"

    async def test_saved_configuration_is_per_account(self, client, shop):
        store, account, _ = shop
        other = await new_bank(client, store)
        assert (await put(client, store, account, ODD)).status_code == 200
        res = await self.preview(client, store, other, odd_grid())
        assert res.status_code == 422 and res.json()["code"] == "IMPORT_MAPPING_REQUIRED"

    async def test_saved_configuration_is_per_store(self, client, shop):
        store, account, _ = shop
        other = await register_store(client, "m10order")
        foreign = await new_bank(client, other)
        assert (await put(client, store, account, ODD)).status_code == 200
        res = await self.preview(client, other, foreign, odd_grid())
        assert res.status_code == 422 and res.json()["code"] == "IMPORT_MAPPING_REQUIRED"

    async def test_an_old_free_form_entry_never_decides(self, client, shop):
        store, account, _ = shop
        await db_execute(
            "UPDATE stores SET settings = jsonb_set(settings, '{bank_import_mapping}', CAST(:v AS jsonb)) "
            "WHERE id = CAST(:s AS uuid)", v=dumps({account["id"]: {"columns": {"date": 5}}}), s=store["store_id"])
        res = await self.preview(client, store, account, odd_grid())
        assert res.status_code == 422 and res.json()["code"] == "IMPORT_MAPPING_REQUIRED"

    async def test_saved_named_profile_is_applied(self, client, shop):
        store, account, _ = shop
        assert (await put(client, store, account, {"profile": "GENERIC", "columns": ODD["columns"]})).status_code == 200
        res = await self.preview(client, store, account, odd_grid())
        assert res.status_code == 200 and res.json()["profile_code"] == "GENERIC"


async def test_store_settings_hide_the_mapping_from_people_without_reconciliation_manage(client, shop):
    """SPEC M10 section 8: the column configuration is ADMIN data. MANAGER and STAFF can read the other settings
    but never see `bank_import_mapping`."""
    store, account, _ = shop
    assert (await put(client, store, account, GOOD)).status_code == 200
    for role in ("MANAGER", "STAFF"):
        user = await ready_staff(client, store["headers"], role=role, label=role.lower())
        res = await client.get("/api/v1/store/settings", headers=user["headers"])
        assert res.status_code == 200 and "bank_import_mapping" not in res.json()
    res = await client.put("/api/v1/store/settings", headers=store["headers"], json={"near_expiry_days": 20})
    assert res.status_code == 200 and "bank_import_mapping" in res.json()
    admin_view = (await client.get("/api/v1/store/settings", headers=store["headers"])).json()
    assert account["id"] in admin_view["bank_import_mapping"]               # the other key did not disturb it

"""Chèn tờ khai (bảng `tax_declarations` mới) trực tiếp vào DB test. API tờ khai thuộc S5 nên S4 dựng bản ghi bằng INSERT."""
from __future__ import annotations

import json
import uuid
from datetime import datetime, timezone
from typing import Optional

from tests.helpers import db_execute


async def rule_set_id() -> str:
    return str((await db_execute("SELECT id FROM tax_rule_sets WHERE code = 'HKD_2026_V1'"))[0][0])


async def insert_declaration(
    shop: dict, *, status: str, period_type: str = "QUARTER", period_no: int = 1, year: int = 2026,
    amendment_no: int = 0, supersedes_id: Optional[str] = None, store_id: Optional[str] = None,
) -> str:
    """Chèn một tờ khai của `shop` (hoặc `store_id` khác); trả `id`. DRAFT không có `finalized_at`."""
    declaration_id = str(uuid.uuid4())
    now = datetime.now(timezone.utc)
    await db_execute(
        "INSERT INTO tax_declarations (id, store_id, tax_year, period_type, period_no, form_code, amendment_no, "
        "supersedes_id, status, due_date, finalized_at, submitted_at, rule_set_id, engine_version, inputs_hash, "
        "result_json, created_by) VALUES (:id, :s, :y, :pt, :pn, '01/CNKD', :a, :sup, :st, '2026-04-30', :fin, :sub, "
        ":rs, 'm11-engine/2', :h, CAST(:j AS jsonb), :u)",
        id=declaration_id, s=store_id or shop["store_id"], y=year, pt=period_type, pn=period_no, a=amendment_no,
        sup=supersedes_id, st=status, fin=None if status == "DRAFT" else now,
        sub=now if status == "SUBMITTED" else None, rs=await rule_set_id(), h="a" * 64, j=json.dumps({}),
        u=shop["admin_id"])
    return declaration_id


PERCENT = {"pit_method": "REVENUE_PERCENT"}
PROFIT = {"pit_method": "PROFIT_BASED"}

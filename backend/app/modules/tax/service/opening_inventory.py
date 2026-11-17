"""Opening inventory and machinery of the 01/BK-HTK form: read and replace the list of one (store, as_of_date).

`store_id` comes from the user only. PUT replaces the whole list of the day in ONE transaction:
1. advisory lock on (store, date): two PUTs of the same day run one after the other (last writer wins);
2. unchanged content (same ids and values) returns at once, with no write, no audit and no period check;
3. year lock (`ensure_year_open`, FOR SHARE on the tax profile), taken after the advisory lock so it never inverts the
   finalize order (finalize locks `tax_profiles` first, and nobody else takes this advisory key);
4. ids that already belong to another store or another date are refused (409 DUPLICATE_REQUEST, no detail);
5. delete missing rows, update changed rows, insert new rows, audit, commit.
"""
from __future__ import annotations

import uuid
from datetime import date
from decimal import Decimal
from typing import Any, Optional

from sqlalchemy import delete, select, text
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.sql.expression import collate

from app.core.errors import AppError, validation_error
from app.db.models.tax import TaxOpeningInventoryItem
from app.db.models.user import User
from app.modules.tax.api.opening_inventory_schemas import ItemType, OpeningItemIn, line_amount
from app.modules.tax.service.inputs import MAX_TAX_YEAR, MIN_TAX_YEAR
from app.modules.tax.service.period_lock import ensure_year_open
from app.services.audit import audit

_Item = TaxOpeningInventoryItem
_CLASH = "Mã dòng đã được dùng, hãy tạo mã mới"


def check_as_of_date(as_of_date: date, today: date) -> None:
    """400 VALIDATION_FAILED for a future date or a year outside the supported tax years."""
    if as_of_date > today:
        raise validation_error("as_of_date", "Ngày chốt không được ở tương lai")
    if not MIN_TAX_YEAR <= as_of_date.year <= MAX_TAX_YEAR:
        raise validation_error("as_of_date", f"Năm phải từ {MIN_TAX_YEAR} đến {MAX_TAX_YEAR}")


def _view(as_of_date: date, rows: list[_Item]) -> dict[str, Any]:
    items = [{"id": r.id, "item_name": r.item_name, "unit": r.unit, "quantity": r.quantity,
              "unit_value": int(r.unit_value), "type": r.type, "amount": line_amount(r.quantity, int(r.unit_value))}
             for r in rows]
    by_type = {t.value: sum(i["amount"] for i in items if i["type"] == t.value) for t in ItemType}
    return {"as_of_date": as_of_date, "items": items, "total_inventory": by_type[ItemType.INVENTORY.value],
            "total_machine": by_type[ItemType.MACHINE.value], "total_amount": sum(by_type.values())}


async def _load(db: AsyncSession, store_id: uuid.UUID, as_of_date: date) -> list[_Item]:
    stmt = select(_Item).where(_Item.store_id == store_id, _Item.as_of_date == as_of_date) \
        .order_by(_Item.type, collate(_Item.item_name, "C"), _Item.id).execution_options(populate_existing=True)
    return list((await db.execute(stmt)).scalars())


async def get_opening_inventory(db: AsyncSession, store_id: uuid.UUID, as_of_date: date) -> dict[str, Any]:
    """The saved list of the day; an empty list (total 0) when nothing is saved."""
    return _view(as_of_date, await _load(db, store_id, as_of_date))


def _stored(row: _Item) -> tuple:
    return (row.item_name, row.unit, Decimal(row.quantity), int(row.unit_value), row.type)


def _incoming(item: OpeningItemIn) -> tuple:
    return (item.item_name, item.unit, item.quantity, item.unit_value, item.type.value)


def _total(rows: dict[uuid.UUID, tuple]) -> int:
    return sum(line_amount(v[2], v[3]) for v in rows.values())


async def replace_opening_inventory(
    db: AsyncSession, user: User, as_of_date: date, items: list[OpeningItemIn], today: date,
    device_id: Optional[str] = None,
) -> None:
    """Replace the whole list of (store, as_of_date); the caller re-reads with `get_opening_inventory` after commit."""
    store_id, user_id = user.store_id, user.id
    check_as_of_date(as_of_date, today)
    await db.execute(text("SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))"),
                     {"key": f"tax_opening_inventory:{store_id}:{as_of_date.isoformat()}"})
    existing = {row.id: row for row in await _load(db, store_id, as_of_date)}
    before = {row_id: _stored(row) for row_id, row in existing.items()}
    wanted = {item.id: _incoming(item) for item in items}
    if before == wanted:
        await db.rollback()  # nothing to write: release the lock
        return

    await ensure_year_open(db, store_id, as_of_date.year, "Kỳ thuế đã chốt, không sửa được tồn kho đầu kỳ của năm này")
    new_ids = [i for i in wanted if i not in existing]
    if new_ids:
        clash = await db.scalar(select(_Item.id).where(_Item.id.in_(new_ids)).limit(1))  # any store: id only
        if clash is not None:
            raise AppError("DUPLICATE_REQUEST", _CLASH, 409)

    removed = [i for i in existing if i not in wanted]
    changed = [i for i in wanted if i in existing and before[i] != wanted[i]]
    if removed:
        await db.execute(delete(_Item).where(_Item.store_id == store_id, _Item.id.in_(removed)))
    for item in items:
        if item.id in existing:
            if item.id in changed:
                row = existing[item.id]
                row.item_name, row.unit, row.quantity = item.item_name, item.unit, item.quantity
                row.unit_value, row.type = Decimal(item.unit_value), item.type.value
        else:
            db.add(_Item(id=item.id, store_id=store_id, as_of_date=as_of_date, item_name=item.item_name,
                         unit=item.unit, quantity=item.quantity, unit_value=Decimal(item.unit_value),
                         type=item.type.value))
    try:
        await db.flush()
    except IntegrityError:
        await db.rollback()  # lost a race on a primary key held by another store or date
        raise AppError("DUPLICATE_REQUEST", _CLASH, 409) from None

    # The audit carries counts, totals and ids only; unit values never go to the log
    audit(db, store_id=store_id, user_id=user_id, module="TAX", action="OPENING_INVENTORY_UPDATE",
          entity="TaxOpeningInventory", entity_id=as_of_date.isoformat(),
          summary=f"Cập nhật tồn kho đầu kỳ ngày {as_of_date.isoformat()}",
          before={"as_of_date": as_of_date.isoformat(), "item_count": len(before), "total_amount": _total(before)},
          after={"as_of_date": as_of_date.isoformat(), "item_count": len(wanted), "total_amount": _total(wanted),
                 "added_ids": [str(i) for i in new_ids], "changed_ids": [str(i) for i in changed],
                 "removed_ids": [str(i) for i in removed]},
          device_id=device_id)
    await db.commit()

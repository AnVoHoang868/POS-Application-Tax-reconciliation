"""Opening inventory and machinery of the 01/BK-HTK form: read and replace the list of one (store, as_of_date).

`store_id` comes from the user only. PUT replaces the whole list of the day in ONE transaction:
1. advisory lock on (store, date): two PUTs of the same day run one after the other (last writer wins);
2. unchanged content (same ids and values) returns at once, with no write, no audit and no period check;
3. year lock (`ensure_year_open`, FOR SHARE on the tax profile), taken after the advisory lock so it never inverts the
   finalize order (finalize locks `tax_profiles` first, and nobody else takes this advisory key);
4. ids that already belong to another store or another date are refused (409 DUPLICATE_REQUEST, no detail);
5. delete missing rows, update changed rows, insert new rows, audit, commit.

PUT returns the list it just wrote, built from the request and not re-read from the table: the caller only needs
`tax.manage`, while the stored unit values are stock cost data that belongs to `product.write`.
"""
from __future__ import annotations

import uuid
from dataclasses import dataclass
from datetime import date
from decimal import Decimal
from typing import Any, Iterable, NamedTuple, Optional

from sqlalchemy import delete, select, text
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError, validation_error
from app.db.models.tax import TaxOpeningInventoryItem
from app.modules.tax.service.declarations import WriteContext
from app.modules.tax.service.inputs import MAX_TAX_YEAR, MIN_TAX_YEAR
from app.modules.tax.service.opening_inventory_rules import ItemType, line_amount
from app.modules.tax.service.period_lock import ensure_year_open
from app.services.audit import audit
from app.services.ledger import vn_date

_Item = TaxOpeningInventoryItem
_CLASH = "Mã dòng đã được dùng, hãy tạo mã mới"


class OpeningValues(NamedTuple):
    """The comparable content of a line (everything but the id)."""

    item_name: str
    unit: Optional[str]
    quantity: Decimal
    unit_value: int
    type: ItemType


@dataclass(frozen=True, slots=True)
class OpeningItem:
    """One line of the list, as the service sees it (the API schema converts to this)."""

    id: uuid.UUID
    item_name: str
    unit: Optional[str]
    quantity: Decimal
    unit_value: int
    type: ItemType

    @property
    def values(self) -> OpeningValues:
        return OpeningValues(self.item_name, self.unit, self.quantity, self.unit_value, self.type)


def check_as_of_date(as_of_date: date, today: date) -> None:
    """400 VALIDATION_FAILED for a future date or a year outside the supported tax years."""
    if as_of_date > today:
        raise validation_error("as_of_date", "Ngày chốt không được ở tương lai")
    if not MIN_TAX_YEAR <= as_of_date.year <= MAX_TAX_YEAR:
        raise validation_error("as_of_date", f"Năm phải từ {MIN_TAX_YEAR} đến {MAX_TAX_YEAR}")


def _view(as_of_date: date, items: Iterable[OpeningItem]) -> dict[str, Any]:
    # Same order as the "C" collation of the table: type, then the UTF-8 bytes of the name, then the id
    ordered = sorted(items, key=lambda i: (i.type.value, i.item_name.encode("utf-8"), i.id))
    lines = [{"id": i.id, "item_name": i.item_name, "unit": i.unit, "quantity": i.quantity,
              "unit_value": i.unit_value, "type": i.type, "amount": line_amount(i.quantity, i.unit_value)}
             for i in ordered]
    by_type = {t: sum(line["amount"] for line in lines if line["type"] == t) for t in ItemType}
    return {"as_of_date": as_of_date, "items": lines, "total_inventory": by_type[ItemType.INVENTORY],
            "total_machine": by_type[ItemType.MACHINE], "total_amount": sum(by_type.values())}


def _to_item(row: _Item) -> OpeningItem:
    return OpeningItem(row.id, row.item_name, row.unit, Decimal(row.quantity), int(row.unit_value), ItemType(row.type))


async def _load(db: AsyncSession, store_id: uuid.UUID, as_of_date: date) -> list[_Item]:
    stmt = select(_Item).where(_Item.store_id == store_id, _Item.as_of_date == as_of_date) \
        .execution_options(populate_existing=True)
    return list((await db.execute(stmt)).scalars())


async def get_opening_inventory(db: AsyncSession, store_id: uuid.UUID, as_of_date: date) -> dict[str, Any]:
    """The saved list of the day; an empty list (total 0) when nothing is saved."""
    return _view(as_of_date, [_to_item(row) for row in await _load(db, store_id, as_of_date)])


def _total(rows: dict[uuid.UUID, OpeningValues]) -> int:
    return sum(line_amount(v.quantity, v.unit_value) for v in rows.values())


def _apply_changes(
    db: AsyncSession, store_id: uuid.UUID, as_of_date: date, items: list[OpeningItem],
    existing: dict[uuid.UUID, _Item], changed: set[uuid.UUID],
) -> None:
    """Update the changed rows in place and add the new ones (the caller already issued the deletes)."""
    for item in items:
        if item.id not in existing:
            db.add(_Item(id=item.id, store_id=store_id, as_of_date=as_of_date, item_name=item.item_name,
                         unit=item.unit, quantity=item.quantity, unit_value=Decimal(item.unit_value),
                         type=item.type.value))
        elif item.id in changed:
            row = existing[item.id]
            row.item_name, row.unit, row.quantity = item.item_name, item.unit, item.quantity
            row.unit_value, row.type = Decimal(item.unit_value), item.type.value


def _audit_replace(
    db: AsyncSession, who: tuple[uuid.UUID, uuid.UUID], as_of_date: date, device_id: Optional[str],
    before: dict[uuid.UUID, OpeningValues], wanted: dict[uuid.UUID, OpeningValues],
    ids: tuple[list[uuid.UUID], list[uuid.UUID], list[uuid.UUID]],
) -> None:
    """`who` is (store_id, user_id), `ids` is (added, changed, removed). Counts, totals and ids only: unit values
    never go to the audit log."""
    (store_id, user_id), (added, changed, removed), day = who, ids, as_of_date.isoformat()
    audit(db, store_id=store_id, user_id=user_id, module="TAX", action="OPENING_INVENTORY_UPDATE",
          entity="TaxOpeningInventory", entity_id=day, summary=f"Cập nhật tồn kho đầu kỳ ngày {day}",
          before={"as_of_date": day, "item_count": len(before), "total_amount": _total(before)},
          after={"as_of_date": day, "item_count": len(wanted), "total_amount": _total(wanted),
                 "added_ids": [str(i) for i in added], "changed_ids": [str(i) for i in changed],
                 "removed_ids": [str(i) for i in removed]},
          device_id=device_id)


async def replace_opening_inventory(
    db: AsyncSession, ctx: WriteContext, as_of_date: date, items: list[OpeningItem],
) -> dict[str, Any]:
    """Replace the whole list of (store, as_of_date) and return the list that was written (see module docstring)."""
    store_id, user_id = ctx.user.store_id, ctx.user.id   # read first: commit expires the user
    check_as_of_date(as_of_date, vn_date(ctx.now))
    await db.execute(text("SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))"),
                     {"key": f"tax_opening_inventory:{store_id}:{as_of_date.isoformat()}"})
    existing = {row.id: row for row in await _load(db, store_id, as_of_date)}
    before = {row_id: _to_item(row).values for row_id, row in existing.items()}
    wanted = {item.id: item.values for item in items}
    result = _view(as_of_date, items)
    if before == wanted:
        await db.rollback()  # nothing to write: release the lock
        return result

    await ensure_year_open(db, store_id, as_of_date.year, "Kỳ thuế đã chốt, không sửa được tồn kho đầu kỳ của năm này")
    added = [i for i in wanted if i not in existing]
    if added:
        clash = await db.scalar(select(_Item.id).where(_Item.id.in_(added)).limit(1))  # any store: id only
        if clash is not None:
            raise AppError("DUPLICATE_REQUEST", _CLASH, 409)
    removed = [i for i in existing if i not in wanted]
    changed = [i for i in wanted if i in existing and before[i] != wanted[i]]
    if removed:
        await db.execute(delete(_Item).where(_Item.store_id == store_id, _Item.id.in_(removed)))
    _apply_changes(db, store_id, as_of_date, items, existing, set(changed))
    try:
        await db.flush()
    except IntegrityError:
        await db.rollback()  # lost a race on a primary key held by another store or date
        raise AppError("DUPLICATE_REQUEST", _CLASH, 409) from None
    _audit_replace(db, (store_id, user_id), as_of_date, ctx.device_id, before, wanted, (added, changed, removed))
    await db.commit()
    return result

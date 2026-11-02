"""M6 Bảo hành và tra cứu serial: CHỈ ĐỌC `invoice_details`, `invoices`, `products`, `customers`.

- store_id chỉ lấy từ người dùng đã xác thực; mọi truy vấn lọc theo `invoices.store_id` (InvoiceDetail không có
  store_id nên luôn nối Invoice). Cửa hàng khác = không tồn tại (404 ở chi tiết, rỗng ở tìm kiếm).
- Dòng máy (BR-M6-03): hóa đơn COMPLETED, serial không rỗng, line_type NORMAL hoặc COMBO_CHILD.
- Trạng thái tính lúc truy vấn bằng `rules.compute_status`; lọc theo trạng thái ở SQL dùng cùng ranh giới ngày VN.
- Khách đã xóa mềm: vẫn trả tên nhưng `phone = null`, và nhánh tìm theo SĐT KHÔNG khớp khách đã xóa (SEC-M6-02).
- Không ghi bảng, không OperationHistory, không idempotency (BR-M6-01).
"""
from __future__ import annotations

import uuid
from datetime import date, datetime
from typing import Any, Mapping, Optional

from sqlalchemy import Select, and_, false, func, literal, literal_column, select, tuple_, union_all
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import aliased

from app.core.db_snapshot import begin_snapshot
from app.core.errors import not_found, validation_error
from app.core.pagination import decode_time_id_cursor, encode_time_id_cursor
from app.db.enum import InvoiceLineType, InvoiceStatus
from app.db.models.customer import Customer
from app.db.models.invoice import Invoice, InvoiceDetail
from app.db.models.product import Product
from app.db.models.user import User
from app.modules.warranty.rules import (
    MATCH_PRIORITY, MatchType, WarrantyStatus, compute_status, date_plus, normalize_query, parse_date_param,
    parse_status_param, phone_from_query, serial_variants,
)
from app.modules.warranty.schemas import (
    CustomerRef, WarrantyItem, WarrantyPage, WarrantySearchItem, WarrantySearchPage,
)
from app.services.ledger import vn_date, vn_day_start_utc, vn_next_day_start_utc

_PRIORITY_TO_MATCH = {v: k for k, v in MATCH_PRIORITY.items()}
_COMBO_PARENT = aliased(InvoiceDetail, name="combo_parent")
_COMBO_PARENT_PRODUCT = aliased(Product, name="combo_parent_product")
_NOT_FOUND_MESSAGE = "Không tìm thấy thiết bị."

# Cột đọc theo NHÃN (row._mapping), không theo vị trí
_COLUMNS = (
    InvoiceDetail.id.label("detail_id"), InvoiceDetail.invoice_id.label("invoice_id"),
    Invoice.invoice_code.label("invoice_code"), Invoice.completed_at.label("sold_at"),
    InvoiceDetail.product_id.label("product_id"), Product.name.label("product_name"), Product.sku.label("sku"),
    InvoiceDetail.serial_number.label("serial"), InvoiceDetail.line_type.label("line_type"),
    _COMBO_PARENT_PRODUCT.name.label("parent_name"), InvoiceDetail.quantity.label("quantity"),
    InvoiceDetail.returned_quantity.label("returned_quantity"), InvoiceDetail.warranty_days.label("warranty_days"),
    InvoiceDetail.warranty_start_date.label("start_date"), InvoiceDetail.warranty_end_date.label("end_date"),
    Customer.id.label("customer_id"), Customer.name.label("customer_name"), Customer.phone.label("customer_phone"),
    Customer.is_deleted.label("customer_deleted"),
)


# ---------------------------------------------------------------------------------------------
# Điều kiện và câu lệnh (hàm thuần, không chạm DB: test dùng để EXPLAIN đúng câu lệnh thật)
# ---------------------------------------------------------------------------------------------
def _line_conditions(store_id: uuid.UUID) -> list:
    return [
        Invoice.store_id == store_id,
        Invoice.status == InvoiceStatus.COMPLETED.value,
        Invoice.completed_at.is_not(None),
        InvoiceDetail.serial_number.is_not(None),
        InvoiceDetail.serial_number != "",
        InvoiceDetail.line_type.in_([InvoiceLineType.NORMAL.value, InvoiceLineType.COMBO_CHILD.value]),
    ]


def _status_conditions(status: WarrantyStatus, today: date) -> list:
    """Ranh giới như mục 4.6 của spec; ba trạng thái theo ngày đều kèm `returned_quantity < quantity`."""
    end = InvoiceDetail.warranty_end_date
    not_returned = InvoiceDetail.returned_quantity < InvoiceDetail.quantity
    if status is WarrantyStatus.RETURNED:
        return [InvoiceDetail.returned_quantity >= InvoiceDetail.quantity]
    if status is WarrantyStatus.NO_WARRANTY:
        return [not_returned, end.is_(None)]
    start_today = vn_day_start_utc(today)
    plus31 = date_plus(today, 31)
    start_plus31 = vn_day_start_utc(plus31) if plus31 is not None else None
    if status is WarrantyStatus.ACTIVE:
        return [not_returned, end >= start_plus31] if start_plus31 is not None else [false()]
    if status is WarrantyStatus.EXPIRING:
        conds = [not_returned, end >= start_today]
        if start_plus31 is not None:
            conds.append(end < start_plus31)
        return conds
    return [not_returned, end < start_today]  # EXPIRED


def _date_conditions(date_from: Optional[date], date_to: Optional[date]) -> list:
    conds = []
    if date_from is not None:
        conds.append(Invoice.completed_at >= vn_day_start_utc(date_from))
    if date_to is not None:
        conds.append(Invoice.completed_at < vn_next_day_start_utc(date_to))  # chặn ở cận datetime, không OverflowError
    return conds


def _match_subquery(store_id: uuid.UUID, query: str):
    """Hợp ba phép khớp (serial, mã hóa đơn, SĐT khách chưa xóa), mỗi dòng một lần với ưu tiên nhỏ nhất."""
    def ids(priority: MatchType) -> Select:
        return (select(InvoiceDetail.id.label("id"), literal_column(str(MATCH_PRIORITY[priority])).label("prio"))
                .select_from(InvoiceDetail).join(Invoice, Invoice.id == InvoiceDetail.invoice_id)
                .where(Invoice.store_id == store_id))

    parts = [
        ids(MatchType.SERIAL).where(func.lower(InvoiceDetail.serial_number).in_(
            [func.lower(literal(v)) for v in serial_variants(query)])),
        ids(MatchType.INVOICE_CODE).where(func.lower(Invoice.invoice_code) == func.lower(literal(query))),
    ]
    phone = phone_from_query(query)
    if phone is not None:  # khách đã xóa mềm không khớp theo SĐT; điều kiện khớp chỉ mục uq_customers_store_phone
        parts.append(ids(MatchType.PHONE).join(Customer, Customer.id == Invoice.customer_id)
                     .where(Customer.store_id == store_id, Customer.phone == phone, Customer.is_deleted.is_(False)))
    matches = union_all(*parts).subquery()
    return (select(matches.c.id.label("id"), func.min(matches.c.prio).label("prio"))
            .group_by(matches.c.id).subquery())


def _join_details(stmt: Select, store_id: uuid.UUID) -> Select:
    """Nối hóa đơn, sản phẩm, khách (cùng cửa hàng) và dòng combo cha. Mọi nối ngoài đều theo khóa chính."""
    return (
        stmt
        .join(Invoice, Invoice.id == InvoiceDetail.invoice_id)
        .join(Product, Product.id == InvoiceDetail.product_id)
        .outerjoin(Customer, and_(Customer.id == Invoice.customer_id, Customer.store_id == store_id))
        .outerjoin(_COMBO_PARENT, _COMBO_PARENT.id == InvoiceDetail.parent_detail_id)
        .outerjoin(_COMBO_PARENT_PRODUCT, _COMBO_PARENT_PRODUCT.id == _COMBO_PARENT.product_id)
    )


def page_statement(store_id: uuid.UUID, conds: list, *, limit: int, after: Optional[tuple] = None,
                   matches=None) -> Select:
    """Câu lệnh lấy một trang (limit + 1 dòng để biết còn trang sau), sắp (sold_at, id) giảm dần."""
    stmt = _join_details(select(*_COLUMNS).select_from(InvoiceDetail), store_id)
    if matches is not None:
        stmt = stmt.join(matches, matches.c.id == InvoiceDetail.id).add_columns(matches.c.prio.label("prio"))
    page_conds = list(conds)
    if after is not None:
        page_conds.append(tuple_(Invoice.completed_at, InvoiceDetail.id) < tuple_(*after))
    return stmt.where(*page_conds).order_by(Invoice.completed_at.desc(), InvoiceDetail.id.desc()).limit(limit + 1)


def search_statement(store_id: uuid.UUID, query: str, *, limit: int, after: Optional[tuple] = None) -> Select:
    return page_statement(store_id, _line_conditions(store_id), limit=limit, after=after,
                          matches=_match_subquery(store_id, query))


def list_conditions(store_id: uuid.UUID, *, status: Optional[WarrantyStatus], date_from: Optional[date],
                    date_to: Optional[date], today: date) -> list:
    conds = _line_conditions(store_id) + _date_conditions(date_from, date_to)
    if status is not None:
        conds += _status_conditions(status, today)
    return conds


def list_statement(store_id: uuid.UUID, *, status: Optional[WarrantyStatus] = None, date_from: Optional[date] = None,
                   date_to: Optional[date] = None, today: date, limit: int, after: Optional[tuple] = None) -> Select:
    conds = list_conditions(store_id, status=status, date_from=date_from, date_to=date_to, today=today)
    return page_statement(store_id, conds, limit=limit, after=after)


# ---------------------------------------------------------------------------------------------
# Ánh xạ và phân trang
# ---------------------------------------------------------------------------------------------
def _item_data(row: Mapping[str, Any], now: datetime) -> dict:
    status, days = compute_status(quantity=row["quantity"], returned_quantity=row["returned_quantity"],
                                  warranty_end_date=row["end_date"], now=now)
    customer = None
    if row["customer_id"] is not None:
        deleted = bool(row["customer_deleted"])
        # SEC-M6-02: khách đã xóa mềm chỉ lộ tên, không lộ SĐT
        customer = CustomerRef(id=row["customer_id"], name=row["customer_name"],
                               phone=None if deleted else row["customer_phone"], is_deleted=deleted)
    is_child = row["line_type"] == InvoiceLineType.COMBO_CHILD.value
    return dict(
        invoice_detail_id=row["detail_id"], invoice_id=row["invoice_id"], invoice_code=row["invoice_code"],
        sold_at=row["sold_at"], product_id=row["product_id"], product_name=row["product_name"], sku=row["sku"],
        serial=row["serial"], line_type=row["line_type"],
        combo_parent_product_name=row["parent_name"] if is_child else None,
        quantity=row["quantity"], returned_quantity=row["returned_quantity"], warranty_days=row["warranty_days"],
        warranty_start_date=row["start_date"], warranty_end_date=row["end_date"], status=status, days_remaining=days,
        customer=customer)


async def _paginate(db: AsyncSession, store_id: uuid.UUID, conds: list, *, limit: int, after: Optional[tuple],
                    matches=None) -> tuple[list[Mapping[str, Any]], Optional[str], int]:
    """(các dòng của trang, next_cursor, total) trong cùng một ảnh chụp; dùng chung cho danh sách và tìm kiếm."""
    count = select(func.count()).select_from(InvoiceDetail).join(Invoice, Invoice.id == InvoiceDetail.invoice_id)
    if matches is not None:
        count = count.join(matches, matches.c.id == InvoiceDetail.id)
    await begin_snapshot(db)
    total = int(await db.scalar(count.where(*conds)) or 0)
    rows = [r._mapping for r in (await db.execute(
        page_statement(store_id, conds, limit=limit, after=after, matches=matches))).all()]
    next_cursor = None
    if len(rows) > limit:
        rows = rows[:limit]
        next_cursor = encode_time_id_cursor(rows[-1]["sold_at"], rows[-1]["detail_id"])
    return rows, next_cursor, total


class WarrantyService:
    @staticmethod
    async def get(db: AsyncSession, user: User, detail_id: uuid.UUID, *, now: datetime) -> WarrantyItem:
        store_id = user.store_id
        stmt = _join_details(select(*_COLUMNS).select_from(InvoiceDetail), store_id).where(
            InvoiceDetail.id == detail_id, *_line_conditions(store_id))
        row = (await db.execute(stmt)).first()
        if row is None:
            raise not_found(_NOT_FOUND_MESSAGE)
        return WarrantyItem(**_item_data(row._mapping, now))

    @staticmethod
    async def list_items(db: AsyncSession, user: User, *, status: Optional[str], date_from: Optional[str],
                         date_to: Optional[str], limit: int, cursor: Optional[str], now: datetime) -> WarrantyPage:
        store_id = user.store_id
        status_filter = parse_status_param(status)
        d_from, d_to = parse_date_param(date_from, "from"), parse_date_param(date_to, "to")
        if d_from is not None and d_to is not None and d_from > d_to:
            raise validation_error("to", "to must be on or after from")
        after = decode_time_id_cursor(cursor)
        conds = list_conditions(store_id, status=status_filter, date_from=d_from, date_to=d_to, today=vn_date(now))
        rows, next_cursor, total = await _paginate(db, store_id, conds, limit=limit, after=after)
        return WarrantyPage(items=[WarrantyItem(**_item_data(r, now)) for r in rows],
                            next_cursor=next_cursor, total=total)

    @staticmethod
    async def search(db: AsyncSession, user: User, *, q: Optional[str], limit: int, cursor: Optional[str],
                     now: datetime) -> WarrantySearchPage:
        store_id = user.store_id
        query = normalize_query(q)
        after = decode_time_id_cursor(cursor)
        rows, next_cursor, total = await _paginate(
            db, store_id, _line_conditions(store_id), limit=limit, after=after,
            matches=_match_subquery(store_id, query))
        items = [WarrantySearchItem(**_item_data(r, now), match_type=_PRIORITY_TO_MATCH[int(r["prio"])])
                 for r in rows]
        return WarrantySearchPage(items=items, next_cursor=next_cursor, total=total)

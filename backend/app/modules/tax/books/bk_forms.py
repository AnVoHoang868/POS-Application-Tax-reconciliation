"""Notification forms of TT18: 01/BK-STK (payment accounts and e-wallets) and 01/BK-HTK (stock, machines).

Both layouts come from OCR text with the column codes inferred from their order (m11-forms 5.1, 5.2, questions
P10, P11), so every column is "assumed". 01/BK-HTK is a ONE-TIME transition list (ND68 Dieu 18.4: stock and machines at
31/12/2025 when a household moves to profit-based PIT), not a periodic report.
"""
from __future__ import annotations

from datetime import date
from decimal import Decimal

from app.db.enum import AccountStatus
from app.modules.tax.books.codes import BookCode
from app.modules.tax.books.common import SIGNATURE_NOTE
from app.modules.tax.books.types import (
    COLUMN_ASSUMED, DATA, KIND_MONEY, KIND_QTY, SECTION, SUBTOTAL, TOTAL, Book, BookContext, Column, Row, row,
)
from app.modules.tax.collector.books_types import (
    OpeningInventoryBook, OpeningInventoryRow, OpeningItemType, OpeningTotals, PaymentAccountRow,
)
from app.modules.tax.engine.rounding import round_half_up

_A = COLUMN_ASSUMED
_NO_TOTALS = OpeningTotals(Decimal(0), 0)
STK_COLUMNS = (
    Column("stt", "STT", "[03]", source=_A),
    Column("location_name", "Tên địa điểm kinh doanh", "[04]", source=_A),
    Column("location_code", "Mã địa điểm kinh doanh", "[05]", source=_A),
    Column("account_number", "Số tài khoản ngân hàng / số hiệu ví điện tử", "[06]", source=_A),
    Column("holder", "Tên chủ tài khoản", "[07]", source=_A),
    Column("bank_name", "Mở tại tổ chức cung ứng dịch vụ thanh toán", "[08]", source=_A),
    Column("status", "Trạng thái tài khoản", "[09]", source=_A),
)
HTK_COLUMNS = (
    Column("stt", "STT", "[03]", source=_A),
    Column("description", "Hàng tồn kho, máy móc, thiết bị", "[04]", source=_A),
    Column("unit", "Đơn vị tính", "[05]", source=_A),
    Column("quantity", "Tồn kho: số lượng", "[06]", KIND_QTY, _A),
    Column("value", "Tồn kho: giá trị", "[07]", KIND_MONEY, _A),
)
ACCOUNT_STATUS_LABELS = {
    AccountStatus.ACTIVE: "Khai lần đầu", AccountStatus.INACTIVE: "Ngừng hoạt động", AccountStatus.CLOSED: "Đóng tài khoản",
}
_SECTIONS = (
    (OpeningItemType.INVENTORY, "I. Hàng hóa, sản phẩm tồn kho", "[08], [09]"),
    (OpeningItemType.MACHINE, "II. Máy móc, thiết bị", "[10], [11]"),
)


def build_bk_stk(ctx: BookContext, accounts: tuple[PaymentAccountRow, ...]) -> Book:
    store = ctx.store
    rows: list[Row] = [
        row(DATA, stt=str(n), location_name=store.name, location_code=store.location_code or "",
            account_number=item.account_number or "", holder=item.holder or "", bank_name=item.bank_name or "",
            status=ACCOUNT_STATUS_LABELS.get(item.status, item.status))
        for n, item in enumerate(accounts, start=1)]
    return Book(code=BookCode.BK_STK, title="Bảng kê thông báo số tài khoản, số hiệu ví điện tử (01/BK-STK)",
                form_ref="01/BK-STK", columns=STK_COLUMNS, rows=rows, context=ctx,
                notes=("Tài khoản đang hoạt động ghi \"Khai lần đầu\"; chọn lại \"Thay đổi thông tin\" khi cần.",
                       "Số tài khoản in đầy đủ để người nộp thuế khai; không ghi vào nhật ký hệ thống.",
                       SIGNATURE_NOTE))


def _section_rows(items: list[OpeningInventoryRow]) -> list[Row]:
    return [row(DATA, stt=str(n), description=item.item_name, unit=item.unit or "", quantity=item.quantity,
                value=round_half_up(item.quantity * item.unit_value))
            for n, item in enumerate(items, start=1)]


def build_bk_htk(ctx: BookContext, data: OpeningInventoryBook) -> Book:
    """One block per as-of date that has listed rows; subtotals come from `data.totals` (exact when rows are cut)."""
    groups: dict[date, dict[OpeningItemType, list[OpeningInventoryRow]]] = {}
    for item in data.rows:   # one pass: rows arrive ordered by date, type, name
        groups.setdefault(item.as_of_date, {}).setdefault(item.type, []).append(item)
    rows: list[Row] = []
    for as_of, by_type in groups.items():
        rows.append(row(SECTION, description=f"Tồn kho, máy móc, thiết bị tại ngày {as_of.isoformat()}"))
        grand_qty, grand_value = Decimal(0), 0
        for kind, title, codes in _SECTIONS:
            total = data.totals.get((as_of, kind), _NO_TOTALS)
            rows += [row(SECTION, description=title), *_section_rows(by_type.get(kind, [])),
                     row(SUBTOTAL, description=f"Tổng cộng {title.split('.')[0]} {codes}", quantity=total.quantity,
                         value=total.value)]
            grand_qty += total.quantity
            grand_value += total.value
        rows.append(row(TOTAL, description="Tổng cộng chung [12], [13]", quantity=grand_qty, value=grand_value))
    return Book(code=BookCode.BK_HTK, title="Bảng kê hàng tồn kho, máy móc, thiết bị (01/BK-HTK)", form_ref="01/BK-HTK",
                columns=HTK_COLUMNS, rows=rows, context=ctx, truncated=data.truncated,
                notes=("Bảng kê chuyển tiếp một lần (Nghị định 68, Điều 18.4): giá trị tồn kho, máy móc, thiết bị tại "
                       "31/12/2025 khi chuyển sang tính thuế TNCN theo lợi nhuận; không phải bảng kê định kỳ.",
                       SIGNATURE_NOTE))

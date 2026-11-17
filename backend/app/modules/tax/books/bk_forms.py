"""Notification forms of TT18: 01/BK-STK (payment accounts and e-wallets) and 01/BK-HTK (stock, machines).

Both layouts come from OCR text with the column codes inferred from their order (m11-forms 5.1, 5.2, questions
P10, P11), so every column is "assumed". 01/BK-HTK is a ONE-TIME transition list (ND68 Dieu 18.4: stock and machines at
31/12/2025 when a household moves to profit-based PIT), not a periodic report.
"""
from __future__ import annotations

from app.db.enum import AccountStatus
from app.modules.tax.books.codes import BookCode
from app.modules.tax.books.common import SIGNATURE_NOTE
from app.modules.tax.books.types import (
    COLUMN_ASSUMED, DATA, KIND_MONEY, KIND_QTY, SECTION, SUBTOTAL, TOTAL, Book, BookContext, Column, Row, row,
)
from app.modules.tax.collector.books_types import OpeningInventoryRow, OpeningItemType, PaymentAccountRow
from app.modules.tax.engine.rounding import round_half_up

_A = COLUMN_ASSUMED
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


def _section_rows(items: list[OpeningInventoryRow], first_no: int) -> tuple[list[Row], int, int]:
    rows: list[Row] = []
    qty_total = value_total = 0
    for n, item in enumerate(items, start=first_no):
        value = round_half_up(item.quantity * item.unit_value)
        rows.append(row(DATA, stt=str(n), description=item.item_name, unit=item.unit or "", quantity=item.quantity,
                        value=value))
        value_total += value
        qty_total += item.quantity
    return rows, qty_total, value_total


def build_bk_htk(ctx: BookContext, items: tuple[OpeningInventoryRow, ...]) -> Book:
    rows: list[Row] = []
    grand_qty = grand_value = 0
    for as_of in sorted({i.as_of_date for i in items}):
        rows.append(row(SECTION, description=f"Tồn kho, máy móc, thiết bị tại ngày {as_of.isoformat()}"))
        for kind, title, codes in _SECTIONS:
            part, qty, value = _section_rows([i for i in items if i.as_of_date == as_of and i.type == kind], 1)
            rows += [row(SECTION, description=title), *part,
                     row(SUBTOTAL, description=f"Tổng cộng {title.split('.')[0]} {codes}", quantity=qty, value=value)]
            grand_qty += qty
            grand_value += value
        rows.append(row(TOTAL, description="Tổng cộng chung [12], [13]", quantity=grand_qty, value=grand_value))
        grand_qty = grand_value = 0
    return Book(code=BookCode.BK_HTK, title="Bảng kê hàng tồn kho, máy móc, thiết bị (01/BK-HTK)", form_ref="01/BK-HTK",
                columns=HTK_COLUMNS, rows=rows, context=ctx,
                notes=("Bảng kê chuyển tiếp một lần (Nghị định 68, Điều 18.4): giá trị tồn kho, máy móc, thiết bị tại "
                       "31/12/2025 khi chuyển sang tính thuế TNCN theo lợi nhuận; không phải bảng kê định kỳ.",
                       SIGNATURE_NOTE))

"""Pure mapping between the neutral `einvoice.v2` document and SePay JSON (ADR-M11-0002 3.4, 4.3-4.7).

Request side: `build_create_body`, `build_adjust_body`, `build_replace_body`. Response side: `parse_accepted`,
`parse_check`, `parse_lookup`, `classify_error`. No I/O, no clock: the moment of sending comes from `ctx.sent_at`.

Points the SePay documentation leaves open are collected in the constants below and marked [XÁC MINH]; each has one
place to change when SePay answers (questions Q-S12, Q-S13, Q-S17 of the ADR).
"""
from __future__ import annotations

import base64
import binascii
from datetime import datetime, timezone
from decimal import Decimal, InvalidOperation
from typing import Any, Optional

from app.modules.tax.einvoice.documents import SCHEMA, late_issue_note
from app.modules.tax.engine.codes import VAT_REDUCTION_LAST_DAY
from app.modules.tax.einvoice.http_provider import valid_ref
from app.modules.tax.einvoice.provider import (
    CheckResult, FileOut, ProviderAccountBlocked, ProviderContext, ProviderOk, ProviderPending, ProviderRejected,
    ProviderTransient, ProviderUnknown,
)
from app.services.ledger import VN_TZ

UNREADABLE = "Phản hồi của nhà cung cấp không đọc được"
NOTES_LIMIT = 255                      # [XÁC MINH] Q-S17: length limit of `notes`
LINE_TYPE_GOODS = 1
LINE_TYPE_TRADE_DISCOUNT = 3
LINE_TYPE_INFO = 4
# Verified on sandbox 2026-11-23: `notes` of create is internal and NOT printed in the invoice XML; a line_type 4 line (only
# item_name, no money) is printed and accepted by create. Text that must appear on the invoice (the 20% VAT reduction
# note, the late-issue note) therefore goes into line_type 4 lines.
INFO_LINE_LIMIT = 200                  # PosTax cap per info line: the SePay limit of item_name is unknown
# [XÁC MINH] Q-S17: does `replace` accept line_type 4 lines? The documentation lists the type but says nothing for replace.
REPLACE_INFO_LINES = True
# [XÁC MINH] Q-S17: does `adjust` accept line_type 4 lines? (all-zero lines are ignored, at least one non-zero line is needed).
# Verified on sandbox 2026-11-23: a decrease adjustment with an extra line_type 4 line is accepted and issued.
ADJUST_INFO_LINES = True
FALLBACK_CODE = "SP{number:03d}"       # item_code of a goods line whose product has no SKU
# Verified on sandbox 2026-11-20 (Q-S12): `buyer` is required and {} counts as missing; type+name is accepted. None = omit key.
RETAIL_BUYER: Optional[dict[str, Any]] = {"type": "personal", "name": "Khách lẻ"}
# [XÁC MINH] Q-S13: sign of the amounts. Adjustment ("decrease") lines go as positive numbers (the type gives the
# direction) and trade-discount lines (type 3) as positive numbers; flip here if SePay wants the opposite.
ADJUST_AMOUNTS_POSITIVE = True
DISCOUNT_AMOUNTS_POSITIVE = True
# [XÁC MINH] Q-S13: template 2 (sales invoice) ignores tax_rate; send -2 (no VAT declared) on every goods line when True.
SEND_TAX_RATE = False
NO_TAX_RATE = -2
DISCOUNT_LABELS = {"VOUCHER": "Chiết khấu voucher", "MANUAL": "Chiết khấu giảm giá", "LOYALTY": "Chiết khấu điểm tích lũy"}
ISSUED_STATUSES = {"issued", "adjusted", "replaced"}
DATE_INVALID_CODES = {"ISSUED_DATE_INVALID", "INVALID_ISSUED_DATE"}
VALIDATION_CODES = {"VALIDATION_ERROR", "INVALID_IS_DRAFT_TYPE", "INVALID_ADJUSTMENT_TYPE", "REFERENCE_CODE_REQUIRED",
                    "SELLER_STORE_NOT_FOUND", "SELLER_STORE_INACTIVE"}
OUR_BUG_CODES = {"INVALID_IS_DRAFT_TYPE", "REFERENCE_CODE_REQUIRED"}      # the request PosTax built is wrong: log ERROR
# SePay spells it "USERD": both spellings are accepted.
ACCOUNT_CODES = {
    "REGISTRATION_NOT_COMPLETE": "REGISTRATION_INCOMPLETE",
    "BILLING_IS_UNPAID": "BILLING_UNPAID",
    "QUOTA_HAS_BEEN_USERD_UP": "QUOTA_EXHAUSTED",
    "QUOTA_HAS_BEEN_USED_UP": "QUOTA_EXHAUSTED",
    "REGISTRATION_NOT_TAX_APPROVED": "NOT_TAX_APPROVED",
    "INVOICE_DATE_BEFORE_TAX_APPROVAL": "NOT_TAX_APPROVED",
    "EINVOICE_ACCOUNT_NOT_FOUND": "ACCOUNT_NOT_FOUND",
}
EXISTED_CODE = "EINVOICE_DOCUMENT_EXISTED"
# SePay does not know the invoice an adjustment/replacement points to (e.g. it was issued outside SePay): FAILED with advice.
INVALID_ORIGIN_CODE = "INVALID_ORIGIN_INVOICE"
INVALID_ORIGIN_MESSAGE = ("SePay không nhận ra hóa đơn gốc của phiếu điều chỉnh (có thể hóa đơn gốc không lập qua SePay). "
                          "Hãy kiểm tra hóa đơn gốc trên my.sepay.vn và lập điều chỉnh thủ công tại đó, rồi liên hệ hỗ trợ.")
# `Failed` of an asynchronous document has no error code, only a message (Q-S05): matched by wording.
UNKNOWN_MARKER = "chưa xác nhận"
QUOTA_MARKERS = ("hạn ngạch", "quota", "hết lượt")                       # [XÁC MINH] Q-S05: exact wording
MESSAGE_LIMIT = 500
MAX_FILE_BYTES = 5 * 1024 * 1024


class MappingError(ValueError):
    """The neutral document cannot be turned into a SePay body (a PosTax bug or an unsupported schema)."""


class ConfigIncomplete(ValueError):
    """The store configuration lacks what SePay needs (account, template, series): retried until fixed."""


# --- small helpers ---------------------------------------------------------------------------------------------------

"""đổi chuỗi thời gian của SePay sang UTC"""
def moment(value: Any) -> Optional[datetime]:
    """UTC datetime of an ISO or `YYYY-MM-DD HH:mm:ss` string; a value without zone is Vietnam local time."""
    if not isinstance(value, str) or not value.strip():
        return None
    try:
        parsed = datetime.fromisoformat(value.strip().replace(" ", "T", 1).replace("Z", "+00:00"))
    except ValueError:
        return None
    return (parsed if parsed.tzinfo else parsed.replace(tzinfo=VN_TZ)).astimezone(timezone.utc)


"""đổi số tiền SePay trả về thành số nguyên VNĐ"""
def money(value: Any) -> Optional[int]:
    """Whole VND from a number or a string such as "100000" or "100000.00". None when the field is absent. Raises
    `ValueError` when it is present but unreadable (the caller answers `ProviderTransient`)."""
    if value is None:
        return None
    if isinstance(value, bool) or not isinstance(value, (int, str, float)):
        raise ValueError("money")
    try:
        return int(Decimal(str(value)))
    except (InvalidOperation, ValueError):
        raise ValueError("money") from None


# document_type of the SePay invoice list (verified/documented 2026-11-23): 1 draft, 2 new, 3 deleted, 4 replacement,
# 5 replaced, 6 increase adjustment, 7 decrease adjustment, 8 information adjustment, 9 increase/decrease adjustment,
# 10 adjusted original. The list gives a decrease adjustment a POSITIVE total_amount, so the sign comes from the type.
DOC_EXCLUDED = {1, 3, 5}               # draft, deleted, replaced (its replacement counts)
DOC_POSITIVE = {2, 4, 6, 10}           # 10: an adjusted original still counts in full; the adjustment counts on its own
DOC_NEGATIVE = {7}
DOC_NO_AMOUNT = {8}                    # information-only adjustment: no money
# [XÁC MINH] type 9 (increase/decrease): the direction is not in the type; the sign SePay gives is kept.


"""xác định dấu của hóa đơn lập tay theo loại chứng từ"""
def signed_manual_total(document_type: Optional[int], total: int) -> Optional[int]:
    """Amount a hand-made SePay document adds to the quarter total, or None when it adds nothing / is not counted.
    An unknown or missing type keeps the sign SePay gave."""
    if document_type in DOC_EXCLUDED or document_type in DOC_NO_AMOUNT:
        return None
    if document_type in DOC_POSITIVE:
        return abs(total)
    if document_type in DOC_NEGATIVE:
        return -abs(total)
    return total


"""lấy chuỗi, không phải chuỗi thì để rỗng"""
def _text(value: Any) -> str:
    return value if isinstance(value, str) else ""


"""lấy phần data trong phản hồi"""
def data_of(body: Optional[dict[str, Any]]) -> dict[str, Any]:
    inner = (body or {}).get("data")
    return inner if isinstance(inner, dict) else (body or {})


"""lấy mã lỗi và thông báo lỗi"""
def error_of(status: int, body: Optional[dict[str, Any]]) -> tuple[str, str]:
    """(code, message) of an error answer: `{"error": {"code", "message"}}` or flat `{"code", "message"}`."""
    source = (body or {}).get("error")
    source = source if isinstance(source, dict) else (body or {})
    code = _text(source.get("code")) or f"HTTP_{status}"
    message = _text(source.get("message")) or f"Nhà cung cấp trả HTTP {status}"
    return code, message[:MESSAGE_LIMIT]


# --- request bodies --------------------------------------------------------------------------------------------------

"""lấy ngày lập hóa đơn (ngày gửi)"""
def issued_date(ctx: ProviderContext) -> str:
    if ctx.sent_at is None:
        raise ValueError("ProviderContext.sent_at là bắt buộc để dựng issued_date")
    return ctx.sent_at.astimezone(VN_TZ).strftime("%Y-%m-%d %H:%M:%S")


"""đổi số lượng sang dạng SePay nhận"""
def _quantity(raw: Any) -> int | float:
    value = Decimal(str(raw))
    rounded = value.quantize(Decimal("0.01"))
    if rounded != value:
        raise MappingError(f"Số lượng {raw} có quá 2 chữ số thập phân")
    return int(rounded) if rounded == rounded.to_integral_value() else float(rounded)


"""tạo mã hàng, SePay không nhận mã rỗng"""
def item_code_of(line: dict[str, Any], number: int) -> str:
    """SePay rejects an empty `item_code` on goods lines (400, sandbox 2026-11-23). A product without SKU gets
    `SP<line number>`: the neutral document carries no product id, so a code stable per product is not available here;
    the line number is stable per document (a resend builds the same body), which is all SePay needs."""
    code = line.get("item_code")
    code = code.strip() if isinstance(code, str) else ""
    return code or FALLBACK_CODE.format(number=number)


"""đổi một dòng hàng sang tên trường của SePay"""
def _line_item(line: dict[str, Any], number: int, positive: bool) -> dict[str, Any]:
    sign = (lambda n: abs(n)) if positive else (lambda n: n)
    item = {
        "line_number": number, "line_type": LINE_TYPE_GOODS, "item_code": item_code_of(line, number),
        "item_name": line["name"], "unit": line.get("unit") or "", "quantity": _quantity(abs(Decimal(str(line["quantity"])))),
        "unit_price": abs(int(line["unit_price"])),
        "before_discount_and_tax_amount": sign(int(line["gross_amount"])),
        "discount_amount": sign(int(line.get("discount_amount") or 0)),
    }
    if SEND_TAX_RATE:
        item["tax_rate"] = NO_TAX_RATE
    return item


"""tạo danh sách dòng hàng, thêm dòng chiết khấu"""
def _items(doc: dict[str, Any], *, adjust: bool) -> list[dict[str, Any]]:
    positive = ADJUST_AMOUNTS_POSITIVE and adjust
    items = [_line_item(line, number, positive) for number, line in enumerate(doc["lines"], start=1)]
    for discount in doc.get("invoice_discounts") or ():
        amount = int(discount["amount"])
        items.append({
            "line_number": len(items) + 1, "line_type": LINE_TYPE_TRADE_DISCOUNT,
            "item_name": DISCOUNT_LABELS.get(discount["type"], "Chiết khấu"),
            "before_discount_and_tax_amount": abs(amount) if DISCOUNT_AMOUNTS_POSITIVE else -abs(amount),
            "discount_amount": 0})
    return items


"""cắt ghi chú dài thành nhiều đoạn"""
def info_texts(text: Optional[str]) -> list[str]:
    """Split a note into pieces of at most `INFO_LINE_LIMIT` characters, preferably at a space."""
    rest = (text or "").strip()
    pieces: list[str] = []
    while rest:
        if len(rest) <= INFO_LINE_LIMIT:
            pieces.append(rest)
            break
        cut = rest.rfind(" ", 0, INFO_LINE_LIMIT + 1)
        cut = cut if cut > 0 else INFO_LINE_LIMIT
        pieces.append(rest[:cut].rstrip())
        rest = rest[cut:].lstrip()
    return pieces


"""tạo các dòng chữ in trên hóa đơn, không tính tiền"""
def _info_items(texts: list[Optional[str]], first_number: int) -> list[dict[str, Any]]:
    """line_type 4 lines (printed text, no money): they change neither `total_amount` nor the sum of the lines."""
    pieces = [piece for text in texts for piece in info_texts(text)]
    return [{"line_number": first_number + index, "line_type": LINE_TYPE_INFO, "item_name": piece}
            for index, piece in enumerate(pieces)]


"""ghép các ghi chú nội bộ"""
def _notes(parts: list[Optional[str]]) -> str:
    return "; ".join(part for part in parts if part)[:NOTES_LIMIT]


"""ghi chú lập hóa đơn trễ"""
def _late_note(doc: dict[str, Any], ctx: ProviderContext) -> Optional[str]:
    sold_at = datetime.fromisoformat(doc["sold_at"])
    return late_issue_note(sold_at, ctx.sent_at, doc.get("pos_invoice_code", ""))   # sent_at checked by issued_date


"""ghi chú giảm thuế GTGT nếu còn hiệu lực"""
def _vat_note(doc: dict[str, Any], ctx: ProviderContext) -> Optional[str]:
    """The reduction note, unless the invoice is dated after the reduction ended: a sale made on 31/12 but sent in the
    new year carries the sending date, so it must not say it was reduced."""
    note = doc.get("vat_reduction_note")
    if note and ctx.sent_at is not None and ctx.sent_at.astimezone(VN_TZ).date() > VAT_REDUCTION_LAST_DAY:
        return None
    return note


"""phần đầu chung của yêu cầu: tài khoản, mẫu, ký hiệu, mã tham chiếu"""
def _header(ctx: ProviderContext, reference_code: str) -> dict[str, Any]:
    if not (ctx.provider_account_id and ctx.template_code and ctx.invoice_series):
        raise ConfigIncomplete("Cửa hàng chưa chọn tài khoản, mẫu và ký hiệu hóa đơn SePay")
    header: dict[str, Any] = {
        "provider_account_id": ctx.provider_account_id, "template_code": ctx.template_code,
        "invoice_series": ctx.invoice_series, "reference_code": reference_code, "issued_date": issued_date(ctx),
        "currency": "VND", "is_draft": False}
    if ctx.seller_store_xid:
        header["seller_store_xid"] = ctx.seller_store_xid
    return header


"""kiểm tra đúng phiên bản nội dung hóa đơn"""
def _require_v2(doc: dict[str, Any]) -> None:
    if doc.get("schema") != SCHEMA:
        raise MappingError("PAYLOAD_SCHEMA_UNSUPPORTED")


"""đổi thông tin người mua sang dạng SePay"""
def _provider_buyer(buyer: dict[str, Any]) -> dict[str, Any]:
    """Buyer block in SePay's shape. With a `contact_name` the person buying is `name` and the company goes to
    `legal_name` (sandbox 2026-12-17 returned all three as sent); without it `name` stays the one printed name."""
    out = dict(buyer)
    contact = out.pop("contact_name", None)
    if contact:
        out["legal_name"], out["name"] = out["name"], contact
    return out


"""tạo body gọi API phát hành hóa đơn"""
def build_create_body(
    ctx: ProviderContext, doc: dict[str, Any], reference_code: str, *, info_lines: bool = True,
) -> dict[str, Any]:
    """Body of `POST /v1/invoices/create` for an ORIGINAL document. The VAT-reduction and late-issue notes are printed
    through line_type 4 lines; `notes` (internal) keeps the POS code and the late note. With `info_lines=False` (a
    replacement where SePay refuses them) the VAT note goes into `notes` instead."""
    _require_v2(doc)
    body = _header(ctx, reference_code)
    if RETAIL_BUYER is not None and doc.get("buyer") is None:
        body["buyer"] = dict(RETAIL_BUYER)
    elif doc.get("buyer"):
        body["buyer"] = _provider_buyer(doc["buyer"])
    body["payment_method"] = doc.get("payment_method") or "KHAC"
    body["items"] = _items(doc, adjust=False)
    late, vat_note = _late_note(doc, ctx), _vat_note(doc, ctx)
    if info_lines:
        body["items"] += _info_items([vat_note, late], len(body["items"]) + 1)
    body["total_amount"] = int(doc["total_amount"])
    pos_code = doc.get("pos_invoice_code")
    body["notes"] = _notes([None if info_lines else vat_note, late, f"Mã giao dịch POS: {pos_code}" if pos_code else None])
    return body


"""tạo body điều chỉnh thông tin (số tiền 0)"""
def _info_adjust_body(ctx: ProviderContext, body: dict[str, Any], doc: dict[str, Any]) -> dict[str, Any]:
    """Body of `POST /v1/invoices/adjust` with `adjustment_type = "info"` (sandbox 2026-12-17: issued, total 0). The provider
    prints the buyer exactly as sent, one printed line (line_type 4) says what changed, and the total is 0."""
    if not doc.get("buyer"):
        raise MappingError("Điều chỉnh thông tin thiếu thông tin người mua")
    body["adjustment_type"] = "info"
    body["buyer"] = _provider_buyer(doc["buyer"])
    body["items"] = _info_items([doc.get("info_text") or "Điều chỉnh thông tin người mua"], 1)
    body["total_amount"] = 0
    notes = _notes([_late_note(doc, ctx)])
    if notes:
        body["notes"] = notes
    return body


"""tạo body điều chỉnh giảm do trả hàng"""
def build_adjust_body(
    ctx: ProviderContext, original_ref: str, doc: dict[str, Any], reference_code: str,
) -> dict[str, Any]:
    """Body of `POST /v1/invoices/adjust`: a decrease of the original invoice (return of goods). No `payment_method`: SePay
    takes it from the original."""
    _require_v2(doc)
    body = _header(ctx, reference_code)
    body["original_invoice_reference_code"] = original_ref
    if doc.get("adjustment_type") == "info":
        return _info_adjust_body(ctx, body, doc)
    body["adjustment_type"] = "decrease"
    body["items"] = _items(doc, adjust=True)
    late = _late_note(doc, ctx)
    if ADJUST_INFO_LINES:
        body["items"] += _info_items([late], len(body["items"]) + 1)
    total = int(doc["total_amount"])
    body["total_amount"] = abs(total) if ADJUST_AMOUNTS_POSITIVE else total
    return_code = doc.get("pos_return_code")
    reason = doc.get("reason") or "Hàng bán bị trả lại"
    body["notes"] = _notes([f"Điều chỉnh giảm do {reason[:1].lower() + reason[1:]}" + (f", phiếu {return_code}" if return_code else ""),
                            late])
    return body


"""tạo body thay thế hóa đơn"""
def build_replace_body(
    ctx: ProviderContext, original_ref: str, doc: dict[str, Any], reference_code: str,
) -> dict[str, Any]:
    """Body of `POST /v1/invoices/replace`: the full new content plus the replaced invoice. [XÁC MINH] the name of the
    reference field (taken as `original_invoice_reference_code`, like adjust). Nothing produces REPLACEMENT yet (ADR 4.7)."""
    body = build_create_body(ctx, doc, reference_code, info_lines=REPLACE_INFO_LINES)
    body["original_invoice_reference_code"] = original_ref
    return body


# --- responses -------------------------------------------------------------------------------------------------------

"""đọc mã theo dõi từ phản hồi nhận yêu cầu"""
def parse_accepted(status: int, body: Optional[dict[str, Any]], reference_code: str):
    """2xx answer of create/adjust/replace: (tracking_code, tracking_url or None) or `ProviderTransient`."""
    data = data_of(body)
    tracking = data.get("tracking_code")
    if not isinstance(tracking, str) or not valid_ref(tracking):
        return ProviderTransient(UNREADABLE)       # resend is safe: SePay answers 409 and we look the document up
    url = data.get("tracking_url")
    return tracking, url if isinstance(url, str) and url else None


"""đổi hóa đơn SePay thành kết quả đã phát hành"""
def _invoice_ok(invoice: dict[str, Any], reference_hint: Optional[str]) -> "ProviderOk | ProviderTransient":
    reference = invoice.get("reference_code") or reference_hint
    if not valid_ref(reference):
        return ProviderTransient(UNREADABLE)
    try:
        total = money(invoice.get("total_amount"))
    except ValueError:
        return ProviderTransient(UNREADABLE)
    series = invoice.get("invoice_series", invoice.get("series"))
    number = invoice.get("invoice_number", invoice.get("number"))
    try:
        number = int(str(number)) if number not in (None, "") and not isinstance(number, bool) else None
    except ValueError:
        number = None
    return ProviderOk(
        status="ISSUED", provider_ref=reference, series=series if isinstance(series, str) and len(series) <= 20 else None,
        number=number if number is not None and 0 <= number < 2**31 else None, tax_authority_code=None,
        issued_at=moment(invoice.get("issued_date") or invoice.get("issued_at")), total_amount=total)


"""đọc kết quả kiểm tra: đang chờ, thành công, thất bại"""
def parse_check(status: int, body: Optional[dict[str, Any]], reference_hint: Optional[str]) -> CheckResult:
    """2xx answer of a check URL (ADR 3.4): Pending / Success / Failed."""
    data = data_of(body)
    state = _text(data.get("status")).strip().lower()
    error = data.get("error")
    message = (_text(data.get("message")) or (_text(error.get("message")) if isinstance(error, dict) else "")
               or _text((body or {}).get("message")))
    if state == "pending":
        retry = data.get("retry")
        return ProviderPending(next_check_at=moment(retry.get("next_retry_at")) if isinstance(retry, dict) else None)
    if state == "success":
        invoice = data.get("invoice")
        if not isinstance(invoice, dict):
            return ProviderTransient(UNREADABLE)
        if _text(invoice.get("status")).lower() not in ISSUED_STATUSES:
            return ProviderPending()               # known to SePay but not issued yet: keep asking, never resend
        return _invoice_ok(invoice, reference_hint)
    if state == "failed":
        lowered = message.casefold()
        if UNKNOWN_MARKER in lowered:
            return ProviderUnknown(message[:MESSAGE_LIMIT] or "Nhà cung cấp chưa xác nhận được kết quả phát hành")
        if any(marker in lowered for marker in QUOTA_MARKERS):
            return ProviderAccountBlocked("QUOTA_EXHAUSTED", message[:MESSAGE_LIMIT], document_failed=True)
        return ProviderRejected("PROVIDER_FAILED", message[:MESSAGE_LIMIT] or "Nhà cung cấp từ chối phát hành")
    return ProviderTransient(f"Trạng thái kiểm tra không nhận ra: {state[:30] or '(trống)'}")


"""đọc kết quả tra theo mã tham chiếu"""
def parse_lookup(body: Optional[dict[str, Any]], reference_code: str):
    """200 answer of the detail by `reference_code`: issued -> `ProviderOk`; anything else -> `ProviderPending`."""
    data = data_of(body)
    invoice = data.get("invoice") if isinstance(data.get("invoice"), dict) else data
    if _text(invoice.get("status")).lower() in ISSUED_STATUSES:
        return _invoice_ok(invoice, reference_code)
    tracking = data.get("tracking_code")
    return ProviderPending(tracking_code=tracking if isinstance(tracking, str) and valid_ref(tracking) else None)


"""phân loại lỗi: tài khoản bị chặn, lỗi tạm, hay từ chối"""
def classify_error(status: int, body: Optional[dict[str, Any]]):
    """Result of a non-2xx answer (ADR 3.4). The 409-existed case and 404-means-absent are handled by the caller."""
    code, message = error_of(status, body)
    reason = ACCOUNT_CODES.get(code)
    if reason is not None:
        return ProviderAccountBlocked(reason, message)
    if status == 401:
        return ProviderAccountBlocked("INVALID_CREDENTIALS", message)
    if status in (403, 408, 429) or status >= 500 or status < 400:
        return ProviderTransient(message)
    if code == INVALID_ORIGIN_CODE:
        return ProviderRejected(code, INVALID_ORIGIN_MESSAGE)
    return ProviderRejected(code, message)


"""giải mã nội dung file PDF hoặc XML"""
def decode_file(data: dict[str, Any], kind: str) -> "FileOut | ProviderTransient":
    """PDF/XML content from a base64 field. [XÁC MINH] Q-S14: the field name; the usual names are tried."""
    for key in (f"{kind}_base64", f"{kind}_content", "content", "base64", "file_base64"):
        value = data.get(key)
        if isinstance(value, str) and value:
            if len(value) > MAX_FILE_BYTES * 4 // 3 + 8:
                return ProviderTransient("Tệp hóa đơn quá lớn")
            try:
                content = base64.b64decode(value, validate=True)
            except (binascii.Error, ValueError):
                return ProviderTransient(UNREADABLE)
            if len(content) > MAX_FILE_BYTES:
                return ProviderTransient("Tệp hóa đơn quá lớn")
            return FileOut(kind, content, "application/pdf" if kind == "pdf" else "application/xml")
    return ProviderTransient("Nhà cung cấp không trả nội dung tệp")

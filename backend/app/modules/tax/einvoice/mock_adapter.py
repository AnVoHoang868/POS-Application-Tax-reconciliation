"""`MockEinvoiceAdapter`: presents the (frozen) einvoice-mock client `HttpEinvoiceProvider` as an `EinvoiceProvider`.

It turns the neutral `einvoice.v2` document into the mock body `v1` (the mock requires every line amount to be AFTER the
invoice-level discounts and the line sum to equal the total), and `reference_code` back into the `Idempotency-Key`
UUID (the reference code is `einvoice_outbox.id`). A document without `schema = einvoice.v2` (an outbox row queued
before ADR-M11-0002, or an ERROR_NOTICE body) goes through unchanged. The mock answers synchronously, so it never
returns `ProviderAccepted`; `check` reads the document by its provider reference and `lookup` answers "not found"
because a resend with the same Idempotency-Key is safe with the mock.
"""
from __future__ import annotations

import uuid
from datetime import datetime
from typing import Any, Optional

from app.modules.tax.einvoice.documents import SCHEMA
from app.modules.tax.einvoice.provider import (
    Capabilities, CheckResult, LegacyMockClient, LookupResult, ProviderContext, ProviderRejected, ProviderResult,
    RegistrationResult, SubmitResult,
)

CAPABILITIES = Capabilities(async_issue=False, error_notice=True, replace=True, sync_registration=True, files=False)
_ORIGINAL_KEYS = ("kind", "pos_invoice_id", "pos_invoice_code", "sold_at", "seller", "buyer", "total_amount",
                  "vat_reduction_note", "late_reason")
_ADJUSTMENT_KEYS = ("kind", "pos_invoice_id", "pos_invoice_code", "pos_return_id", "pos_return_code", "sold_at",
                    "seller", "total_amount", "reason")


"""đổi nội dung hóa đơn sang định dạng của máy chủ giả lập"""
def to_mock_body(ctx: ProviderContext, doc: dict[str, Any]) -> dict[str, Any]:
    """`einvoice.v2` to the mock body `v1`. Other documents are returned unchanged."""
    if doc.get("schema") != SCHEMA:
        return doc
    keys = _ADJUSTMENT_KEYS if doc.get("kind") == "ADJUSTMENT" else _ORIGINAL_KEYS
    lines = [{"line_no": line["line_no"], "name": line["name"], "unit": line["unit"], "quantity": line["quantity"],
              "unit_price": line["unit_price"], "amount": line["amount"] - line.get("invoice_discount_share", 0),
              "vat_reduced": line["vat_reduced"]} for line in doc["lines"]]
    tax_code = (doc.get("seller") or {}).get("tax_code") or ctx.registered_tax_code
    return {"store_tax_code": tax_code, **{key: doc[key] for key in keys if key in doc}, "lines": lines}


"""đổi mã tham chiếu thành khóa chống trùng"""
def _key(reference_code: str) -> Optional[uuid.UUID]:
    try:
        return uuid.UUID(reference_code)
    except ValueError:
        return None


_BAD_REFERENCE = ProviderRejected("INVALID_REFERENCE_CODE", "reference_code không phải UUID")


class MockEinvoiceAdapter:
    capabilities = CAPABILITIES

    """khởi tạo adapter quanh client giả lập"""
    def __init__(self, client: LegacyMockClient):
        self._client = client

    """đóng kết nối"""
    async def aclose(self) -> None:
        await self._client.aclose()

    """phát hành hóa đơn gốc (giả lập)"""
    async def issue(self, ctx: ProviderContext, doc: dict[str, Any], reference_code: str) -> SubmitResult:
        key = _key(reference_code)
        return _BAD_REFERENCE if key is None else await self._client.issue(to_mock_body(ctx, doc), key)

    """điều chỉnh hóa đơn (giả lập)"""
    async def adjust(
        self, ctx: ProviderContext, original_ref: str, doc: dict[str, Any], reference_code: str) -> SubmitResult:
        key = _key(reference_code)
        return _BAD_REFERENCE if key is None else await self._client.adjust(original_ref, to_mock_body(ctx, doc), key)

    """thay thế hóa đơn (giả lập)"""
    async def replace(
        self, ctx: ProviderContext, original_ref: str, doc: dict[str, Any], reference_code: str) -> SubmitResult:
        key = _key(reference_code)
        return _BAD_REFERENCE if key is None else await self._client.replace(original_ref, to_mock_body(ctx, doc), key)

    """thông báo sai sót (giả lập)"""
    async def notify_error(
        self, ctx: ProviderContext, original_ref: str, doc: dict[str, Any], reference_code: str) -> SubmitResult:
        key = _key(reference_code)
        return (_BAD_REFERENCE if key is None
                else await self._client.notify_error(original_ref, to_mock_body(ctx, doc), key))

    """hỏi kết quả (giả lập)"""
    async def check(
        self, ctx: ProviderContext, operation: str, tracking_code: str, tracking_path: Optional[str] = None,
    ) -> CheckResult:
        return await self._client.status(tracking_code)

    """tra hóa đơn theo mã tham chiếu (giả lập)"""
    async def lookup(self, ctx: ProviderContext, reference_code: str) -> LookupResult:
        return None

    """đăng ký cửa hàng (giả lập)"""
    async def register(self, store_tax_code: str, payload: dict[str, Any]) -> RegistrationResult:
        return await self._client.register(store_tax_code, payload)

    """hỏi trạng thái hóa đơn (giả lập)"""
    async def status(self, provider_ref: str) -> ProviderResult:
        return await self._client.status(provider_ref)

    """lấy danh sách hóa đơn đã phát hành (giả lập)"""
    async def list_issued(
        self, store_tax_code: str, start: datetime, end: datetime, limit: int = 5000,
    ) -> list[dict[str, Any]]:
        return await self._client.list_issued(store_tax_code, start, end, limit)

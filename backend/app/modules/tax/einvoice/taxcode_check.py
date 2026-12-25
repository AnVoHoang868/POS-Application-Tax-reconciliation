"""Ownership check of the tax code (ADR-M11-0002 5.5): does the SePay account issue invoices under the tax code the store
registered in PosTax?

SePay offers no endpoint that tells the tax code of an account, and the XML of a DRAFT does not exist (`xml_url` is null),
so the first ISSUED invoice of a store is the earliest moment the code can be read: the worker downloads its XML and
compares the tax code (`MST`) of the seller block (`NBan`) with `registered_tax_code`.

Outcomes (state kept in `einvoice_provider_configs.config_json["tax_code_check"]`, no migration needed):
- match      -> `VERIFIED`; never checked again.
- mismatch   -> the store is suspended with `TAX_CODE_MISMATCH` and the event is audited (`EINVOICE_TAX_CODE_MISMATCH`).
                The invoice already issued is NOT cancelled: it is a legal document, a person decides (runbook).
- unreadable -> (no XML, network error, tag missing) NEVER suspends: warning log, retried at the next issued invoice,
                at most `MAX_ATTEMPTS` times, then the check stops with a last warning (fail-open, bounded).
Neither a full tax code nor any XML content is logged: tax codes are masked (last 4 digits hidden).

`parse_seller_tax_code` and `compare_tax_codes` are pure so the parser is easy to replace once the real XML is seen.
"""
from __future__ import annotations

import logging
import re
import uuid
import xml.etree.ElementTree as ET
from datetime import datetime
from typing import Any, Optional

from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.db.models.einvoice import EinvoiceProviderConfig
from app.modules.tax.einvoice.factory import sepay_uses_sandbox
from app.modules.tax.einvoice.gateway import build_context
from app.modules.tax.einvoice.provider import FileOut
from app.services.audit import audit

logger = logging.getLogger(__name__)

CHECK_KEY = "tax_code_check"
MISMATCH_REASON = "TAX_CODE_MISMATCH"
MISMATCH_ACTION = "EINVOICE_TAX_CODE_MISMATCH"
MAX_ATTEMPTS = 5
VERIFIED, MISMATCH, PENDING = "VERIFIED", "MISMATCH", "PENDING"
SELLER_TAG, TAX_CODE_TAG = "NBan", "MST"
MISMATCH_MESSAGE = (
    "Mã số thuế trên hóa đơn SePay đầu tiên không khớp mã số thuế đã đăng ký trong PosTax nên việc phát hành đã tạm ngưng. "
    "Hóa đơn đã phát hành vẫn còn hiệu lực, không bị hủy. Hãy kiểm tra tài khoản SePay và khóa API đang dùng "
    "có đúng của hộ kinh doanh không, rồi liên hệ hỗ trợ để được mở lại.")


"""che 4 số cuối mã số thuế"""
def mask_tax_code(code: Optional[str]) -> str:
    """The tax code with its last 4 digits hidden (`030271****`); `****` when it is too short to say anything safely."""
    digits = code or ""
    return digits[:-4] + "****" if len(digits) > 4 else "****"


"""chuẩn hóa mã số thuế để so sánh"""
def normalize_for_compare(raw: Any) -> str:
    """Digits of the part before a branch suffix: `0302712571-990` -> `0302712571`. Empty when nothing usable is left."""
    if not isinstance(raw, str):
        return ""
    return re.sub(r"[^0-9]", "", raw.strip().split("-", 1)[0])


"""lấy tên thẻ XML, bỏ phần namespace"""
def _local(tag: Any) -> str:
    return tag.rsplit("}", 1)[-1] if isinstance(tag, str) else ""


"""đọc mã số thuế người bán trong file XML"""
def parse_seller_tax_code(xml: bytes) -> Optional[str]:
    """Raw text of the `MST` tag inside the first `NBan` (seller) block, or None when the XML cannot be read or has none.
    Namespaces are ignored. `MSTTCGP` (the solution provider's tax code) is a different tag and is never taken.
    DTD and entity declarations are refused (entity expansion), without any extra library."""
    if not xml or b"<!DOCTYPE" in xml.upper() or b"<!ENTITY" in xml.upper():
        return None
    try:
        root = ET.fromstring(xml)
    except (ET.ParseError, ValueError):
        return None
    for seller in root.iter():
        if _local(seller.tag) != SELLER_TAG:
            continue
        for node in seller.iter():
            if _local(node.tag) == TAX_CODE_TAG and node.text and node.text.strip():
                return node.text.strip()
        return None
    return None


"""so mã số thuế đã đăng ký với mã trên hóa đơn"""
def compare_tax_codes(registered: Optional[str], xml_value: Optional[str]) -> Optional[bool]:
    """True: same code. False: clearly different (both readable, at least 10 digits). None: cannot tell."""
    expected, found = normalize_for_compare(registered), normalize_for_compare(xml_value)
    if len(expected) < 10 or len(found) < 10:
        return None
    return expected == found


"""đọc trạng thái kiểm tra mã số thuế"""
def _state(cfg: EinvoiceProviderConfig) -> dict[str, Any]:
    value = (cfg.config_json or {}).get(CHECK_KEY)
    return value if isinstance(value, dict) else {}


"""cho biết đã kiểm tra xong chưa"""
def _final(state: dict[str, Any]) -> bool:
    return state.get("status") in (VERIFIED, MISMATCH) or int(state.get("attempts") or 0) >= MAX_ATTEMPTS


"""sau khi phát hành, kiểm tra hóa đơn có đúng mã số thuế của hộ"""
async def verify_after_issue(
    session_factory: async_sessionmaker[AsyncSession], provider: Any, store_id: uuid.UUID, reference_code: str,
    now: datetime,
) -> str:
    """Run the check once after a document of `store_id` became ISSUED. Returns SKIPPED | VERIFIED | MISMATCH | UNREADABLE.
    Never raises (a failed check must not disturb the outbox). The provider is called outside any transaction."""
    try:
        return await _verify(session_factory, provider, store_id, reference_code, now)
    except Exception:
        logger.exception("Kiểm tra mã số thuế của cửa hàng %s bị lỗi, sẽ thử lại ở hóa đơn sau", store_id)
        return "UNREADABLE"


"""tải XML và so mã số thuế"""
async def _verify(session_factory, provider: Any, store_id: uuid.UUID, reference_code: str, now: datetime) -> str:
    download = getattr(provider, "download", None)
    if download is None or sepay_uses_sandbox():
        # The SePay sandbox issues every invoice as "CÔNG TY TNHH TEST DEMO" (0302712571-999), so comparing it with the
        # store's tax code would suspend every store. The check matters only on the live endpoint.
        return "SKIPPED"
    async with session_factory() as db:
        cfg = await db.get(EinvoiceProviderConfig, store_id)
        if (cfg is None or cfg.provider_code != "SEPAY" or not cfg.registered_tax_code
                or cfg.suspended_reason == MISMATCH_REASON or _final(_state(cfg))):
            await db.rollback()
            return "SKIPPED"
        ctx, expected = build_context(store_id, cfg, now), cfg.registered_tax_code
        await db.rollback()
    reply: Any = None
    try:
        reply = await download(ctx, reference_code, "xml")
    except Exception:
        logger.warning("Không tải được XML hóa đơn để kiểm tra mã số thuế (cửa hàng %s)", store_id)
    found = parse_seller_tax_code(reply.content) if isinstance(reply, FileOut) else None
    verdict = compare_tax_codes(expected, found)
    await _record(session_factory, store_id, verdict, expected, found, now)
    return "UNREADABLE" if verdict is None else (VERIFIED if verdict else MISMATCH)


"""lưu kết quả kiểm tra, lệch thì treo cửa hàng"""
async def _record(session_factory, store_id: uuid.UUID, verdict: Optional[bool], expected: str, found: Optional[str],
                  now: datetime) -> None:
    async with session_factory() as db:
        cfg = await db.get(EinvoiceProviderConfig, store_id, with_for_update=True)
        if cfg is None or _final(_state(cfg)) or cfg.registered_tax_code != expected:
            await db.rollback()           # settled by someone else, or the registration changed meanwhile
            return
        config = dict(cfg.config_json or {})
        if verdict is None:
            attempts = int(_state(cfg).get("attempts") or 0) + 1
            config[CHECK_KEY] = {"status": PENDING, "attempts": attempts}
            cfg.config_json = config
            await db.commit()
            logger.warning("Chưa đọc được mã số thuế trên XML hóa đơn đầu tiên của cửa hàng %s (lần %d/%d)%s", store_id,
                           attempts, MAX_ATTEMPTS, ": dừng kiểm tra, cần người xem lại" if attempts >= MAX_ATTEMPTS else "")
            return
        if verdict:
            config[CHECK_KEY] = {"status": VERIFIED, "at": now.isoformat()}
            cfg.config_json = config
            await db.commit()
            return
        before = cfg.suspended_reason
        config[CHECK_KEY] = {"status": MISMATCH, "at": now.isoformat()}
        cfg.config_json = config
        cfg.suspended_reason, cfg.suspended_at = MISMATCH_REASON, now
        audit(db, store_id=store_id, user_id=None, module="TAX", action=MISMATCH_ACTION, entity="einvoice_provider_configs",
              entity_id=store_id,
              summary=(f"Mã số thuế trên hóa đơn SePay ({mask_tax_code(normalize_for_compare(found))}) không khớp mã đã đăng ký "
                       f"({mask_tax_code(normalize_for_compare(expected))}): tạm ngưng phát hành"),
              before={"suspended_reason": before}, after={"suspended_reason": MISMATCH_REASON})
        await db.commit()
        logger.error("EINVOICE_TAX_CODE_MISMATCH: cửa hàng %s tạm ngưng, MST SePay %s khác MST đăng ký %s", store_id,
                     mask_tax_code(normalize_for_compare(found)), mask_tax_code(normalize_for_compare(expected)))


"""xóa trạng thái kiểm tra để kiểm lại"""
def reset_state(config: Optional[dict[str, Any]]) -> dict[str, Any]:
    """`config_json` without the check state: the next issued invoice is checked again (new account, mismatch resolved)."""
    return {k: v for k, v in (config or {}).items() if k != CHECK_KEY}

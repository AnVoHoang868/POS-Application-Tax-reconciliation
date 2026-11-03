"""Quy tắc thuần của xử lý sai lệch (SPEC M10 5.5, P-09, Q-M10-20, Q-M10-25): hành động nào hợp với kết quả nào.

Không truy cập DB, không đọc giờ. Dùng chung cho `resolution` (kiểm khi ghi) và `queries` (`allowed_actions`).
"""
from __future__ import annotations

from typing import Optional

from app.db.enum import (
    DiscrepancyReason, ReconciliationProcessingStatus, ReconciliationResult, ResolutionAction,
)
from app.modules.pos.bank_match import PaymentSnapshot


Action = ResolutionAction      # one definition (db/enum.py)


UNHANDLED = ReconciliationProcessingStatus.UNHANDLED.value
EXPIRED_PAYMENT = DiscrepancyReason.EXPIRED_PAYMENT.value


def static_actions(result: str, reason: Optional[str], processing_status: str) -> list[Action]:
    """Bảng 5.5 theo (kết quả, lý do), chưa tính trạng thái hiện tại của khoản và hóa đơn. Đã xử lý thì rỗng."""
    if processing_status != UNHANDLED:
        return []
    if result == ReconciliationResult.UNMATCHED:
        if reason == EXPIRED_PAYMENT:            # đơn đã hủy: không MATCH_TO_PAYMENT (Q-M10-25: REFUND chỉ ở đây)
            return [Action.REFUND_CUSTOMER, Action.RECORD_OTHER_INCOME, Action.IGNORE]
        return [Action.MATCH_TO_PAYMENT, Action.RECORD_OTHER_INCOME, Action.IGNORE]
    if result == ReconciliationResult.OVERPAID:      # P-09 hoãn: không MATCH_TO_PAYMENT
        return [Action.REFUND_CUSTOMER, Action.RECORD_OTHER_INCOME, Action.IGNORE]
    if result == ReconciliationResult.UNDERPAID:
        return [Action.COLLECT_REMAINDER, Action.IGNORE]
    return []                                    # MATCHED, MANUAL_CONFIRMED (đã RESOLVED), DUPLICATE (V1 không sinh)


def can_collect_remainder(related: Optional[PaymentSnapshot], invoice_is_due: bool) -> bool:
    """COLLECT_REMAINDER chỉ khi hóa đơn còn PENDING_PAYMENT chưa quá hạn và khoản của kết quả còn PENDING."""
    return (related is not None and related.invoice_status == "PENDING_PAYMENT" and related.status == "PENDING"
            and not invoice_is_due)


def dynamic_actions(result: str, reason: Optional[str], processing_status: str,
                    related: Optional[PaymentSnapshot], *, invoice_is_due: bool) -> list[Action]:
    """`allowed_actions` của API: bảng 5.5 trừ COLLECT_REMAINDER khi hóa đơn không còn chờ."""
    actions = static_actions(result, reason, processing_status)
    if Action.COLLECT_REMAINDER in actions and not can_collect_remainder(related, invoice_is_due):
        actions.remove(Action.COLLECT_REMAINDER)
    return actions


def recorded_income_amount(result: str, expected_amount: int, actual_amount: int) -> int:
    """RECORD_OTHER_INCOME ghi toàn bộ số tiền chưa vào sổ: `actual` (UNMATCHED) hoặc phần thừa (OVERPAID, 5.5)."""
    return actual_amount - expected_amount if result == ReconciliationResult.OVERPAID else actual_amount

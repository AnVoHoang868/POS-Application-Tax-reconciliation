"""Thuật toán khớp tiền vào sao kê với khoản chuyển khoản của M5 (BR-REC-02, BR-M10-12..17, 27; ADR-M10-0001 D-09, D-10).

Module THUẦN: không truy cập DB, không đọc giờ hệ thống (`now` do người gọi truyền vào), không biết profile ngân hàng
hay tệp. Nhận dòng đã chuẩn hóa (`BankLine`) và ảnh chụp khoản thanh toán (`PaymentSnapshot` của M5), trả quyết định.
Việc ghi (bank_transactions, reconciliations) và xác nhận khoản (M5) do `importer` làm theo các quyết định này.

Quy tắc theo thứ tự cho MỘT dòng tiền vào:
 1. chuẩn hóa nội dung (chữ hoa, bỏ dấu, bỏ khoảng trắng); tìm mọi mã `PT[A-HJ-NP-Z2-9]{8}` (không dùng `PT\\w+`: mã
    phiếu thu M9 `PT000045` cũng bắt đầu bằng PT nhưng có chữ số 0);
 2. không mã nào có khoản trong cửa hàng -> UNMATCHED / NO_CODE;
 3. nhiều mã có khoản: lấy mã có khoản đang PENDING; hơn một mã như vậy -> UNMATCHED / MULTIPLE_CODES; không mã nào còn
    PENDING -> lấy mã đầu tiên theo vị trí, xử lý theo trạng thái khoản của nó (Q-M10-24);
 4. mã khớp nhiều hơn một khoản -> UNMATCHED / AMBIGUOUS_CODE (không xảy ra vì I-11, vẫn kiểm);
 5. khoản thuộc tài khoản khác -> UNMATCHED / ACCOUNT_MISMATCH (P-07);
 6. khoản đã được dòng trước dùng trong cùng lần nhập, hoặc đã CONFIRMED không phải bằng MANUAL -> ALREADY_SETTLED;
 7. khoản CONFIRMED bằng MANUAL -> MANUAL_CONFIRMED (bằng tiền) / UNDERPAID / OVERPAID, không sinh dòng sổ cái;
 8. khoản EXPIRED/CANCELLED, hoặc PENDING nhưng `pending_expires_at <= now` -> UNMATCHED / EXPIRED_PAYMENT;
 9. khoản khác PENDING (hoặc hóa đơn không còn chờ) -> UNMATCHED / NOT_PENDING;
10. khoản PENDING còn hạn: so số tiền với `payment_amount` của CHÍNH khoản: bằng -> MATCHED, thiếu -> UNDERPAID (khoản
    vẫn chờ), thừa -> OVERPAID (xác nhận đúng `payment_amount`, phần thừa chưa vào sổ).
DUPLICATE không bao giờ sinh ở V1 (BR-M10-08). Dòng tiền ra (DEBIT) không được xét.
"""
from __future__ import annotations

import re
import unicodedata
import uuid
from dataclasses import dataclass
from datetime import datetime, timedelta
from typing import Collection, Mapping, Optional, Sequence

from app.db.enum import (
    ConfirmationSource, DiscrepancyReason, InvoiceStatus, PaymentStatus, ReconciliationResult,
)
from app.modules.pos.bank_match import ConfirmStatus, PaymentSnapshot

CODE_PATTERN = re.compile(r"(?=(PT[A-HJ-NP-Z2-9]{8}))")   # lookahead: tìm cả mã nằm chồng lên một chuỗi PT khác
SUGGESTION_WINDOW = timedelta(days=7)
SUGGESTION_LIMIT = 5


MatchResult = ReconciliationResult      # one definition (db/enum.py); the matcher never yields DUPLICATE (V1)
Reason = DiscrepancyReason


# Kết quả "đã chốt" khoản: khớp với chỉ mục duy nhất uq_recon_payment_settled (I-M10-5)
SETTLING_RESULTS = frozenset({MatchResult.MATCHED, MatchResult.OVERPAID, MatchResult.MANUAL_CONFIRMED})


@dataclass(frozen=True)
class BankLine:
    """Dòng giao dịch đã chuẩn hóa; `key` là định danh do người gọi chọn (ví dụ id bank_transactions)."""
    key: object
    transaction_time: datetime
    row_number: int
    amount: int
    is_credit: bool
    description: str


@dataclass(frozen=True)
class Decision:
    key: object
    result: MatchResult
    reason: Optional[Reason] = None
    payment_id: Optional[uuid.UUID] = None
    expected_amount: int = 0
    actual_amount: int = 0
    confirm: bool = False          # True: người gọi phải gọi M5 `confirm_by_bank_match` cho `payment_id`

    @property
    def reason_value(self) -> Optional[str]:
        return self.reason.value if self.reason else None


@dataclass(frozen=True)
class Suggestion:
    payment: PaymentSnapshot
    same_amount: bool
    difference_bp: int             # |amount - payment_amount| * 10000 / payment_amount, làm tròn xuống


def normalize_content(text: Optional[str]) -> str:
    """Chữ hoa, bỏ dấu (kể cả Đ), bỏ mọi khoảng trắng."""
    if not text:
        return ""
    stripped = "".join(c for c in unicodedata.normalize("NFD", text) if unicodedata.category(c) != "Mn")
    stripped = stripped.replace("Đ", "D").replace("đ", "d").upper()
    return re.sub(r"\s+", "", stripped)


def extract_transfer_codes(description: Optional[str]) -> list[str]:
    """Mã chuyển khoản tìm thấy, không trùng, theo thứ tự xuất hiện trong nội dung đã chuẩn hóa."""
    seen: dict[str, None] = {}
    for found in CODE_PATTERN.finditer(normalize_content(description)):
        seen.setdefault(found.group(1), None)
    return list(seen)


def _unmatched(line: BankLine, reason: Reason, snap: Optional[PaymentSnapshot] = None) -> Decision:
    return Decision(line.key, MatchResult.UNMATCHED, reason, snap.payment_id if snap else None, 0, line.amount)


def _by_amount(line: BankLine, snap: PaymentSnapshot, *, confirm: bool, manual: bool) -> Decision:
    """So tiền của dòng với `payment_amount` của chính khoản (BR-M10-13, BR-M10-14)."""
    if line.amount == snap.amount:
        result = MatchResult.MANUAL_CONFIRMED if manual else MatchResult.MATCHED
    elif line.amount < snap.amount:
        result = MatchResult.UNDERPAID
    else:
        result = MatchResult.OVERPAID
    # Chỉ khoản đang chờ mới được xác nhận; thiếu tiền thì khoản vẫn chờ (không xác nhận, không sổ cái)
    do_confirm = confirm and result in (MatchResult.MATCHED, MatchResult.OVERPAID)
    return Decision(line.key, result, None, snap.payment_id, snap.amount, line.amount, do_confirm)


def _is_open(snap: PaymentSnapshot, settled: Collection[uuid.UUID]) -> bool:
    return snap.status == PaymentStatus.PENDING.value and snap.payment_id not in settled


def _choose(codes: list[str], payments: Mapping[str, Sequence[PaymentSnapshot]],
            settled: Collection[uuid.UUID]) -> tuple[Optional[Sequence[PaymentSnapshot]], Optional[Reason]]:
    known = [payments[c] for c in codes if payments.get(c)]
    if not known:
        return None, Reason.NO_CODE
    open_codes = [snaps for snaps in known if any(_is_open(s, settled) for s in snaps)]
    if len(open_codes) > 1:
        return None, Reason.MULTIPLE_CODES
    return (open_codes[0] if open_codes else known[0]), None


def decide(line: BankLine, *, account_id: uuid.UUID, payments: Mapping[str, Sequence[PaymentSnapshot]],
           now: datetime, settled: Collection[uuid.UUID] = (),
           locked_payment_ids: Optional[Collection[uuid.UUID]] = None) -> Decision:
    """Quyết định cho MỘT dòng CREDIT (xem docstring module). `settled`: khoản đã được dòng trước của lần nhập dùng.
    `locked_payment_ids`: sau khi M5 khóa hóa đơn, khoản chưa được khóa không được xác nhận (-> NOT_PENDING)."""
    chosen, why = _choose(extract_transfer_codes(line.description), payments, settled)
    if chosen is None:
        return _unmatched(line, why or Reason.NO_CODE)
    if len(chosen) > 1:
        return _unmatched(line, Reason.AMBIGUOUS_CODE)
    snap = chosen[0]
    if locked_payment_ids is not None and snap.payment_id not in locked_payment_ids:
        return _unmatched(line, Reason.NOT_PENDING, snap)
    if snap.account_id != account_id:
        return _unmatched(line, Reason.ACCOUNT_MISMATCH, snap)
    if snap.payment_id in settled:
        return _unmatched(line, Reason.ALREADY_SETTLED, snap)
    if snap.status == PaymentStatus.CONFIRMED.value:
        if snap.confirmation_source == ConfirmationSource.MANUAL.value:
            return _by_amount(line, snap, confirm=False, manual=True)
        return _unmatched(line, Reason.ALREADY_SETTLED, snap)
    if snap.status in (PaymentStatus.EXPIRED.value, PaymentStatus.CANCELLED.value):
        return _unmatched(line, Reason.EXPIRED_PAYMENT, snap)
    if snap.status != PaymentStatus.PENDING.value or snap.invoice_status != InvoiceStatus.PENDING_PAYMENT.value:
        return _unmatched(line, Reason.NOT_PENDING, snap)
    if snap.pending_expires_at is not None and snap.pending_expires_at <= now:
        return _unmatched(line, Reason.EXPIRED_PAYMENT, snap)       # D-10: M10 không tự hủy hóa đơn quá hạn
    return _by_amount(line, snap, confirm=True, manual=False)


def after_confirm(decision: Decision, status: ConfirmStatus, source: Optional[str]) -> Decision:
    """Điều chỉnh quyết định theo kết quả M5 `confirm_by_bank_match` (phòng thủ: sau khi khóa, `match_lines` đã tính trên
    ảnh chụp mới nên thường khớp). CONFIRMED giữ nguyên; các kết quả khác không sinh dòng sổ cái."""
    if status is ConfirmStatus.CONFIRMED:
        return decision
    actual, expected, payment_id = decision.actual_amount, decision.expected_amount, decision.payment_id
    if status is ConfirmStatus.ALREADY_CONFIRMED:
        if source == ConfirmationSource.MANUAL.value:
            if actual == expected:
                result = MatchResult.MANUAL_CONFIRMED
            else:
                result = MatchResult.UNDERPAID if actual < expected else MatchResult.OVERPAID
            return Decision(decision.key, result, None, payment_id, expected, actual, False)
        reason = Reason.ALREADY_SETTLED
    elif status is ConfirmStatus.EXPIRED:
        reason = Reason.EXPIRED_PAYMENT
    else:
        reason = Reason.NOT_PENDING
    return Decision(decision.key, MatchResult.UNMATCHED, reason, payment_id, 0, decision.actual_amount, False)


def match_lines(lines: Sequence[BankLine], *, account_id: uuid.UUID,
                payments: Mapping[str, Sequence[PaymentSnapshot]], now: datetime,
                locked_payment_ids: Optional[Collection[uuid.UUID]] = None) -> list[Decision]:
    """Khớp các dòng CREDIT theo `transaction_time` tăng dần (rồi số dòng); trả quyết định theo thứ tự xử lý.
    Dòng DEBIT bị bỏ qua. Mỗi khoản chỉ được chốt bởi MỘT dòng trong cùng lần nhập (I-M10-5)."""
    settled: set[uuid.UUID] = set()
    decisions: list[Decision] = []
    for line in sorted((ln for ln in lines if ln.is_credit), key=lambda ln: (ln.transaction_time, ln.row_number)):
        decision = decide(line, account_id=account_id, payments=payments, now=now, settled=settled,
                          locked_payment_ids=locked_payment_ids)
        if decision.result in SETTLING_RESULTS and decision.payment_id is not None:
            settled.add(decision.payment_id)
        decisions.append(decision)
    return decisions


def rank_suggestions(amount: int, transaction_time: datetime, candidates: Sequence[PaymentSnapshot], *,
                     account_id: uuid.UUID, limit: int = SUGGESTION_LIMIT) -> list[Suggestion]:
    """BR-M10-16 (tham chiếu thuần của `bank_match.find_pending_suggestions`): khoản PENDING chuyển khoản cùng tài khoản,
    cùng số tiền hoặc lệch DƯỚI 1% (`|amount - payment_amount| * 100 < payment_amount`), tạo trong
    [transaction_time - 7 ngày, transaction_time]. Cùng số tiền trước, rồi gần thời điểm giao dịch hơn trước; tối đa 5."""
    kept: list[Suggestion] = []
    for snap in candidates:
        if snap.account_id != account_id or snap.status != PaymentStatus.PENDING.value:
            continue
        if not (transaction_time - SUGGESTION_WINDOW <= snap.created_at <= transaction_time):
            continue
        diff = abs(amount - snap.amount)
        if diff * 100 >= snap.amount:
            continue
        kept.append(Suggestion(snap, diff == 0, diff * 10000 // snap.amount))
    kept.sort(key=lambda s: (not s.same_amount, -s.payment.created_at.timestamp(), str(s.payment.payment_id)))
    return kept[:limit]

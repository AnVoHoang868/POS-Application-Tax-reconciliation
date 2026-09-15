import re
from datetime import datetime, timezone
from uuid import UUID
from typing import Optional, Tuple, List
from sqlalchemy import select, desc
from sqlalchemy.ext.asyncio import AsyncSession
from fastapi import HTTPException

from app.db.models.bank import BankTransaction
from app.db.models.order import Order
from app.db.models.ledger import SettlementLedger, ReconciliationException
from app.modules.webhooks.schemas import SePayWebhookPayload


def extract_order_code_from_content(content: str) -> Optional[str]:
    """
    Extract order code matching 'DH' followed by letters/numbers.
    E.g. 'DH10293', 'DH84912', 'Thanh toan DH123456'
    """
    match = re.search(r"\b(DH[A-Za-z0-9_]+)\b", content, re.IGNORECASE)
    if match:
        return match.group(1).upper()
    return None


class ReconciliationService:
    @staticmethod
    async def process_sepay_webhook(
        db: AsyncSession, payload: SePayWebhookPayload
    ) -> Tuple[BankTransaction, Optional[Order], Optional[SettlementLedger], Optional[ReconciliationException]]:
        # 1. Check idempotency of bank transaction (unique referenceCode)
        bank_ref = payload.referenceCode or f"SP_{payload.id}"
        existing_tx = await db.scalar(
            select(BankTransaction).where(BankTransaction.bank_ref == bank_ref)
        )
        if existing_tx:
            return existing_tx, None, None, None

        # Parse transaction datetime
        tx_time = (
            datetime.fromisoformat(payload.transactionDate)
            if payload.transactionDate
            else datetime.now(timezone.utc)
        )

        bank_tx = BankTransaction(
            bank_ref=bank_ref,
            gateway=payload.gateway or "UNKNOWN",
            account_number=payload.accountNumber or "",
            amount=payload.transferAmount,
            description=payload.content,
            transaction_time=tx_time,
            status="PENDING",
            raw_payload=payload.model_dump(),
        )
        db.add(bank_tx)
        await db.flush()

        # 2. Extract order code
        order_code = extract_order_code_from_content(payload.content)
        if not order_code:
            # Syntax Error: Cannot extract order code
            bank_tx.status = "UNMATCHED"
            exception = ReconciliationException(
                bank_transaction_id=bank_tx.id,
                order_id=None,
                exception_type="SYNTAX_ERROR",
                expected_amount=0,
                actual_amount=payload.transferAmount,
                amount_difference=payload.transferAmount,
                status="PENDING",
                note=f"Không tìm thấy mã đơn hàng hợp lệ (DH...) trong nội dung: '{payload.content}'",
            )
            db.add(exception)
            await db.commit()
            return bank_tx, None, None, exception

        # 3. Find order in DB
        order = await db.scalar(select(Order).where(Order.order_code == order_code))
        if not order:
            # Order not found
            bank_tx.status = "UNMATCHED"
            exception = ReconciliationException(
                bank_transaction_id=bank_tx.id,
                order_id=None,
                exception_type="SYNTAX_ERROR",
                expected_amount=0,
                actual_amount=payload.transferAmount,
                amount_difference=payload.transferAmount,
                status="PENDING",
                note=f"Mã đơn hàng '{order_code}' không tồn tại trong hệ thống.",
            )
            db.add(exception)
            await db.commit()
            return bank_tx, None, None, exception

        # 4. Compare transfer amount with expected amount (net_payable)
        expected_amount = order.net_payable
        actual_amount = payload.transferAmount
        diff = actual_amount - expected_amount

        if diff == 0:
            # EXACT MATCH
            bank_tx.status = "MATCHED"
            order.status = "PAID"
            order.completed_at = datetime.now(timezone.utc)

            # Two-Ledger: Record into Net Settlement Ledger
            settlement = await db.scalar(
                select(SettlementLedger).where(SettlementLedger.order_id == order.id)
            )
            if not settlement:
                settlement = SettlementLedger(
                    order_id=order.id,
                    gross_revenue=order.gross_amount,
                    platform_fee=0,
                    tax_withheld_vat=0,
                    tax_withheld_pit=0,
                    actual_received=actual_amount,
                    discrepancy_amount=0,
                    is_reconciled=True,
                    reconciled_at=datetime.now(timezone.utc),
                )
                db.add(settlement)
            else:
                settlement.actual_received = actual_amount
                settlement.discrepancy_amount = 0
                settlement.is_reconciled = True
                settlement.reconciled_at = datetime.now(timezone.utc)

            await db.commit()
            return bank_tx, order, settlement, None

        else:
            # DISCREPANCY (Underpaid or Overpaid)
            bank_tx.status = "DISCREPANCY"
            exception_type = "UNDER_PAID" if diff < 0 else "OVER_PAID"

            exception = ReconciliationException(
                bank_transaction_id=bank_tx.id,
                order_id=order.id,
                exception_type=exception_type,
                expected_amount=expected_amount,
                actual_amount=actual_amount,
                amount_difference=diff,
                status="PENDING",
                note=(
                    f"Chuyển thiếu {-diff:,} VNĐ cho đơn {order_code}"
                    if diff < 0
                    else f"Chuyển thừa {diff:,} VNĐ cho đơn {order_code}"
                ),
            )
            db.add(exception)

            # Record into Settlement Ledger with is_reconciled = False
            settlement = await db.scalar(
                select(SettlementLedger).where(SettlementLedger.order_id == order.id)
            )
            if not settlement:
                settlement = SettlementLedger(
                    order_id=order.id,
                    gross_revenue=order.gross_amount,
                    platform_fee=0,
                    tax_withheld_vat=0,
                    tax_withheld_pit=0,
                    actual_received=actual_amount,
                    discrepancy_amount=diff,
                    is_reconciled=False,
                )
                db.add(settlement)
            else:
                settlement.actual_received = actual_amount
                settlement.discrepancy_amount = diff
                settlement.is_reconciled = False

            await db.commit()
            return bank_tx, order, settlement, exception

    @staticmethod
    async def list_ledgers(
        db: AsyncSession, is_reconciled: Optional[bool] = None, limit: int = 50, offset: int = 0
    ) -> List[SettlementLedger]:
        query = select(SettlementLedger)
        if is_reconciled is not None:
            query = query.where(SettlementLedger.is_reconciled == is_reconciled)
        query = query.limit(limit).offset(offset)
        res = await db.execute(query)
        return list(res.scalars().all())

    @staticmethod
    async def list_exceptions(
        db: AsyncSession, status_filter: Optional[str] = None, limit: int = 50, offset: int = 0
    ) -> List[ReconciliationException]:
        query = select(ReconciliationException).order_by(desc(ReconciliationException.created_at))
        if status_filter:
            query = query.where(ReconciliationException.status == status_filter.upper())
        query = query.limit(limit).offset(offset)
        res = await db.execute(query)
        return list(res.scalars().all())

    @staticmethod
    async def resolve_exception(
        db: AsyncSession, exception_id: UUID, status: str, note: str
    ) -> ReconciliationException:
        exc = await db.scalar(
            select(ReconciliationException).where(ReconciliationException.id == exception_id)
        )
        if not exc:
            raise HTTPException(status_code=404, detail="Không tìm thấy bản ghi bất thường đối soát.")

        exc.status = status.upper()
        if exc.note:
            exc.note += f" | Giải trình: {note}"
        else:
            exc.note = f"Giải trình: {note}"

        await db.commit()
        await db.refresh(exc)
        return exc

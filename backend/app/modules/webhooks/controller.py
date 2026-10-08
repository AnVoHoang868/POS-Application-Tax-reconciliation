from typing import Optional
from fastapi import APIRouter, Depends, Header, HTTPException, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import settings
from app.core.security import verify_sepay_token
from app.dependencies.db import get_db
from app.core.responses import ApiResponse, ok
from app.modules.webhooks.schemas import SePayWebhookPayload
from app.modules.reconciliation.service import ReconciliationService

router = APIRouter(prefix="/webhooks", tags=["Webhooks"])


@router.post("/sepay", status_code=status.HTTP_200_OK, response_model=ApiResponse[dict])
async def receive_sepay_webhook(
    payload: SePayWebhookPayload,
    authorization: Optional[str] = Header(None),
    db: AsyncSession = Depends(get_db),
):
    """
    SePay Webhook Receiver:
    Called automatically when a bank transfer occurs.
    """
    if settings.SEPAY_API_KEY and settings.SEPAY_API_KEY != "test_sepay_api_key":
        if not verify_sepay_token(authorization):
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="Xác thực SePay Webhook không hợp lệ.",
            )

    bank_tx, order, settlement, exception = await ReconciliationService.process_sepay_webhook(
        db, payload
    )

    return ok({
        "bank_transaction_id": bank_tx.id,
        "bank_ref": bank_tx.bank_ref,
        "status": bank_tx.status,
        "matched_order_code": order.order_code if order else None,
        "reconciled": settlement.is_reconciled if settlement else False,
        "exception": (
            {
                "id": exception.id,
                "type": exception.exception_type,
                "amount_difference": exception.amount_difference,
                "note": exception.note,
            }
            if exception
            else None
        ),
    })

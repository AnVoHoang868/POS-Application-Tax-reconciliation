from typing import Optional
from pydantic import BaseModel, Field


class SePayWebhookPayload(BaseModel):
    """
    Schema for SePay Bank Transfer Webhook notification.
    Docs: https://sepay.vn/docs/webhook.html
    """
    id: int = Field(..., description="SePay transaction internal ID")
    gateway: Optional[str] = Field(None, description="Bank identifier (MB, VCB, ACB...)")
    transactionDate: Optional[str] = Field(None, description="Time in ISO/string format")
    accountNumber: Optional[str] = Field(None, description="Receiving bank account number")
    code: Optional[str] = Field(None, description="Transaction code from bank")
    content: str = Field(..., description="Transfer description from sender")
    transferType: Optional[str] = Field("in", description="'in' for incoming transfer")
    transferAmount: int = Field(..., ge=0, description="Amount in VNĐ (BIGINT)")
    accumulated: Optional[int] = Field(0, description="Account balance after transfer")
    subAccount: Optional[str] = Field(None, description="Virtual/sub account")
    referenceCode: Optional[str] = Field(None, description="Bank unique reference number")
    description: Optional[str] = Field(None, description="Raw description")

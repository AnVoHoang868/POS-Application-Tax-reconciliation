"""Schemas for provider webhooks (BR-REC-07) and the owner's webhook settings."""
from __future__ import annotations

from datetime import datetime
from typing import Literal, Optional

from pydantic import BaseModel, ConfigDict, Field


class SePayWebhookPayload(BaseModel):
    """
    Balance-change notification sent by SePay (JSON format). Field names are SePay's. Unknown fields are kept so
    the raw payload stored on the bank line is complete.
    """
    model_config = ConfigDict(extra="allow")

    id: int = Field(description="Mã giao dịch phía SePay; giống nhau qua các lần gửi lại")
    gateway: Optional[str] = Field(default=None, description="Tên ngân hàng, ví dụ MBBank")
    transactionDate: str = Field(description="YYYY-MM-DD HH:mm:ss, giờ Việt Nam")
    accountNumber: str = Field(min_length=1, max_length=100)
    subAccount: Optional[str] = None
    code: Optional[str] = Field(default=None, description="Mã thanh toán SePay tự nhận; PosTax tự dò lại từ content")
    content: Optional[str] = None
    transferType: Literal["in", "out"]
    transferAmount: int = Field(gt=0)
    accumulated: Optional[int] = None
    referenceCode: Optional[str] = None
    description: Optional[str] = None


class WebhookAck(BaseModel):
    """The exact body SePay requires to count a delivery as successful."""
    success: bool = True


class WebhookConfig(BaseModel):
    provider: str
    url_path: str = Field(description="Ghép sau tên miền công khai của backend để dán vào SePay")
    auth_header: str = Field(description="Định dạng tiêu đề xác thực SePay gửi kèm")
    secret_hint: str = Field(description="Vài ký tự cuối của khóa bí mật để phân biệt")
    created_at: datetime
    secret_rotated_at: datetime
    last_received_at: Optional[datetime] = None


class WebhookSecret(WebhookConfig):
    secret: str = Field(description="Khóa bí mật, chỉ trả về MỘT lần ngay khi tạo hoặc đổi")

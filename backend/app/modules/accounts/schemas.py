from __future__ import annotations

from datetime import datetime
from typing import Optional, List
from pydantic import BaseModel, ConfigDict, Field
from app.db.enum import AccountType, AccountStatus


class AccountCreateRequest(BaseModel):
    """
    Schema tạo mới tài khoản sổ quỹ (Két tiền mặt, Tài khoản ngân hàng, Ví điện tử).
    """
    name: str = Field(
        ...,
        min_length=1,
        max_length=255,
        description="Tên gọi tài khoản / két tiền (VD: 'Két tiền mặt quầy thu ngân', 'MB Bank')",
    )
    account_type: AccountType = Field(
        default=AccountType.CASH,
        description="Loại tài khoản: CASH (Tiền mặt), BANK (Ngân hàng), E_WALLET (Ví điện tử)",
    )
    account_number: Optional[str] = Field(
        default=None,
        max_length=100,
        description="Số tài khoản ngân hàng hoặc số điện thoại ví điện tử",
    )
    bank_name: Optional[str] = Field(
        default=None,
        max_length=100,
        description="Tên ngân hàng (VD: MB, Vietcombank, Techcombank, VPBank)",
    )
    branch: Optional[str] = Field(
        default=None,
        max_length=255,
        description="Chi nhánh ngân hàng",
    )
    account_holder_name: Optional[str] = Field(
        default=None,
        max_length=255,
        description="Tên chủ tài khoản",
    )
    initial_balance: int = Field(
        default=0,
        ge=0,
        description="Số dư ban đầu khi khai báo tài khoản (VNĐ)",
    )
    currency: str = Field(
        default="VND",
        max_length=10,
        description="Đơn vị tiền tệ",
    )
    is_default: bool = Field(
        default=False,
        description="Đặt làm tài khoản nhận tiền mặc định cho phương thức này",
    )
    description: Optional[str] = Field(
        default=None,
        description="Ghi chú / Mô tả chi tiết",
    )


class AccountUpdateRequest(BaseModel):
    """
    Schema cập nhật thông tin tài khoản sổ quỹ.
    """
    name: Optional[str] = Field(
        default=None,
        min_length=1,
        max_length=255,
        description="Tên gọi tài khoản",
    )
    account_number: Optional[str] = Field(
        default=None,
        max_length=100,
        description="Số tài khoản ngân hàng hoặc số điện thoại ví",
    )
    bank_name: Optional[str] = Field(
        default=None,
        max_length=100,
        description="Tên ngân hàng",
    )
    branch: Optional[str] = Field(
        default=None,
        max_length=255,
        description="Chi nhánh ngân hàng",
    )
    account_holder_name: Optional[str] = Field(
        default=None,
        max_length=255,
        description="Tên chủ tài khoản",
    )
    is_default: Optional[bool] = Field(
        default=None,
        description="Đặt làm tài khoản mặc định",
    )
    status: Optional[AccountStatus] = Field(
        default=None,
        description="Trạng thái tài khoản: ACTIVE, INACTIVE, CLOSED",
    )
    description: Optional[str] = Field(
        default=None,
        description="Ghi chú / Mô tả chi tiết",
    )


class AccountAdjustBalanceRequest(BaseModel):
    """
    Schema điều chỉnh số dư sổ quỹ (dùng khi kiểm quỹ thực tế hoặc đối soát số dư).
    """
    adjusted_balance: int = Field(
        ...,
        ge=0,
        description="Số dư thực tế mới sau khi kiểm đếm (VNĐ)",
    )
    reason: str = Field(
        ...,
        min_length=3,
        max_length=500,
        description="Lý do điều chỉnh số dư (VD: 'Kiểm kê két tiền cuối ca', 'Lệch tiền lẻ quầy thu ngân')",
    )


class AccountResponse(BaseModel):
    """
    Schema phản hồi thông tin chi tiết một tài khoản sổ quỹ.
    """
    model_config = ConfigDict(from_attributes=True)

    id: int
    store_id: int
    name: str
    account_type: str
    account_number: Optional[str] = None
    bank_name: Optional[str] = None
    branch: Optional[str] = None
    account_holder_name: Optional[str] = None
    initial_balance: int
    current_balance: int
    currency: str
    is_default: bool
    status: str
    description: Optional[str] = None
    created_at: datetime
    updated_at: Optional[datetime] = None


class AccountSummaryResponse(BaseModel):
    """
    Schema báo cáo tổng hợp tình hình tài chính các nguồn tiền trong cửa hàng.
    """
    total_balance: int = Field(..., description="Tổng số dư tất cả các nguồn tiền (VNĐ)")
    cash_balance: int = Field(..., description="Tổng số dư két tiền mặt (VNĐ)")
    bank_balance: int = Field(..., description="Tổng số dư tài khoản ngân hàng (VNĐ)")
    e_wallet_balance: int = Field(..., description="Tổng số dư ví điện tử (VNĐ)")
    total_accounts: int = Field(..., description="Tổng số tài khoản đang hoạt động")
    accounts: List[AccountResponse] = Field(default_factory=list, description="Danh sách các tài khoản")


class AccountDeleteResponse(BaseModel):
    """
    Schema phản hồi khi đóng hoặc xóa tài khoản sổ quỹ.
    """
    message: str
    account_id: int
    status: str

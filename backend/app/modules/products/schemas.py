from uuid import UUID
from decimal import Decimal
from typing import Optional
from pydantic import BaseModel, ConfigDict, Field
from app.modules.tax_compliance.schemas import TaxCategoryResponse


class ProductBase(BaseModel):
    sku: str = Field(..., max_length=100)
    name: str = Field(..., max_length=255)
    price: int = Field(..., ge=0, description="Giá sản phẩm (VNĐ, kiểu BIGINT)")
    tax_category_id: str = Field(
        default="DISTRIBUTION_GOODS",
        description="Mã nhóm thuế theo TT40 (mặc định: DISTRIBUTION_GOODS - Phân phối, cung cấp hàng hóa)"
    )
    unit: Optional[str] = Field(default="cái", max_length=50, description="Đơn vị tính")
    barcode: Optional[str] = Field(default=None, max_length=100, description="Mã vạch sản phẩm")
    cost_price: Optional[int] = Field(default=0, ge=0, description="Giá vốn / nhập (COGS)")


class ProductCreate(ProductBase):
    pass


class ProductUpdate(BaseModel):
    sku: Optional[str] = Field(default=None, max_length=100, description="Mã SKU sản phẩm")
    name: Optional[str] = Field(default=None, max_length=255, description="Tên sản phẩm")
    price: Optional[int] = Field(default=None, ge=0, description="Giá bán sản phẩm (VNĐ)")
    cost_price: Optional[int] = Field(default=None, ge=0, description="Giá vốn sản phẩm (VNĐ)")
    unit: Optional[str] = Field(default=None, max_length=50, description="Đơn vị tính")
    barcode: Optional[str] = Field(default=None, max_length=100, description="Mã vạch sản phẩm")
    tax_category_id: Optional[str] = Field(default=None, description="Mã nhóm thuế theo TT40")
    status: Optional[str] = Field(default=None, max_length=30, description="Trạng thái (ACTIVE, INACTIVE, OUT_OF_STOCK)")


class ProductResponse(ProductBase):
    id: UUID
    stock_quantity: Decimal = Decimal("0.000")
    status: str = "ACTIVE"
    tax_category: TaxCategoryResponse | None = None

    model_config = ConfigDict(from_attributes=True)


class ProductDeleteResponse(BaseModel):
    message: str = "Xóa sản phẩm thành công."
    product_id: UUID


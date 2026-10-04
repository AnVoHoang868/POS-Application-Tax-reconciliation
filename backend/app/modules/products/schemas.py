from __future__ import annotations

from uuid import UUID
from datetime import datetime, date
from decimal import Decimal
from typing import Optional, List
from pydantic import BaseModel, ConfigDict, Field
from app.modules.tax_compliance.schemas import TaxCategoryResponse


# ==========================================
# CATEGORY SCHEMAS
# ==========================================
class CategoryCreate(BaseModel):
    name: str = Field(..., min_length=1, max_length=255, description="Tên danh mục")
    description: Optional[str] = Field(None, max_length=1000, description="Mô tả danh mục")


class CategoryUpdate(BaseModel):
    name: Optional[str] = Field(None, min_length=1, max_length=255)
    description: Optional[str] = Field(None, max_length=1000)
    status: Optional[str] = Field(None, max_length=30)


class CategoryResponse(BaseModel):
    id: int
    store_id: int
    name: str
    description: Optional[str] = None
    status: str = "ACTIVE"
    created_at: datetime

    model_config = ConfigDict(from_attributes=True)


class CategoryListResponse(BaseModel):
    items: List[CategoryResponse]
    total: int


# ==========================================
# PRODUCT SCHEMAS
# ==========================================
class ProductBase(BaseModel):
    sku: Optional[str] = Field(None, max_length=100, description="Mã SKU (tự sinh nếu để trống)")
    name: str = Field(..., min_length=1, max_length=255, description="Tên sản phẩm")
    price: int = Field(..., ge=0, description="Giá bán lẻ (VNĐ, kiểu BIGINT)")
    cost_price: Optional[int] = Field(default=0, ge=0, description="Giá vốn / giá nhập (VNĐ)")
    unit: Optional[str] = Field(default="cái", max_length=50, description="Đơn vị tính")
    barcode: Optional[str] = Field(default=None, max_length=100, description="Mã vạch sản phẩm")
    category_id: Optional[int] = Field(default=None, description="ID nhóm danh mục")
    tax_category_id: str = Field(
        default="DISTRIBUTION_GOODS",
        description="Mã nhóm thuế TT40 (mặc định: DISTRIBUTION_GOODS)",
    )
    min_stock_alert: Optional[Decimal] = Field(default=Decimal("0.000"), ge=0, description="Ngưỡng cảnh báo tồn kho tối thiểu")
    track_warranty: Optional[bool] = Field(default=False, description="Theo dõi bảo hành")
    warranty_days: Optional[int] = Field(default=0, ge=0, description="Số ngày bảo hành")
    track_expiry: Optional[bool] = Field(default=False, description="Theo dõi hạn sử dụng (FEFO)")
    status: Optional[str] = Field(default="ACTIVE", max_length=30, description="ACTIVE, INACTIVE, OUT_OF_STOCK")
    business_status: Optional[str] = Field(default="ON_SALE", max_length=30, description="ON_SALE, STOP_SELLING")


class ProductCreate(ProductBase):
    stock_quantity: Optional[Decimal] = Field(default=Decimal("0.000"), description="Số lượng tồn khởi tạo (khóa mặc định = 0)")


class ProductUpdate(BaseModel):
    sku: Optional[str] = Field(default=None, max_length=100)
    name: Optional[str] = Field(default=None, max_length=255)
    price: Optional[int] = Field(default=None, ge=0)
    cost_price: Optional[int] = Field(default=None, ge=0)
    unit: Optional[str] = Field(default=None, max_length=50)
    barcode: Optional[str] = Field(default=None, max_length=100)
    category_id: Optional[int] = Field(default=None)
    tax_category_id: Optional[str] = Field(default=None)
    stock_quantity: Optional[Decimal] = Field(default=None)
    min_stock_alert: Optional[Decimal] = Field(default=None, ge=0)
    track_warranty: Optional[bool] = None
    warranty_days: Optional[int] = None
    track_expiry: Optional[bool] = None
    status: Optional[str] = Field(default=None, max_length=30)
    business_status: Optional[str] = Field(default=None, max_length=30)


class ProductResponse(ProductBase):
    id: UUID
    store_id: Optional[int] = None
    stock_quantity: Decimal = Decimal("0.000")
    status: str = "ACTIVE"
    business_status: str = "ON_SALE"
    is_deleted: bool = False
    created_at: Optional[datetime] = None
    updated_at: Optional[datetime] = None
    tax_category: Optional[TaxCategoryResponse] = None

    model_config = ConfigDict(from_attributes=True)


class ProductStaffResponse(BaseModel):
    """
    Masked product response for Cashier/Staff (hides cost_price).
    """
    id: UUID
    store_id: Optional[int] = None
    sku: str
    name: str
    price: int
    unit: Optional[str] = None
    barcode: Optional[str] = None
    category_id: Optional[int] = None
    tax_category_id: str
    stock_quantity: Decimal = Decimal("0.000")
    min_stock_alert: Decimal = Decimal("0.000")
    track_warranty: bool = False
    warranty_days: int = 0
    track_expiry: bool = False
    status: str = "ACTIVE"
    business_status: str = "ON_SALE"
    is_deleted: bool = False
    created_at: Optional[datetime] = None
    updated_at: Optional[datetime] = None
    tax_category: Optional[TaxCategoryResponse] = None

    model_config = ConfigDict(from_attributes=True)


class ProductListResponse(BaseModel):
    items: List[ProductResponse]
    total: int
    limit: int
    offset: int


class ProductDeleteResponse(BaseModel):
    message: str = "Xóa sản phẩm thành công."
    product_id: UUID


# ==========================================
# BATCH & STOCK MOVEMENT SCHEMAS
# ==========================================
class InventoryBatchResponse(BaseModel):
    id: UUID
    product_id: UUID
    batch_code: str
    manufacturing_date: Optional[date] = None
    expiry_date: date
    quantity: Decimal
    created_at: datetime

    model_config = ConfigDict(from_attributes=True)


class StockMovementResponse(BaseModel):
    id: UUID
    product_id: UUID
    batch_id: Optional[UUID] = None
    movement_type: str
    quantity: Decimal
    balance_after: Decimal
    unit_cost: int
    ref_type: Optional[str] = None
    ref_id: Optional[UUID] = None
    occurred_at: datetime

    model_config = ConfigDict(from_attributes=True)


class StockMovementListResponse(BaseModel):
    items: List[StockMovementResponse]
    total: int


class CatalogSyncResponse(BaseModel):
    categories: List[CategoryResponse]
    products: List[ProductResponse]
    deleted_product_ids: List[UUID]
    server_time: datetime


class ProductImageResponse(BaseModel):
    id: UUID
    product_id: UUID
    image_url: str
    is_primary: bool
    created_at: datetime

    model_config = ConfigDict(from_attributes=True)

from __future__ import annotations

import uuid
from datetime import datetime, date
from decimal import Decimal
from typing import Annotated, List, Literal, Optional
from uuid import UUID

from pydantic import AliasChoices, BaseModel, ConfigDict, Field, field_validator, model_validator

from app.db.enum import VatReductionStatus

ProductType = Literal["GOODS", "SERVICE", "COMBO"]
BusinessStatus = Literal["ON_SALE", "STOP_SELLING"]
Money = Annotated[int, Field(ge=0, le=999_999_999_999)]
SellingPrice = Annotated[int, Field(gt=0, le=999_999_999_999)]


class TaxCategoryResponse(BaseModel):
    id: str
    name: str
    vat_rate: Decimal
    pit_rate: Decimal
    rule_version: str

    model_config = ConfigDict(from_attributes=True)


# ==========================================
# CATEGORY SCHEMAS
# ==========================================
class CategoryCreate(BaseModel):
    name: str = Field(..., min_length=1, max_length=255, description="Tên danh mục")
    description: Optional[str] = Field(None, max_length=1000, description="Mô tả danh mục")


class CategoryUpdate(BaseModel):
    name: Optional[str] = Field(None, min_length=1, max_length=255)
    description: Optional[str] = Field(None, max_length=1000)
    status: Optional[Literal["ACTIVE", "INACTIVE"]] = None


class CategoryResponse(BaseModel):
    id: uuid.UUID
    store_id: uuid.UUID
    name: str
    description: Optional[str] = None
    status: str = "ACTIVE"
    created_at: datetime

    model_config = ConfigDict(from_attributes=True)


class CategoryListResponse(BaseModel):
    items: List[CategoryResponse]
    total: int


# ==========================================
# PRODUCT REQUESTS
# ==========================================
def _reject_direct_stock(values):
    """BR-PRD-02: stock changes only through documents (receipts, counts, sales)."""
    if isinstance(values, dict) and "stock_quantity" in values:
        raise ValueError("Không được nhập hoặc sửa tồn kho trực tiếp; hãy dùng phiếu nhập hoặc kiểm kê")
    return values


class ProductCreate(BaseModel):
    model_config = ConfigDict(extra="forbid")

    id: Optional[uuid.UUID] = Field(default=None, description="UUIDv7 do máy khách sinh; bỏ trống thì máy chủ sinh")
    sku: Optional[str] = Field(default=None, max_length=100, description="Bỏ trống thì máy chủ tự sinh (M2-R2)")
    barcode: Optional[str] = Field(default=None, max_length=100)
    name: str = Field(..., min_length=1, max_length=255)
    unit: Optional[str] = Field(default=None, max_length=50)
    product_type: ProductType = "GOODS"
    selling_price: SellingPrice
    purchase_price: Money = 0
    min_stock_alert: Decimal = Field(default=Decimal("0"), ge=0)
    tax_category_code: Optional[str] = Field(default=None, max_length=50, description="Bỏ trống: nhóm thuế mặc định của cửa hàng (M2-R8)")
    track_warranty: bool = False
    warranty_days: int = Field(default=0, ge=0, le=36500)
    track_expiry: bool = False
    category_id: Optional[uuid.UUID] = None
    business_status: BusinessStatus = "ON_SALE"

    @model_validator(mode="before")
    @classmethod
    def _no_direct_stock(cls, values):
        return _reject_direct_stock(values)

    @field_validator("id")
    @classmethod
    def _v7(cls, v):
        if v is not None and v.version != 7:
            raise ValueError("id phải là UUIDv7")
        return v


class ProductUpdate(BaseModel):
    """Partial update. Fields present with null clear the value only for `barcode` and `category_id`."""
    model_config = ConfigDict(extra="forbid")

    sku: Optional[str] = Field(default=None, max_length=100)
    barcode: Optional[str] = Field(default=None, max_length=100)
    name: Optional[str] = Field(default=None, min_length=1, max_length=255)
    unit: Optional[str] = Field(default=None, max_length=50)
    product_type: Optional[ProductType] = None
    selling_price: Optional[SellingPrice] = None
    purchase_price: Optional[Money] = None
    min_stock_alert: Optional[Decimal] = Field(default=None, ge=0)
    tax_category_code: Optional[str] = Field(default=None, max_length=50)
    track_warranty: Optional[bool] = None
    warranty_days: Optional[int] = Field(default=None, ge=0, le=36500)
    track_expiry: Optional[bool] = None
    category_id: Optional[uuid.UUID] = None
    business_status: Optional[BusinessStatus] = None
    vat_reduction_status: Optional[VatReductionStatus] = None  # M11: đánh dấu giảm VAT 20% (ND174)

    @model_validator(mode="before")
    @classmethod
    def _no_direct_stock(cls, values):
        return _reject_direct_stock(values)


class ComboComponentIn(BaseModel):
    product_id: uuid.UUID
    quantity: Decimal = Field(..., gt=0, max_digits=18, decimal_places=3)


class ComboUpdate(BaseModel):
    components: List[ComboComponentIn] = Field(..., min_length=1, max_length=50)


# ==========================================
# PRODUCT RESPONSES
# ==========================================
class ProductImageOut(BaseModel):
    id: UUID
    url: str = Field(validation_alias=AliasChoices("url", "image_url"))
    is_primary: bool = False

    model_config = ConfigDict(from_attributes=True, populate_by_name=True)


class ComboComponentOut(BaseModel):
    product_id: UUID
    sku: str
    name: str
    product_type: str
    quantity: Decimal
    image_url: Optional[str] = None


class ProductView(BaseModel):
    """What every authenticated role sees: no purchase_price, no average_cost (field absent)."""
    id: UUID
    store_id: Optional[uuid.UUID] = None
    sku: str
    barcode: Optional[str] = None
    name: str
    unit: Optional[str] = None
    product_type: str = "GOODS"
    is_inventory_tracked: bool = True
    selling_price: int
    stock_quantity: Decimal = Decimal("0.000")
    available_quantity: Optional[Decimal] = None  # COMBO only: min over components, null if no tracked component
    min_stock_alert: Decimal = Decimal("0.000")
    tax_category_code: str
    tax_category: Optional[TaxCategoryResponse] = None
    track_warranty: bool = False
    warranty_days: int = 0
    track_expiry: bool = False
    category_id: Optional[uuid.UUID] = None
    business_status: str = "ON_SALE"
    vat_reduction_status: VatReductionStatus = VatReductionStatus.UNREVIEWED
    images: List[ProductImageOut] = []
    components: List[ComboComponentOut] = []
    is_deleted: bool = False
    created_at: Optional[datetime] = None
    updated_at: Optional[datetime] = None

    model_config = ConfigDict(from_attributes=True)


class ProductDetail(ProductView):
    """Adds cost fields; returned only to users with product.write."""
    purchase_price: int = 0
    average_cost: int = 0


class CatalogComponent(BaseModel):
    product_id: UUID
    quantity: Decimal


class CatalogProductResponse(BaseModel):
    """Catalog cache row: never carries cost or stock (AGENT_FRONTEND 5.2)."""
    id: UUID
    store_id: Optional[uuid.UUID] = None
    sku: str
    barcode: Optional[str] = None
    name: str
    unit: Optional[str] = None
    product_type: str = "GOODS"
    is_inventory_tracked: bool = True
    selling_price: int
    min_stock_alert: Decimal = Decimal("0.000")
    tax_category_code: str
    track_warranty: bool = False
    warranty_days: int = 0
    track_expiry: bool = False
    category_id: Optional[uuid.UUID] = None
    business_status: str = "ON_SALE"
    image_url: Optional[str] = None
    components: List[CatalogComponent] = []
    updated_at: Optional[datetime] = None


class CatalogSyncResponse(BaseModel):
    categories: List[CategoryResponse]
    deleted_category_ids: List[UUID]
    products: List[CatalogProductResponse]
    deleted_product_ids: List[UUID]  # soft-deleted or STOP_SELLING
    server_time: datetime


# ==========================================
# BATCH & STOCK MOVEMENT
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


class ProductImageUploaded(BaseModel):
    image_id: UUID
    url: str
    is_primary: bool

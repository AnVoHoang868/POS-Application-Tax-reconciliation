from uuid import UUID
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


class ProductCreate(ProductBase):
    pass


class ProductResponse(ProductBase):
    id: UUID
    tax_category: TaxCategoryResponse | None = None

    model_config = ConfigDict(from_attributes=True)

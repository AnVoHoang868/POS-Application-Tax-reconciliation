from uuid import UUID
from datetime import datetime
from decimal import Decimal
from typing import List, Optional
from pydantic import BaseModel, ConfigDict, Field


class TaxCategoryResponse(BaseModel):
    id: str
    name: str
    vat_rate: Decimal
    pit_rate: Decimal
    rule_version: str

    model_config = ConfigDict(from_attributes=True)


class Form01CNKDItem(BaseModel):
    category_id: str
    col_09_industry: str
    col_10_target_code: str
    col_11_gross_revenue: int
    col_12_non_taxable_vat_rev: int = 0
    col_13_zero_rate_rev: int = 0
    col_14_vat_due: int
    col_15_taxable_pit_rev: int
    col_16_deductible_rev: int = 0
    col_17_pit_due: int


class TaxCalculationResponse(BaseModel):
    period: str
    year: int
    year_to_date_gross_revenue: int
    is_above_threshold: bool
    threshold_limit: int
    period_gross_revenue: int
    items: List[Form01CNKDItem]
    total_vat_due: int
    total_pit_due: int
    tax_withheld_total: int
    tax_payable: int


class TaxDeclarationCreate(BaseModel):
    period: str = Field(..., pattern=r"^\d{4}-Q[1-4]$", description="Ví dụ: '2026-Q3'")


class TaxDeclarationResponse(BaseModel):
    id: UUID
    period: str
    total_gross_revenue: int
    pos_gross_revenue: int
    platform_gross_revenue: int
    total_vat_due: int
    total_pit_due: int
    tax_withheld_total: int
    tax_payable: int
    is_above_threshold: bool
    xml_export_path: Optional[str]
    created_at: datetime

    model_config = ConfigDict(from_attributes=True)

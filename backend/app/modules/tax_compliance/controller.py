from uuid import UUID
from typing import List
from fastapi import APIRouter, Depends, HTTPException, Response, Query, status
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.dependencies.db import get_db
from app.core.responses import ApiResponse, ok
from app.db.models.tax import TaxDeclaration
from app.modules.tax_compliance.schemas import (
    TaxCategoryResponse,
    TaxCalculationResponse,
    TaxDeclarationCreate,
    TaxDeclarationResponse,
)
from app.modules.tax_compliance.service import TaxComplianceService

router = APIRouter(prefix="/tax", tags=["Tax Compliance & Form 01/CNKD"])


@router.get("/categories", response_model=ApiResponse[List[TaxCategoryResponse]])
async def list_tax_categories(db: AsyncSession = Depends(get_db)):
    return ok(await TaxComplianceService.list_categories(db))


@router.get("/calculate", response_model=ApiResponse[TaxCalculationResponse])
async def preview_tax_calculation(
    period: str = Query(..., description="Ví dụ: '2026-Q3'"),
    db: AsyncSession = Depends(get_db),
):
    """
    Tính toán thuế theo phương pháp kê khai định kỳ Quý, ánh xạ Mẫu 01/CNKD.
    Kiểm tra ngưỡng 1.000.000.000 VNĐ theo Nghị định 141/2026/NĐ-CP.
    """
    try:
        return ok(await TaxComplianceService.calculate_period_tax(db, period))
    except ValueError as e:
        raise HTTPException(status_code=400, detail=str(e))


@router.post("/declarations", response_model=ApiResponse[TaxDeclarationResponse], status_code=status.HTTP_201_CREATED)
async def create_tax_declaration(
    payload: TaxDeclarationCreate,
    db: AsyncSession = Depends(get_db),
):
    """
    Chốt số liệu và lưu Tờ khai thuế Quý (01/CNKD), xuất file XML.
    """
    try:
        declaration, _ = await TaxComplianceService.finalize_tax_declaration(db, payload.period)
        return ok(declaration, message="Chốt tờ khai thành công.")
    except ValueError as e:
        raise HTTPException(status_code=400, detail=str(e))


@router.get("/declarations", response_model=ApiResponse[List[TaxDeclarationResponse]])
async def list_tax_declarations(
    limit: int = Query(50, ge=1, le=200),
    offset: int = Query(0, ge=0),
    db: AsyncSession = Depends(get_db),
):
    return ok(await TaxComplianceService.list_declarations(db, limit, offset))


@router.get("/declarations/{declaration_id}/xml")
async def download_declaration_xml(
    declaration_id: UUID,
    db: AsyncSession = Depends(get_db),
):
    decl = await db.scalar(select(TaxDeclaration).where(TaxDeclaration.id == declaration_id))
    if not decl or not decl.xml_export_path:
        raise HTTPException(status_code=404, detail="Không tìm thấy file XML tờ khai thuế.")

    try:
        with open(decl.xml_export_path, "r", encoding="utf-8") as f:
            xml_data = f.read()
    except FileNotFoundError:
        raise HTTPException(status_code=404, detail="File XML không còn tồn tại trên server.")

    return Response(
        content=xml_data,
        media_type="application/xml",
        headers={
            "Content-Disposition": f"attachment; filename=01_CNKD_{decl.period}.xml"
        },
    )

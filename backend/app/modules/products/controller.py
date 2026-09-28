from uuid import UUID
from typing import List
from fastapi import APIRouter, Depends, HTTPException, Query, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.dependencies.db import get_db
from app.dependencies.auth import CurrentManagerOrAdmin
from app.modules.products.schemas import (
    ProductCreate,
    ProductUpdate,
    ProductResponse,
    ProductDeleteResponse,
)
from app.modules.products.service import ProductService

router = APIRouter(prefix="/products", tags=["Products & Catalog"])


@router.get("/", response_model=List[ProductResponse], summary="Lấy danh sách sản phẩm")
async def list_products(
    limit: int = Query(50, ge=1, le=200),
    offset: int = Query(0, ge=0),
    db: AsyncSession = Depends(get_db),
):
    return await ProductService.list_products(db, limit, offset)


@router.post("/", response_model=ProductResponse, status_code=status.HTTP_201_CREATED, summary="Tạo mới sản phẩm")
async def create_product(
    payload: ProductCreate,
    db: AsyncSession = Depends(get_db),
):
    return await ProductService.create_product(db, payload)


@router.get("/{product_id}", response_model=ProductResponse, summary="Xem chi tiết sản phẩm")
async def get_product(
    product_id: UUID,
    db: AsyncSession = Depends(get_db),
):
    product = await ProductService.get_by_id(db, product_id)
    if not product:
        raise HTTPException(status_code=404, detail="Không tìm thấy sản phẩm.")
    return product


@router.put("/{product_id}", response_model=ProductResponse, summary="[Admin/Manager Only] Cập nhật toàn bộ thông tin sản phẩm (Update)")
@router.patch("/{product_id}", response_model=ProductResponse, summary="[Admin/Manager Only] Cập nhật từng phần thông tin sản phẩm (Partial Update)")
async def update_product(
    product_id: UUID,
    payload: ProductUpdate,
    current_user: CurrentManagerOrAdmin,
    db: AsyncSession = Depends(get_db),
):
    """
    Quyền: ADMIN hoặc MANAGER.
    Cập nhật thông tin chi tiết sản phẩm.
    """
    return await ProductService.update_product(db, product_id, payload)


@router.delete("/{product_id}", response_model=ProductDeleteResponse, summary="[Admin/Manager Only] Xóa sản phẩm (Soft-delete)")
async def delete_product(
    product_id: UUID,
    current_user: CurrentManagerOrAdmin,
    db: AsyncSession = Depends(get_db),
):
    """
    Quyền: ADMIN hoặc MANAGER.
    Xóa mềm sản phẩm để bảo vệ tính toàn vẹn của các đơn hàng đã tạo trước đó.
    """
    await ProductService.delete_product(db, product_id)
    return ProductDeleteResponse(
        message="Xóa sản phẩm thành công.",
        product_id=product_id,
    )



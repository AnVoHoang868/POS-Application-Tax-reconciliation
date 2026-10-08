from __future__ import annotations

import uuid
from typing import List, Optional
from datetime import datetime, timezone
from fastapi import APIRouter, Depends, HTTPException, Query, status
from sqlalchemy import select, or_, func
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import selectinload

from app.db.enum import UserRole
from app.db.models.user import User
from app.db.models.product import Product
from app.db.models.category import Category
from app.dependencies.db import get_db
from app.core.responses import ApiResponse, ok
from app.dependencies.auth import CurrentUser, CurrentManagerOrAdmin
from app.modules.products.schemas import (
    ProductCreate,
    ProductUpdate,
    ProductResponse,
    ProductStaffResponse,
    ProductListResponse,
    CategoryCreate,
    CategoryUpdate,
    CategoryResponse,
    CategoryListResponse,
    InventoryBatchResponse,
    StockMovementResponse,
    StockMovementListResponse,
    CatalogSyncResponse,
)
from app.modules.products.service import (
    ProductService,
    CategoryService,
    InventoryBatchService,
    StockMovementService,
)

router = APIRouter(prefix="/products", tags=["Products & Catalog"])
categories_router = APIRouter(prefix="/categories", tags=["Categories"])
sync_router = APIRouter(prefix="/sync", tags=["Catalog Synchronization"])


# ==========================================
# CATEGORY ENDPOINTS
# ==========================================
@categories_router.get("", response_model=ApiResponse[CategoryListResponse], summary="Lấy danh sách nhóm danh mục")
@categories_router.get("/", response_model=ApiResponse[CategoryListResponse], include_in_schema=False)
async def list_categories(
    current_user: CurrentUser,
    db: AsyncSession = Depends(get_db),
):
    items = await CategoryService.list_categories(db, current_user)
    return ok(CategoryListResponse(items=items, total=len(items)))


@categories_router.post("", response_model=ApiResponse[CategoryResponse], status_code=status.HTTP_201_CREATED, summary="[Admin/Manager] Tạo danh mục mới")
@categories_router.post("/", response_model=ApiResponse[CategoryResponse], status_code=status.HTTP_201_CREATED, include_in_schema=False)
async def create_category(
    payload: CategoryCreate,
    current_user: CurrentManagerOrAdmin,
    db: AsyncSession = Depends(get_db),
):
    return ok(await CategoryService.create_category(db, current_user, payload), message="Tạo danh mục thành công.")


@categories_router.patch("/{category_id}", response_model=ApiResponse[CategoryResponse], summary="[Admin/Manager] Cập nhật danh mục")
async def update_category(
    category_id: int,
    payload: CategoryUpdate,
    current_user: CurrentManagerOrAdmin,
    db: AsyncSession = Depends(get_db),
):
    return ok(await CategoryService.update_category(db, category_id, current_user, payload), message="Cập nhật danh mục thành công.")


@categories_router.delete("/{category_id}", response_model=ApiResponse[None], summary="[Admin/Manager] Xóa danh mục")
async def delete_category(
    category_id: int,
    current_user: CurrentManagerOrAdmin,
    db: AsyncSession = Depends(get_db),
):
    await CategoryService.delete_category(db, category_id, current_user)
    return ok(message="Xóa danh mục thành công.")


# ==========================================
# PRODUCT ENDPOINTS
# ==========================================
@router.get("", response_model=ApiResponse[ProductListResponse], summary="Lấy danh sách sản phẩm")
@router.get("/", response_model=ApiResponse[ProductListResponse], include_in_schema=False)
async def list_products(
    current_user: CurrentUser,
    limit: int = Query(50, ge=1, le=200),
    offset: int = Query(0, ge=0),
    keyword: Optional[str] = Query(None, alias="keyword"),
    q: Optional[str] = Query(None, alias="q"),
    category_id: Optional[int] = Query(None, alias="categoryId"),
    business_status: Optional[str] = Query(None, alias="businessStatus"),
    low_stock: Optional[bool] = Query(None, alias="lowStock"),
    include_deleted: bool = Query(False, alias="include_deleted"),
    db: AsyncSession = Depends(get_db),
):
    """
    Danh sách sản phẩm theo cửa hàng.
    Hỗ trợ tìm kiếm theo từ khóa (tên, SKU, barcode), lọc danh mục, trạng thái.
    Ẩn giá vốn đối với nhân viên thu ngân (STAFF).
    """
    search_term = keyword or q
    result = await ProductService.list_products(
        db=db,
        current_user=current_user,
        limit=limit,
        offset=offset,
        keyword=search_term,
        category_id=category_id,
        business_status=business_status,
        low_stock=low_stock,
        include_deleted=include_deleted,
    )

    items = result["items"]
    # Mask cost_price for STAFF
    if current_user.role == UserRole.STAFF.value:
        masked_items = []
        for item in items:
            p_dict = ProductResponse.model_validate(item).model_dump()
            p_dict["cost_price"] = 0
            masked_items.append(ProductResponse.model_validate(p_dict))
        items = masked_items
    else:
        items = [ProductResponse.model_validate(item) for item in items]

    return ok(ProductListResponse(
        items=items,
        total=result["total"],
        limit=limit,
        offset=offset,
    ))


@router.post("", response_model=ApiResponse[ProductResponse], status_code=status.HTTP_201_CREATED, summary="[Admin/Manager] Tạo mới sản phẩm")
@router.post("/", response_model=ApiResponse[ProductResponse], status_code=status.HTTP_201_CREATED, include_in_schema=False)
async def create_product(
    payload: ProductCreate,
    current_user: CurrentManagerOrAdmin,
    db: AsyncSession = Depends(get_db),
):
    """
    Tạo sản phẩm mới cho cửa hàng hiện tại.
    Khóa cứng tồn kho = 0 nếu không nhập.
    """
    product = await ProductService.create_product(db, current_user, payload)
    return ok(ProductResponse.model_validate(product), message="Tạo sản phẩm thành công.")


@router.get("/barcode/{barcode}", response_model=ApiResponse[ProductResponse], summary="Tra cứu nhanh bằng barcode (Quét camera)")
@router.get("/by-barcode/{barcode}", response_model=ApiResponse[ProductResponse], include_in_schema=False)
async def get_product_by_barcode(
    barcode: str,
    current_user: CurrentUser,
    db: AsyncSession = Depends(get_db),
):
    product = await ProductService.get_by_barcode(db, barcode, current_user)
    if not product:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=f"Không tìm thấy sản phẩm có mã vạch '{barcode}' trong cửa hàng.",
        )
    resp = ProductResponse.model_validate(product)
    if current_user.role == UserRole.STAFF.value:
        resp.cost_price = 0
    return ok(resp)


@router.get("/{product_id}", response_model=ApiResponse[ProductResponse], summary="Xem chi tiết sản phẩm")
async def get_product(
    product_id: uuid.UUID,
    current_user: CurrentUser,
    db: AsyncSession = Depends(get_db),
):
    product = await ProductService.get_by_id(db, product_id, current_user)
    if not product:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Không tìm thấy sản phẩm trong cửa hàng.",
        )
    resp = ProductResponse.model_validate(product)
    if current_user.role == UserRole.STAFF.value:
        resp.cost_price = 0
    return ok(resp)


@router.put("/{product_id}", response_model=ApiResponse[ProductResponse], summary="[Admin/Manager] Cập nhật toàn bộ sản phẩm")
@router.patch("/{product_id}", response_model=ApiResponse[ProductResponse], summary="[Admin/Manager] Cập nhật từng phần sản phẩm")
async def update_product(
    product_id: uuid.UUID,
    payload: ProductUpdate,
    current_user: CurrentManagerOrAdmin,
    db: AsyncSession = Depends(get_db),
):
    product = await ProductService.update_product(db, product_id, current_user, payload)
    return ok(ProductResponse.model_validate(product), message="Cập nhật sản phẩm thành công.")


@router.delete("/{product_id}", response_model=ApiResponse[None], summary="[Admin/Manager] Xóa mềm sản phẩm")
async def delete_product(
    product_id: uuid.UUID,
    current_user: CurrentManagerOrAdmin,
    db: AsyncSession = Depends(get_db),
):
    await ProductService.delete_product(db, product_id, current_user)
    return ok(message="Xóa sản phẩm thành công.")


@router.post("/{product_id}/restore", response_model=ApiResponse[ProductResponse], summary="[Admin/Manager] Khôi phục sản phẩm đã xóa mềm")
async def restore_product(
    product_id: uuid.UUID,
    current_user: CurrentManagerOrAdmin,
    db: AsyncSession = Depends(get_db),
):
    product = await ProductService.restore_product(db, product_id, current_user)
    return ok(ProductResponse.model_validate(product), message="Khôi phục sản phẩm thành công.")


# ==========================================
# BATCHES & STOCK MOVEMENTS
# ==========================================
@router.get("/{product_id}/batches", response_model=ApiResponse[List[InventoryBatchResponse]], summary="[Admin/Manager] Tra cứu danh sách lô hàng (FEFO)")
async def list_product_batches(
    product_id: uuid.UUID,
    current_user: CurrentManagerOrAdmin,
    only_available: bool = Query(True, alias="onlyAvailable"),
    db: AsyncSession = Depends(get_db),
):
    batches = await InventoryBatchService.list_batches(db, product_id, current_user, only_available)
    return ok([InventoryBatchResponse.model_validate(b) for b in batches])


@router.get("/{product_id}/stock-movements", response_model=ApiResponse[StockMovementListResponse], summary="[Admin/Manager] Tra cứu sổ cái kho")
async def list_product_stock_movements(
    product_id: uuid.UUID,
    current_user: CurrentManagerOrAdmin,
    limit: int = Query(50, ge=1, le=200),
    offset: int = Query(0, ge=0),
    movement_type: Optional[str] = Query(None, alias="movementType"),
    db: AsyncSession = Depends(get_db),
):
    res = await StockMovementService.list_stock_movements(
        db, product_id, current_user, limit, offset, movement_type
    )
    return ok(StockMovementListResponse(
        items=[StockMovementResponse.model_validate(m) for m in res["items"]],
        total=res["total"],
    ))


# ==========================================
# CATALOG DELTA SYNC
# ==========================================
@sync_router.get("/catalog", response_model=ApiResponse[CatalogSyncResponse], summary="Đồng bộ danh mục ngoại tuyến (Delta Sync)")
async def sync_catalog(
    current_user: CurrentUser,
    updated_since: Optional[datetime] = Query(None, alias="updatedSince"),
    db: AsyncSession = Depends(get_db),
):
    """
    Trả về danh sách sản phẩm và danh mục có cập nhật sau `updatedSince`
    kèm danh sách ID sản phẩm đã bị xóa mềm hoặc ngừng bán.
    """
    since = updated_since or datetime.fromtimestamp(0, tz=timezone.utc)

    # Updated categories
    cat_stmt = select(Category).where(
        Category.store_id == current_user.store_id,
        func.coalesce(Category.updated_at, Category.created_at) >= since,
    )
    cats = list((await db.execute(cat_stmt)).scalars().all())

    # Updated products
    prod_stmt = (
        select(Product)
        .options(selectinload(Product.tax_category), selectinload(Product.category))
        .where(
            Product.store_id == current_user.store_id,
            func.coalesce(Product.updated_at, Product.created_at) >= since,
            Product.is_deleted.is_(False),
        )
    )
    prods = list((await db.execute(prod_stmt)).scalars().all())

    # Deleted or stopped products
    deleted_stmt = select(Product.id).where(
        Product.store_id == current_user.store_id,
        func.coalesce(Product.updated_at, Product.created_at) >= since,
        or_(Product.is_deleted.is_(True), Product.business_status == "STOP_SELLING"),
    )
    deleted_ids = list((await db.execute(deleted_stmt)).scalars().all())

    return ok(CatalogSyncResponse(
        categories=[CategoryResponse.model_validate(c) for c in cats],
        products=[ProductResponse.model_validate(p) for p in prods],
        deleted_product_ids=deleted_ids,
        server_time=datetime.now(timezone.utc),
    ))

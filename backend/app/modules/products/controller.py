from __future__ import annotations

import uuid
from app.core.config import settings
from datetime import date, datetime
from typing import Annotated, List, Optional

from fastapi import APIRouter, Depends, File, Query, Response, UploadFile, status
from fastapi.encoders import jsonable_encoder
from fastapi.responses import JSONResponse
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.core.pagination import Page, clamp_limit, decode_cursor, encode_cursor
from app.db.models.user import User
from app.dependencies.auth import CurrentUser, permissions_of, require_any_permission, require_permission
from app.dependencies.db import get_db
from app.modules.products.schemas import (
    CatalogSyncResponse,
    CategoryCreate,
    CategoryListResponse,
    CategoryResponse,
    CategoryUpdate,
    ComboUpdate,
    InventoryBatchResponse,
    ProductCreate,
    ProductDetail,
    ProductImageUploaded,
    ProductType,
    ProductUpdate,
    ProductView,
    BusinessStatus,
    StockMovementResponse,
)
from app.modules.products.service import (
    CatalogService,
    CategoryService,
    InventoryBatchService,
    ProductService,
    StockMovementService,
    to_view,
)

ProductWriter = Annotated[User, Depends(require_permission("product.write"))]
# The batch list carries no cost and the stock-count form needs it, so stock.count alone may read it.
BatchReader = Annotated[User, Depends(require_any_permission("product.write", "stock.count"))]
DbSession = Annotated[AsyncSession, Depends(get_db)]

router = APIRouter(prefix="/products", tags=["Products & Catalog"])
categories_router = APIRouter(prefix="/categories", tags=["Categories"])
sync_router = APIRouter(prefix="/sync", tags=["Catalog Synchronization"])


def _with_cost(user: User) -> bool:
    """purchase_price / average_cost are visible only with product.write (ROADMAP M2 section 3)."""
    return "product.write" in permissions_of(user)


def _json(model, status_code: int = 200) -> JSONResponse:
    """Serialise a role-dependent model as-is (the response_model would re-add hidden fields)."""
    return JSONResponse(jsonable_encoder(model), status_code=status_code)


# ==========================================
# CATEGORIES
# ==========================================
@categories_router.get("", response_model=CategoryListResponse, summary="Danh sách danh mục (một cấp)")
@categories_router.get("/", response_model=CategoryListResponse, include_in_schema=False)
async def list_categories(current_user: CurrentUser, db: DbSession):
    items = await CategoryService.list_categories(db, current_user)
    return CategoryListResponse(items=items, total=len(items))


@categories_router.post("", response_model=CategoryResponse, status_code=status.HTTP_201_CREATED,
                        summary="[product.write] Tạo danh mục")
@categories_router.post("/", response_model=CategoryResponse, status_code=status.HTTP_201_CREATED,
                        include_in_schema=False)
async def create_category(payload: CategoryCreate, current_user: ProductWriter, db: DbSession):
    return await CategoryService.create_category(db, current_user, payload)


@categories_router.patch("/{category_id}", response_model=CategoryResponse, summary="[product.write] Sửa danh mục")
async def update_category(category_id: uuid.UUID, payload: CategoryUpdate, current_user: ProductWriter,
                          db: DbSession):
    return await CategoryService.update_category(db, category_id, current_user, payload)


@categories_router.delete("/{category_id}", status_code=status.HTTP_204_NO_CONTENT,
                          summary="[product.write] Xóa danh mục (chỉ khi trống)")
async def delete_category(category_id: uuid.UUID, current_user: ProductWriter, db: DbSession):
    await CategoryService.delete_category(db, category_id, current_user)
    return Response(status_code=status.HTTP_204_NO_CONTENT)


# ==========================================
# PRODUCTS
# ==========================================
@router.get("", response_model=Page[ProductDetail], summary="Danh sách sản phẩm")
@router.get("/", response_model=Page[ProductDetail], include_in_schema=False)
async def list_products(
    current_user: CurrentUser, db: DbSession,
    limit: int = Query(50, ge=1, le=200),
    cursor: Optional[str] = None,
    q: Optional[str] = None,
    category_id: Optional[uuid.UUID] = None,
    product_type: Optional[ProductType] = None,
    business_status: Optional[BusinessStatus] = None,
    low_stock: Optional[bool] = None,
    near_expiry: Optional[bool] = None,
    include_deleted: bool = False,
):
    """Giá nhập và giá vốn chỉ có trong kết quả khi người gọi có quyền `product.write` (trường vắng hẳn)."""
    limit = clamp_limit(limit)
    offset = decode_cursor(cursor)
    result = await ProductService.list_products(
        db, current_user, limit=limit, offset=offset, keyword=q, category_id=category_id,
        product_type=product_type, business_status=business_status, low_stock=low_stock,
        near_expiry=near_expiry, include_deleted=include_deleted)
    with_cost = _with_cost(current_user)
    items = [to_view(p, with_cost=with_cost) for p in result["items"]]
    next_cursor = encode_cursor(offset + limit) if offset + limit < result["total"] else None
    return _json({"items": items, "next_cursor": next_cursor, "total": result["total"]})


@router.post("", response_model=ProductDetail, status_code=status.HTTP_201_CREATED,
             summary="[product.write] Tạo sản phẩm (tồn = 0)")
@router.post("/", response_model=ProductDetail, status_code=status.HTTP_201_CREATED, include_in_schema=False)
async def create_product(payload: ProductCreate, current_user: ProductWriter, db: DbSession):
    """Gửi lại cùng `id` và cùng nội dung trả 200 với sản phẩm đã tạo; khác nội dung trả 409 `DUPLICATE_REQUEST`."""
    product, created = await ProductService.create_product(db, current_user, payload)
    return _json(to_view(product, with_cost=True), 201 if created else 200)


@router.get("/by-barcode/{barcode}", response_model=ProductDetail, summary="Tra cứu bằng mã vạch (quét camera)")
@router.get("/barcode/{barcode}", response_model=ProductDetail, include_in_schema=False)  # legacy path
async def get_product_by_barcode(barcode: str, current_user: CurrentUser, db: DbSession):
    product = await ProductService.get_by_barcode(db, barcode, current_user)
    if not product:
        raise AppError("NOT_FOUND", f"Không tìm thấy sản phẩm có mã vạch '{barcode}' trong cửa hàng", 404)
    return _json(to_view(product, with_cost=_with_cost(current_user)))


@router.get("/{product_id}", response_model=ProductDetail, summary="Chi tiết sản phẩm, kèm thành phần combo và tồn khả dụng")
async def get_product(product_id: uuid.UUID, current_user: CurrentUser, db: DbSession):
    product = await ProductService.get_by_id(db, product_id, current_user)
    if not product:
        raise AppError("NOT_FOUND", "Không tìm thấy sản phẩm trong cửa hàng", 404)
    return _json(to_view(product, with_cost=_with_cost(current_user)))


@router.patch("/{product_id}", response_model=ProductDetail, summary="[product.write] Sửa sản phẩm")
async def update_product(product_id: uuid.UUID, payload: ProductUpdate, current_user: ProductWriter, db: DbSession):
    product = await ProductService.update_product(db, product_id, current_user, payload)
    return _json(to_view(product, with_cost=True))


@router.delete("/{product_id}", status_code=status.HTTP_204_NO_CONTENT, summary="[product.write] Xóa mềm (chỉ khi hết tồn)")
async def delete_product(product_id: uuid.UUID, current_user: ProductWriter, db: DbSession):
    await ProductService.delete_product(db, product_id, current_user)
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.post("/{product_id}/restore", response_model=ProductDetail, summary="[product.write] Khôi phục sản phẩm đã xóa")
async def restore_product(product_id: uuid.UUID, current_user: ProductWriter, db: DbSession):
    product = await ProductService.restore_product(db, product_id, current_user)
    return _json(to_view(product, with_cost=True))


@router.put("/{product_id}/combo", response_model=ProductDetail, summary="[product.write] Đặt toàn bộ thành phần combo")
async def set_combo(product_id: uuid.UUID, payload: ComboUpdate, current_user: ProductWriter, db: DbSession):
    product = await ProductService.set_combo(db, product_id, current_user, payload)
    return _json(to_view(product, with_cost=True))


# ---------------------------------------------------------------- images
@router.post("/{product_id}/images", response_model=ProductImageUploaded, status_code=status.HTTP_201_CREATED,
             summary="[product.write] Tải ảnh (multipart, tối đa 5 ảnh, nén về WebP)")
async def upload_image(product_id: uuid.UUID, current_user: ProductWriter, db: DbSession,
                       file: UploadFile = File(...)):
    # Read at most limit + 1 bytes: the media service rejects anything over the limit, and a huge upload never fills memory.
    raw = await file.read(settings.PRODUCT_IMAGE_MAX_UPLOAD_BYTES + 1)
    img = await ProductService.add_image(db, product_id, current_user, raw)
    return ProductImageUploaded(image_id=img.id, url=img.image_url, is_primary=img.is_primary)


@router.delete("/{product_id}/images/{image_id}", status_code=status.HTTP_204_NO_CONTENT,
               summary="[product.write] Xóa ảnh")
async def delete_image(product_id: uuid.UUID, image_id: uuid.UUID, current_user: ProductWriter, db: DbSession):
    await ProductService.delete_image(db, product_id, image_id, current_user)
    return Response(status_code=status.HTTP_204_NO_CONTENT)


# ---------------------------------------------------------------- batches & ledger
@router.get("/{product_id}/batches", response_model=List[InventoryBatchResponse],
            summary="[product.write hoặc stock.count] Các lô còn tồn, theo hạn dùng (FEFO)")
async def list_product_batches(product_id: uuid.UUID, current_user: BatchReader, db: DbSession,
                               only_available: bool = True):
    batches = await InventoryBatchService.list_batches(db, product_id, current_user, only_available)
    return [InventoryBatchResponse.model_validate(b) for b in batches]


@router.get("/{product_id}/stock-movements", response_model=Page[StockMovementResponse],
            summary="[product.write] Sổ kho của sản phẩm")
async def list_product_stock_movements(
    product_id: uuid.UUID, current_user: ProductWriter, db: DbSession,
    limit: int = Query(50, ge=1, le=200),
    cursor: Optional[str] = None,
    movement_type: Optional[str] = None,
    date_from: Optional[date] = Query(None, alias="from"),
    date_to: Optional[date] = Query(None, alias="to"),
):
    if date_from and date_to and date_from > date_to:
        raise AppError("VALIDATION_FAILED", "Khoảng ngày không hợp lệ", 400,
                       {"fields": [{"field": "from", "message": "after_to"}]})
    limit = clamp_limit(limit)
    offset = decode_cursor(cursor)
    res = await StockMovementService.list_stock_movements(
        db, product_id, current_user, limit, offset, movement_type, date_from, date_to)
    next_cursor = encode_cursor(offset + limit) if offset + limit < res["total"] else None
    return Page[StockMovementResponse](
        items=[StockMovementResponse.model_validate(m) for m in res["items"]],
        next_cursor=next_cursor, total=res["total"])


# ==========================================
# CATALOG DELTA SYNC
# ==========================================
@sync_router.get("/catalog", response_model=CatalogSyncResponse, summary="Đồng bộ danh mục về máy (delta)")
async def sync_catalog(current_user: CurrentUser, db: DbSession, updated_since: Optional[datetime] = None):
    """Bản đệm để mở nhanh: không có giá nhập, giá vốn, tồn kho. Mọi giao dịch vẫn kiểm lại ở máy chủ."""
    return await CatalogService.delta(db, current_user, updated_since)

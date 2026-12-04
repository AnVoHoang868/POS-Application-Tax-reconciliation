from __future__ import annotations

import json
import math
import uuid
from datetime import date, datetime, time, timedelta, timezone
from decimal import Decimal
from typing import Any, Dict, List, Optional
from zoneinfo import ZoneInfo

from sqlalchemy import and_, delete, exists, func, or_, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy import inspect as sa_inspect
from sqlalchemy.orm import selectinload

from app.core.config import settings
from app.services.ledger import vn_day_start_utc, vn_next_day_start_utc
from app.core.errors import AppError
from app.core.ids import new_uuid7
from app.db.models.category import Category
from app.db.models.inventory import ImportReceipt, ImportReceiptDetail
from app.db.models.invoice import InvoiceDetail
from app.db.models.product import (
    ComboComponent,
    InventoryBatch,
    Product,
    ProductImage,
    StockMovement,
)
from app.db.models.store import Store
from app.db.models.tax import TaxCategory
from app.db.models.user import User
from app.modules.products.schemas import (
    CatalogComponent,
    CatalogProductResponse,
    CatalogSyncResponse,
    CategoryCreate,
    CategoryResponse,
    CategoryUpdate,
    ComboComponentOut,
    ComboUpdate,
    ProductCreate,
    ProductDetail,
    ProductUpdate,
    ProductView,
)
from app.services import media
from app.services.audit import audit
from app.services.quota import enforce_limit

VN_TZ = ZoneInfo("Asia/Ho_Chi_Minh")
DEFAULT_TAX_CODE = "DISTRIBUTION_GOODS"
INVENTORY_TYPES = {"GOODS"}  # SERVICE and COMBO never hold their own stock


def _not_found(what: str = "sản phẩm") -> AppError:
    return AppError("NOT_FOUND", f"Không tìm thấy {what} trong cửa hàng", 404)


def _field_error(field: str, message: str) -> AppError:
    return AppError("VALIDATION_FAILED", "Dữ liệu gửi lên không hợp lệ", 400,
                    {"fields": [{"field": field, "message": message}]})


def _like(keyword: str) -> str:
    esc = keyword.strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
    return f"%{esc}%"


def vn_day_start(d: date) -> datetime:
    return vn_day_start_utc(d)


def _load_opts():
    return (
        selectinload(Product.tax_category),
        selectinload(Product.images),
        selectinload(Product.combo_components).selectinload(ComboComponent.component).selectinload(Product.images),
    )


# ---------------------------------------------------------------- serialisation
def _component_image(comp: Product) -> Optional[str]:
    """Primary image URL of a combo component; None when images are not loaded (no lazy IO in async)."""
    if "images" in sa_inspect(comp).unloaded:
        return None
    imgs = list(comp.images or [])
    if not imgs:
        return None
    return (next((i for i in imgs if i.is_primary), imgs[0])).image_url


def combo_available(product: Product) -> Optional[Decimal]:
    """Whole combos that can be sold now: min over tracked components of floor(stock / qty).

    SERVICE components do not limit. None = no tracked component (unlimited).
    """
    if product.product_type != "COMBO":
        return None
    if not product.combo_components:
        return Decimal("0")
    best: Optional[int] = None
    for cc in product.combo_components:
        comp = cc.component
        if comp is None or not comp.is_inventory_tracked:
            continue
        n = math.floor(Decimal(comp.stock_quantity) / Decimal(cc.quantity))
        best = n if best is None else min(best, n)
    return None if best is None else Decimal(max(best, 0))


def combo_cost(product: Product) -> int:
    """BR-PRD-06: a combo's cost is the sum of its components' cost."""
    total = Decimal(0)
    for cc in product.combo_components:
        if cc.component is not None:
            total += Decimal(cc.quantity) * cc.component.average_cost
    return int(total.to_integral_value())


def to_view(product: Product, *, with_cost: bool) -> ProductView:
    data = ProductView.model_validate(product).model_dump()
    data["available_quantity"] = combo_available(product)
    data["components"] = [
        ComboComponentOut(
            product_id=cc.component_product_id, sku=cc.component.sku, name=cc.component.name,
            product_type=cc.component.product_type, quantity=cc.quantity,
            image_url=_component_image(cc.component),
        ).model_dump()
        for cc in product.combo_components if cc.component is not None
    ]
    if with_cost:
        is_combo = product.product_type == "COMBO"
        return ProductDetail(
            **data,
            purchase_price=combo_cost(product) if is_combo else product.purchase_price,
            average_cost=combo_cost(product) if is_combo else product.average_cost,
        )
    return ProductView(**data)


def _same_request(existing: Product, p: ProductCreate, created_purchase_price: int) -> bool:
    """A replay of the same create (same client id) must carry the same content."""
    if existing.name != p.name.strip() or existing.selling_price != p.selling_price:
        return False
    if existing.product_type != p.product_type or created_purchase_price != p.purchase_price:
        return False
    if p.sku and p.sku.strip() and existing.sku != p.sku.strip():
        return False
    if p.barcode and p.barcode.strip() and existing.barcode != p.barcode.strip():
        return False
    return True


# Attempts when a concurrent create takes the auto-generated SKU. Each round exactly one of N simultaneous creates
# wins, so N requests need up to N attempts; 10 covers a store with up to 10 devices creating at the same instant.
AUTO_SKU_MAX_ATTEMPTS = 10


def _apply_tracked_changes(product: Product, data: Dict[str, Any]) -> List[dict]:
    """Áp các trường có nhật ký (giá bán, giá nhập, cờ giảm VAT M11) và trả danh sách thay đổi để ghi audit."""
    changes: List[dict] = []
    for field in ("selling_price", "purchase_price"):
        if data.get(field) is not None and data[field] != getattr(product, field):
            changes.append({"field": field, "before": getattr(product, field), "after": data[field]})
            setattr(product, field, data[field])
    new_status = data.get("vat_reduction_status")
    if new_status is not None and new_status != product.vat_reduction_status:
        changes.append({"field": "vat_reduction_status", "before": product.vat_reduction_status,
                        "after": str(new_status)})
        product.vat_reduction_status = str(new_status)
    return changes


class ProductService:
    # ------------------------------------------------------------------ queries
    @staticmethod
    async def list_products(
        db: AsyncSession, current_user: User, limit: int = 50, offset: int = 0,
        keyword: Optional[str] = None, category_id: Optional[uuid.UUID] = None,
        product_type: Optional[str] = None, business_status: Optional[str] = None,
        low_stock: Optional[bool] = None, near_expiry: Optional[bool] = None,
        include_deleted: bool = False,
    ) -> Dict[str, Any]:
        filters = [Product.store_id == current_user.store_id]
        if not include_deleted:
            filters.append(Product.is_deleted.is_(False))
        if keyword and keyword.strip():
            kw = _like(keyword)
            filters.append(or_(Product.name.ilike(kw, escape="\\"), Product.sku.ilike(kw, escape="\\"),
                               Product.barcode.ilike(kw, escape="\\")))
        if category_id is not None:
            filters.append(Product.category_id == category_id)
        if product_type:
            filters.append(Product.product_type == product_type)
        if business_status:
            filters.append(Product.business_status == business_status)
        if low_stock:  # BR-PRD-10: only products that hold stock
            filters.append(Product.is_inventory_tracked.is_(True))
            filters.append(Product.stock_quantity <= Product.min_stock_alert)
        if near_expiry:
            store = await db.get(Store, current_user.store_id)
            days = int((store.settings or {}).get("near_expiry_days", 30)) if store else 30
            limit_date = datetime.now(VN_TZ).date() + timedelta(days=days)
            filters.append(Product.track_expiry.is_(True))
            filters.append(exists().where(
                InventoryBatch.product_id == Product.id, InventoryBatch.quantity > 0,
                InventoryBatch.expiry_date <= limit_date))

        total = (await db.execute(select(func.count(Product.id)).where(and_(*filters)))).scalar() or 0
        stmt = (select(Product).options(*_load_opts()).where(and_(*filters))
                .order_by(Product.created_at.desc(), Product.id.desc()).limit(limit).offset(offset))
        items = list((await db.execute(stmt)).scalars().all())
        return {"items": items, "total": total}

    @staticmethod
    async def get_by_id(db: AsyncSession, product_id: uuid.UUID, current_user: User,
                        include_deleted: bool = False) -> Optional[Product]:
        filters = [Product.id == product_id, Product.store_id == current_user.store_id]
        if not include_deleted:
            filters.append(Product.is_deleted.is_(False))
        stmt = (select(Product).options(*_load_opts()).where(and_(*filters))
                .execution_options(populate_existing=True))
        return await db.scalar(stmt)

    @staticmethod
    async def get_by_barcode(db: AsyncSession, barcode: str, current_user: User) -> Optional[Product]:
        stmt = (select(Product).options(*_load_opts())
                .where(func.lower(Product.barcode) == barcode.strip().lower(),
                       Product.store_id == current_user.store_id, Product.is_deleted.is_(False)))
        return await db.scalar(stmt)

    # ------------------------------------------------------------------ helpers
    @staticmethod
    async def _resolve_tax_code(db: AsyncSession, store_id: uuid.UUID, code: Optional[str]) -> str:
        if code is None:  # M2-R8
            store = await db.get(Store, store_id)
            code = (store.default_tax_category_code if store else None) or DEFAULT_TAX_CODE
        if not await db.scalar(select(TaxCategory.id).where(TaxCategory.id == code)):
            raise AppError("TAX_CATEGORY_UNKNOWN", f"Nhóm thuế '{code}' không tồn tại", 422,
                           {"tax_category_code": code})
        return code

    @staticmethod
    async def _check_unique(db: AsyncSession, store_id: uuid.UUID, *, sku: Optional[str] = None,
                            barcode: Optional[str] = None, exclude_id: Optional[uuid.UUID] = None) -> None:
        # BR-PRD-04: SKU and barcode are unique case-insensitively (ABC-1 and abc-1 are the same code).
        if sku is not None:
            q = select(Product.id).where(Product.store_id == store_id,
                                         func.lower(Product.sku) == sku.lower(),
                                         Product.is_deleted.is_(False))
            if exclude_id:
                q = q.where(Product.id != exclude_id)
            if await db.scalar(q):
                raise AppError("SKU_ALREADY_USED", f"Mã SKU '{sku}' đã tồn tại trong cửa hàng", 409)
        if barcode is not None:
            q = select(Product.id).where(Product.store_id == store_id,
                                         func.lower(Product.barcode) == barcode.lower(),
                                         Product.is_deleted.is_(False))
            if exclude_id:
                q = q.where(Product.id != exclude_id)
            if await db.scalar(q):
                raise AppError("BARCODE_ALREADY_USED", f"Mã vạch '{barcode}' đã tồn tại trong cửa hàng", 409)

    @staticmethod
    async def _check_category(db: AsyncSession, store_id: uuid.UUID, category_id: uuid.UUID) -> None:
        ok = await db.scalar(select(Category.id).where(
            Category.id == category_id, Category.store_id == store_id, Category.is_deleted.is_(False)))
        if not ok:
            raise _field_error("category_id", "not_found")

    @staticmethod
    async def _next_sku(db: AsyncSession, store_id: uuid.UUID) -> str:
        n = (await db.scalar(select(func.count(Product.id)).where(Product.store_id == store_id))) or 0
        while True:
            n += 1
            sku = f"SP{n:06d}"
            taken = await db.scalar(select(Product.id).where(
                Product.store_id == store_id, func.lower(Product.sku) == sku.lower(),
                Product.is_deleted.is_(False)))
            if not taken:
                return sku

    @staticmethod
    def _check_type_rules(product_type: str, track_warranty: bool, track_expiry: bool) -> None:
        """BR-PRD-01: SERVICE and COMBO have no warranty and no expiry tracking."""
        if product_type != "GOODS":
            if track_warranty:
                raise _field_error("track_warranty", "only_goods")
            if track_expiry:
                raise _field_error("track_expiry", "only_goods")

    @staticmethod
    def _map_integrity(exc: IntegrityError) -> AppError:
        text_ = str(exc.orig)
        if "uq_products_store_sku" in text_:
            return AppError("SKU_ALREADY_USED", "Mã SKU đã tồn tại trong cửa hàng", 409)
        if "uq_products_store_barcode" in text_:
            return AppError("BARCODE_ALREADY_USED", "Mã vạch đã tồn tại trong cửa hàng", 409)
        return AppError("DUPLICATE_REQUEST", "Yêu cầu trùng với dữ liệu đã có", 409)

    # ------------------------------------------------------------------ create
    @staticmethod
    async def _created_purchase_price(db: AsyncSession, product: Product) -> int:
        """purchase_price as created: import receipts (M3) overwrite it, the first import line keeps the old value."""
        first = await db.scalar(
            select(ImportReceiptDetail.prev_purchase_price)
            .join(ImportReceipt, ImportReceipt.id == ImportReceiptDetail.import_receipt_id)
            .where(ImportReceiptDetail.product_id == product.id)
            .order_by(ImportReceipt.created_at, ImportReceiptDetail.line_no)
            .limit(1))
        return product.purchase_price if first is None else first

    @staticmethod
    async def create_product(db: AsyncSession, current_user: User, payload: ProductCreate) -> tuple[Product, bool]:
        """Returns (product, created). A replay of the same client id and body returns the existing row."""
        store_id = current_user.store_id
        if payload.id is not None:
            existing = await db.get(Product, payload.id)
            if existing is not None:
                if existing.store_id == store_id and _same_request(
                        existing, payload, await ProductService._created_purchase_price(db, existing)):
                    return await ProductService.get_by_id(db, existing.id, current_user, True), False
                raise AppError("DUPLICATE_REQUEST", "Mã sản phẩm đã được dùng với nội dung khác", 409)

        ProductService._check_type_rules(payload.product_type, payload.track_warranty, payload.track_expiry)
        tax_code = await ProductService._resolve_tax_code(db, store_id, payload.tax_category_code)

        sku = payload.sku.strip() if payload.sku and payload.sku.strip() else None
        barcode = payload.barcode.strip() if payload.barcode and payload.barcode.strip() else None
        await ProductService._check_unique(db, store_id, sku=sku, barcode=barcode)
        auto_sku = sku is None
        if auto_sku:
            sku = await ProductService._next_sku(db, store_id)
        if payload.category_id:
            await ProductService._check_category(db, store_id, payload.category_id)

        usage = (await db.scalar(select(func.count(Product.id)).where(
            Product.store_id == store_id, Product.is_deleted.is_(False)))) or 0
        await enforce_limit(db, store_id, "max_products", usage)

        product_id = payload.id or new_uuid7()

        def build(code: str) -> Product:
            return Product(
                id=product_id, store_id=store_id, category_id=payload.category_id,
                sku=code, barcode=barcode, name=payload.name.strip(),
                unit=payload.unit.strip() if payload.unit and payload.unit.strip() else "cái",
                product_type=payload.product_type,
                is_inventory_tracked=payload.product_type in INVENTORY_TYPES,
                selling_price=payload.selling_price, purchase_price=payload.purchase_price,
                average_cost=payload.purchase_price,  # no stock yet: cost = latest purchase price (BR-PRD-06)
                stock_quantity=Decimal("0.000"), min_stock_alert=payload.min_stock_alert,
                tax_category_code=tax_code, track_warranty=payload.track_warranty,
                warranty_days=payload.warranty_days if payload.track_warranty else 0,
                track_expiry=payload.track_expiry, business_status=payload.business_status,
                is_deleted=False,
            )

        # An auto-generated SKU (SPxxxxxx) can be taken by a concurrent create between the check in _next_sku and
        # this insert. The user never typed that code, so retry with the next free one instead of reporting
        # SKU_ALREADY_USED. A SAVEPOINT keeps the rest of the transaction (and the loaded user) usable after a
        # failed flush. A SKU typed by the user is never retried.
        for attempt in range(AUTO_SKU_MAX_ATTEMPTS if auto_sku else 1):
            product = build(sku)
            try:
                async with db.begin_nested():
                    db.add(product)
                    await db.flush()
                break
            except IntegrityError as exc:
                error = ProductService._map_integrity(exc)
                if auto_sku and error.code == "SKU_ALREADY_USED" and attempt < AUTO_SKU_MAX_ATTEMPTS - 1:
                    sku = await ProductService._next_sku(db, store_id)
                    continue
                await db.rollback()
                raise error
        audit(db, store_id=store_id, user_id=current_user.id, module="PRODUCT", action="CREATE",
              entity="Product", entity_id=product.id, summary=f"Tạo sản phẩm {product.sku} - {product.name}")
        await db.commit()
        return await ProductService.get_by_id(db, product.id, current_user), True

    # ------------------------------------------------------------------ update
    @staticmethod
    async def update_product(db: AsyncSession, product_id: uuid.UUID, current_user: User,
                             payload: ProductUpdate) -> Product:
        store_id = current_user.store_id
        product = await db.scalar(
            select(Product).options(*_load_opts())
            .where(Product.id == product_id, Product.store_id == store_id, Product.is_deleted.is_(False))
            .with_for_update().execution_options(populate_existing=True))
        if not product:
            raise _not_found()

        data = payload.model_dump(exclude_unset=True)

        if data.get("sku") is not None:
            new_sku = data["sku"].strip()
            if not new_sku:
                raise _field_error("sku", "blank")
            if new_sku != product.sku:
                await ProductService._check_unique(db, store_id, sku=new_sku, exclude_id=product.id)
                product.sku = new_sku
        if "barcode" in data:
            new_bar = (data["barcode"] or "").strip() or None
            if new_bar != product.barcode:
                if new_bar:
                    await ProductService._check_unique(db, store_id, barcode=new_bar, exclude_id=product.id)
                product.barcode = new_bar
        if data.get("tax_category_code") is not None:
            product.tax_category_code = await ProductService._resolve_tax_code(
                db, store_id, data["tax_category_code"])
        if "category_id" in data:
            if data["category_id"] is not None:
                await ProductService._check_category(db, store_id, data["category_id"])
            product.category_id = data["category_id"]
        if data.get("name") is not None:
            product.name = data["name"].strip()
        if data.get("unit") is not None:
            product.unit = data["unit"].strip() or "cái"
        if data.get("min_stock_alert") is not None:
            product.min_stock_alert = data["min_stock_alert"]
        if data.get("business_status") is not None:
            product.business_status = data["business_status"]

        # M2-R3: product_type is locked once the product has stock history or has been sold.
        new_type = data.get("product_type") or product.product_type
        if new_type != product.product_type:
            moved = await db.scalar(select(func.count(StockMovement.id)).where(StockMovement.product_id == product.id))
            sold = await db.scalar(select(func.count(InvoiceDetail.id)).where(InvoiceDetail.product_id == product.id))
            if moved or sold:
                raise AppError("PRODUCT_TYPE_LOCKED",
                               "Không đổi loại sản phẩm sau khi đã có sổ kho hoặc đã bán", 409)
            if new_type == "COMBO":
                is_component = await db.scalar(select(func.count(ComboComponent.id)).where(
                    ComboComponent.component_product_id == product.id))
                if is_component:
                    raise AppError("PRODUCT_TYPE_LOCKED", "Sản phẩm đang là thành phần của combo khác", 409)
            if product.product_type == "COMBO":
                await db.execute(delete(ComboComponent).where(ComboComponent.parent_product_id == product.id))
                await db.refresh(product, ["combo_components"])
            product.product_type = new_type
            product.is_inventory_tracked = new_type in INVENTORY_TYPES
            if new_type != "GOODS":  # auto-clear unless the caller explicitly asks for them
                if not data.get("track_warranty"):
                    product.track_warranty, product.warranty_days = False, 0
                if not data.get("track_expiry"):
                    product.track_expiry = False

        # M2-R4: track_expiry can be switched on only while there is no stock.
        if data.get("track_expiry") is True and not product.track_expiry and product.stock_quantity != 0:
            raise AppError("STATE_CONFLICT", "Chỉ bật theo dõi hạn dùng khi tồn kho bằng 0", 409)
        if data.get("track_expiry") is not None:
            product.track_expiry = data["track_expiry"]
        if data.get("track_warranty") is not None:
            product.track_warranty = data["track_warranty"]
            if not data["track_warranty"]:
                product.warranty_days = 0
        if data.get("warranty_days") is not None and product.track_warranty:
            product.warranty_days = data["warranty_days"]
        ProductService._check_type_rules(product.product_type, product.track_warranty, product.track_expiry)

        # M2-R5: price changes are logged (before / after). purchase_price never touches average_cost.
        for ch in _apply_tracked_changes(product, data):
            audit(db, store_id=store_id, user_id=current_user.id, module="PRODUCT", action="UPDATE",
                  entity="Product", entity_id=product.id, summary=json.dumps(ch))

        product.updated_at = datetime.now(timezone.utc)
        try:
            await db.commit()
        except IntegrityError as exc:
            await db.rollback()
            raise ProductService._map_integrity(exc)
        return await ProductService.get_by_id(db, product.id, current_user)

    # ------------------------------------------------------------------ delete / restore
    @staticmethod
    async def delete_product(db: AsyncSession, product_id: uuid.UUID, current_user: User) -> None:
        product = await db.scalar(select(Product).where(
            Product.id == product_id, Product.store_id == current_user.store_id,
            Product.is_deleted.is_(False)).with_for_update())
        if not product:
            raise _not_found()
        if product.stock_quantity != 0:  # M2-R7
            raise AppError("PRODUCT_HAS_STOCK",
                           "Sản phẩm còn tồn kho: hãy ngừng kinh doanh thay vì xóa", 422,
                           {"stock_quantity": str(product.stock_quantity)})
        in_combo = await db.scalar(
            select(func.count(ComboComponent.id))
            .join(Product, Product.id == ComboComponent.parent_product_id)
            .where(ComboComponent.component_product_id == product.id, Product.is_deleted.is_(False)))
        if in_combo:
            raise AppError("STATE_CONFLICT", "Sản phẩm đang là thành phần của combo, hãy gỡ khỏi combo trước", 409)
        product.is_deleted = True
        product.updated_at = datetime.now(timezone.utc)
        audit(db, store_id=product.store_id, user_id=current_user.id, module="PRODUCT", action="DELETE",
              entity="Product", entity_id=product.id, summary=f"Xóa sản phẩm {product.sku}")
        await db.commit()

    @staticmethod
    async def restore_product(db: AsyncSession, product_id: uuid.UUID, current_user: User) -> Product:
        product = await db.scalar(select(Product).where(
            Product.id == product_id, Product.store_id == current_user.store_id).with_for_update())
        if not product:
            raise _not_found()
        if product.is_deleted:
            await ProductService._check_unique(db, product.store_id, sku=product.sku,
                                               barcode=product.barcode, exclude_id=product.id)
            product.is_deleted = False
            product.updated_at = datetime.now(timezone.utc)
            audit(db, store_id=product.store_id, user_id=current_user.id, module="PRODUCT", action="UPDATE",
                  entity="Product", entity_id=product.id, summary=f"Khôi phục sản phẩm {product.sku}")
            await db.commit()
        return await ProductService.get_by_id(db, product.id, current_user)

    # ------------------------------------------------------------------ combo
    @staticmethod
    async def set_combo(db: AsyncSession, product_id: uuid.UUID, current_user: User,
                        payload: ComboUpdate) -> Product:
        store_id = current_user.store_id
        product = await db.scalar(select(Product).where(
            Product.id == product_id, Product.store_id == store_id, Product.is_deleted.is_(False)
        ).with_for_update())
        if not product:
            raise _not_found()
        if product.product_type != "COMBO":
            raise AppError("STATE_CONFLICT", "Chỉ sản phẩm loại COMBO mới có thành phần", 409)

        ids = [c.product_id for c in payload.components]
        if len(set(ids)) != len(ids):
            raise AppError("COMBO_INVALID_COMPONENT", "Thành phần bị trùng", 422, {"reason": "duplicate"})
        if product.id in ids:
            raise AppError("COMBO_INVALID_COMPONENT", "Combo không thể chứa chính nó", 422, {"reason": "self"})
        found = {p.id: p for p in (await db.execute(select(Product).where(
            Product.id.in_(ids), Product.store_id == store_id, Product.is_deleted.is_(False)))).scalars()}
        for cid in ids:
            comp = found.get(cid)
            if comp is None:
                raise AppError("COMBO_INVALID_COMPONENT", "Thành phần không tồn tại", 422,
                               {"reason": "not_found", "product_id": str(cid)})
            if comp.product_type == "COMBO":
                raise AppError("COMBO_INVALID_COMPONENT", "Không được đặt combo trong combo", 422,
                               {"reason": "nested_combo", "product_id": str(cid)})

        await db.execute(delete(ComboComponent).where(ComboComponent.parent_product_id == product.id))
        for c in payload.components:
            db.add(ComboComponent(parent_product_id=product.id, component_product_id=c.product_id,
                                  quantity=c.quantity))
        product.updated_at = datetime.now(timezone.utc)
        audit(db, store_id=store_id, user_id=current_user.id, module="PRODUCT", action="UPDATE",
              entity="Product", entity_id=product.id,
              summary=f"Cập nhật thành phần combo ({len(ids)} thành phần)")
        await db.commit()
        await db.refresh(product, ["combo_components"])
        return await ProductService.get_by_id(db, product.id, current_user)

    # ------------------------------------------------------------------ images
    @staticmethod
    async def add_image(db: AsyncSession, product_id: uuid.UUID, current_user: User, raw: bytes) -> ProductImage:
        product = await db.scalar(select(Product).where(
            Product.id == product_id, Product.store_id == current_user.store_id,
            Product.is_deleted.is_(False)).with_for_update())
        if not product:
            raise _not_found()
        count = (await db.scalar(select(func.count(ProductImage.id)).where(
            ProductImage.product_id == product.id))) or 0
        if count >= settings.PRODUCT_IMAGE_MAX_COUNT:
            raise AppError("IMAGE_LIMIT_EXCEEDED",
                           f"Mỗi sản phẩm tối đa {settings.PRODUCT_IMAGE_MAX_COUNT} ảnh", 422,
                           {"limit": settings.PRODUCT_IMAGE_MAX_COUNT})
        data = media.compress_image(raw)
        image_id, url = media.save_product_image(product.store_id, product.id, data)
        img = ProductImage(id=image_id, product_id=product.id, image_url=url, is_primary=(count == 0))
        db.add(img)
        product.updated_at = datetime.now(timezone.utc)
        try:
            await db.commit()
        except Exception:
            media.delete_product_image_file(url)
            raise
        return img

    @staticmethod
    async def delete_image(db: AsyncSession, product_id: uuid.UUID, image_id: uuid.UUID,
                           current_user: User) -> None:
        product = await db.scalar(select(Product).where(
            Product.id == product_id, Product.store_id == current_user.store_id,
            Product.is_deleted.is_(False)).with_for_update())
        if not product:
            raise _not_found()
        img = await db.scalar(select(ProductImage).where(
            ProductImage.id == image_id, ProductImage.product_id == product.id))
        if not img:
            raise _not_found("ảnh")
        url, was_primary = img.image_url, img.is_primary
        await db.delete(img)
        await db.flush()
        if was_primary:
            nxt = await db.scalar(select(ProductImage).where(ProductImage.product_id == product.id)
                                  .order_by(ProductImage.id.asc()).limit(1))
            if nxt:
                nxt.is_primary = True
        product.updated_at = datetime.now(timezone.utc)
        await db.commit()
        media.delete_product_image_file(url)


# ====================================================================== categories
class CategoryService:
    @staticmethod
    async def _name_taken(db: AsyncSession, store_id: uuid.UUID, name: str,
                          exclude_id: Optional[uuid.UUID] = None) -> bool:
        q = select(Category.id).where(Category.store_id == store_id, Category.is_deleted.is_(False),
                                      func.lower(Category.name) == name.lower())
        if exclude_id:
            q = q.where(Category.id != exclude_id)
        return (await db.scalar(q)) is not None

    @staticmethod
    async def list_categories(db: AsyncSession, current_user: User) -> List[Category]:
        stmt = (select(Category)
                .where(Category.store_id == current_user.store_id, Category.is_deleted.is_(False))
                .order_by(Category.name.asc()))
        return list((await db.execute(stmt)).scalars().all())

    @staticmethod
    async def create_category(db: AsyncSession, current_user: User, payload: CategoryCreate) -> Category:
        name = payload.name.strip()
        if not name:
            raise _field_error("name", "blank")
        if await CategoryService._name_taken(db, current_user.store_id, name):  # M2-R9
            raise AppError("CATEGORY_NAME_ALREADY_USED", "Tên danh mục đã tồn tại", 409)
        category = Category(
            store_id=current_user.store_id, name=name,
            description=payload.description.strip() if payload.description else None,
            status="ACTIVE", is_deleted=False)
        db.add(category)
        await db.commit()
        await db.refresh(category)
        return category

    @staticmethod
    async def update_category(db: AsyncSession, category_id: uuid.UUID, current_user: User,
                              payload: CategoryUpdate) -> Category:
        category = await db.scalar(select(Category).where(
            Category.id == category_id, Category.store_id == current_user.store_id,
            Category.is_deleted.is_(False)))
        if not category:
            raise _not_found("danh mục")
        if payload.name is not None:
            name = payload.name.strip()
            if not name:
                raise _field_error("name", "blank")
            if name.lower() != category.name.lower() and await CategoryService._name_taken(
                    db, current_user.store_id, name, category.id):
                raise AppError("CATEGORY_NAME_ALREADY_USED", "Tên danh mục đã tồn tại", 409)
            category.name = name
        if payload.description is not None:
            category.description = payload.description.strip()
        if payload.status is not None:
            category.status = payload.status
        category.updated_at = datetime.now(timezone.utc)
        await db.commit()
        await db.refresh(category)
        return category

    @staticmethod
    async def delete_category(db: AsyncSession, category_id: uuid.UUID, current_user: User) -> None:
        category = await db.scalar(select(Category).where(
            Category.id == category_id, Category.store_id == current_user.store_id,
            Category.is_deleted.is_(False)))
        if not category:
            raise _not_found("danh mục")
        n = (await db.scalar(select(func.count(Product.id)).where(
            Product.category_id == category_id, Product.store_id == current_user.store_id,
            Product.is_deleted.is_(False)))) or 0
        if n > 0:
            raise AppError("CATEGORY_NOT_EMPTY", f"Không thể xóa danh mục đang có {n} sản phẩm", 422,
                           {"product_count": n})
        category.is_deleted = True
        category.status = "INACTIVE"
        category.updated_at = datetime.now(timezone.utc)
        await db.commit()


# ====================================================================== batches / ledger
async def _require_product(db: AsyncSession, product_id: uuid.UUID, user: User) -> None:
    ok = await db.scalar(select(Product.id).where(Product.id == product_id, Product.store_id == user.store_id))
    if not ok:
        raise _not_found()


class InventoryBatchService:
    @staticmethod
    async def list_batches(db: AsyncSession, product_id: uuid.UUID, current_user: User,
                           only_available: bool = True) -> List[InventoryBatch]:
        await _require_product(db, product_id, current_user)
        filters = [InventoryBatch.product_id == product_id, InventoryBatch.store_id == current_user.store_id]
        if only_available:
            filters.append(InventoryBatch.quantity > 0)
        stmt = select(InventoryBatch).where(and_(*filters)).order_by(InventoryBatch.expiry_date.asc())
        return list((await db.execute(stmt)).scalars().all())


class StockMovementService:
    @staticmethod
    async def list_stock_movements(
        db: AsyncSession, product_id: uuid.UUID, current_user: User, limit: int = 50, offset: int = 0,
        movement_type: Optional[str] = None, date_from: Optional[date] = None, date_to: Optional[date] = None,
    ) -> Dict[str, Any]:
        await _require_product(db, product_id, current_user)
        filters = [StockMovement.product_id == product_id, StockMovement.store_id == current_user.store_id]
        if movement_type:
            filters.append(StockMovement.movement_type == movement_type)
        if date_from:
            filters.append(StockMovement.occurred_at >= vn_day_start_utc(date_from))
        if date_to:
            filters.append(StockMovement.occurred_at < vn_next_day_start_utc(date_to))
        total = (await db.execute(select(func.count(StockMovement.id)).where(and_(*filters)))).scalar() or 0
        stmt = (select(StockMovement).where(and_(*filters))
                .order_by(StockMovement.occurred_at.desc(), StockMovement.id.desc())
                .limit(limit).offset(offset))
        return {"items": list((await db.execute(stmt)).scalars().all()), "total": total}


# ====================================================================== catalog sync
class CatalogService:
    @staticmethod
    async def delta(db: AsyncSession, current_user: User, updated_since: Optional[datetime]) -> CatalogSyncResponse:
        """Rows changed since `updated_since`; deleted / stopped products and deleted categories as id lists."""
        server_time = datetime.now(timezone.utc)
        since = updated_since or datetime.fromtimestamp(0, tz=timezone.utc)
        if since.tzinfo is None:
            since = since.replace(tzinfo=timezone.utc)
        sid = current_user.store_id

        cats = list((await db.execute(select(Category).where(
            Category.store_id == sid, Category.updated_at >= since))).scalars().all())
        live_cats = [c for c in cats if not c.is_deleted]
        gone_cats = [c.id for c in cats if c.is_deleted]

        prods = list((await db.execute(
            select(Product).options(selectinload(Product.images)).where(
                Product.store_id == sid, Product.updated_at >= since))).scalars().all())
        rows, gone = [], []
        for p in prods:
            if p.is_deleted or p.business_status == "STOP_SELLING":
                gone.append(p.id)
                continue
            primary = next((i.image_url for i in p.images if i.is_primary), None)
            rows.append(CatalogProductResponse(
                id=p.id, store_id=p.store_id, sku=p.sku, barcode=p.barcode, name=p.name, unit=p.unit,
                product_type=p.product_type, is_inventory_tracked=p.is_inventory_tracked,
                selling_price=p.selling_price, min_stock_alert=p.min_stock_alert,
                tax_category_code=p.tax_category_code, track_warranty=p.track_warranty,
                warranty_days=p.warranty_days, track_expiry=p.track_expiry, category_id=p.category_id,
                business_status=p.business_status, image_url=primary, updated_at=p.updated_at,
                components=[CatalogComponent(product_id=c.component_product_id, quantity=c.quantity)
                            for c in p.combo_components],
            ))
        return CatalogSyncResponse(
            categories=[CategoryResponse.model_validate(c) for c in live_cats],
            deleted_category_ids=gone_cats, products=rows, deleted_product_ids=gone,
            server_time=server_time,
        )

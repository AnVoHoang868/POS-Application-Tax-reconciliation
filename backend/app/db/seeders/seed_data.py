from __future__ import annotations

import uuid
from decimal import Decimal
from datetime import datetime, timezone
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.security import hash_password
from app.db.enum import UserRole, UserStatus, AccountType, AccountStatus
from app.db.models.store import Store
from app.db.models.user import User
from app.db.models.account import Account
from app.services.ledger import post_transaction
from app.db.models.category import Category
from app.db.models.product import Product, StockMovement
from app.db.models.customer import Customer
from app.db.models.order import Order, OrderItem
from app.db.models.payment import Payment
from app.db.seeders.tax_categories import seed_tax_categories


DEFAULT_PASSWORD = "Password123!"


async def seed_all_data(db: AsyncSession) -> dict:
    """
    Khởi tạo toàn bộ dữ liệu mẫu (Seed Data) chuẩn mực để phục vụ kiểm thử API:
    - Thuế suất ngành hàng (Tax Categories)
    - Cửa hàng mẫu (Store)
    - Người dùng đủ 3 vai trò (ADMIN, MANAGER, STAFF) & 3 trạng thái (ACTIVE, INACTIVE, SUSPENDED)
    - Sổ quỹ tiền mặt, ngân hàng VietQR & Ví điện tử (Accounts)
    - Danh mục sản phẩm (Categories)
    - Sản phẩm kèm mã vạch & tồn kho (Products)
    - Khách hàng mẫu (Customers)
    - Hóa đơn bán hàng mẫu (Orders, OrderItems & Payments)
    """
    summary = {
        "store": None,
        "users": [],
        "accounts": [],
        "categories": [],
        "products": [],
        "customers": [],
        "orders": [],
    }

    # 1. Seed danh mục thuế suất TT40/2021/TT-BTC
    await seed_tax_categories(db)

    # 2. Seed Store (Cửa hàng gốc)
    stmt_store = select(Store).limit(1)
    store = (await db.execute(stmt_store)).scalar_one_or_none()
    if not store:
        store = Store(
            name="Cửa Hàng Bán Lẻ & Thiết Bị Số PosTax Demo",
            phone="0901234567",
            email="store_demo@postax.vn",
            address="Số 123 Đường Nguyễn Trãi, Quận 1, TP. Hồ Chí Minh",
            status="ACTIVE",
        )
        db.add(store)
        await db.flush()
    summary["store"] = {"id": str(store.id), "name": store.name}

    # 3. Seed Users (Tài khoản thử nghiệm đủ 3 Roles & 3 Statuses)
    hashed_pwd = hash_password(DEFAULT_PASSWORD)
    sample_users = [
        {
            "username": "admin",
            "full_name": "Trần Quản Trị (Store Owner)",
            "phone_number": "0900000001",
            "email": "admin@postax.vn",
            "role": UserRole.ADMIN.value,
            "status": UserStatus.ACTIVE.value,
        },
        {
            "username": "manager",
            "full_name": "Lê Quản Lý (Store Manager)",
            "phone_number": "0900000002",
            "email": "manager@postax.vn",
            "role": UserRole.MANAGER.value,
            "status": UserStatus.ACTIVE.value,
        },
        {
            "username": "staff",
            "full_name": "Nguyễn Thu Ngân (POS Cashier)",
            "phone_number": "0900000003",
            "email": "staff@postax.vn",
            "role": UserRole.STAFF.value,
            "status": UserStatus.ACTIVE.value,
        },
        {
            "username": "staff_locked",
            "full_name": "Hoàng Bị Khóa (Locked Staff)",
            "phone_number": "0900000004",
            "email": "locked@postax.vn",
            "role": UserRole.STAFF.value,
            "status": UserStatus.LOCKED.value,
        },
    ]

    seeded_users = {}
    for u_data in sample_users:
        stmt_user = select(User).where(User.email == u_data["email"])
        user = (await db.execute(stmt_user)).scalar_one_or_none()
        if not user:
            user = User(
                store_id=store.id,
                username=u_data["username"],
                full_name=u_data["full_name"],
                phone=u_data["phone_number"],
                email=u_data["email"],
                hashed_password=hashed_pwd,
                role=u_data["role"],
                status=u_data["status"],
                must_change_password=False,
            )
            db.add(user)
            await db.flush()
        seeded_users[u_data["username"]] = user
        summary["users"].append({
            "id": str(user.id),
            "username": user.username,
            "email": user.email,
            "role": user.role,
            "status": user.status,
            "password": DEFAULT_PASSWORD,
        })

    # 4. Seed Accounts (Sổ quỹ tiền mặt & Ngân hàng)
    sample_accounts = [
        {
            "name": "Két tiền mặt quầy thu ngân",
            "account_type": AccountType.CASH.value,
            "opening_balance": 10_000_000,
            "is_default": True,
            "description": "Két đựng tiền mặt chính tại quầy 1",
        },
        {
            "name": "Tài khoản Quân Đội MB Bank (VietQR)",
            "account_type": AccountType.BANK.value,
            "bank_name": "MB",
            "bank_code": "MB",
            "account_number": "0987654321",
            "account_holder": "HO KINH DOANH AN VO",
            "opening_balance": 50_000_000,
            "is_default": False,
            "description": "Tài khoản ngân hàng nhận tiền chuyển khoản QR",
        },
        {
            "name": "Ví điện tử MoMo Merchant",
            "account_type": AccountType.E_WALLET.value,
            "bank_name": "MOMO",
            "account_number": "0901234567",
            "account_holder": "HO KINH DOANH AN VO",
            "opening_balance": 5_000_000,
            "is_default": False,
            "description": "Ví điện tử thu tiền mã QR tĩnh MoMo",
        },
    ]

    for acc_data in sample_accounts:
        stmt_acc = select(Account).where(
            Account.store_id == store.id,
            Account.name == acc_data["name"],
        )
        acc = (await db.execute(stmt_acc)).scalar_one_or_none()
        if not acc:
            acc = Account(
                store_id=store.id,
                name=acc_data["name"],
                account_type=acc_data["account_type"],
                bank_name=acc_data.get("bank_name"),
                account_number=acc_data.get("account_number"),
                bank_code=acc_data.get("bank_code"),
                account_holder=acc_data.get("account_holder"),
                opening_balance=acc_data["opening_balance"],
                current_balance=0,
                is_default=acc_data["is_default"],
                status=AccountStatus.ACTIVE.value,
                description=acc_data.get("description"),
            )
            db.add(acc)
            await db.flush()
            await post_transaction(db, acc, txn_type="OPENING", signed_amount=acc.opening_balance,
                                   ref_type="ACCOUNT_OPENING", ref_id=acc.id, note="Số dư đầu kỳ (seed)")
        summary["accounts"].append({"id": str(acc.id), "name": acc.name, "type": acc.account_type})

    # 5. Seed Danh mục sản phẩm (Categories)
    sample_categories = [
        {"name": "Đồ uống & Nước giải khát", "description": "Nước ngọt, nước khoáng, trà lon"},
        {"name": "Bánh kẹo & Đồ ăn vặt", "description": "Bánh quy, snack, kẹo mềm"},
        {"name": "Phụ kiện công nghệ", "description": "Cáp sạc, củ sạc, tai nghe"},
    ]
    seeded_categories = {}
    for cat_data in sample_categories:
        stmt_cat = select(Category).where(
            Category.store_id == store.id,
            Category.name == cat_data["name"],
        )
        cat = (await db.execute(stmt_cat)).scalar_one_or_none()
        if not cat:
            cat = Category(
                store_id=store.id,
                name=cat_data["name"],
                description=cat_data["description"],
                status="ACTIVE",
            )
            db.add(cat)
            await db.flush()
        seeded_categories[cat_data["name"]] = cat
        summary["categories"].append({"id": str(cat.id), "name": cat.name})

    # 6. Seed Sản phẩm (Products)
    sample_products = [
        {
            "sku": "BEV-COCA-330",
            "barcode": "8935049500010",
            "name": "Nước ngọt Coca-Cola Sleek Lon 330ml",
            "unit": "lon",
            "category": "Đồ uống & Nước giải khát",
            "price": 12000,
            "cost_price": 8500,
            "stock_quantity": Decimal("250.000"),
            "tax_category_id": "DISTRIBUTION_GOODS",
        },
        {
            "sku": "BEV-LAVIE-500",
            "barcode": "8935049500027",
            "name": "Nước khoáng thiên nhiên Lavie Chai 500ml",
            "unit": "chai",
            "category": "Đồ uống & Nước giải khát",
            "price": 7000,
            "cost_price": 4000,
            "stock_quantity": Decimal("500.000"),
            "tax_category_id": "DISTRIBUTION_GOODS",
        },
        {
            "sku": "FOOD-COSY-288",
            "barcode": "8935049500034",
            "name": "Bánh quy Cosy Mè gói 288g",
            "unit": "gói",
            "category": "Bánh kẹo & Đồ ăn vặt",
            "price": 35000,
            "cost_price": 26000,
            "stock_quantity": Decimal("120.000"),
            "tax_category_id": "DISTRIBUTION_GOODS",
        },
        {
            "sku": "TECH-BASEUS-TC",
            "barcode": "8935049500041",
            "name": "Cáp sạc Nhanh Type-C 65W Baseus 1m",
            "unit": "sợi",
            "category": "Phụ kiện công nghệ",
            "price": 120000,
            "cost_price": 65000,
            "stock_quantity": Decimal("60.000"),
            "tax_category_id": "DISTRIBUTION_GOODS",
        },
        {
            "sku": "BEV-CFS-DA",
            "barcode": "8935049500058",
            "name": "Cà phê phin sữa đá pha sẵn mang đi",
            "unit": "ly",
            "category": "Đồ uống & Nước giải khát",
            "price": 25000,
            "cost_price": 11000,
            "stock_quantity": Decimal("1000.000"),
            "tax_category_id": "SERVICES_CONSTRUCTION",
        },
    ]

    seeded_products = {}
    for p_data in sample_products:
        stmt_p = select(Product).where(Product.sku == p_data["sku"])
        prod = (await db.execute(stmt_p)).scalar_one_or_none()
        cat = seeded_categories.get(p_data["category"])
        if not prod:
            prod = Product(
                store_id=store.id,
                category_id=cat.id if cat else None,
                sku=p_data["sku"],
                barcode=p_data["barcode"],
                name=p_data["name"],
                unit=p_data["unit"],
                selling_price=p_data["price"],
                purchase_price=p_data["cost_price"],
                average_cost=p_data["cost_price"],
                stock_quantity=p_data["stock_quantity"],
                tax_category_code=p_data["tax_category_id"],
            )
            db.add(prod)
            await db.flush()
            # I-01: cached stock must equal the sum of the stock ledger, so seed an opening movement.
            db.add(StockMovement(
                store_id=store.id, product_id=prod.id, movement_type="ADJUST_IN",
                quantity=p_data["stock_quantity"], balance_after=p_data["stock_quantity"],
                unit_cost=p_data["cost_price"], ref_type="SEED",
            ))
        seeded_products[p_data["sku"]] = prod
        summary["products"].append({"id": str(prod.id), "sku": prod.sku, "name": prod.name, "price": prod.selling_price})

    # 7. Seed Khách hàng (Customers)
    sample_customers = [
        {
            "name": "Khách lẻ tại quầy",
            "phone": None,
            "note": "Khách mua trực tiếp không để lại thông tin",
        },
        {
            "name": "Nguyễn Văn An",
            "phone": "0981112233",
            "email": "an.nguyen@gmail.com",
            "address": "12 Cầu Giấy, Hà Nội",
            "note": "Khách quen khu vực văn phòng",
        },
        {
            "name": "Lê Thị Bích",
            "phone": "0912223344",
            "email": "bich.le@gmail.com",
            "address": "45 Hai Bà Trưng, Quận 1, TP. Hồ Chí Minh",
            "note": "Khách hàng mua phụ kiện thường xuyên",
        },
    ]

    seeded_customers = []
    for c_data in sample_customers:
        stmt_cust = select(Customer).where(
            Customer.store_id == store.id,
            Customer.name == c_data["name"],
        )
        cust = (await db.execute(stmt_cust)).scalar_one_or_none()
        if not cust:
            cust = Customer(
                store_id=store.id,
                name=c_data["name"],
                phone=c_data["phone"],
                email=c_data.get("email"),
                address=c_data.get("address"),
                note=c_data.get("note"),
                status="ACTIVE",
            )
            db.add(cust)
            await db.flush()
        seeded_customers.append(cust)
        summary["customers"].append({"id": cust.id, "name": cust.name, "phone": cust.phone})

    # 8. Seed Hóa đơn mẫu (Sample Orders & Payments)
    order_code = "POS-DEMO-001"
    stmt_order = select(Order).where(Order.order_code == order_code)
    existing_order = (await db.execute(stmt_order)).scalar_one_or_none()

    if not existing_order and len(seeded_products) >= 2:
        staff_user = seeded_users.get("staff")
        p_coca = seeded_products.get("BEV-COCA-330")
        p_cosy = seeded_products.get("FOOD-COSY-288")
        cust = seeded_customers[1] if len(seeded_customers) > 1 else seeded_customers[0]

        # 2 lon Coca (24,000) + 1 gói Cosy (35,000) = 59,000 VND
        line1_total = p_coca.selling_price * 2
        line2_total = p_cosy.selling_price * 1
        total_amount = line1_total + line2_total

        order = Order(
            store_id=store.id,
            creator_id=staff_user.id if staff_user else None,
            customer_id=cust.id if cust else None,
            order_code=order_code,
            source_platform="POS",
            status="PAID",
            gross_amount=total_amount,
            discount_amount=0,
            net_payable=total_amount,
            note="Đơn hàng thanh toán tiền mặt mẫu",
            completed_at=datetime.now(timezone.utc),
        )
        db.add(order)
        await db.flush()

        item1 = OrderItem(
            order_id=order.id,
            product_id=p_coca.id,
            quantity=2,
            unit_price=p_coca.selling_price,
            cost_price=p_coca.average_cost,
            total_price=line1_total,
            tax_category_id=p_coca.tax_category_code,
            vat_rate_snapshot=Decimal("0.0100"),
            pit_rate_snapshot=Decimal("0.0050"),
        )
        item2 = OrderItem(
            order_id=order.id,
            product_id=p_cosy.id,
            quantity=1,
            unit_price=p_cosy.selling_price,
            cost_price=p_cosy.average_cost,
            total_price=line2_total,
            tax_category_id=p_cosy.tax_category_code,
            vat_rate_snapshot=Decimal("0.0100"),
            pit_rate_snapshot=Decimal("0.0050"),
        )
        db.add_all([item1, item2])

        # Ghi nhận thanh toán tiền mặt 100%
        payment = Payment(
            order_id=order.id,
            payment_method="CASH",
            amount=total_amount,
            fee=0,
            status="SUCCESS",
            note="Khách thanh toán đủ tiền mặt 100% tại quầy",
        )
        db.add(payment)
        summary["orders"].append({"order_code": order.order_code, "net_payable": total_amount, "status": "PAID"})

    await db.commit()
    return summary

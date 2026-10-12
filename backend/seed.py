#!/usr/bin/env python3
"""
PosTax Seed Data Runner Script.
Populates PostgreSQL database with realistic sample data for testing all APIs.
Run via:
    python seed.py
or
    docker exec postax-backend python seed.py
"""
import sys
import asyncio
from sqlalchemy.ext.asyncio import create_async_engine, async_sessionmaker, AsyncSession
from sqlalchemy.pool import NullPool

from app.core.config import settings
from app.db.session import Base
from app.db.seeders.seed_data import seed_all_data, DEFAULT_PASSWORD


async def run_seed():
    print("=" * 70)
    print("🚀 POSTAX POS & TAX RECONCILIATION - SEED DATA INITIALIZER")
    print("=" * 70)
    print(f"Connecting to Database: {settings.DATABASE_URL.split('@')[-1]}")

    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)

    # 1. Create tables if not exist
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.create_all)

    # 2. Seed data
    session_factory = async_sessionmaker(
        bind=engine, class_=AsyncSession, expire_on_commit=False
    )
    async with session_factory() as session:
        print("\n⏳ Seeding core entities (Store, Users, Accounts, Products, Orders)...")
        summary = await seed_all_data(session)

    await engine.dispose()

    # 3. Print Summary Report
    print("\n" + "=" * 70)
    print("✔ SEED DATA COMPLETED SUCCESSFULLY!")
    print("=" * 70)

    print(f"\n🏢 CỬA HÀNG MẪU:")
    print(f"   - ID: {summary['store']['id']}")
    print(f"   - Tên: {summary['store']['name']}")

    print(f"\n👤 TÀI KHOẢN NGƯỜI DÙNG THỬ NGHIỆM (Mật khẩu chung: '{DEFAULT_PASSWORD}'):")
    print("   " + "-" * 72)
    print(f"   | {'Email (đăng nhập)':<24} | {'Vai trò (Role)':<15} | {'Trạng thái':<12} | {'ID':<5} |")
    print("   " + "-" * 72)
    for u in summary["users"]:
        print(f"   | {u['email']:<24} | {u['role']:<15} | {u['status']:<12} | {u['id']:<5} |")
    print("   " + "-" * 72)

    print(f"\n💰 SỔ QUỸ TIỀN MẶT & TÀI KHOẢN NGÂN HÀNG (Accounts):")
    for a in summary["accounts"]:
        print(f"   - [ID: {a['id']}] {a['name']} ({a['type']})")

    print(f"\n📦 DANH MỤC & SẢN PHẨM MẪU (Products & Barcodes):")
    for p in summary["products"]:
        print(f"   - [{p['sku']}] {p['name']} - Giá bán: {p['price']:,} VNĐ")

    print(f"\n👥 KHÁCH HÀNG MẪU (Customers):")
    for c in summary["customers"]:
        phone_str = c['phone'] if c['phone'] else 'Không có SĐT'
        print(f"   - [ID: {c['id']}] {c['name']} ({phone_str})")

    if summary["orders"]:
        print(f"\n🧾 HÓA ĐƠN BÁN HÀNG MẪU (Orders):")
        for o in summary["orders"]:
            print(f"   - Mã đơn: {o['order_code']} | Thanh toán: {o['net_payable']:,} VNĐ | Trạng thái: {o['status']}")

    print("\n" + "=" * 70)
    print("💡 HƯỚNG DẪN TEST API TRÊN SWAGGER UI:")
    print("   1. Mở trình duyệt: http://localhost:8002/docs")
    print("   2. Chọn POST /api/v1/auth/login")
    print("   3. Đăng nhập với tài khoản 'admin' và mật khẩu 'Password123!'")
    print("   4. Copy access_token và nhấn 'Authorize' góc trên bên phải để test các API.")
    print("=" * 70 + "\n")


if __name__ == "__main__":
    try:
        asyncio.run(run_seed())
    except Exception as e:
        print(f"\n❌ Lỗi khi khởi tạo dữ liệu mẫu: {e}", file=sys.stderr)
        import traceback
        traceback.print_exc()
        sys.exit(1)

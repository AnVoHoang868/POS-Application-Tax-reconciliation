from decimal import Decimal
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession
from app.db.models.tax import TaxCategory

DEFAULT_TAX_CATEGORIES = [
    {
        "id": "DISTRIBUTION_GOODS",
        "name": "Phân phối, cung cấp hàng hóa",
        "vat_rate": Decimal("0.0100"),
        "pit_rate": Decimal("0.0050"),
        "rule_version": "HKD_2026_V1",
        "industry_code": "DISTRIBUTION",
    },
    {
        "id": "SERVICES_CONSTRUCTION",
        "name": "Dịch vụ, xây dựng không bao thầu nguyên vật liệu",
        "vat_rate": Decimal("0.0500"),
        "pit_rate": Decimal("0.0200"),
        "rule_version": "HKD_2026_V1",
        "industry_code": "SERVICE_NO_MATERIAL",
    },
    {
        "id": "MANUFACTURING_TRANSPORT",
        "name": "Sản xuất, vận tải, dịch vụ có gắn với hàng hóa",
        "vat_rate": Decimal("0.0300"),
        "pit_rate": Decimal("0.0150"),
        "rule_version": "HKD_2026_V1",
        "industry_code": "MANUFACTURING",
    },
    {
        "id": "OTHER_ACTIVITIES",
        "name": "Hoạt động kinh doanh khác",
        "vat_rate": Decimal("0.0200"),
        "pit_rate": Decimal("0.0100"),
        "rule_version": "HKD_2026_V1",
        "industry_code": "OTHER",
    },
]


async def seed_tax_categories(db: AsyncSession) -> None:
    """
    Seed the product tax groups with their industry mapping (ADR-M11-0001 4.2) if not already present.
    """
    for cat_data in DEFAULT_TAX_CATEGORIES:
        stmt = select(TaxCategory).where(TaxCategory.id == cat_data["id"])
        existing = await db.scalar(stmt)
        if not existing:
            cat = TaxCategory(**cat_data)
            db.add(cat)
    await db.commit()

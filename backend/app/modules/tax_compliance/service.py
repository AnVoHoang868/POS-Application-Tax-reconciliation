from datetime import datetime, timezone
from decimal import Decimal
from typing import Dict, List, Tuple
from sqlalchemy import select, func, and_, desc
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import selectinload

from app.core.config import settings
from app.db.models.order import Order
from app.db.models.ledger import SettlementLedger
from app.db.models.tax import TaxCategory, TaxDeclaration
from app.modules.tax_compliance.schemas import Form01CNKDItem, TaxCalculationResponse
from app.services.xml_exporter import generate_form_01_cnkd_xml


def get_quarter_date_range(period_str: str) -> Tuple[int, datetime, datetime, datetime]:
    parts = period_str.strip().upper().split("-")
    if len(parts) != 2:
        raise ValueError("Định dạng kỳ kê khai không hợp lệ. Ví dụ: '2026-Q3'")

    year = int(parts[0])
    quarter_str = parts[1]

    year_start = datetime(year, 1, 1, 0, 0, 0, tzinfo=timezone.utc)

    if quarter_str == "Q1":
        q_start = datetime(year, 1, 1, 0, 0, 0, tzinfo=timezone.utc)
        q_end = datetime(year, 3, 31, 23, 59, 59, 999999, tzinfo=timezone.utc)
    elif quarter_str == "Q2":
        q_start = datetime(year, 4, 1, 0, 0, 0, tzinfo=timezone.utc)
        q_end = datetime(year, 6, 30, 23, 59, 59, 999999, tzinfo=timezone.utc)
    elif quarter_str == "Q3":
        q_start = datetime(year, 7, 1, 0, 0, 0, tzinfo=timezone.utc)
        q_end = datetime(year, 9, 30, 23, 59, 59, 999999, tzinfo=timezone.utc)
    elif quarter_str == "Q4":
        q_start = datetime(year, 10, 1, 0, 0, 0, tzinfo=timezone.utc)
        q_end = datetime(year, 12, 31, 23, 59, 59, 999999, tzinfo=timezone.utc)
    else:
        raise ValueError(f"Quý '{quarter_str}' không hợp lệ (hỗ trợ Q1, Q2, Q3, Q4).")

    return year, year_start, q_start, q_end


class TaxComplianceService:
    @staticmethod
    async def list_categories(db: AsyncSession) -> List[TaxCategory]:
        res = await db.execute(select(TaxCategory))
        return list(res.scalars().all())

    @staticmethod
    async def calculate_period_tax(
        db: AsyncSession, period: str
    ) -> TaxCalculationResponse:
        """
        Two-Ledger Tax Calculation Engine:
        1. Only aggregates orders with is_reconciled = True.
        2. Calculates year-to-date cumulative gross revenue to verify against
           the 1 billion VND threshold under Decree 141/2026/ND-CP.
        3. Maps figures into Form 01/CNKD columns [09] -> [17].
        4. Computes net tax payable after platform/marketplace withholding deduction.
        """
        year, year_start, q_start, q_end = get_quarter_date_range(period)

        # 1. Year-to-date reconciled gross revenue
        ytd_stmt = (
            select(func.coalesce(func.sum(SettlementLedger.gross_revenue), 0))
            .join(Order, SettlementLedger.order_id == Order.id)
            .where(
                and_(
                    SettlementLedger.is_reconciled.is_(True),
                    Order.created_at >= year_start,
                    Order.created_at <= q_end,
                )
            )
        )
        ytd_res = await db.execute(ytd_stmt)
        ytd_revenue = int(ytd_res.scalar() or 0)

        is_above_threshold = ytd_revenue > settings.TAX_ANNUAL_THRESHOLD

        # 2. Reconciled orders for the specific quarter
        quarter_orders_stmt = (
            select(Order)
            .join(SettlementLedger, Order.id == SettlementLedger.order_id)
            .options(selectinload(Order.items), selectinload(Order.settlement))
            .where(
                and_(
                    SettlementLedger.is_reconciled.is_(True),
                    Order.created_at >= q_start,
                    Order.created_at <= q_end,
                )
            )
        )
        orders_res = await db.execute(quarter_orders_stmt)
        quarter_orders = orders_res.scalars().all()

        # 3. Load tax categories
        categories_res = await db.execute(select(TaxCategory))
        all_categories = {cat.id: cat for cat in categories_res.scalars().all()}

        # 4. Group items by tax category
        grouped_rev: Dict[str, Dict] = {}
        period_gross_total = 0
        total_withheld_vat = 0
        total_withheld_pit = 0

        for order in quarter_orders:
            if order.settlement:
                total_withheld_vat += int(order.settlement.tax_withheld_vat or 0)
                total_withheld_pit += int(order.settlement.tax_withheld_pit or 0)

            for item in order.items:
                cat_id = item.tax_category_id
                item_subtotal = int(item.unit_price * item.quantity)
                period_gross_total += item_subtotal

                if cat_id not in grouped_rev:
                    cat_obj = all_categories.get(cat_id)
                    cat_name = cat_obj.name if cat_obj else cat_id
                    vat_rate = item.vat_rate_snapshot
                    pit_rate = item.pit_rate_snapshot
                    grouped_rev[cat_id] = {
                        "name": cat_name,
                        "gross": 0,
                        "vat_rate": vat_rate,
                        "pit_rate": pit_rate,
                    }
                grouped_rev[cat_id]["gross"] += item_subtotal

        # 5. Build Form 01/CNKD items
        target_code_map = {
            "DISTRIBUTION_GOODS": "[09a]",
            "SERVICES_CONSTRUCTION": "[09b]",
            "MANUFACTURING_TRANSPORT": "[09c]",
            "OTHER_ACTIVITIES": "[09d]",
        }

        form_items: List[Form01CNKDItem] = []
        total_vat_due = 0
        total_pit_due = 0

        for cat_id, data in grouped_rev.items():
            gross = data["gross"]
            vat_rate = data["vat_rate"]
            pit_rate = data["pit_rate"]

            if is_above_threshold:
                vat_due = int(Decimal(gross) * vat_rate)
                pit_due = int(Decimal(gross) * pit_rate)
            else:
                vat_due = 0
                pit_due = 0

            total_vat_due += vat_due
            total_pit_due += pit_due

            form_items.append(
                Form01CNKDItem(
                    category_id=cat_id,
                    col_09_industry=data["name"],
                    col_10_target_code=target_code_map.get(cat_id, "[09]"),
                    col_11_gross_revenue=gross,
                    col_12_non_taxable_vat_rev=0,
                    col_13_zero_rate_rev=0,
                    col_14_vat_due=vat_due,
                    col_15_taxable_pit_rev=gross,
                    col_16_deductible_rev=0,
                    col_17_pit_due=pit_due,
                )
            )

        tax_withheld_total = total_withheld_vat + total_withheld_pit
        total_tax_due = total_vat_due + total_pit_due
        tax_payable = max(0, total_tax_due - tax_withheld_total)

        return TaxCalculationResponse(
            period=period,
            year=year,
            year_to_date_gross_revenue=ytd_revenue,
            is_above_threshold=is_above_threshold,
            threshold_limit=settings.TAX_ANNUAL_THRESHOLD,
            period_gross_revenue=period_gross_total,
            items=form_items,
            total_vat_due=total_vat_due,
            total_pit_due=total_pit_due,
            tax_withheld_total=tax_withheld_total,
            tax_payable=tax_payable,
        )

    @staticmethod
    async def finalize_tax_declaration(
        db: AsyncSession, period: str, xml_storage_dir: str = "/tmp"
    ) -> Tuple[TaxDeclaration, str]:
        calc = await TaxComplianceService.calculate_period_tax(db, period)

        xml_content = generate_form_01_cnkd_xml(calc)
        xml_path = f"{xml_storage_dir}/01_CNKD_{period}.xml"
        with open(xml_path, "w", encoding="utf-8") as f:
            f.write(xml_content)

        declaration = TaxDeclaration(
            period=period,
            total_gross_revenue=calc.period_gross_revenue,
            pos_gross_revenue=calc.period_gross_revenue,
            platform_gross_revenue=0,
            total_vat_due=calc.total_vat_due,
            total_pit_due=calc.total_pit_due,
            tax_withheld_total=calc.tax_withheld_total,
            tax_payable=calc.tax_payable,
            is_above_threshold=calc.is_above_threshold,
            xml_export_path=xml_path,
        )
        db.add(declaration)
        await db.commit()
        await db.refresh(declaration)

        return declaration, xml_content

    @staticmethod
    async def list_declarations(
        db: AsyncSession, limit: int = 50, offset: int = 0
    ) -> List[TaxDeclaration]:
        query = select(TaxDeclaration).order_by(desc(TaxDeclaration.created_at)).limit(limit).offset(offset)
        res = await db.execute(query)
        return list(res.scalars().all())

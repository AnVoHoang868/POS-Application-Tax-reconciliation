"""m11_tax_rules

M11 lát S2 (ADR-M11-0001 mục 4.1, migration 1):
- tạo 4 bảng luật toàn hệ thống: `tax_rule_sets`, `tax_industry_rates`, `tax_rule_parameters`, `tax_reduction_programs`;
- chèn bộ luật `HKD_2026_V1` (giá trị viết thẳng, KHÔNG import mã ứng dụng; hằng số tương ứng ở
  `app/modules/tax/rules/hkd_2026_v1.py` (cùng `RULE_SET_ID`); `tests/tax/test_tax_rules_migration.py` so view bộ luật
  của DB đã migrate với DB seed, `tests/tax/test_rules_seed.py` so cả hai với bảng tra viết tay);
- `tax_categories.industry_code`: thêm NULL -> backfill theo ánh xạ mục 4.2 -> NOT NULL;
- `tax_categories.rule_version` của 4 mã cũ chuyển sang `HKD_2026_V1` (thuế suất giữ nguyên, đã trùng bảng luật).

Không xóa hay sửa dữ liệu nào khác. DB dựng bằng `bootstrap_db.py` (create_all rồi stamp head) không chạy file này.

downgrade(): xóa cột `industry_code`, trả `rule_version` của 4 mã cũ về `TT40/2021/TT-BTC`, xóa 4 bảng luật
(dữ liệu luật do chính migration này nạp; bản luật do người dùng thêm sau đó cũng mất, cần sao lưu trước nếu có).

Revision ID: m7c9e1a3b5d7
Revises: b9d1f3a5c7e2
Create Date: 2026-11-16 10:00:00.000000
"""
import json
from datetime import date
from decimal import Decimal
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql as pg


revision: str = "m7c9e1a3b5d7"
down_revision: Union[str, Sequence[str], None] = "b9d1f3a5c7e2"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

RULE_SET_ID = "019a5e00-0000-7000-8000-00000000d201"  # cố định (dạng UUIDv7) để mọi môi trường có cùng id
INDUSTRY_CODES = "'DISTRIBUTION','SERVICE_NO_MATERIAL','LEASING','MANUFACTURING','DIGITAL_CONTENT','OTHER'"
VERIFICATION = "verification IN ('N','U','S','D','A')"
CATEGORY_INDUSTRY = {
    "DISTRIBUTION_GOODS": "DISTRIBUTION",
    "SERVICES_CONSTRUCTION": "SERVICE_NO_MATERIAL",
    "MANUFACTURING_TRANSPORT": "MANUFACTURING",
    "OTHER_ACTIVITIES": "OTHER",
}
OLD_RULE_VERSION = "TT40/2021/TT-BTC"
NEW_RULE_VERSION = "HKD_2026_V1"
PIT_REF = "L109 Điều 7.3"


def _stamps() -> list[sa.Column]:
    return [
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
    ]


def _fk_rule_set() -> sa.Column:
    return sa.Column("rule_set_id", pg.UUID(as_uuid=True),
                     sa.ForeignKey("tax_rule_sets.id", ondelete="CASCADE"), primary_key=True)


def _create_rule_set_tables() -> None:
    op.create_table(
        "tax_rule_sets",
        sa.Column("id", pg.UUID(as_uuid=True), primary_key=True),
        sa.Column("code", sa.String(30), nullable=False),
        sa.Column("effective_from", sa.Date, nullable=False),
        sa.Column("effective_to", sa.Date, nullable=True),
        sa.Column("status", sa.String(10), nullable=False),
        sa.Column("return_period_mode", sa.String(20), nullable=False, server_default=sa.text("'RETURN_DATE'")),
        sa.Column("note", sa.Text, nullable=True),
        *_stamps(),
        sa.UniqueConstraint("code", name="uq_tax_rule_sets_code"),
        sa.CheckConstraint("effective_to IS NULL OR effective_to >= effective_from", name="ck_tax_rule_sets_range"),
        sa.CheckConstraint("status IN ('DRAFT','ACTIVE','RETIRED')", name="ck_tax_rule_sets_status"),
        sa.CheckConstraint("return_period_mode IN ('RETURN_DATE','ORIGINAL_SALE_DATE')",
                           name="ck_tax_rule_sets_return_period_mode"),
    )


def _create_industry_rates() -> None:
    op.create_table(
        "tax_industry_rates",
        _fk_rule_set(),
        sa.Column("industry_code", sa.String(30), primary_key=True),
        sa.Column("name", sa.String(255), nullable=False),
        sa.Column("vat_rate", sa.Numeric(6, 4), nullable=True),
        sa.Column("pit_rate", sa.Numeric(6, 4), nullable=False),
        sa.Column("vat_source_ref", sa.String(200), nullable=True),
        sa.Column("pit_source_ref", sa.String(200), nullable=True),
        sa.Column("verification", sa.CHAR(1), nullable=False),
        sa.Column("supported_v1", sa.Boolean, nullable=False, server_default=sa.text("false")),
        *_stamps(),
        sa.CheckConstraint(f"industry_code IN ({INDUSTRY_CODES})", name="ck_tax_industry_rates_code"),
        sa.CheckConstraint(VERIFICATION, name="ck_tax_industry_rates_verification"),
        sa.CheckConstraint("NOT supported_v1 OR vat_rate IS NOT NULL", name="ck_tax_industry_rates_supported"),
    )


def _create_rule_parameters() -> None:
    op.create_table(
        "tax_rule_parameters",
        _fk_rule_set(),
        sa.Column("code", sa.String(40), primary_key=True),
        sa.Column("value", sa.Numeric(20, 6), nullable=False),
        sa.Column("unit", sa.String(10), nullable=False),
        sa.Column("source_ref", sa.String(200), nullable=False),
        sa.Column("verification", sa.CHAR(1), nullable=False),
        *_stamps(),
        sa.CheckConstraint("unit IN ('VND','RATE','DAYS')", name="ck_tax_rule_parameters_unit"),
        sa.CheckConstraint(VERIFICATION, name="ck_tax_rule_parameters_verification"),
    )


def _create_reduction_programs() -> None:
    op.create_table(
        "tax_reduction_programs",
        _fk_rule_set(),
        sa.Column("code", sa.String(30), primary_key=True),
        sa.Column("rate", sa.Numeric(6, 4), nullable=False),
        sa.Column("valid_from", sa.Date, nullable=False),
        sa.Column("valid_to", sa.Date, nullable=False),
        sa.Column("enabled_default", sa.Boolean, nullable=False),
        sa.Column("conditions_json", pg.JSONB, nullable=False, server_default=sa.text("'{}'::jsonb")),
        sa.Column("source_ref", sa.String(200), nullable=False),
        sa.Column("verification", sa.CHAR(1), nullable=False),
        *_stamps(),
        sa.CheckConstraint("code IN ('PIT_REDUCTION_30','VAT_REDUCTION_20')", name="ck_tax_reduction_programs_code"),
        sa.CheckConstraint("rate > 0 AND rate < 1", name="ck_tax_reduction_programs_rate"),
        sa.CheckConstraint("valid_to >= valid_from", name="ck_tax_reduction_programs_range"),
        sa.CheckConstraint(VERIFICATION, name="ck_tax_reduction_programs_verification"),
    )


def _insert_rule_set_and_rates() -> None:
    d = Decimal
    rates = [
        ("DISTRIBUTION", "Phân phối, cung cấp hàng hóa", d("0.0100"), d("0.0050"), "L48 Điều 12.2.b1", True),
        ("SERVICE_NO_MATERIAL", "Dịch vụ, xây dựng không bao thầu nguyên vật liệu",
         d("0.0500"), d("0.0200"), "L48 Điều 12.2.b2", False),
        ("LEASING", "Cho thuê tài sản (trừ bất động sản)", None, d("0.0500"), None, False),
        ("MANUFACTURING", "Sản xuất, vận tải, dịch vụ gắn với hàng hóa, xây dựng có bao thầu",
         d("0.0300"), d("0.0150"), "L48 Điều 12.2.b3", False),
        ("DIGITAL_CONTENT", "Nội dung thông tin số về giải trí, trò chơi, phim, ảnh, nhạc, quảng cáo số",
         None, d("0.0500"), None, False),
        ("OTHER", "Hoạt động kinh doanh khác", d("0.0200"), d("0.0100"), "L48 Điều 12.2.b4", False),
    ]
    bind = op.get_bind()
    bind.execute(sa.text(
        "INSERT INTO tax_rule_sets (id, code, effective_from, effective_to, status, return_period_mode, note) "
        "VALUES (:id, :code, :eff_from, NULL, 'ACTIVE', 'RETURN_DATE', :note)"),
        {"id": RULE_SET_ID, "code": NEW_RULE_VERSION, "eff_from": date(2026, 1, 1),
         "note": "Bộ luật hộ kinh doanh năm 2026 (L48, L109, ND68, ND141, ND398, ND174)."})
    for code, name, vat, pit, vat_ref, supported in rates:
        bind.execute(sa.text(
            "INSERT INTO tax_industry_rates (rule_set_id, industry_code, name, vat_rate, pit_rate, vat_source_ref, "
            "pit_source_ref, verification, supported_v1) "
            "VALUES (:rs, :code, :name, :vat, :pit, :vref, :pref, 'N', :sup)"),
            {"rs": RULE_SET_ID, "code": code, "name": name, "vat": vat, "pit": pit, "vref": vat_ref,
             "pref": PIT_REF, "sup": supported})


def _insert_params_and_programs() -> None:
    d = Decimal
    n = "N"
    params = [
        ("EXEMPT_THRESHOLD", d(1_000_000_000), "VND", "ND141 Điều 1; ND68 Điều 3, 4", n),
        ("PCT_METHOD_MAX", d(3_000_000_000), "VND", "ND68 Điều 4.5", n),
        ("PIT_REDUCTION_MAX_REVENUE", d(10_000_000_000), "VND", "ND398", n),
        ("PROFIT_PIT_RATE", d("0.15"), "RATE", "L109 Điều 7", n),
        ("SETTLEMENT_SMALL_EXEMPT", d(50_000), "VND", "TT89 PL I mẫu 02/CNKD-TNCN-QTT [18]", n),
        ("NONCASH_PAYMENT_MIN", d(5_000_000), "VND", "ND68 Điều 6", n),
        ("EINVOICE_REGISTER_DAYS", d(30), "DAYS", "ND141 Điều 1 (khoản 5 Điều 8 ND68)", n),
        ("WARN_RATIO", d("0.8"), "RATE", "m11-spec mục 6", "A"),
    ]
    programs = [
        ("PIT_REDUCTION_30", d("0.30"), date(2026, 10, 29), date(2027, 12, 31), True,
         {"max_revenue_param": "PIT_REDUCTION_MAX_REVENUE", "applies_to_tax_years": [2026, 2027]}, "ND398"),
        ("VAT_REDUCTION_20", d("0.20"), date(2025, 7, 1), date(2026, 12, 31), False,
         {"line_flag": "vat_reduction_eligible", "requires": "einvoice_issued_noted"}, "ND174 Điều 1, 2"),
    ]
    bind = op.get_bind()
    for code, value, unit, ref, ver in params:
        bind.execute(sa.text(
            "INSERT INTO tax_rule_parameters (rule_set_id, code, value, unit, source_ref, verification) "
            "VALUES (:rs, :code, :value, :unit, :ref, :ver)"),
            {"rs": RULE_SET_ID, "code": code, "value": value, "unit": unit, "ref": ref, "ver": ver})
    for code, rate, valid_from, valid_to, enabled, conditions, ref in programs:
        bind.execute(sa.text(
            "INSERT INTO tax_reduction_programs (rule_set_id, code, rate, valid_from, valid_to, enabled_default, "
            "conditions_json, source_ref, verification) "
            "VALUES (:rs, :code, :rate, :vf, :vt, :en, CAST(:cond AS jsonb), :ref, 'N')"),
            {"rs": RULE_SET_ID, "code": code, "rate": rate, "vf": valid_from, "vt": valid_to, "en": enabled,
             "cond": json.dumps(conditions), "ref": ref})


def _backfill_tax_categories() -> None:
    op.add_column("tax_categories", sa.Column("industry_code", sa.String(30), nullable=True))
    bind = op.get_bind()
    for category_id, industry in CATEGORY_INDUSTRY.items():
        bind.execute(sa.text("UPDATE tax_categories SET industry_code = :i WHERE id = :c"),
                     {"i": industry, "c": category_id})
    bind.execute(sa.text("UPDATE tax_categories SET industry_code = 'OTHER' WHERE industry_code IS NULL"))
    op.alter_column("tax_categories", "industry_code", nullable=False)
    bind.execute(sa.text("UPDATE tax_categories SET rule_version = :new WHERE id = ANY(:ids)"),
                 {"new": NEW_RULE_VERSION, "ids": list(CATEGORY_INDUSTRY)})


def upgrade() -> None:
    _create_rule_set_tables()
    _create_industry_rates()
    _create_rule_parameters()
    _create_reduction_programs()
    _insert_rule_set_and_rates()
    _insert_params_and_programs()
    _backfill_tax_categories()


def downgrade() -> None:
    bind = op.get_bind()
    bind.execute(sa.text("UPDATE tax_categories SET rule_version = :old WHERE id = ANY(:ids)"),
                 {"old": OLD_RULE_VERSION, "ids": list(CATEGORY_INDUSTRY)})
    op.drop_column("tax_categories", "industry_code")
    op.drop_table("tax_reduction_programs")
    op.drop_table("tax_rule_parameters")
    op.drop_table("tax_industry_rates")
    op.drop_table("tax_rule_sets")

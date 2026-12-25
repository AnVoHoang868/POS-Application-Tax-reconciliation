"""Quyết toán TNCN theo lợi nhuận, mẫu 02/CNKD-TNCN-QTT dòng [09]..[20] (spec 3.6.2, ADR 5.2 bước 6)."""

from collections.abc import Mapping
from decimal import Decimal

from app.modules.tax.engine.codes import (
    COGS_GROUP,
    EXPENSE_GROUPS,
    ParamCode,
    ReductionCode,
    WarningCode,
)
from app.modules.tax.engine.decimals import ZERO
from app.modules.tax.engine.periods import QUARTERS_PER_YEAR
from app.modules.tax.engine.rounding import round_half_up
from app.modules.tax.engine.types import (
    RuleSetIn,
    SettlementIn,
    SettlementOut,
    Severity,
    TaxWarning,
)

# [14] Đã khấu trừ: hộ bán lẻ không bị khấu trừ thuế TNCN (spec 3.6.2).
WITHHELD_PIT = 0


# Kiểm tra dữ liệu quyết toán (phương pháp lợi nhuận, ngoài phạm vi đồ án).
def validate_settlement(data: SettlementIn) -> None:
    """Số tạm nộp, [16] và mọi nhóm chi phí không được âm; nhóm lạ bị từ chối. Giá vốn ròng được âm."""
    unknown = set(data.expense_groups) - set(EXPENSE_GROUPS)
    if unknown:
        raise ValueError(f"nhóm chi phí không hợp lệ: {sorted(unknown)}")
    if any(amount < 0 for amount in data.expense_groups.values()):
        raise ValueError("chi phí theo nhóm không được âm")
    if data.pit_provisional_paid is not None and data.pit_provisional_paid < 0:
        raise ValueError("số tạm nộp thực tế không được âm")
    if data.disaster_reduction < 0:
        raise ValueError("khoản giảm [16] không được âm")


# Tổng chi phí các nhóm [10a]..[10e]: nhóm A cộng giá vốn, mỗi nhóm làm tròn một lần.
def expense_group_totals(groups: Mapping[str, Decimal], cogs: Decimal) -> dict[str, int]:
    """[10a]..[10e]: group A adds the cost of goods sold to its expenses, then every group is rounded once (spec 3.6.2).

    Public so the S2c book uses the same arithmetic as the settlement."""
    exact = {code: groups.get(code, ZERO) for code in EXPENSE_GROUPS}
    exact[COGS_GROUP] += cogs
    return {code: round_half_up(amount) for code, amount in exact.items()}


# Tổng chi phí từng nhóm từ dữ liệu quyết toán.
def _expense_groups(data: SettlementIn) -> dict[str, int]:
    return expense_group_totals(data.expense_groups, data.cogs)


# Tính các dòng [17]..[20] của mẫu 02: số phải nộp, miễn khoản nhỏ, nộp thừa.
def _balance_lines(
    l13: int, l13a: int, l15: int | None, l16: int, small_exempt: int
) -> tuple[int | None, int | None, int | None, int | None]:
    """([17], [18], [19], [20]); tất cả None khi chưa có [15]."""
    if l15 is None:
        return None, None, None, None
    net = l13 - l13a - WITHHELD_PIT - l15 - l16
    l17 = max(0, net)
    l18 = l17 if l17 <= small_exempt else 0
    return l17, l18, l17 - l18, max(0, -net)


# Tính các dòng [09]..[20] của quyết toán 02/CNKD-TNCN-QTT (phương pháp lợi nhuận, ngoài phạm vi đồ án).
def compute_settlement(
    rules: RuleSetIn,
    data: SettlementIn,
    revenue_total: Decimal,
    reduction_applies: bool,
) -> tuple[SettlementOut, tuple[TaxWarning, ...]]:
    """Tính các dòng quyết toán và cảnh báo kèm theo (cảnh báo gắn vào quý 4).

    Doanh thu năm ≤ ngưỡng: không quyết toán, [15] thiếu thì coi là 0, [20] = [15] (spec 3.6.3)."""
    exempt = revenue_total <= rules.params[ParamCode.EXEMPT_THRESHOLD]
    groups = _expense_groups(data)
    l09 = round_half_up(revenue_total)
    l10 = sum(groups.values())
    l11 = l09 - l10
    l12 = rules.params[ParamCode.PROFIT_PIT_RATE]
    l13 = 0 if exempt else round_half_up(Decimal(max(0, l11)) * l12)
    reduction_rate = rules.reductions[ReductionCode.PIT_REDUCTION_30].rate if reduction_applies else ZERO
    l13a = round_half_up(Decimal(l13) * reduction_rate)
    paid = None if data.pit_provisional_paid is None else round_half_up(data.pit_provisional_paid)
    l16 = round_half_up(data.disaster_reduction)
    if exempt:
        l15 = paid or 0
        l17, l18, l19, l20 = 0, 0, 0, l15
    else:
        l15 = paid
        small_exempt = round_half_up(rules.params[ParamCode.SETTLEMENT_SMALL_EXEMPT])
        l17, l18, l19, l20 = _balance_lines(l13, l13a, l15, l16, small_exempt)
    out = SettlementOut(
        l09=l09, l10=l10, l10_groups=groups, l11=l11, l12=l12, l13=l13, l13a=l13a, l14=WITHHELD_PIT,
        l15=l15, l16=l16, l17=l17, l18=l18, l19=l19, l20=l20,
    )
    return out, _settlement_warnings(exempt, l15, data.cogs)


# Cảnh báo kèm quyết toán.
def _settlement_warnings(exempt: bool, l15: int | None, cogs: Decimal) -> tuple[TaxWarning, ...]:
    found: list[TaxWarning] = []
    if exempt:
        found.append(TaxWarning(WarningCode.SETTLEMENT_NOT_REQUIRED, Severity.INFO, QUARTERS_PER_YEAR))
    if l15 is None:
        found.append(TaxWarning(WarningCode.PROVISIONAL_PAID_REQUIRED, Severity.BLOCKING, QUARTERS_PER_YEAR))
    if cogs < 0:
        found.append(TaxWarning(WarningCode.NEGATIVE_NET_COGS, Severity.INFO, QUARTERS_PER_YEAR))
    return tuple(found)

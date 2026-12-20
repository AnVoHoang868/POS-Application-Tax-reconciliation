"""Store profiles, calendar and demand model (spec 1.2, 1.4). Pure functions, seeded RNG only."""
from __future__ import annotations

import bisect
import itertools
import random
from dataclasses import dataclass, field
from datetime import date, datetime, timedelta

from tools.seedgen.catalog import ITEMS, ItemDef
from tools.seedgen.clock import VN_TZ

TET = date(2026, 2, 17)  # Mùng 1 Tết Bính Ngọ
CLOSED_DAYS = {TET, TET + timedelta(days=1), TET + timedelta(days=2)}  # mùng 1-3
PRE_TET = (TET - timedelta(days=14), TET - timedelta(days=1))
POST_TET = (TET + timedelta(days=3), TET + timedelta(days=9))
HOLIDAYS = {date(2025, 9, 2), date(2026, 1, 1), date(2026, 4, 30), date(2026, 5, 1), date(2026, 9, 2)}
OPEN_MIN, CLOSE_MIN = 6 * 60, 22 * 60


@dataclass(frozen=True)
class StoreProfile:
    key: str
    name: str
    business_type: str
    address: str
    tax_code: str
    admin_name: str
    admin_email: str
    staff_name: str
    staff_email: str
    bank_name: str
    bank_code: str
    bank_label: str  # short name in the account name, e.g. "Tài khoản VietinBank"
    bank_account_number: str  # fictitious, starts with 9999
    bank_opening: int
    cash_float: int  # moved from bank to the cash drawer on day 1
    base_invoices: float  # invoices per normal day
    staff_shift: tuple[int, int]  # minutes of day, the STAFF sells inside this window
    staff_day_off: int  # weekday, Monday = 0
    customer_cap: int
    password: str = "Seed@2025a"
    items: tuple[str, ...] = field(default_factory=lambda: tuple(i.code for i in ITEMS))


STORE_A = StoreProfile(
    key="A", name="Tạp hóa Minh An", business_type="Bán lẻ tạp hóa",
    address="12 Đường số 7, Phường Bình Trị Đông, TP.HCM", tax_code="8999000001",
    admin_name="Nguyễn Minh An", admin_email="chu.minhan@example.com",
    staff_name="Lê Thị Thu", staff_email="thungan.minhan@example.com",
    bank_name="Ngân hàng TMCP Công Thương Việt Nam", bank_code="ICB", bank_label="VietinBank",
    bank_account_number="9999000000001",
    bank_opening=40_000_000, cash_float=3_000_000, base_invoices=36.0,
    staff_shift=(7 * 60, 17 * 60), staff_day_off=6, customer_cap=120,
)

PROFILES = {"A": STORE_A}


def in_range(d: date, span: tuple[date, date]) -> bool:
    return span[0] <= d <= span[1]


def day_factor(d: date, rng: random.Random) -> float:
    if d in CLOSED_DAYS:
        return 0.0
    f = 1.15 if d.weekday() >= 5 else 0.94
    if in_range(d, PRE_TET):
        f *= 1.8
    elif in_range(d, POST_TET):
        f *= 0.6
    if d in HOLIDAYS:
        f *= 1.2
    if rng.random() < 0.10:  # rainy day
        f *= 0.8
    return f


def invoice_count(profile: StoreProfile, d: date, rng: random.Random) -> int:
    mean = profile.base_invoices * day_factor(d, rng)
    if mean <= 0:
        return 0
    return max(0, round(rng.gauss(mean, mean ** 0.5)))


def sale_minute(rng: random.Random) -> float:
    """Minute of day in [06:00, 22:00): morning and evening peaks carry about 55% of the orders."""
    while True:
        r = rng.random()
        if r < 0.30:
            m = rng.gauss(7.5 * 60, 40)
        elif r < 0.55:
            m = rng.gauss(18.5 * 60, 60)
        else:
            m = rng.uniform(OPEN_MIN, CLOSE_MIN)
        if OPEN_MIN <= m < CLOSE_MIN - 1:
            return m


def sale_times(profile: StoreProfile, d: date, rng: random.Random) -> list[datetime]:
    n = invoice_count(profile, d, rng)
    minutes = sorted(sale_minute(rng) for _ in range(n))
    start = datetime(d.year, d.month, d.day, tzinfo=VN_TZ)
    return [start + timedelta(minutes=m) for m in minutes]


LINE_COUNTS = [1, 2, 3, 4, 5, 6]
LINE_WEIGHTS = [46, 30, 13, 7, 3, 1]
MULTI_QTY = [1, 2, 3, 4, 5, 6, 10]
MULTI_W = [58, 22, 9, 5, 3, 2, 1]
SINGLE_QTY = [1, 2, 3]
SINGLE_W = [90, 9, 1]


class BasketModel:
    """Weighted item picker; Tết changes the weights."""

    def __init__(self, items: list[ItemDef]):
        self.items = items
        self._normal = self._cum([i.weight for i in items])
        self._tet = self._cum([i.weight * i.tet for i in items])

    @staticmethod
    def _cum(weights: list[float]) -> list[float]:
        return list(itertools.accumulate(weights))

    def basket(self, d: date, rng: random.Random) -> list[tuple[ItemDef, int]]:
        cum = self._tet if in_range(d, PRE_TET) else self._normal
        n = rng.choices(LINE_COUNTS, LINE_WEIGHTS)[0]
        chosen: dict[str, tuple[ItemDef, int]] = {}
        for _ in range(n * 3):
            if len(chosen) >= n:
                break
            item = self.items[bisect.bisect_left(cum, rng.random() * cum[-1])]
            if item.code in chosen:
                continue
            if item.multi:
                qty = rng.choices(MULTI_QTY, MULTI_W)[0]
            else:
                qty = rng.choices(SINGLE_QTY, SINGLE_W)[0]
            chosen[item.code] = (item, qty)
        return list(chosen.values())

    def expected_daily_units(self, invoices_per_day: float, samples: int = 4000) -> dict[str, float]:
        """Monte Carlo prior of units sold per item per normal day (seeded, independent of the run)."""
        rng = random.Random(12345)
        units: dict[str, float] = {i.code: 0.0 for i in self.items}
        d = date(2025, 10, 15)
        for _ in range(samples):
            for item, qty in self.basket(d, rng):
                units[item.code] += qty
        return {k: v / samples * invoices_per_day for k, v in units.items()}


def quarter_of(d: date) -> tuple[int, int]:
    return d.year, (d.month - 1) // 3 + 1

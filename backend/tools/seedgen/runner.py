"""Event loop of one store (spec 2.3, 3): plan a day, run every event through the API, compare with the oracle.

Every write goes through ApiClient as the lowest role that holds the needed permission flag.
The only direct database calls are the closed exceptions of spec section 8 and read-only checks.
"""
from __future__ import annotations

import csv
import heapq
import io
import itertools
import json
import math
import random
from collections import defaultdict
from dataclasses import dataclass
from datetime import date, datetime, timedelta, timezone
from typing import Any, Awaitable, Callable, Optional

import os

from tools.seedgen.catalog import (
    CATEGORIES, FIRST_NAMES, ITEM_BY_CODE, ITEMS, LAST_NAMES, MIDDLE_NAMES, SUPPLIERS, SupplierDef, ean13_instore,
)
from tools.seedgen.client import ApiClient
from tools.seedgen.clock import VN_TZ, SimClock, vn_date
from tools.seedgen.ids import uuid7_at
from tools.seedgen.invariants import compare_with_oracle
from tools.seedgen.oracle import ODebt, OInvoice, OPayment, Oracle, OracleMismatch, expect, qty
from tools.seedgen.scenario import (
    CLOSED_DAYS, PRE_TET, BasketModel, StoreProfile, in_range, quarter_of, sale_times,
)

CASH_RESERVE = 1_500_000  # change kept in the drawer, never spent on suppliers
CASH_KEEP_AFTER_DEPOSIT = 3_000_000
STAFF_TEMP_PASSWORD = "TamThoi@2025"
UNVERIFIED_DAYS = 4  # trailing days whose hand-confirmed VietQR money has no bank statement yet
LOW_STOCK_END_CODES = ("GV07", "HM05", "DK12", "BK02", "DD02")
EXPENSE_CATEGORIES = [
    # key, name, type, deductible
    ("power", "Điện nước", "EXPENSE", True),
    ("salary", "Lương nhân viên", "EXPENSE", True),
    ("internet", "Internet, điện thoại", "EXPENSE", True),
    ("bags", "Vật tư (túi nilon, băng keo)", "EXPENSE", True),
    ("repair", "Sửa chữa, bảo trì", "EXPENSE", True),
    ("carton", "Bán thùng carton, ve chai", "OTHER_INCOME", False),
    ("bonus", "Thưởng doanh số nhà cung cấp", "OTHER_INCOME", False),
]
RETURN_REASONS = ["Khách đổi ý", "Hàng bị móp", "Mua nhầm loại", "Bao bì bị rách"]


def _wall() -> float:
    """Real elapsed seconds; os.times() is not patched by time-machine."""
    return os.times().elapsed


def vn_at(d: date, hour: int, minute: int = 0, second: int = 0) -> datetime:
    return datetime(d.year, d.month, d.day, hour, minute, second, tzinfo=VN_TZ)


def last_day_of_month(d: date) -> date:
    nxt = (d.replace(day=28) + timedelta(days=4)).replace(day=1)
    return nxt - timedelta(days=1)


@dataclass(order=True)
class Event:
    t: datetime
    seq: int
    name: str
    fn: Callable[..., Awaitable[Any]]
    args: tuple

    def __init__(self, t, seq, name, fn, args):
        self.t, self.seq, self.name, self.fn, self.args = t, seq, name, fn, args


class StoreSim:
    def __init__(self, profile: StoreProfile, client: ApiClient, clock: SimClock, seed: int,
                 start_day: date, t_end: datetime, session_factory, engine, log=print):
        self.p = profile
        self.api = client
        self.clock = clock
        self.rng = random.Random(f"{seed}-{profile.key}")
        self.start_day = start_day
        self.t_end = t_end
        self.session_factory = session_factory
        self.engine = engine
        self.log = log
        self.oracle = Oracle()
        self.items = [ITEM_BY_CODE[c] for c in profile.items]
        self.basket_model = BasketModel(self.items)
        self.prior = self.basket_model.expected_daily_units(profile.base_invoices)
        self.admin, self.staff = f"{profile.key}-admin", f"{profile.key}-staff"
        self.heap: list[Event] = []
        self._seq = itertools.count()
        self.store_id = ""
        self.category_ids: dict[str, str] = {}
        self.supplier_ids: dict[str, str] = {}
        self.expense_cat_ids: dict[str, str] = {}
        self.customers: list[str] = []
        self.phones: set[str] = set()
        self.receipts: list[dict] = []
        self.cost_factor = self._cost_factors(seed)
        self.stop_reorder_from = t_end.astimezone(VN_TZ).date() - timedelta(days=12)
        self.special: dict[str, Any] = {}
        # VietQR money the cashier confirmed by hand, per VN day, until the owner imports that day's bank statement.
        # Own RNG: the statement imports must not shift the random stream of the sales history.
        self.bank_lines: dict[date, list[tuple[datetime, str, int]]] = defaultdict(list)
        self.bank_rng = random.Random(f"{seed}-{profile.key}-bank")
        self.counters = {"sales": 0, "vietqr": 0, "returns": 0, "imports": 0, "debt_payments": 0,
                         "expenses": 0, "transfers": 0, "counts": 0, "price_updates": 0, "customers": 0,
                         "sweeps": 0, "statements": 0}

    # ================================================================== helpers
    def push(self, t: datetime, name: str, fn, *args) -> None:
        heapq.heappush(self.heap, Event(t, next(self._seq), name, fn, args))

    def new_id(self, t: datetime) -> str:
        """Client id for a call about to run at `t`; its UUIDv7 time equals the instant the call will get."""
        return str(uuid7_at(self.clock.peek(t), self.rng))

    async def call(self, t: datetime, user: Optional[str], method: str, path: str, body: Any = None,
                   label: str = "") -> tuple[Any, datetime]:
        with self.clock.at(t) as now:
            self.api.event = f"{self.p.key} {label or path} @ {now.astimezone(VN_TZ):%Y-%m-%d %H:%M:%S}"
            data = await self.api.request(method, path, as_user=user, json_body=body)
        return data, now

    def staff_on_duty(self, t: datetime) -> bool:
        local = t.astimezone(VN_TZ)
        minute = local.hour * 60 + local.minute
        return local.weekday() != self.p.staff_day_off and self.p.staff_shift[0] <= minute < self.p.staff_shift[1]

    def seller_at(self, t: datetime) -> str:
        return self.staff if self.staff_on_duty(t) else self.admin

    @property
    def cash(self):
        return self.oracle.account_of("CASH")

    @property
    def bank(self):
        return self.oracle.account_of("BANK")

    def _cost_factors(self, seed: int) -> dict[tuple[str, int], float]:
        rng = random.Random(f"{seed}-drift")
        out = {}
        for item in ITEMS:
            f = 1.0
            for q in range(0, 8):
                if q > 0:
                    f *= 1 + 0.008 + rng.uniform(-0.02, 0.02)
                out[(item.code, q)] = f
        return out

    def quarter_index(self, d: date) -> int:
        y0, q0 = quarter_of(self.start_day)
        y, q = quarter_of(d)
        return (y * 4 + q) - (y0 * 4 + q0)

    def unit_cost(self, code: str, d: date) -> int:
        item = ITEM_BY_CODE[code]
        return int(round(item.cost * self.cost_factor[(code, self.quarter_index(d))] / 100) * 100)

    def demand(self, code: str, d: date, days: int) -> float:
        """Expected units over [d, d+days), with the Tết uplift the owner plans for."""
        item = ITEM_BY_CODE[code]
        total = 0.0
        for k in range(days):
            day = d + timedelta(days=k)
            if day in CLOSED_DAYS:
                continue
            f = item.tet * 1.8 if in_range(day, PRE_TET) else 1.0
            total += self.prior[code] * f
        return total

    # ================================================================== setup (day 1)
    async def setup(self) -> None:
        d = self.start_day
        t = vn_at(d, 8, 0)
        p = self.p
        data, now = await self.call(t, None, "POST", "/auth/register-store", {
            "store_name": p.name, "business_type": p.business_type, "tax_code": p.tax_code,
            "admin_name": p.admin_name, "email": p.admin_email, "password": p.password,
        }, "register-store")
        self.api.tokens[self.admin] = data["access_token"]
        self.store_id = data["store"]["id"]
        await self.call(t + timedelta(minutes=1), self.admin, "PATCH", "/store", {"address": p.address})
        # Cashier returns default to PENDING_APPROVAL; the generated history models returns that complete at the till.
        await self.call(t + timedelta(minutes=1, seconds=30), self.admin, "PUT", "/store/settings",
                        {"return_staff_requires_approval": False})

        accounts, _ = await self.call(t + timedelta(minutes=2), self.admin, "GET", "/accounts")
        cash = next(a for a in accounts if a["account_type"] == "CASH")
        self.oracle.add_account(cash["id"], "CASH", cash["current_balance"])
        bank, _ = await self.call(t + timedelta(minutes=3), self.admin, "POST", "/accounts", {
            "name": f"Tài khoản {p.bank_label}", "account_type": "BANK", "opening_balance": p.bank_opening,
            "bank_code": p.bank_code, "bank_name": p.bank_name, "account_number": p.bank_account_number,
            "account_holder": "HO KINH DOANH " + p.admin_name.upper(),
        }, "create bank account")
        self.oracle.add_account(bank["id"], "BANK", p.bank_opening)
        await self.transfer(t + timedelta(minutes=4), self.bank.id, self.cash.id, p.cash_float, "Rút tiền lẻ đầu kỳ")

        # Staff: ADMIN creates the account, the cashier logs in and changes the temporary password (M1-R6)
        await self.call(t + timedelta(minutes=6), self.admin, "POST", "/users", {
            "full_name": p.staff_name, "email": p.staff_email, "username": p.staff_email.split("@")[0],
            "role": "STAFF", "password": STAFF_TEMP_PASSWORD,
        }, "create staff")
        with self.clock.at(t + timedelta(minutes=8)):
            await self.api.login(self.staff, p.staff_email, STAFF_TEMP_PASSWORD)
        data, _ = await self.call(t + timedelta(minutes=9), self.staff, "POST", "/auth/change-password",
                                  {"current_password": STAFF_TEMP_PASSWORD, "new_password": p.password})
        self.api.tokens[self.staff] = data["access_token"]

        t = vn_at(d, 8, 15)
        for group, name in CATEGORIES.items():
            res, _ = await self.call(t, self.admin, "POST", "/categories", {"name": name}, "create category")
            self.category_ids[group] = res["id"]
        for n, item in enumerate(self.items, start=1):
            min_alert = max(2, math.ceil(self.prior[item.code] * 2))
            body = {
                "id": self.new_id(t), "sku": f"{p.key}-{item.code}",
                "barcode": ean13_instore(ord(p.key) * 1000 + n), "name": item.name, "unit": item.unit,
                "selling_price": item.sell, "purchase_price": item.cost, "min_stock_alert": str(min_alert),
                "track_expiry": item.track_expiry, "category_id": self.category_ids[item.group],
            }
            res, _ = await self.call(t, self.admin, "POST", "/products", body, f"create product {item.code}")
            expect(f"{item.code}.stock_quantity", 0, qty(res["stock_quantity"]))
            self.oracle.add_product(res["id"], item, item.sell, min_alert)

        t = vn_at(d, 10, 0)
        for s in SUPPLIERS:
            res, _ = await self.call(t, self.admin, "POST", "/suppliers", {"name": s.name, "address": s.address},
                                     "create supplier")
            self.supplier_ids[s.key] = res["id"]
        for key, name, typ, deductible in EXPENSE_CATEGORIES:
            res, _ = await self.call(t, self.admin, "POST", "/expense-categories",
                                     {"name": name, "type": typ, "is_tax_deductible": deductible},
                                     "create expense category")
            self.expense_cat_ids[key] = res["id"]

        # Opening stock: one receipt per supplier, half paid now (spec 3: stock always starts at 0, M2-R1)
        for k, s in enumerate(SUPPLIERS):
            await self.delivery(vn_at(d, 14, 0) + timedelta(minutes=15 * k), s, initial=True)

    # ================================================================== day plan
    def plan_day(self, d: date) -> None:
        if d == self.start_day:
            return
        rng = self.rng
        closed = d in CLOSED_DAYS
        self.push(vn_at(d, 5, 50), "login admin", self.ev_login, self.admin, self.p.admin_email)
        if d.weekday() != self.p.staff_day_off and not closed:
            self.push(vn_at(d, 6, 50), "login staff", self.ev_login, self.staff, self.p.staff_email)
        if closed:
            return
        if d.day == 1 and d.month in (1, 4, 7, 10):
            self.push(vn_at(d, 6, 5), "price update", self.ev_price_update)
        for k, s in enumerate(SUPPLIERS):
            scheduled = d.weekday() in s.delivery_weekdays
            self.push(vn_at(d, 7, 30) + timedelta(minutes=12 * k), "delivery", self.ev_delivery, s, scheduled)
        if d == self.t_end.astimezone(VN_TZ).date() - timedelta(days=8):
            self.push(vn_at(d, 8, 20), "short-dated lot", self.ev_short_dated_lot)
        for t in sale_times(self.p, d, rng):
            self.push(t, "sale", self.ev_sale)
        # Recurring cash book entries (M9)
        if d.day == 5:
            amount = rng.randrange(900, 1400) * 1000
            if d.month in (4, 5, 6, 7):
                amount = amount * 5 // 4 // 1000 * 1000
            self.push(vn_at(d, 9, 30), "expense power", self.ev_expense, "power", amount, "BANK",
                      "Điện lực", f"Tiền điện nước tháng {(d - timedelta(days=6)).month}")
        if d.day == 10:
            self.push(vn_at(d, 20, 0), "expense salary", self.ev_expense, "salary", 5_000_000, "BANK",
                      self.p.staff_name, f"Lương tháng {(d - timedelta(days=11)).month}")
        if d.day == 15:
            self.push(vn_at(d, 9, 0), "expense internet", self.ev_expense, "internet", 220_000, "BANK",
                      "Nhà mạng", "Cước Internet và điện thoại")
        if d.weekday() == 5:
            self.push(vn_at(d, 9, 15), "expense bags", self.ev_expense, "bags", rng.randrange(60, 101) * 1000,
                      "CASH", "Tiệm bao bì", "Túi nilon, băng keo")
        if rng.random() < 0.016:
            self.push(vn_at(d, 15, 0), "expense repair", self.ev_expense, "repair", rng.randrange(15, 61) * 10_000,
                      "CASH", "Thợ sửa", "Sửa tủ mát, quạt")
        if d.day == 25:
            self.push(vn_at(d, 16, 0), "income carton", self.ev_expense, "carton", rng.randrange(40, 81) * 1000,
                      "CASH", "Vựa ve chai", "Bán thùng carton")
        if d.day == 20 and d.month in (1, 4, 7, 10):
            self.push(vn_at(d, 10, 0), "income bonus", self.ev_expense, "bonus", rng.randrange(30, 61) * 10_000,
                      "BANK", SUPPLIERS[1].name, "Thưởng doanh số quý")
        if d.weekday() == 0:
            self.push(vn_at(d, 21, 45), "deposit", self.ev_deposit)
        if d == last_day_of_month(d) and d.month in (3, 6, 9, 12):
            self.push(vn_at(d, 22, 5), "cash count", self.ev_cash_adjust)
        count_day = last_day_of_month(d)
        while count_day.weekday() == self.p.staff_day_off or count_day in CLOSED_DAYS:
            count_day -= timedelta(days=1)
        if d == count_day:
            self.push(vn_at(d, 22, 10), "stock count", self.ev_stock_count)
        if d == self.start_day + timedelta(days=9):
            self.push(vn_at(d, 22, 30), "wrong import", self.ev_wrong_import)

    # ================================================================== main loop
    async def run(self) -> None:
        started = _wall()
        await self.setup()
        await self.end_of_day(self.start_day)
        end_day = self.t_end.astimezone(VN_TZ).date()
        planned = self.start_day
        current = self.start_day
        while True:
            if not self.heap or vn_date(self.heap[0].t) > planned:
                if planned >= end_day:
                    break
                planned += timedelta(days=1)
                self.plan_day(planned)
                continue
            ev = heapq.heappop(self.heap)
            if ev.t > self.t_end or (self.clock.last and self.clock.last + timedelta(seconds=1) > self.t_end):
                continue
            day = vn_date(ev.t)
            while day > current:
                await self.sweep(vn_at(current, 23, 59))
                await self.end_of_day(current)
                current += timedelta(days=1)
                if current.day == 1 or current == end_day:
                    self.log(f"[{self.p.key}] {current} sales={self.counters['sales']} calls={self.api.calls} "
                             f"elapsed={_wall() - started:.0f}s")
            await self.sweep(ev.t)
            await ev.fn(ev.t, *ev.args)
        await self.sweep(self.t_end)
        await self.end_of_day(current)
        self.log(f"[{self.p.key}] done: {self.counters} calls={self.api.calls} "
                 f"elapsed={_wall() - started:.0f}s")

    async def sweep(self, t: datetime) -> None:
        """Background expiry job (exception E3): runs when the oracle knows an invoice is due."""
        due = [inv for inv in self.oracle.pending.values() if inv.expires_at and inv.expires_at <= t]
        if not due:
            return
        from app.modules.pos.expiry import expire_due_invoices
        latest = max(inv.expires_at for inv in due)
        wanted = latest + timedelta(seconds=30)
        if wanted >= t:
            wanted = latest
        with self.clock.at(wanted) as now:
            count = await expire_due_invoices(self.session_factory)
        expected = [inv for inv in self.oracle.pending.values() if inv.expires_at and inv.expires_at <= now]
        expect(f"expired invoices at {now}", len(expected), count)
        for inv in expected:
            self.oracle.cancel_invoice(inv, now, expired=True)
        self.counters["sweeps"] += 1

    async def end_of_day(self, d: date) -> None:
        async with self.engine.connect() as conn:
            await compare_with_oracle(conn, self.store_id, self.oracle, f"{self.p.key} {d}")
        if d <= self.t_end.astimezone(VN_TZ).date() - timedelta(days=UNVERIFIED_DAYS):
            await self.import_statement(d)

    async def import_statement(self, d: date) -> None:
        """The owner imports the day's bank statement at closing: every hand-confirmed VietQR line comes back
        MANUAL_CONFIRMED. The last UNVERIFIED_DAYS days stay unverified, for the demo statement (tools/demo_statement)."""
        lines = self.bank_lines.pop(d, [])
        if not lines:
            return
        out = io.StringIO()
        writer = csv.writer(out)
        writer.writerow(["Ngày giao dịch", "Nội dung", "Ghi có", "Mã giao dịch"])
        for n, (confirmed_at, code, amount) in enumerate(sorted(lines), start=1):
            posted = (confirmed_at - timedelta(seconds=40)).astimezone(VN_TZ)  # the bank books it just before
            ref = f"{d:%y%m%d}{n:04d}"
            writer.writerow([f"{posted:%d-%m-%Y %H:%M:%S}", f"CT DEN:{ref} {code} chuyen tien", amount, ref])
        t = vn_at(d, 23, 59)
        batch_id = str(uuid7_at(self.clock.peek(t), self.bank_rng))
        mapping = {"header_row": 1, "date": 0, "description": 1, "credit": 2, "reference": 3}
        with self.clock.at(t) as now:
            self.api.event = f"{self.p.key} statement import @ {now.astimezone(VN_TZ):%Y-%m-%d %H:%M:%S}"
            res = await self.api.request("POST", "/reconciliation/imports", as_user=self.admin, data={
                "import_batch_id": batch_id, "account_id": self.bank.id, "dry_run": "false",
                "mapping": json.dumps(mapping)}, files={"file": (f"saoke_{d:%Y%m%d}.csv", out.getvalue().encode(), "text/csv")})
        expect(f"statement {d} manual_confirmed", len(lines), res["results"]["manual_confirmed"])
        expect(f"statement {d} new_rows", len(lines), res["new_rows"])
        self.counters["statements"] += 1

    # ================================================================== events
    async def ev_login(self, t: datetime, user: str, email: str) -> None:
        with self.clock.at(t):
            self.api.event = f"{self.p.key} login"
            await self.api.login(user, email, self.p.password)

    async def transfer(self, t: datetime, src: str, dst: str, amount: int, note: str) -> None:
        body = {"id": self.new_id(t), "from_account_id": src, "to_account_id": dst, "amount": amount, "note": note}
        res, _ = await self.call(t, self.admin, "POST", "/accounts/transfer", body, "transfer")
        expect("transfer.legs", [-amount, amount], [x["signed_amount"] for x in res["transactions"]])
        self.oracle.move_money(src, -amount)
        self.oracle.move_money(dst, amount)
        self.counters["transfers"] += 1

    async def ev_deposit(self, t: datetime) -> None:
        amount = (self.cash.balance - CASH_KEEP_AFTER_DEPOSIT) // 100_000 * 100_000
        if amount >= 500_000:
            await self.transfer(t, self.cash.id, self.bank.id, amount, "Nộp tiền mặt vào tài khoản")

    async def ev_cash_adjust(self, t: datetime) -> None:
        delta = self.rng.randrange(-20, 11) * 1000
        if delta == 0:
            return
        actual = self.cash.balance + delta
        body = {"id": self.new_id(t), "actual_balance": actual, "reason": "Kiểm quỹ cuối quý, lệch tiền lẻ"}
        res, _ = await self.call(t, self.admin, "POST", f"/accounts/{self.cash.id}/adjust", body, "cash adjust")
        expect("adjust.signed_amount", delta, res["signed_amount"])
        self.oracle.move_money(self.cash.id, delta)

    async def ev_expense(self, t: datetime, cat: str, amount: int, kind: str, recipient: str, desc: str) -> None:
        income = cat in ("carton", "bonus")
        acc = self.oracle.account_of(kind)
        if not income and acc.balance < amount:
            other = self.bank if acc.kind == "CASH" else self.cash
            if other.balance - (CASH_RESERVE if other.kind == "CASH" else 0) < amount:
                self.log(f"[{self.p.key}] skip expense {cat} {amount:,}: no account has enough balance")
                return
            acc = other
        body = {"id": self.new_id(t), "category_id": self.expense_cat_ids[cat], "account_id": acc.id,
                "amount": amount, "recipient_name": recipient, "description": desc}
        res, _ = await self.call(t, self.admin, "POST", "/expenses", body, f"expense {cat}")
        expect("expense.amount", amount, res["amount"])
        expect("expense.type", "OTHER_INCOME" if income else "EXPENSE", res["type"])
        self.oracle.move_money(acc.id, amount if income else -amount)
        self.counters["expenses"] += 1

    async def ev_price_update(self, t: datetime) -> None:
        d = vn_date(t)
        for code in sorted(self.oracle.by_code):
            p = self.oracle.by_code[code]
            item = p.item
            margin = 1 - item.cost / item.sell
            cost = self.unit_cost(code, d)
            wanted = math.ceil(cost / (1 - margin) / 500) * 500
            if wanted > p.price:
                res, _ = await self.call(t, self.admin, "PATCH", f"/products/{p.id}", {"selling_price": wanted},
                                         f"price {code}")
                expect(f"{code}.selling_price", wanted, res["selling_price"])
                p.price = wanted
                self.counters["price_updates"] += 1

    # ------------------------------------------------------------------ purchasing (M3, M7)
    def next_delivery_gap(self, s: SupplierDef, d: date) -> int:
        for k in range(1, 8):
            if (d + timedelta(days=k)).weekday() in s.delivery_weekdays:
                return k
        return 7

    def order_lines(self, s: SupplierDef, d: date, initial: bool, scheduled: bool) -> list[tuple[Any, int]]:
        gap = self.next_delivery_gap(s, d) if scheduled or initial else 1
        lines = []
        for item in self.items:
            if item.supplier != s.key:
                continue
            if item.code in LOW_STOCK_END_CODES and d >= self.stop_reorder_from:
                continue
            p = self.oracle.by_code[item.code]
            perishable = 0 < item.shelf_days <= 45
            sellable = p.sellable(d)
            if initial:
                target = self.demand(item.code, d, 10 if not perishable else 4)
            elif scheduled:
                if sellable > max(self.demand(item.code, d, gap + 2), p.min_alert):
                    continue
                target = self.demand(item.code, d, gap + (2 if perishable else 8))
            else:  # emergency top-up between scheduled deliveries
                if sellable > self.demand(item.code, d, 1) or sellable > 0 and item.shelf_days:
                    continue
                target = self.demand(item.code, d, 3)
            need = max(target, p.min_alert * 2) - sellable
            need = max(need, 1)
            q = math.ceil(need / item.case) * item.case
            lines.append((p, q))
        return lines

    async def ev_delivery(self, t: datetime, s: SupplierDef, scheduled: bool) -> None:
        await self.delivery(t, s, initial=False, scheduled=scheduled)

    async def delivery(self, t: datetime, s: SupplierDef, initial: bool = False, scheduled: bool = True) -> None:
        d = vn_date(t)
        lines = self.order_lines(s, d, initial, scheduled)
        if not lines:
            return
        payload_lines = []
        for p, q in lines:
            line = {"product_id": p.id, "quantity": f"{q}.000", "unit_price": self.unit_cost(p.code, d)}
            if p.item.track_expiry:
                shelf = p.item.shelf_days
                line["batch_code"] = f"L{d:%y%m%d}{p.code}"
                line["expiry_date"] = (d + timedelta(days=shelf - self.rng.randint(0, max(1, shelf // 7)))).isoformat()
            payload_lines.append(line)
        await self.import_receipt(t, s, payload_lines, initial=initial)

    def choose_payment(self, s: SupplierDef, total: int, initial: bool) -> tuple[int, Optional[str]]:
        r = self.rng.random()
        if initial:
            wanted = total // 2 // 1000 * 1000
        elif r < 0.4:
            wanted = total
        elif r < 0.8:
            wanted = int(total * self.rng.uniform(0.3, 0.7)) // 1000 * 1000
        else:
            wanted = 0
        if wanted <= 0:
            return 0, None
        if s.pays_cash and self.cash.balance - CASH_RESERVE >= wanted:
            return wanted, self.cash.id
        if self.bank.balance >= wanted:
            return wanted, self.bank.id
        available = self.bank.balance // 1000 * 1000
        return (available, self.bank.id) if available >= 100_000 else (0, None)

    async def import_receipt(self, t: datetime, s: SupplierDef, lines: list[dict], initial: bool = False,
                             force_debt: bool = False, note: Optional[str] = None) -> dict:
        d = vn_date(t)
        total = sum(int(l["quantity"].split(".")[0]) * l["unit_price"] for l in lines)
        paid, account_id = (0, None) if force_debt else self.choose_payment(s, total, initial)
        debt = total - paid
        rid = self.new_id(t)
        body: dict[str, Any] = {"id": rid, "supplier_id": self.supplier_ids[s.key], "lines": lines,
                                "paid_amount": paid}
        if account_id:
            body["account_id"] = account_id
        if debt:
            body["due_date"] = (d + timedelta(days=self.rng.randint(15, 30))).isoformat()
        if note:
            body["note"] = note
        res, now = await self.call(t, self.admin, "POST", "/import-receipts", body, f"import {s.key}")
        expect("import.total_amount", total, res["total_amount"])
        expect("import.debt_amount", debt, res["debt_amount"])
        detail, _ = await self.call(now + timedelta(seconds=5), self.admin, "GET", f"/import-receipts/{rid}")
        applied = []
        for line, got in zip(lines, sorted(detail["lines"], key=lambda x: x["line_no"])):
            expect("import.line.product", line["product_id"], got["product_id"])
            applied.append({"product_id": line["product_id"], "quantity": qty(line["quantity"]),
                            "unit_price": line["unit_price"], "batch_id": got["batch_id"],
                            "batch_code": got["batch_code"],
                            "expiry": date.fromisoformat(line["expiry_date"]) if "expiry_date" in line else None})
        undo = self.oracle.apply_import(applied, paid, account_id)
        receipt = {"id": rid, "code": res["receipt_code"], "undo": undo, "paid": paid, "account_id": account_id,
                   "debt_id": res.get("supplier_debt_id")}
        if debt:
            due = date.fromisoformat(body["due_date"])
            self.oracle.add_debt(ODebt(res["supplier_debt_id"], s.key, rid, debt, due, debt))
            self.schedule_debt_payment(res["supplier_debt_id"], due)
        self.receipts.append(receipt)
        self.counters["imports"] += 1
        return receipt

    def schedule_debt_payment(self, debt_id: str, due: date) -> None:
        r = self.rng.random()
        if r < 0.80:
            day = due
        elif r < 0.95:
            day = due + timedelta(days=self.rng.randint(1, 20))
        else:
            day = due + timedelta(days=self.rng.randint(25, 45))
        self.push(vn_at(day, 10, 0) + timedelta(minutes=self.rng.randint(0, 50)), "pay debt",
                  self.ev_pay_debt, debt_id)

    async def ev_pay_debt(self, t: datetime, debt_id: str) -> None:
        debt = self.oracle.debts[debt_id]
        if debt.status not in ("UNPAID", "PARTIAL"):
            return
        amount = min(debt.remain, self.bank.balance // 1000 * 1000)
        if amount < min(debt.remain, 200_000):
            self.push(t + timedelta(days=3), "pay debt", self.ev_pay_debt, debt_id)
            return
        body = {"id": self.new_id(t), "amount": amount, "account_id": self.bank.id,
                "note": "Chuyển khoản trả nợ"}
        res, _ = await self.call(t, self.admin, "POST", f"/supplier-debts/{debt_id}/payments", body, "pay debt")
        self.oracle.pay_debt(debt_id, amount, self.bank.id)
        expect("debt.remain_amount", debt.remain, res["debt"]["remain_amount"])
        expect("debt.status", debt.status, res["debt"]["status"])
        self.counters["debt_payments"] += 1
        if debt.remain:
            self.push(t + timedelta(days=7), "pay debt", self.ev_pay_debt, debt_id)

    async def ev_wrong_import(self, t: datetime) -> None:
        """One mistyped receipt, cancelled minutes later before anything is sold (M3-R6)."""
        s = SUPPLIERS[4]
        d = vn_date(t)
        codes = [i.code for i in self.items if i.supplier == s.key][:2]
        lines = [{"product_id": self.oracle.by_code[c].id, "quantity": "120.000", "unit_price": self.unit_cost(c, d)}
                 for c in codes]
        receipt = await self.import_receipt(t, s, lines, force_debt=True, note="Nhập nhầm số lượng")
        res, _ = await self.call(t + timedelta(minutes=5), self.admin, "POST",
                                 f"/import-receipts/{receipt['id']}/cancel",
                                 {"reason": "Gõ nhầm số lượng, lập lại phiếu khác"}, "cancel import")
        expect("cancel.status", "CANCELLED", res["status"])
        self.oracle.undo_import(receipt["undo"], receipt["paid"], receipt["account_id"])
        self.oracle.cancel_debt(receipt["debt_id"])
        self.special["cancelled_receipt"] = receipt["code"]

    async def ev_short_dated_lot(self, t: datetime) -> None:
        """A cheap short-dated lot of yoghurt, so the end state has a batch that expires with stock left."""
        p = self.oracle.by_code["SU03"]
        d = vn_date(t)
        line = {"product_id": p.id, "quantity": "48.000", "unit_price": self.unit_cost("SU03", d) * 7 // 10 // 100 * 100,
                "batch_code": f"CD{d:%y%m%d}SU03", "expiry_date": (d + timedelta(days=4)).isoformat()}
        receipt = await self.import_receipt(t, SUPPLIERS[2], [line], note="Lô cận date giá tốt")
        self.special["short_dated_receipt"] = receipt["code"]

    # ------------------------------------------------------------------ selling (M4, M5)
    def tendered(self, amount: int) -> Optional[int]:
        r = self.rng.random()
        if r < 0.35:
            return None
        for step, prob in ((10_000, 0.45), (50_000, 0.7), (100_000, 0.85), (200_000, 0.95), (500_000, 1.0)):
            if r < prob or step == 500_000:
                return math.ceil(amount / step) * step
        return None

    async def maybe_customer(self, t: datetime, seller: str) -> Optional[str]:
        if self.rng.random() >= 0.25:
            return None
        if self.customers and (len(self.customers) >= self.p.customer_cap or self.rng.random() > 0.3):
            return self.rng.choice(self.customers)
        while True:
            phone = f"09{self.rng.randrange(10 ** 8):08d}"
            if phone not in self.phones:
                break
        self.phones.add(phone)
        name = f"{self.rng.choice(LAST_NAMES)} {self.rng.choice(MIDDLE_NAMES)} {self.rng.choice(FIRST_NAMES)}"
        tc = t - timedelta(seconds=40)
        res, _ = await self.call(tc, seller, "POST", "/customers",
                                 {"id": self.new_id(tc), "name": name, "phone": phone}, "create customer")
        self.customers.append(res["id"])
        self.counters["customers"] += 1
        return res["id"]

    async def ev_sale(self, t: datetime) -> None:
        d = vn_date(t)
        seller = self.seller_at(t)
        cart = []
        for item, wanted in self.basket_model.basket(d, self.rng):
            p = self.oracle.by_code[item.code]
            q = min(wanted, p.sellable(d))
            if q > 0:
                cart.append((p, q))
        if not cart:
            self.oracle.days[d].lost_baskets += 1
            return
        customer_id = await self.maybe_customer(t, seller)
        method = "VIETQR" if self.rng.random() < 0.38 else "CASH"
        total = sum(q * p.price for p, q in cart)
        discount = 0
        if seller == self.admin and self.rng.random() < 0.03 and total > 20_000:
            discount = total % 5000 or 1000  # "bớt tiền lẻ" for a regular customer
        amount = total - discount
        plan = self.oracle.plan_checkout(cart, discount, d)
        inv_id = self.new_id(t)
        pay = OPayment(self.new_id(t), method, self.cash.id if method == "CASH" else self.bank.id, amount)
        pay_body: dict[str, Any] = {"id": pay.id, "method": method, "account_id": pay.account_id, "amount": amount}
        if method == "CASH":
            tendered = self.tendered(amount)
            if tendered is not None:
                pay_body["tendered_amount"] = tendered
        body: dict[str, Any] = {
            "id": inv_id, "device_id": f"POS-{self.p.key}-01", "customer_id": customer_id,
            "items": [{"product_id": p.id, "quantity": f"{q}.000"} for p, q in cart], "payments": [pay_body],
        }
        if discount:
            body["manual_discount"] = {"amount": discount, "reason": "Bớt tiền lẻ cho khách quen"}
        res, now = await self.call(t, seller, "POST", "/pos/checkout", body, "checkout")
        self.oracle.check_checkout(plan, res, "COMPLETED" if method == "CASH" else "PENDING_PAYMENT")
        inv = self.oracle.apply_checkout(plan, res, seller, [pay], now, customer_id)
        self.counters["sales"] += 1
        if method == "CASH":
            self.maybe_schedule_return(inv, now)
            return
        self.counters["vietqr"] += 1
        r = self.rng.random()
        if r < 0.93:
            self.push(now + timedelta(seconds=self.rng.randint(60, 240)), "confirm", self.ev_confirm, inv.id, pay.id)
        elif r < 0.95:
            self.push(now + timedelta(seconds=self.rng.randint(60, 180)), "switch to cash", self.ev_switch_cash,
                      inv.id, pay.id)
        elif r < 0.97:
            self.push(now + timedelta(seconds=self.rng.randint(120, 300)), "cancel pending", self.ev_cancel_pending,
                      inv.id)
        # else: the customer walks away and the invoice expires (sweep)

    async def ev_confirm(self, t: datetime, inv_id: str, pay_id: str) -> None:
        inv = self.oracle.invoices[inv_id]
        res, now = await self.call(t, self.admin, "POST", f"/pos/invoices/{inv_id}/payments/{pay_id}/confirm", {},
                                   "confirm vietqr")
        self.oracle.confirm_payment(inv, pay_id, now)
        paid = next(p for p in res["payments"] if p["id"] == pay_id)
        self.bank_lines[vn_date(now)].append((now, paid["transfer_code"], paid["payment_amount"]))
        self.oracle.check_invoice(inv, res)
        self.maybe_schedule_return(inv, now)

    async def ev_switch_cash(self, t: datetime, inv_id: str, pay_id: str) -> None:
        inv = self.oracle.invoices[inv_id]
        res, _ = await self.call(t, inv.seller, "POST", f"/pos/invoices/{inv_id}/payments/{pay_id}/cancel", None,
                                 "cancel payment")
        self.oracle.cancel_payment(inv, pay_id)
        self.oracle.check_invoice(inv, res)
        t2 = t + timedelta(seconds=20)
        pay = OPayment(self.new_id(t2), "CASH", self.cash.id, inv.payment_amount)
        body = {"id": pay.id, "method": "CASH", "account_id": pay.account_id, "amount": pay.amount}
        res, now = await self.call(t2, inv.seller, "POST", f"/pos/invoices/{inv_id}/payments",
                                   body, "add cash payment")
        self.oracle.add_payment(inv, pay, now)
        self.oracle.check_invoice(inv, res)
        self.maybe_schedule_return(inv, now)

    async def ev_cancel_pending(self, t: datetime, inv_id: str) -> None:
        inv = self.oracle.invoices[inv_id]
        res, now = await self.call(t, inv.seller, "POST", f"/pos/invoices/{inv_id}/cancel-pending",
                                   {"reason": "Khách đổi ý, không mua nữa"}, "cancel pending")
        self.oracle.cancel_invoice(inv, now, expired=False)
        self.oracle.check_invoice(inv, res)

    # ------------------------------------------------------------------ returns (M8)
    def maybe_schedule_return(self, inv: OInvoice, now: datetime) -> None:
        if inv.status != "COMPLETED" or self.rng.random() >= 0.004:
            return
        day = vn_date(now) + timedelta(days=self.rng.randint(0, 7))
        while day in CLOSED_DAYS:
            day += timedelta(days=1)
        t = vn_at(day, 9, 0) + timedelta(minutes=self.rng.randint(0, 12 * 60))
        if t <= now:
            t = now + timedelta(minutes=self.rng.randint(30, 90))
        self.push(t, "return", self.ev_return, inv.id)

    async def ev_return(self, t: datetime, inv_id: str) -> None:
        inv = self.oracle.invoices[inv_id]
        candidates = [l for l in inv.lines if l.returned < l.qty]
        if inv.status != "COMPLETED" or not candidates:
            return
        d = vn_date(t)
        line = self.rng.choice(candidates)
        q = line.qty - line.returned if self.rng.random() < 0.5 else 1
        restock = self.rng.random() < 0.7
        plan = self.oracle.plan_return(inv, line, q, restock, d)
        paid_by = next(p.method for p in inv.payments if p.status == "CONFIRMED")
        if paid_by == "CASH" and self.cash.balance >= plan["refund"]:
            method, acc = "CASH", self.cash
        elif self.bank.balance >= plan["refund"]:
            method, acc = "BANK_TRANSFER", self.bank
        else:
            method, acc = "CASH", self.cash
        body = {"id": self.new_id(t), "invoice_id": inv.id, "refund_method": method, "account_id": acc.id,
                "reason": self.rng.choice(RETURN_REASONS),
                "lines": [{"invoice_detail_id": line.detail_id, "quantity": f"{q}.000", "restock": restock}]}
        res, now = await self.call(t, self.seller_at(t), "POST", "/returns", body, "return")
        expect("return.status", "COMPLETED", res["status"])
        expect("return.total_refund_amount", plan["refund"], res["total_refund_amount"])
        self.oracle.apply_return(inv, line, q, plan, acc.id, now)
        self.counters["returns"] += 1

    # ------------------------------------------------------------------ stock count (M8)
    async def ev_stock_count(self, t: datetime) -> None:
        d = vn_date(t)
        codes = sorted(self.oracle.by_code)
        chosen = set(self.rng.sample(codes, self.rng.randint(15, 20)))
        chosen |= {c for c, p in self.oracle.by_code.items()
                   if any(b.qty > 0 and b.expiry < d for b in p.batches.values())}
        entries = []  # (product, batch or None, system qty)
        for code in sorted(chosen):
            p = self.oracle.by_code[code]
            if p.item.track_expiry:
                for b in sorted(p.batches.values(), key=lambda b: b.code):
                    if b.qty > 0:
                        entries.append((p, b, b.qty))
            else:
                entries.append((p, None, p.stock))
        if not entries:
            return
        shrink = set(self.rng.sample(range(len(entries)), min(len(entries), self.rng.randint(3, 5))))
        lines, diffs = [], []
        for i, (p, b, system) in enumerate(entries):
            actual = system
            if b is not None and b.expiry < d:
                actual = 0  # expired goods thrown away during the count
            elif i in shrink and system > 0:
                actual = max(0, system - self.rng.randint(1, 2))
            line = {"product_id": p.id, "actual_quantity": f"{actual}.000"}
            if b is not None:
                line["batch_id"] = b.id
            lines.append(line)
            diffs.append((p.id, b.id if b else None, actual - system))
        creator = self.staff if d.weekday() != self.p.staff_day_off else self.admin
        adj_id = self.new_id(t)
        res, _ = await self.call(t, creator, "POST", "/stock-adjustments",
                                 {"id": adj_id, "adjustment_type": "COUNT", "reason": "Kiểm kê cuối tháng",
                                  "lines": lines}, "stock count")
        expect("count.status", "DRAFT", res["status"])
        res, _ = await self.call(t + timedelta(minutes=15), self.admin, "POST",
                                 f"/stock-adjustments/{adj_id}/approve", None, "approve count")
        expect("count.status", "APPROVED", res["status"])
        self.oracle.apply_count(diffs)
        self.counters["counts"] += 1

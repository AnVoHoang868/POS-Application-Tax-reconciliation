"""Independent expected state (spec section 4).

The oracle re-implements the business rules from the specification (BR-POS-04 discount allocation,
BR-PRD-06 moving average cost, BR-PRD-07 FEFO, M8-R2 cumulative refund) without importing the
services that implement them. Every API response is compared with the oracle; the first mismatch
stops the run.
"""
from __future__ import annotations

import uuid
from collections import defaultdict
from dataclasses import dataclass, field
from datetime import date, datetime
from decimal import ROUND_HALF_UP, Decimal
from typing import Optional

from tools.seedgen.catalog import ItemDef
from tools.seedgen.clock import vn_date


class OracleMismatch(AssertionError):
    pass


def round_half_up(value: Decimal) -> int:
    return int(value.quantize(Decimal("1"), rounding=ROUND_HALF_UP))


def allocate(total: int, weights: list[int], caps: Optional[list[int]] = None) -> list[int]:
    """Split `total` by weights; remainder goes to the largest weight first (first on ties), within caps."""
    if not weights:
        return []
    w = weights if sum(weights) > 0 else [1] * len(weights)
    s = sum(w)
    shares = [total * x // s for x in w]
    rest = total - sum(shares)
    for i in sorted(range(len(w)), key=lambda k: (-w[k], k)):
        if rest <= 0:
            break
        room = rest if caps is None else min(rest, caps[i] - shares[i])
        if room > 0:
            shares[i] += room
            rest -= room
    return shares


def qty(value) -> int:
    """API quantities are decimal strings with 3 places; the seed only uses whole units."""
    d = Decimal(str(value))
    if d != d.to_integral_value():
        raise OracleMismatch(f"unexpected fractional quantity {value}")
    return int(d)


def expect(label: str, expected, actual) -> None:
    if expected != actual:
        raise OracleMismatch(f"{label}: expected {expected!r}, got {actual!r}")


# ----------------------------------------------------------------------------------------- state
@dataclass
class OBatch:
    id: str
    code: str
    expiry: date
    qty: int = 0


@dataclass
class OProduct:
    id: str
    item: ItemDef
    price: int
    min_alert: int
    avg_cost: int = 0
    purchase_price: int = 0
    stock: int = 0
    batches: dict[str, OBatch] = field(default_factory=dict)

    @property
    def code(self) -> str:
        return self.item.code

    def sellable_batches(self, today: date) -> list[OBatch]:
        return sorted((b for b in self.batches.values() if b.expiry >= today and b.qty > 0),
                      key=lambda b: (b.expiry, b.code))

    def sellable(self, today: date) -> int:
        if not self.item.track_expiry:
            return self.stock
        return sum(b.qty for b in self.sellable_batches(today))


@dataclass
class OAccount:
    id: str
    kind: str  # CASH | BANK
    balance: int = 0


@dataclass
class ODebt:
    id: str
    supplier: str
    receipt_id: str
    total: int
    due: Optional[date]
    remain: int
    status: str = "UNPAID"


@dataclass
class OLine:
    detail_id: str
    product_id: str
    batch_id: Optional[str]
    qty: int
    amount: int
    discount: int
    returned: int = 0
    refunded: int = 0


@dataclass
class OPayment:
    id: str
    method: str
    account_id: str
    amount: int
    status: str = "PENDING"


@dataclass
class OInvoice:
    id: str
    code: str
    seller: str
    total: int
    discount: int
    payment_amount: int
    status: str
    created: datetime
    lines: list[OLine]
    payments: list[OPayment]
    expires_at: Optional[datetime] = None
    completed_at: Optional[datetime] = None
    customer_id: Optional[str] = None


@dataclass
class DayStats:
    invoices: int = 0
    revenue: int = 0  # Σ payment_amount of invoices completed this day (= Σ line amounts after discount)
    discount: int = 0
    refunds: int = 0
    returns: int = 0
    cash_in: int = 0
    bank_in: int = 0
    cancelled: int = 0
    expired: int = 0
    lost_baskets: int = 0


class Oracle:
    def __init__(self) -> None:
        self.products: dict[str, OProduct] = {}
        self.by_code: dict[str, OProduct] = {}
        self.accounts: dict[str, OAccount] = {}
        self.debts: dict[str, ODebt] = {}
        self.supplier_debt: dict[str, int] = defaultdict(int)
        self.invoices: dict[str, OInvoice] = {}
        self.pending: dict[str, OInvoice] = {}
        self.days: dict[date, DayStats] = defaultdict(DayStats)
        # (month "YYYY-MM", product code) -> [units, revenue] of completed invoices
        self.product_month: dict[tuple[str, str], list[int]] = defaultdict(lambda: [0, 0])
        self.return_count = 0

    # ------------------------------------------------------------------ setup
    def add_product(self, pid: str, item: ItemDef, price: int, min_alert: int) -> OProduct:
        p = OProduct(id=pid, item=item, price=price, min_alert=min_alert)
        self.products[pid] = p
        self.by_code[item.code] = p
        return p

    def add_account(self, aid: str, kind: str, balance: int = 0) -> OAccount:
        self.accounts[aid] = OAccount(aid, kind, balance)
        return self.accounts[aid]

    def account_of(self, kind: str) -> OAccount:
        return next(a for a in self.accounts.values() if a.kind == kind)

    def move_money(self, account_id: str, amount: int) -> None:
        acc = self.accounts[account_id]
        acc.balance += amount
        if acc.balance < 0:
            raise OracleMismatch(f"oracle would overdraw account {acc.kind}: {acc.balance}")

    # ------------------------------------------------------------------ imports (M3)
    def apply_import(self, lines: list[dict], paid: int, account_id: Optional[str]) -> list[tuple]:
        """lines: product_id, quantity, unit_price, batch_id, batch_code, expiry. Returns undo info."""
        undo = []
        for line in lines:
            p = self.products[line["product_id"]]
            q, price = line["quantity"], line["unit_price"]
            undo.append((p.id, line.get("batch_id"), q, p.avg_cost, p.purchase_price))
            if p.stock <= 0:
                new_cost = price
            else:
                new_cost = round_half_up((Decimal(p.stock) * p.avg_cost + Decimal(q) * price) / (p.stock + q))
            p.avg_cost = new_cost
            p.purchase_price = price
            p.stock += q
            if p.item.track_expiry:
                b = p.batches.get(line["batch_id"])
                if b is None:
                    b = p.batches[line["batch_id"]] = OBatch(line["batch_id"], line["batch_code"], line["expiry"])
                b.expiry = line["expiry"]
                b.qty += q
        if paid:
            self.move_money(account_id, -paid)
        return undo

    def undo_import(self, undo: list[tuple], paid: int, account_id: Optional[str]) -> None:
        for pid, batch_id, q, prev_cost, prev_price in reversed(undo):
            p = self.products[pid]
            p.stock -= q
            if batch_id:
                p.batches[batch_id].qty -= q
            p.avg_cost, p.purchase_price = prev_cost, prev_price
        if paid:
            self.move_money(account_id, paid)

    def add_debt(self, debt: ODebt) -> None:
        self.debts[debt.id] = debt
        self.supplier_debt[debt.supplier] += debt.remain

    def pay_debt(self, debt_id: str, amount: int, account_id: str) -> None:
        d = self.debts[debt_id]
        if amount > d.remain:
            raise OracleMismatch("oracle debt payment exceeds remain")
        d.remain -= amount
        d.status = "PAID" if d.remain == 0 else "PARTIAL"
        self.supplier_debt[d.supplier] -= amount
        self.move_money(account_id, -amount)

    def cancel_debt(self, debt_id: str) -> None:
        d = self.debts[debt_id]
        # The debt row keeps its remain_amount; CANCELLED debts are excluded from the supplier total (I5)
        self.supplier_debt[d.supplier] -= d.remain
        d.status = "CANCELLED"

    # ------------------------------------------------------------------ checkout (M5)
    def plan_checkout(self, cart: list[tuple[OProduct, int]], discount: int, today: date) -> dict:
        grosses = [q * p.price for p, q in cart]
        total = sum(grosses)
        discounts = allocate(discount, grosses, caps=grosses)
        rows = []
        for (p, q), gross, disc in zip(cart, grosses, discounts):
            amount = gross - disc
            if p.item.track_expiry:
                pieces, need = [], q
                for b in p.sellable_batches(today):
                    take = min(b.qty, need)
                    pieces.append((b.id, take))
                    need -= take
                    if need == 0:
                        break
                if need:
                    raise OracleMismatch(f"oracle planned an unsellable quantity of {p.code}")
            else:
                pieces = [(None, q)]
            weights = [pq for _, pq in pieces]
            for (bid, pq), a, dsc in zip(pieces, allocate(amount, weights), allocate(disc, weights)):
                rows.append({"product_id": p.id, "batch_id": bid, "quantity": pq, "amount": a, "discount": dsc})
        return {"total": total, "discount": discount, "payment_amount": total - discount, "rows": rows}

    def check_checkout(self, plan: dict, res: dict, expected_status: str) -> None:
        expect("invoice.total_amount", plan["total"], res["total_amount"])
        expect("invoice.discount_amount", plan["discount"], res["discount_amount"])
        expect("invoice.payment_amount", plan["payment_amount"], res["payment_amount"])
        expect("invoice.status", expected_status, res["status"])
        lines = sorted(res["lines"], key=lambda r: r["line_no"])
        expect("invoice.line_count", len(plan["rows"]), len(lines))
        for i, (row, line) in enumerate(zip(plan["rows"], lines)):
            got = {"product_id": line["product_id"], "batch_id": line["batch_id"], "quantity": qty(line["quantity"]),
                   "amount": line["amount"], "discount": line["discount_amount"]}
            expect(f"invoice.line[{i}]", row, got)

    def apply_checkout(self, plan: dict, res: dict, seller: str, payments: list[OPayment], now: datetime,
                       customer_id: Optional[str]) -> OInvoice:
        lines = []
        for row, line in zip(plan["rows"], sorted(res["lines"], key=lambda r: r["line_no"])):
            p = self.products[row["product_id"]]
            p.stock -= row["quantity"]
            if row["batch_id"]:
                p.batches[row["batch_id"]].qty -= row["quantity"]
            lines.append(OLine(line["id"], row["product_id"], row["batch_id"], row["quantity"],
                               row["amount"], row["discount"]))
        inv = OInvoice(id=res["id"], code=res["invoice_code"], seller=seller, total=plan["total"],
                       discount=plan["discount"], payment_amount=plan["payment_amount"], status="PENDING_PAYMENT",
                       created=now, lines=lines, payments=payments, customer_id=customer_id,
                       expires_at=_parse_dt(res.get("pending_expires_at")))
        self.invoices[inv.id] = inv
        for pay in payments:
            if pay.method == "CASH":
                self._confirm(inv, pay, now)
        if inv.status != "COMPLETED":
            self.pending[inv.id] = inv
        return inv

    def _confirm(self, inv: OInvoice, pay: OPayment, now: datetime) -> None:
        pay.status = "CONFIRMED"
        self.move_money(pay.account_id, pay.amount)
        day = self.days[vn_date(now)]
        if pay.method == "CASH":
            day.cash_in += pay.amount
        else:
            day.bank_in += pay.amount
        if sum(p.amount for p in inv.payments if p.status == "CONFIRMED") == inv.payment_amount:
            self._complete(inv, now)

    def _complete(self, inv: OInvoice, now: datetime) -> None:
        inv.status = "COMPLETED"
        inv.completed_at = now
        inv.expires_at = None
        self.pending.pop(inv.id, None)
        day = self.days[vn_date(now)]
        day.invoices += 1
        day.revenue += inv.payment_amount
        day.discount += inv.discount
        month = vn_date(now).strftime("%Y-%m")
        for line in inv.lines:
            stat = self.product_month[(month, self.products[line.product_id].code)]
            stat[0] += line.qty
            stat[1] += line.amount

    def confirm_payment(self, inv: OInvoice, payment_id: str, now: datetime) -> None:
        pay = next(p for p in inv.payments if p.id == payment_id)
        self._confirm(inv, pay, now)

    def cancel_payment(self, inv: OInvoice, payment_id: str) -> None:
        next(p for p in inv.payments if p.id == payment_id).status = "CANCELLED"

    def add_payment(self, inv: OInvoice, pay: OPayment, now: datetime) -> None:
        inv.payments.append(pay)
        if pay.method == "CASH":
            self._confirm(inv, pay, now)

    def cancel_invoice(self, inv: OInvoice, now: datetime, expired: bool) -> None:
        for line in inv.lines:
            p = self.products[line.product_id]
            p.stock += line.qty
            if line.batch_id:
                p.batches[line.batch_id].qty += line.qty
        for pay in inv.payments:
            if pay.status == "CONFIRMED":
                self.move_money(pay.account_id, -pay.amount)
                pay.status = "REFUNDED"
            elif pay.status == "PENDING":
                pay.status = "EXPIRED" if expired else "CANCELLED"
        inv.status = "CANCELLED"
        inv.expires_at = None
        self.pending.pop(inv.id, None)
        day = self.days[vn_date(now)]
        if expired:
            day.expired += 1
        else:
            day.cancelled += 1

    def check_invoice(self, inv: OInvoice, res: dict) -> None:
        expect(f"{inv.code}.status", inv.status, res["status"])
        expect(f"{inv.code}.paid_amount", 0 if inv.status == "CANCELLED" else sum(
            p.amount for p in inv.payments if p.status == "CONFIRMED"), res["paid_amount"])
        got = {p["id"]: p["status"] for p in res["payments"]}
        expect(f"{inv.code}.payments", {p.id: p.status for p in inv.payments}, got)

    # ------------------------------------------------------------------ returns (M8)
    def plan_return(self, inv: OInvoice, line: OLine, q: int, restock: bool, today: date) -> dict:
        target = round_half_up(Decimal(line.amount) * (line.returned + q) / line.qty)
        refund = max(0, min(target - line.refunded, line.amount - line.refunded))
        p = self.products[line.product_id]
        batch = p.batches.get(line.batch_id) if line.batch_id else None
        write_off = (not restock) or (batch is not None and batch.expiry < today)
        return {"refund": refund, "write_off": write_off}

    def apply_return(self, inv: OInvoice, line: OLine, q: int, plan: dict, account_id: str, now: datetime) -> None:
        line.returned += q
        line.refunded += plan["refund"]
        if not plan["write_off"]:
            p = self.products[line.product_id]
            p.stock += q
            if line.batch_id:
                p.batches[line.batch_id].qty += q
        if plan["refund"]:
            self.move_money(account_id, -plan["refund"])
        day = self.days[vn_date(now)]
        day.refunds += plan["refund"]
        day.returns += 1
        self.return_count += 1

    # ------------------------------------------------------------------ stock count (M8)
    def apply_count(self, diffs: list[tuple[str, Optional[str], int]]) -> None:
        for pid, bid, diff in diffs:
            p = self.products[pid]
            p.stock += diff
            if bid:
                p.batches[bid].qty += diff
            if p.stock < 0 or (bid and p.batches[bid].qty < 0):
                raise OracleMismatch(f"oracle stock count drives {p.code} negative")


def _parse_dt(value) -> Optional[datetime]:
    if value is None:
        return None
    return datetime.fromisoformat(str(value).replace("Z", "+00:00"))


def new_id_str(u: uuid.UUID) -> str:
    return str(u)

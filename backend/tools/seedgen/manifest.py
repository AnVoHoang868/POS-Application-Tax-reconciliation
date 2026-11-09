"""Manifest with expected answers (spec section 6) and its independent SQL verification."""
from __future__ import annotations

import hashlib
import json
from collections import defaultdict
from dataclasses import asdict
from datetime import date, datetime, timedelta

from sqlalchemy import text
from sqlalchemy.ext.asyncio import AsyncConnection

from tools.seedgen.catalog import SUPPLIERS
from tools.seedgen.clock import VN_TZ
from tools.seedgen.oracle import OracleMismatch

NEAR_EXPIRY_DAYS = 30  # store default near_expiry_days


def build_store_manifest(sim) -> dict:
    o = sim.oracle
    today = sim.t_end.astimezone(VN_TZ).date()
    days = {d.isoformat(): asdict(s) for d, s in sorted(o.days.items())}

    def rollup(key_fn) -> dict:
        out: dict[str, dict] = defaultdict(lambda: defaultdict(int))
        for d, s in o.days.items():
            bucket = out[key_fn(d)]
            for k, v in asdict(s).items():
                bucket[k] += v
        for bucket in out.values():
            bucket["net_revenue"] = bucket["revenue"] - bucket["refunds"]
        return {k: dict(v) for k, v in sorted(out.items())}

    months = rollup(lambda d: d.strftime("%Y-%m"))
    quarters = rollup(lambda d: f"{d.year}-Q{(d.month - 1) // 3 + 1}")
    years = rollup(lambda d: str(d.year))

    top: dict[str, dict] = {}
    by_month: dict[str, list] = defaultdict(list)
    for (month, code), (units, revenue) in o.product_month.items():
        by_month[month].append((code, units, revenue))
    for month, rows in sorted(by_month.items()):
        top[month] = {
            "by_units": [{"sku": f"{sim.p.key}-{c}", "units": u} for c, u, _ in
                         sorted(rows, key=lambda r: (-r[1], r[0]))[:10]],
            "by_revenue": [{"sku": f"{sim.p.key}-{c}", "revenue": r} for c, _, r in
                           sorted(rows, key=lambda r: (-r[2], r[0]))[:10]],
        }

    low_stock, near_expiry, expired = [], [], []
    for code in sorted(o.by_code):
        p = o.by_code[code]
        if p.stock <= p.min_alert:
            low_stock.append({"sku": f"{sim.p.key}-{code}", "stock": p.stock, "min_stock_alert": p.min_alert})
        for b in sorted(p.batches.values(), key=lambda b: b.code):
            if b.qty <= 0:
                continue
            if b.expiry < today:
                expired.append({"sku": f"{sim.p.key}-{code}", "batch_code": b.code, "expiry_date": b.expiry.isoformat(),
                                "quantity": b.qty})
            elif b.expiry <= today + timedelta(days=NEAR_EXPIRY_DAYS):
                near_expiry.append({"sku": f"{sim.p.key}-{code}", "batch_code": b.code,
                                    "expiry_date": b.expiry.isoformat(), "quantity": b.qty})
    receipt_code = {r["id"]: r["code"] for r in sim.receipts}
    supplier_name = {s.key: s.name for s in SUPPLIERS}
    debts = []
    for d in sorted(o.debts.values(), key=lambda d: receipt_code[d.receipt_id]):
        if d.status in ("UNPAID", "PARTIAL"):
            debts.append({"receipt_code": receipt_code[d.receipt_id], "supplier": supplier_name[d.supplier],
                          "remain": d.remain, "due_date": d.due.isoformat() if d.due else None,
                          "overdue": bool(d.due and d.due < today)})
    pending = sorted(inv.code for inv in o.pending.values())
    return {
        "store_name": sim.p.name,
        "login": {"admin": sim.p.admin_email, "staff": sim.p.staff_email, "password": sim.p.password},
        "start_day": sim.start_day.isoformat(),
        "counters": sim.counters,
        "special": sim.special,
        "days": days,
        "months": months,
        "quarters": quarters,
        "years": years,
        "top_products": top,
        "end_state": {
            "balances": {a.kind: a.balance for a in o.accounts.values()},
            "low_stock": low_stock,
            "near_expiry": near_expiry,
            "expired_with_stock": expired,
            "supplier_debts_open": debts,
            "supplier_debt_total": sum(d["remain"] for d in debts),
            "overdue_debt_count": sum(1 for d in debts if d["overdue"]),
            "pending_invoices": pending,
        },
    }


def content_hash(stores: dict) -> str:
    raw = json.dumps(stores, sort_keys=True, ensure_ascii=False, separators=(",", ":"), default=str)
    return hashlib.sha256(raw.encode("utf-8")).hexdigest()


async def verify_store(conn: AsyncConnection, store_id: str, m: dict) -> list[str]:
    """Recompute the daily numbers and balances from the database with plain SQL and compare."""
    tz = "Asia/Ho_Chi_Minh"
    errors: list[str] = []
    q = lambda sql: conn.execute(text(sql), {"s": store_id})  # noqa: E731
    db_days: dict[str, dict] = defaultdict(lambda: defaultdict(int))
    for r in (await q(f"SELECT (completed_at AT TIME ZONE '{tz}')::date d, count(*) n, sum(payment_amount) a, "
                      f"sum(discount_amount) disc FROM invoices WHERE store_id = :s AND status = 'COMPLETED' "
                      f"GROUP BY 1")).mappings():
        db_days[r["d"].isoformat()].update(invoices=r["n"], revenue=int(r["a"]), discount=int(r["disc"]))
    for r in (await q(f"SELECT (return_time AT TIME ZONE '{tz}')::date d, count(*) n, sum(total_refund_amount) a "
                      f"FROM return_orders WHERE store_id = :s AND status = 'COMPLETED' GROUP BY 1")).mappings():
        db_days[r["d"].isoformat()].update(returns=r["n"], refunds=int(r["a"]))
    for r in (await q(f"SELECT (t.occurred_at AT TIME ZONE '{tz}')::date d, a.account_type k, sum(t.signed_amount) a "
                      f"FROM account_transactions t JOIN accounts a ON a.id = t.account_id "
                      f"WHERE t.store_id = :s AND t.txn_type = 'PAYMENT_IN' GROUP BY 1, 2")).mappings():
        db_days[r["d"].isoformat()]["cash_in" if r["k"] == "CASH" else "bank_in"] = int(r["a"])
    for r in (await q(f"SELECT (cancelled_at AT TIME ZONE '{tz}')::date d, cancelled_by IS NULL expired, count(*) n "
                      f"FROM invoices WHERE store_id = :s AND status = 'CANCELLED' GROUP BY 1, 2")).mappings():
        db_days[r["d"].isoformat()]["expired" if r["expired"] else "cancelled"] = r["n"]
    keys = ("invoices", "revenue", "discount", "refunds", "returns", "cash_in", "bank_in", "cancelled", "expired")
    for day in sorted(set(db_days) | set(m["days"])):
        want = {k: m["days"].get(day, {}).get(k, 0) for k in keys}
        got = {k: db_days.get(day, {}).get(k, 0) for k in keys}
        if want != got:
            errors.append(f"day {day}: manifest={want} db={got}")
    balances = {r["k"]: int(r["b"]) for r in (await q(
        "SELECT account_type k, sum(current_balance) b FROM accounts WHERE store_id = :s GROUP BY 1")).mappings()}
    if balances != m["end_state"]["balances"]:
        errors.append(f"balances manifest={m['end_state']['balances']} db={balances}")
    debt = (await q("SELECT coalesce(sum(remain_amount), 0) FROM supplier_debts WHERE store_id = :s "
                    "AND status IN ('UNPAID', 'PARTIAL')")).scalar()
    if int(debt) != m["end_state"]["supplier_debt_total"]:
        errors.append(f"supplier debt manifest={m['end_state']['supplier_debt_total']} db={debt}")
    low = sorted(r[0] for r in (await q(
        "SELECT sku FROM products WHERE store_id = :s AND stock_quantity <= min_stock_alert")).all())
    if low != [x["sku"] for x in m["end_state"]["low_stock"]]:
        errors.append(f"low stock manifest={[x['sku'] for x in m['end_state']['low_stock']]} db={low}")
    pending = sorted(r[0] for r in (await q(
        "SELECT invoice_code FROM invoices WHERE store_id = :s AND status = 'PENDING_PAYMENT'")).all())
    if pending != m["end_state"]["pending_invoices"]:
        errors.append(f"pending manifest={m['end_state']['pending_invoices']} db={pending}")
    return errors


def raise_if(errors: list[str]) -> None:
    if errors:
        raise OracleMismatch("manifest verification failed:\n  " + "\n  ".join(errors[:30]))


def _json_default(value):
    if isinstance(value, (date, datetime)):
        return value.isoformat()
    return str(value)


def dump(path, data: dict) -> None:
    path.write_text(json.dumps(data, ensure_ascii=False, indent=1, sort_keys=True, default=_json_default),
                    encoding="utf-8")

"""Database invariants (spec section 5), read with plain SQL that does not reuse any service code."""
from __future__ import annotations

from datetime import datetime
from decimal import Decimal

from sqlalchemy import text
from sqlalchemy.ext.asyncio import AsyncConnection

from tools.seedgen.oracle import Oracle, OracleMismatch


async def _rows(conn: AsyncConnection, sql: str, **params):
    return (await conn.execute(text(sql), params)).mappings().all()


async def compare_with_oracle(conn: AsyncConnection, store_id: str, oracle: Oracle, label: str) -> None:
    """Light daily check: products, batches, accounts and supplier debts equal the oracle."""
    errors: list[str] = []
    for r in await _rows(conn, "SELECT id::text, stock_quantity, average_cost, purchase_price, selling_price "
                               "FROM products WHERE store_id = :s", s=store_id):
        p = oracle.products[r["id"]]
        got = (int(r["stock_quantity"]), r["average_cost"], r["purchase_price"], r["selling_price"])
        want = (p.stock, p.avg_cost, p.purchase_price, p.price)
        if got != want:
            errors.append(f"product {p.code} (stock, avg_cost, purchase_price, price) db={got} oracle={want}")
    for r in await _rows(conn, "SELECT id::text, product_id::text, quantity, expiry_date FROM inventory_batches "
                               "WHERE store_id = :s", s=store_id):
        b = oracle.products[r["product_id"]].batches.get(r["id"])
        if b is None or (int(r["quantity"]), r["expiry_date"]) != (b.qty, b.expiry):
            errors.append(f"batch {r['id']} db=({r['quantity']}, {r['expiry_date']}) "
                          f"oracle={(b.qty, b.expiry) if b else None}")
    for r in await _rows(conn, "SELECT id::text, current_balance FROM accounts WHERE store_id = :s", s=store_id):
        acc = oracle.accounts[r["id"]]
        if r["current_balance"] != acc.balance:
            errors.append(f"account {acc.kind} db={r['current_balance']} oracle={acc.balance}")
    for r in await _rows(conn, "SELECT id::text, remain_amount, status FROM supplier_debts WHERE store_id = :s",
                         s=store_id):
        d = oracle.debts[r["id"]]
        if (r["remain_amount"], r["status"]) != (d.remain, d.status):
            errors.append(f"debt {r['id']} db=({r['remain_amount']}, {r['status']}) oracle=({d.remain}, {d.status})")
    if errors:
        raise OracleMismatch(f"[{label}] database differs from oracle:\n  " + "\n  ".join(errors[:20]))


INVARIANTS: list[tuple[str, str]] = [
    ("I1 balance = Σ ledger", """
        SELECT a.id FROM accounts a
        LEFT JOIN (SELECT account_id, sum(signed_amount) s FROM account_transactions GROUP BY account_id) t
               ON t.account_id = a.id
        WHERE a.store_id = :s AND a.current_balance <> coalesce(t.s, 0)"""),
    ("I1 balance_after chain", """
        SELECT id FROM (
          SELECT id, balance_after, signed_amount,
                 lag(balance_after) OVER (PARTITION BY account_id ORDER BY occurred_at, created_at, id) prev
          FROM account_transactions WHERE store_id = :s) x
        WHERE balance_after - signed_amount <> coalesce(prev, 0)"""),
    ("I2 no negative balance", """
        SELECT t.id FROM account_transactions t JOIN accounts a ON a.id = t.account_id
        WHERE t.store_id = :s AND NOT a.allow_negative AND t.balance_after < 0"""),
    ("I3 stock = Σ movements", """
        SELECT p.id FROM products p
        LEFT JOIN (SELECT product_id, sum(quantity) q FROM stock_movements GROUP BY product_id) m
               ON m.product_id = p.id
        WHERE p.store_id = :s AND p.stock_quantity <> coalesce(m.q, 0)"""),
    ("I3 batch = Σ batch movements", """
        SELECT b.id FROM inventory_batches b
        LEFT JOIN (SELECT batch_id, sum(quantity) q FROM stock_movements WHERE batch_id IS NOT NULL
                   GROUP BY batch_id) m ON m.batch_id = b.id
        WHERE b.store_id = :s AND b.quantity <> coalesce(m.q, 0)"""),
    ("I3 no negative stock", """
        SELECT id FROM products WHERE store_id = :s AND stock_quantity < 0
        UNION ALL SELECT id FROM inventory_batches WHERE store_id = :s AND quantity < 0"""),
    ("I3 tracked stock = Σ batches", """
        SELECT p.id FROM products p
        LEFT JOIN (SELECT product_id, sum(quantity) q FROM inventory_batches GROUP BY product_id) b
               ON b.product_id = p.id
        WHERE p.store_id = :s AND p.track_expiry AND p.stock_quantity <> coalesce(b.q, 0)"""),
    ("I4 seq follows occurred_at", """
        SELECT id FROM (
          SELECT id, occurred_at, lag(occurred_at) OVER (PARTITION BY product_id ORDER BY seq) prev
          FROM stock_movements WHERE store_id = :s) x
        WHERE occurred_at < prev"""),
    ("I5 supplier debt = Σ remain", """
        SELECT s.id FROM suppliers s
        LEFT JOIN (SELECT supplier_id, sum(remain_amount) r FROM supplier_debts WHERE status <> 'CANCELLED'
                   GROUP BY supplier_id) d ON d.supplier_id = s.id
        WHERE s.store_id = :s AND s.current_debt <> coalesce(d.r, 0)"""),
    ("I5 debt remain = total - paid", """
        SELECT d.id FROM supplier_debts d
        LEFT JOIN (SELECT debt_id, sum(paid_amount) a FROM supplier_debt_payments GROUP BY debt_id) p
               ON p.debt_id = d.id
        WHERE d.store_id = :s AND d.status <> 'CANCELLED'
          AND (d.remain_amount <> d.total_amount - coalesce(p.a, 0) OR d.paid_amount <> coalesce(p.a, 0))"""),
    ("I6 completed invoice = Σ confirmed payments", """
        SELECT i.id FROM invoices i
        LEFT JOIN (SELECT invoice_id, sum(payment_amount) a FROM invoice_payments WHERE status = 'CONFIRMED'
                   GROUP BY invoice_id) p ON p.invoice_id = i.id
        WHERE i.store_id = :s AND i.status = 'COMPLETED' AND i.payment_amount <> coalesce(p.a, 0)"""),
    ("I6 invoice = Σ line amounts", """
        SELECT i.id FROM invoices i
        JOIN (SELECT invoice_id, sum(amount) a FROM invoice_details WHERE line_type <> 'COMBO_PARENT'
              GROUP BY invoice_id) d ON d.invoice_id = i.id
        WHERE i.store_id = :s AND i.payment_amount <> d.a"""),
    ("I6 one PAYMENT_IN per confirmed payment", """
        SELECT x.k FROM (
          SELECT 'confirmed' k, count(*) n FROM invoice_payments WHERE store_id = :s
                 AND status IN ('CONFIRMED', 'REFUNDED')
          UNION ALL
          SELECT 'payment_in', count(*) FROM account_transactions WHERE store_id = :s AND txn_type = 'PAYMENT_IN'
        ) x GROUP BY x.k HAVING false
        UNION ALL
        SELECT 'mismatch' WHERE (SELECT count(*) FROM invoice_payments WHERE store_id = :s
                                  AND status IN ('CONFIRMED', 'REFUNDED'))
                             <> (SELECT count(*) FROM account_transactions WHERE store_id = :s
                                  AND txn_type = 'PAYMENT_IN')"""),
    ("I7 returned_quantity = Σ completed return lines", """
        SELECT d.id FROM invoice_details d JOIN invoices i ON i.id = d.invoice_id
        LEFT JOIN (SELECT rd.invoice_detail_id, sum(rd.quantity) q FROM return_order_details rd
                   JOIN return_orders r ON r.id = rd.return_order_id AND r.status = 'COMPLETED'
                   GROUP BY rd.invoice_detail_id) x ON x.invoice_detail_id = d.id
        WHERE i.store_id = :s AND (d.returned_quantity > d.quantity
                                   OR d.returned_quantity <> coalesce(x.q, 0))"""),
    ("I8 no overdue pending invoice", """
        SELECT id FROM invoices WHERE store_id = :s AND status = 'PENDING_PAYMENT' AND pending_expires_at < :t_end"""),
    ("I9 lines reference own store", """
        SELECT d.id FROM invoice_details d JOIN invoices i ON i.id = d.invoice_id
        JOIN products p ON p.id = d.product_id WHERE i.store_id = :s AND p.store_id <> i.store_id
        UNION ALL
        SELECT ip.id FROM invoice_payments ip JOIN accounts a ON a.id = ip.account_id
        WHERE ip.store_id = :s AND a.store_id <> ip.store_id
        UNION ALL
        SELECT m.id FROM stock_movements m JOIN products p ON p.id = m.product_id
        WHERE m.store_id = :s AND p.store_id <> m.store_id"""),
    ("I10 nothing after T_end", """
        SELECT id FROM invoices WHERE store_id = :s AND created_time > :t_end
        UNION ALL SELECT id FROM stock_movements WHERE store_id = :s AND created_at > :t_end
        UNION ALL SELECT id FROM account_transactions WHERE store_id = :s AND created_at > :t_end"""),
    ("I10 UUIDv7 time = created_at", """
        SELECT id FROM (
          SELECT id, created_time AS created_at FROM invoices WHERE store_id = :s
          UNION ALL SELECT id, created_at FROM stock_movements WHERE store_id = :s
          UNION ALL SELECT id, created_at FROM account_transactions WHERE store_id = :s) x
        WHERE abs(('x' || substr(replace(id::text, '-', ''), 1, 12))::bit(48)::bigint
                  - (extract(epoch FROM created_at) * 1000)::bigint) > 1000"""),
]


async def check_invariants(conn: AsyncConnection, store_id: str, t_end: datetime) -> dict[str, int]:
    """Run every invariant; return {name: violation count}. Raise when any is violated."""
    result: dict[str, int] = {}
    for name, sql in INVARIANTS:
        rows = await _rows(conn, sql, s=store_id, t_end=t_end)
        result[name] = len(rows)
    bad = {k: v for k, v in result.items() if v}
    if bad:
        raise OracleMismatch(f"invariants violated: {bad}")
    return result


def as_int(value) -> int:
    return int(Decimal(str(value)))

"""source_transaction_id per BR-M10-04 (BR-REC-01): bank reference, else SHA-256, else reject the row.

1. the bank's own reference (MB "So but toan", VietinBank "Ma giao dich") when the row has one;
2. otherwise "H:" + SHA-256 over time (to the second), amount, direction, balance after, normalised description and the
   ordinal inside the group of identical rows of THIS file (two genuine identical transactions stay distinct);
3. no reference and no balance -> the row is rejected (NO_DEDUP_KEY, Q-M10-04): it could be mistaken for a duplicate.

A bank reference may not start with a prefix the system generates (`H:` or `MANUAL-`, R3-09): such a row is rejected
(SOURCE_ID_RESERVED), so a bank code can never equal a generated hash id. Both kinds of id still share ONE
duplicate check, so a clash between them is caught here and not only by the unique index.

Within one file a repeated reference with identical content counts as a duplicate row; with different content it is
rejected (SOURCE_ID_CONFLICT) rather than silently dropping a real transaction.

A row rejected here keeps its `money`, so it still feeds the balance chain and the period totals in `integrity`.
"""
from __future__ import annotations

import hashlib
import re

from app.modules.reconciliation.statement.issues import RowIssue
from app.modules.reconciliation.statement.normalize import NormalizedRow, NormalizedTxn
from app.modules.reconciliation.statement.profiles.base import fold
from app.modules.reconciliation.statement.values import is_reserved_source_code

HASH_PREFIX = "H:"


def _norm_desc(description: str) -> str:
    return re.sub(r"\s+", " ", fold(description))


def _fingerprint(txn: NormalizedTxn) -> tuple:
    return (txn.transaction_time.replace(microsecond=0), txn.amount, txn.transaction_type, txn.balance_after_txn)


def _hash_id(txn: NormalizedTxn, ordinal: int) -> str:
    payload = "|".join([
        txn.transaction_time.replace(microsecond=0).isoformat(), str(txn.amount), txn.transaction_type.value,
        "" if txn.balance_after_txn is None else str(txn.balance_after_txn), _norm_desc(txn.description),
        str(ordinal),
    ])
    return HASH_PREFIX + hashlib.sha256(payload.encode("utf-8")).hexdigest()


def assign_source_ids(rows: list[NormalizedRow]) -> None:
    """Fill `source_transaction_id` / `in_file_duplicate` on valid rows; invalid ones get an issue. In place."""
    seen_codes: dict[str, tuple] = {}      # every id given so far, bank references and generated hashes alike
    group_counts: dict[tuple, int] = {}
    for row in rows:
        txn = row.txn
        if txn is None:
            continue
        if txn.source_code:
            if is_reserved_source_code(txn.source_code):
                row.issues.append(RowIssue.SOURCE_ID_RESERVED)
                row.txn = None
                continue
            known = seen_codes.get(txn.source_code)
            fingerprint = _fingerprint(txn)
            if known is None:
                seen_codes[txn.source_code] = fingerprint
                row.source_transaction_id = txn.source_code
            elif known == fingerprint:
                row.source_transaction_id = txn.source_code
                row.in_file_duplicate = True
            else:
                row.issues.append(RowIssue.SOURCE_ID_CONFLICT)
                row.txn = None
            continue
        if txn.balance_after_txn is None:
            row.issues.append(RowIssue.NO_DEDUP_KEY)
            row.txn = None
            continue
        group = (_fingerprint(txn), _norm_desc(txn.description))
        ordinal = group_counts.get(group, 0)
        group_counts[group] = ordinal + 1
        generated = _hash_id(txn, ordinal)
        if generated in seen_codes:                 # cannot happen (the ordinal keeps identical rows apart): defensive
            row.issues.append(RowIssue.SOURCE_ID_CONFLICT)
            row.txn = None
            continue
        seen_codes[generated] = _fingerprint(txn)
        row.source_transaction_id = generated

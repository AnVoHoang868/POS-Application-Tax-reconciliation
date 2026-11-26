"""Content checks of the provider role (spec 8A.4, ND254 Dieu 10.4). Returns the list of faulty field names."""
from __future__ import annotations

import re
from datetime import datetime, timezone
from decimal import Decimal, InvalidOperation
from typing import Any

# ASCII digits only and the WHOLE text: `\d` and `$` would accept Arabic-Indic digits and a trailing newline.
TAX_CODE_RE = re.compile(r"[0-9]{10}(?:-[0-9]{3})?|[0-9]{12}")
MAX_AMOUNT = 2**63 - 1            # the SQLite column is a signed 64-bit integer
MAX_QUANTITY = Decimal(10) ** 15  # the POS stores quantity as numeric(18,3)


def parse_moment(value: Any) -> datetime | None:
    if not isinstance(value, str):
        return None
    try:
        moment = datetime.fromisoformat(value.replace("Z", "+00:00"))
    except ValueError:
        return None
    return moment if moment.tzinfo else moment.replace(tzinfo=timezone.utc)


def _text(value: Any) -> bool:
    return isinstance(value, str) and bool(value.strip())


def _int(value: Any) -> bool:
    """A JSON integer that fits 64 bits (a bigger one is invalid content, never a database error)."""
    return isinstance(value, int) and not isinstance(value, bool) and -MAX_AMOUNT <= value <= MAX_AMOUNT


def _positive_decimal(value: Any) -> bool:
    if isinstance(value, bool) or not isinstance(value, (int, float, str)):
        return False
    try:
        number = Decimal(str(value))
    except InvalidOperation:
        return False
    return number.is_finite() and 0 < number <= MAX_QUANTITY


def _line_problems(index: int, line: Any) -> list[str]:
    if not isinstance(line, dict):
        return [f"lines[{index}]"]
    checks = {"name": _text(line.get("name")), "quantity": _positive_decimal(line.get("quantity")),
              "unit_price": _int(line.get("unit_price")) and line["unit_price"] >= 0,
              "amount": _int(line.get("amount")) and line["amount"] >= 0}
    return [f"lines[{index}].{field}" for field, ok in checks.items() if not ok]


def validate_sale_content(body: Any) -> list[str]:
    """Mandatory content of a cash-register invoice: seller, lines, sale time, total equal to the line sum."""
    if not isinstance(body, dict):
        return ["body"]
    problems = [f for f in ("store_tax_code", "pos_invoice_id") if not _text(body.get(f))]
    if parse_moment(body.get("sold_at")) is None:
        problems.append("sold_at")
    seller = body.get("seller")
    if not isinstance(seller, dict):
        problems.append("seller")
    else:
        problems += [f"seller.{f}" for f in ("name", "address", "tax_code") if not _text(seller.get(f))]
        if _text(seller.get("tax_code")) and seller.get("tax_code") != body.get("store_tax_code"):
            problems.append("seller.tax_code")
    lines = body.get("lines")
    if not isinstance(lines, list) or not lines:
        problems.append("lines")
        lines = []
    for index, line in enumerate(lines, start=1):
        problems += _line_problems(index, line)
    total = body.get("total_amount")
    line_sum_ok = all(isinstance(ln, dict) and _int(ln.get("amount")) for ln in lines)
    if not _int(total) or total < 0 or (line_sum_ok and lines and total != sum(ln["amount"] for ln in lines)):
        problems.append("total_amount")
    return problems


def validate_adjustment_content(body: Any) -> list[str]:
    """Adjustment: tax code, reason and a negative total (decrease is written as a negative number)."""
    if not isinstance(body, dict):
        return ["body"]
    problems = [f for f in ("store_tax_code", "pos_invoice_id", "reason") if not _text(body.get(f))]
    total = body.get("total_amount")
    if not _int(total) or total >= 0:
        problems.append("total_amount")
    if parse_moment(body.get("sold_at")) is None:
        problems.append("sold_at")
    return problems

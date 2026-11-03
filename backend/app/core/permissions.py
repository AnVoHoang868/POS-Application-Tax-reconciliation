"""Permission flags (SYSTEM_SPECIFICATION 3.1). The server checks flags, never role names."""
from __future__ import annotations

from typing import Iterable

ALL_FLAGS = [
    "sale.create", "price.override", "discount.manual", "payment.confirm_manual",
    "return.create", "return.approve", "product.write", "customer.manage",
    "import.create", "debt.pay", "stock.count", "stock.adjust.approve",
    "cashbook.write", "account.manage", "reconciliation.manage", "report.view",
    "tax.manage", "ai.use", "user.manage",
]

_STAFF = {"sale.create", "return.create", "stock.count"}
_MANAGER = _STAFF | {
    "price.override", "discount.manual", "payment.confirm_manual", "return.approve",
    "product.write", "customer.manage", "import.create", "debt.pay",
    "stock.adjust.approve", "cashbook.write",
}
ROLE_DEFAULTS: dict[str, set[str]] = {
    "ADMIN": set(ALL_FLAGS),
    "MANAGER": _MANAGER,
    "STAFF": _STAFF,
}
# Flags that can never be delegated away from / to anyone but ADMIN.
ADMIN_ONLY = {"user.manage", "account.manage", "reconciliation.manage"}


def effective_permissions(role: str, overrides: dict | None) -> set[str]:
    """Role defaults + granted - revoked. ADMIN always keeps everything."""
    base = set(ROLE_DEFAULTS.get(role, set()))
    if role == "ADMIN":
        return base
    ov = overrides or {}
    base |= set(ov.get("grant", []))
    base -= set(ov.get("revoke", []))
    base -= ADMIN_ONLY
    return base


def validate_overrides(overrides: dict | None) -> dict:
    ov = overrides or {}
    out = {"grant": [], "revoke": []}
    for key in ("grant", "revoke"):
        for flag in ov.get(key, []) or []:
            if flag not in ALL_FLAGS:
                raise ValueError(f"Cờ quyền không tồn tại: {flag}")
            if flag in ADMIN_ONLY and key == "grant":
                raise ValueError(f"Không thể cấp cờ quyền chỉ dành cho ADMIN: {flag}")
            out[key].append(flag)
    return out


def has_all(perms: Iterable[str], *required: str) -> bool:
    p = set(perms)
    return all(r in p for r in required)


def can_view_balances(role: str, perms: Iterable[str]) -> bool:
    """
    Who may see account balances (ADR-M9-0001 D-08): `account.manage`, or a MANAGER holding `cashbook.write`.
    The ONLY place that checks a role name for balance visibility. A STAFF granted `cashbook.write` may
    record expenses and transfers but never sees a balance (P-6).
    """
    p = set(perms)
    return "account.manage" in p or (role == "MANAGER" and "cashbook.write" in p)


def can_manage_expense_categories(role: str, perms: Iterable[str]) -> bool:
    """
    Who may create / edit / deactivate expense categories (owner decision after SEC review of M9):
    ADMIN (account.manage) or a MANAGER holding cashbook.write. A STAFF granted cashbook.write may only
    read categories and post expenses. Same condition as can_view_balances, kept as its own name so the two
    rules can diverge later.
    """
    p = set(perms)
    return "account.manage" in p or (role == "MANAGER" and "cashbook.write" in p)

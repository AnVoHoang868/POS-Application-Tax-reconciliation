"""Vietnamese tax code (MST) normalisation and format check, shared by the store profile and the e-invoice slice.

Formats: 10 digits, 10 digits + "-" + 3 digits (branch), or 12 digits (personal identification number).
Only ASCII digits count (`str.isdigit` and the regex digit class also accept other scripts, which would slip past the provider).
"""
from __future__ import annotations

import re
import uuid
from enum import StrEnum
from typing import Optional

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError
from app.db.enum import EinvoiceRegistrationStatus
from app.db.models.einvoice import EinvoiceProviderConfig
from app.db.models.store import Store

TAX_CODE_RE = re.compile(r"[0-9]{10}(?:-[0-9]{3})?|[0-9]{12}")


def normalize_tax_code(value: Optional[str]) -> str:
    """Trimmed text; empty string when missing. Case and inner characters are untouched."""
    return (value or "").strip()


def is_valid_tax_code(value: Optional[str]) -> bool:
    return TAX_CODE_RE.fullmatch(normalize_tax_code(value)) is not None


class TaxCodeError(StrEnum):
    """Single source of the tax-code error codes shared by the store profile and the e-invoice slice."""
    TAX_CODE_LOCKED = "TAX_CODE_LOCKED"  # 409: the store has an ACCEPTED e-invoice registration under another code
    TAX_CODE_TAKEN = "TAX_CODE_TAKEN"    # 409: another store already registered this tax code


def is_registered(cfg: Optional[EinvoiceProviderConfig]) -> bool:
    """ACCEPTED with a registered tax code. ACCEPTED without one (legacy row the backfill could not fill) counts as
    not registered, so the store can register again."""
    return (cfg is not None and cfg.registration_status == EinvoiceRegistrationStatus.ACCEPTED
            and cfg.registered_tax_code is not None)


async def ensure_tax_code_unlocked(db: AsyncSession, store_id: uuid.UUID, new_value: Optional[str]) -> None:
    """A store with an ACCEPTED e-invoice registration cannot change its tax code: invoices already issued under the
    registered code would no longer match the store identity. Setting the same code again is allowed.
    Lock order store (FOR UPDATE) then config (FOR SHARE), same order as register_store (store FOR SHARE, config FOR
    UPDATE): a registration committing at the same time is waited for, and no deadlock is possible.
    Read-only on the e-invoice table (the slice owns its writes)."""
    await db.execute(select(Store.id).where(Store.id == store_id).with_for_update())
    cfg = (await db.execute(select(EinvoiceProviderConfig).where(EinvoiceProviderConfig.store_id == store_id)
                            .with_for_update(read=True).execution_options(populate_existing=True))).scalar_one_or_none()
    if not is_registered(cfg):
        return
    if normalize_tax_code(new_value) != cfg.registered_tax_code:
        raise AppError(TaxCodeError.TAX_CODE_LOCKED, "Cửa hàng đã đăng ký hóa đơn điện tử, không đổi được mã số thuế", 409)

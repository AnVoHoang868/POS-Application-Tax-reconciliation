"""Column configuration per bank account (SPEC M10 7.6.6, UC-M10-02; ADR-M10-0001 D-02).

Stored in `Store.settings.bank_import_mapping[<account_id>]` = `{profile, columns, date_formats, amount_mode,
thousand_separator, confirmed_at, confirmed_by}`. THIS module is the only writer of that key: `PUT` goes through the M1
function `store_settings.set_nested` (one atomic UPDATE), and `PUT /store/settings` no longer accepts the key.

Choice order when a statement is read (D-02), implemented by `statement.engine.extract`:
 1. the `mapping` sent with the request;
 2. the profile recognised by its signature (MB, VIETINBANK);
 3. the configuration saved here for the account (`load_saved_override`), only when no signature is recognised;
 4. otherwise `422 IMPORT_MAPPING_REQUIRED`.

`PUT` validates exactly like `mapping` of `POST imports` (`ImportMapping`: closed list of standard fields, label 1..100
characters, closed list of date formats, no unknown key) plus the size limit (8 KB of compact JSON) and, for GENERIC,
the columns the amount mode needs. `GET` returns only what was saved, or null: without a file no profile can be guessed.
"""
from __future__ import annotations

import json
import logging
import uuid
from typing import Any, Optional

from pydantic import BaseModel, ConfigDict, ValidationError
from sqlalchemy.exc import DBAPIError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import AppError, validation_error
from app.db.enum import AccountType
from app.db.models.user import User
from app.modules.accounts.service import AccountService
from app.modules.reconciliation import txn_guard
from app.modules.reconciliation.schemas import MAX_MAPPING_JSON_BYTES, ImportMapping, SavedMapping
from app.modules.reconciliation.statement.amount_modes import AMOUNT_MODES
from app.modules.reconciliation.statement.engine import MappingOverride
from app.modules.reconciliation.statement.errors import account_not_bank
from app.modules.reconciliation.statement.profiles.base import AmountMode, Field as StdField
from app.services import store_settings
from app.services.audit import audit
from app.services.ledger import VN_TZ, utcnow

logger = logging.getLogger("app.reconciliation.mapping")

SETTINGS_KEY = "bank_import_mapping"
GENERIC_CODE = "GENERIC"


class MappingPutRequest(BaseModel):
    """`PUT /reconciliation/import-mapping`: the account and the mapping object (same structure as `POST imports`)."""
    model_config = ConfigDict(extra="forbid")
    account_id: uuid.UUID
    mapping: dict[str, Any]


def check_size(payload: Any) -> None:
    """At most 8,192 bytes of compact UTF-8 JSON (the `POST imports` limit), else 400 on `mapping`."""
    size = len(json.dumps(payload, separators=(",", ":"), ensure_ascii=False).encode("utf-8"))
    if size > MAX_MAPPING_JSON_BYTES:
        raise validation_error("mapping", "Cấu hình cột quá lớn")


def validate(payload: dict[str, Any]) -> ImportMapping:
    """Size, then structure (`mapping.<part>` is named in the error), then the columns GENERIC needs."""
    check_size(payload)
    try:
        parsed = ImportMapping.model_validate(payload)
    except ValidationError as exc:
        loc = ".".join(str(p) for p in exc.errors()[0].get("loc", ()))
        raise validation_error(f"mapping.{loc}" if loc else "mapping", "Cấu hình cột không hợp lệ") from None
    if (parsed.profile or GENERIC_CODE) == GENERIC_CODE:
        mode = parsed.amount_mode or AmountMode.DEBIT_CREDIT_COLUMNS
        needed = [StdField.DATE, StdField.CONTENT, *AMOUNT_MODES[mode].header_fields]
        missing = [f.value for f in needed if f.value not in parsed.columns]
        if missing:
            raise validation_error("mapping.columns", "Thiếu cột bắt buộc: " + ", ".join(missing))
    return parsed


def _stored_form(parsed: ImportMapping, *, confirmed_at: str, confirmed_by: str) -> dict[str, Any]:
    return {
        "profile": parsed.profile or GENERIC_CODE,
        "columns": dict(parsed.columns) or None,
        "date_formats": parsed.date_formats,
        "amount_mode": parsed.amount_mode.value if parsed.amount_mode else None,
        "thousand_separator": parsed.thousand_separator,
        "confirmed_at": confirmed_at,
        "confirmed_by": confirmed_by,
    }


def _out(account_id: uuid.UUID, stored: dict[str, Any]) -> SavedMapping:
    return SavedMapping(account_id=account_id,
                        **{k: stored.get(k) for k in SavedMapping.model_fields if k != "account_id"})


def _entry_of(settings: dict, account_id: uuid.UUID) -> Optional[dict[str, Any]]:
    block = settings.get(SETTINGS_KEY)
    entry = block.get(str(account_id)) if isinstance(block, dict) else None
    return entry if isinstance(entry, dict) else None


async def get_saved(db: AsyncSession, user: User, account_id: uuid.UUID) -> Optional[SavedMapping]:
    """The saved configuration of the account or None. Another store's account: 404 (BR-SEC-02)."""
    account = await AccountService.get(db, user, account_id)
    if account.account_type != AccountType.BANK.value:
        return None
    entry = _entry_of(await store_settings.get(db, user.store_id), account_id)
    if entry is None:
        return None
    try:
        return _out(account_id, entry)
    except ValidationError:          # an old free-form value written before M10 owned the key: nothing usable
        return None


def _override_of(entry: dict[str, Any]) -> Optional[MappingOverride]:
    """Saved entry -> override. An entry that does not validate (an old free-form value) is ignored, never trusted."""
    body = {k: v for k, v in entry.items() if k not in ("confirmed_at", "confirmed_by") and v is not None}
    try:
        return ImportMapping.model_validate(body).to_override()
    except ValidationError:
        return None


async def load_saved_override(db: AsyncSession, store_id: uuid.UUID,
                              account_id: uuid.UUID) -> Optional[MappingOverride]:
    """Step 3 of the choice order: the account's saved configuration as an override, or None."""
    entry = _entry_of(await store_settings.get(db, store_id), account_id)
    if entry is None:
        return None
    override = _override_of(entry)
    if override is None:
        logger.warning("m10 saved mapping ignored (invalid) store=%s account=%s", store_id, account_id)
    return override


async def save(db: AsyncSession, user: User, body: MappingPutRequest) -> SavedMapping:
    """PUT: validate, check the account, one atomic `set_nested`, one OperationHistory row, commit."""
    parsed = validate(body.mapping)
    account = await AccountService.get(db, user, body.account_id)           # 404 for another store's account
    if account.account_type != AccountType.BANK.value:
        raise account_not_bank()
    now = utcnow()
    stored = _stored_form(parsed, confirmed_at=now.astimezone(VN_TZ).isoformat(), confirmed_by=str(user.id))
    try:
        await txn_guard.set_local_timeouts(db)
        await store_settings.set_nested(db, user.store_id, SETTINGS_KEY, str(account.id), stored)
        audit(db, store_id=user.store_id, user_id=user.id, module="RECONCILIATION", action="SAVE_IMPORT_MAPPING",
              entity="Store.settings", entity_id=account.id,
              summary=f"Lưu cấu hình cột sao kê ({stored['profile']})",
              after={"account_id": str(account.id), "profile": stored["profile"],
                     "columns": sorted(parsed.columns), "amount_mode": stored["amount_mode"]})
        await db.commit()
    except AppError:
        await db.rollback()
        raise
    except DBAPIError as exc:
        await db.rollback()
        mapped = txn_guard.map_db_error(exc)
        if mapped is not None:
            raise mapped from None
        raise
    except Exception:
        await db.rollback()
        raise
    return _out(account.id, stored)

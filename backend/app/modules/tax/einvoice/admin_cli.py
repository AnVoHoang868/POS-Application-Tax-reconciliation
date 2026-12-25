"""Platform-admin command line for e-invoicing (ADR-M11-0002 O-05, O-07, runbook). Not an API: no store owner can reach it.

    python -m app.modules.tax.einvoice.admin_cli rotate-keys [--batch 200]
    python -m app.modules.tax.einvoice.admin_cli list-unknown
    python -m app.modules.tax.einvoice.admin_cli clear-tax-code-mismatch --store-id UUID --operator "Ten" --reason "Ly do"
    python -m app.modules.tax.einvoice.admin_cli release-tax-code --store-id UUID --tax-code MST \
        --operator "Ten nguoi thuc hien" --reason "Ly do, it nhat 10 ky tu" [--delete-credentials] [--apply]

- `release-tax-code` is a dry run unless `--apply` is given. It frees the tax code (and the SePay account) of a store so
  another store can register it (spec 16 point 41b). Refused while the store still holds saved SePay keys (unless
  `--delete-credentials`, for an owner who cannot be reached: the keys are then deleted in the same transaction), a live outbox
  row (PENDING/SENDING/POLLING) or an UNKNOWN row: those must be settled first (runbook). Issued documents stay as history.
  It writes one `audit_logs` row (module TAX, action EINVOICE_TAX_CODE_RELEASE) with the operator and reason.
- `rotate-keys` re-encrypts stored SePay keys under the current EINVOICE_SECRET_KEY until none is left, one commit per
  batch, and writes one audit row. Run it again after a failure: it continues where it stopped.
- `list-unknown` is read only.
Output never shows keys, tokens or full tax codes (the last 4 digits only). Time is passed in, never read in the logic.
"""
from __future__ import annotations

import argparse
import asyncio
import sys
import uuid
from dataclasses import dataclass
from datetime import datetime, timezone
from typing import Optional

from sqlalchemy import func, select, text
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.db.models.einvoice import EinvoiceOutbox, EinvoiceProviderConfig
from app.db.models.store import Store
from app.modules.tax.einvoice import secrets as secret_store, taxcode_check
from app.modules.tax.einvoice.codes import LIVE_STATES
from app.services.audit import audit

RELEASE_ACTION = "EINVOICE_TAX_CODE_RELEASE"
ROTATE_ACTION = "EINVOICE_KEY_ROTATE"
MIN_REASON_LENGTH = 10
PENDING_REASON = "pending_reason"  # config_json hint kept by setup.py


class AdminError(Exception):
    """A refused command. `code` is stable (tests and scripts rely on it), `message` is for the operator (Vietnamese)."""

    """tạo lỗi của công cụ quản trị (mã lỗi và thông báo)"""
    def __init__(self, code: str, message: str):
        super().__init__(message)
        self.code, self.message = code, message


"""che mã số thuế trước khi in ra"""
def mask_tax_code(tax_code: Optional[str]) -> str:
    return "******" + tax_code[-4:] if tax_code and len(tax_code) > 4 else "****"


@dataclass(frozen=True)
class ReleasePlan:
    store_id: uuid.UUID
    tax_code_masked: str
    applied: bool
    released_provider_account: bool
    deleted_credentials: bool = False   # saved SePay keys that `--delete-credentials` removes (or would remove)


@dataclass(frozen=True)
class UnknownRow:
    outbox_id: uuid.UUID
    store_id: uuid.UUID
    einvoice_id: uuid.UUID
    operation: str
    tracking_code: Optional[str]
    unknown_since: Optional[datetime]
    age_hours: Optional[float]


# --- release-tax-code --------------------------------------------------------------------------------------------------

"""gỡ mã số thuế đã đăng ký của một cửa hàng để nơi khác đăng ký được"""
async def release_tax_code(
    session_factory: async_sessionmaker[AsyncSession], *, store_id: uuid.UUID, tax_code: str, operator: str, reason: str,
    apply: bool = False, delete_credentials: bool = False,
) -> ReleasePlan:
    """Free the registered tax code of `store_id`. `tax_code` must equal the stored one (typed confirmation).
    One transaction; lock order stores -> einvoice_provider_configs (ADR 10). Without `apply` nothing is written."""
    operator, reason, tax_code = (operator or "").strip(), (reason or "").strip(), (tax_code or "").strip()
    if not operator or len(operator) > 100:
        raise AdminError("OPERATOR_REQUIRED", "Cần --operator (tên người thực hiện, tối đa 100 ký tự)")
    if len(reason) < MIN_REASON_LENGTH:
        raise AdminError("REASON_REQUIRED", f"Cần --reason ghi rõ lý do (ít nhất {MIN_REASON_LENGTH} ký tự)")
    async with session_factory() as db:
        store = await db.get(Store, store_id, with_for_update={"read": True})
        cfg = await db.get(EinvoiceProviderConfig, store_id, with_for_update=True) if store is not None else None
        if store is None or cfg is None:
            raise AdminError("STORE_NOT_FOUND", "Không tìm thấy cấu hình hóa đơn điện tử của cửa hàng này")
        if not cfg.registered_tax_code:
            raise AdminError("NO_TAX_CODE", "Cửa hàng không giữ MST đăng ký nào để giải phóng")
        if cfg.registered_tax_code.strip() != tax_code:
            raise AdminError("TAX_CODE_MISMATCH", "--tax-code không khớp MST đang đăng ký của cửa hàng (không thay đổi gì)")
        has_secret = await secret_store.has_credentials(db, store_id)
        if has_secret and not delete_credentials:
            raise AdminError("CREDENTIALS_PRESENT",
                             "Cửa hàng còn khóa SePay đã lưu: chủ cửa hàng xóa khóa trước "
                             "(DELETE /tax/einvoices/registration/credentials), hoặc thêm --delete-credentials nếu không liên lạc được")
        live = await db.scalar(select(func.count()).select_from(EinvoiceOutbox).where(
            EinvoiceOutbox.store_id == store_id, EinvoiceOutbox.state.in_(LIVE_STATES)))
        if live:
            raise AdminError("LIVE_OUTBOX", f"Còn {live} dòng hàng đợi đang chạy (PENDING/SENDING/POLLING): chờ gửi xong hoặc xử lý trước")
        unknown = await db.scalar(select(func.count()).select_from(EinvoiceOutbox).where(
            EinvoiceOutbox.store_id == store_id, EinvoiceOutbox.state == "UNKNOWN"))
        if unknown:
            raise AdminError("UNKNOWN_OUTBOX", f"Còn {unknown} chứng từ UNKNOWN chưa chốt: xử lý theo runbook mục 3 trước")
        plan = ReleasePlan(store_id, mask_tax_code(cfg.registered_tax_code), apply, cfg.provider_account_id is not None,
                           has_secret)
        if not apply:
            await db.rollback()
            return plan
        before = {"registration_status": cfg.registration_status, "registered_tax_code": mask_tax_code(cfg.registered_tax_code),
                  "provider_account_id": cfg.provider_account_id, "suspended_reason": cfg.suspended_reason}
        cfg.registration_status = "NONE"
        cfg.registered_at = cfg.registered_tax_code = cfg.registration_ref = cfg.issuing_since = None
        cfg.provider_account_id = cfg.template_code = cfg.invoice_series = cfg.seller_store_xid = None
        cfg.suspended_reason = cfg.suspended_at = None
        cfg.config_json = {k: v for k, v in (cfg.config_json or {}).items() if k not in (PENDING_REASON, taxcode_check.CHECK_KEY)}
        if has_secret:
            await secret_store.delete_credentials(db, store_id)
            before["credentials_saved"] = True
        audit(db, store_id=store_id, user_id=None, module="TAX", action=RELEASE_ACTION,
              entity="einvoice_provider_configs", entity_id=store_id,
              summary=(f"Giải phóng MST {plan.tax_code_masked}{' và xóa khóa SePay' if has_secret else ''}. "
                       f"Người thực hiện: {operator}. Lý do: {reason}")[:500],
              before=before, after={"registration_status": "NONE", "registered_tax_code": None, "provider_account_id": None})
        await db.commit()
        return plan


# --- clear-tax-code-mismatch -------------------------------------------------------------------------------------------

"""mở treo cửa hàng do lệch mã số thuế, sau khi người quản trị đã xác nhận"""
async def clear_tax_code_mismatch(
    session_factory: async_sessionmaker[AsyncSession], *, store_id: uuid.UUID, operator: str, reason: str,
) -> bool:
    """Lift a `TAX_CODE_MISMATCH` suspension after a person confirmed the account is right (or fixed it). The MST check
    state is reset, so the NEXT issued invoice is checked again (and suspends again when it still differs). True when the
    store was suspended for this reason. Audited with the operator and reason."""
    operator, reason = (operator or "").strip(), (reason or "").strip()
    if not operator or len(operator) > 100:
        raise AdminError("OPERATOR_REQUIRED", "Cần --operator (tên người thực hiện, tối đa 100 ký tự)")
    if len(reason) < MIN_REASON_LENGTH:
        raise AdminError("REASON_REQUIRED", f"Cần --reason ghi rõ lý do (ít nhất {MIN_REASON_LENGTH} ký tự)")
    async with session_factory() as db:
        cfg = await db.get(EinvoiceProviderConfig, store_id, with_for_update=True)
        if cfg is None:
            raise AdminError("STORE_NOT_FOUND", "Không tìm thấy cấu hình hóa đơn điện tử của cửa hàng này")
        if cfg.suspended_reason != taxcode_check.MISMATCH_REASON:
            await db.rollback()
            return False
        cfg.suspended_reason = cfg.suspended_at = None
        cfg.config_json = taxcode_check.reset_state(cfg.config_json)
        audit(db, store_id=store_id, user_id=None, module="TAX", action="EINVOICE_TAX_CODE_MISMATCH_CLEAR",
              entity="einvoice_provider_configs", entity_id=store_id,
              summary=f"Mở lại sau TAX_CODE_MISMATCH. Người thực hiện: {operator}. Lý do: {reason}"[:500],
              before={"suspended_reason": taxcode_check.MISMATCH_REASON}, after={"suspended_reason": None})
        await db.commit()
        return True


# --- rotate-keys -------------------------------------------------------------------------------------------------------

"""mã hóa lại toàn bộ khóa SePay bằng khóa chủ hiện tại"""
async def rotate_keys(
    session_factory: async_sessionmaker[AsyncSession], *, batch: int = 200, max_rounds: int = 1000,
    keyring: Optional[secret_store.Keyring] = None,
) -> int:
    """Re-encrypt every credential not under the current key id; returns how many changed. Commits per batch."""
    ring = keyring or secret_store.keyring_from_settings()
    total = 0
    for _ in range(max_rounds):
        async with session_factory() as db:
            changed = await secret_store.rotate_all(db, ring, limit=batch)
            if changed == 0:
                await db.rollback()
                break
            await db.commit()
        total += changed
    else:
        raise AdminError("ROTATE_NOT_FINISHED", f"Đã xoay {total} bản ghi nhưng chưa hết sau {max_rounds} vòng: chạy lại")
    if total:
        async with session_factory() as db:
            audit(db, store_id=None, user_id=None, module="TAX", action=ROTATE_ACTION, entity="einvoice_provider_secrets",
                  summary=f"Xoay khóa mã hóa: {total} bản ghi sang khóa '{ring.current_id}'", after={"rotated": total, "key_id": ring.current_id})
            await db.commit()
    return total


# --- list-unknown ------------------------------------------------------------------------------------------------------

"""liệt kê các dòng hàng đợi UNKNOWN để hỏi SePay hỗ trợ"""
async def list_unknown(session_factory: async_sessionmaker[AsyncSession], now: datetime, limit: int = 200) -> list[UnknownRow]:
    """UNKNOWN outbox rows, oldest first. `outbox_id` is the `reference_code` to quote to SePay support."""
    async with session_factory() as db:
        await db.execute(text("SET TRANSACTION READ ONLY"))
        rows = (await db.scalars(select(EinvoiceOutbox).where(EinvoiceOutbox.state == "UNKNOWN")
                                 .order_by(EinvoiceOutbox.updated_at).limit(limit))).all()
        result = [UnknownRow(r.id, r.store_id, r.einvoice_id, r.operation, r.tracking_code, r.unknown_since,
                             round((now - r.unknown_since).total_seconds() / 3600, 1) if r.unknown_since else None)
                  for r in rows]
        await db.rollback()
    return result


# --- command line ------------------------------------------------------------------------------------------------------

"""khai báo các lệnh và tham số dòng lệnh"""
def _parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(prog="admin_cli", description="Lệnh quản trị nền tảng cho hóa đơn điện tử (có audit)")
    sub = parser.add_subparsers(dest="command", required=True)
    rotate = sub.add_parser("rotate-keys", help="mã hóa lại khóa SePay đã lưu bằng EINVOICE_SECRET_KEY hiện tại")
    rotate.add_argument("--batch", type=int, default=200)
    sub.add_parser("list-unknown", help="liệt kê chứng từ UNKNOWN (chỉ đọc)")
    clear = sub.add_parser("clear-tax-code-mismatch", help="mở lại cửa hàng bị tạm ngưng TAX_CODE_MISMATCH (kiểm tra lại ở hóa đơn sau)")
    clear.add_argument("--store-id", required=True, type=uuid.UUID)
    clear.add_argument("--operator", required=True)
    clear.add_argument("--reason", required=True)
    release = sub.add_parser("release-tax-code", help="giải phóng MST của một cửa hàng (mặc định chạy thử, không ghi)")
    release.add_argument("--store-id", required=True, type=uuid.UUID)
    release.add_argument("--tax-code", required=True)
    release.add_argument("--operator", required=True)
    release.add_argument("--reason", required=True)
    release.add_argument("--delete-credentials", action="store_true",
                         help="xóa luôn khóa SePay đã lưu (chỉ khi không liên lạc được chủ cửa hàng)")
    release.add_argument("--apply", action="store_true", help="thực hiện thật (không có cờ này chỉ in kế hoạch)")
    return parser


"""chạy lệnh quản trị đã chọn"""
async def _run(args: argparse.Namespace) -> int:
    from sqlalchemy.ext.asyncio import create_async_engine
    from sqlalchemy.pool import NullPool

    from app.core.config import settings

    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    factory = async_sessionmaker(bind=engine, class_=AsyncSession, expire_on_commit=False)
    try:
        if args.command == "rotate-keys":
            try:
                done = await rotate_keys(factory, batch=args.batch)
            except secret_store.SecretConfigError as exc:
                raise AdminError("KEY_CONFIG", str(exc)) from None
            except secret_store.SecretError as exc:
                raise AdminError("KEY_UNUSABLE", f"{exc}. Đặt khóa cũ vào EINVOICE_SECRET_KEYS_OLD rồi chạy lại") from None
            print(f"Đã xoay {done} bản ghi. {'Chạy lại cho tới khi còn 0 bản ghi cần xoay.' if done else 'Không còn bản ghi nào dùng khóa cũ: có thể gỡ khóa cũ.'}")
        elif args.command == "clear-tax-code-mismatch":
            cleared = await clear_tax_code_mismatch(factory, store_id=args.store_id, operator=args.operator, reason=args.reason)
            print("Đã mở lại cửa hàng; hóa đơn kế tiếp sẽ được kiểm tra mã số thuế lại." if cleared
                  else "Cửa hàng không bị tạm ngưng vì TAX_CODE_MISMATCH: không đổi gì.")
        elif args.command == "list-unknown":
            rows = await list_unknown(factory, datetime.now(timezone.utc))
            print(f"{len(rows)} chứng từ UNKNOWN")
            for r in rows:
                print(f"reference_code={r.outbox_id} store={r.store_id} einvoice={r.einvoice_id} op={r.operation} "
                      f"tracking={r.tracking_code or '-'} tuổi={r.age_hours if r.age_hours is not None else '-'}h")
        else:
            plan = await release_tax_code(factory, store_id=args.store_id, tax_code=args.tax_code, operator=args.operator,
                                          reason=args.reason, apply=args.apply, delete_credentials=args.delete_credentials)
            verb = "ĐÃ giải phóng" if plan.applied else "[CHẠY THỬ] sẽ giải phóng"
            extra = (" và tài khoản SePay đã chọn" if plan.released_provider_account else "") + (
                " và xóa khóa SePay đã lưu" if plan.deleted_credentials else "")
            print(f"{verb} MST {plan.tax_code_masked}{extra} của cửa hàng {plan.store_id}."
                  + ("" if plan.applied else " Thêm --apply để thực hiện."))
    finally:
        await engine.dispose()
    return 0


"""điểm vào của công cụ dòng lệnh"""
def main(argv: Optional[list[str]] = None) -> int:
    args = _parser().parse_args(argv)
    try:
        return asyncio.run(_run(args))
    except AdminError as exc:
        print(f"LỖI [{exc.code}]: {exc.message}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())

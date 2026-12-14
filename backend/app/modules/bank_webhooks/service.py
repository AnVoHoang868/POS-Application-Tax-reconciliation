"""Webhook biến động số dư từ nhà cung cấp (SePay) làm nguồn dữ liệu thứ ba của M10 (BR-REC-01, BR-REC-07).

- Mỗi cửa hàng có một cấu hình cho mỗi nhà cung cấp: `store_key` trong URL chỉ để định tuyến; bí mật dùng chung
  là thứ xác thực, chỉ lưu băm SHA-256 và so sánh thời gian cố định.
- Cửa hàng lấy từ `store_key`, tài khoản lấy từ số tài khoản nhận trong payload và phải thuộc đúng cửa hàng đó.
- Chống phát lại bằng tính lũy đẳng: cùng (tài khoản, mã giao dịch nguồn) chỉ ghi một lần. Mã nguồn ưu tiên mã
  tham chiếu ngân hàng (`R:<ref>`, giống nhập sao kê) để sao kê nhập sau không tạo dòng trùng.
- Khớp và ghi sổ dùng lại nguyên luồng của nhập sao kê (`ReconciliationService.record_provider_line`).
- Dòng cần xử lý (không khớp, thiếu, thừa) gửi thông báo `BANK_TRANSFER_REVIEW` cho người có `reconciliation.manage`.
- Cấu hình (bật, đổi khóa, tắt) là thao tác vận hành của đội triển khai khi kết nối SePay cho cửa hàng, không phải
  chức năng của chủ hộ; ứng dụng không có màn cho nó.
"""
from __future__ import annotations

import hashlib
import hmac
import logging
import secrets
import uuid
from datetime import datetime, timezone
from typing import Optional

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import settings
from app.core.errors import AppError, not_found, validation_error
from app.core.ids import new_uuid7
from app.db.enum import AccountStatus, AccountType, BankDataSource, BankTxnType, ProcessingStatus, WebhookProvider
from app.db.models.account import Account
from app.db.models.bank import BankWebhook
from app.db.models.user import User
from app.modules.bank_webhooks.schemas import SePayWebhookPayload, WebhookConfig, WebhookSecret
from app.modules.reconciliation.controller import RECONCILIATION_FEATURE
from app.modules.notifications.service import notify
from app.modules.reconciliation.service import AUDIT_MODULE, ReconciliationService
from app.services.audit import audit
from app.services.entitlements import ensure_feature
from app.services.ledger import VN_TZ, utcnow

logger = logging.getLogger(__name__)

SEPAY_AUTH_SCHEME = "apikey"  # SePay "API Key" auth: `Authorization: Apikey <secret>`
SEPAY_TIME_FORMAT = "%Y-%m-%d %H:%M:%S"
SECRET_BYTES = 32
STORE_KEY_BYTES = 18
SECRET_HINT_LENGTH = 4
_NO_MATCH_HASH = "0" * 64  # compared when the store key is unknown, so both failures cost the same


def _hash(secret: str) -> str:
    return hashlib.sha256(secret.encode()).hexdigest()


def _url_path(provider: WebhookProvider, store_key: str) -> str:
    return f"{settings.API_V1_STR}/webhooks/bank/{provider.value.lower()}/{store_key}"


def _config(hook: BankWebhook) -> dict:
    provider = WebhookProvider(hook.provider)
    return {
        "provider": hook.provider, "url_path": _url_path(provider, hook.store_key),
        "auth_header": "Authorization: Apikey <khóa bí mật>", "secret_hint": hook.secret_hint,
        "created_at": hook.created_at, "secret_rotated_at": hook.secret_rotated_at,
        "last_received_at": hook.last_received_at,
    }


def _presented_secret(authorization: Optional[str]) -> str:
    scheme, _, value = (authorization or "").strip().partition(" ")
    return value.strip() if scheme.lower() == SEPAY_AUTH_SCHEME else ""


def _sepay_time(value: str) -> datetime:
    try:
        return datetime.strptime(value.strip(), SEPAY_TIME_FORMAT).replace(tzinfo=VN_TZ).astimezone(timezone.utc)
    except ValueError:
        raise validation_error("transactionDate", "Thời gian giao dịch phải có dạng YYYY-MM-DD HH:mm:ss.")


def sepay_source_id(payload: SePayWebhookPayload) -> str:
    """Bank reference when SePay has one (same id a statement import gives the line), else SePay's own id."""
    reference = (payload.referenceCode or "").strip()[:200]
    return f"R:{reference}" if reference else f"SEPAY:{payload.id}"


class BankWebhookService:
    # ------------------------------------------------------------------ nhận webhook (không có người dùng)
    @staticmethod
    async def _authenticate(db: AsyncSession, provider: WebhookProvider, store_key: str,
                            authorization: Optional[str]) -> BankWebhook:
        hook = (await db.execute(select(BankWebhook).where(
            BankWebhook.store_key == store_key, BankWebhook.provider == provider.value))).scalar_one_or_none()
        presented = _presented_secret(authorization)
        expected = hook.secret_hash if hook is not None else _NO_MATCH_HASH
        if not hmac.compare_digest(_hash(presented), expected) or hook is None or not presented:
            raise AppError("AUTH_TOKEN_INVALID", "Xác thực webhook không hợp lệ.", 401)
        return hook

    @staticmethod
    async def receive_sepay(db: AsyncSession, store_key: str, authorization: Optional[str],
                            payload: SePayWebhookPayload) -> None:
        hook = await BankWebhookService._authenticate(db, WebhookProvider.SEPAY, store_key, authorization)
        store_id = hook.store_id
        # Same plan gate as statement import: without BANK_RECONCILIATION nothing is recorded (fail-closed, 403)
        await ensure_feature(db, store_id, RECONCILIATION_FEATURE)
        number = payload.accountNumber.strip()
        account_id = await db.scalar(select(Account.id).where(
            Account.store_id == store_id, Account.account_type == AccountType.BANK.value,
            Account.status != AccountStatus.CLOSED.value, Account.account_number == number))
        if account_id is None:
            # only the last digits are echoed: the provider keeps failed responses in its delivery log
            raise AppError("NOT_FOUND", "Số tài khoản nhận không thuộc tài khoản ngân hàng nào của cửa hàng.", 404,
                           {"account_number_last4": number[-4:]})

        txn_type = BankTxnType.CREDIT if payload.transferType == "in" else BankTxnType.DEBIT
        txn, rec, created = await ReconciliationService.record_provider_line(
            db, store_id=store_id, account_id=account_id, source_transaction_id=sepay_source_id(payload),
            transaction_time=_sepay_time(payload.transactionDate), amount=payload.transferAmount,
            transaction_type=txn_type, description=payload.content or payload.description,
            balance=payload.accumulated or None, data_source=BankDataSource.WEBHOOK,
            raw_payload={"provider": WebhookProvider.SEPAY.value, "payload": payload.model_dump(mode="json")})
        hook.last_received_at = utcnow()
        if created:
            result = rec.result if rec is not None else "-"
            audit(db, store_id=store_id, user_id=None, module=AUDIT_MODULE, action="WEBHOOK",
                  entity="BankTransaction", entity_id=txn.id,
                  summary=f"Webhook SePay {txn.transaction_type} {txn.amount:,}: {result}")
            if rec is not None and rec.processing_status == ProcessingStatus.UNHANDLED.value:
                # Nobody watches a webhook arrive: tell whoever reconciles, same event as a statement import
                await notify(db, store_id=store_id, event_type="BANK_TRANSFER_REVIEW", entity_type="bank_transaction",
                             entity_id=txn.id, permission="reconciliation.manage", data={"count": 1})
        await db.commit()
        logger.info("sepay webhook store=%s sepay_id=%s created=%s result=%s", store_id, payload.id, created,
                    rec.result if rec is not None else None)

    # ------------------------------------------------------------------ chủ cửa hàng cấu hình
    @staticmethod
    async def _hook_of(db: AsyncSession, store_id: uuid.UUID, provider: WebhookProvider,
                       *, for_update: bool = False) -> Optional[BankWebhook]:
        query = select(BankWebhook).where(BankWebhook.store_id == store_id, BankWebhook.provider == provider.value)
        if for_update:
            query = query.with_for_update()
        return (await db.execute(query)).scalar_one_or_none()

    @staticmethod
    async def get_config(db: AsyncSession, user: User, provider: WebhookProvider) -> Optional[WebhookConfig]:
        hook = await BankWebhookService._hook_of(db, user.store_id, provider)
        return WebhookConfig(**_config(hook)) if hook is not None else None

    @staticmethod
    async def issue_secret(db: AsyncSession, user: User, provider: WebhookProvider) -> WebhookSecret:
        """Create the store's webhook, or rotate its secret (the URL stays). The secret is shown only here."""
        secret = secrets.token_urlsafe(SECRET_BYTES)
        now = utcnow()
        hook = await BankWebhookService._hook_of(db, user.store_id, provider, for_update=True)
        action = "UPDATE"
        if hook is None:
            action = "CREATE"
            hook = BankWebhook(id=new_uuid7(), store_id=user.store_id, provider=provider.value,
                               store_key=secrets.token_urlsafe(STORE_KEY_BYTES), created_by=user.id, created_at=now)
            db.add(hook)
        hook.secret_hash, hook.secret_hint, hook.secret_rotated_at = _hash(secret), secret[-SECRET_HINT_LENGTH:], now
        await db.flush()
        audit(db, store_id=user.store_id, user_id=user.id, module=AUDIT_MODULE, action=action, entity="BankWebhook",
              entity_id=hook.id, summary=("Bật" if action == "CREATE" else "Đổi khóa") + f" webhook {provider.value}")
        out = WebhookSecret(**_config(hook), secret=secret)
        await db.commit()
        return out

    @staticmethod
    async def disable(db: AsyncSession, user: User, provider: WebhookProvider) -> None:
        hook = await BankWebhookService._hook_of(db, user.store_id, provider, for_update=True)
        if hook is None:
            raise not_found("Cửa hàng chưa bật webhook này.")
        audit(db, store_id=user.store_id, user_id=user.id, module=AUDIT_MODULE, action="DELETE",
              entity="BankWebhook", entity_id=hook.id, summary=f"Tắt webhook {provider.value}")
        await db.delete(hook)
        await db.commit()

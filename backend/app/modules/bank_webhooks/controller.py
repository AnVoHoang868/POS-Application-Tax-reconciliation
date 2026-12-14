"""Routers for provider webhooks (BR-REC-07).

- `webhooks_router`: called by SePay, no user token (BR-SEC-01 exception); authenticated by the store's secret.
  Exempt from the response envelope because SePay requires the body to be exactly `{"success": true}`.
- `webhook_settings_router`: operator API used by the deployment team when connecting a store to SePay (turn on,
  rotate the secret, turn off). Store owners never configure SePay; the app has no screen for it.
  shortcut: guarded by the store's `reconciliation.manage`, fine for one store; move to an operator CLI for many stores.
"""
from __future__ import annotations

from typing import Annotated, Optional

from fastapi import APIRouter, Depends, Header, Response, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.enum import WebhookProvider
from app.db.models.user import User
from app.dependencies.auth import require_writable_store
from app.dependencies.db import get_db
from app.modules.bank_webhooks.schemas import SePayWebhookPayload, WebhookAck, WebhookConfig, WebhookSecret
from app.modules.bank_webhooks.service import BankWebhookService
from app.modules.reconciliation.controller import Manager  # reconciliation.manage + BANK_RECONCILIATION plan feature

WEBHOOKS_PREFIX = "/webhooks"
TAGS = ["Đối soát ngân hàng (M10)"]
webhooks_router = APIRouter(prefix=f"{WEBHOOKS_PREFIX}/bank", tags=TAGS)
webhook_settings_router = APIRouter(prefix="/reconciliation/webhooks", tags=TAGS)

DbSession = Annotated[AsyncSession, Depends(get_db)]
WritableStore = Annotated[User, Depends(require_writable_store)]


@webhooks_router.post("/sepay/{store_key}", response_model=WebhookAck,
                      summary="SePay gọi khi có biến động số dư (không dùng token người dùng)")
async def receive_sepay(store_key: str, payload: SePayWebhookPayload, db: DbSession,
                        authorization: Annotated[Optional[str], Header()] = None) -> WebhookAck:
    await BankWebhookService.receive_sepay(db, store_key, authorization, payload)
    return WebhookAck()


@webhook_settings_router.get("/sepay", response_model=Optional[WebhookConfig],
                             summary="Cấu hình webhook SePay của cửa hàng (null nếu chưa bật)")
async def get_sepay_config(user: Manager, db: DbSession) -> Optional[WebhookConfig]:
    return await BankWebhookService.get_config(db, user, WebhookProvider.SEPAY)


@webhook_settings_router.post("/sepay", response_model=WebhookSecret,
                              summary="Bật webhook SePay hoặc đổi khóa bí mật (khóa chỉ trả về một lần)")
async def issue_sepay_secret(user: Manager, _writable: WritableStore, db: DbSession) -> WebhookSecret:
    return await BankWebhookService.issue_secret(db, user, WebhookProvider.SEPAY)


@webhook_settings_router.delete("/sepay", status_code=status.HTTP_204_NO_CONTENT, summary="Tắt webhook SePay")
async def disable_sepay(user: Manager, _writable: WritableStore, db: DbSession) -> Response:
    await BankWebhookService.disable(db, user, WebhookProvider.SEPAY)
    return Response(status_code=status.HTTP_204_NO_CONTENT)

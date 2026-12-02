"""API thông báo (mọi người dùng đã đăng nhập chỉ thấy thông báo của chính mình) và đăng ký token FCM."""
from __future__ import annotations

from typing import Annotated, Optional

from fastapi import APIRouter, Depends, Query, Response, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.dependencies.auth import CurrentUser
from app.dependencies.db import get_db
from app.modules.notifications import service
from app.modules.notifications.schemas import (
    MarkReadOut, MarkReadRequest, NotificationPage, PushTokenRemove, PushTokenRequest, UnreadCountOut,
)

router = APIRouter(prefix="/notifications", tags=["Thông báo"])
devices_router = APIRouter(prefix="/devices", tags=["Thông báo"])
DbSession = Annotated[AsyncSession, Depends(get_db)]


@router.get("", response_model=NotificationPage, summary="Thông báo của tôi (mới nhất trước)")
async def list_notifications(
    user: CurrentUser, db: DbSession, limit: int = Query(30, ge=1, le=50),
    cursor: Optional[str] = None, unread_only: bool = False,
):
    return await service.list_for_user(db, user, limit=limit, cursor=cursor, unread_only=unread_only)


@router.get("/unread-count", response_model=UnreadCountOut, summary="Số thông báo chưa đọc (cho chấm đỏ)")
async def unread_count(user: CurrentUser, db: DbSession):
    return UnreadCountOut(unread=await service.unread_count(db, user))


@router.post("/read", response_model=MarkReadOut, summary="Đánh dấu đã đọc: danh sách ids hoặc all = true")
async def mark_read(body: MarkReadRequest, user: CurrentUser, db: DbSession):
    return MarkReadOut(updated=await service.mark_read(db, user, ids=body.ids, all_=body.all))


@devices_router.post("/push-token", status_code=status.HTTP_204_NO_CONTENT,
                     summary="Đăng ký token FCM của máy này cho người đang đăng nhập")
async def register_push_token(body: PushTokenRequest, user: CurrentUser, db: DbSession):
    await service.register_token(db, user, token=body.token, device_id=body.device_id, app_version=body.app_version)
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@devices_router.post("/push-token/remove", status_code=status.HTTP_204_NO_CONTENT,
                     summary="Hủy đăng ký token FCM (khi đăng xuất)")
async def remove_push_token(body: PushTokenRemove, user: CurrentUser, db: DbSession):
    await service.remove_token(db, user, body.token)
    return Response(status_code=status.HTTP_204_NO_CONTENT)

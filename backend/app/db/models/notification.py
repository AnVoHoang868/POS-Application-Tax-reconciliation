"""Thông báo đẩy (FCM) và thông báo trong ứng dụng.

Hai bảng:
* `device_tokens`: token FCM của từng lần cài ứng dụng (một người có nhiều máy, token đổi theo thời gian).
* `notifications`: MỘT DÒNG MỖI NGƯỜI NHẬN. Dòng giữ luôn trạng thái đã đọc và trạng thái đẩy của đúng người đó, nên
  không cần bảng "đã đọc" riêng; với quy mô hộ kinh doanh (vài người mỗi cửa hàng) việc ghi mỗi người một dòng rẻ hơn
  nhiều so với tính quyền lúc đọc.
Nội dung thông báo không chứa dữ liệu cá nhân (tên khách, số điện thoại, số tài khoản): chi tiết lấy lúc mở.
"""
from __future__ import annotations

import uuid
from datetime import datetime
from typing import Any, Optional

from sqlalchemy import DateTime, ForeignKey, Index, Integer, String, func, text
from sqlalchemy.dialects.postgresql import JSONB, UUID
from sqlalchemy.orm import Mapped, mapped_column

from app.core.ids import new_uuid7
from app.db.session import Base


class DeviceToken(Base):
    """Token FCM của một lần cài ứng dụng, gắn với người dùng đăng nhập gần nhất trên máy đó."""

    __tablename__ = "device_tokens"
    __table_args__ = (Index("ix_device_tokens_user", "user_id"),)

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), nullable=False)
    user_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id", ondelete="CASCADE"),
                                               nullable=False)
    token: Mapped[str] = mapped_column(String(512), unique=True, nullable=False)
    device_id: Mapped[Optional[str]] = mapped_column(String(100), nullable=True)
    platform: Mapped[str] = mapped_column(String(20), nullable=False, default="ANDROID", server_default="ANDROID")
    app_version: Mapped[Optional[str]] = mapped_column(String(32), nullable=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now(), nullable=False)
    last_seen_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now(), nullable=False)


class Notification(Base):
    """Một thông báo cho một người. `push_state`: PENDING (chờ gửi), SENT, SKIPPED (không đẩy: chưa cấu hình FCM hoặc
    người nhận chưa có máy), FAILED (hết số lần thử)."""

    __tablename__ = "notifications"
    __table_args__ = (
        Index("ix_notifications_user_created", "user_id", text("created_at DESC")),
        Index("ix_notifications_user_unread", "user_id", postgresql_where=text("read_at IS NULL")),
        # Một sự kiện chỉ thông báo một lần cho mỗi người (gửi lại yêu cầu không tạo thêm thông báo)
        Index("uq_notifications_user_dedupe", "user_id", "dedupe_key", unique=True,
              postgresql_where=text("dedupe_key IS NOT NULL")),
        Index("ix_notifications_push_due", "next_attempt_at", postgresql_where=text("push_state = 'PENDING'")),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=new_uuid7)
    store_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("stores.id"), nullable=False)
    user_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id", ondelete="CASCADE"),
                                               nullable=False)
    event_type: Mapped[str] = mapped_column(String(50), nullable=False)
    entity_type: Mapped[Optional[str]] = mapped_column(String(30), nullable=True)
    entity_id: Mapped[Optional[uuid.UUID]] = mapped_column(UUID(as_uuid=True), nullable=True)
    title: Mapped[str] = mapped_column(String(150), nullable=False)
    body: Mapped[str] = mapped_column(String(300), nullable=False)
    data: Mapped[Optional[dict[str, Any]]] = mapped_column(JSONB, nullable=True)
    dedupe_key: Mapped[Optional[str]] = mapped_column(String(120), nullable=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now(), nullable=False)
    read_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    push_state: Mapped[str] = mapped_column(String(10), nullable=False, default="PENDING", server_default="PENDING")
    push_attempts: Mapped[int] = mapped_column(Integer, nullable=False, default=0, server_default=text("0"))
    next_attempt_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    pushed_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)

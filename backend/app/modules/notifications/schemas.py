from __future__ import annotations

import uuid
from datetime import datetime
from typing import Any, Optional

from pydantic import BaseModel, ConfigDict, Field, model_validator


class NotificationOut(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: uuid.UUID
    event_type: str
    entity_type: Optional[str] = None
    entity_id: Optional[uuid.UUID] = None
    title: str
    body: str
    data: Optional[dict[str, Any]] = None
    created_at: datetime
    read_at: Optional[datetime] = None


class NotificationPage(BaseModel):
    items: list[NotificationOut]
    next_cursor: Optional[str] = None
    total: Optional[int] = None


class UnreadCountOut(BaseModel):
    unread: int


class MarkReadRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    ids: Optional[list[uuid.UUID]] = Field(default=None, max_length=200)
    all: bool = False

    @model_validator(mode="after")
    def _one_of(self) -> "MarkReadRequest":
        if not self.all and not self.ids:
            raise ValueError("Cần ids hoặc all = true")
        return self


class MarkReadOut(BaseModel):
    updated: int


class PushTokenRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    token: str = Field(..., min_length=20, max_length=512)
    device_id: Optional[str] = Field(default=None, max_length=100)
    app_version: Optional[str] = Field(default=None, max_length=32)


class PushTokenRemove(BaseModel):
    model_config = ConfigDict(extra="forbid")

    token: str = Field(..., min_length=20, max_length=512)

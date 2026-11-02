from __future__ import annotations

from typing import Annotated
from fastapi import APIRouter, Depends
from sqlalchemy.ext.asyncio import AsyncSession

from app.db.models.user import User
from app.dependencies.auth import require_permission
from app.dependencies.db import get_db
from app.modules.ai.runtime import AiRuntime, get_ai_runtime
from app.modules.ai.schemas import ChatRequest, ChatResponse, UsageResponse
from app.modules.ai.service import AiService

router = APIRouter(prefix="/ai", tags=["AI Assistant (Trợ lý AI)"])

# Only ADMIN has `ai.use` per the permission matrix (SYSTEM_SPEC 3.1)
AiUser = Annotated[User, Depends(require_permission("ai.use"))]
DbSession = Annotated[AsyncSession, Depends(get_db)]
Runtime = Annotated[AiRuntime, Depends(get_ai_runtime)]


@router.post("/chat", response_model=ChatResponse, summary="Hỏi trợ lý AI")
async def chat(payload: ChatRequest, current_user: AiUser, db: DbSession, runtime: Runtime):
    """
    Permission: `ai.use`. Read-only (BR-AI-02): store figures via allowlisted tools, tax rules via the
    verified document store with `citations`. No data → the sentence "Không tìm thấy dữ liệu trong hệ thống".
    Each answer uses 1 of the month's quota.

    Rejected with: 400 `AI_MESSAGE_TOO_LONG`, 403 `QUOTA_EXCEEDED` (with limit and usage),
    503 `AI_UNAVAILABLE` (model error, quota not charged).
    """
    return await AiService.chat(db, current_user, payload, runtime)


@router.get("/usage", response_model=UsageResponse, summary="Mức dùng trợ lý AI tháng này")
async def usage(current_user: AiUser, db: DbSession):
    """Permission: `ai.use`."""
    return await AiService.usage(db, current_user)

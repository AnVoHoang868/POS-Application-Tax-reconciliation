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

# Chỉ ADMIN có `ai.use` theo ma trận quyền (SYSTEM_SPEC 3.1)
AiUser = Annotated[User, Depends(require_permission("ai.use"))]
DbSession = Annotated[AsyncSession, Depends(get_db)]
Runtime = Annotated[AiRuntime, Depends(get_ai_runtime)]


@router.post("/chat", response_model=ChatResponse, summary="Hỏi trợ lý AI")
async def chat(payload: ChatRequest, current_user: AiUser, db: DbSession, runtime: Runtime):
    """
    Quyền: `ai.use`. Chỉ đọc (BR-AI-02): số liệu cửa hàng qua công cụ trong danh sách cho phép, quy định thuế
    qua kho văn bản đã xác minh kèm `citations`. Không có dữ liệu → câu "Không tìm thấy dữ liệu trong hệ thống".
    Mỗi câu trả lời trừ 1 lượt của tháng.

    Bị từ chối: 400 `AI_MESSAGE_TOO_LONG`, 403 `QUOTA_EXCEEDED` (kèm hạn mức và mức đã dùng),
    503 `AI_UNAVAILABLE` (mô hình lỗi, không trừ lượt).
    """
    return await AiService.chat(db, current_user, payload, runtime)


@router.get("/usage", response_model=UsageResponse, summary="Mức dùng trợ lý AI tháng này")
async def usage(current_user: AiUser, db: DbSession):
    """Quyền: `ai.use`."""
    return await AiService.usage(db, current_user)

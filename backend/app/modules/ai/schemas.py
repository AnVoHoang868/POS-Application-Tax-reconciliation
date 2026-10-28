from __future__ import annotations

from typing import List, Literal, Optional
from pydantic import BaseModel, ConfigDict, Field


# ==========================================
# REQUEST SCHEMAS
# ==========================================
class ChatTurn(BaseModel):
    model_config = ConfigDict(extra="forbid")

    role: Literal["user", "assistant"]
    content: str = Field(..., min_length=1, max_length=4000)


class ChatRequest(BaseModel):
    """
    `history`: các lượt gần nhất do app giữ, cũ trước mới sau (M13-R5). Máy chủ chỉ dùng
    `AI_HISTORY_TURNS` lượt cuối và không lưu nội dung chat.
    """
    model_config = ConfigDict(extra="forbid")

    message: str = Field(..., min_length=1, description="Câu hỏi; dài quá giới hạn → 400 AI_MESSAGE_TOO_LONG")
    history: List[ChatTurn] = Field(default_factory=list, max_length=50)


# ==========================================
# RESPONSE SCHEMAS
# ==========================================
class UsageResponse(BaseModel):
    period: str = Field(..., description="Kỳ đếm lượt theo giờ Việt Nam, ví dụ 2026-10")
    used: int
    limit: int


class Citation(BaseModel):
    n: int = Field(..., description="Số đoạn, khớp ký hiệu [n] trong câu trả lời")
    doc_number: str
    doc_title: str
    article: str
    clause: Optional[str] = None


class ChatResponse(BaseModel):
    answer: str
    tools_used: List[str]
    citations: List[Citation] = Field(default_factory=list, description="Nguồn trích dẫn khi trả lời từ văn bản thuế")
    usage: UsageResponse

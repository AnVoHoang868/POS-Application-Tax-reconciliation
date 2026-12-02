"""AI assistant (M13): checks the quota, runs the graph, records `UsageCounter` and the tool log (BR-AI-03, BR-AI-05).

A query is reserved (conditional counter increment, committed immediately) before the graph runs, so two
concurrent requests cannot exceed the quota. On a model or system error the query is given back (M13 acceptance #4).
"""
from __future__ import annotations

import json
import logging
import uuid
from datetime import date, datetime
from typing import Optional

from sqlalchemy import select, update
from sqlalchemy.dialects.postgresql import insert as pg_insert
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import settings
from app.core.errors import AppError
from app.db.models.subscription import UsageCounter
from app.db.models.user import User
from app.modules.ai import pii
from app.modules.ai.graph import DOCS_DISCLAIMER, AgentState, GraphDependencies, build_graph
from app.modules.ai.llm import LLMUnavailable
from app.modules.ai.runtime import AiRuntime
from app.modules.ai.schemas import ChatRequest, ChatResponse, UsageResponse
from app.services.audit import audit
from app.services.ledger import VN_TZ, utcnow
from app.services.quota import get_entitlements
from app.services.subscription import ensure_writable

logger = logging.getLogger("app.ai")

METRIC_AI_QUERY = "AI_QUERY"
QUOTA_KEY = "aiQuotaPerMonth"


def now_vn() -> datetime:
    return utcnow().astimezone(VN_TZ)


def period_key(now: datetime) -> str:
    return now.strftime("%Y-%m")


async def run_agent(runtime: AiRuntime, db: Optional[AsyncSession], *, store_id: uuid.UUID, user_id: uuid.UUID,
                    message: str, history: list[dict[str, str]], today: date) -> AgentState:
    """One question/answer turn through the graph. The question and history are PII-masked before entering the graph (BR-AI-04)."""
    deps = GraphDependencies(
        llm=runtime.llm, tools=runtime.tools, retriever=runtime.retriever, db=db,
        max_plan_steps=settings.AI_MAX_PLAN_STEPS, rag_top_k=settings.AI_RAG_TOP_K,
        rag_min_score=settings.AI_RAG_MIN_SCORE, rag_max_chunks=settings.AI_RAG_MAX_CHUNKS,
    )
    turns = history[-settings.AI_HISTORY_TURNS:] if settings.AI_HISTORY_TURNS > 0 else []
    return await build_graph(deps).ainvoke({
        "question": pii.mask_text(message),
        # the disclaimer is code-added; left in the history the model imitates it and the answer carries it twice
        "history": [{"role": t["role"], "content": pii.mask_text(t["content"].replace(DOCS_DISCLAIMER, "").strip())}
                    for t in turns],
        "store_id": store_id,
        "user_id": user_id,
        "today": today,
    })


class AiService:
    # ==========================================
    # QUOTA
    # ==========================================
    @staticmethod
    async def quota_limit(db: AsyncSession, store_id: uuid.UUID) -> int:
        """The plan's `aiQuotaPerMonth` (M12); falls back to `AI_QUOTA_PER_MONTH` when the plan doesn't set it."""
        limit = (await get_entitlements(db, store_id)).get(QUOTA_KEY)
        return int(limit) if limit is not None else settings.AI_QUOTA_PER_MONTH

    @staticmethod
    async def _used(db: AsyncSession, store_id: uuid.UUID, period: str) -> int:
        value = (await db.execute(
            select(UsageCounter.value).where(
                UsageCounter.store_id == store_id, UsageCounter.metric == METRIC_AI_QUERY,
                UsageCounter.period_key == period,
            )
        )).scalar_one_or_none()
        return int(value or 0)

    @staticmethod
    async def _reserve(db: AsyncSession, store_id: uuid.UUID, period: str, limit: int) -> Optional[int]:
        """Increments the counter if quota remains and returns the used count after it; no quota left → None.
        A single statement, so there is no race."""
        if limit <= 0:
            return None
        stmt = pg_insert(UsageCounter).values(store_id=store_id, metric=METRIC_AI_QUERY, period_key=period, value=1)
        stmt = stmt.on_conflict_do_update(
            index_elements=[UsageCounter.store_id, UsageCounter.metric, UsageCounter.period_key],
            set_={"value": UsageCounter.value + 1},
            where=UsageCounter.value < limit,
        ).returning(UsageCounter.value)
        return (await db.execute(stmt)).scalar_one_or_none()

    @staticmethod
    async def _release(db: AsyncSession, store_id: uuid.UUID, period: str) -> None:
        await db.execute(
            update(UsageCounter)
            .where(UsageCounter.store_id == store_id, UsageCounter.metric == METRIC_AI_QUERY,
                   UsageCounter.period_key == period, UsageCounter.value > 0)
            .values(value=UsageCounter.value - 1)
        )

    @staticmethod
    async def usage(db: AsyncSession, current_user: User) -> UsageResponse:
        period = period_key(now_vn())
        return UsageResponse(period=period, used=await AiService._used(db, current_user.store_id, period),
                             limit=await AiService.quota_limit(db, current_user.store_id))

    # ==========================================
    # CHAT
    # ==========================================
    @staticmethod
    async def chat(db: AsyncSession, current_user: User, payload: ChatRequest, runtime: AiRuntime) -> ChatResponse:
        store_id, user_id = current_user.store_id, current_user.id
        message = payload.message.strip()
        if not message:
            raise AppError("VALIDATION_FAILED", "Câu hỏi không được để trống", 400)
        if len(message) > settings.AI_MAX_MESSAGE_CHARS:
            raise AppError("AI_MESSAGE_TOO_LONG", "Câu hỏi quá dài", 400,
                           {"max_chars": settings.AI_MAX_MESSAGE_CHARS})
        # Expired plan: AI is a value-added feature, so it is blocked (roadmap 6.13 section 9)
        await ensure_writable(db, store_id)
        # [M12] Plan without the AI_ASSISTANT feature → ENTITLEMENT_REQUIRED (Plan/PlanFeature not built yet)

        now = now_vn()
        period = period_key(now)
        limit = await AiService.quota_limit(db, store_id)
        used = await AiService._reserve(db, store_id, period, limit)
        if used is None:
            raise AppError("QUOTA_EXCEEDED", "Đã dùng hết lượt hỏi trợ lý AI của tháng này", 403,
                           {"quota": QUOTA_KEY, "limit": limit, "usage": await AiService._used(db, store_id, period)})
        await db.commit()

        try:
            state = await run_agent(runtime, db, store_id=store_id, user_id=user_id, message=message,
                                    history=[t.model_dump() for t in payload.history], today=now.date())
        except Exception as exc:
            await db.rollback()
            await AiService._release(db, store_id, period)
            await db.commit()
            if isinstance(exc, LLMUnavailable):
                logger.warning("ai.chat llm unavailable store=%s: %s", store_id, exc)
                raise AppError("AI_UNAVAILABLE",
                               "Trợ lý AI tạm thời không phản hồi, vui lòng thử lại sau. Lượt hỏi này không bị trừ.",
                               503) from exc
            raise

        for call in state.get("tool_calls", []):
            summary = {k: v for k, v in call.items() if k != "tool"}
            audit(db, store_id=store_id, user_id=user_id, module="AI", action="TOOL_CALL",
                  entity=call["tool"], summary=json.dumps(summary, ensure_ascii=False, sort_keys=True))
        # An LLM plan that fails validation is a model error, not an invalid question → give the query back (D-M13-01)
        if state.get("route") == "unsupported":
            await AiService._release(db, store_id, period)
            used -= 1
        await db.commit()

        usage = state.get("llm_usage", [])
        logger.info(
            "ai.chat store=%s route=%s tools=%s llm_calls=%d input_tokens=%d output_tokens=%d cache_read=%d",
            store_id, state.get("route"), state.get("tools_used", []), len(usage),
            sum(u.input_tokens for u in usage), sum(u.output_tokens for u in usage),
            sum(u.cache_read_tokens for u in usage),
        )
        return ChatResponse(
            answer=state["answer"],
            tools_used=state.get("tools_used", []),
            citations=state.get("citations", []),
            usage=UsageResponse(period=period, used=used, limit=limit),
        )

"""Assemble the parts shared across requests (LLM, tools, document store) from config.

The DB session and trusted slots are per request, so the graph is built per turn (like kinden's `AgentService`).
Tests swap the whole set via `app.dependency_overrides[get_ai_runtime]`.
"""
from __future__ import annotations

import logging
from dataclasses import dataclass
from functools import lru_cache

from app.core.config import settings
from app.modules.ai.data_tools import DATA_TOOL_RUNNERS
from app.modules.ai.fakes import FakeLLM, FakeRetriever
from app.modules.ai.llm import AnthropicLLM, GeminiLLM, LLMClient
from app.modules.ai.retrieval import PgVectorRetriever, Retriever
from app.modules.ai.tools import TOOL_SPECS, ToolRegistry


@dataclass(frozen=True)
class AiRuntime:
    llm: LLMClient
    tools: ToolRegistry
    retriever: Retriever


def build_llm() -> LLMClient:
    provider = settings.AI_LLM_PROVIDER.lower()
    if provider == "fake":
        return FakeLLM()
    if provider == "anthropic":
        return AnthropicLLM(model=settings.AI_LLM_MODEL, api_key=settings.ANTHROPIC_API_KEY,
                            timeout=settings.AI_LLM_TIMEOUT_SECONDS, specs=TOOL_SPECS)
    if provider == "gemini":
        return GeminiLLM(model=settings.AI_GEMINI_MODEL, api_key=settings.GEMINI_API_KEY,
                         timeout=settings.AI_LLM_TIMEOUT_SECONDS, specs=TOOL_SPECS,
                         answer_model=settings.AI_GEMINI_ANSWER_MODEL or None)
    raise ValueError(f"AI_LLM_PROVIDER không hỗ trợ: {settings.AI_LLM_PROVIDER}")


def build_retriever() -> Retriever:
    if settings.AI_RETRIEVER.lower() == "fake":
        return FakeRetriever()
    if settings.AI_RETRIEVER.lower() == "pgvector":
        return PgVectorRetriever()
    raise ValueError(f"AI_RETRIEVER không hỗ trợ: {settings.AI_RETRIEVER}")


@lru_cache
def get_ai_runtime() -> AiRuntime:
    if "fake" in (settings.AI_LLM_PROVIDER.lower(), settings.AI_RETRIEVER.lower()):
        logging.getLogger("app.ai").warning("AI is using fake parts: AI_LLM_PROVIDER=%s AI_RETRIEVER=%s",
                                            settings.AI_LLM_PROVIDER, settings.AI_RETRIEVER)
    return AiRuntime(llm=build_llm(), tools=ToolRegistry(DATA_TOOL_RUNNERS), retriever=build_retriever())

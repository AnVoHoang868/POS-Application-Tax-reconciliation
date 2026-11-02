"""Assemble the parts shared across requests (LLM, tools, document store) from config.

The DB session and trusted slots are per request, so the graph is built per turn (like kinden's `AgentService`).
Tests swap the whole set via `app.dependency_overrides[get_ai_runtime]`.
"""
from __future__ import annotations

from dataclasses import dataclass
from functools import lru_cache

from app.core.config import settings
from app.modules.ai.fakes import FAKE_TOOL_RUNNERS, FakeLLM, FakeRetriever
from app.modules.ai.llm import AnthropicLLM, LLMClient
from app.modules.ai.retrieval import Retriever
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
    raise ValueError(f"AI_LLM_PROVIDER không hỗ trợ: {settings.AI_LLM_PROVIDER}")


def build_retriever() -> Retriever:
    if settings.AI_RETRIEVER.lower() == "fake":
        return FakeRetriever()
    raise ValueError(f"AI_RETRIEVER không hỗ trợ: {settings.AI_RETRIEVER} (bản pgvector làm ở R2)")


@lru_cache
def get_ai_runtime() -> AiRuntime:
    # P2: replace FAKE_TOOL_RUNNERS with real query functions
    return AiRuntime(llm=build_llm(), tools=ToolRegistry(FAKE_TOOL_RUNNERS), retriever=build_retriever())

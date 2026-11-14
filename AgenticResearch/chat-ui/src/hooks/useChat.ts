import { useCallback, useEffect, useReducer, useRef } from "react";
import type { AgentService } from "../services/agent";
import type { AgentEvent, AgentStatus, PlanStep } from "../types/agent";
import type { Conversation } from "../types/conversation";
import type { Message } from "../types/message";

const STORAGE_KEY = "postax-chat-conversations";
const HISTORY_TURNS = 20; // backend accepts up to 50 and uses the last AI_HISTORY_TURNS

export interface ChatState {
  conversations: Conversation[];
  activeId: string | null;
  status: AgentStatus;
  steps: PlanStep[];
}

export type ChatAction =
  | { type: "new"; id: string }
  | { type: "select"; id: string }
  | { type: "user"; convId: string; message: Message }
  | { type: "event"; convId: string; event: AgentEvent }
  | { type: "decided"; convId: string; id: string; approved: boolean }
  | { type: "stopped"; convId: string };

const now = () => Date.now();
const uid = () => crypto.randomUUID();

function updateConv(state: ChatState, convId: string, fn: (c: Conversation) => Conversation): ChatState {
  return { ...state, conversations: state.conversations.map((c) => (c.id === convId ? { ...fn(c), updatedAt: now() } : c)) };
}
const append = (c: Conversation, m: Message): Conversation => ({ ...c, messages: [...c.messages, m] });
const mapMsgs = (c: Conversation, fn: (m: Message) => Message): Conversation => ({ ...c, messages: c.messages.map(fn) });
const closeStreams = (c: Conversation) =>
  mapMsgs(c, (m) => (m.kind === "text" && m.role === "agent" && m.status === "streaming" ? { ...m, status: "done" as const } : m));

function applyEvent(state: ChatState, convId: string, ev: AgentEvent): ChatState {
  const t = now();
  switch (ev.type) {
    case "status":
      return { ...state, status: ev.status };
    case "plan":
      return { ...state, steps: ev.steps };
    case "step":
      return { ...state, steps: state.steps.map((s) => (s.id === ev.id ? { ...s, status: ev.status } : s)) };
    case "thinking":
      return updateConv(state, convId, (c) => append(c, { id: uid(), role: "agent", kind: "thinking", content: ev.content, createdAt: t }));
    case "tool_call":
      return { ...updateConv(state, convId, (c) => append(c, { id: uid(), role: "agent", kind: "tool_call", toolCall: ev.toolCall, createdAt: t })),
        status: "using_tool" };
    case "tool_result":
      return updateConv(state, convId, (c) => mapMsgs(c, (m) =>
        m.kind === "tool_call" && m.toolCall.id === ev.id
          ? { ...m, toolCall: { ...m.toolCall, output: ev.output, status: ev.status, error: ev.error } } : m));
    case "token":
      return updateConv(state, convId, (c) =>
        c.messages.some((m) => m.id === ev.messageId)
          ? mapMsgs(c, (m) => (m.id === ev.messageId && m.kind === "text" && m.role === "agent" ? { ...m, content: m.content + ev.delta } : m))
          : append(c, { id: ev.messageId, role: "agent", kind: "text", content: ev.delta, citations: [], status: "streaming", createdAt: t }));
    case "citations":
      return updateConv(state, convId, (c) => mapMsgs(c, (m) =>
        m.id === ev.messageId && m.kind === "text" && m.role === "agent" ? { ...m, citations: ev.citations } : m));
    case "approval":
      return { ...updateConv(state, convId, (c) => append(c, { id: ev.id, role: "agent", kind: "approval", action: ev.action, params: ev.params,
        decision: "pending", createdAt: t })), status: "waiting_approval" };
    case "error":
      return { ...updateConv(state, convId, (c) => {
        const lastUser = [...c.messages].reverse().find((m) => m.role === "user");
        return append(closeStreams(c), { id: uid(), role: "agent", kind: "error", content: ev.content, retryOf: lastUser?.id ?? "", createdAt: t });
      }), status: "error" };
    case "done":
      return { ...updateConv(state, convId, closeStreams), status: "idle" };
  }
}

export function reducer(state: ChatState, a: ChatAction): ChatState {
  switch (a.type) {
    case "new": {
      const c: Conversation = { id: a.id, title: "Cuộc trò chuyện mới", messages: [], createdAt: now(), updatedAt: now() };
      return { ...state, conversations: [c, ...state.conversations], activeId: a.id, status: "idle", steps: [] };
    }
    case "select":
      return { ...state, activeId: a.id, status: "idle", steps: [] };
    case "user":
      return updateConv(state, a.convId, (c) => ({
        ...append(c, a.message),
        title: c.messages.length === 0 && a.message.kind === "text" ? a.message.content.slice(0, 40) : c.title,
      }));
    case "event":
      return applyEvent(state, a.convId, a.event);
    case "decided":
      return { ...updateConv(state, a.convId, (c) => mapMsgs(c, (m) =>
        m.kind === "approval" && m.id === a.id ? { ...m, decision: a.approved ? "approved" : "rejected" } : m)), status: "thinking" };
    case "stopped":
      return { ...updateConv(state, a.convId, closeStreams), status: "idle" };
  }
}

function loadConversations(): Conversation[] {
  try {
    const list: Conversation[] = JSON.parse(localStorage.getItem(STORAGE_KEY) ?? "[]");
    return list.map(closeStreams); // a reload mid-answer must not leave a message stuck on "streaming"
  } catch {
    return [];
  }
}

export function useChat(service: AgentService) {
  const [state, dispatch] = useReducer(reducer, undefined, (): ChatState => {
    const conversations = loadConversations();
    return { conversations, activeId: conversations[0]?.id ?? null, status: "idle", steps: [] };
  });
  const stateRef = useRef(state);
  stateRef.current = state;
  const abortRef = useRef<AbortController | null>(null);
  useEffect(() => {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(state.conversations));
  }, [state.conversations]);

  const active = state.conversations.find((c) => c.id === state.activeId) ?? null;

  const stop = useCallback(() => abortRef.current?.abort(), []);

  const newChat = useCallback(() => {
    const cur = stateRef.current;
    const act = cur.conversations.find((c) => c.id === cur.activeId);
    if (act && act.messages.length === 0) return; // reuse the empty one instead of piling up blanks
    stop();
    dispatch({ type: "new", id: uid() });
  }, [stop]);

  const select = useCallback((id: string) => {
    stop();
    dispatch({ type: "select", id });
  }, [stop]);

  const send = useCallback(async (text: string) => {
    if (abortRef.current) return; // one run at a time
    const cur = stateRef.current;
    let convId = cur.activeId;
    let conv = cur.conversations.find((c) => c.id === convId);
    if (!convId || !conv) {
      convId = uid();
      conv = undefined;
      dispatch({ type: "new", id: convId });
    }
    const history = (conv?.messages ?? [])
      .filter((m) => m.kind === "text" && (m.role === "user" || m.status === "done"))
      .slice(-HISTORY_TURNS)
      .map((m) => ({ role: m.role === "user" ? ("user" as const) : ("assistant" as const), content: (m as { content: string }).content }));
    dispatch({ type: "user", convId, message: { id: uid(), role: "user", kind: "text", content: text, createdAt: now() } });

    const controller = new AbortController();
    abortRef.current = controller;
    try {
      for await (const event of service.send({ message: text, history, signal: controller.signal })) {
        if (controller.signal.aborted) break;
        dispatch({ type: "event", convId, event });
      }
      if (controller.signal.aborted) dispatch({ type: "stopped", convId });
    } catch (e) {
      if ((e as Error).name === "AbortError") dispatch({ type: "stopped", convId });
      else dispatch({ type: "event", convId, event: { type: "error", content: (e as Error).message } });
    } finally {
      abortRef.current = null;
    }
  }, [service]);

  const retry = useCallback((errorMessageId: string) => {
    const conv = stateRef.current.conversations.find((c) => c.id === stateRef.current.activeId);
    const err = conv?.messages.find((m) => m.id === errorMessageId);
    const original = err?.kind === "error" ? conv?.messages.find((m) => m.id === err.retryOf) : undefined;
    if (original?.kind === "text") void send(original.content);
  }, [send]);

  const approve = useCallback(async (id: string, approved: boolean) => {
    const convId = stateRef.current.activeId;
    if (!convId) return;
    dispatch({ type: "decided", convId, id, approved });
    await service.resolveApproval(id, approved);
  }, [service]);

  const running = state.status === "thinking" || state.status === "using_tool" || state.status === "waiting_approval";
  return { conversations: state.conversations, active, status: state.status, steps: state.steps, running, newChat, select, send, stop, retry, approve };
}

import { TOOL_CATALOG, streamText, type AgentService } from "./agent.ts";
import type { AgentEvent } from "../types/agent";
import type { Citation } from "../types/message";

/** Shape of `data` in the backend's envelope for POST /api/v1/ai/chat. */
interface ChatResponse {
  answer: string;
  tools_used: string[];
  citations: Citation[];
  usage: { period: string; used: number; limit: number };
}

interface Envelope<T> {
  success: boolean;
  data: T | null;
  message: string | null;
  error?: { code: string; details?: unknown };
}

/**
 * Calls the PosTax backend. The API returns the whole answer at once (no streaming, M13 plan), so the answer is
 * replayed as token events on the client; tool calls come back as names only, without inputs or outputs.
 */
export function createRealAgent(getSettings: () => { apiBase: string; token: string }): AgentService {
  return {
    async *send({ message, history, signal }): AsyncGenerator<AgentEvent> {
      const { apiBase, token } = getSettings();
      yield { type: "status", status: "thinking" };
      if (!token) {
        yield { type: "status", status: "error" };
        yield { type: "error", content: "Chưa đăng nhập. Mở Cài đặt và đăng nhập bằng tài khoản ADMIN." };
        return;
      }
      let res: Response;
      try {
        res = await fetch(`${apiBase}/api/v1/ai/chat`, {
          method: "POST",
          headers: { "Content-Type": "application/json", Authorization: `Bearer ${token}` },
          body: JSON.stringify({ message, history }),
          signal,
        });
      } catch (e) {
        if ((e as Error).name === "AbortError") throw e;
        yield { type: "status", status: "error" };
        yield { type: "error", content: `Không kết nối được backend tại ${apiBase}. Backend đã chạy chưa (make up)?` };
        return;
      }
      const body = (await res.json().catch(() => null)) as Envelope<ChatResponse> | null;
      if (!res.ok || !body?.success || !body.data) {
        const code = body?.error?.code ?? `HTTP ${res.status}`;
        yield { type: "status", status: "error" };
        yield { type: "error", content: `${code}: ${body?.message ?? res.statusText}` };
        return;
      }
      const data = body.data;
      const messageId = crypto.randomUUID();
      if (data.tools_used.length) {
        yield { type: "plan", steps: data.tools_used.map((name) => ({ id: name, title: `Gọi ${name}`, status: "done" as const })) };
        for (const name of data.tools_used) {
          yield { type: "tool_call", toolCall: { id: crypto.randomUUID(), name, input: {}, status: "done",
            output: "API chỉ trả về tên công cụ, không trả tham số và kết quả." } };
        }
      }
      yield* streamText(messageId, data.answer, signal, 15);
      if (data.citations.length) yield { type: "citations", messageId, citations: data.citations };
      yield { type: "thinking", content: `Lượt đã dùng tháng ${data.usage.period}: ${data.usage.used}/${data.usage.limit}` };
      yield { type: "done" };
    },

    async resolveApproval() {
      // The backend has no confirmed actions yet (V3); nothing to resolve.
    },

    async listTools() {
      return TOOL_CATALOG;
    },
  };
}

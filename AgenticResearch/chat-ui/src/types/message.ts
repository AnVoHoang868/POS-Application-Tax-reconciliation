export type MessageStatus = "streaming" | "done" | "error";

/** Mirrors the PosTax backend's `Citation` schema (POST /api/v1/ai/chat). */
export interface Citation {
  n: number;
  doc_number: string;
  doc_title: string;
  article: string;
  clause: string | null;
}

export interface ToolCall {
  id: string;
  name: string;
  input: Record<string, unknown>;
  output?: unknown;
  status: "running" | "done" | "failed";
  error?: string;
}

interface Base {
  id: string;
  createdAt: number;
}

export type Message =
  | (Base & { role: "user"; kind: "text"; content: string })
  | (Base & { role: "agent"; kind: "text"; content: string; citations: Citation[]; status: MessageStatus })
  | (Base & { role: "agent"; kind: "thinking"; content: string })
  | (Base & { role: "agent"; kind: "tool_call"; toolCall: ToolCall })
  | (Base & {
      role: "agent";
      kind: "approval";
      action: string;
      params: Record<string, unknown>;
      decision: "pending" | "approved" | "rejected";
    })
  | (Base & { role: "agent"; kind: "error"; content: string; retryOf: string });

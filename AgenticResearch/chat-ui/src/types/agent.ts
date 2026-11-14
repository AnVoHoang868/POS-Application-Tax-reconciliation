import type { Citation, ToolCall } from "./message";

export type AgentStatus = "idle" | "thinking" | "using_tool" | "waiting_approval" | "error";

export interface PlanStep {
  id: string;
  title: string;
  status: "pending" | "running" | "done" | "failed";
}

/** One entry per tool in the backend's tool catalog. */
export interface ToolInfo {
  name: string;
  description: string;
}

/** Everything an agent service emits. The chat reducer understands only these. */
export type AgentEvent =
  | { type: "status"; status: AgentStatus }
  | { type: "plan"; steps: PlanStep[] }
  | { type: "step"; id: string; status: PlanStep["status"] }
  | { type: "thinking"; content: string }
  | { type: "tool_call"; toolCall: ToolCall }
  | { type: "tool_result"; id: string; output: unknown; status: "done" | "failed"; error?: string }
  | { type: "token"; messageId: string; delta: string }
  | { type: "citations"; messageId: string; citations: Citation[] }
  | { type: "approval"; id: string; action: string; params: Record<string, unknown> }
  | { type: "error"; content: string }
  | { type: "done" };

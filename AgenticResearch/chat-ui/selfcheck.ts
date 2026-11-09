/** Drives the mock agent through the chat reducer and asserts the outcomes. Run: npm run check */
import assert from "node:assert/strict";
import { reducer, type ChatState } from "./src/hooks/useChat.ts";
import { mockAgent } from "./src/services/mockAgent.ts";

async function run(question: string, opts: { approve?: boolean; abortAfterMs?: number } = {}): Promise<ChatState> {
  let state = reducer({ conversations: [], activeId: null, status: "idle", steps: [] }, { type: "new", id: "c1" });
  state = reducer(state, { type: "user", convId: "c1", message: { id: "u1", role: "user", kind: "text", content: question, createdAt: 0 } });
  const controller = new AbortController();
  if (opts.abortAfterMs) setTimeout(() => controller.abort(), opts.abortAfterMs);
  try {
    for await (const event of mockAgent.send({ message: question, history: [], signal: controller.signal })) {
      state = reducer(state, { type: "event", convId: "c1", event });
      if (event.type === "approval") {
        state = reducer(state, { type: "decided", convId: "c1", id: event.id, approved: !!opts.approve });
        await mockAgent.resolveApproval(event.id, !!opts.approve);
      }
    }
  } catch (e) {
    if ((e as Error).name !== "AbortError") throw e;
    state = reducer(state, { type: "stopped", convId: "c1" });
  }
  return state;
}

const msgs = (s: ChatState) => s.conversations[0].messages;
const lastText = (s: ChatState) => msgs(s).filter((m) => m.kind === "text" && m.role === "agent").at(-1);

// 1. data question: tool call, streamed answer, plan done, title from first message
let s = await run("Doanh thu hôm nay là bao nhiêu?");
const tool = msgs(s).find((m) => m.kind === "tool_call");
assert.ok(tool?.kind === "tool_call" && tool.toolCall.name === "get_today_overview" && tool.toolCall.status === "done");
let text = lastText(s);
assert.ok(text?.kind === "text" && text.role === "agent" && text.status === "done" && text.content.includes("get_today_overview"));
assert.equal(s.status, "idle");
assert.ok(s.steps.length === 3 && s.steps.every((st) => st.status === "done"));
assert.equal(s.conversations[0].title, "Doanh thu hôm nay là bao nhiêu?");

// 2. document question: citations, no tool call
s = await run("Ngưỡng doanh thu chịu thuế GTGT của hộ kinh doanh?");
text = lastText(s);
assert.ok(text?.kind === "text" && text.role === "agent" && text.citations.length === 2);
assert.ok(!msgs(s).some((m) => m.kind === "tool_call"));

// 3. simulated model error: error message points back at the user message
s = await run("Câu này gây lỗi");
const err = msgs(s).at(-1);
assert.ok(err?.kind === "error" && err.retryOf === "u1");
assert.equal(s.status, "error");

// 4. approval flow, approved
s = await run("Gửi thông báo doanh thu quý", { approve: true });
const approval = msgs(s).find((m) => m.kind === "approval");
assert.ok(approval?.kind === "approval" && approval.decision === "approved");
assert.ok(lastText(s)?.content.includes("Đã gửi"));

// 5. stop mid-answer: nothing left streaming, status back to idle
s = await run("Doanh thu tháng này?", { abortAfterMs: 300 });
assert.equal(s.status, "idle");
assert.ok(!msgs(s).some((m) => m.kind === "text" && m.role === "agent" && m.status === "streaming"));

console.log("selfcheck ok: 5 scenarios");

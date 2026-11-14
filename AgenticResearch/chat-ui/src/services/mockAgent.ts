import { TOOL_CATALOG, abortError, sleep, streamText, type AgentService } from "./agent.ts";
import type { AgentEvent } from "../types/agent";

/** Keyword rules standing in for the backend's `plan` step: [pattern, tool, input, fake output]. */
const RULES: [RegExp, string, Record<string, unknown>, unknown][] = [
  [/tồn kho|hết hạn|sắp hết/, "get_low_stock_and_near_expiry", {},
    { low_stock: [{ name: "Sữa tươi 1L", qty: 3, min: 10 }], near_expiry: [{ name: "Bánh mì", expires_in_days: 2 }] }],
  [/nợ/, "get_supplier_debt", {},
    { total_debt: 12_500_000, overdue: 4_000_000, top: [{ supplier: "NCC Minh Anh", debt: 8_000_000 }] }],
  [/số dư|tiền mặt|ngân hàng/, "get_account_balances", {},
    { accounts: [{ name: "Tiền mặt", balance: 5_200_000 }, { name: "Vietcombank", balance: 31_800_000 }], total: 37_000_000 }],
  [/chờ thanh toán/, "get_pending_invoices", {}, { count: 2, total: 460_000, oldest_minutes: 35 }],
  [/bán chạy/, "get_top_products", { period: "this_month" },
    { items: [{ name: "Cà phê sữa", qty: 320, revenue: 8_960_000 }, { name: "Bánh mì", qty: 210, revenue: 4_200_000 }] }],
  [/thuế tạm tính|thuế phải nộp/, "get_current_tax_preview", {},
    { period: "2026-Q4", taxable_revenue: 185_000_000, vat: 1_850_000, pit: 925_000 }],
  [/hôm nay/, "get_today_overview", {}, { revenue: 3_450_000, invoices: 12, gross_profit: 1_210_000 }],
];
const DEFAULT_RULE: (typeof RULES)[number] = [/./, "get_revenue_by_period", { period: "this_month" },
  { revenue: 68_200_000, invoices: 241 }];

// id -> resolver while the agent waits, or the decision if it arrived before the agent resumed after the yield
const approvals = new Map<string, boolean | ((approved: boolean) => void)>();

export const mockAgent: AgentService = {
  async *send({ message, signal }): AsyncGenerator<AgentEvent> {
    const q = message.toLowerCase();
    const messageId = crypto.randomUUID();
    yield { type: "status", status: "thinking" };
    await sleep(400, signal);
    yield { type: "thinking", content: `Câu hỏi: "${message}".\nChọn nhánh: số liệu cửa hàng, văn bản thuế, hay từ chối.` };

    if (/lỗi|error/.test(q)) {
      yield { type: "status", status: "error" };
      yield { type: "error", content: "Mô hình tạm thời không phản hồi (giả lập). Bấm Thử lại." };
      return;
    }
    if (/thời tiết|bóng đá|tình yêu/.test(q)) {
      yield* streamText(messageId, "Câu hỏi nằm ngoài phạm vi trợ lý: tôi chỉ trả lời về số liệu cửa hàng và quy định thuế hộ kinh doanh.", signal);
      yield { type: "done" };
      return;
    }

    if (/duyệt|gửi/.test(q)) {
      const id = crypto.randomUUID();
      yield { type: "status", status: "waiting_approval" };
      yield { type: "approval", id, action: "Gửi thông báo doanh thu quý 4/2026 cho cơ quan thuế",
        params: { period: "2026-Q4", revenue: 185_000_000 } };
      const approved = await new Promise<boolean>((resolve, reject) => {
        const early = approvals.get(id);
        if (typeof early === "boolean") {
          approvals.delete(id);
          return resolve(early);
        }
        approvals.set(id, resolve);
        signal.addEventListener("abort", () => { approvals.delete(id); reject(abortError()); }, { once: true });
      });
      yield { type: "status", status: "thinking" };
      yield* streamText(messageId, approved ? "Đã gửi thông báo (giả lập). Mã hồ sơ: HS-2026-Q4-0001." : "Đã hủy theo yêu cầu, không gửi gì.", signal);
      yield { type: "done" };
      return;
    }

    // legal wording wins; a bare "thuế" is a rule question unless it asks for the store's own tax figure
    const docs = /nghị định|luật|quy định|ngưỡng|kê khai|thuế suất|hóa đơn điện tử/.test(q)
      || (/thuế/.test(q) && !/tạm tính|phải nộp/.test(q));
    if (docs) {
      yield { type: "plan", steps: [
        { id: "plan", title: "Lập kế hoạch", status: "done" },
        { id: "retrieve", title: "Tìm trong kho văn bản thuế", status: "running" },
        { id: "answer", title: "Soạn câu trả lời", status: "pending" } ] };
      await sleep(600, signal);
      yield { type: "step", id: "retrieve", status: "done" };
      yield { type: "step", id: "answer", status: "running" };
      yield* streamText(messageId,
        "Theo Điều 3 Nghị định 68/2026/NĐ-CP, hộ kinh doanh có doanh thu năm từ 500 triệu đồng trở xuống thuộc đối tượng không chịu thuế GTGT [1]. "
        + "Ngưỡng này được Nghị định 141/2026/NĐ-CP nâng lên **01 tỷ đồng**, áp dụng từ 01/01/2026 [2].\n\n"
        + "*Thông tin trích từ văn bản, không thay cho tư vấn thuế.*", signal);
      yield { type: "citations", messageId, citations: [
        { n: 1, doc_number: "68/2026/NĐ-CP", doc_title: "Nghị định về chính sách thuế và quản lý thuế đối với hộ kinh doanh", article: "Điều 3", clause: "Khoản 1" },
        { n: 2, doc_number: "141/2026/NĐ-CP", doc_title: "Nghị định sửa đổi Nghị định 68/2026/NĐ-CP", article: "Điều 1", clause: null } ] };
      yield { type: "step", id: "answer", status: "done" };
      yield { type: "done" };
      return;
    }

    const [, tool, input, output] = RULES.find(([re]) => re.test(q)) ?? DEFAULT_RULE;
    const callId = crypto.randomUUID();
    yield { type: "plan", steps: [
      { id: "plan", title: "Lập kế hoạch", status: "done" },
      { id: "tool", title: `Gọi ${tool}`, status: "running" },
      { id: "answer", title: "Soạn câu trả lời", status: "pending" } ] };
    yield { type: "status", status: "using_tool" };
    yield { type: "tool_call", toolCall: { id: callId, name: tool, input, status: "running" } };
    await sleep(700, signal);
    yield { type: "tool_result", id: callId, output, status: "done" };
    yield { type: "step", id: "tool", status: "done" };
    yield { type: "step", id: "answer", status: "running" };
    yield { type: "status", status: "thinking" };
    yield* streamText(messageId,
      `Kết quả từ công cụ **${tool}** (dữ liệu giả lập):\n\n\`\`\`json\n${JSON.stringify(output, null, 2)}\n\`\`\`\n\n`
      + "Số liệu trên lấy trực tiếp từ công cụ, không do mô hình tự bịa.", signal);
    yield { type: "step", id: "answer", status: "done" };
    yield { type: "done" };
  },

  async resolveApproval(id, approved) {
    const waiting = approvals.get(id);
    if (typeof waiting === "function") {
      waiting(approved);
      approvals.delete(id);
    } else {
      approvals.set(id, approved);
    }
  },

  async listTools() {
    return TOOL_CATALOG;
  },
};

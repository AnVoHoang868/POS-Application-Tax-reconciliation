import type { AgentEvent, ToolInfo } from "../types/agent";

/** `history` already matches the backend's ChatRequest, so the real adapter can pass it through. */
export interface AgentService {
  send(args: {
    message: string;
    history: { role: "user" | "assistant"; content: string }[];
    signal: AbortSignal;
  }): AsyncIterable<AgentEvent>;
  resolveApproval(id: string, approved: boolean): Promise<void>;
  listTools(): Promise<ToolInfo[]>;
}

/** Copy of the backend's TOOL_SPECS (app/modules/ai/tools.py); the API has no endpoint that lists tools. */
export const TOOL_CATALOG: ToolInfo[] = [
  { name: "get_today_overview", description: "Tổng quan bán hàng hôm nay: doanh thu, số hóa đơn, lợi nhuận gộp." },
  { name: "get_revenue_by_period", description: "Doanh thu và số hóa đơn của một kỳ: hôm qua, tuần, tháng, năm hoặc một tháng cụ thể." },
  { name: "get_top_products", description: "Các mặt hàng bán chạy nhất trong kỳ: tên, số lượng bán, doanh thu từng món." },
  { name: "get_low_stock_and_near_expiry", description: "Hàng tồn dưới mức tối thiểu và lô hàng sắp hết hạn sử dụng." },
  { name: "get_supplier_debt", description: "Số tiền cửa hàng còn nợ nhà cung cấp: tổng nợ, nợ quá hạn, các nhà cung cấp đang nợ nhiều nhất." },
  { name: "get_account_balances", description: "Số dư hiện tại của từng tài khoản tiền (tiền mặt, ngân hàng, ví điện tử) và tổng số dư." },
  { name: "get_pending_invoices", description: "Hóa đơn đang chờ khách thanh toán: số lượng, tổng tiền, hóa đơn chờ lâu nhất (phút)." },
  { name: "get_current_tax_preview", description: "Số thuế tạm tính của kỳ kê khai hiện tại: doanh thu tính thuế, thuế theo từng nhóm ngành." },
];

export function abortError(): DOMException {
  return new DOMException("Aborted", "AbortError");
}

/** setTimeout that rejects with AbortError when the signal fires. */
export function sleep(ms: number, signal: AbortSignal): Promise<void> {
  return new Promise((resolve, reject) => {
    if (signal.aborted) return reject(abortError());
    const onAbort = () => {
      clearTimeout(timer);
      reject(abortError());
    };
    const timer = setTimeout(() => {
      signal.removeEventListener("abort", onAbort);
      resolve();
    }, ms);
    signal.addEventListener("abort", onAbort, { once: true });
  });
}

/** Yields `text` word by word so the UI streams it like a model would. */
export async function* streamText(
  messageId: string,
  text: string,
  signal: AbortSignal,
  msPerWord = 20,
): AsyncGenerator<AgentEvent> {
  for (const word of text.split(/(?<=\s)/)) {
    await sleep(msPerWord, signal);
    yield { type: "token", messageId, delta: word };
  }
}

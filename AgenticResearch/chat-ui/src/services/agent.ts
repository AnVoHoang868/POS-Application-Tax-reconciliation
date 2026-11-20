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
  { name: "get_revenue_by_period", description: "Doanh thu, số hóa đơn, lợi nhuận gộp, giá trị trung bình mỗi hóa đơn, trung bình mỗi ngày, số đơn hủy, số phiếu trả hàng và tiền hoàn trả của một kỳ." },
  { name: "compare_revenue_periods", description: "So sánh doanh thu một kỳ với kỳ liền trước hoặc cùng kỳ năm trước: số của hai kỳ, mức chênh, phần trăm thay đổi, và so sánh theo trung bình ngày khi một kỳ chưa trọn." },
  { name: "get_revenue_breakdown", description: "Doanh thu của một kỳ chia theo ngày, tuần hoặc tháng, kèm mốc cao nhất, thấp nhất và mức trung bình." },
  { name: "get_top_products", description: "Xếp hạng mặt hàng trong kỳ theo số lượng bán, doanh thu hoặc lãi gộp, từ cao xuống (bán chạy) hoặc từ thấp lên (bán chậm, ế), kèm tồn kho hiện tại của từng món." },
  { name: "get_low_stock_and_near_expiry", description: "Hàng tồn dưới mức tối thiểu và lô hàng sắp hết hạn sử dụng." },
  { name: "get_inventory_overview", description: "Tổng quan tồn kho: tổng giá trị tồn theo giá vốn, số mặt hàng, số món đã hết hàng, các món tồn nhiều nhất, và hàng đã hết hạn còn tồn." },
  { name: "get_product_status", description: "Tình trạng của một mặt hàng tìm theo tên: tồn kho, giá bán, số lượng và doanh thu bán trong kỳ, hạn dùng gần nhất." },
  { name: "get_supplier_debt", description: "Nợ nhà cung cấp: tổng nợ, nợ quá hạn, nợ sắp đến hạn, các nhà cung cấp đang nợ nhiều nhất, và từng khoản nợ kèm hạn trả." },
  { name: "get_account_balances", description: "Số dư hiện tại của từng tài khoản tiền (tiền mặt, ngân hàng, ví điện tử) và tổng số dư." },
  { name: "get_pending_invoices", description: "Hóa đơn đang chờ khách thanh toán: số lượng, tổng tiền, hóa đơn chờ lâu nhất (phút)." },
  { name: "get_current_tax_preview", description: "Số thuế tạm tính của kỳ kê khai hiện tại của cửa hàng: doanh thu tính thuế, thuế theo từng nhóm ngành." },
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

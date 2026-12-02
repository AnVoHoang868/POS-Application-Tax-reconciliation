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
  { name: "get_sales_report", description: "Báo cáo bán hàng chi tiết của một kỳ: tổng doanh thu, số hóa đơn, lãi gộp, doanh thu theo ngày hoặc tháng, 5 mặt hàng mang về nhiều tiền nhất, tiền mặt và chuyển khoản thực nhận." },
  { name: "get_top_products", description: "Xếp hạng mặt hàng trong kỳ theo số lượng bán, doanh thu hoặc lãi gộp, từ cao xuống (bán chạy) hoặc từ thấp lên (bán chậm, ế), kèm tồn kho hiện tại của từng món." },
  { name: "get_low_stock_and_near_expiry", description: "Hàng tồn dưới mức tối thiểu và lô hàng sắp hết hạn sử dụng." },
  { name: "get_inventory_overview", description: "Tổng quan tồn kho: tổng giá trị tồn theo giá vốn, số mặt hàng, số món đã hết hàng, các món tồn nhiều nhất, và hàng đã hết hạn còn tồn." },
  { name: "get_product_status", description: "Tình trạng của một mặt hàng tìm theo tên: tồn kho, giá bán, số lượng và doanh thu bán trong kỳ, hạn dùng gần nhất." },
  { name: "get_supplier_debt", description: "Nợ nhà cung cấp: tổng nợ, nợ quá hạn, nợ sắp đến hạn, các nhà cung cấp đang nợ nhiều nhất, và từng khoản nợ kèm hạn trả." },
  { name: "get_account_balances", description: "Số dư hiện tại của từng tài khoản tiền (tiền mặt, ngân hàng, ví điện tử) và tổng số dư." },
  { name: "get_pending_invoices", description: "Hóa đơn đang chờ khách thanh toán: số lượng, tổng tiền, hóa đơn chờ lâu nhất (phút)." },
  { name: "get_current_tax_preview", description: "Tình trạng thuế của cửa hàng do hệ thống tính: doanh thu lũy kế so với ngưỡng, nhóm doanh thu, thuế tạm tính quý hiện tại, nghĩa vụ hóa đơn điện tử, cảnh báo." },
  { name: "get_tax_declarations", description: "Các tờ khai thuế: kỳ, trạng thái nháp / đã chốt / đã nộp, hạn nộp và số ngày còn lại, tờ khai sắp đến hạn." },
  { name: "get_einvoice_status", description: "Hóa đơn điện tử: trạng thái đăng ký, nghĩa vụ và hạn, số hóa đơn bán chưa có hóa đơn điện tử, hóa đơn gửi lỗi." },
  { name: "get_reconciliation_overview", description: "Tổng quan đối soát sao kê: số khoản theo kết quả, tiền chờ xử lý, thanh toán chưa xác minh, số dư sổ so với sao kê." },
  { name: "get_reconciliation_issues", description: "Từng khoản cần xử lý trong đối soát (thiếu, thừa, không khớp, chờ xác minh), tra được theo mã hóa đơn." },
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

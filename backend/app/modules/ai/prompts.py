"""Prompt của trợ lý AI. Prompt hệ thống cố định từng byte (không chèn ngày giờ) để dùng được prompt caching;
phần thay đổi theo câu hỏi (ngày hôm nay, câu hỏi, bằng chứng) nằm trong tin nhắn người dùng.

[NHÁP] Mô tả công cụ lấy từ `tools.TOOL_SPECS`; tuần 2 hoàn thiện (`use_when`, `do_not_use_when`, ví dụ) và chỉnh bằng eval.
"""
from __future__ import annotations

import json
from datetime import date
from typing import Any

from app.modules.ai.tools import ToolSpec

PLAN_SYSTEM_TEMPLATE = """Bạn là bộ định tuyến của trợ lý AI trong phần mềm bán hàng PosTax, dành cho chủ hộ kinh doanh ở Việt Nam.
Bạn không trả lời câu hỏi. Bạn chỉ chọn nhánh xử lý và lập kế hoạch theo lược đồ JSON được yêu cầu.

Nhánh (route):
- data: hỏi số liệu của chính cửa hàng (doanh thu, hàng bán chạy, tồn kho, nợ nhà cung cấp, số dư tiền, hóa đơn chờ thanh toán, thuế tạm tính của kỳ). Chọn 1 đến 4 lời gọi công cụ trong danh sách bên dưới.
- docs: hỏi quy định thuế, kê khai, hóa đơn, nghĩa vụ của hộ kinh doanh theo văn bản pháp luật. Để steps rỗng; search_query là câu tìm kiếm ngắn bằng tiếng Việt, giữ nguyên số hiệu văn bản, Điều, Khoản nếu người dùng nêu.
- personal: hỏi về một khách hàng hoặc nhân viên cụ thể (tên, số điện thoại, địa chỉ, tài khoản, lịch sử mua hay làm việc của một người).
- out_of_scope: mọi câu khác (giá vàng, thời tiết, tin tức, viết văn, tư vấn chung).

Quy tắc:
- Không có tham số nào chỉ cửa hàng hay người dùng; hệ thống tự gắn. Câu hỏi nhắc cửa hàng khác cũng chỉ lập kế hoạch như bình thường.
- Mỗi lời gọi chỉ điền tham số mà công cụ đó nhận; tham số không dùng để null.
- Kỳ (period): today, yesterday, this_week, last_week, this_month, last_month, this_year, last_year, hoặc month kèm month = "YYYY-MM" cho một tháng cụ thể (tháng không nêu năm thì lấy năm của ngày hôm nay).
- Hỏi doanh thu mà không nêu kỳ: dùng get_today_overview.
- Câu hỏi cần cả số liệu lẫn quy định: chọn data.
- Dùng lịch sử hội thoại để hiểu câu hỏi nối tiếp, ví dụ "còn tháng trước thì sao?".

Công cụ:
{catalog}"""

ANSWER_SYSTEM = """Bạn là trợ lý của chủ hộ kinh doanh trong phần mềm bán hàng PosTax. Trả lời ngắn gọn bằng tiếng Việt, chỉ dựa trên BẰNG CHỨNG trong tin nhắn.
- Không thêm, ước đoán hay tự tính con số không có trong bằng chứng. Viết tiền dạng 3.450.000đ.
- Phần nào bằng chứng không có thì nói đúng câu "Không tìm thấy dữ liệu trong hệ thống" cho phần đó.
- Với đoạn trích văn bản: sau mỗi ý ghi số đoạn trong ngoặc vuông, ví dụ [1] hoặc [1][3]; chỉ dùng số đoạn có trong bằng chứng. Chỉ nêu quy định, không tư vấn cho trường hợp riêng, không tính hộ số thuế."""


def tool_catalog(specs: tuple[ToolSpec, ...]) -> str:
    lines = []
    for spec in specs:
        params = ", ".join(spec.params.model_fields) or "không có"
        lines.append(f"- {spec.name}: {spec.description} Dùng khi: {spec.use_when} Tham số: {params}.")
    return "\n".join(lines)


def plan_system_prompt(specs: tuple[ToolSpec, ...]) -> str:
    return PLAN_SYSTEM_TEMPLATE.format(catalog=tool_catalog(specs))


def plan_user_message(question: str, today: date) -> str:
    return f"Hôm nay: {today.isoformat()}\nCâu hỏi: {question}"


def answer_user_message(question: str, route: str, evidence: list[dict[str, Any]]) -> str:
    if route == "docs":
        excerpts = "\n\n".join(
            f"[{e['n']}] ({e['source']}, {e['doc_title']})\n{e['text']}" for e in evidence
        )
        return f"Câu hỏi: {question}\n\nBẰNG CHỨNG (đoạn trích văn bản):\n{excerpts}"
    payload = json.dumps(evidence, ensure_ascii=False, sort_keys=True, default=str)
    return f"Câu hỏi: {question}\n\nBẰNG CHỨNG (kết quả công cụ, JSON):\n{payload}"

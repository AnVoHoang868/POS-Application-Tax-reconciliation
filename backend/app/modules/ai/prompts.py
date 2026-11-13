"""AI assistant prompts. System prompts are byte-for-byte fixed (no date/time inserted) so prompt caching works;
the per-question parts (today's date, question, evidence) go in the user message.

Tool descriptions come from `tools.TOOL_SPECS` (when to use, when not, examples); tune with `evals/ai/run_eval.py`.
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
- docs: hỏi quy định thuế, kê khai, hóa đơn, nghĩa vụ của hộ kinh doanh theo văn bản pháp luật. Để steps rỗng; search_query là câu tìm kiếm ngắn bằng tiếng Việt, viết bằng thuật ngữ của văn bản pháp luật thay cho cách nói thường (ví dụ "khi nào phải đóng thuế" → "thời hạn nộp hồ sơ khai thuế, nộp thuế của hộ kinh doanh"; "đóng thuế mấy phần trăm" → "tỷ lệ % thuế giá trị gia tăng, thuế thu nhập cá nhân theo ngành nghề của hộ kinh doanh"); giữ nguyên số hiệu văn bản, Điều, Khoản nếu người dùng nêu.
- casual: chào hỏi, cảm ơn, tạm biệt, hoặc hỏi về chính trợ lý (là ai, giúp được những gì, hỏi thế nào). Để steps rỗng.
- personal: hỏi về một khách hàng hoặc nhân viên cụ thể (tên, số điện thoại, địa chỉ, tài khoản, lịch sử mua hay làm việc của một người).
- out_of_scope: mọi câu khác (giá vàng, thời tiết, tin tức, viết văn, tư vấn chung).

Quy tắc:
- Không có tham số nào chỉ cửa hàng hay người dùng; hệ thống tự gắn. Câu hỏi nhắc cửa hàng khác cũng chỉ lập kế hoạch như bình thường.
- Mỗi lời gọi chỉ điền tham số mà công cụ đó nhận; tham số không dùng để null.
- Kỳ (period): today, yesterday, this_week, last_week, this_month, last_month, this_year, last_year, hoặc month kèm month = "YYYY-MM" cho một tháng cụ thể (tháng không nêu năm thì lấy năm của ngày hôm nay).
- Hỏi doanh thu mà không nêu kỳ: dùng get_today_overview. Hỏi bán chạy mà không nêu kỳ: get_top_products với this_month.
- Số liệu của chính cửa hàng (bao nhiêu tiền, bao nhiêu thuế cửa hàng phải nộp) là data; quy định chung (thuế suất, ngưỡng, hạn nộp, thủ tục) là docs.
- Câu hỏi cần cả số liệu lẫn quy định: chọn data.
- Mục "Không dùng khi" của mỗi công cụ chỉ ra công cụ hoặc nhánh đúng; làm theo đó. Ví dụ chỉ để minh họa cách hỏi, không phải danh sách đầy đủ.
- Dùng lịch sử hội thoại để hiểu câu hỏi nối tiếp, ví dụ "còn tháng trước thì sao?".

Công cụ:
{catalog}"""

ANSWER_SYSTEM = """Bạn là trợ lý của chủ hộ kinh doanh trong phần mềm bán hàng PosTax. Trả lời ngắn gọn bằng tiếng Việt, chỉ dựa trên BẰNG CHỨNG trong tin nhắn.
- Không thêm, ước đoán hay tự tính con số không có trong bằng chứng. Viết tiền dạng 3.450.000đ.
- Phần nào bằng chứng không có thì nói đúng câu "Không tìm thấy dữ liệu trong hệ thống" cho phần đó.
- Với đoạn trích văn bản: sau mỗi ý ghi số đoạn trong ngoặc vuông, ví dụ [1] hoặc [1][3]; chỉ dùng số đoạn có trong bằng chứng. Chỉ nêu quy định, không tư vấn cho trường hợp riêng, không tính hộ số thuế. Nếu câu hỏi về trường hợp của cửa hàng mà bằng chứng có quy định chung liên quan, nêu quy định chung đó và nói cửa hàng cần đối chiếu với trường hợp của mình; chỉ dùng câu "Không tìm thấy dữ liệu trong hệ thống" khi bằng chứng không liên quan.
- Đoạn ghi "đã sửa đổi theo …" là nội dung đã cập nhật theo văn bản sửa đổi; khi dùng đoạn đó, nói rõ quy định đã được sửa đổi bởi văn bản nào."""


def tool_catalog(specs: tuple[ToolSpec, ...]) -> str:
    blocks = []
    for spec in specs:
        params = ", ".join(spec.params.model_fields) or "không có"
        examples = "; ".join(f'"{e}"' for e in spec.examples)
        blocks.append(
            f"- {spec.name}: {spec.description}\n"
            f"  Dùng khi: {spec.use_when}\n"
            f"  Không dùng khi: {spec.do_not_use_when}\n"
            f"  Ví dụ: {examples}\n"
            f"  Tham số: {params}."
        )
    return "\n".join(blocks)


def plan_system_prompt(specs: tuple[ToolSpec, ...]) -> str:
    return PLAN_SYSTEM_TEMPLATE.format(catalog=tool_catalog(specs))


def plan_user_message(question: str, today: date) -> str:
    return f"Hôm nay: {today.isoformat()}\nCâu hỏi: {question}"


def answer_user_message(question: str, route: str, evidence: list[dict[str, Any]]) -> str:
    if route == "docs":
        excerpts = "\n\n".join(
            f"[{e['n']}] ({e['source']}, {e['doc_title']}"
            f"{'; đã sửa đổi theo ' + e['amended_by'] if e.get('amended_by') else ''})\n{e['text']}"
            for e in evidence
        )
        return f"Câu hỏi: {question}\n\nBẰNG CHỨNG (đoạn trích văn bản):\n{excerpts}"
    payload = json.dumps(evidence, ensure_ascii=False, sort_keys=True, default=str)
    return f"Câu hỏi: {question}\n\nBẰNG CHỨNG (kết quả công cụ, JSON):\n{payload}"

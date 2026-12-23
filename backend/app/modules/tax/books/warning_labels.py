"""Vietnamese labels of the tax warning codes, for the reconciliation Excel (the raw code is printed next to them)."""
from __future__ import annotations

from app.modules.tax.engine.codes import WarningCode
from app.modules.tax.service.codes import ServiceWarningCode

WARNING_LABELS: dict[str, str] = {
    WarningCode.NEAR_EXEMPT_THRESHOLD: "Doanh thu gần ngưỡng miễn thuế",
    WarningCode.EXEMPT_THRESHOLD_EXCEEDED: (
        "Doanh thu lũy kế năm đã vượt 1 tỷ đồng từ quý này. Theo Nghị định 68/2026 (Điều 8 khoản 1), hộ khai và nộp "
        "thuế GTGT, TNCN theo quý bằng mẫu 01/CNKD kể từ quý này, hạn nộp là cuối tháng đầu của quý sau; chưa dùng "
        "hóa đơn điện tử thì đăng ký trong 30 ngày kể từ ngày cuối quý (khoản 5). Vượt ngưỡng không phải thay đổi "
        "đăng ký thuế và không có khoản phạt riêng; chỉ bị phạt nếu nộp tờ khai hay nộp thuế trễ"),
    WarningCode.NEAR_PCT_MAX: "Doanh thu gần mức tối đa của phương pháp theo tỷ lệ",
    WarningCode.OVER_PCT_MAX: (
        "Doanh thu năm vượt 3 tỷ đồng. Các quý vẫn tính theo tỷ lệ; nếu cuối năm vẫn trên 3 tỷ thì từ năm sau phải "
        "tính thuế TNCN theo lợi nhuận (Nghị định 68/2026, Điều 4 khoản 5 điểm d)"),
    WarningCode.PIT_REDUCTION_NEAR_LIMIT: "Doanh thu gần mức 10 tỷ của chính sách giảm 30% thuế TNCN",
    WarningCode.PIT_REDUCTION_LOST: "Doanh thu vượt 10 tỷ, không còn được giảm 30% thuế TNCN",
    WarningCode.NEGATIVE_QUARTER_VAT: "Thuế GTGT trong quý âm",
    WarningCode.NEGATIVE_QUARTER_PIT: "Thuế TNCN trong quý âm",
    WarningCode.NEGATIVE_QUARTER_PROVISIONAL: "Số tạm nộp trong quý âm",
    WarningCode.NEGATIVE_NET_REVENUE: "Doanh thu ròng âm",
    WarningCode.NEGATIVE_NET_COGS: "Giá vốn ròng âm",
    WarningCode.UNSUPPORTED_INDUSTRY: "Ngành nghề chưa được hỗ trợ đầy đủ",
    WarningCode.VAT_RATE_UNVERIFIED: "Thuế suất GTGT chưa được xác nhận",
    WarningCode.VAT_REDUCTION_NOT_APPLIED: "Chưa áp dụng giảm thuế GTGT",
    WarningCode.PROVISIONAL_IS_SUGGESTION: "Số tạm nộp chỉ là gợi ý",
    WarningCode.PROVISIONAL_PAID_REQUIRED: "Cần nhập số thuế đã tạm nộp trong năm",
    WarningCode.SETTLEMENT_NOT_REQUIRED: "Không phải quyết toán thuế",
    WarningCode.YEAR_WITHIN_EXEMPT: (
        "Doanh thu lũy kế năm chưa vượt 1 tỷ đồng nên chưa phát sinh thuế GTGT và TNCN. Theo Nghị định 68/2026, "
        "hộ ở mức này không khai thuế theo quý mà thông báo doanh thu năm bằng mẫu 01/TKN-CNKD, từ 01/01 đến hết "
        "31/01 năm sau. Tờ khai quý này chỉ để tham khảo"),
    WarningCode.REVENUE_BACK_UNDER_EXEMPT: (
        "Do trả hàng, doanh thu lũy kế năm đã giảm xuống không quá 1 tỷ đồng, nên số thuế của quý này âm. Số thuế "
        "đã nộp ở các quý trước có thể được hoàn trả hoặc bù trừ theo Điều 12 Nghị định 68/2026; khi nộp thông báo "
        "năm (mẫu 01/TKN-CNKD) hộ có thể đề nghị hoàn trả. Hiện chưa có hướng dẫn chính thức về việc quý này có phải "
        "nộp tờ khai hay không, bạn nên hỏi chi cục thuế quản lý trước khi nộp"),
    ServiceWarningCode.PROFILE_MISSING: "Chưa có hồ sơ thuế của năm",
    ServiceWarningCode.PRIOR_YEAR_REVENUE_MISSING: "Chưa có doanh thu năm trước",
    ServiceWarningCode.EINVOICE_REGISTRATION_REQUIRED: "Cần đăng ký hóa đơn điện tử",
    ServiceWarningCode.EINVOICE_REGISTRATION_OVERDUE: "Đã quá hạn đăng ký hóa đơn điện tử",
    ServiceWarningCode.SNAPSHOT_RATE_MISMATCH: "Thuế suất trên hóa đơn khác bộ luật hiện hành",
    ServiceWarningCode.EXPENSES_EXCLUDED: "Có khoản chi không được trừ",
    ServiceWarningCode.DUPLICATE_DOCUMENT_REF: "Trùng số chứng từ chi phí",
    ServiceWarningCode.METHOD_CONFLICT: "Phương pháp tính thuế trong hồ sơ khác phương pháp bắt buộc",
    ServiceWarningCode.SOURCE_CHANGED_AFTER_FINALIZE: "Dữ liệu nguồn đã đổi sau khi chốt tờ khai",
    ServiceWarningCode.EXPENSE_EXCEEDS_REVENUE: "Chi phí lớn hơn doanh thu",
    ServiceWarningCode.DEDUCTION_OVERLAP_COGS: "Chi phí nhóm a) có thể trừ trùng với giá vốn hàng bán",
    ServiceWarningCode.BANK_LINES_UNRESOLVED: "Có tiền vào trên sao kê chưa được xử lý",
    ServiceWarningCode.MANUAL_PAYMENTS_UNVERIFIED: "Có khoản chuyển khoản xác nhận tay chưa thấy tiền về",
    ServiceWarningCode.OTHER_INCOME_UNCLASSIFIED: "Có khoản thu khác chưa gắn nhóm thuế nên chưa vào doanh thu",
}

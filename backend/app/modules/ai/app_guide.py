"""How-to steps for the assistant's `get_app_guide` tool, written against the Android screens (tab, card and button
names as the app shows them), so the model repeats steps instead of inventing buttons. Update a guide whenever its
screen changes; the tool adds the store's current state on top (data_tools._app_guide).
"""
from __future__ import annotations

APP_GUIDES: dict[str, dict[str, object]] = {
    "einvoice_sepay": {
        "title": "Kết nối SePay để phát hành hóa đơn điện tử",
        "steps": [
            "Vào tab Xem thêm, chọn Kê khai thuế, bấm thẻ Hóa đơn điện tử rồi chọn Kết nối SePay. Cần quyền quản lý "
            "thuế (mặc định là chủ cửa hàng).",
            "Lấy mã khách hàng và khóa bí mật trong tài khoản SePay. Chưa có tài khoản thì bấm Mở trang đăng ký SePay.",
            "Ở thẻ Khóa SePay, nhập Tên đăng nhập SePay (client_id) và Mật khẩu SePay (client_secret), rồi bấm Lưu "
            "khóa. Khóa chỉ gửi đi một lần và không lưu trên điện thoại.",
            "Nếu trạng thái là Cần chọn tài khoản: ở thẻ Chọn tài khoản và mẫu hóa đơn, chọn Tài khoản, Mẫu và ký "
            "hiệu, rồi bấm Xác nhận lựa chọn.",
            "Nếu trạng thái là Chờ cơ quan thuế duyệt: đợi cơ quan thuế duyệt tài khoản SePay, sau đó bấm Kiểm tra lại.",
            "Khi trạng thái là Sẵn sàng phát hành, hóa đơn điện tử được phát hành qua SePay sau mỗi đơn bán hoàn tất.",
        ],
        "notes": [
            "SePay từ chối khóa thì kiểm tra lại từng ký tự và môi trường của khóa (Sandbox hay chính thức).",
            "Trạng thái Tạm ngừng có ghi lý do ngay trên thẻ Trạng thái kết nối, ví dụ hết hạn ngạch hóa đơn hoặc ký "
            "hiệu hết hiệu lực; xử lý trên SePay rồi bấm Kiểm tra lại.",
            "Muốn ngừng phát hành thì bấm Xóa khóa; hóa đơn đã phát hành không bị ảnh hưởng.",
        ],
    },
    "statement_import": {
        "title": "Nhập sao kê ngân hàng",
        "steps": [
            "Mở tab Đối soát ở thanh dưới, bấm nút Nhập sao kê.",
            "Bước 1, Tài khoản ngân hàng: chọn tài khoản nhận chuyển khoản. Chưa có thì tạo tài khoản ngân hàng ở mục "
            "Tài khoản trước.",
            "Bước 2, Tệp sao kê: chọn tệp .xlsx hoặc .csv tải từ ngân hàng, tối đa 5 MB.",
            "Bước 3, Ghép cột: kiểm tra số dòng tiêu đề và số thứ tự các cột (cột A là 1): ngày giao dịch, nội dung, "
            "cột ghi có và ghi nợ hoặc một cột số tiền có dấu, số dư và mã giao dịch nếu có. Cấu hình đã lưu của "
            "tài khoản được nạp sẵn.",
            "Bấm Xem trước để xem số dòng mới, dòng trùng, dòng lỗi và kết quả đối soát dự kiến; lúc này chưa ghi gì.",
            "Bấm Ghi vào hệ thống. Các khoản không khớp hoặc lệch tiền nằm ở tab Cần xử lý.",
        ],
        "notes": [
            "Bật Nhớ cấu hình cột để lần sau dùng lại cho tài khoản này.",
            "Dòng đã có trên hệ thống được bỏ qua, kể cả giao dịch SePay đã tự báo nếu sao kê có cột mã giao dịch.",
            "Cần có mạng và gói dịch vụ còn hiệu lực.",
        ],
    },
    "resolve_reconciliation": {
        "title": "Xử lý khoản trong tab Cần xử lý",
        "steps": [
            "Mở tab Đối soát, chọn tab Cần xử lý rồi bấm vào khoản cần xử lý.",
            "Màn Chi tiết đối soát cho thấy số trên sổ sách, số tiền về, chênh lệch và các cách xử lý hợp với khoản "
            "đó; khoản không khớp có thêm Thanh toán gợi ý cùng số tiền.",
            "Ở mục Chọn cách xử lý, chọn một cách: Khớp với thanh toán (chọn một thanh toán gợi ý), Thu phần còn lại "
            "(khoản thiếu tiền khi hóa đơn còn chờ thanh toán), Ghi thu khác (chọn danh mục thu khác), Hoàn tiền "
            "khách, hoặc Không phải doanh thu (chọn lý do).",
            "Nhập Ghi chú xử lý (bắt buộc), bấm Xử lý rồi bấm Xác nhận. Thao tác này không hoàn tác được.",
            "Khoản đã xử lý chuyển sang tab Đã xử lý; cách xử lý nào có phát sinh tiền thì sổ quỹ được ghi tự động.",
        ],
        "notes": [
            "Ghi thu khác cần có danh mục thu khác, tạo ở mục Thu chi.",
            "Tab Chưa xác minh liệt kê các khoản thu ngân xác nhận tay đã quá thời gian chờ mà chưa thấy tiền về; hãy "
            "kiểm tra trong ứng dụng ngân hàng.",
        ],
    },
    "tax_filing": {
        "title": "Tờ khai, mẫu và sổ phần mềm lập được",
        "steps": [
            "Vào tab Xem thêm, chọn Kê khai thuế. Thẻ Hồ sơ thuế giữ ngành nghề, phương pháp tính thuế và công tắc "
            "Giảm 30% thuế TNCN (Nghị định 398/2026); bấm Lưu hồ sơ sau khi sửa.",
            "Ở mục Các quý trong năm, chọn một quý rồi bấm Lập tờ khai: Xem thử để xem số, Tạo bản nháp để lưu, rồi "
            "Chốt tờ khai và Ghi nhận đã nộp sau khi nộp cho cơ quan thuế.",
            "Phần mềm tính hai loại hồ sơ: Tờ khai quý Mẫu 01/CNKD khi doanh thu năm đã vượt 01 tỷ đồng, và Thông "
            "báo năm Mẫu 01/TKN-CNKD khi chưa vượt (kèm số nộp thừa nếu có). Mẫu số 01 giảm thuế TNCN được xuất kèm "
            "tờ khai quý khi bật công tắc giảm.",
            "Trong tờ khai, bấm Xuất tờ khai (Word) để lấy tệp theo đúng mẫu, Xuất Mẫu số 01 (giảm thuế TNCN) để lấy "
            "mẫu giảm, hoặc Xuất Excel đối chiếu để xem bảng đối chiếu số liệu.",
            "Sổ kế toán: phần mềm xuất Sổ doanh thu S1a-HKD (hộ chưa vượt 01 tỷ) và S2a-HKD (hộ nộp thuế theo tỷ lệ "
            "trên doanh thu) dạng Excel theo mẫu Thông tư 152/2025.",
        ],
        "notes": [
            "Tờ khai quyết toán Mẫu 02/CNKD-TNCN-QTT (phương pháp tính theo lợi nhuận) chưa được hỗ trợ; phần mềm chỉ "
            "tính theo tỷ lệ trên doanh thu.",
            "Bản nháp xuất ra có chữ NHÁP; chốt tờ khai trước khi xuất bản nộp. Cần có mạng để xuất tệp.",
            "Việc nộp hồ sơ cho cơ quan thuế làm trên cổng thuế điện tử; phần mềm chỉ lập và ghi nhận đã nộp.",
        ],
    },
    "bank_auto_sync": {
        "title": "Tiền chuyển khoản tự về và tự khớp qua SePay",
        "steps": [
            "Khách quét mã VietQR trên hóa đơn; nội dung chuyển khoản có sẵn mã chuyển khoản nên khách không phải gõ.",
            "Khi tiền vào tài khoản, SePay báo cho hệ thống; hệ thống tự khớp theo mã chuyển khoản và hóa đơn tự "
            "chuyển sang Hoàn tất.",
            "Khoản thiếu tiền, thừa tiền hoặc không khớp nằm ở tab Cần xử lý của Đối soát.",
        ],
        "notes": [
            "Việc kết nối SePay để tiền tự về do đội triển khai PosTax cấu hình cho cửa hàng; chủ cửa hàng không cần "
            "tự cấu hình.",
            "Tiền không tự về thường do khách tự gõ số tài khoản thay vì quét mã; khi đó nhập sao kê để bổ sung, hoặc "
            "liên hệ đội triển khai nếu nhiều giao dịch cùng không về.",
        ],
    },
}

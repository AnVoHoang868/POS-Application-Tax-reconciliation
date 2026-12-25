"""How-to steps for the assistant's `get_app_guide` tool, written against the Android screens (tab, card and button
names as the app shows them), so the model repeats steps instead of inventing buttons. Update a guide whenever its
screen changes; the tool adds the store's current state on top (data_tools._app_guide).

The eTax Mobile guides describe the tax office's app, so their labels come from published walkthroughs that agree with
each other: Báo Lào Cai 12/07/2026 (quoting a tax office), einvoice.vn 26/10/2026, sapo.vn 26/11 and 20/12/2026 (30% cut,
filing), Báo Hà Tĩnh 23/12/2026 (annual notice), meinvoice.vn 30/09/2026 (payment). Re-check them when that app changes.
"""
from __future__ import annotations

_ETAX_NOTES = [
    "eTax Mobile là ứng dụng của cơ quan thuế: PosTax chuẩn bị số liệu chứ không nộp thay, và tên nút có thể khác đôi "
    "chút theo phiên bản eTax Mobile.",
    "Muốn xem ảnh từng màn hình thì mở tờ khai trong PosTax rồi bấm Hướng dẫn kê khai trên eTax Mobile.",
]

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
            "Trong tờ khai, bấm Xuất tờ khai (Word) rồi Xuất tệp để lấy tệp theo đúng mẫu, Xuất Mẫu số 01 (giảm thuế "
            "TNCN) để lấy mẫu giảm, hoặc Xuất Excel đối chiếu để xem bảng đối chiếu số liệu.",
            "Sổ kế toán: phần mềm xuất Sổ doanh thu S1a-HKD (hộ chưa vượt 01 tỷ) và S2a-HKD (hộ nộp thuế theo tỷ lệ "
            "trên doanh thu) dạng Excel theo mẫu Thông tư 152/2025.",
        ],
        "notes": [
            "Tờ khai quyết toán Mẫu 02/CNKD-TNCN-QTT (phương pháp tính theo lợi nhuận) chưa được hỗ trợ; phần mềm chỉ "
            "tính theo tỷ lệ trên doanh thu.",
            "Bản nháp xuất ra có chữ NHÁP; chốt tờ khai trước khi xuất bản nộp. Cần có mạng để xuất tệp.",
            "Việc nộp hồ sơ cho cơ quan thuế làm trên eTax Mobile hoặc cổng thuế điện tử; phần mềm chỉ lập và ghi nhận "
            "đã nộp.",
        ],
    },
    "etax_mobile": {
        "title": "Khai và nộp thuế theo quý trên ứng dụng eTax Mobile (Mẫu 01/CNKD)",
        "steps": [
            "Trong PosTax, vào tab Xem thêm, chọn Kê khai thuế, mở tờ khai của quý cần nộp (chưa có thì bấm Lập tờ khai), "
            "bấm Chốt tờ khai, rồi bấm Xuất tờ khai (Word) và Xuất tệp. Tệp này có sẵn doanh thu của quý theo từng "
            "nhóm ngành để nhập vào eTax Mobile.",
            "Mở ứng dụng eTax Mobile, đăng nhập bằng VNeID hoặc tài khoản thuế điện tử. Chọn Hộ, cá nhân kinh doanh, chọn "
            "Chính thức, bấm Tiếp tục, rồi chọn Khai thuế.",
            "Chọn Kê khai đối với hộ, cá nhân kinh doanh (Doanh thu năm trên 1 tỷ đồng). Ở Kỳ kê khai chọn Quý, chọn đúng "
            "năm và quý cần khai, bấm Tiếp tục.",
            "Chọn đối tượng nộp thuế TNCN trên doanh thu tính thuế, bấm Tiếp tục. Chọn địa điểm kinh doanh, bấm Tiếp tục.",
            "Bấm Thêm ngành nghề kinh doanh, chọn nhóm ngành, nhập doanh thu tính thuế GTGT và doanh thu tính thuế TNCN "
            "theo tệp Word ở bước 1. Bán nhiều nhóm ngành thì thêm từng nhóm.",
            "Kiểm tra số thuế ứng dụng tự tính và phần trừ 01 tỷ đồng khi tính thuế TNCN. Hộ được giảm 30% thuế TNCN thì "
            "chọn Áp dụng phụ lục giảm thuế thu nhập cá nhân.",
            "Lần khai đầu tiên thì bấm Thêm số tài khoản để khai tài khoản ngân hàng dùng cho kinh doanh.",
            "Xem lại toàn bộ tờ khai, bấm Nộp tờ khai, nhập mã OTP rồi bấm Xác nhận. Khi hiện Nộp tờ khai thành công thì "
            "lưu lại mã hồ sơ.",
            "Nộp tiền: trên eTax Mobile vào Nộp thuế, chọn khoản cần nộp hoặc Nộp tất cả, bấm Tạo giấy nộp tiền, rồi nộp "
            "qua tài khoản ngân hàng đã liên kết hoặc tạo mã QR để trả bằng ứng dụng ngân hàng.",
            "Quay lại tờ khai trong PosTax, bấm Ghi nhận đã nộp, nhập ngày nộp và mã tiếp nhận.",
        ],
        "notes": [
            *_ETAX_NOTES,
            "Hạn nộp tiền thuế trùng với hạn nộp tờ khai.",
            "Hộ tính thuế TNCN theo lợi nhuận thì chọn đối tượng nộp thuế trên thu nhập tính thuế và khai thêm bảng kê "
            "hàng tồn kho, máy móc, thiết bị.",
            "Doanh thu năm từ 01 tỷ đồng trở xuống thì không khai theo quý: ở Khai thuế chọn Thông báo doanh thu (Doanh "
            "thu năm từ 1 tỷ trở xuống)/Tờ khai năm/Đề nghị hoàn.",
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

# The `etax_mobile` guide of a store at or under the threshold: another form with its own screens on eTax Mobile.
# `data_tools._app_guide` picks one of the two by the store's revenue group, so the model never has to choose.
ETAX_NOTICE_GUIDE: dict[str, object] = {
    "title": "Thông báo doanh thu năm trên ứng dụng eTax Mobile (Mẫu 01/TKN-CNKD)",
    "steps": [
        "Trong PosTax, vào tab Xem thêm, chọn Kê khai thuế, bấm Lập tờ khai và chọn Thông báo doanh thu năm "
        "(01/TKN-CNKD), bấm Chốt tờ khai, rồi bấm Xuất tờ khai (Word) và Xuất tệp. Tệp này có sẵn doanh thu cả năm theo "
        "từng nhóm ngành.",
        "Mở ứng dụng eTax Mobile, đăng nhập bằng VNeID hoặc tài khoản thuế điện tử. Chọn Hộ, cá nhân kinh doanh, chọn "
        "Chính thức, bấm Tiếp tục, rồi chọn Khai thuế.",
        "Chọn Thông báo doanh thu (Doanh thu năm từ 1 tỷ trở xuống)/Tờ khai năm/Đề nghị hoàn.",
        "Ở Kỳ tính thuế chọn năm cần thông báo. Ở Đối tượng kê khai chọn Hộ kinh doanh, hoặc hộ kinh doanh mới ra kinh "
        "doanh nếu mở trong năm, rồi điền thông tin hoạt động kinh doanh theo màn hình.",
        "Nhập doanh thu thực tế theo từng hoạt động kinh doanh như tệp Word ở bước 1. Ứng dụng yêu cầu số tài khoản ngân "
        "hàng thì khai tài khoản dùng cho kinh doanh.",
        "Kiểm tra lại, bấm Tiếp tục, chọn Nộp tờ khai, nhập mã OTP rồi xác nhận.",
        "Quay lại thông báo năm trong PosTax, bấm Ghi nhận đã nộp, nhập ngày nộp và mã tiếp nhận.",
    ],
    "notes": [
        *_ETAX_NOTES,
        "Hộ có doanh thu năm từ 01 tỷ đồng trở xuống không phải nộp thuế GTGT và thuế TNCN, nên không có bước nộp tiền.",
        "Trong năm đã lỡ nộp thuế mà cả năm không vượt 01 tỷ đồng thì đề nghị hoàn hoặc bù trừ số nộp thừa cũng ở mục này.",
        "Hộ mới ra kinh doanh trong 6 tháng đầu năm thông báo hai lần: 6 tháng đầu năm chậm nhất ngày 31/7, 6 tháng cuối "
        "năm chậm nhất ngày 31/01 năm sau.",
        "Khi doanh thu năm vượt 01 tỷ đồng thì khai theo quý từ quý vượt: ở Khai thuế chọn Kê khai đối với hộ, cá nhân "
        "kinh doanh (Doanh thu năm trên 1 tỷ đồng).",
    ],
}

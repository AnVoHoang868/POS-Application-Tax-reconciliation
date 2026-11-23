# Câu hỏi gửi SePay về tích hợp SePay eInvoice API v1

Kính gửi đội ngũ SePay,

Chúng tôi đang tích hợp SePay eInvoice API v1 vào phần mềm bán hàng cho hộ kinh doanh bán lẻ. Quá trình thử trên sandbox đã giải đáp được phần lớn thắc mắc kỹ thuật. Xin nhờ anh chị xác nhận 7 điểm dưới đây, vì kết quả ảnh hưởng đến việc đưa vào sử dụng thật. Xin cảm ơn anh chị.

## 1. Loại hóa đơn cho hộ kinh doanh bán lẻ trên 1 tỷ đồng

- **Ngữ cảnh:** Phần mềm bán hàng phát hành hóa đơn qua API v1 với ký hiệu dạng `C..T..` (hóa đơn có mã của cơ quan thuế), cho hộ kinh doanh bán trực tiếp cho người tiêu dùng.
- **Cần xác nhận:** (a) Hóa đơn `C..T..` qua API có đáp ứng nghĩa vụ của hộ kinh doanh doanh thu trên 1 tỷ đồng theo Nghị định 254/2026/NĐ-CP không, hay hộ phải dùng loại hóa đơn từ máy tính tiền (`C..M..`)? (b) Có phát hành được ký hiệu `C..M..` qua API không? (c) Mã của cơ quan thuế (`tax_authority_code`) của từng hóa đơn có trả qua API ở môi trường chính thức không, hay chỉ có trong tệp XML?

## 2. Cập nhật theo Nghị định 254/2026/NĐ-CP và Thông tư 91/2026/TT-BTC

- **Ngữ cảnh:** Trang tài liệu kỹ thuật của SePay eInvoice vẫn nhắc Nghị định 123 và Thông tư 78, trang giới thiệu nhắc Nghị định 70/2025.
- **Cần xác nhận:** SePay eInvoice đã cập nhật theo Nghị định 254/2026/NĐ-CP và Thông tư 91/2026/TT-BTC (có hiệu lực từ 01/7/2026) chưa? Nếu chưa, dự kiến khi nào, và có thay đổi nào về API hay về loại hóa đơn không?

## 3. Cách lấy mã số thuế của tài khoản

- **Ngữ cảnh:** Phần mềm cần bảo đảm khóa API người dùng nhập thuộc đúng hộ kinh doanh đã đăng ký. Hiện chúng tôi chỉ đọc được mã số thuế người bán trong tệp XML của hóa đơn đầu tiên đã phát hành (XML của hóa đơn nháp chưa có).
- **Cần xác nhận:** Có cách chính thức để lấy mã số thuế và tên người bán của tài khoản (hoặc của `provider-account`) trước khi phát hành hóa đơn đầu tiên không? Nếu không, việc đọc thẻ mã số thuế của khối người bán trong XML có ổn định, và định dạng có hậu tố địa điểm (10 chữ số, gạch nối, 3 chữ số) có luôn giữ như vậy không?

## 4. Một tài khoản nhiều mã số thuế và mô hình đối tác

- **Ngữ cảnh:** Mỗi hộ kinh doanh hiện tự đăng ký tài khoản SePay và nhập khóa API vào phần mềm của chúng tôi.
- **Cần xác nhận:** (a) Một tài khoản SePay eInvoice có gắn được nhiều mã số thuế không? (b) Có mô hình đối tác (một nền tảng quản lý nhiều hộ, tài khoản con, khóa API theo từng hộ, hỗ trợ đăng ký thay) không, và điều kiện tham gia là gì?

## 5. Thời gian cơ quan thuế duyệt đối với hộ kinh doanh

- **Ngữ cảnh:** Hộ kinh doanh mới đăng ký phải chờ cơ quan thuế duyệt (có `tax_authority_approved_date`) trước khi phát hành được hóa đơn.
- **Cần xác nhận:** Thời gian duyệt thông thường đối với hộ kinh doanh là bao lâu? Hồ sơ và chữ ký số cần những gì, và có ngày nộp đăng ký truy vấn được qua API không?

## 6. Hạn ngạch: điều chỉnh, thay thế và thời hạn gói

- **Ngữ cảnh:** Chúng tôi biết hóa đơn nháp không tốn hạn ngạch và sandbox không trừ hạn ngạch.
- **Cần xác nhận:** (a) Ở môi trường chính thức, hóa đơn điều chỉnh và hóa đơn thay thế có bị trừ hạn ngạch không? (b) Gói hóa đơn có thời hạn sử dụng không, và hạn ngạch còn lại có cộng dồn khi mua thêm gói không?

## 7. Giới hạn tần suất gọi API ở môi trường chính thức

- **Ngữ cảnh:** Trên sandbox, 60 yêu cầu tuần tự (khoảng 3 yêu cầu/giây) và 40 yêu cầu đồng thời đều thành công, không có mã 429 hay header giới hạn. Phần mềm của chúng tôi đang tự giới hạn 5 yêu cầu/giây cho mỗi tài khoản.
- **Cần xác nhận:** Môi trường chính thức có giới hạn tần suất (theo token, tài khoản hay địa chỉ IP) không? Nếu có, mức là bao nhiêu và có trả header `Retry-After` khi vượt không?

Rất mong nhận được phản hồi của anh chị. Xin chân thành cảm ơn.

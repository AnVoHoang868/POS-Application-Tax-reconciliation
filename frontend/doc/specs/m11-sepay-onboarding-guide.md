# M11: hướng dẫn đăng ký SePay và lấy khóa (bản nháp để duyệt)

Ngày 2026-11-25. Mục tiêu: người dùng chưa có tài khoản SePay đi từ "chưa kết nối" đến nhập được `client_id` và
`client_secret` mà không phải hỏi ai. Chỉ Android; backend không đổi (đã có `setup_status` và `setup_url`).

## 1. Giả định đã chốt (chủ dự án, 25/11/2026)
- Chỉ mô tả **môi trường thử nghiệm (Sandbox)** của SePay; hóa đơn không đi lên cơ quan thuế thật (G1).
- Không có bước xác minh số điện thoại.
- Không cần thêm tài khoản ngân hàng trên SePay để lấy khóa einvoice API.
- Các bước dưới đây lấy từ ảnh chụp thật ngày 25/11/2026 trên my.sepay.vn. SePay có thể đổi giao diện; khi đổi chỉ sửa chuỗi,
  không sửa logic.

## 2. Vị trí và điều kiện hiện
Nằm trong màn Kết nối SePay hiện có (`setup/`), phía trên phần nhập khóa, chỉ khi `setup_status = NOT_CONNECTED`
hoặc người dùng bấm "Xem hướng dẫn". Có nút **"Tôi đã có khóa, nhập luôn"** để thu gọn hướng dẫn. Khi `READY` thì ẩn;
`WAITING_TAX_APPROVAL`, `NEEDS_SELECTION`, `SUSPENDED` vẫn dùng thông báo hiện có, không hiện hướng dẫn này.

## 3. Năm bước
Thanh bước 1 đến 5, mỗi bước là một thẻ gập; chỉ một thẻ mở. Mỗi thẻ có: tiêu đề, 1 đến 2 câu, dòng "Bạn sẽ thấy",
minh họa vẽ tay (không dùng ảnh chụp SePay), nút hành động nếu có.

| # | Tiêu đề | Việc người dùng làm | Bạn sẽ thấy |
|---|---|---|---|
| 1 | Tạo tài khoản SePay | Bấm "Mở trang SePay" (mở bằng trình duyệt ngoài tới `setup_url`). Chọn **Đăng ký**, điền họ tên, số điện thoại, email, mật khẩu. Ở "Loại tài khoản" chọn **Cá nhân / Hộ kinh doanh**, tick đồng ý điều khoản, bấm Tạo tài khoản | Trang "Tạo tài khoản" |
| 2 | Đăng nhập SePay | Đăng nhập bằng email hoặc số điện thoại vừa tạo | Trang "Chào mừng trở lại", sau đó là Tổng quan. Bỏ qua lời mời "Thêm tài khoản ngân hàng" |
| 3 | Mở trang khóa API | Mở menu bên trái, mục **SEPAY EINVOICE**, chọn **API xuất hóa đơn điện tử** | Trang "Thông tin xác thực API" có hai tab Live và Sandbox |
| 4 | Sao chép khóa Sandbox | Chọn tab **Sandbox** (không phải Live). Bấm nút sao chép cạnh **Tên đăng nhập**, dán vào PosTax. Làm tương tự cho **Mật khẩu** | Trạng thái "Đang hoạt động" |
| 5 | Dán khóa vào PosTax | Dán vào hai ô phía dưới và bấm Kết nối | "Sẵn sàng phát hành", `client_id` hiện dạng che |

Ghi chú nên hiện cạnh bước 5: sau khi bán hàng, hóa đơn xuất hiện trong mục "Xuất hóa đơn điện tử" của SePay với nhãn **API**.

## 4. Tên gọi: phải nối hai bên
SePay gọi "Tên đăng nhập" và "Mật khẩu"; PosTax gọi `client_id` và `client_secret`.
- Nhãn ô nhập: "Tên đăng nhập SePay (client_id)" và "Mật khẩu SePay (client_secret)".
- Chú thích dưới ô thứ hai: "Không phải mật khẩu bạn dùng để đăng nhập SePay. Đây là mật khẩu API ở tab Sandbox."

## 5. Cảnh báo cần có
- Bước 4: "Chọn tab **Sandbox**. Khóa ở tab Live sẽ bị từ chối."
- Bước 4: "Đừng bấm **Làm mới mật khẩu** trừ khi cần: khóa cũ trong PosTax sẽ ngừng dùng được."
- Bước 5: "Khóa được mã hóa. Ứng dụng không hiển thị lại mật khẩu sau khi lưu."
- Đầu hướng dẫn: "Đây là môi trường thử nghiệm: hóa đơn không gửi lên cơ quan thuế."

## 6. Ô nhập khóa (cải thiện)
- Có nút **Dán** riêng cho từng ô; không tự đọc clipboard khi mở màn.
- Tự cắt khoảng trắng đầu cuối trước khi gửi (không cắt giữa chuỗi).
- Ô mật khẩu che ký tự, có nút hiện; xóa nội dung khi rời màn.
- Lỗi `EINVOICE_CREDENTIALS_INVALID`: "SePay từ chối khóa. Kiểm tra lại từng ký tự và chắc chắn bạn lấy ở tab Sandbox." Nút "Xem lại bước 4".
- Lỗi `EINVOICE_CREDENTIALS_REQUIRED`: nhắc điền đủ hai ô.

## 7. Chuỗi, mã và kiểm thử
- Chuỗi tiếng Việt trong `strings_m11_sepay.xml`, tiền tố `m11_guide_`. Không hardcode.
- Minh họa: Compose vẽ (khung điện thoại, vùng khoanh), không bitmap, không logo SePay, không có `client_id` thật.
- Trạng thái mở thẻ giữ trong ViewModel (State/Event); không lưu khóa ở bất kỳ đâu ngoài lần `PUT`.
- Test: hiện đúng theo `setup_status`; "Tôi đã có khóa" thu gọn; cắt khoảng trắng; ánh xạ lỗi sang câu hướng dẫn; xoay màn và chế độ tối.
- Không đổi hợp đồng API.

## 8. Chưa biết (không viết thành hướng dẫn)
- Đăng ký hóa đơn điện tử cho môi trường Live và chờ cơ quan thuế duyệt.
- Giao diện SePay cho tài khoản mới có đúng như ảnh không (ảnh chụp từ tài khoản đã có sẵn dữ liệu).
- Chính sách đổi khóa khi nhiều cửa hàng dùng chung một tài khoản SePay (backend trả `EINVOICE_PROVIDER_ACCOUNT_TAKEN`).

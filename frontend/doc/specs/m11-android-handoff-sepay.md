# M11: Android cần sửa để dùng SePay (bàn giao từ backend)

Ngày 2026-11-23. Backend đã xong và chạy được với **sandbox SePay**. Tất cả endpoint nằm dưới `/api/v1/tax/einvoices`,
bọc envelope chuẩn `{success, data, message, error{code, details}, request_id}`, tiền là số nguyên VNĐ (hóa đơn điều
chỉnh là số âm). Tài liệu này chỉ liệt kê phần **thay đổi hoặc mới** so với bản dùng MOCK.

## 1. Luồng nhập khóa (màn hình mới)
Mỗi cửa hàng tự nhập `client_id` và `client_secret` lấy từ SePay. Quyền: người quản lý thuế (`TaxManager`).

| Việc | Endpoint | Ghi chú |
|---|---|---|
| Xem trạng thái | `GET /registration` | Trả `setup_status` và các trường bên dưới |
| Nhập khóa | `PUT /registration/credentials` body `{client_id, client_secret}` | Backend kiểm tra với SePay **trước khi lưu**. Không bao giờ trả lại secret; chỉ có `client_id_masked` |
| Xóa khóa | `DELETE /registration/credentials` | |
| Chọn tài khoản, mẫu, ký hiệu | `POST /registration` body tùy chọn `{provider_account_id, template_code, invoice_series, seller_store_xid}` | Dùng khi `setup_status = NEEDS_SELECTION` |
| Danh sách tài khoản/mẫu | `GET /registration/provider-accounts` | Kèm `quota_remaining` |

`setup_status`: `NOT_CONNECTED`, `WAITING_TAX_APPROVAL`, `NEEDS_SELECTION`, `READY`, `SUSPENDED`, `REJECTED`.
- `NEEDS_SELECTION`: `PUT` trả luôn danh sách `accounts` (mỗi tài khoản có `templates[]`) để app cho chọn.
- `SUSPENDED`: đọc `suspended_reason` và `suspended_at`. Giá trị (đúng theo ràng buộc CSDL `einvoice.py` và `provider.py`):
  `QUOTA_EXHAUSTED` (hết hạn ngạch), `BILLING_UNPAID` (chưa thanh toán gói), `REGISTRATION_INCOMPLETE` (chưa hoàn tất đăng ký),
  `NOT_TAX_APPROVED` (chưa được cơ quan thuế duyệt), `INVALID_CREDENTIALS` (khóa sai hoặc bị thu hồi), `SERIES_EXPIRED`,
  `ACCOUNT_NOT_FOUND`, `TAX_CODE_MISMATCH` (MST trong hóa đơn đầu tiên khác MST của hồ sơ). Giá trị lạ phải rơi về thông điệp chung.
  (Bản đầu của tài liệu này ghi nhầm `QUOTA`; QA lượt 24/11 phát hiện, xem REPORT-M11-20261124.md, lỗi B1.)
- `setup_url` là liên kết tới trang SePay để người dùng tự đăng ký.

Lỗi: `EINVOICE_CREDENTIALS_INVALID` (422, SePay từ chối khóa), `EINVOICE_PROVIDER_ACCOUNT_TAKEN` (409, tài khoản đang gắn
cửa hàng khác), `EINVOICE_CREDENTIALS_REQUIRED` (422, chưa nhập khóa), `EINVOICE_PROVIDER_NOT_SEPAY` (422),
`EINVOICE_HTTPS_REQUIRED` (400, chỉ nhập khóa qua HTTPS).

## 2. Danh sách và chi tiết hóa đơn
`GET /` và `GET /{id}` có thêm các trường:
- `outbox_state`, `attempt`, `next_attempt_at`, `last_error`: trạng thái hàng đợi. Chi tiết có `outbox[]`.
- `provider_code`, `is_simulated` (true khi MOCK), `files_available`, `needs_adjustment`, `warning`.

`status` của hóa đơn vẫn chỉ có 4 giá trị: `PENDING`, `ISSUED`, `FAILED`, `CANCELLED`. Phần chi tiết hơn nằm ở `outbox_state`:
`PENDING`, `SENDING`, `POLLING` (đã gửi, đang chờ SePay trả kết quả), `UNKNOWN`, `DONE`, `DEAD`. Gợi ý hiển thị:
- `POLLING` → "Đang chờ SePay phát hành".
- `UNKNOWN` (kèm `error_code = OUTCOME_UNKNOWN`) → "Chưa xác nhận được kết quả". **Backend không tự gửi lại** để tránh
  phát hành trùng; nút Gửi lại bị từ chối bằng `EINVOICE_OUTCOME_UNKNOWN` (409).
- `FAILED` kèm `error_code = PROVIDER_FAILED` → SePay nhận rồi nhưng báo lỗi.

## 3. Gửi lại
`POST /{id}/retry` trả `{id, action}`. `action`: `NONE` (chưa làm gì), `DUE_NOW` (đưa lên gửi ngay), `REQUEUED` (tạo
lượt gửi mới), **`RECOVERED`** (tra cứu thấy SePay đã phát hành rồi: chỉ ghi nhận, không gửi lại; app nên báo "Đã phát hành").
Lỗi: `EINVOICE_RETRY_NOT_ALLOWED` (409), `EINVOICE_OUTCOME_UNKNOWN` (409), `EINVOICE_PROVIDER_UNAVAILABLE` (503).

### 3a. Lập hóa đơn thay thế
`POST /{id}/replace` body `{id: UUIDv7, buyer?: {type:"company"|"personal", name, contact_name?, tax_code?, phone?, address?, email?}}` trả chi tiết hóa đơn mới
(`kind = REPLACEMENT`, `original_id` = hóa đơn gốc). 201 khi tạo, 200 khi gửi lại cùng `id`. App giữ nguyên `id` tới khi thành công
để bấm lại sau khi mất mạng không tạo bản thứ hai. Lỗi: `EINVOICE_REPLACE_NOT_ALLOWED` (409), `EINVOICE_NOT_REGISTERED` (422),
`DUPLICATE_REQUEST` (409, cùng `id` khác nội dung: sinh `id` mới). Nút nằm ở chi tiết hóa đơn `ISSUED` loại bán hàng, cần `tax.manage`.

### 3b. Điều chỉnh thông tin người mua
`POST /{id}/adjust-info` body `{id: UUIDv7, buyer: {type:"company"|"personal", name, contact_name?, tax_code?, phone?, address?, email?}, note: string(1..200)}` trả chi tiết hóa đơn mới
(`kind = INFO_ADJUSTMENT`, `original_id` = hóa đơn gốc, số tiền 0). `buyer` là cả khối người mua đúng, không có chuyện bỏ trống. 201 khi tạo,
200 khi gửi lại cùng `id`. App giữ nguyên `id` tới khi thành công. Lỗi: `EINVOICE_ADJUST_NOT_ALLOWED` (409: chưa phát hành, không phải hóa đơn
gốc, đã có bản thay thế, hoặc đang có một điều chỉnh chờ), `EINVOICE_NOT_REGISTERED` (422), `DUPLICATE_REQUEST` (409). Thẻ nằm dưới thẻ "Liên kết"
ở chi tiết hóa đơn `ISSUED` loại gốc, cần `tax.manage`, đặt sau thẻ "Hóa đơn thay thế". Loại mới `INFO_ADJUSTMENT` hiện ở bộ lọc loại và chip loại.

Chi tiết hóa đơn (`GET /{id}`) trả thêm `buyer` (cùng dạng, bỏ trống khi bán cho khách lẻ), lấy từ chứng từ gửi gần nhất. Hai form
(thay thế và điều chỉnh thông tin) điền sẵn từ khối này khi mở lần đầu; có nút chọn Cá nhân hoặc Công ty. Công ty: tên công ty, tên người mua
(không bắt buộc), mã số thuế bắt buộc. Cá nhân: tên người mua bắt buộc, mã số thuế không bắt buộc nhưng nhập thì phải đúng 10 hoặc 13 chữ số.

## 4. Tải PDF/XML (mới)
`GET /{id}/files/{kind}` với `kind = pdf | xml`. Trả tệp nhị phân, `Content-Disposition: attachment`. Dùng Retrofit
`@Streaming`, gửi kèm token như mọi API khác (không mở link SePay trực tiếp). Lỗi `EINVOICE_FILE_UNAVAILABLE` (409) khi
hóa đơn chưa `ISSUED` hoặc là bản giả lập (MOCK). Chỉ hiện nút khi `files_available = true`.

## 5. Hạn ngạch (mới)
`GET /usage` → `{quota_remaining, checked_at}`. Sandbox không trừ hạn ngạch nên số này không đổi khi demo.

## 6. Đối chiếu (mới)
`GET /reconciliation?tax_year=&quarter=` → doanh thu POS so với tổng hóa đơn điện tử đã phát hành trong quý:
`pos_revenue`, `einvoice_total`, `difference` (hai trường sau là `null` khi danh sách bị cắt), `truncated`, `items[]`.
`items[].reason`: `NOT_ISSUED`, `ADJUSTMENT_NOT_ISSUED`, `PROVIDER_ONLY`, `AMOUNT_MISMATCH`, `LATE_ISSUED`
(SePay ghi ngày gửi, nên hóa đơn gửi trễ sang ngày sau sẽ mang nhãn "Lập trễ").

## 7. Hóa đơn bán chưa có hóa đơn điện tử
`GET /missing`: `items[].reason` có thêm **`OUTCOME_UNKNOWN`** bên cạnh `NO_EINVOICE`, `PENDING`, `FAILED`, `CANCELLED`.

## 8. Tờ khai: thay đổi nhỏ
`is_overdue` của tờ khai chỉ còn đúng với **bản mới nhất** của kỳ (chưa nộp và quá hạn). Bản bổ sung cũ đã bị thay thế
(`is_latest = false`) luôn trả `false`.

## 9. Việc Android không phải làm
Không lưu hay gửi `client_secret` ở nơi nào khác ngoài lần `PUT`. Không gọi trực tiếp SePay. Không tự tính trạng thái
phát hành từ `outbox_state`; `status` mới là nguồn sự thật.

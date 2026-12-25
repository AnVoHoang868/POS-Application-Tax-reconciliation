# ERD_1 — Nền tảng, sổ quỹ, thông báo, đối soát ngân hàng

Cách đọc chung cho cả 5 hình:

- Kiểu tiền là `bigint` (số nguyên VNĐ). Số lượng là `numeric(18,3)`. Thời gian là `timestamptz` (lưu UTC, hiển thị giờ Việt Nam). Cột `blob` trong ERD thực ra là **JSONB** trong PostgreSQL.
- `id` là UUIDv7. Với chứng từ (hóa đơn, phiếu nhập, phiếu chi...) `id` do **app sinh** để chống gửi trùng khi mạng chập chờn.
- `store_id` có ở hầu hết bảng: mỗi cửa hàng là một "người thuê" riêng, mọi truy vấn đều lọc theo nó để cửa hàng này không thấy dữ liệu cửa hàng khác.
- `created_at` / `updated_at`: thời điểm tạo / sửa gần nhất (nhật ký kỹ thuật).
- `request_hash`: mã băm SHA-256 của nội dung request. Cùng `id` + cùng hash = gửi lại, trả kết quả cũ; cùng `id` khác hash = lỗi `409 DUPLICATE_REQUEST`.
- Xóa mềm: `is_deleted` hoặc `deleted_at`, dòng vẫn còn để lịch sử cũ không mất tham chiếu.

---

## 1. `stores` — Cửa hàng (= một hộ kinh doanh)

Gốc của mô hình nhiều người thuê. Một cửa hàng = một hộ kinh doanh = một kho = một bộ sổ.

| Trường | Ý nghĩa |
|---|---|
| `id` | Khóa chính. |
| `name`, `phone`, `email`, `address` | Thông tin liên hệ in trên biên lai, hóa đơn. |
| `status` | `ACTIVE` / `INACTIVE` / `SUSPENDED`: cửa hàng có đang hoạt động không. |
| `tax_code` | Mã số thuế của hộ. Dùng cho tờ khai và đăng ký hóa đơn điện tử. |
| `business_type` | Loại hình kinh doanh (mô tả tự do). |
| `default_tax_category_code` | Nhóm tính thuế mặc định gán cho sản phẩm mới (xem `tax_categories`). |
| `tax_filing_period` | Kỳ khai thuế, mặc định `QUARTER` (quý). |
| `timezone` | Múi giờ, mặc định `Asia/Ho_Chi_Minh`. Ranh giới ngày/quý tính theo múi giờ này. |
| `webhook_key` | Khóa ngẫu nhiên duy nhất định tuyến webhook ngân hàng/SePay về đúng cửa hàng. |
| `webhook_secret_hash` | Băm của bí mật webhook (không lưu bí mật gốc). |
| `settings` | JSONB cấu hình cửa hàng: thời gian giữ hóa đơn chờ chuyển khoản, ngưỡng hoàn tiền cần duyệt, ngưỡng cận hạn, ánh xạ cột sao kê, định dạng mã chứng từ... Thêm cấu hình mới không cần đổi lược đồ. |

## 2. `users` — Người dùng (chủ, quản lý, nhân viên)

| Trường | Ý nghĩa |
|---|---|
| `store_id` | Người này thuộc cửa hàng nào. |
| `full_name` | Họ tên hiển thị. |
| `username` | Tên định danh nội bộ, duy nhất **trong cửa hàng** (chỉ xét người chưa xóa). |
| `phone` | Số điện thoại (không bắt buộc). |
| `email` | **Dùng để đăng nhập**, duy nhất toàn hệ thống (chỉ xét người chưa xóa). |
| `hashed_password` | Mật khẩu đã băm, không bao giờ lưu mật khẩu thô. |
| `avatar` | Đường dẫn ảnh đại diện. |
| `role` | `ADMIN` (chủ) / `MANAGER` / `STAFF`. Chỉ là nhóm quyền mặc định. |
| `status` | `ACTIVE` / `LOCKED` (bị khóa). |
| `permissions` | JSONB `{"grant":[...],"revoke":[...]}`: cờ quyền **cấp thêm / thu bớt** so với vai trò, để ADMIN "ủy quyền" từng người. Quyền thật kiểm theo cờ (`sale.create`, `product.write`...), không theo tên vai trò. |
| `must_change_password` | `true` thì bị buộc đổi mật khẩu trước khi dùng chức năng khác (tài khoản ADMIN vừa tạo cho nhân viên). |
| `token_version` | Số phiên bản của token. Khóa, đổi mật khẩu, đổi quyền thì **tăng số này**, mọi token cũ vô hiệu ngay (thay cho refresh token). |
| `failed_login_count` | Số lần đăng nhập sai liên tiếp. |
| `locked_until` | Khóa tạm đến lúc nào (sai nhiều lần). |
| `last_login_at` | Lần đăng nhập gần nhất. |
| `deleted_at` | Xóa mềm. |

## 3. `accounts` — Tài khoản quỹ (tiền mặt, ngân hàng, ví)

Nơi tiền "nằm". Mọi thu/chi của cửa hàng đều trỏ vào một tài khoản.

| Trường | Ý nghĩa |
|---|---|
| `name` | Tên hiển thị (duy nhất trong cửa hàng), ví dụ "Quỹ tiền mặt", "Vietcombank". |
| `account_type` | `CASH` / `BANK` / `E_WALLET`. |
| `bank_code`, `bank_name`, `branch` | Mã (dùng tạo VietQR), tên, chi nhánh ngân hàng. |
| `account_number` | Số tài khoản. Tài khoản BANK đang hoạt động là **duy nhất toàn hệ thống** (cặp `bank_code` + `account_number`) để webhook xác định đúng cửa hàng. |
| `account_holder` | Tên chủ tài khoản. |
| `opening_balance` | Số dư đầu (khi tạo). |
| `current_balance` | Số dư hiện tại = `opening_balance` + tổng `signed_amount` trong `account_transactions`. Là cache, sổ cái mới là gốc. |
| `allow_negative` | Có cho số dư âm không (mặc định không). |
| `fee_rate` | Tỷ lệ phí thu (ví dụ phí cà thẻ). |
| `closed_at` | Thời điểm đóng tài khoản. |
| `currency` | Tiền tệ, mặc định `VND`. |
| `is_default` | Tài khoản mặc định khi thu tiền. |
| `status` | `ACTIVE` / `INACTIVE` / `CLOSED`. |
| `description` | Ghi chú. |

## 4. `account_transactions` — Sổ cái tiền (chỉ thêm, không sửa)

Mỗi lần số dư đổi là **một dòng mới**. Đây là nguồn sự thật của số dư.

| Trường | Ý nghĩa |
|---|---|
| `account_id` | Tài khoản bị tác động. |
| `txn_type` | Loại: `OPENING` (số dư đầu), `ADJUSTMENT` (điều chỉnh), `TRANSFER_IN/OUT` (chuyển quỹ), `PAYMENT_IN` (khách trả), `REFUND_OUT` (hoàn khách), `EXPENSE_OUT` (chi), `INCOME_IN` (thu khác), `SUPPLIER_PAYMENT_OUT` (trả nợ NCC), `IMPORT_PAYMENT` (trả ngay khi nhập hàng), `IMPORT_CANCEL_REFUND` (hoàn khi hủy phiếu nhập). |
| `signed_amount` | Số tiền có dấu: dương là tiền vào, âm là tiền ra. |
| `balance_after` | Số dư tài khoản **sau** dòng này (để dựng sao kê nhanh). |
| `ref_type`, `ref_id` | Chứng từ gốc gây ra dòng này (hóa đơn, phiếu chi, phiếu nhập, chuyển quỹ...). Cặp này giúp truy ngược. |
| `note` | Ghi chú. |
| `created_by` | Người thao tác. |
| `occurred_at` | Thời điểm nghiệp vụ xảy ra (dùng để xếp sổ và tính kỳ). |

## 5. `device_tokens` — Mã thiết bị nhận thông báo đẩy (FCM)

Một người có thể có nhiều máy, mã đổi theo thời gian.

| Trường | Ý nghĩa |
|---|---|
| `user_id` | Người đăng nhập gần nhất trên máy này. |
| `token` | Mã FCM của lần cài app (duy nhất). |
| `device_id` | Mã máy do app tự sinh (trùng `X-Device-Id`). |
| `platform` | Nền tảng, hiện là `ANDROID`. |
| `app_version` | Phiên bản app. |
| `last_seen_at` | Lần cuối app báo mã này còn dùng (để dọn mã cũ). |

## 6. `notifications` — Thông báo (một dòng cho mỗi người nhận)

Dòng giữ luôn trạng thái đã đọc và trạng thái đẩy của đúng người đó, không cần bảng "đã đọc" riêng. Nội dung không chứa dữ liệu cá nhân (tên khách, SĐT, số tài khoản).

| Trường | Ý nghĩa |
|---|---|
| `user_id` | Người nhận. |
| `event_type` | Loại sự kiện (ví dụ cảnh báo ngưỡng thuế, đối soát lệch). |
| `entity_type`, `entity_id` | Đối tượng liên quan để mở đúng màn khi bấm vào. |
| `title`, `body` | Tiêu đề và nội dung hiển thị. |
| `data` | JSONB dữ liệu phụ cho app. |
| `dedupe_key` | Khóa chống thông báo trùng: một sự kiện chỉ thông báo một lần cho mỗi người. |
| `read_at` | Lúc đã đọc (rỗng = chưa đọc). |
| `push_state` | `PENDING` (chờ gửi) / `SENT` / `SKIPPED` (không đẩy vì chưa cấu hình FCM hoặc chưa có máy) / `FAILED` (hết số lần thử). |
| `push_attempts` | Số lần đã thử đẩy. |
| `next_attempt_at` | Lần thử đẩy kế tiếp (thử lại có giãn cách). |
| `pushed_at` | Lúc đẩy thành công. |

## 7. `bank_transactions` — Một dòng sao kê ngân hàng

Từ nhập tệp Excel/CSV, nhập tay hoặc webhook SePay. **Bản thân nó không làm đổi số dư** (số dư tài khoản chỉ đổi bằng chứng từ trong hệ thống).

| Trường | Ý nghĩa |
|---|---|
| `account_id` | Tài khoản ngân hàng của dòng sao kê. |
| `source_transaction_id` | Mã giao dịch do ngân hàng/nhà cung cấp cấp. Cặp (`account_id`, mã này) duy nhất: nhập lại cùng sao kê không tạo dòng thứ hai. |
| `transaction_time` | Thời điểm giao dịch thực tế theo ngân hàng. |
| `imported_at` | Thời điểm hệ thống nhận dòng này. |
| `amount` | Số tiền, **luôn dương**; chiều tiền nằm ở `transaction_type`. |
| `balance_after_txn` | Số dư theo sao kê (chỉ tham khảo). |
| `description` | Nội dung chuyển khoản (chứa `transfer_code` để khớp hóa đơn). |
| `transaction_type` | `CREDIT` (tiền vào, được đem đi khớp) / `DEBIT` (tiền ra, chỉ lưu). |
| `data_source` | `STATEMENT_IMPORT` / `MANUAL` / `WEBHOOK`. |
| `import_batch_id` | Mã lần nhập tệp (để xem/hoàn tác theo đợt). |
| `batch_seq` | Thứ tự trong tệp, dùng xếp các dòng cùng thời điểm (sao kê chỉ có ngày). |
| `raw_payload` | JSONB dòng gốc nguyên vẹn để đối chiếu khi có tranh chấp. |

## 8. `reconciliations` — Kết quả đối soát của một dòng tiền vào

Mỗi dòng `bank_transactions` (loại CREDIT) có đúng một kết quả hiện hành. Khớp với **khoản thanh toán** (`invoice_payments`), không phải tổng hóa đơn, nên chia thanh toán vẫn đối soát được.

| Trường | Ý nghĩa |
|---|---|
| `bank_transaction_id` | Dòng sao kê được đối soát (duy nhất). |
| `payment_id` | Khoản thanh toán chuyển khoản được ghép. Giữ lại cả khi `UNMATCHED` để biết ngữ cảnh. |
| `invoice_id` | Hóa đơn liên quan. |
| `reconciliation_time` | Lúc hệ thống đối soát. |
| `result` | `MATCHED` (khớp đúng) / `MANUAL_CONFIRMED` (khoản đã được xác nhận tay trước đó, không ghi sổ lần hai) / `UNDERPAID` (thiếu) / `OVERPAID` (thừa) / `UNMATCHED` (không tìm thấy khoản nào). |
| `expected_amount` | Số tiền lẽ ra phải về (theo khoản thanh toán). |
| `actual_amount` | Số tiền thực về (theo sao kê). |
| `difference_amount` | `actual - expected`: dương là thừa, âm là thiếu. |
| `discrepancy_reason` | Lý do lệch (ví dụ `EXPIRED_PAYMENT`: tiền về sau khi hóa đơn đã hết hạn). |
| `processing_status` | `UNHANDLED` (cần người xử lý) / `RESOLVED` (xong). |
| `resolution_action` | Cách xử lý: `MATCH_TO_PAYMENT` (ghép tay), `RECORD_OTHER_INCOME` (ghi thu khác), `REFUND_CUSTOMER` (hoàn khách), `COLLECT_REMAINDER` (thu nốt phần thiếu), `CLASSIFY_NON_REVENUE` (xếp loại không phải doanh thu). |
| `non_revenue_reason` | Nếu không phải doanh thu thì vì sao: `OWNER_CAPITAL` (vốn chủ), `LOAN` (vay), `INTERNAL_TRANSFER` (chuyển nội bộ), `SUPPLIER_REFUND` (NCC hoàn), `ALREADY_RECORDED` (đã ghi bằng chứng từ khác), `OTHER`. |
| `resolution_note` | Ghi chú người xử lý. |
| `expense_id` | Phiếu thu khác được tạo khi chọn `RECORD_OTHER_INCOME`. |
| `processed_by`, `processed_at` | Ai xử lý, lúc nào. |

## 9. `usage_counters` — Bộ đếm mức dùng theo kỳ

Khóa chính ghép 3 cột. Ví dụ đếm số lượt hỏi trợ lý AI trong tháng để áp hạn mức của gói.

| Trường | Ý nghĩa |
|---|---|
| `store_id` | Cửa hàng. |
| `metric` | Tên chỉ số, ví dụ `AI_QUERY`. |
| `period_key` | Kỳ đếm, ví dụ `2026-10` (theo giờ Việt Nam). |
| `value` | Giá trị đã dùng trong kỳ. |

---

### Lưu ý khi đối chiếu hình với code

- Các bảng bạn không đưa vào hình nhưng có trong code và liên quan: `store_subscriptions` (gói thuê bao), `bank_webhooks` (cấu hình webhook từng nhà cung cấp), `audit_logs` (nhật ký thao tác).

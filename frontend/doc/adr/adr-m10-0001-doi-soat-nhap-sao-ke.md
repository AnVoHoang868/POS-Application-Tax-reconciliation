# ADR-M10-0001: Kiến trúc M10 Đối soát ngân hàng bằng nhập sao kê Excel/CSV

- Trạng thái: **Chấp nhận (2026-11-03)**. Chủ dự án duyệt P-01..P-09 theo khuyến nghị ở mục 13, riêng **P-09 chọn phương án hoãn**: `OVERPAID` chỉ có `REFUND_CUSTOMER` và `RECORD_OTHER_INCOME` ở V1, không thêm cột `resolved_payment_id`. Việc duyệt không thay thế các điều kiện phát hành ở mục 9 và P-05 (M12 làm `ensure_feature`), và không xử lý P-1, P-2 (bí mật mặc định, cổng DB) mà security đã nêu.
- Bổ sung 2026-11-03 (chủ dự án chốt spec Q-M10-27): "số dư theo sao kê" lấy từ **lần nhập**, không tính theo từng `bank_transactions` (lược đồ không lưu thứ tự dòng). `bank_statement_imports.result_summary` phải chứa `statement_end_balance` và `statement_end_time` của lần nhập; dashboard (`GET /reconciliation/dashboard`) trả giá trị của lần nhập đã ghi gần nhất của mỗi tài khoản. Architect xác nhận cách tính "dòng cuối theo chuỗi số dư" khi vòng B bắt đầu.
- **Cập nhật 2026-11-03 (khớp triển khai sau các vòng A, B1, B2a, B2b, C):** mục 15 mới ghi từng điều chỉnh khi triển khai, lý do và hệ quả, kèm quyết định mới D-13..D-20 và điểm chờ duyệt P-10..P-15. D-01..D-12 và P-01..P-09 **giữ nguyên lời văn** để còn lịch sử; chỗ nào trong mục 1-14 mâu thuẫn mã đã được sửa tại chỗ và đánh dấu **[Đã sửa 2026-11-03, 15.x]**, nội dung cũ ghi lại trong mục 15. Gốc kiểm: mã nhánh `feature/m10` (chưa commit) ngày 2026-11-03.
- Trạng thái cũ: Đề xuất. Các quyết định D-01..D-12 đủ để Dev bắt đầu phần không phụ thuộc mục 13.
- Ngày: 2026-11-03. Tác giả: Solution Architect.
- Đầu vào: `frontend/doc/specs/m10-spec.md` (bản 0.2, quyết định chốt 2026-11-03 ở mục 2.3), `PROJECT_MODULES_ROADMAP.md` (RM) mục 2 và 6.10, `SYSTEM_SPECIFICATION.md` (SS) BR-REC-01..09, BR-SEC-04, `DATABASE_SPECIFICATION.md` (DB) mục 9; mã nguồn nhánh `feature/m10` (commit `3f274de`); mẫu ADR `adr-m9-0001-thu-chi-so-quy.md`.
- Thứ tự ưu tiên khi mâu thuẫn: quyết định chủ dự án 2026-11-03 > ADR này > spec BA > RM/SS/DB.
- Quyết định đã chốt, ADR không bàn lại: tên trường API và cột DB `snake_case`; không lưu `raw_payload`; số tài khoản đối tác lưu dạng che 4 số cuối, có lưu tên đối tác; không giữ tệp gốc; từ chối cả tệp khi sai chuỗi số dư hoặc sai số tài khoản; chuyển khoản nội bộ không tạo doanh thu, ADMIN chọn `IGNORE`; hai mẫu thật MB và VietinBank.

## Mục lục

1. [Hiện trạng đã kiểm](#1-hiện-trạng-đã-kiểm)
2. [Tóm tắt quyết định](#2-tóm-tắt-quyết-định)
3. [Ranh giới module và sơ đồ phụ thuộc](#3-ranh-giới-module-và-sơ-đồ-phụ-thuộc)
4. [Profile ngân hàng và đường ống đọc sao kê](#4-profile-ngân-hàng-và-đường-ống-đọc-sao-kê)
5. [Đọc tệp an toàn](#5-đọc-tệp-an-toàn)
6. [Lược đồ đích](#6-lược-đồ-đích)
7. [Idempotency theo `import_batch_id`](#7-idempotency-theo-import_batch_id)
8. [Ranh giới giao dịch và thứ tự khóa](#8-ranh-giới-giao-dịch-và-thứ-tự-khóa)
9. [Kế hoạch thay mã cũ và migration](#9-kế-hoạch-thay-mã-cũ-và-migration)
10. [Yêu cầu phi chức năng](#10-yêu-cầu-phi-chức-năng)
11. [Rủi ro](#11-rủi-ro)
12. [Phân việc](#12-phân-việc)
13. [Điểm cần chủ dự án duyệt](#13-điểm-cần-chủ-dự-án-duyệt)
14. [Chỗ spec lệch với mã và tài liệu khác](#14-chỗ-spec-lệch-với-mã-và-tài-liệu-khác)
15. [Điều chỉnh khi triển khai (2026-11-03)](#15-điều-chỉnh-khi-triển-khai-2026-11-03)

---

## 1. Hiện trạng đã kiểm

Chỉ đọc mã, không chạy DB. Mọi số đếm dữ liệu phải kiểm lại trên từng môi trường (mục 9.3).

> Ghi chú 2026-11-03: bảng dưới là hiện trạng **trước** M10 (commit `3f274de`), giữ làm lịch sử. Mọi mục "phải làm" ở đây đã được xử lý trong mã M10 (route cũ gỡ, `modules/webhooks` xóa, `BANK_MATCH` thêm, `ADMIN_ONLY` sửa, `ensure_feature` có bản tạm, `openpyxl`/`defusedxml` thêm). Hiện trạng sau triển khai: mục 15.

| Hạng mục | Kết quả kiểm | Hệ quả |
|---|---|---|
| `app/server.py` dòng 121-122 | `webhooks_router` và `reconciliation_router` cũ đang được gắn vào `/api/v1` | Hai route đang chạy, phải gỡ (mục 9.1) |
| `modules/reconciliation/controller.py` | `GET /reconciliation/ledgers`, `GET /reconciliation/exceptions`, `POST /reconciliation/exceptions/{id}/resolve` **không có dependency xác thực nào**, không lọc `store_id` | Ai cũng đọc và sửa được dữ liệu đối soát cũ của mọi cửa hàng khi biết URL. Lỗ hổng hiện hành, nặng hơn webhook (R-01) |
| `modules/webhooks/controller.py` | Bỏ qua xác thực khi `SEPAY_API_KEY` rỗng hoặc bằng `"test_sepay_api_key"`; `verify_sepay_token` so chuỗi bằng `==` (không thời gian cố định) | Trái BR-REC-07, BR-SEC-04 |
| `core/config.py`, `docker-compose.yml`, `.env.example` | `SEPAY_API_KEY = "test_sepay_api_key"`, `SEPAY_WEBHOOK_TOKEN = "test_sepay_token"` là giá trị mặc định; `docker-compose.yml` đặt đúng giá trị mặc định, nên bản chạy bằng compose đang **tắt xác thực webhook**. `JWT_SECRET_KEY` cũng có mặc định và không có chốt chặn khởi động theo `ENVIRONMENT` | Xóa mặc định SePay cùng M10; chốt JWT là việc chung của BR-SEC-04 (ngoài M10, ghi ở R-11) |
| `db/models/bank.py` | Đã có bảng `bank_transactions` **hình dạng cũ**: `bank_ref` unique toàn hệ thống, `gateway`, `account_number`, `transaction_type IN/OUT`, `status PENDING`, `raw_payload NOT NULL`, `store_id`/`account_id` NULL được | Không khớp DB mục 9. Thay bảng (mục 9.2) |
| `db/models/ledger.py` | `reconciliations` cũ (`id bigint`, nối `orders.id`, không có `payment_id`), `reconciliation_exceptions`, `settlement_ledgers` | `reconciliations`, `reconciliation_exceptions` thay/xóa. `settlement_ledgers` **đang được `modules/tax_compliance/service.py` đọc** (M11 cũ): M10 không đụng, để M11 xử lý |
| Migration | `90aba5456ba2`, `98820f0818ef`, `ccfd1969b614`, `e4b2d187cf92` tạo/sửa các bảng trên. Head hiện tại `k5a7c9e1f3b5` | Revision M10 nối sau `k5a7c9e1f3b5` |
| `services/ledger.py` | `lock_account` (FOR UPDATE, `populate_existing`), `post_transaction`, `next_document_code` | M10 **không gọi trực tiếp** `post_transaction`: mọi dòng sổ cái đi qua M5 (xác nhận khoản) hoặc M9 (thu khác) |
| `modules/pos/invoices.py::confirm_payment` | Gọi `ensure_writable`, khóa **hóa đơn** rồi mới khóa **tài khoản**; `_require_open` có thể tự hủy hóa đơn quá hạn và **`commit()` giữa chừng**; `_finish` cũng `commit()` | M10 **không được** gọi hàm này (vỡ "một giao dịch dữ liệu"). Cần hàm công khai mới của M5 (mục 3.2) |
| `modules/pos/payments.py::confirm_into_ledger` | Ghi `PAYMENT_IN`, đặt `status=CONFIRMED`, `confirmation_source`, `confirmed_at/by`. Không tự commit | Hàm mới của M5 dùng lại hàm này |
| `modules/pos/lifecycle.py::cancel_pending_invoice` | Khóa hóa đơn → sản phẩm → lô → tài khoản; khoản chờ hết hạn thành `EXPIRED` (không phải `CANCELLED`) | M10 không tự hủy hóa đơn quá hạn (mục 8.3) |
| `db/enum.py::ConfirmationSource` | Chỉ có `INSTANT`, `MANUAL`; DB có `BANK_MATCH` | Thêm `BANK_MATCH` (cột `varchar(20)`, không cần đổi lược đồ) |
| Mã chuyển khoản (`pos/identifiers.py`) | `PT` + 8 ký tự từ `ABCDEFGHJKLMNPQRSTUVWXYZ23456789` (10 ký tự); unique `(store_id, transfer_code)` | Biểu thức tìm mã cố định: `PT[A-HJ-NP-Z2-9]{8}` |
| `core/permissions.py` | `reconciliation.manage` có trong `ALL_FLAGS`, mặc định chỉ ADMIN, nhưng **không** nằm trong `ADMIN_ONLY` nên ADMIN cấp được cho MANAGER/STAFF qua `permission_overrides` | Trái SS 3.2 "chỉ ADMIN" (D-11) |
| Gói `BANK_RECONCILIATION` | Không có cơ chế tính năng theo gói trong mã (`StoreSubscription.plan_code` chỉ có `TRIAL`; không có `ENTITLEMENT_REQUIRED`) | M12 phải thêm `ensure_feature` (mục 3.2, R-07) |
| `modules/store/controller.py` | `SETTING_RULES` đã có `bank_import_mapping` (chỉ kiểm là `dict`) và `manual_confirm_review_hours` (mặc định 48). `PUT /store/settings` (cờ `user.manage`) ghi đè JSON theo kiểu đọc-sửa-ghi, không khóa | M10 sở hữu cấu trúc `bank_import_mapping`, ghi qua hàm M1 có khóa (D-02) |
| `requirements.txt` | **Không có** thư viện đọc xlsx (không có `openpyxl`, `pandas`); có `python-multipart`, `pillow` | Thêm `openpyxl`, `defusedxml` (D-03) |
| `modules/expenses/service.py::post_expense` | Hàm công khai cho M10, `commit=False`, khóa tài khoản → danh mục `FOR SHARE` → bộ đếm mã | Dùng cho `RECORD_OTHER_INCOME` |
| Test | `tests/conftest.py` dùng PostgreSQL thật qua `create_all`; `tests/reconciliation/test_reconciliation.py` kiểm webhook cũ | Xóa test cũ cùng route cũ; test khóa đồng thời chạy được trên PostgreSQL |

### 1.1. Rủi ro roadmap được đánh giá lại
| Rủi ro RM | Liên quan M10? | Đánh giá |
|---|---|---|
| Webhook đối soát cũ | **Có, trực tiếp** | Nặng hơn RM mô tả: ngoài webhook bỏ qua xác thực, ba route `/reconciliation/*` cũ không có xác thực. Gỡ ngay, không chờ M10 (mục 9.1, R-01) |
| Bí mật mặc định | Có | Xóa mặc định SePay. `JWT_SECRET_KEY` mặc định và chưa có chốt khởi động: ngoài phạm vi M10, ghi R-11 |
| `create_all` cạnh Alembic | Có | M10 thêm 3 bảng và xóa 2 bảng; migration phải nhận diện DB tạo bằng `create_all`, so lược đồ thủ công như M9 (mục 9.3) |
| Refresh token còn trường rỗng | Không | M10 dùng access token như các module khác |

---

## 2. Tóm tắt quyết định

| Mã | Câu hỏi | Quyết định | Phương án đã loại (lý do) |
|---|---|---|---|
> Ghi chú 2026-11-03: lời văn D-01..D-12 giữ nguyên. Điều chỉnh khi triển khai: D-02 (thứ tự chọn mapping ở `engine.choose_mapping`, 15.8 D-13; `PUT /store/settings` gộp nguyên tử, D-14), D-04 và D-05 (thứ tự thực tế: khóa hóa đơn **trước** mọi `INSERT`, `bank_statement_imports` ghi trước rồi cập nhật cuối, 15.3), D-06 (bước tra trùng chạy sau phân tích, 15.3.4), D-07 (vi phạm nhẹ khi đọc bảng `users`, 15.2), D-11 (đã làm, 15.8 D-15).

| D-01 | Đóng gói profile ngân hàng | **Profile là dữ liệu khai báo** (dataclass `frozen` trong mã nguồn, mỗi ngân hàng một tệp), chạy bởi **một bộ máy trích xuất chung**. Profile không chứa hàm. Bộ máy hiểu một tập tính năng đóng (mục 4.2). Thêm ngân hàng = thêm một tệp profile + fixture ẩn danh + test; không sửa bộ máy, không sửa thuật toán khớp. Cần tính năng bộ máy mới thì thêm vào bộ máy kèm test, mọi profile cũ phải xanh | Lớp con cho từng ngân hàng có `parse()` riêng (mỗi lớp tự đọc, tự chuẩn hóa, tự kiểm; kiểm số dư và chống trùng dễ lệch giữa ngân hàng; test phải nhân theo ngân hàng); profile JSON/YAML nạp lúc chạy hoặc lưu DB cho người dùng sửa (thêm bề mặt tấn công và kiểm dữ liệu, spec 6.3 đã chốt "cấu hình trong mã nguồn"; ADMIN đã có `GENERIC` để tự chọn cột) |
| D-02 | Quan hệ profile và cấu hình theo tài khoản | `Store.settings.bank_import_mapping` là `{ "<account_id>": {profile, columns?, date_formats?, amount_mode?, thousand_separator?, confirmed_at, confirmed_by} }`. Profile có tên (`MB`, `VIETINBANK`) chỉ lưu mã; `GENERIC` lưu ánh xạ cột theo **nhãn header** (không theo chữ cột). Thứ tự chọn khi nhập: `mapping` trong request > nhận diện chữ ký profile có tên > cấu hình đã lưu của tài khoản (chỉ khi không nhận diện được) > `422 IMPORT_MAPPING_REQUIRED`. Chỉ `PUT /reconciliation/import-mapping` ghi khóa này, qua hàm M1 mới `store_settings.set_nested(db, store_id, "bank_import_mapping", account_id, value)` cập nhật nguyên tử. Bỏ `bank_import_mapping` khỏi `SETTING_RULES` của `PUT /store/settings` | Cho `PUT /store/settings` tiếp tục ghi (chỉ kiểm `dict`, cấu hình hỏng chỉ lộ ra lúc nhập; cờ `user.manage` khác `reconciliation.manage`); bảng riêng `bank_import_mappings` (thêm bảng cho vài dòng mỗi cửa hàng; DB/RM đã chốt để trong `Store.settings`); M10 tự `UPDATE stores` (đọc/ghi bảng của M1, trái nguyên tắc ranh giới) |
| D-03 | Thư viện đọc tệp | `openpyxl>=3.1` (chế độ `read_only=True, data_only=True, keep_links=False, keep_vba=False`) + `defusedxml>=0.7` (openpyxl tự dùng khi có); CSV dùng `csv` thư viện chuẩn. Chốt an toàn ở mục 5. Không nhận `.xls` (BIFF) và `.xlsm` ở V1 | `pandas` (kéo theo numpy, nặng; tự suy kiểu làm hỏng ngày `dd/MM` và mã dài như `FT26159070560376` thành số thực; khó giới hạn số ô đọc); `python-calamine` (nhanh nhưng là gói nhị phân Rust, ít kiểm soát bước giải nén, chưa cần vì 5.000 dòng đọc kịp bằng openpyxl); `xlrd` cho `.xls` (định dạng cũ, chưa có mẫu thật nào là `.xls`); tự viết bộ đọc XML (tự làm lại phần đã có thư viện) |
| D-04 | Ranh giới giao dịch của một lần ghi | **Một giao dịch dữ liệu** gồm: khóa nhập theo tài khoản, ghi `bank_statement_imports`, ghi `bank_transactions`, chạy khớp, gọi `pos.bank_match.confirm_by_bank_match` cho từng khoản, ghi `reconciliations`, `audit`. Lỗi bất kỳ → rollback toàn bộ (AC-M10-11). `dry_run=true` chạy cùng mã đến hết bước khớp rồi **rollback** (không có lệnh ghi nào được commit, AC-M10-7) | Mỗi dòng một giao dịch (vỡ BR-REC-01, M10-R3); ghi `bank_transactions` một giao dịch rồi khớp ở giao dịch sau (có khoảng thời gian dữ liệu nửa vời, phải có trạng thái "đang khớp" và việc dọn dẹp) |
| D-05 | Khóa đồng thời và thứ tự khóa | (1) Khóa nhập theo tài khoản bằng **khóa tư vấn mức giao dịch** `pg_try_advisory_xact_lock(hashtextextended('m10:account:' \|\| account_id, 0))`; không lấy được → `409 IMPORT_IN_PROGRESS` ngay. (2) Thứ tự khóa dòng toàn hệ thống cho M10: dòng `reconciliations` của M10 (khi có) → **mọi** hóa đơn liên quan, theo `id` tăng dần → tài khoản (qua M5/M9). Không bao giờ khóa hóa đơn sau khi đã khóa tài khoản. Chi tiết mục 8 | `SELECT … FOR UPDATE` trên dòng `accounts` như spec 6.2 (không trả 409 mà chờ; chặn mọi lần bán hàng/xác nhận ghi sổ vào tài khoản đó suốt lần nhập; **ngược thứ tự** hóa đơn → tài khoản của M5 nên gây deadlock với `confirm_payment`, `cancel_pending`, hết hạn); `FOR UPDATE NOWAIT` trên `accounts` (báo `IMPORT_IN_PROGRESS` giả mỗi khi thu ngân đang ghi sổ vào tài khoản); bảng cờ "đang nhập" (phải dọn khi tiến trình chết) |
| D-06 | Idempotency `import_batch_id` | **Bảng mới `bank_statement_imports`** (`id` = `import_batch_id`, `request_hash`, `result_summary jsonb`, …). Gửi lại cùng `id`, cùng `request_hash` → trả `result_summary` đã lưu (200, `replayed: true`); khác `request_hash` → `409 DUPLICATE_REQUEST`. **Cần duyệt** vì DB ghi "không có bảng riêng" (mục 7, P-01) | Chỉ dựa `bank_transactions.import_batch_id` (lần nhập toàn dòng trùng không ghi dòng nào nên không còn dấu vết để trả "kết quả cũ" hay so nội dung; kết quả khớp lúc nhập bị đổi bởi `resolve` sau đó nên không dựng lại được); lưu tóm tắt vào `audit_logs` (dùng nhật ký làm kho chống lặp, không có ràng buộc unique nên hai request cùng id trên hai tài khoản khác nhau lọt qua; phải thêm chỉ mục một phần vào bảng nhật ký chung); cache trong bộ nhớ/Redis (mất khi khởi động lại, thêm hạ tầng) |
| D-07 | Ranh giới module | `modules/reconciliation` chỉ gọi: M5 `modules/pos/bank_match.py` (tệp mới, là bề mặt công khai duy nhất của M5 cho M10), M9 `ExpenseService.post_expense`, M1 (`AccountService` đọc, `store_settings`, `audit`, quyền), M12 (`ensure_writable`, `ensure_feature` mới). Không import model `InvoicePayment`, `Invoice`, `Account`, `Store` để truy vấn. M5/M9/M1 không import `reconciliation` | M10 truy vấn thẳng `invoice_payments` (nhanh hơn một chút nhưng mọi thay đổi của M5 làm vỡ M10 âm thầm; trái nguyên tắc 2); gọi `InvoiceService.confirm_payment` (tự commit, tự hủy hóa đơn, kiểm gói lặp) |
| D-08 | Lược đồ | Theo DB mục 9, **bỏ cột suy ra được**: `bank_transactions.status`, `created_at`, `raw_payload`; `reconciliations.invoice_id`, `difference_amount`. `Reconciliation` chỉ tạo cho dòng `CREDIT`. Enum dùng `varchar` + `CHECK` + `StrEnum` như mọi bảng hiện có. Chi tiết mục 6. **Cần duyệt** phần lệch DB (P-02) | Theo DB nguyên văn (lưu `status` ở hai nơi phải đồng bộ mỗi lần `resolve`; `difference_amount = actual − expected` và `invoice_id` suy từ `payment_id`); enum PostgreSQL (mã chưa dùng ở đâu, đổi giá trị cần `ALTER TYPE`) |
| D-09 | Khoản thanh toán thuộc tài khoản khác | Mã chuyển khoản tìm thấy nhưng `payment.account_id` khác tài khoản của sao kê → **không tự khớp**, `UNMATCHED` lý do `ACCOUNT_MISMATCH` | Vẫn khớp theo mã (ghi `PAYMENT_IN` vào tài khoản M5 đã chọn trong khi tiền thật về tài khoản khác: số dư sổ sách hai tài khoản đều sai) |
| D-10 | Hóa đơn đã quá hạn nhưng tác vụ nền chưa hủy | M10 **không tự hủy** hóa đơn; `confirm_by_bank_match` coi `pending_expires_at <= now` là hết hạn và trả `EXPIRED` không đổi gì; kết quả `UNMATCHED` lý do `EXPIRED_PAYMENT` (cùng kết quả với hóa đơn đã `CANCELLED`, BR-M10-17) | Gọi `expire_invoice_if_due` trong giao dịch nhập (khóa thêm sản phẩm, lô sau khi đã có thể giữ khóa tài khoản: ngược thứ tự với `checkout` sản phẩm → tài khoản, nguy cơ deadlock) |
| D-11 | `reconciliation.manage` chỉ ADMIN | Thêm `reconciliation.manage` vào `ADMIN_ONLY` trong `core/permissions.py`. `effective_permissions` đã trừ `ADMIN_ONLY` cho người không phải ADMIN, nên quyền được cấp trước đây tự hết hiệu lực. **Cần duyệt** (P-03) | Giữ cấp được (trái SS 3.2 và RM 6.10 "chỉ ADMIN"; MANAGER được cấp sẽ thấy dữ liệu cá nhân của bên thứ ba trong sao kê); kiểm tên vai trò trong router M10 (rải kiểm vai trò, đúng lỗi rò số dư đã gặp ở M1) |
| D-12 | Mã cũ | Gỡ ngay route webhook và route `/reconciliation/*` cũ khỏi `server.py`, xóa `modules/webhooks`, xóa mặc định SePay (bản vá riêng, **không chờ M10**). Migration M10 xóa `reconciliation_exceptions`, `reconciliations`, `bank_transactions` cũ sau khi kiểm/đổ dữ liệu; giữ `settlement_ledgers` cho M11. Chi tiết mục 9 | Giữ route cũ đến khi M10 xong (lỗ hổng không xác thực tồn tại thêm nhiều tuần); chuyển dữ liệu cũ sang bảng mới (dữ liệu webhook không xác thực được nguồn, nối `orders` chứ không nối khoản thanh toán, chứa `raw_payload` có dữ liệu cá nhân) |

---

## 3. Ranh giới module và sơ đồ phụ thuộc

### 3.1. Module `backend/app/modules/reconciliation/` (viết lại toàn bộ)

Sở hữu bảng: `bank_statement_imports`, `bank_transactions`, `reconciliations`; sở hữu cấu trúc khóa `Store.settings.bank_import_mapping` (lưu qua M1).

**[Đã sửa 2026-11-03, 15.1]** Cây tệp theo mã thực tế (bản kế hoạch cũ có `manual_entry.py` và thiếu sáu tệp, xem 15.1):

```
backend/app/modules/reconciliation/
  controller.py         # router /reconciliation và /bank-transactions; quyền -> gói -> chỉ đọc bằng dependency
  schemas.py            # request/response, extra="forbid"
  importer.py           # điều phối một lần nhập (dry-run và ghi), idempotency, cổng phân tích (mục 15.3, 15.4)
  settle.py             # bước khớp + khóa hóa đơn + xác nhận dùng chung cho nhập tệp, nhập tay, rematch
  txn_guard.py          # SET LOCAL timeout, khóa tư vấn theo tài khoản, ánh xạ lỗi DB -> lỗi API (15.5)
  manual.py             # POST /bank-transactions
  matching.py           # thuật toán khớp: hàm thuần, không I/O, không biết profile
  rules.py              # bảng 5.5: hành động hợp lệ theo kết quả (thuần, dùng chung resolve và queries)
  resolution.py         # POST /reconciliation/{id}/resolve
  rematch.py            # POST /reconciliation/rematch (theo lô, khóa toàn cửa hàng, 15.6)
  queries.py            # danh sách, chi tiết, gợi ý, dashboard, unverified-payments
  mapping.py            # GET/PUT import-mapping, kiểm cấu trúc bank_import_mapping
  upload_limit.py       # middleware ASGI chặn thân yêu cầu trước khi parse multipart (15.4)
  statement/
    reader.py           # đọc xlsx/csv an toàn -> lưới ô (mục 5, 15.4)
    engine.py           # bộ máy trích xuất chung + choose_mapping (D-13)
    analysis.py         # một lượt thuần: reader -> engine -> integrity -> normalize -> dedup
    normalize.py        # -> NormalizedRow (tiền, chiều, giờ VN->UTC, che số tài khoản)
    values.py           # đọc ngày, tiền, mã nguồn, che số tài khoản (hàm thuần)
    amount_modes.py     # 3 AmountMode và cột bắt buộc của từng kiểu
    integrity.py        # chuỗi số dư, tổng cuối kỳ, tổng phát sinh, số tài khoản, statement_end_balance
    dedup.py            # source_transaction_id: mã nguồn hoặc SHA-256 (BR-M10-04)
    issues.py           # mã lỗi dòng cố định
    errors.py           # nhà máy lỗi API của phần nhập (chỉ mã, số dòng, nhãn header)
    profiles/
      base.py           # dataclass BankProfile và các enum tính năng
      mb.py, vietinbank.py, generic.py
      __init__.py       # registry theo thứ tự nhận diện; get(code)
```

Phân lớp: `controller` → `importer`/`resolution`/`queries` (nghiệp vụ, giao dịch) → truy vấn SQLAlchemy trên bảng của M10 → `db/models/bank.py` (viết lại: `BankStatementImport`, `BankTransaction`) và `db/models/reconciliation.py` (mới: `Reconciliation`). Module nhỏ, không tách `repository.py` riêng (giống M9). Android: Screen → ViewModel (MVI) → UseCase → `ReconciliationRepository` (interface) → Retrofit; không Room (chỉ online, BR-POS-10).

### 3.2. Hàm công khai M10 cần (chủ sở hữu viết, M10 chỉ gọi)

**[Đã sửa 2026-11-03, 15.2]** Bảng dưới là hợp đồng **kế hoạch**. Năm dòng lệch mã: `collect_remainder` trả `CollectOutcome` (không phải `PaymentSnapshot`); `list_unverified_manual` có thêm `after`/`limit` theo khóa `(confirmed_at, id)`, trả `UnverifiedManual` và có thêm `count_unverified_manual`; `AccountService.get_in_store`/`AccountView` **chưa có**, mã dùng `AccountService.get(db, user, id)` trả ORM; `bank_balances` trả 4 phần tử `(id, name, status, current_balance)`; `store_settings` có thêm `merge`. Thêm `AccountService.names`, `exists_in_store`, `CategoryService.get_in_store`, `ensure_feature` bản tạm. Hợp đồng thực tế: bảng 15.2.

| Chủ | Hàm | Mới? | Hợp đồng |
|---|---|:---:|---|
| M5 | `pos/bank_match.py::PaymentSnapshot` | Mới | dataclass bất biến: `payment_id, invoice_id, invoice_code, account_id, method, amount, transfer_code, status, confirmation_source, confirmed_at, invoice_status, pending_expires_at, created_at` |
| M5 | `find_by_transfer_codes(db, store_id, codes) -> dict[str, PaymentSnapshot]` | Mới | Một truy vấn `transfer_code = ANY(:codes)`; không khóa |
| M5 | `lock_invoices_of(db, store_id, payment_ids) -> dict[uuid, PaymentSnapshot]` | Mới | Khóa `FOR UPDATE` mọi hóa đơn chứa các khoản, **theo `invoice_id` tăng dần**, `populate_existing`; trả ảnh chụp sau khóa |
| M5 | `confirm_by_bank_match(db, *, store_id, payment_id, actor_id, now) -> ConfirmOutcome` | Mới | Tiền điều kiện: hóa đơn đã khóa bởi `lock_invoices_of` trong cùng giao dịch (kiểm, sai thì lỗi lập trình). Kết quả: `CONFIRMED` (đã gọi `confirm_into_ledger(source=BANK_MATCH)` + `finish_if_paid` + `audit`), `ALREADY_CONFIRMED` (kèm `confirmation_source`), `EXPIRED` (đã `EXPIRED`/`CANCELLED` hoặc quá `pending_expires_at`, không đổi gì), `NOT_PENDING` (trạng thái khác). **Không commit, không `ensure_writable`, không hủy hóa đơn** |
| M5 | `collect_remainder(db, *, store_id, payment_id, received_amount, new_payment_id, actor_id, now) -> PaymentSnapshot` | Mới | `COLLECT_REMAINDER`: hủy khoản chờ cũ, tạo khoản `BANK_TRANSFER` đúng số đã nhận, xác nhận `BANK_MATCH`; phần thiếu chờ thu theo M5-R10. Chỉ khi hóa đơn `PENDING_PAYMENT`. Cùng tiền điều kiện khóa |
| M5 | `find_pending_suggestions(db, store_id, account_id, amount, before, limit=5)` | Mới | BR-M10-16: khoản `PENDING` chuyển khoản của tài khoản, lệch ≤ 1%, tạo trong 7 ngày trước `before` |
| M5 | `list_unverified_manual(db, store_id, confirmed_before, settled_payment_ids: Select, after, limit)` | Mới | M10-R9: khoản `CONFIRMED` + `MANUAL` trước mốc, `id NOT IN (settled_payment_ids)`; `settled_payment_ids` là `Select` M10 tự dựng trên bảng của mình. Mỗi module viết SQL trên bảng của mình |
| M5 | `get_snapshots(db, store_id, payment_ids)` | Mới | Chi tiết kết quả, không khóa |
| M5 | `ConfirmationSource.BANK_MATCH` | Mới | Giá trị enum |
| M9 | `ExpenseService.post_expense(db, actor, spec, commit=False)` | Có | `RECORD_OTHER_INCOME`; danh mục phải loại `OTHER_INCOME` |
| M1 | `AccountService.get_in_store(db, store_id, account_id) -> AccountView` | Mới | `id, account_type, account_number, status, name`; không khóa; không thuộc cửa hàng → `404` |
| M1 | `AccountService.bank_balances(db, store_id) -> list[(id, name, current_balance)]` | Mới | Dashboard (số dư sổ sách); người gọi là ADMIN |
| M1 | `services/store_settings.py::get(db, store_id)`, `set_nested(db, store_id, key, subkey, value)` | Mới | `set_nested` là một câu `UPDATE … SET settings = settings \|\| jsonb_build_object(key, coalesce(settings->key,'{}') \|\| jsonb_build_object(subkey, value))`: nguyên tử, không mất cập nhật song song |
| M1 | `services/audit.py::audit` | Có | Một bản ghi mỗi lần ghi nhập, mỗi `resolve`, mỗi lần đổi mapping |
| M1 | `core/permissions.py`: thêm `reconciliation.manage` vào `ADMIN_ONLY` | Sửa | D-11 |
| M12 | `services/subscription.py::ensure_writable` | Có | Dependency trên API ghi |
| M12 | `ensure_feature(db, store_id, "BANK_RECONCILIATION")` + dependency `require_feature(...)` | Mới | `403 ENTITLEMENT_REQUIRED`. M12 chưa có khái niệm tính năng theo gói (R-07) |

Thứ tự kiểm ở router (như M9): `401` → `403 AUTH_MUST_CHANGE_PASSWORD` → `403 PERMISSION_DENIED` (`reconciliation.manage`) → `403 ENTITLEMENT_REQUIRED` → `403 SUBSCRIPTION_READ_ONLY` (API ghi) → `400`/`413` dữ liệu → nghiệp vụ.

**[Đã sửa 2026-11-03, 15.4]** Riêng `POST /reconciliation/imports` có hai lớp chạy **trước** router: middleware `upload_limit` (`401 AUTH_TOKEN_INVALID` khi thiếu `Bearer`, `413 IMPORT_FILE_TOO_LARGE` khi thân > 5 MB + 64 KB) và nginx (`client_max_body_size 6m`, `429` khi vượt 30 yêu cầu/phút/IP). Sau router: `400` form → `404` tài khoản khác cửa hàng → `422 IMPORT_ACCOUNT_NOT_BANK` → `429 RATE_LIMITED` (cổng phân tích) → `413`/`422` nội dung tệp → idempotency → nghiệp vụ. `ensure_feature` áp cho **mọi** endpoint M10 (cả API đọc); xem trước (`dry_run=true`) cũng bị `SUBSCRIPTION_READ_ONLY` chặn (Q-M10-16).

### 3.3. Sơ đồ phụ thuộc (không chu trình)

```mermaid
graph TD
    M1["M1 accounts, ledger, store_settings, audit, permissions"]
    M12["M12 subscription: ensure_writable, ensure_feature"]
    M5["M5 pos (bank_match.py)"]
    M9["M9 expenses (post_expense)"]
    M10["M10 reconciliation"]
    M11["M11 bao cao thue"]
    M12 --> M1
    M5 --> M1
    M5 --> M12
    M9 --> M1
    M9 --> M12
    M10 --> M5
    M10 --> M9
    M10 --> M1
    M10 --> M12
    M11 -.->|"unverified / tom tat doi soat"| M10
```

**[Đã sửa 2026-11-03, 15.2]** Đồ thị trên vẫn đúng về hướng (không chu trình, đã kiểm `import` trong mã: `pos`, `expenses`, `accounts`, `services/*` không import `reconciliation`). Bổ sung: M10 → M9 gồm cả `CategoryService.get_in_store`; M10 → M1 gồm cả `services/ledger` (`utcnow`, `VN_TZ`, ngày VN); **chỗ lệch D-07**: `queries._user_names` của M10 đọc thẳng bảng `users` (M1), và `pos/bank_match.list_unverified_manual` (M5) nối bảng `accounts`, `users` (M1) để trả tên. Cả hai không tạo chu trình; đề xuất sửa ở 15.2.

Mũi tên A → B: A gọi B. RM mục 2 ghi M10 phụ thuộc M1, M5, M12; ADR thêm **M10 → M9** (do `RECORD_OTHER_INCOME`, M9 ADR 3.1 đã mở `post_expense` cho M10). M5, M9 không import `reconciliation`; kiểm bằng test import tĩnh (`grep` trong CI hoặc test đọc `sys.modules`).

---

## 4. Profile ngân hàng và đường ống đọc sao kê

### 4.1. Đường ống

```mermaid
flowchart LR
    F["Tệp (bytes, ≤ 5 MB)"] --> R["reader: lưới ô"]
    R --> P["chọn profile (D-02)"]
    P --> E["engine: StatementDraft"]
    E --> N["normalize: NormalizedTxn[]"]
    N --> I["integrity: số tài khoản, chuỗi số dư, tổng"]
    I --> D["dedup: source_transaction_id"]
    D --> M["matching (hàm thuần)"]
    M --> W["importer: ghi hoặc rollback"]
```

- `NormalizedTxn` là ranh giới: `transaction_time` (UTC), `amount > 0`, `transaction_type`, `balance_after_txn?`, `source_transaction_id`, `description` (đã cắt khoảng trắng, tối đa 1.000 ký tự), `counterparty_name?` (≤ 255), `counterparty_account_masked?`, `row_number`. `matching` chỉ nhận `NormalizedTxn` và `PaymentSnapshot`; không biết profile, không biết tệp. Khi có webhook (BR-REC-07), bộ nhận webhook sinh `NormalizedTxn` và dùng lại từ bước `dedup`.
- Che số tài khoản đối tác ở `normalize`, trước mọi bước khác: chỉ giữ 4 ký tự số cuối, dạng `******1234` (ít hơn 4 số thì `****` + các số có). Số đầy đủ không đi ra khỏi `normalize`.
- `invalid_rows[].reason` là **mã** cố định (`DATE_INVALID`, `AMOUNT_INVALID`, `BOTH_SIDES_SET`, `NO_AMOUNT`, `NO_DEDUP_KEY`, `DECIMAL_AMOUNT`, `TOO_LONG`…) kèm số dòng; app dịch sang tiếng Việt. Không bao giờ chép giá trị ô vào lỗi hay log.
- **[Đã sửa 2026-11-03, 15.4]** Theo quyết định chủ dự án 2026-11-03 (spec 0.3): dòng có **tiền** không đọc được (`AMOUNT_INVALID`, `BOTH_SIDES_SET`, `NO_AMOUNT`, …) làm **từ chối cả tệp** (`422 IMPORT_FILE_INVALID`, `reason = ROW_MONEY_UNREADABLE`, `details.rows = [{row, reason}]`); chỉ lỗi định dạng không chạm tiền mới nằm trong `invalid_rows` và bị bỏ dòng. Thứ tự thực tế trong `statement/analysis.py`: reader → engine (chọn mapping) → kiểm số tài khoản → normalize → dedup → kiểm chuỗi số dư và tổng; khác sơ đồ 4.1 ở chỗ dedup chạy trước kiểm số dư, không đổi kết quả. Kiểu dữ liệu ranh giới tên là `NormalizedRow` (bọc `NormalizedTxn` và danh sách lỗi dòng).

### 4.2. Dạng dữ liệu của profile

```python
@dataclass(frozen=True)
class BankProfile:
    code: str                              # "MB", "VIETINBANK", "GENERIC"
    provider: str                          # giá trị lưu vào bank_transactions.provider
    signatures: tuple[str, ...]            # chuỗi phải cùng xuất hiện trong 30 dòng đầu (so sau khi bỏ dấu, chữ hoa)
    header: HeaderSpec                     # nhãn bắt buộc để nhận dòng header; số dòng header phụ (song ngữ) cần bỏ qua
    columns: dict[Field, tuple[str, ...]]  # trường chuẩn → các nhãn header chấp nhận (bỏ dấu, chữ hoa)
    amount_mode: AmountMode                # DEBIT_CREDIT_COLUMNS | SIGNED | AMOUNT_WITH_DIRECTION
    direction_values: dict[str, TxnType]   # chỉ cho AMOUNT_WITH_DIRECTION
    date_formats: tuple[str, ...]          # thử theo thứ tự cho từng dòng; ô kiểu ngày của Excel nhận trực tiếp
    thousand_separator: str                # "," hoặc "."
    account_number: LabelRule | None       # nhãn + regex lấy số tài khoản trong câu (MB: "Tài khoản/ Account No"; VTB: "Tài khoản số: (\d+)")
    opening_balance: LabelRule | None      # nhãn + vị trí giá trị: SAME_CELL_REGEX | COLUMN_OF_SAME_ROW(col_field)
    closing_balance: LabelRule | None
    totals_row: LabelRule | None           # dòng tổng phát sinh: nhãn + cột nợ/có theo trường chuẩn
    footer_stop: tuple[str, ...]           # nhãn kết thúc vùng dữ liệu (dòng tổng, chữ ký)
```

- Tập tính năng của bộ máy là đóng: `AmountMode` 3 giá trị (spec 6.4), `LabelRule` 2 kiểu vị trí, tìm nhãn theo **chuỗi đã bỏ dấu và chữ hoa**, không theo ô cố định (spec 6.3 "theo vị trí tương đối với nhãn"). MB và VietinBank đều diễn đạt được bằng tập này (số tài khoản trong câu bằng regex; số dư đầu/cuối MB dạng câu → `SAME_CELL_REGEX`, VietinBank nhãn ở cột A số ở cột F → `COLUMN_OF_SAME_ROW`).
- `GENERIC`: `signatures` rỗng, `columns` lấy từ cấu hình đã lưu hoặc `mapping` trong request (ADMIN chọn nhãn header từ danh sách máy chủ trả về trong `details.headers` của `IMPORT_MAPPING_REQUIRED`; danh sách chỉ gồm **nhãn header**, không gồm giá trị dữ liệu). Không có `opening_balance`/`closing_balance`/`totals_row` → chỉ kiểm chuỗi số dư nếu có cột số dư; không có thì `balance_check = "SKIPPED"` (BR-M10-11).
- **[Đã sửa 2026-11-03, 15.8 D-13]** Cấu hình đã lưu được nạp bởi `mapping.load_saved_override` (bỏ qua và ghi cảnh báo nếu giá trị cũ không hợp lệ, không bao giờ tin); thứ tự chọn nằm ở một hàm `engine.choose_mapping`.
- Nhận diện: duyệt `PROFILES` theo thứ tự, profile đầu tiên có **đủ** mọi chuỗi trong `signatures` thắng. Hai profile cùng khớp là lỗi cấu hình, test registry phải chặn (mỗi fixture chỉ khớp đúng một profile).
- Dạng một cột có dấu và dạng cột chiều (spec 6.4) có trong bộ máy nhưng chưa có profile thật; chỉ bật cho `GENERIC` sau khi có tệp thật để test.

### 4.3. Thêm ngân hàng mới (AC-M10-16)
1. Tệp `profiles/<bank>.py` khai báo một `BankProfile`; thêm vào `PROFILES`.
2. Fixture ẩn danh `tests/reconciliation/fixtures/<bank>_anon.xlsx` (tên, số tài khoản, SĐT thay bằng giá trị giả; số tiền, số dư giữ nguyên để kiểm chuỗi).
3. Test: nhận diện đúng profile, số dòng, chuỗi số dư `PASSED`, sửa một số dư → `IMPORT_BALANCE_MISMATCH`, test registry không trùng chữ ký.
4. Không sửa `engine.py`, `matching.py`, `importer.py`. Nếu buộc phải sửa `engine.py` (tính năng mới), PR riêng, mọi fixture cũ phải xanh.

---

## 5. Đọc tệp an toàn

Thứ tự (mỗi bước chặn trước bước sau, không ghi gì):

| # | Chốt | Giá trị | Lỗi |
|---|---|---|---|
| 1 | Đọc `UploadFile` theo khối, dừng khi vượt | ≤ 5.242.880 byte (5 MB); proxy đặt `client_max_body_size 6m` | `413 IMPORT_FILE_TOO_LARGE` `{max_bytes}` |
| 2 | Nhận dạng theo **nội dung** (đuôi tệp, `Content-Type` chỉ là gợi ý) | ZIP `PK\x03\x04` → xlsx; `D0 CF 11 E0` (xls, xlsx mã hóa) → từ chối; còn lại thử CSV | `422 IMPORT_FILE_INVALID` `{reason: "UNSUPPORTED_FORMAT"}` |
| 3 | Kiểm ZIP bằng `zipfile` **trước khi** openpyxl giải nén | số mục ≤ 200; tổng `file_size` ≤ 50 MB; mỗi mục `file_size / max(compress_size,1)` ≤ 100; có `[Content_Types].xml` và `xl/workbook.xml`; có `xl/vbaProject.bin` hoặc content type `macroEnabled` → từ chối | `413` (vượt kích thước giải nén) / `422 {reason: "MACRO_NOT_ALLOWED" \| "NOT_XLSX"}` |
| 4 | `openpyxl.load_workbook(BytesIO, read_only=True, data_only=True, keep_links=False, keep_vba=False)`; chỉ trang tính đang hoạt động | không đánh giá công thức (ô công thức trả giá trị đã lưu; không có → ô rỗng → lỗi dòng nếu là ô bắt buộc); không tải liên kết ngoài; XML qua `defusedxml` (chặn XXE, billion laughs). Kiểm lúc khởi động `openpyxl.xml.DEFUSEDXML is True`, sai thì không khởi động | |
| 5 | Duyệt `iter_rows(max_col=30, values_only=True)`, đếm khi đọc | tối đa 5.300 dòng quét (5.000 dữ liệu + phần đầu/cuối); chuỗi ô ≤ 2.000 ký tự | vượt dòng → `413 {max_rows: 5000}`; ô quá dài → lỗi dòng `TOO_LONG` |
| 6 | CSV | giải mã `utf-8-sig` nghiêm ngặt (sai → `422 {reason: "ENCODING"}`); có byte NUL → từ chối; dấu phân cách chọn trong `, ; \t` theo dòng header; `csv.field_size_limit(10000)`; cùng giới hạn dòng/cột như xlsx; ô bắt đầu bằng `=`, `+`, `-`, `@` coi là chữ | |
| 7 | Chạy phân tích ngoài event loop | `run_in_threadpool`; tối đa 2 lần phân tích đồng thời mỗi tiến trình (`asyncio.Semaphore(2)`), lần thứ 3 chờ | |
| 8 | Không giữ tệp | chỉ giữ `bytes` trong bộ nhớ của request; đóng `UploadFile` (xóa tệp tạm của Starlette) trong `finally`; không ghi vào `MEDIA_DIR` | |
| 9 | Log | chỉ `import_batch_id`, `store_id`, `account_id`, số dòng, mã lỗi, thời gian; **không** tên tệp, nội dung, tên đối tác (spec mục 8, AC-M10-17) | |

`request_hash` (mục 7) tính trên SHA-256 của `bytes` tệp, nên mọi lần đọc đều đọc đủ tệp trước khi phân tích.

**[Đã sửa 2026-11-03, 15.4]** Bảng trên là kế hoạch. Khác biệt với mã:
- Bước 1: giới hạn kích thước chạy ở **ba lớp**: nginx `client_max_body_size 6m` cho riêng route nhập (cộng `limit_req` 30 yêu cầu/phút/IP, burst 10); middleware ASGI `upload_limit` chặn thân > 5.242.880 + 65.536 byte **trước khi** Starlette parse multipart (không có `Content-Length` thì đếm khi đọc), và trả `401` sớm khi thiếu `Authorization: Bearer`; trong controller đọc tối đa `MAX_FILE_BYTES + 1` byte.
- Bước 3: ngoài các chốt cũ, **mọi** phần `.xml` trong ZIP được kiểm trước openpyxl: trang tính ≤ 15 MB giải nén, `sharedStrings` ≤ 10 MB, phần XML khác ≤ 10 MB; `<dimension>` khai báo ≤ 5.300 dòng x 30 cột; đếm thẻ `<row>`/`<c>` (chấp nhận tiền tố namespace) để chặn `<dimension>` nói dối: ≤ 30 ô một dòng và ≤ 5.300 x 30 ô một phần. Phần trang tính nhận theo đường dẫn `xl/worksheets/*.xml` **hoặc** theo khai báo trong `[Content_Types].xml`.
- Bước 4: chỉ đọc trang tính đầu tiên (`worksheets[0]`), không phải "trang đang hoạt động". 300 dòng trống liên tiếp = hết trang.
- Bước 7: thay `asyncio.Semaphore(2)` bằng cổng có hàng chờ: tối đa 2 phân tích song song mỗi tiến trình, tối đa 4 chờ (thứ 5: `429 RATE_LIMITED {reason: IMPORT_QUEUE_FULL}`), mỗi cửa hàng 1 phân tích đang chạy hoặc chờ (`429 RATE_LIMITED {reason: IMPORT_STORE_BUSY}`), hết giờ 30 giây (`422 IMPORT_FILE_INVALID {reason: ANALYSIS_TIMEOUT}`; luồng không dừng được nên chỗ chỉ nhả khi luồng thật sự xong). Tệp chỉ được đọc **bên trong** chỗ phân tích.
- Bước 9: thêm `hide_parameters=True` cho engine SQLAlchemy và bộ lọc `log_redact` che `q` (15.8 D-18).

---

## 6. Lược đồ đích

Kiểu tiền `bigint` VND; thời điểm `timestamptz` UTC; enum `varchar` + `CHECK` + `StrEnum` ở `app/db/enum.py`. Tên cột `snake_case`, khóa chính tên `id` theo quy ước bảng hiện có (DB viết `bankTransactionId`; API trả `id`).

### 6.1. `bank_statement_imports` (mới, **cần duyệt**, D-06)
| Cột | Kiểu | Ràng buộc |
|---|---|---|
| `id` | `uuid` | PK; = `import_batch_id` máy khách gửi (UUIDv7) |
| `store_id` | `uuid` | NOT NULL, FK `stores.id` |
| `account_id` | `uuid` | NOT NULL, FK `accounts.id` |
| `profile_code` | `varchar(30)` | NOT NULL |
| `request_hash` | `varchar(64)` | NOT NULL; SHA-256 hex của JSON chuẩn hóa `{account_id, file_sha256, profile_code, mapping}` (`mapping` sắp khóa, `null` khi không gửi) |
| `result_summary` | `jsonb` | NOT NULL; đúng thân phản hồi spec 7.3 (`results`, không có `expected_results`); không chứa nội dung, tên đối tác. **[Đã sửa 2026-11-03, 15.7]** Có thêm `statement_end_balance` (trong thân phản hồi) và `statement_end_time` (chỉ lưu, giờ +07:00 của dòng cuối có số dư theo thứ tự tệp) cho Q-M10-27. Dòng được `INSERT` **đầu** giao dịch với `{}` rồi `UPDATE` cuối giao dịch (15.3) |
| `imported_by` | `uuid` | NOT NULL, FK `users.id` |
| `imported_at` | `timestamptz` | NOT NULL; mốc 2 của mọi dòng trong lần nhập |

Chỉ mục: PK; `ix_bank_imports_account_time (account_id, imported_at DESC)` phục vụ "lần nhập gần nhất" theo tài khoản và cảnh báo quá 7 ngày (Q-M10-10). `result_summary` **không** là dữ liệu suy ra: kết quả lúc nhập bị thay bởi `resolve` sau đó. Một lần nhập mà mọi dòng đều trùng vẫn có một dòng ở đây (không có cách nào khác để trả "kết quả cũ").

### 6.2. `bank_transactions` (thay bảng cũ)
| Cột | Kiểu | Ràng buộc |
|---|---|---|
| `id` | `uuid` | PK; UUIDv7 máy chủ sinh khi nhập tệp; `id` máy khách khi nhập tay |
| `store_id` | `uuid` | NOT NULL, FK |
| `account_id` | `uuid` | NOT NULL, FK; phải loại `BANK` (kiểm ở ứng dụng) |
| `source_transaction_id` | `varchar(255)` | NOT NULL; mã nguồn, `H:` + SHA-256 hex khi băm, `MANUAL-<id>` khi nhập tay không có mã |
| `provider` | `varchar(30)` | NOT NULL; `MB`, `VIETINBANK`, `GENERIC`, `MANUAL` |
| `transaction_time` | `timestamptz` | NOT NULL; mốc 1 (giờ VN trong tệp → UTC) |
| `imported_at` | `timestamptz` | NOT NULL; mốc 2 |
| `amount` | `bigint` | NOT NULL; `CHECK (amount BETWEEN 1 AND 10000000000000)` (= `MAX_MONEY_VND`) |
| `balance_after_txn` | `bigint` | NULL |
| `description` | `text` | NULL; ứng dụng chặn > 1.000 ký tự |
| `counterparty_name` | `varchar(255)` | NULL |
| `counterparty_account` | `varchar(50)` | NULL; `CHECK (counterparty_account ~ '^\*{4,}[0-9]{0,4}$')` (chỉ nhận dạng đã che) |
| `transaction_type` | `varchar(10)` | NOT NULL; `CHECK IN ('CREDIT','DEBIT')` |
| `data_source` | `varchar(20)` | NOT NULL; `CHECK IN ('STATEMENT_IMPORT','MANUAL')` (thêm `WEBHOOK` khi làm BR-REC-07) |
| `import_batch_id` | `uuid` | NULL, FK `bank_statement_imports.id`; `CHECK ((data_source = 'STATEMENT_IMPORT') = (import_batch_id IS NOT NULL))` |

Không có: `status` (suy từ `reconciliations`), `created_at` (= `imported_at`), `raw_payload` (đã chốt không lưu), ngày hạch toán (không dùng cho khớp).

Chỉ mục:
| Chỉ mục | Truy vấn |
|---|---|
| `uq_bank_txn_account_source` UNIQUE `(account_id, source_transaction_id)` | Chống trùng (I-M10-2), `INSERT … ON CONFLICT DO NOTHING` |
| `ix_bank_txn_store_time` `(store_id, transaction_time DESC, id DESC)` | `GET /bank-transactions` keyset, lọc ngày |
| `ix_bank_txn_account_time` `(account_id, transaction_time DESC)` | Lọc theo tài khoản. **[Đã sửa 2026-11-03, 15.7]** Không còn dùng cho "số dư theo sao kê" (Q-M10-27 lấy từ `bank_statement_imports.result_summary`) |
| `ix_bank_txn_import_batch` `(import_batch_id)` | Lọc theo lần nhập |

### 6.3. `reconciliations` (thay bảng cũ)
| Cột | Kiểu | Ràng buộc |
|---|---|---|
| `id` | `uuid` | PK, UUIDv7 |
| `store_id` | `uuid` | NOT NULL, FK |
| `bank_transaction_id` | `uuid` | NOT NULL, **UNIQUE**, FK (I-M10-1) |
| `payment_id` | `uuid` | NULL, FK `invoice_payments.id`; có giá trị cả khi `UNMATCHED` do `EXPIRED_PAYMENT`/`ACCOUNT_MISMATCH`/`NOT_PENDING` (để ADMIN mở khoản liên quan) |
| `reconciliation_time` | `timestamptz` | NOT NULL; mốc 3 |
| `result` | `varchar(20)` | NOT NULL; `CHECK IN ('MATCHED','UNDERPAID','OVERPAID','UNMATCHED','DUPLICATE','MANUAL_CONFIRMED')` |
| `discrepancy_reason` | `varchar(30)` | NULL; `CHECK IN ('NO_CODE','AMBIGUOUS_CODE','MULTIPLE_CODES','EXPIRED_PAYMENT','NOT_PENDING','ACCOUNT_MISMATCH','ALREADY_SETTLED')`; mã để app dịch (DB viết `text`) |
| `expected_amount` | `bigint` | NOT NULL DEFAULT 0 |
| `actual_amount` | `bigint` | NOT NULL |
| `processing_status` | `varchar(20)` | NOT NULL; `CHECK IN ('UNHANDLED','RESOLVED','IGNORED')`. `MATCHED`, `MANUAL_CONFIRMED` tạo với `RESOLVED` (không cần xử lý); còn lại `UNHANDLED` |
| `resolution_action` | `varchar(30)` | NULL; `CHECK IN ('MATCH_TO_PAYMENT','REFUND_CUSTOMER','RECORD_OTHER_INCOME','COLLECT_REMAINDER','IGNORE')` |
| `resolution_note` | `text` | NULL |
| `processed_by` | `uuid` | NULL, FK `users.id` |
| `processed_at` | `timestamptz` | NULL; mốc 4 |
| `updated_at` | `timestamptz` | NULL |

Ràng buộc: `ck_recon_resolution` = `(resolution_action IS NULL) = (processed_at IS NULL) AND (processed_at IS NULL) = (processed_by IS NULL) AND (processed_at IS NULL) = (resolution_note IS NULL)`; `ck_recon_note_len` = `resolution_note IS NULL OR char_length(btrim(resolution_note)) >= 5` (BR-M10-19).

Chỉ mục:
| Chỉ mục | Truy vấn |
|---|---|
| `uq_recon_bank_txn` UNIQUE `(bank_transaction_id)` | I-M10-1, nối từ giao dịch |
| `ix_recon_store_status` `(store_id, processing_status, result)` | `GET /reconciliation` lọc, dashboard đếm theo kết quả/trạng thái |
| `uq_recon_payment_settled` UNIQUE `(payment_id) WHERE result IN ('MATCHED','OVERPAID','MANUAL_CONFIRMED')` | Chốt cuối của I-M10-5 (một khoản chỉ được một giao dịch xác nhận); đồng thời phục vụ `list_unverified_manual` (`NOT IN` các khoản đã khớp) |

Không có: `invoice_id` (suy từ `payment_id` qua M5), `difference_amount` (= `actual − expected`, API tính khi trả), `created_at` (= `reconciliation_time`). Không có bảng lịch sử riêng: mọi thay đổi `result`/`processing_status` do `resolve` ghi `audit()` với `before_data`/`after_data`.

`Reconciliation` chỉ tạo cho dòng `CREDIT`. Dòng `DEBIT` chỉ lưu (BR-REC-04), không có kết quả đối soát (I-M10-1 hiểu là "mỗi giao dịch tiền vào có đúng một kết quả hiện hành"). `DUPLICATE` giữ trong `CHECK` cho nguồn webhook sau này; V1 không ghi dòng trùng nên không sinh `DUPLICATE`.

### 6.4. Bất biến QA kiểm bằng SQL
- I-M10-a: mỗi `bank_transactions` `CREDIT` có đúng 1 `reconciliations`; `DEBIT` có 0.
- I-M10-b: mỗi `reconciliations` `MATCHED`/`OVERPAID` có khoản `payment_id` `CONFIRMED` với `confirmation_source='BANK_MATCH'` **hoặc** đã `REFUNDED` sau đó do hủy đơn. **[Đã sửa 2026-11-03, 15.7]** Nới: `OVERPAID` còn được phép trên khoản `CONFIRMED` + `MANUAL` (BR-M10-14, AC-M10-3: khoản đã xác nhận tay, sao kê về nhiều hơn); `MANUAL_CONFIRMED` có khoản `CONFIRMED` + `MANUAL` (hoặc `REFUNDED`).
- I-M10-c: số dòng `account_transactions` `ref_type='INVOICE'`, `txn_type='PAYMENT_IN'` sinh trong lần nhập = số kết quả `MATCHED` + `OVERPAID` của lần nhập (không có dòng sổ cái cho `MANUAL_CONFIRMED`, `UNDERPAID`, `UNMATCHED`, `DEBIT`). **[Đã sửa 2026-11-03, 15.7]** Đếm theo **khoản `BANK_MATCH`**: chỉ `MATCHED`/`OVERPAID` có khoản `confirmation_source='BANK_MATCH'` sinh đúng 1 dòng `PAYMENT_IN` bằng `payment_amount`; `OVERPAID`/`UNDERPAID` trên khoản `MANUAL` không sinh dòng nào.
- I-M10-d: `counterparty_account` không có chuỗi ≥ 5 chữ số liền nhau.
- **[Thêm 2026-11-03, 15.7]** Bộ bất biến đầy đủ, chạy được bằng SQL: `backend/tests/reconciliation/invariants.sql` (I-M10-a1, a2, 2, 5, 7, 9, b, b2, c, c2, d, e, f, g, h, i, j, k, l, I-05a, I-05b). Bảng 6.4 chỉ còn là tóm tắt; tệp SQL là nguồn chuẩn.

---

## 7. Idempotency theo `import_batch_id`

Áp cho `dry_run=false`. `dry_run=true` không ghi gì nên luôn chạy lại, trừ khi `import_batch_id` đã được ghi (bước 2).

1. Đọc tệp, tính `file_sha256`, chọn profile, tính `request_hash` (chưa phân tích dòng).
2. Tra `bank_statement_imports` theo `id` (không khóa). Có:
   - `store_id` khác cửa hàng người gọi → `409 DUPLICATE_REQUEST` (không lộ gì về cửa hàng kia).
   - cùng `request_hash` → `200`, trả `result_summary` + `replayed: true`, `dry_run: false` (kể cả khi request là `dry_run=true`: máy khách biết lần nhập đã ghi).
   - khác `request_hash` → `409 DUPLICATE_REQUEST` `{import_batch_id}`.
3. Không có: lấy khóa tư vấn của tài khoản (D-05), **tra lại** bước 2 khi đang giữ khóa (request cùng id cùng tài khoản đến sau sẽ thấy dòng đã ghi).
4. Chạy toàn bộ, `INSERT bank_statement_imports` cuối giao dịch. Hai request cùng id trên **hai tài khoản khác nhau** (không chung khóa tư vấn) → request sau vi phạm PK → rollback → tra lại → trả theo bước 2.
5. Lần ghi thất bại (422 số dư, sai tài khoản, lỗi giữa chừng) không để lại dòng nào, nên gửi lại cùng `import_batch_id` với tệp đã sửa được chấp nhận như lần đầu.

**[Đã sửa 2026-11-03, 15.3.4]** Hai bước lệch mã:
- Bước 1: mã chạy **toàn bộ phân tích** (đọc, trích, chuẩn hóa, kiểm toàn vẹn) rồi mới tính `request_hash` và tra bước 2, vì `profile_code` chỉ biết sau khi trích. Hệ quả: gửi lại một lần nhập đã ghi vẫn tốn một chỗ phân tích (có thể nhận `429`); tệp gửi lại mà nay sai toàn vẹn sẽ nhận `422` thay vì kết quả cũ (cùng tệp thì không xảy ra).
- Bước 4: `bank_statement_imports` được `INSERT` (`flush`) **ngay sau khi khóa hóa đơn**, trước `bank_transactions`, vì `bank_transactions.import_batch_id` là FK không hoãn được; `result_summary` ghi `{}` rồi `UPDATE` cuối giao dịch. Vi phạm PK `bank_statement_imports_pkey` (cùng id, hai tài khoản) vì thế xảy ra sớm; xử lý như cũ: rollback, tra lại, trả theo bước 2. Hành vi quan sát được không đổi (tất cả hoặc không).

Lần ghi chạy lại toàn bộ đọc và khớp (máy chủ không giữ kết quả dry-run vì không giữ tệp). Kết quả khi ghi có thể khác dry-run nếu trong khoảng giữa có khoản được xác nhận tay hoặc hết hạn; phản hồi khi ghi (`results`) là số thật. App hiển thị số của phản hồi ghi, không hiển thị lại số dry-run.

`POST /bank-transactions` (nhập tay) idempotent theo `id` (PK `bank_transactions`): tra trước, tra lại sau khóa tư vấn, bắt vi phạm PK; "cùng nội dung" so trực tiếp `account_id, transaction_time, amount, transaction_type, description` đã chuẩn hóa với dòng đã lưu (như M9 D-18, không cần `request_hash`); khác → `409 DUPLICATE_REQUEST`. Trùng `(account_id, source_transaction_id)` với dòng khác `id` → `409 DUPLICATE_REQUEST` `{reason: "SOURCE_ID_EXISTS"}`.

---

## 8. Ranh giới giao dịch và thứ tự khóa

### 8.1. Thứ tự khóa toàn hệ thống liên quan đến M10

| Bậc | Tài nguyên | Ai khóa |
|:---:|---|---|
| 0 | Khóa tư vấn `m10:account:<account_id>` (mức giao dịch, thử không chờ) | M10 nhập tệp, nhập tay, `rematch` |
| 1 | Dòng `reconciliations` (theo `id` tăng dần khi nhiều dòng) | M10 `resolve`, `rematch` |
| 2 | Dòng `invoices` (theo `id` tăng dần) | M5 `lock_invoices_of`; M5, M8 tự khóa ở luồng riêng |
| 3 | `products`, `product_batches` | M5 checkout, hủy/hết hạn; **M10 không bao giờ chạm** |
| 4 | Dòng `accounts` (theo `id` tăng dần) | `ledger.lock_account` qua M5 `confirm_into_ledger`, M9 `post_expense`. **[Đã sửa 2026-11-03, 15.3]** Cũng gồm khóa `FOR KEY SHARE` mà PostgreSQL tự lấy trên dòng `accounts` khi `INSERT` vào `bank_transactions` hoặc `bank_statement_imports` (khóa ngoại `account_id`). Vì vậy mọi `INSERT` của M10 là thao tác bậc 4, phải đứng **sau** khóa hóa đơn |
| 5 | `expense_categories` `FOR SHARE`, `document_sequences` | M9 |

Quy tắc: trong một giao dịch chỉ đi từ bậc nhỏ đến bậc lớn. Khớp với mã hiện có: M5 `confirm_payment`/`cancel_pending` (hóa đơn → … → tài khoản), M8 (hóa đơn → phiếu trả → tài khoản), M9 (tài khoản → danh mục → bộ đếm), checkout (sản phẩm → lô → tài khoản).

`SET LOCAL lock_timeout = '5s'` và `SET LOCAL statement_timeout = '60s'` đầu giao dịch ghi của M10. Hết `lock_timeout` (thu ngân đang giữ hóa đơn quá lâu) → rollback → `409 IMPORT_IN_PROGRESS` `{reason: "LOCK_TIMEOUT"}`, app hiện "thử lại". **[Đã sửa 2026-11-03, 15.5]** Ánh xạ đầy đủ các lỗi DB khác (hết `statement_timeout`, deadlock, serialization, unique, FK) và mã riêng của `resolve`: bảng 15.5.

### 8.2. Một lần ghi sao kê (`dry_run=false`)

**[Đã sửa 2026-11-03, 15.3]** Sơ đồ bản trước đặt `INSERT bank_transactions` **trước** bước khớp và khóa hóa đơn, và `INSERT bank_statement_imports` ở cuối. Cả hai sai so với mã và bản đầu có thể gây deadlock (lý do ở 15.3.1). Sơ đồ dưới là thứ tự thực tế:

```mermaid
sequenceDiagram
    autonumber
    participant App as App ADMIN
    participant N as nginx + upload_limit
    participant C as controller
    participant I as importer (M10)
    participant S as settle (M10)
    participant DB as PostgreSQL
    participant P as pos.bank_match (M5)
    App->>N: POST /reconciliation/imports (multipart)
    N->>N: nginx 6m, 30 yêu cầu/phút/IP. Middleware: thiếu Bearer thì 401, thân vượt 5 MB + 64 KB thì 413
    N->>C: chuyển tiếp
    C->>C: quyền, gói, chỉ đọc, mapping tối đa 8 KB
    C->>I: preview(request)
    I->>DB: AccountService.get (404, hoặc 422 nếu không phải BANK), đọc mapping đã lưu
    I->>I: cổng phân tích (2 song song, 4 chờ, 1 mỗi cửa hàng, 30 s), đọc tệp, analysis trong threadpool
    Note over I: lỗi tệp, số tài khoản, chuỗi số dư: 413 hoặc 422, chưa mở giao dịch ghi
    I->>DB: tra bank_statement_imports(id), trùng thì trả kết quả cũ hoặc 409
    I->>DB: SET LOCAL lock_timeout 5s, statement_timeout 60s
    I->>DB: pg_try_advisory_xact_lock(m10:account:id) [bậc 0], không được thì 409 IMPORT_IN_PROGRESS
    I->>DB: tra lại bank_statement_imports(id)
    I->>DB: SELECT source_transaction_id = ANY (lô 1.000): dòng đã có
    I->>S: decide_and_lock(các dòng mới)
    S->>P: find_by_transfer_codes (không khóa)
    S->>S: match_lines lần 1
    S->>P: lock_invoices_of: hóa đơn FOR UPDATE theo id tăng dần [bậc 2]
    S->>S: match_lines lần 2 trên ảnh chụp sau khóa
    I->>DB: INSERT bank_statement_imports với result_summary rỗng [FK lấy FOR KEY SHARE trên accounts, bậc 4]
    I->>DB: INSERT bank_transactions ON CONFLICT DO NOTHING RETURNING (lô 500)
    Note over I: dòng không được RETURNING thì bỏ quyết định của nó
    I->>S: confirm_all(các quyết định)
    loop từng dòng MATCHED hoặc OVERPAID theo transaction_time
        S->>P: confirm_by_bank_match: lock_account FOR UPDATE [bậc 4], ghi PAYMENT_IN
    end
    S->>DB: khoản MANUAL bị nêu hai lần thì dòng sau thành ALREADY_SETTLED
    I->>DB: INSERT reconciliations (mọi dòng CREDIT mới)
    I->>DB: UPDATE bank_statement_imports.result_summary, audit()
    I->>DB: COMMIT
    I-->>App: 200 results
```

Chi tiết:
- Bước kiểm toàn vẹn (số tài khoản BR-M10-03, chuỗi số dư BR-M10-09, tổng BR-M10-10) chạy **trước** khi mở giao dịch ghi: tệp sai bị từ chối mà không giữ khóa nào.
- `matching` chạy trên ảnh chụp không khóa để biết khoản nào cần khóa; sau `lock_invoices_of`, kết quả được **tính lại** trên ảnh chụp sau khóa (khoản có thể vừa được xác nhận tay hoặc hủy). Không khóa lại hóa đơn mới phát sinh trong vòng lặp; một dòng mà ảnh chụp sau khóa đổi sang khoản chưa khóa → `UNMATCHED NOT_PENDING`, ADMIN `rematch` sau.
- **[Đã sửa 2026-11-03, 15.3]** Bước khớp và khóa hóa đơn chạy trên các dòng **chưa có** trong DB (tra bằng `SELECT … = ANY`, ổn định vì đang giữ khóa tư vấn), **trước** mọi `INSERT`. Sau `INSERT … ON CONFLICT DO NOTHING`, quyết định của dòng không được `RETURNING` (chỉ xảy ra khi có người ghi song song không qua khóa tư vấn) bị bỏ. `confirm_all` có thêm bước `_drop_double_settlement`: khoản `MANUAL` bị hai giao dịch ngân hàng cùng nêu thì giao dịch sau thành `UNMATCHED ALREADY_SETTLED` thay vì vỡ `uq_recon_payment_settled`.
- I-M10-5 trong cùng lần nhập: `matching` giữ tập `payment_id` đã dùng; dòng thứ hai cùng mã → `UNMATCHED ALREADY_SETTLED`. Giữa các lần nhập: `confirm_by_bank_match` trả `ALREADY_CONFIRMED` (nguồn `BANK_MATCH`) → `UNMATCHED ALREADY_SETTLED`; nguồn `MANUAL` → `MANUAL_CONFIRMED` (hoặc `UNDERPAID`/`OVERPAID` nếu lệch tiền, BR-M10-14), không thêm sổ cái. Chốt cuối: `uq_recon_payment_settled`.
- `OVERPAID`: `confirm_by_bank_match` ghi đúng `payment.amount`; phần thừa không vào sổ.
- `dry_run=true`: cùng đường đi đến hết vòng lặp nhưng **không gọi** `confirm_by_bank_match` (chỉ phân loại theo ảnh chụp), không lấy khóa tư vấn, không khóa hóa đơn; kết thúc bằng `rollback()`. Không có `INSERT` nào được thực thi trong dry-run (chống trùng tính bằng `SELECT source_transaction_id … = ANY(:ids)`), nên AC-M10-7 đúng cả khi rollback lỗi.
- `actor_id` trong `confirm_by_bank_match` là ADMIN đang nhập (`confirmed_by`).

### 8.3. Các luồng ghi khác
| Luồng | Giao dịch và khóa |
|---|---|
| `POST /bank-transactions` | Bậc 0 (khóa tư vấn) → ghi 1 dòng → khớp như một dòng nhập (bậc 2 → 4) → commit |
| `POST /reconciliation/rematch` | Bậc 0 cho từng tài khoản (thiếu `account_id`: lần lượt từng tài khoản `BANK`, mỗi tài khoản một giao dịch; tài khoản đang nhập → bỏ qua và báo trong `skipped_accounts`) → khóa các `reconciliations` `UNMATCHED`/`UNHANDLED` của tài khoản theo `id` (bậc 1) → hóa đơn (bậc 2) → tài khoản (bậc 4). Chỉ đụng dòng BR-M10-18 cho phép |
| `POST /reconciliation/{id}/resolve` | Khóa dòng `reconciliations` (bậc 1); `processing_status != 'UNHANDLED'` → `409 RECONCILIATION_ALREADY_RESOLVED` (idempotent theo trạng thái, như M9 hủy phiếu). Rồi theo hành động: `MATCH_TO_PAYMENT` → `lock_invoices_of` + `confirm_by_bank_match`; `COLLECT_REMAINDER` → `lock_invoices_of` + `collect_remainder`; `RECORD_OTHER_INCOME` → M9 `post_expense` (bậc 4 → 5); `REFUND_CUSTOMER`, `IGNORE` → không sổ cái. Ghi `audit` với `before_data`/`after_data`. Không cần khóa tư vấn: không chạm dòng mới của lần nhập đang chạy |
| `PUT /reconciliation/import-mapping` | Một câu `set_nested` nguyên tử + `audit` |

**[Đã sửa 2026-11-03, 15.3, 15.6]** Thực tế: `POST /bank-transactions` cũng theo "khớp và khóa hóa đơn trước, `INSERT` sau" (bậc 0 → 2 → `INSERT` → 4); tra `id` trước và sau khóa tư vấn, bắt `bank_transactions_pkey` (hai tài khoản) và `uq_bank_txn_account_source`. `rematch` không có `account_id` chạy **theo lô 1.000 dòng**, mỗi (tài khoản, lô) một giao dịch, và mỗi cửa hàng chỉ một lần rematch toàn cục (15.6). `resolve` dùng `SET LOCAL` timeout như các luồng khác; mã lỗi riêng ở 15.5. `PUT /reconciliation/import-mapping` có `SET LOCAL` timeout trước `set_nested`.

---

## 9. Kế hoạch thay mã cũ và migration

### 9.1. Bước 0: bản vá bảo mật, làm ngay, không chờ M10 (điều kiện chặn mọi lần triển khai)
1. Gỡ `app.include_router(webhooks_router, …)` và `app.include_router(reconciliation_router, …)` khỏi `app/server.py`.
2. Xóa `app/modules/webhooks/` và `verify_sepay_token` trong `core/security.py`.
3. `core/config.py`: `SEPAY_API_KEY`, `SEPAY_WEBHOOK_TOKEN` → bỏ hẳn (không còn dùng). Xóa khỏi `docker-compose.yml`, `.env.example`.
4. Xóa `tests/reconciliation/test_reconciliation.py` (kiểm webhook cũ); thêm test: `POST /api/v1/webhooks/sepay` và `GET /api/v1/reconciliation/ledgers` → `404`/`405`.
5. Giữ `Store.webhook_key`, `Store.webhook_secret_hash` (cột cho BR-REC-07 sau này, không có route dùng).

Không đổi lược đồ ở bước 0; `modules/reconciliation/service.py` cũ còn nằm trong mã đến bước 1 nhưng không còn route nào gọi.

### 9.2. Bước 1: revision M10
- Tệp `backend/migrations/versions/l6b8d0f2a4c6_m10_bank_reconciliation.py`, `down_revision = "k5a7c9e1f3b5"` (head hiện tại; Dev kiểm lại bằng `alembic heads` trước khi tạo).
- `upgrade()` trong một giao dịch DDL:
  1. **Nhận diện DB tạo bằng `create_all`**: `bank_transactions` đã có cột `source_transaction_id` **và** có bảng `bank_statement_imports` → bỏ qua bước 2-4 (mẫu `_columns()` của M8/M9).
  2. **Kiểm dữ liệu cũ**: đếm `bank_transactions`, `reconciliations`, `reconciliation_exceptions`. Có dòng → **DỪNG** với thông báo số dòng và hướng dẫn: đổ riêng ba bảng (`pg_dump -t bank_transactions -t reconciliations -t reconciliation_exceptions`) rồi chạy lại với `alembic -x m10_drop_legacy=yes upgrade head`. Lý do không chuyển đổi: dữ liệu đến từ webhook có thể bỏ qua xác thực (không tin được nguồn), nối `orders` cũ chứ không nối khoản thanh toán M5, có `raw_payload` chứa dữ liệu cá nhân trái quyết định "không lưu".
  3. Đếm `users` có `reconciliation.manage` trong `permission_overrides.grant` (chỉ khi P-03 được duyệt): có thì ghi cảnh báo vào log migration kèm số lượng (không đổi dữ liệu; `effective_permissions` đã vô hiệu cờ này với người không phải ADMIN; khi ADMIN sửa quyền người đó lần sau, app phải bỏ cờ khỏi danh sách cấp).
  4. `DROP TABLE reconciliation_exceptions`, `DROP TABLE reconciliations`, `DROP TABLE bank_transactions` (thứ tự theo FK). **Không** đụng `settlement_ledgers`, `orders`.
  5. `CREATE TABLE bank_statement_imports`, `bank_transactions`, `reconciliations` với CHECK, chỉ mục mục 6.
- Mã ORM cùng revision: viết lại `db/models/bank.py`; tạo `db/models/reconciliation.py`; xóa `Reconciliation`, `ReconciliationException` khỏi `db/models/ledger.py` (giữ `SettlementLedger`); bỏ quan hệ `Order.reconciliations`, `User.handled_reconciliations`, `Store.reconciliations`; `Store.bank_transactions`, `Account.bank_transactions` giữ hoặc bỏ (không dùng, khuyến nghị bỏ); cập nhật `db/models/__init__.py`, `db/__init__.py`; xóa `modules/reconciliation/service.py`, `schemas.py` cũ.
- `downgrade()`: nếu ba bảng mới có dòng → **DỪNG** (xóa sẽ làm `PAYMENT_IN` có `BANK_MATCH` mất chứng từ đối soát). Bảng rỗng → xóa ba bảng mới, tạo lại ba bảng cũ **rỗng** đúng hình dạng ở `k5a7c9e1f3b5` (Dev lấy bằng `pg_dump --schema-only -t …` trên DB hiện tại trước khi viết). Dữ liệu cũ đã xóa chỉ khôi phục được từ bản đổ ở bước 2.

**[Đã sửa 2026-11-03, 15.9]** Đã triển khai đúng 9.2 trong `l6b8d0f2a4c6_m10_bank_reconciliation.py` (nhận diện `create_all`, dừng khi bảng cũ có dòng trừ khi có `-x m10_drop_legacy=yes`, cảnh báo cờ `reconciliation.manage` còn trong `users.permissions.grant`, downgrade dừng khi bảng mới có dòng). Bước 0 (9.1) đã làm: `webhooks` xóa, route cũ gỡ, `reconciliation/service.py` cũ xóa. Tình trạng chạy trên DB dev và lỗi `alembic upgrade` từ DB rỗng: 15.9.

### 9.3. Quy trình chạy an toàn (như ADR M9 mục 5.4)
1. `pg_dump` DB đích.
2. Khôi phục vào DB thử, `upgrade head` → `downgrade -1` → `upgrade head`: cả ba thành công.
3. So lược đồ thủ công (`pg_dump --schema-only`) giữa DB thử sau `upgrade` và DB trống tạo bằng `bootstrap_db.py` (`create_all` + `stamp`) cho ba bảng mới, `stores`, `accounts`, `invoice_payments`.
4. Chạy lại câu đếm 9.2 bước 2 trên **mọi** môi trường (local, staging, production) trước khi nâng cấp; ghi số vào PR.

---

## 10. Yêu cầu phi chức năng

Đo trên máy chủ (không gồm mạng di động), PostgreSQL 16, cửa hàng có 100.000 `bank_transactions` và 200.000 `invoice_payments`.

| Hạng mục | Giá trị |
|---|---|
| Kích thước tệp tối đa | 5 MB (5.242.880 byte); 5.000 dòng dữ liệu; 30 cột; ô ≤ 2.000 ký tự; xlsx giải nén ≤ 50 MB, ≤ 200 mục, tỷ lệ nén mỗi mục ≤ 100 |
| `mapping` trong request | JSON ≤ 8 KB |
| Dry-run 5.000 dòng | p95 ≤ 5 s (đọc ≤ 2 s, kiểm + khớp ≤ 3 s; tra mã một truy vấn `ANY`) |
| Dry-run 200 dòng (cỡ mẫu thật) | p95 ≤ 1 s |
| Ghi 5.000 dòng, ≤ 500 khoản được xác nhận | p95 ≤ 15 s; giữ khóa hóa đơn ≤ 10 s |
| Ghi 200 dòng | p95 ≤ 3 s |
| Bộ nhớ đỉnh mỗi lần nhập | ≤ 200 MB; tối đa 2 lần phân tích đồng thời mỗi tiến trình |
| `GET /bank-transactions`, `GET /reconciliation`, dashboard | p95 ≤ 500 ms; `limit` ≤ 200 |
| Đồng thời | 1 lần ghi mỗi tài khoản (khóa tư vấn); các tài khoản khác nhau chạy song song |
| Thời gian chờ app (Retrofit) cho `POST /reconciliation/imports` | đọc 60 s (các API khác giữ mặc định) |
| Giữ dữ liệu | `bank_transactions`, `reconciliations`, `bank_statement_imports` 10 năm (Q-M10-07); ước lượng 1.000 giao dịch/tháng/cửa hàng → ~120.000 dòng, ~80 MB mỗi cửa hàng sau 10 năm; chưa cần phân vùng |
| RPO/RTO | Theo mục tiêu sao lưu chung của hệ thống (đề xuất RPO ≤ 24 giờ, RTO ≤ 4 giờ, **chờ chủ dự án chốt**, P-08). Dữ liệu M10 mất sau sự cố được tạo lại bằng cách nhập lại sao kê (idempotent theo `source_transaction_id`); sổ cái `PAYMENT_IN` khôi phục cùng bản sao lưu |

Test hiệu năng bắt buộc: một tệp tổng hợp 5.000 dòng (sinh từ fixture ẩn danh), đo dry-run và ghi trên CI PostgreSQL; vượt 2 lần ngưỡng thì test hỏng.

**[Đã sửa 2026-11-03, 15.10]** Giới hạn thực tế thêm: thân yêu cầu 5 MB + 64 KB; xlsx: trang tính ≤ 15 MB, `sharedStrings` ≤ 10 MB, phần XML khác ≤ 10 MB giải nén, ≤ 5.300 x 30 ô mỗi phần; `csv.field_size_limit` 10.000; phân tích hết giờ sau 30 giây; 2 song song + 4 chờ mỗi tiến trình, 1 phân tích mỗi cửa hàng; nginx 30 yêu cầu/phút/IP cho route nhập; rematch toàn cục theo lô 1.000 dòng. **Chưa đo** dry-run và ghi 5.000 dòng; số đo duy nhất có là lần ghi 1.250 dòng ở vòng C (theo báo cáo của dev-backend, chưa có tệp kết quả đo trong repo). Test hiệu năng 5.000 dòng vẫn là điều kiện phát hành.

---

## 11. Rủi ro

| Mã | Mô tả | Xác suất | Tác động | Biện pháp | Người chịu trách nhiệm |
|---|---|:---:|:---:|---|---|
| R-01 | Route `/reconciliation/*` cũ không xác thực và webhook SePay bỏ qua xác thực với khóa mặc định (compose đang dùng khóa mặc định) đang chạy | **Cao** (đang tồn tại) | **Cao**: đọc/sửa dữ liệu đối soát mọi cửa hàng, ghi giao dịch giả | Bước 0 mục 9.1 ngay, trước M10; test 404 | dev-backend; Architect duyệt PR |
| R-02 | Deadlock giữa lần nhập và thu ngân xác nhận tay/hủy đơn nếu sai thứ tự khóa | Vừa | Cao: lần nhập hoặc thao tác bán hàng thất bại | Thứ tự 8.1; hóa đơn khóa hết trước tài khoản; `lock_timeout 5s`; test đồng thời: nhập + `confirm_payment` cùng hóa đơn, nhập + hết hạn | dev-backend, QA |
| R-03 | Giao dịch ghi dài giữ khóa hóa đơn, thu ngân chờ khi xác nhận hóa đơn đang được khớp | Vừa | Vừa | Khóa hóa đơn muộn nhất có thể (sau mọi bước ngoài DB); ngưỡng ≤ 10 s; khuyến nghị nhập cuối ngày | dev-backend |
| R-04 | Ngân hàng đổi bố cục hoặc xuất `.xls`; mẫu VietinBank/MB thực tế khác fixture | Vừa | Vừa: không nhập được | `GENERIC` + chọn cột; lỗi `UNSUPPORTED_FORMAT` hướng dẫn lưu lại thành `.xlsx`; thêm profile theo 4.3 | BA thu mẫu, dev-backend |
| R-05 | Tệp độc hại (zip bomb, XXE, macro) | Thấp | Cao | Mục 5; `defusedxml` bắt buộc, kiểm lúc khởi động; test AC-M10-18 với tệp tỷ lệ nén cao | dev-backend, QA |
| R-06 | `reconciliation.manage` cấp được cho MANAGER/STAFF | Vừa | Cao: lộ dữ liệu cá nhân bên thứ ba | D-11 (chờ P-03) | Chủ dự án duyệt; dev-backend |
| R-07 | M12 chưa có cơ chế tính năng theo gói: gói BASIC vẫn dùng được M10 | **Cao** (chưa có mã) | Vừa: sai thương mại, AC-M10-10 hỏng | M12 làm `ensure_feature` trước khi phát hành M10; M10 gắn dependency ngay từ đầu | dev-backend (M12), chủ dự án chốt ma trận gói |
| R-08 | Lược đồ `create_all` lệch Alembic | Vừa | Vừa | 9.3 bước 3 | dev-backend |
| R-09 | Dữ liệu cá nhân lọt vào log/lỗi (`invalid_rows`, `IMPORT_MAPPING_REQUIRED`) | Vừa | Cao | Lỗi chỉ có mã + số dòng + nhãn header; test AC-M10-17 quét log và phản hồi tìm chuỗi số ≥ 5 chữ số và tên trong fixture | dev-backend, QA |
| R-10 | Khách chuyển nhầm tài khoản, hoặc mã nằm trong nội dung của giao dịch không liên quan | Thấp | Vừa | D-09 `ACCOUNT_MISMATCH`; chỉ nhận mã đúng mẫu và có trong DB | dev-backend |
| R-11 | `JWT_SECRET_KEY` mặc định, không có chốt khởi động theo `ENVIRONMENT` (BR-SEC-04) | Vừa | Cao | Ngoài M10: tạo việc riêng cho M1 (khởi động lỗi khi `ENVIRONMENT != development` mà dùng giá trị mặc định) | Chủ dự án giao; dev-backend |
| R-12 | Xóa dữ liệu bảng cũ ở môi trường có dữ liệu thật | Thấp | Vừa | Migration dừng khi có dữ liệu, cần cờ `-x` sau khi đổ bảng | dev-backend, người vận hành |

**Rủi ro cao nhất:** R-01 (đang tồn tại, không phụ thuộc M10) và R-07 (M10 không chặn được theo gói nếu M12 không làm kịp). R-02 là rủi ro kỹ thuật cao nhất của chính M10; spec mục 6.2 nếu làm theo nguyên văn sẽ gây ra nó.

**[Đã sửa 2026-11-03, 15.11]** Trạng thái sau triển khai: R-01 **đã xử lý** trong mã (chờ triển khai lên máy chủ); R-06 **đã xử lý** (`ADMIN_ONLY`); R-07 **giảm** (có `ensure_feature` fail-closed nhưng bảng gói viết cứng, P-11); R-02 **giảm** (thứ tự khóa đã sửa, ánh xạ `40P01`), còn phần chặn thu ngân khi lần nhập lớn đang giữ khóa `FOR KEY SHARE` trên tài khoản (R-13); R-11 **còn nguyên** (nay là R-16) và có thêm P-2 cổng mở (R-17). Rủi ro mới R-13..R-26: bảng 15.11.

---

## 12. Phân việc

**dev-backend (thứ tự):**
1. Bước 0 (mục 9.1), PR riêng, merge trước.
2. M1: `ADMIN_ONLY` (sau P-03), `store_settings.get/set_nested`, `AccountService.get_in_store`, `bank_balances`; bỏ `bank_import_mapping` khỏi `SETTING_RULES`.
3. M12: `ensure_feature` + `require_feature` (sau P-05).
4. M5: `pos/bank_match.py` (mục 3.2), `ConfirmationSource.BANK_MATCH`; test riêng của M5 cho `confirm_by_bank_match` (không commit, hết hạn trả `EXPIRED`, đã xác nhận trả `ALREADY_CONFIRMED`).
5. M10: model + migration (sau P-01, P-02, P-04) → `statement/*` + profile MB, VIETINBANK, GENERIC + fixture ẩn danh → `matching` (test thuần, không DB) → `importer` → các API còn lại.
6. `requirements.txt`: `openpyxl>=3.1,<4`, `defusedxml>=0.7`.

**dev-frontend:** màn M10-S1..S5 theo spec mục 10; `ReconciliationRepository` (interface) + Retrofit multipart; thời gian chờ đọc 60 s cho API nhập; sinh `import_batch_id` UUIDv7 khi chọn tệp, **giữ nguyên** cho bước ghi và mọi lần thử lại; hiển thị `invalid_rows[].reason` qua `strings.xml`.

**QA:** AC-M10-1..21; thêm test đồng thời R-02; quét PII R-09; đếm bảng trước/sau cho dry-run và lỗi giữa chừng; bất biến 6.4.

**[Đã sửa 2026-11-03, 15.14]** Việc 1-6 của dev-backend đã xong trong mã (M12 ở dạng tạm). Việc còn lại theo vai trò: 15.14.

---

## 13. Điểm cần chủ dự án duyệt

| Mã | Nội dung | Khuyến nghị | Chặn |
|---|---|---|---|
| P-01 | Thêm bảng `bank_statement_imports` (DB mục 9 ghi "không có bảng riêng") | Duyệt: không có cách khác để trả "kết quả cũ" và phát hiện "cùng id khác nội dung" theo spec 6.1 | Migration M10 |
| P-02 | Lệch DB mục 9: bỏ `bank_transactions.status`, `created_at`, `raw_payload`; bỏ `reconciliations.invoice_id`, `difference_amount`; `discrepancy_reason` thành mã; `Reconciliation` chỉ cho `CREDIT` | Duyệt (dữ liệu suy ra; dòng tiền ra không có kết quả trong enum) | Migration M10 |
| P-03 | `reconciliation.manage` vào `ADMIN_ONLY` | Duyệt (SS 3.2) | Không chặn code M10; chặn phát hành |
| P-04 | Xóa dữ liệu ba bảng cũ (sau khi đổ ra tệp) và làm bước 0 ngay | Duyệt | Bước 0: không chặn gì, làm ngay. Xóa dữ liệu: migration |
| P-05 | Gói nào có `BANK_RECONCILIATION` (SS mục 3); M12 làm `ensure_feature` trước khi phát hành M10 | Theo ma trận SS; BASIC không có, TRIAL có | Phát hành |
| P-06 | V1 không nhận `.xls` và `.xlsm` | Duyệt; xem lại khi có mẫu ngân hàng chỉ xuất `.xls` | Không |
| P-07 | Khoản có mã đúng nhưng thuộc tài khoản khác → `UNMATCHED ACCOUNT_MISMATCH` (D-09; spec chưa có) | Duyệt | Không |
| P-08 | RPO/RTO hệ thống và số liệu NFR mục 10 | Chốt RPO ≤ 24 giờ, RTO ≤ 4 giờ nếu chưa có mục tiêu khác | Không |
| P-09 | `OVERPAID` → `MATCH_TO_PAYMENT` "gán phần thừa cho khoản khác" cần nối giao dịch với **hai** khoản; lược đồ một `payment_id` không ghi được khoản thứ hai | Hoãn hành động này khỏi V1 (`OVERPAID` chỉ còn `REFUND_CUSTOMER`, `RECORD_OTHER_INCOME`), hoặc duyệt thêm cột `resolved_payment_id uuid NULL` | Phần `resolve` của `OVERPAID` |

> Ghi chú 2026-11-03: P-01..P-09 đã duyệt (xem đầu tài liệu). Điểm chờ duyệt mới sau triển khai: P-10..P-15 ở mục 15.12.

---

## 14. Chỗ spec lệch với mã và tài liệu khác

ADR không sửa spec; BA cập nhật theo danh sách này.

> Ghi chú 2026-11-03: danh sách dưới là trước M10. Điểm 1, 4, 6, 7, 8, 9, 19 đã được mã M10 xử lý; các điểm về tài liệu đã được spec 0.3 nhận theo nhật ký thay đổi v0.3 của spec (BA đối chiếu lại từng điểm). Chỗ spec 0.3 và mã còn lệch: 15.13.

1. **Spec 6.2 khóa `Account` bằng `SELECT … FOR UPDATE` để báo `IMPORT_IN_PROGRESS`, "khóa tài khoản trước rồi từng Payment"**: `FOR UPDATE` chờ chứ không trả 409; khóa tài khoản suốt lần nhập chặn mọi lần bán hàng ghi sổ vào tài khoản đó; và ngược thứ tự hóa đơn → tài khoản của M5 (`invoices.py::confirm_payment`, `lifecycle.py::cancel_pending_invoice`) nên gây deadlock. Mã M5 khóa dòng **hóa đơn**, không khóa riêng dòng khoản thanh toán. ADR thay bằng D-05.
2. **I-M10-4 và AC-M10-9 ("`Account.current_balance` không đổi do bất kỳ thao tác nhập sao kê nào")** mâu thuẫn BR-M10-13/AC-M10-1 (khớp `MATCHED` sinh `PAYMENT_IN` qua M5, số dư sổ sách tăng). Đúng theo BR-REC-06: số dư chỉ đổi bởi chứng từ trong hệ thống (ở đây là chứng từ thu tiền hóa đơn của M5), không bao giờ bị ghi đè bằng số dư sao kê. AC-M10-9 chỉ đúng với tệp không có dòng nào khớp.
3. Spec gọi `Payment`, `Payment.amount`, `Payment` `CANCELLED (hết hạn)`; mã là bảng `invoice_payments` (`InvoicePayment`), cột `payment_amount`, khoản hết hạn có trạng thái `EXPIRED` (hủy tay mới là `CANCELLED`).
4. `ConfirmationSource` trong mã thiếu `BANK_MATCH` (DB có).
5. Khóa cấu hình: spec/RM viết `manualVerifyGraceHours`, `bankImportMapping`; mã là `manual_confirm_review_hours` (mặc định 48) và `bank_import_mapping` (đã có trong `SETTING_RULES`, ghi được qua `PUT /store/settings` bằng cờ `user.manage`, chỉ kiểm kiểu `dict`).
6. Spec 1.5 chỉ nêu webhook cũ; thực tế ba route `/reconciliation/*` cũ **không có xác thực** (R-01).
7. Spec 1.5/14 "chưa kiểm bảng `BankTransaction`, `Reconciliation`": hai bảng **đã tồn tại** với hình dạng cũ, kèm `reconciliation_exceptions` và `settlement_ledgers`; `settlement_ledgers` đang được `tax_compliance` dùng.
8. `reconciliation.manage` không nằm trong `ADMIN_ONLY` (spec 3.2 "chỉ ADMIN").
9. Không có cơ chế `ENTITLEMENT_REQUIRED`/tính năng theo gói trong mã (spec 3.2, 11).
10. DB mục 9 "không có bảng riêng cho lần nhập" mâu thuẫn yêu cầu spec 6.1 trả kết quả cũ và `409` khi khác nội dung (D-06, P-01).
11. Spec 4.1 dùng `bank_transaction_id` làm tên khóa; quy ước bảng hiện có là `id`.
12. Spec có kết quả `DUPLICATE` nhưng BR-M10-08 không ghi dòng trùng: V1 không bao giờ sinh `DUPLICATE`.
13. I-M10-1 áp cho mọi `BankTransaction`, nhưng không có giá trị `result` nào cho dòng `DEBIT` (BR-REC-04 chỉ lưu). ADR: `Reconciliation` chỉ cho `CREDIT`.
14. Spec thiếu quy tắc khi khoản có mã đúng nhưng thuộc tài khoản khác (D-09, P-07).
15. RM mục 2 thiếu phụ thuộc M10 → M9 (`RECORD_OTHER_INCOME` qua `post_expense`).
16. `OVERPAID` + `MATCH_TO_PAYMENT` (gán phần thừa cho khoản khác) không ghi được bằng lược đồ DB (một `payment_id`) (P-09).
17. Spec 7.1 `GET /reconciliation/import-mapping` "trả cấu hình đã lưu hoặc profile gợi ý": không có tệp thì không nhận diện được; ADR: trả cấu hình đã lưu hoặc `null`; profile gợi ý chỉ có trong phản hồi dry-run (`profile_code`) và trong `IMPORT_MAPPING_REQUIRED`.
18. BR-M10-07: với `data_only=True`, ô ngày của Excel có thể là kiểu ngày (không phải chuỗi `dd/MM/yyyy`); profile phải nhận cả hai.
19. `requirements.txt` chưa có thư viện đọc xlsx.
20. Mã phiếu thu M9 cũng bắt đầu bằng `PT` (`PT000045`); không nhầm với mã chuyển khoản vì bảng chữ của mã chuyển khoản không có `0`, `1` và độ dài cố định 10, nhưng biểu thức tìm mã phải đúng `PT[A-HJ-NP-Z2-9]{8}`, không được dùng `PT\w+`.

---

## 15. Điều chỉnh khi triển khai (2026-11-03)

### 15.0. Cách đọc

- Ngày ghi: **2026-11-03**. Gốc kiểm: mã nhánh `feature/m10` (chưa commit) sau các vòng A (xem trước), B1 (ghi sao kê), B2a (resolve, API đọc), B2b (import-mapping, rematch, nhập tay, timeout), C (dọn dẹp, lỗi giao dịch, tải rematch). Chỉ đọc mã, không chạy DB.
- Mỗi điều chỉnh ghi: kế hoạch cũ, thực tế trong mã, lý do, hệ quả. Chỗ mục 1-14 mâu thuẫn mã đã sửa tại chỗ, đánh dấu **[Đã sửa 2026-11-03, 15.x]**.
- D-01..D-12, P-01..P-09 giữ nguyên lời văn. Quyết định mới khi triển khai: D-13..D-20 (15.8). Điểm chờ duyệt mới: P-10..P-15 (15.12).

### 15.1. Vị trí module và tệp thực tế

| Kế hoạch (3.1) | Thực tế | Lý do | Hệ quả |
|---|---|---|---|
| `manual_entry.py` | `manual.py` | Tên ngắn, cùng nghĩa | Không |
| (không có) | `settle.py` | Ba luồng ghi (nhập tệp, nhập tay, rematch) dùng chung một thuật toán khớp, một đường xác nhận M5, một thứ tự khóa. Tách ra để không lặp lại và không lệch nhau | Thứ tự khóa chỉ cần kiểm ở một chỗ |
| (không có) | `txn_guard.py` | `SET LOCAL` timeout, khóa tư vấn, ánh xạ lỗi DB dùng chung mọi luồng ghi | Bảng 15.5 là hợp đồng của tệp này |
| (không có) | `rules.py` | Bảng 5.5 (hành động hợp lệ theo kết quả) là hàm thuần, dùng chung `resolution` (kiểm khi ghi) và `queries` (`allowed_actions`) | Hai nơi không lệch nhau |
| (gộp trong `importer`) | `rematch.py` | Rematch theo lô và khóa toàn cửa hàng (15.6) đủ lớn để thành tệp riêng | Không |
| (không có) | `upload_limit.py` | Middleware chặn thân yêu cầu trước khi parse multipart (15.4) | Gắn ở `server.py` cho đúng đường dẫn `/api/v1/reconciliation/imports` |
| `statement/` 5 tệp | thêm `analysis.py`, `values.py`, `amount_modes.py`, `issues.py`, `errors.py` | Tách hàm thuần đọc giá trị, kiểu số tiền, mã lỗi dòng, nhà máy lỗi API; `analysis.analyze` là một lượt thuần chạy trong threadpool | Profile mới vẫn chỉ thêm tệp trong `profiles/` (D-01 không đổi) |

Phân lớp vẫn như 3.1: `controller` → dịch vụ (`importer`, `manual`, `resolution`, `rematch`, `mapping`, `queries`) → `settle`/`txn_guard`/`matching`/`rules` → model. Không có `repository.py` riêng (như M9).

### 15.2. Hàm công khai thực tế M10 gọi

| Chủ | Hàm thực tế | So với 3.2 | Ghi chú |
|---|---|---|---|
| M5 | `bank_match.PaymentSnapshot` | Như kế hoạch | 13 trường; `amount` = `payment_amount` |
| M5 | `find_by_transfer_codes(db, store_id, codes) -> dict[str, PaymentSnapshot]` | Như kế hoạch | Truy vấn theo lô 1.000 mã (`IN`), không khóa |
| M5 | `lock_invoices_of(db, store_id, payment_ids) -> dict[uuid, PaymentSnapshot]` | Như kế hoạch | Khóa theo lô 200 hóa đơn, `ORDER BY id` trước `FOR UPDATE`; sổ khóa trong `session.info`, tự quên khi giao dịch gốc kết thúc |
| M5 | `confirm_by_bank_match(...) -> ConfirmOutcome` | Như kế hoạch | Gọi chưa khóa hóa đơn → `RuntimeError` (lỗi lập trình) |
| M5 | `collect_remainder(...) -> CollectOutcome` | **Khác**: trả `CollectOutcome(status, new_payment)` thay vì `PaymentSnapshot` | `status` ∈ `COLLECTED`, `INVOICE_NOT_PENDING`, `PAYMENT_MANUAL_CONFIRMED`, `PAYMENT_NOT_PENDING`; điều kiện không thỏa thì không đổi gì. Lý do: người gọi cần phân biệt lý do để trả đúng mã lỗi spec BR-M10-28(d) |
| M5 | `find_pending_suggestions(db, store_id, account_id, amount, before, limit=5)` | Như kế hoạch, cụ thể hơn | Lệch **dưới** 1% (`\|amount − payment_amount\| x 100 < payment_amount`, Q-M10-23); cùng tiền xếp trước, rồi gần `before` |
| M5 | `list_unverified_manual(db, store_id, confirmed_before, settled_payment_ids, after, limit) -> list[UnverifiedManual]` và `count_unverified_manual(...)` | **Khác**: thêm phân trang keyset `(confirmed_at, id)`, kiểu trả `UnverifiedManual(snapshot, account_name, confirmed_by, confirmed_by_name)`, thêm hàm đếm cho dashboard | Hàm này nối bảng `accounts` và `users` của M1 để lấy tên (xem "chỗ lệch D-07" dưới) |
| M5 | `get_snapshots(db, store_id, payment_ids)` | Như kế hoạch | |
| M5 | `ConfirmationSource.BANK_MATCH` | Như kế hoạch | Cột `varchar(20)`, không migration |
| M9 | `ExpenseService.post_expense(db, actor, spec, commit=False)` | Như kế hoạch | `request_hash` = SHA-256 của `m10-resolve:<recon_id>` |
| M9 | `CategoryService.get_in_store(db, store_id, category_id) -> ExpenseCategory \| None` | **Mới** | Kiểm loại `OTHER_INCOME` trước khi lập phiếu (Q-M10-31), không khóa |
| M1 | `AccountService.get(db, user, account_id) -> Account` (ORM) | **Khác**: `get_in_store`/`AccountView` **chưa có** | M10 nhận đối tượng ORM `Account` (đọc `account_type`, `account_number`). Rủi ro nhỏ: M10 có thể vô tình sửa ORM; đề xuất làm `get_in_store` trả dataclass bất biến (15.14) |
| M1 | `AccountService.names(db, store_id, ids)`, `exists_in_store(db, store_id, id)` | **Mới** | Tên tài khoản cho danh sách; kiểm tồn tại cho bộ lọc |
| M1 | `AccountService.bank_balances(db, store_id) -> list[(id, name, status, current_balance)]` | **Khác**: 4 phần tử, thêm `status` | Dashboard trả `account_status`; rematch toàn cục lấy danh sách tài khoản BANK từ đây |
| M1 | `store_settings.get`, `set_nested`, `merge`, `manual_confirm_review_hours` | **Thêm** `merge` và hàm đọc số giờ | `set_nested` dùng `jsonb_set` một câu `UPDATE` (khác câu mẫu ở 3.2 nhưng cùng tính chất nguyên tử); `merge` dùng cho `PUT /store/settings` (D-14) |
| M1 | `services/audit.audit` | Như kế hoạch | M5, M9 tự ghi bản ghi nghiệp vụ của mình trong cùng giao dịch |
| M1 | `services/ledger` (`utcnow`, `VN_TZ`, `vn_day_start_utc`, …) | **Thêm** | Chỉ hàm thời gian, M10 không gọi `post_transaction` (đúng 1) |
| M1 | `core/permissions.ADMIN_ONLY` có `reconciliation.manage` | Như kế hoạch (D-11) | `validate_overrides` từ chối cấp cờ này; `effective_permissions` trừ cờ với người không phải ADMIN |
| M12 | `subscription.ensure_feature(db, store_id, "BANK_RECONCILIATION")` | **Bản tạm** (D-15) | Không có `require_feature` riêng: controller dùng dependency `_entitled` |

**Chỗ lệch D-07 (vi phạm nhẹ, không chặn phát hành):**
1. `reconciliation/queries._user_names` đọc thẳng bảng `users` (M1) để lấy `display_name` của người xử lý. Đề xuất: M1 mở `UserService.display_names(db, store_id, ids) -> dict[uuid, str]`, M10 gọi hàm này.
2. `pos/bank_match.list_unverified_manual` (M5) nối `accounts` và `users` (M1) để trả tên. Đề xuất: M5 chỉ trả `account_id`, `confirmed_by`; M10 lấy tên qua `AccountService.names` và `UserService.display_names`.
3. `rules.py` của M10 import kiểu `PaymentSnapshot` của M5: đúng hướng phụ thuộc, không phải vi phạm.

Đồ thị phụ thuộc 3.3 không đổi hướng, không có chu trình (đã kiểm: ngoài `server.py`, không tệp nào ngoài `modules/reconciliation` import `app.modules.reconciliation`).

### 15.3. Đường ống ghi và thứ tự khóa thực tế

#### 15.3.1. Vì sao đổi thứ tự so với sơ đồ 8.2 bản trước

`INSERT` một dòng có khóa ngoại làm PostgreSQL lấy khóa `FOR KEY SHARE` trên dòng cha. `bank_transactions.account_id` và `bank_statement_imports.account_id` trỏ `accounts`, nên mỗi `INSERT` của M10 giữ `FOR KEY SHARE` trên dòng tài khoản đến khi commit. `FOR KEY SHARE` xung đột với `FOR UPDATE` mà `ledger.lock_account` dùng. Bản trước (8.2) `INSERT bank_transactions` trước rồi mới `lock_invoices_of`, nên có chu trình:

1. M10 `INSERT bank_transactions` → giữ `FOR KEY SHARE` trên tài khoản A.
2. Thu ngân `confirm_payment` khóa hóa đơn H (`FOR UPDATE`), rồi xin `FOR UPDATE` trên A → chờ M10.
3. M10 `lock_invoices_of` xin `FOR UPDATE` trên H → chờ thu ngân. Deadlock.

Mã sửa bằng cách đặt **mọi** `INSERT` sau `lock_invoices_of` (`settle.decide_and_lock` chạy trước). `INSERT` vì vậy được tính là thao tác bậc 4 (8.1). Khóa ngoại `bank_transactions.store_id` (→ `stores`) và `reconciliations.payment_id` (→ `invoice_payments`) cũng lấy `FOR KEY SHARE`, nhưng không xung đột với ghi của luồng khác: `PUT /store/settings` và cập nhật trạng thái khoản là `UPDATE` không đổi khóa (`FOR NO KEY UPDATE`).

#### 15.3.2. Thứ tự thực tế theo luồng

| Luồng | Thứ tự trong một giao dịch |
|---|---|
| Nhập tệp (`dry_run=false`) | `SET LOCAL` timeout → bậc 0 khóa tư vấn `m10:account:<id>` (thử, không chờ) → tra lại `bank_statement_imports(id)` → `SELECT` dòng đã có → khớp lần 1 (không khóa) → bậc 2 `lock_invoices_of` (id tăng dần) → khớp lần 2 → `INSERT bank_statement_imports` (`{}`) [bậc 4, `FOR KEY SHARE` tài khoản] → `INSERT bank_transactions` (lô 500) → `confirm_by_bank_match` từng khoản [bậc 4, `FOR UPDATE` tài khoản] → `INSERT reconciliations` → `UPDATE result_summary` + audit → commit |
| Nhập tay | `SET LOCAL` → bậc 0 → tra lại `id` → kiểm `source_transaction_id` → (CREDIT) khớp + bậc 2 → `INSERT bank_transactions` [bậc 4] → xác nhận [bậc 4] → `INSERT reconciliations` + audit → commit |
| Rematch (mỗi tài khoản, mỗi lô) | `SET LOCAL` → bậc 0 → bậc 1 `reconciliations` `FOR UPDATE OF` theo `id` → bậc 2 → xác nhận [bậc 4] → `UPDATE reconciliations` → commit |
| Resolve | `SET LOCAL` → bậc 1 dòng `reconciliations` → bậc 2 hóa đơn (`MATCH_TO_PAYMENT`, `COLLECT_REMAINDER`) → bậc 4 tài khoản qua M5 hoặc M9 → bậc 5 (M9) → audit → commit. Không khóa tư vấn |
| Lưu mapping | `SET LOCAL` → một câu `UPDATE stores` (`set_nested`) + audit → commit |

```mermaid
flowchart TD
    A["HTTP: nginx 6m, 30/phut/IP"] --> B["upload_limit: 401 thieu Bearer, 413 than qua lon"]
    B --> C["controller: quyen, goi, chi doc"]
    C --> D["AccountService.get: 404, 422 khong phai BANK"]
    D --> E["cong phan tich: 2 song song, 4 cho, 1 moi cua hang, 30 s"]
    E --> F["analysis: reader, engine, so tai khoan, normalize, dedup, chuoi so du"]
    F -->|"loi tep"| X1["413 / 422, khong mo giao dich"]
    F --> G["tra import_batch_id"]
    G -->|"da ghi"| X2["200 replayed hoac 409 DUPLICATE_REQUEST"]
    G -->|"dry_run"| DR["chi SELECT: dong da co, khop tren anh chup, khong khoa, khong ghi"]
    G -->|"ghi"| L0["bac 0: khoa tu van tai khoan, ban: 409 IMPORT_IN_PROGRESS"]
    L0 --> S1["SELECT dong da co"]
    S1 --> L2["bac 2: lock_invoices_of, hoa don theo id tang dan"]
    L2 --> W1["INSERT bank_statement_imports rong"]
    W1 --> W2["INSERT bank_transactions ON CONFLICT DO NOTHING"]
    W2 --> L4["bac 4: confirm_by_bank_match, tai khoan FOR UPDATE, PAYMENT_IN"]
    L4 --> W3["INSERT reconciliations"]
    W3 --> W4["UPDATE result_summary, audit"]
    W4 --> OK["COMMIT, 200 results"]
    L2 -.->|"FK cua cac INSERT giu FOR KEY SHARE tren accounts den commit"| L4
```

Quy tắc kiểm khi review: trong mọi giao dịch M10, không có `INSERT` hay `lock_account` nào trước `lock_invoices_of`; `lock_invoices_of` không được gọi sau khi đã chạm tài khoản. `confirm_by_bank_match` và `collect_remainder` tự kiểm tiền điều kiện "hóa đơn đã khóa trong giao dịch này".

#### 15.3.3. Hệ quả còn lại

- Từ `INSERT` đầu tiên đến commit, dòng tài khoản bị M10 giữ `FOR KEY SHARE`, và giữ `FOR UPDATE` kể từ khoản đầu tiên được xác nhận. Thu ngân xác nhận khoản hoặc bán hàng ghi sổ vào **cùng tài khoản** phải chờ đến khi lần nhập commit (luồng M5 không đặt `lock_timeout` nên chờ, không lỗi). Số đo có: lần ghi 1.250 dòng ở vòng C (theo báo cáo dev-backend); **chưa đo 5.000 dòng**. Ngưỡng NFR (mục 10): giữ khóa ≤ 10 s. Rủi ro R-13.
- Khóa `FOR KEY SHARE` được nâng lên `FOR UPDATE` trong cùng giao dịch. Nếu một giao dịch khác cũng đang giữ `FOR KEY SHARE` trên tài khoản đó rồi xin `FOR UPDATE`, PostgreSQL phát hiện deadlock (`40P01`) và mã trả `409 IMPORT_IN_PROGRESS {reason: DEADLOCK}`, an toàn để thử lại. Các luồng M5, M9 hiện khóa tài khoản trước khi chèn dòng tham chiếu nên khả năng thấp (R-26).
- Phương án giảm chặn nếu số đo 5.000 dòng vượt ngưỡng (chưa quyết, cần ADR riêng vì đổi M1 dùng chung): (a) `ledger.lock_account` dùng `FOR NO KEY UPDATE` (không xung đột với `FOR KEY SHARE`), chỉ giảm phần trước khoản xác nhận đầu tiên; (b) giới hạn số dòng mỗi lần ghi hoặc khuyến nghị nhập ngoài giờ bán.

#### 15.3.4. Idempotency (sửa mục 7)

- Tra `import_batch_id` chạy **sau** phân tích (cần `profile_code` để tính `request_hash`). Gửi lại một lần nhập đã ghi vẫn tốn một chỗ phân tích.
- `bank_statement_imports` được `INSERT` trước (FK không hoãn được), `result_summary` cập nhật cuối. Vi phạm `bank_statement_imports_pkey` (cùng id, hai tài khoản khác nhau) xảy ra sớm; rollback, tra lại, trả kết quả cũ hoặc `409`.
- Nhập tay: vi phạm `bank_transactions_pkey` (cùng `id`, hai tài khoản) → tra lại → trả bản đã lưu hoặc `409`; vi phạm `uq_bank_txn_account_source` → `409 DUPLICATE_REQUEST {reason: SOURCE_ID_EXISTS}`.

#### 15.3.5. Dry-run

Đúng như 8.2: chỉ `SELECT`, không khóa tư vấn, không khóa dòng, không gọi `confirm_by_bank_match`, trả `expected_results` thật bằng cùng `matching.match_lines`.

### 15.4. Đọc tệp an toàn và kiểm soát tải (sửa mục 5)

| Chốt | Kế hoạch | Thực tế | Lỗi |
|---|---|---|---|
| Proxy | `client_max_body_size 6m` | `location /api/v1/reconciliation/imports`: `client_max_body_size 6m`, `limit_req zone=recon_import` 30 yêu cầu/phút/IP, burst 10, `nodelay` | nginx `413`; `429 RATE_LIMITED` theo khung lỗi API |
| Thân yêu cầu | Đọc `UploadFile` theo khối | Middleware ASGI `ImportUploadLimitMiddleware` chỉ cho `POST` đúng đường dẫn: `Content-Length` > 5.242.880 + 65.536 → từ chối ngay, không đọc thân; không có độ dài → đếm khi đọc; `Content-Length` không phải số → `400` | `413 IMPORT_FILE_TOO_LARGE {reason: FILE_SIZE}`, `400 VALIDATION_FAILED` |
| Xác thực sớm | (không có) | Thiếu `Authorization: Bearer <...>` → `401` trước khi đọc byte nào; chỉ kiểm **có mặt**, token sai vẫn do dependency xác thực xử lý | `401 AUTH_TOKEN_INVALID` |
| ZIP | ≤ 200 mục, ≤ 50 MB, tỷ lệ ≤ 100 | Như cũ, thêm: mọi phần `.xml` (trừ `[Content_Types].xml`) được đọc và kiểm: trang tính ≤ 15 MB, `sharedStrings` ≤ 10 MB, XML khác ≤ 10 MB; `<dimension>` ≤ 5.300 dòng x 30 cột; ≤ 2 x 5.300 thẻ `<row>`; ≤ 30 thẻ `<c>` mỗi dòng; ≤ 5.300 x 30 ô mỗi phần. Đếm thẻ chấp nhận tiền tố namespace (`<x:row>`); phần trang tính nhận theo đường dẫn hoặc khai báo `worksheet`/`chartsheet` trong `[Content_Types].xml` | `413 {reason: SHEET_SIZE \| SHARED_STRINGS_SIZE \| SHEET_DIMENSION \| ROW_COUNT \| ROW_CELLS \| ZIP_ENTRIES \| COMPRESSION_RATIO \| UNCOMPRESSED_SIZE}` |
| Trang đọc | Trang đang hoạt động | Trang đầu tiên (`worksheets[0]`); dừng sau 300 dòng trống liên tiếp | `422 {reason: NO_SHEET \| UNREADABLE}` |
| CSV | `csv.field_size_limit(10000)` | Như kế hoạch; có byte NUL → `BINARY_CONTENT`; lỗi cú pháp → `CSV_MALFORMED` | `422` |
| Dòng tiền hỏng | Lỗi dòng | Từ chối cả tệp (quyết định chủ dự án 2026-11-03) | `422 IMPORT_FILE_INVALID {reason: ROW_MONEY_UNREADABLE, rows, total_bad_rows}` (tối đa 20 dòng được nêu) |
| Đồng thời | `Semaphore(2)` | Cổng mỗi event loop: 2 chạy, 4 chờ; mỗi cửa hàng 1 phân tích đang chạy hoặc chờ; 30 s; tệp chỉ đọc khi đã có chỗ | `429 RATE_LIMITED {reason: IMPORT_QUEUE_FULL \| IMPORT_STORE_BUSY}`; `422 IMPORT_FILE_INVALID {reason: ANALYSIS_TIMEOUT}` |

Lưu ý tên mã: lỗi `429` của ứng dụng có `error.code = RATE_LIMITED`, lý do ở `details.reason` (`IMPORT_QUEUE_FULL`, `IMPORT_STORE_BUSY`); không có mã `IMPORT_STORE_BUSY` ở cấp `error.code`.

Hệ quả: giới hạn của cổng và "1 phân tích mỗi cửa hàng" nằm trong **bộ nhớ của từng tiến trình**. Hiện `docker-compose.yml` chạy 1 tiến trình uvicorn; nếu tăng số worker, mỗi worker có giới hạn riêng (N worker = 2N phân tích song song, mỗi cửa hàng tối đa N) (R-14, P-15).

### 15.5. Ánh xạ lỗi cơ sở dữ liệu của giao dịch ghi

Luôn rollback toàn bộ trước khi trả lỗi; thông điệp không chứa SQL, tên ràng buộc, tham số. Mọi lỗi dưới đây (trừ `500`) an toàn để gửi lại cùng `import_batch_id`/`id`.

| Lỗi PostgreSQL | Nhập tệp, nhập tay, rematch một tài khoản, lưu mapping | Resolve | Rematch toàn cục |
|---|---|---|---|
| Khóa tư vấn đang bị giữ | `409 IMPORT_IN_PROGRESS` (không `reason`) | (không dùng khóa tư vấn) | Bỏ qua tài khoản, ghi vào `skipped_accounts` |
| `55P03` hết `lock_timeout` | `409 IMPORT_IN_PROGRESS {reason: LOCK_TIMEOUT}` | `409 STATE_CONFLICT {reason: LOCK_TIMEOUT}` (Q-M10-30) | Bỏ qua tài khoản |
| `57014` hết `statement_timeout` | `503 OPERATION_TIMEOUT {reason: STATEMENT_TIMEOUT}` | `503 OPERATION_TIMEOUT` | `503` (dừng, ghi audit `partial` cho các lô đã commit) |
| `40P01` deadlock | `409 IMPORT_IN_PROGRESS {reason: DEADLOCK}` | `409 STATE_CONFLICT {reason: DEADLOCK}` | Bỏ qua tài khoản |
| `40001` serialization | `409 IMPORT_IN_PROGRESS {reason: SERIALIZATION_FAILURE}` | `409 STATE_CONFLICT {reason: SERIALIZATION_FAILURE}` | Bỏ qua tài khoản |
| `23505` trên `uq_recon_payment_settled` | `409 STATE_CONFLICT {reason: PAYMENT_ALREADY_SETTLED}` | `409 PAYMENT_NOT_PENDING` (spec BR-M10-28a) | `409 STATE_CONFLICT` |
| `23505` trên `bank_statement_imports_pkey` (nhập tệp) / `bank_transactions_pkey` (nhập tay) | Tra lại, trả như gửi lại (`200 replayed` hoặc `409 DUPLICATE_REQUEST`) | | |
| `23505` trên `uq_bank_txn_account_source` (nhập tay) | `409 DUPLICATE_REQUEST {reason: SOURCE_ID_EXISTS}` | | |
| `23505` khác | `409 STATE_CONFLICT {reason: UNIQUE_CONFLICT}` | như cột trái | như cột trái |
| `23503` khóa ngoại | `409 STATE_CONFLICT {reason: REFERENCE_CONFLICT}` | như cột trái | như cột trái |
| `CHECK`, `NOT NULL` | `500` (lỗi lập trình, phải lộ ra) | `500` | `500` |

Lý do chọn `503` cho `statement_timeout` (D-17): máy chủ quá tải tạm thời, không phải xung đột với người khác (409) và không phải lỗi của người gọi; không có gateway nên không dùng `504`.

### 15.6. Rematch (sửa 8.3)

- Có `account_id`: một giao dịch cho cả tài khoản (**không chia lô**), tài khoản đang bận → `409 IMPORT_IN_PROGRESS`; audit trong cùng giao dịch.
- Không có `account_id`: lấy danh sách tài khoản BANK (`AccountService.bank_balances`), mỗi (tài khoản, lô ≤ 1.000 dòng) một giao dịch, keyset theo `reconciliations.id`. Mỗi cửa hàng chỉ một rematch toàn cục: khóa tư vấn **mức phiên** `m10:rematch-all:<store_id>` trên một kết nối riêng lấy từ pool (giữ qua mọi tiến trình; tiến trình chết thì máy chủ tự nhả); bận → `409 IMPORT_IN_PROGRESS {reason: REMATCH_RUNNING}`. Một bản ghi audit cuối cùng; lỗi giữa chừng hoặc máy khách ngắt kết nối vẫn ghi bản `partial` cho các lô đã commit.
- Idempotent: kết quả không đổi thì không ghi; `changed` đếm dòng đổi `result` hoặc `payment_id`.
- Chỗ chưa khớp tài liệu: (1) lô thứ hai trở đi của một tài khoản gặp khóa bận hoặc `lock_timeout` thì mã dừng tài khoản đó **mà không** thêm vào `skipped_accounts` (chỉ lô đầu được báo), nên phần còn lại không được xét và người dùng không biết (R-22); (2) rematch có `account_id` không chia lô, một tài khoản rất nhiều dòng `UNMATCHED` có thể chạm `statement_timeout` (R-23). Cả hai cần dev-backend sửa hoặc chấp nhận (15.14).

### 15.7. Lược đồ và bất biến

- Lược đồ **không đổi** sau `l6b8d0f2a4c6`: đúng mục 6.1-6.3 (tên ràng buộc, CHECK, chỉ mục khớp từng dòng). `BANK_MATCH` không cần migration vì `confirmation_source` là `varchar(20)`.
- `result_summary` có thêm `statement_end_balance`, `statement_end_time` (jsonb, không đổi lược đồ). Dashboard lấy dòng mới nhất theo `(imported_at DESC, id DESC)` của mỗi tài khoản bằng `row_number()`; truy vấn lọc `store_id` trên `bank_statement_imports` không có chỉ mục riêng, chấp nhận vì số lần nhập mỗi cửa hàng nhỏ (ước lượng vài trăm mỗi năm); thêm chỉ mục khi có số đo.
- I-M10-b, I-M10-c nới cho `OVERPAID` (và `UNDERPAID`) trên khoản `MANUAL`: không sinh sổ cái (6.4 đã sửa). Thêm bất biến trong `backend/tests/reconciliation/invariants.sql`: I-M10-c2 (mọi khoản `BANK_MATCH` thuộc một kết quả `MATCHED`/`OVERPAID`, hoặc `UNDERPAID` đã `COLLECT_REMAINDER`), I-M10-e (`actual_amount` = số tiền giao dịch), I-M10-f (cùng cửa hàng), I-M10-g (tài khoản của khoản = tài khoản sao kê), I-M10-h (lần nhập có `statement_end_*` và không chứa nội dung), I-M10-i/j/k (trạng thái xử lý, hành động khớp kết quả, `COLLECT_REMAINDER` trỏ khoản mới), I-M10-l (giao dịch `MANUAL`), I-05a/b (số dư = tổng sổ cái).
- `uq_recon_payment_settled` gồm cả `MANUAL_CONFIRMED` và `OVERPAID`: một khoản `MANUAL` chỉ được một giao dịch ngân hàng "chốt"; giao dịch thứ hai thành `UNMATCHED ALREADY_SETTLED` (`settle._drop_double_settlement`).

### 15.8. Quyết định mới khi triển khai

| Mã | Quyết định | Lý do | Phương án đã loại | Hệ quả |
|---|---|---|---|---|
| D-13 | Thứ tự chọn mapping nằm ở **một** hàm `statement/engine.choose_mapping(grid, override, saved)`: `mapping` của request (nếu không ghi `profile` thì nhận diện profile làm nền) > profile nhận diện theo chữ ký > cấu hình đã lưu (chỉ khi không nhận diện được) > `GENERIC` mặc định (không thấy header → `422 IMPORT_MAPPING_REQUIRED`). Cấu hình đã lưu không hợp lệ (giá trị cũ trước M10) bị bỏ qua và ghi cảnh báo | Một nơi duy nhất, test thuần không DB; D-02 không đổi | Rải logic giữa `importer` và `mapping` | `mapping.py` chỉ nạp và lưu; `analysis` truyền `override`, `saved` |
| D-14 | `PUT /store/settings` ghi bằng `store_settings.merge` (một câu `UPDATE … settings \|\| :values`), bỏ `bank_import_mapping` khỏi `SETTING_RULES` (gửi khóa này → `400 unknown_key`); `GET`/`PUT /store/settings` **ẩn** `bank_import_mapping` với người không có `reconciliation.manage` | Đọc-sửa-ghi cũ làm mất cập nhật song song với `set_nested`; cấu hình cột là dữ liệu M10 chỉ ADMIN được xem (spec mục 8) | Khóa dòng `stores` khi đọc-sửa-ghi (giữ khóa lâu hơn, vẫn phải sửa mọi nơi ghi) | M1 sửa `store/controller.py`; không đổi lược đồ |
| D-15 | `ensure_feature` bản tạm: từ điển `_PLAN_FEATURES` theo `plan_code` (TRIAL, STANDARD, PRO có `BANK_RECONCILIATION`; BASIC không), gói lạ hoặc không có thuê bao → từ chối (fail-closed). Quyết định theo gói, **không** theo trạng thái (hết hạn vẫn đọc được, ghi bị `ensure_writable` chặn). Áp cho **mọi** endpoint M10, kể cả API đọc | Có chốt ngay để AC-M10-10 đúng; M12 thay thân `plan_features` bằng bảng, nơi gọi giữ nguyên | Chờ M12 (M10 phát hành không chặn được gói) | Đổi ma trận gói cần triển khai mã (R-15, P-11) |
| D-16 | Q-M10-27: `statement_end_balance` = số dư của dòng cuối **theo thứ tự tệp** có số dư; `statement_end_time` = thời điểm (+07:00) của dòng cuối có cả giao dịch hợp lệ và số dư. Architect xác nhận cách tính này: kiểm chuỗi số dư (`integrity._walk_chain`) đi theo thứ tự tệp và từ chối tệp nếu chuỗi gãy, nên tệp đã qua kiểm thì thứ tự tệp chính là thứ tự chuỗi số dư | Lược đồ không lưu thứ tự dòng; lấy từ lần nhập là cách duy nhất không đổi lược đồ | Tính lại từ `bank_transactions` theo `transaction_time` (nhiều giao dịch cùng giây, thứ tự không xác định) | Tệp xếp **mới nhất lên đầu** có cột số dư sẽ bị `422 IMPORT_BALANCE_MISMATCH {check: CHAIN}` (R-24); tệp không có cột số dư thì không có giá trị |
| D-17 | Ánh xạ lỗi DB của giao dịch ghi theo bảng 15.5; `statement_timeout` → `503 OPERATION_TIMEOUT` | Mã ổn định cho app, phân biệt "thử lại" với "lỗi lập trình" | Để mặc định `500` | App xử lý `503` và các `reason` mới; spec phải bổ sung (15.13) |
| D-18 | Log: engine SQLAlchemy `hide_parameters=True`; bộ lọc `log_redact` che giá trị `q` trong dòng truy cập uvicorn (so tên khóa **sau** giải mã phần trăm, `?%71=` cũng bị che); nginx `access_log off` cho `/api/v1/bank-transactions` | `q` và tham số SQL có thể chứa tên, nội dung chuyển khoản của bên thứ ba (R-09) | Chỉ che ở nginx (gọi thẳng cổng backend vẫn lộ) | `error_log` của nginx vẫn có thể ghi dòng `request:` khi upstream lỗi: không bật mức debug/info trên môi trường thật (R-25) |
| D-19 | Kiểm soát tải phân tích tệp như 15.4 (middleware, cổng có hàng chờ, 1 phân tích mỗi cửa hàng, hết giờ 30 s, nginx `limit_req`) | Một tệp 5 MB tốn CPU và bộ nhớ đáng kể; multipart của Starlette ghi thân ra đĩa trước khi kiểm | Chỉ `Semaphore(2)` (không chặn hàng chờ vô hạn, một cửa hàng chiếm hết chỗ) | Giới hạn theo tiến trình (R-14) |
| D-20 | Rematch toàn cục theo lô 1.000 dòng, mỗi (tài khoản, lô) một giao dịch, một rematch toàn cục mỗi cửa hàng bằng khóa tư vấn mức phiên trên kết nối riêng | Không giao dịch nào giữ khóa của cả cửa hàng; chặn bấm lặp | Một giao dịch mỗi tài khoản (giao dịch dài khi nhiều dòng) | Mỗi rematch toàn cục chiếm thêm 1 kết nối pool trong suốt thời gian chạy |

### 15.9. Migration và vận hành

- `l6b8d0f2a4c6` triển khai đúng 9.2: bỏ qua khi DB tạo bằng `create_all` (đã có `bank_statement_imports` và `bank_transactions.source_transaction_id`); dừng nếu ba bảng cũ còn dòng, trừ khi chạy `alembic -x m10_drop_legacy=yes upgrade head` sau khi đã `pg_dump` ba bảng; cảnh báo số người dùng còn cờ `reconciliation.manage` trong `permissions.grant`; downgrade dừng nếu bảng mới có dòng, bảng rỗng thì tạo lại ba bảng cũ rỗng.
- DB dev đã nâng cấp ngày **2026-11-03**, sau khi sao lưu (theo báo cáo dev-backend). Chưa có số đếm 9.2 bước 2 cho staging và production: vẫn là việc bắt buộc trước khi nâng cấp các môi trường đó (9.3 bước 4).
- `alembic upgrade head` từ DB **rỗng** hỏng ở một migration cũ (lỗi kiểu "gateway already exists"), có từ trước M10, không do M10. Repo dựng DB mới bằng `backend/bootstrap_db.py` (`create_all` + `alembic stamp head`). Hệ quả: 9.3 bước 2 chỉ chạy được trên **bản sao khôi phục** của DB thật, không từ DB rỗng; R-08 (lệch `create_all` và Alembic) vẫn còn và cần một việc riêng sửa chuỗi migration cũ.

### 15.10. Yêu cầu phi chức năng thực tế (bổ sung mục 10)

| Hạng mục | Giá trị trong mã | Trạng thái đo |
|---|---|---|
| Thân yêu cầu nhập | ≤ 5.242.880 + 65.536 byte (middleware); nginx 6 MB | Có test (`test_m10_upload_limit.py`) |
| Tệp | ≤ 5 MB, ≤ 5.000 dòng dữ liệu (quét ≤ 5.300), ≤ 30 cột, ô ≤ 2.000 ký tự | Có test |
| Giải nén xlsx | ≤ 50 MB tổng, ≤ 200 mục, tỷ lệ ≤ 100; trang tính ≤ 15 MB, `sharedStrings` ≤ 10 MB, XML khác ≤ 10 MB; ≤ 5.300 x 30 ô mỗi phần | Có test (`test_m10_file_safety.py`) |
| `mapping` | ≤ 8 KB JSON | Có test |
| Phân tích đồng thời | 2 song song + 4 chờ mỗi tiến trình; 1 mỗi cửa hàng; hết giờ 30 s | Có test (`test_m10_load_control.py`) |
| Tần suất | 30 yêu cầu/phút/IP, burst 10 (nginx, chỉ route nhập) | Cấu hình, chưa test tải |
| Giao dịch ghi | `lock_timeout` 5 s, `statement_timeout` 60 s | Có test (`test_m10_b2b_timeout.py`) |
| Ghi 5.000 dòng p95 ≤ 15 s, giữ khóa ≤ 10 s | Mục tiêu mục 10 | **Chưa đo**; có số đo 1.250 dòng (vòng C) |
| Dry-run 5.000 dòng p95 ≤ 5 s | Mục tiêu mục 10 | **Chưa đo** |
| Rematch toàn cục | Lô 1.000 dòng | Có test (`test_m10_c_rematch_load.py`) |
| API đọc p95 ≤ 500 ms, `limit` ≤ 200 | `limit` 1..200 | Chưa đo với 100.000 dòng |

### 15.11. Rủi ro mới và còn lại

| Mã | Mô tả | Xác suất | Tác động | Biện pháp | Người chịu trách nhiệm |
|---|---|:---:|:---:|---|---|
| R-13 | Lần nhập lớn giữ khóa `FOR KEY SHARE`, rồi `FOR UPDATE`, trên tài khoản từ `INSERT` đầu tiên đến commit: thu ngân xác nhận hoặc bán vào cùng tài khoản phải chờ. Chưa đo ở 5.000 dòng | Vừa | Vừa | Đo 5.000 dòng trước phát hành; vượt 10 s thì chọn phương án 15.3.3; khuyến nghị nhập ngoài giờ bán | dev-backend, QA |
| R-14 | Cổng phân tích và giới hạn "1 phân tích mỗi cửa hàng" nằm trong bộ nhớ từng tiến trình; nhiều worker thì mỗi worker một giới hạn | Thấp (hiện 1 tiến trình) | Vừa | Chốt số worker (P-15); nếu > 1, chuyển giới hạn cửa hàng sang khóa tư vấn PostgreSQL như rematch | dev-backend, vận hành |
| R-15 | Bảng gói tạm viết cứng trong `services/subscription.py`; đổi ma trận gói cần triển khai mã | Vừa | Vừa | M12 thay bằng bảng cấu hình (P-11) | dev-backend (M12), chủ dự án |
| R-16 | P-1: `JWT_SECRET_KEY` có giá trị mặc định trong `core/config.py`, không có chốt khởi động theo `ENVIRONMENT` (R-11 cũ). Ngoài M10 nhưng ảnh hưởng phát hành | Cao nếu môi trường không đặt biến | Cao | Chốt khởi động lỗi khi `ENVIRONMENT != development` mà dùng mặc định (P-14) | dev-backend (M1), chủ dự án giao |
| R-17 | P-2: `docker-compose.yml` mở cổng DB `5433` và backend `8002` ra **mọi** interface; gọi thẳng `8002` bỏ qua nginx (mất `limit_req`, mất `access_log off`, mất trần 6 MB; middleware 5 MB + 64 KB vẫn còn); compose chạy `--reload` và `ENVIRONMENT: development`. Ngoài M10 nhưng ảnh hưởng phát hành | Cao | Cao | Bind `127.0.0.1:` cho hai cổng hoặc tường lửa; tách cấu hình production (P-14) | vận hành, chủ dự án |
| R-18 | Tab "Đã xử lý" không lọc được dòng khớp tự động: `processing_status=RESOLVED` gồm cả `MATCHED`/`MANUAL_CONFIRMED` tự sinh lúc nhập (`resolution_action` rỗng); spec 7.6.3 định nghĩa "Đã xử lý" là `resolution_action` có giá trị | Cao (chắc chắn xảy ra) | Thấp | Thêm bộ lọc theo người xử lý (P-12) | BA, dev-backend, dev-frontend |
| R-19 | `COLLECT_REMAINDER` đổi `reconciliations.payment_id` sang khoản mới; khoản cũ (`CANCELLED`) chỉ còn trong audit `after_data.cancelled_payment_id` | Chắc chắn (theo thiết kế mã) | Thấp | Chủ dự án xác nhận (P-10); nếu giữ, ghi vào spec BR-M10-28(d) | chủ dự án, BA |
| R-20 | L-6: nhập tệp, nhập tay, `MATCH_TO_PAYMENT`, `RECORD_OTHER_INCOME` vào tài khoản không `ACTIVE` vẫn ghi sổ (cả `ledger` lẫn M10 không kiểm trạng thái tài khoản) | Thấp | Vừa | Chờ P-13 | chủ dự án, dev-backend |
| R-21 | Thiếu test cho vài nhánh đua: `bank_statement_imports_pkey` (cùng `import_batch_id` trên hai tài khoản), `bank_transactions_pkey` (nhập tay cùng `id` hai tài khoản) | Vừa | Thấp | Thêm test đồng thời hai phiên | QA, dev-backend |
| R-22 | Rematch toàn cục: lô thứ hai trở đi của một tài khoản bị khóa thì phần còn lại bị bỏ mà không vào `skipped_accounts` | Thấp | Thấp | Sửa `rematch._one_account` để báo cả khi `after` khác rỗng; thêm test | dev-backend |
| R-23 | Rematch có `account_id` không chia lô: tài khoản rất nhiều dòng `UNMATCHED` có thể chạm `statement_timeout` (`503`) và giữ khóa lâu | Thấp | Vừa | Dùng chung vòng lô của rematch toàn cục | dev-backend |
| R-24 | Tệp xếp mới nhất lên đầu và có cột số dư bị từ chối (`CHAIN`) | Vừa | Vừa (không nhập được) | BA thu mẫu thật; nếu có, thêm tính năng bộ máy "đảo thứ tự" theo quy trình D-01 | BA, dev-backend |
| R-25 | `error_log` của nginx có thể ghi dòng `request:` (kèm `q`) khi upstream lỗi | Thấp | Vừa | Không bật `error_log` mức debug/info trên môi trường thật | vận hành |
| R-26 | Nâng `FOR KEY SHARE` lên `FOR UPDATE` trên tài khoản có thể deadlock với giao dịch khác cùng giữ `FOR KEY SHARE` | Thấp | Thấp | Đã ánh xạ `409 IMPORT_IN_PROGRESS {DEADLOCK}`, thử lại an toàn | dev-backend |

**Rủi ro cao nhất còn lại:** R-17 (P-2) và R-16 (P-1): không thuộc M10 nhưng là điều kiện phát hành của mọi module, gồm M10. Rủi ro cao nhất của chính M10 là **R-13**: chưa có số đo 5.000 dòng cho thời gian giữ khóa tài khoản.

### 15.12. Điểm cần chủ dự án quyết (mới)

| Mã | Nội dung | Khuyến nghị | Chặn |
|---|---|---|---|
| P-10 | `COLLECT_REMAINDER` đổi `payment_id` của kết quả sang khoản `BANK_TRANSFER` mới (R-19) | Chấp nhận: kết quả trỏ đúng khoản mà giao dịch ngân hàng đã xác nhận (bất biến I-M10-c2, I-M10-k dựa vào đó); khoản cũ truy được qua audit. BA ghi vào BR-M10-28(d) | Không |
| P-11 | Ma trận gói tạm (TRIAL, STANDARD, PRO có; BASIC không) và hạn M12 thay bằng bảng cấu hình | Xác nhận ma trận theo SS 3.4; M12 làm bảng trước khi bán gói trả phí | Phát hành bản thương mại |
| P-12 | Tab "Đã xử lý" (R-18) | Thêm tham số lọc `GET /reconciliation?handled_by=ADMIN` (`resolution_action IS NOT NULL`), không đổi lược đồ; app tab "Đã xử lý" gửi tham số này | Không chặn API; chặn đúng UX tab |
| P-13 | L-6: ghi vào tài khoản không `ACTIVE` (R-20) | Chặn mọi thao tác ghi sổ của M10 với tài khoản `CLOSED` (`422`, mã mới do BA đặt); cho phép `INACTIVE` (tiền vẫn có thể về tài khoản tạm ngừng) | Không |
| P-14 | P-1, P-2 (R-16, R-17) là điều kiện phát hành | Giao việc riêng cho M1 và vận hành trước khi triển khai M10 lên máy chủ | Phát hành |
| P-15 | Số worker uvicorn trên production (R-14) | Giữ 1 worker cho đến khi có số đo; nếu cần nhiều worker, chuyển giới hạn cửa hàng sang khóa tư vấn PostgreSQL | Không |

### 15.13. Chỗ mã mâu thuẫn tài liệu chưa giải quyết

ADR không sửa spec và mã. Danh sách để BA và dev-backend xử lý:

1. Spec 0.3 phần đầu ghi "mã pha 1 ở `backend/app/modules/bank_statements/`": thư mục này **không tồn tại**; mã ở `backend/app/modules/reconciliation/`. BA sửa.
2. Spec 7.6.3: "Đã xử lý: `resolution_action` có giá trị"; API chỉ lọc theo `processing_status`/`result`, không lọc được theo `resolution_action` (R-18, P-12).
3. Spec BR-M10-28(d) không nói `payment_id` sau `COLLECT_REMAINDER`; mã đổi sang khoản mới (P-10).
4. Spec mục 7.2 (bảng lỗi) chưa có: `429 RATE_LIMITED` với `reason` `IMPORT_QUEUE_FULL`, `IMPORT_STORE_BUSY`; `503 OPERATION_TIMEOUT`; `401` sớm từ middleware; các `reason` của `409 IMPORT_IN_PROGRESS` (`LOCK_TIMEOUT`, `DEADLOCK`, `SERIALIZATION_FAILURE`, `REMATCH_RUNNING`) và `409 STATE_CONFLICT` (`PAYMENT_ALREADY_SETTLED`, `UNIQUE_CONFLICT`, `REFERENCE_CONFLICT`, và `DEADLOCK`/`SERIALIZATION_FAILURE` ở `resolve`); `422 IMPORT_FILE_INVALID` `reason = ROW_MONEY_UNREADABLE`, `ANALYSIS_TIMEOUT`; các `reason` mới của `413`. BA bổ sung theo bảng 15.4, 15.5.
5. `rematch` toàn cục không báo tài khoản bị bỏ giữa chừng (R-22), trái mục 8.3 "tài khoản đang nhập → bỏ qua và báo trong `skipped_accounts`". dev-backend sửa.
6. `importer._statement_end_time` lấy dòng cuối có **cả** giao dịch hợp lệ và số dư, còn `statement_end_balance` (từ `integrity`) lấy dòng cuối có số dư kể cả dòng lỗi định dạng (ví dụ `DATE_INVALID`). Khi dòng cuối có số dư bị lỗi ngày, số dư và thời điểm lưu cho dashboard thuộc hai dòng khác nhau. Trường hợp hiếm; dev-backend chọn một quy tắc chung (khuyến nghị: thời điểm rỗng khi dòng có số dư cuối không có ngày hợp lệ).
7. Chỗ lệch D-07 (15.2): `queries._user_names` và `bank_match.list_unverified_manual` đọc bảng của M1.
8. `AccountService.get_in_store`/`AccountView` ở 3.2 chưa có; mã dùng `AccountService.get` trả ORM (15.2).
9. `GET /reconciliation/import-mapping` với tài khoản không phải BANK trả `null` (không phải `422 IMPORT_ACCOUNT_NOT_BANK` như `PUT`). Không sai nghiệp vụ; BA ghi rõ trong spec 7.6.6.

### 15.14. Việc tiếp theo

**dev-backend:** sửa R-22, R-23; chọn quy tắc ở 15.13 điểm 6; M1 mở `UserService.display_names` và `AccountService.get_in_store` (trả dataclass bất biến) rồi bỏ hai chỗ lệch D-07; test R-21; test hiệu năng 5.000 dòng (dry-run và ghi, đo thời gian giữ khóa tài khoản); làm P-12, P-13 sau khi chủ dự án quyết; việc riêng sửa chuỗi migration cũ để `alembic upgrade` chạy được từ DB rỗng.

**dev-frontend:** xử lý `429 RATE_LIMITED` (`IMPORT_QUEUE_FULL`, `IMPORT_STORE_BUSY`), `503 OPERATION_TIMEOUT`, các `reason` mới của `409` như "thử lại sau ít giây" và **giữ nguyên** `import_batch_id`/`id` khi thử lại; tab "Đã xử lý" theo P-12.

**QA:** chạy `backend/tests/reconciliation/invariants.sql` sau mỗi kịch bản; test đồng thời R-21 và R-02 với thứ tự khóa mới (nhập lớn + thu ngân xác nhận cùng tài khoản, đo thời gian chờ); kiểm log không có `q` và tham số SQL.

**BA:** sửa spec theo 15.13 điểm 1-4, 9; thu mẫu sao kê xếp mới nhất lên đầu (R-24).

**Vận hành:** P-14 (cổng, bí mật, cấu hình production), `error_log` của nginx, số đếm 9.2 trên staging/production trước khi nâng cấp.

# ADR-M9-0001: Kiến trúc M9 Thu chi và sổ quỹ nội bộ

- Trạng thái: Chấp nhận về sản phẩm (các điểm mục 13 đã được chủ dự án chốt 2026-10-28); Dev làm theo được ngay
- Ngày: 2026-10-28. Tác giả: Solution Architect. Bản sửa 1 (cùng ngày): thêm D-14 (Q-24 cờ thuế theo phiếu), D-15 (`summary` của `GET /expenses`), chốt đường vào UI theo designer, xác nhận 403 máy chủ cho báo cáo, đóng mục 13.
- Bản sửa 2 (2026-10-29, theo review bảo mật SEC-M9-01/02, CR-M9-05 và quyết định chủ dự án cùng ngày): chuyển quỹ chỉ cho `can_view_balances` (D-08); quản lý danh mục chỉ ADMIN/MANAGER (D-16); endpoint chọn tài khoản không số dư cho M3/M7/M8 (D-17); chống ghi lặp chuyển quỹ (D-18); `begin_snapshot` dùng rollback (D-19); làm chặt schema M1 và chặn ghi khi hết hạn cho `accounts` (D-20).
- Bản sửa 3 (2026-10-29, đồng bộ với cài đặt của dev-backend: 681 test đạt, migration đã chạy trên bản sao): chỉ mục chống lặp chuyển quỹ là `uq_account_txn_transfer_once (ref_type, ref_id, account_id)`, revision `j4f6b8d0e2a4_account_transfer_once.py` (5.5, D-18); so "cùng nội dung" chuyển quỹ trực tiếp trên hai dòng sổ cái, không `request_hash` (D-18); `GET /supplier-debts/payment-accounts` đã có từ M7, M9 không đổi (D-17, E13, B2b); `TransactionResponse.balance_after` là `int` (B2); chuỗi M1 cắt khoảng trắng + NFC, `account_holder`/`branch` rỗng → `null` (D-20); CR-M9-22 và test tự động so lược đồ alembic–`create_all` (CR-M9-28) bỏ lại vì ngoài khuôn khổ M9, thay bằng kiểm thủ công đã làm (5.4).
- Đầu vào: `frontend/doc/specs/m9-spec.md` (BA, bản 1.1), `frontend/doc/design/m9-design.md` (UI designer), `frontend/doc/agent/SYSTEM_SPECIFICATION.md` (SS), `DATABASE_SPECIFICATION.md` (DB), `PROJECT_MODULES_ROADMAP.md` (RM) mục 4, 5, 6.1, 6.9; mã nguồn nhánh `feature/m8`; báo cáo QA `REPORT-M8-RERUN-20261028.md`, `REPORT-M7-RETEST2-20261028.md`.
- Thứ tự ưu tiên khi mâu thuẫn: quyết định chủ dự án 2026-10-28 > ADR này > spec BA (nhãn `[CHỜ Q-xx]`, `[ĐỀ XUẤT]`) > RM/SS/DB.

## Mục lục

1. [Bối cảnh và hiện trạng đã kiểm](#1-bối-cảnh-và-hiện-trạng-đã-kiểm)
2. [Tóm tắt quyết định](#2-tóm-tắt-quyết-định)
3. [Ranh giới module và sơ đồ phụ thuộc](#3-ranh-giới-module-và-sơ-đồ-phụ-thuộc)
4. [Lược đồ đích](#4-lược-đồ-đích)
5. [Kế hoạch migration](#5-kế-hoạch-migration)
6. [Hợp đồng API](#6-hợp-đồng-api)
7. [Ranh giới giao dịch và thứ tự khóa](#7-ranh-giới-giao-dịch-và-thứ-tự-khóa)
8. [Báo cáo sổ quỹ](#8-báo-cáo-sổ-quỹ)
9. [Bảo mật: cách ly cửa hàng, không lộ số dư, quyền, nhật ký](#9-bảo-mật)
10. [Chế độ chỉ đọc khi EXPIRED](#10-chế-độ-chỉ-đọc-khi-expired)
11. [Phân việc dev-backend và dev-frontend](#11-phân-việc)
12. [NFR và rủi ro](#12-nfr-và-rủi-ro)
13. [Điểm cần chủ dự án quyết](#13-điểm-cần-chủ-dự-án-quyết)
14. [Hệ quả và việc BA cần cập nhật trong spec](#14-hệ-quả)

---

## 1. Bối cảnh và hiện trạng đã kiểm

### 1.1. Quyết định của chủ dự án (2026-10-28), ADR này tuân theo
| Mã | Nội dung |
|---|---|
| P-1 | Hủy phiếu chỉ ADMIN (`account.manage`), bắt buộc lý do, sinh dòng sổ cái đối ứng, phiếu thành `VOIDED`, ghi `OperationHistory` |
| P-2 | `expense_time`: mặc định lúc máy chủ nhận request; lùi tối đa 30 ngày **lịch** giờ VN (mốc sớm nhất = 00:00 VN của ngày hôm-nay-VN − 30); không tương lai; không dung sai |
| P-3 | Hủy phiếu thu khác áp BR-CASH-01: thiếu số dư → `422 ACCOUNT_BALANCE_INSUFFICIENT`, `details` chỉ có `required` |
| P-4 | MANAGER xem báo cáo sổ quỹ mọi tài khoản, chỉ xem |
| P-5 | `occurred_at` của dòng sổ cái = thời điểm ghi (không phải `expense_time`) |
| P-6 | STAFF được cấp `cashbook.write`: lập và xem phiếu, chọn tài khoản qua danh sách không số dư; KHÔNG xem báo cáo sổ quỹ/số dư; không hủy |
| P-7 | Ghi `OperationHistory` cho lập phiếu, hủy phiếu, thao tác danh mục |
| P-8 | Hủy khi tài khoản `CLOSED` → `422 ACCOUNT_CLOSED`; `INACTIVE` cho phép |
| P-9 | Không seed danh mục |
| P-10 | Mã phiếu `PC` (chi) và `PT` (thu khác), tăng dần theo cửa hàng, hai bộ đếm riêng; hủy rồi lập lại dùng mã mới |
| P-11 | Xuất báo cáo thuộc M11, ngoài M9 |
| P-12 | Giá trị tiền ≤ `MAX_MONEY_VND` (`backend/app/core/limits.py`, = 10.000.000.000.000) |

### 1.2. Hiện trạng đã kiểm (chỉ đọc)
| Hạng mục | Kết quả kiểm | Hệ quả |
|---|---|---|
| Dữ liệu `expenses`, `expense_categories` (DB local `postax_db`, container `postax-local-postgres`, user `postax_user`) | `count(*) = 0` cả hai bảng; `alembic_version = h2c4e6a8b0d1` | Đổi khóa sang UUID không mất dữ liệu (Q-14) |
| Sổ cái `account_transactions` | 11.686 dòng; không có dòng `EXPENSE_OUT`/`INCOME_IN`; `txn_type` là `varchar(30)` (không phải enum PostgreSQL); chỉ mục `(account_id, occurred_at)`, `(store_id, occurred_at)`, `(ref_type, ref_id)` | Không cần sửa enum DB; chỉ mục sẵn có đủ cho báo cáo |
| Tài khoản nhiều dòng nhất | 991 dòng | Tính tồn đầu bằng `SUM` là đủ nhanh, chưa cần bảng chốt số dư |
| Collation DB | `en_US.utf8`; `lower('ĐIỆN Ưu Ý') = 'điện ưu ý'` | Chỉ mục duy nhất `lower(name)` chạy đúng với tiếng Việt |
| Mã nguồn `AccountTxnType` | Đã có `EXPENSE_OUT`, `INCOME_IN`; frontend `AccountStyle.kt` đã có nhãn cho hai giá trị này | Dùng lại hai giá trị này (mục 2, D-02) |
| `ledger.py` | `lock_account` có `populate_existing` (sửa M8-BUG-01), `ensure_balance_sufficient` chỉ trả `required`, `post_transaction`, `next_document_code` (INSERT ON CONFLICT, khóa dòng bộ đếm tới commit) | M9 dùng lại, không tự cộng trừ số dư |
| Chống lặp M3/M5/M8 | Cột `request_hash varchar(64)` = SHA-256 nội dung chuẩn hóa; `_find_replay` trước và sau khóa; bắt `IntegrityError` trùng khóa chính rồi tra lại | M9 làm y hệt (Q-18) |
| `audit()` / `audit_logs` | Bảng code `audit_logs` (`function_module`, `action_type`, `target_entity`, `target_id`, `changes_summary`); không có `before_data`, `after_data`, `device_id` (lệch DB `OperationHistory`, spec M-12) | Thêm 3 cột tùy chọn (mục 4.3) |
| **Rò số dư ở M1** | `accounts/controller.py::_viewer` cho mọi người có `cashbook.write` gọi `GET /accounts`, `/accounts/summary`, `/accounts/{id}`, `/accounts/{id}/transactions` (đều có `current_balance`/`balance_after`); `POST /accounts/transfer` trả `balance_after` của hai chân | Mâu thuẫn P-6 ngay khi ADMIN cấp `cashbook.write` cho STAFF. Phải sửa cùng M9 (mục 9.2) |
| Frontend | `AppFeature.ACCOUNTS_AND_CASHBOOK` hiện khi có `cashbook.write` → STAFF được cấp sẽ thấy màn tài khoản có số dư | Sửa cùng M9 (mục 11.3) |
| Phân trang hiện có | `core/pagination.py`: cursor mờ nhưng bên trong là offset | Danh sách phiếu sắp theo `expense_time` (lùi ngày chèn giữa danh sách) nên offset gây lặp/sót: M9 dùng cursor keyset (mục 6.2) |
| Thanh điều hướng | `Reports`, `Reconciliation` là màn trống (3 dòng); ADMIN đang có 5 tab | Không thêm tab; đường vào M9 qua menu Thêm (đã chốt theo designer, mục 11.3) |

### 1.3. Rủi ro roadmap được đánh giá lại
| Rủi ro RM | Liên quan M9? | Đánh giá |
|---|---|---|
| `create_all` cạnh Alembic (`bootstrap_db.py`: DB rỗng thì `create_all` + `stamp head`) | Có | Mô hình ORM và migration phải sinh đúng cùng lược đồ; migration phải bỏ qua bước đã có (mẫu M8). Thêm kiểm tra so lược đồ (mục 5.4) |
| Webhook đối soát cũ | Không | M9 không nhận webhook |
| Bí mật mặc định | Không trực tiếp | M9 không thêm bí mật; cursor không ký (chỉ chứa thời điểm và id, không có dữ liệu nhạy cảm, máy chủ vẫn lọc `store_id`) |
| Refresh token còn trường rỗng | Không | M9 dùng access token hiện hành; thu hồi quyền dựa `tokenVersion` |

---

## 2. Tóm tắt quyết định

| Mã | Câu hỏi | Quyết định | Phương án đã loại (lý do) |
|---|---|---|---|
| D-01 (Q-14) | Đổi `id` `expenses`, `expense_categories` sang UUID? | **Có.** `expenses.id` UUID do máy khách sinh (UUIDv7); `expense_categories.id` UUIDv7 do máy chủ sinh. Bảng cũ rỗng nên tạo lại bảng | Giữ `bigint` (không dùng được làm `id` chống lặp do máy khách sinh, lệch DB và D1); thêm cột `client_id` UUID bên cạnh `bigint` (hai định danh, dữ liệu suy ra, mọi API phải chọn một) |
| D-02 (Q-03, M-05) | Loại giao dịch sổ cái và dòng đối ứng | **Phương án A** với tên đang có trong mã: phiếu chi `txn_type = EXPENSE_OUT`, phiếu thu `INCOME_IN`, `ref_type = EXPENSE`, `ref_id = expense.id`. Dòng đối ứng **giữ `txn_type` gốc**, đảo dấu, `ref_type = EXPENSE_VOID`, cùng `ref_id` | B: thêm `EXPENSE_VOID`/`INCOME_VOID` (thêm loại, M11 phải loại trừ thêm, không có lợi gì vì `ref_type` đã phân biệt); dùng tên DB `EXPENSE`/`OTHER_INCOME` (lệch với `PAYMENT_IN`, `REFUND_OUT`... đang chạy và nhãn UI đã có; sổ cái chỉ có một hệ tên) |
| D-03 (Q-06) | Trùng tên danh mục | Duy nhất theo `(store_id, type, lower(name))`, `name` lưu đã cắt khoảng trắng và chuẩn hóa NFC; tính cả `INACTIVE` (V1 không có xóa); ràng buộc ở DB bằng chỉ mục duy nhất; lỗi `409 EXPENSE_CATEGORY_NAME_ALREADY_USED` | Kiểm ở tầng ứng dụng (lọt khi song song, đúng lỗi QA-M2-RR-01); cột `name_key` lưu sẵn (dữ liệu suy ra); duy nhất theo cửa hàng không kể loại (chặn "Thanh lý" vừa thu vừa chi, không cần thiết vì hai loại hiển thị ở hai danh sách riêng) |
| D-04 (Q-11) | Báo cáo "tất cả tài khoản": chuyển quỹ gộp hay loại | **Gộp** cả hai chân vào `total_in`/`total_out`, kèm `breakdown` theo `txn_type` để màn hình tách "chuyển nội bộ" | Loại cả hai chân: đẳng thức vẫn đúng (hai chân bù nhau) nhưng tổng không còn bằng tổng các dòng `items`, phải có hai công thức theo phạm vi, khó kiểm và dễ sai |
| D-05 (Q-18) | Cách so "cùng nội dung" khi gửi lại `id`; `id` riêng cho hủy | Cột `request_hash` SHA-256 trên payload **đã chuẩn hóa** (mục 6.4), như M3/M5/M8. Hủy **không** có `id` riêng: tính lặp được bảo đảm bằng trạng thái (`ACTIVE → VOIDED` một lần, khóa dòng); lần gửi lại trả `409 EXPENSE_ALREADY_VOIDED` kèm `details` người/giờ hủy để máy khách hiển thị thành công | So từng cột đã lưu (dễ lệch khi thêm trường, chuẩn hóa ở hai nơi); bảng idempotency chung (SS 4.7 không cần); cột `void_request_id` (thêm trường chỉ để đổi 409 thành 200, máy khách đã có cách xử lý) |
| D-06 (Q-19) | Giới hạn | `amount` 1..`MAX_MONEY_VND`; `recipient_name` ≤ 255; `description` ≤ 1000; `reason` 1..500 (sau cắt khoảng trắng, như M3); tên danh mục 1..255; `limit` mặc định 50, tối đa 200; kỳ báo cáo tối đa **366 ngày** (`400 REPORT_RANGE_TOO_LARGE`, dùng lại mã M11) | `reason` ≥ 3 như M1 (không có lý do nghiệp vụ, khác M3 cùng loại thao tác hủy); không giới hạn kỳ (truy vấn không chặn được) |
| D-07 (Q-20) | Lọc `account_id`/`category_id` của cửa hàng khác | **`404 NOT_FOUND`**, giống id không tồn tại (BR-SEC-02), ở cả `GET /expenses` và `GET /cashbook/report` | Trả rỗng (hai API cùng tham số trả hai kiểu khác nhau; không lợi bảo mật vì không phân biệt "không có" và "của người khác") |
| D-08 | Ai xem số dư (và ai chuyển quỹ, bản sửa 2) | Hàm duy nhất `can_view_balances(user)` = có `account.manage` **hoặc** (vai trò `MANAGER` **và** có `cashbook.write`). Dùng cho báo cáo sổ quỹ, các API số dư M1 **và `POST /accounts/transfer`** (chủ dự án chốt 2026-10-29: chuyển quỹ là kênh dò số dư SEC-M9-02, nên chỉ người đã xem được số dư mới chuyển; STAFF được cấp `cashbook.write` không chuyển quỹ). `/auth/me` trả thêm `can_view_balances` | Cờ mới `balance.view` (đúng nguyên tắc "kiểm cờ" nhưng phải sửa bảng cờ SS 3.1, UI quản lý nhân viên; để sau nếu chủ dự án muốn ủy quyền xem số dư); kiểm tên vai trò rải rác ở từng router (đã gây rò ở M1) |
| D-09 | Danh sách tài khoản cho người không xem số dư | Endpoint mới **`GET /cashbook/account-options`** (cờ `cashbook.write`): `id`, `name`, `account_type`, `bank_name`, `is_default`, `status`; không số dư, không `allow_negative`. Mọi vai trò dùng nó trong form (AC-M9-102). **Spec v1.1 DC-5, mục 3.1 (dòng STAFF được cấp) và BR-M9-04 đang ghi `GET /pos/payment-options`: phải sửa theo D-09** | Dùng lại `GET /pos/payment-options` (cần `sale.create`: thu hồi bán hàng làm hỏng thu chi; ngữ nghĩa "nhận tiền" và `methods` của M5; tạo phụ thuộc M9 → M5 trái RM mục 2) |
| D-10 | Số dư trong API phiếu | `GET/POST /expenses...` **không bao giờ** trả `balance_after` hay số dư, với mọi vai trò. Số dư chỉ có ở `GET /cashbook/report` | Trả có điều kiện theo vai trò (mỗi điểm tuần tự hóa là một chỗ có thể rò; spec AC-M9-57 đơn giản hơn khi không ai thấy) |
| D-11 | Phân trang | Cursor **keyset** mờ (base64 JSON của khóa sắp xếp) cho `GET /expenses`, `GET /expense-categories`, `GET /cashbook/report`; trả `next_cursor`, `total` | Offset hiện có (lặp/sót khi phiếu lùi ngày chèn vào giữa) |
| D-12 | Nhật ký | Dùng `services/audit.py::audit()` (bảng `audit_logs` là hiện thực `OperationHistory`), mở rộng 3 tham số tùy chọn `before`, `after`, `device_id` và 3 cột tương ứng | Bảng lịch sử riêng cho phiếu (cấm theo nguyên tắc mục 4); chỉ nhồi vào `changes_summary` (không kiểm được `before_data`/`after_data`/`device_id` như spec BR-M9-29) |
| D-13 | Kiểu enum | `varchar` + `CHECK` + `StrEnum` trong `app/db/enum.py` (như mọi bảng hiện có) | Enum PostgreSQL (DB spec dùng, nhưng mã chưa dùng ở đâu; đổi giá trị cần `ALTER TYPE`) |
| D-14 (Q-24, DC-8) | Đổi `is_tax_deductible` của danh mục không sửa ngược phiếu cũ: lưu thế nào | **Chụp cờ vào phiếu**: cột `expenses.is_tax_deductible boolean NOT NULL`, chép từ danh mục trong giao dịch lập phiếu (danh mục đang khóa `FOR SHARE`, nên một `PATCH` cờ song song hoặc xảy ra trước, hoặc sau, không lẫn). Bất biến sau khi lập (phiếu không sửa). M11 đọc cờ trên phiếu, không đọc danh mục. API phiếu trả `is_tax_deductible` (cờ tại thời điểm lập) ở mức phiếu; `category.is_tax_deductible` là cờ hiện hành của danh mục | Bảng lịch sử cờ theo thời điểm của danh mục (mỗi truy vấn thuế phải JOIN theo khoảng hiệu lực với `expense_time` hay `created_at`, dễ sai biên, thêm bảng lịch sử riêng trái nguyên tắc mục 4); đọc cờ danh mục lúc báo cáo (sửa ngược, trái DC-8) |
| D-15 | Thẻ tổng danh sách phiếu (designer C-5) | **Chấp nhận**: `GET /expenses` trả `summary {total_expense, total_other_income, count}` theo cùng bộ lọc, **chỉ tính phiếu `ACTIVE`**; một truy vấn tổng hợp; giống hệt mọi trang. Chỉ là tổng số tiền các phiếu mà người gọi đã được xem từng phiếu, không phải số dư tài khoản, nên trả cho mọi người có `cashbook.write` | Để app tự cộng các trang đã tải (sai khi còn trang sau); endpoint tổng riêng (thêm một lượt gọi cùng bộ lọc, hai nơi phải giữ cùng logic lọc) |
| D-16 (bản sửa 2) | Ai quản lý danh mục (tạo, sửa, ngừng, kích hoạt) | Chủ dự án chốt 2026-10-29: chỉ ADMIN hoặc MANAGER có `cashbook.write`, qua hàm `can_manage_expense_categories`; `/auth/me` trả `can_manage_expense_categories`. STAFF được cấp `cashbook.write` chỉ `GET /expense-categories` và chọn danh mục `ACTIVE` khi lập phiếu | Cho mọi người có `cashbook.write` (STAFF đổi được `is_tax_deductible`, ảnh hưởng số liệu thuế từ lúc đổi, DC-8); cờ mới `expense_category.manage` (phải sửa bảng cờ SS 3.1 và UI cấp quyền; để sau nếu cần ủy quyền) |
| D-17 (bản sửa 2) | Chọn tài khoản không số dư ở module khác (sau khi B2 khóa `GET /accounts` cho người không xem số dư, màn nhập kho và trả nợ NCC của STAFF được cấp `import.create`/`debt.pay` sẽ hỏng vì đang gọi `GET /accounts`) | Một endpoint cho mỗi module, cùng cờ với thao tác ghi của module đó: mới `GET /import-receipts/payment-accounts` (`import.create`), mới `GET /returns/refund-accounts` (`return.create`); `GET /supplier-debts/payment-accounts` (`debt.pay`) **đã có từ M7, M9 không đổi** (bản sửa 3). Hai endpoint mới và `GET /cashbook/account-options` (`cashbook.write`) gọi chung `AccountService.options(db, store_id, include_inactive=False)`, trả schema chung `AccountOption` (`id`, `name`, `account_type`, `bank_name`, `is_default`, `status`), chỉ tài khoản `ACTIVE` (chỉ `cashbook/account-options` có `include_inactive`). `/cashbook/account-options` giữ nguyên cờ `cashbook.write` | Nới `cashbook/account-options` cho nhiều cờ (endpoint M9 thành điểm phụ thuộc của M3/M7/M8, sai hướng đồ thị mục 3.3; quyền đọc tách khỏi quyền ghi của từng module); endpoint chung `GET /accounts/options` nhận "bất kỳ cờ nào trong danh sách" (một danh sách cờ hợp lệ phải sửa mỗi khi thêm module, khó kiểm; thu hồi một cờ không rõ còn được đọc hay không; khác quy ước "đọc theo cờ của thao tác" của `/pos/payment-options`) |
| D-18 (bản sửa 2, SEC-M9-01) | Chống ghi lặp chuyển quỹ M1 | Sửa `AccountService.transfer` như mẫu chống lặp M9: (1) tra `ref_type='ACCOUNT_TRANSFER' AND ref_id=id` trước, (2) khóa hai tài khoản theo id tăng dần, (3) **tra lại sau khi khóa** (đang giữ khóa nên request cùng id song song phải chờ, rồi thấy dòng đã ghi), (4) chỉ mục duy nhất một phần `uq_account_txn_transfer_once (ref_type, ref_id, account_id) WHERE ref_type = 'ACCOUNT_TRANSFER'` làm chốt cuối (vi phạm → rollback → tra lại → 200/409; mục 5.5). So "cùng nội dung" (bản sửa 3, theo cài đặt): so trực tiếp bộ (cửa hàng, tài khoản nguồn = dòng `TRANSFER_OUT`, tài khoản đích = dòng `TRANSFER_IN`, `amount`, `note` đã chuẩn hóa: cắt khoảng trắng, NFC, rỗng → null) đọc từ hai dòng sổ cái đã ghi với request; khác bất kỳ phần nào → `409 DUPLICATE_REQUEST`. Không tính và không lưu `request_hash`: hiệu lực tương đương hash của cùng bộ trường, ít bước hơn | Thêm cột `request_hash` trên `account_transactions` (cột trên mọi dòng sổ cái chỉ để phục vụ một thao tác; hai dòng của một lần chuyển đã đủ để dựng lại nội dung); bảng chống lặp chung (SS 4.7 không cần) |
| D-19 (bản sửa 2, CR-M9-05) | Kết thúc giao dịch ngầm trước khi mở ảnh chụp `REPEATABLE READ` (`expenses/common.py::begin_snapshot`) | Dùng **`await db.rollback()`** thay cho `commit()`, rồi `SET TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY` là lệnh đầu tiên của giao dịch mới. Lý do: giao dịch đang mở chỉ chứa các lệnh đọc của bước xác thực; `commit()` sẽ âm thầm ghi mọi thay đổi chưa flush nếu có (lỗi lập trình bị che), `rollback()` không ghi gì. Hệ quả: đối tượng ORM bị expire, nên handler phải chụp `store_id`, `user_id`, `role`, `permissions` thành giá trị thuần (như `pos.actor.Actor`) **trước** `begin_snapshot`; không truy cập thuộc tính `User` sau đó (lazy load trong async lỗi) | Giữ `commit()` (rủi ro ghi ngầm); mở session riêng cho truy vấn đọc (thêm kết nối mỗi request) |
| D-20 (bản sửa 2) | Làm chặt schema M1 (cùng đợt B2) | `amount` của chuyển quỹ, `opening_balance` khi tạo tài khoản, `actual_balance` khi điều chỉnh: `StrictInt`; chuyển quỹ 1..`MAX_MONEY_VND`, `opening_balance` 0..`MAX_MONEY_VND`, `actual_balance` −`MAX_MONEY_VND`..`MAX_MONEY_VND` (điều chỉnh cho tài khoản cho phép âm); ngoài miền → `400 VALIDATION_FAILED` `fields` (M1 không có mã riêng như `EXPENSE_AMOUNT_INVALID`). Trường chữ (`name`, `note`, `reason`, `description`, thông tin ngân hàng) được cắt khoảng trắng hai đầu và chuẩn hóa NFC (bản sửa 3, theo cài đặt); `account_holder`, `branch` rỗng sau cắt → `null`. Các trường này **và các trường chữ M9** từ chối ký tự điều khiển Unicode loại `Cc` (ngoại lệ duy nhất: `\n` được phép ở trường nhiều dòng `description`, `note`; `\t`, `\r` và mọi `Cc` khác bị từ chối ở mọi trường) và ký tự điều hướng bidi (U+200E, U+200F, U+202A–U+202E, U+2066–U+2069) → `400 VALIDATION_FAILED`. Mọi endpoint ghi của `accounts` (tạo, sửa, đóng, điều chỉnh, chuyển quỹ) thêm `require_writable_store` sau dependency quyền | Kẹp giá trị hoặc lọc bỏ ký tự lạ (âm thầm đổi dữ liệu người dùng nhập, khó truy vết); chỉ chặn bidi ở UI (máy chủ phải tự kiểm) |

---

## 3. Ranh giới module và sơ đồ phụ thuộc

### 3.1. Module mới `backend/app/modules/expenses/` (M9)
Sở hữu bảng: `expense_categories`, `expenses`, các dòng `document_sequences` có `doc_type` `EXPENSE` và `OTHER_INCOME`. Không đọc/ghi trực tiếp bảng của module khác, trừ qua các service công khai dưới đây.

| M9 gọi | Service công khai (chủ sở hữu) | Ghi chú |
|---|---|---|
| Khóa tài khoản, ghi sổ cái | `services/ledger.py`: `lock_account`, `post_transaction`, `next_document_code`, `utcnow`, `VN_TZ` (M1) | Đã có |
| Đọc sổ cái cho báo cáo | `services/ledger.py` **thêm**: `sum_before(db, store_id, account_id, at)`, `period_breakdown(db, store_id, account_id, start, end)`, `list_entries(db, store_id, account_id, start, end, after, limit)`, `count_entries(...)` (M1) | Mới, chỉ đọc. `account_id = None` nghĩa là toàn cửa hàng |
| Danh sách tài khoản không số dư | `modules/accounts/service.py` **thêm** `AccountService.options(db, store_id, include_inactive) -> list[AccountOption]` (M1); schema `AccountOption` đặt ở `modules/accounts/schemas.py` | Mới; M3, M8 cũng gọi hàm này cho E11, E12 (D-17), nên M3/M8 → M1, không qua M9. E13 của M7 đã có từ trước |
| Kiểm tài khoản thuộc cửa hàng (bộ lọc) | `AccountService.exists_in_store(db, store_id, account_id) -> bool` (M1) | Mới |
| Quyền | `core/permissions.py` **thêm** `can_view_balances(role, perms)`; `dependencies/auth.py` **thêm** `require_balance_viewer`, `require_writable_store` | Mới |
| Gói | `services/subscription.py::ensure_writable` (M12) | Đã có |
| Nhật ký | `services/audit.py::audit` (mở rộng tham số) | Sửa tương thích ngược |

| Module khác gọi M9 (sau này) | Service công khai M9 |
|---|---|
| M11 (đọc chi phí được trừ, thu khác) | `expenses.service.ExpenseQuery.list_for_tax(db, store_id, start, end)`: phiếu `ACTIVE`, kèm `type`, `is_tax_deductible` **của phiếu** (cờ chụp lúc lập, D-14), không đọc cờ hiện hành của danh mục |
| M10 (xử lý sai lệch sinh phiếu, Q-21) | `expenses.service.ExpenseService.post_expense(db, actor, spec, *, commit=False)`: cùng thứ tự khóa mục 7; M10 không tự ghi bảng `expenses` |

### 3.2. Phân lớp
- Backend: `controller.py` (router, phụ thuộc quyền/gói, mã HTTP 200/201) → `service.py`/`categories.py`/`report.py` (nghiệp vụ, giao dịch, khóa) → truy vấn SQLAlchemy trong service (module nhỏ, không tách `repository.py` riêng; tách khi > 1 file service dùng chung truy vấn) → `db/models/expense.py`.
- Android: Screen → ViewModel (MVI) → UseCase → `CashbookRepository` (interface, `domain/repository`) → `CashbookRepositoryImpl` (Retrofit `CashbookApiService`). Không dùng Room cho M9 (chỉ online, BR-POS-10).

### 3.3. Sơ đồ phụ thuộc (không chu trình)
```mermaid
graph TD
    M1["M1 ledger, accounts, permissions, audit"]
    M12["M12 subscription.ensure_writable"]
    M9["M9 expenses (categories, expenses, cashbook report)"]
    M10["M10 doi soat (sau nay)"]
    M11["M11 bao cao thue (sau nay)"]
    M9 --> M1
    M9 --> M12
    M12 --> M1
    M10 -.->|post_expense| M9
    M11 -.->|list_for_tax| M9
    M10 --> M1
    M11 --> M1
```
M1 không gọi M9: báo cáo sổ quỹ gắn `expense_code` bằng truy vấn phía M9 (mục 8.4), không bằng JOIN trong `ledger.py`.

---

## 4. Lược đồ đích

### 4.1. `expense_categories`
| Cột | Kiểu | Ràng buộc |
|---|---|---|
| `id` | `uuid` | PK; UUIDv7 máy chủ sinh |
| `store_id` | `uuid` | NOT NULL, FK `stores.id` |
| `name` | `varchar(255)` | NOT NULL; đã cắt khoảng trắng hai đầu, NFC; `CHECK (char_length(btrim(name)) BETWEEN 1 AND 255)` |
| `type` | `varchar(20)` | NOT NULL; `CHECK (type IN ('EXPENSE','OTHER_INCOME'))`; bất biến (service không cho sửa) |
| `is_tax_deductible` | `boolean` | NOT NULL DEFAULT `true` |
| `status` | `varchar(20)` | NOT NULL DEFAULT `'ACTIVE'`; `CHECK (status IN ('ACTIVE','INACTIVE'))` |
| `created_at` | `timestamptz` | NOT NULL DEFAULT `now()` |

Chỉ mục:
- `uq_expense_categories_store_type_name_ci` UNIQUE `(store_id, type, lower(name))`. Phục vụ cả kiểm trùng song song (AC-M9-13) và truy vấn danh sách theo cửa hàng (tiền tố `store_id`).
- Không thêm chỉ mục khác (danh sách mỗi cửa hàng vài chục dòng).

Không có `updated_at` (DB không có; lịch sử sửa nằm ở nhật ký).

### 4.2. `expenses`
| Cột | Kiểu | Ràng buộc |
|---|---|---|
| `id` | `uuid` | PK; UUID máy khách gửi (`id` chống lặp) |
| `store_id` | `uuid` | NOT NULL, FK `stores.id` |
| `expense_code` | `varchar(20)` | NOT NULL; `PC` + 6 số hoặc `PT` + 6 số (`next_document_code`, độ rộng tối thiểu 6, quá 999.999 thì dài hơn) |
| `category_id` | `uuid` | NOT NULL, FK `expense_categories.id` |
| `account_id` | `uuid` | NOT NULL, FK `accounts.id` |
| `created_by` | `uuid` | NOT NULL, FK `users.id` |
| `amount` | `bigint` | NOT NULL; `CHECK (amount BETWEEN 1 AND 10000000000000)` (= `MAX_MONEY_VND`; khi đổi hằng số phải có migration đổi CHECK) |
| `expense_time` | `timestamptz` | NOT NULL (UTC) |
| `is_tax_deductible` | `boolean` | NOT NULL; chép từ `expense_categories.is_tax_deductible` lúc lập phiếu (D-14); không bao giờ cập nhật. Với phiếu `OTHER_INCOME` vẫn chép, M9 không dùng |
| `recipient_name` | `varchar(255)` | NULL |
| `description` | `text` | NULL; ứng dụng chặn > 1000 ký tự |
| `status` | `varchar(20)` | NOT NULL DEFAULT `'ACTIVE'`; `CHECK (status IN ('ACTIVE','VOIDED'))` |
| `voided_at` | `timestamptz` | NULL |
| `voided_by` | `uuid` | NULL, FK `users.id` |
| `void_reason` | `text` | NULL |
| `request_hash` | `varchar(64)` | NOT NULL; SHA-256 hex của payload chuẩn hóa (mục 6.4) |
| `created_at` | `timestamptz` | NOT NULL DEFAULT `now()` |

Ràng buộc thêm:
- `ck_expenses_void_fields`: `(status = 'VOIDED') = (voided_at IS NOT NULL AND voided_by IS NOT NULL AND void_reason IS NOT NULL)`; và khi `ACTIVE` thì cả ba NULL (biểu thức trên đã bao).

Chỉ mục (theo truy vấn chính, không thêm "phòng khi"):
| Chỉ mục | Truy vấn phục vụ |
|---|---|
| `uq_expenses_store_code` UNIQUE `(store_id, expense_code)` | DB 607; tra theo mã |
| `ix_expenses_store_time` `(store_id, expense_time DESC, id DESC)` | `GET /expenses` (sắp, lọc ngày, keyset) và `summary` cùng bộ lọc; các bộ lọc `account_id`, `category_id`, `type`, `status` lọc thêm trên tập đã thu hẹp theo cửa hàng |
| PK `id` | tra phiếu, chống lặp, gắn `expense_code` vào dòng sổ cái báo cáo |

Không lưu: `type` của phiếu (suy từ danh mục, `type` danh mục bất biến), `payment_method` (suy từ loại tài khoản, DB 978), số dư. `is_tax_deductible` của phiếu **không** phải dữ liệu suy ra: cờ danh mục đổi được, cờ phiếu giữ giá trị tại thời điểm lập (DC-8).

Bất biến (QA kiểm bằng SQL):
- I-M9-a: mỗi `expenses` có đúng 1 dòng `account_transactions` `ref_type='EXPENSE' AND ref_id=id`, `account_id` = phiếu, `signed_amount = -amount` (chi) hoặc `+amount` (thu), `txn_type` = `EXPENSE_OUT`/`INCOME_IN`.
- I-M9-b: `status='VOIDED'` ⇔ có đúng 1 dòng `ref_type='EXPENSE_VOID' AND ref_id=id`, cùng `txn_type` và `account_id`, `signed_amount` = −(dòng gốc).
- I-M9-c: `expense_code` khớp `^PC\d{6,}$` khi danh mục `EXPENSE`, `^PT\d{6,}$` khi `OTHER_INCOME`.
- I-M9-d: `expenses.is_tax_deductible` bằng giá trị `after_data.is_tax_deductible` của bản ghi nhật ký danh mục gần nhất trước `created_at` của phiếu (hoặc giá trị lúc tạo danh mục nếu chưa đổi lần nào). QA dùng để kiểm AC-M9-112.

### 4.3. `audit_logs` (hiện thực `OperationHistory`, thêm cột tương thích ngược)
| Cột thêm | Kiểu | Ghi chú |
|---|---|---|
| `before_data` | `jsonb` NULL | trạng thái trước (chỉ khóa thay đổi) |
| `after_data` | `jsonb` NULL | trạng thái sau |
| `device_id` | `varchar(100)` NULL | từ tiêu đề `X-Device-Id` (cắt 100 ký tự) |

Module cũ không đổi (tham số mặc định `None`). Không thêm chỉ mục (M9 không có màn xem nhật ký).

### 4.4. `document_sequences` (không đổi lược đồ)
Hai `doc_type` mới: `EXPENSE` → tiền tố `PC`, `OTHER_INCOME` → tiền tố `PT`. Dòng bộ đếm tạo khi lập phiếu đầu tiên (`INSERT ... ON CONFLICT DO UPDATE ... RETURNING`), khóa tới commit, rollback trả lại số (AC-M9-20, 46). Mã phiếu `VOIDED` không cấp lại (bộ đếm chỉ tăng).

### 4.5. `account_transactions` (không đổi lược đồ)
Giá trị mới: `txn_type` `EXPENSE_OUT`, `INCOME_IN` (đã có trong `AccountTxnType`, chưa có dòng nào); `ref_type` `EXPENSE`, `EXPENSE_VOID`. `note` của dòng: `"Phiếu chi PC000123"`, `"Phiếu thu PT000045"`, `"Hủy phiếu chi PC000123"`.

### 4.6. Enum trong `app/db/enum.py`
```
ExpenseType: EXPENSE, OTHER_INCOME
ExpenseStatus: ACTIVE, VOIDED
ExpenseCategoryStatus: ACTIVE, INACTIVE
```

---

## 5. Kế hoạch migration

### 5.1. Revision
- Tệp: `backend/migrations/versions/i3e5a7c9d1f3_m9_expenses_cashbook.py`
- `revision = "i3e5a7c9d1f3"`, `down_revision = "h2c4e6a8b0d1"` (head hiện tại, đã kiểm `alembic_version`).
- Docstring theo mẫu `h2c4e6a8b0d1`/`g1a9d4e6f2c8`: mục đích, các bước, điều kiện dừng, lưu ý khóa.

### 5.2. `upgrade()` theo thứ tự (một transaction DDL của PostgreSQL)
1. **Nhận diện DB tạo bằng `create_all`**: nếu `expenses` đã có cột `request_hash` và `expense_categories` có `is_tax_deductible` thì bỏ qua bước 2-5 cho bảng đó; bước 6 kiểm từng cột (mẫu `_columns()` của M8).
2. **Kiểm dữ liệu cũ**: `SELECT count(*) FROM expenses` và `FROM expense_categories`. Nếu > 0 thì **DỪNG** (raise) với thông báo: số dòng, hướng dẫn "dữ liệu thu chi trước M9 không có dòng sổ cái gốc; cần kế hoạch chuyển đổi riêng (gán UUIDv7, cấp mã PC/PT theo `created_at`, `request_hash = 'legacy'`, không hủy được vì thiếu dòng gốc, BR-M9-32), liên hệ Architect". Không tự đoán dữ liệu. Lý do: chưa từng có module ghi các bảng này (không có `modules/expenses`), DB local rỗng; viết đường chuyển đổi cho dữ liệu không tồn tại là mã chưa kiểm thử.
3. **Kiểm `lower()` tiếng Việt**: `SELECT lower('Đ') = 'đ'`; sai thì DỪNG (collation không hỗ trợ, chỉ mục duy nhất sẽ không chặn "ĐIỆN"/"điện").
4. `DROP TABLE expenses` rồi `DROP TABLE expense_categories` (thứ tự theo FK).
5. `CREATE TABLE expense_categories` (mục 4.1) + `uq_expense_categories_store_type_name_ci`; `CREATE TABLE expenses` (mục 4.2, gồm cột `is_tax_deductible NOT NULL` của D-14) + CHECK + `uq_expenses_store_code` + `ix_expenses_store_time`. Bảng tạo mới và rỗng nên cột NOT NULL không cần giá trị mặc định hay backfill; nếu sau này có kế hoạch chuyển đổi dữ liệu cũ (bước 2), phiếu cũ nhận cờ hiện hành của danh mục lúc chuyển đổi.
6. `ALTER TABLE audit_logs ADD COLUMN` `before_data jsonb`, `after_data jsonb`, `device_id varchar(100)` (nếu chưa có). Thêm cột NULL không ghi lại bảng (PostgreSQL 16), khóa rất ngắn.

Khóa: bảng `expenses`/`expense_categories` rỗng, `audit_logs` chỉ khóa `ACCESS EXCLUSIVE` trong thời gian thêm cột metadata. Chạy khi không có tải hoặc chấp nhận vài trăm ms chặn ghi nhật ký.

### 5.3. `downgrade()`
1. Nếu `expenses` hoặc `expense_categories` có dòng: **DỪNG** (xóa phiếu sẽ làm các dòng sổ cái `ref_type IN ('EXPENSE','EXPENSE_VOID')` mất chứng từ gốc, vi phạm truy vết). Muốn quay lại khi đã có dữ liệu: khôi phục bản sao lưu trước khi nâng cấp (mục 5.4).
2. Nếu `audit_logs` có dòng với `before_data`/`after_data`/`device_id` khác NULL: DỪNG (mất nhật ký, I-13).
3. Xóa bảng mới, tạo lại hai bảng cũ đúng hình dạng hiện tại (`bigint` id, `payment_method`, các chỉ mục `ix_expenses_*`, `ix_expense_categories_store_id`), bỏ 3 cột `audit_logs`.

### 5.4. Quy trình chạy an toàn (dev-backend thực hiện, QA xác nhận)
1. `pg_dump` DB đích (bản sao lưu để quay lại).
2. Khôi phục bản sao vào DB thử (`postax_migr_test`), chạy `alembic upgrade head`, rồi `alembic downgrade -1`, rồi `upgrade head` lần nữa: cả ba phải thành công.
3. So lược đồ: DB thử sau `upgrade` và một DB trống tạo bằng `bootstrap_db.py` (`create_all` + `stamp`) phải có cùng bảng, cột, CHECK, chỉ mục cho `expenses`, `expense_categories`, `audit_logs`, `account_transactions`. Bản sửa 3: **làm thủ công** (so `\d` / `pg_dump --schema-only`), dev-backend đã làm; test tự động so lược đồ alembic–`create_all` (CR-M9-28) bỏ lại vì ngoài khuôn khổ M9. Còn là biện pháp cho rủi ro `create_all` cạnh Alembic (R-03); phải làm lại thủ công mỗi khi có revision mới.
4. Chạy lại câu đếm ở bước 5.2.2 trên **mọi** môi trường trước khi nâng cấp (mới kiểm DB local).

### 5.5. Revision bổ sung cho M1 (bản sửa 2, D-18; đồng bộ theo cài đặt ở bản sửa 3)
- Tệp `j4f6b8d0e2a4_account_transfer_once.py`, nối sau revision M9 (`down_revision = "i3e5a7c9d1f3"`). Không sửa revision M9 đã chạy.
- `upgrade()`: (1) kiểm dữ liệu cũ: `SELECT ref_id, account_id, count(*) FROM account_transactions WHERE ref_type='ACCOUNT_TRANSFER' GROUP BY 1,2 HAVING count(*) > 1`; có dòng thì **DỪNG**, liệt kê tối đa 10 nhóm (bằng chứng ghi lặp; xử lý bằng điều chỉnh quỹ có lý do, không xóa sổ cái, I-13). (2) `CREATE UNIQUE INDEX uq_account_txn_transfer_once ON account_transactions (ref_type, ref_id, account_id) WHERE ref_type = 'ACCOUNT_TRANSFER'`. Bỏ qua nếu đã có (DB tạo bằng `create_all`: chỉ mục khai báo cả trong `__table_args__` của `AccountTransaction`).
- Vì sao `(ref_type, ref_id, account_id)` đủ: một lần chuyển có đúng hai dòng trên hai tài khoản **khác nhau** (`ACCOUNT_SAME_TRANSFER` chặn trùng tài khoản), nên mỗi tài khoản có tối đa một dòng cho mỗi `ref_id`; lần ghi lặp thứ hai đụng chỉ mục ở dòng đầu tiên. Tương đương `(ref_id, txn_type)` đã ghi ở bản sửa 2.
- Khóa: `CREATE UNIQUE INDEX` (không `CONCURRENTLY`) chặn ghi sổ cái trong lúc xây; local 1.154 dòng chuyển quỹ nên tức thời. Môi trường lớn: chạy ngoài giờ bán.
- `downgrade()`: `DROP INDEX uq_account_txn_transfer_once` (không mất dữ liệu).
- Dev-backend đã chạy upgrade/downgrade trên bản sao DB (bản sửa 3).
- Kiểm theo quy trình 5.4 (bản sao, lên/xuống/lên, so lược đồ với `create_all`).

---

## 6. Hợp đồng API

### 6.1. Quy ước chung
- Tiền tố `/api/v1`. Đường dẫn kebab theo mã hiện có (`/import-receipts`, `/supplier-debts`); thân và tham số `snake_case` (D18). Khung phản hồi hiện có: `{success, data, message, error, request_id}`. Ví dụ dưới chỉ ghi phần `data` (thành công) hoặc `error` (lỗi).
- Mọi thời điểm ISO-8601 UTC khi trả về (`...Z`). Tiền là số nguyên JSON.
- Thứ tự kiểm chung (RM 4.2): `401` token → `403 AUTH_MUST_CHANGE_PASSWORD` → `403 PERMISSION_DENIED` → `403 SUBSCRIPTION_READ_ONLY` (API ghi) → `400` dữ liệu → nghiệp vụ. Quyền và gói kiểm bằng **dependency FastAPI** (chạy trước khi báo lỗi thân request), không gọi `ensure_writable` trong service như M8 (ở M8 lỗi 400 thắng 403 gói).
- Mọi body request đặt `extra="forbid"` (gửi `type` ở PATCH danh mục → `400 VALIDATION_FAILED`).
- `X-Device-Id` (tùy chọn) được ghi vào nhật ký.
- Gọi phương thức không có route (`DELETE /expense-categories/{id}`, `PATCH/PUT/DELETE /expenses/{id}`): HTTP `405`; `error.code` theo bộ xử lý chung hiện có là `NOT_FOUND` (`core/errors.py::_STATUS_TO_CODE`). AC chỉ nên kiểm HTTP 405.

### 6.2. Phân trang keyset
- `limit`: số nguyên 1..200, mặc định 50; ngoài miền → `400 VALIDATION_FAILED` (không kẹp như `clamp_limit`).
- `cursor`: chuỗi mờ, base64url của JSON khóa sắp xếp của phần tử cuối trang trước (ví dụ `{"t":"2026-10-28T07:00:00.123456Z","i":"0192..."}`), kèm `"a"` (`as_of`) cho báo cáo. Sai định dạng → `400 VALIDATION_FAILED` `fields: [cursor]`.
- Phản hồi: `{items, next_cursor, total}`; `next_cursor = null` ở trang cuối; `total` = số phần tử khớp bộ lọc.
- Thêm vào `core/pagination.py`: `encode_keyset(dict) -> str`, `decode_keyset(str, keys) -> dict` (giữ hàm offset cũ cho module khác).

### 6.3. Bảng endpoint
| # | Phương thức, đường dẫn | Cờ / điều kiện | Ghi? | Mô tả |
|---|---|---|:---:|---|
| E1 | `GET /expense-categories` | `cashbook.write` | Không | Danh sách danh mục |
| E2 | `POST /expense-categories` | `cashbook.write` **và** `can_manage_expense_categories` | Có | Tạo danh mục |
| E3 | `PATCH /expense-categories/{id}` | `cashbook.write` **và** `can_manage_expense_categories` | Có | Sửa tên, cờ trừ thuế, ngừng/kích hoạt |
| E4 | `GET /cashbook/account-options` | `cashbook.write` | Không | Tài khoản để chọn, không số dư |
| E5 | `POST /expenses` | `cashbook.write` | Có | Lập phiếu chi/thu khác |
| E6 | `GET /expenses` | `cashbook.write` | Không | Danh sách phiếu |
| E7 | `GET /expenses/{id}` | `cashbook.write` | Không | Chi tiết phiếu |
| E8 | `POST /expenses/{id}/void` | `account.manage` | Có | Hủy phiếu (ADMIN) |
| E9 | `GET /cashbook/report` | `cashbook.write` **và** `can_view_balances` | Không | Báo cáo sổ quỹ |
| E10 | `GET /auth/me` (M1, sửa) | Đăng nhập | Không | Thêm `can_view_balances: bool`, `can_manage_expense_categories: bool` |
| E11 | `GET /import-receipts/payment-accounts` (M3, mới) | `import.create` | Không | Tài khoản `ACTIVE` để trả tiền ngay khi nhập kho, không số dư (D-17) |
| E12 | `GET /returns/refund-accounts` (M8, mới) | `return.create` | Không | Tài khoản `ACTIVE` để chi hoàn tiền, không số dư (D-17) |
| E13 | `GET /supplier-debts/payment-accounts` (M7, **đã có**, M9 không đổi) | `debt.pay` | Không | Tài khoản để trả nợ NCC, không số dư (hợp đồng theo M7) |

Ma trận vai trò (sau D-08, D-16, bản sửa 2):
| Endpoint | ADMIN | MANAGER (mặc định) | MANAGER bị thu hồi `cashbook.write` | STAFF mặc định | STAFF được cấp `cashbook.write` |
|---|:---:|:---:|:---:|:---:|:---:|
| E1 (xem danh mục), E4-E7 | Có | Có | 403 | 403 | Có |
| E2, E3 (quản lý danh mục) | Có | Có | 403 | 403 | **403** (D-16) |
| E8 | Có | 403 | 403 | 403 | 403 |
| E9 | Có | Có | 403 | 403 | **403** (P-6) |
| M1 `POST /accounts/transfer` | Có | Có | 403 | 403 | **403** (D-08, bản sửa 2) |

Hàm quyền (đều ở `core/permissions.py`, là hai chỗ duy nhất kiểm tên vai trò của M1/M9):
- `can_view_balances(role, perms)` = `account.manage` ∈ perms **hoặc** (role = `MANAGER` **và** `cashbook.write` ∈ perms).
- `can_manage_expense_categories(role, perms)` = `account.manage` ∈ perms **hoặc** (role = `MANAGER` **và** `cashbook.write` ∈ perms). Hiện trùng công thức với `can_view_balances` nhưng là hàm riêng vì hai quyền có thể tách nhau sau này (ví dụ cờ riêng); không gọi chéo.

Xác nhận (P-6, DC-5): `GET /cashbook/report` trả **`403 PERMISSION_DENIED` thật ở máy chủ** cho STAFF có `cashbook.write` (dependency `require_balance_viewer` trên router, mục 9.3), không chỉ ẩn ở giao diện. Thân lỗi không chứa số liệu nào. Test bắt buộc trong `test_m9_permissions.py`: gọi trực tiếp API bằng token `T2` (STAFF được cấp) cho cả có và không có `account_id`, mong `403` (AC-M9-89 theo spec v1.1).

### 6.4. Chi tiết từng endpoint

#### E1 `GET /expense-categories`
Tham số: `type` (`EXPENSE`|`OTHER_INCOME`), `status` (`ACTIVE`|`INACTIVE`), `limit`, `cursor`. Sắp `created_at DESC, id DESC` (mới tạo ở đầu, UC-M9-01 bước 4).
```json
{"items":[{"id":"0192f0a1-7c2e-7a10-9b1e-3f6c2d8e9a01","name":"Tiền điện","type":"EXPENSE",
  "is_tax_deductible":true,"status":"ACTIVE","created_at":"2026-10-28T02:15:00Z"}],
 "next_cursor":null,"total":1}
```
Lỗi: `400 VALIDATION_FAILED` (`type`, `status`, `limit`, `cursor` sai), `403 PERMISSION_DENIED`.

#### E2 `POST /expense-categories`
Request: `name` (bắt buộc, chuẩn hóa: cắt khoảng trắng, NFC; 1..255 sau chuẩn hóa), `type` (bắt buộc), `is_tax_deductible` (bắt buộc, boolean). Không có `id` máy khách (RM 986); gửi lại bị trùng tên trả 409, ứng dụng coi là đã lưu và tải lại danh sách.
```json
{"name":"Tiền điện","type":"EXPENSE","is_tax_deductible":true}
```
201: đối tượng danh mục như E1, `status = "ACTIVE"`.
Lỗi: `400 VALIDATION_FAILED`; `409 EXPENSE_CATEGORY_NAME_ALREADY_USED` (`details: {"name":"Tiền điện","type":"EXPENSE"}`), sinh từ vi phạm chỉ mục duy nhất (kể cả hai request song song); `403 PERMISSION_DENIED` (thiếu `cashbook.write` **hoặc** không `can_manage_expense_categories`, ví dụ STAFF được cấp `cashbook.write`; kiểm ở dependency `require_category_manager`, trước kiểm dữ liệu) / `SUBSCRIPTION_READ_ONLY`. Áp giống hệt cho E3.

#### E3 `PATCH /expense-categories/{id}`
Request: ít nhất một trong `name`, `is_tax_deductible`, `status` (`ACTIVE`|`INACTIVE`); thân rỗng hoặc có `type` → `400 VALIDATION_FAILED`. Không đổi gì so với hiện tại → `200`, không ghi nhật ký.
```json
{"name":"Điện nước","is_tax_deductible":false}
```
200: danh mục sau sửa. Lỗi: `404 NOT_FOUND` (không có hoặc cửa hàng khác), `409 EXPENSE_CATEGORY_NAME_ALREADY_USED`, `400`, `403`.

#### E4 `GET /cashbook/account-options`
Tham số: `include_inactive` (boolean, mặc định `false`: chỉ `ACTIVE`; `true`: cả `INACTIVE`, `CLOSED`, dùng cho bộ lọc danh sách phiếu). Sắp `is_default DESC, name`.
```json
[{"id":"0192e...01","name":"Tiền mặt","account_type":"CASH","bank_name":null,"is_default":true,"status":"ACTIVE"},
 {"id":"0192e...02","name":"VCB 0123","account_type":"BANK","bank_name":"Vietcombank","is_default":true,"status":"ACTIVE"}]
```
Không có `current_balance`, `opening_balance`, `allow_negative`, `account_number`. Không phân trang (số tài khoản mỗi cửa hàng nhỏ; RM M1 "không giới hạn V1" nhưng thực tế < 50).

#### E5 `POST /expenses`
Request:
| Trường | Bắt buộc | Kiểu, miền | Lỗi |
|---|:---:|---|---|
| `id` | Có | UUID chuỗi (khuyến nghị v7; không kiểm phiên bản) | `400 VALIDATION_FAILED` |
| `category_id` | Có | UUID | sai định dạng `400`; không có/cửa hàng khác `404`; `INACTIVE` `422 EXPENSE_CATEGORY_INACTIVE` |
| `account_id` | Có | UUID | `404`; `INACTIVE`/`CLOSED` `422 ACCOUNT_CLOSED` (`details.status`) |
| `amount` | Có | số nguyên JSON **strict** (từ chối chuỗi, số thực kể cả `1500000.0`, `null`, boolean) | sai kiểu `400 VALIDATION_FAILED`; nguyên nhưng `< 1` hoặc `> MAX_MONEY_VND` (kể cả vượt 2^63) `400 EXPENSE_AMOUNT_INVALID` `details: {"min_amount":1,"max_amount":10000000000000}` |
| `expense_time` | Không | ISO-8601 **có** múi giờ (`AwareDatetime`) | thiếu múi giờ `400`; ngoài miền `422 EXPENSE_TIME_OUT_OF_RANGE` `details: {"earliest":"...Z","latest":"...Z"}` |
| `recipient_name` | Không | chuỗi; cắt khoảng trắng, NFC; rỗng → `null`; ≤ 255 | `400` |
| `description` | Không | như trên; ≤ 1000 | `400` |

Miền `expense_time`: `received_at` = thời điểm máy chủ nhận request (lấy một lần ở đầu handler). `earliest` = 00:00:00 giờ VN của (ngày VN của `received_at` − 30 ngày); `latest` = `received_at`. Hợp lệ khi `earliest ≤ expense_time ≤ latest`. Không gửi thì `expense_time = received_at`.

Chuẩn hóa và `request_hash` (D-05): SHA-256 của JSON `sort_keys`, `separators=(",",":")`, `ensure_ascii=False` gồm: `category_id` (chuỗi thường), `account_id`, `amount`, `expense_time` (UTC ISO có micro giây, hoặc `null` khi không gửi), `recipient_name`, `description` (sau chuẩn hóa, `null` khi rỗng). Không gồm `id`, không gồm giá trị máy chủ điền. Hệ quả: gửi lại đúng payload (khuyến nghị BR-M9-42) luôn khớp; gửi lại thêm `expense_time` mà lần đầu không gửi là "khác nội dung" (409).

Thứ tự xử lý (khớp BR-M9-21): dependency (401/403/gói) → Pydantic (400) → kiểm `amount` miền (`EXPENSE_AMOUNT_INVALID`) → tra `id` (`200` gửi lại / `409 DUPLICATE_REQUEST`) → `expense_time` (422) → giao dịch mục 7.1 (404 → `EXPENSE_CATEGORY_INACTIVE` → `ACCOUNT_CLOSED` → `ACCOUNT_BALANCE_INSUFFICIENT`).

Request mẫu:
```json
{"id":"0192f0b3-1a2b-7c3d-8e4f-5a6b7c8d9e0f","category_id":"0192f0a1-7c2e-7a10-9b1e-3f6c2d8e9a01",
 "account_id":"0192e000-0000-7000-8000-000000000001","amount":1500000,
 "recipient_name":"EVN Hà Nội","description":"Tiền điện tháng 10"}
```
201 (lập mới) hoặc 200 (gửi lại cùng nội dung), cùng hình dạng:
```json
{"id":"0192f0b3-1a2b-7c3d-8e4f-5a6b7c8d9e0f","expense_code":"PC000001","type":"EXPENSE","status":"ACTIVE",
 "category":{"id":"0192f0a1-7c2e-7a10-9b1e-3f6c2d8e9a01","name":"Tiền điện","is_tax_deductible":true},
 "account":{"id":"0192e000-0000-7000-8000-000000000001","name":"Tiền mặt","account_type":"CASH"},
 "is_tax_deductible":true,
 "amount":1500000,"expense_time":"2026-10-28T07:00:00.123456Z","recipient_name":"EVN Hà Nội",
 "description":"Tiền điện tháng 10","created_by":{"id":"0192...aa","full_name":"Nguyễn Văn A"},
 "created_at":"2026-10-28T07:00:00.130000Z","voided_at":null,"voided_by":null,"void_reason":null,
 "ledger_entries":[{"id":"0192f0b3-...-01","txn_type":"EXPENSE_OUT","signed_amount":-1500000,
   "ref_type":"EXPENSE","occurred_at":"2026-10-28T07:00:00.128000Z"}]}
```
`ledger_entries` không có `balance_after` (D-10). Hai cờ thuế (D-14): `is_tax_deductible` ở mức phiếu = cờ **tại thời điểm lập**, không đổi khi sửa danh mục; `category.is_tax_deductible` = cờ **hiện hành** của danh mục. Hiển thị cờ của phiếu cho mọi người có `cashbook.write` (không phải dữ liệu nhạy cảm, spec 3.3). Ứng dụng hiển thị cờ của phiếu trên chi tiết; không dùng cờ danh mục để nói về phiếu cũ.

Lỗi mẫu thiếu số dư (mọi vai trò giống nhau):
```json
{"success":false,"data":null,"message":"Số dư tài khoản không đủ",
 "error":{"code":"ACCOUNT_BALANCE_INSUFFICIENT","details":{"required":5000001}},"request_id":"..."}
```
Lỗi `DUPLICATE_REQUEST`: `details: {"id":"<id gửi lên>"}` và không có gì khác (AC-M9-36).

#### E6 `GET /expenses`
Tham số: `from`, `to` (`YYYY-MM-DD` giờ VN, tùy chọn, `from ≤ to`; lọc nửa mở `[from 00:00 VN, to+1 00:00 VN)` trên `expense_time`), `category_id`, `account_id` (thuộc cửa hàng, nếu không `404`, D-07), `type`, `status` (`ACTIVE`|`VOIDED`), `limit`, `cursor`. Sắp `expense_time DESC, id DESC`; keyset `(expense_time, id) < (t, i)`.
Phần tử: như E5 nhưng **không** có `ledger_entries` và `description` (giảm tải; có ở E7); có `is_tax_deductible` của phiếu. `total` = số phiếu khớp bộ lọc (gồm cả `VOIDED` nếu bộ lọc không loại).

`summary` (D-15): tính trên **cùng bộ lọc** (`from`, `to`, `category_id`, `account_id`, `type`, `status`) cộng điều kiện `status = 'ACTIVE'`; không phụ thuộc `cursor`/`limit`, giống hệt mọi trang. Lọc `status=VOIDED` thì `summary` bằng 0. Một truy vấn:
```sql
SELECT COALESCE(SUM(e.amount) FILTER (WHERE c.type = 'EXPENSE'),0)      AS total_expense,
       COALESCE(SUM(e.amount) FILTER (WHERE c.type = 'OTHER_INCOME'),0) AS total_other_income,
       count(*)                                                          AS count
  FROM expenses e JOIN expense_categories c ON c.id = e.category_id
 WHERE e.store_id = :s AND e.status = 'ACTIVE' [AND các bộ lọc như danh sách];
```
Chạy cùng giao dịch đọc với truy vấn trang và `total` (`REPEATABLE READ` chỉ đọc, mở bằng `begin_snapshot`: `rollback()` giao dịch ngầm của bước xác thực rồi `SET TRANSACTION ...` làm lệnh đầu, D-19; mọi giá trị của người gọi đã chụp thành giá trị thuần trước đó). Không chứa số dư tài khoản; trả cho mọi người có `cashbook.write`. Tổng tối đa: 100.000 phiếu × `MAX_MONEY_VND` = 10^18 < 2^63, vừa `bigint`; JSON vượt 2^53 chỉ ở mức lý thuyết (app Kotlin dùng `Long`).
```json
{"items":[{"id":"0192f0b3-...","expense_code":"PC000001","type":"EXPENSE","status":"ACTIVE",
   "category":{"id":"0192f0a1-...","name":"Tiền điện","is_tax_deductible":false},
   "account":{"id":"0192e...01","name":"Tiền mặt","account_type":"CASH"},"is_tax_deductible":true,
   "amount":1500000,"expense_time":"2026-10-28T07:00:00.123456Z","recipient_name":"EVN Hà Nội",
   "created_by":{"id":"0192...aa","full_name":"Nguyễn Văn A"},"created_at":"2026-10-28T07:00:00.130000Z",
   "voided_at":null,"voided_by":null,"void_reason":null}],
 "summary":{"total_expense":1500000,"total_other_income":300000,"count":2},
 "next_cursor":null,"total":3}
```
(Ví dụ: 3 phiếu khớp lọc, 1 đã hủy không vào `summary`; phiếu PC000001 lập khi danh mục còn được trừ thuế, sau đó danh mục đã đổi cờ.)

#### E7 `GET /expenses/{id}`
200: như E5; `ledger_entries` 1 dòng (`ACTIVE`) hoặc 2 dòng (`VOIDED`: gốc `EXPENSE`, đối ứng `EXPENSE_VOID`), sắp `occurred_at, id`. `404` khi không có hoặc khác cửa hàng (máy khách dùng để biết phiếu chưa tạo, BR-M9-42).

#### E8 `POST /expenses/{id}/void`
Request: `{"reason":"Nhập nhầm số tiền"}`; `reason` cắt khoảng trắng, NFC, 1..500 → sai `400 VALIDATION_FAILED`.
200: phiếu như E7, `status = "VOIDED"`, `voided_at`, `voided_by {id, full_name}`, `void_reason`, 2 `ledger_entries`.
Lỗi:
| Mã | HTTP | Khi |
|---|:---:|---|
| `PERMISSION_DENIED` | 403 | thiếu `account.manage` |
| `SUBSCRIPTION_READ_ONLY` | 403 | gói hết hạn (cờ cưỡng chế bật) |
| `VALIDATION_FAILED` | 400 | `reason` |
| `NOT_FOUND` | 404 | không có / cửa hàng khác |
| `EXPENSE_ALREADY_VOIDED` | 409 | đã `VOIDED`; `details: {"status":"VOIDED","voided_at":"...Z","voided_by":"<uuid>"}` |
| `STATE_CONFLICT` | 409 | không tìm thấy đúng 1 dòng sổ cái gốc (phòng thủ; không xảy ra với phiếu M9 vì ghi nguyên tử) |
| `ACCOUNT_CLOSED` | 422 | tài khoản phiếu đã `CLOSED` (P-8); `INACTIVE` vẫn hủy được |
| `ACCOUNT_BALANCE_INSUFFICIENT` | 422 | hủy phiếu thu mà số dư không đủ và không `allow_negative` (P-3); `details` chỉ `required` |

#### E9 `GET /cashbook/report`
Tham số: `from`, `to` bắt buộc (`YYYY-MM-DD` hợp lệ, `from ≤ to`, số ngày `to − from + 1 ≤ 366`, nếu vượt `400 REPORT_RANGE_TOO_LARGE` `details: {"max_days":366}`), `account_id` (tùy chọn; có thì phải thuộc cửa hàng, kể cả `INACTIVE`/`CLOSED`, không thì `404`), `limit`, `cursor`.
```json
{"account_id":"0192e000-0000-7000-8000-000000000001","from":"2026-10-01","to":"2026-10-31",
 "as_of":"2026-10-28T07:05:00.000000Z",
 "opening_balance":5000000,"total_in":300000,"total_out":3500000,"closing_balance":1800000,
 "breakdown":[{"txn_type":"EXPENSE_OUT","total_in":0,"total_out":1500000,"count":1},
              {"txn_type":"INCOME_IN","total_in":300000,"total_out":0,"count":1},
              {"txn_type":"TRANSFER_OUT","total_in":0,"total_out":2000000,"count":1}],
 "items":[{"id":"0192...r2","account_id":"0192e...01","account_name":"Tiền mặt","txn_type":"EXPENSE_OUT",
   "signed_amount":-1500000,"balance_after":3500000,"ref_type":"EXPENSE","ref_id":"0192f0b3-...",
   "expense_code":"PC000001","note":"Phiếu chi PC000001","created_by":"0192...aa",
   "occurred_at":"2026-09-30T17:00:00Z"}],
 "next_cursor":"eyJ0IjoiMjAyNi0w...","total":3}
```
`expense_code` chỉ có ở dòng `ref_type IN ('EXPENSE','EXPENSE_VOID')`, `null` ở dòng khác. `balance_after` là số dư **của tài khoản của dòng đó** (khi xem "tất cả", không phải số dư gộp). `opening_balance`, `total_in`, `total_out`, `closing_balance`, `breakdown`, `total`, `as_of` giống hệt mọi trang (mục 8.3).

#### E10 `GET /auth/me` (M1)
Thêm `data.can_view_balances: boolean` (= `can_view_balances(user)`) và `data.can_manage_expense_categories: boolean` (= `can_manage_expense_categories(user)`). Ứng dụng dùng `can_view_balances` để hiện màn tài khoản, chuyển quỹ, báo cáo sổ quỹ và mọi số dư; dùng `can_manage_expense_categories` để hiện nút thêm/sửa/ngừng danh mục; không tự suy từ vai trò. Máy chủ vẫn trả 403 khi gọi thẳng.

#### E11-E13 Chọn tài khoản cho M3, M8, M7 (bản sửa 2, D-17)
E11 `GET /import-receipts/payment-accounts` (`import.create`), E12 `GET /returns/refund-accounts` (`return.create`): mới. E13 `GET /supplier-debts/payment-accounts` (`debt.pay`) đã có từ M7, giữ nguyên hợp đồng M7, M9 không đổi (bản sửa 3). E11, E12: không tham số; chỉ tài khoản `ACTIVE`; sắp `is_default DESC, name`; phản hồi là mảng `AccountOption` y hệt E4. Hai router chỉ gọi `AccountService.options(db, store_id, include_inactive=False)`; không tự truy vấn bảng `accounts`. Lập phiếu ở các module này vẫn kiểm lại tài khoản bằng `lock_account` (404, `ACCOUNT_CLOSED`, số dư).

### 6.5. Mã lỗi M9 (bổ sung RM 6.9 mục 6)
`EXPENSE_AMOUNT_INVALID` 400, `EXPENSE_TIME_OUT_OF_RANGE` 422 (mới), `EXPENSE_CATEGORY_INACTIVE` 422, `EXPENSE_CATEGORY_NAME_ALREADY_USED` 409 (mới), `EXPENSE_ALREADY_VOIDED` 409, `ACCOUNT_BALANCE_INSUFFICIENT` 422, `ACCOUNT_CLOSED` 422 (mã M1), `REPORT_RANGE_TOO_LARGE` 400 (mã M11 dùng lại), cùng các mã chung `VALIDATION_FAILED`, `NOT_FOUND`, `DUPLICATE_REQUEST`, `STATE_CONFLICT`, `PERMISSION_DENIED`, `SUBSCRIPTION_READ_ONLY`, `AUTH_*`, `INTERNAL_ERROR`.

---

## 7. Ranh giới giao dịch và thứ tự khóa

### 7.1. Lập phiếu (E5): một giao dịch
```
[ngoài giao dịch ghi] find_replay(id): SELECT store_id, request_hash FROM expenses WHERE id = :id
   có, khớp cửa hàng và hash -> 200 phiếu cũ; có, khác -> 409 DUPLICATE_REQUEST
kiểm expense_time (422)
BEGIN
 1. acc  = lock_account(store_id, account_id)            -- SELECT ... FOR UPDATE, populate_existing; không có -> 404
 2. cat  = SELECT ... FROM expense_categories WHERE id AND store_id FOR SHARE   -- không có -> 404
 3. find_replay(id) lần 2 (đang giữ khóa tài khoản): có -> ROLLBACK, trả 200/409 như trên
 4. cat.status != ACTIVE -> 422 EXPENSE_CATEGORY_INACTIVE
 5. acc.status != ACTIVE -> 422 ACCOUNT_CLOSED
 6. posted_at = utcnow()                                  -- LẤY SAU KHI KHÓA (mục 7.5)
 7. signed = -amount (EXPENSE) | +amount (OTHER_INCOME)
    ensure_balance_sufficient(acc, signed)                -- 422, details.required
 8. code = next_document_code(store_id, cat.type, 'PC'|'PT')   -- khóa dòng bộ đếm tới commit
 9. INSERT expenses(..., is_tax_deductible = cat.is_tax_deductible)   -- chụp cờ (D-14) từ dòng đang FOR SHARE
10. post_transaction(acc, txn_type, signed, ref_type='EXPENSE', ref_id=id, occurred_at=posted_at,
                     note, created_by)                   -- cập nhật current_balance, balance_after
11. audit(module='EXPENSE', action='CREATE', entity='Expense', entity_id=id, after={...}, device_id)
COMMIT
IntegrityError trùng khóa chính (hai request cùng id song song) -> ROLLBACK, find_replay -> 200 hoặc 409
```
Quy tắc bắt buộc:
- Không `SELECT` dòng `Account` không khóa trước bước 1 trong cùng session (nếu có, `populate_existing` vẫn làm mới, nhưng không được dựa vào giá trị cũ). Không đọc `current_balance` ở đâu khác ngoài sau bước 1. Chỉ `post_transaction` ghi số dư (bẫy M8-BUG-01).
- `next_document_code` luôn **sau** khóa tài khoản và sau mọi kiểm tra có thể lỗi (không tiêu số khi lỗi; rollback cũng trả số).
- Danh mục `FOR SHARE`: một `PATCH status=INACTIVE` hoặc `PATCH is_tax_deductible` đang chạy (`FOR UPDATE`) sẽ chờ hoặc bị chờ; kết quả luôn là một trong hai thứ tự tuần tự (AC-M9-48, AC-M9-112): phiếu lập trước khi `PATCH` commit mang cờ cũ, phiếu lập sau mang cờ mới.

### 7.2. Hủy phiếu (E8): một giao dịch
```
BEGIN
 1. exp = SELECT ... FROM expenses WHERE id AND store_id FOR UPDATE (populate_existing)  -- 404
 2. exp.status = VOIDED -> 409 EXPENSE_ALREADY_VOIDED (không ghi gì)
 3. orig = SELECT account_transactions WHERE ref_type='EXPENSE' AND ref_id=id      -- đúng 1 dòng, không thì 409 STATE_CONFLICT
 4. acc = lock_account(store_id, exp.account_id)
 5. acc.status = CLOSED -> 422 ACCOUNT_CLOSED
 6. posted_at = utcnow()
 7. post_transaction(acc, txn_type=orig.txn_type, signed=-orig.signed_amount, ref_type='EXPENSE_VOID',
                     ref_id=id, occurred_at=posted_at, note='Hủy phiếu ...', created_by=actor)
    -- dòng âm (hủy phiếu thu) tự áp BR-CASH-01 trong post_transaction -> 422, details.required
 8. exp.status='VOIDED', voided_at=posted_at, voided_by=actor, void_reason=reason
 9. audit(module='EXPENSE', action='VOID', before={"status":"ACTIVE"},
          after={"status":"VOIDED","voided_by":..,"voided_at":..}, summary=reason, device_id)
COMMIT
```
Hai request hủy song song: request thứ hai chờ khóa dòng phiếu ở bước 1, sau đó thấy `VOIDED` → 409 (AC-M9-62).

### 7.3. Danh mục (E2, E3)
- E2: `INSERT` + `audit` trong một giao dịch; vi phạm `uq_expense_categories_store_type_name_ci` → rollback → `409 EXPENSE_CATEGORY_NAME_ALREADY_USED` (phân biệt theo tên ràng buộc trong lỗi). Không kiểm trước bằng `SELECT` (chỉ để tạo thông báo thì được, nhưng chỉ mục là nơi quyết).
- E3: `SELECT ... FOR UPDATE` danh mục → đổi → `audit(before, after)` → commit; vi phạm duy nhất → 409.

### 7.4. Thứ tự khóa toàn hệ thống và chứng minh không deadlock
| Thao tác | Thứ tự khóa (đã đọc mã) |
|---|---|
| M9 lập phiếu | Account(1 dòng) → ExpenseCategory (SHARE) → DocumentSequence(`EXPENSE`/`OTHER_INCOME`) |
| M9 hủy phiếu | Expense → Account(1 dòng) |
| M9 sửa danh mục | ExpenseCategory |
| M1 chuyển quỹ | Account A, Account B theo thứ tự id tăng dần |
| M1 điều chỉnh, đóng tài khoản | Account(1 dòng) |
| M5 chốt đơn | Product → Batch → các Account theo id tăng dần (`payments.lock_accounts`) → sequence `INVOICE_<ngày>` |
| M5 xác nhận, hủy hóa đơn chờ | Invoice → các Account theo id tăng dần |
| M3 lập phiếu nhập | (Supplier, Product, Batch) → Account → sequence `IMPORT_RECEIPT` |
| M3 hủy phiếu nhập | ImportReceipt → Supplier → Product → Batch → Account → SupplierDebt |
| M7 trả nợ | Supplier → Account → SupplierDebt |
| M8 trả hàng | Invoice → Product → Batch → Account → sequence `RETURN_ORDER` |

Lập luận: (a) M9 khóa **đúng một** tài khoản mỗi giao dịch, nên không thể tạo vòng chờ giữa hai tài khoản với chuyển quỹ hay M5. (b) Mọi module khóa Account **sau** các dòng nghiệp vụ của riêng mình và không module nào khóa `expenses`/`expense_categories` sau khi đã giữ Account; M9 hủy khóa `Expense` trước Account, M9 lập phiếu không khóa dòng `expenses` có sẵn (chỉ INSERT id mới, `find_replay` là SELECT không khóa). (c) Bộ đếm `EXPENSE`/`OTHER_INCOME` chỉ M9 dùng và luôn lấy sau Account. Không có cạnh ngược ⇒ không chu trình ⇒ không deadlock. Mọi ghi số dư đi qua khóa dòng Account ⇒ không lost update (AC-M9-39, 40, 41, 72).

Quy tắc cho module sau (M10 gọi `post_expense`): giữ nguyên thứ tự trên; nếu M10 cần khóa thêm dòng của mình thì khóa **trước** khi gọi `post_expense`.

### 7.5. `occurred_at` và tính nhất quán `balance_after`
`post_transaction` gán `balance_after` theo thứ tự lấy khóa, còn `occurred_at` do nơi gọi truyền. M9 lấy `posted_at` **sau** `lock_account`, nên các dòng M9 trên cùng tài khoản có `occurred_at` tăng cùng chiều `balance_after` (AC-M9-40). Ghi nhận: M8 `returns/service.py` lấy `now` trước khi khóa (rủi ro R-07); không sửa trong M9.

---

## 8. Báo cáo sổ quỹ

### 8.1. Công thức (BR-M9-36, I-05)
Ký hiệu: phạm vi `S` = `account_id = X` hoặc `store_id = S` (tất cả, gồm tài khoản `INACTIVE`, `CLOSED`); `start` = `from` 00:00 VN quy UTC = `from − 7h`; `end` = (`to` + 1) 00:00 VN quy UTC; `end_eff = min(end, as_of)`.
- `opening_balance = Σ signed_amount` của S với `occurred_at < start` (mọi `txn_type`, gồm `OPENING`; **không** cộng `Account.opening_balance`).
- Với các dòng của S có `start ≤ occurred_at < end_eff`: `total_in = Σ signed_amount (> 0)`, `total_out = Σ |signed_amount| (< 0)`.
- `closing_balance = opening_balance + total_in − total_out`.
- Tài khoản tạo giữa kỳ: không có dòng trước `start` ⇒ `opening_balance = 0`; dòng `OPENING` nằm trong kỳ ⇒ vào `total_in` (AC-M9-78, 80).
- Kỳ có `to ≥ hôm nay VN`: `closing_balance = Account.current_balance` (một tài khoản) hoặc `Σ current_balance` (tất cả), nhờ I-05 (AC-M9-83, 84). `from` ở tương lai: `opening` = số dư hiện tại, kỳ rỗng.
- Tồn đầu **không** dùng `balance_after` của dòng cuối trước `start` (xem 7.5: thứ tự `occurred_at` của module khác chưa chắc khớp thứ tự khóa); `SUM` là nguồn đúng theo I-05.

### 8.2. Truy vấn (thêm vào `services/ledger.py`, chỉ đọc)
```sql
-- Q1 tồn đầu
SELECT COALESCE(SUM(signed_amount),0) FROM account_transactions
 WHERE store_id = :s [AND account_id = :a] AND occurred_at < :start;
-- Q2 tổng theo loại (một lần quét)
SELECT txn_type,
       COALESCE(SUM(signed_amount) FILTER (WHERE signed_amount > 0),0)  AS total_in,
       COALESCE(-SUM(signed_amount) FILTER (WHERE signed_amount < 0),0) AS total_out,
       count(*) AS count
  FROM account_transactions
 WHERE store_id = :s [AND account_id = :a] AND occurred_at >= :start AND occurred_at < :end_eff
 GROUP BY txn_type;                         -- total_in/out/total = tổng các nhóm
-- Q3 trang dòng
SELECT t.*, a.name AS account_name FROM account_transactions t JOIN accounts a ON a.id = t.account_id
 WHERE t.store_id = :s [AND t.account_id = :a] AND t.occurred_at >= :start AND t.occurred_at < :end_eff
   [AND (t.occurred_at, t.id) > (:ct, :ci)]
 ORDER BY t.occurred_at, t.id LIMIT :limit + 1;
```
Luôn lọc `store_id` kể cả khi có `account_id` (phòng thủ BR-SEC-02). Q1-Q3 (và truy vấn gắn `expense_code` mục 8.4) chạy trong **một giao dịch `REPEATABLE READ` chỉ đọc** để ba số cùng một ảnh chụp. Mở bằng `begin_snapshot`, kết thúc giao dịch ngầm trước đó bằng **`rollback()`, không `commit()`** (D-19). Kiểm tra `account_id` thuộc cửa hàng (404) làm trước `begin_snapshot` hoặc trong ảnh chụp, không giữa hai bước.

Chỉ mục: dùng sẵn `ix_account_txn_account_time (account_id, occurred_at)` (một tài khoản) và `ix_account_txn_store_time (store_id, occurred_at)` (tất cả). Không thêm chỉ mục mới; xem lại khi một phạm vi vượt 500.000 dòng (R-08).

### 8.3. Phân trang và ổn định giữa các trang
- Keyset `(occurred_at, id)` tăng dần (AC-M9-85).
- Trang đầu gán `as_of = now()`; `as_of` nằm trong cursor. Trang sau dùng lại `as_of` của cursor ⇒ dòng ghi sau khi đọc trang 1 không làm đổi tổng hay chèn vào giữa (với kỳ chứa hôm nay). Phản hồi trả `as_of` để ứng dụng hiển thị "Số liệu tính đến hh:mm".
- Hạn chế còn lại: một giao dịch đã lấy `occurred_at < as_of` nhưng commit sau khi trang 1 được đọc có thể xuất hiện ở trang sau và làm tổng các trang lệch vài micro giây cuối; xác suất rất thấp, chấp nhận (R-09).

### 8.4. Gắn `expense_code`
Sau Q3, M9 lấy các `ref_id` có `ref_type IN ('EXPENSE','EXPENSE_VOID')` trên trang và truy vấn `SELECT id, expense_code FROM expenses WHERE store_id = :s AND id = ANY(:ids)` (PK). Không JOIN từ `ledger.py` vào bảng M9.

---

## 9. Bảo mật

### 9.1. Cách ly cửa hàng (BR-SEC-01/02)
- `store_id` chỉ lấy từ người dùng của token. Mọi truy vấn M9 có `store_id = :token_store`.
- Id trong đường dẫn, thân, bộ lọc (`category_id`, `account_id`, `{id}`) không thuộc cửa hàng hoặc không tồn tại: `404 NOT_FOUND` giống hệt nhau (D-07).
- Ngoại lệ có chủ đích: `POST /expenses` với `id` trùng phiếu cửa hàng khác → `409 DUPLICATE_REQUEST`, `details` chỉ có `id` đã gửi (khóa chính toàn cục; không lộ dữ liệu). Xác suất trùng UUIDv7 thật gần như bằng 0, nên 409 này chỉ lộ "id này đã được dùng", không lộ cửa hàng hay nội dung.
- Cursor chỉ chứa khóa sắp xếp; máy chủ vẫn áp `store_id` và bộ lọc hiện tại, nên giả mạo cursor không đọc được dữ liệu cửa hàng khác.

### 9.2. Không lộ số dư
| Chỗ có thể lộ | Biện pháp |
|---|---|
| Lỗi thiếu số dư (lập phiếu chi, hủy phiếu thu) | Dùng `ensure_balance_sufficient`/`post_transaction`; `details` chỉ `required`; `message` cố định không có số. Test quét toàn thân phản hồi không chứa số dư (AC-M9-20, 66) |
| API phiếu | Không trả `balance_after` cho ai (D-10) |
| Chọn tài khoản trong form | `GET /cashbook/account-options` (D-09), không số dư với mọi vai trò |
| Báo cáo sổ quỹ | Chỉ `can_view_balances` (D-08); STAFF được cấp nhận 403 |
| **M1 `GET /accounts*`** (đang rò) | Đổi `_viewer` sang `require_balance_viewer` (`can_view_balances`). MANAGER mặc định giữ nguyên quyền xem; STAFF được cấp `cashbook.write` nhận 403 |
| **M1 `POST /accounts/transfer`** (SEC-M9-02: kênh dò số dư) | Chủ dự án chốt 2026-10-29 (bản sửa 2): chuyển quỹ **chỉ** cho người `can_view_balances` (dependency `require_permission("cashbook.write")` + `require_balance_viewer` + `require_writable_store`). STAFF được cấp `cashbook.write` nhận `403 PERMISSION_DENIED`. Lý do: chuyển quỹ không để lại chi phí hay doanh thu, nên người dùng chuyển A→B rồi B→A với số tiền tăng dần, dựa vào 422 để suy chính xác số dư mà sổ sách cuối cùng không đổi (tổng ròng 0, chỉ để lại cặp dòng chuyển qua lại); khác phiếu chi, mỗi lần thử phiếu chi thành công là một khoản chi thật phải hủy (cần ADMIN). Phản hồi chuyển quỹ vẫn có `balance_after` vì người gọi đều xem được số dư |
| **M1 trên app**: hàng "Tài khoản & Sổ quỹ" trong menu Thêm, màn danh sách tài khoản, chuyển quỹ, thẻ tổng số dư, lịch sử sổ cái | Ẩn với người không `can_view_balances` (F2). Máy chủ đồng thời trả 403 cho `GET /accounts*` và `POST /accounts/transfer` (B2), nên kể cả mở bằng liên kết sâu cũng không có số dư |
| Màn nhập kho, trả nợ NCC, trả hàng đang lấy tài khoản từ `GET /accounts` (có số dư) | Chuyển sang E11-E13 (D-17), không số dư; sau B2, `GET /accounts` không còn dùng được cho STAFF |
| Dò số dư bằng thử phiếu chi | Người có `cashbook.write` lập phiếu chi số tiền lớn dần và dựa vào 422 để suy số dư. Còn lại sau bản sửa 2 vì không thể bỏ kiểm số dư (BR-CASH-01). Hạn chế: mỗi lần thử **thành công** là phiếu chi thật, trừ quỹ thật, có mã `PC`, có nhật ký và hiện trong danh sách mà ADMIN/MANAGER thấy; muốn xóa dấu vết phải nhờ ADMIN hủy (có lý do, nhật ký). Lần thử thất bại không để lại phiếu nhưng tốn một request; kiểm soát bằng giám sát (R-05) |

### 9.3. Quyền từng endpoint
Như bảng 6.3. Hiện thực:
- `core/permissions.py`: `def can_view_balances(role: str, perms: set[str]) -> bool: return "account.manage" in perms or (role == "MANAGER" and "cashbook.write" in perms)`. Đây là nơi **duy nhất** kiểm tên vai trò cho số dư (tiền lệ `Actor.can_view_all_invoices` của M5). Ghi chú trong mã trỏ về ADR này.
- `core/permissions.py` thêm `can_manage_expense_categories(role, perms)` (mục 6.3).
- `dependencies/auth.py`: `require_balance_viewer`, `require_category_manager` (403 `PERMISSION_DENIED` khi sai), `require_writable_store` (gọi `ensure_writable`).
- Router M9: `Writer = require_permission("cashbook.write")`; `CategoryManager = Writer + require_category_manager` (E2, E3; E1 chỉ cần `Writer`); `Voider = require_permission("account.manage")`; `ReportViewer = require_permission("cashbook.write") + require_balance_viewer`; các API ghi thêm `require_writable_store` khai báo **sau** dependency quyền. `ReportViewer` là chốt chặn ở máy chủ: STAFF có `cashbook.write` gọi `GET /cashbook/report` nhận `403 PERMISSION_DENIED` dù giao diện có ẩn hay không.
- Thu hồi quyền giữa chừng: M1 tăng `tokenVersion` ⇒ `401 AUTH_TOKEN_REVOKED` (đã có).

### 9.4. Nhật ký (P-7, D-12)
| Thao tác | `function_module` | `action_type` | `target_entity` | `before_data` / `after_data` | `changes_summary` |
|---|---|---|---|---|---|
| Lập phiếu | `EXPENSE` | `CREATE` | `Expense` | – / `{expense_code, type, amount, account_id, category_id, is_tax_deductible}` | `Lập phiếu chi PC000001 1.500.000 VNĐ` |
| Hủy phiếu | `EXPENSE` | `VOID` | `Expense` | `{status:ACTIVE}` / `{status:VOIDED, voided_by, voided_at}` | lý do hủy |
| Tạo danh mục | `EXPENSE_CATEGORY` | `CREATE` | `ExpenseCategory` | – / `{name, type, is_tax_deductible}` | |
| Sửa danh mục | `EXPENSE_CATEGORY` | `UPDATE` | `ExpenseCategory` | các khóa đổi (trước) / (sau) | |

Ghi trong cùng giao dịch nghiệp vụ; `device_id` từ `X-Device-Id`. Không ghi nhật ký cho lần gửi lại (200) hay lần lỗi.

---

## 10. Chế độ chỉ đọc khi EXPIRED
- Máy chủ: E2, E3, E5, E8 có dependency `require_writable_store` ⇒ `403 SUBSCRIPTION_READ_ONLY` khi `read_only` (EXPIRED, CANCELLED hết kỳ). E1, E4, E6, E7, E9 không có ⇒ đọc được. `TRIAL`, `ACTIVE`, `GRACE` ghi được.
- Gửi lại `POST /expenses` cùng `id` khi đã hết hạn: vẫn 403 (gói kiểm trước tra `id`, đúng RM 4.2). Ứng dụng xử lý: tải `GET /expenses/{id}` để biết phiếu đã tạo hay chưa.
- Chỉ có hiệu lực khi `ENFORCE_SUBSCRIPTION_READ_ONLY = True`; QA phải bật cờ này trên môi trường thử (các báo cáo M7/M8 BLOCKED vì quên).
- Ứng dụng: đọc `subscription.read_only` từ `/auth/me`; vô hiệu nút "Chi", "Thu", "Hủy phiếu", "Thêm danh mục", sửa danh mục, kèm dải thông báo; nhận 403 `SUBSCRIPTION_READ_ONLY` bất ngờ thì làm mới `/auth/me` và chuyển sang chế độ chỉ đọc (AC-M9-109).

---

## 11. Phân việc

### 11.1. Hợp đồng phải chốt trước khi hai bên code song song
1. Mục 6 (đường dẫn, trường, mã lỗi, ví dụ JSON) và D-02 (giá trị `txn_type`/`ref_type`).
2. `can_view_balances` trong `/auth/me` (E10).
3. Định dạng cursor là mờ: frontend chỉ chuyển nguyên chuỗi.
Sau khi chủ dự án duyệt ADR, mọi thay đổi hợp đồng phải sửa ADR trước rồi báo cả hai bên.

### 11.2. dev-backend (thứ tự)
| Bước | Việc | Tệp dự kiến | Phụ thuộc |
|---|---|---|---|
| B1 | Enum, mô hình, migration, kiểm mục 5.4 | `app/db/enum.py`; `app/db/models/expense.py` (viết lại); `app/db/models/audit.py` (+3 cột); `migrations/versions/i3e5a7c9d1f3_m9_expenses_cashbook.py` | ADR duyệt |
| B2 | Quyền, số dư và an toàn M1 (bản sửa 2) | `core/permissions.py` (`can_view_balances`, `can_manage_expense_categories`); `dependencies/auth.py` (`require_balance_viewer`, `require_category_manager`, `require_writable_store`); `modules/accounts/controller.py`: thay `_viewer` bằng `require_balance_viewer` cho `GET /accounts`, `/summary`, `/{id}`, `/{id}/transactions`; `POST /accounts/transfer` thêm `require_balance_viewer` (bỏ nhánh `show_balance=False`, D-08); mọi endpoint ghi (`POST /accounts`, `PATCH`, `/close`, `/adjust`, `/transfer`) thêm `require_writable_store` (D-20). `modules/accounts/service.py::transfer`: chống lặp D-18 (tra lại sau khóa, so cửa hàng/hai tài khoản/`amount`/`note` từ hai dòng đã ghi, bắt vi phạm chỉ mục duy nhất); `TransactionResponse.balance_after` là `int` (không nullable, bỏ nhánh `null` vì người chuyển quỹ đều `can_view_balances`). `modules/accounts/schemas.py`: `StrictInt` và miền tiền D-20, kiểm ký tự điều khiển/bidi cho trường chữ (hàm dùng chung `core/validation` hoặc `core/text.py`, M9 dùng cùng hàm), schema `AccountOption`; `db/models/account_transaction.py` + revision 5.5 (`j4f6b8d0e2a4_account_transfer_once.py`, `uq_account_txn_transfer_once`). `modules/auth` (`can_view_balances`, `can_manage_expense_categories` trong `/auth/me`); `services/audit.py` (+`before`, `after`, `device_id`) | B1 (cột audit) |
| B2b | Endpoint chọn tài khoản cho M3/M8 (D-17) | `modules/import_receipts/controller.py` (`GET /import-receipts/payment-accounts`, `import.create`); `modules/returns/controller.py` (`GET /returns/refund-accounts`, `return.create`); cả hai gọi `AccountService.options`. `GET /supplier-debts/payment-accounts` đã có từ M7, không sửa | B2 (`AccountOption`), phát hành cùng B2 |
| B2c | `begin_snapshot` (D-19) | `modules/expenses/common.py`: `commit()` → `rollback()`; rà các handler gọi `begin_snapshot` (`report.py`, `service.py::list`) để chụp `store_id`/`user_id`/quyền trước khi gọi | – |
| B3 | Phân trang keyset | `core/pagination.py` (`encode_keyset`, `decode_keyset`) | – |
| B4 | Danh mục E1-E3 | `modules/expenses/__init__.py`, `schemas.py`, `categories.py`, `controller.py` (`categories_router`); `app/server.py` (đăng ký router) | B1-B3 |
| B5 | Tài khoản chọn E4; lập, xem phiếu E5-E7 (gồm chụp cờ thuế D-14 và `summary` D-15) | `modules/accounts/service.py` (`options`, `exists_in_store`); `modules/expenses/service.py` (`ExpenseService.create`, `_find_replay`, `post_expense`, `get`, `list`, `_summary`), `mappers.py`, `controller.py` (`expenses_router`, `cashbook_router`) | B4 |
| B6 | Hủy phiếu E8 | `modules/expenses/service.py` (`void`) | B5 |
| B7 | Báo cáo E9 | `services/ledger.py` (`sum_before`, `period_breakdown`, `list_entries`, `count_entries`); `modules/expenses/report.py` | B3, B5 |
| B8 | Kiểm thử và SQL bất biến cho QA | `tests/test_m9_categories.py`, `test_m9_expenses.py`, `test_m9_void.py`, `test_m9_report.py`, `test_m9_concurrency.py` (AC-M9-13, 38-41, 48, 62, 72; trên `postax_test`), `test_m9_permissions.py` (ma trận 6.3 gồm E2/E3 trả 403 cho STAFF được cấp, quét không lộ số dư), `test_m1_balance_visibility.py` (gồm chuyển quỹ 403 cho STAFF được cấp; E11-E13 không có khóa số dư và trả 403 khi thiếu cờ tương ứng), `test_m1_transfer_idempotency.py` (10 request cùng `id` song song × 30 lượt: đúng 1 cặp dòng, 1 phản hồi 201, còn lại 200; cùng `id` khác `note` → 409), `test_m1_schemas.py` (tiền chuỗi/thực/vượt miền → 400; ký tự điều khiển, bidi → 400; ghi khi hết hạn → 403 `SUBSCRIPTION_READ_ONLY`); tệp SQL bất biến I-05, I-M9-a/b/c/d và "mỗi `ref_id` chuyển quỹ có đúng 1 `TRANSFER_OUT` và 1 `TRANSFER_IN`" giao QA | B4-B7 |

Ghi chú hiện thực:
- `amount` dùng `StrictInt` không cận trong schema; kiểm miền trong service để trả `EXPENSE_AMOUNT_INVALID` (không ném `AppError` trong validator Pydantic).
- `expense_time` dùng `AwareDatetime`, đổi về UTC trong schema.
- Chuẩn hóa chuỗi (cắt, NFC, rỗng → null) làm ở một hàm dùng chung cho cả lưu và băm.

### 11.3. dev-frontend (thứ tự)
| Bước | Việc | Tệp dự kiến (gói `com.pos.tax.reconciliation`) | Phụ thuộc |
|---|---|---|---|
| F1 | DTO, API, repository, use case (có thể làm ngay với hợp đồng, giả dữ liệu bằng fake repository) | `data/remote/dto/cashbook/*` (`ExpenseCategoryDto`, `ExpenseDto`, `ExpenseSummaryDto`, `LedgerEntryDto`, `AccountOptionDto`, `CashbookReportDto`, `BreakdownDto`, request DTO); `data/remote/api/CashbookApiService.kt`; `domain/model/cashbook/*` (kèm `ExpenseErrorCode`); `domain/repository/CashbookRepository.kt`; `data/repository/CashbookRepositoryImpl.kt`; `core/di/RepositoryModule.kt`; `domain/usecase/cashbook/*` (`GetExpenseCategories`, `CreateExpenseCategory`, `UpdateExpenseCategory`, `GetCashbookAccountOptions`, `CreateExpense`, `GetExpenses`, `GetExpense`, `VoidExpense`, `GetCashbookReport`) | 11.1 |
| F2 | Phân quyền hiển thị và đường vào (sửa M1 kèm theo) | `domain/model/UserRole.kt`: thêm `AppFeature.CASHBOOK` (anyOf `cashbook.write`), `CASHBOOK_REPORT` (cần `cashbook.write` **và** `canViewBalances`); sửa `ACCOUNTS_AND_CASHBOOK` thành **chỉ** hiện khi `canViewBalances` (ẩn hàng "Tài khoản & Sổ quỹ", nút chuyển quỹ và mọi số dư M1 với người không xem được số dư); hồ sơ người dùng thêm `canViewBalances`, `canManageExpenseCategories` (DTO `/auth/me`, mapper); đổi nguồn tài khoản của `ImportFormViewModel` sang E11, `SupplierDebtDetailViewModel` sang E13, màn lập phiếu trả sang E12 (bỏ `GetAccountsUseCase` ở các màn này; thêm `PaymentAccountOption` dùng chung cho `AccountOption`); ô chữ trên app không cho dán ký tự điều khiển/bidi (máy chủ vẫn kiểm); `ui/navigation/ScreenDestination.kt` (`ExpenseList`, `ExpenseForm?type=`, `ExpenseDetail/{id}`, `ExpenseCategories`, `CashbookReport`); `AppNavGraph.kt`; `ui/feature/more/MoreMenuScreen.kt` (nhóm "Thu chi & Sổ quỹ"). **Không** sửa `BottomNavItem.kt` | B2 (E10) |
| F3 | Danh mục | `ui/feature/cashbook/categories/*` (Contract, Screen, ViewModel, form thêm/sửa dạng bottom sheet). Nút "Thêm danh mục", sửa, ngừng/kích hoạt chỉ hiện khi `canManageExpenseCategories`; STAFF được cấp `cashbook.write` thấy danh sách chỉ đọc. Form lập phiếu khi chưa có danh mục: người quản lý được thấy nút "Thêm danh mục" (AC-M9-103), người khác thấy thông báo "Nhờ quản lý tạo danh mục" | F1, B4 |
| F4 | Danh sách phiếu, form, chi tiết | `ui/feature/cashbook/list/*` (bộ lọc; thẻ tổng lấy nguyên `summary` của phản hồi, không tự cộng trang; nút "Chi", "Thu"); chi tiết hiển thị `is_tax_deductible` **của phiếu**; `ui/feature/cashbook/form/*` (giữ `id` UUIDv7 qua xoay màn và gửi lại bằng `SavedStateHandle`; khóa nút khi đang gửi; nhập tiền định dạng `1.500.000`, tối đa 14 chữ số; bộ chọn thời điểm giới hạn [00:00 VN hôm nay − 30, bây giờ], mặc định "Bây giờ" không gửi `expense_time`); `ui/feature/cashbook/detail/*`; `ui/feature/cashbook/ExpenseErrorMessage.kt` | F1-F3, B5 |
| F5 | Hủy phiếu | hộp xác nhận lý do trong `detail`; xử lý 409 `EXPENSE_ALREADY_VOIDED` bằng tải lại chi tiết | B6 |
| F6 | Báo cáo sổ quỹ | `ui/feature/cashbook/report/*` (chọn tài khoản qua `GET /accounts` vì chỉ người `canViewBalances` vào được, hoặc E4 `include_inactive=true`; kỳ: hôm nay, tháng này, tháng trước, tùy chọn ≤ 366 ngày; 4 thẻ; danh sách tải theo `next_cursor`; hiện `as_of`) | B7 |
| F7 | Chế độ chỉ đọc, lỗi mạng, trạng thái rỗng/đang tải/lỗi | các ViewModel trên | F4-F6 |

Đường vào (AC-M9-92..95), **đã chốt theo designer** (`frontend/doc/design/m9-design.md`): **không** thêm tab vào thanh dưới. Menu "Thêm" có nhóm "Thu chi & Sổ quỹ", hiện khi có `cashbook.write`:
| Mục trong nhóm | Điều kiện hiện | Chạm tới màn |
|---|---|---|
| Nút nhanh "Chi" | `cashbook.write` | Thêm (1) → Chi (2): form phiếu chi |
| Nút nhanh "Thu" | `cashbook.write` | Thêm (1) → Thu (2): form phiếu thu |
| "Phiếu thu chi" | `cashbook.write` | 2 chạm: danh sách phiếu |
| "Báo cáo sổ quỹ" | `cashbook.write` và `canViewBalances` (ADMIN, MANAGER) | 2 chạm |
| "Danh mục thu chi" | `cashbook.write` | 2 chạm |

Chi tiết phiếu mở từ danh sách (3 chạm, không thuộc danh sách màn phải đạt 2 chạm). Hàng "Tài khoản & Sổ quỹ" của M1 chỉ hiện khi `canViewBalances`. Mở thẳng một màn bị ẩn (liên kết sâu) vẫn nhận 403 từ máy chủ và màn hiện "Bạn không có quyền".

Không lộ số dư trên UI: form, danh sách, chi tiết, thông báo lỗi không hiển thị số dư cho bất kỳ vai trò nào; lỗi `ACCOUNT_BALANCE_INSUFFICIENT` hiện "Tài khoản không đủ số dư." (AC-M9-101).

### 11.4. Điểm phụ thuộc chéo
| Điểm | Bên giao | Bên nhận | Mốc |
|---|---|---|---|
| E10 `can_view_balances`, `can_manage_expense_categories` | backend B2 | frontend F2, F3 | trước F2 |
| E11-E13 (B2b) và đổi nguồn tài khoản ở màn nhập kho, trả nợ, trả hàng | backend B2b | frontend F2 | **cùng bản phát hành với B2** (R-14) |
| Ẩn số dư M1 (B2) đổi hành vi STAFF được cấp: màn tài khoản phải ẩn cùng lúc | backend B2 | frontend F2 | cùng bản phát hành |
| Bật `ENFORCE_SUBSCRIPTION_READ_ONLY` trên môi trường QA | backend | QA | trước kiểm AC-M9-14, 44, 70, 88, 109 |
| SQL bất biến | backend B8 | QA | trước vòng QA |

---

## 12. NFR và rủi ro

### 12.1. Yêu cầu phi chức năng (đo phía máy chủ, không tính mạng, DB ở mức dữ liệu nêu)
| Hạng mục | Mục tiêu |
|---|---|
| `POST /expenses`, `POST /expenses/{id}/void` | p95 ≤ 300 ms với 10 thiết bị ghi đồng thời trên một cửa hàng; trên 4G đầu-cuối p95 ≤ 1,5 s |
| `GET /expenses` (trang 50) | p95 ≤ 300 ms với 100.000 phiếu/cửa hàng |
| `GET /cashbook/report` (trang 200, kỳ ≤ 366 ngày) | p95 ≤ 800 ms với 200.000 dòng sổ cái trong phạm vi; 1 tài khoản ≤ 300 ms |
| `GET /cashbook/account-options`, `GET /expense-categories` | p95 ≤ 150 ms |
| Thiết bị đồng thời mỗi cửa hàng | 10 (thiết kế), ghi cùng một tài khoản được tuần tự hóa bằng khóa dòng; chờ khóa mỗi giao dịch ≤ 50 ms ở tải này |
| Đúng đắn đồng thời | 0 vi phạm I-05, I-M9-a/b/c qua 30 lượt mỗi kịch bản AC-M9-38..41, 48, 62, 72 |
| Sao lưu PostgreSQL | Ngoài phạm vi M9 (chủ dự án chốt). **Khuyến nghị cho vận hành**: RPO ≤ 15 phút (lưu trữ WAL liên tục + bản đầy đủ hằng ngày), RTO ≤ 4 giờ; cần ghi vào tài liệu vận hành chung, không phải điều kiện nghiệm thu M9 |
| `GET /expenses` kèm `summary` | `summary` thêm ≤ 100 ms vào p95 của danh sách (cùng chỉ mục `ix_expenses_store_time`) |
| Ảnh | M9 không có ảnh, đính kèm chứng từ ngoài phạm vi |

### 12.2. Bảng rủi ro
| # | Mô tả | Xác suất | Tác động | Biện pháp | Người chịu trách nhiệm |
|---|---|:---:|---|---|---|
| R-01 | **Rò số dư qua M1** cho STAFF được cấp `cashbook.write` (`GET /accounts*`, chuyển quỹ, màn tài khoản UI) nếu chỉ làm phần M9 | Cao (đang xảy ra trong mã) | Cao: trái P-6, cùng loại M8-BUG-02 | B2 (gồm chuyển quỹ chỉ cho `can_view_balances`) và F2 bắt buộc trong cùng bản phát hành với M9; test `test_m1_balance_visibility.py` | dev-backend, dev-frontend |
| R-02 | Lost update số dư khi đồng thời với bán hàng, trả hàng, chuyển quỹ, trả nợ (M8-BUG-01) | Vừa | Cao: sai I-05 | Mục 7.1/7.4; chỉ `post_transaction` ghi; test 30 lượt mỗi kịch bản | dev-backend, QA |
| R-03 | Mô hình ORM và migration lệch (`create_all` cạnh Alembic) | Vừa | Vừa: DB mới và DB nâng cấp khác nhau, lỗi chỉ thấy ở một môi trường | Mục 5.4 bước 3 | dev-backend |
| R-04 | Môi trường khác (staging/thật) có dữ liệu `expenses` cũ | Thấp (local = 0, chưa có module ghi) | Vừa: migration dừng | Migration dừng có thông báo, không xóa; kiểm đếm trước khi nâng cấp | dev-backend |
| R-05 | Dò số dư (SEC-M9-02). Kênh chuyển quỹ qua lại (rẻ, không để lại chi phí) **đã đóng** ở bản sửa 2: chuyển quỹ chỉ cho `can_view_balances`. Còn kênh thử phiếu chi | Thấp | Thấp | Lý do còn lại: kiểm số dư là quy tắc bắt buộc (BR-CASH-01), không bỏ được. Biện pháp: lần thử thành công là phiếu chi thật có nhật ký, chỉ ADMIN hủy được; lần thử 422 không có phiếu. Khuyến nghị vận hành: đếm `ACCOUNT_BALANCE_INSUFFICIENT` theo người dùng trong log request, cảnh báo khi > 10 lần/giờ (không phải điều kiện nghiệm thu M9) | Chủ dự án (chấp nhận), dev-backend (log) |
| R-13 | Ghi lặp chuyển quỹ khi hai request cùng `id` song song (SEC-M9-01): kiểm lặp chỉ trước khóa nên cả hai cùng ghi, tiền chuyển hai lần | Vừa | Cao: sai số dư thật | D-18: tra lại sau khóa + chỉ mục duy nhất một phần `uq_account_txn_transfer_once` + so nội dung gồm `note` từ hai dòng đã ghi; test 10 request cùng `id` × 30 lượt | dev-backend, QA |
| R-14 | Sau B2, màn nhập kho/trả nợ/trả hàng của người không `can_view_balances` gọi `GET /accounts` sẽ nhận 403 | Cao nếu phát hành B2 không kèm D-17 | Vừa: STAFF được cấp `import.create`/`debt.pay`/`return.create` không lập được chứng từ | E11-E13 và đổi nguồn tài khoản ở app (F2) trong cùng bản phát hành với B2 | dev-backend, dev-frontend |
| R-06 | Sai ranh giới ngày VN (lọc theo UTC) | Vừa | Vừa: báo cáo lệch ngày | Hàm dùng chung `_vn_day_start_utc`; test 23:59:59/00:00:00 (AC-M9-51, 77, 78) | dev-backend |
| R-07 | Module khác lấy `occurred_at` trước khi khóa (M8 trả hàng) ⇒ `balance_after` không tăng theo `occurred_at` trên báo cáo | Vừa | Thấp: hiển thị khó hiểu; tổng vẫn đúng vì dùng `SUM` | Báo cáo không dựa vào `balance_after` để tính; đề xuất M8/M3 lấy giờ sau khóa (ngoài M9) | Architect (theo dõi), dev-backend M8 |
| R-08 | Tồn đầu `SUM` chậm khi lịch sử lớn | Thấp ở V1 | Vừa | Đo theo NFR; khi một phạm vi > 500.000 dòng thì cân nhắc bảng chốt số dư theo ngày (ADR mới) | Architect |
| R-09 | Tổng giữa các trang lệch do giao dịch commit trễ quanh `as_of` | Thấp | Thấp | `as_of` trong cursor; ghi nhận | – |
| R-10 | Đổi `MAX_MONEY_VND` mà quên CHECK của `expenses.amount` | Thấp | Vừa | Ghi chú trong `limits.py` trỏ ADR; test biên | dev-backend |
| R-11 | Thiếu đường vào UI (M8-UI-OBS-01) | Vừa | Vừa | AC-M9-92..95; điều hướng thật, không chỉ deep link | dev-frontend, QA |
| R-12 | Hủy phiếu thuộc kỳ thuế đã chốt (Q-10) làm số liệu M11 lệch bản `FINALIZED` | Vừa (khi có M11) | Vừa | M9 không chặn (BR-M9-30); M11 phải chụp số liệu vào `TaxData` khi chốt (I-15) | Chủ dự án, M11 |

Rủi ro cao nhất: **R-01** (rò số dư qua M1) và **R-02** (đồng thời trên số dư). Cả hai là điều kiện nghiệm thu M9.

---

## 13. Điểm cần chủ dự án quyết

**Không còn điểm mở cho M9.** Các điểm đã được chủ dự án chốt 2026-10-28 và 2026-10-29 (bản sửa 2):

| # | Điểm | Đã chốt | Áp vào |
|---|---|---|---|
| 13.1 | STAFF được cấp `cashbook.write` có được chuyển quỹ không | **Thay bởi quyết định 2026-10-29:** không được; chuyển quỹ chỉ cho `can_view_balances` (đóng kênh dò số dư SEC-M9-02). Quyết định 2026-10-28 ("được, `balance_after = null`") bị thay | D-08, 9.2, B2 |
| 13.5 | Ai quản lý danh mục (2026-10-29) | Chỉ ADMIN hoặc MANAGER có `cashbook.write`; STAFF được cấp chỉ xem và chọn | D-16, 6.3, F3 |
| 13.2 | STAFF được cấp xem mọi phiếu hay chỉ phiếu mình lập (Q-23) | Xem mọi phiếu của cửa hàng; không thêm điều kiện `created_by` | E6, E7 |
| 13.3 | Thanh điều hướng | Không thêm tab; nhóm "Thu chi & Sổ quỹ" trong menu Thêm, theo designer | 11.3, F2 |
| 13.4 | RPO/RTO | Ngoài phạm vi M9; ghi là khuyến nghị cho vận hành | 12.1 |

Các câu hỏi còn lại trong spec (Q-10 hủy trong kỳ thuế đã chốt, Q-15 mẫu sổ, Q-21 M10 sinh phiếu, Q-22 thu khác có tính thuế không) thuộc M10/M11, không chặn M9. Q-07 đã có quyết định sản phẩm DC-8 và cách hiện thực D-14.

---

## 14. Hệ quả

Lợi ích: không thêm hạ tầng (không hàng đợi, cache, bảng idempotency); dùng lại sổ cái, khóa, bộ đếm, mẫu chống lặp đã qua QA M3/M5/M8; một nguồn quyết định xem số dư cho cả M1 và M9.

Chi phí: sửa M1 (quyền xem tài khoản, `/auth/me`, phản hồi chuyển quỹ, ẩn hàng "Tài khoản & Sổ quỹ" trên app), mở rộng `audit_logs`, thêm keyset cursor, thêm một cột cờ thuế trên `expenses`, nhóm mới trong menu Thêm (không đổi thanh dưới).

Module bị ảnh hưởng: M1 (permissions, accounts controller/service/schemas, chống lặp chuyển quỹ, revision 5.5, auth, ledger read API, audit), M3/M7/M8 (thêm E11-E13, app đổi nguồn tài khoản; bản sửa 2), M12 (dùng `ensure_writable` qua dependency), M10/M11 (sau này gọi service công khai M9).

Việc BA cần cập nhật spec theo ADR (BA không cần chờ):
| Spec | Cập nhật |
|---|---|
| Mục 5, AC-M9-16, 18, 59, 65 | `txn_type` là `EXPENSE_OUT`/`INCOME_IN` (không phải `EXPENSE`/`OTHER_INCOME`); dòng đối ứng giữ `txn_type` gốc, `ref_type = EXPENSE_VOID` |
| BR-M9-16, AC-M9-20, 46, 71 | Phiếu thu khác dùng `PT` + 6 số, bộ đếm riêng (P-10) |
| BR-M9-02, AC-M9-58 | Bộ lọc id cửa hàng khác: `404 NOT_FOUND` (D-07) |
| BR-M9-04, AC-M9-55, 57, 89, 95 | API phiếu không trả `balance_after` cho ai; STAFF được cấp gọi báo cáo nhận `403` (P-6, D-10) |
| Mục 7.4, BR-M9-35 | Kỳ báo cáo tối đa 366 ngày, `400 REPORT_RANGE_TOO_LARGE` |
| BR-M9-38, AC-M9-85 | Phản hồi báo cáo có thêm `as_of`; `breakdown` mỗi phần tử có `total_in`, `total_out`, `count` |
| DC-5, mục 3.1 (dòng STAFF được cấp), BR-M9-04, BR-M9-41, AC-M9-102 | Nguồn danh sách tài khoản là `GET /cashbook/account-options` (D-09), **không** phải `GET /pos/payment-options` như spec v1.1 đang ghi |
| BR-M9-08, AC-M9-112, mục 12.2 dòng 24 (DB) | Cờ thuế chụp vào phiếu: cột `expenses.is_tax_deductible` (D-14). AC-M9-112 kiểm: `GET /expenses/{P1}` có `is_tax_deductible = true` và `category.is_tax_deductible = false`; `GET /expenses/{P2}` có `is_tax_deductible = false`; SQL `expenses.is_tax_deductible` của P1/P2 lần lượt `true`/`false`; thêm biến thể song song `PATCH` cờ cùng lập phiếu (mỗi phiếu mang đúng cờ cũ hoặc mới theo thứ tự commit) |
| BR-M9-33, UC-M9-03, AC mới | `GET /expenses` trả `summary {total_expense, total_other_income, count}` theo cùng bộ lọc, chỉ phiếu `ACTIVE`, giống nhau mọi trang (D-15). Đề xuất AC: 3 phiếu (chi 1.500.000, thu 300.000, chi 200.000 đã hủy) → `summary = {1500000, 300000, 2}`; lọc `status=VOIDED` → `summary` bằng 0; đọc 3 trang → `summary` giống nhau |
| UC-M9-07, AC-M9-92..95 | Đường vào qua nhóm "Thu chi & Sổ quỹ" trong menu Thêm (không có tab); AC-M9-94/95 thêm: hàng "Tài khoản & Sổ quỹ" (M1) không hiện với STAFF, kể cả STAFF được cấp `cashbook.write` |
| AC-M9-89 | STAFF được cấp gọi trực tiếp `GET /cashbook/report` nhận `403 PERMISSION_DENIED` từ máy chủ |
| Mục 3.1, 3.2 (ma trận), DC-5, UC-M9-01, AC-M9-02, 07, 08, 09, 11, 103, 111 (bản sửa 2) | Quản lý danh mục chỉ ADMIN/MANAGER có `cashbook.write` (D-16). Thêm AC: `T2` `GET /expense-categories` → 200; `T2` `POST`/`PATCH` (tên, cờ thuế, `status`) → `403 PERMISSION_DENIED`, không đổi dữ liệu, không ghi nhật ký; `T2` lập phiếu với danh mục `ACTIVE` → 201. AC-M9-103: với `T2` không có nút "Thêm danh mục" |
| DC-5, mục 3.1 (bản sửa 2) | STAFF được cấp `cashbook.write` **không** chuyển quỹ; thêm AC: `T2` `POST /accounts/transfer` → `403 PERMISSION_DENIED`, không có dòng sổ cái; `M`, `A` → 201 có `balance_after` |
| (M1, ngoài spec M9) | AC cho chống lặp chuyển quỹ song song (D-18), schema tiền strict và ký tự điều khiển/bidi (D-20), E11-E13 (D-17), `SUBSCRIPTION_READ_ONLY` cho ghi `accounts`: QA thêm vào kế hoạch kiểm thử M1 hồi quy |
| AC-M9-10, 47 | Chỉ kiểm HTTP 405 (mã `error.code` theo bộ xử lý chung) |
| BR-M9-22, 29 | Nhật ký theo bảng 9.4 (P-7), lưu ở `audit_logs` (+`before_data`, `after_data`, `device_id`) |
| AC-M9-37 | Gửi lại khi gói đã `EXPIRED` trả `403 SUBSCRIPTION_READ_ONLY` (gói kiểm trước `id`) |

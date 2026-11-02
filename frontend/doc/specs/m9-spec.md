# M9 — Thu chi và sổ quỹ nội bộ: Spec đầy đủ

- Phiên bản: 1.3 (BA, 2026-10-29). Cập nhật theo review bảo mật/mã và quyết định mới của chủ dự án 2026-10-29 (mục 2, DC-19..DC-24): chuyển quỹ chỉ cho `can_view_balances`; quản lý danh mục chỉ ADMIN/MANAGER; thêm AC cho ghi lặp, kiểu dữ liệu strict, ký tự điều khiển, chế độ chỉ đọc của `accounts`, danh sách tài khoản không số dư ở M3 và M8, độ bền form, tương phản. ADR-M9-0001 bản sửa 2 đang được Architect cập nhật song song: nếu lệch, ADR bản sau cùng thắng; tại thời điểm viết, ADR trong repo còn ở bản sửa 1 (chưa có `can_manage_expense_categories`, `payment-accounts`, `refund-accounts`, chặn chuyển quỹ), các mục này theo chỉ đạo của người giao việc.
- Phiên bản 1.2 (BA, 2026-10-28). Đồng bộ với `frontend/doc/adr/adr-m9-0001-thu-chi-so-quy.md` (ADR-M9-0001, đã Chấp nhận, bản sửa 1; viết tắt "ADR", quyết định `D-xx`) và `frontend/doc/design/m9-design.md`. Mọi câu hỏi giao Architect (Q-03, 06, 11, 13, 14, 18, 19, 20, 24) đã được ADR quyết, ghi ở mục 2.1.
- Lịch sử: 1.1 (quyết định sản phẩm Q-01..23); 1.0 (bản đầu). Chưa có mã M9; tài liệu là đầu vào cho Dev, UI Designer, QA.
- Thứ tự ưu tiên khi mâu thuẫn (theo ADR): quyết định chủ dự án 2026-10-28 > ADR > spec này > RM/SS/DB.
- Nguồn: `SYSTEM_SPECIFICATION.md` (SS), `PROJECT_MODULES_ROADMAP.md` (RM, mục 6.9 là M9), `DATABASE_SPECIFICATION.md` (DB). Số dòng trích theo bản hiện hành trên nhánh `feature/m8`.
- Quy ước nhãn: **[ĐÃ CHỐT 2026-10-28]** = quyết định của chủ dự án (thay cho nhãn `[CẦN DUYỆT]`/`[NHÁP]` cũ của RM). **[ADR D-xx]** = Architect đã quyết trong ADR-M9-0001 (hợp đồng API, lược đồ, tên giá trị); Dev làm theo ADR. Không còn nhãn `[ĐỀ XUẤT]`, `[CHỜ Q-xx]`, `[Architect quyết trong ADR]`.
- Tên trường API theo `snake_case` (D18, RM 4.7); hình dạng JSON chi tiết nằm ở ADR mục 6.

---

## 1. Mục tiêu và phạm vi

### 1.1. Làm
1. Danh mục thu chi (`ExpenseCategory`): xem, tạo, sửa tên và cờ chi phí được trừ, ngừng dùng, kích hoạt lại.
2. Phiếu chi (`EXPENSE`) và phiếu thu khác (`OTHER_INCOME`) (`Expense`): lập, xem danh sách, xem chi tiết. Mỗi phiếu ghi đúng một dòng sổ cái (`AccountTransaction`).
3. Hủy phiếu (chỉ ADMIN): phiếu thành `VOIDED`, sinh dòng sổ cái đối ứng, ghi `OperationHistory`.
4. Báo cáo sổ quỹ theo tài khoản (một hoặc tất cả) và kỳ: tồn đầu, tổng thu, tổng chi, tồn cuối, các dòng sổ.

### 1.2. Không làm
- Chi phí nhập hàng (phiếu nhập M3 đã ghi, BR-CASH-07, SS 235). Lương chi tiết theo nhân viên (RM 959). Chuyển quỹ, điều chỉnh quỹ (M1, RM 307-308). Đối soát sao kê (M10). Tính thuế (M11).
- Sửa phiếu đã lập (RM M9-R3). Xóa danh mục (xem BR-M9-07). Phiếu thu chi lặp định kỳ, đính kèm ảnh chứng từ: không có trong đặc tả, không làm.
- Mẫu sổ quỹ chuẩn (S3-HKD hay tên khác) và xuất tệp theo mẫu: hoãn M11 `[XÁC MINH]` (Q-15).
- **Xuất báo cáo sổ quỹ ra tệp: KHÔNG thuộc M9, thuộc M11 (cần `tax.manage`)** (đã chốt 2026-10-28, Q-12). M9 chỉ có báo cáo xem trên màn hình. Giữ ghi chú ở mục UC-M9-06.

### 1.3. Phụ thuộc
- M1: `Account`, `AccountTransaction`, quy trình ghi sổ cái `post_transaction`, khóa dòng tài khoản `lock_account` (RM 187; `backend/app/services/ledger.py`), cờ quyền, thuê bao.
- M12: kiểm tra thuê bao `EXPIRED` (SS BR-SUB-03).
- Được đọc bởi M11 (phiếu `ACTIVE` kèm `is_tax_deductible` của phiếu, không đọc cờ hiện hành của danh mục; ADR D-14; RM M11-R4 "Expense loại EXPENSE chưa hủy") và có thể được ghi bởi M10 qua `ExpenseService.post_expense` (DB 888; hoãn, Q-21).
- Sửa kèm M1 (ADR mục 9.2, 11.2 B2, 11.3 F2): quyền xem số dư (`can_view_balances`), `/auth/me`, `GET /accounts*`, phản hồi `POST /accounts/transfer`, ẩn hàng "Tài khoản & Sổ quỹ" trên app. Bắt buộc phát hành cùng M9 (ADR R-01).

### 1.4. Hiện trạng mã nguồn (đã kiểm bởi người giao việc, BA đối chiếu thêm)
- Backend chưa có module `expenses`. Mô hình cũ `backend/app/db/models/expense.py` lệch DB: `id` kiểu số nguyên (DB: `uuid`), `expenses.category_id` số nguyên, có cột `payment_method` (DB 978 bỏ), thiếu `expense_code`, `status`, `voided_at`, `voided_by`, `void_reason`; `expense_categories` thiếu `is_tax_deductible`, `status`.
- Cờ `cashbook.write` đã có trong `backend/app/core/permissions.py`: mặc định ADMIN, MANAGER; **không** thuộc `ADMIN_ONLY` nên ADMIN cấp được cho STAFF (DC-5). `account.manage` thuộc `ADMIN_ONLY`, không cấp được cho ai ngoài ADMIN.
- **Rò số dư đang có ở M1** (ADR mục 1.2): `accounts/controller.py::_viewer` cho mọi người có `cashbook.write` gọi `GET /accounts`, `/accounts/summary`, `/accounts/{id}`, `/accounts/{id}/transactions`; `POST /accounts/transfer` trả `balance_after`; app hiện hàng "Tài khoản & Sổ quỹ" khi có `cashbook.write`. Mâu thuẫn DC-5 khi ADMIN cấp cờ cho STAFF, phải sửa cùng M9 (UC-M9-08).
- `ledger.py` đã có `lock_account` (khóa dòng, `populate_existing`), `ensure_balance_sufficient` (lỗi chỉ mang `details.required`, không có số dư), `post_transaction`, `next_document_code`. M9 phải dùng lại, không tự cộng trừ `current_balance`.
- Frontend chưa có màn thu chi.
- Lưu ý kiểm thử: `ENFORCE_SUBSCRIPTION_READ_ONLY` mặc định `False` trong `backend/app/core/config.py`; AC về `SUBSCRIPTION_READ_ONLY` chỉ kiểm được khi bật cờ này (các báo cáo QA M7/M8 đều ghi BLOCKED vì lý do này).

---

## 2. Quyết định đã chốt 2026-10-28 và điểm chưa chốt

| Mã | Nội dung | Trạng thái |
|---|---|---|
| DC-1 | Hủy phiếu: CHỈ ADMIN (`account.manage`); bắt buộc lý do; sinh dòng sổ cái đối ứng (không sửa, không xóa dòng cũ, I-13); phiếu thành `VOIDED`; ghi `OperationHistory`; MANAGER chỉ lập và xem, không hủy | **ĐÃ CHỐT 2026-10-28** (thay `[CẦN DUYỆT]` ở RM 976, 1016) |
| DC-2 | `expenseTime`: mặc định lúc tạo, lùi tối đa 30 ngày (giờ Việt Nam), không cho tương lai | **ĐÃ CHỐT 2026-10-28** (thay `[NHÁP]` ở RM 977). Q-02 đã chốt: 30 ngày tính theo ngày lịch giờ Việt Nam, không dung sai; tương lai không cho |
| DC-3 | Hủy phiếu thu khác (`OTHER_INCOME`) là chi ra: áp BR-CASH-01; quỹ không đủ số dư và không `allow_negative` thì chặn `ACCOUNT_BALANCE_INSUFFICIENT`; hủy phiếu chi thì cộng lại | **ĐÃ CHỐT 2026-10-28** |
| DC-4 | MANAGER xem báo cáo sổ quỹ của mọi tài khoản, chỉ xem (khớp M1); STAFF không truy cập gì | **ĐÃ CHỐT 2026-10-28** |
| DC-5 (Q-04) | STAFF được ADMIN cấp `cashbook.write`: được lập phiếu thu/chi, xem danh sách và chi tiết phiếu, chọn tài khoản qua `GET /cashbook/account-options` (không số dư; ADR D-09, thay cho `GET /pos/payment-options` ở bản 1.1). KHÔNG xem báo cáo sổ quỹ (máy chủ trả `403` thật), KHÔNG thấy số dư ở bất kỳ đâu, KHÔNG hủy phiếu. KHÔNG được chuyển quỹ (M1 `POST /accounts/transfer` trả `403`, DC-19, thay cho bản 1.2 cho phép với `balance_after = null`). Chỉ xem danh mục, không tạo/sửa danh mục (DC-20). Xem mọi phiếu của cửa hàng. Báo cáo yêu cầu quyền xem tài khoản như M1 (ADMIN, MANAGER) | **ĐÃ CHỐT 2026-10-28** (chuyển quỹ, xem mọi phiếu: ADR mục 13) |
| DC-6 (Q-01) | `occurred_at` của dòng sổ cái = thời điểm ghi, không phải `expense_time` | **ĐÃ CHỐT 2026-10-28** |
| DC-7 (Q-05) | Ghi `OperationHistory` cho: lập phiếu, hủy phiếu, tạo/sửa/ngừng danh mục | **ĐÃ CHỐT 2026-10-28** |
| DC-8 (Q-07) | Cho đổi `is_tax_deductible` của danh mục đã dùng, có ghi nhật ký; chỉ ảnh hưởng tính toán từ lúc đổi, không sửa ngược phiếu cũ | **ĐÃ CHỐT 2026-10-28**; cách lưu: chụp cờ vào phiếu, cột `expenses.is_tax_deductible` (ADR D-14) |
| DC-9 (Q-08) | Không seed danh mục mặc định ở V1; trạng thái rỗng có nút "Tạo danh mục" cho người có quyền quản lý danh mục (DC-20); người khác thấy gợi ý nhờ quản lý | **ĐÃ CHỐT 2026-10-28**, sửa 2026-10-29 |
| DC-19 | `POST /accounts/transfer` chỉ cho người `can_view_balances` (ADMIN; MANAGER có `cashbook.write`). STAFF được cấp `cashbook.write` không chuyển quỹ (`403 PERMISSION_DENIED`). Thay quyết định bản 1.2 (STAFF được chuyển, `balance_after = null`) | **ĐÃ CHỐT 2026-10-29** |
| DC-20 | `POST/PATCH /expense-categories` chỉ cho ADMIN hoặc MANAGER có `cashbook.write` (`can_manage_expense_categories` trong `/auth/me`). STAFF được cấp `cashbook.write` chỉ xem danh mục (`GET`) và chọn khi lập phiếu | **ĐÃ CHỐT 2026-10-29** |
| DC-21 | Chuyển quỹ M1 chống ghi lặp theo `id` (một lần ghi, sổ cái 2 dòng; cùng `id` khác nội dung `409 DUPLICATE_REQUEST`) | **ĐÃ CHỐT 2026-10-29** (chỉ mục duy nhất một phần nếu cần: Architect) |
| DC-22 | `amount`, `opening_balance`, số dư điều chỉnh của M1 nhận số nguyên strict, cận trên `MAX_MONEY_VND`; trường chữ từ chối ký tự điều khiển và ký tự bidi (`400`, không `500`); các endpoint ghi của `accounts` trả `SUBSCRIPTION_READ_ONLY` khi hết gói | **ĐÃ CHỐT 2026-10-29** |
| DC-23 | Thêm `GET /import-receipts/payment-accounts` (cờ `import.create`) và `GET /returns/refund-accounts` (cờ `return.create`): danh sách tài khoản không số dư, chỉ `ACTIVE`, để form nhập hàng M3 và hoàn tiền M8 chọn tài khoản mà không cần `GET /accounts` | **ĐÃ CHỐT 2026-10-29** |
| DC-24 | Yêu cầu độ bền giao diện form: trạng thái form bền khi tiến trình bị thu hồi; chọn lại sau lỗi mạng không tạo hai phiếu; tương phản chữ số tiền ≥ 4,5:1 sáng/tối | **ĐÃ CHỐT 2026-10-29** |
| DC-10 (Q-09) | Hủy phiếu: tài khoản `INACTIVE` cho phép; `CLOSED` chặn `ACCOUNT_CLOSED` | **ĐÃ CHỐT 2026-10-28** |
| DC-11 (Q-10) | Hủy phiếu thuộc kỳ thuế: M11 chưa làm, chưa có cơ chế chốt kỳ nên cho phép; chuyển giao M11 (mục 13.2) | **ĐÃ CHỐT 2026-10-28** |
| DC-12 (Q-12) | Xuất báo cáo sổ quỹ thuộc M11 (`tax.manage`), không thuộc M9 | **ĐÃ CHỐT 2026-10-28** |
| DC-13 (Q-13) | Phiếu cũ chưa có dòng sổ cái: module mới, coi như không có dữ liệu thật; Architect kiểm bảng `expenses` hiện có và quyết migration | **ĐÃ CHỐT 2026-10-28**; ADR: `expenses`, `expense_categories` đang rỗng (0 dòng, đã kiểm), tạo lại bảng; migration dừng có thông báo nếu môi trường khác có dữ liệu (ADR mục 5) |
| DC-14 (Q-16) | Hủy rồi lập lại: phiếu mới, mã mới; mã cũ không dùng lại | **ĐÃ CHỐT 2026-10-28** |
| DC-15 (Q-17) | Tiền tố mã: `PC` cho phiếu chi (danh mục `EXPENSE`), `PT` cho phiếu thu khác (danh mục `OTHER_INCOME`); mỗi tiền tố tăng dần riêng theo cửa hàng | **ĐÃ CHỐT 2026-10-28** |
| DC-16 (Q-23) | MANAGER xem mọi phiếu, không phân biệt danh mục lương | **ĐÃ CHỐT 2026-10-28** |
| DC-17 | Dòng đối ứng khi hủy: giữ `txn_type` gốc, đảo dấu, `ref_type = EXPENSE_VOID` (phương án A, mục 5); báo cáo tính mọi dòng sổ cái, cả dòng hủy và đối ứng | **ĐÃ CHỐT 2026-10-28**; ADR D-02 |
| DC-18 | Hoãn: M10 sinh `Expense` (Q-21); thu khác có tính thuế không (Q-22, `[XÁC MINH]` M11); mẫu S3-HKD (Q-15) | **HOÃN** (mục 13.2) |

### 2.1. Quyết định của Architect (ADR-M9-0001) mà spec này áp dụng
| Mã ADR | Quyết định | Thay cho câu hỏi |
|---|---|---|
| D-01 | `expenses.id` UUID máy khách sinh; `expense_categories.id` UUIDv7 máy chủ sinh; tạo lại hai bảng cũ (rỗng) | Q-14 |
| D-02 | `txn_type`: phiếu chi `EXPENSE_OUT`, phiếu thu `INCOME_IN` (tên đang có trong mã `AccountTxnType`); `ref_type = EXPENSE`; đối ứng giữ `txn_type` gốc, `ref_type = EXPENSE_VOID`; `varchar` + CHECK, không enum PostgreSQL | Q-03, M-05 |
| D-03 | Trùng tên danh mục: duy nhất `(store_id, type, lower(name))`, `name` đã cắt khoảng trắng và NFC, tính cả `INACTIVE`, chỉ mục duy nhất ở DB; `409 EXPENSE_CATEGORY_NAME_ALREADY_USED` | Q-06 |
| D-04 | Báo cáo "tất cả tài khoản": chuyển quỹ gộp cả hai chân vào `total_in`/`total_out`, kèm `breakdown` | Q-11 |
| D-05 | Chống lặp: cột `request_hash` SHA-256 trên payload chuẩn hóa; hủy phiếu không có `id` riêng, gửi lại trả `409 EXPENSE_ALREADY_VOIDED` kèm `details` người/giờ hủy | Q-18 |
| D-06 | Giới hạn: `amount` 1..10^13; `recipient_name` ≤ 255; `description` ≤ 1000; `reason` 1..500; tên danh mục 1..255; `limit` 1..200 mặc định 50, ngoài miền `400`; kỳ báo cáo ≤ 366 ngày (`400 REPORT_RANGE_TOO_LARGE`) | Q-19 |
| D-07 | Bộ lọc `account_id`/`category_id` của cửa hàng khác: `404 NOT_FOUND` ở `GET /expenses` và `GET /cashbook/report` | Q-20 |
| D-08 | `can_view_balances(user)` = có `account.manage` hoặc (vai trò `MANAGER` và có `cashbook.write`); `/auth/me` trả `can_view_balances`; dùng cho báo cáo và các API số dư M1 | M-08 |
| D-09 | `GET /cashbook/account-options` (cờ `cashbook.write`): `id`, `name`, `account_type`, `bank_name`, `is_default`, `status`; không số dư | Q-04(c) |
| D-10 | API phiếu (`POST/GET /expenses...`) không bao giờ trả `balance_after` hay số dư cho bất kỳ vai trò nào; số dư chỉ có ở `GET /cashbook/report` | |
| D-11 | Phân trang keyset mờ cho `GET /expenses`, `GET /expense-categories`, `GET /cashbook/report`; báo cáo có `as_of` trong cursor | |
| D-12 | Nhật ký dùng `audit()` (bảng `audit_logs` là hiện thực `OperationHistory`), thêm 3 cột `before_data`, `after_data`, `device_id` | M-12 |
| D-14 | Cờ thuế chụp vào phiếu: cột `expenses.is_tax_deductible`; API trả `is_tax_deductible` của phiếu (cờ lúc lập) và `category.is_tax_deductible` (cờ hiện hành) | Q-24 |
| D-15 | `GET /expenses` trả `summary {total_expense, total_other_income, count}` theo cùng bộ lọc, chỉ phiếu `ACTIVE` | |

Còn mở thật sự: Q-15 (mẫu S3-HKD, hoãn M11), Q-22 (thu khác có tính thuế, `[XÁC MINH]` M11); chuyển giao Q-10, Q-12 cho M11, Q-21 cho M10 (mục 13).

---

## 3. Actor, vai trò, ma trận quyền

### 3.1. Actor
- ADMIN (chủ cửa hàng): mọi hành động M9.
- MANAGER (có `cashbook.write`): lập phiếu, quản lý danh mục (`can_manage_expense_categories`), chuyển quỹ, xem danh sách, xem báo cáo mọi tài khoản. Không hủy phiếu.
- STAFF mặc định: không có cờ `cashbook.write`, không dùng được bất kỳ API M9 nào.
- STAFF được ADMIN cấp `cashbook.write` (ủy quyền, D5; đã chốt 2026-10-28, DC-5): lập phiếu thu/chi, xem danh sách và chi tiết phiếu, xem mọi phiếu của cửa hàng, **xem** danh mục và chọn khi lập phiếu (không tạo/sửa/ngừng danh mục, DC-20), chọn tài khoản qua `GET /cashbook/account-options` (tên và loại, không số dư; ADR D-09). Không chuyển quỹ (`403`, DC-19), không xem báo cáo sổ quỹ (máy chủ trả `403`), không thấy số dư ở bất kỳ đâu, không hủy phiếu.
- Hệ thống: máy chủ cấp `expense_code`, ghi sổ cái, ghi nhật ký.

### 3.2. Ma trận vai trò × hành động × cờ
R = thực hiện, I = được xem, A = duyệt (M9 không có luồng duyệt nào, cột A không dùng), "-" = không được; mọi ô "-" trả `403 PERMISSION_DENIED`.

| Hành động | Cờ cần | ADMIN | MANAGER | STAFF mặc định | STAFF được cấp `cashbook.write` |
|---|---|:---:|:---:|:---:|:---:|
| Xem danh mục thu chi, chọn khi lập phiếu | `cashbook.write` | I | I | - | I (theo cờ) |
| Tạo, sửa, ngừng, kích hoạt danh mục | `cashbook.write` **và** `can_manage_expense_categories` (ADMIN, hoặc MANAGER có `cashbook.write`) | R | R | - | - (`403`, DC-20) |
| Lập phiếu chi, phiếu thu khác | `cashbook.write` | R | R | - | R (theo cờ, DC-5) |
| Xem danh sách, chi tiết phiếu | `cashbook.write` | I | I | - | I (theo cờ) |
| Hủy phiếu | `account.manage` | R | - | - | - (cờ không cấp được) |
| Chọn tài khoản để lập phiếu (`GET /cashbook/account-options`) | `cashbook.write` | I | I | - | I (không số dư) |
| Xem báo cáo sổ quỹ (mọi tài khoản) | `cashbook.write` **và** `can_view_balances` | I | I (chỉ xem) | - | - (`403` thật ở máy chủ, DC-5) |
| Xem số dư (tồn đầu, tồn cuối, `balance_after` ở báo cáo; M1 `GET /accounts*`) | `can_view_balances` (= `account.manage`, hoặc vai trò MANAGER có `cashbook.write`) | I | I | - | - (không thấy số dư ở bất kỳ đâu, DC-5) |
| Chuyển quỹ (M1, `POST /accounts/transfer`) | `cashbook.write` **và** `can_view_balances` | R | R | - | - (`403`, DC-19) |
| Chọn tài khoản trả tiền khi nhập hàng (M3), hoàn tiền (M8), không số dư | `import.create` (`GET /import-receipts/payment-accounts`), `return.create` (`GET /returns/refund-accounts`) | I | I | I (M8: `return.create` mặc định; M3: chỉ khi có `import.create`) | I (theo cờ tương ứng) |
| Xem hàng "Tài khoản & Sổ quỹ" (M1) trong menu Thêm | `can_view_balances` | I | I | - | - |
| Xem số dư bị lộ qua thông báo lỗi | - | không ai | không ai | không ai | không ai (BR-M9-14) |

MANAGER bị ADMIN thu hồi `cashbook.write`: mất toàn bộ quyền M9 (kể cả báo cáo) và token cũ bị vô hiệu (`tokenVersion` tăng, M1-R5).

### 3.3. Dữ liệu nhạy cảm và ai được xem
| Dữ liệu | Ai xem | Ghi chú |
|---|---|---|
| Số dư tài khoản: `opening_balance`, `closing_balance`, `balance_after` (chỉ ở `GET /cashbook/report`) và số dư M1 | người có `can_view_balances` (ADMIN, MANAGER có `cashbook.write`) | Khớp M1 (RM 345, SS 327). STAFF kể cả được cấp `cashbook.write` không xem. API phiếu không bao giờ trả số dư (D-10). Không bao giờ nằm trong thông báo lỗi |
| Tổng thẻ danh sách phiếu `summary` | người có `cashbook.write` | Chỉ là tổng số tiền các phiếu mà người gọi đã được xem từng phiếu, không phải số dư (D-15) |
| Số tiền, người nhận, mô tả của phiếu (kể cả phiếu "Lương") | người có `cashbook.write` | Không ẩn theo danh mục; MANAGER xem mọi phiếu kể cả danh mục lương (đã chốt 2026-10-28, DC-16) |
| Lý do hủy, người hủy | người có `cashbook.write` | |
| `is_tax_deductible` | người có `cashbook.write` | Không phải tờ khai thuế; tờ khai là M11 (`tax.manage`) |
| `OperationHistory` | ADMIN (xem nhật ký thuộc phạm vi khác) | M9 không có màn xem nhật ký |

---

## 4. Dữ liệu liên quan (chỉ tham chiếu đặc tả hiện có)

| Bảng | Cột dùng | Ghi/đọc | Ghi chú |
|---|---|---|---|
| `ExpenseCategory` (DB 581-589) | `categoryId`, `storeId`, `name` (≤255), `type` (`expense_type`), `isTaxDeductible`, `status` (varchar(20), giá trị `ACTIVE`/`INACTIVE`, DB 587 chưa liệt kê, xem mục 12), `createdAt` | Ghi, đọc | `type` bất biến |
| `Expense` (DB 591-608) | `expenseId`, `storeId`, `expenseCode` (unique theo cửa hàng), `categoryId`, `accountId`, `createdBy`, `amount` (bigint, 1..10^13), `expenseTime`, **`isTaxDeductible` (cột mới, cờ chụp lúc lập, D-14)**, `recipientName` (≤255), `description`, `status` (`ACTIVE`/`VOIDED`), `voidedAt`, `voidedBy`, `voidReason`, **`requestHash` (cột mới, D-05)**, `createdAt` | Ghi, đọc | Không có `paymentMethod` (suy từ loại tài khoản). Không lưu `type` (suy từ danh mục) |
| `AccountTransaction` (DB 196-214) | `txnId`, `accountId`, `txnType` (`EXPENSE_OUT`, `INCOME_IN`), `signedAmount`, `balanceAfter`, `refType` (`EXPENSE`, `EXPENSE_VOID`), `refId`, `note`, `createdBy`, `occurredAt` | Ghi thêm, đọc | I-13: không sửa, không xóa |
| `audit_logs` (hiện thực `OperationHistory`) | thêm cột `before_data`, `after_data`, `device_id` (D-12) | Ghi thêm | I-13 |
| `document_sequences` | `doc_type` `EXPENSE` (tiền tố `PC`), `OTHER_INCOME` (tiền tố `PT`) | Ghi | Không đổi lược đồ |
| `Account` (DB 171-194) | `status`, `accountType`, `allowNegative`, `currentBalance` | Đọc, cập nhật `currentBalance` qua `post_transaction` | I-05 |
| `OperationHistory` (DB 766-785) | `feature`, `actionType`, `objectType`, `objectId`, `beforeData`, `afterData`, `changeContent`, `userId`, `deviceId`, `performedAt` | Ghi thêm | I-13 |
| `StoreSubscription`, `User` | trạng thái thuê bao, cờ quyền | Đọc | |

Ma trận ghi (DB 893): "Thu chi" = `Expense`, `AccountTransaction`; RM 968 thêm `OperationHistory`; hủy phiếu chưa có hàng riêng trong DB 893 (xem mục 12, mâu thuẫn M-03).

Bất biến liên quan: I-05 (số dư = Σ sổ cái gồm `OPENING`, `balanceAfter` nhất quán, không âm trừ `allowNegative`), I-13 (chỉ ghi thêm). **Bất biến cho QA** (ADR mục 4.2; chưa có trong DB 853-873, xem mục 12):
- I-M9-a: mỗi `Expense` có đúng một dòng sổ cái `ref_type = EXPENSE`, `ref_id = id`, cùng `account_id`, `signed_amount = -amount` (chi) hoặc `+amount` (thu), `txn_type = EXPENSE_OUT`/`INCOME_IN`.
- I-M9-b: `status = VOIDED` khi và chỉ khi có đúng một dòng `ref_type = EXPENSE_VOID`, `ref_id = id`, cùng `txn_type` và `account_id`, `signed_amount` đối dấu dòng gốc.
- I-M9-c: `expense_code` khớp `^PC\d{6,}$` (danh mục `EXPENSE`) hoặc `^PT\d{6,}$` (danh mục `OTHER_INCOME`); duy nhất trong cửa hàng; `1 ≤ amount ≤ 10.000.000.000.000`.
- I-M9-d: `expenses.is_tax_deductible` bằng giá trị cờ của danh mục tại thời điểm lập phiếu (theo nhật ký danh mục gần nhất trước `created_at` của phiếu, hoặc giá trị lúc tạo danh mục).

---

## 5. Loại giao dịch sổ cái cho M9 (phương án A đã chốt 2026-10-28, DC-17; tên giá trị theo ADR D-02)

DB 86-89 ghi `account_txn_type` là `EXPENSE`, `OTHER_INCOME`; mã nguồn đang chạy dùng `EXPENSE_OUT`, `INCOME_IN` (`backend/app/db/enum.py`, nhãn UI đã có) và `txn_type` là `varchar(30)`. ADR D-02 chọn tên trong mã. Spec và AC dùng `EXPENSE_OUT`, `INCOME_IN`; DB spec cần sửa theo (mục 12.2).

| Dòng | `txn_type` | `signed_amount` | `ref_type` | `ref_id` | `occurred_at` |
|---|---|---|---|---|---|
| Phiếu chi | `EXPENSE_OUT` | −`amount` | `EXPENSE` | `expense.id` | thời điểm ghi sổ (BR-M9-40) |
| Phiếu thu khác | `INCOME_IN` | +`amount` | `EXPENSE` | `expense.id` | thời điểm ghi sổ |
| Đối ứng khi hủy phiếu chi | `EXPENSE_OUT` (giữ loại gốc) | +`amount` | `EXPENSE_VOID` | `expense.id` | thời điểm hủy |
| Đối ứng khi hủy phiếu thu | `INCOME_IN` (giữ loại gốc) | −`amount` | `EXPENSE_VOID` | `expense.id` | thời điểm hủy |

`note` của dòng: "Phiếu chi PC000123", "Phiếu thu PT000045", "Hủy phiếu chi PC000123". Dòng gốc và dòng đối ứng cùng tham chiếu `expense.id`; dòng đối ứng là **dòng mới**, không sửa dòng gốc. Không thêm giá trị `txn_type` cho dòng hủy (phương án B đã loại, ADR D-02).

Phiếu thu chi trên tài khoản loại `BANK`: M9 không đối chiếu với sao kê (M10).

---

## 6. Trạng thái phiếu và chuyển trạng thái

```
(tạo thành công) --> ACTIVE --[POST /expenses/{id}/void, ADMIN, có lý do]--> VOIDED (kết thúc)
```
- Chỉ có một chuyển: `ACTIVE → VOIDED`. Không đảo ngược, không "khôi phục", không sửa.
- `VOIDED → VOIDED`: `409 EXPENSE_ALREADY_VOIDED`, không ghi gì.
- Danh mục: `ACTIVE ⇄ INACTIVE` (hai chiều, qua `PATCH`).

---

## 7. Các trường nhập

### 7.1. Phiếu (`POST /expenses`)
| Trường | Bắt buộc | Định dạng | Độ dài / miền giá trị | Lỗi khi sai |
|---|:---:|---|---|---|
| `id` | Có | UUID chuỗi (máy khách sinh, nên UUIDv7; máy chủ chấp nhận UUID hợp lệ, không kiểm phiên bản; ADR 6.4) | 36 ký tự | `400 VALIDATION_FAILED` |
| `category_id` | Có | UUID (ADR D-01) | thuộc cửa hàng, `status = ACTIVE` | thiếu/sai định dạng: `VALIDATION_FAILED`; khác cửa hàng hoặc không có: `404 NOT_FOUND`; `INACTIVE`: `422 EXPENSE_CATEGORY_INACTIVE` |
| `account_id` | Có | UUID | thuộc cửa hàng, `status = ACTIVE`, loại `CASH`/`BANK`/`E_WALLET` | khác cửa hàng: `404 NOT_FOUND`; `INACTIVE`/`CLOSED`: `422 ACCOUNT_CLOSED` |
| `amount` | Có | số nguyên JSON strict (từ chối chuỗi, số thực kể cả `1500000.0`, `null`, boolean) | `1 ≤ amount ≤ 10.000.000.000.000` | kiểu sai/thiếu/null: `VALIDATION_FAILED`; nguyên nhưng ngoài miền (kể cả > 2^63−1): `400 EXPENSE_AMOUNT_INVALID` kèm `details.min_amount = 1`, `details.max_amount = 10000000000000` |
| `expense_time` | Không | ISO-8601 **có** múi giờ (`Z` hoặc `±hh:mm`) | từ 00:00 giờ VN của (ngày VN hôm nay − 30 ngày) đến thời điểm máy chủ nhận request | thiếu múi giờ: `VALIDATION_FAILED`; ngoài miền: `422 EXPENSE_TIME_OUT_OF_RANGE` |
| `recipient_name` | Không | chuỗi, cắt khoảng trắng hai đầu; rỗng coi là không có | ≤ 255 ký tự | `VALIDATION_FAILED` |
| `description` | Không | chuỗi, cắt khoảng trắng; rỗng coi là không có | ≤ 1000 ký tự (DB là `text`; ADR D-06) | `VALIDATION_FAILED` |

Giới hạn `10.000.000.000.000` = `MAX_MONEY_VND` trong `backend/app/core/limits.py` (ADR D-06; chưa có trong đặc tả gốc, xem mục 12.2). Thân request cấm trường lạ (`extra = forbid`): trường không khai báo → `400 VALIDATION_FAILED`.

### 7.2. Hủy phiếu (`POST /expenses/{id}/void`)
| Trường | Bắt buộc | Định dạng | Độ dài | Lỗi |
|---|:---:|---|---|---|
| `reason` | Có | chuỗi, cắt khoảng trắng hai đầu, sau cắt không rỗng | 1 đến 500 ký tự (ADR D-06, như M3) | `400 VALIDATION_FAILED` |

### 7.3. Danh mục
| Trường | Bắt buộc | Định dạng | Miền | Lỗi |
|---|:---:|---|---|---|
| `name` | Có (POST); không (PATCH) | chuỗi chuẩn hóa NFC, cắt khoảng trắng hai đầu | 1 đến 255 ký tự sau cắt | `VALIDATION_FAILED`; trùng: `409 EXPENSE_CATEGORY_NAME_ALREADY_USED` (ADR D-03) |
| `type` | Có (POST); **không được gửi ở PATCH** | enum | `EXPENSE`, `OTHER_INCOME` | `VALIDATION_FAILED` |
| `is_tax_deductible` | Có (POST, RM 986); không (PATCH) | boolean | `true`/`false` | `VALIDATION_FAILED` |
| `status` | Không (chỉ PATCH) | enum | `ACTIVE`, `INACTIVE` | `VALIDATION_FAILED` |

### 7.4. Tham số truy vấn
| Tham số | API | Bắt buộc | Định dạng, miền |
|---|---|:---:|---|
| `from`, `to` | `GET /expenses` | Không | `YYYY-MM-DD` ngày lịch giờ VN, bao gồm hai đầu; `from ≤ to` |
| `from`, `to` | `GET /cashbook/report` | **Có** | như trên; `to − from + 1 ≤ 366` ngày, vượt: `400 REPORT_RANGE_TOO_LARGE` `details.max_days = 366` |
| `account_id` | `GET /cashbook/report`, `GET /expenses` | Không | UUID; không có = mọi tài khoản của cửa hàng, gồm cả `INACTIVE`, `CLOSED`; của cửa hàng khác hoặc không có: `404 NOT_FOUND` (D-07) |
| `category_id`, `type`, `status` | `GET /expenses` | Không | UUID (khác cửa hàng: `404`); `type` ∈ {`EXPENSE`,`OTHER_INCOME`}; `status` ∈ {`ACTIVE`,`VOIDED`} |
| `type`, `status` | `GET /expense-categories` | Không | enum |
| `include_inactive` | `GET /cashbook/account-options` | Không | boolean, mặc định `false` (chỉ `ACTIVE`); `true` thêm `INACTIVE`, `CLOSED` (cho bộ lọc danh sách phiếu) |
| `limit`, `cursor` | các API danh sách | Không | `limit` 1 đến 200, mặc định 50, ngoài miền `400 VALIDATION_FAILED` (không kẹp); `cursor` chuỗi mờ do máy chủ cấp, sai định dạng `400` (ADR 6.2) |

---

## 8. Quy tắc nghiệp vụ (BR-M9-nn)

Cột "Nguồn" trỏ về SS, RM, DB.

### 8.1. Quyền, cách ly, gói
- **BR-M9-01 Quyền theo cờ.** Mọi API M9 cần `cashbook.write`; `POST /expenses/{id}/void` cần `account.manage`; `POST/PATCH /expense-categories` cần thêm `can_manage_expense_categories` (BR-M9-43). Máy chủ kiểm cờ, không kiểm tên vai trò (SS 297). Riêng `GET /cashbook/report` cần thêm `can_view_balances` (BR-M9-34). Thiếu cờ: `403 PERMISSION_DENIED`, không ghi gì. Quyền và gói kiểm bằng dependency chạy trước kiểm thân request (ADR 6.1). Thứ tự lỗi: `401` (token) → `403 AUTH_MUST_CHANGE_PASSWORD` → `403 PERMISSION_DENIED` → `403 SUBSCRIPTION_READ_ONLY`/`ENTITLEMENT_REQUIRED` → `400` dữ liệu → nghiệp vụ (RM 4.2). Nguồn: SS 313-314; RM 965, 991; DC-1, DC-4.
- **BR-M9-02 Cách ly cửa hàng.** `store_id` chỉ lấy từ token. Id trong đường dẫn hoặc thân (`category_id`, `account_id`, `{id}` phiếu) thuộc cửa hàng khác hoặc không tồn tại: `404 NOT_FOUND` (không phân biệt hai trường hợp). Id trong tham số lọc (`category_id`, `account_id`) của `GET /expenses` và `GET /cashbook/report` không thuộc cửa hàng: cũng `404 NOT_FOUND` (ADR D-07). Ngoại lệ có chủ đích: `POST /expenses` với `id` trùng phiếu cửa hàng khác: `409 DUPLICATE_REQUEST`, `details` chỉ có `id` đã gửi. Nguồn: SS BR-SEC-01/02.
- **BR-M9-03 Thuê bao.** M9 không cần tính năng gói riêng (SS 350: thu chi, sổ quỹ có ở mọi gói, bảng gói là `[NHÁP]`). Thuê bao `EXPIRED`/`CANCELLED` hết kỳ: mọi API ghi (tạo/sửa danh mục, lập phiếu, hủy phiếu) trả `403 SUBSCRIPTION_READ_ONLY`; mọi API đọc (danh mục, phiếu, báo cáo) vẫn trả dữ liệu. `TRIAL`, `ACTIVE`, `GRACE` ghi được. Gói được kiểm trước khi tra `id`: gửi lại `POST /expenses` cùng `id` khi đã `EXPIRED` vẫn trả `403 SUBSCRIPTION_READ_ONLY` (ứng dụng tải `GET /expenses/{id}` để biết phiếu đã tạo chưa; ADR mục 10). Nguồn: SS D14, BR-SUB-03; RM 4.3.
- **BR-M9-04 Số dư chỉ cho người được xem [ĐÃ CHỐT 2026-10-28, DC-5; ADR D-08, D-09, D-10].** (a) `can_view_balances(user)` = có `account.manage` hoặc (vai trò `MANAGER` và có `cashbook.write`); `GET /auth/me` trả `can_view_balances`. (b) API phiếu (`POST /expenses`, `GET /expenses`, `GET /expenses/{id}`, `POST /expenses/{id}/void`) **không bao giờ** trả `balance_after` hay số dư, với mọi vai trò. (c) Số dư chỉ có ở `GET /cashbook/report` (cho người `can_view_balances`) và các API số dư M1 (`GET /accounts`, `/accounts/summary`, `/accounts/{id}`, `/accounts/{id}/transactions`, chỉ cho người `can_view_balances`; người khác `403`). (d) `POST /accounts/transfer` chỉ cho người `can_view_balances`; người khác (kể cả STAFF được cấp `cashbook.write`) nhận `403 PERMISSION_DENIED` và không có dòng sổ cái nào (DC-19; không còn trường hợp `balance_after = null`). (e) Danh sách tài khoản trong form lấy từ `GET /cashbook/account-options` (không số dư, mọi vai trò). (f) Thông báo lỗi không có số dư (BR-M9-14). Nguồn: SS 327, RM 289-290, 345.

### 8.2. Danh mục
- **BR-M9-05 Danh mục.** Có `name`, `type`, `is_tax_deductible`, `status` (mục 7.3). `type` bất biến sau khi tạo (PATCH không nhận `type`: gửi thì `VALIDATION_FAILED`, giá trị cũ giữ nguyên). Mỗi phiếu thuộc đúng một danh mục; chiều thu hay chi suy từ `type`. Nguồn: RM M9-R1, 986-987; DB 581-589.
- **BR-M9-06 Trùng tên danh mục [ADR D-03].** Duy nhất theo (cửa hàng, `type`, tên không phân biệt hoa thường), ràng buộc bằng chỉ mục duy nhất ở cơ sở dữ liệu. Hai danh mục cùng cửa hàng, cùng `type`, cùng tên sau khi chuẩn hóa (cắt khoảng trắng hai đầu, Unicode NFC, không phân biệt hoa thường) là trùng; cùng tên nhưng khác `type` (ví dụ "Thanh lý" vừa chi vừa thu) không trùng: `409 EXPENSE_CATEGORY_NAME_ALREADY_USED`. Dấu tiếng Việt có nghĩa: "Điện" khác "Dien". Danh mục `INACTIVE` vẫn tính khi kiểm trùng. Hai request tạo cùng tên chạy song song: đúng một thành công (ràng buộc duy nhất ở cơ sở dữ liệu, không để lọt `500`).
- **BR-M9-07 Ngừng dùng, không xóa.** `INACTIVE`: không dùng cho phiếu mới (`422 EXPENSE_CATEGORY_INACTIVE`); phiếu cũ giữ nguyên, vẫn hiển thị và vẫn nằm trong báo cáo. Kích hoạt lại bằng `PATCH status = ACTIVE`. V1 không có API xóa danh mục (RM 983-987 không có `DELETE`); RM 974 "không xóa danh mục đã dùng" hiểu là không có xóa (mục 12, M-11). Nguồn: RM M9-R1, 994.
- **BR-M9-08 Cờ chi phí được trừ [ĐÃ CHỐT 2026-10-28, DC-8; ADR D-14].** Cho đổi `is_tax_deductible` của danh mục kể cả đã có phiếu; mỗi lần đổi ghi `OperationHistory` (trước/sau). Khi lập phiếu, máy chủ **chép cờ của danh mục vào phiếu** (cột `expenses.is_tax_deductible`, đọc danh mục có khóa chia sẻ trong cùng giao dịch) và cờ này không bao giờ cập nhật. API phiếu trả `is_tax_deductible` ở mức phiếu (cờ tại thời điểm lập) và `category.is_tax_deductible` (cờ hiện hành); M11 đọc cờ trên phiếu. Một `PATCH` cờ chạy song song với lập phiếu cho kết quả như một trong hai thứ tự tuần tự: phiếu mang cờ cũ hoặc cờ mới, không lẫn. Với phiếu `OTHER_INCOME` cờ vẫn được chép, M9 không dùng. Nguồn: SS BR-CASH-07; DB 586.
- **BR-M9-09 Không seed danh mục [ĐÃ CHỐT 2026-10-28, DC-9].** Cửa hàng mới (đăng ký theo M1-R1, RM 298) không có danh mục. Trạng thái rỗng của form lập phiếu và danh sách danh mục: người có `can_manage_expense_categories` thấy nút "Tạo danh mục"; người khác (STAFF được cấp) thấy gợi ý nhờ quản lý tạo danh mục, không có nút (DC-20). Không ghi `balance_after` ra API phiếu (BR-M9-04).

### 8.3. Lập phiếu
- **BR-M9-10 Chiều và dấu sổ cái.** Danh mục `EXPENSE`: `signed_amount = −amount`; `OTHER_INCOME`: `+amount`. `Expense.amount` luôn dương. Nguồn: RM M9-R2; DB 598.
- **BR-M9-11 Số tiền.** Số nguyên VNĐ `1 ≤ amount ≤ 10.000.000.000.000`. `amount ≤ 0` hoặc `> 10^13`: `400 EXPENSE_AMOUNT_INVALID`, không `500` (kể cả `9223372036854775807` và `9223372036854775808`). Kiểu không phải số nguyên (chuỗi, `1500000.5`, `1500000.0`, `null`, boolean, thiếu): `400 VALIDATION_FAILED`. Nguồn: D2; RM 994; ADR 6.4.
- **BR-M9-12 Tài khoản hợp lệ.** Cùng cửa hàng, `status = ACTIVE`, loại `CASH`, `BANK` hoặc `E_WALLET` đều được (DB 978: phương thức suy từ tài khoản). `INACTIVE` hoặc `CLOSED`: `422 ACCOUNT_CLOSED` (mã M1, `details.status`). Nguồn: BR-CASH-05; RM M9-R2.
- **BR-M9-13 Điều kiện số dư (chỉ phiếu chi).** Cho phép khi `current_balance − amount ≥ 0` hoặc `allow_negative = true`. Chi đúng bằng số dư: được (số dư về 0). Thiếu 1 đồng: `422 ACCOUNT_BALANCE_INSUFFICIENT`, không có phiếu, không có dòng sổ cái, không tiêu mã phiếu. Phiếu thu không kiểm số dư. Nguồn: BR-CASH-01; RM 1009.
- **BR-M9-14 Lỗi không lộ số dư.** `details` của `ACCOUNT_BALANCE_INSUFFICIENT` chỉ có `required` (= số tiền cần chi). Cấm `balance`, `current_balance`, `shortfall`, `available` hoặc bất kỳ giá trị suy ra số dư. Áp cho mọi vai trò (như M8-BUG-02 đã sửa). Thông báo trên màn hình không kèm số dư. Nguồn: báo cáo QA M8 (REPORT-M8-RERUN-20261028, mục 2); `ledger.py` `ensure_balance_sufficient`.
- **BR-M9-15 `expense_time` [ĐÃ CHỐT 2026-10-28, DC-2 và Q-02: ngày lịch giờ Việt Nam, không dung sai].** Mặc định = thời điểm máy chủ nhận request. Nếu gửi: không sau thời điểm máy chủ nhận request (không dung sai; sau 1 phút là sai), và không trước 00:00:00 giờ VN của ngày (ngày VN hôm nay − 30). Ví dụ ngày VN hôm nay là 28/10/2026: ngày 30 = 28/09/2026, mốc sớm nhất chấp nhận = 2026-09-27T17:00:00Z; ngày thứ 31 (27/09/2026) bị từ chối. Ngoài miền: `422 EXPENSE_TIME_OUT_OF_RANGE`. Chuỗi không có múi giờ: `VALIDATION_FAILED` (D3: truyền ISO-8601 có múi giờ). Ứng dụng chỉ gửi `expense_time` khi người dùng chủ động chọn, không gửi đồng hồ máy (tránh lệch giờ máy bị từ chối). Lưu UTC.
- **BR-M9-16 Mã phiếu [ĐÃ CHỐT 2026-10-28, DC-14, DC-15].** `expense_code` do máy chủ cấp, định dạng tiền tố + 6 chữ số: `PC` cho phiếu chi (danh mục `EXPENSE`, ví dụ `PC000210`), `PT` cho phiếu thu khác (danh mục `OTHER_INCOME`, ví dụ `PT000007`); độ rộng tối thiểu 6 chữ số (quá 999.999 thì dài hơn; regex `^PC\d{6,}$`, `^PT\d{6,}$`). Mỗi tiền tố có bộ đếm tăng dần riêng theo cửa hàng (mã nguồn dùng `next_document_code` với `doc_type` riêng), duy nhất trong cửa hàng (DB 607). Cấp trong cùng giao dịch với phiếu: giao dịch hủy bỏ thì số được trả lại (không có khoảng trống do lỗi). Mã của phiếu `VOIDED` không bao giờ cấp lại; hủy rồi lập lại tạo phiếu mới với mã mới.
- **BR-M9-17 Không sửa phiếu.** Không có API sửa, xóa phiếu. Sai sót xử lý bằng hủy rồi lập lại. Nguồn: RM M9-R3.
- **BR-M9-18 Ghi nguyên tử.** `Expense` + một dòng sổ cái + cập nhật `Account.current_balance` + `OperationHistory` (BR-M9-22) trong một giao dịch cơ sở dữ liệu; lỗi bất kỳ thì không còn dòng nào. Dòng sổ cái do `post_transaction` ghi; `balance_after` = số dư sau dòng; `created_by` = người lập; `txn_type = EXPENSE_OUT`/`INCOME_IN`, `ref_type = EXPENSE`, `ref_id = expense_id` (mục 5); `occurred_at` lấy sau khi đã khóa tài khoản để `occurred_at` tăng cùng chiều `balance_after`. Nguồn: SS 4.8; DB 893; RM 187.
- **BR-M9-19 Khóa và đồng thời.** Lập phiếu: khóa dòng `Account` (`SELECT ... FOR UPDATE`, làm mới thuộc tính từ dòng đã khóa) rồi mới đọc số dư và kiểm tra. Hủy phiếu: khóa dòng `Expense` rồi khóa dòng `Account`. Mỗi request chỉ khóa một tài khoản nên không có thứ tự khóa chéo. Kiểm tra trạng thái danh mục thực hiện trong cùng giao dịch (đọc có khóa chia sẻ) để danh mục vừa bị ngừng không còn nhận phiếu mới. Hai phiếu chi chạy song song trên cùng tài khoản không được làm mất cập nhật số dư (bẫy M8-BUG-01). Nguồn: SS 4.8; `ledger.lock_account`.
- **BR-M9-20 Chống tạo trùng bằng `id`.** `id` do máy khách sinh, làm khóa chính phiếu. Gửi lại cùng `id` và cùng nội dung: `200` kèm phiếu đã có (không ghi lại, không đổi số dư). Cùng `id` khác nội dung: `409 DUPLICATE_REQUEST`. Cùng `id` đã thuộc cửa hàng khác: `409 DUPLICATE_REQUEST`, không trả dữ liệu cửa hàng kia. "Cùng nội dung" = trùng `request_hash` (SHA-256 của payload chuẩn hóa gồm `category_id`, `account_id`, `amount`, `expense_time` (hoặc `null` khi không gửi), `recipient_name`, `description` sau cắt khoảng trắng/NFC, rỗng → `null`; không gồm `id`; ADR D-05). Hệ quả: gửi lại thêm `expense_time` mà lần đầu không gửi là "khác nội dung" (`409`); vì vậy ứng dụng gửi lại nguyên payload. Lỗi `DUPLICATE_REQUEST` chỉ có `details.id`. Hai request cùng `id` chạy song song: đúng một phiếu, một dòng sổ cái; request thua trả `200` (cùng nội dung), không `409`, không `500`. Nguồn: SS BR-SEC-06, 4.7; RM 4.1.
- **BR-M9-21 Thứ tự kiểm tra khi lập phiếu.** (1) xác thực, cờ, thuê bao; (2) kiểu dữ liệu (`VALIDATION_FAILED`), `amount` (`EXPENSE_AMOUNT_INVALID`); (3) tra `id`: có thì trả `200`/`409` ngay; (4) `expense_time` (`EXPENSE_TIME_OUT_OF_RANGE`); (5) khóa tài khoản, tra tài khoản và danh mục (`NOT_FOUND`); (6) `EXPENSE_CATEGORY_INACTIVE`; (7) `ACCOUNT_CLOSED`; (8) `ACCOUNT_BALANCE_INSUFFICIENT`. Lý do bước (3) trước (4): gửi lại sau khi mốc 30 ngày trôi qua hoặc danh mục/tài khoản đổi trạng thái vẫn phải trả phiếu cũ.
- **BR-M9-22 Nhật ký [ĐÃ CHỐT 2026-10-28, DC-7].** Ghi `OperationHistory` trong cùng giao dịch cho: lập phiếu (đối tượng = phiếu, `after_data` có `expense_code`, `amount`, `category_id`, `account_id`), hủy phiếu (BR-M9-29), tạo danh mục, sửa danh mục (`name`, `is_tax_deductible`: trước/sau), ngừng và kích hoạt lại danh mục (`status`: trước/sau). `user_id` = người thao tác, `device_id` = `X-Device-Id` nếu có. Không ghi nhật ký cho lần gửi lại (`200`), lần lỗi, và `PATCH` danh mục không đổi gì. Bảng nhật ký: `audit_logs` (D-12), `function_module` `EXPENSE`/`EXPENSE_CATEGORY`, `action_type` `CREATE`/`VOID`/`UPDATE` (ADR 9.4). SS BR-SEC-05 (288) và DB 893 cần bổ sung (mục 12).

### 8.4. Hủy phiếu
- **BR-M9-23 Quyền hủy.** Chỉ người có `account.manage` (ADMIN). MANAGER, STAFF (kể cả được cấp `cashbook.write`): `403 PERMISSION_DENIED`. Cờ này không cấp được cho người khác. [ĐÃ CHỐT 2026-10-28, DC-1]
- **BR-M9-24 Lý do bắt buộc** (mục 7.2). Thiếu hoặc rỗng sau khi cắt khoảng trắng: `400 VALIDATION_FAILED`, phiếu giữ `ACTIVE`. [ĐÃ CHỐT, DC-1; độ dài đề xuất]
- **BR-M9-25 Chuyển trạng thái một chiều.** `ACTIVE → VOIDED`: đặt `status = VOIDED`, `voided_at` = thời điểm hủy, `voided_by` = người hủy, `void_reason` = lý do. Phiếu đã `VOIDED`: `409 EXPENSE_ALREADY_VOIDED` kèm `details {status, voided_at, voided_by}` (để ứng dụng nhận ra hủy đã thành công, D-05), không thêm dòng sổ cái, không thêm nhật ký. Phiếu `VOIDED` không bao giờ trở lại `ACTIVE`. Hủy không có `id` chống lặp riêng. [ĐÃ CHỐT, DC-1]
- **BR-M9-26 Dòng đối ứng.** Hủy sinh đúng **một dòng mới** (mục 5): cùng `txn_type` với dòng gốc, `signed_amount` đối dấu và cùng độ lớn, `ref_type = EXPENSE_VOID`, `ref_id = expense_id`, `occurred_at` = thời điểm hủy (lấy sau khi khóa tài khoản). Dòng gốc giữ nguyên mọi cột (`txn_id`, `signed_amount`, `balance_after`, `occurred_at`). Không sửa, không xóa dòng cũ (I-13). [ĐÃ CHỐT, DC-1; ADR D-02]
- **BR-M9-27 Hủy phiếu thu khác là chi ra.** Hủy phiếu `OTHER_INCOME` làm tài khoản giảm `amount`: áp BR-CASH-01. `current_balance − amount < 0` và `allow_negative = false`: `422 ACCOUNT_BALANCE_INSUFFICIENT` (`details.required = amount`, không số dư), phiếu giữ `ACTIVE`, không có dòng sổ cái. Số dư đúng bằng `amount`: hủy được, số dư về 0. Hủy phiếu chi: luôn cộng lại, không kiểm số dư. [ĐÃ CHỐT, DC-3]
- **BR-M9-28 Hủy khi tài khoản không hoạt động [ĐÃ CHỐT 2026-10-28, DC-10].** Tài khoản `CLOSED`: `422 ACCOUNT_CLOSED` (BR-CASH-05: đã đóng không nhận chứng từ mới), phiếu giữ `ACTIVE`. Tài khoản `INACTIVE`: cho phép hủy.
- **BR-M9-29 Nhật ký hủy.** Hủy ghi `OperationHistory` trong cùng giao dịch: `user_id` = người hủy; `object_type` = phiếu (`Expense`); `object_id` = `expense_id`; `before_data` = `{status: ACTIVE}`; `after_data` = `{status: VOIDED, voided_by, voided_at}`; `change_content` = lý do; `device_id` = `X-Device-Id` nếu có. Tên: `function_module = EXPENSE`, `action_type = VOID` (ADR 9.4). Nguồn: SS BR-SEC-05 (cần bổ sung "hủy phiếu thu chi", mục 12); [ĐÃ CHỐT, DC-1].
- **BR-M9-30 Không giới hạn thời gian hủy [ĐÃ CHỐT 2026-10-28, DC-11].** DC-1 không đặt hạn. M11 chưa làm, chưa có cơ chế chốt kỳ nên M9 cho hủy phiếu thuộc mọi kỳ. Ghi nhớ chuyển giao M11: xử lý hủy phiếu thuộc kỳ thuế đã chốt (I-15) (mục 13.2).
- **BR-M9-31 Tác động số liệu.** Phiếu `VOIDED` vẫn hiện trong danh sách (kèm `status`), vẫn có đủ hai dòng sổ cái trong báo cáo sổ quỹ; không còn tính là chi phí ở báo cáo đọc bảng `Expense` (RM M11-R4 "chưa hủy").
- **BR-M9-32 Phiếu cũ chưa có dòng sổ cái [ĐÃ CHỐT 2026-10-28, DC-13; migration: Architect].** M9 là module mới: phiếu trong bảng `expenses` hiện có coi như không có dữ liệu thật. Architect kiểm bảng và quyết cách xử lý migration (ADR). Phòng vệ cho mọi dữ liệu còn sót: hủy chỉ khi tìm thấy đúng một dòng gốc (`ref_type = EXPENSE`, `ref_id = expense_id`); không có thì `409 STATE_CONFLICT`, không sinh dòng đối ứng (tránh cộng tiền vào quỹ không từng bị trừ).

### 8.5. Danh sách và báo cáo
- **BR-M9-33 Danh sách phiếu.** `GET /expenses`: lọc `from`/`to` theo `expense_time` (ngày lịch VN, bao gồm hai đầu, nửa mở [00:00 `from`, 00:00 ngày `to`+1)), `category_id`, `account_id`, `type`, `status` (`ACTIVE`|`VOIDED`); sắp xếp `expense_time` giảm dần rồi `id` giảm dần, phân trang keyset; trả cả phiếu `ACTIVE` và `VOIDED` nếu không lọc `status`, mỗi phiếu có `status`, `type`, `is_tax_deductible` (cờ lúc lập) và `category.is_tax_deductible` (cờ hiện hành); phần tử danh sách không có `description` và `ledger_entries` (có ở chi tiết). **Thẻ tổng `summary` (ADR D-15):** `{total_expense, total_other_income, count}` tính trên cùng bộ lọc, **chỉ phiếu `ACTIVE`**, không phụ thuộc `limit`/`cursor` (giống hệt mọi trang), `total_expense` = Σ `amount` phiếu có danh mục `EXPENSE`, `total_other_income` = Σ phiếu có danh mục `OTHER_INCOME`; lọc `status=VOIDED` thì `summary` bằng 0; trả cho mọi người có `cashbook.write`. `total` = số phiếu khớp bộ lọc (gồm `VOIDED` nếu không lọc loại). Ứng dụng hiển thị nguyên `summary`, không tự cộng các trang đã tải.
- **BR-M9-34 Quyền và phạm vi báo cáo.** Cần `cashbook.write` **và** `can_view_balances` (BR-M9-04; DC-5). ADMIN và MANAGER xem mọi tài khoản của cửa hàng, chỉ xem. STAFF (kể cả được cấp `cashbook.write`) không truy cập: máy chủ trả `403 PERMISSION_DENIED` thật (dependency ở router, không chỉ ẩn ở giao diện), thân lỗi không có số liệu. MANAGER bị thu hồi `cashbook.write` cũng bị `403`. `account_id` có: một tài khoản (kể cả `INACTIVE`, `CLOSED`); không có: mọi tài khoản. [ĐÃ CHỐT, DC-4]
- **BR-M9-35 Tham số và ranh giới ngày VN.** `from`, `to` bắt buộc, `YYYY-MM-DD`, `from ≤ to`, ngày lịch hợp lệ, `to − from + 1 ≤ 366` ngày (vượt: `400 REPORT_RANGE_TOO_LARGE`, `details.max_days = 366`); `account_id` khác cửa hàng: `404 NOT_FOUND`. Khoảng thời gian là nửa mở theo UTC: `[from 00:00:00 giờ VN, (to + 1 ngày) 00:00:00 giờ VN)`, tức `[from − 7 giờ, to + 1 ngày − 7 giờ)` UTC. Dòng ở đúng 00:00:00.000 VN thuộc ngày mới. Không cắt theo UTC (D3).
- **BR-M9-36 Công thức.** `opening_balance` = tổng `signed_amount` của các dòng (mọi `txn_type`, gồm `OPENING`) có `occurred_at <` đầu ngày `from` (VN); không cộng thêm `Account.opening_balance` (tránh cộng hai lần, I-05, mục 12 M-01); không có dòng nào thì bằng 0. `total_in` = Σ `signed_amount` các dòng > 0 trong kỳ; `total_out` = Σ |`signed_amount`| các dòng < 0 trong kỳ; `closing_balance = opening_balance + total_in − total_out`. Nguồn: RM M9-R5; DB 863.
- **BR-M9-37 Dòng nào được tính.** Mọi dòng sổ cái của phạm vi, không chỉ dòng M9: bán hàng, nhập kho, trả nợ, trả hàng, chuyển quỹ, điều chỉnh, `OPENING`, phiếu thu chi, phiếu hủy và dòng đối ứng. Phiếu chi bị hủy: dòng gốc tính vào `total_out`, dòng đối ứng tính vào `total_in` (cả hai thấy trong danh sách dòng). Tài khoản tạo trong kỳ: dòng `OPENING` tính vào `total_in` của kỳ (tồn đầu kỳ bằng 0). Báo cáo trả thêm bảng tách theo `txn_type` (`breakdown`) để màn hình phân biệt. Báo cáo tính mọi dòng sổ cái, kể cả dòng hủy và đối ứng (đã chốt, DC-17). Với "tất cả tài khoản", chuyển quỹ gộp hay loại: gộp cả hai chân vào `total_in` và `total_out`, kèm `breakdown` để màn hình tách "chuyển nội bộ" (ADR D-04).
- **BR-M9-38 Dòng sổ và phân trang.** `items` sắp tăng dần theo (`occurred_at`, `id`), keyset (ADR D-11); `limit` 1 đến 200, mặc định 50; trả `next_cursor` (null ở trang cuối), `total`, `as_of` (thời điểm máy chủ tính, trang đầu gán `now()`, nằm trong cursor; trang sau dùng lại, nên dòng ghi sau `as_of` không chèn vào giữa). `opening_balance`, `total_in`, `total_out`, `closing_balance`, `breakdown`, `total`, `as_of` giống hệt nhau ở mọi trang; `breakdown` là danh sách `{txn_type, total_in, total_out, count}` và tổng các phần tử bằng `total_in`/`total_out`. Mỗi dòng có `account_id`, `account_name`, `txn_type`, `signed_amount`, `balance_after` (số dư của tài khoản của dòng đó, không phải số dư gộp), `ref_type`, `ref_id`, `note`, `created_by`, `occurred_at`; dòng có `ref_type` `EXPENSE`/`EXPENSE_VOID` có thêm `expense_code` (các dòng khác `null`). Ba số tổng và trang dòng tính trong một giao dịch đọc (cùng ảnh chụp).
- **BR-M9-39 Khớp sổ cái.** Với một tài khoản và kỳ có `to` ≥ ngày VN hôm nay: `closing_balance = Account.current_balance`. Với "tất cả tài khoản": `closing_balance` = Σ `current_balance` mọi tài khoản của cửa hàng (gồm `INACTIVE`, `CLOSED`). Nguồn: RM 1012; I-05.
- **BR-M9-40 Ngày của dòng sổ khi phiếu lùi ngày [ĐÃ CHỐT 2026-10-28, DC-6, Q-01].** `occurred_at` của dòng sổ cái = thời điểm ghi sổ (máy chủ), không phải `expense_time`; `expense_time` chỉ là ngày nghiệp vụ trên phiếu và là căn cứ lọc `GET /expenses`. Lý do: (a) `balance_after` phải nhất quán theo thứ tự thời gian (I-05, DB 863); (b) số liệu kỳ cũ không đổi sau khi lập phiếu; (c) phân trang theo `occurred_at` tăng dần không chèn vào trang đã đọc; (d) khớp M3 (`occurred_at = posted_at`). Hệ quả cần chủ dự án biết: phiếu chi ghi ngày 28/10 với `expense_time` 10/10 xuất hiện trong sổ quỹ tháng 10 ngày 28, không phải ngày 10.

### 8.6. Giao diện
- **BR-M9-41 Đường vào và hiển thị theo quyền [ADR 11.3, theo designer].** **Không thêm tab** vào thanh điều hướng dưới. Menu "Thêm" có nhóm "Thu chi & Sổ quỹ" hiện khi `permissions` của `GET /auth/me` có `cashbook.write`, gồm: nút nhanh "Chi", nút nhanh "Thu", "Phiếu thu chi", "Danh mục thu chi", và "Báo cáo sổ quỹ" (chỉ khi có `cashbook.write` **và** `can_view_balances`). Mọi màn đạt trong tối đa 2 lần chạm từ màn hình chính (Thêm → mục); chi tiết phiếu mở từ danh sách (3 chạm). Hàng "Tài khoản & Sổ quỹ" của M1 chỉ hiện khi `can_view_balances` (không còn hiện theo `cashbook.write`). Nút "Hủy phiếu" chỉ hiện khi có `account.manage`. Danh sách tài khoản trong form lấy từ `GET /cashbook/account-options`, không hiện số dư với mọi vai trò (khớp M8 UI-RET-04). Mở thẳng màn bị ẩn (liên kết sâu): máy chủ trả `403`, màn hiện "Bạn không có quyền". Máy chủ luôn kiểm lại (RM 4.6). Bẫy M8-UI-OBS-01: có màn, thiếu đường vào.
- **BR-M9-43 Quyền quản lý danh mục [ĐÃ CHỐT 2026-10-29, DC-20].** `can_manage_expense_categories(user)` = ADMIN, hoặc vai trò MANAGER có `cashbook.write`; `GET /auth/me` trả `data.can_manage_expense_categories`. `POST /expense-categories`, `PATCH /expense-categories/{id}` cần `cashbook.write` **và** `can_manage_expense_categories`; người khác `403 PERMISSION_DENIED`, không ghi gì. `GET /expense-categories` chỉ cần `cashbook.write` (STAFF được cấp xem và chọn khi lập phiếu). Ứng dụng chỉ hiện nút "Thêm/Sửa/Ngừng danh mục" khi `can_manage_expense_categories = true`.
- **BR-M9-44 An toàn ghi của M1 đi kèm [ĐÃ CHỐT 2026-10-29, DC-21, DC-22].** (a) `POST /accounts/transfer` chống ghi lặp theo `id`: gửi lại cùng `id` và cùng nội dung trả kết quả cũ (không ghi lại), cùng `id` khác nội dung `409 DUPLICATE_REQUEST`, nhiều lượt song song cùng `id` chỉ ghi đúng một lần (sổ cái 2 dòng `TRANSFER_OUT`, `TRANSFER_IN`); không `500`. (b) `amount` của chuyển quỹ là số nguyên strict `1..MAX_MONEY_VND`; `opening_balance` và số dư điều chỉnh của tài khoản là số nguyên strict, cận trên `MAX_MONEY_VND`; vi phạm `400 VALIDATION_FAILED`, không `500`. (c) Trường chữ (tên danh mục, `recipient_name`, `description`, `reason`, tên tài khoản, `note`...) từ chối ký tự điều khiển và ký tự bidi: `400 VALIDATION_FAILED`, không `500`. (d) Mọi endpoint ghi của `accounts` (`POST /accounts`, `PATCH`, `close`, `adjust`, `transfer`) trả `403 SUBSCRIPTION_READ_ONLY` khi hết gói (kiểm được khi bật `ENFORCE_SUBSCRIPTION_READ_ONLY`); endpoint đọc vẫn `200` (theo quyền).
- **BR-M9-45 Danh sách tài khoản không số dư ở M3 và M8 [ĐÃ CHỐT 2026-10-29, DC-23].** `GET /import-receipts/payment-accounts` (cờ `import.create`) và `GET /returns/refund-accounts` (cờ `return.create`) trả mỗi tài khoản `ACTIVE` của cửa hàng với `id`, `name`, `account_type`, `bank_name`, `is_default`, `status`; không có `current_balance`, `opening_balance`, `allow_negative`, số tài khoản. Thiếu cờ `403 PERMISSION_DENIED`; chỉ dữ liệu cửa hàng của token (không tham số id, nên không lộ cửa hàng khác). Form nhập hàng (M3) và hoàn tiền (M8) dùng các endpoint này thay cho `GET /accounts`.
- **BR-M9-46 Độ bền và khả năng đọc của form [ĐÃ CHỐT 2026-10-29, DC-24].** Trạng thái form lập phiếu (số tiền, danh mục, tài khoản, thời điểm, người nhận, ghi chú, `id`) được giữ khi tiến trình ứng dụng bị hệ điều hành thu hồi và khôi phục khi mở lại; không còn giữ sau khi lập thành công hoặc người dùng hủy form. Sau lỗi mạng không rõ kết quả, mọi cách thử lại (nút "Thử lại", chọn lại danh mục/tài khoản rồi lưu) dùng cùng `id` và kiểm `GET /expenses/{id}` trước khi cho đổi nội dung (BR-M9-42), nên không tạo hai phiếu. Màu chữ số tiền (chi, thu, tổng) có tỷ lệ tương phản với nền ≥ 4,5:1 ở giao diện sáng và tối.
- **BR-M9-42 Máy khách giữ `id` và gửi lại.** Ứng dụng sinh `id` một lần khi mở form lập phiếu và giữ qua các lần bấm "Lưu" và gửi lại. Nút "Lưu" bị vô hiệu từ khi gửi đến khi có phản hồi. Khi kết quả không xác định (hết thời gian chờ, mất mạng sau khi gửi): ứng dụng gửi lại **nguyên payload và `id`**; trước khi cho sửa nội dung và sinh `id` mới, ứng dụng gọi `GET /expenses/{id}`: `404` thì chưa tạo, an toàn dùng `id` mới; `200` thì phiếu đã tạo, hiển thị kết quả. Khi hủy phiếu gặp `409 EXPENSE_ALREADY_VOIDED` sau một lần gửi chưa rõ kết quả: tải lại chi tiết; nếu `status = VOIDED` và `voided_by` là mình thì hiển thị là hủy thành công.

---

## 9. Mã lỗi M9

| Mã | HTTP | Khi nào | Ghi chú |
|---|:---:|---|---|
| `VALIDATION_FAILED` | 400 | kiểu, định dạng, độ dài sai; `reason` rỗng; `type` gửi ở PATCH; `from > to`; `expense_time` thiếu múi giờ | `details.fields` |
| `EXPENSE_AMOUNT_INVALID` | 400 | `amount` nguyên nhưng `≤ 0` hoặc `> 10^13` | RM 994; kèm `details.min_amount = 1`, `details.max_amount = 10000000000000` |
| `REPORT_RANGE_TOO_LARGE` | 400 | kỳ báo cáo > 366 ngày | mã M11 dùng lại; `details.max_days = 366` |
| `EXPENSE_TIME_OUT_OF_RANGE` | 422 | `expense_time` ở tương lai hoặc quá 30 ngày | **mã mới** (tiền lệ M3 `IMPORT_TIME_INVALID`); kèm `details.expense_time` |
| `EXPENSE_CATEGORY_INACTIVE` | 422 | danh mục `INACTIVE` khi lập phiếu | RM 994 |
| `EXPENSE_ALREADY_VOIDED` | 409 | hủy phiếu đã `VOIDED` | RM 994; `details {status, voided_at, voided_by}` |
| (không có `error.code` riêng) | 405 | gọi phương thức không có route: `DELETE /expense-categories/{id}`, `PATCH/PUT/DELETE /expenses/{id}` | AC chỉ kiểm HTTP 405 (bộ xử lý chung đặt `error.code = NOT_FOUND`, ADR 6.1) |
| `ACCOUNT_BALANCE_INSUFFICIENT` | 422 | chi, hoặc hủy phiếu thu, vượt số dư | RM 994; `details.required` duy nhất |
| `ACCOUNT_CLOSED` | 422 | tài khoản `INACTIVE`/`CLOSED` khi lập phiếu; `CLOSED` khi hủy | mã M1 (RM 355), không có trong bảng M9 của RM 994 |
| `EXPENSE_CATEGORY_NAME_ALREADY_USED` | 409 | trùng tên danh mục | **mã mới** (ADR D-03; M2 có `CATEGORY_NAME_ALREADY_USED` cho danh mục sản phẩm, tránh dùng chung gây nhầm) |
| `DUPLICATE_REQUEST` | 409 | cùng `id` khác nội dung, hoặc `id` thuộc cửa hàng khác | RM 5 |
| `STATE_CONFLICT` | 409 | hủy phiếu không có dòng gốc | phòng vệ (BR-M9-32; Q-13 migration: Architect) |
| `NOT_FOUND` | 404 | id không có hoặc thuộc cửa hàng khác | RM 5 |
| `PERMISSION_DENIED` | 403 | thiếu `cashbook.write`, hoặc thiếu `account.manage` khi hủy | RM 5 |
| `SUBSCRIPTION_READ_ONLY` | 403 | ghi khi thuê bao hết hạn | RM 4.3 |
| `AUTH_TOKEN_INVALID` / `AUTH_TOKEN_EXPIRED` / `AUTH_TOKEN_REVOKED` / `AUTH_MUST_CHANGE_PASSWORD` | 401/401/401/403 | xác thực | RM 5 |
| `INTERNAL_ERROR` | 500 | lỗi không lường trước | Không được xảy ra với bất kỳ giá trị biên nào trong mục 10 |

---

## 10. Ca sử dụng, luồng và tiêu chí chấp nhận

Quy ước dữ liệu mẫu cho AC (cửa hàng S1, giờ VN):
- Người dùng: `A` (ADMIN), `M` (MANAGER, có `cashbook.write` mặc định), `T` (STAFF, không cờ), `T2` (STAFF được cấp `cashbook.write`).
- Tài khoản: `CASH` (loại `CASH`, số dư 5.000.000 từ một dòng `OPENING`, `allow_negative = false`); `BANK` (loại `BANK`, 2.000.000); `EWAL` (loại `E_WALLET`, 0); `BNEG` (loại `BANK`, 100.000, `allow_negative = true`).
- Danh mục: `C-DIEN` "Tiền điện" (`EXPENSE`, `is_tax_deductible = true`), `C-LUONG` "Lương" (`EXPENSE`), `C-THANHLY` "Thanh lý đồ cũ" (`OTHER_INCOME`).
- "Hôm nay" N = ngày VN lúc máy chủ nhận request; các ví dụ ngày dùng N = 28/10/2026. Dòng sổ cái có `occurred_at` ở quá khứ chỉ tạo được bằng dữ liệu nạp thẳng cơ sở dữ liệu (API luôn ghi `occurred_at` = giờ ghi).
- Mỗi AC kiểm bằng phản hồi API (HTTP, `error.code`, `data`) và/hoặc truy vấn `accounts`, `account_transactions`, `expenses`, `operation_history` (hoặc bảng nhật ký tương đương trong mã).

### UC-M9-01 Quản lý danh mục thu chi
- **Actor chính / phụ:** ADMIN, MANAGER (tạo, sửa, ngừng, xem); STAFF được cấp `cashbook.write` (chỉ xem, DC-20) / máy chủ.
- **Cờ quyền cần:** xem: `cashbook.write`; tạo/sửa/ngừng: `cashbook.write` và `can_manage_expense_categories` (BR-M9-43).
- **Gói / tính năng cần (mục 3.4):** không có tính năng riêng; ghi bị chặn khi `EXPIRED`.
- **Tiền điều kiện:** đã đăng nhập, không `mustChangePassword`, thuê bao cho phép ghi (với tạo/sửa).
- **Hậu điều kiện:** danh mục được tạo/sửa; phiếu đã có không đổi; không có sổ cái.
- **Luồng chính:**
  1. Actor mở "Danh mục thu chi"; app gọi `GET /expense-categories` (tùy chọn lọc `type`, `status`).
  2. Actor bấm "Thêm danh mục", nhập `name`, chọn `type`, bật/tắt `is_tax_deductible`.
  3. App gửi `POST /expense-categories`; máy chủ chuẩn hóa tên, kiểm trùng, lưu `status = ACTIVE`.
  4. App hiển thị danh mục mới ở đầu danh sách.
- **Luồng thay thế:** A1 (bước 1) danh sách rỗng: người có `can_manage_expense_categories` thấy nút "Thêm danh mục"; STAFF được cấp thấy gợi ý nhờ quản lý, không có nút. A5 STAFF được cấp mở danh sách: chỉ xem, không có nút Thêm/Sửa/Ngừng. A2 (bước 2) sửa tên hoặc cờ: `PATCH` với `name?`, `is_tax_deductible?`. A3 (bước 2) ngừng dùng: `PATCH status = INACTIVE`; kích hoạt lại: `status = ACTIVE`. A4 (bước 3) bấm "Lưu" hai lần: lần hai trả `409 EXPENSE_CATEGORY_NAME_ALREADY_USED` (POST danh mục không có `id` chống lặp trong RM 986); app coi là đã lưu và làm mới danh sách.
- **Luồng ngoại lệ:** E1 tên rỗng/quá dài/`type` sai (`VALIDATION_FAILED`). E2 trùng tên (`EXPENSE_CATEGORY_NAME_ALREADY_USED`). E3 gửi `type` ở PATCH (`VALIDATION_FAILED`). E4 thiếu cờ (`PERMISSION_DENIED`). E5 thuê bao hết hạn (`SUBSCRIPTION_READ_ONLY`). E6 danh mục khác cửa hàng (`NOT_FOUND`). E7 gọi `DELETE` (không có route, `405`).
- **Quy tắc nghiệp vụ:** BR-M9-01, 02, 03, 05, 06, 07, 08, 09, 22.
- **Biên và số liệu:** `name` 0, 1, 255, 256 ký tự; chỉ khoảng trắng; "Tiền điện" / " tiền điện " / "TIỀN ĐIỆN" / dạng Unicode tổ hợp và dựng sẵn của "Tiền điện" (trùng); "Dien" (khác).
- **Tiêu chí chấp nhận:**
  - **AC-M9-01** Given cửa hàng S1 mới chưa có danh mục, When `A` gọi `GET /expense-categories`, Then `200`, `items = []`, không có lỗi. [BR-M9-01, 09]
  - **AC-M9-02** Given S1 chưa có "Tiền điện", When `M` gọi `POST /expense-categories` `{name: "Tiền điện", type: "EXPENSE", is_tax_deductible: true}`, Then `201`, `data.status = "ACTIVE"`, `data.type = "EXPENSE"`, `GET /expense-categories` trả đúng 1 danh mục này. [BR-M9-05]
  - **AC-M9-03** Given đã có "Tiền điện" (`EXPENSE`), When tạo `EXPENSE` tên " tiền điện " hoặc "TIỀN ĐIỆN" hoặc dạng Unicode khác của cùng chữ, Then `409 EXPENSE_CATEGORY_NAME_ALREADY_USED` ở cả ba trường hợp, số danh mục vẫn là 1. [BR-M9-06] [ADR D-03]
  - **AC-M9-04** Given đã có "Tiền điện", When tạo "Tien dien" (không dấu), Then `201` (khác tên); When tạo "Tiền điện" với `type = OTHER_INCOME`, Then `201` (khác `type`, không trùng). [BR-M9-06] [ADR D-03]
  - **AC-M9-05** Given S1, When tạo `name` rỗng, hoặc `"   "`, hoặc 256 ký tự, Then `400 VALIDATION_FAILED` với `details.fields` chứa `name`; khi `name` đúng 255 ký tự Then `201`. [BR-M9-05]
  - **AC-M9-06** Given S1, When tạo với `type = "INCOME"`, hoặc thiếu `is_tax_deductible`, Then `400 VALIDATION_FAILED`, số danh mục không đổi. [BR-M9-05]
  - **AC-M9-07** Given danh mục `C-DIEN` có 3 phiếu, When `M` gọi `PATCH` `{name: "Điện nước", is_tax_deductible: false}`, Then `200`, tên và cờ mới, 3 phiếu cũ vẫn tham chiếu đúng `category_id`. When `PATCH` kèm `type: "OTHER_INCOME"`, Then `400 VALIDATION_FAILED` và `type` vẫn `EXPENSE`. [BR-M9-05, 08]
  - **AC-M9-08** Given `C-DIEN` có phiếu cũ, When `A` `PATCH status = "INACTIVE"` rồi `POST /expenses` với `C-DIEN`, Then `422 EXPENSE_CATEGORY_INACTIVE`, không có phiếu, không có dòng sổ cái mới, số dư không đổi; `GET /expenses` vẫn liệt kê phiếu cũ; `GET /expense-categories?status=ACTIVE` không có `C-DIEN`, `?status=INACTIVE` có. [BR-M9-07]
  - **AC-M9-09** Given `C-DIEN` đang `INACTIVE`, When `PATCH status = "ACTIVE"` rồi lập phiếu chi 100.000 với `C-DIEN`, Then `201`. [BR-M9-07]
  - **AC-M9-10** Given `C-DIEN` có phiếu, When `A` gọi `DELETE /expense-categories/{id}`, Then `405` (không có route xóa), `C-DIEN` vẫn có trong danh sách. [BR-M9-07]
  - **AC-M9-11** Given `T` (STAFF, không cờ), When gọi `GET /expense-categories` và `POST /expense-categories`, Then cả hai `403 PERMISSION_DENIED`, không có danh mục mới. [BR-M9-01]
  - **AC-M9-139** (STAFF được cấp chỉ xem danh mục, DC-20) Given `T2` (STAFF được cấp `cashbook.write`) và S1 có `C-DIEN`, When `T2` gọi `GET /expense-categories`, Then `200` và thấy `C-DIEN`; When `T2` gọi `POST /expense-categories` hợp lệ, và `PATCH /expense-categories/{C-DIEN}` `{status: "INACTIVE"}`, Then cả hai `403 PERMISSION_DENIED`, số danh mục và trạng thái `C-DIEN` không đổi, không có bản ghi nhật ký; When `T2` lập phiếu chi với `C-DIEN`, Then `201`. Given `M` (MANAGER có `cashbook.write`) và `A`, `POST` và `PATCH` Then `201`/`200`; Given `M2` (MANAGER bị thu hồi `cashbook.write`), Then `403`. [BR-M9-43]
  - **AC-M9-12** Given danh mục `X` thuộc cửa hàng S2, When `A` của S1 gọi `PATCH /expense-categories/{X}`, Then `404 NOT_FOUND` (giống hệt khi id không tồn tại), `X` không đổi. [BR-M9-02]
  - **AC-M9-13** Given chưa có "Tiền thuê", When 10 request `POST` cùng tên "Tiền thuê" chạy song song (lặp 30 lần với tên khác nhau mỗi lần), Then mỗi lần đúng 1 phản hồi `201` và 9 phản hồi `409 EXPENSE_CATEGORY_NAME_ALREADY_USED`, không có `5xx`, danh sách có đúng 1 danh mục cho mỗi tên. [BR-M9-06] [ADR D-03]
  - **AC-M9-14** Given thuê bao `EXPIRED` (cờ `ENFORCE_SUBSCRIPTION_READ_ONLY` bật), When `A` gọi `POST` và `PATCH` danh mục, Then `403 SUBSCRIPTION_READ_ONLY`, không đổi; `GET /expense-categories` vẫn `200`. [BR-M9-03]
  - **AC-M9-15** Given S1 có 2 danh mục `EXPENSE` và 1 `OTHER_INCOME`, When gọi `GET /expense-categories?type=OTHER_INCOME`, Then `items` chỉ gồm `C-THANHLY`; `?type=XYZ` Then `400 VALIDATION_FAILED`. [BR-M9-05]
- **Dữ liệu liên quan:** `ExpenseCategory` (mọi cột), `OperationHistory` (BR-M9-22).
- **Truy vết:** SS 235 (BR-CASH-07), 297; RM 974 (M9-R1), 985-987; DB 581-589.
  - **AC-M9-111** (nhật ký danh mục, DC-7; người thực hiện là ADMIN hoặc MANAGER) Given `M` tạo danh mục "Tiền nước", rồi `PATCH name = "Tiền nước sinh hoạt"`, rồi `PATCH status = "INACTIVE"`, rồi `PATCH status = "ACTIVE"`, Then có đúng 4 bản ghi `OperationHistory` theo thứ tự đó, mỗi bản ghi có `user_id = M`, đối tượng = danh mục; ba bản ghi sửa có `before_data` và `after_data` chứa giá trị cũ và mới của `name` hoặc `status`. Mỗi `PATCH` bị từ chối (ví dụ `type`, tên rỗng) không sinh bản ghi. [BR-M9-22]
  - **AC-M9-112** (đổi cờ thuế không sửa ngược, DC-8, ADR D-14) Given `C-DIEN` (`is_tax_deductible = true`) đã có phiếu `P1`, When `A` `PATCH is_tax_deductible = false` rồi lập phiếu `P2` với `C-DIEN`, Then `PATCH` trả `200` và có 1 bản ghi nhật ký `before_data.is_tax_deductible = true`, `after_data.is_tax_deductible = false`; `GET /expenses/{P1}` có `is_tax_deductible = true` và `category.is_tax_deductible = false`; `GET /expenses/{P2}` có `is_tax_deductible = false` và `category.is_tax_deductible = false`; SQL `expenses.is_tax_deductible` của `P1`, `P2` lần lượt `true`, `false`. Biến thể song song: `PATCH` cờ chạy cùng lúc với lập phiếu (lặp 30 lần): mỗi phiếu mang đúng cờ cũ hoặc cờ mới theo thứ tự commit, không `5xx`; I-M9-d đúng. [BR-M9-08]

### UC-M9-02 Lập phiếu chi / phiếu thu khác
- **Actor chính / phụ:** ADMIN, MANAGER, STAFF được cấp `cashbook.write` (DC-5) / máy chủ.
- **Cờ quyền cần:** `cashbook.write`.
- **Gói / tính năng cần:** không có tính năng riêng; bị chặn khi `EXPIRED`.
- **Tiền điều kiện:** đã đăng nhập; có danh mục `ACTIVE` đúng loại; có tài khoản `ACTIVE`; thuê bao cho phép ghi.
- **Hậu điều kiện (thành công):** 1 `Expense` `ACTIVE`; 1 dòng sổ cái; `Account.current_balance` đổi đúng `±amount`; số dư bằng Σ sổ cái (I-05).
- **Hậu điều kiện (lỗi):** không có phiếu, không có dòng sổ cái, số dư và bộ đếm mã phiếu không đổi.
- **Luồng chính:**
  1. Actor bấm "Chi" (hoặc "Thu") ở màn Thu chi; app sinh `id` UUID.
  2. App hiển thị form: danh mục (chỉ `ACTIVE`, đúng loại: "Chi" liệt kê `EXPENSE`, "Thu" liệt kê `OTHER_INCOME`), tài khoản (lấy từ `GET /cashbook/account-options`, chỉ `ACTIVE`, tên và loại, không số dư), số tiền, thời điểm (mặc định "Bây giờ"), người nhận/nộp, ghi chú.
  3. Actor nhập và bấm "Lưu"; app vô hiệu nút và gửi `POST /expenses` kèm `id`.
  4. Máy chủ: kiểm tra theo thứ tự BR-M9-21; khóa tài khoản; cấp `expense_code`; ghi `Expense` và dòng sổ cái; commit.
  5. App nhận `201`: hiển thị mã phiếu và số tiền; đóng form; danh sách có phiếu mới ở đầu.
- **Luồng thay thế:**
  - A1 (bước 1) lập phiếu thu: danh mục `OTHER_INCOME`; sổ cái cộng `+amount`; không kiểm số dư.
  - A2 (bước 2) chọn thời điểm quá khứ trong 30 ngày: app gửi `expense_time` (ISO-8601 kèm múi giờ).
  - A3 (bước 2) chưa có danh mục đúng loại: người có `can_manage_expense_categories` thấy thông báo kèm nút "Tạo danh mục" (UC-M9-01); STAFF được cấp thấy thông báo "Chưa có danh mục. Hãy nhờ quản lý tạo danh mục." không có nút.
  - A4 (bước 5) phản hồi `200` (gửi lại cùng `id`): hiển thị cùng kết quả như `201`, không báo lỗi.
  - A5 (bước 3) tài khoản `allow_negative = true`: cho phép chi vượt số dư.
- **Luồng ngoại lệ:**
  - E1 `amount` sai miền (`400 EXPENSE_AMOUNT_INVALID`); sai kiểu (`400 VALIDATION_FAILED`).
  - E2 `expense_time` sai miền (`422 EXPENSE_TIME_OUT_OF_RANGE`); thiếu múi giờ (`400 VALIDATION_FAILED`).
  - E3 danh mục `INACTIVE` (`422 EXPENSE_CATEGORY_INACTIVE`).
  - E4 tài khoản không hoạt động (`422 ACCOUNT_CLOSED`).
  - E5 không đủ số dư (`422 ACCOUNT_BALANCE_INSUFFICIENT`).
  - E6 id danh mục/tài khoản khác cửa hàng (`404 NOT_FOUND`).
  - E7 thiếu cờ (`403 PERMISSION_DENIED`); thuê bao hết hạn (`403 SUBSCRIPTION_READ_ONLY`).
  - E8 cùng `id` khác nội dung (`409 DUPLICATE_REQUEST`).
  - E9 mất mạng/hết thời gian chờ sau khi bấm (kết quả không xác định): gửi lại cùng `id` (BR-M9-42).
  - E10 token bị thu hồi giữa chừng (`401 AUTH_TOKEN_REVOKED`): app về màn đăng nhập, không có phiếu.
  - E11 lỗi máy chủ `500`: giao dịch hủy bỏ, không còn dòng nào.
- **Quy tắc nghiệp vụ:** BR-M9-01 đến 04, 10 đến 22, 40, 41, 42.
- **Biên và số liệu:**
  - `amount`: 0 (lỗi), 1 (đạt), −1 (lỗi), 10.000.000.000.000 (đạt), 10.000.000.000.001 (lỗi), 9.223.372.036.854.775.807 và 9.223.372.036.854.775.808 (lỗi, không `500`), 1500000.5 và 1500000.0 (lỗi kiểu), "1500000" chuỗi (lỗi kiểu), `true`, `null`, thiếu (lỗi kiểu).
  - Số dư `CASH` = 5.000.000: chi 4.999.999 (đạt, còn 1), 5.000.000 (đạt, còn 0), 5.000.001 (lỗi).
  - `expense_time` (N = 28/10/2026, đang 14:00 VN = 07:00Z): `2026-09-27T17:00:00Z` (đạt, ngày thứ 30), `2026-09-27T16:59:59Z` (lỗi, ngày thứ 31), `now + 60 giây` (lỗi), `now − 60 giây` (đạt), `2026-10-20T10:00:00` không múi giờ (lỗi kiểu).
  - `recipient_name` 255 (đạt) / 256 (lỗi); `description` 1000 (đạt) / 1001 (lỗi).
- **Tiêu chí chấp nhận:**
  - **AC-M9-16** (RM 6.9.10-1) Given `CASH` 5.000.000, When `A` lập phiếu chi `{id: U1, category_id: C-DIEN, account_id: CASH, amount: 1500000}`, Then `201`; `data.status = "ACTIVE"`; `data.expense_code` khớp `^PC\d{6}$`; `CASH.current_balance = 3.500.000`; có đúng 1 dòng sổ cái `ref_type = EXPENSE`, `ref_id = U1`, `txn_type = EXPENSE_OUT`, `signed_amount = -1500000`, `balance_after = 3.500.000` (kiểm bằng SQL); phản hồi `data.is_tax_deductible = true`, `data.ledger_entries` có 1 phần tử `signed_amount = -1500000` và **không có khóa `balance_after`** (D-10); Σ `signed_amount` của `CASH` (gồm `OPENING`) = 3.500.000. [BR-M9-04, 10, 18]
  - **AC-M9-17** Given như AC-M9-16, When `M` (MANAGER) lập cùng loại phiếu 200.000, Then `201`, `created_by` = `M`. [BR-M9-01]
  - **AC-M9-18** (RM 6.9.10-3, phần M9) Given `CASH` 5.000.000, When `A` lập phiếu `C-THANHLY` 300.000, Then `201`; `CASH.current_balance = 5.300.000`; `data.expense_code` khớp `^PT\d{6}$`; dòng sổ cái `txn_type = INCOME_IN`, `signed_amount = +300000`; không tạo `Invoice`, `Payment` nào. Phần "không cộng vào doanh thu bán hàng ở M11" chưa kiểm được đến khi có M11 (BLOCKED). [BR-M9-10]
  - **AC-M9-19** Given `CASH` 5.000.000, When chi 5.000.000, Then `201` và `CASH.current_balance = 0`. [BR-M9-13]
  - **AC-M9-20** (RM 6.9.10-2) Given `CASH` 5.000.000 và bộ đếm mã phiếu cho phiếu kế tiếp là `PC000003`, When `A` chi 5.000.001, Then `422 ACCOUNT_BALANCE_INSUFFICIENT`; `error.details` chỉ có khóa `required` bằng `5000001`; toàn bộ phản hồi (thân, `message`, `details`) không chứa số `5000000` hay khóa `balance`/`current_balance`/`shortfall`/`available`; không có phiếu và dòng sổ cái mới; `CASH.current_balance = 5.000.000`; phiếu thành công kế tiếp mang mã `PC000003`. [BR-M9-13, 14, 16, 18]
  - **AC-M9-21** Given `CASH` 5.000.000, When chi 4.999.999, Then `201`, `current_balance = 1`. [BR-M9-13]
  - **AC-M9-22** Given S1, When `amount` = 0, Then `400 EXPENSE_AMOUNT_INVALID`; When `amount` = −1, Then `400 EXPENSE_AMOUNT_INVALID`; When `amount` = 1 (phiếu thu 1 đồng), Then `201`. Sau cả ba, chỉ có 1 phiếu mới. [BR-M9-11]
  - **AC-M9-23** Given `BNEG` đủ số dư cho phiếu thu, When lập phiếu thu `amount = 10000000000000`, Then `201`; When `amount = 10000000000001`, `9223372036854775807`, `9223372036854775808`, Then cả ba `400 EXPENSE_AMOUNT_INVALID` kèm `details.min_amount = 1`, `details.max_amount = 10000000000000`, không có `5xx`, không có phiếu mới. [BR-M9-11]
  - **AC-M9-24** Given S1, When `amount` là `"1500000"` (chuỗi), `1500000.5`, `1500000.0`, `true`, `null`, hoặc thiếu trường, Then `400 VALIDATION_FAILED` ở cả sáu trường hợp; When thân có trường lạ (ví dụ `balance`), Then `400 VALIDATION_FAILED`; không có phiếu. [BR-M9-11]
  - **AC-M9-25** Given `BNEG` 100.000 (`allow_negative = true`), When chi 150.000, Then `201`, `current_balance = -50.000`, dòng sổ cái `balance_after = -50000`. [BR-M9-13]
  - **AC-M9-26** Given tài khoản `X` `INACTIVE` và tài khoản `Y` `CLOSED`, When lập phiếu chi với `X`, rồi với `Y`, Then cả hai `422 ACCOUNT_CLOSED`, không có phiếu, không có dòng sổ cái. [BR-M9-12]
  - **AC-M9-27** Given tài khoản `Z` và danh mục `K` thuộc cửa hàng S2, When `A` của S1 lập phiếu với `account_id = Z`, rồi với `category_id = K`, Then cả hai `404 NOT_FOUND`, không có phiếu, số dư `Z` không đổi. [BR-M9-02]
  - **AC-M9-28** Given `BANK` 2.000.000 và `EWAL` 300.000, When chi 500.000 từ `BANK` và chi 100.000 từ `EWAL`, Then cả hai `201`; số dư `BANK = 1.500.000`, `EWAL = 200.000`. [BR-M9-12]
  - **AC-M9-29** Given không gửi `expense_time`, When lập phiếu ở thời điểm T (giờ máy chủ), Then `data.expense_time` nằm trong khoảng T ± 5 giây. [BR-M9-15]
  - **AC-M9-30** Given ngày VN hôm nay N = 28/10/2026, When gửi `expense_time = "2026-09-27T17:00:00Z"`, Then `201` (ngày thứ 30); When gửi `"2026-09-27T16:59:59Z"`, Then `422 EXPENSE_TIME_OUT_OF_RANGE` (ngày thứ 31), không có phiếu và dòng sổ cái. [BR-M9-15] [ĐÃ CHỐT 2026-10-28, Q-02]
  - **AC-M9-31** Given thời điểm máy chủ T, When gửi `expense_time = T + 60 giây`, Then `422 EXPENSE_TIME_OUT_OF_RANGE`; When gửi `T − 60 giây`, Then `201`. [BR-M9-15]
  - **AC-M9-32** Given S1, When gửi `expense_time = "2026-10-20T10:00:00"` (không múi giờ), Then `400 VALIDATION_FAILED`; When gửi `"2026-10-20T10:00:00+07:00"`, Then `201` và `expense_time` lưu bằng `2026-10-20T03:00:00Z`. [BR-M9-15]
  - **AC-M9-33** Given S1, When `recipient_name` 255 ký tự và `description` 1000 ký tự, Then `201`; When `recipient_name` 256 hoặc `description` 1001 ký tự, Then `400 VALIDATION_FAILED`; When `recipient_name = "   "`, Then `201` và `recipient_name` lưu là `null`. [BR-M9-11, mục 7.1]
  - **AC-M9-34** Given `U1` đã lập thành công (AC-M9-16), When gửi lại cùng `id = U1` và cùng nội dung, Then `200`, cùng `expense_code`, `CASH.current_balance` vẫn 3.500.000, số dòng sổ cái có `ref_id = U1` vẫn là 1. [BR-M9-20]
  - **AC-M9-35** Given `U1` đã lập với `amount = 1500000`, When gửi cùng `id = U1` nhưng `amount = 1600000`, Then `409 DUPLICATE_REQUEST`; phiếu `U1` giữ `amount = 1500000`; số dư không đổi. [BR-M9-20]
  - **AC-M9-36** Given `U1` thuộc S1, When `A2` của cửa hàng S2 gửi `POST /expenses` với `id = U1`, Then `409 DUPLICATE_REQUEST`, phản hồi không chứa mã phiếu, số tiền hay tên danh mục của S1; S2 không có phiếu mới. [BR-M9-20]
  - **AC-M9-37** Given `U1` đã lập, sau đó `C-DIEN` bị `INACTIVE`, và `CASH` đã đóng, và (đã qua hơn 30 ngày với `expense_time` tường minh), When gửi lại đúng payload `U1`, Then `200` kèm phiếu cũ (không `EXPENSE_CATEGORY_INACTIVE`, `ACCOUNT_CLOSED`, `EXPENSE_TIME_OUT_OF_RANGE`). Nếu cùng lúc thuê bao đã `EXPIRED` (cờ cưỡng chế bật), When gửi lại, Then `403 SUBSCRIPTION_READ_ONLY` (gói kiểm trước tra `id`); ứng dụng gọi `GET /expenses/{U1}` nhận `200` để biết phiếu đã tạo. [BR-M9-03, 21] [ADR mục 10]
  - **AC-M9-38** Given `CASH` 5.000.000, When 10 request cùng `id = U9`, cùng nội dung, chi 1.000.000 chạy song song (lặp 30 lần với `id` mới mỗi lần), Then mỗi lần có đúng 1 phản hồi `201` và 9 phản hồi `200`, không có `409`, không có `5xx`; có đúng 1 `Expense` và 1 dòng sổ cái cho `U9`; số dư giảm đúng 1.000.000. [BR-M9-19, 20]
  - **AC-M9-39** (bẫy M8-BUG-01) Given `CASH` 5.000.000, When 2 phiếu chi 3.000.000 (hai `id` khác nhau) chạy song song, lặp 30 lần (nạp lại số dư 5.000.000 mỗi lần), Then mỗi lần đúng 1 `201` và 1 `422 ACCOUNT_BALANCE_INSUFFICIENT`, số dư cuối 2.000.000, Σ sổ cái = số dư, số dư không âm. [BR-M9-13, 19]
  - **AC-M9-40** Given `CASH` 5.000.000, When 10 phiếu chi 400.000 (10 `id` khác nhau) chạy song song, Then cả 10 `201`; số dư 1.000.000; sắp các dòng theo `occurred_at` tăng dần thì mỗi `balance_after` = `balance_after` dòng trước − 400.000 và dòng đầu có `balance_after` = 4.600.000 (10 giá trị khác nhau, không trùng). [BR-M9-19]
  - **AC-M9-41** (bẫy hỗn hợp, giống p1f M8) Given `CASH` 250.000, When 4 thao tác rút 100.000 chạy song song: phiếu chi M9, chuyển quỹ sang `BANK` (M1), hoàn tiền trả hàng (M8), trả nợ nhà cung cấp (M7), lặp 30 lần, Then mỗi lần đúng 2 thao tác thành công và 2 thao tác `422 ACCOUNT_BALANCE_INSUFFICIENT`, số dư cuối 50.000, Σ sổ cái = số dư. Thêm biến thể: 1 phiếu thu 100.000 chạy song song với 1 bán hàng tiền mặt 100.000 trên cùng tài khoản: số dư cuối = số dư đầu + 200.000 = Σ sổ cái. [BR-M9-19]
  - **AC-M9-42** Given một lỗi được chèn vào sau khi ghi `Expense` và trước khi ghi dòng sổ cái (kiểm thử tích hợp có chèn lỗi), When lập phiếu, Then phản hồi `500 INTERNAL_ERROR` hoặc lỗi tương ứng, không có `Expense`, không có dòng sổ cái, `current_balance` và `expense_code` kế tiếp không đổi. [BR-M9-18]
  - **AC-M9-43** Given `T` (STAFF, không cờ), When `POST /expenses`, Then `403 PERMISSION_DENIED`, không có phiếu. Given `M` vừa bị `A` thu hồi `cashbook.write`, When `M` dùng token cũ, Then `401 AUTH_TOKEN_REVOKED`; sau khi đăng nhập lại, `POST /expenses` Then `403 PERMISSION_DENIED`. [BR-M9-01]
  - **AC-M9-44** Given thuê bao `EXPIRED` (cờ cưỡng chế bật), When `A` `POST /expenses`, Then `403 SUBSCRIPTION_READ_ONLY`, không có phiếu. Given thuê bao `GRACE` và `TRIAL`, When `A` `POST /expenses`, Then `201`. [BR-M9-03]
  - **AC-M9-45** Given không có token, When `POST /expenses`, Then `401 AUTH_TOKEN_INVALID`. Given người dùng `mustChangePassword = true`, Then `403 AUTH_MUST_CHANGE_PASSWORD`. [BR-M9-01]
  - **AC-M9-46** Given cửa hàng S1 và S2 mỗi cửa hàng chưa có phiếu, When mỗi bên lập 3 phiếu thành công, Then mã mỗi bên là `PC000001`, `PC000002`, `PC000003` (độc lập theo cửa hàng; bộ đếm `PT` tách riêng, xem AC-M9-114); 2 lần lập lỗi (`422`) xen giữa không làm nhảy số. [BR-M9-16]
  - **AC-M9-47** Given phiếu `E1`, When gọi `PATCH`, `PUT`, `DELETE` `/expenses/{E1}`, Then mỗi lần `405`, `E1` không đổi. [BR-M9-17]
  - **AC-M9-48** Given `C-DIEN` `ACTIVE`, When `PATCH C-DIEN status = INACTIVE` chạy song song với `POST /expenses` dùng `C-DIEN`, lặp 30 lần, Then mỗi lần kết quả là một trong hai: phiếu `201` (nếu lập trước) hoặc `422 EXPENSE_CATEGORY_INACTIVE`; không có `5xx`; nếu có phiếu thì có đúng 1 dòng sổ cái. [BR-M9-19]
  - **AC-M9-49** (mất mạng sau khi máy chủ đã ghi, mức API) Given phiếu `U5` đã ghi nhưng phản hồi không tới máy khách, When máy khách gửi lại đúng payload và `id = U5` ba lần liên tiếp, Then cả ba `200`, tổng số `Expense` có `id = U5` là 1, số dư chỉ đổi một lần. [BR-M9-20, 42]
- **Dữ liệu liên quan:** `Expense`, `ExpenseCategory`, `Account`, `AccountTransaction`, `OperationHistory` (BR-M9-22); bộ đếm mã phiếu `PC` và `PT` (`next_document_code`), xem BR-M9-16.
- **Truy vết:** SS 229 (BR-CASH-01), 235, 290 (BR-SEC-06), 4.7, 4.8; RM 975, 977, 988, 1008-1009, D2, D3; DB 591-608, 196-214, 863 (I-05).
  - **AC-M9-113** (nhật ký lập phiếu, DC-7) Given `M` lập phiếu chi thành công `E1` (xem AC-M9-16), Then có đúng 1 bản ghi `OperationHistory` với `user_id = M`, đối tượng = `E1`, `after_data` chứa `expense_code`, `amount = 1500000`, `category_id`, `account_id`; gửi lại cùng `id` (`200`) không sinh bản ghi thứ hai; lập phiếu bị từ chối (`422`, `400`) không sinh bản ghi; khi giao dịch hủy bỏ thì không còn bản ghi. [BR-M9-22]
  - **AC-M9-114** (mã thu khác, DC-15) Given S1 đã có 2 phiếu chi (`PC000001`, `PC000002`), When `A` lập phiếu thu khác đầu tiên và phiếu thu khác thứ hai rồi một phiếu chi, Then mã lần lượt `PT000001`, `PT000002`, `PC000003`; mã mỗi cửa hàng độc lập. [BR-M9-16]
  - **AC-M9-115** (STAFF được cấp cờ, DC-5) Given `T2` (STAFF được cấp `cashbook.write`), When `POST /expenses` hợp lệ, Then `201`, `created_by = T2`, phản hồi và `ledger_entries` không có khóa `balance_after`, không có số dư tài khoản ở bất kỳ trường nào; When `T2` lập phiếu chi vượt số dư, Then `422 ACCOUNT_BALANCE_INSUFFICIENT` chỉ có `details.required`. [BR-M9-04, 14]
  - **AC-M9-121** (danh sách tài khoản không số dư, ADR D-09) Given `CASH`, `BANK` đang `ACTIVE`, `X` `INACTIVE`, `Q` `CLOSED`, When `A`, `M`, `T2` mỗi người gọi `GET /cashbook/account-options`, Then `200` với `CASH`, `BANK` (mỗi phần tử chỉ có `id`, `name`, `account_type`, `bank_name`, `is_default`, `status`; không có `current_balance`, `opening_balance`, `allow_negative`, `account_number`); When `?include_inactive=true`, Then có thêm `X`, `Q`; Given `T` (không cờ), Then `403 PERMISSION_DENIED`; thuê bao `EXPIRED` vẫn `200`. [BR-M9-04, 41]
- **Câu hỏi mở:** không còn (Q-14, 18, 19 đã quyết ở ADR D-01, D-05, D-06).

### UC-M9-03 Xem danh sách và chi tiết phiếu
- **Actor chính / phụ:** ADMIN, MANAGER, STAFF được cấp `cashbook.write` (DC-5) / máy chủ.
- **Cờ quyền cần:** `cashbook.write`. **Gói:** không có tính năng riêng; đọc được cả khi `EXPIRED`.
- **Tiền điều kiện:** đã đăng nhập. **Hậu điều kiện:** không đổi dữ liệu.
- **Luồng chính:** 1. Actor mở "Thu chi". 2. App gọi `GET /expenses` (mặc định không lọc ngày, 50 phiếu mỗi trang). 3. Actor lọc theo ngày, danh mục, tài khoản, loại; app gửi lại với tham số. 4. Actor cuộn xuống: app gửi `cursor`. 5. Actor chạm một phiếu: app gọi `GET /expenses/{id}`.
- **Luồng thay thế:** A1 (bước 2) chưa có phiếu: trạng thái rỗng kèm nút "Chi" và "Thu". A2 (bước 5) phiếu `VOIDED`: chi tiết hiển thị lý do, người hủy, thời điểm hủy; ADMIN thấy thêm nút "Hủy phiếu" chỉ khi phiếu `ACTIVE`.
- **Luồng ngoại lệ:** E1 tham số sai (`400 VALIDATION_FAILED`). E2 thiếu cờ (`403 PERMISSION_DENIED`). E3 phiếu khác cửa hàng hoặc không có (`404 NOT_FOUND`). E4 mất mạng khi tải: màn hiện lỗi và nút "Thử lại".
- **Quy tắc nghiệp vụ:** BR-M9-01, 02, 03, 04, 31, 33, 38.
- **Biên và số liệu:** `limit` = 0, 1, 50, 200, 201; ranh giới ngày 00:00:00 VN (`2026-10-31T17:00:00Z` = 01/11 00:00 VN); 120 phiếu chia 50/50/20.
- **Tiêu chí chấp nhận:**
  - **AC-M9-50** Given S1 chưa có phiếu, When `A` `GET /expenses`, Then `200`, `items = []`, `next_cursor = null`, `total = 0`. [BR-M9-33]
  - **AC-M9-51** Given phiếu `P1` có `expense_time = 2026-10-31T16:59:59Z` (31/10 23:59:59 VN) và `P2` có `2026-10-31T17:00:00Z` (01/11 00:00:00 VN), When `GET /expenses?from=2026-10-01&to=2026-10-31`, Then `items` có `P1`, không có `P2`; When `?from=2026-11-01&to=2026-11-30`, Then có `P2`, không có `P1`. [BR-M9-33, 35]
  - **AC-M9-52** Given S1 có phiếu chi `C-DIEN` ở `CASH`, phiếu chi `C-LUONG` ở `BANK`, phiếu thu `C-THANHLY` ở `CASH`, When lọc `type=OTHER_INCOME`, Then chỉ phiếu thu; `category_id=C-DIEN` chỉ phiếu điện; `account_id=BANK` chỉ phiếu lương; `type=EXPENSE&account_id=CASH` chỉ phiếu điện; sau khi hủy một phiếu, `status=VOIDED` chỉ phiếu đã hủy, `status=ACTIVE` không có phiếu đó. [BR-M9-33]
  - **AC-M9-53** Given S1, When `from=2026-11-01&to=2026-10-01`, hoặc `type=FOO`, hoặc `limit=0`, hoặc `limit=201`, hoặc `from=01/11/2026`, hoặc `status=FOO`, hoặc `cursor` sai định dạng, Then mỗi lần `400 VALIDATION_FAILED` (`limit` không bị kẹp). When `limit=200` và `limit=1`, Then `200`. [mục 7.4]
  - **AC-M9-54** Given 120 phiếu, When đọc lần lượt `limit=50` đến hết `next_cursor`, Then 3 trang gồm 50, 50, 20 phiếu; `next_cursor = null` ở trang 3; không phiếu nào lặp hoặc thiếu; thứ tự `expense_time` giảm dần, cùng `expense_time` thì `id` giảm dần; `total = 120`. [BR-M9-33]
  - **AC-M9-55** Given phiếu `E1` đã hủy, When `GET /expenses/{E1}`, Then `200`, `status = "VOIDED"`, có `voided_at`, `voided_by`, `void_reason`, và danh sách dòng sổ cái gồm đúng 2 dòng (gốc `ref_type = EXPENSE`, đối ứng `ref_type = EXPENSE_VOID`); `GET /expenses` vẫn liệt kê `E1` với `status = "VOIDED"`. [BR-M9-25, 26, 31]
  - **AC-M9-56** Given phiếu `E2` thuộc S2, When `A` của S1 `GET /expenses/{E2}`, Then `404 NOT_FOUND`; Given `T` (không cờ) `GET /expenses` và `GET /expenses/{E1}`, Then `403 PERMISSION_DENIED`; Given thuê bao `EXPIRED`, When `A` `GET /expenses`, Then `200`. [BR-M9-01, 02, 03]
  - **AC-M9-57** Given phiếu `E1` do `A` lập, When `A`, `M`, `T2` (STAFF được cấp `cashbook.write`) mỗi người gọi `GET /expenses/{E1}` và `GET /expenses`, Then cả ba `200` và thấy cùng phiếu (STAFF xem mọi phiếu của cửa hàng, không chỉ phiếu mình lập); không phản hồi nào (kể cả của `A`, `M`) có khóa `balance_after` hay số dư (ADR D-10). [BR-M9-04] [ĐÃ CHỐT 2026-10-28, Q-04, Q-23]
  - **AC-M9-58** Given `A` của S1, When `GET /expenses?account_id={Z}` và `GET /expenses?category_id={K}` với `Z`, `K` thuộc S2, Then cả hai `404 NOT_FOUND` (giống id không tồn tại). [BR-M9-02] [ADR D-07]
  - **AC-M9-119** (thẻ tổng, ADR D-15) Given S1 có 3 phiếu khớp bộ lọc: chi 1.500.000, thu 300.000, chi 200.000 đã hủy, When `GET /expenses`, Then `summary = {total_expense: 1500000, total_other_income: 300000, count: 2}`, `total = 3`, `items` có 3 phiếu (cả phiếu đã hủy); không có số dư trong `summary`. [BR-M9-33]
  - **AC-M9-120** Given 120 phiếu `ACTIVE` (60 chi, 60 thu), When đọc 3 trang `limit=50`, Then `summary` giống hệt ở cả ba trang và bằng Σ toàn bộ 120 phiếu (không chỉ trang đã tải); When thêm `type=EXPENSE`, Then `summary.total_other_income = 0` và `summary.count = 60`; When `status=VOIDED`, Then `summary = {0, 0, 0}`; When lọc `from`/`to` theo ngày VN, Then `summary` chỉ cộng các phiếu trong khoảng đó. [BR-M9-33]
- **Dữ liệu liên quan:** `Expense`, `ExpenseCategory`, `Account`, `AccountTransaction`.
- **Truy vết:** RM 989-990, 1002; DB 591-608; SS BR-SEC-02.
- **Câu hỏi mở:** không còn (Q-20 đã quyết ở ADR D-07; bộ lọc `status` và `summary` đã có trong ADR, cần cập nhật RM, mục 12.2).

### UC-M9-04 Hủy phiếu thu chi (chỉ ADMIN)
- **Actor chính / phụ:** ADMIN / máy chủ. MANAGER và STAFF không có quyền.
- **Cờ quyền cần:** `account.manage` (RM 991; không ủy quyền được).
- **Gói / tính năng cần:** không có tính năng riêng; bị chặn khi `EXPIRED`.
- **Tiền điều kiện:** phiếu `ACTIVE` thuộc cửa hàng; tài khoản của phiếu không `CLOSED`; (phiếu thu) tài khoản đủ số dư hoặc `allow_negative`.
- **Hậu điều kiện:** phiếu `VOIDED` (`voided_at`, `voided_by`, `void_reason`); thêm đúng 1 dòng sổ cái đối ứng; số dư đổi `∓amount`; 1 bản ghi `OperationHistory`; dòng sổ cái cũ không đổi.
- **Luồng chính:**
  1. ADMIN mở chi tiết phiếu `ACTIVE`, bấm "Hủy phiếu".
  2. App hiện hộp xác nhận có ô "Lý do" (bắt buộc); nút xác nhận mờ khi lý do rỗng sau khi cắt khoảng trắng.
  3. App gửi `POST /expenses/{id}/void` `{reason}`.
  4. Máy chủ: khóa phiếu, kiểm tra `ACTIVE`; khóa tài khoản; (phiếu thu) kiểm số dư; ghi dòng đối ứng; cập nhật phiếu; ghi nhật ký; commit.
  5. App nhận `200`: chi tiết hiện `VOIDED`, lý do, người hủy; danh sách cập nhật.
- **Luồng thay thế:** A1 (bước 1) phiếu thu: bước 4 kiểm số dư theo BR-M9-27. A2 (bước 4) tài khoản `allow_negative`: cho phép số dư âm. A3 (bước 5) phản hồi `409 EXPENSE_ALREADY_VOIDED` sau một lần gửi không rõ kết quả: app tải lại chi tiết và hiển thị là đã hủy (BR-M9-42).
- **Luồng ngoại lệ:** E1 phiếu đã hủy (`409 EXPENSE_ALREADY_VOIDED`). E2 `reason` rỗng/quá dài (`400 VALIDATION_FAILED`). E3 hủy phiếu thu mà quỹ không đủ (`422 ACCOUNT_BALANCE_INSUFFICIENT`). E4 tài khoản `CLOSED` (`422 ACCOUNT_CLOSED`; tài khoản `INACTIVE` thì hủy được). E5 không phải ADMIN (`403 PERMISSION_DENIED`). E6 phiếu khác cửa hàng/không có (`404 NOT_FOUND`). E7 thuê bao hết hạn (`403 SUBSCRIPTION_READ_ONLY`). E8 phiếu cũ không có dòng gốc (`409 STATE_CONFLICT`, phòng vệ BR-M9-32). E9 hai thao tác hủy song song (một thắng, một `EXPENSE_ALREADY_VOIDED`).
- **Quy tắc nghiệp vụ:** BR-M9-01, 02, 03, 19, 23 đến 32, 42.
- **Biên và số liệu:** `reason` 0, 1, 500, 501 ký tự; `"   "`; hủy phiếu thu 300.000 khi số dư 299.999 (lỗi), 300.000 (đạt, về 0), 300.001 (đạt); 10 request hủy song song.
- **Tiêu chí chấp nhận:**
  - **AC-M9-59** (RM 6.9.10-4) Given phiếu chi `E1` 1.500.000 từ `CASH`, số dư 3.500.000, When `A` `POST /expenses/{E1}/void` `{reason: "Nhập nhầm số tiền"}`, Then `200`; `E1.status = "VOIDED"`, `voided_by = A`, `void_reason = "Nhập nhầm số tiền"`, `voided_at` khác `null`; `CASH.current_balance = 5.000.000`; có đúng 2 dòng sổ cái cho `ref_id = E1`: dòng gốc `signed_amount = -1500000` (`ref_type = EXPENSE`) và dòng đối ứng `signed_amount = +1500000`, `txn_type = EXPENSE_OUT` (giữ loại gốc), `ref_type = EXPENSE_VOID`, `balance_after = 5.000.000` (SQL); phản hồi `ledger_entries` có 2 phần tử, không có `balance_after`. [BR-M9-25, 26]
  - **AC-M9-60** Given AC-M9-59 xong, When đối chiếu dòng gốc trước và sau hủy, Then `txn_id`, `signed_amount`, `balance_after`, `occurred_at`, `note` của dòng gốc không đổi; không có dòng nào bị xóa; có đúng 1 bản ghi nhật ký với `user_id = A`, đối tượng = phiếu `E1`, `before_data.status = ACTIVE`, `after_data.status = VOIDED`, nội dung chứa "Nhập nhầm số tiền"; Σ sổ cái `CASH` = số dư. [BR-M9-26, 29]
  - **AC-M9-61** Given `E1` đã `VOIDED`, When `A` hủy lần hai, Then `409 EXPENSE_ALREADY_VOIDED` kèm `details.status = "VOIDED"`, `details.voided_by` = id `A`, `details.voided_at`; số dòng sổ cái của `E1` vẫn 2, số dư vẫn 5.000.000, số bản ghi nhật ký hủy của `E1` vẫn 1. [BR-M9-25]
  - **AC-M9-62** Given phiếu `E3` `ACTIVE`, When 10 request hủy chạy song song, lặp 30 lần với phiếu mới mỗi lần, Then mỗi lần đúng 1 `200` và 9 `409 EXPENSE_ALREADY_VOIDED`; đúng 1 dòng đối ứng; số dư cộng lại đúng một lần; không có `5xx`. [BR-M9-19, 25]
  - **AC-M9-63** Given phiếu `E1` `ACTIVE`, When `M` (MANAGER) hủy, Then `403 PERMISSION_DENIED`; When `T2` (STAFF có `cashbook.write`) hủy, Then `403 PERMISSION_DENIED`; `E1` vẫn `ACTIVE`, không có dòng đối ứng. [BR-M9-23]
  - **AC-M9-64** Given `E1` `ACTIVE`, When `A` hủy với `reason` thiếu, hoặc `""`, hoặc `"   "`, hoặc 501 ký tự, Then `400 VALIDATION_FAILED`, `E1` vẫn `ACTIVE`; When `reason` 500 ký tự, Then `200`. [BR-M9-24]
  - **AC-M9-65** Given phiếu thu `E4` 300.000 vào `CASH`, số dư 5.300.000, When `A` hủy, Then `200`; `CASH.current_balance = 5.000.000`; dòng đối ứng `txn_type = INCOME_IN` (giữ loại gốc), `signed_amount = -300000`, `ref_type = EXPENSE_VOID`. [BR-M9-27]
  - **AC-M9-66** Given phiếu thu `E4` 300.000 và số dư `CASH` đã giảm còn 299.999, When `A` hủy `E4`, Then `422 ACCOUNT_BALANCE_INSUFFICIENT` với `details` chỉ có `required = 300000` (không có `balance`, `shortfall`); `E4` vẫn `ACTIVE`; không có dòng sổ cái mới; số dư vẫn 299.999. Với số dư đúng 300.000 Then `200` và số dư 0. Với số dư 300.001 Then `200` và số dư 1. [BR-M9-27] [ĐÃ CHỐT, DC-3]
  - **AC-M9-67** Given phiếu thu `E5` 300.000 vào `BNEG` (`allow_negative = true`) và số dư `BNEG` 100.000, When `A` hủy `E5`, Then `200`; số dư −200.000. [BR-M9-27]
  - **AC-M9-68** Given phiếu chi `E6` trên tài khoản `Q` đã `CLOSED` (số dư 0), When `A` hủy `E6`, Then `422 ACCOUNT_CLOSED`, `E6` vẫn `ACTIVE`, không có dòng đối ứng. [BR-M9-28] [ĐÃ CHỐT 2026-10-28, Q-09; ADR 7.2]
  - **AC-M9-116** Given phiếu chi `E8` 400.000 trên tài khoản `X` đã chuyển sang `INACTIVE`, When `A` hủy `E8`, Then `200`; `X.current_balance` tăng 400.000; có dòng đối ứng `ref_type = EXPENSE_VOID`. [BR-M9-28]
  - **AC-M9-117** Given phiếu `E9` thuộc một kỳ thuế đã qua (`expense_time` 25 ngày trước, kỳ đã kết thúc), When `A` hủy `E9`, Then `200` (M9 không chặn theo kỳ thuế; xử lý kỳ đã chốt thuộc M11). [BR-M9-30]
  - **AC-M9-69** Given id phiếu của S2 hoặc id không tồn tại, When `A` của S1 hủy, Then `404 NOT_FOUND` giống nhau ở cả hai trường hợp; không có dòng sổ cái nào mới ở cả hai cửa hàng. [BR-M9-02]
  - **AC-M9-70** Given thuê bao `EXPIRED` (cờ cưỡng chế bật) và phiếu `E1` `ACTIVE`, When `A` hủy, Then `403 SUBSCRIPTION_READ_ONLY`, `E1` vẫn `ACTIVE`. [BR-M9-03]
  - **AC-M9-71** Given `E1` đã `VOIDED` (mã `PC000001`), When `A` lập phiếu mới cùng nội dung, Then phiếu mới `201` với mã `PC000002` (mã `PC000001` vẫn thuộc `E1`, không cấp lại). [BR-M9-16] [ĐÃ CHỐT 2026-10-28, Q-16]
  - **AC-M9-72** Given `CASH` đúng 300.000 và phiếu thu `E4` 300.000, When hủy `E4` và lập phiếu chi 300.000 từ `CASH` chạy song song, lặp 30 lần, Then mỗi lần đúng 1 thao tác thành công và 1 thao tác `ACCOUNT_BALANCE_INSUFFICIENT`, số dư cuối 0, Σ sổ cái = số dư. [BR-M9-19, 27]
  - **AC-M9-73** Given phiếu chi 1.500.000 đã hủy trong cùng ngày VN, When `GET /cashbook/report` cho `CASH` ngày đó, Then dòng chi 1.500.000 và dòng đối ứng +1.500.000 đều có trong `items`; `total_out` gồm 1.500.000 và `total_in` gồm 1.500.000; `closing_balance = opening_balance` nếu không có dòng nào khác. [BR-M9-31, 37]
  - **AC-M9-74** Given phiếu cũ `E7` (nạp từ dữ liệu trước M9) không có dòng sổ cái gốc, When `A` hủy `E7`, Then `409 STATE_CONFLICT`, `E7` vẫn `ACTIVE`, `CASH.current_balance` không đổi. [BR-M9-32] [phòng vệ; không xảy ra với phiếu M9 vì ghi nguyên tử; ADR 7.2 bước 3; kiểm bằng dữ liệu nạp thẳng DB]
  - **AC-M9-75** (nhật ký, nhạy cảm) Given `A` hủy `E1` bằng thiết bị có `X-Device-Id: DEV-1`, When đọc nhật ký, Then bản ghi có `device_id = DEV-1` và `performed_at` bằng `voided_at` ± 1 giây. [BR-M9-29]
- **Dữ liệu liên quan:** `Expense` (`status`, `voidedAt`, `voidedBy`, `voidReason`), `AccountTransaction`, `Account`, `OperationHistory`.
- **Truy vết:** RM 976 (M9-R3), 991, 999, 1011, 1016; SS 288 (BR-SEC-05, cần bổ sung), 231 (BR-CASH-03: tiền lệ ADMIN + lý do + nhật ký); DB 602-605, 871 (I-13).
- **Câu hỏi mở:** không còn; Q-10 chuyển giao M11 (mục 13.2).

### UC-M9-05 Báo cáo sổ quỹ
- **Actor chính / phụ:** ADMIN, MANAGER (chỉ xem) / máy chủ.
- **Cờ quyền cần:** `cashbook.write` **và** `can_view_balances` (máy chủ trả `403` cho STAFF kể cả được cấp cờ). **Gói:** không có tính năng riêng; đọc được khi `EXPIRED`.
- **Tiền điều kiện:** đã đăng nhập; `from`, `to` hợp lệ, kỳ ≤ 366 ngày. **Hậu điều kiện:** không đổi dữ liệu.
- **Luồng chính:** 1. Actor mở "Báo cáo sổ quỹ". 2. Chọn tài khoản ("Tất cả" hoặc một tài khoản) và kỳ (mặc định tháng hiện tại giờ VN; lối tắt: hôm nay, tháng này, tháng trước, tùy chọn ngày). 3. App gọi `GET /cashbook/report?account_id&from&to&limit&cursor`. 4. App hiển thị bốn thẻ Tồn đầu, Tổng thu, Tổng chi, Tồn cuối và danh sách dòng sổ (tăng dần theo thời gian), cuộn để tải trang kế.
- **Luồng thay thế:** A1 (bước 2) chọn một tài khoản `CLOSED`/`INACTIVE`: vẫn xem được. A2 (bước 4) kỳ không có dòng: bốn thẻ vẫn hiện (tồn đầu bằng tồn cuối, thu và chi bằng 0), danh sách hiện trạng thái rỗng. A3 STAFF được cấp `cashbook.write` mở báo cáo: không có đường vào ở giao diện; gọi trực tiếp API nhận `403` (DC-5).
- **Luồng ngoại lệ:** E1 `from`/`to` thiếu hoặc sai (`400 VALIDATION_FAILED`); kỳ > 366 ngày (`400 REPORT_RANGE_TOO_LARGE`). E2 thiếu cờ hoặc không `can_view_balances` (`403 PERMISSION_DENIED`). E3 `account_id` khác cửa hàng (`404 NOT_FOUND`). E4 mất mạng: màn lỗi và nút "Thử lại", không hiện số cũ như số mới.
- **Quy tắc nghiệp vụ:** BR-M9-01, 02, 03, 04, 34 đến 40.
- **Biên và số liệu:** ranh giới 00:00 VN; `from = to`; kỳ rỗng; `to` tương lai; `from` tương lai; `limit` 1, 50, 200, 201; 120 dòng chia 50/50/20.
- **Tiêu chí chấp nhận:**
  - Bộ dữ liệu nạp thẳng cho `CASH` (giờ UTC → giờ VN): `r1` `OPENING +5.000.000` lúc `2026-09-30T16:59:59Z` (30/09 23:59:59); `r2` `EXPENSE_OUT −1.500.000` lúc `2026-09-30T17:00:00Z` (01/10 00:00:00); `r3` `INCOME_IN +300.000` lúc `2026-10-15T03:00:00Z`; `r4` `TRANSFER_OUT −2.000.000` lúc `2026-10-31T16:59:59Z` (31/10 23:59:59); `r5` `EXPENSE_OUT −100.000` lúc `2026-10-31T17:00:00Z` (01/11 00:00:00). Số dư sau từng dòng: 5.000.000; 3.500.000; 3.800.000; 1.800.000; 1.700.000.
  - **AC-M9-76** (RM 6.9.10-1) Given `CASH` tạo hôm qua với `OPENING 5.000.000`, When `A` lập phiếu chi 1.500.000 hôm nay rồi `GET /cashbook/report?account_id=CASH&from=N&to=N` (N = ngày VN hôm nay), Then `opening_balance = 5000000`, `total_in = 0`, `total_out = 1500000`, `closing_balance = 3500000`, `items` có đúng 1 dòng (phiếu chi) và `opening_balance − total_out = closing_balance`. [BR-M9-36]
  - **AC-M9-77** (RM 6.9.10-5) Given bộ dữ liệu trên, When `GET ...?account_id=CASH&from=2026-10-01&to=2026-10-31`, Then `opening_balance = 5000000` (chỉ `r1`), `total_in = 300000` (`r3`), `total_out = 3500000` (`r2` + `r4`), `closing_balance = 1800000`; `items` = `r2, r3, r4` theo thứ tự đó; `r1` và `r5` không có trong `items`. [BR-M9-35, 36]
  - **AC-M9-78** Given bộ dữ liệu trên, When `GET ...?account_id=CASH&from=2026-11-01&to=2026-11-01`, Then `opening_balance = 1800000`, `total_in = 0`, `total_out = 100000`, `closing_balance = 1700000`; When `from=2026-09-01&to=2026-09-30`, Then `opening_balance = 0`, `total_in = 5000000` (`r1` là `OPENING` trong kỳ), `total_out = 0`, `closing_balance = 5000000`. [BR-M9-35, 36, 37]
  - **AC-M9-79** (tất cả tài khoản, gộp chuyển quỹ) Given `CASH` chuyển 2.000.000 sang `BANK` hôm nay (hai dòng `TRANSFER_OUT`, `TRANSFER_IN`), When `GET /cashbook/report?from=N&to=N` không có `account_id`, Then `total_in` gồm 2.000.000 và `total_out` gồm 2.000.000, `breakdown` có `TRANSFER_IN` và `TRANSFER_OUT`, `closing_balance` = Σ `current_balance` mọi tài khoản (gồm tài khoản `INACTIVE`, `CLOSED`). [BR-M9-37, 39] [ADR D-04: gộp chuyển quỹ]
  - **AC-M9-80** Given tài khoản `NEW` tạo hôm nay với `OPENING 1.000.000`, When báo cáo `NEW` cho hôm nay, Then `opening_balance = 0`, `total_in` gồm 1.000.000 (`OPENING`), `closing_balance` = số dư hiện tại. [BR-M9-36, 37]
  - **AC-M9-81** Given `CASH` không có dòng nào trong kỳ 2026-08-01..2026-08-31 và số dư cuối tháng 7 là 5.000.000, When báo cáo kỳ đó, Then `200`, `items = []`, `opening_balance = 5000000`, `total_in = 0`, `total_out = 0`, `closing_balance = 5000000`. [BR-M9-36]
  - **AC-M9-82** Given S1, When `from` thiếu, hoặc `to` thiếu, hoặc `from=2026-11-01&to=2026-10-01`, hoặc `from=2026-02-30`, hoặc `from=28/10/2026`, Then mỗi lần `400 VALIDATION_FAILED`; When `from = to = 2026-10-28`, Then `200`. [BR-M9-35]
  - **AC-M9-126** (kỳ tối đa, ADR D-06) Given S1, When `from=2026-01-01&to=2026-12-31` (365 ngày) và `from=2024-01-01&to=2024-12-31` (366 ngày, năm nhuận), Then cả hai `200`; When `from=2024-01-01&to=2025-01-01` (367 ngày), Then `400 REPORT_RANGE_TOO_LARGE` với `details.max_days = 366`, không có dữ liệu sổ nào trong thân. [BR-M9-35]
  - **AC-M9-83** Given `CASH` số dư hiện tại 3.500.000, When `to=2099-12-31`, Then `closing_balance = 3500000`; When `from=2099-01-01&to=2099-01-31`, Then `opening_balance = 3500000`, `items = []`, `closing_balance = 3500000`. [BR-M9-36, 39]
  - **AC-M9-84** (RM 6.9.10-5, I-05) Given cửa hàng có `CASH`, `BANK`, `EWAL`, `BNEG` với dữ liệu hỗn hợp (bán hàng, nhập kho trả ngay, trả nợ, chuyển quỹ, thu chi, hủy phiếu, điều chỉnh), When báo cáo từng tài khoản cho kỳ từ ngày tạo đến hôm nay, Then với mỗi tài khoản `opening_balance + total_in − total_out = closing_balance = Account.current_balance`; và báo cáo "tất cả" có `closing_balance` bằng tổng bốn số dư. [BR-M9-39]
  - **AC-M9-85** Given 120 dòng trong kỳ, When đọc `limit=50` ba trang, Then 50, 50, 20 dòng; `next_cursor = null` ở trang 3; `opening_balance`, `total_in`, `total_out`, `closing_balance`, `breakdown` giống hệt ở cả ba trang; `items` tăng dần theo `occurred_at`, hai dòng cùng `occurred_at` sắp theo `id`; không dòng nào lặp hoặc thiếu; `total = 120`; `limit=201` Then `400 VALIDATION_FAILED`. [BR-M9-38]
  - **AC-M9-127** (`as_of`, `breakdown`, ADR D-11) Given 120 dòng trong kỳ chứa hôm nay, When đọc trang 1 rồi (trước khi đọc trang 2) lập thêm 1 phiếu chi, rồi đọc trang 2 và 3 bằng `next_cursor`, Then phản hồi có `as_of` (ISO-8601 UTC) và `as_of` giống nhau ở cả ba trang; tổng `total_in`, `total_out`, `closing_balance` ở trang 2, 3 bằng trang 1; dòng mới không xuất hiện trong ba trang; mỗi phần tử `breakdown` có `txn_type`, `total_in`, `total_out`, `count`, và Σ `total_in` các phần tử = `total_in`, Σ `total_out` = `total_out`; `cursor` bị sửa ký tự Then `400 VALIDATION_FAILED`. [BR-M9-38]
  - **AC-M9-86** (DC-4) Given `M` (MANAGER), When `GET /cashbook/report` không `account_id`, Then `200`, thấy mọi tài khoản và có `opening_balance`, `closing_balance`; When `M` gọi `POST /expenses/{id}/void`, Then `403 PERMISSION_DENIED`. Given `T` (STAFF không cờ), When `GET /cashbook/report`, Then `403 PERMISSION_DENIED`, thân không chứa số dư. Given `account_id` của S2, When `A` của S1 gọi, Then `404 NOT_FOUND`; When `from`, `to` sai và `account_id` của S2, Then `400` hoặc `404` nhưng không `200`. [BR-M9-34]
  - **AC-M9-87** Given `Q` là tài khoản `CLOSED` và `X` là tài khoản `INACTIVE` có lịch sử, When báo cáo `Q` rồi `X`, Then cả hai `200` với số liệu đúng công thức. [BR-M9-34]
  - **AC-M9-88** Given thuê bao `EXPIRED`, When `A` hoặc `M` `GET /cashbook/report`, Then `200` với số liệu đầy đủ. [BR-M9-03]
  - **AC-M9-89** Given `T2` (STAFF được cấp `cashbook.write`) và token hợp lệ của `T2`, When gọi **trực tiếp API** `GET /cashbook/report?from=...&to=...` (có và không có `account_id`), Then `403 PERMISSION_DENIED` thật từ máy chủ (không phụ thuộc giao diện ẩn hay không), thân không chứa số dư hay dòng sổ nào. Given `M` bị thu hồi `cashbook.write` (đăng nhập lại), Then cũng `403`. [BR-M9-34, 04] [ĐÃ CHỐT 2026-10-28, Q-04; ADR 6.3]
  - **AC-M9-90** Given phiếu chi lập hôm nay với `expense_time` = 10 ngày trước, When báo cáo sổ quỹ theo ngày hôm nay và theo ngày của `expense_time`, Then dòng sổ cái nằm trong báo cáo ngày hôm nay (theo `occurred_at` giờ ghi) và không nằm trong báo cáo ngày của `expense_time`; `GET /expenses` lọc ngày của `expense_time` thì có phiếu. [BR-M9-40] [ĐÃ CHỐT 2026-10-28, Q-01]
  - **AC-M9-91** Given kỳ có dòng bán hàng tiền mặt 500.000 (`PAYMENT_IN`) và phiếu chi 100.000, When báo cáo `CASH`, Then `total_in` gồm 500.000, `total_out` gồm 100.000, `breakdown` có từng `txn_type` đúng số tiền. [BR-M9-37]
- **Dữ liệu liên quan:** `AccountTransaction`, `Account`, `Expense` (để gắn `expense_code`).
- **Truy vết:** RM M9-R5 (978), 992, 1012; SS 229, 230; DB 196-214, 863; D3.
- **Câu hỏi mở:** không còn; Q-15 (mẫu S3-HKD) hoãn M11.

### UC-M9-06 Xuất báo cáo sổ quỹ — NGOÀI PHẠM VI M9 (đã chốt 2026-10-28, Q-12)
- Xuất báo cáo sổ quỹ ra tệp thuộc M11 (`GET /tax/data/{id}/export`, `kind = cashbook`, cần `tax.manage`, RM 1175). M9 không có API và không có màn xuất; không có AC. Câu RM 1005 "xuất báo cáo sổ quỹ vẫn dùng được khi `EXPIRED`" hiểu là thuộc M11 (BR-SUB-03); đề xuất sửa ở mục 12. Mẫu S3-HKD: Q-15, hoãn M11.

### UC-M9-07 Giao diện điện thoại (các màn M9)
- **Actor:** ADMIN, MANAGER, STAFF được cấp `cashbook.write` (trừ Báo cáo sổ quỹ và Hủy phiếu). **Màn:** Danh sách phiếu (lọc ngày, danh mục, tài khoản, loại, trạng thái; thẻ tổng `summary`; nút "Chi", "Thu"), Form lập phiếu, Chi tiết phiếu (hiện `is_tax_deductible` của phiếu; nút "Hủy phiếu" chỉ ADMIN), Danh mục thu chi, Báo cáo sổ quỹ (ADMIN, MANAGER).
- **Đường vào (đã chốt theo designer, ADR 11.3):** RM 4.6 đặt tab "Sổ quỹ" (ADMIN) và "Thu chi" (MANAGER), nhưng thanh điều hướng thực tế (báo cáo QA M8, mục 2) không có các tab đó và **không thêm tab**. Menu "Thêm" có nhóm "Thu chi & Sổ quỹ" (BR-M9-41). Mọi màn M9 phải đạt AC-M9-92 đến AC-M9-95.
- **Tiêu chí chấp nhận:**
  - **AC-M9-92** Given `A` (ADMIN) đăng nhập, When mở menu "Thêm", Then có nhóm "Thu chi & Sổ quỹ" và hàng "Tài khoản & Sổ quỹ" (M1); từ màn hình chính chạm tối đa 2 lần (Thêm → mục) tới được từng màn: nút nhanh "Chi" (form phiếu chi), nút nhanh "Thu" (form phiếu thu), "Phiếu thu chi", "Danh mục thu chi", "Báo cáo sổ quỹ"; thanh điều hướng dưới không có tab mới (không đổi so với trước M9). [BR-M9-41]
  - **AC-M9-118** (CTA danh mục, DC-9, DC-20) Given S1 chưa có danh mục, When `A` hoặc `M` mở danh sách "Danh mục thu chi", Then trạng thái rỗng có nút "Tạo danh mục" (cùng nút ở form lập phiếu, AC-M9-103); When `T2` (STAFF được cấp) mở danh sách hoặc form lập phiếu, Then thấy gợi ý "Chưa có danh mục. Hãy nhờ quản lý tạo danh mục." và **không có** nút "Tạo danh mục" (cũng không có nút Thêm/Sửa/Ngừng ở danh sách có dữ liệu). [BR-M9-09, 43]
  - **AC-M9-93** Given `M` (MANAGER, có `cashbook.write`) đăng nhập, When mở menu "Thêm", Then có nhóm "Thu chi & Sổ quỹ" với đủ 5 mục như `A` (gồm "Báo cáo sổ quỹ") và hàng "Tài khoản & Sổ quỹ"; mỗi màn tới được trong tối đa 2 chạm; chi tiết phiếu không có nút "Hủy phiếu". [BR-M9-41]
  - **AC-M9-94** Given `T` (STAFF không cờ) đăng nhập, When duyệt toàn bộ thanh điều hướng và menu "Thêm", Then không có nhóm "Thu chi & Sổ quỹ", không có hàng "Tài khoản & Sổ quỹ", không có Báo cáo sổ quỹ; mở trực tiếp màn M9 bằng liên kết sâu thì nhận `403 PERMISSION_DENIED` và màn hiện "Bạn không có quyền". [BR-M9-01, 41]
  - **AC-M9-95** Given `T2` (STAFF được cấp `cashbook.write`) đăng nhập, When mở menu "Thêm", Then nhóm "Thu chi & Sổ quỹ" có "Chi", "Thu", "Phiếu thu chi", "Danh mục thu chi"; **không có** "Báo cáo sổ quỹ"; **không có** hàng "Tài khoản & Sổ quỹ" (M1); chi tiết phiếu không có nút "Hủy phiếu"; danh sách tài khoản trong form gọi `GET /cashbook/account-options` (log mạng không có `GET /accounts` hay `GET /pos/payment-options`); mọi màn không hiện số dư; mở thẳng màn Báo cáo bằng liên kết sâu thì `403` và màn hiện "Bạn không có quyền". [BR-M9-04, 41] [ĐÃ CHỐT 2026-10-28, Q-04; ADR D-09]
  - **AC-M9-96** Given form lập phiếu, When nhập `1500000` Then ô hiển thị `1.500.000`; When dán "1.500.000 đ" hoặc "abc" Then ô chỉ giữ chữ số hoặc báo lỗi tại ô; nhập hơn 14 chữ số bị từ chối nhập; `0` hoặc ô rỗng làm nút "Lưu" mờ. [BR-M9-11]
  - **AC-M9-97** Given form đủ dữ liệu, When chạm "Lưu" hai lần liên tiếp trong 300 ms, Then máy chủ nhận đúng 1 request (log máy chủ hoặc proxy), có đúng 1 phiếu. [BR-M9-42]
  - **AC-M9-98** Given form đang nhập, When xoay màn hình, Then số tiền, danh mục, tài khoản, ghi chú giữ nguyên và không tạo phiếu thừa. [BR-M9-42]
  - **AC-M9-99** Given tắt mạng trước khi gửi, When chạm "Lưu", Then form giữ nguyên dữ liệu, hiện lỗi mạng và nút "Thử lại"; bật mạng và "Thử lại" ra đúng 1 phiếu. [BR-M9-42]
  - **AC-M9-100** (BLOCKED trên emulator, kiểm tay) Given máy chủ đã ghi nhưng phản hồi bị mất, When người dùng chạm "Thử lại", Then app gửi cùng `id`, nhận `200`, hiển thị cùng mã phiếu; số dư đổi một lần. [BR-M9-20, 42]
  - **AC-M9-101** Given `CASH` 5.000.000 và `T`/`M`/`A` nhập chi 5.000.001, When bấm "Lưu", Then màn hiện "Tài khoản không đủ số dư." không kèm số tiền hay số dư nào, form giữ nguyên dữ liệu. [BR-M9-14]
  - **AC-M9-102** Given form chọn tài khoản, When mở danh sách tài khoản (nguồn `GET /cashbook/account-options`), Then mỗi dòng chỉ có tên và loại, không có số dư, với cả ADMIN, MANAGER, `T2`; chỉ liệt kê tài khoản `ACTIVE`. [BR-M9-41]
  - **AC-M9-103** Given S1 chưa có danh mục `EXPENSE`, When `A` hoặc `M` mở form "Chi", Then hiện trạng thái rỗng có nút "Tạo danh mục"; chạm nút đó mở form thêm danh mục; sau khi lưu quay lại form và chọn được danh mục mới; When `T2` mở form "Chi", Then không có nút, chỉ có gợi ý nhờ quản lý (AC-M9-118). [BR-M9-09, 43]
  - **AC-M9-104** Given bộ chọn thời điểm, When mở, Then không chọn được thời điểm sau hiện tại và trước 00:00 giờ VN của (hôm nay − 30 ngày); mặc định "Bây giờ" khiến app không gửi `expense_time`. [BR-M9-15]
  - **AC-M9-105** Given `A` mở chi tiết phiếu `ACTIVE`, When chạm "Hủy phiếu", Then hộp xác nhận có ô lý do; nút xác nhận mờ khi lý do rỗng hoặc chỉ khoảng trắng; xác nhận xong hiện `VOIDED`, lý do, người hủy. Phiếu `VOIDED` không hiện nút "Hủy phiếu". [BR-M9-24, 25]
  - **AC-M9-106** (BLOCKED trên emulator, kiểm tay) Given `A` xác nhận hủy, máy chủ đã ghi nhưng phản hồi bị mất, When `A` chạm lại, Then app nhận `409 EXPENSE_ALREADY_VOIDED`, tải lại chi tiết và hiển thị phiếu `VOIDED` kèm người hủy là `A`, không hiện lỗi thất bại. [BR-M9-42]
  - **AC-M9-107** Given màn Báo cáo sổ quỹ, When tải xong, Then có bốn thẻ Tồn đầu, Tổng thu, Tổng chi, Tồn cuối với giá trị bằng phản hồi API, định dạng `1.500.000 đ`; khi kỳ rỗng hiện bốn thẻ và trạng thái rỗng của danh sách; khi lỗi mạng hiện lỗi và "Thử lại" và không hiện số của lần tải trước như số hiện hành. [BR-M9-36, 38]
  - **AC-M9-108** Given `M` đang mở form, When `A` thu hồi `cashbook.write` của `M` và `M` bấm "Lưu", Then `401 AUTH_TOKEN_REVOKED`, app chuyển về đăng nhập, không có phiếu. [BR-M9-01]
  - **AC-M9-109** Given thuê bao `EXPIRED` (từ `/auth/me`), When mở màn Thu chi, Then nút "Chi", "Thu", "Hủy phiếu", "Tạo/Sửa danh mục" (nếu có) bị vô hiệu kèm dòng thông báo chế độ chỉ đọc; danh sách, chi tiết, báo cáo vẫn xem được. Nếu vẫn gửi được request, máy chủ trả `403 SUBSCRIPTION_READ_ONLY`. [BR-M9-03]
  - **AC-M9-110** Given danh sách phiếu đang tải/rỗng/lỗi, Then trạng thái đang tải hiện chỉ báo tiến trình, rỗng hiện chữ "Chưa có phiếu thu chi" kèm nút "Chi" và "Thu", lỗi hiện thông báo kèm "Thử lại" (đang tải: BLOCKED trên emulator, kiểm tay). [BR-M9-41]
  - **AC-M9-136** (độ bền khi tiến trình bị thu hồi, DC-24) Given `M` đã nhập form "Chi" (số tiền 1.500.000, danh mục `C-DIEN`, tài khoản `CASH`, người nhận "EVN", ghi chú "Tháng 10") và chưa bấm "Lưu", When hệ điều hành thu hồi tiến trình (emulator: bật "Không giữ hoạt động" hoặc `adb shell am kill <gói>`) rồi `M` mở lại ứng dụng từ danh sách gần đây, Then form hiện lại đủ 5 giá trị trên; bấm "Lưu" sinh đúng 1 phiếu và `id` gửi lên bằng `id` của lần mở form đầu (kiểm log máy chủ hoặc `id` của phiếu); sau khi lưu thành công, mở form mới thì rỗng và có `id` mới. [BR-M9-46]
  - **AC-M9-137** (không tạo hai phiếu khi hết giờ chờ trong lúc máy chủ còn xử lý, DC-24) Given proxy đặt độ trễ phản hồi lớn hơn thời gian chờ đọc của ứng dụng và máy chủ vẫn hoàn tất ghi phiếu `U7`, When `M` bấm "Lưu" (ứng dụng báo hết thời gian chờ), rồi bấm "Thử lại", hoặc đổi lựa chọn danh mục/tài khoản rồi bấm "Lưu" lại, Then ứng dụng gọi `GET /expenses/{U7}` trước khi cho gửi nội dung khác: nhận `200` thì hiển thị phiếu đã tạo (mã `PC...`) và không gửi phiếu mới; DB có đúng 1 phiếu và 1 dòng sổ cái cho lần lập này, số dư đổi một lần; nhận `404` (chưa tạo) thì cho phép gửi nội dung mới với `id` mới. [BR-M9-42, 46]
  - **AC-M9-138** (tương phản chữ số tiền, DC-24) Given giao diện sáng rồi giao diện tối, When mở danh sách phiếu (số tiền chi, số tiền thu, thẻ `summary`), chi tiết phiếu, form (ô số tiền) và báo cáo sổ quỹ (bốn thẻ, cột số tiền), Then tỷ lệ tương phản giữa màu chữ của mọi số tiền và màu nền ngay sau nó ≥ 4,5:1 (đo trên ảnh chụp màn hình hoặc bằng công cụ kiểm tra khả năng truy cập; thông tin chi/thu không chỉ dựa vào màu mà còn có dấu − hoặc +). [BR-M9-46]
- **Dữ liệu liên quan:** như các UC trên. **Truy vết:** RM 1002, 4.6, 8; báo cáo QA M8 (M8-UI-OBS-01), M7 (đường vào); SS 297.
- **Câu hỏi mở:** không còn.

### UC-M9-08 Sửa kèm M1: quyền xem số dư (bắt buộc phát hành cùng M9)
- **Lý do:** ADR R-01: khi ADMIN cấp `cashbook.write` cho STAFF, mã M1 hiện lộ số dư (`GET /accounts*`, `balance_after` khi chuyển quỹ, hàng "Tài khoản & Sổ quỹ" trên app), trái DC-5. Quyết định 2026-10-29 (DC-19): chuyển quỹ chỉ cho `can_view_balances`, STAFF được cấp không chuyển quỹ.
- **Actor:** ADMIN, MANAGER, STAFF được cấp `cashbook.write`. **Cờ:** `can_view_balances` (BR-M9-04).
- **Luồng chính:** 1. Ứng dụng đọc `can_view_balances` từ `GET /auth/me`. 2. Chỉ khi `true` ứng dụng hiện hàng "Tài khoản & Sổ quỹ", màn danh sách tài khoản, thẻ tổng số dư, lịch sử sổ cái. 3. Máy chủ trả `403` cho `GET /accounts*` khi `can_view_balances = false`.
- **Luồng thay thế:** A1 ADMIN hoặc MANAGER (có `cashbook.write`) chuyển quỹ (`POST /accounts/transfer`): thành công, phản hồi có `balance_after` của hai dòng.
- **Luồng ngoại lệ:** E1 STAFF được cấp mở `GET /accounts*` (`403 PERMISSION_DENIED`). E2 chuyển quỹ thiếu số dư (`422 ACCOUNT_BALANCE_INSUFFICIENT`, chỉ `details.required`). E3 STAFF được cấp (hoặc MANAGER bị thu hồi `cashbook.write`) chuyển quỹ (`403 PERMISSION_DENIED`, không dòng sổ cái).
- **Quy tắc nghiệp vụ:** BR-M9-04, 41. **Dữ liệu:** `Account`, `AccountTransaction` (đọc).
- **Tiêu chí chấp nhận:**
  - **AC-M9-122** (`/auth/me`, ADR E10) Given `A`, `M`, `T` (không cờ), `T2` (cấp `cashbook.write`), `M2` (MANAGER bị thu hồi `cashbook.write`), When mỗi người gọi `GET /auth/me`, Then `data.can_view_balances` lần lượt `true`, `true`, `false`, `false`, `false` và `data.can_manage_expense_categories` lần lượt `true`, `true`, `false`, `false`, `false`. [BR-M9-04, 43]
  - **AC-M9-123** (M1 `GET /accounts*`) Given `CASH` số dư 5.000.000, When `A` và `M` gọi `GET /accounts`, `GET /accounts/summary`, `GET /accounts/{CASH}`, `GET /accounts/{CASH}/transactions`, Then cả 4 `200` có số dư; When `T2` gọi cùng 4 API, Then cả 4 `403 PERMISSION_DENIED`, thân không có số dư; `T` cũng `403`; `M2` (MANAGER bị thu hồi `cashbook.write`) `403`. Các API ghi M1 (`POST/PATCH /accounts`, `adjust`, `close`) vẫn chỉ `account.manage` (không đổi). [BR-M9-04]
  - **AC-M9-124** (chuyển quỹ chỉ cho người xem số dư, DC-19) Given `CASH` 5.000.000, `BANK` 2.000.000, When `T2` (STAFF được cấp `cashbook.write`) gọi `POST /accounts/transfer` 1.000.000 từ `CASH` sang `BANK` (kể cả số 9.000.000 vượt số dư), Then `403 PERMISSION_DENIED` ở cả hai lần, thân không có số dư, không có dòng sổ cái nào, `CASH` vẫn 5.000.000 và `BANK` vẫn 2.000.000 (không còn trường hợp `balance_after = null`); `T` (không cờ) `403`; `M2` (MANAGER bị thu hồi `cashbook.write`) `403`; When `M` (MANAGER) hoặc `A` chuyển 1.000.000, Then `201`, hai dòng sổ cái `TRANSFER_OUT`/`TRANSFER_IN` cùng `ref_id`, `balance_after` có giá trị ở hai dòng, `CASH` 4.000.000, `BANK` 3.000.000; When `M` chuyển 9.000.000, Then `422 ACCOUNT_BALANCE_INSUFFICIENT` chỉ `details.required = 9000000`. [BR-M9-04, 44]
  - **AC-M9-125** (app) Given `T2` đăng nhập, When duyệt menu "Thêm", Then không có hàng "Tài khoản & Sổ quỹ"; Given `A` và `M`, Then có hàng này và mở được danh sách tài khoản có số dư; Given ADMIN đổi `T2` về không cờ rồi cấp lại `cashbook.write`, Then sau khi đăng nhập lại `T2` vẫn không thấy hàng này. [BR-M9-41]
- **Truy vết:** ADR D-08, mục 9.2, R-01, 11.2 B2, 11.3 F2; RM 345-353 (M1); SS 327.

### UC-M9-09 Sửa kèm M1, M3, M8: ghi lặp, kiểu dữ liệu, chế độ chỉ đọc, danh sách tài khoản không số dư (quyết định 2026-10-29)
- **Lý do:** review bảo mật/mã của M9 và các module liền kề phát hiện các lỗ hổng cùng loại với bẫy M7/M8; sửa cùng bản phát hành M9.
- **Actor:** ADMIN, MANAGER, STAFF (theo từng AC). **Quy tắc:** BR-M9-44, 45, 46. **Dữ liệu:** `Account`, `AccountTransaction`, `ImportReceipt` (M3, chỉ chọn tài khoản), `ReturnOrder` (M8, chỉ chọn tài khoản).
- **Luồng chính (nhập hàng/hoàn tiền):** 1. Người dùng mở form nhập hàng (M3) hoặc hoàn tiền (M8). 2. Ứng dụng gọi `GET /import-receipts/payment-accounts` hoặc `GET /returns/refund-accounts`. 3. Người dùng chọn tài khoản (tên và loại, không số dư) và lưu.
- **Luồng ngoại lệ:** E1 thiếu cờ (`403`). E2 chuyển quỹ gửi lại (BR-M9-44a). E3 dữ liệu sai kiểu/ngoài cận (`400 VALIDATION_FAILED`). E4 hết gói (`403 SUBSCRIPTION_READ_ONLY`).
- **Tiêu chí chấp nhận:**
  - **AC-M9-128** (chuyển quỹ chống ghi lặp, DC-21) Given `CASH` 5.000.000, `BANK` 2.000.000, When `A` gửi 30 request `POST /accounts/transfer` song song cùng `id = X1`, cùng nội dung (1.000.000 từ `CASH` sang `BANK`), Then mỗi request `201` hoặc `200` (đúng một lượt ghi, các lượt còn lại trả kết quả cũ cùng `id`), không `409`, không `5xx`; DB có đúng 2 dòng sổ cái cho `ref_id = X1` (`TRANSFER_OUT −1.000.000`, `TRANSFER_IN +1.000.000`); `CASH` 4.000.000, `BANK` 3.000.000; When gửi lại `id = X1` với `amount = 2000000` hoặc `to_account_id` khác, Then `409 DUPLICATE_REQUEST`, số dư và sổ cái không đổi. Lặp 30 lần với `id` mới. [BR-M9-44]
  - **AC-M9-129** (kiểu dữ liệu strict, cận trên, DC-22) Given `A`, When `POST /accounts/transfer` với `amount` = `0`, `-1`, `"1000000"`, `1000000.5`, `1000000.0`, `true`, `null`, `10000000000001`, `9223372036854775808`, Then mỗi lần `400 VALIDATION_FAILED` (không `500`), không có dòng sổ cái; `amount = 1` và `amount = 10000000000000` (tài khoản đủ số dư hoặc `allow_negative`) Then `201`. When `POST /accounts` với `opening_balance` = `"5000000"`, `5000000.5`, `true`, `10000000000001` Then `400 VALIDATION_FAILED`, không có tài khoản mới; `opening_balance = 10000000000000` Then `201`. When `POST /accounts/{id}/adjust` với số dư thực (`actual_balance`) sai kiểu hoặc `10000000000001` Then `400 VALIDATION_FAILED`, số dư không đổi. [BR-M9-44]
  - **AC-M9-130** (ký tự điều khiển và bidi, DC-22) Given `A`, When gửi chuỗi chứa `U+0000` (NUL), `U+0007`, `U+202E` (RLO) hoặc `U+2066` (LRI) vào từng trường chữ: `name` danh mục, `recipient_name`, `description`, `reason` hủy phiếu (M9), `name` tài khoản và `note` chuyển quỹ (M1), Then mỗi lần `400 VALIDATION_FAILED` (`details.fields` chứa tên trường), không `500`, không ghi gì; When gửi tiếng Việt có dấu thường ("Tiền điện tháng 10 – Hà Nội"), Then `201`. [BR-M9-44]
  - **AC-M9-131** (accounts ghi khi hết gói, DC-22) Given thuê bao `EXPIRED` và `ENFORCE_SUBSCRIPTION_READ_ONLY` bật, When `A` gọi `POST /accounts`, `PATCH /accounts/{id}`, `POST /accounts/{id}/close`, `POST /accounts/{id}/adjust`, `POST /accounts/transfer`, Then cả năm `403 SUBSCRIPTION_READ_ONLY`, dữ liệu không đổi; `GET /accounts`, `GET /accounts/{id}/transactions` vẫn `200`. Given `TRIAL`/`ACTIVE`/`GRACE`, Then ghi được. Lỗi `403 SUBSCRIPTION_READ_ONLY` đứng trước lỗi `400` dữ liệu (thứ tự RM 4.2). [BR-M9-44]
  - **AC-M9-132** (M3 `GET /import-receipts/payment-accounts`, DC-23) Given S1 có `CASH`, `BANK` `ACTIVE`, `X` `INACTIVE`, `Q` `CLOSED`, và S2 có `Z`, When `A`, `M` và `T3` (STAFF được cấp `import.create`) gọi `GET /import-receipts/payment-accounts`, Then `200` với đúng `CASH`, `BANK` (mỗi phần tử chỉ có `id`, `name`, `account_type`, `bank_name`, `is_default`, `status`; không có `current_balance`, `opening_balance`, `allow_negative`, số tài khoản), không có `X`, `Q`, không có `Z` (cách ly cửa hàng); When `T` (STAFF không có `import.create`) gọi, Then `403 PERMISSION_DENIED`; When dùng `Z` làm `account_id` của `POST /import-receipts` ở S1, Then `404 NOT_FOUND`; Given `EXPIRED`, `GET` vẫn `200`. [BR-M9-45]
  - **AC-M9-133** (M8 `GET /returns/refund-accounts`, DC-23) Given dữ liệu như AC-M9-132, When `T` (STAFF, có `return.create` mặc định), `M`, `A` gọi `GET /returns/refund-accounts`, Then `200` với đúng `CASH`, `BANK` có các trường như AC-M9-132, không số dư; When người dùng không có `return.create` (STAFF bị thu hồi cờ) gọi, Then `403 PERMISSION_DENIED`; When dùng `Z` (S2) làm `account_id` của `POST /returns` ở S1, Then `404 NOT_FOUND`; không có số dư trong thân kể cả khi tài khoản sắp hết tiền; lỗi `ACCOUNT_BALANCE_INSUFFICIENT` của hoàn tiền chỉ có `details.required`. [BR-M9-45]
  - **AC-M9-134** (giao diện nhập hàng M3) Given `T3` (STAFF được cấp `import.create`) và `A`, When mở form lập phiếu nhập và nhập "Trả ngay" > 0, Then bộ chọn tài khoản trả tiền liệt kê `CASH`, `BANK` (tên và loại), không có số dư ở danh sách, ô chọn, thông báo lỗi; log mạng có `GET /import-receipts/payment-accounts` và không có `GET /accounts`; chọn tài khoản và lưu được phiếu `201`. [BR-M9-45]
  - **AC-M9-135** (giao diện hoàn tiền M8) Given `T` (STAFF) và `M`, When lập phiếu trả hàng có hoàn tiền, Then bộ chọn tài khoản hoàn tiền liệt kê `CASH`, `BANK` không số dư; log mạng có `GET /returns/refund-accounts` và không có `GET /accounts` hay `GET /pos/payment-options`; lưu được phiếu `201`. [BR-M9-45]

---

## 11. Điều gì xảy ra khi... (tổng hợp)

| Tình huống | Hành vi | AC / Q |
|---|---|---|
| Rỗng: chưa có danh mục, chưa có phiếu, kỳ báo cáo không có dòng | `200`, danh sách rỗng, báo cáo giữ tồn đầu = tồn cuối; ứng dụng hiện trạng thái rỗng kèm nút hành động; không seed danh mục | AC-M9-01, 50, 81, 103, 110, 118 |
| Trùng: tên danh mục, `id` phiếu, hủy hai lần | `409 EXPENSE_CATEGORY_NAME_ALREADY_USED`; `200` hoặc `409 DUPLICATE_REQUEST`; `409 EXPENSE_ALREADY_VOIDED` | AC-M9-03, 34, 35, 61 |
| Quá hạn: `expense_time` quá 30 ngày hoặc tương lai | `422 EXPENSE_TIME_OUT_OF_RANGE`; gửi lại `id` cũ vẫn `200` (nếu thuê bao còn ghi được) | AC-M9-30, 31, 37 |
| Sai vai trò | MANAGER hủy: `403`; STAFF không cờ mọi API M9: `403`; STAFF được cấp cờ gọi báo cáo, `GET /accounts*`, chuyển quỹ hoặc tạo/sửa danh mục: `403` | AC-M9-11, 43, 63, 86, 89, 123, 124, 139 |
| Thiếu cờ quyền | `403 PERMISSION_DENIED`; thu hồi cờ giữa chừng: `401 AUTH_TOKEN_REVOKED` | AC-M9-43, 108 |
| Mất mạng sau khi bấm; hết giờ chờ trong lúc máy chủ còn xử lý; tiến trình bị thu hồi | Trước khi tới máy chủ: form giữ nguyên, gửi lại ra 1 phiếu. Sau khi máy chủ ghi: gửi lại cùng `id` nhận `200` (lập) hoặc `409 EXPENSE_ALREADY_VOIDED` (hủy) và app tải lại chi tiết; chọn lại nội dung rồi lưu vẫn kiểm `GET /expenses/{id}` trước; tiến trình bị thu hồi: form khôi phục cùng `id` | AC-M9-49, 99, 100, 106, 136, 137 |
| Gửi lại cùng chứng từ | cùng nội dung `200`; khác nội dung `409 DUPLICATE_REQUEST` (phiếu thu chi và chuyển quỹ) | AC-M9-34, 35, 36, 38, 128 |
| Hai người cùng lúc | hai phiếu chi cùng quỹ; hai lần hủy; chi cùng bán hàng/trả hàng/chuyển quỹ/trả nợ; ngừng danh mục cùng lập phiếu; tạo trùng tên danh mục; 30 lượt chuyển quỹ cùng `id` | AC-M9-13, 38, 39, 40, 41, 48, 62, 72, 128 |
| Thuê bao hết hạn | ghi (kể cả gửi lại `POST /expenses` cùng `id`): `403 SUBSCRIPTION_READ_ONLY`; xem báo cáo, danh sách, `account-options`: `200`; xuất tệp thuộc M11 | AC-M9-14, 37, 44, 56, 70, 88, 109, 121, 131 |
| Cửa hàng khác | `404 NOT_FOUND` như id không tồn tại (đường dẫn, thân); `409 DUPLICATE_REQUEST` cho `id` trùng khóa chính; bộ lọc `account_id`/`category_id` của `GET /expenses` và `GET /cashbook/report` cũng `404` | AC-M9-12, 27, 36, 56, 58, 69, 86 |
| Tài khoản bị đóng/ngừng sau khi lập phiếu | lập phiếu mới: `ACCOUNT_CLOSED`; hủy phiếu cũ: tài khoản `CLOSED` bị `ACCOUNT_CLOSED`, `INACTIVE` hủy được | AC-M9-26, 68, 116 |
| Danh mục bị ngừng sau khi lập phiếu | phiếu cũ giữ nguyên; phiếu mới bị từ chối | AC-M9-08 |
| Mất kết nối cơ sở dữ liệu hoặc lỗi giữa giao dịch | giao dịch hủy bỏ, không dòng nào lưu; `500` | AC-M9-42 |

---

## 12. Mâu thuẫn giữa các tài liệu và đề xuất sửa đặc tả gốc

### 12.1. Mâu thuẫn phát hiện (BA không tự sửa)
| Mã | Mâu thuẫn | Nơi |
|---|---|---|
| M-01 | BR-CASH-01 viết `currentBalance = openingBalance + Σ giao dịch`, nhưng I-05 và BR-CASH-02 nói `OPENING` là một dòng sổ cái và "không cộng thêm lần nữa". Báo cáo tồn đầu theo công thức đầu sẽ cộng hai lần số dư ban đầu | SS 229-230 vs DB 863 |
| M-02 | RM 965 và BR-CASH-07 (SS 235) "STAFF không truy cập / chỉ ADMIN, MANAGER lập phiếu"; nhưng D5 cho ủy quyền, bảng cờ (SS 313) chỉ đặt mặc định STAFF = ❌, và `permissions.py` cho phép cấp `cashbook.write` cho STAFF (chỉ `user.manage`, `account.manage` là `ADMIN_ONLY`) | SS 42, 235, 313; RM 965; `backend/app/core/permissions.py:26` |
| M-03 | RM 968 liệt kê `OperationHistory` trong dữ liệu ghi của M9; DB 893 hàng "Thu chi" chỉ có `Expense`, `AccountTransaction`; BR-SEC-05 (SS 288) không liệt kê lập phiếu thu chi hay hủy phiếu thu chi; DB 893 không có hàng "Hủy phiếu thu chi" | RM 968; DB 893; SS 288 |
| M-04 | RM 1005 "xuất báo cáo sổ quỹ vẫn dùng được khi `EXPIRED`" nhưng M9 không có API xuất; M11 xuất cần `tax.manage` (ADMIN) | RM 983-992, 1005, 1175 |
| M-05 | Enum `account_txn_type` trong DB (`SALE_PAYMENT`, `SALE_REFUND`, `SUPPLIER_DEBT_PAYMENT`, `EXPENSE`, `OTHER_INCOME`...) khác mã nguồn `AccountTxnType` (`PAYMENT_IN`, `REFUND_OUT`, `SUPPLIER_PAYMENT_OUT`, `EXPENSE_OUT`, `INCOME_IN`, thêm `IMPORT_CANCEL_REFUND`). ADR D-02 chọn tên trong mã (`EXPENSE_OUT`, `INCOME_IN`); DB spec phải sửa theo | DB 86-89 vs `backend/app/db/enum.py:30-41` |
| M-06 | SS 4.7 "không cần bảng hay tiêu đề chống lặp riêng", DB không có cột nào lưu dấu vết nội dung yêu cầu, nhưng mã nguồn các chứng từ khác (nhập kho, trả hàng, kiểm kê, hóa đơn) dùng `request_hash` để phân biệt gửi lại cùng nội dung và khác nội dung. ADR D-05 thêm cột `request_hash` cho `expenses`; DB spec phải ghi nhận (và các chứng từ khác đã có cột này) | SS 411; DB 591-608; `import_receipts/service.py` (`DUPLICATE_REQUEST`) |
| M-07 | M3-R5 (RM 506) và mã M3: lùi 30 ngày tính 30×24 giờ, dung sai tương lai 5 phút (`IMPORT_TIME_CLOCK_SKEW`), mã lỗi `IMPORT_TIME_INVALID`; M9 chốt "không cho tương lai" (không dung sai) và ngày VN. Hai module khác cách | RM 506, 977; `import_receipts/service.py:60-61, 248-255` |
| M-08 | M1 cho MANAGER xem số dư theo **vai trò** ("`account.manage` hoặc MANAGER"), trong khi nguyên tắc chung là máy chủ kiểm cờ không kiểm tên vai trò; không có cờ "xem số dư". Mã M1 hiện cho mọi người có `cashbook.write` gọi `GET /accounts*` (rò số dư cho STAFF được cấp). ADR D-08 chốt hàm `can_view_balances` (không thêm cờ mới), sửa kèm M1 (UC-M9-08); RM/SS phải ghi lại | RM 345, 348, 353; SS 297, 327; `accounts/controller.py::_viewer` |
| M-15 | SS 313 (cờ `cashbook.write`: "Thu chi, chuyển quỹ"), RM 307 (M1-R10: "ADMIN hoặc người có `cashbook.write`") và RM 353 cho mọi người có `cashbook.write` chuyển quỹ; chủ dự án chốt 2026-10-29 (DC-19): chỉ `can_view_balances` (STAFF được cấp không chuyển quỹ). Bản 1.2 và ADR bản sửa 1 còn ghi "STAFF được cấp được chuyển, `balance_after = null`": đã bị thay | SS 313; RM 307, 353; ADR 9.2 (bản sửa 1) |
| M-17 | RM 986-987 (`POST/PATCH /expense-categories`: quyền `cashbook.write`) cho STAFF được cấp tạo/sửa danh mục; DC-20 hạn chế cho ADMIN/MANAGER | RM 986-987 |
| M-18 | RM bảng API M3 (dòng 512-522) và M8 (dòng 901-919) không có endpoint danh sách tài khoản không số dư; form nhập hàng/hoàn tiền phải dùng `GET /accounts` (cần `can_view_balances`) hoặc `GET /pos/payment-options` (cần `sale.create`, ngữ nghĩa nhận tiền) | RM 512-522, 901-919; ADR D-09 |
| M-19 | Trường tiền và trường chữ của M1 (`POST /accounts`, `adjust`, `transfer`) chưa quy định kiểu strict, cận trên `MAX_MONEY_VND`, cấm ký tự điều khiển/bidi; các endpoint ghi của `accounts` chưa chặn khi hết gói | RM 346-353; `accounts/schemas.py`; `accounts/controller.py` |
| M-16 | RM 367-368 (M1 màn hình) và mã app: hàng "Tài khoản & Sổ quỹ" hiện theo `cashbook.write`; phải đổi sang `can_view_balances` | RM 367-368; `AppFeature.ACCOUNTS_AND_CASHBOOK` |
| M-09 | RM 4.6 mô tả tab "Kho · Sổ quỹ · Thu chi" nhưng thanh điều hướng đang chạy khác (báo cáo QA M8 mục 2) | RM 228-236; REPORT-M8-RERUN-20261028 |
| M-10 | `ExpenseCategory.status` là `varchar(20)` không có ghi chú giá trị (khác `Expense.status` có ghi chú `ACTIVE \| VOIDED`); RM 994 dùng "INACTIVE" ngầm | DB 587; RM 994 |
| M-11 | M9-R1 "không xóa danh mục đã dùng (chỉ ngừng)" gợi ý danh mục chưa dùng xóa được, nhưng bảng API M9 không có `DELETE` | RM 974, 983-992 |
| M-12 | Mã nguồn hiện ghi nhật ký thao tác vào bảng `AuditLog` (`function_module`, `action_type`, `target_entity`) khác bảng `OperationHistory` của DB (`feature`, `actionType`, `objectType`...) | `backend/app/services/audit.py` vs DB 766-785 |
| M-13 | `MAX_MONEY_VND = 10.000.000.000.000` được các module dùng nhưng không có trong tài liệu đặc tả nào; `TransferRequest.amount` của M1 chỉ có `gt=0`, không có cận trên nên số rất lớn có nguy cơ vượt cột và gây `500` | `backend/app/core/limits.py`; `backend/app/modules/accounts/schemas.py:50` |
| M-14 | M1 điều chỉnh quỹ yêu cầu `reason` tối thiểu 3 ký tự, M3 hủy phiếu nhập tối thiểu 1 ký tự; đặc tả không quy định | `accounts/schemas.py:43`; `import_receipts/schemas.py:75` |

### 12.2. Đề xuất sửa đặc tả gốc (người giao việc áp dụng; BA không sửa)
Số dòng theo bản đang trên nhánh `feature/m8`.

**SYSTEM_SPECIFICATION.md**
1. Dòng 229 (BR-CASH-01): thay `currentBalance = openingBalance + Σ giao dịch` bằng `currentBalance = Σ AccountTransaction.signedAmount (đã gồm dòng OPENING, BR-CASH-02)`. Giải quyết M-01.
2. Dòng 235 (BR-CASH-07): thêm "Hủy phiếu: chỉ người có `account.manage` (ADMIN), bắt buộc lý do, sinh dòng sổ cái đối ứng, phiếu `VOIDED` không đảo ngược. Hủy phiếu thu khác là chi ra, áp BR-CASH-01. Thời điểm phiếu mặc định lúc tạo, lùi tối đa 30 ngày giờ Việt Nam, không tương lai (chốt 2026-10-28)." và câu "STAFF được cấp `cashbook.write` lập phiếu, xem danh sách, không xem báo cáo, không thấy số dư, không hủy (chốt 2026-10-28)".
3. Dòng 288 (BR-SEC-05): thêm "hủy phiếu thu chi" vào danh sách bắt buộc; thêm "lập phiếu thu chi, tạo/sửa/ngừng danh mục thu chi" (đã chốt 2026-10-28).
4. Dòng 313 (cờ `cashbook.write`): ghi chú đổi thành "Thu chi (xem danh mục, lập phiếu, xem phiếu). **Chuyển quỹ, xem báo cáo sổ quỹ và quản lý danh mục chỉ ADMIN, MANAGER**: STAFF được ADMIN cấp `cashbook.write` chỉ lập phiếu, xem phiếu, xem và chọn danh mục (chốt 2026-10-29)"; dòng 314 (`account.manage`): thêm "hủy phiếu thu chi".
5. Dòng 327 và 337 (bảng 3.2): dòng 327 giữ "Xem danh sách tài khoản và số dư: ✅ ✅ ❌" và ghi chú "STAFF được cấp `cashbook.write` vẫn ❌"; dòng 337 ("Thu chi nội bộ, chuyển quỹ": ✅ ✅ ❌) tách thành "Lập, xem phiếu thu chi: ✅ ✅ ❌ (ủy quyền được)", "Chuyển quỹ: ✅ ✅ ❌ (không ủy quyền được cho STAFF)", "Quản lý danh mục thu chi: ✅ ✅ ❌ (không ủy quyền được cho STAFF)" và thêm hai hàng "Xem báo cáo sổ quỹ: ✅ ✅ ❌" và "Hủy phiếu thu chi: ✅ ❌ ❌". Thêm ghi chú dòng 297 (mục 3.1): "Quyền xem số dư theo hàm `can_view_balances` (có `account.manage`, hoặc MANAGER có `cashbook.write`); đây là chỗ duy nhất kiểm tên vai trò."
6. Mục 0.1 (sau dòng 55): thêm quyết định D19 "Hủy phiếu thu chi" (DC-1, DC-3), D20 "Thời điểm phiếu thu chi" (DC-2), D21 "MANAGER xem báo cáo sổ quỹ mọi tài khoản" (DC-4), ghi ngày 2026-10-28.

**PROJECT_MODULES_ROADMAP.md**
7. Dòng 965: thay "STAFF không truy cập. Xem báo cáo sổ quỹ: ADMIN, MANAGER (MANAGER chỉ xem số liệu sổ theo quyền xem tài khoản của M1)" bằng "Báo cáo sổ quỹ: ADMIN, MANAGER xem mọi tài khoản, chỉ xem (chốt 2026-10-28). STAFF mặc định không truy cập; STAFF được cấp `cashbook.write` lập phiếu và xem danh sách nhưng không xem báo cáo, không thấy số dư (chốt 2026-10-28). Báo cáo yêu cầu thêm quyền xem tài khoản như M1. Hủy phiếu: `account.manage`".
8. Dòng 974 (M9-R1): thêm "Tên danh mục duy nhất theo (cửa hàng, loại), không phân biệt hoa thường, chuẩn hóa NFC, ràng buộc ở cơ sở dữ liệu (ADR D-03). V1 không xóa danh mục, chỉ ngừng và kích hoạt lại. `type` không đổi sau khi tạo. Đổi `isTaxDeductible` được; cờ chụp vào từng phiếu lúc lập (ADR D-14)."
9. Dòng 976 (M9-R3): bỏ `[CẦN DUYỆT]`, viết "Chốt 2026-10-28: chỉ ADMIN (`account.manage`) hủy, bắt buộc lý do, sinh một dòng sổ cái đối ứng (`refType = EXPENSE_VOID`), phiếu `VOIDED` một chiều, ghi `OperationHistory`; hủy phiếu thu khác là chi ra, áp BR-CASH-01."
10. Dòng 977 (M9-R4): bỏ `[NHÁP]`, viết "Chốt 2026-10-28: mặc định lúc tạo; lùi tối đa 30 ngày giờ Việt Nam; không cho tương lai (không dung sai)." Thêm mã lỗi `EXPENSE_TIME_OUT_OF_RANGE`.
11. Dòng 978 (M9-R5): bổ sung "Nguồn là mọi dòng sổ cái của phạm vi (không chỉ phiếu thu chi), kể cả dòng hủy và đối ứng; ranh giới ngày nửa mở theo giờ Việt Nam; `occurredAt` của dòng sổ là thời điểm ghi; chuyển quỹ gộp cả hai chân, kèm `breakdown`; phân trang keyset `limit`, `cursor`; các số liệu tổng và `as_of` không đổi giữa các trang; kỳ tối đa 366 ngày."
12. Dòng 983-992 (bảng API M9): (a) dòng 989 `GET /expenses`: thêm tham số `status` (`ACTIVE`/`VOIDED`), `limit`; response thêm `summary {total_expense, total_other_income, count}` (chỉ phiếu `ACTIVE`, cùng bộ lọc, ADR D-15), `next_cursor`, `total`, và trường `is_tax_deductible` của phiếu cùng `category.is_tax_deductible` (ADR D-14); (b) dòng 988-990: ghi API phiếu không trả `balance_after`; (c) dòng 992 `GET /cashbook/report`: quyền `cashbook.write` và `can_view_balances`; thêm `limit`, `cursor`; response `as_of`, `opening_balance`, `total_in`, `total_out`, `closing_balance`, `breakdown[{txn_type,total_in,total_out,count}]`, `items`, `next_cursor`, `total`; (d) thêm hàng mới `GET /cashbook/account-options` (quyền `cashbook.write`, tham số `include_inactive`, trả `id`, `name`, `account_type`, `bank_name`, `is_default`, `status`, không số dư; ADR D-09).
13. Dòng 994 (mã lỗi M9): thêm `EXPENSE_TIME_OUT_OF_RANGE` (422), `EXPENSE_CATEGORY_NAME_ALREADY_USED` (409), `ACCOUNT_CLOSED` (422, mã M1 dùng lại), `STATE_CONFLICT` (409, hủy phiếu không có dòng gốc, phòng vệ), `REPORT_RANGE_TOO_LARGE` (400, kỳ > 366 ngày, mã M11 dùng lại); ghi rõ `EXPENSE_AMOUNT_INVALID` áp cho số nguyên `< 1` hoặc `> 10.000.000.000.000` (`details.min_amount`, `details.max_amount`); `EXPENSE_ALREADY_VOIDED` kèm `details {status, voided_at, voided_by}`.
14. Dòng 1005: bỏ "Xuất báo cáo sổ quỹ vẫn dùng được khi `EXPIRED`" khỏi M9 (xuất thuộc M11, `tax.manage`; chốt 2026-10-28, Q-12), hoặc chuyển câu này sang mục 6.11.9.
15. Dòng 1016 (rủi ro M9): bỏ "Cơ chế hủy phiếu `[CẦN DUYỆT]`" (đã chốt).
16. Dòng 1403 (mục 9): xóa dòng M9 (đã chốt 2026-10-28, Q-16: hủy rồi lập lại tạo phiếu mới với mã mới, mã cũ không cấp lại).
17. Dòng 226 (mục 4.5): ghi `PC000210` cho phiếu chi và thêm `PT` cho phiếu thu khác, mỗi tiền tố đếm riêng theo cửa hàng (đã chốt 2026-10-28, Q-17).

**DATABASE_SPECIFICATION.md**
18. Dòng 86-89 (enum `account_txn_type`): đổi `EXPENSE OTHER_INCOME` thành `EXPENSE_OUT INCOME_IN` và ghi chú các giá trị thực tế trong mã (`PAYMENT_IN`, `REFUND_OUT`, `SUPPLIER_PAYMENT_OUT`, `IMPORT_PAYMENT`, `IMPORT_CANCEL_REFUND`...) để DB spec khớp mã (ADR D-02); ghi chú cột `txn_type` là `varchar` + CHECK (D-13). Dòng 203 (ghi chú `refType`): thêm `EXPENSE_VOID` (dòng đối ứng khi hủy phiếu thu chi, giữ `txnType` gốc).
19. Dòng 581-589 (`ExpenseCategory`): dòng 587 `status` ghi chú `'ACTIVE | INACTIVE'`; thêm ràng buộc duy nhất (`storeId`, `type`, `lower(name)`) (tên đã cắt khoảng trắng, NFC); `id` là UUIDv7 máy chủ sinh (D-01).
20. Dòng 591-608 (`Expense`): thêm cột `isTaxDeductible boolean not null` (cờ chụp từ danh mục lúc lập, bất biến; ADR D-14) và `requestHash varchar(64) not null` (SHA-256 payload chuẩn hóa; ADR D-05); dòng 598 ghi `amount` có kiểm `1..10.000.000.000.000`; dòng 594 `expenseCode` định dạng `PC`/`PT` + ≥ 6 chữ số; dòng 607 thêm chỉ mục `(storeId, expenseTime desc, expenseId desc)`.
21. Dòng 893 (ma trận ghi): hàng "Thu chi" thêm `Account.currentBalance`, `OperationHistory` (đã chốt, Q-05); thêm hàng mới "Hủy phiếu thu chi: `Expense` (`status`, `voidedAt`, `voidedBy`, `voidReason`), `AccountTransaction` (đối ứng), `Account`, `OperationHistory`".
22. Mục 4 (sau dòng 872): thêm bất biến I-16 gồm I-M9-a..d (mục 4 của tài liệu này): phiếu `ACTIVE` có đúng một dòng gốc; `VOIDED` có đúng một dòng gốc và một dòng đối ứng đối dấu; mã `PC`/`PT`; cờ thuế của phiếu bằng cờ danh mục lúc lập.
23. Dòng 977-978 (mục 9, thay đổi so với bản 1.x): thêm `ExpenseCategory.status`, `Expense.status`, `voidedAt`, `voidedBy`, `voidReason`, `isTaxDeductible`, `requestHash`.
24. Dòng 766-785 (`OperationHistory`) và mục 8: ghi chú hiện thực trong mã là bảng `audit_logs` với 3 cột `before_data`, `after_data`, `device_id` thêm bởi M9 (ADR D-12); hoặc đổi mã cho khớp tên DB (Architect quyết, ngoài M9).
25. Dòng 196-214 (`AccountTransaction`) và mục 6 (dòng 902-919, chỉ mục duy nhất): nếu Architect chọn bảo đảm chống ghi lặp chuyển quỹ ở tầng cơ sở dữ liệu, thêm chỉ mục duy nhất một phần trên (`refType`, `refId`, `txnType`) khi `refType = 'ACCOUNT_TRANSFER'` (mỗi `refId` đúng một dòng `TRANSFER_OUT` và một dòng `TRANSFER_IN`); ghi chú dòng 203 và dòng 801 (chuyển quỹ) đã nêu `refId` là mã nhóm. Nếu Architect chọn không dùng chỉ mục (dùng khóa dòng và tra `refId`), không cần sửa DB spec.

**Sửa kèm M1 (SYSTEM_SPECIFICATION và ROADMAP)**
26. RM dòng 345, 347-348, 352 (`GET /accounts`, `/accounts/summary`, `/accounts/{id}`, `/accounts/{id}/transactions`): quyền đổi từ "`account.manage` hoặc MANAGER" thành "người có `can_view_balances` (`account.manage`, hoặc MANAGER có `cashbook.write`)"; STAFF được cấp `cashbook.write` nhận `403`.
27. RM dòng 353 (bảng API M1, `POST /accounts/transfer`): quyền đổi từ `cashbook.write` thành "`cashbook.write` và `can_view_balances` (ADMIN, MANAGER)"; STAFF được cấp nhận `403`; thêm "chống ghi lặp theo `id`: cùng `id` cùng nội dung trả kết quả cũ, khác nội dung `409 DUPLICATE_REQUEST`; `amount` số nguyên strict `1..MAX_MONEY_VND`". Dòng 307 (M1-R10): "ADMIN hoặc người có `cashbook.write`" đổi thành "ADMIN hoặc MANAGER có `cashbook.write` (`can_view_balances`); STAFF được cấp không chuyển quỹ"; thêm "ghi hai dòng cùng `refId`, gửi lại cùng `id` không ghi lần hai".
27a. RM dòng 346 (`POST /accounts`), 351 (`adjust`): `openingBalance` và `actualBalance` là số nguyên strict, cận trên `MAX_MONEY_VND` (10.000.000.000.000); mọi trường chữ từ chối ký tự điều khiển và ký tự bidi (`400 VALIDATION_FAILED`). RM dòng 345-353 (bảng M1): ghi các endpoint ghi (`POST/PATCH/close/adjust/transfer`) trả `403 SUBSCRIPTION_READ_ONLY` khi hết gói; và mục 4.3 (dòng 210-215) ghi cùng nguyên tắc.
27b. RM dòng 512-522 (bảng API M3): thêm hàng `GET /import-receipts/payment-accounts` (quyền `import.create`; trả `id`, `name`, `account_type`, `bank_name`, `is_default`, `status` của tài khoản `ACTIVE`, không số dư). RM dòng 897-919 (bảng API M8, mục Trả hàng): thêm hàng `GET /returns/refund-accounts` (quyền `return.create`, cùng hình dạng). RM dòng 535 (M3 màn hình) và 931-933 (M8 màn hình): ghi bộ chọn tài khoản dùng hai endpoint này, không hiện số dư.
28. RM dòng 317 (`GET /auth/me`, bảng xác thực): thêm `can_view_balances: boolean` và `can_manage_expense_categories: boolean` (ADMIN, hoặc MANAGER có `cashbook.write`) vào `data`; dòng 290 (M1 mục 3 Vai trò & cờ quyền) và dòng 367-368 (màn hình): hàng "Tài khoản & Sổ quỹ", danh sách tài khoản, thẻ tổng số dư, lịch sử sổ cái chỉ hiện khi `can_view_balances`.
29. RM dòng 379-384 (M1 nghiệm thu): thêm "STAFF được cấp `cashbook.write` gọi `GET /accounts` hoặc `POST /accounts/transfer` → `PERMISSION_DENIED`"; "30 lượt chuyển quỹ song song cùng `id` → một lần ghi, sổ cái 2 dòng; cùng `id` khác nội dung → `DUPLICATE_REQUEST`"; "`amount` sai kiểu hoặc > `MAX_MONEY_VND` → `VALIDATION_FAILED`" (tương ứng AC-M9-123, 124, 128, 129).
29a. RM dòng 986-987 (bảng API M9, `POST/PATCH /expense-categories`) và dòng 965: quyền đổi từ `cashbook.write` thành "`cashbook.write` và `can_manage_expense_categories` (ADMIN, MANAGER)"; `GET /expense-categories` vẫn `cashbook.write`. Dòng 1008-1012 (M9 nghiệm thu): thêm "STAFF được cấp `cashbook.write` tạo danh mục → `PERMISSION_DENIED`".
30. RM dòng 228-236 (mục 4.6, thanh điều hướng): thêm ghi chú "Không thêm tab cho M9; nhóm 'Thu chi & Sổ quỹ' nằm trong menu Thêm, hiện khi có `cashbook.write`; mục 'Báo cáo sổ quỹ' và 'Tài khoản & Sổ quỹ' chỉ hiện khi `can_view_balances`" (ADR 11.3).
31. RM dòng 1008-1012 (M9 tiêu chuẩn nghiệm thu): thêm "STAFF được cấp `cashbook.write` lập được phiếu nhưng `GET /cashbook/report` → `403`", "`GET /expenses` trả `summary`", "đổi cờ thuế của danh mục không đổi cờ phiếu cũ".

---

## 13. Câu hỏi mở

Chỉ liệt kê câu hỏi thật sự chưa chốt. Các mục `[CẦN DUYỆT]`/`[XÁC MINH]` của đặc tả gốc liên quan đến M9 đã chốt (mục 2), đã quyết ở ADR (mục 2.1) hoặc hoãn sang M11 (bảng dưới).

| Mã | Câu hỏi | Giao | Đề xuất BA / ảnh hưởng |
|---|---|---|---|
| Q-15 | **[XÁC MINH]** Tên và mẫu sổ quỹ (S3-HKD hay tên khác) | Kế toán, hoãn M11 | Chỉ ảnh hưởng tệp xuất (SS 0.2 mục 3, 572, 584); không chặn M9 |
| Q-22 | **[XÁC MINH]** Khoản thu khác (`OTHER_INCOME`) có tính vào doanh thu tính thuế không (SS 0.2 mục 6; RM M9-R6) | Kế toán, hoãn M11 | Phần M11 của AC-M9-18 chưa kiểm được; không chặn M9 |

Không còn câu hỏi nào chặn Dev M9.

### 13.1. Đã quyết, không còn mở
- Chủ dự án chốt 2026-10-28: Q-01 (DC-6), Q-02 (DC-2), Q-04 (DC-5), Q-05 (DC-7), Q-07 (DC-8), Q-08 (DC-9), Q-09 (DC-10), Q-10 (DC-11), Q-12 (DC-12), Q-13 (DC-13), Q-16 (DC-14), Q-17 (DC-15), Q-23 (DC-16).
- Architect quyết trong ADR-M9-0001: Q-03 (D-02), Q-06 (D-03), Q-11 (D-04), Q-14 (D-01), Q-18 (D-05), Q-19 (D-06), Q-20 (D-07), Q-24 (D-14).
- Hoãn (mục 13.2): Q-21 (M10).

### 13.2. Việc chuyển giao cho M10 và M11
| Cho | Việc |
|---|---|
| M10 | Q-21: xử lý sai lệch đối soát (`REFUND_CUSTOMER`, `RECORD_OTHER_INCOME`, DB 888) sinh `Expense`: chọn danh mục (cố định hay chọn), mã phiếu `PC`/`PT`, quyền (`reconciliation.manage` hay `cashbook.write`). Hoãn đến khi làm M10 |
| M11 | Q-10: hủy phiếu thuộc kỳ thuế đã chốt (`TaxData FINALIZED`, I-15): M9 hiện cho hủy mọi kỳ (BR-M9-30); M11 quyết cách xử lý (cảnh báo, tạo phiên bản mới, hay chặn) khi có cơ chế chốt kỳ |
| M11 | Q-12: xuất báo cáo sổ quỹ ra tệp (`kind = cashbook`, `tax.manage`), mẫu S3-HKD (Q-15), hành vi khi `EXPIRED` |
| M11 | Q-22: khoản thu khác có tính thuế không `[XÁC MINH]`; M11 đọc `Expense.status = ACTIVE` và cờ `is_tax_deductible` **của phiếu** (chụp lúc lập, ADR D-14), qua `ExpenseQuery.list_for_tax` (ADR 3.1); chi phí lấy từ bảng `Expense`, không lấy từ `txn_type` của sổ cái |
| M10 | Gọi `ExpenseService.post_expense(db, actor, spec, commit=False)` (ADR 3.1), cùng thứ tự khóa mục 7.4 của ADR; không tự ghi bảng `expenses` |

---

## 14. Truy vết

### 14.1. Tiêu chuẩn nghiệm thu RM 6.9.10 → AC
| Tiêu chuẩn RM 1008-1012 | AC phủ |
|---|---|
| 1. Chi 1.500.000 từ két 5.000.000: két 3.500.000, phiếu trong báo cáo, tồn đầu − chi = tồn cuối | AC-M9-16, 76 |
| 2. Chi quá số dư: `ACCOUNT_BALANCE_INSUFFICIENT`, không có phiếu và dòng sổ cái | AC-M9-20 (kèm 19, 21, 39) |
| 3. Phiếu thu 300.000 cộng đúng vào tài khoản, không vào doanh thu bán hàng ở M11 | AC-M9-18 (phần M11 BLOCKED đến khi có M11) |
| 4. ADMIN hủy phiếu chi 1.500.000: két 5.000.000, hai dòng sổ cái, `VOIDED`; hủy lần hai `EXPENSE_ALREADY_VOIDED` | AC-M9-59, 60, 61 |
| 5. Báo cáo một tháng: tồn đầu + thu − chi = `currentBalance` cuối kỳ | AC-M9-77, 84 |

### 14.2. BR → AC
| BR | AC |
|---|---|
| BR-M9-01 | AC-M9-01, 11, 17, 43, 45, 56, 63, 94, 108, 139 |
| BR-M9-02 | AC-M9-12, 27, 36, 56, 58, 69, 86 |
| BR-M9-03 | AC-M9-14, 44, 56, 70, 88, 109 |
| BR-M9-04 | AC-M9-16, 57, 89, 95, 102, 115, 121, 122, 123, 124, 125 |
| BR-M9-05 | AC-M9-02, 05, 06, 07, 15 |
| BR-M9-06 | AC-M9-03, 04, 13 |
| BR-M9-07 | AC-M9-08, 09, 10 |
| BR-M9-08 | AC-M9-07, 111, 112 |
| BR-M9-09 | AC-M9-01, 103, 118 |
| BR-M9-10 | AC-M9-16, 18 |
| BR-M9-11 | AC-M9-22, 23, 24, 33, 96 |
| BR-M9-12 | AC-M9-26, 28 |
| BR-M9-13 | AC-M9-19, 20, 21, 25, 39 |
| BR-M9-14 | AC-M9-20, 66, 101, 115 |
| BR-M9-15 | AC-M9-29, 30, 31, 32, 104 |
| BR-M9-16 | AC-M9-16, 18, 20, 46, 71, 114 |
| BR-M9-17 | AC-M9-47 |
| BR-M9-18 | AC-M9-16, 20, 42 |
| BR-M9-19 | AC-M9-38, 39, 40, 41, 48, 62, 72 |
| BR-M9-20 | AC-M9-34, 35, 36, 38, 49, 100 |
| BR-M9-21 | AC-M9-37 |
| BR-M9-22 | AC-M9-111, 113 (hủy phiếu: AC-M9-60) |
| BR-M9-23 | AC-M9-63 |
| BR-M9-24 | AC-M9-64, 105 |
| (không đánh BR riêng) `GET /expenses` bộ lọc `status`, `summary` | AC-M9-52, 119, 120 (BR-M9-33) |
| BR-M9-25 | AC-M9-59, 61, 62, 105 |
| BR-M9-26 | AC-M9-59, 60 |
| BR-M9-27 | AC-M9-65, 66, 67, 72 |
| BR-M9-28 | AC-M9-68, 116 |
| BR-M9-29 | AC-M9-60, 75 |
| BR-M9-30 | AC-M9-117 |
| BR-M9-31 | AC-M9-55, 73 |
| BR-M9-32 | AC-M9-74 |
| BR-M9-33 | AC-M9-50, 51, 52, 54, 55, 119, 120 |
| BR-M9-34 | AC-M9-86, 87, 89 |
| BR-M9-35 | AC-M9-51, 77, 78, 82, 126 |
| BR-M9-36 | AC-M9-76, 77, 78, 80, 81, 83, 107 |
| BR-M9-37 | AC-M9-73, 78, 79, 80, 91 |
| BR-M9-38 | AC-M9-54, 85, 107, 127 |
| BR-M9-39 | AC-M9-79, 83, 84 |
| BR-M9-40 | AC-M9-90 |
| BR-M9-41 | AC-M9-92, 93, 94, 95, 102, 110, 121, 125 |
| BR-M9-42 | AC-M9-49, 97, 98, 99, 100, 106, 137 |
| BR-M9-43 | AC-M9-02, 11, 103, 111, 118, 122, 139 |
| BR-M9-44 | AC-M9-124, 128, 129, 130, 131 |
| BR-M9-45 | AC-M9-132, 133, 134, 135 |
| BR-M9-46 | AC-M9-136, 137, 138 |

### 14.3. Mã lỗi → AC
`EXPENSE_AMOUNT_INVALID`: AC-M9-22, 23. `EXPENSE_TIME_OUT_OF_RANGE`: AC-M9-30, 31. `EXPENSE_CATEGORY_INACTIVE`: AC-M9-08. `EXPENSE_ALREADY_VOIDED`: AC-M9-61, 62, 106. `ACCOUNT_BALANCE_INSUFFICIENT`: AC-M9-20, 39, 41, 66, 72, 101. `ACCOUNT_CLOSED`: AC-M9-26, 68. `EXPENSE_CATEGORY_NAME_ALREADY_USED`: AC-M9-03, 13. `DUPLICATE_REQUEST`: AC-M9-35, 36. `STATE_CONFLICT`: AC-M9-74. `NOT_FOUND`: AC-M9-12, 27, 56, 69, 86. `PERMISSION_DENIED`: AC-M9-11, 43, 56, 63, 86, 89, 94, 121, 123, 124, 132, 133, 139. `SUBSCRIPTION_READ_ONLY`: AC-M9-14, 37, 44, 70, 109, 131. `DUPLICATE_REQUEST` (chuyển quỹ): AC-M9-128. `VALIDATION_FAILED`: AC-M9-05, 06, 24, 32, 33, 53, 64, 82, 127, 129, 130. `REPORT_RANGE_TOO_LARGE`: AC-M9-126. `AUTH_*`: AC-M9-43, 45, 108. HTTP 405: AC-M9-10, 47.

### 14.4. Bẫy từ báo cáo QA M7/M8 → AC
| Bẫy đã gặp | AC |
|---|---|
| Mất cập nhật số dư khi đồng thời (M8-BUG-01) | AC-M9-39, 40, 41, 62, 72 |
| Lộ số dư cho vai trò thấp qua thông báo lỗi (M8-BUG-02) và qua API khác (M1 `GET /accounts*`, chuyển quỹ, API phiếu) | AC-M9-16, 20, 57, 66, 89, 101, 102, 115, 123, 124 |
| Màn có mã nhưng thiếu đường vào (M8-UI-OBS-01); hàng M1 hiện sai quyền | AC-M9-92, 93, 94, 95, 125 |
| Idempotency `id` máy khách (phiếu thu chi và chuyển quỹ M1) | AC-M9-34, 35, 36, 38, 128 |
| Số liệu tiền sai kiểu/vượt cận gây `500`; ký tự điều khiển/bidi | AC-M9-23, 24, 129, 130 |
| Form mất trạng thái khi tiến trình bị thu hồi; tương phản số tiền | AC-M9-136, 137, 138 |
| Form M3/M8 lấy số dư để chọn tài khoản | AC-M9-132, 133, 134, 135 |
| Mất mạng sau khi máy chủ ghi | AC-M9-49, 100, 106 |
| Thuê bao `EXPIRED` cần bật `ENFORCE_SUBSCRIPTION_READ_ONLY` | AC-M9-14, 44, 70, 88, 109 |
| Ranh giới 00:00 giờ VN | AC-M9-51, 77, 78 |
| Quyền đổi giữa chừng (token cũ) | AC-M9-43, 108 |

### 14.5. Truy vết về tài liệu gốc
| Nội dung | Tài liệu |
|---|---|
| Danh mục, phiếu, hủy phiếu, báo cáo | SS 235 (BR-CASH-07); RM 957-1016; DB 581-608, 893 |
| Sổ cái, số dư, bất biến | SS 229-234; DB 196-214, 863 (I-05), 871 (I-13) |
| Nhật ký | SS 288 (BR-SEC-05); DB 766-785 |
| Chống lặp, giao dịch nguyên tử | SS 290 (BR-SEC-06), 409-415; RM 4.1, 4.2 |
| Múi giờ, tiền, tên trường | SS D2, D3, D18 |
| Thuê bao hết hạn | SS D14, 278 (BR-SUB-03); RM 4.3 |
| Quyền | SS 297-319, D5; RM 289-290, 345, 965 |

---

## 15. Thống kê tài liệu
- Ca sử dụng: UC-M9-01 đến UC-M9-05, UC-M9-07, UC-M9-08 (sửa kèm M1: số dư), UC-M9-09 (sửa kèm M1/M3/M8: ghi lặp, kiểu dữ liệu, chỉ đọc, danh sách tài khoản) có đầy đủ; UC-M9-06 (xuất báo cáo) ngoài phạm vi M9 (thuộc M11).
- Quy tắc nghiệp vụ: BR-M9-01 đến BR-M9-46 (46 quy tắc; BR-43..46 thêm ở bản 1.3, đặt trước BR-42 trong mục 8.6).
- Tiêu chí chấp nhận: AC-M9-01 đến AC-M9-139 (139 AC; AC-M9-111 đến 139 thêm sau bản 1.0, đặt cạnh UC liên quan, không đánh số theo thứ tự đọc). Kiểm tay vì BLOCKED trên emulator: AC-M9-100, 106, phần "đang tải" của AC-M9-110. AC-M9-136, 137 cần công cụ: thu hồi tiến trình (`adb shell am kill` hoặc "Không giữ hoạt động") và proxy chèn độ trễ lớn hơn thời gian chờ đọc; AC-M9-138 cần đo tương phản trên ảnh chụp. Chỉ kiểm được khi bật `ENFORCE_SUBSCRIPTION_READ_ONLY`: AC-M9-14, 37 (nhánh `EXPIRED`), 44, 70, 88, 109, 131. Phần M11 của AC-M9-18 BLOCKED đến khi có M11.
- Câu hỏi mở còn lại: 2 câu `[XÁC MINH]` hoãn M11: Q-15, Q-22. Chuyển giao (không phải câu hỏi của M9): Q-10, Q-12, M11; Q-21, M10 (mục 13.2). Cần Architect xác nhận khi ADR bản sửa 2 hoàn tất: tên endpoint/trường mới (DC-19..DC-23) và chỉ mục duy nhất một phần cho chuyển quỹ (DB, mục 12.2 dòng 25). Không còn câu hỏi chặn Dev M9.

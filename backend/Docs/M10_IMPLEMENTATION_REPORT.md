# BÁO CÁO TRIỂN KHAI MODULE M10 — ĐỐI SOÁT NGÂN HÀNG BẰNG NHẬP SAO KÊ

| Mục | Giá trị |
|---|---|
| Ngày | 2026-11-17 |
| Phạm vi | Backend M10 theo roadmap mục 6.10 và kế hoạch `M10_M11_IMPLEMENTATION_PLAN.md` (Bước 0 phần đối soát, Bước 4) |
| Trạng thái | Xong phần backend, đã commit lên nhánh `feature/m10-bank-reconciliation` (tách từ `main` tại `565af93`). Chưa áp dụng lên database `postax_seed` và container đang chạy |
| Kiểm thử | 32 test M10 qua. Cả bộ backend trừ `tests/ai`: 1.068 qua, 0 lỗi, chạy trên bản đã commit |

---

## 0. Phải đọc trước khi merge: đã có một bản M10 khác

Trên remote có nhánh `feature/m10` của tabao104 (hai commit ngày 03/11 và 05/11, "done m10, havent had manual test"), chưa merge vào `main`. Nhánh đó là một bản M10 **độc lập** với bản trong báo cáo này.

| | `feature/m10` (tabao104) | `feature/m10-bank-reconciliation` (bản này) |
|---|---|---|
| Backend | Khoảng 5.800 dòng trong `app/`, có mẫu cột riêng cho MB và VietinBank, `POST /reconciliation/rematch`, kiểm tra gói, giới hạn tải tệp | Khoảng 1.200 dòng trong `app/modules/reconciliation/`, một bộ dò cột chung, không có `rematch` |
| Test backend | Khoảng 40 tệp test | 3 tệp, 32 test |
| Android | Có đủ màn hình và test (khoảng 24.000 dòng), viết theo API của chính nhánh đó | Không có |
| Tách từ `main` | Tại `3f274de`, đang thiếu 23 commit của `main` | Tại `565af93`, là `main` mới nhất |

Hai bản **không merge chung được**: cùng viết lại `app/modules/reconciliation/`, cùng làm lại bảng `bank_transactions` và `reconciliations` bằng hai migration khác nhau, và kiểu dữ liệu trả về khác nhau dù đường dẫn API giống nhau. Nhóm phải chọn một bản. Vì app Android đã viết theo `feature/m10`, chọn bản này đồng nghĩa với việc sửa lại phần Android.

Hai việc khác cần biết khi merge:
* Migration của `feature/m10` mang mã `l6b8d0f2a4c6`, trùng với migration `l6b8d0f2a4c6_merge_m13_and_main_heads.py` đã có trên `main`. Nhánh đó phải đổi mã trước khi merge.
* Nhánh `feature/m11` (tabao104, đang làm) có 5 migration nối sau `b9d1f3a5c7e2`. Migration của bản này cũng nối từ đó (qua `c0e2a4b6d8f1`), nên khi cả hai vào `main` sẽ có hai head Alembic và cần một migration gộp. Mã migration của bản này đã đổi thành `m10a1b2c3d4e5` vì mã ban đầu trùng với `m7c9e1a3b5d7_m11_tax_rules.py` của `feature/m11`.

---

## 1. Module làm được gì

Chủ cửa hàng (ADMIN) tải tệp sao kê ngân hàng lên. Hệ thống đọc tệp, tìm mã chuyển khoản trong nội dung từng dòng tiền vào, so số tiền với đúng khoản thanh toán mang mã đó, rồi xếp mỗi dòng vào một kết quả.

| Kết quả | Khi nào | Hệ thống làm gì |
|---|---|---|
| `MATCHED` | Có mã, tiền về bằng số cần thu, khoản đang chờ | Xác nhận khoản thanh toán (`BANK_MATCH`), ghi 1 dòng sổ quỹ. Hóa đơn đủ 100% thì hoàn tất |
| `MANUAL_CONFIRMED` | Có mã, thu ngân đã xác nhận tay trước đó | Không ghi thêm sổ quỹ. Chỉ đánh dấu đã thấy tiền |
| `UNDERPAID` | Tiền về ít hơn số cần thu | Khoản thanh toán vẫn chờ. Chờ chủ xử lý |
| `OVERPAID` | Tiền về nhiều hơn | Xác nhận đúng số cần thu. Phần thừa chưa vào sổ, chờ chủ xử lý |
| `UNMATCHED` | Không có mã, đơn đã hết hạn hoặc đã hủy, mã đã được khớp bởi dòng khác, sai tài khoản | Không đổi gì. Chờ chủ xử lý |

Tiền ra (`DEBIT`) chỉ được lưu, không khớp. Nhập sao kê không bao giờ sửa số dư sổ quỹ; số dư in trên sao kê chỉ hiện ra để so sánh.

**Ví dụ.** Hóa đơn 379.000: khách trả 100.000 tiền mặt, còn 279.000 chờ chuyển khoản với mã `PT7K2M9XQA`.
* Sao kê có dòng tiền vào 279.000, nội dung `MBVCB.99. pt7k 2m9xqa khach chuyen`: kết quả `MATCHED`, hóa đơn hoàn tất, tài khoản ngân hàng trong sổ tăng 279.000.
* Dòng đó là 259.000: `UNDERPAID`, lệch −20.000, hóa đơn vẫn chờ.
* Dòng đó là 300.000: `OVERPAID`, sổ tăng đúng 279.000, còn 21.000 chờ xử lý.

### Xử lý sai lệch

Mỗi lần xử lý bắt buộc có ghi chú và sinh một dòng nhật ký.

| Hành động | Dùng cho | Tác dụng |
|---|---|---|
| `MATCH_TO_PAYMENT` | `UNMATCHED` | Chủ chọn khoản thanh toán; hệ thống so tiền và xử lý như khớp tự động |
| `COLLECT_REMAINDER` | `UNDERPAID`, hóa đơn còn chờ | Nhận số tiền đã về làm khoản chuyển khoản; phần thiếu thu bằng cách khác ở quầy |
| `RECORD_OTHER_INCOME` | mọi kết quả chưa xử lý | Lập phiếu thu khác (M9) cho phần tiền chưa giải thích, ghi vào sổ quỹ |
| `REFUND_CUSTOMER` | mọi kết quả chưa xử lý | Đánh dấu sẽ hoàn khách. Không ghi sổ, vì tiền này chưa từng vào sổ |
| `CLASSIFY_NON_REVENUE` | mọi kết quả chưa xử lý | Đánh dấu không phải doanh thu, bắt buộc chọn lý do. Không ghi sổ |

Riêng trường hợp thu ngân xác nhận tay 279.000 nhưng sao kê chỉ có 259.000 (`UNDERPAID`, lý do `MANUAL_CONFIRMED_SHORT`): chỉ cho `CLASSIFY_NON_REVENUE`, vì 279.000 đã nằm trong sổ quỹ và mọi hành động ghi sổ khác sẽ đếm tiền hai lần. Khoản này vẫn nằm trong danh sách "chưa thấy tiền về".

### Rà soát xác nhận thủ công

Khoản thu ngân bấm "đã nhận" quá 48 giờ (cấu hình `manual_confirm_review_hours`) mà chưa có dòng sao kê nào chứng minh tiền về thì hiện trong `GET /reconciliation/unverified-payments`, kèm người xác nhận và số giờ đã chờ.

---

## 2. API (bàn giao cho đội Android)

Tiền tố `/api/v1`. Mọi API cần cờ `reconciliation.manage` (chỉ ADMIN). API ghi bị chặn khi gói hết hạn.

| Phương thức, đường dẫn | Nội dung |
|---|---|
| `POST /reconciliation/imports` | multipart: `file`, `import_batch_id` (UUID do app sinh), `account_id`, `mapping?` (chuỗi JSON), `dry_run` (mặc định `true`) |
| `GET /reconciliation/import-mapping?account_id=` | Cấu hình cột đã lưu, hoặc `null` |
| `PUT /reconciliation/import-mapping` | `{account_id, mapping}` |
| `POST /bank-transactions` | Nhập tay một dòng: `{id, account_id, transaction_time, amount, transaction_type, description?}`. 201 mới, 200 gửi lại |
| `GET /bank-transactions` | Mọi dòng đã nhập (cả tiền ra). Lọc: `account_id`, `transaction_type`, `from`, `to`, `import_batch_id`, `q`, `limit`, `cursor` |
| `GET /reconciliation` | Chỉ tiền vào có kết quả. Lọc: `account_id`, `result`, `processing_status`, `from`, `to`, `limit`, `cursor` |
| `GET /reconciliation/{id}` | Chi tiết, khoản thanh toán liên quan, `suggestions`, `allowed_actions` |
| `POST /reconciliation/{id}/resolve` | `{action, note, payment_id?, category_id?, non_revenue_reason?}` |
| `GET /reconciliation/unverified-payments` | Khoản xác nhận tay quá hạn chưa thấy tiền; có `total`, `total_amount` |
| `GET /reconciliation/dashboard?from=&to=` | Đếm theo kết quả, tiền chờ xử lý, số dư sổ sách so với số dư theo sao kê của từng tài khoản |

**Luồng nhập trên app:**
1. Gọi `imports` với `dry_run=true`, không gửi `mapping`.
2. Nếu nhận `IMPORT_MAPPING_REQUIRED`: `details.preview` chứa 15 dòng đầu của tệp. App cho chủ chọn cột rồi gọi lại kèm `mapping`.
3. Hiện màn xem trước từ kết quả trả về.
4. Chủ bấm ghi: gọi lại với `dry_run=false` và **cùng** `import_batch_id`. Mất mạng thì gửi lại y nguyên, máy chủ trả đúng kết quả cũ.

`mapping`: `{header_row, date, description, credit?, debit?, amount?, balance?, reference?}`. `header_row` là số dòng tiêu đề trong tệp (từ 1). Các trường còn lại là chỉ số cột từ 0. Phải có `credit` hoặc `amount` (một cột số tiền có dấu).

**Một kiểu dữ liệu dùng chung:** hai API danh sách, API chi tiết, `resolve` và `POST /bank-transactions` đều trả dòng ngân hàng kèm trường `reconciliation` (rỗng với tiền ra). API chi tiết có thêm `payment`, `suggestions`, `allowed_actions`. App nên dựng nút hành động từ `allowed_actions`, không tự suy luật.

**Mã lỗi:** `IMPORT_FILE_INVALID` (422, `details.reason`), `IMPORT_FILE_TOO_LARGE` (413), `IMPORT_MAPPING_REQUIRED` (422), `IMPORT_ACCOUNT_NOT_BANK` (422), `RECONCILIATION_ALREADY_RESOLVED` (409), `RESOLUTION_NOT_ALLOWED` (422, `details.allowed_actions`), `PAYMENT_NOT_PENDING` (409), `DUPLICATE_REQUEST` (409), `VALIDATION_FAILED` (400: thiếu `note`, `payment_id`, `category_id` hoặc `non_revenue_reason`).

**Thay đổi ở API đã có:** `confirmation_source` của khoản thanh toán trong hóa đơn có thêm giá trị `BANK_MATCH`.

**API đã gỡ:** `POST /webhooks/sepay`, `GET /reconciliation/ledgers`, `GET /reconciliation/exceptions`, `POST /reconciliation/exceptions/{id}/resolve`.

---

## 3. Quyết định khi triển khai

| Mã | Quyết định | Lý do |
|---|---|---|
| D-M10-01 | `IGNORE` của spec đổi thành `CLASSIFY_NON_REVENUE` kèm lý do: `OWNER_CAPITAL`, `LOAN`, `INTERNAL_TRANSFER`, `SUPPLIER_REFUND`, `ALREADY_RECORDED`, `OTHER` | Theo kế hoạch M10+M11 mục 5: cuối kỳ cần biết khoản nào không phải doanh thu. `ALREADY_RECORDED` là lý do mới, dùng khi tiền đã vào sổ bằng chứng từ khác |
| D-M10-02 | Xem trước chạy đúng đường ghi thật rồi hủy giao dịch | Kết quả dự kiến luôn bằng kết quả ghi, không phải viết hai lần logic khớp |
| D-M10-03 `[NHÁP]` | Dòng lỗi (sai ngày, sai số tiền) bị bỏ qua khi ghi và được báo trong `invalid_rows`; không từ chối cả tệp | Sao kê ngân hàng thường có dòng tổng cộng, ghi chú. Roadmap để ngỏ điểm này ở nghiệm thu 8 |
| D-M10-04 | Không có cột `status` trên `bank_transactions`; trạng thái lấy từ `reconciliations` | Một nguồn sự thật. Khác spec: lọc theo `result`, `processing_status` thay cho `status` |
| D-M10-05 `[NHÁP]` | `COLLECT_REMAINDER` hạ số tiền của khoản đang chờ xuống số đã nhận rồi xác nhận, thay vì hủy khoản cũ và tạo khoản mới | Cùng kết quả sổ sách, ít bước hơn. Số tiền gốc nằm trong nhật ký |
| D-M10-06 | Kết quả nhập của mỗi `import_batch_id` lưu trong nhật ký thao tác | Trả lại đúng kết quả cũ khi gửi lại mà không cần bảng mới |
| D-M10-07 | `UNMATCHED` vẫn lưu `payment_id`, `invoice_id` khi mã trỏ tới khoản đã hết hạn | Chủ mở được hóa đơn liên quan. Spec ghi "null khi UNMATCHED" |
| D-M10-08 | Thêm cột `batch_seq` và `reconciliations.expense_id`, `non_revenue_reason` | `batch_seq` xếp thứ tự các dòng cùng thời điểm (sao kê chỉ có ngày) để lấy đúng số dư cuối. `expense_id` nối dòng ngân hàng với phiếu thu đã lập |
| D-M10-09 | Mỗi cửa hàng chỉ chạy một lần nhập tại một thời điểm | Tránh hai lần nhập khóa chéo hóa đơn của nhau |

---

## 4. Thay đổi mã nguồn

| Tệp | Thay đổi |
|---|---|
| `app/modules/reconciliation/statement.py` (mới) | Đọc xlsx/csv, dò cột theo tiêu đề tiếng Việt và tiếng Anh, đọc ngày và số tiền, sinh mã chống trùng. Không đụng database |
| `app/modules/reconciliation/service.py` (viết lại) | Nhập, khớp, xử lý sai lệch, danh sách, tổng quan |
| `app/modules/reconciliation/{schemas,controller}.py` (viết lại) | 10 endpoint ở mục 2 |
| `app/db/models/bank.py`, `ledger.py` | `BankTransaction`, `Reconciliation` theo lược đồ mới; xóa `ReconciliationException` |
| `app/db/enum.py` | Enum đối soát; `ConfirmationSource.BANK_MATCH` |
| `migrations/versions/m10a1b2c3d4e5_m10_bank_reconciliation.py` (mới) | Thay 3 bảng cũ bằng 2 bảng mới |
| `app/modules/webhooks/` (xóa), `app/server.py`, `app/core/{config,security}.py`, `docker-compose.yml`, `.env.example` | Gỡ webhook SePay không xác thực và khóa mặc định |
| `requirements.txt` | Thêm `openpyxl` (đọc xlsx) và `defusedxml` (chặn tệp XML độc hại) |
| `tests/reconciliation/` | Xóa test cũ; thêm `test_m10_statement.py`, `test_m10_reconciliation.py`, `m10_helpers.py` |

Dùng lại, không viết mới: `confirm_into_ledger`, `finish_if_paid`, `expire_invoice_if_due`, `load_invoice` của M5; `ExpenseService.post_expense` của M9; `audit`, `post_transaction`, cursor của `app/core`.

**Migration.** Ba bảng cũ chỉ từng được ghi bởi webhook SePay không xác thực, nên dòng nào cũng không gắn cửa hàng. Migration xóa các dòng đó cùng bảng. Nếu gặp dòng có `store_id` thì migration dừng và không đổi gì. Trên `postax_db` đã xóa 3 dòng giao dịch và 2 dòng ngoại lệ, đều do test cũ sinh ra ngày 03/11.

---

## 5. Kiểm thử

Chạy trên một bản checkout sạch của nhánh (không lẫn phần M13 đang làm dở), database `postax_db`:

| Lượt chạy | Kết quả |
|---|---|
| `pytest tests/reconciliation` | 32 qua (20 test đọc tệp sao kê, 12 test API) trong 38 giây |
| `pytest tests --ignore=tests/ai` | 1.068 qua, 0 lỗi, 4 test `perf` bị loại theo cấu hình, trong 17 phút 32 giây |

`tests/ai` không chạy, vì có thể gọi Gemini thật; M10 không sửa tệp nào của module AI.

Đối chiếu tiêu chuẩn nghiệm thu của roadmap 6.10:

| # | Nội dung | Kết quả |
|---|---|---|
| 1 | Khớp đủ, mã viết thường và có khoảng trắng, đúng 1 dòng sổ quỹ | Đạt |
| 2 | Chuyển thiếu, chuyển thừa | Đạt |
| 3 | Đã xác nhận tay rồi mới nhập sao kê: không thêm sổ quỹ | Đạt |
| 4 | Tiền về sau khi đơn hết hạn: đơn không sống lại | Đạt |
| 5 | Mã của đơn này, số tiền của đơn kia: không khớp nhầm | Đạt |
| 6 | Nhập lại cùng tệp không sinh dòng trùng | Đạt |
| 7 | Xem trước không ghi gì | Đạt |
| 8 | Dòng sai ngày nằm trong `invalid_rows` | Đạt, theo D-M10-03 |
| 9 | Số dư theo sao kê hiện ra, số dư sổ sách không đổi | Đạt |
| 10 | MANAGER, STAFF bị `PERMISSION_DENIED` | Đạt. Vế "gói BASIC → `ENTITLEMENT_REQUIRED`" chưa làm được vì M12 chưa có gói |
| 11 | Khoản xác nhận tay quá 48 giờ hiện trong danh sách | Đạt |
| 12 | Xử lý hai lần → `RECONCILIATION_ALREADY_RESOLVED`; có nhật ký | Đạt |

---

## 6. Chưa làm và giới hạn đã biết

**Chưa làm:**
* `POST /reconciliation/rematch`. Mỗi dòng tiền vào đã được khớp ngay khi nhập, và không có tình huống nào khiến chạy lại cho kết quả khác.
* `MATCH_TO_PAYMENT` cho phần thừa của `OVERPAID` (gán phần thừa cho đơn khác). Một dòng ngân hàng hiện chỉ nối được với một khoản thanh toán.
* Kiểm tra tính năng `BANK_RECONCILIATION` theo gói: chờ M12.
* Bảng đối chiếu nguồn thu theo kỳ: thuộc Bước 5 của kế hoạch, làm sau M11.
* Mẫu cột riêng cho từng ngân hàng. Hiện có một bộ dò chung theo tên cột; tệp nào không dò được thì chủ tự chọn cột.
* Tệp `.xls` (Excel đời cũ), PDF, ảnh.

**Giới hạn:**
* Bộ dò cột và bộ đọc ngày, số tiền mới được kiểm bằng tệp tự dựng. **Chưa thử với tệp sao kê thật của ngân hàng nào.**
* Hóa đơn chờ thanh toán mặc định hết hạn sau 15 phút. Vì vậy khi nhập sao kê cuối ngày, hầu hết dòng sẽ ra `MANUAL_CONFIRMED` (thu ngân đã xác nhận tay) hoặc `UNMATCHED / EXPIRED_PAYMENT`. `MATCHED` và `UNDERPAID` chỉ xuất hiện khi nhập trong lúc đơn còn chờ. Đây là hệ quả của thiết kế nhập tệp, không phải lỗi.
* Phân loại "không phải doanh thu" và "hoàn khách" không ghi sổ quỹ. Số dư sổ sách sẽ lệch so với ngân hàng đúng bằng các khoản này, cho tới khi chủ điều chỉnh quỹ. Đề xuất ghi một dòng sổ quỹ cho các khoản này vẫn đang chờ quyết định.
* Sao kê chỉ có ngày, gồm đúng một ngày, không có cột số tham chiếu: không suy ra được thứ tự dòng, hệ thống coi như dòng cũ nằm trên.
* Hai lần chuyển thiếu cho cùng một mã không được cộng dồn; mỗi dòng là một `UNDERPAID` riêng.
* Chưa có test chạy đồng thời (hai lần nhập, hoặc nhập trong lúc quầy xác nhận tay).

**Ngoài phạm vi nhưng cần biết:** module thuế cũ (`/tax/calculate`, `/tax/declarations`) vẫn không yêu cầu đăng nhập. Phần này thuộc M11.

---

## 7. Việc cần làm để chạy thật

1. Dựng lại container backend để có thư viện mới và chạy migration: `docker compose up -d --build backend`. Migration sẽ chạy trên database mà `POSTAX_DB` đang trỏ tới (hiện là `postax_seed`, ba bảng cũ ở đó đang rỗng).
2. Migration M10 nối sau `c0e2a4b6d8f1_m13_unaccent_extension.py`. Tệp đó thuộc phần M13 đang làm dở và đã được đưa vào nhánh này bằng một commit riêng (`00b988e`) để chuỗi Alembic liền mạch. Khi commit M13, tệp đó sẽ xuất hiện ở cả hai nhánh với cùng nội dung.
3. Lấy 2 đến 3 tệp sao kê thật (xlsx tải từ app ngân hàng) để thử bộ dò cột.

---

## 8. Bổ sung 2026-12-07: sửa lỗi review và nối M10 với các module khác

Rà soát lại trên `main` (67b21ad) trước khi viết báo cáo. Sơ đồ luồng chi tiết của module (5 trang: tổng quan và liên kết
module, nhập sao kê, thuật toán khớp, xử lý sai lệch, rà soát và nối sang thuế) nằm ở `Docs/diagrams/M10_LUONG_XU_LY.drawio`.

### 8.1. Sửa trong M10

| Lỗi | Sửa | Test |
|---|---|---|
| Tiêu đề tiếng Anh `No.` (số thứ tự) bị dò thành cột tiền ra vì `fold("No.") == fold("Nợ")` | `statement.py`: alias một từ `no` / `co` chỉ khớp khi tiêu đề gốc có chữ `nợ` / `có` (có dấu) | `test_english_row_number_column_is_not_the_debit_column` |
| `allowed_actions` vẫn trả `COLLECT_REMAINDER` sau khi hóa đơn hết hạn, app hiện nút rồi nhận 409 | `_remainder_collectable`: chỉ đưa `COLLECT_REMAINDER` khi hóa đơn còn chờ và khoản còn `PENDING`; chọn sai thì 422 `RESOLUTION_NOT_ALLOWED` kèm `allowed_actions` (app đã xử lý mã này) | `test_collect_remainder_is_offered_only_while_the_invoice_waits` |
| Chưa kiểm gói `BANK_RECONCILIATION` (nghiệm thu 10, vế gói) | `controller.py`: cờ `reconciliation.manage` trước, rồi `ensure_feature("BANK_RECONCILIATION")`; `entitlements.KNOWN_FEATURES` thêm tính năng này (M12 vẫn cấp mọi tính năng cho tới khi có gói) | `test_plan_without_bank_reconciliation_is_refused_after_the_permission_check` |

### 8.2. Mã nguồn nối M10 với module khác

| Hướng | Tệp | Nội dung |
|---|---|---|
| M10 → M11, bảng đối chiếu | `app/modules/reconciliation/review.py` (mới) | Phần M10 **xuất** cho module khác, chỉ đọc, không import service: `SEEN_RESULTS`, `seen_on_statement()`, `open_amount_sql()`, `unresolved_bank_lines()`, `unverified_manual_payments()`, `unclassified_other_income()`. `service.py` dùng lại các hàm này thay vì bản riêng |
| M11 ← M10 | `app/modules/tax/service/warnings.py` `reconciliation_warnings()` | Tờ khai (xem trước và tạo nháp) có thêm 3 cảnh báo mức `WARNING`, không chặn, không đổi số (BR-TAX-04, BR-REC-09): `BANK_LINES_UNRESOLVED`, `MANUAL_PAYMENTS_UNVERIFIED`, `OTHER_INCOME_UNCLASSIFIED`, mỗi cái có `params {count, amount}`. Nhãn tiếng Việt trong `warning_labels.py` |
| M9 ← kế hoạch M10+M11 mục 5 | `expense_categories.tax_category_code` (migration `x8b0d2f4a6c8`), `expenses/schemas.py`, `categories.py` | Danh mục `OTHER_INCOME` gắn được nhóm thuế (`tax_categories.id`, ví dụ `DISTRIBUTION_GOODS`); danh mục `EXPENSE` bị từ chối (400 `VALIDATION_FAILED`); mã nhóm không có → 422 `TAX_CATEGORY_UNKNOWN`. Chưa seed danh mục hệ thống "Bán hàng ngoài POS": chủ cửa hàng tự tạo và gắn nhóm |
| M11 ← M9/M10 | `tax/collector/revenue.py`, `window.py`, `digest.py`, `books_revenue.py`, `books/s1a.py`, `revenue_blocks.py` | Phiếu thu khác `ACTIVE` của danh mục có nhóm thuế được **cộng vào doanh thu** của nhóm đó theo `expense_time` (kế hoạch 6.2, T7); không giảm VAT. Sổ S1a và các khối doanh thu có dòng "Thu khác …". `inputs_hash` có thêm digest `other_income` (khóa gồm mã nhóm thuế), nên bản nháp đã chốt trước ngày này sẽ báo `source_changed` một lần |
| M10 ↔ M11 | `app/modules/reconciliation/bridge.py` (mới), `GET /reconciliation/period-bridge?period=2026-Q3` | Bảng đối chiếu nguồn thu của kỳ (kế hoạch 6.3), theo từng tài khoản ngân hàng và tổng: tiền vào = đã khớp hóa đơn + thu khác + không phải doanh thu (theo lý do) + hoàn khách + chưa xử lý; chuyển khoản theo hóa đơn hoàn tất trong kỳ: đã thấy / chưa thấy trên sao kê; độ phủ (ngày không có dòng, lần nhập gần nhất); `declared_revenue` lấy từ collector M11; `unclassified_other_income`, `unverified_manual_payments` |

Ví dụ: hóa đơn 379.000 (100.000 tiền mặt + 279.000 VietQR), sao kê có 279.000 đúng mã, 100.000 không mã, tiền ra 50.000; chủ
ghi 100.000 là thu khác vào danh mục chưa gắn nhóm thuế. Bảng đối chiếu quý: tiền vào 379.000 = 279.000 đã khớp + 100.000
thu khác; `declared_revenue` 379.000, `unclassified_other_income` 100.000. Gắn nhóm `DISTRIBUTION_GOODS` cho danh mục:
`declared_revenue` 479.000, cảnh báo `OTHER_INCOME_UNCLASSIFIED` biến mất.

Test đi kèm: 4 test ghim head Alembic (`test_tax_filing_migration.py`, 3 test `einvoice/*_migration.py`) chuyển sang `x8b0d2f4a6c8`; test phiếu thu khác lùi ngày bằng `UPDATE expenses.expense_time` như helper chung của `tests/tax`, vì M9 chỉ cho lùi 30 ngày (`EXPENSE_TIME_OUT_OF_RANGE`).

Chưa làm, giữ nguyên quyết định cũ: `rematch`, gán phần thừa `OVERPAID` sang đơn khác, mẫu cột theo từng ngân hàng.
Webhook SePay: xem mục 9.

### 8.3. Android cần sửa

| Việc | Chi tiết |
|---|---|
| Mã lỗi mới của mọi API M10 | 403 `ENTITLEMENT_REQUIRED` (`details.feature = "BANK_RECONCILIATION"`) khi gói không có tính năng; xử lý như `PERMISSION_DENIED` nhưng thông điệp "gói chưa có tính năng" |
| `COLLECT_REMAINDER` có thể biến mất khỏi `allowed_actions` | Khi hóa đơn của dòng `UNDERPAID` đã hết hạn. App đã dựng nút từ `allowed_actions` nên không phải đổi; chỉ cần tải lại chi tiết khi nhận 422 `RESOLUTION_NOT_ALLOWED` (đã có) |
| Danh mục thu chi (M9) | `CategoryOut` thêm `tax_category_code` (null với danh mục chi). `POST /expense-categories` và `PATCH /expense-categories/{id}` nhận `tax_category_code` (chỉ loại `OTHER_INCOME`). Màn tạo/sửa danh mục thu khác nên có ô chọn nhóm thuế; màn chọn danh mục khi `RECORD_OTHER_INCOME` nên hiện danh mục chưa gắn nhóm kèm ghi chú "chưa vào doanh thu kê khai" |
| Tờ khai thuế (M11) | 3 mã cảnh báo mới `BANK_LINES_UNRESOLVED`, `MANUAL_PAYMENTS_UNVERIFIED`, `OTHER_INCOME_UNCLASSIFIED` với `params.count`, `params.amount`; bấm vào nên mở màn Đối soát (tab cần xử lý / chưa thấy tiền về) hoặc danh mục thu chi |
| API mới `GET /reconciliation/period-bridge?period=YYYY-Qn` | Response `PeriodBridge` (xem `schemas.py`): dùng cho màn "đối chiếu kỳ" trước khi chốt tờ khai. Chưa bắt buộc cho V1 |
| Còn thiếu so với roadmap 6.10 mục 8 (không đổi hợp đồng API) | nhập tay giao dịch (`POST /bank-transactions`), nhận tệp chia sẻ từ app khác, màn chọn cột theo `details.preview` khi `IMPORT_MAPPING_REQUIRED` (app đang luôn gửi `mapping`), mở hóa đơn từ danh sách chưa thấy tiền về, hiện "lần nhập gần nhất" ở tổng quan |

## 9. Bổ sung: webhook biến động số dư SePay (nguồn dữ liệu thứ ba)

Đưa commit `24e07e0` của nhánh `feature/sepay-sandbox` lên main (nhánh `feature/m10-sepay-webhook`). Webhook đi vào
đúng luồng khớp của nhập sao kê qua `ReconciliationService.record_provider_line`: cùng khóa ghi theo cửa hàng
(`_lock_store`), cùng chống trùng theo (tài khoản, `R:<referenceCode>`), cùng `_reconcile_new` (xác nhận khoản chuyển
khoản theo mã `PT...`, ghi sổ quỹ, hoàn tất hóa đơn khi đủ tiền). Dòng ghi với `data_source = 'WEBHOOK'`.

| Hạng mục | Nội dung |
|---|---|
| API SePay gọi | `POST /api/v1/webhooks/bank/sepay/{store_key}`, tiêu đề `Authorization: Apikey <khóa>`; trả đúng `{"success": true}` (không bọc envelope). Khóa sai 401, số tài khoản lạ 404, cùng mã giao dịch khác số tiền 409 |
| API vận hành | `GET/POST/DELETE /api/v1/reconciliation/webhooks/sepay`: xem cấu hình, bật hoặc đổi khóa (khóa chỉ trả một lần), tắt. Do **đội triển khai** dùng khi kết nối SePay cho cửa hàng (Swagger hoặc `tools/sepay_sandbox.py`); chủ hộ không cấu hình SePay và ứng dụng không có màn cho việc này |
| Thông báo | Dòng webhook cần xử lý (không khớp, thiếu, thừa) gửi `BANK_TRANSFER_REVIEW` (`entity_type = bank_transaction`) cho người có `reconciliation.manage`; SePay gửi lại không tạo thông báo thứ hai |
| Gói dịch vụ | Cả hai nhóm API cần tính năng `BANK_RECONCILIATION` như nhập sao kê; webhook của cửa hàng không có tính năng nhận 403 và không ghi gì |
| Migration | `y1a3c5e7b9d2` (bảng `bank_webhooks`), nối sau `x8b0d2f4a6c8`; đổi mã so với `m10b2c3d4e5f6` ở nhánh cũ. 4 test ghim head Alembic chuyển sang `y1a3c5e7b9d2` |
| Gộp với main | `server.py` (router mới, bỏ envelope cho `/api/v1/webhooks/`), `reconciliation/service.py` (giữ `_remainder_collectable` của mục 8 và thêm `_lock_store`) |
| Test | `tests/reconciliation/test_m10_webhook.py`: 12 test (thêm test chặn theo gói và test thông báo) |
| Công cụ thử | `backend/tools/sepay_sandbox.py` (setup / invoice / status với SePay Test mode) |

**Mô hình triển khai.** Bên phát triển ký hợp tác với SePay và kết nối SePay cho từng cửa hàng khi triển khai (giống
các phần mềm POS thương mại); chủ hộ và nhân viên không thao tác gì với SePay. Đội triển khai bật webhook bằng
`POST /reconciliation/webhooks/sepay`, rồi trên my.sepay.vn → Webhooks đặt URL = tên miền công khai của backend +
`url_path`, kiểu xác thực API Key với khóa vừa nhận.

**Giới hạn (phạm vi đồ án: một cửa hàng).** API vận hành đang được bảo vệ bằng quyền `reconciliation.manage` của cửa
hàng: đủ cho một cửa hàng do chính đội phát triển vận hành. Khi triển khai cho nhiều cửa hàng cần chuyển nó sang công cụ
quản trị nội bộ (như `tax/einvoice/admin_cli.py`), hoặc dùng một webhook chung cho cả nền tảng nếu gói hợp tác SePay
cho phép một tài khoản quản lý tài khoản ngân hàng của nhiều khách.

**Android:** không cần sửa. Endpoint mới không được ứng dụng gọi; `data_source = "WEBHOOK"` là giá trị chuỗi mới mà DTO
nhận dạng `String`; màn chi tiết hóa đơn (nơi hiện QR) tự hỏi lại trạng thái mỗi 4 giây nên thấy hóa đơn tự hoàn tất;
thông báo `BANK_TRANSFER_REVIEW` đã có đường mở màn Đối soát. Tùy chọn: hiện nhãn nguồn (SePay / Sao kê / Nhập tay)
trên dòng đối soát.

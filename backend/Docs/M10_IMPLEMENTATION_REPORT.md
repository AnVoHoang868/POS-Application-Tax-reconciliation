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

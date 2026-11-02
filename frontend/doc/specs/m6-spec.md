# M6 — Bảo hành và tra cứu serial: Spec đầy đủ

- Phiên bản: 1.1 (BA, 2026-10-30). Cập nhật theo review bảo mật/mã và quyết định mới của chủ dự án 2026-10-30: chốt Q-M6-02 (khách xóa mềm: che SĐT, không gộp khi tìm theo SĐT, DC-M6-9); giới hạn tần suất 429 (BR-M6-24); danh sách không lưu qua thu hồi tiến trình (8.3); xóa bộ nhớ đệm khi đăng xuất (BR-M6-25); dòng tóm tắt ổn định (BR-M6-26); ảnh chia sẻ khớp thời điểm tải (BR-M6-22); quyền camera khi Back (AC-M6-60); đồng thời (AC-M6-64); chỉ mục `CONCURRENTLY` (6.7). Phiên bản 1.0 là bản đầu. Chưa có mã M6; tài liệu là đầu vào cho Dev, UI Designer, QA.
- Nguồn: `SYSTEM_SPECIFICATION.md` (SS), `PROJECT_MODULES_ROADMAP.md` (RM, mục 6.6 là M6), `DATABASE_SPECIFICATION.md` (DB), `AGENT_FRONTEND.md` (AF). Số dòng trích theo bản hiện hành trên nhánh `feature/m6`.
- Quy ước nhãn: **[ĐÃ CHỐT 2026-10-30]** = quyết định của chủ dự án (thay cho nhãn `[NHÁP]` ở RM 775, 805). **[ĐỀ XUẤT]** = BA đề xuất mặc định, chờ xác nhận ở mục 13. Không có nhãn khác.
- Tên trường API theo `snake_case` (D18, RM 4.7). Ngày theo giờ Việt Nam (`Asia/Ho_Chi_Minh`, D3), viết tắt "giờ VN". Thời điểm trong API là ISO-8601 UTC.
- Tài liệu QA đã có (đầu vào rút ca kiểm thử): `frontend/doc/test/m6-test-plan.md`, `REPORT-M6-20261028.md`, `api/m6/`. Bài học áp dụng từ `REPORT-M9-RERUN-20261029.md`, `REPORT-M8-RERUN-20261028.md`: ngày cực đoan không được 500; màn có mã nhưng phải có đường vào; ranh giới 00:00 giờ VN; cách ly cửa hàng (404); không lộ giá vốn, giá nhập; lỗi mạng có "Thử lại"; tìm kiếm hoa thường.

---

## 1. Mục tiêu và phạm vi

### 1.1. Làm
1. Tra cứu một máy đã bán theo **serial/IMEI**, **số điện thoại khách** hoặc **mã hóa đơn** (RM 761).
2. Danh sách máy theo trạng thái bảo hành (ba tab `ACTIVE`, `EXPIRING`, `EXPIRED`), có phân trang và lọc theo ngày bán.
3. Xem chi tiết một thiết bị đã bán: sản phẩm, serial, khách, ngày mua, hạn bảo hành, trạng thái, hóa đơn gốc.
4. Chia sẻ thông tin bảo hành dạng ảnh (chỉ phía ứng dụng, không có API riêng).

### 1.2. Không làm
- Phiếu tiếp nhận sửa chữa, theo dõi sửa chữa, in phiếu bảo hành bằng máy in `[HOÃN]` (RM 762). Nếu cần sau này là module mới (RM 805).
- Mọi thao tác ghi: M6 chỉ đọc `InvoiceDetail`, `Invoice`, `Product`, `Customer`. Không tạo bảng, không đổi lược đồ dữ liệu, không ghi `OperationHistory`, không có idempotency (không có thao tác ghi).
- Sửa serial, sửa hạn bảo hành, gia hạn bảo hành, đổi trạng thái thủ công.
- Tìm theo tên khách, tìm gần đúng/chứa chuỗi (chỉ khớp chính xác, xem BR-M6-09..11).
- Bán lại hoặc trả máy từ màn M6 (thuộc M5, M8).
- Đệm ngoại tuyến bằng Room: M6 chỉ dùng khi có mạng (trạng thái tính lúc truy vấn, BR-M6-21).

### 1.3. Phụ thuộc
- M5: tạo `InvoiceDetail` có `serial_number`, `warranty_days`, `warranty_start_date`, `warranty_end_date` (cuối ngày giờ VN `23:59:59+07`, `backend/app/modules/pos/lifecycle.py::warranty_end` và `complete_invoice`, M5-R5, RM 671).
- M8: `InvoiceDetail.returned_quantity` (RM 885, M8-R1; `backend/app/modules/returns/apply.py`).
- M4: `Customer` (`name`, `phone`, `is_deleted`), chuẩn hóa SĐT `customers/schemas.py::normalize_phone` (`0981234567`, `+84981234567`, `84981234567` là một số; RM 645).
- M12: thuê bao (chỉ đọc vẫn dùng được, mục 3.3).

### 1.4. Hiện trạng (đã kiểm)
- Backend chưa có module `warranty`, không có route `/warranty*` (QA M6: 80 đường dẫn, không có đường nào; mọi vai trò nhận 404).
- Frontend: `ui/feature/warranty/WarrantyScreen.kt` là hàm rỗng; `AppFeature.WARRANTY` (cờ `SALE_CREATE`, `domain/model/UserRole.kt:32`) và hàng menu Thêm đã có (`ui/feature/more/components/MoreMenuEntries.kt:160`, chuỗi `nav_warranty`, `more_warranty_desc`, sự kiện `OnNavigateToWarranty`). Đường vào đã có, màn đích trống (M6-BUG-02). Không có tab thanh dưới cho Bảo hành trong mã.
- Chỉ mục có sẵn: `ix_invoice_details_product_serial (product_id, serial_number)`, `ix_invoices_store_completed (store_id, completed_at)`, `ix_invoices_store_customer`, `uq_invoices_store_code (store_id, invoice_code)`, `uq_customers_store_phone (store_id, phone)` một phần (chưa xóa, phone khác null).
- M5 phân biệt hoa thường khi bán serial: `sn-889922` bán được khi `SN-889922` đã bán; serial 120 và 300 ký tự bị `400`; cột `serial_number` là `String(100)`; sản phẩm không `track_warranty` vẫn nhận serial (QA M6).

---

## 2. Quyết định đã chốt 2026-10-30

| Mã | Nội dung | Trạng thái |
|---|---|---|
| DC-M6-1 | Mọi vai trò có `sale.create` (kể cả STAFF) tra cứu **toàn bộ máy đã bán của cửa hàng**, không chỉ hóa đơn do mình lập. **Ngoại lệ có chủ ý** so với quy tắc M5 "STAFF chỉ thấy hóa đơn của mình" (RM 645, 732); cùng tinh thần ngoại lệ lịch sử mua của khách ở M4 (RM 645, 596). Ngoại lệ chỉ áp cho ba endpoint M6; `/pos/invoices*` giữ nguyên quy tắc cũ | **ĐÃ CHỐT 2026-10-30** (thay RM 768 "đã chốt" chung chung) |
| DC-M6-2 | Tìm serial **không phân biệt hoa thường**, khớp chính xác sau khi cắt khoảng trắng đầu cuối. Nhiều kết quả (trùng chữ thường giữa hai sản phẩm, hoặc cùng serial bán lại sau khi trả) thì trả tất cả, **ngày bán mới nhất trước**. SĐT chuẩn hóa `0912…`, `+84912…`, `84912…` là một số. Mã hóa đơn khớp chính xác, không phân biệt hoa thường. Chuỗi mơ hồ: trả hợp các khớp kèm `match_type` | **ĐÃ CHỐT 2026-10-30** |
| DC-M6-3 | Sản phẩm theo dõi bảo hành nhưng `warranty_days = 0` (không có `warranty_end_date`): hiện "Không có hạn bảo hành", trạng thái riêng `NO_WARRANTY` (mã do BA đề xuất, mục 4), **không** thuộc ba tab `ACTIVE`/`EXPIRING`/`EXPIRED`, **vẫn tìm thấy** khi tra cứu | **ĐÃ CHỐT 2026-10-30** (tên mã `NO_WARRANTY`: đề xuất) |
| DC-M6-4 | `EXPIRING` = còn từ 0 đến 30 ngày; hằng số 30 trong mã, chưa đưa vào cấu hình cửa hàng. Tính theo **ngày lịch giờ VN** so với `warranty_end_date`; đúng ngày hết hạn vẫn `EXPIRING` còn 0 ngày; ngày hôm sau `EXPIRED` | **ĐÃ CHỐT 2026-10-30** (thay `[NHÁP]` RM 775, 805) |
| DC-M6-5 | Hiển thị khách: tên và SĐT đầy đủ cho mọi vai trò có `sale.create`. **KHÔNG BAO GIỜ** trả giá nhập, giá vốn, tồn kho, thông tin thanh toán chi tiết, số dư (kể cả cho ADMIN). Khách đã xóa mềm: xem DC-M6-9 | **ĐÃ CHỐT 2026-10-30** |
| DC-M6-9 | **Khách đã xóa mềm (chốt Q-M6-02):** response vẫn có `customer = { id, name, phone, is_deleted: true }` nhưng `phone = null` (che SĐT); tên vẫn hiện; giao diện ghi "Đã xóa". Tìm theo SĐT **không** gộp máy của khách đã xóa; vẫn tìm được máy đó bằng serial hoặc mã hóa đơn, chi tiết vẫn có tên. Lý do: SĐT có thể đã được cấp lại cho khách mới (`uq_customers_store_phone` chỉ xét khách chưa xóa) nên gộp sẽ trộn máy của hai người; khách xóa là yêu cầu xóa dữ liệu cá nhân nên không để lộ SĐT | **ĐÃ CHỐT 2026-10-30** |
| DC-M6-10 | **Giới hạn tần suất:** Nginx giới hạn khoảng 5 request/giây, burst khoảng 20, cho `/api/v1/warranty` và `/api/v1/customers`; vượt thì `429 RATE_LIMITED`. Backend không bắt buộc kiểm. Ứng dụng xử lý 429 mà không xóa danh sách đang hiển thị (BR-M6-24) | **ĐÃ CHỐT 2026-10-30** |
| DC-M6-6 | Đường vào giao diện: hàng "Tra cứu bảo hành" trong menu **Thêm** cho mọi người có `sale.create`; **không** thêm tab thanh dưới; vào được trong ≤ 2 lần chạm | **ĐÃ CHỐT 2026-10-30** (mâu thuẫn RM 235, mục 14) |
| DC-M6-7 | Serial tối đa 100 ký tự (theo cột DB); `q` tối đa 100 ký tự sau khi cắt khoảng trắng; ký tự điều khiển/bidi trong `q` → `400 VALIDATION_FAILED`, không `500` | **ĐÃ CHỐT 2026-10-30** (giá trị 100 cho `q`: đề xuất theo chỉ đạo) |
| DC-M6-8 | `RETURNED`: `returned_quantity >= quantity` (dòng serial luôn `quantity = 1`), theo dữ liệu M8; chỉ hóa đơn `COMPLETED` hiển thị (M6-R3). Máy đã trả và bán lại cùng serial: hai bản ghi, mới nhất trước | **ĐÃ CHỐT 2026-10-30** |

---

## 3. Vai trò, hành động, cờ quyền

### 3.1. Use case

| UC | Tên | API | Cờ quyền |
|---|---|---|---|
| UC-M6-01 | Tra cứu theo serial, SĐT, mã hóa đơn | `GET /warranty/search` | `sale.create` |
| UC-M6-02 | Danh sách theo trạng thái (ba tab) | `GET /warranty` | `sale.create` |
| UC-M6-03 | Xem chi tiết thiết bị | `GET /warranty/{invoice_detail_id}` | `sale.create` |
| UC-M6-04 | Chia sẻ ảnh thông tin bảo hành | (chỉ ứng dụng; dữ liệu từ UC-M6-03) | `sale.create` |

### 3.2. Ma trận vai trò × hành động (R = thực hiện, A = duyệt, I = được xem, — = không)

| Hành động | ADMIN | MANAGER | STAFF | Cờ quyền (SS 3.2, dòng 304) |
|---|:---:|:---:|:---:|---|
| UC-M6-01 Tra cứu | R | R | R (toàn cửa hàng, DC-M6-1) | `sale.create` |
| UC-M6-02 Danh sách tab | R | R | R (toàn cửa hàng) | `sale.create` |
| UC-M6-03 Chi tiết | R | R | R (toàn cửa hàng) | `sale.create` |
| UC-M6-04 Chia sẻ ảnh | R | R | R | `sale.create` |
| Duyệt (A) | — | — | — | không có thao tác cần duyệt |
| Ghi, sửa, hủy dữ liệu | — | — | — | M6 chỉ đọc |

Người không có `sale.create`: hàng menu bị ẩn (`AppFeature.WARRANTY.isVisibleFor`), máy chủ trả `403 PERMISSION_DENIED` (máy chủ luôn kiểm lại, RM 4.6). Không có cờ cấp thêm riêng cho M6.

### 3.3. Gói và thuê bao (SS 3.4, BR-SUB-03, D14)
- Mọi gói, không có tính năng riêng (`ENTITLEMENT_REQUIRED` không áp dụng). Ba endpoint đều là API đọc.
- Thuê bao `EXPIRED` hoặc `CANCELLED` đã hết kỳ: **vẫn đọc được** (`200`), không trả `SUBSCRIPTION_READ_ONLY` (RM 796, RM 4.3 "xem").
- `TRIAL`, `GRACE`: đầy đủ.

### 3.4. Dữ liệu nhạy cảm và ai được xem

| Dữ liệu | ADMIN | MANAGER | STAFF | Ghi chú |
|---|:---:|:---:|:---:|---|
| Tên sản phẩm, SKU, serial, ngày bán, hạn bảo hành, trạng thái, mã hóa đơn | I | I | I | |
| Tên và SĐT khách (đầy đủ) khi khách còn hoạt động | I | I | I | DC-M6-5; STAFF đã xem khách ở POS |
| Tên khách đã xóa mềm | I | I | I | DC-M6-9 |
| SĐT của khách đã xóa mềm | không | không | không | `phone = null` cho mọi vai trò (yêu cầu xóa dữ liệu cá nhân, DC-M6-9) |
| Giá nhập (`purchase_price`), giá vốn (`cost_price`, `average_cost`) | không | không | không | Không bao giờ có trong response, kể cả ADMIN |
| Tồn kho (`stock_quantity`) | không | không | không | |
| Thanh toán chi tiết (`payments`, `paid_amount`, tài khoản nhận, mã chuyển khoản), số dư, điểm tích lũy, email, địa chỉ khách | không | không | không | |
| Người lập hóa đơn (`created_by`) | không | không | không | Tránh lộ nhân viên khác cho STAFF |
| Giá bán dòng (`selling_price`, `amount`) | không | không | không | Không cần cho bảo hành; xem Q-M6-04 |

---

## 4. Trạng thái và công thức tính

### 4.1. Đầu vào
Một dòng máy là `InvoiceDetail` thỏa BR-M6-03. Gọi:
- `now` = thời điểm máy chủ lúc truy vấn (UTC), `today_vn` = ngày lịch của `now` theo giờ VN.
- `end_vn` = ngày lịch giờ VN của `warranty_end_date` (giá trị lưu là `23:59:59+07` của ngày hết hạn, tức `16:59:59Z`).
- `days_remaining` = `end_vn − today_vn` (số nguyên ngày, âm khi quá hạn).

### 4.2. Thứ tự xét (đầu tiên khớp thì dừng)

| Thứ tự | Điều kiện | Trạng thái | Nhãn tiếng Việt | Màu |
|:---:|---|---|---|---|
| 1 | `returned_quantity >= quantity` | `RETURNED` | Đã trả hàng | trung tính, có viền (khác ba màu dưới) |
| 2 | `warranty_end_date` rỗng (`warranty_days = 0`) | `NO_WARRANTY` | Không có hạn bảo hành | xám nhạt, có viền |
| 3 | `days_remaining > 30` | `ACTIVE` | Còn bảo hành | xanh |
| 4 | `0 <= days_remaining <= 30` | `EXPIRING` | Sắp hết hạn | cam |
| 5 | `days_remaining < 0` | `EXPIRED` | Hết bảo hành | xám |

- `RETURNED` đứng trước các trạng thái còn lại: máy đã trả không bao giờ hiện `ACTIVE`, `EXPIRING` hay `EXPIRED`, kể cả khi đã quá hạn.
- `days_remaining` trả về cho `ACTIVE`, `EXPIRING`, `EXPIRED`; `null` cho `RETURNED` và `NO_WARRANTY`.
- Hằng số 30 là hằng trong mã (DC-M6-4), không đọc cấu hình cửa hàng.
- Phải có **hàm thuần** nhận `now` làm tham số (như `warranty_end(sold_at, days)` ở M5) để QA kiểm biên bằng test đơn vị mà không đổi đồng hồ máy chủ.

### 4.3. Bảng giá trị biên (hôm nay `D` giờ VN; ví dụ `D = 2026-10-30`)

| `warranty_end_date` (giờ VN) | `days_remaining` | Trạng thái |
|---|:---:|---|
| 2026-11-30 23:59:59 | 31 | `ACTIVE` |
| 2026-11-29 23:59:59 | 30 | `EXPIRING` |
| 2026-11-28 23:59:59 | 29 | `EXPIRING` |
| 2026-10-31 23:59:59 | 1 | `EXPIRING` |
| 2026-10-30 23:59:59 (đúng ngày hết hạn) | 0 | `EXPIRING` (nhãn "Hết hạn hôm nay") |
| 2026-10-29 23:59:59 (hôm qua) | −1 | `EXPIRED` |
| rỗng | null | `NO_WARRANTY` |

### 4.4. Ranh giới 00:00 giờ VN
- Hạn `D 23:59:59+07` = `D 16:59:59Z`. Tại `now = D 16:59:59Z` (= `D 23:59:59` VN): `days_remaining = 0`, `EXPIRING`.
- Tại `now = D 17:00:00Z` (= `D+1 00:00:00` VN): `days_remaining = −1`, `EXPIRED`.
- Tại `now = D-1 17:00:00Z` (= `D 00:00:00` VN): `days_remaining = 0`, `EXPIRING` (không `EXPIRED`).
- Tính theo ngày lịch VN, **không** theo 24 giờ trôi và không theo ngày UTC.

### 4.5. Ví dụ
Bán 2026-10-28 14:00 giờ VN, `warranty_days = 365` → `warranty_end_date = 2027-10-28 23:59:59+07` (M5-R5). Hôm nay 2026-10-30: `days_remaining = 363`, `ACTIVE`. Bán cùng ngày với `warranty_days = 20` → hạn 2026-11-17; hôm nay 2026-10-30: `18`, `EXPIRING`. Bán 2026-10-28 với `warranty_days = 1` → hạn 2026-10-29; hôm nay 2026-10-30: `−1`, `EXPIRED`.

### 4.6. Lọc theo trạng thái ở máy chủ
`GET /warranty?status=…` phải cho kết quả **trùng** với công thức mục 4.2 (cùng ranh giới), kể cả khi ranh giới được chuyển thành điều kiện trên cột `warranty_end_date`: `ACTIVE` ⇔ `warranty_end_date >= 00:00 giờ VN của (D+31)`; `EXPIRING` ⇔ `00:00 giờ VN của D <= warranty_end_date < 00:00 giờ VN của (D+31)`; `EXPIRED` ⇔ `warranty_end_date < 00:00 giờ VN của D`; ba trạng thái này đều thêm điều kiện `returned_quantity < quantity`. Dev kiểm bằng AC-M6-24, 25.

---

## 5. Quy tắc nghiệp vụ

| Mã | Quy tắc (điều kiện, hành động, ngoại lệ, số liệu) | Truy vết |
|---|---|---|
| BR-M6-01 | **Chỉ đọc.** M6 chỉ có ba endpoint `GET`. Không `POST/PUT/PATCH/DELETE`, không ghi bảng, không `OperationHistory` (tra cứu không thuộc danh mục BR-SEC-05), không `id` chứng từ/idempotency. Gọi lặp cùng yêu cầu cho cùng kết quả (trừ trạng thái đổi theo ngày, BR-M6-04) | RM 762, 771; SS BR-SEC-05 (dòng 291) |
| BR-M6-02 | **Phạm vi cửa hàng.** `store_id` chỉ lấy từ token (BR-SEC-01). Mọi truy vấn lọc theo `store_id` của hóa đơn (`InvoiceDetail` không có `store_id`, nối qua `Invoice`). Truy cập chéo cửa hàng: `404 NOT_FOUND`, không `403`, cùng nội dung với id không tồn tại. Người có `sale.create` (ADMIN, MANAGER, STAFF) thấy **toàn bộ** máy của cửa hàng, không lọc theo `created_by` (DC-M6-1) | SS 287-288; RM 5 (`NOT_FOUND`) |
| BR-M6-03 | **Nguồn dòng máy.** Một dòng được tra cứu khi: `invoice.status = COMPLETED` **và** `serial_number` khác null và không rỗng **và** `line_type ∈ {NORMAL, COMBO_CHILD}`. Hóa đơn `PENDING_PAYMENT`, `CANCELLED` không bao giờ hiện (M6-R3), kể cả khi hóa đơn chờ đã giữ serial. Dòng `COMBO_PARENT` không có serial nên không xuất hiện. Dòng có serial nhưng sản phẩm không `track_warranty` (M5 vẫn nhận serial) vẫn là dòng máy (Q-M6-03) | RM 777; BR-PRD-09 (SS 180) |
| BR-M6-04 | **Trạng thái tính lúc truy vấn** theo mục 4 (không lưu cột trạng thái). Cùng một dòng có thể đổi tab khi qua 00:00 giờ VN | RM 775; DC-M6-4 |
| BR-M6-05 | **Ngưỡng `EXPIRING` = 30 ngày**, giá trị biên 31 (`ACTIVE`), 30, 29, 1, 0 (`EXPIRING`), −1 (`EXPIRED`) | DC-M6-4 |
| BR-M6-06 | **`RETURNED`** khi `returned_quantity >= quantity` của chính dòng serial. Trả chưa được duyệt (`PENDING_APPROVAL`, M8-R5) chưa đổi `returned_quantity` nên máy vẫn hiện trạng thái cũ cho đến khi duyệt. Không thuộc ba tab. Hiện trong tìm kiếm, chi tiết và `GET /warranty?status=RETURNED` | RM 776; DC-M6-8; M8-R5 |
| BR-M6-07 | **`NO_WARRANTY`** khi `warranty_end_date` rỗng (`warranty_days = 0`). Hiện "Không có hạn bảo hành"; `warranty_end_date`, `days_remaining` là `null`. Không thuộc ba tab; tìm thấy khi tra cứu; lọc được bằng `status=NO_WARRANTY` | DC-M6-3 |
| BR-M6-08 | **Chuẩn hóa `q`.** (1) cắt khoảng trắng đầu cuối (kể cả khoảng trắng Unicode); (2) rỗng sau khi cắt → `400`; (3) độ dài ≤ 100 ký tự, 101 → `400`; (4) chứa ký tự điều khiển (`U+0000..U+001F`, `U+007F..U+009F`) hoặc ký tự định hướng/vô hình (`U+200B..U+200F`, `U+202A..U+202E`, `U+2066..U+2069`, `U+FEFF`; cùng bộ với `backend/app/core/text.py`) → `400 VALIDATION_FAILED`, `details.fields[].field = "q"`; (5) khoảng trắng bên trong giữ nguyên | DC-M6-7 |
| BR-M6-09 | **Khớp serial:** `lower(serial_number) = lower(q đã cắt)`, so sánh bằng chính xác, không bỏ dấu tiếng Việt (`SN-Đức` khớp `sn-đức`, không khớp `SN-Duc`), không khớp một phần, không dùng `LIKE`. Ký tự `%`, `_`, `\`, `'`, `"` là ký tự thường (không là ký tự đại diện) | DC-M6-2 |
| BR-M6-10 | **Khớp SĐT:** bỏ dấu cách, dấu chấm, gạch ngang, ngoặc khỏi bản sao của `q`, rồi chuẩn hóa bằng cùng hàm M4 (`+84` → `0`; `84` + 11 ký tự → `0`). Nếu kết quả là SĐT hợp lệ thì khớp `Customer.phone` bằng nhau **chỉ với khách chưa xóa mềm** (`is_deleted = false`); trả mọi dòng máy thuộc hóa đơn của khách đó. Máy của khách đã xóa mềm không bao giờ khớp theo SĐT (DC-M6-9). `0912345678`, `+84912345678`, `84912345678`, `+84 912 345 678` là cùng một số. Khớp chính xác, không khớp một phần | DC-M6-2; RM 802 |
| BR-M6-11 | **Khớp mã hóa đơn:** `lower(invoice_code) = lower(q đã cắt)`; trả mọi dòng máy (BR-M6-03) của hóa đơn đó. Hóa đơn không có dòng serial, hoặc không `COMPLETED`: không có kết quả | DC-M6-2 |
| BR-M6-12 | **Chuỗi mơ hồ.** Máy chủ chạy cả ba phép khớp áp dụng được (serial luôn áp dụng; SĐT khi `q` là SĐT hợp lệ; mã hóa đơn luôn áp dụng) và **hợp** kết quả, mỗi `invoice_detail_id` một lần. Mỗi dòng kèm `match_type ∈ {SERIAL, INVOICE_CODE, PHONE}`; khi một dòng khớp nhiều cách chọn theo ưu tiên `SERIAL` > `INVOICE_CODE` > `PHONE`. Sắp xếp: `sold_at` giảm dần, đồng hạng thì `invoice_detail_id` giảm dần | DC-M6-2 |
| BR-M6-13 | **Danh sách `GET /warranty`:** `status` tùy chọn (không có → mọi trạng thái); `from`, `to` lọc theo **ngày bán** (`invoice.completed_at`, ngày lịch giờ VN, hai đầu gồm cả ngày đó) [ĐỀ XUẤT, Q-M6-01]; sắp `sold_at` giảm dần, đồng hạng `invoice_detail_id` giảm dần [ĐỀ XUẤT, Q-M6-05]. Ba tab giao diện gọi `status` = `ACTIVE`, `EXPIRING`, `EXPIRED` | RM 784; RM 4.4 |
| BR-M6-14 | **Phân trang cursor** cho `/warranty` và `/warranty/search`: `limit` mặc định **50**, tối thiểu 1, tối đa **200** (RM 4.4; mặc định 50 theo `GET /pos/invoices`); `limit` ngoài miền → `400`, không tự cắt. `cursor` mờ (opaque) mã hóa khóa sắp xếp `(sold_at, invoice_detail_id)` của dòng cuối trang; cursor sai định dạng → `400 VALIDATION_FAILED` (`field = "cursor"`). Phản hồi `items`, `next_cursor` (`null` ở trang cuối), `total` (tổng số dòng khớp mọi trang). Khi dữ liệu đổi giữa hai trang không được trùng hay mất dòng đã sắp ổn định theo khóa (dòng mới hơn xuất hiện ở đầu, không chen vào trang đang cuộn) | RM 4.4; SS 4.4 |
| BR-M6-15 | **Ngày cực đoan.** `from`, `to` định dạng đúng `YYYY-MM-DD`, ngày lịch có thật, năm `0001..9999`. Giá trị hợp lệ ở hai đầu (`0001-01-01`, `9999-12-31`) → `200`, không `500` (tránh tràn khi cộng/trừ ngày hoặc múi giờ: chặn trên/dưới thay vì tính `to + 1 ngày`). Sai định dạng hoặc ngày không có thật (`2026-02-30`, `2026-13-01`, `2026-1-5`, `30/10/2026`, `20261030`, `0000-01-01`, `10000-01-01`, có giờ, rỗng) → `400 VALIDATION_FAILED`. `from > to` → `400` (`field = "to"`). `from = to` hợp lệ (một ngày). Không giới hạn độ rộng khoảng (có phân trang) | RM 4.4; D3; bài học M9 |
| BR-M6-16 | **Dữ liệu khách.** `customer` gồm `id`, `name`, `phone`, `is_deleted`. (a) Hóa đơn bán lẻ ẩn danh (M5-R14) → `customer = null`. (b) Khách chưa xóa: `name`, `phone` đầy đủ, `is_deleted = false`. (c) **Khách đã xóa mềm:** `customer = { id, name, phone: null, is_deleted: true }`: tên vẫn hiện, SĐT luôn `null` cho mọi vai trò; giao diện ghi "Đã xóa". (d) Tìm theo SĐT không gộp máy của khách đã xóa (BR-M6-10); máy đó vẫn tìm được bằng serial hoặc mã hóa đơn, chi tiết vẫn trả tên. (e) Tên, SĐT là giá trị **hiện tại** của khách (hóa đơn không chụp riêng); đổi SĐT sau khi bán thì tìm theo SĐT mới. Lý do (c), (d): SĐT có thể đã cấp lại cho khách mới; khách xóa là yêu cầu xóa dữ liệu cá nhân | DC-M6-5, DC-M6-9 |
| BR-M6-17 | **Danh sách trường cho phép (allow-list).** Response chỉ chứa các trường ở mục 6.4. Cấm mọi trường ở bảng 3.4 cột "không". Kiểm bằng quét khóa JSON ở cả ba endpoint, cả ba vai trò | DC-M6-5; BR-PRD-06 |
| BR-M6-18 | **Quyền, gói.** Cần `sale.create`; thiếu cờ → `403 PERMISSION_DENIED`; thiếu/sai token → `401`; thuê bao hết hạn vẫn `200` (mục 3.3) | RM 768, 796; BR-SUB-03 |
| BR-M6-19 | **Hai bản ghi cùng serial.** Trả đủ các bản ghi (mới nhất trước): (a) máy bán, trả, bán lại: bản cũ `RETURNED`, bản mới theo mục 4; (b) hai sản phẩm khác nhau cùng chuỗi serial (BR-PRD-09 chỉ chặn trùng trong cùng sản phẩm); (c) `SN-1` và `sn-1` đều bán được ở M5 nên cùng khớp một lần tìm. Giao diện luôn hiện danh sách kết quả; người dùng chọn một dòng để vào chi tiết | DC-M6-2, DC-M6-8 |
| BR-M6-20 | **Đường vào.** Hàng "Tra cứu bảo hành" trong menu Thêm, hiện khi có `sale.create`; không tab thanh dưới; từ tab Thêm tới màn là 2 lần chạm; nút Back về menu Thêm | DC-M6-6; RM 4.6 |
| BR-M6-21 | **Không đệm ngoại tuyến, làm mới khi đổi ngày.** Mất mạng hiện lỗi và "Thử lại", không hiện dữ liệu cũ như dữ liệu mới (ngoại lệ: lỗi `429` hoặc lỗi trang kế vẫn giữ danh sách đã hiển thị, BR-M6-24). Khi ứng dụng trở lại tiền cảnh và ngày VN đã khác lần tải gần nhất, màn tự tải lại trang đầu (trạng thái đổi theo ngày). Ứng dụng không tự tính lại trạng thái, luôn hiện `status` và `days_remaining` của máy chủ | BR-POS-10; BR-M6-04 |
| BR-M6-22 | **Chia sẻ ảnh.** Nút có ở màn chi tiết cho mọi trạng thái; vẽ ảnh từ dữ liệu `WarrantyItem` đã tải (cùng cơ chế `core/share/ReceiptRenderer`, `FileProvider`, bảng chia sẻ hệ thống). Nội dung ảnh gồm tên sản phẩm, serial, ngày mua, ngày hết hạn (hoặc "Không có hạn bảo hành"), nhãn trạng thái bằng chữ, mã hóa đơn, tên khách; **không** có SĐT khách, giá, tồn, thanh toán [ĐỀ XUẤT, Q-M6-04]. **Khớp thời điểm:** trạng thái, "Còn N ngày" và ngày trong ảnh phải lấy từ dữ liệu vừa tải từ máy chủ; trước khi vẽ ảnh ứng dụng làm mới chi tiết; nếu làm mới thất bại (mất mạng, `429`, `5xx`) thì vẫn cho chia sẻ dữ liệu đang có nhưng ảnh phải ghi dòng "Tại thời điểm xem hh:mm dd/MM/yyyy" (giờ VN, thời điểm tải dữ liệu đó). Ảnh chia sẻ lưu trong vùng cache và bị xóa theo BR-M6-25 | RM 793; AF 319 |
| BR-M6-24 | **Giới hạn tần suất (DC-M6-10).** Nginx giới hạn khoảng 5 request/giây, burst khoảng 20, cho `/api/v1/warranty` và `/api/v1/customers`; vượt → `429 RATE_LIMITED`. Backend ứng dụng không bắt buộc kiểm. Ứng dụng xử lý `429`: **không xóa** danh sách, tab, `q` đã hiển thị; hiện thông báo "Thao tác quá nhanh, thử lại sau giây lát" kèm "Thử lại" (không tự gửi lại dồn dập; chờ ≥ 1 giây rồi mới cho gửi tay); không coi là lỗi dữ liệu. Phía ứng dụng nên tránh sinh tải (không tìm theo từng phím, hủy yêu cầu cũ) | DC-M6-10; RM 5 (`RATE_LIMITED`) |
| BR-M6-25 | **Dữ liệu cục bộ.** Mọi bộ nhớ đệm trong ứng dụng của M6 (`WarrantyItemCache` hoặc tên tương đương do Dev đặt, dùng để hiện chi tiết tức thì) và tệp ảnh chia sẻ trong vùng cache phải bị **xóa khi đăng xuất và khi phiên bị thu hồi** (`401` `AUTH_TOKEN_REVOKED`, `AUTH_TOKEN_EXPIRED`, đổi mật khẩu), vì chứa tên khách, SĐT. Khi màn chi tiết (W2) nhận `404` hoặc `400` thì bỏ mục tương ứng khỏi bộ nhớ đệm và quay về màn Tra cứu (W1). Danh sách không lưu qua thu hồi tiến trình (mục 8.3) | BR-SEC-01; DC-M6-9 |
| BR-M6-26 | **Dòng tóm tắt.** Dòng "x còn bảo hành · y hết bảo hành" (nếu hiển thị) lấy từ `total` hoặc từ trang đầu của truy vấn, không tính từ các thẻ đã cuộn; giá trị không đổi khi cuộn tải thêm trang; chỉ đổi khi tải lại từ trang đầu | RM 793 |
| BR-M6-23 | **Hiệu năng** (đề xuất, Q-M6-06): với 10.000 dòng serial trong cửa hàng, tìm theo serial hoặc mã hóa đơn hoặc SĐT: p95 ≤ 500 ms; một trang `/warranty` 50 dòng: p95 ≤ 1.000 ms. Truy vấn tìm serial không được quét tuần tự toàn bảng `invoice_details` (mục 6.6) | Bài học QA M6 (hiệu năng 200 hóa đơn BLOCKED) |

---

## 6. Hợp đồng API

### 6.1. Quy ước chung
- Tiêu đề `Authorization: Bearer <token>`; `X-Device-Id` tùy chọn, không ảnh hưởng kết quả.
- Khung phản hồi chung: `success`, `data`, `message`, `error`, `request_id` (RM 4.7). Danh sách: `data = { items, next_cursor, total }` (như `GET /pos/invoices`, RM 688).
- Lỗi: `error = { code, message (tiếng Việt), details }`; `400` kèm `details.fields = [{ field, message }]`.
- Kiểm tra theo thứ tự RM 4.2 (bỏ bước ghi): token và `tokenVersion` → người dùng `ACTIVE`, chưa buộc đổi mật khẩu → cờ `sale.create` → (gói: không áp dụng) → dữ liệu đầu vào → truy vấn.
- Tham số truy vấn lạ bị bỏ qua. Tên tham số `snake_case`.

### 6.2. `GET /warranty/search`

| Tham số | Bắt buộc | Định dạng, độ dài, miền | Ghi chú |
|---|:---:|---|---|
| `q` | có | chuỗi, sau khi cắt: 1..100 ký tự; không ký tự điều khiển/bidi (BR-M6-08) | serial, SĐT hoặc mã hóa đơn |
| `limit` | không | số nguyên 1..200, mặc định 50 | |
| `cursor` | không | chuỗi mờ do máy chủ cấp | |

Phản hồi `200`: `data.items[]` là `WarrantyItem` (mục 6.5) kèm `match_type`; `next_cursor`; `total`. Không tìm thấy: `200`, `items = []`, `total = 0`, `next_cursor = null` (không `404`; giao diện hiện thông báo không tìm thấy).

### 6.3. `GET /warranty`

| Tham số | Bắt buộc | Định dạng, miền | Ghi chú |
|---|:---:|---|---|
| `status` | không | một trong `ACTIVE`, `EXPIRING`, `EXPIRED`, `RETURNED`, `NO_WARRANTY` (chữ hoa, phân biệt); giá trị khác hoặc rỗng → `400` | không có → mọi trạng thái |
| `from` | không | `YYYY-MM-DD` giờ VN, gồm cả ngày | ngày bán (Q-M6-01) |
| `to` | không | `YYYY-MM-DD` giờ VN, gồm cả ngày | `from > to` → `400` |
| `limit` | không | 1..200, mặc định 50 | |
| `cursor` | không | chuỗi mờ | |

Phản hồi `200`: `items[]` là `WarrantyItem` (không có `match_type`), `next_cursor`, `total`. Đổi `status`, `from`, `to` thì bỏ `cursor` cũ.

### 6.4. `GET /warranty/{invoice_detail_id}`
- `invoice_detail_id`: UUID. Sai định dạng UUID → `400 VALIDATION_FAILED` (`field = "invoice_detail_id"`) [Dev xác nhận khớp bộ xử lý lỗi chung; nếu bộ chung trả `404` thì ghi lại ở mục 14].
- `200`: một `WarrantyItem` (không có `match_type`) trong `data`.
- `404 NOT_FOUND` cùng nội dung cho: id không tồn tại; thuộc cửa hàng khác; hóa đơn chưa `COMPLETED` (`PENDING_PAYMENT`, `CANCELLED`); dòng không có serial; dòng `COMBO_PARENT`.

### 6.5. `WarrantyItem` (allow-list, BR-M6-17)

| Trường | Kiểu | Mô tả |
|---|---|---|
| `invoice_detail_id` | uuid | |
| `invoice_id` | uuid | hóa đơn gốc (không có màn liên kết, xem 8.4) |
| `invoice_code` | string | ví dụ `HD-20261028-0001` |
| `sold_at` | ISO UTC | `invoice.completed_at` (ngày mua) |
| `product_id`, `product_name`, `sku` | uuid, string, string hoặc null | |
| `serial` | string | như đã lưu (giữ hoa thường gốc) |
| `line_type` | `NORMAL` hoặc `COMBO_CHILD` | |
| `combo_parent_product_name` | string hoặc null | tên combo cha khi `COMBO_CHILD` |
| `quantity`, `returned_quantity` | chuỗi thập phân | `"1.000"`, `"0.000"` hoặc `"1.000"` |
| `warranty_days` | int | số ngày chụp lúc bán |
| `warranty_start_date` | ISO UTC hoặc null | null khi `warranty_days = 0` |
| `warranty_end_date` | ISO UTC hoặc null | `23:59:59+07` của ngày hết hạn; null khi `NO_WARRANTY` |
| `status` | enum | mục 4 |
| `days_remaining` | int hoặc null | mục 4.2 |
| `customer` | object hoặc null | `{ id, name, phone, is_deleted }`; null khi bán ẩn danh; khách đã xóa mềm: `is_deleted = true`, `phone = null`, `name` vẫn có (DC-M6-9) |
| `match_type` | enum | chỉ ở `/warranty/search` |

### 6.6. Mã lỗi (không có mã riêng M6, RM 787; dùng danh mục RM 5)

| Mã | HTTP | Khi nào |
|---|:---:|---|
| `VALIDATION_FAILED` | 400 | `q` thiếu/rỗng/>100/ký tự cấm; `status`, `from`, `to`, `limit`, `cursor`, `invoice_detail_id` sai; `from > to` |
| `AUTH_TOKEN_INVALID` | 401 | thiếu token hoặc sai định dạng/chữ ký |
| `AUTH_TOKEN_EXPIRED`, `AUTH_TOKEN_REVOKED` | 401 | hết hạn; `tokenVersion` không khớp |
| `AUTH_ACCOUNT_LOCKED`, `AUTH_MUST_CHANGE_PASSWORD` | 403 | tài khoản khóa; phải đổi mật khẩu |
| `PERMISSION_DENIED` | 403 | thiếu `sale.create` |
| `NOT_FOUND` | 404 | chỉ ở `/warranty/{invoice_detail_id}` (mục 6.4) |
| `RATE_LIMITED` | 429 | Nginx giới hạn ~5 request/giây, burst ~20, cho `/api/v1/warranty` và `/api/v1/customers` (DC-M6-10); backend không bắt buộc kiểm; ứng dụng xử lý theo BR-M6-24 |
| `INTERNAL_ERROR` | 500 | **không được xảy ra** với đầu vào ở mục 9 |

`SUBSCRIPTION_READ_ONLY`, `ENTITLEMENT_REQUIRED`, `QUOTA_EXCEEDED`, `DUPLICATE_REQUEST`, `STATE_CONFLICT`: không bao giờ trả từ M6.

### 6.7. Nhu cầu chỉ mục (để Dev/Architect quyết; không đổi lược đồ dữ liệu)
Chỉ nêu nhu cầu; một migration chỉ mục nhỏ là chấp nhận được.
1. **Serial không phân biệt hoa thường:** chỉ mục hiện có `(product_id, serial_number)` không dùng được khi không biết `product_id` và khi so `lower(serial_number)`. Cần cách tra theo `lower(serial_number)` (ví dụ chỉ mục biểu thức một phần `WHERE serial_number IS NOT NULL`), rồi nối `invoices` theo `store_id`.
2. **Mã hóa đơn không phân biệt hoa thường:** `uq_invoices_store_code (store_id, invoice_code)` phân biệt hoa thường. Hoặc chuẩn hóa `q` về dạng mã chuẩn nếu mã luôn chữ hoa (RM 4.5 cho `invoiceCodeFormat` cấu hình được, nên chưa chắc), hoặc chỉ mục `(store_id, lower(invoice_code))`.
3. **SĐT:** `uq_customers_store_phone` đủ nếu `Customer.phone` đã chuẩn hóa khi ghi (M4); cần kiểm dữ liệu cũ chưa chuẩn hóa (Q-M6-08). Tìm theo SĐT chỉ xét khách chưa xóa (`is_deleted = false`, DC-M6-9), khớp đúng điều kiện của chỉ mục một phần hiện có nên không cần chỉ mục thêm cho SĐT.
5. **Rủi ro triển khai chỉ mục:** mọi migration chỉ mục mới trên `invoice_details` hoặc `invoices` phải dùng `CREATE INDEX CONCURRENTLY` (không chạy trong khối giao dịch của migration; Dev/Architect xử lý cấu hình Alembic tương ứng) để **không chặn ghi** của POS (M5) và đổi trả (M8) khi triển khai trên dữ liệu đang chạy. Nếu tạo chỉ mục thất bại giữa chừng sẽ để lại chỉ mục không hợp lệ (`INVALID`): quy trình triển khai phải kiểm và xóa rồi tạo lại. Không đổi lược đồ dữ liệu.
4. **Danh sách theo trạng thái:** lọc trên `warranty_end_date` và `invoices.completed_at` (có `ix_invoices_store_completed`); chưa cần chỉ mục thêm ở quy mô hộ kinh doanh, nhưng phải chạy EXPLAIN ở AC-M6-53.

---

## 7. Luồng

### UC-M6-01 Tra cứu theo serial, SĐT, mã hóa đơn
- Actor chính: ADMIN, MANAGER, STAFF (bất kỳ người có `sale.create`). Phụ: khách mang máy (không dùng hệ thống). Cờ quyền: `sale.create`. Gói: mọi gói, đọc được cả khi `EXPIRED`.
- Tiền điều kiện: đã đăng nhập, token hợp lệ, có mạng.
- Hậu điều kiện: không thay đổi dữ liệu; không có `OperationHistory`.
- **Luồng chính:** 1. Người dùng vào Thêm → Tra cứu bảo hành. 2. Nhập hoặc dán `q` (≤ 100 ký tự) vào ô tìm kiếm. 3. Bấm Tìm (hoặc phím tìm của bàn phím). 4. Ứng dụng gửi `GET /warranty/search?q=…&limit=50`. 5. Máy chủ chuẩn hóa `q`, chạy các phép khớp, hợp kết quả. 6. Ứng dụng hiện danh sách thẻ kết quả (sản phẩm, serial, ngày mua, trạng thái bằng chữ + màu, `days_remaining`). 7. Người dùng chạm một thẻ → UC-M6-03.
- **Luồng thay thế:** A1 (bước 2) Quét serial bằng camera: giá trị quét điền vào ô và tự tìm. A2 (bước 2) `q` là SĐT dạng `+84 912…`, `84912…`, `0912…`: cùng kết quả (BR-M6-10). A3 (bước 6) Nhiều kết quả (bán lại sau trả, trùng chữ thường giữa hai sản phẩm, SĐT có nhiều máy): danh sách theo `sold_at` giảm dần, cuộn tải trang kế bằng `next_cursor`. A4 (bước 2) `q` là mã hóa đơn: trả mọi máy của hóa đơn đó. A5 (bước 6) Chuỗi mơ hồ khớp nhiều loại: hợp kết quả, mỗi thẻ ghi cách khớp qua `match_type` (có thể hiện chip nhỏ "Serial", "Mã hóa đơn", "SĐT").
- **Luồng ngoại lệ:** E1 (bước 3) `q` rỗng hoặc chỉ khoảng trắng: nút Tìm mờ, không gọi API; nếu máy chủ nhận → `400 VALIDATION_FAILED`. E2 (bước 5) `q` > 100 ký tự hoặc có ký tự điều khiển/bidi (ví dụ từ mã vạch quét): `400 VALIDATION_FAILED`, giao diện hiện lỗi dưới ô tìm, giữ nguyên `q`. E3 (bước 5) Không có kết quả: `200` với `items = []`; hiện "Không tìm thấy máy với «q»", không phải lỗi. E4 (bước 4) Mất mạng/hết thời gian/`5xx`: hiện lỗi + nút "Thử lại", giữ `q`. E5 (bước 4) `401`: đưa về đăng nhập (luồng chung). E6 (bước 4) `403 PERMISSION_DENIED`: hiện "Bạn không có quyền tra cứu bảo hành", không có "Thử lại". E7 (bước 3) Camera bị từ chối quyền ở A1: hiện thông báo, ô nhập tay vẫn dùng được.
- BR: BR-M6-01..03, 08..12, 14, 17..19, 21. AC: AC-M6-01..19, 40..49, 56..66.

### UC-M6-02 Danh sách theo trạng thái (ba tab)
- Actor chính: ADMIN, MANAGER, STAFF. Cờ quyền: `sale.create`. Gói: mọi gói, đọc được khi `EXPIRED`.
- Tiền điều kiện: như UC-M6-01. Hậu điều kiện: không đổi dữ liệu.
- **Luồng chính:** 1. Mở màn Tra cứu bảo hành; tab mặc định "Còn bảo hành". 2. Ứng dụng gửi `GET /warranty?status=ACTIVE&limit=50`. 3. Hiện danh sách thẻ, tiêu đề "n máy" từ `total`. 4. Người dùng cuộn; khi tới mục thứ 5 tính từ cuối và `next_cursor` khác `null` thì gửi trang kế. 5. Chạm một thẻ → UC-M6-03.
- **Luồng thay thế:** A1 (bước 3) Chuyển sang tab "Sắp hết hạn" (`EXPIRING`) hoặc "Hết bảo hành" (`EXPIRED`): bỏ `cursor`, tải lại. A2 (bước 3) Kéo để làm mới: tải lại trang đầu. A3 (bước 1) Quay lại màn khi ngày VN đã đổi: tự tải lại (BR-M6-21). A4 Lọc theo ngày bán chỉ có ở API (`from`, `to`); giao diện V1 không có bộ lọc ngày (Q-M6-05).
- **Luồng ngoại lệ:** E1 (bước 2) Mất mạng/`5xx`: màn lỗi + "Thử lại" (lỗi trang đầu); lỗi ở trang kế: giữ các mục đã tải và hiện dòng "Không tải được, Thử lại" ở cuối danh sách. E2 (bước 2) `401`, `403`: như UC-M6-01 E5, E6. E3 (bước 3) Tab không có máy: trạng thái rỗng riêng từng tab (mục 8.3). E4 API: `from > to`, `status` sai → `400` (chỉ do gọi API trực tiếp; ứng dụng không gửi giá trị sai).
- BR: BR-M6-04..07, 13..15, 17, 18, 21. AC: AC-M6-20..38, 50..53, 56..70.

### UC-M6-03 Xem chi tiết thiết bị
- Actor chính: ADMIN, MANAGER, STAFF. Cờ quyền: `sale.create`. Gói: mọi gói.
- Tiền điều kiện: có `invoice_detail_id` từ UC-M6-01 hoặc 02.
- **Luồng chính:** 1. Người dùng chạm thẻ. 2. Ứng dụng gửi `GET /warranty/{invoice_detail_id}`. 3. Hiện: sản phẩm (và combo cha nếu có), serial, trạng thái (nhãn chữ + màu) và `days_remaining` bằng chữ, ngày mua, ngày hết hạn, số ngày bảo hành, mã hóa đơn, khách (tên, SĐT), nút Chia sẻ ảnh. Không có nút tiếp nhận sửa chữa.
- **Luồng thay thế:** A1 (bước 2) Dữ liệu đã có từ danh sách: vẫn gọi lại máy chủ để lấy trạng thái mới nhất, hiện dữ liệu đã có trong lúc chờ.
- **Luồng ngoại lệ:** E1 (bước 2) `404 NOT_FOUND` hoặc `400`: hiện "Không tìm thấy thiết bị", bỏ mục đó khỏi bộ nhớ đệm và quay về màn Tra cứu (BR-M6-25). E5 `429 RATE_LIMITED`: giữ dữ liệu đang hiển thị, thông báo và "Thử lại" (BR-M6-24). E2 (bước 2) Mất mạng/`5xx`: lỗi + "Thử lại". E3 (bước 2) `401`/`403`: như UC-M6-01. E4 `400` (id không phải UUID): chỉ khi gọi API trực tiếp.
- BR: BR-M6-02..07, 16, 17, 19. AC: AC-M6-39..45, 66, 71.

### UC-M6-04 Chia sẻ ảnh thông tin bảo hành
- Actor chính: ADMIN, MANAGER, STAFF. Cờ quyền: `sale.create`. Không gọi API riêng.
- **Luồng chính:** 1. Ở chi tiết bấm "Chia sẻ". 2. Ứng dụng vẽ ảnh từ `WarrantyItem` đã tải (BR-M6-22). 3. Lưu vào vùng cache qua `FileProvider`. 4. Mở bảng chia sẻ hệ thống.
- **Luồng ngoại lệ:** E1 (bước 2, 3) Không vẽ/lưu được ảnh: thông báo lỗi và "Thử lại", không treo. E2 (bước 4) Người dùng hủy bảng chia sẻ: về chi tiết, không lỗi.
- BR: BR-M6-17, 22. AC: AC-M6-67.

---

## 8. Màn hình (mức yêu cầu)

### 8.1. Đường vào và điều hướng
- Menu Thêm có hàng "Tra cứu bảo hành" (biểu tượng đã có `Icons.Default.Verified`) cho mọi người có `sale.create`; nhãn hiển thị đúng chữ "Tra cứu bảo hành" (hiện chuỗi `nav_warranty`, Dev đối chiếu). Không thêm tab thanh dưới (DC-M6-6).
- Back từ màn Tra cứu về menu Thêm (`DashboardScreen.kt:160`); Back từ chi tiết về danh sách giữ nguyên `q`, tab, vị trí cuộn.

### 8.2. Màn Tra cứu
1. Ô tìm kiếm: gợi ý "Serial, số điện thoại hoặc mã hóa đơn"; tối đa 100 ký tự (chặn nhập quá); nút xóa; nút quét camera (dùng bộ quét của POS); tìm khi bấm Tìm hoặc phím tìm, **không** tìm theo từng phím gõ (tìm khớp chính xác); nút Tìm mờ khi ô rỗng hoặc chỉ khoảng trắng.
2. Ba tab: "Còn bảo hành" (xanh), "Sắp hết hạn" (cam), "Hết bảo hành" (xám). Nhãn luôn là chữ, màu chỉ bổ trợ. Nhãn tab không kèm số lượng. Khi có `q` đang tìm, vùng dưới ô tìm hiện **kết quả tìm kiếm** (mọi trạng thái, kể cả `RETURNED`, `NO_WARRANTY`) thay cho danh sách tab; xóa `q` trả về tab.
3. Thẻ máy: tên sản phẩm, serial, ngày mua (dd/MM/yyyy), chip trạng thái bằng chữ + màu, dòng phụ: "Còn N ngày" / "Hết hạn hôm nay" (N = 0) / "Quá hạn N ngày" / "Đã trả hàng" / "Không có hạn bảo hành"; tên khách nếu có.
4. Trạng thái "Đã trả hàng" và "Không có hạn bảo hành" có chip riêng, khác xanh, cam, xám.

### 8.3. Trạng thái màn hình

| Trạng thái | Nội dung |
|---|---|
| Đang tải trang đầu | chỉ báo tiến trình, vùng danh sách không hiện dữ liệu cũ |
| Đang tải trang kế | chỉ báo ở cuối danh sách; không gửi trùng yêu cầu |
| Rỗng, tab `ACTIVE` | "Chưa có máy nào còn bảo hành" |
| Rỗng, tab `EXPIRING` | "Không có máy nào sắp hết hạn trong 30 ngày tới" |
| Rỗng, tab `EXPIRED` | "Chưa có máy nào hết bảo hành" |
| Rỗng, tìm kiếm | "Không tìm thấy máy với «q»" |
| Lỗi trang đầu (mạng, `5xx`) | thông báo + nút "Thử lại"; giữ `q`, tab |
| Lỗi trang kế | giữ các mục đã tải; dòng "Không tải được. Thử lại" ở cuối |
| `400` từ `q` | thông báo dưới ô tìm, không có "Thử lại" |
| `403` | "Bạn không có quyền tra cứu bảo hành", không có "Thử lại" |
| `401` | đăng nhập lại (luồng chung) |
| Hết hạn thuê bao | dùng bình thường, không có banner riêng của M6 |

Chỉ hiển thị phản hồi của yêu cầu mới nhất (hai lần tìm liên tiếp: bỏ kết quả của yêu cầu cũ). **Bền trạng thái:** chỉ **truy vấn `q` và tab đang chọn** được lưu khi xoay màn hình và khi tiến trình bị thu hồi (SavedStateHandle). **Danh sách kết quả KHÔNG được lưu** qua thu hồi tiến trình (chủ ý, vì chứa tên khách, SĐT); khi quay lại ứng dụng sau thu hồi, màn khôi phục `q` và tab rồi **tải lại** từ máy chủ (chỉ báo tiến trình, không hiện dữ liệu cũ). Xoay màn hình trong cùng tiến trình có thể giữ danh sách trong bộ nhớ. Bộ nhớ đệm trong phiên bị xóa theo BR-M6-25.
**Đồng thời:** nút Tìm và các tab **không bị khóa** khi đang tải; mỗi lần bấm hủy hoặc bỏ qua kết quả của yêu cầu trước; chỉ áp dụng kết quả của yêu cầu **mới nhất** (gõ A bấm Tìm rồi gõ B bấm Tìm ngay: chỉ hiện B, kể cả khi phản hồi của A về sau). Lỗi `429`: giữ nguyên danh sách đang hiển thị, hiện thông báo "Thao tác quá nhanh" kèm "Thử lại" (BR-M6-24).
**Dòng tóm tắt** (nếu hiển thị trên đầu danh sách, ví dụ "x còn bảo hành · y hết bảo hành") lấy theo BR-M6-26, không đổi khi cuộn.

### 8.4. Chi tiết thiết bị
Các mục: tên sản phẩm (kèm "Thuộc combo: …" khi `COMBO_CHILD`), serial, chip trạng thái + "Còn N ngày", ngày mua, ngày hết hạn ("Hết hạn hết ngày dd/MM/yyyy"), số ngày bảo hành, mã hóa đơn, khách (tên, SĐT; "Khách lẻ" khi `customer = null`; khi `is_deleted = true` hiện tên kèm nhãn "Đã xóa" và **không** hiện SĐT vì `phone = null`), nút Chia sẻ ảnh. **Không** có liên kết sang chi tiết hóa đơn (STAFF không được mở hóa đơn của người khác ở `/pos/invoices`, sẽ `404`; V1 hiện mã hóa đơn dạng chữ cho mọi vai trò). **Không** có nút tiếp nhận hoặc sửa chữa.

### 8.5. Yêu cầu phi chức năng giao diện
- Tương phản chữ/nhãn trạng thái ≥ 4,5:1 ở giao diện sáng và tối; vùng chạm ≥ 48 dp; nhãn trạng thái đọc được bằng trình đọc màn hình (không chỉ màu).
- Ngày hiển thị theo giờ VN; không tự tính lại trạng thái ở máy.

---

## 9. Điều gì xảy ra khi…

| Tình huống | Kết quả quy định | AC |
|---|---|---|
| `q` rỗng/thiếu/chỉ khoảng trắng | `400 VALIDATION_FAILED` (`field q`); UI không gọi API | AC-M6-11, 58 |
| `q` 100 ký tự / 101 ký tự | `200` / `400` | AC-M6-12 |
| `q` có NUL, xuống dòng, tab, `U+202E`, `U+200B`, `U+FEFF` | `400`, không `500` | AC-M6-13 |
| `q` có `%`, `_`, `'`, `"`, `\`, `;--`, tiếng Việt | `200`, khớp theo chữ, `%` không trả toàn bộ | AC-M6-14, 15 |
| Serial không tồn tại | `200`, `items = []` | AC-M6-04 |
| Serial viết thường, thừa khoảng trắng đầu cuối | tìm thấy | AC-M6-02 |
| Serial thiếu/thêm khoảng trắng giữa chuỗi | không khớp | AC-M6-03 |
| Cùng serial ở cửa hàng khác | không hiện; `GET` chi tiết `404` | AC-M6-16 |
| Hóa đơn chờ thanh toán / đã hủy chứa serial | không hiện; chi tiết `404` | AC-M6-17 |
| Hóa đơn `COMPLETED` đã trả toàn bộ | `RETURNED`, không thuộc ba tab | AC-M6-26, 27 |
| Trả đang chờ duyệt (`PENDING_APPROVAL`) | chưa `RETURNED` | AC-M6-29 |
| Máy bán, trả, bán lại cùng serial | hai bản ghi, mới nhất trước | AC-M6-10 |
| Hai sản phẩm cùng serial, hoặc khác hoa thường | cả hai bản ghi | AC-M6-09 |
| Hết hạn đúng hôm nay / hôm qua | `EXPIRING` 0 / `EXPIRED` −1 | AC-M6-24, 25 |
| Qua 00:00 giờ VN khi màn đang mở | tự tải lại khi trở lại tiền cảnh | AC-M6-68 |
| `warranty_days = 0` | `NO_WARRANTY`, tìm thấy, không thuộc tab | AC-M6-28 |
| `from > to` | `400` | AC-M6-32 |
| Ngày `0001-01-01`, `9999-12-31` | `200`, không `500` | AC-M6-33 |
| Ngày sai định dạng hoặc không có thật | `400` | AC-M6-33 |
| `status` sai chữ hoa/rỗng/lạ | `400` | AC-M6-30 |
| `limit` 0, 201, −1, chữ | `400` | AC-M6-35 |
| `cursor` sai | `400` | AC-M6-36 |
| Cuộn tới cuối | `next_cursor = null`, không gửi thêm | AC-M6-34, 65 |
| Dữ liệu thêm giữa hai trang | không trùng, không mất dòng | AC-M6-37 |
| Khách ẩn danh | `customer = null` | AC-M6-42 |
| Khách xóa mềm | `customer.is_deleted = true`, `phone = null`, tên vẫn hiện, UI ghi "Đã xóa"; tìm theo SĐT không trả máy đó; tìm theo serial/mã hóa đơn vẫn trả | AC-M6-42, 43 |
| Vượt giới hạn tần suất (`429`) | giữ danh sách đang hiển thị, thông báo + "Thử lại" | AC-M6-72 |
| Thu hồi tiến trình khi đang xem danh sách | khôi phục `q`, tab; tải lại danh sách, không khôi phục dữ liệu khách | AC-M6-69 |
| Đăng xuất / phiên bị thu hồi | xóa bộ nhớ đệm và ảnh chia sẻ | AC-M6-73 |
| Chi tiết nhận `404`/`400` | bỏ mục khỏi đệm, về màn Tra cứu | AC-M6-74 |
| Làm mới thất bại khi chia sẻ ảnh | ảnh ghi "Tại thời điểm xem hh:mm" | AC-M6-75 |
| Đóng hộp xin quyền camera bằng Back | không coi là từ chối vĩnh viễn, còn hỏi lại được | AC-M6-60 |
| Cuộn khi có dòng tóm tắt | số liệu tóm tắt không đổi | AC-M6-76 |
| Khách đổi SĐT sau khi bán | tìm theo SĐT mới | AC-M6-44 |
| STAFF tra máy do người khác bán | thấy (ngoại lệ DC-M6-1) | AC-M6-18 |
| STAFF mở hóa đơn người khác ở `/pos/invoices/{id}` | vẫn `404` (không đổi) | AC-M6-19 |
| Thiếu `sale.create` | `403 PERMISSION_DENIED` | AC-M6-47 |
| Thiếu/hết hạn/bị thu hồi token | `401` | AC-M6-46 |
| Thuê bao `EXPIRED`/`CANCELLED` hết kỳ | `200`, đọc được | AC-M6-49 |
| Mất mạng ngay sau khi bấm Tìm | lỗi + "Thử lại", giữ `q` | AC-M6-62 |
| Gửi lại cùng yêu cầu | cùng kết quả, không ghi | AC-M6-51 |
| Hai người cùng tra, hoặc đang tra thì M8 ghi trả | không lỗi; lần tra sau thấy `RETURNED` | AC-M6-52 |
| Bấm Tìm liên tiếp | chỉ kết quả của yêu cầu mới nhất | AC-M6-64 |
| Quyền camera bị từ chối | thông báo, nhập tay dùng được | AC-M6-60 |

---

## 10. Tiêu chí chấp nhận

Quy ước: hôm nay là `D` (giờ VN); "Cửa hàng A" là cửa hàng của người gọi; mọi AC chạy với cả ADMIN, MANAGER, STAFF trừ khi ghi khác. Dữ liệu thử đặt `warranty_end_date` bằng `23:59:59+07` của ngày mong muốn (QA chỉnh trực tiếp dữ liệu thử, như tiêu chuẩn nghiệm thu RM 800).

### 10.1. Tra cứu (UC-M6-01)

**AC-M6-01** (RM 799, tiêu chuẩn 1) Given máy `SN-889922` (sản phẩm bảo hành 365 ngày) bán ở hóa đơn `COMPLETED` ngày 2026-10-28 giờ VN. When `GET /warranty/search?q=SN-889922`. Then `200`, `items` có đúng 1 dòng với `invoice_code` của hóa đơn đó, `serial = "SN-889922"`, `warranty_end_date = 2027-10-28T16:59:59Z` (= 2027-10-28 23:59:59+07), `status = ACTIVE`, `days_remaining` = số ngày từ `D` đến 2027-10-28, `match_type = SERIAL`, `total = 1`.

**AC-M6-02** Given AC-M6-01. When `q` = `sn-889922`, hoặc `"  SN-889922  "` (khoảng trắng đầu cuối). Then cùng dòng như AC-M6-01; `serial` trả về vẫn là `SN-889922`.

**AC-M6-03** Given AC-M6-01. When `q` = `SN 889922` hoặc `SN-8899` hoặc `889922`. Then `200`, `items = []`, `total = 0` (không khớp một phần, không khớp khi khác khoảng trắng giữa chuỗi).

**AC-M6-04** (E3) Given không máy nào có serial `NOPE-000`. When `q = NOPE-000`. Then `200`, `items = []`, `total = 0`, `next_cursor = null`; không `404`.

**AC-M6-05** (RM 802, tiêu chuẩn 4) Given khách K (`phone = 0912345678`) có 3 máy ở 2 hóa đơn `COMPLETED`. When `q` lần lượt = `0912345678`, `+84912345678`, `84912345678`, `+84 912 345 678`, `0912.345.678`. Then cả 5 lần `200` cùng đúng 3 `invoice_detail_id`, `match_type = PHONE`, `total = 3`.

**AC-M6-06** Given AC-M6-05. When kiểm thứ tự. Then ba dòng theo `sold_at` giảm dần; hai máy cùng hóa đơn đồng hạng theo `invoice_detail_id` giảm dần.

**AC-M6-07** Given hóa đơn `HD-20261028-0001` `COMPLETED` có 2 dòng serial và 1 dòng không serial. When `q` = `HD-20261028-0001` và `hd-20261028-0001`. Then `200`, đúng 2 dòng serial, `match_type = INVOICE_CODE`. Given hóa đơn `COMPLETED` không có dòng serial, hoặc hóa đơn `PENDING_PAYMENT`. When `q` = mã đó. Then `200`, `items = []`.

**AC-M6-08** (chuỗi mơ hồ) Given máy A có `serial = 0912345678` và khách B có `phone = 0912345678` với máy C. When `q = 0912345678`. Then `200`, `items` có đúng hai dòng (A với `match_type = SERIAL`, C với `match_type = PHONE`), mỗi `invoice_detail_id` một lần; thứ tự `sold_at` giảm dần.

**AC-M6-09** Given sản phẩm P1 bán serial `SN-1` ngày d1 và sản phẩm P2 bán serial `sn-1` ngày d2 > d1, cùng cửa hàng. When `q = Sn-1`. Then `200`, 2 dòng, dòng P2 trước dòng P1, cả hai `ACTIVE`.

**AC-M6-10** (RM 801 phần 1, DC-M6-8) Given máy `SN-R1` bán ngày d1 ở hóa đơn H1, trả toàn bộ (`returned_quantity = quantity`) rồi bán lại ngày d2 > d1 ở hóa đơn H2. When `q = SN-R1`. Then `200`, 2 dòng: dòng đầu thuộc H2 (`status` theo mục 4), dòng sau thuộc H1 `status = RETURNED`, `days_remaining = null`.

**AC-M6-11** (E1) When `GET /warranty/search` không có `q`; hoặc `q=` ; hoặc `q=%20%20%20`. Then `400 VALIDATION_FAILED`, `details.fields[0].field = "q"`.

**AC-M6-12** Given `q` gồm 100 ký tự thường `a`. Then `200` (có thể `items = []`). Given `q` 101 ký tự. Then `400 VALIDATION_FAILED` (`field = "q"`). Given 100 ký tự cộng khoảng trắng đầu cuối. Then `200` (đếm sau khi cắt).

**AC-M6-13** (E2) When `q` chứa lần lượt `%00`, `%0A`, `%0D`, `%09`, `%E2%80%AE` (`U+202E`), `%E2%80%8B` (`U+200B`), `%EF%BB%BF` (`U+FEFF`), `%C2%85`. Then mỗi lần `400 VALIDATION_FAILED`; không `500`, không bản ghi lỗi hệ thống.

**AC-M6-14** When `q` = `%`, `_`, `\`, `'`, `"`, `' OR '1'='1`, `;--`, `SN-1%`. Then mỗi lần `200`; `%`, `_`, `SN-1%` không khớp dòng nào trừ khi có serial đúng chuỗi đó; không trả toàn bộ dữ liệu.

**AC-M6-15** Given serial `SN-Đức` đã bán. When `q = sn-đức`. Then 1 dòng. When `q = SN-Duc`. Then `items = []`.

**AC-M6-16** (cách ly cửa hàng, BR-SEC-02) Given serial `SN-X` đã bán ở cửa hàng B. When người của cửa hàng A `q = SN-X`, `q =` SĐT của khách B, `q =` mã hóa đơn của B. Then `200`, `items = []`. When người của A gọi `GET /warranty/{invoice_detail_id}` với id của B. Then `404 NOT_FOUND`, nội dung giống hệt khi gọi id không tồn tại (cùng `code`, `message`).

**AC-M6-17** (M6-R3, E: hóa đơn chưa hoàn tất) Given serial `SN-P` ở hóa đơn `PENDING_PAYMENT`, và `SN-C` ở hóa đơn `CANCELLED`. When tìm hai serial, `GET /warranty?status=…` (mọi giá trị), và `GET /warranty/{id}` của hai dòng. Then tìm kiếm và danh sách không có hai dòng; chi tiết `404 NOT_FOUND`. When hóa đơn `SN-P` chuyển `COMPLETED`. Then xuất hiện ở lần tra kế tiếp, `status` theo mục 4.

**AC-M6-18** (DC-M6-1) Given máy do nhân viên S1 bán; người gọi là STAFF S2. When tìm theo serial, theo SĐT khách, theo mã hóa đơn; `GET /warranty`; `GET /warranty/{id}`. Then tất cả `200` và thấy máy đó. Response không có `created_by` hay tên người lập.

**AC-M6-19** Given AC-M6-18. When S2 gọi `GET /pos/invoices/{invoice_id}` của hóa đơn S1. Then vẫn `404` (M5 không đổi); `GET /pos/invoices?q=` không trả hóa đơn đó.

### 10.2. Trạng thái và biên (UC-M6-02)

**AC-M6-20** Given cửa hàng có các máy ở đủ năm trạng thái. When `GET /warranty` (không `status`). Then `200`, `items` có mọi dòng máy `COMPLETED` (cả `RETURNED`, `NO_WARRANTY`), sắp `sold_at` giảm dần, `total` = số dòng máy của cửa hàng.

**AC-M6-21** When `status=ACTIVE`. Then mọi dòng có `days_remaining > 30`, `status = ACTIVE`, `returned_quantity < quantity`; không có dòng `NO_WARRANTY`, `RETURNED`.

**AC-M6-22** (RM 800, tiêu chuẩn 2) Given máy có `warranty_end_date` = ngày `D+20` `23:59:59+07`. When `GET /warranty/{id}` và `GET /warranty?status=EXPIRING`. Then `status = EXPIRING`, `days_remaining = 20`; máy có trong danh sách `EXPIRING`, không có trong `ACTIVE`.

**AC-M6-23** (RM 800, tiêu chuẩn 2) Given máy có `warranty_end_date` = ngày `D-3` `23:59:59+07`. When tra chi tiết và `status=EXPIRED`. Then `status = EXPIRED`, `days_remaining = -3`; có trong `EXPIRED`, không có trong `ACTIVE`, `EXPIRING`.

**AC-M6-24** (giá trị biên ngày) Given bảy máy có hạn lần lượt `D+31`, `D+30`, `D+29`, `D+1`, `D`, `D-1`, `D-30` (mỗi hạn `23:59:59+07`). When tra từng máy và từng `status`. Then `D+31` → `ACTIVE` (31); `D+30` → `EXPIRING` (30); `D+29` → `EXPIRING` (29); `D+1` → `EXPIRING` (1); `D` → `EXPIRING` (0); `D-1` → `EXPIRED` (−1); `D-30` → `EXPIRED` (−30). Danh sách theo `status` khớp từng giá trị, mỗi máy đúng một tab.

**AC-M6-25** (ranh giới 00:00 giờ VN; test đơn vị của hàm thuần, mục 4.2) Given hạn `D 23:59:59+07`. When `now` = `D-1 17:00:00Z` (= `D 00:00:00` VN) → `EXPIRING` (0); `now` = `D 16:59:59Z` (= `D 23:59:59` VN) → `EXPIRING` (0); `now` = `D 17:00:00Z` (= `D+1 00:00:00` VN) → `EXPIRED` (−1). Given hạn `D+30`; `now` = `D-1 17:00:00Z` → hôm nay là `D` nên `EXPIRING` (30); `now` = `D 16:59:59Z` vẫn `EXPIRING` (30); `now` = `D 17:00:00Z` → hôm nay `D+1`, `days_remaining = 29`. Given hạn `D+31` và `now` = `D 17:00:00Z` → `D+31 − (D+1) = 30`, `EXPIRING`.

**AC-M6-26** (RM 801, tiêu chuẩn 3) Given máy `SN-889922` đã trả toàn bộ qua M8 (`returned_quantity = 1.000`). When `GET /warranty/search?q=SN-889922`, `GET /warranty/{id}`, `GET /warranty?status=RETURNED`. Then `status = RETURNED` ở cả ba, `days_remaining = null`. When `GET /warranty?status=ACTIVE` (và `EXPIRING`, `EXPIRED`). Then máy không có mặt.

**AC-M6-27** Given máy đã quá hạn (`D-10`) rồi mới trả toàn bộ. When tra chi tiết. Then `RETURNED` (không `EXPIRED`). Given máy trả khi còn hạn. Then `RETURNED`.

**AC-M6-28** (DC-M6-3, BR-M6-07) Given sản phẩm theo dõi bảo hành, `warranty_days = 0`, đã bán (hóa đơn `COMPLETED`, `warranty_end_date` rỗng). When tìm theo serial, SĐT khách, mã hóa đơn, `GET /warranty/{id}`, `GET /warranty?status=NO_WARRANTY`. Then `status = NO_WARRANTY`, `warranty_end_date = null`, `days_remaining = null`, `warranty_days = 0`; xuất hiện ở bốn truy vấn đầu; không xuất hiện ở `status=ACTIVE`, `EXPIRING`, `EXPIRED`.

**AC-M6-29** (M8-R5) Given máy bán, phiếu trả của máy ở `PENDING_APPROVAL` (chưa duyệt). When tra chi tiết. Then `status` theo mục 4 (chưa `RETURNED`). When phiếu được duyệt `COMPLETED`. Then lần tra kế tiếp `status = RETURNED`. Khi phiếu bị `REJECTED`: vẫn trạng thái cũ.

**AC-M6-30** When `GET /warranty?status=active`, `status=ALL`, `status=` , `status=EXPIRING,EXPIRED`. Then mỗi lần `400 VALIDATION_FAILED`, `field = "status"`.

**AC-M6-31** (ranh giới ngày bán, 00:00 giờ VN) Given máy M1 bán lúc `2026-10-28 23:59:59+07` (`16:59:59Z`) và máy M2 bán lúc `2026-10-29 00:00:00+07` (`17:00:00Z`). When `from=2026-10-29`. Then có M2, không có M1. When `to=2026-10-28`. Then có M1, không có M2. When `from=2026-10-28&to=2026-10-28`. Then chỉ M1. When `from=2026-10-29&to=2026-10-29`. Then chỉ M2.

**AC-M6-32** (E4) When `from=2026-10-30&to=2026-10-29`. Then `400 VALIDATION_FAILED`, `field = "to"`. When `from=2026-10-30&to=2026-10-30`. Then `200`.

**AC-M6-33** (ngày cực đoan, BR-M6-15) When `from=0001-01-01&to=9999-12-31`. Then `200`, mọi dòng. When `from=9999-12-31`. Then `200`, `items = []`. When `to=0001-01-01`. Then `200`, `items = []`. When `from=0001-01-01` một mình, `to=9999-12-31` một mình. Then `200`. When `from` hoặc `to` = `2026-02-30`, `2026-13-01`, `2026-00-10`, `2026-1-5`, `30/10/2026`, `20261030`, `2026-10-30T00:00:00`, `0000-01-01`, `10000-01-01`, `-2026-10-30`, `abc`, rỗng. Then `400 VALIDATION_FAILED`. Ở mọi trường hợp: không `500`.

### 10.3. Phân trang (UC-M6-02, UC-M6-01)

**AC-M6-34** Given 120 dòng máy khớp. When `GET /warranty` không `limit`, rồi lần lượt theo `next_cursor`. Then trang 1: 50 dòng, `next_cursor` khác null; trang 2: 50 dòng; trang 3: 20 dòng, `next_cursor = null`; `total = 120` ở cả ba trang; hợp ba trang không trùng, không thiếu `invoice_detail_id`, đúng thứ tự `sold_at` giảm dần.

**AC-M6-35** When `limit=1` và `limit=200`. Then `200` với tối đa 1 và 200 dòng. When `limit=0`, `201`, `-1`, `abc`, `1.5`. Then `400 VALIDATION_FAILED` (`field = "limit"`).

**AC-M6-36** When `cursor=abc`, `cursor=` chuỗi base64 giải ra không đúng khóa, chuỗi 10.000 ký tự. Then `400 VALIDATION_FAILED` (`field = "cursor"`), không `500`. Given cursor hợp lệ do người dùng cửa hàng A lấy, dùng bởi người dùng cửa hàng B. Then chỉ trả dòng của cửa hàng B.

**AC-M6-37** Given trang 1 đã lấy; sau đó hóa đơn mới tạo máy mới hơn. When lấy trang 2 bằng `next_cursor`. Then không có dòng nào đã ở trang 1, không mất dòng nào đúng thứ tự; dòng mới chỉ xuất hiện khi tải lại từ trang đầu.

**AC-M6-38** Given `q` khớp 120 dòng (ví dụ khách có 120 máy). When tìm với `limit=50` rồi theo `next_cursor`. Then 50, 50, 20; `total = 120`; không trùng, không thiếu.

### 10.4. Chi tiết và dữ liệu (UC-M6-03)

**AC-M6-39** Given máy bán cho khách K với `warranty_days = 365`. When `GET /warranty/{invoice_detail_id}`. Then `200`, `data` có đủ các trường mục 6.5 với giá trị đúng: `product_name`, `sku`, `serial`, `invoice_code`, `sold_at`, `warranty_days = 365`, `warranty_start_date`, `warranty_end_date`, `status`, `days_remaining`, `customer.name`, `customer.phone` đầy đủ, `customer.is_deleted = false`; không có `match_type`.

**AC-M6-40** (E1, UC-M6-03) When `GET /warranty/{id}` với: id ngẫu nhiên không tồn tại; id của cửa hàng khác; dòng của hóa đơn `PENDING_PAYMENT`; dòng của hóa đơn `CANCELLED`; dòng `COMBO_PARENT`; dòng không có serial. Then mỗi lần `404 NOT_FOUND` cùng `code`, `message`. When id = `abc`, `123`, rỗng. Then `400 VALIDATION_FAILED` (hoặc theo ghi chú 6.4).

**AC-M6-41** Given combo bán, thành phần có bảo hành và serial (dòng `COMBO_CHILD`). When tra theo serial. Then `line_type = COMBO_CHILD`, `combo_parent_product_name` = tên combo; kết quả không chứa dòng `COMBO_PARENT`.

**AC-M6-42** (DC-M6-9) Given hóa đơn bán lẻ ẩn danh. Then `customer = null`. Given máy bán cho khách K đã xóa mềm (tên `Nguyễn Văn A`, `phone = 0912345678` còn trong dòng Customer). When tra chi tiết bằng `GET /warranty/{id}`, tìm theo serial, tìm theo mã hóa đơn, `GET /warranty`. Then `200`, `customer = { id, name = "Nguyễn Văn A", phone = null, is_deleted = true }` ở mọi truy vấn và mọi vai trò; chuỗi `0912345678` không xuất hiện ở bất kỳ đâu trong response; không `500`. Giao diện chi tiết hiện tên kèm nhãn "Đã xóa", không hiện SĐT.

**AC-M6-43** (DC-M6-9) Given khách K1 đã xóa mềm với `phone = 0912345678` có máy m1, và khách K2 (chưa xóa) được cấp lại cùng `phone` có máy m2. When `q = 0912345678`, `+84912345678`. Then trả đúng m2 (`match_type = PHONE`, `customer.is_deleted = false`, `phone` đầy đủ), **không** có m1. When `q` = serial của m1. Then trả m1 với `customer.phone = null`, `is_deleted = true`. Given K1 xóa mềm và không có khách nào dùng lại SĐT. When `q = 0912345678`. Then `200`, `items = []`.

**AC-M6-44** Given khách đổi SĐT từ `0912345678` sang `0987654321` sau khi mua. When `q = 0912345678`. Then không trả máy của khách đó. When `q = 0987654321`. Then trả; `customer.phone = 0987654321`.

### 10.5. Quyền, bảo mật, chỉ đọc

**AC-M6-45** (không lộ dữ liệu nhạy cảm, BR-M6-17) Given máy có `cost_price > 0`, thanh toán nhiều phương thức. When ADMIN, MANAGER, STAFF gọi ba endpoint (kể cả `q` khớp, chi tiết, danh sách). Then không khóa JSON nào ở bất kỳ cấp nào có tên chứa `cost`, `purchase`, `average_cost`, `stock`, `payment`, `paid`, `account`, `balance`, `loyalty`, `email`, `address`, `created_by`, `selling_price`, `amount`; tập khóa của `WarrantyItem` đúng bằng mục 6.5 (kiểm bằng quét tự động, cả khi `customer` null).

**AC-M6-46** When gọi ba endpoint không có `Authorization`; token sai chữ ký; token hết hạn; token bị thu hồi (đổi mật khẩu, `tokenVersion` đổi). Then `401` với mã lần lượt `AUTH_TOKEN_INVALID`, `AUTH_TOKEN_INVALID`, `AUTH_TOKEN_EXPIRED`, `AUTH_TOKEN_REVOKED`.

**AC-M6-47** Given người dùng không có `sale.create` (kiểm bằng test đơn vị của dependency nếu không cấu hình được tài khoản thật; ghi BLOCKED nếu không dựng được). When gọi ba endpoint. Then `403 PERMISSION_DENIED`. Given ADMIN, MANAGER, STAFF mặc định. Then `200`.

**AC-M6-48** Given người dùng bị buộc đổi mật khẩu. When gọi ba endpoint. Then `403 AUTH_MUST_CHANGE_PASSWORD`. Given tài khoản bị khóa. Then `403 AUTH_ACCOUNT_LOCKED` hoặc `401` theo bộ kiểm token chung.

**AC-M6-49** (D14, BR-SUB-03; bật `ENFORCE_SUBSCRIPTION_READ_ONLY`) Given thuê bao `EXPIRED`. When gọi ba endpoint. Then `200` (không `SUBSCRIPTION_READ_ONLY`, không `ENTITLEMENT_REQUIRED`). Given `CANCELLED` đã hết kỳ: `200`. Ghi chú QA: nếu không bật được cờ thì ghi BLOCKED, không coi là PASS.

**AC-M6-50** (BR-M6-01) Given đếm bản ghi `invoice_details`, `invoices`, `customers`, `operation_history` trước. When gọi ba endpoint nhiều lần (mọi vai trò, mọi trường hợp lỗi và thành công). Then số bản ghi và dấu băm nội dung `invoice_details` không đổi, không có dòng `OperationHistory` mới. When `POST`, `PUT`, `PATCH`, `DELETE` tới `/warranty`, `/warranty/search`, `/warranty/{id}`. Then không `2xx` (`404` hoặc `405`).

**AC-M6-51** (idempotency không áp dụng) When gọi cùng yêu cầu `GET` 3 lần liên tiếp, có và không có `X-Device-Id`. Then ba phản hồi cùng `items`, cùng thứ tự; không yêu cầu `id` chứng từ; không `DUPLICATE_REQUEST`.

**AC-M6-52** (đồng thời) Given hai người cùng tra một serial; trong lúc đó M8 ghi phiếu trả `COMPLETED` cho máy. When cả hai tra lại sau khi giao dịch xong. Then cả hai thấy `RETURNED`; không phản hồi `5xx` ở bất kỳ lần gọi nào.

**AC-M6-53** (hiệu năng, theo Q-M6-06) Given 10.000 dòng serial `COMPLETED` trong một cửa hàng. When tìm theo serial, mã hóa đơn, SĐT; một trang `GET /warranty` 50 dòng. Then p95 ≤ 500 ms (tìm) và ≤ 1.000 ms (danh sách) trên 100 lần; `EXPLAIN` truy vấn tìm serial không quét tuần tự toàn bảng `invoice_details`.

### 10.6. Giao diện

**AC-M6-54** (đường vào) Given STAFF, MANAGER, ADMIN (mỗi vai trò) đã đăng nhập. When mở tab Thêm. Then thấy hàng "Tra cứu bảo hành"; chạm 1 lần (sau tab Thêm: tổng 2 lần chạm kể từ màn bất kỳ có thanh dưới) mở màn Tra cứu có ô tìm kiếm và ba tab, không trống. Thanh dưới không có mục Bảo hành ở cả ba vai trò. Given người không có `sale.create`. Then hàng bị ẩn.

**AC-M6-55** Given đang ở màn Tra cứu. When bấm Back. Then về menu Thêm. Given đang ở chi tiết. When Back. Then về danh sách với `q`, tab, vị trí cuộn như trước.

**AC-M6-56** Given mở màn lần đầu. Then tab "Còn bảo hành" được chọn, danh sách tải bằng `status=ACTIVE&limit=50`, ô tìm kiếm rỗng; hiển thị chỉ báo tiến trình trong lúc tải.

**AC-M6-57** Then ba tab có nhãn chữ "Còn bảo hành" (xanh), "Sắp hết hạn" (cam), "Hết bảo hành" (xám) và chip trạng thái trên thẻ có chữ trùng nhãn; chip `RETURNED` là "Đã trả hàng", chip `NO_WARRANTY` là "Không có hạn bảo hành", cả hai có kiểu khác ba màu trên; tương phản chữ/nền ≥ 4,5:1 ở sáng và tối (đo bằng công cụ).

**AC-M6-58** (E1) Given ô tìm kiếm rỗng hoặc chỉ khoảng trắng. Then nút Tìm mờ và bấm phím tìm không gửi yêu cầu. Given gõ/dán 150 ký tự. Then ô giữ tối đa 100 ký tự.

**AC-M6-59** (A1) Given bấm quét camera, quét mã `SN-889922`. Then ô tìm kiếm có `SN-889922` và tự gửi `GET /warranty/search`. Given mã quét có ký tự điều khiển. Then ứng dụng báo lỗi dưới ô (từ `400`), không treo.

**AC-M6-60** (E7) Given người dùng bấm "Từ chối" ở hộp xin quyền camera. Then hiện thông báo; nhập tay và tìm vẫn dùng được. Given người dùng đóng hộp xin quyền bằng nút Back (hoặc chạm ngoài hộp). Then **không** coi là từ chối vĩnh viễn: không hiện hướng dẫn mở Cài đặt, không ghi nhớ "đã từ chối"; lần chạm quét kế tiếp hộp xin quyền hiện lại. Chỉ khi hệ thống báo không thể hỏi lại (từ chối vĩnh viễn) thì hiện hướng dẫn mở Cài đặt ứng dụng. Mọi trường hợp: nhập tay dùng được, không văng ứng dụng.

**AC-M6-61** (trạng thái rỗng) Given tab không có máy. Then hiện đúng chữ ở mục 8.3 của tab đó. Given tìm `NOPE-000` không có kết quả. Then "Không tìm thấy máy với «NOPE-000»" và không hiện nút "Thử lại".

**AC-M6-62** (mất mạng/lỗi, E4) Given tắt mạng rồi bấm Tìm hoặc đổi tab. Then hiện lỗi và nút "Thử lại", `q` và tab giữ nguyên, không văng ứng dụng. When bật mạng và bấm "Thử lại". Then gửi lại đúng yêu cầu và hiện kết quả. Given lỗi ở trang kế. Then các mục đã tải còn nguyên, dòng "Không tải được. Thử lại" ở cuối; bấm lại tải đúng trang kế, không trùng mục.

**AC-M6-63** Given máy chủ trả `5xx` hoặc quá thời gian. Then cùng hành vi AC-M6-62, không hiện nội dung kỹ thuật (stack trace, JSON thô).

**AC-M6-64** (đồng thời) Given gõ `A` bấm Tìm, rồi trong lúc yêu cầu `A` đang tải gõ `B` bấm Tìm ngay. Then nút Tìm và ba tab vẫn bấm được khi đang tải (không mờ, không bị khóa); khi phản hồi của `A` về **sau** `B`: màn chỉ hiện kết quả của `B`, không nháy sang `A`; khi phản hồi của `A` về **trước** `B`: kết quả `A` không được áp dụng (hoặc bị thay hoàn toàn bởi `B`), kết quả cuối cùng luôn là của `B`. Tương tự đổi tab liên tiếp: chỉ áp dụng tab chọn sau cùng. Lỗi của yêu cầu cũ (mạng, `429`, `400`) không hiện nếu đã có yêu cầu mới hơn.

**AC-M6-65** (cuộn phân trang) Given danh sách 120 dòng. When cuộn tới mục thứ 5 từ cuối của mỗi trang. Then gửi đúng một yêu cầu trang kế (không gửi trùng khi đang tải); tới trang cuối (`next_cursor = null`) không gửi thêm; tổng số thẻ hiển thị = 120, không trùng.

**AC-M6-66** (chi tiết) Given chạm một thẻ. Then màn chi tiết hiện đủ các mục 8.4; nhãn trạng thái bằng chữ; "Còn N ngày" / "Hết hạn hôm nay" / "Quá hạn N ngày" đúng với `days_remaining` (0 → "Hết hạn hôm nay"); khách ẩn danh → "Khách lẻ"; khách xóa mềm → tên kèm nhãn "Đã xóa", không hiện SĐT; không có nút nào tên chứa "Sửa chữa", "Tiếp nhận".

**AC-M6-67** (chia sẻ, UC-M6-04) Given chi tiết bất kỳ trạng thái. When bấm Chia sẻ. Then mở bảng chia sẻ hệ thống với một ảnh chứa tên sản phẩm, serial, ngày mua, ngày hết hạn (hoặc "Không có hạn bảo hành"), nhãn trạng thái bằng chữ, mã hóa đơn, tên khách; ảnh không chứa SĐT khách, giá bán, giá vốn, tồn, thanh toán (theo Q-M6-04). Given hủy bảng chia sẻ. Then quay về chi tiết, không lỗi. Given không vẽ được ảnh. Then báo lỗi và "Thử lại". Khớp thời điểm: xem AC-M6-75.

**AC-M6-68** (đổi ngày) Given màn đang mở trên tab `EXPIRING` và ngày VN đổi (qua 00:00). When ứng dụng trở lại tiền cảnh. Then danh sách tải lại trang đầu; máy có hạn là ngày hôm qua không còn ở `EXPIRING`.

**AC-M6-69** (bền trạng thái có chủ ý) Given đã nhập `q`, chọn tab và danh sách đã hiển thị. When xoay màn hình. Then `q`, tab được giữ. When tiến trình bị thu hồi (ví dụ `adb shell am kill`) rồi mở lại ứng dụng vào màn Tra cứu. Then `q` và tab được khôi phục; danh sách **không** hiện ngay từ dữ liệu cũ mà được tải lại từ máy chủ (chỉ báo tiến trình rồi kết quả mới); không có tệp hay bản lưu cục bộ nào chứa tên hoặc SĐT khách còn lại ngoài vùng cache của phiên (kiểm bằng xem thư mục dữ liệu ứng dụng).

**AC-M6-70** (401, 403 giữa chừng) Given token hết hạn khi bấm Tìm. Then chuyển về đăng nhập. Given `403 PERMISSION_DENIED`. Then hiện "Bạn không có quyền tra cứu bảo hành", không có "Thử lại".

**AC-M6-71** (không liên kết hóa đơn) Given STAFF xem máy do người khác bán. Then mã hóa đơn hiện dạng chữ, không có hành động mở chi tiết hóa đơn; không có lần gọi `/pos/invoices/{id}` nào từ màn M6.

**AC-M6-72** (`429`, DC-M6-10; kiểm qua Nginx, backend không bắt buộc) Given cấu hình Nginx giới hạn ~5 request/giây, burst ~20 cho `/api/v1/warranty` và `/api/v1/customers`. When gửi chuỗi ≥ 40 yêu cầu `GET /api/v1/warranty` trong 1 giây. Then các yêu cầu vượt burst nhận `429` với `error.code = RATE_LIMITED`; yêu cầu trong mức cho phép nhận `200`; sau khi ngừng ≥ 2 giây yêu cầu tiếp theo `200`. Given ứng dụng đang hiển thị danh sách 50 thẻ và một yêu cầu trang kế hoặc làm mới nhận `429`. Then danh sách 50 thẻ, `q`, tab, vị trí cuộn **giữ nguyên**, hiện thông báo "Thao tác quá nhanh" kèm "Thử lại"; bấm "Thử lại" sau khi chờ thì gửi lại đúng yêu cầu và thành công; không màn lỗi toàn trang, không văng ứng dụng. Given `429` ở lần tải trang đầu (chưa có dữ liệu). Then màn lỗi + "Thử lại" như AC-M6-62. Ghi chú QA: nếu môi trường thử không qua Nginx thì AC này BLOCKED (ghi rõ), kiểm hành vi ứng dụng bằng máy chủ giả trả `429`.

**AC-M6-73** (xóa dữ liệu cục bộ, BR-M6-25) Given đã xem chi tiết một số máy (bộ nhớ đệm `WarrantyItemCache` có dữ liệu) và đã chia sẻ ảnh (tệp ảnh trong vùng cache). When đăng xuất; hoặc phiên bị thu hồi (`401 AUTH_TOKEN_REVOKED`, `AUTH_TOKEN_EXPIRED`; đổi mật khẩu ở thiết bị khác rồi bấm Tìm). Then bộ nhớ đệm trống, thư mục ảnh chia sẻ không còn tệp nào của phiên; đăng nhập lại bằng tài khoản khác thì không thấy mục nào của phiên trước, kể cả thoáng qua.

**AC-M6-74** (W2 lỗi → W1) Given đang ở màn chi tiết (W2) của một máy lấy từ bộ nhớ đệm. When làm mới nhận `404 NOT_FOUND` hoặc `400 VALIDATION_FAILED`. Then hiện "Không tìm thấy thiết bị", mục tương ứng bị xóa khỏi bộ nhớ đệm, quay về màn Tra cứu (W1); mở lại cùng `invoice_detail_id` không hiện dữ liệu cũ.

**AC-M6-75** (ảnh chia sẻ khớp thời điểm) Given chi tiết đang mở. When bấm Chia sẻ và làm mới thành công. Then ngày hết hạn, trạng thái, "Còn N ngày" trong ảnh bằng giá trị của phản hồi vừa tải (so khớp với `GET /warranty/{id}`); ảnh không có dòng "Tại thời điểm xem". Given làm mới thất bại (tắt mạng, `429`, `5xx`). When bấm Chia sẻ. Then vẫn cho chia sẻ, ảnh có dòng "Tại thời điểm xem hh:mm dd/MM/yyyy" (giờ VN của lần tải gần nhất); giờ đó không muộn hơn lúc bấm. Given chi tiết mở qua 00:00 giờ VN và làm mới thất bại. Then ảnh không hiện "Còn N ngày" tính lại ở máy, chỉ hiện giá trị đã tải kèm dòng thời điểm.

**AC-M6-76** (dòng tóm tắt) Given hiển thị dòng "x còn bảo hành · y hết bảo hành" với x, y lấy từ trang đầu hoặc `total`. When cuộn tải thêm 2 trang. Then x và y không đổi; khi kéo làm mới (tải lại từ trang đầu) thì cập nhật theo dữ liệu mới.

---

## 11. Truy vết

### 11.1. BR → AC

| BR | AC |
|---|---|
| BR-M6-01 | AC-M6-50, 51 |
| BR-M6-02 | AC-M6-16, 18, 19, 36 |
| BR-M6-03 | AC-M6-07, 17, 40, 41 |
| BR-M6-04 | AC-M6-22, 23, 24, 25, 68 |
| BR-M6-05 | AC-M6-24, 25 |
| BR-M6-06 | AC-M6-10, 26, 27, 29 |
| BR-M6-07 | AC-M6-28 |
| BR-M6-08 | AC-M6-11, 12, 13, 58 |
| BR-M6-09 | AC-M6-01, 02, 03, 14, 15 |
| BR-M6-10 | AC-M6-05, 06, 43, 44 |
| BR-M6-11 | AC-M6-07 |
| BR-M6-12 | AC-M6-08, 09, 10 |
| BR-M6-13 | AC-M6-20, 21, 30, 31 |
| BR-M6-14 | AC-M6-34, 35, 36, 37, 38 |
| BR-M6-15 | AC-M6-31, 32, 33 |
| BR-M6-16 | AC-M6-39, 42, 43, 44, 66 |
| BR-M6-17 | AC-M6-18, 45, 67 |
| BR-M6-18 | AC-M6-46, 47, 48, 49 |
| BR-M6-19 | AC-M6-09, 10 |
| BR-M6-20 | AC-M6-54, 55 |
| BR-M6-21 | AC-M6-62, 63, 68, 72 |
| BR-M6-22 | AC-M6-67, 75 |
| BR-M6-24 | AC-M6-72 |
| BR-M6-25 | AC-M6-69, 73, 74 |
| BR-M6-26 | AC-M6-76 |
| BR-M6-23 | AC-M6-53 |

### 11.2. Tiêu chuẩn nghiệm thu RM 6.6.10 → AC

| Tiêu chuẩn RM | AC |
|---|---|
| 1. Tìm serial `SN-889922` ra đúng hóa đơn, hạn = ngày bán + số ngày (giờ VN) | AC-M6-01, 02 |
| 2. Còn 20 ngày `EXPIRING`; quá hạn `EXPIRED` | AC-M6-22, 23, 24, 25 |
| 3. Trả máy ở M8 → `RETURNED` | AC-M6-10, 26, 27, 29 |
| 4. Tìm theo SĐT trả mọi thiết bị của khách | AC-M6-05, 06, 38 |

### 11.3. Luồng ngoại lệ → AC (mỗi E có ít nhất một AC)

| E | AC |
|---|---|
| UC-01 E1 | AC-M6-11, 58 |
| UC-01 E2 | AC-M6-12, 13, 59 |
| UC-01 E3 | AC-M6-04, 61 |
| UC-01 E4 | AC-M6-62, 63, 64, 72 |
| UC-01 E5, E6 | AC-M6-46, 47, 70 |
| UC-01 E7 | AC-M6-60 |
| UC-02 E1 | AC-M6-62 |
| UC-02 E2 | AC-M6-46, 47, 70 |
| UC-02 E3 | AC-M6-61 |
| UC-02 E4 | AC-M6-30, 32, 33 |
| UC-03 E1 | AC-M6-40 |
| UC-03 E1 (cả 404, 400 và đệm) | AC-M6-40, 74 |
| UC-03 E2, E3, E4 | AC-M6-62, 46, 40 |
| UC-03 E5 (429) | AC-M6-72 |
| UC-04 E1, E2 | AC-M6-67, 75 |

### 11.4. Bảng dữ liệu (DB)

| Bảng (DB spec) | Cột đọc | Dòng DB |
|---|---|---|
| `InvoiceDetail` (`invoice_details`) | `invoiceDetailId`, `invoiceId`, `lineType`, `parentDetailId`, `productId`, `quantity`, `serialNumber`, `warrantyDays`, `warrantyStartDate`, `warrantyEndDate`, `returnedQuantity` | 496-523 |
| `Invoice` (`invoices`) | `invoiceId`, `storeId`, `invoiceCode`, `customerId`, `completedAt`, `status` | 460-494 |
| `Product` (`products`) | `productId`, `name`, `sku` | (không đọc giá nhập, giá vốn, tồn) |
| `Customer` (`customers`) | `customerId`, `name`, `phone`, `is_deleted` (DB: `deletedAt`) | 423-437 |

Truy vết nguồn: BR-PRD-09 (SS 180), BR-RET-01 (SS 216), BR-SEC-01/02 (SS 287-288), BR-SUB-03 (SS 281), D1, D2, D3, D14, D18 (SS 38-55), `sale.create` (SS 304), RM 4.4, 4.6, 4.7, 5, 6.5 (645, 671, 679, 688), 6.6, 6.8 (885, 891, 895).

---

## 12. Biên và số liệu (tóm tắt cho QA)

| Mục | Giá trị |
|---|---|
| Ngưỡng `EXPIRING` | 30 ngày (hằng); biên 31, 30, 29, 1, 0, −1 |
| Ranh giới ngày | 00:00 giờ VN; hạn lưu `23:59:59+07` (`16:59:59Z`) |
| `q` | 1..100 ký tự sau khi cắt; 100 → `200`, 101 → `400` |
| Serial lưu | ≤ 100 ký tự (cột `String(100)`) |
| `limit` | mặc định 50; 1 và 200 hợp lệ; 0, 201, −1 → `400` |
| `from`, `to` | `YYYY-MM-DD`; `0001-01-01..9999-12-31` hợp lệ; `from > to` → `400` |
| `status` | 5 giá trị, chữ hoa; khác → `400` |
| `warranty_days` | 0 → `NO_WARRANTY`; 1..36500 hợp lệ ở M5 (36501, −1 bị `400` ở M5) |
| Dòng serial | `quantity = 1.000`; `RETURNED` khi `returned_quantity >= 1.000` |
| Hiệu năng (đề xuất) | 10.000 dòng: tìm p95 ≤ 500 ms; trang p95 ≤ 1.000 ms |
| Giới hạn tần suất (Nginx) | ~5 request/giây, burst ~20, `/api/v1/warranty` và `/api/v1/customers`; vượt → `429 RATE_LIMITED` |
| Khách xóa mềm | `phone = null`, `is_deleted = true`, tên vẫn hiện; tìm theo SĐT không trả |
| Thống kê spec v1.1 | 4 UC, 26 BR (BR-M6-01..26), 76 AC (AC-M6-01..76), 9 câu hỏi (8 mở, Q-M6-02 đã đóng) |

---

## 13. Câu hỏi mở (còn 8 câu chưa chốt; Q-M6-02 đã đóng bằng DC-M6-9)

| Mã | Câu hỏi | Mặc định BA đề xuất | Trích |
|---|---|---|---|
| Q-M6-01 | `from`, `to` của `GET /warranty` lọc theo **ngày bán** hay theo **hạn bảo hành** (`warranty_end_date`)? Roadmap chỉ ghi `from`, `to` (RM 784) | Ngày bán (cùng nghĩa `from`, `to` của chứng từ ở RM 4.4, `GET /pos/invoices`) | RM 784, 4.4 |
| Q-M6-02 | **ĐÃ ĐÓNG 2026-10-30 → DC-M6-9:** khách xóa mềm: `customer.phone = null`, tên vẫn hiện, nhãn "Đã xóa"; tìm theo SĐT không gộp máy của khách đã xóa (lý do: SĐT có thể được cấp lại; yêu cầu xóa dữ liệu cá nhân) | (đã chốt) | DC-M6-9; DB 436 |
| Q-M6-03 | Dòng có serial nhưng sản phẩm hiện không `track_warranty` (M5 vẫn nhận serial) và `warranty_days = 0`: có tính là dòng máy `NO_WARRANTY` không? Mã không thể biết cờ lúc bán (chỉ cờ hiện tại) | Có: mọi dòng `COMPLETED` có serial là dòng máy | RM 777; QA M6 quan sát |
| Q-M6-04 | Ảnh chia sẻ: có SĐT khách không? có tên cửa hàng không (M6 không có API trả tên cửa hàng; lấy từ phiên đăng nhập nếu ứng dụng đã có)? Có giá bán không? | Có tên khách, **không** SĐT, không giá; tên cửa hàng nếu ứng dụng đã có sẵn, nếu không thì bỏ | RM 793; AF 319 |
| Q-M6-05 | Thứ tự danh sách `/warranty`: ngày bán mới nhất trước cho mọi tab, hay tab `EXPIRING` theo hạn gần nhất trước? Giao diện V1 có cần bộ lọc ngày bán không? | Ngày bán mới nhất trước cho mọi tab; giao diện V1 không có bộ lọc ngày (chỉ API) | RM 784 |
| Q-M6-06 | Có chấp nhận mục tiêu hiệu năng p95 ≤ 500 ms (tìm) và ≤ 1.000 ms (trang 50 dòng) với 10.000 dòng serial không? | Chấp nhận như đề xuất | QA M6 (hiệu năng BLOCKED) |
| Q-M6-07 | Chi tiết máy `RETURNED` có cần ngày trả/mã phiếu trả không (cần đọc `ReturnOrder`, ngoài danh sách bảng đọc ở RM 771)? Có cần cờ "đang chờ duyệt trả" khi phiếu `PENDING_APPROVAL`? | Không (V1 chỉ dùng `returned_quantity`) | RM 771; M8-R5 |
| Q-M6-08 | Dữ liệu khách hiện có: `Customer.phone` đã chuẩn hóa dạng `0xxxxxxxxx` hết chưa (nếu có bản ghi cũ dạng `+84…` thì khớp SĐT bằng nhau sẽ sót)? Serial lưu trong DB có bản ghi dạng Unicode NFD (so với NFC của `q`)? | Dev/Architect kiểm dữ liệu thật trước khi làm; nếu có lệch thì chuẩn hóa dữ liệu hoặc chuẩn hóa hai phía khi so | `customers/schemas.py::normalize_phone` |
| Q-M6-09 | M5 phân biệt hoa thường khi chặn trùng serial (`sn-1` bán được khi `SN-1` đã bán). Có nên đổi M5 thành không phân biệt hoa thường để tránh hai máy khác nhau trùng chữ thường (M6 đã xử lý được cả hai, BR-M6-19)? Quyết định ở M5, ngoài phạm vi M6 | Chưa đổi M5; M6 trả cả hai | BR-PRD-09; QA M6 |

---

## 14. Mâu thuẫn giữa các tài liệu và với mã

1. **RM 235 (bảng 4.6)** ghi thanh dưới của STAFF là "Bán hàng · Bảo hành · Đổi trả · Thêm" **mâu thuẫn DC-M6-6** (không tab thanh dưới). Mã hiện chỉ có Bảo hành trong menu Thêm (`MoreMenuEntries.kt:160`).
2. **RM 645, 732, 754** ("STAFF chỉ thấy hóa đơn của mình", `[CẦN DUYỆT]` ở 754) **mâu thuẫn DC-M6-1**: M6 cho STAFF xem máy của cả cửa hàng (tiền lệ ngoại lệ M4, RM 645, 596). RM 768 nói "đã chốt tra cứu cho cả STAFF" nhưng không nói phạm vi cửa hàng.
3. **RM 784** liệt kê `status` gồm 4 giá trị, thiếu `NO_WARRANTY` (DC-M6-3); chưa có `limit`, `match_type`, định dạng `from`, `to`, mặc định phân trang.
4. **RM 775, 805** còn `[NHÁP]` cho ngưỡng 30 ngày; đã chốt DC-M6-4.
5. **RM 776 (M6-R2)** ghi `RETURNED` khi `returnedQuantity` "bằng" số lượng; DB ràng buộc `returned_quantity <= quantity` nên `>=` và `=` tương đương; BR-PRD-09 cho bán lại serial đã trả (hai bản ghi) mà RM 776 không nói; QA M6 coi là mâu thuẫn, nay giải quyết bằng DC-M6-8.
6. **RM 688 (`/pos/invoices?q`)** tìm serial, mã, SĐT theo **chứa chuỗi, không phân biệt hoa thường** (`ilike` `%q%`, `pos/repository.py:68`), còn M6 khớp **chính xác**. Khác biệt có chủ ý (DC-M6-2); nhắc để tránh dùng chung hàm.
7. **DB 436 (Customer)** dùng `deletedAt`, mã dùng `is_deleted` (`db/models/customer.py:43`) và `status`; DB 436 ghi `(storeId, phone)` "duy nhất nếu có, chỉ xét chưa xóa" khớp mã.
8. **DB 513-523 (InvoiceDetail)** không có `storeId`; truy vấn M6 phải nối `Invoice` để cách ly cửa hàng. Chỉ mục serial hiện có `(productId, serialNumber)` không phục vụ tìm theo `lower(serial)` không biết sản phẩm (mục 6.7).
9. **BR-PRD-09 (SS 180)** nói serial "duy nhất trên các dòng đã bán chưa trả của cùng sản phẩm"; hai sản phẩm khác nhau trùng serial và `SN-1` với `sn-1` đều hợp lệ → tra cứu cần trả nhiều kết quả (DC-M6-2).
10. **RM 4.4 (dòng 218)** ghi `{items, nextCursor, total?}` nhưng cùng tài liệu 4.7 và M5 dùng `next_cursor`; spec này theo `next_cursor`. RM 4.4 không ghi `limit` mặc định (spec này 50 theo M5).
11. **AF 46** ghi `warranty` "chỉ tra cứu theo serial/số điện thoại", thiếu mã hóa đơn (RM 761 có).
12. **`WarrantyScreen.kt`** rỗng nhưng đường vào menu đã có; QA M6-BUG-02 nhận ra, không phải mâu thuẫn tài liệu mà là thiếu màn đích.
13. **RM M6-R6 (dòng 782 bản hiện hành)** còn ghi khách xóa mềm vẫn hiện SĐT "đề xuất Q-M6-02"; **mâu thuẫn DC-M6-9** (SĐT `null`, không gộp khi tìm theo SĐT). Spec này (v1.1) thắng; RM cần sửa (mục 15).
14. **RM 767 và dòng 120-121** ghi "Chưa có mã" đúng ở thời điểm hiện tại; phải đổi thành "đã có mã" khi M6 xong (chỉ đạo 2026-10-30), kẻo tài liệu lệch với mã.
15. **Nginx và backend:** giới hạn tần suất `/api/v1/warranty` và `/api/v1/customers` chỉ ở Nginx (DC-M6-10); `RATE_LIMITED` (429) có trong danh mục lỗi RM 5 nhưng backend ứng dụng chưa chắc kiểm (không bắt buộc). Hai lớp có thể lệch ngưỡng; QA kiểm AC-M6-72 qua Nginx.
16. **Điểm "M6-R1..R7" của RM hiện hành** đã được người giao việc cập nhật nên số dòng trích trong mục 14.1-14.4 ở trên (RM 235, 645, 732, 754, 775-805) là số dòng của bản trước; nội dung các điểm 1-4 đã được xử lý trong RM hiện hành.

---

## 15. Đề xuất sửa đặc tả gốc (BA không sửa; người có quyền quyết định)

**`PROJECT_MODULES_ROADMAP.md`: cần sửa thêm sau v1.1 (số dòng theo bản RM hiện hành, đã bị người giao việc cập nhật một phần)**
- Dòng 782 (M6-R6): sửa câu "khách đã xóa mềm vẫn hiện tên, SĐT đang lưu kèm `is_deleted = true` (đề xuất, Q-M6-02)" thành "khách đã xóa mềm: `customer = { id, name, phone: null, is_deleted: true }`, tên hiện, SĐT che; tìm theo SĐT không gộp máy của khách đã xóa, vẫn tìm được bằng serial hoặc mã hóa đơn (chủ dự án chốt 2026-10-30; lý do SĐT có thể cấp lại và yêu cầu xóa dữ liệu cá nhân; m6-spec DC-M6-9)". Cũng sửa M6-R5 (dòng 781) nếu có câu về tìm theo SĐT: chỉ khách chưa xóa.
- Dòng 783 (M6-R7): thêm "Nginx giới hạn ~5 request/giây, burst ~20 cho `/api/v1/warranty` và `/api/v1/customers`, vượt → `429 RATE_LIMITED`; ứng dụng giữ danh sách đang hiển thị khi gặp `429`" và "danh sách không lưu qua thu hồi tiến trình (chỉ lưu `q` và tab); bộ nhớ đệm và ảnh chia sẻ bị xóa khi đăng xuất hoặc phiên bị thu hồi".
- Dòng 767 (6.6.2) và dòng 120-121 (bảng hiện trạng mục 3): hiện còn "Chưa có mã"; **khi M6 được cài đặt phải đổi sang "đã có mã"** (backend có module `warranty` với ba route; `WarrantyScreen` có nội dung), kèm ngày và kết quả QA. Hiện tại (2026-10-30) vẫn chưa có mã nên chưa đổi.
- Dòng 65 (bảng module): giữ nguyên.
- Các mục dưới đây là danh sách v1.0 theo số dòng **cũ**; phần lớn đã được áp dụng (4.4 `limit`, 4.6 thanh dưới, ghi chú M5 ở dòng 647, 690, 734, 756, M6-R1..R7). Chỉ cần đối chiếu lại, không làm lại.
- Dòng 218 (4.4): thêm "`limit` mặc định 50; `limit` ngoài 1..200 → `400`".
- Dòng 235 (4.6, hàng STAFF): bỏ "Bảo hành" khỏi thanh điều hướng dưới, thành "Bán hàng · Đổi trả · Thêm" (sau khi đối chiếu mã thanh điều hướng thật); thêm câu "Tra cứu bảo hành nằm trong menu Thêm cho mọi người có `sale.create` (chốt 2026-10-30)".
- Dòng 645 (ghi chú M5): thêm ngoại lệ "`GET /warranty*` của M6 cũng cho mọi vai trò có `sale.create` xem máy đã bán của cả cửa hàng (chốt 2026-10-30)". Dòng 732, 754: thêm ghi chú trỏ M6.
- Dòng 765 (6.6.2): "Chưa có mã (giữ chỗ)" → "Spec đầy đủ: `frontend/doc/specs/m6-spec.md`; chưa có mã".
- Dòng 768 (6.6.3): thêm "STAFF tra cứu toàn bộ máy của cửa hàng (chốt 2026-10-30)".
- Dòng 775 (M6-R1): bỏ `[NHÁP]`; ghi công thức theo ngày lịch giờ VN: `days_remaining = ngày hết hạn − hôm nay`; `ACTIVE` > 30, `EXPIRING` 0..30, `EXPIRED` < 0.
- Dòng 776 (M6-R2): "`returnedQuantity >= quantity`"; thêm "máy trả rồi bán lại cùng serial có hai bản ghi, mới nhất trước".
- Thêm **M6-R4** sau dòng 777: `NO_WARRANTY` cho `warranty_days = 0`; **M6-R5**: tìm serial không phân biệt hoa thường, khớp chính xác; SĐT chuẩn hóa; mã hóa đơn chính xác; hợp kết quả kèm `match_type`.
- Dòng 783-785 (bảng API): đổi tên tham số sang `snake_case` (`invoice_detail_id`); thêm `limit`, `cursor` cho `/warranty/search`; `status` thêm `NO_WARRANTY`; `from`, `to` là `YYYY-MM-DD` giờ VN.
- Dòng 787: "Mã lỗi riêng M6: không có (dùng `VALIDATION_FAILED`, `PERMISSION_DENIED`, `NOT_FOUND`)".
- Dòng 790: thêm luồng nhiều kết quả, `NO_WARRANTY`, 404.
- Dòng 793: ghi "đường vào: menu Thêm; ba tab chỉ ba trạng thái `ACTIVE`, `EXPIRING`, `EXPIRED`; `RETURNED` và `NO_WARRANTY` hiện ở kết quả tìm kiếm và chi tiết".
- Dòng 799-802: thêm tiêu chuẩn: (5) biên 31/30/29/1/0/−1 ngày; (6) tìm không phân biệt hoa thường; (7) không lộ giá vốn/giá nhập; (8) ngày cực đoan không `500`.
- Dòng 805: bỏ `[NHÁP]`.

**`SYSTEM_SPECIFICATION.md`**
- Dòng 180 (BR-PRD-09): thêm "Tra cứu bảo hành (M6) không phân biệt hoa thường, khớp chính xác, tối đa 100 ký tự; hai serial khác hoa thường được coi là khác nhau khi bán (M5) nhưng cùng khớp một lần tra".
- Đề xuất mục BR mới (ví dụ `BR-PRD-10 Tra cứu bảo hành`): trạng thái `ACTIVE`/`EXPIRING`/`EXPIRED`/`RETURNED`/`NO_WARRANTY`, ngưỡng 30 ngày, chỉ hóa đơn `COMPLETED`, chỉ đọc.
- Dòng 324-350 (ma trận 3.2): thêm hàng "Tra cứu bảo hành: ADMIN ✅, MANAGER ✅, STAFF ✅ (toàn cửa hàng)".
- Dòng 281 (BR-SUB-03): ghi rõ ví dụ "tra cứu bảo hành".

**`DATABASE_SPECIFICATION.md`**
- Dòng 513, 521: ghi chú `serialNumber` tối đa 100 ký tự; chỉ mục `(productId, serialNumber)` không phục vụ tra cứu không phân biệt hoa thường: Architect quyết chỉ mục bổ sung (mục 6.7).
- Dòng 436 (Customer): thống nhất `deletedAt` hay `is_deleted` với mã; ghi rằng `phone` được chuẩn hóa `0xxxxxxxxx` khi ghi (M4).
- Dòng 832: ghi M6 chỉ đọc `InvoiceDetail` qua `Invoice.storeId`.

**`AGENT_FRONTEND.md`**
- Dòng 46: "Chỉ tra cứu theo serial, số điện thoại, mã hóa đơn; đường vào từ menu Thêm".

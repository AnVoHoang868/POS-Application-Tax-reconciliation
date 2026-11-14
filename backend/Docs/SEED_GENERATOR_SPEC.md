# ĐẶC TẢ BỘ SINH DỮ LIỆU MẪU (SEED GENERATOR)
## Hệ Thống PosTax — dữ liệu bán hàng giả lập cho M13 (AI), M10, M11 và demo

| Mục | Giá trị |
|---|---|
| Phiên bản | 0.1 — bản nháp chờ chủ dự án duyệt |
| Ngày | 2026-11-08 |
| Mục tiêu | Sinh 12–15 tháng dữ liệu của 3 hộ kinh doanh **đi qua đúng logic các module đã xây** (M1, M2, M3, M5, M6, M7, M8, M9), có số liệu kỳ vọng để kiểm chứng |
| Thay thế | `seed.py` và `app/db/seeders/seed_data.py` hiện ghi thẳng vào bảng cũ `orders`/`payments`, không tạo hóa đơn, phiếu nhập, công nợ hay thu chi. Bộ sinh mới không dùng chúng; việc xóa file cũ là quyết định riêng |
| Căn cứ | Khảo sát mã nguồn ngày 2026-11-08 (service, controller, model, test helper); kế hoạch M10/M11 bản 1.1 (D-M11-01: phạm vi Nhóm 1); M13_IMPLEMENTATION_PLAN.md (8 công cụ, D-M13-06) |

---

## 0. Đọc nhanh

1. **Không ghi thẳng vào bảng.** Mọi chứng từ đi qua **HTTP API thật** của ứng dụng, chạy trong cùng tiến trình (`httpx.AsyncClient` + `ASGITransport(app)`), bằng tài khoản đúng vai trò. Nhờ vậy schema, kiểm quyền, controller, service và bất biến của từng module đều chạy, đúng như khi người dùng thật thao tác. Các ngoại lệ được liệt kê đóng ở mục 8.
2. **Lùi thời gian bằng một đồng hồ giả lập duy nhất** (thư viện `time-machine`). Mã nguồn đọc thời gian theo 4 cách khác nhau (mục 2.1), nên vá từng hàm `utcnow` là không đủ.
3. **Sự kiện chạy đúng thứ tự thời gian**, không bao giờ lùi. Nhờ vậy `stock_movements.seq`, giá vốn bình quân, số chứng từ và UUIDv7 đều tăng dần như dữ liệu thật.
4. **Có đáp án kèm theo.** Bộ sinh tự tính số kỳ vọng độc lập với server, so ngay với từng phản hồi, kiểm bất biến sau mỗi ngày giả lập, rồi ghi `manifest.json`. File này làm đáp án mẫu cho M13 (evals) và M11.
5. **Ba cửa hàng nằm ở ba vị trí so với ngưỡng 1 tỷ**: dưới xa, gần chạm (vượt 80%), và vượt trong quý 3/2026. Bộ dữ liệu vì vậy thử được cả cảnh báo ngưỡng của M11 (US-02, D-M11-03).

---

## 1. Kịch bản dữ liệu

### 1.1. Khoảng thời gian

* Từ **01/09/2025** đến **thời điểm chạy bộ sinh** (gọi là `T_end`, giờ thật). Khoảng này có trọn năm 2026 tới hôm nay, có kỳ so sánh năm trước, và có Tết Bính Ngọ (17/02/2026).
* Hai profile:
  * `small`: 30 ngày cuối, 3 cửa hàng, khoảng 4.500 hóa đơn. Dùng cho test và CI, chạy dưới 3 phút `[NHÁP]`.
  * `full`: toàn bộ khoảng trên, khoảng 60.000 hóa đơn. Dùng cho demo và M13. Ước tính 35–70 phút `[NHÁP]`, phải đo lại.

### 1.2. Ba cửa hàng

Doanh thu ở đây là doanh thu tính thuế theo M11-R2: dòng hóa đơn `COMPLETED` sau giảm, trừ tiền hoàn trả.

| Cửa hàng | Hồ sơ | Nhịp doanh thu 2026 | Lũy kế 2026 tại 08/11/2026 | Dùng để thử |
|---|---|---|---|---|
| **A — Tạp hóa Minh An** | 1 chủ (ADMIN), 1 thu ngân (STAFF) | ~720 triệu/năm, ~36 hóa đơn/ngày, trung bình ~55.000đ | ~615 triệu (~62% ngưỡng) | Nhóm 1 bình thường; thông báo doanh thu năm |
| **B — Tạp hóa Bình Minh** | ADMIN, 1 MANAGER, 1 STAFF; `refund_approval_threshold = 500.000` | ~950 triệu/năm, ~43 hóa đơn/ngày | ~810 triệu (**> 80%**) | Cảnh báo vàng; phiếu trả chờ duyệt |
| **C — Siêu thị mini Hòa Phát** | ADMIN, 1 MANAGER, 2 STAFF; có tài khoản ví điện tử; bật tích điểm | Tăng dần, **lũy kế vượt 1 tỷ giữa tháng 8/2026** | ~1,25 tỷ | Cảnh báo đỏ, ra khỏi phạm vi Nhóm 1 (D-M11-03); dữ liệu dày cho công cụ AI |

Hai cửa hàng có số liệu khác nhau là điều kiện của tiêu chí nghiệm thu 8 trong M13: ADMIN cửa hàng B hỏi về cửa hàng A thì chỉ nhận số của B.

### 1.3. Danh mục hàng (GOODS, theo quyết định 2026-10-08)

Khoảng 120 SKU, chia 8 nhóm. Mỗi cửa hàng dùng một tập con 80–120 SKU, giá lệch nhau ±5%.

| Nhóm | Ví dụ | Giá bán | Biên lãi | Theo dõi hạn dùng |
|---|---|---|---|---|
| Đồ khô | gạo 5kg, mì gói, miến, đường, bột ngọt | 4.000–150.000 | 8–15% | Không |
| Gia vị | nước mắm, dầu ăn 1L, nước tương, tương ớt | 8.000–80.000 | 10–18% | Không |
| Đồ uống | nước suối, nước ngọt lon, bia lon, trà đóng chai | 5.000–25.000 (thùng 120.000–380.000) | 8–15% | Không |
| Sữa | sữa tươi hộp, sữa chua, sữa bột | 6.000–450.000 | 10–15% | **Có** (sữa chua 30 ngày, sữa hộp 6 tháng, sữa bột 18 tháng) |
| Bánh kẹo | bánh quy, kẹo, snack | 5.000–60.000 | 15–25% | **Có** (6–12 tháng) |
| Đông lạnh | xúc xích, chả giò | 25.000–90.000 | 12–20% | **Có** (3–6 tháng) |
| Hóa mỹ phẩm | bột giặt, nước rửa chén, dầu gội, kem đánh răng | 15.000–250.000 | 12–20% | Không |
| Đồ dùng | bật lửa, pin, giấy vệ sinh, túi rác | 5.000–90.000 | 20–30% | Không |

* Nhóm thuế: mọi sản phẩm dùng `DISTRIBUTION_GOODS`, theo mặc định của cửa hàng.
* **Không** có SERVICE, COMBO hay hàng có serial bảo hành. Tạp hóa không dùng, và quyết định 2026-10-08 chỉ làm GOODS.
* Mỗi SKU có nhà cung cấp chính, `min_stock_alert` và mức tồn mục tiêu (đủ bán 7–14 ngày).
* Tên khách, số điện thoại, email lấy từ danh sách cố định trong mã nguồn. Email dùng tên miền `example.com`. Số tài khoản ngân hàng là số giả rõ ràng (ví dụ bắt đầu bằng `9999`). **Không dùng dữ liệu thật**, kể cả sao kê thật của thành viên nhóm.

### 1.4. Phân phối bán hàng

| Yếu tố | Giá trị `[NHÁP]` |
|---|---|
| Giờ mở cửa | 06:00–22:00 giờ Việt Nam. Hai giờ cao điểm 06:30–08:30 và 17:00–20:00 chiếm khoảng 55% số đơn |
| Hệ số theo ngày | Thứ 7, chủ nhật ×1,15; ngày mưa ngẫu nhiên ×0,8 |
| Tết | 14 ngày trước Tết ×1,8 (bánh kẹo, bia, nước ngọt ×3); nghỉ 16–18/02/2026; tuần sau Tết ×0,6 |
| Giỏ hàng | 1–6 dòng (trung vị 2), số lượng mỗi dòng phần lớn là 1–3. Hàng thùng (bia, nước) bán theo đơn vị riêng |
| Thanh toán | Tiền mặt 62%, VietQR 33%, ví điện tử 5% (chỉ cửa hàng C) |
| Luồng VietQR | 93% được thu ngân xác nhận tay sau 1–4 phút. 2% khách đổi sang trả tiền mặt (hủy khoản chờ, thêm khoản tiền mặt, M5-R10). 2% hủy đơn chờ. 3% để hết hạn |
| Khách quen | 25% hóa đơn gắn khách. Mỗi cửa hàng 150 khách |
| Giảm giá | 3% hóa đơn có giảm tay, chỉ khi MANAGER hoặc ADMIN bán. Hai đợt voucher (Tết; khai giảng tháng 9) dùng ở khoảng 10% hóa đơn trong đợt |

---

## 2. Kiến trúc

### 2.1. Đồng hồ giả lập

Khảo sát ngày 2026-11-08 cho thấy mã nguồn đọc thời gian hiện tại theo 4 cách:

| Cách | Ví dụ | `time-machine` có phủ không |
|---|---|---|
| `utcnow()` của `app/services/ledger.py`, được 10 module import theo tên | POS, phiếu nhập, trả hàng, thu chi, công nợ, kiểm kê, AI | Có (hàm này gọi `datetime.now`) |
| `datetime.now(timezone.utc)` gọi trực tiếp | `ledger.post_transaction` khi không truyền `occurred_at` (dòng `OPENING`, `ADJUSTMENT`, chuyển quỹ); `services/subscription.py`; `services/vouchers.py:_now`; products | Có |
| Giá trị mặc định của cột (lambda `_now`) | Hầu hết `created_at`, `updated_at` | Có |
| `time.time_ns()` trong `core/ids.py:new_uuid7` | Mọi id do server sinh | Có |
| `now()` của PostgreSQL | **Chỉ** `store_subscriptions.created_at`/`updated_at` | **Không**. Xử lý ở mục 8 |

Cách chạy:
* Mỗi sự kiện chạy trong `time_machine.travel(t_event, tick=False)`. Nhiều lần đọc giờ trong một request nhận cùng một giá trị. Service tự cộng thêm micro giây cho từng dòng sổ kho, nên thứ tự dòng vẫn đúng.
* Thời điểm hai sự kiện liên tiếp tăng **ngặt**, cách nhau ít nhất 1 giây.
* Vì "bây giờ" đã là thời điểm giả lập, các khoảng cho phép lùi ngày trong service tự động được thỏa: `import_time` trong 30 ngày, `expense_time` trong 30 ngày, `payment_time` của công nợ. Bộ sinh **không truyền** các trường thời gian tùy chọn đó, mà để service tự lấy "bây giờ".
* `time-machine` hỗ trợ Python 3.12, bản đang dùng trong `Dockerfile`. Thêm vào `requirements-seed.txt`, **không** thêm vào `requirements.txt` của bản chạy thật.

### 2.2. Gọi API trong tiến trình

* `ApiClient` bọc `httpx.AsyncClient(transport=ASGITransport(app=create_app()))`:
  * tự gỡ envelope `{success, data, error}`;
  * mọi phản hồi khác 2xx đều **dừng bộ sinh**, in sự kiện và lỗi. Không thử lại, không bỏ qua.
* `ASGITransport` **không chạy `lifespan`**. Hệ quả:
  * vòng quét hết hạn hóa đơn chờ (`pos/expiry.py`) không tự chạy, và đây là điều mong muốn;
  * `seed_tax_categories` không tự chạy, nên bộ sinh phải gọi nó trước (mục 8).
* **Đăng nhập lại cho từng người dùng vào đầu mỗi ngày giả lập**, vì thời hạn JWT tính theo đồng hồ giả lập. Nhân viên mới tạo phải đổi mật khẩu lần đầu qua `POST /auth/change-password`, đúng như người dùng thật.
* Hóa đơn chờ được cho hết hạn bằng cách gọi `expire_due_invoices(session_factory)` mỗi giờ giả lập, **bên trong** `travel(...)`. Đây là đúng hàm mà vòng quét nền gọi (mục 8).

### 2.3. Ba pha: lập kế hoạch, thực thi, kiểm chứng

```
planner (thuần, có seed ngẫu nhiên) → danh sách sự kiện đã sắp theo thời gian
runner  → mỗi sự kiện: travel(t) → gọi API đúng vai trò → so với oracle → cập nhật trạng thái kỳ vọng
          cuối mỗi ngày giả lập: chạy hết hạn hóa đơn chờ, kiểm bất biến nhẹ
verify  → kiểm toàn bộ bất biến; tính lại tổng hợp từ cơ sở dữ liệu bằng SQL độc lập; so với manifest
```

* Planner **không** biết trạng thái của server. Những quyết định phụ thuộc trạng thái (nhập hàng khi tồn thấp, trả nợ đúng hạn) được runner quyết định dựa trên trạng thái kỳ vọng mà nó tự duy trì. Trạng thái kỳ vọng phải khớp với server ở từng bước.
* Bộ sinh tạo các id phía máy khách (hóa đơn, khoản thanh toán, phiếu nhập, phiếu trả, phiếu chi…) bằng UUIDv7 dựng từ thời điểm giả lập và bộ sinh số ngẫu nhiên có seed. **Cùng seed thì cùng id và cùng nội dung.**

---

## 3. Lịch sự kiện theo module

Vai trò thực hiện luôn là vai trò **thấp nhất có đủ cờ quyền**, để dữ liệu không chứa thao tác mà vai trò đó không được phép làm.

| Sự kiện | API | Vai trò | Tần suất `[NHÁP]` | Ràng buộc lấy từ mã nguồn |
|---|---|---|---|---|
| Đăng ký cửa hàng | `POST /auth/register-store` | — | Ngày 1 | Tạo ADMIN, tài khoản tiền mặt mặc định số dư 0 (không có dòng `OPENING`), thuê bao dùng thử |
| Cấu hình cửa hàng | `PATCH /store`, `PUT /store/settings` | ADMIN | Ngày 1 | `tax_code`; với B: `refund_approval_threshold`; với C: tích điểm |
| Nhân viên | `POST /users`, rồi nhân viên tự đổi mật khẩu | ADMIN | Ngày 1 | Không tạo thêm ADMIN (`STAFF_PROTECTED`) |
| Tài khoản | `POST /accounts` | ADMIN | Ngày 1 | Ngân hàng phải có `bank_code` và `account_number` để nhận VietQR; số dư đầu tiền mặt 3–5 triệu |
| Danh mục, sản phẩm | `POST /categories`, `POST /products` | MANAGER (A dùng ADMIN) | Ngày 1 | Tồn ban đầu luôn 0 (M2-R1); `track_expiry` bật lúc tạo |
| Nhà cung cấp | `POST /suppliers` | MANAGER | Ngày 1 | 5 nhà cung cấp mỗi cửa hàng |
| Nhập hàng đầu kỳ | `POST /import-receipts` | MANAGER | Ngày 1–2 | Nhập đủ tồn mục tiêu. Hàng có hạn dùng cần `batch_code` và `expiry_date ≥ hôm nay` |
| Bán hàng | `POST /pos/checkout` | STAFF (thỉnh thoảng MANAGER) | Theo mục 1.4 | Tổng thanh toán phải bằng đúng số phải trả; hàng có hạn bán theo FEFO; không bán lô đã hết hạn |
| Xác nhận chuyển khoản | `POST /pos/invoices/{id}/payments/{pid}/confirm` | MANAGER (A dùng ADMIN) | 93% khoản VietQR | Cần cờ `payment.confirm_manual`. Ở V1 đây là cách xác nhận chính |
| Đổi sang tiền mặt | `.../payments/{pid}/cancel`, rồi `POST .../payments` | STAFF | 2% | Còn trong hạn chờ |
| Hủy đơn chờ | `POST /pos/invoices/{id}/cancel-pending` | STAFF | 2% | Trả lại tồn (`SALE_CANCEL_IN`) |
| Để hết hạn | (không gọi API) `expire_due_invoices` | — | 3% | `pending_payment_timeout_minutes` (mặc định 15) |
| Trả hàng | `POST /returns`; B: `POST /returns/{id}/approve` hoặc `reject` | STAFF; ADMIN duyệt | 0,4% hóa đơn, sau 0–7 ngày | 70% nhập lại kho. Phương thức hoàn theo phương thức thanh toán gốc. Hóa đơn có voucher phải trả cả đơn. Người lập không tự duyệt |
| Nhập bổ sung | `POST /import-receipts` | MANAGER | 07:00 mỗi sáng, cho SKU dưới điểm đặt hàng | 40% trả đủ, 40% trả một phần, 20% ghi nợ toàn bộ; hạn nợ 15–30 ngày. Giá nhập trôi ±3% mỗi quý, để giá vốn bình quân thay đổi |
| Hủy phiếu nhập | `POST /import-receipts/{id}/cancel` | MANAGER | 1 lần mỗi cửa hàng, ngay sau khi nhập và chưa bán | Chưa trả nợ, hàng chưa bị tiêu thụ (M3-R6) |
| Trả nợ nhà cung cấp | `POST /supplier-debts/{id}/payments` | MANAGER | 80% trả đúng hạn, 15% trễ 1–20 ngày, 5% còn quá hạn ở `T_end` | Số tiền không vượt số còn nợ; tài khoản đủ số dư |
| Danh mục thu chi | `POST /expense-categories` | ADMIN | Ngày 1 | Tiền thuê mặt bằng, điện nước, lương, Internet, vật tư (túi nilon), sửa chữa; thu khác: thưởng doanh số nhà cung cấp, bán thùng carton |
| Phiếu chi, phiếu thu khác | `POST /expenses` | ADMIN (B, C: MANAGER có `cashbook.write`) | Thuê nhà ngày 1, điện nước ngày 5, lương ngày 10, vật tư hằng tuần; thu khác hằng quý hoặc hằng tháng | Tài khoản đủ số dư. Cờ trừ chi phí chụp từ danh mục |
| Nộp tiền mặt vào ngân hàng | `POST /accounts/transfer` | ADMIN hoặc MANAGER xem được số dư | Thứ hai hằng tuần, giữ lại 2–3 triệu tiền lẻ | Tạo cặp `TRANSFER_OUT`/`TRANSFER_IN`. Dữ liệu cho D-M10-01 |
| Kiểm quỹ | `POST /accounts/{id}/adjust` | ADMIN | 1–2 lần mỗi quý, lệch từ −20.000 đến +10.000 | Có lý do |
| Kiểm kê | `POST /stock-adjustments`, rồi `/approve` | STAFF lập, MANAGER duyệt | Ngày cuối tháng, 15–20 SKU, 3–5 dòng hao hụt | `actual_quantity ≥ 0`. Hàng có hạn phải kèm `batch_id` |
| Khách hàng | `POST /customers` | STAFF | Rải rác theo thời gian | Số điện thoại không trùng trong cửa hàng |
| Voucher | `POST /vouchers` | MANAGER | Trước mỗi đợt | Ngày bắt đầu và kết thúc theo đợt, kiểm theo đồng hồ giả lập |

### 3.1. Trạng thái cuối, tại `T_end`

Trạng thái này giúp mỗi công cụ M13 có kết quả **không rỗng** và có đáp án.

| Công cụ M13 | Trạng thái cần có ở mỗi cửa hàng |
|---|---|
| `get_today_overview` | Có hóa đơn hôm nay đến giờ chạy, có ít nhất 1 phiếu trả hôm nay |
| `get_revenue_by_period` | Đủ tháng này, tháng trước, quý trước và năm trước |
| `get_top_products` | Bán chạy có thay đổi theo mùa (Tết khác tháng 11) |
| `get_low_stock_and_near_expiry` | 4–6 SKU dưới `min_stock_alert` (ngừng nhập bổ sung 5 ngày cuối); 3–5 lô hết hạn trong vòng 30 ngày; 1 lô đã hết hạn còn tồn |
| `get_supplier_debt` | Có nợ chưa trả, có ít nhất 2 khoản quá hạn |
| `get_account_balances` | Số dư tiền mặt, ngân hàng, ví khác 0 |
| `get_pending_invoices` | 2–3 hóa đơn `PENDING_PAYMENT` còn trong hạn |

Hóa đơn chờ sẽ hết hạn sau `pending_payment_timeout_minutes` tính theo **giờ thật**. Có hai cách xử lý, cần chọn một ở mục 11:
* lệnh `top-up` sinh tiếp dữ liệu từ lần chạy trước tới giờ hiện tại, chạy ngay trước buổi demo;
* đặt `pending_payment_timeout_minutes = 120` cho cửa hàng demo. API cho phép, vì cấu hình chỉ yêu cầu giá trị từ 1 trở lên.

---

## 4. Oracle: tính độc lập, so ngay từng bước

Bộ sinh giữ **trạng thái kỳ vọng** riêng và tự tính, không đọc kết quả của server rồi tin luôn.

| Kiểm tra sau mỗi lời gọi | Cách tính kỳ vọng |
|---|---|
| Thanh toán hóa đơn | Tổng hàng (giá × số lượng) − giảm giá (voucher, giảm tay, đổi điểm) theo quy tắc của M5, tính trên bảng giá mà bộ sinh đang giữ. So với `payment_amount` trong phản hồi |
| Tồn sản phẩm sau bán, nhập, trả, kiểm kê | Tồn kỳ vọng theo SKU, và theo lô khi có hạn dùng (FEFO: hạn sớm nhất trước, cùng hạn thì theo `batch_code`) |
| Giá vốn bình quân sau nhập | Công thức BR-PRD-06, làm tròn từng dòng, **cài đặt lại độc lập** trong `oracle.py` |
| Tiền hoàn của phiếu trả | Tỷ lệ theo số lượng trả trên thành tiền sau giảm của dòng, lũy kế (M8) |
| Số dư từng tài khoản | Cộng dồn mọi khoản thu, chi, chuyển quỹ, kiểm quỹ |
| Nợ nhà cung cấp | Tổng nợ phiếu nhập − đã trả − phần đã hủy |

Lệch ở bất kỳ bước nào thì **dừng ngay**, in ra id sự kiện, giá trị kỳ vọng và giá trị thực tế. Đây là cách bộ sinh đảm bảo dữ liệu đúng logic: nếu oracle và server cho kết quả khác nhau, hoặc oracle sai, hoặc module có lỗi. Cả hai trường hợp đều cần biết.

---

## 5. Bất biến kiểm tra

Kiểm **sau mỗi ngày giả lập** với nhóm nhẹ, và kiểm **toàn bộ** ở bước verify. Dùng lại hàm `assert_invariants` (`tests/m3_helpers.py`) và `assert_pos_invariants` (`tests/pos/pos_helpers.py`) nếu chúng không phụ thuộc fixture.

1. `accounts.current_balance = opening_balance + Σ account_transactions.signed_amount`. `balance_after` liền mạch theo thứ tự ghi.
2. Tài khoản không cho phép âm thì không có `balance_after < 0`.
3. `products.stock_quantity = Σ stock_movements.quantity` của sản phẩm; `inventory_batches.quantity = Σ` theo lô; không có tồn âm.
4. Theo từng sản phẩm, `stock_movements.seq` tăng cùng chiều với `occurred_at`. Điều này đúng vì đồng hồ giả lập không lùi.
5. `suppliers.current_debt = Σ` số còn nợ của các khoản nợ chưa hủy. Số còn nợ của mỗi khoản = số nợ − Σ đã trả.
6. Hóa đơn `COMPLETED` có Σ khoản thanh toán `CONFIRMED` đúng bằng `payment_amount`. Mỗi `PAYMENT_IN` ứng với đúng một khoản `CONFIRMED`.
7. `invoice_details.returned_quantity ≤ quantity`, và bằng Σ số lượng trả của các phiếu trả đã áp dụng.
8. Sau lần quét hết hạn cuối cùng, không còn hóa đơn `PENDING_PAYMENT` có `pending_expires_at < T_end`.
9. Mọi bản ghi của cửa hàng X chỉ tham chiếu bản ghi của chính cửa hàng X.
10. Không có `created_at` nào lớn hơn `T_end`. Mọi UUIDv7 có phần thời gian khớp với `created_at` (chênh dưới 1 giây).

---

## 6. Manifest và đáp án mẫu

`out/manifest.json` gồm:
* **Mỗi cửa hàng, mỗi ngày theo giờ Việt Nam:** số hóa đơn hoàn tất, doanh thu sau giảm, tiền hoàn, tiền mặt, chuyển khoản, ví.
* **Tổng hợp:** theo tháng, theo quý, lũy kế năm 2026; top 10 SKU mỗi tháng theo số lượng và theo doanh thu.
* **Trạng thái cuối:** danh sách tồn thấp, lô cận hạn, nợ nhà cung cấp (kèm khoản quá hạn), số dư tài khoản, hóa đơn chờ.
* **Siêu dữ liệu:** seed, profile, `T_end`, mã commit của mã nguồn, và băm SHA-256 của phần nội dung.

Bước verify tính lại các con số này **từ cơ sở dữ liệu bằng SQL viết riêng**, không gọi lại API, rồi so với manifest. Sau đó:
* `evals/ai/` dùng manifest làm đáp án cho câu hỏi mẫu, ví dụ "Doanh thu tháng 10 của cửa hàng là bao nhiêu?" có đáp án `manifest.stores.A.months["2026-10"].revenue`.
* Khi M11 có, test M11 dùng manifest để kiểm thông báo doanh thu năm và sổ S1a.

**Tái lập:** cùng seed, cùng profile, cùng `T_end`, chạy trên cơ sở dữ liệu rỗng thì phải ra **cùng băm nội dung**.

---

## 7. Pha 2 (sau khi M10 có): sinh sao kê ngân hàng

Bộ sinh ghi tệp `.xlsx` theo **bố cục sao kê MB Bank**: 18 dòng tiêu đề, cột tiếng Việt và tiếng Anh, có số bút toán, phát sinh nợ, phát sinh có, số dư lũy kế, nội dung, đối tác. Mỗi tài khoản ngân hàng một tệp mỗi tháng. Mọi số tài khoản và tên đều là giả.

| Dòng sao kê | Nguồn | Kết quả đối soát kỳ vọng (ghi vào manifest) |
|---|---|---|
| Tiền vào chứa `transfer_code` của khoản đã xác nhận, đến sau 0–90 giây (1% sang ngày sau). Nội dung có chèn khoảng trắng ngẫu nhiên như ngân hàng thật | Khoản VietQR | `MANUAL_CONFIRMED` |
| Khoản bấm "đã nhận" nhưng không có tiền về (0,3%) | Không sinh dòng | Nằm trong danh sách chưa thấy tiền |
| Tiền vào bằng số tiền chuyển quỹ, ±1 ngày | `TRANSFER_IN` | Gợi ý `MATCH_TO_LEDGER_ENTRY` |
| Chủ nộp vốn, lãi tiền gửi hằng tháng, khoản "bán ngoài POS" | Nhiễu có chủ đích | `UNMATCHED` cần phân loại |
| Tiền ra: trả nhà cung cấp, phiếu chi, hoàn khách, chuyển quỹ | Dòng âm của tài khoản ngân hàng | Chỉ lưu (BR-REC-04) |

Chuỗi số dư phải liền: số dư đầu kỳ + có − nợ = số dư lũy kế, khớp rule A3 đã bàn.

---

## 8. Ngoại lệ được phép (không qua API)

Danh sách này là **đóng**. Thêm mục mới phải sửa đặc tả.

| # | Ghi gì | Lý do |
|---|---|---|
| E1 | Chạy migration (`bootstrap_db.py` hoặc `alembic upgrade head`) trên cơ sở dữ liệu rỗng | Không dùng `create_all` như `seed.py` cũ |
| E2 | `seed_tax_categories(db)` | Bình thường chạy trong `lifespan`, mà `ASGITransport` không chạy `lifespan` |
| E3 | `expire_due_invoices(session_factory)` trong `travel(...)` | Đúng hàm mà vòng quét nền gọi |
| E4 | Cuối lần chạy: `UPDATE store_subscriptions` đặt kỳ `ACTIVE` bao trùm `T_end` (ghi rõ trong manifest) | Thuê bao dùng thử 14 ngày tính từ ngày giả lập đầu tiên sẽ hiện `EXPIRED`. Không có service hay API nào gia hạn (M12 chưa làm). `created_at` của bảng này lấy `now()` của PostgreSQL nên mang giờ thật |

---

## 9. An toàn và vận hành

* **Cơ sở dữ liệu riêng:** mặc định `postax_seed` trên cổng 5433. Bộ sinh **từ chối** chạy khi tên cơ sở dữ liệu là `postax_db` (dev) hoặc khi cơ sở dữ liệu đích không rỗng, trừ khi có cờ `--allow-non-empty` (dùng cho `top-up`).
* **Trong lúc sinh, không có backend nào trỏ vào `postax_seed`.** Nếu có, vòng quét nền chạy theo giờ thật sẽ hủy các hóa đơn chờ đã lùi ngày. Muốn demo, sau khi sinh xong mới trỏ backend (`DATABASE_URL`) sang `postax_seed`.
* Mọi thứ do bộ sinh tạo ra nằm trong `tools/seedgen/out/`, thư mục này có trong `.gitignore`. Không commit tệp sao kê hay manifest của profile `full`.
* Log không in token, số tài khoản hay số điện thoại (CLAUDE.md). Log chỉ in mã chứng từ và id.

---

## 10. Cấu trúc mã và lệnh chạy

```
backend/tools/seedgen/
    __main__.py     # CLI: generate | top-up | verify | statements
    config.py       # profile small/full, seed, DB đích, kiểm an toàn (mục 9)
    clock.py        # bọc time_machine.travel; bảo đảm thời gian chỉ tăng
    client.py       # ApiClient: ASGITransport, gỡ envelope, đăng nhập theo ngày, đổi mật khẩu lần đầu
    catalog.py      # 120 SKU, nhà cung cấp, danh sách tên giả (dữ liệu thuần)
    scenario.py     # hồ sơ 3 cửa hàng (mục 1.2), hệ số mùa, Tết
    planner.py      # sinh sự kiện có seed (bán hàng, chi phí định kỳ, kiểm kê, chuyển quỹ)
    runner.py       # chạy sự kiện; nhập hàng và trả nợ dựa trên trạng thái kỳ vọng
    oracle.py       # tính độc lập: tiền hóa đơn, FEFO, giá vốn bình quân, tiền hoàn, số dư
    invariants.py   # mục 5
    manifest.py     # mục 6
    verify.py       # SQL độc lập, so manifest
    statements.py   # pha 2 (mục 7)
backend/requirements-seed.txt   # time-machine, openpyxl
backend/tests/seedgen/test_small_profile.py   # chạy profile small trên DB test: không lỗi, bất biến đúng, chạy lại ra cùng băm
```

```
python -m tools.seedgen generate --profile full --seed 20260917 --db postax_seed
python -m tools.seedgen verify   --db postax_seed
python -m tools.seedgen top-up   --db postax_seed            # sinh tiếp tới giờ hiện tại, trước buổi demo
python -m tools.seedgen statements --db postax_seed          # pha 2, khi M10 có
```

Bộ sinh chỉ import từ `app/`: `create_app` (hoặc `app`), `seed_tax_categories`, `expire_due_invoices`, session factory, và các model chỉ để **đọc** trong `verify`. Không import service nào để ghi.

---

## 11. Câu hỏi mở

| # | Câu hỏi | Mặc định đề xuất |
|---|---|---|
| S1 | Hóa đơn chờ lúc demo: dùng `top-up` hay đặt hạn chờ 120 phút? | Có cả hai: `top-up` là chính, cửa hàng C đặt 120 phút |
| S2 | Có dùng ví điện tử và tích điểm không? | Chỉ cửa hàng C |
| S3 | Thời gian chạy profile `full` có chấp nhận được không (ước 35–70 phút)? | Đo sau bước 2 của lộ trình. Nếu quá chậm, giảm hóa đơn mỗi ngày của C trước |
| S4 | `tax_categories` vẫn là 4 nhóm với `rule_version = TT40/2021` (kế hoạch M10/M11 đã ghi cần sửa thành 6 nhóm) | Bộ sinh dùng bảng hiện có. Khi đổi seed nhóm thuế, chạy lại bộ sinh |
| S5 | Có xóa `seed.py` và `seed_data.py` cũ không? | Để PR riêng, sau khi bộ sinh mới chạy ổn |

---

## 12. Lộ trình

| Bước | Việc | Xong khi |
|---|---|---|
| 1 | `clock.py`, `client.py`, đăng ký 1 cửa hàng, 1 ngày bán tiền mặt | Test: 1 ngày giả lập cách đây 400 ngày; `created_at` và phần thời gian của UUIDv7 đều mang ngày đó |
| 2 | `catalog`, `scenario`, `planner`, `oracle` cho bán hàng, VietQR, nhập hàng; bất biến 1–6 | Profile `small` của 1 cửa hàng chạy hết, oracle không lệch |
| 3 | Trả hàng, công nợ, thu chi, chuyển quỹ, kiểm kê, voucher; đủ 3 cửa hàng | Profile `small` đủ; bất biến 1–10 đúng; chạy lại ra cùng băm |
| 4 | Manifest, verify, trạng thái cuối (mục 3.1), `top-up` | Mỗi công cụ M13 có kết quả không rỗng, khớp manifest |
| 5 | Profile `full`, đo thời gian; nối manifest vào `evals/ai/` | Bộ eval M13 dùng đáp án lấy từ manifest |
| 6 | Pha 2: sao kê (khi M10 có) | Nhập tệp sao kê sinh ra vào M10, kết quả đối soát khớp manifest |

---

## 13. Trạng thái triển khai (2026-11-08)

Đã làm cửa hàng **A** (bước 1–4 của lộ trình cho một cửa hàng). Mã nguồn ở `tools/seedgen/`.

| Việc | Trạng thái |
|---|---|
| Đồng hồ giả lập, client trong tiến trình, UUIDv7 phía máy khách | Xong |
| Danh mục 81 SKU, 5 nhà cung cấp, mô hình giỏ hàng (trung bình ~55.000đ) | Xong |
| Sự kiện: bán tiền mặt và VietQR (xác nhận, đổi sang tiền mặt, hủy, hết hạn), khách hàng, nhập hàng, trả nợ, hủy phiếu nhập, thu chi, nộp tiền mặt, kiểm quỹ, kiểm kê, trả hàng, điều chỉnh giá theo quý | Xong |
| Oracle so từng phản hồi; so cơ sở dữ liệu với oracle cuối mỗi ngày; bất biến I1–I10 cuối lần chạy | Xong |
| Manifest + verify bằng SQL riêng; chạy lại cùng seed ra cùng băm | Xong (đã kiểm với profile `small`) |
| Cửa hàng B, C; voucher, tích điểm, ví điện tử | Chưa |
| `top-up`, sao kê (pha 2), test pytest | Chưa |

Khác với bản nháp:
* Nghỉ Tết mùng 1–3 (17–19/02/2026), không phải 16–18/02: ngày 30 Tết tạp hóa vẫn bán.
* Mỗi lần chạy một cửa hàng (mỗi cửa hàng một đồng hồ). Làm B, C thì gộp sự kiện của các cửa hàng vào chung một hàng đợi.
* E1: khi máy chủ PostgreSQL chưa có extension `vector`, bộ sinh bỏ qua hai bảng `ai_documents`, `ai_chunks` (container `postax-local-postgres` đang chạy image cũ chưa có pgvector).
* Hủy phiếu nhập: khoản nợ chuyển `CANCELLED` nhưng **giữ nguyên** `remain_amount`; tổng nợ nhà cung cấp loại khoản đã hủy. Oracle làm theo đúng hành vi này.
* Đo thời gian chạy bằng `os.times()`: `time-machine` thay cả `time.monotonic`, còn `escape_hatch` gây segfault khi chưa có lần du hành nào.

Lệnh (chạy trong container backend, sau `pip install --user -r requirements-seed.txt`):
```
python -m tools.seedgen generate --stores A --profile small --db postax_seed --reset --until 2026-11-08T15:00:00+07:00
python -m tools.seedgen generate --stores A --profile full  --db postax_seed --reset
python -m tools.seedgen verify --db postax_seed
```

# KẾ HOẠCH KIỂM THỬ M2 — DANH MỤC, SẢN PHẨM, COMBO, LÔ & SỔ KHO

Ngày: 2026-10-27. Người thực hiện: QA (vai trò qa.md).
Nguồn kỳ vọng (theo thứ tự ưu tiên): SYSTEM_SPECIFICATION (BR-PRD-01..10, mục 3.1), PROJECT_MODULES_ROADMAP mục 5 (`M2-R1..R10`), mục 6.2 (API, mã lỗi, mục 7 luồng, mục 10 nghiệm thu được suy rộng), AGENT_FRONTEND mục 2 (quy tắc 1, 6, 7), 5.2 (Room), 7.1 (quét), 11.2 (UI-08, UI-19..UI-21).

Môi trường: backend `http://localhost:8002/api/v1` (container `postax-backend`, mã mount trực tiếp, `--reload`), DB dev `postax_db`, DB test `postax_test`. Emulator `emulator-5554` (Android 12), APK debug đã cài.

Tài khoản (chi tiết ID trong `QA-DATA-LOG.md`, mật khẩu không ghi ở đây):
- `ADMIN` (cửa hàng A, `qa-menu-admin-...`).
- `MANAGER` (cửa hàng A, tạo đợt này, `qa-m2-mgr-...`), có `product.write`.
- `STAFF` (cửa hàng A, `qa-menu-staff-...`), không có `product.write`.
- `STAFF-UQ` (cửa hàng A, STAFF được ADMIN cấp thêm `product.write`, tạo đợt này, `qa-m2-stfuq-...`). Dùng cho ma trận ủy quyền (3.1: `product.write` cấp thêm).
- `ADMIN-C` (cửa hàng C, đăng ký mới đợt này) để kiểm tra cách ly cửa hàng. Cửa hàng B đã có nhưng mật khẩu không lưu, nên dùng C.
- Không token: kiểm tra 401.

## 0. Quy ước

- Mã TC: `TC-M2-<NHÓM>-<SỐ>`. Nhóm: CAT (danh mục), PRD (tạo/sửa/xóa sản phẩm), CMB (combo), IMG (ảnh), LED (lô và sổ kho), LST (danh sách, tìm kiếm), BC (quét mã vạch), ISO (cách ly cửa hàng), PRC (nhật ký đổi giá), SYN (đồng bộ danh mục), PW (pairwise), DT (bảng quyết định), ST (chuyển trạng thái), EG (đoán lỗi), ACL (ma trận quyền), WB (hộp trắng), UI (màn hình).
- Trạng thái: PASS / FAIL / BLOCKED / SKIP, có lý do.
- Mức độ bug: Nghiêm trọng (lộ giá nhập, giá vốn, tồn cho người không có quyền; sai tiền/tồn), Cao, Trung bình, Thấp.
- Ghi chú về đặc tả: một số điểm không có BR rõ (phân biệt hoa thường của SKU/barcode, `include_deleted`, giới hạn ngày). TC vẫn có, kết quả ghi là "quan sát" và đánh dấu "cần làm rõ đặc tả", không tự chọn kỳ vọng.

## 1. Bảng truy vết BR/AC → TC

| BR/AC | Nội dung rút gọn | TC |
|---|---|---|
| BR-PRD-01 | GOODS/SERVICE/COMBO, SERVICE không tồn, không bảo hành/hạn | PRD-20..22, PW-01..12, CMB-09 |
| BR-PRD-02 | Tồn khởi tạo 0, không nhập tay, chỉ đổi qua chứng từ | PRD-03, PRD-04, UPD-01, LED-04 |
| BR-PRD-03 | `StockMovement` tổng = `stock_quantity` (I-01) | LED-04, LED-05 |
| BR-PRD-04 | SKU, barcode duy nhất theo cửa hàng (chưa xóa) | PRD-06..09, DEL-05, ISO-03, EG-03 |
| BR-PRD-05 | Thuế theo nhóm, không thuế suất trên sản phẩm | PRD-17, PRD-18, ISO-05 |
| BR-PRD-06 | Giá vốn bình quân; giá vốn combo = tổng thành phần | PRC-02, CMB-11, WB-05 |
| BR-PRD-07 | Lô và hạn dùng, FEFO, lô hết hạn không bán | LED-06, LED-07, PRD-14, UPD-05 |
| BR-PRD-08 | Xóa mềm; ngừng kinh doanh ẩn khỏi POS, còn trong lịch sử | DEL-01..04, SYN-04 |
| BR-PRD-09 | Số ngày bảo hành chụp snapshot | PRD-12, PW-01..12 (cờ bảo hành) |
| BR-PRD-10 | Cảnh báo tồn thấp, chỉ cảnh báo | LST-08 |
| BR-SEC-05 | Nhật ký sửa giá sản phẩm bắt buộc | PRC-01, PRC-03 |
| 3.1 `product.write` | Tạo/sửa sản phẩm, combo, lô: ADMIN, MANAGER, STAFF-UQ | ACL-01..12 |
| 3.1 Sổ kho, giá vốn | Chỉ MANAGER, ADMIN | ACL-08, ACL-09, LED-02 |
| M2-R1 | Tồn khởi tạo 0 | PRD-03, PRD-19 |
| M2-R2 | SKU bỏ trống thì sinh tự động, duy nhất | PRD-04, PRD-05, EG-02 |
| M2-R3 | Đổi `productType` sau khi có sổ kho/đã bán: 409 | UPD-03, UPD-04, DT-03 |
| M2-R4 | Bật `trackExpiry` chỉ khi tồn = 0 | UPD-05, UPD-06, DT-02 |
| M2-R5 | Sửa giá có nhật ký trước/sau; sửa giá nhập không đổi giá vốn | PRC-01..04 |
| M2-R6 | Combo: không lồng, không trùng, không tự chứa; tồn khả dụng tính lúc truy vấn | CMB-01..08, CMB-10, CMB-12, CMB-13 |
| M2-R7 | Ngừng kinh doanh; xóa chỉ khi tồn = 0 | DEL-01, DEL-02, UPD-07 |
| M2-R8 | Nhóm thuế mặc định của cửa hàng; mã phải tồn tại | PRD-17, PRD-18 |
| M2-R9 | Danh mục một cấp, tên duy nhất (không phân biệt hoa thường), không xóa khi còn sản phẩm | CAT-01..08 |
| M2-R10 | Tối đa 5 ảnh; ảnh ≤ 2 MB sau nén | IMG-01..07, WB-08 |
| Mã lỗi riêng | `SKU_ALREADY_USED`, `BARCODE_ALREADY_USED`, `PRODUCT_TYPE_LOCKED`, `COMBO_INVALID_COMPONENT`, `CATEGORY_NOT_EMPTY`, `TAX_CATEGORY_UNKNOWN`, `PRODUCT_HAS_STOCK`, `CATEGORY_NAME_ALREADY_USED`, `IMAGE_LIMIT_EXCEEDED`, `IMAGE_INVALID`, `IMAGE_TOO_LARGE` | xem từng nhóm |
| Mục 4.1 | Replay cùng `id`: trả kết quả cũ; khác nội dung: 409 `DUPLICATE_REQUEST` | PRD-15, PRD-16 |
| Mục 4.4 | `limit` tối đa 200, `cursor` | LST-04..07 |
| Mục 6.2 API `GET /products/by-barcode` | Đường chính quét mã vạch | BC-01..06 |
| Mục 6.2 `GET /sync/catalog` | Delta, danh sách đã xóa, không có giá nhập/giá vốn/tồn | SYN-01..08 |
| Mục 6.2 `stock-movements` | Chỉ MANAGER, ADMIN | ACL-08, LED-01 |
| Mục 6.2 `batches` | Quyền `product.write` | ACL-10, LED-06 |
| UI-08 | Màn sản phẩm không có ô nhập tồn | UI-01 |
| UI-19 | Quét mã đã đệm: không gọi mạng; mã chưa đệm gọi `by-barcode` | UI-03, UI-04 |
| UI-20 | Đồng bộ tăng dần, xóa khỏi tìm kiếm, `catalogLastSyncAt` không đổi khi lỗi | UI-05, UI-06 |
| UI-21 | Đăng xuất xóa bộ đệm; STAFF không thấy giá nhập | UI-07, UI-08 |
| Luồng 7.1 | Quét đã có mở sản phẩm; chưa có mở form điền sẵn mã | UI-03, UI-04 |
| Luồng 7.3 | Hàng có hạn dùng bật `trackExpiry` | UPD-05, LED-06 |
| Luồng 7.4 | Hàng ngừng bán vẫn tra cứu được | DEL-03, LST-03 |
| Mục 10.1..10.8 (nghiệm thu) | Suy rộng từng mục thành TC | xem phần 7 |

Chưa có TC (ghi rõ trong báo cáo): `[HOÃN]` in nhãn; biến thể sản phẩm (ngoài phạm vi); gói dịch vụ và hạn mức sản phẩm `[NHÁP]` (cần cấu hình gói, không có dữ liệu gói, ghi BLOCKED); luồng 7.2 (thêm nhanh khi nhập hàng, thuộc M3) chỉ kiểm phần "tạo sản phẩm" tại M2; tăng giảm tồn qua bán hàng POS (M5) và hoàn trả (M8) chỉ quan sát ở mức I-01 khi có dữ liệu.

## 2. Kỹ thuật hộp đen → TC

### 2.1 Phân vùng tương đương
- PRD-01 `name`: {rỗng}, {chỉ khoảng trắng}, {hợp lệ tiếng Việt có dấu}, {vượt 255}.
- PRD-02 `selling_price`: {0}, {dương nhỏ nhất 1}, {hợp lệ lớn}, {âm}, {vượt 999.999.999.999}.
- LST-02 `q`: {tên}, {SKU}, {barcode}, {không khớp}, {chứa `%` và `_`}.
- CAT-06 `status`: {ACTIVE}, {INACTIVE}, {khác}.
- SYN-03 `updated_since`: {không có}, {ISO có múi giờ}, {không có múi giờ}, {sai định dạng}.

### 2.2 Giá trị biên (BVA)
- PRD-01 tên 255 hợp lệ, 256 bị từ chối.
- PRD-02 giá 1 hợp lệ, 0 bị từ chối; 999.999.999.999 hợp lệ, 1.000.000.000.000 bị từ chối.
- PRD-12 `warranty_days` 0, 36500 hợp lệ; 36501 bị từ chối.
- CMB-03 số lượng 0.001 hợp lệ; 0 và 0.0005 bị từ chối.
- CMB-07 thành phần 50 hợp lệ; 51 bị từ chối; 0 thành phần bị từ chối.
- LST-04 `limit` 1 hợp lệ; 0 và 201 bị từ chối; 200 hợp lệ.
- IMG-02 ảnh thứ 5 được nhận; thứ 6 bị `IMAGE_LIMIT_EXCEEDED`.
- IMG-04 tệp đúng 10 MB (10.485.760 byte, không phải ảnh) → 422; 10 MB + 1 byte → 413.
- WB-08 ngưỡng 2 MB sau nén: kiểm bằng unit test với `PRODUCT_IMAGE_MAX_BYTES` đặt bằng đúng kích thước đầu ra và đầu ra − 1.
- PRC-04 giá mới bằng giá cũ: không ghi nhật ký.

### 2.3 Bảng quyết định
- DT-01 Tạo sản phẩm có `id`: (đã tồn tại?) × (cùng cửa hàng?) × (cùng nội dung?) → 201 mới / 200 trả cũ / 409 `DUPLICATE_REQUEST` / 409 khác cửa hàng.
- DT-02 Bật `trackExpiry`: (có tồn?) × (đang bật?) → cho phép / `STATE_CONFLICT`.
- DT-03 Đổi `productType`: (có sổ kho?) × (đã bán?) × (là thành phần combo?) → cho phép / `PRODUCT_TYPE_LOCKED`.
- DT-04 Xóa sản phẩm: (tồn = 0?) × (là thành phần combo?) → xóa / `PRODUCT_HAS_STOCK` / `STATE_CONFLICT`.
- DT-05 Đổi giá (có khác?) × (là giá bán / giá nhập) → có nhật ký / không.

### 2.4 Chuyển trạng thái
- ST-01 Sản phẩm: `ON_SALE` ↔ `STOP_SELLING`; `ACTIVE` → xóa mềm → khôi phục → `ACTIVE`; xóa khi có tồn bị chặn.
- ST-02 Danh mục: `ACTIVE` ↔ `INACTIVE`; xóa mềm chỉ khi không còn sản phẩm chưa xóa.
- ST-03 Loại sản phẩm: `GOODS` → `SERVICE` (chưa bán, chưa có sổ kho) được phép; sau khi có sổ kho bị khóa.
- ST-04 Combo: `COMBO` có thành phần; `PUT` với `[]` bị từ chối; `COMBO` đổi sang `GOODS` xóa thành phần.

### 2.5 Kịch bản use case
- LUỒNG: tạo danh mục → tạo sản phẩm GOODS → nhập tồn (M3) → sửa giá → xóa bị chặn → ngừng bán → xóa khi tồn = 0 → khôi phục (một kịch bản end-to-end, TC-M2-LST-03 và PRD-22).

### 2.6 Ma trận phân quyền
- ACL-01..12, xem phần 3.

### 2.7 Pairwise
- PW-01..12: loại sản phẩm {GOODS, SERVICE, COMBO} × cờ bảo hành {có, không} × cờ hạn dùng {có, không}. Tổng 12 tổ hợp, đủ mọi cặp, nên chạy cả 12.

### 2.8 Đoán lỗi
- EG-01 tên có khoảng trắng đầu/cuối và tiếng Việt có dấu.
- EG-02 SKU bỏ trống sinh `SP000001`, lặp lại không trùng.
- EG-03 SKU và barcode trùng khác hoa thường (`abc` / `ABC`): ghi quan sát, không có BR xác định.
- EG-04 barcode có khoảng trắng đầu/cuối.
- EG-05 hai yêu cầu tạo song song cùng barcode khác `id`: đúng một thành công.
- EG-06 tạo lại SKU/barcode đã xóa mềm: được phép (BR-PRD-04 chỉ xét chưa xóa).
- EG-07 `stock_quantity` trong PATCH hoặc POST → 400.
- EG-08 `id` không phải UUIDv7 → 400.
- EG-09 `include_deleted=true` bởi STAFF.
- EG-10 `cursor` không hợp lệ.
- EG-11 `limit` và `cursor` khi vượt cuối trang.

## 3. Ma trận quyền (ACL)

Vai trò × hành động. Kỳ vọng theo 3.1 và 6.2: "Đăng nhập" = mọi vai trò; "product.write" = ADMIN, MANAGER, STAFF-UQ; sổ kho MANAGER/ADMIN.

| TC | Hành động | ADMIN | MANAGER | STAFF | STAFF-UQ | Không token |
|---|---|---|---|---|---|---|
| ACL-01 | `GET /products` | 200 có `purchase_price` | 200 có | 200 không có | 200 có (có quyền ghi) | 401 |
| ACL-02 | `POST /products` | 201 | 201 | 403 | 201 | 401 |
| ACL-03 | `PATCH /products/{id}` | 200 | 200 | 403 | 200 | 401 |
| ACL-04 | `DELETE /products/{id}` | 204/422 | 204/422 | 403 | 204/422 | 401 |
| ACL-05 | `PUT /products/{id}/combo` | 200 | 200 | 403 | 200 | 401 |
| ACL-06 | `POST /categories` | 201 | 201 | 403 | 201 | 401 |
| ACL-07 | `GET /categories` | 200 | 200 | 200 | 200 | 401 |
| ACL-08 | `GET /products/{id}/stock-movements` | 200 | 200 | 403 (kỳ vọng) | ? kỳ vọng 403 | 401 |
| ACL-09 | `GET /products/{id}` (giá vốn) | có | có | ẩn | ẩn? (ủy quyền không đổi cờ giá) | 401 |
| ACL-10 | `GET /products/{id}/batches` | 200 | 200 | 403 | 200 | 401 |
| ACL-11 | `POST /products/{id}/images` | 201 | 201 | 403 | 201 | 401 |
| ACL-12 | `GET /sync/catalog` | 200 không có giá nhập/giá vốn/tồn | như thế | như thế | như thế | 401 |

Ghi chú về ACL-09 và ACL-08: STAFF-UQ có `product.write` nên mã hiện tại cho phép xem sổ kho và giá nhập. Đặc tả 3.1 ghi "Xem sổ kho và giá vốn: MANAGER, ADMIN", nên kỳ vọng STAFF-UQ không thấy. Đây là điểm cần đối chiếu, kết quả quan sát sẽ ghi vào báo cáo.

## 4. Hộp trắng (điểm đo và các nhánh)

Ghi ở `REPORT-M2-20261027.md` mục độ phủ. V(G) đo bằng AST (chỉ đếm điểm quyết định: if, elif, for, while, điều kiện biểu thức, `and`/`or`, except, comprehension if). Đây là ước lượng xấp xỉ theo hàm, không phải công cụ radon.

Hàm chính và các TC nhắm nhánh:
- `ProductService.create_product`: nhánh replay (`id` tồn tại / cùng cửa hàng / `_same_request`), nhánh SKU tự sinh, nhánh category, nhánh `IntegrityError` → TC PRD-15, PRD-16, PRD-04, PRD-23, EG-05.
- `_same_request`: từng điều kiện con (tên, giá bán, loại, giá nhập, SKU, barcode) → WB-01..WB-03 (unit test).
- `ProductService.update_product`: nhánh đổi `productType` (có sổ kho / đã bán / là thành phần), `track_expiry` (có tồn), `warranty` → UPD-01..07, DT-02, DT-03, WB-04.
- `ProductService.delete_product`: nhánh tồn ≠ 0, nhánh thành phần combo → DEL-01..03, DT-04.
- `ProductService.set_combo`: trùng, tự chứa, không tồn tại, lồng combo → CMB-02..06.
- `combo_available`, `combo_cost`: nhánh rỗng, SERVICE không giới hạn, floor → CMB-01, CMB-09, CMB-10, CMB-14, WB-05.
- `ProductService.add_image`: giới hạn 5, nén, ghi lỗi → IMG-01..05, WB-08.
- `media.compress_image`: nhánh raw > 10 MB, không phải ảnh, định dạng sai, vòng nén 4 mức → IMG-03, IMG-04, WB-07, WB-08.
- `StockMovementService.list_stock_movements`: nhánh `movement_type`, `date_from`, `date_to` → LED-01..03.
- `CatalogService.delta`: nhánh `updated_since` null / có, sản phẩm xóa / ngừng bán / bình thường, danh mục xóa → SYN-01..07.
- `CategoryService.delete_category`: nhánh còn sản phẩm → CAT-05, CAT-06.
- `to_view(with_cost)`: nhánh combo / không combo, có/không quyền → ACL-01, ACL-09, CMB-11.

## 5. Unit và tích hợp (pytest)

- Tệp mới: `backend/tests/products/test_m2_qa_cases.py` (chỉ thêm case, không sửa code nghiệp vụ). Chạy riêng từng file bằng lệnh trong `REPORT-M2-20261027.md`.
- Dùng DB test `postax_test` cho tích hợp; `now` truyền vào, không dùng giờ hệ thống trong logic.

## 6. Giao diện Android (UI)

Đi qua UI-08, UI-19, UI-20, UI-21 và các luồng chính trên emulator. Chi tiết ở `REPORT-M2-20261027.md` mục UI. Quét camera trên emulator có thể không đọc được mã thật; khi đó UI-19 ghi BLOCKED cho phần camera và dùng ô nhập tay cho cùng đường `by-barcode`.

## 7. Nghiệm thu mục 10 (suy rộng)

| Mục 10 | TC |
|---|---|
| 1. GOODS 150.000, tồn 0, ô tồn khóa, không có trường thuế suất | PRD-03, PRD-17, UI-01 |
| 2. Dịch vụ `isInventoryTracked = false`, thêm vào phiếu nhập bị từ chối | PRD-20, LED-08 (phần M3 quan sát) |
| 3. Combo chuột + bàn phím, tồn khả dụng = min, combo trong combo bị chặn | CMB-01, CMB-02 |
| 4. Quét: đã có mở sản phẩm, chưa có mở form điền sẵn; trùng barcode | BC-01, BC-02, PRD-06, UI-03, UI-04 |
| 5. Sửa giá 150.000 → 160.000 có nhật ký; hóa đơn cũ giữ giá | PRC-01, PRC-05 (phần M5 nếu có hóa đơn) |
| 6. STAFF không thấy giá nhập, giá vốn; `POST` bị 403 | ACL-01, ACL-02, PRD-18 |
| 7. Sau 3 phiếu nhập và 2 hóa đơn, tổng sổ kho = tồn (I-01) | LED-04 (phần nhập/bán khả dụng) |
| 8. `sync/catalog?updated_since` chỉ trả thay đổi và danh sách xóa | SYN-02, SYN-04 |

## 8. Tiêu chí đạt M2 (áp dụng khi báo cáo)

- Mọi BR/AC có ít nhất một TC.
- Mọi TC P1 (tiền, tồn, quyền) PASS. Không còn lỗi Nghiêm trọng hoặc Cao mở.
- Không BLOCKED không lý do; mọi BLOCKED ghi lý do và dữ liệu cần để gỡ.
- Độ phủ nhánh backend ≥ 90% cho logic tồn, giá vốn, combo, quyền; dòng ≥ 80%. Android: chưa có JaCoCo, ghi là khoảng trống.

## 9. Chạy lại M2 ngày 2026-10-27 (sau quyết định B-01, B-02, O-04)

Kết quả chi tiết: `REPORT-M2-RERUN-20261027.md`. Script: `api/m2/m2_rerun.sh` (bộ cũ, kỳ vọng đã đổi cho EG-03, ACL-08b, BC-06) và `api/m2/m2_rerun_new.sh` (TC mới B-01, B-02, O-04). Kết quả thô: `api/m2/results_*.txt`.

Kỳ vọng đã đổi so với mục 3: ACL-08 và ACL-09 theo cờ `product.write` (STAFF-UQ thấy giá nhập, giá vốn, lô, sổ kho; STAFF không cờ không thấy, 403 ở lô và sổ kho). EG-03 nay là kiểm bắt buộc (409), không còn "quan sát". BC-06 nay là PASS khi trả 200 kèm `business_status`.

| Nhóm | Chạy lại | PASS | Quan sát/SKIP | FAIL |
|---|---|---|---|---|
| ACL | 17 | 17 | 0 | 0 |
| PRD | 30 | 30 | 0 | 0 |
| BC | 10 | 9 | 1 (BC-04-pre, chỉ xem) | 0 |
| LST | 13 | 13 | 0 | 0 |
| SYN | 15 | 14 | 1 (SYN-03a, định dạng sai trả 400) | 0 |
| EG | 8 | 6 | 2 (EG-09, EG-10, vẫn là quan sát) | 0 |
| ISO | 8 | 7 | 1 (ISO-CAT, quan sát) | 0 |
| Các nhóm còn lại của bộ cũ (CAT, UPD, DEL, CMB, IMG, LED, PRC, PW...) | 108 | 105 | 3 | 0 |
| B-01 mới (B01-*) | 49 | 46 | 3 (OBS, mô tả token cũ trả 401 sau khi cấp cờ) | 0 |
| B-02 mới (B02-*) | 46 | 45 | 1 (OBS, B02-REPLAY-CASE) | 0 (nhưng xem BUG QA-M2-RR-01, race) |
| O-04 mới (O04-*) | 15 | 15 | 0 | 0 |

Ghi chú: B02-RACE trong script chạy một lượt nên PASS ngẫu nhiên; chạy 15 lượt song song thì 11 lượt tạo trùng (khác hoa thường). Xếp **FAIL** theo bằng chứng 15 lượt (BUG QA-M2-RR-01), có test pytest `test_m2_b02_concurrent_create_with_case_variant_sku_creates_only_one` (xfail strict) giữ lại.

Giao diện (emulator, 2026-10-27): B-01 STAFF không cờ và có cờ: PASS. O-04: chặn thêm vào giỏ kiểm bằng unit test `CatalogRepositoryImplBarcodeTest` (3 case PASS) và đọc mã; quét camera/nhập tay trên emulator BLOCKED (màn quét chỉ có camera, không có ô nhập mã; camera ảo không đọc được mã).

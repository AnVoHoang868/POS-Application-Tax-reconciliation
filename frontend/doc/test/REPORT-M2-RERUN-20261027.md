# Báo cáo chạy lại M2 — 2026-10-27

Nguồn: báo cáo của QA (agent con) sau khi chạy lại M2 để xác nhận ba quyết định B-01, B-02, O-04. Agent con không ghi được file báo cáo (harness chặn), nên báo cáo này được lưu lại từ nội dung QA trả về. Bằng chứng nằm ở các đường dẫn nêu bên dưới.

Phạm vi: không sửa `backend/app/`, `frontend/app/src/main/` hay tài liệu đặc tả trong lượt QA này. QA chỉ thêm test, script, ảnh, cập nhật plan và nhật ký dữ liệu.

## 1. Ba thay đổi

| Mã | Kết quả | Cách xác nhận |
|---|---|---|
| B-01 | **PASS** | API 46/49 PASS (3 OBS về hành vi token), giao diện emulator đúng ở cả hai trạng thái cờ |
| B-02 | PASS khi tạo tuần tự; **FAIL khi tạo song song** (QA-M2-RR-01) | API 45/46 PASS, pytest, đọc mã |
| O-04 | PASS ở API; chặn bán trên app xác nhận bằng unit test; quét camera BLOCKED | API 15/15 PASS, 3 unit test Kotlin mới, emulator |

### 1.1 B-01 (cờ `product.write` quyết định xem giá nhập, giá vốn, lô, sổ kho)
- ADMIN, MANAGER và STAFF có cờ thấy `purchase_price`, `average_cost` ở chi tiết, combo, danh sách, `by-barcode`. `batches` và `stock-movements` trả 200.
- STAFF không cờ không thấy các trường đó ở mọi đường, kể cả `/sync/catalog`. `batches` và `stock-movements` trả 403 `PERMISSION_DENIED`. Cửa hàng khác gọi sổ kho của cửa hàng này trả 404.
- Cấp hoặc thu cờ qua `PATCH /users/{id}`: token cũ của STAFF nhận 401 (tokenVersion tăng); đăng nhập lại thì có hiệu lực.
- Giao diện: STAFF không cờ không thấy Giá vốn, Giá nhập, Giá vốn bình quân, Lô hàng, Lịch sử xuất nhập kho, Sửa, Xóa. Sau khi được cấp cờ và đăng nhập lại thì thấy đủ; sau khi thu cờ thì các mục biến mất. Ảnh: `frontend/doc/test/screenshots/m2-rerun/`.
- ACL-08b: đợt trước FAIL theo kỳ vọng cũ, nay PASS theo kỳ vọng mới.

### 1.2 B-02 (SKU và barcode không phân biệt hoa thường)
- Trùng khác hoa thường khi tạo và sửa: 409 `SKU_ALREADY_USED` / `BARCODE_ALREADY_USED`; giá trị lưu giữ nguyên cách nhập.
- Mã chỉ khác ký tự đặc biệt được coi là khác nhau (6/6 tạo được). Tiếng Việt có dấu khác hoa thường: 409. Không dấu: 201.
- `by-barcode` và `/barcode/` không phân biệt hoa thường (5 biến thể đều 200).
- Cửa hàng khác dùng cùng mã: 201. Khôi phục sản phẩm cũ khi mã đã bị dùng: 409.
- Gửi lại cùng `id` và cùng nội dung: 200 sản phẩm cũ. Khác nội dung: 409 `DUPLICATE_REQUEST`.
- Không có API "thêm nhanh sản phẩm" riêng: client dùng `POST /products`, dùng chung `_check_unique`.

**Bug QA-M2-RR-01 (Trung bình, mở).** Chỉ mục unique `uq_products_store_sku` và `uq_products_store_barcode` so khớp chính xác; kiểm trùng không phân biệt hoa thường chỉ ở tầng ứng dụng (check rồi insert). 15 lượt, mỗi lượt hai `POST` song song `Rx<i>-T` và `rX<i>-T`: 11 lượt trả 201/201 (tạo trùng), 4 lượt 201/409. DB xác nhận 11 cặp trùng `lower(sku)`. Đề xuất: chỉ mục unique trên `lower(sku)` và `lower(barcode)`. Tái hiện bằng `frontend/doc/test/api/m2/m2_rerun_new.sh` hoặc test xfail strict `test_m2_b02_concurrent_create_with_case_variant_sku_creates_only_one`.

### 1.3 O-04
- `by-barcode` trả sản phẩm `STOP_SELLING` kèm `business_status` cho mọi vai trò; sản phẩm đã xóa: 404; khôi phục thì tra lại được; mở bán lại thì `ON_SALE`.
- App: `CatalogRepositoryImpl.cacheRemote` thấy trạng thái khác `ON_SALE` thì xóa khỏi bộ đệm và trả `PRODUCT_NOT_SELLABLE`; `CartViewModel` không thêm vào giỏ. Test mới `CatalogRepositoryImplBarcodeTest` (3 case PASS).
- Quét mã chỉ đi qua camera (không có ô nhập mã tay trong màn quét); camera ảo của emulator không đọc được mã nên phần quét thật BLOCKED.

## 2. Các TC chạy lại

Bộ cũ `api/m2/m2_rerun.sh`: 209 dòng, 201 PASS, 0 FAIL, 8 OBS/SKIP. Bộ mới `m2_rerun_new.sh`: B01 46/49, B02 45/46, O04 15/15.

| Nhóm | TC | PASS | OBS/SKIP | FAIL |
|---|---:|---:|---:|---:|
| ACL | 17 | 17 | 0 | 0 |
| PRD | 30 | 30 | 0 | 0 |
| BC | 10 | 9 | 1 | 0 |
| LST | 13 | 13 | 0 | 0 |
| SYN | 15 | 14 | 1 | 0 |
| EG | 8 | 6 | 2 | 0 |
| ISO | 8 | 7 | 1 | 0 |
| Còn lại (CAT, UPD, DEL, CMB, IMG, LED, PRC, PW) | 108 | 105 | 3 | 0 |

Tổng: 307 PASS, 1 FAIL (race QA-M2-RR-01).

## 3. Độ phủ pytest (`app/modules/products/*`, `app/services/media.py`)

Lệnh: `COVERAGE_CORE=sysmon pytest <file> --cov=app --cov-branch --cov-append` từng file, rồi `coverage report --include=... -m`.

| `service.py` | Đợt trước | Ba file (`test_products`, `test_m2_qa_cases`, `test_m2_decisions`) | Thêm file QA mới |
|---|---:|---:|---:|
| Dòng | 96,3% | 96,67% | 97,51% |
| Nhánh | 95,9% | 95,87% | 95,87% |

- `controller.py` và `schemas.py`: 100%. `media.py`: 62,67% dòng, 50% nhánh (dòng 66–87, 93–99 chưa phủ).
- Dòng `service.py` chưa phủ còn lại: 86, 90, 278–280 (`_map_integrity`, liên quan trực tiếp RR-01), 401→403, 409→411, 411→415, 439–441, 546–548, 558.
- Test mới của QA: `backend/tests/products/test_m2_rerun_20261027.py` (3 pass, 1 xfail strict).

## 4. Bug và quan sát

| ID | Mức | Mô tả |
|---|---|---|
| QA-M2-RR-01 | Trung bình | Race tạo SKU khác hoa thường (xem 1.2). Vi phạm BR-PRD-04 |
| QA-M2-RR-02 | Thấp | Chưa có xử lý dữ liệu cũ trùng khác hoa thường. DB dev có 3 cặp SKU và 3 cặp barcode từ đợt QA trước, cộng 11 cặp từ race. `by-barcode` dùng `scalar` nên trả một dòng bất kỳ; khôi phục có thể bị chặn. Cần bước dọn khi triển khai |
| Quan sát | — | `include_deleted=true` không kiểm quyền (EG-09, như đợt trước, chưa có BR xác định) |

## 5. Kết luận M2: CHƯA ĐẠT

- Bug QA-M2-RR-01 còn mở (mức Trung bình, trái BR-PRD-04).
- BLOCKED: UI-19 (quét camera thật, gồm kiểm O-04 bằng mã thật), hạn mức gói `[NHÁP]`.
- UI-20 và UI-21 chưa chạy lại.
- Nợ: FEFO (M5), mutation test `mutmut`, JaCoCo Android, độ phủ `media.py` thấp.

B-01, B-02 (tuần tự) và O-04 (API) đã đạt.

## 6. Dữ liệu test cần dọn

Sản phẩm `Rx<i>-1793087509` và `rX<i>-1793087509` trùng hoa/thường có chủ đích (xem `QA-DATA-LOG.md`, mục "M2 chạy lại").

# Kế hoạch kiểm thử M4 — Khách hàng, voucher, điểm tích lũy

Ngày: 2026-10-27. Nguồn chuẩn: `PROJECT_MODULES_ROADMAP.md` mục 6.4 (M4-R1..R6, API, nghiệm thu), `SYSTEM_SPECIFICATION.md` BR-POS-03, mục 3.1 và 4, `DATABASE_SPECIFICATION.md` (Customer, Voucher, I-08, `Store.settings`), `AGENT_FRONTEND.md` 1.3 và 4.
Script: `frontend/doc/test/api/m4/` (chạy trong container, xem `run_m4.sh`). Ảnh UI: `frontend/doc/test/screenshots/m4/`.

## 1. Vai trò dùng khi test

| Ký hiệu | Vai trò | Cờ hiệu lực |
|---|---|---|
| ADM | ADMIN | tất cả |
| MGR | MANAGER | `sale.create`, `discount.manual`, `customer.manage` ... |
| STN | STAFF không cờ thêm | `sale.create`, `return.create`, `stock.count` |
| STC | STAFF + `customer.manage` | như STN thêm `customer.manage` |
| STV | STAFF + `discount.manual` | để kiểm quyền voucher ủy quyền |
| NSC | STAFF bị thu `sale.create` | không `sale.create` (kiểm `POST/PATCH /customers`, `validate`) |
| B | ADMIN của cửa hàng khác | cách ly |

## 2. BR/AC -> TC

| BR / AC | Nội dung | TC |
|---|---|---|
| M4-R1 | `phone` duy nhất trong cửa hàng (khách chưa xóa), `name` bắt buộc | CUS-02, CUS-03, CUS-04, CUS-09, CUS-15 |
| M4-R2 | điểm: tích khi COMPLETED, đổi theo cấu hình, tắt nếu thiếu cấu hình, không vượt số điểm | LOY-01..LOY-06 |
| M4-R3 | mã duy nhất không phân biệt hoa thường; PERCENT/FIXED; điều kiện; ACTIVE/INACTIVE/EXPIRED | VOU-01..VOU-07 |
| M4-R4 | `validate` chỉ tính, không tiêu thụ | VOU-10, VOU-14 |
| M4-R5 | sửa voucher đã dùng: không đổi `code`, `discountType` | VOU-08 |
| M4-R6 | xóa mềm khách, hóa đơn cũ giữ liên kết | CUS-09, CUS-16 |
| BR-POS-03 | một voucher mỗi đơn, hạn dùng, đơn tối thiểu, giảm tối đa, lượt dùng | VOU-06, VOU-13, VOU-14 |
| AC-1 | trùng SĐT -> `CUSTOMER_PHONE_USED`; tìm 4 số cuối | CUS-04, CUS-10 |
| AC-2 | 10% max 50.000 min 200.000: 150.000 / 400.000 / 1.000.000 | VOU-06.a |
| AC-3 | 1 lượt, hai máy đồng thời | VOU-13 |
| AC-4 | quá `endDate`, chưa tới `startDate` | VOU-06.d |
| AC-5 | 100 điểm không dùng 150 | LOY-03 |
| 3.1 / 6.4.3 | ma trận quyền | CUS-12, VOU-11, VOU-15 |
| 4 | idempotency `id`, 401, 404 cách ly, phân trang | CUS-05, CUS-11, CUS-13, CUS-14, VOU-12 |
| I-08 | điểm >= 0; điểm khách = Σ earned - Σ redeemed | LOY-04, INV-1..INV-4 |
| UI | màn hình, picker, quyền hiển thị | UI-M4-01..UI-M4-24 |

## 3. Kỹ thuật -> TC (hộp đen)

| Kỹ thuật | TC |
|---|---|
| Phân vùng tương đương | CUS-02 (tên), CUS-03 (SĐT), VOU-02 (giá trị), VOU-03 (mã), VOU-05 (giới hạn), VOU-10 (đầu vào validate) |
| Giá trị biên | VOU-02 (PERCENT 0/1/99/100/101; FIXED 0/1), VOU-06.a (min-1/min/min+1; cap), VOU-06.b (usage limit-1/limit/limit+1), VOU-06.c (per-customer), VOU-06.d (hết hạn/chưa bắt đầu ±1s, hôm qua/nay/mai, 23:59:59 và 00:00 giờ VN), VOU-05 (số lớn), CUS-02 (255/256), CUS-03 (SĐT biên độ dài), CUS-11 (limit 0/1/200/201), LOY-02 (làm tròn xuống) |
| Bảng quyết định | VOU-06.e: (trạng thái) x (đã bắt đầu) x (chưa hết hạn) x (đạt tối thiểu) x (còn lượt) x (khách còn lượt) -> lý do và thứ tự ưu tiên lý do |
| Chuyển trạng thái | VOU-07: ACTIVE<->INACTIVE, ACTIVE->EXPIRED (suy ra), EXPIRED không đặt được bằng PATCH, gia hạn `endDate`, xóa khi đã dùng; CUS-08/09: ACTIVE<->INACTIVE, xóa mềm (không khôi phục: API không có) |
| Use case | CUS-01, CUS-09, LOY-02, VOU-14 (tạo voucher -> kiểm -> bán -> `usedCount` -> hủy pending -> trả lượt) |
| Ma trận quyền | CUS-12, VOU-11, VOU-15 (mọi endpoint x ADM/MGR/STN/STC/STV/NSC) |
| Pairwise | VOU-06.f: loại giá trị {PERCENT, FIXED} x cap {có, không} x min {0, >0} x giới hạn {không, usage, per-customer} x khách {không, có} |
| Đoán lỗi | CUS-02/03/05/15, VOU-03/05/12/13: rỗng, khoảng trắng, trùng, có dấu, ngày ngược, âm, quá lớn, song song |
| Cách ly cửa hàng | CUS-13, VOU-12 |
| Bất biến | INV-1..INV-4 sau từng nhóm và cuối cùng bằng SQL (`api/m4/invariants.sql`) |

## 4. Danh mục TC API

CUS-01 tạo hợp lệ (STN, MGR, ADM). CUS-02 tên: rỗng, khoảng trắng, 1, 255, 256, có dấu, ký tự đặc biệt, thiếu. CUS-03 SĐT: hợp lệ `0xxxxxxxxx`, `+84`, `84`, có khoảng trắng/gạch; sai: 9 số, 11 số, chữ, 8 số, 15 số, đầu số 02, rỗng/null. CUS-04 trùng SĐT cùng cửa hàng (cả dạng `+84`), khác cửa hàng, khách đã xóa. CUS-05 idempotency (cùng id cùng nội dung, khác nội dung, id của cửa hàng khác, id không phải UUID, UUIDv4). CUS-06 email/địa chỉ/ghi chú/trường thừa. CUS-07 chi tiết. CUS-08 sửa (tên rỗng/null, SĐT trùng, SĐT của chính mình, xóa SĐT, status, body rỗng, trường thừa). CUS-09 xóa mềm và hệ quả. CUS-10 tìm kiếm (tên, hoa thường, không dấu, 4 số cuối, `%`, `_`, khoảng trắng). CUS-11 phân trang. CUS-12 ma trận quyền. CUS-13 cách ly. CUS-14 không token / token sai. CUS-15 song song (cùng SĐT; cùng id). CUS-16 xóa khách đã có hóa đơn: hóa đơn giữ liên kết.
VOU-01 tạo (ADM/MGR 201; STN 403; STV 201). VOU-02 giá trị. VOU-03 mã. VOU-04 ngày. VOU-05 giới hạn và số lớn. VOU-06 validate (a..f). VOU-07 trạng thái. VOU-08 sửa voucher đã dùng / chưa dùng. VOU-09 xóa. VOU-10 validate đầu vào, hoa thường, trim, không tiêu thụ. VOU-11 danh sách, lọc, phân trang, quyền. VOU-12 cách ly. VOU-13 song song (lượt cuối; tạo trùng mã). VOU-14 vòng đời qua POS và `usedCount`. VOU-15 `GET /vouchers/available`.
LOY-01 tính năng tắt khi thiếu cấu hình. LOY-02 tích điểm làm tròn xuống. LOY-03 đổi điểm: đủ, đúng bằng, vượt (AC-5), khách khác cửa hàng. LOY-04 điểm không âm (ràng buộc DB). LOY-05 hủy hóa đơn chờ hoàn điểm. LOY-06 cấu hình lỗi (0, âm, chuỗi), song song hai lần đổi.

## 5. Hộp trắng (nhánh và V(G) xấp xỉ, V(G) = số điểm quyết định + 1)

| Hàm | Quyết định | V(G) | TC phủ |
|---|---|---|---|
| `customers.schemas.normalize_phone` | None, `+84`, `84`+11 số, còn lại | 4 | CUS-03 |
| `_CustomerFields._name/_text/_clean` | None, rỗng sau trim | 3+2 | CUS-02, CUS-06 |
| `CustomerService.create` | id có/không, tồn tại, cùng cửa hàng và nội dung (2 điều kiện), phone có/đã dùng, IntegrityError | 7 | CUS-01, 04, 05, 15 |
| `CustomerService._phone_taken` | exclude_id | 2 | CUS-08 |
| `CustomerService.list` | status, q (2 điều kiện) | 4 | CUS-10, 11 |
| `CustomerService.update` | name None, status None, phone đổi và trùng (3), IntegrityError | 7 | CUS-08 |
| `customers.controller` (6 route) | create đã/chưa tồn tại | 7 | CUS-* |
| `vouchers.schemas.check_rules` | PERCENT khoảng, FIXED <1, max_discount, 2 giới hạn, ngày (3 điều kiện) | 10 | VOU-02, 04, 05 |
| `VoucherService.create` | bad, code trùng, IntegrityError | 4 | VOU-01..05, 13 |
| `VoucherService.list` | status EXPIRED/ACTIVE/INACTIVE, q (2) | 6 | VOU-11 |
| `VoucherService.update` | 7 trường null, code, khóa, trùng mã (2), usage<used, bad, status đổi, IntegrityError | 14 | VOU-07, 08 |
| `VoucherService.delete` | used>0 hoặc linked | 3 | VOU-09 |
| `services.vouchers.effective_status` | ACTIVE, end_date, quá hạn | 4 | VOU-06.d, 07 |
| `compute_discount` | PERCENT, cap, clamp | 4 | VOU-06 |
| `check_voucher_rules` | 6 lớp kiểm (có điều kiện ghép 3 phần) | 9 | VOU-06.e, MC/DC |
| `evaluate_voucher` | không có, per-customer và có khách | 4 | VOU-06, 10 |
| `list_available_vouchers` | customer_id, limited, v.per_customer_limit | 5 | VOU-15 |
| `ensure_voucher_usable` | not valid, NOT_FOUND 404 vs 422 | 3 | test hợp nhất |
| `consume_voucher` | update thành công, tồn tại, không | 3 | VOU-13, 14 |
| `release_voucher` | không nhánh (WHERE used_count>0) | 1 | VOU-14 |
| `loyalty.LoyaltyConfig.enabled/points_earned/redeem_amount` | 4 điều kiện | 6 | LOY-01, 02 |
| `loyalty.adjust_points` | cập nhật thành công, khách tồn tại | 3 | LOY-03, 04 |

Độ phủ đo bằng `pytest-cov` (mục 6 báo cáo). Android: chạy `testDebugUnitTest` cho `feature.customers` và `feature.vouchers`; không có JaCoCo nên độ phủ Android ghi là khoảng trống.

## 6. Giao diện (emulator)

| TC | Nội dung |
|---|---|
| UI-M4-01 | Danh sách khách (có dữ liệu), tìm theo tên và 4 số cuối SĐT |
| UI-M4-02 | Trạng thái rỗng (kết quả tìm không có) |
| UI-M4-03 | Tạo khách hợp lệ |
| UI-M4-04 | Tạo khách SĐT sai, tên rỗng |
| UI-M4-05 | Tạo khách trùng SĐT |
| UI-M4-06 | Chi tiết khách: điểm, số đơn, tổng đã mua, lịch sử |
| UI-M4-07 | Sửa khách |
| UI-M4-08 | Xóa mềm với hộp xác nhận (người có `customer.manage`) |
| UI-M4-09 | Người không có `customer.manage` không thấy nút xóa |
| UI-M4-10 | Picker khách ở màn bán |
| UI-M4-11 | Danh sách voucher (ADMIN/MANAGER) |
| UI-M4-12 | Tạo voucher hợp lệ (bộ chọn ngày) |
| UI-M4-13 | Tạo voucher lỗi: phần trăm > 100 |
| UI-M4-14 | Tạo voucher lỗi: ngày kết thúc trước ngày bắt đầu |
| UI-M4-15 | Sửa voucher |
| UI-M4-16 | Vô hiệu hóa voucher |
| UI-M4-17 | STAFF không có `discount.manual` không thấy quản lý voucher |
| UI-M4-18 | STAFF có `customer.manage` thấy nút xóa |
| UI-M4-19 | Trạng thái tải |
| UI-M4-20 | Trạng thái lỗi mất kết nối và thử lại |
| UI-M4-21 | Xoay màn hình khi đang nhập (form khách) |
| UI-M4-22 | Xoay màn hình khi đang nhập (form voucher) |
| UI-M4-23 | Chọn voucher ở màn bán (nếu có) |
| UI-M4-24 | Font lớn: kiểm cắt chữ (nếu thời gian cho phép) |

## 7. Bất biến cần kiểm

INV-1 điểm khách >= 0 và = Σ `loyalty_points_earned` - Σ `loyalty_points_redeemed` của hóa đơn không hủy (có hóa đơn chờ: redeemed tính, earned chưa). INV-2 `voucher.used_count` = số hóa đơn không `CANCELLED` gắn voucher. INV-3 `used_count <= usage_limit`. INV-4 không có hai khách chưa xóa cùng SĐT trong một cửa hàng; không có hai voucher cùng mã (không phân biệt hoa thường) trong một cửa hàng.

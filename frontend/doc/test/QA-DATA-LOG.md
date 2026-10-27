# QA-DATA-LOG - dữ liệu test do QA tạo

Mục đích: liệt kê mọi bản ghi QA tạo trên backend `localhost:8002` để người dùng dọn sau.
Chỉ thao tác trên cửa hàng test của QA. Mật khẩu không ghi ở đây.

## Cửa hàng test

| Ngày | Loại | Tên / email | ID | Ghi chú |
|---|---|---|---|---|
| 2026-10-27 | store | `qa-test-20261027 Cua hang A` | 01a17b9a-b937-71c3-974b-e40a61dcfd07 | đăng ký qua `POST /auth/register-store` |
| 2026-10-27 | user (ADMIN) | `qa-test-20261027-owner@example.com` / username `qa-test-20261027-owner` | 01a17b9a-ba2c-7b9f-a765-bfaffa81b38d | chủ cửa hàng |

## Bản ghi phát sinh sau đó (cập nhật theo từng module)


| 2026-10-27 | store B | `qa-test-20261027 Cua hang B` (dùng kiểm tra cách ly) | 01a17b9b-8a83-7b56-91e1-ade06ec0edaf | đăng ký qua API |
| 2026-10-27 | user (ADMIN store B) | `qa-test-20261027-ownerb@example.com` | 01a17b9b-8b46-76e0-a03b-98743d4ce9b8 | chủ cửa hàng B |

## Bản ghi phát sinh (M1)

| Loại | Tên / username | ID | Cửa hàng |
|---|---|---|---|
| user | qa-test-20261027-mgr | 01a17b9c-14d3-7340-8aa1-3d8bdb980748 | a |
| user | qa-test-20261027-stf | 01a17b9c-1669-73e9-a524-8618b1c54c35 | a |
| user | qa-test-20261027-lck | 01a17b9c-17cf-7c6a-a8da-0a2ed366af2b | a |
| account CASH | QA Quy phu | 01a17b9c-8830-77d9-a6fc-f20d32deeb36 | A |
| account BANK | QA Ngan hang (9999000111, test) | 01a17b9c-89e1-775b-8370-d1d0e8344f10 | A |
| user (STAFF store B) | qa-stf-20261027 (store B) | (không lưu id; xem GET /users của store B) | B |

## Bản ghi phát sinh (đợt UI M1, 2026-10-27)

| Loại | Tên / email / username | ID | Ghi chú |
|---|---|---|---|
| store | qa-test-20261027 Cua hang UI | (tạo qua UI đăng ký) | email qa-test-20261027-reg@example.com |
| user (ADMIN store UI) | QA Register | (tạo qua UI đăng ký) | cùng email trên |
| user (MANAGER store A) | qa-test-20261027-uimgr | (tạo qua UI) | đã đổi mật khẩu lần đầu |
| user (STAFF store A) | qa-test-20261027-uistf | id lưu trong GET /users?q=... | đã khóa rồi mở khóa; đã đổi mật khẩu lần đầu |
| giao dịch quỹ | ADJUSTMENT +11 trên QA Quy phu | — | điều chỉnh 2.799.989 -> 2.800.000 |
| giao dịch quỹ | TRANSFER 100.000 (cash -> QA Ngan hang) | — | qua UI, MANAGER |
| giao dịch quỹ | TRANSFER 50.000 (cash -> QA Ngan hang) | — | qua UI khi bật/tắt mạng |

## Bản ghi phát sinh (M2, 2026-10-27)

Mỗi lần chạy bộ API M2 sinh một `TS` (epoch giây) dùng trong tên và mã. Danh sách ID đầy đủ của từng lần chạy nằm ở `C:\Users\KETOAN~1\AppData\Local\Temp\claude\...\scratchpad\m2_ids_<TS>.env` (thư mục tạm của phiên, không thuộc repo). Có 3 lần chạy: TS = 1793084429 (chỉ phần đầu), 1793084602 (chạy đủ lần 1), 1793084686 (chạy đủ lần 2, kết quả trong báo cáo).

| Loại | Tên / email / username | ID | Ghi chú |
|---|---|---|---|
| user (MANAGER store A) | qa-m2-mgr-202610271301 (`qa-m2-mgr-202610271301@example.com`) | 01a17c24-b0ac-70f1-850c-c78c802906f4 | tạo qua `POST /users`; đã đổi mật khẩu lần đầu |
| user (STAFF store A, được cấp `product.write`) | qa-m2-stfuq-202610271301 (`qa-m2-stfuq-202610271301@example.com`) | 01a17c24-b1a5-7e93-a35b-53fd473c4dfb | ủy quyền để kiểm ma trận; đã đổi mật khẩu lần đầu |
| store C (cách ly) | `qa-m2-storec-<TS>@example.com`, tên `QA M2 Cua hang C <TS>` | 3 cửa hàng, một lần mỗi lượt chạy (ID trong m2_ids_<TS>.env, trường CSTORE_ID) | đăng ký qua `POST /auth/register-store` |
| user (ADMIN store C) | `qa-m2-storec-<TS>@example.com` | theo cửa hàng C | chủ cửa hàng C |
| danh mục, nhà cung cấp, sản phẩm, combo, ảnh, phiếu nhập | tên có tiền tố `QA M2`, `QA<TS>-...`, SKU `QA<TS>-*`, barcode `QA<TS>*` | trong m2_ids_<TS>.env (CAT1, SUP, PA, PMOUSE, PKEY, PLOW, PEXP, PNEXP, PSRV, PCMP, PTYPE, PDEL, PDEL0, PC1..PC4, PIMG, PIMG2, PCC, PBO, PDL3, PDL4, CATX) | tồn được tạo qua phiếu nhập M3 (phiếu nhập có ID UUIDv7 do QA sinh); dữ liệu PA có giá bán 160.000 sau kiểm PRC-01 |
| ảnh sản phẩm | ảnh giả do QA tạo bằng Pillow (JPEG 200x200, PNG nhiễu 1600x1600, WebP 64x64, GIF, tệp nhị phân 10 MB) | lưu trong thư mục media của backend (`products/<store>/<product>/`) | không phải ảnh thật |
| bản ghi kiểm thử pytest | cửa hàng và người dùng tự tạo bởi `register_store` trong test | DB `postax_test` | test tự tạo, không dọn sau mỗi lần; có thể dọn bằng cách xóa DB test |
| giao dịch trên điện thoại (emulator) | giỏ hàng POS tạm: một dòng "Ca phe QA sua" số lượng 1, đã xóa khỏi giỏ trước khi kết thúc | không có hóa đơn | không hoàn tất thanh toán |

Mật khẩu của các tài khoản trên không ghi trong file này.

## M2 chạy lại (2026-10-27, sau B-01, B-02, O-04)

Mật khẩu không ghi ở đây. Danh sách ID đầy đủ nằm trong thư mục tạm của phiên (m2_ids_1793087148.env, m2_new_ids_1793087392.env, m2_new_ids_1793087455.env, rr_users.env), không thuộc repo.

| Loại | Tên / email | ID | Ghi chú |
|---|---|---|---|
| user (MANAGER store A) | `qa-test-rr-mgr-1793087111@example.com` | 01a17c52-0312-7cd6-ac50-fc5901302b5d | tạo qua `POST /users`, đã đổi mật khẩu lần đầu |
| user (STAFF store A, có `product.write`) | `qa-test-rr-stfuq-1793087111@example.com` | 01a17c52-0894-7e41-aa9b-ef74abb188ca | bị thu rồi cấp lại cờ trong lúc chạy |
| user (STAFF store A, không cờ) | `qa-test-rr-stfnf-1793087111@example.com` | 01a17c52-0d8d-738c-9e81-bac04f17160e | bị cấp rồi thu cờ |
| user STAFF có sẵn (qa-menu) | `qastaff202610271301` | 01a17bf3-3b52-72a4-b134-d3a58f1cdd3b | cấp rồi thu `product.write` khi kiểm giao diện; trạng thái cuối: không cờ |
| store C (cách ly) | `qa-test-rr-storec-<TS>@example.com`, `qa-m2-storec-<TS>@example.com`, TS = 1793087148, 1793087392, 1793087455 (3 cửa hàng, ba lượt chạy cho bộ mới; thêm 1 cho bộ cũ) | store của lượt cũ: 01a17c52-9379-76f2-b5e8-c4e61732c396 | đăng ký qua API |
| sản phẩm B-01/B-02/O-04 (lượt 1793087455) | SKU `RR1793087455-COST`, `AbC-1793087455`, `ĐƯỜNG-1793087455`, `SUA-1793087455`, `NB-1793087455`, combo `RR1793087455-CMB`, `ReP-1793087455` | PB 01a17c57-4642-7150-b8d9-a48820ef3470; PCB 01a17c57-47b5-75ca-8a3e-5a8e41912088; PS 01a17c57-854b-7ae4-8941-1442bdf8ed1f; PV 01a17c57-9ba1-76f4-a4cb-d461f9be29bf; PU 01a17c57-b462-7aed-9181-151cccd02d89; PN 01a17c57-d369-7d10-a019-e669b1dcb2fd; RID 01a17c57-c653-77f3-b968-05bf62281f09 | PN đang ở trạng thái STOP_SELLING; PB có tồn 4 và lô RRL1 |
| sản phẩm đua song song (race) | SKU `Rx<i>-1793087509`, `rX<i>-1793087509` (i = 1..15), mỗi lượt cả hai cùng tên khác hoa thường | nhiều ID, truy theo SKU | **cố ý trùng khác hoa thường** (BUG QA-M2-RR-01); 11 cặp trùng trong DB dev |
| dữ liệu trùng hoa thường từ đợt trước | SKU `qa1793084429-g1` (và `qa..602-g1`, `qa..686-g1`) cùng cặp barcode `qa..bc1` | truy theo SKU | tạo ở đợt QA M2 trước khi có B-02; còn tồn tại trong DB dev (3 cặp SKU, 3 cặp barcode) |
| tập sản phẩm, danh mục, phiếu nhập của bộ cũ chạy lại | SKU `QA1793087148-*`, tên `QA M2 ...1793087148` | trong m2_ids_1793087148.env | đủ như đợt trước |
| ảnh chụp màn hình emulator | `frontend/doc/test/screenshots/m2-rerun/*.png` | | không chứa mật khẩu |
| giao dịch trên điện thoại | không có hóa đơn nào được tạo | | |

## Ban ghi phat sinh (M3, 2026-10-27)

Tat ca nam trong cac cua hang co ten bat dau `qa-test-m3 ` (7 cua hang), moi cua hang co ADMIN `qa-test-m3-<nhan>-<ts>@example.com`; user phu `qa-test-m3-{mgr,stn,stu,std,stu2,mgr3,uimgr,uistn,uistu}-<ts>@example.com`. Moi NCC, san pham (SKU `M3<ts>x<n>`), tai khoan, phieu nhap (PN...) tao trong cac cua hang nay. Danh sach ID chi tiet: dau ra `CREATED|...` cua `api/m3/results_m3_*.txt` (lan chay cuoi) va truy van `select ... from stores where name like 'qa-test-m3%'`.

| Cua hang | ID | Ghi chu |
|---|---|---|
| qa-test-m3 probe 1793088860 | 01a17c6c-b057-73c2-8504-3910bc1b7082 | thu nghiem ban dau |
| qa-test-m3 probe2 1793088904 | 01a17c6d-5cc9-7808-bde2-81bb030dced8 | thu nghiem ban dau |
| qa-test-m3 a / b 1793089156 | 01a17c71-3614-73cf-8146-f708b8707e50 / 01a17c71-4486-7aa9-aee6-1d1208086cf9 | chay API lan 1 (a = chinh, b = cach ly) |
| qa-test-m3 a / b 1793089311 | 01a17c73-9173-7f94-a193-5e12f4396136 / 01a17c73-9eb3-7d57-a4e0-54a35d229286 | chay API lan 2 (ket qua chinh thuc) |
| qa-test-m3 ui 1793089693 | 01a17c79-6764-70fe-82bc-e35ec8e82e71 | cua hang UI: PN000001..PN000007, NCC UI NCC Alpha/Beta/UI_NCC_Moi, SP UI Sua tuoi/UI Banh co han/UI Ban het/UI_SP_them_nhanh, TK `UI Tien mat`, `UI Ngan hang nho` (da ha ve 0) |

Du lieu test pytest (`backend/tests/import_receipts/test_qa_m3_gaps.py`) nam o DB `postax_test`, khong o `postax_db`. Emulator: da dang nhap san `qa-test-m3-uistu-...` (STAFF uy quyen); da dat lai xoay man hinh tu dong.

## Ban ghi phat sinh (M4, 2026-10-27)

Tat ca nam trong cac cua hang ten bat dau `qa-test-m4 ` (7 cua hang), ADMIN `qa-test-m4-<nhan>-<ts>@example.com`; user phu `qa-test-m4-{mgr,stn,stc,stv,nsc,xstn,xstn2,cst,uimgr,uistn,uistc}-<ts>@example.com`. Mat khau khong ghi o day. Tong: 172 khach, 185 voucher, 72 hoa don (CASH/VIETQR) tren cac cua hang nay; moi khach/voucher/san pham (SKU `M4<ts>x<n>`)/NCC/tai khoan/phieu nhap tao trong do. ID chi tiet: dong `CREATED|...` trong `api/m4/results_m4_20261027.txt`, `results_m4_uiseed.txt` va truy van `select ... from stores where name like 'qa-test-m4%'`.

| Cua hang | ID | Ghi chu |
|---|---|---|
| qa-test-m4 a / b 1793093677 | 01a17cb6-313c-725f-8593-3b051d10b1a7 / 01a17cb6-417f-73b3-ae30-ff9452157d8f | lan chay API 1 (con loi script, bo qua ket qua) |
| qa-test-m4 a / b / c 1793093763 | 01a17cb7-81d2-7247-bf55-6ab1baa85be6 / 01a17cb7-91d6-70ad-bb49-474cca6e0579 / 01a17cb7-a2d0-74ed-94bf-ccf1a0b1962b | lan chay API chinh thuc (a chinh, b cach ly, c cho VOU-15) |
| qa-test-m4 x 1793093796 | 01a17cb8-02ce-7d15-947f-55d1b6d525f6 | kiem tra STAFF xem hoa don khach (m4_extra.py) |
| qa-test-m4 ui 1793093934 | 01a17cba-1f25-704d-ba19-0a7ebbd2ba01 | cua hang UI: 6 khach QA934, voucher GIAM10/GIAM20K/HETHAN/TAMNGUNG, UIQA1 (tao tren UI, da tat), 1 hoa don 300.000 cho khach 0912000001 (30 diem), cau hinh diem 10.000/1.000. Da xoa mem khach Khach_Moi_UI_Sua qua UI |

Du lieu test pytest (`backend/tests/vouchers/test_qa_m4_gaps.py`, thuan don vi, khong DB) khong tao du lieu. Emulator: dang dang nhap `qa-test-m4-uistc-1793093934` (STAFF co customer.manage); da khoi phuc `adb reverse tcp:8002`, xoay man hinh tu dong va font_scale 1.0. Buoc quet van la `docker pull alpine` (anh khong dung nua) duoc keo ve trong luc sua script.

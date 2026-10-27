# M3 test plan: nha cung cap va nhap kho

Ngay lap: 2026-10-27. Nguon chuan: SYSTEM_SPECIFICATION 2.1 (BR-PRD-02/03/06/07), 2.3 (BR-PUR-01..04), 2.6 (BR-CASH-01), 3.1; DATABASE_SPECIFICATION (I-01, I-02, I-04, I-05, I-07, ma tran ghi muc 5); PROJECT_MODULES_ROADMAP 6.3 (M3-R1..R7, API, luong 7, nghiem thu 10); AGENT_FRONTEND 1.3, 4.
Thu tu uu tien khi mau thuan: SYSTEM > DATABASE > ROADMAP > AGENT_FRONTEND.

Ma TC: `M3-<nhom>-<so>`. Nhom: SUP (nha cung cap), RCP (lap phieu, tien), BVA (bien), DEC (bang quyet dinh tai khoan), COST (gia von), EXP (lo, han dung), STA (chuyen trang thai, huy), PRM (quyen), ISO (cach ly cua hang), IDM (idempotency), ERR (doan loi), CON (dong thoi), INV (bat bien), WB (hop trang, pytest), UI (emulator).
Script API: `frontend/doc/test/api/m3/m3_api.py` (chay trong container `postax-backend`, ket qua `results_m3_<ngay>.txt`). SQL bat bien: `frontend/doc/test/api/m3/invariants.sql`.

## 1. BR/AC -> TC

| BR / AC | Noi dung | TC |
|---|---|---|
| BR-PUR-01, M3-R1 | co NCC, >=1 dong, GOODS, qty>0, gia>=0, thanh tien lam tron | RCP-01..08, BVA-01..14, ERR-01..12 |
| BR-PUR-01, M3-R4 | 0<=tra ngay<=tong; tra ngay>0 can tai khoan | BVA-20..27, DEC-01..10 |
| BR-PUR-02, I-07 | no = tong - tra ngay; dung mot SupplierDebt; currentDebt | RCP-02, RCP-03, INV-03, INV-07 |
| BR-PUR-04, M3-R6 | huy khi chua tra no va hang chua tieu thu | STA-01..14 |
| BR-PRD-02/03, I-01 | ton chi doi qua chung tu; ton = tong so kho | INV-01, COST-*, RCP-* |
| BR-PRD-06, M3-R3 | gia von binh quan, unit_cost = don gia nhap, purchasePrice | COST-01..10 |
| BR-PRD-07, M3-R2, I-02 | trackExpiry bat buoc lo, han; cong don vao lo | EXP-01..12, INV-02 |
| BR-CASH-01, I-05 | khong am so du, so cai | DEC-*, INV-04, CON-02 |
| M3-R5 | importTime mac dinh, lui <=30 ngay, khong tuong lai | BVA-30..36 |
| M3-R7 | xoa mem NCC, khong xoa khi no/co phieu | SUP-10..16 |
| 3.1 `import.create`, `debt.pay` | ma tran quyen | PRM-01..30 |
| AC-1 | 10.000.000, tra 4.000.000, ket 5.000.000 | RCP-01 |
| AC-2 | gia von 80.000 -> 90.000, unit_cost 100.000 | COST-01 |
| AC-3 | thieu lo -> IMPORT_BATCH_REQUIRED | EXP-01..03 |
| AC-4 | IMPORT_PAID_EXCEEDS_TOTAL, ACCOUNT_BALANCE_INSUFFICIENT | BVA-24, DEC-03 |
| AC-5 | huy hoan ton, ket, no; huy sau tra no -> IMPORT_CANNOT_CANCEL | STA-01..05 |
| AC-6 | cung id: chi nhap mot lan | IDM-01..06 |
| AC-7 | STAFF khong uy quyen: PERMISSION_DENIED; uy quyen: tao duoc | PRM-* |
| Luong 7.2 | them nhanh san pham trong phieu (POST /products voi `product.write`) | RCP-09, UI-08 |
| AGENT_FRONTEND 4 | an/hien theo co | UI-12, UI-13 |
| 11 (CAN DUYET) | huy khi hang khong theo lo da ban | STA-06..09 |

## 2. Ky thuat -> TC

| Ky thuat | TC |
|---|---|
| Phan vung tuong duong | BVA-01..14 (qty, don gia), SUP-02..06 (ten, SDT, email), RCP-04..08 |
| Gia tri bien | BVA-20..27 (tra ngay 0, tong-1, tong, tong+1, -1), BVA-30..36 (importTime 29/31 ngay, tuong lai, +4/+6 phut), qty 0.001/0.0001, ten 255/256, SDT 7/8/15/16 so |
| Bang quyet dinh (tai khoan x du so du x allowNegative x trang thai) | DEC-01..10 |
| Chuyen trang thai phieu / no | STA-01..14 |
| Ma tran quyen | PRM-01..30 (ADMIN, MANAGER, STAFF khong co, STAFF uy quyen import.create, STAFF chi debt.pay, khong token) |
| Cach ly cua hang | ISO-01..10 |
| Pairwise (vai tro x tra ngay {0,mot phan,du} x loai tai khoan {CASH,BANK} x trackExpiry) | RCP-10..19 |
| Doan loi | ERR-01..12, IDM-*, CON-* |
| Doi chieu tien / ton / no | INV-01..07 sau moi nhom |
| Hop trang (statement, branch, condition, MC/DC) | WB-01.. (muc 3, pytest-cov) |
| Giao dien tren emulator | UI-01..20 |

## 3. Hop trang: nhanh va V(G) xap xi

V(G) = 1 + so diem quyet dinh (if, for, while, except, IfExp, moi toan hang and/or), do bang `api/m3/vg.py`.

| Ham | V(G) | Nhanh chinh | Ghi chu |
|---|---|---|---|
| `ImportReceiptService._create` | 50 | import_time ngoai [-30 ngay, +5 phut] (2 dk); replay trong khoa; NCC khong ACTIVE; san pham None/xoa/khong GOODS (3 dk); trackExpiry: thieu lo/han/han qua khu (3 dk); han lech cung lo trong phieu; ton vuot MAX_STOCK; lo da co han khac (3 dk, ton != 0); thanh tien/tong vuot MAX; paid>total; paid>0 khong co tai khoan; tai khoan != ACTIVE; so du khong du va khong allowNegative; due_date truoc ngay nhap; lo moi/lo cu; old_qty<=0 hay binh quan; co tai khoan (ghi so cai); debt>0 | V(G) > 10: can ca MC/DC cho cac dieu kien tien va lo. Nen tach ham (de xuat) |
| `ImportReceiptService.cancel_receipt` | 33 | khong thay phieu; da huy; DEBT_PAID; STOCK_CONSUMED; tai khoan CLOSED; TRACK_EXPIRY_CHANGED; hoan gia nhap (price_unchanged, later); replay gia von / snapshot; hoan tien; huy no | V(G) > 10 |
| `_snapshots_before` | 16 | chuoi phieu huy lien truoc, theo doi gia nhap | > 10 |
| `_replay_average_costs` | 11 | tong ton truoc <= 0, bat dau tu snapshot | > 10 |
| `post_stock_movement` (ledger) | 11 | lo khac san pham; trackExpiry khong lo; ton am; lo am | > 10 |
| `ensure_balance_sufficient`, `post_transaction` | 4, 4 | so tien am, so du < 0, allowNegative, enforce_balance | MC/DC |
| `SupplierService.update_supplier` | 10 | khong doi gi; doi status | |
| `SupplierService.delete_supplier` | 4 | con no; co phieu COMPLETED; xoa duoc | |
| `SupplierService.list_suppliers` | 8 | q, status, has_debt true/false | |
| `ImportReceiptService.list_receipts` | 10 | supplier, status, from, to, q | |

Cach do: chay tung file test cua du an voi pytest-cov (lenh trong yeu cau), cong don vao `.coverage`; test bo sung QA them vao `backend/tests/import_receipts/test_qa_m3_*.py` neu con khoang trong.

## 4. TC hop den (API) - mo ta ngan

Du lieu: cua hang rieng cho tung nhom (ten tien to `qa-test-m3-`). Moi TC ghi: dau vao, ket qua mong doi (theo BR). Danh sach chi tiet va ket qua nam trong `results_m3_<ngay>.txt` (mot dong mot TC: ID|PASS/FAIL/OBS|HTTP|mo ta).

SUP: 01 tao NCC hop le; 02 ten rong; 03 ten chi khoang trang; 04 ten 255/256 ky tu; 05 SDT 7/8/15/16 so, chu; 06 email sai; 07 ten co dau va trim; 08 ten trung (hanh vi); 09 tim q theo ten, SDT; 10 xoa NCC chua co phieu; 11 xoa NCC con no (SUPPLIER_HAS_DEBT); 12 xoa NCC co phieu COMPLETED khong no (SUPPLIER_HAS_RECEIPTS); 13 xoa NCC sau khi huy phieu; 14 chuyen INACTIVE khi con no; 15 NCC INACTIVE lap phieu (SUPPLIER_INACTIVE); 16 NCC da xoa lap phieu; 17 hasDebt, status filter; 18 chi tiet: recent_receipts, open_debts; 19 PATCH null name giu nguyen, null phone xoa.

RCP: 01 AC-1; 02 hai dong, tong = tong thanh tien; 03 khong no -> khong tao SupplierDebt; 04 lam tron nua len (0,5 x 1 = 1); 05 0,333 x 100 = 33; 06 receiptCode PN tang dan; 07 purchasePrice = gia dong cuoi; 08 GET chi tiet khop; 09 tao san pham moi bang POST /products roi nhap; 10..19 pairwise.

BVA: 01 qty 0; 02 qty -1; 03 qty 0.001; 04 qty 0.0001 (4 so le); 05 qty 1000000000 (MAX); 06 qty lon hon MAX; 07 gia 0; 08 gia -1; 09 gia MAX; 10 gia MAX+1; 11 qty chuoi; 12 qty so thap phan 3 so le; 13 gia thap phan 1.5; 14 thanh tien vuot gioi han. 20 tra ngay 0; 21 tong-1; 22 tong; 23 tong+1 (IMPORT_PAID_EXCEEDS_TOTAL); 24 -1 (400); 25 tra>0 khong tai khoan (IMPORT_ACCOUNT_REQUIRED); 26 tra ngay thap phan; 27 due_date. 30 importTime = now-29 ngay OK; 31 now-31 ngay 422; 32 tuong lai +1 ngay 422; 33 +4 phut OK; 34 +6 phut 422; 35 khong mui gio 400; 36 due_date truoc ngay nhap 400.

DEC (tai khoan chi): 01 ACTIVE du so du; 02 ACTIVE vua dung bang so du; 03 ACTIVE thieu 1 dong, khong allowNegative -> ACCOUNT_BALANCE_INSUFFICIENT; 04 thieu, allowNegative -> thanh cong, so du am; 05 INACTIVE -> ACCOUNT_CLOSED; 06 CLOSED -> ACCOUNT_CLOSED; 07 tai khoan cua cua hang khac -> 404; 08 tra 0 + tai khoan CLOSED -> van tao duoc; 09 tai khoan khong ton tai -> 404; 10 so du khong doi khi bi tu choi (khong ghi so cai).

COST: 01 AC-2; 02 ton 0 -> gia von = gia nhap; 03 hai dong cung san pham trong mot phieu theo thu tu; 04 lam tron (gia von le); 05 gia von 0 nhap; 06 ton am (neu dat duoc) khong dat; 07 StockMovement.unit_cost = don gia nhap; 08 purchasePrice cap nhat; 09 average_cost an voi STAFF khong `product.write`; 10 huy phieu tinh lai gia von.

EXP: 01 thieu batch_code; 02 thieu expiry; 03 han hom qua; 04 han hom nay (bien); 05 co lo -> InventoryBatch dung han; 06 nhap lai cung lo cong don; 07 cung lo khac han (IMPORT_BATCH_EXPIRY_MISMATCH); 08 hai lo khac nhau cung san pham; 09 san pham khong trackExpiry kem batch_code (bo qua?); 10 lo co khoang trang (trim); 11 batch_code 100/101 ky tu; 12 GET /products/{id}/batches tong lo = ton.

STA: 01 huy khi chua ban chua tra no (AC-5); 02 huy lan hai (STATE_CONFLICT); 03 huy sau khi tra no mot phan (DEBT_PAID); 04 huy sau khi ban (STOCK_CONSUMED); 05 ly do rong/khoang trang; 06 huy phieu khong no (da tra du) hoan tien; 07 huy khi co phieu nhap sau (cung san pham): gia von tinh lai; 08 hang khong theo lo, da ban mot phan; 09 hang khong theo lo, ton hien tai >= so nhap nhung da ban roi nhap them (CAN DUYET); 10 huy khi tai khoan CLOSED; 11 SupplierDebt thanh CANCELLED, Supplier.currentDebt giam; 12 audit log; 13 phieu CANCELLED khong sua; 14 huy phieu cua cua hang khac 404.

PRM: ma tran 6 vai tro x 7 endpoint. ISO: id cua hang khac -> 404 cho NCC, phieu, san pham, tai khoan, huy. IDM: 01 cung id cung noi dung -> 200, khong ghi lai (dem phieu, ton, so cai); 02 cung id khac noi dung -> 409; 03 cung id khac cua hang; 04 id khong phai UUIDv7 -> 400; 05 gui lai sau khi huy; 06 cung id sau khi bi tu choi (khong tao phieu).

ERR: 01 phieu rong; 02 qty 0 (xem BVA); 03 NCC khong ton tai; 04 san pham da xoa; 05 san pham SERVICE; 06 COMBO; 07 san pham STOP_SELLING; 08 san pham cua cua hang khac; 09 truong thua (extra forbid); 10 note 1000/1001 ky tu; 11 201 dong; 12 trung san pham 2 dong khong lo. CON: 01 hai phieu song song cung san pham (ton, gia von dung); 02 hai phieu cung tru mot tai khoan gan het tien (chi mot thanh cong, so du >= 0); 03 hai request cung id song song (mot phieu); 04 huy song song hai lan.

INV (sau moi nhom, `invariants.sql`): 01 ton san pham = tong so kho (I-01); 02 tong lo = ton cua san pham trackExpiry (I-02); 03 tong tien = tong thanh tien dong, debt = total - paid (I-07); 04 so du tai khoan = so du dau + tong so cai (I-05); 05 balance_after dung chuoi; 06 so kho balance_after chuoi theo seq; 07 Supplier.currentDebt = tong remain nhung khoan nho chua PAID/CANCELLED.

## 5. UI tren emulator (UI-xx)

01 dang nhap ADMIN; 02 danh sach NCC (ten, no); 03 tao NCC; 04 tao NCC loi (ten rong, SDT sai); 05 chi tiet NCC; 06 lap phieu hop le tra mot phan co no; 07 phieu co san pham han dung; 08 them nhanh san pham khi nhap (product.write); 09 tai khoan thieu so du: loi hien dung, khong crash, du lieu giu; 10 danh sach phieu va loc; 11 chi tiet phieu; 12 STAFF khong co co: khong thay muc nhap kho; 13 STAFF uy quyen import.create: thay va tao duoc; 14 xoay man hinh khi dang nhap giu id; 15 mat mang roi gui lai khong tao phieu thu hai; 16 huy phieu (ly do) thanh cong; 17 huy bi chan (DEBT_PAID / STOCK_CONSUMED) hien thong bao; 18 xoa NCC con no (loi); 19 font lon / che do toi (neu con thoi gian); 20 MANAGER xem gia nhap.

Android unit test: `./gradlew testDebugUnitTest --tests "*feature.imports*" --tests "*feature.suppliers*"`. Khong co JaCoCo: do phu Android la khoang trong.

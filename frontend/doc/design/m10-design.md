# M10 — Đối soát ngân hàng bằng nhập sao kê Excel/CSV: Thiết kế giao diện (điện thoại Android, Material 3, Compose)

- Phiên bản: 1.0 (UI/UX, 2026-11-03). Chưa có mã M10 phía ứng dụng (`ReconciliationScreen.kt` chỉ là hàm rỗng). Spec này mô tả, không có mã Compose; Dev-frontend triển khai.
- Đầu vào: `frontend/doc/specs/m10-spec.md` v0.2 (mục 2.3 đã chốt 2026-11-03, 5, 7, 9, 10, 12), `m9-design.md` (mẫu format, quy ước chung), `UIRule.md`, `UISkill.md`, `AGENT_FRONTEND.md` (mục 1.3, 4, 6, 7, 9, 11.2 UI-14, 15, 16 và các UI chung), mã hiện có (`BottomNavItem.kt`, `ScreenDestination.kt`, `MoreMenuContract.kt`, `AndroidManifest.xml`, `strings.xml`).
- Quy ước nhãn: **[ĐÃ CHỐT]** = đã có trong spec M10 mục 2.3 hoặc quy tắc dự án. **[PHỤ THUỘC]** = cần BA/Architect/Backend bổ sung trước khi làm màn. **[ĐỀ XUẤT]** = UI đề xuất, chủ dự án xác nhận. AC-M10-n là mục n của spec mục 12.
- Phạm vi: 5 màn theo spec (M10-S1..S5). S1 gồm 4 bước (chọn tài khoản/tệp, xác nhận cột, xem trước, kết quả) và S3 gồm 2 màn (danh sách, chi tiết); tổng 9 đích điều hướng (mục 1.4). **Không có** nút ghi nợ, nút đồng bộ số dư, nút xuất dữ liệu sao kê, nút xóa giao dịch ngân hàng ở bất kỳ màn nào.

---

## 0. Đối chiếu hiện trạng và chỗ spec còn thiếu hoặc mâu thuẫn (cần BA/Architect trả lời)

### 0.1. Hiện trạng mã (tránh lặp lỗi "có màn mà không có đường vào")

| Thành phần | Hiện trạng | Hệ quả cho M10 |
|---|---|---|
| Tab "Đối soát" (`NavItemRegistry`, `ScreenDestination.Reconciliation = "reconciliation"`, `AppFeature.RECONCILIATION` theo `reconciliation.manage`) | Đã có trên thanh dưới của ADMIN; màn là hàm rỗng | Đường vào của M10 là **tab này**, nội dung là M10-S2 Tổng quan. Không thêm tab, không thêm nhóm menu Thêm (đã đủ 5 tab). MANAGER, STAFF không có cờ nên không thấy tab (AC-M10-10) |
| Chuỗi `recon_*` cũ (`recon_screen_title`, `recon_badge_matched`, `recon_badge_discrepancy`, `recon_badge_unreconciled`, `recon_btn_resolve`, `recon_dialog_resolve_title`) | Thuộc màn đối soát theo tổng tiền đơn (code cũ, spec 1.5 yêu cầu viết lại) | Không dùng lại nghĩa cũ ("CHƯA KHỚP ĐƠN", "Giải trình chênh lệch"). Dev xóa hoặc thay bằng khóa mới ở mục 12; không để hai bộ nghĩa song song |
| `AndroidManifest.xml` | Chỉ có bộ lọc intent của màn khởi động | Nhận tệp từ ứng dụng chia sẻ (mục 3.4) cần thêm bộ lọc `SEND` và `VIEW` cho `Activity` chính. [PHỤ THUỘC] Dev/Architect |
| Biểu ngữ thuê bao | Chưa có biểu ngữ cố định, chỉ Snackbar khi gặp `403 SUBSCRIPTION_READ_ONLY` (đã ghi ở M9 mục 1.1) | M10 dùng cờ chỉ đọc dùng chung đã đề xuất ở M9 mục 2.4; nếu chưa có thì M10 đặt cờ khi nhận `SUBSCRIPTION_READ_ONLY` |
| `SessionEvent.EntitlementRequired` (`SessionEvents.kt`) | Toàn cục chỉ hiện Snackbar `m1_entitlement_required` | Với M10, `ENTITLEMENT_REQUIRED` phải thành **trạng thái màn** "Gói không hỗ trợ" (mục 2.5), không chỉ Snackbar (Snackbar biến mất, tab vẫn mở được) |
| `PosInvoiceDetail` (`pos_invoices/{invoiceId}`) | Có | S3 chi tiết và S4 mở hóa đơn qua route này (nếu ADMIN vào được; ADMIN có) |
| Danh mục thu chi M9 (`expense_categories?createType=`) | Có (M9) | `RECORD_OTHER_INCOME` dùng danh mục loại `OTHER_INCOME` của M9 (mục 7.4) |

### 0.2. Thiếu hoặc mâu thuẫn trong spec M10 (ảnh hưởng thiết kế; chưa tự quyết thay BA)

| # | Vấn đề | Chỗ trong spec | Cách thiết kế tạm thời |
|---|---|---|---|
| G-1 | **Màn chọn cột cần danh sách tên cột của tệp**, nhưng API không trả. `IMPORT_MAPPING_REQUIRED` (422) không nêu `details` gồm gì; `GET import-mapping` chỉ trả cấu hình hoặc profile gợi ý | 7.1, 7.2 | Giả định máy chủ trả trong `details`: `columns` (danh sách tên cột theo thứ tự, không có giá trị dòng dữ liệu để tránh dữ liệu cá nhân) và `suggested_profile`. Nếu không, ứng dụng phải tự đọc `.xlsx` trên máy (nặng, tăng rủi ro, bị cấm bởi tinh thần BR-M10-01). **[PHỤ THUỘC] BA/Architect chốt** |
| G-2 | **Khi chuỗi số dư lệch, dry-run trả gì?** Spec nêu `balance_check = PASSED/SKIPPED`, còn lệch thì lỗi `422 IMPORT_BALANCE_MISMATCH` kèm dòng đầu lệch; nhưng không nói trường `details` | 5.3, 7.2, 7.3 | UI hiểu: 422 = chặn cả tệp, hiển thị dòng đầu lệch (`details.row`). Cần chốt tên trường (`row`, `expected_balance`?). Không hiện số dư của dòng lệch nếu không có trong `details` |
| G-3 | **Dòng lỗi định dạng (`invalid_rows`) có chặn ghi không?** Q-M10-02 chốt: sai số dư hoặc sai số tài khoản thì từ chối cả tệp; chỉ lỗi định dạng ở vài dòng mà tổng vẫn khớp thì ghi phần đúng. Nhưng một dòng bị bỏ thường làm đứt chuỗi số dư, và không rõ ngưỡng "vài dòng". Phản hồi 7.3 không có cờ "chặn/không chặn" | 2.2 Q-M10-02, 5.3, 7.3, 10 | Quy tắc UI: **chặn = máy chủ trả 4xx** (mọi mã ở mục 7.2) hoặc `new_rows = 0`. `invalid_rows` có phần tử mà máy chủ vẫn trả 200: **không chặn**, nhưng bắt người dùng tích "Tôi hiểu N dòng lỗi sẽ không được ghi" trước khi nút bật. **[PHỤ THUỘC] BA xác nhận** |
| G-4 | Ý nghĩa `closing_balance` và `statement_end_balance` trong 7.3 không phân biệt (ví dụ cùng 2.520.696) | 7.3 | Hiển thị `opening_balance` ("Số dư đầu kỳ"), `statement_end_balance` ("Số dư cuối theo sao kê"); `closing_balance` chỉ dùng để so sánh ngầm, không hiện thêm một dòng trùng nghĩa. Hỏi BA |
| G-5 | Cấu trúc phản hồi `GET /reconciliation`, `GET /reconciliation/{id}`, `GET /reconciliation/dashboard`, `GET /reconciliation/unverified-payments` chưa có (chỉ mô tả bằng lời) | 7.1 | Mục 5, 6, 7, 8 liệt kê **trường UI cần**; Architect đối chiếu khi viết hợp đồng API |
| G-6 | `MATCH_TO_PAYMENT` cần `payment_id` nhưng chỉ có tối đa 5 gợi ý; **không có API tìm khoản chờ khác** (ví dụ nhập mã hóa đơn). Nếu khoản đúng không nằm trong 5 gợi ý, ADMIN không có đường | 5.5, BR-M10-16, 7.1 | Chỉ cho chọn trong gợi ý. Ghi câu hỏi mở UI-Q2 |
| G-7 | `COLLECT_REMAINDER` "chỉ khi hóa đơn còn `PENDING_PAYMENT`": không rõ phản hồi chi tiết có trạng thái hóa đơn hay không | 5.5, Q-M10-03 | Giả định `GET /reconciliation/{id}` trả `related_payment.invoice_status`; không có thì ẩn `COLLECT_REMAINDER` |
| G-8 | Dòng `MATCH_TO_PAYMENT` khi số tiền lệch: spec viết "không khớp thì `PAYMENT_NOT_PENDING` hoặc cảnh báo lệch" (không rõ chặn hay chỉ cảnh báo) | 5.5 dòng 1 | UI hiện cảnh báo vàng trước khi gửi, không tự chặn; lỗi máy chủ hiển thị nguyên (mục 7.7) |
| G-9 | Nhập tay (`POST /bank-transactions`): không nói rõ mã lỗi khi `source_transaction_id` đã có; request cũng không có trường mã nguồn | 5.9, 7.1 | UI có ô "Mã giao dịch ngân hàng" tùy chọn (5.9 nói ADMIN nhập hoặc máy chủ sinh). Cần tên trường và mã lỗi (đề xuất `409` mã riêng). Hỏi BA |
| G-10 | UC-M10-04 (xem và lọc `GET /bank-transactions`) và UC-M10-05 (`rematch`) **không có màn** trong mục 10 | 3.1, 10 | Không dựng. Ghi ở "Đề xuất, chưa duyệt" (mục 13) |
| G-11 | Mục 9 luồng 1 ghi "42 dòng, 30 tiền vào, 3 đã có, 1 dòng lỗi" nhưng 27+2+1 = 30, không nêu số dòng tiền ra; dòng đã có (3) và dòng lỗi (1) cộng với 30 tiền vào không tổng 42 nếu có tiền ra | 9 | Không ảnh hưởng thiết kế; QA lưu ý khi viết ca kiểm |
| G-12 | Tên và vai trò của người xử lý (`processed_by`) ở chi tiết đã xử lý: chưa nói API trả tên hay id | 4.1 | UI hiện tên nếu có, không có thì chỉ hiện thời điểm |
| G-13 | Tên tệp có thể chứa tên người (ví dụ `saoke_NguyenVanA.xlsx`) | 8 | Hiển thị tên tệp trên máy người dùng là chấp nhận được; **không gửi tên tệp trong URL, không ghi vào log** (đã nêu spec mục 8). Lưu ý cho Dev |

---

## 1. Bản đồ điều hướng và đường vào

### 1.1. Bản đồ

```
Thanh dưới (ADMIN): Tổng quan · Bán hàng · [Đối soát] · Báo cáo · Thêm      (giữ nguyên, không thêm tab)

[Đối soát] = M10-S2 Tổng quan
  ├── Nút chính "Nhập sao kê"            → M10-S1 bước 1 (recon_import)
  ├── Liên kết "Nhập tay một giao dịch"  → M10-S5
  ├── Thẻ "Chưa khớp" / "Lệch tiền" / "Chờ xử lý" → M10-S3 danh sách (đã đặt sẵn bộ lọc)
  ├── Hàng "Chưa thấy tiền về (n)"       → M10-S4
  └── Thẻ số dư theo tài khoản (chỉ xem, không có nút)

M10-S1  bước 1 Chọn tài khoản và tệp ──(chưa có cấu hình / không nhận diện / xác nhận lần đầu)──▶ bước 2 Xác nhận cột
        bước 1 ──(đã có cấu hình)──▶ bước 3 Xem trước  ◀── bước 2 "Tiếp tục"
        bước 3 ── "Ghi và đối soát" + hộp xác nhận ──▶ bước 4 Kết quả
        bước 4 ── "Xem việc cần xử lý" ──▶ M10-S3 ; "Về tổng quan" ──▶ M10-S2
Ứng dụng khác (Zalo, email, trình duyệt) ── Chia sẻ / Mở bằng ──▶ M10-S1 bước 1 (tệp đã chọn sẵn, mục 3.4)

M10-S3 danh sách ──▶ M10-S3 chi tiết một giao dịch ──▶ (mở hóa đơn) PosInvoiceDetail
M10-S4 ──▶ (mở hóa đơn) PosInvoiceDetail ; ──▶ "Nhập sao kê" (M10-S1)
M10-S5 ──▶ kết quả khớp tại chỗ ──▶ M10-S3 chi tiết (nếu cần xử lý)
```

Nút Back hệ thống: từ S1 bước 1, S3 danh sách, S4, S5 về S2 (tab Đối soát). Từ S1 bước 2, 3 về bước trước (không mất lựa chọn: tài khoản, tệp, mapping được giữ). Từ S1 bước 4 về S2 (không quay lại bước 3 để tránh bấm ghi lần hai). Từ S3 chi tiết về danh sách. Sau đăng xuất, Back không quay lại màn M10 (UI-10); bộ đệm tệp bị xóa (mục 3.5).

### 1.2. Ai thấy gì (ẩn theo cờ; máy chủ vẫn chặn)

Điều kiện hiển thị đặt một chỗ qua `PermissionChecker` (không rải `if (role == ...)`): `canUseReconciliation` = `reconciliation.manage`.

| Vai trò / điều kiện | Tab Đối soát | Nội dung M10 | Ghi chú |
|---|---|---|---|
| ADMIN, gói có `BANK_RECONCILIATION`, thuê bao còn hạn | Có | Đủ 5 màn, mọi nút | |
| ADMIN, thuê bao `EXPIRED`/`CANCELLED` | Có | Xem được S2, S3, S4; **mọi nút ghi mờ**: Nhập sao kê, Nhập tay, Ghi và đối soát, Lưu, Xử lý; biểu ngữ chỉ đọc cố định phía trên | AC-M10-10, UI-09 |
| ADMIN, gói BASIC (không có tính năng) | Có (tab theo cờ quyền) | Mọi màn M10 hiện trạng thái "Gói không hỗ trợ" (mục 2.5); không gọi tiếp các API khác | spec 3.2, 11 |
| MANAGER, STAFF (không có cờ) | **Không có** | Vào bằng liên kết sâu: màn "Bạn không có quyền", không gọi API (như M9 mục 1.3) | AC-M10-10, UI-06, UI-07 |

- Không thêm hàng nào ở menu Thêm cho M10 (đã có tab). [ĐỀ XUẤT mục 13: nếu chủ dự án muốn thêm lối tắt "Nhập sao kê" trong Thêm.]
- Màn M10 không hiển thị cho người không có cờ kể cả khi bộ nhớ đệm quyền cũ: khi nhận `403 PERMISSION_DENIED`, làm mới `permissions`, quay về màn chính kèm Snackbar "Bạn không có quyền" (AGENT_FRONTEND 6.4).

### 1.3. Hạn chế theo thuê bao và mạng (áp dụng mọi màn)

| Điều kiện | Biểu ngữ | Tác động |
|---|---|---|
| Thuê bao chỉ đọc | `recon_banner_read_only` (nền `WarningContainer`, biểu tượng khóa, cố định, không đóng được) | Mờ: Nhập sao kê, Nhập tay, Chọn tệp, Ghi và đối soát, Xử lý, Lưu cấu hình cột. Vẫn dùng: xem, lọc, mở hóa đơn, Back |
| Mất mạng | `recon_banner_offline` (nền `errorContainer`; dùng `OfflineBanner` sẵn có) | Mờ cùng nhóm nút ghi. **Không có bộ đệm M10**: màn chưa tải được thì hiện khối lỗi + "Thử lại". Dữ liệu đã tải vẫn xem được |
| Gói BASIC | Khối trạng thái (mục 2.5), không biểu ngữ | Toàn màn thay bằng khối "Gói không hỗ trợ" |

Khi nút mờ vì thuê bao hoặc mạng: lý do nằm ở biểu ngữ; khi mờ vì chưa đủ dữ liệu: có dòng gợi ý ngay trên nút nêu lý do đầu tiên.

### 1.4. Route đề xuất (theo `ScreenDestination`)

| Màn | Route | Ghi chú |
|---|---|---|
| M10-S2 Tổng quan | `reconciliation` (đã có) | Trang gốc của tab |
| M10-S1 bước 1 | `recon_import` | Nhận tham số tệp từ chia sẻ (URI) qua trạng thái ViewModel, không nhét URI vào route |
| M10-S1 bước 2 | `recon_import_mapping` | Dùng chung ViewModel với bước 1, 3, 4 (phạm vi đồ thị con `recon_import_graph`) |
| M10-S1 bước 3 | `recon_import_preview` | |
| M10-S1 bước 4 | `recon_import_result` | Xóa bước 1..3 khỏi ngăn xếp khi vào |
| M10-S3 danh sách | `recon_todo?result={result}&status={status}` | Tham số lọc ban đầu từ thẻ ở S2 |
| M10-S3 chi tiết | `recon_todo/{reconciliationId}` | Mã nội bộ; không đưa tên đối tác, số tiền vào route |
| M10-S4 | `recon_unverified` | |
| M10-S5 | `recon_manual_txn` | Id giao dịch sinh trong ViewModel, giữ qua `SavedStateHandle` |

---

## 2. Quy ước chung cho mọi màn M10

### 2.1. Bố cục, vùng an toàn, vùng chạm, chữ
Kế thừa M9 mục 2.1 và 2.2, tóm tắt: `AppScreenScaffold` chừa thanh điều hướng, đẩy nội dung khi bàn phím hiện; hero `AppHero` + `AppHeroTopBar`; lề ngang 16dp, khoảng dọc 16dp, giữa thẻ danh sách 10dp, hai nút kề nhau cách 12dp, hai chip cách 8dp; màn dọc, một cột, không cuộn ngang ngoài hàng chip. **Mọi phần tử chạm được cao và rộng >= 48dp**; nút chính ở thanh đáy 56dp; nút trong hộp thoại 48dp; biểu tượng đơn có vùng chạm 48x48dp và `contentDescription`. Chữ theo kiểu chữ theme: tiêu đề `titleLarge`/`headlineSmall` (>= 20sp), nội dung `bodyLarge` (16sp), phụ `bodyMedium` (14sp), nhãn nhỏ nhất `labelMedium` (12sp); cấm `labelSmall` (11sp). Số tiền không bị cắt khi chữ hệ thống 130%/200%.

**Chip** (lọc, kỳ, kết quả): vùng chạm thật >= 48dp cao (bài học M7, `PillChip` mặc định 36dp: truyền `height = 48.dp`); đang chọn nền `primary`, chưa chọn nền `surface` + viền; có trạng thái `selected` cho trình đọc màn hình.

Thanh nút đáy (S1 bước 3, S3 chi tiết, S5): nằm trên inset hệ thống và `imePadding`; vùng cuộn có đệm đáy bằng chiều cao thanh nút.

### 2.2. Hiển thị tiền, số, ngày
- Tiền: `vi-VN`, dấu chấm ngăn nghìn, không thập phân, hậu tố "đ" (ví dụ `1.409.651 đ`). Tiền vào có dấu "+", tiền ra có dấu "−" và nhãn chữ "Tiền vào"/"Tiền ra" kèm theo (không dựa vào dấu hay màu).
- Số dòng: số nguyên có ngăn nghìn.
- Thời điểm: `dd/MM/yyyy HH:mm` giờ Việt Nam (`Asia/Ho_Chi_Minh`), đổi từ ISO-8601 có offset; ngày chọn trong tệp là `dd/MM/yyyy` (không `MM/dd`). Tuổi "N ngày trước" tính theo giờ VN.
- Mọi mốc "hôm nay" tính theo giờ VN, không theo múi giờ máy.

### 2.3. Ngữ nghĩa màu (token, không hex) và nhãn chữ

Luôn kèm nhãn chữ; màu chỉ nhấn mạnh. Dùng `ChipTone` và `MaterialTheme.colorScheme`.

| Kết quả / ý nghĩa | Nhãn chữ (khóa) | Tông | Ghi chú |
|---|---|---|---|
| `MATCHED` | ĐÃ KHỚP (`recon_result_matched`) | `ChipTone.Success` (xanh lá) | |
| `MANUAL_CONFIRMED` | ĐÃ ĐỐI CHIẾU THỦ CÔNG (`recon_result_manual_confirmed`) | `ChipTone.Success` | Khoản xác nhận thủ công nay đã có tiền thật |
| `UNDERPAID` | THIẾU TIỀN (`recon_result_underpaid`) | `ChipTone.Warning` (vàng) | |
| `OVERPAID` | THỪA TIỀN (`recon_result_overpaid`) | `ChipTone.Warning` | |
| `UNMATCHED` | CHƯA KHỚP (`recon_result_unmatched`) | **Trung tính đậm** (`surfaceVariant`, chữ `onSurface`, viền `outline`) [ĐỀ XUẤT] | UIRule dành đỏ cho lỗi và xóa; chưa khớp là việc cần xử lý, không phải lỗi hệ thống. Đỏ gây hiểu nhầm "hỏng". Chủ dự án xác nhận ở UI-Q1 |
| `DUPLICATE` | TRÙNG (`recon_result_duplicate`) | Trung tính nhạt | Chỉ hiện nếu API trả |
| Chờ xử lý (chưa `resolve`) | CHỜ XỬ LÝ (`recon_status_pending`) | `ChipTone.Warning` | |
| Đã xử lý (`resolve`) | ĐÃ XỬ LÝ (`recon_status_resolved`) | `ChipTone.Success` nhạt hoặc trung tính | |
| Lỗi tệp, số dư lệch, sai tài khoản, lỗi nhập | nhãn lỗi + biểu tượng | `colorScheme.error`, `errorContainer` | Khối lỗi chặn, dòng lỗi dưới ô |
| Cảnh báo (quá 7 ngày chưa nhập, số dư không kiểm được, lệch số dư sổ sách) | nhãn cảnh báo + biểu tượng | `SemanticWarning`, `WarningContainer` | |
| Hành động chính | | `colorScheme.primary` | Nhập sao kê, Ghi và đối soát, Xử lý |
| Tiền vào / tiền ra | "Tiền vào" `tertiary`; "Tiền ra" `onSurface` (trung tính) | | Giống M9 (đỏ không dùng cho tiền ra) |

Nút xử lý không dùng đỏ, vì không có hành động xóa trong M10. Hộp xác nhận cuối không có nút đỏ; "Quay lại" là nút an toàn.

### 2.4. Dữ liệu cá nhân trên màn hình (spec mục 8, AC-M10-17)
- Tên đối tác (`counterparty_name`): hiển thị.
- Số tài khoản đối tác: **chỉ dạng che** `******1234` (đúng chuỗi máy chủ trả; ứng dụng không tự ghép, không có trường đầy đủ để hiển thị). Không có nút sao chép số tài khoản.
- Nội dung chuyển khoản: hiển thị ở chi tiết (S3 chi tiết) vì cần đối chiếu `transfer_code`; ở danh sách chỉ 1 dòng. Nội dung có thể chứa số điện thoại của khách; ứng dụng **không che** (máy chủ đã chốt lưu nội dung) nhưng cũng không đưa vào Snackbar, thông báo hệ thống, nhật ký hay ảnh chụp màn hình chia sẻ (đặt `FLAG_SECURE` cho các màn S1 bước 3, S3 chi tiết [ĐỀ XUẤT, hỏi ở UI-Q8]).
- Phản hồi xem trước (7.3) không có nội dung thô: màn xem trước **không** hiển thị nội dung, tên đối tác hay số tài khoản của từng dòng; chỉ số liệu và lý do dòng lỗi (lý do do máy chủ viết, không kèm nội dung ô).
- Số tài khoản của **cửa hàng** (tài khoản BANK đã chọn): hiển thị tên tài khoản, tên ngân hàng và 4 số cuối (`******6631`), không hiển thị đầy đủ.
- Tên tệp: hiển thị trên máy; không gửi trong URL, không ghi log.
- Lỗi `IMPORT_ACCOUNT_MISMATCH` không nêu số tài khoản trong tệp.

### 2.5. Bốn trạng thái dùng chung

| Trạng thái | Danh sách (S3, S4) | Màn đơn (S2, S3 chi tiết, S1 xem trước) | Hộp/bảng |
|---|---|---|---|
| Đang tải | Khung xương (shimmer) 6 hàng, `testTag` `recon_skeleton` | Vòng xoay giữa màn (`LoadingState`), `testTag` `recon_loading`; riêng S2 là khung xương thẻ | Nút có vòng xoay; ô và nút khác khóa |
| Rỗng | Biểu tượng nhẹ + 1 câu hướng dẫn bước tiếp + nút hành động theo màn | Theo từng màn | Bảng chọn rỗng có CTA (nếu có quyền) |
| Lỗi | Trang đầu: khối lỗi giữa màn + "Thử lại" (>= 48dp, ngay dưới câu lỗi). Trang sau: hàng cuối "Không tải thêm được · Thử lại". Lỗi nhẹ: Snackbar | Khối lỗi + "Thử lại"; lỗi nhập hiện ngay dưới ô | Lỗi hiện **trong** hộp/bảng, không bằng Snackbar (Snackbar nằm sau hộp) |
| Thành công | Làm mới danh sách khi quay lại (`ON_RESUME`), Snackbar ngắn | Màn kết quả (S1 bước 4, S5) hoặc Snackbar + cập nhật tại chỗ (S3) | Đóng hộp, báo bằng Snackbar |
| **Gói không hỗ trợ** (`403 ENTITLEMENT_REQUIRED`) | Thay toàn bộ nội dung | Thay toàn bộ nội dung | — |

**Khối "Gói không hỗ trợ"** (dùng chung, giữa màn): biểu tượng khóa nhẹ, tiêu đề `recon_plan_unsupported_title` ("Gói hiện tại chưa có đối soát ngân hàng"), câu `recon_plan_unsupported_message` ("Nâng cấp gói để nhập sao kê và đối soát tự động."), không có nút nâng cấp trong ứng dụng (không có trong đặc tả; tránh thanh toán trong app) và không có "Thử lại" (thử lại cũng bị từ chối). Nút "Về màn chính" 48dp. Không nhấp nháy: nhận `ENTITLEMENT_REQUIRED` thì lưu cờ trong phiên để các màn M10 khác không gọi API thêm.

### 2.6. Nhập liệu (chống lỗi)

| Loại ô | Quy tắc |
|---|---|
| Số tiền (S5) | Bàn phím số; loại mọi ký tự không phải chữ số khi gõ hoặc dán (không dấu trừ, không dấu thập phân); bỏ số 0 đầu; ngăn nghìn khi gõ; giới hạn 14 chữ số; bằng 0 hoặc rỗng thì nút Lưu mờ; ô `amount` luôn dương (chiều chọn bằng điều khiển Tiền vào/Tiền ra) |
| Lý do xử lý (S3) | Nhiều dòng; **tối thiểu 5 ký tự sau khi cắt khoảng trắng hai đầu** (BR-M10-19), tối đa 500 [ĐỀ XUẤT: spec chưa nêu tối đa; theo M9]; đếm ký tự "n/500" và nhắc "tối thiểu 5" khi còn thiếu; loại ký tự điều khiển; chỉ khoảng trắng coi như rỗng; nút Xử lý mờ khi chưa đủ |
| Nội dung giao dịch tay (S5) | 1..500 ký tự [ĐỀ XUẤT], loại ký tự điều khiển, xuống dòng; không dùng để chứa dữ liệu khác |
| Mã giao dịch ngân hàng (S5, tùy chọn) | Chữ hoa, chữ số, gạch ngang, tối đa 64 ký tự [ĐỀ XUẤT]; tự đổi chữ hoa, loại khoảng trắng |
| Ngày, giờ (S5, bộ lọc kỳ) | Chỉ bằng bộ chọn (Date Picker, Time Picker), không gõ tay; không cho ngày tương lai; năm tối thiểu 2020; ngày kết thúc không trước ngày bắt đầu (chọn "Từ" sau "Đến" thì "Đến" tự bằng "Từ"; trong bộ chọn "Đến" các ngày trước "Từ" bị tắt) |
| Ô đã có dữ liệu | Chạm vào thì bôi đen toàn bộ (`AppTextField`) |
| Sau khi báo lỗi | Con trỏ quay về ô lỗi đầu tiên theo thứ tự màn; ô chọn thì cuộn tới và đặt tiêu điểm |
| Tiêu điểm khi mở | Tự đặt vào ô đầu tiên khi có ô nhập (S5: Số tiền; hộp hoặc khu lý do: Lý do khi chọn hành động) |

### 2.7. Chống bấm đúp, xoay màn hình, tiến trình bị thu hồi
- Nút chốt (Ghi và đối soát, Xử lý, Lưu giao dịch, Lưu cấu hình cột): từ lúc bấm đến khi có phản hồi chuyển sang trạng thái đang gửi (vòng xoay) và ViewModel **bỏ qua** các lần bấm sau (không chỉ khóa giao diện). Hộp đang gửi không đóng được, Back bị bỏ qua. Hai cú chạm trong 300 ms ra đúng một yêu cầu.
- Giữ qua xoay màn hình và `SavedStateHandle`: tài khoản đã chọn, tên tệp và bản sao tạm của tệp (đường dẫn trong bộ nhớ ứng dụng, mục 3.5), `import_batch_id` (sinh một lần khi chọn tệp), cấu hình cột đã chọn, kết quả xem trước, các ô tích xác nhận, ô lý do, hành động đã chọn, gợi ý đã chọn, bộ lọc và vị trí cuộn, id giao dịch tay. **Không sinh id mới khi xoay.**
- Lần ghi bị ngắt (mất mạng, hết thời gian) sau khi đã gửi: gửi lại **cùng `import_batch_id` và cùng tệp**; máy chủ trả đúng kết quả cũ nếu đã ghi (spec 6.1). UI không báo "đã có", hiển thị như thành công thường.

---

## 3. M10-S1 — Nhập sao kê (4 bước)

Ba hoặc bốn bước nằm trong cùng một ViewModel (đồ thị con). Đầu mỗi màn S1 có thanh tiến trình chữ "Bước 1/3 · Chọn tệp", "Bước 2/3 · Xác nhận cột" (chỉ khi cần; khi bỏ bước này thì đếm "Bước 2/2"), "Bước 3/3 · Xem trước" (`recon_imp_step_*`). Thanh tiến trình là chữ, không chạm được.

### 3.1. Bước 1 — Chọn tài khoản và tệp

**Bố cục (trên xuống dưới)**
1. Hero: Back · tiêu đề "Nhập sao kê" (`recon_imp_title`).
2. Biểu ngữ cố định: chỉ đọc, rồi cần mạng. (Gói BASIC: thay toàn màn, mục 2.5.)
3. Khối giải thích ngắn (`recon_imp_intro`, `bodyMedium`): "Chọn tài khoản ngân hàng và tệp sao kê .xlsx hoặc .csv (tối đa 5 MB, 5.000 dòng). Dữ liệu chưa được ghi cho đến khi bạn xác nhận."
4. **Ô chọn tài khoản** (bắt buộc): ô chọn cao >= 56dp, hiện tên tài khoản, ngân hàng và 4 số cuối. Chạm mở bảng đáy chỉ liệt kê tài khoản loại `BANK` đang hoạt động (nguồn `GET /accounts` lọc `BANK`, ADMIN có quyền). Tự chọn nếu chỉ có đúng một tài khoản BANK. Hàng tài khoản >= 56dp. Không hiện số dư ở bảng chọn (không cần cho việc này).
5. **Khối chọn tệp**: nút viền lớn "Chọn tệp sao kê" (`recon_imp_pick_file`, cao >= 56dp, biểu tượng tệp). Hỗ trợ cả chọn từ bộ nhớ (mục 3.3) lẫn nhận từ ứng dụng khác (3.4). Sau khi có tệp: thẻ tệp hiện **tên tệp** (1 dòng cắt `…`), loại (`XLSX`/`CSV`), dung lượng (`0,8 MB`), nút chữ "Đổi tệp" (48dp) và nút biểu tượng "Bỏ tệp" (48x48, `contentDescription`).
6. Dòng lỗi dưới khối chọn tệp khi tệp không hợp lệ (mục 3.5).
7. Liên kết chữ "Không có tệp? Nhập tay một giao dịch" (`recon_imp_manual_link`, 48dp) → S5.
8. Thanh đáy: dòng gợi ý + nút "Xem trước" (`recon_imp_btn_preview`, 56dp). Nút mờ cho đến khi có tài khoản **và** tệp hợp lệ (đúng đuôi, <= 5 MB, đọc được); dòng gợi ý nêu lý do đầu tiên ("Chọn tài khoản", "Chọn tệp", "Cần mạng", "Gói đã hết hạn").

Bấm "Xem trước" gọi `POST /reconciliation/imports` với `dry_run = true` (không ghi). Khi đang chờ: màn "Đang đọc tệp…" (vòng xoay giữa màn + nút "Hủy" 48dp, hủy được vì không ghi gì); chữ `recon_imp_reading`. Sau đó:
- Trả `200` → bước 3.
- `IMPORT_MAPPING_REQUIRED` → bước 2 (kèm danh sách cột, G-1).
- Cấu hình đã lưu cho tài khoản nhưng **chưa từng xác nhận trên màn chọn cột** (theo spec 6.3: "profile phải được ADMIN xác nhận trên màn chọn cột lần đầu") → bước 2 chế độ xác nhận. Dev nhận biết bằng `GET /reconciliation/import-mapping` (đã lưu hay chỉ là gợi ý).

**Đổi tài khoản hoặc đổi tệp sau khi đã xem trước:** kết quả xem trước bị hủy (xóa số liệu), sinh `import_batch_id` mới. Không cho ghi bằng số liệu của tệp hoặc tài khoản khác.

**Vùng chạm, thứ tự tab (bước 1):** (1) Back 48x48 → (2) Ô tài khoản >= 56 → (3) "Chọn tệp" >= 56 (hoặc "Đổi tệp" 48 rồi "Bỏ tệp" 48x48) → (4) "Nhập tay một giao dịch" 48 → (5) "Xem trước" 56. Không có ô nhập chữ, nên không có thứ tự IME Next.

**Bốn trạng thái (bước 1)**

| Trạng thái | Hiển thị |
|---|---|
| Đang tải (danh sách tài khoản BANK) | Spinner nhỏ trong ô tài khoản; nút Xem trước mờ |
| Rỗng (cửa hàng chưa có tài khoản BANK) | Trong ô tài khoản: biểu tượng ngân hàng nhẹ, câu `recon_imp_no_bank_account` ("Chưa có tài khoản ngân hàng. Tạo tài khoản loại Ngân hàng trong Tài khoản & Sổ quỹ rồi quay lại."), nút "Mở Tài khoản & Sổ quỹ" 48dp (chỉ khi có quyền `account.manage`, ADMIN có). Khối chọn tệp mờ |
| Lỗi | Tải tài khoản lỗi: dòng lỗi trong ô + "Thử lại". Lỗi tệp: mục 3.5. Lỗi máy chủ khi xem trước: mục 3.8 |
| Thành công | Chuyển bước tiếp theo |

### 3.2. Bước 2 — Xác nhận cột (khi chưa có cấu hình hoặc không nhận diện được)

Hai chế độ cùng bố cục:
- **Xác nhận profile** (máy chủ nhận diện được ngân hàng, lần đầu cho tài khoản này): tiêu đề "Xác nhận định dạng sao kê", thẻ "Đã nhận diện: MB Bank" (tên profile do máy chủ trả), bảng "Cột trong tệp → Ý nghĩa" chỉ đọc, hai nút: "Đúng, tiếp tục" (chính) và "Chọn cột thủ công" (viền).
- **Chọn cột thủ công** (`GENERIC` hoặc người dùng chọn thủ công): ô chọn cho từng trường.

**Bố cục chọn cột thủ công (trên xuống dưới)**
1. Hero: Back · "Chọn cột sao kê" (`recon_map_title`).
2. Biểu ngữ cố định.
3. Chú thích `recon_map_intro`: "Không nhận ra ngân hàng của tệp. Hãy chọn cột nào chứa ngày, số tiền và nội dung. Chọn một lần, ứng dụng nhớ cho tài khoản này."
4. Thẻ tóm tắt nhỏ: tên tài khoản đã chọn và tên tệp.
5. Các ô chọn (bảng đáy một lựa chọn, danh sách cột lấy từ tệp, mỗi hàng >= 56dp; **chỉ hiện tên cột, không hiện giá trị dòng dữ liệu** vì chứa dữ liệu cá nhân, G-1). Thứ tự và thứ tự tab:
   1. **Ngày giao dịch** (bắt buộc) và ô con **Định dạng ngày giờ** (bắt buộc; lựa chọn cố định `dd/MM/yyyy HH:mm:ss`, `dd-MM-yyyy HH:mm:ss`, `dd/MM/yyyy`, chỉ cho các định dạng máy chủ hỗ trợ; dòng phụ nhắc "Ngày trước, tháng sau").
   2. **Cách ghi số tiền** (điều khiển phân đoạn hoặc bảng chọn, bắt buộc): "Hai cột Có/Nợ" · "Một cột có dấu (âm là tiền ra)" · "Một cột kèm cột Thu/Chi". Chọn một thì các ô dưới thay đổi:
      - Hai cột: **Cột tiền vào (Có)**, **Cột tiền ra (Nợ)**.
      - Một cột có dấu: **Cột số tiền**.
      - Một cột kèm chiều: **Cột số tiền**, **Cột chiều (Thu/Chi)**.
   3. **Nội dung** (bắt buộc).
   4. **Số dư sau giao dịch** (tùy chọn, mặc định "Không có"; nhắc `recon_map_balance_hint`: "Có cột số dư thì hệ thống kiểm được chuỗi số dư và chống trùng chắc hơn").
   5. **Mã giao dịch** (tùy chọn; nhắc "Dùng để chống nhập trùng").
   6. **Tên đối tác** (tùy chọn). **Tài khoản đối tác** (tùy chọn; nhắc "Chỉ lưu 4 số cuối").
   7. **Dấu ngăn nghìn của số tiền**: "Dấu phẩy (1,000)" · "Dấu chấm (1.000)" (điều khiển phân đoạn, mỗi mục >= 48x48).
6. Công tắc "Lưu cách chọn này cho tài khoản <tên>" (mặc định bật, vùng chạm 48dp; `recon_map_save_switch`). Bật thì gọi `PUT /reconciliation/import-mapping` khi tiếp tục.
7. Thanh đáy: dòng gợi ý + nút "Tiếp tục" (`recon_map_btn_next`, 56dp), mờ khi thiếu trường bắt buộc, hoặc hai ô cùng được gán vào một cột, hoặc đang gửi.

**Chống nhập sai bước 2**
- Một cột tệp chỉ gán cho một ý nghĩa; chọn trùng thì ô chọn sau hiện lỗi `recon_map_err_duplicate_column` và mờ "Tiếp tục".
- Không cho chọn cùng cột cho tiền vào và tiền ra.
- Cột "Số tiền" không được trùng "Ngày".
- Lỗi do máy chủ phản hồi (`IMPORT_FILE_INVALID` với `details`, `IMPORT_MAPPING_REQUIRED` lặp) hiện ở đầu màn bằng khối lỗi, kèm chữ nêu ô cần sửa; không có chi tiết thì nhắc "Kiểm tra lại cột số tiền và ngày".
- Sau khi "Tiếp tục": gọi lại xem trước (`dry_run = true`) cùng tệp và cấu hình mới; lưu cấu hình (`PUT`) **chỉ sau khi** xem trước thành công (tránh lưu cấu hình sai).

**Vùng chạm:** ô chọn >= 56dp cao, rộng toàn chiều; hàng trong bảng đáy >= 56dp; điều khiển phân đoạn mỗi mục >= 48x48; công tắc 48dp; nút Tiếp tục 56dp. Thứ tự tab như thứ tự đánh số ở mục 5; Back đứng đầu.

**Bốn trạng thái (bước 2)**

| Trạng thái | Hiển thị |
|---|---|
| Đang tải | Đang lấy cấu hình gợi ý: khung xương các ô chọn; sau khi bấm "Tiếp tục" thì vòng xoay trong nút và khóa mọi ô |
| Rỗng | Tệp không có cột nào đọc được (không có hàng tiêu đề): khối `recon_map_empty_columns` ("Không tìm thấy hàng tiêu đề trong tệp."), nút "Chọn tệp khác" (quay bước 1) |
| Lỗi | Dòng lỗi dưới ô; khối lỗi mạng + "Thử lại"; `IMPORT_FILE_INVALID` hiện nguyên lý do máy chủ |
| Thành công | Chuyển sang bước 3 |

### 3.3. Chọn tệp từ bộ nhớ điện thoại

- Mở bộ chọn tệp hệ thống (Storage Access Framework, `ACTION_OPEN_DOCUMENT`): **không xin quyền đọc bộ nhớ**, người dùng chỉ cấp từng tệp. Hiển thị tên tệp bằng tên do hệ thống trả (`OpenableColumns.DISPLAY_NAME`).
- Lọc MIME gợi ý: `.xlsx` (`application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`), `.csv` (`text/csv`, `text/comma-separated-values`, `application/csv`). Không chỉ dựa vào MIME: nhiều điện thoại và ứng dụng gắn `application/octet-stream` hoặc `text/plain` cho tệp CSV, nên Dev bổ sung kiểm theo **đuôi tệp** (không phân biệt hoa thường) và để bộ chọn hệ thống hiện "mọi tệp" khi bộ lọc quá hẹp.
- Tệp ở thư mục Tải xuống, Drive, Zalo (thư mục đã tải), email đã lưu đều chọn được qua bộ chọn.
- Nếu người dùng chọn tệp khác loại hoặc đuôi khác `.xlsx`, `.csv` (ví dụ `.xls`, `.pdf`, ảnh): báo ngay (mục 3.5), không gọi máy chủ.

### 3.4. Nhận tệp từ ứng dụng chia sẻ (Zalo, email, trình duyệt)

- Ứng dụng đăng ký nhận `ACTION_SEND` (một tệp), `ACTION_VIEW` (mở bằng) với các MIME của mục 3.3 và `application/octet-stream` (Zalo, một số trình duyệt gắn MIME này). Mục "Đối soát ngân hàng" hiện trong bảng chia sẻ của hệ thống tên ứng dụng. [PHỤ THUỘC] `AndroidManifest.xml` hiện chưa có bộ lọc này.
- Tệp nhận qua đường dẫn nội dung (`content://`). Quyền đọc chỉ tồn tại ngắn: ứng dụng **sao chép ngay sang bộ nhớ tạm riêng của ứng dụng** (mục 3.5) và dùng bản sao cho xem trước và ghi.
- Khi nhận tệp, các tình huống:

| Tình huống | Hành vi |
|---|---|
| Đã đăng nhập, ADMIN, gói đủ, ứng dụng đang mở hoặc mở nguội | Vào thẳng S1 bước 1 với tệp đã chọn sẵn (thẻ tệp hiện tên, loại, dung lượng); người dùng **vẫn phải chọn tài khoản** (không đoán), nếu chỉ có một tài khoản BANK thì tự chọn |
| Chưa đăng nhập, hoặc đang ở màn khóa sinh trắc/PIN (UI-12), hoặc `mustChangePassword` | Giữ tạm tệp đã sao chép (không đọc nội dung), đi qua đăng nhập, mở khóa hoặc đổi mật khẩu; sau đó vào S1 bước 1. Đăng xuất giữa chừng thì xóa bản sao |
| Người dùng không có `reconciliation.manage` (MANAGER, STAFF) | Màn "Bạn không có quyền"; **xóa bản sao tức thì**; không gọi API |
| Gói BASIC | Khối "Gói không hỗ trợ"; xóa bản sao |
| Thuê bao chỉ đọc | S1 mở được, biểu ngữ chỉ đọc, "Xem trước" mờ (xem trước là gọi API ghi dữ liệu tạm? `dry_run` không ghi, nhưng nhóm nút nhập được vô hiệu theo quy tắc chung để nhất quán; [CHỜ XÁC NHẬN UI-Q9]) |
| Nhiều tệp cùng lúc | Dùng tệp đầu tiên; Snackbar `recon_imp_multi_file` ("Chỉ nhập một tệp mỗi lần, đã chọn tệp đầu tiên") |
| Tệp sai đuôi/quá lớn | Hiện lỗi trong thẻ tệp (3.5); người dùng bấm "Chọn tệp khác" |
| Đang có một lần nhập chưa hoàn tất (bước 3 mở) và nhận tệp mới | Hộp xác nhận "Thay tệp đang nhập?" (nút an toàn "Giữ tệp cũ" bên trái); đổi thì bỏ số liệu xem trước |

### 3.5. Kiểm tệp phía máy trước khi tải lên, và bản sao tạm

- Kiểm trước khi gọi máy chủ (UISkill: chống lỗi): đuôi `.xlsx` hoặc `.csv`; dung lượng <= 5 MB; không rỗng (> 0 byte). Máy chủ vẫn kiểm lại (`IMPORT_FILE_INVALID`, `IMPORT_FILE_TOO_LARGE`). Số dòng tối đa 5.000 do máy chủ kiểm (ứng dụng không đếm dòng).
- Thông báo lỗi tệp (dưới khối chọn tệp, màu lỗi, có biểu tượng): `recon_imp_err_type` ("Chỉ nhận tệp .xlsx hoặc .csv"), `recon_imp_err_size` ("Tệp lớn hơn 5 MB"), `recon_imp_err_empty` ("Tệp rỗng"), `recon_imp_err_unreadable` ("Không đọc được tệp. Hãy lưu tệp về máy rồi chọn lại").
- Bản sao tạm: lưu trong thư mục riêng của ứng dụng (bộ nhớ trong, không chia sẻ). **Xóa** khi: nhập xong (bước 4), người dùng "Bỏ tệp", đổi tệp, hủy luồng, đăng xuất, hoặc ứng dụng khởi động mà không còn luồng nhập đang mở. Không giữ quá cuộc nhập (khớp spec 8: tệp không lưu lại).
- Bản sao dùng lại để gửi lần ghi (`dry_run = false`) cùng nội dung (spec 6.1); nếu bản sao bị mất (hệ thống dọn bộ nhớ) thì hiện lỗi `recon_imp_err_file_lost` ("Tệp không còn trên máy, hãy chọn lại") và về bước 1.

### 3.6. Bước 3 — Xem trước (dry-run)

**Bố cục (trên xuống dưới, cuộn được; thanh đáy cố định)**
1. Hero: Back · "Xem trước sao kê" (`recon_prev_title`) · dòng phụ `recon_prev_subtitle` ("Chưa ghi gì. Kiểm tra rồi mới bấm Ghi").
2. Biểu ngữ cố định: chỉ đọc, cần mạng.
3. **Thẻ "Sẽ ghi vào tài khoản"** (nổi bật, nền `primaryContainer`, luôn đầu danh sách, spec 10 "hiển thị tên tài khoản đã chọn"): nhãn nhỏ "Tài khoản đã chọn", **tên tài khoản** (`titleLarge`, đậm), ngân hàng và 4 số cuối (`bodyMedium`), dòng "Tệp: <tên tệp> · <dung lượng>", dòng "Kỳ sao kê: dd/MM/yyyy → dd/MM/yyyy" (`date_range`). Nút chữ "Đổi tài khoản" **không có** ở bước này (đổi tài khoản = quay bước 1; hiển thị nút "Sửa" 48dp dẫn về bước 1, sau đó phải xem trước lại).
4. **Khối chặn (khi có lỗi chặn)**: ở ngay dưới thẻ tài khoản, nền `errorContainer`, biểu tượng lỗi, tiêu đề + mô tả theo mã (mục 3.8). Khi có khối này, các khối số liệu bên dưới ẩn (không có số liệu để báo).
5. **Số liệu dòng** (thẻ lưới 2x3, mỗi ô có nhãn chữ, số `headlineSmall`):
   - "Tổng số dòng" (`total_rows`)
   - "Tiền vào" (`credit_rows`, tông `tertiary`)
   - "Tiền ra" (`debit_rows`, trung tính)
   - "Dòng mới sẽ ghi" (`new_rows`)
   - "Dòng đã có (bỏ qua)" (`duplicate_rows`, trung tính)
   - "Dòng lỗi (bỏ qua)" (độ dài `invalid_rows`; nền `errorContainer` nhạt khi > 0, nhãn chữ vẫn có)
6. **Kiểm chuỗi số dư**: thẻ có nhãn chữ theo `balance_check`:
   - `PASSED`: biểu tượng dấu tích, nhãn "SỐ DƯ KHỚP" (`ChipTone.Success`), dòng "Số dư đầu kỳ 1.409.651 đ · Số dư cuối theo sao kê 2.520.696 đ" (G-4).
   - `SKIPPED`: biểu tượng cảnh báo, nhãn "KHÔNG KIỂM ĐƯỢC SỐ DƯ" (`ChipTone.Warning`), câu `recon_prev_balance_skipped` ("Tệp không có cột số dư nên chưa kiểm được tệp có bị thiếu dòng hay không. Hãy kiểm tra kỹ trước khi ghi."); **ô tích bắt buộc** "Tôi đã kiểm tra tệp" (48dp) để bật nút Ghi (BR-M10-11).
   - Lỗi (422 `IMPORT_BALANCE_MISMATCH`): thuộc khối chặn ở mục 4 trên, không hiện thẻ này.
7. **Kết quả khớp dự kiến** (`expected_results`, chỉ khi `dry_run`): danh sách 5 hàng, mỗi hàng chip + nhãn chữ + số: ĐÃ KHỚP (xanh lá), ĐÃ ĐỐI CHIẾU THỦ CÔNG (xanh lá), THIẾU TIỀN (vàng), THỪA TIỀN (vàng), CHƯA KHỚP (trung tính). Dòng chú `recon_prev_expected_note`: "Kết quả dự kiến, chưa ghi. Chỉ tính tiền vào; tiền ra chỉ được lưu." Bên dưới nếu `unmatched + underpaid + overpaid > 0` thì dòng phụ "Các dòng này sẽ cần bạn xử lý sau khi ghi".
8. **Dòng lỗi** (khi `invalid_rows` không rỗng): thẻ tiêu đề "N dòng lỗi sẽ bị bỏ qua" (`ChipTone.Error` nhạt), liệt kê tối đa 5 hàng "Dòng 42 · Ngày không hợp lệ" (số dòng theo tệp gốc, lý do do máy chủ trả, không kèm giá trị ô), nút chữ "Xem tất cả (N)" mở bảng đáy cuộn được (hàng >= 48dp, không dùng vùng chạm cho từng hàng). **Ô tích bắt buộc** "Tôi hiểu N dòng lỗi này sẽ không được ghi" (48dp) để bật Ghi (G-3).
9. **Tệp đã nhập trước đó** (UI-15): nếu `new_rows = 0` và `duplicate_rows = total_rows`, thay khối 5..7 bằng thẻ `recon_prev_all_duplicate` ("Tệp này đã được nhập trước đó. Không có dòng mới nào, số dư sổ sách không đổi."), biểu tượng thông tin, trung tính (không phải lỗi). Nút Ghi mờ. Nút "Chọn tệp khác" 48dp.
10. Dòng chú cố định `recon_prev_balance_untouched`: "Ghi sao kê không làm thay đổi số dư sổ sách." (BR-REC-06).
11. **Thanh đáy**: dòng gợi ý + nút "Ghi và đối soát" (`recon_prev_btn_commit`, 56dp, nút chính). Dòng gợi ý nêu lý do mờ đầu tiên.

**Khi nào nút "Ghi và đối soát" bật** (tất cả phải đúng): xem trước thành công (không có khối chặn); `new_rows > 0`; nếu `balance_check = SKIPPED` thì đã tích xác nhận; nếu `invalid_rows` không rỗng thì đã tích xác nhận; tài khoản đã chọn không đổi từ lúc xem trước; chưa đang gửi; không mất mạng; thuê bao chưa chỉ đọc; gói có tính năng. Khi nút mờ, lý do hiện ở dòng gợi ý (`recon_prev_hint_*`).

**Xác nhận hai bước (hộp xác nhận bắt buộc, AC-M10-7/UI-14)**: bấm "Ghi và đối soát" mở hộp `AppDialog` giữa màn:
- Tiêu đề "Ghi sao kê vào hệ thống?" (`recon_prev_confirm_title`).
- Dòng đầu, chữ lớn đậm: **Tên tài khoản** + ngân hàng + 4 số cuối ("Tài khoản: MB Bank ******1002").
- Dòng: "Ghi N dòng mới · bỏ qua D dòng đã có và E dòng lỗi" và "Tiền vào M dòng sẽ được tự đối soát".
- Cảnh báo ngắn: "Sau khi ghi, các khoản chuyển khoản khớp mã sẽ được xác nhận tự động và hóa đơn có thể chuyển sang Hoàn tất. Không thể hoàn tác." (`recon_prev_confirm_warning`).
- Hai nút 48dp: "Quay lại" (nút an toàn, bên trái, viền) · "Ghi và đối soát" (chính, bên phải). Không dùng nút đỏ.
- Bấm ghi: nút có vòng xoay "Đang ghi…", hộp khóa (không đóng bằng chạm ngoài, Back bị bỏ qua). Gửi `dry_run = false` cùng `import_batch_id` và cùng tệp.
- Lỗi: **đóng hộp**, hiện khối lỗi ngay trên thanh đáy hoặc đầu màn (mục 3.8), không dùng Snackbar khi hộp còn mở.

**Vùng chạm và thứ tự tab (bước 3):** (1) Back → (2) "Sửa" của thẻ tài khoản (48) → (3) "Xem tất cả (N)" dòng lỗi (48) → (4) ô tích "Tôi đã kiểm tra tệp" (48, khi có) → (5) ô tích "Tôi hiểu N dòng lỗi…" (48, khi có) → (6) "Ghi và đối soát" (56). Không có ô nhập chữ.

**Bốn trạng thái (bước 3)**

| Trạng thái | Hiển thị |
|---|---|
| Đang tải (xem trước) | Vòng xoay giữa màn + "Đang đọc tệp…" + nút "Hủy" (48dp, hủy gọi mạng, quay bước 1). Với tệp lớn có thể kéo dài; nút Hủy luôn hiện |
| Rỗng | Tệp hợp lệ nhưng `total_rows = 0` hoặc `new_rows = 0` và `duplicate_rows = 0`: thẻ `recon_prev_empty` ("Không tìm thấy giao dịch nào trong tệp."); nút "Chọn tệp khác" |
| Lỗi | Khối chặn (mục 3.8) hoặc khối lỗi mạng + "Thử lại" (gửi lại xem trước cùng `import_batch_id` và tệp) |
| Thành công | Bước 4 |

### 3.7. Bước 4 — Kết quả sau khi ghi

**Bố cục:** hero chỉ có tiêu đề "Đã ghi sao kê" (`recon_res_title`, **không có Back**; Back hệ thống về S2). Biểu tượng dấu tích lớn tông `tertiary` kèm chữ (không chỉ màu). Thẻ tài khoản và kỳ sao kê. Hàng số liệu `results` (cùng cấu trúc `expected_results`, số đã ghi thật): ĐÃ KHỚP, ĐÃ ĐỐI CHIẾU THỦ CÔNG, THIẾU TIỀN, THỪA TIỀN, CHƯA KHỚP, kèm "Đã ghi N dòng mới, bỏ qua D đã có, E lỗi". Dòng chú "Số dư sổ sách không đổi". Hai nút: "Xem việc cần xử lý (n)" (chính 56dp; chỉ hiện khi n = thiếu + thừa + chưa khớp > 0) và "Về tổng quan" (viền 48dp+). Nếu n = 0: chỉ nút "Về tổng quan" chính. Có thể có Snackbar ngắn `recon_res_snackbar` nếu về S2.

Khi nhận phản hồi do **gửi lại cùng `import_batch_id`** (kết quả cũ), hiển thị đúng như lần đầu.

### 3.8. Lỗi máy chủ ở S1 → vị trí hiển thị

| Mã (HTTP) | Hiển thị | Hành động trên màn |
|---|---|---|
| `IMPORT_FILE_INVALID` (422) | Bước 1: dưới thẻ tệp `recon_imp_err_invalid`; nếu có `details` (dòng, lý do) hiện tối đa 3 dòng; bước 2: khối lỗi đầu màn | "Chọn tệp khác" |
| `IMPORT_FILE_TOO_LARGE` (413) | Dưới thẻ tệp `recon_imp_err_too_large` ("Tệp quá 5 MB hoặc quá 5.000 dòng") | "Chọn tệp khác" |
| `IMPORT_MAPPING_REQUIRED` (422) | Không phải lỗi: chuyển bước 2 | — |
| `IMPORT_ACCOUNT_NOT_BANK` (422) | Dưới ô tài khoản `recon_imp_err_account_not_bank`; bỏ chọn; làm mới danh sách | Mở ô tài khoản |
| `IMPORT_ACCOUNT_MISMATCH` (422) | **Khối chặn bước 3** `recon_prev_err_account_mismatch`: "Tệp này không phải của tài khoản <tên> đã chọn. Chọn đúng tài khoản rồi nhập lại." Không nêu số tài khoản trong tệp. Nút "Đổi tài khoản" (48, về bước 1) và "Chọn tệp khác" | Không ghi gì |
| `IMPORT_BALANCE_MISMATCH` (422) | **Khối chặn** `recon_prev_err_balance_mismatch`: "Số dư trong tệp không khớp. Tệp có thể bị thiếu hoặc sửa dòng. Dòng đầu tiên lệch: dòng {row}." Chỉ nêu số dòng; nút "Chọn tệp khác"; **Nút Ghi mờ và không bật được** | Không ghi gì |
| `IMPORT_IN_PROGRESS` (409) | Khối lỗi `recon_err_import_in_progress`: "Đang có lần nhập khác cho tài khoản này. Thử lại sau ít phút." + nút "Thử lại" (gửi lại cùng `import_batch_id`) | Giữ dữ liệu |
| `DUPLICATE_REQUEST` (409, cùng `import_batch_id` khác nội dung) | Sinh `import_batch_id` mới, chạy lại xem trước, Snackbar `recon_err_duplicate_request` | |
| `ENTITLEMENT_REQUIRED` (403) | Khối "Gói không hỗ trợ" (2.5) | Xóa bản sao tệp |
| `SUBSCRIPTION_READ_ONLY` (403) | Bật biểu ngữ chỉ đọc; Ghi mờ; giữ dữ liệu | |
| `PERMISSION_DENIED` (403) | Snackbar "Bạn không có quyền", làm mới `permissions`, thoát về màn chính, xóa bản sao | |
| `AUTH_TOKEN_*` (401), `AUTH_MUST_CHANGE_PASSWORD` | Xử lý toàn cục (UI-10, UI-11) | |
| Mất mạng/hết thời gian khi xem trước | Khối lỗi + "Thử lại" | Giữ tệp |
| Mất mạng/hết thời gian khi ghi (không biết đã ghi chưa) | Khối lỗi `recon_prev_net_error` ("Mất kết nối khi ghi. Chưa rõ sao kê đã được ghi chưa.") hai nút 48dp: **"Thử lại"** (gửi lại cùng `import_batch_id` và cùng tệp: nếu đã ghi, máy chủ trả kết quả cũ, không ghi lần hai) và "Về tổng quan"; khóa các ô tích trong lúc chờ | Giữ `import_batch_id` |
| `INTERNAL_ERROR` (500), khác | Khối lỗi `recon_err_generic` + "Thử lại" | Giữ `import_batch_id` |

Lỗi ghi giữa chừng (AC-M10-11) được máy chủ rollback: UI chỉ hiển thị lỗi và cho thử lại; không có trạng thái "ghi một nửa".

### 3.9. Vô hiệu theo quyền, gói, mạng (S1)

| Phần tử | Hiện khi | Mờ khi | Lý do |
|---|---|---|---|
| Toàn S1 | `reconciliation.manage` | — | Không có cờ: không có đường vào |
| Chọn tệp, Xem trước | luôn trong màn | thuê bao chỉ đọc; mất mạng; chưa chọn đủ | biểu ngữ hoặc dòng gợi ý |
| Ghi và đối soát | luôn trong màn | điều kiện ở mục 3.6 | dòng gợi ý |
| Nhập tay (liên kết) | luôn trong màn | thuê bao chỉ đọc; mất mạng | biểu ngữ |
| Gói BASIC | — | Toàn màn thay bằng "Gói không hỗ trợ" | spec 11 |

### 3.10. Ánh xạ S1

| Thành phần | AC / BR / UI |
|---|---|
| Chọn tài khoản `BANK`, lỗi tài khoản không phải BANK | M10-R1; BR-M10 7.2 `IMPORT_ACCOUNT_NOT_BANK`; spec 10 |
| Kiểm đuôi, dung lượng, nhận tệp từ ứng dụng khác | M10-R1; AC-M10-18 (kích thước); spec 10 |
| Bước chọn cột, xác nhận profile lần đầu, lưu cấu hình | M10-R2; spec 6.3; UC-M10-02; AC-M10-16 |
| Xem trước, không ghi trước khi xác nhận | M10-R3; AC-M10-7; UI-14 |
| Số tổng, tiền vào/ra, dòng mới, trùng, lỗi | spec 7.3; AC-M10-8; UI-14 |
| Kiểm chuỗi số dư PASSED, SKIPPED, lỗi | BR-M10-09, 10, 11; AC-M10-13, 20 |
| Tài khoản sai | BR-M10-03; AC-M10-14; `IMPORT_ACCOUNT_MISMATCH` |
| Kết quả khớp dự kiến | BR-REC-02, 03; spec 7.3 `expected_results`; UI-14 |
| Nhập lại cùng tệp báo toàn bộ đã có | BR-M10-08; AC-M10-6; UI-15 |
| Xác nhận hai bước, hiển thị tên tài khoản | spec 10 "Chống nhập sai"; BR-REC-01 |
| Ghi bằng `import_batch_id` bất biến, thử lại | spec 6.1; AC-M10-11; UI-02, UI-18 (xoay màn) |
| Hai lần nhập cùng lúc | spec 6.2; AC-M10-15 |
| Không đổi số dư sổ sách | BR-REC-06; I-M10-4; AC-M10-9; UI-15 |
| Biểu ngữ chỉ đọc, mất mạng, gói | spec 3.2, 11; AC-M10-10; UI-01, UI-09 |
| Dữ liệu cá nhân không hiển thị lại | spec 7.3, 8; AC-M10-17 |

---

## 4. M10-S2 — Tổng quan (tab "Đối soát")

### 4.1. Bố cục (trên xuống dưới)
1. Hero: tiêu đề "Đối soát ngân hàng" (`recon_hub_title`) (không Back: là tab gốc); phụ đề `recon_hub_subtitle`.
2. Biểu ngữ cố định: chỉ đọc, cần mạng. (Gói BASIC: thay toàn màn.)
3. **Nút chính "Nhập sao kê"** (`recon_hub_btn_import`, 56dp, đầy chiều ngang; mờ khi chỉ đọc hoặc mất mạng) và dưới nó liên kết chữ "Nhập tay một giao dịch" (48dp) → S5. Đặt ở **đầu vùng cuộn**, không dùng thanh đáy (đã có thanh điều hướng của tab; tránh hai thanh chồng nhau).
4. **Thẻ "Lần nhập gần nhất"** theo từng tài khoản BANK (danh sách thẻ nhỏ, mỗi thẻ >= 72dp): tên tài khoản (`bodyLarge`, đậm); "Nhập lần cuối: dd/MM/yyyy HH:mm · N ngày trước" (`bodyMedium`); nếu **quá 7 ngày** hoặc chưa từng nhập: chip `ChipTone.Warning` "QUÁ 7 NGÀY CHƯA NHẬP" (hoặc "CHƯA NHẬP SAO KÊ") kèm biểu tượng cảnh báo; thẻ có nền `WarningContainer` nhạt; chạm thẻ chuyển S1 bước 1 với tài khoản đó đã chọn (nếu ghi được, nếu không chỉ đọc thì chạm không làm gì và không có hiệu ứng gợn sóng). Quy tắc 7 ngày do `Q-M10-10` đã chốt; giá trị nên lấy từ máy chủ nếu có, mặc định 7.
5. **Bộ lọc kỳ** (hàng chip cuộn ngang, 48dp): "Tất cả" (mặc định) · "Tháng này" · "30 ngày qua" · "Chọn khoảng ngày" (bảng đáy hai ô "Từ ngày", "Đến ngày" bằng Date Picker, "Đến" không trước "Từ", không ngày tương lai, nút "Áp dụng" mờ khi sai). Mặc định "Tất cả" để không giấu việc chưa xử lý cũ [ĐỀ XUẤT, UI-Q3]. Áp dụng `from`, `to` của `GET /reconciliation/dashboard`.
6. **Thẻ theo kết quả** (lưới 2x2; mỗi thẻ cao >= 96dp, chạm được >= 48dp, có nhãn chữ, số `headlineSmall`, nhãn `labelLarge`, biểu tượng nhỏ):
   - **Đã khớp** (xanh lá): `MATCHED` (+ `MANUAL_CONFIRMED` ở dòng phụ "trong đó đối chiếu thủ công: n"). S3 chỉ liệt kê việc cần xử lý, nên thẻ "Đã khớp" **không chạm được** (chỉ thông tin, không gợn sóng) [ĐỀ XUẤT; hỏi UI-Q4] để tránh mở danh sách ngoài phạm vi spec.
   - **Lệch tiền** (vàng): `UNDERPAID` + `OVERPAID` (dòng phụ "Thiếu: a · Thừa: b"). Chạm → S3 lọc Thiếu/Thừa, "Chưa xử lý".
   - **Chưa khớp** (trung tính đậm): `UNMATCHED`. Chạm → S3 lọc Chưa khớp, "Chưa xử lý".
   - **Chờ xử lý** (vàng): tổng số kết quả `processing_status = PENDING` (mọi loại) và **tiền chờ xử lý** (tổng `đ`). Chạm → S3 lọc "Tất cả cần xử lý".
7. **Hàng "Chưa thấy tiền về"** (hàng chạm cao >= 56dp): "Chưa thấy tiền về" + số khoản (huy hiệu vàng khi > 0), mũi tên → S4. Chú thích nhỏ `recon_hub_unverified_desc`: "Khoản xác nhận thủ công quá 48 giờ nhưng chưa thấy trong sao kê" (giờ lấy từ cấu hình, mặc định 48).
8. **Số dư theo tài khoản** (một thẻ cho mỗi tài khoản BANK, hiển thị cạnh nhau, UI-16): tiêu đề tên tài khoản; ba dòng nhãn-giá trị:
   - "Số dư sổ sách" (`Account.current_balance`)
   - "Số dư theo sao kê" kèm dòng nhỏ "tại dd/MM/yyyy HH:mm" (thời điểm của giao dịch mới nhất)
   - "Chênh lệch" = theo sao kê − sổ sách, có dấu "+"/"−". Bằng 0: nhãn "KHỚP" (`ChipTone.Success`). Khác 0: nhãn "LỆCH" (`ChipTone.Warning`) và câu `recon_hub_diff_note` ("Chỉ để tham khảo. Có thể do chưa nhập sao kê mới nhất hoặc do khoản chưa ghi sổ.")
   - Không có số dư trong sao kê: một dòng "Chưa có số dư theo sao kê" thay hai dòng sau, không hiện chênh lệch (spec 5.7).
   - Dòng chú cuối thẻ (cố định): "Nhập sao kê không thay đổi số dư sổ sách." (BR-REC-06).
   - **Không có nút "đồng bộ số dư"** hay "cập nhật số dư". Khi lệch và người dùng muốn sửa: liên kết chữ `recon_hub_adjust_link` ("Điều chỉnh quỹ trong Tài khoản & Sổ quỹ", 48dp, chỉ khi `account.manage`) mở màn tài khoản M1 (spec 1.3, BR-REC-06: sửa số dư dùng `ADJUSTMENT` của M1). [ĐỀ XUẤT, UI-Q5: chủ dự án xác nhận có thêm lối đi này không]
9. Chân màn: vùng đệm đủ cao để thanh điều hướng không che nội dung cuối.

### 4.2. Vùng chạm và thứ tự tab
(1) "Nhập sao kê" 56 → (2) "Nhập tay một giao dịch" 48 → (3) thẻ lần nhập gần nhất (mỗi thẻ >= 72, từ trên xuống) → (4) chip kỳ (từ trái qua phải, 48) → (5) thẻ "Lệch tiền", "Chưa khớp", "Chờ xử lý" (thẻ "Đã khớp" không có tab nếu chỉ thông tin) → (6) hàng "Chưa thấy tiền về" 56 → (7) liên kết "Điều chỉnh quỹ…" 48 (nếu hiện). Hero không có Back.

### 4.3. Bốn trạng thái

| Trạng thái | Hiển thị |
|---|---|
| Đang tải | Khung xương: thẻ lần nhập, lưới 4 thẻ, hàng "Chưa thấy tiền về", 1 thẻ số dư; nút "Nhập sao kê" hiện nhưng mờ đến khi tải xong (`testTag` `recon_skeleton`) |
| Rỗng (cửa hàng chưa nhập sao kê nào, không có kết quả) | Giữa màn: biểu tượng ngân hàng nhẹ, tiêu đề `recon_hub_empty_title` ("Chưa có sao kê nào"), câu `recon_hub_empty_message` ("Nhập sao kê Excel hoặc CSV từ ứng dụng ngân hàng để đối chiếu tiền chuyển khoản với đơn hàng."), nút CTA "Nhập sao kê" 56dp (mờ khi chỉ đọc/mất mạng; **không dựng nút khi không có quyền: màn này vốn chỉ ADMIN vào được nên luôn dựng**) và liên kết "Nhập tay một giao dịch" |
| Rỗng có lọc kỳ | Thẻ về 0, không dùng khối rỗng; hiện chú `recon_hub_filter_empty` ("Không có dữ liệu trong kỳ này") và nút "Xóa bộ lọc" 48dp |
| Lỗi | Trang không tải được: `ErrorState` ("Không tải được tổng quan", "Thử lại" 48dp), thẻ ẩn; lỗi khi đổi bộ lọc: **thay toàn bộ số bằng khối lỗi** (không để số cũ trông như hiện hành) |
| Thành công | Không có thao tác ghi ở S2; khi quay về từ S1 bước 4 hoặc S3 sau xử lý: tự làm mới (`ON_RESUME`), Snackbar ngắn nếu có |
| Gói không hỗ trợ | Khối ở mục 2.5 thay toàn bộ nội dung (trừ hero) |

### 4.4. Ánh xạ S2

| Thành phần | AC / BR / UI |
|---|---|
| Thẻ theo kết quả, nhãn chữ + màu | spec 10 M10-S2; BR-REC-03; UI-16 |
| Lần nhập gần nhất, cảnh báo quá 7 ngày | spec 10, Q-M10-10 (đã chốt), mục 13 rủi ro "nhập thủ công" |
| Số dư sổ sách cạnh số dư theo sao kê, chênh lệch, không có nút đồng bộ | M10-R8; BR-REC-06; I-M10-4; AC-M10-9; UI-16 |
| Hàng "Chưa thấy tiền về" | M10-R9; BR-REC-09; BR-POS-08 |
| Tiền chờ xử lý | spec 7.1 `dashboard` ("tiền chờ xử lý") |
| Biểu ngữ chỉ đọc, mất mạng, gói | spec 3.2, 11; UI-01, UI-09; AC-M10-10 |
| Ẩn theo quyền | AC-M10-10; UI-06, UI-07 |

---

## 5. M10-S3 — Danh sách cần xử lý và chi tiết một giao dịch

### 5.1. S3 danh sách

**Bố cục (trên xuống dưới)**
1. Hero: Back · "Cần xử lý" (`recon_todo_title`) · phụ đề số kết quả (`recon_todo_subtitle`, "12 giao dịch").
2. Biểu ngữ cố định.
3. **Bộ lọc kết quả** (hàng chip cuộn ngang, chọn một, 48dp): "Tất cả" · "Chưa khớp" · "Thiếu tiền" · "Thừa tiền". Mặc định lấy từ thẻ ở S2 nếu có.
4. **Điều khiển phân đoạn trạng thái** (`AppSegmentedControl`, 48dp): "Chưa xử lý" (mặc định) · "Đã xử lý". Gửi `processing_status`.
5. Chip "Thời gian ▾" (bảng đáy giống S2 mục 5; mặc định "Tất cả") và nút chữ "Xóa bộ lọc" (48dp) khi khác mặc định.
6. **Danh sách thẻ giao dịch** nhóm theo ngày giao dịch (tiêu đề ngày `labelLarge`: "Hôm nay", "Hôm qua", `dd/MM/yyyy`; theo `transaction_time` giờ VN). Mỗi thẻ (cả thẻ chạm được, cao >= 80dp):
   - Dòng 1 trái: **tên đối tác** (`bodyLarge`, đậm, 1 dòng, cắt `…`; thiếu thì "Không rõ đối tác"); phải: số tiền (`titleMedium`, "+279.000 đ").
   - Dòng 2: nội dung 1 dòng (`bodyMedium`, `onSurfaceVariant`, cắt `…`) (không che, chỉ cắt; mục 2.4).
   - Dòng 3: chip kết quả (ví dụ THIẾU TIỀN vàng; luôn kèm chữ), giờ `HH:mm`, tên tài khoản ngân hàng của cửa hàng (nhãn nhỏ >= 12sp) và số tài khoản đối tác dạng che `******1234` nếu có.
   - Với `UNDERPAID`/`OVERPAID`: dòng phụ "Cần thu 279.000 đ · Nhận 259.000 đ · Thiếu 20.000 đ" (`bodyMedium`).
   - Thẻ `EXPIRED_PAYMENT`: chip phụ "KHOẢN ĐÃ HẾT HẠN"; thẻ `AMBIGUOUS_CODE`: "MÃ KHÔNG RÕ"; thẻ `MULTIPLE_CODES`: "NHIỀU MÃ TRONG NỘI DUNG" (nhãn chữ, tông trung tính).
   - Thẻ đã xử lý: chip "ĐÃ XỬ LÝ" + tên hành động ("Bỏ qua", "Ghi thu khác"...).
7. Chân danh sách: vòng xoay khi tải tiếp; hàng lỗi "Không tải thêm được · Thử lại"; chú thích `recon_todo_footer_count` khi hết trang. Phân trang cursor; tải tiếp khi còn <= 4 thẻ tới cuối; mỗi lần đổi bộ lọc về trang đầu.

**Vùng chạm và thứ tự tab:** (1) Back → (2) chip kết quả (trái qua phải) → (3) điều khiển phân đoạn (mỗi mục >= 48x48) → (4) chip Thời gian → (5) "Xóa bộ lọc" → (6) thẻ (từ trên xuống). Không có ô nhập chữ.

**Bốn trạng thái**

| Trạng thái | Hiển thị |
|---|---|
| Đang tải | 6 thẻ khung xương; bộ lọc khóa khi tải trang đầu |
| Rỗng, "Chưa xử lý", chưa lọc | Biểu tượng dấu tích nhẹ, `recon_todo_empty_title` ("Không có giao dịch nào cần xử lý"), `recon_todo_empty_message` ("Tiền vào đã khớp hết với đơn hàng. Nhập sao kê mới để tiếp tục đối soát."), nút "Nhập sao kê" (48dp+; mờ khi chỉ đọc hoặc mất mạng) |
| Rỗng, có lọc | Biểu tượng tìm kiếm, `recon_todo_empty_filter` + nút "Xóa bộ lọc" |
| Rỗng, "Đã xử lý" | `recon_todo_empty_resolved` ("Chưa có giao dịch nào được xử lý"), không nút |
| Lỗi | Trang đầu: `ErrorState` + "Thử lại"; trang sau: hàng "Thử lại"; `VALIDATION_FAILED`: Snackbar + đặt lại bộ lọc |
| Thành công | Về từ chi tiết sau xử lý: danh sách làm mới, thẻ biến khỏi tab "Chưa xử lý"; Snackbar `recon_todo_resolved_ok` |

### 5.2. S3 chi tiết một giao dịch

**Bố cục (trên xuống dưới, cuộn được; thanh đáy cố định cho hành động)**
1. Hero: Back · "Chi tiết giao dịch" (`recon_det_title`).
2. Biểu ngữ cố định.
3. **Thẻ giao dịch**: số tiền lớn (`headlineLarge`, "+279.000 đ") kèm nhãn "Tiền vào"; chip kết quả (nhãn chữ) và chip trạng thái xử lý; các dòng nhãn-giá trị: Thời điểm giao dịch (mốc 1), Tài khoản (tên cửa hàng, ngân hàng, 4 số cuối), Đối tác (tên), Tài khoản đối tác (dạng che), Nội dung (nhiều dòng, đầy đủ, chọn-sao chép không có), Nguồn ("Nhập từ tệp"/"Nhập tay"), Nhập lúc (mốc 2), Khớp lúc (mốc 3). Giao dịch đã xử lý thêm "Xử lý lúc" (mốc 4) và người xử lý (nếu có, G-12).
4. **Thẻ kết quả** (chỉ khi có `Reconciliation`): lý do bằng chữ (ví dụ "Không tìm thấy mã chuyển khoản trong nội dung", `recon_det_reason_*` cho `EXPIRED_PAYMENT`, `AMBIGUOUS_CODE`, `MULTIPLE_CODES`); với `UNDERPAID`/`OVERPAID`: ba dòng "Cần thu · Đã nhận · Chênh lệch" (`expected_amount`, `actual_amount`, `difference_amount`); dòng "Khoản thanh toán liên quan": mã chuyển khoản (`transfer_code`), mã hóa đơn, trạng thái hóa đơn (chip), nút chữ "Mở hóa đơn" (48dp) → `PosInvoiceDetail`.
5. **Gợi ý khớp** (khi `UNMATCHED`/`OVERPAID`, tối đa 5; tiêu đề `recon_det_suggest_title` "Gợi ý khoản đang chờ"): mỗi gợi ý là một thẻ chọn một (cao >= 72dp, vùng chạm cả thẻ, dấu chọn ở trái): mã hóa đơn + mã chuyển khoản, số cần thu, thời điểm tạo ("2 giờ trước"), nhãn chữ "CÙNG SỐ TIỀN" (xanh lá nhạt) hoặc "LỆCH x%" (vàng). Sắp xếp theo máy chủ (cùng số tiền, gần thời điểm). Không có gợi ý: `recon_det_suggest_empty` ("Không có khoản nào đang chờ gần giống giao dịch này."). Gợi ý **không ghi gì** cho đến khi người dùng chọn hành động và xác nhận.
6. **Chọn hành động** (tiêu đề `recon_det_action_title` "Cách xử lý"): chỉ dựng các hành động **được phép với kết quả này** (bảng ở 5.3), mỗi hành động là một thẻ chọn một (cao >= 64dp, tên + mô tả 1 dòng). Giao dịch đã xử lý hoặc `MATCHED`/`MANUAL_CONFIRMED`: không có khối này (mục 5.5).
7. **Vùng nhập theo hành động đã chọn** (hiện dưới thẻ hành động đã chọn):
   - `MATCH_TO_PAYMENT`: bắt buộc chọn một gợi ý (ở mục 5). Nếu chưa chọn: dòng lỗi mềm `recon_det_err_pick_suggestion` (hiện khi bấm Xử lý hoặc khi rời hành động). Số tiền gợi ý khác số tiền giao dịch: hộp cảnh báo vàng "Số tiền chuyển (x) khác số cần thu (y)" (G-8).
   - `RECORD_OTHER_INCOME`: **ô chọn danh mục thu khác** (bảng đáy; danh mục loại `OTHER_INCOME` của M9, `ACTIVE`; hàng >= 56dp). Rỗng: biểu tượng + "Chưa có danh mục thu khác" + nút "Tạo danh mục" 48dp (mở M9-S5 với `createType=OTHER_INCOME`, quay lại chọn sẵn, như M9; mờ khi chỉ đọc hoặc mất mạng; chỉ dựng khi có quyền M9 `cashbook.write`/`account.manage`, ADMIN có) [PHỤ THUỘC danh mục M9].
   - `REFUND_CUSTOMER`: khối thông tin `recon_det_refund_info`: "Chỉ ghi nhận quyết định hoàn tiền. Ứng dụng không chuyển tiền và không ghi sổ quỹ. Hãy chuyển trả khách qua ngân hàng; lần chuyển sẽ hiện trong sao kê sau dưới dạng tiền ra." (BR-M10-21).
   - `COLLECT_REMAINDER` (chỉ khi `UNDERPAID` **và** hóa đơn còn `PENDING_PAYMENT`, G-7): khối thông tin `recon_det_collect_info`: "Hủy khoản chờ cũ, tạo khoản mới đúng số đã nhận (259.000 đ). Phần còn thiếu (20.000 đ) chờ thu bằng cách khác." (số lấy từ dữ liệu).
   - `IGNORE`: khối thông tin `recon_det_ignore_info` ("Không liên quan đến bán hàng. Không thay đổi sổ sách.").
   - Với mọi hành động: **ô "Lý do" bắt buộc** (nhiều dòng, 5..500 ký tự sau khi cắt hai đầu, đếm ký tự, mô tả `recon_det_note_hint` "Ví dụ: Khách chuyển nhầm, đã hẹn hoàn lại"). Lỗi dưới ô: `recon_det_err_note_short` ("Lý do tối thiểu 5 ký tự"), hiện ngay khi rời ô hoặc khi gõ rồi xóa bớt, không hiện khi ô chưa chạm.
8. **Thanh đáy**: dòng gợi ý (lý do nút mờ đầu tiên: "Chọn cách xử lý", "Chọn một gợi ý", "Chọn danh mục", "Nhập lý do (tối thiểu 5 ký tự)", "Cần mạng", "Gói đã hết hạn") + nút "Xử lý giao dịch" (`recon_det_btn_resolve`, 56dp, nút chính). Nút mờ khi: chưa chọn hành động; thiếu gợi ý hoặc danh mục theo hành động; lý do < 5 ký tự; đang gửi; thuê bao chỉ đọc; mất mạng.

**Hộp xác nhận bắt buộc (mọi hành động xử lý)**: tiêu đề `recon_det_confirm_title` ("Xác nhận xử lý?"), số tiền lớn có dấu, các dòng: Đối tác, Hành động (tên tiếng Việt), Đối tượng liên quan (hóa đơn đã chọn hoặc danh mục), Lý do (cắt 2 dòng). Câu cảnh báo theo hành động:
- Mọi hành động: "Không thể xử lý lại sau khi xác nhận." (BR-M10-20).
- `MATCH_TO_PAYMENT`: "Khoản thanh toán sẽ được xác nhận và hóa đơn có thể chuyển sang Hoàn tất."
- `RECORD_OTHER_INCOME`: "Sẽ ghi một khoản thu khác vào sổ quỹ."
- `COLLECT_REMAINDER`: "Khoản chờ cũ sẽ bị hủy và tạo khoản mới đúng số đã nhận." (cảnh báo vàng, `WarningContainer`).
- `REFUND_CUSTOMER`, `IGNORE`: "Không thay đổi sổ sách."
Hai nút 48dp: "Quay lại" (an toàn, viền, bên trái) · "Xác nhận xử lý" (chính, bên phải). Không dùng đỏ cho hành động nào (không có xóa). Bấm xác nhận: vòng xoay, hộp khóa. Lỗi: đóng hộp, hiện lỗi đúng chỗ (mục 5.4).

**Vùng chạm và thứ tự tab (chi tiết):** (1) Back → (2) "Mở hóa đơn" 48 → (3) thẻ gợi ý (từ trên xuống, >= 72) → (4) thẻ hành động (>= 64) → (5) ô danh mục (>= 56; chỉ `RECORD_OTHER_INCOME`) → (6) ô Lý do (>= 96, Done đóng bàn phím và cuộn tới nút) → (7) "Xử lý giao dịch" 56. Khi ô Lý do hiện, tiêu điểm tự vào ô đó sau khi chọn hành động xong (không vào ngay khi mở màn).

**Back khi đã nhập lý do hoặc đã chọn hành động mà chưa xác nhận:** hộp "Bỏ thay đổi?" (an toàn "Tiếp tục xử lý" bên trái, "Bỏ" bên phải). Đang gửi: Back bị bỏ qua.

### 5.3. Bảng hành động hiển thị theo kết quả (từ spec 5.5)

| Kết quả giao dịch | Hành động được dựng (theo thứ tự) |
|---|---|
| `UNMATCHED` | `MATCH_TO_PAYMENT` (cần gợi ý), `RECORD_OTHER_INCOME`, `IGNORE` |
| `UNMATCHED` lý do `EXPIRED_PAYMENT` | `REFUND_CUSTOMER`, `RECORD_OTHER_INCOME`, `IGNORE` (không có `MATCH_TO_PAYMENT`; khoản cũ đã hủy) |
| `OVERPAID` | `REFUND_CUSTOMER`, `RECORD_OTHER_INCOME`, `MATCH_TO_PAYMENT` (gán phần thừa cho khoản khác, cần gợi ý), `IGNORE` |
| `UNDERPAID` | `COLLECT_REMAINDER` (khi hóa đơn còn `PENDING_PAYMENT`), `IGNORE` |
| `MATCHED`, `MANUAL_CONFIRMED`, `DUPLICATE` | Không có hành động (không cần xử lý, ngoài danh sách S3 "Chưa xử lý") |

Hành động **không được phép** thì **không dựng** (không mờ), vì kết quả quyết định: tránh mời chọn việc server sẽ từ chối. Khi `UNDERPAID` mà hóa đơn không còn `PENDING_PAYMENT`: không dựng `COLLECT_REMAINDER`; hiện dòng giải thích `recon_det_collect_unavailable` ("Hóa đơn không còn chờ thanh toán nên không thể thu phần còn thiếu qua đối soát."). Tên hành động tiếng Việt: Khớp với khoản đang chờ · Ghi nhận thu khác · Hoàn tiền cho khách · Thu phần còn thiếu · Bỏ qua (khóa `recon_action_*`).

### 5.4. Lỗi máy chủ ở S3 chi tiết

| Mã (HTTP) | Hiển thị | Tiêu điểm |
|---|---|---|
| `VALIDATION_FAILED` (400) lý do rỗng hoặc < 5 | Dưới ô Lý do `recon_det_err_note_short`; đóng hộp | Vào ô Lý do |
| `RECONCILIATION_ALREADY_RESOLVED` (409) | Làm mới chi tiết: hiện trạng thái "ĐÃ XỬ LÝ" kèm hành động đã chọn lần trước; Snackbar `recon_err_already_resolved` ("Giao dịch này đã được xử lý trước đó"); mất khối chọn hành động | — |
| `RESOLUTION_NOT_ALLOWED` (422) | Khối lỗi đầu màn `recon_err_not_allowed`; làm mới chi tiết (kết quả có thể đã đổi) | Hành động đã chọn bỏ chọn |
| `PAYMENT_NOT_PENDING` (409) | Ngay dưới danh sách gợi ý `recon_err_payment_not_pending` ("Khoản này không còn chờ thanh toán"); bỏ chọn gợi ý; làm mới gợi ý | Cuộn tới danh sách gợi ý |
| `NOT_FOUND` (404) | Màn "Không tìm thấy giao dịch" + nút "Về danh sách" | — |
| `ENTITLEMENT_REQUIRED` (403) | Khối "Gói không hỗ trợ" | — |
| `SUBSCRIPTION_READ_ONLY` (403) | Bật biểu ngữ chỉ đọc; nút mờ; giữ dữ liệu | — |
| `PERMISSION_DENIED` (403) | Snackbar, làm mới `permissions`, về màn chính | — |
| Mất mạng sau khi gửi | Khối lỗi trong màn: "Mất kết nối. Chưa rõ giao dịch đã được xử lý chưa." nút "Kiểm tra lại" (gọi `GET` lại chi tiết; `ĐÃ XỬ LÝ` thì hiện thành công; chưa thì mở lại nút Xử lý) | — |
| `INTERNAL_ERROR` (500), khác | Khối lỗi + "Thử lại" | — |

Vì `resolve` hai lần cùng kết quả bị chặn ở máy chủ (BR-M10-20), "Kiểm tra lại" bằng `GET` là đường thử lại an toàn; **không gửi lại tự động**.

### 5.5. Bốn trạng thái của chi tiết

| Trạng thái | Hiển thị |
|---|---|
| Đang tải | Vòng xoay giữa màn (`recon_loading`) |
| Rỗng | Không áp dụng; 404 → "Không tìm thấy giao dịch". Giao dịch tiền ra (`DEBIT`) không có `Reconciliation`: hiện thẻ giao dịch, chú `recon_det_debit_note` ("Tiền ra chỉ được lưu, không đối soát"), không có khối hành động |
| Lỗi | Khối lỗi + "Thử lại"; lỗi nhẹ: Snackbar; lỗi nhập: dưới ô |
| Thành công | Sau xử lý: ở lại chi tiết, thẻ chuyển "ĐÃ XỬ LÝ" kèm hành động, lý do, mốc 4; Snackbar `recon_det_resolved_ok` ("Đã xử lý giao dịch") kèm nút "Về danh sách" (48dp, không tự quay) hoặc Back |
| Đã xử lý (chỉ xem) | Thay khối chọn hành động bằng thẻ "Đã xử lý": tên hành động, lý do, thời điểm, người xử lý (nếu có); không có nút ghi |

### 5.6. Vô hiệu theo quyền, gói, mạng (S3)

| Phần tử | Hiện khi | Mờ khi |
|---|---|---|
| Toàn S3 | `reconciliation.manage` | — (không cờ: không có đường vào) |
| Thẻ hành động, nút Xử lý, "Tạo danh mục" | giao dịch chưa xử lý | thuê bao chỉ đọc; mất mạng |
| Xem danh sách, chi tiết, mở hóa đơn, lọc | luôn | chỉ mờ bộ lọc khi mất mạng mà chưa có dữ liệu |
| Gói BASIC | — | Khối "Gói không hỗ trợ" |

### 5.7. Ánh xạ S3

| Thành phần | AC / BR / UI |
|---|---|
| Danh sách theo kết quả và trạng thái xử lý | UC-M10-06; spec 10 M10-S3; BR-REC-03 |
| Gợi ý khớp tối đa 5, không ghi | BR-M10-15, 16; Q-M10-11 (đã chốt); UC-M10-07 |
| Bảng hành động theo kết quả | M10-R6; spec 5.5 |
| Lý do tối thiểu 5 ký tự | BR-M10-19; AC-M10-12 |
| Hộp xác nhận, một lần xử lý | BR-M10-20; I-M10-6; AC-M10-12 |
| `COLLECT_REMAINDER` chỉ khi còn `PENDING_PAYMENT` | Q-M10-03 (đã chốt); M5-R10 |
| `REFUND_CUSTOMER` không sinh sổ | BR-M10-21 |
| `EXPIRED_PAYMENT` | BR-M10-17; AC-M10-4 |
| Hiện mã nhiều và mã không rõ | BR-M10-12 (`AMBIGUOUS_CODE`, `MULTIPLE_CODES`) |
| Số tiền cần thu, đã nhận, chênh lệch | BR-M10-13; AC-M10-2, 5 |
| Bốn mốc thời gian | BR-REC-05; M10-R7 |
| Che số tài khoản đối tác, hiển thị tên đối tác | spec 8; AC-M10-17; Q-M10-06b (đã chốt) |
| Chỉ đọc, mất mạng, gói | AC-M10-10; UI-01, UI-09 |
| Lỗi mạng không tự gửi lại, kiểm bằng GET | UI-02 (cùng nguyên tắc) |

---

## 6. M10-S4 — Chưa thấy tiền về

Khoản `Payment` xác nhận thủ công quá `manualVerifyGraceHours` (mặc định 48) mà chưa có giao dịch ngân hàng khớp (M10-R9, BR-POS-08). Không tự thu hồi; chỉ để ADMIN điều tra.

### 6.1. Bố cục (trên xuống dưới)
1. Hero: Back · "Chưa thấy tiền về" (`recon_unv_title`) · phụ đề số khoản (`recon_unv_subtitle`).
2. Biểu ngữ cố định.
3. Khối giải thích `recon_unv_intro` (nền `WarningContainer`, biểu tượng thông tin): "Những khoản này nhân viên đã xác nhận là nhận được chuyển khoản, nhưng chưa thấy trong sao kê đã nhập sau {giờ} giờ. Hãy nhập sao kê mới nhất rồi kiểm tra lại. Ứng dụng không tự hoàn lại khoản nào." Giá trị giờ lấy từ cấu hình/máy chủ nếu có, mặc định 48; không hard-code trong chuỗi.
4. **Dòng "Sao kê nhập gần nhất"** (theo dữ liệu S2: ngày nhập gần nhất; cảnh báo vàng nếu quá 7 ngày) với nút chữ "Nhập sao kê" (48dp) → S1. Mục đích: nguyên nhân phổ biến nhất là chưa nhập sao kê.
5. **Danh sách thẻ** (cursor): mỗi thẻ cao >= 80dp, cả thẻ chạm được → `PosInvoiceDetail` (hóa đơn liên quan):
   - Dòng 1: mã hóa đơn (`bodyLarge`, đậm) và số tiền khoản (`titleMedium`).
   - Dòng 2: "Mã chuyển khoản: PT…" (`bodyMedium`).
   - Dòng 3: "Xác nhận thủ công lúc dd/MM/yyyy HH:mm" và người xác nhận (nếu API trả; G-5).
   - Chip vàng "QUÁ HẠN N GIỜ"/"N NGÀY" (tính từ hạn 48 giờ đến nay, theo giờ VN, kèm nhãn chữ).
   - Tên tài khoản nhận tiền nếu có.
6. Chân danh sách: vòng xoay, "Thử lại" ở trang sau, chú thích đếm.

Không có nút thu hồi, hủy khoản, xác nhận lại, hay "Đánh dấu đã kiểm tra" (không có trong đặc tả; xem mục 13).

### 6.2. Vùng chạm và thứ tự tab
(1) Back 48x48 → (2) "Nhập sao kê" 48 → (3) thẻ khoản (từ trên xuống, cả thẻ >= 80). Không có ô nhập chữ.

### 6.3. Bốn trạng thái

| Trạng thái | Hiển thị |
|---|---|
| Đang tải | 6 thẻ khung xương |
| Rỗng | Biểu tượng dấu tích nhẹ, `recon_unv_empty_title` ("Không có khoản nào cần rà soát"), `recon_unv_empty_message` ("Mọi khoản xác nhận thủ công đã có tiền về hoặc chưa đến hạn kiểm tra."), nút "Nhập sao kê" (48dp+; mờ khi chỉ đọc/mất mạng) để cập nhật dữ liệu |
| Lỗi | Trang đầu: `ErrorState` + "Thử lại"; trang sau: hàng "Thử lại" |
| Thành công | Không có thao tác ghi; sau khi quay về từ S1 (đã nhập sao kê) danh sách làm mới (`ON_RESUME`) và khoản đã khớp biến mất |
| Gói không hỗ trợ | Khối ở 2.5 |

### 6.4. Vô hiệu theo quyền, gói, mạng
Màn chỉ xem: không có nút ghi, nên thuê bao hết hạn chỉ cần biểu ngữ; "Nhập sao kê" mờ khi chỉ đọc hoặc mất mạng. MANAGER và STAFF không thấy màn (spec 3.2 dòng cuối: không thấy các khoản MANUAL quá hạn).

### 6.5. Ánh xạ S4

| Thành phần | AC / BR / UI |
|---|---|
| Danh sách khoản thủ công quá 48 giờ | M10-R9; BR-REC-09; BR-POS-08; UC-M10-09 |
| Mở hóa đơn liên quan | spec 10 M10-S4 |
| Không tự thu hồi | spec 5.8 |
| Chỉ ADMIN thấy | spec 3.2; AC-M10-10 |

---

## 7. M10-S5 — Nhập tay một giao dịch lẻ

### 7.1. Bố cục (trên xuống dưới, cuộn được; thanh đáy cố định)
1. Hero: Back · "Nhập tay giao dịch" (`recon_man_title`).
2. Biểu ngữ cố định.
3. Chú thích `recon_man_intro`: "Dùng khi không có tệp sao kê. Giao dịch sẽ được đối chiếu với đơn hàng ngay sau khi lưu."
4. Khối lỗi gửi (chỉ khi có lỗi cấp form: mất kết nối, `NOT_FOUND`, `DUPLICATE_REQUEST`).
5. Các ô (thứ tự dưới đây cũng là thứ tự tiêu điểm):
   1. **Loại**: điều khiển phân đoạn "Tiền vào" (mặc định) · "Tiền ra" (mỗi mục >= 48x48; có nhãn chữ). Chọn "Tiền ra": dòng chú `recon_man_debit_note` ("Tiền ra chỉ được lưu, không đối soát.").
   2. **Số tiền** (ô lớn, `headlineSmall`, hậu tố "đ", nhận tiêu điểm khi mở màn, quy tắc mục 2.6).
   3. **Tài khoản ngân hàng** (ô chọn, như S1 bước 1; tự chọn nếu chỉ có một).
   4. **Thời điểm giao dịch** (ô chọn: Date Picker rồi Time Picker; mặc định "Bây giờ"; không tương lai; năm >= 2020; nút chữ "Đặt lại Bây giờ" 48dp khi đã chọn tay).
   5. **Nội dung chuyển khoản** (nhiều dòng, bắt buộc với tiền vào để tìm `transfer_code`; ví dụ gợi ý `recon_man_desc_hint` "Nội dung như trong tin nhắn ngân hàng"; 1..500 ký tự [ĐỀ XUẤT]).
   6. **Mã giao dịch ngân hàng** (tùy chọn): dòng phụ `recon_man_srcid_helper` ("Nhập nếu có để tránh bị ghi trùng khi sau này nhập sao kê. Để trống thì hệ thống tự tạo.", G-9).
6. Thanh đáy: dòng gợi ý + nút "Lưu giao dịch" (`recon_man_btn_save`, 56dp).

### 7.2. Vùng chạm và thứ tự tab / IME

| # | Phần tử | Chạm | IME |
|---|---|---|---|
| 1 | Back | 48x48 | |
| 2 | Loại Tiền vào/Tiền ra | mỗi mục >= 48x48 | |
| 3 | Số tiền (bàn phím số) | >= 56 | Next |
| 4 | Tài khoản | >= 56 | Enter mở bảng |
| 5 | Thời điểm; "Đặt lại Bây giờ" | >= 56; >= 48 | Enter mở bộ chọn |
| 6 | Nội dung | >= 96 | Next |
| 7 | Mã giao dịch | >= 56 | Done: đóng bàn phím, cuộn tới nút Lưu |
| 8 | Lưu giao dịch | 56 | |

Back khi đã nhập bất kỳ ô nào: hộp "Bỏ giao dịch đang nhập?" (an toàn "Tiếp tục nhập" bên trái). Đang gửi: Back bị bỏ qua.

### 7.3. Hộp xác nhận trước khi lưu (bắt buộc)
Tiêu đề `recon_man_confirm_title` ("Lưu giao dịch ngân hàng?"); số tiền lớn có dấu và nhãn "Tiền vào"/"Tiền ra"; các dòng: Tài khoản (tên + 4 số cuối), Thời điểm, Nội dung (2 dòng), Mã giao dịch (nếu có). Chú: khi **Tiền vào** "Giao dịch sẽ tự đối chiếu với đơn đang chờ; khoản khớp sẽ được xác nhận ngay." (`recon_man_confirm_note_credit`); khi **Tiền ra** "Chỉ lưu lại, không đối soát." Hai nút 48dp: "Quay lại sửa" (an toàn) · "Lưu giao dịch" (chính). Bấm lưu: vòng xoay, hộp khóa. Lỗi: đóng hộp, hiện lỗi đúng chỗ.

### 7.4. Nút Lưu: khi nào mờ
Số tiền rỗng, bằng 0 hoặc vượt trần; chưa chọn tài khoản; nội dung rỗng khi Tiền vào; thời điểm ở tương lai; đang gửi; ở chế độ khóa sau lỗi mạng; thuê bao chỉ đọc; mất mạng; gói BASIC. Dòng gợi ý nêu lý do đầu tiên.

### 7.5. Lỗi máy chủ → vị trí hiển thị

| Mã (HTTP) | Hiển thị | Tiêu điểm |
|---|---|---|
| `VALIDATION_FAILED` (400) có `details.fields` | Dưới từng ô: amount, account_id, transaction_time, description, transaction_type | Ô lỗi đầu tiên theo thứ tự màn |
| `IMPORT_ACCOUNT_NOT_BANK` (422) | Dưới ô Tài khoản `recon_man_err_account_not_bank`; bỏ chọn | Ô Tài khoản |
| Mã trùng giao dịch (chờ spec, G-9) | Dưới ô Mã giao dịch `recon_man_err_srcid_exists` ("Mã này đã có trong hệ thống") | Ô Mã giao dịch |
| `NOT_FOUND` (404) | Khối lỗi gửi; làm mới danh sách tài khoản | — |
| `DUPLICATE_REQUEST` (409) | Khối lỗi gửi + "Xem tổng quan"; sinh id mới | — |
| `ENTITLEMENT_REQUIRED` (403) | Khối "Gói không hỗ trợ" | — |
| `SUBSCRIPTION_READ_ONLY` (403) | Bật biểu ngữ chỉ đọc; Lưu mờ | — |
| `PERMISSION_DENIED` (403) | Snackbar, làm mới `permissions`, thoát form | — |
| Lỗi mạng sau gửi | Khối lỗi gửi: ô chuyển chỉ đọc; "Thử lại" (cùng `id`, cùng payload; máy chủ trả bản ghi cũ nếu đã ghi) và "Sửa nội dung" (đổi nội dung thì sinh `id` mới sau khi kiểm bằng `GET /bank-transactions` tìm theo `id`; nếu máy chủ không có API tra theo `id` thì chỉ có "Thử lại") | Giữ `id` |
| `INTERNAL_ERROR` (500), khác | Khối lỗi gửi + "Thử lại" | Giữ `id` |

Lưu ý: `POST /bank-transactions` có trường `id` từ phía ứng dụng (spec 7.1) nên chống trùng khi gửi lại theo cách M9: sinh một lần khi mở màn, giữ qua xoay, đổi khi nội dung đổi. Chống bấm đúp theo 2.7.

### 7.6. Bốn trạng thái

| Trạng thái | Hiển thị |
|---|---|
| Đang tải (danh sách tài khoản) | Spinner trong ô Tài khoản (ô Số tiền vẫn nhập được); Lưu mờ |
| Rỗng (chưa có tài khoản BANK) | Dòng `recon_man_no_account` + nút "Mở Tài khoản & Sổ quỹ" (như S1), Lưu mờ |
| Lỗi | Tải tài khoản lỗi: dòng lỗi trong ô + "Thử lại"; lỗi theo ô; khối lỗi gửi |
| Thành công | **Màn kết quả tại chỗ** (thay form, không có Back về form để tránh lưu hai lần): dấu tích, "Đã lưu giao dịch", số tiền, chip **kết quả khớp** do máy chủ trả (ĐÃ KHỚP xanh lá / ĐÃ ĐỐI CHIẾU THỦ CÔNG xanh lá / THIẾU TIỀN, THỪA TIỀN vàng / CHƯA KHỚP trung tính / "KHÔNG ĐỐI SOÁT (TIỀN RA)"). Nếu kết quả cần xử lý: nút chính "Xử lý ngay" → S3 chi tiết. Nút "Nhập tiếp" (viền, mở form mới với `id` mới) và "Về tổng quan". |

### 7.7. Ánh xạ S5

| Thành phần | AC / BR / UI |
|---|---|
| Nhập tay, tự chạy khớp | UC-M10-03; BR-M10 5.9; spec 10 M10-S5 |
| Tiền ra chỉ lưu | BR-REC-04; BR-M10-05 |
| Mã giao dịch nhập hoặc sinh | spec 5.9; BR-M10-04 (chống trùng) |
| Số tiền, thời điểm, nội dung | BR-M10-05, 06, 07 (ràng buộc cùng tinh thần) |
| `id` giữ qua thử lại, xoay | UI-02, UI-18 |
| Chỉ đọc, mất mạng, gói | AC-M10-10; UI-01, UI-09 |

---

## 8. Mốc kiểm thử UI ngắn (gợi ý cho QA; không thay `UI-xx` của AGENT_FRONTEND)

| Mã đề xuất | Kiểm | Màn |
|---|---|---|
| UI-M10-01 | ADMIN thấy tab Đối soát; MANAGER, STAFF không thấy; vào liên kết sâu ra "Bạn không có quyền" | tất cả |
| UI-M10-02 | Chọn `.csv` MIME `application/octet-stream` từ Zalo vẫn nhận (kiểm đuôi) | S1 |
| UI-M10-03 | Chia sẻ tệp `.pdf`/`.xls` vào ứng dụng: báo "Chỉ nhận .xlsx hoặc .csv", không gọi API | S1 |
| UI-M10-04 | Xem trước không làm đổi số liệu S2 (số thẻ, số dư) cho đến khi ghi | S1, S2 |
| UI-M10-05 | Nút Ghi mờ khi `SKIPPED` chưa tích, khi `new_rows = 0`, khi có khối chặn | S1 |
| UI-M10-06 | Nhập lại cùng tệp: thẻ "Tệp này đã được nhập", nút Ghi mờ | S1 |
| UI-M10-07 | Xoay màn hình ở bước 3: giữ số liệu, ô tích, `import_batch_id` | S1 |
| UI-M10-08 | Lý do 4 ký tự: nút Xử lý mờ; 5 ký tự: bật | S3 |
| UI-M10-09 | Hành động không hợp kết quả không được dựng (ví dụ `UNDERPAID` không có "Hoàn tiền") | S3 |
| UI-M10-10 | Thuê bao hết hạn: nút nhập, ghi, xử lý, nhập tay mờ; xem được | tất cả |
| UI-M10-11 | Gói BASIC: khối "Gói không hỗ trợ" | tất cả |
| UI-M10-12 | Không có chuỗi "Đồng bộ số dư", "Ghi nợ" ở bất kỳ màn nào | tất cả |
| UI-M10-13 | Số tài khoản đối tác chỉ dạng `******nnnn` | S3, S4 |
| UI-M10-14 | Chip và thẻ chạm được >= 48dp (đo `bounds` trong cây giao diện) | tất cả |
| UI-M10-15 | Chữ hệ thống 130% và 200%: số tiền không bị cắt | tất cả |

---

## 9. Bốn trạng thái: bảng tổng hợp

| Màn | Đang tải | Rỗng | Lỗi | Thành công |
|---|---|---|---|---|
| S1 bước 1 | tài khoản: spinner trong ô | chưa có tài khoản BANK + CTA | dòng lỗi + Thử lại; lỗi tệp | sang bước kế |
| S1 bước 2 | khung xương ô; vòng xoay trong nút | tệp không có cột | dòng lỗi dưới ô; Thử lại | sang bước 3 |
| S1 bước 3 | vòng xoay + Hủy | không có giao dịch / tệp đã nhập | khối chặn; khối lỗi mạng | sang bước 4 |
| S1 bước 4 | (không có; ngay sau ghi) | (không có) | (lỗi trả về bước 3) | màn kết quả |
| S2 | khung xương thẻ | chưa có sao kê + CTA | khối lỗi + Thử lại | tự làm mới |
| S3 danh sách | 6 thẻ khung xương | 3 loại rỗng | khối lỗi, hàng Thử lại | làm mới + Snackbar |
| S3 chi tiết | vòng xoay | tiền ra không có kết quả / 404 | khối lỗi, lỗi theo ô | thẻ "ĐÃ XỬ LÝ" |
| S4 | 6 thẻ khung xương | không có khoản + CTA | khối lỗi, hàng Thử lại | làm mới khi quay lại |
| S5 | spinner trong ô tài khoản | chưa có tài khoản BANK + CTA | dòng lỗi, khối lỗi gửi | màn kết quả khớp |

---

## 10. Chuỗi cần có (`strings.xml`, tiền tố `recon_`)

Quy ước: `recon_<màn>_<phần tử>`; màn: `common`, `plan`, `banner`, `hub` (S2), `imp` (S1 bước 1), `map` (S1 bước 2), `prev` (S1 bước 3), `res` (S1 bước 4), `todo` (S3 danh sách), `det` (S3 chi tiết), `unv` (S4), `man` (S5), `result`, `status`, `action`, `err`. Chuỗi có tham số dùng `%1$d`, `%1$s`; tiền định dạng ngoài chuỗi (`vi-VN`).

**Dùng chung**

| Khóa | Nội dung gợi ý |
|---|---|
| `recon_banner_read_only` | Gói đã hết hạn: chỉ xem được. Không thể nhập sao kê hoặc xử lý. |
| `recon_banner_offline` | Cần mạng để nhập và xử lý đối soát. |
| `recon_plan_unsupported_title` | Gói hiện tại chưa có đối soát ngân hàng |
| `recon_plan_unsupported_message` | Nâng cấp gói để nhập sao kê và đối soát tự động. |
| `recon_plan_unsupported_back` | Về màn chính |
| `recon_common_retry` | Thử lại |
| `recon_common_cancel` | Hủy |
| `recon_common_back` | Quay lại |
| `recon_common_clear_filter` | Xóa bộ lọc |
| `recon_common_period` | Thời gian |
| `recon_common_period_all` | Tất cả |
| `recon_common_period_month` | Tháng này |
| `recon_common_period_30d` | 30 ngày qua |
| `recon_common_period_custom` | Chọn khoảng ngày |
| `recon_common_period_apply` | Áp dụng |
| `recon_common_period_err_order` | Ngày kết thúc không được trước ngày bắt đầu |
| `recon_common_load_error` | Không tải được dữ liệu |
| `recon_common_load_more_error` | Không tải thêm được · Thử lại |
| `recon_common_no_permission` | Bạn không có quyền |
| `recon_common_amount_in` | Tiền vào |
| `recon_common_amount_out` | Tiền ra |
| `recon_common_account_masked` | %1$s · ******%2$s |
| `recon_common_counterparty_unknown` | Không rõ đối tác |
| `recon_common_discard_title` | Bỏ thay đổi? |
| `recon_common_discard_keep` | Tiếp tục |
| `recon_common_discard_ok` | Bỏ |
| `recon_common_open_invoice` | Mở hóa đơn |
| `recon_common_open_accounts` | Mở Tài khoản & Sổ quỹ |

**Nhãn kết quả, trạng thái, hành động**

| Khóa | Nội dung |
|---|---|
| `recon_result_matched` | ĐÃ KHỚP |
| `recon_result_manual_confirmed` | ĐÃ ĐỐI CHIẾU THỦ CÔNG |
| `recon_result_underpaid` | THIẾU TIỀN |
| `recon_result_overpaid` | THỪA TIỀN |
| `recon_result_unmatched` | CHƯA KHỚP |
| `recon_result_duplicate` | TRÙNG |
| `recon_result_debit_only` | KHÔNG ĐỐI SOÁT (TIỀN RA) |
| `recon_status_pending` | CHỜ XỬ LÝ |
| `recon_status_resolved` | ĐÃ XỬ LÝ |
| `recon_reason_expired_payment` | Khoản thanh toán đã hết hạn |
| `recon_reason_ambiguous_code` | Mã chuyển khoản không rõ ràng |
| `recon_reason_multiple_codes` | Nội dung chứa nhiều mã |
| `recon_reason_no_code` | Không tìm thấy mã chuyển khoản trong nội dung |
| `recon_action_match` | Khớp với khoản đang chờ |
| `recon_action_match_desc` | Gán giao dịch cho khoản thanh toán đang chờ |
| `recon_action_other_income` | Ghi nhận thu khác |
| `recon_action_other_income_desc` | Ghi một khoản thu khác vào sổ quỹ |
| `recon_action_refund` | Hoàn tiền cho khách |
| `recon_action_refund_desc` | Chỉ ghi nhận quyết định hoàn tiền |
| `recon_action_collect_remainder` | Thu phần còn thiếu |
| `recon_action_collect_remainder_desc` | Tạo khoản mới đúng số đã nhận |
| `recon_action_ignore` | Bỏ qua |
| `recon_action_ignore_desc` | Không liên quan đến bán hàng |

**S2 Tổng quan (`recon_hub_`)**

| Khóa | Nội dung |
|---|---|
| `recon_hub_title` | Đối soát ngân hàng |
| `recon_hub_subtitle` | Đối chiếu tiền chuyển khoản với đơn hàng |
| `recon_hub_btn_import` | Nhập sao kê |
| `recon_hub_link_manual` | Nhập tay một giao dịch |
| `recon_hub_last_import_title` | Lần nhập gần nhất |
| `recon_hub_last_import_value` | Nhập lần cuối: %1$s · %2$d ngày trước |
| `recon_hub_last_import_overdue` | QUÁ 7 NGÀY CHƯA NHẬP |
| `recon_hub_last_import_never` | CHƯA NHẬP SAO KÊ |
| `recon_hub_card_matched` | Đã khớp |
| `recon_hub_card_matched_manual` | Đối chiếu thủ công: %1$d |
| `recon_hub_card_diff` | Lệch tiền |
| `recon_hub_card_diff_detail` | Thiếu: %1$d · Thừa: %2$d |
| `recon_hub_card_unmatched` | Chưa khớp |
| `recon_hub_card_pending` | Chờ xử lý |
| `recon_hub_card_pending_amount` | Tiền chờ xử lý: %1$s |
| `recon_hub_unverified_title` | Chưa thấy tiền về |
| `recon_hub_unverified_desc` | Khoản xác nhận thủ công quá %1$d giờ nhưng chưa thấy trong sao kê |
| `recon_hub_balance_title` | Số dư |
| `recon_hub_balance_book` | Số dư sổ sách |
| `recon_hub_balance_statement` | Số dư theo sao kê |
| `recon_hub_balance_statement_at` | tại %1$s |
| `recon_hub_balance_diff` | Chênh lệch |
| `recon_hub_balance_ok` | KHỚP |
| `recon_hub_balance_off` | LỆCH |
| `recon_hub_balance_none` | Chưa có số dư theo sao kê |
| `recon_hub_diff_note` | Chỉ để tham khảo. Có thể do chưa nhập sao kê mới nhất hoặc khoản chưa ghi sổ. |
| `recon_hub_untouched_note` | Nhập sao kê không thay đổi số dư sổ sách. |
| `recon_hub_adjust_link` | Điều chỉnh quỹ trong Tài khoản & Sổ quỹ |
| `recon_hub_empty_title` | Chưa có sao kê nào |
| `recon_hub_empty_message` | Nhập sao kê Excel hoặc CSV từ ứng dụng ngân hàng để đối chiếu tiền chuyển khoản với đơn hàng. |
| `recon_hub_filter_empty` | Không có dữ liệu trong kỳ này |
| `recon_hub_load_error` | Không tải được tổng quan |

**S1 bước 1 (`recon_imp_`), bước 2 (`recon_map_`)**

| Khóa | Nội dung |
|---|---|
| `recon_imp_title` | Nhập sao kê |
| `recon_imp_step_pick` | Bước %1$d/%2$d · Chọn tệp |
| `recon_imp_step_map` | Bước %1$d/%2$d · Xác nhận cột |
| `recon_imp_step_preview` | Bước %1$d/%2$d · Xem trước |
| `recon_imp_intro` | Chọn tài khoản ngân hàng và tệp sao kê .xlsx hoặc .csv (tối đa 5 MB, 5.000 dòng). Chưa ghi gì cho đến khi bạn xác nhận. |
| `recon_imp_account_label` | Tài khoản ngân hàng |
| `recon_imp_account_placeholder` | Chọn tài khoản |
| `recon_imp_account_sheet_title` | Chọn tài khoản ngân hàng |
| `recon_imp_no_bank_account` | Chưa có tài khoản ngân hàng. Tạo tài khoản loại Ngân hàng rồi quay lại. |
| `recon_imp_pick_file` | Chọn tệp sao kê |
| `recon_imp_change_file` | Đổi tệp |
| `recon_imp_remove_file` | Bỏ tệp |
| `recon_imp_file_meta` | %1$s · %2$s |
| `recon_imp_manual_link` | Không có tệp? Nhập tay một giao dịch |
| `recon_imp_btn_preview` | Xem trước |
| `recon_imp_reading` | Đang đọc tệp… |
| `recon_imp_multi_file` | Chỉ nhập một tệp mỗi lần, đã chọn tệp đầu tiên |
| `recon_imp_replace_title` | Thay tệp đang nhập? |
| `recon_imp_replace_keep` | Giữ tệp cũ |
| `recon_imp_replace_ok` | Thay tệp |
| `recon_imp_hint_account` | Chọn tài khoản |
| `recon_imp_hint_file` | Chọn tệp |
| `recon_imp_hint_offline` | Cần mạng |
| `recon_imp_hint_expired` | Gói đã hết hạn |
| `recon_imp_err_type` | Chỉ nhận tệp .xlsx hoặc .csv |
| `recon_imp_err_size` | Tệp lớn hơn 5 MB |
| `recon_imp_err_empty` | Tệp rỗng |
| `recon_imp_err_unreadable` | Không đọc được tệp. Hãy lưu tệp về máy rồi chọn lại |
| `recon_imp_err_file_lost` | Tệp không còn trên máy, hãy chọn lại |
| `recon_imp_err_invalid` | Không đọc được nội dung tệp |
| `recon_imp_err_too_large` | Tệp quá 5 MB hoặc quá 5.000 dòng |
| `recon_imp_err_account_not_bank` | Tài khoản này không phải tài khoản ngân hàng |
| `recon_map_title` | Chọn cột sao kê |
| `recon_map_confirm_title` | Xác nhận định dạng sao kê |
| `recon_map_detected` | Đã nhận diện: %1$s |
| `recon_map_confirm_ok` | Đúng, tiếp tục |
| `recon_map_manual` | Chọn cột thủ công |
| `recon_map_intro` | Không nhận ra ngân hàng của tệp. Hãy chọn cột chứa ngày, số tiền và nội dung. Ứng dụng sẽ nhớ cho tài khoản này. |
| `recon_map_field_date` | Ngày giao dịch |
| `recon_map_field_date_format` | Định dạng ngày giờ |
| `recon_map_date_hint` | Ngày trước, tháng sau |
| `recon_map_field_amount_mode` | Cách ghi số tiền |
| `recon_map_mode_two_cols` | Hai cột Có/Nợ |
| `recon_map_mode_signed` | Một cột có dấu (âm là tiền ra) |
| `recon_map_mode_direction` | Một cột kèm cột Thu/Chi |
| `recon_map_field_credit` | Cột tiền vào (Có) |
| `recon_map_field_debit` | Cột tiền ra (Nợ) |
| `recon_map_field_amount` | Cột số tiền |
| `recon_map_field_direction` | Cột Thu/Chi |
| `recon_map_field_description` | Nội dung |
| `recon_map_field_balance` | Số dư sau giao dịch (không bắt buộc) |
| `recon_map_balance_hint` | Có cột số dư thì hệ thống kiểm được tệp có thiếu dòng hay không |
| `recon_map_field_source_id` | Mã giao dịch (không bắt buộc) |
| `recon_map_source_id_hint` | Dùng để chống nhập trùng |
| `recon_map_field_cp_name` | Tên đối tác (không bắt buộc) |
| `recon_map_field_cp_account` | Tài khoản đối tác (không bắt buộc; chỉ lưu 4 số cuối) |
| `recon_map_field_thousand` | Dấu ngăn nghìn |
| `recon_map_thousand_comma` | Dấu phẩy (1,000) |
| `recon_map_thousand_dot` | Dấu chấm (1.000) |
| `recon_map_none_option` | Không có |
| `recon_map_save_switch` | Lưu cách chọn này cho tài khoản %1$s |
| `recon_map_btn_next` | Tiếp tục |
| `recon_map_sheet_title` | Chọn cột trong tệp |
| `recon_map_err_duplicate_column` | Cột này đã dùng cho mục khác |
| `recon_map_err_required` | Chọn cột cho mục này |
| `recon_map_empty_columns` | Không tìm thấy hàng tiêu đề trong tệp. |
| `recon_map_pick_other_file` | Chọn tệp khác |

**S1 bước 3 (`recon_prev_`), bước 4 (`recon_res_`)**

| Khóa | Nội dung |
|---|---|
| `recon_prev_title` | Xem trước sao kê |
| `recon_prev_subtitle` | Chưa ghi gì. Kiểm tra rồi mới bấm Ghi |
| `recon_prev_target_label` | Sẽ ghi vào tài khoản |
| `recon_prev_file_line` | Tệp: %1$s · %2$s |
| `recon_prev_range` | Kỳ sao kê: %1$s → %2$s |
| `recon_prev_edit_account` | Sửa |
| `recon_prev_stat_total` | Tổng số dòng |
| `recon_prev_stat_credit` | Tiền vào |
| `recon_prev_stat_debit` | Tiền ra |
| `recon_prev_stat_new` | Dòng mới sẽ ghi |
| `recon_prev_stat_duplicate` | Dòng đã có (bỏ qua) |
| `recon_prev_stat_invalid` | Dòng lỗi (bỏ qua) |
| `recon_prev_balance_passed` | SỐ DƯ KHỚP |
| `recon_prev_balance_range` | Số dư đầu kỳ %1$s · Số dư cuối theo sao kê %2$s |
| `recon_prev_balance_skipped_label` | KHÔNG KIỂM ĐƯỢC SỐ DƯ |
| `recon_prev_balance_skipped` | Tệp không có cột số dư nên chưa kiểm được tệp có bị thiếu dòng hay không. Hãy kiểm tra kỹ trước khi ghi. |
| `recon_prev_balance_skipped_check` | Tôi đã kiểm tra tệp |
| `recon_prev_expected_title` | Kết quả dự kiến |
| `recon_prev_expected_note` | Chưa ghi. Chỉ tính tiền vào; tiền ra chỉ được lưu. |
| `recon_prev_expected_need_action` | Các dòng này sẽ cần bạn xử lý sau khi ghi |
| `recon_prev_invalid_title` | %1$d dòng lỗi sẽ bị bỏ qua |
| `recon_prev_invalid_row` | Dòng %1$d · %2$s |
| `recon_prev_invalid_all` | Xem tất cả (%1$d) |
| `recon_prev_invalid_check` | Tôi hiểu %1$d dòng lỗi này sẽ không được ghi |
| `recon_prev_all_duplicate` | Tệp này đã được nhập trước đó. Không có dòng mới nào, số dư sổ sách không đổi. |
| `recon_prev_empty` | Không tìm thấy giao dịch nào trong tệp. |
| `recon_prev_balance_untouched` | Ghi sao kê không làm thay đổi số dư sổ sách. |
| `recon_prev_btn_commit` | Ghi và đối soát |
| `recon_prev_hint_*` (`skipped_check`, `invalid_check`, `no_new_rows`, `blocked`, `offline`, `expired`) | Lý do nút mờ, một dòng mỗi khóa |
| `recon_prev_confirm_title` | Ghi sao kê vào hệ thống? |
| `recon_prev_confirm_account` | Tài khoản: %1$s |
| `recon_prev_confirm_rows` | Ghi %1$d dòng mới · bỏ qua %2$d đã có và %3$d lỗi |
| `recon_prev_confirm_credit_rows` | %1$d dòng tiền vào sẽ được tự đối soát |
| `recon_prev_confirm_warning` | Sau khi ghi, các khoản chuyển khoản khớp mã sẽ được xác nhận tự động và hóa đơn có thể chuyển sang Hoàn tất. Không thể hoàn tác. |
| `recon_prev_confirm_back` | Quay lại |
| `recon_prev_confirm_ok` | Ghi và đối soát |
| `recon_prev_committing` | Đang ghi… |
| `recon_prev_err_account_mismatch` | Tệp này không phải của tài khoản %1$s đã chọn. Chọn đúng tài khoản rồi nhập lại. |
| `recon_prev_err_balance_mismatch` | Số dư trong tệp không khớp. Tệp có thể bị thiếu hoặc bị sửa dòng. Dòng đầu tiên lệch: dòng %1$d. |
| `recon_prev_err_change_account` | Đổi tài khoản |
| `recon_prev_net_error` | Mất kết nối khi ghi. Chưa rõ sao kê đã được ghi chưa. Bấm Thử lại, hệ thống sẽ không ghi trùng. |
| `recon_err_import_in_progress` | Đang có lần nhập khác cho tài khoản này. Thử lại sau ít phút. |
| `recon_err_duplicate_request` | Yêu cầu bị trùng, đã tải lại bản xem trước |
| `recon_err_generic` | Có lỗi xảy ra. Thử lại |
| `recon_res_title` | Đã ghi sao kê |
| `recon_res_summary` | Đã ghi %1$d dòng mới · bỏ qua %2$d đã có · %3$d lỗi |
| `recon_res_btn_todo` | Xem việc cần xử lý (%1$d) |
| `recon_res_btn_hub` | Về tổng quan |
| `recon_res_untouched` | Số dư sổ sách không đổi |
| `recon_res_snackbar` | Đã nhập sao kê |

**S3 (`recon_todo_`, `recon_det_`)**

| Khóa | Nội dung |
|---|---|
| `recon_todo_title` | Cần xử lý |
| `recon_todo_subtitle` | %1$d giao dịch |
| `recon_todo_filter_all` | Tất cả |
| `recon_todo_filter_unmatched` | Chưa khớp |
| `recon_todo_filter_underpaid` | Thiếu tiền |
| `recon_todo_filter_overpaid` | Thừa tiền |
| `recon_todo_seg_pending` | Chưa xử lý |
| `recon_todo_seg_resolved` | Đã xử lý |
| `recon_todo_expected_actual` | Cần thu %1$s · Nhận %2$s · %3$s %4$s |
| `recon_todo_footer_count` | Đã hiển thị %1$d/%2$d giao dịch |
| `recon_todo_empty_title` | Không có giao dịch nào cần xử lý |
| `recon_todo_empty_message` | Tiền vào đã khớp hết với đơn hàng. Nhập sao kê mới để tiếp tục đối soát. |
| `recon_todo_empty_filter` | Không có giao dịch phù hợp bộ lọc |
| `recon_todo_empty_resolved` | Chưa có giao dịch nào được xử lý |
| `recon_todo_resolved_ok` | Đã xử lý giao dịch |
| `recon_det_title` | Chi tiết giao dịch |
| `recon_det_time` | Thời điểm giao dịch |
| `recon_det_account` | Tài khoản |
| `recon_det_counterparty` | Đối tác |
| `recon_det_cp_account` | Tài khoản đối tác |
| `recon_det_description` | Nội dung |
| `recon_det_source` | Nguồn |
| `recon_det_source_import` | Nhập từ tệp |
| `recon_det_source_manual` | Nhập tay |
| `recon_det_imported_at` | Nhập lúc |
| `recon_det_reconciled_at` | Khớp lúc |
| `recon_det_processed_at` | Xử lý lúc |
| `recon_det_processed_by` | Người xử lý |
| `recon_det_expected` | Cần thu |
| `recon_det_actual` | Đã nhận |
| `recon_det_difference` | Chênh lệch |
| `recon_det_related_payment` | Khoản thanh toán liên quan |
| `recon_det_transfer_code` | Mã chuyển khoản |
| `recon_det_suggest_title` | Gợi ý khoản đang chờ |
| `recon_det_suggest_empty` | Không có khoản nào đang chờ gần giống giao dịch này. |
| `recon_det_suggest_same_amount` | CÙNG SỐ TIỀN |
| `recon_det_suggest_near_amount` | LỆCH %1$s%% |
| `recon_det_suggest_created` | Tạo %1$s |
| `recon_det_action_title` | Cách xử lý |
| `recon_det_refund_info` | Chỉ ghi nhận quyết định hoàn tiền. Ứng dụng không chuyển tiền và không ghi sổ quỹ. Hãy chuyển trả khách qua ngân hàng; lần chuyển sẽ hiện trong sao kê sau dưới dạng tiền ra. |
| `recon_det_collect_info` | Hủy khoản chờ cũ, tạo khoản mới đúng số đã nhận (%1$s). Phần còn thiếu (%2$s) chờ thu bằng cách khác. |
| `recon_det_collect_unavailable` | Hóa đơn không còn chờ thanh toán nên không thể thu phần còn thiếu qua đối soát. |
| `recon_det_ignore_info` | Không liên quan đến bán hàng. Không thay đổi sổ sách. |
| `recon_det_amount_mismatch` | Số tiền chuyển (%1$s) khác số cần thu (%2$s) |
| `recon_det_category_label` | Danh mục thu khác |
| `recon_det_category_empty` | Chưa có danh mục thu khác |
| `recon_det_category_create` | Tạo danh mục |
| `recon_det_note_label` | Lý do |
| `recon_det_note_hint` | Ví dụ: Khách chuyển nhầm, đã hẹn hoàn lại |
| `recon_det_note_counter` | %1$d/500 |
| `recon_det_err_note_short` | Lý do tối thiểu 5 ký tự |
| `recon_det_err_pick_suggestion` | Chọn một khoản để khớp |
| `recon_det_hint_action` | Chọn cách xử lý |
| `recon_det_hint_suggestion` | Chọn một gợi ý |
| `recon_det_hint_category` | Chọn danh mục |
| `recon_det_hint_note` | Nhập lý do (tối thiểu 5 ký tự) |
| `recon_det_btn_resolve` | Xử lý giao dịch |
| `recon_det_confirm_title` | Xác nhận xử lý? |
| `recon_det_confirm_once` | Không thể xử lý lại sau khi xác nhận. |
| `recon_det_confirm_match` | Khoản thanh toán sẽ được xác nhận và hóa đơn có thể chuyển sang Hoàn tất. |
| `recon_det_confirm_income` | Sẽ ghi một khoản thu khác vào sổ quỹ. |
| `recon_det_confirm_collect` | Khoản chờ cũ sẽ bị hủy và tạo khoản mới đúng số đã nhận. |
| `recon_det_confirm_no_book` | Không thay đổi sổ sách. |
| `recon_det_confirm_back` | Quay lại |
| `recon_det_confirm_ok` | Xác nhận xử lý |
| `recon_det_resolved_title` | Đã xử lý |
| `recon_det_resolved_ok` | Đã xử lý giao dịch |
| `recon_det_back_to_list` | Về danh sách |
| `recon_det_debit_note` | Tiền ra chỉ được lưu, không đối soát |
| `recon_det_not_found` | Không tìm thấy giao dịch |
| `recon_det_net_error` | Mất kết nối. Chưa rõ giao dịch đã được xử lý chưa. |
| `recon_det_recheck` | Kiểm tra lại |
| `recon_err_already_resolved` | Giao dịch này đã được xử lý trước đó |
| `recon_err_not_allowed` | Không thể xử lý theo cách này |
| `recon_err_payment_not_pending` | Khoản này không còn chờ thanh toán |

**S4 (`recon_unv_`) và S5 (`recon_man_`)**

| Khóa | Nội dung |
|---|---|
| `recon_unv_title` | Chưa thấy tiền về |
| `recon_unv_subtitle` | %1$d khoản |
| `recon_unv_intro` | Những khoản này nhân viên đã xác nhận là nhận được chuyển khoản, nhưng chưa thấy trong sao kê đã nhập sau %1$d giờ. Hãy nhập sao kê mới nhất rồi kiểm tra lại. Ứng dụng không tự hoàn lại khoản nào. |
| `recon_unv_last_import` | Sao kê nhập gần nhất: %1$s |
| `recon_unv_btn_import` | Nhập sao kê |
| `recon_unv_transfer_code` | Mã chuyển khoản: %1$s |
| `recon_unv_confirmed_at` | Xác nhận thủ công lúc %1$s |
| `recon_unv_confirmed_by` | Bởi %1$s |
| `recon_unv_overdue_hours` | QUÁ HẠN %1$d GIỜ |
| `recon_unv_overdue_days` | QUÁ HẠN %1$d NGÀY |
| `recon_unv_empty_title` | Không có khoản nào cần rà soát |
| `recon_unv_empty_message` | Mọi khoản xác nhận thủ công đã có tiền về hoặc chưa đến hạn kiểm tra. |
| `recon_man_title` | Nhập tay giao dịch |
| `recon_man_intro` | Dùng khi không có tệp sao kê. Giao dịch sẽ được đối chiếu với đơn hàng ngay sau khi lưu. |
| `recon_man_type_credit` | Tiền vào |
| `recon_man_type_debit` | Tiền ra |
| `recon_man_debit_note` | Tiền ra chỉ được lưu, không đối soát. |
| `recon_man_amount_label` | Số tiền |
| `recon_man_account_label` | Tài khoản ngân hàng |
| `recon_man_no_account` | Chưa có tài khoản ngân hàng đang hoạt động |
| `recon_man_time_label` | Thời điểm giao dịch |
| `recon_man_time_now` | Bây giờ |
| `recon_man_time_reset` | Đặt lại Bây giờ |
| `recon_man_time_err_future` | Thời điểm không được ở tương lai |
| `recon_man_desc_label` | Nội dung chuyển khoản |
| `recon_man_desc_hint` | Nội dung như trong tin nhắn ngân hàng |
| `recon_man_srcid_label` | Mã giao dịch ngân hàng (không bắt buộc) |
| `recon_man_srcid_helper` | Nhập nếu có để tránh bị ghi trùng khi sau này nhập sao kê. Để trống thì hệ thống tự tạo. |
| `recon_man_btn_save` | Lưu giao dịch |
| `recon_man_hint_amount` | Nhập số tiền |
| `recon_man_hint_account` | Chọn tài khoản |
| `recon_man_hint_desc` | Nhập nội dung |
| `recon_man_confirm_title` | Lưu giao dịch ngân hàng? |
| `recon_man_confirm_note_credit` | Giao dịch sẽ tự đối chiếu với đơn đang chờ; khoản khớp sẽ được xác nhận ngay. |
| `recon_man_confirm_note_debit` | Chỉ lưu lại, không đối soát. |
| `recon_man_confirm_back` | Quay lại sửa |
| `recon_man_confirm_ok` | Lưu giao dịch |
| `recon_man_done_title` | Đã lưu giao dịch |
| `recon_man_done_resolve` | Xử lý ngay |
| `recon_man_done_again` | Nhập tiếp |
| `recon_man_done_hub` | Về tổng quan |
| `recon_man_err_amount_max` | Số tiền quá lớn |
| `recon_man_err_account_not_bank` | Tài khoản này không phải tài khoản ngân hàng |
| `recon_man_err_srcid_exists` | Mã này đã có trong hệ thống |
| `recon_man_net_error` | Mất kết nối khi lưu. Chưa rõ giao dịch đã được lưu chưa. |
| `recon_man_checking` | Đang kiểm tra giao dịch… |

Ghi chú chuỗi: `recon_screen_title`, `recon_badge_matched`, `recon_badge_discrepancy`, `recon_badge_unreconciled`, `recon_btn_resolve`, `recon_dialog_resolve_title` là chuỗi cũ của màn đối soát theo tổng tiền đơn (không còn dùng); Dev xóa khi thay màn. `nav_reconciliation` (tên tab "Đối soát") giữ nguyên.

---

## 11. Ánh xạ tổng hợp UI-xx và AC

### 11.1. UI-xx của `AGENT_FRONTEND.md` mục 11.2

| UI | Nội dung | Nơi áp dụng trong spec này |
|---|---|---|
| UI-01 | Mất mạng: biểu ngữ, nút chốt mờ | mục 1.3; S1 3.9; S3 5.6; S5 7.4 |
| UI-02 | Mạng rớt sau chốt, thử lại cùng id | S1 3.8 (cùng `import_batch_id`); S5 7.5 (cùng `id`); S3 5.4 (kiểm bằng GET) |
| UI-06 | STAFF không thấy đối soát | mục 1.2 |
| UI-07 | MANAGER không thấy báo cáo/thuế/AI nếu không có cờ; (đối soát cũng ẩn) | mục 1.2 |
| UI-09 | Thuê bao `EXPIRED`: biểu ngữ, nút tạo/sửa/xác nhận mờ, vẫn xem | mục 1.3 và mọi màn |
| UI-10 | Token hết hạn: về đăng nhập, xóa bản sao tệp | 3.5, 3.8 |
| UI-11 | `mustChangePassword` | 3.4, 3.8 |
| UI-12 | Nền quá 5 phút: khóa sinh trắc/PIN | 3.4 (tệp chia sẻ qua màn khóa); giữ bản sao có hạn |
| UI-14 | Nhập sao kê: xem trước, chưa ghi đến khi xác nhận | S1 3.6 |
| UI-15 | Nhập lại cùng tệp: toàn bộ đã có, số dư không đổi | S1 3.6 mục 9; 3.7 |
| UI-16 | Màn đối soát: nhãn chữ kèm màu, số dư hai bên, không nút đồng bộ | 2.3; S2 4.1 mục 8; S3 |
| UI-18 | Xoay màn hình giữ dữ liệu | 2.7 |
| UI-13, 17, 19..22 | Không liên quan M10 | — |

### 11.2. AC-M10 (mục 12 spec) có thành phần giao diện tương ứng

| AC | Giao diện kiểm |
|---|---|
| 1 | S3: khoản khớp ghi hiển thị ĐÃ KHỚP; S1 bước 3/4: `matched` |
| 2 | S3: THIẾU TIỀN, THỪA TIỀN, ba dòng cần thu, nhận, chênh lệch |
| 3 | S1 bước 3/4: ĐÃ ĐỐI CHIẾU THỦ CÔNG; S2 số dư sổ sách không đổi |
| 4 | S3: `EXPIRED_PAYMENT`, không có `MATCH_TO_PAYMENT` |
| 5 | S3: kết quả theo khoản có mã trong nội dung (UI chỉ hiển thị kết quả máy chủ trả) |
| 6 | S1 bước 3: thẻ "đã nhập trước đó", số dòng trùng |
| 7 | S1 bước 3: xem trước không ghi; hộp xác nhận hai bước |
| 8 | S1 bước 3: danh sách dòng lỗi |
| 9 | S2: số dư sổ sách, số dư sao kê, chênh lệch |
| 10 | Mục 1.2: ẩn theo quyền; mục 2.5: gói BASIC |
| 11 | S1 3.8: lỗi ghi không để lại trạng thái nửa chừng |
| 12 | S3 chi tiết: lý do bắt buộc, một lần xử lý, hộp xác nhận |
| 13, 20 | S1 bước 3: `balance_check`; khối chặn lệch số dư |
| 14 | S1 bước 3: khối chặn sai tài khoản |
| 15 | S1 3.8: `IMPORT_IN_PROGRESS` |
| 16 | S1 bước 2: xác nhận profile, chọn cột |
| 17 | 2.4: che số tài khoản đối tác, không hiển thị nội dung thô trong xem trước |
| 18 | S1 3.5: kiểm kích thước trước; thông báo lỗi |
| 19 | Cách ly cửa hàng là việc máy chủ (UI nhận 404 `NOT_FOUND`) |
| 21 | S3: mọi dòng tiền vào không có mã vào CHƯA KHỚP, có gợi ý, không tự xác nhận |

---

## 12. Câu hỏi mở về giao diện

| Mã | Câu hỏi | Đề xuất của UI | Cần ai |
|---|---|---|---|
| UI-Q1 | `UNMATCHED` dùng màu gì? UIRule: đỏ cho lỗi và xóa; spec chỉ nói "đỏ hoặc trung tính" | Trung tính đậm kèm nhãn chữ "CHƯA KHỚP" (đỏ dành cho lỗi hệ thống và hủy) | Chủ dự án |
| UI-Q2 | `MATCH_TO_PAYMENT`: nếu khoản đúng không nằm trong 5 gợi ý, ADMIN làm sao? (G-6) | Chỉ cho chọn trong gợi ý ở V1; nếu cần, thêm API tìm khoản chờ theo mã hóa đơn hoặc mã chuyển khoản | BA, Architect |
| UI-Q3 | Mặc định kỳ ở S2: "Tất cả" hay "Tháng này"? | "Tất cả" để không giấu việc cũ chưa xử lý | Chủ dự án |
| UI-Q4 | Thẻ "Đã khớp" ở S2 có chạm được không (danh sách đã khớp nằm ngoài M10-S3 theo spec)? | Không chạm (chỉ thông tin) | Chủ dự án |
| UI-Q5 | Lối đi "Điều chỉnh quỹ" từ thẻ số dư lệch có thêm không? | Có, liên kết chữ mở màn tài khoản M1 (không phải nút đồng bộ) | Chủ dự án |
| UI-Q6 | `invalid_rows` không rỗng có chặn ghi không, và ngưỡng nào? (G-3) | Không chặn nếu máy chủ trả 200; bắt tích xác nhận | BA |
| UI-Q7 | Màn chọn cột nhận danh sách cột từ đâu? (G-1) | Máy chủ trả `details.columns` (chỉ tên cột) trong `IMPORT_MAPPING_REQUIRED` | Architect |
| UI-Q8 | Có đặt `FLAG_SECURE` (chặn chụp màn hình, ẩn khỏi màn hình đa nhiệm) cho S1 bước 3 và S3 chi tiết không? | Có, vì có tên đối tác và nội dung chuyển khoản; ảnh hưởng thao tác chụp lại cho kế toán | Chủ dự án |
| UI-Q9 | Thuê bao chỉ đọc: "Xem trước" (dry-run, không ghi) có được dùng không? | Mờ để nhất quán "mọi nút nhập bị vô hiệu"; nếu muốn cho xem thử thì chỉ mờ "Ghi và đối soát" | BA, chủ dự án |
| UI-Q10 | Khi nhập tay thành công, có cần "Mã giao dịch" bắt buộc để chống ghi trùng với sao kê sau? | Để tùy chọn, có nhắc; máy chủ sinh `MANUAL-<uuid>` | BA |
| UI-Q11 | Người nhận "tên đối tác" trong danh sách S3 có che bớt (ví dụ chỉ tên cuối) khi dùng ở quầy đông? | Hiển thị đầy đủ (đã chốt Q-M10-06b); chủ dự án xác nhận nếu muốn che | Chủ dự án |
| UI-Q12 | Mốc "quá hạn" ở S4: giờ lấy từ `manualVerifyGraceHours`, UI có biết giá trị này không? (G-5) | Máy chủ trả `grace_hours` cùng danh sách | Architect |
| UI-Q13 | Dòng số dư bên trong thẻ lần nhập gần nhất có tách theo từng tài khoản BANK hay chỉ có một tài khoản chính? | Tách theo tài khoản (cửa hàng có thể có nhiều tài khoản BANK) | BA |
| UI-Q14 | Tên hóa đơn và người xác nhận thủ công ở S4 có trong API không? (G-5) | Hiện nếu có; không có thì chỉ mã hóa đơn và thời điểm | Architect |

---

## 13. Đề xuất, chưa duyệt

1. **Màn "Giao dịch ngân hàng"** (UC-M10-04, `GET /bank-transactions` có lọc trạng thái, loại, kỳ, lần nhập, từ khóa): xem lại dòng tiền vào và tiền ra đã nhập, kể cả giao dịch đã khớp, để kế toán tra cứu. Spec có API nhưng không có màn.
2. **Nút "Khớp lại"** (UC-M10-05, `POST /reconciliation/rematch`) ở S3 danh sách: sau khi một hóa đơn mới được tạo (khách chuyển trước, lập đơn sau), chạy lại khớp cho giao dịch `NEW`/`UNMATCHED`. Spec có API nhưng không có màn.
3. **Lối tắt "Nhập sao kê" trong menu Thêm** cho ADMIN (ngoài tab Đối soát), phòng khi chủ cửa hàng không để ý tab.
4. **Nhắc nhập sao kê** bằng thông báo hệ thống khi quá 7 ngày (hiện chỉ có cảnh báo trong màn).
5. **Chia sẻ báo cáo kết quả nhập** (ảnh tóm tắt cho kế toán): không làm vì có dữ liệu cá nhân.
6. **Đánh dấu "đã rà soát"** cho khoản ở S4 (kèm lý do): hiện chỉ xem. Cần quy tắc nghiệp vụ mới.
7. **Hiển thị chuyển khoản nội bộ** (Q-M10-08): nhãn gợi ý "Có thể là chuyển khoản giữa tài khoản của cửa hàng" khi đối tác trùng với tài khoản BANK khác của cửa hàng; hiện ADMIN tự chọn `IGNORE`.
8. **Chọn nhiều giao dịch để `IGNORE` hàng loạt** (khi sao kê có nhiều khoản không liên quan bán hàng như phí, lãi): giảm số lần chạm; cần API hàng loạt.
9. **Xem trước theo dòng** (bảng 20 dòng đầu): hữu ích cho người dùng nhưng chứa dữ liệu cá nhân, mâu thuẫn spec 7.3; không làm trừ khi chủ dự án chấp nhận.
10. **Mẫu tệp tải sẵn** cho `GENERIC` (tệp mẫu để người dùng xem định dạng).

---

## 14. Phụ thuộc cho Dev (tóm tắt)

- `AndroidManifest.xml`: bộ lọc `ACTION_SEND` và `ACTION_VIEW` (mục 3.4).
- `ScreenDestination`: 8 route mới (mục 1.4); `AppNavGraph` gắn các route M10 (và đảm bảo tab Đối soát mở S2 thay cho hàm rỗng).
- `PermissionChecker`: `canUseReconciliation`; cờ phiên `isReadOnly`, `isEntitlementMissing` (M10).
- `PillChip`: vùng chạm >= 48dp.
- Bộ chọn ngày/giờ có giới hạn (dùng chung với M9).
- Lớp lưu bản sao tạm của tệp (xóa theo mục 3.5).
- Hợp đồng API cho `GET /reconciliation*` và `details` của lỗi (G-1, G-2, G-5).

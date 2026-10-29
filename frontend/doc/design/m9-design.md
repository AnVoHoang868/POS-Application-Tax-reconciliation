# M9 — Thu chi và sổ quỹ nội bộ: Thiết kế giao diện (điện thoại Android, Material 3, Compose)

- Phiên bản: 1.0 (UI/UX, 2026-10-28). Chưa có mã M9 phía ứng dụng. Spec này mô tả, không có mã Compose; Dev-frontend triển khai.
- Đầu vào: `frontend/doc/specs/m9-spec.md` (BA), `PROJECT_MODULES_ROADMAP.md` 4.6, 6.9, `AGENT_FRONTEND.md` (mục 2, 4, 6, 9, 11.2), `UIRule.md`, `UISkill.md`, `languageskill.md`, các màn đã có (`supplier_debts`, `returns`, `account`, `more`, `navigation`, `ui/common`), báo cáo QA `REPORT-M7-RETEST2-20261028.md` và `REPORT-M8-RERUN-20261028.md`.
- Đã đối chiếu `m9-spec.md` v1.1 (DC-5..DC-18): khớp D-5 (DC-5), D-7 (DC-15), D-9 (DC-10), CTA rỗng (DC-9); đã sửa helper cờ thuế theo DC-8 (không sửa ngược phiếu cũ). C-2 coi như đã chốt (BA đã cập nhật). Yêu cầu viết ADR (Q-24, 06, 11, 13, 20) gửi nhầm tới UI/UX; thuộc Architect, không làm ở đây.
- Căn tên trường API và mã lỗi theo `frontend/doc/adr/adr-m9-0001-thu-chi-so-quy.md` (ADR-M9-0001): `/auth/me` trả `can_view_balances` và `subscription.read_only`; danh sách tài khoản `GET /cashbook/account-options` (`include_inactive`); `reason` 1..500; kỳ báo cáo tối đa 366 ngày (`400 REPORT_RANGE_TOO_LARGE`, `details.max_days`); `EXPENSE_AMOUNT_INVALID` kèm `details.min_amount/max_amount`; `EXPENSE_TIME_OUT_OF_RANGE` kèm `details.earliest/latest`; API phiếu không trả số dư cho ai.
- **Các điểm C-1, C-3, C-5, C-6, C-7, C-8, C-11, C-12, C-14 đã được chủ dự án chốt 2026-10-28** (mục 0.1). Còn mở: C-9, C-10 (phần mặc định), C-13 (mục 14).
- Quy ước nhãn: **[ĐÃ CHỐT]** = quyết định chủ dự án (phiên giao việc này, thắng nhãn `[CHỜ Q-xx]` của BA). **[CHỜ Q-xx]** = phụ thuộc câu hỏi mở của BA. **[PHỤ THUỘC]** = cần Architect/Dev bổ sung trước khi làm màn. **[ĐỀ XUẤT]** = UI đề xuất, chủ dự án xác nhận.
- Phạm vi: 6 màn (M9-S1 đến M9-S6) và các bảng chọn/hộp thoại đi kèm. **Không có** xuất báo cáo, nút ghi nợ, nút đồng bộ số dư ở bất kỳ màn nào của M9.

---

## 0. Quyết định đã chốt và chỗ lệch so với spec BA (BA cần cập nhật)

| # | Quyết định chủ dự án (thắng spec BA) | Ảnh hưởng giao diện | Chỗ spec BA lệch, cần BA sửa |
|---|---|---|---|
| D-1 | Hủy phiếu chỉ ADMIN (`account.manage`); có hộp xác nhận; lý do bắt buộc | Nút "Hủy phiếu" chỉ dựng cho người có `account.manage`; hộp hủy có ô lý do | khớp BR-M9-23, 24 |
| D-2 | Lập phiếu lùi tối đa 30 ngày, không tương lai; dùng Date Picker có giới hạn | S2 chọn thời điểm bằng Date Picker giới hạn; không cho gõ tay | khớp BR-M9-15 (cách đếm 30 ngày: Q-02) |
| D-3 | Hủy phiếu thu khi quỹ thiếu: lỗi "không đủ số dư", **không kèm số dư** | Lỗi hiện trong hộp hủy, không có con số | khớp BR-M9-14, 27 |
| D-4 | MANAGER xem báo cáo sổ quỹ mọi tài khoản, chỉ xem | S6 mở cho MANAGER, không có nút ghi nào | khớp BR-M9-34 |
| D-5 | **STAFF được cấp `cashbook.write`: chỉ lập và xem phiếu; chọn tài khoản không thấy số dư; KHÔNG thấy báo cáo sổ quỹ** | Mục "Báo cáo sổ quỹ" ẩn với STAFF dù có cờ; S6 chặn nếu vào bằng đường khác | **BA đang viết "STAFF xem báo cáo nhưng ẩn số dư"**: sửa BR-M9-04, BR-M9-34, ma trận 3.2 dòng "Xem báo cáo", UC-M9-05 A3, AC-M9-57, 89, 95; máy chủ phải trả `403 PERMISSION_DENIED` cho STAFF ở `GET /cashbook/report` (không chỉ ẩn trường). Xem câu hỏi mở C-2 |
| D-6 | Không seed danh mục; trạng thái rỗng phải có CTA "Tạo danh mục" | Rỗng ở form (chọn danh mục) và ở S5 đều có CTA | khớp BR-M9-09 |
| D-7 | **Mã phiếu: `PC` (chi) và `PT` (thu khác)** | Giao diện hiện đúng mã máy chủ trả; không giả định tiền tố | **BA đang viết dùng chung `PC` (Q-17)**: sửa BR-M9-16, AC-M9-16 và AC-M9-46 (regex `^PC\d{6}$` chỉ cho phiếu chi) |
| D-8 | Xuất báo cáo KHÔNG nằm trong M9 | Không có nút/menu xuất ở S1..S6 | UC-M9-06 coi như bỏ khỏi M9 |
| D-9 | Hủy trên tài khoản đã đóng bị chặn với lỗi rõ | Lỗi `ACCOUNT_CLOSED` hiện trong hộp hủy, nút xác nhận mờ | khớp BR-M9-28 (Q-09 đã chốt hướng chặn `CLOSED`) |

### 0.1. Quyết định bổ sung của chủ dự án, ĐÃ CHỐT 2026-10-28

| Mã | Quyết định | Nơi áp dụng trong spec |
|---|---|---|
| C-1 | Không thêm tab thanh dưới cho MANAGER hay ADMIN; đường vào qua nhóm "Thu chi & Sổ quỹ" trong menu Thêm | mục 1.2, 1.3, 11 |
| C-3 | Ẩn hàng "Tài khoản & Sổ quỹ" (M1) và mọi số dư với người không có `can_view_balances` (= `account.manage`, hoặc MANAGER có `cashbook.write`). Sửa M1 nằm trong F2 của Dev | mục 1.1, 1.3, 12 |
| C-5 | Danh sách phiếu có thẻ tổng; `GET /expenses` trả `summary` (tổng chi, tổng thu, số phiếu theo cùng bộ lọc, không tính `VOIDED`); chưa có `summary` thì ẩn thẻ | mục 3.1, 12 |
| C-6 | Bộ lọc mặc định của danh sách: "Tháng này" | mục 3.4 |
| C-7 | Số tiền chi màu trung tính (đỏ dành cho lỗi, xóa, hủy) | mục 2.6 |
| C-8 | Thời điểm cách hiện tại dưới 5 phút coi như "Bây giờ", không gửi `expense_time` | mục 4.3 |
| C-11 | Lý do hủy 1..500 ký tự | mục 2.7, 6 |
| C-12 | Kỳ báo cáo tối đa 366 ngày (`REPORT_RANGE_TOO_LARGE`) | mục 8.2, 9 |
| C-14 | Nguồn danh sách tài khoản không số dư: `GET /cashbook/account-options` (không dùng `/pos/payment-options`) | mục 4.3, 8.2, 12 |
| C-2 | Máy chủ trả `403` thật cho STAFF ở `GET /cashbook/report`; ẩn báo cáo ở giao diện chỉ là lớp thứ hai | mục 8.1 |

---

## 1. Bản đồ điều hướng và đường vào

### 1.1. Đối chiếu hiện trạng mã (tránh lặp M7-BUG-01 và M8-UI-OBS-01: có màn mà không có đường vào)

| Thành phần hiện có | Hiện trạng | Hệ quả cho M9 |
|---|---|---|
| `NavItemRegistry` (`ui/navigation/BottomNavItem.kt`) | Tab: Tổng quan, Bán hàng, Đối soát (`reconciliation.manage`), Báo cáo (`report.view`), Thêm. Thanh dưới của ADMIN đã đủ 5 mục; MANAGER chỉ có Tổng quan, Bán hàng, Thêm (theo QA M8). Không có tab Kho, Sổ quỹ, Thu chi | RM 4.6 ("Sổ quỹ" cho ADMIN, "Thu chi" cho MANAGER) **chưa được làm**. Thêm tab thứ 6 cho ADMIN không đặt vừa thanh dưới. Đường vào bắt buộc của M9 là menu **Thêm** (mục 1.2) |
| `ScreenDestination` | Không có route M9 | Cần thêm 5 route (mục 1.4) |
| `MoreMenuScreen` / `MoreMenuContract` | Không có mục thu chi. Có mục "Tài khoản & Sổ quỹ" (`AppFeature.ACCOUNTS_AND_CASHBOOK`, điều kiện `account.manage` **hoặc** `cashbook.write`) mở màn tài khoản (M1) | M9 thêm một nhóm riêng. Hai chữ "Sổ quỹ" trùng nhau gây nhầm: xem đề xuất đổi tên ở mục 11 |
| `AppFeature` | Chưa có mục cho thu chi | Thêm `CASHBOOK_EXPENSES` (`cashbook.write`) và một điều kiện dẫn xuất cho báo cáo (mục 1.3) |
| `AccountViewModel.canView = account.manage \|\| cashbook.write` | STAFF được cấp `cashbook.write` **sẽ thấy hàng "Tài khoản & Sổ quỹ"** và mở được màn tài khoản (nơi có số dư, nút ẩn/hiện số dư) | Rủi ro "STAFF thấy số dư" (lỗi đã gặp ở M8-BUG-02). **Đã chốt C-3**: hàng "Tài khoản & Sổ quỹ" và màn tài khoản chỉ hiện khi `can_view_balances` (từ `/auth/me`), không còn theo `account.manage \|\| cashbook.write`; sửa trong F2 của Dev. QA kiểm với STAFF có cờ (UI-M9-04). ADR-M9-0001 mục 9.2 cũng đổi các API số dư M1 sang `403` cho người không xem được số dư |
| Thuê bao | Chỉ có Snackbar khi gặp `403 SUBSCRIPTION_READ_ONLY` (`AppNavGraph.kt:124`); **không có biểu ngữ cố định, không có trạng thái thuê bao trong phiên** | AC-M9-109 và UI-09 đòi biểu ngữ cố định và nút mờ ngay khi vào màn. [PHỤ THUỘC] phiên phải mang `subscription.status` từ `GET /auth/me`, và có một cờ `isReadOnly` dùng chung (mục 2.4) |
| `AppDateField` | Chỉ chọn ngày, **không giới hạn khoảng chọn** | Không dùng nguyên trạng cho S2 (lùi 30 ngày, không tương lai) và cho bộ lọc (kết thúc không trước bắt đầu). [PHỤ THUỘC] cần bản có giới hạn khoảng chọn và chọn giờ (mục 2.7) |
| `PillChip` (`ui/feature/products/components`) | Hộp ngoài cao 48dp **nhưng phần chạm được (`Surface onClick`) chỉ cao 36dp** (tham số `height` mặc định 36dp) | Đây là nguyên nhân QA M7 ghi "chip trạng thái cao khoảng 36dp". M9 bắt buộc vùng chạm thật của chip >= 48dp (mục 2.3) |
| `txnStyle` (`account/components/AccountStyle.kt`) | Màu cứng (hex), chi dùng màu đỏ, loại giao dịch lạ hiện nhãn "không rõ"; chưa biết `EXPENSE`/`OTHER_INCOME`/`EXPENSE_VOID` (mã nguồn hiện dùng tên `EXPENSE_OUT`/`INCOME_IN`, DB dùng `EXPENSE`/`OTHER_INCOME`, BA mục 12 M-05) | S6 và S3 không dùng nguyên `txnStyle`; dùng bản ánh xạ M9 (mục 8) cho cả hai tên cho tới khi Architect chốt |
| `AppDialog` | Hộp thoại chắn; Snackbar nằm **sau** hộp thoại nên người dùng không thấy | Mọi lỗi phát sinh khi đang mở hộp thoại phải hiện **trong** hộp thoại (mục 4.4, 6.4). Đây là dạng "lỗi nằm không đúng chỗ" |
| Kiểu chữ `labelSmall` = 11sp | Dưới mức tối thiểu 12sp của dự án | Không dùng `labelSmall` trong M9 |

### 1.2. Bản đồ điều hướng (đường vào cụ thể, tối đa 2 lần chạm từ màn chính)

```
Màn chính (Dashboard)
  Thanh dưới (giữ nguyên hiện trạng, KHÔNG thêm tab trong V1 của M9)
  └── Thêm  (lần chạm 1)
        └── Nhóm mới "Thu chi & Sổ quỹ" (nằm giữa "Quản trị & Cửa hàng" và "Tiện ích & Hàng hóa")
              ├── Hàng thao tác nhanh:  [ Chi tiền ]  [ Thu tiền ]     (lần chạm 2) → M9-S2 (loại cố định theo nút)
              ├── "Phiếu thu chi"                                      (lần chạm 2) → M9-S1
              ├── "Báo cáo sổ quỹ"    (chỉ ADMIN, MANAGER)             (lần chạm 2) → M9-S6
              └── "Danh mục thu chi"                                   (lần chạm 2) → M9-S5

M9-S1 Danh sách phiếu
  ├── Thanh dưới màn: [Chi tiền] [Thu tiền] → M9-S2
  ├── Hàng lối tắt: [Báo cáo sổ quỹ] (ẩn nếu không được xem) · [Danh mục] → M9-S6 · M9-S5
  └── Chạm một phiếu → M9-S3
M9-S2 Form lập phiếu
  ├── Chưa có danh mục → [Tạo danh mục] → M9-S5 (mở sẵn bảng "Thêm danh mục", đúng loại); lưu xong quay lại S2 và chọn sẵn danh mục vừa tạo
  └── Lưu thành công → về M9-S1 (nếu S1 chưa có trong ngăn xếp thì thay S2 bằng S1) + Snackbar "Đã ghi phiếu ..." kèm "Xem" → M9-S3
M9-S3 Chi tiết phiếu
  └── [Hủy phiếu] (ADMIN, phiếu ACTIVE) → hộp M9-S4 → xong ở lại S3, hiện VOIDED
M9-S6 Báo cáo sổ quỹ
  └── Chạm dòng có mã phiếu thu chi → M9-S3
```

Nút Back hệ thống: từ S1, S5, S6 về menu Thêm (đúng như Sổ nợ NCC: Back về Thêm, `DashboardViewModel.isMoreSubScreen`); từ S2 về nơi gọi (có hộp "Bỏ phiếu đang nhập?" nếu đã nhập, mục 4.2); từ S3 về nơi gọi. Sau đăng xuất, Back không quay lại màn M9 (UISkill Phần 5.4; UI-10).

### 1.3. Ai thấy gì (ẩn theo cờ; máy chủ vẫn chặn)

Điều kiện hiển thị dùng một chỗ tập trung (như `PermissionChecker.has`), không rải `if (role == ...)`:

- `canUseCashbook` = `cashbook.write`. Quyết định: nhóm "Thu chi & Sổ quỹ", S1, S2, S3, S5.
- `canVoid` = `account.manage`. Quyết định: nút "Hủy phiếu" ở S3.
- `canViewCashbookReport` = `cashbook.write` **và** `can_view_balances`. `can_view_balances` là boolean **do máy chủ trả trong `GET /auth/me`** (ADR D-08: `account.manage`, hoặc MANAGER có `cashbook.write`); ứng dụng **không tự suy từ vai trò**. Lưu vào phiên cùng `permissions` và đọc qua một hàm duy nhất trong `PermissionChecker` để mọi màn (S6, hàng "Tài khoản & Sổ quỹ", màn tài khoản) dùng chung. [ĐÃ CHỐT C-3]
- Hàng "Tài khoản & Sổ quỹ" (M1) chỉ hiện khi `can_view_balances`. [ĐÃ CHỐT C-3]

| Vai trò | Thanh dưới | Nhóm "Thu chi & Sổ quỹ" trong Thêm | Chạm tới S1 / S2 Chi / S2 Thu / S5 / S6 | "Hủy phiếu" ở S3 | Số dư ở bất kỳ đâu trong M9 |
|---|---|---|---|---|---|
| ADMIN | Tổng quan · Bán hàng · Đối soát · Báo cáo · Thêm (hiện trạng) | đủ 5 hàng (2 nút nhanh + 3 hàng) | 2 / 2 / 2 / 2 / 2 | Có (khi phiếu `ACTIVE`) | Chỉ ở S6 (thẻ, "Số dư sau") |
| MANAGER | Tổng quan · Bán hàng · Thêm (hiện trạng) | đủ 5 hàng | 2 / 2 / 2 / 2 / 2 | **Không dựng** | Chỉ ở S6 |
| STAFF không cờ | (không đổi) | **Không có nhóm** | Không có đường vào. Vào bằng liên kết sâu: màn "Bạn không có quyền", không gọi API | Không | Không |
| STAFF + `cashbook.write` | (không đổi) | 4 hàng: 2 nút nhanh, "Phiếu thu chi", "Danh mục thu chi". **Không có "Báo cáo sổ quỹ"** | 2 / 2 / 2 / 2 / **không** | **Không dựng** | **Không bao giờ** (kể cả picker tài khoản, chi tiết phiếu, thông báo lỗi) |

Nhóm rỗng (không hàng nào hiện) thì ẩn cả tiêu đề nhóm. Hàng "Báo cáo sổ quỹ" không đặt trong nhóm "Báo cáo" (M11) vì khác dữ liệu và khác quyền.

### 1.4. Route đề xuất (theo quy ước `ScreenDestination`)

| Màn | Route | Tham số |
|---|---|---|
| M9-S1 | `cashbook_expenses` | không |
| M9-S2 | `expense_form/{type}` | `type` = `EXPENSE` hoặc `OTHER_INCOME`. `id` phiếu sinh trong ViewModel, giữ bằng `SavedStateHandle` (AGENT_FRONTEND 8.4) |
| M9-S3 | `expenses/{expenseId}` | mã nội bộ; mã hiển thị lấy từ dữ liệu |
| M9-S5 | `expense_categories?createType={createType}` | `createType` tùy chọn: có thì mở sẵn bảng thêm đúng loại; trả kết quả (`created_category_id`) cho S2 qua `savedStateHandle` |
| M9-S6 | `cashbook_report` | không (kỳ và tài khoản giữ trong trạng thái màn) |

Mọi hàng trong menu Thêm phải gắn `onClick` thật trong `MoreMenuScreen` → `DashboardScreen` → `AppNavGraph` (kiểm bằng UI-M9-01..04; M7-BUG-01 chính là thiếu mắt xích này).

---

## 2. Quy ước chung cho mọi màn M9

### 2.1. Bố cục, vùng an toàn, lề
- Mọi màn gốc dùng `AppScreenScaffold` (đã chừa thanh điều hướng hệ thống, đẩy nội dung khi bàn phím hiện). Màn có đầu trang thương hiệu dùng `AppHero` + `AppHeroTopBar` như `supplier_debts`/`returns` (hero vẽ dưới thanh trạng thái).
- Lề ngang 16dp; khoảng cách dọc giữa các khối 16dp; giữa các thẻ trong danh sách 10dp; hai nút cạnh nhau cách 12dp; hai chip cạnh nhau cách 8dp.
- Thanh nút đáy (S1, S2, S3) nằm trên vùng inset của thanh điều hướng hệ thống (không bị che bởi thanh cử chỉ) và phần cuộn có đệm đáy bằng chiều cao thanh nút để thẻ cuối không bị che (như `returns`: đệm 96dp cho nút nổi).
- Màn hình dọc, một cột. Không có cuộn ngang ngoài hàng chip.

### 2.2. Vùng chạm và chữ
- Mọi phần tử chạm được: **cả chiều cao và chiều rộng >= 48dp**. Nút chính ở thanh đáy cao 56dp (`AppPrimaryButton`). Nút trong hộp thoại 48dp (`AppDialog`).
- Biểu tượng một mình (nút Back, xóa) có vùng chạm 48x48dp và `contentDescription`.
- Cỡ chữ theo kiểu chữ của theme (không `fontSize` rời): tiêu đề màn `titleLarge` (22sp) hoặc `headlineSmall` (20sp); số tiền lớn `headlineLarge` (28sp, thẻ tổng) / `headlineSmall` (20sp, thẻ nhỏ) / `titleLarge`; **nội dung chính `bodyLarge` (16sp)**; dòng phụ `bodyMedium` (14sp, chỉ cho phụ trợ); nhãn ô `labelLarge` (14sp); nhãn nhỏ nhất `labelMedium` (12sp). Cấm `labelSmall` (11sp).
- Số tiền không bị cắt: cho phép xuống dòng hoặc thu nhỏ trong phạm vi `bodyLarge`..`headlineSmall`; thử với cỡ chữ hệ thống 130% và 200% (UI-M9-56).

### 2.3. Chip (bài học M7: chip thấp hơn 48dp)
- Mọi chip lọc/kỳ/trạng thái có **vùng nhận chạm thật cao >= 48dp**. `PillChip` hiện cho phép 36dp: M9 truyền `height = 48.dp` hoặc Dev sửa để `onClick` nằm ở hộp ngoài cao 48dp. Cách kiểm của QA: đo `bounds` của phần tử chạm được trong cây giao diện (uiautomator), không đo khung vẽ.
- Hàng chip cuộn ngang, khoảng cách 8dp, mỗi chip rộng >= 48dp. Chip đang chọn: nền `primary`, chữ `onPrimary`; chưa chọn: nền `surface`, viền `outlineVariant`. Chip có chọn phải có trạng thái `selected` cho trình đọc màn hình.
- Chip mở bảng chọn (Danh mục ▾, Tài khoản ▾) hiện giá trị đang lọc trong chip ("Tiền điện"), có biểu tượng mũi tên xuống; chip đang lọc nền `primaryContainer`.

### 2.4. Biểu ngữ cố định (ngăn xếp phía trên nội dung, dưới hero)

Hai biểu ngữ xếp dọc, không đóng được, không phải phần tử chạm, chữ tối thiểu `labelMedium`:

| Biểu ngữ | Khi nào | Nền | Chữ (khóa) | Tác động |
|---|---|---|---|---|
| Chỉ đọc (thuê bao) | `subscription.status` là `EXPIRED`/`CANCELLED` hết kỳ (từ `/auth/me`), hoặc vừa nhận `403 SUBSCRIPTION_READ_ONLY` | `WarningContainer` + biểu tượng khóa `SemanticWarning` | `m9_banner_read_only` | Vô hiệu: Chi tiền, Thu tiền, Lưu, Hủy phiếu, Thêm danh mục, Sửa/Ngừng/Dùng lại danh mục, Tạo danh mục (CTA). **Vẫn dùng:** xem danh sách, chi tiết, báo cáo, lọc, đổi kỳ, Back |
| Cần mạng | `rememberIsOnline() == false` | `errorContainer` (dùng `OfflineBanner` sẵn có) | `m9_banner_offline` | Vô hiệu cùng nhóm nút ghi như trên. Dữ liệu đã tải vẫn xem được; **không có bộ đệm M9** nên màn chưa tải được thì hiện khối lỗi (mục 2.5) |

- Khi nút bị vô hiệu vì hai lý do trên, lý do được nói bằng biểu ngữ; khi lý do là "chưa đủ dữ liệu" (form) thì có dòng gợi ý trên nút (mục S2).
- Nút vô hiệu: màu `onSurface` 38% (mặc định Material), không biến mất (trừ nút "Hủy phiếu" với người không có `account.manage`: không dựng).
- Phát hiện chỉ đọc có hai nguồn: (a) trạng thái thuê bao trong phiên (khi vào màn); (b) mã `SUBSCRIPTION_READ_ONLY` từ máy chủ (đặt cờ chỉ đọc cho cả phiên). Hiện trạng chỉ có (b) dưới dạng Snackbar; [PHỤ THUỘC] thêm (a) và biểu ngữ.
- Lưu ý kiểm thử: máy chủ mặc định `ENFORCE_SUBSCRIPTION_READ_ONLY = False` nên đường (b) cần bật cờ này; đường (a) kiểm được nếu `/auth/me` trả `EXPIRED` (UI-M9-58, thường BLOCKED trên emulator).

### 2.5. Bốn trạng thái dùng chung

| Trạng thái | Danh sách (S1, S5, dòng sổ S6) | Màn đơn (S3) | Hộp/bảng |
|---|---|---|---|
| Đang tải | Khung xương (shimmer) 6 hàng + khung xương thẻ tổng; có `testTag` `m9_skeleton` để QA thấy trong cây giao diện (UI-STK-12 M8 không xác nhận được vì thiếu dấu hiệu) | Vòng xoay giữa màn (`LoadingState`), `testTag` `m9_loading` | Nút có vòng xoay, mọi ô và nút khác khóa |
| Rỗng | Biểu tượng nhẹ + 1 câu hướng dẫn bước tiếp + nút hành động (theo từng màn) | không áp dụng (404 → khối "Không tìm thấy phiếu") | Bảng chọn rỗng có CTA |
| Lỗi | Trang đầu không tải được: khối lỗi giữa màn + nút "Thử lại" (`ErrorState`). Trang sau không tải được: một hàng cuối danh sách "Không tải thêm được · Thử lại". Lỗi nhẹ: Snackbar | Khối lỗi + "Thử lại" | Lỗi hiện **trong** hộp/bảng (mục 4.4) |
| Thành công | Snackbar ngắn, quay về danh sách, danh sách làm mới khi trở lại (`ON_RESUME`, như `supplier_debts`) | Snackbar + nội dung cập nhật tại chỗ | Đóng hộp, báo bằng Snackbar |

- "Thử lại" luôn >= 48dp, nằm ngay dưới thông báo lỗi.
- Báo cáo (S6): lỗi khi tải lại sau đổi bộ lọc thì **thay toàn bộ số bằng khối lỗi**, không để số của lần tải trước trông như số hiện hành (AC-M9-107).

### 2.6. Ngữ nghĩa màu (token, không hex) và nhãn chữ

Luôn kèm nhãn chữ; màu chỉ nhấn mạnh. Dùng `ChipTone` và `MaterialTheme.colorScheme` sẵn có; nếu cần màu chưa có phải thêm vào `Color.kt` rồi ánh xạ vào theme (UISkill mục 1).

| Ý nghĩa | Token | Dùng cho |
|---|---|---|
| Thu (tiền vào) | `ChipTone.Success` / `SemanticSuccess` (`colorScheme.tertiary`) | Số tiền "+", nhãn "THU", "Thu khác"; trạng thái "ĐÃ GHI"; "ĐANG DÙNG" |
| Chi (tiền ra) | `colorScheme.onSurface` (trung tính, đậm) kèm dấu "−" và nhãn "CHI" | Số tiền chi. **Không dùng đỏ** vì đỏ dành cho lỗi, xóa, hủy [ĐÃ CHỐT C-7]. Màn lịch sử tài khoản (M1) đang dùng đỏ cho tiền ra: Dev F2 đồng bộ |
| Đã hủy / lỗi / xóa | `ChipTone.Error` / `colorScheme.error`, `errorContainer` | Nhãn "ĐÃ HỦY" (cùng sắc thái `REJECTED` của M8), nút "Hủy phiếu", lỗi dưới ô, khối lỗi |
| Dòng đối ứng hủy phiếu | `ChipTone.Warning` / `SemanticWarning`, `WarningContainer` | Nhãn "HỦY PHIẾU" trong sổ quỹ và chi tiết |
| Cảnh báo, chỉ đọc | `SemanticWarning`, `WarningContainer` | Biểu ngữ chỉ đọc, lưu ý đổi cờ trừ thuế |
| Hành động chính | `colorScheme.primary` | Nút Lưu, Chi tiền, chip đang chọn |
| Trung tính | `onSurfaceVariant`, `outlineVariant`, `surfaceVariant` | "NGỪNG DÙNG", phụ đề, viền |
| Nền thẻ tổng | `primaryContainer` (tồn cuối), `surface` (các thẻ khác) | S6 |

### 2.6a. Ngữ cảnh chiều tiền ở mọi nơi hiện số tiền
Số tiền chi có dấu "−" phía trước và nhãn "Chi"; số tiền thu có dấu "+" và nhãn "Thu khác"/"Thu". Phiếu đã hủy: số tiền gạch ngang, `onSurfaceVariant`, kèm chip "ĐÃ HỦY" (không dựa vào gạch ngang hay màu).

### 2.7. Nhập liệu (chống lỗi)

| Loại ô | Quy tắc |
|---|---|
| Số tiền (nguyên VNĐ, không âm, không thập phân) | Bàn phím số. Mọi ký tự không phải chữ số bị loại ngay khi gõ hoặc dán (dán "1.500.000 đ" thành `1500000`; "abc" thành rỗng); không có dấu trừ, dấu thập phân. Bỏ số 0 đầu. Hiện dấu chấm ngăn nghìn khi gõ (`thousandsSeparator = true`), hậu tố "đ". Giới hạn **14 chữ số**; vì 14 chữ số vẫn có thể vượt 10.000.000.000.000, vượt trần thì báo ngay dưới ô và khóa Lưu (`m9_form_amount_err_max`). Bằng 0 hoặc rỗng: Lưu mờ |
| Tên, người nhận, tên danh mục | Giới hạn độ dài ngay khi gõ (người nhận 255, tên danh mục 255). Loại ký tự điều khiển, xuống dòng, emoji và `< > { } \ | ^ ~ " `` ` `` ; giữ chữ (có dấu), số, khoảng trắng và `. , - ' & / ( ) +`. Cắt khoảng trắng hai đầu khi gửi (không cắt khi đang gõ). Gộp nhiều khoảng trắng liền nhau khi gửi |
| Ghi chú | Nhiều dòng, 1000 ký tự, đếm ký tự hiện khi >= 800; không giữ ký tự điều khiển |
| Lý do hủy | Một ô nhiều dòng, 1..500 ký tự sau khi cắt hai đầu [ĐÃ CHỐT C-11], đếm ký tự; chỉ khoảng trắng coi như rỗng |
| Ngày, giờ | Chỉ bằng bộ chọn (Date Picker, Time Picker), không gõ tay. Giới hạn ở từng màn. Chọn năm: tối thiểu 2020 [ĐỀ XUẤT], tối đa năm hiện tại; không cho năm vô lý. Mọi mốc "hôm nay", "30 ngày trước" tính theo **giờ Việt Nam (Asia/Ho_Chi_Minh)**, không theo múi giờ máy |
| Chọn ngày bắt đầu/kết thúc | Ngày kết thúc không trước ngày bắt đầu: chọn "Từ" sau "Đến" thì "Đến" tự bằng "Từ"; trong bộ chọn "Đến" các ngày trước "Từ" bị tắt |
| Ô đã có dữ liệu | Chạm vào thì bôi đen toàn bộ (`AppTextField` đã có) |
| Sau khi báo lỗi | Con trỏ về ô bị lỗi đầu tiên theo thứ tự trên màn (mục từng màn); với ô chọn (danh mục, tài khoản, thời điểm) thì cuộn tới ô đó và đặt tiêu điểm lên ô |
| Tiêu điểm khi mở | Tự đặt vào ô nhập mặc định đầu tiên (S2: Số tiền; hộp hủy: Lý do; bảng danh mục: Tên) |

Cần bộ chọn thời điểm có giới hạn (mục 1.1): dùng tham số giới hạn ngày chọn được của Date Picker (khoảng ngày và năm hợp lệ) và Time Picker của Material 3; Dev quyết chi tiết.

### 2.8. Đồng bộ trạng thái khi xoay và khi tiến trình bị hệ thống thu hồi
- Giữ qua xoay màn hình và `SavedStateHandle`: id phiếu (UUIDv7, sinh một lần khi mở S2), mọi ô đã nhập, danh mục/tài khoản/thời điểm đã chọn, bảng chọn đang mở, hộp xác nhận đang mở, ô lý do hủy, bộ lọc và kỳ báo cáo, vị trí cuộn, trạng thái "đang gửi" (yêu cầu chạy trong ViewModel, không chạy trong Composable).
- Không sinh id mới khi xoay. Không tạo phiếu thừa.
- Danh sách tải tiếp (cursor) được giữ; sau xoay không quay về trang đầu.

### 2.9. Chống bấm đúp
- Nút chốt (Lưu, Ghi phiếu, Hủy phiếu, Lưu danh mục, Ngừng dùng): từ lúc bấm đến khi có phản hồi, nút ở trạng thái đang gửi (vòng xoay) và ViewModel **bỏ qua** sự kiện bấm thêm (không chỉ dựa vào giao diện). Hộp thoại đang gửi không đóng được (`AppDialog(loading = true)`), nút Back màn bị bỏ qua.
- Hai cú chạm trong 300 ms phải ra đúng một yêu cầu (AC-M9-97).

### 2.10. Không có (cấm ở M9)
Nút "Ghi nợ"/"Cho nợ"; nút "Đồng bộ số dư"; nút xuất/chia sẻ báo cáo; nút sửa phiếu (không có sửa phiếu, BR-M9-17); nút xóa phiếu hoặc xóa danh mục (chỉ "Ngừng dùng").

---

## 3. M9-S1 — Danh sách phiếu thu chi

### 3.1. Bố cục (trên xuống dưới)
1. Hero: Back (48dp) · tiêu đề "Thu chi" (`titleLarge`) · phụ đề `m9_list_subtitle`.
2. Biểu ngữ cố định (mục 2.4): chỉ đọc, rồi cần mạng (nếu có).
3. Vùng cuộn (`LazyColumn`, `key` = id phiếu, lề 16dp):
   a. **Thẻ tổng** theo bộ lọc hiện hành: ô "Tổng chi", ô "Tổng thu", dòng "Chênh lệch" (thu trừ chi, có dấu), số phiếu (`m9_list_summary_count`) và chú thích "Không tính phiếu đã hủy". [ĐÃ CHỐT C-5] Lấy từ `summary` của `GET /expenses` (tổng chi, tổng thu, số phiếu, cùng bộ lọc, không tính `VOIDED`); tên trường theo ADR sau khi Architect cập nhật. **Không tự cộng các trang đã tải.** Phản hồi chưa có `summary` thì **ẩn thẻ tổng**, không hiện số tạm. Thẻ đổi theo mỗi lần đổi bộ lọc và hiện khung xương khi đang tải lại.
   b. **Hàng lối tắt** (hai nút viền 48dp, chia đôi): "Báo cáo sổ quỹ" (ẩn nếu `canViewCashbookReport` sai, khi đó "Danh mục" chiếm cả hàng) và "Danh mục".
   c. **Bộ lọc**: (i) điều khiển phân đoạn 3 mục "Tất cả · Chi · Thu khác" (`AppSegmentedControl`, 48dp); (ii) hàng chip cuộn ngang: "Thời gian ▾", "Danh mục ▾", "Tài khoản ▾"; (iii) nút chữ "Xóa bộ lọc" (48dp) chỉ hiện khi có bộ lọc khác mặc định.
   d. **Danh sách phiếu** nhóm theo ngày (tiêu đề ngày `labelLarge`: "Hôm nay", "Hôm qua", `dd/MM/yyyy`; theo `expense_time` giờ VN), mỗi thẻ (xem 3.2).
   e. Chân danh sách: vòng xoay khi tải tiếp; hoặc hàng lỗi tải tiếp; hoặc chú thích `m9_list_footer_count` ("Đã hiển thị 50/120 phiếu") khi hết trang.
4. **Thanh nút đáy** (trên inset hệ thống): hai nút 56dp cạnh nhau cách 12dp: "Chi tiền" (nút chính, đầy) và "Thu tiền" (tông nhạt `FilledTonal`). Cả hai có biểu tượng + nhãn chữ rõ ràng. Ẩn thanh này khi danh sách rỗng và chưa lọc (trạng thái rỗng đã có hai nút CTA đúng chỗ giữa màn).

### 3.2. Thẻ phiếu
- Hàng trái: ô tròn 40dp có biểu tượng mũi tên (ra/vào) nền `surfaceVariant` (trang trí; không mang nghĩa một mình).
- Giữa (2 dòng + 1 dòng tùy chọn): dòng 1 tên danh mục (`bodyLarge`, đậm, 1 dòng, cắt `…`); dòng 2 `"Chi · Tiền mặt · PC000210"` hoặc `"Thu khác · …· PT000015"` (`bodyMedium`, `onSurfaceVariant`); dòng 3 người nhận/người nộp nếu có (1 dòng, `bodyMedium`).
- Phải: số tiền (`titleMedium` đậm, có dấu; thu `tertiary`, chi `onSurface`) và giờ `HH:mm` (`labelMedium`).
- Phiếu `VOIDED`: số tiền gạch ngang + chip `AppStatusChip("ĐÃ HỦY", Error)` dưới số tiền.
- Cả thẻ là một vùng chạm >= 48dp cao (thực tế >= 72dp) mở S3. Trạng thái nhấn có gợn sóng.

### 3.3. Vùng chạm và thứ tự focus

| # | Phần tử | Kích thước chạm | Ghi chú |
|---|---|---|---|
| 1 | Back | 48x48 | |
| 2 | "Báo cáo sổ quỹ" | rộng 1/2 (hoặc đầy) x 48 | ẩn theo quyền |
| 3 | "Danh mục" | rộng 1/2 x 48 | |
| 4 | Điều khiển phân đoạn Tất cả/Chi/Thu khác | mỗi mục >= 48 x 48 | |
| 5 | Chip Thời gian, Danh mục, Tài khoản | >= 48 cao | thứ tự từ trái qua phải |
| 6 | "Xóa bộ lọc" | >= 48 | |
| 7 | Thẻ phiếu (từ trên xuống) | cả thẻ | |
| 8 | "Chi tiền", "Thu tiền" | 56 cao, chia đôi | Chi trước Thu |

Không có ô nhập chữ ở S1, nên không có thứ tự "Next".

### 3.4. Bộ lọc
- Mặc định: loại "Tất cả", thời gian **"Tháng này"** (giờ VN), danh mục và tài khoản "Tất cả". [ĐÃ CHỐT C-6]
- Chip "Thời gian ▾" mở bảng đáy: các lựa chọn "Hôm nay", "7 ngày qua", "Tháng này", "Tháng trước", "Tất cả thời gian", "Chọn khoảng ngày" (hai ô "Từ ngày", "Đến ngày" bằng Date Picker; ngày tối đa là hôm nay giờ VN; "Đến" không trước "Từ"; nút "Áp dụng" mờ khi thiếu ngày hoặc sai thứ tự; lỗi `m9_list_period_err_order` dưới ô "Đến ngày").
- Chip "Danh mục ▾": bảng đáy một lựa chọn, có "Tất cả danh mục" đầu, liệt kê danh mục đúng loại đang lọc (khi loại "Tất cả" thì liệt kê cả hai loại, mỗi mục có nhãn loại; gồm cả danh mục ngừng dùng vì phiếu cũ vẫn thuộc chúng, đánh dấu "Ngừng dùng").
- Chip "Tài khoản ▾": bảng đáy một lựa chọn, có "Tất cả tài khoản"; hiện **tên và loại**, không số dư, với mọi vai trò. Nguồn: `GET /cashbook/account-options?include_inactive=true` (gồm tài khoản ngừng/đã đóng, đánh dấu, vì phiếu cũ vẫn thuộc chúng). [ĐÃ CHỐT C-14]
- Đổi loại thì bỏ chọn danh mục không còn hợp lệ.
- Mỗi lần đổi bộ lọc: về trang đầu (xóa `cursor`), hiện khung xương, giữ nguyên vị trí cuộn về đầu.
- Phân trang: `limit` 50 (đề xuất BA), tải tiếp khi còn <= 4 phiếu tới cuối (như `returns`). Không dùng số trang.

### 3.5. Bốn trạng thái

| Trạng thái | Hiển thị |
|---|---|
| Đang tải (trang đầu) | Khung xương thẻ tổng + 6 thẻ phiếu; bộ lọc vẫn hiện nhưng khóa (tránh đổi lọc khi đang tải) |
| Rỗng, chưa lọc | Giữa màn: biểu tượng biên lai nhẹ, tiêu đề `m9_list_empty_title`, câu `m9_list_empty_message`, hai nút CTA "Chi tiền" và "Thu tiền" (48dp+, chia đôi; chỉ đọc/mất mạng thì mờ), liên kết chữ "Quản lý danh mục" (48dp). Thanh nút đáy ẩn |
| Rỗng, có lọc | Biểu tượng tìm kiếm không kết quả, `m9_list_empty_filter_title`, nút "Xóa bộ lọc". Thanh nút đáy vẫn hiện |
| Lỗi trang đầu | `ErrorState` (`m9_list_load_error`, "Thử lại"); thẻ tổng và danh sách ẩn |
| Lỗi tải tiếp | Hàng cuối "Không tải thêm được · Thử lại"; các phiếu đã tải giữ nguyên |
| Thành công | Khi quay về từ S2: Snackbar `m9_list_posted_ok` ("Đã ghi phiếu chi PC000210 · 1.500.000 đ") kèm hành động "Xem" (mở S3). Khi quay về từ S3 sau hủy: danh sách làm mới, phiếu hiện nhãn ĐÃ HỦY |

### 3.6. Vô hiệu theo quyền, gói, mạng

| Phần tử | Điều kiện hiện | Điều kiện mờ | Lý do cho người dùng |
|---|---|---|---|
| Cả màn S1 | `cashbook.write` | — | Không có cờ: không có đường vào |
| "Báo cáo sổ quỹ" | `canViewCashbookReport` | — | ẩn, không mờ |
| "Chi tiền", "Thu tiền" (đáy và CTA rỗng) | luôn (trong màn) | thuê bao chỉ đọc; mất mạng | biểu ngữ ở mục 2.4 |
| Bộ lọc, mở phiếu, "Danh mục" | luôn | mất mạng khi chưa có dữ liệu thì bộ lọc mờ | — |

### 3.7. Lỗi máy chủ ở S1
`VALIDATION_FAILED` (tham số lọc sai, không nên xảy ra vì UI ràng buộc): Snackbar `m9_err_validation_generic` và đặt lại bộ lọc về mặc định. `PERMISSION_DENIED`: Snackbar "Bạn không có quyền", làm mới `permissions`, quay về Thêm (AGENT_FRONTEND 6.4). `AUTH_*`: về đăng nhập (UI-10). Mất mạng: trạng thái lỗi mục 3.5. Lọc theo id không còn thuộc cửa hàng: máy chủ trả rỗng (BR-M9-02) nên hiện trạng thái "Rỗng, có lọc".

### 3.8. Ánh xạ

| Thành phần | BR / AC / UI |
|---|---|
| Thẻ tổng, lọc ngày, danh mục, tài khoản, loại | BR-M9-33; AC-M9-51, 52, 53; RM mục 8 |
| Phân trang cursor, chân "đã hiển thị n/N" | BR-M9-33; AC-M9-54 |
| Nhãn ĐÃ HỦY | BR-M9-31; AC-M9-55 |
| Nút Chi/Thu, trạng thái rỗng | UC-M9-03 A1; AC-M9-110 |
| Chỉ đọc, mất mạng | BR-M9-03; AC-M9-109; UI-01, UI-09 |
| Đường vào | BR-M9-41; AC-M9-92, 93, 94, 95; UI-06, UI-07 |
| Chip 48dp | bài học M7 (REPORT-M7-RETEST2 mục 2) |

---

## 4. M9-S2 — Form lập phiếu chi / phiếu thu khác

Loại phiếu cố định theo nút đã bấm. Không có công tắc đổi loại trong form (tránh chọn nhầm danh mục sai loại). Muốn đổi loại thì Back rồi chọn nút kia.

### 4.1. Bố cục (trên xuống dưới, cuộn được; thanh Lưu cố định đáy)
1. Hero: Back · tiêu đề `m9_form_title_expense` hoặc `m9_form_title_income` (hero phía tối giản, không thẻ tổng).
2. Biểu ngữ cố định (chỉ đọc, cần mạng).
3. Khối lỗi gửi (chỉ hiện khi có lỗi cấp form: mất kết nối khi gửi, `NOT_FOUND`, `DUPLICATE_REQUEST`).
4. Các ô (thứ tự dưới đây cũng là thứ tự tiêu điểm):
   1. **Số tiền** (ô lớn nhất, chữ nhập `headlineSmall`, nhãn phía trên, hậu tố "đ", dòng phụ `m9_form_amount_helper`).
   2. **Danh mục** (ô chọn: hiện tên hoặc chữ gợi ý; chạm mở bảng đáy). Khi chưa có danh mục đúng loại: khối thay thế dưới nhãn `m9_form_category_empty_*` + nút "Tạo danh mục" 48dp (CTA, mục 4.6).
   3. **Tài khoản** (ô chọn: tên + loại; **không số dư**). Tự chọn nếu chỉ có đúng một tài khoản `ACTIVE`; ngược lại để trống (không đoán tài khoản mặc định khi chi tiền).
   4. **Thời điểm** (ô chọn: mặc định "Bây giờ"; chạm mở Date Picker rồi Time Picker; nút chữ "Đặt lại Bây giờ" 48dp khi đã chọn tay; dòng phụ "Chọn trong 30 ngày gần nhất").
   5. **Người nhận tiền** (phiếu chi) / **Người nộp tiền** (phiếu thu): chữ, không bắt buộc, 255.
   6. **Ghi chú**: nhiều dòng, không bắt buộc, 1000.
5. Thanh đáy: dòng gợi ý (nêu việc còn thiếu đầu tiên) + nút "Lưu phiếu chi"/"Lưu phiếu thu" 56dp.

### 4.2. Vùng chạm và thứ tự focus / Next

| # | Phần tử | Chạm | IME |
|---|---|---|---|
| 1 | Số tiền (nhận tiêu điểm khi mở màn, bàn phím số) | ô cao >= 56 | Next |
| 2 | Danh mục (ô chọn) | >= 56 | bấm giữa/Enter mở bảng |
| 3 | Tài khoản | >= 56 | như trên |
| 4 | Thời điểm; "Đặt lại Bây giờ" | >= 56; >= 48 | như trên |
| 5 | Người nhận/nộp | >= 56 | Next |
| 6 | Ghi chú | >= 96 (3 dòng) | Done: đóng bàn phím, cuộn tới nút Lưu |
| 7 | Lưu | 56 | — |

Từ ô Số tiền, "Next" đưa tiêu điểm sang ô Danh mục (không tự mở bảng); người dùng chạm hoặc bấm Enter để mở. Từ ô Người nhận, "Next" sang Ghi chú. Bàn phím không che nút Lưu (thanh đáy nằm trên bàn phím nhờ `imePadding`, nút cuộn cùng nội dung nếu màn quá thấp).

Back khi đã nhập bất kỳ ô nào: hộp "Bỏ phiếu đang nhập?" (nút an toàn "Tiếp tục nhập" bên trái, "Bỏ phiếu" bên phải). Chưa nhập gì: thoát thẳng. Khi đang gửi: bỏ qua Back.

### 4.3. Bảng chọn

- **Danh mục** (bảng đáy, một lựa chọn): tiêu đề `m9_form_sheet_category_title`; liệt kê danh mục `ACTIVE` đúng loại (chi → `EXPENSE`; thu → `OTHER_INCOME`), mỗi hàng >= 56dp, tên một dòng, có đánh dấu chọn. Rỗng: biểu tượng + câu + nút "Tạo danh mục". Lỗi tải: câu lỗi + "Thử lại".
- **Tài khoản** (bảng đáy): chỉ tài khoản `ACTIVE` loại tiền mặt, ngân hàng, ví điện tử; mỗi hàng: biểu tượng loại, tên, ngân hàng nếu có (`bodyLarge` + `bodyMedium`). **Không số dư, với mọi vai trò kể cả ADMIN** (AC-M9-102). Nguồn dữ liệu cho mọi vai trò: `GET /cashbook/account-options` (mặc định chỉ `ACTIVE`; trả `id`, `name`, `account_type`, `bank_name`, `is_default`, `status`; sắp mặc định trước), **không** dùng `GET /accounts` và không dùng `/pos/payment-options` [ĐÃ CHỐT C-14, ADR D-09]. Rỗng: "Chưa có tài khoản đang hoạt động" (không CTA vì tạo tài khoản là `account.manage`, ngoài M9; ADMIN thấy dòng hướng dẫn vào "Tài khoản & Sổ quỹ").
- **Thời điểm**: Date Picker chỉ cho chọn từ ngày (hôm nay VN − 30) đến hôm nay VN. Chọn ngày xong mở Time Picker. Nếu chọn hôm nay thì giờ tối đa là giờ hiện tại (phút làm tròn xuống); chọn giờ lớn hơn: nút "Chọn" mờ và lỗi trong hộp "Giờ không được ở tương lai". Nếu thời điểm đã chọn cách hiện tại **dưới 5 phút**, ứng dụng coi như "Bây giờ" và không gửi `expense_time` (tránh bị máy chủ từ chối do đồng hồ máy lệch; BR-M9-15). [ĐÃ CHỐT C-8] Lưu ý ADR: gửi lại sau lỗi mạng phải giữ đúng payload lần đầu (đã gửi hay không gửi `expense_time` thì gửi lại y như vậy), vì thêm `expense_time` ở lần gửi lại bị coi là "khác nội dung" (`409`). Chọn "Bây giờ" thì không gửi `expense_time` (AC-M9-104). Gửi dạng ISO-8601 có múi giờ.

### 4.4. Hộp xác nhận trước khi ghi (bắt buộc)

Chạm "Lưu phiếu ..." → hộp (`AppDialog`, kiểu giữa màn) có tiêu đề `m9_form_confirm_title_*`, số tiền lớn có dấu, và các dòng: Danh mục, Tài khoản, Thời điểm (hoặc "Bây giờ"), Người nhận/nộp (nếu có). **Không số dư.** Hai nút 48dp: "Quay lại sửa" (nút an toàn, viền) và "Ghi phiếu chi"/"Ghi phiếu thu" (nút chính). Bấm nút ghi: nút có vòng xoay, hộp khóa (không đóng bằng chạm ngoài, Back). Phản hồi:
- Thành công: đóng hộp, đóng form (mục 4.8).
- Lỗi theo ô: **đóng hộp**, hiện lỗi dưới đúng ô, đưa tiêu điểm vào ô đó (mục 4.7). Dữ liệu form giữ nguyên.
- Lỗi mạng: đóng hộp, hiện khối lỗi gửi (mục 4.5).
Lỗi không bao giờ chỉ hiện bằng Snackbar khi hộp còn mở (Snackbar nằm sau hộp).

### 4.5. Mất mạng và kết quả không xác định (BR-M9-42, UI-02)
- Nếu máy đã báo mất mạng trước khi bấm: nút Lưu mờ, biểu ngữ "cần mạng"; dữ liệu giữ nguyên; không gửi.
- Nếu lỗi mạng/hết thời gian **sau khi đã gửi** (không biết máy chủ đã ghi chưa): ô nhập chuyển sang chỉ đọc; khối lỗi `m9_form_net_error_*` ("Mất kết nối khi gửi. Chưa rõ phiếu đã được ghi chưa...") với hai nút 48dp: **"Thử lại"** (gửi lại nguyên payload và **cùng id**; máy chủ trả `200` kèm phiếu cũ nếu đã ghi, hiển thị như thành công thường, không báo "đã có") và **"Sửa nội dung"** (trước hết gọi `GET /expenses/{id}`: `200` → phiếu đã ghi, hiển thị kết quả thành công; `404` → mở khóa ô và **sinh id mới** khi người dùng thay đổi nội dung; lúc đang gọi hiện "Đang kiểm tra phiếu…" và mờ cả hai nút). Mất mạng khi đang kiểm tra: giữ khối lỗi, hiện thêm câu cần mạng.
- Gửi lại sau lỗi xác nhận (đã biết chắc chưa ghi, ví dụ 4xx): được sửa và gửi lại với cùng id nếu nội dung không đổi; nếu người dùng sửa nội dung thì ViewModel sinh id mới (tránh `DUPLICATE_REQUEST`, theo cách M1 điều chỉnh quỹ: đổi nội dung thì đổi id).

### 4.6. Trạng thái bốn kiểu của form

| Trạng thái | Hiển thị |
|---|---|
| Đang tải (danh mục, tài khoản) | Spinner nhỏ trong từng ô chọn (không chặn ô Số tiền); nút Lưu mờ cho tới khi cả hai danh sách tải xong |
| Rỗng | Chưa có danh mục đúng loại: khối giữa các ô `m9_form_category_empty_*` + nút "Tạo danh mục" (chuyển tới S5 với `createType`; chỉ đọc/mất mạng thì nút mờ). Chưa có tài khoản `ACTIVE`: dòng `m9_form_account_empty`, Lưu mờ |
| Lỗi | Tải danh sách danh mục/tài khoản lỗi: dòng đỏ trong ô chọn kèm "Thử lại" (48dp). Lỗi theo ô khi gửi (mục 4.7). Lỗi cấp form: khối lỗi gửi (4.5) |
| Thành công | Mục 4.8 |

### 4.7. Lỗi máy chủ → vị trí hiển thị (S2)

| Mã (HTTP) | Hiển thị | Tiêu điểm / hành động |
|---|---|---|
| `EXPENSE_AMOUNT_INVALID` (400) | Dưới ô **Số tiền**: `m9_form_err_amount_invalid` | Tiêu điểm vào Số tiền |
| `VALIDATION_FAILED` (400) với `details.fields` | Dưới từng ô nêu trong `fields` (amount, category_id, account_id, expense_time, recipient_name, description); trường lạ: khối lỗi gửi `m9_form_err_validation_generic` | Tiêu điểm vào ô đầu tiên theo thứ tự màn |
| `EXPENSE_TIME_OUT_OF_RANGE` (422) | Dưới ô **Thời điểm**: `m9_form_err_time_range` | Cuộn tới ô, đặt lại về "Bây giờ" khả dụng |
| `EXPENSE_CATEGORY_INACTIVE` (422) | Dưới ô **Danh mục**: `m9_form_err_category_inactive`; bỏ chọn; làm mới danh sách | Mở ô Danh mục |
| `ACCOUNT_CLOSED` (422) | Dưới ô **Tài khoản**: `m9_form_err_account_closed`; bỏ chọn; làm mới | Mở ô Tài khoản |
| `ACCOUNT_BALANCE_INSUFFICIENT` (422) | Dưới ô **Số tiền**: `m9_form_err_balance` ("Tài khoản không đủ số dư."), viền ô Tài khoản cũng báo lỗi (không thêm chữ). **Tuyệt đối không có số tiền, số dư, hay phần thiếu** (BR-M9-14, AC-M9-101); không hiển thị `details.required` | Tiêu điểm vào Số tiền (người dùng thường hạ số tiền hoặc đổi tài khoản); giữ nguyên dữ liệu |
| `NOT_FOUND` (404) | Khối lỗi gửi `m9_form_err_not_found`; làm mới cả hai danh sách; bỏ chọn mục không còn | — |
| `DUPLICATE_REQUEST` (409) | Khối lỗi gửi `m9_form_err_duplicate` + nút "Xem danh sách phiếu"; sinh id mới | — |
| `PERMISSION_DENIED` (403) | Snackbar "Bạn không có quyền", làm mới `permissions`, thoát form | — |
| `SUBSCRIPTION_READ_ONLY` (403) | Bật biểu ngữ chỉ đọc, Lưu mờ, giữ dữ liệu | — |
| `AUTH_TOKEN_*` (401), `AUTH_MUST_CHANGE_PASSWORD` | Xử lý toàn cục (về đăng nhập / đổi mật khẩu) | UI-10, UI-11 |
| Lỗi mạng sau gửi | Khối lỗi gửi (4.5) | — |
| `INTERNAL_ERROR` (500), khác | Khối lỗi gửi `m9_form_err_generic` + "Thử lại" | Giữ id |

### 4.8. Thành công
201 hoặc 200 (gửi lại cùng id) xử lý như nhau: đóng hộp, đóng form, về S1 (thay S2 bằng S1 nếu S1 chưa có trong ngăn xếp) và hiện Snackbar "Đã ghi phiếu chi PC000210 · 1.500.000 đ" kèm "Xem". Mã phiếu lấy từ phản hồi (`PC...` hoặc `PT...`). Không có màn biên lai trong M9 (không có trong đặc tả).

### 4.9. Nút Lưu: khi nào mờ
Mờ khi: số tiền rỗng, bằng 0 hoặc vượt trần; chưa chọn danh mục; chưa chọn tài khoản; danh sách danh mục/tài khoản đang tải; đang gửi; ở chế độ khóa sau lỗi mạng (4.5); thuê bao chỉ đọc; mất mạng. Dòng gợi ý phía trên nút (`labelMedium`, `onSurfaceVariant`) nêu **lý do đầu tiên**: thiếu số tiền / danh mục / tài khoản, hoặc "Cần mạng", hoặc "Gói đã hết hạn" (khớp biểu ngữ); nhờ vậy nút mờ không bí ẩn.

### 4.10. Ràng buộc nhập (tóm tắt, chi tiết ở 2.7)
Số tiền: số nguyên, 1..10.000.000.000.000, 14 chữ số, không âm, không thập phân. Người nhận 255. Ghi chú 1000. Thời điểm: 30 ngày gần nhất, không tương lai, giờ VN.

### 4.11. Ánh xạ

| Thành phần | BR / AC / UI |
|---|---|
| Ô Số tiền, định dạng, trần, 0 | BR-M9-11; AC-M9-22, 23, 24, 96 |
| Danh mục đúng loại, rỗng có CTA | BR-M9-05, 09; AC-M9-103; D-6 |
| Tài khoản `ACTIVE`, không số dư | BR-M9-12, 41; AC-M9-102; UI-06 |
| Thời điểm Date Picker có giới hạn | BR-M9-15; AC-M9-104; D-2 |
| Hộp xác nhận trước khi ghi | UIRule xác nhận; M8 bài học "thiếu hộp xác nhận" |
| Id giữ qua bấm lại, xoay, thử lại | BR-M9-20, 42; AC-M9-34, 97, 98, 99, 100; UI-02, UI-18 |
| Chống bấm đúp | AC-M9-97 |
| Lỗi số dư không kèm số | BR-M9-13, 14; AC-M9-20, 101; D-3 |
| Mã lỗi → vị trí | mục 4.7; BR-M9-21 |
| Thất bại mạng sau gửi | AC-M9-49, 99, 100 |
| Biểu ngữ chỉ đọc, mất mạng | BR-M9-03; AC-M9-109; UI-01, UI-09 |

---

## 5. M9-S3 — Chi tiết phiếu

### 5.1. Bố cục
1. Hero: Back · mã phiếu (`titleLarge`, ví dụ `PC000210`) · chip trạng thái: "ĐÃ GHI" (`Success`) hoặc "ĐÃ HỦY" (`Error`). Dưới hero (trong hero): số tiền lớn (`headlineLarge`) với dấu và nhãn "Phiếu chi"/"Phiếu thu khác"; phiếu hủy gạch ngang.
2. Biểu ngữ cố định (chỉ đọc, cần mạng).
3. Nếu `VOIDED`: khối nền `errorContainer`, tiêu đề "Phiếu đã hủy", ba dòng: Lý do hủy, Người hủy, Hủy lúc.
4. Thẻ thông tin (nhãn `labelLarge` trên, giá trị `bodyLarge`): Danh mục; Tài khoản (tên · loại); Thời điểm trên phiếu; Ghi sổ lúc (thời điểm dòng sổ cái; xem câu hỏi C-9 / Q-01); Người lập; Người nhận tiền / Người nộp tiền (ẩn nếu không có); Ghi chú (ẩn nếu không có); "Chi phí được trừ thuế: Có/Không" chỉ cho phiếu chi và chỉ khi API trả cờ.
5. Mục "Dòng sổ quỹ": một dòng (ghi sổ gốc) hoặc hai dòng (gốc và đối ứng hủy phiếu). Mỗi dòng có nhãn chữ ("Ghi sổ phiếu"/"Đối ứng hủy phiếu"), thời điểm, số tiền có dấu. **Không hiện số dư sau (`balance_after`) với bất kỳ vai trò nào** ở màn này.
6. Thanh đáy (chỉ khi người dùng có `account.manage` và phiếu `ACTIVE`): nút "Hủy phiếu" 56dp, viền và chữ `error`. Không có nút với MANAGER, STAFF (không dựng). Phiếu `VOIDED`: không có nút.

### 5.2. Vùng chạm và focus
Back 48; nút "Hủy phiếu" 56. Không có ô nhập. Thứ tự: Back → (các dòng chỉ đọc, đọc theo thứ tự trên xuống để trình đọc màn hình) → Hủy phiếu.

### 5.3. Trạng thái

| Trạng thái | Hiển thị |
|---|---|
| Đang tải | Vòng xoay giữa màn (`m9_loading`) |
| Rỗng / không có | `404 NOT_FOUND`: khối "Không tìm thấy phiếu này" + nút "Quay lại danh sách" (không phải rỗng thông thường) |
| Lỗi | Khối lỗi + "Thử lại" (không tải được lần đầu); `403 PERMISSION_DENIED`: màn "Bạn không có quyền" |
| Thành công | Sau khi hủy: Snackbar `m9_detail_voided_ok`; nội dung đổi tại chỗ sang `VOIDED`; danh sách làm mới khi quay lại |

### 5.4. "Hủy phiếu": khi nào hiện, khi nào mờ

| Điều kiện | Kết quả |
|---|---|
| Không có `account.manage` (MANAGER, STAFF kể cả có `cashbook.write`) | Không dựng |
| Phiếu `VOIDED` | Không dựng |
| ADMIN, phiếu `ACTIVE`, bình thường | Hiện, bấm mở hộp hủy (S4) |
| ADMIN, thuê bao chỉ đọc | Hiện nhưng mờ + dòng `m9_detail_helper_void_readonly` |
| ADMIN, mất mạng | Hiện nhưng mờ + dòng `m9_detail_helper_void_offline` |

### 5.5. Ánh xạ

| Thành phần | BR / AC / UI |
|---|---|
| Hiển thị VOIDED, lý do, người hủy, thời điểm hủy | BR-M9-25, 29, 31; AC-M9-55, 105 |
| Hai dòng sổ cái | BR-M9-26; AC-M9-55 |
| Không hiện số dư | BR-M9-04, 14; D-5; UI-06 |
| Nút hủy theo cờ | BR-M9-23, 41; AC-M9-63, 93; UI-07 |
| Ngày ghi sổ ≠ ngày trên phiếu | BR-M9-40 [CHỜ Q-01]; AC-M9-90 |

---

## 6. M9-S4 — Hộp hủy phiếu (từ S3)

### 6.1. Bố cục (`AppDialog`, nút xác nhận kiểu hủy `destructive`)
- Biểu tượng cảnh báo tròn, tiêu đề `m9_void_title` ("Hủy phiếu PC000210?").
- Đoạn mô tả: phiếu chi: `m9_void_message_expense` ("Phiếu chuyển sang Đã hủy và không khôi phục được. Tài khoản %1$s được cộng lại %2$s."); phiếu thu: `m9_void_message_income` ("... được trừ đi %2$s."). Chỉ nêu số tiền **của phiếu**, không nêu số dư.
- Ô **Lý do hủy** (bắt buộc; nhiều dòng; 500 ký tự; đếm ký tự; tự nhận tiêu điểm khi mở; IME Done).
- Vùng lỗi trong hộp, ngay dưới ô lý do (xem 6.4).
- Hai nút 48dp: **"Giữ phiếu"** (nút an toàn, viền, trái) và **"Hủy phiếu"** (đỏ, phải). Cố ý không dùng chữ "Hủy" trơn cho nút an toàn vì gây nhầm giữa hủy hộp thoại và hủy phiếu.

### 6.2. Khi nào nút "Hủy phiếu" mờ
Lý do rỗng hoặc chỉ khoảng trắng; đang gửi; thuê bao chỉ đọc; mất mạng; đã nhận `ACCOUNT_CLOSED` hoặc `STATE_CONFLICT` (không thể thành công khi thử lại; chỉ còn "Giữ phiếu" để đóng). Tiếp tục thao tác được sau `ACCOUNT_BALANCE_INSUFFICIENT` (số dư có thể đủ lại sau).

### 6.3. Bốn trạng thái
Đang tải: nút "Hủy phiếu" có vòng xoay, khóa ô, khóa nút kia, không đóng bằng chạm ngoài hay Back. Rỗng: không áp dụng. Lỗi: 6.4. Thành công: đóng hộp, Snackbar, S3 đổi sang `VOIDED`.

### 6.4. Lỗi máy chủ → vị trí (tất cả **trong hộp**, dưới ô lý do; không dùng Snackbar khi hộp mở)

| Mã (HTTP) | Hiển thị trong hộp | Hành vi |
|---|---|---|
| `VALIDATION_FAILED` (400, `reason`) | Dưới ô Lý do: `m9_void_reason_err_required` | Tiêu điểm vào ô Lý do |
| `ACCOUNT_BALANCE_INSUFFICIENT` (422) | Khối lỗi `m9_void_err_balance` ("Không hủy được: tài khoản không đủ số dư để hoàn lại khoản thu này."). **Không có số tiền hay số dư** (BR-M9-14, D-3). Chỉ xảy ra khi hủy phiếu thu | Giữ hộp và lý do; có thể thử lại |
| `ACCOUNT_CLOSED` (422) | Khối lỗi `m9_void_err_closed` ("Không hủy được: tài khoản của phiếu đã đóng.") | Nút "Hủy phiếu" mờ (D-9) |
| `STATE_CONFLICT` (409) | Khối lỗi `m9_void_err_conflict` [CHỜ Q-13] | Nút mờ |
| `EXPENSE_ALREADY_VOIDED` (409) | Đóng hộp, tải lại chi tiết. Nếu `voided_by` là mình: coi như thành công (`m9_detail_voided_ok`); nếu người khác: Snackbar trung tính `m9_detail_already_voided_other` (BR-M9-42, AC-M9-106) | |
| `PERMISSION_DENIED` (403) | Đóng hộp, Snackbar "Bạn không có quyền", làm mới `permissions` (nút biến mất) | |
| `SUBSCRIPTION_READ_ONLY` (403) | Đóng hộp, bật biểu ngữ chỉ đọc | |
| `NOT_FOUND` (404) | Đóng hộp, S3 hiện "Không tìm thấy phiếu" | |
| Mất mạng sau gửi | Khối lỗi `m9_void_err_network`; nút đổi thành "Thử lại" (gửi lại; nếu nhận `409 EXPENSE_ALREADY_VOIDED` xử lý như dòng trên) | Giữ lý do |
| `AUTH_*` | Toàn cục | |

### 6.5. Xoay màn, bàn phím
Giữ nội dung ô lý do, trạng thái mở hộp, lỗi đang hiện. Hộp cao tự cuộn; bàn phím không che nút (hộp chừa inset bàn phím như `AppDialog`).

### 6.6. Ánh xạ
BR-M9-23, 24, 25, 27, 28, 42; AC-M9-59..66, 68, 105, 106; D-1, D-3, D-9; bài học M8 "thiếu hộp xác nhận" và "lỗi nằm không đúng chỗ"; UI-M9-33..39.

---

## 7. M9-S5 — Danh mục thu chi

### 7.1. Bố cục
1. Hero: Back · "Danh mục thu chi".
2. Biểu ngữ cố định.
3. Điều khiển phân đoạn "Chi · Thu khác" (lọc `type`, 48dp), rồi hàng chip "Đang dùng · Ngừng dùng" (lọc `status`, vùng chạm 48dp, mặc định "Đang dùng").
4. Danh sách thẻ (không phân trang; `GET /expense-categories` không có cursor): mỗi thẻ: tên (`bodyLarge`, đậm, tối đa 2 dòng), chip trạng thái ("ĐANG DÙNG" `Success` / "NGỪNG DÙNG" trung tính), và với loại chi: chip "Được trừ thuế"/"Không trừ thuế" (`Info`/trung tính). Loại thu khác: không hiện chip thuế (cờ không dùng, BR-M9-08). Cả thẻ chạm được (>= 64dp) mở bảng "Sửa danh mục".
5. Nút nổi mở rộng "Thêm danh mục" (`ExtendedFloatingActionButton`, như `returns`), đệm cuối danh sách 96dp.

### 7.2. Bảng "Thêm danh mục" / "Sửa danh mục" (bảng đáy)
Thứ tự trường (và thứ tự focus): 1 Tên danh mục (Next) → 2 công tắc "Chi phí được trừ thuế" (chỉ loại chi) → 3 nút "Lưu". Ô **Loại**: khi thêm là điều khiển phân đoạn "Chi / Thu khác" (mặc định theo mục đang xem, hoặc theo `createType` khi đến từ S2) kèm dòng `m9_cat_type_fixed_helper`; khi sửa là dòng chỉ đọc "Loại: Chi" (không đổi được, BR-M9-05).

- Tên: bắt buộc, tiêu điểm tự động, tối đa 255, lọc ký tự (2.7), đếm ký tự khi >= 200, lỗi dưới ô. Nút "Lưu" mờ khi tên rỗng sau cắt hai đầu, hoặc không đổi gì (khi sửa), hoặc đang gửi, hoặc chỉ đọc/mất mạng.
- Công tắc thuế: chỉ loại chi; mặc định **tắt** khi thêm [ĐỀ XUẤT: sai theo hướng không khai trừ thừa; câu hỏi C-10]; dòng phụ `m9_cat_switch_tax_helper` ("Chỉ áp dụng cho phiếu lập từ lúc lưu; phiếu đã lập giữ nguyên.") [ĐÃ CHỐT DC-8, spec v1.1]. Khi sửa mà đổi cờ: không cần hộp phụ.
- Khi sửa: hai thao tác phụ dưới nút Lưu (nút chữ 48dp, không nằm cạnh nút Lưu để khỏi bấm nhầm, cách >= 16dp): "Ngừng dùng danh mục" (`ACTIVE`) hoặc "Dùng lại danh mục" (`INACTIVE`).
- "Ngừng dùng" mở **hộp xác nhận** (`m9_cat_deactivate_*`): nút an toàn "Giữ nguyên" và "Ngừng dùng"; nội dung: phiếu cũ giữ nguyên, không chọn được cho phiếu mới, dùng lại được. "Dùng lại" không cần hộp (an toàn, hoàn tác được), chỉ cần vòng xoay trên nút.
- **Không có nút xóa danh mục** (BR-M9-07).

### 7.3. Bốn trạng thái

| Trạng thái | Hiển thị |
|---|---|
| Đang tải | Khung xương 5 thẻ |
| Rỗng (không có danh mục nào của loại + trạng thái đang xem) | Mục "Đang dùng": biểu tượng nhãn nhẹ, `m9_cat_empty_expense_title`/`..._income_title`, câu `m9_cat_empty_message`, **nút CTA "Tạo danh mục chi"/"Tạo danh mục thu khác"** (48dp+; mờ khi chỉ đọc/mất mạng, nếu mờ thì có biểu ngữ giải thích). Mục "Ngừng dùng" rỗng: câu `m9_cat_empty_inactive`, không CTA |
| Lỗi | `ErrorState` + "Thử lại" (tải lần đầu); lỗi nhẹ khi lưu: dưới ô hoặc Snackbar nếu không có bảng mở |
| Thành công | Đóng bảng, danh mục mới/đã sửa hiện ở đầu danh sách (cuộn tới), Snackbar `m9_cat_added_ok`/`saved_ok`/`deactivated_ok`/`reactivated_ok` |

### 7.4. Lỗi máy chủ → vị trí

| Mã | Hiển thị |
|---|---|
| `EXPENSE_CATEGORY_NAME_ALREADY_USED` (409) | Dưới ô Tên: `m9_cat_name_err_duplicate`; tiêu điểm vào Tên; làm mới danh sách nền (không thêm lại; nếu danh mục vừa tạo của chính mình đã có thì người dùng thấy ngay) [CHỜ Q-06] |
| `VALIDATION_FAILED` (400) | Dưới ô tương ứng (`name`); trường khác: khối lỗi trong bảng |
| `NOT_FOUND` (404) | Đóng bảng, làm mới danh sách, Snackbar "Danh mục không còn tồn tại" |
| `PERMISSION_DENIED` / `SUBSCRIPTION_READ_ONLY` / `AUTH_*` | Như mục 4.7 (lỗi trong bảng hiện trong bảng, không Snackbar nếu bảng còn mở; bảng đóng thì Snackbar) |
| Mất mạng | Khối lỗi trong bảng, nút "Thử lại", giữ dữ liệu |

### 7.5. Vô hiệu theo quyền, gói
Màn cần `cashbook.write` (có cờ thì thêm/sửa/ngừng đều được, kể cả STAFF được cấp, BA 3.2). Chỉ đọc hoặc mất mạng: nút nổi "Thêm danh mục", CTA, Lưu, Ngừng dùng, Dùng lại mờ; vẫn xem danh sách và mở bảng ở chế độ chỉ xem (các ô khóa).

### 7.6. Ánh xạ
BR-M9-05, 06, 07, 08, 09; AC-M9-01..15, 103; UC-M9-01; D-6; UI-M9-40..45.

---

## 8. M9-S6 — Báo cáo sổ quỹ (chỉ ADMIN, MANAGER; chỉ xem)

### 8.1. Truy cập
Hiện trong menu Thêm và ở hàng lối tắt S1 khi `canViewCashbookReport`. STAFF (kể cả có `cashbook.write`) không có đường vào (D-5). Máy chủ trả `403 PERMISSION_DENIED` thật cho người không có `can_view_balances` (ADR E9; ẩn ở giao diện chỉ là lớp thứ hai). Nếu vào được (liên kết sâu, hoặc cờ vừa đổi): hiện màn "Bạn không có quyền xem báo cáo sổ quỹ" (`m9_rpt_no_permission`), **không gọi API**; nếu máy chủ trả `403`: cùng màn đó và làm mới `/auth/me`.

### 8.2. Bố cục
1. Hero: Back · "Báo cáo sổ quỹ" · phụ đề = kỳ đang xem ("01/10/2026 – 28/10/2026").
2. Biểu ngữ mất mạng (không có biểu ngữ chỉ đọc vì xem vẫn được; vẫn hiện nếu thuê bao hết hạn dưới dạng chú thích nhẹ? Không: S6 không bị chặn bởi gói, không hiện biểu ngữ chỉ đọc).
3. **Chọn tài khoản**: ô chọn (>= 56dp) "Tài khoản: Tất cả tài khoản ▾" → bảng đáy: "Tất cả tài khoản" đầu, rồi từng tài khoản (tên, loại; tài khoản `INACTIVE`/`CLOSED` có hậu tố "Ngừng dùng"/"Đã đóng" vì vẫn xem được, BR-M9-34). Không số dư trong bảng chọn.
4. **Chọn kỳ**: hàng chip cuộn ngang: "Hôm nay · Tháng này · Tháng trước · Tùy chọn" (mặc định **Tháng này**; vùng chạm 48dp). "Tùy chọn" mở bảng đáy có hai ô "Từ ngày", "Đến ngày" (Date Picker; tối đa hôm nay VN; "Đến" không trước "Từ"; "Áp dụng" mờ khi thiếu hoặc sai). **Kỳ tối đa 366 ngày** [ĐÃ CHỐT C-12]: Date Picker "Đến" tắt các ngày vượt `Từ + 365 ngày`; "Áp dụng" mờ nếu vượt, lỗi dưới ô "Đến ngày" `m9_rpt_period_err_range`; nếu máy chủ vẫn trả `400 REPORT_RANGE_TOO_LARGE` (`details.max_days`) thì hiện cùng lỗi đó dưới ô "Đến ngày" và giữ kỳ cũ. Lối tắt không bao giờ vượt 366 ngày. Danh sách tài khoản của ô chọn lấy từ `GET /cashbook/account-options?include_inactive=true` (không số dư).
5. **Bốn thẻ**: lưới 2x2: "Tồn đầu kỳ", "Tổng thu", "Tổng chi", "Tồn cuối kỳ". Nhãn `labelLarge`; giá trị `headlineSmall` đậm, định dạng `1.500.000 đ`. "Tổng thu" chữ `tertiary` kèm nhãn; "Tổng chi" chữ `onSurface`; "Tồn cuối kỳ" nền `primaryContainer`. Tồn âm (quỹ cho phép âm) hiện dấu "−". Các thẻ lấy nguyên giá trị phản hồi, không tự tính lại.
6. Chú thích dưới thẻ: `m9_rpt_note_posting` ("Sổ quỹ tính theo ngày ghi sổ, không theo ngày ghi trên phiếu.") [CHỜ Q-01]; khi chọn "Tất cả tài khoản" và có chuyển quỹ trong `breakdown`: `m9_rpt_note_transfer` [CHỜ Q-11].
7. Mục thu gọn "Theo loại giao dịch" (mặc định thu gọn, 48dp để mở): bảng `breakdown`: nhãn loại và số tiền có dấu.
8. Tiêu đề "Các dòng sổ (n)" và danh sách dòng **tăng dần theo thời gian** (đúng thứ tự máy chủ), nhóm theo ngày (`dd/MM/yyyy`), phân trang cursor, tải tiếp khi gần cuối.

### 8.3. Dòng sổ cái
Mỗi dòng: trái = giờ `HH:mm` + nhãn chữ loại giao dịch (chip), giữa = ghi chú/mã phiếu (nếu có) và tên tài khoản (khi xem "Tất cả"), phải = số tiền có dấu và, **chỉ khi xem một tài khoản**, dòng phụ "Số dư sau: ...". Khi xem "Tất cả tài khoản" không hiện "Số dư sau" (số dư chạy theo từng tài khoản, trộn lẫn dễ gây hiểu nhầm).

| Loại dòng | Nhãn chữ | Màu (token) |
|---|---|---|
| Phiếu thu khác (`OTHER_INCOME`/`INCOME_IN`, dấu +) | "THU" | `Success` |
| Phiếu chi (`EXPENSE`/`EXPENSE_OUT`, dấu −) | "CHI" | số tiền `onSurface`, nhãn trung tính |
| Dòng đối ứng hủy phiếu (`ref_type = EXPENSE_VOID`) | "HỦY PHIẾU" (chi tiết: "Đối ứng hủy phiếu chi/thu") | `Warning` |
| Các loại khác (bán hàng, nhập hàng, trả nợ NCC, trả hàng, chuyển vào/ra, điều chỉnh, số dư đầu) | nhãn tiếng Việt theo bản ánh xạ của M1 (`m1_acc_txn_*`) | theo dấu: vào `Success`, ra `onSurface` (không đỏ, nhất quán mục 2.6) |
| Loại lạ | nhãn "Giao dịch khác" + dấu theo chiều | trung tính |

Dòng có `expense_code`: chạm mở S3 (chỉ khi người dùng có `cashbook.write`, luôn đúng ở S6). Dòng khác không chạm được. Dòng chạm >= 56dp.

### 8.4. Vùng chạm và focus
Back 48 → ô chọn tài khoản 56 → chip kỳ (>= 48) → "Theo loại giao dịch" 48 → dòng sổ có mã phiếu. Không có ô nhập chữ.

### 8.5. Bốn trạng thái

| Trạng thái | Hiển thị |
|---|---|
| Đang tải | Khung xương: 4 thẻ + 6 dòng. Ô chọn và chip kỳ vẫn hiện nhưng khóa; mọi số cũ bị thay bằng khung xương |
| Rỗng (kỳ không có dòng) | **Bốn thẻ vẫn hiện** (tồn đầu = tồn cuối, thu và chi bằng 0); danh sách hiện biểu tượng + `m9_rpt_empty_title` + nút "Đổi kỳ" (mở bảng kỳ) |
| Lỗi | `ErrorState` + "Thử lại", **thay cả thẻ và danh sách** (không giữ số lần trước). Lỗi tải tiếp: hàng cuối "Không tải thêm được · Thử lại", giữ các dòng đã tải |
| Thành công | Không có thao tác ghi; làm mới khi quay lại màn (`ON_RESUME`) và khi đổi tài khoản/kỳ |

### 8.6. Lỗi máy chủ
`VALIDATION_FAILED` (`from`/`to` sai; UI đã ràng buộc nên hiếm): lỗi dưới ô "Đến ngày", đặt lại kỳ mặc định. `NOT_FOUND` (tài khoản không còn): Snackbar, đặt lại "Tất cả tài khoản". `PERMISSION_DENIED`: màn không có quyền (8.1). Mất mạng: trạng thái Lỗi.

### 8.7. Ánh xạ
BR-M9-34, 35, 36, 37, 38, 39, 40; AC-M9-76..91, 107; D-4, D-5, D-8; UI-M9-46..54; bài học M7/M8: STAFF thấy số dư.

---

## 9. Bảng mã lỗi → vị trí tổng hợp

| Mã | S2 Form | S4 Hộp hủy | S5 Danh mục | S1/S3/S6 |
|---|---|---|---|---|
| `VALIDATION_FAILED` | dưới ô theo `fields` | dưới ô Lý do | dưới ô Tên | S1/S6: đặt lại lọc, Snackbar |
| `EXPENSE_AMOUNT_INVALID` | dưới Số tiền | — | — | — |
| `REPORT_RANGE_TOO_LARGE` (400, `details.max_days`) | — | — | — | S6: dưới ô "Đến ngày" (`m9_rpt_period_err_range`), giữ kỳ cũ |
| `EXPENSE_TIME_OUT_OF_RANGE` | dưới Thời điểm | — | — | — |
| `EXPENSE_CATEGORY_INACTIVE` | dưới Danh mục | — | — | — |
| `ACCOUNT_CLOSED` | dưới Tài khoản | khối lỗi trong hộp + nút mờ | — | — |
| `ACCOUNT_BALANCE_INSUFFICIENT` | dưới Số tiền (không số) | khối lỗi trong hộp (không số) | — | — |
| `EXPENSE_ALREADY_VOIDED` | — | tải lại chi tiết, coi là thành công nếu mình hủy | — | S3: tải lại |
| `EXPENSE_CATEGORY_NAME_ALREADY_USED` | — | — | dưới Tên | — |
| `DUPLICATE_REQUEST` | khối lỗi form + sinh id mới | — | — | — |
| `STATE_CONFLICT` | — | khối lỗi trong hộp | — | — |
| `NOT_FOUND` | khối lỗi form, làm mới danh sách | đóng hộp, S3 "Không tìm thấy" | đóng bảng, làm mới | S3: "Không tìm thấy"; S6: đặt lại tài khoản |
| `PERMISSION_DENIED` | Snackbar, thoát | đóng hộp, Snackbar, nút biến mất | Snackbar/thoát | Màn "Bạn không có quyền" |
| `SUBSCRIPTION_READ_ONLY` | biểu ngữ + Lưu mờ | đóng hộp, biểu ngữ | biểu ngữ + nút mờ | biểu ngữ |
| `AUTH_TOKEN_*` | về đăng nhập (UI-10) | như S2 | như S2 | như S2 |
| `AUTH_MUST_CHANGE_PASSWORD` | về đổi mật khẩu (UI-11) | — | — | — |
| Lỗi mạng | khối lỗi gửi (4.5) | khối lỗi trong hộp | khối lỗi trong bảng | Lỗi + "Thử lại" |
| `INTERNAL_ERROR`, lạ | khối lỗi form + "Thử lại" | khối lỗi trong hộp | khối lỗi trong bảng | Lỗi + "Thử lại" |

Logic dựa vào `error.code`, không so chuỗi thông báo (AGENT_FRONTEND 8.2). Thông báo hiển thị lấy từ khóa `strings.xml` theo mã, không dùng `message` của máy chủ cho các mã có liên quan số dư (để chắc chắn không lộ số); mã khác có thể dùng `message` tiếng Việt khi không có khóa riêng.

---

## 10. Chuỗi tiếng Việt cần có (`res/values/strings_m9.xml`, tiền tố `m9_`)

Dùng lại khóa sẵn có khi trùng nghĩa: `m1_retry` ("Thử lại"), `m1_btn_cancel` ("Hủy"), `m4_date_pick_confirm` ("Chọn"). Dấu `%` viết `%%`; dấu `&` viết `&amp;`; dấu nháy kép trong chuỗi viết `\"`.

### 10.1. Điều hướng, chung (`m9_nav_`, `m9_common_`, `m9_banner_`)

| Khóa | Nội dung |
|---|---|
| `m9_more_section` | Thu chi & Sổ quỹ |
| `m9_more_quick_expense` | Chi tiền |
| `m9_more_quick_income` | Thu tiền |
| `m9_more_list_title` | Phiếu thu chi |
| `m9_more_list_desc` | Xem và lọc phiếu chi, phiếu thu khác |
| `m9_more_report_title` | Báo cáo sổ quỹ |
| `m9_more_report_desc` | Tồn đầu, thu, chi, tồn cuối theo kỳ |
| `m9_more_categories_title` | Danh mục thu chi |
| `m9_more_categories_desc` | Thêm, sửa, ngừng dùng danh mục |
| `m9_banner_read_only` | Gói dịch vụ đã hết hạn. Chỉ xem được, không lập, hủy hay sửa được. |
| `m9_banner_offline` | Cần có mạng để lập, hủy hoặc sửa. Bạn vẫn xem được dữ liệu đã tải. |
| `m9_no_permission_title` | Bạn không có quyền |
| `m9_no_permission_message` | Tài khoản của bạn chưa được cấp quyền dùng mục này. Hãy liên hệ chủ cửa hàng. |
| `m9_type_expense` | Chi |
| `m9_type_income` | Thu khác |
| `m9_doc_expense` | Phiếu chi |
| `m9_doc_income` | Phiếu thu khác |
| `m9_status_active` | ĐÃ GHI |
| `m9_status_voided` | ĐÃ HỦY |
| `m9_day_today` | Hôm nay |
| `m9_day_yesterday` | Hôm qua |
| `m9_load_more_error` | Không tải thêm được |
| `m9_back_desc` | Quay lại |

### 10.2. Danh sách phiếu (`m9_list_`)

| Khóa | Nội dung |
|---|---|
| `m9_list_title` | Thu chi |
| `m9_list_subtitle` | Phiếu chi và phiếu thu khác |
| `m9_list_btn_expense` | Chi tiền |
| `m9_list_btn_income` | Thu tiền |
| `m9_list_shortcut_report` | Báo cáo sổ quỹ |
| `m9_list_shortcut_categories` | Danh mục |
| `m9_list_summary_expense` | Tổng chi |
| `m9_list_summary_income` | Tổng thu |
| `m9_list_summary_net` | Chênh lệch |
| `m9_list_summary_note` | Không tính phiếu đã hủy |
| `m9_list_summary_count` | %1$d phiếu |
| `m9_list_filter_all` | Tất cả |
| `m9_list_filter_period` | Thời gian |
| `m9_list_filter_category` | Danh mục |
| `m9_list_filter_account` | Tài khoản |
| `m9_list_filter_clear` | Xóa bộ lọc |
| `m9_list_all_categories` | Tất cả danh mục |
| `m9_list_all_accounts` | Tất cả tài khoản |
| `m9_list_inactive_suffix` | Ngừng dùng |
| `m9_list_closed_suffix` | Đã đóng |
| `m9_list_period_today` | Hôm nay |
| `m9_list_period_7d` | 7 ngày qua |
| `m9_list_period_this_month` | Tháng này |
| `m9_list_period_last_month` | Tháng trước |
| `m9_list_period_all` | Tất cả thời gian |
| `m9_list_period_custom` | Chọn khoảng ngày |
| `m9_list_period_from` | Từ ngày |
| `m9_list_period_to` | Đến ngày |
| `m9_list_period_apply` | Áp dụng |
| `m9_list_period_err_order` | Ngày kết thúc không được trước ngày bắt đầu |
| `m9_list_row_desc` | %1$s, %2$s, %3$s (mô tả cho trình đọc màn hình: loại, danh mục, số tiền) |
| `m9_list_empty_title` | Chưa có phiếu thu chi |
| `m9_list_empty_message` | Ghi khoản chi như tiền điện, mặt bằng hoặc khoản thu khác để theo dõi sổ quỹ. |
| `m9_list_empty_manage_categories` | Quản lý danh mục |
| `m9_list_empty_filter_title` | Không có phiếu phù hợp bộ lọc |
| `m9_list_load_error` | Không tải được danh sách phiếu. |
| `m9_list_footer_count` | Đã hiển thị %1$d/%2$d phiếu |
| `m9_list_posted_ok` | Đã ghi phiếu %1$s · %2$s |
| `m9_list_action_view` | Xem |

### 10.3. Form lập phiếu (`m9_form_`)

| Khóa | Nội dung |
|---|---|
| `m9_form_title_expense` | Lập phiếu chi |
| `m9_form_title_income` | Lập phiếu thu |
| `m9_form_amount_label` | Số tiền |
| `m9_form_amount_hint` | 0 |
| `m9_form_amount_suffix` | đ |
| `m9_form_amount_helper` | Tối đa 10.000.000.000.000 đ |
| `m9_form_amount_err_max` | Số tiền tối đa là 10.000.000.000.000 đ |
| `m9_form_category_label` | Danh mục |
| `m9_form_category_placeholder` | Chọn danh mục |
| `m9_form_account_label` | Tài khoản |
| `m9_form_account_placeholder` | Chọn tài khoản |
| `m9_form_time_label` | Thời điểm |
| `m9_form_time_now` | Bây giờ |
| `m9_form_time_reset` | Đặt lại Bây giờ |
| `m9_form_time_helper` | Chọn trong 30 ngày gần nhất |
| `m9_form_time_err_future` | Giờ không được ở tương lai |
| `m9_form_recipient_expense` | Người nhận tiền |
| `m9_form_recipient_income` | Người nộp tiền |
| `m9_form_optional_hint` | Không bắt buộc |
| `m9_form_note_label` | Ghi chú |
| `m9_form_note_hint` | Ví dụ: tiền điện tháng 10 |
| `m9_form_counter` | %1$d/%2$d |
| `m9_form_save_expense` | Lưu phiếu chi |
| `m9_form_save_income` | Lưu phiếu thu |
| `m9_form_need_amount` | Nhập số tiền để tiếp tục |
| `m9_form_need_category` | Chọn danh mục để tiếp tục |
| `m9_form_need_account` | Chọn tài khoản để tiếp tục |
| `m9_form_sheet_category_title` | Chọn danh mục |
| `m9_form_sheet_account_title` | Chọn tài khoản |
| `m9_form_category_empty_expense` | Chưa có danh mục chi nào. Hãy tạo danh mục để lập phiếu. |
| `m9_form_category_empty_income` | Chưa có danh mục thu khác nào. Hãy tạo danh mục để lập phiếu. |
| `m9_form_category_create_cta` | Tạo danh mục |
| `m9_form_account_empty` | Chưa có tài khoản đang hoạt động. |
| `m9_form_account_empty_admin_hint` | Tạo tài khoản ở mục Tài khoản & Sổ quỹ. |
| `m9_form_load_error` | Không tải được danh sách. |
| `m9_form_confirm_title_expense` | Xác nhận ghi phiếu chi? |
| `m9_form_confirm_title_income` | Xác nhận ghi phiếu thu? |
| `m9_form_confirm_category` | Danh mục |
| `m9_form_confirm_account` | Tài khoản |
| `m9_form_confirm_time` | Thời điểm |
| `m9_form_confirm_back` | Quay lại sửa |
| `m9_form_confirm_ok_expense` | Ghi phiếu chi |
| `m9_form_confirm_ok_income` | Ghi phiếu thu |
| `m9_form_unsaved_title` | Bỏ phiếu đang nhập? |
| `m9_form_unsaved_message` | Dữ liệu đã nhập sẽ mất. |
| `m9_form_unsaved_keep` | Tiếp tục nhập |
| `m9_form_unsaved_discard` | Bỏ phiếu |
| `m9_form_net_error_title` | Mất kết nối khi gửi |
| `m9_form_net_error_message` | Chưa rõ phiếu đã được ghi chưa. Bấm Thử lại để gửi lại, hệ thống không ghi trùng. |
| `m9_form_net_retry` | Thử lại |
| `m9_form_net_edit` | Sửa nội dung |
| `m9_form_checking` | Đang kiểm tra phiếu… |
| `m9_form_err_balance` | Tài khoản không đủ số dư. |
| `m9_form_err_amount_invalid` | Số tiền không hợp lệ. Nhập từ 1 đến 10.000.000.000.000 đ. |
| `m9_form_err_time_range` | Thời điểm phải trong 30 ngày gần nhất và không ở tương lai. |
| `m9_form_err_category_inactive` | Danh mục này đã ngừng dùng. Hãy chọn danh mục khác. |
| `m9_form_err_account_closed` | Tài khoản này đã đóng hoặc ngừng dùng. Hãy chọn tài khoản khác. |
| `m9_form_err_not_found` | Danh mục hoặc tài khoản không còn tồn tại. Danh sách đã được làm mới. |
| `m9_form_err_duplicate` | Phiếu này đã được ghi với nội dung khác. Hãy kiểm tra danh sách phiếu. |
| `m9_form_err_duplicate_action` | Xem danh sách phiếu |
| `m9_form_err_validation_generic` | Dữ liệu chưa hợp lệ. Hãy kiểm tra các ô được đánh dấu. |
| `m9_form_err_generic` | Chưa ghi được phiếu. Hãy thử lại. |

### 10.4. Chi tiết phiếu (`m9_detail_`)

| Khóa | Nội dung |
|---|---|
| `m9_detail_title` | Chi tiết phiếu |
| `m9_detail_field_category` | Danh mục |
| `m9_detail_field_account` | Tài khoản |
| `m9_detail_field_time` | Thời điểm trên phiếu |
| `m9_detail_field_posted` | Ghi sổ lúc |
| `m9_detail_field_creator` | Người lập |
| `m9_detail_field_note` | Ghi chú |
| `m9_detail_field_tax` | Chi phí được trừ thuế |
| `m9_detail_yes` | Có |
| `m9_detail_no` | Không |
| `m9_detail_voided_title` | Phiếu đã hủy |
| `m9_detail_voided_reason` | Lý do hủy |
| `m9_detail_voided_by` | Người hủy |
| `m9_detail_voided_at` | Hủy lúc |
| `m9_detail_ledger_title` | Dòng sổ quỹ |
| `m9_detail_ledger_original` | Ghi sổ phiếu |
| `m9_detail_ledger_reversal` | Đối ứng hủy phiếu |
| `m9_detail_btn_void` | Hủy phiếu |
| `m9_detail_helper_void_readonly` | Gói đã hết hạn nên chưa hủy phiếu được. |
| `m9_detail_helper_void_offline` | Cần có mạng để hủy phiếu. |
| `m9_detail_not_found` | Không tìm thấy phiếu này. |
| `m9_detail_back_to_list` | Quay lại danh sách |
| `m9_detail_load_error` | Không tải được phiếu. |
| `m9_detail_voided_ok` | Đã hủy phiếu %1$s |
| `m9_detail_already_voided_other` | Phiếu này đã được người khác hủy. |

### 10.5. Hộp hủy phiếu (`m9_void_`)

| Khóa | Nội dung |
|---|---|
| `m9_void_title` | Hủy phiếu %1$s? |
| `m9_void_message_expense` | Phiếu chuyển sang Đã hủy và không khôi phục được. Tài khoản %1$s được cộng lại %2$s. |
| `m9_void_message_income` | Phiếu chuyển sang Đã hủy và không khôi phục được. Tài khoản %1$s bị trừ đi %2$s. |
| `m9_void_reason_label` | Lý do hủy |
| `m9_void_reason_hint` | Ví dụ: nhập nhầm số tiền |
| `m9_void_reason_err_required` | Nhập lý do hủy |
| `m9_void_confirm` | Hủy phiếu |
| `m9_void_keep` | Giữ phiếu |
| `m9_void_err_balance` | Không hủy được: tài khoản không đủ số dư để hoàn lại khoản thu này. |
| `m9_void_err_closed` | Không hủy được: tài khoản của phiếu đã đóng. |
| `m9_void_err_conflict` | Phiếu này không có dòng ghi sổ gốc nên không hủy được. Hãy liên hệ hỗ trợ. |
| `m9_void_err_network` | Mất kết nối. Chưa rõ phiếu đã được hủy chưa. |
| `m9_void_retry` | Thử lại |

### 10.6. Danh mục (`m9_cat_`)

| Khóa | Nội dung |
|---|---|
| `m9_cat_title` | Danh mục thu chi |
| `m9_cat_tab_expense` | Chi |
| `m9_cat_tab_income` | Thu khác |
| `m9_cat_filter_active` | Đang dùng |
| `m9_cat_filter_inactive` | Ngừng dùng |
| `m9_cat_status_active` | ĐANG DÙNG |
| `m9_cat_status_inactive` | NGỪNG DÙNG |
| `m9_cat_tax_yes` | Được trừ thuế |
| `m9_cat_tax_no` | Không trừ thuế |
| `m9_cat_fab_add` | Thêm danh mục |
| `m9_cat_sheet_add_title` | Thêm danh mục |
| `m9_cat_sheet_edit_title` | Sửa danh mục |
| `m9_cat_field_type` | Loại |
| `m9_cat_type_fixed_helper` | Loại không đổi được sau khi tạo. |
| `m9_cat_field_name` | Tên danh mục |
| `m9_cat_name_hint` | Ví dụ: Tiền điện |
| `m9_cat_name_err_required` | Nhập tên danh mục |
| `m9_cat_name_err_duplicate` | Đã có danh mục tên này (có thể đang ở mục Ngừng dùng). Hãy đặt tên khác. |
| `m9_cat_switch_tax` | Chi phí được trừ thuế |
| `m9_cat_switch_tax_helper` | Chỉ áp dụng cho phiếu lập từ lúc lưu; phiếu đã lập giữ nguyên. |
| `m9_cat_save` | Lưu |
| `m9_cat_deactivate` | Ngừng dùng danh mục |
| `m9_cat_reactivate` | Dùng lại danh mục |
| `m9_cat_deactivate_title` | Ngừng dùng \"%1$s\"? |
| `m9_cat_deactivate_message` | Phiếu cũ giữ nguyên. Danh mục không còn chọn được cho phiếu mới, bạn có thể dùng lại sau. |
| `m9_cat_deactivate_ok` | Ngừng dùng |
| `m9_cat_deactivate_keep` | Giữ nguyên |
| `m9_cat_empty_expense_title` | Chưa có danh mục chi |
| `m9_cat_empty_income_title` | Chưa có danh mục thu khác |
| `m9_cat_empty_message` | Tạo danh mục như Tiền điện, Mặt bằng, Lương để lập phiếu. |
| `m9_cat_empty_cta_expense` | Tạo danh mục chi |
| `m9_cat_empty_cta_income` | Tạo danh mục thu khác |
| `m9_cat_empty_inactive` | Không có danh mục nào ngừng dùng |
| `m9_cat_load_error` | Không tải được danh mục. |
| `m9_cat_added_ok` | Đã thêm danh mục \"%1$s\" |
| `m9_cat_saved_ok` | Đã lưu danh mục |
| `m9_cat_deactivated_ok` | Đã ngừng dùng \"%1$s\" |
| `m9_cat_reactivated_ok` | Đã dùng lại \"%1$s\" |
| `m9_cat_not_found` | Danh mục không còn tồn tại. |

### 10.6a. Chuỗi mô tả loại giao dịch cho sổ quỹ và chi tiết (`m9_txn_`)

| Khóa | Nội dung |
|---|---|
| `m9_txn_expense` | Chi |
| `m9_txn_income` | Thu khác |
| `m9_txn_reversal` | Đối ứng hủy phiếu |
| `m9_txn_other` | Giao dịch khác |
| `m9_txn_badge_in` | THU |
| `m9_txn_badge_out` | CHI |
| `m9_txn_badge_void` | HỦY PHIẾU |

### 10.7. Báo cáo sổ quỹ (`m9_rpt_`)

| Khóa | Nội dung |
|---|---|
| `m9_rpt_title` | Báo cáo sổ quỹ |
| `m9_rpt_account_label` | Tài khoản |
| `m9_rpt_account_all` | Tất cả tài khoản |
| `m9_rpt_account_inactive_suffix` | Ngừng dùng |
| `m9_rpt_account_closed_suffix` | Đã đóng |
| `m9_rpt_period_today` | Hôm nay |
| `m9_rpt_period_this_month` | Tháng này |
| `m9_rpt_period_last_month` | Tháng trước |
| `m9_rpt_period_custom` | Tùy chọn |
| `m9_rpt_period_from` | Từ ngày |
| `m9_rpt_period_to` | Đến ngày |
| `m9_rpt_period_apply` | Áp dụng |
| `m9_rpt_period_err_order` | Ngày kết thúc không được trước ngày bắt đầu |
| `m9_rpt_period_err_range` | Kỳ báo cáo tối đa 366 ngày |
| `m9_rpt_card_opening` | Tồn đầu kỳ |
| `m9_rpt_card_in` | Tổng thu |
| `m9_rpt_card_out` | Tổng chi |
| `m9_rpt_card_closing` | Tồn cuối kỳ |
| `m9_rpt_note_posting` | Sổ quỹ tính theo ngày ghi sổ, không theo ngày ghi trên phiếu. |
| `m9_rpt_note_transfer` | Khi xem tất cả tài khoản, chuyển quỹ giữa các tài khoản được tính cả ở thu và chi. |
| `m9_rpt_breakdown_title` | Theo loại giao dịch |
| `m9_rpt_lines_title` | Các dòng sổ (%1$d) |
| `m9_rpt_line_balance_after` | Số dư sau: %1$s |
| `m9_rpt_line_account` | Tài khoản: %1$s |
| `m9_rpt_empty_title` | Không có giao dịch trong kỳ này |
| `m9_rpt_empty_message` | Hãy chọn kỳ khác hoặc tài khoản khác. |
| `m9_rpt_empty_action` | Đổi kỳ |
| `m9_rpt_load_error` | Không tải được báo cáo. |
| `m9_rpt_no_permission` | Bạn không có quyền xem báo cáo sổ quỹ. |
| `m9_rpt_account_not_found` | Tài khoản không còn tồn tại. Đã chuyển về tất cả tài khoản. |

---

## 11. Ánh xạ tổng hợp UI-xx (AGENT_FRONTEND 11.2) và đề xuất chưa duyệt

| UI | Áp dụng trong M9 |
|---|---|
| UI-01 | Mất mạng: Chi/Thu/Lưu/Hủy mờ, biểu ngữ cần mạng, xem được dữ liệu đã tải (mục 2.4) |
| UI-02 | Gửi lại cùng id sau lỗi mạng (4.5) |
| UI-05 | Không có nút ghi nợ (2.10) |
| UI-06 | STAFF: không thấy số dư; picker chỉ tên và loại; không báo cáo (1.3, 4.3, 5.1, 8.1) |
| UI-07 | MANAGER: thấy thu chi, báo cáo mọi tài khoản, không thấy "Hủy phiếu" (1.3) |
| UI-09 | Thuê bao hết hạn: biểu ngữ, nút ghi mờ, vẫn xem (2.4) |
| UI-10 | 401: về đăng nhập, Back không quay lại (1.2) |
| UI-11 | `mustChangePassword`: chặn mọi màn M9 (toàn cục) |
| UI-18 | Xoay màn hình giữ id và dữ liệu (2.8) |

### Đề xuất, chưa duyệt (chưa nằm trong đặc tả; không làm nếu chủ dự án không duyệt)
1. (Đã chốt C-1: không thêm tab thanh dưới; mục này không còn là đề xuất.)
2. Đổi nhãn mục cũ "Tài khoản & Sổ quỹ" (M1) thành "Tài khoản & Quỹ tiền" để khỏi trùng chữ "Sổ quỹ" với mục "Báo cáo sổ quỹ" của M9.
3. Nút "Lập lại phiếu này" ở chi tiết phiếu đã hủy, điền sẵn form (RM 6.9 mục 7.3 mô tả "hủy phiếu và lập lại").
4. Bộ lọc "Trạng thái phiếu" (Hiệu lực/Đã hủy) ở S1 (BA đề xuất thêm tham số `status`).
5. Nút nhảy tới dòng cuối ở báo cáo (danh sách tăng dần nên dòng mới nhất nằm cuối).
6. Ô tìm kiếm trong bảng chọn danh mục khi có hơn 8 danh mục.
7. Số lần dùng gần đây (danh mục thường dùng lên đầu) trong bảng chọn danh mục.

---

## 12. Phụ thuộc cho Architect/Dev và việc cần sửa hiện trạng

1. Phiên mang `subscription.read_only` (từ `/auth/me`) và cờ chỉ đọc dùng chung; biểu ngữ chỉ đọc (mục 2.4). Nhận `403 SUBSCRIPTION_READ_ONLY` bất ngờ thì làm mới `/auth/me`.
2. Phiên mang `can_view_balances` từ `/auth/me`; hàm đọc duy nhất trong `PermissionChecker`; thêm `AppFeature` cho thu chi và báo cáo (mục 1.3). **F2 (Dev): sửa M1** — ẩn hàng "Tài khoản & Sổ quỹ" và màn tài khoản khi không `can_view_balances` [ĐÃ CHỐT C-3]; các API số dư M1 trả `403` cho người đó (ADR 9.2); `AccountViewModel.canView` đổi theo; màn lịch sử tài khoản đồng bộ màu chi trung tính (C-7).
3. Bộ chọn ngày/giờ có giới hạn khoảng chọn theo giờ Việt Nam (mục 2.7, 4.3); mở rộng `AppDateField` hoặc tạo mới.
4. `PillChip`: vùng chạm thật >= 48dp (mục 2.3).
5. API: `summary` trong `GET /expenses` (C-5; Architect đang cập nhật ADR, chưa có thì ẩn thẻ); `GET /cashbook/account-options` (C-14, đã có trong ADR E4); `403` thật cho STAFF ở báo cáo (C-2, ADR E9); mã phiếu `PT` (D-7); cờ thuế trong chi tiết phiếu: ADR hiện trả `category.is_tax_deductible` (cờ hiện tại của danh mục); theo Q-24 giá trị đúng là cờ tại thời điểm lập phiếu, nên **chỉ hiện dòng "Chi phí được trừ thuế" khi API trả cờ của phiếu** (tên trường theo ADR sau khi Architect chốt Q-24), không hiện cờ hiện tại của danh mục.
6. Ánh xạ loại giao dịch: hỗ trợ cả `EXPENSE`/`OTHER_INCOME` (DB) và `EXPENSE_OUT`/`INCOME_IN` (mã nguồn hiện tại) cho tới khi Architect thống nhất (BA M-05); màu lấy từ token, không hex.
7. Gắn `testTag` hoặc ngữ nghĩa cho trạng thái đang tải (`m9_skeleton`, `m9_loading`) để QA thấy được trong cây giao diện.
8. Kiểm hàng "Tài khoản & Sổ quỹ" với STAFF có `cashbook.write`: phải bị ẩn (C-3, UI-M9-04).

---

## 13. Kịch bản QA giao diện (UI-M9-xx)

Cách đo chung: vùng chạm đo `bounds` phần tử chạm được; "đường vào" đếm số lần chạm từ màn chính; kiểm cả chế độ sáng, tối, cỡ chữ hệ thống 130% và 200%. Cột "Máy" ghi vai trò dùng.

| Mã | Màn | Vai trò | Kịch bản | Kỳ vọng | Tham chiếu |
|---|---|---|---|---|---|
| UI-M9-01 | Điều hướng | ADMIN | Từ màn chính: Thêm → từng hàng của nhóm "Thu chi & Sổ quỹ" | 5 hàng; S1, S2 Chi, S2 Thu, S6, S5 đều mở được trong đúng 2 chạm; mỗi hàng có `onClick` thật | AC-M9-92; M7-BUG-01 |
| UI-M9-02 | Điều hướng | MANAGER | Như trên; mở chi tiết phiếu `ACTIVE` | 5 hàng, 2 chạm; chi tiết không có nút "Hủy phiếu" | AC-M9-93; UI-07 |
| UI-M9-03 | Điều hướng | STAFF không cờ | Duyệt thanh dưới, Thêm, Tổng quan; mở liên kết sâu | Không có nhóm/hàng M9; liên kết sâu: màn "Bạn không có quyền", log không có request M9 | AC-M9-94; UI-06 |
| UI-M9-04 | Điều hướng | STAFF + `cashbook.write` | Mở Thêm; mở "Tài khoản & Sổ quỹ" | Nhóm có 4 hàng, **không có "Báo cáo sổ quỹ"**; hàng "Tài khoản & Sổ quỹ" **bị ẩn**; không có số dư ở bất kỳ màn nào; mở trực tiếp màn tài khoản/báo cáo bằng liên kết sâu nhận `403` | AC-M9-95; D-5; M8-BUG-02 |
| UI-M9-05 | Điều hướng | mọi vai trò | Back từ S1, S5, S6, S3; Back sau đăng xuất | Về Thêm / nơi gọi; sau đăng xuất không quay lại M9 | UI-10 |
| UI-M9-06 | Điều hướng | MANAGER | ADMIN thu hồi `cashbook.write` khi MANAGER đang mở form; bấm Lưu | `401 AUTH_TOKEN_REVOKED`: về đăng nhập, không có phiếu | AC-M9-108; UI-10 |
| UI-M9-07 | S1 | ADMIN | Mở danh sách lúc tải chậm | Khung xương hiện (có `m9_skeleton` trong cây giao diện) | AC-M9-110 (BLOCKED trên emulator → kiểm tay nếu cần) |
| UI-M9-08 | S1 | ADMIN | Cửa hàng chưa có phiếu | Rỗng: tiêu đề, câu hướng dẫn, nút "Chi tiền", "Thu tiền"; thanh đáy ẩn; có "Quản lý danh mục" | AC-M9-110; D-6 |
| UI-M9-09 | S1 | ADMIN | Đo vùng chạm của chip Thời gian, Danh mục, Tài khoản và các mục phân đoạn | Mọi vùng chạm >= 48dp (cao và rộng); khoảng cách chip 8dp | bài học M7 |
| UI-M9-10 | S1 | ADMIN | Lọc loại, thời gian (mọi lối tắt), danh mục, tài khoản; "Xóa bộ lọc" | Kết quả đúng; "Chọn khoảng ngày": "Đến" không trước "Từ"; ngày tương lai bị tắt; không chọn được năm vô lý | AC-M9-51, 52, 53 |
| UI-M9-11 | S1 | ADMIN | Cuộn 120 phiếu | Trang 50/50/20, không lặp, chân "Đã hiển thị n/120 phiếu"; xoay giữa chừng giữ vị trí | AC-M9-54 |
| UI-M9-12 | S1 | ADMIN | Có phiếu đã hủy và lọc thay đổi | Thẻ tổng không tính phiếu hủy và đổi theo bộ lọc (nếu API có tổng); không có số tự cộng từ trang đã tải | BR-M9-31 [PHỤ THUỘC] |
| UI-M9-13 | S1 | ADMIN | Phiếu `VOIDED` trong danh sách | Chip "ĐÃ HỦY" chữ đỏ + số tiền gạch ngang; có dấu +/− và nhãn Chi/Thu | AC-M9-55 |
| UI-M9-14 | S1 | ADMIN | Tắt backend khi mở; khi cuộn tải tiếp | Lỗi trang đầu: khối lỗi + "Thử lại" ≥ 48dp; lỗi tải tiếp: hàng cuối "Thử lại", giữ phiếu đã tải | AC-M9-110; UI-RET-08 |
| UI-M9-15 | S2 | ADMIN | Nhập số tiền: gõ 1500000, dán "1.500.000 đ", dán "abc", gõ "-5", "1,5", 15 chữ số, 99.999.999.999.999 | Hiện `1.500.000`; chỉ giữ chữ số; không dấu âm, không thập phân; dừng ở 14 chữ số; vượt trần: lỗi dưới ô và Lưu mờ; 0/rỗng: Lưu mờ | AC-M9-96 |
| UI-M9-16 | S2 | ADMIN | Người nhận 255 ký tự, dán emoji và ký tự `<>`; ghi chú 1000 | Giới hạn độ dài ngay khi gõ; ký tự không hợp lý bị loại; cắt khoảng trắng khi gửi | mục 2.7 |
| UI-M9-17 | S2 | ADMIN | Cửa hàng chưa có danh mục `EXPENSE`; chạm "Tạo danh mục"; lưu; quay lại | Khối rỗng + CTA; mở S5 với bảng thêm đúng loại; quay lại thì danh mục mới đã được chọn | AC-M9-103; D-6 |
| UI-M9-18 | S2 | ADMIN, MANAGER, STAFF+cờ | Mở bảng chọn tài khoản | Mỗi hàng chỉ có tên và loại; không số dư ở bất kỳ vai trò nào; chỉ tài khoản `ACTIVE`; log STAFF không có `GET /accounts` | AC-M9-102; UI-RET-03/04 |
| UI-M9-19 | S2 | ADMIN | Mở bộ chọn thời điểm; thử ngày −31, hôm nay, ngày mai; chọn giờ lớn hơn hiện tại | Ngày ngoài [hôm nay−30, hôm nay] bị tắt; giờ tương lai bị chặn; "Bây giờ" không gửi `expense_time`; chọn trong < 5 phút coi như "Bây giờ" | AC-M9-104; D-2 |
| UI-M9-20 | S2 | ADMIN | Điền đủ, bấm "Lưu phiếu chi" | Hộp xác nhận có loại, số tiền, danh mục, tài khoản, thời điểm; không số dư; "Quay lại sửa" ở phía an toàn; chạm ngoài hộp/Back đang gửi không đóng | UIRule; M8 bài học |
| UI-M9-21 | S2 | ADMIN | Chạm "Ghi phiếu" hai lần trong 300 ms | Đúng 1 request (đối chiếu log), 1 phiếu | AC-M9-97 |
| UI-M9-22 | S2 | ADMIN/MANAGER/STAFF+cờ | Chi vượt quỹ 1 đồng | Dưới ô Số tiền: "Tài khoản không đủ số dư." không có con số nào; tiêu điểm về ô Số tiền; dữ liệu giữ nguyên | AC-M9-101; D-3 |
| UI-M9-23 | S2 | ADMIN | Gây `EXPENSE_CATEGORY_INACTIVE` (ngừng danh mục ở máy khác), `ACCOUNT_CLOSED`, `EXPENSE_TIME_OUT_OF_RANGE`, `EXPENSE_AMOUNT_INVALID`, `NOT_FOUND` | Mỗi lỗi hiện đúng vị trí ở bảng 4.7 (không dồn hết vào Snackbar); tiêu điểm vào ô lỗi; dữ liệu còn nguyên | mục 4.7; bài học "lỗi nằm không đúng chỗ" |
| UI-M9-24 | S2 | ADMIN | Tắt mạng trước khi bấm; bật mạng; làm lại. Tắt mạng sau khi gửi (BLOCKED nếu cần chặn đúng lúc) | Trước: Lưu mờ + biểu ngữ, dữ liệu giữ. Sau: khối lỗi gửi, "Thử lại" gửi **cùng id** ra đúng 1 phiếu; "Sửa nội dung" kiểm `GET /expenses/{id}` | AC-M9-99, 100; UI-02 |
| UI-M9-25 | S2 | ADMIN | Xoay màn hình ở mỗi giai đoạn: đang nhập, bảng chọn mở, hộp xác nhận mở, đang gửi | Giữ số tiền, danh mục, tài khoản, thời điểm, ghi chú, id; không phiếu thừa | AC-M9-98; UI-18 |
| UI-M9-26 | S2 | ADMIN | Lưu thành công | Về S1, Snackbar "Đã ghi phiếu chi PC… · số tiền" có "Xem"; phiếu thu mang mã `PT…`; gửi lại cùng id (200) hiển thị như thành công | AC-M9-16, 34; D-7 |
| UI-M9-27 | S2 | ADMIN | Thuê bao chỉ đọc; mất mạng; thiếu từng ô | Lưu mờ kèm dòng gợi ý đúng lý do đầu tiên; Chi/Thu ở S1 mờ + biểu ngữ | AC-M9-109 |
| UI-M9-28 | S2 | ADMIN | Nhập dở rồi Back; Back khi đang gửi | Hộp "Bỏ phiếu đang nhập?" với "Tiếp tục nhập" an toàn; đang gửi: Back bị bỏ qua | mục 4.2 |
| UI-M9-29 | S3 | ADMIN | Mở phiếu `ACTIVE` | Thấy nút "Hủy phiếu" (56dp); đủ trường; không hiện số dư; có "Ghi sổ lúc" | AC-M9-105 |
| UI-M9-30 | S3 | MANAGER, STAFF+cờ | Mở cùng phiếu | **Không có** nút "Hủy phiếu"; không số dư | AC-M9-63, 93 |
| UI-M9-31 | S3 | ADMIN | Mở phiếu `VOIDED` | Chip "ĐÃ HỦY"; khối lý do, người hủy, thời điểm; hai dòng sổ có nhãn gốc/đối ứng; không nút hủy | AC-M9-55, 105 |
| UI-M9-32 | S3 | ADMIN | Phiếu không tồn tại; tắt backend | "Không tìm thấy phiếu"; lỗi + "Thử lại" | AC-M9-56 |
| UI-M9-33 | S4 | ADMIN | Mở hộp hủy | Tiêu điểm vào ô Lý do; nút "Hủy phiếu" mờ khi rỗng hoặc chỉ khoảng trắng; "Giữ phiếu" là nút an toàn | AC-M9-105 |
| UI-M9-34 | S4 | ADMIN | Hủy phiếu chi hợp lệ | S3 đổi sang `VOIDED`, Snackbar, danh sách làm mới | AC-M9-59 |
| UI-M9-35 | S4 | ADMIN | Hủy phiếu thu khi quỹ thiếu | Lỗi **trong hộp**: "Không hủy được: tài khoản không đủ số dư..." không có con số; hộp vẫn mở, lý do còn | AC-M9-66; D-3 |
| UI-M9-36 | S4 | ADMIN | Hủy phiếu trên tài khoản `CLOSED` | Lỗi trong hộp, nút "Hủy phiếu" mờ, chỉ còn "Giữ phiếu" | AC-M9-68; D-9 |
| UI-M9-37 | S4 | ADMIN | Hủy hai lần / gửi lại sau mất kết nối (BLOCKED nếu cần chặn đúng lúc) | `409 EXPENSE_ALREADY_VOIDED`: tải lại, hiện `VOIDED` kèm người hủy là mình, không báo thất bại | AC-M9-106; BR-M9-42 |
| UI-M9-38 | S4 | ADMIN | Mọi lỗi khi hộp đang mở (số dư, đã đóng, mạng, `STATE_CONFLICT`) | Lỗi hiện **trong hộp**, không chỉ Snackbar (Snackbar nằm sau hộp) | mục 6.4; bài học M7/M8 |
| UI-M9-39 | S4 | ADMIN | Thuê bao chỉ đọc / mất mạng ở S3 | "Hủy phiếu" hiện nhưng mờ + dòng giải thích | AC-M9-109 |
| UI-M9-40 | S5 | ADMIN | Cửa hàng chưa có danh mục; chuyển "Chi"/"Thu khác" | Rỗng theo loại + nút "Tạo danh mục chi/thu khác"; mục "Ngừng dùng" rỗng không CTA | AC-M9-01; D-6 |
| UI-M9-41 | S5 | ADMIN | Thêm "Tiền điện"; thêm " tiền điện ", "TIỀN ĐIỆN"; bấm Lưu hai lần | Lần 2 trùng: lỗi dưới ô Tên, tiêu điểm vào Tên; bấm đúp chỉ gửi một lần | AC-M9-03, 13 [CHỜ Q-06] |
| UI-M9-42 | S5 | ADMIN | Sửa tên và công tắc thuế; xem ô Loại | Loại chỉ đọc; helper thuế hiện; công tắc chỉ cho loại chi | AC-M9-07 |
| UI-M9-43 | S5 | ADMIN | "Ngừng dùng danh mục" rồi "Dùng lại" | Có hộp xác nhận (nút an toàn "Giữ nguyên"); danh mục ngừng dùng không còn trong bảng chọn của S2 nhưng phiếu cũ vẫn hiện | AC-M9-08, 09 |
| UI-M9-44 | S5 | ADMIN | Tên 255 ký tự; dán ký tự lạ | Dừng ở 255; ký tự lạ bị loại | AC-M9-05 |
| UI-M9-45 | S5 | ADMIN | Thuê bao chỉ đọc / mất mạng | Nút thêm, CTA, Lưu, Ngừng dùng mờ + biểu ngữ; vẫn xem danh sách | AC-M9-14, 109 |
| UI-M9-46 | S6 | STAFF+cờ | Tìm đường vào báo cáo; liên kết sâu | Không có hàng/nút; liên kết sâu: "Bạn không có quyền xem báo cáo sổ quỹ", không có request | D-5 |
| UI-M9-47 | S6 | MANAGER | Mở báo cáo, "Tất cả tài khoản" | Thấy mọi tài khoản, bốn thẻ đủ; không có nút ghi nào; không nút xuất | AC-M9-86; D-4, D-8 |
| UI-M9-48 | S6 | ADMIN | Đổi kỳ: lối tắt, "Tùy chọn" | Mặc định "Tháng này"; "Đến" không trước "Từ"; ngày tương lai bị tắt; kỳ > 366 ngày không chọn được (lỗi dưới ô "Đến ngày"); ranh giới ngày theo giờ VN | AC-M9-77, 82 |
| UI-M9-49 | S6 | ADMIN | Đối chiếu bốn thẻ với phản hồi API; kỳ 1 ngày; kỳ có tài khoản mới | Giá trị đúng, định dạng `1.500.000 đ`; tồn đầu + thu − chi = tồn cuối | AC-M9-76, 107 |
| UI-M9-50 | S6 | ADMIN | Dòng thu, chi, hủy phiếu; chế độ một tài khoản và "Tất cả" | Nhãn chữ THU/CHI/HỦY PHIẾU kèm màu; "Số dư sau" chỉ ở chế độ một tài khoản; tên tài khoản hiện ở chế độ "Tất cả" | AC-M9-73, 91 |
| UI-M9-51 | S6 | ADMIN | Kỳ không có dòng; tắt backend sau khi đã tải | Rỗng: bốn thẻ vẫn hiện + nút "Đổi kỳ"; lỗi: khối lỗi thay cả thẻ, không còn số cũ | AC-M9-81, 107 |
| UI-M9-52 | S6 | ADMIN | Cuộn 120 dòng | 50/50/20, bốn thẻ không đổi giữa các trang | AC-M9-85 |
| UI-M9-53 | S6 | ADMIN | Chọn tài khoản `CLOSED` và `INACTIVE` | Có trong bảng chọn kèm hậu tố; báo cáo hiển thị | AC-M9-87 |
| UI-M9-54 | S6 | ADMIN | Chạm dòng có mã phiếu | Mở S3 của phiếu đó | UC-M9-05 |
| UI-M9-55 | Toàn M9 | mọi vai trò | Tìm trong mọi màn M9 | Không có "Ghi nợ", "Đồng bộ số dư", "Xuất", "Sửa phiếu", "Xóa phiếu/danh mục" | mục 2.10; D-8 |
| UI-M9-56 | Toàn M9 | ADMIN | Cỡ chữ 130% và 200%, chế độ tối | Số tiền không bị cắt, nút không che chữ, chip vẫn >= 48dp, tương phản đạt | mục 2.2; bài học M7 (font lớn) |
| UI-M9-57 | Toàn M9 | ADMIN | Thanh điều hướng cử chỉ và 3 nút; bàn phím mở ở S2 và hộp hủy | Thanh đáy không bị che; nút Lưu và hộp không bị bàn phím che | mục 2.1 |
| UI-M9-58 | Toàn M9 | ADMIN | Thuê bao `EXPIRED` (từ `/auth/me`, hoặc cờ cưỡng chế bật) | Biểu ngữ cố định trên S1, S2, S3, S5; nút Chi/Thu/Lưu/Hủy/Thêm danh mục mờ; xem và báo cáo vẫn dùng được. Thường BLOCKED trên emulator nếu cờ cưỡng chế tắt, gom lại cho người dùng kiểm tay | AC-M9-109; UI-09 |
| UI-M9-59 | Toàn M9 | ADMIN | Khả năng tiếp cận: trình đọc màn hình đi qua chip lọc, nút icon, thẻ phiếu | Chip đọc trạng thái "đã chọn"; icon có mô tả; thẻ phiếu đọc "loại, danh mục, số tiền" | mục 2.2 |

---

## 14. Câu hỏi mở và điểm cần chủ dự án quyết

| Mã | Câu hỏi | Giao | Đề xuất / ảnh hưởng giao diện |
|---|---|---|---|
| C-1 | Có thêm tab "Thu chi" trên thanh dưới cho MANAGER (và "Sổ quỹ" cho ADMIN) như RM 4.6 không? Thanh ADMIN đã đủ 5 mục | ĐÃ CHỐT 2026-10-28 | Không thêm tab; menu Thêm đạt 2 chạm cho mọi màn |
| C-2 | Xác nhận: STAFF + `cashbook.write` không có báo cáo sổ quỹ (D-5) kéo theo máy chủ trả `403` cho STAFF ở `GET /cashbook/report`; BA cập nhật BR-M9-04, 34, AC-M9-57, 89, 95 | Chủ dự án + Architect + BA | UI đã ẩn đường vào; thiếu `403` phía máy chủ thì chỉ là ẩn tạm |
| C-3 | Hàng "Tài khoản & Sổ quỹ" (M1) đang hiện cho STAFF có `cashbook.write` và `AccountViewModel.canView` cho vào; có số dư | ĐÃ CHỐT 2026-10-28 | Ẩn hàng và chặn màn khi không `can_view_balances`; sửa M1 trong F2 của Dev |
| C-4 | Gói/hết hạn: phiên chưa có trạng thái thuê bao, hiện chỉ có Snackbar sau `403`; cần biểu ngữ cố định ngay khi vào màn (AC-M9-109) | Architect + Dev | [PHỤ THUỘC] mục 12 |
| C-5 | Thẻ tổng ở S1 cần máy chủ trả tổng theo bộ lọc (loại phiếu `VOIDED`) | ĐÃ CHỐT 2026-10-28 | Có thẻ tổng từ `summary`; chưa có `summary` thì ẩn thẻ. Architect đang cập nhật ADR |
| C-6 | Bộ lọc mặc định của S1: "Tháng này" hay "Tất cả thời gian" | ĐÃ CHỐT 2026-10-28 | "Tháng này" |
| C-7 | Màu số tiền chi: trung tính (đề xuất, vì đỏ dành cho lỗi/xóa) hay đỏ (màn lịch sử tài khoản hiện dùng đỏ cho tiền ra) | ĐÃ CHỐT 2026-10-28 | Trung tính; Dev F2 đồng bộ màn lịch sử tài khoản |
| C-8 | Chọn thời điểm cách hiện tại < 5 phút coi như "Bây giờ" (không gửi `expense_time`) để tránh bị từ chối do lệch đồng hồ | ĐÃ CHỐT 2026-10-28 | Áp dụng |
| C-9 | Q-01 (`occurred_at` = giờ ghi sổ): giao diện hiện hai mốc ("Thời điểm trên phiếu" và "Ghi sổ lúc") và chú thích ở báo cáo. Nếu chọn phương án khác, bỏ chú thích và dòng "Ghi sổ lúc" | Chủ dự án + Architect | Phụ thuộc Q-01 |
| C-10 | Công tắc "Chi phí được trừ thuế": mặc định tắt khi thêm; ẩn với danh mục thu khác. Phần "áp dụng cho phiếu cũ" đã được DC-8 (spec v1.1) chốt là KHÔNG sửa ngược; helper đã đổi theo. Chi tiết phiếu hiện cờ tại thời điểm lập nếu API trả (Q-24, Architect) | Chủ dự án | Còn lại: mặc định tắt và ẩn với thu khác |
| C-11 | Độ dài tối thiểu của lý do hủy (1 như M3 hay 3 như M1); độ dài tối đa 500 | ĐÃ CHỐT 2026-10-28 | 1..500 ký tự (ADR D-06) |
| C-12 | Giới hạn độ dài kỳ báo cáo (Q-19) | ĐÃ CHỐT 2026-10-28 | Tối đa 366 ngày, `REPORT_RANGE_TOO_LARGE`; UI chặn chọn quá và có lỗi riêng |
| C-13 | Chạm dòng sổ có mã phiếu để mở chi tiết (S6 → S3) | Chủ dự án | Thuộc đường điều hướng trong M9, nhưng không có trong đặc tả; bỏ được nếu không duyệt |
| C-14 | Nguồn danh sách tài khoản không số dư cho STAFF (Q-04c) | ĐÃ CHỐT 2026-10-28 | `GET /cashbook/account-options` (ADR-M9-0001 D-09) |

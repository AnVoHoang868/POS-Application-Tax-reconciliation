# M11 — Hóa đơn điện tử và Sổ sách: Thiết kế giao diện (điện thoại Android, Material 3, Compose)

- Phiên bản: 1.0 (UI/UX, 2026-11-19). Spec mô tả, **không có mã Compose**; Dev-frontend triển khai.
- Nối tiếp `m11-tax-declaration-ui.md` (hành vi, quyền, mã lỗi) và `m11-visual-polish.md` (hình thức). Cùng token (`PosSpacing`, `PosRadius`, `PosSize`, `statusTone`), cùng component (`AppScreenScaffold`, `AppHero`, `AppSurfaceCard`, `AppStatusChip`, `AppBottomActionBar`, `AppDialog`, `ArtEmptyState`, `ArtErrorState`, `TaxAlertCard`, `TaxHeroAmountCard`, `TaxKeyValueRow`, `TaxStatTile`, `TaxBanners`, `TaxLoadErrorState`, `TaxShortcutRow`, `TaxNoPermission`, `VnDateField`, `PillChip` cao 48dp, `AppSegmentedControl`).
- Đầu vào đã đọc: hai spec thiết kế trên, `m11-spec.md` (mục 8, 16 điểm 7, 21, 26, 38, 45 đến 48, 51), ADR `adr-m11-0001` mục 7.3, 7.5, mã máy chủ `backend/app/modules/tax/api/{einvoice_controller,einvoice_schemas,books_controller,books_schemas,schemas}.py`, `einvoice/{queries,service,codes}.py`, `books/{registry,codes}.py`, và mã Android hiện có (`TaxApiService`, `TaxExportSharer`, `ScreenDestination`, `MoreMenuEntries`, `TaxOverviewScreen`, `TaxOverviewSections.TaxShortcutRow`, `PermissionChecker`, `strings_m11.xml`).
- Hợp đồng API lấy từ mã máy chủ thật (snake_case, tiền là số nguyên VNĐ, số tiền hóa đơn điều chỉnh là số âm).
- Nhãn: **[ĐÃ CHỐT]** spec/ADR đã quyết; **[ĐỀ XUẤT]** UI đề xuất, chờ duyệt; **[PHỤ THUỘC]** cần backend hoặc Dev bổ sung trước.
- Không có nút ghi nợ, không có nút đồng bộ số dư ở bất kỳ màn nào. Không viết lại những gì đã có ở hai spec trước; chỉ nêu phần khác.

## 0. Danh sách màn hình

| Mã | Màn | Endpoint |
|---|---|---|
| M11-E1 | Danh sách hóa đơn điện tử (lọc theo trạng thái) | `GET /tax/einvoices?status=&kind=&limit=&cursor=`, `GET /tax/einvoices/registration` |
| M11-E2 | Chi tiết hóa đơn điện tử (số lần thử, lần thử tiếp theo, lịch sử gửi, thử lại) | `GET /tax/einvoices/{einvoice_id}`, `POST /tax/einvoices/{einvoice_id}/retry` |
| M11-E3 | Hóa đơn bán thiếu hóa đơn điện tử | `GET /tax/einvoices/missing?from=&to=` |
| M11-B1 | Danh sách sổ sách và bảng kê | không gọi API; tên sổ tĩnh trong ứng dụng; đọc cờ `profit_method_enabled` |
| M11-B2 | Xem sổ (bảng cuộn) + chọn kỳ + xuất Excel | `GET /tax/books/{code}?from=&to=&limit=` và `...&format=xlsx` |

## 1. Chỗ vào và điều hướng [ĐỀ XUẤT, lý do ở 1.2]

### 1.1. Sơ đồ (tối đa 3 chạm từ tab Thêm)

```
Thêm -> "Kê khai thuế" (S1)
S1 -> hàng "Hóa đơn điện tử"  -> E1
S1 -> hàng "Sổ sách và bảng kê" -> B1
S1 -> thẻ hóa đơn điện tử (TaxEinvoiceCard, chạm được) -> E1
S1 -> hàng cảnh báo EINVOICE_MISSING / EINVOICE_REGISTRATION_* -> E3 / E1
E1 -> nút văn bản "Hóa đơn bán thiếu hóa đơn" (hoặc thẻ cảnh báo) -> E3
E1, E3 -> chạm một hàng -> E2
E2 -> "Xem hóa đơn gốc" -> E2 (gốc)
B1 -> chạm một sổ -> B2 (code)
```
Back: E1, B1 về S1; E2 về nơi gọi; E3 về E1 hoặc S1 (nơi gọi); B2 về B1.

### 1.2. Vì sao đặt trong S1 chứ không thêm hàng vào menu Thêm
- Menu Thêm đã có hàng "Kê khai thuế" (cùng cờ `tax.view`/`tax.manage`); thêm 2 hàng nữa làm menu dài, vi phạm quyết định C-1 (không phình thanh dưới/menu).
- Cả hai phần dùng chung **năm** và biểu ngữ thuê bao/mạng của S1; hóa đơn điện tử còn gắn chặt với cảnh báo và thẻ nghĩa vụ ngay trong S1 (người dùng thấy "Có N hóa đơn thiếu" rồi chạm là vào E3, 1 chạm).
- Cùng quyền xem nên không cần cổng riêng ở menu.
- Phương án B (đưa vào menu Thêm bằng hàng riêng): nhanh hơn 1 chạm cho người chỉ làm sổ, nhưng tách khỏi ngữ cảnh năm. Ghi ở Q-1 nếu chủ dự án muốn.

Hai hàng mới là `TaxShortcutRow` (đã có tham số `supporting`), đặt sau hai hàng lối tắt cũ, cách nhau `PosSpacing.m`:
- "Hóa đơn điện tử", mô tả phụ: nếu `warnings` của S1 có `EINVOICE_MISSING` thì "N hóa đơn chưa phát hành" (lấy `params.count`), nếu không có dữ liệu thì bỏ mô tả (không gọi API thêm).
- "Sổ sách và bảng kê", mô tả phụ cố định "Xem và xuất Excel".

### 1.3. Quyền và gói (chung)

| Người dùng | Hàng "Hóa đơn điện tử", "Sổ sách" | E1, E2, E3 xem | Thử lại (E2) | Xem và xuất sổ |
|---|---|---|---|---|
| Không có cờ thuế | Không dựng; liên kết sâu thấy `TaxNoPermission`, không gọi API | — | — | — |
| `tax.view` | Có | Có | **Ẩn** | Có (theo quyền từng sổ, mục 6.3) |
| `tax.manage` | Có | Có | Dựng; bật theo `writeEnabled = canManageTax && !subscriptionReadOnly && isOnline` | Có |

- **Thuê bao hết hạn**: màn hóa đơn (E1, E2, E3) hiện `ReadOnlyBanner` cố định; nút "Thử lại" **mờ** (không ẩn, người có `tax.manage` phải thấy vì sao); xem danh sách, chi tiết vẫn dùng được. Máy chủ chặn `retry` bằng `403 SUBSCRIPTION_READ_ONLY`. **Màn sổ (B1, B2) không dựng biểu ngữ hết hạn và không vô hiệu gì**: xem và xuất sổ vẫn được khi `EXPIRED` [ĐÃ CHỐT, spec 16 điểm 47].
- **Mất mạng**: cả hai phần **cần mạng** (không có chế độ ngoại tuyến, không lưu bản nháp, không đệm sổ). `OfflineBanner`; nút "Thử lại", "Xuất Excel" mờ; dữ liệu đã tải trên màn vẫn đọc được. Mở màn khi mất mạng: `ArtErrorState` loại Network + "Thử lại".
- `403 PERMISSION_DENIED`: toast "Bạn không có quyền thực hiện thao tác này", làm mới `permissions`; riêng sổ xem 6.3.
- Quy tắc chung đã có sẵn ở spec 2.3 (`403 SUBSCRIPTION_READ_ONLY` đặt cờ toàn cục); không lặp lại.

### 1.4. Route đề xuất (thêm vào `ScreenDestination`)

| Màn | Route | Tham số |
|---|---|---|
| E1 | `tax_einvoices?status={status}` | `status` tùy chọn (`PENDING`, `ISSUED`, `FAILED`, `CANCELLED`) |
| E2 | `tax_einvoice/{einvoiceId}` | id máy chủ (`Uri.encode`) |
| E3 | `tax_einvoice_missing?year={year}` | `year` tùy chọn, mặc định năm hiện tại giờ VN |
| B1 | `tax_books?year={year}` | `year` tùy chọn (chỉ để đặt kỳ mặc định) |
| B2 | `tax_book/{code}?from={from}&to={to}` | `code` là một trong `S1A,S2A,S2B,S2C,S2D,S2E,BK_STK,BK_HTK`; `from`, `to` dạng `yyyy-MM-dd`, tùy chọn |

---

## 2. Quy tắc hiển thị dùng chung cho hóa đơn điện tử

### 2.1. Trạng thái hóa đơn (`EinvoiceStatus`, dùng `AppStatusChip`, luôn có chữ + icon)

| `status` | Chữ | `ChipTone` | Biểu tượng | Ghi chú |
|---|---|---|---|---|
| `PENDING` | Chờ phát hành | `Warning` | `Schedule` | đang chờ gửi hoặc chờ thử lại |
| `ISSUED` | Đã phát hành | `Success` | `CheckCircle` | |
| `FAILED` | Lỗi | `Error` | `ErrorOutline` | cần thử lại |
| `CANCELLED` | Đã hủy | `Neutral` | `Block` | không thử lại được |

Chip loại (`kind`): `ORIGINAL` "Hóa đơn gốc" (`Neutral`, không icon thêm), `ADJUSTMENT` "Điều chỉnh" (`Info`, icon `SwapVert`), `REPLACEMENT` "Thay thế" (`Info`, icon `Autorenew`). Mã lạ: hiện nguyên mã, không bỏ qua.

Chip phụ trên một hàng, theo thứ tự ưu tiên (tối đa 2 chip phụ, còn lại gom vào chi tiết):
1. `warning = EINVOICE_MISSING` -> chip `Error` "Quá hạn phát hành" (máy chủ đặt khi FAILED, hoặc PENDING quá 10 lần thử hoặc quá 24 giờ).
2. `needs_adjustment = true` -> chip `Warning` icon `ReceiptLong` "Cần hóa đơn điều chỉnh" (hóa đơn gốc có hóa đơn điều chỉnh chưa phát hành, gắn với phiếu trả hàng).

### 2.2. Số tiền, ngày
- `amount_total`: `formatBalance` (dấu "−" thật U+2212 cho hóa đơn điều chỉnh), "0 đ" hiện "0 đ" (không "—"; trường này không null).
- Ngày giờ: `dd/MM/yyyy HH:mm` giờ Việt Nam (từ UTC). `next_attempt_at` quá khứ hoặc null: hiện "Sắp thử lại" nếu `outbox_state` là PENDING, "Đang gửi" nếu `SENDING`.
- Số hóa đơn: chỉ khi `ISSUED`: "Ký hiệu {series} · Số {number}"; `number` hiện nguyên, không dấu chấm nghìn.
- Dữ liệu kỹ thuật (`provider_ref`, `tax_authority_code`): chữ `labelMedium`, rút gọn giữa nếu dài hơn 24 ký tự, chạm giữ (hoặc nút "Sao chép" 48dp ở E2) để chép; **không ghi vào log**.
- `error_message`, `last_error`, `error_code` là chuỗi do nhà cung cấp trả: hiển thị `maxLines = 3` + "Xem thêm" ở E2; không dùng để suy ra logic.

---

## 3. M11-E1 Danh sách hóa đơn điện tử

Nguồn: `GET /tax/einvoices?status=&kind=&limit=50&cursor=` (keyset theo `created_at` giảm dần, `EinvoicePage {items, next_cursor}`); thẻ nghĩa vụ từ `GET /tax/einvoices/registration` (`RegistrationOut`).

### 3.1. Bố cục (trên xuống)
1. `AppHeroTopBar`: Back, "Hóa đơn điện tử", phụ đề "Năm {năm}" (chỉ nhãn, danh sách không lọc theo năm vì API không có; xem Q-2).
2. `TaxBanners` (hết hạn trên, mất mạng dưới).
3. **Thẻ nghĩa vụ đăng ký** (`TaxAlertCard`, chỉ khi cần; dữ liệu `RegistrationOut`):

| Điều kiện | Tông, icon | Nội dung |
|---|---|---|
| `overdue = true` | `Error`, `ErrorOutline` | Tiêu đề "Đã quá hạn đăng ký hóa đơn điện tử", nội dung "Hạn là {einvoice_deadline}. Hóa đơn bán ra từ ngày bắt buộc cần có hóa đơn điện tử." (khớp `EINVOICE_REGISTRATION_OVERDUE`, CRITICAL) |
| `einvoice_status = REQUIRED_PENDING_REGISTRATION` và chưa quá hạn | `Warning`, `WarningAmber` | "Cần đăng ký hóa đơn điện tử, hạn {einvoice_deadline}." (khớp `EINVOICE_REGISTRATION_REQUIRED`, WARNING) |
| `registration_status = REJECTED` | `Error`, `Block` | "Nhà cung cấp không tiếp nhận đăng ký." + `message` của máy chủ (tối đa 3 dòng) |
| `registration_status = ACCEPTED` | không hiện thẻ cảnh báo; chỉ một dòng chip `Success` "Đã đăng ký" ở đầu danh sách |
| `NOT_REQUIRED`, `OPTIONAL_REGISTERED` | không hiện (chỉ chip trạng thái nhỏ) |
| `tax_code_present = false` | Dòng phụ trong thẻ: "Cửa hàng chưa có mã số thuế. Cập nhật ở Thông tin cửa hàng." (không có nút điều hướng ở lát này, ghi Q-5) |

   Ứng dụng **không tự so ngày hạn**: dùng `overdue` do máy chủ trả. Thẻ **không có nút "Đăng ký"** ở lát này (xem gói W-E6 [ĐỀ XUẤT]).
4. **Hàng bộ lọc một dòng** cuộn ngang (bài học S3-1, không chồng nhiều hàng): chip trạng thái `PillChip` cao 48dp: "Tất cả", "Chờ", "Lỗi", "Đã phát hành", "Đã hủy"; sau cùng chip "Loại: Tất cả" mở `AppBottomSheet` chọn `ORIGINAL`/`ADJUSTMENT`/`REPLACEMENT` (chip đổi nền `Info` khi khác "Tất cả"), và chip "Xóa lọc" khi có lọc. Mặc định mở: "Tất cả"; nếu mở từ cảnh báo thì theo tham số `status`.
5. **Dòng tóm tắt** (chỉ khi có dữ liệu đã tải, không gọi API thêm): "Đã tải N hóa đơn" `labelLarge`. Không có số tổng toàn kho (API không trả; Q-2).
6. **Nút văn bản** "Hóa đơn bán thiếu hóa đơn điện tử" (icon `Report`, cao 48dp, căn trái, cùng lề) mở E3. Luôn hiện (với mọi người có quyền xem).
7. **Danh sách** `LazyColumn` (key = `id`), cách nhau `PosSpacing.m`. Mỗi hàng `AppSurfaceCard onClick` (chạm cả thẻ), vạch trái 4dp theo trạng thái (`PENDING` Warning, `ISSUED` Success, `FAILED` Error, `CANCELLED` Neutral):
   - Dòng 1: `invoice_code` (`titleMedium`, nếu null thì "(không rõ mã)") + chip trạng thái bên phải.
   - Dòng 2 (`bodySmall`, xám): loại ("Hóa đơn gốc"/"Điều chỉnh"/"Thay thế") · với `ISSUED`: "Ký hiệu {series} · Số {number}".
   - Dòng 3: `amount_total` (`MoneyTextStyles.medium()`, căn phải cùng hàng với dòng "Tạo lúc {created_at}" bên trái, `labelMedium`).
   - Dòng 4 theo trạng thái: `PENDING`: "Đã thử {attempt} lần · Thử lại lúc {next_attempt_at}"; `FAILED`: `error_message` `maxLines = 2`; `ISSUED`: "Phát hành {issued_at}"; `CANCELLED`: không có dòng.
   - Dòng 5 (chỉ khi có): các chip phụ ở mục 2.1.
   - Tải thêm: `LoadMoreOnNearEnd`; hàng cuối lỗi "Không tải thêm được" + "Thử lại".
8. Không có thanh nút đáy (màn chỉ đọc; thử lại làm ở E2 để tránh chạm nhầm cạnh thẻ).

### 3.2. Vùng chạm và thứ tự di chuyển
Back 48 -> chip lọc (48 cao, cách 8dp) -> nút "Hóa đơn bán thiếu hóa đơn" (48) -> các hàng (cao tối thiểu 96, chạm cả thẻ). Thẻ nghĩa vụ không nhận focus (đọc một câu gộp). Không có ô nhập nên không có "Tab".

### 3.3. Bốn trạng thái

| Trạng thái | Hiển thị |
|---|---|
| Đang tải | Khung xương: 4 thẻ có vạch trái, 2 dòng chữ, 1 khối số (`TaxSkeletonBlock`, `EinvoiceSkeleton`); giữ hàng chip lọc trên cùng; `description = "Đang tải"` |
| Rỗng | Không lọc: `ArtEmptyState(EmptyArt(ReceiptLong, badges=false))` "Chưa có hóa đơn điện tử nào", câu "Hóa đơn điện tử được tạo tự động sau khi bạn đăng ký và có đơn bán hoàn tất." **Không có nút** (không có hành động tạo thủ công; hóa đơn do hệ thống tạo). Có lọc: `EmptyArt(SearchOff)` "Không có hóa đơn khớp bộ lọc" + nút "Xóa lọc" |
| Lỗi | Trang đầu: `TaxLoadErrorState` (Network hoặc Server) + "Thử lại"; tải thêm lỗi: hàng cuối + "Thử lại"; làm mới (kéo xuống) lỗi: toast, giữ dữ liệu cũ. Lỗi riêng thẻ nghĩa vụ không chặn danh sách: bỏ thẻ và hiện một dòng nhỏ "Không tải được trạng thái đăng ký" + "Thử lại" |
| Thành công | Danh sách + kéo làm mới. Quay về từ E2 sau khi thử lại thành công: tải lại trang đầu, hàng đổi trạng thái |
| Vô hiệu theo quyền/gói | Màn chỉ đọc nên không có nút ghi nào. Biểu ngữ hết hạn/mất mạng hiện như 1.3 |

---

## 4. M11-E2 Chi tiết hóa đơn điện tử

Nguồn: `GET /tax/einvoices/{einvoice_id}` (`EinvoiceDetailOut` = `EinvoiceOut` + `outbox[]`). Chạm hàng ở E1, E3 hoặc "Xem hóa đơn gốc".

### 4.1. Bố cục
1. `AppHeroTopBar`: Back, tiêu đề = `invoice_code`, phụ đề = loại hóa đơn.
2. `TaxBanners`.
3. **Dải trạng thái**: chip trạng thái cỡ `Large` + chip loại + chip phụ (mục 2.1).
4. **Thẻ hero** `TaxHeroAmountCard`: nhãn "Giá trị hóa đơn", số `amount_total` (32sp, dấu − thật nếu điều chỉnh); dòng phụ: "Ghi chú giảm thuế GTGT: Có/Không" (`vat_reduction_noted`).
5. **Thẻ "Thử lại gửi"** (`AppSectionCard(tonal)`, chỉ khi `status` là `PENDING` hoặc `FAILED`): các hàng `TaxKeyValueRow`:
   - "Số lần thử" = `attempt` (số nguyên; 0 hiện "0").
   - "Lần thử tiếp theo" = `next_attempt_at` (mục 2.2); `FAILED` mà không còn lượt chạy (`outbox_state` null): "Không có lượt tự thử. Bấm Thử lại để gửi lại."
   - "Trạng thái gửi" = `outbox_state` (`PENDING` "Đang chờ", `SENDING` "Đang gửi", null "Không có lượt gửi đang chạy").
   - "Lỗi gần nhất" = `last_error` (fallback `error_message`), `maxLines = 3`.
   - Dòng ghi chú cố định `bodySmall`: "Hệ thống tự thử lại theo lịch. Bạn có thể bấm Thử lại nếu cần gửi sớm hơn."
   - Nếu `warning = EINVOICE_MISSING`: `TaxAlertCard(Error)` "Hóa đơn này chưa phát hành được sau nhiều lần thử hoặc bị từ chối. Hãy kiểm tra lỗi bên dưới."
6. **Thẻ "Liên kết"**:
   - `kind = ADJUSTMENT`: dòng "Điều chỉnh cho hóa đơn gốc" + nút văn bản "Xem hóa đơn gốc" (48dp, đi tới E2 với `original_id`); dòng "Gắn với phiếu trả hàng" với `return_order_id` (hiện 8 ký tự cuối + nút "Xem phiếu trả" nếu đã có route chi tiết phiếu trả trong ứng dụng [PHỤ THUỘC: Dev kiểm tra `ScreenDestination` có chi tiết phiếu trả; nếu chưa, chỉ hiện mã, không nút]).
   - `kind = ORIGINAL` và `needs_adjustment = true`: `TaxAlertCard(Warning)` "Phiếu trả hàng của hóa đơn này đang có hóa đơn điều chỉnh chưa phát hành." (API không trả danh sách hóa đơn điều chỉnh của một hóa đơn gốc nên không có nút nhảy sang bản điều chỉnh: Q-3).
   - Mọi loại: nút văn bản "Xem hóa đơn bán {invoice_code}" tới chi tiết hóa đơn bán nếu đã có route [PHỤ THUỘC, như trên].
7. **Thẻ "Thông tin phát hành"** (chỉ với `ISSUED`): Ký hiệu, Số, Mã của cơ quan thuế (`tax_authority_code`), Mã nhà cung cấp (`provider_ref`), Phát hành lúc (`issued_at`). Với `FAILED`: `error_code`, `error_message` (3 dòng + "Xem thêm"), "Lỗi lần đầu lúc {first_failed_at}". Mọi trạng thái: "Tạo lúc {created_at}".
8. **Thẻ "Lịch sử gửi"** (`outbox[]`, tăng dần theo thời gian tạo, gập được, mặc định mở 3 dòng cuối): mỗi dòng: thao tác (`operation`), trạng thái (`state`), "Lần {attempt}", `created_at`, `last_error` (2 dòng). Mã `operation`/`state` lạ hiện nguyên mã.
9. **Tải PDF/XML**: **API hiện không có** (không có endpoint tải bản thể hiện hay XML). **Không dựng nút**, không dựng nút mờ. Ghi Q-4. Phương án thay: hiện `tax_authority_code` để người dùng tra cứu ngoài. Nếu backend thêm sau: nút `AppOutlinedButton` "Tải PDF"/"Tải XML" dùng `TaxExportSharer` và 429/lỗi như B2.
10. `AppBottomActionBar` (chỉ khi `canManageTax` và `status` là `PENDING` hoặc `FAILED`): một `AppPrimaryButton` "Thử lại gửi" (56dp, `loading` khi đang gửi). Một dòng lý do mờ (`labelMedium`) phía trên khi mờ, theo ưu tiên: "Gói đã hết hạn" > "Cần có mạng" > "Đang gửi, hãy chờ" (khi `outbox_state = SENDING`).

### 4.2. Thử lại
- Không hộp xác nhận (không xóa/hủy; máy chủ chống lặp và giới hạn 6 lần/giờ). Chặn bấm đúp bằng `loading`.
- `POST /tax/einvoices/{id}/retry` -> `RetryOut.action`:

| `action` | Phản hồi giao diện |
|---|---|
| `REQUEUED` (từ `FAILED`) | toast "Đã đưa vào hàng đợi gửi lại"; tải lại chi tiết (trạng thái đổi `PENDING`) |
| `DUE_NOW` | toast "Sẽ gửi ngay trong ít phút"; tải lại chi tiết |
| `NONE` | `TaxAlertCard(Info)` trong thẻ "Thử lại gửi": "Chưa thể gửi sớm hơn lúc này. Hệ thống vẫn tự thử lại theo lịch." (gộp ba nguyên nhân: đang đợi lịch, đang gửi, đã đủ 6 lần/giờ; API không tách, Q-6); nút giữ bấm lại được sau 3 giây |

- Lỗi (hiện **trong màn**, vì không có hộp thoại; toast cho lỗi nhẹ):

| Mã | HTTP | Hiển thị |
|---|---|---|
| `EINVOICE_NOT_REGISTERED` | 422 | `TaxAlertCard(Warning)` "Cửa hàng chưa đăng ký hóa đơn điện tử, chưa thể gửi lại." |
| `EINVOICE_RETRY_NOT_ALLOWED` | 409 | toast "Hóa đơn đã phát hành hoặc đã hủy"; tải lại chi tiết (nút biến mất) |
| `EINVOICE_REPLACE_NOT_ALLOWED` | 409 | (nút "Lập hóa đơn thay thế") toast, đóng bảng nhập, tải lại chi tiết |
| `EINVOICE_ADJUST_NOT_ALLOWED` | 409 | (nút "Lập hóa đơn điều chỉnh") toast, đóng bảng nhập, tải lại chi tiết |
| `SUBSCRIPTION_READ_ONLY` | 403 | bộ xử lý toàn cục (spec 2.3) |
| `PERMISSION_DENIED` | 403 | toast chung; nút biến mất nếu quyền đã mất |
| 404 | 404 | `ArtErrorState` "Không tìm thấy hóa đơn điện tử" (không "Thử lại"; chỉ "Quay lại") |
| mạng | — | toast "Không có kết nối mạng", nút bấm lại được |

### 4.3. Vùng chạm và thứ tự di chuyển
Back 48 -> "Xem hóa đơn gốc"/"Xem phiếu trả"/"Xem hóa đơn bán" (48) -> "Sao chép" mã (48, nếu có) -> "Xem thêm" (48) -> "Thử lại gửi" (56). Các thẻ thông tin không nhận focus; đọc một câu gộp cho từng thẻ.

### 4.4. Bốn trạng thái

| Trạng thái | Hiển thị |
|---|---|
| Đang tải | `TaxDetailSkeleton`-kiểu: dải chip, thẻ hero, hai thẻ hàng; không spinner giữa màn |
| Rỗng | Không áp dụng (id sai là 404, xem bảng lỗi) |
| Lỗi | Không tải được: `TaxLoadErrorState` + "Thử lại"; 404 như trên; thử lại thất bại: như 4.2 |
| Thành công | Toast theo `action`; chi tiết tự làm mới |
| Vô hiệu theo quyền/gói | Chỉ `tax.view`: không dựng thanh nút đáy. Hết hạn hoặc mất mạng: có thanh nút nhưng "Thử lại gửi" mờ + lý do |

---

## 5. M11-E3 Hóa đơn bán thiếu hóa đơn điện tử

Nguồn: `GET /tax/einvoices/missing?from=&to=` -> `MissingOut {einvoice_status, count, truncated, items[]}`; mỗi mục `MissingItemOut {invoice_id, invoice_code, completed_at, payment_amount, einvoice_id?, reason, error_message?, attempt, warning}`. Hóa đơn bán `COMPLETED` chưa có bản gốc `ISSUED` kể từ ngày bắt buộc (ADR 9.x, spec 8). Đây là **báo cáo chỉ đọc**: không tự xuất bù [ĐÃ CHỐT, spec Q5]; không có nút "xuất bù".

### 5.1. Bố cục
1. `AppHeroTopBar`: Back, "Thiếu hóa đơn điện tử", phụ đề kỳ đang xem ("01/01/2026 - 19/11/2026").
2. `TaxBanners`.
3. **Thẻ nghĩa vụ** (cùng `TaxAlertCard` như E1 mục 3.1.3, dữ liệu lấy từ `einvoice_status` của phản hồi này: `REQUIRED_PENDING_REGISTRATION` -> Warning "Cần đăng ký hóa đơn điện tử" (không có `overdue` ở API này; không tự so ngày: nếu cần tông Error thì dựa cảnh báo S1 đã tải, Q-7).
4. **Chọn kỳ** (`AppSectionCard`, gập được, mặc định mở khi chưa có dữ liệu): hai `VnDateField` "Từ ngày", "Đến ngày"; mặc định từ `01/01/{năm}` đến hôm nay (giờ VN) theo API. Ràng buộc: bộ chọn ngày; ngày kết thúc không trước ngày bắt đầu (ngày không hợp lệ mờ trong bộ chọn); khoảng tối đa **366 ngày** (lỗi ngay dưới ô: "Khoảng ngày tối đa 366 ngày"); không ngày tương lai; năm >= 2000. Nút `AppOutlinedButton` "Áp dụng" (48dp) mờ khi lỗi nhập hoặc không đổi; chạm vào ô đã có ngày mở bộ chọn; sau lỗi `VALIDATION_FAILED` (trường `to`) đưa lỗi dưới ô "Đến ngày". Dòng chip nhanh: "Năm nay", "Quý này", "30 ngày qua" (48dp) [ĐỀ XUẤT].
5. **Hero đếm** `TaxHeroAmountCard`-kiểu số nguyên: nhãn "Hóa đơn chưa có hóa đơn điện tử", số `count` (32sp), `tone` Error nếu count > 0, Success nếu = 0. Khi `truncated = true`: `TaxAlertCard(Warning)` "Danh sách bị cắt ở mức tối đa. Hãy thu hẹp khoảng ngày để thấy đủ." (`count` lúc này là số đã tải).
6. **Danh sách** (`LazyColumn`, key = `invoice_id`): mỗi hàng `AppSurfaceCard` (chạm được khi `einvoice_id != null`, ngược lại **không chạm**, không mũi tên):
   - Dòng 1: `invoice_code` + chip lý do:

| `reason` | Chip | Tông | Câu giải thích (`bodySmall`) |
|---|---|---|---|
| `NO_EINVOICE` | "Chưa tạo" | `Warning` | "Chưa có hóa đơn điện tử. Có thể do bán trước khi đăng ký hoặc hệ thống chưa quét tới." |
| `PENDING` | "Chờ phát hành" | `Warning` | "Đang chờ gửi, đã thử {attempt} lần." |
| `FAILED` | "Lỗi" | `Error` | `error_message` (2 dòng) |
| `CANCELLED` | "Đã hủy" | `Neutral` | "Hóa đơn điện tử đã bị hủy, chưa có bản thay thế." |

   - Dòng 2: "Hoàn tất {completed_at}" (`labelMedium`) và `payment_amount` (`MoneyTextStyles.medium()`, căn phải).
   - Chạm hàng (có `einvoice_id`) -> E2. Hàng `NO_EINVOICE` không có chi tiết để mở: hiện câu giải thích thay thế.
7. Không có thanh nút đáy.

### 5.2. Vùng chạm, thứ tự
Back 48 -> "Từ ngày" (56) -> "Đến ngày" (56) -> chip nhanh (48) -> "Áp dụng" (48) -> các hàng (>= 72, cách `PosSpacing.m`). Lề 16dp.

### 5.3. Bốn trạng thái

| Trạng thái | Hiển thị |
|---|---|
| Đang tải | Skeleton: thẻ hero + 4 hàng; ô ngày vẫn thấy |
| Rỗng | `count = 0`: `EmptyArt(CheckCircle, badges=false)` tông xanh "Không có hóa đơn nào thiếu" + câu "Mọi hóa đơn bán trong kỳ đều đã có hóa đơn điện tử." Không có nút |
| Lỗi | `VALIDATION_FAILED` (khoảng ngày): lỗi dưới ô; mạng/máy chủ: `TaxLoadErrorState` + "Thử lại"; làm mới lỗi: toast, giữ dữ liệu |
| Thành công | Danh sách + hero; không có xác nhận riêng |
| Vô hiệu theo quyền/gói | Không có nút ghi. Hết hạn: biểu ngữ chỉ đọc (xem vẫn được); mất mạng: nút "Áp dụng" mờ + biểu ngữ |

---

## 6. M11-B1 Danh sách sổ sách và bảng kê

### 6.1. Bảng tổng hợp sổ (mã máy chủ `BookCode`)

| Mã | Tên (khớp tiêu đề máy chủ) | Cần kỳ | Quyền | Hiện khi phương pháp lợi nhuận tắt? |
|---|---|---|---|---|
| `S1A` | Sổ doanh thu bán hàng hóa, dịch vụ (S1a-HKD) | Có | `tax.view`/`tax.manage` | **Hiện** (chỉ cần doanh thu) |
| `S2A` | Sổ doanh thu bán hàng hóa, dịch vụ (S2a-HKD) | Có | `tax.view`/`tax.manage` | **Hiện** |
| `S2B` | Sổ doanh thu bán hàng hóa, dịch vụ (S2b-HKD) | Có | `tax.view`/`tax.manage` | **Hiện** |
| `S2C` | Sổ chi tiết doanh thu, chi phí (S2c-HKD) | Có | `tax.view`/`tax.manage` | **Ẩn** (cần chi phí, giá vốn; gắn phương pháp lợi nhuận) |
| `S2D` | Sổ chi tiết vật liệu, dụng cụ, sản phẩm, hàng hóa (S2d-HKD) | Có | thêm **`product.write`** | **Ẩn** |
| `S2E` | Sổ chi tiết tiền (S2e-HKD) | Có | thêm **quyền xem số dư** (`canViewBalances` do máy chủ trả) | **Ẩn** |
| `BK_HTK` | Bảng kê hàng tồn kho, máy móc, thiết bị (01/BK-HTK) | Không bắt buộc | thêm **`product.write`** | **Ẩn** |
| `BK_STK` | Bảng kê thông báo số tài khoản, số hiệu ví điện tử (01/BK-STK) | Không | thêm **quyền xem số dư** | **Ẩn** |

Ghi chú quan trọng:
- Việc ẩn S2C/S2D/S2E/BK_HTK/BK_STK khi phương pháp lợi nhuận tắt là **quy tắc giao diện [ĐỀ XUẤT]**: spec 16 điểm 51 ghi "sổ S2c, S2d (BK_HTK), S2e vẫn gắn phương pháp lợi nhuận, chưa đổi (chủ dự án quyết sau)" và máy chủ **vẫn phục vụ cả 8 sổ**. Điều kiện ẩn: `profit_method_enabled = false` (trường có trong `GET /tax/summary` và `GET /tax/profiles/{year}`; ứng dụng không tự suy từ ngưỡng 3 tỷ). `BK_STK` ghi vào danh sách ẩn theo yêu cầu điều phối; spec 51 không nêu rõ nó: cần chủ dự án xác nhận (Q-8).
- Khi `profit_method_enabled = true`: hiện cả 8 sổ, nhưng vẫn **ẩn theo quyền** từng sổ (cột Quyền). Người không đủ quyền không thấy dòng của sổ đó (máy chủ vẫn chặn bằng `403 PERMISSION_DENIED`, `details.book`).
- Cờ `profit_method_enabled` lấy từ trạng thái S1 đã tải (truyền qua route hoặc dùng chung bộ nhớ `TaxOverviewViewModel`); nếu mở B1 bằng liên kết sâu mà chưa có: gọi `GET /tax/summary?year=` một lần (loading). Khi lỗi tải cờ: **chỉ hiện nhóm luôn hiện** (S1A, S2A, S2B) cộng dòng nhỏ "Không tải được cấu hình" + "Thử lại" (an toàn, không lộ sổ không dùng).

### 6.2. Bố cục
1. `AppHeroTopBar`: Back, "Sổ sách và bảng kê", phụ đề "Năm {năm}".
2. Biểu ngữ: chỉ `OfflineBanner` (danh sách tĩnh vẫn hiện, nhưng mở sổ cần mạng; xem 1.3). Không biểu ngữ hết hạn.
3. Một thẻ lưu ý `TaxAlertCard(Info)` (một lần, không đóng): "Số liệu trong sổ lấy từ dữ liệu bán hàng. Số thuế chính thức là số trên tờ khai." (ý spec 16 điểm 45).
4. Nhóm "Sổ doanh thu": hàng S1A, S2A, S2B. Nhóm "Sổ và bảng kê khác" (chỉ khi có ít nhất một mục hiện): các sổ còn lại. Nhãn nhóm `labelLarge` xám.
5. Mỗi hàng: `TaxShortcutRow`-kiểu cao >= 64dp (chạm cả hàng): ô icon (`MenuBook` cho sổ, `Inventory2` cho BK_HTK, `AccountBalance` cho S2E/BK_STK), tiêu đề = tên sổ (`titleSmall`, tối đa 2 dòng), dòng phụ = mẫu (`form_ref`, ví dụ "S2a-HKD") và với sổ cần quyền hạn chế hiện chip nhỏ `Neutral` "Cần quyền xem số dư"/"Cần quyền quản lý hàng hóa" (chỉ chữ giải thích vì dòng chỉ hiện khi đủ quyền; mục đích là người dùng hiểu vì sao có sổ này), mũi tên.

### 6.3. Vùng chạm, thứ tự
Back 48 -> các hàng sổ từ trên xuống (>= 64, cách `PosSpacing.m`). Không ô nhập.

### 6.4. Bốn trạng thái

| Trạng thái | Hiển thị |
|---|---|
| Đang tải | Chỉ khi phải gọi `summary` để lấy cờ: skeleton 4 hàng. Bình thường không tải (danh sách tĩnh) |
| Rỗng | Không xảy ra với người có quyền xem (luôn có S1A, S2A, S2B). Người không có cờ thuế: `TaxNoPermission` |
| Lỗi | Không tải được cờ: xem 6.1 (hiện 3 sổ cố định + "Thử lại") |
| Thành công | Không áp dụng |
| Vô hiệu theo quyền/gói | Sổ thiếu quyền: **ẩn** (không mờ). Hết hạn: không đổi gì. Mất mạng: hàng vẫn bấm được nhưng B2 hiện lỗi mạng (hoặc: hàng mờ + biểu ngữ; chọn mờ cho nhất quán "cần mạng", Q-9) |

---

## 7. M11-B2 Xem sổ (bảng cuộn), chọn kỳ, xuất Excel

Nguồn: `GET /tax/books/{code}?from=&to=&limit=` -> `BookOut {code, title, form_ref, column_source, period_from, period_to, store{name,tax_code,address,location_code}, columns[{key,label,ref,kind,source}], rows[], notes[], truncated}`. `rows[i]` là từ điển có `row_type` (`DATA`, `SECTION`, `SUBTOTAL`, `TOTAL`) và một giá trị cho mỗi `columns[].key`. `kind`: `text`, `money` (số nguyên đồng), `qty` (chuỗi thập phân 3 chữ số). Xuất: cùng đường dẫn với `format=xlsx` (tệp nhị phân; lỗi vẫn JSON bọc envelope).

### 7.1. Bố cục (trên xuống)
1. `AppHeroTopBar`: Back, tiêu đề = `title` rút 2 dòng (trước khi tải: tên tĩnh từ B1), phụ đề = `form_ref`.
2. `OfflineBanner` khi mất mạng (không biểu ngữ hết hạn).
3. **Khối chọn kỳ** (ghim phía trên, không cuộn theo bảng; chiều cao nhỏ): với sổ **cần kỳ** (S1A, S2A..S2E):
   - Hàng chip nhanh cuộn ngang (`PillChip` 48dp): "Quý này", "Quý trước", "Tháng này", "Năm nay" [ĐỀ XUẤT]; chip đang khớp kỳ hiện nền `Info`.
   - Hai `VnDateField` cạnh nhau "Từ ngày", "Đến ngày" (cao 56dp, mỗi ô nửa chiều rộng, cách 8dp). Khi `fontScale >= 1.3` xếp dọc.
   - Chống lỗi nhập: chỉ bộ chọn ngày (không gõ tay); ngày kết thúc không trước ngày bắt đầu (đổi `from` vượt `to` thì tự đặt `to = from`, ghi lại trong toast ngắn "Đã chỉnh ngày kết thúc"); **tối đa 366 ngày** (tính cả hai đầu, khớp `check_period`; vượt: lỗi ngay dưới ô "Đến ngày": "Khoảng ngày tối đa 366 ngày" và nút xem/xuất mờ); không ngày tương lai (đề xuất, máy chủ không chặn: Q-10); năm >= 2000. Mặc định: quý hiện tại theo giờ VN (kỳ khai của hộ là quý, spec Q2). Đổi ngày tự tải lại sau khi đóng bộ chọn (không có nút "Áp dụng" riêng, để một tay thao tác nhanh); khi hai ô đang không hợp lệ thì không gọi API.
   - Sổ **không cần kỳ** (`BK_STK`): ẩn khối này, nhãn "Bảng kê hiện tại, không theo kỳ". `BK_HTK`: kỳ **tùy chọn** (lọc theo ngày tồn đầu kỳ): hiện hai ô ngày với nút văn bản "Xem tất cả" (xóa kỳ) [PHỤ THUỘC: xác nhận cách dùng ngày của `BK_HTK` với backend; hiện `collect_opening_inventory` lọc theo `as_of_date` giữa `from` và `to`, bỏ qua nếu vắng].
4. **Thẻ cửa hàng** (gập mặc định): `store.name`, "MST {tax_code}" (nếu có), `address`, `location_code`. Không ghi MST vào log.
5. **Khối cảnh báo của sổ** (chỉ khi có): 
   - `column_source = "assumed"`: `TaxAlertCard(Info)` "Cách bố trí cột của sổ này do hệ thống đặt, chưa chắc đúng mẫu chính thức." Cột có `source = "assumed"` đánh dấu "*" cạnh nhãn cột.
   - `truncated = true`: `TaxAlertCard(Warning)` "Sổ có nhiều dòng hơn mức hiển thị ({limit} dòng). Dùng Xuất Excel để xem đầy đủ." (`limit` mặc định gửi 1000; xem Q-11).
   - `notes[]`: `TaxAlertCard(Info)` gập một dòng "Ghi chú ({N})" mở ra danh sách `notes` (bodyMedium). Với S1A/S2A/S2B/S2C các ghi chú gồm câu "tham khảo" của dòng thuế (spec 16 điểm 45): **bắt buộc hiển thị**, không được đặt sau thao tác gập mặc định ẩn; nên mở sẵn khi có chữ "tham khảo".
6. **Bảng** (mục 7.2).
7. `AppBottomActionBar`: `AppPrimaryButton` "Xuất Excel" (56dp, `loading` khi đang xuất, chữ đổi "Đang xuất..."), cùng dòng giải thích nhỏ phía trên khi mờ.

### 7.2. Bảng cuộn ngang trên điện thoại

Mục tiêu: đọc được sổ nhiều cột trên màn dọc, một tay.
- Cuộn dọc bằng `LazyColumn`; cuộn ngang **dùng chung một `ScrollState`** cho hàng tiêu đề và các hàng dữ liệu. **Hàng tiêu đề ghim** (`stickyHeader`) cao tối thiểu 48dp, nhãn cột `labelLarge`, tối đa 3 dòng, cạnh trên có dòng nhỏ `ref` (mã cột, ví dụ "A", "B") `labelMedium`. **Cột đầu ghim bên trái** (thường là ngày/số chứng từ/tên hàng; Dev dùng `columns[0]`), rộng cố định 120dp, để người dùng luôn biết đang đọc dòng nào khi cuộn ngang.
- Chiều rộng cột theo `kind` (token mới `PosSize.bookColText = 160dp`, `bookColMoney = 128dp`, `bookColQty = 104dp`); không dùng dp rời. Số căn phải (`MoneyText`, `MoneyTextStyles.row()`, số âm có dấu − thật), chữ căn trái (`maxLines = 2`, rút gọn cuối), `qty` căn phải hiển thị nguyên chuỗi máy chủ trả (3 chữ số thập phân, không đổi sang số dấu phẩy động).
- Kiểu hàng theo `row_type`:
  - `DATA`: nền thẻ, vạch phân cách mảnh `outlineVariant`, cao tối thiểu 48dp, **chạm được** (mở bảng đáy chi tiết dòng, 7.3). Nền xen kẽ nhẹ để dóng ngang.
  - `SECTION`: dải nhãn rộng suốt bảng (không chia cột), nền `surfaceContainerHigh`, chữ `labelLarge` đậm; giá trị lấy từ khóa cột đầu.
  - `SUBTOTAL`: chữ đậm, nền `surfaceContainer`, không chạm được.
  - `TOTAL`: nền `statusTone(Info).container`, chữ `titleSmall` đậm, `MoneyTextStyles.medium()`; ghim cuối danh sách (hàng cuối của `LazyColumn`, không ghim cố định).
- Ô giá trị `null`: "—". Không tự cộng trừ ở máy; mọi tổng lấy từ máy chủ.
- Dấu hiệu còn cột bên phải: bóng mờ nhẹ mép phải khi chưa cuộn hết [ĐỀ XUẤT]; ngoài ra cột cuối cắt nửa chiều rộng như dấu hiệu tự nhiên.
- Hỗ trợ trợ năng: mỗi hàng `DATA` có `contentDescription` gộp "nhãn cột: giá trị, ...".
- `fontScale >= 1.3`: giữ bảng, nhưng ưu tiên bảng đáy chi tiết dòng (7.3) làm đường đọc chính; hiện gợi ý một lần "Chạm một dòng để xem đầy đủ".

### 7.3. Bảng đáy "Chi tiết dòng" [ĐỀ XUẤT]
`ModalBottomSheet` (bo `PosRadius.sheetTop`) mở khi chạm hàng `DATA`: danh sách `TaxKeyValueRow` theo thứ tự `columns` (nhãn trái, giá trị phải, mã cột trong chip nhỏ), chỉ đọc, kéo xuống để đóng, nút "Đóng" 48dp. Mục đích: đọc một dòng không cần cuộn ngang. Có thể bỏ khỏi lát đầu mà không ảnh hưởng nghiệp vụ.

### 7.4. Xuất Excel qua bảng chia sẻ
- Nút "Xuất Excel" dùng cùng kỳ đang chọn; gọi `GET /tax/books/{code}?from=&to=&format=xlsx` (không `limit`: máy chủ cho tối đa 50.000 dòng, quá thì cắt và ghi "truncated" trong tệp). Biến thể `safeApiCall` cho `ResponseBody` đã có (như `exportDeclaration`).
- Tệp: ghi bằng `TaxExportSharer.save(ExportedTaxFile)` (thư mục `cacheDir/tax_export/`, đã có `file_paths.xml`), tên lấy từ header `Content-Disposition` (ví dụ `s2a-2026-01-01-2026-03-31.xlsx`, qua `safeTaxExportFileName`), dự phòng `so-{code}-{from}-{to}.xlsx`; sau đó `shareChooser(ReceiptFile(uri, mime), title "Chia sẻ sổ sách")`. Mở bảng chia sẻ hệ thống; không có nút "Lưu về máy" riêng.
- Chống bấm đúp: `loading` + khóa thêm 3 giây sau lỗi 429.
- Bảng hiển thị: chỉ bật khi đã tải bảng thành công và kỳ hợp lệ? **Không**: xuất không cần xem trước; chỉ cần kỳ hợp lệ và có mạng. Nhưng vẫn dựa trên dữ liệu bản xem đang chọn để tránh xuất kỳ khác với kỳ đang thấy.
- Nhân quả lỗi:

| Mã | HTTP | Hiển thị |
|---|---|---|
| `RATE_LIMITED` | **429** | Toast `m11_book_err_rate` "Đang có lượt xuất khác. Hãy thử lại sau vài giây." Giới hạn: tối đa 2 lượt đang chạy mỗi tiến trình máy chủ, 1 lượt mỗi cửa hàng. Nút bấm lại được sau 3 giây. **Không** tự thử lại ngầm (tránh bão yêu cầu); không phải lỗi nghiêm trọng, không `ArtErrorState` |
| `PERMISSION_DENIED` | 403 (`details.book`) | Toast "Bạn không có quyền xuất sổ này"; làm mới quyền; thoát B2 về B1 nếu quyền đã mất |
| `VALIDATION_FAILED` | 400 | trường `from`/`to`: lỗi dưới ô tương ứng, con trỏ (focus) về ô lỗi; mã sổ sai: toast chung |
| mạng/5xx | — | Toast "Không xuất được tệp. Hãy thử lại." / "Không có kết nối mạng." |
| Thành công | 200 | Bảng chia sẻ mở ngay; không toast thêm (bài học M9) |

- **Hết hạn thuê bao**: xuất vẫn dùng được [ĐÃ CHỐT]. **Mất mạng**: "Xuất Excel" mờ + dòng "Cần có mạng để xuất tệp." (tái dùng `m11_exp_needs_network`).

### 7.5. Quyền và lỗi khi xem

| Tình huống | Hiển thị |
|---|---|
| `403 PERMISSION_DENIED` với `details.book` (thiếu số dư hoặc `product.write`) | `ArtErrorState` loại Forbidden "Bạn không có quyền xem sổ này" + nút "Về danh sách sổ"; làm mới quyền |
| `400 VALIDATION_FAILED` (khoảng ngày) | Lỗi ngay dưới ô "Đến ngày" |
| Kỳ không có bộ luật hiệu lực | **HTTP 200** (spec 16 điểm 46): hiển thị sổ bình thường; ghi chú máy chủ "Chưa có bộ luật cho kỳ này" nằm trong `notes`. Không là lỗi |
| Rỗng | Kỳ không có dòng: xem bảng bốn trạng thái |

### 7.6. Vùng chạm và thứ tự di chuyển
Back 48 -> chip kỳ nhanh (48) -> "Từ ngày" (56) -> "Đến ngày" (56) -> thẻ "Cửa hàng" (đầu gập, 48) -> khối ghi chú (đầu gập, 48) -> các hàng bảng (>= 48) -> "Xuất Excel" (56). Ô ngày đã có dữ liệu: chạm mở bộ chọn tại ngày hiện có; sau lỗi, focus về ô lỗi (cuộn về khối chọn kỳ nếu đang cuộn xa). Không tự đặt con trỏ khi mở màn.

### 7.7. Bốn trạng thái

| Trạng thái | Hiển thị |
|---|---|
| Đang tải | Khung xương dạng bảng: hàng tiêu đề + 6 hàng chiều cao 48dp (`ShimmerBlock`), giữ khối chọn kỳ; đổi kỳ giữ bảng cũ mờ nhẹ + thanh tiến độ mảnh |
| Rỗng | `rows` rỗng (hoặc chỉ `SECTION`/`TOTAL` không có `DATA`): `EmptyArt(TableChart, badges=false)` "Không có số liệu trong kỳ này" + câu "Hãy chọn kỳ khác hoặc kiểm tra dữ liệu bán hàng." Không có nút xuất mờ? **Giữ "Xuất Excel" bật** (tệp có tiêu đề và tổng 0) nhưng chú thích "Tệp sẽ không có dòng dữ liệu" |
| Lỗi | Không tải được: `TaxLoadErrorState` (Network/Server) + "Thử lại" (giữ kỳ đang chọn); 403: xem 7.5; làm mới lỗi khi đã có bảng: toast, giữ bảng; 429: chỉ khi xuất, xem 7.4 |
| Thành công | Bảng; xuất xong: bảng chia sẻ hệ thống |
| Vô hiệu theo quyền/gói | Không có nút ghi ở màn sổ. Hết hạn: không vô hiệu gì. Mất mạng: "Xuất Excel" mờ, chọn kỳ không gọi API mới, bảng đã tải vẫn xem được |

---

## 8. Chuỗi cần có (khóa `strings_m11.xml`, tiền tố `m11_einv_` cho hóa đơn, `m11_book_` cho sổ)

Dùng lại khóa sẵn có khi trùng nghĩa: `m11_retry`, `m11_loading`, `m11_banner_read_only`, `m11_banner_offline`, `m11_einvoice_*`, `m11_warn_einvoice_*`, `m11_exp_needs_network`, `m11_exp_err_network`, `m11_exp_err_server`, `m11_exp_err_rate` (có thể dùng chung cho sổ nếu muốn, hoặc khóa riêng dưới đây).

### 8.1. Hóa đơn điện tử

| Khóa | Giá trị |
|---|---|
| `m11_einv_title` | Hóa đơn điện tử |
| `m11_ov_link_einv` / `m11_ov_link_einv_pending` | Hóa đơn điện tử / %1$s hóa đơn chưa phát hành |
| `m11_einv_subtitle_year` | Năm %1$d |
| `m11_einv_filter_all`, `_pending`, `_failed`, `_issued`, `_cancelled` | Tất cả / Chờ / Lỗi / Đã phát hành / Đã hủy |
| `m11_einv_filter_kind`, `m11_einv_filter_kind_value` | Loại / Loại: %1$s |
| `m11_einv_filter_clear` | Xóa lọc |
| `m11_einv_status_pending`, `_issued`, `_failed`, `_cancelled` | Chờ phát hành / Đã phát hành / Lỗi / Đã hủy |
| `m11_einv_kind_original`, `_adjustment`, `_replacement`, `_info_adjustment` | Hóa đơn gốc / Điều chỉnh / Thay thế / Điều chỉnh thông tin |
| `m11_einv_chip_overdue` | Quá hạn phát hành |
| `m11_einv_chip_needs_adjust` | Cần hóa đơn điều chỉnh |
| `m11_einv_unknown_code` | (không rõ mã) |
| `m11_einv_series_number` | Ký hiệu %1$s · Số %2$s |
| `m11_einv_row_created` | Tạo lúc %1$s |
| `m11_einv_row_attempt` | Đã thử %1$d lần · Thử lại lúc %2$s |
| `m11_einv_row_attempt_now` | Đã thử %1$d lần · Sắp thử lại |
| `m11_einv_row_sending` | Đang gửi |
| `m11_einv_row_issued_at` | Phát hành %1$s |
| `m11_einv_loaded_count` | Đã tải %1$d hóa đơn |
| `m11_einv_open_missing` | Hóa đơn bán thiếu hóa đơn điện tử |
| `m11_einv_reg_overdue_title` | Đã quá hạn đăng ký hóa đơn điện tử |
| `m11_einv_reg_overdue_msg` | Hạn là %1$s. Hóa đơn bán ra từ ngày bắt buộc cần có hóa đơn điện tử. |
| `m11_einv_reg_required_msg` | Cần đăng ký hóa đơn điện tử, hạn %1$s. |
| `m11_einv_reg_rejected_title` | Nhà cung cấp không tiếp nhận đăng ký |
| `m11_einv_reg_accepted` | Đã đăng ký |
| `m11_einv_reg_no_taxcode` | Cửa hàng chưa có mã số thuế. Cập nhật ở Thông tin cửa hàng. |
| `m11_einv_reg_load_error` | Không tải được trạng thái đăng ký |
| `m11_einv_empty_title`, `_msg` | Chưa có hóa đơn điện tử nào / Hóa đơn điện tử được tạo tự động sau khi bạn đăng ký và có đơn bán hoàn tất. |
| `m11_einv_empty_filtered` | Không có hóa đơn khớp bộ lọc |
| `m11_einv_load_more_error` | Không tải thêm được |
| `m11_einv_detail_amount` | Giá trị hóa đơn |
| `m11_einv_detail_vat_noted_yes`, `_no` | Có ghi chú giảm thuế GTGT / Không có ghi chú giảm thuế GTGT |
| `m11_einv_retry_card` | Thử lại gửi |
| `m11_einv_attempt` | Số lần thử |
| `m11_einv_next_attempt` | Lần thử tiếp theo |
| `m11_einv_no_auto_retry` | Không có lượt tự thử. Bấm Thử lại để gửi lại. |
| `m11_einv_outbox_state` | Trạng thái gửi |
| `m11_einv_outbox_pending`, `_sending`, `_none` | Đang chờ / Đang gửi / Không có lượt gửi đang chạy |
| `m11_einv_last_error` | Lỗi gần nhất |
| `m11_einv_retry_hint` | Hệ thống tự thử lại theo lịch. Bạn có thể bấm Thử lại nếu cần gửi sớm hơn. |
| `m11_einv_missing_alert` | Hóa đơn này chưa phát hành được sau nhiều lần thử hoặc bị từ chối. Hãy kiểm tra lỗi bên dưới. |
| `m11_einv_links` | Liên kết |
| `m11_einv_adjusts_original`, `m11_einv_open_original` | Điều chỉnh cho hóa đơn gốc / Xem hóa đơn gốc |
| `m11_einv_return_order`, `m11_einv_open_return` | Gắn với phiếu trả hàng / Xem phiếu trả |
| `m11_einv_open_sale` | Xem hóa đơn bán %1$s |
| `m11_einv_needs_adjust_msg` | Phiếu trả hàng của hóa đơn này đang có hóa đơn điều chỉnh chưa phát hành. |
| `m11_einv_issue_info` | Thông tin phát hành |
| `m11_einv_tax_authority_code`, `m11_einv_provider_ref`, `m11_einv_issued_at`, `m11_einv_first_failed` | Mã của cơ quan thuế / Mã nhà cung cấp / Phát hành lúc / Lỗi lần đầu lúc %1$s |
| `m11_einv_copy`, `m11_einv_copied` | Sao chép / Đã sao chép |
| `m11_einv_see_more` | Xem thêm |
| `m11_einv_history` | Lịch sử gửi |
| `m11_einv_history_row` | Lần %1$d · %2$s |
| `m11_einv_btn_retry`, `m11_einv_btn_retry_busy` | Thử lại gửi / Đang gửi... |
| `m11_einv_why_read_only`, `_offline`, `_sending` | Gói đã hết hạn / Cần có mạng / Đang gửi, hãy chờ |
| `m11_einv_retry_requeued`, `_due_now` | Đã đưa vào hàng đợi gửi lại / Sẽ gửi ngay trong ít phút |
| `m11_einv_retry_none` | Chưa thể gửi sớm hơn lúc này. Hệ thống vẫn tự thử lại theo lịch. |
| `m11_einv_err_not_registered` | Cửa hàng chưa đăng ký hóa đơn điện tử, chưa thể gửi lại. |
| `m11_einv_err_not_allowed` | Hóa đơn đã phát hành hoặc đã hủy |
| `m11_einv_err_not_found`, `m11_einv_back` | Không tìm thấy hóa đơn điện tử / Quay lại |
| `m11_einv_err_network` | Không có kết nối mạng |
| `m11_einv_miss_title`, `_subtitle` | Thiếu hóa đơn điện tử / %1$s - %2$s |
| `m11_einv_miss_count_label` | Hóa đơn chưa có hóa đơn điện tử |
| `m11_einv_miss_truncated` | Danh sách bị cắt ở mức tối đa. Hãy thu hẹp khoảng ngày để thấy đủ. |
| `m11_einv_miss_chip_no_einvoice` | Chưa tạo |
| `m11_einv_miss_msg_no_einvoice` | Chưa có hóa đơn điện tử. Có thể do bán trước khi đăng ký hoặc hệ thống chưa quét tới. |
| `m11_einv_miss_msg_pending` | Đang chờ gửi, đã thử %1$d lần. |
| `m11_einv_miss_msg_cancelled` | Hóa đơn điện tử đã bị hủy, chưa có bản thay thế. |
| `m11_einv_miss_completed` | Hoàn tất %1$s |
| `m11_einv_miss_empty_title`, `_msg` | Không có hóa đơn nào thiếu / Mọi hóa đơn bán trong kỳ đều đã có hóa đơn điện tử. |
| `m11_einv_range_from`, `_to`, `_apply` | Từ ngày / Đến ngày / Áp dụng |
| `m11_einv_range_err_max` | Khoảng ngày tối đa 366 ngày |
| `m11_einv_range_year`, `_quarter`, `_30d` | Năm nay / Quý này / 30 ngày qua |

### 8.2. Sổ sách

| Khóa | Giá trị |
|---|---|
| `m11_ov_link_books`, `m11_ov_link_books_desc` | Sổ sách và bảng kê / Xem và xuất Excel |
| `m11_book_list_title` | Sổ sách và bảng kê |
| `m11_book_list_note` | Số liệu trong sổ lấy từ dữ liệu bán hàng. Số thuế chính thức là số trên tờ khai. |
| `m11_book_group_revenue`, `m11_book_group_other` | Sổ doanh thu / Sổ và bảng kê khác |
| `m11_book_name_s1a`, `_s2a`, `_s2b`, `_s2c`, `_s2d`, `_s2e`, `_bk_stk`, `_bk_htk` | Sổ doanh thu bán hàng hóa, dịch vụ (S1a-HKD) / ... (S2a-HKD) / ... (S2b-HKD) / Sổ chi tiết doanh thu, chi phí (S2c-HKD) / Sổ chi tiết vật liệu, dụng cụ, sản phẩm, hàng hóa (S2d-HKD) / Sổ chi tiết tiền (S2e-HKD) / Bảng kê thông báo số tài khoản, số hiệu ví điện tử (01/BK-STK) / Bảng kê hàng tồn kho, máy móc, thiết bị (01/BK-HTK) |
| `m11_book_need_balance`, `m11_book_need_product` | Cần quyền xem số dư / Cần quyền quản lý hàng hóa |
| `m11_book_cfg_error` | Không tải được cấu hình |
| `m11_book_period_none` | Bảng kê hiện tại, không theo kỳ |
| `m11_book_period_all` | Xem tất cả |
| `m11_book_chip_quarter`, `_prev_quarter`, `_month`, `_year` | Quý này / Quý trước / Tháng này / Năm nay |
| `m11_book_from`, `m11_book_to` | Từ ngày / Đến ngày |
| `m11_book_err_range_max` | Khoảng ngày tối đa 366 ngày |
| `m11_book_err_range_future` | Không chọn ngày trong tương lai |
| `m11_book_to_adjusted` | Đã chỉnh ngày kết thúc |
| `m11_book_store_card` | Cửa hàng |
| `m11_book_assumed_note` | Cách bố trí cột của sổ này do hệ thống đặt, chưa chắc đúng mẫu chính thức. |
| `m11_book_truncated` | Sổ có nhiều dòng hơn mức hiển thị (%1$d dòng). Dùng Xuất Excel để xem đầy đủ. |
| `m11_book_notes` | Ghi chú (%1$d) |
| `m11_book_row_tap_hint` | Chạm một dòng để xem đầy đủ |
| `m11_book_detail_title`, `m11_book_detail_close` | Chi tiết dòng / Đóng |
| `m11_book_btn_export`, `m11_book_btn_export_busy` | Xuất Excel / Đang xuất... |
| `m11_book_export_empty_hint` | Tệp sẽ không có dòng dữ liệu. |
| `m11_book_export_needs_network` | Cần có mạng để xuất tệp. |
| `m11_book_share_title` | Chia sẻ sổ sách |
| `m11_book_err_rate` | Đang có lượt xuất khác. Hãy thử lại sau vài giây. |
| `m11_book_err_permission` | Bạn không có quyền xem sổ này. |
| `m11_book_err_permission_export` | Bạn không có quyền xuất sổ này. |
| `m11_book_back_list` | Về danh sách sổ |
| `m11_book_err_server`, `m11_book_err_network` | Không xuất được tệp. Hãy thử lại. / Không có kết nối mạng. |
| `m11_book_empty_title`, `_msg` | Không có số liệu trong kỳ này / Hãy chọn kỳ khác hoặc kiểm tra dữ liệu bán hàng. |
| `m11_book_col_assumed_mark` | * |

---

## 9. Ánh xạ với đặc tả (BR, UI-xx, spec, ADR)

| Thành phần | Tham chiếu |
|---|---|
| Ẩn mục theo cờ, `tax.view` xem / `tax.manage` ghi | UI-02 (ẩn theo quyền), ADR 7.1, spec 16 điểm 14 |
| Hết hạn thuê bao: vô hiệu thử lại, vẫn xem và xuất sổ | UI-09 (biểu ngữ hết hạn), BR-SUB-03, spec 16 điểm 15, 47 |
| Mất mạng cần mạng, không bộ đệm, nút mờ | UI-01, AGENT_FRONTEND mục 6, 8 |
| Chặn bấm đúp thử lại và xuất | UI-04 (nút chốt có trạng thái đang gửi) |
| Bốn trạng thái mọi màn | UI-05 (tải, rỗng, lỗi, thành công) |
| Vùng chạm 48dp, lề 16dp, chữ không dưới 12sp | UI-06, UI-07 |
| Màu theo nghĩa kèm chữ (Warning chờ, Error lỗi, Success phát hành) | UI-08 |
| Ô ngày: bộ chọn, ngày kết thúc không trước ngày bắt đầu | quy tắc chống lỗi nhập; `check_period` (400 `VALIDATION_FAILED`, 366 ngày) |
| Không nút ghi nợ, không nút đồng bộ số dư | quy tắc dự án; không có ở mọi màn của lát này |
| Trạng thái hóa đơn, kỳ thử lại, 6 lần/giờ | spec mục 8, 16 điểm 7, ADR 9.3, 9.4; `service.MAX_RETRIES_PER_HOUR` |
| Hóa đơn điều chỉnh gắn trả hàng | spec 16 điểm 26, ADR 12.2; `invoice_einvoices.kind`, `return_order_id`, `original_id` |
| Màn thiếu hóa đơn, không xuất bù | spec 16 điểm 38, Q5, ADR 9.x; `EINVOICE_MISSING` |
| Nghĩa vụ đăng ký, quá hạn khi hôm nay > hạn | spec 16 điểm 21; `EINVOICE_REGISTRATION_REQUIRED` (WARNING), `_OVERDUE` (CRITICAL) |
| Thử lại 422/409, mã lỗi | ADR 7.5 (`EINVOICE_NOT_REGISTERED`, `EINVOICE_RETRY_NOT_ALLOWED`) |
| Sổ nào ẩn khi lợi nhuận tắt | spec 16 điểm 51 (S2c, S2d, S2e còn gắn lợi nhuận, chưa đổi), `profit_method_enabled` |
| Quyền từng sổ | spec 16 điểm 47, `registry.BALANCE_BOOKS`, `PRODUCT_WRITE_BOOKS` |
| Dòng thuế sổ là "tham khảo" | spec 16 điểm 45 (Android phải hiển thị nhãn) |
| Kỳ không có bộ luật vẫn 200 | spec 16 điểm 46 |
| Xuất xlsx: 429, `no-store`, 50.000 dòng, 366 ngày | spec 16 điểm 48, `books_controller` |
| Chia sẻ tệp | spec thiết kế 1.3 (`TaxExportSharer`, `file_paths.xml`) |

Ghi chú về "UI-xx": các số UI-01..UI-22 trên chỉ ánh xạ theo ý nghĩa nêu trong spec thiết kế trước; chưa đối chiếu lại từng dòng `AGENT_FRONTEND.md` 11.2 trong lượt này (xem Q-12).

---

## 10. Tệp và composable gợi ý (Dev quyết định cuối)

```
data/remote/api/TaxApiService.kt          (+ einvoices(), einvoice(id), retryEinvoice(id), missing(from,to),
                                           registration(), book(code,from,to,limit): ApiEnvelope<BookDto>,
                                           bookXlsx(code,from,to): Response<ResponseBody>)
data/remote/dto/tax/EinvoiceDtos.kt       EinvoiceDto, EinvoicePageDto, EinvoiceDetailDto, OutboxDto, RetryDto,
                                           RegistrationDto, MissingDto, MissingItemDto
data/remote/dto/tax/BookDtos.kt           BookDto, BookColumnDto, BookStoreDto; rows: List<Map<String, Any?>>
                                           (cần bộ phân tích số nguyên an toàn; không để số tiền thành Double)
domain/model/tax/EinvoiceModels.kt, BookModels.kt
domain/repository/TaxRepository.kt        (+ các phương thức)
domain/usecase/tax/                       GetEinvoices, GetEinvoice, RetryEinvoice, GetMissingEinvoices,
                                           GetEinvoiceRegistration, GetBook, ExportBook
ui/feature/tax/einvoice/list/             TaxEinvoiceListScreen/ViewModel/Contract,
                                           components/EinvoiceCard.kt, EinvoiceFilterRow.kt, RegistrationAlert.kt
ui/feature/tax/einvoice/detail/           TaxEinvoiceScreen/ViewModel/Contract, components/RetryCard.kt, OutboxHistory.kt
ui/feature/tax/einvoice/missing/          TaxEinvoiceMissingScreen/ViewModel/Contract
ui/feature/tax/books/list/                TaxBookListScreen/ViewModel/Contract (BookCatalog.kt: danh mục sổ, quyền, cờ lợi nhuận)
ui/feature/tax/books/view/                TaxBookScreen/ViewModel/Contract, components/BookTable.kt, BookPeriodBar.kt,
                                           BookRowSheet.kt
ui/navigation/ScreenDestination.kt        (+ 5 route ở mục 1.4), AppNavGraph
ui/feature/tax/overview/                  TaxOverviewScreen: thêm 2 TaxShortcutRow; TaxEinvoiceCard chạm được
ui/feature/tax/components/TaxWarningLabels.kt  (nhãn EINVOICE_* đã có; thêm nhãn cho `warning` của hóa đơn)
res/values/strings_m11.xml                (chuỗi mục 8)
ui/theme/Dimens.kt                        PosSize.bookColText, bookColMoney, bookColQty
```
`PermissionChecker`: thêm `canViewBook(code)` (S2D và BK_HTK cần `product.write`, S2E và BK_STK cần `canViewBalances`), dựa trên cờ, không theo tên vai trò.

---

## 11. Gói việc nhỏ và tiêu chí nghiệm thu

Mỗi gói làm trọn trong một lượt; không gói nào đổi mã backend.

### Phần A: Hóa đơn điện tử
- **W-E1 Lớp dữ liệu.** DTO, `TaxApiService`, repository, ánh xạ sang model. Nghiệm thu: test ánh xạ với JSON mẫu có `null` ở `number`, `series`, `next_attempt_at`, `outbox_state`, `return_order_id`; mã `status`, `kind`, `reason` lạ không làm vỡ; tiền là `Long`; không ghi nội dung phản hồi ra log.
- **W-E2 Màn E1.** Danh sách, một hàng lọc, tải thêm, thẻ nghĩa vụ, bốn trạng thái. Nghiệm thu: lọc `FAILED` gọi đúng `status=FAILED`; chip và vạch trái đúng màu và có chữ; `overdue=true` hiện thẻ Error mà ứng dụng không tự so ngày; rỗng không có nút "tạo"; vùng chạm chip >= 48dp; ảnh chụp sáng/tối ở font 130%.
- **W-E3 Màn E2 và thử lại.** Chi tiết, lịch sử gửi, nút "Thử lại gửi". Nghiệm thu: nút ẩn khi chỉ `tax.view` và khi trạng thái `ISSUED`/`CANCELLED`; mờ + lý do khi hết hạn/mất mạng/`SENDING`; bấm hai lần chỉ gửi một yêu cầu (`loading`); `REQUEUED`/`DUE_NOW`/`NONE` đúng phản hồi; 409 `EINVOICE_RETRY_NOT_ALLOWED` tải lại; hóa đơn điều chỉnh hiện số tiền âm có dấu − thật và liên kết "Xem hóa đơn gốc" đi đúng `original_id`; không có nút PDF/XML.
- **W-E4 Màn E3.** Chọn kỳ + danh sách thiếu. Nghiệm thu: mặc định `01/01/năm -> hôm nay`; chọn khoảng 367 ngày bị chặn ngay dưới ô và không gọi API; `to` trước `from` không chọn được; `truncated` hiện cảnh báo; hàng `NO_EINVOICE` không chạm được; rỗng hiện trạng thái xanh "Không có hóa đơn nào thiếu".
- **W-E5 Chỗ vào + route.** Hai hàng ở S1, thẻ hóa đơn điện tử chạm được, `EINVOICE_MISSING` dẫn tới E3. Nghiệm thu: người không có cờ thuế không thấy hàng; từ Thêm đến E1 trong 3 chạm; Back về S1.
- **W-E6 [ĐỀ XUẤT, chỉ khi chủ dự án duyệt] Nút "Đăng ký hóa đơn điện tử".** `POST /tax/einvoices/registration`, hộp xác nhận (hủy là nút an toàn), lỗi `TAX_CODE_REQUIRED` (422), `TAX_CODE_TAKEN` (409), `EINVOICE_PROVIDER_UNAVAILABLE` (503), 400 định dạng. Nghiệm thu: chỉ `tax.manage` thấy; mờ khi hết hạn/mất mạng; nút có `loading`; lỗi trong hộp; sau thành công thẻ nghĩa vụ đổi.

### Phần B: Sổ sách
- **W-B1 Lớp dữ liệu sổ.** DTO `BookDto` (hàng là từ điển), `book()`, `bookXlsx()`. Nghiệm thu: hàng có `row_type` bất kỳ không làm vỡ; số tiền nguyên 10^13 giữ nguyên chính xác (không qua `Double`); `qty` giữ chuỗi 3 chữ số; test với JSON mẫu của S2a có dòng `SECTION`, `SUBTOTAL`, `TOTAL`.
- **W-B2 Danh mục sổ và màn B1.** `BookCatalog` (mã, tên, cần kỳ, quyền, thuộc nhóm lợi nhuận). Nghiệm thu: `profit_method_enabled=false` -> chỉ S1A, S2A, S2B; `true` -> hiện thêm sổ còn lại theo quyền: thiếu `product.write` ẩn S2D và BK_HTK; thiếu quyền số dư ẩn S2E và BK_STK; lỗi tải cờ -> chỉ 3 sổ cố định + "Thử lại"; không có biểu ngữ hết hạn.
- **W-B3 Màn B2: chọn kỳ và bảng.** Nghiệm thu: mặc định quý hiện tại; chip nhanh đặt đúng ngày; kỳ > 366 ngày chặn ngay dưới ô; bảng cuộn ngang với hàng tiêu đề ghim và cột đầu ghim; `SECTION`, `SUBTOTAL`, `TOTAL` đúng kiểu; số âm có dấu − thật và căn phải; `notes` có chữ "tham khảo" luôn thấy; `truncated` và `column_source=assumed` hiện cảnh báo; bốn trạng thái; 403 hiện `ArtErrorState` Forbidden.
- **W-B4 Xuất Excel.** Nghiệm thu: bảng chia sẻ hệ thống mở với tệp `.xlsx` đúng tên; bấm hai lần chỉ một yêu cầu; 429 hiện toast "Đang có lượt xuất khác..." và nút bấm lại được sau 3 giây, không tự thử lại; hết hạn thuê bao vẫn xuất được; mất mạng nút mờ; tên tệp qua `safeTaxExportFileName`; không có nội dung tệp trong log.
- **W-B5 Chi tiết dòng [ĐỀ XUẤT].** Bảng đáy khi chạm hàng `DATA`. Nghiệm thu: mọi cột đọc được ở font 130% mà không cuộn ngang; đóng bằng nút 48dp và kéo xuống.
- **W-QA Chốt.** Ma trận quyền x sổ (ADMIN, người chỉ `tax.view`, `tax.view` + `product.write`, `tax.view` + số dư), hết hạn, mất mạng, sáng/tối, font 130%; xoay màn không mất kỳ đã chọn.

---

## 12. Đề xuất, chưa duyệt
- Bảng đối chiếu doanh thu POS với hóa đơn điện tử đã phát hành theo quý (`GET /tax/einvoices/reconciliation`, tối đa 6 lần/phút/cửa hàng, 429): đã có API, chưa có màn. Gợi ý một màn "Đối chiếu quý" nối từ E1; giới hạn 429 dùng cùng cách trình bày như xuất sổ.
- Chip "Cần xử lý" trong E1 (gộp `FAILED` và `PENDING` quá hạn) cần backend hỗ trợ lọc nhiều trạng thái hoặc trả tổng đếm theo trạng thái.
- Thẻ số đếm (chờ, lỗi, đã phát hành) đầu E1: cần API đếm.
- Nút "Đăng ký hóa đơn điện tử" (W-E6).
- Bảng đáy chi tiết dòng sổ (W-B5), chip kỳ nhanh, bóng mờ báo còn cột bên phải.
- Ghim cột đầu của bảng sổ.

## 13. Câu hỏi mở về giao diện và hợp đồng API

| # | Câu hỏi | Gợi ý |
|---|---|---|
| Q-1 | Chỗ vào: chấp nhận hai hàng trong S1 (phương án đề xuất) hay thêm hàng riêng ở menu Thêm? | Giữ trong S1 |
| Q-2 | **Trường API thiếu:** `GET /tax/einvoices` không có tham số năm/ngày và không trả tổng đếm theo trạng thái; danh sách chỉ keyset. Có cần lọc theo năm và có tổng đếm (chờ/lỗi/phát hành) không? | Nên thêm `from`, `to` và `counts` ở backend; trước mắt UI không lọc năm |
| Q-3 | **Trường API thiếu:** hóa đơn gốc `needs_adjustment=true` nhưng không có liên kết ngược tới hóa đơn điều chỉnh; không có `GET ...?original_id=`. Cần để nhảy từ gốc sang điều chỉnh. | Thêm `original_id` làm bộ lọc, hoặc trả `adjustments[]` trong chi tiết |
| Q-4 | **Tải PDF/XML:** API không có endpoint. Chủ dự án có muốn thêm không (bộ mô phỏng có cấp bản thể hiện không)? | Chưa có thì không dựng nút |
| Q-5 | Cửa hàng chưa có MST (`tax_code_present=false`): có cần nút đi tới "Thông tin cửa hàng" để nhập MST không (lát sau)? | Nối tới màn cửa hàng nếu route đã có |
| Q-6 | `retry` trả `action = NONE` gộp ba nguyên nhân (chờ lịch, đang gửi, đủ 6 lần/giờ). Có muốn backend trả lý do để UI nói đúng không? | Nên có `reason` |
| Q-7 | `GET /tax/einvoices/missing` không trả `overdue`/hạn; thẻ nghĩa vụ ở E3 dùng `einvoice_status` và cảnh báo S1 đã tải. Có thể trả `einvoice_deadline`, `overdue` ở phản hồi này? | Nên thêm |
| Q-8 | `BK_STK` (bảng kê số tài khoản) có thực sự ẩn khi lợi nhuận tắt không? Spec 16 điểm 51 chỉ nêu S2c, S2d (BK_HTK), S2e. Và cờ `profit_method_enabled` có đủ để ẩn S2D khi hộ tính theo doanh thu và đã nhập tồn kho đầu kỳ không? | Chủ dự án quyết; spec đang ghi "quyết sau" |
| Q-9 | Mất mạng ở B1: hàng sổ mờ hay vẫn bấm được rồi báo lỗi ở B2? | Mờ + biểu ngữ |
| Q-10 | Máy chủ không chặn ngày tương lai ở sổ; UI có chặn chọn ngày tương lai không? | Chặn (không có số liệu) |
| Q-11 | `limit` mặc định gửi bao nhiêu (máy chủ mặc định 1000, tối đa 5000)? Có cần "Tải thêm" hay chỉ cảnh báo `truncated` và xuất Excel? Hiện không có con trỏ/phân trang cho sổ. | Giữ 1000 và cảnh báo |
| Q-12 | Chưa đối chiếu lại từng dòng UI-01..UI-22 của `AGENT_FRONTEND.md` 11.2 trong lượt này; cần BA/QA xác nhận số hiệu. | Kiểm trước khi QA |
| Q-13 | Hiển thị MST và địa chỉ cửa hàng trong B2 có chấp nhận được trên màn (không log)? | Chấp nhận, đã gập mặc định |
| Q-14 | Cột đầu ghim: dùng `columns[0]` có đúng nghĩa "định danh dòng" với cả 8 sổ không (S2e theo nhóm tài khoản, BK_STK)? Cần Dev thử với dữ liệu mẫu. | Có thể tắt ghim theo sổ |

# M9 — Nâng cấp thị giác (Visual Polish): Thu chi và Sổ quỹ

- Phiên bản: 1.0 (UI/UX, 2026-10-29). Đặc tả mô tả, **không có mã Compose hoàn chỉnh**; Dev-frontend cài đặt.
- Phạm vi: chỉ thị giác, bố cục, cảm giác, vi tương tác. **Không đổi luồng, quyền, API, mã lỗi, chuỗi nghiệp vụ.** Tương thích `m9-design.md` (không sửa file đó). Khi hai file lệch nhau ở chỗ bố cục, file này thắng ở phần "hình thức"; `m9-design.md` thắng ở phần "hành vi".
- Đầu vào đã đọc: ảnh chụp thật `screenshots/m9-retest/*` và `screenshots/m9/*` (sáng, tối, font 130%, font 200%), mã `ui/theme`, `ui/common`, `ui/feature/cashbook/**`, `more/components/CashbookMenuSection.kt`, `UIRule.md`, `UISkill.md`, `m9-design.md`.
- Ràng buộc kỹ thuật đã kiểm: Compose BOM 2024.09.00 (Compose 1.7, Material 3 1.3): có `Modifier.animateItem()`, `stickyHeader` (đánh dấu `@OptIn(ExperimentalFoundationApi)`), `FlowRow` (`@OptIn(ExperimentalLayoutApi)`), `material-icons-extended`. Không thêm thư viện nào.
- Quy ước nhãn: **[MỚI]** thành phần/token cần tạo; **[SỬA]** sửa thành phần có sẵn (chỉ thêm tham số có giá trị mặc định = hành vi cũ); **[GIỮ]** giữ nguyên.

---

## 0. Phương hướng thị giác (tóm tắt)

Hướng: **"Sổ quỹ biên lai"**. Giữ đầu trang teal (nhận diện thương hiệu, đã đẹp) nhưng biến phần thân thành các **thẻ có chiều sâu nhẹ**, **số tiền là nhân vật chính**, và **một ngôn ngữ màu - biểu tượng cố định cho Chi và Thu** dùng ở mọi nơi (ô biểu tượng, nút, thanh tỉ lệ, dòng sổ cái, thanh phân rã).

Năm ý chính:
1. **Chi và Thu có danh tính riêng** (màu + biểu tượng + dấu +/−), nhưng **không dùng đỏ cho Chi** (đã chốt C-7: đỏ chỉ dành cho lỗi, xóa, hủy). Chi = tông chàm (indigo) mới; Thu = xanh lá (đã có). Chữ số tiền Chi vẫn `onSurface` đậm (đúng C-7), Thu `successContent()`; màu mới chỉ ở ô biểu tượng, nút, thanh, chấm timeline.
2. **Mật độ thông tin tốt hơn**: nhóm phiếu theo ngày trong một thẻ chung (không mỗi phiếu một khung viền), tiêu đề ngày dính đỉnh kèm tổng ngày, hàng 2 dòng (danh mục + số tiền; tài khoản · giờ), mã phiếu nhỏ tách riêng.
3. **Form có điểm nhấn**: ô số tiền cỡ lớn căn giữa, định dạng ngàn ngay khi gõ, gợi ý cộng nhanh; ô được nhóm theo "Phân loại" và "Chi tiết".
4. **Chi tiết phiếu như tờ biên lai**: số tiền hero, đường đứt nét có khuyết hai bên, dòng sổ cái dạng timeline, khu vực nguy hiểm riêng cho "Hủy phiếu".
5. **Báo cáo có hình**: thẻ hero "Tồn cuối kỳ", thanh Thu-Chi tỉ lệ, thanh phân rã theo loại, vẽ bằng `Canvas`, có mô tả cho trình đọc màn hình.
Cảm giác: chuyển động ngắn (100-450 ms), tôn trọng "giảm chuyển động", không chặn thao tác ở quầy.

---

## 1. Đánh giá hiện trạng (từ ảnh chụp thật; ghi rõ cái đã kiểm lại và cái bổ sung)

Đo theo ảnh 900x2000 hiển thị (2,5 px = 1 dp; màn tham chiếu 360x800dp).

| # | Màn | Quan sát | Mức |
|---|---|---|---|
| O-1 | S1 sáng/tối | Kiểm lại: thẻ tổng chỉ chữ, thẻ phiếu viền mảnh đều nhau, không chiều sâu. Bề mặt tối: thẻ gần như trùng nền (`surface` 161C20 trên `background` 0F1417), chỉ có viền | Trung bình |
| O-2 | S1 | Kiểm lại: icon chi/thu là cùng một vòng tròn xám `surfaceVariant`, chỉ khác chiều mũi tên; mã `PC000012` nằm cùng dòng phụ và bị cắt thành `PT0…`, `PT000…`; có phiếu 3 dòng (tên người, `CHI-THIEU`) làm hàng cao không đều | Cao |
| O-3 | S1 | **Bổ sung**: phần đầu (hero + thẻ tổng + hàng lối tắt + phân đoạn + chip) chiếm khoảng 420dp, tức hơn nửa màn; phiếu đầu tiên bắt đầu ở y = 440dp (800dp màn). Ở màn nhỏ 360x640dp gần như không thấy phiếu nào khi mở | Cao |
| O-4 | S1 | **Bổ sung**: không có tổng theo ngày; tiêu đề ngày chỉ là chữ xám nhỏ, không dính đỉnh | Trung bình |
| O-5 | S1 | **Bổ sung**: hai nút đáy khác tông sáng/tối: sáng = Chi đặc teal, Thu nhạt xanh băng; tối = Chi teal-nhạt đặc, Thu xanh navy đậm. Hai nút trông có "độ quan trọng" khác nhau và màu không gắn với ý nghĩa thu/chi | Cao |
| O-6 | S1 font 200% | **Bổ sung**: nút đáy "Chi tiền" xuống dòng 2 và biểu tượng lệch ra khỏi chữ; ô "Thu khác" trong phân đoạn xuống dòng; "810.000 đ" tách chữ "đ" xuống dòng riêng (xấu, dễ hiểu nhầm); tên danh mục bị cắt "Tiền điệ…" để nhường chỗ cho số tiền; chip "Tài khoản" rớt ra ngoài mép (cuộn ngang, không có dấu hiệu còn nữa) | Cao |
| O-7 | S1 | Hàng lối tắt "Báo cáo sổ quỹ" và "Danh mục" dùng hai nút viền to, có trọng lượng thị giác ngang bộ lọc, chiếm 60dp | Thấp |
| O-8 | S1 lỗi | Khối lỗi: vòng tròn xám + dấu "!" đỏ nhỏ, một câu, nút "Thử lại" viền; đơn điệu và không phân biệt lỗi mạng với lỗi máy chủ | Thấp |
| O-9 | S2 | Kiểm lại: 4 ô giống hệt nhau (cao 48dp, viền, nhãn xám phía trên); "Số tiền" chỉ cỡ chữ thường 16sp, nhìn như ô ghi chú; không nhóm; helper "Tối đa 10.000.000.000.000 đ" chiếm dòng chính ngay dưới ô như một cảnh báo | Cao |
| O-10 | S2 | Ô "Thời điểm" là ô thả xuống mặc dù chỉ có hai trường hợp thường dùng (Bây giờ / ngày khác). Hộp chọn ngày là Date Picker tiếng Anh ("Select date", "Oct 29, 2026"): đây là hệ thống không theo ngôn ngữ ứng dụng (ghi nhận, không sửa trong phạm vi này; xem Q-9) | Trung bình |
| O-11 | S2 | Bảng chọn danh mục: chỉ là hai dòng chữ trơn, không có điểm nhấn chọn/khác biệt; không có dấu hiệu thể loại | Thấp |
| O-12 | S2 xác nhận | Hộp xác nhận: tiêu đề, số tiền `+50.000 đ` cùng cỡ gần bằng tiêu đề, ba cặp nhãn-giá trị xếp dọc; chưa có cảm giác "biên lai" | Trung bình |
| O-13 | S3 | Kiểm lại: thẻ thông tin là danh sách nhãn-giá trị dọc 6 cặp (cao khoảng 300dp), đọc mỏi; mỗi nhãn một dòng riêng. Khoảng trống lớn giữa timeline và nút đáy. Số tiền hero nằm trong hero teal nhưng chip trạng thái "ĐÃ GHI" tối và chìm | Trung bình |
| O-14 | S3 | Dòng sổ quỹ chỉ là một thẻ một dòng; không thấy mối quan hệ gốc → đối ứng khi phiếu bị hủy | Trung bình |
| O-15 | S4 | Hộp hủy tối: vòng đỏ + tam giác cảnh báo (tốt), nhưng đoạn giải thích 3 dòng chữ xám nhạt sát nhãn "Lý do hủy"; nút "Hủy phiếu" bị vô hiệu thành xám phẳng nên không còn nhận ra là nút nguy hiểm | Trung bình |
| O-16 | S5 | Kiểm lại + **bổ sung**: mỗi hàng đều có nhãn "ĐANG DÙNG" xanh dù bộ lọc đang là "Đang dùng" (thừa, chiếm chỗ); hai nhãn xếp dọc bên phải khiến hàng 70dp nhưng nội dung thưa; không có biểu tượng | Trung bình |
| O-17 | S6 | Kiểm lại: thẻ 2x2 đều nhau, chỉ "Tồn cuối kỳ" có nền; không biểu đồ; hai dòng chú thích dài xám ngay dưới thẻ | Trung bình |
| O-18 | S6 | **Bổ sung**: dòng sổ cái chen nhau: giờ, chip loại, mô tả, số tiền, "Số dư sau" xếp 3 cột; mô tả "Số dư đầu kỳ" và "Thu tiền hóa đơ…" bị ép vào cột hẹp và cắt chữ (cột giữa chỉ còn ~65dp) | Cao |
| O-19 | S6 | **Bổ sung**: hàng chip kỳ: "Tùy chọn" bị cắt giữa chữ ở mép phải, không có dấu hiệu cuộn; chọn "Tùy chọn" không thấy khoảng ngày đã chọn ngoài phụ đề hero | Trung bình |
| O-20 | S6 | "Theo loại giao dịch" chỉ là một dòng tiêu đề có mũi tên; không xem trước dữ liệu | Thấp |
| O-21 | Menu Thêm | Kiểm lại: hai nút Chi/Thu dùng `Button` và `FilledTonalButton` của theme nên chủ ý "chính/phụ" nhưng màu đảo khi sang tối (Chi sáng, Thu tối) | Cao |
| O-22 | Toàn M9 | Trạng thái rỗng: biểu tượng 48dp trơn; tải: khung xương chớp mờ (alpha 0,3-0,7) không đúng khuôn hàng mới; không có phản hồi chuyển động sau khi lưu/lọc | Trung bình |
| O-23 | Toàn M9 | Tiêu đề hero tốt; hero ở màn tối rất tối và hơi tách khỏi thân (thân gần đen) | Thấp |

Điểm đã tốt, giữ: hero gradient teal (`AppHero`), font Inter, dấu trừ thật "−", bố cục một cột, vùng chạm 48dp, hộp thoại hủy có biểu tượng cảnh báo.

---

## 2. Ngôn ngữ thị giác chung cho M9

### 2.1. Ngữ nghĩa màu Chi / Thu / Đối ứng / Trạng thái

**Quyết định chốt trong phạm vi tài liệu này**: không đảo C-7. Chi **không đỏ**.

Token mới trong `ui/theme/Color.kt` (hằng số màu, nơi duy nhất có hex) và hàm đọc theo giao diện trong `ui/theme/SemanticContent.kt` (như `successContent()`).

| Token (Color.kt) | Sáng | Tối | Dùng cho | Tương phản |
|---|---|---|---|---|
| `ExpenseAccentLight` / `ExpenseAccentDark` | `#4B55C8` / `#A5ADFF` | | Biểu tượng Chi, nền nút Chi, thanh Chi, chấm timeline Chi. **Không dùng làm chữ số tiền** (số tiền Chi vẫn `onSurface`, C-7) | Sáng: 6,1:1 trên trắng; tối: 8,2:1 trên `surface` 161C20 |
| `ExpenseOnAccentLight` / `Dark` | `#FFFFFF` / `#1A1F5C` | | Chữ/biểu tượng trên nền nút Chi | 6,1:1 / 8,5:1 |
| `ExpenseContainerLight` / `Dark` | `#E8EAFB` / `#2B3270` | | Nền ô biểu tượng Chi, nền nút Chi dạng tonal | tonal |
| `ExpenseOnContainerLight` / `Dark` | `#2E3690` / `#DDE0FF` | | Biểu tượng và chữ trên nền tonal Chi | 8,6:1 / 9,8:1 |

Ghi chú: các giá trị trên là điểm xuất phát đã ước lượng độ sáng tương đối; Dev đo lại bằng công cụ tương phản trước khi chốt, sai lệch cho phép trong ±0,3 nhưng **không được dưới 4,5:1 cho chữ và 3:1 cho biểu tượng/hình**.

Thu dùng token có sẵn, không thêm hex:

| Vai trò Thu | Sáng | Tối |
|---|---|---|
| Chữ số tiền, nhãn "THU" | `successContent()` (0A5C3D, ~8:1) | `successContent()` (4CD6A0, ~9:1) |
| Nền ô biểu tượng / tonal | `colorScheme.tertiaryContainer` (E7F6EF) | `tertiaryContainer` (0A5C3D) |
| Biểu tượng trên tonal | `successContent()` (7,5:1) | `colorScheme.onTertiaryContainer` (BFF0DB) |
| Nền nút đặc | `SuccessDark` (0A5C3D), chữ trắng (~8:1) | `colorScheme.tertiary` (4CD6A0), chữ `onTertiary` (00382A) |

Hàm đọc (trong `SemanticContent.kt`, **[MỚI]**):
- `enum class CashflowKind { Expense, Income, Reversal, Neutral }` (không phụ thuộc domain; feature ánh xạ `ExpenseType` và loại dòng sổ cái sang đây).
- `data class CashflowTone(accent: Color, onAccent: Color, container: Color, onContainer: Color)`.
- `@Composable fun cashflowTone(kind: CashflowKind): CashflowTone`:
  - `Expense`: bốn token Chi ở trên.
  - `Income`: bảng Thu ở trên (`accent` = nền nút đặc; chữ tiền dùng `successContent()`).
  - `Reversal` (dòng đối ứng hủy): `accent` = `SemanticWarning`, `container` = `WarningContainer` (tối: `SemanticWarning` alpha 0,22 trên `surface`), `onContainer` = `warningContent()`.
  - `Neutral`: `accent` = `onSurfaceVariant`, `container` = `surfaceContainerHigh`, `onContainer` = `onSurfaceVariant`.
- `@Composable fun amountTextColor(kind, voided)`: Thu -> `successContent()`; Chi -> `onSurface`; Reversal -> `warningContent()`; voided -> `onSurfaceVariant`. (Thay `amountColor` của `CashbookCommon.kt`, giữ hành vi C-7.)

**Không chỉ dựa vào màu** (bắt buộc ở mọi nơi hiện số tiền): luôn có (a) dấu "+" hoặc "−" thật, (b) biểu tượng khác hình (Chi = mũi tên lên `ArrowUpward`; Thu = mũi tên xuống `ArrowDownward`; Đối ứng = `Undo`; Cố định), (c) nhãn chữ ở dòng phụ hoặc trình đọc màn hình.

Trạng thái (huy hiệu), dùng `ChipTone`/`AppStatusChip` có sẵn:

| Huy hiệu | Chữ | Biểu tượng | Tông |
|---|---|---|---|
| Đã ghi | `m9_status_active` ("ĐÃ GHI") | `CheckCircle` 14dp | `Success` |
| Đã hủy | `m9_status_voided` ("ĐÃ HỦY") | `Block` 14dp | `Error` |
| Đối ứng | `m9_status_reversal` [MỚI] ("ĐỐI ỨNG") | `Undo` 14dp | `Warning` |
| Ngừng dùng (danh mục) | `m9_cat_status_inactive` (có) | `PauseCircle` 14dp | `Neutral` |

Huy hiệu mới `CashbookStatusBadge(kind)` đặt ở `feature/cashbook/components/` (chỉ M9), gọi `AppStatusChip`. Trong hero teal (S3) huy hiệu dùng nền trắng alpha 0,20 như `AppHeroChip` kèm biểu tượng, chữ trắng, để không chìm (sửa O-13).

### 2.2. Ô biểu tượng tonal (icon tile)

**[MỚI]** `CashflowIconTile(kind: CashflowKind, modifier, size: Dp = 40.dp, iconOverride: ImageVector? = null)` trong `ui/common/AppIconTile.kt`, cùng với `AppIconTile(icon, container, content, size = 40.dp, shape = tile)` tổng quát.

| Kích thước | Dùng ở | Biểu tượng | Bo góc |
|---|---|---|---|
| 40dp | hàng phiếu S1, hàng S5 | 20dp | 12dp (hình vuông bo) |
| 36dp | dòng sổ cái S6 | 18dp | 12dp |
| 56dp | S3 (đầu biên lai) | 28dp | 16dp |
| 24dp | chip danh mục, cạnh chữ | 14dp | 8dp |

Quy tắc: hình vuông bo (không tròn) để phân biệt với avatar tròn của khách hàng/NCC; nền `container`, biểu tượng `onContainer`. Biểu tượng là trang trí (`contentDescription = null`); ý nghĩa nằm ở nhãn chữ và dấu trong cùng hàng.

### 2.3. Chữ số tiền

**[MỚI]** trong `ui/theme/Type.kt`: `object MoneyTextStyles` với hàm `@Composable` đọc từ `MaterialTheme.typography` (không `fontSize` rời), thêm `fontFeatureSettings = "tnum"` (chữ số cùng bề rộng, nếu font Inter đã nạp có thuộc tính này; nếu không, vô hại) và không đổi `PosTaxTypography`.

| Tên | Cơ sở | Dùng ở |
|---|---|---|
| `moneyHero` | `displayMedium` (32/40sp, Bold) | Ô số tiền S2, số tiền biên lai S3, hộp xác nhận, "Tồn cuối kỳ" S6 |
| `moneyLarge` | `headlineMedium` (24/32sp, Bold) | Tổng chi/thu S1 |
| `moneyMedium` | `headlineSmall` (20/28sp, Bold) | Thẻ thu/chi S6, tổng ngày |
| `moneyRow` | `titleMedium` (16sp, Bold) | Số tiền ở hàng phiếu, dòng sổ cái, timeline |
| `moneySmall` | `labelLarge` (14sp, SemiBold) | "Số dư sau", tổng ngày trong tiêu đề dính |

Đơn vị "đ" đi **cùng một khối chữ** với số (một `Text`, ký tự khoảng trắng không ngắt ` ` giữa số và "đ" để không bao giờ tách "đ" xuống dòng; sửa O-6). Số tiền không bao giờ bị cắt "…": cho phép co chữ (mục 2.7).

**[MỚI]** `MoneyText(text: String, style: TextStyle, color: Color, strikethrough: Boolean = false, autoSize: Boolean = false, minScale: Float = 0.6f, modifier, semanticsText: String? = null)` trong `ui/common/MoneyText.kt`. `autoSize` thu nhỏ cỡ chữ theo bước 0,05 (đo bằng `onTextLayout.hasVisualOverflow`) nhưng không dưới `minScale` x cỡ gốc; sau đó mới cho phép xuống dòng. Chỉ dùng `autoSize` cho `moneyHero`, `moneyLarge`.

### 2.4. Bề mặt, bo góc, độ nổi, khoảng cách

**[MỚI]** `ui/theme/Dimens.kt`:

| Token | Giá trị | Ghi chú |
|---|---|---|
| `PosSpacing.xs/s/m/l/xl` | 4 / 8 / 12 / 16 / 24 dp | Lề ngang màn = `l` (16) |
| `PosRadius.tile` | 12dp | Ô biểu tượng, chip nhỏ |
| `PosRadius.card` | 20dp | Thẻ lớn (khớp `AppSectionCard`, `CashbookMenuSection`) |
| `PosRadius.field` | 16dp | Ô nhập (khớp `ChoiceField`) |
| `PosRadius.button` | stadium (50%) | Nút chính (khớp hiện tại) |
| `PosRadius.sheetTop` | 28dp | Bảng đáy (mặc định M3) |
| `PosElevation.card` | sáng: 1dp bóng + viền `outlineVariant` 1dp; tối: không bóng, không viền, `tonalElevation` 2dp | |
| `PosElevation.raised` | sáng 4dp; tối: `surfaceContainerHigh` | Thẻ nổi (thẻ tổng S1, hero tồn cuối kỳ S6, biên lai S3) |
| `PosElevation.bar` | 8dp | Thanh đáy (như `AppBottomActionBar`) |

**[MỚI]** `AppSurfaceCard(modifier, raised: Boolean = false, tone: Color? = null, onClick: (() -> Unit)? = null, content)` trong `ui/common/AppSurfaceCard.kt`. Sáng: `surface` + viền `outlineVariant` + bóng `PosElevation`. Tối: màu `surfaceContainer` (raised: `surfaceContainerHigh`) bỏ viền để thẻ tách khỏi nền `background` nhờ sắc độ (sửa O-1). Thẻ M9 mới dùng thành phần này; **không** sửa `AppSectionCard` (dùng chung M1-M8) và dùng nguyên trạng `AppSectionCard` cho các nhóm "Phân loại/Chi tiết" của S2 để thống nhất với các form khác.

Quy tắc đệm: thẻ đệm trong 16dp (hàng danh sách 12dp ngang, 10dp dọc); khoảng cách khối 16dp; giữa các nhóm ngày 12dp; trong nhóm không có khoảng trống, dùng đường kẻ (`HorizontalDivider`, `outlineVariant`, lùi trái 68dp = 12 + 40 + 16).

### 2.5. Hệ nút nhanh Chi / Thu

**[MỚI]** `CashflowActionButton(kind: CashflowKind, text: String, onClick, modifier, enabled = true, loading = false, emphasis: Emphasis = Solid /* Solid | Tonal */)` trong `ui/common/CashflowActionButton.kt`.
- Cao 56dp (menu: 52dp), stadium, biểu tượng 20dp + nhãn `titleMedium` SemiBold, `maxLines = 2` khi font lớn (bố cục co giãn: biểu tượng đứng trên chữ khi `fontScale > 1.3`).
- `Solid`: nền `accent`, chữ/biểu tượng `onAccent`. `Tonal`: nền `container`, chữ `onContainer`.
- Vô hiệu: nền `onSurface` alpha 0,12, chữ alpha 0,38; **không đổi tông kind** khi vô hiệu (giữ viền 1dp `accent` alpha 0,4 để vẫn nhận ra Chi hay Thu).
- Haptic nhẹ (`TextHandleMove`) như `AppPrimaryButton`. Ở S1 hai nút **cùng độ nổi (cả hai `Solid`)**, Chi bên trái, Thu bên phải (giữ vị trí hiện tại). Khác biệt nằm ở màu, mũi tên, nhãn chữ.
- Menu Thêm: cả hai dùng `Tonal` (sáng và tối đều "nhẹ" như nhau), cùng `kind`, nên màu nhất quán sáng/tối (sửa O-5, O-21).

### 2.6. Bốn trạng thái dùng chung (hình thức mới)

- **Đang tải**: `Modifier.shimmer()` (mục 4.1) trên khung xương **đúng khuôn** nội dung thật (cùng chiều cao, cùng bo góc, cùng vị trí ô tile / dòng / số tiền). `testTag` giữ `m9_skeleton`, `m9_skeleton_cards` (QA đang dùng).
- **Rỗng**: **[MỚI]** `ArtEmptyState(art: @Composable () -> Unit, title, message, primary: (@Composable () -> Unit)?, secondary: ...)` trong `ui/common/ArtEmptyState.kt`. Minh họa = `EmptyArt(icon, tone)`: vòng ngoài 128dp `container` alpha 0,35, vòng giữa 96dp `container`, biểu tượng 44dp `onContainer`; hai ô nhỏ 28dp (Chi, Thu) lệch ở góc trên-phải và dưới-trái của vòng (chỉ trang trí, `clearAndSetSemantics {}`). Dưới: tiêu đề `titleLarge`, câu hướng dẫn `bodyMedium` `onSurfaceVariant` tối đa 3 dòng, rồi nút CTA. Khoảng cách: art -> tiêu đề 20dp -> câu 8dp -> CTA 24dp. Không có CTA khi không có quyền (như `m9-design.md`).
- **Lỗi**: **[MỚI]** `ArtErrorState(kind: Network | Server | Generic, message, retryLabel, onRetry)` trong `ui/common/`: ô biểu tượng 72dp `errorContainer` (Network: `WifiOff`; Server/Generic: `ErrorOutline`), tiêu đề `titleMedium` ("Không tải được" - dùng khóa có sẵn nếu có, nếu không `m9_state_error_title`), câu thông báo lỗi hiện có, nút "Thử lại" kiểu `FilledTonalButton` có biểu tượng `Refresh`, cao 48dp. Giữ nguyên các bộ lọc ở trên (như hiện tại). Lỗi phân loại do ViewModel đã có thông tin (mất mạng so với còn lại); nếu chưa phân biệt được thì dùng `Generic` (không đổi logic lỗi).
- **Thành công**: xem mục 4.5.

### 2.7. Quy tắc co giãn cho font 130% / 200% (áp dụng mọi màn M9)

1. Số tiền: `MoneyText(autoSize = true)` ở cỡ hero/large; ở cỡ nhỏ hơn cho phép xuống dòng **sau dấu cách**, "đ" dính số.
2. Hàng danh sách: dòng 1 (danh mục) `maxLines = 2` khi `fontScale >= 1.3` (mặc định 1); số tiền nằm cột phải có `widthIn(min = 96.dp)` và **không bị nén**; nếu `fontScale >= 1.6` hoặc tổng bề rộng không đủ, số tiền chuyển xuống dưới tên (bố cục dọc: tên; rồi số tiền; rồi dòng phụ). Dùng `BoxWithConstraints`/`SubcomposeLayout` hoặc `LocalDensity.current.fontScale`.
3. Nút đáy hai nút: khi `fontScale >= 1.3` hoặc chữ không vừa một dòng, biểu tượng nằm **trên** chữ trong từng nút (cột), chiều cao tự lớn, không để biểu tượng lệch (sửa O-6).
4. Phân đoạn: nhãn `maxLines = 2`, căn giữa; khi `fontScale >= 1.6` hàng chip kỳ chuyển sang chip cuộn.
5. Các cặp "nhãn: giá trị" (S3): hàng ngang khi `fontScale < 1.3`, xếp dọc (nhãn trên giá trị) khi >= 1.3.
6. Không `maxLines = 1` cho thông tin chính (danh mục, số tiền, tài khoản trong form). Dòng phụ có thể `maxLines = 2` rồi `…`.
7. Vùng chạm luôn `heightIn(min = 48.dp)` (không `height` cố định) để lớn theo chữ.

---

## 3. Thiết kế từng màn

Tham chiếu kích thước: màn dọc 360dp rộng. Lề ngang 16dp.

### 3.1. S1 — Danh sách phiếu thu chi

#### Bố cục (trên xuống dưới)

```
+--------------------------------------------------+
| [<]        Thu chi            [Báo cáo][Danh mục]|  hero teal (AppHero)
|        Phiếu chi và phiếu thu khác               |
+--------------------------------------------------+
| (biểu ngữ chỉ đọc / cần mạng nếu có)            |
|  +--------------------------------------------+  |
|  | THÁNG NÀY · 15 PHIẾU                       |  |  thẻ tổng (raised, 20dp)
|  | Chênh lệch                                 |  |
|  | −263.000 đ                       (moneyLarge)|  |
|  | [=====Chi 60%=====][==Thu 40%==]           |  |  thanh tỉ lệ 10dp
|  | ↑ Chi 810.000 đ        ↓ Thu 547.000 đ     |  |
|  | Không tính phiếu đã hủy                    |  |
|  +--------------------------------------------+  |
|  [ Tất cả | ↑ Chi | ↓ Thu khác ]  segmented 48dp |
|  (Tháng này ▾) (Danh mục ▾) (Tài khoản ▾) ...    |
|  Hôm nay                   Chi 100.000 · Thu 0   |  tiêu đề ngày DÍNH
|  +--------------------------------------------+  |
|  | [↑] Tiền điện                   −100.000 đ |  |  hàng 2 dòng
|  |     QA M9 cash · 15:16                PC…12|  |
|  | ------------------------------------------ |  |
|  | [↓] Thanh lý đồ cũ              +300.000 đ |  |
|  |     QA M9 cash · 15:16                PT…03|  |
|  +--------------------------------------------+  |
|  ...                                             |
+--------------------------------------------------+
| [↑ Chi tiền]            [↓ Thu tiền]             |  thanh đáy cố định
+--------------------------------------------------+
```

1. **Hero [GIỮ]** `AppHero` + `AppHeroTopBar(title, subtitle, trailing)`. **[SỬA vị trí lối tắt]** hai lối tắt "Báo cáo sổ quỹ" và "Danh mục" chuyển lên hero dưới dạng hai `IconButton` 48x48dp (`BarChart`, `Category`) ở `trailing` với `trailingSlots = 2` (tiêu đề vẫn ở giữa, vì `AppHeroTopBar` đã chừa ô bên trái); mỗi nút có `contentDescription` = nhãn cũ ("Báo cáo sổ quỹ", "Danh mục") và `Tooltip` (nhấn giữ). Nút báo cáo vẫn ẩn khi không có `canReport`. Giải phóng khoảng 60dp (sửa O-3, O-7). **Chờ chủ dự án chốt: Q-2** (nếu không chấp nhận chỉ-biểu-tượng thì giữ hàng chữ cũ nhưng dạng `FilledTonalButton` 48dp, nhỏ gọn, trong thẻ tổng).
2. **Biểu ngữ [GIỮ]** chỉ đọc rồi cần mạng. **[SỬA nhẹ]** biểu tượng nằm trong ô tròn 28dp tông `Warning`; chữ `labelMedium` cho phép 3 dòng; không đổi nội dung.
3. **Thẻ tổng [MỚI]** `CashflowSummaryCard(summary, modifier)` trong `feature/cashbook/list/components/`: `AppSurfaceCard(raised = true)`, đệm 16dp.
   - Dòng 1: nhãn tổng quát `labelLarge` `onSurfaceVariant` "Chênh lệch" (khóa có sẵn) + chip nhỏ `m9_list_summary_count` ("15 phiếu").
   - Dòng 2: số **Chênh lệch** (thu trừ chi) cỡ `moneyLarge`, màu: dương `successContent()`, âm/0 `onSurface` (đã chốt, không đỏ), kèm dấu "+/−".
   - Dòng 3: **Thanh tỉ lệ** `SplitBar` cao 10dp, bo tròn, khe 2dp; đoạn Chi màu `ExpenseAccent`, đoạn Thu `tertiary`; độ rộng tỉ lệ theo `Tổng chi : Tổng thu` của `summary` (không tự cộng từ trang đã tải); cả hai bằng 0: một thanh nền `surfaceContainerHighest`. Đoạn khác 0 tối thiểu 6dp.
   - Dòng 4 (hai nửa): `[↑ tile 24dp] Chi` + số `moneyMedium` `onSurface`; `[↓ tile 24dp] Thu khác` + số `moneyMedium` `successContent()`. Hai nửa trên cùng hàng; khi `fontScale >= 1.3` xếp dọc.
   - Dòng 5: chú thích "Không tính phiếu đã hủy" (`m9_list_summary_note`) `labelMedium`, cho xuống dòng.
   - Số **đếm lên** khi có dữ liệu mới (mục 4.4). Mô tả cho trình đọc màn hình: một câu gộp (mục 5).
4. **Bộ lọc** (gọn hơn):
   - **[SỬA]** `AppSegmentedControl` thêm các tham số tùy chọn có mặc định giữ hành vi cũ: `leadingIcons: List<ImageVector?>? = null`, `selectedContentColors: List<Color?>? = null`, `animatedIndicator: Boolean = false`. S1 dùng: ["Tất cả" không biểu tượng; "Chi" biểu tượng `ArrowUpward` màu `ExpenseAccent` khi chọn; "Thu khác" `ArrowDownward` màu `successContent()` khi chọn]; chỉ báo trượt 200 ms. Chữ vẫn là nhãn; biểu tượng 16dp.
   - Hàng chip `PillChip` [GIỮ] (Thời gian, Danh mục, Tài khoản), có **mờ dần ở mép phải** 24dp (gradient alpha từ `background`) khi còn nội dung cuộn, để người dùng biết còn chip (sửa O-6, O-19). "Xóa bộ lọc" [GIỮ] 48dp, nằm cuối hàng chip thay vì xuống hàng riêng khi đủ chỗ.
   - Khoảng cách: thẻ tổng -> phân đoạn 12dp; phân đoạn -> chip 8dp; chip -> danh sách 8dp.
5. **Danh sách nhóm theo ngày [SỬA]**:
   - **Tiêu đề ngày dính** (`stickyHeader`): nền `background` alpha 0,96, cao 40dp tối thiểu, đệm ngang 20dp. Trái: ngày ("Hôm nay", "Hôm qua", `dd/MM/yyyy`) `titleSmall` Bold. Phải: tổng ngày dạng `Chi 120.000 · Thu 300.000` (`moneySmall`, `onSurfaceVariant`; "Chi" và "Thu" là chữ, số không tô màu). **Chỉ hiện tổng ngày cho nhóm đã đủ dữ liệu**: mọi nhóm trừ nhóm cuối khi `nextCursor != null` (nhóm cuối có thể còn phiếu ở trang sau, không hiện số sai). Không tính phiếu hủy. Tính trong `buildRows` bằng `remember(items)`, không tính lại khi cuộn.
   - **Các hàng của một ngày nằm trong một thẻ chung**: mỗi hàng là một `item` riêng (giữ `key = id` để `animateItem`), nhưng bo góc theo vị trí trong nhóm (đầu: 20dp trên; cuối: 20dp dưới; giữa: 0) và tô nền `AppSurfaceCard` (không viền riêng từng hàng; viền chỉ ở ngoài nhóm, vẽ bằng `drawBehind` trên đầu/cuối). `ListRow.Item` thêm trường `position: First|Middle|Last|Only` do `buildRows` tính. Giữa các nhóm: 12dp (qua đệm trên của tiêu đề ngày).
   - **Hàng phiếu [SỬA `ExpenseCard`]**: cao tối thiểu 64dp; đệm 12dp ngang, 10dp dọc.
     ```
     [tile 40] Tiền điện                          −100.000 đ   (moneyRow, phải, đậm)
               QA M9 cash · 15:16                  PC000012    (labelMedium, phải)
     ```
     - Trái: `CashflowIconTile(kind, 40dp)`.
     - Dòng 1 (giữa): tên danh mục `bodyLarge` SemiBold, `maxLines = 1` (2 khi font ≥ 1,3).
     - Dòng 2 (giữa): `"{tên tài khoản} · {HH:mm}"` `bodyMedium` `onSurfaceVariant`, `maxLines = 1`, `…` cuối. Nếu có tên người nhận/nộp: **không** chen vào dòng này; hiện ở dòng 3 chỉ khi `fontScale <= 1.15` và có giá trị, `labelMedium`, 1 dòng (tránh hàng 3 dòng như O-2); ở font lớn ẩn khỏi hàng (vẫn có ở chi tiết).
     - Phải trên: số tiền có dấu (`moneyRow`; màu theo `amountTextColor`). Phải dưới: **mã phiếu** `labelMedium` `onSurfaceVariant`, tabular, `maxLines = 1`, không cắt (cột phải co theo nội dung, `IntrinsicSize.Max`), đúng mã máy chủ trả (D-7).
     - **Loại** ("Chi"/"Thu khác") không còn nằm trong dòng phụ: nhận biết bằng tile màu + biểu tượng + dấu; nhãn chữ có trong `contentDescription` (mục 5) và hiện thành chữ khi bộ lọc là "Tất cả" **không**; để giữ quy tắc "luôn kèm nhãn chữ" cho người không phân biệt màu: dòng 2 của hàng Thu thêm tiền tố "Thu khác ·" (chỉ Thu, vì Thu là loại ngoại lệ, và Chi là mặc định). *Quyết định đề xuất, chờ Q-3.* Mặc định: chỉ thêm tiền tố khi bộ lọc là "Tất cả" (khi đã lọc theo loại thì thừa).
     - **Phiếu hủy**: tile 40dp dùng `Neutral` (xám), số tiền gạch ngang `onSurfaceVariant`, nhãn "ĐÃ HỦY" `CashbookStatusBadge` ở dòng 2 cuối thay mã (mã dời xuống dòng 3 nhỏ nếu cần); cả hàng alpha 0,72 (chữ vẫn ≥ 4,5:1: dùng `onSurfaceVariant` thay vì giảm alpha toàn hàng nếu không đạt).
     - Cả hàng là vùng chạm (cao ≥ 64dp, rộng đầy). Hiệu ứng nhấn: gợn sóng + co nhẹ 0,98 (mục 4.2).
6. **Chân danh sách [GIỮ]** (vòng xoay/hàng lỗi/chú thích đã hiển thị n/m) với đệm đáy = chiều cao thanh đáy + 16dp.
7. **Thanh nút đáy** `AppBottomActionBar` [GIỮ] chứa hai `CashflowActionButton(Solid)` (Chi trái, Thu phải), cao 56dp, cách nhau 12dp; thanh có bóng `PosElevation.bar` và nâng theo inset (như hiện tại). Ẩn khi rỗng-chưa-lọc [GIỮ].

#### Vùng chạm và thứ tự tab
Back 48x48 -> `Báo cáo` 48x48 -> `Danh mục` 48x48 -> ba mục phân đoạn (mỗi mục >= 48 cao, chia đều rộng) -> chip Thời gian (48 cao vùng chạm, hiển thị 36) -> chip Danh mục -> chip Tài khoản -> Xóa bộ lọc 48 -> từng hàng phiếu (>= 64) -> nút "Chi tiền" 56 -> "Thu tiền" 56. Hai nút đáy cách 12dp, hai icon hero cách nhau 0 (liền kề 48+48; chấp nhận vì cùng nhóm và có `contentDescription` khác nhau; nếu QA báo bấm nhầm, đặt cách 8dp).

#### Trạng thái
| Trạng thái | Hiển thị mới |
|---|---|
| Đang tải | Khung xương shimmer: thẻ tổng (khối 132dp, ba thanh chữ + thanh tỉ lệ), tiêu đề ngày (thanh 80x14 và 120x14), 5 hàng đúng khuôn (tile 40dp bo 12dp + hai thanh chữ + thanh số 72dp) trong **một** thẻ nhóm. Phân đoạn, chip khóa (như hiện tại) |
| Rỗng (chưa lọc) | `ArtEmptyState`: art Receipt (tông Neutral) + tiêu đề `m9_list_empty_title` + câu `m9_list_empty_message` + hai `CashflowActionButton` (Chi, Thu; `Tonal`) xếp ngang (xếp dọc khi font lớn) + `TextButton` "Quản lý danh mục". Không nút khi không có quyền (tắt: như `m9-design.md`) |
| Rỗng (đã lọc) | Biểu tượng `FilterAltOff` 64dp + câu `m9_list_empty_filtered*` + nút "Xóa bộ lọc" 48dp (giữ khóa hiện có) |
| Lỗi (trang đầu) | `ArtErrorState` thay vùng danh sách; bộ lọc và thẻ tổng cũ **không** giữ số (đã chốt m9-design: thẻ tổng biến mất khi lỗi). Lỗi tải tiếp: hàng cuối (giữ) |
| Thành công | Về S1 sau khi lưu: hàng mới **nháy nổi bật** 900 ms (mục 4.5), toast kèm "Xem" |
| Chỉ đọc / mất mạng | Hai nút đáy vô hiệu (giữ tông Chi/Thu); hàng và bộ lọc vẫn dùng được (đọc) |

### 3.2. S2 — Form lập phiếu chi / thu khác

#### Bố cục
```
+--------------------------------------------------+
| [<]            Lập phiếu chi                     |  hero (tối giản, tông Chi: chip loại)
+--------------------------------------------------+
|  (biểu ngữ, khối lỗi gửi nếu có)                 |
|        SỐ TIỀN                                    |
|     ┌──────────────────────────────┐             |
|     │         123.456  đ           │  moneyHero  |  ô hero, căn giữa
|     └──────────────────────────────┘             |
|     (+50.000) (+100.000) (+500.000)  (✕ Xóa)     |  chip cộng nhanh
|     Tối đa 10.000.000.000.000 đ                   |
|  ┌ Phân loại ───────────────────────────────┐    |  AppSectionCard
|  │ Danh mục        [tile] Tiền điện      ▾ │    |
|  │ Tài khoản       ┌────────┐┌────────┐    │    |
|  │                 │Tiền mặt││MB Bank │    │    |
|  │                 └────────┘└────────┘    │    |
|  └──────────────────────────────────────────┘    |
|  ┌ Chi tiết ────────────────────────────────┐    |
|  │ Thời điểm  (Bây giờ) (Hôm qua) (Chọn…)  │    |
|  │ Người nhận tiền  [____________]          │    |
|  │ Ghi chú          [____________]  0/1000  │    |
|  └──────────────────────────────────────────┘    |
+--------------------------------------------------+
| Còn thiếu: chọn danh mục                         |
| [ Lưu phiếu chi ]                                |  nút Lưu 56dp
+--------------------------------------------------+
```

1. **Hero [SỬA nhẹ]**: giữ như hiện tại (Back + tiêu đề). Thêm dải phụ dưới tiêu đề: `AppHeroChip` kèm biểu tượng Chi/Thu: "Phiếu chi" / "Phiếu thu khác" (nhận diện loại bằng chữ + biểu tượng + màu `onAccent` trên nền chip: chip hero là trắng alpha 0,20, biểu tượng trắng). Không làm hero cao thêm quá 28dp.
2. **Khối Số tiền hero [MỚI]** `AmountHeroField(value: String, onValueChange, kind, error, helper, enabled, maxLength, onDone)` trong `ui/common/AmountHeroField.kt`:
   - Không có khung viền chữ nhật: một **bề mặt tonal** `AppSurfaceCard(raised)` đầy chiều rộng, đệm 20dp dọc, nền = `container` của `kind` alpha 0,55 trên nền thân (Chi: indigo nhạt; Thu: xanh lá nhạt; tối: `container` alpha 0,5), bo 20dp. Nhãn `labelLarge` "Số tiền" ở trên, căn giữa, `onContainer`.
   - Trường nhập: chữ `moneyHero`, căn giữa, `thousandsSeparator` (dùng lại `ThousandsSeparatorTransformation`; hành vi chọn-hết-khi-chạm, bàn phím số, không dấu trừ/thập phân, giới hạn độ dài như `AppTextField`), con trỏ có màu `accent`. Đơn vị "đ" `titleLarge` ở cạnh (cùng dòng; ` ` giữa). Placeholder "0" `moneyHero` alpha 0,38. `autoSize` đến 0,6.
   - Viền: 0 khi nghỉ; khi có tiêu điểm 2dp `accent`; khi lỗi 2dp `error` (chữ lỗi hiện **ngay dưới khối**, `labelLarge` màu `error` kèm biểu tượng `Error` 16dp; con trỏ quay lại ô lỗi như hiện tại).
   - Dưới trường: dòng helper `m9_form_amount_helper` (`labelMedium`) **chỉ hiện khi ô có tiêu điểm hoặc có lỗi** (giảm nhiễu O-9); thay vào đó dòng đọc số bằng chữ không cần.
   - **Chip cộng nhanh** (đề xuất mặc định bật, xem Q-4): ba chip `+50.000`, `+100.000`, `+500.000` (nhãn `m9_form_quick_add` = "+%1$s"), cao 48dp vùng chạm, hiển thị 36dp, cách 8dp, nằm trong khối hero; chạm = **cộng dồn** vào số hiện tại (không ghi đè), không vượt tối đa (chip hết khả năng thì vô hiệu); thêm nút `✕ Xóa` (48dp, `m9_form_amount_clear`) khi số khác rỗng. An toàn: số hiện rõ cỡ lớn; luôn qua hộp xác nhận; chip không nhận tiêu điểm bàn phím. Trình đọc màn hình: "Cộng 50.000 đồng".
   - Mô tả: `contentDescription` = "Số tiền, {n} đồng" cập nhật theo số (không đọc từng chữ số).
3. **Nhóm "Phân loại"** — `AppSectionCard(title = m9_form_group_classify, icon = Category)`:
   - **Danh mục**: `ChoiceField` [GIỮ hành vi] nhưng dạng hiển thị mới **[SỬA/MỚI]** `ChoiceCard(label, valueContent, placeholder, onClick, error)`: hàng cao 56dp, `surfaceContainerLow` bo 16dp, viền 1dp `outlineVariant` (lỗi: `error`), trái: ô tile 36dp (kind của phiếu) khi đã chọn / biểu tượng `Label` mờ khi chưa, giữa: tên danh mục `bodyLarge` (2 dòng được), phải: chevron. Chạm mở bảng đáy như cũ. **Rỗng** (chưa có danh mục): khối `ArtEmpty` nhỏ trong thẻ + nút "Tạo danh mục" 48dp (giữ CTA D-6).
   - **Tài khoản**: **[MỚI]** `AccountPicker(accounts, selectedId, onSelect, error)` trong `form/components/`: khi **<= 4 tài khoản hoạt động**: lưới 2 cột các **thẻ tài khoản nhỏ** (cao 56dp tối thiểu; rộng đều; cách 8dp): tile 32dp (biểu tượng loại: `Payments` tiền mặt, `AccountBalance` ngân hàng, `Wallet` ví; nền `surfaceContainerHigh`) + tên (`bodyLarge`, 2 dòng) + loại (`labelMedium`), **không số dư** (D-5); thẻ đã chọn: viền 2dp `primary`, nền `primaryContainer` alpha 0,4, dấu tick `CheckCircle` 20dp ở góc; vùng chạm = cả thẻ, `selectable(Role.RadioButton)`. Khi **> 4 tài khoản**: một `ChoiceCard` mở bảng đáy hiện có (giữ nguyên luồng). Lỗi dưới nhóm: `labelLarge` `error` (viền các thẻ chuyển `error` khi `highlightError`).
   - Tự chọn khi chỉ có một tài khoản [GIỮ].
4. **Nhóm "Chi tiết"** — `AppSectionCard(title = m9_form_group_detail, icon = EditNote)`:
   - **Thời điểm**: hàng chip chọn một (`FilterChip`-giống, vùng 48dp): `Bây giờ` | `Hôm qua` | `Chọn ngày…` ; chip đang chọn nền `primaryContainer`, dấu tick. `Bây giờ` = không gửi `expense_time` (giữ BR). `Hôm qua` = ngày hôm qua và **giờ-phút hiện tại** (không bao giờ ở tương lai, nằm trong 30 ngày). `Chọn ngày…` mở Date Picker rồi Time Picker như cũ; sau khi chọn, chip này đổi nhãn thành giá trị chọn ("29/09 · 15:14") và đánh dấu chọn; chạm "Bây giờ" để đặt lại (thay nút chữ "Đặt lại Bây giờ", giữ khóa chuỗi). Helper "Chọn trong 30 ngày gần nhất" `labelMedium` dưới hàng. (Chờ Q-5 cho chip "Hôm qua".)
   - **Người nhận / nộp tiền**: `AppTextField` [GIỮ].
   - **Ghi chú**: `AppTextField(minLines = 3)` [GIỮ], bộ đếm ký tự `labelMedium`.
5. **Thanh Lưu [SỬA]** `AppBottomActionBar`: dòng gợi ý việc còn thiếu (`labelMedium`, `onSurfaceVariant`, có biểu tượng `Info` 14dp, **ẩn khi đủ điều kiện**) + `AppPrimaryButton`-kiểu `CashflowActionButton(Solid)` "Lưu phiếu chi/thu" 56dp (màu theo loại, đồng nhất với nút ở S1 để người dùng thấy cùng một việc). Vô hiệu khi thiếu điều kiện/mất mạng/chỉ đọc (như `m9-design.md` 4.9). **Đang gửi**: chữ nút đổi thành "Đang lưu…" (`m9_form_saving`) + `CircularProgressIndicator` 20dp thay biểu tượng, nút không bấm được, các ô trên form chuyển `enabled = false` (alpha 0,6) và không có thao tác nhấn lần hai; chuyển tiếp 150 ms.
6. **Hộp xác nhận "biên lai tóm tắt" [SỬA nội dung hiển thị của `AppDialog`]**: giữ `AppDialog` (Quay lại sửa / Ghi phiếu), thay nội dung:
   ```
   [tile 48 tông loại]  Xác nhận ghi phiếu chi?
   ------------------------------------------   (đường đứt nét)
                 −123.456 đ              (moneyHero, căn giữa, autoSize)
                 Phiếu chi
   ------------------------------------------
   Danh mục      Tiền điện
   Tài khoản     QA M9 cash · Tiền mặt
   Thời điểm     29/09/2026 15:14
   Người nhận    …   (chỉ khi có)
   ```
   Dòng nhãn-giá trị: nhãn `labelLarge` `onSurfaceVariant` rộng 34%, giá trị `bodyLarge` căn phải (>= font 1,3: xếp dọc). Hai nút 48dp, "Quay lại sửa" là nút an toàn (viền), "Ghi phiếu chi" nút `accent` của loại. Xuất hiện: co-giãn 0,95 -> 1 + mờ 150 ms. Không có số dư (D-3/D-5).

#### Vùng chạm và thứ tự tiêu điểm
Back 48 -> Số tiền (trường) -> chip `+50.000` 48 -> `+100.000` 48 -> `+500.000` 48 -> `✕` 48 (các chip bỏ qua khi duyệt bằng "Next" của bàn phím; có trong thứ tự duyệt bằng bàn phím cứng/trình đọc) -> Danh mục 56 -> các thẻ Tài khoản 56 (hoặc ChoiceCard) -> chip thời điểm 48 -> Người nhận -> Ghi chú -> Lưu 56. IME: Số tiền `Next` -> (mở bảng danh mục tự động **không**; giữ thứ tự m9-design 4.2).

#### Trạng thái
| Trạng thái | Hiển thị |
|---|---|
| Đang tải (danh mục/tài khoản) | Hai `ChoiceCard` shimmer (56dp) và hàng chip thời điểm; số tiền vẫn nhập được |
| Rỗng danh mục | Khối rỗng nhỏ + "Tạo danh mục" (CTA giữ); Lưu mờ |
| Lỗi nhập | Dưới từng ô (Số tiền: dưới khối hero; Danh mục/Tài khoản: dưới nhóm; Thời điểm: dưới hàng chip); tiêu điểm quay về ô lỗi; khối lỗi gửi ở trên cùng (như m9-design 4.7) |
| Đang gửi | Mục 5 ở trên |
| Thành công | Về S1, toast và nháy hàng mới (mục 4.5) |
| Chỉ đọc / mất mạng | Biểu ngữ; ô vẫn nhập được (để không mất dữ liệu), Lưu mờ (như hiện tại) |

### 3.3. S3 — Chi tiết phiếu

#### Bố cục
```
+--------------------------------------------------+
| [<]            PC000011                          |  hero (compact, bottomPadding 16)
|            ( ĐÃ GHI )  huy hiệu trong hero       |
+--------------------------------------------------+
|  ┌────────────────────────────────────────────┐  |
|  │ [tile 56 Chi]   Phiếu chi                  │  |  biên lai (ReceiptCard)
|  │                  −123.456 đ   (moneyHero)  │  |
|  │ - - - - - - - - - - - - - - - - - - - - - -│  |  đứt nét + khuyết hai bên
|  │ Danh mục        Tiền điện                  │  |
|  │ Tài khoản       QA M9 cash · Tiền mặt      │  |
|  │ Thời điểm       29/10/2026 14:39           │  |
|  │ Người lập       QA M9 ui                   │  |
|  │ Trừ thuế        (✓ Có)                     │  |
|  │ - - - - - - - - - - - - - - - - - - - - - -│  |
|  │ Dòng sổ quỹ                                │  |
|  │  ● Ghi sổ phiếu           −123.456 đ       │  |  timeline
|  │  │ 29/10/2026 14:39                        │  |
|  │  ● Đối ứng hủy phiếu      +123.456 đ       │  |  (nếu đã hủy)
|  └────────────────────────────────────────────┘  |
|  ┌ Khu vực nguy hiểm ─────────────────────────┐  |  chỉ khi account.manage & ACTIVE
|  │ ⚠ Hủy phiếu này                            │  |
|  │ Phiếu chuyển sang Đã hủy, không khôi phục. │  |
|  │ [ Hủy phiếu ]  (48dp, viền+chữ error)      │  |
|  └────────────────────────────────────────────┘  |
+--------------------------------------------------+
```
1. **Hero [SỬA nhẹ]**: tiêu đề = mã phiếu, huy hiệu trạng thái ngay dưới (nền trắng alpha 0,20 + biểu tượng + chữ trắng); **số tiền không còn nằm trong hero** (chuyển vào biên lai); hero thấp hơn hiện tại ~70dp.
2. **Khối "Phiếu đã hủy"** (nếu `VOIDED`): `AppSurfaceCard` nền `errorContainer`, biểu tượng `Block` 24dp `onErrorContainer`, tiêu đề "Phiếu đã hủy" `titleMedium`, ba dòng nhãn-giá trị (Lý do hủy / Người hủy / Hủy lúc), đặt **trên** biên lai, cách 12dp.
3. **Biên lai [MỚI]** `ReceiptCard(modifier, content)` trong `ui/common/ReceiptCard.kt`: `Surface` với hình dạng **vé**: bo 20dp, hai **khuyết bán nguyệt bán kính 10dp ở hai mép** tại các vị trí đường đứt (dùng `GenericShape` hoặc `drawBehind` với `BlendMode.Clear` trên lớp `graphicsLayer(compositingStrategy = Offscreen)`; không dùng ảnh). Hỗ trợ `ReceiptDivider()` = đường đứt `PathEffect.dashPathEffect(floatArrayOf(6dp, 6dp))` nét 1dp `outlineVariant`, lề ngang 20dp. Nền `surface` (sáng, có bóng `raised`), tối `surfaceContainerHigh`.
   - Đầu biên lai (đệm 20dp, căn giữa): `CashflowIconTile(kind, 56dp)`; nhãn loại `labelLarge` ("Phiếu chi" / "Phiếu thu khác"); số tiền `moneyHero` autoSize, dấu và màu (Chi `onSurface`, Thu `successContent()`); phiếu hủy: gạch ngang `onSurfaceVariant`, kèm huy hiệu "ĐÃ HỦY" ngay dưới.
   - Thân (đệm 20dp ngang, 12dp dọc): các hàng nhãn-giá trị `DetailRow(label, value, copyable=false)`: nhãn `labelLarge` `onSurfaceVariant` chiếm 36% (tối đa 120dp), giá trị `bodyLarge` căn phải, tối đa 3 dòng; Ghi chú dài dùng hàng đầy đủ (xếp dọc). Gộp bớt: "Thời điểm trên phiếu" luôn hiện; "Ghi sổ lúc" (C-9) hiện ở **dòng phụ** của timeline (không còn là hàng riêng) nên giảm 1 hàng; người nhận, ghi chú ẩn nếu trống; "Trừ thuế" là huy hiệu `AppStatusChip(Info, ✓ "Có" / "Không")` chỉ khi API trả cờ (như m9-design).
   - **Dòng sổ quỹ = timeline**: tiêu đề `titleSmall` "Dòng sổ quỹ"; mỗi nút: chấm 12dp (màu `accent` theo Chi/Thu cho ghi sổ gốc, `Warning` cho đối ứng hủy), đường dọc 2dp `outlineVariant` nối các nút; nội dung: nhãn chữ (`bodyLarge` SemiBold: "Ghi sổ phiếu" / "Đối ứng hủy phiếu"), thời điểm `labelMedium`; phải: số tiền có dấu `moneyRow` (màu `amountTextColor`; đối ứng `warningContent()`). **Không `balance_after`** (như hiện tại). Nút đối ứng xuất hiện sau nút gốc, nền hàng `warningContainer` alpha 0,5 + biểu tượng `Undo` nhỏ.
4. **Khu vực nguy hiểm [MỚI vị trí]** chỉ cho người có `account.manage` và phiếu `ACTIVE` (như D-1): `AppSurfaceCard` viền 1dp `error` alpha 0,5, nền `errorContainer` alpha 0,18, đệm 16dp: biểu tượng `WarningAmber` 20dp `error` + tiêu đề `titleSmall` (`m9_detail_danger_title` "Khu vực nguy hiểm"), một câu `bodyMedium` (`m9_detail_danger_hint`: "Hủy phiếu sẽ đổi trạng thái và hoàn tiền về tài khoản. Không thể khôi phục."), nút `OutlinedButton` "Hủy phiếu" 48dp, viền và chữ `error`, tối: `error` (FF8A84). **Thay** thanh đáy cố định (xem Q-6: nếu chủ dự án muốn giữ thanh đáy, giữ nút ở thanh đáy và bỏ thẻ này). Nút mờ khi mất mạng/hết hạn (như m9-design 5.4). Không dựng cho MANAGER/STAFF.
5. Khi nội dung ngắn hơn màn, không đệm khoảng trống thừa; khu vực nguy hiểm nằm ngay dưới biên lai (cách 16dp).

#### Vùng chạm và thứ tự
Back 48 -> (biên lai: không phần tử chạm, trừ khi có "Sao chép mã" - **không thêm**) -> "Hủy phiếu" 48 (cao ≥ 48, rộng đầy). Trình đọc màn hình đọc biên lai theo thứ tự: loại + số tiền + trạng thái; các hàng; timeline.

#### Trạng thái
| Trạng thái | Hiển thị |
|---|---|
| Đang tải | Spinner giữa màn (màn đơn, theo quy tắc) **hoặc** khung xương biên lai (thay thế: một thẻ vé shimmer: tile 56, thanh số 160x32, 5 hàng) — mặc định dùng khung xương vé để không "nhảy" bố cục |
| Lỗi / Không tìm thấy | `ArtErrorState` / thông báo `NOT_FOUND` (giữ nội dung) |
| Đã ghi | Như bố cục |
| Đã hủy | Có khối "Phiếu đã hủy", số tiền gạch, timeline hai nút, không khu vực nguy hiểm |
| Chỉ đọc / mất mạng | Biểu ngữ; nút Hủy mờ |

### 3.4. S4 — Hộp hủy phiếu

Giữ `AppDialog(destructive = true, centered = true)` và toàn bộ luồng/lỗi trong hộp. Thay đổi hình thức:
1. Đầu: ô tròn 56dp nền `errorContainer`, biểu tượng `WarningAmber` 28dp `error` (đã có tông tương tự; **cùng tông nguy hiểm của theme ở sáng và tối**: không dùng `Color(0xFF…)` rời).
2. Tiêu đề `headlineSmall` "Hủy phiếu PC000011?" (căn giữa; cho xuống 2 dòng).
3. **Tóm tắt phiếu** (thẻ nhỏ `surfaceContainerHigh` bo 12dp, đệm 12dp): `CashflowIconTile(24dp)` + "PC000011 · Tiền điện" + số tiền `moneyRow` phải. Giúp xác nhận đúng phiếu.
4. **Hệ quả** (một hàng): biểu tượng `Info` 20dp `warningContent()` + đoạn giải thích hiện có (`bodyMedium`, 3-4 dòng, **`onSurface` alpha 0,87** thay vì xám nhạt để đạt >= 4,5:1; có số tiền in đậm như hiện tại).
5. Ô "Lý do hủy" `AppTextField(minLines = 3)` có đếm "0/500" `labelMedium`; `error` hiện ngay dưới ô.
6. Lỗi máy chủ (không đủ số dư, tài khoản đóng, ...) trong hộp: khối `errorContainer` bo 12dp + biểu tượng `ErrorOutline`, dưới ô lý do, **không số dư**; xuất hiện bằng `AnimatedVisibility` (mờ + mở rộng 150 ms).
7. Nút: "Giữ phiếu" (nút an toàn, **viền `primary`**, trái) và "Hủy phiếu" (**nền `error`, chữ `onError`**, phải). Khi vô hiệu (lý do trống / lỗi không thể hủy): nền `error` alpha 0,24, chữ `onError`→`onSurface` alpha 0,5, **vẫn nhận ra là nút nguy hiểm** (giữ sắc đỏ nhạt, không xám phẳng; sửa O-15). Khi đang gửi: spinner 18dp thay chữ "Hủy phiếu" -> "Đang hủy…", hai nút vô hiệu, hộp không đóng được bằng chạm ngoài.
8. Haptic: `REJECT`/`LongPress` khi xác nhận thành công (mục 4.6).

Vùng chạm: hai nút cao 48dp (56dp khi `centered`), cách 12dp; thứ tự: ô lý do -> "Giữ phiếu" -> "Hủy phiếu".

### 3.5. S5 — Danh mục thu chi

#### Bố cục
1. Phân đoạn "Chi | Thu khác" `AppSegmentedControl` có biểu tượng/màu như S1 (tái dùng tham số mới).
2. Hàng `PillChip` "Đang dùng | Ngừng dùng" [GIỮ].
3. **Hàng danh mục [SỬA]** nằm trong một thẻ nhóm duy nhất (`AppSurfaceCard`), đường kẻ lùi 68dp:
   ```
   [tile 40]  Tiền điện ui                          >
              ✓ Được trừ thuế          (labelMedium, tông Info)
   ```
   - Tile `CashflowIconTile(kind theo tab)` (biểu tượng `Label` thay mũi tên để khác hàng phiếu; hoặc giữ mũi tên? **dùng `Label`** cho danh mục).
   - Tên `bodyLarge` SemiBold (2 dòng được).
   - Dòng phụ: Chi: "Được trừ thuế" (biểu tượng `CheckCircle` 14dp, tông Info) hoặc "Không trừ thuế" (`RemoveCircleOutline`, trung tính); Thu khác: không dòng phụ (ẩn cờ thuế, như m9-design).
   - **Nhãn "ĐANG DÙNG" bỏ khỏi hàng khi bộ lọc là "Đang dùng"** (thừa); chỉ hiện `CashbookStatusBadge(Inactive)` ở hàng thuộc "Ngừng dùng" **và** hàng cả khối alpha 0,72 (chữ vẫn ≥ 4,5:1) (sửa O-16). Nội dung đã có nhãn chữ nên tuân thủ "không chỉ dựa vào màu".
   - Phải: chevron `ChevronRight` 20dp `onSurfaceVariant`. Cả hàng chạm mở bảng Sửa (>= 64dp).
4. **Nút thêm [GIỮ]** `ExtendedFloatingActionButton` hiện có (biểu tượng `Add` + "Thêm danh mục"), `containerColor` theo tab (Chi: `ExpenseAccent`/`onAccent`; Thu: `tertiary`/`onTertiary` ở tối, `SuccessDark` ở sáng), cao 56dp, cách mép 16dp, nằm trên inset hệ thống; cuộn xuống thì thu nhỏ thành chỉ biểu tượng (extended -> collapsed) 200 ms; danh sách có đệm đáy 88dp.
5. **Bảng Thêm/Sửa**: tiêu đề bảng `titleLarge`; ô Tên (`AppTextField`, giới hạn độ dài); dòng loại hiện cố định bằng `AppStatusChip`-giống tông loại (Chi/Thu khác, **không đổi được**, như hiện tại); **công tắc trừ thuế dạng hàng cài đặt [MỚI]** `SwitchRow(title, supporting, checked, onCheckedChange, enabled, leadingIcon)` trong `ui/common/SwitchRow.kt`: hàng cao >= 64dp trong `AppSurfaceCard`, trái tile 36dp (`ReceiptLong`), giữa tiêu đề `bodyLarge` + dòng phụ `m9_cat_switch_tax_helper` `labelMedium`, phải `Switch` M3 (48dp); **cả hàng** là vùng chạm (`toggleable(role = Role.Switch)`), trạng thái bật/tắt có trong ngữ nghĩa ("Bật"/"Tắt"). Chỉ hiện cho Chi. Nút "Lưu" 56dp; "Ngừng dùng"/"Dùng lại" nút phụ như hiện tại (không "Xóa").
6. Trạng thái rỗng: `ArtEmptyState` (art `Label`, tông theo tab) + "Tạo danh mục chi/thu khác" (CTA như D-6); "Ngừng dùng" rỗng: không CTA. Đang tải: shimmer 4 hàng trong một thẻ. Lỗi: `ArtErrorState`. Thành công: sau lưu đóng bảng, hàng mới nháy 900 ms; Snackbar ngắn.

Thứ tự tab: Back -> phân đoạn -> chip lọc -> các hàng -> FAB. Trong bảng: Tên -> công tắc -> Lưu -> (Ngừng dùng).

### 3.6. S6 — Báo cáo sổ quỹ

#### Bố cục
```
+--------------------------------------------------+
| [<]        Báo cáo sổ quỹ                        |  hero, phụ đề = kỳ
+--------------------------------------------------+
|  [tile] QA M9 cash                        ▾      |  ChoiceCard 56dp (Tài khoản)
|  [Hôm nay |Tháng này |Tháng trước |Tùy chọn]     |  phân đoạn 4 mục
|  (khi Tùy chọn:  01/10 – 29/10/2026  ✎ )         |
|  ┌──────────────────────────────────────────┐    |
|  │ TỒN CUỐI KỲ                              │    |  hero tồn cuối kỳ (raised, primaryContainer)
|  │ 5.087.000 đ                  (moneyHero) │    |
|  │ Tồn đầu kỳ 0 đ  ·  số liệu đến 15:20     │    |
|  └──────────────────────────────────────────┘    |
|  ┌─────────────────┐ ┌──────────────────┐        |
|  │ [↓] Tổng thu     │ │ [↑] Tổng chi     │        |
|  │ +5.650.456 đ     │ │ −563.456 đ       │        |  moneyMedium
|  └─────────────────┘ └──────────────────┘        |
|  Thu và chi trong kỳ                             |
|  [==============Thu 91%===============][Chi 9%]  |  SplitBar
|  Sổ quỹ tính theo ngày ghi sổ…  (chú thích)      |
|  ┌ Theo loại giao dịch ─────────────── ⌄ ┐       |
|  │ Thu tiền bán hàng      +300.000 đ      │       |  thanh phân rã
|  │ ▇▇▇▇▇▇▇▇▇▇▇▇▇▇▇▇▇▇▇▇▇▇                 │       |
|  └────────────────────────────────────────┘       |
|  Các dòng sổ (14)                                |
|  29/10/2026                     (dính đỉnh)      |
|  ┌────────────────────────────────────────┐      |
|  │[tile] Số dư đầu kỳ         +5.000.000 đ│      |
|  │       Số dư đầu · 14:37    Số dư sau: … │      |
|  └────────────────────────────────────────┘      |
+--------------------------------------------------+
```
1. **Chọn tài khoản** `ChoiceCard` (như S2: tile 36dp `Wallet`, tên, loại nhỏ, chevron) [GIỮ luồng, bảng đáy như cũ].
2. **Chọn kỳ**: `AppSegmentedControl` 4 mục (Hôm nay, Tháng này, Tháng trước, Tùy chọn) khi `fontScale <= 1.15`; khi lớn hơn, **chip cuộn ngang [GIỮ `PillChip`] có mờ mép phải** (sửa O-19). Khi chọn "Tùy chọn": một `AssistChip`-giống 48dp dưới phân đoạn hiện khoảng ngày ("01/10/2026 – 29/10/2026" + biểu tượng `Edit`), chạm mở lại bảng "Tùy chọn" như cũ. Mọi ràng buộc ngày [GIỮ].
3. **Thẻ hero "Tồn cuối kỳ" [MỚI]** `ReportHeroCard`: `AppSurfaceCard(raised, tone = primaryContainer)`, đệm 16dp: nhãn `labelLarge` `onPrimaryContainer`; số `moneyHero` `onPrimaryContainer` autoSize (tồn âm: dấu "−" + `error`? **không**: giữ `onSurface` + chữ "Âm" không cần; dùng dấu "−" thật, như m9-design); dưới: "Tồn đầu kỳ {x}" `bodyMedium` (đây là chỉ số 2) và dòng "Số liệu tính đến 15:20" `labelMedium`. Số **đếm lên** khi tải xong (mục 4.4).
4. **Hai thẻ nhỏ** Thu | Chi [MỚI] `ReportStatCard(kind, label, value)`: `AppSurfaceCard`, tile 32dp (kind), nhãn `labelLarge`, số `moneyMedium` có dấu ("+5.650.456 đ" `successContent()`; "−563.456 đ" `onSurface`). Rộng bằng nhau (`weight(1f)`), cách 12dp; khi `fontScale >= 1.3` xếp dọc.
5. **Thanh Thu-Chi** `SplitBar` (cùng thành phần S1) trong thẻ: tiêu đề `titleSmall` "Thu và chi trong kỳ" (`m9_rpt_chart_title`), thanh cao 14dp, bên dưới hai chú thích có tile 16dp + chữ + phần trăm ("Thu 91%", "Chi 9%"; phần trăm làm tròn, tổng 100). Hai giá trị bằng 0: thanh nền trống + "Chưa có phát sinh trong kỳ" (`m9_rpt_chart_empty`). Mô tả trình đọc màn hình: "Thu 5.650.456 đồng, 91 phần trăm. Chi 563.456 đồng, 9 phần trăm."
6. **Chú thích** (`m9_rpt_note_posting`, `m9_rpt_note_transfer`) `labelMedium`, gập vào một dòng "ⓘ Về cách tính" mở rộng (48dp) **[MỚI chỉ hình thức]**: mặc định hiện dòng đầu rút gọn 1 dòng + "Xem thêm"; không đổi nội dung chuỗi. (Chờ Q-7; mặc định hiện đủ như hiện tại nếu không duyệt.)
7. **"Theo loại giao dịch" dạng thanh phân rã [SỬA]**: tiêu đề hàng 48dp + chevron xoay 180° (200 ms) [GIỮ thu gọn mặc định]; bên cạnh tiêu đề, **xem trước** khi thu gọn: chữ `labelMedium` "{n} loại" (`m9_rpt_breakdown_count`). Khi mở: **[MỚI]** `BreakdownBars(items: List<BarItem(label, valueText, ratio, kind)>)` trong `ui/common/Charts.kt`: mỗi mục hai dòng: dòng 1 nhãn loại (`bodyLarge`, 2 dòng được) + số có dấu (`moneyRow`); dòng 2 thanh ngang cao 8dp, nền `surfaceContainerHighest`, phần đầy theo `abs(value)/max(abs)` (tối thiểu 4dp nếu khác 0), màu `accent` theo dấu và loại (vào: Thu; ra: Chi; đối ứng hủy: Warning). Mô tả: "Thu tiền bán hàng, cộng 300.000 đồng, 5 phần trăm tổng ra/vào". Thanh vẽ bằng `Canvas`.
8. **Dòng sổ cái 2 dòng gọn [SỬA `LedgerRow`]**:
   - Tiêu đề ngày **dính đỉnh** (`stickyHeader`): `titleSmall` Bold, nền `background` 0,96, 40dp; (sổ cái tăng dần theo thời gian, thứ tự như cũ).
   - Các dòng cùng ngày trong một thẻ chung (như S1); mỗi dòng `heightIn(min = 60.dp)`:
     ```
     [tile 36]  Thu tiền hóa đơn HD00012          +300.000 đ
                Thu · QA M9 cash · 14:37         Số dư sau: 5.300.000 đ
     ```
     - Dòng 1 trái: **mô tả** = ghi chú > mã phiếu > nhãn loại; `bodyLarge` SemiBold, tối đa 2 dòng. Dòng 1 phải: số tiền `moneyRow` có dấu và màu.
     - Dòng 2 trái: `"{nhãn loại} · {tên tài khoản (chỉ khi xem Tất cả)} · {HH:mm}"` `labelMedium` `onSurfaceVariant`, tối đa 2 dòng; nếu dòng 1 chính là nhãn loại thì bỏ nhãn loại ở dòng 2. Dòng 2 phải: "Số dư sau: …" `labelMedium`, **chỉ khi xem một tài khoản** (BR giữ nguyên).
     - Tile 36dp theo loại (Thu: `ArrowDownward` Thu; Chi: `ArrowUpward` Chi; Đối ứng hủy: `Undo` Warning; loại khác theo dấu: Neutral với mũi tên tương ứng).
     - Nhãn loại là **chữ thường** trong dòng 2 (đã bỏ chip viền nền chen chúc), nhưng với **Đối ứng hủy** dòng 2 mang tiền tố `CashbookStatusBadge(Reversal)` nhỏ (nhãn chữ + màu cảnh báo).
     - Dòng có `expense_code`: chạm mở S3, có chevron 16dp ở cuối dòng 1, hàng >= 60dp; dòng khác không chạm (không gợn sóng, không chevron).
   - Cuối: "Tải tiếp"/lỗi/chú thích như cũ.

#### Vùng chạm / thứ tự
Back 48 -> Tài khoản 56 -> bốn mục kỳ (>= 48) -> (Tùy chọn: chip khoảng ngày 48) -> "Về cách tính" 48 -> "Theo loại giao dịch" 48 -> dòng sổ có mã phiếu (>= 60).

#### Trạng thái
| Trạng thái | Hiển thị |
|---|---|
| Đang tải | Shimmer: hero (96dp), hai thẻ (88dp), thanh (60dp), 6 dòng đúng khuôn; chọn tài khoản/kỳ khóa |
| Rỗng (kỳ trống) | Hero và hai thẻ vẫn hiện (giá trị bằng, thu/chi 0); thanh: trạng thái "Chưa có phát sinh"; vùng sổ: `ArtEmptyState` nhỏ (art `Event`/`ReceiptLong` Neutral) + "Đổi kỳ" (mở bảng kỳ) |
| Lỗi | `ArtErrorState` thay cả thẻ và danh sách (không giữ số cũ), lỗi tải tiếp như cũ |
| Thành công | Không có ghi; làm mới khi quay lại; số đếm lên |
| Không có quyền (STAFF) | Màn "Bạn không có quyền" [GIỮ] |

### 3.7. Menu Thêm — nhóm "Thu chi & Sổ quỹ"

1. Tiêu đề nhóm `labelMedium` hoa, Bold [GIỮ].
2. Thẻ nhóm `AppSurfaceCard` (sáng viền + bóng nhẹ; tối: tonal, không viền) thay `Surface` hiện tại.
3. Hàng thao tác nhanh: hai `CashflowActionButton(emphasis = Tonal)` cao 52dp, bo stadium (thay `Button` + `FilledTonalButton`), Chi trái, Thu phải, cách 12dp, đệm hàng 16dp: màu **cố định theo loại ở sáng và tối** (sửa O-5, O-21), cùng độ nổi; khi `fontScale >= 1.3` hai nút xếp dọc đầy chiều rộng.
4. Hàng mục (Phiếu thu chi, Báo cáo sổ quỹ, Danh mục thu chi) [GIỮ `MenuRow`] — ô tile teal đồng nhất các nhóm khác; **không đổi** để không phá menu. Chỉ đảm bảo biểu tượng khác nhau (`Receipt`, `BarChart`, `Label`; báo cáo hiện dùng biểu tượng ví trùng "Tài khoản & Sổ quỹ": đổi sang `BarChart`/`Assessment` để không trùng hàng "Tài khoản & Sổ quỹ" ở nhóm trên, theo ảnh 02-admin-more).
5. Vùng chạm: nút 52dp rộng >= 48 và cách 12dp; hàng mục >= 72dp như hiện tại.

---

## 4. Vi tương tác và chuyển động

Mọi chuyển động tuân theo `LocalReduceMotion` [MỚI] (mục 4.7). Thời lượng và easing (tokens trong `ui/common/Motion.kt` [MỚI]: `PosMotion.press = 100`, `short = 150`, `medium = 220`, `count = 450`, `check = 320`, `shimmer = 1200`; easing `FastOutSlowInEasing` cho vào/ra, `LinearOutSlowInEasing` cho xuất hiện, `LinearEasing` cho shimmer).

### 4.1. Shimmer
**[MỚI]** `Modifier.shimmer(enabled: Boolean = true)` trong `ui/common/Shimmer.kt`: một `rememberInfiniteTransition` **dùng chung cho cả khối khung xương** (đặt ở gốc `SkeletonRows`/`SkeletonScope`, truyền `Brush` xuống) để không tạo nhiều transition; `Brush.linearGradient` ngang 3 điểm (nền `surfaceContainerHigh` -> sáng hơn 12% -> nền) quét 1200 ms tuyến tính lặp; chỉ đọc trong `drawWithCache`/`drawBehind` (không recompose). Giảm chuyển động: màu phẳng `surfaceContainerHigh`, không quét. Thay hiệu ứng alpha chớp (0,3-0,7) hiện tại.

### 4.2. Nhấn
- Hàng danh sách, thẻ có `onClick`: `Modifier.pressScale(0.98f)` [MỚI] (animate `graphicsLayer.scale` 100 ms khi `isPressed`, trả lại 150 ms) + gợn sóng M3 mặc định.
- `CashflowActionButton`: co 0,97 khi nhấn 100 ms.
- Chip cộng nhanh: gợn sóng và con số cộng "nhảy" nhẹ (xem 4.4).

### 4.3. Đổi tab / bộ lọc
- Phân đoạn: chỉ báo trượt (animate offset + width, 200 ms `FastOutSlowInEasing`).
- Đổi bộ lọc/loại: giữ danh sách cũ ở alpha 0,4 trong khi tải (tránh trắng màn hình), rồi `Crossfade`/`AnimatedContent(fadeIn 180ms togetherWith fadeOut 120ms)` sang danh sách mới; không trượt ngang (tránh hiểu nhầm hướng). Khung xương chỉ hiện khi **chưa có dữ liệu** (lần tải đầu hoặc đổi bộ lọc làm rỗng).
- Mở rộng "Theo loại giao dịch": `AnimatedVisibility(expandVertically + fadeIn)` 220 ms; chevron xoay 180° 200 ms.
- Chuyển trạng thái (tải -> nội dung -> lỗi): `AnimatedContent` với `fadeIn(180)/fadeOut(120)`; hoặc `Crossfade` nếu đơn giản.

### 4.4. Xuất hiện hàng và số đếm
- Hàng phiếu, dòng sổ: `Modifier.animateItem()` (đặt ở phần tử gốc của `item`, `key` ổn định = id; fade-in 200 ms khi chèn mới, di chuyển 220 ms khi danh sách đổi). **Không** dùng `entrance()` cho từng hàng của danh sách dài (tránh trễ); `entrance()` chỉ cho thẻ tổng/hero khi vào màn (260 ms, có sẵn).
- Tải trang tiếp: không hiệu ứng thêm (chỉ `animateItem`).
- **Số đếm lên** [MỚI] `rememberCountUp(target: Long, enabled): Long` trong `Motion.kt`: `animateFloatAsState`/`Animatable` 450 ms `LinearOutSlowInEasing` từ giá trị cũ (hoặc 0 ở lần đầu) tới đích; chỉ cho các số tổng ở **thẻ tổng S1, hero tồn cuối kỳ và hai thẻ S6** khi giá trị đổi (không áp cho hàng danh sách; không làm số đổi liên tục ảnh hưởng đọc: trình đọc màn hình nhận **giá trị cuối** ngay, `semantics { contentDescription = giá trị đích }`). Đối với phần "Hiển thị chữ", dùng `MoneyText` đọc giá trị đang đếm bằng lambda (`graphicsLayer`/`drawText` hoặc `State` đọc trong phase layout/draw) để giảm recompose; nếu khó, chấp nhận recompose cục bộ chỉ trong `MoneyText`.
- Chip cộng nhanh (S2): số trong ô hero **không** đếm (phải thấy đúng số ngay). Chỉ có "nảy" 1,0 -> 1,04 -> 1,0 trong 150 ms.

### 4.5. Thành công sau lưu
Luồng không đổi (lưu -> về S1). Ở S1:
1. **Hàng nổi bật**: hàng của phiếu vừa lập (theo id có sẵn trong hiệu ứng kết quả dùng cho nút "Xem") được cuộn vào tầm nhìn nếu cần (không cuộn khi đã thấy) và nền hàng chuyển `container` (tông kind) alpha 0,5 -> trong suốt trong 900 ms (`animateColorAsState` 150 ms vào, 750 ms ra).
2. **Toast** [MỚI] `AppToastHost(state)` + `AppToast(visuals)` trong `ui/common/AppToast.kt` (thay `SnackbarHost` mặc định chỉ ở M9; M1-M8 không đổi): nổi 16dp phía trên thanh nút đáy, bo 16dp, nền `inverseSurface`, bên trái **dấu tick vẽ động** 24dp trong vòng tròn `tertiary` (vẽ `Path` bằng `Canvas` 320 ms `FastOutSlowIn`, kèm co 0,6 -> 1 spring); nội dung `bodyMedium` "Đã ghi phiếu chi PC… · số tiền" (chuỗi hiện có); nút hành động "Xem" (`TextButton`, 48dp, màu `inversePrimary`); thời gian 4 giây (`SnackbarDuration.Long`); lướt ngang để đóng; trình đọc màn hình đọc `liveRegion = Polite`.
3. **Haptic** xác nhận khi dữ liệu đã lưu (4.6).
4. Không làm chậm: toast và nháy hàng chạy **sau** khi S1 đã hiển thị và nhận thao tác; không có màn trung gian, không có chờ hoạt ảnh.
Hủy phiếu thành công (S4 -> S3): hộp đóng (fade 150 ms), S3 chuyển trạng thái "Đã hủy" bằng `AnimatedContent` (huy hiệu đổi, số tiền gạch, timeline thêm nút Đối ứng với `animateItem`/`expandVertically`), toast "Đã hủy phiếu…". Lưu danh mục: bảng đóng, hàng mới nháy.

### 4.6. Haptic
**[MỚI]** `rememberCashbookHaptics()` trong `ui/common/Haptics.kt` bọc `LocalHapticFeedback`/`LocalView`: `confirm()` (API 30+: `HapticFeedbackConstants.CONFIRM`; thấp hơn: `LongPress`) khi lưu thành công; `reject()` (API 30+: `REJECT`; thấp hơn: `LongPress`) khi hủy phiếu thành công và khi lỗi chặn (không đủ số dư); `tick()` (`TextHandleMove`, giữ như nút chính) khi chạm nút chốt. Không rung khi chạm chip hay chuyển tab. Tôn trọng cài đặt rung của hệ thống (do hệ thống xử lý).

### 4.7. Giảm chuyển động
**[MỚI]** `LocalReduceMotion` (provide ở `PosTaxTheme` hoặc `rememberReduceMotion()` đọc `Settings.Global.ANIMATOR_DURATION_SCALE == 0f`; làm mới khi `ON_RESUME`). Khi bật: shimmer phẳng; `rememberCountUp` trả giá trị đích ngay; không `pressScale`; `animateItem` tắt (`Modifier` bỏ); `AnimatedContent` -> cắt tức thời (hoặc fade 0 ms); dấu tick hiện ngay (không vẽ động); nháy hàng nổi bật = nền tĩnh 900 ms rồi mất (vẫn báo kết quả bằng toast). Haptic vẫn giữ.

---

## 5. Khả năng truy cập và độ bền

### 5.1. Tương phản
- Chữ ≥ 4,5:1, biểu tượng/hình ≥ 3:1 ở cả sáng và tối (bảng 2.1). Số tiền Chi là `onSurface` (đạt hơn 12:1); Thu `successContent()` (≥ 8:1).
- Chữ trên nền tonal (`onContainer`) ≥ 4,5:1; chữ phụ `onSurfaceVariant` (A9B4BA trên 161C20 ≈ 8:1; 657084 trên trắng ≈ 5,1:1).
- Nền thanh Chi/Thu cạnh nhau phải phân biệt được **không dựa vào màu**: hai đoạn cách nhau khe 2dp; có nhãn chữ + phần trăm dưới thanh; có dấu trong số tiền.
- Hàng phiếu hủy alpha 0,72: không giảm alpha trên chữ nếu sẽ dưới 4,5:1; dùng `onSurfaceVariant`.

### 5.2. Vùng chạm
Mọi phần tử chạm >= 48x48dp (nút hero, chip, hàng, thẻ tài khoản, công tắc, "Xem" trong toast). Phần tử trang trí (tile, thanh) không chạm. Hai phần tử chạm kề nhau cách >= 8dp (trừ hai `IconButton` hero: xem 3.1).

### 5.3. Font 130% và 200%, màn 360dp, xoay
- Áp dụng 2.7. Kiểm tra mọi màn ở 360x640dp, font 200%: **không cắt** số tiền, tên danh mục, mã phiếu, tài khoản (cho xuống dòng hoặc xếp dọc); nút đáy không tràn; nội dung cuộn được; thanh đáy không che hơn 1/4 màn (ở font 200% nút đáy S1 xếp dọc cũng có thể chiếm 2 hàng: chấp nhận, đệm đáy danh sách theo chiều cao thực đo được bằng `onSizeChanged`).
- Xoay ngang (không phải ưu tiên nhưng không hỏng): bố cục một cột, thẻ không quá rộng: giới hạn `widthIn(max = 640.dp)` căn giữa cho thân; `AmountHeroField` không phóng quá 40sp; trạng thái (số tiền, bộ lọc, bảng đang mở) giữ khi xoay qua `rememberSaveable`/ViewModel như m9-design 2.8; `shimmer`/count-up không chạy lại khi xoay nếu dữ liệu không đổi (khóa bằng giá trị đích).
- Màn nhỏ 360dp: hàng phiếu rộng tối thiểu 312dp nội dung: số tiền 96dp + tile 40dp + 3 khe 12dp -> tên còn ~130dp (đủ 2 dòng).

### 5.4. Trình đọc màn hình (TalkBack)
- **Hàng phiếu**: `semantics(mergeDescendants = true)` một câu: "{Chi|Thu khác}, {danh mục}, {số tiền} đồng, {tài khoản}, {giờ}, mã {mã}, {đã ghi|đã hủy}" (mở rộng khóa `m9_list_row_desc` thêm tài khoản, giờ, mã, trạng thái: khóa mới `m9_list_row_desc_full`, khóa cũ giữ cho QA). Hành động: "Mở chi tiết" (`onClickLabel`).
- **Thẻ tổng S1**: nhóm một nút "Tổng hợp: 15 phiếu. Tổng chi 810.000 đồng. Tổng thu 547.000 đồng. Chênh lệch âm 263.000 đồng" (`m9_list_summary_desc`).
- **Thanh Thu-Chi / phân rã**: `Canvas` có `Modifier.semantics { contentDescription = ...; role = Role.Image }`; phần chú thích hiển thị là con của nhóm và `clearAndSetSemantics` khi trùng nội dung. Không cảnh báo màu một mình.
- **Số đếm lên**: ngữ nghĩa chứa giá trị đích, không phát từng giá trị trung gian; không `liveRegion` trên số đếm.
- **Tiêu đề ngày dính**: `semantics { heading() }`.
- **Phân đoạn/chip**: `selectable` (`Role.RadioButton`/`Tab`), "đã chọn" có trong trạng thái; biểu tượng trang trí `contentDescription = null`.
- **Công tắc `SwitchRow`**: `toggleable(role = Role.Switch)`, trạng thái và mô tả gộp.
- **Toast**: `liveRegion`, nút "Xem" có nhãn "Xem phiếu {mã}".
- **Nút hero icon (Báo cáo, Danh mục)**: `contentDescription` bằng nhãn cũ; Tooltip.
- **Ô số tiền hero**: ngữ nghĩa "Số tiền, 123.456 đồng" (xem 3.2); chip cộng nhanh "Cộng 50.000 đồng".
- **Trạng thái trang** (rỗng/lỗi): tiêu đề `heading`, nút có nhãn; `ArtEmptyState` art bị bỏ khỏi cây ngữ nghĩa.
- Thứ tự duyệt = thứ tự đọc từ trên xuống; hộp thoại bẫy tiêu điểm; sau khi báo lỗi tiêu điểm về ô lỗi và có thông báo lỗi.

### 5.5. Chế độ tối
Mọi token trong bảng 2.1 có giá trị tối. Thẻ tối dùng `surfaceContainer`/`surfaceContainerHigh` (tonal) thay viền để tách nền; viền chỉ khi trạng thái chọn/lỗi/tiêu điểm. Hero teal giữ nguyên (nền tối đủ tương phản với chữ trắng). Không trộn alpha của `Color.White`/`Black` ngoài hero. Nút Chi/Thu và tile cùng tông ở sáng/tối (xem 2.1, 2.5).

### 5.6. Hiệu năng
- `LazyColumn`: `key` ổn định (id phiếu, id dòng sổ; tiêu đề ngày `key = "d_{ngày}"` thay vì số thứ tự để không nhảy khi chèn); `contentType` cho `Day`, `Item`, `Footer` để tái dùng composable.
- `buildRows`, tổng ngày, tỉ lệ thanh, nhãn dòng 2 tính trong `remember(items)`/`derivedStateOf`; không tính trong khối `items`.
- Tham số của composable hàng là kiểu ổn định (`@Immutable` data class cho mô hình hiển thị `ExpenseRowUi`: id, tên, dòng 2 đã định dạng, số tiền đã định dạng, kind, trạng thái); lambda `onClick` dùng `remember`/tham chiếu hàm với id (tránh tạo lambda mới mỗi lần).
- Chuyển động đọc trong `graphicsLayer`/`drawBehind` (giai đoạn vẽ), không đọc trong thân composable. Một `InfiniteTransition` cho cả khối shimmer.
- Không ảnh bitmap/vector lớn: biểu tượng là `ImageVector` có sẵn (extended icons); minh họa rỗng vẽ bằng hình cơ bản; biểu đồ bằng `Canvas`; không dùng `Lottie` hay ảnh.
- Độ nổi: bóng chỉ cho thẻ tổng, hero tồn cuối kỳ, biên lai, thanh đáy (không bóng trên từng hàng danh sách). Không `Modifier.blur`.
- Sticky header: dùng `stickyHeader` chuẩn; nền đặc để tránh vẽ chồng chữ xuyên thấu.

---

## 6. Chuỗi cần thêm (`res/values/strings_m9.xml`, tiền tố `m9_`; chỉ chuỗi hình thức mới, không đổi chuỗi nghiệp vụ hiện có)

| Khóa | Nội dung |
|---|---|
| `m9_status_reversal` | ĐỐI ỨNG |
| `m9_state_error_title` | Không tải được |
| `m9_list_row_desc_full` | %1$s, %2$s, %3$s đồng, tài khoản %4$s, lúc %5$s, mã %6$s, %7$s |
| `m9_list_summary_desc` | Tổng hợp: %1$d phiếu. Tổng chi %2$s đồng. Tổng thu %3$s đồng. Chênh lệch %4$s đồng |
| `m9_list_day_total` | Chi %1$s · Thu %2$s |
| `m9_list_day_total_desc` | Trong ngày: chi %1$s đồng, thu %2$s đồng |
| `m9_list_income_prefix` | Thu khác · %1$s |
| `m9_list_shortcut_report_desc` | Báo cáo sổ quỹ (giữ nhãn chữ cũ) |
| `m9_form_group_classify` | Phân loại |
| `m9_form_group_detail` | Chi tiết |
| `m9_form_quick_add` | +%1$s |
| `m9_form_quick_add_desc` | Cộng %1$s đồng |
| `m9_form_amount_clear` | Xóa số tiền |
| `m9_form_amount_desc` | Số tiền, %1$s đồng |
| `m9_form_time_now` | Bây giờ |
| `m9_form_time_yesterday` | Hôm qua |
| `m9_form_time_pick` | Chọn ngày… |
| `m9_form_saving` | Đang lưu… |
| `m9_form_confirm_receipt_title_expense` / `_income` | Xác nhận ghi phiếu chi? / thu? (dùng khóa hiện có nếu trùng) |
| `m9_detail_danger_title` | Khu vực nguy hiểm |
| `m9_detail_danger_hint` | Hủy phiếu sẽ đổi trạng thái và hoàn tiền về tài khoản. Không thể khôi phục. |
| `m9_void_summary_desc` | Phiếu %1$s, %2$s, %3$s đồng |
| `m9_void_voiding` | Đang hủy… |
| `m9_cat_row_desc` | %1$s, %2$s, %3$s |
| `m9_rpt_chart_title` | Thu và chi trong kỳ |
| `m9_rpt_chart_empty` | Chưa có phát sinh trong kỳ |
| `m9_rpt_chart_desc` | Thu %1$s đồng, %2$d phần trăm. Chi %3$s đồng, %4$d phần trăm. |
| `m9_rpt_breakdown_count` | %1$d loại |
| `m9_rpt_breakdown_item_desc` | %1$s, %2$s đồng |
| `m9_rpt_hero_label` | (dùng khóa nhãn "Tồn cuối kỳ" hiện có) |
| `m9_rpt_period_custom_edit` | Sửa khoảng ngày |
| `m9_rpt_about_calc` | Về cách tính |
| `m9_toast_view_desc` | Xem phiếu %1$s |
| `m9_empty_art_desc` | (không cần: trang trí) |

Dấu `%` viết `%%`, `&` viết `&amp;`, quy ước như `m9-design.md` mục 10. Mọi chuỗi cũ giữ nguyên khóa và nội dung.

---

## 7. Phân công cho Dev-frontend

### 7.1. Danh sách thành phần dùng chung mới/sửa (vị trí file)

| # | Tên | Loại | Vị trí | Tham số chính | Ảnh hưởng M1-M8 |
|---|---|---|---|---|---|
| C-1 | Token màu Chi (8 hằng) | MỚI | `ui/theme/Color.kt` | `ExpenseAccent/OnAccent/Container/OnContainer` x {Light, Dark} | Không |
| C-2 | `CashflowKind`, `CashflowTone`, `cashflowTone()`, `amountTextColor()` | MỚI | `ui/theme/SemanticContent.kt` | như 2.1 | Không |
| C-3 | `MoneyTextStyles` (`moneyHero/Large/Medium/Row/Small`) | MỚI | `ui/theme/Type.kt` | — | Không (không đổi `PosTaxTypography`) |
| C-4 | `PosSpacing`, `PosRadius`, `PosElevation` | MỚI | `ui/theme/Dimens.kt` | — | Không |
| C-5 | `PosMotion`, `LocalReduceMotion`, `rememberCountUp`, `Modifier.pressScale` | MỚI | `ui/common/Motion.kt` | — | Không |
| C-6 | `Modifier.shimmer`, `SkeletonScope` | MỚI | `ui/common/Shimmer.kt` | — | Không |
| C-7 | `rememberCashbookHaptics` (confirm/reject/tick) | MỚI | `ui/common/Haptics.kt` | — | Không |
| C-8 | `AppIconTile`, `CashflowIconTile` | MỚI | `ui/common/AppIconTile.kt` | `kind`, `size`, `iconOverride` | Không |
| C-9 | `AppSurfaceCard` | MỚI | `ui/common/AppSurfaceCard.kt` | `raised`, `tone`, `onClick` | Không |
| C-10 | `MoneyText` | MỚI | `ui/common/MoneyText.kt` | `style`, `color`, `strikethrough`, `autoSize`, `minScale`, `semanticsText` | Không |
| C-11 | `CashflowActionButton` | MỚI | `ui/common/CashflowActionButton.kt` | `kind`, `emphasis`, `loading`, `enabled` | Không |
| C-12 | `SplitBar`, `BreakdownBars` (Canvas) | MỚI | `ui/common/Charts.kt` | danh sách đoạn (giá trị, màu, mô tả) | Không |
| C-13 | `ArtEmptyState`, `EmptyArt`, `ArtErrorState` | MỚI | `ui/common/ArtStates.kt` | như 2.6 | Không (`EmptyState`, `ErrorState` cũ giữ nguyên) |
| C-14 | `ReceiptCard`, `ReceiptDivider`, `DetailRow` | MỚI | `ui/common/ReceiptCard.kt` | — | Không |
| C-15 | `SwitchRow` | MỚI | `ui/common/SwitchRow.kt` | `title, supporting, checked, onCheckedChange, enabled, leadingIcon` | Không |
| C-16 | `ChoiceCard` (hiển thị thay `ChoiceField` ở M9) | MỚI | `ui/common/ChoiceCard.kt` | `label, valueContent, placeholder, onClick, error` | Không (`ChoiceField` giữ) |
| C-17 | `AppToastHost`, `AppToast` + `AnimatedCheck` | MỚI | `ui/common/AppToast.kt` | `SnackbarHostState`, tick động | Không |
| C-18 | `AppSegmentedControl` + `leadingIcons`, `selectedContentColors`, `animatedIndicator` | SỬA (chỉ thêm tham số mặc định) | `ui/common/AppSegmentedControl.kt` | giá trị mặc định = hành vi cũ | Không nếu giữ mặc định (kiểm tra M1-M8 bằng ảnh chụp) |
| C-19 | Mép mờ cuộn ngang (`Modifier.fadingEdges`) cho hàng chip | MỚI | `ui/common/Motion.kt` hoặc `ui/common/FadingEdges.kt` | `edge: Dp = 24.dp` | Không (chỉ M9 dùng) |
| C-20 | `CashbookStatusBadge`, `CashflowSummaryCard`, `AccountPicker`, `ReportHeroCard`, `ReportStatCard`, `LedgerRow` mới, `ExpenseCard` mới | MỚI/SỬA | `feature/cashbook/**/components/` | — | Chỉ M9 |
| C-21 | `CashbookMenuSection` dùng `AppSurfaceCard`, `CashflowActionButton(Tonal)` | SỬA | `feature/more/components/` | — | Chỉ nhóm M9 |
| C-22 | `AmountHeroField` | MỚI | `ui/common/AmountHeroField.kt` | `value, onValueChange, kind, error, helper, enabled, maxLength` | Không |

`PillChip` (`feature/products/components`, `internal`) **không đổi**; M9 tiếp tục dùng nguyên trạng. `AppSectionCard`, `AppDialog`, `AppBottomActionBar`, `AppHero*`, `EmptyState`, `ErrorState`, `AppTextField` **giữ nguyên chữ ký**.

### 7.2. Thứ tự làm và phụ thuộc

1. **Nền tảng** (không đổi màn nào): C-1, C-2, C-3, C-4 -> kiểm tra tương phản bằng công cụ, **bản chụp ảnh M1-M8 trước/sau để xác nhận không đổi**.
2. Thành phần dùng chung: C-5, C-6, C-7 -> C-8, C-9, C-10 -> C-11, C-12, C-13, C-14, C-15, C-16, C-17, C-18, C-19, C-22. (Phụ thuộc: C-8/C-11 cần C-2; C-9 cần C-4; C-12 cần C-2, C-5; C-17 cần C-5.)
3. **Màn theo thứ tự giá trị/rủi ro**: S1 (danh sách + thanh đáy + trạng thái) -> menu Thêm -> S2 (form + hộp xác nhận) -> S3 (biên lai) -> S4 (hộp hủy) -> S5 (danh mục) -> S6 (báo cáo). Lý do: S1 và menu chứng minh ngôn ngữ thị giác sớm; S6 nhiều Canvas nên làm cuối.
4. Sau mỗi màn: chạy các kịch bản `UI-M9P-xx` tương ứng (mục 8) ở sáng/tối/130%/200%/360dp; không đổi `UI-M9-xx` đã có (kết quả nghiệp vụ giữ nguyên).
5. Không bắt đầu màn kế tiếp khi màn trước còn lỗi cắt chữ ở 200%.

### 7.3. Quy tắc cài đặt bắt buộc
- Không hex, không `fontSize`/`dp` ma thuật ngoài token ở màn M9; dùng `PosSpacing`/`PosRadius`/`MoneyTextStyles`/`MaterialTheme.typography`.
- Chuỗi mới theo mục 6; không ghép chuỗi bằng `+` trong giao diện cho chuỗi có tham số.
- `testTag` hiện có (`m9_skeleton`, `m9_skeleton_cards`, ...) giữ nguyên; thêm tag mới cho thành phần mới theo dạng `m9_...`.
- Không thêm nút, không thêm lần chạm: chip cộng nhanh và chip thời điểm là **tùy chọn tắt được**, không bắt buộc.
- Không đổi ViewModel/Repository/DTO; tổng ngày và tỉ lệ được tính ở lớp hiển thị từ dữ liệu có sẵn (`summary`, danh sách đã tải).

---

## 8. Danh sách kiểm tra chấp nhận bằng mắt cho QA (UI-M9P-xx)

Chữ viết tắt: S = sáng, T = tối, F130, F200 = cỡ chữ hệ thống 130%/200%, M360 = màn 360x640dp. "Mọi" = S, T, F130, F200, M360.

| ID | Màn | Trạng thái | Kết quả mong đợi |
|---|---|---|---|
| UI-M9P-01 | S1 | S + T | Thẻ tổng có thanh tỉ lệ Chi/Thu; Chi và Thu khác màu, hai đoạn có khe, có chữ "Chi" và "Thu khác" cùng số; số khớp `summary` máy chủ |
| UI-M9P-02 | S1 | S + T | Hàng phiếu: tile vuông bo màu theo loại (Chi chàm, Thu xanh) + mũi tên khác chiều; số tiền căn phải đậm có dấu; mã phiếu nhỏ bên phải không bị cắt; Chi **không đỏ** |
| UI-M9P-03 | S1 | S | Chuyển ảnh xám: vẫn phân biệt Chi/Thu bằng dấu và mũi tên (không dựa vào màu) |
| UI-M9P-04 | S1 | Mọi | Tiêu đề ngày dính đỉnh khi cuộn; có tổng ngày ở các nhóm đủ dữ liệu; nhóm cuối khi còn trang tiếp **không** hiện tổng sai |
| UI-M9P-05 | S1 | F200 + M360 | Không có "đ" tách dòng; tên danh mục xuống 2 dòng thay vì "…" cắt; số tiền còn nguyên; hàng không vượt mép |
| UI-M9P-06 | S1 | F200 | Hai nút đáy: biểu tượng trên chữ hoặc xếp dọc, không tràn, vẫn phân biệt Chi/Thu; thanh đáy không che quá 1/4 màn |
| UI-M9P-07 | S1 | S + T | Hai nút Chi/Thu cùng độ nổi, cùng tông ở sáng và tối (Chi chàm, Thu xanh); vô hiệu: mờ nhưng còn nhận ra tông |
| UI-M9P-08 | S1 | Mọi | Hero có hai nút biểu tượng Báo cáo, Danh mục (ẩn Báo cáo với người không có quyền); hộp gợi ý khi nhấn giữ; `contentDescription` đúng; phiếu đầu hiện trong màn đầu tiên (>= 2 hàng thấy ngay ở 360x640 S) |
| UI-M9P-09 | S1 | S + T | Phân đoạn có biểu tượng/màu theo loại; chỉ báo trượt mượt; chip lọc có mờ mép phải khi còn chip bị che |
| UI-M9P-10 | S1 | S + T | Đổi bộ lọc: danh sách cũ mờ trong lúc tải rồi crossfade; không màn trắng; không nhảy bố cục |
| UI-M9P-11 | S1 | S + T | Tải: shimmer đúng khuôn hàng (tile, hai dòng, số); không còn chớp alpha; `m9_skeleton` còn trong cây |
| UI-M9P-12 | S1 | S + T | Rỗng: minh họa lớn, tiêu đề, câu, hai nút Chi/Thu (tonal) + "Quản lý danh mục"; không nút khi không có quyền ghi |
| UI-M9P-13 | S1 | S + T | Lỗi mạng: tile `errorContainer`, biểu tượng WifiOff, câu dễ hiểu, "Thử lại" 48dp hoạt động; bộ lọc còn đó |
| UI-M9P-14 | S1 | Mọi | Phiếu hủy: số gạch ngang `onSurfaceVariant`, huy hiệu "ĐÃ HỦY" có biểu tượng, chữ vẫn đọc rõ |
| UI-M9P-15 | S2 | S + T | Ô số tiền là hero: cỡ ~32sp căn giữa, nền tonal theo loại, định dạng ngàn ngay khi gõ, con trỏ không nhảy; "0" mờ khi rỗng |
| UI-M9P-16 | S2 | F200 + M360 | Số 14 chữ số tối đa vừa khung (co chữ tới 60%), không cắt, không tràn |
| UI-M9P-17 | S2 | S | Chip `+50.000/+100.000/+500.000` cộng dồn đúng, vô hiệu khi vượt tối đa; "Xóa" xóa số; hộp xác nhận vẫn hiện đúng số; không có chip nào làm lưu ngay |
| UI-M9P-18 | S2 | S + T | Hai nhóm "Phân loại" và "Chi tiết" tách rõ; danh mục dạng thẻ có tile; chạm mở bảng đáy như cũ (số lần chạm không tăng) |
| UI-M9P-19 | S2 | S + T | Tài khoản dạng thẻ nhỏ (<= 4 tài khoản), **không số dư**, thẻ chọn có viền + tick; > 4: ô chọn mở bảng |
| UI-M9P-20 | S2 | S | Chip thời điểm: "Bây giờ" mặc định; "Hôm qua" cho thời điểm hôm qua giờ hiện tại, không gửi ở tương lai; "Chọn ngày…" mở bộ chọn, chip hiện giá trị; "Bây giờ" đặt lại |
| UI-M9P-21 | S2 | S + T | Lưu: nút đang xử lý có spinner + "Đang lưu…", các ô khóa, không bấm đúp được; lỗi: tiêu điểm về ô lỗi, thông báo dưới ô |
| UI-M9P-22 | S2 | S + T | Hộp xác nhận kiểu biên lai: số tiền lớn căn giữa, đường đứt nét, các hàng nhãn-giá trị, nút "Quay lại sửa" an toàn; F200: nhãn-giá trị xếp dọc |
| UI-M9P-23 | S2→S1 | S + T | Lưu thành công: về S1 ngay (không chờ), hàng mới nháy ~0,9 s, toast có tick vẽ động + "Xem" hoạt động; haptic xác nhận (máy thật hoặc nhật ký) |
| UI-M9P-24 | S3 | S + T | Biên lai: tile 56dp, số tiền hero, đường đứt nét có khuyết hai bên, các hàng nhãn-giá trị; không còn danh sách nhãn dài; không có `balance_after` |
| UI-M9P-25 | S3 | S + T | Timeline: phiếu đã ghi có 1 nút; phiếu đã hủy có 2 nút (Ghi sổ, Đối ứng hủy phiếu), đối ứng tông Warning, dấu đúng |
| UI-M9P-26 | S3 | S + T | Huy hiệu trạng thái đọc rõ trong hero (biểu tượng + chữ) |
| UI-M9P-27 | S3 | ADMIN S + T | "Khu vực nguy hiểm" riêng: viền/nền tông lỗi, nút "Hủy phiếu" 48dp; MANAGER/STAFF không thấy; phiếu đã hủy không thấy; chỉ đọc/mất mạng: nút mờ |
| UI-M9P-28 | S3 | F200 + M360 | Hàng nhãn-giá trị xếp dọc; số tiền hero không cắt; cuộn được hết tới khu vực nguy hiểm |
| UI-M9P-29 | S4 | S + T | Hộp hủy: biểu tượng cảnh báo trên nền `errorContainer`, tóm tắt phiếu, giải thích đọc rõ (>= 4,5:1), nút "Giữ phiếu" viền (an toàn), nút "Hủy phiếu" đỏ |
| UI-M9P-30 | S4 | S + T | Nút "Hủy phiếu" vô hiệu vẫn mang sắc nguy hiểm nhạt (không xám phẳng); đang hủy: spinner + "Đang hủy…", không đóng bằng chạm ngoài; lỗi nghiệp vụ trong hộp, không số dư |
| UI-M9P-31 | S5 | S + T | Hàng danh mục: tile, tên, dòng phụ trừ thuế có biểu tượng; không còn nhãn "ĐANG DÙNG" ở tab Đang dùng; tab Ngừng dùng: hàng mờ + nhãn "NGỪNG DÙNG" |
| UI-M9P-32 | S5 | S + T | Bảng Thêm/Sửa: công tắc trừ thuế là hàng cài đặt, chạm cả hàng bật/tắt, TalkBack đọc trạng thái; chỉ cho Chi |
| UI-M9P-33 | S5 | S + T | FAB theo tab (Chi chàm, Thu xanh), thu gọn khi cuộn, không che hàng cuối; rỗng: minh họa + CTA theo loại; "Ngừng dùng" rỗng không CTA |
| UI-M9P-34 | S6 | S + T | Hero "Tồn cuối kỳ" nổi bật, tồn đầu kỳ ở dưới; hai thẻ Thu/Chi có tile; số đếm lên ~0,45 s khi tải; TalkBack đọc giá trị đích |
| UI-M9P-35 | S6 | S + T | Thanh Thu-Chi: tỉ lệ đúng; có chữ và % dưới thanh; thu=chi=0: trạng thái "Chưa có phát sinh"; TalkBack đọc nội dung |
| UI-M9P-36 | S6 | S + T | "Theo loại giao dịch": thu gọn mặc định có "{n} loại"; mở ra: thanh phân rã tỉ lệ đúng, màu theo dấu, nhãn chữ + số có dấu |
| UI-M9P-37 | S6 | S + T | Dòng sổ cái 2 dòng: dòng 1 mô tả + số tiền; dòng 2 loại · tài khoản · giờ; không còn chip chen chúc; mô tả không bị cắt ("Số dư đầu kỳ" đọc đủ) |
| UI-M9P-38 | S6 | S + T | Tiêu đề ngày dính; "Số dư sau" chỉ khi xem một tài khoản; dòng có mã phiếu có chevron và mở S3; dòng không mã không chạm |
| UI-M9P-39 | S6 | Mọi | Bộ chọn kỳ: phân đoạn (<= F130); F200/M360: chip cuộn có mép mờ; chọn "Tùy chọn" hiện khoảng ngày và sửa được |
| UI-M9P-40 | S6 | F200 + M360 | Hai thẻ Thu/Chi xếp dọc; hero không cắt số; không tràn ngang |
| UI-M9P-41 | Menu Thêm | S + T | Nút Chi/Thu cùng tông ở sáng và tối (Chi chàm tonal, Thu xanh tonal), cùng độ nổi; F200 xếp dọc; hàng mục không trùng biểu tượng với "Tài khoản & Sổ quỹ" |
| UI-M9P-42 | Toàn M9 | Giảm chuyển động bật | Shimmer phẳng, không đếm lên, không nảy, tick hiện ngay, không `animateItem`; mọi thao tác vẫn đúng |
| UI-M9P-43 | Toàn M9 | TalkBack | Hàng phiếu đọc 1 câu đủ; thẻ tổng đọc gộp; biểu đồ có mô tả; tiêu đề ngày là heading; công tắc có trạng thái; toast đọc kèm nút "Xem phiếu {mã}" |
| UI-M9P-44 | Toàn M9 | Xoay màn | Xoay ngang/dọc không mất dữ liệu form, bộ lọc, bảng mở; số đếm/shimmer không lặp lại vô lý |
| UI-M9P-45 | Toàn M9 | Hiệu năng | Cuộn 200 phiếu mượt (không giật khung nhìn thấy được); chèn phiếu mới không làm danh sách nhảy; Layout Inspector không báo recomposition quá mức của hàng khi cuộn |
| UI-M9P-46 | M1-M8 | S + T | Ảnh chụp các màn M1-M8 trước và sau khi thêm token/thành phần chung **giống hệt** (đặc biệt `AppSegmentedControl`, `AppSectionCard`, `AppDialog`, `PillChip`) |
| UI-M9P-47 | Toàn M9 | S + T | Không có "Ghi nợ", "Đồng bộ số dư", "Xuất", "Sửa phiếu", "Xóa phiếu/danh mục"; không số dư với người không có quyền (chọn tài khoản S2, S3 không `balance_after`) |
| UI-M9P-48 | Toàn M9 | Mọi | Mọi phần tử chạm >= 48dp (kiểm bằng Accessibility Scanner); chữ >= 4,5:1; biểu tượng >= 3:1 |

---

## 9. Đề xuất, chưa duyệt (ngoài phạm vi, không cài trong đợt này)

- **Biểu đồ cột Thu-Chi theo ngày/tuần** cho S6: hiện API báo cáo chỉ trả tổng kỳ và `breakdown` theo loại, **không có chuỗi theo ngày**; tự cộng từ các dòng sổ đã tải sẽ sai khi phân trang. Cần Architect/BE thêm trường chuỗi theo ngày (ví dụ `daily: [{date, in, out}]`) trước khi làm; khi có, vẽ bằng `Canvas` (cột kép Thu/Chi, trục ngày rút gọn, mô tả đủ cho trình đọc màn hình).
- Biểu tượng riêng cho từng danh mục (người dùng chọn): cần thêm trường lưu trữ (API/DB).
- Mẫu "phiếu lặp" (chi cố định hàng tháng) và "chạm giữ để nhân đôi phiếu".
- Chia sẻ biên lai dạng ảnh/PDF (D-8 loại xuất báo cáo khỏi M9; phải hỏi lại).
- Bộ chọn ngày/giờ theo ngôn ngữ ứng dụng (hiện Date Picker hiện tiếng Anh "Select date" do locale hệ thống): cần chốt chính sách ngôn ngữ chung (Q-9).

---

## 10. Câu hỏi mở / điểm cần chủ dự án quyết

| # | Câu hỏi | Mặc định đề xuất |
|---|---|---|
| Q-1 | Chi dùng tông chàm (không đỏ) để phân biệt với Thu mà vẫn giữ C-7; số tiền Chi vẫn trung tính. Đồng ý? Hay muốn số tiền Chi cũng chàm? | Chàm cho biểu tượng/nút/thanh; số tiền Chi trung tính (giữ C-7) |
| Q-2 | Chuyển lối tắt "Báo cáo" và "Danh mục" thành hai nút biểu tượng ở hero (tiết kiệm ~60dp)? Nếu không muốn chỉ-biểu-tượng: giữ hàng chữ cũ nhưng nhỏ gọn | Biểu tượng ở hero, có `contentDescription` và gợi ý nhấn giữ |
| Q-3 | Hàng Thu ở bộ lọc "Tất cả" thêm tiền tố "Thu khác ·" ở dòng 2 để luôn có nhãn chữ (Chi là mặc định, không tiền tố)? | Có (chỉ ở "Tất cả") |
| Q-4 | Có thêm chip cộng nhanh `+50.000/+100.000/+500.000` ở ô số tiền? (Tùy chọn; không đổi luồng; có "Xóa") | Có |
| Q-5 | Chip "Hôm qua" dùng **giờ-phút hiện tại** của hôm qua (không hỏi giờ)? | Có |
| Q-6 | "Hủy phiếu" chuyển từ thanh đáy cố định sang "Khu vực nguy hiểm" trong nội dung cuộn (an toàn hơn, ít chạm nhầm; cần cuộn tới). Giữ thanh đáy nếu muốn? | Chuyển vào "Khu vực nguy hiểm" (QA `UI-M9-xx` cho S3 cần sửa vị trí nút) |
| Q-7 | Rút gọn hai dòng chú thích dưới thẻ S6 thành "Về cách tính" (mở rộng được)? | Có (nếu không, giữ đủ hai dòng) |
| Q-8 | Danh sách phiếu nhóm theo ngày trong một thẻ chung có chấp nhận (hàng liền nhau, đường kẻ) thay cho mỗi phiếu một thẻ? | Có |
| Q-9 | Date Picker hệ thống hiện tiếng Anh; có chốt chính sách ngôn ngữ (đặt locale vi cho ứng dụng) trong đợt khác không? | Ngoài phạm vi; ghi nhận |
| Q-10 | Phải đo lại tương phản bằng công cụ (các tỉ số trong 2.1 là ước lượng): cho phép Dev chỉnh giá trị hex của token Chi trong ±10% độ sáng để đạt 4,5:1/3:1 mà không hỏi lại? | Có |

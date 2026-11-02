# M6 — Nâng cấp thị giác (Visual Polish): Tra cứu bảo hành và serial

- Phiên bản: 1.1 (UI/UX, 2026-11-02). Đặc tả mô tả, **không có mã Compose**; Dev-frontend cài đặt.
- Phạm vi: chỉ thị giác, bố cục, thứ bậc thông tin. **Không đổi nghiệp vụ, quyền, API, hợp đồng dữ liệu, `contentDescription`, vùng chạm, bốn trạng thái, dark mode.** `m6-design.md` thắng ở phần hành vi; file này thắng ở phần "hình thức" khi hai file lệch nhau (đã đối chiếu `m6-spec.md`, xem mục 9). Giữ cùng ngôn ngữ với `m9-visual-polish.md` (hero teal, `AppSurfaceCard`, `AppIconTile`, `PosSpacing`, huy hiệu kiểu `AppStatusChip`, `ArtEmptyState`/`ArtErrorState`). Không tạo phong cách mới.
- Đầu vào đã đọc: `UIRule.md`, `m9-visual-polish.md`, `m6-spec.md`, `m6-design.md`, mã M6 (nhánh `feature/m6`, commit `0ff3028`), `WarrantyCardRenderer`, `WarrantyShareColors`, `SemanticContent.warrantyTone`, `strings_m6.xml`, `REPORT-M6-RERUN3-20261030.md`, ảnh `screenshots/m6-polish/` (07, 12, 17, 20, 32).
- Quy ước nhãn: **[GIỮ]** giữ; **[SỬA]** sửa thành phần có sẵn; **[MỚI]** tạo mới; **[BỎ]** bỏ khỏi hiển thị (dữ liệu và `contentDescription` vẫn còn).
- Quyết định cuối cho Q-1..Q-8 nằm ở mục 8 (người dùng chưa trả lời nên chốt theo mặc định; Q-3 đã đổi so với bản 1.0 sau khi đối chiếu spec).

---

## 0. Tóm tắt phương hướng

Vấn đề cốt lõi: **trạng thái bảo hành được nói 3 lần trên mỗi thẻ** (ô biểu tượng, huy hiệu, dòng số ngày tô màu), cộng thêm teal (hero, nút Tìm, biểu tượng QR, chip) nên có 3-4 nơi cạnh tranh sự chú ý. Hướng sửa:

1. **Một huy hiệu duy nhất** nói trạng thái; số ngày là chữ thường đậm màu `onSurface`, không tô màu.
2. **Tối đa 2 màu nhấn mỗi màn**: teal thương hiệu (hero và nút hành động chính) và **một tông trạng thái** của máy đang xem. Avatar khách không tô màu theo tên (muted).
3. **Thẻ W1 còn 2 dòng chính, 1 dòng trạng thái, 1 dòng phụ**; ngày mua, SĐT chuyển vào chi tiết.
4. **W2 gom từ 3 thẻ còn 2** (trạng thái; biên lai thiết bị kèm khách), bỏ lặp ngày hết hạn, nhãn không xuống dòng.
5. **Ảnh chia sẻ** đặt trạng thái lên đầu, nhóm ngày vào lưới 2 cột, bỏ lặp chân trang. Không đổi dữ liệu hiển thị.

---

## 1. Audit hiện trạng

Đo trên ảnh 900x2000 (2,5 px = 1 dp; chuẩn 360x800dp).

### 1.1. W1 — Tra cứu bảo hành

| # | Quan sát | Điều khoản |
|---|---|---|
| W1-A1 | **Đầu trang cao ~330dp** trước khi thấy thẻ đầu (hero + tiêu đề + phụ đề + ô tìm + gợi ý 2 dòng + phân đoạn + 2 chip + dòng đếm). Phụ đề hero ("Serial/IMEI, số điện thoại hoặc mã hóa đơn") **lặp** hint trong ô và lặp tiếp ở dòng gợi ý dưới ô ("Khớp chính xác… Ví dụ…") | UIRule 2.1 (không gian thở), 3.1 (nhãn/placeholder đúng một chỗ) |
| W1-A2 | Nút **Tìm** vô hiệu: nền `surface` **vắt ngang mép hero teal**, chữ "Tìm" xám nhạt chìm (ảnh 12, 20), trông như lỗi hiển thị | UIRule 2.3 (tương phản), 3.2 (disabled đọc được) |
| W1-A3 | **Hai kiểu điều khiển cho một chiều lọc**: phân đoạn 3 mục + 2 chip viền riêng có biểu tượng, chữ đậm, to ngang phân đoạn; chip phụ lúc nào cũng thành "hàng thứ hai" nặng mắt | UIRule 2.1 |
| W1-A4 | `leadingIcons` của phân đoạn bị tắt trên mọi điện thoại (`screenWidthDp < 480`): mã chết; còn lại chỉ màu chữ mục chọn (xanh/cam/xám) | Dọn mã, không đổi hiển thị |
| W1-A5 | **Thẻ thiết bị 5-6 dòng**, serial (`bodyLarge` Medium) và ngày (`bodyMedium`) gần cùng cỡ: tên SP, serial, "Mua · Hết hạn", "Còn N ngày", khách (+SĐT), thêm chip loại khớp. Thứ bậc yếu | UIRule 2.2 |
| W1-A6 | **Trạng thái lặp 3 lần**: ô biểu tượng 40dp (xanh), huy hiệu (xanh), dòng "Còn 363 ngày" (xanh). Huy hiệu ngang hàng tên **ép tên xuống 2-3 dòng** ("QA M6 SP / 59135×10", ảnh 12) | UIRule 2.3, 3.1 |
| W1-A7 | Dòng đếm "3 máy" `titleSmall` Bold ngang trọng lượng tên sản phẩm; khoảng cách dọc lẫn (8, 12, 16, 24) | UIRule 2.1 |
| W1-A8 | Tiêu đề nhóm khi tìm theo SĐT: avatar 48dp **tô màu theo tên** + "N máy · Mua gần nhất" **lặp số máy** với dòng đếm "N máy khớp «q»" ngay trên | UIRule 2.3 |
| W1-A9 | Gợi ý tìm hiện **thường trực** ở chế độ duyệt dù người dùng đã quen | UIRule 2.1 |
| W1-A10 | Thẻ sáng có viền + bóng do `AppSurfaceCard`; đúng chuẩn M9, **không đổi** | — |

### 1.2. W2 — Chi tiết thiết bị

| # | Quan sát | Điều khoản |
|---|---|---|
| W2-A1 | Thẻ trạng thái có ô biểu tượng 56dp **và** tiêu đề 22sp **và** dòng số ngày 32sp **và** khối "Hạn bảo hành / Hết ngày …" 22sp: bốn đoạn chữ lớn, ba cái nói cùng chuyện | UIRule 2.2 |
| W2-A2 | **Hạn bảo hành lặp**: "Hết ngày 04/10/2126" ở thẻ trạng thái và ở hàng "Ngày hết hạn" của biên lai (ảnh 17) | UIRule 3.1 |
| W2-A3 | Cột nhãn hẹp (36%) khiến **nhãn xuống 2 dòng** ("Ngày hết / hạn", "Số ngày bảo / hành"); giá trị căn phải lệch, hàng cao không đều | UIRule 2.1 |
| W2-A4 | Hai tiêu đề nhóm **IN HOA** ("THÔNG TIN THIẾT BỊ", "KHÁCH HÀNG"); đường đứt chỉ chia mỗi hàng "Mã hóa đơn" | UIRule 2.2 |
| W2-A5 | Ba thẻ độc lập + chú thích "Trạng thái tính theo ngày hôm nay" lơ lửng cuối màn, mất liên hệ với thẻ trạng thái | UIRule 2.1 |
| W2-A6 | Avatar khách màu cam ("Q5") cạnh thẻ xanh: **màu thứ ba**, cam trùng họ màu cảnh báo (nhầm EXPIRING) | UIRule 2.3 |
| W2-A7 | Số ngày rất lớn (36498) cỡ 32sp chiếm ưu thế dù ít ý nghĩa; **không đổi giá trị** (máy chủ trả), chỉ giảm cỡ | UIRule 2.2 |

### 1.3. W3 — Quét

| # | Quan sát | Điều khoản |
|---|---|---|
| W3-A1 | Ba lớp phủ đen với độ mờ **khác nhau** (Back 0,45; gợi ý 0,55; Nhập tay 0,45); `Color.White`/`Color.Black` **gắn cứng** trong màn | Không hardcode màu |
| W3-A2 | Gợi ý "Đưa mã vạch…" sát đỉnh, **cách khung ~190dp** | UIRule 2.2 |
| W3-A3 | Đường quét teal đậm trên nền camera tối: **gần như không thấy** (ảnh 07) | UIRule 2.3 |
| W3-A4 | Nút "Nhập tay" viền trắng nền đen mờ, vùng chạm đã đạt; chỉ chỉnh hình thức | — |
| W3-A5 | Từ chối quyền / lỗi camera dùng `ArtEmptyState`/`ArtErrorState` đúng chuẩn | **[GIỮ]** |

### 1.4. Ảnh chia sẻ (`WarrantyCardRenderer`)

| # | Quan sát | Điều khoản |
|---|---|---|
| S-A1 | **Trạng thái nằm cuối ảnh**, sau 3 đường kẻ và 10 khối (ảnh 32) | UIRule 2.2 |
| S-A2 | 10 khối nhãn-trên-giá-trị, **mọi giá trị cùng 32px đậm**; ảnh dài ~1000px | UIRule 2.2 |
| S-A3 | Chân ảnh **hai dòng mờ lặp ý**: "Tình trạng tại ngày …: Còn 28 ngày" và "Thông tin tại thời điểm chia sẻ." | UIRule 3.1 |
| S-A4 | `Color.DKGRAY`, `Color.LTGRAY`, `Color.BLACK`, `Color.WHITE` gắn cứng; font hệ thống thay vì Inter | Không hardcode màu |
| S-A5 | Tên cửa hàng 30px thường, đồng cấp nhãn | UIRule 2.2 |

### 1.5. Cái cần **giữ nguyên** (đã đạt, xem `REPORT-M6-RERUN3`)

`contentDescription` của thẻ (`cardDescription`, `cardSpeechParts`), Back/Xóa/Quét/Tìm/Torch 48dp, thẻ là vùng chạm cả khối, `liveRegion` ở dòng đếm và cảnh báo, ô tìm (chọn toàn bộ khi chạm, Enter cứng, lọc ký tự), bộ đếm 100 ký tự, kéo để làm mới, `testTag` (`m6_skeleton`, `m6_skeleton_more`, `m6_detail_skeleton`), tương phản của `warrantyTone` (test `WarrantyTokensContrastTest`), ảnh chia sẻ luôn nền sáng, không SĐT, không giá, **nút Tìm không bị khóa khi đang tải (AC-M6-64)**.

---

## 2. Ngôn ngữ thị giác chung của M6 sau polish

### 2.1. Màu nhấn: tối đa 2 mỗi màn

| Vai | Màu | Dùng ở |
|---|---|---|
| Thương hiệu / hành động | teal (`primary`, hero) | Hero, nút Tìm, nút Chia sẻ ảnh, biểu tượng quét. **Không** tô thêm chip/avatar/tile bằng teal |
| Trạng thái của máy | **một** tông `warrantyTone(kind)` | Huy hiệu (W1), thẻ trạng thái (W2), pill ảnh chia sẻ, màu chữ mục chọn của phân đoạn (AC-M6-57) |
| Lỗi | `error` | Chỉ lỗi nhập, khối lỗi |
| Còn lại | `onSurface`, `onSurfaceVariant`, `outlineVariant` | Mọi chữ khác |

Quy tắc "luôn kèm nhãn chữ": **giữ** (huy hiệu có chữ + biểu tượng riêng; RETURNED nền xanh dương có viền, NO_WARRANTY chỉ viền; không đổi `warrantyTone`).

### 2.2. Thang chữ (token `MaterialTheme.typography`, không `fontSize` rời)

| Vai | Style | Dùng ở |
|---|---|---|
| Tên chính | `titleMedium` SemiBold | Tên sản phẩm (thẻ W1, biên lai W2) |
| Định danh | `bodyLarge` SemiBold (thẻ W1) / `titleLarge` Bold (W2), số cùng bề rộng | Serial, mã hóa đơn |
| Phụ | `bodyMedium` `onSurfaceVariant` | Hạn, khách, ghi chú |
| Nhãn nhóm | `labelLarge` `onSurfaceVariant` (**không in hoa**) | Tiêu đề nhóm, nhãn hàng |
| Số nổi bật W2 | `headlineMedium` Bold | "Còn N ngày" (giảm từ `headlineLarge`) |

Mọi cỡ ≥ 12sp; tiêu đề màn ≥ 20sp; không `labelSmall`.

### 2.3. Khoảng cách theo `PosSpacing` (xs 4, s 8, m 12, l 16, xl 24)

- Lề ngang màn `l` (16). Đệm thẻ `l`. Giữa các thẻ `m`. Trong thẻ giữa các dòng `xs`; giữa các nhóm trong thẻ `m`.
- W1: `contentPadding` top `s`, bottom `xl`; `spacedBy(m)`; sticky header `vertical = s`. Bỏ giá trị lẻ 6, 10, 14, 18, 20 nếu còn ở M6 (đệm biên lai W2 20dp -> `l`).
- Bo góc: thẻ `PosRadius.card` (20), ô nhập `PosRadius.field` (16), tile `PosRadius.tile` (12); ô tìm 18dp -> `PosRadius.field`.

### 2.4. Huy hiệu trạng thái đơn nhất

`WarrantyStatusBadge` **[SỬA]**:
- Giữ nhãn + biểu tượng 16dp + tông. Bỏ `widthIn(max = 150.dp)` ở chỗ dùng mới (huy hiệu nằm hàng riêng); giữ `maxLines = 2` khi font lớn.
- Thêm `size: Compact|Large = Compact` (Large: `titleMedium`, biểu tượng 20dp, đệm 14/8; dùng ở thẻ trạng thái W2 thay cho ô biểu tượng + tiêu đề rời).
- Vẫn `clearAndSetSemantics {}` (màn cha đọc nhãn).

---

## 3. Đề xuất theo màn

### 3.1. W1 — Danh sách và tìm kiếm

#### 3.1.1. Bố cục (trên xuống dưới)

```
+--------------------------------------------------+
| [<]        Tra cứu bảo hành                      |  hero teal, KHÔNG phụ đề
|  +-------------------------------------------+   |
|  | Serial, SĐT hoặc mã hóa đơn  X [QR] [Tìm] |   |  ô tìm đè mép hero (phương án A)
|  +-------------------------------------------+   |
| (biểu ngữ cần mạng / thông báo gọi nhanh)        |
|  [ Còn bảo hành | Sắp hết hạn | Hết bảo hành ]   |  phân đoạn 48dp
|  ( Đã trả hàng ) ( Không có hạn bảo hành )       |  chip phụ, nhẹ
|  3 máy                                           |  labelLarge, onSurfaceVariant
|  +--------------------------------------------+  |
|  | QA M6 SP 59135x10                          |  |  titleMedium
|  | Serial SN-D36500                           |  |  bodyLarge SemiBold
|  | [v Còn bảo hành]   Còn 36498 ngày          |  |  huy hiệu + bodyMedium SemiBold
|  | Hạn 04/10/2126 · KH QA 59135x16            |  |  bodyMedium, phụ
|  +--------------------------------------------+  |
+--------------------------------------------------+
```

#### 3.1.2. Hero và ô tìm [SỬA `WarrantySearchHeader`]

1. **Bỏ phụ đề hero** (không truyền `subtitle`; khóa `m6_subtitle` giữ trong `strings_m6.xml`). Giảm `bottomPadding` hero 44dp -> 36dp để ô tìm vẫn đè mép như M9. Tiết kiệm ~30dp. Spec không có AC nào đòi phụ đề (chỉ `m6-design.md` 3.1.2 nhắc `m6_subtitle`, phần "hình thức" nên file này thắng).
2. **Gợi ý tìm** (`m6_search_tip`) chỉ hiện khi **ô đang có tiêu điểm và rỗng** (`labelMedium` dưới ô); không thường trực. Khi ô lỗi, lỗi thay gợi ý. Tiết kiệm ~44dp ở chế độ duyệt. Giữ điều kiện ẩn theo font/màn.
3. **Nút Tìm** (sửa W1-A2), phương án **A**:
   - Nút Tìm **nằm trọn trong ô tìm**: ô gồm [ô văn bản][X][QR][Tìm]; Tìm là nút điền teal cao 40dp hiển thị, vùng chạm 48dp, ngoài cùng bên phải; **bỏ biểu tượng kính phóng đại** đầu ô.
   - Vô hiệu khi ô rỗng (AC-M6-58): nền `surfaceContainerHigh`, chữ `onSurfaceVariant` (≥ 4,5:1), nằm trên nền `surface` của ô nên không còn vắt mép hero.
   - **Đang tìm: hiện spinner 18dp thay chữ nhưng nút vẫn bấm được** (AC-M6-64 và UI-M6-20: Tìm không bị mờ/khóa khi đang tải; mỗi lần bấm hủy hoặc bỏ qua yêu cầu trước). Chỉ trạng thái vô hiệu theo ô rỗng như hành vi `canSearch` hiện có.
   - Giữ `contentDescription` ("Tìm kiếm", "Xóa từ khóa", quét).
   - Phương án **B** (nếu ô quá chật ở 360dp, hint bị cắt quá nhiều): giữ nút Tìm ngoài ô nhưng hạ cả ô và nút xuống để **nằm trọn trên nền trắng**, vô hiệu = `surfaceContainerHigh`/`onSurfaceVariant`.
   - Font ≥ 130%: giữ bố cục xếp chồng (nút Tìm rộng đầy hàng dưới ô) như hiện tại.
4. Ô tìm: bo `PosRadius.field`, viền 1dp `outlineVariant` (lỗi 2dp `error`), bóng `PosElevation.raised`; placeholder `bodyLarge` (đang `bodyMedium`) đồng cấp chữ nhập.

#### 3.1.3. Bộ lọc [SỬA `WarrantyBrowseControls`]

- `AppSegmentedControl` **[GIỮ]** (3 mục, chỉ báo trượt, `selectedContentColors` xanh/cam/xám theo AC-M6-57). **Dọn** nhánh `leadingIcons` chết (truyền null; bỏ biến `large/narrow` thừa; hành vi không đổi).
- Hai chip phụ **[SỬA]** thành chip **nhẹ**: viền 1dp `outlineVariant`, nền trong suốt, chữ `labelLarge` thường (không đậm), cao hiển thị 32dp, vùng chạm 48dp (`minimumInteractiveComponentSize`), **bỏ biểu tượng khi chưa chọn**; khi chọn: nền `secondaryContainer`, dấu tick, chữ `onSecondaryContainer`. Cách nhau `s`, cách phân đoạn `s`.
- Khi chọn chip phụ, phân đoạn không có mục chọn (như hiện tại).
- Dòng đếm `labelLarge` `onSurfaceVariant` (đang `titleSmall` Bold), vẫn `liveRegion = Polite`. Dòng mix "n còn bảo hành · n hết bảo hành" giữ `bodyMedium` phụ (AC-M6-76 không đổi).

#### 3.1.4. Thẻ thiết bị [SỬA `WarrantyDeviceCard`]

Thứ bậc: **chính** = tên + serial; **trạng thái** = huy hiệu duy nhất + số ngày; **phụ** = hạn + khách; **ẩn vào chi tiết** = ngày mua, SĐT, loại khớp (khi chỉ có một loại).

| Dòng | Nội dung | Style | Ghi chú |
|---|---|---|---|
| 1 | Tên sản phẩm | `titleMedium` SemiBold, tối đa 2 dòng (3 khi font ≥ 1,3) | **Toàn chiều rộng thẻ** (bỏ ô biểu tượng 40dp, đưa huy hiệu ra khỏi hàng tên) |
| 2 | `Serial {serial}` (`m6_card_serial`) | `bodyLarge` SemiBold, ngắt ký tự bất kỳ, tối đa 3 dòng | Điểm quét mắt thứ hai; không cắt "…" (m6-design font 130/200%) |
| 3 | [Huy hiệu Compact] + số ngày (`daysLabel`) | Số ngày `bodyMedium` SemiBold `onSurface` | `FlowRow`, `spacedBy(s)`; xuống dòng khi font lớn. Chữ huy hiệu trùng nhãn trạng thái (AC-M6-57) |
| 4 | `Hạn {ngày}` · tên khách | `bodyMedium` `onSurfaceVariant`, tối đa 2 dòng | RETURNED: "Hạn ban đầu {ngày}"; NO_WARRANTY: bỏ phần hạn, chỉ khách |

- **[BỎ] ô biểu tượng trạng thái 40dp** (biểu tượng đã nằm trong huy hiệu). Bù lại tên rộng hơn ~52dp.
- **[BỎ] dòng "Mua {ngày}"** và **[BỎ] SĐT** ở thẻ (vẫn có ở W2 và trong `contentDescription`). Dòng khách chỉ còn tên ("Khách lẻ" / tên / tên + nhãn "Đã xóa"). Khi tìm theo SĐT, tiêu đề nhóm đã nêu SĐT (`showCustomer = false` như cũ). Spec không có AC liệt kê trường của thẻ W1 ngoài chip trạng thái.
- **Số ngày không tô màu** (hiện tô `tone.content`); chỉ huy hiệu mang màu.
- `MatchChip` **[GIỮ]** chỉ khi kết quả nhiều loại (UC-M6-01 A5), chuyển lên **cuối hàng 3** (không thêm dòng riêng).
- `DeletedLabel` ("Đã xóa", chữ + viền `outline`, không đỏ) **[GIỮ]**.
- `contentDescription`, `role = Button`, `onClick(label)`, vùng chạm cả thẻ: **[GIỮ NGUYÊN]**.
- Chiều cao tối thiểu 88dp -> **72dp**; đệm `l`; khoảng giữa dòng `xs`.
- `WarrantySkeletonCards` **[SỬA]** đúng khuôn mới: bỏ khối tile; 4 thanh (60%, 45%, huy hiệu 100x28 + thanh 70dp, 55%) trong `AppSurfaceCard`; giữ `testTag`.

#### 3.1.5. Tiêu đề nhóm khi tìm [SỬA `WarrantyGroupHeader`]

- Avatar **muted**, 48 -> 40dp (nhóm khách).
- Dòng phụ bỏ "N máy ·" (số máy đã ở dòng đếm), còn "Mua gần nhất {ngày}" (`m6_group_last_purchase`).
- Nhóm hóa đơn: `titleSmall` Bold -> `labelLarge` `onSurfaceVariant` Bold.

#### 3.1.6. Bốn trạng thái W1

| Trạng thái | Hiển thị |
|---|---|
| Đang tải | Khung xương đúng khuôn thẻ mới (5 thẻ); phân đoạn/chip hiện nhưng khóa (như cũ) |
| Rỗng | `ArtEmptyState` **[GIỮ]**; chữ theo từng tab giữ nguyên (AC-M6-61); tìm không thấy: "Quét lại" (chính) + "Xóa tìm kiếm" (phụ); không quyền: như cũ |
| Lỗi | `ArtErrorState` **[GIỮ]** (Thử lại); lỗi nhập dưới ô tìm, con trỏ về ô; gọi nhanh: dòng chữ `error` kèm biểu tượng `Error` 16dp |
| Thành công | Danh sách + dòng đếm (liveRegion); `PullToRefreshBox` **[GIỮ]** |
| Chỉ đọc / mất mạng | Biểu ngữ "Cần có mạng" **[GIỮ]**; thẻ cũ mờ 0,6 (`showStale`) **[GIỮ]** |

### 3.2. W2 — Chi tiết thiết bị

#### 3.2.1. Bố cục

```
+--------------------------------------------------+
| [<]        Chi tiết bảo hành                     |  hero (không đổi)
| (dữ liệu lúc ... có thể đã cũ) (nếu stale)       |
|  +--------------------------------------------+  |
|  | [v  Còn bảo hành ]   (huy hiệu Large)      |  |  thẻ trạng thái (tông trạng thái)
|  | Còn 36498 ngày        (headlineMedium Bold) |  |
|  | Hạn ban đầu ... (chỉ RETURNED) / ghi chú    |  |
|  | Trạng thái tính theo ngày hôm nay (VN)      |  |  labelMedium, trong thẻ
|  +--------------------------------------------+  |
|  +--------------------------------------------+  |
|  | QA M6 SP 59135x10                (titleMedium)|  |  biên lai
|  | Thuộc combo: ... (nếu có)                   |  |
|  | Serial/IMEI                                 |  |
|  | SN-D36500                (titleLarge Bold)  |  |
|  | Ngày mua              28/10/2026            |  |
|  | Ngày hết hạn          Hết ngày 04/10/2126   |  |
|  | Số ngày bảo hành      36500 ngày            |  |
|  | - - - - - - - - - - - - - - - - - - - - - - |  |  đường đứt
|  | Mã hóa đơn            HD-20261028-0005      |  |
|  | Khách hàng                                  |  |
|  | [KH] KH QA 59135x16  (avatar muted)         |  |
|  |      0912 135 001                           |  |
|  +--------------------------------------------+  |
+--------------------------------------------------+
| [ < Chia sẻ ảnh ]                                |  AppBottomActionBar
+--------------------------------------------------+
```

#### 3.2.2. Thẻ trạng thái [SỬA `WarrantyStatusCard`]

- Thay (ô biểu tượng 56dp + tiêu đề `titleLarge`) bằng **một** `WarrantyStatusBadge(size = Large)`. Giữ `heading()` trên nhãn và `contentDescription = "Trạng thái: …. {headline}"` nguyên văn như cũ.
- Số ngày `headlineLarge` -> `headlineMedium` Bold màu `tone.content` (**chỗ duy nhất** số ngày tô màu, vì thẻ là khối trạng thái). Hiển thị theo quy tắc cũ (không cho RETURNED/NO_WARRANTY).
- **Khối hạn trong thẻ [BỎ] cho ACTIVE/EXPIRING/EXPIRED/NO_WARRANTY** (ngày hết hạn vẫn hiện ở hàng "Ngày hết hạn" của biên lai; sửa W2-A2). **Giữ một dòng `bodyLarge` cho RETURNED** ("Hạn bảo hành ban đầu: hết ngày …", `m6_detail_returned_original`), vì cụm này không có ở biên lai và đúng UI-M6-31 ("hạn ban đầu mờ").
- Ghi chú (`m6_detail_expiring_note`, `m6_detail_returned_note`) giữ `bodyLarge`.
- **Chuyển** `m6_detail_today_note` vào trong thẻ trạng thái, cuối thẻ, `labelMedium` `onSurfaceVariant`; bỏ đoạn chữ lơ lửng cuối màn. Cùng nội dung.
- Thẻ `raised = true`, nền `tone.container` **[GIỮ]**.

#### 3.2.3. Biên lai và khách [SỬA `WarrantyDeviceReceipt`, `WarrantyCustomerCard`] gộp một thẻ

- Gộp thành **một** `ReceiptCard`; thẻ khách riêng **[BỎ]** (nội dung chuyển xuống cuối biên lai).
- Bỏ tiêu đề IN HOA: nhóm thiết bị không cần tiêu đề (tên sản phẩm làm tiêu đề, giữ `heading()`); nhóm khách có nhãn `labelLarge` thường "Khách hàng" (`m6_detail_section_customer`) trên hàng avatar; bỏ `uppercase(...)`.
- Thứ tự: tên sản phẩm (`titleMedium` SemiBold, ≤ 3 dòng) -> ghi chú combo (nếu có) -> **Serial/IMEI nổi bật** (nhãn `labelLarge` phụ, giá trị `titleLarge` Bold, ngắt ký tự bất kỳ) -> hàng "Ngày mua", **"Ngày hết hạn"** (**[GIỮ]**: spec mục 8.4 và `m6-design` 3.2.3 hàng 4; NO_WARRANTY hiện "Không có"), "Số ngày bảo hành" -> đường đứt -> "Mã hóa đơn" (chữ, không bấm, AC-M6-71) -> khách.
- **`WarrantyFieldRow` [MỚI, cục bộ M6]** (không sửa `DetailRow` dùng chung): nhãn `labelLarge` `onSurfaceVariant`, `maxLines = 1`, cột nhãn rộng theo nhãn dài nhất (tối đa 50%), **không** giới hạn 120dp/`weight(0.36)`; giá trị `bodyLarge` căn phải, xuống dòng được. Font ≥ 1,3: xếp dọc như hiện tại. Giãn hàng `m`.
- Khách: `AppAvatar(muted = true)` 40dp; tên `titleMedium`; SĐT `bodyLarge` đầy đủ (M6-D5, giữ nguyên quy tắc: khách lẻ có `m6_detail_walkin_note`; khách đã xóa: tên + `DeletedLabel`, không SĐT; khách còn mà `phone = null`: "Chưa có SĐT").
- Đệm biên lai 20dp -> `l`.

#### 3.2.4. Thanh Chia sẻ [GIỮ]

`AppBottomActionBar` + nút điền teal 56dp; đang tạo: spinner + "Đang tạo ảnh…", vô hiệu; không đổi.

#### 3.2.5. Bốn trạng thái W2

| Trạng thái | Hiển thị |
|---|---|
| Đang tải | `WarrantyDetailSkeleton` **[SỬA]** đúng khuôn mới: thẻ trạng thái (huy hiệu 150x32, thanh 110x28, thanh 140x16) + **một** thẻ biên lai (tên 70%, serial 55% cao 28, 3 hàng nhãn/giá trị, đường, hàng mã, hàng khách avatar 40) |
| Rỗng (không tìm thấy) | `ArtEmptyState` + "Về danh sách" **[GIỮ]** |
| Lỗi | `ArtErrorState` + Thử lại; làm mới lỗi: snackbar có "Thử lại" **[GIỮ]** |
| Thành công | Nội dung trên; chia sẻ xong: sheet hệ thống |
| Không quyền / mất mạng / stale | Như cũ (biểu ngữ, "Dữ liệu lúc …", `LinearProgressIndicator` khi làm mới) |

### 3.3. W3 — Quét (chỉnh nhẹ, camera là trung tâm)

- **Một bộ lớp phủ:** token mới `ScanOverlayScrim` (đen alpha 0,55) và `ScanOverlayContent` (trắng) trong `Color.kt`; hàm đọc `scanOverlayColors()` trong `SemanticContent.kt`. Back, Torch (tắt), gợi ý, Nhập tay **cùng scrim 0,55**; bỏ `Color.White`/`Color.Black` gắn cứng trong `WarrantyScanScreen`. Torch bật: nền `primary` **[GIỮ]**.
- **Gợi ý đặt ngay dưới khung quét**: đặt cố định ở ~60% chiều cao màn (không đụng `ScanOverlay` dùng chung), căn giữa, `bodyLarge` chữ trắng trên scrim, tối đa 2 dòng; bỏ top = 72dp.
- **Đường quét** (trong `ScanOverlay`): nếu đổi được bằng tham số mặc định thì dùng trắng alpha 0,8, 2dp, đổi `SuccessContentDark` khi bắt được mã; nếu `ScanOverlay` dùng chung nơi khác thì để Dev báo, không sửa hành vi nhận mã.
- **Nhập tay:** viền trắng 1,5dp + scrim 0,55, cao 52dp, rộng tối thiểu 200dp, cách đáy `l` + inset; thêm biểu tượng `Keyboard` 20dp đầu nút (trang trí).
- Back/Torch giữ 48dp, cách mép `s`.
- Trạng thái: **chờ cấp quyền** (spinner + "Đang mở camera…") **[GIỮ]**; **từ chối / từ chối vĩnh viễn**: `ArtEmptyState` **[GIỮ]** (AC-M6-60: Back đóng hộp không tính từ chối vĩnh viễn); **lỗi camera**: `ArtErrorState` + "Nhập tay" **[GIỮ]**; **thành công**: góc khung xanh + haptic **[GIỮ]**, về W1 với mã đã điền.

### 3.4. Ảnh chia sẻ [SỬA `WarrantyCardRenderer`, `WarrantyShareColors`]

Giữ: nền sáng, khổ dọc 720px, **không SĐT, không giá, không tồn, không thanh toán, không "hóa đơn điện tử"**, tên khách, tên cửa hàng nếu có, trạng thái và số ngày **lấy từ máy chủ**, dòng "tại ngày"/"lúc xem" (AC-M6-75). **Cùng một tập thông tin** (AC-M6-67), chỉ sắp lại.

```
+------------------------------------------------+
|              Tên cửa hàng           (28 muted) |
|          THÔNG TIN BẢO HÀNH      (36 bold)     |
|                                                |
|            ( Sắp hết hạn )   <- pill trạng thái|  fill = container sáng, chữ 36 bold tông
|   Tình trạng tại ngày 30/10/2026: Còn 28 ngày  |  (muted 24) [nguyên chuỗi có sẵn]
| ---------------------------------------------- |
| Sản phẩm                                       |
| QA M6 SP 59135x6                  (32 bold)    |
| Thuộc combo ... (nếu có)          (muted)      |
| Serial/IMEI                                    |
| SN-D30                            (40 bold)    |
| ---------------------------------------------- |
| Ngày mua            | Ngày hết hạn             |
| 28/10/2026 (28 bold)| Hết ngày 27/11/2026      |
| Số ngày bảo hành    | Mã hóa đơn               |
| 30 ngày             | HD-20261028-0003         |
| ---------------------------------------------- |
| Khách hàng                                     |
| KH QA 59135x16                    (32 bold)    |
|     Thông tin tại thời điểm chia sẻ.  (24 muted)|
+------------------------------------------------+
```

1. **Trạng thái lên đầu** (sau tên cửa hàng + tiêu đề), dạng **pill** bo tròn tô `container` sáng của tông, chữ nhãn 36px đậm màu `content` (từ `WarrantyShareColors`). Ngay dưới là dòng as-of **nguyên chuỗi có sẵn** (`m6_share_status_as_of` / `m6_share_status_viewed`, đã chứa số ngày). Không thêm chuỗi mới.
2. **Hai bậc chữ giá trị:** Serial 40px đậm; tên sản phẩm, khách 32px đậm; ngày, hóa đơn, số ngày 28px đậm; nhãn 22-24px.
3. **Lưới 2 cột** cho 4 trường ngắn (Ngày mua, Ngày hết hạn, Số ngày bảo hành, Mã hóa đơn): nhãn trên giá trị, cột bằng nhau, cách 32px; giá trị dài xuống dòng ngắt ký tự. Ngày hết hạn rỗng: `m6_status_no_warranty` (như cũ). Ảnh ~1000px -> ~760px.
4. **Chỉ 2 đường kẻ** (sau pill; sau lưới) thay vì 3.
5. **Chân ảnh một dòng:** chỉ `m6_share_footer`, căn giữa.
6. **Màu và font:** `WarrantyShareColors` **[SỬA]** thêm `activeContainer`, `expiringContainer`, `returnedContainer`, `neutralContainer`, `muted`, `rule` (ARGB từ token bản **sáng**; `warrantyShareColors()` đọc trong `ui/feature/warranty/`; `core/share` vẫn không import `ui`). Bỏ `Color.DKGRAY/LTGRAY` gắn cứng. Font Inter (`res/font/inter_*.ttf` có sẵn, nạp bằng `ResourcesCompat.getFont`, dự phòng `Typeface.DEFAULT`).
7. Tương phản chữ trên pill ≥ 4,5:1 (thêm kiểm thử cho các cặp share cạnh `WarrantyTokensContrastTest`).
8. Giữ kiểm thử "không có SĐT/giá"; kiểm ảnh bằng chụp thủ công (tên và serial dài, combo, khách lẻ, từng 5 trạng thái, `viewedOnly`).

---

## 4. Danh sách thay đổi theo composable và thứ tự ưu tiên

P1 = làm trước; P2 = tiếp theo; P3 = tùy chọn.

| Ưu tiên | Tệp / composable | Thay đổi | Rủi ro |
|---|---|---|---|
| P1 | `WarrantyDeviceCard` + `TitleRow` | Bố cục 4 dòng; bỏ ô biểu tượng, SĐT, "Mua"; số ngày không tô màu; huy hiệu hàng 3; `MatchChip` vào hàng 3. Giữ `cardDescription` | Test UI tìm chữ SĐT/"Mua" trên thẻ cần cập nhật |
| P1 | `WarrantyStatusBadge` | Thêm `size`, bỏ trần 150dp ở chỗ dùng mới | Thấp |
| P1 | `WarrantySearchHeader` | Bỏ phụ đề; gợi ý chỉ khi focus+rỗng; nút Tìm vào ô (A) hoặc nền trắng (B); Tìm không khóa khi đang tải; token bo/bóng | Vùng chạm, `contentDescription`, AC-M6-64 |
| P1 | `WarrantyStatusCard` | Huy hiệu Large; số ngày `headlineMedium`; bỏ khối hạn (trừ RETURNED); chú thích hôm nay vào thẻ | QA UI-M6-30 nhắc "ngày hết hạn" ở thẻ trạng thái, cập nhật |
| P1 | `WarrantyDeviceReceipt` + `WarrantyCustomerCard` | Gộp một thẻ; bỏ chữ in hoa; Serial nổi bật; `WarrantyFieldRow`; **giữ** hàng "Ngày hết hạn" | Thấp |
| P1 | `WarrantyDetailScreen` (`DetailBody`) | Bỏ `Text(m6_detail_today_note)` cuối màn; `spacedBy(m)` | Thấp |
| P2 | `WarrantyBrowseControls` | Chip phụ nhẹ (32/48dp, không biểu tượng khi chưa chọn); dọn `leadingIcons`; dòng đếm `labelLarge` | Thấp |
| P2 | `WarrantyCountLine`, `WarrantyGroupHeader` | Kiểu chữ nhẹ hơn; avatar muted 40dp; bỏ "N máy ·" | Thấp |
| P2 | `WarrantyListBody` | `spacedBy(PosSpacing.m)`, `contentPadding` theo token; sticky header `s` | Thấp |
| P2 | `WarrantySkeletonCards`, `WarrantyDetailSkeleton` | Khung xương đúng khuôn mới, giữ `testTag` | Thấp |
| P2 | `WarrantyCardRenderer`, `WarrantyShareColors`, `WarrantyShareOptions` | Bố cục ảnh mục 3.4, màu từ token, Inter | Trung bình: đo chiều cao, dòng dài, font nạp lỗi |
| P3 | `WarrantyScanScreen` | Token scrim, gợi ý ~60% chiều cao, Nhập tay 52dp + biểu tượng | `ScanOverlay` dùng chung: chỉ thêm tham số mặc định |
| P3 | `Color.kt`, `SemanticContent.kt` | `ScanOverlayScrim`, `ScanOverlayContent`, `scanOverlayColors()` | Thấp |
| P3 | `res/values/strings_m6.xml` | Chuỗi mới ở mục 5 | Thấp |

Không sửa: `AppSurfaceCard`, `AppSectionCard`, `ReceiptCard`, `DetailRow` dùng chung, `AppSegmentedControl`, `warrantyTone`, ViewModel, repository, DTO, API.

## 5. Chuỗi mới / thay đổi (`strings_m6.xml`)

| Khóa | Giá trị đề xuất | Dùng ở |
|---|---|---|
| `m6_card_expiry_short` | `Hạn %1$s` | Thẻ W1 dòng 4 (có hạn) |
| `m6_card_expiry_returned_short` | `Hạn ban đầu %1$s` | Thẻ W1, RETURNED |
| `m6_card_expiry_customer` | `%1$s · %2$s` | Thẻ W1 dòng 4 (hạn · tên khách); dùng lại `m6_card_customer` nếu định dạng giống |
| `m6_scan_manual_cd` | `Nhập tay mã serial` | `contentDescription` nút Nhập tay (tùy chọn nếu thêm biểu tượng) |

Khóa **không còn hiển thị** nhưng **giữ trong file**: `m6_subtitle`, `m6_card_dates`, `m6_card_dates_returned`, `m6_card_bought`, `m6_detail_expiry_label`, `m6_detail_expiry_value` vẫn dùng ở biên lai, `m6_detail_section_device`, `m6_group_count`. Rà `grep` trước khi xóa; lint cảnh báo thì `tools:ignore="UnusedResources"`.
`contentDescription` hiện có (`m6_cd_*`, `m6_search_btn_cd`, `m6_search_clear_cd`, `m6_scan_cd`, `m6_detail_status_cd`) **không đổi**.

---

## 6. Checklist đối chiếu UIRule (cho code-reviewer / QA)

| # | Điều khoản UIRule | Kiểm tra cụ thể ở M6 | Cách kiểm |
|---|---|---|---|
| C-1 | 2.1 Safe area | W1/W2/W3 không chồng lên status bar/thanh điều hướng; nút đáy W2 và Nhập tay W3 trên inset | Ảnh chụp, thiết bị notch/3 nút |
| C-2 | 2.1 Vùng chạm ≥ 48dp | Back, Xóa, Quét, Tìm, Torch, chip phụ (32 hiển thị / 48 chạm), thẻ W1, Chia sẻ 56, Nhập tay 52 | Layout Inspector |
| C-3 | 2.1 Lề ≥ 16dp | Lề ngang W1/W2 = 16dp; không giá trị lẻ ngoài `PosSpacing` | Soát mã (`.dp` rời 6/10/14/18/20) |
| C-4 | 2.2 Chữ: tiêu đề ≥ 20sp, nội dung 15-17sp, phụ ≥ 12sp | Không `labelSmall`; không < 12sp; font 130%/200% không cắt serial, mã hóa đơn | Ảnh font 130%, 200% |
| C-5 | 2.2 Thứ bậc | W1 thẻ: tên > serial > hạn/khách; W2: trạng thái > serial > hàng phụ; ảnh chia sẻ: trạng thái trên đầu | Soát ảnh |
| C-6 | 2.3 Đỏ chỉ lỗi/xóa | Không đỏ ở huy hiệu, chip, nút; "Đã xóa" không đỏ | Soát `error` |
| C-7 | 2.3 Xanh lá/vàng/xanh dương | ACTIVE xanh lá, EXPIRING vàng-cam, RETURNED xanh dương, nút chính teal; **không dùng vàng/cam cho avatar** | Ảnh sáng/tối |
| C-8 | 2.3 Không chỉ dựa vào màu | Mỗi trạng thái có nhãn chữ + biểu tượng riêng; pill ảnh chia sẻ có chữ | Ảnh thang xám |
| C-9 | 2.3 Tương phản ≥ 4,5:1 chữ / 3:1 biểu tượng | `WarrantyTokensContrastTest` xanh; thêm cặp cho Tìm vô hiệu, scrim W3, pill ảnh chia sẻ; không thấp hơn REPORT-M6-RERUN3 | Test + công cụ đo |
| C-10 | **Tối đa 2 màu nhấn mỗi màn** | W1: huy hiệu chỉ trên thẻ; tab chọn dùng tông trạng thái; avatar muted | Ảnh W1, W2 |
| C-11 | **Một huy hiệu mỗi trạng thái** | Thẻ W1 không còn ô biểu tượng trạng thái; số ngày không tô màu (trừ thẻ trạng thái W2) | Ảnh W1 |
| C-12 | 3.1 Nhãn/placeholder | Hint ô tìm có; gợi ý dài chỉ khi focus+rỗng; không phụ đề lặp hint | Ảnh W1 |
| C-13 | 3.1 Focus/chọn toàn bộ/con trỏ về ô lỗi | Ô tìm: chạm chọn toàn bộ; Enter cứng; con trỏ về ô lỗi | QA UI-M6 cũ |
| C-14 | 3.2 Disabled rõ; nút chốt không bấm đôi | Tìm mờ khi rỗng (đọc được); Chia sẻ đang tạo: spinner, không bấm lại. **Riêng Tìm: đang tải vẫn bấm được (AC-M6-64)**, chỉ kết quả mới nhất được áp dụng | Ảnh, thao tác chạm đôi |
| C-15 | 3.3 Phản hồi hành động | Tìm (spinner) và Chia sẻ có trạng thái đang xử lý | QA |
| C-16 | 4.1 Trường số/chữ/ngày | Ô tìm ≤ 100 ký tự, lọc ký tự điều khiển/bidi, viết hoa (không đổi); không có trường ngày ở M6 | QA UI-M6 cũ |
| C-17 | Không ghi nợ, không "đồng bộ số dư" | Không xuất hiện ở M6 | Soát chuỗi |
| C-18 | M6-D5 dữ liệu không hiển thị | Không giá vốn/giá bán/tồn/thanh toán/SKU; **ảnh chia sẻ không SĐT** | Ảnh chia sẻ, test hiện có |
| C-19 | 5.3 Bốn trạng thái | Mỗi màn có tải (khung xương đúng khuôn), rỗng (CTA), lỗi (Thử lại), thành công | Bảng 3.1.6, 3.2.5, 3.3 |
| C-20 | Dark mode | Ảnh tối W1, W2, W3; ảnh chia sẻ luôn sáng | Ảnh |
| C-21 | Không hardcode | Không `Color.White/Black/...`, `fontSize` rời, hex ngoài `Color.kt`, chuỗi cứng; dùng `PosSpacing/PosRadius/PosElevation` | grep PR |
| C-22 | `contentDescription` giữ nguyên | `cardDescription` ra đúng chuỗi cũ cho 5 trạng thái; `m6_cd_*` không đổi | `WarrantyPureTest` + TalkBack |
| C-23 | Thứ tự focus | W1: Back -> ô tìm -> X -> QR -> Tìm -> phân đoạn -> chip -> thẻ; W2: Back -> thẻ trạng thái -> biên lai -> Chia sẻ | Bàn phím cứng / TalkBack |

---

## 7. Đề xuất, chưa duyệt

| Mã | Đề xuất | Lý do |
|---|---|---|
| P-1 | Chevron `ChevronRight` cuối thẻ W1 | Gợi ý bấm được; thêm phần tử nên chưa làm |
| P-2 | Nút sao chép serial ở W2 (`m6-design` P-3) | Báo serial qua tin nhắn |
| P-3 | Gộp hai chip phụ thành một nút "Khác" mở menu | Giảm thêm một hàng; đổi tương tác |
| P-4 | Hiển thị "~N năm" khi số ngày > 3650 | Số 36498 vô nghĩa; nhưng đổi cách đọc dữ liệu máy chủ |
| P-5 | Thanh thời gian bảo hành ở W2 (`m6-design` P-2) | Nhìn nhanh mức còn lại; thêm hình mới |
| P-6 | Truyền vị trí khung vào gợi ý W3 qua tham số `ScanOverlay` | Đặt gợi ý sát khung chính xác thay vì 60% chiều cao |

## 8. Quyết định cho Q-1..Q-8 (chốt theo mặc định; người dùng chưa trả lời)

| Mã | Câu hỏi | **Quyết định cuối** | Ghi chú |
|---|---|---|---|
| Q-1 | Nút Tìm: A (vào trong ô, bỏ kính) hay B (ngoài ô, trọn trên nền trắng)? | **A**; nếu ở 360dp hint bị cắt quá nhiều thì B | Tìm vẫn không khóa khi đang tải (AC-M6-64) |
| Q-2 | Thẻ W1 bỏ SĐT và "Mua {ngày}" khỏi hiển thị? | **Đồng ý bỏ** (vẫn ở W2 và trong `contentDescription`) | Spec không có AC liệt kê trường thẻ W1 ngoài chip trạng thái (AC-M6-57); cập nhật test UI nếu có |
| Q-3 | W2 bỏ hàng "Ngày hết hạn" ở biên lai? | **KHÔNG bỏ hàng ở biên lai.** Thay vào đó bỏ khối hạn trùng ở **thẻ trạng thái** (trừ RETURNED giữ "Hạn ban đầu") | Spec 8.4 và `m6-design` 3.2.3 liệt kê "ngày hết hạn" là một mục của biên lai (AC-M6-66 "đủ các mục 8.4"); NO_WARRANTY cần hiện "Không có". QA UI-M6-30 nhắc ngày hết hạn trong "thẻ trạng thái": cập nhật thành "trong biên lai" |
| Q-4 | Avatar khách muted | **Đồng ý** | Bỏ màu thứ ba |
| Q-5 | Ảnh chia sẻ dùng font Inter | **Đồng ý**, dự phòng font hệ thống nếu nạp lỗi | |
| Q-6 | Số ngày W2 `headlineLarge` -> `headlineMedium` | **Đồng ý** | Giá trị không đổi |
| Q-7 | Bỏ phụ đề hero W1? | **Bỏ**; không AC nào đòi phụ đề (chỉ `m6-design` 3.1.2 nhắc, phần hình thức). Giữ khóa `m6_subtitle` | Hint trong ô và gợi ý khi focus đã nói đủ |
| Q-8 | Gợi ý W3 gần khung | **Đặt cố định ~60% chiều cao màn**, không sửa `ScanOverlay`/`CameraPreview` dùng chung | P-6 là hướng làm sau |

## 9. Đối chiếu `m6-spec.md` và `m6-design.md`

| Mục polish | Điều khoản gốc | Kết luận |
|---|---|---|
| Bỏ phụ đề hero | `m6-design` 3.1.2 dùng `m6_subtitle`; spec không có AC phụ đề | Được phép (hình thức); ghi đè `m6-design` ở điểm này |
| Tìm không khóa khi đang tải | AC-M6-64, UI-M6-20 | **Phải giữ**; đã sửa checklist C-14 và 3.1.2 |
| Tab xanh/cam/xám, chip trạng thái trên thẻ trùng nhãn, RETURNED/NO_WARRANTY khác kiểu | AC-M6-57 | Giữ (`selectedContentColors`, huy hiệu, `warrantyTone`) |
| Hàng "Ngày hết hạn" ở biên lai | Spec 8.4, AC-M6-66, `m6-design` 3.2.3 | **Giữ**; bỏ phần trùng ở thẻ trạng thái |
| "Hạn ban đầu" cho RETURNED | UI-M6-31, `m6-design` 3.2.2 | Giữ ở thẻ trạng thái (một dòng) |
| Ảnh chia sẻ: nội dung | BR-M6-22, AC-M6-67, AC-M6-75, `m6-design` 3.2.5 | Cùng tập thông tin; as-of và "lúc xem" nguyên chuỗi; chỉ đổi bố cục |
| Dòng tóm tắt "x còn · y hết" | AC-M6-76 | Giữ dòng, giữ số liệu |
| Mã hóa đơn chỉ chữ, không liên kết | AC-M6-71 | Giữ |
| Khách xóa mềm: tên + "Đã xóa", không SĐT | AC-M6-42, AC-M6-66 | Giữ |
| Quyền camera khi Back | AC-M6-60 | Giữ (không đụng logic) |

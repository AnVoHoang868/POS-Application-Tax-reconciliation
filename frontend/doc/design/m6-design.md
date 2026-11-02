# M6 — Bảo hành và tra cứu serial: Thiết kế giao diện (điện thoại Android, Material 3, Compose)

- Phiên bản: **1.1** (UI/UX, 2026-10-30). Đồng bộ với `frontend/doc/specs/m6-spec.md` (BA v1.0, 71 AC, 23 BR, DC-M6-1..8). **Khi lệch, spec BA thắng.** Chưa có mã M6 phía ứng dụng và chưa có API M6 phía máy chủ. Tài liệu này mô tả, **không có mã Compose**; Dev-frontend triển khai.
- Đầu vào đã đọc: `m6-spec.md`, `PROJECT_MODULES_ROADMAP.md` 4.6 và 6.6, `AGENT_FRONTEND.md` (mục 2, 4, 6, 7.1, 7.2, 9, 11), `UIRule.md`, `UISkill.md`, `m9-design.md`, `m9-visual-polish.md` (ngôn ngữ thiết kế đã chốt), mã hiện có (`ui/theme`, `ui/common`, `core/hardware/camera`, `ui/feature/products/scanner`, `core/share`, `ui/feature/more`, `ui/feature/dashboard`, `ui/navigation`, `AndroidManifest.xml`, `res/xml/file_paths.xml`).
- Phạm vi: **3 màn** (W1 tìm kiếm và danh sách, W2 chi tiết thiết bị, W3 quét camera) và đường vào từ menu Thêm. **M6 chỉ ĐỌC**: không nút tạo, sửa, xóa, xác nhận; không nút ghi nợ; không nút đồng bộ.
- Quy ước nhãn: **[ĐÃ CHỐT]** quyết định chủ dự án hoặc spec BA; **[MỚI]** thành phần/token cần tạo; **[SỬA]** sửa thành phần có sẵn (chỉ thêm tham số có mặc định giữ hành vi cũ); **[GIỮ]** dùng nguyên trạng; **[PHỤ THUỘC]** cần Dev/Architect xác nhận; **[ĐỀ XUẤT]** chưa duyệt.

---

## 0. Quyết định đã chốt, danh sách thay đổi v1.1, chỗ lệch tài liệu

### 0.1. Quyết định đã chốt

| # | Quyết định | Nguồn | Ảnh hưởng giao diện |
|---|---|---|---|
| M6-D1 | Mọi vai trò có `sale.create` (kể cả STAFF) tra cứu toàn bộ máy đã bán của cửa hàng | DC-M6-1 | Không bộ lọc "của tôi"; hiện/ẩn theo `AppFeature.WARRANTY` |
| M6-D2 | Một ô tìm nhận serial / SĐT / mã hóa đơn; không phân biệt hoa thường; khớp chính xác sau cắt khoảng trắng; trả tất cả, **ngày bán mới nhất trước**; kèm `match_type` | DC-M6-2, BR-M6-08..12 | Mục 3.1.2, 3.1.6 |
| M6-D3 | Năm trạng thái: ACTIVE, EXPIRING (0..30 ngày), EXPIRED, RETURNED, NO_WARRANTY; trạng thái và `days_remaining` **do máy chủ trả, ứng dụng không tự tính** | DC-M6-3,4,8, BR-M6-21 | Mục 2 |
| M6-D4 | Ba tab ACTIVE/EXPIRING/EXPIRED, **nhãn tab không kèm số lượng**; RETURNED và NO_WARRANTY xem được khi tìm kiếm hoặc bộ lọc phụ | spec 8.2 | Mục 3.1.3 |
| M6-D5 | Tên và SĐT khách đầy đủ cho mọi vai trò có `sale.create`; KHÔNG giá nhập, giá vốn, giá bán, tồn kho, thanh toán, người lập | DC-M6-5, BR-M6-17 | Mục 4.6 |
| M6-D6 | Đường vào: hàng "Tra cứu bảo hành" trong menu Thêm, **đầu nhóm Tiện ích & Hàng hóa**; không tab thanh dưới; không lối tắt từ màn Bán hàng; ≤ 2 chạm | DC-M6-6, BR-M6-20 | Mục 1 |
| M6-D7 | Ô tìm có nút quét camera, xin quyền CAMERA đúng cách, từ chối thì hướng dẫn nhập tay | UC-M6-01 A1/E7 | W3 |
| M6-D8 | Chia sẻ thông tin bảo hành **dạng ảnh**: có tên khách, **không** SĐT, **không** giá; tên cửa hàng nếu ứng dụng đã có; máy RETURNED chia sẻ được, ảnh ghi đúng trạng thái; không có chữ "hóa đơn điện tử" | BR-M6-22, Q-M6-04 | Mục 3.2.5 |
| M6-D9 | **V1 không có liên kết** sang chi tiết hóa đơn M5 hay phiếu trả M8 (STAFF sẽ gặp 404 ở `/pos/invoices`); mã hóa đơn hiển thị dạng chữ thường; máy RETURNED chỉ hiện trạng thái "Đã trả hàng", không ngày trả, không mã phiếu trả | spec 8.4, AC-M6-71, Q-M6-07 | W2 |
| M6-D10 | Khách xóa mềm vẫn hiện tên và SĐT kèm nhãn "Đã xóa"; tìm theo SĐT gộp cả máy của khách đã xóa | BR-M6-16, Q-M6-02 | Mục 3.1.6, 3.2.4 |
| M6-D11 | Không có bộ lọc ngày trên giao diện V1 (`from`/`to` chỉ ở API); thứ tự mặc định ngày bán mới nhất trước ở mọi tab | Q-M6-05 | Mục 3.1.5 |
| M6-D12 | Thuê bao `EXPIRED`/`CANCELLED`: M6 dùng bình thường, không biểu ngữ riêng | BR-M6-18, spec 3.3 | Mục 4.5 |
| M6-D13 | `q` 1..100 ký tự sau khi cắt; không ký tự điều khiển/bidi/vô hình | DC-M6-7, BR-M6-08 | Mục 4.1 |
| M6-D14 | Tìm **khi bấm Tìm hoặc phím tìm**, không tìm theo từng phím; nút Tìm mờ khi ô rỗng hoặc chỉ khoảng trắng | spec 8.2 mục 1, AC-M6-58 | Mục 3.1.2, 4.1 |

### 0.2. Thay đổi so với bản 1.0 (đã đồng bộ spec BA và các chốt mới)

1. **Bỏ liên kết** "Hóa đơn gốc" sang chi tiết hóa đơn M5 và "Xem phiếu trả" sang phiếu trả M8; mã hóa đơn là chữ thường; RETURNED không có ngày trả/mã phiếu. Bỏ route, chuỗi và kịch bản liên quan.
2. **Bỏ số lượng trên nhãn tab** và câu hỏi Đ-3; xóa khóa `m6_tab_count`.
3. **Tìm khi bấm Tìm**, bỏ tự tìm sau 700 ms; thêm nút Tìm hiển thị rõ; thêm quy tắc "không hiện dữ liệu cũ khi tải trang đầu" (đổi tab/tìm mới → khung xương, bỏ cơ chế giữ kết quả cũ làm mờ).
4. **Nhãn trạng thái theo spec BA**: EXPIRED là "Hết bảo hành" (trước đây "Hết hạn"), NO_WARRANTY là "Không có hạn bảo hành", dòng phụ "Quá hạn N ngày" (trước đây "Đã hết hạn N ngày"). Nhãn tab: "Còn bảo hành", "Sắp hết hạn", "Hết bảo hành".
5. **Trường API đọc đúng theo spec mục 6**: `items`, `next_cursor`, `total`, `status`, `days_remaining`, `match_type`, `customer{id,name,phone,is_deleted}`, `invoice_code`, `sold_at`, `warranty_end_date`... Ứng dụng **không tự tính** trạng thái/số ngày (bỏ phương án dự phòng). `GET /warranty/search` **có cursor**, `limit` mặc định 50 (ứng dụng gửi `limit=50`), tối đa 200.
6. **Tiêu đề "n máy"** từ `total` ở chế độ duyệt; dòng tóm tắt tìm kiếm dùng `total`.
7. **Kéo để làm mới** ở W1 là yêu cầu (spec UC-M6-02 A2), không còn là đề xuất.
8. **Chuẩn hóa nhập**: loại ký tự điều khiển (`U+0000..U+001F`, `U+007F..U+009F`) và ký tự bidi/vô hình (`U+200B..U+200F`, `U+202A..U+202E`, `U+2066..U+2069`, `U+FEFF`) khi gõ/dán; mã **quét** có ký tự cấm hoặc quá dài: báo lỗi **dưới ô tìm**, không tự gửi (AC-M6-59). W3 không còn tự từ chối bằng toast.
9. **Khách xóa mềm**: nhãn "Đã xóa"; tìm SĐT gộp máy của khách đã xóa; quy tắc tiêu đề nhóm khi có nhiều khách cùng SĐT.
10. **Chia sẻ chỉ dạng ảnh** (BR-M6-22): bỏ nút "Chia sẻ PDF" (đưa vào đề xuất P-9); một nút chia sẻ chính.
11. **Khối "cần chủ dự án quyết" Đ-1..Đ-14** đổi thành bảng trạng thái (mục 12): hầu hết đã chốt hoặc theo spec BA.
12. **Combo**: dòng "Thuộc combo: …" ở chi tiết khi `line_type = COMBO_CHILD`.
13. **Chi tiết W2** hiện ngay dữ liệu từ thẻ và gọi lại máy chủ lấy trạng thái mới (UC-M6-03 A1); 404 → hiện thông báo và **quay về danh sách**.
14. **Danh sách kịch bản QA** UI-M6 cập nhật và thêm cột AC-M6.

### 0.3. Chỗ lệch với tài liệu khác (báo Architect/BA, không sửa ở đây)
- `ROADMAP` 4.6, `AGENT_FRONTEND` mục 4 và `UI-06` ghi STAFF có tab "Bảo hành" ở thanh dưới; quyết định DC-M6-6 và mã hiện tại (không có tab) thắng (spec BA mục 14.1, 15).
- `AppStatusChip` dùng `SemanticSuccess`/`SemanticWarning` làm màu chữ, không đạt 4,5:1 (xanh `16A36A` khoảng 3,2:1; cam `E9A23B` khoảng 2,2:1; Dev đo lại). M6 không dùng nguyên trạng cho huy hiệu trạng thái (mục 2.2).
- `BarcodeAnalyzer` chỉ đọc EAN-13, EAN-8, CODE-128, QR, UPC-A (mục 3.3.8).
- `ScanOverlay` chạy vạch quét liên tục, không tôn trọng giảm chuyển động.
- `file_paths.xml` chỉ có `images/` và `receipts/`.

---

## 1. Bản đồ điều hướng và đường vào

### 1.1. Đối chiếu hiện trạng

| Thành phần | Hiện trạng | Hệ quả |
|---|---|---|
| `NavItemRegistry` (thanh dưới) | Tổng quan, Bán hàng, Đối soát (`reconciliation.manage`), Báo cáo (`report.view`), Thêm. **Không có tab Bảo hành** | Giữ nguyên (M6-D6) |
| `AppFeature.WARRANTY` | Có, cờ `sale.create` | Ẩn/hiện hàng menu, chặn route |
| `MoreMenuEntries.rememberToolEntries` | Đã có hàng `Verified` + `nav_warranty` ("Bảo hành") + `more_warranty_desc`, nằm gần cuối nhóm Tiện ích; mở bằng cách đổi tab trong Dashboard | Đường vào đã có, nhãn và vị trí chưa đúng (spec BA 8.1 yêu cầu chữ đúng "Tra cứu bảo hành") |
| `WarrantyScreen()` | Hàm rỗng, là tab con Dashboard (`MORE_SUB_ROUTES`) | Làm mới và tách route (1.3) |
| `core/hardware/camera/BarcodeAnalyzer`, `products/scanner/*` | `CameraPreview`, `ScanOverlay`, xin quyền khi vào màn | Tái dùng một phần (3.3) |
| `core/share/ReceiptSharer` + `ReceiptRenderer` | Chỉ nhận `Receipt` (hóa đơn); cache `receipts/` | Cần bộ dựng ảnh mới (3.2.5) |
| Thuê bao | Có chuỗi `m1_subscription_read_only`, `m9_banner_read_only` | M6 không dùng (4.5) |

### 1.2. Đường vào (tối đa 2 lần chạm)

```
Thanh dưới: [Thêm]                                                   (chạm 1)
  └─ Menu Thêm, nhóm "Tiện ích & Hàng hóa", HÀNG ĐẦU: "Tra cứu bảo hành"   (chạm 2)
       └─ W1 Tra cứu bảo hành
            ├─ [biểu tượng quét trong ô tìm] ──► W3 Quét serial ──(mã quét)──► W1, tìm ngay
            └─ [thẻ thiết bị] ──► W2 Chi tiết thiết bị   (không có liên kết đi tiếp)
```

- Hiển thị hàng khi `AppFeature.WARRANTY.isVisibleFor(permissions)`; ẩn chỉ để tiện, máy chủ vẫn kiểm (`403 PERMISSION_DENIED`).
- [ĐÃ CHỐT] Hàng đổi nhãn `m6_more_title` = "Tra cứu bảo hành" (không dùng `nav_warranty` "Bảo hành" ở hàng này), mô tả `m6_more_desc`, **chuyển lên đầu nhóm Tiện ích & Hàng hóa** (ADMIN không phải cuộn).
- Không tab thanh dưới, **không lối tắt từ màn Bán hàng**.
- Từ màn bất kỳ có thanh dưới: chạm Thêm (1), chạm hàng (2). W2 không có đường đi tiếp (không mở hóa đơn, không mở phiếu trả).

### 1.3. Route và ngăn xếp [PHỤ THUỘC Dev]

| Route | Màn | Ghi chú |
|---|---|---|
| `warranty` | W1 | **Route riêng toàn màn hình** (giống `returns/lookup`), thay tab con Dashboard: bỏ `Warranty` khỏi `MORE_SUB_ROUTES` và nhánh `when` của `DashboardScreen`; `onNavigateToWarranty` → `navController.navigateSafely(Warranty.route)`. Lý do: hero có ô tìm không đi với header Dashboard; giữ truy vấn/cuộn khi sang W2 nhờ ViewModel của entry |
| `warranty_detail/{invoiceDetailId}` | W2 | Tên khác `warranty` để không trùng mẫu |
| `warranty_scan` | W3 | Trả mã về W1 bằng `savedStateHandle` của entry trước (khóa `scanned_code`), W1 đọc **một lần** rồi xóa |

Back: W2 → W1 (giữ `q`, tab, vị trí cuộn, AC-M6-55); W3 → W1; W1 → menu Thêm (AC-M6-55). W1 **không** gọi `/pos/invoices/{id}` hay màn trả hàng (AC-M6-71).

---

## 2. Ngôn ngữ thị giác M6

Dùng nguyên ngôn ngữ M9: hero teal (`AppHero`), thẻ có chiều sâu (`AppSurfaceCard`), ô biểu tượng tonal bo vuông (`AppIconTile`), huy hiệu có biểu tượng và chữ, khung xương shimmer đúng khuôn, `ArtEmptyState`/`ArtErrorState`, chuyển động ngắn tôn trọng giảm chuyển động. Màu theo nghĩa: xanh lá thành công, cam cảnh báo, xám trung tính, **xanh dương cho thông tin (đã trả)**; đỏ chỉ cho lỗi.

### 2.1. Năm trạng thái

| Trạng thái (`status`) | Nhãn (`m6_status_*`, khớp spec 4.2) | Biểu tượng | Màu | `days_remaining` |
|---|---|---|---|---|
| ACTIVE | "Còn bảo hành" | `VerifiedUser` | Xanh lá | > 30 |
| EXPIRING | "Sắp hết hạn" | `Schedule` | Cam (họ cảnh báo) | 0..30 |
| EXPIRED | "Hết bảo hành" | `EventBusy` | Xám | < 0 |
| RETURNED | "Đã trả hàng" | `Undo` | Xanh dương (thông tin), kiểu có viền | null |
| NO_WARRANTY | "Không có hạn bảo hành" | `RemoveCircleOutline`, huy hiệu **viền, không nền đặc** | Trung tính viền | null |

Quy tắc "không chỉ dựa vào màu": mỗi trạng thái luôn có (a) nhãn chữ, (b) biểu tượng riêng, (c) dòng mô tả. RETURNED và NO_WARRANTY **khác kiểu** ba màu còn lại (AC-M6-57): RETURNED nền xanh dương nhạt + viền 1dp cùng màu; NO_WARRANTY chỉ viền `outline`.

Ứng dụng chỉ **hiển thị** `status` và `days_remaining` của máy chủ (BR-M6-21), không tự tính lại.

### 2.2. Huy hiệu trạng thái [MỚI]

`WarrantyStatusBadge(status, size = Compact|Large)` trong `feature/warranty/components/`. Không dùng `AppStatusChip` nguyên trạng (mục 0.3). Bo tròn; nền `container`; biểu tượng và chữ dùng `content`; chữ `labelLarge` 14sp SemiBold (không `labelSmall`); đệm 10dp ngang, 4dp dọc; cao tối thiểu 28dp; **rộng tối đa 150dp, nhãn được xuống 2 dòng** (nhãn "Không có hạn bảo hành" dài). Không phải vùng chạm (thẻ cha là vùng chạm).

### 2.3. Token màu

Hex chỉ ở `ui/theme/Color.kt`; hàm đọc theo giao diện ở `ui/theme/SemanticContent.kt`.

| Tông | Chữ/biểu tượng (`content`) | Nền (`container`) | Tương phản chữ (ước tính) |
|---|---|---|---|
| ACTIVE | `successContent()` (`0A5C3D` / `4CD6A0`) | sáng `tertiaryContainer` (`E7F6EF`); tối `tertiaryContainer` | khoảng 7,5:1 / 9:1 |
| EXPIRING | `warningContent()` (`8A5A00` / `F2C262`) | sáng `WarningContainer` (`FFF4DD`); tối `SemanticWarning` alpha 0,22 trên `surface` | khoảng 5,2:1 / 9:1 |
| EXPIRED | `colorScheme.onSurfaceVariant` | `colorScheme.surfaceContainerHigh` | Dev đo, >= 4,5:1 |
| RETURNED | **`InfoContentLight` `1F5F9E` / `InfoContentDark` `8CC4F5`** [MỚI] | sáng `InfoContainer` (`E8F3FB`); tối `SemanticInfo` alpha 0,22 trên `surface`; viền 1dp `content` alpha 0,5 | khoảng 5,8:1 / 9:1 |
| NO_WARRANTY | `colorScheme.onSurfaceVariant` | trong suốt, viền 1dp `colorScheme.outline` | Dev đo, >= 4,5:1 |

Token mới: `InfoContentLight`, `InfoContentDark` (`Color.kt`); `infoContent()`, `enum class WarrantyKind { Active, Expiring, Expired, Returned, NoWarranty }`, `data class WarrantyTone(content, container, outline: Color?)`, `@Composable fun warrantyTone(kind)` (`SemanticContent.kt`). Giá trị trên là điểm xuất phát; Dev đo bằng công cụ và test đơn vị (mẫu `ExpenseTokensContrastTest`) trên cả nền thẻ sáng, `surfaceContainer` tối và nền tonal. Chữ **>= 4,5:1**, biểu tượng/hình **>= 3:1** (AC-M6-57).

### 2.4. Kiểu chữ, cỡ, định dạng

- Tiêu đề hero >= 20sp; nội dung 15-17sp; nhãn phụ >= 12sp; **không `labelSmall`**.
- Số ngày nổi bật ở W2: `headlineLarge`/`displaySmall` (28-36sp, Bold) màu `content`.
- Lề ngang 16dp; giữa các khối 12-16dp; thẻ đệm 16dp, bo 20dp; ô biểu tượng bo 12dp.
- Ngày `dd/MM/yyyy` **theo giờ VN** (`Asia/Ho_Chi_Minh`): `sold_at` và `warranty_end_date` (ISO UTC, ví dụ `16:59:59Z` = hết ngày VN) đổi sang ngày VN khi hiển thị. Chữ số cùng bề rộng (`tnum`). SĐT nhóm chữ số ("0912 345 678").
- Dòng phụ theo `days_remaining` (spec 8.2 mục 3, AC-M6-66): N > 1 "Còn N ngày"; N = 1 "Còn 1 ngày"; N = 0 "Hết hạn hôm nay"; N < 0 "Quá hạn M ngày" (M = −N).

---

## 3. Thiết kế từng màn

Tham chiếu màn dọc 360dp. W1 và W2 dùng `AppScreenScaffold(drawBehindStatusBar = true)`. W3 là màn toàn hình đen.

### 3.1. W1 — Tra cứu bảo hành (tìm kiếm và danh sách)

#### 3.1.1. Bố cục

```
+--------------------------------------------------+
| [<]        Tra cứu bảo hành                      |  AppHero (teal)
|   Serial/IMEI, số điện thoại hoặc mã hóa đơn     |
|  +---------------------------------+ +--------+  |  ô tìm đè mép hero + nút Tìm
|  | (kính) Serial, SĐT, mã hóa đơn [x][▣]|  | Tìm |  |  x = xóa, ▣ = quét
|  +---------------------------------+ +--------+  |
+--------------------------------------------------+
| (OfflineBanner: "Cần có mạng để tra cứu")        |
| [Còn bảo hành][Sắp hết hạn][Hết bảo hành]        |  3 tab (sticky), chế độ duyệt
| ( Đã trả hàng ) ( Không có hạn bảo hành )        |  chip phụ
| 24 máy                                           |  tiêu đề từ `total`
| +----------------------------------------------+ |
| | [tile] Samsung Galaxy S24       [Còn bảo hành]| |
| |        Serial SN-889922                      | |
| |        Mua 12/09/2026 · Hết hạn 12/09/2027   | |
| |        Còn 316 ngày                          | |
| |        (người) Nguyễn Văn A · 0912 345 678   | |
| +----------------------------------------------+ |
| ...  (hàng tải thêm / lỗi tải thêm)              |
+--------------------------------------------------+
```

Thứ tự trên xuống: hero + ô tìm + nút Tìm; biểu ngữ mất mạng; vùng nội dung là **một `LazyColumn`** bọc trong kéo-để-làm-mới (tab là `stickyHeader`, chip và tiêu đề kết quả cuộn đi). Đệm dưới cộng `navigationBars`.

Hai chế độ:
- **Chế độ duyệt** (không có truy vấn đã gửi): tab + chip + tiêu đề "n máy", nguồn `GET /warranty?status=…&limit=50`.
- **Chế độ tìm** (đã gửi truy vấn): ẩn tab và chip; dòng tóm tắt kết quả; nguồn `GET /warranty/search?q=…&limit=50`. Chế độ tìm kết thúc khi xóa ô tìm (quay về duyệt, giữ tab).

#### 3.1.2. Ô tìm, nút quét, nút Tìm, gợi ý

- Dùng `AppHeroSearchHeader` [GIỮ] kèm [SỬA] `AppHeroSearchBar` thêm tham số có mặc định: `onScan`, `scanDescription`, `keyboardOptions`, `onSearch`, bộ lọc nhập, chọn toàn bộ khi chạm, nút hành động phụ "Tìm". Tiêu đề `m6_title`, dòng phụ `m6_subtitle`, gợi ý trong ô `m6_search_hint` = "Serial, số điện thoại hoặc mã hóa đơn" (đúng chữ spec 8.2).
- **Tìm khi nào**: (1) bấm **nút Tìm** hoặc phím Tìm của bàn phím (IME Search); (2) sau khi quét xong (tìm ngay). **Không tìm theo từng phím gõ** và không tự tìm sau khi dừng gõ (tìm khớp chính xác).
- **Nút Tìm** [MỚI trong `AppHeroSearchBar`, `FilledTonalButton`/`Button` cao 48dp, rộng tối thiểu 64dp] nằm **bên phải ô tìm**, cách ô 8dp. **Mờ (vô hiệu) khi ô rỗng hoặc chỉ có khoảng trắng**, bấm phím Tìm của bàn phím lúc đó không gửi yêu cầu (AC-M6-58). Có trạng thái "đang tìm" (vòng tiến trình trong nút) khi yêu cầu đang chạy, để không gửi lặp. Font >= 130% hoặc không đủ chỗ: nút Tìm xuống **dưới ô**, rộng bằng ô.
- **Gợi ý nhập** (dòng chữ `bodyMedium` `onSurfaceVariant` dưới ô, chỉ ở chế độ duyệt, ẩn khi ô có chữ): `m6_search_tip` = "Khớp chính xác, không phân biệt hoa thường. Ví dụ: SN-889922, 0912345678, HD-20261028-0001." (ví dụ mã hóa đơn theo spec 6.5).
- Trong ô, từ trái sang phải: kính lúp (trang trí), văn bản, **nút xóa** (hiện khi có chữ), **nút quét** (luôn hiện nếu máy có camera `FEATURE_CAMERA_ANY`, ngược lại ẩn). Mỗi nút >= 48dp.
- Nút xóa: xóa chữ, **giữ bàn phím và con trỏ**, hủy yêu cầu đang chạy, về chế độ duyệt.
- Chạm ô đã có chữ: **chọn toàn bộ chữ**.
- Bàn phím: `KeyboardType.Text`, viết hoa chữ cái (`Characters`), **tắt tự sửa**, `imeAction = Search`.

#### 3.1.3. Ba tab và bộ lọc phụ (chế độ duyệt)

- Ba tab bằng `AppSegmentedControl` [GIỮ] (`leadingIcons`, `selectedContentColors`): "Còn bảo hành" (`VerifiedUser`, `successContent`), "Sắp hết hạn" (`Schedule`, `warningContent`), "Hết bảo hành" (`EventBusy`, `onSurfaceVariant`). Luôn có **chữ + biểu tượng**. Mặc định chọn **Còn bảo hành** (AC-M6-56, `status=ACTIVE&limit=50`). Mỗi ô cao >= 48dp, nhãn tối đa 2 dòng (nhãn dài ở màn 360dp: bỏ biểu tượng khi `fontScale >= 1,3` để nhường chỗ chữ).
- **Không hiển thị số lượng trên nhãn tab** (M6-D4; API không có `counts`).
- Chip phụ cho RETURNED và NO_WARRANTY: hai `PillChip` [GIỮ] "Đã trả hàng" (`Undo`) và "Không có hạn bảo hành" (`RemoveCircleOutline`) trong `FlowRow`, vùng chạm >= 48dp. Chọn chip → gọi `GET /warranty?status=RETURNED|NO_WARRANTY`, **bỏ chọn tab**; chạm lại chip hoặc một tab để trở về. Chip chọn: nền `primary` + dấu `Check` (không chỉ màu).
- [SỬA] `AppSegmentedControl` nhận `selected: T?` (null = không ô nào sáng).
- Đổi tab/chip: **hủy yêu cầu cũ**, bỏ `cursor` cũ, hiện **khung xương** (không hiện dữ liệu cũ, spec 8.3); vị trí cuộn từng tab được nhớ trong phiên màn.
- Tiêu đề "n máy" (`m6_total_count`) từ `data.total` của trang đầu; ẩn khi đang tải hoặc lỗi.

#### 3.1.4. Thẻ thiết bị `WarrantyDeviceCard` [MỚI]

`AppSurfaceCard(onClick)` [GIỮ], cao tối thiểu 88dp, vùng chạm cả thẻ.

| Dòng | Nội dung | Kiểu |
|---|---|---|
| 1 | Tên sản phẩm (`product_name`) | `titleMedium` SemiBold, tối đa 2 dòng |
| 1 (phải) | `WarrantyStatusBadge` (Compact) | nhãn + biểu tượng |
| 2 | "Serial " + `serial` | `bodyLarge` Medium, ngắt ký tự bất kỳ, tối đa 2 dòng |
| 3 | "Mua dd/MM/yyyy · Hết hạn dd/MM/yyyy" | `bodyMedium` `onSurfaceVariant` |
| 4 | Dòng phụ theo trạng thái (bảng dưới) | `bodyMedium` SemiBold, màu `content` |
| 5 | Biểu tượng người 16dp + "Tên khách · SĐT" (+ nhãn "Đã xóa" nếu `is_deleted`) | `bodyMedium` `onSurfaceVariant`, tối đa 2 dòng |
| (tùy) | Chip nhỏ `match_type` ("Serial", "Mã hóa đơn", "SĐT") | chỉ ở chế độ tìm khi kết quả có > 1 loại `match_type` (UC-M6-01 A5); `labelMedium` >= 12sp |

| `status` | Dòng 3 | Dòng 4 |
|---|---|---|
| ACTIVE, EXPIRING | "Mua … · Hết hạn …" | "Còn N ngày" / "Còn 1 ngày" / "Hết hạn hôm nay" |
| EXPIRED | "Mua … · Hết hạn …" | "Quá hạn N ngày" |
| RETURNED | "Mua … · Hạn ban đầu …" | "Đã trả hàng" |
| NO_WARRANTY | "Mua …" | "Không có hạn bảo hành" |

- Khách `null`: "Khách lẻ". Có tên, không SĐT: "Tên · Chưa có SĐT". Khách `is_deleted`: tên và SĐT **vẫn hiện đầy đủ** kèm nhãn "Đã xóa" (chữ `labelMedium` trong viền `outline`, không dùng đỏ).
- **Font >= 130%**: huy hiệu xuống **dòng riêng dưới tên**; tên tối đa 3 dòng. **200%**: tile lên đầu thẻ, các dòng xuống tự nhiên. Không cắt "…" serial, số ngày, ngày hết hạn, nhãn trạng thái.
- Khoảng cách giữa thẻ 12dp. Hiệu ứng `entrance()` tối đa 8 thẻ đầu, tắt khi giảm chuyển động.

#### 3.1.5. Sắp xếp và phân trang

- **Thứ tự**: máy chủ trả **ngày bán mới nhất trước** ở mọi tab, chip và tìm kiếm (Q-M6-05, BR-M6-12, 13). Ứng dụng giữ nguyên thứ tự, không tự sắp lại.
- **Phân trang cursor** cho cả `/warranty` và `/warranty/search`: `limit=50`; khi cuộn tới mục thứ 5 tính từ cuối **và** `next_cursor` khác null thì gửi đúng một yêu cầu trang kế (không gửi trùng khi đang tải); `next_cursor = null` thì dừng (AC-M6-65). Đổi tab/chip/truy vấn thì bỏ `cursor`.
- Hàng cuối danh sách: (a) đang tải trang kế: một thẻ khung xương; (b) lỗi trang kế: giữ các thẻ đã tải, dòng "Không tải được. Thử lại" + nút "Thử lại" cao 48dp (AC-M6-62); (c) hết: không hiển thị gì.
- Không có bộ lọc ngày trên giao diện V1 (`from`/`to` chỉ ở API).

#### 3.1.6. Kết quả nhiều thiết bị, nhóm theo khách, khách đã xóa

- **Dòng tóm tắt** (chế độ tìm), `titleSmall` 14sp: "N máy khớp «q»" (`N` = `total`) + (khi trang đầu có > 1 trạng thái) dòng phụ "x còn bảo hành · y hết bảo hành". `liveRegion = Polite`.
- **Tìm bằng SĐT** (`match_type = PHONE`): máy của khách có SĐT đó, **gộp cả khách đã xóa** (Q-M6-02). Nếu các kết quả đã tải thuộc **một** khách (`customer.id` giống nhau): hiện **một tiêu đề khách** `WarrantyCustomerHeader` [MỚI] (dính đầu danh sách): `AppAvatar` + tên + SĐT + nhãn "Đã xóa" (nếu có) + "N máy" (`total`) + "Mua gần nhất dd/MM/yyyy"; các thẻ bên dưới **bỏ dòng khách**. Nếu có **nhiều khách khác nhau** cùng SĐT (khách cũ đã xóa và khách mới được cấp lại số, AC-M6-43): **không gộp tiêu đề**, mỗi thẻ có dòng khách kèm nhãn "Đã xóa" cho khách đã xóa. Tiêu đề khách được tính lại khi tải thêm trang.
- **Tìm bằng mã hóa đơn** (`match_type = INVOICE_CODE`, mọi kết quả cùng `invoice_code`): tiêu đề `WarrantyInvoiceHeader` [MỚI] "Hóa đơn HD-… · dd/MM/yyyy · N máy" (chữ thường, không bấm). Thẻ giữ dòng khách.
- **Tìm bằng serial** (`match_type = SERIAL`): nhiều thẻ khi cùng serial bán lại sau trả, hoặc trùng chữ thường giữa hai sản phẩm (BR-M6-19); thẻ luôn có đủ dòng khách; mới nhất trước.
- **Chuỗi mơ hồ** (BR-M6-12; nhiều `match_type`): danh sách phẳng, mỗi thẻ có chip `match_type`; không tiêu đề nhóm.
- **Một kết quả duy nhất**: vẫn hiện thẻ, **không tự mở chi tiết**; chạm để mở W2 [ĐÃ CHỐT].

#### 3.1.7. Bốn trạng thái của W1

| Trạng thái | Chế độ duyệt | Chế độ tìm |
|---|---|---|
| **Đang tải trang đầu** | Khung xương shimmer 4-5 thẻ đúng khuôn (tile 40dp + 4 dòng + huy hiệu), `testTag = m6_skeleton`; **không hiện dữ liệu cũ** | Cùng khung xương dưới dòng tóm tắt giữ chỗ; nút Tìm có vòng tiến trình |
| **Đang tải trang kế** | Thẻ khung xương ở cuối | như bên trái |
| **Rỗng** | Mỗi tab một thông điệp đúng chữ spec 8.3 (bảng dưới) + CTA tìm | `ArtEmptyState`: "Không tìm thấy máy với «q»" + gợi ý + CTA "Quét lại" và "Xóa tìm kiếm"; **không** có "Thử lại" (AC-M6-61) |
| **Lỗi** | Trang đầu (mạng, 5xx, hết thời gian): `ArtErrorState` (Network/Server/Generic) + "Thử lại", giữ ô tìm, tab; trang kế: dòng "Không tải được. Thử lại" | như bên trái; lỗi 400 `q`: dưới ô tìm (4.2) |
| **Thành công** | Hiện danh sách; không màn xác nhận (chỉ đọc) | Hiện tóm tắt + danh sách; sau quét: toast `AppToast` "Đã quét: SN-889922" |

Thông điệp rỗng (chữ theo spec 8.3; CTA là hành động tìm, M6 không có CTA ghi):

| Tab/chip | Tiêu đề | CTA |
|---|---|---|
| Còn bảo hành | "Chưa có máy nào còn bảo hành" | "Tìm bằng serial" (đưa con trỏ vào ô, mở bàn phím) |
| Sắp hết hạn | "Không có máy nào sắp hết hạn trong 30 ngày tới" | "Tìm bằng serial" |
| Hết bảo hành | "Chưa có máy nào hết bảo hành" | "Tìm bằng serial" |
| Đã trả hàng | "Chưa có máy nào đã trả" | "Tìm bằng serial" |
| Không có hạn bảo hành | "Chưa có máy nào không có hạn bảo hành" | "Tìm bằng serial" |

Tiêu đề rỗng là `titleLarge`; câu hướng dẫn phụ ngắn (`bodyMedium`, tối đa 3 dòng) ở bảng chuỗi. Gợi ý khi không tìm thấy (`m6_empty_search_tip`): "Kiểm tra các ký tự dễ nhầm như 0 và O, 1 và I. Chỉ hiện máy của hóa đơn đã hoàn tất. Thử quét lại mã vạch trên máy hoặc hộp."

#### 3.1.8. Mất mạng (W1)

- `OfflineBanner` [GIỮ] dưới hero: "Cần có mạng để tra cứu bảo hành".
- **Không có đệm ngoại tuyến** (BR-M6-21): không Room, không lưu bền. Kết quả **đang hiển thị** (đã tải khi còn mạng) vẫn ở trên màn, nhưng được đánh dấu rõ là dữ liệu cũ: dòng "Dữ liệu lúc 14:32, có thể đã cũ" (`m6_stale_at`) ở đầu danh sách và danh sách làm mờ nhẹ; **không bao giờ hiện như dữ liệu mới**. Mọi yêu cầu **mới** (bấm Tìm, đổi tab, kéo làm mới, trang kế) khi mất mạng/hết thời gian: trang đầu → khối lỗi mạng + "Thử lại" (thay danh sách cũ bằng khung xương rồi lỗi, đúng spec 8.3); trang kế → dòng "Không tải được. Thử lại".
- Bấm Tìm khi biết đang mất mạng: không gửi, hiện lỗi dưới ô tìm (`m6_err_offline_search`) và giữ `q`, tab (AC-M6-62).
- Khi có mạng lại: gỡ biểu ngữ, **không tự gửi lại**; người dùng bấm Tìm hoặc "Thử lại".

#### 3.1.9. Làm mới, đổi ngày

- **Kéo để làm mới** (`PullToRefreshBox`, Material 3 1.3 của BOM 2024.09.00) ở W1: tải lại trang đầu của chế độ hiện tại (UC-M6-02 A2).
- Khi `ON_RESUME` mà **ngày VN đã khác lần tải gần nhất**: tự tải lại trang đầu (BR-M6-21, AC-M6-68). Tải lại do đổi ngày dùng cùng quy tắc mất mạng ở 3.1.8.

---

### 3.2. W2 — Chi tiết thiết bị

#### 3.2.1. Bố cục

```
+--------------------------------------------------+
| [<]        Chi tiết bảo hành                     |  AppHero (teal), không có nút ghi
+--------------------------------------------------+
| (OfflineBanner nếu mất mạng)                     |
| +----------------------------------------------+ |
| |  [tile 56] Còn bảo hành                      | |  WarrantyStatusCard (raised, nền tonal)
| |   Còn 316 ngày                               | |
| |   Hạn bảo hành   Hết ngày 12/09/2027         | |
| +----------------------------------------------+ |
| +----------------------------------------------+ |  ReceiptCard (đường đứt nét, khuyết mép)
| | THÔNG TIN THIẾT BỊ                           | |
| | Sản phẩm        Samsung Galaxy S24           | |
| | (Thuộc combo: …) (nếu COMBO_CHILD)           | |
| | Serial/IMEI     SN-889922                    | |
| | Ngày mua        12/09/2026                   | |
| | Ngày hết hạn    Hết ngày 12/09/2027          | |
| | Số ngày bảo hành 365 ngày                    | |
| | - - - - - - - - - - - - - - - - - - - - - - -| |
| | Mã hóa đơn      HD-20261028-0001   (chữ thường, không bấm)| |
| +----------------------------------------------+ |
| +----------------------------------------------+ |
| | KHÁCH HÀNG                                   | |
| | Nguyễn Văn A   [Đã xóa]                      | |
| | 0912 345 678                                 | |
| +----------------------------------------------+ |
|  Trạng thái tính theo ngày hôm nay (giờ VN).     |
+--------------------------------------------------+
| [          Chia sẻ ảnh          ]                |  AppBottomActionBar
+--------------------------------------------------+
```

#### 3.2.2. Thẻ trạng thái `WarrantyStatusCard` [MỚI]

Thẻ `AppSurfaceCard(raised = true, tone = container của tông)`. Hàng đầu: ô biểu tượng 56dp (biểu tượng 28dp) + nhãn trạng thái `titleLarge` SemiBold màu `content` (`heading`). **Dòng lớn** `headlineLarge`/`displaySmall` Bold màu `content`; **ngày hết hạn** bên dưới: nhãn "Hạn bảo hành" (`labelLarge`) + "Hết ngày dd/MM/yyyy" `titleLarge` `onSurface`.

| `status` | Dòng lớn | Dòng ngày |
|---|---|---|
| ACTIVE | "Còn N ngày" | "Hạn bảo hành: hết ngày dd/MM/yyyy" |
| EXPIRING | "Còn N ngày" (N = 0: "Hết hạn hôm nay"); dòng nhắn "Sắp hết hạn bảo hành" | như trên |
| EXPIRED | "Quá hạn N ngày" | "Hết hạn từ dd/MM/yyyy" |
| RETURNED | "Đã trả hàng" | "Hạn bảo hành ban đầu: hết ngày dd/MM/yyyy" (chữ mờ); dòng nhắn "Không còn được bảo hành". **Không** ngày trả, **không** mã phiếu trả, **không** liên kết (M6-D9) |
| NO_WARRANTY | "Không có hạn bảo hành" | (bỏ dòng ngày) |

Không có thanh tiến độ (đề xuất P-2).

#### 3.2.3. Biên lai thông tin thiết bị

`ReceiptCard` + `DetailRow` + `DashedDivider` [GIỮ] (như chi tiết phiếu M9). `DetailRow` tự xếp dọc khi font >= 130%; giá trị tối đa 3 dòng; serial **không bị cắt** (ngắt ký tự bất kỳ).

| Hàng | Nhãn (`m6_detail_*`) | Giá trị (trường API) |
|---|---|---|
| 1 | Sản phẩm | `product_name`; nếu `line_type = COMBO_CHILD`: thêm dòng phụ "Thuộc combo: %s" (`combo_parent_product_name`) |
| 2 | Serial/IMEI | `serial` (giữ hoa thường gốc); chọn nhấn giữ để sao chép |
| 3 | Ngày mua | `sold_at` → dd/MM/yyyy (giờ VN) |
| 4 | Ngày hết hạn | `warranty_end_date` → "Hết ngày dd/MM/yyyy"; NO_WARRANTY: "Không có" |
| 5 | Số ngày bảo hành | `warranty_days` → "365 ngày"; 0: "Không có" |
| 6 (sau đường đứt nét) | Mã hóa đơn | `invoice_code` **dạng chữ thường**, không bấm được, không biểu tượng điều hướng; có thể chọn nhấn giữ để sao chép |

**Không hiển thị**: giá bán, giá nhập, giá vốn, tồn kho, thanh toán, người lập (M6-D5), SKU, `invoice_id`. Không có liên kết hay hành động mở hóa đơn (AC-M6-71): không gọi `/pos/invoices/{id}`.

#### 3.2.4. Thẻ khách hàng

`AppSurfaceCard` có `AppAvatar` + tên (`titleMedium`) + SĐT đầy đủ (`bodyLarge`). `customer = null`: "Khách lẻ" + dòng phụ "Hóa đơn không lưu thông tin khách". `is_deleted = true`: tên và SĐT **vẫn hiện** kèm nhãn "Đã xóa" cạnh tên (AC-M6-66 ghi "(đã xóa)"; hiển thị chuẩn là nhãn "Đã xóa"). Không có hành động gọi/nhắn ở V1 (đề xuất P-4).

#### 3.2.5. Chia sẻ thông tin bảo hành (ảnh)

- Ở **thanh hành động đáy** (`AppBottomActionBar` [GIỮ]): **một nút** "Chia sẻ ảnh" (`FilledButton` cao 56dp, biểu tượng `Share`, rộng đầy) để chạm bằng ngón cái. Chia sẻ PDF không có trong V1 (BR-M6-22; đề xuất P-9).
- Có ở **mọi trạng thái**, kể cả RETURNED. Không bị vô hiệu theo thuê bao hết hạn (xuất dữ liệu vẫn được) và dùng được khi mất mạng nếu dữ liệu đã tải (vẽ cục bộ).
- Trạng thái nút: *rảnh* → *đang tạo* (vòng tiến trình trong nút, nhãn "Đang tạo ảnh…", vô hiệu để không bấm đôi) → mở bảng chia sẻ hệ thống → *rảnh*. Hủy bảng chia sẻ: về chi tiết, không lỗi (UC-M6-04 E2). Lỗi vẽ/lưu ảnh: Snackbar "Không tạo được ảnh" kèm hành động "Thử lại" (E1). Khi dữ liệu chưa tải xong: nút vô hiệu.
- **Nội dung ảnh** [MỚI] `WarrantyCardRenderer` + `WarrantySharer` trong `core/share/` (song song `ReceiptRenderer`/`ReceiptSharer`, **không sửa** chúng): khổ dọc, nền sáng cố định, dùng token bản sáng.
  - Đầu: **tên cửa hàng nếu ứng dụng đã có sẵn trong phiên/hồ sơ** (Q-M6-04); nếu không có thì bỏ dòng, **không gọi API mới** để lấy. Không SĐT/địa chỉ cửa hàng bắt buộc (chỉ in nếu đã có sẵn).
  - Tiêu đề "THÔNG TIN BẢO HÀNH". **Không** có chữ "hóa đơn điện tử", **không** chữ "phiếu sửa chữa"/"phiếu tiếp nhận".
  - Thân: tên sản phẩm, serial/IMEI, ngày mua, ngày hết hạn (hoặc "Không có hạn bảo hành"), số ngày bảo hành, **nhãn trạng thái bằng chữ + biểu tượng** (đúng năm trạng thái, RETURNED ghi "Đã trả hàng"), mã hóa đơn, **tên khách** (khách lẻ: "Khách lẻ"; khách đã xóa: tên, không nhãn thừa).
  - **Không có SĐT khách, giá bán, giá vốn, tồn kho, thanh toán** (AC-M6-67).
  - Chân: "Thông tin tại thời điểm chia sẻ." và dòng "Tình trạng tại ngày dd/MM/yyyy: Còn N ngày" (dùng `status`/`days_remaining` đã tải, không tính lại).
  - Tên tệp `bao-hanh-<serial làm sạch>.png` (chỉ `A-Z a-z 0-9 _ -`). Lưu cache qua `FileProvider`, dọn tệp cũ. Nếu dùng thư mục `warranty/` thì thêm `<cache-path name="warranty" path="warranty/" />` vào `file_paths.xml` [PHỤ THUỘC Dev]; dùng `receipts/` thì không cần.
  - Tiêu đề bảng chia sẻ: "Chia sẻ thông tin bảo hành".

#### 3.2.6. Dữ liệu từ danh sách và làm mới (UC-M6-03 A1)

W2 nhận `WarrantyItem` từ thẻ (qua kho trong bộ nhớ của ViewModel/repository, không qua tham số route ngoài `invoiceDetailId`) và **hiện ngay**, đồng thời gọi `GET /warranty/{invoice_detail_id}` để lấy trạng thái mới nhất; trong lúc chờ có thanh tiến trình mảnh dưới hero. Khi dữ liệu mới về: cập nhật tại chỗ (trạng thái đổi, ví dụ thành RETURNED, thì thẻ trạng thái đổi theo, không nháy). Không có dữ liệu sẵn (mở sau khi tiến trình bị thu hồi): khung xương.

#### 3.2.7. Bốn trạng thái của W2

| Trạng thái | Mô tả |
|---|---|
| **Đang tải** | Khung xương đúng khuôn: thẻ trạng thái (tile 56dp + 2 dòng), thẻ biên lai (6 hàng), thẻ khách (avatar + 2 dòng). Hero và Back hiện ngay; nút chia sẻ vô hiệu. `testTag = m6_detail_skeleton` |
| **Rỗng (404)** | `404 NOT_FOUND` (id sai, cửa hàng khác, hóa đơn chưa hoàn tất, dòng không serial) và `400` do `invoice_detail_id` không phải UUID: **quay về danh sách ngay** và hiện Snackbar "Không tìm thấy thiết bị" trên W1; danh sách W1 được tải lại. Nếu W2 mở độc lập (không có W1 trong ngăn xếp): `ArtEmptyState` "Không tìm thấy thiết bị" + CTA "Về danh sách". Không có "Thử lại" |
| **Lỗi** | Chưa có dữ liệu: `ArtErrorState` (Network/Server/Generic) + "Thử lại". Đã có dữ liệu từ thẻ mà làm mới lỗi: **giữ dữ liệu**, đánh dấu "Dữ liệu lúc hh:mm, có thể đã cũ" và Snackbar "Không cập nhật được" kèm "Thử lại" |
| **Thành công** | Hiện nội dung; chia sẻ xong không thông báo thừa |

#### 3.2.8. Mất mạng và thuê bao (W2)

Mất mạng: `OfflineBanner`; có dữ liệu từ thẻ thì vẫn xem và chia sẻ được (đánh dấu cũ); chưa có thì `ArtErrorState(Network)` + "Thử lại". Thuê bao hết hạn: không ảnh hưởng (4.5).

---

### 3.3. W3 — Quét camera (barcode/QR serial)

#### 3.3.1. Bố cục

```
+--------------------------------------------------+  nền đen toàn màn (sáng/tối)
| [<]                                      [đèn]   |  hai nút tròn 48dp trên scrim
|        ( Đưa mã vạch hoặc QR của serial          |  viên thuốc nền đen 55%, chữ trắng
|          vào khung )                             |
|            +--------------------+                |
|            |  khung quét 280x180|                |  ScanOverlay: 4 góc sáng, vạch quét
|            +--------------------+                |
|        [ Nhập tay ]                              |  nút viền 48dp
+--------------------------------------------------+
```

`CameraPreview` + `ScanOverlay` [GIỮ; SỬA `ScanOverlay`: giảm chuyển động thì vạch quét đứng yên ở giữa, thêm tham số màu góc]. Vùng an toàn: nút Back/đèn dưới `statusBarsPadding` (>= 8dp mép); "Nhập tay" trên `navigationBarsPadding` + 16dp.

#### 3.3.2. Vùng chạm và thứ tự focus

| Thành phần | Kích thước | Focus |
|---|---|---|
| Back | 48x48dp, nền tròn đen 45% | 1 |
| Đèn pin (chỉ khi `cameraInfo.hasFlashUnit()`) | 48x48dp; bật: nền `primary` | 2 |
| Khung quét | không tương tác | đọc "Vùng quét" |
| "Nhập tay" | cao 48-56dp, rộng >= 160dp | 3 |

#### 3.3.3. Đèn pin

Có (kho/ngăn kéo thiếu sáng), **chỉ khi máy có đèn flash**. Công tắc `Role.Switch`, nhãn "Bật/Tắt đèn pin", trạng thái bằng biểu tượng `FlashOn`/`FlashOff` + nền (không chỉ màu). Mặc định tắt; tự tắt khi rời màn.

#### 3.3.4. Quyền CAMERA

Xin **tại lúc dùng**: chạm nút quét ở W1 mở W3; W3 kiểm tra `checkSelfPermission`, chỉ xin khi chưa có. Không xin khi mở W1.

| Trạng thái quyền | Hiển thị |
|---|---|
| Đã cấp | Xem trước camera + khung quét |
| Chưa hỏi | Hộp thoại quyền hệ thống ngay khi vào W3; chờ: nền tối + "Đang chờ quyền camera…" |
| Từ chối (còn hỏi lại được) | `ArtEmptyState` (theo giao diện sáng/tối) biểu tượng `QrCodeScanner`: "Cần quyền camera để quét", "Cho phép camera để quét mã vạch serial. Bạn vẫn có thể nhập serial bằng tay." + nút chính "Cho phép", nút phụ "Nhập tay" |
| Từ chối vĩnh viễn | Cùng màn, nút chính "Mở cài đặt" (`ACTION_APPLICATION_DETAILS_SETTINGS`), nút phụ "Nhập tay", thêm dòng "Bật Quyền → Camera trong cài đặt ứng dụng." Quay lại từ cài đặt (`ON_RESUME`): kiểm tra lại, đã cấp thì tự vào chế độ quét |

"Nhập tay" (mọi trường hợp): về W1, **con trỏ trong ô tìm, mở bàn phím** (AC-M6-60: thông báo hiện, nhập tay và tìm vẫn dùng được).

#### 3.3.5. Kết quả quét

- `BarcodeAnalyzer` debounce 1000 ms [GIỮ]; W3 nhận **một mã rồi tạm dừng** bộ phân tích, trả giá trị **thô đã `trim`** về W1.
- Nhận mã: rung nhẹ (`Haptics`), bốn góc khung đổi màu thành công (`SuccessContentDark`, 250 ms; tức thì khi giảm chuyển động) → về W1.
- **W1 xử lý mã** (AC-M6-59): (a) mã hợp lệ (1..100 ký tự, không ký tự cấm): điền vào ô và **tìm ngay**, toast "Đã quét: <mã>"; (b) mã có ký tự điều khiển/bidi/vô hình hoặc dài hơn 100: **không tự gửi**; điền vào ô bản đã lọc ký tự cấm và cắt còn 100, hiện lỗi **dưới ô** `m6_err_scan_invalid` "Mã quét không hợp lệ hoặc quá dài. Kiểm tra lại hoặc nhập tay." (không treo, người dùng sửa rồi bấm Tìm). Nút quét ở W1 không bấm lặp khi W3 đang đóng.
- Quét nhiều mã trong một khung (hộp điện thoại in IMEI 1, IMEI 2, serial): V1 lấy mã mà bộ phân tích trả trước, hướng dẫn "Đưa mã vạch hoặc QR của serial vào khung" (tránh nhiều mã); bảng chọn mã là đề xuất P-5.
- Không tìm thấy trên máy chủ: W3 **không gọi API**; W1 hiện "Không tìm thấy máy với «mã»" + "Quét lại" (mở lại W3).

#### 3.3.6. Bốn trạng thái của W3

| Trạng thái | Mô tả |
|---|---|
| Đang tải | Khởi tạo camera: nền đen + vòng tiến trình trắng + "Đang mở camera…" |
| Rỗng | Tương ứng là *không có quyền* (3.3.4) |
| Lỗi | Camera không mở được/đang bị ứng dụng khác dùng: `ArtErrorState(Generic)` "Không mở được camera" + "Thử lại" + "Nhập tay" |
| Thành công | Rung + góc khung xanh + quay về W1 |

#### 3.3.7. Xoay và thu hồi tiến trình

Activity khai báo `configChanges` nên xoay không tạo lại; camera và khung quét gắn lại, đèn pin giữ trạng thái. Tiến trình bị thu hồi khi ở W3: quay lại thì kiểm tra quyền, mở lại camera; `q`, tab của W1 vẫn còn (4.7).

#### 3.3.8. Định dạng mã [PHỤ THUỘC Dev/Architect]

`BarcodeAnalyzer` hiện chỉ đọc EAN-13, EAN-8, CODE-128, QR, UPC-A. Nhãn serial/IMEI thường CODE-128 (đã có), nhưng nhiều nhãn dùng CODE-39, ITF, DATA_MATRIX. Yêu cầu: thêm tham số **có mặc định giữ hành vi cũ** `formats` cho `BarcodeAnalyzer`; M6 truyền thêm CODE-39, CODE-93, ITF, DATA_MATRIX. Cập nhật `AGENT_FRONTEND.md` 7.1 do Architect quyết.

---

## 4. Quy tắc dùng chung

### 4.1. Ràng buộc nhập (ô tìm kiếm) [ĐÃ CHỐT: DC-M6-7, BR-M6-08]

| Quy tắc | Chi tiết |
|---|---|
| Độ dài | `q` 1..100 ký tự sau khi cắt; **chặn gõ quá 100**; dán dài hơn thì cắt còn 100 + toast "Đã cắt còn 100 ký tự". Bộ đếm "95/100" chỉ khi >= 90 ký tự |
| Cắt khoảng trắng | Cắt đầu/cuối (kể cả khoảng trắng Unicode) khi **gửi**; ô vẫn hiển thị đúng chữ người gõ; khoảng trắng bên trong giữ nguyên |
| Ký tự cấm | Loại bỏ ngay khi gõ/dán: điều khiển `U+0000..U+001F`, `U+007F..U+009F`; bidi/vô hình `U+200B..U+200F`, `U+202A..U+202E`, `U+2066..U+2069`, `U+FEFF` (cùng bộ `backend/app/core/text.py`). Cho phép `-`, `_`, `.`, `/`, `%`, `'`, `"`, chữ có dấu |
| Rỗng/chỉ khoảng trắng | Nút Tìm mờ; phím Tìm không gửi |
| Bàn phím | Văn bản, viết hoa chữ cái, tắt tự sửa, hành động Tìm; SĐT gõ bằng hàng số; **không** tự đổi định dạng SĐT (máy chủ chuẩn hóa `0912…`, `+84…`, `84…`) |
| Nút xóa | Có, 48dp, giữ bàn phím |
| Khi nào gửi | Chỉ khi bấm Tìm/phím Tìm hoặc sau quét hợp lệ. **Hủy yêu cầu cũ** khi gửi mới; chỉ phản hồi mới nhất được áp dụng (AC-M6-64) |
| Khi sửa chữ sau khi có kết quả | Kết quả cũ giữ nguyên cho đến lần Tìm kế tiếp |
| Nhạy cảm | Không ghi `q`, serial, SĐT vào log |
| Sau lỗi nhập | Con trỏ về ô, chọn toàn bộ chữ |

### 4.2. Lỗi máy chủ và mạng: vị trí hiển thị

| Tình huống | W1 | W2 |
|---|---|---|
| **400 `VALIDATION_FAILED`** (`field = "q"`) | **Dưới ô tìm** (chữ `error` + viền ô), `m6_err_query_invalid`; con trỏ về ô; không có "Thử lại"; giữ danh sách hiện có | `invoice_detail_id` không phải UUID: như 404 (3.2.7) |
| 400 khác (`status`, `limit`, `cursor`) | Không do giao diện sinh ra; nếu gặp: lỗi chung có "Thử lại" | như W1 |
| **401** (`AUTH_TOKEN_*`) | Toàn cục: về đăng nhập kèm thông báo; không vòng lặp gọi lại | như W1 |
| 403 `AUTH_MUST_CHANGE_PASSWORD`, `AUTH_ACCOUNT_LOCKED` | Toàn cục (AGENT_FRONTEND 6.4) | như W1 |
| **403 `PERMISSION_DENIED`** | "Bạn không có quyền tra cứu bảo hành", **không** "Thử lại"; làm mới `permissions`; thay vùng nội dung bằng `ArtErrorState(Generic)` + nút "Về menu" | như W1 |
| 403 `SUBSCRIPTION_READ_ONLY`, `ENTITLEMENT_REQUIRED`, `QUOTA_EXCEEDED` | Không bao giờ trả từ M6; nếu gặp: coi lỗi chung, không chặn màn | như W1 |
| **404 `NOT_FOUND`** | Không dùng ở danh sách/tìm kiếm (tìm không thấy là `200` rỗng) | Quay về danh sách + Snackbar (3.2.7) |
| **429 `RATE_LIMITED`** | Snackbar "Bạn thao tác quá nhanh, thử lại sau giây lát"; giữ kết quả | như W1 |
| **5xx**, hết thời gian | Trang đầu: `ArtErrorState(Server)` + "Thử lại" (giữ `q`, tab); có dữ liệu: dòng "Không tải được. Thử lại" (trang kế). Không hiện chuỗi kỹ thuật (AC-M6-63) | `ArtErrorState(Server)` hoặc giữ dữ liệu cũ + Snackbar "Thử lại" |
| **Mất mạng** | 3.1.8 | 3.2.8 |
| Thuê bao hết hạn | Không làm gì khác (4.5) | như W1 |

Lỗi hiện **đúng chỗ**: lỗi nhập dưới ô, lỗi tải trang đầu là khối lỗi, lỗi nhẹ là Snackbar. M6 không dùng hộp thoại chắn.

### 4.3. Bố cục chung

- Vùng an toàn: `AppScreenScaffold(drawBehindStatusBar = true)`; nội dung tôn trọng `navigationBars` và `imePadding`.
- Lề ngang >= 16dp; giữa khối 12-16dp.
- Vùng chạm >= 48dp: nút, tab, chip (vùng chạm thật, `PillChip` [GIỮ] đã sửa), thẻ thiết bị, nút xóa/quét/Tìm, hành động chia sẻ.
- Tiêu đề >= 20sp; nội dung 15-17sp; nhãn phụ >= 12sp; không `labelSmall`.

### 4.4. Thứ tự focus

- **W1**: Back → ô tìm → nút xóa (nếu có chữ) → nút quét → nút Tìm → [lỗi/gợi ý dưới ô, không focus] → (duyệt) 3 tab → chip Đã trả → chip Không có hạn → tiêu đề kết quả → tiêu đề khách/hóa đơn → từng thẻ → hàng "Thử lại".
- **W2**: Back → thẻ trạng thái (nhóm đọc, `heading`) → các hàng biên lai (đọc theo cặp nhãn-giá trị; mã hóa đơn chỉ đọc) → thẻ khách → Chia sẻ ảnh.
- **W3**: Back → Đèn pin → Nhập tay.
- Mở W1 từ menu: **không** tự đưa con trỏ vào ô (bàn phím che danh sách). Chỉ đưa con trỏ vào ô khi: "Nhập tay" từ W3, CTA "Tìm bằng serial", người dùng chạm.

### 4.5. Thuê bao hết hạn [ĐÃ CHỐT: BR-M6-18]

`EXPIRED`/`CANCELLED`: M6 **dùng bình thường** (tra cứu, quét, chi tiết, chia sẻ đều chạy). Không biểu ngữ riêng của M6 (không có thao tác ghi để khóa); không vô hiệu nút nào. Biểu ngữ thuê bao toàn cục (nếu có) không bị M6 tắt.

### 4.6. Dữ liệu không hiển thị (M6-D5, BR-M6-17)

Không hiển thị ở W1, W2, ảnh chia sẻ: giá nhập, giá vốn, giá bán, tồn kho, phương thức/số tiền/tài khoản thanh toán, mã giao dịch, người lập/thu ngân, SKU, `invoice_id`. M6 không dùng `MoneyText`. DTO/UiState **chỉ mang** các trường của `WarrantyItem` (spec 6.5); bỏ qua mọi trường thừa để không rò rỉ vào ảnh hay log.

### 4.7. Xoay, thu hồi tiến trình, giữ trạng thái

| Tình huống | Hành vi |
|---|---|
| Xoay (activity giữ `configChanges`) | Không tạo lại; **giữ `q`, tab/chip, kết quả đã tải, vị trí cuộn**; ô tìm giữ chữ, con trỏ, vùng chọn; W2 giữ cuộn và trạng thái đang tạo ảnh; W3 gắn lại camera, giữ đèn pin (AC-M6-69) |
| Ngang | Một cột; hero rút gọn; nội dung tối đa 640dp, căn giữa; thanh đáy W2 ở đáy |
| Thu hồi tiến trình | `SavedStateHandle` lưu `q` (<= 100 ký tự) và tab/chip; `invoiceDetailId` trong route. Khôi phục: tự chạy lại truy vấn (khung xương rồi kết quả). **Không** lưu danh sách (có SĐT khách) vào Bundle. Vị trí cuộn không bắt buộc |
| Khóa ứng dụng (nền > 5 phút) | Theo cơ chế chung; mở khóa trở lại đúng trạng thái |
| Đổi ngày VN khi ở nền | Tải lại khi `ON_RESUME` (3.1.9) |

### 4.8. Chế độ sáng/tối, font 130% / 200%, màn 360dp

| Hạng mục | Quy tắc |
|---|---|
| Tối | Hero teal giữ nguyên; thẻ `surfaceContainer`/`raised` = `surfaceContainerHigh`, không viền, không bóng; nền tonal bản tối (2.3); chữ không dùng `SemanticSuccess/Warning/Info` thô; W3 luôn nền đen; ảnh chia sẻ **luôn bản sáng** |
| Font 130% | Huy hiệu xuống dòng riêng; `DetailRow` xếp dọc; nút Tìm xuống dưới ô; tên tối đa 3 dòng; nhãn tab tối đa 2 dòng, bỏ biểu tượng tab |
| Font 200% | Tile lên đầu thẻ; chip phụ xuống dòng; không cố định chiều cao (`heightIn(min)`); không cắt "…" serial, số ngày, ngày hết hạn, nhãn trạng thái; ô tìm cao hơn nhưng nút 48dp; tiêu đề hero 2 dòng |
| Màn 360dp | Ô tìm khoảng 256dp (cạnh nút Tìm 64dp); placeholder cắt "…" chấp nhận được; tab chia đều khoảng 104dp, nhãn 2 dòng; nút chia sẻ rộng đầy |
| Màn nhỏ 360x640dp | Hero + ô tìm + tab tối đa khoảng 230dp để còn thấy >= 1,5 thẻ; chưa đủ thì bỏ dòng gợi ý nhập |

### 4.9. Trình đọc màn hình

- **Thẻ thiết bị**: nút gộp (`mergeDescendants`, `Role.Button`, `onClickLabel` "Xem chi tiết bảo hành") đọc **một câu**: "<Tên sản phẩm>, serial <serial>, <nhãn trạng thái>, <còn N ngày | quá hạn N ngày | hết hạn hôm nay | đã trả hàng | không có hạn bảo hành>, hết hạn ngày <…>, mua ngày <…>, khách <tên>[, đã xóa], số điện thoại <nhóm chữ số>". Biểu tượng/tile `contentDescription = null`. Khóa `m6_cd_device_card`.
- **Huy hiệu**: nhãn chữ; ở W2 đọc "Trạng thái: Còn bảo hành".
- **Nút quét**: "Quét mã vạch hoặc QR của serial". Nút xóa: "Xóa từ khóa". Nút Tìm: "Tìm" (+ trạng thái đang tìm). Đèn pin: "Bật/Tắt đèn pin".
- **Khung quét**: "Vùng quét. Đưa mã vạch vào giữa khung" (một lần); nhận mã: `liveRegion` "Đã quét <mã>".
- **Tóm tắt kết quả** và **tiêu đề "n máy"**: `liveRegion = Polite`.
- **Heading**: tiêu đề hero, nhãn thẻ trạng thái, "Thông tin thiết bị", "Khách hàng", tiêu đề nhóm.
- Tab/chip: `selected` được đọc ("Còn bảo hành, đã chọn, tab 1 trên 3"). Khách đã xóa: đọc "đã xóa".

### 4.10. Chuyển động

Giảm chuyển động (`rememberReduceMotion`): tắt `entrance()` và `pressScale`; chỉ báo trượt của tab chuyển tức thì; vạch quét đứng yên; đổi màu khung quét tức thì; shimmer thành khối tĩnh alpha cố định; kéo-để-làm-mới dùng hiệu ứng mặc định hệ thống. Còn lại 100-450 ms.

---

## 5. Vùng chạm và thứ tự tab (tổng hợp)

| Màn | Thành phần | Kích thước |
|---|---|---|
| W1 | Back | 48x48dp |
| W1 | Ô tìm | cao >= 56dp |
| W1 | Nút xóa / quét | 48x48dp mỗi nút |
| W1 | Nút Tìm | cao 48dp, rộng >= 64dp |
| W1 | Tab trạng thái | mỗi ô cao >= 48dp, rộng khoảng 104dp |
| W1 | Chip phụ | vùng chạm >= 48dp |
| W1 | Thẻ thiết bị | cả thẻ, cao >= 88dp |
| W1 | "Thử lại" cuối danh sách, CTA rỗng | cao 48dp |
| W2 | Back | 48x48dp |
| W2 | Chia sẻ ảnh | cao 56dp, rộng đầy |
| W3 | Back, Đèn pin | 48x48dp |
| W3 | Nhập tay / Cho phép / Mở cài đặt | cao 48-56dp |

---

## 6. Ánh xạ với AC (m6-spec), BR và UI-xx

| Thành phần/hành vi | AC-M6 | BR-M6 / UI (AGENT_FRONTEND 11.2) |
|---|---|---|
| Đường vào Thêm → hàng đầu nhóm Tiện ích; không tab thanh dưới; ẩn theo `sale.create` | 54 | BR-20; UI-06, UI-07 (chỉnh theo DC-M6-6) |
| Back W1 → Thêm; W2 → W1 giữ `q`/tab/cuộn | 55 | BR-20 |
| Mở lần đầu: tab "Còn bảo hành", `status=ACTIVE&limit=50`, tiến trình | 56 | BR-13, 14 |
| Nhãn tab + chip trạng thái bằng chữ; RETURNED/NO_WARRANTY kiểu riêng; tương phản >= 4,5:1 | 57 | M6-R1; UI-16 (nhãn chữ kèm màu) |
| Ô rỗng: nút Tìm mờ; 100 ký tự | 58 | BR-08 |
| Quét camera; mã có ký tự điều khiển báo lỗi dưới ô; từ chối quyền | 59, 60 | UI-03 (debounce 1000 ms); AGENT_FRONTEND 7.1 |
| Rỗng từng tab; không tìm thấy | 61 | BR-09..11 |
| Mất mạng/5xx: lỗi + "Thử lại"; trang kế | 62, 63 | BR-21; UI-01 (phần tương ứng) |
| Chỉ kết quả của yêu cầu mới nhất | 64 | — |
| Cuộn phân trang cursor | 34, 38, 65 | BR-14 |
| Chi tiết: nhãn, "Còn N ngày"/"Hết hạn hôm nay"/"Quá hạn N ngày"; "Khách lẻ"; khách đã xóa; không nút sửa chữa | 39..44, 66 | BR-04..07, 16 |
| Chia sẻ ảnh (không SĐT, không giá) | 67 | BR-22; UI-13 |
| Tải lại khi đổi ngày VN | 68 | BR-21 |
| Xoay/thu hồi tiến trình giữ `q`, tab | 69 | UI-18 (tinh thần) |
| 401, 403 giữa chừng | 70, 46, 47 | UI-10; AGENT_FRONTEND 6.4 |
| Không liên kết hóa đơn; không gọi `/pos/invoices/{id}` | 71, 19 | DC-M6-1 |
| Thuê bao hết hạn dùng bình thường | 49 | BR-18; UI-09 |
| Không giá nhập/giá vốn/tồn kho; không nút ghi nợ, không đồng bộ | 45 | BR-17; UI-05, UI-16, UI-21 (tinh thần) |
| Kết quả tìm nhiều thiết bị, nhóm theo khách, khách đã xóa, `match_type` | 05..10, 43, 44 | BR-10, 12, 16, 19 |

---

## 7. Chuỗi cần có (`res/values/strings_m6.xml`, tiền tố `m6_`)

| Khóa | Nội dung |
|---|---|
| `m6_more_title` | Tra cứu bảo hành |
| `m6_more_desc` | Tìm theo serial, SĐT hoặc mã hóa đơn |
| `m6_title` | Tra cứu bảo hành |
| `m6_subtitle` | Serial/IMEI, số điện thoại hoặc mã hóa đơn |
| `m6_search_hint` | Serial, số điện thoại hoặc mã hóa đơn |
| `m6_search_tip` | Khớp chính xác, không phân biệt hoa thường. Ví dụ: SN-889922, 0912345678, HD-20261028-0001. |
| `m6_search_btn` | Tìm |
| `m6_search_btn_cd` | Tìm kiếm |
| `m6_search_clear_cd` | Xóa từ khóa |
| `m6_scan_cd` | Quét mã vạch hoặc QR của serial |
| `m6_input_trimmed` | Đã cắt còn 100 ký tự |
| `m6_input_counter` | %1$d/100 |
| `m6_tab_active` | Còn bảo hành |
| `m6_tab_expiring` | Sắp hết hạn |
| `m6_tab_expired` | Hết bảo hành |
| `m6_filter_returned` | Đã trả hàng |
| `m6_filter_no_warranty` | Không có hạn bảo hành |
| `m6_total_count` | %1$d máy |
| `m6_status_active` | Còn bảo hành |
| `m6_status_expiring` | Sắp hết hạn |
| `m6_status_expired` | Hết bảo hành |
| `m6_status_returned` | Đã trả hàng |
| `m6_status_no_warranty` | Không có hạn bảo hành |
| `m6_days_left` | Còn %1$d ngày |
| `m6_days_left_one` | Còn 1 ngày |
| `m6_days_left_today` | Hết hạn hôm nay |
| `m6_days_overdue` | Quá hạn %1$d ngày |
| `m6_card_serial` | Serial %1$s |
| `m6_card_dates` | Mua %1$s · Hết hạn %2$s |
| `m6_card_dates_returned` | Mua %1$s · Hạn ban đầu %2$s |
| `m6_card_bought` | Mua %1$s |
| `m6_card_customer` | %1$s · %2$s |
| `m6_customer_walkin` | Khách lẻ |
| `m6_customer_no_phone` | Chưa có SĐT |
| `m6_customer_deleted` | Đã xóa |
| `m6_match_serial` | Serial |
| `m6_match_invoice` | Mã hóa đơn |
| `m6_match_phone` | SĐT |
| `m6_cd_device_card` | %1$s, serial %2$s, %3$s, %4$s, hết hạn ngày %5$s, mua ngày %6$s, khách %7$s, số điện thoại %8$s |
| `m6_cd_customer_deleted` | đã xóa |
| `m6_cd_open_detail` | Xem chi tiết bảo hành |
| `m6_result_summary` | %1$d máy khớp «%2$s» |
| `m6_result_mix` | %1$d còn bảo hành · %2$d hết bảo hành |
| `m6_group_count` | %1$d máy |
| `m6_group_last_purchase` | Mua gần nhất %1$s |
| `m6_group_invoice` | Hóa đơn %1$s · %2$s · %3$d máy |
| `m6_stale_at` | Dữ liệu lúc %1$s, có thể đã cũ |
| `m6_empty_active_title` | Chưa có máy nào còn bảo hành |
| `m6_empty_expiring_title` | Không có máy nào sắp hết hạn trong 30 ngày tới |
| `m6_empty_expired_title` | Chưa có máy nào hết bảo hành |
| `m6_empty_returned_title` | Chưa có máy nào đã trả |
| `m6_empty_none_title` | Chưa có máy nào không có hạn bảo hành |
| `m6_empty_cta_search` | Tìm bằng serial |
| `m6_empty_search_title` | Không tìm thấy máy với «%1$s» |
| `m6_empty_search_tip` | Kiểm tra các ký tự dễ nhầm như 0 và O, 1 và I. Chỉ hiện máy của hóa đơn đã hoàn tất. Thử quét lại mã vạch trên máy hoặc hộp. |
| `m6_empty_cta_rescan` | Quét lại |
| `m6_empty_cta_clear` | Xóa tìm kiếm |
| `m6_error_title` | Không tải được |
| `m6_error_network_title` | Không có kết nối |
| `m6_error_retry` | Thử lại |
| `m6_error_load_more` | Không tải được. Thử lại |
| `m6_err_query_invalid` | Từ khóa không hợp lệ. Kiểm tra lại serial, SĐT hoặc mã hóa đơn. |
| `m6_err_scan_invalid` | Mã quét không hợp lệ hoặc quá dài. Kiểm tra lại hoặc nhập tay. |
| `m6_err_offline_search` | Không có mạng. Kết nối lại để tìm. |
| `m6_err_permission` | Bạn không có quyền tra cứu bảo hành |
| `m6_err_rate_limited` | Bạn thao tác quá nhanh, thử lại sau giây lát |
| `m6_err_back_to_menu` | Về menu |
| `m6_offline_banner` | Cần có mạng để tra cứu bảo hành |
| `m6_scanned_toast` | Đã quét: %1$s |
| `m6_detail_title` | Chi tiết bảo hành |
| `m6_detail_status_cd` | Trạng thái: %1$s |
| `m6_detail_expiry_label` | Hạn bảo hành |
| `m6_detail_expiry_value` | Hết ngày %1$s |
| `m6_detail_expired_since` | Hết hạn từ %1$s |
| `m6_detail_expiring_note` | Sắp hết hạn bảo hành |
| `m6_detail_returned_note` | Không còn được bảo hành |
| `m6_detail_returned_original` | Hạn bảo hành ban đầu: hết ngày %1$s |
| `m6_detail_section_device` | Thông tin thiết bị |
| `m6_detail_product` | Sản phẩm |
| `m6_detail_combo` | Thuộc combo: %1$s |
| `m6_detail_serial` | Serial/IMEI |
| `m6_detail_bought` | Ngày mua |
| `m6_detail_expires` | Ngày hết hạn |
| `m6_detail_warranty_days` | Số ngày bảo hành |
| `m6_detail_days_value` | %1$d ngày |
| `m6_detail_none` | Không có |
| `m6_detail_invoice` | Mã hóa đơn |
| `m6_detail_section_customer` | Khách hàng |
| `m6_detail_walkin_note` | Hóa đơn không lưu thông tin khách |
| `m6_detail_today_note` | Trạng thái tính theo ngày hôm nay (giờ Việt Nam). |
| `m6_detail_not_found` | Không tìm thấy thiết bị |
| `m6_detail_back_to_list` | Về danh sách |
| `m6_detail_refresh_failed` | Không cập nhật được |
| `m6_share_image` | Chia sẻ ảnh |
| `m6_share_creating` | Đang tạo ảnh… |
| `m6_share_failed` | Không tạo được ảnh |
| `m6_share_chooser_title` | Chia sẻ thông tin bảo hành |
| `m6_share_card_title` | THÔNG TIN BẢO HÀNH |
| `m6_share_status_as_of` | Tình trạng tại ngày %1$s: %2$s |
| `m6_share_footer` | Thông tin tại thời điểm chia sẻ. |
| `m6_scan_title` | Quét serial |
| `m6_scan_hint` | Đưa mã vạch hoặc QR của serial vào khung |
| `m6_scan_frame_cd` | Vùng quét. Đưa mã vạch vào giữa khung |
| `m6_scan_opening` | Đang mở camera… |
| `m6_scan_manual` | Nhập tay |
| `m6_scan_torch_on_cd` | Bật đèn pin |
| `m6_scan_torch_off_cd` | Tắt đèn pin |
| `m6_scan_perm_title` | Cần quyền camera để quét |
| `m6_scan_perm_message` | Cho phép camera để quét mã vạch serial. Bạn vẫn có thể nhập serial bằng tay. |
| `m6_scan_perm_grant` | Cho phép |
| `m6_scan_perm_denied_forever` | Bật Quyền → Camera trong cài đặt ứng dụng. |
| `m6_scan_perm_settings` | Mở cài đặt |
| `m6_scan_camera_error` | Không mở được camera |

Đã bỏ so với 1.0: `m6_tab_count`, `m6_returned_on`, `m6_detail_view_return`, `m6_detail_invoice_cd`, `m6_share_pdf`, `m6_share_creating_pdf`, `m6_scan_invalid`. Không chuỗi cứng; không có chữ "hóa đơn điện tử", "ghi nợ", "đồng bộ số dư".

---

## 8. Danh sách thành phần: dùng lại và mới

### 8.1. Dùng lại [GIỮ]

`AppScreenScaffold`, `AppHero`, `AppHeroTopBar`, `AppHeroSearchHeader`; `AppSurfaceCard`, `AppIconTile`; `AppSegmentedControl`; `PillChip` (`ui/feature/products/components`, internal; chuyển lên `ui/common` nếu Dev thấy cần); `ReceiptCard`, `DetailRow`, `DashedDivider`; `ArtEmptyState`, `EmptyArt`, `ArtErrorState`, `ErrorKind`; `Shimmer`/`SkeletonScope`/`ShimmerBlock`; `OfflineBanner`, `rememberIsOnline`; `AppToast`/`AppToastHost`, `rememberSnackMessage`; `AppAvatar`; `AppBottomActionBar`, `AppPrimaryButton`; `entrance()`, `rememberReduceMotion`, `Haptics`, `KeyboardDismiss`; `CameraPreview`, `ScanOverlay` (đề nghị chuyển lên `core/hardware/camera` hoặc `ui/common` để M2, M5, M6, M8 dùng chung); `BarcodeAnalyzer`; `ReceiptSharer` (mẫu), FileProvider.

### 8.2. Sửa nhỏ [SỬA] (chỉ thêm tham số có mặc định)

| Thành phần | Thay đổi |
|---|---|
| `AppHeroSearchBar` / `AppHeroSearchHeader` | Thêm `onScan`, `scanDescription`, `keyboardOptions`, `onSearch`, bộ lọc ký tự cấm, chọn toàn bộ khi chạm, nút Tìm (`searchButtonEnabled`, `searchLoading`) |
| `AppSegmentedControl` | `selected: T?` (null = không ô nào sáng) |
| `ScanOverlay` | Vạch quét đứng yên khi giảm chuyển động; tham số màu góc |
| `BarcodeAnalyzer` | Tham số `formats` (mặc định giữ danh sách cũ) |
| `MoreMenuEntries.rememberToolEntries` | Nhãn hàng `m6_more_title`, mô tả `m6_more_desc`, chuyển lên đầu nhóm |
| `DashboardContract`/`DashboardScreen` | Bỏ `Warranty` khỏi `MORE_SUB_ROUTES` và nhánh `when`; `onNavigateToWarranty` mở route riêng |
| `AppNavGraph`, `ScreenDestination` | Thêm `warranty` (route riêng), `warranty_detail/{invoiceDetailId}`, `warranty_scan` |
| `file_paths.xml` | Thêm `warranty/` nếu dùng thư mục mới |

### 8.3. Mới [MỚI]

| Tên | Vị trí | Mô tả |
|---|---|---|
| `WarrantyStatusBadge` | `ui/feature/warranty/components/` | Huy hiệu 5 trạng thái, dùng `warrantyTone` |
| `WarrantyDeviceCard` | `ui/feature/warranty/components/` | Thẻ thiết bị (3.1.4) |
| `WarrantyCustomerHeader`, `WarrantyInvoiceHeader` | `ui/feature/warranty/components/` | Tiêu đề nhóm khi tìm theo SĐT/mã hóa đơn |
| `WarrantyStatusCard` | `ui/feature/warranty/detail/components/` | Thẻ trạng thái nổi bật (3.2.2) |
| `WarrantyEmptyMessages` | `ui/feature/warranty/components/` | Chọn thông điệp rỗng theo tab |
| `WarrantyScreen` (W1), `WarrantyDetailScreen` (W2), `WarrantyScanScreen` (W3) + `UiState`/`UiEvent`/`UiEffect`/`ViewModel` | `ui/feature/warranty/...` | Mẫu UDF AGENT_FRONTEND mục 9 |
| `WarrantyCardRenderer`, `WarrantySharer` | `core/share/` | Dựng ảnh thông tin bảo hành |
| `InfoContentLight/Dark`, `infoContent()`, `WarrantyKind`, `WarrantyTone`, `warrantyTone()` | `ui/theme/` | Mục 2.3 |
| `WarrantyItem`, `WarrantyStatus`, `WarrantyMatchType`, `WarrantyRepository` (chỉ đọc), DTO Moshi `snake_case` | `domain/`, `data/` | Trường theo spec 6.5; không Room |

---

## 9. Phụ thuộc cho Dev

1. **Backend M6** chưa có (`/warranty/search`, `/warranty`, `/warranty/{invoice_detail_id}` theo m6-spec mục 6). Ứng dụng đọc `data.items[]`, `data.next_cursor`, `data.total`; `status`, `days_remaining`, `match_type`, `customer{id,name,phone,is_deleted}`, `invoice_code`, `sold_at`, `warranty_days`, `warranty_end_date`, `line_type`, `combo_parent_product_name`, `serial`, `product_name`.
2. **Điều hướng**: tách `warranty` khỏi Dashboard (1.3); truyền mã quét bằng `savedStateHandle`.
3. **Camera**: CameraX + ML Kit đã khai báo; quyền `CAMERA` đã có trong manifest; `formats` cho `BarcodeAnalyzer` (3.3.8).
4. **Chia sẻ**: `WarrantyCardRenderer`/`WarrantySharer`, `FileProvider` (`file_paths.xml`); tên cửa hàng chỉ lấy từ dữ liệu đã có sẵn trong phiên (không thêm API).
5. **Giờ VN**: chỉ để **hiển thị** ngày (`sold_at`, `warranty_end_date` ISO UTC → ngày `Asia/Ho_Chi_Minh`) và để phát hiện **ngày VN đổi** khi `ON_RESUME`. **Không** tự tính trạng thái hay số ngày còn lại.
6. **Compose**: Material 3 1.3 (BOM 2024.09.00) có `PullToRefreshBox`, `stickyHeader` (`@OptIn(ExperimentalFoundationApi)`), `FlowRow` (`@OptIn(ExperimentalLayoutApi)`). Không thêm thư viện.
7. **Kiểm thử**: unit test đo tương phản token; test định dạng dòng phụ theo `days_remaining` (biên 31, 30, 1, 0, −1); test làm sạch/cắt chuỗi `q` (ký tự cấm, 100/101); test chọn tiêu đề nhóm khách (một khách / nhiều khách / khách đã xóa); test "chỉ áp dụng phản hồi mới nhất".

---

## 10. Kịch bản QA giao diện (UI-M6-xx)

| Mã | Màn | Kịch bản | Hành vi kỳ vọng | AC-M6 |
|---|---|---|---|---|
| UI-M6-01 | Nav | ADMIN, MANAGER, STAFF: Thêm → "Tra cứu bảo hành" | Hàng là **hàng đầu** nhóm Tiện ích; vào W1 trong 2 chạm; thanh dưới không có Bảo hành; nhãn đúng "Tra cứu bảo hành" | 54 |
| UI-M6-02 | Nav | Người dùng không có `sale.create` | Hàng ẩn; vào route trực tiếp thì máy chủ `403` và hiện thông báo | 54, 47 |
| UI-M6-03 | Nav | Back từ W1; Back từ W2 | W1 → menu Thêm; W2 → W1 giữ `q`, tab, vị trí cuộn | 55 |
| UI-M6-04 | W1 | Mở W1 lần đầu | Hero, ô tìm "Serial, số điện thoại hoặc mã hóa đơn", nút quét, nút Tìm **mờ**, ba tab (Còn bảo hành chọn sẵn), khung xương trong lúc tải, không tự bật bàn phím | 56, 58 |
| UI-M6-05 | W1 | Tìm `SN-889922` | Một thẻ: sản phẩm, ngày mua, hết hạn = bán + số ngày BH (giờ VN), khách, nhãn "Còn bảo hành" | 01 |
| UI-M6-06 | W1 | Tìm `sn-889922`, ` SN-889922 ` | Cùng kết quả; serial hiện vẫn `SN-889922` | 02 |
| UI-M6-07 | W1 | Tìm bằng SĐT (`0912345678`, `+84 912 345 678`) khách có 3 máy | Tiêu đề khách + 3 thẻ không lặp dòng khách; mới nhất trước; "N máy" từ `total` | 05, 06 |
| UI-M6-08 | W1 | Tìm SĐT mà khách cũ đã xóa và khách mới cùng số | Không gộp tiêu đề; mỗi thẻ có dòng khách; khách đã xóa có nhãn "Đã xóa" | 43 |
| UI-M6-09 | W1 | Tìm bằng mã hóa đơn nhiều serial | Tiêu đề hóa đơn (chữ thường) + các thẻ | 07 |
| UI-M6-10 | W1 | Chuỗi mơ hồ khớp serial và SĐT | Danh sách phẳng, mỗi thẻ có chip "Serial"/"SĐT" | 08 |
| UI-M6-11 | W1 | Cùng serial bán lại sau khi trả; hai sản phẩm cùng serial | Nhiều thẻ, mới nhất trước; bản cũ "Đã trả hàng" | 09, 10 |
| UI-M6-12 | W1 | Máy còn 31 / 30 / 20 / 0 / quá hạn 5 ngày | "Còn bảo hành" (xanh); "Sắp hết hạn" "Còn 30 ngày"; "Còn 20 ngày"; "Hết hạn hôm nay" (Sắp hết hạn); "Hết bảo hành" xám "Quá hạn 5 ngày"; đúng tab | 22..24 |
| UI-M6-13 | W1 | Máy đã trả ở M8 | "Đã trả hàng" (xanh dương, có viền); không có ở ba tab; xem được khi tìm và ở chip "Đã trả hàng" | 26, 27 |
| UI-M6-14 | W1 | Chip "Không có hạn bảo hành" | Danh sách `warranty_days = 0`; huy hiệu viền "Không có hạn bảo hành"; tab bị bỏ chọn | 28 |
| UI-M6-15 | W1 | Tìm `NOPE-000` | Rỗng "Không tìm thấy máy với «NOPE-000»" + gợi ý + "Quét lại" + "Xóa tìm kiếm"; không "Thử lại" | 04, 61 |
| UI-M6-16 | W1 | Gõ/dán > 100 ký tự | Ô giữ 100; dán thì toast cắt; bộ đếm từ 90 ký tự | 58 |
| UI-M6-17 | W1 | Dán chuỗi có xuống dòng, tab, `U+202E`, `U+200B`, `U+FEFF` | Ký tự cấm bị loại ngay; chuỗi gửi đã cắt khoảng trắng | 13 (phía ứng dụng) |
| UI-M6-18 | W1 | Ô rỗng/chỉ khoảng trắng; gõ dở không bấm Tìm | Nút Tìm mờ; phím Tìm không gửi; gõ không tự tìm; chỉ gửi khi bấm Tìm/phím Tìm | 58 |
| UI-M6-19 | W1 | Chạm ô đã có chữ; nút xóa | Chọn toàn bộ chữ; xóa giữ bàn phím và con trỏ, về chế độ duyệt (giữ tab) | 58 |
| UI-M6-20 | W1 | Bấm Tìm `A` rồi ngay `B` | Chỉ kết quả `B`; nút Tìm có tiến trình, không gửi lặp | 64 |
| UI-M6-21 | W1 | Đổi tab / chọn chip | Hủy yêu cầu cũ, khung xương (không hiện dữ liệu cũ), thứ tự mới nhất trước; cuộn từng tab được nhớ | 56, 20 |
| UI-M6-22 | W1 | Danh sách 120 dòng, cuộn | Trang 50/50/20; một yêu cầu mỗi trang tại mục thứ 5 từ cuối; không trùng; dừng khi `next_cursor = null`; cũng áp dụng cho kết quả tìm 120 dòng | 34, 38, 65 |
| UI-M6-23 | W1 | Lỗi trang kế | Giữ các thẻ; dòng "Không tải được. Thử lại"; bấm tải đúng trang kế, không trùng | 62 |
| UI-M6-24 | W1 | Lỗi 5xx/mạng ở trang đầu (bấm Tìm hoặc đổi tab) | Khối lỗi + "Thử lại", giữ `q`, tab; có mạng + "Thử lại" gửi lại đúng yêu cầu; không chuỗi kỹ thuật | 62, 63 |
| UI-M6-25 | W1 | Mất mạng khi đã có kết quả | `OfflineBanner`; kết quả giữ nhưng nhãn "Dữ liệu lúc hh:mm, có thể đã cũ"; bấm Tìm báo dưới ô, không gửi; có mạng lại không tự gửi | 62 |
| UI-M6-26 | W1 | 400 cho `q` | Lỗi dưới ô tìm, con trỏ về ô, không "Thử lại" | 13 |
| UI-M6-27 | W1 | 401; 403 `PERMISSION_DENIED`; 429 | Về đăng nhập, không vòng lặp; "Bạn không có quyền tra cứu bảo hành" không "Thử lại"; Snackbar "thao tác quá nhanh" | 70 |
| UI-M6-28 | W1 | Kéo để làm mới | Tải lại trang đầu chế độ hiện tại | 56 |
| UI-M6-29 | W1 | Qua 00:00 giờ VN khi app ở nền (tab Sắp hết hạn) | `ON_RESUME` tải lại trang đầu; máy hết hạn hôm qua rời tab | 68 |
| UI-M6-30 | W2 | Chạm thẻ | Hiện ngay dữ liệu thẻ + tiến trình mảnh, rồi cập nhật; thẻ trạng thái (nhãn + dòng lớn + ngày hết hạn), biên lai, khách; không giá/tồn/thanh toán/người lập | 39, 66 |
| UI-M6-31 | W2 | Trạng thái RETURNED | "Đã trả hàng", "Không còn được bảo hành", hạn ban đầu mờ; **không** ngày trả, **không** mã phiếu trả, **không** liên kết | 26, 71 |
| UI-M6-32 | W2 | Mã hóa đơn | Chữ thường, không bấm, không điều hướng; không có lần gọi `/pos/invoices/{id}` (STAFF xem máy người khác) | 71, 19 |
| UI-M6-33 | W2 | Khách lẻ; khách đã xóa; combo con | "Khách lẻ" + ghi chú; tên + SĐT + nhãn "Đã xóa"; "Thuộc combo: …" | 41, 42, 66 |
| UI-M6-34 | W2 | Thuê bao `EXPIRED` | Tra cứu, chi tiết, quét, chia sẻ đều dùng bình thường; không biểu ngữ riêng, không nút bị khóa; không nút "Sửa chữa", "Tiếp nhận" | 49, 66 |
| UI-M6-35 | W2 | Chia sẻ ảnh (mọi trạng thái, gồm RETURNED) | Nút vào "Đang tạo ảnh…" (không bấm đôi) → bảng chia sẻ; ảnh có tên sản phẩm, serial, ngày mua, ngày hết hạn (hoặc "Không có hạn bảo hành"), nhãn trạng thái, mã hóa đơn, tên khách (+ tên cửa hàng nếu có); **không** SĐT, giá, tồn, thanh toán, chữ "hóa đơn điện tử" | 67 |
| UI-M6-36 | W2 | Hủy bảng chia sẻ; lỗi tạo ảnh | Về chi tiết không lỗi; Snackbar "Không tạo được ảnh" + "Thử lại" | 67 |
| UI-M6-37 | W2 | 404 | Quay về W1, Snackbar "Không tìm thấy thiết bị", danh sách tải lại; W2 độc lập thì `ArtEmptyState` + "Về danh sách" | 40 |
| UI-M6-38 | W2 | Làm mới lỗi khi đã có dữ liệu thẻ | Giữ dữ liệu, nhãn "có thể đã cũ", Snackbar "Không cập nhật được" + "Thử lại" | 62 |
| UI-M6-39 | W3 | Chạm nút quét lần đầu | W3 mở, hộp quyền hệ thống; cấp thì quét | 59 |
| UI-M6-40 | W3 | Từ chối quyền; từ chối vĩnh viễn | "Cần quyền camera để quét" + "Cho phép"/"Mở cài đặt" + "Nhập tay"; "Nhập tay" về W1 với con trỏ trong ô; từ cài đặt về tự quét nếu đã cấp | 60 |
| UI-M6-41 | W3 | Quét CODE-128 `SN-889922` | Rung, góc khung xanh, về W1, ô có mã, **tìm ngay**, toast "Đã quét: SN-889922" | 59 |
| UI-M6-42 | W3 | Giữ camera trước mã liên tục | Một lần quét một kết quả (debounce 1000 ms, tạm dừng sau khi nhận) | 59 |
| UI-M6-43 | W3 | Mã quét có ký tự điều khiển hoặc > 100 ký tự | Về W1, mã đã lọc trong ô, **lỗi dưới ô**, không tự gửi, không treo | 59 |
| UI-M6-44 | W3 | Đèn pin; quét mã không có trong hệ thống | Chỉ hiện khi có đèn, có nhãn + biểu tượng, tự tắt khi rời; W1 "Không tìm thấy máy với «mã»" + "Quét lại" | 59, 61 |
| UI-M6-45 | Chung | Xoay W1 (có `q`, đã cuộn), W2, W3; thu hồi tiến trình | Giữ `q`, tab, kết quả, cuộn; W3 gắn lại camera; sau thu hồi: `q` và tab khôi phục, tự tải lại | 69 |
| UI-M6-46 | Chung | Font 130% và 200% | Không cắt serial, số ngày, ngày hết hạn, nhãn trạng thái; huy hiệu xuống dòng riêng; nút Tìm xuống dưới ô; vùng chạm >= 48dp | 57 |
| UI-M6-47 | Chung | Màn 360x640dp | Thấy >= 1,5 thẻ ở W1; không tràn ngang | — |
| UI-M6-48 | Chung | Chế độ tối; đo tương phản | Thẻ tách nền bằng sắc độ; chữ huy hiệu >= 4,5:1 sáng và tối; ảnh chia sẻ bản sáng | 57 |
| UI-M6-49 | Chung | Giảm chuyển động | Không `entrance`, tab không trượt, vạch quét đứng yên, shimmer tĩnh | — |
| UI-M6-50 | Chung | TalkBack | Thẻ đọc một câu đủ (sản phẩm, serial, trạng thái, số ngày, hạn, khách, đã xóa); nút quét/Tìm có nhãn; kết quả được báo; thứ tự focus theo 4.4 | 57 |
| UI-M6-51 | Chung | Thang xám | Phân biệt 5 trạng thái nhờ chữ + biểu tượng + kiểu viền | 57 |
| UI-M6-52 | Chung | Quét toàn M6 | Không có nút "ghi nợ", "đồng bộ số dư", "tạo/sửa/xóa", "Sửa chữa/Tiếp nhận" | 66 |
| UI-M6-53 | Chung | Log và ảnh chụp màn | Không serial/SĐT/`q` trong log | — |

---

## 11. Đề xuất, chưa duyệt

| Mã | Đề xuất | Lý do |
|---|---|---|
| P-1 | Kéo để làm mới ở W2 (W1 đã bắt buộc) | Trạng thái đổi theo ngày |
| P-2 | Thanh thời gian bảo hành (từ ngày mua đến hạn) trong thẻ trạng thái W2 | Nhìn nhanh mức còn lại |
| P-3 | Nút sao chép serial/mã hóa đơn ở W2 (hiện chỉ chọn nhấn giữ) | Báo serial qua tin nhắn |
| P-4 | Nút gọi khách (mở trình quay số) ở thẻ khách | Báo sắp hết hạn; cần cân nhắc riêng tư |
| P-5 | Bảng chọn mã khi một khung quét thấy nhiều mã | Hộp điện thoại có IMEI 1, IMEI 2, serial; cần `BarcodeAnalyzer` trả danh sách |
| P-6 | Phóng to hai ngón/chạm lấy nét ở W3 | Mã vạch nhỏ |
| P-7 | Bộ lọc ngày bán trong chế độ duyệt (API đã có `from`/`to`) | Chốt hiện tại: không có ở V1 |
| P-8 | Hiển thị ngày trả/mã phiếu trả cho máy RETURNED | Chốt hiện tại: không (Q-M6-07); cần đọc `ReturnOrder` |
| P-9 | Chia sẻ PDF | V1 chỉ ảnh (BR-M6-22) |

---

## 12. Trạng thái các câu hỏi mở (thay cho Đ-1..Đ-14 của bản 1.0)

| Mã cũ | Câu hỏi | Trạng thái |
|---|---|---|
| Đ-1 | Lối tắt từ màn Bán hàng | **Đã chốt**: không |
| Đ-2 | Số ngày/trạng thái do máy chủ hay ứng dụng tính | **Theo spec BA**: máy chủ trả `status`, `days_remaining`; ứng dụng không tự tính; tự tải lại khi ngày VN đổi |
| Đ-3 | Số lượng trên tab | **Đã chốt**: không hiển thị (API không có `counts`) |
| Đ-4 | Thứ tự, cursor của search | **Theo spec BA**: ngày bán mới nhất trước ở mọi tab; search có cursor, `limit` 50 (tối đa 200) |
| Đ-5 | Một kết quả: tự mở hay hiện thẻ | **Đã chốt**: hiện thẻ rồi chạm |
| Đ-6 | SĐT trên ảnh chia sẻ | **Đã chốt**: không SĐT, không giá |
| Đ-7 | Thông tin cửa hàng trên ảnh | **Theo spec BA (Q-M6-04)**: tên cửa hàng nếu ứng dụng đã có, nếu không bỏ |
| Đ-8 | Mở rộng định dạng mã của `BarcodeAnalyzer`; nhiều mã trong khung | **Còn mở (Architect/Dev)**: mặc định thêm tham số `formats`; V1 lấy mã đầu tiên; P-5 sau |
| Đ-9 | NO_WARRANTY có trong dữ liệu không | **Theo spec BA**: `NO_WARRANTY` có `status` riêng, lọc `status=NO_WARRANTY` (DC-M6-3, Q-M6-03) |
| Đ-10 | `returnId`, ngày trả, `match_type`, thông tin cửa hàng | **Theo spec BA**: có `match_type`; **không** `returnId`/ngày trả (Q-M6-07); cửa hàng lấy từ phiên |
| Đ-11 | Chuẩn hóa SĐT khi tìm | **Theo spec BA (BR-M6-10)**: máy chủ chuẩn hóa; ứng dụng gửi chuỗi đã cắt khoảng trắng |
| Đ-12 | Chia sẻ máy RETURNED | **Đã chốt**: cho phép, ảnh ghi đúng trạng thái |
| Đ-13 | Ngưỡng 30 ngày | **Đã chốt (DC-M6-4)**: chữ "30 ngày tới" ở rỗng tab Sắp hết hạn giữ nguyên |
| Đ-14 | Cập nhật tài liệu gốc (STAFF không có tab Bảo hành) | **Theo spec BA mục 14, 15**: đã nêu cho người có quyền sửa |

**Điểm còn cần chủ dự án xác nhận (mặc định đã áp dụng):**
1. **Mất mạng khi đang xem kết quả**: giữ danh sách đã hiển thị nhưng làm mờ và gắn nhãn "Dữ liệu lúc hh:mm, có thể đã cũ" (3.1.8, 3.2.7), vì spec BA 8.3/BR-M6-21 cấm "hiện dữ liệu cũ như dữ liệu mới" nhưng không cấm giữ có nhãn. Nếu muốn nghiêm ngặt hơn: bỏ hẳn danh sách khi mất mạng và chỉ hiện khối lỗi.
2. **Chia sẻ chỉ ảnh** (không PDF) theo BR-M6-22; brief ban đầu của chủ dự án ghi "ảnh/PDF". Mặc định theo spec BA.
3. Nhãn "Đã xóa" cho khách đã xóa (spec BA ghi "(đã xóa)"): mặc định dùng nhãn viền "Đã xóa" theo chỉ đạo mới.
4. Mã quét có ký tự cấm: mặc định **không tự gửi**, lọc ký tự cấm, báo lỗi dưới ô (AC-M6-59).

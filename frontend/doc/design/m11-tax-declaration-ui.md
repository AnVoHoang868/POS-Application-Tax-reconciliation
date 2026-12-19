# M11 — Tờ khai thuế hộ kinh doanh: Thiết kế giao diện (lát 1, điện thoại Android, Material 3, Compose)

- Phiên bản: 1.0 (UI/UX, 2026-11-17). Chưa có mã M11 phía ứng dụng (chỉ có `TaxScreen() {}` rỗng). Spec này mô tả, không có mã Compose; Dev-frontend triển khai.
- Đầu vào đã đọc: `AGENT_FRONTEND.md` (mục 2, 3, 4, 6, 8, 9, 11.2), `UIRule.md`, `UISkill.md`, `.claude/agents/ui-designer.md`, `frontend/doc/specs/m11-spec.md` (mục 3.6, 4.3, 5.3, 6, 9, 16 điểm 11, 14, 15, 19, 29, 33, 34, 36, 37, 45, 47, 48), `m11-forms.md` (mục 1), ADR `adr-m11-0001-tinh-thue-hkd.md` (mục 5.4, 7.1 đến 7.5, 8), mã máy chủ `backend/app/modules/tax/api/{controller,books_controller,schemas}.py`, `service/{codes,declarations,declaration_calc}.py`, `books/{declaration_sheet,warning_labels}.py`, và toàn bộ cấu trúc ứng dụng hiện có (mục 1). Tài liệu mẫu để bám phong cách: `m9-design.md`.
- Hợp đồng API lấy từ mã thật, không từ bảng 5.3 của spec (bảng đó là bản gốc, đã bị mục 16 điểm 9, 10 sửa).
- Quy ước nhãn: **[ĐÃ CHỐT]** = spec/ADR/chủ dự án đã quyết. **[ĐỀ XUẤT]** = UI đề xuất, chờ xác nhận. **[PHỤ THUỘC]** = cần Dev hoặc backend bổ sung trước khi làm.
- Ngoài phạm vi lát này: hóa đơn điện tử (màn riêng), sổ sách và bảng kê (`/tax/books`), tồn đầu kỳ, chứng từ chi phí, màn cấu hình bộ luật. Không có nút ghi nợ, không có nút đồng bộ số dư ở bất kỳ màn nào của lát này.

## 0. Danh sách màn hình và thành phần

| Mã | Màn / thành phần | Loại | Endpoint chính |
|---|---|---|---|
| M11-S1 | Tổng quan thuế | Màn | `GET /tax/summary` |
| M11-S2 | Hồ sơ thuế của năm | Màn | `GET, PUT /tax/profiles/{year}` |
| M11-S3 | Danh sách tờ khai | Màn | `GET /tax/declarations` |
| M11-S3b | Bảng "Lập tờ khai" (chọn kỳ) | Bảng đáy | `POST /tax/declarations/preview`, `POST /tax/declarations` |
| M11-S4 | Chi tiết tờ khai, 4 biến thể: XEM THỬ, DRAFT, FINALIZED, SUBMITTED | Màn | `GET /tax/declarations/{id}` |
| M11-D1 | Hộp "Chốt tờ khai" | Hộp thoại | `POST .../{id}/finalize` |
| M11-D2 | Hộp "Ghi nhận đã nộp" | Hộp thoại | `POST .../{id}/submitted` |
| M11-D3 | Hộp "Lập bản bổ sung" | Hộp thoại | `POST .../{id}/amend` |
| M11-X1 | Xuất Excel đối chiếu | Thao tác trong S4 | `GET .../{id}/export?format=xlsx` |

Phạm vi bạn yêu cầu ánh xạ: (1) = S1 + S2; (2) = S3 + S3b; (3) = S4 DRAFT + D1; (4) = S4 FINALIZED/SUBMITTED + D2 + D3; (5) = X1.

---

## 1. Đối chiếu với code hiện có

Đã đọc `frontend/app/src/main/java/com/pos/tax/reconciliation/` (package gốc `com.pos.tax.reconciliation`). Nguyên tắc: **tái dùng nguyên component và token có sẵn, không tạo kiểu mới**; chỗ buộc thêm ghi ở cột phải.

### 1.1. Hiện trạng liên quan thuế

| Thành phần hiện có | Hiện trạng | Hệ quả |
|---|---|---|
| `ui/feature/tax/TaxScreen.kt` | `@Composable fun TaxScreen() {}` rỗng | Thay bằng S1. Cấu trúc thư mục theo mẫu `ui/feature/cashbook/` và `ui/feature/warranty/` |
| `ui/navigation/ScreenDestination.kt` | Có `Tax` (route `"tax"`), được `DashboardScreen.kt` (khoảng dòng 239) dựng `TaxScreen()`. **Không** có route cho hồ sơ, danh sách, chi tiết | Thêm route theo đúng kiểu `data object` + `createRoute` + `Uri.encode` (mục 2.4) |
| `domain/model/UserRole.kt`, `AppFeature.TAX` | `anyOf = [tax.manage]`, titleResName "Kê khai thuế" | **Sai với ADR 7.1**: người chỉ có `tax.view` phải vào được. Đổi `anyOf` thành `[tax.view, tax.manage]` |
| `core/security/PermissionChecker.kt` | `Permissions.TAX_MANAGE` có; **chưa có** `tax.view`. Có `subscriptionReadOnly`, `has`, `hasAny`; có mẫu `canUseCashbook()`, `canVoidExpense()` | Thêm `Permissions.TAX_VIEW = "tax.view"`, `canViewTax() = hasAny(TAX_VIEW, TAX_MANAGE)`, `canManageTax() = has(TAX_MANAGE)` |
| `ui/feature/more/*` | Không có hàng thuế (đã tìm `tax` trong thư mục `more`, `dashboard`, `navigation`: không thấy hàng menu). Thanh dưới (`BottomNavItem.kt`) không có tab thuế | Thêm hàng "Kê khai thuế" vào menu Thêm (mục 2.1), **không** thêm tab (cùng quyết định C-1 của M9). Dev xác nhận lại bằng cách mở `MoreMenuScreen` |
| `ui/feature/staff/*` (`PermissionSection.kt`, `PermissionLabel.kt`) | Chỉ có nhãn `m1_perm_tax_manage` | Cờ `tax.view` chưa có nhãn khi ADMIN ủy quyền. Ngoài phạm vi lát này, nhưng **cần** để ADMIN cấp được cờ (hỏi chủ dự án, câu 2) |
| `res/values/strings.xml` | Có `nav_tax` = "Kê khai thuế" | Dùng làm tiêu đề hàng menu; các chuỗi còn lại vào file mới `strings_m11.xml` |
| `data/remote/api/`, `data/remote/dto/`, `domain/*` | **Không có** gì cho thuế | Thêm `TaxApiService`, `dto/tax`, `domain/model/tax`, `domain/repository/TaxRepository`, `domain/usecase/tax`, `data/repository/TaxRepositoryImpl` theo mẫu M9 (`CashbookApiService`, `domain/usecase/cashbook`) |

### 1.2. Component dùng chung sẽ tái dùng (`ui/common/`, `ui/theme/`)

| Nhu cầu trong spec này | Dùng lại (tên thật trong code) | Ghi chú |
|---|---|---|
| Khung màn hình | `AppScreenScaffold` (+ `snackbarHost = { AppToastHost(it) }`, như `ExpenseListScreen`) | Mỗi màn gốc có `Scaffold` làm root (UISkill 2.2) |
| Đầu trang | `AppHero` + `AppHeroTopBar(title, onBack, subtitle, trailing)` | Giống M9. Nút Back 48dp có sẵn |
| Thẻ | `AppSurfaceCard(raised, onClick)`, `AppSectionCard(title, icon)`, `AppInfoRow` | Thẻ tổng và hero số liệu dùng `raised = true`; không bóng cho từng hàng (`PosElevation`) |
| Nhãn trạng thái | `AppStatusChip(text, tone: ChipTone, icon)`; `ChipTone {Success, Warning, Error, Info, Neutral}` | Ánh xạ trạng thái và mức cảnh báo ở mục 3.4, 3.5. Luôn kèm chữ |
| Nút | `AppPrimaryButton(text, onClick, enabled, loading)` (cao 56dp, chặn bấm đúp khi `loading`), `AppOutlinedButton(text, onClick, enabled, leadingIcon)` | `AppOutlinedButton` **không có `loading`**: nút xuất Excel dùng đổi chữ "Đang xuất..." + `enabled = false` (không thêm tham số) |
| Thanh nút đáy | `AppBottomActionBar` | Có sẵn `navigationBarsPadding`, nâng theo bàn phím |
| Hộp thoại | `AppDialog(title, confirmLabel, onConfirm, dismissLabel, loading, confirmEnabled, destructive, content)` | Lỗi phát sinh khi hộp đang mở hiện **trong** hộp (bài học M9: Snackbar nằm sau hộp thoại) |
| Ô nhập | `AppTextField(... error, helper, keyboardType, maxLength, thousandsSeparator, minLines)` | Tiền dùng `thousandsSeparator = true` |
| Chọn ngày | `VnDatePickerDialog`, `VnDateField` (file `ui/feature/cashbook/components/CashbookCommon.kt`, có giới hạn `minDate..maxDate` và năm hợp lệ, không gõ tay). `AppDateField` (ui/common) **không** có giới hạn | Dùng `VnDateField`. Vì nằm trong package cashbook, **di chuyển lên `ui/common`** khi làm (hoặc import chéo, Dev chọn). Không viết bộ chọn ngày mới |
| Biểu ngữ | `OfflineBanner(text)` (ui/common/Connectivity.kt), `rememberIsOnline()`, `ReadOnlyBanner(text)` (cũng trong `CashbookCommon.kt`) | `ReadOnlyBanner` nên di chuyển lên `ui/common` cùng `VnDateField` |
| Đang tải / rỗng / lỗi | `LoadingState` (spinner giữa), `ArtEmptyState` + `EmptyArt(icon, badges = false)`, `ArtErrorState(kind: ErrorKind, title, message, retryLabel, onRetry)`, `SkeletonScope` + `ShimmerBlock` + `Modifier.shimmer()`, `LoadMoreOnNearEnd` | Kiểu rỗng và lỗi giống `WarrantyListBody` và M9 (`ArtEmptyState`, `ArtErrorState`) |
| Chọn một trong ít | `AppSegmentedControl(options, selected, onSelect)`, `ChoiceCard`, `SwitchRow(title, supporting, checked, ...)` | Phương pháp TNCN, loại tờ khai, hai cờ giảm thuế |
| Chip bộ lọc | `PillChip` (`ui/feature/products/components`, `internal`) | **Bắt buộc `height = 48.dp`** (mặc định 36dp là lỗi M7/M9, vùng chạm thật phải >= 48dp). Nếu `internal` cản trở thì đưa lên `ui/common` |
| Tiền | `MoneyText(text, style, color, autoSize...)`, `MoneyInput.format(Long)` ("1.234.567 đ"), `MoneyInput.sanitize`, `MoneyInput.MAX_AMOUNT` (= 10.000.000.000.000, khớp `MAX_MONEY_VND` của máy chủ), `MoneyTextStyles` (theme) | `formatBalance(Long)` (cũng trong `CashbookCommon.kt`) hiển thị số âm có dấu "−" thật (U+2212): dùng cho VAT quý âm. Nên di chuyển lên `ui/common` |
| Ngày giờ | `VnDate` (`toDisplay()`, `toIso()`, `plusDays`, `compareTo`), `IsoDate.formatDateTime`, `VnDate`-based `AppClock` | Mọi ngày hiển thị theo giờ Việt Nam |
| Số lượng/thập phân | `BigDecimal.toDisplayString()` | `l12` (thuế suất) là chuỗi thập phân: chuyển sang phần trăm khi hiển thị |
| Chia sẻ tệp | `core/share/ShareIntents.shareChooser(ReceiptFile(uri, mime), title)`, `ReceiptFile`, FileProvider `${packageName}.fileprovider` | Mẫu từ `ReceiptSharer`. **Không** dùng `ReceiptSharer.create` (nó xóa sạch thư mục `receipts/`). Xem mục 7 (buộc thêm) |
| Màu và khoảng cách | `MaterialTheme.colorScheme.*`; `SemanticSuccess/Warning/Error/Info`; `successContent()`, `warningContent()`, `infoContent()`; `SuccessContainer/WarningContainer/ErrorContainer/InfoContainer`; `PosSpacing {xs 4, s 8, m 12, l 16, xl 24}`; `PosRadius`; `PosElevation` | Không dùng mã màu trực tiếp (UISkill 1). Không dùng `labelSmall` (11sp, dưới mức 12sp của dự án); nhãn phụ dùng `labelMedium` |
| Quyền, gói | `PermissionChecker.subscriptionReadOnly` (StateFlow), `permissions` | Mẫu `writeEnabled = canManage && !isReadOnly && isOnline` đã dùng ở `ExpenseCategoriesViewModel` |
| Lỗi | `AppResult`/`AppError.Api(code, httpStatus, details)`, `displayMessage` (gộp lỗi trường `VALIDATION_FAILED`), bộ xử lý toàn cục trong `AppNavGraph` | Màn chỉ xử lý mã lỗi **riêng M11** (mục 6); 401/403 chung theo AGENT_FRONTEND 6.4 |

### 1.3. Chỗ buộc phải thêm mới (không có sẵn)

| Mục | Lý do | Hạn chế để không tạo kiểu mới |
|---|---|---|
| `tax.view`, `canViewTax`, `canManageTax`, sửa `AppFeature.TAX` | Chưa có | Theo đúng mẫu `canUseCashbook` |
| Hàng menu "Kê khai thuế" + 4 route mới (`tax_profile/{year}`, `tax_declarations?year={year}`, `tax_declaration/{id}`, và S1 giữ `tax`) | Chưa có đường vào | Theo mẫu M9 (mục 1.2 của `m9-design.md`) |
| Mục "Danh sách cảnh báo" (`TaxWarningList`, `TaxWarningRow`) | Chưa có component hiển thị cảnh báo mức INFO/WARNING/CRITICAL/BLOCKING | Dựng từ `AppSurfaceCard` + `AppStatusChip` + icon, màu qua `ChipTone`/`*Container`. Dùng chung S1, S2, S4, D1 |
| Thanh tiến độ doanh thu so với mốc 1 tỷ và 3 tỷ (`TaxThresholdBar`) | Chưa có. `ui/common/Charts.kt` có `SplitBar` nhưng là thanh tỉ lệ Chi:Thu | Thử mở rộng `Charts.kt` trước; nếu không hợp thì một `Box` hai lớp dùng `ChipTone.accentColor()`; luôn kèm chữ phần trăm |
| Hàng chỉ tiêu `[xx] nhãn ... giá trị` (`TaxLineRow`) | Chưa có | Dựng từ `Row` + `MoneyText`; chiều cao >= 48dp |
| `TaxApiService` kiểu trả tệp | `safeApiCall` giả định phong bì JSON `ApiEnvelope`; xuất Excel trả **nhị phân** (HTTP 200) nhưng lỗi vẫn là JSON | Thêm biến thể `safeApiCall` cho `ResponseBody` (200 → byte, lỗi → đọc `error.code` từ body như cũ). Báo Dev, không đổi `ApiEnvelope` |
| `TaxExportSharer` (ghi tệp vào `cacheDir/tax_export/`) + dòng `<cache-path name="tax_export" path="tax_export/" />` trong `res/xml/file_paths.xml` | `file_paths.xml` hiện chỉ có `images/`, `receipts/`, `warranty/` | Theo mẫu `WarrantySharer` |
| Bộ ánh xạ mã cảnh báo → chuỗi, mã ngành → chuỗi | Ngành có sẵn `m2_tax_*` nhưng mã ngành máy chủ (`DISTRIBUTION`, `SERVICES_CONSTRUCTION`, ...) cần ánh xạ; mã lạ hiện nguyên mã | Một hàm tập trung, không rải `when` |
| `strings_m11.xml` | Chưa có | Theo mẫu `strings_m9.xml` (tiền tố `m11_`) |

---

## 2. Điều hướng, quyền và gói

### 2.1. Đường vào (tối đa 2 chạm)

```
Thêm (chạm 1) → hàng "Kê khai thuế" (chạm 2) → M11-S1
M11-S1
  ├── Nút "Hồ sơ thuế"   → M11-S2 (năm đang chọn)
  ├── Nút "Tờ khai"      → M11-S3 (năm đang chọn)
  └── Khối "Chưa có hồ sơ" → [Lập hồ sơ] → M11-S2
M11-S3
  ├── Nút đáy "Lập tờ khai" / "Xem thử tờ khai" → M11-S3b
  └── Chạm một hàng → M11-S4
M11-S3b: [Xem thử] → M11-S4 (XEM THỬ);  [Tạo bản nháp] → M11-S4 (DRAFT)
M11-S4 DRAFT:     [Tính lại] (tại chỗ),  [Chốt tờ khai] → D1 → S4 FINALIZED
M11-S4 FINALIZED: [Ghi nhận đã nộp] → D2 → S4 SUBMITTED;  [Lập bản bổ sung] → D3 → S4 DRAFT mới (thay S4 cũ trong ngăn xếp)
M11-S4 (mọi trạng thái, có id): [Xuất Excel đối chiếu] → bảng chia sẻ hệ thống
```

Nút Back: S1 về menu Thêm; S2, S3 về S1 (S2 đang sửa dở có hộp "Bỏ thay đổi?"); S4 về nơi gọi (S3 hoặc S3b đã đóng); sau tạo bản bổ sung thì Back từ bản nháp mới về S3 (S4 cũ bị thay). Sau đăng xuất Back không quay lại màn M11 (UI-10).

### 2.2. Ai thấy gì (ẩn theo cờ; máy chủ vẫn chặn, `GET` cần `tax.view` **hoặc** `tax.manage`, ghi cần `tax.manage`)

| Người dùng | Hàng menu | S1, S3, S4 (xem), xuất Excel | S2 xem hồ sơ | Nút ghi (Lưu hồ sơ, Lập/Tạo/Tính lại/Chốt/Ghi nhận đã nộp/Bổ sung) |
|---|---|---|---|---|
| Không có cờ thuế | **Không dựng** | Vào bằng liên kết sâu: màn "Bạn không có quyền", không gọi API | — | — |
| `tax.view` | Có | Có | Có, mọi ô chỉ đọc | **Không dựng** (ẩn). Riêng S3b chỉ còn nút "Xem thử" |
| `tax.manage` (kèm hoặc không `tax.view`) | Có | Có | Có, sửa được | Dựng; trạng thái bật/tắt theo mục 2.3 |

Mặc định chỉ ADMIN có cả hai cờ, ADMIN ủy quyền được cho MANAGER (spec mục 16 điểm 14). Giao diện không so tên vai trò.

### 2.3. Bật/tắt nút ghi theo gói và mạng

`writeEnabled = canManageTax && !subscriptionReadOnly && isOnline`.

| Tình huống | Hiển thị |
|---|---|
| Thuê bao hết hạn (`subscription.read_only`) | `ReadOnlyBanner` cố định phía dưới hero ("Gói dịch vụ đã hết hạn. Chỉ xem được, không lập, chốt hay sửa được."). Mọi nút ghi **mờ**, không ẩn (người có `tax.manage` phải thấy vì sao). **Xem, xem thử, xuất Excel vẫn dùng được** (spec mục 16 điểm 15; UI-09) |
| Mất mạng | `OfflineBanner` ("Cần có mạng để lập, chốt hoặc sửa. Bạn vẫn xem được dữ liệu đã tải."). Nút ghi mờ. Xem thử, xuất Excel cũng mờ (cần mạng); dữ liệu đã tải vẫn xem được. Không có chế độ ngoại tuyến, không lưu nháp ẩn (UI-01) |
| Máy chủ trả `403 SUBSCRIPTION_READ_ONLY` khi đang ghi | Bộ xử lý toàn cục đặt `subscriptionReadOnly = true` (mẫu ở `AppNavGraph`); biểu ngữ hiện ngay; hộp thoại đang mở đóng lại, dữ liệu nhập giữ nguyên |
| `403 PERMISSION_DENIED` | Snackbar "Bạn không có quyền thực hiện thao tác này", làm mới `permissions`, nút ghi biến mất nếu quyền đã mất |
| `403 ENTITLEMENT_REQUIRED` (tính năng `TAX_EXPORT` của gói, ADR 7.2; hiện máy chủ luôn cho qua đến khi có M12) | Cả màn thay bằng khối "Tính năng thuộc gói cao hơn" (`common_entitlement_required`), không hiện lỗi thô [PHỤ THUỘC: chỉ cần dựng sẵn trạng thái] |

Khi hai biểu ngữ cùng có: hết hạn trên, mất mạng dưới (giống `CashbookBanners`). Biểu ngữ không đóng được, không phải phần tử chạm.

### 2.4. Route đề xuất

| Màn | Route | Tham số |
|---|---|---|
| S1 | `tax` (đã có) | năm giữ trong trạng thái màn, mặc định năm hiện tại theo giờ VN |
| S2 | `tax_profile/{year}` | `year` |
| S3 | `tax_declarations?year={year}` | `year` tùy chọn |
| S4 | `tax_declaration/{declarationId}` | id máy chủ; chế độ XEM THỬ nhận `taxYear`, `periodType`, `periodNo` thay cho id (tên tham số: `tax_declaration_preview?year=&type=&no=`) |

---

## 3. Quy tắc hiển thị dùng chung

### 3.1. Tiền, ngày, số
- Tiền: `MoneyInput.format` ("1.500.000 đ"), nguyên đồng, không thập phân. Giá trị `null` hiện "—" (không hiện 0). Số âm (VAT hoặc TNCN quý âm): dấu "−" thật qua `formatBalance`, đi kèm cảnh báo `NEGATIVE_QUARTER_*`.
- Thuế suất `l12` (chuỗi thập phân, ví dụ "0.15"): hiển thị "15%".
- Ngày theo giờ Việt Nam `dd/MM/yyyy`; thời điểm `dd/MM/yyyy HH:mm`.
- Màn không tự cộng trừ số để quyết định số thuế: mọi số lấy từ máy chủ. Riêng hai việc hiển thị được tính ở máy (vì máy chủ không trả): ngày cuối kỳ để báo "chốt được từ ngày" (mục 7.11) và chip "QUÁ HẠN" từ `due_date`.

### 3.2. Nhãn trạng thái tờ khai (`AppStatusChip`, luôn có chữ)

| Trạng thái | Chữ | `ChipTone` | Biểu tượng |
|---|---|---|---|
| (chưa lưu, xem thử) | XEM THỬ | `Neutral` | `Visibility` |
| `DRAFT` | NHÁP | `Warning` | `Edit` |
| `FINALIZED` | ĐÃ CHỐT | `Info` | `Lock` |
| `SUBMITTED` | ĐÃ NỘP | `Success` | `CheckCircle` |
| Bản cũ (có bản bổ sung mới hơn cùng kỳ, chỉ ở S3) | BẢN CŨ | `Neutral` | `History` |
| Quá hạn nộp (`due_date` < hôm nay và chưa `SUBMITTED`) | QUÁ HẠN | `Error` | `ErrorOutline` |
| `amendment_no` > 0 | "Bổ sung lần N" (chữ thường, không chip màu) | — | — |

### 3.3. Phương pháp và nhóm
- `pit_method`: "Theo % doanh thu" / "Theo lợi nhuận".
- `revenue_group`: `UP_TO_EXEMPT` "Dưới mức miễn thuế" (`Success`), `ABOVE_EXEMPT` "Phải nộp thuế" (`Info`), `OVER_PCT_MAX` "Vượt phạm vi hệ thống" (`Error`).
- `einvoice_status`: `NOT_REQUIRED` "Không bắt buộc" (`Neutral`), `OPTIONAL_REGISTERED` "Đã đăng ký (tự nguyện)" (`Success`), `REQUIRED_PENDING_REGISTRATION` "Cần đăng ký" (`Warning`, kèm hạn), `REGISTERED` "Đã đăng ký" (`Success`). Chỉ hiển thị, không có nút (hóa đơn điện tử là lát sau).

### 3.4. Mức cảnh báo (ADR 5.4; component `TaxWarningRow`)

| `severity` | Chữ chip | `ChipTone` | Biểu tượng | Ý nghĩa với người dùng |
|---|---|---|---|---|
| `INFO` | THÔNG TIN | `Info` | `Info` | Chỉ để biết |
| `WARNING` | CẢNH BÁO | `Warning` | `WarningAmber` | Nên xem, không chặn |
| `CRITICAL` | NGHIÊM TRỌNG | `Error` | `ErrorOutline` | Cần xử lý, không chặn chốt |
| `BLOCKING` | CHẶN CHỐT | `Error` + nền `ErrorContainer` | `Block` | **Không chốt được** cho tới khi gỡ |

Thứ tự hiển thị: BLOCKING, CRITICAL, WARNING, INFO; cùng mức thì theo `quarter` tăng dần rồi theo mã (khớp thứ tự máy chủ). Mỗi hàng: chip mức + (nếu có `quarter`) "Quý q" + nhãn tiếng Việt của mã + tham số. Mã chưa biết: hiển thị chuỗi `m11_warn_unknown` kèm mã, không bỏ qua. Cảnh báo `SOURCE_CHANGED_AFTER_FINALIZE` hiện bằng biểu ngữ riêng ở S4 (không lặp trong danh sách).

Bảng mã cảnh báo (khóa chuỗi `m11_warn_<mã viết thường>`; giá trị ở mục 8.9). Tham số lấy từ `params` (kiểu chuỗi):

| Mã | Mức (nguồn) | Tham số dùng |
|---|---|---|
| `NEAR_EXEMPT_THRESHOLD` | WARNING | — |
| `EXEMPT_THRESHOLD_EXCEEDED` | WARNING | `quarter` |
| `NEAR_PCT_MAX` | WARNING | — |
| `OVER_PCT_MAX` | BLOCKING | `method_forced_next_year` ("true" thêm một dòng "Năm sau bắt buộc theo lợi nhuận") |
| `NEGATIVE_QUARTER_VAT`, `NEGATIVE_QUARTER_PIT`, `NEGATIVE_QUARTER_PROVISIONAL`, `NEGATIVE_NET_REVENUE` | WARNING | — |
| `YEAR_WITHIN_EXEMPT`, `REVENUE_BACK_UNDER_EXEMPT` | INFO | — (chữ dài, hiện kèm "Quý q:"; không chặn chốt hay xuất) |
| `NEGATIVE_NET_COGS` | INFO | — |
| `UNSUPPORTED_INDUSTRY` | BLOCKING | `industry_code`, `revenue` |
| `VAT_RATE_UNVERIFIED` | BLOCKING | `industry_code` (nếu có) |
| `VAT_REDUCTION_NOT_APPLIED` | INFO | — |
| `PROVISIONAL_IS_SUGGESTION` | INFO | — |
| `PROVISIONAL_PAID_REQUIRED` | BLOCKING | — (kéo con trỏ tới ô [15], mục 5.4) |
| `SETTLEMENT_NOT_REQUIRED` | INFO | — |
| `PROFILE_MISSING`, `PRIOR_YEAR_REVENUE_MISSING` | WARNING | — |
| `EINVOICE_REGISTRATION_REQUIRED` | WARNING | `deadline` |
| `EINVOICE_REGISTRATION_OVERDUE` | CRITICAL | `deadline` |
| `EINVOICE_MISSING` | CRITICAL | `count` |
| `SNAPSHOT_RATE_MISMATCH` | WARNING | `count` |
| `EXPENSES_EXCLUDED` | INFO | `count` |
| `DUPLICATE_DOCUMENT_REF` | WARNING | `document_ref`, `count` |
| `METHOD_CONFLICT` | WARNING | — |
| `SOURCE_CHANGED_AFTER_FINALIZE` | WARNING | — (biểu ngữ riêng) |
| `EXPENSE_EXCEEDS_REVENUE` | WARNING | `revenue`, `expenses` |
| `DEDUCTION_OVERLAP_COGS` | WARNING | `expense_group_a`, `cogs` (chỉ nhắc kiểm tra, không đoán; spec mục 16 điểm 43) |

---

## 4. M11-S1 Tổng quan thuế

Nguồn: `GET /tax/summary?year=` (`SummaryOut`). Quyền xem: `tax.view` hoặc `tax.manage`. Màn chỉ đọc (lối vào S2, S3).

### 4.1. Bố cục (từ trên xuống; vùng an toàn: `AppScreenScaffold` mặc định chừa thanh trạng thái và `navigationBars`; lề ngang 16dp = `PosSpacing.l`)
1. `AppHero` + `AppHeroTopBar`: Back, tiêu đề "Kê khai thuế", phụ đề "Năm {năm}".
2. Trong hero hoặc ngay dưới: **chọn năm** (một hàng `PillChip` cao 48dp, mỗi năm một chip, cuộn ngang nếu nhiều). Danh sách năm: từ 2026 đến năm hiện tại [ĐỀ XUẤT, hỏi câu 6]. Đổi năm gọi lại API; trong lúc tải giữ chip.
3. Biểu ngữ (hết hạn, rồi mất mạng).
4. Biểu ngữ "chặn" (chỉ khi `blocked = true`, nền `ErrorContainer`): "Có phần doanh thu chưa tính được thuế. Tờ khai năm nay chưa chốt được cho tới khi xử lý." Dưới đó danh sách `unsupported_products` (mục 4.1, điểm 4 và khối "Sản phẩm thuộc ngành chưa hỗ trợ": tên, ngành, tối đa 5 dòng).
5. **Thẻ hero số liệu** (`AppSurfaceCard raised`): nhãn "Doanh thu lũy kế đến quý {through_quarter}" (`labelMedium`), số tiền lớn (`MoneyTextStyles`, `MoneyText autoSize`), `AppStatusChip` nhóm (mục 3.3); **thanh tiến độ** `TaxThresholdBar` với hai mốc `exempt_threshold` (1 tỷ) và `pct_method_max` (3 tỷ): đoạn đã đầy tính theo `exempt_ratio` (hạn 100%) và `pct_max_ratio`; dưới thanh hai dòng chữ "{x}% so với mốc miễn thuế {1.000.000.000 đ}" và "{y}% so với mốc tối đa {3.000.000.000 đ}" (`x`, `y` lấy từ `exempt_ratio`, `pct_max_ratio`, không tự chia). Màu chỉ bổ trợ, nghĩa nằm ở chữ.
6. **Thẻ "Thuế ước tính quý {q}"** (`current_quarter`): ba hàng `AppInfoRow`: Doanh thu quý, Thuế GTGT, Thuế TNCN; số `null` hoặc `computed = false` hiện "Chưa tính". `partial = true` thêm chip `Warning` "Chưa đủ ngành". Dòng ghi chú cố định: "Số ước tính, số chính thức là số trên tờ khai." (cùng tinh thần spec mục 16 điểm 45).
7. **Thẻ "Các quý trong năm"**: `quarters` (4 hàng, không chạm được): "Quý q", doanh thu lũy kế, thuế GTGT lũy kế, thuế TNCN lũy kế; quý chưa tính hiện "Chưa tính".
8. **Hàng hóa đơn điện tử** (chỉ hiển thị): chip `einvoice_status`; nếu `einvoice_deadline` có thì "Hạn đăng ký {dd/MM/yyyy}".
9. **Danh sách cảnh báo** (`warnings`, mục 3.4).
10. **Hai hàng lối tắt** (`AppSurfaceCard onClick`, cao >= 56dp, mũi tên): "Hồ sơ thuế năm {năm}" và "Tờ khai năm {năm}". Cách nhau 12dp.

Cuộn dọc cả màn; không có thanh nút đáy.

### 4.2. Vùng chạm và thứ tự di chuyển
Back (48) → chip năm (48 mỗi chip, cách nhau 8dp) → hai hàng lối tắt (>= 56, cách 12dp) → (nếu có) "Lập hồ sơ" (56). Các thẻ số liệu không nhận focus (đọc một câu gộp cho trình đọc màn hình, như `CashflowSummaryCard`). Không có ô nhập nên không có "Tab".

### 4.3. Bốn trạng thái

| Trạng thái | Hiển thị |
|---|---|
| Đang tải | `LoadingState` (spinner giữa) cho lần đầu; đổi năm giữ nội dung cũ mờ nhẹ + spinner nhỏ ở hero |
| Rỗng | `profile_exists = false` **và** `revenue_cumulative = 0`: `ArtEmptyState` icon nhẹ, "Chưa có hồ sơ thuế năm {năm}", câu "Lập hồ sơ để biết cách tính thuế của bạn.", nút "Lập hồ sơ thuế" (chỉ khi `canManageTax`; mờ khi `!writeEnabled`; không có nút nếu chỉ có `tax.view`). Nếu `profile_exists = false` nhưng đã có doanh thu: hiện toàn bộ số liệu và một thẻ cảnh báo `PROFILE_MISSING` kèm nút "Lập hồ sơ" như trên |
| Lỗi | Không tải được lần đầu: `ArtErrorState` (mất mạng: `ErrorKind.Network`; còn lại `Server`) + nút "Thử lại". Làm mới thất bại khi đã có dữ liệu: Snackbar, giữ dữ liệu cũ. `TAX_RULE_SET_MISSING`/500: câu "Hệ thống thiếu bộ luật thuế, hãy liên hệ hỗ trợ." trong khối lỗi |
| Thành công | Màn chỉ đọc nên không có xác nhận. Quay lại từ S2 sau khi lưu: tự tải lại và hiện Snackbar "Đã lưu hồ sơ thuế năm {năm}" |
| Vô hiệu theo quyền/gói | Nút "Lập hồ sơ": ẩn khi không có `tax.manage`; mờ khi gói hết hạn hoặc mất mạng. Hai lối tắt luôn dùng được |

---

## 5. M11-S2 Hồ sơ thuế của năm

Nguồn: `GET /tax/profiles/{year}` (`ProfileOut`, `exists = false` khi chưa lưu, trả giá trị mặc định); ghi: `PUT /tax/profiles/{year}` **thay toàn bộ** (gửi đủ 7 trường). Không cần `id` máy khách (ghi đè theo `store_id` + năm, lặp lại cùng nội dung an toàn); vẫn chặn bấm đúp bằng `loading`.

### 5.1. Bố cục
1. `AppHeroTopBar`: Back, "Hồ sơ thuế", phụ đề "Năm {năm}".
2. Biểu ngữ (hết hạn, mất mạng).
3. Danh sách cảnh báo của hồ sơ (`warnings`: `PROFILE_MISSING`, `PRIOR_YEAR_REVENUE_MISSING`, `METHOD_CONFLICT`, `EINVOICE_*`).
4. **Thẻ "Phương pháp tính thuế TNCN"** (`AppSectionCard`): `AppSegmentedControl` hai lựa chọn "Theo % doanh thu" / "Theo lợi nhuận". Dưới đó dòng trạng thái (chữ + chip) theo `method_source` và `method_locked_until_year`:
   - `FORCED_OVER_3B`: chip `Warning` "Bắt buộc theo lợi nhuận" + "Doanh thu năm trước trên 3 tỷ đồng". Ô chọn **cố định** ở "Theo lợi nhuận", không đổi được.
   - `CHOSEN` và `method_locked_until_year >= năm` và đang "Theo lợi nhuận": chip `Info` "Đang bị khóa đến hết năm {method_locked_until_year}"; lựa chọn "Theo % doanh thu" **mờ**.
   - Ngược lại: ghi chú "Chọn 'Theo lợi nhuận' sẽ bị khóa đến hết năm {năm+1}."
5. **Thẻ "Doanh thu năm trước"**: ô `prior_year_revenue` (tiền, tùy chọn, `AppTextField thousandsSeparator`), helper "Hệ thống dùng số lớn hơn giữa dữ liệu của hệ thống và số bạn nhập". Dòng chỉ đọc bên dưới: "Đang dùng: {prior_year_revenue_effective} (nguồn: Dữ liệu hệ thống / Nhập tay / Chưa có)" theo `prior_year_revenue_source` `DATA` / `MANUAL` / `NONE`.
6. **Thẻ "Thông tin kinh doanh"**: `business_start_date` (`VnDateField`, tùy chọn, có nút "Xóa ngày"), `location_code` (`AppTextField`, tối đa 20 ký tự, tùy chọn).
7. **Thẻ "Tạm nộp TNCN"**: chỉ hiện khi phương pháp đang chọn là "Theo lợi nhuận". Ba `ChoiceCard` cho `provisional_mode`: "Theo tỷ lệ ngành (mặc định)" `INDUSTRY_RATE_ON_REVENUE`, "Theo thuế suất lợi nhuận" `PROFIT_RATE_ON_REVENUE`, "Không gợi ý" `NONE`. Dòng ghi chú cố định bên dưới: "Số tạm nộp chỉ là gợi ý, chưa có hướng dẫn thống nhất về công thức, cần đối chiếu với cơ quan thuế." (spec 3.6.1 điều 3). Khi phương pháp là "Theo %": thẻ ẩn, giá trị gửi lên giữ nguyên giá trị hiện có (mặc định `INDUSTRY_RATE_ON_REVENUE`).
8. **Thẻ "Giảm thuế"**: hai `SwitchRow`:
   - "Giảm 30% thuế TNCN" (`pit_reduction_enabled`), supporting "Theo quy định giảm thuế đang áp dụng".
   - "Giảm 20% thuế GTGT" (`vat_reduction_enabled`), supporting "Mặc định tắt. Chỉ bật sau khi kế toán xác nhận; hết hiệu lực sau 31/12/2026." (spec mục 16 điểm 17, 36).
9. **Thẻ hóa đơn điện tử** (chỉ đọc): chip `einvoice_status`, "Hạn đăng ký" nếu có `einvoice_deadline`.
10. `AppBottomActionBar` (chỉ khi `canManageTax`): `AppPrimaryButton` "Lưu hồ sơ".

### 5.2. Vùng chạm và thứ tự di chuyển
Back (48) → phân đoạn phương pháp (mỗi nửa >= 48 cao, rộng bằng nửa) → ô doanh thu năm trước (`IME Next`) → ô ngày bắt đầu (chạm mở bộ chọn, không qua `IME`; con trỏ nhảy tới ô kế khi đóng bộ chọn) → ô mã địa điểm (`IME Done`, đóng bàn phím) → các `ChoiceCard` (>= 56) → hai `SwitchRow` (hàng >= 56, công tắc 48) → "Lưu hồ sơ" (56). Khi mở màn: **không** tự đặt con trỏ vào ô (màn có nhiều thẻ, bàn phím che nội dung); chạm vào ô đã có dữ liệu thì **chọn toàn bộ chữ**. Sau lỗi nhập, con trỏ quay lại **ô lỗi đầu tiên** và cuộn tới ô đó.

### 5.3. Chống lỗi nhập

| Trường | Ràng buộc giao diện | Ràng buộc máy chủ khớp |
|---|---|---|
| `prior_year_revenue` | Bàn phím số; chỉ chữ số (không dấu trừ, không dấu thập phân); tối đa 14 chữ số; tự thêm dấu chấm nghìn; không vượt `MoneyInput.MAX_AMOUNT`; rỗng = chưa nhập (gửi `null`); cho nhập `0` | số nguyên `0..MAX_MONEY_VND` (`MoneyInput.parseValid` hiện từ chối 0, cần biến thể cho phép 0: [PHỤ THUỘC]) |
| `business_start_date` | Chỉ bộ chọn ngày (`VnDatePickerDialog`); giới hạn `01/01/2000..hôm nay` [ĐỀ XUẤT, câu 6]; năm ngoài giới hạn không chọn được | `date` tùy chọn |
| `location_code` | Tối đa 20 ký tự (cắt ngay khi gõ); chỉ chữ, số, khoảng trắng và `- _ / .`; loại ký tự điều khiển và biểu tượng; cắt khoảng trắng hai đầu; rỗng = `null` | `clean_text`, tối đa 20 |
| `pit_method` | Hai lựa chọn cố định, không nhập tay | enum `PitMethod` |

### 5.4. Lưu và lỗi
- Nút "Lưu hồ sơ": **mờ** khi chưa có thay đổi (so với dữ liệu tải về), khi có lỗi nhập, khi `!writeEnabled`; `loading` khi đang gửi.
- **Xác nhận trước khi lưu** (chỉ khi đổi `pit_method` từ "Theo %" sang "Theo lợi nhuận", vì bị khóa 2 năm): `AppDialog` "Chuyển sang tính thuế theo lợi nhuận?" nội dung "Bạn sẽ không đổi lại theo % doanh thu được đến hết năm {năm+1}." Nút "Xác nhận chuyển" / "Hủy" (hủy là nút an toàn).
- Lỗi theo mã (mục 6): `TAX_METHOD_LOCKED` hiện ngay dưới phân đoạn phương pháp (kèm cả trường hợp xung đột hồ sơ năm sau: dùng thông báo máy chủ); `VALIDATION_FAILED` ánh xạ tên trường (`prior_year_revenue`, `business_start_date`, `location_code`) về ô tương ứng, con trỏ về ô đó.
- Thành công: Snackbar/toast "Đã lưu hồ sơ thuế năm {năm}", **quay về S1** (S1 tải lại). Cờ `exists` chuyển `true`.
- Thoát khi đang sửa dở: hộp "Bỏ thay đổi?" (nút "Ở lại" an toàn, "Bỏ").
- Xoay màn hình: giữ giá trị đang nhập (`SavedStateHandle`).

### 5.5. Bốn trạng thái

| Trạng thái | Hiển thị |
|---|---|
| Đang tải | `LoadingState` |
| Rỗng | Không có trạng thái rỗng riêng: `exists = false` hiện form với giá trị mặc định kèm cảnh báo `PROFILE_MISSING`; người chỉ có `tax.view` thấy hàng "Chưa có hồ sơ năm này" thay form |
| Lỗi | Không tải được: `ArtErrorState` + "Thử lại". Lưu thất bại: lỗi nhập dưới ô, lỗi khác bằng Snackbar, **giữ nguyên** dữ liệu đã nhập |
| Thành công | Toast "Đã lưu hồ sơ thuế", về S1 |
| Vô hiệu | Chỉ `tax.view`: mọi ô, công tắc, lựa chọn bị khóa (chỉ đọc), không có thanh nút đáy. Hết hạn/mất mạng: thanh nút đáy hiện nhưng "Lưu hồ sơ" mờ, ô vẫn gõ được (giữ dữ liệu) nhưng có biểu ngữ |

---

## 6. M11-S3 Danh sách tờ khai và M11-S3b Bảng "Lập tờ khai"

### 6.1. S3: bố cục
Nguồn: `GET /tax/declarations?tax_year=&period_type=&status=&limit=&cursor=` (keyset; `DeclarationPage {items, next_cursor}`).
1. `AppHeroTopBar`: Back, "Tờ khai thuế", phụ đề "Năm {năm}".
2. Biểu ngữ.
3. Bộ lọc: hàng `PillChip` (48dp) năm (mặc định năm hiện tại); hàng chip "Loại": Tất cả, Quý, Thông báo năm, Quyết toán; hàng chip "Trạng thái": Tất cả, Nháp, Đã chốt, Đã nộp. Bộ lọc không phải ô nhập.
4. Danh sách `LazyColumn` (key = `id`), khoảng cách 12dp. Mỗi hàng là `AppSurfaceCard onClick` cao tối thiểu 72dp:
   - Dòng 1: tiêu đề "Quý 3/2026" / "Thông báo doanh thu năm 2026" / "Quyết toán TNCN năm 2026" + chip trạng thái (mục 3.2).
   - Dòng 2: mẫu (`form_code`: "01/CNKD", "01/TKN-CNKD", "02/CNKD-TNCN-QTT") và "Bổ sung lần N" nếu `amendment_no` > 0.
   - Dòng 3: "Hạn nộp {dd/MM/yyyy}" (+ chip "QUÁ HẠN" khi áp dụng).
   - Dòng 4: ba số: Doanh thu, Thuế GTGT, Thuế TNCN (nhãn `labelMedium`, số `MoneyText`). Tờ khai quyết toán: thay GTGT bằng "Nộp thừa" khi `pit_overpaid` > 0.
   - Bản cũ (đã có bản bổ sung mới hơn cùng kỳ trong danh sách đã tải): chip BẢN CŨ, hàng mờ nhẹ.
5. Thanh nút đáy `AppBottomActionBar`: `AppPrimaryButton` "Lập tờ khai" (cần `tax.manage`) hoặc, nếu chỉ có `tax.view`, "Xem thử tờ khai". Cả hai mở S3b.

### 6.2. S3: vùng chạm, trạng thái

Vùng chạm: Back 48; chip bộ lọc 48 cao, cách 8dp; hàng danh sách >= 72 (toàn hàng chạm được); nút đáy 56.

| Trạng thái | Hiển thị |
|---|---|
| Đang tải | Khung xương: 4 hàng `SkeletonScope` + `ShimmerBlock` có hình hàng thẻ (giống `SkeletonRows` của M9), thêm nhãn truy cập "Đang tải" |
| Rỗng | Không có bộ lọc: `ArtEmptyState` "Chưa có tờ khai nào cho năm {năm}", câu "Lập tờ khai quý đầu tiên để xem số thuế phải nộp.", nút "Lập tờ khai đầu tiên" (chỉ `tax.manage`; mờ khi `!writeEnabled`; **không có nút** nếu chỉ `tax.view`, thay bằng câu "Chưa có tờ khai nào được lập."). Có bộ lọc: "Không có tờ khai khớp bộ lọc", nút "Xóa bộ lọc" |
| Lỗi | Trang đầu: `ArtErrorState` + "Thử lại". Tải thêm lỗi: một hàng cuối "Không tải thêm được" + "Thử lại" (như `m9_load_more_error`). Làm mới (kéo xuống) lỗi: Snackbar |
| Thành công | Danh sách + kéo làm mới. Quay về từ S4 sau chốt/nộp/bổ sung: danh sách tải lại, hàng đổi chip trạng thái |
| Vô hiệu | Nút đáy ẩn nút "Lập" khi chỉ `tax.view` (chỉ còn "Xem thử tờ khai"); mờ khi hết hạn hoặc mất mạng (với `tax.manage`); "Xem thử" mờ khi mất mạng |

### 6.3. S3b: bảng "Lập tờ khai" (`ModalBottomSheet`, bo `PosRadius.sheetTop`)

Nội dung từ trên xuống:
1. Tiêu đề "Lập tờ khai".
2. **Năm**: hàng `PillChip` (48dp), mặc định năm đang lọc ở S3.
3. **Loại tờ khai**: ba `ChoiceCard` (>= 56dp): "Tờ khai quý (01/CNKD)" `QUARTER`; "Thông báo doanh thu năm (01/TKN-CNKD)" `ANNUAL_NOTICE`; "Quyết toán TNCN năm (02/CNKD-TNCN-QTT)" `ANNUAL_SETTLEMENT`. Mỗi thẻ có một dòng giải thích điều kiện áp dụng: Thông báo "Dành cho doanh thu năm không quá mốc miễn thuế"; Quyết toán "Chỉ dành cho hộ tính TNCN theo lợi nhuận".
4. **Quý**: `AppSegmentedControl` "Quý 1 / 2 / 3 / 4", chỉ hiện khi chọn Tờ khai quý. `period_no` gửi 1..4 cho quý, 0 cho hai loại năm (người dùng không nhập số kỳ).
5. Vùng lỗi (nếu có) đặt **ngay dưới** nhóm chọn loại.
6. Hai nút xếp dọc, cách nhau 12dp: `AppPrimaryButton` "Tạo bản nháp" (chỉ `tax.manage`) và `AppOutlinedButton` "Xem thử" (mọi người có quyền xem). Khi chỉ `tax.view`: chỉ còn "Xem thử" (dùng `AppPrimaryButton`).

Thứ tự di chuyển: năm → ba thẻ loại → quý (nếu có) → "Tạo bản nháp" → "Xem thử". Nút chốt/tạo mờ khi chưa chọn đủ (chưa chọn loại; quý chưa chọn khi là tờ khai quý) và khi `!writeEnabled`.

Kết quả và lỗi:

| Kết quả | Hiển thị |
|---|---|
| `POST /declarations` 201 | Đóng bảng, mở S4 DRAFT, toast "Đã tạo bản nháp" |
| 200 (đã có bản nháp, máy chủ tính lại) | Đóng bảng, mở S4 DRAFT, toast "Đã tính lại bản nháp hiện có" |
| `POST /declarations/preview` 200 | Đóng bảng, mở S4 XEM THỬ |
| `TAX_DECLARATION_FINALIZED` 409 (kèm `details.declaration_id`) | Trong bảng: "Kỳ này đã chốt. Hãy mở tờ khai đã chốt rồi chọn Lập bản bổ sung." + nút văn bản "Mở tờ khai đã chốt" (dùng `declaration_id`) |
| `TAX_PROFILE_REQUIRED` 422 | "Chưa có hồ sơ thuế năm {năm}." + nút "Lập hồ sơ thuế" → S2 |
| `TAX_DECLARATION_NOT_APPLICABLE` 422 (`details.reason`: `NOT_PROFIT_BASED` hoặc `REVENUE_ABOVE_EXEMPT`) | Dưới nhóm loại: `NOT_PROFIT_BASED` "Quyết toán chỉ áp dụng cho hộ tính TNCN theo lợi nhuận."; `REVENUE_ABOVE_EXEMPT` "Doanh thu năm vượt mốc miễn thuế, không lập thông báo năm. Hãy lập tờ khai quý."; lý do khác: thông báo của máy chủ |
| `TAX_PERIOD_INVALID` 400 | Không xảy ra nếu giao diện đúng; hiện thông báo chung |
| Mạng | "Không có kết nối mạng", nút giữ nguyên, bấm lại được |

Bốn trạng thái S3b: đang tải = nút bấm chuyển `loading` (không spinner giữa); rỗng = không áp dụng; lỗi = như trên, ngay trong bảng; thành công = đóng bảng và mở S4.

---

## 7. M11-S4 Chi tiết tờ khai

Nguồn: `GET /tax/declarations/{id}` (`DeclarationOut`), hoặc `POST /tax/declarations/preview` cho XEM THỬ (khi đó `id`, `status`, `amendment_no` là `null`, có `period_ended`). Chốt/bổ sung/nộp thành công trả lại `DeclarationOut` mới: **dùng ngay làm trạng thái màn**, không cần gọi thêm.

### 7.1. Bố cục chung (mọi biến thể)
1. `AppHeroTopBar`: Back; tiêu đề "Tờ khai quý 3/2026" / "Thông báo năm 2026" / "Quyết toán TNCN 2026"; phụ đề `form_code`. Trong hero: chip trạng thái (mục 3.2) và, nếu có, "Bổ sung lần N".
2. Biểu ngữ: hết hạn, mất mạng, rồi biểu ngữ theo biến thể:
   - XEM THỬ: nền `Neutral`/`Info`, "Xem thử, chưa lưu. Số liệu có thể đổi cho tới khi bạn tạo bản nháp."
   - DRAFT: nền `Warning`, "Bản nháp, chưa phải số chính thức."
   - FINALIZED/SUBMITTED có `source_changed = true`: nền `Warning`, "Dữ liệu nguồn đã đổi sau khi chốt. Tờ khai này không tự thay đổi; muốn đổi số hãy lập bản bổ sung."
3. Biểu ngữ "chặn" khi `blocked = true` (nền `ErrorContainer`): "Tờ khai có phần chưa chốt được" kèm liệt kê các cảnh báo BLOCKING (dòng đầu của danh sách cảnh báo).
4. **Thẻ tóm tắt** (`AppSurfaceCard raised`): Doanh thu (`revenue_total`), Thuế GTGT (`vat_payable`), Thuế TNCN (`pit_payable`), "Đã giảm TNCN" (`pit_reduction_amount`, chỉ khi > 0), "Hạn nộp {due_date}" (+ chip QUÁ HẠN nếu quá hạn và chưa SUBMITTED). Quyết toán: thêm "Nộp thừa" (`pit_overpaid`) khi có.
5. **Danh sách cảnh báo** (mục 3.4).
6. **Chỉ tiêu** (mục 7.2) theo loại tờ khai.
7. **Số bạn nhập** (chỉ quyết toán DRAFT, mục 7.4).
8. **Lưu ý cố định** về tạm nộp (khi `pit_method = PROFIT_BASED` và `provisional_mode` khác `NONE`): "Số tạm nộp chỉ là gợi ý, chưa có hướng dẫn thống nhất về công thức, cần đối chiếu với cơ quan thuế." (spec 3.6.1 điều 3; câu hỏi 4 về nhãn [D]).
9. **Thông tin phiên bản** (`labelMedium`, chữ phụ): bộ luật (`rule_set_code`), phiên bản tính (`engine_version`), mã số liệu (`inputs_hash` hiện 8 ký tự đầu + "…"); với FINALIZED/SUBMITTED thêm "Chốt lúc {finalized_at}", với SUBMITTED thêm "Nộp lúc {submitted_at}", "Mã tiếp nhận {submission_ref}".
10. **Khối "Xuất tệp"** (chỉ khi có `id`, tức không phải XEM THỬ): `AppOutlinedButton` "Xuất Excel đối chiếu" kèm icon tải xuống, cao >= 48dp; dưới nó chú thích "Bảng đối chiếu, không phải mẫu nộp thuế. Bản nháp có chữ NHÁP." (BR-TAX-05 và `declaration_sheet.NOT_A_FORM`).
11. `AppBottomActionBar` theo trạng thái (mục 7.3) — chỉ khi `canManageTax`.

### 7.2. Chỉ tiêu theo loại tờ khai

Mỗi dòng (`TaxLineRow`): ô mã chỉ tiêu `[09]` bên trái (chữ phụ, rộng cố định đủ chứa `[10đ]`), nhãn ở giữa (xuống dòng được, không cắt), số tiền bên phải (`MoneyText`, căn phải). Dòng nhấn mạnh (đậm) cho `[09]`, `[10]`, `[17]`. Chiều cao >= 48dp. Số `null` hiện "—".

**Quyết toán `ANNUAL_SETTLEMENT` (mẫu 02/CNKD-TNCN-QTT), từ `result.settlement`** (nhãn khớp bảng Excel `declaration_sheet.py`):

| Mã | Nhãn | Trường |
|---|---|---|
| [09] | Doanh thu bán hàng hóa, dịch vụ | `l09` |
| [10] | Các khoản chi được trừ | `l10` |
| [10a] đến [10e] | Chi phí nhóm a, b, c, d, đ, e (mở rộng được, chỉ hiện nhóm có số) | `l10_groups` (khóa `A,B,C,D,DD,E`; `DD` hiển thị "đ") |
| [11] | Thu nhập tính thuế | `l11` |
| [12] | Thuế suất | `l12` (chuỗi thập phân → "15%") |
| [13] | Số thuế TNCN phát sinh | `l13` (ghi chú nhỏ khi `EXPENSE_EXCEEDS_REVENUE`: "Bằng 0 vì chi phí lớn hơn doanh thu") |
| [13a] | Giảm thuế TNCN 30% | `l13a` (nhãn phụ "Chỉ tiêu nội bộ, mẫu chính thức không có dòng này", spec mục 16 điểm 22) |
| [14] | Số thuế đã khấu trừ | `l14` |
| [15] | Số thuế đã tạm nộp trong năm | `l15` (null: "Chưa nhập") |
| [16] | Số thuế được giảm do thiên tai, dịch bệnh | `l16` |
| [17] | Tổng số thuế còn phải nộp | `l17` |
| [18] | Số thuế được miễn (từ 50.000 đồng trở xuống) | `l18` |
| [19] | Số thuế còn phải nộp sau miễn | `l19` |
| [20] | Số thuế nộp thừa | `l20` |

Các chỉ tiêu mẫu chính thức chưa làm ở v1 ([09a, b, c], [21] đến [24], mục B tồn kho) **không hiển thị** (spec mục 16 điểm 35).

**Tờ khai quý `QUARTER` (mẫu 01/CNKD), từ `result.quarters` và `lines`**: mã cột chính xác của 01/CNKD chưa chốt (`m11-forms.md` mục 1.3, câu hỏi Q-F1) nên v1 hiển thị **nhãn không kèm mã `[xx]`** [PHỤ THUỘC, câu hỏi 3]. Mỗi quý một khối gập được; quý của tờ khai (`through_quarter`) mở sẵn, các quý trước gập. Trong khối: Doanh thu lũy kế, Doanh thu trong quý, Thuế GTGT lũy kế, Thuế GTGT trong quý, Thuế TNCN lũy kế, Thuế TNCN trong quý, Thuế TNCN lũy kế sau giảm, Thuế TNCN trong quý sau giảm; và với `PROFIT_BASED`: Tạm nộp lũy kế (gợi ý), Tạm nộp trong quý (gợi ý) kèm bản sau giảm. `computed = false`: thay khối bằng "Quý này chưa tính được thuế (ngoài phạm vi hệ thống)". `partial = true`: chip "Chưa đủ ngành". Mục "Theo ngành" gập được, mỗi ngành (`lines` có `line_kind = INDUSTRY`) một hàng nhỏ: tên ngành (`m2_tax_*` hoặc mã), doanh thu lũy kế, thuế GTGT lũy kế, thuế TNCN lũy kế; ngành giảm VAT 20% có hậu tố "(giảm VAT 20%)". Dòng `EXPENSE` không hiển thị ở khối này (đã nằm ở [10a..e]).

**Thông báo năm `ANNUAL_NOTICE` (01/TKN-CNKD)**: hiển thị `revenue_total` (Doanh thu năm) và doanh thu từng quý (`result.quarters[].revenue_period`); không có chỉ tiêu thuế.

### 7.3. Thanh nút theo trạng thái (chỉ khi `canManageTax`; một dòng giải thích nhỏ phía trên nút khi nút chính đang mờ)

| Biến thể | Nút trái (an toàn/phụ) | Nút phải (chính) | Điều kiện bật nút chính |
|---|---|---|---|
| XEM THỬ | — | "Lưu thành bản nháp" (`AppPrimaryButton`) | `writeEnabled` |
| DRAFT | "Tính lại" (`AppOutlinedButton`) | "Chốt tờ khai" (`AppPrimaryButton`, mở D1) | `writeEnabled` **và** `!blocked` **và** không có số nhập chưa tính lại **và** kỳ đã kết thúc theo giờ VN (mục 7.11) |
| FINALIZED | "Lập bản bổ sung" (`AppOutlinedButton`; đổi thành `AppPrimaryButton` khi `source_changed = true`) | "Ghi nhận đã nộp" (`AppPrimaryButton`) | `writeEnabled` |
| SUBMITTED | — | "Lập bản bổ sung" (`AppOutlinedButton`) | `writeEnabled` |

Hai nút trong một hàng: mỗi nút rộng một nửa, cách nhau 12dp, cao 56dp (`AppPrimaryButton`) hoặc >= 48dp (`AppOutlinedButton`). Nút bổ sung có thể bị máy chủ từ chối khi bản đang xem không phải bản mới nhất (`TAX_NOT_LATEST_AMENDMENT`, mục D3): chi tiết không cho biết sẵn là bản mới nhất [PHỤ THUỘC backend, câu hỏi 8].

Lý do nút chính mờ (dòng giải thích, chỉ **một** lý do, theo thứ tự ưu tiên): gói hết hạn; mất mạng; có phần chặn; số bạn nhập chưa được tính lại; "Chốt được từ ngày {dd/MM/yyyy}".

### 7.4. "Số bạn nhập" của quyết toán DRAFT (chống lỗi nhập)
Thẻ "Số liệu bạn nhập" có hai ô tiền `AppTextField` (`thousandsSeparator`), nút nhỏ "Tính lại" nằm trong thanh đáy (mục 7.3):
- **[15] Số thuế TNCN đã tạm nộp trong năm** (`pit_provisional_paid`, tùy chọn). Helper: "Chỉ nhập số bạn đã nộp thực tế. Số gợi ý của hệ thống không được dùng ở đây." Dòng gợi ý chỉ đọc: "Gợi ý hệ thống: {pit_provisional_suggested} (chỉ để tham khảo)". **Không** điền sẵn số gợi ý vào ô (spec 3.6.1 điều 2).
- **[16] Số thuế được giảm do thiên tai, dịch bệnh** (`disaster_reduction`, mặc định 0). Helper: "Theo quyết định của cơ quan thuế."
- Ràng buộc: bàn phím số, chỉ chữ số (không dấu trừ, không thập phân), tối đa 14 chữ số, không vượt `MoneyInput.MAX_AMOUNT`; [15] rỗng = chưa nhập; [16] rỗng = 0. Chạm vào ô đã có số: chọn toàn bộ. Thứ tự: [15] (`Next`) → [16] (`Done`).
- Chỉ **quyết toán** có hai ô này (máy chủ từ chối `manual_inputs` ở loại khác bằng 400, spec `DeclarationRequest.to_spec`).
- Khi số nhập đã đổi mà chưa bấm "Tính lại": thẻ có chữ "Chưa tính lại", nút "Chốt tờ khai" mờ.
- Khi có `PROVISIONAL_PAID_REQUIRED` (hoặc `TAX_OUT_OF_SCOPE` kèm mã này): ô [15] hiện lỗi "Nhập số thuế đã tạm nộp trong năm (bắt buộc khi doanh thu năm trên mốc miễn thuế)", con trỏ về ô [15]. Doanh thu năm ≤ mốc miễn thuế mà bỏ trống: **không** lỗi, coi [15] = 0 và vẫn chốt được (spec mục 16 điểm 19, 37).
- Với FINALIZED/SUBMITTED hai ô thành dòng chỉ đọc.

### 7.5. D1 Hộp "Chốt tờ khai"

`AppDialog` (không `destructive`; hành động khóa số liệu nhưng không xóa). Tiêu đề "Chốt tờ khai {kỳ}". Nội dung: tóm tắt Doanh thu, Thuế GTGT, Thuế TNCN; số cảnh báo còn lại mức WARNING trở lên (nếu có, "Còn {n} cảnh báo chưa xử lý"); câu "Sau khi chốt, số liệu bị khóa. Muốn đổi phải lập tờ khai bổ sung." Nút xác nhận "Chốt tờ khai" (có `loading`, chặn bấm đúp); nút hủy "Hủy" (an toàn, bên trái). Máy khách gửi `inputs_hash` của bản **đang hiển thị** (không tự lấy hash mới).

Lỗi hiện **trong hộp**, không bằng Snackbar:

| Mã (HTTP) | Trong hộp | Nút còn lại |
|---|---|---|
| `TAX_PERIOD_NOT_ENDED` (422, `details.period_last_day`) | "Kỳ thuế chưa kết thúc. Chốt được từ ngày {period_last_day + 1}." | "Đóng" |
| `TAX_DRAFT_STALE` (409, `details.current_inputs_hash`) | "Số liệu nguồn đã đổi so với bản bạn đang xem. Hãy tính lại và xem lại số trước khi chốt." | "Hủy" và "Tính lại và xem" |
| `TAX_OUT_OF_SCOPE` (422, `details.warnings`, `details.unsupported_products`) | "Tờ khai có phần ngoài phạm vi hỗ trợ, chưa chốt được." + danh sách cảnh báo BLOCKING (nhãn tiếng Việt) + tối đa 5 sản phẩm (`name`, ngành) kèm "và {n} sản phẩm khác" | "Đóng". Màn nền cập nhật `blocked` cục bộ và hiện biểu ngữ chặn |
| `TAX_DECLARATION_FINALIZED` (409) | "Tờ khai này đã được chốt trước đó." | "Đóng" → màn tải lại chi tiết |
| `TAX_DECLARATION_NOT_APPLICABLE` (422) | "Loại tờ khai này không áp dụng cho hồ sơ hoặc doanh thu hiện tại." | "Đóng" |
| `TAX_PROFILE_REQUIRED` (422) | "Chưa có hồ sơ thuế của năm này." | "Lập hồ sơ" → S2 |
| Mạng | "Không có kết nối mạng. Chưa chốt được." | Nút xác nhận đổi nhãn "Thử lại" (an toàn khi lặp: máy chủ trả lại kết quả cũ nếu đã chốt cùng hash) |
| 404 | "Không tìm thấy tờ khai." | "Đóng" → về S3 |

"Tính lại và xem": gọi `POST /tax/declarations` với cùng kỳ và số bạn nhập, đóng hộp, cập nhật màn bằng số mới, Snackbar "Đã tính lại. Hãy xem số mới rồi chốt." **Không bao giờ tự chốt** bằng hash mới.

Thành công: đóng hộp, màn chuyển sang FINALIZED bằng phản hồi, toast "Đã chốt tờ khai {kỳ}". Đây là điểm kết thúc của luồng DRAFT.

### 7.6. D2 Hộp "Ghi nhận đã nộp" (FINALIZED → SUBMITTED)
`AppDialog`, tiêu đề "Ghi nhận đã nộp trên cổng thuế". Hai trường:
1. **Ngày nộp** (`VnDateField`): mặc định hôm nay; `minDate` = ngày (giờ VN) của `finalized_at`, `maxDate` = hôm nay; không cho gõ tay; năm ngoài khoảng không chọn được. Máy khách gửi `submitted_at`: nếu là hôm nay thì thời điểm hiện tại, nếu là ngày trước thì 23:59:59 giờ VN của ngày đó (luôn >= `finalized_at` cùng ngày và không ở tương lai; máy chủ dung sai 5 phút). [ĐỀ XUẤT, câu hỏi 11]
2. **Mã tiếp nhận** (`submission_ref`, `AppTextField`): bắt buộc, 1 đến 100 ký tự, cắt khoảng trắng hai đầu, loại ký tự điều khiển; helper "Mã bạn nhận được trên cổng thuế điện tử."
Thứ tự: ngày → mã tiếp nhận (`Done`). Nút "Ghi nhận" mờ khi mã rỗng, khi `!writeEnabled`; `loading` khi gửi. Nút "Hủy" an toàn. Con trỏ về ô lỗi.

| Mã (HTTP) | Trong hộp |
|---|---|
| `VALIDATION_FAILED` 400, trường `submitted_at` | Dưới ô ngày: "Ngày nộp không được trước ngày chốt hoặc ở tương lai." |
| `VALIDATION_FAILED` 400, trường `submission_ref` | Dưới ô mã: "Mã tiếp nhận phải từ 1 đến 100 ký tự." |
| `TAX_NOT_LATEST_AMENDMENT` 409 | "Chỉ ghi nhận đã nộp cho bản mới nhất của kỳ." + "Đóng" (màn tải lại) |
| `TAX_DECLARATION_NOT_FINALIZED` 409 | "Tờ khai chưa chốt, chưa ghi nhận đã nộp được." |
| `TAX_DECLARATION_FINALIZED` 409 | "Tờ khai đã được ghi nhận đã nộp với thông tin khác." + "Đóng" (màn tải lại) |
| Mạng | "Không có kết nối mạng." nút xác nhận → "Thử lại" (ghi lại cùng nội dung là 200, an toàn) |

Thành công: toast "Đã ghi nhận đã nộp", màn chuyển SUBMITTED (chip xanh lá "ĐÃ NỘP" kèm mã tiếp nhận).

### 7.7. D3 Hộp "Lập bản bổ sung"
`AppDialog` không `destructive`. Tiêu đề "Lập bản bổ sung". Nội dung: "Lập tờ khai bổ sung lần {amendment_no + 1} cho {kỳ}? Bản hiện tại vẫn được giữ nguyên trong lịch sử. Số liệu của bản mới được tính lại từ dữ liệu hiện tại." Nút "Lập bản bổ sung" / "Hủy".

| Mã (HTTP) | Trong hộp |
|---|---|
| `POST` 201 | Đóng hộp, **thay** S4 hiện tại bằng S4 DRAFT của bản mới, toast "Đã lập bản bổ sung lần {n}" |
| `TAX_DRAFT_EXISTS` 409 | "Kỳ này đang có bản nháp. Hãy hoàn tất hoặc chốt bản nháp trước." + nút "Về danh sách" (mở S3, lọc Nháp) [PHỤ THUỘC backend: chưa có `details.declaration_id`, câu hỏi 8] |
| `TAX_NOT_LATEST_AMENDMENT` 409 (`details.latest_id`, `latest_amendment_no`) | "Có bản mới hơn của kỳ này (bổ sung lần {latest_amendment_no})." + nút "Mở bản mới nhất" |
| `TAX_PROFILE_REQUIRED` 422 | như D1 |
| Mạng | như D1 |

### 7.8. X1 Xuất Excel đối chiếu
- Nút "Xuất Excel đối chiếu" bật khi `canViewTax`, có `id`, `isOnline`. **Dùng được khi thuê bao hết hạn** (spec mục 16 điểm 15, 47; UI-09).
- Bấm: chữ đổi "Đang xuất...", nút mờ, gọi `GET /tax/declarations/{id}/export?format=xlsx`; nhận tệp vào `cacheDir/tax_export/` rồi mở bảng chia sẻ hệ thống (`shareChooser`, MIME xlsx). Tên tệp lấy từ `Content-Disposition` (dạng `tokhai-2026-quarter-3-xxxxxxxx.xlsx`). Không ghi nội dung tệp hay số liệu vào log.
- Máy chủ chỉ cho tối đa 1 lượt xuất đang chạy cho mỗi cửa hàng (spec mục 16 điểm 48).

| Kết quả | Hiển thị |
|---|---|
| 200 | Mở bảng chia sẻ; nút trở lại bình thường (không cần thông báo thêm) |
| `RATE_LIMITED` 429 ("Đang có quá nhiều yêu cầu xuất Excel...") | Snackbar "Đang có lượt xuất khác. Hãy thử lại sau vài giây." kèm hành động "Thử lại"; nút bấm lại được sau 3 giây (không tự lặp) |
| `PERMISSION_DENIED` 403 | Snackbar "Bạn không có quyền xuất tờ khai." + làm mới `permissions`; nút ẩn nếu mất quyền xem |
| `ENTITLEMENT_REQUIRED` 403 | Khối "Tính năng thuộc gói cao hơn" thay cả khối "Xuất tệp" |
| 404 | Snackbar "Không tìm thấy tờ khai." |
| Mạng | Snackbar "Không có kết nối mạng." nút bấm lại được |
| 500 | Snackbar "Không xuất được tệp. Hãy thử lại." |
| XEM THỬ | Không có nút (máy chủ chỉ xuất tờ khai đã lưu) |

### 7.9. Vùng chạm và thứ tự di chuyển (S4)
Back (48) → (cuộn qua các thẻ số liệu, không nhận focus) → khối gập "Theo ngành" và nhóm "[10a..e]" (hàng tiêu đề gập >= 48) → ô [15] → ô [16] → "Xuất Excel đối chiếu" (>= 48) → thanh đáy: nút trái → nút phải. Hai nút đáy cách nhau 12dp. Hộp thoại: nhận focus theo thứ tự trường → nút "Hủy" → nút xác nhận; nút "Hủy" luôn là nút an toàn (không phải mặc định bấm Enter).

### 7.10. Bốn trạng thái của S4

| Trạng thái | Hiển thị |
|---|---|
| Đang tải | `LoadingState` (spinner giữa), hero và tiêu đề vẫn hiện (từ tham số điều hướng) |
| Rỗng | Không áp dụng (luôn có dữ liệu). `404`: "Không tìm thấy tờ khai" `ArtEmptyState` + nút "Về danh sách" |
| Lỗi | Không tải được: `ArtErrorState` + "Thử lại". Thao tác ghi lỗi: theo bảng từng hộp thoại; lỗi nhẹ: Snackbar. Lỗi nhập: dưới ô |
| Thành công | Chốt: toast + chip ĐÃ CHỐT; nộp: toast + chip ĐÃ NỘP; bổ sung: toast + mở bản nháp mới; tạo nháp: toast. Giữ nguyên số đã nhập khi xoay màn hình (UI-18) |
| Vô hiệu | Chỉ `tax.view`: không có thanh đáy, hai ô [15], [16] chỉ đọc. Hết hạn/mất mạng: thanh đáy hiện, nút ghi mờ + dòng lý do; xuất Excel theo mục 7.8 |

### 7.11. Ngày cuối kỳ (chỉ để báo "chốt được từ ngày")
Máy khách chỉ suy ngày cuối kỳ để hiển thị và để làm mờ nút Chốt trước hạn: quý 1 = 31/03, quý 2 = 30/06, quý 3 = 30/09, quý 4 = 31/12; thông báo năm và quyết toán = 31/12 (ADR 7.4). Nút bật khi ngày hôm nay (giờ VN) **sau** ngày cuối kỳ. Quyết định cuối cùng là của máy chủ: nếu máy chủ vẫn trả `TAX_PERIOD_NOT_ENDED` (lệch đồng hồ) thì hiện thông báo ở D1 như bảng trên.

---

## 8. Chuỗi cần có (`res/values/strings_m11.xml`, tiền tố `m11_`)

Tái dùng khóa chung đã có: `common_confirm` ("Xác nhận"), `common_cancel` ("Hủy"), `common_save`, `common_entitlement_required`, `nav_tax` ("Kê khai thuế"). Mọi nhãn còn lại ở bảng dưới; không hardcode trong Compose.

### 8.1. Chung, điều hướng, banner
| Khóa | Nội dung |
|---|---|
| `m11_more_title` | Kê khai thuế |
| `m11_more_desc` | Tổng quan, hồ sơ và tờ khai thuế |
| `m11_banner_read_only` | Gói dịch vụ đã hết hạn. Chỉ xem được, không lập, chốt hay sửa được. |
| `m11_banner_offline` | Cần có mạng để lập, chốt hoặc sửa. Bạn vẫn xem được dữ liệu đã tải. |
| `m11_no_permission_title` | Bạn không có quyền |
| `m11_no_permission_message` | Tài khoản của bạn chưa được cấp quyền xem dữ liệu thuế. Hãy liên hệ chủ cửa hàng. |
| `m11_permission_denied_snack` | Bạn không có quyền thực hiện thao tác này |
| `m11_entitlement_title` | Tính năng thuộc gói cao hơn |
| `m11_retry` | Thử lại |
| `m11_err_network` | Không có kết nối mạng. Hãy kiểm tra Internet rồi thử lại. |
| `m11_err_generic` | Đã xảy ra lỗi. Hãy thử lại. |
| `m11_err_rule_set_missing` | Hệ thống thiếu bộ luật thuế cho kỳ này. Hãy liên hệ hỗ trợ. |
| `m11_year_chip` | %1$d |
| `m11_estimate_note` | Số ước tính, số chính thức là số trên tờ khai. |
| `m11_placeholder_none` | — |
| `m11_value_not_entered` | Chưa nhập |
| `m11_value_not_computed` | Chưa tính |

### 8.2. Nhãn trạng thái, nhóm, phương pháp
| Khóa | Nội dung |
|---|---|
| `m11_status_preview` | XEM THỬ |
| `m11_status_draft` | NHÁP |
| `m11_status_finalized` | ĐÃ CHỐT |
| `m11_status_submitted` | ĐÃ NỘP |
| `m11_status_superseded` | BẢN CŨ |
| `m11_status_overdue` | QUÁ HẠN |
| `m11_amendment_no` | Bổ sung lần %1$d |
| `m11_method_percent` | Theo % doanh thu |
| `m11_method_profit` | Theo lợi nhuận |
| `m11_group_up_to_exempt` | Dưới mức miễn thuế |
| `m11_group_above_exempt` | Phải nộp thuế |
| `m11_group_over_max` | Vượt phạm vi hệ thống |
| `m11_einvoice_not_required` | Không bắt buộc |
| `m11_einvoice_optional_registered` | Đã đăng ký (tự nguyện) |
| `m11_einvoice_required_pending` | Cần đăng ký |
| `m11_einvoice_registered` | Đã đăng ký |
| `m11_einvoice_deadline` | Hạn đăng ký %1$s |
| `m11_period_quarter` | Quý %1$d/%2$d |
| `m11_period_notice` | Thông báo doanh thu năm %1$d |
| `m11_period_settlement` | Quyết toán TNCN năm %1$d |

### 8.3. S1 Tổng quan (`m11_ov_`)
| Khóa | Nội dung |
|---|---|
| `m11_ov_title` | Kê khai thuế |
| `m11_ov_subtitle` | Năm %1$d |
| `m11_ov_revenue_cum` | Doanh thu lũy kế đến quý %1$d |
| `m11_ov_bar_exempt` | %1$s so với mốc miễn thuế %2$s |
| `m11_ov_bar_max` | %1$s so với mốc tối đa %2$s |
| `m11_ov_current_quarter` | Thuế ước tính quý %1$d |
| `m11_ov_revenue_period` | Doanh thu quý |
| `m11_ov_vat` | Thuế GTGT |
| `m11_ov_pit` | Thuế TNCN |
| `m11_ov_partial` | Chưa đủ ngành |
| `m11_ov_quarters_title` | Các quý trong năm |
| `m11_ov_quarter_row` | Quý %1$d |
| `m11_ov_einvoice_title` | Hóa đơn điện tử |
| `m11_ov_blocked_banner` | Có phần doanh thu chưa tính được thuế. Tờ khai năm nay chưa chốt được cho tới khi xử lý. |
| `m11_ov_unsupported_title` | Sản phẩm thuộc ngành chưa hỗ trợ |
| `m11_ov_unsupported_more` | và %1$d sản phẩm khác |
| `m11_ov_link_profile` | Hồ sơ thuế năm %1$d |
| `m11_ov_link_declarations` | Tờ khai năm %1$d |
| `m11_ov_empty_title` | Chưa có hồ sơ thuế năm %1$d |
| `m11_ov_empty_message` | Lập hồ sơ để biết cách tính thuế của bạn. |
| `m11_ov_empty_cta` | Lập hồ sơ thuế |
| `m11_ov_empty_view_only` | Cửa hàng chưa lập hồ sơ thuế cho năm này. |
| `m11_ov_error_title` | Không tải được tổng quan thuế |
| `m11_ov_desc` | Doanh thu lũy kế %1$s, thuế GTGT quý này %2$s, thuế TNCN quý này %3$s |

### 8.4. S2 Hồ sơ (`m11_prof_`)
| Khóa | Nội dung |
|---|---|
| `m11_prof_title` | Hồ sơ thuế |
| `m11_prof_method_title` | Phương pháp tính thuế TNCN |
| `m11_prof_method_forced` | Bắt buộc theo lợi nhuận |
| `m11_prof_method_forced_note` | Doanh thu năm trước trên 3 tỷ đồng nên năm này bắt buộc tính theo lợi nhuận. |
| `m11_prof_method_locked` | Đang bị khóa đến hết năm %1$d |
| `m11_prof_method_lock_note` | Chọn "Theo lợi nhuận" sẽ bị khóa đến hết năm %1$d. |
| `m11_prof_prior_title` | Doanh thu năm trước |
| `m11_prof_prior_label` | Doanh thu năm trước (đồng) |
| `m11_prof_prior_helper` | Hệ thống dùng số lớn hơn giữa dữ liệu của hệ thống và số bạn nhập. |
| `m11_prof_prior_effective` | Đang dùng: %1$s (%2$s) |
| `m11_prof_prior_src_data` | Dữ liệu hệ thống |
| `m11_prof_prior_src_manual` | Nhập tay |
| `m11_prof_prior_src_none` | Chưa có |
| `m11_prof_business_title` | Thông tin kinh doanh |
| `m11_prof_start_date_label` | Ngày bắt đầu kinh doanh |
| `m11_prof_start_date_clear` | Xóa ngày |
| `m11_prof_location_label` | Mã địa điểm kinh doanh |
| `m11_prof_provisional_title` | Tạm nộp thuế TNCN |
| `m11_prof_prov_industry` | Theo tỷ lệ ngành (mặc định) |
| `m11_prof_prov_profit` | Theo thuế suất lợi nhuận |
| `m11_prof_prov_none` | Không gợi ý |
| `m11_prof_prov_note` | Số tạm nộp chỉ là gợi ý, chưa có hướng dẫn thống nhất về công thức, cần đối chiếu với cơ quan thuế. |
| `m11_prof_reduction_title` | Giảm thuế |
| `m11_prof_pit_reduction` | Giảm 30% thuế TNCN |
| `m11_prof_pit_reduction_desc` | Theo quy định giảm thuế đang áp dụng |
| `m11_prof_vat_reduction` | Giảm 20% thuế GTGT |
| `m11_prof_vat_reduction_desc` | Mặc định tắt. Chỉ bật sau khi kế toán xác nhận; hết hiệu lực sau 31/12/2026. |
| `m11_prof_save` | Lưu hồ sơ |
| `m11_prof_saved` | Đã lưu hồ sơ thuế năm %1$d |
| `m11_prof_switch_title` | Chuyển sang tính thuế theo lợi nhuận? |
| `m11_prof_switch_message` | Bạn sẽ không đổi lại theo % doanh thu được đến hết năm %1$d. |
| `m11_prof_switch_confirm` | Xác nhận chuyển |
| `m11_prof_discard_title` | Bỏ thay đổi? |
| `m11_prof_discard_message` | Các thay đổi chưa lưu sẽ mất. |
| `m11_prof_discard_stay` | Ở lại |
| `m11_prof_discard_confirm` | Bỏ |
| `m11_prof_err_location` | Mã địa điểm chỉ gồm chữ, số và - _ / . |
| `m11_prof_err_amount_max` | Số tiền quá lớn |
| `m11_prof_err_method_locked` | Không đổi được phương pháp: đang trong thời gian khóa hoặc bị ép theo lợi nhuận. |
| `m11_prof_view_only_empty` | Chưa có hồ sơ thuế cho năm này. |

### 8.5. S3 Danh sách (`m11_list_`) và S3b (`m11_new_`)
| Khóa | Nội dung |
|---|---|
| `m11_list_title` | Tờ khai thuế |
| `m11_list_subtitle` | Năm %1$d |
| `m11_list_filter_type` | Loại |
| `m11_list_filter_status` | Trạng thái |
| `m11_list_all` | Tất cả |
| `m11_list_type_quarter` | Quý |
| `m11_list_type_notice` | Thông báo năm |
| `m11_list_type_settlement` | Quyết toán |
| `m11_list_due` | Hạn nộp %1$s |
| `m11_list_revenue` | Doanh thu |
| `m11_list_vat` | Thuế GTGT |
| `m11_list_pit` | Thuế TNCN |
| `m11_list_overpaid` | Nộp thừa |
| `m11_list_btn_create` | Lập tờ khai |
| `m11_list_btn_preview` | Xem thử tờ khai |
| `m11_list_empty_title` | Chưa có tờ khai nào cho năm %1$d |
| `m11_list_empty_message` | Lập tờ khai quý đầu tiên để xem số thuế phải nộp. |
| `m11_list_empty_cta` | Lập tờ khai đầu tiên |
| `m11_list_empty_view_only` | Chưa có tờ khai nào được lập. |
| `m11_list_filtered_empty` | Không có tờ khai khớp bộ lọc |
| `m11_list_clear_filter` | Xóa bộ lọc |
| `m11_list_error_title` | Không tải được danh sách tờ khai |
| `m11_list_load_more_error` | Không tải thêm được |
| `m11_new_title` | Lập tờ khai |
| `m11_new_year` | Năm |
| `m11_new_type` | Loại tờ khai |
| `m11_new_type_quarter` | Tờ khai quý (01/CNKD) |
| `m11_new_type_notice` | Thông báo doanh thu năm (01/TKN-CNKD) |
| `m11_new_type_notice_desc` | Dành cho doanh thu năm không quá mốc miễn thuế |
| `m11_new_type_settlement` | Quyết toán TNCN năm (02/CNKD-TNCN-QTT) |
| `m11_new_type_settlement_desc` | Chỉ dành cho hộ tính TNCN theo lợi nhuận |
| `m11_new_quarter` | Quý |
| `m11_new_quarter_n` | Quý %1$d |
| `m11_new_btn_create` | Tạo bản nháp |
| `m11_new_btn_preview` | Xem thử |
| `m11_new_created` | Đã tạo bản nháp |
| `m11_new_recomputed` | Đã tính lại bản nháp hiện có |
| `m11_new_err_finalized` | Kỳ này đã chốt. Hãy mở tờ khai đã chốt rồi chọn Lập bản bổ sung. |
| `m11_new_open_finalized` | Mở tờ khai đã chốt |
| `m11_new_err_profile` | Chưa có hồ sơ thuế năm %1$d. |
| `m11_new_open_profile` | Lập hồ sơ thuế |
| `m11_new_err_not_profit` | Quyết toán chỉ áp dụng cho hộ tính TNCN theo lợi nhuận. |
| `m11_new_err_above_exempt` | Doanh thu năm vượt mốc miễn thuế, không lập thông báo năm. Hãy lập tờ khai quý. |
| `m11_new_err_not_applicable` | Loại tờ khai này không áp dụng cho kỳ hoặc hồ sơ hiện tại. |

### 8.6. S4 Chi tiết (`m11_decl_`), chỉ tiêu (`m11_line_`, `m11_q_`)
| Khóa | Nội dung |
|---|---|
| `m11_decl_banner_preview` | Xem thử, chưa lưu. Số liệu có thể đổi cho tới khi bạn tạo bản nháp. |
| `m11_decl_banner_draft` | Bản nháp, chưa phải số chính thức. |
| `m11_decl_banner_source_changed` | Dữ liệu nguồn đã đổi sau khi chốt. Tờ khai này không tự thay đổi; muốn đổi số hãy lập bản bổ sung. |
| `m11_decl_banner_blocked` | Tờ khai có phần chưa chốt được. |
| `m11_decl_summary_title` | Tóm tắt |
| `m11_decl_revenue` | Doanh thu |
| `m11_decl_vat` | Thuế GTGT phải nộp |
| `m11_decl_pit` | Thuế TNCN phải nộp |
| `m11_decl_pit_reduction` | Đã giảm thuế TNCN |
| `m11_decl_overpaid` | Nộp thừa |
| `m11_decl_due` | Hạn nộp %1$s |
| `m11_decl_warnings_title` | Cảnh báo |
| `m11_decl_warnings_none` | Không có cảnh báo. |
| `m11_decl_lines_title` | Chỉ tiêu |
| `m11_decl_inputs_title` | Số liệu bạn nhập |
| `m11_decl_inputs_unsaved` | Chưa tính lại |
| `m11_decl_prov_note` | Số tạm nộp chỉ là gợi ý, chưa có hướng dẫn thống nhất về công thức, cần đối chiếu với cơ quan thuế. |
| `m11_decl_meta_rule_set` | Bộ luật %1$s |
| `m11_decl_meta_engine` | Phiên bản tính %1$s |
| `m11_decl_meta_hash` | Mã số liệu %1$s |
| `m11_decl_meta_finalized` | Chốt lúc %1$s |
| `m11_decl_meta_submitted` | Nộp lúc %1$s |
| `m11_decl_meta_ref` | Mã tiếp nhận %1$s |
| `m11_decl_btn_recompute` | Tính lại |
| `m11_decl_btn_save_draft` | Lưu thành bản nháp |
| `m11_decl_btn_finalize` | Chốt tờ khai |
| `m11_decl_btn_submitted` | Ghi nhận đã nộp |
| `m11_decl_btn_amend` | Lập bản bổ sung |
| `m11_decl_why_read_only` | Gói đã hết hạn nên chưa thực hiện được. |
| `m11_decl_why_offline` | Cần có mạng để thực hiện. |
| `m11_decl_why_blocked` | Cần xử lý phần chặn chốt trước. |
| `m11_decl_why_unsaved` | Hãy tính lại số bạn vừa nhập trước khi chốt. |
| `m11_decl_why_period` | Chốt được từ ngày %1$s |
| `m11_decl_recomputed` | Đã tính lại. Hãy xem số mới rồi chốt. |
| `m11_decl_finalized_done` | Đã chốt tờ khai %1$s |
| `m11_decl_not_found_title` | Không tìm thấy tờ khai |
| `m11_decl_back_to_list` | Về danh sách |
| `m11_decl_error_title` | Không tải được tờ khai |
| `m11_decl_quarter_title` | Quý %1$d |
| `m11_decl_quarter_not_computed` | Quý này chưa tính được thuế (ngoài phạm vi hệ thống). |
| `m11_decl_industry_title` | Theo ngành |
| `m11_decl_industry_vat_reduced` | (giảm VAT 20%%) |
| `m11_decl_notice_revenue` | Doanh thu năm |
| `m11_decl_in15_label` | [15] Số thuế TNCN đã tạm nộp trong năm |
| `m11_decl_in15_helper` | Chỉ nhập số bạn đã nộp thực tế. Số gợi ý của hệ thống không được dùng ở đây. |
| `m11_decl_in15_suggested` | Gợi ý hệ thống: %1$s (chỉ để tham khảo) |
| `m11_decl_in15_required` | Nhập số thuế đã tạm nộp trong năm (bắt buộc khi doanh thu năm trên mốc miễn thuế). |
| `m11_decl_in16_label` | [16] Số thuế được giảm do thiên tai, dịch bệnh |
| `m11_decl_in16_helper` | Theo quyết định của cơ quan thuế. |
| `m11_decl_in_err_max` | Số tiền quá lớn |

Nhãn chỉ tiêu quyết toán: `m11_line_l09` "Doanh thu bán hàng hóa, dịch vụ", `m11_line_l10` "Các khoản chi được trừ", `m11_line_l10a` "Chi phí nhóm a", `m11_line_l10b` .. `m11_line_l10e` (nhóm b, c, d, đ, e), `m11_line_l11` "Thu nhập tính thuế", `m11_line_l12` "Thuế suất", `m11_line_l13` "Số thuế TNCN phát sinh", `m11_line_l13_zero_note` "Bằng 0 vì chi phí lớn hơn doanh thu", `m11_line_l13a` "Giảm thuế TNCN 30%", `m11_line_l13a_note` "Chỉ tiêu nội bộ, mẫu chính thức không có dòng này", `m11_line_l14` "Số thuế đã khấu trừ", `m11_line_l15` "Số thuế đã tạm nộp trong năm", `m11_line_l16` "Số thuế được giảm do thiên tai, dịch bệnh", `m11_line_l17` "Tổng số thuế còn phải nộp", `m11_line_l18` "Số thuế được miễn (từ 50.000 đồng trở xuống)", `m11_line_l19` "Số thuế còn phải nộp sau miễn", `m11_line_l20` "Số thuế nộp thừa". Mã chỉ tiêu hiển thị bên trái (`[09]`..`[20]`) là hằng không dịch, đặt trong `m11_line_code_*` hoặc bảng ánh xạ cố định (không hardcode trong Compose).

Nhãn khối quý: `m11_q_revenue_cum` "Doanh thu lũy kế", `m11_q_revenue_period` "Doanh thu trong quý", `m11_q_vat_cum` "Thuế GTGT lũy kế", `m11_q_vat_period` "Thuế GTGT trong quý", `m11_q_pit_cum` "Thuế TNCN lũy kế", `m11_q_pit_period` "Thuế TNCN trong quý", `m11_q_pit_reduced_cum` "Thuế TNCN lũy kế sau giảm", `m11_q_pit_reduced_period` "Thuế TNCN trong quý sau giảm", `m11_q_prov_cum` "Tạm nộp lũy kế (gợi ý)", `m11_q_prov_period` "Tạm nộp trong quý (gợi ý)", `m11_q_prov_reduced_cum` "Tạm nộp lũy kế sau giảm (gợi ý)", `m11_q_prov_reduced_period` "Tạm nộp trong quý sau giảm (gợi ý)".

### 8.7. Hộp thoại D1, D2, D3 (`m11_fin_`, `m11_sub_`, `m11_amend_`)
| Khóa | Nội dung |
|---|---|
| `m11_fin_title` | Chốt tờ khai %1$s |
| `m11_fin_message` | Sau khi chốt, số liệu bị khóa. Muốn đổi phải lập tờ khai bổ sung. |
| `m11_fin_warnings_left` | Còn %1$d cảnh báo chưa xử lý |
| `m11_fin_confirm` | Chốt tờ khai |
| `m11_fin_err_period` | Kỳ thuế chưa kết thúc. Chốt được từ ngày %1$s. |
| `m11_fin_err_stale` | Số liệu nguồn đã đổi so với bản bạn đang xem. Hãy tính lại và xem lại số trước khi chốt. |
| `m11_fin_recompute` | Tính lại và xem |
| `m11_fin_err_scope` | Tờ khai có phần ngoài phạm vi hỗ trợ, chưa chốt được. |
| `m11_fin_err_scope_products` | Sản phẩm liên quan: |
| `m11_fin_err_already` | Tờ khai này đã được chốt trước đó. |
| `m11_fin_err_not_applicable` | Loại tờ khai này không áp dụng cho hồ sơ hoặc doanh thu hiện tại. |
| `m11_fin_err_profile` | Chưa có hồ sơ thuế của năm này. |
| `m11_fin_err_network` | Không có kết nối mạng. Chưa chốt được. |
| `m11_fin_close` | Đóng |
| `m11_sub_title` | Ghi nhận đã nộp trên cổng thuế |
| `m11_sub_date_label` | Ngày nộp |
| `m11_sub_ref_label` | Mã tiếp nhận |
| `m11_sub_ref_helper` | Mã bạn nhận được trên cổng thuế điện tử. |
| `m11_sub_confirm` | Ghi nhận |
| `m11_sub_done` | Đã ghi nhận đã nộp |
| `m11_sub_err_date` | Ngày nộp không được trước ngày chốt hoặc ở tương lai. |
| `m11_sub_err_ref` | Mã tiếp nhận phải từ 1 đến 100 ký tự. |
| `m11_sub_err_latest` | Chỉ ghi nhận đã nộp cho bản mới nhất của kỳ. |
| `m11_sub_err_not_finalized` | Tờ khai chưa chốt, chưa ghi nhận đã nộp được. |
| `m11_sub_err_already` | Tờ khai đã được ghi nhận đã nộp với thông tin khác. |
| `m11_amend_title` | Lập bản bổ sung |
| `m11_amend_message` | Lập tờ khai bổ sung lần %1$d cho %2$s? Bản hiện tại vẫn được giữ nguyên trong lịch sử. Số liệu của bản mới được tính lại từ dữ liệu hiện tại. |
| `m11_amend_confirm` | Lập bản bổ sung |
| `m11_amend_done` | Đã lập bản bổ sung lần %1$d |
| `m11_amend_err_draft` | Kỳ này đang có bản nháp. Hãy hoàn tất hoặc chốt bản nháp trước. |
| `m11_amend_open_list` | Về danh sách |
| `m11_amend_err_latest` | Có bản mới hơn của kỳ này (bổ sung lần %1$d). |
| `m11_amend_open_latest` | Mở bản mới nhất |

### 8.8. Xuất Excel (`m11_exp_`)
| Khóa | Nội dung |
|---|---|
| `m11_exp_btn` | Xuất Excel đối chiếu |
| `m11_exp_btn_busy` | Đang xuất... |
| `m11_exp_note` | Bảng đối chiếu, không phải mẫu nộp thuế. Bản nháp có chữ NHÁP. |
| `m11_exp_share_title` | Chia sẻ bảng đối chiếu |
| `m11_exp_err_rate` | Đang có lượt xuất khác. Hãy thử lại sau vài giây. |
| `m11_exp_err_permission` | Bạn không có quyền xuất tờ khai. |
| `m11_exp_err_not_found` | Không tìm thấy tờ khai. |
| `m11_exp_err_server` | Không xuất được tệp. Hãy thử lại. |
| `m11_exp_needs_network` | Cần có mạng để xuất tệp. |

### 8.9. Cảnh báo (`m11_sev_*`, `m11_warn_*`)
Mức: `m11_sev_info` THÔNG TIN, `m11_sev_warning` CẢNH BÁO, `m11_sev_critical` NGHIÊM TRỌNG, `m11_sev_blocking` CHẶN CHỐT. Phụ tố quý: `m11_warn_quarter_prefix` "Quý %1$d: ". Mã chưa biết: `m11_warn_unknown` "Cảnh báo (mã %1$s)".

Nhãn mã (khớp `books/warning_labels.py` để Excel và màn hình dùng cùng chữ; chỗ có tham số ghi `%n$s`):

| Khóa | Nội dung |
|---|---|
| `m11_warn_near_exempt_threshold` | Doanh thu gần ngưỡng miễn thuế |
| `m11_warn_exempt_threshold_exceeded` | Doanh thu vượt ngưỡng miễn thuế từ quý %1$s |
| `m11_warn_near_pct_max` | Doanh thu gần mức tối đa của phương pháp theo tỷ lệ |
| `m11_warn_over_pct_max` | Doanh thu vượt mức tối đa của phương pháp theo tỷ lệ. Hệ thống không tính tự động phần vượt. |
| `m11_warn_over_pct_max_forced` | Năm sau bắt buộc tính theo lợi nhuận. |
| `m11_warn_negative_quarter_vat` | Thuế GTGT trong quý âm |
| `m11_warn_negative_quarter_pit` | Thuế TNCN trong quý âm |
| `m11_warn_negative_quarter_provisional` | Số tạm nộp trong quý âm |
| `m11_warn_negative_net_revenue` | Doanh thu ròng âm (trả hàng nhiều hơn bán) |
| `m11_warn_negative_net_cogs` | Giá vốn ròng âm |
| `m11_warn_unsupported_industry` | Ngành %1$s: doanh thu %2$s chưa được tính thuế |
| `m11_warn_vat_rate_unverified` | Thuế suất GTGT chưa được xác nhận |
| `m11_warn_vat_reduction_not_applied` | Chưa áp dụng giảm thuế GTGT |
| `m11_warn_provisional_is_suggestion` | Số tạm nộp chỉ là gợi ý |
| `m11_warn_provisional_paid_required` | Cần nhập số thuế đã tạm nộp trong năm |
| `m11_warn_settlement_not_required` | Không phải quyết toán thuế |
| `m11_warn_profile_missing` | Chưa có hồ sơ thuế của năm |
| `m11_warn_prior_year_revenue_missing` | Chưa có doanh thu năm trước |
| `m11_warn_einvoice_registration_required` | Cần đăng ký hóa đơn điện tử, hạn %1$s |
| `m11_warn_einvoice_registration_overdue` | Đã quá hạn đăng ký hóa đơn điện tử (hạn %1$s) |
| `m11_warn_einvoice_missing` | Có %1$s hóa đơn bán chưa có hóa đơn điện tử |
| `m11_warn_snapshot_rate_mismatch` | Thuế suất trên %1$s dòng hóa đơn khác bộ luật hiện hành |
| `m11_warn_expenses_excluded` | Có %1$s khoản chi không được trừ |
| `m11_warn_duplicate_document_ref` | Trùng số chứng từ chi phí %1$s (%2$s khoản) |
| `m11_warn_method_conflict` | Phương pháp tính thuế trong hồ sơ khác phương pháp bắt buộc |
| `m11_warn_source_changed_after_finalize` | Dữ liệu nguồn đã đổi sau khi chốt tờ khai |
| `m11_warn_expense_exceeds_revenue` | Chi phí lớn hơn doanh thu: thuế TNCN phát sinh tính bằng 0 |
| `m11_warn_deduction_overlap_cogs` | Chi phí nhóm a) có thể trừ trùng với giá vốn hàng bán. Hãy kiểm tra lại. |

### 8.10. Bảng ánh xạ mã lỗi → khóa chuỗi chuyên biệt
Xem mục 9; khóa nằm ở các nhóm trên (`m11_new_err_*`, `m11_fin_err_*`, `m11_sub_err_*`, `m11_amend_err_*`, `m11_exp_err_*`, `m11_prof_err_*`).

---

## 9. Bảng ánh xạ: endpoint → màn → mã lỗi → thông báo

Tất cả endpoint nằm dưới `/api/v1/tax`. Lỗi chung (xử lý toàn cục, AGENT_FRONTEND 6.4; không lặp ở từng dòng): `401 AUTH_TOKEN_*` (về đăng nhập), `403 PERMISSION_DENIED` (Snackbar `m11_permission_denied_snack`, làm mới quyền), `403 SUBSCRIPTION_READ_ONLY` (biểu ngữ, đóng hộp đang mở nhưng giữ dữ liệu), `403 ENTITLEMENT_REQUIRED` (`m11_entitlement_title`), mạng (`m11_err_network`), `429 RATE_LIMITED` (ngoài export: Snackbar `m11_err_generic`), `5xx` (khối lỗi + "Thử lại").

| Endpoint | Quyền | Màn / nút | Mã lỗi riêng (HTTP) | Thông báo, vị trí |
|---|---|---|---|---|
| `GET /summary?year=` | view | S1 | `TAX_RULE_SET_MISSING` (500), `TAX_RULE_SET_AMBIGUOUS` (500) | Khối lỗi S1 + "Thử lại" (`m11_err_rule_set_missing`) |
| `GET /profiles/{year}` | view | S1 (nền), S2 | như trên | Khối lỗi + "Thử lại" |
| `PUT /profiles/{year}` | manage | S2 "Lưu hồ sơ" | `TAX_METHOD_LOCKED` (422); `VALIDATION_FAILED` (400) | Dưới phân đoạn phương pháp (`m11_prof_err_method_locked` hoặc thông báo máy chủ); dưới ô theo `fields[].field`, con trỏ về ô |
| `GET /declarations` | view | S3 | — (lỗi chung) | Trang đầu: khối lỗi; tải thêm: hàng lỗi; làm mới: Snackbar |
| `POST /declarations/preview` | view | S3b "Xem thử" | `TAX_PROFILE_REQUIRED` (422 chỉ với một số luồng), `TAX_DECLARATION_NOT_APPLICABLE` (422), `TAX_PERIOD_INVALID` (400), `TAX_RULE_SET_MISSING` (500) | Trong bảng S3b, dưới nhóm loại (mục 6.3) |
| `POST /declarations` | manage | S3b "Tạo bản nháp"; S4 "Tính lại", "Lưu thành bản nháp" | `TAX_PROFILE_REQUIRED` (422), `TAX_DECLARATION_NOT_APPLICABLE` (422), `TAX_DECLARATION_FINALIZED` (409, `details.declaration_id`), `TAX_DRAFT_EXISTS` (409), `TAX_PERIOD_INVALID` (400), `VALIDATION_FAILED` (400: `manual_inputs` ở loại không phải quyết toán) | S3b: mục 6.3. S4 "Tính lại": Snackbar kèm thông báo máy chủ; `VALIDATION_FAILED` về ô [15]/[16] |
| `GET /declarations/{id}` | view | S4 | 404 | `ArtEmptyState` "Không tìm thấy tờ khai" + "Về danh sách" |
| `POST /declarations/{id}/finalize` | manage | D1 | `TAX_PERIOD_NOT_ENDED` (422), `TAX_DRAFT_STALE` (409), `TAX_OUT_OF_SCOPE` (422), `TAX_DECLARATION_FINALIZED` (409), `TAX_DECLARATION_NOT_APPLICABLE` (422), `TAX_PROFILE_REQUIRED` (422), 404 | Trong hộp D1, bảng ở mục 7.5 |
| `POST /declarations/{id}/amend` | manage | D3 | `TAX_DRAFT_EXISTS` (409), `TAX_NOT_LATEST_AMENDMENT` (409, `details.latest_id`), `TAX_PROFILE_REQUIRED` (422), 404 | Trong hộp D3, bảng ở mục 7.7 |
| `POST /declarations/{id}/submitted` | manage | D2 | `TAX_DECLARATION_NOT_FINALIZED` (409), `TAX_DECLARATION_FINALIZED` (409), `TAX_NOT_LATEST_AMENDMENT` (409), `VALIDATION_FAILED` (400: `submitted_at`, `submission_ref`), 404 | Trong hộp D2, bảng ở mục 7.6 |
| `GET /declarations/{id}/export?format=xlsx` | view | S4 "Xuất Excel đối chiếu" | `RATE_LIMITED` (429), `PERMISSION_DENIED` (403), `ENTITLEMENT_REQUIRED` (403), 404, `VALIDATION_FAILED` (400, không xảy ra: luôn gửi xlsx) | Snackbar (mục 7.8) |

Mã M11 không dùng ở lát này (thuộc lát sau): `TAX_CODE_*`, `EINVOICE_*`, `TAX_RULE_SET_NOT_FOUND` (cấu hình bộ luật).

---

## 10. Ánh xạ với spec, ADR và bảng kiểm UI

| Thành phần | Tham chiếu |
|---|---|
| Hai cờ quyền, `GET` cần view hoặc manage, ghi cần manage | spec mục 16 điểm 14; ADR 7.1; AGENT_FRONTEND 2.4, 4; UI-06, UI-07 |
| Thuê bao hết hạn: xem, xem thử, xuất vẫn được; ghi bị chặn | spec mục 16 điểm 15, 47; ADR 7.2; AGENT_FRONTEND 6.2; UI-09 |
| Mất mạng: nút ghi mờ, không offline | AGENT_FRONTEND 2.6, 6.3; UI-01 |
| Phương pháp TNCN bị ép/khóa, 422 khóa | spec 4.2 và mục 16 điểm 20; ADR 7.5 `TAX_METHOD_LOCKED` |
| Giảm VAT 20% mặc định tắt | spec mục 16 điểm 17, 36 |
| Thanh tiến độ mốc 1 tỷ, 3 tỷ; nhóm hiện tại; thuế ước tính | spec mục 9 (màn tổng quan), mục 6 |
| Ba loại tờ khai, hạn nộp, vòng đời DRAFT → FINALIZED → SUBMITTED | spec 4.3; ADR 7.4 |
| Chốt theo `inputs_hash`, `TAX_DRAFT_STALE` buộc xem lại | ADR 7.4, 8; spec mục 16 điểm 30 |
| `TAX_OUT_OF_SCOPE` do cảnh báo BLOCKING, kèm danh sách sản phẩm | spec mục 16 điểm 11, 33; ADR 7.4, 7.5 |
| Doanh thu năm <= 1 tỷ chưa nhập [15]: không chặn, coi 0 | spec mục 16 điểm 19, 37 |
| [15] chỉ lấy số thực tế, số gợi ý chỉ tham khảo; dòng lưu ý cố định | spec 3.6.1 điều 2, 3 |
| Chỉ tiêu [09] đến [20], [13a] nội bộ | spec 3.6.2 và mục 16 điểm 22; `declaration_sheet.py` |
| [09a..c], [21..24], mục B chưa làm | spec mục 16 điểm 35 |
| `EXPENSE_EXCEEDS_REVENUE`, `DEDUCTION_OVERLAP_COGS` không chặn | spec mục 16 điểm 34, 43 |
| Amend chỉ từ bản mới nhất; nộp chỉ bản mới nhất; nộp không trước chốt | spec mục 16 điểm 29; ADR 7.4 |
| Bản nháp có chữ NHÁP trên Excel; xuất tối đa 1 lượt mỗi cửa hàng, 429 | BR-TAX-05; ADR 7.3; spec mục 16 điểm 48 |
| Nhãn chữ kèm màu cho mọi trạng thái | UI-16 (nguyên tắc), UI-25 |
| Giữ dữ liệu khi xoay màn hình; chặn bấm đúp | UI-18, UI-02; AGENT_FRONTEND 8.4 |
| Hộp thoại xác nhận chốt kỳ thuế, nút hủy an toàn | ui-designer mục 2 (chốt kỳ thuế); UISkill 3.2 |
| Không có nút ghi nợ, không có nút đồng bộ | UI-05, UI-16 (không áp dụng ở lát này) |

Đề xuất mã kiểm cho QA (số thứ tự do QA đặt): (a) STAFF không cờ thuế không thấy hàng menu, vào bằng liên kết sâu được màn "Bạn không có quyền" và không có cuộc gọi API; (b) `tax.view` không thấy nút ghi, xem thử và xuất được; (c) hết hạn: biểu ngữ + nút ghi mờ, xuất được; (d) mất mạng: nút ghi và xuất mờ; (e) Chốt khi quý chưa kết thúc: nút mờ kèm "Chốt được từ ngày"; nếu vẫn gọi thì D1 hiện `TAX_PERIOD_NOT_ENDED`; (f) `TAX_DRAFT_STALE`: không tự chốt, phải xem số mới; (g) `TAX_OUT_OF_SCOPE` liệt kê sản phẩm, biểu ngữ chặn; (h) quyết toán doanh thu năm trên mốc mà [15] rỗng: lỗi ở ô [15]; (i) xuất Excel hai lần liên tiếp: lần hai `RATE_LIMITED` hiện Snackbar; (j) bản bổ sung từ bản không mới nhất: nút "Mở bản mới nhất".

---

## 11. Đề xuất, chưa duyệt

1. Nút "Dùng số gợi ý" cạnh ô [15] để điền nhanh `pit_provisional_suggested`. Chưa đưa vào vì spec 3.6.1 nói [15] chỉ lấy số thực tế.
2. Chạm vào sản phẩm trong danh sách "ngành chưa hỗ trợ" để mở chi tiết sản phẩm sửa nhóm ngành (cần `product.write`). Spec mục 16 điểm 33 nói đổi nhóm **không** gỡ được cảnh báo cho phần đã bán nên chưa chắc có ích.
3. Chuỗi liên kết bản bổ sung (bản gốc, lần 1, lần 2) trong S4 dùng `supersedes_id`; v1 chỉ hiển thị "Bổ sung lần N".
4. Chấm nhắc trên hàng "Kê khai thuế" ở menu Thêm khi có tờ khai quá hạn chưa nộp.
5. Lưu tệp Excel vào Tải xuống thay vì chỉ chia sẻ.
6. Chạm vào quý ở S1 để nhảy tới tờ khai quý đó.

---

## 12. Câu hỏi mở cho chủ dự án

1. **Đường vào**: duyệt hàng "Kê khai thuế" trong menu Thêm, không thêm tab thanh dưới (giống quyết định C-1 của M9)?
2. **Cờ `tax.view`**: màn "Phân quyền nhân viên" (`PermissionSection`, `PermissionLabel`) chưa có `tax.view` nên ADMIN chưa cấp được cho MANAGER. Việc này nằm ngoài lát tờ khai nhưng chặn người dùng chỉ-xem; ai làm và khi nào?
3. **Mã chỉ tiêu 01/CNKD**: spec chưa chốt mã cột (Q-F1 trong `m11-forms.md`). Tờ khai quý hiện chỉ hiện nhãn, không kèm `[xx]`. Chấp nhận cho tới khi có mã?
4. **Nhãn [D]** ở dòng lưu ý tạm nộp (spec 3.6.1 điều 3 yêu cầu "cùng nhãn [D]"): có hiển thị chữ "[D]" cho người dùng cuối không, hay đổi thành nhãn dễ hiểu như "Dự kiến"?
5. **Xuất Excel**: chỉ mở bảng chia sẻ hệ thống (đề xuất) hay phải lưu thẳng vào thư mục Tải xuống?
6. **Năm hợp lệ**: dải năm chọn được là 2026 đến năm hiện tại và ngày bắt đầu kinh doanh từ 01/01/2000 đến hôm nay có phù hợp không (cờ giảm thuế chỉ có hiệu lực 2026 trở đi)?
7. **Làm mờ nút Chốt trước hạn**: để máy làm mờ theo giờ Việt Nam (đề xuất, kèm dòng "Chốt được từ ngày"), hay luôn cho bấm rồi để máy chủ trả `TAX_PERIOD_NOT_ENDED`?
8. **Backend nên bổ sung** để giao diện không đoán (người làm backend quyết): (a) `TAX_DRAFT_EXISTS` kèm `details.declaration_id`; (b) chi tiết tờ khai trả thêm `is_latest` (hoặc `latest_id`) để ẩn nút "Lập bản bổ sung" và "Ghi nhận đã nộp" ở bản cũ; (c) chi tiết/danh sách trả cờ quá hạn thay vì máy tự so `due_date`.
9. **Công tắc giảm VAT 20%**: cho bật ở giao diện kèm cảnh báo (đề xuất), hay ẩn hẳn tới khi kế toán xác nhận (spec mục 16 điểm 36)?
10. **Ngày nộp** ở D2 chỉ chọn ngày (không giờ), gửi 23:59:59 giờ Việt Nam cho ngày trước và giờ hiện tại cho hôm nay. Chấp nhận không?
11. **Cảnh báo `EINVOICE_*`** hiển thị ở tổng quan và hồ sơ nhưng chưa có nút xử lý (màn hóa đơn điện tử là lát sau): ghi chú "Xử lý ở mục Hóa đơn điện tử" có đủ không, hay ẩn các cảnh báo này cho tới khi có màn đó?

# M11 — Nâng cấp thị giác (Visual Polish): Thuế và tờ khai

- Phiên bản: 1.0 (UI/UX, 2026-11-18). Đặc tả mô tả, **không có mã Compose**; Dev-frontend cài đặt tuần tự theo gói P0..P9 (mục 6).
- Phạm vi: chỉ thị giác, bố cục, trạng thái. **Không đổi luồng, quyền, API, mã lỗi, nghiệp vụ.** Một ngoại lệ có chủ ý: thêm trạng thái "ngoài phạm vi hỗ trợ" của S2 và bỏ lựa chọn phương pháp lợi nhuận (mục 4.2), theo thay đổi phạm vi M11 "chỉ tính theo doanh thu".
- Tương thích: `m11-tax-declaration-ui.md` thắng ở phần hành vi/quyền/chuỗi nghiệp vụ; file này thắng ở phần hình thức. Cùng ngôn ngữ với `m9-visual-polish.md` (thẻ có chiều sâu nhẹ, số tiền là nhân vật chính, tông theo nghĩa).
- Đầu vào đã đọc: ảnh `C:\gtmp\qa_m11\*` (đã xem a1, b1, c1, d1, e1, f1, g1, h1, i1, j1, l1, n1, u1; `p1.png` rỗng, bỏ qua; chưa thấy ảnh riêng của hộp D3 nên D3 đánh giá theo mã), mã `ui/feature/tax/**`, `ui/theme/{Dimens,Color,SemanticContent,Type}.kt`, `ui/common/{AppSectionCard,AppSurfaceCard,AppStatusChip,ArtStates,SkeletonRows,AppSegmentedControl}.kt`, tham chiếu M9 `cashbook/report/components/ReportSections.kt` (thẻ "Tồn cuối kỳ" + thẻ Thu/Chi) và ảnh `u1.png`.
- Quy ước nhãn: **[MỚI]** thành phần/token cần tạo; **[SỬA]** sửa thành phần có sẵn (chỉ thêm tham số có mặc định = hành vi cũ khi thành phần dùng ở module khác); **[GIỮ]** giữ nguyên.
- Quy tắc xuyên suốt: không hardcode màu (hex chỉ ở `Color.kt`), không `fontSize` rời (dùng `MaterialTheme.typography` / `MoneyTextStyles`), không chuỗi cứng (mọi chữ nằm `strings_m11.xml`), không `dp` rời cho khoảng cách/bo góc (dùng `PosSpacing`, `PosRadius`, `PosElevation`, và `PosSize` mới ở mục 3.1). Vùng chạm tối thiểu 48dp, lề 16dp, không nút ghi nợ.

---

## 0. Phương hướng thị giác (tóm tắt)

Hiện M11 đúng chức năng nhưng "phẳng và nhiều chữ": mọi dòng cùng cỡ, thẻ chung một kiểu, số tiền thuế phải nộp (thứ người dùng cần nhất) không nổi hơn nhãn, trạng thái được báo bằng khối chữ dài thay vì chip + màu + icon. M9 (sổ quỹ) đã có ngôn ngữ đẹp hơn. Hướng cho M11, tên gọi **"Tờ khai như phiếu thu thuế"**:

1. **Một con số nổi nhất mỗi màn**: S1 = doanh thu lũy kế; S3 = số thuế phải nộp ở từng thẻ; S4 = tổng thuế phải nộp (GTGT + TNCN). Các số còn lại là phụ.
2. **Trạng thái nhìn là biết** bằng một ngôn ngữ chip thống nhất (chữ + icon + tông; nền tonal; chữ đạt 4,5:1 ở cả sáng và tối).
3. **Thẻ tonal đồng nhất** ở chế độ tối (bỏ tình trạng "thẻ tóm tắt tonal, thẻ mục viền mảnh" đang lẫn nhau).
4. **Bảng chỉ tiêu đọc như bảng**: nhãn trái, số thẳng cột phải, vạch phân cách mảnh, nhóm có tiêu đề.
5. **Cảnh báo gọn**: gom theo mức, không mỗi cảnh báo một khung to; "chặn chốt" nổi bật đúng một lần.

---

## 1. Đánh giá hiện trạng (từ ảnh và mã)

Đo trên ảnh 900x2000 hiển thị (2,5 px = 1dp). Mức: **Cao** = ảnh hưởng đọc số/ra quyết định hoặc sai lệch ngôn ngữ chung; **TB**; **Thấp**.

### 1.1. Lỗi xuyên màn (gốc ở thành phần dùng chung)

| # | Quan sát (bằng chứng) | Mức |
|---|---|---|
| V-01 | **Thẻ không đồng nhất ở chế độ tối.** `AppSurfaceCard` (hero tóm tắt, biểu ngữ) dùng nền tonal `surfaceContainer(High)` không viền, còn `AppSectionCard` (Chi tiêu, Thuế ước tính, Các quý, mọi thẻ hồ sơ) dùng `surface` + viền `outlineVariant` + bo 20dp cố định (`f1/h1/n1/j1`: thẻ "Chi tiêu" gần trùng nền, chỉ có viền; thẻ phía trên là khối xám xanh). Cùng một màn có hai ngôn ngữ thẻ. | Cao |
| V-02 | **Chip trạng thái chữ thiếu tương phản ở giao diện sáng.** `AppStatusChip` tô chữ bằng `SemanticSuccess/Warning/Info` thô (comment ở `SemanticContent.kt` đã tự ghi các màu này "không đủ tương phản làm chữ"). Ảnh `d1`/`e1` (sáng): chip "Đang bị khóa đến hết năm 2027" xanh dương nhạt trên nền xanh nhạt, chữ vàng "NHÁP" trên nền vàng nhạt sẽ dưới 4,5:1. | Cao |
| V-03 | **Chip trên hero teal (S4) dính mép dưới và mờ.** `f1/g1/n1`: hàng "NHÁP", "Bổ sung lần 1" nằm sát đường cong đáy hero (y 248-293, hero kết thúc y 293), nền bán trong suốt xám trên teal, chữ nhỏ; trông như bị cắt. | TB |
| V-04 | **Số không thẳng cột phải.** `f1` (Quý 3 mở): "0 đ" của các dòng chỉ tiêu nằm ở giữa (x≈570-617) trong khi số ở thẻ tóm tắt phía trên căn phải (x≈830). Nguyên nhân khả dĩ: `TaxLineRow` đặt `MoneyText(... autoSize=true, textAlign=End, Modifier.width(120.dp))` nhưng `MoneyText` tự co cỡ chữ không căn theo `textAlign` trong hộp rộng cố định; ngoài ra `width(120.dp)`, `width(46.dp)` là dp rời. | Cao |
| V-05 | **Nút đáy bị vô hiệu quá mờ ở giao diện tối.** `g1/j1/n1`: "Chốt tờ khai" mờ gần trùng nền thanh đáy (chữ xám tối trên nền xám tối), người dùng không nhận ra đây là nút chính; lý do mờ chỉ là một dòng `labelMedium` xám ngay trên nút (`n1`: "Chốt được từ ngày 01/01/2027"). | Cao |
| V-06 | **Khoảng trắng dọc không đều.** Hàng dòng chỉ tiêu cao ≈ 105 px (42dp) nhưng chữ chỉ cao 20dp, không vạch phân cách: mắt khó dóng nhãn với số (`f1`, `h1`). Ngược lại ba thẻ cảnh báo (`n1`) mỗi thẻ ≈ 63dp chỉ để một câu. | TB |
| V-07 | **Tải = vòng quay giữa màn** ở S1/S2/S4 (`LoadingState`), trong khi S3 có skeleton. Hai kiểu tải cho cùng loại màn nội dung dài; skeleton S3 là khuôn "avatar + 2 dòng + số" của M9, không giống thẻ tờ khai thật. | TB |
| V-08 | **Lỗi/rỗng đúng cấu trúc nhưng thiếu ngữ cảnh.** `d1`: khối lỗi mạng ở giữa trống rỗng, hàng chip năm "2026" còn lơ lửng phía trên, không có gì cho thấy bố cục thật. Rỗng dùng `EmptyArt(badges=false)` icon xám: đúng nhưng không gợi bước tiếp bằng hình khác nhau cho từng màn. | Thấp |
| V-09 | **Chuỗi thành phần chiều dài tự do làm vỡ tiêu đề**: tiêu đề thẻ "Phương pháp tính thuế TNCN" xuống 2 dòng (`e1`, font lớn), nhãn đoạn "Theo % doanh thu"/"Theo lợi nhuận" xuống 2 dòng; tiêu đề hộp D2 xuống 2 dòng (`h1`). Thẻ mục chưa có `maxLines`/rút gọn. | TB |
| V-10 | **Dp/hex rời trong mã tax**: `14.dp`, `10.dp`, `6.dp`, `72.dp`, `56.dp`, `40.dp`, `46.dp`, `120.dp`, `18.dp`, `5.dp` (xem `DeclarationCard`, `TaxCommon`, `TaxOverviewSections`, `ProfileCards`). Không sai giao diện nhưng khó đồng nhất khi chỉnh. | Thấp |

### 1.2. Từng màn

**S1 Tổng quan (`TaxOverviewScreen`, `TaxOverviewSections.kt`; ảnh `l1`, `d1`)**

| # | Quan sát | Mức |
|---|---|---|
| S1-1 | Hero doanh thu: nhãn nhỏ + số 24sp (`MoneyTextStyles.large`) + chip "Phải nộp thuế" + hai thanh. Số chỉ to hơn dòng chữ chung một chút; không biểu tượng, không tách vùng "doanh thu" và "mức miễn thuế". | Cao |
| S1-2 | Hai thanh tiến độ (`TaxProgressBar` 10dp) có tỷ lệ 120% và 40% so với **hai mốc khác nhau** nhưng chung một kiểu. Thanh xanh dương đầy tràn (bị kẹp 100%) trong khi nhãn nói 120% nên nhìn như bình thường; không vạch mốc 100%. Thanh vàng 40% khiến "tối đa" trông như đang chạm một nửa. Chữ giải thích dài (`120% so với mốc miễn thuế 1.000.000.000 đ`) cùng cỡ `labelMedium` xám, khó quét. | Cao |
| S1-3 | "Thuế ước tính quý 4": ba dòng nhãn-số đều bằng nhau (`titleMedium` bold) nên doanh thu quý, GTGT, TNCN không phân thứ bậc; thuế (số cần quan tâm) không nổi hơn doanh thu quý. Không tổng "Thuế phải nộp ước tính". | Cao |
| S1-4 | "Các quý trong năm": mỗi quý 2 dòng, ba ô cột không chia dòng, 4 quý nhìn như một khối chữ xám đều (nhiều "0 đ"). Quý hiện tại không được nhấn; quý chưa tính không khác quý có số. | TB |
| S1-5 | Thứ tự dọc: hero, ước tính, các quý, hóa đơn điện tử, **cảnh báo**, 2 lối tắt. Cảnh báo (đôi khi "chặn") nằm gần cuối, sau 4 thẻ; lối tắt "Hồ sơ thuế", "Tờ khai thuế" cách xa nên khó thấy. | Cao |
| S1-6 | Hàng chip năm chỉ có một chip "2026" lơ lửng (`d1`, `l1`) chiếm 48dp + khoảng đệm; khi một năm thì đây là chrome thừa. | Thấp |
| S1-7 | Lối tắt: nền thẻ, icon `primary` trần, chữ `titleSmall`; không có mô tả phụ (ví dụ "1 bản nháp"). | Thấp |
| S1-8 | Khối "chặn" (`TaxBlockedBanner`): errorContainer đặc đỏ sẫm ở tối, không icon, danh sách sản phẩm dùng cùng icon `Inventory2` 18dp mọi hàng; nặng nề nhưng không dẫn tới hành động. | TB |

**S2 Hồ sơ thuế (`TaxProfileScreen`, `ProfileCards.kt`; ảnh `e1`)**

| # | Quan sát | Mức |
|---|---|---|
| S2-1 | Mở màn thấy ngay thẻ "Phương pháp" (to nhất, có `AppSegmentedControl` hai nửa), thứ ít thay đổi nhất lại chiếm vị trí đầu. Khi đã khóa, đoạn "Theo lợi nhuận" trông gần như không được chọn (nền trắng nhạt trên nền xám, chữ xám), dễ hiểu sai trạng thái. **Thẻ này sẽ bị bỏ** (mục 4.2). | Cao |
| S2-2 | Không có thẻ trạng thái tổng của hồ sơ (đủ điều kiện/ngoài phạm vi/đã lưu chưa); người dùng phải đọc 5 thẻ mới biết hồ sơ ổn hay không. | Cao |
| S2-3 | Thẻ "Doanh thu năm trước": tiêu đề thẻ lặp nhãn ô ("Doanh thu năm trước" rồi "Doanh thu năm trước (đồng)"); ô số cỡ thường như ô ghi chú; dòng "Đang dùng: 500.000.000 đ (Nhập tay)" là chữ thường cỡ lớn, xuống 2 dòng, đây lại là **giá trị hệ thống thực sự dùng** nhưng nhìn như chú thích. | Cao |
| S2-4 | Thẻ Thông tin kinh doanh/Giảm thuế/Hóa đơn: mỗi thẻ một khung, 4-5 khung liên tiếp, header icon tròn 32dp đồng nhất nên không thẻ nào nổi bật; thẻ "Hóa đơn điện tử" chỉ là một chip. | TB |
| S2-5 | Thanh lưu đáy mờ xám khi chưa có thay đổi, không nói lý do (`e1`); người dùng không biết phải làm gì để nút sáng. | TB |
| S2-6 | Nút "Bỏ ngày bắt đầu" là `TextButton` chữ xanh trôi nổi dưới ô ngày. | Thấp |

**S3 Danh sách tờ khai (`TaxDeclarationListScreen`, `DeclarationCard.kt`; ảnh `c1`, `b1`; chưa có ảnh danh sách có dữ liệu nên phần thẻ đánh giá theo mã)**

| # | Quan sát | Mức |
|---|---|---|
| S3-1 | **Ba hàng chip lọc** (năm, loại, trạng thái) chồng nhau ≈ 220dp (`b1`: từ y 275 đến y 570) trước khi tới danh sách; hàng "Loại" cuộn ngang tràn mép ("Quyết toán" cắt sát mép phải, không dấu hiệu còn nữa). Trên màn 640dp gần như không thấy thẻ nào. | Cao |
| S3-2 | Thẻ tờ khai (theo mã): 4 hàng chữ liên tiếp (tên + chip trạng thái, mẫu + bổ sung, hạn nộp + QUÁ HẠN, 3 số). Ba số `MoneyTextStyles.small` (14sp) bằng nhau: doanh thu, GTGT, TNCN. Số thuế phải nộp không nổi hơn doanh thu. Không icon/thanh màu trạng thái bên trái; hàng danh sách trông giống nhau. | Cao |
| S3-3 | `superseded` chỉ giảm `alpha` 0,7 cả thẻ (giảm tương phản chữ dưới 4,5:1 ở sáng), thay vì dùng chip + giữ chữ rõ. | TB |
| S3-4 | Chỉ 1 nút đáy "Lập tờ khai"; chấp nhận được. Thanh đáy bóng `bar` chồng lên danh sách là đúng; nhưng khi rỗng nút ở cả CTA giữa màn lẫn đáy (lặp). | Thấp |

**S3b Bảng "Lập tờ khai" (`NewDeclarationSheet.kt`; ảnh `b1`, `c1`, `i1`)**

| # | Quan sát | Mức |
|---|---|---|
| S3b-1 | Phần "Năm" chỉ một chip và nhãn "Năm" cách chip một khoảng lớn bất thường (≈ 32dp, `b1`), hàng chip lẻ loi. | TB |
| S3b-2 | Thẻ chọn loại: tiêu đề chứa cả mã mẫu ("Thông báo doanh thu năm (01/TKN-CNKD)", "Quyết toán TNCN năm (02/CNKD-TNCN-QTT)") nên tự xuống 2 dòng (`b1/c1/i1`) và đẩy chiều cao 3 thẻ không đều (56, 78, 90dp). Thẻ chọn chỉ đổi viền 2dp + radio; không nền, không icon. | Cao |
| S3b-3 | Lỗi nghiệp vụ (`c1`: "Kỳ này đã chốt..."; `i1`: "Doanh thu năm vượt mốc...") là **chữ đỏ trần** không khung, không icon, nút hành động là `TextButton` nhỏ lệch trái ("Mở tờ khai đã chốt" lùi 8dp so với đoạn trên). Đọc như lỗi hệ thống, không như hướng dẫn. | Cao |
| S3b-4 | Hai nút footer: hai nút to đứng chồng; ở `i1` nút "Xem thử" bị **cắt đáy** (viền dưới mất), ở `b1` cả hai mờ phẳng xám. Không thể thấy điều kiện cần để mở (chưa chọn loại). | Cao |
| S3b-5 | Trong mục "Loại" thẻ "Quyết toán TNCN" mô tả "Chỉ dành cho hộ tính TNCN theo lợi nhuận": **sẽ lỗi thời** khi bỏ lợi nhuận; xem 4.2 và mục 7 (câu hỏi mở). | Cao |

**S4 Chi tiết tờ khai (`TaxDeclarationScreen`, `DeclarationSections.kt`, `DeclarationLines.kt`; ảnh `f1`, `g1`, `h1`, `j1`, `n1`; bốn biến thể: xem thử, nháp, đã chốt, đã nộp)**

| # | Quan sát | Mức |
|---|---|---|
| S4-1 | Thẻ tóm tắt là danh sách 4-6 dòng nhãn-số (`f1`): "Doanh thu" là số lớn nhất, còn **thuế phải nộp** chỉ cỡ dòng. Không tổng "phải nộp". Dòng "Hạn nộp 31/10/2026 [QUÁ HẠN]" lẫn trong thẻ số, chip QUÁ HẠN đỏ nhỏ trên nền xám. | Cao |
| S4-2 | Biểu ngữ "Bản nháp, chưa phải số chính thức." (nâu vàng ở tối, icon info vàng) và khối "Tờ khai có phần chưa chốt được" (đỏ sẫm đặc, không icon, `j1`) **lặp ý** với cảnh báo "CHẶN CHỐT" ngay dưới (`j1`) và với dòng lý do ở đáy ("Cần xử lý phần chặn chốt trước."): bốn chỗ nói cùng một việc. | Cao |
| S4-3 | Danh sách cảnh báo: mỗi cảnh báo là một thẻ viền, chip mức + một câu (`n1`: 3 thẻ cao ≈ 62dp mỗi cái). Ba cảnh báo kề nhau đẩy "Chỉ tiêu" xuống dưới nếp gập; mức INFO ("Số tạm nộp chỉ là gợi ý") nặng ngang WARNING. | Cao |
| S4-4 | Thẻ "Chỉ tiêu": header icon + chữ; quý là hàng gập, quý mở sẵn hiện các dòng không phân vạch (V-04, V-06). Quý chưa tính chỉ chữ xám. Không phân biệt dòng "lũy kế" và "trong quý". | Cao |
| S4-5 | Quyết toán (`SettlementLinesCard`): mã `[09]` rộng 46dp, nhãn xuống dòng, số `small` 14sp; dòng "bold" chỉ khác độ đậm, không nền; [17] kết quả (phải nộp/thừa) không nổi bật hơn [09]. | Cao |
| S4-6 | Biến thể "Xem thử" khác "Nháp" chỉ ở chip hero và câu biểu ngữ: khó phân biệt ba giai đoạn (xem thử/nháp/đã chốt) bằng thị giác. Đã chốt/đã nộp: cùng thẻ xám, chỉ chip đổi chữ; không dấu "khóa" ở thân (chỉ ở chip hero nhỏ). | TB |
| S4-7 | Thanh đáy: hai nút ngang nhau, nút chính bị vô hiệu quá mờ (V-05). Biến thể đã chốt: "Lập bản bổ sung" (outlined) và "Ghi nhận đã nộp" (filled) cùng chiều cao 56dp, ổn; nhưng ở tối nút chính xanh ngọc nhạt, chữ tối: tương phản chấp nhận được. | TB |
| S4-8 | Khối cuối: `DeclarationMeta` 4-6 dòng `labelMedium` xám (bộ luật, phiên bản tính, mã số liệu...) cỡ 12sp, chiếm chỗ trên "Xuất tệp"; mã băm ngắn là dữ liệu kỹ thuật không phải nghiệp vụ. | Thấp |
| S4-9 | `DeclarationInputsCard` ([15], [16]): hai ô giống nhau, không thấy [15] bắt buộc (không dấu `*`/chip "Bắt buộc"). | TB |

**Hộp D1/D2/D3 (`DeclarationDialogs.kt`, `AppDialog`; ảnh `g1`, `h1`; D3 theo mã)**

| # | Quan sát | Mức |
|---|---|---|
| D-1 | D1 "Chốt tờ khai Quý 3/2026" (`g1`): tiêu đề to bold, rồi ba dòng "Doanh thu: 0 đ", "Thuế GTGT phải nộp: 0 đ"... bold liền nhau như một đoạn văn, nhãn và số cùng độ đậm, không căn phải. Câu "Sau khi chốt, số liệu bị khóa..." (hệ quả không đảo ngược) cùng cỡ/màu như chữ thường, không icon khóa/cảnh báo. | Cao |
| D-2 | D1 các biến thể lỗi (Stale, Network, PeriodNotEnded, OutOfScope...) đều là một đoạn `DialogMessage` trần, không icon/tông khác nhau; "OutOfScope" liệt kê sản phẩm bằng text xuống dòng. | TB |
| D-3 | D2 "Ghi nhận đã nộp trên cổng thuế" (`h1`): tiêu đề 2 dòng; ô ngày dạng dropdown + ô mã có viền cyan khi focus; ổn nhưng helper "Mã bạn nhận được trên cổng thuế điện tử." sát nút. Không tóm tắt "đang ghi nhận cho tờ khai nào, số thuế nào". | TB |
| D-4 | D3 (theo mã): hộp xác nhận lập bản bổ sung: cùng khung trần. Không nhắc rõ bản cũ vẫn còn trong danh sách ("bị thay thế"). | Thấp |
| D-5 | Cả ba hộp: nút "Hủy" outlined và nút chính đặc cùng chiều cao ≈ 42dp (thấp hơn 48dp chạm tối thiểu?): ảnh `g1` nút cao ≈ 105 px = 42dp. **Cần đo lại bằng test hiển thị**: nếu hộp thoại tạo `Button` cao 42dp thì sai quy tắc 48dp. | Cao (cần xác minh) |

### 1.3. Điều đang tốt, giữ nguyên

Hero gradient teal + `AppHeroTopBar`; font Inter + số chữ số cùng bề rộng (`tnum`); biểu ngữ chỉ đọc/mất mạng đúng chỗ; thanh đáy tách khỏi vùng cuộn; lỗi chặn có "Thử lại"; `AppToast` thay Snackbar thô; viền chọn 2dp ở thẻ loại; icon chip có chữ đi kèm (không dựa vào màu); `ArtEmptyState` / `ArtErrorState`.

---

## 2. Ngôn ngữ thị giác chung cho M11

### 2.1. Ngữ nghĩa màu (qua theme, không hex trong tax)

| Nghĩa | Chip/Biểu tượng | Dùng cho trong M11 |
|---|---|---|
| Thành công (`Success`) | `ChipTone.Success` | ĐÃ NỘP, "Trong phạm vi hỗ trợ", miễn thuế, nhóm "Đến mốc miễn thuế" |
| Cảnh báo/đang chờ (`Warning`) | `ChipTone.Warning` | NHÁP, CẢNH BÁO, chưa đủ điều kiện chốt, một phần (`partial`) |
| Lỗi/chặn (`Error`) | `ChipTone.Error` | QUÁ HẠN, CHẶN CHỐT, vượt phạm vi, lỗi nhập |
| Thông tin/hành động chính (`Info`) | `ChipTone.Info` | ĐÃ CHỐT (khóa), THÔNG TIN, "Phải nộp thuế" |
| Trung tính (`Neutral`) | `ChipTone.Neutral` | XEM THỬ, "Đã bị thay thế" |

Giữ ánh xạ hiện tại của `TaxStatusChip` (null→Neutral+Visibility, DRAFT→Warning+Edit, FINALIZED→Info+Lock, SUBMITTED→Success+CheckCircle). Chỉ đổi **cách tô** (mục 3.1) để đạt tương phản.

### 2.2. Phân cấp chữ (chỉ dùng kiểu có sẵn)

| Vai trò | Kiểu | Ghi chú |
|---|---|---|
| Số hero (S1 doanh thu, S4 tổng thuế phải nộp, S2 doanh thu năm trước đang dùng) | `MoneyTextStyles.hero()` (displayMedium 32sp) với `autoSize=true`, `minScale=0.5f` | Đang là `large()` 24sp ở S1; S4 chưa có |
| Số trong thẻ chỉ số (GTGT, TNCN, doanh thu quý) | `MoneyTextStyles.medium()` (20sp) | thay `row()`/`small()` ở chỗ cần nổi |
| Số trong hàng bảng | `MoneyTextStyles.row()` (16sp bold) cho dòng chính, `small()` cho dòng phụ | |
| Tiêu đề thẻ mục | `titleMedium` + `maxLines=1`, rút gọn; hoặc cho phép 2 dòng với `heightIn` | tránh V-09 |
| Nhãn nhóm/mục trong bảng | `labelLarge` + `onSurfaceVariant`, chữ hoa không bắt buộc | |
| Nhãn phụ, ghi chú | `bodySmall` (12sp) hoặc `labelMedium`; không dưới 12sp (không dùng `labelSmall`) | |

### 2.3. Bề mặt, bo góc, độ cao (đã có token)

- Thẻ tóm tắt (hero) và thẻ số của từng màn: `AppSurfaceCard(raised=true)`, bo `PosRadius.card` (20dp), bóng `PosElevation.raised` chỉ ở sáng (tối tách bằng tonal).
- Thẻ mục thường: `AppSurfaceCard` (không raised) qua `AppSectionCard(tonal=true)` (mục 3.1): sáng = nền `surface` + viền + `PosElevation.card`; tối = `surfaceContainer`, không viền.
- Thẻ có tông ngữ nghĩa (cảnh báo, chặn): nền `StatusTone.container`, viền trái 4dp (accent) hoặc không; không viền đầy khung (tránh "thẻ thẻ").
- Ô icon: `AppIconTile` 40dp (mục), 32dp (tiêu đề thẻ) với `PosRadius.tile`; không dùng vòng tròn riêng của `AppSectionCard`.
- Bóng: giữ quy tắc `PosElevation` (không bóng từng hàng danh sách; thẻ tờ khai ở S3 dùng `card`).
- Khoảng cách: giữa các thẻ `PosSpacing.m` (12dp); trong thẻ `PosSpacing.l` ngang, `PosSpacing.m` dọc; giữa hai nhóm lớn `PosSpacing.xl`.

---

## 3. Token và thành phần dùng chung cần thêm

### 3.1. Token / sửa nhỏ

| Mục | Tệp | Chữ ký / thay đổi | Lý do |
|---|---|---|---|
| **[MỚI]** `PosSize` | `ui/theme/Dimens.kt` | `object PosSize { val touch = 48.dp; val chipHeight = 40.dp; val rowMin = 56.dp; val iconTileS = 32.dp; val iconTileM = 40.dp; val progress = 8.dp; val accentBar = 4.dp }` | Thay `40/48/56/72/10/18.dp` rời trong tax (V-10); dùng lại cho module khác về sau |
| **[MỚI]** `StatusTone` | `ui/theme/SemanticContent.kt` | `data class StatusTone(val accent: Color, val container: Color, val onContainer: Color)` và `@Composable fun statusTone(tone: ChipTone): StatusTone` (đặt cùng tệp `ChipTone` hoặc dời `ChipTone` vào theme nếu tránh vòng phụ thuộc). Giá trị: Success = (`SemanticSuccess`, sáng `SuccessContainer` / tối `SemanticSuccess` alpha 0,22; onContainer `successContent()`); Warning = (`SemanticWarning`, `WarningContainer`/alpha 0,22; `warningContent()`); Info = (`SemanticInfo`, `InfoContainer`/alpha 0,22; `infoContent()`); Error = (`colorScheme.error`, `errorContainer`; `onErrorContainer`); Neutral = (`onSurfaceVariant`, `surfaceContainerHigh`; `onSurfaceVariant`) | Cùng mẫu `cashflowTone`/`warrantyTone`; chữ chip đạt 4,5:1 (V-02); mọi nền tonal tra theo một chỗ |
| **[SỬA]** `AppStatusChip` | `ui/common/AppStatusChip.kt` | Đổi cách tô: nền = `statusTone(tone).container`, chữ+icon = `statusTone(tone).onContainer`; thêm tham số `size: ChipSize = ChipSize.Regular` (`enum class ChipSize { Regular, Large }`; Large: chữ `labelLarge`, icon 16dp, padding 12x6) | Sửa V-02. **Ảnh hưởng toàn app**: chụp lại chip ở M6/M9 (xem Q-1). Giữ `accentColor()` nguyên (dùng cho thanh/icon) |
| **[SỬA]** `AppSectionCard` | `ui/common/AppSectionCard.kt` | Thêm `tonal: Boolean = false`, `trailing: (@Composable () -> Unit)? = null`, `titleMaxLines: Int = 2`. Khi `tonal=true`: bọc bằng `AppSurfaceCard` (không `Surface` riêng), bo `PosRadius.card`, padding `PosSpacing.l`, khoảng `PosSpacing.m`, icon dùng `AppIconTile(size=PosSize.iconTileS)` thay vòng tròn. `tonal=false` giữ nguyên | Sửa V-01 mà không đổi module khác |
| **[SỬA]** `MoneyText` (kiểm tra) | `ui/common/MoneyText.kt` | Đảm bảo `textAlign=End` có tác dụng khi `autoSize=true` (căn phải trong hộp `fillMaxWidth()`/`weight`); nếu không, thêm `Modifier.fillMaxWidth()` và `alignment`. Test: số 1.200.000.000 đ và 0 đ cùng đứng mép phải | Sửa V-04 |
| **[SỬA]** nút vô hiệu | `ui/common/AppButtons.kt` (`AppPrimaryButton`, `AppOutlinedButton`) | Màu vô hiệu nút chính: nền `onSurface` alpha 0,12 + chữ `onSurface` alpha 0,60 (tối ≥ 3:1 so với nền thanh đáy); thêm tham số `disabledReason: String? = null` hiện dưới nút (nếu null thì như cũ) | Sửa V-05. Chưa bắt buộc: lý do vẫn có thể đặt ở `AppBottomActionBar` như hiện nay (Q-2) |
| **[SỬA]** `AppHeroChip` | `ui/common/AppHero.kt` | Nền `Color.White` alpha ~0,18 hoặc `onBrandMuted` alpha 0,2; chữ trắng `labelLarge`; đệm dưới hàng chip `PosSpacing.m`; **không** nằm trong vùng bo đáy của hero | Sửa V-03 |

### 3.2. Thành phần mới trong `ui/feature/tax/components/` (dùng lại token trên)

| Thành phần | Chữ ký | Mô tả |
|---|---|---|
| **[MỚI]** `TaxHeroAmountCard` | `@Composable fun TaxHeroAmountCard(label: String, amount: String, modifier: Modifier = Modifier, caption: String? = null, chips: @Composable RowScope.() -> Unit = {}, tone: ChipTone = ChipTone.Neutral, content: @Composable ColumnScope.() -> Unit = {})` | Thẻ raised, nền theo `primaryContainer` (giống thẻ "Tồn cuối kỳ" của M9) hoặc `statusTone(tone).container` khi cần nhấn; nhãn `labelLarge` hoa nhẹ; số `MoneyTextStyles.hero()` autoSize; hàng chip; nội dung phụ (thanh, dòng) |
| **[MỚI]** `TaxStatTile` | `@Composable fun TaxStatTile(icon: ImageVector, label: String, value: String, modifier: Modifier = Modifier, tone: ChipTone = ChipTone.Neutral, supporting: String? = null)` | Thẻ nhỏ kiểu `StatCard` của M9: ô icon 32dp, nhãn `labelLarge` xám, số `MoneyTextStyles.medium()`; dùng cho GTGT, TNCN, doanh thu quý; xếp 2 cột `Row weight(1f)`, xếp dọc khi `fontScale >= 1,3` |
| **[MỚI]** `TaxKeyValueRow` | `@Composable fun TaxKeyValueRow(label: String, value: String, modifier: Modifier = Modifier, code: String? = null, emphasis: RowEmphasis = RowEmphasis.Normal, note: String? = null, divider: Boolean = true)` với `enum class RowEmphasis { Normal, Strong, Total }` | Thay `TaxLineRow`/`LabeledMoneyRow`/`SummaryRow`: nhãn trái `weight(1f)`, số phải `MoneyTextStyles.row()`; mã `[09]` là chip nhỏ nền `surfaceContainerHigh` (không `width(46.dp)`); `Total` = nền `statusTone(Info).container` bo `PosRadius.tile`; vạch `outlineVariant` mảnh khi `divider`; cao tối thiểu `PosSize.touch` chỉ khi chạm được, còn lại tự co |
| **[MỚI]** `TaxThresholdBar` | `@Composable fun TaxThresholdBar(fraction: Float, tone: ChipTone, label: String, valueText: String, modifier: Modifier = Modifier, markerFraction: Float? = 1f)` | Thay `ThresholdLine`: thanh `PosSize.progress` bo tròn; vạch đứng ở `markerFraction` (mốc 100%); khi `fraction > 1` tô phần vượt bằng tông Error/Warning và hiện chip "Vượt mốc"; dòng chữ gồm `label` (trái) và `valueText` (phải, `labelLarge`). Vẫn đọc được bằng chữ (không dựa vào màu) |
| **[MỚI]** `TaxAlertCard` | `@Composable fun TaxAlertCard(tone: ChipTone, icon: ImageVector, title: String?, message: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null)` | Biểu ngữ/cảnh báo có tông: nền `statusTone.container`, thanh trái 4dp `accent`, icon, tiêu đề tùy chọn (`labelLarge`), nội dung `bodyMedium` `onSurface`; thay `BannerCard`, `TaxBlockedBanner` (phần khung), và khối lỗi nhập ở S3b, nút `action` là `TextButton` cao 48dp căn lề cùng nội dung |
| **[MỚI]** `TaxWarningGroup` | `@Composable fun TaxWarningGroup(warnings: List<TaxWarning>, modifier: Modifier = Modifier, hideCode: String? = null)` | Thay `TaxWarningList`: nhóm một thẻ theo mức (BLOCKING riêng nổi bật; WARNING/CRITICAL gom một thẻ nhiều dòng có vạch phân; INFO gập thành một dòng "N thông tin" bấm xem). Giữ `sortedForDisplay()` và `contentDescription` cũ |
| **[MỚI]** `TaxOverviewSkeleton`, `TaxProfileSkeleton`, `TaxDetailSkeleton` | `@Composable fun TaxXxxSkeleton(modifier: Modifier = Modifier)` | Khung xương đúng khuôn từng màn (mục 5.1), dựng trên `Shimmer.kt` hiện có. `description = stringResource(R.string.m11_loading)`, `testTag` giữ `tax_*_loading` để QA không đổi |

---

## 4. Đặc tả theo màn (ưu tiên giảm dần trong từng màn)

### 4.1. S1 Tổng quan thuế

**Bố cục mới (trên xuống; lề `PosSpacing.l`)**

1. `AppHero` [GIỮ] + `TaxBanners` [GIỮ].
2. **Hàng năm**: nếu `years.size <= 1` thì **không hiện** chip năm (năm đã nằm ở phụ đề hero); từ 2 năm trở lên hiện `TaxYearChips` [GIỮ].
3. Thanh `LinearProgressIndicator` làm mới [GIỮ].
4. **Nếu có cảnh báo BLOCKING/chặn (`summary.blocked`)**: một `TaxAlertCard(Error, Block, title "Có doanh thu chưa tính được thuế", ...)` ở **đầu** thân (đã ở đầu, chỉ đổi khung), danh sách tối đa 5 sản phẩm là các hàng `bodyMedium` có chấm tròn nhỏ (không lặp icon `Inventory2`), "và N sản phẩm khác" `labelMedium`.
5. **Hero doanh thu** `TaxHeroAmountCard`: nhãn "Doanh thu lũy kế đến quý N"; số hero 32sp; hàng chip: `TaxGroupChip` cỡ `Large`. Dưới số: hai `TaxThresholdBar` kiểu mới (mục 3.2): "Mốc miễn thuế" (Info, vạch 100% rõ, khi >100% hiện phần vượt) và "Mức tối đa của phương pháp theo tỷ lệ" (Warning). Mỗi thanh có chữ phải = `% so với mốc` (đậm), chữ trái = tên mốc, dòng phụ `labelMedium` = số tiền mốc.
6. **Thuế ước tính quý hiện tại**: `TaxHeroAmountCard`-nhỏ hoặc thẻ `AppSectionCard(tonal=true)` với: tổng dòng đầu "Thuế phải nộp ước tính" (GTGT + TNCN nếu máy chủ trả; **nếu không có trường tổng thì không tự cộng** để không đổi nghiệp vụ, thay bằng hai ô sau) rồi **hai `TaxStatTile` cạnh nhau**: GTGT và TNCN (số `medium`), dưới là "Doanh thu quý" một `TaxKeyValueRow`, rồi ghi chú `m11_estimate_note` `bodySmall`. `partial` hiện chip Warning ở `trailing` tiêu đề thẻ.
7. **Cảnh báo** `TaxWarningGroup` (**đưa lên ngay sau thẻ thuế quý**, trước "Các quý").
8. **Các quý trong năm**: dạng bảng 4 hàng: cột "Quý" (chip số, quý hiện tại có nền Info, quý chưa tính chữ mờ + "Chưa tính"), cột "Doanh thu", "GTGT", "TNCN" có **tiêu đề cột một lần** ở đầu (không lặp nhãn mỗi quý); số căn phải; vạch mảnh giữa quý. Fontscale >= 1,3: mỗi quý chuyển thành thẻ xếp dọc.
9. **Hóa đơn điện tử**: gom thành một hàng `TaxKeyValueRow`-kiểu có icon trong `AppSectionCard(tonal=true)`, chip trạng thái + hạn.
10. **Lối tắt** [SỬA] `TaxShortcutRow`: thêm tham số `supporting: String? = null` (ví dụ "1 bản nháp"; **chỉ khi dữ liệu có sẵn**, nếu chưa có thì bỏ qua tham số, không thêm API) và ô icon `AppIconTile` 40dp thay icon trần; chiều cao `PosSize.rowMin`.

**Vùng chạm**: chip năm 48dp vùng chạm (hiển thị 40dp, đã có); lối tắt ≥ 56dp. Thẻ số và bảng quý không chạm được (giữ).

**Bốn trạng thái**
- Tải: `TaxOverviewSkeleton`: khối hero (cao ≈ 160dp, 3 vạch), hai ô số cạnh nhau, 4 hàng quý mờ. Không spinner giữa màn.
- Rỗng (chưa hồ sơ, chưa doanh thu): `ArtEmptyState` với `EmptyArt(Icons.Default.Assignment, badges=false)` [GIỮ], thêm hàng 3 bước nhỏ (icon + chữ): "Lập hồ sơ thuế", "Bán hàng trong năm", "Lập tờ khai" bằng `bodySmall`, **không phải nút**. Nút CTA "Lập hồ sơ thuế" chỉ khi `canManage` (đã có), mờ khi hết hạn/mất mạng.
- Lỗi: `TaxLoadErrorState` [GIỮ]; giữ `TaxYearChips` phía trên chỉ khi `years.size > 1`.
- Thành công: không có bước riêng (xem). Khi quay lại từ lưu hồ sơ: `AppToast` [GIỮ].
- Vô hiệu theo quyền/gói: không có nút ghi; lối tắt "Hồ sơ thuế" luôn bấm được (xem).

**Chế độ tối**: thẻ tonal; thanh vượt mốc dùng tông `statusTone` (tối: alpha 0,22 container + accent sáng); số hero `onSurface` (không tô màu).

### 4.2. S2 Hồ sơ thuế (kèm trạng thái "ngoài phạm vi hỗ trợ")

**Thay đổi phạm vi**: bỏ `MethodCard` (lựa chọn `AppSegmentedControl` Theo % doanh thu/Theo lợi nhuận), bỏ `ProvisionalCard` (tạm nộp theo lợi nhuận chỉ liên quan phương pháp lợi nhuận; xem Q-3), bỏ các chuỗi `m11_prof_method_*` thừa khi Dev dọn (giữ nếu còn dùng chỗ khác). `ProfileDraft.pitMethod` và `TaxProfile.methodSource` không còn hiện ra giao diện. **Không đổi tên trường API.**

**Bố cục mới (trên xuống)**

1. `AppHero` + `TaxBanners` [GIỮ].
2. **Thẻ trạng thái hồ sơ** `TaxProfileStatusCard` **[MỚI]** (đầu thân): icon `AppIconTile(Icons.Default.Tune)`, tiêu đề "Phương pháp tính thuế TNCN", giá trị cố định "Theo % doanh thu" (chữ `titleMedium` đậm), một chip bên phải **theo phạm vi**:
   - Trong phạm vi: chip `Success` + icon `CheckCircle` "Trong phạm vi hỗ trợ".
   - Ngoài phạm vi: chip `Warning` + icon `Block` "Ngoài phạm vi hỗ trợ" (xem 4.2.1).
   Dòng phụ `bodySmall`: "Ứng dụng hiện chỉ hỗ trợ tính theo doanh thu." Thẻ này **không chạm được**, không có điều khiển.
3. Nếu **ngoài phạm vi**: `TaxAlertCard(Warning, Block, ...)` ngay dưới (xem 4.2.1).
4. Thẻ **Doanh thu năm trước** (`AppSectionCard(tonal=true)`, icon `Payments`): nhãn thẻ ngắn "Doanh thu năm trước"; ô nhập `AppTextField` không lặp nhãn: label "Số bạn nhập (đồng)" + helper `m11_prof_prior_helper` (giữ); **dòng "Đang dùng" thành hàng nổi**: `TaxKeyValueRow(label="Hệ thống đang dùng", value="500.000.000 đ", emphasis=Strong)` + chip nguồn (`Neutral`: "Nhập tay"/"Từ dữ liệu"/"Chưa có") thay chữ trong ngoặc.
5. Thẻ **Thông tin kinh doanh** (`tonal`): `VnDateField`, nút "Bỏ ngày bắt đầu" thành `TextButton` cao 48dp **căn phải cùng hàng nhãn** (không lệch trái), ô mã địa bàn [GIỮ].
6. Thẻ **Giảm thuế** (`tonal`): `SwitchRow` [GIỮ], bỏ icon lặp ở `leadingIcon` (tiêu đề thẻ đã có icon).
7. Thẻ **Hóa đơn điện tử** (`tonal`): chip + hạn trên cùng một hàng; nếu chip `REQUIRED_PENDING_REGISTRATION` thì hàng có nền `Warning.container`.
8. Thanh lưu đáy [GIỮ] + lý do mờ (xem). Lý do dạng `disabledReason` (mục 3.1): "Chưa có thay đổi", "Có lỗi nhập", "Cần có mạng", "Gói đã hết hạn", theo thứ tự ưu tiên giống `S4.barReasonText`. Chuỗi mới.

**4.2.1. Trạng thái "ngoài phạm vi hỗ trợ" (doanh thu năm trước trên 3 tỷ)**

Điều kiện: `priorYearRevenueEffective > 3.000.000.000` (theo cờ/trường do máy chủ trả; **app không tự so ngưỡng**; Dev lấy từ `TaxProfile.methodSource == FORCED_OVER_3B` hoặc trường tương đương sau khi backend đổi: xem Q-4).

- **Nhận biết ngay trên cùng**: chip "Ngoài phạm vi hỗ trợ" ở thẻ trạng thái (4.2 bước 2) + `TaxAlertCard` tông Warning (không Error vì người dùng không làm sai gì), icon `Block`, tiêu đề "Ngoài phạm vi hỗ trợ", nội dung nêu: doanh thu năm trước vượt 3 tỷ đồng; ứng dụng chỉ tính thuế theo doanh thu; **các tờ khai không lập được/không chốt được** và nên làm việc ngoài ứng dụng; phần đã có vẫn xem được. (Chuỗi cuối do BA/nghiệp vụ duyệt: Q-4.)
- **Ô doanh thu năm trước vẫn sửa được** (để người dùng sửa số nhập sai) khi `canManage`; sau khi sửa về dưới ngưỡng, chip và thẻ cảnh báo biến mất khi máy chủ trả hồ sơ mới (không tính cục bộ).
- **Không** hiện thẻ Giảm thuế/Tạm nộp bị ảnh hưởng? Giữ hiện nhưng **mờ + chú thích**: không cần; mặc định giữ nguyên các thẻ còn lại và chỉ hiện cảnh báo (giảm khác biệt luồng). 
- **Lan sang màn khác** (chỉ thị giác, chuỗi chung dùng một khóa):
  - S1: dưới hero hiện `TaxAlertCard(Warning)` rút gọn một dòng + nút `TextButton` "Mở hồ sơ thuế" (đã có lối tắt, tái dùng điều hướng).
  - S3 và S3b: nút "Tạo bản nháp"/"Xem thử" **vô hiệu** + `disabledReason` "Ngoài phạm vi hỗ trợ" (chỉ với loại quý/quyết toán chịu ảnh hưởng; **theo máy chủ** trả `NotApplicable`/mã lỗi hiện có, xem Q-4).
  - S4 chốt (D1): biến thể `OutOfScope` đã có, nâng cấp thị giác ở mục 4.6.
- Vùng chạm: nút "Mở hồ sơ thuế" 48dp; `TaxAlertCard` không chạm được.
- Màu: Warning (chip + thanh trái); chữ vẫn `onSurface`; không dùng đỏ (đỏ để dành cho lỗi nhập/chặn thật).
- Trạng thái chỉ đọc (người không có `tax.manage`): thẻ trạng thái + cảnh báo vẫn hiện; ô nhập chỉ đọc; không có nút lưu.

**Bốn trạng thái S2**
- Tải: `TaxProfileSkeleton`: thẻ trạng thái (hàng icon + 2 dòng), 3 thẻ mục có khối ô nhập (cao 56dp).
- Rỗng (người chỉ xem, chưa có hồ sơ): `ArtEmptyState(Assignment)` [GIỮ] + một dòng "Chủ cửa hàng chưa lập hồ sơ thuế năm N." (chuỗi có sẵn `m11_prof_view_only_empty`).
- Lỗi: lỗi nhập dưới ô (`error=`), sau lỗi máy chủ con trỏ về ô lỗi đầu tiên (đã có `ProfileFocus`); lỗi tải = `TaxLoadErrorState`.
- Thành công: `AppToast` + quay về S1 (hành vi cũ).
- Vô hiệu: ô và công tắc mờ khi `!editable`; nút lưu mờ + lý do.

**Thứ tự tab**: ô doanh thu năm trước → ngày bắt đầu → (nút bỏ ngày) → mã địa bàn → công tắc giảm → nút lưu.

### 4.3. S3 Danh sách tờ khai

**Bố cục**
1. Hero + biểu ngữ [GIỮ].
2. **Bộ lọc gọn**: thay 3 hàng chip bằng **1 hàng cuộn ngang** gồm: chip năm (nếu >1 năm; một năm thì ẩn), hai chip "bộ lọc đang chọn": **"Loại: Tất cả ▾"** và **"Trạng thái: Tất cả ▾"** mở `AppBottomSheet` chọn (dùng `SheetOptionRow`, hành vi lọc không đổi). Chip hiện giá trị đã chọn bằng nền Info container khi khác "Tất cả". Cuối hàng: chip "Xóa lọc" khi có lọc. Giảm ≈ 130dp. (Nếu không muốn sheet, phương án nhẹ: giữ chip nhưng 2 hàng loại/trạng thái chỉ hiện chip "Tất cả" cho đến khi chạm "Lọc"; ghi Q-5.)
3. **Dòng tóm tắt** (tùy chọn, chỉ khi dữ liệu có sẵn từ danh sách đã tải): "N tờ khai · M quá hạn" `labelLarge`; chip "M quá hạn" Error. Không gọi thêm API.
4. **Thẻ tờ khai** (`DeclarationCard` [SỬA]):
   - Vạch trái 4dp theo trạng thái: DRAFT→Warning, FINALIZED→Info, SUBMITTED→Success, quá hạn (chưa nộp)→Error (thay hết).
   - Hàng 1: icon loại (`Description`/`EventNote`/`Calculate` trong `AppIconTile` 40dp, `Neutral`) + tên kỳ `titleMedium` + chip trạng thái bên phải (`TaxStatusChip`).
   - Hàng 2 (`bodySmall`, xám): mẫu · "Bổ sung lần N" · hạn nộp "Hạn 31/10/2026" ; chip QUÁ HẠN (Error, icon `ErrorOutline`) hoặc chip "Đã bị thay thế" (Neutral) đẩy **xuống hàng này** bên phải.
   - Hàng 3: **số thuế phải nộp nổi**: `TaxStatTile`-dạng ngang: "Phải nộp" = GTGT + TNCN? **Không tự cộng**; hiện hai số GTGT và TNCN cỡ `MoneyTextStyles.medium()` và doanh thu cỡ `small()` ở nhãn phụ. (Nếu máy chủ có tổng thì dùng tổng; xem Q-6.)
   - `superseded`: bỏ `alpha(0.7f)` trên cả thẻ; thay bằng chip "Đã bị thay thế" + nền thẻ `surfaceContainer` (tối hơn) + chữ giữ nguyên (tránh mất tương phản).
   - Cao tối thiểu `PosSize.rowMin`... thẻ tự co, chạm cả thẻ.
5. Thanh đáy "Lập tờ khai"/"Xem thử tờ khai" [GIỮ] (ẩn khi trạng thái rỗng chưa lọc nếu CTA giữa màn đã có, tránh hai nút cùng nghĩa: **chỉ ẩn nút đáy ở trạng thái rỗng-chưa-lọc**; thay đổi nhỏ, ghi Q-7).

**Bốn trạng thái**
- Tải: `DeclarationSkeleton` [SỬA] theo khuôn thẻ thật: vạch trái 4dp, ô icon vuông 40dp, hai dòng chữ, hai khối số cạnh nhau; 4 thẻ.
- Rỗng chưa lọc: `ArtEmptyState(EmptyArt(Description, badges=false))` + câu "Chưa có tờ khai năm 2026. Lập tờ khai quý đầu tiên khi hết quý." (theo chuỗi sẵn) + CTA khi `canManage`.
- Rỗng đã lọc: `EmptyArt(SearchOff)` + "Xóa lọc" [GIỮ].
- Lỗi: tải trang đầu = `TaxLoadErrorState`; tải thêm lỗi = hàng "Không tải thêm được" + `RetryButton` [GIỮ].
- Vô hiệu: nút đáy mờ + lý do (hết hạn/mất mạng) bằng `disabledReason`.

### 4.4. S3b Bảng "Lập tờ khai"

1. **Năm**: nếu `years.size <= 1`, **không hiện** nhãn "Năm" và chip; thay bằng dòng `bodyMedium` "Năm 2026" cố định ngay dưới tiêu đề. Từ 2 năm trở lên giữ chip, bỏ khoảng trống dư (nhãn cách chip `PosSpacing.s`).
2. **Loại tờ khai**: thẻ chọn `TypeOption` [SỬA]: nền khi chọn = `statusTone(Info).container` (không chỉ viền), viền 2dp `primary`; tiêu đề **chỉ tên** ("Tờ khai quý", "Thông báo doanh thu năm", "Quyết toán TNCN năm") một dòng `titleMedium`; **mã mẫu** thành chip `Neutral` nhỏ cuối hàng ("01/CNKD", "01/TKN-CNKD", "02/CNKD-TNCN-QTT") hoặc dòng phụ `bodySmall`; mô tả điều kiện áp dụng dòng phụ. Icon loại trái (như S3). Chiều cao các thẻ đều nhờ tiêu đề một dòng.
3. **Quý**: `AppSegmentedControl(animatedIndicator=true)` [GIỮ]; quý chưa kết thúc không bị khóa ở đây (đó là việc chốt), nhưng nếu máy chủ báo, hiện lỗi ở khối lỗi.
4. **Lỗi/hướng dẫn nghiệp vụ**: thay chữ đỏ trần bằng `TaxAlertCard` (Error cho "đã chốt"/hồ sơ thiếu; Warning cho "đã có bản nháp"; Info cho "không áp dụng/ngoài phạm vi") với `action` là `TextButton` cùng cột nội dung cao 48dp; scroll tự cuộn tới khối lỗi.
5. **Footer**: hai nút đứng chồng như cũ nhưng: nút chính cao 56dp (đã dùng), nút phụ 48dp; **footer luôn thấy đủ** kể cả font 130% (đo lại: ảnh `i1` cắt đáy nút "Xem thử"; sửa bằng `Modifier.navigationBarsPadding()` + chừa `PosSpacing.l` đáy, hoặc đặt footer ngoài vùng cuộn như đã mô tả trong spec gốc). Nút mờ có `disabledReason` một dòng phía trên: "Chọn loại tờ khai" / "Chọn quý" / "Cần có mạng" / "Gói đã hết hạn".
6. **Thành phần**: kéo thả, vùng chạm giữ; sau khi lỗi con trỏ không áp dụng (không có ô nhập).

Trạng thái: tải (nút "Tạo bản nháp" có `loading`), rỗng (không áp dụng), lỗi (`TaxAlertCard`), thành công (đóng sheet, mở S4 hoặc thông báo), vô hiệu theo quyền (người chỉ xem chỉ có "Xem thử", nút chính, giữ).

### 4.5. S4 Chi tiết tờ khai (bốn biến thể)

**Hero** (`DeclarationHero` [SỬA]): giữ tiêu đề + mẫu; hàng chip chuyển **ra khỏi hero** xuống ngay đầu thân (cùng hàng với dòng "Hạn nộp"), tránh V-03. Nếu muốn giữ trong hero thì thêm đệm đáy `PosSpacing.l` và dùng `AppHeroChip` mới (mục 3.1).

**Bố cục thân (trên xuống)**

1. `TaxBanners` [GIỮ].
2. **Dải trạng thái** (một hàng): `TaxStatusChip` cỡ Large + "Bổ sung lần N" (chip Neutral) + (nếu có) chip QUÁ HẠN. Thay biểu ngữ "Bản nháp..." bằng **một `TaxAlertCard` duy nhất theo biến thể** (xem bảng dưới); không lặp cảnh báo chặn bằng khối riêng (gộp, S4-2).
3. **Thẻ tóm tắt** `DeclarationSummaryCard` [SỬA] = `TaxHeroAmountCard`:
   - Nhãn: "Thuế phải nộp" (quý: GTGT + TNCN; thông báo năm: "Doanh thu năm"; quyết toán: "Thuế TNCN còn phải nộp" hoặc "Nộp thừa"). **Chỉ hiện số tổng nếu máy chủ trả tổng; nếu không, hero là Doanh thu** và thuế nằm ở hai ô dưới (Q-6).
   - Số hero 32sp.
   - Hai `TaxStatTile` cạnh nhau: GTGT, TNCN (quý); quyết toán: [Thuế phải nộp], [Đã tạm nộp]; thông báo: Doanh thu quý 1..4 (4 ô nhỏ hoặc dòng).
   - Dòng phụ: "Doanh thu" `TaxKeyValueRow`; "Đã giảm thuế TNCN" nếu `pitReductionAmount > 0` (chữ `successContent()`); "Nộp thừa" nếu có (chip Success).
   - Dòng cuối: "Hạn nộp dd/MM/yyyy" + `TaxOverdueChip`; nếu còn ≤ 7 ngày: chip Warning "Còn N ngày" **chỉ khi tính từ `today` có sẵn, không cần API**.
4. **Cảnh báo** `TaxWarningGroup` (BLOCKING nổi một thẻ đầu tiên; WARNING/CRITICAL một thẻ gom; INFO gập).
5. **Chỉ tiêu**:
   - Quý: mỗi quý là `AppSectionCard(tonal)`-con có header gập (tên quý + chip `partial` + tóm tắt một dòng thu gọn "Doanh thu lũy kế ... · GTGT ... · TNCN ..." khi **đóng**). Mở: hai nhóm "Lũy kế" và "Trong quý" bằng `labelLarge` xám, mỗi dòng `TaxKeyValueRow` căn số phải, vạch mảnh.
   - Quyết toán: nhóm 3 phần (`labelLarge`): "Doanh thu và chi phí" ([09], [10], các [10a..e] gập), "Thu nhập tính thuế" ([11]..[14]), "Thuế" ([15]..[20]); **[17] là `Total`** (nền Info container, số `MoneyTextStyles.medium()`), mã trong chip.
   - Thông báo năm: hàng "Doanh thu năm" `Strong`, bốn hàng quý.
   - "Theo ngành": mỗi ngành một hàng 3 số căn cột với **tiêu đề cột một lần**.
6. **Số bạn nhập** [SỬA] `DeclarationInputsCard`: thêm chip "Bắt buộc" cạnh nhãn [15]; chip "Chưa lưu" (đã có) ở `trailing` tiêu đề; ô giữ.
7. **Meta**: gập mặc định thành một dòng "Thông tin phiên bản" (chạm mở): bộ luật, phiên bản tính, mã số liệu, thời điểm chốt/nộp, mã tiếp nhận; vùng chạm 48dp. Giữ nội dung (không bớt).
8. **Xuất tệp** `ExportBlock` [GIỮ] (nút outlined có icon; ghi chú `bodySmall`).

**Tông theo biến thể (S4-6)**

| Biến thể | `TaxAlertCard` | Dải chip | Thanh trái/hero accent | Nút đáy |
|---|---|---|---|---|
| Xem thử | Neutral, icon `Visibility`: "Xem thử, chưa được lưu." | XEM THỬ (Neutral) | hero `primaryContainer` | [Lưu bản nháp] chính |
| Nháp | Warning, icon `Edit`: "Bản nháp, chưa phải số chính thức." | NHÁP (Warning) | hero có thanh viền trên 4dp Warning | [Tính lại] phụ, [Chốt tờ khai] chính |
| Đã chốt | Info, icon `Lock`: "Số liệu đã khóa. Muốn đổi, lập bản bổ sung." (chuỗi mới; dùng nếu chưa có) | ĐÃ CHỐT (Info) | hero thanh Info | [Lập bản bổ sung] phụ, [Ghi nhận đã nộp] chính |
| Đã nộp | Success, icon `CheckCircle`: "Đã ghi nhận nộp ngày dd/MM/yyyy, mã tiếp nhận ..." | ĐÃ NỘP (Success) | hero thanh Success | [Lập bản bổ sung] phụ |

Nếu `d.sourceChanged == true` (đã chốt/đã nộp): thêm một `TaxAlertCard(Warning)` thứ hai "Dữ liệu nguồn đã đổi, hãy lập bản bổ sung" (đã có chuỗi `m11_decl_banner_source_changed`); đây là cảnh báo duy nhất ngoài trạng thái.

**Thanh đáy** [SỬA]: nút chính 56dp, nút phụ 56dp (đã); lý do mờ **dạng chip Warning/Neutral nhỏ ở đầu thanh** với icon `Info` thay vì chữ xám nhỏ (một lý do duy nhất, thứ tự ưu tiên giữ như hiện tại). Nút vô hiệu theo 3.1.

**Bốn trạng thái S4**
- Tải: `TaxDetailSkeleton`: hero cao 180dp, hai ô số, 3 thẻ mục (khối 3 hàng).
- Rỗng/không áp dụng: "Không tìm thấy" và `PreviewError` [GIỮ] với `EmptyArt` + `AppPrimaryButton`.
- Lỗi: `TaxLoadErrorState` [GIỮ]; lỗi nhẹ = `AppToast`; lỗi nhập [15]/[16] = dưới ô; con trỏ về ô lỗi (đã có `focus`).
- Thành công: `AppToast` (có `AnimatedCheck`) + thân cập nhật; sau "Ghi nhận đã nộp" chip chuyển Success (hiệu ứng `animateColorAsState` 200 ms, tắt khi giảm chuyển động).
- Vô hiệu: gói hết hạn/ mất mạng: nút ghi mờ + lý do; người chỉ xem không có thanh đáy (giữ).

### 4.6. Hộp D1, D2, D3 (`AppDialog`)

Chung: biểu tượng đầu hộp theo ý nghĩa (D1: `Lock` Info; D2: `CheckCircle` Success; D3: `History`/`EditNote` Warning) trong `AppIconTile` 48dp trên đầu tiêu đề; tiêu đề `titleLarge` tối đa 2 dòng; nút "Hủy" là nút an toàn trái (outlined), nút xác nhận phải (filled); **cả hai ≥ 48dp** (đo lại D-5); nút xác nhận có `loading`; nút nguy hiểm không đổi sang đỏ trừ hủy/xóa thật (chốt không phải xóa: giữ tông primary).

- **D1 Chốt tờ khai**: khối tóm tắt là **thẻ nhỏ nền `surfaceContainerHigh`** chứa 3 `TaxKeyValueRow` (Doanh thu, Thuế GTGT phải nộp, Thuế TNCN phải nộp) số căn phải; `Total` cho tổng nếu có. Dòng cảnh báo "còn N cảnh báo" = chip Warning (không phải chữ đỏ trơn). Câu hệ quả "Sau khi chốt, số liệu bị khóa..." trong `TaxAlertCard(Info, Lock)` thu nhỏ. Biến thể lỗi: Stale (Warning, `Refresh`, nút "Tính lại"), Network (Error, `WifiOff`, nút "Thử lại"), ProfileRequired (Info, `Assignment`, nút "Mở hồ sơ"), PeriodNotEnded (Info, `Event`, một nút "Đóng" với ngày chốt được in đậm), OutOfScope (Warning, `Block`, danh sách sản phẩm là các hàng chip nhỏ, tối đa 5 + "và N sản phẩm khác"), Already/NotApplicable/Generic (Neutral). Mỗi biến thể có **icon + tông khác**, vẫn có chữ.
- **D2 Ghi nhận đã nộp**: dòng tóm tắt đầu hộp "Quý 3/2026 · Phải nộp 16.200.000 đ" (`bodyMedium` đậm, **chỉ dữ liệu sẵn có**); ô ngày `VnDateField` (min = ngày chốt, max = hôm nay) và ô mã `AppTextField` [GIỮ]; helper `bodySmall`; nút xác nhận mờ khi mã rỗng (đã) + lý do inline ("Nhập mã tiếp nhận"); tiêu đề rút ngắn một dòng nếu chuỗi cho phép (Q-8).
- **D3 Lập bản bổ sung**: `TaxAlertCard(Warning)` "Bản hiện tại sẽ bị thay thế, vẫn xem lại được trong danh sách." (chuỗi mới nếu chưa có) + nút "Lập bản bổ sung"; không thêm trường mới.

Trạng thái hộp: tải (`loading` ở nút), rỗng (n/a), lỗi (hiện trong hộp, không Snackbar vì bị che; đã tuân thủ), thành công (đóng hộp + `AppToast`).

### 4.7. Trạng thái chung cho cả cụm

- **Tải**: skeleton theo khuôn (mục 5.1); thanh làm mới S1 giữ `LinearProgressIndicator`.
- **Rỗng**: `ArtEmptyState` giữ cấu trúc, đổi icon theo màn: S1 `Assignment`, S2 `Assignment` (chỉ xem), S3 `Description`, S3 lọc `SearchOff`, S4 không tìm thấy `SearchOff`; thêm **dòng gợi ý bước tiếp bằng icon+chữ** ở S1 (mục 4.1).
- **Lỗi**: `ArtErrorState` [GIỮ]; khi giữ lại bộ lọc/chip phía trên thì giữ nguyên cấu trúc để người dùng không mất ngữ cảnh.
- **Quyền/gói**: `TaxNoPermission`, entitlement `WorkspacePremium` [GIỮ]; thêm `TaxAlertCard(Warning)` "Gói đã hết hạn, chỉ xem được" ở trên cùng thân thay vì chỉ là biểu ngữ mỏng khi màn có nhiều nút (không bắt buộc, Q-9).

---

## 5. Chi tiết dùng chung

### 5.1. Khung xương (skeleton) theo khuôn

Dựng bằng `Shimmer.kt`/`SkeletonRows.kt` hiện có (Dev xem chữ ký thực tế; không thêm thư viện). Quy tắc: bo `PosRadius.card` cho thẻ lớn, `PosRadius.tile` cho khối nhỏ; nhịp chớp 800 ms giữ; khi giảm chuyển động thì tĩnh `surfaceVariant` alpha 0,5. Mỗi skeleton một `testTag` cũ (`tax_overview_loading`, `tax_profile_loading`, `tax_decl_loading`, `tax_list_skeleton`) và `contentDescription = "Đang tải"`.

| Skeleton | Khuôn |
|---|---|
| S1 | hero 168dp: dòng nhãn 12dp, số 36dp, chip 24dp, hai thanh 8dp; hai ô số 96dp cạnh nhau; bảng 4 hàng 32dp |
| S2 | thẻ trạng thái 80dp; 3 thẻ 140dp với khối ô nhập 56dp |
| S3 | 4 thẻ: vạch trái 4dp, ô icon 40dp, dòng 16dp (55%), dòng 12dp (80%), hai khối số 48dp |
| S4 | dải chip 28dp; hero 180dp; hai ô số 88dp; 3 khối "chỉ tiêu" 3 hàng |

### 5.2. Minh họa rỗng/lỗi

Giữ `EmptyArt(icon, CashflowKind.Neutral, badges=false)` (đã có, tương thích M9). Không thêm hình mới. Với "ngoài phạm vi hỗ trợ" không dùng trang rỗng toàn màn (người dùng vẫn cần xem/sửa hồ sơ).

### 5.3. Sáng/tối

- Tối: mọi thẻ tonal (V-01); chip `statusTone` dùng container alpha 0,22 + `onContainer` sáng (đo ≥ 4,5:1 với 161C20: `successContent()` 9:1, `warningContent()` 10:1, `infoContent()` ~8:1); thanh trái giữ accent (3:1 hình).
- Sáng: container pastel `SuccessContainer`/`WarningContainer`/`InfoContainer`/`ErrorContainer`, chữ `*Content`.
- Hero teal [GIỮ] cả hai chế độ.
- Font 130% và 200%: `TaxStatTile` xếp dọc; bảng quý chuyển thẻ dọc; chip cho phép 2 dòng; nút đáy co theo nội dung nhưng ≥ 56dp.

---

## 6. Gói việc cho Dev-frontend (làm tuần tự P0 → P9)

Mỗi gói: sửa/thêm ở đâu, nghiệm thu **nhìn thấy được** (chụp sáng/tối, font 100% và 130%, emulator). Chuỗi mới ghi ở mục 8. Không đổi test logic; chỉ thêm/đổi test hiển thị nếu cần.

### P0. Nền tảng thị giác (token, chip, thẻ, số, nút vô hiệu)
- Thêm `PosSize` (`Dimens.kt`); thêm `StatusTone`/`statusTone()` (`SemanticContent.kt`); sửa `AppStatusChip` (+`ChipSize`), `AppSectionCard` (+`tonal`, `trailing`, `titleMaxLines`), `AppHeroChip`, màu vô hiệu `AppPrimaryButton`/`AppOutlinedButton`; kiểm/sửa `MoneyText` căn phải (V-04).
- Nghiệm thu: (a) chip NHÁP/ĐÃ CHỐT/ĐÃ NỘP/QUÁ HẠN đọc rõ ở sáng và tối (đo ≥ 4,5:1, đính kèm số đo vào PR); (b) M6, M9 chụp lại chip: không lệch bố cục, chữ rõ hơn hoặc bằng cũ; (c) thẻ có `tonal=true` ở tối có nền tonal, không viền; `tonal=false` y hệt cũ (so ảnh M9); (d) số trong `TaxLineRow` thử: "0 đ" và "1.200.000.000 đ" cùng đứng mép phải; (e) nút "Chốt tờ khai" mờ vẫn đọc được ở tối (xem `g1/j1`).

### P1. S4 tóm tắt + biểu ngữ + cảnh báo (phần nằm trên nếp gập)
- Thêm `TaxHeroAmountCard`, `TaxStatTile`, `TaxAlertCard`, `TaxWarningGroup`; sửa `DeclarationBanners`, `DeclarationSummaryCard`, `DeclarationHero` (chip ra khỏi hero), `DeclarationWarnings`; thanh lý do ở `barReasonText`.
- Nghiệm thu: bốn biến thể (xem thử/nháp/đã chốt/đã nộp) nhận ra ngay bằng tông + icon; số thuế phải nộp là số lớn nhất của thẻ; chỉ **một** thẻ cảnh báo trạng thái (không còn 4 chỗ lặp: cảnh báo chặn chỉ một lần); chip không dính mép hero; cảnh báo INFO gập, màn nháp có 3 cảnh báo vẫn thấy tiêu đề "Chỉ tiêu" không cuộn quá một lần.

### P2. S4 bảng chỉ tiêu
- Thêm `TaxKeyValueRow`; sửa `TaxLineRow` (dùng lại), `QuarterBlocksCard`, `SettlementLinesCard`, `NoticeRevenueCard`, `IndustrySection`, `DeclarationMeta`, `DeclarationInputsCard` (+chip "Bắt buộc").
- Nghiệm thu: số thẳng cột phải mọi dòng; vạch mảnh; nhóm có tiêu đề; [17] nổi bật; quý đóng có tóm tắt một dòng; meta gập; ở font 130% không có số bị cắt.

### P3. S1 Tổng quan
- Thêm `TaxThresholdBar`; sửa `TaxRevenueHeroCard`, `TaxCurrentQuarterCard`, `TaxQuartersCard`, `TaxEinvoiceCard`, `TaxBlockedBanner`, `TaxShortcutRow`; đổi thứ tự trong `OverviewBody` (cảnh báo lên sau thẻ thuế quý); ẩn chip năm khi một năm; `TaxOverviewSkeleton`.
- Nghiệm thu: số doanh thu 32sp; thanh vượt mốc hiện vạch 100% và phần vượt (dữ liệu mẫu 1,2 tỷ trên mốc 1 tỷ: thấy phần vượt, chip/chữ "120%"); GTGT và TNCN thành hai ô số; bảng quý có tiêu đề cột; khi tải thấy khung xương đúng khuôn, không còn vòng quay.

### P4. S2 Hồ sơ + trạng thái "ngoài phạm vi hỗ trợ"
- Bỏ `MethodCard`, `ProvisionalCard` khỏi `ProfileForm`; thêm `TaxProfileStatusCard`; sửa `PriorRevenueCard`, `BusinessCard`, `ReductionCard`, `EinvoiceCard`; thêm `disabledReason` ở `ProfileSaveBar`; `TaxProfileSkeleton`; hộp xác nhận chuyển phương pháp (`showSwitchConfirm`) không còn đường vào, xóa khỏi giao diện (state có thể giữ cho đến khi backend dọn).
- Nghiệm thu: không còn đoạn chọn phương pháp; thẻ trạng thái đầu thân; với doanh thu năm trước trên 3 tỷ thấy chip "Ngoài phạm vi hỗ trợ" + thẻ cảnh báo Warning, ô vẫn sửa được; với dưới 3 tỷ thấy chip "Trong phạm vi hỗ trợ"; "Đang dùng" là hàng nổi có chip nguồn; nút lưu mờ có lý do; con trỏ vẫn về ô lỗi sau lỗi máy chủ.

### P5. S3 Danh sách
- Sửa `Filters` (một hàng chip gọn + sheet chọn), `DeclarationCard` (vạch trái, icon, số thuế nổi, bỏ alpha), `DeclarationSkeleton` theo khuôn, ẩn nút đáy khi rỗng-chưa-lọc.
- Nghiệm thu: từ đỉnh màn tới thẻ đầu tiên ≤ 110dp (hiện ≈ 220dp); trạng thái nhận ra bằng vạch trái + chip; số thuế lớn hơn doanh thu; tờ khai bị thay thế vẫn đọc rõ (không mờ cả thẻ); tải thấy đúng khuôn thẻ.

### P6. S3b Bảng "Lập tờ khai"
- Sửa `NewDeclarationSheet` (năm một giá trị, `TypeOption` mới, `SheetError` → `TaxAlertCard`, footer với `disabledReason`, không bị cắt ở font 130%/200%).
- Nghiệm thu: ba thẻ loại đều một dòng tiêu đề, chiều cao đều; thẻ chọn có nền tonal + viền; lỗi nghiệp vụ là thẻ có icon + nút trong cột nội dung; nút "Xem thử" không bị cắt đáy ở mọi cỡ chữ; nút mờ nói rõ cần làm gì. Mô tả "Chỉ dành cho hộ tính TNCN theo lợi nhuận" được thay theo Q-3.

### P7. Hộp D1/D2/D3
- Sửa `DeclarationDialogs.kt` (và, nếu cần, thêm tham số `icon: ImageVector?` có mặc định null vào `AppDialog` để các hộp M9 không đổi); `FinalizeSummary` thành thẻ + `TaxKeyValueRow`; biến thể lỗi D1 có icon + tông; D2 dòng tóm tắt; D3 thẻ cảnh báo.
- Nghiệm thu: ba hộp có icon đầu; D1 số căn phải, câu hệ quả có khung; nút Hủy/Chốt ≥ 48dp (đo bằng ảnh: cao ≥ 120 px ở 2,5 px/dp); các biến thể lỗi D1 phân biệt được bằng icon và màu; hộp hiện lỗi trong hộp.

### P8. Trạng thái rỗng/lỗi/tải còn lại
- `TaxLoadErrorState` giữ ngữ cảnh (chip/bộ lọc phía trên); S1 rỗng thêm 3 bước gợi ý; `TaxNoPermission`/entitlement giữ; kiểm lại `LoadingState` còn dùng ở đâu trong tax (phải hết).
- Nghiệm thu: không màn M11 nào còn vòng quay toàn màn khi tải lần đầu; khối lỗi mạng có "Thử lại" và còn thấy chip năm/lọc phía trên; rỗng có hình + câu + nút (khi có quyền).

### P9. Kiểm tra cuối: sáng/tối, cỡ chữ, so M9
- Chụp lại toàn bộ danh mục ảnh `qa_m11` cho sáng/tối, font 100/130/200%, 360x640dp; kiểm 48dp; kiểm tab order theo mục 4; dọn dp/hex rời trong `ui/feature/tax/**` (V-10): không còn `\d+\.dp` ngoài `PosSpacing/PosRadius/PosSize` ở các tệp đã sửa (trừ độ dày viền 1/2dp, thanh trái dùng `PosSize.accentBar`).
- Nghiệm thu: bộ ảnh so sánh trước/sau đính kèm báo cáo QA; không có chữ bị cắt; không dùng màu làm cách duy nhất báo trạng thái; M6/M9 không đổi (diff ảnh).

---

## 7. Ánh xạ với quy tắc/UI

| Thành phần | Nguồn |
|---|---|
| Vùng chạm 48dp, khoảng cách nút | UIRule/UISkill vùng chạm; mục 2 spec UI |
| Màu theo nghĩa + luôn có nhãn chữ | UIRule ngữ nghĩa màu; mục 2.1 |
| Nút chốt mờ khi chưa đủ điều kiện + trạng thái gửi | `barActions`, `canFinalize`, `loading` (không đổi) |
| Ẩn theo quyền, hết hạn, mất mạng | `TaxBanners`, `canManage`, `writeEnabled`, `disabledReason` |
| Không ghi nợ, không "đồng bộ số dư" | Không có thành phần mới liên quan |
| Hộp xác nhận chốt/hủy, Hủy là nút an toàn | D1/D2/D3, mục 4.6 |
| Bốn trạng thái | mục 4.1 đến 4.7, 5.1 |
| Chống lỗi nhập, con trỏ về ô lỗi | S2 `ProfileFocus`, S4 `focus` (giữ) |
| Tiền `vi-VN` không thập phân | `MoneyInput.format`, `formatBalance` (giữ) |
| UI-01..UI-22 (AGENT_FRONTEND 11.2) | Bản này không đổi các điều khoản hành vi; các mục thị giác liên quan trực tiếp: màu theo nghĩa, vùng chạm, bốn trạng thái, biểu ngữ thuê bao/mất mạng, hộp xác nhận. Mã UI-xx chi tiết đã ánh xạ ở `m11-tax-declaration-ui.md`; khi Dev cần đối chiếu, dùng bảng đó |

---

## 8. Chuỗi cần thêm hoặc đổi (`strings_m11.xml`, tên khóa gợi ý)

Chỉ liệt kê chuỗi mới; chuỗi hiện có giữ nguyên. Nội dung do BA/nghiệp vụ duyệt trước khi chốt (đặc biệt phần phạm vi: Q-4).

| Khóa | Nội dung gợi ý (vi) | Dùng ở |
|---|---|---|
| `m11_prof_method_fixed_title` | Phương pháp tính thuế TNCN | S2 thẻ trạng thái |
| `m11_prof_method_fixed_value` | Theo % doanh thu | S2 |
| `m11_prof_method_fixed_note` | Ứng dụng hiện chỉ hỗ trợ tính theo doanh thu. | S2 |
| `m11_prof_scope_ok` | Trong phạm vi hỗ trợ | chip S2 |
| `m11_prof_scope_out_chip` | Ngoài phạm vi hỗ trợ | chip S2/S1 |
| `m11_prof_scope_out_title` | Ngoài phạm vi hỗ trợ | thẻ cảnh báo S2 |
| `m11_prof_scope_out_message` | Doanh thu năm trước trên 3 tỷ đồng. Ứng dụng chỉ hỗ trợ tính thuế theo doanh thu nên chưa lập hoặc chốt được tờ khai cho năm này. Bạn vẫn xem được số liệu đã có. (nháp, chờ duyệt) | S2 |
| `m11_prof_scope_out_short` | Năm này ngoài phạm vi hỗ trợ của ứng dụng. | S1 một dòng |
| `m11_prof_scope_open_profile` | Mở hồ sơ thuế | nút S1 (có thể dùng lại `m11_new_open_profile`) |
| `m11_prof_prior_label_short` | Số bạn nhập (đồng) | S2 nhãn ô |
| `m11_prof_prior_using` | Hệ thống đang dùng | S2 hàng nổi |
| `m11_prof_save_why_no_change` / `_has_error` / `_offline` / `_read_only` | Chưa có thay đổi / Có lỗi nhập, hãy sửa trước khi lưu / Cần có mạng để lưu / Gói đã hết hạn, chỉ xem được | lý do nút lưu |
| `m11_ov_estimate_title` | Thuế phải nộp ước tính | S1 (nếu có tổng) |
| `m11_ov_col_period` / `m11_ov_col_revenue` | Quý / Doanh thu | tiêu đề cột bảng quý (GTGT, TNCN dùng `m11_ov_vat`, `m11_ov_pit`) |
| `m11_ov_not_computed_short` | Chưa tính | quý chưa tính |
| `m11_ov_exceeded` | Vượt mốc | chip phần vượt ở thanh |
| `m11_list_filter_type_chip` / `m11_list_filter_status_chip` | Loại: %1$s / Trạng thái: %1$s | chip lọc gọn |
| `m11_list_filter_clear` | Xóa lọc | chip (có thể dùng lại `m11_list_clear_filter`) |
| `m11_list_summary` | %1$d tờ khai · %2$d quá hạn | dòng tóm tắt (nếu làm) |
| `m11_list_due_short` | Hạn %1$s | hàng 2 thẻ |
| `m11_new_year_fixed` | Năm %1$d | S3b khi một năm |
| `m11_new_btn_why_type` / `_why_quarter` / `_why_offline` / `_why_read_only` | Chọn loại tờ khai / Chọn quý / Cần có mạng / Gói đã hết hạn, chỉ xem được | lý do nút S3b |
| `m11_new_type_quarter_short` / `_notice_short` / `_settlement_short` | Tờ khai quý / Thông báo doanh thu năm / Quyết toán TNCN năm | tiêu đề thẻ loại (mã mẫu tách sang chip) |
| `m11_new_form_quarter` / `_notice` / `_settlement` | 01/CNKD / 01/TKN-CNKD / 02/CNKD-TNCN-QTT | chip mã mẫu |
| `m11_decl_total_payable` | Thuế phải nộp | S4 hero (nếu có tổng) |
| `m11_decl_banner_finalized` | Số liệu đã khóa. Muốn đổi, hãy lập bản bổ sung. | S4 đã chốt |
| `m11_decl_banner_submitted` | Đã ghi nhận nộp ngày %1$s. | S4 đã nộp |
| `m11_decl_days_left` | Còn %1$d ngày | chip hạn |
| `m11_decl_required` | Bắt buộc | chip [15] |
| `m11_decl_group_revenue` / `_taxable` / `_tax` | Doanh thu và chi phí / Thu nhập tính thuế / Thuế | nhóm quyết toán |
| `m11_decl_group_cumulative` / `_period` | Lũy kế / Trong quý | nhóm trong quý |
| `m11_decl_meta_toggle` | Thông tin phiên bản | meta gập |
| `m11_fin_icon_desc`... | (không cần: icon trang trí) | |
| `m11_fin_cta_lock_note` | Sau khi chốt, số liệu bị khóa. Muốn đổi phải lập bản bổ sung. | D1 (hoặc dùng lại `m11_fin_message`) |
| `m11_sub_summary` | %1$s · Phải nộp %2$s | D2 dòng đầu |
| `m11_sub_why_ref` | Nhập mã tiếp nhận | D2 lý do nút mờ |
| `m11_amend_replace_note` | Bản hiện tại sẽ bị thay thế nhưng vẫn xem lại được trong danh sách. | D3 |

Chuỗi `m11_prof_method_*` cũ: Dev rà `strings_m11.xml`, chỉ xóa khi không còn tham chiếu (kể cả `m11_warn_over_pct_max_forced`, đang dùng cho cảnh báo).

---

## 9. Câu hỏi mở về giao diện

- **Q-1**. Sửa `AppStatusChip` đổi chữ chip toàn app (M6, M9, M3...): chấp nhận một lượt chụp lại các màn khác, hay thêm tham số `accessible=true` chỉ tax dùng trước, gộp sau? (Spec chọn sửa mặc định vì lỗi tương phản có ở mọi module.)
- **Q-2**. `disabledReason` ở nút (3.1) hay giữ lý do ở `AppBottomActionBar` như hiện nay? Spec chọn tham số nút để dùng chung S2/S3b/S4; nếu BA muốn một cách thống nhất toàn app thì đưa vào `UISkill`.
- **Q-3**. Khi M11 chỉ hỗ trợ doanh thu: (a) mục "Tạm nộp" (`ProvisionalCard`) bỏ hẳn? (b) loại "Quyết toán TNCN năm (02/CNKD-TNCN-QTT)" ở S3b ("Chỉ dành cho hộ tính TNCN theo lợi nhuận") còn hay bỏ, và mô tả đổi thế nào? Spec giả định bỏ (a); (b) đợi quyết định BA, hiện để mô tả đang có kèm ghi chú "chưa duyệt".
- **Q-4**. Trạng thái "ngoài phạm vi hỗ trợ": backend trả cờ/mã nào (`methodSource == FORCED_OVER_3B`, trường mới, hay mã lỗi `NotApplicable`)? Quy định chính xác điều gì bị chặn (xem thử? tạo bản nháp? chốt? xuất tệp)? Nội dung câu giải thích do nghiệp vụ duyệt. Có cho "xuất Excel" các tờ khai đã có không? Spec để nút xem/xuất dùng được.
- **Q-5**. Bộ lọc S3: dùng sheet chọn (spec chính) hay giữ ba hàng chip nhưng gập? Cần chọn để giảm 130dp.
- **Q-6**. Máy chủ có trả sẵn **tổng thuế phải nộp** (GTGT + TNCN) cho quý không? Nếu không, hero S1/S3/S4 dùng doanh thu hoặc hai ô số; app **không tự cộng** để không phát sinh khác biệt với tờ khai chính thức.
- **Q-7**. Ẩn nút đáy "Lập tờ khai" ở trạng thái rỗng chưa lọc (vì đã có CTA giữa màn) có phù hợp với tiêu chí nghiệm thu cũ của QA (`tax_list_new`)? Cần cập nhật test nếu đổi.
- **Q-8**. Rút ngắn tiêu đề D2 ("Ghi nhận đã nộp trên cổng thuế") một dòng cần chuỗi mới; chấp nhận đổi chữ?
- **Q-9**. Có cần thẻ "Gói đã hết hạn" nổi ở đầu thân (ngoài biểu ngữ mỏng) cho màn nhiều nút ghi (S4)? Hiện biểu ngữ + lý do đáy đã đủ theo UIRule; chỉ thêm nếu QA thấy người dùng không hiểu vì sao nút mờ.
- **Q-10**. Hộp thoại: chiều cao nút hiện đo ≈ 42dp (D-5). Nếu đúng, sửa ở `AppDialog` chung (ảnh hưởng toàn app) hay chỉ trong M11?
- **Q-11**. `PosSize` mới: chấp nhận thêm vào `Dimens.kt` (dùng chung) hay đặt `TaxSize` riêng trong tax? Spec chọn `PosSize` để M6/M9 dọn dẹp dần.

---

## 10. Đề xuất, chưa duyệt

- Biểu đồ nhỏ (sparkline 4 cột) doanh thu theo quý ở S1 vẽ bằng `Canvas` như `Charts.kt` của M9, thay bảng quý khi không đủ chỗ.
- Hiệu ứng đếm lên (`rememberCountUp`) cho số hero S1/S4 như thẻ "Tồn cuối kỳ" M9 (tắt khi giảm chuyển động).
- Nhắc hạn nộp: hàng "Sắp đến hạn" ở S1 từ dữ liệu danh sách (cần API/dữ liệu; ngoài phạm vi hiện tại).
- Chia sẻ ảnh tóm tắt tờ khai (không phải Excel) cho zalo/email: ngoài đặc tả.

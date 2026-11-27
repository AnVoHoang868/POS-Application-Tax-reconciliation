# Báo cáo quản trị: màn Báo cáo trên Android (thiết kế lại, 2026-11-26)

Dùng `GET /reports/*` (`backend/Docs/M11_REPORTS_API.md`) và `GET pos/invoices`, `pos/invoices/{id}`. Chỉ ADMIN (cờ `report.view`).
Thay 4 tab bằng các thẻ; mỗi thẻ mở một màn con. Mục tiêu: thấy số ngay, bấm vào để kiểm chứng.

## 1. Màn Báo cáo (tab Dashboard)
- Hàng chip kỳ cuộn ngang (Hôm nay, 7 ngày, Tháng này mặc định, Tháng trước, Tùy chọn), chip kế tiếp lộ ra ở mép; dòng nhỏ ghi khoảng ngày.
- Kỳ tối đa 366 ngày, giờ VN, giữ trong `SavedStateHandle` (`from`, `to`). Hộp chọn ngày không cho ngày tương lai, khóa "Áp dụng" khi quá dài.
- 5 thẻ gọi song song, mỗi thẻ có tải, lỗi, rỗng riêng; Tồn kho không theo kỳ.

| Thẻ | Số chính | Dòng phụ |
|---|---|---|
| Doanh thu | doanh thu ròng | số đơn; thêm "tăng/giảm x% so kỳ trước" chỉ khi kỳ trước tải được và lớn hơn 0 |
| Lãi lỗ | lãi ròng | lãi gộp |
| Dòng tiền | thực nhận | ròng sau phí và hoàn |
| Sản phẩm bán chạy | tên sản phẩm đứng đầu theo số lượng | số lượng và doanh thu của nó |
| Tồn kho | tổng giá trị tồn | số sản phẩm |

Kỳ trước = cùng số ngày, kết thúc ngay trước ngày bắt đầu. Bấm thẻ (khi có dữ liệu) mở màn con, mang kỳ qua tham số điều hướng `from`/`to`.

## 2. Màn con
Route riêng, có Back, hiện lại kỳ và cho đổi kỳ; kỳ đổi trong màn con không ghi ngược về màn Báo cáo.

| Màn | Nội dung |
|---|---|
| Doanh thu | Doanh thu ròng lớn, số đơn, tổng hóa đơn, hoàn trả (ròng = tổng trừ hoàn trả). Biểu đồ cột. Danh sách hóa đơn hoàn tất của kỳ, mới trên cùng, phân trang cursor. Ô tìm (mã, SĐT). Nút "Lọc" mở bảng chọn phương thức (Tất cả, Tiền mặt, VietQR, Chuyển khoản) áp lên cả biểu đồ và danh sách. Nhóm Ngày/Tuần/Tháng tự chọn theo độ dài kỳ (≤31 ngày theo ngày, ≤120 theo tuần, còn lại theo tháng), một menu nhỏ để đổi. Bấm hóa đơn mở chi tiết chỉ xem |
| Lãi lỗ | Bảng gọn: doanh thu thuần, giá vốn, lãi gộp, chi phí vận hành, phí thanh toán, hao hụt (tạm tính), lãi ròng nổi bật |
| Dòng tiền | Thực nhận, phí, hoàn, ròng; tách tiền mặt/chuyển khoản; biểu đồ xếp chồng theo ngày; danh sách ngày phát sinh |
| Sản phẩm bán chạy | Segmented Số lượng/Doanh thu/Lợi nhuận (cuối chỉ khi có `product.write`), top 10. Bấm sản phẩm mở hóa đơn hoàn tất của kỳ có sản phẩm đó (`product_id`) |
| Hóa đơn của sản phẩm | Dùng chung danh sách hóa đơn với màn Doanh thu |
| Tồn kho | Ảnh chụp hiện tại, không có thanh kỳ: tổng giá trị, số lượng, số sản phẩm, công tắc "Hiện cả hàng hết", 50 dòng một trang |

- Chi tiết chỉ xem = màn `pos_invoices/{invoiceId}` với `readOnly=true`: ẩn thanh nút (thu thêm, hủy, chia sẻ biên lai, trả hàng) và thẻ chuyển khoản chờ; ViewModel bỏ qua mọi sự kiện thay đổi. Không có tham số thì như cũ.
- Lọc hóa đơn: `GET pos/invoices?status=COMPLETED&from&to&date_basis=completed`, thêm `product_id`, `payment_method` (tùy chọn). `date_basis=completed` để tổng và danh sách khớp `/reports/revenue` (cùng tính theo ngày hoàn tất).

## 3. Biểu đồ (Canvas, màu theme, không thêm thư viện)
Cột bo góc trên (âm: bo góc dưới, dưới đường 0, màu error). Lưới nhạt, 3 đến 4 mốc trục, nhãn "1,2 tr". Cột chọn đậm kèm tooltip nổi (ngày, số tiền). Cột cao nhất nhấn nhẹ. Đường trung bình nét đứt có nhãn. Vẽ lên khi mở (tắt khi giảm chuyển động). Cột rộng tối thiểu `PosSize.reportBarMinSlot`; nhiều cột thì cuộn ngang, trục dọc đứng yên, mở ở cuối. Logic thuần ở `ChartMath` có test; có `contentDescription` tóm tắt.

## 4. Trạng thái và lỗi
Mỗi khối: tải (skeleton), rỗng (nêu kỳ), lỗi (thử lại), thành công. Có `NoPermission` (thiếu `report.view`) và `OfflineBanner`.
`REPORT_RANGE_TOO_LARGE`, `VALIDATION_FAILED` báo "Chọn lại kỳ"; `ENTITLEMENT_REQUIRED` thẻ gói, không thử lại; `PERMISSION_DENIED` báo không có quyền; mạng hoặc hết thời gian có thử lại. Tải lại giữ dữ liệu cũ kèm thanh tiến độ, lỗi hiện Snackbar; có mạng lại tự thử lại phần lỗi.

## 5. Kiến trúc
DTO → mapper → domain → `ReportsRepository`/`PosRepository` → UseCase → ViewModel (State/Event/Effect) → Screen, mỗi màn trong `ui/feature/reports/<màn>/`. Dùng chung: `ReportPeriod`, `ReportScreenCore`, `SectionLoader`, `InvoicePager`, `ReportDetailScaffold`, `ChartFrame`/`ChartMath`. Chuỗi `strings_reports.xml` (`rep_`), token `PosSize.report*`. Điều hướng: `ReportsNavGraph.kt`.

## 6. Chưa làm / chưa kiểm
Chưa có kéo-để-tải-lại. Chưa xem trên thiết bị: biểu đồ ở 360dp, chế độ tối, tooltip sát mép, cuộn ngang. Danh sách bucket theo kỳ không còn, TalkBack chỉ có `contentDescription` tóm tắt.

# M10 Màn Đối soát (Android)

Phạm vi: tab "Đối soát" của Dashboard (`ReconciliationScreen()`, không tham số, ViewModel lấy bằng `hiltViewModel()`).
Backend không đổi. Quyền: `reconciliation.manage` (chỉ ADMIN). Nguồn: `backend/app/modules/reconciliation/`.

## Quyết định

| Mã | Quyết định |
|---|---|
| D-1 | Tab nằm trong Scaffold của Dashboard nên không có hero riêng: đầu tab là một hàng tiêu đề "Đối soát" + nút "Nhập sao kê". |
| D-2 | Chi tiết là bottom sheet (`AppBottomSheet`), nhập sao kê là hộp thoại toàn màn hình. Cả hai mở từ trạng thái của `ReconciliationViewModel` nên không cần đổi điều hướng. |
| D-3 | Backend chỉ có hai `processing_status`: `UNHANDLED` và `RESOLVED`. Tab "Cần xử lý" = `UNHANDLED`; tab "Đã xử lý" = `RESOLVED` (gồm dòng khớp tự động, vì khớp đủ tiền được ghi `RESOLVED`). Không lọc theo `result`. |
| D-4 | Tab "Chưa xác minh" dùng `GET /reconciliation/unverified-payments`; tổng số và tổng tiền lấy từ `total`, `total_amount`. |
| D-5 | Không lọc ngày: dashboard và danh sách lấy toàn bộ. Phân trang cursor 30 dòng/lần, tự tải thêm khi gần cuối. |
| D-6 | Màu chip theo `ChipTone` của theme: Khớp (MATCHED, MANUAL_CONFIRMED) = Success, Thiếu tiền = Warning (vàng), Thừa tiền = Info (xanh dương; theme chưa có tông cam nên không tự thêm màu), Không khớp = Error (đỏ nhạt). |
| D-7 | Hành động chỉ hiện theo `allowed_actions` của máy chủ. Mọi hành động bắt buộc ghi chú 1..500 ký tự, có hộp thoại xác nhận, nút khóa khi đang gửi. Không có id chống lặp (API không nhận); gửi lặp sẽ nhận 409 `RECONCILIATION_ALREADY_RESOLVED` và màn tự tải lại chi tiết. |
| D-8 | "Ghi thu khác" lấy danh mục `GET /expense-categories?type=OTHER_INCOME&status=ACTIVE`. "Khớp với thanh toán" chỉ chọn trong `suggestions` (không tự khớp). |
| D-9 | Nhập sao kê: tài khoản loại BANK, trạng thái ACTIVE. Số cột hiển thị 1-based, đổi sang 0-based khi gửi (cột 1..40). Chế độ tiền: "Ghi có / Ghi nợ" (bắt buộc cột ghi có) hoặc "Một cột số tiền có dấu" (bắt buộc cột số tiền). Cột đã chọn không được trùng nhau. Dòng tiêu đề 1..200. |
| D-10 | `import_batch_id` UUIDv7 sinh một lần cho mỗi lượt nhập (lưu `SavedStateHandle`), dùng chung cho "Xem trước" và "Ghi". Chọn lại tệp hoặc bấm "Nhập tệp khác" sinh id mới. Sửa tài khoản, tệp hay cột sau khi xem trước thì phải xem trước lại. |
| D-11 | Tệp > 5 MB báo ngay trên máy, không gửi. Chỉ nhận .xlsx, .xls, .csv (theo đuôi tên). Nội dung tệp chỉ giữ trong bộ nhớ ViewModel, không ghi đĩa, không log. |
| D-12 | Công tắc "Nhớ cấu hình cột" mặc định bật; sau khi ghi thành công mới `PUT /import-mapping`. Lưu cấu hình lỗi không làm hỏng kết quả nhập (chỉ báo nhẹ). |
| D-13 | `@LongTimeout(readSeconds = 90)` cho `POST /imports`. |

## Bố cục

1. Hàng tiêu đề: "Đối soát" và nút "Nhập sao kê" (mờ khi offline/chỉ đọc).
2. Dải tổng quan (`/dashboard`): lưới 2x2 ô đếm Khớp, Thiếu tiền, Thừa tiền, Không khớp; thẻ "Còn chờ xử lý" (số khoản, số tiền); dòng "Thanh toán chưa xác minh"; thẻ cảnh báo lệch số dư cho mỗi tài khoản có `difference != 0` (sổ sách, sao kê, chênh).
3. Ba tab phân đoạn, danh sách cuộn. Mỗi dòng: số tiền, giờ Việt Nam, nội dung CK (tối đa 2 dòng), chip kết quả. Dòng chưa xác minh: số tiền, mã đơn, tài khoản, số giờ chờ.
4. Chi tiết (sheet): tiền sổ sách vs ngân hàng, chênh lệch, thanh toán liên quan, gợi ý khớp, nút hành động; dòng đã xử lý hiện lịch sử (hành động, ghi chú, thời điểm).
5. Nhập sao kê (toàn màn hình): tài khoản, tệp, ghép cột, nút Xem trước, khối xem trước (mới/trùng/lỗi, dòng lỗi, kết quả dự kiến), nút Ghi, khối kết quả.

## Bốn trạng thái (mọi khối)

| Khối | Tải | Rỗng | Lỗi | Thành công |
|---|---|---|---|---|
| Dải tổng quan | skeleton | không có dữ liệu thì ẩn thẻ cảnh báo | dòng lỗi + Thử lại | các ô số |
| Danh sách | `SkeletonRows` | `EmptyState` gợi ý "Nhập sao kê" | `ErrorState` + Thử lại; lỗi tải thêm: dòng Thử lại cuối danh sách | các dòng |
| Chi tiết | spinner | (không có) | `ErrorState` + Thử lại | nội dung |
| Nhập sao kê | spinner tải tài khoản/cấu hình | chưa có tài khoản ngân hàng: nhắn tạo tài khoản | lỗi từng bước, nút thử lại | kết quả khớp |

Không có quyền: `ArtEmptyState` "Bạn không có quyền". Mất mạng: `OfflineBanner`; nút ghi mờ. Gói hết hạn (`subscriptionReadOnly`): `ReadOnlyBanner`, nút ghi mờ.

## Lỗi (theo `error.code`)

| Mã | Xử lý |
|---|---|
| 409 `RECONCILIATION_ALREADY_RESOLVED` | báo "đã được xử lý", tải lại chi tiết và danh sách |
| 422 `RESOLUTION_NOT_ALLOWED` | báo không phù hợp, tải lại chi tiết (lấy `allowed_actions` mới) |
| 400 `VALIDATION_FAILED` | báo dữ liệu chưa hợp lệ |
| 413 `IMPORT_FILE_TOO_LARGE` | báo tệp quá 5 MB |
| 422 `IMPORT_FILE_INVALID`, `IMPORT_MAPPING_REQUIRED`, `IMPORT_ACCOUNT_NOT_BANK` | báo từng mã riêng |
| mạng / timeout | báo mất mạng / chậm, có thử lại |
| 401, 403 gói | do `ErrorHandler` toàn cục |

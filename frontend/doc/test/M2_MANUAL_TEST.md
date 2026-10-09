# M2 — Test thủ công trên thiết bị

Những ca bên dưới **không thể kiểm bằng test tự động** vì cần camera, thư viện ảnh, FileProvider hoặc giao diện thật. Các ca còn lại (ViewModel, repository, DTO, backend) đã có test tự động.

Chuẩn bị: một tài khoản ADMIN và một tài khoản STAFF không có `product.write`; máy chủ đang chạy; điện thoại có camera.

## A. Danh mục
| # | Bước | Kết quả mong đợi |
|---|---|---|
| A1 | Menu Thêm → Sản phẩm → menu ba chấm → Quản lý danh mục (hoặc mục cuối của bộ lọc danh mục) | Mở màn Danh mục, chưa có thì hiện trạng thái trống kèm nút Thêm |
| A2 | Thêm danh mục "Phụ kiện", rồi thêm lại đúng tên đó | Lần hai báo lỗi tên đã dùng ngay dưới ô nhập |
| A3 | Dùng công tắc Hiển thị, menu ba chấm Sửa/Xóa trên một danh mục | Nhãn "Đã ẩn" xuất hiện rồi mất; tên cập nhật |
| A4 | Xóa danh mục đang có sản phẩm | Thông báo không xóa được (CATEGORY_NOT_EMPTY), danh mục còn nguyên |
| A5 | Đăng nhập STAFF, mở Danh mục | Chỉ xem, không có nút thêm, sửa, xóa |

## B. Danh sách sản phẩm
| # | Bước | Kết quả mong đợi |
|---|---|---|
| B1 | Danh sách trống | Hiện trạng thái trống; ADMIN có nút Thêm, STAFF thì không |
| B2 | Gõ tên, SKU hoặc mã vạch vào ô tìm | Danh sách lọc sau khoảng 0,35 giây, không giật |
| B3 | Lọc danh mục, loại, Sắp hết hàng, Sắp hết hạn | Danh sách đổi theo; bỏ lọc thì đầy đủ lại |
| B4 | Có hơn 30 sản phẩm, cuộn xuống cuối | Tự tải thêm, không trùng dòng |
| B5 | Tắt mạng rồi kéo tải lại | Có thông báo lỗi và nút Thử lại; bật mạng, bấm Thử lại thì tải được |
| B6 | Thêm sản phẩm rồi quay lại danh sách | Danh sách tự làm mới, thấy sản phẩm mới |
| B7 | Cuộn tới hết danh sách | Dòng cuối không bị thanh menu dưới che |
| B8 | Nhìn thẻ sản phẩm | Ảnh vuông bo góc (chưa có ảnh thì hiện chữ cái đầu tên), tên, SKU · loại, giá nổi bật; nhãn tồn kho cam khi sắp hết, đỏ khi hết hàng hoặc ngừng bán |
| B9 | Chọn một bộ lọc rồi bấm Xóa lọc | Mọi chip lọc về mặc định, danh sách đầy đủ lại; ô tìm kiếm có nút x để xóa chữ |

## C. Thêm và sửa sản phẩm
| # | Bước | Kết quả mong đợi |
|---|---|---|
| C1 | Thêm hàng hóa giá 150.000, nhóm thuế phân phối hàng hóa | Lưu được; chi tiết hiện tồn 0; form không có ô nhập tồn, có dòng giải thích tồn khóa |
| C1b | Nhập giá bán 1250000 | Ô hiện 1.250.000 kèm ký hiệu ₫; con trỏ không nhảy lung tung khi gõ giữa dãy số |
| C1c | Nhìn bố cục form | Phần Hình ảnh ở đầu, ba thẻ chọn loại (Hàng hóa / Dịch vụ / Combo), nút Lưu cố định ở đáy, bàn phím bật lên vẫn thấy nút |
| C2 | Mở form thêm sản phẩm | Không có ô SKU; sau khi lưu, SKU do hệ thống tự sinh và chỉ hiện ở màn chi tiết |
| C3 | Nhập mã vạch đã có | Báo lỗi trùng ngay tại ô tương ứng |
| C4 | Chọn loại Dịch vụ | Mất ô giá nhập, ngưỡng tồn, hạn dùng; nhóm thuế đổi sang dịch vụ |
| C5 | Bật Có bảo hành mà để trống số ngày | Báo lỗi tại ô số ngày |
| C6 | Sửa sản phẩm đã tạo | Chip loại sản phẩm bị khóa, có dòng giải thích |
| C7 | Sửa, xóa trắng ô mã vạch rồi lưu | Mã vạch được xóa trên máy chủ |
| C8 | Mất mạng khi bấm Lưu rồi bấm Lưu lại khi có mạng | Chỉ tạo **một** sản phẩm (id sinh sẵn) |
| C9 | Đăng nhập STAFF, mở form (nếu vào được) | Màn báo không có quyền |

## D. Ảnh sản phẩm
| # | Bước | Kết quả mong đợi |
|---|---|---|
| D1 | Thêm ảnh, chọn Chụp ảnh lần đầu | Hỏi quyền camera; cấp quyền thì mở camera; chụp xong ảnh hiện trong form |
| D2 | Từ chối quyền camera | Không mở camera, không treo màn hình; vẫn chọn được từ thư viện |
| D3 | Chọn ảnh lớn từ thư viện (ảnh 12 MP) | Tải lên thành công, không báo quá dung lượng |
| D4 | Chụp ảnh khi cầm ngang hoặc dọc điện thoại | Ảnh hiện đúng chiều |
| D5 | Sản phẩm mới: chọn ảnh trước khi lưu | Ảnh giữ trong form, tải lên sau khi lưu; mở chi tiết thấy ảnh |
| D6 | Sản phẩm đã có 5 ảnh | Mất ô thêm ảnh |
| D7 | Xóa một ảnh ở chế độ sửa | Ảnh biến mất cả sau khi mở lại |
| D8 | Chi tiết sản phẩm | Ảnh hiện đủ, ảnh chính có nhãn trong form |

## E. Quét mã vạch (ML Kit)
| # | Bước | Kết quả mong đợi |
|---|---|---|
| E1 | Từ danh sách, chạm Quét mã vạch lần đầu | Hỏi quyền camera |
| E2 | Từ chối quyền | Hiện màn giải thích kèm nút Cấp quyền camera |
| E3 | Quét mã của sản phẩm đã có (EAN-13) | Mở chi tiết sản phẩm; Back quay về danh sách, không quay lại màn quét |
| E4 | Quét mã chưa có (ADMIN) | Hiện thẻ "chưa có trong cửa hàng" với nút Thêm sản phẩm và Quét lại; Thêm mở form có sẵn mã vạch |
| E5 | Như E4 nhưng tài khoản STAFF | Chỉ có nút Quét lại |
| E6 | Quét mã QR, Code128, EAN-8, UPC-A | Đọc được |
| E7 | Trong form, chạm biểu tượng quét cạnh ô mã vạch | Quét xong quay về form, ô mã vạch điền sẵn, dữ liệu đã nhập không mất |
| E7b | Mở màn quét | Nền tối có khung sáng bốn góc, vạch quét chạy lên xuống, gợi ý trong khung bo tròn; mã chưa có hiện thẻ kèm nút Quét lại / Thêm sản phẩm |
| E8 | Giữ camera trước một mã vạch | Không gọi tra cứu lặp nhiều lần |
| E9 | Xoay màn hình, thoát ứng dụng rồi quay lại | Camera hoạt động lại, không treo |
| E10 | Tắt mạng rồi quét | Báo lỗi mạng (không báo nhầm "chưa có"); Quét lại dùng được |

## F. Combo
| # | Bước | Kết quả mong đợi |
|---|---|---|
| F1 | Tạo sản phẩm loại Combo, bấm Lưu | Tự chuyển sang màn chọn thành phần |
| F2 | Thêm 1 chuột và 1 bàn phím, số lượng 1 | Lưu được; chi tiết hiện danh sách thành phần |
| F3 | Mở lại bộ chọn | Không thấy combo khác và chính combo đang sửa |
| F4 | Nhập số lượng 0 hoặc để trống | Báo lỗi ở dòng đó, không gửi |
| F5 | Lưu combo không có thành phần | Báo cần ít nhất một thành phần |
| F6 | Chi tiết combo: dòng Bán được tối đa | **Chờ M3.** Chưa có phiếu nhập nên tồn thành phần = 0 và dòng này luôn là 0; công thức đã có test tự động ở backend |

## G. Chi tiết, lô và sổ kho
| # | Bước | Kết quả mong đợi |
|---|---|---|
| G1 | ADMIN mở chi tiết hàng hóa | Thấy giá nhập, giá vốn bình quân, sổ kho |
| G1b | Mở chi tiết sản phẩm nhiều ảnh | Ảnh trượt ngang có chấm báo vị trí; thẻ Tồn kho và Giá vốn nổi bật; nút Xóa nằm trong menu ba chấm |
| G2 | STAFF mở chi tiết | **Không** thấy giá nhập, giá vốn, lô, sổ kho |
| G3 | Hàng bật quản lý hạn dùng | Có mục Lô hàng còn tồn; **đúng số lô và hạn chờ M3** (chưa có phiếu nhập nên danh sách trống) |
| G4 | Sổ kho hơn 50 dòng | **Chờ M3** (chưa có phiếu nhập để tạo biến động kho). Hiện chỉ kiểm tra sổ kho trống hiện dòng "Chưa có biến động kho" |
| G5 | Xóa sản phẩm còn tồn | **Chờ M3.** Sản phẩm mới luôn tồn 0 nên chưa thể tạo ca còn tồn; luật PRODUCT_HAS_STOCK đã có test tự động ở backend |
| G6 | Xóa sản phẩm tồn 0 | Quay về danh sách, sản phẩm biến mất |
| G7 | Sửa rồi quay lại chi tiết | Dữ liệu mới hiển thị ngay |

## H. Giao diện chung
| # | Bước | Kết quả mong đợi |
|---|---|---|
| H1 | Bật chế độ tối, mở các màn M2 | Chữ, thẻ, hộp thoại đủ tương phản |
| H2 | Mở bàn phím ở form sản phẩm | Ô đang nhập không bị bàn phím che; chạm ngoài ô thì ẩn bàn phím |
| H3 | Mở hộp thoại thêm danh mục khi bàn phím bật | Hộp thoại không bị thanh điều hướng hoặc bàn phím che |
| H4 | Màn hình nhỏ (5 inch) | Thanh tìm kiếm, nút quét và hàng bộ lọc ở màn Sản phẩm không bị cắt |

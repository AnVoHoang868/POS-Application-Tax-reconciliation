# M11 — Cấu trúc biểu mẫu thuế và sổ kế toán (phục vụ lát S7: xuất Excel đối chiếu và sổ sách)

Trạng thái: bản BA, chờ người dùng đối chiếu PDF gốc. Không thay thế `m11-spec.md`.
Phạm vi tài liệu: chỉ ghi nhận cấu trúc, mã chỉ tiêu, quy tắc ngắn và dẫn nguồn. Không chép nguyên văn điều luật. Mọi tên bảng và cột POS dùng đúng như `m11-spec.md` (mục 3.3, 3.6.2, 4, 7); tài liệu này không đặt tên mới.

## 0. Cách đọc

Nguồn là bản OCR (tesseract, mục `INDEX.txt`). "Trang OCR" là số thứ tự trang của file PDF (dòng `=== TRANG N ===`), không phải số in trên trang. Riêng TT89 là 839 trang, số trang của phụ lục in trên giấy khác số trang file.

Nhãn độ tin cậy:

| Nhãn | Ý nghĩa |
|---|---|
| OCR-văn xuôi | Câu chữ điều khoản, đọc được dù mất dấu thanh. Dùng được, vẫn nên liếc PDF với con số quan trọng. |
| OCR-bảng, cần đối chiếu PDF gốc | Biểu mẫu hoặc bảng bị vỡ cột. Danh sách chỉ tiêu và mã chỉ tiêu có thể thiếu hoặc sai. Phần "suy luận" là suy ra từ thứ tự mã, chưa nhìn thấy cột. |
| Không tìm thấy | Đã tìm cả dạng không dấu và biến thể OCR, không có kết quả. |

Mã chỉ tiêu trong bảng viết như trong biểu mẫu (`[09a]`). Chữ `đ` trong mã (`[10đ]`) bị OCR đọc thành `d`, `đ` hoặc `3`.

---

## 1. Mẫu 01/CNKD (TT50 sửa TT18) và quan hệ với TT89

### 1.1 Mẫu nào được thay, mẫu nào còn hiệu lực

| Mẫu | Văn bản đang hiệu lực | Ai thay | Độ tin cậy | Trang OCR |
|---|---|---|---|---|
| 01/CNKD | TT50 (kèm Thông tư, trang 10 đến 15) | TT50 Điều 3 thay mẫu 01/CNKD của TT18 bằng mẫu của TT50. **TT89 Điều 99.5 và Phụ lục I không liệt kê 01/CNKD trong các mẫu bị thay** (đã tìm `/CNKD` trong toàn bộ TT89: chỉ có 01/TKN-CNKD, 02/CNKD-TNCN-QTT, và dòng chú thích "cho phép điều chỉnh tờ khai 01/CNKD đã kê khai"). Kết luận: 01/CNKD của TT50 còn hiệu lực. | OCR-văn xuôi | TT50 tr.2 (Điều 3); TT89 tr.199 (Điều 99.5), tr.365 (dòng chú thích) |
| 01/TKN-CNKD | TT89 (tr.365 đến 371) | TT89 Điều 99.5 thay mẫu của TT50 | OCR-văn xuôi | TT89 tr.199 |
| 02/CNKD-TNCN-QTT | TT89 (tr.372 đến 375) | TT89 Điều 99.5 thay mẫu của TT18 | OCR-văn xuôi | TT89 tr.199 |
| 01/BK-STK | TT18 (không bị TT50 hay TT89 thay) | Không | OCR-văn xuôi | TT18 tr.31 |
| 01/BK-HTK | TT18 (không bị thay) | Không | OCR-văn xuôi | TT18 tr.44 |

TT89 Điều 99.5 còn thay 01/XSBHĐC, 01/BK-XSBHĐC, 01/TCKT, 01/BK-KTHTKD (ngoài phạm vi M11). Bản đính chính đổi tên hai mẫu đầu, xem mục 6.

### 1.2 Đối tượng và kỳ khai của 01/CNKD (TT50 tr.10, tr.15)

| Mã | Nội dung | Ghi chú cho POS | Độ tin cậy | Trang |
|---|---|---|---|---|
| Tiêu đề | Hộ có doanh thu năm trên 01 tỷ | Trường hợp B và C trong spec | OCR-văn xuôi | 10 |
| Ô chọn 1 và 2 | TNCN trên doanh thu tính thuế / TNCN trên thu nhập tính thuế | Phương pháp: % (B) hoặc lợi nhuận (C) | OCR-bảng, cần đối chiếu PDF gốc | 10 |
| Ô chọn 3 | Chỉ kinh doanh trên sàn TMĐT, nền tảng số không có chức năng đặt hàng và thanh toán | Ngoài phạm vi | OCR-bảng, cần đối chiếu PDF gốc | 10 |
| Ô chọn 4 | Khai các loại thuế khác (TTĐB, tài nguyên, thuế/phí BVMT) | Ngoài phạm vi | OCR-bảng, cần đối chiếu PDF gốc | 10 |
| Ô chọn 5 | Đề nghị cấp hóa đơn điện tử có mã theo từng lần phát sinh | Ngoài phạm vi | OCR-bảng, cần đối chiếu PDF gốc | 10 |
| [01] | Kỳ tính thuế | | OCR-văn xuôi | 10 |
| [01a] | Tháng | Ghi chú tr.15: dành cho doanh thu năm trên 50 tỷ. Ngoài phạm vi | OCR-văn xuôi | 10, 15 |
| [01b] | Quý | Dành cho doanh thu năm trên 01 tỷ đến 50 tỷ. **Dùng cho M11** | OCR-văn xuôi | 10, 15 |
| [01c] | Lần phát sinh | Dành cho hộ chưa được cấp hóa đơn điện tử có mã theo từng lần. Ngoài phạm vi | OCR-văn xuôi | 10, 15 |
| [02] | Lần đầu | Hộp chọn | OCR-văn xuôi | 10 |
| [03] | Bổ sung lần thứ | Số lần khai bổ sung | OCR-văn xuôi | 10 |
| [04] | Người nộp thuế | Tên hộ, lấy từ hồ sơ thuế cửa hàng theo năm | OCR-văn xuôi | 10 |
| [05] | Mã số thuế | OCR đọc kém (dòng `J8`), suy luận theo thứ tự | OCR-bảng, cần đối chiếu PDF gốc | 10 |
| [06], [06.1], [06.2] | Tổ chức/cá nhân khai thay: tên, MST, văn bản ủy quyền (số, ngày) | Để trống nếu hộ tự khai | OCR-văn xuôi | 10 |
| [07], [07.1] | Tên đại lý thuế, MST | Để trống | OCR-văn xuôi | 10 |

### 1.3 Mục A: Kê khai thuế GTGT, TNCN (TT50 tr.10 đến 13)

Cấu trúc hàng. Hộ khai theo từng địa điểm kinh doanh: một khối "Trụ sở kinh doanh" rồi từng khối "Mã địa điểm kinh doanh n / Tên địa điểm kinh doanh n". Trong mỗi khối có 6 hàng nhóm ngành (đây là "6 nhóm"):

| Hàng | Nhóm ngành (theo mẫu) | Mã nhóm trong spec | M11 v1 | Độ tin cậy | Trang |
|---|---|---|---|---|---|
| 1.1 (a) | Phân phối, cung cấp hàng hóa | DISTRIBUTION | **Có** | OCR-bảng, cần đối chiếu PDF gốc | 11, 12 |
| 1.2 (b) | Dịch vụ, xây dựng không bao thầu nguyên vật liệu | SERVICE_NO_MATERIAL | Không | như trên | 11, 12 |
| 1.3 (c) | Cho thuê tài sản trừ bất động sản | LEASING | Không | như trên | 11, 12 |
| 1.4 (d) | Sản xuất, vận tải, dịch vụ gắn với hàng hóa, xây dựng có bao thầu nguyên vật liệu | MANUFACTURING | Không | như trên | 11, 12 |
| 1.5 (đ) | Cung cấp sản phẩm nội dung thông tin số (giải trí, trò chơi điện tử, phim, ảnh, nhạc, quảng cáo số) | DIGITAL_CONTENT | Không | như trên | 11, 12 |
| 1.6 (e) | Hoạt động kinh doanh khác | OTHER | Không | như trên | 11, 12 |

Các nhóm hàng khác trong mục A: nhóm 2 "Hoạt động kinh doanh trên nền tảng TMĐT, nền tảng số không có chức năng đặt hàng và thanh toán" (hàng 2.1 đến 2.6, cùng 6 nhóm ngành); mục II "Hoạt động cấp hóa đơn điện tử có mã theo từng lần phát sinh". Cả hai ngoài phạm vi M11.

Hàng tổng:

| Mã | Tên | Cách tính hoặc nguồn POS | Độ tin cậy | Trang |
|---|---|---|---|---|
| [18] (hàng IV) | Tổng cộng | Cộng các hàng nhóm ngành và địa điểm | OCR-bảng, cần đối chiếu PDF gốc | 12 |
| [19] (hàng V) | Số thuế được miễn | Theo mức Chính phủ quy định (ghi chú tr.15). Spec chưa có quy tắc miễn cho 01/CNKD; để 0 hoặc nhập tay | OCR-bảng, cần đối chiếu PDF gốc | 13, 15 |
| [20] (hàng VI) | Số thuế còn phải nộp | [18] − [19] (suy luận) | OCR-bảng, cần đối chiếu PDF gốc | 13 |

Cột. Dãy mã cột đọc được ở tr.10: `[08] [09] [10] [11] [1?] [13] [14] [15] [16] [17]` (mã [12] bị vỡ). Tiêu đề cột theo thứ tự OCR:

| Khối | Cột (thứ tự trái sang phải theo OCR) | Mã | Độ tin cậy |
|---|---|---|---|
| Nhận diện | STT; Nhóm ngành nghề | không rõ | OCR-bảng, cần đối chiếu PDF gốc |
| Thuế GTGT | Tổng doanh thu; trong đó doanh thu không chịu thuế; trong đó doanh thu chịu thuế suất 0%; Số thuế phải nộp | khoảng [09] đến [12] (suy luận) | như trên |
| Thuế TNCN | Doanh thu chịu thuế; Doanh thu được trừ để xác định doanh thu tính thuế; Doanh thu tính thuế; Số thuế phải nộp | khoảng [13] đến [17] (suy luận) | như trên |

Điều chắc chắn (OCR-văn xuôi, ghi chú tr.15): chỉ tiêu **[14] là cột "Doanh thu được trừ để xác định doanh thu tính thuế"**, tức khoản trừ 1 tỷ. Số cột TNCN (4 hay 5) và mã đúng của từng cột phải mở PDF tr.10 đến 11.

### 1.4 Cách tính các chỉ tiêu liên quan (theo ghi chú TT50 tr.15)

| Chỉ tiêu | Quy tắc theo mẫu | Cách tính / nguồn dữ liệu POS | Độ tin cậy | Trang |
|---|---|---|---|---|
| Doanh thu theo nhóm ngành và địa điểm (cột doanh thu) | Doanh thu của kỳ theo từng nhóm ngành, từng địa điểm | `Rev(g, từ, đến)` mục 3.3 spec. v1: chỉ hàng 1.1, một địa điểm (cửa hàng) | OCR-văn xuôi (quy tắc), OCR-bảng (vị trí cột) | 15 |
| [14] Doanh thu được trừ (khoản trừ 1 tỷ) | Hộ nộp TNCN theo % mà có nhiều ngành, nhiều địa điểm: chọn **một** ngành hoặc **một** địa điểm để áp mức trừ 1 tỷ trước khi tính thuế, theo phương án có lợi nhất. Nơi chọn chưa trừ đủ 1 tỷ thì chọn thêm ngành, địa điểm khác cho đến khi đủ 1 tỷ | v1 một ngành một địa điểm: khoản trừ lũy kế = `min(T, R(q))`; khoản trừ của quý = lũy kế quý này trừ lũy kế quý trước (mục 3.5 spec) | OCR-văn xuôi | 15 |
| Dòng chân trang "Bạn còn được tiếp tục trừ … đồng vào doanh thu tính thuế TNCN của kỳ tiếp theo" | Số còn lại của 1 tỷ chuyển kỳ sau | `T − khoản trừ lũy kế đã dùng`. Spec chưa nêu chỗ hiển thị này | OCR-văn xuôi | 14 |
| Khai theo địa điểm (phương pháp %) | Kê khai doanh thu và số thuế GTGT, TNCN phải nộp theo từng địa điểm | v1: một địa điểm | OCR-văn xuôi | 15 |
| Khai theo địa điểm (phương pháp lợi nhuận) | Kê khai doanh thu từng địa điểm, nộp GTGT từng địa điểm, **tạm nộp TNCN tại trụ sở chính** | v1: một địa điểm. Cột TNCN của hộ lợi nhuận chỉ là tạm nộp (xem Q-F2 mục 8) | OCR-văn xuôi | 15 |

Ma trận dùng cho Excel đối chiếu 01/CNKD (v1, DISTRIBUTION, một địa điểm): giá trị đầu vào là `Rev_cum`, `VAT_quý`, `PIT_quý` hoặc `Prov_quý` từ engine; số cột và mã cột chính xác chỉ chốt sau khi người dùng xác nhận Q-F1.

---

## 2. Mẫu 01/TKN-CNKD (Thông báo doanh thu / tờ khai năm), bản TT89

Nguồn: TT89 tr.365 đến 371 (Phụ lục I). Bản TT50 (TT50 tr.3 đến 9) đã bị thay. Điểm khác chính so với bản TT50: gộp thêm hàng cá nhân hợp tác kinh doanh với tổ chức, hàng môi giới, hộp chọn giảm thuế do thiên tai, đổi "đại lý thuế" thành "tổ chức, cá nhân cung cấp dịch vụ làm thủ tục về thuế", thêm tiểu mã `[13.x]`.

### 2.1 Thông tin chung

| Mã | Tên | Cách điền cho POS | Độ tin cậy | Trang |
|---|---|---|---|---|
| Ô chọn 1 | Hộ có doanh thu năm từ 01 tỷ trở xuống | **Chọn** khi trường hợp A (≤ 1 tỷ) | OCR-văn xuôi | 365 |
| Ô chọn 2 | Hộ mới ra kinh doanh có doanh thu năm từ 01 tỷ trở xuống | Chọn nếu cửa hàng mới mở trong năm | OCR-văn xuôi | 365 |
| Ô chọn 3 | Hộ nộp TNCN theo % đề nghị hoàn thuế | Ngoài phạm vi (xem Q-F7) | OCR-văn xuôi | 365 |
| Ô chọn 4 | Cá nhân hợp tác kinh doanh với tổ chức, đại lý bán đúng giá, môi giới chưa bị khấu trừ | Ngoài phạm vi | OCR-văn xuôi | 365 |
| Ô chọn 5 | Điều chỉnh, bổ sung tờ khai 01/CNKD đã khai theo TT40/2021, TT18/2026 hoặc 02/CNKD-TMĐT | Chỉ khi khai bổ sung | OCR-văn xuôi | 365 |
| Ô chọn 6 | Giảm thuế do thiên tai, dịch bệnh, hỏa hoạn, tai nạn, bệnh hiểm nghèo | Để trống (dòng [16] của 02 cũng nhập tay) | OCR-văn xuôi | 365 |
| [01], [01a] | Kỳ tính thuế: Năm | | OCR-văn xuôi | 365 |
| [01b] | 6 tháng đầu năm | Hộ mới kinh doanh nửa đầu năm (ND68 Điều 9.1, tr.11) | OCR-văn xuôi | 365 |
| [01c] | 6 tháng cuối năm | Như trên | OCR-văn xuôi | 365 |
| [02] | Lần đầu | | OCR-văn xuôi | 365 |
| [03] | Bổ sung lần thứ | | OCR-văn xuôi | 365 |
| [04], [05] | Người nộp thuế, MST | OCR vỡ dòng này, đoán theo thứ tự | OCR-bảng, cần đối chiếu PDF gốc | 365 |
| [06], [06.1], [06.2] | Khai thay theo ủy quyền: tên, MST, văn bản ủy quyền | Để trống nếu hộ tự khai | OCR-văn xuôi | 365 |
| [07], [07.1], [07.2] | Tổ chức/cá nhân cung cấp dịch vụ làm thủ tục về thuế: tên, MST, hợp đồng | Để trống | OCR-văn xuôi | 365 |

### 2.2 Mục A: Xác định nghĩa vụ thuế GTGT, TNCN (tr.366 đến 367)

| Mã hàng | Tên | Cách tính hoặc nguồn POS | Độ tin cậy | Trang |
|---|---|---|---|---|
| I | Hoạt động sản xuất, kinh doanh hàng hóa, cung cấp dịch vụ (trừ cho thuê bất động sản) | Nhóm hàng | OCR-bảng, cần đối chiếu PDF gốc | 366 |
| [08] (hàng 1) | Hoạt động có địa điểm kinh doanh cố định | **Hàng POS điền.** Mỗi nhóm ngành một dòng; v1 một dòng, nhóm ngành `(1)` | OCR-bảng, cần đối chiếu PDF gốc | 366 |
| [09] (hàng 2) | Kinh doanh trên nền tảng TMĐT, nền tảng số khác | Không | như trên | 366 |
| [10] (hàng 3) | Đại lý xổ số, bảo hiểm, bán hàng đa cấp | Không | như trên | 366 |
| [11] (hàng 4) | Môi giới | Không | như trên | 366 |
| [12] (hàng 5) | Cá nhân hợp tác kinh doanh với tổ chức | Không | như trên | 366 |
| [13] (hàng 6) | Tổng cộng, có tiểu mã `[13.1]` đến `[13.14]` (một mã mỗi cột số) | Cộng theo cột các hàng [08] đến [12] | như trên | 366 |
| [14] (hàng 7) | Số thuế TNCN từ hoạt động SXKD (trừ cho thuê BĐS) được giảm do thiên tai… theo quyết định của cơ quan thuế | Nhập tay, mặc định 0 | OCR-bảng, cần đối chiếu PDF gốc | 366, 367 |
| [15] | Số thuế TNCN còn phải nộp, `[15] = [13.13] − [14] ≥ 0` | Với ≤ 1 tỷ: 0 | OCR-bảng, cần đối chiếu PDF gốc | 367 |
| [16] | Số thuế TNCN được miễn từ 50.000 đồng trở xuống, `[16] = [15] khi [15] ≤ 50.000` | | như trên | 367 |
| [17] | Số thuế TNCN còn phải nộp sau miễn, `[17] = [15] − [16]` | | như trên | 367 |
| [18] | Số thuế TNCN nộp thừa, `[18] = [13.13] − [14] < 0` hoặc điều kiện tương tự (OCR vỡ) | | như trên | 367 |
| II, [19] | Hoạt động cho thuê bất động sản, tiểu mã `[19.1]` đến `[19.15]` | Ngoài phạm vi | như trên | 367 |
| [20], [21] | Số thuế TNCN từ cho thuê BĐS được giảm do thiên tai; nộp thừa `[21] = [19.15] − [20]` | Ngoài phạm vi | như trên | 367 |

Cột của mục A: tiêu đề đọc được theo thứ tự: STT; Chỉ tiêu; Mã chỉ tiêu; Nhóm ngành nghề (chỉ áp dụng với mục 1, 2, 5); Thuế GTGT (Tổng doanh thu, trong đó doanh thu không chịu thuế, trong đó doanh thu chịu thuế suất 0%, Số thuế phải nộp); Thuế TNCN (Doanh thu chịu thuế, Doanh thu được trừ, Doanh thu tính thuế, Số thuế phải nộp); Số tiền người nộp thuế trực tiếp nộp vào NSNN (GTGT, TNCN); Số tiền do tổ chức khấu trừ, nộp thay (GTGT, TNCN); Số thuế phải nộp thêm (GTGT, TNCN); Số thuế nộp thừa (GTGT, TNCN). Hàng số thứ tự cột là `(1)` đến `(16)`. Không khớp 1-1 với 14 tiểu mã `[13.1]` đến `[13.14]`. **Cột nào là "Tổng doanh thu" (nơi POS ghi doanh thu năm) và đánh số mấy: OCR-bảng, cần đối chiếu PDF gốc (TT89 tr.366).**

Ghi chú của mẫu (OCR-văn xuôi, tr.371), cách điền chỉ tiêu "Nhóm ngành nghề" ở mục A:

| Giá trị | Nhóm ngành | Mã trong spec |
|---|---|---|
| (1) | Phân phối, cung cấp hàng hóa | DISTRIBUTION |
| (2) | Dịch vụ, xây dựng không bao thầu nguyên vật liệu | SERVICE_NO_MATERIAL |
| (3) | Hoạt động cho thuê tài sản trừ bất động sản | LEASING |
| (4) | Sản xuất, vận tải, dịch vụ gắn với hàng hóa, xây dựng có bao thầu nguyên vật liệu | MANUFACTURING |
| (5) | Cung cấp sản phẩm nội dung thông tin số về giải trí, trò chơi điện tử, phim số, ảnh số, nhạc số, quảng cáo số | DIGITAL_CONTENT |
| (6) | Hoạt động kinh doanh khác | OTHER |

Hộ có nhiều ngành nghề thì kê khai **mỗi ngành nghề một dòng**. Hộ có doanh thu năm từ 01 tỷ trở xuống **chỉ thực hiện thông báo doanh thu, không khai số thuế GTGT, TNCN phải nộp** (tr.371; cùng nội dung ở TT50 tr.9). Hệ quả cho Excel: với trường hợp A chỉ điền doanh thu; các cột thuế để trống hoặc 0.

### 2.3 Mục B, C, D, E (ngoài phạm vi M11, ghi để người làm Excel biết có gì)

| Mục | Mã | Nội dung | Trang |
|---|---|---|---|
| B | [22a], [22b], [23] (`[23.1]`, `[23.2]`), [24], [25] | Thuế TTĐB. [24] miễn khi `[23.2] ≤ 50.000` | 367, 368 |
| C | [26a] đến [37] | Thuế tài nguyên, thuế BVMT, phí BVMT khai thác khoáng sản; miễn khi ≤ 50.000 (OCR một chỗ ghi "5.000", lỗi OCR) | 368, 369 |
| D | [38] đến [48] | Hỗ trợ thông tin nộp thuế: mã địa điểm, nội dung khoản nộp, số tiền, chương, tiểu mục, địa bàn hành chính, cơ quan quản lý thu, cơ quan thuế, hạn nộp. Với ≤ 1 tỷ không có số thuế phải nộp nên để trống | 370 |
| E | [49] đến [63] | Đề nghị xử lý khoản nộp thừa: hoàn trả hoặc bù trừ, hình thức, tài khoản | 370, 371 |

Mọi dòng trong mục này: OCR-bảng, cần đối chiếu PDF gốc.

---

## 3. Mẫu 02/CNKD-TNCN-QTT (quyết toán TNCN), bản TT89, đối chiếu với `m11-spec.md` mục 3.6.2

Nguồn: TT89 tr.372 đến 375. Áp dụng cho hộ nộp TNCN theo thu nhập tính thuế (trường hợp C).

### 3.1 Thông tin chung

| Mã | Tên | Nguồn POS | Độ tin cậy | Trang |
|---|---|---|---|---|
| [01] | Kỳ tính thuế: Năm | Năm của hồ sơ thuế cửa hàng | OCR-văn xuôi | 372 |
| [02], [03] | Lần đầu; Bổ sung lần thứ | | OCR-văn xuôi | 372 |
| Ô chọn | Giảm thuế do thiên tai, dịch bệnh, hỏa hoạn, tai nạn, bệnh hiểm nghèo | Không phải giảm 30% theo ND398 | OCR-văn xuôi | 372 |
| [04], [05], [06.1], [06.2] | Người nộp thuế, MST, địa chỉ (số nhà; xã/phường/đặc khu; có thể còn mã tỉnh) | Hồ sơ thuế cửa hàng | OCR-văn xuôi (tên mã [06] và các mã sau [06.2] vỡ) | 372 |
| [07] (`[07.1]`, `[07.2]`) | Khai thay theo ủy quyền | Để trống | OCR-văn xuôi | 372 |
| [08] (`[08.1]`, `[08.2]`) | Tổ chức/cá nhân cung cấp dịch vụ làm thủ tục về thuế; hợp đồng | Để trống | OCR-văn xuôi | 372 |

### 3.2 Mục A: Kê khai thông tin tính thuế, đối chiếu từng dòng với spec 3.6.2

Cột "Đối chiếu" dùng: **Khớp** / **Lệch** / **Thiếu trong spec**.

| Mã | Tên theo mẫu | Công thức trên mẫu | Công thức trong spec 3.6.2 | Đối chiếu | Độ tin cậy | Trang |
|---|---|---|---|---|---|---|
| [09] | Doanh thu bán hàng hóa và cung cấp dịch vụ | `[09] = [09a] + [09b] + [09c]` | `[09] = Rev_year` | **Khớp về tổng.** Spec không tách a, b, c. POS đưa toàn bộ vào [09a], [09b] = [09c] = 0 | OCR-văn xuôi (tên), OCR-bảng (công thức) | 372 |
| [09a] | Doanh thu SXKD không gồm kinh doanh trên nền tảng TMĐT, nền tảng số | | Toàn bộ `Rev_year` của POS | Thiếu trong spec | OCR-bảng, cần đối chiếu PDF gốc | 372 |
| [09b] | Doanh thu trên nền tảng TMĐT, nền tảng số đã được khấu trừ, nộp thay | | Ngoài phạm vi (0) | Thiếu trong spec | như trên | 372 |
| [09c] | Doanh thu trên nền tảng TMĐT, nền tảng số không có chức năng thanh toán trực tiếp (OCR đọc "[09e]") | | Ngoài phạm vi (0) | Thiếu trong spec | như trên | 372 |
| [10] | Các khoản chi được trừ | `[10] = [10a]+[10b]+[10c]+[10d]+[10đ]+[10e]` (OCR đọc `[10e]+[10đ]+[10đ]+[10e]`, vỡ chữ d và đ; đủ sáu thành phần a, b, c, d, đ, e) | `[10] = [10a]+[10b]+[10c]+[10d]+[10đ]+[10e]` | **Khớp** | OCR-bảng, cần đối chiếu PDF gốc | 373 |
| [10a] | Chi phí nguyên liệu, vật liệu, nhiên liệu, năng lượng, hàng hóa sử dụng vào SXKD | | Giá vốn hàng bán `Σ InvoiceDetail.cost_price × số lượng`, trừ giá vốn hàng trả lại | **Khớp về nhóm.** Tên trên mẫu có thêm "nhiên liệu, năng lượng". Xem Q-F3 về cách tính giá xuất kho theo TT152 | OCR-văn xuôi | 373 |
| [10b] | Chi phí tiền lương, tiền công, phụ cấp, bảo hiểm bắt buộc cho người lao động có đóng bảo hiểm bắt buộc; lương cho lao động dưới 01 tháng | | Chi phí M9 nhóm B | **Khớp** | OCR-văn xuôi | 373 |
| [10c] | Chi phí khấu hao tài sản cố định | | Chi phí M9 nhóm C | **Khớp.** ND68 Điều 6.1.c (tr.5): tài sản đã khấu hao hết thì không trích tiếp. Spec chưa ghi | OCR-văn xuôi | 373 |
| [10d] | Chi phí dịch vụ mua ngoài (điện, nước, điện thoại, internet, vận chuyển, thuê tài sản, sửa chữa, bảo dưỡng) | | Chi phí M9 nhóm D | **Khớp** | OCR-văn xuôi | 373 |
| [10đ] | Chi phí lãi vay vốn SXKD (tổ chức tín dụng theo lãi suất thực tế; đối tượng khác không vượt mức Bộ luật Dân sự) | | Chi phí M9 nhóm Đ | **Khớp.** Giới hạn lãi suất ngoài tổ chức tín dụng chưa có trong spec | OCR-văn xuôi | 373 |
| [10e] | Các khoản chi khác phục vụ trực tiếp hoạt động SXKD | | Chi phí M9 nhóm E | **Khớp** | OCR-văn xuôi | 373 |
| [11] | Thu nhập tính thuế | `[11] = [09] − [10]` | `[11] = [09] − [10]` | **Khớp.** Mẫu và spec đều không nói khi `[10] > [09]` (lỗ). Xem Q-F4 | OCR-bảng, cần đối chiếu PDF gốc | 373 |
| [12] | Thuế suất | (nhập) | 15% khi doanh thu năm ≤ 3 tỷ | **Khớp.** L109 Điều 7.2.b: 15%; 7.2.c: 17% (3 đến 50 tỷ); 7.2.d: 20% (trên 50 tỷ) (L109 tr.7) | OCR-văn xuôi | 373; L109 tr.7 |
| [13] | Số thuế TNCN phát sinh trong kỳ | `[13] = [11] × [12]` | `[13] = [11] × [12]` | **Khớp** | OCR-bảng, cần đối chiếu PDF gốc | 373 |
| [14] | Số thuế TNCN đã khấu trừ | (nhập) | 0 | **Khớp** (hộ bán lẻ không bị khấu trừ) | OCR-văn xuôi | 373 |
| [15] | Số thuế TNCN đã tạm nộp trong năm | (nhập) | `pit_provisional_paid` | **Khớp** | OCR-văn xuôi | 373 |
| [16] | Số thuế TNCN được giảm do thiên tai… theo quyết định giảm thuế của cơ quan thuế | (nhập) | Nhập tay, mặc định 0 | **Khớp** | OCR-văn xuôi | 373 |
| [17] | Tổng số thuế TNCN còn phải nộp | `[17] = [13] − [14] − [15] − [16] ≥ 0` | `max(0, [13] − [13a] − [14] − [15] − [16])` | **Lệch có chủ đích.** Spec trừ thêm `[13a]` (giảm 30%) mà mẫu TT89 **không có dòng giảm 30%**. Khi cờ `PIT_REDUCTION_30` bật, [17] của spec khác kết quả tính theo công thức in trên mẫu. Xem Q-F5 | OCR-bảng, cần đối chiếu PDF gốc | 373 |
| [18] | Số thuế TNCN được miễn từ 50.000 đồng trở xuống | `[18] = [17] khi [17] ≤ 50.000` | `[18] = [17] khi [17] ≤ 50.000` | **Khớp** (biên 50.000 tính cả dấu bằng; cần xác nhận dấu `<=` trên PDF) | OCR-bảng, cần đối chiếu PDF gốc | 373 |
| [19] | Số thuế TNCN còn phải nộp sau miễn | `[19] = [17] − [18]` | `[19] = [17] − [18]` | **Khớp** | OCR-bảng, cần đối chiếu PDF gốc | 373 |
| [20] | Tổng số thuế TNCN nộp thừa | điều kiện `[13] − [14] − [15] − [16] < 0` | `max(0, −([13] − [13a] − [14] − [15] − [16]))` | **Khớp về ý** (nộp thừa khi hiệu số âm). Chưa rõ mẫu in số dương hay số âm; cùng vấn đề [13a] như [17] | OCR-bảng, cần đối chiếu PDF gốc | 373 |
| [21] | Tổng số thuế đề nghị hoàn trả cho người nộp thuế | `[21] = [22] + [23]` | Không có | **Thiếu trong spec** | OCR-bảng, cần đối chiếu PDF gốc | 373 |
| [22] | Số thuế đề nghị hoàn trả cho người nộp thuế | (nhập) | Không có | Thiếu trong spec | như trên | 373 |
| [23] | Số thuế đề nghị bù trừ cho khoản phải nộp NSNN khác | (nhập) | Không có | Thiếu trong spec | như trên | 373 |
| [24] | Tổng số thuế bù trừ cho các phát sinh của kỳ sau | `[24] = [20] − [21]` | Không có | Thiếu trong spec | như trên | 373 |

Thứ tự trên mẫu: c (khấu hao), d (dịch vụ mua ngoài), đ (lãi vay), e (chi khác). OCR đọc cả d và đ thành `d`, `đ` hay `3`, nên người dùng xem PDF tr.373 để chắc mã `[10d]` và `[10đ]` gắn đúng dòng. Spec gán d = dịch vụ mua ngoài, đ = lãi vay, khớp với thứ tự này.

### 3.3 Các mục khác của mẫu 02 (spec chưa nhắc)

| Mục / mã | Nội dung | Nguồn POS đề xuất (chỉ tham chiếu dữ liệu đã có trong spec) | Độ tin cậy | Trang |
|---|---|---|---|---|
| B. Vật liệu, dụng cụ, sản phẩm, hàng hóa; hàng "Hàng tồn kho" | Bảng Số dư đầu kỳ, Nhập trong kỳ, Xuất trong kỳ, Tồn cuối kỳ; các mã `[25]` đến `[30]` cho hàng, `[31]` đến `[34]` cho tổng cộng | Biến động kho (`post_stock_movement`); số dư đầu kỳ của năm đầu từ `tax_opening_inventory` | OCR-bảng, cần đối chiếu PDF gốc (không rõ mỗi nhóm cột có số lượng và giá trị hay chỉ giá trị) | 374 |
| C. Hỗ trợ thông tin nộp thuế | `[35]` đến `[44]` | Để trống (không nộp trực tuyến) | OCR-bảng, cần đối chiếu PDF gốc | 374 |
| D. Đề nghị xử lý khoản nộp thừa | `[45]` đến `[58]`; `[45.2]` số tài khoản, `[45.3]` ngân hàng | Nhập tay khi có nộp thừa | OCR-bảng, cần đối chiếu PDF gốc | 374 |

Kết luận phần 3: công thức [09], [10], [11], [12], [13], [14], [15], [16], [18], [19] khớp spec; [17] và [20] lệch ở dòng `[13a]`; có ba khối mẫu mà spec chưa phủ (tách [09a-c], [21]-[24], mục B tồn kho).

---

## 4. Sổ kế toán theo TT152 (TT 152/2025/TT-BTC)

Hiệu lực 01/01/2026 (Điều 8.1, tr.14). Lưu trữ điện tử hoặc giấy đều được; thời hạn tối thiểu 05 năm (Điều 3.1, 3.2, tr.2). Sổ mở thêm hoặc sửa mẫu vẫn phải ghi rõ tên sổ, ngày tháng năm lập sổ, họ tên và chữ ký (đóng dấu nếu có) của người đại diện (Điều 3.3, tr.2). Cuối mỗi sổ có dòng "Ngày… tháng… năm… NGƯỜI ĐẠI DIỆN HỘ KINH DOANH (ký, ghi rõ họ tên, đóng dấu nếu có)". Tiêu đề chung các sổ: tên hộ, địa chỉ, mã số thuế (có sổ chỉ ghi "Địa chỉ"), địa điểm kinh doanh, kỳ kê khai, đơn vị tính.

Độ tin cậy mặc định cho tên cột và thứ tự cột: **OCR-bảng, cần đối chiếu PDF gốc** (bảng nhỏ, cột A, B, C, 1 đọc được khá rõ). Phần "Phương pháp ghi sổ" là OCR-văn xuôi.

### 4.1 S1a-HKD: Sổ doanh thu bán hàng hóa, dịch vụ (hộ ≤ 1 tỷ). Điều 4, tr.2 đến 3

| Cột | Tên | Nguồn POS | Quy tắc ghi sổ | Trang |
|---|---|---|---|---|
| A | Ngày tháng | Ngày hóa đơn hoàn tất `Invoice.completed_at` (giờ VN) | Ghi ngày tháng ghi sổ | 3 |
| B | Diễn giải | Nội dung bán hàng (theo từng hóa đơn hoặc tổng theo ngày) | Có thể ghi theo từng nghiệp vụ hoặc theo định kỳ | 3 |
| 1 | Số tiền | Doanh thu theo mục 3.3 spec | Ghi số tiền bán hàng hóa, dịch vụ | 3 |
| Dòng cuối | Tổng cộng | Cộng cột 1 | | 3 |

Mục đích sổ: làm căn cứ xác định hộ có thuộc đối tượng chịu GTGT, nộp TNCN hay không (OCR-văn xuôi, tr.3).

### 4.2 S2a-HKD: Sổ doanh thu (hộ nộp GTGT và TNCN theo %). Điều 5.2.1, tr.4 đến 5

| Cột | Tên | Nguồn POS | Quy tắc ghi sổ | Trang |
|---|---|---|---|---|
| A | Chứng từ: Số hiệu | Số hóa đơn (`Invoice`); với hóa đơn điện tử, số hóa đơn từ `invoice_einvoice` | Ghi số hiệu chứng từ | 4, 5 |
| B | Chứng từ: Ngày tháng | Ngày hóa đơn | Ghi ngày tháng chứng từ | 4, 5 |
| C | Diễn giải | Nội dung doanh thu theo từng ngành nghề cùng tỷ lệ % GTGT hoặc cùng thuế suất TNCN | | 5 |
| 1 | Số tiền | `Rev(g, từ, đến)` theo ngành | | 5 |
| Khối "1. Ngành nghề …", "2. Ngành nghề …", "3. Ngành nghề …" | mỗi khối có "Tổng cộng (n)", dòng "Thuế GTGT", dòng "Thuế TNCN" | v1: một khối (DISTRIBUTION) | Từ doanh thu tính ra thuế GTGT, TNCN theo từng ngành | 4, 5 |
| Cuối sổ | "Tổng số thuế GTGT phải nộp", "Tổng số thuế TNCN phải nộp" | `VAT_quý`, `PIT_quý` hoặc lũy kế | Dòng cuối ghi tổng thuế | 5 |

Nếu cơ quan thuế cung cấp số thuế phải nộp thì dùng sổ này để đối chiếu (OCR-văn xuôi, tr.5).

### 4.3 S2b-HKD, S2c-HKD, S2d-HKD, S2e-HKD (hộ nộp GTGT theo % và TNCN theo thu nhập). Điều 6, tr.5 đến 12

Danh mục bốn sổ ở tr.6. Chứng từ kế toán: hóa đơn, bảng kê mua hàng (khi người bán không có hóa đơn), chứng từ khác (tr.6).

**S2b-HKD, Sổ doanh thu bán hàng hóa, dịch vụ (tr.6 đến 7)**

| Cột | Tên | Nguồn POS | Quy tắc | Trang |
|---|---|---|---|---|
| A, B | Chứng từ: số hiệu, ngày tháng | Như S2a | | 6, 7 |
| C | Diễn giải | Theo ngành nghề cùng tỷ lệ % GTGT | | 7 |
| 1 | Số tiền | `Rev(g, từ, đến)` theo ngành | | 7 |
| Khối ngành nghề | Tối đa 5 khối, mỗi khối "Tổng cộng (n)" và một dòng "Thuế GTGT" (không có dòng TNCN) | v1: một khối | | 6, 7 |
| Cuối sổ | "Tổng số thuế GTGT phải nộp" | `VAT_quý` | | 7 |

**S2c-HKD, Sổ chi tiết doanh thu, chi phí (tr.7 đến 9)**

| Cột | Tên | Nguồn POS | Trang |
|---|---|---|---|
| A | Chứng từ: Số hiệu | `Expense.document_ref` (chi phí), số hóa đơn (doanh thu) | 8 |
| B | Chứng từ: Ngày, tháng | Ngày chứng từ | 8 |
| C | Diễn giải | Nội dung nghiệp vụ | 8 |
| 1 | Số tiền | Số tiền tương ứng nội dung ở cột C | 8 |
| Dòng 1 | Doanh thu bán hàng hóa, dịch vụ | `Rev_year` hoặc theo kỳ | 8 |
| Dòng 2 | Chi phí hợp lý, gồm sáu dòng con a), b), c), d), đ), e) | a) = `[10a]`, b) = `[10b]`, c) = `[10c]`, d) = `[10d]`, đ) = `[10đ]`, e) = `[10e]` của mẫu 02 (cùng nhóm A đến E theo `Expense.pit_expense_group`) | 8 |
| Dòng 3 | Chênh lệch `(3) = (1) − (2)` | Tương ứng `[11]` | 8 |
| Dòng 4 | Tổng số thuế TNCN phải nộp `(4) = (3) × thuế suất` | Tương ứng `[13]` | 8 |

Quy tắc ghi sổ (OCR-văn xuôi, tr.8 đến 9): dòng 1 ghi tổng doanh thu hoặc theo từng nghiệp vụ; dòng 2 ghi tổng chi phí hợp lý thực tế hoặc theo từng nghiệp vụ; xác định doanh thu, chi phí theo pháp luật thuế. Tên sáu nhóm chi phí trên S2c trùng với các dòng 2.1 đến 2.6 của mẫu 02 (mục 3).

**S2d-HKD, Sổ chi tiết vật liệu, dụng cụ, sản phẩm, hàng hóa (tr.9 đến 10)**

Mỗi sổ cho một mặt hàng ("Tên vật liệu, dụng cụ, sản phẩm, hàng hóa", kỳ kê khai). Cột:

| Cột | Tên | Nguồn POS | Quy tắc ghi sổ | Trang |
|---|---|---|---|---|
| A, B | Chứng từ: số hiệu, ngày tháng | Chứng từ nhập (phiếu nhập M4), chứng từ xuất (hóa đơn bán) | | 9, 10 |
| C | Diễn giải | | | 9, 10 |
| D | Đơn vị tính | Đơn vị của sản phẩm | | 10 |
| 1 | Đơn giá | Đơn giá nhập theo chứng từ mua. **Đơn giá xuất kho = (giá trị tồn đầu kỳ + giá trị nhập trong kỳ) / (số lượng tồn đầu kỳ + số lượng nhập trong kỳ)**, tính riêng cho từng mặt hàng | | 10 |
| 2, 3 | Nhập: số lượng, thành tiền (`cột 3 = cột 1 × cột 2`) | `post_stock_movement` loại nhập | | 10 |
| 4, 5 | Xuất: số lượng, thành tiền (`cột 5 = cột 1 × cột 4`) | `post_stock_movement` loại xuất | | 10 |
| 6, 7 | Tồn: số lượng, thành tiền (`cột 7 = cột 1 × cột 6`) | Số dư kho | | 10 |
| 8 | Ghi chú | | | 9 |
| Dòng "Số dư đầu kỳ", "Cộng phát sinh trong kỳ", "Số dư cuối kỳ" | | Năm đầu: `tax_opening_inventory` | | 9, 10 |

Cách tính đơn giá xuất kho nêu trên là bình quân theo **kỳ** (đầu kỳ cộng nhập trong kỳ). Hệ thống POS dùng giá vốn bình quân gia quyền tại **lúc bán** (spec 3.6.2 [10a]). Hai cách có thể cho số khác nhau trong cùng kỳ. Xem Q-F3.

**S2e-HKD, Sổ chi tiết tiền (tr.11 đến 12)**

| Cột | Tên | Nguồn POS | Quy tắc ghi sổ | Trang |
|---|---|---|---|---|
| A, B | Chứng từ: số hiệu, ngày tháng | Mã giao dịch (`post_transaction`) | | 11, 12 |
| C | Diễn giải | | | 12 |
| 1 | Thu / Gửi vào | Giao dịch thu tiền mặt, tiền vào tài khoản ngân hàng | | 11, 12 |
| 2 | Chi / Rút ra | Giao dịch chi tiền mặt, tiền ra | | 11, 12 |
| Khối "Tiền mặt" | Tiền mặt đầu kỳ; tổng tiền thu vào trong kỳ; tổng tiền chi ra trong kỳ; tiền mặt tồn cuối kỳ | Số dư quỹ tiền mặt | | 11 |
| Khối "Tiền gửi không kỳ hạn" (mỗi ngân hàng một khối) | Tiền gửi đầu kỳ; tổng gửi vào; tổng rút ra; tiền gửi cuối kỳ | Số dư tài khoản loại bank, ewallet | | 11 |

Có thể mở sổ chi tiết theo từng loại tiền, từng ngân hàng (tr.11 đến 12).

### 4.4 S3a-HKD: Sổ theo dõi nghĩa vụ thuế khác (Điều 7, tr.12 đến 13)

Chỉ dùng khi hộ có hoạt động chịu thuế xuất khẩu, nhập khẩu, TTĐB, tài nguyên, BVMT, sử dụng đất. Bảng 12 cột (A, B và 1 đến 10), công thức ghi ở tr.13 (cột 5 = cột 1 × cột 3 × cột 4; cột 6 = cột 1 × cột 2; cột 7 = cột 5 + cột 6; cột 8 = cột 1 × cột 2; cột 9 và 10 = cột 1 × cột 3 × cột 4). **Ngoài phạm vi v1** (spec 1.2). Độ tin cậy: OCR-bảng, cần đối chiếu PDF gốc.

---

## 5. Bảng kê 01/BK-STK và 01/BK-HTK (TT18)

### 5.1 01/BK-STK: Thông báo số tài khoản, số hiệu ví điện tử (TT18 tr.31)

Căn cứ: TT18 Điều 4.1 (tr.3, điểm d theo thứ tự chữ cái; xem Q-F8) và ND68 Điều 13.4 (tr.14: thông báo tất cả tài khoản, ví liên quan SXKD). Hạn: hộ đang hoạt động ở nhóm điểm b khoản 4 Điều 17 ND68: chậm nhất 20/4/2026; nhóm điểm a: kèm tờ khai đầu tiên năm 2026; hộ mới: kèm thông báo doanh thu hoặc tờ khai đầu tiên của năm; khi đổi thông tin thì thông báo lại (TT18 tr.3). TT50 Điều 4.2 (tr.2): hộ ≤ 1 tỷ chưa nộp khai quý I/2026 hoặc chưa gửi thì gửi chậm nhất 31/7/2026. Độ tin cậy phần hạn: OCR-văn xuôi.

| Mã | Tên | Nguồn POS | Độ tin cậy | Trang |
|---|---|---|---|---|
| [01] | Người nộp thuế | Hồ sơ thuế cửa hàng | OCR-văn xuôi | 31 |
| [02] | Mã số thuế | Hồ sơ thuế cửa hàng | OCR-văn xuôi | 31 |
| STT (có thể là [03]) | Số thứ tự | | OCR-bảng, cần đối chiếu PDF gốc (suy luận) | 31 |
| Tên địa điểm kinh doanh | | Cửa hàng | OCR-bảng, cần đối chiếu PDF gốc | 31 |
| Mã địa điểm kinh doanh | | Hồ sơ thuế cửa hàng | như trên | 31 |
| Số tài khoản ngân hàng / số hiệu ví điện tử | | Bảng tài khoản (loại bank, ewallet) | như trên | 31 |
| Tên chủ tài khoản | | Chủ hộ | như trên | 31 |
| Mở tại tổ chức cung ứng dịch vụ thanh toán / tổ chức cung ứng dịch vụ trung gian thanh toán | | Tên ngân hàng hoặc ví | như trên | 31 |
| Trạng thái tài khoản (đóng / khai lần đầu / thay đổi thông tin) | | Trạng thái tài khoản | như trên | 31 |

Dãy mã đọc được: `[03] [04] [05] [06] [07] [08] [09]` (7 mã cho 7 cột kể cả STT); gán mã cho từng cột ở bảng trên là suy luận theo thứ tự.

### 5.2 01/BK-HTK: Bảng kê hàng tồn kho, máy móc, thiết bị (TT18 tr.44)

Căn cứ: TT18 Điều 8.3 (tr.5); ND68 Điều 18.4 (tr.18 đến 19): áp dụng cho hộ có doanh thu năm 2025 từ 3 tỷ trở lên hoặc từ năm 2026 chọn nộp TNCN theo thu nhập tính thuế; ghi nhận giá trị tồn kho, máy móc, thiết bị tại **31/12/2025** để làm căn cứ chi phí được trừ năm 2026; lưu tại hộ, gửi một bản điện tử cùng hồ sơ khai quý I/2026 (khai quý) hoặc chậm nhất 20/4/2026 (khai tháng); cơ quan thuế tiếp nhận không có giá trị xác nhận nguồn gốc hàng. Đây là yêu cầu chuyển tiếp một lần. Spec ánh xạ sang `tax_opening_inventory` (mục 7): khớp.

| Mã | Tên | Nguồn POS | Độ tin cậy | Trang |
|---|---|---|---|---|
| [01] | Tên người nộp thuế | Hồ sơ thuế cửa hàng | OCR-văn xuôi | 44 |
| [02] | Mã số thuế | Hồ sơ thuế cửa hàng | OCR-văn xuôi | 44 |
| [03] (STT, suy luận) | STT | | OCR-bảng, cần đối chiếu PDF gốc | 44 |
| [04] | Hàng tồn kho, máy móc, thiết bị (tên hàng hóa/nhóm hàng hóa; sản phẩm/nhóm sản phẩm) | `tax_opening_inventory` | như trên | 44 |
| [05] | Đơn vị tính | | như trên | 44 |
| [06] | Tồn kho tại 31/12/2025: Số lượng | | như trên | 44 |
| [07] | Tồn kho tại 31/12/2025: Giá trị | | như trên | 44 |
| I. Hàng hóa, sản phẩm tồn kho: tổng cộng [08] (số lượng), [09] (giá trị) | | | như trên | 44 |
| II. Máy móc, thiết bị: tổng cộng [10] (số lượng), [11] (giá trị) | | Máy móc chưa có nguồn trong spec | như trên | 44 |
| Tổng cộng chung [12], [13] | | | như trên | 44 |

---

## 6. Quyết định đính chính TT89 (file `dinh-chinh-tt-89-2026-btc.signed`, 2 trang)

### 6.1 Nội dung

| Mục | Nội dung | Độ tin cậy | Trang |
|---|---|---|---|
| Văn bản | Quyết định số `2551/QĐ-BTC` (số đọc từ OCR, ngày ký **không đọc được**: dòng ngày bị vỡ "A45 tháng 3 năm 202€"). Ký thay Bộ trưởng. Hiệu lực từ ngày ký (Điều 3) | OCR-văn xuôi (số hiệu và ngày cần xem PDF) | 1, 2 |
| Phạm vi | Chỉ một điểm: **Điều 99, khoản 5 của TT89**. Gọi là "lỗi kỹ thuật". Điều 2: nội dung đính chính là một phần không tách rời của TT89 | OCR-văn xuôi | 1, 2 |

So sánh cũ và mới trong khoản 5 Điều 99 (các mẫu được thay bằng mẫu của TT89 Phụ lục I):

| Vị trí | Bản cũ (theo trích dẫn của Quyết định) | Bản mới | Độ tin cậy |
|---|---|---|---|
| Mẫu thay thế cho 02/CNKD-TNCN-QTT | `02/CNKD-TNCN-GTT` | `02/CNKD-TNCN-QTT` | OCR-văn xuôi. Lưu ý: bản TT89 đang có (tr.199) đã ghi "QTT"; trích dẫn "GTT" của Quyết định có thể do OCR đọc nhầm Q thành G, cần xem PDF |
| Mẫu thay thế cho 01/XSBHĐC | `01/XSBHĐC` | `01/XSBHĐCMG-CNKD` | OCR-văn xuôi |
| Mẫu thay thế cho 01/BK-XSBHĐC | `01/BK-XSBHĐC` | `01/BK-XSBHĐCMG` | OCR-văn xuôi |
| Các mẫu còn lại | 01/TKN-CNKD, 01/TCKT, 01/BK-KTHTKD | giữ nguyên | OCR-văn xuôi |

Câu đính chính vẫn nêu rõ: TT89 thay `01/TKN-CNKD` kèm TT50, và `02/CNKD-TNCN-QTT`, `01/XSBHĐC`, `01/BK-XSBHĐC`, `01/TCKT`, `01/BK-KTHTKD` kèm TT18. Bản TT89 trong bộ OCR (tr.199) vẫn là **bản chưa đính chính** ở hai mẫu XSBHĐC (còn ghi tên cũ), trong khi Phụ lục I của chính TT89 (tr.210) đã dùng tên `01/XSBHĐCMG-CNKD`, `01/BK-XSBHĐCMG`. Vì vậy dùng tên của Phụ lục I.

### 6.2 Điểm của `m11-spec.md` bị ảnh hưởng

Quyết định chỉ đổi tên mẫu trong một khoản. Liệt kê từng điểm spec có liên quan:

| Điểm spec | Có ảnh hưởng không | Ghi chú |
|---|---|---|
| 0.1, dòng TT89: "đã đọc Điều 19, 22, 68, 99, 100" | Không | Điều 99.5 đã đọc; thêm tham chiếu Quyết định đính chính nếu muốn |
| 3.6.2 và các chỗ viết `02/CNKD-TNCN-QTT` | Không (tên đúng, trùng tên sau đính chính) | Không chỗ nào trong spec dùng "GTT" |
| 3.6.2 (nguồn "mẫu 02 TT89 Phụ lục I, đã xem trực tiếp trên ảnh trang") | Không | Công thức dòng [09] đến [20] không nằm trong khoản 5 Điều 99 |
| Mục 7 (bảng mẫu sổ và bảng kê; "Mẫu 01/CNKD ở TT 50") | Không, **nhưng nay có bằng chứng**: Điều 99.5 không thay 01/CNKD nên mẫu 01/CNKD của TT50 còn hiệu lực | Xem mục 1.1 |
| 1.2 (ngoài phạm vi: đại lý xổ số, bảo hiểm, đa cấp, môi giới) | Không | Hai mẫu bị đổi tên (XSBHĐC) thuộc nhóm này, đều ngoài phạm vi |
| Các ngày hiệu lực dựa vào TT89 (01/7/2026) | Không xác định | Quyết định có hiệu lực từ ngày ký; ngày ký không đọc được (Q-F9) |

Kết luận: **bản đính chính không làm thay đổi công thức, hạn nộp, hay danh sách chỉ tiêu mà spec đang dựa vào.**

---

## 7. Phụ lục I và II của ND174 (giảm VAT 20%)

Chỉ ghi cấu trúc. **Không trích danh sách mã HS** (OCR bảng rất kém; 13 trang chất lượng thấp: tr.4, 9, 16, 17, 20, 24, 27, 31, 32, 37, 39, 47, 51 theo `INDEX.txt`).

| Phần | Nội dung | Cấu trúc | Độ tin cậy | Trang OCR |
|---|---|---|---|---|
| Điều 1.1 | Giảm đối với nhóm hàng đang áp mức thuế suất 10%, trừ: (a) viễn thông, tài chính, ngân hàng, chứng khoán, bảo hiểm, kinh doanh bất động sản, sản phẩm kim loại, sản phẩm khai khoáng (trừ than), chi tiết tại Phụ lục I; (b) hàng hóa, dịch vụ chịu thuế TTĐB (trừ xăng), chi tiết tại Phụ lục II | | OCR-văn xuôi | 1 |
| Điều 1.1.c | Hàng thuộc phụ lục mà không chịu thuế hoặc chịu 5% thì theo luật GTGT, không được giảm | | OCR-văn xuôi | 1 |
| Điều 1.2.b, 1.3.b | Hộ tính theo % doanh thu: giảm 20% mức tỷ lệ % khi xuất hóa đơn; cột "Thành tiền" ghi đủ trước giảm, dòng "Cộng tiền hàng" ghi theo số đã giảm, có ghi chú tham chiếu Nghị quyết 204/2025/QH15 | | OCR-văn xuôi | 2 |
| Điều 2.1 | Hiệu lực 01/7/2025 đến hết 31/12/2026 | | OCR-văn xuôi | 2 |
| **Phụ lục I** (hàng hóa, dịch vụ không được giảm VAT) | Bảng theo mã hệ thống ngành sản phẩm Việt Nam. Cột: Mã số (Cấp 1 đến Cấp 7), Tên sản phẩm, Nội dung, Mã số HS (cột 10, chỉ để tra cứu và áp dụng ở khâu nhập khẩu). Các phần chính theo OCR: sản phẩm khai khoáng (bắt đầu tr.4), sản phẩm kim loại (khoảng tr.11 đến 21), dịch vụ viễn thông (từ khoảng tr.24), dịch vụ tài chính, ngân hàng, bảo hiểm, chứng khoán (từ khoảng tr.27), dịch vụ kinh doanh bất động sản (khoảng tr.45 đến 52). Dòng có ký hiệu (*) phải khai báo mã HS theo hàng thực nhập | OCR-bảng, cần đối chiếu PDF gốc (đặc biệt phạm vi trang của từng nhóm) | 4 đến 52 |
| Ghi chú cuối Phụ lục I | Phụ lục I là một phần của Hệ thống ngành sản phẩm Việt Nam (Quyết định 43/2018/QĐ-TTg); mã HS chỉ để tra cứu | | OCR-văn xuôi | 52 |
| **Phụ lục II** | Danh mục hàng hóa, dịch vụ chịu thuế TTĐB không được giảm VAT. **Dạng danh sách chữ, không theo mã HS**, chia hai giai đoạn: (I) theo quy định từ 01/7/2025 đến hết 31/12/2025, (II) theo quy định từ 01/01/2026 (Luật TTĐB 66/2025/QH15, theo OCR). Hàng hóa giai đoạn I: thuốc lá, rượu, bia, xe ô tô dưới 24 chỗ, xe mô tô trên 125 cm³, tàu bay, du thuyền, điều hòa công suất đến 90.000 BTU, bài lá, vàng mã, hàng mã. Giai đoạn II (đọc được trên tr.54) thêm **nước giải khát theo TCVN có hàm lượng đường trên 5g/100ml** (điểm k) và điều hòa trên 24.000 BTU đến 90.000 BTU. Dịch vụ cả hai giai đoạn: vũ trường, mát-xa, karaoke, casino, trò chơi điện tử có thưởng, đặt cược, gôn, xổ số. **Hệ quả cho POS 2026: nước giải khát có đường trên 5g/100ml thuộc Phụ lục II nên không được giảm VAT 20%** (tr.54, OCR-văn xuôi, nên xem PDF để chắc) | OCR-văn xuôi (danh sách chữ), cần xem PDF để chắc danh sách giai đoạn II | 53 đến 54 |
| Mẫu số 01 | "Giảm thuế GTGT theo Nghị quyết 204/2025/QH15" kèm tờ khai GTGT: phần I mua vào chịu 8% (khấu trừ), phần II bán ra (cột `(5) = (4) × 80%`), phần III chênh lệch. Dùng cho hộ khấu trừ; hộ % không dùng cột này | OCR-bảng, cần đối chiếu PDF gốc | 55 đến 56 |

Lưu ý mâu thuẫn trong chính văn bản: Điều 1.6 (tr.2) nói kê khai theo "Mẫu số 01 tại Phụ lục II", nhưng Phụ lục II ở tr.53 là danh mục TTĐB; Mẫu số 01 nằm ở tr.55 đến 56, tiêu đề phụ lục chứa nó không đọc được. Có thể là phụ lục thứ ba hoặc lỗi OCR (Q-F10).

Việc cần người đọc PDF gốc nếu dự án muốn tự động hóa `vat_reduction_eligible`: xem mục 9.

---

## 8. Kiểm nhanh các điểm quan trọng của spec bằng văn bản OCR

Cột "Kết quả": **Khớp**, **Lệch**, **Không tìm thấy**. Trích tối đa một câu ngắn, đã sửa dấu cho dễ đọc.

| # | Điểm spec | Nguồn kiểm | Kết quả | Trang OCR | Trích ngắn |
|---|---|---|---|---|---|
| 1 | R1: mốc 1 tỷ, không chịu VAT, không nộp TNCN | ND141 Điều 1.1; ND68 Điều 3.1, 4.1 | **Khớp** | ND141 tr.1; ND68 tr.2 | ND141: sửa "500 triệu đồng" thành "01 tỷ đồng" tại Điều 3, Điều 4, khoản 1 Điều 8, Điều 9, Điều 10… (nguyên văn ND68 còn ghi 500 triệu) |
| 2 | R1: nguồn L109 Điều 7 và ngưỡng ở luật | L109 Điều 7.1 | **Khớp có lưu ý** | L109 tr.6 | L109 Điều 7.1 trong bản OCR vẫn ghi "500 triệu đồng trở xuống không phải nộp thuế"; ngưỡng 1 tỷ chỉ thấy ở ND141. Không tìm thấy trong bộ OCR văn bản cấp luật nâng ngưỡng (xem Q-F6) |
| 3 | R3: mốc 3 tỷ, % mặc định, lợi nhuận tự chọn | ND68 Điều 4.5.a, b | **Khớp** | ND68 tr.3 | "áp dụng đối với cá nhân kinh doanh có doanh thu năm trên 500 triệu đồng đến 03 tỷ đồng" (ngưỡng thấp sửa thành 1 tỷ bởi ND141); trên 03 tỷ bắt buộc thu nhập tính thuế |
| 4 | R4: ổn định phương pháp 2 năm; đang theo % mà thực tế vượt 3 tỷ thì năm sau chuyển | ND68 Điều 4.5.đ | **Khớp** | ND68 tr.3 | "thực hiện ổn định phương pháp tính thuế trong 02 năm liên tục kể từ năm đầu tiên áp dụng" |
| 5 | Thuế suất VAT theo ngành (DISTRIBUTION 1%, 5%, 3%, 2%) | L48 Điều 12.2.b | **Khớp** | L48 tr.12 | b1 phân phối, cung cấp hàng hóa: 1%; b2 dịch vụ, xây dựng không bao thầu: 5%; b3 sản xuất, vận tải…: 3%; b4 kinh doanh khác: 2%. Bản OCR **không có** dòng cho thuê tài sản và nội dung số, khớp với "chưa xác minh" của spec |
| 6 | R6: doanh thu tính VAT là tổng tiền ghi trên hóa đơn, gồm phụ thu, phí thu thêm | L48 Điều 12.2.c | **Khớp** | L48 tr.12 | "tổng số tiền bán hàng hóa, dịch vụ ghi trên hóa đơn bán hàng, bao gồm các khoản phụ thu và phí thu thêm" |
| 7 | R7: hộ không dùng khấu trừ | L48 Điều 11.2 | **Khớp** | L48 tr.11 | Khấu trừ áp dụng cho doanh thu từ 01 tỷ trở lên "trừ hộ, cá nhân sản xuất, kinh doanh" |
| 8 | Thuế suất TNCN % theo ngành (0,5%; 2%; 5%; 1,5%; 5%; 1%) | L109 Điều 7.3 | **Khớp** | L109 tr.7 | b phân phối 0,5%; c dịch vụ 2% (cho thuê tài sản, đại lý bảo hiểm, xổ số, đa cấp 5%); d sản xuất, vận tải 1,5%; đ nội dung số 5%; e khác 1% |
| 9 | Thuế suất 15% đến 3 tỷ; 17% (đến 50 tỷ), 20% | L109 Điều 7.2.b, c, d | **Khớp** | L109 tr.7 | "doanh thu năm trên mức quy định … đến 03 tỷ đồng: thuế suất 15%" |
| 10 | R8: khoản trừ 1 tỷ một lần, chọn phương án có lợi nhất | ND68 Điều 4.3; TT50 chú thích [14] | **Khớp** | ND68 tr.2; TT50 tr.15 | ND68: "tổng mức trừ không vượt quá 500 triệu đồng trong một năm" (sửa thành 1 tỷ bởi ND141); TT50: trừ "cho đến khi đủ 01 tỷ đồng" |
| 11 | R9: hạn nộp tờ khai quý; hộ ≤ 1 tỷ thông báo 31/01; quyết toán TNCN 31/3 | ND68 Điều 8.1.a, 8.3.a, 8.3.c | **Khớp** | ND68 tr.6 (8.1.a), tr.7 (8.3) | 8.3.a: "chậm nhất là ngày cuối cùng của tháng đầu tiên của quý tiếp theo"; 8.3.c: "ngày 31 tháng 3 của năm dương lịch tiếp theo"; 8.1.a: "ngày 31 tháng 01". Tờ khai tháng (ngày 20) ngoài phạm vi |
| 12 | Hạn nộp thuế = hạn nộp hồ sơ | ND68 Điều 8.3.e | **Khớp** (spec chưa nêu) | ND68 tr.8 | "thời hạn nộp thuế chậm nhất là ngày cuối cùng của thời hạn nộp hồ sơ khai thuế" |
| 13 | Tạm nộp TNCN (3.6.1) | ND68 Điều 10.2.b | **Khớp** (câu chữ quy định) | ND68 tr.11 đến 12 | "Số thuế TNCN tạm nộp bằng thuế suất nhân (x) doanh thu tính thuế của tháng, quý" ; tạm nộp ít hơn quyết toán thì nộp bổ sung không tính tiền chậm nộp; nhiều hơn thì xử lý theo Điều 12 |
| 14 | Kỳ khai hàng trả lại (3.3) | TT91 Điều 10.6, điểm đọc trên trang | **Khớp về nội dung; lệch về số điểm** | TT91 tr.22 | "Hóa đơn điều chỉnh … người bán kê khai vào kỳ phát sinh hóa đơn điều chỉnh, người mua kê khai vào kỳ nhận được hóa đơn điều chỉnh". Trong khoản 6 các điểm đọc được là a, b, c, d rồi sang khoản 7, nên đây là **điểm d**, không phải điểm đ như spec; xem Q-F8 |
| 15 | R14: giá trị điều chỉnh giảm ghi số âm | TT91 Điều 10.6 | **Lệch số điểm** | TT91 tr.22 | "điều chỉnh giảm (ghi số âm)" nằm ở **điểm c khoản 6**; spec trích là "10.6.e" |
| 16 | R14: hàng trả lại thì người bán lập hóa đơn điều chỉnh, trừ khi thỏa thuận người mua lập | TT91 Điều 10.5.c.1 | **Khớp** | TT91 tr.20 | "người bán lập hóa đơn điều chỉnh, trừ trường hợp các bên có thỏa thuận về việc người mua lập hóa đơn" (cả trường hợp đổi hàng làm thay đổi giá trị) |
| 17 | R12 và mục 6: hóa đơn điện tử bắt buộc khi doanh thu năm trên 1 tỷ | ND141 Điều 1.2 (viết lại khoản 5 Điều 8 ND68) | **Khớp** | ND141 tr.2 | "doanh thu năm trên 01 tỷ đồng thì phải áp dụng hóa đơn điện tử có mã … hoặc từ máy tính tiền có kết nối". Bản ND68 gốc ghi "từ 01 tỷ đồng trở lên" (ND68 tr.9), ND141 đổi thành "trên" |
| 18 | Hạn 30 ngày đăng ký hóa đơn (mục 6) | ND141 Điều 1.2 (điểm c khoản 5 viết lại) | **Khớp** | ND141 tr.2 | "đăng ký sử dụng hóa đơn điện tử trong thời gian 30 ngày kể từ ngày cuối cùng của kỳ tính thuế có doanh thu lũy kế trên 01 tỷ đồng". Spec dùng "ngày cuối quý + 30 ngày" nên khớp khi kỳ tính thuế là quý. Lưu ý ND141 điểm c còn có câu "trên 01 tỷ đồng trở lên" (tự mâu thuẫn "trên" và "từ… trở lên"); ND68 gốc dùng "từ 01 tỷ trở lên" |
| 19 | Mục 6, dòng 2: hạn 30 ngày từ **đầu năm** khi doanh thu năm trước > 1 tỷ | ND141 | **Không tìm thấy** | ND141 tr.2 | Văn bản chỉ nêu 30 ngày kể từ ngày cuối cùng của kỳ có doanh thu lũy kế vượt 1 tỷ. Spec đã gắn nhãn [D] |
| 20 | 3.7: giảm 30% thuế TNCN kỳ 2026, 2027, doanh thu năm ≤ 10 tỷ, không phân biệt phương pháp | ND398 Điều 2 (`Giảm 30.docx`, không OCR) | **Khớp** | file docx, dòng 1 đến 2 | "Giảm 30% số thuế TNCN phải nộp của kỳ tính thuế năm 2026 và năm 2027 … không quá 10 tỷ đồng"; "không phân biệt phương pháp tính" |
| 21 | 3.7: hiệu lực 29/10/2026 | ND398 | **Khớp** | docx, dòng cuối | "có hiệu lực thi hành kể từ ngày 29/10/2026 và áp dụng cho kỳ tính thuế năm 2026, năm 2027" |
| 22 | 3.7: kê khai giảm trên Mẫu số 01 nộp kèm tờ khai quý, 6 tháng đầu, 6 tháng cuối, năm; được khai điều chỉnh hoặc đề nghị giảm khi quyết toán | ND398 Điều 2.4.a, 2.4.d | **Khớp** | docx, dòng 7 và 10 | "kê khai giảm thuế … theo Mẫu số 01 tại Phụ lục … nộp cùng hồ sơ khai thuế quý, 06 tháng đầu năm, 06 tháng cuối năm, năm" |
| 23 | 3.7: thứ tự giảm 30% ở số tạm nộp rồi mới trừ vào quyết toán | ND398 | **Không tìm thấy** | | Văn bản không nói thứ tự; spec đã nhãn [D] |
| 24 | 3.7: hộ vượt 10 tỷ mất ưu đãi | ND398 Điều 2.4.c | **Khớp** (ngoài phạm vi v1) | docx, dòng 9 | Vượt 10 tỷ thì không được giảm, nộp bổ sung, kê khai điều chỉnh theo Mẫu số 03, không tính tiền chậm nộp đến hạn của kỳ vượt |
| 25 | Giảm VAT 20% (3.4): hộ % giảm 20% mức tỷ lệ khi xuất hóa đơn; hiệu lực đến 31/12/2026 | ND174 Điều 1.2.b, 2.1 | **Khớp** | ND174 tr.2 | "được giảm 20% mức tỷ lệ % để tính thuế GTGT khi thực hiện xuất hóa đơn" |

---

## 9. Cần người dùng đối chiếu PDF gốc

PDF ở `D:\Bao\research\vnsport\doc\tax_doc`. Mỗi dòng: file, trang (số thứ tự trang file), việc cần xem.

| # | File | Trang | Việc cần xem |
|---|---|---|---|
| P1 | `50-btc.signed` (TT50) | 10, 11, 12 | Đọc tiêu đề 10 cột của mục A của 01/CNKD: tên và mã chính xác của từng cột (GTGT: tổng doanh thu, không chịu thuế, 0%, số thuế; TNCN: doanh thu chịu thuế, doanh thu được trừ [14], doanh thu tính thuế, số thuế). Xác định mã [08] đến [17] thuộc cột nào, và mã hàng (a) đến (e) (có hàng mã `[08a]`… không). Dòng nào là "Mã chỉ tiêu" của hàng. |
| P2 | `50-btc.signed` | 13, 14 | Xác nhận hàng IV `[18]`, V `[19]`, VI `[20]` và mục D `[37]` đến `[47]`; dòng "Bạn còn được tiếp tục trừ … đồng". |
| P3 | `89-btc.signed` (TT89) | 366, 367 | Mẫu 01/TKN-CNKD mục A: tiêu đề 16 cột `(1)` đến `(16)`, cột nào là Tổng doanh thu; 14 tiểu mã `[13.1]` đến `[13.14]`; công thức dòng [15], [16], [17], [18] (đúng dấu `≥`, `≤`, `<`). |
| P4 | `89-btc.signed` | 372, 373 | Mẫu 02: xác nhận công thức `[09]` đến `[24]`, nhất là `[10]` (thứ tự a, b, c, d, đ, e và mã `[10đ]`), `[17]`, `[18]` (dấu `≤ 50.000`), `[20]` (in số dương hay hiệu số âm), `[21]` đến `[24]`; tên dòng [09b], [09c]. |
| P5 | `89-btc.signed` | 374 | Mục B của mẫu 02: cột Số dư đầu kỳ, Nhập, Xuất, Tồn cuối, mỗi cột có số lượng và giá trị hay chỉ giá trị; mã `[25]` đến `[34]`; hàng "Hàng tồn kho". |
| P6 | `89-btc.signed` | 199 | Điều 99.5: bản PDF có ghi "02/CNKD-TNCN-QTT" hay "GTT"; tên mẫu XSBHĐC. Có phải bản đã đính chính chưa. |
| P7 | `dinh-chinh-tt-89-2026-btc.signed` | 1 | Số và ngày ký của Quyết định (OCR vỡ: "2551/QĐ-BTC", "ngày … tháng 3? năm 202?"). |
| P8 | `152-btc` | 3, 4, 5, 6, 7, 8, 9, 10, 11, 12 | Đối chiếu số cột và tên cột từng sổ: S1a (tr.3), S2a (tr.4), S2b (tr.6), S2c (tr.8), S2d (tr.9 đến 10, nhất là cột 8 "Ghi chú" và thứ tự cột A, B, C, D, 1 đến 8), S2e (tr.11), S3a (tr.12 đến 13). |
| P9 | `18-btc.signed` (TT18) | 3 | Điều 4.1: điểm nêu 01/BK-STK là điểm `d` hay `đ` (spec ghi `đ`; thứ tự a, b, c rồi `d)` gợi ý là `d`). |
| P10 | `18-btc.signed` | 31 | 01/BK-STK: 7 cột, tên cột, mã `[03]` đến `[09]`, thứ tự "Trạng thái tài khoản". |
| P11 | `18-btc.signed` | 44 | 01/BK-HTK: mã cột `[03]` đến `[07]`, tổng `[08]` đến `[13]`, có chữ "31/12/2025" cố định hay theo năm; có cột máy móc, thiết bị. |
| P12 | `91-btc.signed` (TT91) | 22 (và 20) | Điều 10.6: danh sách điểm a, b, c, d; số điểm của quy tắc "kỳ phát sinh hóa đơn điều chỉnh" (d hay đ) và của quy tắc "số âm" (c hay e). Điều 10.5.c.1 ở tr.20. |
| P13 | `174nd.signed` (ND174) | 4 đến 52 | Nếu muốn nhận diện tự động hàng thuộc Phụ lục I: đọc từng trang để lập danh mục mã ngành sản phẩm. Các trang OCR chất lượng thấp: 4, 9, 16, 17, 20, 24, 27, 31, 32, 37, 39, 47, 51. **Không dùng OCR để trích mã.** |
| P14 | `174nd.signed` | 53, 54, 55 | Danh sách TTĐB giai đoạn II (từ 01/01/2026) có khác giai đoạn I không; tiêu đề phụ lục chứa Mẫu số 01 ở tr.55 (Phụ lục II hay Phụ lục III). |
| P15 | `luat109-2025` | 6 (Điều 7.1) | Xác nhận ngưỡng ghi trong luật là 500 triệu (bản OCR) và có văn bản cấp luật hoặc Nghị quyết nào nâng lên 1 tỷ không. |

---

## 10. Lệch / ảnh hưởng đến `m11-spec.md`

Liệt kê sự việc, **không sửa spec**. Mức: Cao (đổi số liệu hoặc xuất file sai), Trung (cần chốt trước khi lập trình S7), Thấp (tham chiếu).

| # | Mức | Điểm spec | Phát hiện | Nguồn |
|---|---|---|---|---|
| L1 | Trung | 3.6.2: `[17]`, `[20]` có thành phần `[13a]` | Mẫu 02 của TT89 **không có dòng giảm 30%**. Khi cờ giảm 30% bật, [17] và [20] trong Excel khác công thức in trên mẫu. Cần ghi rõ trong Excel "dòng nội bộ, mẫu chưa có chỗ ghi" và xác nhận cách ghi vào mẫu | TT89 tr.373; ND398 Điều 2.4 |
| L2 | Trung | 3.6.2: nhóm [09] | Mẫu tách `[09a]`, `[09b]`, `[09c]`. Spec chỉ có [09]. Cần quy ước POS điền [09a] = [09], [09b] = [09c] = 0 | TT89 tr.372 |
| L3 | Trung | 3.6.2: thiếu `[21]` đến `[24]` | Mẫu có hoàn trả, bù trừ, bù trừ kỳ sau. Spec dừng ở [20] | TT89 tr.373 |
| L4 | Trung | 3.6.2, 7: mục B của mẫu 02 | Mẫu 02 yêu cầu bảng vật liệu, dụng cụ, sản phẩm, hàng hóa (số dư đầu, nhập, xuất, tồn cuối). Spec chưa nhắc | TT89 tr.374 |
| L5 | Trung | 3.6.2 [10a]: giá vốn bình quân tại lúc bán | S2d của TT152 tính đơn giá xuất = (tồn đầu kỳ + nhập trong kỳ) / (số lượng tồn đầu kỳ + nhập trong kỳ). Có thể lệch với `cost_price` bình quân tại lúc bán, nên [10a], cột Xuất của S2d và mục B của mẫu 02 có thể không bằng nhau | TT152 tr.10 |
| L6 | Trung | Mục 7, 3.5: cách điền 01/CNKD ở quý vượt mốc | Mẫu có cột "Doanh thu được trừ [14]" và dòng "còn được tiếp tục trừ… đồng". Chưa có văn bản hay ví dụ cho biết ở quý vượt mốc, cột doanh thu là doanh thu của quý hay lũy kế, và [14] là khoản trừ của quý hay lũy kế. Spec dùng số lũy kế rồi lấy hiệu giữa các quý | TT50 tr.14 đến 15 |
| L7 | Thấp | 3.2, bảng nhóm ngành | Mẫu 01/CNKD dùng chữ (a) đến (e), 01/TKN-CNKD dùng số (1) đến (6). Mã nhóm trong spec khớp thứ tự mô tả nhóm của cả hai mẫu | TT50 tr.11; TT89 tr.371 |
| L8 | Thấp | 3.3 (kỳ khai hàng trả lại: "10.6.đ"), R14 ("10.6.e"), mục 8 quy tắc 3 | Số điểm lệch: quy tắc kỳ khai là điểm d khoản 6; quy tắc số âm là điểm c khoản 6. Nội dung đúng | TT91 tr.22 |
| L9 | Thấp | Mục 7: "TT18 Điều 4.1.đ" (01/BK-STK) | Thứ tự điểm gợi ý điểm d | TT18 tr.3 |
| L10 | Thấp | 1.1, mục 7: 01/BK-HTK | ND68 Điều 18.4 yêu cầu bảng kê này **một lần**, giá trị tại 31/12/2025, gửi kèm hồ sơ quý I/2026. Cửa hàng mở sau thời điểm đó có thể không cần. Spec chưa ghi giới hạn | ND68 tr.18 đến 19 |
| L11 | Thấp | R1, 0.1 | Ngưỡng 1 tỷ cho TNCN chỉ được nâng bằng ND141 trong bộ văn bản đã đọc; L109 bản OCR còn 500 triệu. Spec đã nêu "luật gốc ghi 500 triệu, nâng lên 1 tỷ qua NĐ 141" nên khớp, chỉ thêm cảnh báo về cơ sở pháp lý cấp luật | L109 tr.6; ND141 tr.1 |
| L12 | Thấp | R12 | ND141 điểm c khoản 5 dùng "trên 01 tỷ đồng trở lên" (mâu thuẫn nội bộ giữa "trên" và "từ trở lên"). Điểm a dùng "trên 01 tỷ". Spec dùng "trên 1 tỷ" | ND141 tr.2 |
| L13 | Thấp | 3.6.2 điều kiện chi phí (3) | ND68 Điều 6.1.c: tài sản cố định đã khấu hao hết giá trị thì không trích khấu hao nữa; Điều 6.1.đ: lãi vay ngoài tổ chức tín dụng không vượt mức Bộ luật Dân sự. Hai điều kiện này chưa có trong danh sách 4 điều kiện của spec | ND68 tr.5 |
| L14 | Thấp | Bản đính chính | Không ảnh hưởng điểm nào của spec (mục 6.2) | Quyết định đính chính |

### Câu hỏi mở (đề nghị chủ dự án hoặc kế toán trả lời)

| Mã | Câu hỏi | Liên quan |
|---|---|---|
| Q-F1 | Mã và thứ tự chính xác của 10 cột mục A mẫu 01/CNKD (P1) trước khi lập trình cột Excel | mục 1.3 |
| Q-F2 | Với hộ lợi nhuận (C), cột "Số thuế phải nộp" TNCN trong 01/CNKD điền số tạm nộp gợi ý (`pit_provisional_suggested`) hay để trống vì chưa có hướng dẫn thống nhất (spec 3.6.1) | 01/CNKD |
| Q-F3 | Chọn cách tính giá xuất kho cho S2d và [10a]: bình quân kỳ theo TT152 hay bình quân tại lúc bán như POS đang làm; hoặc ghi chú chênh lệch | L5 |
| Q-F4 | Khi `[10] > [09]` (lỗ) thì [11] và [13] bằng 0 hay số âm; mẫu và spec đều không nói | 3.6.2 |
| Q-F5 | Cách ghi giảm 30% (ND398) vào bản quyết toán và Excel: giữ dòng nội bộ `[13a]` hay chỉ ghi trong Mẫu số 01 kèm theo | L1 |
| Q-F6 | Có văn bản cấp luật hay Nghị quyết nào nâng ngưỡng không phải nộp TNCN từ 500 triệu lên 1 tỷ không (để dẫn nguồn trong cấu hình bảng luật) | L11 |
| Q-F7 | 01/TKN-CNKD có ô chọn "đề nghị hoàn thuế" cho hộ % (TT89 tr.365). v1 có hỗ trợ trường hợp hộ ≤ 1 tỷ đã tạm nộp, nộp thừa (spec 3.6.3) không | 2.1 |
| Q-F8 | Số điểm đúng ở TT18 Điều 4.1 (d hay đ) và TT91 Điều 10.6 (d, c) | P9, P12 |
| Q-F9 | Ngày ký, số hiệu chính xác của Quyết định đính chính TT89 | P7 |
| Q-F10 | Mẫu số 01 giảm VAT của ND174: thuộc "Phụ lục II" như Điều 1.6 nói hay phụ lục khác; có cần cho hộ %/ không | mục 7 |

---

## 11. Những gì không trích được

| Nội dung | Lý do | Việc cần |
|---|---|---|
| Mã và thứ tự cột 10 cột của 01/CNKD, 16 cột của 01/TKN-CNKD mục A | Bảng vỡ cột | P1, P3 |
| Danh sách mã HS và mã ngành sản phẩm Phụ lục I ND174 | OCR bảng rất kém (cố ý không trích) | P13 |
| Chi tiết mục B (tồn kho) của mẫu 02 | Cột vỡ | P5 |
| Số và ngày ký của Quyết định đính chính | OCR vỡ | P7 |
| Một số tên mã đầu mẫu ([05], [06] nhóm địa chỉ) | Chữ chấm nét vỡ | P3, P4 |

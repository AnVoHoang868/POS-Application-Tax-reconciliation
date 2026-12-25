# Phản biện: hóa đơn điện tử (M11, tích hợp SePay)

Tài liệu này là bản chuẩn bị riêng cho buổi bảo vệ, không phải đặc tả. Báo cáo đã nộp, nên các phần làm sau khi nộp
(hóa đơn thay thế, điều chỉnh thông tin, mốc đăng ký cho đối soát, các ô người mua mới) **không có trong báo cáo**.
Nếu hội đồng hỏi, nói thẳng: đây là phần nhóm bổ sung sau khi nộp, nằm trong mã nguồn và ADR M11.

Nguồn chi tiết: `frontend/doc/adr/adr-m11-0001-tinh-thue-hkd.md` (mục 9), `adr-m11-0002`, `frontend/doc/specs/m11-android-handoff-sepay.md`.

## 0. Cách trả lời

- Mỗi câu trả lời gắn một nhãn bằng chứng, nói đúng nhãn đó, không nói quá:
  - **[Điện thoại]** đã chạy trên điện thoại thật với SePay Sandbox.
  - **[Sandbox]** đã gọi thử SePay Sandbox bằng script.
  - **[Test]** có test tự động.
  - **[Tài liệu]** chỉ dựa vào tài liệu SePay, chưa gọi thử.
  - **[Code]** đọc từ mã nguồn, chưa có test riêng.
  - **[Chưa kiểm]** chưa kiểm, không khẳng định.
- Hội đồng thường hỏi ca lỗi, không hỏi ca chạy suôn. Câu mở đầu nên là cơ chế, câu thứ hai là bằng chứng, câu thứ ba
  là giới hạn. Tự nói giới hạn trước thì khó bị bắt hơn.
- Không trích luật khi chưa tra nguồn. Ví dụ ý "sai tên hoặc địa chỉ người mua chỉ cần thông báo sai sót" tôi nhớ từ
  Nghị định 123/2020 nhưng **chưa kiểm chứng**, đừng nói điều số.

## 1. Bản đồ nhanh

Bán hàng xong, đơn nằm trong POS. Bộ quét thấy đơn chưa có hóa đơn thì tạo một dòng `invoice_einvoices` và một dòng hàng đợi
`einvoice_outbox`. Worker lấy dòng hàng đợi, gửi SePay, rồi chờ kết quả. POS không bao giờ chờ SePay.

Hàng đợi: `PENDING` → `SENDING` → `POLLING` → `DONE`. Nhánh lỗi: `DEAD` (SePay từ chối), `UNKNOWN` (không rõ kết quả).

Loại hóa đơn (`kind`): `ORIGINAL` (gốc), `ADJUSTMENT` (điều chỉnh giảm do trả hàng), `REPLACEMENT` (thay thế),
`INFO_ADJUSTMENT` (điều chỉnh thông tin, số tiền luôn 0).

Chip lọc trên app lọc theo trạng thái hóa đơn, không theo trạng thái hàng đợi:

| Hàng đợi | Chip lọc |
|---|---|
| PENDING, SENDING, POLLING | Chờ |
| UNKNOWN | Chờ, kèm lý do "chưa rõ kết quả" ở màn hóa đơn thiếu |
| DEAD | Lỗi |
| DONE | Đã phát hành |
| (không có) | Đã hủy: hóa đơn gốc bị thay thế |

## 2. Gửi và lỗi

### SePay sập thì bán hàng có bị kẹt không?
- **Trả lời:** không. Đơn bán lưu trước. Hóa đơn xếp hàng đợi và worker gửi lại, POS không chờ.
- **Bằng chứng:** [Test] kịch bản "SePay lỗi vẫn bán được, hết lỗi thì gửi đủ, không thiếu không trùng".
- **Giới hạn:** lỗi tạm thời được thử lại mãi, không bao giờ chuyển DEAD. Sau 10 lần thử hoặc 24 giờ chờ thì phát cảnh báo
  `EINVOICE_MISSING`. Nên hóa đơn có thể trễ nhiều ngày mà vẫn ở trạng thái Chờ. [Code]

### Gửi rồi mất mạng, không biết SePay nhận chưa thì sao?
- **Trả lời:** mỗi lần gửi mang mã tham chiếu `reference_code` bằng mã của dòng hàng đợi. Gửi lại cùng mã thì SePay không tạo
  hóa đơn thứ hai. Nếu máy chủ sập giữa lúc gửi, dòng `SENDING` hết hạn khóa và được gửi lại với cùng mã.
- **Bằng chứng:** [Code] ghi rõ trong tiêu đề `worker.py`. [Test] bản mock của SePay không nhân đôi. [Chưa kiểm] chưa thử
  trên SePay Sandbox việc gửi hai lần cùng mã tham chiếu.
- **Nếu hỏi tiếp "SePay có thật sự bỏ qua mã trùng?":** nói đây là giả định theo thiết kế của adapter, mock đã chứng minh
  logic phía ta, còn phía SePay cần thử riêng.

### Không biết kết quả thì sao (UNKNOWN)?
- **Trả lời:** sau 2 giờ chờ mà SePay chưa trả kết quả (`EINVOICE_POLL_MAX_HOURS = 2`), dòng chuyển UNKNOWN. Worker không bao
  giờ gửi lại dòng này, vì có thể gây phát hành đôi. Nhưng worker **tự tra cứu lại theo mã tham chiếu mỗi 30 phút trong 72 giờ**.
  Tra ra đã phát hành thì chuyển ISSUED. Hết 72 giờ chỉ quản trị viên nền tảng xử lý được. [Code]
- **Sửa lại điều tôi nói trước đó:** tôi từng nói "app chưa tự xử lý ca này", sai. Có tự tra cứu, chỉ không tự gửi lại.
- **Giới hạn:** sau 72 giờ vẫn không rõ thì người dùng thường không tự xử lý được trên app.

### SePay từ chối thì sao?
- **Trả lời:** dòng hàng đợi sang DEAD, hóa đơn sang Lỗi, hiện lý do. Người có quyền `tax.manage` bấm thử lại.
  Thử lại chỉ được với hóa đơn đang Lỗi (`EINVOICE_RETRY_NOT_ALLOWED` cho các trạng thái khác).
- **Bằng chứng:** [Test], [Điện thoại].

### Hai worker hoặc hai lần quét có tạo hóa đơn đôi không?
- **Trả lời:** có hai lớp chặn. Một là chỉ mục duy nhất ở cơ sở dữ liệu, ví dụ `uq_invoice_einvoices_adjustment` theo
  `return_order_id`. Hai là worker lấy dòng bằng `FOR UPDATE SKIP LOCKED`, mỗi dòng chỉ một worker giữ.
- **Bằng chứng:** [Test] `test_s6_s_adjustment_per_return_negative_amount_and_never_duplicated`. Phần chia việc công bằng giữa
  các cửa hàng và nhịp hỏi lại kết quả 3 giây, 10 giây, 30 giây, 2 phút: [Code].

### Bấm hai lần hoặc hai máy cùng bấm "Lập hóa đơn thay thế"?
- **Trả lời:** app sinh mã UUIDv7 khi mở form và giữ nguyên qua các lần thử lại. Backend gặp lại cùng mã và cùng nội dung
  thì trả kết quả cũ, không lập lần hai. Cùng mã mà khác nội dung thì trả `DUPLICATE_REQUEST` (409).
- **Bằng chứng:** [Code] `replace_einvoice`, `openReplace` trên Android. [Test] `test_einvoice_replace.py`.
- **Kẽ hở UUIDv7:** cơ chế chỉ chặn lần gửi lại **cùng một khóa**. Nếu người dùng đóng form rồi mở lại để bấm lần nữa thì đó
  là khóa mới. Khi đó chặn bằng luật loại trừ: hóa đơn đã có bản thay thế chờ hoặc đã phát hành thì lần hai bị từ chối.
  Với điều chỉnh thông tin: chỉ cho một bản đang chờ tại một thời điểm.

### Điều chỉnh gửi trước khi hóa đơn gốc phát hành xong?
- **Trả lời:** không gửi. Worker thấy hóa đơn gốc chưa ISSUED thì hoãn, không tính lần thử, chờ lần sau. [Code]

### Tài khoản SePay bị chặn (hết gói, bị khóa)?
- **Trả lời:** `ProviderAccountBlocked` treo cả cửa hàng: không tính lần thử, các dòng PENDING không được lấy, các dòng POLLING
  vẫn được hỏi. Worker không kiểm tra gói đăng ký, vì hóa đơn là nghĩa vụ của các đơn đã bán. [Code]

## 3. Trả hàng

### Trả hàng sau khi đã xuất hóa đơn?
- **Trả lời:** mỗi phiếu trả hàng sinh đúng một hóa đơn điều chỉnh giảm gắn vào hóa đơn gốc. Số tiền là tổng các dòng trả, không
  phải số tiền hoàn.
- **Bằng chứng:** [Điện thoại] hóa đơn gốc 115.000 đ, hai điều chỉnh −57.500 đ (số 100995 và 100996). [Test]
  `test_two_returns_of_one_invoice_both_issue`,
  `test_adjustment_total_is_minus_the_sum_of_return_lines_not_the_refund_amount`.

### Một đơn trả hai lần thì hóa đơn tính sao?
- **Trả lời:** hai điều chỉnh giảm riêng, mỗi cái đúng phần của phiếu trả. Tổng hóa đơn = hóa đơn gốc trừ hai điều chỉnh.
  Đối soát quý cũng trừ các phiếu trả khỏi doanh thu.
- **Bằng chứng:** [Điện thoại] như trên. [Test] `test_4b_reconciliation_nets_returns...`.
- **Chỗ phải kiểm trước:** POS có chặn trả quá số đã bán không là luật của phiếu trả hàng. Chưa kiểm lại trong lượt chuẩn bị này.

### Trả hàng của đơn bán trước khi đăng ký hóa đơn điện tử?
- **Trả lời:** đơn đó không có hóa đơn gốc nên phiếu trả không sinh điều chỉnh. [Test]
  `test_return_of_an_invoice_without_original_is_not_adjusted`, `test_s6_s_return_of_a_sale_that_has_no_original...`.

### Trả hàng sau khi hóa đơn đã bị thay thế?
- **Trả lời:** hóa đơn thay thế không được điều chỉnh nữa, nên phiếu trả không tự sinh điều chỉnh. Dòng đó vào đối soát với lý do
  `ADJUSTMENT_NOT_ISSUED` để người dùng xử lý tay. [Test] `test_return_of_a_replaced_invoice_is_not_adjusted`.
- **Bằng chứng phía SePay:** [Sandbox] điều chỉnh **thông tin** trên hóa đơn thay thế bị từ chối `INVALID_ORIGIN_INVOICE` (422).
  [Tài liệu] điều chỉnh **giảm** trên hóa đơn thay thế: chưa gọi thử.
- **Kẽ hở:** ca này hiện không có đường xử lý tự động. Nói thẳng là xử lý tay.

### Đã có phiếu trả hàng mà muốn thay thế?
- Bị chặn: thay thế và điều chỉnh loại trừ nhau, đơn đã có phiếu trả thì chỉ điều chỉnh, không thay thế. [Test]
  `test_replace_is_refused_when_the_sale_has_a_return`.

## 4. Sửa hóa đơn đã phát hành

### Thay thế và điều chỉnh thông tin khác nhau chỗ nào, khi form nhập giống hệt?
Khác ở hậu quả với hóa đơn gốc, không phải ở các ô nhập.

| | Thay thế | Điều chỉnh thông tin |
|---|---|---|
| Hóa đơn gốc | Bị hủy khi bản thay thế phát hành xong | Vẫn hiệu lực |
| Số tiền | Dựng lại theo đơn bán trong POS | Luôn 0 đồng |
| Số lần | Mỗi hóa đơn thay thế được một lần. Bản thay thế lại thay thế tiếp được | Làm được nhiều lần, mỗi lần phải xong mới lập tiếp |
| Hóa đơn nào | Gốc hoặc bản thay thế, đã phát hành | Chỉ hóa đơn gốc, đã phát hành |
| Sau khi trả hàng | Bị chặn | Làm được |

- **Sửa lại điều tôi từng nói:** tôi từng viết thay thế "chỉ một lần". Chính xác là mỗi hóa đơn chỉ có một bản thay thế đang chờ
  hoặc đã phát hành, còn bản thay thế vẫn thay thế tiếp được. [Code] `_check_replaceable`.
- **Bằng chứng:** [Điện thoại] điều chỉnh thông tin (số 100998, số tiền 0, hóa đơn gốc vẫn ISSUED) và thay thế.
- **Tự nhận:** trên app hai form gần như trùng nhau vì app chưa cho sửa dòng hàng. Nói thẳng, đừng chối.

### Vì sao điều chỉnh thông tin có số tiền 0?
- Nó chỉ ghi lại thông tin người mua đúng, không đổi tiền. Tài liệu SePay yêu cầu loại `info` có tổng tiền bằng 0. Hóa đơn gốc
  giữ nguyên số tiền. Dòng 0 đồng không vào doanh thu, thuế hay đối soát.
- **Bằng chứng:** [Tài liệu], [Điện thoại].

### Bản thay thế hỏng giữa chừng thì hóa đơn gốc ra sao?
- Hóa đơn gốc vẫn ISSUED cho tới khi bản thay thế ISSUED, lúc đó worker mới hủy bản gốc. Bản thay thế lỗi thì gốc còn nguyên.
  [Code] `_cancel_original`.

### Tại sao chỉ có giảm, thay thế, điều chỉnh thông tin? Sao không có tăng, gộp?
- App chỉ làm các loại mà luồng POS tự sinh ra được: bán sinh hóa đơn gốc, trả hàng sinh điều chỉnh giảm, sai người mua dùng
  thay thế hoặc điều chỉnh thông tin.
- Điều chỉnh tăng, gộp, hoặc giảm tay cần POS có nghiệp vụ sửa đơn đã bán. Chưa có thì hóa đơn sẽ lệch sổ và thuế.

### Sao đối soát lệch số tiền mà không phát hành điều chỉnh giảm?
1. **[Tài liệu]** SePay điều chỉnh tăng, giảm, gộp theo danh sách "mặt hàng điều chỉnh", cần ít nhất một dòng khác 0. Không có
   kiểu điều chỉnh gộp một khoản tiền. Nói "theo tài liệu SePay", đừng nói "SePay không cho". Chưa thử gửi một dòng chung.
2. Dòng đối soát lệch chỉ có tổng chênh, không biết mặt hàng nào sai, nên app không đủ dữ liệu dựng dòng điều chỉnh.
3. Phiếu trả hàng có sẵn từng dòng hàng và số lượng nên điều chỉnh giảm tự động chỉ làm cho trả hàng.
4. Với lệch số tiền, app dùng thay thế: dựng lại cả hóa đơn từ đơn bán nên không cần biết dòng nào sai.
5. Hướng phát triển: form điều chỉnh tay chọn mặt hàng và số lượng cần giảm.
- **Kẽ hở thật:** đơn đã có phiếu trả hàng mà vẫn lệch số tiền thì thay thế bị chặn, app không có cách sửa. Chỉ báo lệch để xử lý tay.

### Sao không cho sửa dòng hàng hoặc giá khi thay thế?
- Doanh thu trong sổ S1a, S2a, tờ khai và đối soát đều lấy từ đơn bán trong POS, không lấy từ hóa đơn. Hóa đơn sửa mà đơn POS
  không đổi sẽ làm hóa đơn lệch sổ, đối soát báo lệch mãi.
- Hướng phát triển: nghiệp vụ sửa đơn đã bán trong POS làm gốc, hóa đơn thay thế hoặc điều chỉnh sinh ra từ đơn đã sửa.

### Khách mua lẻ rồi sau đó cần hóa đơn công ty?
- Thay thế hoặc điều chỉnh thông tin với người mua mới. Thay thế hủy bản cũ, điều chỉnh giữ bản cũ.

## 5. Đối soát

### Đối soát so sánh cái gì với cái gì?
- Doanh thu POS của quý (trừ trả hàng) với tổng hóa đơn điện tử đã phát hành. Hóa đơn PosTax tự phát hành được so với con số
  SePay xác nhận lúc phát hành, lưu sẵn trong cơ sở dữ liệu. Hóa đơn xuất tay trên web SePay thì lấy từ danh sách của SePay
  và báo `PROVIDER_ONLY`. [Code]

### Các loại lệch
| Mã | Nghĩa | Cách xử lý |
|---|---|---|
| `NOT_ISSUED` | Đơn có mà chưa có hóa đơn | Bộ quét tự phát hành, hoặc thử lại |
| `ADJUSTMENT_NOT_ISSUED` | Phiếu trả chưa có điều chỉnh | Thường do đơn đã thay thế: xử lý tay |
| `PROVIDER_ONLY` | Hóa đơn xuất tay trên SePay, POS không có | Người dùng đối chiếu |
| `AMOUNT_MISMATCH` | Hai số khác nhau | Thay thế theo POS |
| `LATE_ISSUED` | Phát hành ở ngày khác ngày bán | Chỉ ghi nhận: SePay lấy ngày gửi làm ngày lập |

### Hóa đơn ít tiền hơn đơn POS thì dùng điều chỉnh giảm?
- **Không.** "Ít hơn" nghĩa là hóa đơn nhỏ hơn POS, nếu có thì cần điều chỉnh **tăng**, loại này chưa làm. Hai ca thực tế:
  đơn chưa có hóa đơn (`NOT_ISSUED`) thì phát hành bù, không phải điều chỉnh. Hóa đơn nhỏ hơn đơn (`AMOUNT_MISMATCH`) thì thay thế.
  Điều chỉnh giảm chỉ xuất hiện khi có phiếu trả hàng.
- `AMOUNT_MISMATCH` hiếm, vì hóa đơn dựng từ chính đơn bán.

### Danh sách quá dài, SePay chậm?
- Danh sách bị cắt thì tổng và chênh lệch để trống, không tự tính, app hiện cảnh báo. Đối soát có giới hạn tần suất theo cửa hàng.
  [Code], [Test] `test_reconciliation_is_rate_limited_per_store`.

### Doanh thu POS 644 triệu, hóa đơn 115 nghìn, sao lệch dữ vậy?
- Trước khi sửa, đối soát tính cả đơn bán trước khi đăng ký. Nay chỉ tính từ ngày đăng ký, đơn cũ chỉ được đếm. [Test]
  `test_4c_sales_before_the_registration_are_counted_but_left_out_of_the_comparison`.
- [Chưa kiểm] chưa xem màn đối chiếu sau thay đổi này trên điện thoại.

## 6. Nghĩa vụ, đăng ký, môi trường

### Các hóa đơn trước khi đăng ký thì sao?
- Không phát hành hồi tố. SePay lấy ngày gửi làm ngày lập, hóa đơn hôm nay ghi đơn tháng trước là sai ngày.
- Đơn bán **trước ngày đăng ký** (tức ngày cơ quan thuế chấp nhận) không cần hóa đơn: màn hóa đơn thiếu và đối soát chỉ đếm,
  không liệt kê, và không tính vào so sánh.
- Đơn bán **giữa ngày đăng ký và ngày kết nối SePay** vẫn nằm trong danh sách thiếu, vì nghĩa vụ đã có mà PosTax chưa phát hành được.
- Doanh thu của mọi đơn vẫn vào sổ và tờ khai từ POS, nên thuế không bị thiếu.
- **Giới hạn:** khách yêu cầu xuất hóa đơn cho đơn cũ trước ngày đăng ký: app chưa có đường làm.

### Dưới 1 tỷ có phải xuất hóa đơn không?
- Mã đọc nghĩa vụ từ hồ sơ thuế. Chưa có nghĩa vụ thì màn hóa đơn thiếu trống. Nhưng hộ chưa vượt ngưỡng mà **tự đăng ký** vẫn được
  phát hành, vì bộ quét chọn theo đăng ký, không theo nghĩa vụ. [Code]

### Mã số thuế không khớp tài khoản SePay thì sao?
- **Sửa lại điều tôi từng nói:** tôi từng nói hệ thống "chặn phát hành". Chính xác hơn: SePay không có API cho biết mã số thuế
  của tài khoản, nên hệ thống phát hiện **sau hóa đơn đầu tiên**: tải XML, so mã số thuế người bán với mã đã đăng ký. Không khớp
  thì treo cửa hàng (`TAX_CODE_MISMATCH`) và ghi nhật ký kiểm toán. **Hóa đơn đã phát hành không bị hủy** vì là chứng từ pháp lý,
  người dùng xử lý theo quy trình. Không đọc được XML thì không treo (thất bại theo hướng mở), thử tối đa 5 lần. [Code]
- **Sandbox:** SePay Sandbox luôn phát hành dưới tên "CÔNG TY TNHH TEST DEMO" (MST 0302712571-999), nên bước so sánh bị bỏ qua
  ở Sandbox, chỉ chạy trên Live. Nói trước kẻo hội đồng thấy MST khác cửa hàng demo.

### Sandbox và Live khác nhau thế nào? Ai đăng ký?
- Hai môi trường độc lập, địa chỉ và cặp khóa riêng. Khóa Sandbox không dùng cho Live. App chỉ nhập khóa và có màn hướng dẫn;
  hộ kinh doanh tự đăng ký gói hóa đơn điện tử với SePay. Mọi hóa đơn demo hiện tại là của công ty test, không phải của chủ cửa hàng.

## 7. Người mua

- Form có Cá nhân hoặc Công ty. Công ty: tên công ty (bắt buộc), tên người mua, mã số thuế (bắt buộc), số điện thoại, địa chỉ,
  email. Cá nhân: tên người mua (bắt buộc), còn lại không bắt buộc, mã số thuế nhập thì phải đúng 10 hoặc 13 số.
  Số điện thoại 8 đến 15 chữ số, có thể có dấu cộng.
- Form điền sẵn từ người mua đang có trên hóa đơn, bán lẻ thì để trống. [Test] `TaxEinvoiceViewModelTest`.
- Gửi SePay: có tên người mua thì tên đó là `name`, tên công ty chuyển sang `legal_name`. [Sandbox] SePay nhận đủ ba trường.
- **Giới hạn:** màn thanh toán chưa có hai ô tên người mua và số điện thoại, chỉ form thay thế và điều chỉnh thông tin có.

## 8. Bảo mật, quyền, vết

- Khóa SePay lưu mã hóa bằng `EINVOICE_SECRET_KEY`, chỉ hiện dạng che, không ghi log. Mã số thuế trong log đều che.
- Ghi (đăng ký, thử lại, thay thế, điều chỉnh) cần quyền `tax.manage`; xem là quyền riêng. [Test] ma trận quyền trong `test_einvoice_api.py`.
- Mọi thao tác thay thế, điều chỉnh thông tin đều ghi nhật ký kiểm toán kèm mã thiết bị.

## 9. Hạn chế nên tự nói trước

| Hạn chế | Lý do | Hướng phát triển |
|---|---|---|
| Không điều chỉnh tăng, gộp, giảm tay | SePay làm theo mặt hàng, POS chưa sửa đơn | Nghiệp vụ sửa đơn đã bán |
| Không sửa dòng hàng, giá khi thay thế | POS là nguồn duy nhất cho sổ và thuế | Như trên |
| Chưa thông báo sai sót (Mẫu 04) | Mã có thao tác nhưng SePay từ chối | Chờ SePay hỗ trợ |
| Không có thao tác hủy riêng | Hủy chỉ xảy ra khi thay thế | Chưa có kế hoạch |
| Không phát hành hồi tố | SePay lấy ngày gửi làm ngày lập | Chưa có kế hoạch |
| Ghi chú giảm thuế GTGT 20% trên hóa đơn | Không có công tắc, đã nêu ở phần hạn chế của báo cáo | Chưa có kế hoạch |
| UNKNOWN quá 72 giờ | Phải do quản trị viên nền tảng xử lý | Màn xử lý cho người dùng |
| Hộ tự đăng ký SePay Live | App chỉ nhập khóa | Hướng dẫn trong app đã có |

## 10. Câu hỏi nối tiếp có thể bị bẫy

1. *"Bấm thay thế rồi mất mạng, bấm lại thì sao?"* Cùng mã nên trả kết quả cũ. Nếu đã thoát form rồi mở lại thì luật loại trừ chặn.
2. *"Hóa đơn đã thay thế rồi thì trả hàng thế nào?"* Không tự điều chỉnh, vào đối soát xử lý tay. Nhận đây là chỗ hở.
3. *"Điều chỉnh thông tin xong rồi trả hàng, có sao không?"* Điều chỉnh thông tin không chặn trả hàng, phiếu trả vẫn sinh điều chỉnh giảm.
   [Chưa kiểm] SePay có nhận điều chỉnh giảm trên hóa đơn đã có điều chỉnh thông tin hay không: chưa thử Sandbox.
4. *"Hóa đơn có số 0 đồng thì sao tính thuế?"* Loại `INFO_ADJUSTMENT` bị loại khỏi doanh thu, thuế, đối soát. Thuế tính từ POS.
5. *"Nếu SePay đổi quy định?"* Adapter tách riêng (`sepay/mapping.py`), đổi nhà cung cấp chỉ đổi lớp này. Cần nói đây là thiết kế, chưa có nhà cung cấp thứ hai.
6. *"Sao trên app không thấy lọc theo loại?"* Đã bỏ bộ lọc loại vì thừa: loại hóa đơn vẫn hiện ngay trên từng dòng.

## 11. Những điểm đã sửa trong lúc chuẩn bị (đừng lặp lại ý sai)

| Từng nói | Thực tế |
|---|---|
| Thay thế chỉ một lần | Mỗi hóa đơn một bản thay thế, bản thay thế vẫn thay thế tiếp được |
| App chưa tự xử lý UNKNOWN | Có tra cứu lại 30 phút một lần trong 72 giờ, chỉ không tự gửi lại |
| Hệ thống chặn phát hành khi MST không khớp | Phát hiện sau hóa đơn đầu tiên trên Live, treo cửa hàng, không hủy hóa đơn; Sandbox bỏ qua |
| SePay không cho điều chỉnh một khoản tiền chung | Chỉ biết tài liệu mô tả theo mặt hàng, chưa gọi thử |
| Điều chỉnh giảm dùng được cho đối soát lệch | Điều chỉnh giảm chỉ gắn với phiếu trả hàng |

## 12. Việc còn lại trước buổi bảo vệ

- Xem màn đối chiếu quý và màn hóa đơn thiếu trên điện thoại sau thay đổi mốc đăng ký.
- Thử nút mở hóa đơn từ dòng lệch trên điện thoại.
- Quyết định có thử Sandbox cho điều chỉnh giảm một khoản tiền chung không.
- Chạy lại toàn bộ test backend thư mục e-invoice và returns sau thay đổi cuối.

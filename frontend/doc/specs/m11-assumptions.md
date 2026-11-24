# M11: giả định đã chọn, giới hạn và bản đồ thành phần

Dùng cho buổi bảo vệ. Đây là đồ án mô phỏng quy trình phát hành hóa đơn điện tử và kê khai thuế cho hộ kinh doanh,
**không phải sản phẩm bán**. Môi trường tên "production" chỉ là tên của môi trường triển khai; hóa đơn đi qua **sandbox SePay**.

## 1. Giả định đã chọn

| # | Giả định | Căn cứ | Mức chắc |
|---|---|---|---|
| G1 | Hóa đơn điện tử phát hành qua SePay, môi trường sandbox | Đã chạy thật: tạo, dò kết quả, điều chỉnh, tải PDF/XML (ADR-M11-0002, mục 13A) | Đã kiểm chứng bằng sandbox |
| G2 | Mỗi cửa hàng tự nhập khóa SePay; khóa mã hóa AES-256-GCM, không bao giờ trả lại | ADR-M11-0002 mục 7 | Thiết kế của nhóm |
| G3 | Gửi bất đồng bộ qua hàng đợi; không rõ kết quả thì **không gửi lại**, tra cứu trước | Sandbox trả kết quả sau một khoảng chờ; tránh phát hành trùng | Đã kiểm chứng (test 200 kịch bản không trùng) |
| G4 | TNCN chỉ tính theo **doanh thu** (tỷ lệ theo ngành); không làm phương pháp lợi nhuận | Quyết định chủ dự án 18/11/2026 (spec điểm 51) | Quyết định phạm vi |
| G5 | Kê khai theo quý, mẫu 01/CNKD, theo ND 141/2026/NĐ-CP và TT 50/2026/TT-BTC | Đọc từ nguồn thứ cấp | **Chưa đối chiếu văn bản gốc** |
| G6 | Hộ trên 1 tỷ/năm phải dùng hóa đơn điện tử (có mã hoặc từ máy tính tiền) | ND 254/2026 và TT 91/2026 (hiệu lực 01/07/2026) | **Chưa đối chiếu văn bản gốc** |
| G7 | Giảm thuế GTGT 20% và ghi chú trên hóa đơn theo ND 174/2025 đến hết 31/12/2026 | Nguồn thứ cấp | **Chưa đối chiếu văn bản gốc** |
| G8 | Tiền là số nguyên VNĐ; giờ lưu UTC, hiển thị giờ Việt Nam | Quy ước dự án | Quy ước |
| G9 | Người mua không có thông tin được ghi là "Khách lẻ" | Sandbox bắt buộc có trường buyer | Đã kiểm chứng bằng sandbox |
| G10 | Sandbox không ghi ngày cơ quan thuế duyệt; coi như đã duyệt trong ngày | Sandbox trả `null`; chỉ áp dụng cho URL sandbox | Đã kiểm chứng bằng sandbox |
| G11 | Chỉ hỗ trợ hai nhóm doanh thu: dưới 1 tỷ (miễn thuế) và từ 1 đến 3 tỷ (tính theo doanh thu). Trên 3 tỷ nằm ngoài phạm vi: vẫn xem được tổng quan và bản nháp kèm cảnh báo chặn `OVER_PCT_MAX`, nhưng **không chốt được** (422 `TAX_OUT_OF_SCOPE`). Năm sau một năm vượt 3 tỷ cũng ngoài phạm vi (`FORCED_OVER_3B`) | Quyết định chủ dự án 24/11/2026; đã có test | Quyết định phạm vi |
| G12 | Hóa đơn luôn ghi người mua là "Khách lẻ", kể cả khi đơn bán có chọn khách hàng (không đưa tên và MST người mua vào hóa đơn) | Quyết định chủ dự án 24/11/2026; đã chạy trên sandbox thật | Quyết định phạm vi |

## 2. Giới hạn (nói thẳng khi bị hỏi)
- **Không có hóa đơn thật.** Sandbox không gửi lên cơ quan thuế; không có mã cơ quan thuế thật.
- **Căn cứ pháp lý đọc từ nguồn thứ cấp**, chưa đối chiếu văn bản gốc và chưa có xác nhận của kế toán. Số liệu thuế là mô phỏng.
- **Hóa đơn không mang thông tin người mua** (luôn "Khách lẻ"); chưa hỗ trợ xuất hóa đơn có tên và MST khách khi khách yêu cầu.
- **Tải PDF/XML phụ thuộc sandbox**: mỗi lần mất khoảng 15 đến 16 giây và thỉnh thoảng sandbox trả 503 (app báo thử lại sau).
- **Không tính TNCN theo lợi nhuận**, không có quyết toán năm (mẫu 02/CNKD-TNCN-QTT).
- **Chưa có luồng hoàn thuế** (01/TKN-CNKD) và chưa xuất mẫu số 01 theo ND 398.
- **Chưa có thao tác tay** để giải quyết hóa đơn ở trạng thái "chưa rõ kết quả" quá 72 giờ.
- Hạn ngạch, giới hạn tốc độ và thời gian duyệt của SePay ở môi trường thật chưa biết (sandbox không trừ hạn ngạch).
- Phần Android do đội khác làm; backend đã bàn giao hợp đồng tại `m11-android-handoff-sepay.md`.

## 3. Hướng phát triển
Đối chiếu văn bản gốc với kế toán; xin tài khoản SePay thật và xác nhận hạn ngạch, tốc độ, mã cơ quan thuế; thêm phương
pháp lợi nhuận và quyết toán; luồng hoàn thuế; màn hình xử lý tay hóa đơn chưa rõ kết quả.

## 4. Bản đồ thành phần

**Luồng cốt lõi (cần cho demo):** bán hàng → quét hàng đợi → gửi SePay → dò kết quả → ISSUED → trả hàng/điều chỉnh →
tải PDF/XML → đối chiếu quý → tờ khai. Mã nằm trong `backend/app/modules/tax/einvoice/` (`scanner`, `worker`,
`service`, `sepay/`, `files`, `reconciliation`) và `backend/app/modules/tax/service/` (tờ khai).

**Phần vận hành (có sẵn, không bắt buộc cho demo):** mã hóa và xoay khóa (`secrets`), dòng lệnh quản trị (`admin_cli`),
script kiểm tra trước khi triển khai (`scripts/einvoice_precheck.py`), xác minh MST từ hóa đơn đầu tiên
(`taxcode_check`), tạm ngưng theo cửa hàng (`suspension`), runbook và checklist trong `backend/Docs/M11_SEPAY_*`.

**Câu giải thích độ phức tạp:** nhà cung cấp xử lý bất đồng bộ và có thể mất kết quả giữa chừng. Hàng đợi cùng việc
tra cứu trước khi gửi lại là để **không bao giờ phát hành trùng một hóa đơn**.

## 5. Cấu hình chạy demo
Cần: `EINVOICE_PROVIDER=SEPAY`, `EINVOICE_SECRET_KEY` (32 byte, base64), `JWT_SECRET_KEY` (từ 32 ký tự),
`SEPAY_API_KEY`, `SEPAY_WEBHOOK_TOKEN`. `EINVOICE_SEPAY_BASE_URL` để trống hoặc là URL sandbox (nếu đặt thì phải https
ở production). `ENVIRONMENT=production` vẫn cấm `EINVOICE_PROVIDER=MOCK`.

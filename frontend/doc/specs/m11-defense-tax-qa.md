# M11 — Phản biện phần thuế (câu hỏi hội đồng và cách trả lời)

Ngày soạn: 19/12/2026. Nguồn: Nghị định 141/2026/NĐ-CP, Nghị định 68/2026/NĐ-CP (bản ký số), `m11-spec.md` v2.9, `m11-accountant-questions.md`, code engine thuế.

Nhãn nguồn dùng trong tài liệu:
- **[Văn bản]**: có điều luật cụ thể.
- **[Thiết kế]**: quyết định của nhóm, không phải quy định.
- **[Chưa có]**: chưa có văn bản hướng dẫn.

Phạm vi: tính thuế theo tỷ lệ trên doanh thu. Phương pháp lợi nhuận và giảm 20% mức tỷ lệ VAT nằm ngoài phạm vi.

---

## A. Ngưỡng và cách tính

### A1. Vì sao doanh thu đến đúng 1 tỷ không nộp thuế, hơn 1 đồng thì nộp cả khoản?
- **[Văn bản]** Nghị định 141 Điều 1 sửa mốc "500 triệu đồng" thành "01 tỷ đồng" trong Nghị định 68 Điều 3, 4 và các điều liên quan. Doanh thu từ 1 tỷ trở xuống được miễn; vượt thì VAT tính trên toàn bộ doanh thu.
- **Code:** so sánh `> 1 tỷ`. Ví dụ: 1.000.000.001 đồng thì VAT là 10.000.000 đồng; đúng 1.000.000.000 đồng thì 0.
- **Bằng chứng:** test engine biên 1 tỷ và 1 tỷ + 1 đồng.

### A2. Vì sao TNCN chỉ tính trên phần vượt 1 tỷ còn VAT tính trên toàn bộ?
- Cách tính đã chốt trong spec M11 theo Nghị định 68 và có ví dụ số trong test engine. Khi trả lời, đưa ví dụ số thay vì giải thích chung.

### A3. Vượt 3 tỷ giữa năm thì làm gì?
- **[Văn bản]** Nghị định 68 Điều 4 khoản 5 điểm d: hộ đang theo phương pháp doanh thu mà cuối năm thực tế trên 3 tỷ thì **từ năm tiếp theo** mới phải chuyển sang lợi nhuận.
- **Code:** engine tính mọi quý. Mã `OVER_PCT_MAX` chỉ là cảnh báo. Chỉ khi cuối năm vẫn trên 3 tỷ thì năm sau bị chặn.
- **Ví dụ đã chạy trên máy thật:** lũy kế 3,3 tỷ, 4,4 tỷ rồi 2,75 tỷ sau khi trả hàng; cả 4 quý có số, không bị chặn.
- **Lịch sử:** bản cũ của spec chặn từ quý vượt 3 tỷ. Đã sửa ở v2.9 sau khi đọc nguyên văn điều khoản.

### A4. Năm trước trên 3 tỷ mà năm nay dưới 1 tỷ thì sao?
- **[Chưa có]** Không văn bản nào nói đến.
- **Hệ thống:** chặn xuất tờ khai năm nay vì doanh thu năm trước trên 3 tỷ (phương pháp lợi nhuận ngoài phạm vi).
- **Cách nói:** đã nêu thành câu hỏi gửi kế toán, không tự suy diễn.

### A5. Vì sao không làm phương pháp lợi nhuận?
- **[Thiết kế]** Quyết định 51 của chủ dự án: chỉ làm theo doanh thu. Engine lợi nhuận vẫn còn trong code, có cờ `TAX_PROFIT_METHOD_ENABLED` mặc định tắt.

---

## B. Trả hàng và quý âm

### B1. Trả hàng có tính vào doanh thu không?
- **[Văn bản]** Nghị định 68 Điều 5 khoản 1: doanh thu không gồm chiết khấu thương mại, giảm giá hàng bán và giá trị hàng bán bị trả lại.
- Hệ quả: trả hàng làm lũy kế giảm; thuế quý có thể âm.

### B2. Trả hàng trừ vào quý nào?
- **[Chưa có]** Không văn bản nào quy định.
- **[Thiết kế]** Trừ vào quý phát sinh trả hàng. Nhờ vậy thuế quý = lũy kế trừ lũy kế quý trước, và tổng các quý luôn bằng lũy kế cuối năm.

### B3. Quý âm thì nộp thế nào? Có tự bù trừ sang quý sau không?
- **[Văn bản]** Nghị định 68 Điều 12 khoản 2 đến 5: tiền thuế nộp thừa được bù trừ, hoàn trả, hoặc hoàn trả kiêm bù trừ theo luật quản lý thuế.
- **[Thiết kế]** App chỉ xuất tờ khai. Người dùng chọn hoàn trả hoặc bù trừ ở mục E của mẫu 01/TKN-CNKD (`overpaid_action=refund|offset`). Việc bù trừ thực tế là của cơ quan thuế.
- Tờ khai quý ghi đúng số âm, không ép về 0.

### B4. Đã nộp ở quý 3 (lũy kế 1,05 tỷ, VAT 10,5 triệu), quý 4 trả hàng còn 950 triệu?
- **[Văn bản]** Nghị định 141 Điều 4 khoản 1 (chuyển tiếp): hộ tự xác định doanh thu năm không quá 1 tỷ mà đã kê khai nộp thuế thì xử lý tiền thuế đã nộp theo Điều 12 Nghị định 68.
- Kết quả: VAT quý 4 là −10,5 triệu; có cảnh báo `REVENUE_BACK_UNDER_EXEMPT`.
- **[Chưa có]** Quý đó có phải nộp tờ khai hay không chưa có hướng dẫn chính thức. Chữ cảnh báo trong app khuyên hỏi chi cục thuế, dùng giọng gợi ý.

### B5. Quý 1 nộp, quý 2 âm, quý 3 nộp, quý 4 âm thì sao?
- Mỗi quý là hiệu hai lũy kế liên tiếp nên các quý bù nhau tự nhiên. Đã chạy 13 kịch bản như vậy trên engine; tổng các quý luôn bằng lũy kế cuối năm.
- Cảnh báo ngưỡng chỉ hiện lần đầu trong năm (chủ ý, tránh nhắc lặp). Các quý âm vẫn có cảnh báo riêng.

### B6. Lũy kế âm thì tính thuế thế nào?
- Thuế bằng 0 và có cảnh báo `NEGATIVE_NET_REVENUE`.

---

## C. Hồ sơ và tờ khai

### C1. Vì sao mẫu app xuất khác mẫu nhà nước?
- Mở file xuất cạnh mẫu gốc 01/CNKD và 01/TKN-CNKD để đối chiếu từng mục. Đã giữ đủ mục theo mẫu; mục E (nộp thừa) điền khi có số âm.
- **Còn thiếu:** mẫu 01/BK-STK (thông báo tài khoản ngân hàng). Nói rõ là chưa làm, không tự nhận đủ bộ hồ sơ.

### C2. Khóa phương pháp 2 năm có áp cho hộ bị buộc không?
- **[Văn bản]** Nghị định 68 Điều 4 khoản 5 điểm d: hộ "đang áp dụng" phương pháp lợi nhuận phải ổn định 02 năm liên tục kể từ năm đầu tiên áp dụng; điều khoản không tách hộ bị buộc với hộ tự chọn.
- **[Thiết kế]** App chỉ khóa hộ tự chọn (`CHOSEN`).
- Hiện không ảnh hưởng đầu ra vì phương pháp lợi nhuận đang tắt. Đã nêu thành câu hỏi kế toán 3.2.
- Đừng nói "pháp luật không bắt giữ 2 năm"; nói đúng là "văn bản không phân biệt, ta chọn cách hiểu hẹp và đã ghi để kế toán xác nhận".

### C3. Doanh thu năm trước lấy từ đâu?
- Lấy số lớn hơn giữa dữ liệu hệ thống và số nhập tay (chủ dự án duyệt 17/11/2026). Sang năm 2027, ô này tự điền từ dữ liệu năm 2026.
- Nhập 3 tỷ tay thì hồ sơ năm sau bị coi là doanh thu năm trước trên 3 tỷ và chặn xuất tờ khai.

### C4. Có thể nhập sai doanh thu năm trước để né chặn không?
- Dùng số lớn hơn giữa hệ thống và nhập tay, nên nhập thấp hơn dữ liệu thật không có tác dụng.

---

## D. Hóa đơn điện tử liên quan nghĩa vụ thuế

### D1. Khi nào hộ bắt buộc dùng hóa đơn điện tử?
- **[Văn bản]** Nghị định 141 Điều 1 khoản 2 (viết lại khoản 5 Điều 8 Nghị định 68): năm trước trên 1 tỷ thì bắt buộc từ đầu năm; năm trước chưa trên 1 tỷ mà năm tính thuế vượt 1 tỷ thì đăng ký trong 30 ngày kể từ ngày cuối cùng của kỳ tính thuế có lũy kế vượt.
- **Code:** `service/obligations.py` dùng `> 1 tỷ`, hạn bằng ngày cuối quý cộng 30 ngày. Khớp văn bản.
- Hộ đã bị tính bắt buộc thì không tự gỡ khi trả hàng kéo lũy kế xuống lại (cách đọc an toàn, chưa có văn bản riêng).

### D2. Doanh thu từ hóa đơn bán trước khi đăng ký hóa đơn điện tử xử lý ra sao?
- Chỉ các đơn từ mốc phát hành mới vào danh sách thiếu hóa đơn. Đơn trước đó hiện thành dòng "trước khi đăng ký" và không bị tính là sót.

---

## E. Câu hỏi oái oăm khác nên chuẩn bị

| Câu hỏi | Trả lời ngắn |
|---|---|
| Thuế trên màn hình là số chính thức? | Không. Là số ước tính; số chính thức là số trên tờ khai ("Số ước tính, số chính thức là số trên tờ khai" hiện ngay trong app). |
| Đơn bị hủy sau khi đã chốt tờ khai quý? | Số trong tờ khai đã chốt không đổi; thay đổi sau đó vào quý hiện tại như trả hàng. Kiểm tra lại cơ chế khóa kỳ trước khi nói chắc. |
| Sao không chặn khi quý âm? | Chặn sẽ buộc hộ không kê khai được khoản nộp thừa hợp pháp. Nghị định 68 Điều 12 cho phép xử lý nộp thừa. |
| Cảnh báo chỉ hiện một lần có bỏ sót không? | Cảnh báo ngưỡng hiện lần đầu; số liệu từng quý luôn hiển thị đầy đủ và các quý âm có cảnh báo riêng. |
| Dữ liệu thuế có sai khi mất mạng? | Mọi số tính ở backend từ đơn đã đồng bộ; app chỉ hiển thị. Tính lại khi đọc, không lưu số trung gian. |
| Tại sao lấy thuế suất 1%/0,5%... ở đâu? | Bảng tham số `hkd_2026_v1.py` có nguồn điều khoản cho từng tham số (cột nguồn), có thể thay phiên bản khi luật đổi. |

---

## F. Điều cần nói thẳng khi bị hỏi

1. Hàng trả lại trừ vào quý nào: chưa có văn bản, là quyết định thiết kế.
2. Hộ bị buộc có khóa 2 năm không: văn bản không phân biệt; app chọn cách hiểu hẹp; đã gửi kế toán.
3. Năm trước trên 3 tỷ, năm nay dưới 1 tỷ: chưa có văn bản; app chặn.
4. Quý âm có phải nộp tờ khai không: chưa có hướng dẫn chính thức; app chỉ cảnh báo.
5. Chưa xuất mẫu 01/BK-STK.
6. Phương pháp lợi nhuận và giảm 20% mức tỷ lệ VAT nằm ngoài phạm vi.

## G. Việc kiểm tra còn lại trước bảo vệ

- Chạy lại toàn bộ `tests/tax` (khoảng 45 phút). Sau lần sửa cuối mới chạy lại engine (443 test đạt) và các file dịch vụ bị ảnh hưởng (252 test đạt).
- Kiểm tra các tờ khai đã lưu cũ (trước đây bị coi là ngoài phạm vi): bản xem trước có thể ra số khác.

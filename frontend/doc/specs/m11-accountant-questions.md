# M11 — Câu hỏi xác nhận nghiệp vụ gửi kế toán

- Phiên bản: 1.0 (19/11/2026), BA soạn từ `m11-spec.md` v2.8 (mục 0, 2, 3, 6, 8, 11, 16) và `adr-m11-0001-tinh-thue-hkd.md`.
- Phạm vi hệ thống hiện tại: mỗi cửa hàng là một hộ kinh doanh; chỉ ngành phân phối, cung cấp hàng hóa (VAT 1%, TNCN 0,5%); chỉ tính TNCN theo doanh thu (`REVENUE_PERCENT`); phương pháp lợi nhuận hoãn (spec mục 16 điểm 51); kỳ khai là quý.
- Cách trả lời: ghi vào ô "Trả lời của kế toán" của từng câu. Chọn phương án (A/B/C) hoặc Có/Không, nếu có văn bản căn cứ thì ghi số hiệu, điều, khoản.
- Giải thích thẻ nguồn trong spec: **[N]** đã đọc nguyên văn văn bản gốc; **[U]** trích do người dùng cung cấp; **[S]** nguồn thứ cấp, **chưa có văn bản**; **[D]** suy ra của nhóm thiết kế, **chưa có văn bản**; **[A]** giả định thiết kế, **không có văn bản quy định**. Câu nào dựa trên [S]/[A]/[D] đều ghi rõ ở dòng "Căn cứ".
- Mọi ví dụ số dùng ngành phân phối, VAT 1%, TNCN 0,5%, không hàng trả lại (trừ khi nêu khác). Các số ở ví dụ là số hệ thống đang tính, không phải kết luận pháp lý.

## Tổng hợp

| Mức | Ý nghĩa | Câu |
|---|---|---|
| A (cao) | Ảnh hưởng số thuế hoặc loại tờ khai hộ phải nộp; cần trả lời trước khi dùng thật | 1.1, 1.2, 2.1, 2.2, 4.1, 4.2, 5.1, 5.2, 6.1, 6.2, 6.3, 7.1, 7.2 (13 câu) |
| B (trung bình) | Ảnh hưởng cách hướng dẫn, cảnh báo hoặc tính năng tắt mặc định | 3.1, 3.2, 3.3, 4.3, 4.4, 4.5, 5.3, 5.4, 6.4, 7.3, 7.4, 7.5, 7.6, 7.7 (14 câu) |
| C (hoãn) | Chỉ cần khi bật lại phương pháp lợi nhuận | 8.1 (Q-K), 8.2 (Q-M), 8.3 (Q-N), 8.4, 8.5, 8.6 (6 câu) |

Tổng: 33 câu. Nhóm 9 (9 câu bổ sung về NĐ 254/2026 và TT 91/2026, mức B, nguồn [S]) nằm cuối tài liệu, trước phụ lục.

---

## Nhóm 1. Hộ tính TNCN theo doanh thu có phải quyết toán năm không

### Câu 1.1 (A) Quyết toán TNCN năm của hộ theo % doanh thu

- **Bối cảnh:** Hộ doanh thu trên 1 đến 3 tỷ mặc định tính TNCN theo % doanh thu.
- **Hệ thống đang làm:** Chỉ tạo tờ khai quý (mẫu 01/CNKD) và, cho hộ doanh thu năm ≤ 1 tỷ, thông báo doanh thu năm (mẫu 01/TKN-CNKD). Tờ khai quyết toán năm (mẫu 02/CNKD-TNCN-QTT) bị chặn hoàn toàn khi cờ `TAX_PROFIT_METHOD_ENABLED` tắt (mã `TAX_PROFIT_METHOD_UNSUPPORTED`). Nghĩa là hệ thống coi hộ theo % **không** quyết toán năm.
- **Ví dụ:** Hộ có doanh thu năm 2 tỷ, TNCN theo % = 0,5% × (2 tỷ − 1 tỷ) = 5.000.000, đã nộp đủ qua 4 tờ khai quý (Q3 2.500.000, Q4 2.500.000). Hệ thống không lập thêm tờ khai nào cho năm.
- **Căn cứ:** Spec R9: quyết toán TNCN chậm nhất 31/3 năm sau **theo lợi nhuận** [N: ND68 Điều 8]. Spec không có văn bản nào nói rõ hộ theo % có hay không có quyết toán năm; việc coi là không quyết toán là suy ra từ R9 và chưa có văn bản xác nhận.
- **Phương án:** A) Hộ theo % không quyết toán năm. B) Hộ theo % phải quyết toán năm, hạn 31/3 (cần thêm tờ khai). C) Chỉ quyết toán khi hộ có yêu cầu hoàn thuế hoặc nộp thừa.
- **Câu hỏi:** Chọn A, B hay C? Nếu B hoặc C, dùng mẫu nào và hạn nào?
- **Hệ quả nếu khác A:** Hệ thống thiếu một loại tờ khai; phải mở lại mẫu 02 cho phương pháp %, có thể chặn người dùng khỏi nghĩa vụ phải làm.

Trả lời của kế toán:

&nbsp;

### Câu 1.2 (A) Hộ trên 1 tỷ có phải nộp thông báo doanh thu năm không

- **Bối cảnh:** Mẫu 01/TKN-CNKD là thông báo doanh thu năm, hạn 31/01 năm sau [N: ND68 Điều 8].
- **Hệ thống đang làm:** Chỉ lập 01/TKN-CNKD khi doanh thu năm ≤ 1 tỷ (ca A). Hộ trên 1 tỷ chỉ có 4 tờ khai quý.
- **Ví dụ:** Doanh thu năm 1.000.000.000 đồng: lập 01/TKN-CNKD, VAT 0, TNCN 0. Doanh thu năm 1.000.000.001 đồng: không lập 01/TKN-CNKD, chỉ có tờ khai quý.
- **Phương án:** A) Đúng như hệ thống. B) Hộ trên 1 tỷ cũng nộp 01/TKN-CNKD (ví dụ cho các quý chưa vượt mốc). C) Khác (ghi rõ).
- **Câu hỏi:** Chọn A, B hay C? Với hộ vượt mốc giữa năm (ví dụ Q1, Q2 dưới 1 tỷ, Q3 vượt), các quý Q1, Q2 có tờ khai riêng không?
- **Hệ quả nếu khác A:** Thiếu hoặc thừa tờ khai; hộ có thể bị phạt chậm nộp tờ khai.

Trả lời của kế toán:

&nbsp;

---

## Nhóm 2. Doanh thu trên 3 tỷ (ngoài phạm vi hệ thống)

### Câu 2.1 (A) Hộ có doanh thu năm trước trên 3 tỷ

- **Bối cảnh:** Doanh thu năm trên 3 tỷ bắt buộc dùng phương pháp lợi nhuận, thuế suất 17% (3 đến 50 tỷ) và 20% (trên 50 tỷ) [N: ND68 Điều 4.5; L109 Điều 7]. Hệ thống đã chốt không hỗ trợ.
- **Hệ thống đang làm:** Khi doanh thu năm trước > 3 tỷ, hồ sơ trả `scope_status = OUT_OF_SCOPE`, `scope_reason = FORCED_OVER_3B`; xem trước, tạo nháp, chốt, bổ sung tờ khai đều bị chặn với mã `TAX_OUT_OF_SCOPE`. Hệ thống không tự chuyển sang lợi nhuận và không tính thuế.
- **Ví dụ:** Doanh thu năm 2026 là 3.000.000.000 đồng thì năm 2027 vẫn tính theo %. Doanh thu năm 2026 là 3.000.000.001 đồng thì năm 2027 bị chặn, không có số thuế nào hiển thị.
- **Phương án hướng dẫn người dùng:** A) Hiển thị cảnh báo "ngoài phạm vi, hãy dùng phần mềm kế toán hoặc nhờ kế toán lập tờ khai theo phương pháp lợi nhuận", vẫn cho xem doanh thu và xuất sổ doanh thu. B) Như A, nhưng cho xem số thuế theo % ở dạng "tham khảo, không dùng để nộp". C) Cách khác (ghi rõ).
- **Câu hỏi:** Chọn A, B hay C? Có câu chữ hoặc bước cụ thể nào kế toán muốn app nhắc hộ (ví dụ hạn đăng ký phương pháp, hồ sơ cần chuẩn bị)?
- **Hệ quả nếu chọn B:** Có rủi ro hộ nộp sai số theo %; nếu chọn A: hộ không có số tham khảo nào từ app.

Trả lời của kế toán:

&nbsp;

### Câu 2.2 (A) Năm đang theo % mà doanh thu vượt 3 tỷ giữa năm

- **Bối cảnh:** Spec R4: đang theo % mà doanh thu thực tế năm vượt 3 tỷ thì năm **sau** phải chuyển sang lợi nhuận [N: ND68 Điều 4.5].
- **Hệ thống đang làm:** Quý nào lũy kế > 3 tỷ thì quý đó và các quý sau trong năm không tính (ngoài phạm vi); các quý trước giữ nguyên số đã tính (spec mục 16 điểm 16). Đây là quyết định thiết kế của chủ dự án.
- **Ví dụ:** Lũy kế Q1 1 tỷ, Q2 2 tỷ, Q3 3,2 tỷ, Q4 4 tỷ. Hệ thống tính Q1, Q2 (VAT Q2 = 1% × 2 tỷ = 20.000.000 lũy kế) và chặn Q3, Q4. Biên: lũy kế đúng 3.000.000.000 vẫn tính, 3.000.000.001 bị chặn.
- **Phương án:** A) Năm đó vẫn tính theo % cho cả 4 quý (kể cả phần trên 3 tỷ), năm sau mới ép lợi nhuận, đúng chữ R4. B) Như hệ thống: chặn từ quý vượt. C) Khác.
- **Câu hỏi:** Chọn A, B hay C? Với phần doanh thu trên 3 tỷ trong năm, VAT 1% vẫn tính trên toàn bộ doanh thu chứ?
- **Hệ quả nếu chọn A:** Phải bỏ chặn từ quý vượt 3 tỷ, tính tiếp VAT và TNCN theo % đến hết năm.

Trả lời của kế toán:

&nbsp;

---

## Nhóm 3. Khóa 2 năm phương pháp lợi nhuận khi đổi về doanh thu

Ghi chú: hệ thống hiện chặn chọn phương pháp lợi nhuận (cờ tắt). Nhóm này chỉ ảnh hưởng hộ đã chọn lợi nhuận trước đây hoặc khi bật lại tính năng.

### Câu 3.1 (B) Cách đếm 2 năm

- **Bối cảnh:** Đã chọn lợi nhuận thì phải giữ ổn định 2 năm liên tiếp tính từ năm đầu chọn [N: ND68 Điều 4.5, theo R4].
- **Hệ thống đang làm:** `method_locked_until_year = năm chọn + 1`. Không cho đổi về % nếu `method_locked_until_year ≥ năm tính thuế`.
- **Ví dụ:** Chọn lợi nhuận cho năm 2026 thì khóa đến hết 2027; năm 2028 được đổi về %. Chọn cho năm 2027 thì khóa đến hết 2028. Đổi về % cho năm 2027 bị từ chối (2027 ≥ 2027).
- **Phương án:** A) Đúng như hệ thống (năm chọn và năm kế tiếp). B) Hai năm kể từ ngày chọn (không theo năm dương lịch). C) Khác.
- **Câu hỏi:** Chọn A, B hay C? Hạn chót để chọn hoặc đổi phương pháp cho năm Y là ngày nào (spec không ghi hạn)?
- **Hệ quả nếu khác A:** Sai năm cho phép đổi phương pháp.

Trả lời của kế toán:

&nbsp;

### Câu 3.2 (B) Hộ bị ép lợi nhuận do doanh thu năm trước > 3 tỷ có bị khóa 2 năm không

- **Bối cảnh:** Phương pháp lợi nhuận bắt buộc khi doanh thu năm trước > 3 tỷ. Nguyên văn ND68 Điều 4 khoản 5 điểm d yêu cầu hộ "đang áp dụng" phương pháp lợi nhuận ổn định 02 năm liên tục kể từ năm đầu tiên áp dụng, và không tách riêng hộ bị buộc với hộ tự chọn. Vì vậy cách đọc "hộ bị buộc cũng bị khóa 2 năm" (phương án B) có cơ sở văn bản, còn cách hệ thống đang làm (phương án A) là quyết định thiết kế.
- **Hệ thống đang làm [A/D]:** Khóa 2 năm chỉ áp cho lựa chọn tự nguyện (`CHOSEN`), không áp cho bắt buộc (`FORCED_OVER_3B`). Hồ sơ bắt buộc tự gỡ khi doanh thu năm trước được sửa xuống ≤ 3 tỷ (spec mục 16 điểm 20, quyết định điều phối viên; chưa có văn bản).
- **Ví dụ:** Doanh thu 2026 là 3,5 tỷ nên 2027 bắt buộc lợi nhuận. Doanh thu 2027 là 2,8 tỷ nên 2028 hệ thống cho quay về %, không đòi giữ lợi nhuận đủ 2 năm.
- **Phương án:** A) Đúng như hệ thống. B) Hộ bắt buộc cũng phải giữ lợi nhuận tối thiểu 2 năm. C) Khác.
- **Câu hỏi:** Chọn A, B hay C?
- **Hệ quả nếu chọn B:** Hộ quay về % quá sớm có thể bị tính sai phương pháp.
- **Lưu ý phản biện:** Phương pháp lợi nhuận hiện đang tắt (`TAX_PROFIT_METHOD_ENABLED=false`) và hộ có doanh thu năm trước > 3 tỷ bị chặn xuất tờ khai, nên chênh lệch giữa A và B chưa ảnh hưởng đến đầu ra của ứng dụng.

Trả lời của kế toán:

&nbsp;

### Câu 3.3 (B) Đổi về doanh thu sau khi doanh thu năm ≤ 1 tỷ

- **Bối cảnh:** Hộ chọn lợi nhuận nhưng doanh thu cả năm ≤ 1 tỷ thì VAT và TNCN bằng 0 (spec 3.6.3 [N: R1]).
- **Hệ thống đang làm:** Vẫn tính là đã chọn lợi nhuận và khóa 2 năm như thường.
- **Ví dụ:** Chọn lợi nhuận 2026, doanh thu 2026 là 800.000.000 đồng, 2027 muốn đổi về %: hệ thống từ chối nếu khóa còn hiệu lực.
- **Câu hỏi (Có/Không):** Năm doanh thu ≤ 1 tỷ có được tính vào 2 năm khóa không?
- **Hệ quả nếu "Không":** Hệ thống phải bỏ qua khóa với các năm doanh thu ≤ 1 tỷ.

Trả lời của kế toán:

&nbsp;

---

## Nhóm 4. Giảm 30% TNCN (ND398) và giảm 20% VAT (ND174)

### Câu 4.1 (A) Điều kiện giảm 30% TNCN

- **Bối cảnh:** Giảm 30% thuế TNCN kỳ 2026 và 2027 cho cá nhân cư trú có doanh thu năm ≤ 10 tỷ, hiệu lực 29/10/2026 [N: ND398, bản đăng cổng Chính phủ].
- **Hệ thống đang làm:** Cờ `PIT_REDUCTION_30` mặc định bật cho hồ sơ; áp cho mọi hộ trong phạm vi (đều ≤ 3 tỷ), không hỏi thêm điều kiện cư trú. Kỳ đã khai trước 29/10/2026 mà chưa giảm: hệ thống áp giảm vào số lũy kế (không có cơ chế riêng "đề nghị giảm khi quyết toán").
- **Ví dụ (ca B):** TNCN lũy kế Q3 2.500.000 thì sau giảm 1.750.000 (2.500.000 × 0,7); Q4 lũy kế 5.000.000 thì sau giảm 3.500.000, số quý Q4 = 1.750.000.
- **Câu hỏi:** (a) Hộ bán lẻ cần điều kiện nào ngoài "cá nhân cư trú, doanh thu ≤ 10 tỷ, kỳ 2026–2027"? (b) Q1, Q2 năm 2026 đã nộp trước 29/10/2026 không giảm thì giảm bù ở quý nào, bằng cách nào? (c) Hộ phải làm thủ tục đăng ký giảm hay giảm tự động theo tờ khai?
- **Hệ quả nếu khác:** Số TNCN phải nộp từng quý lệch; hộ có thể nộp thừa hoặc thiếu.

Trả lời của kế toán:

&nbsp;

### Câu 4.2 (A) Cách ghi giảm 30% trên tờ khai

- **Bối cảnh:** Nguyên văn ND398 (theo spec 3.7): hộ kê khai giảm trên **Mẫu số 01 nộp kèm tờ khai** từng kỳ.
- **Hệ thống đang làm:** Tính số giảm trong engine và hiển thị `pit_reduction_amount`; trên file Excel đối chiếu 01/CNKD chưa có chỗ ghi giảm 30% vì mẫu 01/CNKD (TT50) không có chỉ tiêu này (theo `m11-forms.md`, chưa đối chiếu PDF gốc). Mẫu 02 chính thức cũng không có dòng giảm 30%; hệ thống dùng dòng nội bộ `[13a]`.
- **Ví dụ:** Q3 TNCN trước giảm 2.500.000, số giảm 750.000, số phải nộp 1.750.000. Hệ thống ghi 2.500.000 ở cột "Số thuế phải nộp" hay 1.750.000?
- **Phương án:** A) Cột "Số thuế phải nộp" của 01/CNKD ghi số **trước** giảm; số giảm ghi ở Mẫu số 01 kèm theo. B) Cột này ghi số **sau** giảm. C) Khác.
- **Câu hỏi:** Chọn A, B hay C? "Mẫu số 01" kèm theo là mẫu nào, hệ thống cần xuất thêm file đó không?
- **Hệ quả nếu khác:** File Excel đối chiếu lệch với số hộ nộp trên cổng thuế.

Trả lời của kế toán:

&nbsp;

### Câu 4.3 (B) Giảm 20% VAT (ND174): điều kiện hàng và hộ

- **Bối cảnh:** ND174 (hiệu lực 01/7/2025 đến 31/12/2026): giảm 20% mức tỷ lệ % để tính VAT cho hộ theo phương pháp %; hàng đang chịu thuế suất 10% và không thuộc nhóm loại trừ [N: ND174 Điều 1, Điều 2]. Phụ lục I, II **chưa đọc nguyên văn** (nằm trong OCR, chưa phân tích).
- **Hệ thống đang làm:** Cờ `vat_reduction_enabled` **tắt**, chỉ bật ở môi trường thật sau khi kế toán xác nhận (spec mục 16 điểm 36). Khi bật: VAT = tỷ lệ × 0,8 cho dòng hàng đã đánh dấu đủ điều kiện, trên hóa đơn điện tử đã ISSUED có ghi chú giảm.
- **Ví dụ:** Lũy kế Q3 1,5 tỷ, toàn bộ hàng đủ điều kiện: VAT 1% = 15.000.000, sau giảm 0,8% = 12.000.000. Nếu chỉ 400 triệu đủ điều kiện: 1.100.000.000 × 1% + 400.000.000 × 0,8% = 11.000.000 + 3.200.000 = 14.200.000.
- **Câu hỏi:** (a) Hộ bán lẻ hàng hóa theo tỷ lệ 1% có được giảm không, và "hàng đang chịu thuế suất 10%" xác định theo từng mặt hàng thế nào? (b) Nước giải khát có đường > 5g/100ml bị loại trừ giảm VAT từ 2026 (nhãn OCR, chưa đối chiếu nguyên văn): đúng không? (c) Có danh mục chính thức nào kế toán dùng để đối chiếu từng sản phẩm?
- **Hệ quả nếu sai:** Giảm sai số VAT; cờ tự vô hiệu sau 31/12/2026.

Trả lời của kế toán:

&nbsp;

### Câu 4.4 (B) Giảm 20% VAT có phụ thuộc hóa đơn điện tử đã đăng ký không

- **Bối cảnh:** Spec 3.4 yêu cầu hóa đơn ghi chú giảm thuế theo Nghị quyết 204/2025/QH15 [N: ND174 Điều 1.3.b].
- **Hệ thống đang làm:** Chỉ dòng hàng trên hóa đơn có hóa đơn điện tử ISSUED **và** `vat_reduction_noted = true` mới được nhân 0,8. Hóa đơn bán trước khi đăng ký hóa đơn điện tử không có bản ghi, nên không được giảm.
- **Ví dụ:** Hộ đăng ký hóa đơn điện tử ngày 20/10; hóa đơn bán ngày 10/10 trị giá 100.000.000 đồng không được giảm 20%: VAT 1.000.000 thay vì 800.000.
- **Câu hỏi (Có/Không):** (a) Hóa đơn bán trước ngày đăng ký (không có hóa đơn điện tử) có được giảm 20% không? (b) Hộ trên 1 tỷ đã đăng ký nhưng một hóa đơn bị lỗi gửi (trạng thái FAILED) thì phần đó có được giảm không?
- **Hệ quả nếu "Có":** Phải bỏ điều kiện "hóa đơn điện tử ISSUED" cho phần giảm; số VAT giảm nhiều hơn hiện tại.

Trả lời của kế toán:

&nbsp;

### Câu 4.5 (B) Cách ghi giảm 20% VAT trên tờ khai (doanh thu gốc hay sau giảm)

- **Bối cảnh:** Spec 3.4 gốc yêu cầu doanh thu là số sau giảm; spec mục 16 điểm 17, 36 thắng: **không** đổi doanh thu, chỉ nhân 0,8 vào VAT.
- **Hệ thống đang làm:** Cột "Tổng doanh thu" ghi đủ; cột "Số thuế phải nộp" ghi số đã giảm.
- **Ví dụ:** Doanh thu Q3 lũy kế 1,5 tỷ đều đủ điều kiện: tổng doanh thu ghi 1.500.000.000; VAT ghi 12.000.000 (không phải 15.000.000).
- **Câu hỏi:** Cách ghi này có đúng với tờ khai thật không? Nếu không, doanh thu ghi thế nào (ví dụ 1.500.000.000 × 0,8 = 1.200.000.000)?
- **Hệ quả nếu khác:** Phải đổi cách tính doanh thu ở 3.3, ảnh hưởng cả ngưỡng 1 tỷ và TNCN.

Trả lời của kế toán:

&nbsp;

---

## Nhóm 5. Mã chỉ tiêu mẫu 01/CNKD

Căn cứ chung: nội dung biểu mẫu trong `m11-forms.md` đọc bằng OCR, phần lớn ghi "cần đối chiếu PDF gốc". Hệ thống chỉ xuất **Excel đối chiếu**, không xuất XML nộp thuế. Đề nghị kế toán gửi kèm **mẫu 01/CNKD đã điền thật** (hoặc bản PDF TT50) nếu có.

### Câu 5.1 (A) Quý vượt mốc 1 tỷ: cột doanh thu là số quý hay lũy kế

- **Bối cảnh:** Chưa có văn bản hay ví dụ cho biết ở quý vượt mốc, cột doanh thu là doanh thu của quý hay lũy kế (`m11-forms.md` L6; TT50 tr.14 đến 15). Spec dùng số lũy kế rồi lấy hiệu giữa các quý [A].
- **Hệ thống đang làm:** Tờ khai quý ghi doanh thu **của quý** (hiệu hai lũy kế) và thuế **của quý**; VAT quý vượt mốc tính trên toàn bộ doanh thu từ đầu năm.
- **Ví dụ (ca B):** Q2 lũy kế 900 triệu; Q3 lũy kế 1,5 tỷ (doanh thu Q3 = 600 triệu). VAT Q3 = 1% × 1,5 tỷ − 0 = 15.000.000, trong khi doanh thu ghi trên tờ khai Q3 là 600.000.000 hay 1.500.000.000?
- **Phương án:** A) Doanh thu ghi là của quý (600 triệu), VAT ghi 15.000.000. B) Doanh thu ghi là lũy kế (1,5 tỷ). C) Khác.
- **Câu hỏi:** Chọn A, B hay C? Nếu A, số thuế 15.000.000 không bằng 1% × 600 triệu: kế toán ghi giải thích ở đâu trên tờ khai?
- **Hệ quả nếu khác A:** Cột doanh thu và thuế ở tờ khai quý vượt mốc không khớp với cách hộ nộp thật.

Trả lời của kế toán:

&nbsp;

### Câu 5.2 (A) Chỉ tiêu [14] (khoản trừ 1 tỷ) theo quý hay lũy kế

- **Bối cảnh:** [14] là cột "Doanh thu được trừ để xác định doanh thu tính thuế" (TT50 tr.15, OCR-văn xuôi). Chân trang có dòng "còn được tiếp tục trừ … đồng".
- **Hệ thống đang làm [A]:** Khoản trừ lũy kế = min(1 tỷ, doanh thu lũy kế); khoản trừ quý = hiệu hai lũy kế; số còn lại = 1 tỷ − khoản trừ lũy kế. Chưa có chỗ hiển thị dòng "còn được tiếp tục trừ".
- **Ví dụ (ca B):** Q1 trừ 400.000.000, Q2 trừ 500.000.000 (lũy kế 900.000.000), Q3 trừ 100.000.000 (lũy kế 1.000.000.000), Q4 trừ 0. Dòng "còn được trừ" cuối Q1 là 600.000.000.
- **Câu hỏi:** (a) [14] ở quý N ghi số trừ của riêng quý đó hay lũy kế? (b) Quý chưa vượt mốc 1 tỷ (không có thuế), có phải kê khai [14] không? (c) Dòng "còn được tiếp tục trừ" phải điền số nào?
- **Hệ quả nếu khác:** Tổng doanh thu tính thuế của các quý trong năm lệch; TNCN quý lệch.

Trả lời của kế toán:

&nbsp;

### Câu 5.3 (B) Số cột và mã cột của mục A, mã chỉ tiêu [08] đến [20]

- **Bối cảnh:** OCR đọc được dãy mã cột `[08] [09] [10] [11] [1?] [13] [14] [15] [16] [17]` (mã [12] bị vỡ); số cột TNCN (4 hay 5) chưa chắc.
- **Hệ thống đang làm:** Giả định (suy luận, chưa kiểm chứng): GTGT ở khoảng [09] đến [12] (tổng doanh thu, không chịu thuế, thuế suất 0%, số thuế); TNCN ở khoảng [13] đến [17] (doanh thu chịu thuế, doanh thu được trừ [14], doanh thu tính thuế, số thuế). Hàng tổng [18], miễn [19], còn phải nộp [20] = [18] − [19].
- **Câu hỏi:** Xác nhận bảng mã cột trên (hoặc gửi bảng đúng). Hàng nhóm ngành "Phân phối, cung cấp hàng hóa" mang mã nào (`[08a]`…?).
- **Hệ quả nếu sai:** File Excel đối chiếu đặt số sai cột; kế toán phải nhập lại thủ công.

Trả lời của kế toán:

&nbsp;

### Câu 5.4 (B) Chỉ tiêu [19] số thuế được miễn của 01/CNKD

- **Hệ thống đang làm:** Để 0 hoặc nhập tay; spec chưa có quy tắc miễn cho 01/CNKD. Riêng quyết toán 02 có quy tắc miễn khi số phải nộp ≤ 50.000 đồng.
- **Ví dụ:** Số thuế TNCN quý Q3 sau giảm 30% là 40.000 đồng: hệ thống ghi [19] = 0 và phải nộp 40.000.
- **Câu hỏi (Có/Không):** Quy tắc miễn thuế từ 50.000 đồng trở xuống có áp dụng cho tờ khai quý mẫu 01/CNKD không? Nếu có, áp theo từng quý hay cả năm?
- **Hệ quả nếu "Có":** Phải thêm quy tắc miễn vào tờ khai quý.

Trả lời của kế toán:

&nbsp;

---

## Nhóm 6. Ngưỡng 1 tỷ, quý đầu vượt mốc, tạm nộp

### Câu 6.1 (A) Doanh thu dùng để so với 1 tỷ

- **Bối cảnh:** Mốc 1 tỷ là "doanh thu năm" [N: ND141; ND68 Điều 3, 4]; cách xét lũy kế theo quý để biết quý vượt mốc là suy ra của nhóm thiết kế [D, spec 3.1].
- **Hệ thống đang làm:** Doanh thu lũy kế từ 01/01 = tổng thành tiền các dòng hàng của hóa đơn đã hoàn tất (sau mọi giảm giá, gồm phụ thu, **không** tách VAT ra khỏi giá, không phân biệt đã thu tiền chưa) trừ tiền hàng trả lại tính theo quý trả hàng. Hóa đơn chờ chuyển khoản chưa tính. Điểm thưởng quy đổi được xem là giảm giá (spec 3.3, [A]). So sánh: lũy kế ≤ 1.000.000.000 thì VAT và TNCN bằng 0.
- **Ví dụ:** Lũy kế đúng 1.000.000.000 → VAT 0, TNCN 0. Lũy kế 1.000.000.001 → VAT = 1% × 1.000.000.001 = 10.000.000 (làm tròn), TNCN = 0,5% × 1 = 0 (0,005 làm tròn xuống). Lũy kế 1.000.100.000 → VAT 10.001.000, TNCN 500.
- **Câu hỏi (Có/Không):** (a) Doanh thu so mốc là số **đã gồm** VAT (giá bán ghi trên hóa đơn) như hệ thống? (b) Giá trị hàng trả lại và giảm giá/voucher được trừ khỏi doanh thu so mốc? (c) Điểm thưởng quy đổi trừ vào doanh thu? (d) Đúng 1 tỷ có được miễn?
- **Hệ quả nếu "Không":** Quý vượt mốc bị xác định sai, số thuế quý lệch lớn (VAT áp trên toàn bộ doanh thu).

Trả lời của kế toán:

&nbsp;

### Câu 6.2 (A) Quý đầu tiên vượt mốc: VAT tính trên toàn bộ doanh thu từ đầu năm

- **Bối cảnh:** Hộ khai "kể từ quý phát sinh doanh thu" vượt mốc [N: ND68 Điều 8.1.a, 9.2]; VAT = tỷ lệ % × **toàn bộ** doanh thu, không trừ 1 tỷ [N: ND68 Điều 3; L48 Điều 12.2]. Cách chia số cho từng quý (lũy kế quý này trừ lũy kế quý trước) là [A].
- **Hệ thống đang làm:** Tính ngay quý vượt, trên toàn bộ doanh thu lũy kế; nộp một lần phần bù cho các quý trước.
- **Ví dụ (ca B):** Q1 lũy kế 400 triệu, Q2 900 triệu: VAT 0. Q3 lũy kế 1,5 tỷ: VAT lũy kế 15.000.000, quý Q3 phải nộp 15.000.000 (không phải 1% × 600 triệu = 6.000.000). Q4 lũy kế 2 tỷ: VAT quý 5.000.000, tổng năm 20.000.000.
- **Phương án:** A) Đúng như hệ thống (nộp bù toàn bộ ở quý vượt). B) VAT chỉ tính trên doanh thu từ quý vượt mốc trở đi (Q3 = 6.000.000). C) Khác.
- **Câu hỏi:** Chọn A, B hay C?
- **Hệ quả nếu chọn B:** Số VAT quý vượt mốc thấp hơn 9.000.000 trong ví dụ; phải đổi công thức 3.4.

Trả lời của kế toán:

&nbsp;

### Câu 6.3 (A) TNCN theo % ở quý vượt mốc: khoản trừ 1 tỷ

- **Bối cảnh:** TNCN theo % tính trên phần doanh thu vượt 1 tỷ [N: L109 Điều 7; ND68 Điều 4]; khoản trừ lũy kế và số quý bằng hiệu hai lũy kế là [A, spec 3.5].
- **Hệ thống đang làm:** TNCN lũy kế = 0,5% × (doanh thu lũy kế − 1 tỷ); số quý = hiệu hai lũy kế.
- **Ví dụ (ca B):** Q3 lũy kế 1,5 tỷ: TNCN = 0,5% × 500.000.000 = 2.500.000. Q4 lũy kế 2 tỷ: lũy kế 5.000.000, quý Q4 = 2.500.000. Với giảm 30%: 1.750.000 và 1.750.000.
- **Câu hỏi (Có/Không):** (a) Cách trừ lũy kế này đúng với cách hộ kê khai thật? (b) Hộ có thể chọn dồn khoản trừ 1 tỷ cho các quý sau thay vì trừ ngay từ quý đầu doanh thu vượt không (khoản trừ chỉ áp một lần trong năm)?
- **Hệ quả nếu "Không":** Số TNCN quý lệch; tổng cả năm giữ nguyên nếu chỉ đổi cách chia quý.

Trả lời của kế toán:

&nbsp;

### Câu 6.4 (B) Hàng trả lại làm doanh thu lũy kế rơi xuống dưới 1 tỷ; tạm nộp

- **Bối cảnh:** Hàng trả lại trừ vào **kỳ lập hóa đơn điều chỉnh** (= kỳ trả hàng) [N: TT91 Điều 10.6.đ]. Công thức lũy kế có thể làm VAT quý âm; luật không có quy định riêng [D, spec 3.4].
- **Hệ thống đang làm:** Hiển thị số âm kèm cảnh báo, không làm tròn về 0. Với hộ theo %, hệ thống **không có khái niệm tạm nộp**: số thuế mỗi quý là số phải nộp của quý đó. Tạm nộp chỉ tồn tại với phương pháp lợi nhuận (nhóm 8).
- **Ví dụ:** Lũy kế Q3 1.050.000.000 (VAT lũy kế 10.500.000); Q4 trả hàng 100.000.000 nên lũy kế Q4 là 950.000.000 (≤ 1 tỷ) thì VAT lũy kế 0, VAT quý Q4 = −10.500.000.
- **Câu hỏi:** (a) Số âm này khai thế nào (khai âm, khấu trừ vào kỳ sau, hay làm thủ tục hoàn)? (b) Hộ theo % có phải tạm nộp trong năm ngoài việc nộp theo từng tờ khai quý không?
- **Hệ quả nếu khác:** Hộ nộp thừa không có đường xử lý trong app.

Trả lời của kế toán:

&nbsp;

---

## Nhóm 7. Hóa đơn điện tử

Căn cứ chung: ND254 (hiệu lực 01/7/2026), TT91, ND141 [N]. Hệ thống chỉ có bộ mô phỏng, không kết nối hóa đơn thật.

### Câu 7.1 (A) Hạn đăng ký 30 ngày khi vượt 1 tỷ trong năm

- **Bối cảnh:** Hộ đang ≤ 1 tỷ mà vượt 1 tỷ trong năm phải đăng ký **trong 30 ngày kể từ ngày cuối cùng của kỳ tính thuế** có doanh thu lũy kế vượt [N: ND141 Điều 1]; "kỳ tính thuế" của hộ là quý (R11, [N]).
- **Hệ thống đang làm:** Hạn = ngày cuối quý có lũy kế vượt + 30 ngày. Quá hạn khi hôm nay > hạn (đúng ngày hạn chưa quá hạn). Hiển thị khi đọc, không lưu.
- **Ví dụ:** Vượt 1 tỷ ở Q3 (kết thúc 30/9) → hạn 30/10. Ngày 30/10 chưa quá hạn; 31/10 quá hạn (cảnh báo nghiêm trọng, hiển thị số hóa đơn thiếu).
- **Câu hỏi (Có/Không):** (a) Hạn 30 ngày tính từ ngày cuối quý, đúng không? (b) Hộ vượt 1 tỷ ngay trong tháng đầu của quý có phải đăng ký sớm hơn cuối quý không?
- **Hệ quả nếu "Không":** Hạn cảnh báo sai.

Trả lời của kế toán:

&nbsp;

### Câu 7.2 (A) Hộ dưới/trên 1 tỷ và doanh thu năm trước

- **Bối cảnh:** Hộ doanh thu năm **trên 1 tỷ** phải dùng hóa đơn điện tử có mã hoặc hóa đơn từ máy tính tiền [N: ND254 Điều 6.1.a, c, đ]; hộ không thuộc diện bắt buộc vẫn được đăng ký. ND254 Điều 6.1.đ chỉ ghi "doanh thu năm trên 01 tỷ đồng", **không nói rõ tính theo năm nay hay năm trước** [D].
- **Hệ thống đang làm [D]:** Đầu năm mà `prior_year_revenue` > 1 tỷ thì bắt buộc đăng ký ngay, hạn = ngày đầu năm + 30 ngày (suy luận theo hạn ND141, không có văn bản). Doanh thu năm trước = max(dữ liệu hệ thống, số nhập tay). Nếu trống thì yêu cầu nhập.
- **Ví dụ:** Doanh thu 2026 là 1.200.000.000 đồng thì từ 01/01/2027 hạn đăng ký là 30/01/2027. Doanh thu 2026 là 1.000.000.000 đồng thì 2027 chưa bắt buộc (chỉ bắt buộc khi lũy kế 2027 vượt 1 tỷ).
- **Câu hỏi:** (a) Hộ có doanh thu năm trước trên 1 tỷ có phải dùng hóa đơn điện tử ngay từ 01/01 không? (b) Hạn đăng ký trong trường hợp này là bao lâu? (c) Hộ dưới 1 tỷ nhưng đăng ký tự nguyện: có bị ràng buộc khi sau đó doanh thu giảm không?
- **Hệ quả nếu khác:** Cảnh báo quá hạn sai; hộ bị nhắc đăng ký sớm quá hoặc bị trễ hạn.

Trả lời của kế toán:

&nbsp;

### Câu 7.3 (B) Hóa đơn từ máy tính tiền và hóa đơn điện tử có mã

- **Bối cảnh:** Hộ bán trực tiếp cho người tiêu dùng thuộc nhóm dùng hóa đơn từ máy tính tiền [N: ND254 Điều 6.1.đ, theo R12]; hóa đơn từ máy tính tiền cuối ngày gửi dữ liệu đến cơ quan thuế, không bắt buộc chữ ký số [N: ND254 Điều 15.3, 8.9.b].
- **Hệ thống đang làm:** Mô hình hóa đơn điện tử có mã qua nhà cung cấp (mô phỏng), có hàng đợi thử lại; chưa phân biệt "hóa đơn từ máy tính tiền" và "hóa đơn có mã lập từng lần".
- **Ví dụ:** Mỗi hóa đơn bán lẻ trong ngày vào hàng đợi, gửi lại nếu lỗi; chưa có bước "gửi tổng hợp cuối ngày".
- **Câu hỏi:** (a) Với hộ bán lẻ dùng app POS này, nên chọn loại hóa đơn nào (máy tính tiền hay có mã từng lần)? (b) Có phải gửi dữ liệu cuối ngày hay gửi từng hóa đơn?
- **Hệ quả nếu khác:** Có thể phải đổi cách phát hành hóa đơn khi nối nhà cung cấp thật.

Trả lời của kế toán:

&nbsp;

### Câu 7.4 (B) Điều chỉnh hóa đơn khi khách trả hàng

- **Bối cảnh:** Hàng trả lại: người bán lập **hóa đơn điều chỉnh** (giá trị giảm ghi số âm) [N: TT91 Điều 10.5.c.1, 10.6.e]; có mã thì phải được cơ quan thuế cấp mã. Kỳ kê khai là kỳ phát sinh hóa đơn điều chỉnh [N: TT91 Điều 10.6.đ]. Lập điều chỉnh theo từng lần phát sinh qua Mẫu 06/ĐN-PSĐT [N: TT91 Điều 10.7].
- **Hệ thống đang làm:** Mỗi lần trả hàng có bản ghi điều chỉnh riêng, số tiền = −tổng thành tiền các dòng trả; phiếu trả tổng 0 đồng không tạo điều chỉnh. Hóa đơn gốc vẫn ISSUED; hệ thống đánh dấu "cần điều chỉnh" khi chưa có hóa đơn điều chỉnh.
- **Ví dụ:** Hóa đơn gốc 5.000.000 đồng, khách trả 1.200.000 đồng → hóa đơn điều chỉnh −1.200.000.
- **Câu hỏi (Có/Không):** (a) Trả hàng một phần có lập điều chỉnh cho từng lần trả đúng không? (b) Khi hai bên thỏa thuận người mua lập hóa đơn trả hàng thì app có cần hỗ trợ không? (c) Hóa đơn gốc sai thông tin nhỏ (không sai MST, số tiền, thuế suất, hàng hóa) chỉ cần thông báo Mẫu 04/SS-HĐĐT, không lập lại: đúng không?
- **Hệ quả nếu khác:** Hóa đơn điều chỉnh phát hành sai; doanh thu kê khai lệch với dữ liệu cơ quan thuế.

Trả lời của kế toán:

&nbsp;

### Câu 7.5 (B) Hóa đơn bán trước khi đăng ký hóa đơn điện tử

- **Bối cảnh:** Spec Q5: không có văn bản cho phép hoặc bắt xuất bù; chỉ có ngoại lệ bất khả kháng 3 ngày làm việc [N: ND254 Điều 14].
- **Hệ thống đang làm [D]:** Không tạo bản ghi, không tự xuất bù, chỉ liệt kê ở danh sách "missing".
- **Ví dụ:** Vượt 1 tỷ ngày 15/9, đăng ký ngày 20/10: 300 hóa đơn bán trước 20/10 chỉ hiện ở danh sách thiếu.
- **Câu hỏi:** Số hóa đơn này có phải xuất bù không? Nếu có, bằng cách nào và hạn nào?
- **Hệ quả nếu "Có":** Phải thêm chức năng xuất bù.

Trả lời của kế toán:

&nbsp;

### Câu 7.6 (B) Không chặn bán khi hóa đơn điện tử lỗi

- **Hệ thống đang làm [A]:** Bán tiếp, đưa hóa đơn vào hàng đợi thử lại, cảnh báo "chưa phát hành hóa đơn". Văn bản không quy định việc bán tiếp hay dừng (ND254 Điều 9, 14, 15 [N], không có điều nào về việc này).
- **Ví dụ:** Mất mạng, 20 hóa đơn FAILED, thu ngân vẫn bán; hàng đợi thử lại khi có mạng.
- **Câu hỏi (Có/Không):** Hộ có được bán tiếp khi chưa phát hành được hóa đơn không? Hạn tối đa để phát hành bù là bao lâu?
- **Hệ quả nếu "Không":** Phải chặn bán khi lỗi; ảnh hưởng vận hành.

Trả lời của kế toán:

&nbsp;

### Câu 7.7 (B) Danh tính MST dùng khi đăng ký hóa đơn điện tử

- **Hệ thống đang làm:** Dùng MST đã được nhà cung cấp tiếp nhận; sau đăng ký không đổi được (409 `TAX_CODE_LOCKED`). Chấp nhận "ai đến trước chiếm trước" ở môi trường test; trước khi lên môi trường thật cần xác minh quyền sở hữu MST và luồng giải phóng MST (chưa thiết kế, spec điểm 41).
- **Ví dụ:** Cửa hàng A đã đăng ký MST X thì cửa hàng B đăng ký MST X bị 409 `TAX_CODE_TAKEN`.
- **Câu hỏi:** Khi hộ đổi MST hoặc đổi chủ hộ, quy trình đúng là gì? Có bước xác minh nào kế toán đề xuất?
- **Hệ quả nếu khác:** Hộ đổi thông tin hợp lệ nhưng bị khóa.

Trả lời của kế toán:

&nbsp;

---

## Nhóm 8. Câu hỏi hoãn (chỉ cần khi bật lại phương pháp lợi nhuận)

Trạng thái: **hoãn**, vì cờ `TAX_PROFIT_METHOD_ENABLED` tắt (spec mục 16 điểm 51). Đề nghị kế toán trả lời khi có thời gian, không chặn việc dùng hiện tại.

### Câu 8.1 (C, hoãn) Q-K: Chi phí nhóm A và giá vốn có trừ hai lần không

- **Bối cảnh:** Chi phí nhóm A của phiếu chi M9 (nguyên liệu, vật liệu, hàng hóa) và giá vốn hàng bán cùng cộng vào `[10]`.
- **Hệ thống đang làm:** Cảnh báo `DEDUCTION_OVERLAP_COGS` (không chặn) khi nhóm A của kỳ > 0 **và** giá vốn kỳ > 0. Số `[13]` không đổi.
- **Ví dụ:** Giá vốn năm 2,4 tỷ, phiếu chi nhóm A 100.000.000 → `[10a]` gồm cả hai = 2,5 tỷ, thu nhập tính thuế giảm 100.000.000 và thuế giảm 15.000.000 (15%).
- **Câu hỏi:** Phiếu chi mua hàng nhóm A đã tính trong giá vốn có bị trừ hai lần không? Hộ nên khai nhóm A cho khoản nào (ví dụ mua hàng chưa bán hết, hay không dùng nhóm A)?
- **Hệ quả nếu khác:** Có thể phải chặn chọn nhóm A hoặc tự trừ bớt.

Trả lời của kế toán:

&nbsp;

### Câu 8.2 (C, hoãn) Q-M: Sổ S2d dùng bình quân gia quyền di động

- **Hệ thống đang làm:** Giá xuất là bình quân gia quyền di động của hệ thống, không phải bình quân cả kỳ theo TT152; cột Xuất = Đầu + Nhập − Cuối của các ô đã làm tròn, nên có thể lệch vài đồng so với tổng xuất chính xác.
- **Ví dụ:** Đầu kỳ 10 cái × 10.000 đồng, nhập 10 cái × 12.000 đồng, xuất 5 cái. Di động: giá xuất theo giá bình quân tại lúc xuất. Bình quân cả kỳ: (100.000 + 120.000) / 20 = 11.000 đồng/cái.
- **Câu hỏi (Có/Không):** (a) Dùng bình quân di động có chấp nhận được khi nộp cho cơ quan thuế không? (b) Lệch tối đa vài đồng ở cột Xuất do làm tròn có chấp nhận không?
- **Hệ quả nếu "Không":** Phải đổi cách tính giá xuất ở S2d (và lệch giá vốn lúc bán).

Trả lời của kế toán:

&nbsp;

### Câu 8.3 (C, hoãn) Q-N: S2c khi kỳ không có bộ luật

- **Hệ thống đang làm:** Trả 200, không có dòng thuế, bỏ điều kiện thanh toán không dùng tiền mặt (từ 5 triệu đồng mỗi lần thanh toán [N: ND68 Điều 6]), ghi chú trên sổ.
- **Ví dụ:** Kỳ năm 2024 (không có bộ luật hiệu lực) có phiếu chi tiền mặt 6.000.000 đồng: sổ S2c vẫn liệt kê, trong khi tờ khai sẽ loại.
- **Câu hỏi (Có/Không):** Xuất sổ S2c như vậy có đúng không, hay phải chặn xuất?
- **Hệ quả nếu "Phải chặn":** Thêm mã lỗi chặn xuất S2c khi kỳ không có bộ luật.

Trả lời của kế toán:

&nbsp;

### Câu 8.4 (C, hoãn, bổ sung) Tạm nộp TNCN theo lợi nhuận: "thuế suất" là gì

- **Căn cứ:** ND68 Điều 10.2.b [N] có nghĩa vụ tạm nộp; công thức có hai cách đọc, **chưa có văn bản làm rõ** (ND253, TT18, TT50, TT89 không giải thích). Cách mặc định của hệ thống (b) là [D], chưa có văn bản.
- **Ví dụ (ca D, doanh thu lũy kế 900 triệu, 1,6 tỷ, 2,4 tỷ, 3 tỷ):** Cách b (tỷ lệ ngành 0,5% × doanh thu lũy kế): tạm nộp lũy kế 0, 8.000.000, 12.000.000, 15.000.000. Cách a (15% × doanh thu quý): lớn hơn nhiều lần.
- **Câu hỏi:** Chọn cách a, b, hay khác? Có trừ 1 tỷ khi tạm nộp không?
- **Hệ quả nếu khác:** Số tạm nộp gợi ý lệch; không ảnh hưởng số quyết toán.

Trả lời của kế toán:

&nbsp;

### Câu 8.5 (C, hoãn, bổ sung) Thứ tự giảm 30% với số tạm nộp (dòng [15])

- **Căn cứ:** Nguyên văn ND398 chỉ nói giảm 30% số thuế phải nộp mỗi kỳ; thứ tự "giảm cả tạm nộp rồi mới trừ vào quyết toán" là suy luận [S], nhóm thiết kế chấp nhận [D].
- **Ví dụ (ca D có giảm 30%):** Tổng tạm nộp 10.500.000; quyết toán 90.000.000 × 0,7 = 63.000.000; còn phải nộp 52.500.000.
- **Câu hỏi (Có/Không):** Thứ tự này đúng không? Dòng [15] có phải số tạm nộp đã giảm?
- **Hệ quả nếu "Không":** Số còn phải nộp lệch.

Trả lời của kế toán:

&nbsp;

### Câu 8.6 (C, hoãn, bổ sung) Ghi giảm 30% và chuyển tiếp trên mẫu 02 và bảng kê 01/BK-HTK

- **Căn cứ:** Mẫu 02 chính thức không có dòng giảm 30% (hệ thống dùng dòng nội bộ `[13a]`); bảng kê 01/BK-HTK là yêu cầu chuyển tiếp một lần khi chuyển sang phương pháp lợi nhuận [N: ND68 Điều 18.4]; nội dung mẫu 02 đọc bằng OCR, chưa đối chiếu PDF gốc.
- **Ví dụ:** Quyết toán 90.000.000, giảm 30% = 27.000.000: số ghi ở dòng [17] của mẫu in là 90.000.000 hay 63.000.000?
- **Câu hỏi:** (a) Giảm 30% ghi ở đâu khi quyết toán? (b) Khi chuyển sang lợi nhuận, hộ phải lập 01/BK-HTK nộp kèm hồ sơ nào, hạn nào?
- **Hệ quả nếu khác:** File xuất mẫu 02 lệch; thiếu hồ sơ chuyển đổi.

Trả lời của kế toán:

&nbsp;

---

## Nhóm 9. 9 câu bổ sung về NĐ 254/2026 và TT 91/2026

- Bổ sung ngày 23/11/2026 sau khi thử SePay sandbox và đọc tài liệu công khai. **Căn cứ của cả nhóm là nguồn thứ cấp [S]** (Sapo, EY, LuatVietnam, công văn 4831/CT-CS của cơ quan thuế), chưa đối chiếu nguyên văn; nhờ kế toán đọc văn bản gốc khi trả lời. Mức B, riêng 9.1 và 9.2 nên trả lời trước khi bật hóa đơn thật.
- Ý định thiết kế hiện tại: hóa đơn có mã lập từng giao dịch qua phần mềm nhà cung cấp (SePay, ký hiệu dạng `C..T..`); trả hàng lập hóa đơn điều chỉnh giảm; ghi chú in lên hóa đơn bằng dòng thông tin riêng.

### Câu 9.1 (B) Ngưỡng 1 tỷ: doanh thu năm trước hay năm hiện tại, và lúc nào phải lập hóa đơn khi vượt

- **Bối cảnh:** Hộ có doanh thu trên 1 tỷ bắt buộc dùng hóa đơn điện tử có mã của cơ quan thuế hoặc hóa đơn từ máy tính tiền có kết nối dữ liệu [S: ND254 và TT91 từ 01/7/2026].
- **Hệ thống đang làm:** Nghĩa vụ và hạn đăng ký 30 ngày tính theo doanh thu lũy kế trong năm (xem câu 7.1, 7.2); chưa có quy tắc cho doanh thu năm trước.
- **Ví dụ:** Năm trước doanh thu 900 triệu; năm nay lũy kế vượt 1 tỷ vào ngày 12/08. Hộ phải lập hóa đơn từ ngày 12/08, từ ngày kế tiếp, hay từ đầu năm sau?
- **Câu hỏi:** Ngưỡng 1 tỷ tính theo doanh thu năm trước hay năm hiện tại? Khi vượt trong năm thì từ thời điểm nào phải lập hóa đơn cho từng giao dịch?
- **Hệ quả nếu khác:** Sai ngày bắt đầu nghĩa vụ; phát hành thiếu hoặc thừa hóa đơn.

Trả lời của kế toán:

&nbsp;

### Câu 9.2 (B) Hóa đơn có mã `C..T..` từ phần mềm của nhà cung cấp có thỏa nghĩa vụ của hộ trên 1 tỷ không

- **Bối cảnh:** Theo nguồn thứ cấp, hóa đơn "có mã" lập từ phần mềm có ký hiệu `C..T..`, khác hóa đơn từ máy tính tiền `C..M..`.
- **Hệ thống đang làm:** Phát hành qua nhà cung cấp hóa đơn điện tử bên ngoài, loại `C..T..`, từng giao dịch.
- **Ví dụ:** Hộ bán lẻ doanh thu 2 tỷ dùng ký hiệu `C26TSE` cho mọi giao dịch.
- **Câu hỏi (Có/Không):** Hộ trên 1 tỷ bán trực tiếp cho người tiêu dùng dùng hóa đơn `C..T..` có mã như vậy có đủ nghĩa vụ, hay vẫn phải dùng loại `C..M..` từ máy tính tiền?
- **Hệ quả nếu khác:** Phải đổi loại hóa đơn hoặc nhà cung cấp; hóa đơn đã lập có thể không đúng loại.

Trả lời của kế toán:

&nbsp;

### Câu 9.3 (B) POS kết nối nhà cung cấp hóa đơn có bị coi là "máy tính tiền" không

- **Bối cảnh:** Nguồn thứ cấp nói hộ đã đăng ký hóa đơn điện tử thì không bắt buộc đăng ký loại máy tính tiền riêng (CV 4831).
- **Hệ thống đang làm:** Ứng dụng POS ghi nhận bán hàng rồi gửi hóa đơn sang nhà cung cấp; không có thiết bị máy tính tiền riêng.
- **Câu hỏi (Có/Không):** Ứng dụng POS kết nối nhà cung cấp hóa đơn có bị coi là "máy tính tiền" theo luật không? Nếu có, hộ có phải đăng ký gì thêm với cơ quan thuế?
- **Hệ quả nếu khác:** Thiếu thủ tục đăng ký; sai hướng dẫn cho hộ.

Trả lời của kế toán:

&nbsp;

### Câu 9.4 (B) Khách không lấy hóa đơn: vẫn lập hóa đơn cho từng giao dịch

- **Bối cảnh:** Nguồn thứ cấp: bán cho người tiêu dùng không lấy hóa đơn vẫn phải lập (ghi "bán cho người tiêu dùng"); không có căn cứ bảng kê cuối ngày cho bán lẻ thông thường.
- **Hệ thống đang làm:** Lập một hóa đơn cho mỗi hóa đơn bán, người mua ghi "Khách lẻ", không có bảng kê cuối ngày.
- **Câu hỏi:** (a) Có đúng là phải lập hóa đơn từng giao dịch kể cả khi khách không lấy? (b) Có được gộp một hóa đơn cho nhiều giao dịch nhỏ trong ngày không? (c) Tên người mua nên ghi chữ gì?
- **Hệ quả nếu khác:** Số hóa đơn và chi phí hạn ngạch khác hẳn; có thể bỏ được việc lập từng giao dịch.

Trả lời của kế toán:

&nbsp;

### Câu 9.5 (B) Lập trễ khi phần mềm POS gặp sự cố kỹ thuật

- **Bối cảnh:** Nguồn thứ cấp: sự cố thì lập trong 3 ngày làm việc sau khi khắc phục (CV 4831); giao dịch ban đêm lập chậm nhất ngày làm việc kế tiếp (khoản 5 Điều 9).
- **Hệ thống đang làm:** Hóa đơn chưa gửi được thì xếp hàng thử lại; khi gửi được thì mang ngày gửi (SePay không nhận ngày lập lùi) kèm ghi chú "Lập cho giao dịch ngày ...".
- **Ví dụ:** Giao dịch ngày 20/11, sự cố đến ngày 22/11 mới gửi được: hóa đơn mang ngày 22/11, ghi chú ngày giao dịch gốc.
- **Câu hỏi:** (a) Sự cố của phần mềm POS hoặc nhà cung cấp có được coi là "sự cố kỹ thuật" theo CV 4831 không? Hạn là 3 ngày làm việc kể từ lúc nào? (b) Hộ phải lưu chứng từ gì (nhật ký sự cố, thông báo của nhà cung cấp)? (c) Ghi chú trên hóa đơn lập trễ như hiện tại đủ chưa?
- **Hệ quả nếu khác:** Hóa đơn lập trễ bị coi là vi phạm; thiếu chứng từ chứng minh sự cố.

Trả lời của kế toán:

&nbsp;

### Câu 9.6 (B) Ghi chú giảm VAT 20% in ở dòng nào của hóa đơn

- **Bối cảnh:** Hóa đơn mẫu 2 (hóa đơn bán hàng) không có thuế suất từng dòng. Nhà cung cấp cho biết ô ghi chú chung không in lên hóa đơn; chỉ dòng thông tin riêng mới in.
- **Hệ thống đang làm:** In câu ghi chú giảm VAT 20% bằng dòng thông tin riêng, đặt dưới các dòng hàng và chiết khấu, không có tiền.
- **Câu hỏi:** Câu ghi chú chương trình giảm thuế GTGT phải in ở vị trí nào và có nội dung bắt buộc nào (số nghị quyết, cụm từ)? Dòng riêng dưới danh sách hàng có hợp lệ không?
- **Hệ quả nếu khác:** Hóa đơn thiếu ghi chú bắt buộc; người mua không được hưởng giảm thuế đúng thủ tục.

Trả lời của kế toán:

&nbsp;

### Câu 9.7 (B) Hàng trả lại một phần với hóa đơn có mã: điều chỉnh hay thay thế

- **Bối cảnh:** Nguồn thứ cấp: hóa đơn từ máy tính tiền sai thì thay thế, nhưng hàng bán bị trả lại vẫn là điều chỉnh. Hai ý này chờ đọc nguyên văn. (Câu 7.4 đã hỏi điều chỉnh cho trả hàng; câu này hỏi riêng loại `C..T..` có mã.)
- **Hệ thống đang làm:** Mỗi lần trả hàng lập một hóa đơn điều chỉnh giảm; chưa phát hành hóa đơn thay thế.
- **Ví dụ:** Hóa đơn 5.000.000, khách trả 1.200.000: lập điều chỉnh giảm 1.200.000 hay thay thế bằng hóa đơn 3.800.000?
- **Câu hỏi:** Trả hàng một phần với hóa đơn có mã lập từ phần mềm: lập điều chỉnh hay thay thế? Khi nào dùng thay thế (sai thông tin) thay vì điều chỉnh?
- **Hệ quả nếu khác:** Phải làm thêm luồng thay thế cho trả hàng.

Trả lời của kế toán:

&nbsp;

### Câu 9.8 (B) Dấu của số tiền trên hóa đơn điều chỉnh giảm

- **Bối cảnh:** Nhà cung cấp nhận dòng điều chỉnh giảm bằng số dương (loại điều chỉnh quyết định chiều giảm) và hiển thị tổng của hóa đơn điều chỉnh giảm bằng số dương trong danh sách. TT91 Điều 10 nói giá trị giảm ghi số âm (câu 7.4).
- **Hệ thống đang làm:** Tự lưu hóa đơn điều chỉnh là số âm; tính tổng đối soát bằng số âm; gửi nhà cung cấp số dương.
- **Câu hỏi:** Trên hóa đơn điều chỉnh giảm in ra và trên dữ liệu gửi cơ quan thuế, số tiền ghi dương kèm chữ "điều chỉnh giảm" hay phải ghi số âm? Doanh thu kỳ kê khai trừ đi giá trị điều chỉnh giảm đúng không?
- **Hệ quả nếu khác:** Đối soát và doanh thu kỳ lệch nhau với dữ liệu cơ quan thuế.

Trả lời của kế toán:

&nbsp;

### Câu 9.9 (B) Thủ tục thông báo mẫu 04/SS-HĐĐT

- **Bối cảnh:** Câu 7.4 (c) nêu hóa đơn gốc sai thông tin nhỏ chỉ cần thông báo mẫu 04/SS-HĐĐT. Nhà cung cấp hiện không có API thông báo sai sót.
- **Hệ thống đang làm:** Không tự gửi thông báo; hướng dẫn hộ làm trên cổng nhà cung cấp hoặc cổng thuế.
- **Câu hỏi:** (a) Trường hợp nào bắt buộc thông báo 04/SS-HĐĐT, hạn nộp là khi nào? (b) Hộ tự làm trên cổng của nhà cung cấp có đủ không, hay phải nộp thêm ở cơ quan thuế? (c) Hóa đơn có sai sót cần thông báo có tính vào doanh thu kỳ như hóa đơn bình thường không?
- **Hệ quả nếu khác:** Hộ quên thủ tục; PosTax phải có nhắc việc hoặc luồng riêng.

Trả lời của kế toán:

&nbsp;

---

## Phụ lục. Truy vết

| Nhóm | Mục spec / tài liệu liên quan |
|---|---|
| 1 | m11-spec R9, 1.1, 4.3, mục 16 điểm 51 (f) |
| 2 | R4, 1.2, 4.2, mục 6, mục 16 điểm 16, 20, 51 |
| 3 | R4, 4.2, mục 16 điểm 20, 51 (d) |
| 4 | 3.4, 3.7, Q6, Q7, mục 16 điểm 8, 17, 25, 36; ADR Q-C; `m11-forms.md` L1 |
| 5 | mục 7, 1.3 và 1.4 của `m11-forms.md`, L6, P1, P2 |
| 6 | R1, R2, R5, R6, R11, 3.1, 3.3 đến 3.5, 3.8 (ca A, B), Q3, mục 16 điểm 16 |
| 7 | R12 đến R15, mục 4.4, mục 6, mục 8, Q5, Q10, mục 16 điểm 21, 27, 28, 38, 41; ADR Q-G |
| 8 | 3.6, 3.7, Q1, mục 16 điểm 34, 43, 44, 46, 51; Q-K, Q-M, Q-N |
| 9 | ADR-M11-0002 13A, 13B; m11-sepay-questions.md; câu 7.1 đến 7.4 |

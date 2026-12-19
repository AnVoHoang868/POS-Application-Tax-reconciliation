# M11 — Đặc tả kỹ thuật module Tính thuế hộ kinh doanh


Trạng thái: **BẢN ĐÃ DUYỆT, ĐANG TRIỂN KHAI, PHIÊN BẢN 2.9** (v2.3 do chủ dự án duyệt; v2.4 đến v2.8 ngày 16, 17 và 18/11/2026 ghi các điều chỉnh khi triển khai ở **mục 16**; nếu mục 16 mâu thuẫn với nội dung cũ thì mục 16 thắng, trừ công thức mục 3.x và số liệu vàng giữ nguyên). Ngày soạn: 14/11/2026.
Phạm vi: hộ kinh doanh; **mỗi cửa hàng là một hộ kinh doanh** và **chỉ nhóm ngành phân phối, cung cấp hàng hóa (DISTRIBUTION): VAT 1%, TNCN theo % 0,5%** (cả hai đã chốt với người dùng, không phải rủi ro). Ba trường hợp: (A) doanh thu năm ≤ 1 tỷ; (B) trên 1 đến 3 tỷ, TNCN theo % doanh thu; (C) trên 1 đến 3 tỷ, TNCN theo lợi nhuận. Trên 3 tỷ: chỉ cảnh báo, không tính.


---


## 0. Cách đọc ghi chú nguồn


Mỗi công thức hoặc quy tắc quan trọng có thẻ nguồn ở cuối dòng, trong ngoặc vuông. Có 5 loại độ tin cậy:


| Thẻ | Ý nghĩa |
|---|---|
| **[N]** | Đã đọc nguyên văn trong văn bản gốc (PDF) và đối chiếu. Ghi số hiệu, điều, khoản. |
| **[U]** | Lấy từ bản trích do người dùng cung cấp (file Word), chưa có bản PDF có chữ ký để đối chiếu. |
| **[S]** | Từ nguồn thứ cấp (agent nghiên cứu khác, trang tư vấn). Chưa có trích dẫn nguyên văn. |
| **[D]** | Suy ra của nhóm thiết kế. Có ghi cách suy ra, cần người duyệt xác nhận. |
| **[A]** | Giả định hoặc quyết định thiết kế, không có văn bản quy định. Nằm trong cấu hình để đổi được. |


### 0.1 Danh mục văn bản nguồn


| Mã | Văn bản | File đã đọc |
|---|---|---|
| L109 | Luật Thuế TNCN số 109/2025/QH15 | `luat109-2025.pdf` |
| L48 | Luật Thuế GTGT số 48/2024/QH15 | `luat48.pdf` |
| ND68 | NĐ 68/2026/NĐ-CP (05/3/2026) về chính sách thuế và quản lý thuế đối với hộ kinh doanh | `68-ndcp.signed.pdf` |
| ND141 | NĐ 141/2026/NĐ-CP, sửa NĐ 68 (nâng mốc 500 triệu lên 1 tỷ, viết lại khoản 5 Điều 8) | `141-ndcp.signed.pdf` |
| ND174 | NĐ 174/2025/NĐ-CP, giảm thuế GTGT (Nghị quyết 204/2025/QH15) | `174nd.signed.pdf` (phụ lục chưa đọc) |
| ND398 | NĐ 398/2026/NĐ-CP, giảm 30% thuế TNCN kỳ 2026–2027 | Bản đăng trên cổng Chính phủ (đã đối chiếu nguyên văn) [N]; file `Giảm 30.docx` chỉ là bản trích |
| ND253 | NĐ 253/2026/NĐ-CP hướng dẫn Luật Thuế TNCN (Điều 45, 66 và Phụ lục ngành nghề, thuế suất) | `253m-ndcp-signed-….pdf` |
| ND254 | NĐ 254/2026/NĐ-CP về hóa đơn, chứng từ (30/6/2026, hiệu lực 01/7/2026; thay NĐ 123/2020, Điều 1 NĐ 41/2022, NĐ 70/2025) | `254-ndcp.signed.pdf` |
| TT91 | TT 91/2026/TT-BTC hướng dẫn NĐ 254 (đăng ký, hóa đơn điều chỉnh/thay thế, hàng trả lại) | `91-btc.signed.pdf` |
| TT18 | TT 18/2026/TT-BTC (05/3/2026) hồ sơ, thủ tục thuế hộ kinh doanh | `18-btc.signed.pdf` |
| TT50 | TT 50/2026/TT-BTC (13/5/2026), sửa TT 18, đổi mẫu 01/CNKD, 01/TKN-CNKD | `50-btc.signed.pdf` |
| TT89 | TT 89/2026/TT-BTC (30/6/2026), hiệu lực 01/7/2026, thay một số mẫu | `89-btc.signed.pdf` (đã đọc Điều 19, 22, 68, 99, 100 và mẫu 01/TKN-CNKD, 02/CNKD-TNCN-QTT) |
| TT152 | TT 152/2025/TT-BTC chế độ kế toán hộ kinh doanh (sổ S1a đến S3a) | `152-btc.pdf` |


Các văn bản này nằm ở thư mục `D:\dowloads\tailieu\nam5\tài liệu thuế`.


---


## 1. Mục tiêu và ngoài phạm vi


### 1.1 Mục tiêu
1. Tính thuế GTGT và TNCN của cửa hàng theo năm lũy kế, chia theo quý, từ dữ liệu M1–M9.
2. Tạo bản nháp tờ khai theo quý, thông báo doanh thu (≤ 1 tỷ) và quyết toán năm (lợi nhuận), có thể khóa số liệu.
3. Cảnh báo ngưỡng 1 tỷ, 3 tỷ và nghĩa vụ hóa đơn điện tử.
4. Xuất bộ sổ kế toán S1a đến S2e và các bảng kê đi kèm.
5. Mọi tham số luật nằm trong cấu hình có nguồn và trạng thái xác minh.


### 1.2 Ngoài phạm vi (ghi rõ trong đồ án)
- Doanh thu năm trên 3 tỷ (phải dùng phương pháp lợi nhuận, thuế suất 17% và 20%, nhiều quy định riêng). [N: L109 Điều 7; ND68 Điều 4.5]
- Mọi nhóm ngành khác ngoài DISTRIBUTION (dịch vụ, sản xuất và vận tải, cho thuê, nội dung số, ngành khác, ăn uống…). *(v2.4: doanh thu thuộc ngành khác không chặn gán nhóm ở M2 nhưng chặn finalize và hiện cảnh báo; mục 16, điểm 11.)* Cửa hàng bán lẻ hàng hóa chỉ cần một nhóm, nên không có phân bổ khoản trừ 1 tỷ giữa các ngành. Bảng 3.2 và thuật toán phân bổ ở 3.5 chỉ giữ lại để mở rộng sau.
- Hộ khai thuế theo tháng (doanh thu trên 50 tỷ). [N: ND68 Điều 10.1.b]
- Một chủ hộ có nhiều cửa hàng trong cùng một hộ kinh doanh (luật bắt gộp ngưỡng và khoản trừ 1 tỷ). Phạm vi đã chốt là một cửa hàng = một hộ nên v1 không gộp. [N: ND68 Điều 4.3]
- Hoạt động cho thuê bất động sản, đại lý xổ số, bảo hiểm, đa cấp, môi giới, kinh doanh trên sàn thương mại điện tử có khấu trừ thay. [N: TT18 Điều 4; TT89 Điều 22.2]
- Nộp tờ khai trực tuyến lên cổng thuế. Hệ thống chỉ tạo số liệu và file đối chiếu.
- Kết nối hóa đơn điện tử thật. Chỉ có giao diện và bộ mô phỏng.


---


## 2. Các mốc và nguyên tắc pháp lý áp dụng


| # | Quy tắc | Nguồn |
|---|---|---|
| R1 | Mốc không chịu thuế là **1 tỷ đồng doanh thu năm** (luật gốc ghi 500 triệu, nâng lên 1 tỷ qua NĐ 141). Doanh thu ≤ 1 tỷ: không phải nộp VAT, không phải nộp TNCN. | [N] ND141 Điều 1; ND68 Điều 3, Điều 4; L109 Điều 7 |
| R2 | Trên 1 tỷ: VAT tính theo tỷ lệ % nhân **toàn bộ** doanh thu (không trừ 1 tỷ). | [N] ND68 Điều 3; L48 Điều 12.2 |
| R3 | Doanh thu 1 đến 3 tỷ: TNCN theo % doanh thu là mặc định, theo lợi nhuận là tự chọn. Trên 3 tỷ: bắt buộc theo lợi nhuận. | [N] ND68 Điều 4.5 |
| R4 | Khi đã chọn phương pháp lợi nhuận phải giữ ổn định 2 năm liên tiếp tính từ năm đầu chọn. Đang theo % mà doanh thu thực tế năm vượt 3 tỷ thì năm sau phải chuyển sang lợi nhuận. | [N] ND68 Điều 4.5 |
| R5 | Doanh thu tính thuế là toàn bộ tiền bán hàng và cung ứng dịch vụ, gồm phụ thu, **không phân biệt đã thu tiền chưa**; ghi nhận khi chuyển quyền sở hữu hoặc hoàn thành dịch vụ. Không tính chiết khấu thương mại, giảm giá hàng bán, giá trị hàng bán bị trả lại. | [N] ND68 Điều 5; L48 Điều 8 |
| R6 | Với hộ nộp VAT theo tỷ lệ %, **doanh thu để tính VAT là tổng số tiền bán hàng ghi trên hóa đơn bán hàng, gồm phụ thu và phí thu thêm. Không tách VAT ra khỏi giá bán**: VAT phải nộp = tỷ lệ % × doanh thu đó. (Quy tắc "giá tính thuế chưa có VAT" ở L48 Điều 7 áp dụng cho phương pháp khấu trừ, hộ kinh doanh không dùng, xem R7.) | [N] L48 Điều 12.2.c; L48 Điều 11.2 |
| R7 | Hộ kinh doanh không áp dụng phương pháp khấu trừ VAT. | [N] L48 Điều 11.2 |
| R8 | Hộ nhiều ngành hoặc nhiều địa điểm: khoản trừ 1 tỷ áp dụng **một lần trong tổng**, chọn phương án có lợi nhất, phần chưa trừ hết chuyển sang ngành, địa điểm khác. | [N] ND68 Điều 4.3; TT18 ghi chú mẫu 01/CNKD (chỉ tiêu [14]) |
| R9 | Hộ khai theo quý, hạn nộp tờ khai là ngày cuối của tháng đầu quý sau. Hộ ≤ 1 tỷ thông báo doanh thu chậm nhất 31/01 năm sau. Quyết toán TNCN theo lợi nhuận chậm nhất 31/3 năm sau. | [N] ND68 Điều 8 |
| R10 | Hộ phải cung cấp sổ sách, hóa đơn, phần mềm bán hàng cho cơ quan thuế khi kiểm tra. | [N] ND68 Điều 13.6 |
| R11 | **Kỳ khai VAT và TNCN của hộ là quý**; hộ vượt mốc khai "kể từ quý phát sinh doanh thu" vượt mốc. Kỳ tính thuế VAT là tháng hoặc quý. Riêng kỳ tính thuế TNCN từ kinh doanh là năm dương lịch (dùng cho quyết toán). | [N] ND68 Điều 8.1.a, 9.2; TT89 Điều 19.1; ND253 Điều 66.1.a |
| R12 | Hộ có doanh thu năm trên 1 tỷ phải dùng hóa đơn điện tử có mã của cơ quan thuế hoặc hóa đơn từ máy tính tiền kết nối cơ quan thuế. Hộ bán trực tiếp cho người tiêu dùng (bán lẻ, ăn uống…) thuộc nhóm dùng hóa đơn từ máy tính tiền. | [N] ND254 Điều 6.1.a, 6.1.c, 6.1.đ; ND141 |
| R13 | Hóa đơn lập khi chuyển giao hàng hóa, hoàn thành dịch vụ, không phân biệt đã thu tiền hay chưa. | [N] ND254 Điều 9.1, 9.2 |
| R14 | Hàng trả lại: người bán lập **hóa đơn điều chỉnh** (giá trị giảm ghi số âm), trừ khi hai bên thỏa thuận người mua lập hóa đơn trả hàng. | [N] TT91 Điều 10.5.c.1, 10.6.e |
| R15 | Sự cố hóa đơn: bất khả kháng thì được lập và gửi trong 3 ngày làm việc sau khi khắc phục, người bán ghi sổ giao dịch và lưu chứng từ chứng minh. Không có điều khoản cho lập bù tùy ý ngoài trường hợp này. | [N] ND254 Điều 14.1, 14.3, 14.5, 14.6 |


---


## 3. Công thức tính


### 3.1 Quy ước
- Số tiền: kiểu Decimal, đơn vị đồng, tính toán không làm tròn trung gian. Làm tròn **nửa lên (ROUND_HALF_UP) một lần ở số lũy kế**, rồi số quý = lũy kế quý này trừ lũy kế quý trước. [A: nhất quán với `round_vnd` của `ledger.py`; luật không quy định cách làm tròn giữa chừng]
- Ký hiệu: `R(q)` doanh thu lũy kế đến hết quý q; `C(q)` chi phí được trừ lũy kế; `T = 1.000.000.000`.
- Doanh thu năm dùng để so mốc là doanh thu lũy kế từ 01/01 đến thời điểm xét. [D: ND68 Điều 3 và 4 nói "doanh thu năm", hệ thống xét lũy kế để biết quý nào vượt mốc]
- Nhóm ngành g (nhóm 1, 2, 4, 6 trong bảng 3.2), `vat_rate[g]`, `pit_rate[g]`.


### 3.2 Bảng tỷ lệ theo ngành


| Mã ngành | Mô tả (theo mẫu 01/CNKD) | VAT (L48 Điều 12.2) | TNCN theo % (L109 Điều 7.3) | Hỗ trợ v1 |
|---|---|---|---|---|
| DISTRIBUTION | (1) Phân phối, cung cấp hàng hóa | 1% | 0,5% | **Có (duy nhất trong v1)** |
| SERVICE_NO_MATERIAL | (2) Dịch vụ, xây dựng không bao thầu nguyên vật liệu | 5% | 2% | **Không** (ngoài phạm vi) |
| LEASING | (3) Cho thuê tài sản (trừ bất động sản) | Chưa xác minh | 5% | **Không** (chưa xác minh VAT) |
| MANUFACTURING | (4) Sản xuất, vận tải, dịch vụ gắn với hàng hóa, xây dựng có bao thầu | 3% | 1,5% | **Không** (ngoài phạm vi) |
| DIGITAL_CONTENT | (5) Nội dung thông tin số về giải trí, trò chơi, phim, ảnh, nhạc, quảng cáo số | Chưa xác minh | 5% | **Không** (chưa xác minh VAT) |
| OTHER | (6) Hoạt động kinh doanh khác | 2% | 1% | **Không** (ngoài phạm vi) |


Nguồn bảng: VAT [N] L48 Điều 12.2 điểm b1 đến b4; TNCN [N] L109 Điều 7 khoản 3; phân loại 6 nhóm [N] TT89 Phụ lục I, ghi chú mẫu 01/TKN-CNKD (chỉ tiêu (1) Nhóm ngành nghề). Bảng phân ngành chi tiết và thuế suất TNCN theo ngành là **Phụ lục của NĐ 253/2026** [N]: ví dụ ăn uống, sửa chữa xe và máy móc 1,5%; lưu trú, massage, karaoke, may mặc, giặt là, cắt tóc 2%; cho thuê tài sản 5%. Khi lập trình phải đối chiếu từng ngành của cửa hàng với phụ lục này để gán `industry_code`; ánh xạ thuế suất VAT cho từng ngành cụ thể vẫn cần đối chiếu L48 Điều 12.2 (chưa làm). Đối với hai ngành "Chưa xác minh", `vat_rate` để NULL và không cho chọn cho đến khi có xác nhận. Đây là sửa lại bảng 4 nhóm cũ của seeder (TT 40/2021 đã bị thay). [N: TT18 Điều 9 thay TT 40/2021; TT89 Điều 99.3.i]


**Quan trọng:** engine tính thuế dùng tỷ lệ từ bảng luật có hiệu lực theo kỳ, không dùng `vat_rate_snapshot`, `pit_rate_snapshot` trên dòng hóa đơn. Hai snapshot này chỉ để kiểm toán, và hệ thống cảnh báo khi snapshot khác bảng luật. [D: tỷ lệ do luật quy định theo ngành, không do người dùng nhập]


### 3.3 Doanh thu tính thuế


Với cửa hàng s, năm y, nhóm ngành g:


```
Rev(g, từ, đến) =
   Σ InvoiceDetail.amount        (line_type ∈ {NORMAL, COMBO_CHILD})
       trên Invoice.status = COMPLETED, Invoice.completed_at ∈ [từ, đến)  (múi giờ VN)
 − Σ ReturnOrderDetail.refund    (line_type ∈ {NORMAL, COMBO_CHILD})
       trên ReturnOrder.status = COMPLETED, ReturnOrder.return_time ∈ [từ, đến)
```

*(Ghi chú v2.4: cột thật là `return_order_details.amount`, không có cột `refund`; xem mục 16, điểm 12.)*


Quy tắc kèm theo:
- `amount` là số tiền dòng **sau khi đã phân bổ mọi giảm giá** (voucher, giảm tay, điểm thưởng). Vì luật loại chiết khấu và giảm giá khỏi doanh thu. [N ND68 Điều 5; fact code: `pricing.distribute_discount`]. Việc xem điểm thưởng là giảm giá là [A].
- `amount` là số tiền khách thực trả cho dòng hàng và được dùng nguyên số đó làm doanh thu, **không chia cho (1 + thuế suất)**. Hộ nộp theo %, giá bán đã là giá cuối, VAT tính bằng `tỷ lệ % × doanh thu`. [N: L48 Điều 12.2.c; ND68 Điều 5.1 cho phần TNCN]
- Không cộng dòng COMBO_PARENT (chỉ hiển thị, tránh tính hai lần). [fact code]
- Hóa đơn chờ thanh toán chuyển khoản (PENDING_PAYMENT) chưa tính; bị hủy do hết hạn thì không bao giờ tính. Doanh thu ghi nhận khi hóa đơn COMPLETED. [A: luật ghi nhận khi chuyển quyền sở hữu, không phụ thuộc thu tiền; hệ thống coi COMPLETED là thời điểm chuyển quyền]
- Hóa đơn đã COMPLETED không sửa được (bất biến I-14), nên số liệu quá khứ ổn định. [fact code]
- Hàng trả lại trừ vào **kỳ trả hàng** (`return_time`), không sửa kỳ bán gốc. Căn cứ: luật loại giá trị hàng bị trả lại khỏi doanh thu [N: ND68 Điều 5]; hàng trả lại xử lý bằng hóa đơn điều chỉnh giảm [N: TT91 Điều 10.5.c.1]; **TT91 Điều 10.6.đ (đã xem trực tiếp trên ảnh trang 22 của bản PDF) quy định kỳ khai:** "Hóa đơn điều chỉnh đối với trường hợp quy định tại khoản 5 Điều này thì người bán kê khai vào kỳ phát sinh hóa đơn điều chỉnh, người mua kê khai vào kỳ nhận được hóa đơn điều chỉnh." Khoản 5 Điều 10 gồm điểm c.1 "trả lại hàng hóa". Vậy giảm doanh thu do trả hàng ghi vào **kỳ lập hóa đơn điều chỉnh** [N]. Hệ thống lập hóa đơn điều chỉnh cùng lúc trả hàng nên kỳ đó là kỳ `return_time` [D, chỉ phần "cùng lúc"]. Cấu hình `RETURN_PERIOD_MODE = RETURN_DATE | ORIGINAL_SALE_DATE`.
- Khoảng thời gian dùng giờ Việt Nam (UTC+7), quý là quý dương lịch: Q1 01/01 đến 31/3 và các quý tiếp theo. [N: ND68 Điều 8.1.a, 9.2; TT89 Điều 19.1 (kỳ khai là quý)]. Quyết toán TNCN theo năm dương lịch [N: ND253 Điều 66.1.a].


### 3.4 Thuế GTGT (cả ba trường hợp)


```
Nếu R(q) ≤ T:                 VAT_cum(q) = 0
Ngược lại:                    VAT_cum(q) = round( Σ_g vat_rate[g] × Rev_cum(g, q) )
VAT_quý(q) = VAT_cum(q) − VAT_cum(q−1)
```


- Khi vượt mốc, thuế tính trên **toàn bộ** doanh thu từ đầu năm, nên quý vượt mốc có thể có số thuế lớn. [N: ND68 Điều 3; L48 Điều 12.2]
- Có thể xảy ra `VAT_quý < 0` nếu hàng trả lại làm doanh thu lũy kế rơi xuống dưới mốc. Khi đó hiển thị số âm kèm cảnh báo, không tự làm tròn về 0. [D: hệ quả của công thức lũy kế; luật không có quy định riêng]


**Giảm VAT 20% (cờ cấu hình `VAT_REDUCTION_20`, mặc định tắt):** *(v2.4: phạm vi v1 thu hẹp, không đổi giá bán hay biên lai POS; mục 16, điểm 17)*
- Mức giảm: `vat_rate` ngành được nhân 0,8 (ví dụ 1% còn 0,8%). [N: ND174 Điều 1, hộ dùng phương pháp % được giảm 20% mức tỷ lệ]
- Chỉ áp cho dòng hàng đủ điều kiện (`vat_reduction_eligible`) trên hóa đơn có hóa đơn điện tử ở trạng thái ISSUED có ghi chú giảm thuế. [N: ND174 Điều 1, hóa đơn phải ghi giảm theo Nghị quyết 204/2025/QH15]
- **Đầu vào của engine phải tách doanh thu theo bộ ba (ngành, quý, `is_vat_reduced_20`).** `is_vat_reduced_20 = true` chỉ khi dòng hàng có `vat_reduction_eligible = true` **và** hóa đơn có `invoice_einvoice.status = ISSUED` **và** `vat_reduction_noted = true`. Engine nhân `vat_rate × 0,8` cho phần true và `vat_rate` cho phần false. [D: hệ quả của hai điều kiện trên]
- **Điều kiện đủ để hàng được giảm** (nguyên văn ND174 Điều 1.1): nhóm hàng hóa, dịch vụ "đang áp dụng mức thuế suất 10%" và không thuộc nhóm loại trừ; hàng thuộc đối tượng không chịu thuế hoặc chịu 5% thì không được giảm (Điều 1.1.c). Vì vậy hàng nhiều loại thực phẩm, thuốc, sách… thuộc diện không chịu thuế hoặc 5% **không** đủ điều kiện dù không nằm trong phụ lục. [N]
- **Cách hiển thị trên hóa đơn:** cột "Thành tiền" ghi đủ tiền hàng trước khi giảm; dòng "Cộng tiền hàng hóa, dịch vụ" ghi theo số đã giảm 20% mức tỷ lệ %; có ghi chú "đã giảm … (số tiền) tương ứng 20% mức tỷ lệ % để tính thuế giá trị gia tăng theo Nghị quyết số 204/2025/QH15". [N: ND174 Điều 1.3.b] Hệ quả cho POS: khách trả ít hơn, và doanh thu ở mục 3.3 phải là số sau giảm. Phần này chưa thiết kế chi tiết nên cờ giữ tắt mặc định. *(v2.5: mục 16 điểm 17 thắng đoạn này. v1 không đổi doanh thu ở 3.3, chỉ nhân hệ số 0,8 vào VAT; hệ quả "khách trả ít hơn" và "doanh thu là số sau giảm" không thực hiện ở v1.)*
- Hiệu lực 01/7/2025 đến 31/12/2026, sau ngày này cờ tự vô hiệu. [N: ND174 Điều 2] Còn khoảng 6 tuần từ ngày soạn.
- Danh mục hàng loại trừ (Phụ lục I, Phụ lục II) chưa đọc nguyên văn, nên v1 người dùng đánh dấu từng sản phẩm. Mô tả phụ lục của agent nghiên cứu là [S] và không dùng. Nhóm loại trừ ở mức tóm lược [N, từ NĐ 174 Điều 1]: hàng viễn thông, tài chính ngân hàng chứng khoán bảo hiểm, bất động sản, sản phẩm kim loại, khai khoáng (trừ than), hàng chịu thuế tiêu thụ đặc biệt (trừ xăng); hàng đã được miễn hoặc đang ở mức 5% không được giảm.


### 3.5 TNCN, phương pháp % doanh thu (trường hợp B)


```
Nếu R(q) ≤ T:  PIT_cum(q) = 0
Ngược lại:     PIT_cum(q) = round( Σ_g pit_rate[g] × TaxableRev(g, q) )
TaxableRev(g, q) = Rev_cum(g, q) − Deduct(g, q)          (≥ 0)
Σ_g Deduct(g, q) = min(T, R(q))                          (một lần trong tổng)
```


*(Ngoài phạm vi v1: chỉ có ngành DISTRIBUTION nên khoản trừ 1 tỷ trừ thẳng vào doanh thu. Đoạn dưới giữ để mở rộng.)*


**Phân bổ khoản trừ 1 tỷ giữa các ngành (R8):** khoản trừ được dùng hết cho ngành có thuế suất cao nhất trước, phần dư chuyển sang ngành có thuế suất thấp hơn. Cách này cho thuế thấp nhất, tức phương án "có lợi nhất". [D: luật yêu cầu chọn phương án có lợi nhất và chuyển phần dư (N ND68 Điều 4.3); thuật toán tham lam này là cách tối ưu vì mỗi đồng được trừ tiết kiệm đúng bằng thuế suất ngành]


Ví dụ kiểm chứng: doanh thu phân phối 1,2 tỷ (0,5%) và dịch vụ 0,6 tỷ (2%). Khoản trừ vào dịch vụ 0,6 tỷ rồi vào phân phối 0,4 tỷ. Tính thuế: `0,8 tỷ × 0,5% = 4.000.000`. Nếu trừ phân phối trước thì ra `0,2 tỷ × 0,5% + 0,6 tỷ × 2% = 13.000.000`.


`PIT_quý(q) = PIT_cum(q) − PIT_cum(q−1)`.


### 3.6 TNCN, phương pháp lợi nhuận (trường hợp C)


**3.6.1 Tạm nộp trong năm**


```
Nếu R(q) ≤ T:  Prov_cum(q) = 0
Ngược lại:     Prov_cum(q) = round( Σ_g pit_rate[g] × Rev_cum(g, q) )     (không trừ 1 tỷ)
Prov_quý(q) = Prov_cum(q) − Prov_cum(q−1)
```


Nguồn và độ tin cậy:
- Quy định gốc: "số thuế TNCN tạm nộp bằng thuế suất nhân (x) doanh thu tính thuế của tháng, quý và khai quyết toán TNCN theo năm". [N: ND68 Điều 10.2.b, đã đọc lại nguyên văn]
- Tạm nộp ít hơn quyết toán thì nộp bổ sung không tính tiền chậm nộp; nhiều hơn thì làm thủ tục xử lý tiền nộp thừa theo Điều 12 ND68. [N: ND68 Điều 10.2.b]
- Mẫu quyết toán có dòng "Số thuế TNCN đã tạm nộp trong năm" ([15]). [N: TT89 Phụ lục I, mẫu 02/CNKD-TNCN-QTT]
- **"Thuế suất" nghĩa là tỷ lệ % theo ngành (0,5% v.v.), không phải 15%; không trừ 1 tỷ khi tạm nộp:** suy luận của agent nghiên cứu [S], không có trích dẫn nguyên văn. Nhóm thiết kế đồng ý vì khoản trừ 1 tỷ gắn với phương pháp % (N: L109 Điều 7 và ND68 Điều 4), nhưng đây là [D].
- Cách tính lũy kế sau khi vượt mốc (tạm nộp trên toàn bộ doanh thu, số quý bằng hiệu lũy kế) là [A], để tổng tạm nộp cả năm bằng `thuế suất × doanh thu năm` khi doanh thu năm trên 1 tỷ. Luật không nói rõ quý đầu tiên vượt mốc xử lý thế nào.
- NĐ 253/2026 đã đọc: Điều 45.1 dẫn lại NĐ 68, **không có** quy tắc tạm nộp riêng cho hộ kinh doanh. Vì vậy điểm này vẫn chưa có văn bản làm rõ thêm.
- **Tình trạng thật:** nghĩa vụ tạm nộp là có văn bản (ND68 Điều 10.2.b, đã xem lại ảnh trang 12). Cái chưa rõ là công thức: câu chữ "thuế suất nhân (x) doanh thu tính thuế của tháng, quý" có hai cách đọc. (a) "Thuế suất" là thuế suất của phương pháp lợi nhuận (15%), tạm nộp = 15% × doanh thu quý. (b) "Thuế suất" là tỷ lệ theo ngành (0,5% v.v.). Cả hai cách đều không được ND253, TT18, TT50, TT89 giải thích thêm (đã tìm trong các file). Cách (b) ở trên chỉ là suy luận của nhóm thiết kế.
- **Quyết định của người dùng:** vẫn tự tính tạm nộp nhưng chỉ là **gợi ý**, kèm lưu ý có thể chưa chuẩn.
- Cấu hình: `PROVISIONAL_MODE`, ba giá trị: `INDUSTRY_RATE_ON_REVENUE` (**mặc định**, cách b: thuế suất ngành × doanh thu lũy kế, số quý bằng hiệu lũy kế), `PROFIT_RATE_ON_REVENUE` (cách a), `NONE` (không gợi ý). Lý do chọn cách b làm mặc định: ít gây thiếu hụt tiền mặt hơn cách a rất nhiều, và nộp thiếu thì nộp bổ sung không tính tiền chậm nộp, nộp thừa thì được xử lý hoàn [N: ND68 Điều 10.2.b]. Việc chọn cách b vẫn là [D].
- Ràng buộc kèm theo: (1) số tạm nộp hệ thống tính chỉ là gợi ý, lưu ở trường `pit_provisional_suggested`; (2) số đã nộp thực tế do người dùng nhập ở trường `pit_provisional_paid` và **quyết toán dòng [15] chỉ lấy số thực tế**, không lấy số gợi ý; (3) màn hình và bảng đối chiếu xuất ra phải có dòng lưu ý cố định: "Số tạm nộp chỉ là gợi ý, chưa có hướng dẫn thống nhất về công thức, cần đối chiếu với cơ quan thuế" cùng nhãn [D]; (4) mọi bản DRAFT lưu `PROVISIONAL_MODE` đã dùng trong `result_json`.


**3.6.2 Quyết toán năm (mẫu 02/CNKD-TNCN-QTT)**


```
[09] Doanh thu               = Rev_year
[10] Các khoản chi được trừ  = [10a]+[10b]+[10c]+[10d]+[10đ]+[10e]
[11] Thu nhập tính thuế      = [09] − [10]
[12] Thuế suất               = 15%   (doanh thu năm ≤ 3 tỷ)
[13] Thuế TNCN phát sinh     = [11] × [12]
[13a] Giảm 30% theo ND398    = round([13] × 0,30)   (chỉ khi PIT_REDUCTION_30 bật, xem 3.7; dòng nội bộ của hệ thống,
                              cách ghi trên mẫu 02 chính thức chưa đối chiếu; kê khai giảm trên Mẫu số 01 kèm tờ khai)
[14] Đã khấu trừ             = 0   (hộ bán lẻ không bị khấu trừ)
[15] Đã tạm nộp trong năm    = pit_provisional_paid (số thực tế người dùng nhập; số gợi ý Σ Prov_quý chỉ để tham khảo)
[16] Được giảm do thiên tai… = theo quyết định của cơ quan thuế (nhập tay, mặc định 0)
[17] Còn phải nộp            = max(0, [13] − [13a] − [14] − [15] − [16])
[18] Miễn nếu ≤ 50.000đ      = [17] khi [17] ≤ 50.000
[19] Phải nộp sau miễn       = [17] − [18]
[20] Nộp thừa                = max(0, −([13] − [13a] − [14] − [15] − [16]))
```


Nguồn: công thức [11], [13], [17], [18], [19], [20] và các dòng [09] đến [16] [N: TT89 Phụ lục I, mẫu 02/CNKD-TNCN-QTT, đã xem trực tiếp trên ảnh trang]. Thuế suất 15% đến 3 tỷ [N: L109 Điều 7]. Mẫu cùng cấu trúc ở TT18 (bản cũ). [N]


Phân nhóm chi phí [10a] đến [10e] theo mẫu và Điều 6 ND68:


| Dòng | Nội dung | Nguồn tạo số liệu trong hệ thống |
|---|---|---|
| [10a] | Nguyên liệu, vật liệu, hàng hóa dùng vào kinh doanh | Giá vốn hàng bán = Σ `InvoiceDetail.cost_price × số lượng` (bình quân gia quyền tại lúc bán), trừ giá vốn hàng trả lại (`ReturnOrderDetail.unit_cost`) [A: giá vốn bình quân là cách hệ thống đã ghi nhận hàng xuất; luật cho trừ chi phí hàng hóa sử dụng] *(v2.4: `cost_price` là đơn giá, tích với số lượng có thể lẻ đồng, làm tròn một lần; xem mục 16, điểm 13)* |
| [10b] | Tiền lương, tiền công, bảo hiểm bắt buộc cho người lao động có đóng bảo hiểm bắt buộc hoặc làm dưới 01 tháng | Chi phí M9 thuộc nhóm B |
| [10c] | Khấu hao tài sản cố định | Chi phí M9 thuộc nhóm C (nếu có) |
| [10d] | Dịch vụ mua ngoài (điện, nước, vận chuyển, thuê, sửa chữa) | Chi phí M9 thuộc nhóm D |
| [10đ] | Lãi vay sản xuất kinh doanh | Chi phí M9 thuộc nhóm Đ |
| [10e] | Chi khác phục vụ trực tiếp hoạt động | Chi phí M9 thuộc nhóm E |


Nguồn phân nhóm: [N: TT89 mẫu 02, các dòng 2.1 đến 2.6; ND68 Điều 6 điểm a đến e].


**Điều kiện một khoản chi M9 được trừ** (suy từ ND68 Điều 6 [N]):
1. Loại chi phí có `is_tax_deductible = true`. Các loại sau phải để false: chi không liên quan hoạt động, tiền phạt, chi tiêu cá nhân hoặc gia đình, lương của chủ hộ và thành viên hộ. [N: ND68 Điều 6]
2. Có chứng từ (hóa đơn đầu vào, hoặc bảng kê mua hàng khi người bán không có hóa đơn). [N: ND68 Điều 6; TT152]
3. Nếu **từng lần thanh toán** từ 5 triệu đồng trở lên thì phải có chứng từ thanh toán không dùng tiền mặt (tài khoản ngân hàng, ví điện tử). [N: ND68 Điều 6]
4. Khoản chi ở trạng thái ACTIVE, không bị VOIDED.


Hệ thống thêm cho `Expense` ba trường: `document_type` (HOA_DON, BANG_KE, NONE), `document_ref`, `pit_expense_group` (A, B, C, D, Đ, E, NONE). Bản ghi cũ mặc định `document_type = NONE`, tức **không được trừ** cho đến khi bổ sung. [A: ưu tiên không trừ khi thiếu chứng từ, an toàn hơn về thuế]


**3.6.3 Trường hợp doanh thu cả năm ≤ 1 tỷ**


Hộ chọn phương pháp lợi nhuận mà doanh thu cả năm ≤ 1 tỷ thì cả TNCN và VAT đều bằng 0, không quyết toán. [N: R1] Số đã tạm nộp (nếu có) trở thành khoản nộp thừa. *(v2.4: trường hợp quyết toán khi doanh thu năm ≤ 1 tỷ mà chưa nhập số tạm nộp, xem mục 16, điểm 19.)*


### 3.7 Giảm 30% thuế TNCN (cờ `PIT_REDUCTION_30`, mặc định bật cho kỳ 2026–2027)


```
PIT_sau_giảm_cum = round( PIT_cum × (1 − 0,30) )
```

*(Ghi chú v2.4: `PIT_cum` ở đây là số đã làm tròn theo 3.1; ADR L10 đề xuất làm tròn trên số chưa làm tròn nhưng spec thắng, engine đã sửa theo spec; xem mục 16, điểm 8.)*


Áp dụng:
- Kỳ tính thuế 2026 và 2027, cá nhân cư trú có doanh thu năm ≤ 10 tỷ, không phân biệt phương pháp. Hộ kê khai giảm trên Mẫu số 01 nộp kèm tờ khai từng kỳ (quý, 6 tháng đầu, 6 tháng cuối, năm); cũng được đề nghị giảm khi quyết toán năm. [N: ND398 (bản cổng Chính phủ)]
- Với hộ lợi nhuận: giảm 30% ở cả số tạm nộp quý lẫn số quyết toán, sau đó mới trừ số đã tạm nộp. Thứ tự này là suy luận của agent nghiên cứu [S] và nhóm thiết kế chấp nhận [D]; hệ quả: `[15]` là số tạm nộp **đã giảm**.
- Hiệu lực 29/10/2026, áp dụng cho kỳ 2026 và 2027; kỳ đã khai trước ngày đó mà chưa giảm thì có thể đề nghị giảm khi quyết toán năm. [N: ND398]
- Hộ trên 10 tỷ mất ưu đãi: ngoài phạm vi vì đã khóa ở 3 tỷ.


**Còn lại cần xác nhận:** thứ tự "giảm cả tạm nộp rồi mới trừ vào quyết toán" (dòng [15]) là [D], vì nguyên văn chỉ nói giảm 30% số thuế phải nộp mỗi kỳ.


### 3.8 Các ví dụ chuẩn (dùng làm test vàng)


Tất cả đều doanh thu ngành phân phối (VAT 1%, TNCN 0,5%), không hàng trả lại, đã chạy kiểm tra bằng Decimal.


**Ca A, ≤ 1 tỷ:** doanh thu năm 800 triệu → VAT 0, TNCN 0. Chỉ có thông báo doanh thu 01/TKN-CNKD.


**Ca B, % doanh thu, doanh thu lũy kế Q1 400 triệu, Q2 900 triệu, Q3 1,5 tỷ, Q4 2 tỷ:**


| Quý | VAT lũy kế | VAT quý | TNCN lũy kế | TNCN quý | TNCN lũy kế sau giảm 30% | TNCN quý sau giảm |
|---|---|---|---|---|---|---|
| Q1 | 0 | 0 | 0 | 0 | 0 | 0 |
| Q2 | 0 | 0 | 0 | 0 | 0 | 0 |
| Q3 | 15.000.000 | 15.000.000 | 2.500.000 | 2.500.000 | 1.750.000 | 1.750.000 |
| Q4 | 20.000.000 | 5.000.000 | 5.000.000 | 2.500.000 | 3.500.000 | 1.750.000 |


**Ca C, nhiều ngành (ngoài phạm vi v1, chỉ giữ để mở rộng sau):** phân phối 1,2 tỷ và dịch vụ 0,6 tỷ → VAT `1,2 tỷ×1% + 0,6 tỷ×5% = 42.000.000`; TNCN 4.000.000 (xem 3.5).


**Ca D, lợi nhuận (phần tạm nộp chỉ minh họa theo cách b, phụ thuộc Q1; phần quyết toán không phụ thuộc), doanh thu lũy kế 900 triệu, 1,6 tỷ, 2,4 tỷ, 3 tỷ; chi phí được trừ cả năm 2,4 tỷ:**
- VAT lũy kế: 0, 16.000.000, 24.000.000, 30.000.000.
- Tạm nộp lũy kế: 0, 8.000.000, 12.000.000, 15.000.000; theo quý: 0, 8.000.000, 4.000.000, 3.000.000.
- Quyết toán: `(3 tỷ − 2,4 tỷ) × 15% = 90.000.000`; còn phải nộp `90.000.000 − 15.000.000 = 75.000.000`.
- Có giảm 30%: tổng tạm nộp 10.500.000; quyết toán `90.000.000 × 0,7 = 63.000.000`; còn phải nộp `63.000.000 − 10.500.000 = 52.500.000`.


---


## 4. Mô hình dữ liệu


Các bảng mới dùng kiểu `NUMERIC(20,0)` cho tiền đồng, `UUID` hoặc kiểu khóa hiện có của dự án. Mọi bảng có `store_id` bắt buộc, `created_at`, `updated_at`.

*(Ghi chú v2.4: tên bảng dưới đây ở dạng số ít trong spec gốc; khi triển khai dùng số nhiều (`tax_rule_sets`, `tax_profiles`, `tax_declarations`, `invoice_einvoices`…), bảng luật dùng chung không có `store_id`, `tax_threshold` thành `tax_rule_parameters`; bảng nguồn của dự án dùng BIGINT. Xem mục 16, điểm 1, 2, 3, 4.)*


### 4.1 Bảng luật (cấu hình có nguồn)


`tax_rule_set`: `id`, `code` (ví dụ `HKD_2026_V1`), `effective_from`, `effective_to`, `status` (ACTIVE, DRAFT, RETIRED).


`tax_industry_rate`: `rule_set_id`, `industry_code`, `vat_rate`, `pit_rate`, `vat_source_ref`, `pit_source_ref`, `verification` (N, U, S, D, A), `supported_v1` (bool).


`tax_threshold`: `rule_set_id`, `code` (EXEMPT_1B, PCT_MAX_3B, REDUCTION_MAX_10B), `amount`, `source_ref`, `verification`. *(v2.4: triển khai là `tax_rule_parameters` với `value`, `unit`; mục 16, điểm 2)*


`tax_reduction_program`: `rule_set_id`, `code` (PIT_REDUCTION_30, VAT_REDUCTION_20), `rate`, `valid_from`, `valid_to`, `enabled_default`, `conditions_json`, `source_ref`, `verification`.


Dữ liệu khởi tạo (seeder) lấy đúng bảng 3.2 và mục 3.7, kèm `source_ref` là chuỗi trích dẫn kiểu `"L48 Điều 12.2.b1"`. Không giữ 4 nhóm cũ của seeder; thay thế qua migration.


### 4.2 Hồ sơ thuế cửa hàng theo năm


`tax_profile` (khóa `store_id` + `tax_year`):
- `pit_method` (`REVENUE_PERCENT`, `PROFIT_BASED`), `method_locked_until_year` (bắt buộc khi chọn PROFIT_BASED = năm chọn + 1), `method_source` (CHOSEN, FORCED_OVER_3B).
- `prior_year_revenue` (nhập tay hoặc tính từ năm trước), `business_start_date`, `is_new_business`, `location_code`, `tax_code` (MST hộ). *(v2.4: bỏ `is_new_business` và `tax_code`, đã có ở `stores`; mục 16, điểm 5)*
- `vat_reduction_enabled`, `pit_reduction_enabled`.
- `einvoice_status` (NOT_REQUIRED, OPTIONAL_REGISTERED, REQUIRED_PENDING_REGISTRATION, REGISTERED), `einvoice_deadline`, `einvoice_registered_at`. *(v2.4: ba trường này tính khi đọc, không lưu ở hồ sơ; sự kiện đăng ký lưu theo cửa hàng; mục 16, điểm 6)*


Ràng buộc kiểm tra khi lưu:
- Không cho đổi sang REVENUE_PERCENT nếu `method_locked_until_year ≥ tax_year`. [N: R4]
- Năm sau tự gán `FORCED_OVER_3B` nếu doanh thu năm trước vượt 3 tỷ. [N: R4]

*(v2.5, phương pháp bắt buộc; mục 16 điểm 20 thắng hai dòng trên khi mâu thuẫn:)*
- Doanh thu năm trước > 3 tỷ → năm Y luôn `PROFIT_BASED`, `method_source = FORCED_OVER_3B`. Nếu người dùng đã chọn `PROFIT_BASED` và khóa 2 năm còn phủ năm Y thì giữ `method_source = CHOSEN`.
- Khóa 2 năm (`method_locked_until_year`) chỉ áp cho `CHOSEN`, không áp cho `FORCED_OVER_3B`. *(v2.9: đây là quyết định thiết kế, không phải quy định pháp luật. Nguyên văn ND68 Điều 4 khoản 5 điểm d bắt ổn định 02 năm liên tục kể từ năm đầu tiên áp dụng đối với hộ "đang áp dụng" phương pháp lợi nhuận, không phân biệt tự chọn hay bị buộc. Chưa có văn bản nào nói riêng về hộ bị buộc; xem câu hỏi kế toán 3.2.)*
- Hồ sơ `FORCED_OVER_3B` được gỡ khi dữ liệu doanh thu năm trước được sửa xuống ≤ 3 tỷ.
- `PUT` chọn `PROFIT_BASED` cho năm Y mà hồ sơ năm Y+1 đang `REVENUE_PERCENT` và bị khóa xung đột → HTTP 422.
- Doanh thu năm trước dùng để xét = max(dữ liệu hệ thống, số nhập tay `prior_year_revenue`).


`tax_opening_inventory` (cho hộ chuyển sang phương pháp lợi nhuận): `store_id`, `as_of_date`, `item_name`, `unit`, `quantity`, `unit_value`, `type` (INVENTORY, MACHINE). [N: ND68 Điều 18.4; TT18 Điều 8.3, mẫu 01/BK-HTK]


### 4.3 Tờ khai


`tax_declaration`:
- `id`, `store_id`, `tax_year`, `period_type` (QUARTER, ANNUAL_NOTICE, ANNUAL_SETTLEMENT), `period_no` (1 đến 4 cho quý, 0 cho năm), `form_code` (01/CNKD, 01/TKN-CNKD, 02/CNKD-TNCN-QTT), `amendment_no` (0 là bản gốc), `supersedes_id`.
- `status` (DRAFT, FINALIZED, SUBMITTED), `due_date`, `finalized_at`, `submitted_at`, `submission_ref`.
- `rule_set_id`, `engine_version`, `inputs_hash`, `result_json`, các cột tổng: `revenue_total`, `vat_payable`, `pit_payable`, `pit_reduction_amount`, `deductible_total`, `pit_provisional_suggested`, `pit_provisional_paid`, `pit_overpaid`.


Ràng buộc duy nhất: `(store_id, tax_year, period_type, period_no, amendment_no)`.


`tax_declaration_line`: `declaration_id`, `industry_code`, `revenue_cum`, `revenue_period`, `vat_cum`, `vat_period`, `pit_taxable_revenue`, `pit_cum`, `pit_period`, `expense_group` (cho sổ chi phí quyết toán).


Vòng đời: DRAFT tính lại được; FINALIZED khóa số liệu và lưu `inputs_hash` (băm danh sách hóa đơn, hàng trả lại, chi phí và tham số đầu vào), sửa chỉ bằng cách tạo bản khai bổ sung (`amendment_no + 1`); SUBMITTED đánh dấu thủ công "đã nộp trên cổng thuế" kèm mã tiếp nhận. Riêng khoản nộp bổ sung khi quyết toán TNCN theo lợi nhuận (do tạm nộp thấp hơn số phải nộp) không bị tính tiền chậm nộp. [N: ND68 Điều 10.2.b] Quy tắc chậm nộp cho các trường hợp khai bổ sung khác chưa tìm hiểu, hệ thống không tự tính tiền chậm nộp. [A]


### 4.4 Hóa đơn điện tử


`einvoice_provider_config`: `store_id`, `provider_code` (MOCK), `config_json`.


`invoice_einvoice` (1–1 với `Invoice`, không sửa bảng `Invoice` vì bất biến I-14):
- `invoice_id` (duy nhất), `status` (PENDING, ISSUED, FAILED, NEEDS_ADJUSTMENT, CANCELLED), `series`, `number`, `tax_authority_code`, `issued_at`, `provider_ref`, `error_message`, `attempt_count`, `next_retry_at`, `vat_reduction_noted` (bool). *(v2.4: số lần thử chỉ ở outbox; `NEEDS_ADJUSTMENT` là trường tính; bản ghi riêng cho hóa đơn điều chỉnh; mục 16, điểm 7)*


`einvoice_outbox`: hàng đợi gửi (`invoice_id`, `payload`, `attempt`, `next_attempt_at`, `state`).


Nguồn nghĩa vụ: [N] ND254 Điều 6.1.a, 6.1.c, 6.1.đ: hộ có doanh thu năm trên 1 tỷ phải dùng hóa đơn điện tử có mã của cơ quan thuế hoặc hóa đơn từ máy tính tiền kết nối cơ quan thuế; hộ không thuộc diện bắt buộc vẫn được đăng ký. [N] ND141 Điều 1 (viết lại khoản 5 Điều 8 ND68): hộ đang ≤ 1 tỷ mà vượt 1 tỷ trong năm phải đăng ký **trong 30 ngày kể từ ngày cuối cùng của kỳ tính thuế** có doanh thu lũy kế vượt; "kỳ tính thuế" của hộ là quý [N: R11], nên hạn = ngày cuối quý + 30 ngày. Hóa đơn có mã lập qua hệ thống cơ quan thuế hoặc nhà cung cấp dịch vụ [N: ND254 Điều 12]; hộ không thuộc đối tượng của Điều 13 (hóa đơn không mã dành cho doanh nghiệp).


---


## 5. Kiến trúc


### 5.1 Thành phần


```
modules/tax/
 rules/        # đọc bảng luật, tra cứu theo kỳ  (không logic nghiệp vụ)
 engine/       # hàm thuần: nhận số liệu → trả kết quả. KHÔNG truy cập DB
 collector/    # truy vấn Invoice, ReturnOrder, Expense, StockMovement → số liệu đầu vào cho engine
 service/      # profile, tính nháp, finalize, amend, cảnh báo
 einvoice/     # giao diện provider + adapter MOCK + outbox
 books/        # sổ S1a, S2a đến S2e; bảng kê 01/BK-STK, 01/BK-HTK
 api/          # controller + schema
```


Lý do tách engine thuần: có thể kiểm thử bằng bảng ví dụ không cần cơ sở dữ liệu, và kết quả tái lập được từ `inputs_hash`. [D]


### 5.2 Luồng tính


1. `collector` gom doanh thu theo (ngành, quý, `is_vat_reduced_20`) từ hóa đơn đã COMPLETED trừ hàng trả lại, gom giá vốn và chi phí được trừ theo nhóm [10a] đến [10e].
2. `engine.compute(profile, rule_set, quarterly_inputs)` trả: lũy kế và số quý của VAT, TNCN, tạm nộp, giảm 30%, quyết toán.
3. `service` lưu kết quả vào `tax_declaration` (DRAFT) và các dòng chi tiết.
4. Người dùng xem, **finalize** (khóa), sau đó đánh dấu SUBMITTED.


### 5.3 Giao diện API (đường dẫn tương đối)

*(Ghi chú v2.4: bảng dưới là bản gốc. Triển khai dùng danh từ số nhiều (`/tax/profiles/{year}`, `/tax/einvoices/...`), thêm các endpoint bổ sung, và `GET` hồ sơ chỉ cần `tax.view`; danh sách đầy đủ ở mục 16, điểm 9 và 10.)*


| Phương thức | Đường dẫn | Mục đích | Quyền |
|---|---|---|---|
| GET | `/tax/summary?year=` | Tổng quan: doanh thu lũy kế, tỷ lệ so mốc, thuế ước tính | `tax.view` |
| GET, PUT | `/tax/profile/{year}` | Xem và cập nhật hồ sơ thuế | `tax.manage` |
| POST | `/tax/declarations/preview` | Tính nháp theo kỳ, không lưu | `tax.view` |
| POST | `/tax/declarations` | Tạo hoặc tính lại bản DRAFT | `tax.manage` |
| POST | `/tax/declarations/{id}/finalize` | Khóa số liệu | `tax.manage` |
| POST | `/tax/declarations/{id}/amend` | Tạo bản khai bổ sung | `tax.manage` |
| POST | `/tax/declarations/{id}/submitted` | Ghi nhận đã nộp | `tax.manage` |
| GET | `/tax/declarations/{id}/export?format=xlsx` | Bảng đối chiếu tờ khai | `tax.view` |
| GET | `/tax/declarations/{id}/export?format=docx&overpaid_action=refund\|offset` | Thông báo năm (01/TKN-CNKD): `refund` điền số nộp thừa vào [49], `offset` vào [50]; bỏ tham số thì chỉ tích ô đề nghị hoàn thuế khi có số thừa | `tax.view` |
| GET | `/tax/declarations/{id}/overpaid` | Số thuế đã nộp thừa của năm cho thông báo năm: `{vat, pit, total}` (thuế các quý đã ghi nhận nộp trừ số thuế cả năm); loại khác trả 0 | `tax.view` |
| GET | `/tax/books/{code}?from=&to=` | Sổ S1a, S2a đến S2e | `tax.view` |
| GET | `/tax/einvoice/missing` | Hóa đơn chưa có hóa đơn điện tử | `tax.view` |
| POST | `/tax/einvoice/{invoice_id}/retry` | Gửi lại | `tax.manage` |


Quyền: dùng `tax.manage` đã có trong `core/permissions.py` nhưng chưa dùng; đề xuất thêm `tax.view` cho vai trò chỉ xem. [A] *(v2.4: mặc định chỉ ADMIN có cả hai cờ, ủy quyền được cho MANAGER; thuê bao EXPIRED chặn mọi thao tác ghi; mục 16, điểm 14 và 15)*


Mọi truy vấn lọc theo `store_id` của người dùng. Module cũ không lọc theo cửa hàng nên bị thay. [fact code]


---


## 6. Logic ngưỡng và cảnh báo


| Điều kiện | Hành động |
|---|---|
| Doanh thu lũy kế ≥ 80% của 1 tỷ | Cảnh báo "sắp chạm mốc không chịu thuế", gợi ý đăng ký hóa đơn điện tử |
| Doanh thu lũy kế > 1 tỷ lần đầu trong năm | Đặt `einvoice_status = REQUIRED_PENDING_REGISTRATION`, `einvoice_deadline = ngày cuối quý hiện tại + 30 ngày`; chuyển nghĩa vụ VAT và TNCN sang tính *(v2.4: hai giá trị này được tính khi đọc, không ghi; mục 16, điểm 6)* |
| Đầu năm (hoặc khi tạo hồ sơ thuế năm) mà `prior_year_revenue` > 1 tỷ | Đặt ngay `einvoice_status = REQUIRED_PENDING_REGISTRATION` nếu chưa REGISTERED; hạn đăng ký hiển thị = ngày đầu năm + 30 ngày [D]; cảnh báo nghiêm trọng khi quá hạn *(v2.5: quá hạn khi ngày hôm nay > hạn đăng ký; đúng ngày hạn chưa quá hạn; mục 16 điểm 21)*. Nếu `prior_year_revenue` trống thì yêu cầu người dùng nhập |
| Doanh thu lũy kế ≥ 80% của 3 tỷ | Cảnh báo "sắp phải chuyển sang phương pháp lợi nhuận" |
| Doanh thu lũy kế > 3 tỷ | Vẫn tính các quý theo tỷ lệ, hiện cảnh báo `OVER_PCT_MAX` (mức WARNING, không chặn); nếu cuối năm vẫn trên 3 tỷ thì năm sau mới phải theo lợi nhuận và bị chặn bằng `FORCED_OVER_3B` *(v2.9, thay quy tắc v2.4; mục 16, điểm 16)* |
| Quá hạn đăng ký hóa đơn điện tử mà chưa REGISTERED | Cảnh báo nghiêm trọng, hiển thị số hóa đơn thiếu |
| Snapshot VAT hoặc TNCN trên dòng hóa đơn khác bảng luật | Cảnh báo kiểm toán |


Nguồn: mốc 1 tỷ [N: ND141]; mốc 3 tỷ [N: ND68 Điều 4.5]; hạn 30 ngày [N: ND141; kỳ tính thuế = quý theo R11]; ngưỡng cảnh báo 80% [A]. Quy tắc doanh thu năm trước trên 1 tỷ là [D]: ND254 Điều 6.1.đ chỉ ghi "doanh thu năm trên 01 tỷ đồng", không nói rõ tính theo năm nay hay năm trước; chọn cách chặt hơn (bắt buộc từ đầu năm) để tránh bán thiếu hóa đơn; hạn 30 ngày từ đầu năm là suy luận theo hạn của ND141.


---


## 7. Sổ sách và bảng kê


Ánh xạ từ dữ liệu hiện có sang mẫu sổ theo TT 152. [N: TT152 Điều 6, các mẫu S1a, S2a đến S2e]. Việc ánh xạ từng cột chi tiết chưa làm; sẽ làm khi lập trình.


| Sổ | Dùng cho | Dữ liệu nguồn |
|---|---|---|
| S1a-HKD | Hộ ≤ 1 tỷ | Hóa đơn COMPLETED theo ngày |
| S2a-HKD | VAT và TNCN theo % | Doanh thu theo ngành, theo ngày |
| S2b-HKD | Sổ doanh thu (hộ nộp theo lợi nhuận) | Hóa đơn theo nhóm ngành |
| S2c-HKD | Chi tiết doanh thu, chi phí | Hóa đơn và chi phí M9 |
| S2d-HKD | Chi tiết vật liệu, dụng cụ, sản phẩm, hàng hóa | Biến động kho (`post_stock_movement`) |
| S2e-HKD | Chi tiết tiền | Giao dịch tài khoản (`post_transaction`) |
| 01/BK-STK | Thông báo số tài khoản, ví điện tử | Bảng tài khoản M-tài khoản (loại bank, ewallet) |
| 01/BK-HTK | Bảng kê hàng tồn kho, máy móc (chuyển tiếp một lần, mục 16 điểm 24) | `tax_opening_inventory_items` (tên cũ `tax_opening_inventory`, mục 16 điểm 1); đặc tả ghi dữ liệu: `m11-opening-inventory.md` |


**Quy tắc đã chốt khi triển khai S7 (v2.7): xem mục 16 điểm 43 đến 49** (cảnh báo trùng giá vốn, S2d, dòng thuế tham khảo, S2c khi không có bộ luật, ma trận quyền theo sổ, giới hạn xuất xlsx, tồn đầu kỳ). Ánh xạ cột chi tiết đã làm ở `backend/app/modules/tax/books/`.


Nguồn mẫu 01/BK-STK [N: TT18 Điều 4.1.đ] và 01/BK-HTK [N: TT18 Điều 8.3]. Hộ lưu sổ điện tử được và giữ 5 năm. [N: TT152]


Xuất file: bản đầu là Excel đối chiếu theo cột chỉ tiêu của mẫu 01/CNKD, 01/TKN-CNKD, 02/CNKD-TNCN-QTT. File XML nộp thuế chỉ làm khi có mẫu chính thức từ HTKK. Mẫu 01/CNKD ở TT 50 chia theo 6 nhóm ngành, từng địa điểm; cột chính xác của bản TT 50 cần xác nhận lại khi lập trình. [N: TT50; TT89 ghi chú mẫu]


---


## 8. Hóa đơn điện tử, giao diện nhà cung cấp và bộ mô phỏng


Giao diện provider:


```
issue(invoice)  -> {status, series, number, tax_authority_code, provider_ref}
adjust(invoice, return_order) -> {...}
replace(invoice, new_invoice) -> {...}      # hóa đơn thay thế [N: TT91 Điều 10.1.b.2]
notify_error(invoice, reason) -> {...}      # thông báo hóa đơn sai không phải lập lại, Mẫu 04/SS-HĐĐT [N: TT91 Điều 10.1.a]
status(provider_ref) -> {...}
```


Bộ mô phỏng `MOCK`: sinh số, ký hiệu và mã cơ quan thuế giả có tiền tố rõ ràng "MOCK-", có thể cấu hình tỷ lệ lỗi và độ trễ để kiểm thử hàng đợi.


Quy tắc:
1. *(v2.6: sửa theo mục 16, điểm 38.)* Chỉ tạo bản ghi `invoice_einvoices` khi đăng ký với nhà cung cấp **đã được tiếp nhận** (theo ADR Q-G); không tạo theo `einvoice_status` REQUIRED hay OPTIONAL đơn thuần. Hóa đơn bán trước thời điểm đó không có bản ghi và hiện ở danh sách "missing". Việc bán hàng **không bị chặn** nếu gửi lỗi; hóa đơn vào hàng đợi để thử lại và hiển thị cảnh báo "chưa phát hành hóa đơn". [A: văn bản không quy định việc bán tiếp hay dừng khi lỗi (ND254 Điều 14 chỉ quy định cách xử lý sự cố, đã đọc hết). Căn cứ cho thiết kế hàng đợi: hóa đơn từ máy tính tiền "cuối ngày gửi dữ liệu … đến cơ quan thuế" [N: ND254 Điều 15.3], hóa đơn từ máy tính tiền không bắt buộc chữ ký số [N: ND254 Điều 8.9.b]. Chặn bán khi mạng lỗi làm hỏng vận hành, ghi nhận là rủi ro ở mục 12]
2. Sự cố: lỗi nhà cung cấp thì nhà cung cấp phải khắc phục và hỗ trợ lập hóa đơn trong thời gian ngắn nhất; bất khả kháng thì lập và gửi trong 3 ngày làm việc sau khi khắc phục kèm ghi sổ và lưu chứng từ. [N: ND254 Điều 14.3, 14.5, 14.6] Hệ thống: trạng thái FAILED có `next_retry_at`, ghi lý do và thời điểm sự cố để làm chứng từ; chỉ báo cáo hóa đơn quá hạn, không tự lập bù. Hóa đơn bán trước khi đăng ký có hiệu lực: không có điều khoản cho phép hoặc bắt xuất bù, hệ thống chỉ báo cáo. [D]
3. Hàng trả lại với hóa đơn đã ISSUED chuyển trạng thái `NEEDS_ADJUSTMENT` *(v2.4: là trường tính, bản gốc vẫn ISSUED; mục 16, điểm 7)*; người bán lập hóa đơn điều chỉnh có dòng "Điều chỉnh cho hóa đơn Mẫu số… ký hiệu… số… ngày…", giá trị giảm ghi số âm, và với hóa đơn có mã phải được cơ quan thuế cấp mã. [N: TT91 Điều 10.1.b.1, 10.5.c.1, 10.6.e, 10.7] Hóa đơn lập sai nhưng không sai MST, số tiền, thuế suất, hàng hóa thì không lập lại, chỉ thông báo cơ quan thuế theo Mẫu 04/SS-HĐĐT. [N: TT91 Điều 10.1.a] Hóa đơn điều chỉnh/thay thế theo từng lần phát sinh qua đơn đề nghị Mẫu 06/ĐN-PSĐT. [N: TT91 Điều 10.7]
4. Giảm VAT 20% chỉ khi `status = ISSUED` và `vat_reduction_noted = true`. [N: ND174 Điều 1]
5. Cơ quan thuế tự lập tờ khai gợi ý từ dữ liệu hóa đơn điện tử; hộ vẫn chịu trách nhiệm số khai. [N: ND68 Điều 8; chi tiết cơ chế là S]. Hệ thống đối chiếu tổng doanh thu POS với tổng hóa đơn điện tử ISSUED theo quý, báo lệch. Ba nguyên nhân lệch cần xử lý: hóa đơn chưa gửi thành công, doanh thu ngoài POS (sàn thương mại điện tử), hóa đơn điều chỉnh thiếu tham chiếu. [S: gợi ý của agent nghiên cứu]


---


## 8A. Dịch vụ mô phỏng nhà cung cấp hóa đơn điện tử (`einvoice-mock`)


### 8A.1 Mục tiêu và nguyên tắc


- Là **một service độc lập** (FastAPI, container riêng trong docker compose, cơ sở dữ liệu riêng). Backend POS chỉ gọi qua HTTP bằng lớp `HttpEinvoiceProvider` cài đặt giao diện provider ở mục 8. Đổi sang nhà cung cấp thật chỉ phải viết thêm một lớp cài đặt giao diện. [D]
- Mô phỏng gộp hai vai trò thật trong một service nhưng tách hai module nội bộ: (1) **tổ chức cung cấp dịch vụ hóa đơn điện tử** (nhận, kiểm tra, lưu, tra cứu) và (2) **hệ thống cấp mã của cơ quan thuế** (cấp mã giả). Luồng thật làm chuẩn: người bán lập, ký số, gửi cơ quan thuế cấp mã, rồi gửi người mua. [N: ND254 Điều 12.1.b, 12.2, 12.3]
- Hóa đơn từ máy tính tiền: dữ liệu được gửi đến cơ quan thuế vào **cuối ngày**. [N: ND254 Điều 15.3] Mock có chế độ lô cuối ngày cho loại hóa đơn này (xem 8A.4).
- Mọi dữ liệu do mock sinh ra có tiền tố `MOCK-` và không có giá trị pháp lý. Giao diện hiển thị nhãn "MÔ PHỎNG" trên hóa đơn.


### 8A.2 Giao diện HTTP (đường dẫn tương đối, JSON)


| Phương thức | Đường dẫn | Mục đích |
|---|---|---|
| POST | `/v1/registrations` | Đăng ký sử dụng hóa đơn điện tử của cửa hàng (mô phỏng tờ khai đăng ký, trả "tiếp nhận hoặc không tiếp nhận") |
| GET | `/v1/registrations/{store_tax_code}` | Trạng thái đăng ký |
| POST | `/v1/invoices` | Phát hành hóa đơn. Bắt buộc header `Idempotency-Key` |
| GET | `/v1/invoices/{provider_ref}` | Tra cứu một hóa đơn |
| GET | `/v1/invoices?from=&to=&status=` | Liệt kê hóa đơn đã phát hành, dùng để đối chiếu với doanh thu POS (mục 8 quy tắc 5) |
| POST | `/v1/invoices/{provider_ref}/adjust` | Hóa đơn điều chỉnh (hàng trả lại), giá trị ghi số âm |
| POST | `/v1/invoices/{provider_ref}/replace` | Hóa đơn thay thế |
| POST | `/v1/invoices/{provider_ref}/error-notice` | Thông báo hóa đơn sai không phải lập lại |
| POST | `/v1/batches/close-day` | Đóng lô cuối ngày cho hóa đơn máy tính tiền |
| GET, PUT | `/v1/admin/fault-profile` | Xem và đặt chế độ lỗi (8A.5) |
| GET | `/v1/health` | Kiểm tra sống |


Luật tham chiếu cho điều chỉnh và thay thế: hóa đơn điều chỉnh phải có dòng "Điều chỉnh cho hóa đơn Mẫu số… ký hiệu… số… ngày… tháng… năm"; hóa đơn thay thế có dòng "Thay thế cho hóa đơn…"; giá trị điều chỉnh giảm ghi số âm. [N: TT91 Điều 10.1.b, 10.6.c]


### 8A.3 Trạng thái hóa đơn trong mock và ánh xạ sang POS


| Trạng thái mock | Ý nghĩa | Trạng thái `invoice_einvoice` ở POS |
|---|---|---|
| RECEIVED | Đã nhận, chưa kiểm tra | PENDING |
| ISSUED | Đã kiểm tra, đã cấp mã giả (hoặc đã vào lô cuối ngày) | ISSUED |
| REJECTED | Thiếu hoặc sai nội dung bắt buộc, cửa hàng chưa đăng ký | FAILED (không thử lại, cần sửa dữ liệu) |
| ADJUSTED | Đã có hóa đơn điều chỉnh | NEEDS_ADJUSTMENT chuyển thành ISSUED cho hóa đơn điều chỉnh |
| REPLACED | Đã có hóa đơn thay thế | CANCELLED (cho bản gốc) |


Lỗi mạng, timeout, 5xx: POS giữ PENDING hoặc FAILED có thể thử lại, `attempt_count` tăng và `next_retry_at` theo hàm lùi (backoff). [D] *(v2.4: hai trường này nằm ở `einvoice_outbox` (`attempt`, `next_attempt_at`); mục 16, điểm 7)*


### 8A.4 Các kiểm tra mock thực hiện


- Nội dung bắt buộc của hóa đơn từ máy tính tiền: tên, địa chỉ, mã số thuế người bán; tên hàng, đơn giá, số lượng, giá thanh toán; thời điểm lập hóa đơn; mã (hoặc dữ liệu truy xuất). Thông tin người mua chỉ khi người mua yêu cầu. [N: ND254 Điều 10.4]
- Hóa đơn từ máy tính tiền không bắt buộc chữ ký số, nên mock không đòi chữ ký. [N: ND254 Điều 8.9.b]
- Cửa hàng chưa đăng ký hoặc đăng ký chưa được tiếp nhận thì hóa đơn bị REJECTED.
- Điều chỉnh và thay thế phải tham chiếu hóa đơn gốc đã ISSUED; điều chỉnh giảm phải có giá trị âm và không vượt giá trị còn lại của hóa đơn gốc. [A: ràng buộc kiểm thử, luật không nêu cụ thể]
- Lỗi các nội dung không ảnh hưởng đến MST, số tiền, thuế suất, hàng hóa chỉ cần thông báo, không phải lập lại. [N: TT91 Điều 10.1.a]
- Idempotency: gọi lại cùng `Idempotency-Key` trả đúng kết quả lần đầu, không sinh hóa đơn trùng. [D]
- Dữ liệu giả: số hóa đơn tăng dần theo ký hiệu, mã cấp là chuỗi băm có tiền tố `MOCK-`. Cấu trúc ký hiệu và mẫu số thật (TT91 Điều 4, chữ "M" cho hóa đơn từ máy tính tiền) chỉ mô phỏng đơn giản. [A]


### 8A.5 Chế độ lỗi (`fault-profile`)


| Cấu hình | Mô phỏng |
|---|---|
| `latency_ms` | Độ trễ cố định hoặc ngẫu nhiên |
| `error_rate` | Tỷ lệ trả 5xx ngẫu nhiên |
| `timeout_rate` | Nhận yêu cầu rồi không trả lời |
| `reject_rate` | Từ chối do dữ liệu (REJECTED) |
| `tax_system_down` | Hệ thống cấp mã gián đoạn: mock trả 503 kèm thông báo phạm vi và thời gian dự kiến, khi phục hồi thì xử lý lại hàng đợi. Mô phỏng ND254 Điều 14.2 [N] |
| `outage_window` | Gián đoạn theo khung giờ định trước, để thử hàng đợi thử lại |


Chế độ `force_majeure` đánh dấu hóa đơn gửi trễ vì bất khả kháng: mock chấp nhận gửi trong 3 ngày làm việc sau khi khắc phục và ghi cờ `late_reason`. [N: ND254 Điều 14.5, 14.6]


### 8A.6 Những phần thật mà đồ án không làm được và cách xử lý


| # | Phần thật | Vì sao đồ án không làm được | Mock xử lý thế nào | Ghi trong báo cáo |
|---|---|---|---|---|
| 1 | Kết nối cơ quan thuế thật, mã cơ quan thuế thật | Phải đăng ký qua tổ chức cung cấp dịch vụ hoặc Cổng dịch vụ công; hệ thống thuế đối chiếu thông tin (kể cả sinh trắc học) của đại diện hộ [N: TT91 Điều 6.1, 6.2.a] | Cấp mã giả có tiền tố `MOCK-`; đăng ký là thao tác nội bộ | Mã không có giá trị pháp lý |
| 2 | Chữ ký số | Cần chứng thư số hợp lệ; hóa đơn có mã của cơ quan thuế phải ký số [N: ND254 Điều 12.1.a] | Không ký, hoặc ghi một giá trị băm giả để minh họa | Không chứng minh được tính toàn vẹn pháp lý |
| 3 | Định dạng dữ liệu chuẩn và cách truyền nhận | Hóa đơn là XML, gồm thành phần nghiệp vụ, chữ ký số, và mã cơ quan thuế; thành phần nghiệp vụ do Cục Thuế công bố riêng [N: TT91 Điều 3.1 đến 3.3]. Chưa có bản định dạng này trong tài liệu của dự án | Dùng JSON đơn giản theo các trường ở 8A.4 | Không tương thích với hệ thống thuế thật |
| 4 | Kết nối trực tiếp đến Cục Thuế | Yêu cầu kênh thuê riêng hoặc MPLS VPN, dịch vụ Web có mã hóa, giao thức SOAP [N: TT91 Điều 3.4]; áp dụng cho tổ chức kinh tế, không phải hộ | Không mô phỏng; hộ đi qua nhà cung cấp dịch vụ | Ngoài phạm vi |
| 5 | Điều kiện hạ tầng của nhà cung cấp dịch vụ | Trung tâm dữ liệu chính và dự phòng cách tối thiểu 20 km, chống tấn công, sao lưu, ghi nhật ký nhận truyền [N: TT91 Điều 12] | Một service, một cơ sở dữ liệu, có nhật ký yêu cầu nhưng không dự phòng | Không có độ sẵn sàng như hệ thống thật |
| 6 | Máy tính tiền theo đúng định nghĩa pháp luật | Định nghĩa rộng ("hệ thống tính tiền … lưu trữ giao dịch bán hàng, số liệu bán hàng") nên phần mềm POS có thể thuộc diện [N: ND254 Điều 3.3, 3.4], nhưng dữ liệu phải chuyển đến cơ quan thuế theo định dạng chuẩn thật | POS gọi mock như thể là kênh truyền đó | Nêu rõ chưa có chứng nhận hay kết nối thật |
| 7 | Tra cứu hóa đơn và đối soát với cơ quan thuế | Cơ quan thuế tự lập tờ khai gợi ý từ dữ liệu hóa đơn điện tử; hệ thống thuế thật không truy cập được | Mock có `GET /v1/invoices` để đối chiếu doanh thu POS | Đối chiếu chỉ là nội bộ |
| 8 | Xử lý sự cố thực tế | Sự cố của hệ thống thuế, của nhà cung cấp, bất khả kháng có quy định riêng [N: ND254 Điều 14] | Mô phỏng bằng `fault-profile` | Chỉ minh họa luồng, không thay thế thủ tục thật |
| 9 | Cấp hóa đơn theo từng lần phát sinh, xử lý hóa đơn rủi ro cao | Do cơ quan thuế duyệt (Mẫu 06/ĐN-PSĐT) [N: TT91 Điều 10.7] | Không làm | Ngoài phạm vi |


### 8A.7 Kiểm thử liên quan


1. Gọi phát hành khi `error_rate = 100%`: hóa đơn POS ở PENDING, hàng đợi thử lại; tắt lỗi thì hóa đơn được gửi, không trùng (idempotency).
2. Trả hàng với hóa đơn ISSUED: sinh hóa đơn điều chỉnh giá trị âm, kỳ tính vào ngày trả hàng (R14).
3. `tax_system_down` rồi phục hồi: hàng đợi tự xả, không bán trùng, không mất hóa đơn.
4. Đối chiếu tổng doanh thu POS trong quý với tổng hóa đơn ISSUED của mock, báo lệch khi cố ý thiếu một hóa đơn.
5. Cửa hàng chưa đăng ký: REJECTED, POS hiển thị lỗi, không thử lại.


---


## 9. Giao diện người dùng (mức tổng quát)


Chi tiết màn hình sẽ viết riêng sau khi phần backend được duyệt.
- Màn tổng quan thuế: doanh thu lũy kế, thanh tiến độ so mốc 1 tỷ và 3 tỷ, nhóm hiện tại, thuế ước tính quý này, cảnh báo.
- Màn hồ sơ thuế: chọn phương pháp, năm bắt đầu, khóa 2 năm, bật tắt giảm thuế.
- Danh sách tờ khai: trạng thái, hạn nộp, nút khóa, nút ghi nhận đã nộp.
- Màn hóa đơn điện tử: số hóa đơn chờ, lỗi, nút gửi lại.
- Màn sổ sách: chọn sổ, khoảng ngày, xuất Excel.


---


## 10. Kiểm thử và tiêu chí chấp nhận


### 10.1 Kiểm thử engine (không cần cơ sở dữ liệu)
1. Bốn ca vàng ở mục 3.8 (A, B, C, D) khớp tuyệt đối từng đồng.
2. Tính chất: tổng số quý bằng lũy kế cuối năm; kết quả không đổi khi gọi lại (idempotent); lũy kế không giảm khi không có hàng trả lại.
3. Biên mốc: doanh thu đúng 1.000.000.000 → thuế 0; 1.000.000.001 → VAT `round(0,01 × 1.000.000.001)` và TNCN theo % `round(0,005 × 1)`.
4. Làm tròn: ca có phần thập phân 0,5 → làm tròn lên, kiểm tra theo `ROUND_HALF_UP`.
5. Hàng trả lại làm lũy kế rơi dưới 1 tỷ → VAT quý âm, có cảnh báo.
6. Giảm 30% và 20%: bật, tắt, hết hạn theo ngày.
7. (Ngoài phạm vi v1) Nhiều ngành: thuật toán phân bổ khoản trừ đúng thứ tự (ví dụ ca C).


### 10.2 Kiểm thử service và dữ liệu
1. Biên múi giờ: hóa đơn lúc 23:59:59 ngày 31/3 giờ VN tính Q1; 00:00:00 ngày 01/4 tính Q2.
2. Chỉ tính hóa đơn COMPLETED; bỏ hóa đơn PENDING_PAYMENT, CANCELLED.
3. Không cộng COMBO_PARENT; tổng doanh thu bằng tổng thanh toán trừ giảm giá.
4. Lọc đúng `store_id`: dữ liệu cửa hàng khác không lẫn vào.
5. Chi phí: khoản thiếu chứng từ, khoản từ 5 triệu trả tiền mặt, khoản VOIDED không được trừ.
6. Khóa phương pháp 2 năm, ép phương pháp khi năm trước vượt 3 tỷ.
7. Finalize: kết quả không đổi sau khi thêm hóa đơn mới; muốn đổi phải khai bổ sung.
8. Phân quyền: người không có `tax.manage` không finalize được.


### 10.3 Tiêu chí chấp nhận
- Chạy đủ 4 ca vàng và bộ kiểm thử trên cả cơ sở dữ liệu thật (docker) lẫn kiểm thử đơn vị.
- Mọi tham số luật có `source_ref` và `verification` hiển thị được trong trang cấu hình.
- Đối chiếu thủ công 2 quý mẫu với dữ liệu thật của cửa hàng demo.
- Migration chạy được lên xuống (`alembic upgrade` và `downgrade`).


---


## 11. Câu hỏi pháp lý còn mở


Mỗi mục là một giả định đã đưa vào cấu hình. Sai thì chỉ sửa cấu hình hoặc một hàm, không phải viết lại.


| # | Câu hỏi | Giả định hiện tại | Rủi ro nếu sai | Đã tìm ở đâu |
|---|---|---|---|---|
| Q1 | Tạm nộp TNCN theo lợi nhuận: "thuế suất" là 15% hay tỷ lệ ngành; có trừ 1 tỷ không | Mặc định `INDUSTRY_RATE_ON_REVENUE`, tính tự động nhưng chỉ là gợi ý có lưu ý (xem 3.6.1) | Số tạm nộp lệch, không ảnh hưởng số quyết toán | ND68 Điều 10.2.b [N]; ND253, TT18, TT50, TT89 không giải thích thêm |
| Q2 | ~~"Kỳ tính thuế" trong hạn 30 ngày đăng ký hóa đơn điện tử~~ **Đã giải quyết** | Kỳ khai của hộ là quý | Không còn | ND68 Điều 8.1.a, 9.2; TT89 Điều 19.1 [N] |
| Q3 | ~~Quý vượt mốc 1 tỷ tính từ quý nào~~ **Đã giải quyết một phần**: hộ khai "kể từ quý phát sinh doanh thu" vượt mốc | Tính ngay quý vượt, trên toàn bộ doanh thu lũy kế | Số thuế quý vượt lệch nếu cơ quan thuế hướng dẫn khác | ND68 Điều 8.1.a, 9.2 [N] |
| Q4 | ~~Hàng trả lại trừ vào kỳ nào~~ **Đã giải quyết:** kỳ phát sinh hóa đơn điều chỉnh | Kỳ lập hóa đơn điều chỉnh = kỳ trả hàng | Không còn | TT91 Điều 10.5.c.1, 10.6.đ [N] |
| Q5 | Hóa đơn bán trước khi đăng ký hóa đơn điện tử có phải xuất bù | Không tự xuất bù, chỉ báo cáo | Cần tư vấn pháp lý nếu bị kiểm tra | ND254 Điều 14 [N] chỉ có ngoại lệ bất khả kháng 3 ngày làm việc |
| Q6 | ~~Nội dung NĐ 398~~ **Đã giải quyết** (bản cổng Chính phủ); còn lại thứ tự giảm tạm nộp rồi quyết toán | Giảm 30% cả tạm nộp lẫn quyết toán | Số tạm nộp quý lệch | ND398 [N] |
| Q7 | Danh mục hàng không được giảm VAT 20% (Phụ lục I, II NĐ 174) | Mỗi sản phẩm có `vat_reduction_status` (ELIGIBLE, EXCLUDED, UNREVIEWED); UNREVIEWED coi như không giảm; có công cụ đặt hàng loạt theo nhóm hàng; cờ mặc định tắt. Không đảo thành "mặc định được giảm" vì điều kiện là hàng thuộc diện thuế suất 10% và không nằm trong danh mục loại trừ (ND174 Điều 1.1, 1.1.c) | Giảm sai số thuế VAT; chỉ còn hiệu lực đến 31/12/2026 | ND174 Điều 1 [N]; phụ lục I (theo mã HS) và II (hàng chịu thuế tiêu thụ đặc biệt) nằm trong OCR, chưa phân tích |
| Q10 | Được bán tiếp hay phải dừng khi hóa đơn điện tử không phát hành được | Bán tiếp, đưa hóa đơn vào hàng đợi | Vi phạm nghĩa vụ lập hóa đơn khi bán | ND254 Điều 9, 14, 15 [N] không có điều nào nói về cho phép hay cấm bán khi hóa đơn không phát hành được; cần hỏi cơ quan thuế hoặc nhà cung cấp |
| Q8 | VAT của nhóm cho thuê tài sản và nội dung số | Không hỗ trợ trong v1 | Không áp dụng cho cửa hàng bán lẻ | L48 Điều 12.2 chưa ánh xạ hai nhóm |
| Q9 | Chi phí hàng hóa nhập có cần chứng từ, thanh toán không dùng tiền mặt từ 5 triệu | Chấp nhận giá vốn bình quân của hàng đã bán, chưa kiểm tra chứng từ nhập | Chi phí [10a] có thể bị cơ quan thuế loại | ND68 Điều 6 [N]; mô hình nhập hàng hiện có chưa rà lại |


---


## 12. Giới hạn đã biết và rủi ro


1. **Không chặn bán khi hóa đơn điện tử lỗi** (mục 8), trade-off giữa tuân thủ và vận hành. Cần duyệt.
2. **Bộ mô phỏng không có giá trị pháp lý.** Nghĩa vụ hóa đơn điện tử thật phải qua nhà cung cấp được cấp phép; đồ án ghi rõ giới hạn này.
3. **Không có tư vấn thuế.** Mọi số liệu là ước tính từ dữ liệu bán hàng; hộ chịu trách nhiệm số khai. [N: ND68 Điều 8]
4. **Văn bản có thể thay đổi.** Mốc 1 tỷ đã đổi một lần (500 triệu lên 1 tỷ). Vì vậy mọi tham số nằm trong bảng luật có phiên bản và kỳ hiệu lực.
5. **Giảm 20% VAT hết hạn 31/12/2026.** Cờ tự tắt sau ngày đó.
6. **Tạm nộp TNCN theo lợi nhuận** chưa có văn bản làm rõ nghĩa "thuế suất" và việc trừ 1 tỷ (Q1).


(Phạm vi một cửa hàng một hộ đã chốt, không còn nằm trong danh sách rủi ro; xem mục 1.2.)


---


## 13. Kế hoạch triển khai (sau khi duyệt)


| Bước | Nội dung | Kết quả kiểm thử |
|---|---|---|
| 1 | Migration và seeder bảng luật, hồ sơ thuế; bỏ seeder 4 nhóm cũ | Migration lên xuống chạy được |
| 2 | Engine thuần và 4 ca vàng | Tất cả test mục 10.1 đạt |
| 3 | Collector đọc `Invoice`, `ReturnOrder`, `Expense` | Test mục 10.2 (1 đến 5) |
| 4 | Mở rộng `Expense` (chứng từ, nhóm chi phí) | Test mục 10.2 (5) |
| 5 | Service tờ khai, finalize, amend, API, phân quyền | Test mục 10.2 (6 đến 8) |
| 6 | Hóa đơn điện tử: giao diện, MOCK, outbox, báo cáo thiếu | Test hàng đợi và thử lại |
| 7 | Sổ S1a đến S2e, 01/BK-STK, 01/BK-HTK, xuất Excel | Đối chiếu thủ công |
| 8 | Giao diện Android (màn ở mục 9) | Duyệt riêng |


Dọn dẹp song song: xóa module cũ `tax_compliance` (bảng `Order`, `is_reconciled`, XML `/tmp`), cập nhật tài liệu hệ thống.


---


## 14. Điểm cần người duyệt quyết định

*(Ghi chú v2.4: các mục 14.2, 14.3, 14.4 thuộc bản đã duyệt; mục 16, điểm 18.)*


1. (Đã quyết định) Tạm nộp TNCN theo lợi nhuận (Q1): tự tính theo cách b, chỉ là gợi ý có lưu ý; quyết toán lấy số đã nộp thực tế do người dùng nhập.
2. Không chặn bán khi hóa đơn điện tử lỗi, đưa vào hàng đợi (mục 8, Q10).
3. Quy tắc "không có chứng từ thì không được trừ" cho bản ghi chi phí cũ (3.6.2).
4. Bật mặc định giảm 30% TNCN từ 29/10/2026 (đã có văn bản gốc, Q6).
5. (Đã có văn bản: hàng trả lại tính vào kỳ lập hóa đơn điều chỉnh, TT91 Điều 10.6.đ, Q4.)


Đã chốt, không cần duyệt lại: kỳ khai là quý; phạm vi một cửa hàng một hộ.


---


## 15. Lịch sử thay đổi


**Phiên bản 2 (14/11/2026):** thêm ND253, ND254, TT91; thay NĐ 123/NĐ 70/TT 32 bằng ND254/TT91; kỳ khai = quý [N] (R11); thêm R12 đến R15 (hóa đơn, hàng trả lại, sự cố); NĐ 398 chuyển sang [N]; thêm bảng phân ngành của Phụ lục ND253; viết lại mục 8 và mục 11; phạm vi một cửa hàng một hộ chuyển từ danh sách rủi ro sang phạm vi đã chốt.


**Phiên bản 2.1 (14/11/2026):** thu hẹp phạm vi còn nhóm ngành DISTRIBUTION; kỳ khai hàng trả lại chuyển sang [N] (TT91 Điều 10.6.đ, xem ảnh trang 22); tạm nộp TNCN theo lợi nhuận ghi rõ hai cách đọc và mặc định không tự tính; thêm căn cứ ND254 Điều 15.3, Điều 8.9 cho hàng đợi hóa đơn.


**Phiên bản 2.2 (14/11/2026):** theo quyết định của người dùng, tạm nộp TNCN theo lợi nhuận tự tính (mặc định cách b) nhưng chỉ là gợi ý có lưu ý; tách `pit_provisional_suggested` và `pit_provisional_paid`, quyết toán lấy số thực tế.


**Phiên bản 2.3 (15/11/2026):** sau nhận xét của agent khác: thêm dòng [13a] giảm 30% vào công thức quyết toán 3.6.2 (sửa lỗi lệch với Ca D); collector và engine tách doanh thu theo `is_vat_reduced_20`; làm rõ điều kiện giảm VAT 20% theo ND174 Điều 1.1, 1.3.b; Q7 đổi sang `vat_reduction_status`.


**Phiên bản 2.4 (16/11/2026):** chủ dự án chấp thuận các điều chỉnh khi triển khai (ADR-M11-0001 mục 12.1, 12.2) và chốt một số điểm mở (ngành ngoài DISTRIBUTION, giảm VAT 20%, thuê bao EXPIRED, mục 14.2 đến 14.4, quyền thuế); thêm mục 16. Tóm tắt: tên bảng và đường dẫn API số nhiều, bỏ `tax_code` và `is_new_business` khỏi hồ sơ, trạng thái và hạn hóa đơn điện tử tính khi đọc, số lần thử chỉ ở outbox, giảm 30% làm tròn trên số lũy kế đã làm tròn (spec thắng ADR), doanh thu ngành ngoài DISTRIBUTION chặn finalize, giảm VAT 20% v1 chỉ engine và đánh dấu, thuê bao EXPIRED chỉ đọc, `tax.view`/`tax.manage` mặc định ADMIN. Không đổi công thức 3.x, số liệu vàng, thẻ [N]/[D]/[A].


**Phiên bản 2.5 (16/11/2026):** theo triển khai S4 và quyết định mới: tên bảng tồn đầu kỳ chính thức `tax_opening_inventory_items`; viết lại mục 16 điểm 11 (ngành ngoài DISTRIBUTION: vẫn tính phần được hỗ trợ, ngưỡng xét trên toàn bộ doanh thu, kết quả `partial`, finalize bị chặn `TAX_OUT_OF_SCOPE`); mục 4.2 thêm quy tắc phương pháp bắt buộc; hạn đăng ký hóa đơn điện tử quá hạn khi hôm nay > hạn; ghi chú tại 3.4 rằng mục 16 điểm 17 thắng; thêm điểm 20 đến 24 ở mục 16 (phương pháp bắt buộc, quá hạn đăng ký, và các điểm rút từ `m11-forms.md` ảnh hưởng triển khai); thêm câu hỏi mở Q-H đến Q-J.


**Phiên bản 2.6 (17/11/2026):** ghi quyết định của chủ dự án ngày 17/11/2026 vào mục 16 (điểm 33 đến 42): đóng Q-H, Q-I, Q-J; xác nhận giữ cờ giảm VAT 20% tắt (điểm 17 thắng 3.4), cách đọc hợp nhất điểm 19 và 3.6.3, chỉ tạo hóa đơn điện tử khi đăng ký đã được tiếp nhận (sửa mục 8 quy tắc 1), khóa `stores.tax_filing_period` ở quý (việc M1), doanh thu năm trước = max(hệ thống, nhập tay), chấp nhận rủi ro MST ở môi trường test. Không đổi công thức 3.x, số liệu vàng, thẻ [N]/[D]/[A].


**Phiên bản 2.7 (17/11/2026):** ghi quyết định và hành vi thực tế của lát S7 (sổ sách, bảng kê, xlsx) vào mục 16 (điểm 43 đến 49): điều kiện cảnh báo `DEDUCTION_OVERLAP_COGS`, cách tính S2d, dòng thuế ở S2a/S2b/S2c chỉ để tham khảo, S2c khi không có bộ luật, ma trận quyền theo sổ, giới hạn xuất xlsx và `RATE_LIMITED`, tồn đầu kỳ (tách file `m11-opening-inventory.md`); thêm câu hỏi mở Q-L đến Q-P; sửa mục 7 và điểm 24, 34, 42 cho khớp. Không đổi công thức 3.x, số liệu vàng, thẻ [N]/[D]/[A].


**Phiên bản 2.8 (18/11/2026):** chủ dự án chốt phạm vi TNCN: **mặc định chỉ tính theo doanh thu (`REVENUE_PERCENT`)**; phương pháp lợi nhuận (`PROFIT_BASED`) hoãn vì cần hóa đơn đầu vào chính xác. Thêm điểm 51 ở mục 16 (cờ `TAX_PROFIT_METHOD_ENABLED`, mã lỗi `TAX_PROFIT_METHOD_UNSUPPORTED`, trạng thái `scope_status`). Không đổi công thức 3.x, số liệu vàng, engine.

**Phiên bản 2.9 (19/12/2026):** sửa quy tắc vượt 3 tỷ giữa năm sau khi đọc nguyên văn ND68 Điều 4 khoản 5 điểm d (bản ký) và ND141: engine tính mọi quý, `OVER_PCT_MAX` hạ từ BLOCKING xuống WARNING, chữ cảnh báo nói rõ "nếu cuối năm vẫn trên 3 tỷ thì năm sau theo lợi nhuận". Ngưỡng miễn thuế là 1 tỷ theo ND141 Điều 1 (hiệu lực 01/01/2026). Còn mở: khóa 2 năm của điểm d áp cho mọi hộ "đang áp dụng" phương pháp lợi nhuận, kể cả hộ bị ép (điểm 20 và câu hỏi kế toán 3.2 cần sửa theo hướng này); quý ghi nhận hàng trả lại và trường hợp năm trước trên 3 tỷ, năm nay dưới 1 tỷ chưa có hướng dẫn chính thức.


---


## 16. Điều chỉnh khi triển khai (ADR M11)


Mục này do BA thêm ngày 16/11/2026 theo quyết định của chủ dự án cùng ngày. Nguyên tắc đọc: khi nội dung các mục 1 đến 15 mâu thuẫn với mục này thì **mục 16 thắng**, trừ điểm 8 (spec thắng ADR). Công thức mục 3.x, 4 ca vàng mục 3.8 và các thẻ [N]/[D]/[A] cũ **không đổi**. "ADR" là `frontend/doc/adr/adr-m11-0001-tinh-thue-hkd.md`; "CDA 16/11" là chủ dự án chốt ngày 2026-11-16. Mức ảnh hưởng: Thấp (đổi tên, không đổi hành vi), Vừa (đổi hành vi hoặc dữ liệu), Cao (đổi số liệu thuế hoặc chặn thao tác).


| # | Điểm | Spec cũ ghi | Quyết định mới | Căn cứ | Mức ảnh hưởng |
|---|---|---|---|---|---|
| 1 | Tên bảng | Số ít: `tax_rule_set`, `tax_industry_rate`, `tax_reduction_program`, `tax_profile`, `tax_opening_inventory`, `tax_declaration`, `tax_declaration_line`, `einvoice_provider_config`, `invoice_einvoice` (mục 4) | Số nhiều theo quy ước dự án: `tax_rule_sets`, `tax_industry_rates`, `tax_reduction_programs`, `tax_profiles`, `tax_opening_inventory_items` (tên chính thức của bảng tồn đầu kỳ, thay `tax_opening_inventory`), `tax_declarations`, `tax_declaration_lines`, `einvoice_provider_configs`, `invoice_einvoices`; `einvoice_outbox` giữ nguyên. Bảng `tax_declarations` cũ của module `tax_compliance` đổi tên thành `legacy_…` | ADR 12.2 L1; ADR 12.1 dòng 10; CDA 16/11 (a) | Thấp. Mọi tham chiếu ở mục 4, 5, 8, 10 đọc theo tên mới |
| 2 | Bảng ngưỡng | `tax_threshold` có cột `amount` (EXEMPT_1B, PCT_MAX_3B, REDUCTION_MAX_10B) | `tax_rule_parameters` có cột `value` và `unit`; lưu thêm tỷ lệ (15%, 80%) và số ngày (30), mỗi tham số có `source_ref`, `verification` | ADR 12.2 L2; CDA 16/11 (a) | Vừa. Seeder và trang cấu hình (mục 10.3) đọc theo cột mới |
| 3 | `store_id` ở bảng luật | "Mọi bảng có `store_id` bắt buộc" (mục 4) | Bảng luật (`tax_rule_sets`, `tax_industry_rates`, `tax_rule_parameters`, `tax_reduction_programs`) dùng chung toàn hệ thống, không có `store_id`; `tax_declaration_lines` là bảng con của `tax_declarations` nên không lặp `store_id`. Các bảng còn lại vẫn có `store_id` bắt buộc | ADR 12.2 L7; CDA 16/11 (a) (chấp thuận toàn bộ điểm lệch mục 12.2) | Thấp |
| 4 | Kiểu tiền | `NUMERIC(20,0)` cho bảng mới (mục 4) | Bảng nguồn của dự án (`invoice_details`, `return_order_details`, `expenses`…) dùng BIGINT; bảng thuế mới **vẫn** `NUMERIC(20,0)` theo spec; collector ép về Decimal | ADR 12.1 dòng 8; CDA 16/11 (j) | Thấp. Không đổi spec, chỉ ghi nhận hai kiểu cùng tồn tại |
| 5 | Hồ sơ thuế: `tax_code`, `is_new_business` | Có trong `tax_profile` (mục 4.2) | Bỏ cả hai. MST lấy từ `stores.tax_code`; `is_new_business` suy ra từ `business_start_date` | ADR 12.2 L4; ADR 12.1 dòng 11; CDA 16/11 (a) | Thấp |
| 6 | `einvoice_status`, `einvoice_deadline`, `einvoice_registered_at` | Lưu ở `tax_profile`; bảng ngưỡng mục 6 "đặt" giá trị khi doanh thu vượt mốc | Không lưu ở hồ sơ. `einvoice_status` và `einvoice_deadline` **tính khi đọc** từ doanh thu lũy kế, `prior_year_revenue` và sự kiện đăng ký. Sự kiện đăng ký lưu theo cửa hàng (không theo năm) ở `einvoice_provider_configs`. Quy tắc suy ra (mốc 1 tỷ, hạn cuối quý + 30 ngày, hạn đầu năm + 30 ngày) giữ nguyên theo mục 4.4 và 6 | ADR 12.2 L3; CDA 16/11 (a) | Vừa. Không cần tiến trình ghi trạng thái khi doanh thu vượt mốc; QA kiểm bằng đọc, không kiểm bản ghi được ghi |
| 7 | `invoice_einvoices`: số lần thử, `NEEDS_ADJUSTMENT`, quan hệ 1–1 | `attempt_count`, `next_retry_at` ở `invoice_einvoice`; `NEEDS_ADJUSTMENT` là trạng thái; 1–1 với `Invoice` (mục 4.4, 8, 8A.3) | Số lần thử và thời điểm thử lại chỉ ở `einvoice_outbox`; `needs_adjustment` là **trường tính** (hóa đơn gốc vẫn `ISSUED` khi có trả hàng, nên điều kiện giảm VAT 20% "ISSUED" không mất tạm thời); thêm `kind`, `return_order_id`, `original_id`, mỗi hóa đơn có tối đa một bản ghi `ORIGINAL`, mỗi lần trả hàng có bản ghi điều chỉnh riêng | ADR 12.2 L5, L6, L11; CDA 16/11 (a) | Vừa. Bảng ánh xạ 8A.3 dòng ADJUSTED đọc theo: bản gốc giữ ISSUED, bản điều chỉnh là bản ghi mới |
| 8 | Làm tròn giảm 30% | `PIT_sau_giảm_cum = round(PIT_cum × 0,7)` với `PIT_cum` đã làm tròn (3.1, 3.7) | **Giữ nguyên theo spec**: làm tròn trên số lũy kế đã làm tròn. ADR L10 đề xuất `round(PIT_exact × 0,7)` (lệch tối đa 1 đồng) nhưng **spec thắng ADR**; engine đã sửa theo spec. 4 ca vàng không đổi | ADR 12.2 L10 (không áp dụng); CDA 16/11 (a) | Vừa. Bất đồng giữa ADR và mã: ADR cần sửa theo spec; test vàng và test biên làm tròn theo spec |
| 9 | Đường dẫn API | `/tax/profile/{year}`, `/tax/einvoice/missing`, `/tax/einvoice/{invoice_id}/retry` (mục 5.3) | Danh từ số nhiều: `/tax/profiles/{year}`, `/tax/einvoices/...` (thay `/tax/einvoice/...`). Các endpoint khác ở mục 5.3 giữ nguyên | ADR 12.2 L8; CDA 16/11 (a) | Thấp. Android và test tích hợp dùng đường dẫn mới |
| 10 | Endpoint bổ sung và quyền `GET` hồ sơ | `GET, PUT /tax/profile/{year}` cùng cần `tax.manage`; chưa có endpoint cho danh sách tờ khai, bảng luật, đăng ký hóa đơn, đối chiếu, tồn đầu kỳ, chứng từ chi phí | Thêm: `GET /tax/declarations`, `GET /tax/declarations/{id}`, `GET /tax/rule-sets/current`, `GET /tax/einvoices`, `/tax/einvoices/registration`, `/tax/einvoices/reconciliation`, `/tax/opening-inventory/{date}`, `/tax/expenses/{id}/document`. `GET /tax/profiles/{year}` chỉ cần `tax.view` (hoặc `tax.manage`); `PUT` vẫn cần `tax.manage`. Phương thức và quyền cụ thể của từng endpoint bổ sung theo ADR (mục API) | ADR 12.2 L8, L9; CDA 16/11 (a) | Vừa. Mở rộng bề mặt API; `tax.view` đọc được hồ sơ |
| 11 | Doanh thu ngành ngoài DISTRIBUTION | Ngoài phạm vi (1.2); rủi ro mục 12 và ADR 13.2: tờ khai "bị chặn" mơ hồ về chặn bước nào | Doanh thu thuộc dòng ngành khác DISTRIBUTION (ví dụ `SERVICES_CONSTRUCTION` trong dữ liệu seed) **không chặn gán nhóm ở M2**. Khi có dòng ngành ngoài DISTRIBUTION: preview, DRAFT và summary **vẫn tính VAT và TNCN cho phần ngành được hỗ trợ**; ngưỡng 1 tỷ, 3 tỷ, khoản trừ 1 tỷ và giảm 30% xét trên **toàn bộ doanh thu của hộ** (gồm cả phần ngoài phạm vi); kết quả đánh dấu `partial`; **finalize bị chặn** với mã `TAX_OUT_OF_SCOPE` vì có cảnh báo mức BLOCKING, kèm danh sách sản phẩm. Ngành lấy từ dòng hóa đơn đã bán, nên đổi nhóm sản phẩm **không gỡ được** cảnh báo cho phần đã bán; cách xử lý dữ liệu cũ: đã chốt ở điểm 33 (v2.6), không xử lý | CDA 16/11 (b); ADR 13.2 (rủi ro ngành ngoài DISTRIBUTION), Q-A | Cao. Cửa hàng seed có ngành này sẽ không finalize được cho tới khi gán lại nhóm |
| 12 | Tiền hoàn dòng trả hàng | `ReturnOrderDetail.refund` (3.3) | Dùng `return_order_details.amount` (BIGINT, thành tiền sau giảm). `refund_price` chỉ là đơn giá làm tròn để hiển thị, `return_orders.total_refund_amount` là tổng phiếu; không dùng hai trường này cho doanh thu | ADR 12.1 dòng 1; CDA 16/11 (i) | Vừa. Công thức 3.3 giữ nguyên về ý nghĩa, đổi tên cột nguồn |
| 13 | Giá vốn `[10a]` | `Σ InvoiceDetail.cost_price × số lượng` (3.6.2) | `cost_price` là **đơn giá** vốn bình quân lúc bán; `quantity` NUMERIC(18,3) nên tích có thể ra số lẻ đồng; tính bằng Decimal, **làm tròn một lần** ở chỉ tiêu `[10]`; chỉ tính dòng `NORMAL`, `COMBO_CHILD` (dòng `COMBO_PARENT` có `cost_price` 0); giá vốn hàng trả = `unit_cost × quantity` | ADR 12.1 dòng 3, 4; CDA 16/11 (i) | Vừa. Tránh lệch từng đồng do làm tròn từng dòng |
| 14 | Quyền thuế mặc định | `tax.manage` có sẵn, đề xuất thêm `tax.view` (5.3) | `tax.view` và `tax.manage` mặc định **chỉ ADMIN**; ADMIN ủy quyền được cho MANAGER; các vai trò khác không có. Mọi dữ liệu thuế (doanh thu, thuế, tờ khai, sổ) chỉ người có cờ tương ứng được xem | ADR 12.1 dòng 14; ADR Q-D; CDA 16/11 (f) | Vừa. QA cần kiểm ma trận vai trò × cờ cho từng endpoint |
| 15 | Thuê bao hết hạn | Chưa nêu (ADR Q-E để mở) | Khi thuê bao `EXPIRED`: xem, preview, xuất vẫn được; **mọi thao tác ghi** (tạo DRAFT, finalize, amend, submitted, `PUT` hồ sơ, retry hóa đơn, nhập chứng từ chi phí, tồn đầu kỳ) bị chặn bằng HTTP 403 mã `SUBSCRIPTION_READ_ONLY` | ADR Q-E; ADR 12.1 dòng 13; CDA 16/11 (e) | Cao. Ghi nhận đã nộp cũng bị chặn khi hết hạn |
| 16 | Quý vượt 3 tỷ | "Doanh thu lũy kế > 3 tỷ: chặn tính tự động" (mục 6), chưa nói quý sau | **v2.9 thay thế:** mọi quý đều tính theo tỷ lệ dù lũy kế vượt 3 tỷ giữa năm. Lý do: ND68 Điều 4 khoản 5 điểm d chỉ bắt chuyển sang lợi nhuận từ năm tiếp theo và chỉ khi doanh thu thực tế cuối năm trên 3 tỷ; hàng trả lại có thể kéo lũy kế về dưới 3 tỷ. `OVER_PCT_MAX` chỉ cảnh báo. Quyết toán năm (engine) vẫn bỏ qua khi quý cuối năm trên 3 tỷ. Quy tắc `FORCED_OVER_3B` cho năm sau giữ nguyên *(v2.4 cũ: các quý sau không tính, đã bỏ)* | CDA 16/11 (h); spec mục 6 | Vừa. Biên cho QA: lũy kế đúng 3.000.000.000 vẫn tính, 3.000.000.001 chặn |
| 17 | Giảm VAT 20% trong v1 | Mục 3.4: hóa đơn ghi chú giảm, "khách trả ít hơn, doanh thu phải là số sau giảm"; "phần này chưa thiết kế chi tiết" | Phạm vi v1 chỉ gồm: engine (nhân `vat_rate × 0,8` cho phần `is_vat_reduced_20`), cờ hồ sơ (`vat_reduction_enabled`), đánh dấu sản phẩm (`vat_reduction_status`), ghi chú giảm trên hóa đơn mock (`vat_reduction_noted`). **Không** đổi giá bán, không đổi biên lai POS, không đổi cách tính doanh thu ở 3.3. Cờ giữ tắt mặc định, tự vô hiệu sau 31/12/2026 | CDA 16/11 (c); spec 3.4, Q7 | Vừa. Câu "doanh thu phải là số sau giảm" ở 3.4 không thực hiện trong v1 |
| 18 | Mục 14.2, 14.3, 14.4 | Danh sách "điểm cần người duyệt" (không chặn bán khi hóa đơn lỗi; chi phí cũ không chứng từ thì không được trừ; bật mặc định giảm 30%) | Thuộc **bản đã duyệt**; không cần duyệt lại | ADR Q-F; CDA 16/11 (d) | Thấp |
| 19 | Quyết toán khi doanh thu năm ≤ 1 tỷ, chưa nhập số tạm nộp | 3.6.3: hộ doanh thu ≤ 1 tỷ không quyết toán; `[15]` lấy `pit_provisional_paid` | Khi doanh thu năm ≤ 1 tỷ mà `pit_provisional_paid` chưa nhập: coi `[15] = 0`, **không chặn finalize**. Nếu đã nhập số tạm nộp thì phần đó là `[20]` nộp thừa theo 3.6.3 | CDA 16/11 (g); spec 3.6.2, 3.6.3 | Vừa. Biên: doanh thu năm đúng 1.000.000.000 thuộc nhánh này |
| 20 | Phương pháp TNCN bắt buộc | 4.2: "Năm sau tự gán `FORCED_OVER_3B` nếu doanh thu năm trước vượt 3 tỷ"; khóa 2 năm bắt buộc khi chọn PROFIT_BASED | Doanh thu năm trước > 3 tỷ → năm Y luôn `PROFIT_BASED`, `method_source = FORCED_OVER_3B` (giữ `CHOSEN` nếu lựa chọn `PROFIT_BASED` còn khóa phủ năm Y). Khóa 2 năm chỉ áp cho `CHOSEN`. Hồ sơ FORCED gỡ được khi dữ liệu doanh thu năm trước được sửa xuống ≤ 3 tỷ. `PUT` `PROFIT_BASED` năm Y xung đột hồ sơ Y+1 đang theo % và còn khóa → HTTP 422. Doanh thu năm trước = max(dữ liệu hệ thống, nhập tay). Biên: đúng 3.000.000.000 không bị ép; 3.000.000.001 bị ép | Quyết định điều phối viên 16/11/2026 theo triển khai S4; spec R4, 4.2 | Cao. Đổi cách tính TNCN của năm Y |
| 21 | Quá hạn đăng ký hóa đơn điện tử | Mục 6: "cảnh báo nghiêm trọng khi quá hạn" (chưa nói biên) | Quá hạn khi ngày hôm nay > `einvoice_deadline`. Đúng ngày hạn: chưa quá hạn; hôm sau: quá hạn | Quyết định điều phối viên 16/11/2026; spec mục 6 | Thấp. Biên cho QA |
| 22 | Mẫu 02/CNKD-TNCN-QTT chính thức khác công thức nội bộ | 3.6.2 có dòng [13a] giảm 30% | Theo `m11-forms.md` (điều phối viên báo, BA chưa tự đối chiếu với văn bản gốc): mẫu chính thức **không có** [13a], đây là dòng nội bộ; mẫu có thêm [09a], [09b], [09c], [21] đến [24] và mục B tồn kho. Công thức 3.6.2 không đổi; khi làm file xuất phải ánh xạ cột theo mẫu chính thức | `m11-forms.md`; spec 3.6.2, 7 | Vừa. Ảnh hưởng file xuất và màn hình quyết toán |
| 23 | Chi phí lớn hơn doanh thu | 3.6.2: `[11] = [09] − [10]`, `[13] = [11] × [12]`, không nêu trường hợp [11] < 0 | Engine hiện tại đặt `[13] = 0` khi [10] > [09]. Đã chốt ở điểm 34 (v2.6): giữ `[13] = 0` và thêm cảnh báo không chặn | `m11-forms.md`; spec 3.6.2 | Vừa. Có thể làm số `[20]` nộp thừa lệch |
| 24 | Bảng kê 01/BK-HTK | Mục 7 liệt kê 01/BK-HTK như bảng kê thường kỳ từ `tax_opening_inventory` | Là yêu cầu chuyển tiếp **một lần** khi chuyển sang phương pháp lợi nhuận (ND68 Điều 18.4), không phải bảng kê định kỳ | `m11-forms.md`; ND68 Điều 18.4 | Thấp |
| 25 | Nước giải khát có đường | 3.4: danh mục loại trừ giảm VAT 20% chưa đọc nguyên văn (Phụ lục I, II chưa phân tích) | Nước giải khát có đường > 5g/100ml thuộc danh mục loại trừ giảm VAT từ 2026 (ND174 Phụ lục II trang 54). Độ tin cậy: **nhãn OCR**, chưa đối chiếu nguyên văn. Sản phẩm loại này đặt `vat_reduction_status = EXCLUDED` | `m11-forms.md`; ND174 Phụ lục II | Thấp (cờ giảm VAT mặc định tắt) |
| 26 | Đường dẫn gửi lại hóa đơn điện tử | ADR 7.3 và 9.4 (bản cũ) ghi `/tax/einvoices/{invoice_id}/retry` | Giữ **`{einvoice_id}`** (id của `invoice_einvoices`). Một hóa đơn bán có thể có nhiều chứng từ (gốc, điều chỉnh) nên id hóa đơn bán không chỉ đúng một dòng. Thêm `GET /tax/einvoices/{einvoice_id}` (chi tiết, cửa hàng khác 404) | Quyết định vòng sửa S5/S6 17/11; ADR 7.3, 9.4 | Thấp. Android dùng `id` của danh sách |
| 27 | Số tiền hóa đơn điều chỉnh | `−total_refund_amount` (ADR 9.2 cũ) | `−Σ return_order_details.amount` của các dòng `NORMAL`/`COMBO_CHILD`, luôn bằng tổng các dòng của chứng từ (điểm 12). Phiếu trả có tổng 0 đồng không tạo điều chỉnh (mock từ chối điều chỉnh không âm) và không bị báo thiếu | Quyết định 17/11; điểm 12 | Vừa |
| 28 | Danh tính MST của hóa đơn điện tử | Dùng `stores.tax_code` (cửa hàng tự sửa được) | Dùng MST đã được nhà cung cấp tiếp nhận (`registered_tax_code`) cho mọi payload, đối chiếu và gửi lại. `PATCH /store` đổi MST sau khi đăng ký → 409 `TAX_CODE_LOCKED`; đăng ký MST đã có cửa hàng khác đăng ký → 409 `TAX_CODE_TAKEN`; MST sai định dạng (10 số, 10 số-3 số, 12 số, chữ số ASCII) → 400 `VALIDATION_FAILED`. Audit `EINVOICE_REGISTER` ghi MST | Đánh giá bảo mật vòng 17/11 (mức cao); ADR 9.7 | Cao. Chặn cửa hàng B mượn MST của cửa hàng A |
| 29 | `submitted` của tờ khai | Chỉ cần tờ khai `FINALIZED` | `submitted_at` không trước `finalized_at` (400 `VALIDATION_FAILED`) và chỉ ghi nhận cho bản mới nhất của kỳ (409 `TAX_NOT_LATEST_AMENDMENT`); gửi lại cùng nội dung vẫn trả 200 | Quyết định 17/11; ADR 8 | Vừa |
| 30 | Cô lập giao dịch của finalize | Chưa nêu | Finalize chạy READ COMMITTED có chủ ý để thấy chứng từ nguồn commit trong lúc chờ khóa hồ sơ; phần bán hàng POS chốt sau lúc so hash được chấp nhận và hiện ở `source_changed` | Quyết định 17/11; ADR mục 8 | Thấp |
| 31 | Digest hóa đơn điện tử trong `inputs_hash` | Khóa theo `id:status:vat_reduction_noted` | Chỉ hóa đơn gốc có `vat_reduction_noted = true`, khóa `id:(status = ISSUED)`; hóa đơn không ghi chú chuyển trạng thái không làm đổi `inputs_hash` | Đánh giá chất lượng Q1; ADR mục 6 | Vừa |
| 32 | Khóa API 401/403 của provider | Chưa nêu | Coi là lỗi tạm thời (thử lại), không làm hàng đợi thành `DEAD`; đối chiếu có giới hạn (cắt ở 5000 chứng từ mock hoặc 500 dòng lệch thì `truncated = true`, mock bị cắt thì tổng là `null`) và 6 lần gọi mock mỗi cửa hàng mỗi phút | Quyết định 17/11; ADR 7.3, 9.1 | Vừa |
| 33 | Dữ liệu cũ ngành ngoài DISTRIBUTION (đóng Q-H) | Điểm 11: cách xử lý dữ liệu cũ là câu hỏi mở | **Đóng, không xử lý dữ liệu cũ** (môi trường test, dữ liệu seed lại được). Không thêm cơ chế bỏ qua, không gán lại ngành dòng hóa đơn cũ. Hành vi điểm 11 giữ nguyên: ngành ngoài DISTRIBUTION không tính thuế, ngưỡng xét trên tổng doanh thu, kết quả `partial`, finalize bị chặn `TAX_OUT_OF_SCOPE` | CDA 17/11/2026; điểm 11 | Thấp. QA không cần ca xử lý dữ liệu cũ |
| 34 | Chi phí lớn hơn doanh thu và khoản trừ trùng giá vốn (đóng Q-I) | Điểm 23: `[13] = 0` khi `[10] > [09]`, chưa xác nhận; chưa có cảnh báo; phiếu chi M9 chưa nêu nhóm chi phí A | (a) Giữ `[13] = 0` khi `[10] > [09]` và thêm cảnh báo **không chặn** mã `EXPENSE_EXCEEDS_REVENUE` ở tờ khai quyết toán (mẫu 02). (b) Cho chọn **nhóm chi phí A** ở phiếu chi M9; khi chọn, hiện cảnh báo "có thể trùng giá vốn" mã `DEDUCTION_OVERLAP_COGS` ở màn chứng từ phiếu chi và ở tờ khai quyết toán; cảnh báo không chặn lưu hay finalize. (c) Việc có trừ hai lần (giá vốn và chi phí nhóm A) hay không cần **kế toán xác nhận**: ghi là câu hỏi pháp lý còn mở (Q-K, xem danh sách bên dưới). Công thức 3.6.2 không đổi | CDA 17/11/2026; điểm 23; spec 3.6.2 | Vừa. Hai mã cảnh báo mới cho QA; không đổi số `[13]` so với hiện tại |
| 35 | Chỉ tiêu mẫu 02 chính thức (đóng Q-J) | Điểm 22: [09a], [09b], [09c], [21] đến [24] và mục B tồn kho chưa chốt có vào v1 | **Để sau v1.** Chỉ làm khi đã đối chiếu PDF gốc theo `m11-forms.md` mục 9. Điểm 22 giữ nguyên (ánh xạ cột khi làm file xuất) | CDA 17/11/2026; `m11-forms.md` mục 9 | Thấp. Ngoài phạm vi v1 |
| 36 | Giảm VAT 20% (xác nhận điểm 17) | Điểm 17 mâu thuẫn một phần với 3.4 | Giữ cờ `vat_reduction_enabled` **tắt**. **Điểm 17 thắng mục 3.4**: câu "doanh thu phải là số sau giảm" **không thực hiện**. Chỉ bật ở môi trường thật sau khi kế toán xác nhận cách tính | CDA 17/11/2026; điểm 17; spec 3.4 | Vừa. Bật cờ ở môi trường thật có thể làm thuế lệch hóa đơn mock |
| 37 | Doanh thu năm ≤ 1 tỷ (xác nhận điểm 19) | Điểm 19 và 3.6.3 dùng hai cách diễn đạt khác nhau | Cách đọc hợp nhất được chấp thuận: doanh thu năm ≤ 1.000.000.000 → **finalize được** với `[15] = 0` (khi chưa nhập `pit_provisional_paid`), **không chặn**; đã nhập số tạm nộp thì phần đó là `[20]` nộp thừa theo 3.6.3 | CDA 17/11/2026; điểm 19; spec 3.6.3 | Vừa. Biên: đúng 1.000.000.000 thuộc nhánh này |
| 38 | Điều kiện tạo hóa đơn điện tử | Mục 8 quy tắc 1: tạo khi REQUIRED, REGISTERED (hoặc OPTIONAL) | Chỉ tạo `invoice_einvoices` khi **đăng ký đã được nhà cung cấp tiếp nhận** (theo ADR Q-G). Hóa đơn bán trước đó **không tạo bản ghi** và hiện ở danh sách "missing". Mục 8 quy tắc 1 đã sửa khớp (v2.6) | CDA 17/11/2026; ADR Q-G; spec mục 8 | Vừa. Đổi điều kiện tạo bản ghi; QA kiểm bán trước và sau đăng ký |
| 39 | `stores.tax_filing_period` | Cột cho phép `MONTH`, spec chỉ hỗ trợ quý | Khóa chỉ nhận giá trị **quý** ở M1. **Việc cần làm ở M1** (backend, người dùng thực hiện sau); chưa làm trong lượt này | CDA 17/11/2026; ADR 12.1 dòng 12 | Thấp. Cho tới khi làm, `MONTH` vẫn ghi được nhưng M11 chỉ tính theo quý |
| 40 | Doanh thu năm trước (xác nhận điểm 20) | Điểm 20 ghi max(hệ thống, nhập tay) | Chủ dự án **chấp thuận**: doanh thu năm trước = max(dữ liệu hệ thống, nhập tay) | CDA 17/11/2026; điểm 20 | Thấp. Không đổi hành vi |
| 41 | Rủi ro MST hóa đơn điện tử | Điểm 28 chặn MST đã có cửa hàng khác đăng ký (`TAX_CODE_TAKEN`) | **Chấp nhận** rủi ro "ai đến trước chiếm trước" ở lần đăng ký đầu trong **môi trường test**. **Trước khi bật provider ở prod** phải có (a) xác minh quyền sở hữu MST và (b) luồng giải phóng MST. Hai việc này chưa thiết kế | CDA 17/11/2026; điểm 28 | Cao (chỉ khi lên prod) |
| 42 | Tài liệu cũ lỗi thời | RM 6.11, SS BR-TAX-02, 03, 05, 08, DB spec I-15 và bảng `TaxData` | Cập nhật là **việc BA làm ở lượt riêng**, không làm ở lượt này | CDA 17/11/2026 | Thấp. Danh sách đề xuất sửa ghi trong báo cáo BA ngày 17/11/2026 (v2.7), chưa sửa |
| 43 | Điều kiện `DEDUCTION_OVERLAP_COGS` (làm rõ điểm 34b) | Điểm 34: cảnh báo khi "chọn nhóm chi phí A"; chưa nêu điều kiện số | Cảnh báo **không chặn** (mức WARNING) khi **tổng chi phí nhóm A được trừ của kỳ > 0 và giá vốn của kỳ > 0**; kỳ của tờ khai quyết toán là cả năm. Cả hai bằng 0 hoặc một trong hai bằng 0 thì không cảnh báo. Mã không biết khoản chi nhóm A có phải mua đúng hàng đã bán hay không, nên chỉ nhắc kiểm tra, không đoán. Tham số cảnh báo: `expense_group_a`, `cogs` (số nguyên đồng làm tròn nửa lên). Số `[13]` không đổi. Cảnh báo ở màn phiếu chi M9 (điểm 34b): chưa thấy trong mã `tax/books` và `tax/service/warnings.py` (chỉ có ở tờ khai quyết toán), xem Q-L | Quyết định chủ dự án (ghi trong mã `warnings.overlap_warning`); điểm 34, Q-K | Vừa. Biên cho QA: nhóm A = 1 đồng và giá vốn = 1 đồng có cảnh báo; một trong hai = 0 không có |
| 44 | S2d-HKD: cách tính (S7) | Mục 7: nguồn "biến động kho"; TT152 viết giá xuất bình quân cả kỳ | Giá xuất là **bình quân gia quyền di động của hệ thống** (đúng giá vốn lúc bán, đúng sổ kho), không phải bình quân cả kỳ. Nhờ vậy **tồn cuối kỳ N = tồn đầu kỳ N+1** và giá trị tồn khớp sổ kho. Mỗi dòng một mặt hàng. Tồn đầu, nhập, tồn cuối làm tròn nửa lên một lần từ số chính xác; **Xuất = tồn đầu + nhập − tồn cuối** của các ô đã làm tròn, nên dòng luôn cân và **có thể lệch vài đồng** so với tổng xuất chính xác (ghi chú trên sổ). Cột Đơn giá = giá trị xuất / số lượng xuất; kỳ không xuất thì bằng giá bình quân tồn cuối kỳ (0 nếu tồn cuối = 0). Cột Xuất gồm hàng hủy và điều chỉnh giảm nên có thể lớn hơn `[10a]`; hủy bán hàng, hoàn tồn, điều chỉnh tăng tính vào cột Nhập. Dòng Cộng cộng các dòng đã làm tròn của **mọi** mặt hàng, chỉ danh sách hiển thị bị cắt theo `limit`. **Cần kế toán xác nhận** so với TT152 (bình quân kỳ): Q-M | QA S7 BUG-3; `books/s2d.py`; TT152 | Vừa. Biên: Xuất = Đầu + Nhập − Cuối đúng với từng dòng, kể cả khi lệch tổng chính xác 1 đồng |
| 45 | Dòng thuế ở S2a, S2b, S2c chỉ để tham khảo | Mục 7 không nêu; QA S7 BUG-2: dòng thuế lệch tờ khai | Dòng thuế trên S2a, S2b, S2c là **ước tính = doanh thu × tỷ lệ**, gắn nhãn "tham khảo" (S2a, S2b: "tính theo tỷ lệ (tham khảo)"; S2c: PIT theo tỷ lệ lợi nhuận). **Không** xét ngưỡng miễn 1 tỷ, khoản trừ, giảm 30%, giới hạn 3 tỷ. **Số thuế chính thức là số trên tờ khai** (`tax_declarations`); khi hai số khác nhau thì tờ khai đúng. Android phải hiển thị nhãn "tham khảo" cạnh các dòng này | Quyết định chủ dự án (báo cáo S7 mục 2); `books/s2a.py`, `books/s2c.py` | Vừa. QA không so dòng thuế sổ với tờ khai |
| 46 | S2c khi kỳ không có bộ luật | Chưa nêu; trước S7 lỗi 500 (BUG-5) | Khi không có bộ luật hiệu lực tại ngày cuối kỳ: trả **HTTP 200**, **không có dòng thuế** (S2a, S2b, S2c), S2c **không áp điều kiện thanh toán không dùng tiền mặt** (không loại phiếu chi theo ngưỡng), có ghi chú "Chưa áp điều kiện thanh toán không dùng tiền mặt vì chưa có bộ luật cho kỳ này" và ghi chú chung "chưa có bộ luật". Việc bỏ ngưỡng có thể làm S2c liệt kê khoản chi mà tờ khai sẽ loại: **cần xác nhận** (Q-N) | QA S7 BUG-5; `books/registry.py _rules_for`, `books/s2c.py` | Vừa. Biên cho QA: kỳ cũ/tương lai không có bộ luật → 200 |
| 47 | Ma trận quyền theo sổ | Mục 5.3: `GET /tax/books/{code}` cần view; điểm 14 | Mọi sổ cần **`tax.view` hoặc `tax.manage`**. Thêm cổng: **S2E, BK_STK** cần quyền xem số dư (`user_can_view_balances`) vì lộ số dư và số tài khoản; **S2D, BK_HTK** cần cờ **`product.write`** vì lộ giá vốn và giá trị tồn từng mặt hàng. **S1A, S2A, S2B, S2C** chỉ cần `tax.view`/`tax.manage`; **S2C giữ `tax.view`** và chấp nhận lộ giá vốn theo khoảng ngày bất kỳ, vì tờ khai quyết toán (cũng đọc bằng `tax.view`) đã cho thấy giá vốn cả năm. Thiếu quyền → HTTP 403 `PERMISSION_DENIED` (`details.book`; thiếu `product.write` có `details.required`). Thứ tự: cờ thuế, rồi cổng riêng của sổ, rồi kiểm khoảng ngày. Xuất tờ khai (`/declarations/{id}/export`) chỉ cần `tax.view`/`tax.manage`. Mọi sổ vẫn đọc và xuất được khi thuê bao `EXPIRED` (điểm 15) | Quyết định chủ dự án; báo cáo S7 mục 3; `books/registry.py`, `api/books_controller.py` | Cao. QA kiểm ma trận vai trò × cờ × sổ |
| 48 | Xuất xlsx: giới hạn và an toàn | Mục 7: "Excel đối chiếu"; chưa nêu giới hạn | (a) Tối đa **2 lượt xuất đang chạy** mỗi tiến trình, **1 lượt mỗi cửa hàng**; lượt thừa → HTTP **429 `RATE_LIMITED`** ngay (không xếp hàng); bộ đếm theo từng tiến trình, giải phóng cả khi lỗi. (b) Phản hồi JSON và xlsx đều có **`Cache-Control: no-store`**. (c) **Chống chèn công thức**: ô văn bản bắt đầu bằng `=`, `+`, `-`, `@`, tab, CR được ghi dạng văn bản; ký tự điều khiển và ký tự không hợp lệ XML (gồm U+FFFE, U+FFFF) bị loại trước khi ghi (tránh 500). (d) Khoảng ngày bắt buộc với S1A, S2A, S2B, S2C, S2D, S2E, tối đa **366 ngày** (`to` < `from` hoặc quá 366 ngày → 400 `VALIDATION_FAILED`). (e) Tối đa **50.000 dòng** mỗi file xlsx (vượt thì cắt và bảng ghi "truncated"); JSON mặc định 1000 dòng, tối đa 5000 (`limit` 1 đến 5000); tổng cộng vẫn tính trên cả kỳ. (f) File dựng trong luồng phụ rồi trả một lần (không streaming). Giới hạn đếm theo tiến trình: nhiều worker thì giới hạn thực tế nhân lên, xem Q-O | QA S7 BUG-1; báo cáo S7 mục 3, 4; `api/books_controller.py`, `books/xlsx.py` | Vừa. Biên: lượt thứ 2 cùng cửa hàng → 429; 366 ngày hợp lệ, 367 ngày → 400; 50.000 dòng không cắt, 50.001 cắt |
| 49 | Tồn đầu kỳ cho 01/BK-HTK (`opening-inventory`) | ADR 7.3: `GET, PUT /tax/opening-inventory/{as_of_date}`; spec 7 chưa nêu quy tắc ghi | Đặc tả riêng ở `frontend/doc/specs/m11-opening-inventory.md` (BA, v2.7, [NHÁP], chưa duyệt): quyền ghi, khóa kỳ khi quý của năm đã chốt, idempotency theo id UUIDv7, mã lỗi, audit. Hiện **chưa có API ghi** trong mã; chỉ có bảng và bộ đọc cho sổ | Việc 2 yêu cầu BA 17/11/2026; ADR 7.3 | Vừa. Chờ chủ dự án duyệt các điểm [NHÁP] |

| 50 | Tồn đầu kỳ: quyết định chủ dự án 17/11/2026 (đóng Q-OI-01, 02, 03, 05; thay điểm 49 phần [NHÁP]) | ADR 7.3: `GET` cần view, gợi ý dòng từ sổ kho; PUT cần manage | Chỉ `GET, PUT /tax/opening-inventory/{as_of_date}` (PUT thay toàn bộ), **không thêm endpoint**. Ghi cần `tax.manage`; đọc cần `tax.view` hoặc `tax.manage` **cộng `product.write`**. Audit `OPENING_INVENTORY_UPDATE`. Khóa (409 `TAX_PERIOD_FINALIZED`) nếu **bất kỳ quý nào** của năm `as_of_date` đã `FINALIZED`/`SUBMITTED`. **Bỏ** gợi ý tự động từ sổ kho (lộ giá vốn). Chặn ngày tương lai; không bắt buộc hồ sơ thuế; người PUT sau thắng; tối đa 500 dòng; không trùng tên. **Lệch ADR 7.3 và 7.4** (GET thêm `product.write`, bỏ gợi ý, thêm hành động audit): architect sửa ADR sau. Chi tiết: `m11-opening-inventory.md` v0.2 | CDA 17/11/2026 (điều phối chuyển) | Vừa |
| 51 | Phạm vi TNCN: chỉ theo doanh thu (chủ dự án 18/11/2026; v2.8) | Mục 1, 3.6, 4.2: ba trường hợp A, B, C; ép lợi nhuận khi doanh thu năm trước > 3 tỷ; điểm 20 | Cờ cấu hình `TAX_PROFIT_METHOD_ENABLED` (mặc định **false**). **Engine PROFIT_BASED giữ nguyên, không xóa**; chỉ tầng service/API chặn khi cờ tắt. (a) `PUT /tax/profile/{year}` với `pit_method = PROFIT_BASED` → 422 `TAX_PROFIT_METHOD_UNSUPPORTED`; hồ sơ mới mặc định `REVENUE_PERCENT`. (b) Doanh thu năm trước > 3 tỷ: **không tự chuyển** sang PROFIT_BASED; lưu `REVENUE_PERCENT` vẫn được (không còn `TAX_METHOD_LOCKED` do ép); hồ sơ và tổng quan trả `scope_status = OUT_OF_SCOPE`, `scope_reason = FORCED_OVER_3B`; xem trước, tạo nháp, tính lại, chốt, bổ sung tờ khai → 422 `TAX_OUT_OF_SCOPE` (`details.reason = FORCED_OVER_3B`). (c) Hồ sơ hoặc tờ khai PROFIT_BASED đã có trong DB: đọc được (profile, summary, danh sách, chi tiết, sổ sách); `scope_status = OUT_OF_SCOPE`, `scope_reason = STORED_PROFIT_BASED` (hoặc `LOCKED` nếu năm này bị khóa bởi lựa chọn năm trước); xem trước, tạo, tính lại, chốt, bổ sung → 422 `TAX_PROFIT_METHOD_UNSUPPORTED`. Ghi nhận đã nộp (`submitted`) tờ khai đã chốt vẫn được (không tính lại). (d) Khi cờ tắt, đổi hồ sơ PROFIT_BASED đã lưu về `REVENUE_PERCENT` được phép và bỏ qua khóa 2 năm (tính năng không hỗ trợ). (e) Khi bật cờ lại, mọi quy tắc cũ (3.2 ADR, điểm 20) hoạt động như trước. (f) **Quyết toán TNCN (`ANNUAL_SETTLEMENT`, mẫu 02/CNKD-TNCN-QTT)** bị chặn cùng cờ: xem trước, tạo, tính lại, chốt, bổ sung → 422 `TAX_PROFIT_METHOD_UNSUPPORTED` với mọi hồ sơ; bản đã lưu vẫn đọc được. Hồ sơ và tổng quan có thêm `profit_method_enabled`, `scope_status`, `scope_reason` và `available_types` (danh sách loại tờ khai được phép: `QUARTER`, `ANNUAL_NOTICE`, và `ANNUAL_SETTLEMENT` chỉ khi cờ bật; rỗng khi `OUT_OF_SCOPE`) để ứng dụng ẩn lựa chọn mà không tự so ngưỡng 3 tỷ. **Chưa đổi (chủ dự án quyết sau):** sổ S2c, S2d (BK_HTK), S2e và cảnh báo chi phí Q-I, Q-K, Q-N còn gắn với phương pháp lợi nhuận | Quyết định chủ dự án 18/11/2026; `service/scope.py` | Cao. Biên: cờ tắt + PROFIT_BASED → 422; cờ tắt + doanh thu năm trước > 3 tỷ → OUT_OF_SCOPE; cờ bật → như cũ |


**Câu hỏi mở (v2.5, cập nhật v2.7):**
- **Q-H: ĐÃ CHỐT 17/11/2026 (điểm 33), không xử lý dữ liệu cũ.** Nội dung gốc: Dữ liệu cũ có doanh thu ngành ngoài DISTRIBUTION (ví dụ `SERVICES_CONSTRUCTION` trong seed): ngành lấy từ dòng hóa đơn đã bán nên đổi nhóm sản phẩm không gỡ được cảnh báo `TAX_OUT_OF_SCOPE` cho phần đã bán. Cách xử lý (cho phép bỏ qua có ghi `OperationHistory`, gán lại ngành dòng cũ, hay chấp nhận chặn) chưa chốt. Chủ dự án quyết.
- **Q-I: ĐÃ CHỐT 17/11/2026 (điểm 34), giữ `[13] = 0` kèm cảnh báo; phần pháp lý trừ hai lần chuyển thành Q-K.** Nội dung gốc: Chi phí được trừ lớn hơn doanh thu thì `[13] = 0` (engine hiện tại): có đúng theo mẫu 02 và hướng dẫn thuế không, có cần ghi cảnh báo không. Chưa xác nhận.
- **Q-J: ĐÃ CHỐT 17/11/2026 (điểm 35), để sau v1.** Nội dung gốc: Có thêm [09a], [09b], [09c], [21] đến [24] và mục B tồn kho của mẫu 02 chính thức vào dữ liệu và file xuất ở v1 hay để sau. Chưa chốt.

- **Q-K (mới, v2.6, pháp lý, còn mở):** Chi phí nhóm A ở phiếu chi M9 có thể trùng với giá vốn `[10]` ở phương pháp lợi nhuận; việc trừ cả hai có là trừ hai lần không cần **kế toán xác nhận**. Tới khi có xác nhận, hệ thống chỉ cảnh báo `DEDUCTION_OVERLAP_COGS`, không chặn (điểm 34).

**Câu hỏi mở mới (v2.7):**
- **Q-L:** Điểm 34b nói cảnh báo `DEDUCTION_OVERLAP_COGS` hiện cả ở màn chứng từ phiếu chi M9; mã S7 chỉ phát ở tờ khai quyết toán, và M9 chưa có trường "nhóm A" ở phiếu chi trong phạm vi đã xem. Giữ yêu cầu màn phiếu chi hay chỉ cảnh báo ở tờ khai?
- **Q-M (kế toán):** S2d dùng bình quân gia quyền di động của hệ thống thay vì bình quân cả kỳ của TT152 (điểm 44). Chấp nhận được khi nộp cho cơ quan thuế không? Cột Xuất lệch tối đa vài đồng do làm tròn có chấp nhận không?
- **Q-N (kế toán):** S2c bỏ điều kiện thanh toán không dùng tiền mặt khi kỳ không có bộ luật (điểm 46): có đúng không, hay phải chặn xuất sổ?
- **Q-O:** Giới hạn xuất xlsx đếm theo tiến trình (điểm 48). Môi trường chạy bao nhiêu worker? Có cần bộ đếm dùng chung (Redis hoặc DB) trước khi lên prod không?
- **Q-P: ĐÃ CHỐT 17/11/2026 (điểm 50).** Q-OI-01 đến Q-OI-07 của `m11-opening-inventory.md` đã đóng.

**Đã chốt 17/11/2026 (trước đây ghi "chưa quyết"):** (1) điểm 17 thắng 3.4, cờ giảm VAT 20% giữ tắt, chỉ bật ở môi trường thật sau khi kế toán xác nhận (điểm 36); (2) cách đọc hợp nhất điểm 19 và 3.6.3 được chấp thuận, doanh thu năm ≤ 1 tỷ finalize được với `[15] = 0` (điểm 37); (3) chỉ tạo bản ghi hóa đơn điện tử khi đăng ký đã được tiếp nhận (điểm 38, mục 8 quy tắc 1 đã sửa); (4) `stores.tax_filing_period` khóa ở quý, việc cần làm ở M1 (điểm 39).

**Còn lại, ghi để đối chiếu:** (5) tài liệu cũ lỗi thời theo spec cần BA cập nhật ở lượt khác: RM 6.11, SS BR-TAX-02, 03, 05, 08, DB spec I-15 và bảng `TaxData`.

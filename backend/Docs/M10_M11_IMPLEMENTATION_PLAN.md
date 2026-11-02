# KẾ HOẠCH MODULE CHÍNH — ĐỐI SOÁT NGUỒN THU & KÊ KHAI THUẾ (M10 + M11)
## Hệ Thống PosTax (POS Bán Hàng, Đối Soát & Thuế Hộ Kinh Doanh)

| Mục | Giá trị |
|---|---|
| Phiên bản | 1.0 — bản nháp chờ chủ dự án duyệt |
| Ngày | 2026-10-25 |
| Phạm vi | Gộp M10 (đối soát ngân hàng bằng sao kê) và M11 (dữ liệu thuế) thành **một luồng nghiệp vụ**. Phần báo cáo quản trị của M11 (lãi lỗ, bán chạy, tồn kho) **không** nằm trong file này |
| Quan hệ với spec | Spec M10/M11 (`frontend/doc/agent/PROJECT_MODULES_ROADMAP.md` mục 6.10, 6.11) vẫn là nền. File này **chỉ ghi phần thay đổi** so với spec, và **sửa mục 8 (căn cứ pháp lý)** của SYSTEM_SPECIFICATION vì nhiều văn bản trong đó đã hết hiệu lực. Mục 12 liệt kê những gì cần chép ngược vào spec |
| Căn cứ pháp lý | Đã đối chiếu văn bản gốc ngày 2026-10-25 (mục 3). Điểm nào chưa có văn bản nói rõ thì ghi `[XÁC MINH]` |

---

## 0. Đọc nhanh

1. **Module này trả lời 3 câu hỏi**, theo thứ tự thời gian:
   * *Hằng ngày:* tiền của từng đơn chuyển khoản **đã về thật chưa, có đủ không**? → **Đối soát** (M10).
   * *Cuối kỳ:* toàn bộ tiền vào tài khoản ngân hàng trong kỳ **đã được giải thích hết chưa**? → **Đối chiếu nguồn thu** (phần mới, nối M10 với M11).
   * *Cuối kỳ:* kỳ này **doanh thu bao nhiêu, thuế bao nhiêu, điền vào ô nào** của tờ khai? → **Kê khai** (M11).
2. **Từ 01/01/2026 không còn thuế khoán.** Hộ kinh doanh phải tự khai doanh thu thật. Ngân hàng và ví điện tử phải gửi dữ liệu tài khoản cho cơ quan thuế. Nếu sổ sách và sao kê không khớp nhau, cơ quan thuế sẽ hỏi chủ hộ.
3. **Mốc quan trọng nhất là 1 tỷ đồng doanh thu/năm.**
   * Từ 1 tỷ trở xuống: **không** nộp thuế GTGT và TNCN, nhưng **vẫn phải** thông báo doanh thu cả năm, hạn 31/01 năm sau.
   * Trên 1 tỷ: khai theo **quý**. GTGT tính trên **toàn bộ** doanh thu. TNCN chỉ tính trên **phần vượt 1 tỷ**. Đồng thời **bắt buộc dùng hóa đơn điện tử**.
4. **Luật đã đổi 2 lần ngay trong năm 2026:** ngưỡng 500 triệu (TT 18, tháng 3), rồi 1 tỷ (NĐ 141 và TT 50, tháng 5, áp dụng ngược lại từ 01/01/2026). Vì vậy mọi tỷ lệ, ngưỡng và mẫu biểu phải là **dữ liệu có ngày hiệu lực**, không được viết cứng trong mã.
5. **Thứ tự làm:**
   * *Ngay bây giờ:* khóa các API đối soát và thuế cũ, vì chúng không yêu cầu đăng nhập.
   * *Có thể làm song song M5:* bộ tính thuế dạng hàm thuần.
   * *Sau M5:* đối soát.
   * *Sau M5, M8, M9:* dữ liệu thuế.
   * *Cuối cùng:* bảng đối chiếu nguồn thu.

---

# PHẦN I — HIỂU BÀI TOÁN

## 1. Bài toán thật sự

### 1.1. Bối cảnh: từ "thuế khoán" sang "tự khai"
* **Trước 2026:** cơ quan thuế ước doanh thu và giao một mức thuế cố định mỗi tháng (thuế khoán). Chủ hộ không cần biết chính xác mình bán được bao nhiêu.
* **Từ 01/01/2026 (NQ 198/2025/QH15):** bỏ thuế khoán. Chủ hộ **tự xác định** doanh thu, tự khai và tự chịu trách nhiệm. Khi bị kiểm tra, phải đưa ra được sổ sách, hóa đơn và **phần mềm quản lý bán hàng** (NĐ 68/2026 Điều 13.6).
* **Cơ quan thuế có dữ liệu để so sánh:**
  * Hộ kinh doanh phải khai báo mọi tài khoản ngân hàng và ví dùng cho kinh doanh (mẫu 01/BK-STK).
  * Ngân hàng và ví phải gửi thông tin tài khoản hằng tháng, và dữ liệu giao dịch theo cơ chế kết nối (Luật QLT 108/2025 Điều 40, NĐ 252/2026 Điều 61).
  * Hộ trên 1 tỷ thì cơ quan thuế còn thấy toàn bộ hóa đơn điện tử.

> Chưa tìm thấy điều luật nào nói thẳng "cơ quan thuế so tiền vào tài khoản với doanh thu đã khai" `[XÁC MINH]`. Nhưng dữ liệu đã nằm trong tay cơ quan thuế, và NĐ 68 Điều 8.1.b cho phép họ dùng "các nguồn dữ liệu khác". Vì vậy đây là **rủi ro thật** với chủ hộ, dù chưa phải một nghĩa vụ ghi rõ trong luật.

### 1.2. Ba con số chủ hộ hay nhầm là một

| Con số | Lấy từ đâu | Dùng để làm gì |
|---|---|---|
| **(A) Doanh thu bán hàng** | Hóa đơn hoàn tất trong kỳ, trừ hàng trả lại | **Con số kê khai thuế**. Mốc là ngày bán, không phải ngày tiền về (NĐ 68 Điều 5) |
| **(B) Tiền thực nhận** | Các khoản thanh toán đã xác nhận (tiền mặt, chuyển khoản) | Biết tiền bán hàng có về đủ không |
| **(C) Tiền vào tài khoản ngân hàng** | Sao kê ngân hàng | Đây là con số **cơ quan thuế nhìn thấy** |

Ba số này **không bao giờ bằng nhau**, và điều đó là bình thường. Module phải **giải thích được từng đồng chênh lệch**.

**Ví dụ: cửa hàng tạp hóa chị Lan, quý 3/2026.**

```
(A) Hóa đơn hoàn tất trong quý:            400.000.000
      trong đó tiền mặt                    160.000.000
      trong đó chuyển khoản VietQR         240.000.000
    Trả hàng trong quý:                     −2.000.000
    → Doanh thu kê khai (tạm):             398.000.000

Chuyển khoản theo hóa đơn: 240.000.000 =
    236.500.000  đã khớp với sao kê trong quý
  +   2.000.000  tiền về ngày 01/10 (nằm ở sao kê quý sau)      → lệch thời điểm, bình thường
  +   1.500.000  nhân viên bấm "đã nhận" nhưng không thấy tiền  → phải điều tra

(C) Sao kê: tiền vào tài khoản kinh doanh trong quý: 268.000.000 =
    236.500.000  tiền bán hàng, khớp hóa đơn trong quý
  +   1.200.000  tiền của hóa đơn quý 2 về trễ                  → lệch thời điểm
  +  25.000.000  chủ chuyển từ tài khoản cá nhân vào            → không phải doanh thu
  +     300.000  khách chuyển thừa                              → chờ hoàn lại khách
  +   5.000.000  chưa rõ nguồn                                  → PHẢI phân loại trước khi chốt kỳ
```

Điều module phát hiện được trong ví dụ này:
* **Khoản 5.000.000 chưa rõ nguồn.** Hóa ra là khách quen chuyển khoản mua hàng, nhưng nhân viên không lập đơn trên POS. Đây là **doanh thu bị bỏ sót**. Doanh thu kê khai đúng phải là **403.000.000**. Nếu không có đối soát, chủ hộ khai thiếu, trong khi cơ quan thuế vẫn thấy 5 triệu này trên sao kê.
* **Khoản 1.500.000 "đã nhận" nhưng không có tiền.** Doanh thu vẫn đúng, vì hóa đơn có thật. Nhưng **tiền bị mất**: có thể nhân viên gian lận, hoặc khách đưa ảnh chụp chuyển khoản giả. Đối soát bảo vệ chủ hộ, không liên quan đến thuế.
* **Khoản 25.000.000 chủ nộp vào.** Nếu không ghi rõ "vốn chủ", khi bị hỏi chủ hộ phải tự đi giải thích. Module lưu lý do ngay từ lúc phân loại.

### 1.3. Chủ hộ thuộc nhóm nào, phải làm gì

| | **Nhóm 1: ≤ 1 tỷ/năm** (đa số khách của PosTax) | **Nhóm 2: trên 1 tỷ đến 3 tỷ** | **Nhóm 3: trên 3 tỷ** |
|---|---|---|---|
| Thuế GTGT | Không | % × **toàn bộ** doanh thu | % × toàn bộ doanh thu |
| Thuế TNCN | Không | Chọn **(a)** % × phần doanh thu vượt 1 tỷ, hoặc **(b)** (doanh thu − chi phí) × 15% | **Bắt buộc (b)**: 17% (đến 50 tỷ), 20% (trên 50 tỷ) |
| Phải nộp gì | **Thông báo doanh thu năm** (mẫu 01/TKN-CNKD), hạn 31/01 năm sau | **Tờ khai 01/CNKD theo quý**, hạn ngày cuối tháng đầu của quý sau | 01/CNKD + quyết toán TNCN (02/CNKD-TNCN-QTT), hạn 31/3 năm sau |
| Sổ sách (TT 152/2025) | S1a-HKD (sổ doanh thu) | S2a-HKD (doanh thu theo nhóm ngành); nếu chọn (b) thì S2b đến S2e | S2b đến S2e |
| Hóa đơn điện tử | Tự nguyện | **Bắt buộc**: hóa đơn có mã của cơ quan thuế hoặc hóa đơn khởi tạo từ máy tính tiền | Bắt buộc |
| PosTax V1 hỗ trợ | **Đầy đủ** | **Đầy đủ với cách (a)**; cách (b) chỉ xuất dữ liệu cho kế toán | Chỉ xuất dữ liệu |

**Khi doanh thu vượt 1 tỷ giữa năm:**
* Phải khai và nộp thuế **kể từ quý vượt** (NĐ 68 Điều 8.1.a).
* Phải đăng ký hóa đơn điện tử **trong 30 ngày** kể từ ngày cuối của kỳ vượt.
* Theo tạp chí của Bộ Tài chính, các quý trước **không phải tính lại**. Văn bản quy phạm chưa nói rõ điểm này `[XÁC MINH]`.

Đây là lý do cảnh báo "sắp chạm 1 tỷ" quan trọng: vượt ngưỡng kéo theo cả nghĩa vụ khai thuế lẫn nghĩa vụ hóa đơn.

### 1.4. Nhóm ngành và tỷ lệ (theo luật, thay cho TT 40/2021 đã hết hiệu lực)

| Mã trên tờ khai | Nhóm ngành | GTGT (Luật 48/2024 Điều 12) | TNCN (Luật 109/2025 Điều 7) |
|---|---|---|---|
| (a) | Phân phối, cung cấp hàng hóa | 1% | 0,5% |
| (b) | Dịch vụ, xây dựng không bao thầu nguyên vật liệu | 5% | 2% |
| (c) | Cho thuê tài sản, trừ bất động sản | 5% `[XÁC MINH]` | 5% |
| (d) | Sản xuất, vận tải, dịch vụ gắn với hàng hóa, xây dựng có bao thầu nguyên vật liệu | 3% | 1,5% |
| (đ) | Nội dung số (game, phim, nhạc, ảnh, quảng cáo số) | `[XÁC MINH]` | 5% |
| (e) | Hoạt động kinh doanh khác | 2% | 1% |

Ghi chú:
* Có thể có mức giảm 20% thuế GTGT (1% thành 0,8%) cho một số nhóm hàng đến 31/12/2026, theo NQ 204/2025 và NĐ 174/2025 `[XÁC MINH]`. V1 chưa áp dụng (câu hỏi Q5).
* Tiệm tạp hóa, điện thoại, quần áo gần như chỉ có nhóm (a). Quán ăn thì vướng ranh giới giữa (a) và (d) `[XÁC MINH]`.

### 1.5. Ví dụ tính thuế (nhóm a: GTGT 1%, TNCN cách (a) 0,5%)

**Ví dụ 1: tạp hóa nhỏ, cả năm 2026 bán 720 triệu.**
* Không nộp GTGT, không nộp TNCN.
* Hạn 31/01/2027 thông báo doanh thu 720.000.000, nhóm (a).
* Ghi sổ S1a-HKD.
* PosTax hiển thị: lũy kế năm 720 triệu, bằng 72% ngưỡng.

**Ví dụ 2: vượt ngưỡng giữa năm.** Doanh thu Q1 300 triệu, Q2 350 triệu, Q3 400 triệu, Q4 450 triệu.

| Quý | Doanh thu quý | Lũy kế | Phải khai? | GTGT | Còn được trừ đầu quý | [16] Được trừ | Doanh thu tính TNCN | TNCN |
|---|---|---|---|---|---|---|---|---|
| Q1 | 300tr | 300tr | Không | 0 | — | — | — | 0 |
| Q2 | 350tr | 650tr | Không | 0 | — | — | — | 0 |
| Q3 | 400tr | 1.050tr | **Có (quý vượt)** | 4.000.000 | 350tr | 350tr | 50tr | 250.000 |
| Q4 | 450tr | 1.500tr | Có | 4.500.000 | 0 | 0 | 450tr | 2.250.000 |

* Tổng TNCN là 2.500.000, đúng bằng 0,5% × (1,5 tỷ − 1 tỷ).
* GTGT ở bảng trên là 8.500.000, theo cách hiểu "không tính lại các quý trước". Nếu cơ quan thuế yêu cầu tính GTGT trên cả năm thì con số là 15.000.000. **Chênh 6,5 triệu chỉ vì cách hiểu** (câu hỏi Q1). Vì vậy cách tính phải là một tùy chọn cấu hình.

**Ví dụ 3: biết trước sẽ vượt ngưỡng** (doanh thu 2025 đã trên 1 tỷ). Mỗi quý 375 triệu, khai từ Q1.
* GTGT: 3.750.000 mỗi quý.
* Phần được trừ 1 tỷ được chuyển dần qua các quý:

| Quý | [16] Được trừ | Còn lại sau quý | Doanh thu tính TNCN | TNCN |
|---|---|---|---|---|
| Q1 | 375tr | 625tr | 0 | 0 |
| Q2 | 375tr | 250tr | 0 | 0 |
| Q3 | 250tr | 0 | 125tr | 625.000 |
| Q4 | 0 | 0 | 375tr | 1.875.000 |

Dòng cuối của tờ khai, "Bạn còn được tiếp tục trừ … đồng", chính là cột "Còn lại sau quý".

### 1.6. Module KHÔNG làm (V1)
* Không tự nộp tờ khai lên cổng thuế. Định dạng XML của tờ khai chưa xác minh, nên **V1 chỉ xuất Excel** để kế toán hoặc chủ hộ nhập vào eTax.
* Không phát hành hóa đơn điện tử. Đây là **khoảng trống lớn với Nhóm 2**, xem câu hỏi Q7.
* Không tính thuế cho TNCN cách (b) (thu nhập × 15/17/20%), vì PosTax chưa quản lý lương và khấu hao. V1 chỉ xuất doanh thu, chi phí và tồn kho để kế toán tự tính.
* Không hỗ trợ nhiều địa điểm kinh doanh (D6). Tờ khai chỉ có dòng "Trụ sở kinh doanh".
* Không có thuế TTĐB, thuế tài nguyên, phí bảo vệ môi trường (mục B, C của 01/CNKD).

---

## 2. User Stories

Vai trò: **Chủ hộ** = ADMIN; **Thu ngân** = STAFF; **Kế toán** = người ngoài, chỉ nhận tệp xuất.

### Nhóm A — Biết mình phải làm gì

**US-01. Biết nghĩa vụ và hạn nộp.**
> Là chủ hộ, tôi muốn mở màn Thuế là thấy ngay mình thuộc nhóm nào, kỳ này có phải khai không và hạn nộp là ngày nào, để không bị phạt nộp chậm.

* Khi doanh thu lũy kế năm 2026 là 720 triệu và chưa từng vượt ngưỡng, thì màn hình hiển thị:
  * "Nhóm ≤ 1 tỷ: chưa phải nộp thuế".
  * "Việc tiếp theo: thông báo doanh thu năm 2026, hạn 31/01/2027".
* Khi cửa hàng đã khai từ Q1, thì ngày 25/10/2026 màn hình hiển thị "Tờ khai quý 3/2026, hạn **31/10/2026**, còn 6 ngày".
* Khi doanh thu lũy kế trên 3 tỷ, thì hiển thị "Bắt buộc tính TNCN theo thu nhập. PosTax chỉ xuất dữ liệu, hãy chuyển cho kế toán."

**US-02. Cảnh báo sắp vượt 1 tỷ.**
> Là chủ hộ, tôi muốn được báo trước khi doanh thu chạm ngưỡng, để kịp đăng ký hóa đơn điện tử và chuẩn bị khai quý.

* Khi lũy kế vượt 80% ngưỡng (800 triệu), thì hiện cảnh báo vàng trên tổng quan.
* Khi lũy kế vượt 1 tỷ (ví dụ 1.050 triệu trong Q3), thì hiện cảnh báo đỏ gồm:
  * "Từ quý 3 phải khai 01/CNKD".
  * "Đăng ký hóa đơn điện tử trước 30/10/2026", tức 30 ngày sau ngày 30/09.
* Ngưỡng 1 tỷ được đọc từ cấu hình có ngày hiệu lực. Đổi cấu hình thì cảnh báo đổi theo, không phải sửa mã.

### Nhóm B — Đối soát hằng ngày (M10)

**US-03. Nhập sao kê và tự khớp.**
> Là chủ hộ, tôi muốn tải tệp sao kê từ app ngân hàng vào PosTax, để biết các đơn chuyển khoản nào đã thật sự có tiền.

* Giữ nguyên tiêu chuẩn nghiệm thu 1, 2, 3, 6, 7 của spec M10.
* Ví dụ: tệp có 42 dòng, gồm 30 tiền vào, 3 dòng đã có từ lần nhập trước, 1 dòng lỗi định dạng ngày.
  * Bước xem trước báo đúng các con số đó và **không ghi gì vào cơ sở dữ liệu**.
  * Sau khi xác nhận: 27 `MATCHED`, 2 `MANUAL_CONFIRMED`, 1 `UNMATCHED`.
  * Các hóa đơn đang chờ thanh toán chuyển sang `COMPLETED`.

**US-04. Xử lý chuyển thiếu, chuyển thừa, chuyển sau khi đơn hết hạn.**
> Là chủ hộ, tôi muốn mỗi khoản lệch có sẵn các hướng xử lý, để không phải tự tính.

* Theo bảng M10-R6 của spec.
* Ví dụ chuyển thừa: khoản cần thu 279.000, tiền về 300.000.
  * Khoản thanh toán được xác nhận đúng 279.000.
  * Phần thừa 21.000 nằm ở "chờ xử lý" và **không** vào sổ quỹ cho đến khi chủ hộ chọn hoàn khách hoặc ghi thu khác.

**US-05. Phân loại tiền vào không đến từ POS.**
> Là chủ hộ, tôi muốn gắn nhãn cho mọi khoản tiền vào không khớp đơn nào, để cuối kỳ biết khoản nào là doanh thu, khoản nào không.

* Khi chọn "Không phải doanh thu", thì **bắt buộc chọn lý do**: vốn chủ nộp vào, tiền vay, chuyển giữa các tài khoản của cửa hàng, nhà cung cấp hoàn tiền, hoặc khác (kèm ghi chú).
  * Không sinh dòng sổ quỹ.
  * Khoản này không tính vào doanh thu.
* Khi chọn "Bán hàng ngoài POS" cho khoản 5.000.000 ngày 15/09/2026, thì:
  * Sinh một khoản thu khác (`Expense` loại `OTHER_INCOME`) thuộc danh mục hệ thống "Bán hàng ngoài POS", gắn nhóm thuế (a).
  * Khoản này cộng vào doanh thu kê khai quý 3, theo **ngày giao dịch ngân hàng**.
  * Doanh thu quý 3 tăng từ 398.000.000 lên 403.000.000.
* Nếu cửa hàng thuộc Nhóm 2 (bắt buộc hóa đơn điện tử), khi chọn "Bán hàng ngoài POS" thì hiện thêm cảnh báo: "Khoản bán này chưa có hóa đơn điện tử".

**US-06. Rà soát khoản bấm "đã nhận" mà chưa thấy tiền.**
> Là chủ hộ, tôi muốn thấy các khoản thu ngân xác nhận tay nhưng sao kê không có, để phát hiện gian lận sớm.

* Giữ tiêu chuẩn nghiệm thu 11 của spec M10 (quá 48 giờ).
* Danh sách ghi rõ người xác nhận, thời điểm và hóa đơn liên quan.
* Ví dụ: khoản 1.500.000 do thu ngân Minh xác nhận lúc 14:00 ngày 20/09, đến ngày 30/09 sao kê đã nhập đủ mà vẫn không có giao dịch khớp. Khoản này nằm trong danh sách, và đi vào phần "cần rà soát" của dữ liệu thuế quý 3.

### Nhóm C — Cuối kỳ

**US-07. Bảng đối chiếu nguồn thu của kỳ.**
> Là chủ hộ, trước khi chốt số liệu thuế tôi muốn thấy một bảng giải thích toàn bộ tiền vào tài khoản ngân hàng trong kỳ, để chắc chắn mình không khai thiếu và có sẵn lời giải thích nếu bị hỏi.

* Với dữ liệu ở mục 1.2, bảng quý 3 hiển thị đúng 5 dòng của (C): tổng 268.000.000. Mỗi dòng mở được danh sách giao dịch.
* Chiều ngược lại hiển thị 3 dòng của chuyển khoản theo hóa đơn: tổng 240.000.000.
* Phần "Doanh thu kê khai" có 4 dòng giải thích, tổng **403.000.000**:
  * Tiền mặt theo hóa đơn: 160.000.000.
  * Chuyển khoản theo hóa đơn: 240.000.000.
  * Bán hàng ngoài POS: 5.000.000.
  * Trả hàng: −2.000.000.
* Có cảnh báo "**ngày không có giao dịch nào** trên tài khoản X: 01/09 đến 07/09 (có thể chưa nhập sao kê)", và ngày nhập sao kê gần nhất.
* Khi còn khoản "chưa rõ nguồn" hoặc còn ngày chưa có sao kê, thì vẫn chốt được kỳ, nhưng phải tick xác nhận "Tôi đã xem các cảnh báo" (câu hỏi Q9).

**US-08. Số liệu tờ khai 01/CNKD theo quý (Nhóm 2, cách a).**
> Là chủ hộ, tôi muốn PosTax điền sẵn các chỉ tiêu của tờ khai 01/CNKD, để chỉ việc chép sang eTax hoặc gửi kế toán.

* Kết quả đúng với ví dụ 2 và ví dụ 3 ở mục 1.5, từng chỉ tiêu [11], [14], [15], [16], [17], [18], [20], kèm dòng "Bạn còn được tiếp tục trừ".
* Cửa hàng có cả nhóm (a) 600 triệu và nhóm (b) 100 triệu trong quý vượt ngưỡng, còn 300 triệu được trừ. Khi đó phần được trừ **dùng cho nhóm có thuế suất TNCN cao trước**:
  * Nhóm (b) được trừ 100 triệu, TNCN 0.
  * Nhóm (a) được trừ 200 triệu, TNCN = 0,5% × 400 triệu = 2.000.000.
* Hóa đơn hoàn tất lúc 00:30 ngày 01/10 giờ Việt Nam thuộc quý 4 (giữ tiêu chuẩn nghiệm thu 3 của spec M11).

**US-09. Số liệu thông báo doanh thu năm (Nhóm 1).**
> Là chủ hộ nhỏ, tôi muốn có sẵn con số doanh thu cả năm theo nhóm ngành, để nộp thông báo trước 31/01.

* Kỳ `2026` cho ra doanh thu năm theo từng nhóm ngành, cộng với thu khác.
* Cửa hàng mở trong 6 tháng đầu năm thì có thêm kỳ `2026-H1` (hạn 31/07).

**US-10. Chốt, đánh dấu đã nộp, khai bổ sung.**
> Là chủ hộ, tôi muốn sửa được sai sót sau khi đã nộp, để làm tờ khai bổ sung đúng quy định.

* Giữ vòng đời `DRAFT → FINALIZED → SUBMITTED` của spec (tiêu chuẩn nghiệm thu 5 của M11).
* Mới:
  * Phiên bản đầu tiên được đánh dấu `SUBMITTED` của một kỳ ứng với ô **[02] "Lần đầu"**.
  * Mỗi phiên bản `SUBMITTED` sau đó ứng với ô **[03] "Bổ sung lần thứ n"**.
* Ví dụ: Q3 đã nộp (v1). Ngày 15/11 phát hiện bỏ sót 5 triệu, tạo v2, chốt và nộp. Tệp xuất của v2 ghi "Bổ sung lần thứ 1".
* Được khai bổ sung trong vòng 5 năm, nên dữ liệu không bao giờ bị xóa.

**US-11. Xuất sổ và gửi kế toán.**
> Là chủ hộ, tôi muốn xuất sổ doanh thu đúng mẫu, để đưa ra khi cơ quan thuế kiểm tra hoặc gửi kế toán.

* Nhóm 1 xuất S1a-HKD. Nhóm 2 cách (a) xuất S2a-HKD (doanh thu theo nhóm ngành).
* Tệp Excel chia sẻ qua Zalo hoặc email. Tệp xuất từ bản nháp ghi chữ "NHÁP".
* Thuê bao đã hết hạn vẫn xuất được (`BR-SUB-03`).

---

# PHẦN II — THIẾT KẾ (CHỈ PHẦN THAY ĐỔI SO VỚI SPEC)

## 3. Căn cứ pháp lý (thay mục 8 của SYSTEM_SPECIFICATION)

| Văn bản | Nội dung dùng | Tình trạng tại 2026-10-25 |
|---|---|---|
| NQ 198/2025/QH15, Điều 10.6 | Bỏ thuế khoán từ 01/01/2026 | Còn hiệu lực. Mới kiểm qua nguồn thứ cấp |
| NĐ 68/2026/NĐ-CP (05/3/2026) | Doanh thu (Điều 5), ngưỡng, kỳ khai (Điều 8–10), chi phí (Điều 6), tài khoản ngân hàng (Điều 13.4) | Còn hiệu lực, đã được NĐ 141 sửa |
| NĐ 141/2026/NĐ-CP (29/4/2026) | Đổi 500 triệu thành **1 tỷ**, áp dụng **ngược lại từ 01/01/2026**; viết lại quy định hóa đơn (Điều 8.5) | Còn hiệu lực |
| Luật 48/2024/QH15 (GTGT), Điều 12 | Tỷ lệ GTGT theo nhóm ngành | Còn hiệu lực |
| Luật 109/2025/QH15 (TNCN), Điều 7 | TNCN: cách (a) và (b), tỷ lệ, thuế suất 15/17/20% | Áp dụng từ kỳ tính thuế 2026 |
| Luật 09/2026/QH16 | Giao Chính phủ quy định ngưỡng (bỏ mức 500 triệu viết trong luật) | Thông qua 24/4/2026 |
| VBHN 24/2026/VBHN-TT-BTC (gộp TT 18, 50, 89/2026) | Mẫu **01/CNKD** (bản TT 50, từ 13/5/2026); 01/TKN-CNKD và 02/CNKD-TNCN-QTT (bản TT 89, từ 01/7/2026); 01/BK-STK | **Dùng bản hợp nhất này**, không dùng riêng từng thông tư |
| TT 152/2025/TT-BTC | Sổ kế toán hộ kinh doanh S1a, S2a đến S2e, S3a | Từ 01/01/2026. **Thay TT 88/2021** |
| Luật QLT 108/2025, NĐ 252/2026 | Ngân hàng và ví gửi dữ liệu cho cơ quan thuế; khai bổ sung trong 5 năm | NĐ 252 có hiệu lực từ 01/7/2026 |
| ~~TT 40/2021~~, ~~TT 88/2021~~ | — | **Hết hiệu lực.** Xóa khỏi mã và seed |

**Hệ quả thiết kế:** năm 2026 áp dụng ba bộ quy tắc khác nhau, và có quy tắc được áp dụng ngược lại thời gian. Vì vậy **tham số thuế là dữ liệu có ngày hiệu lực** (`BR-TAX-03`, `BR-TAX-08`, đã có trong spec), và mỗi `TaxData` lưu `ruleSnapshot` để tái hiện lại được.

## 4. Hiện trạng mã nguồn

| Phần | Hiện trạng | Quyết định |
|---|---|---|
| `modules/reconciliation`, `modules/tax_compliance` | **Không có xác thực, không lọc theo `store_id`**: ai gọi cũng đọc được số liệu và xử lý ngoại lệ của mọi cửa hàng. Thuế chỉ tính đơn đã đối soát, cắt quý theo UTC, tính TNCN trên toàn bộ doanh thu (sai luật), mã chỉ tiêu `[09a]` sai mẫu | **Viết lại.** Khóa ngay ở Bước 0 |
| `modules/webhooks` | Bỏ qua xác thực khi dùng khóa mặc định `test_sepay_api_key` | **Xóa** (webhook là `[HOÃN]`; khi có API ngân hàng sẽ làm lại theo `BR-REC-07`) |
| `services/xml_exporter.py` | XML tự đặt, chưa theo chuẩn của cơ quan thuế | Xóa. V1 chỉ xuất Excel |
| Bảng `settlement_ledgers`, `reconciliation_exceptions`, `tax_declarations` | Thiết kế cũ (khớp theo tổng đơn) | Drop |
| Bảng `bank_transactions`, `reconciliations` | Khóa kiểu cũ, liên kết `order_id` | Tạo lại theo DATABASE_SPECIFICATION 3.9 (liên kết `payment_id`) |
| `tax_categories` + seeder | 4 nhóm, `rule_version = TT40` | Sửa: 6 nhóm theo tờ khai, có ngày hiệu lực |
| `Payment`, `Order` | **M5 chưa làm**: chưa có `transfer_code`, `PENDING_PAYMENT`, `confirmation_source` | Chặn M10. Xem mục 9 (yêu cầu với M5) |
| `PUT /store/settings` | Có sẵn, quyền MANAGER | Dùng để lưu hồ sơ thuế nhưng qua API riêng chỉ ADMIN gọi được (mục 6) |

## 5. Dữ liệu (thay đổi so với DATABASE_SPECIFICATION)

Không thêm bảng mới.

| Bảng | Thay đổi | Lý do |
|---|---|---|
| `tax_categories` | Thêm `form_group` (`a`, `b`, `c`, `d`, `dd`, `e`); dùng các cột spec đã định nghĩa: `effective_from`, `effective_to`, `legal_basis`, `verified_at` | Mỗi dòng của tờ khai ứng với một nhóm. Nhiều `TaxCategory` có thể chung một `form_group` |
| `expense_categories` | Thêm `tax_category_id` (cho phép rỗng) | Thu khác cũng là doanh thu tính TNCN (NĐ 68 Điều 5.1). Danh mục có nhóm thuế thì khoản thu được cộng vào nhóm đó; không có thì vào nhóm (e) `[XÁC MINH]`. Danh mục hệ thống "Bán hàng ngoài POS" gắn nhóm mặc định của cửa hàng |
| `reconciliations` | Thêm `non_revenue_reason` (`OWNER_CAPITAL`, `LOAN`, `INTERNAL_TRANSFER`, `SUPPLIER_REFUND`, `OTHER`) | Dùng cho hành động `CLASSIFY_NON_REVENUE` (thay `IGNORE`) |
| `tax_data` | `period` nhận 3 dạng: `2026-Q3` (01/CNKD), `2026` (thông báo năm), `2026-H1` (thông báo nửa năm của cửa hàng mới). Trong `lines` có `form_group`, `c11` đến `c17`; thêm `deduction_remaining`, `amendment_no` (0 là lần đầu); `bridge` (bản chụp bảng đối chiếu) nằm trong `data_to_review` | Không thêm cột cho loại tờ khai, vì đã suy ra được từ `period` |
| `Store.settings.tax_profile` | `{pit_method: "REVENUE_RATE" \| "INCOME", prev_year_revenue: int, business_started_on: date}` | Biết cửa hàng có phải khai từ Q1 không, có phải nộp thông báo nửa năm không, và dùng cách tính TNCN nào |

**Tham số theo ngày hiệu lực** đặt trong `app/modules/tax_compliance/rules.py`, là dữ liệu thuần, không chứa logic. Đây là nơi duy nhất thay cho `settings.TAX_ANNUAL_THRESHOLD`:

```python
THRESHOLDS = [  # (hiệu lực từ, ngưỡng năm, căn cứ)
    (date(2026, 1, 1), 1_000_000_000, "NĐ 68/2026 sửa bởi NĐ 141/2026 (hồi tố)"),
]
VAT_CROSSING_POLICY = "FROM_CROSSING_QUARTER"  # [XÁC MINH] Q1: không tính lại quý trước
INCOME_METHOD_REQUIRED_ABOVE = 3_000_000_000
```

**Seed `tax_categories`** từ 01/01/2026, với `legal_basis` là "Luật 48/2024 Điều 12; Luật 109/2025 Điều 7" và `verified_at = null` cho đến khi kế toán ký. Tỷ lệ lấy theo bảng ở mục 1.4.

## 6. Thuật toán

### 6.1. Bộ tính thuế (`engine.py`, hàm thuần, không đụng cơ sở dữ liệu)

Đầu vào:
* Doanh thu ròng theo `form_group` của từng kỳ con trong năm.
* `tax_profile`.
* Tham số tại ngày đầu kỳ.

```
ytd_prev = tổng doanh thu các quý trước trong năm (mọi nhóm)
must_file = prev_year_revenue > ngưỡng  hoặc  ytd_prev + doanh thu quý > ngưỡng
            hoặc  quý trước đã phải khai
nếu not must_file: không có nghĩa vụ quý (chỉ cộng dồn cho thông báo năm)
nếu ytd > INCOME_METHOD_REQUIRED_ABOVE hoặc pit_method = INCOME: obligation = EXPORT_ONLY
ngược lại:
  remaining = max(0, ngưỡng − ytd_prev)
  với mỗi nhóm g:  c11 = c15 = R[g];  c14 = round_half_up(R[g] × vat_rate[g])
  với các nhóm sắp theo pit_rate giảm dần:
      c16 = min(max(R[g], 0), remaining);  remaining −= c16
      c17 = round_half_up((R[g] − c16) × pit_rate[g])     # R[g] âm (trả hàng nhiều hơn bán) → 0
  deduction_remaining = remaining   # in ra dòng "Bạn còn được tiếp tục trừ"
```

* Làm tròn trên tổng của từng nhóm (`BR-TAX-06`).
* Phần được trừ phân bổ tham lam theo từng quý: nhóm có thuế suất TNCN cao được trừ trước. Ghi `# shortcut:` trong mã: khi một nhóm thuế suất cao chỉ xuất hiện ở quý sau, cách này chưa tối ưu cho cả năm. Nâng cấp khi có cửa hàng nhiều nhóm ngành thật.

### 6.2. Doanh thu ròng của kỳ (nối với `BR-TAX-01`)

`R[g]` = tổng các khoản sau, theo nhóm `form_group`:
* **Cộng:** dòng hóa đơn `NORMAL` và `COMBO_CHILD` của hóa đơn `COMPLETED` có `completed_at` trong kỳ (giờ Việt Nam).
* **Trừ:** tiền hoàn của phiếu trả có `return_time` trong kỳ `[XÁC MINH]`, vì chưa có văn bản nói rõ cách xử lý hàng trả lại ở kỳ sau với hộ tự khai.
* **Cộng:** thu khác (`Expense` loại `OTHER_INCOME`, chưa hủy) có `expense_time` trong kỳ, theo `tax_category_id` của danh mục.

Doanh thu kê khai **không phụ thuộc** đã đối soát hay chưa (`D11`). Đối soát chỉ sinh cảnh báo, trừ một trường hợp: hành động "Bán hàng ngoài POS" tạo ra một khoản thu khác thật, nên làm doanh thu tăng.

### 6.3. Bảng đối chiếu nguồn thu (mới)

Tính trực tiếp từ các bảng đã có, cho kỳ P và từng tài khoản `BANK`/`E_WALLET`:

| Phần | Cách tính |
|---|---|
| Tiền vào theo sao kê | Mọi `BankTransaction` loại `CREDIT` có `transaction_time` trong P, chia theo kết quả đối soát: bán hàng của hóa đơn trong P; bán hàng của hóa đơn kỳ khác; thu khác (gồm bán ngoài POS); không phải doanh thu (theo lý do); phần thừa chờ xử lý; **chưa phân loại** |
| Chuyển khoản theo hóa đơn | `Payment` chuyển khoản đã xác nhận, thuộc hóa đơn hoàn tất trong P, chia theo: khớp sao kê trong P; khớp sao kê kỳ khác; `MANUAL` chưa có giao dịch khớp (kèm số giờ đã chờ) |
| Doanh thu kê khai | Tiền mặt + chuyển khoản theo hóa đơn + thu khác − hoàn trả. **Phải bằng** tổng `R[g]` ở 6.2; lệch là lỗi, phải có test |
| Độ phủ sao kê | Các ngày trong P mà tài khoản không có giao dịch nào, và `imported_at` gần nhất. Chỉ là gợi ý, không chặn |

Khi tạo bản nháp `TaxData`, chụp bảng này vào `data_to_review.bridge`. Khi chốt mà vẫn còn khoản chưa phân loại hoặc còn ngày chưa có sao kê, thì request phải gửi kèm `acknowledge_warnings = true`. Nếu thiếu, trả `TAX_WARNINGS_NOT_ACKNOWLEDGED` (422).

## 7. API (thay đổi so với spec M10/M11)

| Thay đổi | Phương thức, đường dẫn | Quyền | Ghi chú |
|---|---|---|---|
| Mới | `GET /tax/obligations?year=2026` | `tax.manage` | Nhóm, lũy kế, % ngưỡng, các kỳ phải khai kèm hạn nộp, việc tiếp theo (US-01, US-02) |
| Mới | `GET /tax/profile`, `PUT /tax/profile` | `tax.manage` | Ghi `Store.settings.tax_profile`. `PUT /store/settings` từ chối khóa `tax_profile` (MANAGER không được sửa) |
| Mới | `GET /reconciliation/period-bridge?period=2026-Q3` | `reconciliation.manage` | Mục 6.3 |
| Sửa | `POST /reconciliation/{id}/resolve` | — | `IGNORE` thành `CLASSIFY_NON_REVENUE`, bắt buộc có `non_revenue_reason`. `RECORD_OTHER_INCOME` dùng được danh mục "Bán hàng ngoài POS" |
| Sửa | `POST /tax/data`, `GET /tax/periods/{period}/preview` | — | `period` nhận `YYYY-Qn`, `YYYY`, `YYYY-H1` |
| Sửa | `POST /tax/data/{id}/finalize` | — | Thêm `acknowledge_warnings` |
| Sửa | `GET /tax/data/{id}/export?kind=` | — | `kind` gồm `form01cnkd` (các chỉ tiêu xếp như tờ khai), `notice01tkn`, `s1a`, `s2a`, `revenue`, `expense`, `cashbook` |
| Bỏ | `/webhooks/sepay`, `/reconciliation/ledgers`, `/reconciliation/exceptions*`, `/tax/calculate`, `/tax/declarations*` | — | Mã cũ |

Mã lỗi mới: `TAX_WARNINGS_NOT_ACKNOWLEDGED` (422), `TAX_PROFILE_REQUIRED` (422: chưa khai `prev_year_revenue` mà đã tạo dữ liệu quý). Các mã khác giữ như spec.

## 8. Cấu trúc mã nguồn

```
app/modules/tax_compliance/
    rules.py        # tham số có ngày hiệu lực (mục 5), không chứa logic
    engine.py       # hàm thuần: ranh giới kỳ theo giờ VN, xác định nghĩa vụ, tính quý, hạn nộp
    service.py      # gom doanh thu (6.2) → engine → TaxData; chốt, đánh dấu đã nộp, phiên bản
    exporter.py     # Excel: form01cnkd, notice01tkn, s1a, s2a, ... (thêm openpyxl: dùng chung cho đọc sao kê và xuất tệp)
    controller.py, schemas.py
app/modules/reconciliation/
    importer.py     # đọc xlsx/csv, ánh xạ cột, băm chống trùng (M10-R1..R4)
    matcher.py      # BR-REC-02, gọi dịch vụ xác nhận thanh toán của M5
    bridge.py       # 6.3
    service.py, controller.py, schemas.py
xóa: app/modules/webhooks/, app/services/xml_exporter.py, tests cũ của reconciliation/tax_compliance
```

## 9. Lộ trình triển khai

| Bước | Việc | Phụ thuộc | Xong khi |
|---|---|---|---|
| **0 — Làm ngay** | Gỡ `webhooks_router`, `reconciliation_router`, `tax_router` khỏi `server.py`; xóa `SEPAY_*` mặc định trong config; xóa `tests/reconciliation`, `tests/tax_compliance` (test hành vi cũ) | Không | Gọi `/api/v1/tax/calculate` hoặc `/webhooks/sepay` trả 404; bộ test còn lại xanh |
| 1 | `rules.py` + `engine.py` + seed 6 nhóm + test cho các ví dụ ở mục 1.5 và US-08 | Không (**làm song song M5 được**) | Test của engine xanh, không cần cơ sở dữ liệu |
| 2 | **Yêu cầu với M5** (đưa vào kế hoạch M5): `Payment.transfer_code`, `expires_at`, `confirmation_source` (`MANUAL`/`BANK_MATCH`), `confirmed_by`; một hàm `confirm_payment(db, payment, source, ...)` dùng chung; `InvoiceDetail` chụp `tax_category_id`, `form_group`, `vat_rate`, `pit_rate`; `Invoice.completed_at` | M5 | M5 nghiệm thu |
| 3 | M11 dữ liệu thuế: gom doanh thu (6.2), `TaxData` (nháp, chốt, đã nộp, phiên bản, bổ sung lần thứ), `tax/obligations`, `tax/profile`, xuất Excel | M5, M8 (trả hàng), M9 (thu khác) | US-01, 02, 08, 09, 10, 11 đạt |
| 4 | M10: migration bảng đối soát, nhập sao kê (xem trước rồi ghi), khớp, xử lý, danh sách xác nhận tay chưa thấy tiền | M5 | US-03 đến 06 đạt; tiêu chuẩn nghiệm thu 1–12 của spec M10 đạt |
| 5 | Bảng đối chiếu nguồn thu, chụp vào `TaxData`, chặn chốt khi chưa xác nhận cảnh báo | Bước 3, 4 | US-07 đạt; tổng doanh thu ở bảng bằng tổng của engine |

M8 hoặc M9 chưa xong thì Bước 3 vẫn chạy được: phần trả hàng hoặc thu khác bằng 0, kèm cảnh báo trong `data_to_review`.

## 10. Tiêu chuẩn nghiệm thu bổ sung (ngoài spec M10/M11)

| # | Kịch bản | Kết quả mong đợi | Story |
|---|---|---|---|
| T1 | Cửa hàng không có `prev_year_revenue`; Q1 300tr, Q2 350tr | Không có nghĩa vụ quý; `obligations` báo "thông báo năm, hạn 31/01/2027" | US-01 |
| T2 | Ví dụ 2 (vượt ngưỡng ở Q3) | Q3: c14 = 4.000.000, c16 = 350tr, c17 = 250.000; Q4: c17 = 2.250.000 | US-08 |
| T3 | Ví dụ 3 (khai từ Q1, mỗi quý 375tr) | c17 lần lượt 0 / 0 / 625.000 / 1.875.000; `deduction_remaining` lần lượt 625tr / 250tr / 0 / 0 | US-08 |
| T4 | Nhóm (a) 600tr + nhóm (b) 100tr, còn 300tr được trừ | (b) c16 = 100tr, c17 = 0; (a) c16 = 200tr, c17 = 2.000.000 | US-08 |
| T5 | Lũy kế 3,2 tỷ | Nghĩa vụ `EXPORT_ONLY`; không tính TNCN | US-01 |
| T6 | Đổi ngưỡng trong `rules.py` thành 1,2 tỷ từ 2027 | Năm 2026 không đổi; năm 2027 dùng 1,2 tỷ; `ruleSnapshot` của bản cũ giữ 1 tỷ | US-02 |
| T7 | Thu khác 5tr "Bán hàng ngoài POS" ngày 15/09 | Doanh thu (a) quý 3 tăng đúng 5tr | US-05 |
| T8 | `CLASSIFY_NON_REVENUE` không có lý do | 422; có lý do thì không sinh `AccountTransaction` | US-05 |
| T9 | Dữ liệu mục 1.2 | Bảng đối chiếu ra đúng từng dòng; tổng doanh thu bằng tổng của engine (403tr) | US-07 |
| T10 | Chốt khi còn 5tr chưa phân loại, không gửi `acknowledge_warnings` | `TAX_WARNINGS_NOT_ACKNOWLEDGED` | US-07 |
| T11 | v1 đã nộp, tạo v2 rồi nộp | Tệp xuất v2 có "Bổ sung lần thứ 1" | US-10 |
| T12 | Cửa hàng A gọi API thuế hoặc đối soát với dữ liệu của cửa hàng B; MANAGER gọi `/tax/*` | 404 / `PERMISSION_DENIED` | — |
| T13 | Sau Bước 0 | `/webhooks/sepay`, `/tax/calculate` trả 404 | — |

## 11. Câu hỏi mở

**Cần kế toán hoặc pháp lý xác nhận** (không chặn việc viết mã, vì đều là cấu hình):

| # | Câu hỏi | Mặc định đang dùng |
|---|---|---|
| Q1 | Quý vượt ngưỡng: GTGT tính trên doanh thu của quý vượt rồi các quý sau, hay tính lại cả năm? | Từ quý vượt, không tính lại (`VAT_CROSSING_POLICY`) |
| Q2 | Cửa hàng khai từ Q1 (vì năm trước trên ngưỡng) nhưng cả năm lại ≤ 1 tỷ: thuế đã nộp xử lý thế nào? | Chỉ cảnh báo, không tự tính hoàn |
| Q3 | Hàng trả lại của kỳ trước: trừ vào kỳ phát sinh trả hàng, hay khai bổ sung kỳ gốc? | Trừ vào kỳ phát sinh trả hàng |
| Q4 | Thu khác (thưởng doanh số, bồi thường) thuộc nhóm ngành nào? | Nhóm (e), trừ khi danh mục được gắn nhóm khác |
| Q5 | Có áp dụng giảm 20% GTGT (NĐ 174/2025) đến 31/12/2026 không? Áp cho mặt hàng nào? | Không áp dụng |
| Q6 | Tỷ lệ GTGT của nhóm (c) và (đ) | (c) 5%, (đ) để trống |
| Q10 | Định dạng XML của tờ khai trên eTax | V1 chỉ xuất Excel |

**Cần chủ dự án quyết định** (ảnh hưởng phạm vi):

| # | Câu hỏi | Khuyến nghị |
|---|---|---|
| **Q7** | Hộ trên 1 tỷ **bắt buộc** dùng hóa đơn điện tử hoặc máy tính tiền kết nối với cơ quan thuế. Nếu PosTax không xuất được hóa đơn điện tử, những hộ này không thể dùng PosTax làm phần mềm bán hàng chính | V1 nhắm **Nhóm 1** và ghi rõ giới hạn này. Lên kế hoạch tích hợp một nhà cung cấp hóa đơn điện tử thành module riêng **trước khi bán cho Nhóm 2**. Đây là quyết định lớn nhất của module |
| Q8 | Có hỗ trợ tính TNCN cách (b) (thu nhập × 15%) không? | V1: chỉ xuất dữ liệu (doanh thu, chi phí từ M9, tồn kho đầu/cuối kỳ) |
| Q9 | Chốt kỳ khi còn cảnh báo: chặn hẳn hay chỉ cần xác nhận? | Chỉ cần xác nhận (`acknowledge_warnings`) |
| Q11 | Có xuất danh sách tài khoản theo mẫu 01/BK-STK không? | Để sau. Thêm tùy chọn khi tạo tài khoản ngân hàng: "dùng cho kinh doanh" |

## 12. Cần đồng bộ lại vào spec (sau khi duyệt)

1. SYSTEM_SPECIFICATION mục 8 và 8.1: thay bằng bảng ở mục 3; bỏ TT 40/2021 và TT 88/2021; sửa câu "TNCN 0,5% trên toàn bộ doanh thu".
2. `BR-TAX-01`: thêm thu khác vào doanh thu (NĐ 68 Điều 5.1). M11-R8 đổi từ "tách riêng" thành "cộng theo nhóm của danh mục".
3. M11-R3 và tiêu chuẩn nghiệm thu 1 của M11: con số `TNCN = 3.000.000 × 0,5%` sai luật. Phải trừ phần 1 tỷ trước, rồi theo các ví dụ ở mục 1.5.
4. M11-R9: ngưỡng không chỉ để "tham khảo" mà quyết định nghĩa vụ (thông báo năm hay khai quý). Bỏ chữ "không kết luận", vì ngưỡng giờ đã có trong văn bản.
5. M11-R10: tên mẫu sổ theo TT 152 (S1a, S2a đến S2e), không còn S1 đến S7-HKD.
6. M10-R6: `IGNORE` đổi thành `CLASSIFY_NON_REVENUE` kèm lý do.
7. DATABASE_SPECIFICATION 3.10: `tax_categories.form_group`, 6 nhóm; `expense_categories.tax_category_id`.
8. SYSTEM_SPECIFICATION 1.3 "Ngoài phạm vi: hóa đơn điện tử": ghi hệ quả với Nhóm 2 (Q7).

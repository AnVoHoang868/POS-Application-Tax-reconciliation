# Kịch bản bảo vệ đồ án PosTax

Thời lượng: thuyết trình 10 phút (mở báo cáo), demo 5 phút, phản biện 15–20 phút.
Dấu ⚠ là chỗ cần kiểm lại trước ngày bảo vệ, vì tôi chưa xác nhận được bằng mã nguồn hoặc báo cáo.

---

## 1. Việc cần chốt trước ngày bảo vệ

1. Chốt bỏ hay giữ bảng `tax_opening_inventory_items`. Hiện ERD còn 45 bảng, hai biểu đồ lớp còn 45 lớp, mục 2.2.1 còn ghi "45 lớp". Nếu bỏ bảng thì lớp phải là 44. Hội đồng cộng số là thấy.
2. Cập nhật số trang hai danh mục hình vẽ và bảng biểu, rồi xem lại bằng mắt Hình 2.22 phần 5/5, Hình 2.31 và các trang 2.2.3.
3. Hai lỗi chữ còn trong Doc: mục 3.6.3 ghi "lựu chọn tối ưu" (phải là "lựa chọn"), phần Kết luận có câu "tự khớp theo mã chuyển khoản cách nhập sao kê" thiếu từ nối.
4. Chuẩn bị một ví dụ số về thuế để nói được ngay: doanh thu lũy kế 1,2 tỷ thì GTGT và TNCN là bao nhiêu. Tôi có thể chạy bộ tính thuế để lấy con số thật.
5. Chuẩn bị dữ liệu demo (mục 3) và quay sẵn một bản video demo 5 phút làm dự phòng.
6. Chuẩn bị câu trả lời cho "mỗi thành viên làm gì" (câu 29).

---

## 2. Thuyết trình 10 phút

Bạn mở báo cáo, chiếu từng hình khi nói tới. Mỗi mốc dưới đây là một đoạn nói ngắn, không đọc nguyên văn.

| Phút | Nội dung | Mở ở đâu trong báo cáo |
|---|---|---|
| 0:00–0:45 | Bối cảnh: hộ kinh doanh ghi sổ tay, bán hàng, ngân hàng và thuế tách rời. Từ 2026 hộ trên 1 tỷ phải kê khai quý và dùng hóa đơn điện tử. | Mở đầu mục 1 |
| 0:45–1:45 | Đề tài giải bốn việc: bán hàng và kho, đối soát tự động, thuế và hóa đơn điện tử, trợ lý AI. | Mở đầu mục 2 |
| 1:45–3:15 | Thiết kế: 3 nhóm người dùng cộng SePay, kiến trúc Monolith phân tầng, 45 bảng PostgreSQL có pgvector, app Android Kotlin và Compose. | Hình 2.23 (phân module), Hình 2.22 (ERD) |
| 3:15–4:15 | Ba cơ chế kỹ thuật: chống trùng chứng từ bằng khóa UUIDv7, Transactional Outbox cho hóa đơn điện tử, khóa kỳ thuế đã chốt. | Hình 2.31 (Outbox), mục 2.2.4 |
| 4:15–5:30 | Luồng bán hàng và đối soát: VietQR động có mã tham chiếu, SePay báo qua webhook, tự khớp hóa đơn. Sao kê Excel chỉ bổ sung giao dịch sót. | Mục 2.1.3, 2.1.6 |
| 5:30–6:45 | Thuế: bộ tính thuế theo ngưỡng 1 tỷ và 3 tỷ, lũy kế năm và quý, xuất tờ khai Mẫu 01/CNKD, 01/TKN-CNKD, Mẫu số 01 giảm TNCN, sổ S1a và S2a. | Chương 4 mục 4.3.5 |
| 6:45–8:15 | Trợ lý AI: LangGraph, 17 công cụ đọc số liệu giới hạn theo `store_id`, tìm kiếm lai trên kho 28 văn bản thuế, 1.145 đoạn. | Chương 3, Hình 3.6 |
| 8:15–9:15 | Kết quả và hạn chế: hit@8 đạt 38/43 câu với Vietnamese_Embedding. Hóa đơn điện tử mới chạy Sandbox. Giảm 20% GTGT chưa áp dụng. | Kết luận |
| 9:15–10:00 | Hướng phát triển và chuyển sang demo. | Kết luận, hướng phát triển |

Mẹo thời gian: nếu bị lố, cắt phần ba cơ chế kỹ thuật xuống một câu, đừng cắt phần thuế và AI vì hội đồng hay hỏi hai phần này.

Ba câu chủ chốt nên thuộc:
- "PosTax nối bán hàng, đối soát, thuế và hóa đơn điện tử trong một ứng dụng, chủ hộ không phải tự ghép từ nhiều công cụ."
- "Hệ thống tính ở mức chưa giảm nên không nộp thiếu thuế. Khoản giảm là phần nộp dư, được bù trừ hoặc hoàn theo Điều 12 Nghị định 68/2026."
- "Hóa đơn điện tử đang chạy Sandbox. Muốn chạy thật, từng hộ tự đăng ký SePay, vì hóa đơn phải đứng tên từng hộ."

---

## 3. Demo 5 phút

### Chuẩn bị (làm một ngày trước và một giờ trước)

- Bật máy cá nhân chạy dịch vụ embedding (GPU), kiểm tra kết nối Tailscale. Nếu mất, chỉ phần hỏi đáp quy định thuế ngừng.
- Kiểm tra `https://api.postax.app/docs` trả lời, SePay Sandbox còn khóa, Gemini còn hạn mức (gói miễn phí dễ hết).
- Nạp sẵn dữ liệu: vài sản phẩm có mã vạch, một voucher, doanh thu lũy kế gần mốc 1 tỷ để màn thuế có nội dung, một hóa đơn sao kê chưa khớp.
- Điện thoại sạc đầy, có 4G dự phòng nếu mạng phòng bảo vệ kém.
- Chạy thử trọn kịch bản một lượt, đồng hồ bấm giờ.
- Quay video màn hình toàn bộ kịch bản, để sẵn trên máy tính.

### Kịch bản

| Phút | Thao tác | Điều cần nói |
|---|---|---|
| 0:00–0:15 | Đăng nhập, màn tổng quan | "Ba vai trò dùng chung một app, quyền theo cờ chức năng." |
| 0:15–1:45 | Bán hàng: chọn hai sản phẩm, áp voucher, thanh toán chuyển khoản, hiện VietQR | "Mã VietQR có số tiền và mã tham chiếu riêng cho từng đơn." |
| | Kích giao dịch tiền về theo cách bạn đã cấu hình | "SePay báo qua webhook, hệ thống tự khớp theo mã, thu ngân không phải chụp màn hình." |
| 1:45–2:30 | Mục Hóa đơn điện tử, xem trạng thái | "Phát hành bất đồng bộ qua Outbox, SePay lỗi thì hệ thống thử lại." |
| 2:30–3:30 | Tổng quan thuế: doanh thu lũy kế so với ngưỡng, mở tờ khai quý, xuất Word | "Tờ khai quý đã chốt bị khóa, muốn sửa phải lập tờ khai bổ sung." Mở file Word cho hội đồng thấy. |
| 3:30–4:30 | Trợ lý AI, hai câu: "doanh thu hôm nay" và một câu quy định thuế | "Số liệu lấy từ công cụ đọc theo cửa hàng, quy định có trích dẫn điều khoản." |
| 4:30–5:00 | Nếu còn thời gian: đối soát sao kê, danh sách khoản chưa khớp | "Sao kê chỉ bổ sung giao dịch sót." |

### Nếu sự cố

- Mất mạng hoặc API lỗi: chuyển sang video dự phòng, nói "tôi chuyển sang bản quay sẵn vì mạng phòng bảo vệ".
- AI không trả lời: nói "dịch vụ embedding chạy trên máy cá nhân, kết nối đang gián đoạn", mở ảnh hoặc video đã quay.
- Webhook không về: mở danh sách giao dịch đã khớp từ lần chạy thử.

---

## 4. Câu hỏi phản biện thường gặp và cách trả lời

Mỗi câu trả lời nên nói trong 20–40 giây. Nếu không chắc, nói "em xin phép kiểm tra lại mã nguồn và trả lời sau", đừng bịa.

### A. Đề tài và phạm vi

**1. Khác gì KiotViet, Sapo?**
Các phần mềm đó mạnh về bán hàng nhưng thuế thường chỉ ở mức báo cáo doanh thu. PosTax tính thuế theo khung pháp lý 2026, lập tờ khai và sổ theo mẫu, đối soát tự động qua webhook và có trợ lý AI tra quy định. Em đã thử một ứng dụng cùng loại và thấy phần giảm thuế chưa xử lý, nên đồ án nói rõ giới hạn của mình thay vì hứa nhiều.

**2. Vì sao chỉ nhóm phân phối, cung cấp hàng hóa?**
Mỗi nhóm ngành có thuế suất riêng (nhóm này GTGT 1%, TNCN 0,5%). Làm đúng một nhóm trước để kiểm thử kỹ, bộ tính thuế thiết kế theo tập quy tắc nên thêm nhóm khác là thêm dòng thuế suất. Đã ghi trong hạn chế và hướng phát triển.

**3. Chủ hộ có nhiều chi nhánh thì sao?**
Hiện một cửa hàng là một hộ kinh doanh. Chưa gộp doanh thu nhiều chi nhánh cho một chủ hộ. Đã nêu ở phần hạn chế.

### B. Thuế

**4. Doanh thu vượt 1 tỷ giữa năm thì hóa đơn trước đó xử lý ra sao?**
Thuế tính trên doanh thu lũy kế từ đầu năm, không tính theo từng hóa đơn. Hóa đơn lập trước khi vượt ngưỡng vẫn nằm trong doanh thu lũy kế. Pháp luật hiện chưa hướng dẫn rõ hóa đơn trước ngưỡng có ghi khoản giảm hay không, và hai trả lời của cơ quan thuế trên cổng hỏi đáp chưa thống nhất [36][37]. Vì vậy hệ thống không tự điều chỉnh hóa đơn đã lập. ⚠ Kiểm lại câu "không tự điều chỉnh" trong mã nguồn trước khi nói.

**5. Vì sao chưa áp giảm 20% thuế GTGT?**
Bốn lý do: hệ thống chưa biết mặt hàng nào chịu thuế suất 10%; ghi chú giảm phải có trên hóa đơn lúc xuất nhưng hộ chưa biết khi nào vượt 1 tỷ; chính sách hết hiệu lực 31/12/2026; hướng dẫn của cơ quan thuế chưa thống nhất. Hệ thống tính ở mức chưa giảm nên không nộp thiếu, phần nộp dư được bù trừ hoặc hoàn theo Điều 12 Nghị định 68/2026. Đã ghi ở Kết luận và Bảng 2.12.

**6. Vì sao giảm 30% TNCN áp mặc định, không có công tắc?**
Nghị định 398/2026 áp cho hộ doanh thu năm không quá 10 tỷ. Công tắc dễ làm người dùng bật nhầm. Hộ nộp Mẫu số 01 kèm tờ khai quý để được giảm, và màn hình có một dòng nhắc "Nộp kèm tờ khai quý". Hạn chế: chưa kiểm điều kiện cá nhân cư trú, đã ghi ở Kết luận.

**7. Hộ dưới 1 tỷ phải làm gì?**
Không chịu GTGT, không nộp TNCN, chỉ thông báo doanh thu năm trên Mẫu 01/TKN-CNKD. Hệ thống xuất mẫu này. Hộ trên 1 tỷ đến 50 tỷ kê khai quý trên Mẫu 01/CNKD.

**8. ERD có bảng hàng tồn đầu kỳ nhưng app không dùng?**
Bảng phục vụ phương pháp tính theo lợi nhuận, backend đã có API và bảng kê 01/BK-HTK, app Android chưa có màn nhập. Đồ án tập trung phương pháp tỷ lệ trên doanh thu. Đã đưa vào phần mở rộng. ⚠ Nếu bạn quyết định bỏ bảng này thì bỏ câu này.

**9. Sao không có Mẫu 02/CNKD-TNCN-QTT?**
Mẫu này chỉ dành cho hộ tính thuế theo thu nhập tính thuế (Thông tư 18/2026/TT-BTC, Điều 4). Hệ thống chỉ tính theo tỷ lệ nhân doanh thu nên chưa cần. Đã ghi ở hạn chế.

**10. Làm sao đảm bảo số thuế đúng?**
Ba lớp: kiểm thử tự động cho bộ tính thuế; hàm chốt tờ khai đối chiếu `inputs_hash` để phát hiện số liệu đã đổi; kỳ thuế đã chốt bị khóa, muốn sửa phải lập tờ khai bổ sung.

### C. Thanh toán, đối soát, hóa đơn điện tử

**11. Đối soát tự động hoạt động thế nào?**
Mỗi đơn chuyển khoản sinh mã VietQR có mã tham chiếu riêng. Khi tiền về, SePay gọi webhook của hệ thống, `ReconciliationService` tách mã chuyển khoản, khớp hóa đơn, ghi nhận khoản lệch tiền hoặc chưa khớp vào danh sách riêng. Sao kê Excel hoặc CSV chỉ dùng bổ sung giao dịch bị sót.

**12. Webhook bị gọi lặp hoặc giả mạo thì sao?**
Webhook không dùng token người dùng, được xác thực bằng khóa bí mật riêng của từng cửa hàng gửi trong header `Authorization`. ⚠ Kiểm lại trong `ReconciliationService.record_provider_line` cách chống ghi trùng cùng một mã giao dịch của SePay, và nhớ code này đang ở nhánh `feature/m10-sepay-webhook`, cần chắc đã gộp vào bản chạy trên api.postax.app.

**13. Hóa đơn điện tử: Sandbox khác Live thế nào, hộ dùng thật ra sao?**
Sandbox là hóa đơn thử, không gửi cơ quan thuế. Muốn chạy thật, từng hộ tự đăng ký tài khoản SePay eInvoice, mua gói hóa đơn và chữ ký số khớp mã số thuế, chờ cơ quan thuế duyệt đăng ký. Hệ thống chỉ gửi theo cặp khóa của môi trường tương ứng, SePay đối chiếu với tài khoản của hộ. Hệ thống không làm thay các bước đăng ký vì chúng thuộc từng người bán. Đã nêu ở Kết luận.

**14. Transactional Outbox là gì, sao cần?**
Ghi hóa đơn và dòng chờ gửi trong cùng một giao dịch cơ sở dữ liệu, tiến trình nền đọc dòng chờ rồi mới gọi SePay. Nhờ vậy SePay chậm hoặc lỗi cũng không làm mất hoặc làm kẹt đơn bán, và hệ thống thử lại được. Trạng thái xem ở Hình 2.31.

### D. Thiết kế kỹ thuật

**15. Vì sao Monolith, không microservice?**
Nhóm nhỏ, một cơ sở dữ liệu giúp giữ tính nhất quán ACID giữa kho, hóa đơn và sổ quỹ trong một giao dịch, và chỉ cần ba container nên chạy được trên máy chủ 2 GB RAM. Code vẫn tách module nên tách dịch vụ sau này không khó. Báo cáo có nguồn cho lựa chọn này ở mục 1.3.1.

**16. UUIDv7 có thực sự là kỹ thuật chống trùng không?**
Kỹ thuật là khóa chống lặp (idempotency key). UUIDv7 chỉ là kiểu mã để máy khách tự sinh khóa mà không cần hỏi máy chủ, và vì sắp theo thời gian nên chỉ mục cơ sở dữ liệu ghi nhanh hơn mã ngẫu nhiên. Máy chủ chặn trùng bằng khóa duy nhất cộng so sánh `request_hash`. Cùng khóa cùng nội dung trả kết quả cũ, cùng khóa khác nội dung báo lỗi. Cách nói "gần như không trùng" là xác suất rất nhỏ, và máy chủ vẫn có ràng buộc duy nhất làm lớp bảo vệ cuối.

**17. Thu ngân bấm hai lần hoặc mất mạng giữa chừng?**
App sinh id chứng từ một lần ở ViewModel rồi gửi lại cùng id khi thử lại (mã nguồn ghi rõ ở các DTO thanh toán, nhập hàng, khách hàng). Vì vậy bấm lại hay thử lại cũng chỉ ra một đơn. Điểm yếu: nếu người dùng thoát màn hình rồi tạo đơn mới thì là đơn mới, đó là hành vi đúng.

**18. Hai máy cùng bán lô cuối cùng?**
Khi thanh toán, hệ thống khóa dòng kho và trừ tồn theo lô gần hết hạn trước (FEFO) trong một giao dịch, máy thứ hai phải đợi rồi nhận báo hết hàng.

**19. Phân quyền làm thế nào?**
Theo cờ chức năng (`sale.create`, `product.write`...), không theo tên vai trò. Mỗi API kiểm cờ, mọi truy vấn giới hạn theo `store_id` của người đăng nhập.

**20. Sao ERD nhiều cột hơn lớp thiết kế?**
Biểu đồ lớp chỉ nêu thuộc tính chính để dễ đọc. Danh sách đầy đủ cột, gồm khóa ngoại, cột thời gian và trường chi tiết, nằm ở Hình 2.22. Câu này đã có trong mục 2.2.2.

**21. Bảo mật?**
Mật khẩu băm bcrypt, JWT kèm `token_version` để vô hiệu hóa phiên cũ khi đổi thông tin bảo mật, khóa SePay của hộ mã hóa bằng `EINVOICE_SECRET_KEY`, không ghi token hay số tài khoản ra log.

### E. Trợ lý AI

**22. Vì sao RAG, LangGraph?**
Văn bản thuế thay đổi nên huấn luyện lại mô hình không kịp và không trích dẫn được, RAG cho phép cập nhật kho văn bản mà không đổi mô hình. LangGraph điều phối nhánh: số liệu, quy định, từ chối, chào hỏi.

**23. Làm sao tránh AI bịa số liệu hoặc điều luật?**
Số liệu lấy từ 17 công cụ đọc dữ liệu cửa hàng, không để mô hình tự nhớ. Con số trong câu trả lời được kiểm với bằng chứng của công cụ. Quy định phải có trích dẫn điều khoản, thiếu căn cứ thì từ chối. Hạn chế: kiểm con số mới ở mức cảnh báo, suy luận pháp lý chưa kiểm bằng mã.

**24. Số liệu đánh giá, vì sao chọn Vietnamese_Embedding khi gte có hit@8 cao hơn?**
Trên 43 câu có đáp án ở chế độ lai: gte 40/43 (93,0%), Vietnamese_Embedding 38/43 (88,4%), e5 35/43 và e5 còn bị cắt cụt 373/1.145 đoạn vì giới hạn 512 token. Em giữ Vietnamese_Embedding vì thang điểm cosine ổn định hơn: khi đặt ngưỡng loại câu ngoài kho chỉ loại nhầm 3/43 câu có đáp án, so với 14/43 của gte. Hệ thống đã kiểm thử đầu cuối trên mô hình này, chuyển sang gte được ghi là khuyến nghị sau.

**25. Dữ liệu cửa hàng có gửi cho Gemini không?**
Mô hình chỉ nhận kết quả công cụ cần cho câu hỏi, không nhận cả cơ sở dữ liệu. Bộ lọc nhận diện email, số điện thoại và dãy số dài. Hạn chế đã nêu: chưa nhận ra họ tên viết tự do.

**26. Đánh giá còn mỏng?**
Đúng, và báo cáo nói rõ ở mục 3.6.5: bộ truy xuất 43 câu, tư vấn thuế mới thẩm định thủ công trên 5 tình huống, chưa chạy lặp nhiều lượt do giới hạn hạn mức gói miễn phí.

### F. Chung

**27. Kiểm thử thế nào?**
Pytest cho các module bán hàng, nhập hàng, đối soát, tính thuế, hóa đơn điện tử, AI; thêm bộ câu hỏi chấm tự động cho AI (175 câu định tuyến, 47 câu truy xuất, 80 câu số liệu). ⚠ Nếu hội đồng hỏi số lượng test, chạy `make test` trước để có con số thật.

**28. Hạn chế lớn nhất và nếu có thêm thời gian?**
Hạn chế lớn nhất là hóa đơn điện tử mới ở Sandbox và giảm 20% GTGT chưa áp dụng. Làm tiếp: chuyển Live, thêm cờ hàng đủ điều kiện giảm cho từng sản phẩm, thêm nhóm ngành khác, tờ khai quyết toán, và cho AI lập kế hoạch nhiều bước.

**29. Mỗi thành viên làm gì?**
⚠ Bạn tự điền: ai làm backend, ai làm Android, ai làm AI, ai làm thuế.

**30. Có triển khai thật được không, chi phí?**
Máy chủ EC2 2 vCPU 2 GB đang chạy backend và cơ sở dữ liệu. Dịch vụ embedding cần tối thiểu 4 GB RAM với gte hoặc e5, 8 GB với Vietnamese_Embedding nếu chạy CPU, hoặc 1,3 GB VRAM nếu chạy GPU, nên khi triển khai thật cần nâng máy chủ hoặc dùng máy có GPU.

---

## 5. Câu hỏi bẫy, nên chuẩn bị tâm lý

- "Số tiền thuế này đúng chưa, ai xác nhận?" Hệ thống hỗ trợ tính theo quy định, không thay kế toán. Trả lời: số liệu có thể đối chiếu từ sổ S1a, S2a, và tờ khai có dòng nhắc nộp kèm Mẫu số 01.
- "Sao không dùng tài khoản SePay Live để demo?" Vì hóa đơn Live đứng tên từng hộ và gửi cơ quan thuế thật; đồ án dùng Sandbox để không phát hành hóa đơn thật.
- "Ứng dụng có chạy offline không?" ⚠ Chưa kiểm, đừng khẳng định. Nếu không chắc, nói ứng dụng cần kết nối máy chủ.
- "Các điều luật trong kho văn bản có còn hiệu lực?" Kho gồm 28 văn bản còn hiệu lực, sửa đổi áp thẳng vào đoạn gốc, chưa tách phiên bản theo mốc ngày giữa kỳ. Đã ghi ở mục 3.6.5.

# ADR-M11-0002: Thay `einvoice-mock` bằng nhà cung cấp thật SePay eInvoice API v1

- Trạng thái: **Đề xuất** (cập nhật 2026-11-23: S10a đến S10g đã làm, S10h đã làm phần mã và tài liệu; xem mục 13A và `backend/Docs/M11_SEPAY_RELEASE_CHECKLIST.md`). Chờ chủ dự án chốt các mục ở phần 14 và SePay trả lời các câu còn mở ở phần 13A. Mỗi điểm chưa chốt đều có phương án mặc định để dev làm tiếp.
- Ngày: 2026-11-20. Tác giả: Solution Architect. Nhánh đã đọc: `feature/m11` (commit `1f0f901`). Migration head lúc đọc: `q1a3c5e7f9b1`.
- Thay thế một phần: ADR-M11-0001 quyết định D-08 (mock là provider duy nhất), mục 3.4 (CHECK `provider_code IN ('MOCK')`, `ck_invoice_einvoices_issued`), mục 9.1 (Protocol và cách ánh xạ lỗi), 9.3 (worker giả định phản hồi tức thì), 9.6 (vai trò của mock), 9.7 (đăng ký đồng bộ). Các phần khác của ADR-M11-0001 giữ nguyên.
- Quyết định của chủ dự án đầu vào (2026-11-20): khi vận hành thật, hộ kinh doanh vẫn phải dùng dịch vụ hóa đơn điện tử của bên thứ ba, nên tự giả lập nhà cung cấp không hợp lý. Quyết định này **thay** ý kiến trước đó "giữ mock như hiện tại".
- Nguồn đã đọc:
  - Ghi chép nghiên cứu SePay eInvoice API v1 (2026-11-20, tóm tắt từ developer.sepay.vn). Những chỗ ghi chép đánh dấu `[?]` được ADR này giữ là `[XÁC MINH]`, không tự suy thêm.
  - Mã nguồn `backend/app/modules/tax/einvoice/*`, `collector/einvoice_source.py`, `db/models/einvoice.py`, migration `o9e1a3c5d7f9`, `p0f2b4d6e8a0`, `core/config.py`, `docker-compose*.yml`, `einvoice-mock/`, `tests/tax/einvoice/*`, `api/einvoice_controller.py`, `api/einvoice_schemas.py`, DTO Android `EinvoiceDtos.kt`, `EinvoiceModels.kt`.
  - `frontend/doc/specs/m11-spec.md` mục 2 (R12), 8, 8A, 16 (điểm 28, 38, 41); ADR-M11-0001 mục 3.4, 8, 9, 13.
- Nhãn: `[NHÁP]` là quyết định tạm, đổi được mà không phải sửa lược đồ. `[XÁC MINH]` là chỗ tài liệu SePay hoặc văn bản pháp luật chưa rõ, phải hỏi SePay hoặc kế toán trước khi lên prod.

## Mục lục
0. Kết luận ngắn
1. Bảng quyết định D-0002-nn
2. (A) Bối cảnh, ràng buộc, mô hình tài khoản nhà cung cấp
3. (B) Kiến trúc provider
4. (C) Dữ liệu, migration, payload
5. (D) Luồng thiết lập (onboarding) và trạng thái đăng ký
6. (E) Hợp đồng API cho Android
7. (F) Vai trò còn lại của `einvoice-mock`, tách môi trường, cấu hình
8. (G) Kế hoạch chia lát và kiểm thử
9. (H) Chuyển đổi dữ liệu đang chạy
10. Ranh giới giao dịch và khóa
11. Yêu cầu phi chức năng
12. Rủi ro
13. Câu hỏi gửi SePay (13A: sự thật đã xác minh và trạng thái; 13B: căn cứ pháp lý mới)
14. Quyết định chờ chủ dự án
15. Hệ quả

---

## 0. Kết luận ngắn

- Mỗi hộ kinh doanh (một cửa hàng PosTax) **tự có tài khoản SePay eInvoice** và nhập `client_id`/`client_secret` vào PosTax. PosTax không làm "tài khoản trung tâm", vì người bán ghi trên hóa đơn phải là hộ (MST của hộ, chữ ký số của hộ). Khóa bí mật được mã hóa ở tầng ứng dụng.
- Thêm lớp mới `SepayEinvoiceProvider`. Lớp `HttpEinvoiceProvider` của mock không sửa. Protocol được mở rộng cho cách phát hành **bất đồng bộ** của SePay: gửi xong nhận `tracking_code`, rồi hỏi lại trạng thái cho tới khi có kết quả. Có thêm trạng thái "kết quả chưa xác định": ở trạng thái này tuyệt đối không tự gửi lại.
- `reference_code` gửi SePay là `einvoice_outbox.id`. Đây cũng là khóa chống trùng hiện có, nên giữ nguyên khi gửi lại. Nếu SePay trả 409 `EINVOICE_DOCUMENT_EXISTED` thì hệ thống tra cứu chứng từ đó và ghi nhận nó, không coi là lỗi.
- Đăng ký hóa đơn điện tử làm trên web SePay, không có API. `POST /tax/einvoices/registration` đổi nghĩa thành "đồng bộ trạng thái với SePay". Thêm API nhập khóa, chọn tài khoản và mẫu, tải PDF/XML qua backend.
- `einvoice-mock` **không bị xóa ngay**. Nó bị giới hạn vào hai việc: demo không cần mạng và kịch bản 8A.7 trong CI. Prod cấm dùng mock. Ở mỗi chứng từ, `provider_code` ghi rõ chứng từ thuộc mock hay SePay, để dữ liệu giả và thật không lẫn vào nhau.
- **Rủi ro cao nhất:**
  1. Loại hóa đơn: SePay phát hành hóa đơn điện tử có mã, ký hiệu dạng `C26T..`. Spec R12 lại yêu cầu hộ bán lẻ trên 1 tỷ dùng **hóa đơn khởi tạo từ máy tính tiền**. Chưa rõ SePay có đáp ứng không `[XÁC MINH]`.
  2. Phát hành trùng hoặc mất dấu chứng từ khi kết quả chưa xác định.
  3. Lộ `client_secret` hoặc khóa mã hóa.
  4. MST của tài khoản SePay khác MST của cửa hàng: API không trả MST của tài khoản `[XÁC MINH]`.

---

## 1. Bảng quyết định D-0002-nn

| Mã | Quyết định | Nhãn |
|---|---|---|
| D-0002-01 | Provider thật duy nhất ở prod là SePay eInvoice API v1. `EINVOICE_PROVIDER` nhận `NONE` \| `MOCK` \| `SEPAY`. Khi `ENVIRONMENT=production` mà `EINVOICE_PROVIDER=MOCK` thì ứng dụng **không khởi động** (BR-SEC-04). | |
| D-0002-02 | Mô hình tài khoản: mỗi cửa hàng (một hộ, một MST) có tài khoản SePay eInvoice riêng (phương án A2). Tài khoản trung tâm (A1) bị loại. Mô hình đối tác nhiều MST (A3) chờ SePay trả lời. | A3 `[XÁC MINH]` |
| D-0002-03 | `client_secret` mã hóa AES-256-GCM ở tầng ứng dụng, khóa lấy từ biến môi trường `EINVOICE_SECRET_KEY`, có `key_id` để xoay khóa. Lưu ở bảng riêng `einvoice_provider_secrets`. API không bao giờ trả về khóa và mã không ghi khóa ra log. Thêm thư viện `cryptography`. | |
| D-0002-04 | Token Bearer 24 h được cache trong bộ nhớ theo cửa hàng. Làm mới khi token còn dưới 1 h hoặc khi gặp 401 `TOKEN_EXPIRED` (chỉ làm mới một lần cho mỗi request). Mỗi cửa hàng có một `asyncio.Lock` để hai tác vụ không cùng làm mới. | Nhiều tiến trình `[XÁC MINH]` |
| D-0002-05 | Protocol mở rộng. Mọi phương thức nhận `ProviderContext` (cửa hàng, tài khoản, mẫu, ký hiệu). Thêm các kiểu kết quả `ProviderAccepted` (đã nhận, có `tracking_code`), `ProviderUnknown`, `ProviderAccountBlocked`. `status` tra theo `tracking_code`, `lookup` tra theo `reference_code`. Mỗi provider khai báo `capabilities`. | |
| D-0002-06 | `reference_code = str(einvoice_outbox.id)`, giữ nguyên với mọi lần gửi lại của cùng dòng outbox. Gặp 409 `EINVOICE_DOCUMENT_EXISTED` thì tra cứu theo `reference_code` và ghi nhận chứng từ, không coi là lỗi. | Độ dài tối đa `[XÁC MINH]` |
| D-0002-07 | Outbox thêm trạng thái `POLLING` (đang chạy, chờ kết quả) và `UNKNOWN` (dừng, cần người xử lý); thêm cột `tracking_code`, `submitted_at`. Lịch hỏi trạng thái tính từ thời gian đã trôi qua và `retry.next_retry_at` của SePay. Quá 2 h chưa có kết quả thì chuyển `UNKNOWN`. | Lịch `[NHÁP]` |
| D-0002-08 | Lỗi ở mức tài khoản (`BILLING_IS_UNPAID`, `QUOTA_HAS_BEEN_USERD_UP`, `REGISTRATION_NOT_COMPLETE`, `REGISTRATION_NOT_TAX_APPROVED`, `INVOICE_DATE_BEFORE_TAX_APPROVAL`, `EINVOICE_ACCOUNT_NOT_FOUND`, khóa sai) **tạm ngưng cả cửa hàng** (`suspended_reason`). Không đánh `FAILED` từng hóa đơn và không tính vào `attempt`. | |
| D-0002-09 | Outbox lưu payload chuẩn trung lập `einvoice.v2`. Các trường phụ thuộc lúc gửi (`issued_date`, `provider_account_id`, `template_code`, `invoice_series`, `seller_store_xid`, `reference_code`) do adapter chèn vào lúc gửi. Mock cũng đọc `einvoice.v2` qua adapter. | |
| D-0002-10 | Dùng mẫu `template_code = "2"` (hóa đơn bán hàng) cho hộ nộp thuế theo tỷ lệ %. Ghi chú giảm VAT 20% đưa vào `notes`. | `[XÁC MINH]` kế toán |
| D-0002-11 | Số lượng có chữ số thập phân thứ 3 khác 0 (SePay chỉ nhận 2 chữ số): dòng đó gửi `quantity = 1`, `unit_price = thành tiền`, tên hàng kèm số lượng thật. | `[NHÁP]`, kế toán xác nhận |
| D-0002-12 | Ngày lập hóa đơn là ngày gửi (SePay chỉ nhận ngày hiện tại). Hóa đơn lập khác ngày bán thì `notes` ghi ngày và mã giao dịch POS. Cờ `late_issued` tính khi đọc, không lưu. Kỳ thuế vẫn theo ngày hoàn tất ở POS (collector không đổi). | `[XÁC MINH]` |
| D-0002-13 | Người mua: v1 phát hành cho khách lẻ không có thông tin người mua. Việc thu thập thông tin người mua (MST, tên công ty) là lát riêng S10i, cần sửa M5. | `[NHÁP]` |
| D-0002-14 | SePay không có API hủy. Thao tác `ERROR_NOTICE` không hỗ trợ với SePay (`EINVOICE_OPERATION_UNSUPPORTED`). Hóa đơn thay thế tự động hoãn. v1 xử lý sai sót bằng hóa đơn điều chỉnh (từ trả hàng) và thao tác tay trên web SePay. | |
| D-0002-15 | Không đăng ký qua API. `registration_status` thêm `PENDING`. `registered_at` là ngày cơ quan thuế chấp thuận (`tax_authority_approved_date`). Thêm `issuing_since`. Scanner chỉ quét chứng từ từ `max(registered_at, issuing_since)`. | |
| D-0002-16 | Với SePay, chứng từ `ISSUED` **không bắt buộc** `tax_authority_code` (API không trả mã cơ quan thuế `[XÁC MINH]`). Thêm vào `invoice_einvoices` các cột `provider_code`, `tracking_code`, `provider_total_amount`. | |
| D-0002-17 | Đối chiếu: chứng từ do API phát hành được so bằng số đã lưu lúc nhận kết quả. Danh sách SePay chỉ đọc `source=manual` để tìm chứng từ hộ tự lập trên web (`PROVIDER_ONLY`). | Bộ lọc ngày `[XÁC MINH]` |
| D-0002-18 | Tải PDF/XML đi qua backend: `GET /tax/einvoices/{id}/files/{pdf\|xml}`. Ứng dụng không gọi SePay và không biết khóa. | |
| D-0002-19 | Tách môi trường: prod chỉ dùng SePay prod; dev mặc định dùng mock, dùng SePay sandbox khi có khóa sandbox; CI dùng `FakeProvider` và `FakeSepayTransport` chạy trong tiến trình; kiểm thử hợp đồng với sandbox bật bằng cờ môi trường. | |
| D-0002-20 | Không trộn dữ liệu: mỗi chứng từ có `provider_code`. Khi chuyển cửa hàng từ mock sang SePay, hàng đợi mock bị hủy. Hóa đơn điều chỉnh chỉ tạo cho bản gốc cùng provider. Chứng từ mock hiện nhãn "MÔ PHỎNG". | |
| D-0002-21 | Một `provider_account_id` chỉ thuộc một cửa hàng (unique từng phần). Giữ `TAX_CODE_TAKEN` (một MST một cửa hàng). | |
| D-0002-22 | Giới hạn tần suất phía PosTax: mỗi tài khoản SePay tối đa 1 request đồng thời, mỗi tiến trình tối đa 5 request/giây. Tôn trọng 429 và `Retry-After`. | `[NHÁP]` |

---

## 2. (A) Bối cảnh, ràng buộc, mô hình tài khoản nhà cung cấp

### 2.1. Vì sao đổi

- Spec 8A.1 thiết kế mock để "đổi sang nhà cung cấp thật chỉ phải viết thêm một lớp cài đặt giao diện". Khảo sát mã cho thấy điều đó **không đúng** với SePay. Các điểm lệch:

| # | Mã hiện tại (theo mock) | SePay eInvoice v1 | Hệ quả |
|---|---|---|---|
| 1 | `HttpEinvoiceProvider` hard-code đường dẫn (`/v1/invoices/{ref}/adjust`) và JSON của mock | `/v1/invoices/create`, `/v1/invoices/adjust` với `original_invoice_reference_code` trong body, token Bearer | Cần lớp mới, không vá lớp cũ |
| 2 | `X-Api-Key` dùng chung toàn hệ thống | Basic `client_id:client_secret` của **từng tài khoản**, đổi lấy token 24 h | Provider phải biết đang gửi cho cửa hàng nào |
| 3 | Header `Idempotency-Key = outbox.id` | Không có header này; chống trùng bằng `reference_code` (unique, gửi trùng → 409) | Chuyển khóa chống trùng vào body |
| 4 | Worker coi kết quả là `ISSUED` ngay, kèm `tax_authority_code` | Bất đồng bộ: nhận `tracking_code`, rồi hỏi lại thấy `Pending`/`Success`/`Failed`. SePay tự thử lại tối đa khoảng 2 h. Không thấy trường mã cơ quan thuế | Trạng thái outbox mới; nới `ck_invoice_einvoices_issued` |
| 5 | `provider_code` bị CHECK chỉ `'MOCK'` | — | Migration |
| 6 | Đăng ký đồng bộ (`POST /v1/registrations` → `ACCEPTED`) | Đăng ký trên my.sepay.vn, không có API. Đọc được `provider-accounts` (`active`, `tax_authority_approved_date`, `templates`) | Đổi luồng thiết lập |
| 7 | Payload không có người mua, thuế suất, phương thức thanh toán, mẫu số, ký hiệu, chiết khấu | Có đủ các trường đó; `quantity` tối đa 2 chữ số thập phân; `issued_date` chỉ được là ngày hiện tại | Viết lại phần dựng payload |
| 8 | `notify_error`, `replace` gọi theo `provider_ref` trên URL | Không có API hủy, không có API thông báo sai sót; mỗi hóa đơn chỉ thay thế được một lần | Bỏ `ERROR_NOTICE` với SePay |
| 9 | `list_issued` lọc theo MST và khoảng ngày | Danh sách lọc theo `page`, `source`, `document_type`, `seller_store_xid`; không thấy lọc theo ngày `[XÁC MINH]` | Đổi cách đối chiếu |
| 10 | Một MST một cửa hàng (`TAX_CODE_TAKEN`) | Một tài khoản có thể có nhiều địa điểm (`business-locations`); chưa rõ một tài khoản có nhiều MST được không `[XÁC MINH]` | Giữ một MST một cửa hàng; một tài khoản một cửa hàng |

### 2.2. Ràng buộc pháp lý và vận hành (trích spec)

- R12 (ND254 Điều 6.1): hộ có doanh thu trên 1 tỷ phải dùng hóa đơn điện tử có mã của cơ quan thuế **hoặc** hóa đơn từ máy tính tiền kết nối cơ quan thuế. Hộ bán lẻ trực tiếp cho người tiêu dùng thuộc nhóm dùng hóa đơn từ máy tính tiền.
- Theo quy tắc ký hiệu hóa đơn (TT78/2021 Điều 4, kiến thức chung, cần kế toán đối chiếu với văn bản hiện hành): ký tự thứ 4 của ký hiệu là `T` nghĩa là hóa đơn đăng ký với cơ quan thuế, `M` nghĩa là hóa đơn khởi tạo từ máy tính tiền. Ví dụ ký hiệu của SePay là `C26TSE`, tức hóa đơn có mã loại `T`. **[XÁC MINH]** Với hộ bán lẻ có doanh thu trên 1 tỷ, hóa đơn có mã loại `T` qua SePay/Mắt Bão có đáp ứng nghĩa vụ không, hay bắt buộc phải là hóa đơn máy tính tiền (`M`)? Đây là câu hỏi Q-S01 cho SePay và câu hỏi cho kế toán.
- SePay dẫn căn cứ ND123/2020 và TT78/2021. Spec M11 dẫn ND254 và TT91 (văn bản mới hơn). **[XÁC MINH]** SePay đã cập nhật theo ND254 và ND70/2025 chưa.
- ND254 Điều 9: thời điểm lập hóa đơn là lúc giao hàng. SePay chỉ nhận `issued_date` là ngày hiện tại. Hóa đơn gửi bù sau sự cố vì vậy sẽ mang ngày gửi (xem 4.5).
- ND254 Điều 10.4: hóa đơn máy tính tiền chỉ ghi thông tin người mua khi người mua yêu cầu. Điều này hợp với v1 phát hành cho khách lẻ.
- ND254 Điều 14: khi có sự cố thì lưu thời điểm sự cố. `first_failed_at` giữ nguyên ý nghĩa đó.
- Spec 16 điểm 41: trước khi bật provider ở prod phải có (a) xác minh quyền sở hữu MST và (b) luồng giải phóng MST. ADR này đề xuất cách làm ở 5.5.
- Vận hành: chữ ký số, chọn nhà cung cấp hạ tầng (Mắt Bão), nộp đăng ký với cơ quan thuế, thanh toán gói đều làm trên my.sepay.vn. PosTax không làm thay được các việc này.

### 2.3. Mô hình tài khoản: các phương án

| | A1. Tài khoản trung tâm của PosTax | A2. Mỗi hộ tự có tài khoản SePay (khuyến nghị) | A3. Tài khoản đối tác của PosTax, mỗi hộ là một tài khoản con |
|---|---|---|---|
| Người bán trên hóa đơn | MST của PosTax. **Sai pháp lý**: hóa đơn phải mang MST và chữ ký số của hộ | MST và chữ ký số của hộ | MST của hộ, nếu SePay hỗ trợ |
| Khả thi với API hiện có | Không. API không có trường MST người bán; địa điểm (`business-locations`) không có MST | Có | Chưa biết; tài liệu không nhắc `[XÁC MINH]` |
| Bảo mật | Một khóa quyền lực rất lớn; PosTax giữ chữ ký số của mọi hộ | Mỗi cửa hàng một khóa. Lộ một khóa chỉ ảnh hưởng một hộ. PosTax phải mã hóa và lưu N khóa | Một khóa đối tác, có thể có phạm vi theo hộ |
| Đa cửa hàng | Lẫn dữ liệu giữa các hộ | Cách ly tự nhiên: một tài khoản ứng với một cửa hàng | Phụ thuộc thiết kế của SePay |
| Hạn ngạch, thanh toán | PosTax mua gói rồi phân bổ, phải thu lại tiền của hộ (M12 phức tạp hơn) | Hộ trả tiền trực tiếp cho SePay. PosTax chỉ đọc `GET /v1/usage` để cảnh báo | Có thể gộp vào gói PosTax |
| Trải nghiệm thiết lập | Đơn giản nhất | Khó nhất: hộ phải tự đăng ký SePay, mua chữ ký số, chờ cơ quan thuế duyệt, rồi chép khóa vào app | Trung bình |
| Rủi ro khi đổi nhà cung cấp | Cao | Thấp: khóa của hộ, dữ liệu của hộ nằm ở SePay | Cao |

**Khuyến nghị A2.** Đây là phương án duy nhất vừa đúng pháp lý vừa làm được với API đã công bố. Nếu SePay xác nhận có mô hình đối tác (Q-S02) thì viết ADR mới. Protocol ở mục 3 đã truyền `ProviderContext` theo cửa hàng nên chuyển sang A3 không phải sửa worker.

Hệ quả của A2:
- **Bảo mật** (D-0002-03):
  - `client_secret` mã hóa AES-256-GCM, mỗi bản mã có nonce riêng và AAD = `store_id`, để không chép được bản mã sang cửa hàng khác.
  - Khóa chủ đặt trong `EINVOICE_SECRET_KEY` (base64, 32 byte), không có giá trị mặc định ngoài môi trường phát triển. `EINVOICE_SECRET_KEY_ID` đánh dấu phiên bản khóa; `EINVOICE_SECRET_KEYS_OLD` (danh sách `id:key`) chỉ dùng để giải mã khi xoay khóa.
  - Hạ tầng hiện tại là server tự quản (Nginx + docker compose), không có KMS đám mây. Khi có KMS thì chỉ cần thay hàm `wrap`/`unwrap` trong `einvoice/secrets.py`.
  - `client_id` không phải bí mật nhưng chỉ hiển thị dạng che (4 ký tự cuối).
  - Mã không ghi token, `client_secret` hay header `Authorization` ra log. Test kiểm điều này bằng cách bắt log.
- **Đa cửa hàng:**
  - Một cửa hàng có tối đa một tài khoản SePay.
  - Một `provider_account_id` chỉ thuộc một cửa hàng (D-0002-21). Nếu không có ràng buộc này, hai cửa hàng nhập cùng khóa sẽ phát hành cho nhau và kết quả đối chiếu sai.
  - Nếu tài khoản có nhiều địa điểm thì cửa hàng chọn một `seller_store_xid` (không bắt buộc).
- **Hạn ngạch:**
  - Hạn ngạch là của hộ. Hết hạn ngạch thì cửa hàng bị tạm ngưng (`suspended_reason = QUOTA_EXHAUSTED`), hàng đợi của cửa hàng dừng gửi nhưng vẫn giữ nguyên chứng từ.
  - App hiển thị `quota_remaining` và cảnh báo khi còn dưới 50 `[NHÁP]`.
- **Gói PosTax (M12):** độc lập với gói SePay. Worker tiếp tục không kiểm thuê bao PosTax, như ADR-M11-0001 9.3, vì hóa đơn là nghĩa vụ phát sinh từ việc bán trước khi gói hết hạn.

---

## 3. (B) Kiến trúc provider

### 3.1. Phụ thuộc giữa các thành phần

```mermaid
graph TD
    API[api/einvoice_controller] --> SVC[einvoice/service]
    API --> Q[einvoice/queries]
    API --> FILES[einvoice/files]
    SVC --> SETUP[einvoice/setup]
    SETUP --> SEC[einvoice/secrets]
    SETUP --> GW
    FILES --> GW
    W[einvoice/worker] --> SCAN[einvoice/scanner]
    W --> GW[einvoice/gateway: ProviderContext + get provider]
    SCAN --> DOC[einvoice/documents: einvoice.v2]
    SCAN --> SRC[collector/einvoice_source]
    DOC --> SRC
    GW --> P[einvoice/provider: Protocol, result types]
    GW --> SEC
    SEPAY[einvoice/sepay/provider] --> P
    SEPAY --> CLIENT[einvoice/sepay/client: HTTP, token, throttle]
    SEPAY --> MAP[einvoice/sepay/mapping: v2 -> SePay JSON, errors]
    MOCK[einvoice/http_provider: mock, unchanged] --> P
    MOCKAD[einvoice/mock_adapter: v2 -> mock JSON] --> MOCK
    GW --> SEPAY
    GW --> MOCKAD
    REC[einvoice/reconciliation] --> GW
    REC --> SRC
```

Đồ thị không có chu trình. Quy tắc:
- Chỉ `einvoice/sepay/*` biết JSON và đường dẫn của SePay. Chỉ `http_provider.py` (giữ nguyên) và `mock_adapter.py` biết JSON của mock.
- Chỉ `secrets.py` giải mã khóa.
- `collector/einvoice_source.py` vẫn là nơi duy nhất đọc bảng POS. Thêm truy vấn `load_payments` (đọc `invoice_payments`) và `item_code` (SKU) vào `DocLine`.

### 3.2. Protocol mở rộng (`einvoice/provider.py`)

Các kiểu cũ `ProviderOk`, `ProviderRejected`, `ProviderTransient` giữ nguyên, để test cũ và mock vẫn chạy.

```python
class ProviderContext(NamedTuple):           # built by the gateway per store, per call
    store_id: uuid.UUID
    provider_code: Literal["MOCK", "SEPAY"]
    registered_tax_code: str
    provider_account_id: Optional[str]       # SePay provider-accounts id
    template_code: Optional[str]             # "2" (sales invoice) by default
    invoice_series: Optional[str]
    seller_store_xid: Optional[str]

class ProviderAccepted(NamedTuple):          # received, outcome comes later (poll tracking_code)
    reference_code: str
    tracking_code: str
    next_check_at: Optional[datetime] = None

class ProviderPending(NamedTuple):           # status: still Pending at the provider
    next_check_at: Optional[datetime] = None

class ProviderUnknown(NamedTuple):           # provider cannot confirm the outcome: NEVER resend automatically
    message: str

class ProviderAccountBlocked(NamedTuple):    # account-level: billing, quota, registration, bad credentials
    reason: Literal["BILLING_UNPAID", "QUOTA_EXHAUSTED", "REGISTRATION_INCOMPLETE",
                    "NOT_TAX_APPROVED", "ACCOUNT_NOT_FOUND", "INVALID_CREDENTIALS"]
    message: str

SubmitResult = ProviderOk | ProviderAccepted | ProviderRejected | ProviderTransient | ProviderUnknown | ProviderAccountBlocked
CheckResult  = ProviderOk | ProviderPending | ProviderRejected | ProviderTransient | ProviderUnknown | ProviderAccountBlocked
LookupResult = ProviderOk | ProviderPending | ProviderRejected | ProviderTransient | None   # None = 404, safe to (re)send

class Capabilities(NamedTuple):
    async_issue: bool; error_notice: bool; replace: bool; sync_registration: bool; files: bool

class EinvoiceProvider(Protocol):
    capabilities: Capabilities
    async def aclose(self) -> None: ...
    async def issue(self, ctx, doc: dict, reference_code: str) -> SubmitResult: ...
    async def adjust(self, ctx, original_ref: str, doc: dict, reference_code: str) -> SubmitResult: ...
    async def replace(self, ctx, original_ref: str, doc: dict, reference_code: str) -> SubmitResult: ...
    async def notify_error(self, ctx, original_ref: str, doc: dict, reference_code: str) -> SubmitResult: ...
    async def check(self, ctx, operation: str, tracking_code: str) -> CheckResult: ...
    async def lookup(self, ctx, reference_code: str) -> LookupResult: ...
    async def register(self, ctx, payload: dict) -> RegistrationResult: ...          # MOCK only
    async def account_status(self, ctx) -> "AccountStatus | ProviderTransient": ...  # SEPAY: provider-accounts
    async def list_documents(self, ctx, start, end, limit) -> list[dict]: ...        # reconciliation
    async def download(self, ctx, tracking_code: str, kind: Literal["pdf", "xml"]) -> "FileOut | ProviderTransient | None": ...
    async def usage(self, ctx) -> "int | ProviderTransient": ...
```

- Nếu `capabilities` báo không hỗ trợ một thao tác thì phương thức tương ứng trả `ProviderRejected("EINVOICE_OPERATION_UNSUPPORTED", …)`. Worker và service kiểm `capabilities` trước khi gọi.
- `ProviderOk` vẫn là kết quả cuối có `provider_ref` (với SePay là `reference_code`), `series`, `number`, `issued_at`, còn `tax_authority_code` có thể `None`. Thêm trường `total_amount: Optional[int]` (có giá trị mặc định nên không làm hỏng chỗ gọi cũ).
- `idempotency_key: UUID` đổi thành `reference_code: str`. Mock adapter đặt lại vào header `Idempotency-Key` (`uuid.UUID(reference_code)`), nên mock không phải sửa.

### 3.3. `SepayEinvoiceProvider` (mới, `einvoice/sepay/`)

- `client.py` (`SepayClient`):
  - Dùng một `httpx.AsyncClient` cho mỗi tiến trình, `base_url` lấy từ `EINVOICE_SEPAY_BASE_URL`. Timeout kết nối 3 s, ghi 5 s, đọc 15 s `[NHÁP]`.
  - `TokenManager`: cache theo `store_id` gồm `(access_token, expires_at)`. Còn dưới 1 h thì lấy token mới. Mỗi cửa hàng có một `asyncio.Lock` (kiểm hai lần quanh khóa).
  - Request trả 401 thì xóa cache, lấy token mới **một lần** rồi gửi lại đúng request đó. Nếu lấy token bị 401 thì trả `ProviderAccountBlocked("INVALID_CREDENTIALS")`.
  - Token chỉ nằm trong bộ nhớ, không ghi DB, không ghi log. Nếu SePay xác nhận "lấy token mới làm token cũ mất hiệu lực" (Q-S10) thì đổi sang lưu token đã mã hóa trong DB kèm `pg_advisory_xact_lock(hashtext('sepay-token:'||store_id))`, để nhiều tiến trình không thay token của nhau.
  - `Throttle`: một `asyncio.Semaphore(1)` cho mỗi `provider_account_id`, cộng token bucket 5 rps cho mỗi tiến trình (D-0002-22). Gặp 429 thì đọc `Retry-After` (mặc định 30 s) và trả `ProviderTransient`.
  - Kiểm môi trường: base URL chứa `sandbox` mà `ENVIRONMENT=production`, hoặc ngược lại, thì ứng dụng không khởi động (tránh gửi dữ liệu thật vào sandbox và dữ liệu thử vào prod).
- `mapping.py`: chuyển `einvoice.v2` sang body SePay (4.4) và ánh xạ phản hồi (bảng 3.4).
- `provider.py`: cài đặt Protocol với `capabilities = (async_issue=True, error_notice=False, replace=True, sync_registration=False, files=True)`.
- `check()`: dùng `tracking_url` mà SePay trả về **chỉ khi** host trùng `EINVOICE_SEPAY_BASE_URL` (chống SSRF). Nếu không trùng thì tự ghép `/v1/invoices/{create|adjust|replace}/check/{tracking_code}` theo thao tác. Lý do: tài liệu SePay tự mâu thuẫn về đường dẫn kiểm tra của adjust và replace. **Đã xác minh sandbox 2026-11-23:** `check` của adjust dùng `/v1/invoices/create/check/{tracking}` (cùng đường dẫn với create), không phải `/v1/invoices/adjust/check/...`; mã đi theo `tracking_url`/`tracking_path` mà SePay trả (lưu ở `einvoice_outbox.tracking_path`) và chỉ ghép tay khi thiếu.
- Mọi số tiền SePay trả dạng chuỗi được đọc bằng `int(Decimal(s))`. Chuỗi không đọc được thì trả `ProviderTransient(_UNREADABLE)`, như mock.

### 3.4. Ánh xạ kết quả SePay

| Tình huống | Kết quả | Worker làm gì |
|---|---|---|
| `POST create/adjust/replace` 200/202 có `tracking_code` | `ProviderAccepted` | outbox `POLLING`, lưu `tracking_code`, `submitted_at` |
| 400 `VALIDATION_ERROR`, `INVALID_IS_DRAFT_TYPE`, `INVALID_ADJUSTMENT_TYPE`, `REFERENCE_CODE_REQUIRED`, `SELLER_STORE_NOT_FOUND/INACTIVE` | `ProviderRejected(code)` | chứng từ `FAILED`, outbox `DEAD`. Riêng `INVALID_IS_DRAFT_TYPE`, `REFERENCE_CODE_REQUIRED` là lỗi của PosTax: ghi log mức ERROR |
| 400 `ISSUED_DATE_INVALID`/`INVALID_ISSUED_DATE` | Lần đầu `ProviderTransient` (gửi lại với ngày mới); từ lần 2 `ProviderRejected` | — |
| 401 `TOKEN_EXPIRED` | Client tự lấy token mới rồi gửi lại một lần; vẫn 401 thì `ProviderAccountBlocked(INVALID_CREDENTIALS)` | tạm ngưng cửa hàng |
| 409 `EINVOICE_DOCUMENT_EXISTED` | Provider gọi `lookup(reference_code)` ngay và trả kết quả của lookup (`ProviderOk` hoặc `ProviderPending`); lookup lỗi thì `ProviderTransient` | không bao giờ `FAILED` |
| 422 `INVALID_ORIGIN_INVOICE` | `ProviderRejected` | chứng từ điều chỉnh/thay thế `FAILED` |
| 422 `REGISTRATION_NOT_TAX_APPROVED`, `INVOICE_DATE_BEFORE_TAX_APPROVAL` | `ProviderAccountBlocked(NOT_TAX_APPROVED)` | tạm ngưng cửa hàng, đồng bộ lại `account_status` |
| 500 `REGISTRATION_NOT_COMPLETE` / `BILLING_IS_UNPAID` / `QUOTA_HAS_BEEN_USERD_UP` (đúng chính tả của SePay), `EINVOICE_ACCOUNT_NOT_FOUND` | `ProviderAccountBlocked(...)` | tạm ngưng cửa hàng |
| 429; 5xx khác; lỗi mạng; timeout; thân 2xx không đọc được | `ProviderTransient` | outbox `PENDING` + backoff (giữ `backoff.py`). Gửi lại cùng `reference_code` thì an toàn: SePay đã nhận rồi sẽ trả 409, và 409 dẫn tới lookup |
| `check`: `status = Pending` | `ProviderPending(next_check_at = retry.next_retry_at)` | giữ `POLLING` |
| `check`: `status = Success`, `invoice.status ∈ {issued, adjusted, replaced}` | `ProviderOk(ISSUED, reference_code, series, number, None, issued_at, total_amount)` | chứng từ `ISSUED`, outbox `DONE` |
| `check`: `Failed`, message là câu "Hệ thống chưa xác nhận được kết quả phát hành với nhà cung cấp hóa đơn" | `ProviderUnknown` | outbox `UNKNOWN` (3.5) |
| `check`: `Failed`, message nói hết hạn ngạch | `ProviderAccountBlocked(QUOTA_EXHAUSTED)` | tạm ngưng cửa hàng. Outbox về `PENDING` với **dòng outbox mới** (reference mới), sau khi `lookup` cũ trả 404 hoặc không phải `issued` |
| `check`: `Failed` khác | `ProviderRejected("PROVIDER_FAILED", message)` | chứng từ `FAILED` |
| Quá 2 h kể từ `submitted_at` mà vẫn `Pending` | Worker tự đổi sang `UNKNOWN` | 3.5 |

**[XÁC MINH]** Kết quả `Failed` bất đồng bộ không có `error.code`, nên phải so khớp chuỗi `message`. Cách này dễ gãy khi SePay đổi câu chữ (Q-S05). Để an toàn: message lạ mà có chữ "chưa xác nhận" thì coi là `ProviderUnknown`. Nghiêng về "chưa biết" vẫn tốt hơn gửi trùng.

### 3.5. Kết quả chưa xác định và gửi lại

- `UNKNOWN` không thuộc nhóm trạng thái đang chạy, nên worker không tự lấy dòng này ra gửi.
- `POST /retry` trả 409 `EINVOICE_OUTCOME_UNKNOWN`. Chứng từ giữ `PENDING`, `error_code = OUTCOME_UNKNOWN`, `warning = EINVOICE_MISSING`.
- Bước mới `resolve_unknown_once` chạy mỗi 30 phút, trong 72 h: gọi `lookup(reference_code)`.
  - Thấy `issued`: chứng từ `ISSUED`, outbox `DONE`.
  - Trả 404: vẫn **không tự gửi lại**. Ghi `last_error` và chờ người xử lý.
  - Quá 72 h: chỉ còn cách xử lý tay (liên hệ SePay theo hướng dẫn của SePay). Sau đó quản trị nền tảng dùng lệnh nội bộ `einvoice-resolve` (CLI có audit, không mở API cho cửa hàng) để chốt `DONE` (kèm `reference_code` thật) hoặc cho gửi lại. Có cho chủ cửa hàng tự bấm "gửi lại" sau 72 h hay không là câu hỏi O-07.
- **Gửi lại sau `FAILED`** (`retry_einvoice`): trước khi tạo dòng outbox mới, gọi `lookup(reference_code cũ)` **ngoài giao dịch**.
  - Trả 404, hoặc chứng từ chưa `issued`: tạo outbox mới (reference mới), như hiện nay.
  - Đã `issued`: ghi nhận chứng từ đó, không tạo outbox mới.
  - Lookup lỗi: 503 `EINVOICE_PROVIDER_UNAVAILABLE`.
  - Lý do dùng reference mới thay vì dùng lại reference cũ: chứng từ `Failed` có thể vẫn còn bản ghi ở SePay, và gửi lại cùng reference sẽ bị 409. Lookup trước đã loại trường hợp bản cũ thật ra đã phát hành.

### 3.6. Lịch hỏi trạng thái (`POLLING`)

- Lịch tính từ `elapsed = now − submitted_at`, không thêm cột đếm:

  | `elapsed` | Hỏi lại sau |
  |---|---|
  | < 30 s | 3 s |
  | < 2 phút | 10 s |
  | < 10 phút | 30 s |
  | ≥ 10 phút | 2 phút |

  `next_attempt_at = max(lịch trên, retry.next_retry_at của SePay)`. `[NHÁP]`
- Vòng worker hiện chạy 15 s một lần (`EINVOICE_WORKER_SECONDS`). **Đường nhanh chạy theo lô, không nằm trong khóa của job** (đã làm ở S10e, `worker.drain_outbox_once`, `FAST_CHECKS = 2`, `FAST_CHECK_SECONDS = 2.5`): gửi hết lô trước, mỗi dòng được SePay nhận đã ghi kết quả và về `POLLING` (khóa job đã nhả); sau đó cả lô được hỏi lại tối đa 2 vòng, **mỗi vòng chờ 2,5 s một lần cho cả lô** (không chờ từng chứng từ, nên lô lớn không kéo dài). Mỗi câu trả lời đi qua đúng bước ghi kết quả của lần hỏi theo lịch, ngoài giao dịch HTTP. Nhờ vậy phần lớn hóa đơn có kết quả trong dưới 10 s mà không phải giảm chu kỳ worker. (Bản đề xuất đầu tiên hỏi lại trong khóa của job và cộng `SEND_BUDGET_SECONDS` thêm 6 s; đã đổi sang theo lô ở S10e.)
- Lấy dòng `POLLING` dùng cùng cơ chế `FOR UPDATE SKIP LOCKED` và `locked_until`, **không tăng `attempt`** (`attempt` chỉ đếm lần gửi). Dòng vẫn giữ `state = POLLING` trong lúc bị khóa.
- Cửa hàng đang bị tạm ngưng: worker không lấy dòng `PENDING` của cửa hàng đó. Dòng `POLLING` vẫn được hỏi, vì SePay đã nhận chứng từ.
- Tạm ngưng hết khi bước `refresh_accounts_once` (30 phút một lần cho mỗi cửa hàng đang tạm ngưng, hoặc khi người dùng bấm "kiểm tra lại") thấy tài khoản `active`, có ngày duyệt, và `usage > 0`.

### 3.7. Máy trạng thái outbox

```mermaid
stateDiagram-v2
    [*] --> PENDING: scanner / retry
    PENDING --> SENDING: claim (attempt+1)
    SENDING --> DONE: ProviderOk (mock, or 409 + lookup issued)
    SENDING --> POLLING: ProviderAccepted
    SENDING --> DEAD: ProviderRejected
    SENDING --> PENDING: Transient (backoff) / AccountBlocked (no attempt, store suspended)
    POLLING --> POLLING: Pending / Transient
    POLLING --> DONE: Success
    POLLING --> DEAD: Failed (definitive)
    POLLING --> UNKNOWN: Failed unknown / > 2 h
    UNKNOWN --> DONE: lookup finds issued
    DONE --> [*]
    DEAD --> [*]
```

---

## 4. (C) Dữ liệu, migration, payload

### 4.1. Migration `r2b4d6f8a0c2_m11_einvoice_sepay` (sau `q1a3c5e7f9b1`)

Tất cả thay đổi là **thêm vào**. Dữ liệu cũ hợp lệ ngay sau migration, không cần chạy lại.

**`einvoice_provider_configs`**
| Thay đổi | Chi tiết |
|---|---|
| `ck_einvoice_provider_configs_provider` | `provider_code IN ('MOCK','SEPAY')` |
| `registration_status` | Nới thành VARCHAR(20); CHECK `IN ('NONE','PENDING','ACCEPTED','REJECTED')`. `PENDING` là khóa hợp lệ nhưng tài khoản chưa `active` hoặc cơ quan thuế chưa duyệt. `REJECTED` chỉ còn dùng cho mock |
| `registered_at` | Giữ CHECK `(ACCEPTED) = (registered_at IS NOT NULL)`. Với SePay, giá trị = 00:00 giờ Việt Nam của `tax_authority_approved_date`, lưu UTC. Đây là sự kiện pháp lý, nên `is_einvoice_registered` và `obligations` không phải sửa |
| `issuing_since` TIMESTAMPTZ NULL | Thời điểm PosTax xác nhận cửa hàng **sẵn sàng phát hành** lần đầu với provider hiện tại; đặt lại khi đổi provider hoặc đổi tài khoản. CHECK `registration_status <> 'ACCEPTED' OR issuing_since IS NOT NULL`. Dòng `ACCEPTED` cũ được điền `issuing_since = registered_at` |
| `provider_account_id` VARCHAR(64) NULL | id của SePay `provider-accounts`. Unique từng phần `uq_einvoice_provider_configs_account (provider_code, provider_account_id) WHERE provider_account_id IS NOT NULL` |
| `template_code` VARCHAR(4) NULL, `invoice_series` VARCHAR(10) NULL, `seller_store_xid` VARCHAR(64) NULL | Cửa hàng chọn từ `provider-accounts/{id}`. CHECK `provider_code <> 'SEPAY' OR registration_status <> 'ACCEPTED' OR (provider_account_id, template_code, invoice_series đều NOT NULL)` |
| `suspended_reason` VARCHAR(30) NULL, `suspended_at` TIMESTAMPTZ NULL | CHECK `(suspended_reason IS NULL) = (suspended_at IS NULL)`. Mỗi thời điểm chỉ lưu lý do mới nhất. Lịch sử thay đổi ghi vào audit |
| `config_json` | Vẫn **không chứa bí mật** (giữ quy tắc ADR-0001 3.4). Chỉ có một khóa mới, `pending_reason` (`NEEDS_SELECTION` \| `WAITING_TAX_APPROVAL`): gợi ý không bí mật để tính `setup_status` khi `registration_status = PENDING`; xóa khi chuyển `ACCEPTED`, khi xóa khóa và khi giải phóng MST. Không thêm khóa nào khác (đã làm ở S10d, `setup.PENDING_REASON`) |

Không lưu `active` và `quota_remaining` của SePay: các giá trị này thay đổi bên SePay, đọc trực tiếp khi cần, chỉ cache 60 s trong bộ nhớ.

**Bảng mới `einvoice_provider_secrets`** (mỗi cửa hàng tối đa một dòng)
| Cột | Kiểu | Ràng buộc |
|---|---|---|
| `store_id` | UUID | PK, FK `einvoice_provider_configs.store_id` |
| `provider_code` | VARCHAR(10) | NOT NULL, `IN ('SEPAY')` |
| `client_id` | VARCHAR(200) | NOT NULL |
| `client_secret_enc` | BYTEA | NOT NULL (nonce 12 byte, bản mã, tag) |
| `key_id` | VARCHAR(20) | NOT NULL |
| `created_at`, `updated_at` | TIMESTAMPTZ | `TimestampMixin` |
| `updated_by` | UUID | FK `users`, NULL |

Lý do tách bảng: model `EinvoiceProviderConfig` được đọc ở nhiều nơi (scanner, queries, collector), còn bảng bí mật chỉ `secrets.py` được import. Test kiểm quy tắc này bằng `grep` import, như ADR-0001 2.2.

**`invoice_einvoices`**
| Thay đổi | Chi tiết |
|---|---|
| `provider_code` VARCHAR(10) NOT NULL DEFAULT `'MOCK'` | CHECK `IN ('MOCK','SEPAY')`. Dòng cũ nhận `'MOCK'`. Scanner ghi provider hiện tại của cửa hàng |
| `tracking_code` VARCHAR(100) NULL | `tracking_code` của lần gửi thành công, dùng để tải PDF/XML |
| `provider_total_amount` NUMERIC(20,0) NULL | Tổng tiền SePay trả về lúc `Success`. Dùng để đối chiếu `AMOUNT_MISMATCH` mà không phải liệt kê lại danh sách. Đây là dữ liệu từ bên ngoài, không suy ra được từ dữ liệu POS |
| `ck_invoice_einvoices_issued` | Thay bằng: `status <> 'ISSUED' OR (issued_at IS NOT NULL AND provider_ref IS NOT NULL AND (provider_code <> 'MOCK' OR tax_authority_code IS NOT NULL))` |
| Index | Không thêm. `uq_invoice_einvoices_provider_ref` vẫn đúng: tham chiếu của mock dạng `MOCK-…`, `reference_code` là UUID, hai dạng không trùng nhau |

**`einvoice_outbox`**
| Thay đổi | Chi tiết |
|---|---|
| `ck_einvoice_outbox_state` | `IN ('PENDING','SENDING','POLLING','DONE','DEAD','UNKNOWN')` |
| `tracking_code` VARCHAR(100) NULL, `submitted_at` TIMESTAMPTZ NULL | CHECK `state <> 'POLLING' OR (tracking_code IS NOT NULL AND submitted_at IS NOT NULL)` |
| `ix_einvoice_outbox_due`, `uq_einvoice_outbox_live` | Tạo lại với vị từ `state IN ('PENDING','SENDING','POLLING')`. `LIVE_STATES` trong `codes.py` đổi theo. Mỗi chứng từ vẫn chỉ có một thao tác đang chạy |
| Index mới `ix_einvoice_outbox_unknown (updated_at) WHERE state = 'UNKNOWN'` | Phục vụ `resolve_unknown_once` (truy vấn chính: các dòng `UNKNOWN` cũ nhất) |

Kế hoạch migration:
- Chạy thử trên bản sao `postax_db`.
- `downgrade` chỉ chạy được khi không còn dòng `SEPAY`, `POLLING`, `UNKNOWN` và không còn bí mật. Khi còn, downgrade dừng và báo rõ lý do, không xóa dữ liệu thật.
- Model SQLAlchemy và migration phải khớp nhau từng chỉ mục từng phần. Rủi ro `create_all` lệch Alembic vẫn còn ở test: test so lược đồ (giống M9 5.4) kiểm cả vị từ của chỉ mục từng phần.

### 4.2. Payload chuẩn `einvoice.v2` (lưu ở `einvoice_outbox.payload`)

```json
{"schema": "einvoice.v2", "kind": "ORIGINAL", "pos_invoice_id": "uuid", "pos_invoice_code": "HD000123",
 "sold_at": "2026-11-20T03:00:00Z", "seller": {"name": "…", "address": "…", "tax_code": "<registered_tax_code>"},
 "buyer": null,
 "lines": [{"line_no": 1, "line_type": "GOODS", "item_code": "SKU1", "name": "…", "unit": "lon",
            "quantity": "2.000", "unit_price": 12000, "gross_amount": 24000, "discount_amount": 0,
            "amount": 24000, "vat_reduced": false}],
 "invoice_discounts": [{"type": "VOUCHER", "amount": 5000}],
 "total_amount": 19000, "payment_methods": ["CASH", "VIETQR"],
 "vat_reduction_note": null, "late_reason": null}
```

- Bất biến (test bắt buộc): `Σ lines.amount − Σ invoice_discounts.amount = total_amount = invoices.payment_amount`. **Lỗi đang có:** payload mock hiện tại lấy `total_amount = payment_amount` nhưng các dòng cộng lại bằng tổng **trước** chiết khấu cấp hóa đơn (voucher, giảm tay, điểm). Hai số này lệch nhau mỗi khi hóa đơn có chiết khấu cấp hóa đơn. `einvoice.v2` sửa bằng `invoice_discounts`.
- Payload không chứa các trường phụ thuộc thời điểm hoặc tài khoản. Adapter chèn chúng lúc gửi (D-0002-09). Vì vậy một dòng outbox gửi lại qua nửa đêm vẫn đúng ngày, và đổi ký hiệu đầu năm (series `C27…`) không phải dựng lại payload.
- Dòng outbox `einvoice.v1` cũ (của mock) vẫn được mock adapter đọc được; adapter phân biệt bằng trường `schema`. SePay adapter gặp payload v1 thì trả `ProviderRejected("PAYLOAD_SCHEMA_UNSUPPORTED")`. Trường hợp này chỉ xảy ra nếu bỏ qua bước chuyển đổi ở mục 9.

### 4.3. Ánh xạ sang body SePay (`sepay/mapping.py`)

| SePay | Nguồn |
|---|---|
| `template_code`, `invoice_series`, `provider_account_id`, `seller_store_xid` | `ProviderContext` (cấu hình cửa hàng) |
| `issued_date` | Thời điểm gửi theo giờ Việt Nam, định dạng `YYYY-MM-DD HH:mm:ss` |
| `reference_code` | `str(outbox.id)` |
| `currency` | `"VND"` |
| `is_draft` | `false` (kiểu boolean thật) |
| `payment_method` | Xem 4.6 |
| `buyer` | **Đã xác minh sandbox 2026-11-20 (Q-S12):** `buyer` bắt buộc; `{}` bị 400 "Trường buyer bắt buộc". v1 luôn gửi `{"type":"personal","name":"Khách lẻ"}` cho khách lẻ |
| `items[]` | Mỗi dòng `GOODS` thành `line_type = 1`, `line_number`, `item_code` (rỗng thì `SP`+số dòng, vì SePay bắt buộc: 13A mục 8), `item_name`, `unit`, `quantity` (4.4), `unit_price`, `before_discount_and_tax_amount = gross_amount`, `discount_amount`. Mỗi `invoice_discounts` thành một dòng `line_type = 3` (chiết khấu thương mại). Dòng 3 phải dương (13A mục 10). Ghi chú in trên hóa đơn (giảm VAT 20%, lập trễ) là các dòng `line_type = 4` chỉ có `item_name` (tối đa 200 ký tự mỗi dòng), đặt sau cùng (13A mục 9) |
| `tax_rate`, `tax_amount` | Mẫu 2 bỏ qua hai trường này nên không gửi. Nếu SePay bắt buộc thì gửi `-2` `[XÁC MINH]` |
| `notes` | Ghi chú NỘI BỘ, không in trên hóa đơn (13A mục 9): câu lập trễ (4.5) và "Mã giao dịch POS: HD...". Cắt ở 255 ký tự (`adjust`/`replace` giới hạn 255; `create` nhận tới 5000). Với `replace` khi cờ `REPLACE_INFO_LINES` tắt thì ghi chú giảm VAT 20% vào đây |
| `total_amount` | `total_amount` của payload (số nguyên). SePay không đối chiếu số này với các dòng, nên PosTax tự kiểm bất biến ở 4.2 trước khi gửi |

### 4.4. Số lượng 3 chữ số thập phân

POS lưu số lượng NUMERIC(18,3), SePay chỉ nhận 2 chữ số thập phân.
- Số lượng mà chữ số thứ 3 bằng 0 (gần như mọi hàng bán theo cái, lon, hộp) thì gửi nguyên với 2 chữ số.
- Ngược lại (ví dụ 1,235 kg), có ba cách:
  - (a) Gửi `quantity = 1`, `unit_price = gross_amount`, `item_name = "Táo (1,235 kg)"`. Thành tiền đúng từng đồng, số lượng thật vẫn hiện trên hóa đơn. Cách này mặc định là **khuyến nghị** `[NHÁP]`.
  - (b) Làm tròn còn 2 chữ số và giữ thành tiền POS: số lượng nhân đơn giá không còn bằng thành tiền, hóa đơn trông như sai.
  - (c) Đổi đơn vị (kg sang g): đơn giá ra số lẻ đồng, không gửi được.
- Kế toán cần xác nhận (a) chấp nhận được về hình thức hóa đơn.

### 4.5. Ngày lập hóa đơn (SePay chỉ nhận ngày hiện tại)

- Ngày bán (giờ Việt Nam) trùng ngày gửi: không có gì khác.
- Khác ngày (sự cố, hàng đợi tồn qua đêm, tài khoản tạm ngưng): `issued_date` vẫn là ngày gửi, `notes` thêm "Lập cho giao dịch ngày dd/mm/yyyy (HD…)". Hóa đơn mang cờ `late_issued`, tính khi đọc: `vn_date(issued_at) > vn_date(invoices.completed_at)`.
- Kỳ thuế không đổi: collector tính theo `completed_at`. Nếu cơ quan thuế lập tờ khai gợi ý theo ngày hóa đơn thì sẽ lệch với số của PosTax. `GET /reconciliation` liệt kê các hóa đơn lập trễ trong quý với lý do mới `LATE_ISSUED` để hộ biết.
- **[XÁC MINH]** Q-S09: SePay có cho lập hóa đơn lùi ngày trong trường hợp sự cố theo ND254 Điều 14 không. Có câu trả lời thì sửa adapter, lược đồ giữ nguyên.

### 4.6. Phương thức thanh toán

Đọc các `invoice_payments` của hóa đơn có `status = CONFIRMED` (qua `collector/einvoice_source.load_payments`).

| Tập phương thức | `payment_method` |
|---|---|
| Chỉ `CASH` | `TM` |
| Chỉ `VIETQR` và/hoặc `BANK_TRANSFER` | `CK` |
| `CASH` cùng `VIETQR`/`BANK_TRANSFER` | `TM/CK` |
| Có `CARD` hoặc `E_WALLET`, hoặc không có khoản đã xác nhận nào (bán thiếu) | `KHAC` `[XÁC MINH]` (thẻ có thể ghi `CK`) |

Hóa đơn điều chỉnh không gửi `payment_method`, để SePay lấy theo hóa đơn gốc.

### 4.7. Hóa đơn điều chỉnh (trả hàng), thay thế, sai sót

- **Điều chỉnh từ phiếu trả:** gọi `POST /v1/invoices/adjust` với:
  - `original_invoice_reference_code` = `provider_ref` của bản gốc;
  - `adjustment_type = "decrease"`;
  - `items` = các dòng trả;
  - `notes` = "Điều chỉnh giảm do hàng bán bị trả lại, phiếu TH…".

  Dấu của số tiền khi điều chỉnh giảm `[XÁC MINH]` Q-S13. Payload v2 lưu số âm như hiện nay (`amount_total` âm). Adapter đổi dấu nếu SePay yêu cầu số dương kèm `decrease`.
- Một hóa đơn có thể có nhiều lần trả. SePay cho điều chỉnh tiếp một hóa đơn đã điều chỉnh, nên việc mỗi phiếu trả tạo một `ADJUSTMENT` vẫn giữ nguyên. Worker vẫn hoãn `ADJUST` cho tới khi bản gốc `ISSUED`. **Đã xác minh sandbox 2026-11-23:** hai lần `adjust` giảm (`decrease`, số tiền dương) liên tiếp cho cùng một hóa đơn gốc đều được chấp nhận và hóa đơn gốc vẫn ở trạng thái `issued`.
- Bản gốc đã bị thay thế thì không điều chỉnh được (chuỗi: hóa đơn đã thay thế chỉ thay thế tiếp được). v1 không tự tạo `REPLACEMENT`, nên trường hợp này chỉ xảy ra khi hộ tự thay thế trên web SePay. Khi đó SePay trả `INVALID_ORIGIN_INVOICE`, chứng từ `FAILED` với thông báo hướng dẫn xử lý trên web.
- **Thay thế:** mỗi hóa đơn chỉ thay thế được một lần, và phải gửi đủ nội dung mới cùng `buyer`. v1 không mở API thay thế cho app (vẫn như ADR-0001: không có nguồn sinh `REPLACEMENT`). `capabilities.replace = true` để sau này làm.
- **Không có hủy, không có Mẫu 04/SS-HĐĐT qua API:**
  - Thao tác `ERROR_NOTICE` bị chặn với SePay.
  - Sai số tiền hoặc hàng hóa: làm hóa đơn điều chỉnh. Hóa đơn điều chỉnh từ trả hàng là tự động; trường hợp khác làm tay trên web SePay.
  - Sai thông tin không ảnh hưởng tiền: điều chỉnh loại `info` hoặc thông báo trên web.
  - Màn chi tiết hóa đơn hiện hướng dẫn "Xử lý sai sót trên my.sepay.vn".
  - Chứng từ hộ tự lập trên web hiện ở đối chiếu với lý do `PROVIDER_ONLY`.

### 4.8. Thông tin người mua

- v1: không ghi người mua (ND254 Điều 10.4, hóa đơn bán lẻ chỉ ghi khi người mua yêu cầu).
- Nhu cầu thật: khách là doanh nghiệp xin hóa đơn ghi MST. Scanner chạy vài giây sau khi hóa đơn hoàn tất, nên thông tin người mua phải có **trước** lúc hoàn tất.
- Lát S10i (cần chủ dự án duyệt vì động vào M5):
  - Checkout nhận thêm `einvoice_buyer` tùy chọn (`type`, `name`, `legal_name`, `tax_code`, `address`, `email`).
  - Dữ liệu lưu ở bảng M11 `einvoice_buyer_requests (invoice_id PK, store_id, …)`, ghi trong giao dịch bán qua service công khai `tax.einvoice.record_buyer_request`. M5 không import model của M11.
  - Scanner đọc bảng này khi dựng payload.
  - Bảng `customers` hiện không có MST nên không dùng được làm nguồn.
- Yêu cầu người mua đến **sau khi đã phát hành** không xử lý được bằng hóa đơn thay thế: thay thế chỉ được một lần và dành cho sai sót. v1 trả lời là không hỗ trợ.

### 4.9. Giảm VAT 20%

`vat_reduction_noted` và điều kiện giữ nguyên (ADR-0001 9.2). Mẫu 2 không có thuế suất trên từng dòng, và `notes` không in trên hóa đơn (13A mục 9), nên ghi chú đi vào các dòng `line_type = 4` của `create` và `replace`. Cờ `vat_reduction_enabled` vẫn tắt (spec 16 điểm 36). Chương trình giảm hết hiệu lực ngày 31/12/2026, nên phần này có thể không bao giờ chạy trên SePay prod.

---

## 5. (D) Luồng thiết lập (onboarding) và trạng thái đăng ký

### 5.1. Trạng thái thiết lập (`setup_status`, tính khi đọc)

| `setup_status` | Điều kiện trên dòng cấu hình | Ý nghĩa cho người dùng |
|---|---|---|
| `NOT_CONNECTED` | Không có bí mật (SePay) / `registration_status = NONE` (mock) | Chưa kết nối nhà cung cấp |
| `WAITING_TAX_APPROVAL` | `registration_status = PENDING` | Khóa hợp lệ, nhưng tài khoản chưa `active` hoặc chưa có `tax_authority_approved_date` |
| `NEEDS_SELECTION` | `PENDING`, có nhiều tài khoản `active` hoặc nhiều mẫu/ký hiệu, chưa chọn | Cần chọn tài khoản, mẫu, ký hiệu |
| `READY` | `ACCEPTED` và `suspended_reason IS NULL` | Đang phát hành |
| `SUSPENDED` | `ACCEPTED` và `suspended_reason IS NOT NULL` | Ngưng phát hành; `suspended_reason` cho biết lý do (`BILLING_UNPAID`, `QUOTA_EXHAUSTED`, `REGISTRATION_INCOMPLETE`, `NOT_TAX_APPROVED`, `ACCOUNT_NOT_FOUND`, `INVALID_CREDENTIALS`) |
| `REJECTED` | Mock từ chối | Như cũ |

```mermaid
stateDiagram-v2
    [*] --> NOT_CONNECTED
    NOT_CONNECTED --> WAITING_TAX_APPROVAL: PUT credentials (token OK, no active approved account)
    NOT_CONNECTED --> NEEDS_SELECTION: PUT credentials (several accounts / templates)
    NOT_CONNECTED --> READY: PUT credentials (one active approved account, one template+series)
    WAITING_TAX_APPROVAL --> READY: POST registration (refresh) finds approved
    NEEDS_SELECTION --> READY: POST registration with choice
    READY --> SUSPENDED: AccountBlocked from worker
    SUSPENDED --> READY: refresh_accounts_once / POST registration OK
    READY --> NOT_CONNECTED: DELETE credentials
    SUSPENDED --> NOT_CONNECTED: DELETE credentials
```

### 5.2. Các bước

1. Hộ đăng ký và hoàn tất trên my.sepay.vn: hồ sơ, xác minh MST, chữ ký số, chọn Mắt Bão, nộp tờ khai đăng ký với cơ quan thuế, thanh toán gói. App chỉ hiển thị hướng dẫn và liên kết. PosTax không làm thay được.
2. Trên app, ADMIN (có `tax.manage`) nhập `client_id`, `client_secret` (`PUT …/registration/credentials`). Backend xử lý theo thứ tự, phần gọi SePay nằm ngoài giao dịch:
   - gọi `POST /v1/token` (401 → 422 `EINVOICE_CREDENTIALS_INVALID`);
   - gọi `GET /v1/provider-accounts`, sau đó gọi `GET /v1/provider-accounts/{id}` cho từng tài khoản `active`;
   - kiểm `TAX_CODE_TAKEN` và `EINVOICE_PROVIDER_ACCOUNT_TAKEN`;
   - mã hóa khóa rồi ghi (khóa theo thứ tự ở mục 10);
   - suy ra trạng thái theo bảng 5.1.

   Có đúng một tài khoản `active` có ngày duyệt, và đúng một cặp mẫu 2 + ký hiệu của năm hiện tại, thì chọn tự động. Ngày duyệt sau ngày hôm nay (theo giờ Việt Nam) thì vẫn ở `WAITING_TAX_APPROVAL`. **Sandbox không có `tax_authority_approved_date`** (đã xác minh 2026-11-23): provider coi tài khoản `active` không có ngày duyệt trên sandbox là đã duyệt vào hôm nay (commit `9ccf0df`). Hành vi này chỉ dành cho sandbox; production giữ nguyên: thiếu ngày duyệt thì ở `WAITING_TAX_APPROVAL`.
3. Khi chuyển sang `ACCEPTED`:
   - `registered_at` = ngày duyệt;
   - `registered_tax_code` = MST đã chuẩn hóa của cửa hàng (5.5);
   - `issuing_since = now`;
   - xóa `suspended_*`;
   - ghi audit `EINVOICE_REGISTER`.
4. `POST /tax/einvoices/registration` (body tùy chọn `{provider_account_id, template_code, invoice_series, seller_store_xid}`):
   - mock: đăng ký như cũ;
   - SePay: đồng bộ lại `account_status` và áp lựa chọn nếu có.

   Không có bí mật thì trả 422 `EINVOICE_CREDENTIALS_REQUIRED`. App bản cũ vẫn gọi được endpoint này; nó chỉ hiện thông báo lỗi chung.
5. Đầu năm, ký hiệu `C26…` hết hiệu lực. Ngày 1/1, `refresh_accounts_once` kiểm `templates`:
   - có đúng một ký hiệu cùng mẫu của năm mới: tự đổi, ghi audit;
   - nếu không: cửa hàng bị tạm ngưng với lý do `SERIES_EXPIRED` (thêm giá trị này vào CHECK) và cần người chọn.
6. `DELETE …/registration/credentials`:
   - xóa bí mật và token cache;
   - `registration_status` giữ `ACCEPTED`, vì hộ vẫn đã đăng ký với cơ quan thuế và nghĩa vụ không đổi; `suspended_reason = INVALID_CREDENTIALS`;
   - hàng đợi dừng, không mất chứng từ;
   - không giải phóng MST (giải phóng MST là luồng riêng, O-05).

### 5.3. Liên hệ với nghĩa vụ đăng ký và hạn 30 ngày

- `obligations.evaluate_obligation` không đổi: "đã đăng ký" vẫn là `registration_status = ACCEPTED`, tức cơ quan thuế đã duyệt.
- Trong thời gian `WAITING_TAX_APPROVAL`, nghĩa vụ vẫn ở `REQUIRED_PENDING_REGISTRATION` và cảnh báo `EINVOICE_REGISTRATION_REQUIRED` hoặc `EINVOICE_REGISTRATION_OVERDUE` vẫn hiện. Màn hình thêm dòng "Đã kết nối SePay, đang chờ cơ quan thuế duyệt".
- **[XÁC MINH]** Hạn 30 ngày là hạn **nộp** đăng ký hay hạn **được duyệt**? API không cho biết ngày nộp, nên PosTax tính theo cách thận trọng (ngày duyệt).
- Hộ đang `SUSPENDED` vẫn tính là đã đăng ký: nghĩa vụ không đổi, nhưng chứng từ không phát hành được. `missing` và `warning = EINVOICE_MISSING` báo cho hộ.

### 5.4. Scanner

- Chỉ quét cửa hàng `ACCEPTED`, kể cả khi đang `SUSPENDED`: chứng từ vẫn được tạo và xếp hàng, việc gửi mới bị chặn.
- Mốc dưới: `completed_at` (bán) hoặc `return_time` (trả) ≥ `max(registered_at, issuing_since)`. Lý do không lấy riêng ngày duyệt: các giao dịch giữa ngày cơ quan thuế duyệt và ngày hộ kết nối PosTax sẽ phải phát hành **bù với ngày hôm nay** (lập trễ hàng loạt). PosTax không tự phát hành bù như vậy, mà để các giao dịch đó hiện ở `missing` cho hộ tự xử lý (spec 8 quy tắc 2: chỉ báo cáo, không tự lập bù).
- Scanner ghi `invoice_einvoices.provider_code` = provider hiện tại của cửa hàng.
- `find_returns_to_adjust` thêm điều kiện bản gốc `provider_code` = provider hiện tại (mục 9).

### 5.5. Xác minh quyền sở hữu MST (spec 16 điểm 41a)

- API SePay không trả MST của tài khoản (Q-S03 vẫn mở để hỏi cách chính thức). Nắm được `client_secret` của tài khoản SePay đã xác minh MST là bằng chứng mạnh người nhập là chủ tài khoản; phần còn hở là MST của tài khoản có trùng MST đã đăng ký trong PosTax không.
- **Đã làm (2026-11-23, `einvoice/taxcode_check.py`).** Sandbox cho thấy XML của hóa đơn **nháp** không có (`xml_url` null) nên cách "tạo nháp rồi đọc XML" ở bản đề xuất cũ không dùng được. Thay vào đó:
  - Sau khi hóa đơn **đầu tiên** của cửa hàng SePay chuyển `ISSUED`, worker tải XML (`provider.download`, tối đa 5 MB), đọc thẻ `MST` trong khối `NBan` (không lấy `MSTTCGP`, là MST nhà cung cấp giải pháp), bỏ hậu tố `-xxx` và ký tự không phải số rồi so với `registered_tax_code` đã chuẩn hóa.
  - **Khớp** → `config_json.tax_code_check = {status: VERIFIED}`, không kiểm lại.
  - **Lệch rõ ràng** (cả hai vế đọc được, từ 10 chữ số trở lên, khác nhau) → tạm ngưng cửa hàng với `suspended_reason = TAX_CODE_MISMATCH` (CHECK mới, migration `u5e7a9b1d3f5`), ghi audit `EINVOICE_TAX_CODE_MISMATCH`, **không hủy hóa đơn đã phát hành**. `setup_status = SUSPENDED`, `registration.message` có câu hướng dẫn tiếng Việt. Làm mới tài khoản và các lý do tạm ngưng khác **không** gỡ được lý do này; chỉ quản trị nền tảng gỡ bằng `admin_cli clear-tax-code-mismatch` (có audit), sau đó hóa đơn kế tiếp được kiểm lại.
  - **Không đọc được** (lỗi mạng, thiếu thẻ, XML hỏng) → **không** tạm ngưng (fail-open có giới hạn), ghi cảnh báo, thử lại ở hóa đơn kế tiếp, tối đa 5 lần rồi dừng kèm cảnh báo cuối.
  - Log chỉ có MST che 4 số cuối; không log nội dung XML. Hàm phân tích `parse_seller_tax_code` thuần, dễ thay khi thấy XML thật ở production.
- **Giới hạn đã biết:** hóa đơn đầu tiên đã lên cơ quan thuế trước khi biết MST lệch; đổi lại không cần tạo chứng từ rác. Phiên chính cần kiểm bộ phân tích trên XML sandbox thật (ví dụ MST dạng `0302712571-990`).
- Nếu SePay có endpoint trả MST (Q-S03) thì dùng nó trước khi phát hành hóa đơn đầu tiên và giữ cách trên làm lớp kiểm thứ hai.
- Tiêu chí S10h: chạy thử một hóa đơn thật đầu tiên và xác nhận `tax_code_check.status = VERIFIED` trước khi mở cho khách (8.3).

---

## 6. (E) Hợp đồng API cho Android

Mọi endpoint dưới `/api/v1/tax/einvoices`, phản hồi bọc envelope, `snake_case`. App **không bao giờ** gọi SePay trực tiếp và không biết token hay khóa.

### 6.1. Thay đổi trên endpoint đã có (tương thích ngược)

| Endpoint | Thay đổi | Tương thích |
|---|---|---|
| `GET /registration`, `POST /registration` | `RegistrationOut` thêm `setup_status`, `suspended_reason`, `suspended_at`, `credentials_saved` (bool), `client_id_masked`, `provider_account_id`, `template_code`, `invoice_series`, `seller_store_xid`, `tax_authority_approved_date` (date), `issuing_since`, `setup_url` (liên kết hướng dẫn trên my.sepay.vn, do máy chủ cấu hình). `registration_status` có thêm giá trị `PENDING`. `provider_code` có thêm `SEPAY`. `POST` nhận body tùy chọn | App cũ gặp `PENDING` thì hiện `UNKNOWN` (`RegistrationStatus.fromCode`); trường mới bị bỏ qua |
| `GET ""`, `GET /{id}` | `EinvoiceOut` thêm `provider_code`, `is_simulated` (= `provider_code == 'MOCK'`), `late_issued`, `files_available` (bool: `ISSUED` và provider hỗ trợ tải), `invoice_number_text` (chuỗi, giữ số 0 ở đầu nếu có `[XÁC MINH]`). `outbox_state` có thêm `POLLING`, `UNKNOWN`. `tax_authority_code` có thể `null` khi `ISSUED` (SePay). `error_code` có thêm `OUTCOME_UNKNOWN`, `PROVIDER_FAILED` và các mã của SePay | `outbox_state` và `error_code` đang là `String` ở app nên không vỡ. App phải bỏ giả định "ISSUED thì luôn có `tax_authority_code`" |
| `POST /{id}/retry` | Mã mới 409 `EINVOICE_OUTCOME_UNKNOWN`. Gửi lại sau `FAILED` có thể trả 503 `EINVOICE_PROVIDER_UNAVAILABLE` (không lookup được). Cửa hàng `SUSPENDED` thì vẫn 200 với `action = NONE` (không đổi lịch) | App cũ hiện thông báo chung |
| `GET /reconciliation` | `MismatchItemOut.reason` có thêm `LATE_ISSUED` | Giá trị mới, chuỗi |
| `GET /missing` | `reason` có thêm `OUTCOME_UNKNOWN` | Chuỗi |

### 6.2. Endpoint mới

| Phương thức, đường dẫn | Quyền | Body / phản hồi | Lỗi |
|---|---|---|---|
| `PUT /registration/credentials` | `tax.manage` + cửa hàng ghi được (O-06) | `{client_id, client_secret}` → `RegistrationOut` (kèm `accounts[]` khi `NEEDS_SELECTION`) | 400 `VALIDATION_FAILED`; 422 `EINVOICE_CREDENTIALS_INVALID`, `TAX_CODE_REQUIRED`, `EINVOICE_TAX_CODE_MISMATCH`; 409 `TAX_CODE_TAKEN`, `EINVOICE_PROVIDER_ACCOUNT_TAKEN`; 429 `RATE_LIMITED` (**tối đa 5 lần nhập khóa trong 10 phút cho mỗi cửa hàng; lần thứ 6 trong cửa sổ bị 429**, để backend không thành công cụ dò khóa; `setup.CREDENTIAL_ATTEMPTS = 5`, `CREDENTIAL_WINDOW = 10 phút`); 503 `EINVOICE_PROVIDER_UNAVAILABLE`; 422 `EINVOICE_PROVIDER_NOT_SEPAY` khi máy chủ không chạy SePay |
| `DELETE /registration/credentials` | như trên | → `RegistrationOut` | 404 khi chưa có khóa |
| `GET /registration/provider-accounts` | `tax.manage` | `[{id, provider, active, tax_authority_approved_date, templates:[{template_code, invoice_series, invoice_label}]}]` | 422 `EINVOICE_CREDENTIALS_REQUIRED`; 503 |
| `GET /usage` | `tax.view` hoặc `tax.manage` | `{quota_remaining: int, checked_at}` (cache 60 s) | 422 `EINVOICE_CREDENTIALS_REQUIRED`; 503; 429 |
| `GET /{id}/files/{kind}` với `kind ∈ {pdf, xml}` | `tax.view` hoặc `tax.manage` | Trả nhị phân (`application/pdf`, `application/xml`), `Content-Disposition: attachment`, `Cache-Control: no-store`; tối đa 5 MB | 404 (không có hoặc không thuộc cửa hàng); 409 `EINVOICE_FILE_UNAVAILABLE` (chưa `ISSUED`, hoặc là mock); 503; 429 (30 lần/phút/cửa hàng) |

- Mã lỗi mới, thêm vào ADR-0001 mục 7.5 và `einvoice/codes.py`: `EINVOICE_CREDENTIALS_REQUIRED` (422), `EINVOICE_CREDENTIALS_INVALID` (422), `EINVOICE_PROVIDER_ACCOUNT_TAKEN` (409), `EINVOICE_TAX_CODE_MISMATCH` (422), `EINVOICE_OUTCOME_UNKNOWN` (409), `EINVOICE_FILE_UNAVAILABLE` (409), `EINVOICE_OPERATION_UNSUPPORTED` (422), `EINVOICE_PROVIDER_NOT_SEPAY` (422).
- Audit mới: `EINVOICE_CREDENTIALS_UPDATE` và `EINVOICE_CREDENTIALS_DELETE`. Chỉ ghi `client_id_masked` và `provider_account_id`, không bao giờ ghi khóa. Chuyển trạng thái tạm ngưng hoặc hết tạm ngưng ghi `EINVOICE_SUSPEND` (`user_id` null, nguồn là worker).

### 6.3. Android cần sửa (bàn giao)

1. `RegistrationDto`/`EinvoiceRegistration`: thêm các trường ở 6.1; `RegistrationStatus` thêm `PENDING`; thêm enum `SetupStatus` (`NOT_CONNECTED`, `WAITING_TAX_APPROVAL`, `NEEDS_SELECTION`, `READY`, `SUSPENDED`, `REJECTED`, `UNKNOWN`) và `SuspendedReason`.
2. Màn đăng ký hóa đơn điện tử thiết kế lại theo `setup_status`:
   - hướng dẫn kèm nút mở `setup_url` trong trình duyệt;
   - form nhập `client_id` và `client_secret`: ô mật khẩu, không lưu vào DataStore, không ghi log, xóa khỏi state ngay sau khi gửi;
   - màn chọn tài khoản, mẫu, ký hiệu;
   - nút "Kiểm tra lại" (`POST /registration`);
   - thẻ cảnh báo tạm ngưng theo `suspended_reason` (hết hạn ngạch hoặc chưa thanh toán: "xử lý trên my.sepay.vn");
   - hiện hạn ngạch còn lại (`GET /usage`).

   Nút "Đăng ký" cũ chỉ hiện khi `provider_code == "MOCK"`.
3. `EinvoiceDto`: thêm `provider_code`, `is_simulated` (hiện nhãn "MÔ PHỎNG"), `late_issued` (nhãn "Lập trễ"), `files_available`. `tax_authority_code` đổi sang nullable khi `ISSUED`. Màn chi tiết thêm nút "Xem PDF" và "Tải XML": tải bằng Retrofit `@Streaming`, lưu vào cache riêng của app, mở bằng `FileProvider`, không lưu lâu dài.
4. Hiển thị `outbox_state = POLLING` là "Đang chờ nhà cung cấp xác nhận". `UNKNOWN` hoặc `error_code = OUTCOME_UNKNOWN` là "Chưa xác định kết quả, không gửi lại; liên hệ hỗ trợ", và ẩn nút gửi lại.
5. Xử lý các mã lỗi mới ở 6.2 bằng chuỗi tiếng Việt trong `strings_m11.xml`.
6. Đối chiếu: thêm lý do `LATE_ISSUED`. Danh sách thiếu: thêm lý do `OUTCOME_UNKNOWN`.

---

## 7. (F) Vai trò còn lại của `einvoice-mock`, tách môi trường, cấu hình

### 7.1. Phương án cho mock

| Phương án | Ưu | Nhược |
|---|---|---|
| M1. Xóa ngay | Bớt một container và một bộ mã phải bảo trì | Mất demo không cần mạng; mất bộ kịch bản 8A.7 đầu-cuối đang chạy được; CI phải phụ thuộc sandbox SePay (mạng, khóa, chập chờn) |
| M2. Viết lại mock theo giao thức SePay | Dev và demo chạy "giống thật" | Tốn công; dễ lệch SePay thật mỗi khi SePay đổi (tài liệu đã tự mâu thuẫn); tạo cảm giác an toàn giả |
| **M3. Giữ nguyên, đóng băng, chỉ dùng cho demo offline và kịch bản 8A.7 trong CI (khuyến nghị)** | Không tốn công; đúng việc nó làm tốt (mô phỏng lỗi, `fault-profile`) | Hai giao thức cùng tồn tại; cần nhãn rõ để không bị nhầm là thật |

**Khuyến nghị M3** kèm điều kiện loại bỏ: khi demo chạy được trên sandbox SePay và bộ `FakeSepayTransport` phủ đủ 8A.7, thì đánh dấu mock deprecated và xóa sau một bản phát hành. Mock không nhận tính năng mới. Hợp đồng của SePay được kiểm bằng `FakeSepayTransport` cộng kiểm thử hợp đồng với sandbox, không kiểm bằng mock.

### 7.2. Ma trận môi trường

| Môi trường | `EINVOICE_PROVIDER` | Provider | Khóa |
|---|---|---|---|
| Test backend (pytest, CI) | đặt trong test | `FakeProvider` (đã có, thêm chế độ bất đồng bộ) và `SepayEinvoiceProvider` + `FakeSepayTransport` (`httpx.MockTransport`, phát lại phản hồi đã ghi). Kịch bản 8A.7 với mock chạy trong tiến trình (đã có `einvoice_helpers`) | Không cần khóa thật |
| Kiểm thử hợp đồng | `SEPAY` | SePay **sandbox** thật, marker `sepay_sandbox`, chỉ chạy khi `EINVOICE_SEPAY_CONTRACT_TEST=1` | `EINVOICE_SEPAY_SANDBOX_CLIENT_ID/SECRET` lấy từ secret store của CI hoặc `.env` cục bộ (không commit) |
| Dev (docker compose) | mặc định `MOCK`; dev muốn thử thật thì đặt `SEPAY` | mock container hoặc SePay sandbox | Khóa sandbox nhập qua app cho cửa hàng thử. `EINVOICE_SECRET_KEY` dev đặt trong `.env` |
| Demo / staging (`ENVIRONMENT=staging`) | `MOCK` (offline) hoặc `SEPAY` + sandbox | profile `demo` giữ nguyên | Khóa riêng của môi trường |
| Prod (`ENVIRONMENT=production`) | `SEPAY` hoặc `NONE`; **`MOCK` làm ứng dụng không khởi động** | SePay prod `https://einvoice-api.sepay.vn` | `EINVOICE_SECRET_KEY` bắt buộc, không mặc định; base URL bắt buộc khai rõ |

### 7.3. Biến cấu hình (`core/config.py`)

| Biến | Mặc định | Ghi chú |
|---|---|---|
| `EINVOICE_PROVIDER` | `NONE` | `NONE` \| `MOCK` \| `SEPAY` |
| `EINVOICE_SEPAY_BASE_URL` | `https://einvoice-api-sandbox.sepay.vn` (chỉ ngoài prod) | Prod phải đặt rõ; sandbox ở prod làm ứng dụng không khởi động |
| `EINVOICE_SECRET_KEY`, `EINVOICE_SECRET_KEY_ID`, `EINVOICE_SECRET_KEYS_OLD` | không có | Bắt buộc khi `SEPAY`; ngoài môi trường phát triển không có mặc định (BR-SEC-04) |
| `EINVOICE_SEPAY_MAX_RPS` | 5 | Throttle mỗi tiến trình |
| `EINVOICE_SEPAY_READ_TIMEOUT_SECONDS` | 15 | |
| `EINVOICE_POLL_MAX_HOURS` | 2 | Hết hạn thì chuyển `UNKNOWN` |
| `EINVOICE_SETUP_URL` | `https://my.sepay.vn` | Liên kết hướng dẫn trả cho app |
| `EINVOICE_MOCK_BASE_URL`, `EINVOICE_MOCK_API_KEY` | như cũ | Chỉ dùng khi `MOCK` |

- `docker-compose.yml`: backend nhận thêm `EINVOICE_SEPAY_BASE_URL`, `EINVOICE_SECRET_KEY: ${EINVOICE_SECRET_KEY:-}`. Service mock giữ nguyên.
- `docker-compose.prod.yml`: thêm `EINVOICE_SECRET_KEY: ${EINVOICE_SECRET_KEY:?…}` khi `EINVOICE_PROVIDER=SEPAY` (compose không làm được điều kiện, nên phần kiểm do factory đảm nhận). Bỏ ghi chú cho phép `MOCK` ở prod.
- **Không ghi khóa vào repo:** không ghi `client_id`/`client_secret` sandbox, `EINVOICE_SECRET_KEY` hay token vào `.env.example`, test fixture, log mẫu, tài liệu. Phản hồi đã ghi để phát lại phải được lọc (`Authorization`, `access_token`, MST, tên người mua) trước khi commit. Test kiểm fixture không chứa chuỗi giống token.
- Rủi ro cũ, **đã xử lý ở S10h (2026-11-23):** `SEPAY_API_KEY`/`SEPAY_WEBHOOK_TOKEN` không còn giá trị mặc định; `JWT_SECRET_KEY` chỉ có mặc định ở development/test. Ngoài development/test, thiếu hoặc còn mặc định thì ứng dụng không khởi động (`core/config.py`, lỗi không in giá trị); webhook so token bằng `hmac.compare_digest` và ngoài development luôn bắt buộc token. Test: `tests/core/test_config_secrets.py`. **(Cập nhật 25/11/2026: webhook SePay đã bị M10 gỡ khi gộp với `main`, nên `SEPAY_API_KEY` và `SEPAY_WEBHOOK_TOKEN` không còn tồn tại; chỉ còn kiểm tra `JWT_SECRET_KEY`.)**
- Cấu hình đã cập nhật ở S10h: `docker-compose.yml` và `docker-compose.prod.yml` (thêm `EINVOICE_SEPAY_BASE_URL`, `EINVOICE_SECRET_KEY`, `EINVOICE_SECRET_KEY_ID`, `EINVOICE_SECRET_KEYS_OLD`, `EINVOICE_SETUP_URL`; prod bắt buộc `JWT_SECRET_KEY`, `SEPAY_API_KEY`, `SEPAY_WEBHOOK_TOKEN`; `EINVOICE_SECRET_KEY` không dùng `:?` vì compose không kiểm được điều kiện, factory fail-fast thay), `/.env.example`, `backend/.env.example`.

---

## 8. (G) Kế hoạch chia lát và kiểm thử

### 8.1. Các lát

| Lát | Nội dung | Phụ thuộc | Tiêu chí nghiệm thu (test được) |
|---|---|---|---|
| **S10a** | Migration 4.1 (lược đồ và CHECK, chưa có hành vi SePay); `provider.py` mở rộng (3.2); `gateway.py` dựng `ProviderContext`; `documents.py` dựng `einvoice.v2` và sửa bất biến chiết khấu cấp hóa đơn; `mock_adapter.py`; worker xử lý được `ProviderAccepted`/`POLLING`/`UNKNOWN`/`AccountBlocked` (chạy với `FakeProvider` bất đồng bộ) | — | Toàn bộ test `tests/tax/einvoice` cũ xanh, mock vẫn qua 8A.7. `alembic upgrade`/`downgrade -1` chạy được trên bản sao. Test mới: hóa đơn có voucher thì `Σ lines − Σ discounts = total_amount = payment_amount`. `FakeProvider(async_mode)`: `Accepted` → `POLLING` → `Success` → `ISSUED`; `Unknown` → `UNKNOWN`, retry 409; `AccountBlocked` → `attempt` không tăng, cửa hàng có `suspended_reason`, dòng `PENDING` của cửa hàng không được lấy, dòng `POLLING` vẫn được hỏi |
| **S10b** | `secrets.py` (AES-GCM, `key_id`, xoay khóa); bảng `einvoice_provider_secrets`; kiểm cấu hình ở factory (prod cấm `MOCK`, bắt buộc khóa, kiểm base URL) | S10a | Mã hóa rồi giải mã đúng; AAD sai `store_id` thì giải mã lỗi; giải mã được bằng khóa cũ trong `KEYS_OLD`. `ENVIRONMENT=production` + `MOCK` thì `build_provider` raise; `SEPAY` thiếu khóa thì raise; prod + base URL sandbox thì raise. Chỉ `secrets.py` import model bí mật (test grep) |
| **S10c** | `sepay/client.py` (token, throttle, 401 làm mới một lần), `sepay/mapping.py`, `sepay/provider.py`; `FakeSepayTransport` + fixture JSON lấy từ tài liệu (sau thay bằng phản hồi sandbox đã lọc) | S10a | Từng dòng của bảng 3.4 có test. Hai tác vụ đồng thời gặp token hết hạn thì chỉ lấy token một lần. 401 → lấy token mới → gửi lại một lần, lấy token vẫn 401 thì `AccountBlocked(INVALID_CREDENTIALS)`. `tracking_url` khác host thì không gọi. 429 + `Retry-After`. Log không chứa token hay khóa (caplog). Ánh xạ 4.3, 4.4, 4.6 đúng từng trường |
| **S10d** | Thiết lập: `setup.py`, `PUT/DELETE /registration/credentials`, `GET /registration/provider-accounts`, `POST /registration` cho SePay, `registration_view` mở rộng, `refresh_accounts_once`, scanner dùng mốc `max(registered_at, issuing_since)`, xác minh MST (5.5, sau khi SePay xác nhận) | S10b, S10c | Mỗi chuyển trạng thái ở 5.1 có test. `TAX_CODE_TAKEN`; hai cửa hàng nhập cùng `provider_account_id` thì cửa hàng sau nhận 409. Khóa sai thì 422 và không lưu gì. Tối đa 5 lần nhập khóa trong 10 phút, lần thứ 6 thì 429 (thống nhất với 6.2). Audit không chứa khóa. Bán trước `issuing_since` thì không tạo bản ghi và hiện ở `missing`. App cũ gọi `POST /registration` không có body thì đồng bộ được |
| **S10e** | Worker với SePay: gửi, đường nhanh, `POLLING` theo lịch, 409 → lookup, `resolve_unknown_once`, lookup trước khi gửi lại sau `FAILED`, tạm ngưng và hết tạm ngưng | S10c, S10d | Kịch bản với `FakeSepayTransport`: (1) mất phản hồi sau khi SePay đã nhận → gửi lại → 409 → lookup → `ISSUED`, SePay chỉ có một hóa đơn; (2) `Pending` 3 lần rồi `Success`; (3) `Failed` với câu "chưa xác nhận" → `UNKNOWN`, không gửi lại, `resolve` thấy `issued` → `ISSUED`; (4) quá 2 h → `UNKNOWN`; (5) `QUOTA_HAS_BEEN_USERD_UP` → tạm ngưng, mọi chứng từ của cửa hàng giữ `PENDING`, cửa hàng khác vẫn gửi; (6) retry sau `FAILED` khi lookup báo `issued` → ghi nhận, không tạo outbox; (7) nửa đêm: payload dựng 23:59, gửi 00:01 thì `issued_date` là ngày mới và `notes` có ngày bán. Bán hàng vẫn 201 khi SePay sập (giữ 8A.7.1) |
| **S10f** | Điều chỉnh qua SePay (trả hàng); chặn `ERROR_NOTICE`; `find_returns_to_adjust` lọc theo `provider_code` | S10e | Trả hàng → `ADJUST` với `original_invoice_reference_code` đúng, `adjustment_type = decrease`, dấu đúng theo câu trả lời Q-S13. Hai lần trả của một hóa đơn đều phát hành. Bản gốc là mock thì không tạo điều chỉnh SePay. `INVALID_ORIGIN_INVOICE` → `FAILED` có thông báo hướng dẫn |
| **S10g** | Đối chiếu (D-0002-17, lý do `LATE_ISSUED`); tải tệp qua proxy (`files.py`); `GET /usage` | S10e | `AMOUNT_MISMATCH` lấy từ `provider_total_amount`. Chứng từ `source=manual` trong quý thì ra `PROVIDER_ONLY`. Tệp > 5 MB thì 503 và không đọc hết vào bộ nhớ. Hóa đơn cửa hàng khác thì 404. Chứng từ mock thì 409 `EINVOICE_FILE_UNAVAILABLE`. `Cache-Control: no-store` |
| **S10h** | Kiểm thử hợp đồng sandbox; runbook (xoay khóa, xử lý `UNKNOWN`, tạm ngưng); thay đổi docker compose và env; script chuyển đổi và kiểm tra trước khi lên prod (mục 9); checklist phát hành | S10d–S10g | Bộ `sepay_sandbox` xanh ít nhất một lần trên sandbox (lấy token, provider-accounts, tạo → kiểm tra → `Success`, gửi trùng `reference_code` → 409, điều chỉnh giảm, tải PDF/XML, usage). Checklist ở 8.3 đủ. **Trạng thái 2026-11-23:** phần mã và tài liệu xong (`backend/Docs/M11_SEPAY_RUNBOOK.md`, `backend/Docs/M11_SEPAY_RELEASE_CHECKLIST.md`, `app/scripts/einvoice_precheck.py`, `app/modules/tax/einvoice/admin_cli.py`, compose, env mẫu); bộ sandbox 5/5 xanh ngày 2026-11-23. Các mục chờ người ghi trong checklist; lệnh chốt tay `UNKNOWN` (`einvoice-resolve`) chưa làm |
| S10i (chờ duyệt) | Thông tin người mua (4.8): bảng `einvoice_buyer_requests`, service công khai, sửa checkout M5, Android | S10e, O-03 | Hóa đơn có người mua là công ty thì payload `buyer.type = company`, có MST hợp lệ; checkout không có `einvoice_buyer` thì như cũ |

Thứ tự: S10a, rồi S10b song song với S10c (hai dev, không đụng file của nhau: `secrets.py`/factory so với `sepay/*`), rồi S10d, S10e, rồi S10f song song với S10g, cuối cùng S10h. S10i độc lập sau S10e.

### 8.2. Chiến lược kiểm thử

- **`FakeProvider`** (đã có ở `einvoice_helpers.py`): thêm `async_mode` (gửi trả `ProviderAccepted`; `check` lấy kết quả từ một kịch bản), `account_blocked`, `unknown`. Test worker gọi thẳng `*_once` với `now` truyền vào, như hiện nay. Lịch hỏi trạng thái kiểm bằng cách tăng `now`, không `sleep`.
- **`FakeSepayTransport`** (`tests/tax/einvoice/sepay_fake.py`): `httpx.MockTransport` giữ trạng thái gồm token, các `reference_code` đã có, hàng `Pending`, hạn ngạch. Nó tạo lại đúng mã lỗi và hình dạng JSON của SePay. Dùng cho test `SepayEinvoiceProvider` và test đầu-cuối của worker, không cần mạng.
- **Ghi và phát lại:** lệnh `pytest -m sepay_sandbox --record` ghi phản hồi sandbox vào `tests/tax/einvoice/fixtures/sepay/*.json`. Bộ lọc xóa header `Authorization`, `access_token`, `client_id`, MST, tên, email, số điện thoại trước khi ghi. Test thường chỉ phát lại. Khi tài liệu SePay đổi thì ghi lại và xem diff.
- **Kiểm thử hợp đồng:** marker `sepay_sandbox`, chạy khi `EINVOICE_SEPAY_CONTRACT_TEST=1`. CI chạy theo lịch hằng đêm, không chạy theo từng PR, để PR không đỏ vì sandbox chập chờn. Kết quả đỏ thì tạo issue, không chặn merge.
- **Bất đồng bộ và gửi lại:** mỗi nhánh của máy trạng thái 3.7 có một test. Thêm test "không bao giờ gửi trùng": chạy ngẫu nhiên 200 kịch bản (mất phản hồi, timeout, 409, Pending, Unknown) với seed cố định; bất biến là số chứng từ mỗi `reference_code` ở fake ≤ 1 và mỗi `invoice_einvoices` ứng với tối đa một chứng từ `issued`.
- **Khóa đồng thời:** hai worker (hai session) cùng chạy `drain_outbox_once` trên cùng dữ liệu thì mỗi dòng chỉ gửi một lần (`SKIP LOCKED`), như test hiện có.

### 8.3. Checklist trước khi bật SePay prod

Bản có ô tick, bằng chứng và người phụ trách từng mục: `backend/Docs/M11_SEPAY_RELEASE_CHECKLIST.md` (nguồn sự thật; danh sách dưới đây giữ làm tiêu chí).

1. SePay đã trả lời Q-S01 (loại hóa đơn) và kế toán xác nhận dùng được cho hộ bán lẻ trên 1 tỷ.
2. Đã có cách xác minh MST (5.5, làm 2026-11-23): bộ phân tích XML đã kiểm trên hóa đơn sandbox thật và hóa đơn đầu tiên của hộ thử nghiệm ở prod có `tax_code_check.status = VERIFIED`.
3. `EINVOICE_SECRET_KEY` riêng cho prod, có quy trình xoay khóa và sao lưu khóa tách khỏi sao lưu DB (mất khóa thì mọi cửa hàng phải nhập lại khóa SePay).
4. Đã gỡ giá trị mặc định của `SEPAY_API_KEY`/`SEPAY_WEBHOOK_TOKEN` (BR-SEC-04).
5. Đã chạy script kiểm tra trước khi lên prod (mục 9): không có dòng `MOCK` trong DB prod.
6. Bộ `sepay_sandbox` xanh trong vòng 7 ngày gần nhất.
7. Có runbook xử lý `UNKNOWN` và đầu mối hỗ trợ của SePay.
8. Đã có luồng giải phóng MST (spec 16 điểm 41b, O-05).

---

## 9. (H) Chuyển đổi dữ liệu đang chạy

Nguyên tắc: **hóa đơn mock không bao giờ được gửi sang SePay, và không được coi là hóa đơn thật.**

1. **Đánh dấu:** migration 4.1 gán `provider_code = 'MOCK'` cho mọi `invoice_einvoices` cũ. Tham chiếu mock có sẵn tiền tố `MOCK-`. API trả `is_simulated = true`, app hiện nhãn "MÔ PHỎNG" (spec 8A.1).
2. **Prod:** prod mặc định `EINVOICE_PROVIDER=NONE` và mock chỉ chạy dưới profile `demo`, nên DB prod lẽ ra không có dòng mock. Script kiểm tra (`python -m app.scripts.einvoice_precheck`, chỉ đọc) đếm `invoice_einvoices WHERE provider_code='MOCK'`, `einvoice_provider_configs WHERE provider_code='MOCK'`, và outbox đang chạy. Kết quả khác 0 thì dừng việc bật SePay và báo chủ dự án.
3. **Chuyển một cửa hàng từ mock sang SePay** (dev, staging), do `PUT /registration/credentials` thực hiện khi cấu hình hiện tại là `MOCK`, trong cùng giao dịch ghi cấu hình:
   - outbox đang chạy của cửa hàng có `provider_code = 'MOCK'` chuyển `DEAD`, `last_error = "Đổi nhà cung cấp: hủy hàng đợi mô phỏng"`;
   - chứng từ `PENDING`/`FAILED` của mock chuyển `CANCELLED`, `error_code = PROVIDER_SWITCHED`;
   - chứng từ `ISSUED` của mock giữ nguyên làm lịch sử;
   - `provider_code` của cấu hình đổi sang `SEPAY`, `registration_status` tính lại theo 5.1, `issuing_since` đặt lại;
   - `registered_tax_code` giữ nguyên nếu trùng MST hiện tại; khác thì xóa và kiểm lại `TAX_CODE_TAKEN`;
   - ghi audit `EINVOICE_PROVIDER_SWITCH` có số dòng bị hủy.
4. **Không có dòng mồ côi:**
   - giao dịch bán trước `issuing_since` có bản gốc mock: scanner không tạo bản gốc SePay (unique `ORIGINAL` theo `invoice_id`, và mốc thời gian);
   - phiếu trả sau chuyển đổi của hóa đơn có bản gốc mock: `find_returns_to_adjust` lọc `original.provider_code = provider hiện tại`, nên không tạo điều chỉnh. Ngoài đời, hóa đơn đó chưa từng được phát hành thật, nên không có gì để điều chỉnh;
   - các giao dịch đó hiện ở `missing` nếu thuộc kỳ hộ có nghĩa vụ (`find_missing_sales` chỉ coi `ISSUED` của **provider hiện tại** là đã phát hành; thêm điều kiện `provider_code`).
5. **Collector (`is_vat_reduced_20`) và đối chiếu:** chỉ tính chứng từ `ISSUED` có `provider_code` bằng provider hiện tại của cửa hàng. Ở prod không có mock nên kết quả giữ nguyên. Ở demo, dữ liệu sau chuyển đổi không cộng lẫn hai nguồn. `_local_amounts` của đối chiếu thêm điều kiện này.
6. **Quay lại mock** (chỉ dev/demo): làm theo chiều ngược của bước 3 với `DELETE credentials` cộng `POST /registration`. Chứng từ SePay không bao giờ bị hủy ở phía PosTax, vì chúng đã phát hành thật (hoặc phát hành trên sandbox). Prod không có đường quay lại mock (D-0002-01).
7. **Dữ liệu demo:** không thêm cờ "demo" vào `stores`. Chứng từ mock được nhận biết bằng `invoice_einvoices.provider_code = 'MOCK'`, cửa hàng đang chạy mock bằng `einvoice_provider_configs.provider_code = 'MOCK'`.

---

## 10. Ranh giới giao dịch và khóa

| Use case | Giao dịch | Khóa |
|---|---|---|
| `PUT credentials` | Gọi SePay (token, provider-accounts, kiểm MST) **ngoài** giao dịch. Sau đó một giao dịch: `stores FOR SHARE`, config (`INSERT … ON CONFLICT DO NOTHING` rồi `FOR UPDATE`), upsert bí mật, (chuyển đổi mục 9), audit. Unique `provider_account_id` và `registered_tax_code` là chốt cuối (bắt `IntegrityError`) | Như `register_store` hiện tại |
| `POST registration` (đồng bộ) | Như trên, không ghi bí mật | Như trên |
| `DELETE credentials` | Một giao dịch | config `FOR UPDATE`, xóa bí mật |
| Worker gửi / hỏi trạng thái | Giao dịch 1: lấy việc (`SKIP LOCKED`). HTTP ngoài giao dịch. Giao dịch 2: ghi kết quả (`invoice_einvoices` rồi `einvoice_outbox`) | Như ADR-0001 8 |
| Worker gặp `AccountBlocked` | **Giao dịch thứ 3 riêng**, sau khi giao dịch 2 đã commit: config `FOR UPDATE`, đặt `suspended_*`, audit. Không lấy khóa config khi đang giữ khóa chứng từ, để không đảo thứ tự khóa | config |
| `refresh_accounts_once` | Gọi SePay ngoài giao dịch, rồi một giao dịch cho mỗi cửa hàng | config `FOR UPDATE` |
| `retry_einvoice` sau `FAILED` | Đọc `provider_ref`, rollback, `lookup` ngoài giao dịch. Rồi một giao dịch: `invoice_einvoices FOR UPDATE`, kiểm lại trạng thái vẫn `FAILED`, ghi | Như ADR-0001 8 |
| Tải tệp | Đọc snapshot (`tracking_code`, quyền) rồi kết thúc giao dịch, gọi SePay. Không giữ giao dịch qua HTTP | Không |

Thứ tự khóa chung, bổ sung cho ADR-0001 8: `stores` → `einvoice_provider_configs` → `einvoice_provider_secrets`; `invoice_einvoices` → `einvoice_outbox`. Không luồng nào giữ khóa chứng từ hoặc outbox rồi mới lấy khóa config.

---

## 11. Yêu cầu phi chức năng

| Hạng mục | Mục tiêu |
|---|---|
| Bán hàng M5 | Không đổi: không có lệnh gọi SePay trong giao dịch bán; bán được khi SePay sập (8A.7.1) |
| `COMPLETED` → `ISSUED` | Khi SePay khỏe: p95 ≤ 60 s, p50 ≤ 20 s (chu kỳ 15 s cộng đường nhanh). Khi SePay tự thử lại: tối đa 2 h, sau đó `UNKNOWN` `[XÁC MINH]` thời gian xử lý thật của SePay |
| Chịu gián đoạn | Hàng đợi chịu SePay ngừng ≥ 72 h không mất chứng từ. Sau phục hồi, 1.000 chứng từ tồn của nhiều cửa hàng được gửi xong ≤ 10 phút trong giới hạn 5 rps mỗi tiến trình (1.000 lần gửi + khoảng 1.000 lần hỏi ≈ 400 s). Một cửa hàng 1.000 chứng từ: ≤ 20 phút (1 request đồng thời mỗi tài khoản) `[NHÁP]` theo rate limit thật |
| Token | ≤ 1 lần lấy token / cửa hàng / tiến trình / 23 h trong điều kiện bình thường |
| `PUT credentials` | p95 ≤ 5 s (3–4 lần gọi SePay) |
| Tải PDF/XML | p95 ≤ 3 s với tệp ≤ 1 MB; tối đa 5 MB |
| `GET /reconciliation` | p95 ≤ 5 s khi số chứng từ `source=manual` trong quý ≤ 500 (≤ 5 trang); vượt 50 trang thì `truncated = true` |
| Thiết bị đồng thời | 10 thiết bị bán / cửa hàng (như M9); thiết lập hóa đơn điện tử do một ADMIN làm, khóa config tuần tự hóa |
| Sao lưu | PostgreSQL RPO ≤ 15 phút, RTO ≤ 4 h (như ADR-M9 12). `EINVOICE_SECRET_KEY` sao lưu **tách** khỏi bản sao lưu DB, cùng RPO. Mất khóa thì RTO của tính năng hóa đơn điện tử phụ thuộc việc các hộ nhập lại khóa |
| Ảnh sản phẩm | Không liên quan (giữ 2 MB, WebP ≤ 1600 px của M2) |

---

## 12. Rủi ro

| # | Rủi ro | Xác suất | Tác động | Biện pháp | Người chịu trách nhiệm |
|---|---|---|---|---|---|
| R1 | Hóa đơn có mã loại `T` của SePay (ký hiệu `C..T..`) có đáp ứng nghĩa vụ của hộ bán lẻ trên 1 tỷ theo ND254/TT91 không (nguồn thứ cấp nghiêng về dùng được, 13B); trang kỹ thuật SePay còn dẫn ND123/TT78 | vừa | cao | Q-S01 và Q-S18 cho SePay, câu hỏi 10-18 cho kế toán **trước** S10h; chưa được cả hai xác nhận thì không bật prod (8.3 mục 1). Lược đồ không phụ thuộc loại hóa đơn, chỉ adapter đổi | Chủ dự án, BA |
| R2 | Phát hành trùng hoặc mất dấu khi kết quả chưa xác định | vừa | cao | `reference_code` ổn định; 409 dẫn tới lookup; `UNKNOWN` không bao giờ tự gửi lại; lookup trước khi gửi lại sau `FAILED`; test ngẫu nhiên 200 kịch bản | dev-backend |
| R3 | Lộ `client_secret`, token hoặc `EINVOICE_SECRET_KEY` (log, bản sao lưu, fixture, app) | thấp | cao | AES-GCM + AAD; khóa ngoài DB; test log; bộ lọc fixture; app không lưu khóa; xoay khóa có runbook | dev-backend, vận hành |
| R4 | MST tài khoản SePay khác MST cửa hàng (nhập nhầm, hoặc cố ý dùng tài khoản của hộ khác) | vừa | cao | `provider_account_id` unique; **đã làm**: đọc MST người bán trong XML hóa đơn ĐẦU TIÊN đã phát hành (5.5), lệch thì tạm ngưng `TAX_CODE_MISMATCH` và audit; còn lại: hóa đơn đầu tiên đã phát hành trước khi biết, bộ phân tích chờ kiểm trên XML thật, Q-S03 hỏi cách chính thức | dev-backend, SePay |
| R5 | Hộ thấy khó tự đăng ký SePay, chữ ký số, thanh toán nên bỏ dùng | cao | vừa | `setup_url`, hướng dẫn từng bước; `WAITING_TAX_APPROVAL` có thông báo rõ; hỏi SePay về mô hình đối tác (Q-S02) | Chủ dự án |
| R6 | Hết hạn ngạch hoặc nợ cước nên chứng từ dồn lại và thành hóa đơn lập trễ | vừa | cao | Tạm ngưng theo cửa hàng; cảnh báo hạn ngạch thấp; `late_issued` và đối chiếu `LATE_ISSUED`; `EINVOICE_MISSING` | dev-backend, hộ |
| R7 | Giới hạn tần suất SePay ở production chưa biết (sandbox: 60 yêu cầu tuần tự ~3/giây và 40 đồng thời đều 200, không 429, không header giới hạn) | thấp | vừa | Giữ throttle 5 rps và 1 request đồng thời mỗi tài khoản; tôn trọng `Retry-After` nếu có; Q-S07 hỏi giới hạn production | dev-backend |
| R8 | Tài liệu SePay mâu thuẫn hoặc đổi (đường dẫn check, câu chữ `Failed`, tiền dạng chuỗi) | vừa | vừa | `tracking_url` có kiểm host; thân không đọc được thì `Transient`; kiểm thử hợp đồng hằng đêm; ghi và phát lại | dev-backend |
| R9 | Ngày lập khác ngày bán làm lệch tờ khai gợi ý của cơ quan thuế | vừa | vừa | Ghi chú trên hóa đơn; `LATE_ISSUED`; Q-S09 | BA, kế toán |
| R10 | Dữ liệu mock lẫn với dữ liệu thật | thấp (prod) | cao | `provider_code` trên chứng từ; prod cấm `MOCK`; script kiểm tra; quy trình chuyển đổi mục 9 | dev-backend |
| R11 | Nhiều tiến trình lấy token mới làm token cũ mất hiệu lực, gây 401 liên tục | rất thấp | thấp | Q-S10 đã xác minh trên sandbox 2026-11-23: token mới KHÔNG làm token cũ mất hiệu lực. Bỏ phương án lưu token trong DB và advisory lock; giữ cache token trong từng tiến trình (production chưa kiểm, 401 vẫn lấy token mới một lần rồi gửi lại) | dev-backend |
| R12 | Số lượng 3 chữ số thập phân gộp thành 1 dòng bị coi là sai hình thức | thấp | vừa | Kế toán xác nhận (D-0002-11); phần lớn hàng bán lẻ là số nguyên | Kế toán |
| R13 | Mất `EINVOICE_SECRET_KEY` thì mọi khóa SePay không giải mã được | thấp | vừa | Sao lưu khóa tách khỏi DB; app cho nhập lại khóa; hàng đợi giữ nguyên | Vận hành |
| R14 | Rủi ro cũ của roadmap: giá trị mặc định của `SEPAY_API_KEY`/`SEPAY_WEBHOOK_TOKEN` (bí mật mặc định, cùng nhà cung cấp) | vừa | cao | Mục 8.3 bước 4 | dev-backend |
| R15 | Rủi ro cũ của roadmap: `create_all` (test) lệch Alembic ở vị từ chỉ mục từng phần mới (`POLLING`) | vừa | vừa | Test so lược đồ kiểm vị từ; viết migration cùng lúc với model | dev-backend |
| R16 | Rủi ro cũ của roadmap: webhook đối soát cũ, refresh token còn trường rỗng | — | — | Không liên quan ADR này | — |

**Rủi ro cao nhất cần nêu ở kết luận:** R1 (loại hóa đơn và căn cứ pháp lý), R2 (trùng hoặc mất dấu), R4 (MST), R3 (lộ khóa). R1 và R4 là **điều kiện chặn** việc bật SePay prod.

---

## 13. Câu hỏi gửi SePay

| # | Câu hỏi | Ảnh hưởng |
|---|---|---|
| Q-S01 | Hóa đơn phát hành qua API (ký hiệu dạng `C26T..`) có phải hóa đơn khởi tạo từ máy tính tiền (ký tự `M`) không? Hộ kinh doanh bán lẻ có doanh thu trên 1 tỷ, thuộc diện dùng hóa đơn máy tính tiền theo ND70/2025 (sửa ND123) và ND254, có dùng được không? Có ký hiệu loại `M` qua API không? Mã cơ quan thuế của từng hóa đơn (MCCQT) có trả qua API không, hay chỉ có trong XML? | R1, D-0002-16 |
| Q-S02 | Có mô hình đối tác (một nền tảng quản lý nhiều MST/hộ, tài khoản con, khóa API theo hộ) không? Một tài khoản SePay eInvoice có gắn được nhiều MST không? | D-0002-02 (A3) |
| Q-S03 | Có endpoint trả MST và tên người bán của tài khoản (hoặc của `provider-account`) không? Nếu không, đọc MST người bán trong XML của hóa đơn nháp có ổn định không? | 5.5, R4 |
| Q-S04 | Quy trình thiết lập cho **hộ kinh doanh** (không phải doanh nghiệp): giấy tờ, chữ ký số (loại nào, ai cung cấp), thời gian cơ quan thuế duyệt thường mất bao lâu, có ngày nộp đăng ký qua API không? | 5.2, 5.3 |
| Q-S05 | Kết quả `Failed` bất đồng bộ có mã lỗi ổn định không (thay cho việc so `message`)? Danh sách đầy đủ các câu `message` có thể gặp, nhất là câu "chưa xác nhận được kết quả" và hết hạn ngạch? | 3.4 |
| Q-S06 | Điều chỉnh, thay thế và hóa đơn nháp có tốn hạn ngạch không? Hạn ngạch của sandbox là bao nhiêu? Giá các gói? | Hạn ngạch, R6 |
| Q-S07 | Giới hạn tần suất (theo token, theo tài khoản, theo IP)? Có header `Retry-After` không? | D-0002-22, R7 |
| Q-S08 | Có webhook báo kết quả phát hành không, có kế hoạch làm không? | 3.6 (bỏ được polling) |
| Q-S09 | Có lập được hóa đơn với `issued_date` của ngày trước (hóa đơn lập trễ do sự cố theo ND254 Điều 14) không? Nếu không, SePay hướng dẫn hộ xử lý giao dịch phát sinh trong thời gian sự cố thế nào? | 4.5, R9 |
| Q-S10 | Lấy token mới có làm token cũ mất hiệu lực không? Một `client_id` dùng đồng thời nhiều token được không? | D-0002-04, R11 |
| Q-S11 | Cách nhận khóa sandbox; sandbox và prod có tách khóa không? Có tài khoản sandbox với `tax_authority_approved_date` để thử luồng đầy đủ không? | 7.2, S10h |
| Q-S12 | `buyer` có bắt buộc khi `create` với người mua là khách lẻ không? Dùng giá trị nào cho "người mua không lấy hóa đơn"? | 4.3, 4.8 |
| Q-S13 | Điều chỉnh `decrease`: số tiền và số lượng ghi dương hay âm? Dòng `line_type = 3` (chiết khấu thương mại) ghi dương hay âm, có làm giảm `total_amount` không? Mẫu 2 có bắt buộc `tax_rate` không? | 4.3, 4.7 |
| Q-S14 | Tải tệp: có tải theo `reference_code` được không (hiện yêu cầu `tracking_code`)? `pdf_url`/`xml_url` hết hạn sau bao lâu, có cần xác thực không? | 4.1 (`tracking_code`), 6.2 |
| Q-S15 | Danh sách hóa đơn liên kết bản gốc thế nào (với `document_type` 6..10, có trả `original_invoice_reference_code` không)? Có lọc theo ngày lập không? Số tiền của hóa đơn điều chỉnh giảm trong danh sách mang dấu gì? | D-0002-17 |
| Q-S16 | Độ dài tối đa và ký tự được phép của `reference_code` (PosTax dùng UUID 36 ký tự)? `reference_code` unique theo tài khoản hay toàn hệ thống? | D-0002-06 |
| Q-S17 | Giới hạn độ dài `notes` của `create`; mẫu 2 có in `notes` trên hóa đơn không (để ghi chú giảm VAT 20%)? | 4.3, 4.9 |
| Q-S18 | SePay đã cập nhật theo ND254 (và TT91) chưa, hay vẫn theo ND123/TT78? | R1 |

---

## 13A. Sự thật đã xác minh trên sandbox và trạng thái các câu hỏi (cập nhật 2026-11-23)

Các điều dưới đây đã chạy thật trên sandbox SePay ngày 2026-11-20 và 2026-11-23 và đã vào mã. Sandbox có thể khác prod: mỗi điều ghi rõ nó chỉ đúng với sandbox hay không biết.

| # | Sự thật | Nơi trong mã | Câu hỏi liên quan |
|---|---|---|---|
| 1 | `buyer` bắt buộc khi `create`; `buyer: {}` bị 400 "Trường buyer bắt buộc". `{"type":"personal","name":"Khách lẻ"}` được chấp nhận | `sepay/mapping.RETAIL_BUYER` | Q-S12 xong |
| 2 | Tải tệp: `GET /v1/invoices/{tracking_code hoặc reference_code}/download?type=pdf hoặc xml`, tải được theo cả hai mã; nội dung ở `data.content` (base64) | `sepay/provider` (`PATH_DOWNLOAD`), `files.py` | Q-S14: đường dẫn xong; thời hạn `pdf_url`/`xml_url` chưa biết |
| 3 | `check` của `adjust` dùng `/v1/invoices/create/check/{tracking}` | `sepay/provider`, cột `einvoice_outbox.tracking_path` | Bổ sung cho 3.3 |
| 4 | `adjust` giảm với số tiền dương, hai lần liên tiếp cho cùng hóa đơn gốc, đều được chấp nhận; hóa đơn gốc vẫn `issued` | `mapping.ADJUST_AMOUNTS_POSITIVE` | Q-S13 |
| 5 | Sandbox không trả `tax_authority_approved_date`. Provider coi tài khoản `active` thiếu ngày duyệt trên sandbox là đã duyệt hôm nay | `setup.py`, commit `9ccf0df` | Q-S11: production không đổi (thiếu ngày duyệt thì chờ) |
| 6 | `GET /v1/provider-accounts/{id}` không có ngày duyệt; `GET /v1/usage` có `quota_remaining` là số | `sepay/provider.account_snapshot`, `usage.py` | Q-S06 một phần |
| 7 | Gửi trùng `reference_code` thì 409 `EINVOICE_DOCUMENT_EXISTED` rồi tra cứu | `sepay/provider` | D-0002-06 |
| 8 (a) | `item_code` rỗng hoặc thiếu ở dòng `line_type` 1 bị 400 `VALIDATION_ERROR` "item_code là bắt buộc đối với line_type = 1 hoặc 2"; `SP1` được chấp nhận. Sản phẩm không có SKU nhận mã dự phòng `SP` cộng số dòng 3 chữ số (payload không mang mã sản phẩm; số dòng ổn định trong một hóa đơn nên gửi lại cùng nội dung ra cùng mã) | `mapping.item_code_of`, `FALLBACK_CODE`; `FakeSepay` từ chối `item_code` rỗng | Q-S12 mở rộng |
| 9 (b) | `notes` của `create` KHÔNG xuất hiện trong XML hóa đơn (ghi chú nội bộ). Dòng `line_type` 4 (chỉ `item_name`, không tiền) có trong XML và `create` chấp nhận. Ghi chú in lên hóa đơn (giảm VAT 20%, lập trễ) đi qua dòng `line_type` 4, mỗi dòng tối đa 200 ký tự (giới hạn `item_name` chưa biết), không đổi `total_amount`; `notes` giữ mã giao dịch POS và câu lập trễ. `adjust`/`replace` giới hạn `notes` 255 ký tự, `create` nhận tới 5000 (đang cắt 255). `adjust` có nhận `line_type` 4 không: **chưa xác minh**, nên `adjust` giữ ghi chú trong `notes` (cờ `ADJUST_INFO_LINES = False`); `replace` đang gửi dòng 4 (cờ `REPLACE_INFO_LINES = True`) `[XÁC MINH]` | `mapping.INFO_LINE_LIMIT`, `_info_items`, hai cờ trên | Q-S17 |
| 10 (c) | Dòng `line_type` 3 phải là số dương và làm giảm tổng; mẫu 2 không bắt buộc `tax_rate` | `mapping.DISCOUNT_AMOUNTS_POSITIVE`, `SEND_TAX_RATE = False` | Q-S13 xong |
| 11 (d) | Danh sách `/v1/invoices`: điều chỉnh giảm có `document_type` 7 nhưng `total_amount` mang dấu DƯƠNG; hóa đơn gốc bị điều chỉnh chuyển `document_type` 10 (status vẫn `issued`); không có trường liên kết về hóa đơn gốc ở danh sách hay chi tiết (PosTax tự lưu liên kết); không có bộ lọc ngày theo tài liệu; phản hồi bọc `{data: [...]}` không có phân trang ở cấp trên. `document_type`: 1 nháp, 2 mới, 3 bị xóa, 4 thay thế, 5 bị thay thế, 6 điều chỉnh tăng, 7 điều chỉnh giảm, 8 điều chỉnh thông tin, 9 điều chỉnh tăng/giảm, 10 bị điều chỉnh. Đối soát tính dấu theo loại: 7 âm; 2, 4, 6, 10 dương (10 vẫn tính như hóa đơn gốc); 8 không tiền; 9 giữ dấu SePay trả `[XÁC MINH]`; 1, 3, 5 loại | `mapping.signed_manual_total`, `sepay/provider._manual_document` | Q-S15 |
| 12 (e) | XML tải qua `download?type=xml` có thẻ `MSTTCGP` (MST nhà cung cấp giải pháp, 10 chữ số), khối `NBan` (người bán) và `MST` (ví dụ `0302712571-990`: có hậu tố địa điểm). XML của hóa đơn NHÁP không có (`xml_url` null) nên không đọc MST từ nháp | `taxcode_check.parse_seller_tax_code` | Q-S03 |
| 13 | Q-S07: 60 yêu cầu tuần tự (~3/giây) và 40 yêu cầu đồng thời đều 200, không 429, không header giới hạn. Giữ throttle 5 rps | `sepay/client.RateLimiter` | Q-S07 (production chưa biết) |
| 14 | Q-S09: `issued_date` nhỏ hơn ngày hiện tại bị 400 `ISSUED_DATE_INVALID`; cùng ngày nhưng giờ sớm hơn được. Đúng thiết kế: hóa đơn lập trễ mang ngày mới kèm ghi chú | `mapping.issued_date`, 4.5 | Q-S09 xong |
| 15 | Q-S10: lấy token mới không làm token cũ mất hiệu lực (sandbox). Bỏ phương án lưu token trong DB, giữ cache trong tiến trình | `sepay/client` | Q-S10 xong (sandbox) |
| 16 | Q-S14: `pdf_url`/`xml_url` mở được không cần xác thực, nghĩa là liên kết là bí mật: không log, không trả ra client (PosTax chỉ trả tệp qua máy chủ); thời hạn chưa biết | `files.py` | Q-S14 một phần |
| 17 | Q-S16: UUID (36 ký tự) và tới 300 ký tự được; ký tự đặc biệt bị 400 | `http_provider.valid_ref` | Q-S16 xong |
| 18 | Q-S08: không có webhook. Q-S05: `Failed` không có mã lỗi, tài liệu khuyên không so `message` (vẫn phải so chuỗi `chưa xác nhận`; chuỗi lạ thì `PROVIDER_FAILED`) | `mapping.parse_check` | Q-S08 xong; Q-S05 mở |
| 19 | Q-S06: hóa đơn nháp không tốn hạn ngạch; sandbox không trừ hạn ngạch; điều chỉnh/thay thế có trừ ở production hay không chưa biết. Giá công khai (nguồn `sepay.vn/sepay-einvoice.html`, chưa gồm VAT 8%): gói 300 hóa đơn 600 đ/hóa đơn đến gói 200 nghìn hóa đơn 100 đ/hóa đơn; chữ ký số HSM 1.272.000 đ/năm; SePay cam kết thiết lập trong 24 giờ | `usage.py` | Q-S06 một phần |

### Trạng thái từng câu ở mục 13 (cập nhật 2026-11-23)

| Câu | Trạng thái | Ghi chú |
|---|---|---|
| Q-S01 | **Mở, nghiêng về dùng được** (trước đây "chặn prod") | Nguồn thứ cấp (13B) nghiêng về hóa đơn có mã `C..T..` từ phần mềm dùng được cho hộ trên 1 tỷ; chờ kế toán đối chiếu nguyên văn và SePay xác nhận, kể cả `tax_authority_code` ở production |
| Q-S02 | Mở | Mô hình đối tác; không chặn (A2 đang chạy) |
| Q-S03 | Một phần | Không có endpoint; MST đọc từ XML của hóa đơn ĐẦU TIÊN đã phát hành (5.5); vẫn hỏi cách chính thức |
| Q-S04 | Mở | Thời gian cơ quan thuế duyệt với hộ kinh doanh |
| Q-S05 | Một phần | `Failed` không có mã lỗi, tài liệu khuyên không so `message`; chờ SePay |
| Q-S06 | Một phần | Mục 19 bảng trên; còn hỏi điều chỉnh/thay thế có trừ hạn ngạch, thời hạn gói |
| Q-S07 | Một phần | Sandbox không giới hạn (mục 13); hỏi giới hạn production |
| Q-S08 | **Xong** | Không có webhook; giữ polling |
| Q-S09 | **Xong** | Mục 14 |
| Q-S10 | **Xong (sandbox)** | Mục 15 |
| Q-S11 | Một phần | Có khóa sandbox; sandbox không có ngày duyệt thuế (mục 5) |
| Q-S12 | **Xong** | Mục 1 và 8 |
| Q-S13 | **Xong** | Mục 4 và 10 |
| Q-S14 | Một phần | Mục 2 và 16; thời hạn URL chưa biết |
| Q-S15 | **Xong (sandbox)** | Mục 11: không có liên kết gốc, tự lưu; dấu dương của điều chỉnh giảm |
| Q-S16 | **Xong** | Mục 17 |
| Q-S17 | **Xong, còn `adjust` với dòng 4** | Mục 9 |
| Q-S18 | Mở | Cập nhật theo ND254/TT91; trang kỹ thuật còn ghi ND123/TT78, trang marketing ghi ND70/2025 |

**Danh sách còn phải hỏi SePay (7 câu):** Q-S01 (xác nhận `C..T..` dùng được cho hộ bán lẻ trên 1 tỷ theo ND254 và `tax_authority_code` trả ở production), Q-S18 (cập nhật theo ND254/TT91), Q-S03 (có cách chính thức lấy MST của tài khoản không), Q-S02 (một tài khoản nhiều MST, mô hình đối tác), Q-S04 (thời gian cơ quan thuế duyệt với hộ kinh doanh), Q-S06 (điều chỉnh/thay thế có trừ hạn ngạch, thời hạn gói), Q-S07 (giới hạn tần suất ở production). Bản gửi: `frontend/doc/specs/m11-sepay-questions.md`. Chặn bật prod: Q-S01 (cùng câu trả lời của kế toán) và kiểm bộ phân tích MST trên XML thật.

## 13B. Căn cứ pháp lý mới (nguồn thứ cấp, CẦN kế toán đối chiếu nguyên văn)

Tổng hợp từ Sapo, EY, LuatVietnam và công văn 4831/CT-CS của cơ quan thuế; **chưa đọc nguyên văn**, không dùng làm căn cứ cuối cùng. Câu hỏi tương ứng ở `frontend/doc/specs/m11-accountant-questions.md`, mục "9 câu bổ sung về NĐ 254/2026 và TT 91/2026".

- Từ 01/7/2026 Nghị định 254/2026/NĐ-CP và Thông tư 91/2026/TT-BTC thay NĐ 123/2020 và NĐ 70/2025 (và TT 32/2025).
- Hộ kinh doanh doanh thu trên 1 tỷ bắt buộc dùng hóa đơn điện tử có mã của cơ quan thuế hoặc hóa đơn từ máy tính tiền có kết nối dữ liệu; không bắt buộc riêng một loại máy tính tiền. Bán trực tiếp cho người tiêu dùng mà đã đăng ký hóa đơn điện tử thì không bắt buộc đăng ký loại máy tính tiền (khoản 1 điểm d Điều 6 và Điều 7, theo Sapo/EY/LuatVietnam trích CV 4831/CT-CS).
- Hóa đơn "có mã" lập từ phần mềm, ký hiệu `C..T..`, khác `C..M..` (loại từ máy tính tiền).
- Sự cố: lập trong 3 ngày làm việc sau khi khắc phục (CV 4831). Giao dịch ban đêm lập chậm nhất ngày làm việc kế tiếp (khoản 5 Điều 9, theo Sapo).
- Bán cho người tiêu dùng không lấy hóa đơn vẫn phải lập (ghi "bán cho người tiêu dùng"); không có căn cứ bảng kê cuối ngày cho bán lẻ thông thường.
- Hóa đơn từ máy tính tiền sai thì THAY THẾ, nhưng hàng bán bị trả lại vẫn là điều chỉnh (hai ý này chờ đọc nguyên văn; PosTax hiện dùng điều chỉnh cho trả hàng).

---

## 14. Quyết định chờ chủ dự án

| # | Câu hỏi | Khuyến nghị (mặc định để dev làm tiếp) |
|---|---|---|
| O-01 | Mô hình tài khoản | A2: mỗi hộ tự có tài khoản SePay, nhập khóa vào PosTax |
| O-02 | Số phận `einvoice-mock` | M3: giữ, đóng băng, chỉ demo offline và 8A.7 trong CI; xóa sau một bản phát hành khi demo chạy được trên sandbox |
| O-03 | Có làm thông tin người mua (S10i, sửa M5) trong đợt này không? | Chưa; v1 phát hành cho khách lẻ |
| O-04 | Số lượng 3 chữ số thập phân | Gộp thành `quantity = 1` (D-0002-11), sau khi kế toán đồng ý |
| O-05 | Luồng giải phóng MST (spec 16 điểm 41b) | Chỉ quản trị nền tảng làm, qua CLI có audit; điều kiện: cửa hàng cũ không còn outbox đang chạy và đã xóa khóa. Cần ADR nhỏ riêng |
| O-06 | Khi thuê bao PosTax `EXPIRED`, có cho nhập hoặc sửa khóa SePay không? (Spec 16 điểm 15 chặn mọi thao tác ghi) | **Cho phép** riêng `PUT/DELETE credentials` và `POST registration`: hóa đơn là nghĩa vụ pháp lý từ việc bán trước khi hết hạn, cùng lý do worker không kiểm thuê bao |
| O-07 | Chứng từ `UNKNOWN` quá 72 h: ai được quyết định gửi lại? | Chỉ quản trị nền tảng (CLI), sau khi đã liên hệ SePay. Chủ cửa hàng không tự gửi lại |
| O-08 | Giao dịch giữa ngày cơ quan thuế duyệt và ngày kết nối PosTax có tự phát hành bù (mang ngày hôm nay) không? | Không; chỉ báo ở `missing` (5.4) |
| O-09 | Nhập khóa bí mật trên điện thoại có chấp nhận không, hay cần trang web quản trị? | Chấp nhận trên app (ADMIN, HTTPS, không lưu trên máy); chưa có trang web quản trị |
| O-10 | Chi phí: hộ tự trả SePay, PosTax có gộp vào gói không? | Hộ tự trả (A2); xem lại khi có câu trả lời Q-S02 và Q-S06 |

---

## 15. Hệ quả

- **Lợi ích:** hóa đơn có giá trị pháp lý thật (sau khi R1 được giải quyết); người bán đúng là hộ; dữ liệu và khóa của từng hộ được cách ly; worker chịu được cả cách phát hành đồng bộ (mock) lẫn bất đồng bộ (SePay) qua một máy trạng thái; đổi nhà cung cấp sau này chỉ cần thêm adapter cho `einvoice.v2`.
- **Chi phí:** 1 migration (1 bảng mới, 12 cột mới, 9 CHECK thêm hoặc sửa, 2 chỉ mục tạo lại, 2 chỉ mục mới); thêm thư viện `cryptography`; một khóa chủ phải quản lý và sao lưu; 6 endpoint mới; màn đăng ký trên Android phải làm lại; thêm hai bước nền (`refresh_accounts_once`, `resolve_unknown_once`); phụ thuộc vào câu trả lời của SePay.
- **Module bị ảnh hưởng:** M11 (`tax/einvoice/*`, `collector/einvoice_source.py`, `api/einvoice_*`); `core/config.py`, `server.py` (lifespan dựng gateway); docker compose; Android M11 (6.3). Nếu làm S10i thì có cả M5 (checkout). Không ảnh hưởng M9, M2, M13.
- **Việc tiếp:**
  - Chủ dự án chốt mục 14.
  - Gửi SePay danh sách mục 13.
  - Kế toán trả lời R1, D-0002-10, D-0002-11, D-0002-12.
  - BA cập nhật spec 8, 8A (mock chỉ còn dùng cho demo và test), 16 (điểm mới) và ADR-M11-0001 mục 3.4, 7.5, 9.
  - Dev bắt đầu S10a ngay, vì S10a không phụ thuộc câu trả lời nào.

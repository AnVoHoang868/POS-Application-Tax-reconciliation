# ERD_5 — Thuế (M11), hóa đơn điện tử, kho văn bản pháp luật cho AI (M13)

Quy ước chung xem đầu file ERD_1.

Ba nhóm bảng:

1. **Luật thuế dùng chung** (không có `store_id`): `tax_rule_sets`, `tax_industry_rates`, `tax_rule_parameters`, `tax_reduction_programs`. Luật nằm trong DB, không nằm cứng trong code, để khi văn bản đổi thì sửa dữ liệu.
2. **Dữ liệu thuế của từng cửa hàng**: `tax_profiles`, `tax_declarations`, `tax_declaration_lines`.
3. **Hóa đơn điện tử**: `invoice_einvoices`, `einvoice_outbox`, `einvoice_provider_configs`, `einvoice_provider_secrets`.
4. **Trợ lý AI**: `ai_documents`, `ai_chunks`.

Mức tin cậy nguồn (cột `verification`, một ký tự): `N` đã đọc nguyên văn văn bản gốc; `U` từ bản trích do người dùng cung cấp; `S` từ nguồn thứ cấp; `D` do nhóm thiết kế suy ra; `A` là giả định/quyết định thiết kế, nằm trong cấu hình để đổi được.

Tiền trong nhóm thuế dùng `numeric(20,0)` (số nguyên rất lớn, tính toán bằng Decimal, không dùng số thực).

---

# A. Luật thuế dùng chung

## 1. `tax_rule_sets` — Một phiên bản bộ luật

| Trường | Ý nghĩa |
|---|---|
| `code` | Mã phiên bản, ví dụ `HKD_2026_V1` (duy nhất). |
| `effective_from`, `effective_to` | Khoảng ngày có hiệu lực (`effective_to` rỗng = còn hiệu lực). Hệ thống chọn bộ luật ACTIVE có khoảng này chứa ngày cuối kỳ khai. |
| `status` | `DRAFT` / `ACTIVE` / `RETIRED`. |
| `return_period_mode` | Hàng trả lại trừ vào kỳ nào: `RETURN_DATE` (kỳ phát sinh phiếu trả) hoặc `ORIGINAL_SALE_DATE` (điều chỉnh kỳ bán gốc). Đây là điểm còn cần kế toán xác nhận nên để cấu hình. |
| `note` | Ghi chú. |

## 2. `tax_industry_rates` — Thuế suất theo ngành

Khóa ghép (`rule_set_id`, `industry_code`).

| Trường | Ý nghĩa |
|---|---|
| `rule_set_id` | Thuộc bộ luật nào. |
| `industry_code` | `DISTRIBUTION` (phân phối, bán hàng hóa), `SERVICE_NO_MATERIAL`, `LEASING`, `MANUFACTURING`, `DIGITAL_CONTENT`, `OTHER`. |
| `name` | Tên ngành theo mẫu 01/CNKD. |
| `vat_rate` | Thuế suất VAT theo %; **rỗng = chưa xác minh**. |
| `pit_rate` | Thuế suất TNCN theo % doanh thu. |
| `vat_source_ref`, `pit_source_ref` | Điều khoản văn bản làm căn cứ. |
| `verification` | Mức tin cậy nguồn (N/U/S/D/A). |
| `supported_v1` | Phiên bản đầu có tính cho ngành này không. Hiện chỉ `DISTRIBUTION` (VAT 1%, TNCN 0,5%). Ràng buộc: ngành `supported_v1` phải có `vat_rate`. |

## 3. `tax_rule_parameters` — Ngưỡng và tham số luật

Khóa ghép (`rule_set_id`, `code`). Ví dụ ngưỡng 1 tỷ, 3 tỷ.

| Trường | Ý nghĩa |
|---|---|
| `code` | Tên tham số. |
| `value` | Giá trị. |
| `unit` | Đơn vị: `VND`, `RATE` (tỷ lệ), `DAYS` (ngày). |
| `source_ref` | Căn cứ pháp lý. |
| `verification` | Mức tin cậy nguồn. |

## 4. `tax_reduction_programs` — Chương trình giảm thuế

Khóa ghép (`rule_set_id`, `code`).

| Trường | Ý nghĩa |
|---|---|
| `code` | `PIT_REDUCTION_30` (giảm 30% TNCN) hoặc `VAT_REDUCTION_20` (giảm 20% VAT). |
| `rate` | Tỷ lệ giảm, từ 0 đến 1 (loại trừ hai đầu). |
| `valid_from`, `valid_to` | Khoảng ngày chương trình có hiệu lực. |
| `enabled_default` | Mặc định bật hay tắt cho cửa hàng. |
| `conditions_json` | JSONB điều kiện áp dụng. |
| `source_ref`, `verification` | Căn cứ pháp lý và mức tin cậy. |

---

# B. Dữ liệu thuế của cửa hàng

## 5. `tax_profiles` — Hồ sơ thuế một cửa hàng trong một năm

Duy nhất theo (`store_id`, `tax_year`).

| Trường | Ý nghĩa |
|---|---|
| `tax_year` | Năm tính thuế (từ 2026). |
| `pit_method` | Cách tính TNCN: `REVENUE_PERCENT` (theo % doanh thu, mặc định) hoặc `PROFIT_BASED` (theo lợi nhuận). |
| `method_locked_until_year` | Đã chọn "theo lợi nhuận" thì phải giữ ổn định 2 năm; đây là năm cuối bị khóa. Bắt buộc có khi `PROFIT_BASED`. |
| `method_source` | Vì sao có phương pháp này: `CHOSEN` (chủ chọn) hoặc `FORCED_OVER_3B` (bị ép vì doanh thu vượt 3 tỷ). |
| `prior_year_revenue` | Doanh thu năm trước (để xét chuyển phương pháp). |
| `business_start_date` | Ngày bắt đầu kinh doanh (cửa hàng mới). |
| `location_code` | Mã địa điểm kinh doanh. |
| `provisional_mode` | Cách gợi ý số tạm nộp TNCN theo quý: `INDUSTRY_RATE_ON_REVENUE`, `PROFIT_RATE_ON_REVENUE`, hoặc `NONE`. |
| `vat_reduction_enabled` | Cửa hàng có bật giảm VAT 20% không (mặc định tắt). |
| `pit_reduction_enabled` | Có bật giảm 30% TNCN không (mặc định bật). |
| `updated_by` | Ai sửa gần nhất. |

## 6. `tax_declarations` — Tờ khai (đầu tờ)

Là bản chụp số liệu của một kỳ. Một kỳ chỉ có tối đa **một bản nháp** tại một thời điểm.

| Trường | Ý nghĩa |
|---|---|
| `tax_year` | Năm khai. |
| `period_type` | `QUARTER` (tờ khai quý), `ANNUAL_NOTICE` (thông báo doanh thu năm, hộ ≤ 1 tỷ), `ANNUAL_SETTLEMENT` (quyết toán năm theo lợi nhuận). |
| `period_no` | Quý 1..4 nếu là `QUARTER`, ngược lại bằng 0. |
| `form_code` | Mã mẫu biểu (ví dụ 01/CNKD, 02/CNKD-TNCN-QTT). |
| `amendment_no` | Số lần điều chỉnh (0 = bản gốc). |
| `supersedes_id` | Bản này thay thế tờ khai nào (có khi `amendment_no > 0`). |
| `status` | `DRAFT` / `FINALIZED` (đã chốt, khóa số liệu kỳ) / `SUBMITTED` (đã nộp). |
| `due_date` | Hạn nộp (ngày cuối của tháng đầu quý sau). |
| `finalized_at`, `submitted_at` | Lúc chốt, lúc nộp. |
| `submission_ref` | Mã tham chiếu nộp (người dùng tự ghi). |
| `rule_set_id` | Bộ luật đã dùng để tính (để tái lập số liệu sau này). |
| `engine_version` | Phiên bản bộ máy tính thuế. |
| `inputs_hash` | Băm dữ liệu đầu vào: phát hiện dữ liệu đổi sau khi tính, cần tính lại. |
| `result_json` | JSONB kết quả tính đầy đủ, dùng dựng biểu mẫu/tệp xuất. |
| `revenue_total` | Tổng doanh thu tính thuế. |
| `vat_payable` | VAT phải nộp. |
| `pit_payable` | TNCN phải nộp. |
| `pit_reduction_amount` | Số TNCN được giảm 30%. |
| `deductible_total` | Tổng chi phí được trừ (khi tính theo lợi nhuận). |
| `pit_provisional_suggested` | Số TNCN tạm nộp được gợi ý. |
| `pit_provisional_paid` | Số TNCN tạm nộp thực đã nộp. |
| `pit_overpaid` | Số **nộp thừa** (đã tạm nộp nhiều hơn phải nộp), cơ sở lập mẫu 01/TKN-CNKD. |
| `created_by` | Người tạo. |

## 7. `tax_declaration_lines` — Dòng chi tiết của tờ khai

| Trường | Ý nghĩa |
|---|---|
| `declaration_id` | Tờ khai cha. |
| `line_kind` | `INDUSTRY` (dòng theo ngành) hoặc `EXPENSE_GROUP` (dòng theo nhóm chi phí). |
| `industry_code` | Ngành (chỉ dòng `INDUSTRY`). |
| `is_vat_reduced_20` | Dòng này là phần doanh thu được giảm VAT 20%. |
| `revenue_cum`, `revenue_period` | Doanh thu **lũy kế** đến hết kỳ và doanh thu **riêng kỳ** (= lũy kế kỳ này trừ lũy kế kỳ trước). |
| `vat_cum`, `vat_period` | VAT lũy kế và VAT riêng kỳ. |
| `pit_taxable_revenue` | Doanh thu tính TNCN. |
| `pit_cum`, `pit_period` | TNCN lũy kế và riêng kỳ. |
| `expense_group` | Nhóm chi phí `A..E` (chỉ dòng `EXPENSE_GROUP`). |
| `expense_amount` | Số tiền chi phí của nhóm. |

Lý do lưu "lũy kế" rồi suy ra "riêng kỳ": ngưỡng 1 tỷ và 3 tỷ xét theo doanh thu cả năm, nên quý nào vượt ngưỡng thì cả doanh thu từ đầu năm bị tính thuế.

---

# C. Hóa đơn điện tử

## 8. `invoice_einvoices` — Một hóa đơn điện tử

| Trường | Ý nghĩa |
|---|---|
| `invoice_id` | Hóa đơn bán tương ứng. Mỗi hóa đơn bán có tối đa một bản `ORIGINAL`. |
| `kind` | `ORIGINAL` (bản gốc), `ADJUSTMENT` (điều chỉnh giảm theo phiếu trả), `REPLACEMENT` (thay thế), `INFO_ADJUSTMENT` (điều chỉnh thông tin người mua, số tiền 0). |
| `return_order_id` | Phiếu trả gây ra bản điều chỉnh (bắt buộc đúng khi `kind = ADJUSTMENT`). |
| `original_id` | Hóa đơn điện tử gốc mà bản này điều chỉnh/thay thế. |
| `status` | `PENDING` / `ISSUED` / `FAILED` / `CANCELLED`. |
| `amount_total` | Tổng tiền hóa đơn (bản điều chỉnh mang số âm). |
| `vat_reduction_noted` | Hóa đơn đã ghi chú giảm VAT 20% hay chưa. |
| `series`, `number` | Ký hiệu và số hóa đơn. |
| `tax_authority_code` | Mã của cơ quan thuế (chỉ bản mô phỏng có; SePay không trả). |
| `provider_ref` | Mã tham chiếu của nhà cung cấp (duy nhất). |
| `issued_at` | Lúc phát hành. |
| `error_code`, `error_message` | Lỗi khi phát hành thất bại. |
| `first_failed_at` | Lần lỗi đầu tiên (đo thời gian lỗi kéo dài). |
| `provider_code` | Nhà cung cấp: `MOCK` (mô phỏng) hoặc `SEPAY`. Giữ để dữ liệu mô phỏng không lẫn dữ liệu thật. |
| `tracking_code` | Mã tra cứu/tải tệp hóa đơn bên nhà cung cấp. |
| `provider_total_amount` | Tổng tiền nhà cung cấp báo lại khi xác nhận (đối chiếu với `amount_total`). |

## 9. `einvoice_outbox` — Hàng đợi gửi hóa đơn điện tử

Mẫu "outbox": tiến trình quét nền (`scanner`) tạo `invoice_einvoices` và dòng outbox trong cùng một giao dịch (không nằm trong giao dịch bán hàng), tiến trình gửi (`worker`) gửi sau, nên không mất lệnh khi lỗi mạng. `id` đồng thời là khóa chống gửi trùng (Idempotency-Key) gửi nhà cung cấp.

| Trường | Ý nghĩa |
|---|---|
| `einvoice_id` | Hóa đơn điện tử cần gửi. Tại một thời điểm chỉ có một dòng "đang sống" cho mỗi hóa đơn. |
| `operation` | `ISSUE` (phát hành), `ADJUST` (điều chỉnh), `REPLACE` (thay thế), `ERROR_NOTICE` (thông báo sai sót). |
| `payload` | JSONB nội dung gửi. |
| `state` | `PENDING` (chờ gửi), `SENDING` (đang gửi), `POLLING` (nhà cung cấp đã nhận, đang hỏi kết quả), `DONE`, `DEAD` (dừng hẳn; lỗi tạm thời thì thử lại mãi, không chuyển sang `DEAD`), `UNKNOWN` (không rõ kết quả: tuyệt đối **không gửi lại** tự động để khỏi phát hành trùng). |
| `attempt` | Số lần đã thử. |
| `next_attempt_at` | Lần thử kế tiếp (giãn cách tăng dần). |
| `locked_until` | Khóa tạm cho một tiến trình nền đang xử lý, tránh hai tiến trình lấy cùng một dòng. |
| `last_error` | Lỗi gần nhất. |
| `tracking_code` | Mã theo dõi của nhà cung cấp (có khi `POLLING`). |
| `submitted_at` | Lúc nhà cung cấp nhận hồ sơ. |
| `tracking_path` | Đường dẫn kiểm tra kết quả nhà cung cấp đưa, để sau khi khởi động lại vẫn hỏi tiếp được. |
| `unknown_since` | Từ lúc nào ở trạng thái `UNKNOWN`; hệ thống tra cứu lại trong 72 giờ kể từ đây. |

## 10. `einvoice_provider_configs` — Cấu hình và đăng ký hóa đơn điện tử của cửa hàng

Khóa chính là `store_id` (mỗi cửa hàng một dòng).

| Trường | Ý nghĩa |
|---|---|
| `provider_code` | `MOCK` hoặc `SEPAY`. |
| `config_json` | JSONB cấu hình khác. |
| `registration_status` | `NONE` / `PENDING` (thông tin hợp lệ, cơ quan thuế chưa duyệt) / `ACCEPTED` / `REJECTED`. |
| `registered_at` | Lúc được chấp nhận (có đúng khi `ACCEPTED`). |
| `registration_ref` | Mã hồ sơ đăng ký. |
| `registered_tax_code` | Mã số thuế đã được nhà cung cấp chấp nhận; **mọi hóa đơn dùng mã này**, không dùng `stores.tax_code`. Duy nhất khi đã `ACCEPTED` (cửa hàng này không mượn danh tính cửa hàng khác). |
| `issuing_since` | Từ lúc nào cửa hàng sẵn sàng phát hành với nhà cung cấp/tài khoản hiện tại. Đổi nhà cung cấp hoặc tài khoản thì đặt lại. |
| `provider_account_id` | Tài khoản bên nhà cung cấp (thuộc về một cửa hàng duy nhất). |
| `template_code`, `invoice_series` | Mẫu số và ký hiệu hóa đơn. |
| `seller_store_xid` | Mã cửa hàng bán phía nhà cung cấp. |
| `suspended_reason`, `suspended_at` | Tài khoản bị tạm dừng gửi (chưa trả phí, hết hạn mức, đăng ký chưa xong, sai thông tin, ký hiệu hết hạn, lệch MST...). Hai trường cùng có hoặc cùng rỗng. |

## 11. `einvoice_provider_secrets` — Khóa bí mật của nhà cung cấp

Tách riêng khỏi bảng cấu hình để bí mật không lẫn vào các câu truy vấn thường.

| Trường | Ý nghĩa |
|---|---|
| `store_id` | Cửa hàng (khóa chính, mỗi cửa hàng tối đa một dòng). |
| `provider_code` | Hiện là `SEPAY`. |
| `client_id` | Mã khách của nhà cung cấp. |
| `client_secret_enc` | Bí mật **đã mã hóa AES-256-GCM** (nonce + dữ liệu mã + tag). Không bao giờ lưu hay trả ra bản rõ. |
| `key_id` | Mã khóa mã hóa đã dùng (để xoay khóa). |
| `updated_by` | Người cập nhật. |

---

# D. Kho văn bản pháp luật cho trợ lý AI

Dùng cho nhánh trả lời "tra cứu luật" của M13 (RAG: truy xuất đoạn văn bản liên quan rồi mới cho mô hình trả lời). Văn bản luật là công khai, **dùng chung mọi cửa hàng**, nên không có `store_id`.

## 12. `ai_documents` — Một văn bản pháp luật

| Trường | Ý nghĩa |
|---|---|
| `doc_number` | Số hiệu, ví dụ `68/2026/NĐ-CP` (duy nhất). |
| `title` | Tên văn bản. |
| `effective_from`, `effective_to` | Khoảng hiệu lực; truy xuất chỉ lấy văn bản còn hiệu lực tại ngày hỏi. |
| `source_url` | Nguồn gốc. |

## 13. `ai_chunks` — Một đoạn có thể tìm kiếm

Một đoạn là cả một Điều, hoặc một Khoản nếu Điều quá dài.

| Trường | Ý nghĩa |
|---|---|
| `document_id` | Văn bản cha. |
| `ordinal` | Vị trí trong văn bản (nạp lại thì cập nhật theo số này). |
| `article` | "Điều 5" hoặc "Phụ lục". |
| `clause` | "Khoản 2" (rỗng = cả Điều). |
| `text` | Nội dung đoạn. |
| `amended_by` | Điều khoản sửa đổi đã được áp vào `text` (ví dụ NĐ 141 sửa NĐ 68), để trích dẫn đúng nguồn. |
| `embedding` | Vector số của đoạn (cho tìm theo nghĩa). Kích thước phụ thuộc mô hình nhúng đang cấu hình. |
| `search_tsv` | Chỉ mục từ khóa tự sinh từ `text` (cho tìm theo từ). Cố ý **giữ dấu tiếng Việt** để "thuế" không trùng "thuê". Kết hợp với `embedding` thành tìm kiếm lai (hybrid). |

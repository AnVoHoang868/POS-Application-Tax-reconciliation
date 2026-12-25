# ERD_2 — Khách hàng, voucher, hóa đơn bán, thanh toán, đổi trả

Quy ước chung xem đầu file ERD_1.

Luồng chính: khách chọn hàng → tạo `invoices` + `invoice_details` → trả tiền bằng một hoặc nhiều `invoice_payments` → (nếu cần) trả hàng bằng `return_orders` + `return_order_details`. Nguyên tắc nghiệp vụ: **thanh toán đủ 100%, không bán nợ**; hóa đơn `COMPLETED` không sửa, không hủy, sai sót xử lý bằng phiếu trả.

---

## 1. `customers` — Khách hàng

| Trường | Ý nghĩa |
|---|---|
| `name` | Tên khách. |
| `phone` | Số điện thoại, duy nhất trong cửa hàng (chỉ xét khách chưa xóa). Dùng để tra khách và tra bảo hành. |
| `email`, `address`, `note` | Liên hệ, địa chỉ, ghi chú. |
| `loyalty_points` | **Số dư điểm tích lũy hiện tại** (không âm). Không có bảng lịch sử điểm; mỗi hóa đơn/phiếu trả ghi số điểm cộng/trừ của riêng nó. Không có công nợ khách. |
| `status` | `ACTIVE` / ngừng. |
| `is_deleted` | Xóa mềm. |

## 2. `vouchers` — Mã khuyến mãi

| Trường | Ý nghĩa |
|---|---|
| `code` | Mã nhập khi bán, lưu chữ hoa, duy nhất trong cửa hàng. |
| `name` | Tên chương trình. |
| `discount_type` | `PERCENT` (giảm theo %) hoặc `FIXED_AMOUNT` (giảm số tiền cố định). |
| `discount_value` | Giá trị giảm: 1..100 nếu là %, số VNĐ nếu cố định. |
| `max_discount_amount` | Trần giảm tối đa (dùng cho loại %). |
| `min_order_amount` | Giá trị đơn tối thiểu để được áp. |
| `usage_limit` | Tổng số lượt dùng tối đa (rỗng = không giới hạn). |
| `per_customer_limit` | Số lượt tối đa mỗi khách. |
| `used_count` | Đã dùng bao nhiêu lượt. Chỉ đổi bởi giao dịch bán/trả hàng, không sửa tay. |
| `start_date`, `end_date` | Khoảng hiệu lực. "Hết hạn" được tính lúc đọc, không lưu thành trạng thái. |
| `status` | `ACTIVE` / `INACTIVE` (bật/tắt tay). |

Mỗi hóa đơn dùng tối đa một voucher; máy chủ kiểm tra và tự tính tiền giảm.

## 3. `invoices` — Hóa đơn bán hàng (đầu phiếu)

Số tiền do **máy chủ** tính; app chỉ gửi sản phẩm, số lượng, serial, mã voucher, thanh toán.

| Trường | Ý nghĩa |
|---|---|
| `id` | Do app sinh, chống tạo trùng khi gửi lại. |
| `invoice_code` | Mã hiển thị do máy chủ cấp, tăng dần trong cửa hàng. **Không** dùng làm nội dung chuyển khoản. |
| `device_id` | Máy bán (đánh dấu nguồn hóa đơn). |
| `created_by` | Thu ngân lập hóa đơn. |
| `customer_id` | Khách mua (rỗng = khách lẻ). |
| `voucher_id`, `voucher_code_snapshot` | Voucher đã áp, và **bản chụp mã** lúc bán (sau này voucher sửa/xóa thì hóa đơn vẫn đúng). |
| `created_time` | Lúc tạo. |
| `completed_at` | Lúc hoàn tất thanh toán. **Doanh thu tính thuế theo ngày này.** |
| `pending_expires_at` | Hạn chờ chuyển khoản (mặc định 15 phút); quá hạn thì hủy và hoàn tồn. |
| `cancelled_at`, `cancelled_by`, `cancel_reason` | Thông tin hủy (hóa đơn chờ bị hủy hoặc hết hạn). |
| `total_amount` | Tổng tiền hàng trước giảm. |
| `voucher_discount_amount` | Giảm do voucher. |
| `manual_discount_amount` | Giảm tay (cần quyền `discount.manual`). |
| `loyalty_discount_amount` | Giảm do đổi điểm. |
| `discount_amount` | Tổng giảm = ba khoản trên. |
| `payment_amount` | Số khách phải trả = `total_amount - discount_amount`. |
| `paid_amount` | Số đã thu được xác nhận (không vượt `payment_amount`). |
| `loyalty_points_earned` | Điểm khách được cộng từ hóa đơn. |
| `loyalty_points_redeemed` | Điểm khách đã đổi để giảm giá. |
| `status` | `PENDING_PAYMENT` (chờ chuyển khoản, đang giữ tồn) → `COMPLETED` hoặc `CANCELLED`. |
| `return_status` | `NONE` / `PARTIAL` (đã trả một phần) / `FULL` (đã trả hết). |
| `manual_discount_reason` | Lý do giảm tay (bắt buộc ghi). |
| `note` | Ghi chú. |
| `request_hash` | Băm nội dung request chốt đơn (chống lặp). |
| `buyer_type`, `buyer_name`, `buyer_tax_code`, `buyer_address`, `buyer_email` | Thông tin người mua để xuất **hóa đơn điện tử** khi khách là công ty cần hóa đơn đỏ. Tất cả rỗng = bán lẻ, xuất cho "Khách lẻ". |
| `updated_at` | Lần sửa cuối. |

## 4. `invoice_details` — Dòng hàng của hóa đơn

Mỗi dòng là **bản chụp tại lúc bán** (giá, giá vốn, thuế suất, bảo hành), nên sửa sản phẩm sau này không làm đổi hóa đơn cũ.

| Trường | Ý nghĩa |
|---|---|
| `invoice_id` | Hóa đơn cha. |
| `line_no` | Số thứ tự dòng. |
| `line_type` | `NORMAL` (hàng thường) / `COMBO_PARENT` (dòng cha của combo, chỉ để hiển thị, không tính doanh thu hay kho) / `COMBO_CHILD` (thành phần của combo, **mang doanh thu, thuế, kho**). |
| `parent_detail_id` | Dòng con trỏ về dòng cha combo. |
| `product_id` | Sản phẩm bán. |
| `batch_id` | Lô xuất (hàng có hạn dùng xuất theo FEFO: hết hạn trước xuất trước; một sản phẩm có thể tách nhiều dòng theo lô). |
| `quantity` | Số lượng. |
| `list_price` | Giá niêm yết lúc bán. |
| `selling_price` | Giá bán thực tế (khác niêm yết khi có quyền `price.override`). |
| `price_override_reason` | Lý do sửa giá. |
| `cost_price` | **Giá vốn tại lúc bán** (để tính lợi nhuận, không đổi theo giá nhập sau này). |
| `discount_amount` | Phần giảm giá của hóa đơn **được phân bổ** cho dòng này theo tỷ lệ thành tiền. |
| `amount` | Thành tiền **sau giảm**. Doanh thu tính thuế và tiền hoàn trả đều dựa trên số này. |
| `tax_category_code` | Nhóm tính thuế của sản phẩm lúc bán. |
| `vat_rate_snapshot`, `pit_rate_snapshot` | Thuế suất VAT, TNCN chụp lúc bán (0.0100 = 1%). |
| `vat_reduction_eligible` | Chụp việc sản phẩm có thuộc diện giảm VAT 20% (NĐ 174) hay không. |
| `serial_number` | Số serial/IMEI (hàng có bảo hành bắt buộc nhập; một serial một đơn vị). |
| `warranty_days` | Số ngày bảo hành chụp lúc bán. |
| `warranty_start_date`, `warranty_end_date` | Ngày bắt đầu và hết bảo hành (tính theo giờ Việt Nam). |
| `returned_quantity` | Đã trả lại bao nhiêu (không vượt `quantity`). Chặn trả quá số đã mua. |

## 5. `invoice_payments` — Một khoản thanh toán của hóa đơn

Một hóa đơn có thể trả nhiều khoản (tiền mặt + chuyển khoản...).

| Trường | Ý nghĩa |
|---|---|
| `invoice_id` | Hóa đơn được trả. |
| `account_id` | Tài khoản quỹ nhận tiền (quỹ tiền mặt hoặc tài khoản ngân hàng). |
| `payment_method` | `CASH` / `VIETQR` / `BANK_TRANSFER` / `CARD` / `E_WALLET`. |
| `payment_amount` | Số tiền **tính vào hóa đơn** (với tiền mặt là số sau khi trừ tiền thừa). |
| `tendered_amount` | Số khách đưa (tiền mặt). |
| `change_amount` | Tiền thừa trả lại khách. |
| `transfer_code` | Mã chuyển khoản riêng cho khoản này (chữ hoa + số, không gạch, không khoảng trắng), đi vào nội dung QR; là chìa khóa để khớp sao kê. Duy nhất trong cửa hàng. |
| `status` | `PENDING` / `CONFIRMED` / `CANCELLED` / `EXPIRED` / `REFUNDED` (đã xác nhận nhưng hoàn lại khi hủy hóa đơn chờ). |
| `confirmation_source` | Ai xác nhận: `INSTANT` (tiền mặt/thẻ/ví tại quầy), `MANUAL` (xác nhận tay chuyển khoản), `BANK_MATCH` (khớp dòng sao kê). |
| `confirmed_at`, `confirmed_by` | Lúc nào, ai (với xác nhận tay phải có quyền `payment.confirm_manual`). |
| `expires_at` | Hạn chờ của khoản chờ chuyển khoản. |
| `payment_fee` | Phí thanh toán (ví dụ phí cà thẻ). |
| `note` | Ghi chú. |

## 6. `return_orders` — Phiếu trả hàng (đầu phiếu)

Trả theo hóa đơn gốc: hoàn tiền, nhập lại kho hoặc ghi hủy hỏng.

| Trường | Ý nghĩa |
|---|---|
| `return_code` | Mã hiển thị do máy chủ cấp. |
| `invoice_id` | Hóa đơn gốc. |
| `customer_id` | Khách trả. |
| `created_by` | Người lập phiếu. |
| `account_id` | Tài khoản quỹ chi tiền hoàn. |
| `return_time` | Lúc phiếu **có hiệu lực**. Là căn cứ để trừ doanh thu vào đúng kỳ thuế. |
| `total_refund_amount` | Tổng tiền hoàn. |
| `refund_method` | `CASH` / `BANK_TRANSFER`. |
| `reason` | Lý do trả. |
| `status` | `PENDING_APPROVAL` (vượt ngưỡng hoàn tiền, chưa ghi kho và quỹ) / `COMPLETED` / `REJECTED`. |
| `request_hash` | Chống gửi trùng. |
| `approved_by`, `approved_at` | Người duyệt, lúc duyệt. |
| `rejected_by`, `rejected_at`, `reject_reason` | Người từ chối, lúc từ chối, lý do. |
| `loyalty_points_reversed` | Điểm đã **thu hồi** (điểm khách được tích từ hóa đơn nay bị trừ). |
| `loyalty_points_restored` | Điểm đã **hoàn lại** (điểm khách từng đổi nay được trả). |

## 7. `return_order_details` — Dòng trả

| Trường | Ý nghĩa |
|---|---|
| `return_order_id` | Phiếu trả cha. |
| `line_no` | Số thứ tự dòng. |
| `line_type` | `NORMAL` / `COMBO_PARENT` / `COMBO_CHILD` (combo trả nguyên bộ). |
| `invoice_detail_id` | Dòng hóa đơn gốc đang trả. |
| `product_id`, `batch_id` | Sản phẩm, lô trả. |
| `quantity` | Số lượng trả. |
| `refund_price` | Đơn giá hoàn (làm tròn, để hiển thị). |
| `amount` | Tiền hoàn của dòng, tính theo thành tiền **sau giảm** của dòng gốc. |
| `unit_cost` | Giá vốn của dòng gốc, dùng khi cộng lại tồn. |
| `restock` | `true`: cộng lại tồn bán được; `false`: hàng lỗi, ghi nhận hủy/hỏng, không cộng tồn. |
| `serial_number` | Serial của máy trả. |
| `reason` | Lý do của dòng. |

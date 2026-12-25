# ERD_4 — Nhà cung cấp, nhập kho, công nợ phải trả, thu chi

Quy ước chung xem đầu file ERD_1.

Luồng chính: lập `import_receipts` (phiếu nhập) → tồn tăng, giá vốn cập nhật → phần chưa trả hiện thành `supplier_debts` → các lần trả nợ ghi ở `supplier_debt_payments`. Song song, chi phí khác của cửa hàng ghi bằng `expenses`.

---

## 1. `suppliers` — Nhà cung cấp

| Trường | Ý nghĩa |
|---|---|
| `name`, `phone`, `email`, `address` | Thông tin liên hệ. |
| `current_debt` | **Tiền cửa hàng đang nợ NCC này** (không âm). Là cache = tổng `remain_amount` của các khoản nợ `UNPAID`/`PARTIAL`. |
| `note` | Ghi chú. |
| `status` | `ACTIVE` / `INACTIVE` (ngừng hợp tác). |
| `deleted_at` | Xóa mềm. |

## 2. `import_receipts` — Phiếu nhập kho (đầu phiếu)

Không xóa vật lý; sai sót xử lý bằng **hủy phiếu** hoặc kiểm kê.

| Trường | Ý nghĩa |
|---|---|
| `receipt_code` | Mã phiếu do máy chủ cấp (kiểu `PN000001`). |
| `supplier_id` | Nhà cung cấp. |
| `created_by` | Người lập. |
| `account_id` | Tài khoản quỹ **trả ngay** khi nhập; rỗng nếu chưa trả đồng nào. |
| `import_time` | Ngày chứng từ. |
| `total_amount` | Tổng tiền hàng. |
| `paid_amount` | Số đã trả ngay. |
| `debt_amount` | Số còn nợ = `total_amount - paid_amount` (DB có ràng buộc kiểm tra). |
| `status` | `COMPLETED` / `CANCELLED`. |
| `request_hash` | Chống gửi trùng. |
| `note` | Ghi chú. |
| `cancelled_at`, `cancelled_by`, `cancel_reason` | Thông tin hủy phiếu (hủy thì hoàn tiền đã trả, đảo tồn và giá vốn). |

## 3. `import_receipt_details` — Dòng hàng của phiếu nhập

| Trường | Ý nghĩa |
|---|---|
| `import_receipt_id`, `line_no` | Phiếu cha và số thứ tự dòng. |
| `product_id` | Sản phẩm nhập. |
| `batch_id`, `batch_code`, `expiry_date` | Lô và hạn dùng (bắt buộc với hàng theo dõi hạn dùng). |
| `quantity` | Số lượng nhập (> 0). |
| `unit_price` | Đơn giá nhập. |
| `amount` | Thành tiền dòng = số lượng × đơn giá, làm tròn nửa lên về VNĐ. |
| `prev_average_cost` | **Giá vốn bình quân trước** khi áp dòng này. |
| `prev_purchase_price` | **Giá nhập gần nhất trước** khi áp dòng này. Hai trường "prev" là bản chụp để khi hủy phiếu có thể **đảo lại đúng** giá vốn cũ. |

## 4. `supplier_debts` — Khoản nợ phải trả NCC

Mỗi phiếu nhập có nhiều nhất một khoản nợ.

| Trường | Ý nghĩa |
|---|---|
| `supplier_id` | NCC bị nợ. |
| `import_receipt_id` | Phiếu nhập sinh ra khoản nợ (duy nhất, quan hệ 1–1). |
| `total_amount` | Số nợ ban đầu. |
| `paid_amount` | Đã trả qua các đợt. |
| `remain_amount` | Còn nợ = `total - paid`. |
| `due_date` | Hạn trả. |
| `status` | `UNPAID` / `PARTIAL` (trả một phần) / `PAID` / `CANCELLED` (phiếu nhập bị hủy). |
| `note` | Ghi chú. |

## 5. `supplier_debt_payments` — Lịch sử trả nợ NCC

| Trường | Ý nghĩa |
|---|---|
| `debt_id` | Khoản nợ được trả. |
| `account_id` | Tài khoản quỹ chi tiền. |
| `paid_amount` | Số trả lần này. |
| `payment_method` | `CASH` / `BANK_TRANSFER`. |
| `payment_time` | Lúc trả. |
| `created_by` | Người thao tác. |
| `note` | Ghi chú. |

## 6. `expense_categories` — Danh mục thu chi

Không xóa, chỉ chuyển `INACTIVE`. Tên duy nhất theo (cửa hàng, loại, tên không phân biệt hoa thường).

| Trường | Ý nghĩa |
|---|---|
| `name` | Tên danh mục (ví dụ "Tiền điện", "Tiền thuê mặt bằng"). |
| `type` | `EXPENSE` (khoản chi) / `OTHER_INCOME` (thu khác ngoài bán hàng). Loại của phiếu **suy ra từ danh mục**, nên không lưu ở phiếu. |
| `is_tax_deductible` | Khoản chi loại này có được trừ khi tính thuế theo lợi nhuận không. Phiếu **chụp lại** giá trị lúc lập, sau này đổi danh mục không ảnh hưởng phiếu cũ. |
| `status` | `ACTIVE` / `INACTIVE`. |

Code còn có cột `tax_category_code` (chỉ cho danh mục `OTHER_INCOME`: khoản thu khác này khai thuế theo nhóm nào; rỗng nghĩa là chưa phân loại, M11 sẽ liệt kê vào danh sách cần rà soát). Cột này **không có trong hình** ERD_4, bạn nên cân nhắc thêm hoặc chủ động bỏ.

## 7. `expenses` — Phiếu chi / phiếu thu khác

Mỗi phiếu sinh đúng một dòng sổ cái gốc. Không sửa, chỉ **hủy** (`VOIDED`), khi đó sinh dòng đối ứng chứ không xóa dòng cũ.

| Trường | Ý nghĩa |
|---|---|
| `expense_code` | Mã phiếu do máy chủ cấp (`PC...` phiếu chi, `PT...` phiếu thu khác). |
| `category_id` | Danh mục thu chi. |
| `account_id` | Tài khoản quỹ tiền ra/vào. |
| `created_by` | Người lập. |
| `amount` | Số tiền (1 đến hạn trên cho phép). |
| `expense_time` | Thời điểm phát sinh (mặc định lúc tạo, được lùi tối đa 30 ngày, không cho tương lai). |
| `is_tax_deductible` | Bản chụp khả năng được trừ thuế từ danh mục. |
| `recipient_name` | Bên nhận tiền (hoặc bên trả với phiếu thu). |
| `description` | Mô tả. |
| `status` | `ACTIVE` / `VOIDED`. |
| `voided_at`, `voided_by`, `void_reason` | Chỉ ADMIN hủy, bắt buộc có lý do; ba trường cùng có giá trị khi `VOIDED`. |
| `request_hash` | Chống gửi trùng. |
| `document_type` | Chứng từ chứng minh khoản chi: `HOA_DON` / `BANG_KE` / `NONE`. **`NONE` thì không được trừ thuế.** |
| `document_ref` | Số hóa đơn/bảng kê (bắt buộc khi `HOA_DON`). |
| `pit_expense_group` | Nhóm chi phí trên mẫu quyết toán 02/CNKD-TNCN-QTT: `A`, `B`, `C`, `D`, `DD` (chữ "Đ"), `E`, hoặc `NONE`. |

# ERD_3 — Danh mục, sản phẩm, combo, lô, sổ kho, kiểm kê, nhóm thuế

Quy ước chung xem đầu file ERD_1.

Nguyên tắc cốt lõi: **tồn kho không bao giờ sửa tay**. Mọi thay đổi tồn là một dòng trong `stock_movements` (sổ kho); `products.stock_quantity` chỉ là số cache luôn bằng tổng sổ kho.

---

## 1. `categories` — Danh mục sản phẩm

Một cấp, mỗi sản phẩm tối đa một danh mục.

| Trường | Ý nghĩa |
|---|---|
| `name` | Tên danh mục. |
| `description` | Mô tả. |
| `status` | `ACTIVE` / ngừng. |
| `is_deleted` | Xóa mềm. |

## 2. `tax_categories` — Nhóm tính thuế của sản phẩm

Bảng tra dùng chung toàn hệ thống (không có `store_id`). Sau M11 nó chỉ là **phân loại sản phẩm gắn với một ngành**; thuế suất dùng để tính thuế thật lấy từ `tax_industry_rates`.

| Trường | Ý nghĩa |
|---|---|
| `id` | Mã nhóm (chuỗi), ví dụ `DISTRIBUTION_GOODS`. Chính là giá trị `tax_category_code` ở sản phẩm. |
| `name` | Tên nhóm. |
| `vat_rate` | Thuế suất VAT (0.01 = 1%), giữ để chụp vào dòng hóa đơn lúc bán. |
| `pit_rate` | Thuế suất TNCN theo % doanh thu (0.005 = 0,5%). |
| `rule_version` | Phiên bản bộ luật của hai thuế suất trên (ví dụ `HKD_2026_V1`). |
| `industry_code` | Ngành tính thuế mà nhóm này thuộc về (ví dụ `DISTRIBUTION`). |

## 3. `products` — Sản phẩm

| Trường | Ý nghĩa |
|---|---|
| `category_id` | Danh mục (có thể rỗng). |
| `sku` | Mã nội bộ, duy nhất trong cửa hàng, **không phân biệt hoa thường** (chỉ xét hàng chưa xóa). |
| `barcode` | Mã vạch để quét, duy nhất tương tự, có thể trống. |
| `name`, `unit` | Tên và đơn vị tính (mặc định "cái"). |
| `product_type` | `GOODS` (hàng hóa) / `SERVICE` (dịch vụ, không kho) / `COMBO` (gói gồm nhiều thành phần, không có tồn riêng). |
| `is_inventory_tracked` | Có theo dõi tồn không. Dịch vụ và combo là `false`. |
| `selling_price` | Giá bán niêm yết. |
| `purchase_price` | Giá nhập **gần nhất**. |
| `average_cost` | **Giá vốn bình quân gia quyền di động**, cập nhật mỗi lần nhập hàng. Giá vốn chụp vào hóa đơn lấy từ đây. |
| `stock_quantity` | Tồn hiện tại (cache = tổng sổ kho). Chỉ đọc, không có ô nhập. |
| `min_stock_alert` | Ngưỡng cảnh báo tồn thấp (chỉ cảnh báo, không chặn bán). |
| `track_warranty` | Có theo dõi bảo hành theo serial không. |
| `warranty_days` | Số ngày bảo hành. |
| `track_expiry` | Có theo dõi lô và hạn dùng không (nhập hàng bắt buộc có số lô và hạn). |
| `business_status` | `ON_SALE` / `STOP_SELLING` (ngừng bán: ẩn khỏi POS, vẫn còn trong lịch sử). |
| `tax_category_code` | Nhóm tính thuế (khóa ngoại tới `tax_categories`). |
| `vat_reduction_status` | Đánh dấu giảm VAT 20% (NĐ 174): `ELIGIBLE` (được) / `EXCLUDED` (loại trừ) / `UNREVIEWED` (chưa rà). |
| `is_deleted` | Xóa mềm. |

## 4. `combo_components` — Thành phần của combo

| Trường | Ý nghĩa |
|---|---|
| `parent_product_id` | Sản phẩm là combo. |
| `component_product_id` | Sản phẩm thành phần (chỉ `GOODS` hoặc `SERVICE`, không lồng combo). |
| `quantity` | Mỗi combo cần bao nhiêu thành phần này. Tồn khả dụng của combo = số nguyên nhỏ nhất của `floor(tồn thành phần ÷ quantity)`. |

## 5. `product_images` — Ảnh sản phẩm

| Trường | Ý nghĩa |
|---|---|
| `product_id` | Sản phẩm (tối đa 5 ảnh). |
| `image_url` | Đường dẫn ảnh đã nén. |
| `is_primary` | Ảnh đại diện. |

## 6. `inventory_batches` — Lô hàng (cho hàng có hạn dùng)

| Trường | Ý nghĩa |
|---|---|
| `product_id` | Sản phẩm của lô. |
| `batch_code` | Số lô (duy nhất trong cùng cửa hàng và sản phẩm). |
| `manufacturing_date` | Ngày sản xuất (có thể trống). |
| `expiry_date` | Hạn dùng. Bán xuất theo **FEFO**, không bán lô đã hết hạn. |
| `quantity` | Tồn của lô. Tổng các lô = `stock_quantity` của sản phẩm. |

## 7. `stock_movements` — Sổ kho (chỉ thêm, nguồn sự thật của tồn)

| Trường | Ý nghĩa |
|---|---|
| `seq` | Số thứ tự ghi sổ thật của sản phẩm, do DB cấp lúc insert. Dùng xếp thứ tự chính xác dù nhiều máy bán cùng lúc. |
| `product_id`, `batch_id` | Sản phẩm và lô bị tác động. |
| `movement_type` | `IMPORT_IN` (nhập), `SALE_OUT` (bán), `RETURN_IN` (khách trả), `ADJUST_IN/OUT` (kiểm kê tăng/giảm), `WRITE_OFF` (hủy hỏng), `IMPORT_CANCEL_OUT` (hủy phiếu nhập), `SALE_CANCEL_IN` (hoàn tồn khi hóa đơn chờ bị hủy/hết hạn). |
| `quantity` | Số lượng có dấu (+ vào, − ra). |
| `balance_after` | Tồn sau dòng này. |
| `unit_cost` | Giá vốn đơn vị tại thời điểm đó. |
| `ref_type`, `ref_id` | Chứng từ gốc (hóa đơn, phiếu nhập, phiếu trả, phiếu kiểm kê). |
| `created_by` | Người thao tác. |
| `occurred_at` | Thời điểm nghiệp vụ (dùng cho sổ chi tiết vật liệu S2d của thuế). |

## 8. `stock_adjustments` — Phiếu kiểm kê (đầu phiếu)

| Trường | Ý nghĩa |
|---|---|
| `adjustment_code` | Mã phiếu do máy chủ cấp. |
| `adjustment_type` | `COUNT` (đếm định kỳ) / `OPENING_BALANCE` (nhập tồn đầu kỳ cho cửa hàng đang có sẵn hàng). |
| `created_by` | Người lập. |
| `adjustment_time` | Thời điểm lập phiếu. |
| `reason` | Lý do. |
| `status` | `DRAFT` → `APPROVED` hoặc `CANCELLED`. Chỉ khi **duyệt** mới ghi vào sổ kho. |
| `request_hash` | Chống gửi trùng. |
| `approved_by`, `approved_at` | Người duyệt, lúc duyệt. |
| `cancelled_by`, `cancelled_at`, `cancel_reason` | Thông tin hủy phiếu. |

## 9. `stock_adjustment_details` — Dòng kiểm kê

| Trường | Ý nghĩa |
|---|---|
| `id` | Khóa số tự tăng (bảng dòng, không cần UUID). |
| `adjustment_id`, `line_no` | Phiếu cha và số thứ tự dòng. |
| `product_id`, `batch_id` | Sản phẩm (và lô) được đếm. |
| `counted_at` | **Thời điểm đếm.** Chênh lệch được tính tại thời điểm này, không phải lúc duyệt, nên bán hàng xen giữa không làm sai. |
| `system_quantity` | Tồn theo sổ kho tại lúc đếm. |
| `actual_quantity` | Số đếm thực tế (không âm). |
| `diff_quantity` | `actual - system`. Khi duyệt ghi thành bút toán `ADJUST_IN/OUT`, **không ghi đè** tồn. |
| `unit_cost` | Giá vốn dùng để định giá chênh lệch. |

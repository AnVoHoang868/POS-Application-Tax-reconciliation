# M11 Báo cáo quản trị: API `/reports/*`

Chỉ đọc, dành cho màn Báo cáo và Tổng quan. Code: `backend/app/modules/reports/` (`controller.py`, `service.py`,
`schemas.py`, `queries.py`). Test: `backend/tests/reports/`. Tiền theo roadmap 6.11 (M11-R2, R4, R5).

## Quy ước chung

- Đường dẫn đầy đủ: `/api/v1/reports/...`, tất cả `GET`, bọc envelope `{success, data, message, error, request_id}`.
- Quyền: cờ `report.view` (mặc định chỉ ADMIN; cờ có thể cấp cho vai trò khác qua `permissions.grant`).
  Thiếu cờ: `403 PERMISSION_DENIED` với `details.required = ["report.view"]`. Gói không có tính năng `REPORTS`:
  `403 ENTITLEMENT_REQUIRED`. Kiểm quyền chạy trước kiểm tham số (403 thắng 400).
- Không dùng `require_writable_store`: thuê bao hết hạn vẫn xem được.
- `from`, `to`: ngày Việt Nam `YYYY-MM-DD`, gồm cả hai đầu. Thiếu `to` thì lấy hôm nay; thiếu `from` thì lấy `to`. Không
  gửi gì thì cả hai là hôm nay. `from > to`: `400 VALIDATION_FAILED`. Quá 366 ngày: `400 REPORT_RANGE_TOO_LARGE`
  (`details.max_days = 366`). Ranh giới ngày cắt 0 giờ Việt Nam (hóa đơn 00:30 ngày 1 thuộc ngày 1, không phải ngày 31).
- Tiền là số nguyên VNĐ. Số lượng là chuỗi 3 chữ số thập phân (`"12.000"`), như phần còn lại của API.
- Khóa JSON `from` / `to` viết đúng như vậy (không phải `from_`).
- Mọi số chỉ tính cửa hàng của người gọi (lấy từ token).

## Bảng endpoint

| Endpoint | Tham số | Ghi chú |
|---|---|---|
| `GET /reports/overview` | `from?`, `to?` | Số kỳ + cảnh báo hiện tại + kỳ liền trước |
| `GET /reports/revenue` | `from?`, `to?`, `group_by=day\|week\|month` (mặc định `day`), `payment_method?` (`CASH`,`VIETQR`,`BANK_TRANSFER`,`CARD`,`E_WALLET`), `created_by?` (uuid người bán) | Điền đủ bucket rỗng bằng 0; tuần bắt đầu thứ Hai |
| `GET /reports/top-products` | `from?`, `to?`, `limit` 1..50 (mặc định 10), `by=quantity\|revenue\|profit` | `profit` chỉ có khi người gọi có `product.write` |
| `GET /reports/profit-loss` | `from?`, `to?` | M11-R4 |
| `GET /reports/cashflow` | `from?`, `to?` | M11-R5, đủ từng ngày |
| `GET /reports/inventory-valuation` | `limit` 1..200 (mặc định 50), `cursor?`, `include_zero=false` | Phân trang cursor mờ |

## Công thức

- **Doanh thu bán** = tổng `payment_amount` hóa đơn `COMPLETED` có `completed_at` trong kỳ. Giảm giá đã được phân bổ vào
  dòng nên bằng tổng dòng `NORMAL` + `COMBO_CHILD` sau giảm; combo chỉ tính dòng con (có test kiểm đẳng thức này).
- **Tiền hoàn** = `total_refund_amount` phiếu trả `COMPLETED` có `return_time` trong kỳ (tính vào kỳ phát sinh trả, không
  phải kỳ bán). `revenue_net` = doanh thu bán - tiền hoàn; có thể âm khi kỳ chỉ có hàng trả của kỳ trước.
- **Giá vốn hàng bán** = Σ `cost_price` đã chụp ở dòng hóa đơn × số lượng - Σ `unit_cost` dòng trả. Đổi giá vốn hiện tại
  không làm đổi báo cáo kỳ cũ. **Lãi gộp** = doanh thu thuần - giá vốn hàng bán. Cùng một hàm với các tool AI.
- **Chi phí vận hành** = phiếu chi `ACTIVE` thuộc danh mục loại `EXPENSE` có `expense_time` trong kỳ.
- **Phí thanh toán** = `payment_fee` của khoản thanh toán `CONFIRMED` có `confirmed_at` trong kỳ.
- **Hao hụt** `[CẦN DUYỆT]` = giá vốn của biến động kho `WRITE_OFF` và `ADJUST_OUT` (thiếu hụt kiểm kê) có `occurred_at`
  trong kỳ. Thừa kiểm kê (`ADJUST_IN`) không bù trừ.
- **Lãi ròng** = lãi gộp - chi phí vận hành - phí thanh toán - hao hụt.
- **Dòng tiền thực nhận** = Σ thanh toán `CONFIRMED` trong kỳ (theo `confirmed_at`) - phí - tiền hoàn đã chi. Tiền mặt là
  phương thức `CASH`; mọi phương thức khác (QR, chuyển khoản, thẻ, ví) tính là `transfer`.
- **Top sản phẩm**: số lượng và doanh thu đã trừ phần đã trả (`quantity - returned_quantity`), lãi theo giá vốn đã chụp.
  Chỉ sản phẩm có số lượng bán ròng > 0. Dòng `COMBO_PARENT` không tính.
- **Tồn kho** = `stock_quantity × average_cost` làm tròn từng sản phẩm; chỉ sản phẩm có theo dõi tồn, chưa xóa, tồn > 0
  (trừ khi `include_zero=true`). Tổng ở đầu phản hồi tính trên toàn bộ, không chỉ trang hiện tại.
- Lọc `payment_method`/`created_by` của `/revenue` áp lên hóa đơn (và lên phiếu trả của các hóa đơn đó). Hóa đơn trả
  nhiều phương thức nằm ở mỗi phương thức nó có, nên tổng các phương thức có thể lớn hơn tổng chung.

## Ví dụ

`GET /reports/overview?from=2026-03-10&to=2026-03-20`

```json
{"from":"2026-03-10","to":"2026-03-20","revenue_net":3000000,"gross_profit":1200000,"expense_total":0,
 "net_received":3000000,"order_count":3,"cash_received":3500000,"transfer_received":0,"inventory_value":4200000,
 "low_stock_count":0,"near_expiry_count":0,"pending_invoice_count":0,"supplier_debt_overdue_count":0,
 "supplier_debt_total":0,"prev_period":{"revenue_net":0,"gross_profit":0},
 "unmatched_reconciliation_count":0,"failed_einvoice_count":0}
```

Các số cảnh báo (`low_stock_count`, `near_expiry_count`, `pending_invoice_count`, `supplier_debt_*`,
`unmatched_reconciliation_count`, `failed_einvoice_count`, `inventory_value`) là trạng thái hiện tại, không theo `from..to`.
`near_expiry_count` đếm sản phẩm có lô còn hàng sắp hết hạn trong `near_expiry_days` của cửa hàng (như bộ lọc danh sách
sản phẩm). `unmatched_reconciliation_count` đếm kết quả đối soát `processing_status = UNHANDLED`.
`failed_einvoice_count` đếm hóa đơn điện tử `FAILED`. `prev_period` là kỳ liền trước cùng số ngày.

`GET /reports/revenue?from=2026-03-10&to=2026-03-12&group_by=day`

```json
{"from":"2026-03-10","to":"2026-03-12","group_by":"day","total_revenue":3500000,"total_orders":3,
 "total_refund_amount":0,"total_net_revenue":3500000,
 "points":[{"bucket_start":"2026-03-10","bucket_end":"2026-03-10","label":"10/03/2026","revenue":1000000,
            "order_count":1,"refund_amount":0,"net_revenue":1000000}]}
```

`total_revenue` là doanh thu bán (chưa trừ hoàn), cùng nghĩa với `points[].revenue`; số ròng nằm ở `total_net_revenue`.
Với `week`/`month`, `bucket_start`/`bucket_end` bị cắt theo `from`/`to` (tuần đầu và cuối có thể ngắn hơn 7 ngày). Nhãn:
`10/03/2026`, `Tuần từ 09/03/2026`, `Tháng 3/2026`.

`GET /reports/top-products?by=profit&limit=3`

```json
{"items":[{"product_id":"0198...","name":"Hàng A","sku":"SKU-A","quantity":"3.000","revenue":300000,"profit":270000}]}
```

`GET /reports/profit-loss?from=2026-03-10&to=2026-03-20`

```json
{"from":"2026-03-10","to":"2026-03-20","sales_amount":3500000,"refund_amount":500000,"net_revenue":3000000,
 "cost_of_goods":1800000,"gross_profit":1200000,"operating_expense":0,"payment_fees":0,"shrinkage":0,"net_profit":1200000}
```

`GET /reports/cashflow?from=2026-05-04&to=2026-05-05`

```json
{"from":"2026-05-04","to":"2026-05-05","total_received":500000,"total_cash":300000,"total_transfer":200000,
 "total_fees":5000,"total_refunded":0,"net":495000,
 "by_day":[{"date":"2026-05-04","cash":300000,"transfer":0,"fees":0,"refunded":0,"net":300000},
           {"date":"2026-05-05","cash":0,"transfer":200000,"fees":5000,"refunded":0,"net":195000}]}
```

`GET /reports/inventory-valuation?limit=2`

```json
{"total_value":280000,"total_quantity":"8.000","product_count":3,
 "items":[{"product_id":"0198...","name":"Hàng A","sku":"SKU-A","quantity":"2.000","average_cost":100000,"value":200000}],
 "next_cursor":"eyJvIjoyfQ=="}
```

## Danh sách hóa đơn theo sản phẩm/phương thức

`GET /pos/invoices` (quyền `sale.create`, STAFF chỉ thấy hóa đơn của mình) nhận thêm hai tham số tùy chọn, không truyền
thì kết quả y như cũ; kết hợp được với `status`, `from`, `to`, `created_by`, `q`, `limit`, `cursor`:

- `product_id` (uuid): hóa đơn có ít nhất một dòng `NORMAL` hoặc `COMBO_CHILD` của sản phẩm (dòng con combo tính, dòng
  `COMBO_PARENT` không tính; một hóa đơn chỉ xuất hiện một lần).
- `payment_method` (`CASH`, `VIETQR`, `BANK_TRANSFER`, `CARD`, `E_WALLET`): hóa đơn có khoản thanh toán `CONFIRMED` bằng
  phương thức đó (cùng hàm `invoice_scope` với `/reports/revenue`; hóa đơn chia nhiều phương thức khớp từng phương thức).

- `date_basis` (`created` mặc định | `completed`): `created` lọc `from`/`to` theo `created_time` và xếp theo đó (như cũ);
  `completed` lọc và xếp theo `completed_at` mới nhất trước, chỉ hóa đơn đã có `completed_at`, ranh giới ngày VN giống
  `/reports` nên `status=COMPLETED` + `date_basis=completed` + `from..to` khớp `total_revenue` và số đơn của
  `/reports/revenue`. Giá trị sai trả 400 `VALIDATION_FAILED`.

Ví dụ: `GET /pos/invoices?product_id=<uuid>&payment_method=CASH&from=2026-11-01&to=2026-11-30&status=COMPLETED`.
Giá trị sai (enum/uuid) trả 400/422 theo kiểm tra tham số chung.

## Mã lỗi

| Mã | HTTP | Khi nào |
|---|---|---|
| `PERMISSION_DENIED` | 403 | Thiếu `report.view`; hoặc `by=profit` khi thiếu `product.write` |
| `ENTITLEMENT_REQUIRED` | 403 | Gói không có `REPORTS` (hiện mọi cửa hàng có, xem "Điểm lệch") |
| `REPORT_RANGE_TOO_LARGE` | 400 | `from..to` quá 366 ngày |
| `VALIDATION_FAILED` | 400 | `from > to`, ngày/`group_by`/`by`/`limit`/`cursor`/`payment_method` sai |

## Điểm lệch và giả định

- AI data tools nay gọi cùng hàm trong `reports/queries.py` cho doanh thu, hoàn trả, lãi gộp, top sản phẩm. Thay đổi so
  với trước: tiền hoàn của AI tính theo `return_time` (trước là `created_at`, lệch khi phiếu chờ duyệt được duyệt sau),
  và dòng trả `COMBO_PARENT` không còn vào lãi gộp. Giá vốn dòng được làm tròn về VNĐ từng dòng.
- Tính năng gói `REPORTS` đã thêm vào `KNOWN_FEATURES` ở `app/services/entitlements.py` (khung M12 đang cấp mọi tính
  năng). Khi M12 làm xong bảng gói, `REPORTS` phải nằm trong tập tính năng của gói PRO trở lên (BASIC không có).
- Giá vốn của phiếu trả không restock: hàng quay lại kho rồi bị `WRITE_OFF`, nên tổn thất nằm ở `shrinkage`, giá vốn
  hàng bán vẫn trừ đi giá vốn dòng trả. Roadmap nói "giá vốn dòng trả restock"; cách này cho cùng lãi ròng và tránh đếm hai lần.
- Hao hụt và phí thanh toán vào lãi ròng là `[CẦN DUYỆT]` (đúng roadmap).
- `inventory_value` tổng theo tổng các giá trị đã làm tròn từng sản phẩm; tool AI `get_inventory_overview` làm tròn tổng
  chưa làm tròn, có thể lệch vài VNĐ khi số lượng lẻ.

## Android cần sửa

1. Thêm `ReportsApiService` (Retrofit) với 6 `GET` trên, DTO snake_case; `from`/`to` là `@SerializedName("from")` /
   `("to")` (nếu dùng kotlinx-serialization: `@SerialName("from")`). Tham số query là `from`, `to` (ngày `yyyy-MM-dd`, giờ VN).
2. Tiền là `Long`. Số lượng (`quantity`, `total_quantity`) là `String` 3 chữ số, parse bằng `BigDecimal`.
3. `top-products.items[].profit` có thể `null` (người không có `product.write`); không gọi `by=profit` với người đó
   (sẽ nhận `403 PERMISSION_DENIED`).
4. `revenue.points[]` đã đủ bucket liên tục, vẽ thẳng biểu đồ; `net_revenue` có thể âm.
5. `overview.prev_period` để tính % tăng giảm: `(revenue_net - prev.revenue_net) / prev.revenue_net`, chia cho 0 thì ẩn.
6. Xử lý mã lỗi: `PERMISSION_DENIED` (ẩn màn Báo cáo với MANAGER/STAFF), `ENTITLEMENT_REQUIRED` (gói không có),
   `REPORT_RANGE_TOO_LARGE` (giới hạn bộ chọn kỳ 366 ngày), `VALIDATION_FAILED`.
7. Các số cảnh báo trong `overview` không đổi theo kỳ chọn; đừng ghi nhãn "trong kỳ" cho chúng.

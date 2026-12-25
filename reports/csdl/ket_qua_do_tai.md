# Kết quả đo tải CSDL (dữ liệu mẫu)

## Cách đo
- PostgreSQL 16 (+pgvector) trong container Docker riêng, **không phải DB dev của dự án**. Lược đồ tạo bằng `bootstrap_db.py` (56 bảng, đúng với model hiện tại).
- Dữ liệu sinh bằng SQL (`benchmark/gen.sql`), đo bằng `EXPLAIN (ANALYZE)` lấy trung vị của 7 lần chạy (`benchmark/bench.py`).
- Máy: Windows 11, Docker Desktop, một máy duy nhất. Số tuyệt đối chỉ để tham khảo, quan trọng là **xu hướng** và **chỉ mục có được dùng không**.
- Khóa UUID sinh theo kiểu có tiền tố thời gian (giống UUIDv7). Mọi hóa đơn là tiền mặt, 3 dòng hàng, 5% có phiếu trả.

## Hai mức dữ liệu
| | Mức A | Mức B |
|---|---|---|
| Cửa hàng | 50 | 50 |
| Hóa đơn | 100.000 (2.000 mỗi cửa hàng) | 500.000 (10.000 mỗi cửa hàng) |
| Dòng hóa đơn, dòng sổ kho | 300.000 | 1.500.000 |
| Phiếu trả | 5.000 | 25.000 |
| Dung lượng DB | (không ghi) | 1.471 MB |

## Kết quả (trung vị, ms) — truy vấn của MỘT cửa hàng
| Truy vấn | Mức A | Mức B | Chỉ mục dùng |
|---|---:|---:|---|
| 50 hóa đơn mới nhất | 0,09 | 0,08 | `ix_invoices_store_completed` |
| Chi tiết 1 hóa đơn | 0,11 | 0,11 | khóa chính, `ix_invoice_details_invoice` |
| Tra hóa đơn theo mã | 0,06 | 0,05 | `ix_invoices_store_code_lower` |
| Sổ quỹ 50 giao dịch gần nhất | 0,10 | 0,11 | `ix_account_txn_account_time` |
| Sổ kho 50 dòng gần nhất của 1 sản phẩm | 0,14 | 0,07 | `ix_stock_movements_product_seq` |
| Doanh thu 1 quý (bán trừ trả) | 3,66 | 15,12 | chỉ mục theo cửa hàng + thời gian |
| Doanh thu theo tháng cả năm | 3,38 | 18,29 | chỉ mục theo cửa hàng |
| Đối chiếu số dư quỹ = tổng sổ cái | 2,45 | 7,92 | `ix_account_txn_account_time` |
| Top 10 sản phẩm bán chạy cả năm | 14,61 | 66,18 | chỉ mục theo cửa hàng + dòng hóa đơn |
| Ghi 1 hóa đơn trọn vẹn (9 dòng ghi, 1 giao dịch) | 12,7 | 12,3 | — |

Truy vấn đối chứng, quét **toàn hệ thống** không lọc cửa hàng: 21 ms (mức A), 59 ms (mức B).

## Nhận xét
1. Truy vấn thao tác hằng ngày (danh sách, chi tiết, sổ quỹ, sổ kho, tra mã) chỉ mất dưới 0,2 ms và **không đổi** khi dữ liệu tăng gấp 5, vì dùng chỉ mục.
2. Truy vấn tổng hợp (doanh thu quý, theo tháng, top bán chạy) tăng gần tỷ lệ thuận với **dữ liệu của một cửa hàng**, nhưng không phụ thuộc vào số cửa hàng khác. Mức B là 10.000 hóa đơn mỗi cửa hàng, đã lớn hơn nhiều so với một hộ kinh doanh nhỏ, vẫn dưới 70 ms.
3. Ghi một hóa đơn đủ bộ (hóa đơn, 3 dòng, 3 dòng sổ kho, thanh toán, sổ cái) mất khoảng 12 ms và không đổi theo kích thước dữ liệu.
4. Truy vấn không lọc theo `store_id` chậm hơn hẳn và tăng theo tổng dữ liệu. Vì vậy quy ước mọi truy vấn đều lọc theo cửa hàng vừa là bảo mật vừa là hiệu năng.

## Giới hạn của phép đo
- Chỉ có một client tuần tự, **chưa đo nhiều người dùng đồng thời** và chưa đo tranh chấp khóa dòng trên `products.stock_quantity`.
- Chưa đo các thao tác nặng của M11 (tính tờ khai đầy đủ, xuất sổ), chỉ đo truy vấn doanh thu mà bộ thu thập dùng.
- Dữ liệu mẫu đồng đều (3 dòng mỗi hóa đơn, một tài khoản mỗi cửa hàng), ít đa dạng hơn thực tế.
- Chạy trên Docker Desktop trên Windows, số tuyệt đối sẽ khác trên máy chủ thật.

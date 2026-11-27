# Triển khai `main` (M10 + M11 + M13 + báo cáo) lên server

Ngày 2026-11-27. Server hiện chạy bản có M10 và M13 (không có M11). Bản mới thêm M11 (thuế, sổ sách, hóa đơn điện tử SePay), báo cáo `/reports/*` và lọc hóa đơn.
Điều kiện: PR "màn Đối soát M10, màn Báo cáo và API /reports/*" đã merge vào `main`. Không dán khóa, mật khẩu vào chat hay repo.

Gọi tắt trên server (thư mục repo):
```bash
PROD="docker compose -f docker-compose.yml -f docker-compose.prod.yml"
```

## 1. Trước khi nâng (không đụng dữ liệu)
1. **Sao lưu cơ sở dữ liệu** và ghi lại phiên bản hiện tại: `$PROD exec backend alembic current`.
2. **Kiểm tra bảng đối soát M10 cũ có dữ liệu không** (migration `m10a1b2c3d4e5` dừng nếu còn dòng gắn cửa hàng):
   ```bash
   $PROD exec postgres psql -U <user> -d <db> -c "SELECT 'bank_transactions', count(*) FROM bank_transactions WHERE store_id IS NOT NULL UNION ALL SELECT 'reconciliations', count(*) FROM reconciliations WHERE store_id IS NOT NULL"
   ```
   Cả hai bằng 0 thì đi tiếp. Khác 0 thì dừng, cần kế hoạch chuyển đổi riêng. Nếu server đã có bảng M10 đúng lược đồ mới (có cột `source_transaction_id`) thì migration bỏ qua.
   **Kiểm tra thêm lược đồ M10 đang có (quan trọng):** migration chỉ bỏ qua khi bảng đã có cột `source_transaction_id`, nhưng một bản M10 đời trước cũng có cột này mà thiếu `batch_seq`, `raw_payload` (và `reconciliations` thiếu `invoice_id`, `difference_amount`, `non_revenue_reason`, `expense_id`). DB local từng rơi đúng trường hợp này: mọi API `/reconciliation/*` trả 500 `column bank_transactions.batch_seq does not exist`.
   ```bash
   $PROD exec postgres psql -U <user> -d <db> -Atc "SELECT column_name FROM information_schema.columns WHERE table_name='bank_transactions' AND column_name IN ('batch_seq','raw_payload')"
   ```
   Có đủ hai dòng thì ổn. Thiếu thì bảng đang ở lược đồ cũ và migration sẽ không sửa: nếu bảng rỗng hoặc chỉ là dữ liệu thử, sao lưu rồi xóa `reconciliations`, `bank_transactions` và tạo lại theo mô hình (ở local đã làm bằng `Base.metadata.create_all` giới hạn hai bảng `BankTransaction`, `Reconciliation`); nếu có dữ liệu thật thì dừng, cần kế hoạch chuyển đổi riêng.
3. **Chuẩn bị biến môi trường** trong file `.env` của server (không commit):
   | Biến | Giá trị |
   |---|---|
   | `JWT_SECRET_KEY` | giữ giá trị hiện tại (ít nhất 32 ký tự); đổi sẽ đăng xuất mọi người |
   | `EINVOICE_PROVIDER` | `NONE` để tắt hóa đơn điện tử; `SEPAY` để bật |
   | `EINVOICE_SEPAY_BASE_URL` | để trống = sandbox SePay (môi trường thử nghiệm đã chốt), hoặc `https://...` |
   | `EINVOICE_SECRET_KEY` | bắt buộc khi `SEPAY`: `python -c "import os,base64; print(base64.b64encode(os.urandom(32)).decode())"`, **sao lưu ở nơi tách khỏi sao lưu DB** |
   | `EINVOICE_SECRET_KEY_ID` | `k1` |
   | `EINVOICE_SETUP_URL` | `https://my.sepay.vn` |
   Cấu hình AI (`AI_LLM_PROVIDER`, khóa Gemini) giữ nguyên như hiện tại.
4. Nếu chỉ muốn ra báo cáo và đối soát trước, đặt `EINVOICE_PROVIDER=NONE`; màn thuế, sổ sách vẫn dùng được, chỉ hóa đơn điện tử tắt.

## 2. Nâng cấp
```bash
git pull origin main
$PROD up -d --build        # build lại image vì M11 thêm thư viện defusedxml
$PROD logs -f backend      # xem migration chạy, ứng dụng phải lên sạch
$PROD exec backend alembic heads    # phải chỉ có MỘT head (v6f8b0d2e4a6)
$PROD exec backend alembic current  # phải trùng head
```
`entrypoint.sh` tự chạy `alembic upgrade head`. Nếu migration báo lỗi M10 (còn dữ liệu), ứng dụng không lên: khôi phục bản sao lưu, không sửa tay.

## 3. Kiểm tra sau khi lên
1. Chỉ đọc, nên chạy cả trên prod: `$PROD exec backend python -m app.scripts.einvoice_precheck` (không được có dòng `FAIL`). Khi `EINVOICE_PROVIDER=NONE` các dòng liên quan SePay được bỏ qua.
2. Với tài khoản ADMIN thật, dùng bản debug trỏ vào server (`-PposBaseUrl=https://api.postax.app/api/v1/`):
   - Báo cáo: các thẻ có số; doanh thu khớp tổng hóa đơn hoàn tất trừ hoàn trả; bấm hóa đơn mở được chi tiết chỉ xem.
   - Đối soát: tổng quan tải được; nhập một sao kê thử ở bước **Xem trước** trước khi ghi.
   - Thuế và sổ S1a/S2a: mở được (trước đó 404 vì chưa có M11).
   - Màn chat AI: câu hỏi dữ liệu (doanh thu tháng này) trả lời được.
3. Gọi thử bằng token ADMIN: `GET /api/v1/reports/overview` trả 200; bằng token MANAGER/STAFF trả 403 `PERMISSION_DENIED`.

## 4. Lưu ý
- **Câu hỏi pháp lý của AI** cần dịch vụ embedding (cần khoảng 6 GB RAM, server chỉ có 2 GB; chạy riêng bằng `--profile ai`). Không bật thì phần trích dẫn pháp lý có thể trống hoặc lỗi; câu hỏi số liệu không bị ảnh hưởng.
- **SePay sandbox:** hóa đơn không gửi lên cơ quan thuế thật. Chưa bật cho khách thật khi các mục CHẶN trong `M11_SEPAY_RELEASE_CHECKLIST.md` còn mở.
- **Gói dịch vụ:** tính năng `REPORTS` hiện mở cho mọi cửa hàng; khi làm bảng gói (M12), gói BASIC không nên có.
- **Android:** bản release đang trỏ `https://api.pos-tax.vn/api/v1/` (không phân giải được). Trước khi phát hành APK phải đổi `BASE_URL` trong `frontend/app/build.gradle.kts` về địa chỉ thật (`https://api.postax.app/api/v1/`) rồi build lại.
- **Rollback:** khôi phục bản sao lưu DB, quay lại image cũ (`git checkout <commit cũ>` rồi `$PROD up -d --build`). Không dùng `alembic downgrade` trên dữ liệu thật.
- Việc chưa làm: xoay mật khẩu admin đã lộ trong chat, thay khóa SePay sandbox đã dán, đổi `.env.example` dòng chú thích "Prod + SEPAY bắt buộc https://einvoice-api.sepay.vn" (code hiện cho phép sandbox ở môi trường production).

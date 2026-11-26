# einvoice-mock (MÔ PHỎNG)

Service FastAPI giả lập nhà cung cấp hóa đơn điện tử và hệ thống cấp mã của cơ quan thuế cho M11
(`frontend/doc/specs/m11-spec.md` mục 8A, `frontend/doc/adr/adr-m11-0001-tinh-thue-hkd.md` mục 9.6).
Mọi dữ liệu có tiền tố `MOCK-`, không có giá trị pháp lý.

## Chạy

```bash
docker compose up -d --build einvoice-mock        # cổng ${EINVOICE_MOCK_PORT:-8090}
curl http://localhost:8090/v1/health
```

Biến môi trường: `MOCK_API_KEY` (header `X-Api-Key`). Khóa dev `dev-einvoice-mock-key` chỉ chạy khi đặt `MOCK_ALLOW_DEV_KEY=1` (compose dev đặt sẵn); thiếu cả hai thì mock từ chối khởi động. Compose dev chỉ mở cổng ở `127.0.0.1`, compose prod không mở cổng ra host (profile `demo`, bắt buộc `EINVOICE_MOCK_API_KEY`). Image chạy bằng user `mock` (uid 10001): volume tạo bởi image cũ (root) cần `chown -R 10001:10001 /data` một lần. Thân yêu cầu tối đa 256 KB (413), `latency_ms` và `latency_jitter_ms` tối đa 60000, `timeout_seconds` tối đa 120,
`MOCK_DB_PATH` (mặc định `/data/mock.db`, volume `einvoice_mock_data`).
Backend: `EINVOICE_PROVIDER=MOCK`, `EINVOICE_MOCK_BASE_URL=http://einvoice-mock:8000`, `EINVOICE_MOCK_API_KEY`.

## Giao diện (đều cần `X-Api-Key`, trừ health)

`POST /v1/registrations`, `GET /v1/registrations/{mst}`, `POST /v1/invoices` (bắt buộc `Idempotency-Key`),
`GET /v1/invoices/{ref}`, `GET /v1/invoices?store_tax_code=&from=&to=&status=`,
`POST /v1/invoices/{ref}/adjust|replace|error-notice`, `POST /v1/batches/close-day`,
`GET|PUT /v1/admin/fault-profile`, `GET /v1/health`.

Lỗi: `422 INVALID_CONTENT|STORE_NOT_REGISTERED|ADJUSTMENT_EXCEEDS_ORIGINAL|ORIGINAL_NOT_ISSUED`,
`409 IDEMPOTENCY_KEY_REUSED`, `503 TAX_SYSTEM_DOWN`, `401 UNAUTHORIZED`.

## Gây lỗi để thử hàng đợi

```bash
curl -X PUT localhost:8090/v1/admin/fault-profile -H "X-Api-Key: $KEY" -H "Content-Type: application/json" \
  -d '{"error_rate": 1.0}'            # 100% trả 5xx; {} để về mặc định
```

Khóa: `latency_ms`, `latency_jitter_ms`, `error_rate`, `timeout_rate` (xử lý rồi trả chậm `timeout_seconds`),
`reject_rate`, `tax_system_down`, `outage_window {start,end}` (UTC), `issue_mode` (`INSTANT` | `END_OF_DAY`),
`force_majeure`. `PUT` thay toàn bộ cấu hình (khóa vắng về mặc định).

## Test

```bash
cd einvoice-mock && pip install -r requirements.txt && pytest
```

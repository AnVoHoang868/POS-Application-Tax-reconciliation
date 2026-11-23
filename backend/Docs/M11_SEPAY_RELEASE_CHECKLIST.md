# Checklist phát hành SePay prod (ADR-M11-0002 mục 8.3 và hàng S10h bảng 8.1)

Cập nhật lần cuối: 2026-11-23, trên nhánh `feature/m11`, nền HEAD `c38890f` cộng thay đổi S10h chưa commit.
Quy ước: `[x]` đã xong và có bằng chứng; `[ ]` chưa xong, ghi rõ ai làm. Mục chia hai nửa (mã / người) thì tick riêng từng nửa.
**Chưa bật SePay prod cho khách thật khi còn mục chặn (đánh dấu CHẶN) chưa tick.**

## A. Mục 8.3

### 1. Q-S01 loại hóa đơn, kế toán xác nhận (CHẶN)
- [ ] SePay trả lời Q-S01: hóa đơn phát hành qua API (ký hiệu `C26T..`) có dùng được cho hộ bán lẻ trên 1 tỷ không, có ký hiệu loại `M` (máy tính tiền) qua API không. **Ai: chủ dự án gửi câu hỏi cho SePay** (kèm Q-S18 về ND254/TT91).
- [ ] Kế toán xác nhận dùng được cho hộ bán lẻ trên 1 tỷ, và trả lời D-0002-10 (mẫu 2), D-0002-11 (gộp số lượng 3 chữ số thập phân), D-0002-12 (ngày lập). **Ai: kế toán, qua chủ dự án.**

### 2. Cách xác minh MST của tài khoản SePay (5.5) (CHẶN)
- [x] Đã làm (2026-11-23, `taxcode_check.py`): sau hóa đơn ĐẦU TIÊN đã phát hành, worker đọc MST người bán trong XML và so với MST đăng ký; lệch thì tạm ngưng `TAX_CODE_MISMATCH` + audit `EINVOICE_TAX_CODE_MISMATCH`; không đọc được thì không tạm ngưng, thử lại tối đa 5 lần. Bằng chứng: `tests/tax/einvoice/test_einvoice_taxcode_check.py`, `test_einvoice_taxcode_migration.py`. XML của hóa đơn nháp không có, nên cách "nháp" đã bỏ. **Ai: dev xong; phiên chính kiểm bộ phân tích trên XML sandbox thật.**
- [ ] Còn lại trước khi mở cho khách: (a) bộ phân tích đã kiểm trên XML thật (hậu tố dạng `-990`), (b) hóa đơn đầu tiên của hộ thử nghiệm ở prod có `config_json->'tax_code_check'->>'status' = 'VERIFIED'`, (c) vận hành biết xử lý `TAX_CODE_MISMATCH` (runbook mục 2A), (d) Q-S03 hỏi SePay cách chính thức. **Ai: chủ dự án, vận hành.**

### 3. `EINVOICE_SECRET_KEY` riêng cho prod, xoay khóa, sao lưu tách
- [x] Mã mã hóa AES-256-GCM, id khóa, `KEYS_OLD`, `rotate_all`, prod cấm khóa dev. Bằng chứng: `tests/tax/einvoice/test_einvoice_secrets.py`, commit `2d1bb1e`.
- [x] Lệnh xoay khóa `admin_cli rotate-keys` và quy trình trong runbook mục 1, sao lưu khóa mục 5. Bằng chứng: `tests/tax/einvoice/test_einvoice_admin_cli.py` (xoay theo lô tới 0, thiếu khóa cũ thì dừng không ghi dở), `backend/Docs/M11_SEPAY_RUNBOOK.md`.
- [ ] Tạo khóa prod, đặt vào môi trường prod, sao lưu ở nơi tách khỏi sao lưu DB (hai bản, hai nơi). **Ai: vận hành.**
- [ ] Thử khôi phục khóa một lần (runbook mục 5, kiểm "giải mã được" trên DB tạm). **Ai: vận hành.**

### 4. Gỡ mặc định `SEPAY_API_KEY` / `SEPAY_WEBHOOK_TOKEN` (BR-SEC-04)
- [x] `core/config.py`: `SEPAY_API_KEY`, `SEPAY_WEBHOOK_TOKEN` không còn mặc định; `JWT_SECRET_KEY` mặc định chỉ chạy ở development/test; ngoài hai môi trường đó thiếu hoặc còn mặc định thì ứng dụng không khởi động; lỗi không in giá trị. Webhook so token bằng `hmac.compare_digest`, ngoài development luôn bắt buộc token. Bằng chứng: `tests/core/test_config_secrets.py` (S10h, chưa commit).
- [x] `docker-compose.prod.yml` bắt buộc ba biến (compose dừng nếu thiếu).
- [ ] Đặt giá trị thật ba biến trên server prod. **Ai: vận hành.**

### 5. Script kiểm tra trước khi lên prod (mục 9)
- [x] `python -m app.scripts.einvoice_precheck` (chỉ đọc): không còn dòng MOCK, cấu hình bắt buộc, head migration, khóa giải mã được. Bằng chứng: `tests/tax/einvoice/test_einvoice_precheck.py` (chạy trên DB tạm, kiểm bằng sự kiện SQL rằng không có câu ghi và PostgreSQL từ chối ghi trong transaction).
- [ ] Chạy trên DB prod, kết quả không có `FAIL`, lưu kết quả vào biên bản phát hành. **Ai: vận hành, ngay trước khi bật.**
- [ ] Trả `DATABASE_URL` prod về tài khoản/mật khẩu riêng (compose gốc còn đặt tài khoản dev; precheck đánh FAIL). **Ai: vận hành.**

### 6. Bộ `sepay_sandbox` xanh trong 7 ngày gần nhất
- [x] 2026-11-23: 5/5 xanh trên sandbox (phiên chính, `tests/tax/einvoice/test_sepay_sandbox.py`). Phiên S10h không có khóa sandbox nên chỉ chạy được ở dạng bỏ qua (5 skipped); không dùng kết quả đó làm bằng chứng.
- [ ] Chạy lại nếu ngày bật prod sau 2026-11-30 (quá 7 ngày). Lệnh: đặt `SEPAY_SANDBOX_TESTS=1`, `SEPAY_SANDBOX_CLIENT_ID`, `SEPAY_SANDBOX_CLIENT_SECRET` trong phiên (không ghi vào file), rồi `MSYS_NO_PATHCONV=1 bash backend/scripts/run_tests.sh tests/tax/einvoice/test_sepay_sandbox.py -q -rs -p no:cacheprovider`. **Ai: dev có khóa sandbox.**

### 7. Runbook `UNKNOWN` và đầu mối SePay
- [x] Runbook: `backend/Docs/M11_SEPAY_RUNBOOK.md` mục 3 (không gửi lại, tra cứu, liên hệ SePay), có lệnh `list-unknown`.
- [ ] Điền đầu mối hỗ trợ SePay vào runbook mục 6 (kênh, tên, thời gian phản hồi). **Ai: chủ dự án.**
- [ ] Lệnh chốt tay chứng từ `UNKNOWN` quá 72 giờ (`einvoice-resolve` của ADR 3.5, O-07): chưa làm, runbook ghi tạm "báo dev". **Ai: dev, lát nhỏ trước khi có khách thật.**

### 8. Luồng giải phóng MST (spec 16 điểm 41b, O-05)
- [x] CLI `admin_cli release-tax-code` có chạy thử, kiểm điều kiện (MST khớp, không còn khóa, không còn hàng đợi hoặc UNKNOWN), audit `EINVOICE_TAX_CODE_RELEASE`. Bằng chứng: `tests/tax/einvoice/test_einvoice_admin_cli.py`.
- [ ] ADR nhỏ riêng cho O-05 (ai được yêu cầu, giấy tờ cần có, ai duyệt). Runbook mục 4 đề xuất `[NHÁP]`. **Ai: chủ dự án chốt.**

## B. Hàng S10h bảng 8.1

- [x] Runbook (xoay khóa, `UNKNOWN`, tạm ngưng từng `suspended_reason`, giải phóng MST, sao lưu khóa).
- [x] Docker compose và env mẫu: `docker-compose.yml`, `docker-compose.prod.yml`, `/.env.example`, `backend/.env.example`. `einvoice-mock` giữ nhưng đóng băng (O-02).
- [x] Script kiểm tra trước khi lên prod.
- [x] Checklist này.
- [x] Kiểm thử hợp đồng sandbox (xem A.6).

## C. Mục ngoài 8.3 nhưng chặn hoặc cần theo dõi

- [ ] Android (đội frontend): màn đăng ký theo `setup_status`, nhãn `POLLING`/`UNKNOWN`, tải PDF/XML, mã lỗi mới (ADR 6.3). Backend không sửa `frontend/`. **Ai: đội Android.**
- [ ] Các câu còn phải hỏi SePay (xem ADR mục 13, cột trạng thái): Q-S01, Q-S02, Q-S03, Q-S04, Q-S05, Q-S06, Q-S07, Q-S08, Q-S09, Q-S15, Q-S16, Q-S17, Q-S18. **Ai: chủ dự án.**
- [ ] Giá trị `EINVOICE_SEPAY_BASE_URL` prod `https://einvoice-api.sepay.vn` xác nhận với SePay khi lấy khóa prod. **Ai: chủ dự án.**
- [ ] Quyết định chờ chủ dự án ở ADR mục 14 (O-01, O-03, O-04, O-05, O-09, O-10 còn lấy theo khuyến nghị). **Ai: chủ dự án.**

# Runbook vận hành hóa đơn điện tử SePay (M11, ADR-M11-0002, lát S10h)

Dành cho người vận hành nền tảng. Không dán khóa, token, `client_secret` vào chat, ticket hay repo. Mọi lệnh dưới đây chạy trong container backend. Gọi tắt:

```bash
PROD="docker compose -f docker-compose.yml -f docker-compose.prod.yml"
$PROD exec backend <lệnh>      # ví dụ: $PROD exec backend python -m app.scripts.einvoice_precheck
```

Liên quan: checklist phát hành `backend/Docs/M11_SEPAY_RELEASE_CHECKLIST.md`, ADR `frontend/doc/adr/adr-m11-0002-sepay-einvoice-provider.md`, biến môi trường mẫu `/.env.example` và `backend/.env.example`.

## 0. Kiểm tra trước khi bật prod (chỉ đọc)

```bash
$PROD exec backend python -m app.scripts.einvoice_precheck
```

Chỉ đọc (một transaction `READ ONLY`), an toàn trên DB prod. Kiểm: `ENVIRONMENT=production`, provider không phải `MOCK`, base URL SePay prod (https, không `sandbox`), khóa chủ và các id khóa, `JWT_SECRET_KEY`/`SEPAY_API_KEY`/`SEPAY_WEBHOOK_TOKEN` không mặc định, `DATABASE_URL` không dùng tài khoản dev, migration ở head, không còn dòng `MOCK`, mọi khóa SePay đã lưu giải mã được. Mã thoát 0 là đạt, 1 là không đạt (cảnh báo `WARN` không làm trượt). Kết quả chỉ có số đếm và tên biến, không có giá trị bí mật.

Bất kỳ dòng `FAIL` nào: dừng, không bật SePay. Dòng MOCK khác 0 thì báo chủ dự án (ADR mục 9.2); không tự xóa.

## 1. Xoay khóa `EINVOICE_SECRET_KEY`

Khóa này mã hóa `client_secret` SePay của mọi cửa hàng (AES-256-GCM). Xoay khi nghi lộ, khi người có quyền rời đi, hoặc định kỳ (đề xuất 12 tháng).

1. Tạo khóa mới trên máy an toàn (không phải máy chạy ứng dụng nếu có thể):
   ```bash
   python -c "import os,base64; print(base64.b64encode(os.urandom(32)).decode())"
   ```
2. **Sao lưu khóa mới vào nơi lưu khóa trước khi dùng** (mục 5). Chưa sao lưu thì chưa đi tiếp.
3. Sửa biến môi trường (file `.env` của server, không commit). Id mới phải khác id cũ, dạng chữ/số/`_.-`, tối đa 20 ký tự:
   ```
   EINVOICE_SECRET_KEYS_OLD=k1:<khóa-cũ-base64>        # giữ cả các khóa cũ khác nếu đang có
   EINVOICE_SECRET_KEY=<khóa-mới-base64>
   EINVOICE_SECRET_KEY_ID=k2
   ```
4. Khởi động lại backend: `$PROD up -d backend`. Ứng dụng phải lên được (nếu không, xem log: lỗi chỉ nêu tên biến).
5. Chạy kiểm tra: `$PROD exec backend python -m app.scripts.einvoice_precheck`. Dòng "Khóa SePay đã xoay hết" sẽ là `WARN` kèm số bản ghi còn khóa cũ.
6. Xoay (mã hóa lại bằng khóa mới, từng lô 200 bản ghi, mỗi lô một commit, ghi một dòng audit `EINVOICE_KEY_ROTATE`):
   ```bash
   $PROD exec backend python -m app.modules.tax.einvoice.admin_cli rotate-keys
   ```
   Lệnh tự lặp tới hết. Chạy lại lần nữa, kết quả phải là `Đã xoay 0 bản ghi`. Nếu báo `KEY_UNUSABLE`: một bản ghi không giải mã được vì thiếu khóa cũ trong `EINVOICE_SECRET_KEYS_OLD`; thêm khóa đó rồi chạy lại (không có gì bị ghi dở).
7. Chạy lại precheck: phải `OK` ở "xoay hết" và "giải mã được".
8. Gỡ khóa cũ khỏi `EINVOICE_SECRET_KEYS_OLD`, khởi động lại backend. **Không gỡ khóa cũ khỏi nơi lưu khóa** cho tới khi mọi bản sao lưu DB cũ hơn bước 6 đã hết hạn lưu: khôi phục một bản sao lưu cũ cần đúng khóa cũ để giải mã.

Gỡ khóa cũ trước khi bước 6 trả 0 thì các cửa hàng còn bản ghi cũ không giải mã được (`SecretError`), worker không gửi được cho họ cho tới khi chủ cửa hàng nhập lại khóa SePay trên app. Dữ liệu hóa đơn không mất.

**Mất hoàn toàn khóa chủ** (không còn khóa nào giải mã được): đặt khóa mới, và mỗi chủ cửa hàng nhập lại `client_id`/`client_secret` trong app (`PUT /tax/einvoices/registration/credentials`). Hàng đợi giữ nguyên. Vì vậy mục 5 là bắt buộc.

## 2. Cửa hàng bị tạm ngưng (`suspended_reason`)

Tạm ngưng nghĩa là SePay báo lỗi mức tài khoản. Chứng từ không mất: dòng `PENDING` được giữ, dòng `POLLING` vẫn được hỏi kết quả, hóa đơn gửi sau sẽ mang ngày gửi (cờ `late_issued`). Cứ 30 phút hệ thống đọc lại tài khoản và tự hết tạm ngưng khi tài khoản `active`, có ngày cơ quan thuế duyệt và còn hạn ngạch. Chủ cửa hàng có thể bấm "Kiểm tra lại" trên app (`POST /tax/einvoices/registration`) để làm ngay.

Xem tình hình (chỉ đếm, không có dữ liệu cá nhân):
```bash
$PROD exec postgres psql -U <user> -d <db> -c "SELECT suspended_reason, count(*) FROM einvoice_provider_configs WHERE suspended_reason IS NOT NULL GROUP BY 1"
```
Lịch sử chuyển trạng thái nằm ở `audit_logs` (`action_type = 'EINVOICE_SUSPEND'`).

| `suspended_reason` | Nguyên nhân | Ai xử lý | Cách xử lý |
|---|---|---|---|
| `BILLING_UNPAID` | Gói SePay của hộ chưa thanh toán | Chủ cửa hàng | Thanh toán trên my.sepay.vn, rồi "Kiểm tra lại" |
| `QUOTA_EXHAUSTED` | Hết hạn ngạch hóa đơn | Chủ cửa hàng | Mua thêm hạn ngạch trên my.sepay.vn, rồi "Kiểm tra lại". Chứng từ đang `POLLING` mà SePay báo hết hạn ngạch được tạo lại bằng dòng outbox mới sau khi tra cứu bản cũ không có |
| `REGISTRATION_INCOMPLETE` | Đăng ký chưa hoàn tất (chữ ký số, nhà cung cấp hạ tầng, tờ khai) | Chủ cửa hàng | Hoàn tất trên my.sepay.vn |
| `NOT_TAX_APPROVED` | Cơ quan thuế chưa duyệt, hoặc ngày hóa đơn trước ngày duyệt | Chủ cửa hàng, SePay | Chờ duyệt, hỏi SePay. Hóa đơn trước ngày duyệt không phát hành được: chúng hiện ở danh sách thiếu |
| `ACCOUNT_NOT_FOUND` | Tài khoản SePay đã chọn không còn | Chủ cửa hàng | Chọn lại tài khoản (`POST /registration` kèm `provider_account_id`) hoặc nhập lại khóa |
| `INVALID_CREDENTIALS` | Khóa bị đổi, bị thu hồi, hoặc chủ cửa hàng vừa xóa khóa | Chủ cửa hàng | Nhập lại `client_id`/`client_secret` trong app |
| `SERIES_EXPIRED` | Sang năm mới, ký hiệu hóa đơn cũ hết hiệu lực và có nhiều lựa chọn | Chủ cửa hàng | Chọn ký hiệu mới (`POST /registration` kèm `invoice_series`) |
| `TAX_CODE_MISMATCH` | MST trên hóa đơn đầu tiên đã phát hành (khối người bán trong XML) khác MST đã đăng ký trong PosTax | Quản trị nền tảng, chủ cửa hàng | Xem mục 2A. Làm mới tài khoản KHÔNG gỡ được; chỉ CLI gỡ |

Chứng từ chờ quá 24 giờ thì cảnh báo `EINVOICE_MISSING` bật cho cửa hàng đó; vận hành liên hệ chủ cửa hàng. Không tự sửa cột `suspended_*` bằng SQL.

### 2A. `TAX_CODE_MISMATCH` (xác minh MST, ADR-M11-0002 5.5)

Sau khi hóa đơn ĐẦU TIÊN của một cửa hàng SePay phát hành, worker tải XML và so MST người bán (thẻ `MST` trong `NBan`, bỏ hậu tố `-xxx`) với MST đã đăng ký. Trạng thái nằm ở `einvoice_provider_configs.config_json -> 'tax_code_check'` (`VERIFIED`, `MISMATCH`, hoặc `PENDING` kèm số lần thử).

- **Lệch rõ ràng:** cửa hàng bị tạm ngưng `TAX_CODE_MISMATCH`, audit `EINVOICE_TAX_CODE_MISMATCH` (MST được che 4 số cuối). Hóa đơn đã phát hành KHÔNG bị hủy (đã là chứng từ pháp lý). App thấy `setup_status = SUSPENDED` và câu hướng dẫn tiếng Việt ở `message`.
- **Không đọc được XML** (lỗi mạng, thiếu thẻ): KHÔNG tạm ngưng; thử lại ở hóa đơn kế tiếp, tối đa 5 lần rồi dừng kèm cảnh báo log "dừng kiểm tra". Tìm trong log: `Chưa đọc được mã số thuế trên XML`. Gặp cảnh báo lần 5: tải XML tay (my.sepay.vn), đối chiếu MST bằng mắt, ghi biên bản; nếu khớp thì coi như đã xác minh; nếu bộ phân tích sai thì báo dev sửa `taxcode_check.parse_seller_tax_code`.

Xử lý khi `TAX_CODE_MISMATCH`:
1. Không gỡ bằng SQL. Liên hệ chủ cửa hàng: hỏi họ dùng khóa API của tài khoản SePay nào và MST của tài khoản đó là gì (xem trên my.sepay.vn, đối chiếu với `stores.tax_code`).
2. **Khóa API nhầm tài khoản** (tài khoản SePay thuộc hộ khác hoặc MST khác): chủ cửa hàng xóa khóa (`DELETE /tax/einvoices/registration/credentials`), nhập khóa đúng; nếu MST đăng ký trong PosTax sai thì quản trị chạy `release-tax-code` (mục 4) rồi cửa hàng đăng ký lại với MST đúng. Hóa đơn đã phát hành dưới MST sai: liên hệ SePay và kế toán (thay thế hoặc hủy theo quy định), không tự xóa.
3. **MST đăng ký đúng, tài khoản đúng, nhưng bộ phân tích đọc sai** (ví dụ XML đổi cấu trúc): tải XML từ my.sepay.vn, xác nhận MST người bán khớp, báo dev sửa bộ phân tích, rồi mới gỡ.
4. Khi đã xử lý xong, gỡ tạm ngưng bằng CLI (có audit, hóa đơn kế tiếp được kiểm lại; lệch lần nữa thì tạm ngưng lại):
```bash
$PROD exec backend python -m app.modules.tax.einvoice.admin_cli clear-tax-code-mismatch \
    --store-id <UUID> --operator "<ten nguoi thuc hien>" --reason "<ly do, it nhat 10 ky tu>"
```
Tìm cửa hàng bị ảnh hưởng (chỉ đếm):
```bash
$PROD exec postgres psql -U <user> -d <db> -c "SELECT count(*) FROM einvoice_provider_configs WHERE suspended_reason = 'TAX_CODE_MISMATCH'"
```
Chú ý: đổi tài khoản SePay (account khác) hoặc `release-tax-code` xóa trạng thái kiểm, nên hóa đơn đầu tiên của tài khoản mới được kiểm lại. Hạ cấp migration `u5e7a9b1d3f5` bị từ chối khi còn cửa hàng `TAX_CODE_MISMATCH`.

## 3. Chứng từ `UNKNOWN` (SePay không xác nhận được kết quả)

`UNKNOWN` nghĩa là chưa biết hóa đơn đã được phát hành hay chưa. **Tuyệt đối không gửi lại** (kể cả bằng cách tạo lại dòng outbox hay sửa SQL): gửi lại có thể phát hành trùng hóa đơn có giá trị pháp lý. Nút "gửi lại" của app trả 409 `EINVOICE_OUTCOME_UNKNOWN` là đúng thiết kế.

1. Hệ thống tự tra cứu theo `reference_code` mỗi 30 phút trong 72 giờ kể từ lúc thành `UNKNOWN`. Thấy `issued` thì tự chuyển `ISSUED`. Phần lớn trường hợp tự hết trong khoảng này.
2. Liệt kê (chỉ đọc):
   ```bash
   $PROD exec backend python -m app.modules.tax.einvoice.admin_cli list-unknown
   ```
   In `reference_code` (dòng outbox), `tracking_code`, tuổi tính bằng giờ.
3. Quá 72 giờ vẫn còn: liên hệ đầu mối hỗ trợ SePay (mục 6), cung cấp `reference_code` và `tracking_code`, hỏi: có hóa đơn với `reference_code` này không và trạng thái là gì. Ghi lại câu trả lời, ngày giờ và người trả lời vào ticket.
4. SePay xác nhận **đã phát hành**: cần chốt chứng từ thành `ISSUED` kèm số hóa đơn thật. **Hiện chưa có lệnh chốt tay** (`einvoice-resolve` của ADR 3.5 chưa làm): báo dev, ghi vào checklist mục còn mở. Tuyệt đối không tự sửa trạng thái bằng SQL.
5. SePay xác nhận **không có hóa đơn**: quyết định gửi lại thuộc quản trị nền tảng (O-07), cũng cần lệnh chốt tay chưa làm. Cho tới lúc đó giữ nguyên `UNKNOWN`. Chủ cửa hàng không tự gửi lại.
6. Chừng nào còn `UNKNOWN`, chứng từ hiện ở danh sách thiếu với lý do `OUTCOME_UNKNOWN`, và MST của cửa hàng không giải phóng được (mục 4).

## 4. Giải phóng MST (O-05, spec 16 điểm 41b)

Một MST chỉ đăng ký cho một cửa hàng (`TAX_CODE_TAKEN`). Khi cửa hàng cũ không còn dùng (bán lại, đăng ký nhầm, đóng cửa) và cửa hàng khác cần MST đó, người vận hành nền tảng giải phóng bằng CLI. Không có API cho chủ cửa hàng.

Trước khi chạy (đề xuất, `[NHÁP]` chờ chủ dự án chốt ở ADR nhỏ riêng): có yêu cầu bằng văn bản của chủ cửa hàng cũ, hoặc giấy tờ chứng minh chủ MST từ bên cần nhận; lưu số ticket để ghi vào `--reason`.

Điều kiện CLI tự kiểm, không đạt thì từ chối và không đổi gì:
- `--tax-code` khớp đúng MST đang đăng ký của cửa hàng (gõ lại để xác nhận);
- cửa hàng không còn khóa SePay đã lưu: chủ cửa hàng xóa khóa trong app (`DELETE .../registration/credentials`) hoặc thêm `--delete-credentials` khi không liên lạc được chủ cửa hàng (khóa bị xóa cùng transaction, ghi audit);
- không còn dòng hàng đợi đang chạy (`PENDING`/`SENDING`/`POLLING`) và không còn dòng `UNKNOWN`: chờ gửi xong hoặc xử lý theo mục 3.

```bash
# 1. Chạy thử (mặc định, không ghi gì): in kế hoạch
$PROD exec backend python -m app.modules.tax.einvoice.admin_cli release-tax-code \
  --store-id <uuid> --tax-code <MST> --operator "<tên bạn>" --reason "<lý do + số ticket, từ 10 ký tự>"
# 2. Thực hiện thật: thêm --apply (và --delete-credentials nếu cần)
$PROD exec backend python -m app.modules.tax.einvoice.admin_cli release-tax-code \
  --store-id <uuid> --tax-code <MST> --operator "<tên bạn>" --reason "<lý do + số ticket>" --apply
```

Kết quả: cấu hình hóa đơn của cửa hàng về `registration_status = NONE`, xóa MST, ngày đăng ký, `issuing_since`, tài khoản/mẫu/ký hiệu SePay đã chọn, trạng thái tạm ngưng. Hóa đơn đã `ISSUED` giữ nguyên làm lịch sử. Một dòng `audit_logs` (`EINVOICE_TAX_CODE_RELEASE`, `user_id` rỗng) ghi người thực hiện, lý do, MST che (4 số cuối). Cửa hàng mới sau đó nhập khóa SePay của mình như bình thường; hệ thống kiểm `TAX_CODE_TAKEN` và `EINVOICE_PROVIDER_ACCOUNT_TAKEN`.

## 5. Sao lưu khóa tách khỏi sao lưu DB

Mất khóa thì mọi cửa hàng phải nhập lại khóa SePay (R13); lộ khóa cùng với bản sao lưu DB thì mọi `client_secret` đọc được (R3). Vì vậy:
- Nơi lưu khóa **khác** nơi lưu bản sao lưu DB (khác thư mục, khác tài khoản/ổ đĩa, khác quyền truy cập). Không để khóa trong cùng gói sao lưu với `pg_dump`, không để trong repo, không để trong ảnh Docker.
- Ít nhất hai bản ở hai nơi vật lý/tài khoản khác nhau (ví dụ trình quản lý mật khẩu của tổ chức và một bản in niêm phong), chỉ 2 người vận hành được truy cập.
- Ghi kèm: id khóa (`k1`, `k2`...), ngày tạo, ngày thay. Giữ mọi khóa cũ cho tới khi bản sao lưu DB cũ nhất còn dùng đã hết hạn.
- RPO của khóa bằng RPO của DB (ADR mục 11): khóa mới được sao lưu **trước** khi dùng (mục 1, bước 2).
- Mỗi quý thử khôi phục: lấy bản sao lưu DB gần nhất vào DB tạm, đặt khóa lấy từ nơi lưu khóa, chạy `einvoice_precheck` trên DB tạm: dòng "giải mã được" phải `OK`.
- Backup khóa không bao giờ được dán vào log, chat, ticket hay email.

## 6. Cấu hình, môi trường và liên hệ

- Biến môi trường: xem `/.env.example` (compose) và `backend/.env.example`. Không ghi khóa thật vào repo.
- **Production cấm `EINVOICE_PROVIDER=MOCK`**: ứng dụng không khởi động. Prod chỉ `NONE` hoặc `SEPAY`; với `SEPAY` bắt buộc `EINVOICE_SECRET_KEY` (không phải khóa dev). URL SePay để trống hoặc dùng sandbox đều được (đồ án chạy hóa đơn với sandbox); nếu đặt thì phải là https.
- `JWT_SECRET_KEY`, `SEPAY_API_KEY`, `SEPAY_WEBHOOK_TOKEN` bắt buộc ở mọi môi trường khác `development`/`test`, thiếu hoặc còn mặc định thì ứng dụng không khởi động (BR-SEC-04).
- `einvoice-mock` đóng băng (O-02): chỉ dùng demo offline (`--profile demo`) và kịch bản 8A.7 trong CI. Không thêm tính năng; xóa sau một bản phát hành khi demo chạy được trên sandbox.
- Đầu mối hỗ trợ SePay: **chưa có, chủ dự án cần điền** (kênh, tên người, thời gian phản hồi) trước khi bật prod: `____________________`.

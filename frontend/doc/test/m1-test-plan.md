# M1 Test plan: cửa hàng, xác thực, nhân sự, sổ quỹ

Nguồn: `PROJECT_MODULES_ROADMAP.md` mục 6.1 (M1-R1..R10, API, mục 7, mục 10), `SYSTEM_SPECIFICATION.md` mục 2 (BR-CASH-01..06, BR-SEC-01..07, BR-SUB-01).
Môi trường: backend `localhost:8002` (API hộp đen bằng curl), emulator `emulator-5554` (UI).
Dữ liệu: cửa hàng A (`qa-test-20261027 Cua hang A`), cửa hàng B (cách ly). Xem `QA-DATA-LOG.md`.

## Ghi chú về đặc tả và implementation (mâu thuẫn cần ghi)

- Roadmap mục 6.1 ghi request là camelCase (`storeName`, `adminName`), nhưng backend chỉ nhận snake_case (`store_name`, `admin_name`). Với camelCase API trả `VALIDATION_FAILED` `admin_name` required. Cần xác định client nào đang dùng. Ghi là điểm lệch tài liệu.
- Roadmap M1-R4 yêu cầu `username` khi tạo nhân viên. Backend `UserCreateRequest` có `username` bắt buộc, đúng.
- Roadmap mục 6.1 mục 4 đặt username unique theo cửa hàng; kiểm bằng TC cùng username ở hai cửa hàng.

## Bảng BR/AC → TC

| BR/AC | Nội dung | TC |
|---|---|---|
| M1-R1, AC1 | Đăng ký tạo Store, ADMIN, tiền mặt mặc định, TRIAL; email trùng bị từ chối | TC-M1-AUTH-01, TC-M1-AUTH-02, TC-M1-AUTH-03, TC-M1-AUTH-04 |
| M1-R2, BR-SEC-03 | Mật khẩu ≥ 8 ký tự gồm chữ hoa, thường, số | TC-M1-AUTH-05, TC-M1-AUTH-06, TC-M1-AUTH-07 |
| M1-R3 | Đăng nhập sai nhiều lần → khóa tạm | TC-M1-LCK-01, TC-M1-LCK-02 (mở khóa sau 15 phút: BLOCKED nếu chưa đợi) |
| M1-R4, AC2 | ADMIN tạo nhân viên, mustChangePassword, trùng email/username | TC-M1-USR-01..05 |
| M1-R5, AC3 | Khóa user → token cũ bị từ chối | TC-M1-USR-07, TC-M1-USR-08 |
| M1-R6, AC2 | Buộc đổi mật khẩu | TC-M1-USR-06 |
| M1-R4 (ADMIN không bị khóa/xóa/hạ) | STAFF_PROTECTED | TC-M1-USR-09..11 |
| M1-R9, AC7 | Điều chỉnh quỹ | TC-M1-ACC-06, TC-M1-ACC-07 |
| M1-R8 | Trùng tài khoản ngân hàng | TC-M1-ACC-04 |
| M1-R10, AC9 | Chuyển quỹ | TC-M1-ACC-08..10 |
| AC5 | Ma trận quyền STAFF/MANAGER/ADMIN trên `/accounts` | TC-M1-PERM-01..05 |
| AC6, I-05 | Tiền mặt đầu kỳ tạo dòng OPENING; Σ sổ cái = số dư | TC-M1-ACC-02, TC-M1-ACC-11 |
| AC8 | Đóng tài khoản còn số dư → ACCOUNT_NOT_EMPTY | TC-M1-ACC-05 |
| AC10, BR-SEC (cách ly) | Id cửa hàng khác → NOT_FOUND | TC-M1-ISO-01..03 |
| M1-R5 | Đổi mật khẩu thu hồi token cũ | TC-M1-AUTH-08 |
| Mục 7-6, BR-SUB-01 | Gói hết hạn → SUBSCRIPTION_READ_ONLY | BLOCKED (cần thuê bao hết hạn, chưa có cách tạo trên backend QA) |
| UI-01, UI-09 | Thuê bao hết hạn, mất mạng | UI-NET: thực hiện bằng svc wifi/data trên emulator; xem báo cáo |

## Kỹ thuật → TC

- **Phân vùng tương đương:** mật khẩu hợp lệ / thiếu chữ hoa / thiếu chữ thường / thiếu số / thiếu độ dài; email hợp lệ / trùng / sai định dạng; vai trò MANAGER / STAFF / ADMIN.
- **Biên:** mật khẩu 7 và 8 ký tự; lần sai thứ 4 và 5; số dư điều chỉnh bằng 0 chênh lệch; chuyển 0 đồng và 1 đồng; `fee_rate` 0 và 1.
- **Bảng quyết định (quyền × trạng thái):** (vai trò) × (đã đổi mật khẩu?) → kết quả trên `/accounts` GET/POST.
- **Chuyển trạng thái:** user `ACTIVE → LOCKED → ACTIVE` (unlock); `ACTIVE → deleted`; tài khoản `ACTIVE → CLOSED` chỉ khi số dư 0.
- **Ma trận phân quyền:** ADMIN/MANAGER/STAFF × GET /accounts, POST /accounts, POST /accounts/transfer, PATCH /store.
- **Đoán lỗi:** trùng email, trùng username trong cùng và khác cửa hàng, token giả, không có token, ADMIN tự khóa mình, hạ vai trò ADMIN.
- **Đối chiếu tiền (I-05):** sau mỗi thao tác quỹ, số dư = tổng các dòng sổ cái.
- **Hộp trắng:** đọc `backend/app/modules/auth/service.py`, `users/service.py`, `accounts/service.py` để liệt kê nhánh lockout (failed count, lockedUntil), nhánh STAFF_PROTECTED, nhánh `ACCOUNT_NOT_EMPTY`. Ghi số nhánh đã phủ trong báo cáo.

## Vai trò kiểm tra

ADMIN (chủ), MANAGER (`qa-test-20261027-mgr`), STAFF (`qa-test-20261027-stf`), STAFF thứ hai dùng cho khóa (`qa-test-20261027-lck`). Mật khẩu không ghi trong tài liệu này.

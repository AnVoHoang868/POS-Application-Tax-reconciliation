# M1 — Kết quả đọc mã và xử lý quan sát (2026-10-27)

Phạm vi: các quan sát còn mở trong `REPORT-M1-20261027.md`. Không chạy lại TC API/UI của M1.

## 1. Đã sửa

| Mã | Quan sát ban đầu | Xử lý | Kiểm chứng |
|---|---|---|---|
| OBS-UI-02 | STAFF thấy "Hồ sơ Cửa hàng" trong menu | `frontend/app/src/main/java/com/pos/tax/reconciliation/ui/feature/more/MoreMenuScreen.kt`: mục này nay nằm dưới `AppFeature.STAFF_MANAGEMENT.isVisibleFor(permissions)` (cờ `user.manage`), cùng điều kiện với "Nhân viên" | `assembleDebug` xanh; `testDebugUnitTest` 564 test, 0 lỗi. Trên emulator: STAFF không còn mục nào trong nhóm "QUẢN TRỊ & CỬA HÀNG"; ADMIN vẫn thấy "Nhân viên", "Tài khoản & Sổ quỹ", "Hồ sơ Cửa hàng" |

## 2. Bỏ qua theo chỉ đạo

| Mã | Lý do |
|---|---|
| OBS-UI-01 | Màn Tổng quan hiện số liệu mock, không cần xử lý |

## 3. Đọc mã, xác minh

| Mã | Kết luận | Vị trí | Mức đề xuất |
|---|---|---|---|
| OBS-CODE-01 | **Xác nhận.** Tra trùng `id` của chuyển quỹ và điều chỉnh không lọc theo `store_id`. Khi `id` đã dùng ở cửa hàng khác, server trả 409 `DUPLICATE_REQUEST`, nên lộ việc `id` tồn tại. Ở `transfer`, truy vấn `existing` không lọc cửa hàng. Ở `adjust`, truy vấn `prev` không lọc cửa hàng. | `backend/app/modules/accounts/service.py` dòng 167–168 (adjust), 198–200 (transfer) | MEDIUM (rò rỉ tồn tại `id` giữa các cửa hàng; `id` là UUIDv7 nên khó đoán, nhưng vẫn vi phạm BR-SEC-02) |
| OBS-API-01 | **Xác nhận, là đánh đổi thiết kế.** Khi email đang bị khóa tạm, đăng nhập trả 403 `AUTH_ACCOUNT_LOCKED` kèm `locked_until`. Email không tồn tại hoặc sai mật khẩu trả 401 `AUTH_INVALID_CREDENTIALS`. Như vậy trong 15 phút khóa, phản hồi lộ email có tồn tại. | `backend/app/modules/auth/service.py` dòng 114–117 | LOW–MEDIUM. Đặc tả roadmap 5 ghi "không tiết lộ cái nào sai", nên cần chủ dự án quyết định: giữ 403 (có hướng dẫn cho người dùng hợp lệ) hay trả 401 thống nhất |
| OBS-CODE-02 | **Xác nhận, lệch mã lỗi.** Chuyển tới tài khoản `INACTIVE` trả `ACCOUNT_CLOSED` (422) với thông báo "không hoạt động". Đặc tả chỉ định nghĩa `ACCOUNT_CLOSED` cho tài khoản đã đóng. | `backend/app/modules/accounts/service.py` dòng 214–216 | LOW. Cần chủ dự án chốt có mã riêng hay không |

## 4. Quan sát mới (không nằm trong danh sách cũ)

| Mã | Mô tả | Nguồn |
|---|---|---|
| OBS-UI-03 | Mục "Kết nối máy in nhiệt Bluetooth / USB OTG" vẫn hiện trong menu "HỆ THỐNG & CÀI ĐẶT" (cả ADMIN và STAFF). Đặc tả F3 (AGENT_FRONTEND, roadmap 3.3) yêu cầu xóa phần cứng máy in và `HardwareModule`; BR đã bỏ in nhiệt ở V1 (SYSTEM_SPECIFICATION 1.3). | Ảnh chụp menu trên emulator |

## 5. Dữ liệu test phát sinh trong lượt này

Để kiểm chứng OBS-UI-02, tạo thêm trên `postax_db` một cửa hàng `qa-menu-<ngày>` có ADMIN, và một STAFF đã đổi mật khẩu. Mật khẩu không ghi trong tài liệu này. Không cần dọn theo chỉ đạo.

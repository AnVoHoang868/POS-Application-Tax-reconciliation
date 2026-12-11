# PosTax — hướng dẫn cho Claude Code

POS bán hàng di động cho hộ kinh doanh Việt Nam: bán hàng, đối soát SePay/VietQR, kê khai thuế Mẫu 01/CNKD
(Nghị định 141/2026/NĐ-CP, Thông tư 50/2026/TT-BTC). Backend FastAPI + Android Jetpack Compose. Người dùng là dev
đang vừa học nghiệp vụ bán lẻ/thuế vừa xây dựng, nên giải thích nghiệp vụ ngắn gọn khi nó quyết định cách code.

## Phạm vi
- Được sửa cả backend (`backend/`) lẫn Android (`frontend/`) khi người dùng yêu cầu. Khi backend đổi hợp đồng API,
  cập nhật luôn phần Android tương ứng (endpoint, DTO, mã lỗi) và nói rõ đã sửa file nào.
- `frontend/doc/agent/` là tài liệu đặc tả dùng chung: sửa khi hợp đồng thay đổi, nhớ ghi rõ trong câu trả lời.

## An toàn
- **Không tự `git commit` / `git push`.** Chỉ làm khi được yêu cầu bằng câu rõ ràng ("commit code này").
- Không `rm -rf` thư mục ngoài repo này (máy có dự án Kinden chạy chung Docker).
- Không ghi token, số tài khoản, số điện thoại ra log.

## Môi trường & lệnh
| Việc | Lệnh / vị trí |
|---|---|
| Backend API | FastAPI, port 8002, code `backend/app/` |
| Database | PostgreSQL port 5433, db `postax_db`; migration Alembic trong `backend/migrations/versions/` |
| Virtualenv | `/home/anvo/POSTAX/.venv` |
| Chạy test backend | `cd backend && /home/anvo/POSTAX/.venv/bin/pytest -q tests/<module>` (`make test` chạy toàn bộ) |
| Docker | `make up` / `make stop` / `make logs` (xem `dev.sh`) |
| Android | `frontend/`, build bằng `./gradlew` (`:app:installDebug`, test `:app:testDebugUnitTest`), điện thoại thật qua adb |
| AI (M13) | code trong `AgenticResearch/`, tài liệu trong `backend/Docs/` |

Test `test_upload_avatar` fail sẵn vì thư mục `backend/media/` không có quyền ghi; không phải lỗi của thay đổi mới.

## Tài liệu nguồn (đọc đúng mục, không đọc cả file)
- Đặc tả module, API, nghiệm thu: `frontend/doc/agent/PROJECT_MODULES_ROADMAP.md` (mục 6.x của module đang làm)
- Quy tắc nghiệp vụ `BR-*`, envelope, mã lỗi: `frontend/doc/agent/SYSTEM_SPECIFICATION.md`
- Bảng, bất biến `I-*`: `frontend/doc/agent/DATABASE_SPECIFICATION.md`
- Android: `frontend/doc/agent/AGENT_FRONTEND.md` (mục 2 quy tắc bất di bất dịch, 3 kiến trúc, 8 mạng)
- Kế hoạch từng module đã làm: `backend/Docs/M*_IMPLEMENTATION_PLAN.md`

## Quy ước chung
- Tiếng Việt cho chuỗi UI, thông báo lỗi, prompt LLM; **tiếng Anh cho comment, docstring, ghi chú trong code** và tên biến/hàm.
- Mọi phản hồi API bọc envelope `{success, data, message, error{code, details}, request_id}`; lỗi nghiệp vụ ném `AppError(code, message, status)` với mã trong danh mục SYSTEM_SPECIFICATION.
- Tiền là số nguyên VNĐ, số lượng thập phân 3 chữ số, thời gian UTC lưu, giờ Việt Nam hiển thị.
- Chống lặp: chứng từ mang `id` UUIDv7 do máy khách sinh; cùng id cùng nội dung trả kết quả cũ.
- Quyền theo cờ (`sale.create`, `product.write`...), không theo tên vai trò.
- Chỗ quyết định tạm ghi `[NHÁP]`; kế hoạch module có bảng quyết định `D-Mx-nn`.

## Skill của dự án (`.claude/skills/`)
- `backend-module`: thêm/sửa endpoint FastAPI theo mẫu controller/service/schemas + test.
- `module-plan`: viết kế hoạch triển khai module (user story, tiêu chí nghiệm thu, ví dụ số).

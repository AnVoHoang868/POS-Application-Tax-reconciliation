---
name: backend-module
description: Thêm hoặc sửa endpoint FastAPI trong backend PosTax (controller/service/schemas, AppError, audit, test). Dùng khi làm API, migration Alembic, hoặc test pytest cho một module backend.
---

# Backend module PosTax

Mỗi module nằm ở `backend/app/modules/<tên>/` với đúng 3 file: `schemas.py` (Pydantic), `service.py` (class
`XService` toàn `@staticmethod async`, nhận `db: AsyncSession` đầu tiên), `controller.py` (`router = APIRouter(prefix, tags)`).
Router đăng ký trong `backend/app/server.py`. Trước khi viết, đọc mục 6.x của module trong
`frontend/doc/agent/PROJECT_MODULES_ROADMAP.md` và kế hoạch `backend/Docs/M*_IMPLEMENTATION_PLAN.md` nếu có.

## Mẫu cần theo (xem `modules/auth/` làm ví dụ ngắn nhất)
- Lỗi nghiệp vụ: `raise AppError("MA_LOI", "Thông báo tiếng Việt", status, details)`; mã lỗi lấy từ danh mục
  SYSTEM_SPECIFICATION mục 5, không bịa mã mới nếu đã có mã gần nghĩa.
- Quyền: dependency `require_permission("flag")` / `CurrentUser` trong `app/dependencies/auth.py`.
- Thao tác ghi: một transaction, `audit(db, store_id=, user_id=, module=, action=, entity=, entity_id=, summary=)`
  trước `await db.commit()`.
- Mọi truy vấn lọc theo `store_id` của người dùng và `deleted_at IS NULL`.
- Thời gian: `datetime.now(timezone.utc)`; tiền `int`; id `new_uuid7()`.
- Chống lặp cho chứng từ: xem `compute_request_hash` trong `modules/pos/` hoặc `modules/import_receipts/`.
- Phân trang cursor: `encode_cursor/decode_cursor/clamp_limit` trong `app/core/`.
- Model mới hoặc cột mới: thêm vào `app/db/models/` **và** migration trong `backend/migrations/versions/`
  (tên file `<rev>_m<N>_<mô tả>.py`, down_revision là head hiện tại).

## Test
- Đặt ở `backend/tests/<module>/test_*.py`; dùng `register_store`, `login`, `create_staff` từ `tests/helpers.py`.
- `client.json()` đã bóc envelope: thành công trả `data`, lỗi trả `{"detail","code","details"}`.
- Chạy: `cd backend && /home/anvo/POSTAX/.venv/bin/pytest -q tests/<module>`. Một test mỗi nhánh nghiệp vụ, không test
  từng dòng.

## Khi xong
Nếu endpoint mới thay đổi hợp đồng API, nói rõ phần Android cần sửa (DTO, ApiService) thay vì sửa ngầm.

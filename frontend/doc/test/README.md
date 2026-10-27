# Tài liệu kiểm thử (frontend/doc/test)

Chỉ mục các báo cáo, test plan và script của đợt QA ngày 2026-10-27 (M1 đến M4). Đọc theo thứ tự bên dưới. Kỳ vọng của mọi test lấy từ đặc tả trong `frontend/doc/agent/` (SYSTEM_SPECIFICATION > DATABASE_SPECIFICATION > PROJECT_MODULES_ROADMAP > AGENT_FRONTEND), không lấy từ hành vi của code.

## 1. Báo cáo theo module

| Module | Test plan | Báo cáo | Kết luận |
|---|---|---|---|
| M1 (xác thực, nhân sự, sổ quỹ) | [m1-test-plan.md](m1-test-plan.md) | [REPORT-M1](REPORT-M1-20261027.md), [CODE-FINDINGS](M1-CODE-FINDINGS-20261027.md), [COVERAGE](M1-COVERAGE-20261027.md) | Đóng theo chỉ đạo, còn nợ kiểm thử (LCK-02, UI-01, UI-09) |
| M2 (sản phẩm, combo, lô, sổ kho) | [m2-test-plan.md](m2-test-plan.md) | [REPORT-M2-RERUN](REPORT-M2-RERUN-20261027.md) | Chưa đạt trước khi sửa race; race B-02 đã sửa bằng migration `h2c4e6a8b0d1`, chưa QA chạy lại |
| M3 (nhà cung cấp, nhập kho) | [m3-test-plan.md](m3-test-plan.md) | [REPORT-M3](REPORT-M3-20261027.md) | Gần đạt; giá vốn M3-B01 đã sửa, chưa QA chạy lại |
| M4 (khách hàng, voucher, điểm) | [m4-test-plan.md](m4-test-plan.md) | [REPORT-M4](REPORT-M4-20261027.md) | Chưa đủ dữ liệu; M4-BUG-01 và M4-BUG-02 đã xử lý, M4-BUG-03 còn |
| M2 (thủ công, bản cũ) | — | [M2_MANUAL_TEST.md](M2_MANUAL_TEST.md) | Kịch bản thủ công có từ trước |

Dữ liệu test đã tạo trong `postax_db` (cửa hàng `qa-test-*`, `qa-menu-*`): xem [QA-DATA-LOG.md](QA-DATA-LOG.md). Danh sách sản phẩm trùng đã xóa mềm để áp migration: [qa-soft-deleted-duplicates-20261027.txt](qa-soft-deleted-duplicates-20261027.txt).

## 2. Script và bằng chứng

- `api/m1` .. `api/m4`: script API (curl, python), `invariants.sql` (kiểm bất biến tồn, sổ cái, nợ, điểm, voucher), kết quả chạy `results_*.txt`.
- `screenshots/`: ảnh chụp emulator theo module. **Không đưa vào git** (khoảng 34 MB, xem `.gitignore`); thư mục này chỉ có trên máy đã chạy QA.
- Test tự động do QA thêm: `backend/tests/products/test_m2_*.py`, `backend/tests/import_receipts/test_qa_m3_gaps.py`, `test_m3_average_cost_formula.py`, `backend/tests/vouchers/test_qa_m4_gaps.py`, `backend/tests/customers/test_customers_concurrent_create.py`, `frontend/app/src/test/.../CatalogRepositoryImplBarcodeTest.kt`.

## 3. Cách chạy lại

Backend (trong container `postax-backend`, DB test `postax_test`, KHÔNG dùng `postax_db`):

```bash
docker exec -e DATABASE_URL="postgresql+asyncpg://postax_user:postax_password@postgres:5432/postax_test" postax-backend python -m pytest -p no:cacheprovider -q
```

Độ phủ (tracer mặc định làm Python crash với asyncpg trên 3.14, nên dùng `sysmon` và chạy từng file):

```bash
docker exec -e COVERAGE_CORE=sysmon -e DATABASE_URL=... postax-backend python -m pytest -p no:cacheprovider -q <file> --cov=app --cov-branch --cov-append --cov-report=
docker exec postax-backend python -m coverage report --include="app/modules/products/*" -m
```

Android (đặt TEMP không có tên ngắn DOS, nếu không Gradle lỗi `Unable to establish loopback connection`):

```bash
cd frontend
TEMP='C:\gtmp' TMP='C:\gtmp' JAVA_HOME="/c/Program Files/Android/Android Studio/jbr" ./gradlew assembleDebug testDebugUnitTest
```

Emulator `Medium_Phone`: `adb reverse tcp:8002 tcp:8002` để app gọi backend `localhost:8002`. Trên Git Bash đặt `MSYS_NO_PATHCONV=1` khi dùng đường dẫn `/sdcard`.

Đã thêm test DB tạo từ model (`create_all`), nên khi đổi chỉ mục trong model phải tạo lại `postax_test` (`DROP DATABASE` rồi `CREATE DATABASE`).

## 4. Migration `h2c4e6a8b0d1` (SKU và barcode không phân biệt hoa thường)

Trước khi `alembic upgrade head` trên DB có dữ liệu, chạy kiểm tra chỉ đọc:

```bash
docker exec postax-backend python check_product_code_duplicates.py
```

Mã thoát 0 thì migrate được; mã thoát 1 thì liệt kê nhóm trùng, phải đổi mã hoặc xóa mềm bản thừa trước. Migration tự dừng và không đổi gì nếu còn trùng.

## 5. Agent QA và các agent khác

Định nghĩa nằm ở `.claude/agents/` (qa, devops, security, code-reviewer, dev-frontend, dev-backend, ba, architect, ui-designer). `qa.md` quy định kỹ thuật hộp đen và hộp trắng, ngưỡng độ phủ (nhánh ≥ 90% cho tiền, tồn, giá vốn, quyền; dòng ≥ 80%) và quy tắc: không sửa mã nghiệp vụ, không skip test đỏ. Agent chỉ được nạp khi khởi động lại Claude Code.

## 6. Việc còn mở

- M1: LCK-02 (mốc 15 phút), UI-01 (thuê bao hết hạn), UI-09 (mất mạng), độ phủ `dependencies/auth.py` (85%).
- M2: QA chạy lại sau migration; UI-19 (camera), UI-20, UI-21; hạn mức gói; lỗi tự sinh SKU song song (xfail trong `test_m2_decisions_20261027.py`).
- M3: O1 (camelCase trong đặc tả), O3 (hủy phiếu hàng không theo lô), O7 (mã lỗi thiếu trong đặc tả); QA chạy lại sau sửa giá vốn.
- M4: M4-BUG-03 (tìm không dấu), UI-M4-19/24.
- Chung: mutation test (`mutmut`) và JaCoCo Android chưa có.
- M5, M6, M7, M8: chưa chạy QA.

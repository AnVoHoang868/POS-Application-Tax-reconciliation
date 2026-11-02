---
name: module-plan
description: Viết hoặc cập nhật kế hoạch triển khai một module PosTax (M1..M13) trong backend/Docs. Dùng khi người dùng xin plan, roadmap, đặc tả, hoặc user story cho một module.
---

# Kế hoạch triển khai module

Đầu ra là `backend/Docs/M<N>_IMPLEMENTATION_PLAN.md`, tiếng Việt, theo đúng khung của
`backend/Docs/M3_IMPLEMENTATION_PLAN.md` (bản mẫu tốt nhất hiện có). Đọc mục 6.<N> của
`frontend/doc/agent/PROJECT_MODULES_ROADMAP.md`, các `BR-*` liên quan trong SYSTEM_SPECIFICATION và bảng liên quan trong
DATABASE_SPECIFICATION trước khi viết; chỗ plan khác spec phải ghi lý do ở mục 0.

## Khung bắt buộc
0. Bảng thông tin (phiên bản, ngày, trạng thái) + **Quyết định đã chốt** `D-M<N>-nn` với lý do.
1. **User story nghiệp vụ**: mỗi story theo dạng "Là <chủ cửa hàng / nhân viên>, tôi muốn <việc> để <lợi ích>",
   kèm **tiêu chí nghiệm thu** đo được và **một ví dụ bằng số** (tiền VNĐ, số lượng, ngày) chạy xuyên suốt.
   Người dùng đang học nghiệp vụ: giải thích thuật ngữ bán lẻ/thuế ở lần đầu xuất hiện, một câu.
2. Dữ liệu: bảng/cột mới, bất biến `I-*` phải giữ, migration.
3. API: bảng endpoint, quyền, mã lỗi (chỉ mã có trong danh mục hoặc đề xuất mã mới ở mục riêng).
4. Luồng xử lý ghi theo 6 bước của ROADMAP 4.2.
5. Màn hình Android: danh sách màn, trạng thái, cờ quyền ẩn/hiện.
6. Test: danh sách test backend theo nhánh nghiệp vụ, test tay Android.
7. Việc còn mở `[NHÁP]` và chỗ cần sửa lại spec.

## Cách viết
- Bảng hơn văn xuôi; mỗi quyết định một dòng có lý do.
- Không chép lại spec; trích mã (`BR-POS-03`, `I-05`) và nói plan làm gì với nó.
- Khi cập nhật plan đã có: tăng phiên bản, ghi "Thay đổi bản x.y" trong bảng đầu, không viết lại toàn bộ.

# PHÂN TÍCH NGHIỆP VỤ — ĐA CỬA HÀNG (MULTI-STORE)
## Hệ Thống PosTax

| Mục | Giá trị |
|---|---|
| Ngày | 2026-10-12 |
| Trạng thái | **Bản phân tích** (chưa phải kế hoạch triển khai). Dùng để chốt mô hình trước khi lập kế hoạch từng giai đoạn |
| Nguồn | 3 phân tích độc lập: (1) spec trong `frontend/doc/agent/`, (2) mã nguồn backend + app Kotlin, (3) pháp lý thuế hộ kinh doanh + cách các POS Việt Nam làm chi nhánh. Các lỗ hổng bảo mật (mục 4.1) và hai điểm pháp lý then chốt (mục 6.2, 6.3) đã được kiểm chứng lại |
| Căn cứ | SYSTEM_SPECIFICATION (D5–D8, D6, mục 4.2, BR-SEC-01/02), DATABASE_SPECIFICATION, PROJECT_MODULES_ROADMAP (M1–M13), AGENT_FRONTEND, M2/M3_IMPLEMENTATION_PLAN; NĐ 168/2025, NĐ 68/2026, NĐ 141/2026, TT 18/2026, TT 50/2026 (mục 6, 10) |

> ⚠️ Phần pháp lý là kết quả tra cứu, **không phải tư vấn pháp lý**. Trước khi làm mẫu tờ khai và hóa đơn, cần đối chiếu văn bản gốc trên Công báo và hỏi kế toán / cơ quan thuế (mục 6.7).

---

## 0. Tóm tắt — đọc phần này trước

1. **Pháp luật đã quyết định mô hình.**
   - Một người chỉ được đăng ký **một hộ kinh doanh** trên toàn quốc.
   - Hộ đó được kinh doanh ở **nhiều địa điểm** (cửa hàng).
   - Mọi cửa hàng dùng **chung một mã số thuế**, chính là số định danh cá nhân của chủ hộ.
   - Hộ khai thuế **gộp trên một hồ sơ** tại cơ quan thuế quản lý trụ sở, nhưng **nộp thuế theo từng địa điểm**.
   - Ngưỡng **1 tỷ đồng/năm** tính trên **tổng doanh thu cả hộ**, không tính riêng từng cửa hàng.
2. **Vì vậy, cách "mỗi cửa hàng một bộ sổ thuế riêng" là sai** khi các cửa hàng cùng một chủ. Ví dụ: cửa hàng A doanh thu 700 triệu, cửa hàng B 500 triệu, tổng 1,2 tỷ. Hộ phải nộp GTGT khoảng 12 triệu và TNCN khoảng 1 triệu, trong khi mô hình tách riêng sẽ báo cả hai cửa hàng "dưới ngưỡng, miễn thuế".
3. **Khuyến nghị: mô hình 2 tầng.**
   - Tầng 1: **Hộ kinh doanh**, là đơn vị thuế, tương ứng bảng `stores` hiện tại.
   - Tầng 2: **Cửa hàng (địa điểm kinh doanh)**, là bảng mới, nằm dưới hộ.
   - Cộng thêm khả năng **một tài khoản vào được nhiều hộ**, cho trường hợp vợ và chồng mỗi người một hộ, hoặc một kế toán dịch vụ làm cho nhiều hộ.
4. **Phải vá 5 lỗ hổng bảo mật đang có sẵn trước** (giai đoạn 0, mục 4.1), dù có làm đa cửa hàng hay không.
5. **Nên làm nền "cửa hàng" trước M5 (bán hàng).** Mọi hóa đơn, thanh toán, biến động kho của M5 phải gắn với cửa hàng ngay từ đầu; làm sau sẽ phải sửa lại cả M5.
6. **Phát hiện phụ quan trọng: căn cứ thuế của dự án cần cập nhật.**
   - Thông tư 40/2021 **đã bị Thông tư 18/2026 thay thế** từ 05/03/2026.
   - Mẫu tờ khai đổi theo TT 50/2026 và TT 89/2026.
   - Hóa đơn theo NĐ 254/2026.
   - Spec còn nhắc TT 40/2021 ở 1 chỗ (`SYSTEM_SPECIFICATION.md`), và mô tả trong `backend/app/server.py` cũng vậy.

---

## 1. Hiện trạng: hệ thống đang giả định "một người – một cửa hàng"

### 1.1. Spec nói gì
| Quy định | Nội dung | Vị trí |
|---|---|---|
| **D6** | "1 cửa hàng = 1 kho = 1 bộ sổ. Chưa có chi nhánh (mọi bảng vẫn có `storeId` để mở rộng)" | SYSTEM_SPEC mục 0 |
| **Mục 4.2** | "Một người dùng thuộc đúng một cửa hàng." | SYSTEM_SPEC 4.2 |
| **BR-SEC-01** | "`storeId` chỉ lấy từ token, không bao giờ từ nội dung gửi lên" | SYSTEM_SPEC 2.11 |
| **BR-SEC-02** | Mọi truy vấn lọc theo `storeId`; truy cập chéo cửa hàng trả `404` | SYSTEM_SPEC 2.11 |
| Ngoài phạm vi | "kho nhiều chi nhánh"; M1 "Không làm: … nhiều chi nhánh (D6)" | SYSTEM_SPEC 1.3; ROADMAP M1 |
| Thuế theo cửa hàng | `Store.taxCode`, `taxFilingPeriod`; tờ khai `TaxData` duy nhất theo `(storeId, kỳ, phiên bản)` | DATABASE_SPEC; ROADMAP M11 |
| Thuê bao theo cửa hàng | BR-SUB-01 "Mỗi cửa hàng luôn có đúng một thuê bao hiện hành" | SYSTEM_SPEC 2.10 |
| Tài khoản ngân hàng | BR-PAY-02 "số tài khoản … duy nhất toàn hệ thống (để webhook xác định đúng cửa hàng)" | SYSTEM_SPEC 2.2 |

### 1.2. Mã nguồn đang làm gì
- `users.store_id` là **một cột bắt buộc** (`app/db/models/user.py:32`), nên quan hệ là **nhiều user : 1 cửa hàng**. Một người không thể thuộc hai cửa hàng.
- Vai trò (`users.role`) và cờ quyền (`users.permissions`) **gắn trên user**, không theo cửa hàng.
- Token chứa `sub, store_id, role, username`, nhưng `get_current_user` **chỉ đọc `sub`** rồi lấy cửa hàng từ `users.store_id` (`app/dependencies/auth.py`). Hiện vẫn an toàn vì một user chỉ có một cửa hàng.
- Có **61 chỗ** đọc `current_user.store_id`, trong 7 file service.
- `username`, `phone_number`, `email` **duy nhất toàn hệ thống**, trong khi spec D7 muốn username duy nhất theo cửa hàng.
- App Kotlin lưu đúng **một** `store_id` trong DataStore (`TokenManager`), và hiện không đọc lại giá trị này.

### 1.3. Nhận xét then chốt
`storeId` hiện tại là **ranh giới cách ly dữ liệu giữa các khách hàng** (tenant), không phải "chi nhánh". Theo phân tích pháp lý, ranh giới đó nên trùng với **một hộ kinh doanh** (một mã số thuế). Vì vậy:
- **Cửa hàng / địa điểm** phải là **khóa thứ hai bên trong hộ** (`location_id`), không phải một `storeId` mới.
- **Không bao giờ** dùng `storeId` để biểu diễn "chi nhánh" rồi cho chia sẻ dữ liệu chéo `storeId`. Làm vậy sẽ phá BR-SEC-01/02, và phá cách tính thuế theo người nộp thuế.

---

## 2. "Đa cửa hàng" có hai nghĩa, và mô hình khuyến nghị

| | **(A) Nhiều hộ độc lập dưới một tài khoản** | **(B) Một hộ, nhiều cửa hàng (địa điểm)** |
|---|---|---|
| Ví dụ | Vợ có hộ bán tạp hóa, chồng có hộ sửa xe, hai người dùng chung một tài khoản để quản lý; một kế toán dịch vụ làm cho 10 hộ | Chị Lan (một hộ, một mã số thuế) có 2 tiệm tạp hóa ở hai phường |
| Đăng nhập | Một tài khoản, **chọn / chuyển hộ** | Một tài khoản, chọn **cửa hàng** (chủ hộ xem được tất cả) |
| Danh mục, giá | Riêng từng hộ | **Dùng chung** trong hộ (giá riêng cửa hàng: làm sau) |
| Tồn kho | Riêng từng hộ | **Riêng từng cửa hàng**; chuyển hàng giữa cửa hàng (làm sau) |
| Khách hàng, điểm, voucher | Riêng từng hộ | Dùng chung trong hộ |
| Sổ quỹ | Riêng từng hộ | Riêng từng cửa hàng (mỗi cửa hàng một két); tài khoản ngân hàng gắn cửa hàng |
| **Thuế** | Mỗi hộ một tờ khai (**đúng**, vì là các hộ khác nhau) | **Một tờ khai** cho cả hộ, có dòng từng địa điểm; ngưỡng 1 tỷ tính trên **tổng** |
| **Đúng pháp luật khi một chủ có nhiều cửa hàng?** | ❌ Không: tách thuế từng cửa hàng là sai | ✅ Có |
| Khối lượng | Vừa: đăng nhập, phân quyền, gói dịch vụ, app | Lớn: thêm tầng cửa hàng, tồn kho theo cửa hàng (sửa M2/M3), M5/M8/M11 phải theo |

**Mô hình khuyến nghị: B làm lõi, kèm A ở cấp hộ.**
```
Tài khoản (người)
  ├── thành viên của  Hộ kinh doanh X  (mã số thuế = CCCD chủ hộ; trụ sở; kỳ khai; ngưỡng 1 tỷ)
  │       ├── Cửa hàng 1 — trụ sở (mã địa điểm, địa chỉ, két tiền mặt, tồn kho riêng)
  │       └── Cửa hàng 2          (mã địa điểm, địa chỉ, két tiền mặt, tồn kho riêng)
  └── thành viên của  Hộ kinh doanh Y  (hộ của người thân / khách hàng của kế toán)
          └── Cửa hàng 1 — trụ sở
```

---

## 3. Ảnh hưởng tới từng module

Mức độ: — không, **T** thấp, **V** vừa, **C** cao. Hướng khuyến nghị gồm **B** (lõi) và phần "thành viên nhiều hộ" của **A**.

| Module | (A) | Điểm chính (A) | (B) | Điểm chính (B) |
|---|:---:|---|:---:|---|
| **M1** Cửa hàng, đăng nhập, nhân viên, quỹ | **C** | Bảng thành viên (vai trò, cờ quyền theo từng hộ); đăng nhập trả danh sách hộ; API chọn / chuyển / tạo hộ; **cấm ADMIN hộ này đặt lại mật khẩu của người đang thuộc hộ khác** | **C** | Bảng cửa hàng (địa điểm); mỗi cửa hàng một két tiền mặt; gán nhân viên vào cửa hàng; cờ quản lý cửa hàng |
| **M2** Sản phẩm, sổ kho | T | Giữ nguyên theo từng hộ | **C** | Danh mục chung hộ; tồn, giá vốn, mức cảnh báo tách sang bảng tồn theo cửa hàng; I-01, I-02 tính theo (cửa hàng, sản phẩm); combo, hạn dùng theo cửa hàng |
| **M3** NCC, nhập kho (đã làm) | — / T | Giữ nguyên | V–C | Phiếu nhập có cửa hàng nhận; hủy phiếu (cách B) và ảnh chụp giá vốn theo cửa hàng; NCC và công nợ chung hộ |
| **M4** Khách hàng, voucher | — | Riêng từng hộ | T | Dùng chung tự nhiên; voucher có thể giới hạn cửa hàng |
| **M5** Bán hàng (chưa làm) | T (logic), V (rủi ro UX) | **Rủi ro bán nhầm hộ**: cần banner "Đang làm việc tại …", xóa giỏ hàng khi chuyển | **C** | Hóa đơn gắn cửa hàng; trừ tồn theo cửa hàng; xuất lô gần hết hạn trước theo cửa hàng; **hóa đơn in mã, tên, địa chỉ địa điểm** |
| **M6** Bảo hành | — | Chỉ tra được hàng bán trong hộ đang chọn | T | Tra toàn bộ cửa hàng, hiện nơi bán |
| **M7** Trả nợ NCC | — | — | T–V | Nợ chung hộ, lọc theo cửa hàng |
| **M8** Trả hàng, kiểm kê | — | — | V–C | Trả hàng ở cửa hàng khác; kiểm kê theo cửa hàng; **chuyển kho** (có thể thành module riêng M14) |
| **M9** Thu chi | — | — | T–V | Chi phí gắn cửa hàng để xem lãi lỗ từng cửa hàng |
| **M10** Đối soát ngân hàng | — | Mỗi tài khoản ngân hàng thuộc một hộ | T | **Tài khoản ngân hàng gắn cửa hàng** (khớp mẫu 01/BK-STK của cơ quan thuế); QR và đối soát chuyển khoản theo cửa hàng |
| **M11** Báo cáo, thuế | V | Mỗi hộ một tờ khai | **C** | Báo cáo theo cửa hàng và tổng; **tờ khai một hộ, có dòng từng địa điểm**; ngưỡng 1 tỷ trên tổng; chọn địa điểm áp mức trừ 1 tỷ |
| **M12** Gói dịch vụ | V–C | Thuê bao theo hộ; giá khi một người có nhiều hộ | V | Hạn mức số cửa hàng; thị trường tính thêm 200–375 nghìn/cửa hàng/tháng |
| **M13** Trợ lý AI | T | Công cụ giới hạn theo hộ đang chọn | V | Công cụ nhận tham số cửa hàng |

### 3.1. Phần dùng chung bị ảnh hưởng
- **Phiên đăng nhập, token:** token mang **hộ đang hoạt động** (`sid`) và **cửa hàng đang hoạt động** (`lid`). Mỗi request kiểm tra người dùng còn là thành viên đang hoạt động của hộ, và được phép ở cửa hàng đó. Chuyển hộ hoặc chuyển cửa hàng thì **cấp token mới**. BR-SEC-01 giữ nguyên văn.
- **Phân quyền (D5):** cờ quyền lưu theo (người, hộ), cộng thêm **phạm vi cửa hàng** (thu ngân chỉ thấy cửa hàng được gán, chủ thấy tất cả).
- **Cấu hình:** thông tin biên lai, định dạng mã hóa đơn, ngưỡng duyệt hoàn tiền... có thể khác nhau theo cửa hàng.
- **Đánh số chứng từ:** chọn đánh số theo cửa hàng hay toàn hộ. Thị trường cho mỗi cửa hàng một ký hiệu hóa đơn riêng.
- **Nhật ký thao tác:** sự kiện đăng nhập sai xảy ra trước khi chọn hộ, mà spec đang bắt buộc `audit_logs.store_id`.
- **App Kotlin:** màn chọn hộ / cửa hàng, banner nơi đang làm việc, lưu token theo hộ. Cần đưa lại màn chọn chi nhánh mà AGENT_FRONTEND bản 2.0 đã bỏ.

---

## 4. Ảnh hưởng tới mã nguồn

### 4.1. ⚠️ Giai đoạn 0 — lỗ hổng bảo mật đang có sẵn (vá trước, độc lập với đa cửa hàng)
Đã kiểm chứng trực tiếp trên code (nhánh `feature/m3-suppliers-import-receipts`, cũng có trên `main`):

| # | Lỗ hổng | Vị trí | Hậu quả |
|---|---|---|---|
| 1 | `POST /auth/setup-initial-admin` **không cần đăng nhập**, nhận `store_id` từ body (mặc định 1), ép vai trò ADMIN, trả token. Có từ commit `d4568db` | `auth/controller.py:173-185`, `auth/schemas.py:81`, `auth/service.py:263` | **Bất kỳ ai cũng tự tạo được ADMIN trong cửa hàng người khác** |
| 2 | 12 API **orders, reconciliation, tax** không kiểm tra đăng nhập, không lọc cửa hàng | `orders/controller.py`, `reconciliation/controller.py`, `tax_compliance/controller.py` | Xem/sửa dữ liệu mọi cửa hàng; **tính thuế cộng doanh thu của tất cả cửa hàng** (`tax_compliance/service.py:66-75`); file XML tờ khai ghi chung vào `/tmp` |
| 3 | Webhook SePay **bỏ qua xác thực** khi khóa ở giá trị mặc định `test_sepay_api_key` (đang có hiệu lực); đối chiếu đơn theo mã toàn hệ thống | `webhooks/controller.py:25`, `core/config.py:19` | Gửi webhook giả là đánh dấu được đơn của bất kỳ cửa hàng nào thành đã thanh toán |
| 4 | **Khóa ký JWT là giá trị mặc định viết cứng** (đang có hiệu lực), không ghi đè trong `.env` hay `docker-compose.yml` | `core/config.py:14` | Ai có source code cũng tự ký được token giả cho bất kỳ user nào (vi phạm BR-SEC-04) |
| 5 | Sửa sản phẩm không kiểm tra danh mục thuộc cùng cửa hàng (tạo mới thì có kiểm tra) | `products/service.py:333-334` | Sản phẩm cửa hàng A trỏ vào danh mục cửa hàng B |

Các vấn đề nhỏ hơn:
- Tra id phiếu nhập trùng với cửa hàng khác trả `409`, nên lộ việc id đó tồn tại.
- Username/SĐT/email duy nhất toàn hệ thống, nên thông báo lỗi trùng làm lộ tài khoản của cửa hàng khác.
- `/auth/register-staff` nhận `role=ADMIN` từ body.

### 4.2. Khối lượng ước tính
Phân tích mã nguồn ước tính phần **"thành viên nhiều hộ" (A)**:
- Backend: khoảng 25 file, khoảng 65 chỗ đổi `current_user.store_id`, 2 migration → **4–6 ngày**.
- Vá giai đoạn 0: **2–3 ngày**.
- App Kotlin: **2–3 ngày**.
- Test: **1–2 ngày**.

Phần **tầng cửa hàng (B)** lớn hơn đáng kể, vì phải sửa mô hình tồn kho đã làm ở M2/M3 (tồn, lô, giá vốn, hủy phiếu nhập theo cửa hàng). Sẽ ước tính chi tiết khi lập kế hoạch từng giai đoạn.

### 4.3. Thiết kế kỹ thuật cốt lõi
1. **`stores` (hộ kinh doanh, giữ tên bảng):** thêm mã số thuế (số định danh chủ hộ), phương pháp tính thuế TNCN, kỳ khai, cấu hình chung.
2. **`locations` (cửa hàng / địa điểm kinh doanh, bảng mới):** tên, địa chỉ, **mã địa điểm kinh doanh**, cờ **trụ sở**, trạng thái (hoạt động / tạm ngừng / chấm dứt, kèm ngày). Mỗi hộ hiện có tự sinh một cửa hàng mặc định là trụ sở.
3. **`location_id` trên các bảng nghiệp vụ:** tồn kho theo cửa hàng (bảng mới), lô, sổ kho, phiếu nhập, quỹ, hóa đơn, thanh toán, chi phí.
4. **`store_memberships`:** `user_id`, `store_id`, `role`, `permissions`, `status`; kèm bảng gán cửa hàng `membership_locations`. Bảng `users` chỉ giữ danh tính: tên, mật khẩu, email/SĐT, `token_version`, `default_store_id`.
5. **Token:** `sub` (người), `sid` (hộ), `lid` (cửa hàng), `tv` (phiên bản token).
6. **Một dependency trung tâm `RequestContext`** (người + hộ + cửa hàng + thành viên) thay cho 61 chỗ `current_user.store_id`, kèm test tự động báo lỗi nếu còn ai dùng `current_user.store_id`.
7. **Rào chắn:** hành động cấp tài khoản (đặt lại mật khẩu, đổi email/SĐT, khóa tài khoản) bị chặn nếu người đó thuộc hộ khác. Xóa thành viên thì token cũ mất hiệu lực ngay.
8. **Ràng buộc DB:** khóa ngoại kép `(store_id, parent_id)` cho các liên kết tiền và kho, để DB tự chặn dữ liệu chéo hộ.

### 4.4. Trạng thái còn thiếu theo hộ / cửa hàng
- `Store` chỉ có tên, SĐT, email, địa chỉ, trạng thái. Chưa có mã số thuế, ngành nghề, nhóm thuế mặc định, kỳ khai, cấu hình. App Kotlin đã gọi `GET/PATCH /store`, nhưng backend chưa có.
- Cấu hình **VietQR và SePay là cấu hình chung toàn hệ thống** (`core/config.py`), nên khách của mọi cửa hàng chuyển tiền vào cùng một tài khoản.
- Đăng ký **chưa tự tạo két tiền mặt** (BR-CASH-06) và bộ đếm chứng từ.
- Mã đơn hàng `DH…` sinh ngẫu nhiên, duy nhất toàn hệ thống, có thể trùng nhau.

---

## 5. Câu hỏi nghiệp vụ

### 5.1. Đã có câu trả lời từ pháp luật
| Câu hỏi | Trả lời |
|---|---|
| Mỗi cửa hàng là một hộ riêng, hay một hộ nhiều địa điểm? | **Cùng một chủ thì là một hộ nhiều địa điểm** (một người chỉ được một hộ). Chỉ là hộ riêng khi **người khác** trong gia đình (không phải thành viên hộ kia) đứng tên đăng ký |
| Ngưỡng 1 tỷ tính theo cửa hàng hay cả hộ? | **Cả hộ** (tổng mọi địa điểm); mức trừ 1 tỷ chỉ dùng một lần, chọn áp cho địa điểm nào có lợi nhất |
| Tờ khai riêng hay gộp? | **Gộp một hồ sơ**, có dòng từng địa điểm; nộp thuế theo từng địa điểm |
| Tài khoản ngân hàng gắn với đâu? | Hộ phải thông báo **mọi** tài khoản và ví điện tử (mẫu 01/BK-STK), **mỗi dòng có mã địa điểm** ⇒ gắn tài khoản với cửa hàng |

### 5.2. Bạn cần quyết
1. **Chuyển hàng giữa cửa hàng:** làm ngay, hay để sau? Thị trường xếp vào nhóm "nên có, làm tiếp theo".
2. **Giá vốn bình quân** theo từng cửa hàng hay toàn hộ? Gợi ý: theo cửa hàng, khớp sổ kho theo địa điểm và cách Sapo chuyển hàng theo giá vốn cửa hàng gửi.
3. **Khách hàng, điểm, voucher** dùng chung toàn hộ (mặc định của thị trường), hay có tùy chọn tách theo cửa hàng?
4. **Nhân viên làm ở nhiều cửa hàng:** cùng vai trò hay khác nhau ở mỗi nơi?
5. **Gói dịch vụ:** tính thêm theo số cửa hàng (thị trường 200–375 nghìn/cửa hàng/tháng)? Dùng thử theo hộ?
6. **Đánh số hóa đơn** riêng từng cửa hàng (mỗi cửa hàng một ký hiệu) hay chung toàn hộ?
7. **Trả hàng / bảo hành** ở cửa hàng khác nơi mua?
8. **Đồng sở hữu** (hai ADMIN trong một hộ)? Spec M1-R4 đang `[CẦN DUYỆT]`.
9. **Kế toán dịch vụ** (một người làm cho nhiều hộ) có phải là đối tượng khách hàng không? Nếu có thì phần thành viên nhiều hộ cần làm sớm.

---

## 6. Pháp lý và thị trường

Nhãn nguồn: **[CHÍNH THỨC]** là đã đọc văn bản ký số / cổng chính thức; **[THỨ CẤP]** là trang pháp luật, kế toán, nhà cung cấp phần mềm; **[CHƯA XÁC MINH]** là chưa tìm được căn cứ.

### 6.1. Văn bản áp dụng năm 2026
| Văn bản | Ngày | Nội dung liên quan | Nguồn |
|---|---|---|---|
| Nghị quyết 198/2025/QH15 | 17/5/2025 | Bỏ thuế khoán và lệ phí môn bài từ 01/01/2026 | [THỨ CẤP] |
| NĐ 168/2025/NĐ-CP (đăng ký doanh nghiệp) | 30/6/2025 | Đ83.1: mỗi người chỉ một hộ kinh doanh toàn quốc. Đ87.2: một hộ có thể có nhiều địa điểm kinh doanh trong cả nước | [THỨ CẤP] |
| TT 152/2025/TT-BTC (sổ kế toán hộ) | hiệu lực 01/01/2026 | Thay TT 88/2021; sổ S1a, S2a–S2e, S3a | [THỨ CẤP] |
| **NĐ 68/2026/NĐ-CP** | 05/3/2026 | Chính sách và quản lý thuế hộ kinh doanh; Đ4.3, Đ8.4 về nhiều địa điểm | **[CHÍNH THỨC]** |
| **TT 18/2026/TT-BTC** | 05/3/2026 | Hồ sơ, thủ tục thuế hộ kinh doanh; **thay TT 40/2021 và TT 100/2021**; mẫu 01/TB-ĐĐKD thông báo địa điểm | [THỨ CẤP], đã kiểm tra chéo |
| **NĐ 141/2026/NĐ-CP** | ký 29/4/2026, **hiệu lực từ 01/01/2026** | Thay "500 triệu" bằng "**1 tỷ**" trong NĐ 68; quy định hóa đơn theo mã địa điểm | **[CHÍNH THỨC]** |
| **TT 50/2026/TT-BTC** | 13/5/2026 | Sửa TT 18; thay mẫu 01/TKN-CNKD, 01/CNKD...; **thêm dòng/cột "Mã địa điểm kinh doanh"** | [THỨ CẤP] |
| Luật Quản lý thuế 108/2025, NĐ 252/2026, TT 89/2026 | 01/7/2026 | Khung quản lý thuế mới; TT 89 thay 6 mẫu (gồm 01/TKN-CNKD; **01/CNKD không nằm trong danh sách**) | [THỨ CẤP] |
| **TT 90/2026/TT-BTC** (đăng ký thuế) | 01/7/2026 | Hộ dùng **số định danh cá nhân làm mã số thuế** (Đ37.2) | **[CHÍNH THỨC]** |
| NĐ 254/2026 + TT 91/2026 (hóa đơn) | 01/7/2026 | Thay NĐ 123/2020 và NĐ 70/2025 | [THỨ CẤP] |

### 6.2. Đăng ký và mã số thuế
- **Một người một hộ** (NĐ 168 Đ83.1). Chủ hộ **không** mở được hộ thứ hai cho cửa hàng thứ hai; cửa hàng thứ hai là **địa điểm kinh doanh** của hộ hiện có.
- **Nhiều địa điểm, cùng tỉnh hay khác tỉnh đều được** (Đ87.2). Địa điểm mới không đăng ký ở cơ quan đăng ký kinh doanh, mà **thông báo cho cơ quan thuế** quản lý trụ sở trong **10 ngày làm việc** kể từ khi đi vào hoạt động (NĐ 68 Đ8.4.đ), theo **mẫu 01/TB-ĐĐKD**. Cơ quan thuế trả lời bằng mẫu 02/TB-ĐĐKD. Thay đổi, tạm ngừng, chấm dứt địa điểm cũng phải thông báo.
- **Không có mã số thuế riêng cho từng địa điểm:** dùng mã số thuế của hộ cho tất cả cửa hàng (NĐ 141 Đ1.2), và mã số thuế đó là số định danh cá nhân của chủ hộ (TT 90 Đ37.2).

### 6.3. Khai và nộp thuế
- **NĐ 68 Đ8.4.b:** hộ có nhiều cửa hàng, cùng hay khác tỉnh, khai thuế **tổng hợp chung trên 01 hồ sơ** gửi cơ quan thuế quản lý trụ sở, và **nộp thuế cho từng địa điểm**. Đã kiểm tra chéo qua nhiều nguồn.
  - Tính thuế TNCN theo % doanh thu: kê doanh thu, GTGT, TNCN **theo từng địa điểm**.
  - Tính theo thu nhập chịu thuế: kê doanh thu từng địa điểm, nộp GTGT từng địa điểm, nộp TNCN tại trụ sở.
- **Nộp điện tử** là bắt buộc (trừ một số trường hợp).
- **Mẫu tờ khai** (bản TT 50/2026):
  - **01/TKN-CNKD:** hộ có doanh thu ≤ 1 tỷ, chỉ báo doanh thu, có dòng theo từng địa điểm. TT 89 thay mẫu này lần nữa từ 01/7/2026.
  - **01/CNKD:** hộ có doanh thu trên 1 tỷ, có dòng "Trụ sở kinh doanh", "Mã địa điểm kinh doanh 1…"; ghi chú [14] cho chọn địa điểm áp mức trừ 1 tỷ.
- **Lỗi hay gặp:** khai GTGT/TNCN **riêng từng địa điểm** sẽ bị phạt (MISA cảnh báo).
- **Kỳ khai:**
  - ≤ 1 tỷ: thông báo doanh thu trước 31/01 năm sau.
  - Trên 1 tỷ: khai **theo quý** kể từ quý doanh thu lũy kế vượt 1 tỷ.
  - Quyết toán TNCN trước 31/3 nếu tính theo thu nhập chịu thuế.

### 6.4. Ngưỡng 1 tỷ tính cho cả hộ — ví dụ
- Hộ có doanh thu năm ≤ 1 tỷ: không chịu GTGT, không nộp TNCN (NĐ 68 Đ3–4, sửa bởi NĐ 141).
- **Đ4.3:** có nhiều địa điểm thì được áp mức trừ 1 tỷ cho một hoặc một số địa điểm "theo phương án có lợi nhất, nhưng tổng mức trừ không vượt quá 1 tỷ trong một năm".

**Ví dụ (hàng hóa bán lẻ, GTGT 1%, TNCN 0,5%):**

| | Cửa hàng A | Cửa hàng B | Cả hộ |
|---|---:|---:|---:|
| Doanh thu năm | 700.000.000 | 500.000.000 | **1.200.000.000** |
| Mức trừ 1 tỷ (áp hết A, phần còn lại cho B) | 700.000.000 | 300.000.000 | 1.000.000.000 |
| Doanh thu tính TNCN | 0 | 200.000.000 | 200.000.000 |
| TNCN 0,5% | 0 | 1.000.000 | **1.000.000** |
| GTGT 1% (trên toàn bộ doanh thu, vì cả hộ đã vượt ngưỡng) | 7.000.000 | 5.000.000 | **12.000.000** |

⇒ Hộ phải khai **01/CNKD theo quý** từ quý vượt 1 tỷ, và đăng ký hóa đơn điện tử. **Mô hình tách từng cửa hàng sẽ báo cả A và B "dưới ngưỡng, miễn thuế", tức là sai.**

### 6.5. Hóa đơn
- Doanh thu **trên 1 tỷ**: bắt buộc hóa đơn điện tử có mã của cơ quan thuế, hoặc hóa đơn khởi tạo từ máy tính tiền. Hộ vượt 1 tỷ trong năm phải đăng ký trong 30 ngày sau kỳ đó (NĐ 141).
- Nhiều địa điểm: một mã số thuế cho mọi cửa hàng, và **phải ghi rõ địa điểm trên hóa đơn**. Các văn bản diễn đạt khác nhau: NĐ 68 yêu cầu địa chỉ, NĐ 141 yêu cầu **mã địa điểm**, bản tóm tắt NĐ 254 nói tên và địa chỉ. ⇒ **An toàn nhất là in cả mã, tên và địa chỉ địa điểm.**
- Thị trường: Sapo, KiotViet cho **mỗi chi nhánh một ký hiệu hóa đơn** dưới cùng mã số thuế.

### 6.6. Sổ sách và tài khoản ngân hàng
- Mẫu sổ theo TT 152/2025 có ô "Địa điểm kinh doanh", gợi ý mỗi địa điểm một bộ sổ. Chưa tìm thấy điều khoản bắt buộc **[CHƯA XÁC MINH]**. MISA khuyên ghi sổ theo địa điểm rồi tổng hợp cuối kỳ.
- Từ 01/3/2026, tài khoản thanh toán của hộ phải **đúng tên trên giấy đăng ký hộ kinh doanh** (TT 25/2025/TT-NHNN).
- Hộ phải thông báo **mọi** tài khoản và ví điện tử dùng cho kinh doanh (mẫu 01/BK-STK, **mỗi dòng có mã địa điểm**). Tức là chính cơ quan thuế gắn tài khoản ngân hàng với từng địa điểm.

### 6.7. Điểm chưa chắc chắn (cần hỏi kế toán / cơ quan thuế)
1. Ai cấp **mã địa điểm kinh doanh** và định dạng ra sao. Nhiều khả năng hệ thống thuế cấp sau khi nộp 01/TB-ĐĐKD, nhưng chưa thấy ghi rõ.
2. Hóa đơn ghi **mã**, **địa chỉ**, hay **tên và địa chỉ** địa điểm (các văn bản diễn đạt khác nhau).
3. Có bắt buộc sổ sách **riêng từng địa điểm** không; nhóm sổ TT 152 có được điều chỉnh theo ngưỡng 1 tỷ không.
4. Văn bản TT 18, TT 50, TT 89 mới đọc qua bản sao lại trên các trang pháp luật, chưa đọc từ Công báo.
5. Gia đình tách một việc kinh doanh thành hai hộ (vợ, chồng) để có hai ngưỡng 1 tỷ: đăng ký thì được nếu là hai hộ thật sự riêng, nhưng **chưa rõ cơ quan thuế xử lý chống chia tách thế nào**. Không nên gợi ý cách này cho người dùng.

### 6.8. Thị trường: các POS Việt Nam làm chi nhánh thế nào
| | KiotViet | Sapo | MISA eShop | Haravan |
|---|---|---|---|---|
| Danh mục | Chung | Chung | Chung | Chung |
| Tồn kho | Theo chi nhánh | Theo chi nhánh | Theo cửa hàng | Theo địa điểm |
| Chuyển hàng | Nháp → đang chuyển → nhận (nhập số thực nhận, lệch phải ghi chú) | Giá chuyển mặc định = giá vốn chi nhánh gửi | Có (gói cao nhất) | Có, kèm quyền xem/tạo/duyệt |
| Giá theo chi nhánh | Bảng giá áp theo chi nhánh | Bảng giá theo chi nhánh | — | — |
| Khách hàng | Chung, có tùy chọn tách theo chi nhánh | — | — | Tích điểm toàn chuỗi (gói cao) |
| Nhân viên | Vai trò theo từng chi nhánh | Vai trò theo chi nhánh; xem tồn toàn hệ thống hoặc chỉ chi nhánh mình | — | Gán theo địa điểm |
| App điện thoại | Mở chi nhánh dùng gần nhất, chạm tên để chuyển | — | — | — |
| Nhiều cửa hàng độc lập | Đăng nhập tới 5 tài khoản trên một máy | — | — | — |
| Giá | +270–375 nghìn/chi nhánh/tháng | +200 nghìn/cửa hàng/tháng | Chuỗi chỉ ở gói cao nhất (399 nghìn/cửa hàng/tháng) | +200 nghìn/cửa hàng/tháng |
| Thuế hộ kinh doanh | Nhập mã số thuế → liệt kê địa điểm → gắn địa điểm với chi nhánh, đánh dấu một trụ sở; sinh 01/CNKD | Sapo Tax: mỗi chi nhánh là một địa điểm | Chọn các cửa hàng gộp vào **một** tờ khai 01/CNKD | Ứng dụng Haravan eTax |

**Điểm chung của thị trường:**
- Một danh mục cho mỗi tài khoản; tồn theo chi nhánh; có chuyển hàng.
- Nhân viên có vai trò theo chi nhánh; báo cáo lọc theo chi nhánh hoặc gộp.
- Giá theo chi nhánh là tính năng tùy chọn ở gói giữa.
- Module thuế đều mô hình hóa **một mã số thuế, nhiều địa điểm gắn với chi nhánh, một trụ sở**.

### 6.9. Chủ hộ có 2–3 cửa hàng cần gì trước
Bằng chứng chủ yếu từ blog của các nhà cung cấp; chưa có khảo sát độc lập.
1. **Theo dõi tiền từ xa**, đặc biệt chuyển khoản / QR: tránh ảnh chụp chuyển khoản giả, chuyển khoản bị sót, báo cáo cuối ngày sai.
2. **Chống thất thoát do nhân viên.** Thường gặp: cửa hàng 2, 3 kém hơn cửa hàng 1.
3. **Xem doanh thu từng cửa hàng và tổng** trên điện thoại.
4. **Biết tồn từng cửa hàng, chuyển hàng qua lại.**
5. **Thuế đơn giản:** một doanh thu tổng so với ngưỡng 1 tỷ, một tờ khai, hóa đơn đúng địa điểm, tài khoản ngân hàng gắn cửa hàng.
6. Ít ưu tiên hơn: giá riêng cửa hàng, tích điểm riêng cửa hàng, kho tổng, đơn đặt hàng NCC.

---

## 7. Khuyến nghị

### 7.1. Mô hình
**Làm mô hình 2 tầng "Hộ kinh doanh → Cửa hàng" (B) làm lõi; thiết kế sẵn "thành viên nhiều hộ" (A) để một tài khoản vào được nhiều hộ.**

Lý do:
1. **Đúng pháp luật:** một chủ thì là một hộ, một mã số thuế, một tờ khai; ngưỡng 1 tỷ tính trên tổng (mục 6.2–6.4). Tách thuế từng cửa hàng là sai.
2. **Khớp thị trường:** KiotViet, Sapo, MISA, Haravan đều dùng một danh mục, tồn theo chi nhánh, thuế "một mã số thuế – nhiều địa điểm – một trụ sở".
3. **Giữ được bảo mật:** hộ vẫn là ranh giới cách ly dữ liệu (BR-SEC-01/02 giữ nguyên); cửa hàng là khóa thứ hai bên trong hộ.
4. **Phần A vẫn cần, nhưng ở cấp hộ:** gia đình có hai hộ thật sự riêng (vợ, chồng), hoặc kế toán dịch vụ. KiotViet cũng cung cấp cả hai.

### 7.2. Mức độ ưu tiên tính năng
| Mức | Tính năng |
|---|---|
| **Bắt buộc** | (1) Hồ sơ cửa hàng: tên, địa chỉ, mã địa điểm, cờ trụ sở, trạng thái; **nhắc nộp 01/TB-ĐĐKD trong 10 ngày làm việc** khi mở, đổi, tạm ngừng, đóng cửa hàng.<br>(2) Mọi hóa đơn, thanh toán, chi phí, biến động kho **gắn cửa hàng**.<br>(3) Hóa đơn in **mã, tên, địa chỉ** địa điểm; cho mỗi cửa hàng một ký hiệu hóa đơn.<br>(4) **Tài khoản ngân hàng, ví gắn cửa hàng**; QR riêng; đối soát và chốt ca cuối ngày (tiền mặt / chuyển khoản) theo cửa hàng.<br>(5) Doanh thu **từng cửa hàng và tổng**; chuyển cửa hàng trên app.<br>(6) **Thuế tính ở cấp hộ:** doanh thu lũy kế mọi cửa hàng so với 1 tỷ, cảnh báo quý vượt ngưỡng; một 01/TKN-CNKD hoặc 01/CNKD có dòng từng địa điểm; chọn nơi áp mức trừ 1 tỷ; hiện số thuế từng địa điểm để nộp.<br>(7) Sổ sách xuất theo cửa hàng và tổng hợp.<br>(8) Nhân viên gán cửa hàng: thu ngân chỉ thấy cửa hàng mình, chủ thấy tất cả.<br>(9) Danh mục chung toàn hộ, **tồn theo cửa hàng** |
| **Nên có (tiếp theo)** | Chuyển hàng 2 bước (gửi → nhận số thực nhận); chuyển hộ cho gia đình hai hộ và kế toán dịch vụ (thiết kế bảng thành viên **ngay**, giao diện làm sau) |
| **Làm sau** | Giá theo cửa hàng; khách hàng / công nợ tách theo cửa hàng (tùy chọn); tích điểm toàn chuỗi; kho tổng; đơn đặt hàng NCC; "địa điểm" chỉ bán trên sàn TMĐT |

### 7.3. Cách đặt tên để tránh nhầm
| Khái niệm | Giao diện (tiếng Việt) | Code / DB |
|---|---|---|
| Đơn vị thuế, ranh giới dữ liệu | **Hộ kinh doanh** | `stores` (giữ tên bảng để khỏi đổi 61 chỗ; ghi rõ ý nghĩa trong spec) |
| Địa điểm bán hàng | **Cửa hàng** | `locations` |
| Trụ sở | **Cửa hàng trụ sở** | `locations.is_head_office` |
| Mã địa điểm kinh doanh | **Mã địa điểm** | `locations.location_code` |

---

## 8. User stories

**US-MS-01: Thêm cửa hàng thứ hai**
*Là chủ hộ, tôi muốn thêm cửa hàng thứ hai vào hộ kinh doanh của mình, để quản lý cả hai nơi trên một ứng dụng mà vẫn khai thuế đúng.*
- Khi tôi tạo "Cửa hàng Phường 7" kèm địa chỉ, thì nó thuộc hộ hiện tại, dùng chung mã số thuế, có két tiền mặt riêng với số dư 0.
- Khi tạo xong, thì app nhắc: "Hãy nộp mẫu 01/TB-ĐĐKD cho cơ quan thuế trong 10 ngày làm việc", và cho nhập **mã địa điểm** khi đã có.
- Khi hộ có 2 cửa hàng, thì đúng **một** cửa hàng được đánh dấu là trụ sở.

**US-MS-02: Nhân viên chỉ làm ở cửa hàng được gán**
*Là chủ hộ, tôi muốn thu ngân cửa hàng 2 chỉ thấy và bán ở cửa hàng 2, để tránh nhầm lẫn và thất thoát.*
- Khi thu ngân được gán cửa hàng 2 mở danh sách đơn, thì chỉ thấy đơn của cửa hàng 2.
- Khi thu ngân đó gọi API của cửa hàng 1, thì bị từ chối.
- Khi chủ hộ mở báo cáo, thì thấy cả hai cửa hàng.

**US-MS-03: Xem doanh thu từng cửa hàng và tổng**
*Là chủ hộ, tôi muốn xem doanh thu hôm nay của từng cửa hàng và tổng trên điện thoại, để biết cửa hàng nào kém mà không phải đến tận nơi.*
- Khi cửa hàng 1 bán 3.500.000đ và cửa hàng 2 bán 2.000.000đ, thì màn tổng quan hiện 3.500.000 / 2.000.000 / tổng 5.500.000.

**US-MS-04: Ngưỡng thuế tính trên cả hộ**
*Là chủ hộ, tôi muốn hệ thống cộng doanh thu mọi cửa hàng để so với ngưỡng 1 tỷ, để không bị khai sai thuế.*
- Khi doanh thu lũy kế là A 700 triệu + B 500 triệu = 1,2 tỷ, thì hệ thống báo **đã vượt ngưỡng** từ quý vượt, và nhắc khai 01/CNKD theo quý cùng đăng ký hóa đơn điện tử trong 30 ngày.
- Khi lập tờ khai, thì có **một** tờ khai với dòng từng địa điểm: GTGT 7.000.000 (A) + 5.000.000 (B); TNCN 0 (A) + 1.000.000 (B), nếu áp mức trừ hết cho A.
- Khi doanh thu cả hộ là 900 triệu, thì chỉ lập thông báo doanh thu (01/TKN-CNKD), không phát sinh thuế.

**US-MS-05: Tồn kho riêng từng cửa hàng**
*Là quản lý, tôi muốn nhập hàng vào đúng cửa hàng nhận hàng, để tồn kho từng nơi khớp với thực tế.*
- Khi nhập 50 thùng sữa vào cửa hàng 2, thì tồn cửa hàng 2 tăng 50, tồn cửa hàng 1 không đổi, còn tổng tồn của hộ tăng 50.
- Khi thu ngân cửa hàng 1 bán sữa mà cửa hàng 1 hết hàng, thì bị chặn "không đủ tồn", dù cửa hàng 2 còn hàng.

**US-MS-06: Chuyển hàng giữa cửa hàng (nên có)**
*Là quản lý, tôi muốn chuyển hàng từ cửa hàng 1 sang cửa hàng 2, để cân đối hàng mà không phải nhập lại.*
- Khi gửi 20 thùng và cửa hàng 2 xác nhận nhận 18, thì cửa hàng 1 giảm 20, cửa hàng 2 tăng 18, 2 thùng chênh lệch được ghi là hao hụt kèm lý do.
- Khi phiếu chuyển đang ở trạng thái "đang chuyển", thì 20 thùng không bán được ở cả hai nơi.

**US-MS-07: Tài khoản ngân hàng và QR theo cửa hàng**
*Là chủ hộ, tôi muốn mỗi cửa hàng có QR chuyển khoản riêng, để biết khoản chuyển khoản nào thuộc cửa hàng nào và chốt ca chính xác.*
- Khi khách quét QR ở cửa hàng 2 và chuyển 150.000đ, thì khoản tiền được đối soát vào doanh thu cửa hàng 2.
- Khi chốt ca cuối ngày ở cửa hàng 2, thì thấy tách bạch tiền mặt và chuyển khoản của riêng cửa hàng 2.

**US-MS-08: Hóa đơn ghi đúng địa điểm**
*Là chủ hộ, tôi muốn hóa đơn in tên, địa chỉ và mã địa điểm của cửa hàng bán, để đúng quy định hóa đơn khi có nhiều địa điểm.*
- Khi bán ở cửa hàng 2, thì hóa đơn có mã số thuế của hộ, kèm **mã địa điểm, tên và địa chỉ của cửa hàng 2**, và dùng ký hiệu hóa đơn của cửa hàng 2.

**US-MS-09: Chuyển cửa hàng an toàn trên app**
*Là chủ hộ, tôi muốn chuyển qua lại giữa các cửa hàng trên điện thoại mà không bán nhầm nơi, để sổ sách từng cửa hàng chính xác.*
- Khi tôi chuyển từ cửa hàng 1 sang cửa hàng 2, thì app hiện banner "Đang làm việc tại: Cửa hàng 2" và xóa giỏ hàng đang dở.
- Khi chuyển xong, thì mọi đơn mới đều thuộc cửa hàng 2.

**US-MS-10: Một tài khoản, nhiều hộ kinh doanh (nên có)**
*Là kế toán dịch vụ, tôi muốn dùng một tài khoản để vào sổ sách của nhiều hộ khách hàng, để không phải nhớ nhiều mật khẩu.*
- Khi tôi là thành viên của hộ X (vai trò kế toán) và hộ Y, thì sau đăng nhập tôi chọn được hộ, và dữ liệu hai hộ **hoàn toàn tách biệt**.
- Khi ADMIN hộ Y xóa tôi khỏi hộ Y, thì tôi mất quyền vào hộ Y **ngay lập tức** nhưng vẫn vào được hộ X.
- Khi ADMIN hộ Y bấm "đặt lại mật khẩu" cho tôi, thì bị chặn, vì tài khoản tôi còn thuộc hộ khác.

**US-MS-11: Không ai tạo được quyền quản trị trong cửa hàng của tôi (giai đoạn 0)**
*Là chủ hộ, tôi muốn chắc chắn người ngoài không tự tạo được tài khoản quản trị hay xem được đơn hàng, thuế của cửa hàng tôi, để dữ liệu kinh doanh được an toàn.*
- Khi một người chưa đăng nhập gọi API tạo quản trị viên kèm mã cửa hàng của tôi, thì bị từ chối.
- Khi một người chưa đăng nhập gọi API danh sách đơn hàng hoặc tờ khai thuế, thì nhận `401`.
- Khi tính thuế cho cửa hàng tôi, thì chỉ cộng doanh thu của hộ tôi.

---

## 9. Lộ trình đề xuất

| Giai đoạn | Việc | Ghi chú |
|---|---|---|
| **0. Vá bảo mật** | 5 lỗ hổng mục 4.1: xóa `setup-initial-admin`; đăng nhập và lọc hộ cho orders, reconciliation, tax, webhook; bắt buộc khóa JWT / SePay thật ngoài môi trường dev; kiểm tra danh mục khi sửa sản phẩm | **Làm ngay**, dù có làm đa cửa hàng hay không (US-MS-11) |
| **1. Ngữ cảnh request** | Đưa `RequestContext` vào (người + hộ + cửa hàng), tạm lấy từ `users.store_id`; sửa 61 chỗ; thêm test chặn dùng lại `current_user.store_id` | Không đổi hành vi |
| **2. Nền "cửa hàng"** | Bảng `locations` (mỗi hộ hiện có tự sinh một cửa hàng trụ sở); trường thuế cho `stores`; API quản lý cửa hàng; gán nhân viên vào cửa hàng; token có `sid` + `lid` | **Làm trước M5** (US-MS-01, 02, 09) |
| **3. Gắn cửa hàng cho tiền và chứng từ** | `location_id` cho quỹ, phiếu nhập, chi phí (sau này hóa đơn, thanh toán M5); két tiền mặt theo cửa hàng; tài khoản ngân hàng / QR gắn cửa hàng; doanh thu từng cửa hàng và tổng | US-MS-03, 07 |
| **4. Tồn kho theo cửa hàng** | Bảng tồn theo cửa hàng; lô, sổ kho có `location_id`; nhập kho vào cửa hàng; hủy phiếu nhập theo cửa hàng; I-01, I-02 theo cửa hàng; chuyển tồn hiện có vào cửa hàng trụ sở | Sửa M2/M3 (US-MS-05) |
| **5. Thuế cấp hộ** | Cập nhật căn cứ sang TT 18/2026, mẫu theo TT 50/2026 và TT 89/2026; ngưỡng 1 tỷ trên tổng; tờ khai có dòng từng địa điểm; chọn nơi áp mức trừ; hóa đơn in mã, tên, địa chỉ địa điểm | Thuộc M11 / M5 (US-MS-04, 08); **hỏi kế toán trước** (mục 6.7) |
| **6. Thành viên nhiều hộ** | `store_memberships` + sao chép dữ liệu từ `users`; API chọn / chuyển / tạo hộ; rào chắn cấp tài khoản; màn chọn hộ trên app | US-MS-10. Gộp với việc làm lại đăng nhập M1 (email, `tokenVersion`) để không làm hai lần |
| **7. Chuyển hàng** | Phiếu chuyển 2 bước, loại biến động kho chuyển đi / chuyển đến | Module riêng (M14) (US-MS-06) |
| **8. Dọn dẹp** | Gỡ cột cũ trên `users`; bắt buộc `store_id` ở mọi bảng; khóa ngoại kép; chỉ mục duy nhất SKU/barcode theo hộ | |

**Phối hợp:** roadmap mới của đồng đội ghi các bước backend B0–B5 "đã làm xong", nhưng repo chưa có code đó. Cần thống nhất với đồng đội trước giai đoạn 1–2, vì cùng đụng tới đăng nhập, quyền, sổ quỹ và sản phẩm.

**Spec cần sửa khi chốt mô hình:**
- D6 và DATABASE_SPEC mục 1 ("1 cửa hàng = 1 kho = 1 bộ sổ").
- Mục 4.2 ("một người dùng thuộc đúng một cửa hàng"); D5, D7, D8.
- Danh sách "ngoài phạm vi" (bỏ "kho nhiều chi nhánh").
- BR-PRD-03, I-01, I-02 (tồn theo cửa hàng); BR-CASH-06 (két theo cửa hàng).
- BR-PAY-02, M1-R8 (tài khoản ngân hàng gắn cửa hàng).
- M11 (tờ khai cấp hộ, căn cứ TT 18/2026).
- AGENT_FRONTEND 5.1, 5.2, 13 (chọn hộ / cửa hàng).

---

## 10. Nguồn tham khảo chính
- NĐ 68/2026/NĐ-CP (bản ký số): https://xdcs.cdnchinhphu.vn/446259493575335936/2026/3/6/68-2026-nd-cp-05032026-signed-17727673940151875228819.pdf
- NĐ 141/2026/NĐ-CP: https://hcc.nghean.gov.vn/laws/detail/Nghi-dinh-so-141-2026-ND-CP-cua-Chinh-phu-Sua-doi-bo-sung-mot-so-dieu-cua-Nghi-dinh-so-68-2026-ND-CP-quy-dinh-ve-chinh-sach-thue-doi-voi-ho-kinh-doanh-ca-nhan-kinh-doanh-va-Nghi-dinh-so-320-2025-ND-CP-quy-dinh-chi-tiet-mot-so-dieu-va-bien-phap-de-2454/
- TT 90/2026/TT-BTC (đăng ký thuế): https://www.meinvoice.vn/wp-content/uploads/2026/07/TT90-2026-Dang-ky-thue.pdf
- TT 18/2026 thay TT 40/2021: https://thuvienphapluat.vn/phap-luat-doanh-nghiep/bai-viet/chinh-thuc-thong-tu-40-2021-tt-btc-ve-thue-het-hieu-luc-tu-05-03-2026-19367.html ; https://thuvienphapluat.vn/phap-luat-nha-dat/thong-tu-182026ttbtc-thay-the-thong-tu-402021ttbtc-ve-ho-so-thu-tuc-quan-ly-thue-doi-voi-ho-kinh-do-16064.html ; https://sme.misa.vn/342283/thong-tu-18-2026-tt-btc-thay-the-thong-tu-40-ve-thue-ho-kinh-doanh/
- NĐ 68/2026 về địa điểm khai, nộp thuế: https://thuvienphapluat.vn/phap-luat-nha-dat/nghi-dinh-68-2026-huong-dan-dia-diem-khai-thue-nop-thue-doi-voi-ho-ca-nhan-kinh-doanh-16012.html ; https://www.sapo.vn/blog/nghi-dinh-68-ve-quan-ly-thue-doi-voi-ho-ca-nhan-kinh-doanh ; https://www.dhtaxlaw.com.vn/ho-kinh-doanh-phai-nop-ho-so-khai-thue-bang-phuong-thuc-dien-tu-tru-mot-so-truong-hop
- TT 50/2026 (mẫu tờ khai có mã địa điểm): https://luatvietnam.vn/tin-van-ban-moi/thong-tu-50-2026-tt-btc-thay-doi-loat-bieu-mau-lien-quan-den-thue-ho-kinh-doanh-186-108978-article.html
- NĐ 168/2025 Đ83, Đ87: https://hethongphapluat.com/nghi-dinh-168-2025-nd-cp-ve-dang-ky-doanh-nghiep/dieu-87
- MISA, hộ kinh doanh 2 địa điểm: https://www.misaeshop.vn/39961/ho-kinh-doanh-co-2-dia-diem-kinh-doanh/
- KiotViet chuyển hàng / phân quyền / giá: https://www.kiotviet.vn/huong-dan-su-dung-kiotviet/retail-hang-hoa/chuyen-hang/ ; https://www.kiotviet.vn/wiki-ki-ot-viet/quan-ly-nguoi-dung-wiki/phan-quyen/ ; https://www.kiotviet.vn/phi-dich-vu ; https://www.kiotviet.vn/huong-dan-su-dung-kiotviet/retail-hoa-don-dien-tu/thiet-lap-ho-so-ke-khai-thue/
- Sapo chuyển hàng / phân quyền / giá: https://support.sapo.vn/tao-phieu-chuyen-hang-giua-cac-chi-nhanh ; https://support.sapo.vn/phan-quyen-nhan-vien-pos ; https://www.sapo.vn/bang-gia.html
- MISA eShop 01/CNKD theo TT 18/2026: https://helpeshop.misa.vn/kb/ke-khai-va-nop-to-khai-thue-01-cnkd-theo-thong-tu-18-2026-tt-btc-tren-may-tinh
- Haravan bảng giá: https://www.haravan.com/pages/pricing

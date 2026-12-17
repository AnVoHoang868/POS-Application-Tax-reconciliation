# ĐẶC TẢ MODULE & KẾ HOẠCH TRIỂN KHAI (PROJECT MODULES ROADMAP)
## HỆ THỐNG QUẢN LÝ BÁN HÀNG, ĐỐI SOÁT DOANH THU & HỖ TRỢ KÊ KHAI THUẾ HỘ KINH DOANH

| Mục | Giá trị |
|---|---|
| Phiên bản | **2.6 — BẢN NHÁP CHỜ DUYỆT** (thay thế 1.x) |
| Ngày cập nhật | 2026-10-30 |
| Quan hệ với tài liệu khác | Quy tắc nghiệp vụ `BR-*`, quyết định `D*`, quy ước chung: [SYSTEM_SPECIFICATION.md](SYSTEM_SPECIFICATION.md). Lược đồ dữ liệu: [DATABASE_SPECIFICATION.md](DATABASE_SPECIFICATION.md) |
| **Vai trò file này** | **Hợp đồng chi tiết của từng module**: phạm vi, quyền, dữ liệu, API (request, response chính, mã lỗi), màn hình trên điện thoại, tiêu chuẩn nghiệm thu. Danh mục mã lỗi đầy đủ nằm ở mục 5 |

> **Ký hiệu:** `[CẦN DUYỆT]` = chờ chủ dự án chốt. `[XÁC MINH]` = cần kế toán/pháp lý xác nhận. `[HOÃN]` = đã thiết kế, V1 chưa làm. `[NHÁP]` = con số minh họa, chưa chốt.
> **Nguyên tắc đọc:** nếu file này mâu thuẫn với SYSTEM_SPECIFICATION hoặc DATABASE_SPECIFICATION thì hai file đó thắng; hãy sửa file này. Chỉ mục API ở SYSTEM_SPECIFICATION mục 6 là bản dự thảo; **từ nay đường dẫn chính thức lấy theo file này** và chỉ mục sẽ được đồng bộ sau khi duyệt.

---

## MỤC LỤC
1. [Nguyên tắc phân chia & cách đọc đặc tả](#1-nguyên-tắc-phân-chia--cách-đọc-đặc-tả)
2. [Bản đồ module, phụ thuộc & thứ tự triển khai](#2-bản-đồ-module-phụ-thuộc--thứ-tự-triển-khai)
3. [Hiện trạng mã nguồn (cơ sở cho việc làm lại)](#3-hiện-trạng-mã-nguồn-cơ-sở-cho-việc-làm-lại)
4. [Quy ước dùng chung cho mọi module](#4-quy-ước-dùng-chung-cho-mọi-module)
5. [Danh mục mã lỗi](#5-danh-mục-mã-lỗi)
6. [Đặc tả từng module (M1 – M13)](#6-đặc-tả-từng-module)
7. [Kế hoạch giai đoạn & tiêu chí chuyển giai đoạn](#7-kế-hoạch-giai-đoạn--tiêu-chí-chuyển-giai-đoạn)
8. [Ma trận truy vết quy tắc nghiệp vụ → module](#8-ma-trận-truy-vết-quy-tắc-nghiệp-vụ--module)
9. [Câu hỏi còn mở theo module](#9-câu-hỏi-còn-mở-theo-module)
10. [Nhật ký thay đổi](#10-nhật-ký-thay-đổi)

---

## 1. NGUYÊN TẮC PHÂN CHIA & CÁCH ĐỌC ĐẶC TẢ

**Nguyên tắc phân chia:** theo phụ thuộc dữ liệu. Nền tảng (xác thực, cửa hàng, quyền sử dụng theo gói, sổ quỹ) làm trước; hàng hóa và nhập kho; bán hàng; hậu mãi (đổi trả, kiểm kê, nợ nhà cung cấp, thu chi); báo cáo và thuế; trợ lý AI sau cùng. Đối soát ngân hàng làm bằng **nhập sao kê Excel/CSV**; chỉ phần cần API ngân hàng (nhận giao dịch tự động, đồng bộ số dư) là `[HOÃN]`.

**Mỗi module được mô tả theo cùng một khung 11 mục:**

| # | Mục | Nội dung |
|---|---|---|
| 1 | Mục tiêu & phạm vi | Làm gì, **không** làm gì (ghi rõ để khỏi hiểu nhầm) |
| 2 | Phụ thuộc & hiện trạng | Module nào phải xong trước; mã nguồn hiện có giữ hay làm lại |
| 3 | Vai trò & cờ quyền | Ai làm được gì (theo cờ quyền ở SYSTEM_SPECIFICATION 3.1) |
| 4 | Dữ liệu | Bảng đọc, bảng ghi, bất biến liên quan |
| 5 | Quy tắc nghiệp vụ | Mã `BR-*` áp dụng và quy tắc riêng của module |
| 6 | API | Phương thức, đường dẫn, quyền, request/response chính, lỗi |
| 7 | Luồng chính & ngoại lệ | Các tình huống thật và cách hệ thống xử lý |
| 8 | Màn hình trên điện thoại | Theo vai trò, thao tác chính |
| 9 | Gói dịch vụ & hạn mức | Tính năng/giới hạn gắn với gói |
| 10 | Tiêu chuẩn nghiệm thu | Kịch bản kiểm thử chấp nhận có số liệu cụ thể |
| 11 | Rủi ro, chuyển đổi, câu hỏi mở | Điểm cần cẩn thận, việc dọn mã cũ |

**Quy ước trình bày API:** mọi đường dẫn có tiền tố `/api/v1`. Phản hồi theo khung `{success, data, message, error, requestId}` (SYSTEM_SPECIFICATION 4.3); bảng API chỉ ghi phần `data`. Cột "Quyền" ghi **cờ quyền** (không ghi tên vai trò). Mọi API (trừ đăng ký, đăng nhập) yêu cầu token hợp lệ, lọc theo `storeId` lấy từ token (`BR-SEC-01/02`), và qua kiểm tra gói dịch vụ (mục 4.3). Trường tiền là số nguyên VNĐ; số lượng là chuỗi số thập phân 3 chữ số (ví dụ `"2.000"`); thời điểm là ISO-8601 UTC; id là UUID. **Tên trường JSON và tham số truy vấn dùng `snake_case`** (`D18`); các bảng API trong tài liệu ghi tên khái niệm theo `camelCase`, khi cài đặt đổi theo mục 4.7.

---

## 2. BẢN ĐỒ MODULE, PHỤ THUỘC & THỨ TỰ TRIỂN KHAI

| Mã | Module | Phụ thuộc | Giai đoạn |
|---|---|---|:---:|
| M1 | Cửa hàng, xác thực, nhân sự & sổ quỹ | — | 1 |
| M12 | Gói dịch vụ & quyền sử dụng (**lõi kiểm tra gói làm cùng M1**) | M1 | 1 |
| M2 | Danh mục, sản phẩm, combo, lô, sổ kho | M1, M12 | 2 |
| M3 | Nhà cung cấp & nhập kho | M1, M2 | 2 |
| M7 | Nợ nhà cung cấp & trả nợ | M3 | 2 |
| M4 | Khách hàng & voucher | M1 | 2 |
| M5 | Bán hàng & thanh toán (POS) | M1, M2, M4 | 3 |
| M6 | Bảo hành & tra cứu serial | M5 | 3 |
| M8 | Đổi trả hàng & kiểm kê kho | M2, M5 | 4 |
| M9 | Thu chi & sổ quỹ nội bộ | M1 | 4 |
| M11 | Báo cáo & dữ liệu thuế | M5, M8, M9, M10 (chỉ để lấy số liệu rà soát) | 5 |
| M13 | Trợ lý AI | M11 | 6 |
| M10 | Đối soát ngân hàng bằng nhập sao kê Excel/CSV và webhook SePay (đồng bộ số dư `[HOÃN]`) | M1, M5, M12 | 4 |

```mermaid
graph TD
    M1["M1 Cửa hàng, xác thực, sổ quỹ"] --> M12["M12 Gói dịch vụ (lõi kiểm tra)"]
    M12 --> M2["M2 Sản phẩm, combo, lô, sổ kho"]
    M2 --> M3["M3 Nhập kho"]
    M3 --> M7["M7 Nợ nhà cung cấp"]
    M1 --> M4["M4 Khách hàng, voucher"]
    M2 --> M5["M5 Bán hàng POS"]
    M4 --> M5
    M5 --> M6["M6 Bảo hành"]
    M5 --> M8["M8 Đổi trả, kiểm kê"]
    M1 --> M9["M9 Thu chi, sổ quỹ"]
    M5 --> M11["M11 Báo cáo, thuế"]
    M8 --> M11
    M9 --> M11
    M11 --> M13["M13 Trợ lý AI"]
    M5 --> M10["M10 Đối soát (nhập sao kê)"]
    M10 --> M11
```

**Vì sao M12 làm sớm:** mọi module sau phải đi qua kiểm tra quyền sử dụng (`BR-SUB-04`) và chế độ chỉ đọc khi hết hạn (`BR-SUB-03`). Nếu thêm sau, phải sửa lại mọi API. Ở giai đoạn 1 chỉ làm phần lõi: trạng thái thuê bao, `TRIAL` tự sinh khi đăng ký, middleware kiểm tra, hạn mức; phần thu phí và quản trị vận hành làm trọn ở giai đoạn 1 nhưng ở mức tối thiểu (mục M12).

**Quyết định thứ tự đáng chú ý:**
* M7 (nợ nhà cung cấp) đi liền M3 vì nợ sinh ra ngay từ phiếu nhập.
* M4 (khách hàng, voucher) làm trước POS vì POS cần tra khách và kiểm voucher.
* M6 (bảo hành) chỉ là truy vấn trên dữ liệu bán hàng nên làm ngay sau M5.
* M13 (AI) làm cuối vì chỉ đọc dữ liệu đã đúng của các module khác.

---

## 3. HIỆN TRẠNG MÃ NGUỒN (CƠ SỞ CHO VIỆC LÀM LẠI)

Cập nhật 2026-10-05 sau khi đọc lại backend (phần mới sửa: sản phẩm, danh mục, đồng bộ danh mục) và frontend (đã đọc được nhờ thư mục Kotlin được kết nối). **Chưa chạy** ứng dụng hay bộ kiểm thử; mọi nhận định dựa trên đọc mã.

| Phần | Hiện trạng | Quyết định |
|---|---|---|
| Backend: xác thực, người dùng | Chạy được; đăng nhập bằng `username_or_phone`; còn mời – kích hoạt; không `tokenVersion`; phân quyền theo vai trò | **Sửa theo M1** (mục 3.1), không viết lại từ đầu |
| Backend: tài khoản quỹ | Chạy được; chỉ có cột số dư, điều chỉnh ghi `AuditLog`, chưa có sổ cái, chuyển quỹ, lịch sử | **Bổ sung sổ cái theo M1** |
| Backend: sản phẩm, danh mục, lô, sổ kho (đọc), đồng bộ danh mục | **Mới có**: CRUD sản phẩm và danh mục, xóa mềm, barcode, lô, sổ kho, `/sync/catalog`, có test | **Sửa theo M2** (mục 3.2), giữ phần đúng |
| Backend: đơn hàng | Không trừ kho, không có thanh toán, chỉ trạng thái chờ | **Viết lại theo M5** |
| Backend: nhập kho, nợ nhà cung cấp | Có model (`PurchaseOrder`, `SupplierDebt`...), tên khác spec | Đối chiếu; đổi tên theo `ImportReceipt` khi migrate |
| Backend: đối soát | Khớp mã đơn với tổng tiền đơn; webhook **bỏ qua xác thực khi dùng khóa mặc định** | **Viết lại theo M10** (nhập sao kê Excel/CSV); trước khi triển khai thật phải vô hiệu hóa đường webhook hiện tại |
| Backend: thuế | Chỉ tính đơn đã đối soát; ranh giới quý theo UTC. Route `/tax/*` cũ đã **gỡ khỏi server** (2026-11-16, bước 0) | **Viết lại theo `specs/m11-spec.md`** |
| Backend: cấu hình | Có bí mật mặc định, cổng riêng trong cấu hình gỡ lỗi; `create_all` chạy khi khởi động song song Alembic | Sửa theo `BR-SEC-04`; chỉ dùng Alembic |
| Frontend: đăng nhập, đăng ký, kích hoạt, nhân viên, quỹ, tổng quan, điều hướng | Đã làm, dựa trên API backend cũ | Đối chiếu M1; bỏ màn kích hoạt và mời |
| Frontend: POS | Đã viết lại theo M5 (23/10/2026): giỏ hàng, chọn sản phẩm từ bộ đệm Room, thanh toán chia khoản, hóa đơn chờ chuyển khoản (QR, hỏi lại định kỳ, xác nhận thủ công), danh sách và chi tiết hóa đơn, biên lai ảnh/PDF; chưa in nhiệt | Biên dịch và chạy thử; thêm kiểm thử giao diện |
| Frontend: sản phẩm | Màn hình rỗng; có thực thể đệm Room theo mẫu cũ | Làm theo M2 (mục 3.2) |
| Frontend: nhập kho, đối soát, báo cáo, thuế, nợ NCC, AI | Màn hình giữ chỗ | Làm mới theo từng module |
| Backend: bảo hành (M6) | Đã có module `warranty` với ba route `/warranty*` chỉ đọc (QA M6 ngày 2026-10-28 ghi 404 khi chưa làm; đang QA lại) | **Làm mới theo M6** (mục 6.6; spec đầy đủ `frontend/doc/specs/m6-spec.md`); chỉ đọc, không đổi lược đồ dữ liệu |
| Frontend: bảo hành (M6) | Đã làm ba màn W1 tìm kiếm, W2 chi tiết, W3 quét camera; hàng "Tra cứu bảo hành" trong menu Thêm (`AppFeature.WARRANTY`, cờ `sale.create`) đứng đầu nhóm Tiện ích và Hàng hóa; không có tab thanh dưới cho Bảo hành | Làm màn theo M6; giữ đường vào ở menu Thêm (chủ dự án chốt 2026-10-30) |
| Frontend: phần cứng và offline | `ThermalReceiptBuilder`, `HardwareBarcodeHandler`, `HardwareModule`, giỏ nháp `DraftOrder*` | **Xóa** (chỉ điện thoại, chỉ online) |

**Cơ sở dữ liệu:** thay đổi lớn (khóa UUID, tiền bigint, thời gian UTC, enum, sổ cái). Cần **kế hoạch migration riêng**; xem bước B1 ở mục 3.3.

### 3.1. M1: tài liệu, backend, frontend

| Nội dung | Tài liệu (đích) | Backend hiện tại | Frontend hiện tại |
|---|---|---|---|
| Đăng nhập | `email` + `password` | `username_or_phone` | gửi `username_or_phone` |
| Danh tính | email duy nhất toàn hệ thống; `username` duy nhất theo cửa hàng | `username` duy nhất toàn hệ thống; email, SĐT tùy chọn | đăng ký và đăng nhập theo username |
| Tạo nhân viên | ADMIN tạo thẳng, `mustChangePassword` | còn `/auth/invite-staff`, `/activate`, `/register-staff`, `/setup-initial-admin` | còn màn mời nhân viên, màn kích hoạt, DTO tương ứng |
| Thu hồi token | `tokenVersion` | không có | `TokenManager` còn trường `refresh_token` (lưu rỗng) |
| Phân quyền | cờ quyền `permissions` | theo vai trò; một số route dùng `CurrentManagerOrAdmin` cho việc đáng ra chỉ `user.manage` | `RoleAccessPolicy` theo vai trò |
| Trạng thái người dùng | `ACTIVE`/`LOCKED` + `deletedAt` | `ACTIVE`/`INACTIVE`/`SUSPENDED` | dùng như backend |
| Khóa tạm đăng nhập | 5 lần sai, 15 phút `[NHÁP]` | không có | không có |
| Khóa chính | UUIDv7 (`D1`) | số nguyên (cửa hàng, người dùng, tài khoản, danh mục) | `String` hoặc `Long` |
| Cửa hàng | `taxCode`, `businessType`, `settings`; `GET/PATCH /store`, `/store/settings` | chỉ tên, SĐT, email, địa chỉ; không có route | không có |
| Đăng ký cửa hàng | tạo cửa hàng + ADMIN + quỹ tiền mặt + thuê bao `TRIAL` | chỉ cửa hàng + ADMIN | gọi `auth/register` |
| Sổ quỹ | `AccountTransaction`; `POST …/close`, `GET …/transactions`, `POST /accounts/transfer` | cột `current_balance`, điều chỉnh ghi `AuditLog`, đóng bằng `DELETE`, không có chuyển quỹ | màn tài khoản đầy đủ trên API cũ |
| Điều chỉnh quỹ | `id`, `actual_balance`, `reason` | `adjusted_balance`, `reason` | dùng `adjust` cũ |
| Khung phản hồi, lỗi | `{success, data, message, error, requestId}`, `error.code` | trả trực tiếp và `detail` của FastAPI | `safeApiCall` đọc nội dung lỗi thô |
| Thông báo mạng | không có chế độ offline | không áp dụng | "đã chuyển sang chế độ Offline" |

### 3.2. M2: tài liệu, backend, frontend

| Nội dung | Tài liệu (đích) | Backend hiện tại | Frontend hiện tại |
|---|---|---|---|
| Id sản phẩm | UUIDv7 do máy khách sinh | `uuid4` sinh ở máy chủ | chưa có API sản phẩm |
| Tồn khi tạo, khi sửa | luôn 0; tồn chỉ đổi qua chứng từ (`BR-PRD-02`) | tạo và sửa đều nhận `stock_quantity`; tạo ghi `ADJUST_IN`; sửa gán thẳng không ghi sổ kho | đệm Room lưu `stockQuantity` |
| Giá vốn với STAFF | ẩn hẳn trường | danh sách, barcode đặt `cost_price = 0`; **`/sync/catalog` trả đủ giá vốn và tồn** | đệm lưu `costPrice` |
| Phân quyền ghi | `product.write` | `CurrentManagerOrAdmin` | `RoleAccessPolicy` |
| Loại sản phẩm, combo | `GOODS`/`SERVICE`/`COMBO`, `ComboComponent` | không có | không có |
| Danh mục | **một cấp**, mỗi sản phẩm một `category_id` (`D17`) | đã phẳng, một `category_id`, id số nguyên | chưa có |
| Trạng thái sản phẩm | chỉ `business_status` (`ON_SALE`/`STOP_SELLING`) | thêm `status` (`ACTIVE`/`INACTIVE`/`OUT_OF_STOCK`) | `isActive` |
| Tên trường | `snake_case` thống nhất (mục 4.7): `selling_price`, `purchase_price`, `average_cost`, `tax_category_code`, `warranty_days` | `price`, `cost_price`, `tax_category_id`; query dùng camelCase | `sellingPrice`, `costPrice`, `warrantyMonths` |
| Phân trang | `limit` + `cursor` | `limit` + `offset` | kiểu `page`/`page_size` |
| Đồng bộ danh mục | `updated_since`, trả `server_time`, danh mục đã xóa | có (đúng ý), thiếu danh mục đã xóa | chưa nối |
| Barcode | `GET /products/by-barcode/{barcode}` | `/barcode/{barcode}` là đường chính, `by-barcode` bị ẩn | chưa nối |
| Lô, sổ kho (đọc) | cờ `product.write` (ADMIN, MANAGER; STAFF khi được ủy quyền) | có, đúng | chưa có |
| Ảnh, nhật ký đổi giá, hạn mức, mã lỗi riêng | có | chưa | chưa |

### 3.3. Kế hoạch sửa M1, M2 theo thứ tự

**Backend**

| Bước | Việc | Kiểm chứng |
|---|---|---|
| B0 | Nền chung: khung phản hồi và bộ xử lý lỗi (`error.code`, `requestId`); `snake_case` cho JSON và query (bỏ alias camelCase); phân trang `cursor`; bộ kiểm cờ quyền và cột `permissions`; chỉ dùng Alembic (bỏ `create_all`) | Mọi API trả đúng khung; lỗi có `error.code`; test hiện có chạy lại sau khi đổi tên trường |
| B1 | Đổi khóa chính sang UUIDv7 cho Store, User, Account, Category (migration có dữ liệu thử) `[CẦN DUYỆT phạm vi]` | Dữ liệu cũ nguyên vẹn sau migrate; tham chiếu không mồ côi |
| B2 | M1 xác thực: đăng nhập email; ràng buộc duy nhất; `tokenVersion`; `mustChangePassword`; khóa tạm; `POST /users` tạo thẳng; khóa/mở khóa; xóa `/invite-staff`, `/activate`, `/register-staff`, `/setup-initial-admin`; `register-store` tạo quỹ tiền mặt (và thuê bao `TRIAL` khi có lõi M12); `/store`, `/store/settings` | Nghiệm thu M1 mục 1–5, 10 |
| B3 | M1 quỹ: bảng `AccountTransaction`; `OPENING`, `ADJUSTMENT`, chuyển quỹ; `POST …/close`; `GET …/transactions`; đổi payload điều chỉnh; số dư = số dư đầu + Σ sổ cái | Nghiệm thu M1 mục 6–9 |
| B4 | M2 vá khẩn: `/sync/catalog` che giá vốn và tồn cho người không có quyền; khóa nhập tồn tay (bỏ `stock_quantity` khỏi tạo, sửa) | Nghiệm thu M2 mục 6; test STAFF gọi sync không thấy giá vốn |
| B5 | M2 hoàn thiện: `id` UUIDv7 từ máy khách; `product_type` và combo; `tax_category_code`; bỏ `status`; đổi tên trường; `by-barcode`; nhật ký đổi giá; ảnh; mã lỗi riêng; hạn mức gói | Nghiệm thu M2 mục 1–8 |

**Frontend**

| Bước | Việc | Kiểm chứng |
|---|---|---|
| F0 | Nền chung: `ApiEnvelope`, `AppError.Api` có `code`, `safeApiCall` mới; bỏ refresh token và thông báo offline; `AuthInterceptor` thêm `X-Device-Id` và xử lý 401; `PermissionChecker` theo cờ quyền thay `RoleAccessPolicy`; `@Json` theo `snake_case` | Unit test `safeApiCall`, `ErrorHandler` |
| F1 | Đăng nhập email; xóa màn và DTO kích hoạt, mời nhân viên, đăng ký nhân viên cũ; màn đổi mật khẩu bắt buộc; khóa ứng dụng PIN/sinh trắc | QA UI-10, UI-11, UI-12 |
| F2 | Nhân viên: màn tạo trực tiếp, khóa, đặt lại mật khẩu, cờ quyền. Quỹ: đổi id, thêm lịch sử sổ cái, chuyển quỹ, đóng tài khoản | Nghiệm thu M1 mục 5–9 trên giao diện |
| F3 | Xóa `ThermalReceiptBuilder`, `HardwareBarcodeHandler`, `HardwareModule`, `DraftOrder*` | Dự án biên dịch được |
| F4 | Sản phẩm: API service, DTO, repository, màn danh sách, chi tiết, thêm/sửa, quét camera; viết lại bộ đệm Room theo AGENT_FRONTEND 5.2 và `CatalogSyncManager` | QA UI-08, UI-19, UI-20, UI-21 |

**Tiến độ (2026-10-05):** B0, B1, B2, B3, B4, B5 đã làm xong trong mã (67 test qua, migration `b1c0de7a0001`, `b2c0de7a0002`, `b3c0de7a0003` đã thử trên dữ liệu mẫu). Ghi chú thực hiện:
* B0: khung phản hồi bọc bằng middleware; lỗi nghiệp vụ dùng `AppError(code)`; `cursor` là mã mờ mã hóa vị trí (không phải khóa phân trang); cờ quyền ở `app/core/permissions.py`, cột `User.permissions` lưu `{"grant":[…],"revoke":[…]}`; bỏ `create_all` (chỉ `alembic upgrade head` ở `entrypoint.sh`). Chưa làm: bí mật mặc định trong `config.py` (`BR-SEC-04`) và vô hiệu hóa webhook SePay cũ (thuộc M10).
* B2: chưa có `StoreSubscription` nên `register-store` và `/auth/me` trả `subscription = null`, hạn mức số nhân viên chưa kiểm (chờ lõi M12); `defaultTaxCategoryCode` chưa tự gán theo ngành. Người dùng cũ chưa có email được gán email giữ chỗ `user-<id>@migrated.invalid`; ADMIN cần cấp lại tài khoản hoặc đặt email thật (chưa có API đổi email).
* B3: `current_balance` = Σ dòng sổ cái (đã gồm `OPENING`). Các module khác (đơn hàng, đối soát, chi tiêu) **chưa** ghi sổ cái; khi làm M5/M9/M10 phải gọi `app/services/ledger.py::post_transaction`.
* B4: `/sync/catalog` không trả giá vốn và tồn cho **mọi** vai trò (bộ đệm không chứa chúng, khớp AGENT_FRONTEND 5.2); `GET /products` ẩn `cost_price` với người không có `product.write`; `stock_quantity` trong body tạo/sửa bị từ chối `400 VALIDATION_FAILED`. Quyền ghi sản phẩm đã chuyển sang cờ `product.write`.
* B5: `id` sản phẩm do máy khách sinh (UUIDv7, tùy chọn: bỏ trống thì máy chủ sinh); gửi lại cùng `id` và cùng nội dung trả `200` với sản phẩm cũ, khác nội dung `409 DUPLICATE_REQUEST`. Bảng `products` đổi `price` → `selling_price`, `cost_price` → `purchase_price` (thêm `average_cost`), `tax_category_id` → `tax_category_code`, thêm `product_type`, `is_inventory_tracked`; bỏ cột `status`; SKU và barcode duy nhất theo cửa hàng trong số sản phẩm chưa xóa (chỉ mục từng phần). Thêm bảng `combo_components` và `PUT /products/{id}/combo`. Tồn khả dụng của combo = **số nguyên** nhỏ nhất của `floor(tồn thành phần ÷ số lượng)` (thành phần `SERVICE` không giới hạn); giá nhập và giá vốn của combo hiển thị bằng tổng giá vốn thành phần (`BR-PRD-06`). `GET /products` và chi tiết ẩn hẳn `purchase_price`, `average_cost` (trường vắng, không phải `null`) với người không có `product.write`; `PUT /products/{id}` đã bỏ (chỉ `PATCH`); trường lạ và tên cũ (`price`, `cost_price`, `status`) bị từ chối `400`. Nhật ký đổi giá ghi vào `OperationHistory` (`audit_logs`, module `PRODUCT`, `changes_summary` là JSON `{"field","before","after"}`) cho `selling_price` và `purchase_price`. Ảnh: `POST /products/{id}/images` (multipart), nén về WebP cạnh dài ≤ 1600 px và ≤ 2 MB, tối đa 5 ảnh, lưu ở `MEDIA_DIR` và phục vụ tại `/media/...` (cần sao lưu và gắn ổ đĩa bền khi triển khai). Hạn mức gói qua `app/services/quota.py::enforce_limit` (khóa `max_products`); chưa có lõi M12 nên `get_entitlements` trả rỗng (không giới hạn). `/sync/catalog` trả thêm `deleted_category_ids`, `product_type`, `components`, `image_url`; sản phẩm `STOP_SELLING` chỉ nằm trong `deleted_product_ids`. Migration chuyển dữ liệu cũ: SKU trùng (chưa xóa) được thêm hậu tố `-n`, barcode trùng chỉ giữ dòng đầu, sản phẩm có `stock_quantity` lệch tổng sổ kho được thêm dòng `StockMovement` `ref_type = 'MIGRATION'` để I-01 đúng. Chưa làm: tên danh mục duy nhất mới kiểm ở tầng ứng dụng (chưa có chỉ mục), `GET` lịch sử đổi giá chưa có API riêng, đơn hàng (M5) chưa chụp `cost_price` theo `average_cost`.

**Thứ tự:** B0 → B1 → B2/B3 song song với F0 → F1, F2 → B4 sớm (vá bảo mật) → B5 → F3, F4. B4 có thể làm ngay vì không phụ thuộc B1.

---

## 4. QUY ƯỚC DÙNG CHUNG CHO MỌI MODULE

### 4.1. Tiêu đề và định danh
* `Authorization: Bearer <accessToken>` (token 24 giờ, `D8`).
* `X-Device-Id` (tùy chọn): mã máy do ứng dụng tự sinh, để đánh dấu nguồn hóa đơn và nhật ký.
* Chứng từ tạo từ ứng dụng mang `id` (UUIDv7) do máy khách sinh. Gửi lại cùng `id` và cùng nội dung → trả kết quả cũ (HTTP 200, không ghi lại); cùng `id` khác nội dung → `409 DUPLICATE_REQUEST` (SYSTEM_SPECIFICATION 4.7).

### 4.2. Quy trình xử lý một request ghi
1. Xác thực token, so `tokenVersion` với cơ sở dữ liệu, kiểm tra người dùng `ACTIVE`, chưa xóa, chưa bị buộc đổi mật khẩu.
2. Kiểm tra cờ quyền của người dùng (vai trò + cờ cấp thêm).
3. Kiểm tra quyền sử dụng theo gói (mục 4.3).
4. Kiểm tra dữ liệu đầu vào (`400 VALIDATION_FAILED` kèm danh sách trường lỗi).
5. Thực hiện nghiệp vụ trong **một giao dịch cơ sở dữ liệu nguyên tử** (ma trận ghi bảng ở DATABASE_SPECIFICATION mục 5).
6. Ghi `OperationHistory` với các thao tác bắt buộc (`BR-SEC-05`).

### 4.3. Kiểm tra gói dịch vụ
* Mỗi API khai báo: **tính năng cần có** (ví dụ `AI_ASSISTANT`) và **có phải API ghi hay không**.
* Thuê bao `EXPIRED` hoặc `CANCELLED` đã hết kỳ: chặn mọi API ghi bằng `403 SUBSCRIPTION_READ_ONLY` (ngoại lệ: đăng nhập, đổi mật khẩu, xem, xuất dữ liệu, các API của M12). Với M1: các endpoint ghi của `accounts` (`POST /accounts`, `PATCH /accounts/{id}`, `POST /accounts/{id}/close`, `POST /accounts/{id}/adjust`, `POST /accounts/transfer`) trả `403 SUBSCRIPTION_READ_ONLY` khi hết gói (chủ dự án chốt 2026-10-29).
* Thiếu tính năng của gói: `403 ENTITLEMENT_REQUIRED` kèm tên tính năng.
* Vượt hạn mức (số nhân viên, lượt AI): `403 QUOTA_EXCEEDED` kèm hạn mức và mức dùng.
* Trạng thái `TRIAL` có đầy đủ tính năng (`BR-SUB-01`); `GRACE` vẫn ghi được.

### 4.4. Phân trang và lọc
Theo SYSTEM_SPECIFICATION 4.4: `limit` (tối đa 200; mặc định 50 ở `GET /pos/invoices` và M6; với M6, `limit` ngoài 1..200 → `400 VALIDATION_FAILED`, không tự cắt) và `cursor`; phản hồi `{items, nextCursor, total?}`. Khoảng thời gian dùng `from`, `to` (ngày `YYYY-MM-DD` theo giờ Việt Nam; máy chủ quy đổi ranh giới ngày theo `Asia/Ho_Chi_Minh`, `D3`).

### 4.7. Quy ước tên trường (`D18`)
* Thân JSON (request và response) và tham số truy vấn dùng **`snake_case`**: `selling_price`, `category_id`, `updated_since`, `low_stock`, `account_type`. Id là chuỗi UUID; thời điểm ISO-8601 UTC; tiền là số nguyên; số lượng là chuỗi thập phân.
* Quy tắc đổi tên từ các bảng API trong file này: `camelCase` → `snake_case` (`sellingPrice` → `selling_price`, `taxCategoryCode` → `tax_category_code`, `updatedSince` → `updated_since`). Mã lỗi (`error.code`) giữ nguyên chữ hoa; khung phản hồi giữ `success`, `data`, `message`, `error`, `requestId`→`request_id`.
* Ánh xạ tên đã khác nhau giữa mã hiện có và tài liệu (xác nhận khi sửa): `price` → `selling_price`; `cost_price` tách thành `purchase_price` và `average_cost`; `tax_category_id` → `tax_category_code`; `stock_quantity` chỉ đọc; `deleted_product_ids` giữ nguyên.

### 4.5. Mã chứng từ
Mã hiển thị (`invoiceCode`, `receiptCode`, `returnCode`, `adjustmentCode`, `expenseCode`) do **máy chủ** cấp, tăng dần trong cửa hàng, theo định dạng cấu hình `invoiceCodeFormat` `[CẦN DUYỆT]` (đề xuất `HD000123`, `PN000045`, `TH000007`, `KK000003`, `PC000210` cho phiếu chi và `PT` cho phiếu thu khác, mỗi tiền tố đếm riêng theo cửa hàng; chủ dự án chốt 2026-10-28, Q-17). Phiếu thu chi hủy rồi lập lại tạo phiếu mới với mã mới, mã cũ không cấp lại (chủ dự án chốt 2026-10-28, Q-16). Mã này **không** dùng làm nội dung chuyển khoản (`BR-PAY-01`).

### 4.6. Quyền theo vai trò trên màn hình điện thoại
Ứng dụng hiển thị menu theo cờ quyền do `GET /auth/me` trả về (`permissions`), nhưng **máy chủ luôn kiểm lại**. Ba vai trò dùng chung một ứng dụng (SYSTEM_SPECIFICATION 1.5). Thanh điều hướng đề xuất:

| Vai trò | Thanh điều hướng dưới |
|---|---|
| ADMIN | Tổng quan · Bán hàng · Kho · Sổ quỹ · Thêm |
| MANAGER | Tổng quan · Bán hàng · Kho · Thu chi · Thêm |
| STAFF | Bán hàng · Đổi trả · Thêm |

Không thêm tab cho M9; nhóm "Thu chi & Sổ quỹ" nằm trong menu Thêm, hiện khi có `cashbook.write`; mục "Báo cáo sổ quỹ" và "Tài khoản & Sổ quỹ" chỉ hiện khi `can_view_balances` (ADR 11.3). Tra cứu bảo hành (M6) nằm trong menu Thêm cho mọi người có `sale.create`, không có tab "Bảo hành" ở thanh dưới của STAFF hay vai trò nào (chủ dự án chốt 2026-10-30).

---

## 5. DANH MỤC MÃ LỖI

Mã lỗi là chuỗi cố định cho máy đọc; `message` tiếng Việt cho người dùng. Bảng dưới là danh mục **hiện hành**; mỗi module bổ sung mã của mình ở mục 6.

| Mã | HTTP | Ý nghĩa |
|---|:---:|---|
| `VALIDATION_FAILED` | 400 | Dữ liệu sai định dạng; `details.fields` liệt kê trường lỗi |
| `AUTH_INVALID_CREDENTIALS` | 401 | Sai email hoặc mật khẩu (không tiết lộ cái nào sai) |
| `AUTH_TOKEN_EXPIRED` | 401 | Token hết hạn, cần đăng nhập lại |
| `AUTH_TOKEN_REVOKED` | 401 | `tokenVersion` không khớp (đã khóa, đổi mật khẩu, đổi quyền) |
| `AUTH_ACCOUNT_LOCKED` | 403 | Tài khoản bị khóa hoặc khóa tạm do nhập sai nhiều lần |
| `AUTH_MUST_CHANGE_PASSWORD` | 403 | Phải đổi mật khẩu trước khi dùng các chức năng khác |
| `PERMISSION_DENIED` | 403 | Thiếu cờ quyền |
| `ENTITLEMENT_REQUIRED` | 403 | Gói hiện tại không có tính năng này |
| `SUBSCRIPTION_READ_ONLY` | 403 | Thuê bao hết hạn: chỉ xem và xuất dữ liệu |
| `QUOTA_EXCEEDED` | 403 | Vượt hạn mức của gói |
| `NOT_FOUND` | 404 | Không có hoặc không thuộc cửa hàng (không phân biệt hai trường hợp) |
| `DUPLICATE_REQUEST` | 409 | Cùng `id` chứng từ nhưng khác nội dung |
| `STATE_CONFLICT` | 409 | Trạng thái hiện tại không cho phép thao tác |
| `RATE_LIMITED` | 429 | Gọi quá nhanh |
| `AUTH_TOKEN_INVALID` | 401 | Thiếu token hoặc token sai định dạng/chữ ký |
| `INTERNAL_ERROR` | 500 | Lỗi hệ thống không lường trước |

*Mã riêng của từng module nằm ở mục 6 của module đó (mục 6.1 cho M1, 6.2 cho M2, … 6.13 cho M13), trong bảng API hoặc quy tắc riêng.*

---

## 6. ĐẶC TẢ TỪNG MODULE

---

### 6.1. MODULE M1 — CỬA HÀNG, XÁC THỰC, NHÂN SỰ & SỔ QUỸ

#### 1. Mục tiêu & phạm vi
* **Làm:** đăng ký cửa hàng (kèm chủ cửa hàng, tiền mặt mặc định, thuê bao dùng thử); đăng nhập bằng email + mật khẩu; ADMIN tạo thẳng tài khoản nhân viên, nhân viên đổi mật khẩu sau; khóa/mở khóa/xóa mềm người dùng; cờ quyền ("ủy quyền"); cấu hình cửa hàng; tài khoản tiền (tiền mặt, ngân hàng, ví) với sổ cái `AccountTransaction`, điều chỉnh quỹ, chuyển quỹ.
* **Không làm:** mời – kích hoạt hai giai đoạn, refresh token, đăng nhập bằng số điện thoại, xác minh OTP email (`D7`, `D8`, câu hỏi 6); đồng bộ số dư thật từ ngân hàng qua API `[HOÃN]` (đối soát bằng nhập sao kê thuộc M10); nhiều chi nhánh (`D6`).

#### 2. Phụ thuộc & hiện trạng
Không phụ thuộc. Mã người dùng và tài khoản **đang chạy** (xem mục 3): đối chiếu và sửa các điểm lệch dưới đây, không viết lại.

| Điểm lệch cần sửa | Hiện tại | Đích |
|---|---|---|
| Định danh đăng nhập | `username` duy nhất toàn hệ thống | Đăng nhập bằng `email` (duy nhất toàn hệ thống); `username` duy nhất theo cửa hàng |
| Tạo nhân viên | Có `/invite-staff` + `/activate` và `/register-staff` | Chỉ giữ tạo trực tiếp; bỏ mời – kích hoạt |
| Trạng thái người dùng | `ACTIVE/INACTIVE/SUSPENDED` | `ACTIVE/LOCKED` + `deletedAt` |
| Thu hồi token | Không có | Cột `tokenVersion` |
| Cờ quyền | Không có | `permissions` (jsonb), vai trò `MANAGER` |
| Quỹ | Số dư là một cột | Sổ cái `AccountTransaction` |
| Khóa chính | Số nguyên | UUIDv7 (`D1`; bước B1 mục 3.3) |

#### 3. Vai trò & cờ quyền
`user.manage`, `account.manage` chỉ ADMIN. Người có `can_view_balances` (`account.manage`, hoặc MANAGER có `cashbook.write`) **xem** danh sách tài khoản và số dư (MANAGER không sửa). STAFF, kể cả được cấp `cashbook.write`, không xem số dư; chỉ xem tên và loại tài khoản khi chọn nơi nhận tiền lúc bán (qua `GET /pos/payment-options` ở M5). Đăng nhập và đổi mật khẩu: mọi người.

#### 4. Dữ liệu
* **Ghi:** `Store`, `User`, `Account`, `AccountTransaction`, `OperationHistory`, `StoreSubscription` (tạo `TRIAL` khi đăng ký).
* **Bất biến:** I-05 (số dư = Σ dòng sổ cái, đã gồm dòng `OPENING`), I-12 (mỗi cửa hàng có đúng một thuê bao và ≥ 1 tài khoản tiền mặt hoạt động), I-13 (sổ cái chỉ ghi thêm).

#### 5. Quy tắc nghiệp vụ
`BR-CASH-01..06`, `BR-SEC-01..07`, `BR-SUB-01`, `D5`, `D7`, `D8`. Quy tắc riêng:
* **M1-R1 Đăng ký cửa hàng** sinh trong một giao dịch: `Store` (kèm `webhookKey` ngẫu nhiên), người dùng ADMIN, tài khoản `CASH` mặc định tên "Tiền mặt" (số dư đầu 0), thuê bao `TRIAL`, `defaultTaxCategoryCode` theo nhóm ngành đã chọn. Không xác minh OTP email; chỉ kiểm tra định dạng và email chưa tồn tại.
* **M1-R2 Mật khẩu** tối thiểu 8 ký tự gồm chữ hoa, chữ thường, chữ số (`BR-SEC-03`).
* **M1-R3 Khóa tạm đăng nhập:** `failedLoginCount` tăng mỗi lần sai; đủ 5 lần sai → `lockedUntil` = bây giờ + 15 phút `[NHÁP]`; đăng nhập đúng thì đặt lại về 0. Ghi `OperationHistory` khi bị khóa tạm.
* **M1-R4 Tạo nhân viên:** ADMIN nhập họ tên, email, `username`, vai trò (`MANAGER` hoặc `STAFF`), mật khẩu ban đầu; hệ thống đặt `mustChangePassword = true`. Một cửa hàng chỉ có **một ADMIN** (chủ) `[CẦN DUYỆT]`; ADMIN không bị khóa, xóa hay hạ vai trò. Kiểm tra hạn mức số nhân viên của gói (`QUOTA_EXCEEDED`).
* **M1-R5 Thu hồi token:** tăng `tokenVersion` khi khóa, mở khóa, xóa, đổi mật khẩu, đặt lại mật khẩu, đổi vai trò hoặc cờ quyền. Mỗi request so `tokenVersion` trong token với cơ sở dữ liệu.
* **M1-R6 Buộc đổi mật khẩu:** khi `mustChangePassword = true`, mọi API trừ `/auth/me` và `/auth/change-password` trả `403 AUTH_MUST_CHANGE_PASSWORD`.
* **M1-R7 Số dư tài khoản ngân hàng là số dư sổ sách** (`BR-REC-06`; đồng bộ số dư qua API ngân hàng `[HOÃN]`). Người dùng đối chiếu với số dư theo sao kê hiển thị ở M10 hoặc với ứng dụng ngân hàng và sửa bằng điều chỉnh quỹ.
* **M1-R8 Tài khoản ngân hàng** (loại `BANK`): bắt buộc `bankCode`, `accountNumber`, `accountHolder` nếu dùng tạo VietQR; (`bankCode`, `accountNumber`) duy nhất toàn hệ thống cho tài khoản chưa đóng (`BR-PAY-02`).
* **M1-R9 Điều chỉnh quỹ:** ADMIN nhập số dư thực đếm được và lý do; hệ thống tính chênh lệch và ghi một dòng `ADJUSTMENT` (chênh lệch có dấu). Cùng số dư thì từ chối (`STATE_CONFLICT`).
* **M1-R10 Chuyển quỹ:** ADMIN hoặc MANAGER có `cashbook.write` (`can_view_balances`); STAFF được cấp `cashbook.write` không chuyển quỹ (`403 PERMISSION_DENIED`); hai tài khoản khác nhau, cùng cửa hàng, đều hoạt động; số tiền là số nguyên strict `1..MAX_MONEY_VND` (10.000.000.000.000); ghi hai dòng `TRANSFER_OUT`/`TRANSFER_IN` cùng `refType = ACCOUNT_TRANSFER` và cùng `refId`; chống ghi lặp theo `id`: gửi lại cùng `id` cùng nội dung trả kết quả cũ, không ghi lần hai; cùng `id` khác nội dung `409 DUPLICATE_REQUEST` (chủ dự án chốt 2026-10-29).

#### 6. API

**Xác thực**

| Phương thức, đường dẫn | Quyền | Request chính | Response chính (`data`) |
|---|---|---|---|
| `POST /auth/register-store` | Công khai | `storeName`, `businessType`, `taxCode?`, `adminName`, `email`, `password`, `phone?` | `accessToken`, `expiresAt`, `user`, `store`, `subscription` |
| `POST /auth/login` | Công khai | `email`, `password`, `deviceId?` | `accessToken`, `expiresAt`, `mustChangePassword`, `user` (kèm `permissions` hiệu lực), `subscription` (trạng thái, gói, hạn) |
| `GET /auth/me` | Đăng nhập | — | `user`, `permissions`, `can_view_balances` (boolean), `can_manage_expense_categories` (boolean: ADMIN, hoặc MANAGER có `cashbook.write`), `store`, `subscription`, `entitlements`, `usage` |
| `POST /auth/change-password` | Đăng nhập | `currentPassword`, `newPassword` | `accessToken` mới (tăng `tokenVersion`, máy hiện tại không bị đăng xuất); `mustChangePassword = false` |

**Nhân sự**

| Phương thức, đường dẫn | Quyền | Request chính | Response chính |
|---|---|---|---|
| `GET /users` | `user.manage` | lọc `status`, `role`, `q` | danh sách người dùng |
| `POST /users` | `user.manage` | `fullName`, `email`, `username`, `role`, `password`, `phone?`, `permissions?` | người dùng (đặt `mustChangePassword = true`) |
| `GET /users/{id}` | `user.manage` | — | chi tiết kèm `permissions` hiệu lực |
| `PATCH /users/{id}` | `user.manage` | `fullName?`, `phone?`, `role?`, `permissions?` | người dùng; tăng `tokenVersion` nếu đổi vai trò/quyền |
| `POST /users/{id}/lock` / `unlock` | `user.manage` | `reason?` | người dùng; `lock` tăng `tokenVersion` |
| `POST /users/{id}/reset-password` | `user.manage` | `newPassword` | `mustChangePassword = true`; tăng `tokenVersion` |
| `DELETE /users/{id}` | `user.manage` | — | xóa mềm; tăng `tokenVersion` |

**Cửa hàng**

| Phương thức, đường dẫn | Quyền | Nội dung |
|---|---|---|
| `GET /store` | Đăng nhập | Thông tin cửa hàng (không trả khóa/bí mật webhook cho vai trò khác ADMIN) |
| `PATCH /store` | `user.manage` | `name`, `taxCode`, `businessType`, `defaultTaxCategoryCode`, `taxFilingPeriod`, `address`, `phone`, `email` |
| `GET /store/settings` | Đăng nhập | Cấu hình (`Store.settings`) |
| `PUT /store/settings` | `user.manage` | Cập nhật khóa cấu hình (DATABASE_SPECIFICATION mục 7), kiểm giá trị |

**Tài khoản tiền**

| Phương thức, đường dẫn | Quyền | Request chính | Response chính |
|---|---|---|---|
| `GET /accounts` | người có `can_view_balances` (`account.manage`, hoặc MANAGER có `cashbook.write`; chỉ xem); STAFF được cấp `cashbook.write` nhận `403` | lọc `accountType`, `status` | danh sách kèm `currentBalance` |
| `POST /accounts` | `account.manage` | `name`, `accountType`, `openingBalance` (số nguyên strict, `≤ MAX_MONEY_VND`), `isDefault?`, `allowNegative?`, `feeRate?`, thông tin ngân hàng (nếu `BANK`) | tài khoản; nếu `openingBalance ≠ 0` ghi dòng `OPENING` |
| `GET /accounts/summary` | người có `can_view_balances` (như `GET /accounts`) | — | tổng tiền mặt, tổng ngân hàng, tổng ví, tổng cộng |
| `GET /accounts/{id}` | người có `can_view_balances` | — | chi tiết |
| `PATCH /accounts/{id}` | `account.manage` | `name?`, thông tin ngân hàng, `isDefault?`, `allowNegative?`, `feeRate?`, `status?` (`ACTIVE`/`INACTIVE`) | tài khoản |
| `POST /accounts/{id}/close` | `account.manage` | — | `status = CLOSED`; chỉ khi số dư = 0 (`ACCOUNT_NOT_EMPTY`) |
| `POST /accounts/{id}/adjust` | `account.manage` | `id` (UUID), `actualBalance` (số nguyên strict, `≤ MAX_MONEY_VND`), `reason` | giao dịch `ADJUSTMENT` |
| `GET /accounts/{id}/transactions` | người có `can_view_balances` | `from`, `to`, `txnType`, `cursor` | dòng sổ cái, có `balanceAfter` |
| `POST /accounts/transfer` | `cashbook.write` và `can_view_balances` (ADMIN, MANAGER); STAFF được cấp nhận `403 PERMISSION_DENIED` | `id`, `fromAccountId`, `toAccountId`, `amount` (số nguyên strict `1..MAX_MONEY_VND`), `note?` | hai dòng sổ cái; chống ghi lặp theo `id`: cùng `id` cùng nội dung trả kết quả cũ, khác nội dung `409 DUPLICATE_REQUEST` |

Mọi trường chữ của `accounts` từ chối ký tự điều khiển và ký tự bidi (`400 VALIDATION_FAILED`). Các endpoint ghi (`POST /accounts`, `PATCH`, `close`, `adjust`, `transfer`) trả `403 SUBSCRIPTION_READ_ONLY` khi hết gói (chủ dự án chốt 2026-10-29).

**Mã lỗi riêng M1:** `EMAIL_ALREADY_USED` (409), `USERNAME_ALREADY_USED` (409), `PASSWORD_WEAK` (400), `STAFF_PROTECTED` (422: không khóa/xóa/hạ vai trò ADMIN, không tự khóa mình), `ACCOUNT_NOT_EMPTY` (422), `ACCOUNT_CLOSED` (422), `BANK_ACCOUNT_DUPLICATE` (409), `ACCOUNT_BALANCE_INSUFFICIENT` (422), `ACCOUNT_SAME_TRANSFER` (422).

#### 7. Luồng chính & ngoại lệ
1. **Chủ mở cửa hàng:** đăng ký → nhận token và thuê bao `TRIAL` 14 ngày `[NHÁP]` → thêm tài khoản ngân hàng nhận VietQR → thêm sản phẩm (M2).
2. **Thêm nhân viên:** ADMIN tạo tài khoản với mật khẩu tạm, đưa cho nhân viên; nhân viên đăng nhập → bị buộc đổi mật khẩu → dùng bình thường.
3. **Mất điện thoại hoặc nhân viên nghỉ việc:** ADMIN khóa tài khoản → `tokenVersion` tăng → mọi token cũ bị từ chối ở request kế tiếp (`AUTH_TOKEN_REVOKED`).
4. **Quên mật khẩu:** nhân viên nhờ ADMIN đặt lại. ADMIN quên mật khẩu: `[CẦN DUYỆT]` (xem mục 9).
5. **Lệch quỹ tiền mặt:** ADMIN đếm tiền, nhập số thực → hệ thống ghi chênh lệch và lý do.
6. **Gói hết hạn:** các API ghi bị chặn `SUBSCRIPTION_READ_ONLY`, riêng đăng nhập, đổi mật khẩu và xem vẫn dùng được.

#### 8. Màn hình trên điện thoại
* **Mọi vai trò:** đăng nhập, đổi mật khẩu (bắt buộc ở lần đầu), hồ sơ, khóa ứng dụng PIN/sinh trắc (`BR-SEC-07`).
* **ADMIN:** đăng ký cửa hàng; quản lý nhân viên (danh sách, thêm, khóa, đặt lại mật khẩu, bật/tắt từng cờ quyền); cấu hình cửa hàng; danh sách tài khoản và thẻ tổng hợp số dư; thêm/sửa/đóng tài khoản; điều chỉnh quỹ; chuyển quỹ; lịch sử sổ cái từng tài khoản.
* **MANAGER:** xem danh sách tài khoản và số dư (chỉ xem); chuyển quỹ khi có `cashbook.write`.
* **Hiển thị theo `can_view_balances`:** hàng "Tài khoản & Sổ quỹ", danh sách tài khoản, thẻ tổng số dư và lịch sử sổ cái chỉ hiện khi `can_view_balances`.
* Bỏ màn "Kích hoạt tài khoản nhân viên" của bản cũ.

#### 9. Gói dịch vụ & hạn mức
Số nhân viên tối đa theo gói (`UsageCounter` không cần; đếm trực tiếp người dùng chưa xóa). Số tài khoản tiền: không giới hạn ở V1 `[NHÁP]`.

#### 10. Tiêu chuẩn nghiệm thu
1. Đăng ký cửa hàng thành công tạo đủ: `Store`, ADMIN, một tài khoản tiền mặt mặc định, thuê bao `TRIAL`; email đã tồn tại bị từ chối `EMAIL_ALREADY_USED`.
2. ADMIN tạo nhân viên A (STAFF). A đăng nhập, gọi bất kỳ API nghiệp vụ nào → `AUTH_MUST_CHANGE_PASSWORD`; sau khi đổi mật khẩu dùng bình thường. Hai cửa hàng khác nhau tạo được hai nhân viên cùng `username` nhưng khác email.
3. ADMIN khóa A khi A đang đăng nhập → request kế tiếp của A trả `AUTH_TOKEN_REVOKED`/`AUTH_ACCOUNT_LOCKED`.
4. Đăng nhập sai 5 lần liên tiếp → bị khóa tạm 15 phút; đúng mật khẩu sau thời gian đó thì vào được và bộ đếm về 0.
5. STAFF gọi `GET /accounts` → `PERMISSION_DENIED`; MANAGER gọi được nhưng `POST /accounts` bị từ chối; ADMIN làm được cả hai. STAFF được cấp `cashbook.write` gọi `GET /accounts` hoặc `POST /accounts/transfer` → `PERMISSION_DENIED`.
6. Tạo tài khoản tiền mặt số dư đầu 5.000.000 → có một dòng `OPENING`; chi 1.500.000 (qua M9) → số dư 3.500.000 và tổng các dòng sổ cái (gồm dòng `OPENING`) bằng đúng số dư (I-05).
7. Điều chỉnh số dư từ 3.500.000 về 3.400.000 → sinh dòng `ADJUSTMENT` −100.000 kèm lý do, có bản ghi `OperationHistory`.
8. Đóng tài khoản còn số dư → `ACCOUNT_NOT_EMPTY`; số dư 0 thì đóng được và không dùng được cho chứng từ mới.
9. Chuyển quỹ 2.000.000 từ tiền mặt sang ngân hàng → hai dòng sổ cái cùng `refId`, tổng số dư toàn cửa hàng không đổi. 30 lượt chuyển quỹ song song cùng `id` → một lần ghi, sổ cái 2 dòng; cùng `id` khác nội dung → `DUPLICATE_REQUEST`. `amount` sai kiểu hoặc > `MAX_MONEY_VND` → `VALIDATION_FAILED`; `openingBalance`, `actualBalance` sai kiểu hoặc vượt cận, hoặc trường chữ có ký tự điều khiển/bidi → `VALIDATION_FAILED`. Đặt thuê bao `EXPIRED`: `POST /accounts`, `adjust`, `transfer` → `SUBSCRIPTION_READ_ONLY`.
10. Truy cập dữ liệu cửa hàng khác bằng id đoán được → `NOT_FOUND`.

#### 11. Rủi ro, chuyển đổi, câu hỏi mở
* Chuyển khóa số nguyên sang UUID, `username` unique toàn cục sang theo cửa hàng, thêm `tokenVersion`, đổi trạng thái người dùng: cần migration có dữ liệu thử.
* Xóa hoặc vô hiệu hóa đường `/invite-staff` và `/activate` trong mã cũ; bỏ màn kích hoạt ở ứng dụng.
* Một ADMIN mỗi cửa hàng và cách khôi phục khi ADMIN quên mật khẩu: `[CẦN DUYỆT]`.
* Số lần sai và thời gian khóa tạm: `[NHÁP]`.

---

### 6.2. MODULE M2 — DANH MỤC, SẢN PHẨM, COMBO, LÔ & SỔ KHO

#### 1. Mục tiêu & phạm vi
* **Làm:** danh mục (**một cấp**, mỗi sản phẩm thuộc một danh mục, `D17`); sản phẩm `GOODS`/`SERVICE`/`COMBO`; mã vạch (quét bằng camera); bảo hành và hạn dùng theo sản phẩm; combo; lô và hạn dùng (chỉ đọc, lô sinh từ phiếu nhập); **sổ kho `StockMovement`** (nguồn của tồn kho, `D4`); ảnh sản phẩm; tải danh mục về máy để mở nhanh.
* **Không làm:** nhập kho trực tiếp từ màn sản phẩm (tồn chỉ đổi qua chứng từ, `BR-PRD-02`); in nhãn mã vạch `[HOÃN]` (không có máy in); sản phẩm theo biến thể (size, màu) — chưa có trong spec.

#### 2. Phụ thuộc & hiện trạng
Phụ thuộc M1, M12. Backend đã có CRUD sản phẩm, danh mục phẳng, lô, sổ kho (đọc), `/sync/catalog` và test; còn các điểm lệch ở mục 3.2 (khóa nhập tồn tay, che giá vốn ở đồng bộ, combo, `product_type`, tên trường, cursor). Sản phẩm đã giữ `tax_category_id` thay vì thuế suất (đúng `BR-PRD-05`). Frontend: màn hình rỗng, đệm Room theo mẫu cũ (viết lại theo AGENT_FRONTEND 5.2).

#### 3. Vai trò & cờ quyền
Xem danh mục và giá bán: mọi vai trò. Tạo/sửa sản phẩm, combo: `product.write` (ADMIN, MANAGER; STAFF khi được ủy quyền). **Xem giá nhập, giá vốn (`purchasePrice`, `averageCost`), lô và sổ kho cũng theo cờ `product.write`**: ADMIN và MANAGER mặc định có; STAFF chỉ thấy khi ADMIN cấp cờ này (ủy quyền); STAFF không có cờ thì **không thấy** các trường và API đó. *(Cập nhật 2026-10-27, quyết định của chủ dự án: bỏ ràng buộc "chỉ MANAGER, ADMIN" ở bản trước, vì ủy quyền `product.write` cho STAFF hiện là việc ADMIN chủ động cấp; kết quả QA B-01.)*

#### 4. Dữ liệu
* **Ghi:** `Category`, `Product`, `ProductImage`, `ComboComponent`, `OperationHistory`.
* **Đọc:** `InventoryBatch`, `StockMovement` (do M3, M5, M8 ghi).
* **Bất biến:** I-01, I-02, I-04.

#### 5. Quy tắc nghiệp vụ
`BR-PRD-01..10`. Quy tắc riêng:
* **M2-R1 Tồn khởi tạo luôn 0.** Cửa hàng đang có hàng nhập bằng phiếu kiểm kê loại `OPENING_BALANCE` (M8) hoặc phiếu nhập (M3).
* **M2-R2 SKU:** nếu bỏ trống thì máy chủ sinh theo định dạng nội bộ; duy nhất theo cửa hàng (sản phẩm chưa xóa). **SKU và barcode không phân biệt hoa thường** khi kiểm trùng và khi tra cứu (`ABC-1` và `abc-1` là cùng một mã); giá trị lưu giữ nguyên cách người dùng nhập. Trùng trả `409` theo mã lỗi hiện có của M2. *(Cập nhật 2026-10-27, kết quả QA B-02.)*
* **M2-R3 Đổi `productType` sau khi đã có `StockMovement` hoặc đã bán: không cho phép** (`STATE_CONFLICT`).
* **M2-R4 Đổi `trackExpiry`/`trackWarranty` khi đã có tồn:** `trackExpiry` bật mới khi tồn = 0; `trackWarranty` đổi chỉ ảnh hưởng đơn bán sau đó (đã chụp snapshot).
* **M2-R5 Sửa giá:** sửa `sellingPrice` có ghi `OperationHistory` (giá trước/sau); không ảnh hưởng hóa đơn cũ (đã chụp). Sửa `purchasePrice` không đổi `averageCost` (chỉ phiếu nhập mới đổi).
* **M2-R6 Combo:** thành phần chỉ là `GOODS`/`SERVICE`, không lồng combo; sửa thành phần chỉ ảnh hưởng đơn bán sau đó. Tồn khả dụng của combo tính lúc truy vấn, không lưu.
* **M2-R7 Ngừng kinh doanh** (`STOP_SELLING`): ẩn khỏi POS, vẫn xem được lịch sử. Xóa mềm chỉ khi không còn tồn (nếu còn thì yêu cầu ngừng kinh doanh).
* **M2-R8 Nhóm thuế mặc định:** sản phẩm mới lấy `Store.defaultTaxCategoryCode`, người có quyền đổi được; giá trị phải tồn tại trong `TaxCategory` hiệu lực.
* **M2-R9 Danh mục:** **một cấp** (không danh mục cha), tên duy nhất trong cửa hàng (chưa xóa); mỗi sản phẩm tối đa một danh mục (`category_id`, có thể trống); không xóa danh mục còn sản phẩm (`CATEGORY_NOT_EMPTY`). Cần nhiều cấp hoặc nhiều danh mục mỗi sản phẩm: bàn lại sau V1.
* **M2-R10 Ảnh:** tối đa 5 ảnh mỗi sản phẩm, mỗi ảnh ≤ 2 MB sau nén `[NHÁP]`.

#### 6. API

**Danh mục**

| Phương thức, đường dẫn | Quyền | Nội dung |
|---|---|---|
| `GET /categories` | Đăng nhập | Danh sách danh mục |
| `POST /categories` | `product.write` | `name`, `description?` |
| `PATCH /categories/{id}` | `product.write` | Sửa tên, mô tả, trạng thái |
| `DELETE /categories/{id}` | `product.write` | Chỉ khi trống (`CATEGORY_NOT_EMPTY`) |

**Sản phẩm**

| Phương thức, đường dẫn | Quyền | Request chính | Response chính |
|---|---|---|---|
| `GET /products` | Đăng nhập | `q` (tên, SKU), `categoryId`, `productType`, `businessStatus`, `lowStock=true`, `nearExpiry=true`, `cursor` | danh sách; **ẩn giá nhập, giá vốn với người không có quyền** |
| `GET /products/by-barcode/{barcode}` | Đăng nhập | — | sản phẩm (dùng khi quét camera). **Trả cả sản phẩm `STOP_SELLING`** (chưa xóa) kèm `business_status`; không trả sản phẩm đã xóa mềm. Việc chặn bán sản phẩm ngừng kinh doanh nằm ở bước chốt đơn (M5, `PRODUCT_NOT_SELLABLE`); ứng dụng dựa vào `business_status` để chặn thêm vào giỏ. So khớp barcode không phân biệt hoa thường |
| `POST /products` | `product.write` | `id` (UUID), `sku?`, `barcode?`, `name`, `unit?`, `productType`, `sellingPrice`, `purchasePrice?`, `minStockAlert?`, `taxCategoryCode?`, `trackWarranty?`, `warrantyDays?`, `trackExpiry?`, `categoryId?` | sản phẩm (tồn = 0) |
| `GET /products/{id}` | Đăng nhập | — | chi tiết, kèm thành phần combo, tồn khả dụng |
| `PATCH /products/{id}` | `product.write` | các trường như trên, `businessStatus?` | sản phẩm; ghi nhật ký khi đổi giá |
| `DELETE /products/{id}` | `product.write` | — | xóa mềm |
| `PUT /products/{id}/combo` | `product.write` | `components[{productId, quantity}]` (thay toàn bộ) | combo |
| `POST /products/{id}/images` | `product.write` | tệp ảnh (multipart) | `imageId`, `url` |
| `DELETE /products/{id}/images/{imageId}` | `product.write` | — | — |
| `GET /products/{id}/batches` | `product.write` hoặc `stock.count` (phản hồi không có giá vốn; màn kiểm kê cần) | `onlyAvailable?` | các lô còn tồn, hạn dùng |
| `GET /products/{id}/stock-movements` | `product.write` (ADMIN, MANAGER; STAFF khi được ủy quyền) | `from`, `to`, `movementType`, `cursor` | dòng sổ kho, có `balanceAfter` |
| `GET /sync/catalog` | Đăng nhập | `updatedSince` (thời điểm ISO) | sản phẩm, danh mục thay đổi, kèm danh sách đã xóa/ngừng bán (bản **đệm để mở nhanh**, mọi giao dịch vẫn kiểm lại ở máy chủ) |

**Mã lỗi riêng M2:** `SKU_ALREADY_USED` (409), `BARCODE_ALREADY_USED` (409), `PRODUCT_TYPE_LOCKED` (409), `COMBO_INVALID_COMPONENT` (422: lồng combo, thành phần trùng, thành phần không tồn tại), `CATEGORY_NOT_EMPTY` (422), `TAX_CATEGORY_UNKNOWN` (422), `PRODUCT_HAS_STOCK` (422: xóa khi còn tồn), `CATEGORY_NAME_ALREADY_USED` (409), `IMAGE_LIMIT_EXCEEDED` (422: quá 5 ảnh), `IMAGE_INVALID` (422: không phải ảnh JPEG/PNG/WebP), `IMAGE_TOO_LARGE` (413: tệp tải lên quá 10 MB hoặc còn quá 2 MB sau nén).

#### 7. Luồng chính & ngoại lệ
1. **Thêm hàng bằng camera:** quét mã vạch → nếu đã có trong cửa hàng thì mở sản phẩm; nếu chưa thì mở form thêm với mã vạch điền sẵn.
2. **Thêm nhanh khi đang nhập hàng (M3):** tạo sản phẩm ngay trong phiếu nhập, yêu cầu `product.write` hoặc được ủy quyền.
3. **Hàng có hạn dùng:** bật `trackExpiry`; từ đó phiếu nhập bắt buộc nhập số lô và hạn.
4. **Hàng ngừng bán:** chuyển `STOP_SELLING`, không thấy ở POS nhưng vẫn tra cứu và đổi trả được.

#### 8. Màn hình trên điện thoại
* **ADMIN, MANAGER (và STAFF khi được ủy quyền):** danh sách hàng (lọc: danh mục, hàng thường, combo, dịch vụ, sắp hết, cận hạn), form thêm/sửa (tồn khóa cứng ở 0), chọn linh kiện combo, quét mã vạch bằng camera, chụp/tải ảnh, xem sổ kho và các lô.
* **STAFF:** xem danh sách và giá bán, tra nhanh bằng quét hoặc tìm tên.

#### 9. Gói dịch vụ & hạn mức
Số sản phẩm tối đa theo gói `[NHÁP]` (nếu có); kiểm khi tạo (`QUOTA_EXCEEDED`).

#### 10. Tiêu chuẩn nghiệm thu
1. Tạo hàng `GOODS` giá 150.000, nhóm thuế phân phối hàng hóa: tồn hiển thị 0, ô tồn không sửa được; không có trường thuế suất trên sản phẩm.
2. Tạo dịch vụ: `isInventoryTracked = false`; thêm vào phiếu nhập bị từ chối.
3. Tạo combo gồm 1 chuột + 1 bàn phím: tồn khả dụng = nhỏ nhất của (tồn thành phần ÷ số lượng); thêm combo vào combo khác bị `COMBO_INVALID_COMPONENT`.
4. Quét mã vạch đã có → mở đúng sản phẩm; mã chưa có → form thêm điền sẵn mã; trùng barcode trong cùng cửa hàng → `BARCODE_ALREADY_USED`.
5. Sửa giá bán 150.000 → 160.000: có bản ghi nhật ký (trước/sau); hóa đơn cũ giữ giá cũ.
6. STAFF gọi `GET /products`: không thấy `purchasePrice`, `averageCost`; gọi `POST /products` → `PERMISSION_DENIED` (trừ khi được ủy quyền).
7. Sau khi có 3 phiếu nhập và 2 hóa đơn, tổng `StockMovement` của sản phẩm bằng đúng `stockQuantity` (I-01).
8. `GET /sync/catalog?updatedSince=...` chỉ trả sản phẩm thay đổi sau thời điểm đó và danh sách đã xóa.

#### 11. Rủi ro, chuyển đổi, câu hỏi mở
* Chuyển cột thuế khỏi sản phẩm: migration phải map `vatTaxRate`/`pitTaxRate` cũ về một `TaxCategory` tương ứng; sản phẩm có thuế suất lẻ cần rà soát tay.
* Tồn hiện có trong cơ sở dữ liệu cũ: nhập bằng phiếu `OPENING_BALANCE` để có sổ kho khởi điểm.
* Giá trị `[NHÁP]`: số cấp danh mục, số ảnh, kích thước ảnh, hạn mức sản phẩm theo gói.

---

### 6.3. MODULE M3 — NHÀ CUNG CẤP & NHẬP KHO

#### 1. Mục tiêu & phạm vi
* **Làm:** quản lý nhà cung cấp; lập phiếu nhập (tăng tồn, cập nhật giá vốn bình quân, tạo lô và hạn dùng); trả ngay một phần từ tài khoản tiền, phần còn lại thành nợ nhà cung cấp (nợ được tạo ở đây, quản lý ở M7); hủy phiếu trong điều kiện hẹp.
* **Không làm:** đặt hàng nhà cung cấp (purchase order), trả hàng cho nhà cung cấp, sửa phiếu đã hoàn tất (ngoài phạm vi, `BR-PUR-04`).

#### 2. Phụ thuộc & hiện trạng
Phụ thuộc M1, M2. Backend có model nhập kho và nợ nhà cung cấp nhưng tên khác (`PurchaseOrder`...): đối chiếu logic, **đổi tên theo `ImportReceipt`** khi migrate và bổ sung sổ kho, sổ cái, giá vốn bình quân. Frontend: giữ chỗ.

#### 3. Vai trò & cờ quyền
`import.create` (ADMIN, MANAGER; STAFF **chỉ khi được ủy quyền**). Xem phiếu nhập và nhà cung cấp: người có `import.create` hoặc `debt.pay`. Xem giá nhập: chỉ người có quyền trên.

#### 4. Dữ liệu
* **Ghi (một giao dịch):** `ImportReceipt`, `ImportReceiptDetail`, `InventoryBatch`, `StockMovement` (`IMPORT_IN`), `Product` (`stockQuantity`, `averageCost`, `purchasePrice`), `AccountTransaction` (trả ngay), `SupplierDebt`, `Supplier.currentDebt`, `OperationHistory` (khi hủy).
* **Bất biến:** I-01, I-02, I-05, I-07.

#### 5. Quy tắc nghiệp vụ
`BR-PUR-01..04`, `BR-PRD-06`, `BR-PRD-07`, `BR-CASH-01`. Quy tắc riêng:
* **M3-R1** Phiếu có ≥ 1 dòng, mỗi dòng: sản phẩm `GOODS` (không `SERVICE`, không `COMBO`), số lượng > 0, đơn giá nhập ≥ 0. `thành tiền = số lượng × đơn giá`, làm tròn nửa lên về VNĐ. **Thành tiền đã làm tròn chỉ dùng cho tổng phiếu, công nợ và sổ cái; không dùng để tính giá vốn** (xem M3-R3). *(Cập nhật 2026-10-27, quyết định của chủ dự án; QA M3-B01.)*
* **M3-R2** Sản phẩm `trackExpiry`: dòng bắt buộc `batchCode` và `expiryDate` (không ở quá khứ). Nhập lại cùng số lô của cùng sản phẩm thì cộng vào lô đó.
* **M3-R3 Giá vốn:** áp công thức `BR-PRD-06` theo thứ tự các dòng: `giá vốn mới = (tồn cũ × giá vốn cũ + số lượng nhập × đơn giá nhập) ÷ (tồn cũ + số lượng nhập)`, **làm tròn nửa lên về VNĐ một lần ở kết quả cuối; không dùng thành tiền dòng đã làm tròn** (ví dụ nhập 0,003 × 1 rồi 0,007 × 3 cho giá vốn 2, không phải 0). Tồn cũ ≤ 0 thì giá vốn = đơn giá nhập. Khi hủy phiếu, giá vốn được phát lại bằng đúng công thức này trên sổ kho còn hiệu lực. `Product.purchasePrice` = đơn giá nhập gần nhất. Mỗi `StockMovement` ghi `unitCost`.
* **M3-R4 Thanh toán:** `0 ≤ paidAmount ≤ totalAmount`. `paidAmount > 0` bắt buộc `accountId` (tài khoản chi, đang hoạt động, đủ số dư trừ khi cho phép âm). `debtAmount = totalAmount − paidAmount`; `> 0` thì tạo đúng **một** `SupplierDebt` (`dueDate` tùy chọn).
* **M3-R5 Thời điểm nhập** (`importTime`) mặc định lúc tạo; cho phép chọn quá khứ gần (không quá 30 ngày `[NHÁP]`) nhưng không ở tương lai.
* **M3-R6 Hủy phiếu** (`BR-PUR-04`) chỉ khi: chưa có khoản trả nợ nào, và hàng của các lô chưa bị tiêu thụ (tồn lô hiện tại bằng số nhập). Hủy sinh `StockMovement` `IMPORT_CANCEL_OUT`, hoàn tiền trả ngay vào tài khoản (dòng sổ cái đối ứng), hủy `SupplierDebt`; bắt buộc lý do, ghi nhật ký. Ngoài điều kiện này: xử lý bằng kiểm kê (M8).
* **M3-R7 Nhà cung cấp:** xóa mềm; không xóa khi còn nợ hoặc có phiếu nhập chưa hủy (chỉ chuyển `INACTIVE`).

#### 6. API

| Phương thức, đường dẫn | Quyền | Request chính | Response chính |
|---|---|---|---|
| `GET /suppliers` | `import.create` hoặc `debt.pay` | `q`, `hasDebt?`, `status`, `cursor` | danh sách, có `currentDebt` |
| `POST /suppliers` | `import.create` | `name`, `phone?`, `email?`, `address?`, `note?` | nhà cung cấp |
| `GET /suppliers/{id}` | như trên | — | chi tiết, các phiếu nhập gần đây, nợ |
| `PATCH /suppliers/{id}` | `import.create` | các trường trên, `status?` | nhà cung cấp |
| `DELETE /suppliers/{id}` | `import.create` | — | xóa mềm (`SUPPLIER_HAS_DEBT` nếu còn nợ) |
| `POST /import-receipts` | `import.create` | `id` (UUID), `supplierId`, `importTime?`, `lines[{productId, quantity, unitPrice, batchCode?, expiryDate?}]`, `paidAmount`, `accountId?`, `dueDate?`, `note?` | phiếu (`receiptCode`, `totalAmount`, `paidAmount`, `debtAmount`), `supplierDebtId?` |
| `GET /import-receipts` | `import.create` hoặc `debt.pay` | `supplierId`, `from`, `to`, `status`, `cursor` | danh sách |
| `GET /import-receipts/{id}` | như trên | — | chi tiết dòng, lô, khoản nợ |
| `POST /import-receipts/{id}/cancel` | `import.create` | `reason` | phiếu `CANCELLED` |
| `GET /import-receipts/payment-accounts` | `import.create` | — | tài khoản `ACTIVE` để chi: `id`, `name`, `account_type`, `bank_name`, `is_default`, `status`; **không** có số dư |

**Mã lỗi riêng M3:** `SUPPLIER_HAS_DEBT` (422), `IMPORT_LINE_INVALID_PRODUCT` (422: dịch vụ/combo), `IMPORT_BATCH_REQUIRED` (422), `IMPORT_PAID_EXCEEDS_TOTAL` (422), `IMPORT_CANNOT_CANCEL` (422, `details.reason`: `DEBT_PAID`, `STOCK_CONSUMED`), `ACCOUNT_BALANCE_INSUFFICIENT` (422).

#### 7. Luồng chính & ngoại lệ
1. **Nhập 10 triệu, trả ngay 4 triệu bằng tiền mặt:** tồn tăng, giá vốn cập nhật, két giảm 4 triệu, tạo nợ 6 triệu cho nhà cung cấp.
2. **Nhập hàng mới chưa có trong danh mục:** thêm nhanh sản phẩm ngay trong phiếu (cần `product.write` hoặc ủy quyền).
3. **Nhập hàng có hạn dùng:** bắt buộc số lô và hạn; lô sắp hết hạn hiện ở cảnh báo của M2.
4. **Nhập nhầm số lượng:** nếu hàng chưa bán và chưa trả nợ → hủy phiếu và lập lại; nếu đã bán một phần → kiểm kê điều chỉnh.
5. **Gửi lại phiếu do mạng chập chờn:** cùng `id` → trả phiếu cũ, không nhập hai lần.

#### 8. Màn hình trên điện thoại
* Danh sách nhà cung cấp (tên, số nợ hiện tại), thêm/sửa.
* Lập phiếu nhập: chọn nhà cung cấp → quét/tìm sản phẩm, nhập số lượng, đơn giá, số lô, hạn dùng → ô "Trả ngay" (tự hiện "Còn nợ") → chọn tài khoản chi (danh sách lấy từ `GET /import-receipts/payment-accounts`, không hiện số dư) → xem lại → lưu.
* Lịch sử phiếu nhập, chi tiết, hủy (kèm lý do).

#### 9. Gói dịch vụ & hạn mức
Mọi gói có nhập kho. Giới hạn số nhà cung cấp: không `[NHÁP]`.

#### 10. Tiêu chuẩn nghiệm thu
1. Phiếu nhập 10.000.000, trả ngay 4.000.000 tiền mặt (két có 5.000.000): tồn tăng đúng số lượng; két còn 1.000.000; `Supplier.currentDebt` tăng 6.000.000; có đúng một `SupplierDebt` `UNPAID`/`PARTIAL` còn 6.000.000.
2. Nhập 10 cái giá 100.000 khi đang tồn 10 cái giá vốn 80.000: giá vốn mới = 90.000; `StockMovement` ghi `unitCost` 100.000 cho dòng nhập.
3. Sản phẩm có hạn dùng thiếu số lô → `IMPORT_BATCH_REQUIRED`; có số lô → tạo `InventoryBatch` đúng hạn, tổng lô bằng tồn (I-02).
4. `paidAmount` lớn hơn tổng → `IMPORT_PAID_EXCEEDS_TOTAL`; chọn tài khoản không đủ số dư → `ACCOUNT_BALANCE_INSUFFICIENT`.
5. Hủy phiếu khi chưa bán, chưa trả nợ: tồn, két, nợ nhà cung cấp trở về như trước phiếu; hủy khi đã có một khoản trả nợ → `IMPORT_CANNOT_CANCEL`.
6. Gửi hai lần cùng `id` phiếu: chỉ nhập một lần.
7. STAFF không được ủy quyền gọi `POST /import-receipts` → `PERMISSION_DENIED`; được ủy quyền thì tạo được.

#### 11. Rủi ro, chuyển đổi, câu hỏi mở
* Điều kiện "hàng chưa bị tiêu thụ" kiểm theo lô; với hàng không theo dõi lô cần định nghĩa bằng số lượng bán sau thời điểm nhập (`[CẦN DUYỆT]` có cho hủy nếu tồn hiện tại ≥ số lượng nhập hay không).
* Giới hạn lùi ngày nhập (30 ngày): `[NHÁP]`.

---

### 6.4. MODULE M4 — KHÁCH HÀNG & VOUCHER

#### 1. Mục tiêu & phạm vi
* **Làm:** danh bạ khách hàng (không công nợ), điểm tích lũy hiện có, voucher giảm giá (phần trăm hoặc số tiền) với điều kiện có cấu trúc, kiểm tra voucher trước khi bán.
* **Không làm:** công nợ khách (cấm theo nghiệp vụ); lịch sử biến động điểm riêng (không có bảng, truy theo hóa đơn); chương trình khuyến mãi theo sản phẩm hay mua X tặng Y.

#### 2. Phụ thuộc & hiện trạng
Phụ thuộc M1. Backend chưa xác nhận có; coi như làm mới.

#### 3. Vai trò & cờ quyền
Xem, tra khách và kiểm voucher khi bán: mọi vai trò. Tạo/sửa khách: mọi vai trò có `sale.create` (nhập khách ngay tại quầy). Tạo/sửa/ngừng voucher: ADMIN, MANAGER (`discount.manual`). Xóa khách: ADMIN, MANAGER.

#### 4. Dữ liệu
* **Ghi:** `Customer`, `Voucher`. `Voucher.usedCount` và `Customer.loyaltyPoints` do M5/M8 cập nhật trong giao dịch bán/trả.
* **Bất biến:** I-08 (điểm không âm, chỉ đổi cùng giao dịch với hóa đơn/đổi trả).

#### 5. Quy tắc nghiệp vụ
`BR-POS-03`, `BR-RET-02`. Quy tắc riêng:
* **M4-R1 Khách:** `phone` duy nhất trong cửa hàng khi có (khách chưa xóa); `name` bắt buộc. Khách lẻ không cần khai báo (hóa đơn không bắt buộc có khách).
* **M4-R2 Điểm tích lũy:** tích điểm khi hóa đơn `COMPLETED` theo cấu hình `loyaltyEarnPerAmount`; dùng điểm giảm giá theo `loyaltyRedeemValue` (`DATABASE_SPECIFICATION` mục 7). Cả hai `[CẦN DUYỆT]`; nếu để trống thì tắt tính năng điểm. Không dùng quá số điểm đang có.
* **M4-R3 Voucher:** `code` duy nhất theo cửa hàng (không phân biệt hoa/thường); `discountType` `PERCENT` (kèm `maxDiscountAmount`) hoặc `FIXED_AMOUNT`; điều kiện: `minOrderAmount`, `usageLimit`, `perCustomerLimit`, `startDate`–`endDate`; trạng thái `ACTIVE/INACTIVE/EXPIRED` (hết hạn do hệ thống tính từ `endDate`).
* **M4-R4 Kiểm tra voucher** (`validate`) chỉ **tính toán, không tiêu thụ**; việc tăng `usedCount` xảy ra trong giao dịch chốt đơn ở M5 và kiểm lại ở đó (tránh dùng quá lượt khi hai máy cùng dùng).
* **M4-R5 Sửa voucher** đã dùng: không đổi `code`, `discountType`; sửa giá trị chỉ áp cho đơn sau.
* **M4-R6 Xóa khách:** xóa mềm; hóa đơn cũ giữ liên kết.

#### 6. API

| Phương thức, đường dẫn | Quyền | Request chính | Response chính |
|---|---|---|---|
| `GET /customers` | Đăng nhập | `q` (tên, SĐT), `cursor` | danh sách, có `loyaltyPoints` |
| `POST /customers` | `sale.create` | `id`, `name`, `phone?`, `email?`, `address?`, `note?` | khách |
| `GET /customers/{id}` | Đăng nhập | — | chi tiết, điểm, số đơn, tổng đã mua |
| `PATCH /customers/{id}` | `sale.create` | các trường trên | khách |
| `DELETE /customers/{id}` | `customer.manage` | — | xóa mềm |
| `GET /customers/{id}/invoices` | Đăng nhập | `cursor` | hóa đơn của khách trong cửa hàng; **mọi vai trò xem toàn bộ, kể cả hóa đơn do người khác lập** (ngoại lệ so với quy tắc "STAFF chỉ xem hóa đơn của mình" ở M5, xem ghi chú M5) |
| `GET /vouchers` | `discount.manual` | `status`, `q` | danh sách |
| `POST /vouchers` | `discount.manual` | `code`, `name`, `discountType`, `discountValue`, `maxDiscountAmount?`, `minOrderAmount?`, `usageLimit?`, `perCustomerLimit?`, `startDate`, `endDate` | voucher |
| `PATCH /vouchers/{id}` | `discount.manual` | các trường sửa được, `status?` | voucher |
| `POST /vouchers/validate` | `sale.create` | `code`, `orderAmount`, `customerId?` | `valid`, `discountAmount`, hoặc lý do không hợp lệ |

**Mã lỗi riêng M4:** `CUSTOMER_PHONE_USED` (409), `VOUCHER_CODE_USED` (409), `VOUCHER_NOT_FOUND`, `VOUCHER_EXPIRED`, `VOUCHER_NOT_STARTED`, `VOUCHER_MIN_ORDER_NOT_MET`, `VOUCHER_USAGE_EXCEEDED`, `VOUCHER_CUSTOMER_LIMIT_EXCEEDED` (đều 422, trả trong `validate` dưới dạng `valid = false` kèm mã), `LOYALTY_POINTS_INSUFFICIENT` (422).

#### 7. Luồng chính & ngoại lệ
1. **Tra khách ở quầy:** nhập số điện thoại → thấy khách và điểm; chưa có thì thêm nhanh.
2. **Áp voucher:** nhập mã → `validate` trả số tiền giảm hoặc lý do từ chối; chốt đơn kiểm lại.
3. **Hai nhân viên cùng dùng voucher còn 1 lượt:** chỉ giao dịch đến trước thành công; giao dịch sau bị từ chối ở bước chốt.

#### 8. Màn hình trên điện thoại
Danh bạ khách (tìm nhanh theo SĐT/tên, xem điểm và lịch sử mua); quản lý voucher (ADMIN/MANAGER); ô nhập mã và chọn khách trong màn bán hàng.

#### 9. Gói dịch vụ & hạn mức
Mọi gói có khách hàng và voucher. Hạn mức số khách: không `[NHÁP]`.

#### 10. Tiêu chuẩn nghiệm thu
1. Thêm khách trùng số điện thoại → `CUSTOMER_PHONE_USED`; tìm bằng 4 số cuối ra đúng khách.
2. Voucher 10% tối đa 50.000, đơn tối thiểu 200.000: đơn 150.000 → không hợp lệ (`VOUCHER_MIN_ORDER_NOT_MET`); đơn 400.000 → giảm 40.000; đơn 1.000.000 → giảm 50.000 (chặn bởi mức tối đa).
3. Voucher còn 1 lượt, hai máy cùng chốt đơn đồng thời: một đơn thành công, một đơn `VOUCHER_USAGE_EXCEEDED`; `usedCount` đúng bằng 1 lượt dùng thêm.
4. Voucher quá `endDate` hoặc chưa đến `startDate` → bị từ chối đúng mã.
5. Khách có 100 điểm không thể dùng 150 điểm (`LOYALTY_POINTS_INSUFFICIENT`).

#### 11. Rủi ro, chuyển đổi, câu hỏi mở
* Công thức điểm và quy đổi còn `[CẦN DUYỆT]`: nếu chưa chốt, ẩn tính năng điểm ở V1.
* Dữ liệu cá nhân của khách (tên, SĐT) **không** được gửi cho mô hình AI (`BR-AI-04`).

**Tiến độ M4 backend (2026-10-13):** đã làm xong, 45 test mới (tổng 137 test qua), migration `b5c0de7a0005` đã thử trên dữ liệu cũ. Ghi chú thực hiện:
* `Customer`, `Voucher` đổi sang UUIDv7 (kéo theo `orders.customer_id`, `orders.voucher_id`, `return_orders.customer_id`). Khách có `loyalty_points`, SĐT duy nhất theo cửa hàng (chỉ xét khách chưa xóa); SĐT được chuẩn hóa về dạng `0xxxxxxxxx` (`+84…` và `84…` là cùng một số). Voucher có điều kiện có cấu trúc, mã lưu chữ hoa (không phân biệt hoa thường), bỏ cột `condition`; `EXPIRED` chỉ tính khi đọc, không ghi vào cơ sở dữ liệu. Migration: khách trùng SĐT cũ giữ khách tạo sớm nhất, các khách còn lại bị xóa SĐT.
* API: `/customers` (CRUD, `id` do máy khách sinh, gửi lại trả 200), `/customers/{id}/invoices`, `/vouchers` (CRUD, quyền `discount.manual`), `POST /vouchers/validate` (quyền `sale.create`, luôn 200, `valid=false` kèm `reason`). Mã lỗi thêm ngoài danh sách trên: `VOUCHER_INACTIVE` (voucher đã ngừng) và `VOUCHER_FIELD_LOCKED` (409, sửa `code`/`discount_type` của voucher đã dùng, `BR` M4-R5). `discount_value` của `PERCENT` là số nguyên 1–100.
* Hàm dùng chung cho M5/M8: `app/services/vouchers.py` (`evaluate_voucher`, `ensure_voucher_usable`, `consume_voucher` là một lệnh UPDATE nguyên tử chống dùng quá lượt, `release_voucher`) và `app/services/loyalty.py` (`loyalty_config`, `adjust_points` không cho điểm âm). Tính năng điểm tắt cho tới khi cửa hàng đặt cả `loyalty_earn_per_amount` và `loyalty_redeem_value`.
* **Khi làm M5:** lịch sử mua, số đơn, tổng đã mua và đếm lượt dùng voucher theo khách đang đọc bảng `orders` cũ (trạng thái `PAID`); đổi sang `invoices` chỉ cần sửa `app/modules/customers/history.py` và `count_customer_usage` trong `app/services/vouchers.py`. M5 phải gọi `ensure_voucher_usable` rồi `consume_voucher` trong giao dịch chốt đơn.

---

### 6.5. MODULE M5 — BÁN HÀNG & THANH TOÁN (POS)

#### 1. Mục tiêu & phạm vi
* **Làm:** bán hàng bằng điện thoại: chọn/quét hàng bằng camera, hàng có serial, combo, voucher, giảm giá thủ công, điểm tích lũy; **thanh toán đủ 100%**, chia nhiều phương thức (tiền mặt, VietQR/chuyển khoản, thẻ, ví); hóa đơn chờ thanh toán với QR; xác nhận chuyển khoản **thủ công** (V1); biên lai chia sẻ dạng ảnh/PDF; tra hóa đơn.
* **Không làm:** ghi nợ khách (cấm); bán khi mất mạng (`BR-POS-10`); in nhiệt qua máy in `[HOÃN]`; xác nhận chuyển khoản **theo thời gian thực** `[HOÃN]` (cần API ngân hàng); đối soát sau bằng sao kê thuộc M10; sửa hoặc hủy hóa đơn đã `COMPLETED` (`D9`); xuất hóa đơn điện tử theo quy định.

#### 2. Phụ thuộc & hiện trạng
Phụ thuộc M1, M2, M4. Backend đơn hàng hiện **không trừ kho, không có thanh toán, chỉ trạng thái chờ**: **viết lại hoàn toàn**. Frontend POS là bản mẫu: làm lại.

**Tiến độ (23/10/2026): backend M5 đã xong; frontend M5 và bộ đệm Room đã viết xong code, chưa biên dịch/chạy thử trên máy (cần build bằng Android Studio).** Code ở `app/modules/pos/`, migration `e7b2a5d9c4f1`, test ở `tests/pos/` (toàn bộ 101 test của backend xanh). Quyết định đã chốt khi triển khai:
* Mã hóa đơn có tiền tố ngày (`HD-YYYYMMDD-0001`), cấp ngay khi chốt đơn.
* STAFF chỉ xem được hóa đơn do mình tạo trong danh sách và chi tiết hóa đơn của POS (`/pos/invoices`); ADMIN, MANAGER xem tất cả. **Ngoại lệ có chủ ý:** lịch sử mua của khách (`GET /customers/{id}/invoices`, `order_count`, `total_spent` ở M4) cho **mọi vai trò đã đăng nhập** xem toàn bộ hóa đơn của khách trong cửa hàng, kể cả hóa đơn do người khác lập, để nhân viên tư vấn đúng theo lịch sử mua. *(Cập nhật 2026-10-27, quyết định của chủ dự án; kết quả QA M4-BUG-02.)* **Ngoại lệ thứ hai:** `GET /warranty/search`, `GET /warranty` và `GET /warranty/{invoice_detail_id}` của M6 cho mọi vai trò có `sale.create` (kể cả STAFF) tra cứu toàn bộ máy đã bán của cửa hàng, không lọc theo người lập hóa đơn; `/pos/invoices*` giữ nguyên quy tắc trên (chủ dự án chốt 2026-10-30).
* Bảng `orders`, `order_items`, `payments` cũ giữ nguyên (M8, M10, M11 còn dùng); bảng mới là `invoices`, `invoice_details`, `invoice_payments`. Dọn bảng cũ sau khi các module đó chuyển xong.
* Đơn chờ thanh toán hết hạn bằng vòng chạy nền trong app (`POS_EXPIRY_SWEEP_*`) kèm kiểm tra khi truy cập hóa đơn.
* Móc gói dịch vụ chỉ đọc (`ENFORCE_SUBSCRIPTION_READ_ONLY`) đang tắt, bật khi làm M12.

**Frontend M5 (đã viết, chưa biên dịch):**
* Bộ đệm Room (`data/local/room`, `data/sync/CatalogSyncManager`): đồng bộ gia tăng qua `GET /sync/catalog?updated_since`, mốc chỉ lưu sau khi ghi Room thành công; xóa khi đăng xuất; đồng bộ khi ứng dụng mở lại và khi mở POS nếu quá 15 phút.
* `domain/model/pos`: `CartOps`, `CartCalculator`, `PaymentPlanner` (thuần Kotlin, có test); giỏ giữ trong `PosCartStore` (singleton) dùng chung giữa tab bán hàng và thanh toán.
* `ui/feature/pos`: `cart` (tab bán hàng), `picker` (chọn sản phẩm riêng cho POS), `checkout`, `invoices` (danh sách, chi tiết). Chốt đơn xong thay màn thanh toán bằng chi tiết hóa đơn.
* Mã hóa đơn và mã từng khoản là UUIDv7 giữ trong `SavedStateHandle`; đổi mã khi gặp `DUPLICATE_REQUEST` hoặc khi nội dung đổi sau lỗi mạng.
* Biên lai: `core/share/ReceiptRenderer` vẽ ảnh/PDF từ `GET /pos/invoices/{id}/receipt`, chia sẻ qua `FileProvider`. Chưa hỗ trợ in nhiệt.
* Chưa làm: lọc hóa đơn theo ngày ở giao diện (model `InvoiceFilter` đã hỗ trợ), hủy hóa đơn đã hoàn tất, trả hàng (M6).

#### 3. Vai trò & cờ quyền
`sale.create` (mọi vai trò). `price.override`, `discount.manual`, `payment.confirm_manual` (ADMIN, MANAGER). STAFF thấy tên và loại tài khoản nhận tiền, không thấy số dư (qua `payment-options`).

#### 4. Dữ liệu
* **Ghi (một giao dịch khi chốt đơn):** `Invoice`, `InvoiceDetail`, `Payment`, `StockMovement` (`SALE_OUT`), `Product.stockQuantity`, `InventoryBatch.quantity` (FEFO), `AccountTransaction` (khoản xác nhận tức thì), `Voucher.usedCount`, `Customer.loyaltyPoints`, `OperationHistory` (thao tác bắt buộc).
* **Bất biến:** I-01, I-03, I-06, I-09, I-10, I-11, I-14.

#### 5. Quy tắc nghiệp vụ
`BR-POS-01..10`, `BR-PAY-01..04`, `BR-PRD-02/03/05/06/07/09`, `BR-CASH-01`, `D9`, `D10`, `D11`. Quy tắc riêng:
* **M5-R1 Giá do máy chủ tính** (`BR-POS-01`). Ứng dụng chỉ gửi `productId`, số lượng, serial, mã voucher, giảm giá thủ công, thanh toán. Sửa giá bán cần `price.override`, kèm lý do, ghi nhật ký.
* **M5-R2 Thứ tự tính:** `totalAmount = Σ(giá niêm yết × số lượng)` → trừ giảm giá (voucher, thủ công, điểm) → `paymentAmount`. Giảm giá phân bổ theo dòng tỷ lệ thành tiền, phần dư vào dòng lớn nhất (`BR-POS-04`). Doanh thu và thuế dựa trên thành tiền sau giảm của từng dòng.
* **M5-R3 Combo** (`BR-POS-05`): một dòng cha và các dòng con; giá combo phân bổ cho dòng con theo tỷ lệ giá niêm yết thành phần; kiểm tồn và trừ kho từng dòng con; doanh thu và thuế lấy từ dòng con.
* **M5-R4 Tồn kho:** kiểm và trừ nguyên tử bằng khóa dòng; `GOODS` không bán vượt tồn (`STOCK_INSUFFICIENT`). Sản phẩm `trackExpiry`: xuất theo FEFO, **không bán lô hết hạn**; một dòng bán có thể tách theo nhiều lô.
* **M5-R5 Serial:** sản phẩm `trackWarranty` bắt buộc serial cho **mỗi đơn vị** (dòng tách `quantity = 1`); serial không trùng với dòng đã bán chưa trả của cùng sản phẩm (`SERIAL_ALREADY_SOLD`). Chụp `warrantyDays`; `warrantyEndDate = ngày bán + warrantyDays` theo giờ Việt Nam.
* **M5-R6 Thanh toán:** tổng khoản thanh toán **bằng đúng** `paymentAmount` (`PAYMENT_NOT_FULL`). Tiền mặt: có `tenderedAmount`, tiền thừa = đưa − phần ghi nhận; `paymentAmount` của khoản tiền mặt là số ghi nhận cho hóa đơn. Không có phương thức ghi nợ. `paymentFee` theo `feeRate` của tài khoản (`BR-PAY-03`).
* **M5-R7 Trạng thái:** mọi khoản xác nhận tức thì (`CASH`, `CARD`, `E_WALLET`) → `COMPLETED` ngay; có `VIETQR`/`BANK_TRANSFER` → `PENDING_PAYMENT`, giữ tồn, hết hạn mặc định 15 phút (`pendingPaymentTimeoutMinutes`) → `CANCELLED` + hoàn tồn + khoản chờ `EXPIRED`. Việc hết hạn do **tác vụ nền chạy mỗi phút** `[NHÁP]` và cũng được kiểm lại khi có truy cập hóa đơn.
* **M5-R8 Mã chuyển khoản** (`BR-PAY-01`): mỗi khoản VietQR/chuyển khoản sinh `transferCode` riêng (chữ hoa + số, độ dài cố định, không gạch); phát sinh trùng thì sinh lại; duy nhất trong cửa hàng (I-11). Nội dung QR gồm số tài khoản, số tiền, `transferCode`.
* **M5-R9 Xác nhận thủ công** (`BR-POS-08`, **đường chính ở V1**): người có `payment.confirm_manual` bấm xác nhận khoản đang chờ; ghi `confirmationSource = MANUAL`, người xác nhận, thời điểm, `OperationHistory`; sinh `AccountTransaction` vào tài khoản nhận; nếu mọi khoản đã xác nhận → hóa đơn `COMPLETED`. Khi ADMIN nhập sao kê ở M10, khoản này được đối chiếu với giao dịch thật (`MANUAL_CONFIRMED`).
* **M5-R10 Đổi phương thức khi đang chờ:** hủy khoản chờ (`CANCELLED`), thêm khoản mới cho phần còn thiếu (ví dụ thu tiền mặt thay mã QR), vẫn trong hạn.
* **M5-R11 Hủy đơn chờ** (`cancel-pending`): chỉ khi `PENDING_PAYMENT`; hoàn tồn; khoản đã xác nhận một phần (ví dụ tiền mặt) phải hoàn lại bằng chi từ tài khoản tương ứng trong cùng giao dịch; ghi lý do và nhật ký. Hóa đơn `COMPLETED` **không hủy**.
* **M5-R12 Tiền về sau khi hết hạn:** đơn đã `CANCELLED`, không tự hồi sinh. Khi ADMIN nhập sao kê (M10), giao dịch hiện là `UNMATCHED` lý do `EXPIRED_PAYMENT` và được xử lý ở đó (hoàn khách, ghi thu khác); trước khi có sao kê, nhân viên có thể lập hóa đơn mới nếu khách vẫn muốn mua.
* **M5-R13 Biên lai:** máy chủ trả dữ liệu biên lai có cấu trúc (cửa hàng, dòng hàng, giảm giá, thanh toán, serial và hạn bảo hành), ứng dụng vẽ thành ảnh/PDF để chia sẻ. Không có chữ "hóa đơn điện tử".
* **M5-R14 Bán lẻ ẩn danh:** khách không bắt buộc.

#### 6. API

| Phương thức, đường dẫn | Quyền | Request chính | Response chính |
|---|---|---|---|
| `GET /pos/payment-options` | `sale.create` | — | tài khoản nhận tiền: `accountId`, `name`, `accountType`, có hỗ trợ QR hay không (**không số dư**) |
| `GET /pos/stock` | `sale.create` | `product_ids` (lặp tham số, 1..100 mã) | `[{product_id, sellable_quantity}]`: tồn bán được ngay bây giờ (bỏ lô hết hạn, combo tính số bộ trọn, ngừng bán = `0`, `null` = không giới hạn); mã không thuộc cửa hàng bị bỏ qua. Chỉ để hiển thị ở bảng chọn hàng và kiểm sớm trước màn thanh toán; chốt đơn vẫn kiểm lại (thêm 2026-12-15) |
| `POST /pos/checkout` | `sale.create` | xem dưới | hóa đơn đầy đủ |
| `GET /pos/invoices` | `sale.create` | `from`, `to` (YYYY-MM-DD, giờ Việt Nam), `status`, `customer_id`, `created_by` (chỉ MANAGER/ADMIN lọc được), `q` (mã, serial, SĐT), `limit`, `cursor` | `items`, `next_cursor`, `total`; STAFF chỉ thấy đơn của mình, MANAGER/ADMIN thấy tất cả (ngoại lệ: tra cứu bảo hành M6 xem máy đã bán của cả cửa hàng, mục 6.6; chủ dự án chốt 2026-10-30) |
| `GET /pos/invoices/{id}` | `sale.create` | — | hóa đơn, dòng, thanh toán, trạng thái (ứng dụng hỏi lại định kỳ khi đang chờ). Từ 2026-12-15 hóa đơn (cả danh sách) có `overpaid_amount`, `overpaid_status` (`null` / `UNHANDLED` / `RESOLVED`) và mỗi khoản thanh toán có `overpaid_amount`, `overpaid_resolution`: khách chuyển khoản thừa (M10 `OVERPAID`, hoặc khoản xác nhận tay mà ngân hàng báo nhiều hơn); hóa đơn vẫn `COMPLETED`, ứng dụng hiện nhãn "Chuyển thừa" |
| `POST /pos/invoices/{id}/payments` | `sale.create` | `id`, `method`, `account_id`, `amount`, `tendered_amount?` | khoản thanh toán mới cho phần còn thiếu (chỉ khi `PENDING_PAYMENT`) |
| `POST /pos/invoices/{id}/payments/{paymentId}/cancel` | `sale.create` | — | khoản `CANCELLED` |
| `POST /pos/invoices/{id}/payments/{paymentId}/confirm` | `payment.confirm_manual` | `note?` | khoản `CONFIRMED` (`MANUAL`); hóa đơn có thể `COMPLETED` |
| `POST /pos/invoices/{id}/cancel-pending` | `sale.create` (người tạo) hoặc MANAGER, ADMIN | `reason` | hóa đơn `CANCELLED`, hoàn tồn |
| `GET /pos/invoices/{id}/receipt` | `sale.create` | — | dữ liệu biên lai có cấu trúc |

**Request `POST /pos/checkout`** (JSON snake_case, `D18`):
```json
{
  "id": "uuid-v7",
  "device_id": "string|null",
  "customer_id": "uuid|null",
  "voucher_code": "SALE10|null",
  "manual_discount": { "amount": 20000, "reason": "Khách quen" },
  "loyalty_points_to_redeem": 0,
  "items": [
    { "product_id": "uuid", "quantity": "1.000", "serial": "SN-889922",
      "price_override": { "price": 140000, "reason": "Hàng trưng bày" } }
  ],
  "payments": [
    { "id": "uuid-v7", "method": "CASH", "account_id": "uuid", "amount": 100000, "tendered_amount": 200000 },
    { "id": "uuid-v7", "method": "VIETQR", "account_id": "uuid", "amount": 279000 }
  ],
  "note": "string|null"
}
```
`id` (hóa đơn) và `payments[].id` là UUIDv7 do máy khách sinh. `manual_discount`, `price_override` chỉ nhận khi có quyền tương ứng. **Gửi lại:** cùng `id` và cùng nội dung → trả đúng hóa đơn cũ (HTTP 200, lần đầu là 201); cùng `id` nhưng khác nội dung → 409 `DUPLICATE_REQUEST`.

Phản hồi (`InvoiceResponse`): `id`, `invoice_code`, `status`, `return_status`, `total_amount`, `voucher_discount_amount`, `manual_discount_amount`, `loyalty_discount_amount`, `discount_amount`, `payment_amount`, `paid_amount`, `remaining_amount`, `loyalty_points_earned`, `loyalty_points_redeemed`, `pending_expires_at?`, `lines[]` (kèm dòng cha/con combo qua `line_type` và `parent_id`; mỗi dòng có `product_name`, `sku`, `list_price`, `selling_price`, `serial`, `warranty_end_date`), `payments[]` (`payment_amount`, `status`, `expires_at`; khoản `VIETQR`/`BANK_TRANSFER` kèm `transfer_code`, `qr_payload`, `bank_code`, `account_number`, `account_holder`, `transfer_content`).

**Mã lỗi riêng M5:** `STOCK_INSUFFICIENT` (422, `details`: sản phẩm và tồn hiện có), `PRODUCT_NOT_SELLABLE` (422: ngừng bán, đã xóa, lô hết hạn), `SERIAL_REQUIRED` (422), `SERIAL_ALREADY_SOLD` (409), `PAYMENT_NOT_FULL` (422), `PAYMENT_ACCOUNT_INVALID` (422: tài khoản đóng/không có thông tin QR), `INVOICE_NOT_PENDING` (409), `PRICE_OVERRIDE_DENIED` / `DISCOUNT_DENIED` (403), `DISCOUNT_EXCEEDS_LIMIT` (422), `VOUCHER_*` (M4), `LOYALTY_POINTS_INSUFFICIENT` (422), `INVOICE_COMPLETED_IMMUTABLE` (409), `DUPLICATE_REQUEST` (409: cùng `id` khác nội dung), `LOYALTY_NOT_AVAILABLE` (422: cửa hàng chưa bật tích điểm hoặc khách chưa chọn), `SUBSCRIPTION_READ_ONLY` (403, chỉ khi bật cờ ở M12).

#### 7. Luồng chính & ngoại lệ
1. **Bán 1 chiếc có bảo hành, trả 100.000 tiền mặt + 279.000 VietQR:** quét camera → nhập serial → chọn chia thanh toán → chốt → hóa đơn `PENDING_PAYMENT`, tồn đã trừ, hiện QR 279.000 với `transferCode` → khách chuyển → chủ/quản lý xác nhận thủ công → `COMPLETED` → chia sẻ biên lai kèm hạn bảo hành (sơ đồ SYSTEM_SPECIFICATION 7.1).
2. **Bán tiền mặt toàn phần:** `COMPLETED` ngay, hiển thị tiền thừa.
3. **Khách đổi ý đang chờ chuyển khoản:** hủy khoản QR → thu tiền mặt phần còn lại → `COMPLETED`.
4. **Khách không chuyển:** hết 15 phút → hóa đơn tự `CANCELLED`, tồn hoàn.
5. **Hai máy cùng bán món cuối:** một đơn thành công, một đơn `STOCK_INSUFFICIENT`.
6. **Mạng chập chờn khi bấm chốt:** ứng dụng gửi lại cùng `invoiceId` → nhận lại đúng hóa đơn đã tạo.
7. **Sai sót sau khi hoàn tất:** lập phiếu đổi trả ở M8, không sửa hóa đơn.

#### 8. Màn hình trên điện thoại
Mọi vai trò: màn bán hàng (tìm/quét, giỏ hàng, chọn khách, voucher, nhập serial), màn thanh toán (chọn phương thức, chia tiền, tiền thừa, mã QR toàn màn hình khi chờ chuyển khoản, nút xác nhận thủ công nếu có quyền, đổi phương thức, hủy), màn xác nhận hoàn tất và **chia sẻ biên lai (ảnh/PDF)**, lịch sử hóa đơn. STAFF chỉ thấy hóa đơn của mình (ngoại lệ: tra cứu bảo hành M6 xem máy đã bán của cả cửa hàng, mục 6.6; chủ dự án chốt 2026-10-30).

#### 9. Gói dịch vụ & hạn mức
Mọi gói có bán hàng. Khi gói hết hạn: không tạo hóa đơn mới (`SUBSCRIPTION_READ_ONLY`), vẫn xem lịch sử.

#### 10. Tiêu chuẩn nghiệm thu
1. Bán 1 sản phẩm giá niêm yết 379.000, trả 100.000 tiền mặt + 279.000 VietQR: hóa đơn `PENDING_PAYMENT`; tồn giảm 1 ngay; sau khi xác nhận thủ công khoản VietQR → `COMPLETED`; hai dòng `AccountTransaction` đúng tài khoản (+100.000 tiền mặt, +279.000 ngân hàng); biên lai có serial và ngày hết hạn bảo hành đúng giờ Việt Nam.
2. Thanh toán thiếu 1 đồng → `PAYMENT_NOT_FULL`; không có tùy chọn ghi nợ ở màn hình và API.
3. Khách đưa 500.000 cho đơn 379.000 tiền mặt: ghi nhận 379.000, tiền thừa 121.000.
4. Bán combo giá 300.000 gồm 2 món niêm yết 200.000 và 100.000: dòng con có thành tiền 200.000 và 100.000 (tỷ lệ), tổng doanh thu bằng 300.000 chứ không 600.000; trừ kho cả hai món.
5. Voucher 10% + giảm thủ công 20.000 cho đơn 3 dòng: tổng giảm phân bổ theo tỷ lệ, tổng thành tiền các dòng sau giảm bằng đúng `paymentAmount`, phần dư làm tròn nằm ở dòng lớn nhất.
6. Hết 15 phút không xác nhận → `CANCELLED`, tồn trở về như trước, khoản chờ `EXPIRED`.
7. Hai máy cùng chốt món còn 1: đúng một đơn thành công.
8. Sản phẩm có hạn dùng với hai lô (hết hạn sớm/muộn): bán xuất lô sớm trước; lô đã hết hạn không bán được.
9. Hai serial cùng sản phẩm đã bán chưa trả: serial thứ hai bị `SERIAL_ALREADY_SOLD`.
10. Gửi 3 lần cùng `invoiceId`: chỉ có một hóa đơn, tồn chỉ trừ một lần.
11. STAFF không thấy hóa đơn của người khác; STAFF gửi `priceOverride` → `PRICE_OVERRIDE_DENIED`; cố sửa/hủy hóa đơn `COMPLETED` → `INVOICE_COMPLETED_IMMUTABLE`.

#### 11. Rủi ro, chuyển đổi, câu hỏi mở
* Xác nhận chuyển khoản thủ công là **điểm rủi ro gian lận** (nhân viên xác nhận khi chưa có tiền): giảm bằng quyền riêng, nhật ký, danh sách rà soát khi có dữ liệu ngân hàng; cân nhắc hạn chế cờ này chỉ cho MANAGER/ADMIN (mặc định đã như vậy).
* Tác vụ nền hết hạn đơn chờ cần cơ chế chạy định kỳ (bộ lập lịch của máy chủ).
* Định dạng mã hóa đơn `invoiceCodeFormat` `[CẦN DUYỆT]`; mã cấp tăng dần khi chốt đơn, cần cơ chế cấp số an toàn khi nhiều máy cùng bán.
* STAFF tự xem được hóa đơn của mình, MANAGER/ADMIN xem tất cả: `[CẦN DUYỆT]`. Ngoại lệ đã chốt: tra cứu bảo hành (M6) cho STAFF xem toàn bộ máy đã bán của cửa hàng (chủ dự án chốt 2026-10-30).

---

### 6.6. MODULE M6 — BẢO HÀNH & TRA CỨU SERIAL

#### 1. Mục tiêu & phạm vi
* **Làm:** tra cứu bảo hành theo serial/IMEI, số điện thoại khách, mã hóa đơn; danh sách bảo hành theo trạng thái; xem chi tiết một thiết bị đã bán.
* **Không làm:** phiếu sửa chữa/nhận bảo hành, theo dõi trạng thái sửa chữa, in phiếu bảo hành bằng máy in `[HOÃN]`. M6 **chỉ đọc** dữ liệu bán hàng.

#### 2. Phụ thuộc & hiện trạng
Phụ thuộc M5 (dòng serial, hạn bảo hành), M8 (`returned_quantity`), M4 (khách, chuẩn hóa SĐT). Spec đầy đủ: `frontend/doc/specs/m6-spec.md`. Đã có mã (2026-10-30, đang QA): backend module `warranty` (ba endpoint chỉ đọc, chỉ mục tìm kiếm tạo bằng `CONCURRENTLY`), frontend ba màn tìm kiếm, chi tiết và quét camera; hàng "Tra cứu bảo hành" nằm đầu nhóm Tiện ích và Hàng hóa ở menu Thêm.

#### 3. Vai trò & cờ quyền
Mọi vai trò có `sale.create` (đã chốt: tra cứu bảo hành cho cả STAFF). **STAFF tra cứu toàn bộ máy đã bán của cửa hàng**, không chỉ hóa đơn do mình lập: ngoại lệ có chủ ý so với quy tắc "STAFF chỉ xem hóa đơn của mình" của M5, chỉ áp cho ba endpoint M6 (chủ dự án chốt 2026-10-30). Không có thao tác ghi. Người không có `sale.create`: `403 PERMISSION_DENIED`; không có cờ cấp thêm riêng cho M6.

#### 4. Dữ liệu
Đọc `InvoiceDetail` (`serialNumber`, `warrantyDays`, `warrantyStartDate`, `warrantyEndDate`, `returnedQuantity`), `Invoice`, `Product`, `Customer`. Không ghi, không tạo bảng, không ghi `OperationHistory`. `InvoiceDetail` không có `storeId`: cách ly cửa hàng bằng cách nối `Invoice`. Response chỉ gồm các trường trong danh sách cho phép (m6-spec 6.5): **không bao giờ** trả giá nhập, giá vốn, tồn kho, thanh toán chi tiết, số dư, người lập hóa đơn (kể cả cho ADMIN); khách chỉ gồm `id`, tên, SĐT, `is_deleted` (chủ dự án chốt 2026-10-30).

#### 5. Quy tắc nghiệp vụ
`BR-PRD-09`. Quy tắc riêng:
* **M6-R1 Trạng thái bảo hành** tính lúc truy vấn (không lưu cột trạng thái) theo **ngày lịch giờ Việt Nam**: `days_remaining = ngày hết hạn − hôm nay`; `ACTIVE` (`days_remaining` > 30), `EXPIRING` (từ 0 đến 30; đúng ngày hết hạn vẫn `EXPIRING` còn 0 ngày, ngày hôm sau `EXPIRED`), `EXPIRED` (< 0). Ngưỡng 30 ngày là hằng trong mã, chưa đưa vào cấu hình cửa hàng (chủ dự án chốt 2026-10-30). Ranh giới 00:00 giờ Việt Nam, không theo 24 giờ trôi hay ngày UTC; công thức là hàm thuần nhận thời điểm hiện tại làm tham số để kiểm biên.
* **M6-R2 Hàng đã trả** (`returned_quantity >= quantity` của dòng serial) hiện trạng thái `RETURNED`, đứng trước mọi trạng thái khác, không thuộc ba tab. Máy đã trả rồi bán lại cùng serial có hai bản ghi, mới nhất trước (chủ dự án chốt 2026-10-30). Phiếu trả đang chờ duyệt (`PENDING_APPROVAL`, M8-R5) chưa đổi trạng thái.
* **M6-R3 Chỉ hiển thị** thiết bị của hóa đơn `COMPLETED` (dòng `NORMAL` hoặc `COMBO_CHILD` có serial); hóa đơn `PENDING_PAYMENT`, `CANCELLED` không bao giờ hiện, kể cả khi đã giữ serial.
* **M6-R4 Không có hạn bảo hành** (`NO_WARRANTY`): dòng có serial nhưng `warranty_days = 0` hiện "Không có hạn bảo hành", `warranty_end_date` và `days_remaining` là `null`; không thuộc ba tab, vẫn tìm thấy khi tra cứu (chủ dự án chốt 2026-10-30; tên mã `NO_WARRANTY` do BA đề xuất).
* **M6-R5 Tìm `q`:** serial không phân biệt hoa thường, khớp chính xác sau khi cắt khoảng trắng đầu cuối (không bỏ dấu, không khớp một phần); SĐT chuẩn hóa như M4 (`0912…`, `+84912…`, `84912…` là một số); mã hóa đơn khớp chính xác, không phân biệt hoa thường. Chuỗi mơ hồ: máy chủ **hợp** các khớp, mỗi dòng một lần, kèm `match_type` (`SERIAL` > `INVOICE_CODE` > `PHONE` khi một dòng khớp nhiều cách), sắp theo ngày bán mới nhất trước. `q` dài 1..100 ký tự sau khi cắt; ký tự điều khiển hoặc bidi → `400 VALIDATION_FAILED` (chủ dự án chốt 2026-10-30).
* **M6-R6 Phạm vi và dữ liệu hiển thị:** `store_id` chỉ lấy từ token; id sai, cửa hàng khác, hóa đơn chưa `COMPLETED` và dòng không serial đều `404 NOT_FOUND` cùng nội dung. Khách bán lẻ ẩn danh → `customer = null`; khách đã xóa mềm vẫn hiện tên kèm `is_deleted = true` nhưng **che SĐT** (`phone = null`), và tìm theo SĐT không gộp máy của khách đã xóa (vẫn tìm được bằng serial hoặc mã hóa đơn) (chủ dự án chốt 2026-10-30, m6-spec DC-M6-9). Chi tiết bảo hành V1 không có liên kết sang hóa đơn hay phiếu trả; ảnh chia sẻ có tên khách, không SĐT, không giá (chủ dự án chốt 2026-10-30).
* **M6-R7 Ngày cực đoan, phân trang, ngoại tuyến:** `from`, `to` đúng `YYYY-MM-DD` giờ Việt Nam; `0001-01-01` và `9999-12-31` hợp lệ (`200`, không `500`); sai định dạng, ngày không có thật hoặc `from > to` → `400`. `limit` mặc định 50, miền 1..200; `cursor` sai → `400`. Không đệm ngoại tuyến: mất mạng hiện lỗi và "Thử lại"; khi ngày Việt Nam đã đổi, màn tự tải lại trang đầu.

#### 6. API

| Phương thức, đường dẫn | Quyền | Request chính | Response chính |
|---|---|---|---|
| `GET /warranty/search` | `sale.create` | `q` (bắt buộc, 1..100 ký tự sau khi cắt: serial, SĐT hoặc mã hóa đơn), `limit` (mặc định 50, tối đa 200), `cursor` | `items` (các dòng bảo hành khớp, mỗi dòng có `status`, `days_remaining`, `match_type` = `SERIAL`/`INVOICE_CODE`/`PHONE`), `next_cursor`, `total`; không khớp: `200` với `items = []`, không `404` |
| `GET /warranty` | `sale.create` | `status` (`ACTIVE`/`EXPIRING`/`EXPIRED`/`RETURNED`/`NO_WARRANTY`, chữ hoa; bỏ trống → mọi trạng thái), `from`, `to` (`YYYY-MM-DD` giờ Việt Nam, lọc theo ngày bán, gồm cả ngày; đề xuất, m6-spec Q-M6-01), `limit` (mặc định 50, tối đa 200), `cursor` | `items` (không có `match_type`, ngày bán mới nhất trước), `next_cursor`, `total` |
| `GET /warranty/{invoice_detail_id}` | `sale.create` | — | một dòng bảo hành: sản phẩm, serial, khách, ngày mua, ngày hết hạn, `status`, `days_remaining`, hóa đơn gốc (`invoice_id`, `invoice_code`); `404 NOT_FOUND` khi id sai, cửa hàng khác, hóa đơn chưa `COMPLETED` hoặc dòng không serial |

**Mã lỗi riêng M6:** không có; dùng danh mục mục 5: `VALIDATION_FAILED` (400: `q` rỗng, quá 100 ký tự hoặc có ký tự cấm; `status`, `from`, `to`, `limit`, `cursor`, `invoice_detail_id` sai; `from > to`), `PERMISSION_DENIED` (403, thiếu `sale.create`), `NOT_FOUND` (404, chỉ ở chi tiết). Không bao giờ trả `SUBSCRIPTION_READ_ONLY`, `ENTITLEMENT_REQUIRED`, `QUOTA_EXCEEDED`, `DUPLICATE_REQUEST`, `STATE_CONFLICT`; đầu vào bất thường không được gây `500`.

#### 7. Luồng chính & ngoại lệ
Khách mang máy tới → nhập/quét serial → thấy ngày mua, ngày hết hạn, trạng thái → nếu hàng đã trả thì hiện `RETURNED`. Serial không có trong hệ thống → `200` với danh sách rỗng, hiện thông báo không tìm thấy (không phải lỗi). Một chuỗi khớp nhiều máy (bán lại sau khi trả, hai sản phẩm trùng serial theo chữ thường, SĐT có nhiều máy, mã hóa đơn): hiện danh sách theo ngày bán mới nhất trước, người dùng chọn một dòng vào chi tiết. Máy không có hạn bảo hành hiện `NO_WARRANTY` ("Không có hạn bảo hành"). Chi tiết có id sai, thuộc cửa hàng khác hoặc hóa đơn chưa hoàn tất → `404`, ứng dụng hiện "Không tìm thấy thiết bị" và quay về danh sách.

#### 8. Màn hình trên điện thoại
Đường vào: hàng "Tra cứu bảo hành" trong menu Thêm cho mọi người có `sale.create`, **không** có tab thanh dưới, tới màn trong ≤ 2 lần chạm (chủ dự án chốt 2026-10-30). Ô tìm kiếm ("Serial, số điện thoại hoặc mã hóa đơn", tối đa 100 ký tự, quét serial bằng camera; tìm khi bấm Tìm, không tìm theo từng phím gõ), ba tab trạng thái (xanh, cam, xám) chỉ gồm `ACTIVE` "Còn bảo hành", `EXPIRING` "Sắp hết hạn", `EXPIRED` "Hết bảo hành"; `RETURNED` và `NO_WARRANTY` hiện ở kết quả tìm kiếm và chi tiết với chip riêng. Chi tiết thiết bị (V1 không có liên kết sang hóa đơn hay phiếu trả, không có nút tiếp nhận sửa chữa), nút chia sẻ thông tin bảo hành dạng ảnh (có tên khách, không số điện thoại, không giá; chủ dự án chốt 2026-10-30). Bốn trạng thái màn hình: tải, rỗng (riêng từng tab), lỗi kèm "Thử lại" (riêng `403` không có "Thử lại"), thành công.

#### 9. Gói dịch vụ & hạn mức
Mọi gói. Đọc được cả khi `EXPIRED` (chế độ chỉ đọc).

#### 10. Tiêu chuẩn nghiệm thu
1. Máy bán ở nghiệm thu M5 (serial `SN-889922`): tìm theo serial ra đúng hóa đơn, ngày hết hạn = ngày bán + số ngày bảo hành (giờ Việt Nam).
2. Chỉnh dữ liệu thử còn 20 ngày → `EXPIRING`; quá hạn → `EXPIRED`.
3. Sau khi trả máy ở M8 → serial hiện `RETURNED`.
4. Tìm theo số điện thoại khách trả về mọi thiết bị của khách đó (`0912…`, `+84912…`, `84912…` cùng một kết quả).
5. Biên theo ngày lịch giờ Việt Nam: còn 31 ngày → `ACTIVE`; còn 30, 29, 1, 0 ngày → `EXPIRING` (đúng ngày hết hạn còn 0 ngày); quá 1 ngày (−1) → `EXPIRED`; kiểm quanh 00:00 giờ Việt Nam.
6. Tìm không phân biệt hoa thường (`sn-889922` và ` SN-889922 ` ra cùng một máy, `serial` trả về giữ chữ gốc); mã hóa đơn khớp chính xác; chuỗi vừa là serial vừa là SĐT trả cả hai kèm `match_type`.
7. Không lộ giá nhập, giá vốn, tồn kho, thanh toán, người lập hóa đơn ở cả ba endpoint với cả ba vai trò (quét khóa JSON); STAFF thấy máy của cả cửa hàng; máy của cửa hàng khác, hóa đơn `PENDING_PAYMENT`/`CANCELLED` → `404` ở chi tiết và không hiện ở tìm kiếm.
8. Ngày cực đoan (`0001-01-01`, `9999-12-31`) → `200`, không `500`; ngày sai định dạng, `from > to`, `limit` ngoài 1..200, `cursor` sai, `q` 101 ký tự hoặc có ký tự điều khiển → `400`.

#### 11. Rủi ro, chuyển đổi, câu hỏi mở
Ngưỡng 30 ngày đã chốt, là hằng trong mã (chủ dự án chốt 2026-10-30). Rủi ro: tìm serial không phân biệt hoa thường cần chỉ mục theo `lower(serial_number)` để không quét toàn bảng `invoice_details` (DATABASE_SPECIFICATION mục 6; mục tiêu p95 ≤ 500 ms với 10.000 dòng serial là đề xuất, m6-spec Q-M6-06); M5 vẫn phân biệt hoa thường khi bán serial nên `SN-1` và `sn-1` có thể là hai máy, M6 trả cả hai; `Customer.phone` cũ chưa chuẩn hóa có thể sót khi khớp SĐT (m6-spec Q-M6-08); trạng thái đổi theo ngày nên máy chuyển tab khi qua 00:00 giờ Việt Nam. Nếu sau này cần quy trình nhận bảo hành/sửa chữa thì là module mới.

---

### 6.7. MODULE M7 — NỢ NHÀ CUNG CẤP & TRẢ NỢ

#### 1. Mục tiêu & phạm vi
* **Làm:** theo dõi các khoản nợ nhà cung cấp sinh từ phiếu nhập; ghi nhận từng đợt trả nợ (chi từ tài khoản); tổng hợp nợ và nợ quá hạn.
* **Không làm:** nợ khách hàng (cấm); lãi phạt nợ; trả nợ bằng cấn trừ (chỉ tiền); tự động nhắc nợ `[HOÃN]` (không có thông báo đẩy).

#### 2. Phụ thuộc & hiện trạng
Phụ thuộc M3. Backend có model nợ; làm lại phần trả nợ để ghi sổ cái tiền. Frontend giữ chỗ.

#### 3. Vai trò & cờ quyền
`debt.pay` (ADMIN, MANAGER) để trả nợ và xem. STAFF không truy cập.

#### 4. Dữ liệu
* **Ghi (một giao dịch):** `SupplierDebtPayment`, `SupplierDebt` (`paidAmount`, `remainAmount`, `status`), `Supplier.currentDebt`, `AccountTransaction` (`SUPPLIER_DEBT_PAYMENT`, số âm).
* **Bất biến:** I-05, I-07.

#### 5. Quy tắc nghiệp vụ
`BR-PUR-02`, `BR-PUR-03`, `BR-CASH-01`. Quy tắc riêng:
* **M7-R1** Mỗi lần trả: `0 < amount ≤ remainAmount`; tài khoản chi đang hoạt động và đủ số dư (trừ khi cho phép âm).
* **M7-R2 Trạng thái:** `UNPAID` (chưa trả đồng nào) → `PARTIAL` → `PAID` (`remainAmount = 0`). Không có hoàn lại khoản đã trả; sai sót xử lý bằng điều chỉnh quỹ và ghi chú (`[CẦN DUYỆT]`).
* **M7-R3 Quá hạn:** `dueDate` đã qua và `remainAmount > 0`; tính lúc truy vấn.
* **M7-R4 Khoản nợ chỉ sinh từ phiếu nhập** (M3). Không tạo nợ tay ở V1.
* **M7-R5 Nhà cung cấp:** `currentDebt` luôn bằng tổng `remainAmount` các khoản chưa `PAID` (I-07).

#### 6. API

| Phương thức, đường dẫn | Quyền | Request chính | Response chính |
|---|---|---|---|
| `GET /supplier-debts` | `debt.pay` | `supplierId`, `status`, `overdue=true`, `dueFrom`, `dueTo`, `cursor` | danh sách khoản nợ |
| `GET /supplier-debts/summary` | `debt.pay` | — | tổng nợ, tổng quá hạn, số nhà cung cấp đang nợ, top nhà cung cấp theo nợ |
| `GET /supplier-debts/{id}` | `debt.pay` | — | khoản nợ, phiếu nhập gốc, các đợt trả |
| `GET /supplier-debts/payment-accounts` | `debt.pay` | — | tài khoản đang hoạt động để chi (id, name, account_type, bank_name; **không** có số dư) |
| `POST /supplier-debts/{id}/payments` | `debt.pay` | `id` (UUID), `amount`, `accountId`, `paymentTime?`, `note?` | đợt trả, khoản nợ sau cập nhật |

`GET /accounts` chỉ mở cho người có `can_view_balances`, nên người chỉ có `debt.pay` lấy danh sách tài khoản chi qua `payment-accounts` (cùng cách với `GET /pos/payment-options` của M5). Phiếu nhập (danh sách, chi tiết, `recent_receipts` của nhà cung cấp) trả thêm `debt_remain_amount` (còn nợ hiện tại, 0 khi đã trả đủ / không nợ / đã hủy) và `debt_status` (`UNPAID`, `PARTIAL`, `PAID`, `CANCELLED`, null khi không nợ); `debt_amount` vẫn là nợ phát sinh lúc lập phiếu (I-07), màn hình hiển thị "còn nợ" theo `debt_remain_amount`. Khóa nhà cung cấp là **UUID** (`suppliers.id`, `import_receipts.supplier_id`, `supplier_debts.supplier_id`), khớp DATABASE_SPECIFICATION; migration `f1a8c3d5e7b9` đổi từ BIGINT và giữ nguyên dữ liệu cũ.

**Mã lỗi riêng M7:** `DEBT_PAYMENT_EXCEEDS_REMAIN` (422), `DEBT_ALREADY_PAID` (409), `ACCOUNT_BALANCE_INSUFFICIENT` (422), `ACCOUNT_CLOSED` (422), `STATE_CONFLICT` (409, khoản nợ của phiếu nhập đã hủy), `VALIDATION_FAILED` (400), `DUPLICATE_REQUEST` (409, cùng `id` khác nội dung).

#### 7. Luồng chính & ngoại lệ
1. **Trả nợ nhiều đợt:** nợ 6.000.000 → trả 2.000.000 (còn 4.000.000, `PARTIAL`) → trả 4.000.000 (`PAID`).
2. **Trả nhầm tài khoản:** không sửa; điều chỉnh quỹ hai tài khoản có ghi chú (`[CẦN DUYỆT]`).
3. **Quá hạn:** danh sách quá hạn hiển thị đầu bảng khi mở màn hình; không có thông báo đẩy ở V1.

#### 8. Màn hình trên điện thoại
Tổng quan nợ (tổng nợ, quá hạn), danh sách theo nhà cung cấp, chi tiết khoản nợ và lịch sử trả, hộp thoại "Trả nợ" (nhập số tiền, chọn tài khoản chi).

**Frontend M7 (đã viết, chưa biên dịch):** tab "Sổ nợ NCC" trong Dashboard (`ui/feature/supplier_debts`): thẻ tổng quan, lọc theo nhà cung cấp nợ nhiều nhất, chip lọc (tất cả / quá hạn / chưa trả / trả một phần / đã trả), danh sách phân trang (quá hạn đứng đầu). Chi tiết khoản nợ ở route `supplier_debt_detail/{debtId}` (cũng mở được từ khoản nợ trong chi tiết nhà cung cấp) với lịch sử trả và bảng "Trả nợ" (số tiền + "Trả hết", chọn tài khoản chi, ghi chú). Id đợt trả (UUIDv7) giữ nguyên khi gửi lại đúng nội dung sau lỗi mạng và đổi khi nội dung đổi hoặc máy chủ từ chối.

#### 9. Gói dịch vụ & hạn mức
Mọi gói. Chỉ xem được khi `EXPIRED`.

#### 10. Tiêu chuẩn nghiệm thu
1. Nợ 6.000.000 (từ M3) → trả 2.000.000 bằng tiền mặt: nợ còn 4.000.000, trạng thái `PARTIAL`, két giảm đúng 2.000.000, `Supplier.currentDebt` giảm 2.000.000.
2. Trả vượt số còn nợ → `DEBT_PAYMENT_EXCEEDS_REMAIN`; trả nốt → `PAID`, khoản trả tiếp theo → `DEBT_ALREADY_PAID`.
3. Khoản nợ có `dueDate` hôm qua và còn nợ xuất hiện trong bộ lọc quá hạn và trong `summary`.
4. Tài khoản chi không đủ số dư và không cho phép âm → `ACCOUNT_BALANCE_INSUFFICIENT`, không thay đổi dữ liệu nào.
5. Gửi lại cùng `id` đợt trả: chỉ trừ tiền một lần.

#### 11. Rủi ro, chuyển đổi, câu hỏi mở
Cách sửa sai đợt trả nợ (hiện chỉ có điều chỉnh quỹ) `[CẦN DUYỆT]`.

---

### 6.8. MODULE M8 — ĐỔI TRẢ HÀNG & KIỂM KÊ KHO

#### 1. Mục tiêu & phạm vi
* **Làm:** (a) phiếu trả hàng theo hóa đơn gốc: hoàn tiền, nhập lại kho hoặc ghi hủy hỏng theo từng dòng, duyệt khi vượt ngưỡng; đổi hàng = một phiếu trả + một hóa đơn mới; (b) phiếu kiểm kê (đếm định kỳ và nhập tồn đầu kỳ): nháp → duyệt, chênh lệch tính tại thời điểm đếm, ghi vào sổ kho.
* **Không làm:** trả một phần thành phần của combo (V1: trả nguyên gói); tự động chuyển tiền hoàn vào tài khoản khách (chỉ ghi nhận, `BR-RET-03`); trả hàng cho nhà cung cấp.

#### 2. Phụ thuộc & hiện trạng
Phụ thuộc M2, M5. Chưa có mã đúng (logic cũ ghi đè tồn khi cân bằng kho: **bỏ**).

#### 3. Vai trò & cờ quyền
Tiếp nhận trả hàng: `return.create` (mọi vai trò). Duyệt trả hàng vượt ngưỡng: `return.approve` (ADMIN, MANAGER). Đếm kiểm kê: `stock.count` (mọi vai trò; STAFF chỉ nhập số đếm, không xem tồn hệ thống `[CẦN DUYỆT]`). Duyệt kiểm kê: `stock.adjust.approve` (ADMIN, MANAGER).

#### 4. Dữ liệu
* **Ghi (trả hàng, một giao dịch):** `ReturnOrder`, `ReturnOrderDetail`, `InvoiceDetail.returnedQuantity`, `Invoice.returnStatus`, `StockMovement` (`RETURN_IN` hoặc `WRITE_OFF`), `Product`, `InventoryBatch`, `AccountTransaction` (chi), `Customer.loyaltyPoints`, `Voucher` (hoàn tỷ lệ nếu có), `OperationHistory`.
* **Ghi (kiểm kê):** `StockAdjustment`, `StockAdjustmentDetail`; khi duyệt thêm `StockMovement` (`ADJUST_IN`/`ADJUST_OUT`), `Product`, `InventoryBatch`.
* **Bất biến:** I-01, I-02, I-05, I-09, I-13.

#### 5. Quy tắc nghiệp vụ
`BR-RET-01..08`, `BR-STK-01..04`, `BR-PRD-03`, `D13`, `D16`. Quy tắc riêng:
* **M8-R1 Điều kiện trả:** hóa đơn `COMPLETED`; mỗi dòng: số lượng trả ≤ đã bán − đã trả; hàng có serial: nêu đúng serial; combo: trả nguyên dòng cha (các dòng con theo tỷ lệ).
* **M8-R2 Giá hoàn** = thành tiền dòng sau giảm ÷ số lượng dòng gốc × số lượng trả, không vượt số đã thu; điểm tích lũy hoàn tỷ lệ. **Hóa đơn có voucher chỉ trả trọn:** phiếu phải gồm toàn bộ số hàng còn lại của mọi dòng, trả một phần → `422 RETURN_FULL_REQUIRED`; trả hết thì hoàn lại lượt dùng voucher (chủ dự án chốt 2026-10-28).
* **M8-R3 `restock`:** `true` → `RETURN_IN` theo giá vốn của dòng gốc, vào lại đúng lô nếu có (lô đã hết hạn thì ghi hủy); `false` → `WRITE_OFF`, không cộng tồn bán được.
* **M8-R4 Hoàn tiền:** `refundMethod` tiền mặt hoặc chuyển khoản, chi từ `accountId` (đủ số dư, `BR-CASH-01`). Chuyển khoản hoàn là thao tác ngoài hệ thống, hệ thống chỉ ghi nhận.
* **M8-R5 Duyệt:** nếu `refundApprovalThreshold > 0` và `totalRefundAmount` lớn hơn ngưỡng → `PENDING_APPROVAL` (chưa ghi kho, quỹ); duyệt → `COMPLETED` và ghi đầy đủ; từ chối → `REJECTED`. Người tạo phiếu **không** tự duyệt phiếu của chính mình `[CẦN DUYỆT]`.
* **M8-R6 Thuế:** `returnTime` là căn cứ kỳ thuế của khoản hoàn (`BR-RET-06`).
* **M8-R7 Kiểm kê — loại phiếu:** `COUNT` (đếm định kỳ) và `OPENING_BALANCE` (nhập tồn đầu kỳ; chỉ khi sản phẩm chưa có `StockMovement` hoặc cho phép bổ sung `[CẦN DUYỆT]`).
* **M8-R7a Tồn đầu kỳ cho hàng có hạn dùng:** dòng phiếu `OPENING_BALANCE` của sản phẩm theo dõi hạn dùng chưa có lô khai báo `new_batch` (`batch_code`, `expiry_date`, `manufacturing_date` tùy chọn) thay cho `batch_id`; hai trường không dùng cùng lúc, và `new_batch` bị từ chối ở phiếu `COUNT` hoặc sản phẩm không theo dõi hạn dùng (HTTP 400). Máy chủ tạo lô với số lượng 0 ngay khi lập phiếu nháp (cùng giao dịch, gửi lại cùng `id` không tạo thêm lô); duyệt phiếu mới ghi số lượng vào sổ kho. Mã lô đã có hàng báo `ADJUSTMENT_BATCH_EXISTS` (422). Lô rỗng còn sót sau khi hủy nháp được dùng lại (cập nhật hạn dùng), và không hiện ở danh sách lô còn hàng hay bị FEFO chọn vì chỉ xét `quantity > 0`. Không đổi lược đồ cơ sở dữ liệu.
* **M8-R8 Chênh lệch tính tại thời điểm đếm** (`BR-STK-03`): mỗi dòng ghi `countedAt` và `systemQuantity` lấy từ sổ kho tại `countedAt`; `diffQuantity = actualQuantity − systemQuantity`; duyệt ghi bút toán chênh lệch, **không ghi đè `stockQuantity`**.
* **M8-R9 Giá vốn của chênh lệch:** thiếu hụt tính theo giá vốn bình quân hiện tại (làm căn cứ giải trình hao hụt); thừa nhập theo giá vốn bình quân hiện tại (không đổi giá vốn bình quân). `[CẦN DUYỆT]` riêng với `OPENING_BALANCE`: nhập kèm giá vốn đơn vị.
* **M8-R10 Sản phẩm theo lô:** dòng kiểm kê chọn lô; tổng lô vẫn bằng tồn (I-02).
* **M8-R11 Nháp có thể sửa số đếm đến khi duyệt;** sau `APPROVED` không sửa.

#### 6. API

**Trả hàng**

| Phương thức, đường dẫn | Quyền | Request chính | Response chính |
|---|---|---|---|
| `GET /returns/lookup` | `return.create` | `q` (mã hóa đơn, SĐT, serial) | hóa đơn đủ điều kiện, các dòng còn trả được |
| `POST /returns` | `return.create` | `id`, `invoiceId`, `lines[{invoiceDetailId, quantity, serial?, restock, reason?}]`, `refundMethod`, `accountId`, `reason?` | phiếu (`returnCode`, `totalRefundAmount`, `status`) |
| `GET /returns` | `return.create` | `from`, `to`, `status`, `invoiceId`, `cursor` | danh sách |
| `GET /returns/{id}` | `return.create` | — | chi tiết |
| `POST /returns/{id}/approve` | `return.approve` | — | `COMPLETED` |
| `POST /returns/{id}/reject` | `return.approve` | `reason` | `REJECTED` |
| `GET /returns/refund-accounts` | `return.create` | — | tài khoản `ACTIVE` để hoàn tiền: `id`, `name`, `account_type`, `bank_name`, `is_default`, `status`; **không** có số dư |

**Kiểm kê**

| Phương thức, đường dẫn | Quyền | Request chính | Response chính |
|---|---|---|---|
| `POST /stock-adjustments` | `stock.count` | `id`, `adjustmentType`, `reason?`, `lines[{productId, batchId?, actualQuantity, countedAt?}]` | phiếu `DRAFT`, kèm `systemQuantity` và `diffQuantity` (ẩn tồn hệ thống với người không có quyền) |
| `PATCH /stock-adjustments/{id}` | `stock.count` | sửa/thêm/bớt dòng khi còn `DRAFT` | phiếu |
| `GET /stock-adjustments` | `stock.count` | `status`, `from`, `to`, `cursor` | danh sách |
| `GET /stock-adjustments/{id}` | `stock.count` | — | chi tiết, chênh lệch tô màu thừa/thiếu |
| `POST /stock-adjustments/{id}/approve` | `stock.adjust.approve` | — | `APPROVED`, các dòng `StockMovement` |
| `POST /stock-adjustments/{id}/cancel` | `stock.count` (người tạo) hoặc `stock.adjust.approve` | — | `CANCELLED` |

**Mã lỗi riêng M8:** `ADJUSTMENT_BATCH_EXISTS` (422), `RETURN_INVOICE_NOT_COMPLETED` (422), `RETURN_QUANTITY_EXCEEDED` (422), `RETURN_SERIAL_MISMATCH` (422), `RETURN_COMBO_PARTIAL_NOT_SUPPORTED` (422), `RETURN_FULL_REQUIRED` (422: hóa đơn có voucher phải trả trọn), `RETURN_PENDING_APPROVAL` (409: chưa thể sửa/hoàn tất), `RETURN_SELF_APPROVAL` (403), `ADJUSTMENT_NOT_DRAFT` (409), `ADJUSTMENT_PRODUCT_NOT_TRACKED` (422: dịch vụ/combo), `ACCOUNT_BALANCE_INSUFFICIENT` (422).

#### 7. Luồng chính & ngoại lệ
1. **Khách trả 1 chiếc lỗi:** tra theo serial → chọn dòng, `restock = false` (hàng lỗi) → hoàn tiền mặt → ghi `WRITE_OFF`, không tăng tồn bán được, quỹ giảm đúng số tiền hoàn.
2. **Khách trả hàng còn nguyên:** `restock = true` → `RETURN_IN`, tồn tăng 1.
3. **Hoàn tiền lớn:** vượt ngưỡng → chờ MANAGER/ADMIN duyệt; chưa duyệt chưa ảnh hưởng kho và quỹ.
4. **Đổi hàng:** phiếu trả + hóa đơn mới ở M5; chênh lệch thu/hoàn bình thường.
5. **Kiểm kê trong lúc vẫn bán:** đếm lúc 14:00, bán thêm 2 cái lúc 14:05, duyệt lúc 15:00 → chênh lệch tính theo tồn tại 14:00 nên 2 đơn bán không bị lệch.
6. **Cửa hàng bắt đầu dùng:** nhập tồn đầu kỳ bằng phiếu `OPENING_BALANCE`.

#### 8. Màn hình trên điện thoại
* **Trả hàng (mọi vai trò):** tìm hóa đơn (quét/nhập), chọn dòng và số lượng, chọn "nhập lại kho / hàng hỏng", chọn nguồn hoàn tiền (danh sách lấy từ `GET /returns/refund-accounts`, không hiện số dư); **MANAGER, ADMIN:** danh sách chờ duyệt (duyệt từ xa).
* **Kiểm kê:** danh sách phiếu, màn đếm bằng camera hoặc nhập tay (STAFF chỉ nhập số đếm), bảng chênh lệch thừa/thiếu, nút duyệt (MANAGER, ADMIN).

#### 9. Gói dịch vụ & hạn mức
Mọi gói. Chỉ xem được khi `EXPIRED`.

#### 10. Tiêu chuẩn nghiệm thu
1. Bán 1 máy giá 379.000, trả lại (`restock = false`): tồn bán được không tăng, có dòng `WRITE_OFF`; quỹ nguồn hoàn giảm đúng 379.000; doanh thu kỳ phát sinh giảm 379.000; `returnedQuantity = 1`.
2. Trả hàng `restock = true`: tồn tăng 1 theo giá vốn của dòng gốc.
3. Đơn có voucher: trả một phần → `RETURN_FULL_REQUIRED`; trả trọn hóa đơn thì giá hoàn mỗi dòng bằng thành tiền sau giảm ÷ số lượng, tổng hoàn không vượt số đã thu.
4. Trả quá số lượng còn trả được → `RETURN_QUANTITY_EXCEEDED`; trả combo theo dòng con riêng → `RETURN_COMBO_PARTIAL_NOT_SUPPORTED`.
5. Với `refundApprovalThreshold = 500.000`: hoàn 600.000 → `PENDING_APPROVAL`, kho và quỹ chưa đổi; MANAGER duyệt → ghi đủ; người tạo tự duyệt → `RETURN_SELF_APPROVAL`. Với ngưỡng 0: hoàn thẳng.
6. Kiểm kê: tồn hệ thống lúc đếm 10, đếm được 8 → duyệt ghi `ADJUST_OUT` 2; bán thêm 3 cái giữa lúc đếm và duyệt → tồn cuối đúng 5 (10 − 2 − 3), không bị ghi đè về 8.
7. Duyệt hai lần cùng phiếu → `ADJUSTMENT_NOT_DRAFT`; kiểm kê dịch vụ → `ADJUSTMENT_PRODUCT_NOT_TRACKED`.
8. Sau cả chuỗi, `stockQuantity` bằng tổng `StockMovement` (I-01).

#### 11. Rủi ro, chuyển đổi, câu hỏi mở
* Ngưỡng hoàn tiền và "không tự duyệt" `[CẦN DUYỆT]`.
* Cách xử lý đổi trả khác kỳ thuế: `[XÁC MINH]` (ghi nhận hiện hành: giảm trừ vào kỳ phát sinh).
* STAFF có xem tồn hệ thống khi đếm hay không (đếm mù giúp tránh gian lận): `[CẦN DUYỆT]`.

---

### 6.9. MODULE M9 — THU CHI & SỔ QUỸ NỘI BỘ

#### 1. Mục tiêu & phạm vi
* **Làm:** danh mục thu chi; phiếu chi (tiền điện, mặt bằng, lương...) và phiếu thu khác; ghi vào sổ cái tiền; báo cáo sổ quỹ theo tài khoản và kỳ (tồn đầu, tổng thu, tổng chi, tồn cuối).
* **Không làm:** chi phí nhập hàng (đã có phiếu nhập, `BR-CASH-07`); lương chi tiết theo nhân viên; chuyển quỹ (ở M1).

#### 2. Phụ thuộc & hiện trạng
Phụ thuộc M1. Chưa có mã đã xác nhận; coi như làm mới.

#### 3. Vai trò & cờ quyền
`cashbook.write` (ADMIN, MANAGER). Báo cáo sổ quỹ: ADMIN, MANAGER xem mọi tài khoản, chỉ xem (chủ dự án chốt 2026-10-28). STAFF mặc định không truy cập; STAFF được cấp `cashbook.write` lập phiếu và xem danh sách nhưng không xem báo cáo, không thấy số dư (chủ dự án chốt 2026-10-28). Báo cáo yêu cầu thêm quyền xem tài khoản như M1. Hủy phiếu: `account.manage`. Quản lý danh mục thu chi (tạo, sửa, ngừng, kích hoạt lại): ADMIN hoặc MANAGER có `cashbook.write` (`can_manage_expense_categories` trong `/auth/me`, cùng `can_view_balances`); STAFF được cấp `cashbook.write` chỉ `GET` danh mục và chọn khi lập phiếu (chủ dự án chốt 2026-10-29). Chuyển quỹ thuộc M1, không thuộc M9.

#### 4. Dữ liệu
* **Ghi (một giao dịch):** `Expense`, `AccountTransaction`, `OperationHistory`.
* **Đọc:** `ExpenseCategory`, `Account`, `AccountTransaction`.
* **Bất biến:** I-05, I-13.

#### 5. Quy tắc nghiệp vụ
`BR-CASH-01`, `BR-CASH-07`. Quy tắc riêng:
* **M9-R1 Danh mục** có `type` (`EXPENSE`/`OTHER_INCOME`) và `isTaxDeductible`; không xóa danh mục đã dùng (chỉ ngừng). Tên danh mục duy nhất theo (cửa hàng, loại), không phân biệt hoa thường, chuẩn hóa NFC, ràng buộc ở cơ sở dữ liệu (ADR D-03). V1 không xóa danh mục, chỉ ngừng và kích hoạt lại. `type` không đổi sau khi tạo. Đổi `isTaxDeductible` được; cờ chụp vào từng phiếu lúc lập (ADR D-14).
* **M9-R2 Phiếu:** `amount > 0` luôn là số dương; chiều thu/chi suy ra từ loại danh mục; tài khoản đang hoạt động; chi phải đủ số dư (`BR-CASH-01`).
* **M9-R3 Không sửa phiếu.** Sai sót: **hủy phiếu** (`void`). Chỉ ADMIN (`account.manage`) hủy, bắt buộc lý do, sinh một dòng sổ cái đối ứng (`refType = EXPENSE_VOID`), phiếu `VOIDED` một chiều, ghi `OperationHistory`; hủy phiếu thu khác là chi ra, áp `BR-CASH-01` (chủ dự án chốt 2026-10-28). **Ngoại lệ (M11, 2026-11-16):** ba trường chứng từ thuế `document_type`, `document_ref`, `pit_expense_group` không ảnh hưởng số tiền và sổ cái nên được bổ sung sau qua `PUT /tax/expenses/{id}/document` (cờ `tax.manage`, có audit, không đổi `request_hash`); tạo phiếu kèm chứng từ cũng cần `tax.manage`. Xem `specs/m11-spec.md` mục 16.
* **M9-R4 Thời điểm** (`expenseTime`) mặc định lúc tạo, lùi tối đa 30 ngày giờ Việt Nam; không cho tương lai (không dung sai) (chủ dự án chốt 2026-10-28). Ngoài khoảng cho phép: `EXPENSE_TIME_OUT_OF_RANGE`.
* **M9-R5 Báo cáo sổ quỹ:** tồn đầu kỳ = số dư tại đầu ngày `from` (giờ Việt Nam); tổng thu và tổng chi trong kỳ theo `AccountTransaction`; tồn cuối = tồn đầu + thu − chi; nguồn là sổ cái nên khớp I-05. Nguồn là mọi dòng sổ cái của phạm vi (không chỉ phiếu thu chi), kể cả dòng hủy và đối ứng; ranh giới ngày nửa mở theo giờ Việt Nam; `occurredAt` của dòng sổ là thời điểm ghi; chuyển quỹ gộp cả hai chân, kèm `breakdown`; phân trang keyset `limit`, `cursor`; các số liệu tổng và `as_of` không đổi giữa các trang; kỳ tối đa 366 ngày.
* **M9-R6 Khoản thu khác** (`OTHER_INCOME`) tách riêng khỏi doanh thu bán hàng trong báo cáo thuế (M11, `[XÁC MINH]`).

#### 6. API

| Phương thức, đường dẫn | Quyền | Request chính | Response chính |
|---|---|---|---|
| `GET /expense-categories` | `cashbook.write` | `type`, `status` | danh sách |
| `POST /expense-categories` | `cashbook.write` và `can_manage_expense_categories` (ADMIN, MANAGER) | `name`, `type`, `isTaxDeductible` | danh mục |
| `PATCH /expense-categories/{id}` | `cashbook.write` và `can_manage_expense_categories` (ADMIN, MANAGER) | `name?`, `isTaxDeductible?`, `status?` | danh mục |
| `POST /expenses` | `cashbook.write` | `id`, `categoryId`, `accountId`, `amount`, `expenseTime?`, `recipientName?`, `description?` | phiếu (`expenseCode`, kèm `is_tax_deductible` chụp từ danh mục) và dòng sổ cái; không trả `balance_after` |
| `GET /expenses` | `cashbook.write` | `from`, `to`, `categoryId`, `accountId`, `type`, `status` (`ACTIVE`/`VOIDED`), `limit`, `cursor` | danh sách (mỗi phiếu có `is_tax_deductible` và `category.is_tax_deductible`; không trả `balance_after`), `summary {total_expense, total_other_income, count}` (chỉ phiếu `ACTIVE`, cùng bộ lọc, ADR D-15), `next_cursor`, `total` |
| `GET /expenses/{id}` | `cashbook.write` | — | chi tiết (không trả `balance_after`) |
| `POST /expenses/{id}/void` | `account.manage` | `reason` | phiếu `VOIDED`, dòng đối ứng |
| `GET /cashbook/report` | `cashbook.write` và `can_view_balances` (ADMIN, MANAGER) | `accountId?`, `from`, `to`, `limit`, `cursor` | `as_of`, `opening_balance`, `total_in`, `total_out`, `closing_balance`, `breakdown[{txn_type, total_in, total_out, count}]`, `items`, `next_cursor`, `total` |
| `GET /cashbook/account-options` | `cashbook.write` | `include_inactive?` | `id`, `name`, `account_type`, `bank_name`, `is_default`, `status`; không trả số dư (ADR D-09) |

**Mã lỗi riêng M9:** `EXPENSE_CATEGORY_INACTIVE` (422), `EXPENSE_AMOUNT_INVALID` (400; áp cho số nguyên `< 1` hoặc `> 10.000.000.000.000`, kèm `details.min_amount`, `details.max_amount`), `EXPENSE_ALREADY_VOIDED` (409, kèm `details {status, voided_at, voided_by}`), `ACCOUNT_BALANCE_INSUFFICIENT` (422), `EXPENSE_TIME_OUT_OF_RANGE` (422), `EXPENSE_CATEGORY_NAME_ALREADY_USED` (409), `ACCOUNT_CLOSED` (422, mã M1 dùng lại), `STATE_CONFLICT` (409, hủy phiếu không có dòng gốc, phòng vệ), `REPORT_RANGE_TOO_LARGE` (400, kỳ > 366 ngày, mã M11 dùng lại).

#### 7. Luồng chính & ngoại lệ
1. **Chi tiền điện 1.500.000 bằng tiền mặt:** tạo phiếu → két giảm → xuất hiện trong sổ quỹ tiền mặt.
2. **Thu thanh lý đồ cũ:** phiếu thu loại `OTHER_INCOME`.
3. **Nhập nhầm số tiền:** ADMIN hủy phiếu và lập lại; sổ cái có dòng đối ứng để truy vết.

#### 8. Màn hình trên điện thoại
Danh sách phiếu thu chi (lọc theo ngày, danh mục), nút "Chi" và "Thu" nhanh, chọn danh mục và tài khoản, báo cáo sổ quỹ (chọn tài khoản và kỳ).

#### 9. Gói dịch vụ & hạn mức
Mọi gói. Xuất báo cáo sổ quỹ không thuộc M9: xuất thuộc M11 (`tax.manage`), hành vi khi `EXPIRED` do M11 quyết (chủ dự án chốt 2026-10-28, Q-12).

#### 10. Tiêu chuẩn nghiệm thu
1. Chi 1.500.000 tiền điện từ két có 5.000.000: két còn 3.500.000, phiếu xuất hiện trong `cashbook/report` với tồn đầu − chi = tồn cuối.
2. Chi quá số dư két (không cho âm) → `ACCOUNT_BALANCE_INSUFFICIENT`, không có phiếu và dòng sổ cái nào được tạo.
3. Phiếu thu `OTHER_INCOME` 300.000 cộng đúng vào tài khoản và không cộng vào doanh thu bán hàng ở M11.
4. ADMIN hủy phiếu chi 1.500.000: két trở về 5.000.000, có hai dòng sổ cái (chi và đối ứng), phiếu `VOIDED`; hủy lần hai → `EXPENSE_ALREADY_VOIDED`.
5. Báo cáo sổ quỹ một tháng: tồn đầu + tổng thu − tổng chi bằng đúng `currentBalance` cuối kỳ.
6. STAFF được cấp `cashbook.write` lập được phiếu nhưng `GET /cashbook/report` → `403`.
7. `GET /expenses` trả `summary`.
8. Đổi cờ thuế của danh mục không đổi cờ phiếu cũ.
9. STAFF được cấp `cashbook.write` tạo, sửa hoặc ngừng danh mục → `PERMISSION_DENIED`; vẫn `GET /expense-categories` và chọn danh mục khi lập phiếu được (chủ dự án chốt 2026-10-29).

#### 11. Rủi ro, chuyển đổi, câu hỏi mở
* Tên và mẫu sổ quỹ chuẩn (S3-HKD hay tên khác) `[XÁC MINH]` — khi chốt, báo cáo này là nguồn xuất tệp ở M11.

---

### 6.10. MODULE M10 — ĐỐI SOÁT NGÂN HÀNG BẰNG NHẬP SAO KÊ EXCEL/CSV

#### 1. Mục tiêu & phạm vi
* **Làm (V1):** ADMIN **nhập sao kê ngân hàng từ tệp Excel/CSV** (chọn tệp ngay trên điện thoại), hệ thống chuẩn hóa thành `BankTransaction`, **tự khớp** các khoản tiền vào với từng khoản thanh toán chuyển khoản (`Payment`) bằng `transferCode`, so số tiền của chính khoản đó, phân loại `MATCHED`, `UNDERPAID`, `OVERPAID`, `UNMATCHED`, `MANUAL_CONFIRMED`, `DUPLICATE`; ADMIN xử lý sai lệch bằng tay; có danh sách **khoản xác nhận thủ công chưa thấy tiền về** để rà soát; có thể nhập tay một giao dịch ngân hàng lẻ.
* **Giá trị:** khoản đang `PENDING_PAYMENT` mà tiền đã về được **xác nhận bằng dữ liệu ngân hàng thật** thay vì chỉ tin người xác nhận; khoản đã xác nhận thủ công được **đối chiếu ngược** với sao kê (giảm rủi ro gian lận ở M5).
* **Hoãn `[HOÃN]` (chỉ phần cần API ngân hàng):** **đồng bộ số dư tài khoản** từ ngân hàng. Nhận giao dịch tự động đã làm qua webhook biến động số dư SePay (`data_source = WEBHOOK`, dùng chung thuật toán khớp; xem `backend/Docs/M10_IMPLEMENTATION_REPORT.md` mục 9). Số dư tài khoản ngân hàng vẫn là **số dư sổ sách** (`BR-REC-06`); sao kê chỉ cho **số dư theo sao kê để tham chiếu**, không ghi đè sổ cái.
* **Không làm:** tự khớp tiền ra (`DEBIT` chỉ lưu); tự sửa số dư sổ sách theo sao kê; đọc sao kê dạng PDF/ảnh.

#### 2. Phụ thuộc & hiện trạng
Phụ thuộc M5 (thanh toán, `transferCode`), M1 (tài khoản loại `BANK`), M12 (tính năng `BANK_RECONCILIATION`). Mã đối soát cũ ở backend (khớp mã đơn với tổng tiền đơn, webhook bỏ qua xác thực khi dùng khóa mặc định) **không dùng lại**: viết mới theo thiết kế này; **vô hiệu hóa route webhook cũ và xóa khóa mặc định trước khi triển khai thật** (`BR-SEC-04`).

#### 3. Vai trò & cờ quyền
`reconciliation.manage` (chỉ ADMIN) cho mọi API của module. MANAGER/STAFF không thấy dữ liệu sao kê.

#### 4. Dữ liệu
* **Ghi:** `BankTransaction` (`dataSource = STATEMENT_IMPORT` hoặc `MANUAL`, các dòng cùng lần nhập chung `importBatchId`), `Reconciliation`, `Payment` (xác nhận: `confirmationSource = BANK_MATCH`), `Invoice` (có thể `COMPLETED`), `AccountTransaction` (khi xác nhận khoản, ghi theo luồng của M5), `Expense` (khi xử lý `RECORD_OTHER_INCOME`), `OperationHistory`, `Store.settings.bankImportMapping` (cấu hình cột theo tài khoản).
* **Đọc:** `Account`, `Payment`, `Invoice`.
* **Bất biến:** mỗi giao dịch ngân hàng có đúng một `Reconciliation` hiện hành; duy nhất (`accountId`, `sourceTransactionId`); `transferCode` duy nhất trong cửa hàng (I-11).

#### 5. Quy tắc nghiệp vụ
`BR-REC-01..09`, `BR-POS-07/08`, `BR-PAY-01`, `BR-CASH-01`. Quy tắc riêng:
* **M10-R1 Tệp nhập.** `.xlsx` hoặc `.csv` (UTF-8), tối đa 5 MB và 5.000 dòng `[NHÁP]`. Chọn **tài khoản loại `BANK`** đích khi nhập. Tệp quá lớn hoặc sai định dạng bị từ chối trước khi ghi bất cứ dòng nào.
* **M10-R2 Ánh xạ cột.** Hệ thống có sẵn mẫu cột cho các ngân hàng phổ biến và mẫu chung; ADMIN có thể tự chọn cột (ngày giờ, tiền vào, tiền ra hoặc số tiền kèm dấu, nội dung, số dư sau giao dịch, mã tham chiếu). Cấu hình được lưu theo tài khoản để lần sau không phải chọn lại. Mẫu từng ngân hàng cụ thể `[CẦN DUYỆT]` (chọn ngân hàng nào làm trước).
* **M10-R3 Xem trước rồi mới ghi.** Nhập hai bước: gọi `dryRun = true` để xem số dòng hợp lệ, dòng lỗi, dòng đã có, kết quả khớp dự kiến; chỉ khi ADMIN xác nhận mới ghi. Tất cả dòng của một lần nhập ghi trong **một giao dịch dữ liệu** (hỏng thì không dòng nào được ghi).
* **M10-R4 Chống trùng.** Mã giao dịch nguồn lấy từ cột tham chiếu nếu có; nếu sao kê không có, hệ thống **sinh từ băm** của (thời điểm, số tiền, chiều, số dư sau giao dịch nếu có, nội dung đã chuẩn hóa, số thứ tự trong nhóm dòng giống hệt). Nhập lại cùng tệp hoặc sao kê chồng lấn khoảng ngày không tạo dòng trùng; dòng đã có được đếm là `duplicateRows`. Hạn chế: nếu sao kê không có mã và không có số dư, hai giao dịch hoàn toàn giống nhau trong hai tệp chồng lấn có thể bị coi là một `[CẦN DUYỆT]` (khuyến nghị yêu cầu cột mã hoặc số dư).
* **M10-R5 Khớp và xác nhận khoản thanh toán.** Chỉ xét tiền vào (`CREDIT`). Thuật toán theo `BR-REC-02`. Khi khớp đủ số tiền: gọi đúng **dịch vụ xác nhận thanh toán của M5** trong cùng giao dịch dữ liệu (khóa dòng `Payment`, ghi `BANK_MATCH`, sinh `AccountTransaction`, hóa đơn đủ 100% thì `COMPLETED`). Khoản đã `CONFIRMED` bằng `MANUAL` mà nay khớp tiền thật: kết quả `MANUAL_CONFIRMED`, **không** sinh thêm dòng sổ cái, chỉ đóng vòng đối chiếu (`BR-REC-09`).
* **M10-R6 Xử lý sai lệch (chỉ ADMIN, có lý do, ghi nhật ký).** Hành động theo kết quả:

| Kết quả | Hành động cho phép | Tác dụng |
|---|---|---|
| `UNMATCHED` | `MATCH_TO_PAYMENT` (chọn khoản chờ, hệ thống gợi ý theo số tiền và thời gian) | Khớp tay rồi xử lý như khớp tự động |
| `UNMATCHED` | `RECORD_OTHER_INCOME` | Lập khoản thu khác (chọn danh mục), sinh dòng sổ cái vào tài khoản |
| `UNMATCHED` (lý do `EXPIRED_PAYMENT`) | `REFUND_CUSTOMER`, `RECORD_OTHER_INCOME`, `IGNORE` | Đơn đã hủy nên không tự hoàn tất; khuyến nghị hoàn khách |
| `OVERPAID` | `REFUND_CUSTOMER`, `RECORD_OTHER_INCOME`, `MATCH_TO_PAYMENT` (gán phần thừa cho khoản khác) | Phần thừa chưa vào sổ sách cho đến khi xử lý |
| `UNDERPAID` | `COLLECT_REMAINDER` | Hủy khoản chờ cũ, tạo khoản chuyển khoản đúng số đã nhận (xác nhận theo giao dịch này) và để phần còn thiếu chờ thu bằng cách khác (M5-R10), **chỉ khi hóa đơn còn `PENDING_PAYMENT`** `[CẦN DUYỆT]` |
| mọi kết quả chưa xử lý | `IGNORE` | Giao dịch không liên quan bán hàng (ví dụ chủ nộp thêm tiền); không đổi sổ sách |

`REFUND_CUSTOMER` không sinh dòng sổ cái vì tiền thừa chưa từng vào sổ sách; lần chuyển trả thực tế sẽ xuất hiện ở sao kê sau dưới dạng tiền ra (chỉ lưu).
* **M10-R7 Mốc thời gian** (`BR-REC-05`): `transactionTime` (mốc 1), `importedAt` (mốc 2), `reconciliationTime` (mốc 3), `processedAt` (mốc 4) lưu riêng.
* **M10-R8 Số dư tham chiếu.** Nếu sao kê có cột số dư, màn hình hiển thị **số dư theo sao kê của giao dịch mới nhất** cạnh **số dư sổ sách** và chênh lệch. Không có tác dụng ghi; muốn sửa số dư sổ sách dùng điều chỉnh quỹ ở M1 (`ADJUSTMENT`). Đây **không phải** đồng bộ số dư (phần hoãn).
* **M10-R9 Rà soát xác nhận thủ công.** Khoản `CONFIRMED` bằng `MANUAL` quá `manualVerifyGraceHours` (mặc định 48 giờ, `BR-POS-08`) mà chưa có `Reconciliation` được liệt kê để ADMIN kiểm tra. Danh sách này cũng đi vào `dataToReview` của M11.

#### 6. API

| Phương thức, đường dẫn | Quyền | Request chính | Response chính |
|---|---|---|---|
| `POST /reconciliation/imports` | `reconciliation.manage` | multipart: `file`, `importBatchId` (UUID), `accountId`, `mapping?`, `dryRun` (mặc định `true`) | tóm tắt (bên dưới) |
| `GET /reconciliation/import-mapping` | `reconciliation.manage` | `accountId` | cấu hình cột đã lưu hoặc mẫu gợi ý |
| `PUT /reconciliation/import-mapping` | `reconciliation.manage` | `accountId`, `mapping` | cấu hình đã lưu |
| `POST /bank-transactions` | `reconciliation.manage` | `id`, `accountId`, `transactionTime`, `amount`, `transactionType`, `description` | giao dịch (`dataSource = MANUAL`), tự chạy khớp |
| `GET /bank-transactions` | `reconciliation.manage` | `accountId`, `status`, `transactionType`, `from`, `to`, `importBatchId`, `q`, `cursor` | danh sách |
| `POST /reconciliation/rematch` | `reconciliation.manage` | `accountId?` | số giao dịch được khớp lại (các giao dịch `NEW`/`UNMATCHED` của tiền vào) |
| `GET /reconciliation` | `reconciliation.manage` | `result`, `processingStatus`, `from`, `to`, `cursor` | danh sách kết quả đối soát |
| `GET /reconciliation/{id}` | `reconciliation.manage` | — | chi tiết, giao dịch ngân hàng, khoản thanh toán liên quan, **gợi ý khớp** |
| `POST /reconciliation/{id}/resolve` | `reconciliation.manage` | `action`, `paymentId?`, `categoryId?`, `note` | kết quả sau xử lý |
| `GET /reconciliation/unverified-payments` | `reconciliation.manage` | `cursor` | khoản xác nhận thủ công quá hạn chưa có tiền về |
| `GET /reconciliation/dashboard` | `reconciliation.manage` | `from?`, `to?` | số lượng theo kết quả và trạng thái, tiền chờ xử lý, lần nhập gần nhất, số dư sổ sách so với số dư theo sao kê theo từng tài khoản ngân hàng |

**Phản hồi `POST /reconciliation/imports`:** `importBatchId`, `dryRun`, `dateRange`, `totalRows`, `creditRows`, `debitRows`, `newRows`, `duplicateRows`, `invalidRows[{row, reason}]`, kết quả khớp (`matched`, `manualConfirmed`, `underpaid`, `overpaid`, `unmatched`), `statementEndBalance?`. Khi `dryRun = true` chỉ **dự kiến**, không ghi gì. Gửi lại cùng `importBatchId` sau khi đã ghi trả lại đúng kết quả cũ.

**Mã lỗi riêng M10:** `IMPORT_FILE_INVALID` (422, `details`: dòng và lý do), `IMPORT_FILE_TOO_LARGE` (413), `IMPORT_MAPPING_REQUIRED` (422: chưa xác định được cột), `IMPORT_ACCOUNT_NOT_BANK` (422), `RECONCILIATION_ALREADY_RESOLVED` (409), `RESOLUTION_NOT_ALLOWED` (422: hành động không hợp với kết quả), `PAYMENT_NOT_PENDING` (409: khoản đã hủy hoặc hết hạn khi khớp tay).

#### 7. Luồng chính & ngoại lệ
1. **Cuối ngày, nhập sao kê:** ADMIN tải sao kê từ ứng dụng ngân hàng (xlsx/csv) → mở màn nhập → chọn tài khoản và tệp → xem trước: 42 dòng, 30 tiền vào, 3 đã có, 1 dòng lỗi → xác nhận → 27 `MATCHED`, 2 `MANUAL_CONFIRMED`, 1 `UNMATCHED`; các hóa đơn đang chờ tự `COMPLETED`.
2. **Khách chuyển thiếu 20.000:** `UNDERPAID`, khoản chờ vẫn chờ; thu ngân thu thêm tiền mặt hoặc ADMIN chọn `COLLECT_REMAINDER` khi hóa đơn còn trong hạn.
3. **Khách chuyển sau khi đơn hết hạn:** `UNMATCHED` lý do `EXPIRED_PAYMENT`; ADMIN chọn hoàn khách hoặc ghi thu khác.
4. **Nhân viên xác nhận thủ công nhưng không có tiền:** sau 48 giờ khoản hiện trong danh sách chưa có tiền về; ADMIN điều tra, nếu sai thì xử lý bằng hoàn tiền/điều chỉnh có nhật ký.
5. **Nhập lại cùng tệp:** toàn bộ dòng là `duplicateRows`, không đổi dữ liệu.
6. **Tệp sai cột:** `IMPORT_MAPPING_REQUIRED`, ADMIN chọn cột, lưu cho lần sau.
7. **Lỗi giữa chừng:** không dòng nào của lần nhập được ghi.

#### 8. Màn hình trên điện thoại (ADMIN)
* **Nhập sao kê:** chọn tài khoản → chọn tệp từ bộ nhớ điện thoại hoặc ứng dụng chia sẻ (Zalo, email, trình duyệt) → màn chọn cột nếu chưa có cấu hình → màn xem trước (số liệu và dòng lỗi) → nút "Ghi và đối soát".
* **Tổng quan đối soát:** thẻ theo kết quả (đã khớp, chưa khớp, lệch tiền, chờ xử lý), lần nhập gần nhất, số dư sổ sách và số dư theo sao kê.
* **Danh sách cần xử lý:** từng giao dịch kèm gợi ý, nút hành động (khớp, thu khác, hoàn khách, bỏ qua) bắt buộc nhập lý do.
* **Chưa thấy tiền về:** danh sách khoản xác nhận thủ công quá hạn, mở được hóa đơn liên quan.
* **Nhập tay một giao dịch** khi không có tệp.

#### 9. Gói dịch vụ & hạn mức
Tính năng `BANK_RECONCILIATION` (gói BASIC không có, xem ma trận gói ở SYSTEM_SPECIFICATION mục 3). Hết hạn thuê bao (`EXPIRED`): chỉ xem, không nhập thêm hay xử lý. Hạn mức kích thước tệp nêu ở M10-R1.

#### 10. Tiêu chuẩn nghiệm thu
1. Hóa đơn 379.000 gồm khoản VietQR 279.000 đang chờ; nhập sao kê có dòng tiền vào 279.000 với nội dung chứa đúng `transferCode` (viết hoa, thường, có khoảng trắng, không dấu): khoản `CONFIRMED` (`BANK_MATCH`), hóa đơn `COMPLETED`, đúng một dòng `AccountTransaction`; kết quả `MATCHED`.
2. Tiền vào 259.000 cho khoản cần thu 279.000: `UNDERPAID`, khoản vẫn chờ, hóa đơn vẫn `PENDING_PAYMENT`; tiền vào 300.000: `OVERPAID`, khoản xác nhận đúng 279.000, phần thừa 21.000 chưa vào sổ sách.
3. Khoản đã xác nhận thủ công rồi nhập sao kê khớp: `MANUAL_CONFIRMED`, **không** thêm dòng sổ cái, số dư sổ sách không đổi.
4. Hóa đơn đã `CANCELLED` do hết hạn mà tiền về: `UNMATCHED` lý do `EXPIRED_PAYMENT`, hóa đơn không tự hồi sinh.
5. Hai hóa đơn có mã khác nhau, tiền vào đúng số của hóa đơn thứ hai nhưng nội dung chứa mã hóa đơn thứ nhất: so với số tiền của **khoản có mã trong nội dung**, ra `UNDERPAID` hoặc `OVERPAID` chứ không khớp nhầm.
6. Nhập hai lần cùng tệp, hoặc hai tệp chồng lấn một ngày: số dòng trong `BankTransaction` không tăng quá số giao dịch thật; lần hai báo `duplicateRows` đúng.
7. `dryRun = true` không tạo bản ghi nào (đếm bảng trước và sau).
8. Tệp có một dòng sai định dạng ngày: dòng đó nằm trong `invalidRows` ở bước xem trước; hành vi khi ghi (bỏ dòng lỗi hay từ chối cả tệp) theo quyết định ở mục 9 `[CẦN DUYỆT]`.
9. Sao kê có cột số dư: màn tổng quan hiện số dư theo sao kê và chênh lệch so với sổ sách; `Account.currentBalance` **không đổi** sau khi nhập.
10. MANAGER, STAFF gọi bất kỳ API M10 → `PERMISSION_DENIED`; gói BASIC → `ENTITLEMENT_REQUIRED`.
11. Khoản xác nhận thủ công lúc 08:00 ngày 1, chưa có sao kê khớp đến 08:01 ngày 3: xuất hiện trong `/reconciliation/unverified-payments`.
12. `resolve` hai lần cùng một kết quả: lần hai `RECONCILIATION_ALREADY_RESOLVED`; mọi `resolve` có lý do và một bản ghi `OperationHistory`.

#### 11. Rủi ro, chuyển đổi, câu hỏi mở
* Định dạng sao kê mỗi ngân hàng khác nhau và thay đổi theo thời gian: giảm bằng ánh xạ cột do người dùng chỉnh được, mẫu chỉ là gợi ý.
* Nhập thủ công phụ thuộc kỷ luật của ADMIN (không nhập thì không đối soát): bảng điều khiển hiển thị "lần nhập gần nhất" và cảnh báo khi quá lâu.
* Sao kê không có mã giao dịch: khả năng coi nhầm hai giao dịch giống hệt là một (M10-R4).
* Khi sau này có API ngân hàng: thêm bộ nhận webhook và đồng bộ số dư, **dùng lại cùng bảng, cùng thuật toán khớp**; chỉ thêm nguồn dữ liệu `WEBHOOK` và quy tắc `BR-REC-07`. Không phải làm lại M10.

---

### 6.11. MODULE M11 — BÁO CÁO & DỮ LIỆU THUẾ

> **Cập nhật 2026-11-16 (chủ dự án chốt): phần THUẾ của M11 lấy `frontend/doc/specs/m11-spec.md` (v2.3) làm nguồn chuẩn.** Khi lệch, đặc tả thắng. Các mục dưới đây về thuế đã **lỗi thời**: M11-R1 (kỳ khai cố định theo quý), M11-R3 (thuế theo bảng ngành `DISTRIBUTION` 1% / 0,5% của luật, không dùng snapshot `TaxCategory`), M11-R6..R10, vòng đời tờ khai (`amendment_no`, `supersedes_id` thay `version`/`SUPERSEDED`), bảng `tax_*` thay `TaxData`, hóa đơn điện tử và dịch vụ `einvoice-mock` (nay **nằm trong** M11), API `/tax/*` và quyền `tax.view`/`tax.manage`, tên trường snake_case. Phần **báo cáo quản trị** (`/reports/*`, M11-R4, M11-R5) vẫn theo roadmap này. Roadmap sẽ được viết lại cho khớp khi M11 vào giai đoạn code.

#### 1. Mục tiêu & phạm vi
* **Làm:** báo cáo tổng quan trong ngày, doanh thu theo kỳ, sản phẩm bán chạy, lãi lỗ, dòng tiền thực nhận, giá trị tồn kho; **dữ liệu thuế theo kỳ**: xem trước, lưu nháp, rà soát, chốt, xuất tệp; cảnh báo tồn thấp/cận hạn.
* **Không làm:** tự nộp tờ khai lên cổng thuế; hóa đơn điện tử; lương chi tiết; tính thuế theo ngưỡng/miễn thuế một cách khẳng định (chỉ hiển thị kèm `[XÁC MINH]` cho đến khi kế toán xác nhận, `BR-TAX-08`).

#### 2. Phụ thuộc & hiện trạng
Phụ thuộc M5, M8, M9. Backend thuế hiện **chỉ tính đơn đã đối soát, ranh giới quý theo UTC**: **viết lại** theo `D3`, `D11`. Frontend giữ chỗ (tổng quan có sẵn, cần đối chiếu nguồn số liệu).

#### 3. Vai trò & cờ quyền
`report.view` và `tax.manage` chỉ ADMIN (`BR-TAX-07`). MANAGER chỉ thấy cảnh báo tồn thấp/cận hạn ở màn Kho (M2), không thấy báo cáo tài chính.

#### 4. Dữ liệu
* **Đọc:** `Invoice`, `InvoiceDetail`, `Payment`, `ReturnOrder(Detail)`, `Expense`, `ExpenseCategory`, `StockMovement`, `Product`, `AccountTransaction`, `TaxCategory`.
* **Ghi:** `TaxData` (kèm `lines`, `ruleSnapshot`, `dataToReview`), `OperationHistory`.
* **Bất biến:** I-15 (`TaxData` đã chốt không sửa).

#### 5. Quy tắc nghiệp vụ
`BR-TAX-01..08`, `D3`, `D11`, `BR-RET-06`. Quy tắc riêng:
* **M11-R1 Ranh giới kỳ** theo `Asia/Ho_Chi_Minh`; kỳ tháng hoặc quý theo `Store.taxFilingPeriod`.
* **M11-R2 Doanh thu tính thuế** (`BR-TAX-01`) = tổng thành tiền sau giảm của các dòng `NORMAL` + `COMBO_CHILD` thuộc hóa đơn `COMPLETED` có `completedAt` trong kỳ, **trừ** tiền hoàn của phiếu trả có `returnTime` trong kỳ. Không phụ thuộc phương thức hay trạng thái thanh toán/đối soát.
* **M11-R3 Thuế** theo `TaxCategory` đã chụp ở dòng hóa đơn: `thuế = Σ nhóm (doanh thu ròng × thuế suất)`, làm tròn nửa lên về VNĐ trên tổng nhóm (`BR-TAX-06`). Doanh thu ròng theo nhóm = bán − hoàn theo nhóm.
* **M11-R4 Lãi lỗ (quản trị):**
  * `Doanh thu thuần = doanh thu bán hàng sau giảm − tiền hoàn trả`.
  * `Giá vốn hàng bán = Σ (costPrice dòng bán × số lượng) − Σ (giá vốn dòng trả restock)`; hàng `WRITE_OFF` và thiếu hụt kiểm kê tính vào chi phí hao hụt `[CẦN DUYỆT]`.
  * `Lợi nhuận gộp = doanh thu thuần − giá vốn hàng bán`.
  * `Lợi nhuận ròng = lợi nhuận gộp − chi phí vận hành (Expense loại EXPENSE chưa hủy) − phí thanh toán (paymentFee)` `[CẦN DUYỆT]`.
  * Đây là số **quản trị**, không đồng nhất với số kê khai thuế.
* **M11-R5 Dòng tiền thực nhận** (`BR-REC-08`): `Σ thanh toán đã xác nhận trong kỳ − phí thanh toán − tiền hoàn đã chi`.
* **M11-R6 Rà soát** (`BR-TAX-04`): kèm danh sách cần rà soát — thanh toán xác nhận thủ công, hóa đơn chờ lâu, sản phẩm chưa có nhóm thuế phù hợp, khoản thu khác. Cảnh báo, **không đổi số doanh thu**. Giá trị chưa đối soát/lệch tiền chỉ có nghĩa khi M10 hoạt động.
* **M11-R7 Chốt kỳ:** `DRAFT → FINALIZED` (không sửa); chỉnh sau khi chốt tạo `version` mới, bản cũ `SUPERSEDED`. Bản nháp xuất tệp phải ghi "NHÁP". `status = SUBMITTED` là ghi nhận thủ công người dùng đã nộp (hệ thống không nộp hộ).
* **M11-R8 Khoản thu khác** hiển thị riêng khỏi doanh thu bán hàng; cách tính thuế riêng `[XÁC MINH]`.
* **M11-R9 Ngưỡng doanh thu** (ví dụ 1 tỷ/năm theo ghi nhận chủ dự án, `[XÁC MINH]`) lấy từ cấu hình hệ thống có ngày hiệu lực (`BR-TAX-08`); hệ thống hiển thị doanh thu lũy kế năm so với ngưỡng như **thông tin tham khảo**, không kết luận miễn/không miễn thuế.
* **M11-R10 Tệp xuất:** bảng kê doanh thu, bảng kê chi phí, sổ quỹ và bản tổng hợp thuế theo kỳ, định dạng Excel. **Tên và mã mẫu sổ chuẩn** (S1/S2/S3-HKD hay bộ khác) và định dạng tờ khai `[XÁC MINH]`; ở V1 tệp ghi tiêu đề mô tả nghiệp vụ, mã mẫu là cấu hình.

#### 6. API

| Phương thức, đường dẫn | Quyền | Request chính | Response chính |
|---|---|---|---|
| `GET /reports/overview` | `report.view` | `date?` (mặc định hôm nay) | doanh thu, số đơn, tiền mặt/chuyển khoản, đơn chờ, cảnh báo (tồn thấp, cận hạn, quá hạn nợ) |
| `GET /reports/revenue` | `report.view` | `from`, `to`, `groupBy` (`day`/`week`/`month`), `paymentMethod?`, `createdBy?` | chuỗi doanh thu |
| `GET /reports/top-products` | `report.view` | `from`, `to`, `limit`, `by` (`quantity`/`revenue`/`profit`) | sản phẩm bán chạy |
| `GET /reports/profit-loss` | `report.view` | `from`, `to` | các dòng ở M11-R4 |
| `GET /reports/cashflow` | `report.view` | `from`, `to` | tiền thực nhận theo ngày và phương thức |
| `GET /reports/inventory-valuation` | `report.view` | — | tồn và giá trị theo giá vốn bình quân |
| `GET /tax/categories` | `tax.manage` | `at?` | nhóm thuế đang hiệu lực (chỉ đọc) |
| `GET /tax/periods/{period}/preview` | `tax.manage` | — | số liệu tính nhanh của kỳ (không lưu) |
| `POST /tax/data` | `tax.manage` | `id`, `period` | `TaxData` `DRAFT` (kèm `lines`, `ruleSnapshot`, `dataToReview`) |
| `GET /tax/data` | `tax.manage` | `period?`, `status?` | danh sách phiên bản |
| `GET /tax/data/{id}` | `tax.manage` | — | chi tiết |
| `POST /tax/data/{id}/finalize` | `tax.manage` | — | `FINALIZED` |
| `POST /tax/data/{id}/mark-submitted` | `tax.manage` | `submittedAt?`, `note?` | `SUBMITTED` |
| `GET /tax/data/{id}/export` | `tax.manage` | `kind` (`revenue`/`expense`/`cashbook`/`summary`) | tệp Excel |

**Mã lỗi riêng M11:** `TAX_PERIOD_INVALID` (400), `TAX_DATA_FINALIZED` (409: không sửa bản đã chốt), `TAX_DATA_NOT_FINALIZED` (409: chưa chốt mà đòi đánh dấu đã nộp), `TAX_CATEGORY_MISSING` (422: sản phẩm không có nhóm thuế hiệu lực tại ngày bán), `REPORT_RANGE_TOO_LARGE` (400).

#### 7. Luồng chính & ngoại lệ
1. **Cuối quý:** ADMIN mở màn thuế → xem trước kỳ → tạo bản nháp → xem danh sách cần rà soát → xử lý (ví dụ kiểm tra các khoản xác nhận thủ công) → chốt → xuất tệp.
2. **Phát hiện sai sau khi chốt:** chỉnh dữ liệu nguồn (ví dụ đổi trả đúng kỳ) → tạo phiên bản mới của kỳ, bản cũ `SUPERSEDED`.
3. **Hóa đơn hoàn tất lúc 00:30 sáng ngày 1 tháng/quý mới (giờ Việt Nam):** thuộc kỳ mới (không bị cắt theo UTC).
4. **Kỳ có trả hàng của hóa đơn kỳ trước:** giảm vào kỳ phát sinh trả hàng.

#### 8. Màn hình trên điện thoại
* **ADMIN:** tổng quan ngày (đã có khung), biểu đồ doanh thu/lợi nhuận, sản phẩm bán chạy, lãi lỗ, dòng tiền, tồn kho; màn thuế (chọn kỳ, xem trước, bản nháp, danh sách rà soát, chốt, xuất Excel và chia sẻ qua ứng dụng khác).
* **MANAGER:** chỉ cảnh báo tồn thấp/cận hạn, nợ quá hạn ở màn của họ.

#### 9. Gói dịch vụ & hạn mức
Tính năng `REPORTS`, `TAX_EXPORT` khóa theo gói (BASIC không có, ma trận `NHÁP`). Khi `EXPIRED`: **vẫn xuất được sổ sách và tệp thuế** của dữ liệu đã có (`BR-SUB-03`).

#### 10. Tiêu chuẩn nghiệm thu
1. Kỳ có 3 hóa đơn `COMPLETED` 1.000.000, 2.000.000, 500.000 (đều nhóm phân phối hàng hóa) và một phiếu trả 500.000: doanh thu ròng 3.000.000; thuế GTGT = 3.000.000 × 1% = 30.000; TNCN = 3.000.000 × 0,5% = 15.000 (theo cấu hình `TaxCategory` thử).
2. Hóa đơn thanh toán tiền mặt hoàn toàn (không đối soát) vẫn được tính vào doanh thu thuế.
3. Hóa đơn hoàn tất 00:30 ngày 01/10 giờ Việt Nam tính vào quý 4, không vào quý 3.
4. Combo 300.000: doanh thu tính theo hai dòng con, tổng 300.000 (không 600.000).
5. Bản `FINALIZED` không sửa được (`TAX_DATA_FINALIZED`); tạo lại sinh `version = 2`, bản cũ `SUPERSEDED`; tệp xuất từ nháp có chữ "NHÁP".
6. Doanh thu quản trị: lợi nhuận gộp = doanh thu thuần − giá vốn từ `costPrice` đã chụp; thay đổi giá vốn hiện tại không làm đổi báo cáo kỳ cũ.
7. MANAGER và STAFF gọi `GET /reports/*` hoặc `/tax/*` → `PERMISSION_DENIED`.
8. Thuê bao `EXPIRED`: vẫn tải được tệp xuất kỳ cũ; không tạo được `TaxData` mới nếu coi là thao tác ghi `[CẦN DUYỆT]`.

#### 11. Rủi ro, chuyển đổi, câu hỏi mở
* Toàn bộ biểu mẫu và công thức thuế phụ thuộc xác minh pháp lý (mục 8 của SYSTEM_SPECIFICATION). Cần kế toán duyệt công thức, nhóm thuế, ngưỡng và tên mẫu sổ **trước khi** coi M11 là xong.
* Chi phí hao hụt (hàng hỏng, thiếu hụt kiểm kê) tính vào lãi lỗ thế nào: `[CẦN DUYỆT]`.
* Khi tạo bản nháp có được coi là "ghi" lúc `EXPIRED` không: `[CẦN DUYỆT]`.

---

### 6.12. MODULE M12 — GÓI DỊCH VỤ & QUYỀN SỬ DỤNG

#### 1. Mục tiêu & phạm vi
* **Làm:** gói dịch vụ (dùng thử, các gói trả phí), tính năng và hạn mức từng gói, thuê bao theo cửa hàng, trạng thái thuê bao, kiểm tra quyền sử dụng ở mọi request, chế độ chỉ đọc khi hết hạn, đếm mức dùng, lịch sử sự kiện thuê bao; tác vụ nền chuyển trạng thái; **ghi nhận thanh toán thuê bao do bên vận hành thực hiện** (V1 thu ngoài, `D15`).
* **Không làm ở V1:** thanh toán trong ứng dụng qua Google Play Billing (tạm bỏ qua, `D15`); thanh toán tự động qua cổng web; hóa đơn thuê bao; đại lý.

#### 2. Phụ thuộc & hiện trạng
Phụ thuộc M1. Chưa có mã. **Lõi kiểm tra quyền sử dụng làm cùng M1** (giai đoạn 1) để các module sau tái sử dụng.

#### 3. Vai trò & cờ quyền
* **Người dùng cửa hàng:** ADMIN xem thuê bao, gói, mức dùng, lịch sử (cờ `user.manage`); MANAGER/STAFF không thấy chi tiết gói.
* **Bên vận hành hệ thống (không phải người dùng cửa hàng):** kích hoạt/gia hạn/đổi/hủy thuê bao qua **API nội bộ** xác thực bằng thông tin riêng của bên vận hành (không dùng token người dùng), không có giao diện trong ứng dụng ở V1 `[CẦN DUYỆT]`.

#### 4. Dữ liệu
`Plan`, `PlanFeature`, `StoreSubscription`, `SubscriptionEvent`, `UsageCounter`. Bất biến I-12.

#### 5. Quy tắc nghiệp vụ
`BR-SUB-01..06`, `D14`, `D15`. Quy tắc riêng:
* **M12-R1 Trạng thái** (`BR-SUB-02`): `TRIAL → ACTIVE | EXPIRED`; `ACTIVE → GRACE → EXPIRED`; `EXPIRED → ACTIVE` khi ghi nhận thanh toán; `CANCELLED` = không gia hạn, dùng đến hết kỳ rồi `EXPIRED`.
* **M12-R2 Tác vụ nền** chạy định kỳ (ví dụ mỗi giờ `[NHÁP]`): `TRIAL` quá `trialEndsAt` → `EXPIRED`; `ACTIVE` quá `currentPeriodEnd` → `GRACE` (số ngày ân hạn `[NHÁP]` 3); `GRACE` quá `graceEndsAt` → `EXPIRED`; mỗi chuyển trạng thái sinh `SubscriptionEvent`.
* **M12-R3 Kiểm tra quyền sử dụng** theo mục 4.3: tính năng (`PlanFeature`) và hạn mức (`Plan.limits`, `UsageCounter`); kết quả không cache dài hạn (V1 chỉ online).
* **M12-R4 Chế độ chỉ đọc** (`EXPIRED`): chặn mọi API ghi nghiệp vụ, vẫn cho đăng nhập, đổi mật khẩu, xem, xuất sổ sách/thuế, và các API M12.
* **M12-R5 Hạ gói/hết hạn:** không xóa dữ liệu; vượt hạn mức thì chặn **tạo mới**, giữ nguyên dữ liệu đang có; người dùng vượt số lượng cho phép: `[CẦN DUYỆT]` (đề xuất: không khóa ai, chỉ chặn tạo thêm).
* **M12-R6 Ghi nhận thanh toán** (V1, API nội bộ): bên vận hành nhận chuyển khoản ngoài hệ thống rồi gọi API ghi nhận (`planCode`, số kỳ, số tiền, mã tham chiếu); hệ thống đặt `currentPeriodStart/End`, `status = ACTIVE`, `source = MANUAL`, ghi `SubscriptionEvent` kèm `externalRef`. Gia hạn khi chưa hết hạn cộng nối tiếp vào cuối kỳ hiện tại.
* **M12-R7 Nguồn dữ liệu quyền sử dụng duy nhất** là máy chủ; ứng dụng không tự quyết (ẩn/hiện chỉ để thuận tiện).
* **M12-R8 Gói và giá là dữ liệu** (`Plan`, `PlanFeature`), đổi bảng giá không cần phát hành ứng dụng mới; **giá không nằm trong ứng dụng** để tránh lệch với kênh thu.
* **M12-R9 `UsageCounter`** theo kỳ (ví dụ tháng) cho các chỉ số có phí biến đổi (lượt AI); đếm nguyên tử cùng lúc kiểm hạn mức.

#### 6. API

**Dành cho người dùng cửa hàng**

| Phương thức, đường dẫn | Quyền | Response chính |
|---|---|---|
| `GET /subscription` | `user.manage` | gói hiện tại, trạng thái, `trialEndsAt`, `currentPeriodEnd`, `graceEndsAt`, tính năng, hạn mức, mức dùng |
| `GET /subscription/plans` | `user.manage` | các gói đang bán, tính năng, hạn mức (giá lấy từ dữ liệu gói) |
| `GET /subscription/events` | `user.manage` | lịch sử thuê bao của cửa hàng |

(Thông tin trạng thái ngắn gọn của gói còn trả kèm `GET /auth/me`, để ứng dụng hiện biểu ngữ "sắp hết hạn", "chỉ xem".)

**API nội bộ cho bên vận hành** (đường dẫn dưới `/internal`, xác thực khóa riêng, **không** cho người dùng cửa hàng truy cập)

| Phương thức, đường dẫn | Nội dung |
|---|---|
| `GET /internal/subscriptions` | Tìm thuê bao theo cửa hàng, trạng thái, sắp hết hạn |
| `POST /internal/subscriptions/{storeId}/payments` | Ghi nhận thanh toán, đặt/gia hạn kỳ (`planCode`, `periods`, `amount`, `externalRef`) |
| `POST /internal/subscriptions/{storeId}/change-plan` | Đổi gói |
| `POST /internal/subscriptions/{storeId}/cancel` | Không gia hạn |
| `POST /internal/subscriptions/{storeId}/extend-trial` | Gia hạn dùng thử (có lý do) |

**Mã lỗi riêng M12:** `SUBSCRIPTION_PLAN_UNKNOWN` (422), `SUBSCRIPTION_INVALID_TRANSITION` (409), `INTERNAL_AUTH_FAILED` (401).

#### 7. Luồng chính & ngoại lệ
1. **Cửa hàng mới:** đăng ký → `TRIAL` 14 ngày `[NHÁP]` đủ tính năng → còn 3 ngày hiện biểu ngữ nhắc → trả phí (chuyển khoản ngoài) → bên vận hành ghi nhận → `ACTIVE`.
2. **Quá hạn:** `ACTIVE → GRACE` vẫn dùng bình thường nhưng có cảnh báo → hết ân hạn → `EXPIRED`: chỉ xem và xuất → thanh toán → `ACTIVE`.
3. **Vượt hạn mức nhân viên:** tạo nhân viên thứ 4 ở gói tối đa 3 → `QUOTA_EXCEEDED` kèm gợi ý nâng gói.
4. **Gói không có AI:** gọi `/ai/chat` → `ENTITLEMENT_REQUIRED`.

#### 8. Màn hình trên điện thoại
* **ADMIN:** màn "Gói dịch vụ" (gói, ngày hết hạn, mức dùng, tính năng, hướng dẫn thanh toán/liên hệ), biểu ngữ trạng thái ở màn tổng quan.
* **Mọi vai trò:** biểu ngữ "Chế độ chỉ xem" khi hết hạn; các nút ghi bị vô hiệu kèm lời giải thích.

#### 9. Gói dịch vụ & hạn mức
Bản thân module này định nghĩa gói. Bảng minh họa ở SYSTEM_SPECIFICATION 3.4 (`NHÁP`). Không khóa tính toàn vẹn dữ liệu kế toán (`BR-SUB-03`).

#### 10. Tiêu chuẩn nghiệm thu
1. Đăng ký cửa hàng sinh thuê bao `TRIAL` với `trialEndsAt` = ngày đăng ký + số ngày dùng thử.
2. Gói có tối đa 3 nhân viên: tạo người thứ 4 → `QUOTA_EXCEEDED`; người dùng cũ vẫn đăng nhập bình thường.
3. Đặt thuê bao `EXPIRED` (qua API nội bộ hoặc đổi ngày thử): `POST /pos/checkout` → `SUBSCRIPTION_READ_ONLY`; `GET /pos/invoices` và `GET /tax/data/{id}/export` vẫn trả dữ liệu.
4. Tác vụ nền: `ACTIVE` quá `currentPeriodEnd` → `GRACE`; quá `graceEndsAt` → `EXPIRED`; mỗi bước có một `SubscriptionEvent`.
5. Gọi API nội bộ ghi nhận thanh toán khi `EXPIRED` → `ACTIVE`, kỳ mới tính từ ngày ghi nhận; với `ACTIVE` chưa hết hạn → cộng nối tiếp.
6. Người dùng cửa hàng (kể cả ADMIN) gọi `/internal/*` bằng token người dùng → `INTERNAL_AUTH_FAILED`.
7. Gói không có tính năng X: API của tính năng X → `ENTITLEMENT_REQUIRED`, dữ liệu không bị thay đổi.

#### 11. Rủi ro, chuyển đổi, câu hỏi mở
* **API nội bộ cho bên vận hành** cần cách xác thực và cách dùng (chỉ gọi bằng công cụ dòng lệnh, hay có trang quản trị riêng) `[CẦN DUYỆT]`; ở V1 đề xuất công cụ dòng lệnh đơn giản.
* Google Play Billing để sau (`D15`); khi thêm chỉ thêm kênh ghi `StoreSubscription.source = GOOGLE_PLAY`, nghiệp vụ không đổi. Chính sách của Google `[XÁC MINH]`.
* Bảng giá, số ngày dùng thử, ân hạn, hạn mức: toàn bộ `[NHÁP]`.

---

### 6.13. MODULE M13 — TRỢ LÝ AI

#### 1. Mục tiêu & phạm vi
* **Làm:** hỏi đáp số liệu kinh doanh bằng ngôn ngữ tự nhiên, **chỉ đọc**, chỉ dựa trên dữ liệu thật qua công cụ truy vấn có danh sách cho phép; giới hạn lượt dùng theo gói.
* **Không làm:** tạo/sửa/xóa dữ liệu (`BR-AI-02`); lưu hội thoại phía máy chủ `[HOÃN]` (lịch sử giữ trên máy); trả lời ngoài dữ liệu hệ thống; gửi thông tin cá nhân cho mô hình ngoài (`BR-AI-04`).

#### 2. Phụ thuộc & hiện trạng
Phụ thuộc M11 (số liệu báo cáo phải đúng trước). Chưa có mã; frontend giữ chỗ.

#### 3. Vai trò & cờ quyền
`ai.use` (ADMIN). Công cụ luôn bị giới hạn theo cửa hàng và theo quyền người hỏi.

#### 4. Dữ liệu
Đọc qua các hàm truy vấn của M11, M2, M7. Ghi `UsageCounter` (lượt dùng) và `OperationHistory` (mỗi lần gọi công cụ).

#### 5. Quy tắc nghiệp vụ
`BR-AI-01..05`. Quy tắc riêng:
* **M13-R1 Công cụ truy vấn (danh sách cho phép):** tổng quan hôm nay, doanh thu theo kỳ, sản phẩm bán chạy, hàng sắp hết/cận hạn, nợ nhà cung cấp, số dư các tài khoản, hóa đơn chờ thanh toán, bảo hành sắp hết hạn, bản xem trước thuế kỳ hiện tại. Mỗi công cụ có lược đồ tham số cố định; AI không viết truy vấn tự do.
* **M13-R2 Không có dữ liệu:** trả đúng cụm "Không tìm thấy dữ liệu trong hệ thống" (`BR-AI-01`).
* **M13-R3 Ẩn danh trước khi gửi mô hình** (`BR-AI-04`): ngữ cảnh gửi đi chỉ gồm số liệu tổng hợp (tên sản phẩm, số lượng, doanh số); **cấm** tên, SĐT, địa chỉ, số tài khoản của khách hàng và nhân viên. Việc lọc thực hiện ở máy chủ, có kiểm thử.
* **M13-R4 Hạn mức** theo gói và theo kỳ (`UsageCounter`): trừ một lượt cho mỗi câu hỏi hợp lệ; hết hạn mức → `QUOTA_EXCEEDED`.
* **M13-R5 Lịch sử chat** do ứng dụng giữ; ứng dụng gửi tối đa N lượt gần nhất kèm câu hỏi `[NHÁP]`; máy chủ không lưu nội dung chat.
* **M13-R6 Nhà cung cấp mô hình** và điều khoản xử lý dữ liệu: `[CẦN DUYỆT]` (nguyên tắc ẩn danh đã chốt).

#### 6. API

| Phương thức, đường dẫn | Quyền | Request chính | Response chính |
|---|---|---|---|
| `POST /ai/chat` | `ai.use` | `message`, `history[{role, content}]?` | `answer`, `toolsUsed[]`, `usage` (đã dùng/hạn mức) |
| `GET /ai/usage` | `ai.use` | — | mức dùng kỳ hiện tại và hạn mức |

**Mã lỗi riêng M13:** `AI_QUOTA_EXCEEDED` hoặc `QUOTA_EXCEEDED` (403), `AI_UNAVAILABLE` (503: nhà cung cấp mô hình lỗi, **không trừ lượt**), `AI_MESSAGE_TOO_LONG` (400).

#### 7. Luồng chính & ngoại lệ
1. "Hôm nay bán được bao nhiêu?" → gọi công cụ tổng quan → trả số liệu.
2. "Khách Nguyễn Văn A mua gì nhiều nhất?" → từ chối vì liên quan thông tin cá nhân (không có công cụ), gợi ý hỏi theo sản phẩm.
3. Câu hỏi ngoài dữ liệu ("giá vàng hôm nay?") → từ chối nhẹ nhàng.
4. Mô hình ngoài lỗi → thông báo thử lại, không trừ lượt.

#### 8. Màn hình trên điện thoại
Khung trò chuyện (ADMIN), gợi ý câu hỏi nhanh, hiển thị mức dùng còn lại, nguồn công cụ đã dùng.

#### 9. Gói dịch vụ & hạn mức
Tính năng `AI_ASSISTANT`, hạn mức `aiQuotaPerMonth` `[NHÁP]`. Khi `EXPIRED` không dùng được (chức năng giá trị gia tăng, không phải truy xuất sổ sách).

#### 10. Tiêu chuẩn nghiệm thu
1. Hỏi doanh thu hôm nay: số trả về bằng đúng `GET /reports/overview` cùng thời điểm.
2. Hỏi khi chưa có dữ liệu kỳ đó: nhận đúng cụm "Không tìm thấy dữ liệu trong hệ thống".
3. Kiểm thử ẩn danh: ngữ cảnh gửi mô hình không chứa họ tên, SĐT, địa chỉ, số tài khoản của khách và nhân viên (kiểm bằng dữ liệu thử có đặt tên và số điện thoại giả).
4. Gói có hạn mức 3 lượt: lượt thứ 4 → `QUOTA_EXCEEDED`; lỗi từ nhà cung cấp mô hình không làm tăng bộ đếm.
5. MANAGER/STAFF gọi `/ai/chat` → `PERMISSION_DENIED`; gói không có AI → `ENTITLEMENT_REQUIRED`.
6. Mỗi lần gọi công cụ có một bản ghi `OperationHistory` (tên công cụ, tham số).

#### 11. Rủi ro, chuyển đổi, câu hỏi mở
Nhà cung cấp mô hình và chi phí theo lượt; ảo giác (giảm bằng công cụ có danh sách cho phép và `BR-AI-01`); quyền truy cập dữ liệu AI cần kiểm thử chặt vì cùng một mô hình phục vụ nhiều cửa hàng (không để ngữ cảnh của cửa hàng này lẫn sang cửa hàng khác).


---

## 7. KẾ HOẠCH GIAI ĐOẠN & TIÊU CHÍ CHUYỂN GIAI ĐOẠN

Không đặt ngày. Giai đoạn chỉ được coi là xong khi **toàn bộ tiêu chuẩn nghiệm thu (mục 10 của từng module) thuộc giai đoạn đó đạt** và đã chạy thử trên điện thoại thật.

| GĐ | Module | Kết quả người dùng thấy được | Tiêu chí chuyển giai đoạn |
|:---:|---|---|---|
| 1 | M1 + lõi M12 | Đăng ký cửa hàng → dùng thử 14 ngày `[NHÁP]`; ADMIN tạo nhân viên, nhân viên đăng nhập bằng email và đổi mật khẩu; tạo tài khoản tiền mặt/ngân hàng; hết hạn thì chỉ đọc | Đăng nhập, đổi mật khẩu, đổi `tokenVersion` làm token cũ bị từ chối; lọc theo `storeId` được kiểm thử chéo hai cửa hàng; middleware gói chặn ghi khi `EXPIRED`; số dư tài khoản bằng tổng sổ cái |
| 2 | M2, M3, M7, M4 | Quản lý sản phẩm, combo, lô; nhập kho có công nợ; trả nợ nhà cung cấp; khách hàng và voucher | Tồn kho bằng tổng `StockMovement`; giá vốn bình quân đúng với bộ số liệu mẫu; phiếu nhập sinh đúng dòng sổ kho, sổ quỹ và nợ; gửi lại cùng `id` không tạo bản ghi thứ hai |
| 3 | M5, M6 | Bán hàng trên điện thoại, thanh toán tiền mặt/chuyển khoản/chia nhỏ, xác nhận thủ công, in/gửi hóa đơn, tra bảo hành | `COMPLETED` bất biến; thanh toán đủ 100%; hai nhân viên bán cùng sản phẩm cuối kho: một người thành công, một nhận `INSUFFICIENT_STOCK`; mất mạng thì không cho bán (`BR-POS-10`) |
| 4 | M8, M9, M10 | Đổi trả hàng, kiểm kê, thu chi, chuyển quỹ, hủy phiếu thu chi; **nhập sao kê Excel/CSV và đối soát** | Trả hàng hoàn đúng tiền, đúng kho (combo trả nguyên bộ); kiểm kê duyệt xong sinh đúng dòng sổ kho; hủy phiếu có dòng đối ứng, số dư không lệch; nhập sao kê khớp đúng theo `transferCode`, nhập lại không trùng, `MANUAL_CONFIRMED` không sinh thêm dòng sổ cái, nhập sao kê không đổi số dư sổ sách |
| 5 | M11 | Báo cáo doanh thu, dòng tiền, dữ liệu thuế theo kỳ, xuất tệp | Doanh thu thuế khớp tổng hóa đơn `COMPLETED` trừ trả hàng trong kỳ; bản dữ liệu thuế lưu `ruleSnapshot` và tái hiện được; **kế toán xác nhận các mục `[XÁC MINH]` trước khi mở cho người dùng thật** |
| 6 | M13 | Trợ lý AI hỏi đáp số liệu | Kiểm thử ẩn danh đạt; số trả lời khớp báo cáo; hạn mức hoạt động |

**Việc xuyên suốt, làm trước giai đoạn 1:** migration cơ sở dữ liệu từ lược đồ cũ sang 36 bảng (kế hoạch chi tiết lập sau khi duyệt tài liệu); dọn mã M1 hiện có cho khớp đặc tả (email duy nhất toàn hệ thống, `username` duy nhất theo cửa hàng, thêm `tokenVersion`, `mustChangePassword`, xóa endpoint đăng ký nhân viên cũ không còn dùng).

---

## 8. MA TRẬN TRUY VẾT QUY TẮC NGHIỆP VỤ → MODULE

Mỗi quy tắc `BR-*` có module chịu trách nhiệm cài đặt (**chính**) và module chỉ tuân theo (**phụ**). Các mã dưới đây là những mã đã được trích dẫn trong mục 6; khi rà soát lần cuối cần đối chiếu với danh sách `BR-*` đầy đủ ở SYSTEM_SPECIFICATION và bổ sung dòng còn thiếu `[CẦN DUYỆT]`.

| Nhóm | Mã quy tắc | Module chính | Module phụ |
|---|---|---|---|
| Bảo mật | BR-SEC-01, 03, 04, 05 | M1 | tất cả (lọc `storeId`, kiểm quyền) |
| Bảo mật | BR-SEC-07 (khóa cục bộ PIN/sinh trắc) | Ứng dụng điện thoại (M1 màn hình) | — |
| Sản phẩm | BR-PRD-01, 02, 03, 05, 06, 07, 09 | M2 | M3, M5, M8 |
| Kho | BR-STK-01, 03 | M2 | M3, M5, M8 |
| Nhập hàng | BR-PUR-01, 02, 03, 04 | M3 | M7 |
| Bán hàng | BR-POS-01, 03, 04, 05, 07, 08 | M5 | M2, M4 |
| Bán hàng | BR-POS-10 (chỉ bán khi trực tuyến) | M5 | ứng dụng điện thoại |
| Thanh toán | BR-PAY-01, 02, 03 | M5 | M1 (tài khoản), M9 |
| Đổi trả | BR-RET-01, 02, 03, 06 | M8 | M5, M2 |
| Sổ quỹ | BR-CASH-01, 07 | M1, M9 | M3, M5, M7, M8 |
| Đối soát | BR-REC-01, 02, 03, 04, 05, 06, 08, 09 | M10 | M5, M11 |
| Đối soát | BR-REC-07 (bảo mật webhook) | Webhook SePay: khóa riêng mỗi cửa hàng, chỉ lưu băm SHA-256, so sánh thời gian cố định | — |
| Thuế | BR-TAX-01, 04, 06, 07 | M11 | M5, M8, M9 |
| Thuế | BR-TAX-08 (ngưỡng là cấu hình) | M11 | M12 (cấu hình hệ thống) |
| Gói dịch vụ | BR-SUB-01, 02, 03, 04 | M12 | tất cả (middleware) |
| AI | BR-AI-01, 02, 04 | M13 | M11 |

---

## 9. CÂU HỎI CÒN MỞ THEO MODULE

Chỉ liệt kê những gì chưa chốt; các mục đã chốt (D1–D16, Q1–Q10) nằm ở SYSTEM_SPECIFICATION.

| Module | Câu hỏi | Loại | Ảnh hưởng nếu chưa chốt |
|---|---|---|---|
| M1 | Thời gian dùng thử và số nhân viên tối đa của gói `TRIAL` | `[NHÁP]` | Không chặn thiết kế; chỉnh bằng dữ liệu gói |
| M1 | Có cần khóa tài khoản sau N lần đăng nhập sai không (chỉ giới hạn tần suất hiện tại) | `[CẦN DUYỆT]` | Mức bảo mật; nên chốt trước khi phát hành |
| M2 | Giá vốn bình quân khi bán âm kho (nếu cho phép) | `[CẦN DUYỆT]` | V1 đang chặn bán âm kho nên chưa phát sinh |
| M4 | Điểm tích lũy: tỷ lệ quy đổi và hạn dùng | `[NHÁP]` | Chỉ ảnh hưởng cấu hình, không có bảng giao dịch điểm (đã bỏ `LoyaltyTransaction`) |
| M5 | Đóng/mở ca và đối chiếu tiền mặt cuối ca có cần trong V1 không | `[CẦN DUYỆT]` | Hiện chưa có bảng ca; nếu cần phải bổ sung |
| M8 | Ngưỡng `refundApprovalThreshold` mặc định 0 (không cần duyệt) có phù hợp khi có nhân viên | `[CẦN DUYỆT]` | Rủi ro hoàn tiền sai |
| M10 | Ngân hàng nào có mẫu cột dựng sẵn trước; sao kê không có mã giao dịch và không có số dư thì có chấp nhận rủi ro coi trùng không | `[CẦN DUYỆT]` | Chỉ ảnh hưởng độ tiện; không chặn thiết kế |
| M10 | `COLLECT_REMAINDER` cho khoản thiếu tiền; tệp có dòng lỗi thì ghi các dòng hợp lệ hay từ chối cả tệp | `[CẦN DUYỆT]` | Cách xử lý lệch tiền |
| M10 | Đồng bộ số dư qua API ngân hàng | `[HOÃN]` | Webhook SePay đã làm; số dư chờ có API, dùng lại bảng của M10 |
| M11 | Toàn bộ biểu mẫu, ngưỡng, thời điểm ghi nhận doanh thu, trừ trả hàng, thu khác | `[XÁC MINH]` | **Chặn phát hành M11 cho người dùng thật** |
| M12 | Thu phí gói: ngoài ứng dụng ở V1; sau này dùng Google Play Billing hay cổng khác (Q1) | `[HOÃN]` | Chỉ ảnh hưởng `StoreSubscription.source`, không đổi thiết kế |
| M12 | Bảng giá và hạn mức từng gói | `[NHÁP]` | Chỉnh bằng dữ liệu |
| M13 | Nhà cung cấp mô hình, chi phí mỗi lượt, hạn mức | `[CẦN DUYỆT]` | Giá gói AI |

---

## 10. NHẬT KÝ THAY ĐỔI

| Phiên bản | Ngày | Thay đổi |
|---|---|---|
| 1.x | trước 2026-10 | Bản đầu: danh sách module mức khái quát, theo hướng POS máy bán hàng |
| 2.6 | 2026-10-30 | Áp dụng đề xuất sửa M6 (m6-spec mục 14, 15; DC-M6-1..8 chủ dự án chốt 2026-10-30): STAFF (mọi người có `sale.create`) tra cứu toàn bộ máy đã bán của cửa hàng, ghi ngoại lệ ở M5 (mục 6.5) và M6; ngưỡng `EXPIRING` 30 ngày (bỏ `[NHÁP]`); thêm `NO_WARRANTY`; tìm serial không phân biệt hoa thường; đường vào qua menu Thêm, bỏ tab Bảo hành của STAFF (mục 4.6); viết đầy đủ mục 6.6 (M6-R1..R7, bảng API `snake_case` có `limit`, `cursor`, `match_type`, mã lỗi, màn hình, nghiệm thu, rủi ro); mục 3 (hiện trạng M6); mục 4.4 (`limit` mặc định) |
| 2.6 | 2026-10-29 | Vòng 2 đề xuất sửa M9 (m9-spec 12.2, bản 1.3): chuyển quỹ chỉ `cashbook.write` và `can_view_balances` (đảo lại vòng 1: bỏ `balance_after = null` cho STAFF), chống ghi lặp theo `id`, cận `MAX_MONEY_VND`; quản lý danh mục thu chi chỉ ADMIN/MANAGER (`can_manage_expense_categories`); M1: kiểm kiểu và ký tự, `SUBSCRIPTION_READ_ONLY` cho endpoint ghi; thêm `GET /import-receipts/payment-accounts` (M3), `GET /returns/refund-accounts` (M8) |
| 2.6 | 2026-10-28 | Áp dụng đề xuất sửa M9 (m9-spec 12.2): chốt hủy phiếu, thời điểm phiếu, quyền STAFF/MANAGER; sửa M9-R1, R3, R4, R5, bảng API (thêm `GET /cashbook/account-options`), mã lỗi, nghiệm thu, mã `PC`/`PT`; xóa câu hỏi mở M9; sửa kèm M1 (`can_view_balances`, chuyển quỹ `balance_after = null`) và mục 4.6 |
| **2.0** | 2026-10-02 | Viết lại hoàn toàn: khung 11 mục cho từng module M1–M13; thêm M12 (gói dịch vụ) làm sớm; thêm M13 (AI); M10 đối soát (V1 bằng nhập sao kê, phần API ngân hàng `[HOÃN]`); theo hướng chỉ điện thoại, chỉ bán khi trực tuyến, đăng nhập bằng email, ngưỡng thuế là cấu hình; đồng bộ với SYSTEM_SPECIFICATION 2.4 và DATABASE_SPECIFICATION 2.4 (37 bảng) |
| 2.0 (bổ sung) | 2026-10-02 | Thêm cờ `customer.manage` (SYSTEM 3.1) cho việc xóa khách hàng; thêm cột hủy phiếu `status`, `voidedAt`, `voidedBy`, `voidReason` cho `Expense` (DATABASE); sửa BR-TAX-03 cho khớp quyết định không có bảng quy tắc thuế |
| 2.1 | 2026-10-02 | **Sửa M10 theo chỉ đạo:** đối soát làm được ở V1 bằng nhập sao kê Excel/CSV thủ công; chỉ hoãn phần cần API ngân hàng (webhook, đồng bộ số dư). Viết đầy đủ mục 6.10 (nhập hai bước, ánh xạ cột, chống trùng, khớp theo `transferCode`, xử lý lệch, rà soát xác nhận thủ công, API, nghiệm thu); đưa M10 vào giai đoạn 4; cập nhật các mục liên quan |
| 2.5 | 2026-10-07 | **Frontend M2 viết xong (chưa biên dịch trên máy):** tầng dữ liệu (API, DTO, repository, use case, PATCH gửi `null` tường minh, đường dẫn ảnh ghép từ `BASE_URL`); màn danh mục, danh sách sản phẩm (tìm, lọc, cuộn theo `next_cursor`), form thêm/sửa (tồn khóa 0, ảnh chụp hoặc chọn thư viện), chọn thành phần combo, quét mã vạch ML Kit (mã có sẵn mở sản phẩm, mã lạ mở form thêm điền sẵn), chi tiết kèm lô và sổ kho; đã xóa mã Room, máy in, máy quét cũ (F3). M12 hoãn đến cuối theo chỉ đạo. Test thủ công: `M2_MANUAL_TEST.md` |
| 2.4 | 2026-10-05 | Hoàn thành B5 (M2 hoàn thiện): loại sản phẩm, combo, đổi tên trường, nhật ký đổi giá, ảnh, hạn mức, mã lỗi riêng M2; thêm mã lỗi `CATEGORY_NAME_ALREADY_USED`, `IMAGE_*` |
| 2.3 | 2026-10-05 | Hoàn thành B0–B4 trong mã backend; sửa I-05 (sổ cái đã gồm dòng `OPENING`); thêm mã lỗi `AUTH_TOKEN_INVALID`, `INTERNAL_ERROR` |
| 2.2 | 2026-10-05 | Đối chiếu M1, M2 với mã nguồn mới: viết lại mục 3 (hiện trạng) và thêm 3.1, 3.2 (bảng lệch tài liệu – backend – frontend), 3.3 (kế hoạch sửa B0–B5, F0–F4); chốt `D17` danh mục một cấp, `D18` tên trường `snake_case` (mục 4.7); sửa M2 theo đó; bảng 36 |

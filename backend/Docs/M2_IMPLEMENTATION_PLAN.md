# KẾ HOẠCH TRIỂN KHAI MODULE M2 — DANH MỤC, SẢN PHẨM, LÔ & SỔ KHO
## Hệ Thống PosTax (POS Bán Hàng, Đối Soát & Thuế Hộ Kinh Doanh)

> **Căn cứ tài liệu kỹ thuật & nghiệp vụ:**
> - [SYSTEM_SPECIFICATION.md](../../frontend/doc/agent/SYSTEM_SPECIFICATION.md) (v2.4 — Quy tắc cốt lõi, quy ước kỹ thuật D1–D16, phân quyền RBAC)
> - [PROJECT_MODULES_ROADMAP.md](../../frontend/doc/agent/PROJECT_MODULES_ROADMAP.md) (v2.1 — Hợp đồng chi tiết Module M2, quy tắc M2-R1..R10, danh mục API)
> - [DATABASE_SPECIFICATION.md](../../frontend/doc/agent/DATABASE_SPECIFICATION.md) (Lược đồ DBML chuẩn & Bất biến I-01, I-02)
>
> **Tinh chỉnh thiết kế theo Feedback (Tối giản & Thực dụng):**
> 1. **BỎ hoàn toàn Sản phẩm Combo (`COMBO`) & Dịch vụ (`SERVICE`):** Toàn bộ sản phẩm trong hệ thống chuẩn hóa 100% là **Hàng hóa vật lý bán lẻ** có quản lý tồn kho, giá vốn và hạn sử dụng.
> 2. **BỎ `parent_category` (Cây danh mục cha-con):** Sử dụng **Danh mục phẳng 1 cấp (Flat Category)** trực quan, phù hợp với nghiệp vụ bán lẻ thực tế của hộ kinh doanh, loại bỏ hoàn toàn các truy vấn đệ quy phức tạp.

---

## 1. Mục Tiêu & Phạm Vi Triển Khai (Scope of Work)

```mermaid
flowchart TD
    subgraph M2["MODULE M2 — DANH MỤC, SẢN PHẨM, LÔ & SỔ KHO (ĐÃ TINH GỌN)"]
        CAT["1. Danh mục phẳng 1 cấp (Categories)<br/>(Bánh kẹo, Nước giải khát, Gia vị...)"]
        PRD["2. Hàng hóa vật lý (Products)<br/>(100% Quản lý tồn kho - Tồn ban đầu = 0)"]
        BATCH["3. Lô & Hạn sử dụng (InventoryBatch)<br/>(Truy vết FEFO, cảnh báo cận hạn)"]
        LEDGER["4. Sổ kho trung tâm (StockMovement)<br/>(Nguồn gốc số tồn, bất biến I-01)"]
        SYNC["5. Đồng bộ danh mục (Sync Catalog)<br/>(Cache mở nhanh trên Mobile)"]
        IMG["6. Hình ảnh hàng hóa (ProductImages)<br/>(Tối đa 5 ảnh, <= 2MB)"]
    end

    M1["Module M1: Store, Auth & Sub"] --> M2
    M2 --> M3["Module M3: Nhập kho & Giá vốn"]
    M2 --> M5["Module M5: POS & Trừ kho FEFO"]
    M2 --> M8["Module M8: Đổi trả & Kiểm kê"]
```

### 1.1. Những việc PHẢI LÀM (In-Scope):
1. **Quản lý danh mục phẳng (`Category` - 1 cấp):**
   - Tạo, sửa, xóa danh mục sản phẩm đơn cấp (`name`, `description`, `status`).
   - Chặn xóa danh mục nếu đang có sản phẩm thuộc danh mục đó (`CATEGORY_NOT_EMPTY`).
2. **Quản lý hàng hóa (`Product`):**
   - Chuẩn hóa 100% là hàng hóa vật lý: Mọi sản phẩm đều theo dõi tồn kho qua sổ cái.
   - Tồn kho khởi tạo **bắt buộc = 0** (`M2-R1`, `BR-PRD-02`). Tuyệt đối không cho phép nhập tồn tay khi tạo hàng. Tồn kho chỉ biến động qua chứng từ (M3, M5, M8).
   - Mã SKU: Tự động sinh nếu để trống; duy nhất theo cửa hàng (`store_id`) cho các sản phẩm chưa xóa.
   - Barcode: Hỗ trợ mã vạch phục vụ quét nhanh bằng camera điện thoại; duy nhất theo cửa hàng nếu có.
   - Quản lý giá & tiền tệ: Giá bán (`sellingPrice`), giá nhập gần nhất (`purchasePrice`), giá vốn bình quân di động (`averageCost`) lưu số nguyên VNĐ (`bigint`).
   - Bảo mật thông tin: **Ẩn hoàn toàn `purchasePrice` và `averageCost` đối với nhân viên thu ngân (`STAFF`)** (trả về 0), ở mọi response sản phẩm kể cả `GET /sync/catalog` và response tạo/sửa/khôi phục. Che theo vai trò, kể cả khi STAFF được ủy quyền `product.write`.
   - Thuế: Không lưu thuế suất cứng trên sản phẩm, chỉ lưu mã nhóm ngành thuế `taxCategoryCode` (`BR-PRD-05`, TT40/2021). Mặc định lấy từ `Store.defaultTaxCategoryCode`.
   - Trạng thái kinh doanh: `ON_SALE` (đang bán) và `STOP_SELLING` (ngừng kinh doanh — ẩn khỏi POS nhưng giữ trong lịch sử).
   - Xóa mềm (`is_deleted` / `deleted_at`): Chỉ cho phép xóa khi tồn kho bằng 0 (`PRODUCT_HAS_STOCK`).
3. **Quản lý Lô hàng & Hạn sử dụng (`InventoryBatch`):**
   - Khi sản phẩm có `trackExpiry = true`, các giao dịch nhập kho bắt buộc ghi nhận số lô và ngày hết hạn.
   - Cung cấp API tra cứu lô hàng còn tồn sắp xếp theo nguyên tắc **FEFO (Hết hạn trước - Xuất trước)**.
4. **Sổ kho trung tâm (`StockMovement` — Quyết định D4, Invariant I-01):**
   - Thiết lập bảng sổ cái kho append-only (chỉ ghi thêm, không sửa, không xóa).
   - Cung cấp API tra cứu lịch sử biến động kho cho `ADMIN` và `MANAGER`.
5. **Đồng bộ hóa danh mục (`GET /sync/catalog`):**
   - Hỗ trợ Mobile app tải về danh mục và sản phẩm thay đổi sau mốc `updatedSince` để cache mở nhanh offline.

### 1.2. Những việc TUYỆT ĐỐI KHÔNG LÀM (Out-of-Scope):
- **KHÔNG làm sản phẩm Combo:** Không tạo bảng `combo_components`, không có loại `COMBO`, không có API `/products/{id}/combo`.
- **KHÔNG làm dịch vụ (`SERVICE`):** Không phát sinh logic rẽ nhánh `is_inventory_tracked`. Tất cả sản phẩm đều là hàng hóa vật lý.
- **KHÔNG làm cây danh mục đa cấp:** Loại bỏ trường `parent_category_id`, không hỗ trợ phân cấp đệ quy.
- **KHÔNG cho phép nhập tồn trực tiếp:** Tuyệt đối không có trường `stock_quantity` trong Request tạo mới sản phẩm.
- **KHÔNG bán âm đối với hàng hóa:** Kiểm tra tồn nguyên tử ở tầng database (`BR-POS-02`).

---

## 2. Thiết Kế Cơ Sở Dữ Liệu & Ràng Buộc Bất Biến (Database Design & Invariants)

### 2.1. Lược đồ Thực Thể Tinh Gọn (Database Schema Models)

#### A. Bảng `categories` (Danh mục phẳng 1 cấp)
- `id`: `UUID` (Primary Key).
- `store_id`: `UUID` (Foreign Key -> `stores.id`, Indexed).
- `name`: `varchar(255)` (Not Null).
- `description`: `text` (Nullable).
- `status`: `varchar(20)` (Default: `'ACTIVE'`).
- `created_at`, `updated_at`: `timestamptz`.

#### B. Bảng `products` (Hàng hóa vật lý)
- `id`: `UUID` (Primary Key).
- `store_id`: `UUID` (Foreign Key -> `stores.id`, Indexed).
- `category_id`: `UUID` (Foreign Key -> `categories.id`, Nullable, Indexed).
- `sku`: `varchar(100)` (Not Null).
- `barcode`: `varchar(100)` (Nullable, Indexed).
- `name`: `varchar(255)` (Not Null).
- `unit`: `varchar(50)` (Default: `'cái'`).
- `purchase_price`: `bigint` (Default: 0, VNĐ).
- `average_cost`: `bigint` (Default: 0, VNĐ — Giá vốn bình quân gia quyền di động).
- `selling_price`: `bigint` (Default: 0, VNĐ — Giá bán niêm yết).
- `stock_quantity`: `numeric(18, 3)` (Default: `0.000` — Cache = $\sum$ `StockMovement`).
- `min_stock_alert`: `numeric(18, 3)` (Default: `0.000` — Ngưỡng cảnh báo hết hàng).
- `tax_category_code`: `varchar(50)` (Foreign Key -> `tax_categories.id`, Default: `'DISTRIBUTION_GOODS'`).
- `track_warranty`: `boolean` (Default: `false`).
- `warranty_days`: `int` (Default: 0).
- `track_expiry`: `boolean` (Default: `false`).
- `business_status`: `varchar(30)` (`ON_SALE` hoặc `STOP_SELLING`, Default: `'ON_SALE'`).
- `created_at`, `updated_at`: `timestamptz`.
- `deleted_at`: `timestamptz` (Soft-delete).

#### C. Bảng `product_images`
- `id`: `UUID` (Primary Key).
- `product_id`: `UUID` (Foreign Key -> `products.id`, On Delete CASCADE).
- `image_url`: `varchar(1000)` (Not Null).
- `is_primary`: `boolean` (Default: `false`).
- `created_at`: `timestamptz`.

#### D. Bảng `inventory_batches` (Lô hàng & Hạn sử dụng)
- `id`: `UUID` (Primary Key).
- `store_id`: `UUID` (Foreign Key -> `stores.id`, Indexed).
- `product_id`: `UUID` (Foreign Key -> `products.id`, On Delete CASCADE, Indexed).
- `batch_code`: `varchar(100)` (Not Null).
- `manufacturing_date`: `date` (Nullable).
- `expiry_date`: `date` (Not Null, Indexed phục vụ FEFO).
- `quantity`: `numeric(18, 3)` (Default: `0.000` — Tồn còn lại của lô).
- `created_at`: `timestamptz`.

#### E. Bảng `stock_movements` (Sổ cái kho trung tâm — Append-only Ledger)
- `id`: `UUID` (Primary Key).
- `store_id`: `UUID` (Foreign Key -> `stores.id`, Indexed).
- `product_id`: `UUID` (Foreign Key -> `products.id`, Indexed).
- `batch_id`: `UUID` (Foreign Key -> `inventory_batches.id`, Nullable).
- `movement_type`: `varchar(30)` (`IMPORT_IN`, `SALE_OUT`, `RETURN_IN`, `ADJUST_IN`, `ADJUST_OUT`, `WRITE_OFF`, `IMPORT_CANCEL_OUT`).
- `quantity`: `numeric(18, 3)` (Có dấu: dương = nhập, âm = xuất).
- `balance_after`: `numeric(18, 3)` (Tồn kho sản phẩm ngay sau biến động này).
- `unit_cost`: `bigint` (Giá vốn đơn vị tại thời điểm phát sinh).
- `ref_type`: `varchar(50)` (`INVOICE`, `IMPORT_RECEIPT`, `RETURN_ORDER`, `STOCK_ADJUSTMENT`, `MANUAL`).
- `ref_id`: `UUID` (ID chứng từ gốc).
- `created_by`: `UUID` (Foreign Key -> `users.id`).
- `occurred_at`: `timestamptz` (Not Null).
- `created_at`: `timestamptz` (Not Null).

### 2.2. Các Ràng Buộc Bất Biến Cốt Lõi (Invariants)
1. **Invariant I-01:** `Product.stock_quantity = Σ StockMovement.quantity`. Số tồn trên bảng Product là giá trị cache được cập nhật đồng thời trong cùng một Transaction khi ghi dòng `StockMovement`.
2. **Invariant I-02:** Đối với sản phẩm có `track_expiry = true`, tổng tồn kho `Σ InventoryBatch.quantity` của tất cả các lô chưa hết hạn phải bằng đúng `Product.stock_quantity`.
3. **Ràng buộc duy nhất:**
   - `UNIQUE (store_id, sku)` với điều kiện `deleted_at IS NULL`.
   - `UNIQUE (store_id, barcode)` với điều kiện `barcode IS NOT NULL AND deleted_at IS NULL`.
   - `UNIQUE (store_id, product_id, batch_code)` cho bảng `inventory_batches`.

---

## 3. Đặc Tả Chi Tiết API Endpoints (API Specification)

### 3.1. Nhóm API Quản Lý Danh Mục (`/categories`)

| Method | Endpoint | Quyền hạn (Guard) | Request Body / Query | Phản hồi chính (Data) |
| :--- | :--- | :--- | :--- | :--- |
| `GET` | `/categories` | Đăng nhập (`CurrentUser`) | Không | Danh sách danh mục phẳng (`items[]` gồm `id`, `name`, `description`, `status`). |
| `POST` | `/categories` | `require_permission("product.write")` | `name`, `description?` | Thông tin danh mục mới tạo. |
| `PATCH` | `/categories/{id}` | `require_permission("product.write")` | `name?`, `description?`, `status?` | Danh mục đã cập nhật. |
| `DELETE` | `/categories/{id}` | `require_permission("product.write")` | Không | Thông báo xóa thành công. Bị từ chối `CATEGORY_NOT_EMPTY` nếu còn sản phẩm gắn với danh mục. |

### 3.2. Nhóm API Quản Lý Hàng Hóa (`/products`)

| Method | Endpoint | Quyền hạn (Guard) | Request Body / Query | Phản hồi chính (Data) |
| :--- | :--- | :--- | :--- | :--- |
| `GET` | `/products` | Đăng nhập (`CurrentUser`) | `q`, `categoryId`, `businessStatus`, `lowStock`, `nearExpiry`, `cursor`, `limit` | Danh sách hàng hóa. **STAFF không nhìn thấy `purchasePrice` và `averageCost`**. |
| `GET` | `/products/{id}` | Đăng nhập (`CurrentUser`) | Không | Chi tiết hàng hóa. Tự động che giấu giá vốn nếu người gọi là `STAFF`. |
| `GET` | `/products/by-barcode/{barcode}` | Đăng nhập (`CurrentUser`) | Không | Tra cứu nhanh 1 sản phẩm phục vụ quét camera tại quầy POS. |
| `POST` | `/products` | `require_permission("product.write")` | `name`, `sku?`, `barcode?`, `unit?`, `sellingPrice`, `purchasePrice?`, `minStockAlert?`, `taxCategoryCode?`, `trackWarranty?`, `warrantyDays?`, `trackExpiry?`, `categoryId?` | Hàng hóa mới được tạo (**tồn kho `stockQuantity = 0`**). Tự sinh SKU nếu trống. |
| `PATCH` | `/products/{id}` | `require_permission("product.write")` | Các trường như trên + `businessStatus?` | Hàng hóa sau khi cập nhật. Tự động ghi nhật ký `OperationHistory` nếu có thay đổi `sellingPrice`. Khóa dòng sản phẩm (`FOR UPDATE`) trước khi kiểm tra tồn và sổ kho. Bật **hoặc tắt** `trackExpiry` khi tồn > 0: `STATE_CONFLICT` (409). `PUT /products/{id}` và `POST /products/{id}/restore` dùng cùng guard `product.write`. |
| `DELETE` | `/products/{id}` | `require_permission("product.write")` | Không | Xóa mềm hàng hóa. Chặn nếu tồn kho `stockQuantity > 0` (`PRODUCT_HAS_STOCK`). |

### 3.3. Nhóm API Hình Ảnh, Lô Hàng & Sổ Kho

| Method | Endpoint | Quyền hạn (Guard) | Request Body / Query | Phản hồi chính (Data) |
| :--- | :--- | :--- | :--- | :--- |
| `POST` | `/products/{id}/images` | `require_permission("product.write")` | Multipart file (`image`) | `imageId`, `imageUrl`, `isPrimary`. Tối đa 5 ảnh, dung lượng <= 2MB. |
| `DELETE` | `/products/{id}/images/{imageId}` | `require_permission("product.write")` | Không | Thông báo xóa ảnh thành công. |
| `GET` | `/products/{id}/batches` | `CurrentManagerOrAdmin` (STAFF được ủy quyền `product.write` vẫn không xem được) | `onlyAvailable?` (boolean, default: true) | Danh sách các lô hàng còn tồn, sắp xếp theo hạn sử dụng `expiryDate ASC` (FEFO). |
| `GET` | `/products/{id}/stock-movements` | `CurrentManagerOrAdmin` | `from?`, `to?`, `movementType?`, `cursor?`, `limit?` | Lịch sử sổ cái kho gồm `movementType`, `quantity`, `balanceAfter`, `unitCost`, `refType`, `occurredAt`. |
| `GET` | `/sync/catalog` | Đăng nhập (`CurrentUser`) | `updatedSince` (ISO-8601 Timestamptz) | Danh mục & hàng hóa thay đổi kể từ `updatedSince` kèm danh sách ID đã xóa/ngừng bán. STAFF bị che `purchasePrice`, `averageCost` (về 0) như `GET /products`. |

---

## 5. Danh Mục Mã Lỗi Chuẩn Hóa Module M2 (Error Codes)

| Error Code | HTTP Status | Message Hiển Thị Người Dùng | Tình huống kích hoạt |
| :--- | :---: | :--- | :--- |
| `SKU_ALREADY_USED` | `409` | "Mã SKU này đã được sử dụng trong cửa hàng." | Trùng SKU chưa xóa trong cùng `store_id`. |
| `BARCODE_ALREADY_USED` | `409` | "Mã vạch này đã được sử dụng cho sản phẩm khác." | Trùng Barcode chưa xóa trong cùng `store_id`. |
| `CATEGORY_NOT_EMPTY` | `422` | "Không thể xóa danh mục đang có sản phẩm trực thuộc." | Xóa danh mục khi còn sản phẩm liên kết. |
| `PRODUCT_HAS_STOCK` | `422` | "Không thể xóa sản phẩm khi vẫn còn tồn kho. Hãy chuyển sang Ngừng kinh doanh." | Xóa mềm khi `stock_quantity > 0`. |
| `TAX_CATEGORY_UNKNOWN` | `422` | "Mã nhóm ngành thuế không tồn tại hoặc đã hết hiệu lực." | `tax_category_code` không có trong CSDL thuế. |
| `PERMISSION_DENIED` | `403` | "Bạn không có quyền thực hiện thao tác này." | User không có quyền `product.write` (`error.details.required = ["product.write"]`). |
| `STATE_CONFLICT` | `409` | "Chỉ bật theo dõi hạn sử dụng khi tồn kho bằng 0." / "Chỉ tắt theo dõi hạn sử dụng khi tồn kho bằng 0." | Đổi `trackExpiry` khi `stock_quantity > 0`. |
| `IMAGE_LIMIT_EXCEEDED` | `422` | "Mỗi sản phẩm chỉ được tải lên tối đa 5 hình ảnh." | Đã đủ 5 ảnh vẫn tải thêm. |
| `IMAGE_SIZE_TOO_LARGE` | `422` | "Dung lượng ảnh vượt quá giới hạn tối đa cho phép (2 MB)." | Kích thước file ảnh tải lên > 2MB. |

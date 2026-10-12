# KẾ HOẠCH TRIỂN KHAI MODULE M3 — NHÀ CUNG CẤP & NHẬP KHO
## Hệ Thống PosTax (POS Bán Hàng, Đối Soát & Thuế Hộ Kinh Doanh)

> **Căn cứ tài liệu kỹ thuật & nghiệp vụ:**
> - [PROJECT_MODULES_ROADMAP.md](PROJECT_MODULES_ROADMAP.md) (Mục 6.3 — Đặc tả Module M3, quy tắc M3-R1..M3-R7, danh mục API)
> - [SYSTEM_SPECIFICATION.md](SYSTEM_SPECIFICATION.md) (v2.4 — Quy tắc mua hàng `BR-PUR-01..04`, giá vốn `BR-PRD-06`, lô hạn dùng `BR-PRD-07`, sổ quỹ `BR-CASH-01`)
> - [DATABASE_SPECIFICATION.md](DATABASE_SPECIFICATION.md) (Lược đồ bảng `Supplier`, `ImportReceipt`, `ImportReceiptDetail`, `SupplierDebt`, `StockMovement`, `AccountTransaction` & Bất biến I-01, I-02, I-05, I-07)
> - [M2_IMPLEMENTATION_PLAN.md](M2_IMPLEMENTATION_PLAN.md) (Hạ tầng sản phẩm vật lý, lô hạn dùng FEFO & sổ cái kho `StockMovement`)

---

## 1. Mục Tiêu & Phạm Vi Triển Khai (Scope of Work)

Module M3 đóng vai trò là **"Công tắc nguồn nhập hàng" (Inbound Transaction Engine)** duy nhất của hệ thống PosTax. Vì ở Module M2 mọi sản phẩm khi khai báo đều có tồn kho bằng 0 (`stock_quantity = 0`), Module M3 chịu trách nhiệm tiếp nhận hàng hóa từ Nhà cung cấp, kích hoạt dòng tiền thanh toán/ghi nhận công nợ, tính toán giá vốn bình quân gia quyền di động và cập nhật sổ kho trung tâm.

```mermaid
flowchart TD
    subgraph M3["MODULE M3: NHÀ CUNG CẤP & NHẬP KHO"]
        SUP["1. Quản lý Nhà cung cấp (Suppliers)<br/>(Hồ sơ NCC, theo dõi current_debt)"]
        REC["2. Lập phiếu nhập kho (ImportReceipt)<br/>(Mã tự sinh PNxxxxx, Idempotency UUID)"]
        VAL["3. Kiểm tra hợp lệ dòng hàng<br/>(Chỉ GOODS, check bắt buộc lô/hạn nếu track_expiry)"]
        CALC["4. Tính giá vốn bình quân di động<br/>(Moving Weighted Average - BR-PRD-06)"]
        PAY["5. Thanh toán & Công nợ<br/>(0 <= paid <= total, ghi nợ SupplierDebt)"]
        CANCEL["6. Hủy phiếu nhập (Cancel Receipt)<br/>(Hoàn tồn, hoàn tiền, hủy nợ khi chưa tiêu thụ)"]
    end

    M1["Module M1: Sổ quỹ (Account & AccountTransaction)"] <--> M3
    M2["Module M2: Sản phẩm, Lô & Sổ kho (StockMovement)"] <--> M3
    M3 --> M7["Module M7: Quản lý Công nợ NCC"]
```

### 1.1. Những việc PHẢI LÀM (In-Scope):
1. **Quản lý Nhà cung cấp (`Supplier`):**
   - Danh sách nhà cung cấp (kèm `current_debt` - tổng tiền nợ hiện tại, tìm kiếm theo tên, SĐT, lọc theo trạng thái `status`, cờ `hasDebt`).
   - Tạo, cập nhật thông tin nhà cung cấp (`name`, `phone`, `email`, `address`, `note`, `status`).
   - Xem chi tiết nhà cung cấp: Thông tin cơ bản + các phiếu nhập gần nhất + công nợ hiện tại.
   - Quản lý vòng đời trạng thái (`ACTIVE` $\leftrightarrow$ `INACTIVE`): **Không có API xóa (cả vật lý lẫn xóa mềm)** nhằm bảo toàn 100% tính toàn vẹn kiểm toán thuế và sổ cái kế toán (Audit Trail theo [SYSTEM_SPECIFICATION.md](SYSTEM_SPECIFICATION.md) mục 4.9). Cho phép ngừng hợp tác bằng cách chuyển sang `INACTIVE` qua `PATCH /suppliers/{id}`; chặn chuyển `INACTIVE` nếu nhà cung cấp còn nợ (`SUPPLIER_HAS_DEBT`). Nhà cung cấp `INACTIVE` sẽ bị ẩn khỏi dropdown chọn khi nhập hàng mới.
2. **Lập Phiếu Nhập Kho (`ImportReceipt` & `ImportReceiptDetail`):**
   - Hỗ trợ tính lũy thừa (Idempotency Key qua `id` UUIDv7): Tránh nhập 2 lần khi mạng lag.
   - Mã phiếu nhập hiển thị (`receiptCode`) do máy chủ sinh tự động, tăng dần theo cửa hàng (`PN000001`, `PN000002`...).
   - Kiểm tra ràng buộc từng dòng nhập:
     - Chỉ chấp nhận hàng hóa vật lý `GOODS`.
     - Số lượng nhập `quantity > 0`, đơn giá nhập `unit_price >= 0`.
     - Nếu sản phẩm bật `track_expiry = true`: Bắt buộc nhập `batch_code` và `expiry_date` (không được ở quá khứ).
3. **Cập nhật Kho & Giá vốn nguyên tử (Atomic Inbound Processing):**
   - **Tăng tồn kho:** `Product.stock_quantity += quantity`.
   - **Ghi sổ cái kho trung tâm:** Tạo bản ghi `StockMovement` loại `IMPORT_IN`, lưu `unit_cost`, `quantity`, `balance_after`, `ref_type = 'IMPORT_RECEIPT'`, `ref_id = import_receipt.id`.
   - **Tính giá vốn bình quân di động (`average_cost`):** Áp dụng công thức `BR-PRD-06`, cập nhật thẳng vào `Product.average_cost` và cập nhật giá nhập mới nhất `Product.purchase_price`.
   - **Tạo/Cộng dồn Lô hạn dùng (`InventoryBatch`):** Nếu sản phẩm có hạn dùng, tạo mới hoặc cộng dồn số lượng vào lô tương ứng.
4. **Xử lý Dòng tiền Thanh toán & Ghi nhận Công nợ:**
   - Hỗ trợ thanh toán gối đầu / trả góp: `0 <= paid_amount <= total_amount`.
   - Nếu `paid_amount > 0`: Kiểm tra tài khoản chi (`account_id`), trừ số dư `Account.current_balance`, ghi bút toán chi tiền vào sổ cái `AccountTransaction` (`signed_amount = -paid_amount`, `txn_type = 'PURCHASE_PAYMENT'`).
   - Nếu `debt_amount = total_amount - paid_amount > 0`: Tự sinh **đúng 1** bản ghi công nợ `SupplierDebt` (`remain_amount = debt_amount`, `status = 'UNPAID'`), đồng thời cộng dồn nợ vào `Supplier.current_debt`.
5. **Hủy phiếu nhập kho (`POST /import-receipts/{id}/cancel`):**
   - Cho phép hủy phiếu hoàn tất nếu thỏa mãn 2 điều kiện nghiêm ngặt (`BR-PUR-04` & `M3-R6`):
     1. Chưa phát sinh khoản trả nợ nào cho phiếu (`SupplierDebt.paid_amount == 0`).
     2. Hàng trong kho của phiếu chưa bị tiêu thụ (tồn kho hiện tại của lô/sản phẩm $\ge$ số lượng nhập).
   - Khi hủy thành công:
     - Sinh dòng sổ kho đối ứng `IMPORT_CANCEL_OUT` với số lượng âm để cân bằng sổ cái `StockMovement`.
     - Giảm tồn kho và hoàn trả số lượng lô `InventoryBatch`.
     - Hoàn tiền lại vào tài khoản chi (`AccountTransaction` loại hoàn tiền `REFUND_IN`).
     - Hủy khoản nợ `SupplierDebt` và trừ lại `Supplier.current_debt`.
     - Bắt buộc ghi nhận lý do hủy (`reason`) vào `OperationHistory`.

### 1.2. Những việc TUYỆT ĐỐI KHÔNG LÀM (Out-of-Scope):
- **KHÔNG làm Đơn đặt hàng NCC (Purchase Order dự trù):** Không làm trạng thái duyệt nhiều bước phức tạp (Draft $\rightarrow$ Sent $\rightarrow$ Received). PosTax dành cho hộ kinh doanh: Hàng chở đến cửa hàng là lập phiếu nhập kho `COMPLETED` ngay.
- **KHÔNG làm Trả hàng cho Nhà cung cấp:** Nghiệp vụ đổi trả chỉ áp dụng cho khách hàng (Module M8). Hàng lỗi với NCC giải quyết ngoài hệ thống hoặc qua kiểm kê xuất hủy (`WRITE_OFF`).
- **KHÔNG sửa phiếu nhập đã hoàn tất:** Nghiệp vụ kế toán kho không cho phép chỉnh sửa số lượng hay đơn giá của phiếu nhập đã ghi sổ cái. Nếu sai sót: Hủy phiếu lập lại hoặc kiểm kê điều chỉnh (Module M8).
- **KHÔNG trả nợ tại Module M3:** M3 chỉ sinh khoản nợ ban đầu. Toàn bộ các đợt thanh toán trả nợ sau đó (`SupplierDebtPayment`) do Module M7 đảm nhiệm.

---

## 2. Thiết Kế Cơ Sở Dữ Liệu & Ràng Buộc Bất Biến (Database Schema & Invariants)

### 2.1. Lược đồ Thực thể Chuẩn hóa

#### A. Bảng `suppliers` (Nhà cung cấp)
```sql
CREATE TABLE suppliers (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    store_id BIGINT NOT NULL REFERENCES stores(id) ON DELETE CASCADE,
    name VARCHAR(255) NOT NULL,
    phone VARCHAR(20),
    email VARCHAR(255),
    address VARCHAR(500),
    current_debt BIGINT NOT NULL DEFAULT 0, -- Cache tổng nợ phải trả NCC (VNĐ)
    note TEXT,
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE', -- ACTIVE, INACTIVE
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ
);
CREATE INDEX ix_suppliers_store_id ON suppliers(store_id);
CREATE INDEX ix_suppliers_status ON suppliers(status);
```

#### B. Bảng `import_receipts` (Phiếu nhập kho)
```sql
CREATE TABLE import_receipts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(), -- Client sinh UUIDv7 hoặc server sinh
    store_id BIGINT NOT NULL REFERENCES stores(id) ON DELETE CASCADE,
    receipt_code VARCHAR(50) NOT NULL,            -- PN000001, PN000002...
    supplier_id BIGINT NOT NULL REFERENCES suppliers(id),
    creator_id BIGINT NOT NULL REFERENCES users(id),
    import_time TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    total_amount BIGINT NOT NULL DEFAULT 0,        -- Tổng tiền hàng (VNĐ)
    paid_amount BIGINT NOT NULL DEFAULT 0,         -- Tiền trả ngay (VNĐ)
    debt_amount BIGINT NOT NULL DEFAULT 0,         -- Tiền còn nợ lại NCC (VNĐ)
    status VARCHAR(30) NOT NULL DEFAULT 'COMPLETED', -- COMPLETED, CANCELLED
    cancel_reason TEXT,
    cancelled_at TIMESTAMPTZ,
    note TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ,
    CONSTRAINT uq_import_receipts_store_code UNIQUE (store_id, receipt_code)
);
CREATE INDEX ix_import_receipts_store_id ON import_receipts(store_id);
CREATE INDEX ix_import_receipts_supplier_id ON import_receipts(supplier_id);
CREATE INDEX ix_import_receipts_status ON import_receipts(status);
CREATE INDEX ix_import_receipts_import_time ON import_receipts(import_time);
```

#### C. Bảng `import_receipt_details` (Chi tiết dòng hàng nhập)
```sql
CREATE TABLE import_receipt_details (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    import_receipt_id UUID NOT NULL REFERENCES import_receipts(id) ON DELETE CASCADE,
    product_id UUID NOT NULL REFERENCES products(id),
    batch_id UUID REFERENCES inventory_batches(id) ON DELETE SET NULL,
    batch_code VARCHAR(100),
    expiry_date DATE,
    quantity NUMERIC(18, 3) NOT NULL,             -- Số lượng nhập (> 0)
    unit_price BIGINT NOT NULL DEFAULT 0,          -- Đơn giá nhập thực tế (VNĐ)
    amount BIGINT NOT NULL DEFAULT 0               -- Thành tiền = quantity * unit_price
);
CREATE INDEX ix_import_receipt_details_receipt_id ON import_receipt_details(import_receipt_id);
CREATE INDEX ix_import_receipt_details_product_id ON import_receipt_details(product_id);
```

#### D. Bảng `supplier_debts` (Sổ nợ Nhà cung cấp — Liên kết 1-1 với phiếu nhập)
```sql
CREATE TABLE supplier_debts (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    store_id BIGINT NOT NULL REFERENCES stores(id) ON DELETE CASCADE,
    supplier_id BIGINT NOT NULL REFERENCES suppliers(id),
    import_receipt_id UUID NOT NULL UNIQUE REFERENCES import_receipts(id) ON DELETE CASCADE,
    total_amount BIGINT NOT NULL,                  -- Bằng đúng debt_amount của phiếu nhập
    paid_amount BIGINT NOT NULL DEFAULT 0,         -- Tiền đã trả qua các đợt (ở M7)
    remain_amount BIGINT NOT NULL,                 -- Tiền còn nợ lại = total - paid
    due_date DATE,                                 -- Hạn thanh toán nợ
    status VARCHAR(30) NOT NULL DEFAULT 'UNPAID',  -- UNPAID, PARTIAL, PAID, CANCELLED
    note TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ
);
CREATE INDEX ix_supplier_debts_store_supplier ON supplier_debts(store_id, supplier_id);
CREATE INDEX ix_supplier_debts_status ON supplier_debts(status);
```

### 2.2. Bất Biến Nghiệp Vụ Cốt Lõi (Invariants)
* **Invariant I-01 (Toàn vẹn Sổ kho):**
  $$\text{Product.stock\_quantity} = \sum \text{StockMovement.quantity}$$
  Phiếu nhập ghi dòng `StockMovement(IMPORT_IN)` với `quantity > 0` và tăng `Product.stock_quantity`.
* **Invariant I-02 (Toàn vẹn Lô FEFO):**
  Với sản phẩm có `track_expiry = True`:
  $$\sum \text{InventoryBatch.quantity} = \text{Product.stock\_quantity}$$
* **Invariant I-05 (Toàn vẹn Sổ quỹ):**
  $$\text{Account.current\_balance} = \text{initial\_balance} + \sum \text{AccountTransaction.signed\_amount}$$
  Nếu trả ngay (`paid_amount > 0`), ghi `AccountTransaction` với `signed_amount = -paid_amount`.
* **Invariant I-07 (Toàn vẹn Công nợ NCC):**
  $$\text{SupplierDebt.remain\_amount} = \text{SupplierDebt.total\_amount} - \text{SupplierDebt.paid\_amount}$$
  $$\text{Supplier.current\_debt} = \sum_{\text{status} \neq \text{'PAID'} \land \text{status} \neq \text{'CANCELLED'}} \text{SupplierDebt.remain\_amount}$$
  $$\text{ImportReceipt.debt\_amount} = \text{ImportReceipt.total\_amount} - \text{ImportReceipt.paid\_amount}$$

---

## 3. Công Thức & Thuật Toán Nghiệp Vụ Cốt Lõi

### 3.1. Thuật toán Tính Giá Vốn Bình Quân Gia Quyền Di Động (`BR-PRD-06`)
Khi duyệt phiếu nhập kho có $N$ mặt hàng, với mỗi mặt hàng ta tính lại giá vốn theo thứ tự:
1. Lấy số lượng tồn hiện tại $Q_{\text{cũ}}$ và giá vốn bình quân hiện tại $C_{\text{cũ}} = \text{Product.average\_cost}$.
2. Số lượng nhập $Q_{\text{nhập}}$ và đơn giá nhập $P_{\text{nhập}}$.
3. Áp dụng công thức:
   $$C_{\text{mới}} = \begin{cases} P_{\text{nhập}} & \text{nếu } Q_{\text{cũ}} \le 0 \\ \operatorname{round}\left(\dfrac{(Q_{\text{cũ}} \times C_{\text{cũ}}) + (Q_{\text{nhập}} \times P_{\text{nhập}})}{Q_{\text{cũ}} + Q_{\text{nhập}}}\right) & \text{nếu } Q_{\text{cũ}} > 0 \end{cases}$$
4. Cập nhật vào DB:
   * `Product.average_cost = C_mới`
   * `Product.purchase_price = P_nhập` (lưu vết giá nhập gần nhất)
   * `StockMovement.unit_cost = P_nhập` (ghi giá vốn mua vào của đợt này)

### 3.2. Quy trình Xử lý Giao dịch Nhập kho Nguyên tử (ACID Transaction Workflow)

```mermaid
sequenceDiagram
    autonumber
    actor Admin as Thủ kho (ADMIN/MANAGER)
    participant API as Import Controller
    participant DB as Database (Atomic Transaction)

    Admin->>API: POST /api/v1/import-receipts (payload)
    Note over API: 1. Validate Token & RBAC (import.create)<br/>2. Kiểm tra Idempotency UUID<br/>3. Kiểm tra số dư tài khoản chi nếu paidAmount > 0
    
    API->>DB: BEGIN TRANSACTION
    DB->>DB: 1. Tạo bản ghi ImportReceipt (receipt_code sinh tự động)
    loop Từng dòng hàng (line item)
        DB->>DB: 2. Tạo ImportReceiptDetail
        DB->>DB: 3. Tính C_mới (Moving Weighted Average)
        DB->>DB: 4. Cập nhật Product (stock_quantity += Q, average_cost = C_mới, purchase_price = P)
        DB->>DB: 5. Ghi StockMovement (type='IMPORT_IN', quantity=+Q, unit_cost=P)
        opt Nếu product.track_expiry = True
            DB->>DB: 6. Tạo mới hoặc cộng dồn InventoryBatch (quantity += Q)
        end
    end

    opt Nếu paid_amount > 0
        DB->>DB: 7. Trừ Account.current_balance -= paid_amount
        DB->>DB: 8. Ghi AccountTransaction (signed_amount = -paid_amount)
    end

    opt Nếu debt_amount > 0
        DB->>DB: 9. Tạo 1 bản ghi SupplierDebt (total = debt_amount, remain = debt_amount)
        DB->>DB: 10. Cộng dồn Supplier.current_debt += debt_amount
    end

    API->>DB: COMMIT TRANSACTION
    DB-->>API: Giao dịch thành công
    API-->>Admin: HTTP 201 Created (ImportReceiptResponse)
```

---

## 4. Đặc Tả Chi Tiết API Endpoints (API Specification)

Prefix toàn bộ API: `/api/v1` (theo chuẩn `settings.API_V1_STR`).

### 4.1. Nhóm API Quản lý Nhà cung cấp (`/suppliers`)

> ⚠️ **Quy chuẩn Kế toán & Thiết kế API:** Hệ thống **không cung cấp API `DELETE /suppliers/{id}`** (cả xóa cứng lẫn xóa mềm). Mọi đối tác đã từng tham gia chuỗi cung ứng đều được bảo lưu vĩnh viễn trong CSDL nhằm phục vụ truy vết kiểm toán và đối soát thuế. Khi ngừng hợp tác, sử dụng `PATCH /suppliers/{id}` để chuyển `status` sang `INACTIVE`.

| Method | Endpoint | Quyền hạn (Guard) | Query / Body Params | Phản hồi chính |
| :--- | :--- | :---: | :--- | :--- |
| `GET` | `/suppliers` | `import.create` hoặc `debt.pay` | `q` (tên, SĐT), `has_debt` (bool), `status` (ACTIVE/INACTIVE), `limit`, `offset` | `{ items: SupplierResponse[], total: int }` (có `current_debt`). |
| `POST` | `/suppliers` | `import.create` | `{ name, phone?, email?, address?, note? }` | `SupplierResponse` (HTTP 201). |
| `GET` | `/suppliers/{id}` | `import.create` hoặc `debt.pay` | None | `SupplierDetailResponse` (kèm danh sách phiếu nhập gần nhất và công nợ). |
| `PATCH` | `/suppliers/{id}` | `import.create` | `{ name?, phone?, email?, address?, note?, status? }` | `SupplierResponse` đã cập nhật. Bị từ chối `422 SUPPLIER_HAS_DEBT` nếu chuyển sang `status = 'INACTIVE'` khi `current_debt > 0`. |

### 4.2. Nhóm API Phiếu Nhập Kho (`/import-receipts`)

| Method | Endpoint | Quyền hạn (Guard) | Query / Body Params | Phản hồi chính |
| :--- | :--- | :---: | :--- | :--- |
| `GET` | `/import-receipts` | `import.create` hoặc `debt.pay` | `supplier_id`, `from_date`, `to_date`, `status`, `limit`, `offset` | `{ items: ImportReceiptResponse[], total: int }`. |
| `GET` | `/import-receipts/{id}` | `import.create` hoặc `debt.pay` | None | `ImportReceiptDetailResponse` (chi tiết dòng hàng, lô, hạn dùng, trạng thái nợ). |
| `POST` | `/import-receipts` | `import.create` | `{ id?: UUID, supplier_id: int, import_time?: timestamptz, lines: LineItem[], paid_amount: int, account_id?: int, due_date?: date, note?: str }` | `ImportReceiptResponse` (HTTP 201, trả về `receipt_code`, `total_amount`, `paid_amount`, `debt_amount`, `supplier_debt_id`). |
| `POST` | `/import-receipts/{id}/cancel` | `import.create` | `{ reason: str }` | `ImportReceiptResponse` với `status = 'CANCELLED'`. Bị từ chối `422 IMPORT_CANNOT_CANCEL` nếu đã trả nợ hoặc hàng đã xuất bán. |

---

## 5. Danh Mục Mã Lỗi Chuẩn Hóa (Standardized Error Codes)

| Error Code | HTTP Status | Thông báo lỗi tiếng Việt | Tình huống kích hoạt |
| :--- | :---: | :--- | :--- |
| `SUPPLIER_HAS_DEBT` | `422` | "Không thể ngừng hợp tác nhà cung cấp khi vẫn còn công nợ chưa tất toán." | Chuyển trạng thái sang `INACTIVE` khi `current_debt > 0`. |
| `SUPPLIER_NOT_FOUND` | `404` | "Không tìm thấy nhà cung cấp trong cửa hàng." | ID nhà cung cấp không tồn tại hoặc thuộc cửa hàng khác. |
| `IMPORT_LINE_INVALID_PRODUCT` | `422` | "Sản phẩm trong phiếu nhập không hợp lệ hoặc đã bị xóa." | Sản phẩm không tồn tại, bị xóa mềm hoặc không phải loại `GOODS`. |
| `IMPORT_BATCH_REQUIRED` | `422` | "Sản phẩm có quản lý hạn sử dụng bắt buộc phải nhập số lô và ngày hết hạn hợp lệ." | Sản phẩm bật `track_expiry = True` nhưng thiếu `batch_code` hoặc `expiry_date` ở quá khứ. |
| `IMPORT_PAID_EXCEEDS_TOTAL` | `422` | "Số tiền trả ngay không được lớn hơn tổng giá trị phiếu nhập." | `paid_amount > total_amount`. |
| `ACCOUNT_BALANCE_INSUFFICIENT`| `422` | "Tài khoản chi tiền không đủ số dư khả dụng để thanh toán." | `paid_amount > Account.current_balance` khi tài khoản không cho phép âm. |
| `ACCOUNT_NOT_FOUND` | `404` | "Tài khoản chi tiền không tồn tại hoặc đã bị đóng." | `account_id` không tồn tại, thuộc shop khác hoặc đã `CLOSED`. |
| `IMPORT_CANNOT_CANCEL` | `422` | "Không thể hủy phiếu nhập: Hàng đã tiêu thụ hoặc đã có đợt thanh toán nợ." | Khoản nợ đã trả một phần (`DEBT_PAID`) hoặc tồn kho hiện tại nhỏ hơn số lượng nhập ban đầu (`STOCK_CONSUMED`). |
| `DUPLICATE_REQUEST` | `409` | "Mã giao dịch UUID này đã được xử lý với nội dung khác." | Gửi lại cùng `id` chứng từ nhưng thay đổi dữ liệu bên trong. |
| `PERMISSION_DENIED` | `403` | "Bạn không có quyền thực hiện nghiệp vụ nhập kho hoặc quản lý nhà cung cấp." | Tài khoản `STAFF` chưa được ủy quyền `import.create`. |

---

## 6. Kế Hoạch Các Bước Thực Hiện (Execution Roadmap)

```mermaid
gantt
    title TIẾN ĐỘ TRIỂN KHAI MODULE M3
    dateFormat  YYYY-MM-DD
    section Giai đoạn 1: Database & Migration
    Chuẩn hóa Models (Supplier, ImportReceipt, ImportReceiptDetail, SupplierDebt) :m1, 2026-10-08, 1d
    Tạo Alembic Migration Idempotent & Verification :m2, after m1, 1d
    section Giai đoạn 2: Schemas & Validation
    Xây dựng Pydantic Schemas (Suppliers, ImportReceipts) :m3, after m2, 1d
    section Giai đoạn 3: Core Service & Business Logic
    Triển khai SupplierService (CRUD, Debt Tracking) :m4, after m3, 1d
    Triển khai ImportReceiptService (ACID Inbound, FEFO Batches, Moving Cost) :m5, after m4, 2d
    Triển khai Nghiệp vụ Hủy phiếu nhập & Rollback kho :m6, after m5, 1d
    section Giai đoạn 4: Controller & Test Suite
    Tạo Controllers & Đăng ký Router FastAPI :m7, after m6, 1d
    Viết 100% Test Suite (test_suppliers.py & test_imports.py) :m8, after m7, 1d
```

### Bước 1: Chuẩn hóa Model & Alembic Migration
- Tạo mới/chuẩn hóa file model [`backend/app/db/models/inventory.py`](file:///home/anvo/POSTAX/PosTax-monorepo/backend/app/db/models/inventory.py) và [`debt.py`](file:///home/anvo/POSTAX/PosTax-monorepo/backend/app/db/models/debt.py) theo đúng chuẩn `ImportReceipt` & `ImportReceiptDetail` với khóa chính UUID.
- Viết file Alembic Migration theo nguyên tắc **Idempotency** (kiểm tra `sa.inspect` trước khi thêm bảng/cột để không bao giờ bị lỗi trùng cột như sự cố vừa rồi).

### Bước 2: Xây dựng Schemas & DTO (`backend/app/modules/inventory/schemas.py`)
- `SupplierCreate`, `SupplierUpdate`, `SupplierResponse`.
- `ImportReceiptLineCreate`, `ImportReceiptCreate`, `ImportReceiptResponse`, `ImportReceiptDetailResponse`.
- `CancelImportReceiptRequest`.

### Bước 3: Hiện thực Service Nghiệp vụ (`backend/app/modules/inventory/service.py`)
- Viết logic `SupplierService`: Danh sách, tạo mới, cập nhật thông tin và chuyển đổi trạng thái `ACTIVE` / `INACTIVE` (chặn chuyển sang `INACTIVE` khi `current_debt > 0`).
- Viết logic `ImportReceiptService.create_receipt()`:
  - Sinh mã `receipt_code` tự tăng theo định dạng `PN{:06d}`.
  - Sử dụng giao dịch `async with db.begin()` nguyên tử.
  - Vòng lặp cập nhật `Product.stock_quantity`, tính toán `Product.average_cost` theo công thức gia quyền di động, tạo bản ghi `StockMovement`.
  - Quản lý lô `InventoryBatch` cho hàng có hạn dùng.
  - Trừ quỹ `Account` và ghi `AccountTransaction` nếu trả ngay.
  - Sinh bản ghi `SupplierDebt` và cập nhật `Supplier.current_debt` nếu còn nợ.
- Viết logic `ImportReceiptService.cancel_receipt()`:
  - Kiểm tra điều kiện hủy (chưa trả nợ & chưa tiêu thụ hàng).
  - Hoàn tồn kho, sinh bút toán đảo `IMPORT_CANCEL_OUT`, hoàn tiền quỹ, hủy nợ.

### Bước 4: Tạo Controllers & Phân quyền RBAC (`backend/app/modules/inventory/controller.py`)
- Định nghĩa router `/suppliers` và `/import-receipts`.
- Bảo vệ endpoint bằng `require_permission("import.create")` hoặc `CurrentManagerOrAdmin`.
- Đăng ký router vào [`app/server.py`](file:///home/anvo/POSTAX/PosTax-monorepo/backend/app/server.py) theo prefix `settings.API_V1_STR`.

### Bước 5: Viết Bộ Kiểm Thử Tự Động (Integration Test Suite)
Tạo file test [`backend/tests/inventory/test_import_receipts.py`](file:///home/anvo/POSTAX/PosTax-monorepo/backend/tests/inventory/test_import_receipts.py) bao phủ 100% các tiêu chuẩn nghiệm thu bên dưới.

---

## 7. Tiêu Chuẩn Nghiệm Thu & Bộ Test Case (Acceptance Criteria)

| Mã Test | Tên Kịch Bản Kiểm Thử | Dữ Liệu & Kỳ Vọng Đầu Ra |
| :--- | :--- | :--- |
| **TC-M3-01** | Tạo NCC & Kiểm tra trùng lặp | Tạo thành công NCC A. Tạo NCC B cùng SĐT trong cùng cửa hàng $\rightarrow$ Phải báo lỗi hoặc cho phép tùy quy định (nếu SĐT là unique). |
| **TC-M3-02** | Chặn ngừng hợp tác NCC khi còn nợ | NCC đang có `current_debt = 5.000.000` $\rightarrow$ Gọi `PATCH /api/v1/suppliers/{id}` với body `{ "status": "INACTIVE" }` phải trả về `HTTP 422 SUPPLIER_HAS_DEBT`. |
| **TC-M3-03** | Lập phiếu nhập trả ngay 100% bằng tiền mặt | Nhập 10 cái Redbull giá 10.000đ = 100.000đ. Trả ngay 100.000đ từ két tiền mặt. Kỳ vọng: `stock_quantity` tăng 10, két giảm 100.000đ, nợ NCC = 0, có 1 dòng `StockMovement(IMPORT_IN)` và 1 dòng `AccountTransaction(PURCHASE_PAYMENT)`. |
| **TC-M3-04** | Lập phiếu nhập trả góp (Gối đầu công nợ) | Tổng tiền 10.000.000đ, trả ngay 4.000.000đ từ tiền mặt (két có 5.000.000đ). Kỳ vọng: Két còn 1.000.000đ, `debt_amount = 6.000.000đ`, `Supplier.current_debt` tăng đúng 6.000.000đ, sinh 1 `SupplierDebt` trạng thái `UNPAID` với `remain_amount = 6.000.000đ`. |
| **TC-M3-05** | Tính Giá vốn bình quân gia quyền di động | Đang tồn 10 cái với giá vốn 80.000đ. Nhập thêm 10 cái với đơn giá 100.000đ. Kỳ vọng: Giá vốn mới `Product.average_cost = (10*80k + 10*100k) / 20 = 90.000đ`. Giá nhập mới nhất `Product.purchase_price = 100.000đ`. |
| **TC-M3-06** | Nhập hàng có Lô & Hạn sử dụng (FEFO) | Sản phẩm có `track_expiry = True`. Không gửi `batch_code` $\rightarrow$ Lỗi `422 IMPORT_BATCH_REQUIRED`. Gửi `batch_code='LOT-01'` và hạn dùng tương lai $\rightarrow$ Tạo thành công, xuất hiện lô trong `GET /products/{id}/batches`. |
| **TC-M3-07** | Chặn thanh toán vượt số dư két | Trả ngay 10.000.000đ trong khi két tiền mặt chỉ có 2.000.000đ (tài khoản không cho phép âm) $\rightarrow$ Báo lỗi `422 ACCOUNT_BALANCE_INSUFFICIENT`. |
| **TC-M3-08** | Hủy phiếu nhập kho thành công | Lập phiếu nhập 5 món $\rightarrow$ Chưa bán món nào, chưa trả nợ $\rightarrow$ Gọi `POST /cancel` $\rightarrow$ Tồn kho giảm về 0, tiền trả ngay được hoàn lại vào két, khoản nợ bị hủy. |
| **TC-M3-09** | Chặn hủy phiếu nhập khi hàng đã bị xuất bán | Nhập 10 món $\rightarrow$ Bán 2 món ở POS $\rightarrow$ Tồn kho còn 8 $\rightarrow$ Thử gọi `POST /cancel` $\rightarrow$ Bị từ chối `422 IMPORT_CANNOT_CANCEL` (`STOCK_CONSUMED`). |
| **TC-M3-10** | Phân quyền RBAC cho Nhân viên thu ngân | User vai trò `STAFF` không có quyền `import.create` cố tình gọi `POST /api/v1/import-receipts` $\rightarrow$ Bị chặn `HTTP 403 PERMISSION_DENIED`. |

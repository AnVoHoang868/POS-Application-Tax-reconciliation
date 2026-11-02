# KẾ HOẠCH TRIỂN KHAI MODULE M3 — NHÀ CUNG CẤP & NHẬP KHO
## Hệ Thống PosTax (POS Bán Hàng, Đối Soát & Thuế Hộ Kinh Doanh)

| Mục | Giá trị |
|---|---|
| Phiên bản | **2.1** — đồng bộ với code sau đợt rà soát sửa lỗi (bản 2.0 viết lại sau review, thay thế bản 1.x) |
| Ngày cập nhật | 2026-10-09 |
| Thay đổi bản 2.1 | Khung phản hồi envelope; cờ ủy quyền (D-M3-09); chặn tắt `track_expiry` khi còn tồn; `product.write` cho sản phẩm/danh mục; giới hạn giá trị phiếu nhập; quy tắc khôi phục giá nhập và lùi qua phiếu đã hủy khi hủy phiếu; migration nền + đối soát sổ kho (D-M3-10) |
| Trạng thái | **Đã triển khai**: migration `89f12a6b74f4` (nền), `a3f5c1d9e2b7` (m3a), `b8e2d4f6a1c3` (m3b), `f6961c88ecf6` (m3c, head); 53 test M3, toàn bộ 97 test pass (cộng 1 test migration opt-in, pass khi chạy với `RUN_MIGRATION_TESTS=1`) |

> **Căn cứ tài liệu:**
> - [PROJECT_MODULES_ROADMAP.md](../../frontend/doc/agent/PROJECT_MODULES_ROADMAP.md): mục 6.3 (M3-R1..R7, API, nghiệm thu), mục 6.1 (API sổ quỹ và người dùng của M1)
> - [SYSTEM_SPECIFICATION.md](../../frontend/doc/agent/SYSTEM_SPECIFICATION.md): `BR-PUR-01..04`, `BR-PRD-06`, `BR-PRD-07`, `BR-CASH-01`, mục 3.1 (cờ quyền), 4.7 (chống lặp), 4.8 (giao dịch & khóa dòng), 4.9 (lưu trữ & xóa)
> - [DATABASE_SPECIFICATION.md](../../frontend/doc/agent/DATABASE_SPECIFICATION.md): bảng `Supplier`, `ImportReceipt`, `ImportReceiptDetail`, `SupplierDebt`, `AccountTransaction`, `StockMovement`, `InventoryBatch`; bất biến I-01, I-02, I-05, I-07, I-13; ma trận ghi bảng mục 5
> - [M2_IMPLEMENTATION_PLAN.md](M2_IMPLEMENTATION_PLAN.md)
>
> Chỗ nào plan này khác spec thì mục 0 ghi lý do, mục 11 liệt kê những chỗ cần sửa lại spec cho đồng bộ.

---

## 0. Quyết Định Đã Chốt

| Mã | Quyết định | Lý do |
|---|---|---|
| **D-M3-01** | **Nhà cung cấp:** chuyển `INACTIVE` luôn được phép, **kể cả khi còn nợ**. **Xóa mềm** (`DELETE`) chỉ khi NCC không còn nợ và không có phiếu nhập `COMPLETED`. | Ngừng nhập hàng từ NCC nhưng vẫn trả nợ dần ở M7. Xóa chỉ dành cho NCC tạo nhầm (M3-R7, SYSTEM_SPEC 4.9). |
| **D-M3-02** | **Lô chỉ dành cho sản phẩm `track_expiry = true`.** Hàng không có hạn dùng không sinh lô. | `BR-PRD-07`. Tránh buộc M5, M8 trừ kho theo lô cho mọi sản phẩm. |
| **D-M3-03** | **Điều kiện "chưa tiêu thụ" khi hủy phiếu (cách B):** mọi sản phẩm trên phiếu **chưa có dòng sổ kho xuất nào** (`quantity < 0`, trừ `IMPORT_CANCEL_OUT`) kể từ dòng `IMPORT_IN` của phiếu. | Đúng câu chữ `BR-PUR-04` ("chưa có bán/xuất"). Giá vốn trên hóa đơn bán chưa bị ảnh hưởng, nên đảo lại giá vốn được chính xác. |
| **D-M3-04** | **Hủy phiếu đảo lại giá vốn bình quân và giá nhập gần nhất** theo mục 4.7, dựa trên ảnh chụp `prev_average_cost`, `prev_purchase_price` lưu ở từng dòng chi tiết. | Hủy phiếu phải đưa sản phẩm về đúng trạng thái như chưa từng có phiếu. |
| **D-M3-05** | **Phần nền còn thiếu của M1/M2 làm luôn trong M3** (Giai đoạn 0): mã lỗi, cờ quyền, sổ cái tiền, trường giá vốn sản phẩm. | M3 không chạy được nếu thiếu các phần này. |
| **D-M3-06** | **Thời điểm:** `import_time` là ngày chứng từ (cho lùi tối đa 30 ngày `[NHÁP]`, không ở tương lai). `StockMovement.occurred_at` và `AccountTransaction.occurred_at` là **thời điểm ghi sổ** (lúc lưu). | Giữ `balance_after` đúng thứ tự (I-01, I-05) khi phiếu được lùi ngày. |
| **D-M3-07** | **Kiểu khóa:** `stores`, `users`, `suppliers`, `accounts` giữ `BIGINT` như code hiện tại. Chứng từ dùng `UUID`: `import_receipts`, `import_receipt_details`, `supplier_debts`, `supplier_debt_payments`, `account_transactions`. | Không đổi khóa của các bảng đang chạy. Chứng từ cần UUID do máy khách sinh để chống gửi trùng (SYSTEM_SPEC 4.7). |
| **D-M3-08** | **Quy ước API theo code hiện tại:** body/response JSON `snake_case` (như M1/M2), tham số query có alias `camelCase`, phân trang `limit`/`offset`. Mọi endpoint M3 trả khung phản hồi chung `{success, data, message, error, requestId}` của SYSTEM_SPEC 4.3 (`return ok(...)` với `response_model=ApiResponse[...]`). Lỗi nghiệp vụ trả `error.code` và `error.details`. | Đồng nhất với các module đang chạy. Khung phản hồi đã được chuẩn hóa toàn hệ thống ở commit `9e9ff21`, M3 dùng theo. |
| **D-M3-09** | **Cờ ủy quyền:** chỉ ủy quyền được (`grant`/`revoke`) các cờ thực sự được kiểm tra bằng `require_permission`, hiện là `import.create`, `debt.pay`, `product.write` (`DELEGABLE_PERMISSIONS`). Cờ khác bị từ chối `400 VALIDATION_FAILED`; giá trị cũ đã lưu bị bỏ qua khi tính quyền hiệu lực. `user.manage`, `account.manage` không bao giờ ủy quyền. Không ai tự sửa quyền của chính mình. Endpoint ghi sản phẩm/danh mục chuyển sang `require_permission("product.write")`. | Cấp cờ mà endpoint không kiểm tra thì `/auth/me` báo sai quyền thật. Ủy quyền `user.manage` mở đường tự leo thang quyền. Thêm cờ vào danh sách khi module tương ứng chuyển sang cờ quyền. |
| **D-M3-10** | **Migration cho DB mới và dữ liệu cũ:** revision nền `89f12a6b74f4` tạo (nếu chưa có) các bảng trước M3 chỉ do `create_all` tạo; revision `f6961c88ecf6` (m3c) ghi dòng sổ kho bù (`ref_type = 'M3_STOCK_RECONCILE'`) cho sản phẩm lệch I-01 (mục 3.3). | DB rỗng (máy mới, CI) không chạy được m3a/m3b vì thiếu `inventory_batches`. Code trước M3 sửa thẳng tồn nên dữ liệu cũ lệch I-01. |

---

## 1. Mục Tiêu & Phạm Vi

Module M3 là **cổng nhập hàng duy nhất** của PosTax: nhận hàng từ nhà cung cấp, tăng tồn kho, cập nhật giá vốn bình quân, tạo lô hạn dùng, trừ tiền trả ngay và ghi nợ phần còn lại.

```mermaid
flowchart TD
    subgraph G0["GIAI ĐOẠN 0: PHẦN NỀN"]
        ERR["Mã lỗi AppError"]
        PERM["Cờ quyền import.create, debt.pay"]
        LEDGER["Sổ cái tiền AccountTransaction"]
        PROD["Sản phẩm: average_cost, purchase_price, product_type"]
    end
    subgraph M3["MODULE M3"]
        SUP["Nhà cung cấp"]
        REC["Lập phiếu nhập (nguyên tử, chống gửi trùng)"]
        CAN["Hủy phiếu nhập (cách B)"]
    end
    G0 --> M3
    M3 --> M7["M7: Trả nợ NCC"]
    M3 --> M5["M5: Bán hàng (dùng tồn, giá vốn, lô)"]
```

### 1.1. Những việc PHẢI LÀM

**Giai đoạn 0 — Phần nền (D-M3-05)**
1. **Mã lỗi chuẩn:** lớp `AppError(code, message, http_status=422, details=None)` (`app/core/errors.py`). Đây là lớp con của `AppException` (`app/core/exceptions.py`), dùng chung handler trả envelope, không có handler riêng.
2. **Cờ quyền:** bảng quyền mặc định theo vai trò, cột `users.permissions`, dependency `require_permission(...)`, API cấp/thu hồi quyền.
3. **Sổ cái tiền:** bảng `account_transactions`, cột `accounts.allow_negative`. Tạo tài khoản thì ghi dòng `OPENING`, điều chỉnh số dư thì ghi dòng `ADJUSTMENT`. Thêm API xem sổ cái.
4. **Sản phẩm:** đổi `cost_price` thành `average_cost` (chỉ đọc), thêm `purchase_price` và `product_type`. Bỏ việc nhập hoặc sửa tồn trực tiếp ở API sản phẩm.
5. **Hạ tầng chứng từ:** bộ đếm mã chứng từ theo cửa hàng (`document_sequences`) và các helper ghi sổ dùng chung.

**Giai đoạn 1–3 — Nghiệp vụ M3**

6. **Nhà cung cấp:**
   - danh sách (tìm theo tên/SĐT, lọc trạng thái, lọc `hasDebt`);
   - tạo, sửa, chuyển trạng thái, xóa mềm;
   - xem chi tiết (phiếu nhập gần đây, các khoản nợ).
7. **Lập phiếu nhập trong một giao dịch nguyên tử:**
   - tăng tồn, ghi sổ kho `IMPORT_IN`;
   - cập nhật giá vốn bình quân, tạo hoặc cộng dồn lô;
   - trừ tiền trả ngay, ghi nợ phần còn lại;
   - chống gửi trùng.
8. **Xem phiếu nhập:** danh sách và chi tiết.
9. **Hủy phiếu nhập theo cách B:**
   - đảo tồn, lô, giá vốn, giá nhập, tiền và nợ;
   - ghi nhật ký.

### 1.2. Những việc KHÔNG LÀM
- **Đơn đặt hàng NCC nhiều bước** (Draft → Sent → Received): hàng về đến cửa hàng thì lập phiếu `COMPLETED` ngay.
- **Trả hàng cho NCC:** hàng lỗi xử lý ngoài hệ thống hoặc xuất hủy (`WRITE_OFF`, M8).
- **Sửa phiếu đã `COMPLETED`:** sai thì hủy và lập lại, hoặc kiểm kê điều chỉnh (M8).
- **Trả nợ NCC:** thuộc M7. M3 chỉ tạo khoản nợ. Bảng `supplier_debt_payments` được tạo lại cấu trúc nhưng chưa có API.
- **Thêm nhanh sản phẩm bên trong API phiếu nhập:** app gọi `POST /products` trước, rồi đưa `product_id` vào phiếu (luồng 2 của roadmap 6.3).
- **Ngoài phạm vi M3:** đổi khung phản hồi toàn hệ thống (đã làm riêng ở commit `9e9ff21`, M3 dùng theo), `tokenVersion`, gói dịch vụ (M12), chuyển các module cũ sang cờ quyền (trừ sản phẩm/danh mục, đã chuyển sang `product.write` theo D-M3-09).
- **Bán hàng trừ kho (M5):** test cho tình huống "hàng đã bán" tự ghi dòng `SALE_OUT` vào sổ kho.

---

## 2. Hiện Trạng Mã Nguồn & Khoảng Trống

Ghi nhận ngày 2026-10-08.

> Sau ngày ghi nhận, xử lý lỗi đã chuyển sang `AppException` + khung phản hồi envelope chung (commit `9e9ff21`, D-M3-08). Các bảng chỉ do `create_all` tạo đã có revision nền `89f12a6b74f4` (mục 3.3).

| Phần | Hiện trạng | Việc trong M3 |
|---|---|---|
| Lỗi | Mọi lỗi là `HTTPException(detail="chuỗi")`, không có mã lỗi | G0: `AppError` |
| Phân quyền | Chỉ kiểm vai trò (`require_role`, `CurrentManagerOrAdmin` ở `app/dependencies/auth.py`); `User` không có `permissions` | G0: cờ quyền |
| Sổ quỹ | Không có `AccountTransaction`; `adjust_balance` sửa thẳng `current_balance`; không có `allow_negative` | G0: sổ cái tiền |
| Sản phẩm | Chỉ có `cost_price`, không có `product_type`. `create_product` nhận tồn ban đầu (ghi `ADJUST_IN`/`MANUAL`). `update_product` **sửa thẳng `stock_quantity` mà không ghi sổ kho** (phá I-01) | G0: sửa model và API của M2 |
| Lô | `inventory_batches` chưa có ràng buộc duy nhất `(store_id, product_id, batch_code)` | G0: thêm ràng buộc |
| Nhập kho | Có `PurchaseOrder`/`PurchaseOrderItem` (khóa BIGINT), chưa có service/API, bảng rỗng | G1: thay bằng `import_receipts`/`import_receipt_details` |
| Nợ NCC | `supplier_debts.purchase_order_id` kiểu BIGINT; `due_date` kiểu timestamp | G1: tạo lại theo phiếu nhập |
| Nhà cung cấp | Có model `Supplier` (cờ `is_deleted`), chưa có API | G1: đổi sang `deleted_at` |
| Nhật ký | Bảng `audit_logs` (`AuditLog`) giữ vai trò `OperationHistory` | Dùng `AuditLog` |
| Schema DB | Lifespan của server và `tests/conftest.py` gọi `Base.metadata.create_all`, chỉ tạo bảng mới, **không sửa bảng cũ**. Test chạy chung DB dev | Bắt buộc `alembic upgrade head` trước khi chạy test (sửa `dev.sh test`) |

---

## 3. Thiết Kế Cơ Sở Dữ Liệu

### 3.1. Giai đoạn 0 — Phần nền

#### A. `account_transactions` (mới) — sổ cái tiền, chỉ ghi thêm
```sql
CREATE TABLE account_transactions (
    id UUID PRIMARY KEY,
    store_id BIGINT NOT NULL REFERENCES stores(id),
    account_id BIGINT NOT NULL REFERENCES accounts(id),
    txn_type VARCHAR(30) NOT NULL,       -- OPENING, IMPORT_PAYMENT, IMPORT_CANCEL_REFUND, ADJUSTMENT, ...
    signed_amount BIGINT NOT NULL,       -- dương = tiền vào, âm = tiền ra
    balance_after BIGINT NOT NULL,
    ref_type VARCHAR(50),                -- IMPORT_RECEIPT, ACCOUNT_ADJUST, ...
    ref_id UUID,
    note TEXT,
    created_by BIGINT REFERENCES users(id),
    occurred_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX ix_acc_txn_account_time ON account_transactions(account_id, occurred_at);
CREATE INDEX ix_acc_txn_store_time ON account_transactions(store_id, occurred_at);
CREATE INDEX ix_acc_txn_ref ON account_transactions(ref_type, ref_id);
```
**Backfill khi migrate** (để I-05 đúng với dữ liệu cũ):
- Mỗi tài khoản đang có ghi 1 dòng `OPENING` với `signed_amount = initial_balance`.
- Nếu `current_balance ≠ initial_balance`, ghi thêm 1 dòng `ADJUSTMENT` bằng phần chênh lệch.

#### B. Cột và ràng buộc bổ sung
```sql
-- Sổ quỹ: chỉ ADMIN bật, chỉ áp dụng cho tài khoản BANK (BR-CASH-01)
ALTER TABLE accounts ADD COLUMN allow_negative BOOLEAN NOT NULL DEFAULT FALSE;

-- Sản phẩm
ALTER TABLE products RENAME COLUMN cost_price TO average_cost;              -- chỉ phiếu nhập / hủy phiếu thay đổi
ALTER TABLE products ADD COLUMN purchase_price BIGINT NOT NULL DEFAULT 0;   -- giá nhập gần nhất
ALTER TABLE products ADD COLUMN product_type VARCHAR(20) NOT NULL DEFAULT 'GOODS';  -- GOODS, SERVICE, COMBO
UPDATE products SET purchase_price = average_cost;

-- Cờ quyền ủy quyền: {"grant": [...], "revoke": [...]}
ALTER TABLE users ADD COLUMN permissions JSONB NOT NULL DEFAULT '{}';

-- Lô: mỗi mã lô duy nhất theo sản phẩm trong cửa hàng (DB spec mục 6)
ALTER TABLE inventory_batches
    ADD CONSTRAINT uq_inventory_batches_store_product_code UNIQUE (store_id, product_id, batch_code);
```
- Trước khi thêm ràng buộc lô, migration kiểm tra dữ liệu trùng. Nếu có trùng thì dừng và báo rõ, không tự gộp.
- `order_items.cost_price` giữ nguyên, vì đó là giá vốn chụp lúc bán.

#### C. `document_sequences` (mới) — cấp mã chứng từ tăng dần theo cửa hàng
```sql
CREATE TABLE document_sequences (
    store_id BIGINT NOT NULL REFERENCES stores(id),
    doc_type VARCHAR(30) NOT NULL,       -- IMPORT_RECEIPT (PN); sau này INVOICE (HD), RETURN_ORDER (TH)...
    last_value BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (store_id, doc_type)
);
```
Cấp mã bằng một câu lệnh nguyên tử. Khóa dòng được giữ tới khi commit, nên hai phiếu tạo đồng thời không bị trùng mã:
```sql
INSERT INTO document_sequences (store_id, doc_type, last_value)
VALUES (:store_id, 'IMPORT_RECEIPT', 1)
ON CONFLICT (store_id, doc_type) DO UPDATE SET last_value = document_sequences.last_value + 1
RETURNING last_value;   -- receipt_code = 'PN' || lpad(last_value::text, 6, '0')
```
- Mã đã cấp không tái sử dụng, kể cả khi phiếu bị hủy.
- Giao dịch rollback thì bộ đếm cũng rollback, nên không bị nhảy số.

#### D. Quyền mặc định theo vai trò (trong code, `app/core/permissions.py`)
Theo SYSTEM_SPEC 3.1:

| Vai trò | Cờ quyền mặc định |
|---|---|
| ADMIN | Tất cả |
| MANAGER | `sale.create`, `price.override`, `discount.manual`, `payment.confirm_manual`, `return.create`, `return.approve`, `product.write`, `customer.manage`, `import.create`, `debt.pay`, `stock.count`, `stock.adjust.approve`, `cashbook.write` |
| STAFF | `sale.create`, `return.create`, `stock.count` |

- **Quyền hiệu lực** = quyền mặc định theo vai trò + `permissions.grant` − `permissions.revoke`, chỉ xét các cờ ủy quyền được (giá trị khác đã lưu từ trước bị bỏ qua). ADMIN luôn có tất cả.
- **Cờ ủy quyền được** (`DELEGABLE_PERMISSIONS`, D-M3-09): chỉ `import.create`, `debt.pay`, `product.write`, là các cờ đang được kiểm tra bằng `require_permission`. Thêm cờ khi module tương ứng chuyển sang cờ quyền.
- `user.manage`, `account.manage` không bao giờ ủy quyền, nên `PATCH /users/{id}/permissions` (cần `user.manage`) thực tế chỉ ADMIN gọi được.
- `get_current_user` đọc lại người dùng từ DB ở mỗi request, nên đổi quyền có hiệu lực ngay.

### 3.2. Bảng của M3

#### E. `suppliers` (sửa bảng đang có)
```sql
-- Giữ nguyên: id BIGINT, store_id, name, phone, email, address, current_debt, note, status, created_at, updated_at
ALTER TABLE suppliers ADD COLUMN deleted_at TIMESTAMPTZ;
UPDATE suppliers SET deleted_at = NOW() WHERE is_deleted = TRUE;
ALTER TABLE suppliers DROP COLUMN is_deleted;
ALTER TABLE suppliers ADD CONSTRAINT ck_suppliers_current_debt CHECK (current_debt >= 0);
CREATE INDEX ix_suppliers_store_status ON suppliers(store_id, status) WHERE deleted_at IS NULL;
```
SĐT nhà cung cấp **không** bắt buộc duy nhất, vì hai NCC có thể dùng chung số tổng đài.

#### F. `import_receipts` (mới, thay `purchase_orders`)
```sql
CREATE TABLE import_receipts (
    id UUID PRIMARY KEY,                           -- máy khách sinh (UUIDv7), bắt buộc
    store_id BIGINT NOT NULL REFERENCES stores(id),
    receipt_code VARCHAR(50) NOT NULL,             -- PN000001, PN000002...
    supplier_id BIGINT NOT NULL REFERENCES suppliers(id),
    created_by BIGINT NOT NULL REFERENCES users(id),
    account_id BIGINT REFERENCES accounts(id),     -- tài khoản trả ngay; NULL khi paid_amount = 0
    import_time TIMESTAMPTZ NOT NULL,              -- ngày chứng từ (D-M3-06)
    total_amount BIGINT NOT NULL,
    paid_amount BIGINT NOT NULL,
    debt_amount BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'COMPLETED',   -- COMPLETED, CANCELLED
    request_hash CHAR(64) NOT NULL,                -- SHA-256 nội dung request, dùng cho chống lặp (mục 4.6)
    note TEXT,
    cancelled_at TIMESTAMPTZ,
    cancelled_by BIGINT REFERENCES users(id),
    cancel_reason TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ,
    CONSTRAINT uq_import_receipts_store_code UNIQUE (store_id, receipt_code),
    CONSTRAINT ck_import_receipts_amounts CHECK (
        total_amount >= 0 AND paid_amount >= 0 AND paid_amount <= total_amount
        AND debt_amount = total_amount - paid_amount),
    CONSTRAINT ck_import_receipts_account CHECK (paid_amount = 0 OR account_id IS NOT NULL)
);
CREATE INDEX ix_import_receipts_store_time ON import_receipts(store_id, import_time DESC);
CREATE INDEX ix_import_receipts_store_supplier ON import_receipts(store_id, supplier_id);
CREATE INDEX ix_import_receipts_store_status ON import_receipts(store_id, status);
```
Mọi khóa ngoại của chứng từ **không dùng `ON DELETE CASCADE`**, vì dữ liệu kế toán không xóa vật lý (SYSTEM_SPEC 4.9).

#### G. `import_receipt_details` (mới, thay `purchase_order_items`)
```sql
CREATE TABLE import_receipt_details (
    id UUID PRIMARY KEY,
    import_receipt_id UUID NOT NULL REFERENCES import_receipts(id),
    line_no SMALLINT NOT NULL,                     -- thứ tự dòng; giá vốn tính theo thứ tự này
    product_id UUID NOT NULL REFERENCES products(id),
    batch_id UUID REFERENCES inventory_batches(id),
    batch_code VARCHAR(100),
    expiry_date DATE,
    quantity NUMERIC(18,3) NOT NULL,
    unit_price BIGINT NOT NULL,                    -- đơn giá nhập (DB spec gọi là purchasePrice)
    amount BIGINT NOT NULL,                        -- round_half_up(quantity × unit_price)
    prev_average_cost BIGINT NOT NULL,             -- ảnh chụp giá vốn TRƯỚC khi áp dòng này (D-M3-04)
    prev_purchase_price BIGINT NOT NULL,           -- ảnh chụp giá nhập gần nhất TRƯỚC khi áp dòng này
    CONSTRAINT uq_import_detail_line UNIQUE (import_receipt_id, line_no),
    CONSTRAINT ck_import_detail_values CHECK (quantity > 0 AND unit_price >= 0 AND amount >= 0)
);
CREATE INDEX ix_import_details_product ON import_receipt_details(product_id);
```

#### H. `supplier_debts` (tạo lại, khóa UUID) — tối đa một khoản nợ cho mỗi phiếu
```sql
CREATE TABLE supplier_debts (
    id UUID PRIMARY KEY,                           -- máy chủ sinh
    store_id BIGINT NOT NULL REFERENCES stores(id),
    supplier_id BIGINT NOT NULL REFERENCES suppliers(id),
    import_receipt_id UUID NOT NULL UNIQUE REFERENCES import_receipts(id),
    total_amount BIGINT NOT NULL,                  -- = debt_amount của phiếu
    paid_amount BIGINT NOT NULL DEFAULT 0,         -- M7 cập nhật
    remain_amount BIGINT NOT NULL,
    due_date DATE,
    status VARCHAR(20) NOT NULL DEFAULT 'UNPAID',  -- UNPAID, PARTIAL, PAID, CANCELLED
    note TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ,
    CONSTRAINT ck_supplier_debts_amounts CHECK (
        total_amount > 0 AND paid_amount >= 0 AND paid_amount <= total_amount
        AND remain_amount = total_amount - paid_amount)
);
CREATE INDEX ix_supplier_debts_store_supplier_status ON supplier_debts(store_id, supplier_id, status);
```
`supplier_debt_payments` được tạo lại theo DB spec: `id UUID`, `debt_id UUID` (FK), thêm `store_id` và `created_by`. M7 mới dùng bảng này.

### 3.3. Kế hoạch migration
Chuỗi revision: `ccfd1969b614` → `89f12a6b74f4` (nền) → `a3f5c1d9e2b7` (m3a) → `b8e2d4f6a1c3` (m3b) → `f6961c88ecf6` (m3c, head). Tất cả viết theo kiểu **idempotent**: kiểm tra bằng `sa.inspect` trước khi thêm bảng, cột hoặc ràng buộc.

1. **`89f12a6b74f4_baseline_create_all_tables`** (thêm sau review, D-M3-10):
   - tạo, nếu chưa có và theo thứ tự khóa ngoại, 11 bảng trước M3 chỉ do `create_all` tạo: `expense_categories`, `expenses`, `product_images`, `inventory_batches`, `stock_movements`, `stock_adjustments`, `stock_adjustment_details`, `return_orders`, `return_order_details`, cùng `supplier_debts`, `supplier_debt_payments` cấu trúc cũ (khóa BIGINT);
   - cấu trúc đúng model trước M3; ràng buộc duy nhất lô vẫn do m3a thêm;
   - DB dev đã có sẵn các bảng này nên revision không làm gì.
2. **`a3f5c1d9e2b7_m3a_foundation`:**
   - tạo `account_transactions` và backfill;
   - thêm `accounts.allow_negative`;
   - thêm các cột mới của `products`;
   - thêm `users.permissions`;
   - tạo `document_sequences`;
   - thêm ràng buộc duy nhất cho lô.
3. **`b8e2d4f6a1c3_m3b_import_receipts`:**
   - `suppliers`: thêm `deleted_at`, bỏ `is_deleted`;
   - **kiểm tra 4 bảng cũ** `purchase_orders`, `purchase_order_items`, `supplier_debts`, `supplier_debt_payments` **đều rỗng**. Có dữ liệu thì dừng migration với thông báo rõ, không tự xóa;
   - xóa 4 bảng cũ;
   - tạo `import_receipts`, `import_receipt_details`, `supplier_debts`, `supplier_debt_payments`.
4. **`f6961c88ecf6_m3c_reconcile_stock_ledger`** (thêm sau review, D-M3-10) — đối soát sổ kho cũ:
   - mỗi sản phẩm có `stock_quantity ≠ Σ stock_movements.quantity` được ghi **một** dòng bù: `ADJUST_IN` hoặc `ADJUST_OUT` theo dấu chênh lệch, `unit_cost = average_cost`, `balance_after = stock_quantity`, `occurred_at` muộn nhất của sản phẩm;
   - dòng bù không gắn lô, `ref_id` và `created_by` NULL, đánh dấu `ref_type = 'M3_STOCK_RECONCILE'` (bảng sổ kho không có cột ghi chú);
   - bỏ qua và in cảnh báo: sản phẩm `track_expiry` (dòng không gắn lô sẽ phá I-02, cần kiểm kê theo lô) và sản phẩm thiếu `store_id`;
   - DB rỗng hoặc đã khớp thì không làm gì. Trên DB dev đã ghi 25 dòng, I-01 lệch 0.
5. **Hàm `downgrade()`:**
   - m3c xóa đúng các dòng `M3_STOCK_RECONCILE` (không lô, không `ref_id`, không người tạo);
   - m3b, m3a xóa bảng và cột của M3 **kèm dữ liệu**, không kiểm tra bảng rỗng: hạ xuống dưới m3b/m3a là mất phiếu nhập, nợ NCC, sổ cái tiền;
   - `89f12a6b74f4` chỉ xóa bảng rỗng trong 11 bảng của nó; bảng còn dữ liệu (kèm bảng cha mà nó tham chiếu) được giữ lại và in cảnh báo.

> **Lưu ý `98820f0818ef`:** revision cũ `98820f0818ef_align_schema` thêm lại các cột mà `90aba5456ba2_initial_schema` đã tạo, nên trước đây `alembic upgrade head` trên **DB rỗng** dừng ở revision này (`DuplicateColumnError`, cột `gateway` của `bank_transactions`). Đã sửa (2026-10-10): mọi `add_column` / `drop_constraint` / `drop_column` trong revision này có kiểm tra `col_exists` / `fk_exists`. DB đã qua `98820f0818ef` (như DB dev) không chạy lại revision này nên không bị ảnh hưởng. Test opt-in `tests/test_migrations_fresh_db.py` (`RUN_MIGRATION_TESTS=1`) chạy cả chuỗi trên DB tạm: upgrade head hai lần, downgrade `ccfd1969b614`, upgrade head, rồi kiểm tra `create_all` không còn bảng nào phải tạo.

Kèm theo:
- Cập nhật model và relationship ở `store.py`, `user.py`, `product.py`, `account.py`, `models/__init__.py`, `app/db/__init__.py`; bỏ `PurchaseOrder*`.
- `dev.sh test` chạy `alembic upgrade head` trước `pytest`.

### 3.4. Bất biến phải giữ

| Mã | Nội dung | Cách đảm bảo trong M3 |
|---|---|---|
| I-01 | `products.stock_quantity` = Σ `stock_movements.quantity` của sản phẩm; `balance_after` đúng thứ tự | Mọi thay đổi tồn đi qua helper `post_stock_movement`; bỏ sửa tồn trực tiếp ở API sản phẩm; dữ liệu cũ lệch được m3c ghi dòng bù (mục 3.3) |
| I-02 | Với sản phẩm `track_expiry`: Σ `inventory_batches.quantity` = `stock_quantity` | Dòng nhập/hủy của hàng có hạn dùng luôn gắn `batch_id`; chặn bật **hoặc tắt** `track_expiry` khi tồn > 0; `update_product` khóa dòng sản phẩm trước khi kiểm tra (mục 4.8) |
| I-05 | `accounts.current_balance` = Σ `account_transactions.signed_amount` (**đã gồm dòng `OPENING`**); không âm trừ khi `allow_negative` | Mọi thay đổi số dư đi qua helper `post_account_transaction`; chặn tắt `allow_negative` khi số dư đang âm |
| I-07 | `remain_amount = total_amount − paid_amount` (CHECK). `suppliers.current_debt` = Σ `remain_amount` các khoản `UNPAID`/`PARTIAL`. `debt_amount = total_amount − paid_amount` (CHECK) | Cập nhật `current_debt` trong cùng giao dịch. Khoản `CANCELLED` giữ nguyên số liệu nhưng không được tính |
| I-13 | `stock_movements`, `account_transactions`, `audit_logs` chỉ ghi thêm | Hủy phiếu chỉ ghi dòng đối ứng, không sửa hay xóa dòng cũ |

---

## 4. Quy Tắc & Thuật Toán Nghiệp Vụ

### 4.1. Kiểm tra khi lập phiếu (trước khi ghi)
1. Người gọi có quyền `import.create`.
2. `id` bắt buộc (UUID). Nếu đã có phiếu cùng `id` thì xử lý theo quy tắc chống lặp (mục 4.6) và dừng.
3. **Nhà cung cấp:** thuộc cửa hàng và chưa xóa (nếu không: `NOT_FOUND`); đang `ACTIVE` (nếu không: `SUPPLIER_INACTIVE`).
4. **Các dòng hàng:** `lines` có từ 1 đến 200 dòng `[NHÁP]`. Với mỗi dòng:
   - Sản phẩm thuộc cửa hàng, chưa xóa, `product_type = GOODS`. Nếu không: `IMPORT_LINE_INVALID_PRODUCT` (kèm `details.line_no`).
   - `0 < quantity ≤ 1.000.000.000` (tối đa 3 chữ số thập phân), `0 ≤ unit_price ≤ 10.000.000.000.000` (10.000 tỷ). Sai thì báo lỗi schema `400 VALIDATION_FAILED`. Giới hạn ở `app/core/limits.py` (`MAX_QUANTITY`, `MAX_MONEY_VND`).
   - Tồn sau nhập của mỗi sản phẩm (cộng mọi dòng của nó) không vượt `MAX_STOCK_QUANTITY = 999.999.999.999.999,999` (giới hạn cột `NUMERIC(18,3)` của tồn, lô, `balance_after`). Nếu vượt: `400 VALIDATION_FAILED` kèm `details.product_id`.
   - **Sản phẩm `track_expiry = true`:**
     - Bắt buộc có `batch_code` và `expiry_date ≥ hôm nay` (giờ Việt Nam). Nếu không: `IMPORT_BATCH_REQUIRED`.
     - Mã lô đã tồn tại với hạn dùng khác, hoặc hai dòng trong phiếu cùng sản phẩm, cùng mã lô nhưng khác hạn: `IMPORT_BATCH_EXPIRY_MISMATCH`.
   - **Sản phẩm `track_expiry = false`:** máy chủ bỏ qua `batch_code`/`expiry_date` nếu được gửi lên (lưu NULL).
   - Một sản phẩm được phép xuất hiện ở nhiều dòng (ví dụ hai lô khác nhau).
5. **Thời điểm nhập (`import_time`):** mặc định là lúc lưu. Không được ở tương lai (cho lệch đồng hồ 5 phút) và không trước quá 30 ngày `[NHÁP]`. Sai thì `IMPORT_TIME_INVALID`.
6. **Tổng tiền:** tính `total_amount` theo mục 4.2. `amount` của một dòng hoặc `total_amount` vượt 10.000 tỷ (`MAX_MONEY_VND`): `400 VALIDATION_FAILED` (kèm `details.line_no` hoặc `details.total_amount`). `paid_amount` tối đa 10.000 tỷ (lỗi schema). `paid_amount > total_amount` thì `IMPORT_PAID_EXCEEDS_TOTAL`.
   - Các giới hạn được chặn trước khi ghi; vượt cột `BIGINT`/`NUMERIC` sẽ thành lỗi 500 của DB.
7. **Tài khoản chi khi `paid_amount > 0`:**
   - Bắt buộc có `account_id` (nếu không: `IMPORT_ACCOUNT_REQUIRED`).
   - Tài khoản thuộc cửa hàng (nếu không: `NOT_FOUND`) và đang `ACTIVE` (nếu không: `ACCOUNT_INACTIVE`).
   - `current_balance − paid_amount ≥ 0`, hoặc tài khoản có `allow_negative`. Nếu không: `ACCOUNT_BALANCE_INSUFFICIENT`. Số dư được kiểm **sau khi khóa dòng** tài khoản, bằng helper `ensure_balance_sufficient` (mục 4.9), và **trước** kiểm tra hạn trả nợ (bước 8), nên thiếu số dư luôn báo 422 dù `due_date` cũng sai.
   - Khi `paid_amount = 0` thì bỏ qua `account_id` (lưu NULL).
8. **Hạn trả nợ (`due_date`):** tùy chọn, chỉ có nghĩa khi còn nợ (bị bỏ qua khi trả đủ); không được trước ngày của `import_time` (nếu vi phạm: `400 VALIDATION_FAILED`).

### 4.2. Tính tiền
- `amount = round_half_up(quantity × unit_price)`, làm tròn về đồng. Tính bằng `Decimal`, không dùng float.
- `total_amount = Σ amount`.
- `debt_amount = total_amount − paid_amount`.

### 4.3. Giá vốn bình quân gia quyền di động (`BR-PRD-06`)
Áp theo thứ tự `line_no`. Nếu một sản phẩm có nhiều dòng, dòng sau dùng kết quả của dòng trước.

Với mỗi dòng, lấy tồn hiện tại $Q_{cũ}$ và giá vốn hiện tại $C_{cũ}$ của sản phẩm (đã khóa dòng):

1. Chụp `prev_average_cost = C_cũ` và `prev_purchase_price = product.purchase_price` vào dòng chi tiết.
2. Tính giá vốn mới:
$$C_{mới} = \begin{cases} \text{unit\_price} & \text{nếu } Q_{cũ} \le 0 \\ \operatorname{round}\left(\dfrac{Q_{cũ} \times C_{cũ} + \text{amount}}{Q_{cũ} + Q_{nhập}}\right) & \text{nếu } Q_{cũ} > 0 \end{cases}$$
3. Cập nhật sản phẩm: `stock_quantity += Q_nhập`, `average_cost = C_mới`, `purchase_price = unit_price`.
4. Ghi một dòng `StockMovement`:
   - `movement_type = IMPORT_IN`, `quantity = +Q_nhập`, `balance_after` = tồn mới;
   - `unit_cost = unit_price`, `batch_id` (nếu có);
   - `ref_type = 'IMPORT_RECEIPT'`, `ref_id = import_receipt.id`, `occurred_at` = lúc lưu + `line_no` micro giây (mỗi dòng một mốc tăng dần để `balance_after` có thứ tự rõ ràng khi một sản phẩm có nhiều dòng).

> Ví dụ: tồn 10, giá vốn 80.000. Nhập 10 × 100.000 thì giá vốn mới = (10 × 80.000 + 1.000.000) ÷ 20 = **90.000**.

### 4.4. Lô hạn dùng (chỉ cho `track_expiry = true`)
- Tìm lô theo `(store_id, product_id, batch_code)` (đã khóa dòng):
  - chưa có lô: tạo mới với `expiry_date` của dòng;
  - đã có lô cùng hạn: cộng dồn `quantity`;
  - đã có lô nhưng khác hạn: báo lỗi (mục 4.1).
- Lưu `batch_id` vào dòng chi tiết và dòng sổ kho.
- Lô về 0 vẫn được giữ, không xóa.

### 4.5. Trả ngay & ghi nợ
- **`paid_amount > 0`:**
  - `account.current_balance -= paid_amount`;
  - ghi `AccountTransaction` với `txn_type = IMPORT_PAYMENT`, `signed_amount = −paid_amount`, kèm `balance_after`, `ref_type = IMPORT_RECEIPT`, `ref_id = receipt.id`.
- **`debt_amount > 0`:**
  - tạo **đúng một** `SupplierDebt` với `total_amount = remain_amount = debt_amount`, `paid_amount = 0`, `status = UNPAID`, `due_date`;
  - `supplier.current_debt += debt_amount`.
- **`paid_amount = total_amount`:** không tạo khoản nợ.

### 4.6. Chống gửi trùng (SYSTEM_SPEC 4.7)
- **Cách tính `request_hash`:** SHA-256 của JSON đã chuẩn hóa, lấy từ request **đúng như máy khách gửi**. Không gồm các giá trị máy chủ tự điền như `import_time` mặc định. Các trường gồm:
  - `supplier_id`, `import_time`;
  - `lines` (giữ thứ tự, số lượng chuẩn hóa 3 chữ số thập phân);
  - `paid_amount`, `account_id`, `due_date`, `note`.
- **Khi đã có phiếu cùng `id`:**
  - trong cùng cửa hàng và cùng hash: trả **HTTP 200** với phiếu cũ, không ghi gì thêm;
  - trong cùng cửa hàng nhưng khác hash: `409 DUPLICATE_REQUEST`;
  - thuộc cửa hàng khác: `409 DUPLICATE_REQUEST`, không tiết lộ dữ liệu.
- **Hai request cùng `id` tới đồng thời:** request sau gặp lỗi trùng khóa chính khi `flush`. Rollback, đọc lại phiếu, rồi áp dụng quy tắc ở trên.
- **Lần tạo đầu tiên** trả **HTTP 201**.

### 4.7. Hủy phiếu nhập (`BR-PUR-04`, M3-R6, D-M3-03, D-M3-04)

**Điều kiện** (kiểm tra sau khi khóa dòng):
1. Người gọi có quyền `import.create`; `reason` bắt buộc (1–500 ký tự).
2. Phiếu thuộc cửa hàng (nếu không: `NOT_FOUND`) và đang `COMPLETED` (đã hủy rồi: `409 STATE_CONFLICT`).
3. Nếu phiếu có khoản nợ: `supplier_debts.paid_amount = 0`. Nếu không: `IMPORT_CANNOT_CANCEL` với `details.reason = DEBT_PAID`.
4. **Cách B:** không sản phẩm nào trên phiếu có dòng sổ kho xuất kể từ dòng `IMPORT_IN` của phiếu. Nếu có: `IMPORT_CANNOT_CANCEL` với `details.reason = STOCK_CONSUMED` và `details.product_ids`.
   ```sql
   SELECT DISTINCT sm.product_id
   FROM stock_movements sm
   JOIN stock_movements imp
     ON imp.product_id = sm.product_id
    AND imp.ref_type = 'IMPORT_RECEIPT' AND imp.ref_id = :receipt_id
    AND imp.movement_type = 'IMPORT_IN'
   WHERE sm.store_id = :store_id
     AND sm.quantity < 0
     AND sm.movement_type <> 'IMPORT_CANCEL_OUT'
     AND sm.occurred_at >= imp.occurred_at;
   ```
5. Nếu `paid_amount > 0`: tài khoản trả ngay chưa `CLOSED`. Nếu đã đóng: `IMPORT_CANNOT_CANCEL` với `details.reason = ACCOUNT_CLOSED`.

**Thực hiện** (một giao dịch, cùng thứ tự khóa như khi lập phiếu):
- **Với từng sản phẩm** (gộp các dòng cùng sản phẩm), đặt $Q_{in} = Σ$ `quantity`, $V_{in} = Σ$ `amount`, và lấy $Q_{now}$, $C_{now}$ hiện tại:
  - Ghi `IMPORT_CANCEL_OUT` cho **từng dòng**: `quantity = −quantity của dòng`, gắn `batch_id`, `unit_cost = unit_price`, `ref_type = IMPORT_RECEIPT`. Lô trừ đi số lượng tương ứng.
  - Tồn sau hủy: $Q_{sau} = Q_{now} − Q_{in}$.
  - **Giá vốn:**
    - $Q_{sau} > 0$: $C = \max\left(0, \operatorname{round}\left(\dfrac{Q_{now} \times C_{now} − V_{in}}{Q_{sau}}\right)\right)$
    - $Q_{sau} = 0$: $C$ = `prev_average_cost` của dòng đầu tiên (`line_no` nhỏ nhất) của sản phẩm đó, **sau khi lùi qua các phiếu nhập liền trước đã bị hủy** (xem ghi chú bên dưới).

    Nhờ cách B (không có xuất kho xen giữa), kết quả đúng bằng giá vốn khi chưa có phiếu, chỉ lệch ±1đ do làm tròn.
  - **Giá nhập gần nhất:** trả về `prev_purchase_price` của dòng đầu tiên (cũng lùi qua các phiếu liền trước đã bị hủy) **chỉ khi cả hai điều kiện đúng**:
    - `purchase_price` hiện tại đúng bằng `unit_price` của **dòng cuối** của sản phẩm trên phiếu này, tức chưa bị sửa tay sau phiếu (M2-R5);
    - sau phiếu này **không có** dòng `IMPORT_IN` nào của sản phẩm thuộc một phiếu khác đang `COMPLETED`.

    Ngược lại thì giữ nguyên giá hiện tại.
- **Ghi chú — lùi qua phiếu đã hủy:** ảnh chụp `prev_*` của phiếu có thể vẫn chứa ảnh hưởng của phiếu nhập liền trước mà sau đó đã bị hủy (ví dụ hủy PN1 trước rồi mới hủy PN2). Khi lấy ảnh chụp, đi ngược theo thứ tự ghi sổ qua các phiếu liền trước của cùng sản phẩm:
  - đặt mốc = thời điểm ghi sổ của ảnh chụp đang dùng, ban đầu là phiếu đang hủy;
  - phiếu **đã hủy** có `cancelled_at` **sau** mốc: lùi qua, lấy `prev_*` của nó, và mốc chuyển thành thời điểm ghi sổ của phiếu đó;
  - phiếu đã hủy **trước** mốc: bỏ qua, vì ảnh hưởng của nó không có trong ảnh chụp đang dùng;
  - dừng ở phiếu `COMPLETED` đầu tiên.

  Riêng giá nhập chỉ lùi tiếp khi giá đang giữ đúng bằng đơn giá của phiếu đã hủy, để không làm mất giá sửa tay xen giữa (M2-R5).
- **Truy vấn:** các phần đọc (phiếu nhập sau, ảnh chụp) gộp cho cả phiếu và chạy trước vòng ghi, khi đã giữ khóa dòng. Số truy vấn không phụ thuộc số sản phẩm. Ảnh chụp chỉ được tính khi tồn về 0 hoặc khi khôi phục giá nhập.
- **Tiền trả ngay** (`paid_amount > 0`): `current_balance += paid_amount`; ghi `AccountTransaction` với `txn_type = IMPORT_CANCEL_REFUND`, `signed_amount = +paid_amount`, `ref_type = IMPORT_RECEIPT`.
- **Khoản nợ** (nếu có): `status = CANCELLED` (giữ nguyên `total`/`paid`/`remain`); `supplier.current_debt -= remain_amount`.
- **Phiếu:** `status = CANCELLED`, ghi `cancelled_at`, `cancelled_by`, `cancel_reason`.
- **Nhật ký** `AuditLog`:
  - `function_module = IMPORT_RECEIPT`, `action_type = CANCEL`, `target_id` = id phiếu;
  - `changes_summary` ghi mã phiếu, lý do, số tiền hoàn, số nợ bị hủy.

> **Ví dụ 1:** chuột có tồn 10, giá vốn 80.000. Phiếu PN000001 nhập 10 × 100.000 đưa giá vốn lên 90.000. Hủy PN000001 khi chưa bán:
> - tồn về 10;
> - giá vốn = (20 × 90.000 − 1.000.000) ÷ 10 = **80.000**;
> - giá nhập gần nhất về giá trước phiếu.
>
> **Ví dụ 2:** tồn 0. PN000001 nhập 10 × 100.000, PN000002 nhập 10 × 120.000, giá vốn thành 110.000. Hủy PN000001:
> - tồn 10;
> - giá vốn = (20 × 110.000 − 1.000.000) ÷ 10 = **120.000**;
> - giá nhập gần nhất giữ 120.000, vì PN000002 vẫn còn hiệu lực.
>
> **Ví dụ 3 (lùi qua phiếu đã hủy):** PN0 nhập 10 × 80.000. PN1 nhập 10 × 100.000 rồi bị hủy (về 80.000). Bán hết, sửa tay giá nhập thành 100.000, rồi PN2 nhập 5 × 120.000. Hủy PN2:
> - tồn 0; giá vốn = `prev_average_cost` của PN2 = **80.000**;
> - giá nhập về **100.000** (giá sửa tay). PN1 bị bỏ qua khi lùi, vì đã hủy trước khi PN2 được ghi sổ.

### 4.8. Giao dịch & khóa dòng (SYSTEM_SPEC 4.8)
- **Không dùng `async with db.begin()`.** Session của request đã tự mở giao dịch từ lúc `get_current_user` chạy `SELECT`, nên gọi `begin()` sẽ ném `InvalidRequestError`. Service làm toàn bộ thao tác rồi `await db.commit()` một lần; gặp lỗi bất kỳ thì `await db.rollback()`, theo đúng pattern của các module hiện có.
- **Thứ tự khóa `SELECT … FOR UPDATE`** cố định cho cả lập và hủy phiếu, để tránh deadlock:
  1. `suppliers`
  2. `products` (sắp theo `id`)
  3. `inventory_batches` (sắp theo `product_id`, `batch_code`)
  4. `accounts`
  5. `supplier_debts`
- Kiểm tra số dư, tồn kho và nợ **sau khi** đã khóa dòng.
- Mã phiếu được cấp từ `document_sequences` **ngay trước khi insert phiếu**, để giữ khóa bộ đếm ngắn nhất.
- **Module có sẵn cũng khóa dòng trước khi kiểm tra:**
  - `PATCH`/`PUT /products/{id}` khóa đúng một dòng `products` (`FOR UPDATE`, `populate_existing`) trước khi kiểm tra tồn và sổ kho, nên đổi `track_expiry`/`product_type` không chen ngang được phiếu nhập đang ghi;
  - `PATCH /accounts/{id}` khóa dòng tài khoản trước khi kiểm tra `allow_negative`.

### 4.9. Helper ghi sổ dùng chung (`app/services/ledger.py`)
- `next_document_code(db, store_id, doc_type, prefix)`: cấp mã chứng từ (mục 3.1.C).
- `post_stock_movement(db, *, product, quantity, movement_type, unit_cost, ref_type, ref_id, user, batch=None)`:
  - cập nhật `stock_quantity` và `batch.quantity`;
  - ghi dòng sổ kho kèm `balance_after`;
  - chặn tồn hoặc lô bị âm.
- `ensure_balance_sufficient(account, signed_amount)`: bản duy nhất của quy tắc `BR-CASH-01` và lỗi `ACCOUNT_BALANCE_INSUFFICIENT` (`details`: `account_id`, `available`, `required`). Chứng từ gọi sớm để giữ thứ tự báo lỗi.
- `post_account_transaction(db, *, account, signed_amount, txn_type, ref_type, ref_id, user, note=None)`:
  - cập nhật `current_balance`;
  - chặn số dư âm khi `allow_negative = false` (gọi lại `ensure_balance_sufficient`);
  - ghi dòng sổ cái kèm `balance_after`.

M5, M7, M8 sẽ dùng lại các helper này.

```mermaid
sequenceDiagram
    autonumber
    actor U as Người lập phiếu (import.create)
    participant API as POST /import-receipts
    participant DB as PostgreSQL (1 giao dịch)

    U->>API: payload (id UUID, supplier_id, lines, paid_amount, account_id...)
    API->>DB: Tìm phiếu theo id (chống lặp 4.6)
    API->>DB: Khóa supplier → products → batches → account
    Note over API: Kiểm tra mục 4.1, tính tiền 4.2
    API->>DB: Cấp mã PN (document_sequences)
    API->>DB: Insert import_receipt
    loop Từng dòng theo line_no
        API->>DB: Lô (tạo/cộng dồn), giá vốn, tồn, StockMovement IMPORT_IN, detail (prev_*)
    end
    opt paid_amount > 0
        API->>DB: Trừ số dư + AccountTransaction IMPORT_PAYMENT
    end
    opt debt_amount > 0
        API->>DB: SupplierDebt UNPAID + supplier.current_debt
    end
    API->>DB: COMMIT
    API-->>U: 201 Created (hoặc 200 nếu gửi lại cùng nội dung)
```

---

## 5. Đặc Tả API

### 5.0. Quy ước chung
- **Đường dẫn và định dạng:**
  - Tiền tố `/api/v1`; JSON dùng `snake_case`; tham số query có alias `camelCase`.
  - Mọi phản hồi bọc trong khung `{success, data, message, error, requestId}` (SYSTEM_SPEC 4.3, D-M3-08). Cột Response ở mục 5.1–5.3 mô tả nội dung của `data`. `requestId` cũng được trả trong header `X-Request-ID`.
  - `data` của danh sách là `{items, total, limit, offset}`, phân trang bằng `limit` (≤ 200, mặc định 50) và `offset`.
- **Kiểu dữ liệu:**
  - Tiền là số nguyên VNĐ.
  - Số lượng là chuỗi 3 chữ số thập phân (`"10.000"`).
  - Thời điểm là ISO-8601 UTC; ngày là `YYYY-MM-DD`.
  - Bộ lọc `from`/`to` hiểu theo ngày giờ Việt Nam (`Asia/Ho_Chi_Minh`).
- **Lỗi:**
  - Lỗi nghiệp vụ (`AppError`) có dạng dưới đây, không còn trường `detail`:
    ```json
    {
      "success": false,
      "data": null,
      "message": "Không thể hủy phiếu nhập: hàng của phiếu đã được bán hoặc xuất kho.",
      "error": { "code": "IMPORT_CANNOT_CANCEL", "details": { "reason": "STOCK_CONSUMED", "product_ids": ["…"] } },
      "requestId": "…"
    }
    ```
  - Lỗi sai schema: HTTP 400, `error.code = VALIDATION_FAILED`, `error.details.fields[]` gồm `{field, location, message, type}`. Nếu chỉ một trường lỗi thì `message` = `"<field>: <thông báo>"`; thông báo từ validator riêng (đã nêu tên trường) được giữ nguyên.

### 5.1. Giai đoạn 0 — Thay đổi ở module có sẵn

| Method | Endpoint | Quyền | Thay đổi |
|---|---|---|---|
| `POST` | `/accounts` | ADMIN (như hiện tại) | Thêm `allow_negative?` (chỉ cho `BANK`). `initial_balance ≠ 0` thì ghi dòng `OPENING` |
| `PATCH` | `/accounts/{id}` | ADMIN | Thêm `allow_negative?` (chỉ cho `BANK`). Gửi `allow_negative = false` khi `current_balance < 0`: `409 STATE_CONFLICT` kèm `details.current_balance`, không lưu trường nào của request. Khóa dòng tài khoản trước khi kiểm tra |
| `POST` | `/accounts/{id}/adjust` | ADMIN | Ghi dòng `ADJUSTMENT` qua helper thay vì sửa thẳng số dư |
| `GET` | `/accounts/{id}/transactions` | ADMIN, MANAGER (chỉ xem) | **Mới:** `from`, `to`, `txnType`, `limit`, `offset`; trả các dòng sổ cái kèm `balance_after` |
| `PATCH` | `/users/{id}/permissions` | `user.manage` (thực tế chỉ ADMIN) | **Mới:** `{grant: [...], revoke: [...]}`; trả quyền hiệu lực. Ghi `AuditLog`. Chỉ nhận cờ trong `DELEGABLE_PERMISSIONS` (D-M3-09); cờ không tồn tại: `400` "Cờ quyền không hợp lệ: …"; cờ chưa hỗ trợ ủy quyền: `400` "Cờ quyền chưa hỗ trợ ủy quyền: …". Tự sửa quyền của chính mình hoặc sửa quyền một ADMIN: `409 STATE_CONFLICT` |
| `GET` | `/auth/me` | Đăng nhập | Thêm `permissions` (quyền hiệu lực, bỏ qua cờ không ủy quyền được đã lưu từ trước) |
| `POST` | `/products` | `product.write` | Bỏ `stock_quantity` (tồn luôn = 0). `cost_price` đổi thành `purchase_price` (giá tham khảo). Thêm `product_type` (mặc định `GOODS`) |
| `PATCH`/`PUT` | `/products/{id}` | `product.write` | Bỏ `stock_quantity`. Không sửa được `average_cost`. Đổi `product_type` khi đã có sổ kho: `PRODUCT_TYPE_LOCKED`. Bật `track_expiry` khi tồn > 0: `STATE_CONFLICT` (M2-R4). Tắt `track_expiry` khi tồn > 0: `409 STATE_CONFLICT` "Chỉ tắt theo dõi hạn sử dụng khi tồn kho bằng 0.", không lưu trường nào của request. Khóa dòng sản phẩm trước khi kiểm tra (mục 4.8) |
| `DELETE` / `POST` | `/products/{id}` / `/products/{id}/restore` | `product.write` | Trước đây `CurrentManagerOrAdmin` (như mọi endpoint ghi sản phẩm). STAFF được ủy quyền `product.write` gọi được. Thiếu quyền: `403 PERMISSION_DENIED` với `details.required = ["product.write"]` |
| `POST`/`PATCH`/`DELETE` | `/categories`, `/categories/{id}` | `product.write` | Như trên |
| `GET` | `/products...`, `/sync/catalog` | như hiện tại | Response có `average_cost`, `purchase_price`, `product_type`. STAFF bị che `average_cost`, `purchase_price` (về 0), kể cả ở `GET /sync/catalog` và ở response của tạo, sửa, khôi phục sản phẩm. Che theo **vai trò**, không theo cờ. `GET /products/{id}/batches` và `/stock-movements` vẫn chỉ ADMIN, MANAGER |

### 5.2. Nhà cung cấp `/suppliers`

| Method | Endpoint | Quyền | Request | Response |
|---|---|---|---|---|
| `GET` | `/suppliers` | `import.create` hoặc `debt.pay` | `q` (tên, SĐT), `status`, `hasDebt`, `limit`, `offset` | `{items: SupplierResponse[], total, limit, offset}`. Ẩn NCC đã xóa; sắp theo tên |
| `POST` | `/suppliers` | `import.create` | `name` (bắt buộc, 1–255), `phone?`, `email?`, `address?`, `note?` | `SupplierResponse` (HTTP 201) |
| `GET` | `/suppliers/{id}` | `import.create` hoặc `debt.pay` | — | `SupplierDetailResponse`: thông tin NCC, `current_debt`, 10 phiếu nhập gần nhất, các khoản nợ `UNPAID`/`PARTIAL` |
| `PATCH` | `/suppliers/{id}` | `import.create` | `name?`, `phone?`, `email?`, `address?`, `note?`, `status?` (`ACTIVE`/`INACTIVE`) | `SupplierResponse`. Chuyển `INACTIVE` được **cả khi còn nợ** (D-M3-01) |
| `DELETE` | `/suppliers/{id}` | `import.create` | — | HTTP 200, `data = null`, `message` "Xóa nhà cung cấp thành công."; xóa mềm. Bị chặn: `SUPPLIER_HAS_DEBT` (`current_debt > 0`), `SUPPLIER_HAS_RECEIPTS` (còn phiếu `COMPLETED`) |

- `SupplierResponse` gồm: `id`, `name`, `phone`, `email`, `address`, `note`, `status`, `current_debt`, `created_at`, `updated_at`.
- `email` dùng lại validator có sẵn. `phone` dùng validator riêng, lỏng hơn (8–15 chữ số, cho phép `+`, bỏ khoảng trắng/gạch/chấm/ngoặc), vì NCC hay dùng số bàn hoặc tổng đài; validator số di động của người dùng sẽ từ chối các số này.
- Đổi trạng thái và xóa mềm đều ghi `AuditLog`.
- Ô chọn NCC khi lập phiếu gọi `GET /suppliers?status=ACTIVE`.

### 5.3. Phiếu nhập kho `/import-receipts`

| Method | Endpoint | Quyền | Request | Response |
|---|---|---|---|---|
| `GET` | `/import-receipts` | `import.create` hoặc `debt.pay` | `supplierId`, `status`, `from`, `to` (theo `import_time`), `q` (mã phiếu), `limit`, `offset` | `{items: ImportReceiptResponse[], total, limit, offset}`, sắp `import_time` giảm dần |
| `GET` | `/import-receipts/{id}` | `import.create` hoặc `debt.pay` | — | `ImportReceiptDetailResponse` |
| `POST` | `/import-receipts` | `import.create` | Xem ví dụ bên dưới | HTTP 201 lần đầu; HTTP 200 khi gửi lại cùng nội dung |
| `POST` | `/import-receipts/{id}/cancel` | `import.create` | `{ "reason": "Nhập sai số lượng" }` | `ImportReceiptResponse` với `status = CANCELLED` |

**Request `POST /import-receipts`:**
```json
{
  "id": "0192f1a4-7c3e-7b2a-9d41-5e6f7a8b9c0d",
  "supplier_id": 12,
  "import_time": null,
  "lines": [
    { "product_id": "6f1c…", "quantity": "10.000", "unit_price": 100000 },
    { "product_id": "a83d…", "quantity": "30.000", "unit_price": 300000,
      "batch_code": "L01", "expiry_date": "2027-03-01" }
  ],
  "paid_amount": 4000000,
  "account_id": 3,
  "due_date": "2026-11-08",
  "note": "Hàng đợt 1 tháng 10"
}
```

Giới hạn giá trị (mục 4.1): `quantity` ≤ 1.000.000.000; `unit_price`, `paid_amount`, `amount` từng dòng và `total_amount` ≤ 10.000.000.000.000 (10.000 tỷ); tồn sau nhập không vượt giới hạn cột. Vượt thì `400 VALIDATION_FAILED`.

**Response `ImportReceiptResponse`** (nội dung của `data`):
```json
{
  "id": "0192f1a4-7c3e-7b2a-9d41-5e6f7a8b9c0d",
  "receipt_code": "PN000001",
  "supplier": { "id": 12, "name": "Công ty ABC" },
  "import_time": "2026-10-08T03:15:00Z",
  "total_amount": 10000000,
  "paid_amount": 4000000,
  "debt_amount": 6000000,
  "account_id": 3,
  "supplier_debt_id": "0192f1a4-8d10-7c55-b0a2-11aa22bb33cc",
  "status": "COMPLETED",
  "note": "Hàng đợt 1 tháng 10",
  "created_by": 7,
  "created_at": "2026-10-08T03:15:00Z",
  "cancelled_at": null,
  "cancelled_by": null,
  "cancel_reason": null
}
```

**`ImportReceiptDetailResponse`** thêm hai phần vào response trên:
- `lines[]`: `line_no`, `product_id`, `product_name`, `sku`, `unit`, `quantity`, `unit_price`, `amount`, `batch_id`, `batch_code`, `expiry_date`;
- `debt`: `id`, `total_amount`, `paid_amount`, `remain_amount`, `due_date`, `status`.

---

## 6. Danh Mục Mã Lỗi

| Mã lỗi | HTTP | Thông báo (tiếng Việt) | Khi nào |
|---|:---:|---|---|
| `PERMISSION_DENIED` | 403 | "Bạn không có quyền thực hiện thao tác này." | Thiếu cờ quyền (`require_permission`); `details.required` = các cờ cần, có một cờ là đủ. Áp dụng cả cho endpoint ghi sản phẩm/danh mục (`product.write`) |
| `NOT_FOUND` | 404 | "Không tìm thấy dữ liệu." | NCC, phiếu hoặc tài khoản không tồn tại hay thuộc cửa hàng khác (không phân biệt hai trường hợp) |
| `STATE_CONFLICT` | 409 | Theo trường hợp: "Phiếu nhập đã bị hủy trước đó." / "Chỉ bật theo dõi hạn sử dụng khi tồn kho bằng 0." / "Chỉ tắt theo dõi hạn sử dụng khi tồn kho bằng 0." / "Không thể tự thay đổi quyền của chính tài khoản mình đang sử dụng." / "Chủ cửa hàng (ADMIN) luôn có toàn quyền, không cần ủy quyền." / "Không thể tắt cho phép âm khi số dư tài khoản đang âm." | Hủy phiếu đã `CANCELLED`; bật hoặc tắt `track_expiry` khi còn tồn; tự sửa quyền của mình; sửa quyền ADMIN; tắt `allow_negative` khi số dư âm (`details.current_balance`) |
| `PRODUCT_TYPE_LOCKED` | 409 | "Không thể đổi loại sản phẩm đã phát sinh sổ kho." | Đổi `product_type` khi đã có `StockMovement` |
| `DUPLICATE_REQUEST` | 409 | "Mã chứng từ này đã được dùng với nội dung khác." | Cùng `id` khác nội dung, hoặc `id` thuộc cửa hàng khác |
| `SUPPLIER_HAS_DEBT` | 422 | "Không thể xóa nhà cung cấp khi còn công nợ." | `DELETE` khi `current_debt > 0` |
| `SUPPLIER_HAS_RECEIPTS` | 422 | "Nhà cung cấp đã có phiếu nhập, hãy chuyển sang Ngừng hợp tác thay vì xóa." | `DELETE` khi còn phiếu `COMPLETED` |
| `SUPPLIER_INACTIVE` | 422 | "Nhà cung cấp đang ngừng hợp tác." | Lập phiếu với NCC `INACTIVE` |
| `IMPORT_LINE_INVALID_PRODUCT` | 422 | "Sản phẩm trong phiếu nhập không hợp lệ (không tồn tại, đã xóa hoặc không phải hàng hóa)." | `details.line_no`, `details.product_id` |
| `IMPORT_BATCH_REQUIRED` | 422 | "Sản phẩm có hạn dùng phải nhập số lô và hạn dùng hợp lệ." | Thiếu lô/hạn, hoặc hạn ở quá khứ |
| `IMPORT_BATCH_EXPIRY_MISMATCH` | 422 | "Số lô đã tồn tại với hạn dùng khác." | Cùng mã lô nhưng khác hạn |
| `IMPORT_TIME_INVALID` | 422 | "Thời điểm nhập không được ở tương lai hoặc trước quá 30 ngày." | Vi phạm M3-R5 |
| `IMPORT_PAID_EXCEEDS_TOTAL` | 422 | "Số tiền trả ngay không được lớn hơn tổng giá trị phiếu nhập." | `paid_amount > total_amount` |
| `IMPORT_ACCOUNT_REQUIRED` | 422 | "Cần chọn tài khoản chi khi trả tiền ngay." | `paid_amount > 0` mà không có `account_id` |
| `VALIDATION_FAILED` | 400 | "Hạn trả nợ không được trước ngày nhập hàng." / "Chỉ tài khoản ngân hàng (BANK) được phép âm số dư." | `due_date` trước ngày nhập; bật `allow_negative` cho tài khoản không phải `BANK` |
| `VALIDATION_FAILED` | 400 | "Thành tiền của dòng hàng vượt quá giới hạn cho phép." / "Tổng giá trị phiếu nhập vượt quá giới hạn cho phép." / "Tồn kho của sản phẩm … sau khi nhập vượt quá giới hạn cho phép." | Vượt giới hạn giá trị (mục 4.1). `details`: `fields` + `line_no`, `max_amount` / `fields` + `total_amount`, `max_amount` / `fields` + `product_id`, `max_quantity` |
| `VALIDATION_FAILED` | 400 | "Cờ quyền không hợp lệ: …" / "Cờ quyền chưa hỗ trợ ủy quyền: …" | `PATCH /users/{id}/permissions` với cờ không tồn tại hoặc ngoài `DELEGABLE_PERMISSIONS` |
| `ACCOUNT_INACTIVE` | 422 | "Tài khoản chi đang ngừng hoạt động hoặc đã đóng." | Tài khoản không `ACTIVE` |
| `ACCOUNT_BALANCE_INSUFFICIENT` | 422 | "Tài khoản chi không đủ số dư để thanh toán." | Số dư sau khi trừ < 0 và `allow_negative = false` |
| `IMPORT_CANNOT_CANCEL` | 422 | "Không thể hủy phiếu nhập." | `details.reason`: `DEBT_PAID`, `STOCK_CONSUMED`, `ACCOUNT_CLOSED` |

- **Mọi** lỗi sai schema (Pydantic) đều trả `400 VALIDATION_FAILED`, không chỉ các trường hợp liệt kê ở trên. Khi đó `error.details.fields[]` có dạng `{field, location, message, type}` (mục 5.0); vượt giới hạn trong schema báo "Giá trị quá lớn.".
- `VALIDATION_FAILED` do service tự ném (hạn trả nợ, `allow_negative`, giới hạn giá trị) có `details.fields` là danh sách đường dẫn trường dạng chuỗi, ví dụ `["due_date"]`, `["lines.0.quantity", "lines.0.unit_price"]`.

---

## 7. Cấu Trúc Mã Nguồn

```text
backend/
├── app/core/exceptions.py                 # có sẵn (commit 9e9ff21): AppException,
│                                          #   register_exception_handlers, RequestIdMiddleware
├── app/core/responses.py                  # có sẵn (commit 9e9ff21): ok, fail, ApiResponse
├── app/core/errors.py                     # AppError + not_found()                             (G0)
├── app/core/permissions.py                # quyền mặc định theo vai trò, DELEGABLE_PERMISSIONS,
│                                          #   tính quyền hiệu lực                              (G0)
├── app/core/limits.py                     # MAX_MONEY_VND, MAX_QUANTITY, MAX_STOCK_QUANTITY
├── app/dependencies/auth.py               # + require_permission(*flags)                       (G0)
├── app/services/ledger.py                 # next_document_code, post_stock_movement,
│                                          #   ensure_balance_sufficient,
│                                          #   post_account_transaction                         (G1)
├── app/db/models/account.py               # + AccountTransaction, allow_negative               (G0)
├── app/db/models/product.py               # average_cost, purchase_price, product_type,
│                                          #   UniqueConstraint lô                              (G0)
├── app/db/models/user.py                  # + permissions                                      (G0)
├── app/db/models/sequence.py              # DocumentSequence                                   (G0)
├── app/db/models/inventory.py             # Supplier, ImportReceipt, ImportReceiptDetail
│                                          #   (bỏ PurchaseOrder*)                              (G1)
├── app/db/models/debt.py                  # SupplierDebt, SupplierDebtPayment (UUID)           (G1)
├── app/modules/accounts/…                 # OPENING/ADJUSTMENT, allow_negative, GET transactions (G0)
├── app/modules/users/…                    # PATCH /users/{id}/permissions                      (G0)
├── app/modules/auth/…                     # /auth/me trả permissions                           (G0)
├── app/modules/products/…                 # bỏ tồn ban đầu/sửa tồn, đổi trường giá,
│                                          #   product.write, chặn bật/tắt track_expiry         (G0)
├── app/modules/suppliers/{controller,schemas,service}.py                                      (G2)
├── app/modules/import_receipts/{controller,schemas,service}.py                                (G2)
├── app/server.py                          # mount router suppliers, import-receipts (handler dùng chung,
│                                          #   không đăng ký riêng)
├── app/db/seeders/seed_data.py            # đổi cost_price → purchase_price/average_cost
├── migrations/versions/98820f0818ef_align_schema.py   # (cũ) thêm kiểm tra cột để chạy được từ DB rỗng
├── migrations/versions/89f12a6b74f4_baseline_create_all_tables.py
├── migrations/versions/a3f5c1d9e2b7_m3a_foundation.py
├── migrations/versions/b8e2d4f6a1c3_m3b_import_receipts.py
├── migrations/versions/f6961c88ecf6_m3c_reconcile_stock_ledger.py
└── tests/
    ├── helpers.py                         # tạo cửa hàng/sản phẩm/tài khoản, assert_invariants,
    │                                      #   ghi SALE_OUT giả lập, ghi trả nợ giả lập
    ├── accounts/test_account_ledger.py
    ├── users/test_permissions.py
    ├── products/test_product_guards.py    # che giá vốn ở sync, track_expiry, khóa dòng, product.write
    ├── suppliers/test_suppliers.py
    ├── import_receipts/test_import_receipts.py
    ├── import_receipts/test_cancel_import_receipt.py
    └── test_migrations_fresh_db.py        # opt-in RUN_MIGRATION_TESTS=1: chuỗi migration trên DB tạm
dev.sh                                     # test: alembic upgrade head trước pytest
```

---

## 8. Lộ Trình Triển Khai

```mermaid
gantt
    title TIẾN ĐỘ TRIỂN KHAI MODULE M3 [NHÁP]
    dateFormat  YYYY-MM-DD
    section Giai đoạn 0: Phần nền
    Mã lỗi AppError + cờ quyền                       :g0a, 2026-10-08, 1d
    Sổ cái tiền + sửa module accounts                :g0b, after g0a, 1d
    Trường giá vốn sản phẩm + sửa API, test, seed M2 :g0c, after g0b, 1d
    section Giai đoạn 1: Dữ liệu
    Model + 2 migration + helper ghi sổ              :g1, after g0c, 2d
    section Giai đoạn 2: Nghiệp vụ
    Nhà cung cấp                                     :g2a, after g1, 1d
    Lập phiếu nhập                                   :g2b, after g2a, 2d
    Hủy phiếu nhập                                   :g2c, after g2b, 1d
    section Giai đoạn 3: Kiểm thử
    Bộ test M3 + kiểm tra bất biến                   :g3, after g2c, 2d
```

### Bước 1 — Mã lỗi & cờ quyền (G0)
- Tạo `AppError` (lớp con của `AppException`). Không cần đăng ký handler: `register_exception_handlers` có sẵn đã trả envelope.
- Tạo `permissions.py`, `require_permission(*flags)` (thiếu quyền thì `AppError("PERMISSION_DENIED", "Bạn không có quyền thực hiện thao tác này.", 403, {"required": [...]})`), `PATCH /users/{id}/permissions` (chỉ cờ trong `DELEGABLE_PERMISSIONS`), và trả quyền hiệu lực ở `/auth/me`.
- **Xong khi:** `tests/users/test_permissions.py` pass (gồm TC-M3-25..27); test cũ của auth/users vẫn pass.

### Bước 2 — Sổ cái tiền (G0)
- Thêm model `AccountTransaction` và helper `post_account_transaction`.
- `create_account` ghi dòng `OPENING`; `adjust_balance` ghi dòng `ADJUSTMENT`.
- Thêm `allow_negative` và `GET /accounts/{id}/transactions`.
- **Xong khi:** I-05 đúng trên mọi tài khoản test; `tests/accounts` pass (gồm TC-M3-28).

### Bước 3 — Sản phẩm (G0)
- Đổi tên trường giá, thêm `product_type`; bỏ `stock_quantity` khỏi `ProductCreate`/`ProductUpdate`.
- Thêm `PRODUCT_TYPE_LOCKED` và chặn bật hoặc tắt `track_expiry` khi còn tồn (khóa dòng sản phẩm trước khi kiểm tra).
- Chuyển endpoint ghi sản phẩm/danh mục sang `require_permission("product.write")`; che giá vốn với STAFF ở mọi response sản phẩm, kể cả `/sync/catalog`.
- Sửa `test_products.py`, `test_orders.py`, `seed_data.py`. Test sổ kho của M2 chuyển sang tạo tồn bằng phiếu nhập (sau Bước 6) hoặc bằng helper ghi sổ kho.
- **Xong khi:** test M2 pass với API mới; `tests/products/test_product_guards.py` pass (TC-M3-29..32).

### Bước 4 — Model, migration, helper (G1)
- Viết model mới, các migration (mục 3.3: nền `89f12a6b74f4`, m3a, m3b, m3c) và `app/services/ledger.py`.
- **Xong khi:**
  - `alembic upgrade head` chạy được hai lần liên tiếp (idempotent) trên DB dev; `alembic heads` chỉ có `f6961c88ecf6`;
  - `alembic downgrade` về `ccfd1969b614` rồi upgrade lại chạy được trên DB rỗng (`RUN_MIGRATION_TESTS=1 pytest tests/test_migrations_fresh_db.py`, xem lưu ý ở mục 3.3);
  - sau `upgrade head`, I-01 không còn sản phẩm lệch (trừ hàng `track_expiry` bị m3c bỏ qua).

### Bước 5 — Nhà cung cấp (G2)
- Làm schemas, service, controller theo mục 5.2 và D-M3-01.
- **Xong khi:** các test NCC (TC-M3-04..07) pass.

### Bước 6 — Lập phiếu nhập (G2)
- Làm theo mục 4.1 → 4.6 và 4.8.
- **Xong khi:** TC-M3-08..17, TC-M3-33..34 pass.

### Bước 7 — Hủy phiếu nhập (G2)
- Làm theo mục 4.7.
- **Xong khi:** TC-M3-18..22, TC-M3-35..37 pass.

### Bước 8 — Hoàn thiện bộ test (G3)
- Viết `assert_invariants(store_id)` và gọi ở cuối mọi test nghiệp vụ.
- Bổ sung test phân quyền và cách ly dữ liệu.
- **Xong khi:** toàn bộ `make test` pass.

---

## 9. Tiêu Chuẩn Nghiệm Thu & Bộ Test Case

Mỗi test tạo một cửa hàng riêng (đăng ký ADMIN mới), nên dữ liệu không lẫn với test khác.

### 9.1. Giai đoạn 0
| Mã | Kịch bản | Kỳ vọng |
|---|---|---|
| TC-M3-01 | Tạo tài khoản tiền mặt `initial_balance = 5.000.000`, sau đó điều chỉnh lên 6.000.000 | Có 1 dòng `OPENING` +5.000.000 và 1 dòng `ADJUSTMENT` +1.000.000; `current_balance` = Σ `signed_amount` = 6.000.000 |
| TC-M3-02 | Cờ quyền | STAFF mặc định gọi `POST /suppliers` bị `403 PERMISSION_DENIED`. ADMIN cấp `import.create` thì STAFF gọi được. Thu hồi `import.create` của MANAGER thì MANAGER bị 403 |
| TC-M3-03 | Sản phẩm sau G0 | `POST /products` luôn cho tồn 0 (trường `stock_quantity` gửi lên bị bỏ qua); `PATCH` không sửa được tồn hay `average_cost`; response có `average_cost`, `purchase_price`, `product_type` |

### 9.2. Nhà cung cấp
| Mã | Kịch bản | Kỳ vọng |
|---|---|---|
| TC-M3-04 | Tạo 2 NCC trùng SĐT trong cùng cửa hàng | Cả hai tạo thành công (SĐT không bắt buộc duy nhất) |
| TC-M3-05 | NCC đang nợ 6.000.000, `PATCH status = INACTIVE` | Thành công. NCC không còn trong `GET /suppliers?status=ACTIVE`. Lập phiếu với NCC này bị `SUPPLIER_INACTIVE`. `current_debt` vẫn là 6.000.000 |
| TC-M3-06 | Xóa mềm NCC | Còn nợ: `SUPPLIER_HAS_DEBT`. Hết nợ nhưng còn phiếu `COMPLETED`: `SUPPLIER_HAS_RECEIPTS`. NCC mới chưa giao dịch: HTTP 200 (`data = null`) và không còn trong danh sách |
| TC-M3-07 | Cách ly dữ liệu | Truy cập NCC hoặc phiếu của cửa hàng khác: `404 NOT_FOUND` |

### 9.3. Lập phiếu nhập
| Mã | Kịch bản | Kỳ vọng |
|---|---|---|
| TC-M3-08 | Nhập 10 Redbull × 10.000, trả đủ 100.000 từ két | Tồn +10; két −100.000; 1 dòng `IMPORT_IN`; 1 dòng `IMPORT_PAYMENT`; không có `SupplierDebt`; mã phiếu `PN000001` |
| TC-M3-09 | Tổng 10.000.000, trả ngay 4.000.000 từ két (két có 5.000.000) | Két còn 1.000.000; `debt_amount = 6.000.000`; đúng 1 `SupplierDebt` `UNPAID`, `remain_amount = 6.000.000`; `Supplier.current_debt` tăng 6.000.000 |
| TC-M3-10 | Tồn 10, giá vốn 80.000 (tạo bằng phiếu nhập trước). Nhập 10 × 100.000 | `average_cost = 90.000`; `purchase_price = 100.000`; `StockMovement.unit_cost = 100.000` |
| TC-M3-11 | Tồn 0. Một phiếu có 2 dòng cùng sản phẩm: 5 × 100.000 rồi 5 × 120.000 | Sau dòng 1: 100.000; sau dòng 2: (5 × 100.000 + 600.000) ÷ 10 = 110.000; `prev_*` chụp đúng cho từng dòng |
| TC-M3-12 | Hàng có hạn dùng | Thiếu `batch_code` hoặc hạn ở quá khứ: `IMPORT_BATCH_REQUIRED`. `L01` hạn 2027-03-01 tạo lô mới. Phiếu sau cùng `L01` cùng hạn thì cộng dồn. `L01` khác hạn: `IMPORT_BATCH_EXPIRY_MISMATCH`. Σ lô = tồn (I-02) |
| TC-M3-13 | Dòng là sản phẩm `SERVICE` hoặc `COMBO` | `IMPORT_LINE_INVALID_PRODUCT` kèm `details.line_no` |
| TC-M3-14 | Ràng buộc tiền | `paid > total`: `IMPORT_PAID_EXCEEDS_TOTAL`. `paid > 0` không có `account_id`: `IMPORT_ACCOUNT_REQUIRED`. Két có 2.000.000 mà trả 10.000.000: `ACCOUNT_BALANCE_INSUFFICIENT` và **tồn, két, nợ không đổi** (rollback). Tài khoản `BANK` có `allow_negative` thì cho phép, số dư âm. Thiếu số dư kèm `due_date` ở quá khứ: vẫn `422 ACCOUNT_BALANCE_INSUFFICIENT` (lỗi số dư đứng trước) |
| TC-M3-15 | `import_time` | Ở tương lai hoặc lùi quá 30 ngày: `IMPORT_TIME_INVALID`. Lùi 3 ngày thì được, và `StockMovement.occurred_at` = lúc lưu |
| TC-M3-16 | Chống gửi trùng | Gửi 2 lần cùng `id` và nội dung: lần 1 trả 201, lần 2 trả 200 với cùng `receipt_code`, tồn chỉ tăng một lần. Cùng `id` khác `paid_amount`: `409 DUPLICATE_REQUEST` |
| TC-M3-17 | Gửi đồng thời 2 phiếu khác `id` (`asyncio.gather`) | Mã `PN000001` và `PN000002` không trùng; tồn tăng đủ cả hai phiếu |

### 9.4. Hủy phiếu nhập
| Mã | Kịch bản | Kỳ vọng |
|---|---|---|
| TC-M3-18 | Hủy phiếu ở Ví dụ 1 mục 4.7 (chưa bán, chưa trả nợ) | Tồn, giá vốn (80.000), giá nhập, lô, két, `Supplier.current_debt` đều về như trước phiếu. Có `IMPORT_CANCEL_OUT`, `IMPORT_CANCEL_REFUND`, `AuditLog`; `SupplierDebt.status = CANCELLED` |
| TC-M3-19 | Hủy phiếu khi đã có phiếu nhập sau (Ví dụ 2 mục 4.7) | Tồn 10; `average_cost = 120.000`; `purchase_price` giữ 120.000 |
| TC-M3-20 | Nhập 10, ghi `SALE_OUT` −2 (helper test), nhập thêm 5 (tồn 13 ≥ 10), rồi hủy phiếu đầu | `422 IMPORT_CANNOT_CANCEL`, `reason = STOCK_CONSUMED` |
| TC-M3-21 | Khoản nợ đã trả một phần (ghi trực tiếp `paid_amount` qua helper test, vì M7 chưa có) | `422 IMPORT_CANNOT_CANCEL`, `reason = DEBT_PAID` |
| TC-M3-22 | Hủy hai lần; hủy không có `reason` | Lần 2: `409 STATE_CONFLICT`. Thiếu `reason` (hoặc chỉ có khoảng trắng): `400 VALIDATION_FAILED` |

### 9.5. Phân quyền & bất biến
| Mã | Kịch bản | Kỳ vọng |
|---|---|---|
| TC-M3-23 | STAFF mặc định gọi `POST /import-receipts` | `403 PERMISSION_DENIED`. Sau khi được cấp `import.create` thì tạo được (201). Người chỉ có `debt.pay` xem được danh sách phiếu nhưng không tạo được |
| TC-M3-24 | `assert_invariants(store_id)` sau mỗi test nghiệp vụ | I-01, I-02, I-05, I-07 đúng trên toàn cửa hàng |

### 9.6. Bổ sung sau rà soát (bản 2.1)
| Mã | Kịch bản | Kỳ vọng | Test |
|---|---|---|---|
| TC-M3-25 | Ủy quyền cờ ngoài danh sách: grant `user.manage`, `account.manage`, `report.view`; revoke `sale.create`; cờ không tồn tại | `400 VALIDATION_FAILED` "Cờ quyền chưa hỗ trợ ủy quyền: …"; cờ không tồn tại giữ thông báo "Cờ quyền không hợp lệ: …". Grant `product.write` + `debt.pay`: 200, có trong quyền hiệu lực | `users/test_permissions.py::test_only_delegable_flags_are_accepted` |
| TC-M3-26 | ADMIN tự sửa quyền của mình; sửa quyền một ADMIN khác cùng cửa hàng | Cả hai `409 STATE_CONFLICT` (thông báo tự sửa quyền / ADMIN luôn có toàn quyền) | `test_cannot_edit_own_permissions`, `test_other_admin_cannot_receive_delegation` |
| TC-M3-27 | Giá trị cũ đã lưu: MANAGER có grant `user.manage` + `import.create`; STAFF có revoke `sale.create` | `/auth/me` của MANAGER có `import.create`, không có `user.manage`; MANAGER đó gọi `PATCH /users/{id}/permissions` bị `403 PERMISSION_DENIED`. STAFF vẫn giữ `sale.create` | `test_legacy_stored_non_delegable_flags_are_ignored` |
| TC-M3-28 | Tài khoản `BANK` có `allow_negative`, số dư âm 50.000 (do phiếu nhập trả từ tài khoản này). `PATCH {name, allow_negative: false}` | `409 STATE_CONFLICT`, `details.current_balance = -50000`; tên, cờ, số dư không đổi. Bật lại `true` hoặc chỉ đổi tên: 200. Tài khoản không âm tắt được: 200 | `accounts/test_account_ledger.py::test_cannot_disable_allow_negative_while_balance_is_negative` |
| TC-M3-29 | STAFF gọi `GET /sync/catalog` | Mọi sản phẩm có `purchase_price = 0`, `average_cost = 0`; ADMIN thấy giá thật | `products/test_product_guards.py::test_catalog_sync_masks_costs_for_staff` |
| TC-M3-30 | Hàng `track_expiry` tồn 10, `PATCH track_expiry = false` (kèm tên, giá) | `409 STATE_CONFLICT`; tên, giá, `track_expiry`, `updated_at` không đổi. Tồn 0 thì tắt/bật được; chặn bật khi còn tồn vẫn đúng | `test_track_expiry_toggle_requires_zero_stock` |
| TC-M3-31 | Một giao dịch khác đang giữ khóa dòng sản phẩm và ghi 5 đơn vị tồn chưa commit; `PATCH track_expiry = true` | PATCH phải chờ khóa (kiểm qua `pg_locks`), sau commit nhận `409 STATE_CONFLICT`, không bật hạn dùng trên tồn không lô | `test_update_product_waits_for_concurrent_stock_posting` |
| TC-M3-32 | `product.write` theo ủy quyền | STAFF mặc định: 403 khi tạo sản phẩm/danh mục. Được cấp: tạo (201, giá vốn bị che), PATCH, PUT, xóa, khôi phục sản phẩm; tạo, sửa, xóa danh mục. Vẫn 403 ở batches, stock-movements. MANAGER bị thu hồi `product.write`: 403 | `test_product_write_follows_delegation` |
| TC-M3-33 | Giới hạn giá trị phiếu nhập | `unit_price` = 10.000 tỷ + 1, `10^20`; `quantity` = 1 tỷ + 1; `paid_amount` = 10.000 tỷ + 1: `400 VALIDATION_FAILED` đúng trường. Thành tiền dòng hoặc tổng vượt 10.000 tỷ: 400 kèm `line_no` / `total_amount`. Không ghi gì. Đúng bằng 10.000 tỷ: thành công | `import_receipts/test_import_receipts.py::test_value_limits` |
| TC-M3-34 | Tồn gần giới hạn `NUMERIC(18,3)`, phiếu hai dòng vượt 0,001 | `400 VALIDATION_FAILED`, `details.fields` gồm cả hai dòng của sản phẩm, không ghi gì. Nhập vừa đúng giới hạn: thành công | `test_stock_cannot_exceed_column_range` |
| TC-M3-35 | Sửa tay giá nhập (110.000) sau phiếu rồi hủy phiếu | Giữ 110.000; tồn, giá vốn về 0. Sản phẩm đối chứng (hai dòng 50.000, 60.000, có tồn trước) vẫn về (10, 40.000, 40.000) | `import_receipts/test_cancel_import_receipt.py::test_cancel_keeps_purchase_price_edited_after_receipt` |
| TC-M3-36 | Lùi qua phiếu đã hủy: Ví dụ 3 mục 4.7; ba phiếu e1, e2, X hủy theo ba thứ tự xen kẽ | Ví dụ 3: (0, 80.000, 100.000). Ba thứ tự: hủy hết đều về (0, 0, 0) | `test_cancel_walk_back_ignores_receipts_cancelled_before`, `test_cancel_chain_of_three_mixed_order` (3 tham số) |
| TC-M3-37 | Đếm truy vấn SQL khi lập và hủy phiếu 1 sản phẩm và 5 sản phẩm | Lập phiếu: 0 `SELECT` trên `import_receipt_details`; hủy: đúng 1. Số `SELECT` theo bảng khi hủy như nhau giữa 1 và 5 sản phẩm | `test_cancel_query_count_does_not_grow_with_products` |

**Đối chiếu với nghiệm thu của roadmap 6.3 mục 10:**

| Roadmap AC | Test tương ứng |
|---|---|
| AC1 | TC-M3-09 |
| AC2 | TC-M3-10 |
| AC3 | TC-M3-12 |
| AC4 | TC-M3-14 |
| AC5 | TC-M3-18, TC-M3-21 |
| AC6 | TC-M3-16 |
| AC7 | TC-M3-23 |

---

## 10. Rủi Ro & Lưu Ý

| Rủi ro | Cách xử lý |
|---|---|
| Đổi `cost_price` → `average_cost`/`purchase_price` phá API và test M2 hiện có, cùng seed data; frontend Kotlin có thể đang đọc `cost_price` | Sửa cùng lúc ở Bước 3; báo cho phía frontend tên trường mới |
| Xóa bảng `purchase_orders`... làm mất dữ liệu | Migration tự kiểm tra bảng rỗng, có dữ liệu thì dừng |
| Test dùng chung DB dev; `create_all` không sửa bảng cũ | `dev.sh test` chạy `alembic upgrade head` trước; mỗi test dùng cửa hàng riêng |
| Cách B chặt: hàng bán nhanh gần như chỉ hủy được ngay sau khi nhập | Đúng chủ đích. App hiển thị gợi ý: sai sót sau khi đã bán thì dùng kiểm kê (M8) |
| So sánh thứ tự theo `occurred_at` trong điều kiện cách B | Lập và hủy phiếu đều khóa dòng sản phẩm, nên thứ tự ghi sổ của cùng sản phẩm luôn nhất quán; dùng `>=` để thiên về chặn |
| M7 cần sổ nợ và sổ cái tiền | M7 dùng lại `supplier_debt_payments` (UUID) và `post_account_transaction` |
| Dữ liệu cũ lệch I-01, do code trước M3 sửa thẳng tồn | m3c ghi dòng bù `M3_STOCK_RECONCILE` (DB dev: 25 dòng). Hàng `track_expiry` lệch bị bỏ qua và in cảnh báo, cần kiểm kê theo lô thủ công (M8) |
| DB rỗng (máy mới, CI, docker volume mới) không migrate được, nên `entrypoint.sh` không khởi động uvicorn và `dev.sh test` dừng | Revision nền `89f12a6b74f4` và `98820f0818ef` có kiểm tra cột (mục 3.3). Test opt-in `tests/test_migrations_fresh_db.py` (`RUN_MIGRATION_TESTS=1`) chạy chuỗi migration trên DB tạm; nên thêm vào CI |
| Hạ cấp migration làm mất dữ liệu | Dưới m3b/m3a: mất phiếu nhập, nợ NCC, sổ cái tiền (không kiểm tra bảng rỗng). Dưới nền `89f12a6b74f4`: chỉ xóa bảng rỗng trong 11 bảng trước đây do `create_all` tạo; bảng còn dữ liệu được giữ lại kèm cảnh báo |
| STAFF được ủy quyền `product.write` gửi được `purchase_price` nhưng response luôn che về 0 | Đúng quy tắc che theo vai trò. Chờ chủ sản phẩm quyết định có chặn trường này với STAFF hay không |
| Giá trị quá lớn làm DB báo lỗi 500 | Phiếu nhập đã có giới hạn (`app/core/limits.py`). Tiền ở sản phẩm, tài khoản và trường ID (`supplier_id`, `account_id`, query `supplierId`) chưa có giới hạn, giá trị ≥ 2^63 vẫn ra 500 |

---

## 11. Cần Đồng Bộ Lại Vào Spec

| Tài liệu | Mục | Nội dung cần sửa |
|---|---|---|
| DATABASE_SPECIFICATION | enum `debt_status` | Thêm `CANCELLED`. I-07 tính Σ `remainAmount` của các khoản `UNPAID`/`PARTIAL` |
| DATABASE_SPECIFICATION | enum `account_txn_type` | Thêm `IMPORT_CANCEL_REFUND` |
| DATABASE_SPECIFICATION | I-05 | Làm rõ `currentBalance = Σ signedAmount` (đã gồm dòng `OPENING`), tránh cộng `openingBalance` hai lần |
| DATABASE_SPECIFICATION | `ImportReceipt`, `ImportReceiptDetail` | Thêm `requestHash`. Detail thêm `lineNo`, `prevAverageCost`, `prevPurchasePrice`; đơn giá tên `unitPrice` |
| DATABASE_SPECIFICATION | Bảng mới | `DocumentSequence` (cấp mã chứng từ theo cửa hàng) |
| DATABASE_SPECIFICATION | `StockMovement.refType` | Thêm `M3_STOCK_RECONCILE` (dòng bù đối soát của m3c, không có `refId`) |
| PROJECT_MODULES_ROADMAP 6.3 | M3-R6, mục 11 | Điều kiện "chưa tiêu thụ" theo cách B; đảo giá vốn khi hủy; giá nhập chỉ khôi phục khi chưa bị sửa tay sau phiếu và không có phiếu nhập sau; quy tắc lùi qua phiếu đã hủy (mục 4.7); bỏ `[CẦN DUYỆT]` |
| PROJECT_MODULES_ROADMAP 6.3 | Phiếu nhập | Giới hạn giá trị: `quantity` ≤ 1 tỷ; đơn giá, trả ngay, thành tiền, tổng ≤ 10.000 tỷ (`400 VALIDATION_FAILED`) |
| PROJECT_MODULES_ROADMAP 6.2 | Quyền, API | `product.write` đã được kiểm tra thật ở tạo, sửa, xóa, khôi phục sản phẩm và tạo, sửa, xóa danh mục. `GET /products/{id}/batches` vẫn ADMIN/MANAGER (roadmap ghi `product.write`). `PATCH` chặn bật hoặc tắt `trackExpiry` khi tồn > 0. `/sync/catalog` che giá vốn với STAFF |
| PROJECT_MODULES_ROADMAP 6.1 | `PATCH /accounts/{id}` | Tắt `allowNegative` khi số dư đang âm: `409 STATE_CONFLICT` |
| SYSTEM_SPECIFICATION | 3.1 | Hiện chỉ ủy quyền được `import.create`, `debt.pay`, `product.write` (các cờ đã kiểm tra bằng `require_permission`); cờ khác chờ module tương ứng chuyển sang cờ quyền. `user.manage`, `account.manage` không bao giờ ủy quyền; không ai tự sửa quyền của chính mình |
| PROJECT_MODULES_ROADMAP 6.3 | M3-R7 | `INACTIVE` được cả khi còn nợ; xóa mềm bị chặn khi còn nợ hoặc còn phiếu `COMPLETED` |
| PROJECT_MODULES_ROADMAP 6.3 | Mã lỗi | Thêm `SUPPLIER_HAS_RECEIPTS`, `SUPPLIER_INACTIVE`, `IMPORT_BATCH_EXPIRY_MISMATCH`, `IMPORT_TIME_INVALID`, `IMPORT_ACCOUNT_REQUIRED`, `ACCOUNT_INACTIVE`; `IMPORT_CANNOT_CANCEL` thêm lý do `ACCOUNT_CLOSED` |
| SYSTEM_SPECIFICATION | `BR-PUR-04` | Bỏ `[CẦN DUYỆT]`, ghi rõ cách B |

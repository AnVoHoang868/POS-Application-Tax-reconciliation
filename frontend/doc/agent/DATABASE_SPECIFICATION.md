# TÀI LIỆU ĐẶC TẢ CƠ SỞ DỮ LIỆU (DATABASE SPECIFICATION)
## HỆ THỐNG POS BÁN HÀNG, ĐỐI SOÁT DOANH THU, BẢO HÀNH & HỖ TRỢ KÊ KHAI THUẾ HỘ KINH DOANH

| Mục | Giá trị |
|---|---|
| Phiên bản | **2.7 — BẢN NHÁP CHỜ DUYỆT** (thay thế 1.x) |
| Ngày cập nhật | 2026-10-30 |
| Quan hệ với tài liệu khác | Quy tắc nghiệp vụ, mã `BR-*`, mã quyết định `D*`: [SYSTEM_SPECIFICATION.md](SYSTEM_SPECIFICATION.md). Đặc tả module: [PROJECT_MODULES_ROADMAP.md](PROJECT_MODULES_ROADMAP.md) |
| **Vai trò file này** | **Nơi DUY NHẤT chứa lược đồ dữ liệu (DBML).** File khác chỉ dẫn chiếu, không chép lại |

> **Nguyên tắc:** mã nguồn và migration hiện có (trừ nhóm người dùng, tài khoản) không phải căn cứ. Lược đồ này là bản thiết kế đích; phần chuyển đổi sẽ được lập kế hoạch riêng sau khi duyệt.
> **Ký hiệu:** `[CẦN DUYỆT]` = chờ chốt; `[XÁC MINH]` = cần kế toán/pháp lý xác nhận.

---

## MỤC LỤC
1. [Tổng quan & quy ước](#1-tổng-quan--quy-ước)
2. [Mã nguồn DBML hoàn chỉnh](#2-mã-nguồn-dbml-hoàn-chỉnh)
3. [Mô tả nhóm bảng](#3-mô-tả-nhóm-bảng)
4. [Ràng buộc bất biến (invariants)](#4-ràng-buộc-bất-biến-invariants)
5. [Ma trận chứng từ → bảng được ghi](#5-ma-trận-chứng-từ--bảng-được-ghi)
6. [Chỉ mục & ràng buộc duy nhất quan trọng](#6-chỉ-mục--ràng-buộc-duy-nhất-quan-trọng)
7. [Cấu hình cửa hàng (`Store.settings`)](#7-cấu-hình-cửa-hàng-storesettings)
8. [Lưu trữ, xóa & nhật ký](#8-lưu-trữ-xóa--nhật-ký)
9. [Thay đổi so với bản 1.x](#9-thay-đổi-so-với-bản-1x)
10. [Nhật ký thay đổi](#10-nhật-ký-thay-đổi)

---

## 1. TỔNG QUAN & QUY ƯỚC

Mô hình quan hệ (PostgreSQL), chuẩn hóa mức 3NF, **đa cửa hàng qua `storeId`** (mỗi cửa hàng một kho, một bộ sổ — quyết định `D6`).

### 1.1. Quy ước kiểu dữ liệu (quyết định `D1`, `D2`, `D3`)
| Loại | Kiểu | Ghi chú |
|---|---|---|
| Khóa chính nghiệp vụ | `uuid` | Cho phép máy khách tự sinh với chứng từ bán ở quầy |
| Tiền (VNĐ) | `bigint` | Số nguyên đồng; **cấm** `float/double`; có thể âm với bút toán có dấu |
| Số lượng | `numeric(18,3)` | Hỗ trợ kg, lít |
| Thuế suất | `numeric(6,4)` | Thập phân: 0.0100 = 1% |
| Thời điểm | `timestamptz` | Lưu UTC; ngày nghiệp vụ tính theo `Asia/Ho_Chi_Minh` |
| Ngày thuần | `date` | Hạn dùng, hạn trả nợ, kỳ thuế |
| Trạng thái, loại | `enum` | Khai báo tập trung ở đầu DBML |
| Dữ liệu linh hoạt | `jsonb` | Chỉ cho cấu hình, bản chụp, dữ liệu thô từ bên ngoài |

### 1.2. Quy ước đặt tên
* Tài liệu dùng `camelCase` logic; cơ sở dữ liệu thật **và JSON của API** dùng `snake_case` (`D18`).
* Cột `createdAt`, `updatedAt` có ở mọi bảng có thể sửa; `deletedAt` cho bảng xóa mềm.
* Mọi bảng nghiệp vụ có `storeId`; bảng con (dòng chi tiết) có thể không lặp `storeId` nhưng luôn truy được qua bảng cha, đồng thời quy tắc cách ly dữ liệu áp dụng khi truy vấn.

### 1.3. Nhóm bảng
| Nhóm | Bảng |
|---|---|
| Cửa hàng, người dùng | `Store`, `User` |
| Sổ quỹ | `Account`, `AccountTransaction` |
| Hàng hóa & kho | `Category`, `Product`, `ProductImage`, `ComboComponent`, `InventoryBatch`, `StockMovement`, `StockAdjustment`, `StockAdjustmentDetail` |
| Mua hàng & nợ NCC | `Supplier`, `ImportReceipt`, `ImportReceiptDetail`, `SupplierDebt`, `SupplierDebtPayment` |
| Khách hàng & khuyến mãi | `Customer`, `Voucher` |
| Bán hàng & thanh toán | `Invoice`, `InvoiceDetail`, `Payment` |
| Đổi trả | `ReturnOrder`, `ReturnOrderDetail` |
| Thu chi | `ExpenseCategory`, `Expense` |
| Đối soát | `BankTransaction`, `Reconciliation` |
| Thuế | `TaxCategory`, `TaxData` |
| Thuê bao | `Plan`, `PlanFeature`, `StoreSubscription`, `SubscriptionEvent`, `UsageCounter` |
| Hệ thống | `OperationHistory` |

---

## 2. MÃ NGUỒN DBML HOÀN CHỈNH

```dbml
//////////////////////////////////////////////////////////
// POS - ĐỐI SOÁT - THUẾ HỘ KINH DOANH   |  v2.0 (nháp)
// Phạm vi: 3 vai trò + cờ quyền · không công nợ khách ·
//          chỉ nợ nhà cung cấp · thuê bao theo cửa hàng
// Tiền: bigint VNĐ · Số lượng: numeric(18,3) · Thuế suất: numeric(6,4)
//////////////////////////////////////////////////////////

// ============ ENUMS ============
Enum store_status { ACTIVE SUSPENDED }
Enum filing_period { MONTH QUARTER }
Enum user_role { ADMIN MANAGER STAFF }
Enum user_status { ACTIVE LOCKED }
Enum account_type { CASH BANK E_WALLET }
Enum account_status { ACTIVE INACTIVE CLOSED }
Enum account_txn_type {
  OPENING SALE_PAYMENT SALE_REFUND IMPORT_PAYMENT SUPPLIER_DEBT_PAYMENT
  EXPENSE_OUT INCOME_IN TRANSFER_OUT TRANSFER_IN ADJUSTMENT
  // Giá trị thực tế trong mã (app/db/enum.py::AccountTxnType): OPENING, ADJUSTMENT, TRANSFER_IN, TRANSFER_OUT,
  // PAYMENT_IN, REFUND_OUT, EXPENSE_OUT, SUPPLIER_PAYMENT_OUT, INCOME_IN, IMPORT_PAYMENT, IMPORT_CANCEL_REFUND.
  // Cột txn_type lưu varchar + CHECK, không dùng enum PostgreSQL (ADR M9 D-02, D-13).
}
Enum product_type { GOODS SERVICE COMBO }
Enum business_status { ON_SALE STOP_SELLING }
Enum stock_movement_type {
  IMPORT_IN SALE_OUT SALE_CANCEL_IN RETURN_IN ADJUST_IN ADJUST_OUT WRITE_OFF IMPORT_CANCEL_OUT
}
Enum adjustment_type { COUNT OPENING_BALANCE }
Enum adjustment_status { DRAFT APPROVED CANCELLED }
Enum import_status { COMPLETED CANCELLED }
Enum debt_status { UNPAID PARTIAL PAID }
Enum outflow_method { CASH BANK_TRANSFER }
Enum discount_type { PERCENT FIXED_AMOUNT }
Enum voucher_status { ACTIVE INACTIVE EXPIRED }
Enum invoice_status { PENDING_PAYMENT COMPLETED CANCELLED }
Enum invoice_return_status { NONE PARTIAL FULL }
Enum invoice_line_type { NORMAL COMBO_PARENT COMBO_CHILD }
Enum payment_method { CASH BANK_TRANSFER VIETQR CARD E_WALLET }
Enum payment_status { PENDING CONFIRMED FAILED CANCELLED EXPIRED REFUNDED }
Enum confirmation_source { INSTANT BANK_MATCH MANUAL }
Enum return_order_status { PENDING_APPROVAL COMPLETED REJECTED }
Enum expense_type { EXPENSE OTHER_INCOME }
Enum bank_txn_type { CREDIT DEBIT }
Enum bank_txn_status { NEW MATCHED DISCREPANCY UNMATCHED IGNORED }
Enum bank_data_source { WEBHOOK STATEMENT_IMPORT MANUAL }
Enum reconciliation_result { MATCHED UNDERPAID OVERPAID UNMATCHED DUPLICATE MANUAL_CONFIRMED }
Enum processing_status { UNHANDLED IN_PROGRESS RESOLVED IGNORED }
Enum resolution_action {
  CONFIRM_MANUALLY MATCH_TO_PAYMENT REFUND_CUSTOMER RECORD_OTHER_INCOME
  COLLECT_REMAINDER IGNORE
}
Enum tax_data_status { DRAFT FINALIZED SUBMITTED SUPERSEDED }
Enum subscription_status { TRIAL ACTIVE GRACE EXPIRED CANCELLED }
Enum subscription_source { MANUAL WEB GOOGLE_PLAY RESELLER }

// ============ 1. CỬA HÀNG, THIẾT BỊ, NGƯỜI DÙNG, PHIÊN ============
Table Store {
  storeId uuid [pk]
  name varchar(255) [not null]
  taxCode varchar(50)
  businessType varchar(100)
  defaultTaxCategoryCode varchar(50) [note: 'Nhóm ngành mặc định cho sản phẩm mới']
  taxFilingPeriod filing_period [not null, default: 'QUARTER']
  phone varchar(20)
  email varchar(255)
  address varchar(500)
  timezone varchar(50) [not null, default: 'Asia/Ho_Chi_Minh']
  status store_status [not null, default: 'ACTIVE']
  webhookKey varchar(100) [not null, unique, note: 'Khóa đường dẫn webhook riêng của cửa hàng (BR-REC-07)']
  webhookSecretHash varchar(255) [note: 'Băm bí mật xác thực webhook']
  settings jsonb [not null, default: '{}', note: 'Cấu hình theo cửa hàng; danh mục khóa chuẩn ở mục 7']
  createdAt timestamptz [not null]
  updatedAt timestamptz
}

Table User {
  userId uuid [pk]
  storeId uuid [not null, ref: > Store.storeId]
  fullName varchar(255) [not null]
  username varchar(100) [not null]
  phone varchar(20)
  email varchar(255) [not null, note: 'Định danh đăng nhập (D7)']
  passwordHash varchar(255) [not null]
  role user_role [not null]
  permissions jsonb [not null, default: '{}', note: 'Cờ quyền cấp thêm / thu hồi so với mặc định theo vai trò (D5)']
  status user_status [not null, default: 'ACTIVE']
  mustChangePassword boolean [not null, default: false]
  tokenVersion int [not null, default: 0, note: 'Tăng khi khóa/xóa/đổi mật khẩu/đổi vai trò-quyền để vô hiệu token cũ (D8)']
  avatarUrl varchar(1000)
  lastLoginAt timestamptz
  failedLoginCount int [not null, default: 0]
  lockedUntil timestamptz
  createdAt timestamptz [not null]
  updatedAt timestamptz
  deletedAt timestamptz
  indexes {
    (storeId, username) [unique, note: 'Chỉ xét bản ghi chưa xóa (chỉ mục từng phần)']
    email [unique, note: 'Duy nhất TOÀN HỆ THỐNG, chỉ xét bản ghi chưa xóa (chỉ mục từng phần). Dùng để đăng nhập (D7)']
    phone
  }
}

// ============ 2. SỔ QUỸ ============
Table Account {
  accountId uuid [pk]
  storeId uuid [not null, ref: > Store.storeId]
  name varchar(255) [not null]
  accountType account_type [not null]
  bankCode varchar(20) [note: 'Mã ngân hàng dùng tạo VietQR']
  bankName varchar(100)
  accountNumber varchar(50)
  accountHolder varchar(255)
  branch varchar(255)
  openingBalance bigint [not null, default: 0]
  currentBalance bigint [not null, default: 0, note: 'Bằng Σ AccountTransaction.signedAmount, kể cả dòng OPENING (invariant I-05)']
  allowNegative boolean [not null, default: false]
  isDefault boolean [not null, default: false]
  feeRate numeric(6,4) [not null, default: 0, note: 'Phí thanh toán theo tỷ lệ (BR-PAY-03)']
  status account_status [not null, default: 'ACTIVE']
  createdAt timestamptz [not null]
  updatedAt timestamptz
  closedAt timestamptz
  indexes {
    (storeId, accountType)
    (bankCode, accountNumber) [unique, note: 'Duy nhất TOÀN HỆ THỐNG cho tài khoản BANK chưa đóng (BR-PAY-02)']
  }
}

Table AccountTransaction {
  txnId uuid [pk]
  storeId uuid [not null, ref: > Store.storeId]
  accountId uuid [not null, ref: > Account.accountId]
  txnType account_txn_type [not null]
  signedAmount bigint [not null, note: 'Dương = tiền vào, âm = tiền ra']
  balanceAfter bigint [not null]
  refType varchar(50) [note: 'INVOICE_PAYMENT, RETURN_ORDER, IMPORT_RECEIPT, SUPPLIER_DEBT_PAYMENT, EXPENSE, EXPENSE_VOID (dòng đối ứng khi hủy phiếu thu chi, giữ txnType gốc), ACCOUNT_TRANSFER (hai dòng cùng refId = mã nhóm chuyển quỹ), ACCOUNT_ADJUST']
  refId uuid
  note text
  createdBy uuid [ref: > User.userId]
  occurredAt timestamptz [not null]
  createdAt timestamptz [not null]
  indexes {
    (accountId, occurredAt)
    (storeId, occurredAt)
    (refType, refId)
    (refType, refId, accountId) [unique, note: 'Chỉ mục duy nhất một phần uq_account_txn_transfer_once, điều kiện refType = ACCOUNT_TRANSFER: mỗi tài khoản có đúng một dòng cho mỗi lần chuyển quỹ, tức mỗi lần chuyển đúng một dòng TRANSFER_OUT và một TRANSFER_IN trên hai tài khoản khác nhau; migration j4f6b8d0e2a4_account_transfer_once (chủ dự án chốt 2026-10-29)']
  }
  Note: 'Sổ cái tiền: nguồn gốc của số dư và của sổ quỹ. Chỉ ghi thêm.'
}

// ============ 3. HÀNG HÓA & KHO ============
Table Category {
  categoryId uuid [pk]
  storeId uuid [not null, ref: > Store.storeId]
  name varchar(255) [not null]
  description text
  status varchar(20) [not null, default: 'ACTIVE']
  createdAt timestamptz
  updatedAt timestamptz
  deletedAt timestamptz
  indexes { (storeId, name) [unique, note: 'Chỉ xét chưa xóa (M2-R9)'] }
}

Table Product {
  productId uuid [pk]
  storeId uuid [not null, ref: > Store.storeId]
  categoryId uuid [ref: > Category.categoryId, note: 'Một danh mục, có thể trống (D17)']
  sku varchar(100) [not null]
  barcode varchar(100)
  name varchar(255) [not null]
  unit varchar(50)
  productType product_type [not null, default: 'GOODS']
  isInventoryTracked boolean [not null, default: true, note: 'SERVICE bắt buộc false (BR-PRD-01)']
  purchasePrice bigint [not null, default: 0, note: 'Giá nhập gần nhất / dự kiến']
  averageCost bigint [not null, default: 0, note: 'Giá vốn bình quân gia quyền (BR-PRD-06)']
  sellingPrice bigint [not null, default: 0]
  stockQuantity numeric(18,3) [not null, default: 0, note: 'Cache = Σ StockMovement (I-01). Khóa khi tạo ở danh mục']
  minStockAlert numeric(18,3) [not null, default: 0]
  taxCategoryCode varchar(50) [not null, note: 'Tra TaxCategory hiệu lực tại thời điểm bán (BR-PRD-05)']
  trackWarranty boolean [not null, default: false]
  warrantyDays int [not null, default: 0]
  trackExpiry boolean [not null, default: false]
  businessStatus business_status [not null, default: 'ON_SALE']
  createdAt timestamptz
  updatedAt timestamptz
  deletedAt timestamptz
  indexes {
    (storeId, `lower(sku)`) [unique, note: 'Không phân biệt hoa thường; chỉ xét chưa xóa (BR-PRD-04); chỉ mục uq_products_store_sku_ci']
    (storeId, `lower(barcode)`) [unique, note: 'Không phân biệt hoa thường; duy nhất nếu có, chỉ xét chưa xóa (BR-PRD-04); chỉ mục uq_products_store_barcode_ci']
    (storeId, businessStatus)
  }
}

Table ProductImage {
  id uuid [pk]
  productId uuid [not null, ref: > Product.productId]
  imageUrl varchar(1000) [not null]
  isPrimary boolean [not null, default: false]
  createdAt timestamptz
}

}

Table ComboComponent {
  comboComponentId uuid [pk]
  parentProductId uuid [not null, ref: > Product.productId]
  componentProductId uuid [not null, ref: > Product.productId]
  quantity numeric(18,3) [not null, default: 1]
  indexes { (parentProductId, componentProductId) [unique] }
  Note: 'Thành phần chỉ là GOODS hoặc SERVICE, không lồng combo (BR-PRD-01).'
}

Table InventoryBatch {
  batchId uuid [pk]
  storeId uuid [not null, ref: > Store.storeId]
  productId uuid [not null, ref: > Product.productId]
  batchCode varchar(100) [not null]
  manufacturingDate date
  expiryDate date [not null]
  quantity numeric(18,3) [not null, default: 0, note: 'Tồn còn lại của lô (I-02)']
  createdAt timestamptz [not null]
  indexes {
    (productId, expiryDate) [note: 'Truy xuất FEFO']
    (storeId, productId, batchCode) [unique]
  }
}

Table StockMovement {
  movementId uuid [pk]
  storeId uuid [not null, ref: > Store.storeId]
  productId uuid [not null, ref: > Product.productId]
  batchId uuid [ref: > InventoryBatch.batchId]
  movementType stock_movement_type [not null]
  quantity numeric(18,3) [not null, note: 'Có dấu: dương = nhập, âm = xuất']
  balanceAfter numeric(18,3) [not null, note: 'Tồn của sản phẩm sau dòng này']
  unitCost bigint [not null, default: 0]
  refType varchar(50) [note: 'INVOICE, IMPORT_RECEIPT, RETURN_ORDER, STOCK_ADJUSTMENT']
  refId uuid
  createdBy uuid [ref: > User.userId]
  occurredAt timestamptz [not null]
  createdAt timestamptz [not null]
  indexes {
    (productId, occurredAt)
    (storeId, occurredAt)
    (refType, refId)
  }
  Note: 'Sổ kho: nguồn gốc của số tồn. Chỉ ghi thêm (D4).'
}

Table StockAdjustment {
  adjustmentId uuid [pk]
  storeId uuid [not null, ref: > Store.storeId]
  adjustmentCode varchar(50) [not null]
  adjustmentType adjustment_type [not null, default: 'COUNT']
  createdBy uuid [not null, ref: > User.userId]
  approvedBy uuid [ref: > User.userId]
  adjustmentTime timestamptz [not null]
  approvedAt timestamptz
  reason text
  status adjustment_status [not null, default: 'DRAFT']
  createdAt timestamptz [not null]
  indexes { (storeId, adjustmentCode) [unique] }
}

Table StockAdjustmentDetail {
  id uuid [pk]
  adjustmentId uuid [not null, ref: > StockAdjustment.adjustmentId]
  productId uuid [not null, ref: > Product.productId]
  batchId uuid [ref: > InventoryBatch.batchId]
  countedAt timestamptz [not null, note: 'Thời điểm đếm; chênh lệch tính tại đây (BR-STK-03)']
  systemQuantity numeric(18,3) [not null, note: 'Tồn hệ thống tại countedAt']
  actualQuantity numeric(18,3) [not null]
  diffQuantity numeric(18,3) [not null, note: 'actualQuantity - systemQuantity']
}

// ============ 4. MUA HÀNG & NỢ NHÀ CUNG CẤP ============
Table Supplier {
  supplierId uuid [pk]
  storeId uuid [not null, ref: > Store.storeId]
  name varchar(255) [not null]
  phone varchar(20)
  email varchar(255)
  address varchar(500)
  currentDebt bigint [not null, default: 0, note: 'Cửa hàng đang nợ NCC; = Σ remainAmount còn nợ (I-07)']
  note text
  status varchar(20) [not null, default: 'ACTIVE']
  createdAt timestamptz
  updatedAt timestamptz
  deletedAt timestamptz
}

Table ImportReceipt {
  importReceiptId uuid [pk]
  storeId uuid [not null, ref: > Store.storeId]
  receiptCode varchar(50) [not null]
  supplierId uuid [not null, ref: > Supplier.supplierId]
  createdBy uuid [not null, ref: > User.userId]
  accountId uuid [ref: > Account.accountId, note: 'Tài khoản trả ngay; null nếu trả ngay = 0']
  importTime timestamptz [not null]
  totalAmount bigint [not null, default: 0]
  paidAmount bigint [not null, default: 0]
  debtAmount bigint [not null, default: 0, note: 'totalAmount - paidAmount']
  status import_status [not null, default: 'COMPLETED']
  cancelledAt timestamptz
  cancelledBy uuid [ref: > User.userId]
  cancelReason text
  note text
  createdAt timestamptz
  indexes { (storeId, receiptCode) [unique] }
}

Table ImportReceiptDetail {
  importReceiptDetailId uuid [pk]
  importReceiptId uuid [not null, ref: > ImportReceipt.importReceiptId]
  productId uuid [not null, ref: > Product.productId]
  batchId uuid [ref: > InventoryBatch.batchId]
  batchCode varchar(100)
  expiryDate date
  quantity numeric(18,3) [not null]
  purchasePrice bigint [not null]
  amount bigint [not null]
}

Table SupplierDebt {
  debtId uuid [pk]
  storeId uuid [not null, ref: > Store.storeId]
  supplierId uuid [not null, ref: > Supplier.supplierId]
  importReceiptId uuid [not null, unique, ref: - ImportReceipt.importReceiptId, note: 'Mỗi phiếu nhập có tối đa một khoản nợ']
  totalAmount bigint [not null]
  paidAmount bigint [not null, default: 0]
  remainAmount bigint [not null]
  dueDate date
  status debt_status [not null, default: 'UNPAID']
  note text
  createdAt timestamptz [not null]
  updatedAt timestamptz
  indexes { (supplierId, status) }
}

Table SupplierDebtPayment {
  paymentId uuid [pk]
  storeId uuid [not null, ref: > Store.storeId]
  debtId uuid [not null, ref: > SupplierDebt.debtId]
  accountId uuid [not null, ref: > Account.accountId]
  paidAmount bigint [not null]
  paymentMethod outflow_method [not null]
  paymentTime timestamptz [not null]
  createdBy uuid [not null, ref: > User.userId]
  note text
}

// ============ 5. KHÁCH HÀNG & KHUYẾN MÃI (KHÔNG CÔNG NỢ) ============
Table Customer {
  customerId uuid [pk]
  storeId uuid [not null, ref: > Store.storeId]
  name varchar(255) [not null]
  phone varchar(20)
  email varchar(255)
  address varchar(500)
  loyaltyPoints int [not null, default: 0, note: 'Điểm tích lũy hiện có (không có sổ lịch sử riêng)']
  note text
  status varchar(20) [not null, default: 'ACTIVE']
  createdAt timestamptz
  updatedAt timestamptz
  deletedAt timestamptz
  indexes { (storeId, phone) [note: 'Duy nhất nếu có, chỉ xét chưa xóa. phone chuẩn hóa dạng 0xxxxxxxxx khi ghi (M4); M6 khớp SĐT bằng nhau nên dữ liệu cũ chưa chuẩn hóa cần kiểm (m6-spec Q-M6-08)'] }
}

Table Voucher {
  voucherId uuid [pk]
  storeId uuid [not null, ref: > Store.storeId]
  code varchar(100) [not null]
  name varchar(255)
  discountType discount_type [not null]
  discountValue bigint [not null, note: 'PERCENT: phần trăm số nguyên hoặc ‰ theo quy ước module; FIXED_AMOUNT: VNĐ']
  maxDiscountAmount bigint [note: 'Giảm tối đa (cho PERCENT)']
  minOrderAmount bigint [not null, default: 0]
  usageLimit int [note: 'Tổng lượt dùng tối đa; null = không giới hạn']
  perCustomerLimit int
  usedCount int [not null, default: 0]
  startDate timestamptz
  endDate timestamptz
  status voucher_status [not null, default: 'ACTIVE']
  createdAt timestamptz
  updatedAt timestamptz
  indexes { (storeId, code) [unique] }
}

// ============ 6. BÁN HÀNG & THANH TOÁN (100%, KHÔNG NỢ) ============
Table Invoice {
  invoiceId uuid [pk, note: 'UUID do máy khách sinh để chống tạo trùng khi gửi lại']
  storeId uuid [not null, ref: > Store.storeId]
  invoiceCode varchar(100) [not null, note: 'Mã do máy chủ cấp ngay khi chốt đơn, dạng HD-YYYYMMDD-0001, tăng dần trong cửa hàng']
  deviceId varchar(100) [note: 'Mã máy do app tự sinh, không có bảng riêng']
  createdBy uuid [not null, ref: > User.userId]
  customerId uuid [ref: > Customer.customerId]
  voucherId uuid [ref: > Voucher.voucherId]
  voucherCodeSnapshot varchar(100)
  createdTime timestamptz [not null, note: 'Thời điểm máy chủ nhận']
  completedAt timestamptz [note: 'Căn cứ kỳ thuế (BR-TAX-01), tính ngày theo giờ Việt Nam']
  pendingExpiresAt timestamptz
  cancelledAt timestamptz
  cancelledBy uuid [ref: > User.userId]
  cancelReason text
  totalAmount bigint [not null, default: 0, note: 'Σ thành tiền trước giảm của dòng NORMAL + COMBO_PARENT']
  voucherDiscountAmount bigint [not null, default: 0]
  manualDiscountAmount bigint [not null, default: 0]
  loyaltyDiscountAmount bigint [not null, default: 0]
  discountAmount bigint [not null, default: 0, note: 'Tổng giảm = 3 khoản trên']
  paymentAmount bigint [not null, default: 0, note: 'Khách phải trả đủ 100% = totalAmount - discountAmount']
  paidAmount bigint [not null, default: 0, note: 'Σ Payment CONFIRMED; = paymentAmount khi COMPLETED']
  loyaltyPointsEarned int [not null, default: 0]
  loyaltyPointsRedeemed int [not null, default: 0]
  status invoice_status [not null, default: 'PENDING_PAYMENT']
  returnStatus invoice_return_status [not null, default: 'NONE']
  note text
  updatedAt timestamptz
  indexes {
    (storeId, invoiceCode) [unique]
    (storeId, completedAt)
    (storeId, status)
    (storeId, customerId)
  }
}

Table InvoiceDetail {
  invoiceDetailId uuid [pk]
  invoiceId uuid [not null, ref: > Invoice.invoiceId]
  lineType invoice_line_type [not null, default: 'NORMAL']
  parentDetailId uuid [ref: > InvoiceDetail.invoiceDetailId, note: 'Dòng con combo trỏ về dòng cha']
  productId uuid [not null, ref: > Product.productId]
  batchId uuid [ref: > InventoryBatch.batchId]
  quantity numeric(18,3) [not null]
  listPrice bigint [not null, note: 'Giá niêm yết lúc bán']
  sellingPrice bigint [not null, note: 'Đơn giá thực bán (sau sửa giá nếu có)']
  priceOverrideReason text
  costPrice bigint [not null, default: 0, note: 'Giá vốn chụp lúc bán (BR-PRD-06)']
  discountAmount bigint [not null, default: 0, note: 'Phần giảm giá phân bổ cho dòng (BR-POS-04)']
  amount bigint [not null, note: 'Thành tiền SAU giảm. Doanh thu tính thuế lấy từ dòng NORMAL + COMBO_CHILD']
  taxCategoryCode varchar(50) [not null, note: 'Snapshot']
  vatRateSnapshot numeric(6,4) [not null]
  pitRateSnapshot numeric(6,4) [not null]
  serialNumber varchar(100) [note: 'Tối đa 100 ký tự (M6 giới hạn chuỗi tra q cùng độ dài, chủ dự án chốt 2026-10-30)']
  warrantyDays int [not null, default: 0, note: 'Snapshot']
  warrantyStartDate timestamptz
  warrantyEndDate timestamptz
  returnedQuantity numeric(18,3) [not null, default: 0, note: 'Cache số đã trả (I-09)']
  indexes {
    invoiceId
    productId
    (productId, serialNumber) [note: 'Tra bảo hành / chống trùng serial (BR-PRD-09). Không phục vụ tra cứu không phân biệt hoa thường khi không biết productId (M6, chủ dự án chốt 2026-10-30): khuyến nghị thêm chỉ mục theo lower(serialNumber), tên và dạng cụ thể do Dev chốt (mục 6)']
  }
}

Table Payment {
  // Cài đặt: bảng vật lý `invoice_payments` (bảng `payments` cũ giữ lại tới khi dọn sau M8/M10/M11)
  paymentId uuid [pk, note: 'UUID do máy khách sinh']
  storeId uuid [not null, ref: > Store.storeId]
  invoiceId uuid [not null, ref: > Invoice.invoiceId]
  accountId uuid [not null, ref: > Account.accountId]
  paymentMethod payment_method [not null, note: 'Không có phương thức ghi nợ']
  paymentAmount bigint [not null, note: 'Số tiền tính vào hóa đơn (đã trừ tiền thừa với tiền mặt)']
  tenderedAmount bigint [note: 'Tiền mặt khách đưa']
  changeAmount bigint [note: 'Tiền thừa trả lại']
  transferCode varchar(30) [note: 'Chỉ cho VIETQR/BANK_TRANSFER; chữ hoa + số (BR-PAY-01)']
  status payment_status [not null, default: 'PENDING']
  confirmationSource confirmation_source
  confirmedAt timestamptz
  confirmedBy uuid [ref: > User.userId]
  expiresAt timestamptz [note: 'Hạn chờ cho khoản chuyển khoản']
  paymentFee bigint [not null, default: 0]
  createdAt timestamptz [not null]
  note text
  indexes {
    invoiceId
    (storeId, transferCode) [unique, note: 'Chỉ xét khi có mã']
    (storeId, status)
  }
}

// ============ 7. ĐỔI TRẢ ============
Table ReturnOrder {
  returnOrderId uuid [pk]
  storeId uuid [not null, ref: > Store.storeId]
  returnCode varchar(50) [not null]
  invoiceId uuid [not null, ref: > Invoice.invoiceId]
  customerId uuid [ref: > Customer.customerId]
  createdBy uuid [not null, ref: > User.userId]
  approvedBy uuid [ref: > User.userId]
  accountId uuid [not null, ref: > Account.accountId, note: 'Rút tiền hoàn từ tài khoản nào']
  returnTime timestamptz [not null, note: 'Căn cứ kỳ thuế của khoản hoàn (BR-RET-06)']
  totalRefundAmount bigint [not null, default: 0]
  refundMethod outflow_method [not null]
  reason text
  status return_order_status [not null, default: 'COMPLETED']
  createdAt timestamptz [not null]
  indexes { (storeId, returnCode) [unique] }
}

Table ReturnOrderDetail {
  returnDetailId uuid [pk]
  returnOrderId uuid [not null, ref: > ReturnOrder.returnOrderId]
  invoiceDetailId uuid [not null, ref: > InvoiceDetail.invoiceDetailId]
  productId uuid [not null, ref: > Product.productId]
  batchId uuid [ref: > InventoryBatch.batchId]
  serialNumber varchar(100)
  quantity numeric(18,3) [not null]
  refundPrice bigint [not null, note: 'Đơn giá hoàn = amount dòng gốc ÷ quantity (BR-RET-02)']
  amount bigint [not null]
  costPriceSnapshot bigint [not null, default: 0]
  restock boolean [not null, default: true, note: 'true: RETURN_IN; false: WRITE_OFF (D16)']
}

// ============ 8. THU CHI ============
Table ExpenseCategory {
  categoryId uuid [pk, note: 'UUIDv7 do máy chủ sinh (ADR M9 D-01)']
  storeId uuid [not null, ref: > Store.storeId]
  name varchar(255) [not null, note: 'Đã cắt khoảng trắng, chuẩn hóa NFC']
  type expense_type [not null, default: 'EXPENSE']
  isTaxDeductible boolean [not null, default: true]
  status varchar(20) [not null, default: 'ACTIVE', note: 'ACTIVE | INACTIVE']
  createdAt timestamptz [not null]
  indexes { (storeId, type, lower(name)) [unique] }
}

Table Expense {
  expenseId uuid [pk]
  storeId uuid [not null, ref: > Store.storeId]
  expenseCode varchar(50) [not null, note: 'PC (chi) hoặc PT (thu khác) + ít nhất 6 chữ số, mỗi tiền tố đếm riêng theo cửa hàng']
  categoryId uuid [not null, ref: > ExpenseCategory.categoryId]
  accountId uuid [not null, ref: > Account.accountId]
  createdBy uuid [not null, ref: > User.userId]
  amount bigint [not null, note: 'Luôn dương, kiểm 1..10.000.000.000.000; chiều thu/chi suy ra từ ExpenseCategory.type']
  isTaxDeductible boolean [not null, note: 'Cờ chụp từ ExpenseCategory lúc lập phiếu, bất biến (ADR M9 D-14)']
  requestHash varchar(64) [not null, note: 'SHA-256 của payload chuẩn hóa, phân biệt gửi lại cùng nội dung và khác nội dung (ADR M9 D-05)']
  expenseTime timestamptz [not null]
  recipientName varchar(255)
  description text
  status varchar(20) [not null, default: 'ACTIVE', note: 'ACTIVE | VOIDED; phiếu không sửa, chỉ hủy kèm dòng sổ cái đối ứng']
  voidedAt timestamptz
  voidedBy uuid [ref: > User.userId]
  voidReason text
  createdAt timestamptz [not null]
  indexes {
    (storeId, expenseCode) [unique]
    (storeId, expenseTime desc, expenseId desc)
  }
}

// ============ 9. ĐỐI SOÁT NGÂN HÀNG (nhập sao kê Excel/CSV; webhook và đồng bộ số dư [HOÃN]) ============
Table BankTransaction {
  bankTransactionId uuid [pk]
  storeId uuid [not null, ref: > Store.storeId]
  accountId uuid [not null, ref: > Account.accountId]
  sourceTransactionId varchar(255) [not null, note: 'Mã giao dịch từ ngân hàng/nhà cung cấp']
  provider varchar(50)
  transactionTime timestamptz [not null, note: 'Mốc 1: ngân hàng ghi nhận']
  importedAt timestamptz [not null, note: 'Mốc 2: nhập vào hệ thống']
  amount bigint [not null]
  balanceAfterTxn bigint
  description text
  counterpartyName varchar(255)
  counterpartyAccount varchar(50)
  transactionType bank_txn_type [not null]
  status bank_txn_status [not null, default: 'NEW']
  dataSource bank_data_source [not null]
  importBatchId uuid [note: 'Gom các dòng của cùng một lần nhập sao kê; không có bảng riêng']
  rawPayload jsonb
  createdAt timestamptz
  indexes {
    (accountId, sourceTransactionId) [unique, note: 'Idempotent webhook/sao kê (BR-REC-01)']
    (storeId, status)
    (storeId, transactionTime)
  }
}

Table Reconciliation {
  reconciliationId uuid [pk]
  storeId uuid [not null, ref: > Store.storeId]
  bankTransactionId uuid [not null, unique, ref: - BankTransaction.bankTransactionId, note: 'Mỗi giao dịch ngân hàng có một kết quả đối soát hiện hành']
  paymentId uuid [ref: > Payment.paymentId, note: 'null khi UNMATCHED']
  invoiceId uuid [ref: > Invoice.invoiceId, note: 'Suy ra từ Payment, lưu để truy vấn nhanh']
  reconciliationTime timestamptz [not null, note: 'Mốc 3: chạy khớp']
  result reconciliation_result [not null]
  expectedAmount bigint [not null, default: 0, note: 'Số tiền cần thu của Payment']
  actualAmount bigint [not null, default: 0]
  differenceAmount bigint [not null, default: 0, note: 'actual - expected']
  discrepancyReason text
  processingStatus processing_status [not null, default: 'UNHANDLED']
  resolutionAction resolution_action
  resolutionNote text
  processedBy uuid [ref: > User.userId]
  processedAt timestamptz [note: 'Mốc 4: xử lý sai lệch']
  createdAt timestamptz
  updatedAt timestamptz
  indexes {
    (storeId, result, processingStatus)
    paymentId
  }
}

// ============ 10. THUẾ ============
Table TaxCategory {
  taxCategoryId uuid [pk]
  code varchar(50) [not null]
  name varchar(255) [not null]
  vatRate numeric(6,4) [not null]
  pitRate numeric(6,4) [not null]
  effectiveFrom date [not null]
  effectiveTo date
  ruleVersion varchar(50) [not null]
  legalBasis varchar(500) [note: 'Điều khoản căn cứ']
  verifiedAt timestamptz [note: 'null = chưa xác minh [XÁC MINH]']
  verifiedBy varchar(255)
  indexes { (code, effectiveFrom) [unique] }
  Note: 'Dùng chung toàn hệ thống (không theo cửa hàng). Thuế suất tra theo ngày bán.'
}

Table TaxData {
  taxDataId uuid [pk]
  storeId uuid [not null, ref: > Store.storeId]
  version int [not null, default: 1]
  reportingPeriod varchar(20) [not null, note: 'Ví dụ 2026-Q3 hoặc 2026-09']
  periodType filing_period [not null]
  startDate date [not null]
  endDate date [not null]
  totalRevenue bigint [not null, default: 0, note: 'Doanh thu gộp từ hóa đơn (BR-TAX-01)']
  totalRefundAmount bigint [not null, default: 0]
  netRevenue bigint [not null, default: 0]
  vatTaxAmount bigint [not null, default: 0]
  pitTaxAmount bigint [not null, default: 0]
  totalPurchaseAmount bigint [not null, default: 0]
  totalExpenseAmount bigint [not null, default: 0]
  totalOrders int [not null, default: 0]
  totalTransactions int [not null, default: 0]
  unreconciledValue bigint [not null, default: 0]
  discrepancyValue bigint [not null, default: 0]
  manualConfirmedValue bigint [not null, default: 0]
  dataToReview jsonb [note: 'Danh sách cần rà soát (BR-TAX-04)']
  ruleSnapshot jsonb [not null, note: 'Quy tắc đã dùng để tái hiện (BR-TAX-03)']
  lines jsonb [note: 'Chi tiết doanh thu và thuế theo nhóm ngành của kỳ']
  status tax_data_status [not null, default: 'DRAFT']
  createdAt timestamptz [not null]
  createdBy uuid [not null, ref: > User.userId]
  finalizedAt timestamptz
  finalizedBy uuid [ref: > User.userId]
  indexes { (storeId, reportingPeriod, version) [unique] }
}

// ============ 11. THUÊ BAO ============
Table Plan {
  planCode varchar(30) [pk]
  name varchar(100) [not null]
  limits jsonb [not null, default: '{}', note: 'Hạn mức: maxStaff, aiQuotaPerMonth...']
  isActive boolean [not null, default: true]
  sortOrder int [not null, default: 0]
  Note: 'Gói và giá do dữ liệu quyết định, không viết cứng trong mã [NHÁP]'
}

Table PlanFeature {
  planCode varchar(30) [not null, ref: > Plan.planCode]
  featureCode varchar(50) [not null, note: 'Ví dụ: BANK_RECONCILIATION, REPORTS, TAX_EXPORT, AI_ASSISTANT']
  indexes { (planCode, featureCode) [pk] }
}

Table StoreSubscription {
  subscriptionId uuid [pk]
  storeId uuid [not null, unique, ref: - Store.storeId, note: 'Mỗi cửa hàng có đúng một thuê bao hiện hành (BR-SUB-01)']
  planCode varchar(30) [not null, ref: > Plan.planCode]
  status subscription_status [not null]
  source subscription_source [not null, default: 'MANUAL', note: 'Kênh thu phí, tách khỏi nghiệp vụ (D15)']
  externalRef varchar(255) [note: 'Mã giao dịch/đơn hàng ở kênh thu']
  trialEndsAt timestamptz
  currentPeriodStart timestamptz
  currentPeriodEnd timestamptz
  graceEndsAt timestamptz
  cancelAtPeriodEnd boolean [not null, default: false]
  createdAt timestamptz [not null]
  updatedAt timestamptz
}

Table SubscriptionEvent {
  eventId uuid [pk]
  storeId uuid [not null, ref: > Store.storeId]
  eventType varchar(50) [not null, note: 'TRIAL_STARTED, PAYMENT_RECEIVED, PLAN_CHANGED, GRACE_STARTED, EXPIRED, CANCELLED...']
  fromPlanCode varchar(30)
  toPlanCode varchar(30)
  fromStatus subscription_status
  toStatus subscription_status
  source subscription_source
  amount bigint
  externalRef varchar(255)
  payload jsonb
  createdAt timestamptz [not null]
}

Table UsageCounter {
  storeId uuid [not null, ref: > Store.storeId]
  metric varchar(50) [not null, note: 'AI_QUERY...']
  periodKey varchar(20) [not null, note: 'Ví dụ 2026-10']
  value bigint [not null, default: 0]
  indexes { (storeId, metric, periodKey) [pk] }
}

// ============ 13. HỆ THỐNG ============
Table OperationHistory {
  historyId uuid [pk]
  storeId uuid [not null, ref: > Store.storeId]
  userId uuid [ref: > User.userId]
  deviceId varchar(100) [note: 'Mã máy do app tự sinh, không có bảng riêng']
  feature varchar(100) [not null]
  actionType varchar(50) [not null]
  objectType varchar(100)
  objectId uuid
  performedAt timestamptz [not null]
  ipAddress varchar(64)
  beforeData jsonb
  afterData jsonb
  changeContent text
  indexes {
    (storeId, performedAt)
    (objectType, objectId)
  }
  Note: 'Nhật ký bất biến: chỉ ghi thêm, không sửa, không xóa (BR-SEC-05). Hiện thực trong mã là bảng audit_logs; M9 thêm 3 cột before_data, after_data, device_id (ADR M9 D-12).'
}

```

---

## 3. MÔ TẢ NHÓM BẢNG

### 3.1. Cửa hàng, người dùng
* **`Store`** gốc của cách ly dữ liệu. `settings` (jsonb) chứa cấu hình theo cửa hàng (mục 7). `webhookKey` và `webhookSecretHash` dành cho webhook ngân hàng riêng của cửa hàng (`BR-REC-07`). `defaultTaxCategoryCode` và `taxFilingPeriod` điều khiển thuế mặc định.
* **`User`** đăng nhập bằng **email + mật khẩu** (`D7`): `email` bắt buộc, duy nhất toàn hệ thống (chỉ bản ghi chưa xóa). `username` chỉ là tên hiển thị/định danh nội bộ, duy nhất **theo cửa hàng**. ADMIN tạo thẳng tài khoản nhân viên kèm mật khẩu ban đầu; `mustChangePassword = true` buộc đổi ở lần đăng nhập đầu. Không có bảng token kích hoạt hay refresh token: access token sống 24 giờ (`D8`) và mỗi request kiểm tra lại trạng thái người dùng. Vai trò quy định bộ quyền mặc định; `permissions` (jsonb) chỉ chứa **phần chênh lệch** (cấp thêm/thu hồi) so với mặc định để thực hiện "ủy quyền" (`D5`). Có khóa tạm (`failedLoginCount`, `lockedUntil`), xóa mềm.
* Không có bảng `Device`: máy khách gửi mã máy tự sinh (`deviceId`, kiểu chuỗi) để đánh dấu nguồn hóa đơn và nhật ký. `[HOÃN]` bảng thiết bị khi cần quản lý/thu hồi theo máy hoặc khi làm thông báo đẩy (cần lưu mã đẩy mỗi điện thoại; xem SYSTEM_SPECIFICATION mục 0.3, câu 9).

### 3.2. Sổ quỹ
* **`Account`** két tiền mặt, tài khoản ngân hàng, ví điện tử. Có `bankCode` và `accountNumber` để tạo VietQR; `feeRate` cho phí thanh toán; `allowNegative`; `isDefault` (tối đa một mặc định đang hoạt động mỗi loại). Số tài khoản ngân hàng đang hoạt động **duy nhất toàn hệ thống** để webhook xác định đúng cửa hàng.
* **`AccountTransaction`** sổ cái tiền; mỗi biến động số dư một dòng, có `balanceAfter`. Sổ quỹ và báo cáo đọc từ đây. Chỉ ghi thêm.
* **Chuyển quỹ** không có bảng riêng: ghi hai dòng `AccountTransaction` (`TRANSFER_OUT`, `TRANSFER_IN`) cùng `refType = ACCOUNT_TRANSFER` và cùng `refId` (mã nhóm).

### 3.3. Hàng hóa & kho
* **`Product`** dùng chung cho `GOODS`, `SERVICE`, `COMBO`. Thuế suất **không nằm trên sản phẩm**: chỉ giữ `taxCategoryCode`, thuế suất thật tra từ `TaxCategory` hiệu lực lúc bán rồi chụp vào dòng hóa đơn. `averageCost` là giá vốn bình quân; `purchasePrice` là giá nhập gần nhất tham khảo. `stockQuantity` chỉ là cache của `StockMovement`.
* **`StockMovement`** sổ kho, nguồn gốc của số tồn (`D4`), chỉ ghi thêm.
* **`InventoryBatch`** lô và hạn dùng cho sản phẩm `trackExpiry` (FEFO).
* **`ComboComponent`** thành phần combo; mỗi cặp cha–con duy nhất.
* **`StockAdjustment`/`Detail`** phiếu kiểm kê và nhập tồn đầu kỳ; chênh lệch tính tại `countedAt` (`D13`).
* **`Category`** **một cấp** (không có danh mục cha); mỗi sản phẩm tham chiếu tối đa một danh mục qua `Product.categoryId` (`D17`). Không có bảng `CategoryDetail`.

### 3.4. Mua hàng & nợ NCC
* **`ImportReceipt`/`Detail`** phiếu nhập; `debtAmount = totalAmount − paidAmount`. Mỗi dòng có thể sinh `InventoryBatch`.
* **`SupplierDebt`** tối đa **một khoản nợ cho mỗi phiếu nhập** (ràng buộc duy nhất). **`SupplierDebtPayment`** từng đợt trả.
* **`Supplier.currentDebt`** là cache của tổng còn nợ.

### 3.5. Khách hàng & khuyến mãi
* **`Customer`** không có công nợ. `loyaltyPoints` là số điểm hiện có; không có sổ lịch sử điểm riêng (biến động điểm truy theo hóa đơn và đổi trả).
* **`Voucher`** điều kiện có cấu trúc (giá trị đơn tối thiểu, giảm tối đa, giới hạn lượt, hạn dùng) thay cho một trường văn bản.

### 3.6. Bán hàng & thanh toán
* **`Invoice`** trạng thái `PENDING_PAYMENT → COMPLETED/CANCELLED`. `completedAt` là căn cứ kỳ thuế. Khoản giảm được tách thành voucher, thủ công, điểm tích lũy; `discountAmount` là tổng.
* **`InvoiceDetail`** có `lineType` (`NORMAL`, `COMBO_PARENT`, `COMBO_CHILD`). Dòng cha chỉ để hiển thị; **doanh thu và thuế lấy từ `NORMAL` + `COMBO_CHILD`**. Mỗi dòng chụp snapshot giá niêm yết, giá vốn, thuế suất, nhóm ngành, số ngày bảo hành, kèm `returnedQuantity` cho đổi trả. **`InvoiceDetail` không có `storeId`**: cách ly cửa hàng bằng cách nối `Invoice.storeId` (`BR-SEC-02`). Tra cứu bảo hành (M6) chỉ đọc `InvoiceDetail` qua `Invoice.storeId`, không ghi, không tạo bảng.
* **`Payment`** quan hệ 1–N với hóa đơn (chia thanh toán). `paymentAmount` là phần tính vào hóa đơn; tiền mặt ghi thêm `tenderedAmount`, `changeAmount`. Khoản chuyển khoản có `transferCode` riêng (đi vào QR) và `expiresAt`. **Không có phương thức ghi nợ.**

### 3.7. Đổi trả
* **`ReturnOrder`/`Detail`** liên kết về `InvoiceDetail` gốc; `refundPrice` suy ra từ thành tiền sau giảm; `restock` quyết định cộng tồn hay ghi hủy hỏng (`D16`). `returnTime` là căn cứ kỳ thuế của khoản hoàn.

### 3.8. Thu chi
* **`ExpenseCategory`** có loại `EXPENSE`/`OTHER_INCOME` và cờ `isTaxDeductible`. **`Expense`** luôn lưu số tiền dương; chiều thu/chi suy ra từ loại danh mục.

### 3.9. Đối soát (nhập sao kê Excel/CSV)
> **V1 làm đối soát bằng nhập sao kê Excel/CSV**, nên nhóm bảng này được tạo khi migrate. `[HOÃN]` chỉ webhook tự động và đồng bộ số dư từ ngân hàng (cần API). `Account.currentBalance` của tài khoản ngân hàng vẫn là số dư sổ sách (từ `AccountTransaction`); `BankTransaction.balanceAfterTxn` chỉ để tham chiếu, không ghi đè sổ cái.
* **`BankTransaction`** chuẩn hóa mọi nguồn (V1: `STATEMENT_IMPORT`, `MANUAL`; `WEBHOOK` `[HOÃN]`). Tài khoản đích phải là loại `BANK` (kiểm ở tầng ứng dụng). Duy nhất theo (tài khoản, mã giao dịch nguồn). Có đủ mốc 1 (`transactionTime`) và mốc 2 (`importedAt`).
* Nhập sao kê không có bảng riêng: các dòng cùng một lần nhập chung `importBatchId`; nhập lại bị chặn nhờ duy nhất (`accountId`, `sourceTransactionId`); khi sao kê không có mã giao dịch, `sourceTransactionId` được sinh từ băm các trường của dòng (xem M10-R4). Cấu hình cột nhập theo từng tài khoản nằm ở `Store.settings.bankImportMapping`, không có bảng riêng.
* **`Reconciliation`** **mỗi giao dịch ngân hàng có một kết quả hiện hành** (ràng buộc duy nhất), liên kết tới **`Payment`** (không phải tổng hóa đơn). Có mốc 3 (`reconciliationTime`) và mốc 4 (`processedAt`), số tiền kỳ vọng/thực tế/chênh lệch và hành động xử lý. Lịch sử thay đổi nằm ở `OperationHistory`.

### 3.10. Thuế
* **`TaxCategory`** dùng chung toàn hệ thống, có hiệu lực theo ngày (`effectiveFrom/To`), phiên bản, căn cứ pháp lý, dấu đã xác minh. Ngưỡng và tham số khác (ví dụ ngưỡng doanh thu năm) nằm trong cấu hình hệ thống, có ngày hiệu lực và căn cứ pháp lý, không có bảng riêng (`BR-TAX-08`). Mọi giá trị đang để chưa xác minh phải có `verifiedAt = null` cho đến khi kế toán xác nhận.
* **`TaxData`** bản chụp theo kỳ, có `version`, `status`, `ruleSnapshot`, danh sách cần rà soát. Chi tiết theo nhóm ngành nằm trong cột `lines` (jsonb).

### 3.11. Thuê bao
* **`Plan`/`PlanFeature`** định nghĩa gói và tính năng bằng dữ liệu. **`StoreSubscription`** đúng một dòng cho mỗi cửa hàng, có `source` (kênh thu) tách khỏi nghiệp vụ (`D15`) và `externalRef` (mã ở kênh thu). **`SubscriptionEvent`** lịch sử. **`UsageCounter`** đếm mức dùng theo kỳ (ví dụ lượt AI).

### 3.12. AI
* `[HOÃN]` Chưa có bảng lưu hội thoại. Lịch sử chat giữ trên máy; phía máy chủ chỉ đếm lượt dùng trong `UsageCounter`. Công cụ AI đã gọi ghi vào `OperationHistory` (`BR-AI-03`).

### 3.13. Hệ thống
* **`OperationHistory`** nhật ký bất biến, có trước/sau (`beforeData`, `afterData`).
* Chống tạo trùng chứng từ: khóa chính `uuid` do máy khách sinh. Gửi lại cùng `uuid` thì trả kết quả cũ, không ghi lại (`SYSTEM_SPECIFICATION` mục 4.7). Không có bảng riêng.

---

## 4. RÀNG BUỘC BẤT BIẾN (INVARIANTS)

Phải được bảo đảm bằng giao dịch, ràng buộc cơ sở dữ liệu, hoặc cả hai, và có kiểm thử riêng.

| Mã | Bất biến |
|---|---|
| I-01 | `Product.stockQuantity` = Σ `StockMovement.quantity` của sản phẩm; `StockMovement.balanceAfter` nhất quán theo thứ tự thời gian |
| I-02 | Với sản phẩm `trackExpiry`: Σ `InventoryBatch.quantity` = `stockQuantity` |
| I-03 | Tồn `GOODS` ≥ 0 khi bán. V1 không bán offline (`BR-POS-10` hoãn); nếu sau này làm offline, hóa đơn đồng bộ là ngoại lệ duy nhất và sinh cảnh báo kiểm kê |
| I-04 | `SERVICE`: `isInventoryTracked = false`, không có `StockMovement`; `COMBO`: không có `StockMovement` riêng, không có tồn riêng |
| I-05 | `Account.currentBalance` = Σ `AccountTransaction.signedAmount` (**đã gồm** dòng `OPENING`; `openingBalance` chỉ là số dư khai báo ban đầu để đối chiếu, không cộng thêm lần nữa); `balanceAfter` nhất quán; không âm trừ khi `allowNegative` |
| I-06 | `Invoice.paymentAmount` = `totalAmount` − `discountAmount`; khi `COMPLETED`: Σ `Payment.paymentAmount` (CONFIRMED) = `paymentAmount` = `paidAmount` |
| I-07 | `SupplierDebt.remainAmount` = `totalAmount` − `paidAmount`; `Supplier.currentDebt` = Σ `remainAmount` các khoản chưa `PAID`; `ImportReceipt.debtAmount` = `totalAmount` − `paidAmount` |
| I-08 | `Customer.loyaltyPoints` ≥ 0 và chỉ đổi cùng giao dịch với hóa đơn/đổi trả liên quan |
| I-09 | `InvoiceDetail.returnedQuantity` = Σ số lượng trả của các `ReturnOrderDetail` đã hoàn tất; ≤ `quantity` |
| I-10 | Σ `InvoiceDetail.amount` của dòng `NORMAL` + `COMBO_CHILD` = `paymentAmount`; Σ `amount` các dòng con combo = `amount` dòng cha |
| I-11 | Một `BankTransaction` có tối đa một `Reconciliation`; một `Payment` có `transferCode` duy nhất trong cửa hàng |
| I-12 | Một cửa hàng luôn có đúng một `StoreSubscription` và ít nhất một `Account` loại `CASH` đang hoạt động |
| I-13 | `OperationHistory`, `StockMovement`, `AccountTransaction`, `SubscriptionEvent`: chỉ ghi thêm |
| I-14 | `Invoice` đã `COMPLETED` không bị sửa các trường tiền và dòng chi tiết |
| I-15 | `TaxData` đã `FINALIZED` không bị sửa; chỉnh sửa tạo `version` mới |
| I-16 | Thu chi (I-M9-a..d): (a) phiếu `ACTIVE` có đúng một dòng sổ cái gốc; (b) phiếu `VOIDED` có đúng một dòng gốc và một dòng đối ứng đối dấu; (c) `expenseCode` có tiền tố `PC`/`PT`; (d) cờ thuế của phiếu bằng cờ của danh mục tại lúc lập |
| I-17 | Chuyển quỹ: mỗi `refId` của `refType = ACCOUNT_TRANSFER` có đúng một dòng `TRANSFER_OUT` và một dòng `TRANSFER_IN` trên hai tài khoản khác nhau, tổng `signedAmount` của hai dòng bằng 0; chỉ mục duy nhất từng phần ở mục 6 bảo đảm mỗi tài khoản không quá một dòng cho mỗi lần chuyển. Gửi lại cùng `id` được so "cùng nội dung" bằng (cửa hàng, hai tài khoản, số tiền, ghi chú) đọc từ hai dòng đã ghi, không thêm cột băm vào `AccountTransaction` |

---

## 5. MA TRẬN CHỨNG TỪ → BẢNG ĐƯỢC GHI

Mỗi hàng là **một giao dịch cơ sở dữ liệu nguyên tử**.

| Chứng từ | Ghi / cập nhật |
|---|---|
| Chốt đơn bán | `Invoice`, `InvoiceDetail`, `Payment`, `StockMovement` (SALE_OUT), `Product.stockQuantity`, `InventoryBatch.quantity`, `AccountTransaction` (cho khoản tiền mặt/thẻ/ví xác nhận tức thì), `Voucher.usedCount`, `Customer.loyaltyPoints` |
| Xác nhận khoản chuyển khoản (đối soát tự động) | `BankTransaction`, `Reconciliation`, `Payment`, `AccountTransaction`, `Invoice` (hoàn tất nếu đủ) |
| Xác nhận thủ công | `Payment`, `AccountTransaction`, `Invoice`, `OperationHistory` |
| Hết hạn đơn chờ thanh toán | `Invoice` (CANCELLED), `Payment` (EXPIRED), `StockMovement` (hoàn tồn), `Product.stockQuantity`, `InventoryBatch` |
| Nhập sao kê | `BankTransaction` (chung `importBatchId`), `Reconciliation` |
| Xử lý sai lệch đối soát | `Reconciliation`, các chứng từ phát sinh theo hành động (ví dụ `Expense` hoàn khách, `Payment`), `OperationHistory` |
| Lập phiếu nhập | `ImportReceipt`, `ImportReceiptDetail`, `InventoryBatch`, `StockMovement` (IMPORT_IN), `Product` (tồn, giá vốn), `AccountTransaction` (trả ngay), `SupplierDebt`, `Supplier.currentDebt` |
| Trả nợ NCC | `SupplierDebtPayment`, `SupplierDebt`, `Supplier.currentDebt`, `AccountTransaction` |
| Phiếu đổi trả | `ReturnOrder`, `ReturnOrderDetail`, `InvoiceDetail.returnedQuantity`, `Invoice.returnStatus`, `StockMovement` (RETURN_IN hoặc WRITE_OFF), `Product`, `InventoryBatch`, `AccountTransaction` (chi), `Customer.loyaltyPoints` |
| Duyệt kiểm kê | `StockAdjustment`, `StockMovement` (ADJUST_IN/OUT), `Product`, `InventoryBatch` |
| Thu chi | `Expense`, `AccountTransaction`, `Account.currentBalance`, `OperationHistory` |
| Hủy phiếu thu chi | `Expense` (`status`, `voidedAt`, `voidedBy`, `voidReason`), `AccountTransaction` (đối ứng), `Account`, `OperationHistory` |
| Chuyển quỹ | hai dòng `AccountTransaction` (cùng `refId`) |
| Điều chỉnh quỹ | `AccountTransaction` (ADJUSTMENT), `Account`, `OperationHistory` |
| Chốt kỳ thuế | `TaxData`, `OperationHistory` |
| Thu phí thuê bao | `StoreSubscription`, `SubscriptionEvent` |
| Hỏi AI | `UsageCounter`, `OperationHistory` |

---

## 6. CHỈ MỤC & RÀNG BUỘC DUY NHẤT QUAN TRỌNG

| Bảng | Ràng buộc / chỉ mục | Lý do |
|---|---|---|
| `Store` | `webhookKey` duy nhất | Định tuyến webhook |
| `User` | `email` duy nhất toàn hệ thống; (`storeId`, `username`) duy nhất; đều chỉ xét bản ghi chưa xóa | `D7` |
| `AccountTransaction` | (`refType`, `refId`, `accountId`) duy nhất khi `refType = 'ACCOUNT_TRANSFER'` (chỉ mục từng phần `uq_account_txn_transfer_once`, migration `j4f6b8d0e2a4_account_transfer_once`) | Mỗi lần chuyển quỹ đúng một dòng `TRANSFER_OUT` và một dòng `TRANSFER_IN`; chống ghi lặp (chủ dự án chốt 2026-10-29) |
| `Account` | (`bankCode`, `accountNumber`) duy nhất toàn hệ thống cho BANK chưa đóng | Webhook xác định cửa hàng |
| `Product` | (`storeId`, `lower(sku)`) và (`storeId`, `lower(barcode)`) duy nhất, chưa xóa; **không phân biệt hoa thường**, chốt ở tầng cơ sở dữ liệu bằng chỉ mục unique từng phần theo `lower()` (migration `h2c4e6a8b0d1`: trước khi áp dụng phải kiểm tra không còn dữ liệu trùng, dùng `python check_product_code_duplicates.py`) | Quét mã, nhập hàng |
| `InventoryBatch` | (`storeId`, `productId`, `batchCode`) duy nhất; (`productId`, `expiryDate`) | FEFO |
| `Invoice` | (`storeId`, `invoiceCode`) duy nhất khi đã cấp | Mã hóa đơn |
| `Invoice`, `InvoiceDetail` (tra cứu bảo hành M6, **khuyến nghị**; tên chỉ mục do Dev chốt) | Chỉ mục theo `lower(serialNumber)` (ví dụ chỉ mục biểu thức từng phần khi `serialNumber` khác null) để tra serial không phân biệt hoa thường rồi nối `Invoice` theo `storeId`; mã hóa đơn không phân biệt hoa thường theo cửa hàng, ví dụ (`storeId`, `lower(invoiceCode)`) hoặc chuẩn hóa chuỗi tra nếu mã luôn chữ hoa (`invoiceCodeFormat` cấu hình được nên chưa chắc); SĐT dùng chỉ mục duy nhất `Customer` (`storeId`, `phone`) hiện có, cần kiểm dữ liệu cũ chưa chuẩn hóa | Tra cứu bảo hành không phân biệt hoa thường mà không quét toàn bảng `InvoiceDetail` (chủ dự án chốt 2026-10-30; m6-spec 6.7) |
| `Payment` | (`storeId`, `transferCode`) duy nhất khi có | Khớp webhook |
| `BankTransaction` | (`accountId`, `sourceTransactionId`) duy nhất | Idempotent |
| `Reconciliation` | `bankTransactionId` duy nhất | Một kết quả hiện hành |
| `SupplierDebt` | `importReceiptId` duy nhất | Một nợ cho một phiếu |
| `TaxCategory` | (`code`, `effectiveFrom`) duy nhất | Tra theo ngày |
| `TaxData` | (`storeId`, `reportingPeriod`, `version`) duy nhất | Phiên bản kỳ thuế |
| `StoreSubscription` | `storeId` duy nhất | Một thuê bao hiện hành |
| Mọi bảng nghiệp vụ | Chỉ mục `storeId` đứng đầu trong các chỉ mục truy vấn thường dùng | Cách ly và hiệu năng |

---

## 7. CẤU HÌNH CỬA HÀNG (`Store.settings`)

Lưu trong cột `Store.settings` (jsonb), mỗi khóa dưới đây là một thuộc tính. **Khóa lưu và gửi qua API theo `snake_case`** (`D18`): `pending_payment_timeout_minutes`, `manual_discount_max_percent`, `refund_approval_threshold`, `near_expiry_days`, `loyalty_earn_per_amount`, `loyalty_redeem_value`, `invoice_code_format`, `receipt`, `manual_confirm_review_hours`, `bank_import_mapping`; bảng dưới giữ tên camelCase làm tên logic.

| Khóa | Kiểu | Mặc định | Nghĩa |
|---|---|---|---|
| `pendingPaymentTimeoutMinutes` | số | 15 | Hạn chờ khoản chuyển khoản (`BR-POS-07`) |
| `manualDiscountMaxPercent` | số | `[CẦN DUYỆT]` | Giảm giá thủ công tối đa |
| `refundApprovalThreshold` | số (VNĐ) | 0 (tắt) | Ngưỡng hoàn tiền phải duyệt (`BR-RET-07`) |
| `nearExpiryDays` | số | 30 | Ngưỡng cảnh báo cận hạn |
| `loyaltyEarnPerAmount` | số (VNĐ) | `[CẦN DUYỆT]` | Bao nhiêu VNĐ được 1 điểm |
| `loyaltyRedeemValue` | số (VNĐ) | `[CẦN DUYỆT]` | 1 điểm quy đổi bao nhiêu VNĐ |
| `invoiceCodeFormat` | chuỗi | `[CẦN DUYỆT]` | Định dạng mã hóa đơn |
| `receipt` | json | — | Đầu trang, chân trang, thông tin cửa hàng trên biên lai chia sẻ dạng ảnh/PDF |
| `manualConfirmReviewHours` | số | 48 | Quá giờ này khoản xác nhận thủ công vào danh sách rà soát (`BR-POS-08`) |

---

## 8. LƯU TRỮ, XÓA & NHẬT KÝ

* **Không xóa vật lý** dữ liệu kế toán: hóa đơn, thanh toán, đổi trả, phiếu nhập, nợ, sổ kho, sổ cái tiền, đối soát, dữ liệu thuế. `[XÁC MINH]` thời hạn lưu trữ bắt buộc.
* **Xóa mềm** (`deletedAt`): người dùng, sản phẩm, nhà cung cấp, khách hàng.
* **Chỉ ghi thêm:** `OperationHistory`, `StockMovement`, `AccountTransaction`, `SubscriptionEvent`.
* **Thuê bao hết hạn:** dữ liệu giữ nguyên, chỉ chuyển chế độ chỉ đọc (`BR-SUB-03`).

---

## 9. THAY ĐỔI SO VỚI BẢN 1.x

**Quy ước:** khóa chính `varchar(255)` → `uuid`; tiền `DECIMAL(18,2)` → `bigint` VNĐ; thuế suất phần trăm (1.0) → thập phân (0.0100); thời gian `datetime` → `timestamptz` kèm quy tắc giờ Việt Nam; trạng thái chuỗi → `enum`.

**Bảng mới (7):** `AccountTransaction`, `StockMovement`, `Plan`, `PlanFeature`, `StoreSubscription`, `SubscriptionEvent`, `UsageCounter`.

**Đã cân nhắc và không thêm / hoãn:** `UserActivationToken` (ADMIN tạo thẳng tài khoản), `RefreshToken` (mã nguồn hiện không có; token 24 giờ + `User.tokenVersion`), `AccountTransfer`, `LoyaltyTransaction`, `TaxRule` (ngưỡng nằm trong cấu hình hệ thống), `TaxDataLine`, `BankStatementImport`, `IdempotencyRecord`, `StoreSetting` (thay bằng `Store.settings`), `Device`, `AiConversation`, `AiMessage` `[HOÃN]`.

**Thay đổi đáng chú ý:**
| Bảng | Thay đổi | Lý do |
|---|---|---|
| `Store` | Thêm nhóm ngành mặc định, kỳ khai, múi giờ, khóa webhook, `settings` | Thuế, webhook riêng, cấu hình |
| `User` | Thêm `permissions`, `mustChangePassword`, `tokenVersion`, khóa tạm; `email` bắt buộc và duy nhất toàn hệ thống (đăng nhập); `username` duy nhất theo cửa hàng (hiện duy nhất toàn hệ thống); trạng thái `ACTIVE/LOCKED` | Ủy quyền, `D7` |
| `Account` | `isActive` → `status` (ACTIVE/INACTIVE/CLOSED); thêm `openingBalance`, `allowNegative`, `isDefault`, `feeRate`, mã ngân hàng, chủ tài khoản, chi nhánh | Sổ quỹ đầy đủ, tạo QR |
| `Product` | Bỏ `vatTaxRate`, `pitTaxRate`; thêm `taxCategoryCode`, `averageCost`, `deletedAt` | Thuế theo nhóm ngành có phiên bản; giá vốn |
| `Invoice` | Thêm trạng thái `PENDING_PAYMENT`, `completedAt`, `returnStatus`, tách các khoản giảm | Thanh toán chuyển khoản chờ xác nhận; kỳ thuế |
| `InvoiceDetail` | Thêm `lineType`, `listPrice`, `taxCategoryCode`; `warrantyMonths` → `warrantyDays` (bỏ trùng); `parentComboItemId` → `parentDetailId`; thêm `returnedQuantity` | Combo không tính trùng, một đơn vị bảo hành |
| `Payment` | Thêm `transferCode`, `confirmationSource`, `expiresAt`, tiền khách đưa/thừa; trạng thái mới | Đối soát theo từng khoản thanh toán |
| `Reconciliation` | Liên kết `Payment` thay vì chỉ `Invoice`; thêm số tiền kỳ vọng/thực tế/chênh lệch, hành động xử lý; kết quả `UNDERPAID/OVERPAID/...` | Chia thanh toán đối soát đúng |
| `BankTransaction` | Thêm nhà cung cấp, đối tác, dữ liệu thô, `importBatchId`; duy nhất theo (tài khoản, mã nguồn) | Idempotent, truy vết |
| `StockAdjustment` | Thêm loại `COUNT/OPENING_BALANCE`, người duyệt, trạng thái `DRAFT→APPROVED`; chi tiết thêm `countedAt` | Chênh lệch tại thời điểm đếm |
| `ReturnOrder(Detail)` | Liên kết `invoiceDetailId`, cờ `restock`, người duyệt, trạng thái chờ duyệt | Đổi trả theo dòng, hàng hỏng |
| `Voucher` | Thêm điều kiện có cấu trúc, số lượt dùng | Thay thế trường văn bản |
| `Category` | Thêm `deletedAt`, tên duy nhất theo cửa hàng; **không** thêm cấp cha (`D17`) | Giữ đơn giản ở V1 |
| `TaxCategory` | Đã có trong mã nguồn; thêm `effectiveFrom/To`, căn cứ pháp lý, dấu xác minh | Đổi luật không sửa mã |
| `TaxData` (`TaxDeclaration`) | Thêm `version`, `status`, `ruleSnapshot`, danh sách rà soát, `lines` | Chốt kỳ, tái hiện |
| `OperationHistory` | Thêm `storeId`, mã máy, địa chỉ IP, trước/sau | Kiểm toán |
| `ExpenseCategory` | Thêm `isTaxDeductible`, `status` (`ACTIVE`/`INACTIVE`), ràng buộc duy nhất (`storeId`, `type`, `lower(name)`) | Chi phí được trừ |
| `Expense` | Bỏ `paymentMethod` (suy từ tài khoản), thêm `expenseCode`, `status`, `voidedAt`, `voidedBy`, `voidReason`, `isTaxDeductible`, `requestHash` | Đơn giản hóa; hủy phiếu; chống lặp |

**Việc cần làm sau khi duyệt (chưa thực hiện):** đối chiếu mã nguồn nhóm người dùng, tài khoản với lược đồ này; lập kế hoạch migration cho phần còn lại.

---

## 10. NHẬT KÝ THAY ĐỔI
| Phiên bản | Ngày | Thay đổi |
|---|---|---|
| 2.0 (nháp) | 2026-10-02 | Viết lại toàn bộ theo SYSTEM_SPECIFICATION 2.0: enum tập trung, sổ kho và sổ cái tiền, đối soát theo `Payment`, hóa đơn chờ thanh toán, thuế theo nhóm ngành có phiên bản, thuê bao; thêm bất biến, ma trận ghi bảng, chỉ mục duy nhất, cấu hình cửa hàng; bỏ phần mô tả từng trường lặp lại DBML |
| 2.1 (nháp) | 2026-10-02 | Thu gọn theo góp ý: bỏ hoặc hoãn 13 bảng (kích hoạt, refresh token, chuyển quỹ, điểm tích lũy, quy tắc thuế, dòng thuế, nhập sao kê, idempotency, cấu hình, thiết bị, hội thoại AI); đăng nhập bằng email; `username` theo cửa hàng; thêm `Store.settings`, `TaxData.lines`, `BankTransaction.importBatchId` |
| 2.2 (nháp) | 2026-10-02 | Đồng bộ với hướng chỉ dùng điện thoại: biên lai là ảnh/PDF; ghi chú bảng thiết bị gắn với thông báo đẩy |
| 2.3 (nháp) | 2026-10-02 | Đồng bộ với quyết định đã chốt: thêm `User.tokenVersion` (D8), thêm `TaxThreshold` (ngưỡng thuế theo hiệu lực), bỏ `Invoice.offlineCode`/`clientCreatedAt` vì V1 chỉ online |
| 2.4 (nháp) | 2026-10-02 | Bỏ `TaxThreshold` (ngưỡng nằm trong cấu hình hệ thống); số dư tài khoản ngân hàng là số dư sổ sách (phần hoãn đối soát đã được thu hẹp ở 2.5) |
| 2.5 (nháp) | 2026-10-02 | Sửa phạm vi hoãn: nhóm bảng đối soát **được tạo ở V1** (nhập sao kê Excel/CSV thủ công); chỉ hoãn webhook và đồng bộ số dư qua API ngân hàng. Ghi chú nguồn `sourceTransactionId` sinh từ băm và `Store.settings.bankImportMapping` |
| 2.6 (nháp) | 2026-10-05 | Chốt `D17`: danh mục một cấp (bỏ `parentCategoryId`, bỏ bảng `CategoryDetail`, thêm `Product.categoryId`, `Category.deletedAt`); chốt `D18`: JSON và tham số truy vấn của API dùng `snake_case`. Còn **36 bảng** |
| 2.7 (nháp) | 2026-10-30 | M6: ghi chú `InvoiceDetail.serialNumber` tối đa 100 ký tự và chỉ mục `(productId, serialNumber)` không phục vụ tra cứu không phân biệt hoa thường (khuyến nghị chỉ mục theo `lower(serialNumber)`, mã hóa đơn không phân biệt hoa thường theo cửa hàng, tên do Dev chốt); `InvoiceDetail` không có `storeId` nên nối `Invoice` để cách ly (mục 3.6); `Customer.phone` chuẩn hóa khi ghi; mục 6 thêm dòng chỉ mục khuyến nghị cho M6 |
| 2.7 (nháp) | 2026-10-29 | M9 vòng 2: `AccountTransaction` thêm chỉ mục duy nhất một phần `uq_account_txn_transfer_once` (`refType`, `refId`, `accountId`) khi `refType = 'ACCOUNT_TRANSFER'`; mục 6; thêm I-17 |
| 2.7 (nháp) | 2026-10-28 | M9: `account_txn_type` đổi `EXPENSE`/`OTHER_INCOME` thành `EXPENSE_OUT`/`INCOME_IN` (khớp mã); `refType` thêm `EXPENSE_VOID`; `ExpenseCategory` thêm duy nhất tên và ghi chú `status`; `Expense` thêm `isTaxDeductible`, `requestHash`, kiểm `amount`, định dạng mã `PC`/`PT`, chỉ mục thời gian; thêm I-16; cập nhật ma trận ghi và mục 9; ghi chú `audit_logs` |
| 1.x | — | Bản gốc |

# TÀI LIỆU ĐẶC TẢ CƠ SỞ DỮ LIỆU (DATABASE SPECIFICATION)
## HỆ THỐNG QUẢN LÝ BÁN HÀNG, ĐỐI SOÁT DOANH THU, BẢO HÀNH VÀ HỖ TRỢ KÊ KHAI THUẾ HỘ KINH DOANH

---

## MỤC LỤC
1. [Tổng quan kiến trúc dữ liệu](#1-tổng-quan-kiến-trúc-dữ-liệu)
2. [Mã nguồn DBML hoàn chỉnh](#2-mã-nguồn-dbml-hoàn-chỉnh)
3. [Đặc tả chi tiết tất cả các bảng và các trường](#3-đặc-tả-chi-tiết-tất-cả-các-bảng-và-các-trường)
   - [3.1. Phân hệ Cửa hàng & Người dùng (Store, User)](#31-phân-hệ-cửa-hàng--người-dùng)
   - [3.2. Phân hệ Sổ quỹ & Tài khoản thanh toán (Account)](#32-phân-hệ-sổ-quỹ--tài-khoản-thanh-toán)
   - [3.3. Phân hệ Hàng hóa, Combo, Lô & Kiểm kho (Category, Product, ComboComponent, InventoryBatch, StockAdjustment)](#33-phân-hệ-hàng-hóa-combo-lô--kiểm-kho)
   - [3.4. Phân hệ Mua hàng & Nhà cung cấp (Supplier, ImportReceipt, ImportReceiptDetail)](#34-phân-hệ-mua-hàng--nhà-cung-cấp)
   - [3.5. Phân hệ Khách hàng & Khuyến mãi (Customer, Voucher)](#35-phân-hệ-khách-hàng--khuyến-mãi)
   - [3.6. Phân hệ Bán hàng, Bảo hành & Thanh toán (Invoice, InvoiceDetail, Payment)](#36-phân-hệ-bán-hàng-bảo-hành--thanh-toán)
   - [3.7. Phân hệ Đổi trả hàng & Hoàn tiền (ReturnOrder, ReturnOrderDetail)](#37-phân-hệ-đổi-trả-hàng--hoàn-tiền)
   - [3.8. Phân hệ Quản lý Nợ Nhà cung cấp (SupplierDebt, SupplierDebtPayment)](#38-phân-hệ-quản-lý-nợ-nhà-cung-cấp)
   - [3.9. Phân hệ Thu - Chi nội bộ & Sổ quỹ (ExpenseCategory, Expense)](#39-phân-hệ-thu---chi-nội-bộ--sổ-quỹ)
   - [3.10. Phân hệ Đối soát Ngân hàng (BankTransaction, Reconciliation)](#310-phân-hệ-đối-soát-ngân-hàng)
   - [3.11. Phân hệ Kê khai Thuế & Nhật ký hệ thống (TaxData, OperationHistory)](#311-phân-hệ-kê-khai-thuế--nhật-ký-hệ-thống)
4. [Quy tắc nghiệp vụ & Cách thức các bảng phối hợp](#4-quy-tắc-nghiệp-vụ--cách-thức-các-bảng-phối-hợp)

---

## 1. TỔNG QUAN KIẾN TRÚC DỮ LIỆU

Hệ thống được thiết kế theo mô hình **Relational Database (RDBMS)**, chuẩn hóa dữ liệu đạt chuẩn 3NF, hỗ trợ mô hình đa chi nhánh (**Multi-tenancy via `storeId`**) dành riêng cho các Hộ kinh doanh cá thể tại Việt Nam.

### Phạm vi nghiệp vụ đã thống nhất:
1. **Phân quyền chuẩn hóa 3 Role**:
   * `ADMIN`: Toàn quyền quản trị hệ thống, cửa hàng, tài khoản ngân hàng, cấu hình thuế và xem toàn bộ báo cáo doanh thu, lãi lỗ.
   * `MANAGER`: Quản lý kho, duyệt biên bản kiểm kê, quản lý đơn hàng, nhập hàng, theo dõi nợ nhà cung cấp và lập phiếu thu chi.
   * `STAFF`: Nhân viên bán hàng tại quầy (POS), tạo đơn, quét mã vạch, tra cứu bảo hành và tiếp nhận đơn trả hàng.
2. **Chính sách Tiền tệ & Công nợ**:
   * **KHÔNG CHO KHÁCH NỢ**: Khách hàng mua hàng bắt buộc phải thanh toán **đủ 100%** giá trị hóa đơn (tiền mặt, chuyển khoản QR, hoặc chia đôi phương thức). Bỏ hoàn toàn rủi ro nợ xấu từ khách hàng.
   * **CHO PHÉP NỢ NHÀ CUNG CẤP**: Cửa hàng được phép nhập hàng gối đầu từ Nhà cung cấp (`Supplier`), ghi nhận nợ phải trả (`SupplierDebt`), trả góp làm nhiều đợt (`SupplierDebtPayment`) và theo dõi chi tiết hạn thanh toán nợ NCC.

---

## 2. MÃ NGUỒN DBML HOÀN CHỈNH

```dbml
//////////////////////////////////////////////////////////
// SALES MANAGEMENT, REVENUE RECONCILIATION, WARRANTY
// AND TAX MANAGEMENT SUPPORT SYSTEM FOR HOUSEHOLD BUSINESSES
// (SCOPE: 3 ROLES + NO CUSTOMER DEBT + SUPPLIER DEBT ONLY)
//////////////////////////////////////////////////////////

// 1. STORE & USER
Table Store {
  storeId varchar(255) [pk]
  name varchar(255) [not null]
  taxCode varchar(50)
  businessType varchar(100)
  phone varchar(20)
  email varchar(255)
  address varchar(500)
  status varchar(30) [not null, default: 'ACTIVE']
  createdAt datetime [not null]
  updatedAt datetime
}

Table User {
  userId varchar(255) [pk]
  storeId varchar(255) [not null]
  fullName varchar(255) [not null]
  username varchar(100) [not null, unique]
  phone varchar(20)
  email varchar(255)
  password varchar(255) [not null]
  role varchar(30) [not null]          // ADMIN, MANAGER, STAFF
  status varchar(30) [not null, default: 'ACTIVE']
  createdAt datetime [not null]
  updatedAt datetime
}

Table Account {
  accountId varchar(255) [pk]
  storeId varchar(255) [not null]
  name varchar(255) [not null]
  accountType varchar(30) [not null]   // CASH, BANK, E_WALLET
  accountNumber varchar(50)
  bankName varchar(100)
  currentBalance decimal(18,2) [not null, default: 0]
  isActive boolean [not null, default: true]
  createdAt datetime [not null]
}

// 2. PRODUCT, COMBO, BATCH & WARRANTY
Table Category {
  categoryId varchar(255) [pk]
  storeId varchar(255) [not null]
  name varchar(255) [not null]
  description text
  status varchar(30) [not null, default: 'ACTIVE']
  createdAt datetime
  updatedAt datetime
}

Table Product {
  productId varchar(255) [pk]
  storeId varchar(255) [not null]
  sku varchar(100)
  barcode varchar(100)
  name varchar(255) [not null]
  unit varchar(50)
  productType varchar(30) [not null, default: 'GOODS'] // GOODS, SERVICE, COMBO
  isInventoryTracked boolean [not null, default: true]
  purchasePrice decimal(18,2) [not null, default: 0]
  sellingPrice decimal(18,2) [not null, default: 0]
  stockQuantity decimal(18,3) [not null, default: 0]
  minStockAlert decimal(18,3) [default: 0]
  trackWarranty boolean [not null, default: false]
  warrantyDays int [default: 0]
  trackExpiry boolean [not null, default: false]
  vatTaxRate decimal(5,2) [default: 1.0]
  pitTaxRate decimal(5,2) [default: 0.5]
  businessStatus varchar(30) [not null, default: 'ON_SALE']
  createdAt datetime
  updatedAt datetime

  indexes {
    (storeId, barcode)
    (storeId, sku)
  }
}

Table ProductImage {
  id varchar(255) [pk]
  productId varchar(255) [not null]
  imageUrl varchar(1000) [not null]
  isPrimary boolean [default: false]
  createdAt datetime
}

Table CategoryDetail {
  productId varchar(255) [not null]
  categoryId varchar(255) [not null]

  indexes {
    (productId, categoryId) [pk]
  }
}

Table ComboComponent {
  comboComponentId varchar(255) [pk]
  parentProductId varchar(255) [not null]
  componentProductId varchar(255) [not null]
  quantity decimal(18,3) [not null, default: 1]
}

Table InventoryBatch {
  batchId varchar(255) [pk]
  storeId varchar(255) [not null]
  productId varchar(255) [not null]
  batchCode varchar(100) [not null]
  manufacturingDate date
  expiryDate date [not null]
  quantity decimal(18,3) [not null, default: 0]
  createdAt datetime [not null]
}

Table StockAdjustment {
  adjustmentId varchar(255) [pk]
  storeId varchar(255) [not null]
  createdBy varchar(255) [not null]
  adjustmentTime datetime [not null]
  reason text
  status varchar(30) [not null, default: 'COMPLETED']
  createdAt datetime [not null]
}

Table StockAdjustmentDetail {
  id varchar(255) [pk]
  adjustmentId varchar(255) [not null]
  productId varchar(255) [not null]
  batchId varchar(255)
  systemQuantity decimal(18,3) [not null]
  actualQuantity decimal(18,3) [not null]
  diffQuantity decimal(18,3) [not null]
}

// 3. PURCHASING & SUPPLIERS (HỖ TRỢ NỢ NCC)
Table Supplier {
  supplierId varchar(255) [pk]
  storeId varchar(255) [not null]
  name varchar(255) [not null]
  phone varchar(20)
  email varchar(255)
  address varchar(500)
  currentDebt decimal(18,2) [not null, default: 0] // Số nợ shop đang nợ NCC
  note text
  status varchar(30) [not null, default: 'ACTIVE']
  createdAt datetime
  updatedAt datetime
}

Table ImportReceipt {
  importReceiptId varchar(255) [pk]
  storeId varchar(255) [not null]
  supplierId varchar(255) [not null]
  createdBy varchar(255) [not null]
  importTime datetime [not null]
  totalAmount decimal(18,2) [not null, default: 0]
  paidAmount decimal(18,2) [not null, default: 0]  // Đã thanh toán ngay cho NCC
  debtAmount decimal(18,2) [not null, default: 0]  // Còn nợ lại NCC (total - paid)
  status varchar(30) [not null, default: 'COMPLETED']
  note text
  createdAt datetime
  updatedAt datetime
}

Table ImportReceiptDetail {
  importReceiptDetailId varchar(255) [pk]
  importReceiptId varchar(255) [not null]
  productId varchar(255) [not null]
  batchCode varchar(100)
  expiryDate date
  quantity decimal(18,3) [not null]
  purchasePrice decimal(18,2) [not null]
  amount decimal(18,2) [not null]
}

// 4. CUSTOMERS & VOUCHERS (KHÔNG NỢ)
Table Customer {
  customerId varchar(255) [pk]
  storeId varchar(255) [not null]
  name varchar(255) [not null]
  phone varchar(20)
  email varchar(255)
  address varchar(500)
  loyaltyPoints int [default: 0]
  note text
  status varchar(30) [not null, default: 'ACTIVE']
  createdAt datetime
  updatedAt datetime
}

Table Voucher {
  voucherId varchar(255) [pk]
  storeId varchar(255) [not null]
  code varchar(100) [not null]
  name varchar(255)
  discountType varchar(30) [not null]  // PERCENT, FIXED_AMOUNT
  discountValue decimal(18,2) [not null]
  condition text
  startDate datetime
  endDate datetime
  status varchar(30) [not null, default: 'ACTIVE']
  createdAt datetime
  updatedAt datetime

  indexes {
    (storeId, code) [unique]
  }
}

// 5. SALES, WARRANTY & PAYMENTS (THANH TOÁN 100%, KHÔNG NỢ)
Table Invoice {
  invoiceId varchar(255) [pk]
  storeId varchar(255) [not null]
  invoiceCode varchar(100) [not null]
  createdBy varchar(255) [not null]
  customerId varchar(255)
  voucherId varchar(255)
  createdTime datetime [not null]
  totalAmount decimal(18,2) [not null, default: 0]
  discountAmount decimal(18,2) [not null, default: 0]
  paymentAmount decimal(18,2) [not null, default: 0] // Khách phải trả 100%
  paidAmount decimal(18,2) [not null, default: 0]    // Luôn = paymentAmount khi hoàn tất
  status varchar(30) [not null, default: 'COMPLETED']
  note text
  updatedAt datetime

  indexes {
    (storeId, invoiceCode) [unique]
  }
}

Table InvoiceDetail {
  invoiceDetailId varchar(255) [pk]
  invoiceId varchar(255) [not null]
  productId varchar(255) [not null]
  batchId varchar(255)
  parentComboItemId varchar(255)
  quantity decimal(18,3) [not null]
  sellingPrice decimal(18,2) [not null]
  costPrice decimal(18,2) [not null, default: 0]
  discount decimal(18,2) [not null, default: 0]
  amount decimal(18,2) [not null]
  serialNumber varchar(100)
  warrantyMonths int [default: 0]
  warrantyStartDate datetime
  warrantyEndDate datetime
  vatRateSnapshot decimal(5,2) [default: 1.0]
  pitRateSnapshot decimal(5,2) [default: 0.5]
}

Table Payment {
  paymentId varchar(255) [pk]
  invoiceId varchar(255) [not null]
  accountId varchar(255) [not null]
  paymentMethod varchar(50) [not null] // CASH, BANK_TRANSFER, VIETQR, CARD (KHÔNG CÓ DEBT)
  paymentAmount decimal(18,2) [not null]
  paymentTime datetime [not null]
  paymentFee decimal(18,2) [not null, default: 0]
  status varchar(30) [not null, default: 'COMPLETED']
  note text
}

// 6. RETURNS & REFUNDS
Table ReturnOrder {
  returnOrderId varchar(255) [pk]
  storeId varchar(255) [not null]
  invoiceId varchar(255) [not null]
  customerId varchar(255)
  createdBy varchar(255) [not null]
  accountId varchar(255) [not null]
  returnTime datetime [not null]
  totalRefundAmount decimal(18,2) [not null, default: 0]
  refundMethod varchar(50) [not null]  // CASH, BANK_TRANSFER
  reason text
  status varchar(30) [not null, default: 'COMPLETED']
  createdAt datetime [not null]
}

Table ReturnOrderDetail {
  returnDetailId varchar(255) [pk]
  returnOrderId varchar(255) [not null]
  productId varchar(255) [not null]
  quantity decimal(18,3) [not null]
  refundPrice decimal(18,2) [not null]
  amount decimal(18,2) [not null]
}

// 7. SUPPLIER DEBTS (CHỈ QUẢN LÝ NỢ NHÀ CUNG CẤP)
Table SupplierDebt {
  debtId varchar(255) [pk]
  storeId varchar(255) [not null]
  supplierId varchar(255) [not null]
  importReceiptId varchar(255) [not null]
  totalAmount decimal(18,2) [not null]
  paidAmount decimal(18,2) [not null, default: 0]
  remainAmount decimal(18,2) [not null]
  dueDate datetime
  status varchar(30) [not null, default: 'UNPAID'] // UNPAID, PARTIAL, PAID
  note text
  createdAt datetime [not null]
  updatedAt datetime
}

Table SupplierDebtPayment {
  paymentId varchar(255) [pk]
  debtId varchar(255) [not null]
  accountId varchar(255) [not null]    // Trả nợ từ két tiền mặt hay tài khoản nào
  paidAmount decimal(18,2) [not null]
  paymentMethod varchar(50) [not null] // CASH, BANK_TRANSFER
  paymentTime datetime [not null]
  note text
}

// 8. EXPENSES & CASHBOOK
Table ExpenseCategory {
  categoryId varchar(255) [pk]
  storeId varchar(255) [not null]
  name varchar(255) [not null]
  type varchar(30) [not null, default: 'EXPENSE'] // EXPENSE, OTHER_INCOME
  createdAt datetime [not null]
}

Table Expense {
  expenseId varchar(255) [pk]
  storeId varchar(255) [not null]
  categoryId varchar(255) [not null]
  accountId varchar(255) [not null]
  createdBy varchar(255) [not null]
  amount decimal(18,2) [not null]
  paymentMethod varchar(50) [not null]
  expenseTime datetime [not null]
  recipientName varchar(255)
  description text
  createdAt datetime [not null]
}

// 9. BANK RECONCILIATION
Table BankTransaction {
  bankTransactionId varchar(255) [pk]
  storeId varchar(255) [not null]
  accountId varchar(255) [not null]
  sourceTransactionId varchar(255) [not null]
  transactionTime datetime [not null]
  amount decimal(18,2) [not null]
  description text
  transactionType varchar(30) [not null]
  status varchar(30) [not null]
  dataSource varchar(100)
  importedAt datetime [not null]
  createdAt datetime

  indexes {
    (storeId, sourceTransactionId) [unique]
  }
}

Table Reconciliation {
  reconciliationId varchar(255) [pk]
  storeId varchar(255) [not null]
  invoiceId varchar(255) [not null]
  bankTransactionId varchar(255) [not null]
  reconciliationTime datetime [not null]
  result varchar(50) [not null]
  discrepancyReason text
  processedBy varchar(255)
  processedAt datetime
  processingStatus varchar(30) [not null, default: 'CONFIRMED']
  note text
  createdAt datetime
  updatedAt datetime
}

// 10. TAX & AUDIT
Table TaxData {
  taxDataId varchar(255) [pk]
  storeId varchar(255) [not null]
  reportingPeriod varchar(50)
  startDate date [not null]
  endDate date [not null]
  totalRevenue decimal(18,2) [not null, default: 0]
  vatTaxAmount decimal(18,2) [not null, default: 0]
  pitTaxAmount decimal(18,2) [not null, default: 0]
  totalPurchaseAmount decimal(18,2) [not null, default: 0]
  totalExpenseAmount decimal(18,2) [not null, default: 0]
  totalRefundAmount decimal(18,2) [not null, default: 0]
  totalOrders int [not null, default: 0]
  totalTransactions int [not null, default: 0]
  unreconciledValue decimal(18,2) [not null, default: 0]
  discrepancyValue decimal(18,2) [not null, default: 0]
  dataToReview text
  aggregationStatus varchar(30) [not null, default: 'NEW']
  createdAt datetime [not null]
  createdBy varchar(255) [not null]
}

Table OperationHistory {
  historyId varchar(255) [pk]
  userId varchar(255) [not null]
  feature varchar(100) [not null]
  actionType varchar(50) [not null]
  objectType varchar(100)
  objectId varchar(255)
  performedAt datetime [not null]
  changeContent text
}

// RELATIONSHIPS
Ref: Store.storeId < User.storeId
Ref: Store.storeId < Account.storeId
Ref: Store.storeId < Category.storeId
Ref: Store.storeId < Product.storeId
Ref: Store.storeId < Supplier.storeId
Ref: Store.storeId < Customer.storeId
Ref: Store.storeId < Voucher.storeId
Ref: Store.storeId < BankTransaction.storeId
Ref: Store.storeId < Reconciliation.storeId
Ref: Store.storeId < TaxData.storeId
Ref: Store.storeId < SupplierDebt.storeId
Ref: Store.storeId < ExpenseCategory.storeId
Ref: Store.storeId < Expense.storeId
Ref: Store.storeId < ReturnOrder.storeId
Ref: Store.storeId < StockAdjustment.storeId
Ref: Store.storeId < InventoryBatch.storeId

Ref: Category.categoryId < CategoryDetail.categoryId
Ref: Product.productId < CategoryDetail.productId
Ref: Product.productId < ProductImage.productId
Ref: Product.productId < ComboComponent.parentProductId
Ref: Product.productId < ComboComponent.componentProductId
Ref: Product.productId < InventoryBatch.productId

Ref: Supplier.supplierId < ImportReceipt.supplierId
Ref: User.userId < ImportReceipt.createdBy
Ref: ImportReceipt.importReceiptId < ImportReceiptDetail.importReceiptId
Ref: Product.productId < ImportReceiptDetail.productId

Ref: User.userId < Invoice.createdBy
Ref: Customer.customerId < Invoice.customerId
Ref: Voucher.voucherId < Invoice.voucherId
Ref: Invoice.invoiceId < InvoiceDetail.invoiceId
Ref: Product.productId < InvoiceDetail.productId
Ref: InventoryBatch.batchId < InvoiceDetail.batchId
Ref: InvoiceDetail.invoiceDetailId < InvoiceDetail.parentComboItemId
Ref: Invoice.invoiceId < Payment.invoiceId
Ref: Account.accountId < Payment.accountId

Ref: Invoice.invoiceId < ReturnOrder.invoiceId
Ref: Customer.customerId < ReturnOrder.customerId
Ref: User.userId < ReturnOrder.createdBy
Ref: Account.accountId < ReturnOrder.accountId
Ref: ReturnOrder.returnOrderId < ReturnOrderDetail.returnOrderId
Ref: Product.productId < ReturnOrderDetail.productId

// Nợ Nhà cung cấp
Ref: Supplier.supplierId < SupplierDebt.supplierId
Ref: ImportReceipt.importReceiptId < SupplierDebt.importReceiptId
Ref: SupplierDebt.debtId < SupplierDebtPayment.debtId
Ref: Account.accountId < SupplierDebtPayment.accountId

Ref: ExpenseCategory.categoryId < Expense.categoryId
Ref: Account.accountId < Expense.accountId
Ref: User.userId < Expense.createdBy

Ref: User.userId < StockAdjustment.createdBy
Ref: StockAdjustment.adjustmentId < StockAdjustmentDetail.adjustmentId
Ref: Product.productId < StockAdjustmentDetail.productId
Ref: InventoryBatch.batchId < StockAdjustmentDetail.batchId

Ref: Account.accountId < BankTransaction.accountId
Ref: Invoice.invoiceId < Reconciliation.invoiceId
Ref: BankTransaction.bankTransactionId < Reconciliation.bankTransactionId
Ref: User.userId < Reconciliation.processedBy

Ref: User.userId < TaxData.createdBy
Ref: User.userId < OperationHistory.userId
```

---

## 3. ĐẶC TẢ CHI TIẾT TẤT CẢ CÁC BẢNG VÀ CÁC TRƯỜNG

### 3.1. Phân hệ Cửa hàng & Người dùng
#### Bảng `Store` (Hộ kinh doanh / Chi nhánh)
* **Công dụng**: Lưu thông tin pháp lý của hộ kinh doanh. Đóng vai trò là gốc phân vùng dữ liệu (`storeId`) cho kiến trúc Multi-tenant.
* **Các trường**:
  * `storeId` (PK, varchar(255)): Định danh duy nhất của cửa hàng.
  * `name` (varchar(255), not null): Tên hộ kinh doanh (VD: Hộ kinh doanh Hoàng Long).
  * `taxCode` (varchar(50)): Mã số thuế đăng ký của hộ kinh doanh.
  * `businessType` (varchar(100)): Nhóm ngành nghề kinh doanh theo TT 40 (VD: Bán lẻ đồ điện tử).
  * `phone`, `email`, `address`: Thông tin liên hệ và địa chỉ kinh doanh.
  * `status` (varchar(30)): Trạng thái hoạt động (`ACTIVE`, `SUSPENDED`).
  * `createdAt`, `updatedAt`: Dấu vết thời gian tạo và cập nhật.

#### Bảng `User` (Người dùng hệ thống - Đã chuẩn hóa 3 Role)
* **Công dụng**: Quản lý tài khoản đăng nhập và phân quyền truy cập hệ thống.
* **Các trường**:
  * `userId` (PK, varchar(255)): Định danh người dùng.
  * `storeId` (FK, varchar(255)): Thuộc về cửa hàng nào.
  * `fullName` (varchar(255)): Họ và tên nhân viên.
  * `username` (varchar(100), unique): Tên đăng nhập.
  * `password` (varchar(255)): Mật khẩu đã được băm an toàn (bcrypt/argon2).
  * `role` (varchar(30)): Vai trò người dùng:
    * `ADMIN`: Toàn quyền quản trị hệ thống, xem báo cáo lời lỗ, quản lý tài khoản ngân hàng và cấu hình thuế.
    * `MANAGER`: Quản lý kho, duyệt kiểm kho, quản lý nhập hàng, theo dõi nợ nhà cung cấp và lập phiếu thu chi.
    * `STAFF`: Nhân viên bán hàng tại quầy (POS), tạo đơn, quét mã vạch, tra cứu bảo hành và tiếp nhận đơn trả hàng.
  * `status` (varchar(30)): Trạng thái tài khoản (`ACTIVE`, `LOCKED`).
  * `createdAt`, `updatedAt`: Dấu vết thời gian.

---

### 3.2. Phân hệ Sổ quỹ & Tài khoản thanh toán
#### Bảng `Account` (Sổ quỹ tiền mặt & Tài khoản ngân hàng)
* **Công dụng**: Theo dõi trực tiếp dòng tiền chảy vào/ra, phục vụ lập Sổ quỹ tiền mặt (Mẫu S1-HKD theo TT 88).
* **Các trường**:
  * `accountId` (PK, varchar(255)): Định danh nguồn tiền.
  * `storeId` (FK): Khóa ngoại cửa hàng.
  * `name` (varchar(255)): Tên tài khoản (VD: "Két tiền mặt quầy", "Techcombank chính").
  * `accountType` (varchar(30)): Loại tài khoản (`CASH` - tiền mặt, `BANK` - tài khoản ngân hàng, `E_WALLET` - ví điện tử).
  * `accountNumber` (varchar(50)): Số tài khoản ngân hàng (nếu là BANK).
  * `bankName` (varchar(100)): Tên ngân hàng thụ hưởng (VD: Techcombank, MBBank).
  * `currentBalance` (decimal(18,2)): Số dư thực tế khả dụng. Mọi giao dịch bán hàng, thu tiền, trả nợ NCC, chi tiền đều cập nhật trường này.
  * `isActive` (boolean): Trạng thái kích hoạt.
  * `createdAt`: Thời gian tạo.

---

### 3.3. Phân hệ Hàng hóa, Combo, Lô & Kiểm kho
#### Bảng `Category` & `CategoryDetail`
* **Công dụng**: Phân loại sản phẩm theo danh mục đa cấp. Quan hệ nhiều - nhiều giữa `Product` và `Category` thông qua `CategoryDetail`.
* **Các trường `Category`**: `categoryId`, `storeId`, `name`, `description`, `status`, `createdAt`, `updatedAt`.
* **Các trường `CategoryDetail`**: `productId`, `categoryId` (Khóa chính kết hợp).

#### Bảng `Product` (Sản phẩm, Dịch vụ & Combo)
* **Công dụng**: Bảng trung tâm chứa toàn bộ hàng hóa kinh doanh.
* **Các trường**:
  * `productId` (PK, varchar(255)): Mã sản phẩm.
  * `storeId` (FK): Cửa hàng quản lý.
  * `sku` (varchar(100)): Mã quản lý kho nội bộ.
  * `barcode` (varchar(100)): Mã vạch để quét camera / máy quét bán hàng.
  * `name` (varchar(255)): Tên sản phẩm.
  * `unit` (varchar(50)): Đơn vị tính (Cái, Hộp, Kg, Bộ...).
  * `productType` (varchar(30)):
    * `GOODS`: Hàng vật lý thông thường (quản lý tồn kho).
    * `SERVICE`: Hàng dịch vụ (VD: công sửa chữa, phí cài đặt - `isInventoryTracked = false`, không trừ kho).
    * `COMBO`: Bộ combo gồm nhiều linh kiện con (tồn kho phụ thuộc vào linh kiện con).
  * `isInventoryTracked` (boolean): Có quản lý tồn kho không.
  * `purchasePrice`, `sellingPrice`: Giá vốn chuẩn và giá bán niêm yết.
  * `stockQuantity`: Số lượng tồn kho hiện tại (được tính từ nhập hàng, bán hàng, trả hàng và kiểm kê).
  * `minStockAlert`: Ngưỡng tồn kho tối thiểu để gửi cảnh báo nhập hàng.
  * `trackWarranty` (boolean): Cờ xác định sản phẩm có được bảo hành không.
  * `warrantyDays` (int): Số ngày bảo hành quy định (VD: 365 ngày).
  * `trackExpiry` (boolean): Cờ xác định sản phẩm có quản lý HSD không (thuốc, thực phẩm).
  * `vatTaxRate`, `pitTaxRate`: Tỷ lệ % thuế GTGT và TNCN áp dụng theo ngành nghề (TT 40).
  * `businessStatus`: Trạng thái kinh doanh (`ON_SALE`, `STOP_SELLING`).

#### Bảng `ProductImage` (Hình ảnh sản phẩm)
* **Công dụng**: Lưu trữ link ảnh đại diện và ảnh chi tiết sản phẩm.
* **Các trường**: `id`, `productId`, `imageUrl`, `isPrimary` (ảnh chính đại diện), `createdAt`.

#### Bảng `ComboComponent` (Linh kiện cấu thành của Combo)
* **Công dụng**: Giải quyết quan hệ N-N tự thân của `Product`. Định nghĩa 1 combo gồm những linh kiện con nào và số lượng bao nhiêu.
* **Các trường**:
  * `comboComponentId` (PK): Mã dòng cấu hình.
  * `parentProductId`: ID của sản phẩm Combo cha.
  * `componentProductId`: ID của sản phẩm con cấu thành.
  * `quantity`: Số lượng linh kiện con cần dùng cho 1 đơn vị combo.

#### Bảng `InventoryBatch` (Lô hàng & Hạn sử dụng)
* **Công dụng**: Quản lý xuất kho theo cơ chế FEFO (First Expired, First Out - hàng hết hạn trước xuất trước).
* **Các trường**:
  * `batchId` (PK): Mã định danh lô hàng.
  * `storeId`, `productId`: Thuộc sản phẩm nào.
  * `batchCode`: Số lô sản xuất (in trên bao bì).
  * `manufacturingDate`: Ngày sản xuất.
  * `expiryDate`: Ngày hết hạn sử dụng.
  * `quantity`: Số lượng tồn riêng của lô này.

#### Bảng `StockAdjustment` & `StockAdjustmentDetail` (Phiếu kiểm kho)
* **Công dụng**: Biên bản kiểm kê định kỳ, ghi nhận chênh lệch giữa tồn máy tính và tồn thực tế trên kệ để giải trình chi phí hao hụt với cơ quan thuế.
* **Các trường `StockAdjustment`**: `adjustmentId`, `storeId`, `createdBy`, `adjustmentTime`, `reason`, `status`, `createdAt`.
* **Các trường `StockAdjustmentDetail`**: `id`, `adjustmentId`, `productId`, `batchId`, `systemQuantity` (tồn máy), `actualQuantity` (tồn đếm thực tế), `diffQuantity` (chênh lệch thừa/thiếu).

---

### 3.4. Phân hệ Mua hàng & Nhà cung cấp (HỖ TRỢ NỢ NCC)
#### Bảng `Supplier` (Nhà cung cấp)
* **Công dụng**: Quản lý thông tin đối tác và `currentDebt` (khoản nợ cửa hàng đang nợ NCC).
* **Các trường**: `supplierId`, `storeId`, `name`, `phone`, `email`, `address`, `currentDebt`, `note`, `status`, `createdAt`, `updatedAt`.

#### Bảng `ImportReceipt` & `ImportReceiptDetail` (Phiếu nhập kho)
* **Công dụng**: Chứng từ nhập hàng hóa, làm tăng tồn kho `Product.stockQuantity` và tạo mới các lô `InventoryBatch`.
* **Các trường `ImportReceipt`**:
  * `importReceiptId` (PK): Mã phiếu nhập kho.
  * `storeId`, `supplierId`, `createdBy`, `importTime`: Thông tin chứng từ.
  * `totalAmount`: Tổng giá trị lô hàng nhập về.
  * `paidAmount`: Số tiền đã thanh toán ngay cho NCC.
  * `debtAmount`: Số tiền còn nợ lại NCC (`totalAmount - paidAmount`). Tự động sinh bản ghi vào `SupplierDebt`.
  * `status`: `COMPLETED`, `CANCELLED`.
  * `note`, `createdAt`, `updatedAt`.
* **Các trường `ImportReceiptDetail`**: `importReceiptDetailId`, `importReceiptId`, `productId`, `batchCode`, `expiryDate`, `quantity`, `purchasePrice`, `amount`.

---

### 3.5. Phân hệ Khách hàng & Khuyến mãi (KHÔNG CÔNG NỢ)
#### Bảng `Customer` (Khách hàng)
* **Công dụng**: Quản lý khách quen, `loyaltyPoints` (tích điểm đổi quà) và thông tin liên hệ. **Không quản lý công nợ khách**.
* **Các trường**: `customerId`, `storeId`, `name`, `phone`, `email`, `address`, `loyaltyPoints`, `note`, `status`, `createdAt`, `updatedAt`.

#### Bảng `Voucher` (Mã giảm giá)
* **Công dụng**: Khuyến mãi theo % (`PERCENT`) hoặc số tiền cố định (`FIXED_AMOUNT`), có điều kiện đơn hàng tối thiểu và thời hạn áp dụng.
* **Các trường**: `voucherId`, `storeId`, `code`, `name`, `discountType`, `discountValue`, `condition`, `startDate`, `endDate`, `status`, `createdAt`, `updatedAt`.

---

### 3.6. Phân hệ Bán hàng, Bảo hành & Thanh toán (THANH TOÁN 100%, KHÔNG NỢ)
#### Bảng `Invoice` (Hóa đơn bán hàng)
* **Công dụng**: Chứa thông tin tổng quát của một giao dịch bán hàng.
* **Các trường**:
  * `invoiceId` (PK): Định danh hóa đơn.
  * `storeId`, `invoiceCode` (unique): Mã hiển thị hóa đơn (VD: HD2026-0001).
  * `createdBy`, `customerId`, `voucherId`, `createdTime`: Thông tin giao dịch.
  * `totalAmount`: Tổng tiền nguyên giá sản phẩm.
  * `discountAmount`: Số tiền chiết khấu / giảm giá voucher.
  * `paymentAmount`: Tiền khách cần phải trả (`totalAmount - discountAmount`). Khách phải thanh toán **đủ 100%**.
  * `paidAmount`: Thực tế khách đã thanh toán (luôn bằng `paymentAmount` khi hoàn tất đơn).
  * `status`: `COMPLETED`, `CANCELLED`, `REFUNDED`.
  * `note`, `updatedAt`.

#### Bảng `InvoiceDetail` (Dòng chi tiết hóa đơn & Bảo hành)
* **Công dụng**: Lưu từng mặt hàng xuất bán, mốc bảo hành và snapshot thuế suất.
* **Các trường**:
  * `invoiceDetailId` (PK): Mã dòng hóa đơn.
  * `invoiceId`, `productId`, `batchId`: Thông tin sản phẩm và lô hàng xuất bán.
  * `parentComboItemId`: Liên kết linh kiện con với dòng combo cha trên hóa đơn.
  * `quantity`, `sellingPrice`, `costPrice`, `discount`, `amount`: Số liệu giá và doanh số.
  * `serialNumber`: Số Serial/IMEI tra cứu bảo hành của từng chiếc máy bán ra.
  * `warrantyMonths`, `warrantyStartDate`, `warrantyEndDate`: Mốc thời gian hiệu lực bảo hành.
  * `vatRateSnapshot`, `pitRateSnapshot`: Lưu cứng tỷ lệ thuế tại thời điểm chốt đơn để phục vụ quyết toán thuế sau này.

#### Bảng `Payment` (Giao dịch thanh toán)
* **Công dụng**: Quan hệ 1-N với `Invoice`. Cho phép một đơn hàng thanh toán chia đôi phương thức (Split payment: nửa tiền mặt, nửa quét QR). **Không có phương thức ghi nợ**.
* **Các trường**:
  * `paymentId` (PK): Mã giao dịch thanh toán.
  * `invoiceId` (FK): Thuộc về hóa đơn nào.
  * `accountId` (FK): Tiền chảy vào tài khoản ngân hàng nào hay két tiền mặt nào.
  * `paymentMethod`: `CASH`, `BANK_TRANSFER`, `VIETQR`, `CARD`.
  * `paymentAmount`: Số tiền thanh toán của đợt này.
  * `paymentTime`, `paymentFee`, `status`, `note`.

---

### 3.7. Phân hệ Đổi trả hàng & Hoàn tiền
#### Bảng `ReturnOrder` & `ReturnOrderDetail` (Đổi trả & Hoàn tiền)
* **Công dụng**: Ghi nhận khách trả lại hàng lỗi/hỏng.
* **Các trường `ReturnOrder`**: `returnOrderId`, `storeId`, `invoiceId`, `customerId`, `createdBy`, `accountId` (rút tiền từ đâu hoàn lại khách), `returnTime`, `totalRefundAmount`, `refundMethod` (`CASH`, `BANK_TRANSFER`), `reason`, `status`, `createdAt`.
* **Các trường `ReturnOrderDetail`**: `returnDetailId`, `returnOrderId`, `productId`, `quantity`, `refundPrice`, `amount`. Tự động **cộng hoàn lại tồn kho** cho sản phẩm tương ứng trong `Product.stockQuantity`.

---

### 3.8. Phân hệ Quản lý Nợ Nhà cung cấp (SUPPLIER DEBTS)
#### Bảng `SupplierDebt` (Sổ nợ Nhà cung cấp)
* **Công dụng**: Theo dõi chi tiết các khoản nợ tiền nhập hàng từ Nhà cung cấp.
* **Các trường**:
  * `debtId` (PK): Mã định danh khoản nợ.
  * `storeId` (FK): Khóa ngoại cửa hàng.
  * `supplierId` (FK): Nhà cung cấp mà shop đang nợ tiền.
  * `importReceiptId` (FK): Phát sinh từ phiếu nhập kho nào.
  * `totalAmount`: Tổng số tiền nợ ban đầu.
  * `paidAmount`: Số tiền shop đã trả cho NCC qua các đợt.
  * `remainAmount`: Số tiền nợ còn lại cần thanh toán (`totalAmount - paidAmount`).
  * `dueDate`: Hạn chót thanh toán theo thỏa thuận mua gối đầu.
  * `status`: `UNPAID` (chưa trả), `PARTIAL` (đã trả một phần), `PAID` (đã tất toán).
  * `note`, `createdAt`, `updatedAt`.

#### Bảng `SupplierDebtPayment` (Lịch sử trả nợ NCC)
* **Công dụng**: Ghi nhận mỗi lần shop rút tiền ra trả nợ cho NCC.
* **Các trường**:
  * `paymentId` (PK): Mã giao dịch trả nợ.
  * `debtId` (FK): Trả cho khoản nợ nào.
  * `accountId` (FK): Rút tiền từ Két tiền mặt hay Tài khoản ngân hàng nào để thanh toán.
  * `paidAmount`: Số tiền trả đợt này.
  * `paymentMethod`: `CASH`, `BANK_TRANSFER`.
  * `paymentTime`: Thời điểm thanh toán.
  * `note`: Ghi chú.

---

### 3.9. Phân hệ Thu - Chi nội bộ & Sổ quỹ
#### Bảng `ExpenseCategory` & `Expense` (Chi phí & Thu ngoài bán hàng)
* **Công dụng**: Quản lý tiền điện, nước, mặt bằng, lương nhân viên, thuế khoán...
* **Các trường `ExpenseCategory`**: `categoryId`, `storeId`, `name`, `type` (`EXPENSE` - khoản chi, `OTHER_INCOME` - khoản thu khác), `createdAt`.
* **Các trường `Expense`**: `expenseId`, `storeId`, `categoryId`, `accountId` (rút tiền từ đâu hoặc thu vào đâu), `createdBy`, `amount`, `paymentMethod`, `expenseTime`, `recipientName`, `description`, `createdAt`.
* **Cơ chế**: Tiền chi ra sẽ trừ trực tiếp vào số dư `Account.currentBalance` và được tính vào chi phí hợp lý khi xuất Sổ chi phí (Mẫu S3-HKD).

---

### 3.10. Phân hệ Đối soát Ngân hàng
#### Bảng `BankTransaction` (Biến động số dư)
* **Công dụng**: Tiếp nhận webhook tự động từ ngân hàng (Techcombank, MBBank, VietinBank, Casso).
* **Các trường**: `bankTransactionId`, `storeId`, `accountId`, `sourceTransactionId` (mã GD ngân hàng), `transactionTime`, `amount`, `description` (chứa mã `invoiceCode`), `transactionType` (`CREDIT`, `DEBIT`), `status` (`RECONCILED`, `UNRECONCILED`, `IGNORED`), `dataSource`, `importedAt`, `createdAt`.

#### Bảng `Reconciliation` (Khớp lệnh đối soát)
* **Công dụng**: Liên kết tự động giữa giao dịch chuyển khoản ngân hàng và hóa đơn bán hàng, đánh dấu trạng thái `MATCHED`, phát hiện chênh lệch thiếu/thừa tiền.
* **Các trường**: `reconciliationId`, `storeId`, `invoiceId`, `bankTransactionId`, `reconciliationTime`, `result` (`MATCHED`, `AMOUNT_DISCREPANCY`), `discrepancyReason`, `processedBy`, `processedAt`, `processingStatus`, `note`, `createdAt`, `updatedAt`.

---

### 3.11. Phân hệ Kê khai Thuế & Nhật ký hệ thống
#### Bảng `TaxData` (Báo cáo tổng hợp thuế theo TT 40 & TT 88)
* **Công dụng**: Tổng hợp số liệu theo kỳ (tháng/quý) để xuất tờ khai thuế điện tử (Mẫu 01/CNKD).
* **Các chỉ tiêu**: Doanh thu tính thuế, số thuế GTGT phải nộp, số thuế TNCN phải nộp, tổng chi phí nhập hàng, tổng tiền hoàn trả, tổng đơn hàng.

#### Bảng `OperationHistory` (Audit Log)
* **Công dụng**: Ghi vết mọi thao tác thêm/sửa/xóa hóa đơn, chỉnh giá, xóa sản phẩm để phòng chống gian lận nội bộ.
* **Các trường**: `historyId`, `userId`, `feature`, `actionType`, `objectType`, `objectId`, `performedAt`, `changeContent`.

---

## 4. QUY TẮC NGHIỆP VỤ & CÁCH THỨC CÁC BẢNG PHỐI HỢP

### 1. Luồng Bán hàng Combo & Bảo hành Serial/IMEI (Thanh toán 100%)
```mermaid
sequenceDiagram
    autonumber
    actor Cashier as Thu ngân (STAFF)
    participant POS as Giao diện POS
    participant DB as Cơ sở dữ liệu
    participant Acc as Tài khoản tiền (Account)

    Cashier->>POS: Quét mã vạch bán "Combo PC Gaming"
    POS->>DB: Tra cứu ComboComponent (gồm CPU, RAM, Chuột)
    POS-->>Cashier: Yêu cầu nhập Serial cho CPU và RAM
    Cashier->>POS: Nhập SN: "CPU-01", "RAM-02"
    POS->>DB: Tạo Invoice & các dòng InvoiceDetail (gắn Serial & tính warrantyEndDate)
    POS->>DB: Trừ kho: CPU (-1), RAM (-1), Chuột (-1)
    Cashier->>POS: Chọn thanh toán: 2tr tiền mặt, 10tr quét VietQR (Tổng 12tr đủ 100%)
    POS->>DB: Tạo 2 bản ghi Payment (Khách trả đủ, không có ghi nợ)
    POS->>Acc: Két tiền mặt (+2tr), Techcombank (+10tr)
    POS-->>Cashier: Xuất hóa đơn & Phiếu bảo hành
```

### 2. Luồng Nhập hàng gối đầu & Quản lý trả nợ Nhà cung cấp (Supplier Debt)
```mermaid
sequenceDiagram
    autonumber
    actor Mgr as Quản lý (MANAGER)
    participant App as Giao diện Nhập hàng
    participant DB as Cơ sở dữ liệu
    participant Acc as Tài khoản tiền (Account)

    Mgr->>App: Lập phiếu nhập hàng: Tổng tiền 10.000.000đ, Trả ngay 4.000.000đ
    App->>DB: Tạo ImportReceipt: totalAmount=10tr, paidAmount=4tr, debtAmount=6tr
    App->>DB: Tăng Product.stockQuantity (+100 món)
    App->>Acc: Rút Két tiền mặt (-4.000.000đ)
    App->>DB: Tự động tạo SupplierDebt: totalAmount=6tr, remainAmount=6tr, status='UNPAID'
    App->>DB: Supplier.currentDebt (+6.000.000đ)
    
    Note over Mgr, DB: 15 ngày sau: Shop trả nốt tiền hàng cho NCC
    Mgr->>App: Lập phiếu trả nợ NCC 6.000.000đ từ Techcombank
    App->>DB: Tạo SupplierDebtPayment: paidAmount=6.000.000đ
    App->>DB: Cập nhật SupplierDebt: paidAmount=6tr, remainAmount=0, status='PAID'
    App->>DB: Supplier.currentDebt (-6.000.000đ -> còn 0đ)
    App->>Acc: Rút Techcombank (-6.000.000đ)
```

### 3. Luồng Tự động đối soát Ngân hàng (Auto-Reconciliation)
1. Khách quét mã VietQR chuyển tiền kèm nội dung: `"HD2026-0001 chuyen tien"`.
2. Webhook ngân hàng bắn dữ liệu vào `BankTransaction`.
3. Worker đối soát quét regex tìm thấy `"HD2026-0001"` trùng với `Invoice.invoiceCode`.
4. So sánh số tiền: Nếu `BankTransaction.amount == Invoice.paymentAmount`:
   - Tạo bản ghi `Reconciliation` trạng thái `MATCHED`.
   - Tự động tạo bản ghi `Payment` gạch nợ cho `Invoice`.
   - Đổi trạng thái `Invoice.status = 'COMPLETED'`.
   - Thu ngân không cần thao tác bấm gạch nợ thủ công.

### 4. Luồng Đổi trả hàng hoàn kho
1. Khách mang sản phẩm lỗi đến trả kèm hóa đơn cũ `HD2026-0001`.
2. Nhân viên tạo `ReturnOrder` và `ReturnOrderDetail`:
   - Rút tiền từ `Account` hoàn trả lại cho khách (`totalRefundAmount`).
   - Tự động **cộng hoàn lại tồn kho** cho sản phẩm tương ứng trong `Product.stockQuantity`.
   - Đổi trạng thái `Invoice` hoặc giảm trừ doanh thu khi kết xuất báo cáo thuế.

### 5. Luồng Kiểm kê cân bằng kho định kỳ
1. Quản lý kiểm đếm thực tế trên kệ, nhập `actualQuantity` vào phiếu `StockAdjustmentDetail`.
2. Phần mềm so sánh với `systemQuantity` và tính ra `diffQuantity` (thừa/thiếu).
3. Quản lý bấm "Duyệt kiểm kho":
   - Cập nhật đè `Product.stockQuantity = actualQuantity`.
   - Khoản chênh lệch mất mát được ghi vào biên bản để giải trình chi phí hao hụt hợp lý với cơ quan thuế.

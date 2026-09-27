# TÀI LIỆU ĐẶC TẢ HỆ THỐNG & HỢP ĐỒNG KỸ THUẬT (SYSTEM SPECIFICATION)
## HỆ THỐNG POS BÁN HÀNG, ĐỐI SOÁT DOANH THU & KÊ KHAI THUẾ HỘ KINH DOANH
**Nguồn chân lý duy nhất (Single Source of Truth) dành cho Backend & Frontend Mobile**

---

## MỤC LỤC
1. [Tổng quan dự án & Phạm vi hệ thống](#1-tổng-quan-dự-án--phạm-vi-hệ-thống)
2. [Quy tắc nghiệp vụ cốt lõi (Core Business Rules)](#2-quy-tắc-nghiệp-vụ-cốt-lõi-core-business-rules)
3. [Ma trận phân quyền 3 Role (Role & Permission Matrix)](#3-ma-trận-phân-quyền-3-role-role--permission-matrix)
4. [Đặc tả Cơ sở Dữ liệu hoàn chỉnh (Database Specification & DBML)](#4-đặc-tả-cơ-sở-dữ-liệu-hoàn-chỉnh-database-specification--dbml)
5. [Hợp đồng RESTful API chi tiết (API Contracts)](#5-hợp-đồng-restful-api-chi-tiết-api-contracts)
6. [Quy trình nghiệp vụ & Sơ đồ tuần tự (Sequence Diagrams)](#6-quy-trình-nghiệp-vụ--sơ-đồ-tuần-tự-sequence-diagrams)

---

## 1. TỔNG QUAN DỰ ÁN & PHẠM VI HỆ THỐNG

### 1.1. Bối cảnh & Mục tiêu
Dự án nhằm xây dựng một hệ sinh thái quản lý toàn diện dành cho các **Hộ kinh doanh cá thể** tại Việt Nam, bao gồm:
* **Backend Service**: Máy chủ API tập trung viết bằng Python (FastAPI), xử lý nghiệp vụ, đối soát giao dịch và chuẩn bị số liệu kê khai thuế.
* **Frontend Mobile Client**: Ứng dụng Android Native viết bằng 100% Jetpack Compose chạy trên điện thoại hoặc máy POS cầm tay chuyên dụng (Sunmi, iMin).
* **Mục tiêu cốt lõi**:
  1. Quản lý kho, danh mục, combo, bảo hành theo serial và hạn sử dụng (FEFO).
  2. Bán hàng tại quầy (POS), quét mã vạch siêu tốc bằng camera, thanh toán linh hoạt 100% không cho nợ.
  3. Quản lý nhập hàng và theo dõi công nợ phải trả Nhà cung cấp.
  4. Tiếp nhận dữ liệu ngân hàng (Sao kê Excel/CSV, Webhook VietQR) để **đối soát tự động** với đơn hàng, phát hiện giao dịch lệch tiền/chưa khớp.
  5. Xuất báo cáo dòng tiền thực nhận và sổ sách kế toán thuế theo Thông tư 88/2021/TT-BTC & Thông tư 40/2021/TT-BTC.
  6. Tích hợp Trợ lý AI hỏi đáp dữ liệu kinh doanh dựa trên số liệu thực tế của hệ thống.

---

## 2. QUY TẮC NGHIỆP VỤ CỐT LÕI (CORE BUSINESS RULES)

Mọi lập trình viên và AI Agent khi phát triển Backend và Frontend bắt buộc phải tuân thủ tuyệt đối các quy tắc sau:

### 2.1. Quy tắc Quản lý Sản phẩm & Tồn kho
1. **Khai báo sản phẩm mới**:
   * Tại màn hình **Quản lý sản phẩm**: Cho phép khai báo đầy đủ thông tin sản phẩm (Tên, mã vạch, giá vốn, giá bán, danh mục, bảo hành, thuế suất). **Ô Tồn kho mặc định bằng 0 và bị KHÓA CỨNG (Read-only/Disabled)**, không cho phép người dùng gõ tay số tồn kho.
   * **Tồn kho (`stockQuantity`) CHỈ ĐƯỢC PHÉP TĂNG** thông qua:
     * Phiếu Nhập Hàng (`ImportReceipt`).
     * Phiếu Kiểm Kê Cân Bằng Kho (`StockAdjustment`).
     * Phiếu Khách Đổi Trả Hàng (`ReturnOrder`).
   * **Thêm nhanh tại màn Nhập hàng**: Tại giao diện Lập phiếu nhập hàng, nếu phát hiện món hàng mới chưa có trong danh mục, cho phép bấm nút *"Thêm nhanh sản phẩm"* để tạo mới ngay lập tức mà không cần thoát ra màn hình danh mục.
2. **Phân loại sản phẩm (`productType`)**:
   * `GOODS` (Hàng hóa thông thường): Có trừ tồn kho khi bán, có quản lý bảo hành và hạn sử dụng nếu cấu hình.
   * `SERVICE` (Dịch vụ): Không quản lý tồn kho (`isInventoryTracked = false`), không cần nhập hàng (VD: tiền công sửa chữa, phí cài đặt, tiền ship).
   * `COMBO` (Gói combo): Được định nghĩa từ nhiều linh kiện con thông qua bảng `ComboComponent`. Khi bán 1 combo, hệ thống tự động trừ kho từng linh kiện con.

### 2.2. Quy tắc Bán hàng & Thanh toán tại quầy (POS)
1. **Kiểm tra tồn kho thời gian thực**: Nếu mặt hàng là `GOODS`, không cho phép thêm vào giỏ hàng hoặc chốt đơn vượt quá `stockQuantity` hiện có trong kho.
2. **Chính sách Tiền tệ - KHÔNG CHO KHÁCH NỢ**:
   * Khách hàng bắt buộc phải **thanh toán đủ 100%** giá trị đơn hàng (`paidAmount == paymentAmount`).
   * Hệ thống tuyệt đối không có tùy chọn "Bán nợ / Ghi nợ" cho khách hàng.
   * Hỗ trợ chia tiền thanh toán (Split Payment): Khách có thể thanh toán một phần tiền mặt + một phần quét mã VietQR chuyển khoản, miễn sao tổng tiền trả đủ 100%.
   * Thu ngân nhập số tiền mặt khách đưa $\rightarrow$ Hệ thống tự động tính tiền thừa trả lại khách.

### 2.3. Quy tắc Mua hàng & Quản lý Nợ Nhà cung cấp
* Cửa hàng được phép mua hàng gối đầu từ Nhà cung cấp (`Supplier`).
* Khi lập phiếu nhập kho: Nếu số tiền trả ngay `paidAmount < totalAmount`:
  * Số tiền còn thiếu `debtAmount = totalAmount - paidAmount` tự động tạo thành một bản ghi nợ trong bảng `SupplierDebt`.
  * Cửa hàng có thể trả nợ nhiều đợt thông qua bảng `SupplierDebtPayment`.

### 2.4. Quy tắc 4 Loại Mốc Thời Gian trong Đối Soát Ngân Hàng
Khi thực hiện đối soát dữ liệu ngân hàng, hệ thống bắt buộc phân biệt rõ 4 mốc thời gian:
1. **Thời gian giao dịch (Transaction Time)**: Thời điểm khách hàng thực hiện chuyển khoản thực tế được ghi nhận trên hệ thống ngân hàng (Đây là căn cứ pháp lý chính để xác định ngày doanh thu thuộc kỳ nào).
2. **Thời gian nhập dữ liệu (Import Time)**: Thời điểm Admin upload file sao kê hoặc Webhook bắn dữ liệu vào hệ thống.
3. **Thời gian đối soát (Reconciliation Time)**: Thời điểm hệ thống chạy thuật toán so khớp.
4. **Thời gian xử lý sai lệch (Resolution Time)**: Thời điểm Admin/Quản lý can thiệp xử lý các trường hợp lệch tiền hoặc khớp tay.

### 2.5. Công thức Dòng tiền Thực nhận (Net Cash Flow)
$$\text{Tiền thực nhận} = \text{Doanh thu gộp} - \text{Tiền hoàn trả} - \text{Phí thanh toán ngân hàng}$$

### 2.6. Quy tắc Trợ lý AI (Zero Hallucination)
* Trợ lý AI **tuyệt đối không được tự suy đoán hoặc bịa đặt số liệu kinh doanh**.
* Mọi câu trả lời liên quan đến số liệu (Doanh thu, tiền thực nhận, hàng tồn kho, danh sách đơn lệch) bắt buộc phải thông qua cơ chế **Tool Calling / Database Query thực tế**.
* Nếu không tìm thấy số liệu, AI phải thông báo rõ ràng "Không tìm thấy dữ liệu trong hệ thống".

---

## 3. MA TRẬN PHÂN QUYỀN 3 ROLE (ROLE & PERMISSION MATRIX)

| Tính năng / Phân hệ | ADMIN (Chủ shop) | MANAGER (Quản lý) | STAFF (Thu ngân) |
|---|:---:|:---:|:---:|
| **Đăng nhập & Đổi mật khẩu** | ✅ | ✅ | ✅ |
| **Quản lý nhân viên & Phân quyền** | ✅ | ❌ | ❌ |
| **Quản lý Tài khoản sổ quỹ & Ngân hàng** | ✅ | ❌ | ❌ |
| **Xem danh mục & giá bán sản phẩm** | ✅ | ✅ | ✅ |
| **Tạo / Sửa sản phẩm, cấu hình Combo** | ✅ | ✅ | ❌ |
| **Bán hàng tại quầy (POS) & In hóa đơn** | ✅ | ✅ | ✅ |
| **Tra cứu lịch sử bảo hành theo Serial** | ✅ | ✅ | ✅ |
| **Tiếp nhận khách đổi trả hàng** | ✅ | ✅ | ✅ |
| **Lập phiếu nhập kho & Nhà cung cấp** | ✅ | ✅ | ❌ *(Chỉ khi ủy quyền)* |
| **Theo dõi & Lập phiếu trả nợ NCC** | ✅ | ✅ | ❌ |
| **Lập phiếu kiểm kê cân bằng kho** | ✅ | ✅ (Duyệt) | ❌ (Chỉ đếm) |
| **Lập phiếu Thu - Chi nội bộ (Sổ quỹ)** | ✅ | ✅ | ❌ |
| **Nhập sao kê & Đối soát ngân hàng** | ✅ | ❌ | ❌ |
| **Xử lý giao dịch sai lệch đối soát** | ✅ | ❌ | ❌ |
| **Xem Báo cáo Doanh thu & Tiền thực nhận** | ✅ | ❌ | ❌ |
| **Xem Dữ liệu Thuế & Xuất file TT 40 / TT 88** | ✅ | ❌ | ❌ |
| **Sử dụng Trợ lý AI hỏi đáp kinh doanh** | ✅ | ❌ | ❌ |

---

## 4. ĐẶC TẢ CƠ SỞ DỮ LIỆU HOÀN CHỈNH (DATABASE SPECIFICATION & DBML)

### 4.1. Quy ước kiểu dữ liệu kỹ thuật
* **Tiền tệ & Số lượng**: Bắt buộc dùng kiểu `DECIMAL(18, 2)` (hoặc `DECIMAL(18, 3)` cho số lượng cân đo kg/lít). Tuyệt đối cấm dùng `FLOAT/DOUBLE`.
* **Khóa chính**: `VARCHAR(255)` dạng UUID v4 hoặc chuỗi NanoID để phân tán tốt.
* **Thời gian**: `DATETIME` lưu theo chuẩn ISO-8601 UTC.

### 4.2. Mã nguồn DBML chuẩn

```dbml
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
  stockQuantity decimal(18,3) [not null, default: 0]   // Khóa cứng khi tạo ở danh mục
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
  currentDebt decimal(18,2) [not null, default: 0]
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
  paidAmount decimal(18,2) [not null, default: 0]
  debtAmount decimal(18,2) [not null, default: 0]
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

// 4. CUSTOMERS & VOUCHERS (KHÔNG CÔNG NỢ)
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
  discountType varchar(30) [not null]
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
  paymentAmount decimal(18,2) [not null, default: 0] // Khách phải trả đủ 100%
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
  paymentMethod varchar(50) [not null] // CASH, BANK_TRANSFER, VIETQR, CARD (KHÔNG NỢ)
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
  refundMethod varchar(50) [not null]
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
  accountId varchar(255) [not null]
  paidAmount decimal(18,2) [not null]
  paymentMethod varchar(50) [not null]
  paymentTime datetime [not null]
  note text
}

// 8. EXPENSES & CASHBOOK
Table ExpenseCategory {
  categoryId varchar(255) [pk]
  storeId varchar(255) [not null]
  name varchar(255) [not null]
  type varchar(30) [not null, default: 'EXPENSE']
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

## 5. HỢP ĐỒNG RESTful API CHI TIẾT (API CONTRACTS)

Tất cả các API yêu cầu Header: `Authorization: Bearer <JWT_TOKEN>` (trừ API login/register).
Định dạng trả về thống nhất:
```json
{
  "success": true,
  "data": { ... },
  "message": "Thông báo thành công",
  "error": null
}
```

### 5.1. Authentication & System
* `POST /api/v1/auth/login`:
  * **Body**: `{"username": "admin", "password": "secure_password"}`
  * **Response**: `{"token": "ey...", "user": {"userId": "...", "role": "ADMIN", "storeId": "..."}}`
* `GET /api/v1/accounts`: Danh sách két tiền mặt & tài khoản ngân hàng.

### 5.2. Product & Catalog
* `GET /api/v1/products`: Danh sách sản phẩm (query: `category_id`, `search`, `type`, `is_low_stock`).
* `POST /api/v1/products`: Tạo mới sản phẩm (áp dụng quy tắc: `stockQuantity = 0`).
  * **Body**: 
    ```json
    {
      "name": "Chuột Logitech G102",
      "barcode": "893123456789",
      "sku": "SP001",
      "unit": "Cái",
      "productType": "GOODS",
      "purchasePrice": 250000,
      "sellingPrice": 399000,
      "trackWarranty": true,
      "warrantyDays": 365,
      "vatTaxRate": 1.0,
      "pitTaxRate": 0.5
    }
    ```
* `PUT /api/v1/products/{id}`: Sửa thông tin sản phẩm (tên, giá bán, bảo hành).

### 5.3. Purchasing & Import
* `POST /api/v1/import-receipts`: Tạo phiếu nhập kho:
  * **Body**:
    ```json
    {
      "supplierId": "SUP001",
      "importTime": "2026-09-26T10:00:00Z",
      "paidAmount": 5000000,
      "accountId": "ACC_CASH_01",
      "items": [
        {
          "productId": "PROD001",
          "quantity": 50,
          "purchasePrice": 200000,
          "batchCode": "LOT2026A",
          "expiryDate": "2027-12-31"
        }
      ]
    }
    ```
  * **Cơ chế**: Tự động tăng `Product.stockQuantity (+50)`, trừ 5tr ở két tiền, ghi nợ phần còn lại vào `SupplierDebt`.

### 5.4. POS Checkout (Bán hàng 100%)
* `POST /api/v1/pos/checkout`:
  * **Body**:
    ```json
    {
      "customerId": "CUST001",
      "voucherCode": "GIAM20K",
      "items": [
        {
          "productId": "PROD001",
          "quantity": 1,
          "sellingPrice": 399000,
          "serialNumber": "SN-LOGI-8899"
        }
      ],
      "payments": [
        {
          "paymentMethod": "CASH",
          "paymentAmount": 100000,
          "accountId": "ACC_CASH_01"
        },
        {
          "paymentMethod": "VIETQR",
          "paymentAmount": 279000,
          "accountId": "ACC_BANK_MB"
        }
      ]
    }
    ```
  * **Validation**: Bắt buộc $\sum \text{paymentAmount} == \text{Total After Discount}$.

### 5.5. Bank Reconciliation Engine
* `POST /api/v1/reconciliation/import-statement`: Upload file Excel/CSV sao kê ngân hàng.
* `POST /api/v1/reconciliation/auto-match`: Kích hoạt engine đối soát theo khoảng thời gian `startDate` đến `endDate`.
* `POST /api/v1/reconciliation/manual-resolve`: Admin xử lý thủ công các giao dịch lệch:
  * **Body**: `{"reconciliationId": "REC001", "action": "RESOLVE", "discrepancyReason": "Khách chuyển thiếu phí ship, đã thu tiền mặt bổ sung"}`

### 5.6. AI Assistant Engine
* `POST /api/v1/ai/chat`:
  * **Body**: `{"query": "Doanh thu hôm nay và các đơn hàng đang bị lệch tiền là bao nhiêu?"}`
  * **Cơ chế**: AI Agent gọi Tool `get_daily_summary()` và `get_unreconciled_orders()` -> Nhận JSON thật -> Diễn giải tiếng Việt thân thiện.

---

## 6. QUY TRÌNH NGHIỆP VỤ & SƠ ĐỒ TUẦN TỰ (SEQUENCE DIAGRAMS)

### 6.1. Quy trình POS Bán hàng & Bảo hành theo Serial
```mermaid
sequenceDiagram
    autonumber
    actor Cashier as Thu ngân (STAFF)
    participant POS as Android POS (Compose)
    participant API as FastAPI Backend
    participant DB as PostgreSQL

    Cashier->>POS: Quét Camera Barcode sản phẩm
    POS->>API: GET /api/v1/products?barcode=...
    API-->>POS: Trả về thông tin sản phẩm (có bảo hành 365 ngày)
    POS-->>Cashier: Mở popup: "Nhập số Serial / IMEI máy"
    Cashier->>POS: Nhập "SN-889922"
    POS->>POS: Thêm vào giỏ hàng
    Cashier->>POS: Bấm "Thanh toán" -> Chọn 100k tiền mặt, 279k VietQR
    POS->>API: POST /api/v1/pos/checkout
    API->>DB: Kiểm tra stockQuantity >= 1
    API->>DB: Trừ stockQuantity (-1)
    API->>DB: Lưu InvoiceDetail (serial=SN-889922, warrantyEndDate = now + 365d)
    API->>DB: Lưu 2 bản ghi Payment & Tăng số dư Account
    API-->>POS: Trả về kết quả thành công + InvoiceCode
    POS-->>Cashier: In hóa đơn nhiệt K80 kèm mốc bảo hành
```

### 6.2. Quy trình Nhập hàng gối đầu & Quản lý Nợ NCC
```mermaid
sequenceDiagram
    autonumber
    actor Manager as Quản lý (MANAGER)
    participant App as Android Client
    participant API as FastAPI Backend
    participant DB as PostgreSQL

    Manager->>App: Lập phiếu nhập 10tr, Trả ngay 4tr từ Két tiền mặt
    App->>API: POST /api/v1/import-receipts
    API->>DB: Lưu ImportReceipt (total=10tr, paid=4tr, debt=6tr)
    API->>DB: Cộng Product.stockQuantity
    API->>DB: Trừ Account két tiền mặt (-4tr)
    API->>DB: Tạo SupplierDebt (remainAmount=6tr, status=UNPAID)
    API->>DB: Tăng Supplier.currentDebt (+6tr)
    API-->>App: Báo nhập kho thành công
```

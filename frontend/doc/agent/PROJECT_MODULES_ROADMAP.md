# KẾ HOẠCH PHÂN CHIA MODULE TRIỂN KHAI PHẦN MỀM (PROJECT ROADMAP)
## DỰ ÁN: HỆ THỐNG QUẢN LÝ BÁN HÀNG, ĐỐI SOÁT DOANH THU & KÊ KHAI THUẾ HỘ KINH DOANH
*(Phiên bản cập nhật: Phân quyền ADMIN / MANAGER / STAFF & Chính sách Không cho khách nợ, Chỉ nợ Nhà cung cấp)*

---

## 1. NGUYÊN TẮC PHÂN CHIA VÀ THỨ TỰ THỰC HIỆN

Dự án được phân chia theo nguyên lý **Data Dependency (Phụ thuộc dữ liệu)**:
* **Nguyên tắc**: Cái gì là nền tảng danh mục và tiền tệ phải làm trước (Tài khoản, Hàng hóa, Nhập kho). Bán hàng (POS) làm ở giai đoạn giữa. Hậu mãi (Bảo hành, Nợ NCC, Đổi trả) và Báo cáo đối soát/thuế làm ở giai đoạn cuối.
* **Cập nhật Scope**:
  1. **3 Role người dùng**: `ADMIN`, `MANAGER`, `STAFF`.
  2. **Chính sách Tiền tệ**: Khách mua hàng phải thanh toán **đủ 100%** (Tiền mặt / Chuyển khoản QR / Kết hợp cả hai). **Không hỗ trợ khách nợ**. Hệ thống chỉ quản lý nợ phải trả Nhà cung cấp (`SupplierDebt`).

```mermaid
graph TD
    M1["M1: Cấu hình Hệ thống, Xác thực & Sổ quỹ (3 Role)"] --> M2["M2: Danh mục, Sản phẩm, Combo & Lô HSD"]
    M2 --> M3["M3: Nhà cung cấp & Nhập kho (Hỗ trợ nợ NCC)"]
    M3 --> M4["M4: Khách hàng & Mã khuyến mãi"]
    M4 --> M5["M5: Màn hình Bán hàng (POS - Thanh toán 100%)"]
    M5 --> M6["M6: Quản lý Bảo hành & Serial"]
    M3 --> M7["M7: Quản lý Nợ Nhà cung cấp & Trả nợ NCC"]
    M5 --> M8["M8: Đổi trả hàng & Kiểm kho"]
    M7 --> M9["M9: Quản lý Thu - Chi nội bộ"]
    M5 --> M10["M10: Đối soát Giao dịch Ngân hàng"]
    M9 --> M11["M11: Báo cáo Lời Lỗ & Kê khai Thuế"]
    M10 --> M11
```

---

## 2. CHI TIẾT CÁC MODULE TRIỂN KHAI

---

### MODULE 1: CẤU HÌNH HỆ THỐNG, XÁC THỰC & SỔ QUỸ TIỀN (3 ROLES)
* **Mục tiêu**: Thiết lập hạ tầng ứng dụng, cơ chế bảo mật, phân quyền chuẩn hóa 3 Role (`ADMIN`, `MANAGER`, `STAFF`) và quản lý toàn diện vòng đời các nguồn tiền ban đầu (Két tiền mặt quầy, Tài khoản ngân hàng, Ví điện tử).
* **Bảng CSDL đảm nhiệm**: `Store`, `User`, `Account`, `OperationHistory`.
* **Phụ thuộc**: Không (Module khởi đầu).

#### 1. Backend Tasks:
* Authentication & Staff Service:
  * `POST /api/auth/register`: Đăng ký tài khoản cửa hàng mới (`Store` + `User` Admin).
  * `POST /api/auth/login`: Xác thực và cấp mã JWT Token (chứa `storeId`, `userId`, `role`).
  * `GET /api/auth/me`: Lấy thông tin phiên đăng nhập hiện tại.
  * Staff Management APIs: Mời nhân viên mới, kích hoạt tài khoản, gán 1 trong 3 Role (`ADMIN`, `MANAGER`, `STAFF`).
* Middleware & Phân quyền:
  * `AuthMiddleware`: Xác thực Bearer Token.
  * `RoleMiddleware`: Kiểm tra quyền hạn theo 3 cấp độ:
    * `ADMIN`: Toàn quyền cấu hình, quản lý tài khoản ngân hàng, xem báo cáo tài chính/thuế và điều chỉnh kiểm kê quỹ.
    * `MANAGER`: Quản lý kho, nhập hàng, quản lý nợ NCC, lập phiếu thu/chi, xem danh sách và số dư tài khoản sổ quỹ.
    * `STAFF`: Chỉ thao tác bán hàng POS, tra cứu bảo hành và tiếp nhận trả hàng (bị chặn HTTP 403 khi vào sổ quỹ).
  * `MultiTenantMiddleware`: Tự động cô lập dữ liệu theo `storeId`.
* Accounts & Cashbook Service (Quản lý Sổ quỹ & Nguồn tiền):
  * `GET /api/v1/accounts/`: Lấy danh sách két tiền mặt, tài khoản ngân hàng, ví điện tử (hỗ trợ lọc `type=CASH,BANK,E_WALLET` và `status=ACTIVE,INACTIVE,CLOSED`).
  * `POST /api/v1/accounts/`: Tạo mới tài khoản nguồn tiền kèm số dư ban đầu (`initialBalance`) và cờ mặc định thanh toán (Role: `ADMIN`).
  * `GET /api/v1/accounts/summary`: Báo cáo tổng hợp số dư các nguồn tiền (Tổng tiền mặt trong két, tổng số dư ngân hàng, tổng ví).
  * `GET /api/v1/accounts/{account_id}`: Chi tiết một tài khoản sổ quỹ.
  * `PATCH` / `PUT /api/v1/accounts/{account_id}`: Cập nhật thông tin tài khoản (Tên két, Ngân hàng, Số tài khoản, Chi nhánh, trạng thái) (Role: `ADMIN`).
  * `DELETE /api/v1/accounts/{account_id}`: Đóng / Khóa tài khoản sổ quỹ (Soft-delete chuyển `status = CLOSED` để bảo toàn tính toàn vẹn sổ sách) (Role: `ADMIN`).
  * `POST /api/v1/accounts/{account_id}/adjust`: Điều chỉnh số dư sổ quỹ (Kiểm kê quỹ / Đối soát thực tế), tự động ghi nhận chênh lệch và lý do vào nhật ký kiểm toán `OperationHistory` (Role: `ADMIN`).

#### 2. Frontend Tasks:
* Dựng Luồng Điều hướng & Phân quyền chung:
  * Dashboard 5 Tab (`Overview`, `POS`, `Reconciliation`, `Reports`, `MoreMenu`).
  * Kiểm soát truy cập (Access Control) tự động ẩn/hiện và chặn điều hướng theo 3 Role (`ADMIN`, `MANAGER`, `STAFF`).
* Xác thực & Quản lý Nhân sự:
  * Màn hình Splash, Đăng nhập (`LoginScreen`), Đăng ký cửa hàng (`RegisterStoreScreen`), Kích hoạt tài khoản nhân viên (`ActivateAccountScreen`).
  * Màn hình Quản lý Nhân viên (`StaffListScreen`): Danh sách nhân viên, gán quyền (`ADMIN`, `MANAGER`, `STAFF`), gửi lời mời kích hoạt.
* Màn hình Quản lý Nguồn tiền & Sổ quỹ (`AccountsScreen`):
  * Thẻ Tổng hợp số dư (`/accounts/summary`): Hiển thị tức thời Tổng tài sản, Quỹ tiền mặt, Tiền ngân hàng, Ví điện tử.
  * Danh sách tài khoản tiền (`/accounts/`): Thẻ trực quan phân biệt Két tiền mặt (`CASH`), Ngân hàng (`BANK`), Ví (`E_WALLET`), kèm badge trạng thái `ACTIVE` / `CLOSED`.
  * Dialog/Modal Thêm & Chỉnh sửa tài khoản nguồn tiền (`POST` / `PATCH`).
  * Action Khóa/Đóng tài khoản (`DELETE`).
  * Dialog "Kiểm kê & Cân đối quỹ" (`POST /{id}/adjust`): Cho phép `ADMIN` nhập số dư tiền thực tế đếm được và lý do khi phát hiện lệch quỹ.

#### 3. Tiêu chuẩn hoàn thành (DoD):
* Đăng nhập với quyền `STAFF` thì bị chặn (HTTP 403 / ẩn menu) không thể truy cập Sổ quỹ hay cấu hình hệ thống; quyền `MANAGER` chỉ được xem số dư danh sách; quyền `ADMIN` toàn quyền cấu hình và điều chỉnh số dư.
* Khai báo thành công Két tiền mặt quầy thu ngân và Tài khoản ngân hàng nhận tiền VietQR.
* Thống kê tổng hợp số dư các nguồn tiền hiển thị chuẩn xác theo thời gian thực.
* Thực hiện đóng/khóa tài khoản thành công mà không làm hỏng dữ liệu liên kết.
* Thực hiện được thao tác kiểm kê quỹ, cập nhật số dư thực tế và lưu vết audit log đầy đủ.

---

### MODULE 2: QUẢN LÝ DANH MỤC, SẢN PHẨM, COMBO & LÔ HẠN DÙNG
* **Mục tiêu**: Xây dựng kho hàng hóa hoàn chỉnh: Hàng thường, Hàng dịch vụ, Gói combo linh kiện và Hàng có số lô/HSD.
* **Bảng CSDL đảm nhiệm**: `Category`, `CategoryDetail`, `Product`, `ProductImage`, `ComboComponent`, `InventoryBatch`.
* **Phụ thuộc**: Module 1.

#### 1. Backend Tasks:
* Category API: `CRUD /api/categories`.
* Product API:
  * `GET /api/products`: Danh sách sản phẩm (lọc theo danh mục, loại hàng, tìm kiếm tên/barcode).
  * `POST /api/products`: Tạo mới sản phẩm (hỗ trợ 3 loại: `GOODS`, `SERVICE`, `COMBO`).
    * Nếu là `SERVICE`: gán `isInventoryTracked = false`.
    * Cấu hình thời gian bảo hành: `trackWarranty = true`, `warrantyDays`.
    * Cấu hình thuế suất `vatTaxRate` và `pitTaxRate` (theo TT 40).
  * `POST /api/products/:id/combo`: Cấu hình danh sách linh kiện con (`ComboComponent`).
  * `POST /api/products/:id/batches`: Khai báo lô hàng mới (`InventoryBatch`: số lô, HSD).
  * Tự động sinh mã SKU / Barcode nội bộ chuẩn.

#### 2. Frontend Tasks:
* Màn hình Quản lý Hàng hóa:
  * Bảng danh sách hàng hóa có bộ lọc: Hàng thường, Hàng combo, Dịch vụ, Cảnh báo sắp hết tồn kho.
  * Form thêm/sửa sản phẩm:
    * Nhập thông tin, giá vốn, giá bán, thuế suất.
    * Bật "Có bảo hành": Điền số ngày bảo hành (VD: 365).
    * Bật "Theo dõi HSD": Quản lý Lô & Hạn sử dụng.
    * Nếu chọn loại `COMBO`: Bật bảng chọn linh kiện con và điền số lượng tương ứng.
  * Tính năng in mã vạch (Barcode label printing).

#### 3. Tiêu chuẩn hoàn thành (DoD):
* Tạo được hàng thường, hàng dịch vụ và tạo được gói Combo gồm nhiều linh kiện. Quét camera nhận diện đúng mã vạch sản phẩm.

---

### MODULE 3: NHÀ CUNG CẤP & QUẢN LÝ NHẬP KHO (HỖ TRỢ NỢ NCC)
* **Mục tiêu**: Đưa hàng vào kho, tăng tồn kho thực tế, ghi nhận giá vốn và hỗ trợ nợ gối đầu nhà cung cấp.
* **Bảng CSDL đảm nhiệm**: `Supplier`, `ImportReceipt`, `ImportReceiptDetail`, `SupplierDebt`.
* **Phụ thuộc**: Module 1, Module 2.

#### 1. Backend Tasks:
* Supplier API: `CRUD /api/suppliers` (Quản lý nhà cung cấp, theo dõi `currentDebt`).
* Import Receipt API:
  * `POST /api/import-receipts`: Lập phiếu nhập kho:
    * Tính tổng tiền hàng `totalAmount`.
    * Ghi nhận số tiền thanh toán ngay `paidAmount` -> Trừ trực tiếp vào `Account.currentBalance`.
    * Tự động **cộng số lượng vào `Product.stockQuantity`** và tạo mới lô hàng trong `InventoryBatch`.
    * **Xử lý nợ NCC**: Nếu `paidAmount < totalAmount`:
      * `debtAmount = totalAmount - paidAmount`.
      * Tự động sinh 1 bản ghi vào bảng `SupplierDebt` với trạng thái `UNPAID` hoặc `PARTIAL`.
      * Tự động cộng số nợ còn lại vào `Supplier.currentDebt`.

#### 2. Frontend Tasks:
* Màn hình Quản lý Nhà cung cấp (Xem thông tin, địa chỉ, số nợ shop đang nợ NCC).
* Màn hình Lập phiếu nhập kho:
  * Chọn Nhà cung cấp.
  * Tìm chọn sản phẩm, số lượng, giá nhập, hạn sử dụng.
  * Ô nhập "Tiền trả ngay cho NCC": Nếu điền ít hơn tổng tiền, hệ thống tự hiển thị "Số tiền nợ lại NCC".
  * Chọn nguồn tiền trả ngay (Két tiền mặt hoặc Tài khoản ngân hàng).

#### 3. Tiêu chuẩn hoàn thành (DoD):
* Nhập lô hàng 10 triệu, trả trước 4 triệu -> Tồn kho tăng chuẩn xác, két tiền mặt giảm 4 triệu và tự động ghi nhận nợ NCC 6 triệu.

---

### MODULE 4: KHÁCH HÀNG & MÃ KHUYẾN MÃI (KHÔNG CÔNG NỢ)
* **Mục tiêu**: Quản lý thông tin khách mua hàng, điểm thưởng và voucher trước khi mở quầy thanh toán.
* **Bảng CSDL đảm nhiệm**: `Customer`, `Voucher`.
* **Phụ thuộc**: Module 1.

#### 1. Backend Tasks:
* Customer API:
  * `CRUD /api/customers`: Quản lý khách hàng, tích điểm/tiêu điểm loyalty point (Không lưu công nợ).
* Voucher API:
  * `CRUD /api/vouchers`: Quản lý mã giảm giá.
  * `POST /api/vouchers/validate`: Kiểm tra hạn dùng, điều kiện đơn tối thiểu và tính số tiền chiết khấu.

#### 2. Frontend Tasks:
* Màn hình Danh bạ khách hàng: Tìm kiếm nhanh theo SĐT/Tên, xem điểm thưởng và lịch sử đơn hàng.
* Màn hình Quản lý Voucher: Thiết lập mã giảm giá theo % hoặc tiền cố định.

#### 3. Tiêu chuẩn hoàn thành (DoD):
* Khai báo được khách hàng và áp dụng thành công mã voucher hợp lệ.

---

### MODULE 5: MÀN HÌNH BÁN HÀNG TẠI QUẦY (POS - THANH TOÁN 100%)
* **Mục tiêu**: Bán hàng siêu tốc, quét mã vạch, tự động trừ tồn kho (hàng lẻ & combo), tính bảo hành và **bắt buộc thanh toán đủ 100% (không cho nợ)**.
* **Bảng CSDL đảm nhiệm**: `Invoice`, `InvoiceDetail`, `Payment`.
* **Phụ thuộc**: Module 1, Module 2, Module 3, Module 4.

#### 1. Backend Tasks:
* POS Checkout Service:
  * `POST /api/pos/checkout`: Xử lý chốt đơn hàng:
    * Kiểm tra tồn kho (nếu là `GOODS`), tự động trừ kho linh kiện nếu bán `COMBO`.
    * Tự động tính mốc ngày bảo hành: `warrantyStartDate = now`, `warrantyEndDate = now + Product.warrantyDays`.
    * Chụp snapshot thuế: Lưu `vatRateSnapshot`, `pitRateSnapshot` tại thời điểm xuất đơn.
    * **Ràng buộc thanh toán 100%**:
      * Tổng số tiền trong danh sách `Payment` bắt buộc phải **bằng đúng 100% `paymentAmount`**.
      * Nếu thiếu tiền -> Báo lỗi `400 Bad Request` ("Khách hàng phải thanh toán đủ giá trị đơn hàng, hệ thống không hỗ trợ mua nợ").
    * Hỗ trợ thanh toán chia đôi (Split payment: ví dụ 200k tiền mặt + 800k chuyển khoản VietQR).
    * Tự động cộng tiền vào các `Account` tương ứng.

#### 2. Frontend Tasks:
* Giao diện POS bán hàng chuyên dụng:
  * Tìm kiếm nhanh qua phím hoặc quét camera Barcode.
  * Chọn khách hàng, áp dụng Voucher khuyến mãi.
  * Popup nhập **Số Serial / IMEI** nếu giỏ hàng có sản phẩm có bảo hành.
  * Modal Thanh toán:
    * Chỉ hiển thị các phương thức: Tiền mặt, Quét mã VietQR động, Thẻ.
    * **KHÔNG CÓ TÙY CHỌN GHI NỢ**.
    * Tính năng "Chia tiền thanh toán": Khách đưa 200k tiền mặt, 300k chuyển khoản.
  * Chức năng in hóa đơn nhiệt (Khổ K80 / K58).

#### 3. Tiêu chuẩn hoàn thành (DoD):
* Bán đơn hàng thành công, kho trừ chuẩn xác, tiền nhảy vào tài khoản/két tiền mặt. Không thể tạo đơn nếu chưa trả đủ tiền.

---

### MODULE 6: QUẢN LÝ BẢO HÀNH & TRA CỨU SERIAL/IMEI
* **Mục tiêu**: Tra cứu lịch sử bảo hành thiết bị và quản lý trạng thái bảo hành theo thời gian thực.
* **Bảng CSDL đảm nhiệm**: Khai thác dữ liệu từ `InvoiceDetail`, `Product`, `Customer`.
* **Phụ thuộc**: Module 5.

#### 1. Backend Tasks:
* Warranty Service:
  * `GET /api/warranty/search`: Tìm kiếm theo Serial/IMEI, Số điện thoại khách, Mã hóa đơn.
  * `GET /api/warranty/list`: Danh sách bảo hành phân loại theo 3 trạng thái:
    * `ACTIVE`: Còn bảo hành.
    * `EXPIRING`: Sắp hết hạn (còn dưới 30 ngày).
    * `EXPIRED`: Đã hết hạn bảo hành.

#### 2. Frontend Tasks:
* Màn hình Quản lý Bảo hành:
  * Thanh tìm kiếm nhanh Serial/IMEI.
  * 3 Tab lọc trạng thái gắn badge màu (Xanh: Còn hạn, Cam: Sắp hết, Xám: Hết hạn).
  * Chi tiết thiết bị: Serial, Tên khách, Ngày mua, Ngày hết hạn bảo hành.
  * Nút "In phiếu bảo hành".

#### 3. Tiêu chuẩn hoàn thành (DoD):
* Gõ số Serial của chiếc máy đã bán ở Module 5, hệ thống hiển thị chính xác ngày hết hạn bảo hành.

---

### MODULE 7: QUẢN LÝ NỢ NHÀ CUNG CẤP & LỊCH SỬ TRẢ NỢ (SUPPLIER DEBTS)
* **Mục tiêu**: Theo dõi công nợ mua gối đầu từ nhà cung cấp và ghi nhận các đợt thanh toán trả nợ NCC.
* **Bảng CSDL đảm nhiệm**: `SupplierDebt`, `SupplierDebtPayment`, `Supplier`.
* **Phụ thuộc**: Module 3.

#### 1. Backend Tasks:
* Supplier Debt Service:
  * `GET /api/supplier-debts`: Danh sách các khoản nợ nhà cung cấp (lọc theo NCC, trạng thái `UNPAID`, `PARTIAL`, `PAID`, hoặc hạn trả nợ `dueDate`).
  * `POST /api/supplier-debts/:id/payments`: Ghi nhận trả nợ cho NCC:
    * Giảm số nợ còn lại (`remainAmount`).
    * Tạo bản ghi vào `SupplierDebtPayment`.
    * Trừ tiền trong tài khoản nguồn `Account.currentBalance` (két tiền mặt hoặc tài khoản ngân hàng).
    * Tự động giảm tổng nợ trong `Supplier.currentDebt`.

#### 2. Frontend Tasks:
* Màn hình Quản lý Nợ Nhà Cung Cấp:
  * Bảng tổng hợp: Tên Nhà cung cấp, Hóa đơn nhập, Tổng nợ, Đã trả, Còn nợ, Hạn trả nợ (`dueDate`).
  * Modal "Trả nợ cho NCC": Nhập số tiền trả đợt này, chọn tài khoản rút tiền (Tiền mặt / Ngân hàng), in phiếu chi trả nợ.
  * Lịch sử các đợt trả nợ của từng phiếu nhập.

#### 3. Tiêu chuẩn hoàn thành (DoD):
* Nợ NCC 6 triệu từ Module 3 -> Thực hiện trả trước 2 triệu -> Nợ còn lại giảm còn 4 triệu và Két tiền mặt bị trừ đúng 2 triệu.

---

### MODULE 8: ĐỔI TRẢ HÀNG & KIỂM KÊ KHO
* **Mục tiêu**: Xử lý việc khách trả lại hàng lỗi (hoàn tiền, hồi kho) và cân bằng kho khi có hao hụt, chênh lệch thực tế.
* **Bảng CSDL đảm nhiệm**: `ReturnOrder`, `ReturnOrderDetail`, `StockAdjustment`, `StockAdjustmentDetail`.
* **Phụ thuộc**: Module 2, Module 5.

#### 1. Backend Tasks:
* Return Order Service:
  * `POST /api/returns`: Lập phiếu đổi trả hàng:
    * Chọn từ hóa đơn bán hàng cũ.
    * Tự động **cộng lại số lượng vào kho** `Product.stockQuantity`.
    * Rút tiền từ `Account` hoàn trả lại cho khách (`totalRefundAmount`).
* Stock Adjustment Service:
  * `POST /api/stock-adjustments`: Tạo phiếu kiểm kho định kỳ:
    * Lưu `systemQuantity` (tồn máy) và `actualQuantity` (tồn thực tế đếm được).
    * Khi bấm "Duyệt cân bằng": Ghi đè `Product.stockQuantity = actualQuantity`.

#### 2. Frontend Tasks:
* Màn hình Đổi trả hàng: Nhập mã hóa đơn cũ, chọn sản phẩm khách muốn trả, nhập số lượng hoàn trả và nguồn tiền hoàn trả.
* Màn hình Kiểm kê kho: Bảng kiểm đếm hàng trên kệ, tự động tính chênh lệch lệch tồn (+ Thừa / - Thiếu) tô màu trực quan, nút "Cân bằng kho".

#### 3. Tiêu chuẩn hoàn thành (DoD):
* Tạo phiếu trả 1 sản phẩm -> Tồn kho tăng thêm 1 đơn vị, số dư tài khoản tiền mặt bị trừ đúng số tiền trả lại.

---

### MODULE 9: QUẢN LÝ THU - CHI & SỔ QUỸ NỘI BỘ (EXPENSES & CASHBOOK)
* **Mục tiêu**: Quản lý dòng tiền ngoài bán hàng (tiền thuê mặt bằng, điện nước, lương, thuế môn bài...) và lập Sổ quỹ tiền mặt (Mẫu S1-HKD theo TT 88).
* **Bảng CSDL đảm nhiệm**: `ExpenseCategory`, `Expense`.
* **Phụ thuộc**: Module 1.

#### 1. Backend Tasks:
* Expense Category API: `CRUD /api/expense-categories` (Mặt bằng, Lương, Phí vận chuyển, Thuế khoán...).
* Expense API:
  * `POST /api/expenses`: Lập phiếu thu/chi: Trừ (nếu chi) hoặc Cộng (nếu thu) trực tiếp vào `Account.currentBalance`.
* Cashbook Service:
  * `GET /api/cashbook/report`: Tính toán dữ liệu Sổ quỹ tiền mặt (Tồn đầu kỳ, Tổng thu trong kỳ, Tổng chi trong kỳ, Tồn cuối kỳ).

#### 2. Frontend Tasks:
* Màn hình Quản lý Thu - Chi: Nút "Tạo phiếu chi" / "Tạo phiếu thu" kèm chọn danh mục và tài khoản tiền.
* Màn hình Báo cáo Sổ quỹ (Mẫu S1-HKD): Xem dòng tiền vào ra và số dư còn lại trong két.

#### 3. Tiêu chuẩn hoàn thành (DoD):
* Chi tiền mặt 1.500.000đ tiền điện -> Két tiền mặt tự động bị giảm 1.500.000đ và xuất hiện trên Sổ quỹ tiền mặt.

---

### MODULE 10: TỰ ĐỘNG ĐỐI SOÁT GIAO DỊCH NGÂN HÀNG (BANK RECONCILIATION)
* **Mục tiêu**: Tự động gạch nợ hóa đơn khi khách chuyển khoản qua VietQR / Ngân hàng mà không cần thu ngân thao tác tay.
* **Bảng CSDL đảm nhiệm**: `BankTransaction`, `Reconciliation`.
* **Phụ thuộc**: Module 1, Module 5.

#### 1. Backend Tasks:
* Bank Webhook API:
  * `POST /api/banking/webhook`: Tiếp nhận biến động số dư từ dịch vụ ngân hàng / cổng thanh toán (Techcombank, MBBank, VietinBank, Casso...).
* Auto-Reconciliation Engine:
  * Quét nội dung chuyển khoản (`description`) tìm mã hóa đơn (`invoiceCode`).
  * Nếu tìm thấy và số tiền khớp: Tạo bản ghi `Reconciliation` trạng thái `MATCHED`, gạch nợ tự động cho đơn hàng.
  * Nếu sai số tiền hoặc sai cú pháp: Đánh dấu để kế toán khớp thủ công.

#### 2. Frontend Tasks:
* Màn hình Đối soát Ngân hàng: Hiển thị biến động số dư thời gian thực, trạng thái Đã khớp (Xanh), Lệch tiền (Vàng), Chưa khớp (Đỏ).

#### 3. Tiêu chuẩn hoàn thành (DoD):
* Bắn webhook ngân hàng có mã đơn "HD001" -> Hóa đơn HD001 trên màn hình tự động chuyển sang trạng thái "Đã thanh toán".

---

### MODULE 11: BÁO CÁO LỜI LỖ & KÊ KHAI THUẾ HỘ KINH DOANH (TAX & BI)
* **Mục tiêu**: Bức tranh tổng kết cuối cùng - Báo cáo Lợi nhuận ròng thực tế và Báo cáo thuế xuất file Excel theo đúng Thông tư 40/2021/TT-BTC và Thông tư 88/2021/TT-BTC.
* **Bảng CSDL đảm nhiệm**: `TaxData`, tổng hợp từ tất cả các phân hệ.
* **Phụ thuộc**: Hoàn thành toàn bộ các module trên.

#### 1. Backend Tasks:
* Profit & Loss (P&L) Engine:
  * `Doanh thu thuần = Doanh thu bán hàng - Tiền đổi trả`.
  * `Lợi nhuận ròng = Doanh thu thuần - Giá vốn hàng bán (costPrice) - Chi phí vận hành (Expense)`.
* Tax Calculation Service (Theo Thông tư 40/2021/TT-BTC):
  * Tự động tính số thuế GTGT và TNCN phải nộp theo từng ngành nghề.
* Export Report Service:
  * Xuất file Excel **Sổ nhật ký bán hàng (Mẫu S2-HKD)**.
  * Xuất file Excel **Sổ chi phí sản xuất kinh doanh (Mẫu S3-HKD)**.
  * Xuất file Excel **Tờ khai thuế hộ kinh doanh (Mẫu 01/CNKD)**.

#### 2. Frontend Tasks:
* Dashboard tổng quan: Biểu đồ doanh thu/lợi nhuận (Recharts), Top sản phẩm bán chạy, cảnh báo hàng sắp hết hạn/hết tồn kho.
* Màn hình Báo cáo Thuế: Chọn kỳ tính thuế (Tháng/Quý), hiển thị số thuế phải nộp và nút "Tải file Excel báo cáo thuế chuẩn Bộ Tài chính".

#### 3. Tiêu chuẩn hoàn thành (DoD):
* Xuất được file Excel chuẩn theo đúng mẫu S2-HKD và S3-HKD theo Thông tư 88/2021/TT-BTC với số liệu khớp chính xác 100%.

---

## 3. BẢNG TỔNG HỢP TIẾN ĐỘ VÀ PHÂN CÔNG (SPRINT PLAN)

| Sprint | Module | Trọng tâm công việc | Kết quả bàn giao |
|:---:|:---|:---|:---|
| **Sprint 1** | Module 1 & 2 | Dựng Base Backend + Frontend (3 Role), Quản lý Hàng hóa & Combo | Đăng nhập được theo 3 quyền, tạo được sản phẩm và gói combo |
| **Sprint 2** | Module 3 & 4 | Nhà cung cấp, Nhập kho (hỗ trợ nợ NCC), Khách hàng & Voucher | Nhập hàng tăng tồn kho, ghi nhận nợ NCC, quản lý danh bạ khách |
| **Sprint 3** | Module 5 & 6 | Màn hình Bán hàng POS (Thanh toán 100%), Bảo hành & Serial | Quét mã bán hàng, bắt buộc trả đủ tiền, in hóa đơn có bảo hành |
| **Sprint 4** | Module 7 & 8 | Sổ nợ Nhà cung cấp, Đổi trả hàng & Kiểm kê kho | Quản lý trả nợ NCC, nhận lại hàng lỗi và cân bằng kho |
| **Sprint 5** | Module 9 & 10 | Thu chi sổ quỹ & Đối soát Webhook Ngân hàng | Quản lý tiền điện/nước và tự động gạch nợ hóa đơn qua VietQR |
| **Sprint 6** | Module 11 | Dashboard phân tích & Xuất báo cáo thuế theo TT 40/88 | Xuất file Excel chuẩn mẫu nộp cơ quan thuế và xem lời lỗ thực |

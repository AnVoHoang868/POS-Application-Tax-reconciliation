# Quy chuẩn & Kinh nghiệm dựng Sơ đồ Tuần tự PosTax -> Visual Paradigm XML

## 1. Kiến trúc đóng gói BCE (học từ `bai2_tkhttt` & chuẩn TKHTTT)
1. **Tuyệt đối KHÔNG gộp lớp bằng dấu `/`**:
   - Mỗi Screen (`Boundary`), mỗi Controller/Service (`Control`), và mỗi thực thể nghiệp vụ (`Entity`) đứng trên **1 lifeline riêng**.
   - Nếu là bảng con thuần túy thuộc Aggregate cha, **đóng gói thành phương thức bên trong Aggregate cha** thay vì tách thành lifeline rời rạc rồi để Service chọc thẳng vào từng bảng SQL.
2. **Đóng gói đúng tầng BCE & Style nhãn Message gọn (chuẩn TKHTTT mẫu)**:
   - **Không nhét URL API, HTTP code, DTO hay danh sách tham số** vào nhãn mũi tên; bỏ các tiểu tiết kỹ thuật nội bộ (`compute_request_hash()`, `db.commit()`, `UuidV7`, `ensure_writable()`, `require_https()`).
   - **Mỗi module giữ 1 `<<control>>` (`...Controller`)** gọi thẳng xuống `Entity` (lược bỏ tầng `...Service` trung gian chỉ để chuyển tiếp; chỉ giữ các `<<control>>` đặc thù lõi như `EinvoiceScanner`/`EinvoiceWorker` ở UC5 và `AiPiiMasker`/`AiGraph`/`PgVectorRetriever`/`LLMClient` ở UC6).
   - **Quy ước viết nhãn theo loại mũi tên**:
     - `Actor -> Boundary`: thao tác nghiệp vụ ngắn (`mở màn hình ...`, `chọn ...`, `ấn xác nhận`).
     - `Boundary -> Boundary`: `gọi đến`.
     - `Boundary -> Control` / `Control -> Control`: `gọi` (hoặc `gọi đến`).
     - `Control -> Entity`: `gọi` (khi đọc) hoặc `lưu csdl` (khi ghi/cập nhật).
     - **Tách rạch ròi `Control` vs `Entity` (theo đúng 3 sơ đồ mẫu)**:
       - **Mọi hàm truy vấn và xử lý nghiệp vụ đều chạy bằng self-call trên `<<control>>`** (`getAllProducts()`, `validateVoucher()`, `checkout()`, `deductStock()`, ...). Khi thao tác trải qua nhiều thực thể, **Controller chính gọi Controller phụ** (`Controller -> Controller: gọi`), Controller phụ tự xử lý rồi mới gọi xuống `Entity`.
       - **`<<entity>>` KHÔNG chứa hàm xử lý hay `get...()`/`find...()` (Kiểu B)**: self-call trên `Entity` chỉ có đúng 2 dạng:
         - Ghi / cập nhật CSDL (`lưu csdl`): **`save()`**.
         - Truy vấn trả về đối tượng/dữ liệu (`gọi`): tên thực thể viết thường chữ đầu **`<tenEntity>()`** (ví dụ `product()`, `voucher()`, `account()`, `invoice()`, `taxDeclaration()`...).
     - **Chiều trả về (`ret=True`)**: `trả về` / `trả về dữ liệu`; về tới `Actor` ghi `hiển thị` hoặc `hiển thị thông tin ...`.
3. **Bảng đóng gói Lifelines chuẩn cho 6 Use Case của PosTax**:
   - **UC1 (Bán hàng tại quầy — VietQR)**: `NhanVien`, `KhachHang` | `CartScreen`, `CheckoutScreen`, `InvoiceDetailScreen` | `ProductController`, `VoucherController`, `AccountController`, `CustomerController`, `InvoiceController` | `Product`, `Voucher`, `Account`, `Customer`, `Invoice`.
   - **UC2 (Nhập hàng từ NCC)**: `QuanLy` | `ImportsScreen`, `ImportFormScreen`, `ImportDetailScreen` | `ImportReceiptController`, `SupplierController`, `ProductController`, `AccountController` | `Supplier`, `Account`, `Product`, `ImportReceipt`, `SupplierDebt`.
   - **UC3 (Đối soát giao dịch — Nhập sao kê Excel/CSV M10)**: `ChuCuaHang` | `ReconciliationScreen`, `StatementImportScreen`, `ReconDetailSheet` | `ReconciliationController`, `StatementParser`, `AccountController`, `InvoiceController` | `Account`, `BankTransaction`, `InvoicePayment`, `Invoice`, `Reconciliation`.
   - **UC4 (Kê khai thuế hộ kinh doanh)**: `ChuCuaHang` | `TaxOverviewScreen`, `TaxProfileScreen`, `TaxDeclarationListScreen`, `TaxDeclarationScreen` | `TaxSummaryController`, `TaxProfileController`, `TaxDeclarationController` | `TaxProfile`, `TaxRuleSet`, `Invoice`, `TaxDeclaration`.
   - **UC5 (Phát hành hóa đơn điện tử — Cách 2 Outbox/Polling)**: `ChuCuaHang`, `NhaCungCapHDDT` | `TaxEinvoiceListScreen`, `TaxEinvoiceMissingScreen`, `TaxEinvoiceScreen` | `EinvoiceController`, `EinvoiceScanner`, `EinvoiceWorker` | `EinvoiceProviderConfig`, `Invoice`, `InvoiceEinvoice`.
   - **UC6 (Hỏi đáp Trợ lý AI)**: `ChuCuaHang` | `AiChatScreen`, `CitationDetailSheet` | `AiController`, `AiPiiMasker`, `AiGraph`, `LLMClient`, `ToolRegistry`, `PgVectorRetriever` | `UsageCounter`, `AiDocument`.

---

## 2. Quy luật Combined Fragments (`loop`, `alt`, `opt`)
- **Chỉ vẽ 1 Kịch bản chuẩn (Happy Path) cho mỗi sơ đồ tuần tự**: KHÔNG nhét các nhánh lỗi HTTP / idempotency / ngoại lệ (`401`, `403`, `409`, `422`, `503`, timeout...) vào sơ đồ (các ngoại lệ đã đặc tả trong bảng kịch bản).
- **KHÔNG dùng `opt`** cho các nhánh phụ nhỏ (như `consume_voucher`, `adjust_points`, xem biên lai): hoặc đưa thẳng vào luồng chính (nếu là bước chuẩn của kịch bản) hoặc lược bỏ.
- Chỉ dùng **`loop`** cho vòng lặp nghiệp vụ thật sự trong kịch bản chuẩn (lặp thêm sản phẩm/mặt hàng, lặp polling trạng thái VietQR / hóa đơn điện tử).
- Chỉ dùng **`alt`** khi bản thân kịch bản chính cần thể hiện 2 luồng nghiệp vụ chính ngang hàng (ví dụ: UC3 Phần A `Khớp hoàn toàn` vs `Lệch / thiếu mã đơn`, UC6 `route = data` vs `route = docs`).

---

## 3. Bí quyết Visual Paradigm Simple XML (tránh ẩn đường & trùng hình)
1. **Không dùng đầu ra của `ExportXML.bat -simple` làm file phát hành**: bản thân `ExportXML -simple` của VP làm rơi các đường nối `<Message>` khi re-import. Phải sinh trực tiếp XML qua `scripts/vp_seq_builder.py`.
2. **Các thẻ bắt buộc để `Project > Import > XML...` trên VP GUI hiện đủ 100% mũi tên**:
   - Trên `<Models>...<Message>`: `<ActionType>`, `<FromEnd>`, `<ToEnd>`, `<MasterView><Message Idref="..." Name="..."/></MasterView>`.
   - Trên `<Diagrams>/<InteractionDiagram>`: `_rootFrame="{p}_FRM"`.
   - Trên `<Connectors>/<Message>`: `ConnectorStyle="Follow Diagram"`, `FromConnectType="0"`, `ToConnectType="0"`, `FromPinType="1"`, `ToPinType="1"`, `UseFromShapeCenter="false"`, `UseToShapeCenter="false"`, `Background="rgb(0, 0, 0)"`, `Foreground="rgb(0, 0, 0)"`, `ZOrder`, `<Line Cap="0" Color="rgb(0, 0, 0)" Transparency="0" Weight="1.0"><Stroke/></Line>`, `<Caption Visible="true" .../>`, `<Points>`.
   - Trên `<Shapes>`: `ParentFrame="{p}_FRM"`, `PresentationOption="4"` (với `InteractionLifeLine`), mỗi `Activation` phải khai báo đủ cả model lẫn view (`{act_id}_S`) và message trỏ vào đúng `src_act`/`dst_act` (hạn chế `None`).
3. **Tiền tố ID duy nhất cho từng Use Case (`U1_`, `U2_`, ..., `U6_`)**:
   - Đảm bảo khi user import dần từng file XML vào cùng 1 project `.vpp`, không bị đè/trùng ID giữa các UC.
   - Nhắc user xóa diagram/model cũ của chính UC đang re-import trước khi `Project > Import > XML...` lại file mới.
4. **Quy tắc khoảng cách chống đè chữ**:
   - Mỗi `InteractionDiagram` nằm gọn 1 UC (`1 UC = 1 biểu đồ`), xuất vào `D:\dowloads\tailieu\nam5\baocaodoan\tuantu_vp\single_xml\UC{n}_...xml`.
   - Lifeline có self-call text dài: đặt `gap_after >= 270..360` để nhãn self-call không chạm lifeline kế bên.
   - `add_fragment(..., pad_left=26)`: đặt `pad_left >= 26` (với khung ngoài lồng nhau `pad_left=28`, khung trong `18`) để nhãn ngũ giác `opt`/`alt`/`loop` nằm gọn bên trái thanh activation và dòng `[guard]` bắt đầu bên phải thanh activation.
   - `pad_right` của khung `alt`/`opt` phải đủ rộng (nếu chứa self-call ở lifeline ngoài cùng bên phải, tính `pad_right >= 55 + len(label) * 7.5`, ví dụ `340..370`).
   - Giữa 2 `CombinedFragment` liên tiếp theo chiều dọc phải cách nhau `>= 36 px` (`d.y = prev_end + 38`) vì `top_y = y1 - 26`.

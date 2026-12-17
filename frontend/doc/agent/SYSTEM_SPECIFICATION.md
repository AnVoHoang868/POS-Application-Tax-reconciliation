# TÀI LIỆU ĐẶC TẢ HỆ THỐNG & HỢP ĐỒNG KỸ THUẬT (SYSTEM SPECIFICATION)
## HỆ THỐNG POS BÁN HÀNG, ĐỐI SOÁT DOANH THU & KÊ KHAI THUẾ HỘ KINH DOANH
**Nguồn chân lý duy nhất (Single Source of Truth) về nghiệp vụ, quy tắc và quy ước kỹ thuật dùng chung cho Backend & Frontend Mobile.**

| Mục | Giá trị |
|---|---|
| Phiên bản | **2.7 — BẢN NHÁP CHỜ DUYỆT** (D1–D16 và câu hỏi sản phẩm đã được chủ dự án chốt; kết nối API ngân hàng tạm hoãn) (thay thế 1.x) |
| Ngày cập nhật | 2026-10-30 |
| Phạm vi file này | Nghiệp vụ, quy tắc, phân quyền, mô hình kinh doanh, quy ước kỹ thuật chung, chỉ mục API, quy trình |
| Không nằm trong file này | Lược đồ cơ sở dữ liệu → [DATABASE_SPECIFICATION.md](DATABASE_SPECIFICATION.md). Đặc tả chi tiết từng module (API đầy đủ, màn hình, nghiệm thu) → [PROJECT_MODULES_ROADMAP.md](PROJECT_MODULES_ROADMAP.md). Kiến trúc & quy tắc UI → AGENT_FRONTEND.md, UIRule.md |

> **Nguyên tắc tài liệu:** mã nguồn hiện có (ngoài phần xác thực người dùng và sổ quỹ) **không phải căn cứ**. Mọi chỗ mã nguồn khác tài liệu này thì sửa mã nguồn, trừ khi tài liệu được sửa lại và duyệt lại.
> **Ký hiệu:** `[CẦN DUYỆT]` = quyết định thiết kế chờ chủ dự án chốt. `[XÁC MINH]` = cần kế toán hoặc nguồn pháp lý chính thức xác nhận, chưa được kiểm chứng. `[NHÁP]` = con số hoặc cấu hình minh họa, sẽ chốt sau khi khảo sát thị trường.

---

## MỤC LỤC
0. [Các quyết định cần duyệt & câu hỏi mở](#0-các-quyết-định-cần-duyệt--câu-hỏi-mở)
1. [Tổng quan, phạm vi & mô hình kinh doanh](#1-tổng-quan-phạm-vi--mô-hình-kinh-doanh)
2. [Quy tắc nghiệp vụ cốt lõi](#2-quy-tắc-nghiệp-vụ-cốt-lõi)
3. [Vai trò, quyền hạn & gói dịch vụ](#3-vai-trò-quyền-hạn--gói-dịch-vụ)
4. [Quy ước kỹ thuật chung](#4-quy-ước-kỹ-thuật-chung)
5. [Xác thực & phiên làm việc](#5-xác-thực--phiên-làm-việc)
6. [Chỉ mục API theo module](#6-chỉ-mục-api-theo-module)
7. [Quy trình nghiệp vụ & sơ đồ](#7-quy-trình-nghiệp-vụ--sơ-đồ)
8. [Căn cứ pháp lý & quy tắc thuế](#8-căn-cứ-pháp-lý--quy-tắc-thuế)
9. [Thuật ngữ](#9-thuật-ngữ)
10. [Nhật ký thay đổi](#10-nhật-ký-thay-đổi)

---

## 0. CÁC QUYẾT ĐỊNH CẦN DUYỆT & CÂU HỎI MỞ

### 0.1. Quyết định thiết kế (chủ dự án đã chốt)

| Mã | Quyết định | Đã chốt | Phương án khác đã loại |
|---|---|---|---|
| D1 | Kiểu khóa chính | **UUIDv7** (sắp theo thời gian, chỉ mục B-Tree ít phân mảnh), cho phép máy khách tự sinh để chống gửi trùng khi mạng chập chờn | Số nguyên tự tăng; UUIDv4 |
| D2 | Kiểu tiền, số lượng, thuế suất | Tiền: số nguyên VNĐ (`bigint`). Số lượng: `numeric(18,3)`. Thuế suất: tỷ lệ thập phân `numeric(6,4)` (0.0100 = 1%) | `DECIMAL(18,2)` cho tiền |
| D3 | Múi giờ | Lưu UTC (`timestamptz`); **mọi ranh giới ngày/tháng/quý tính theo `Asia/Ho_Chi_Minh`** | Cắt theo UTC (sai kỳ thuế) |
| D4 | Tồn kho | Sổ kho `StockMovement` là nguồn gốc; `Product.stockQuantity` là số cache luôn bằng tổng sổ kho | Chỉ lưu số tồn |
| D5 | Phân quyền | 3 vai trò + **cờ quyền chi tiết** gắn từng người dùng (để thực hiện "ủy quyền") | Chỉ 3 vai trò cứng |
| D6 | Cấu trúc cửa hàng | 1 cửa hàng = 1 kho = 1 bộ sổ. Chưa có chi nhánh (mọi bảng vẫn có `storeId` để mở rộng) | Có chi nhánh ngay |
| D7 | Định danh đăng nhập | **Email + mật khẩu.** Email bắt buộc, duy nhất toàn hệ thống. `username` chỉ là tên định danh nội bộ, duy nhất **theo cửa hàng**. ADMIN tạo thẳng tài khoản nhân viên (kèm mật khẩu ban đầu); nhân viên đổi mật khẩu sau, lần đầu bị buộc đổi | Tên đăng nhập duy nhất toàn hệ thống; mời – kích hoạt hai giai đoạn (hiện tại) |
| D8 | Phiên đăng nhập | **Access token 24 giờ + `tokenVersion`** trên `User`. Token mang `tokenVersion`; mỗi request so với giá trị trong cơ sở dữ liệu. Khóa, xóa tài khoản, đổi mật khẩu, đổi vai trò/quyền thì tăng `tokenVersion` → token cũ vô hiệu ngay. Không refresh token, không bảng phiên | Access token ngắn + refresh token xoay vòng |
| D9 | Vòng đời hóa đơn | `PENDING_PAYMENT → COMPLETED / CANCELLED`. Hóa đơn `COMPLETED` **không sửa, không hủy**; sai sót xử lý bằng phiếu đổi trả | Cho phép hủy hóa đơn trong ngày |
| D10 | Xác nhận thanh toán chuyển khoản | **Hai lớp:** (1) xác nhận **thủ công** tại quầy (quyền riêng, đánh dấu `MANUAL`, ghi người xác nhận) để bán hàng không bị chặn; (2) **đối soát bằng nhập sao kê Excel/CSV** do ADMIN thực hiện, tự khớp theo `transferCode` và đối chiếu ngược các khoản đã xác nhận thủ công. Nhận giao dịch tự động theo thời gian thực qua API `[HOÃN]` | Chỉ tự động |
| D11 | Doanh thu tính thuế | Lấy từ **hóa đơn đã bán** (trừ đổi trả), **không phụ thuộc** đã đối soát hay chưa | Chỉ tính phần đã đối soát (bản cũ) |
| D12 | Giá vốn | Bình quân gia quyền di động | Nhập trước xuất trước, giá vốn chuẩn |
| D13 | Kiểm kê | Phiếu `DRAFT → APPROVED`; chênh lệch tính tại **thời điểm đếm**, ghi vào sổ kho bằng bút toán chênh lệch (không ghi đè số tồn) | Ghi đè `stockQuantity = actual` (bản cũ) |
| D14 | Hết hạn gói dịch vụ | Chế độ **chỉ đọc + xuất sổ sách**, không xóa dữ liệu; có thời gian ân hạn | Khóa hẳn |
| D15 | Kênh thu phí thuê bao | Lõi chỉ hỏi bảng `entitlement`, tách khỏi kênh thu (xem 1.4). **V1 ưu tiên thu ngoài** (chuyển khoản/VietQR, web); Google Play Billing để sau, thêm cổng mà không đổi nghiệp vụ. Vấn đề Google Play tạm gác | — |
| D16 | Đổi trả hàng lỗi | Mỗi dòng trả có cờ `restock`: có thì cộng lại tồn bán được, không thì ghi nhận hủy/hỏng | Luôn cộng lại tồn (bản cũ) |
| D17 | Danh mục sản phẩm | **Một cấp**; mỗi sản phẩm tối đa một danh mục. Nhiều cấp, nhiều danh mục mỗi sản phẩm: bàn lại sau V1 | Đa cấp, nhiều-nhiều ngay từ đầu |
| D18 | Quy ước tên trường API | **`snake_case`** cho JSON và tham số truy vấn (khớp mã nguồn đã có và cơ sở dữ liệu) | `camelCase` |
| D19 | Hủy phiếu thu chi | Chỉ ADMIN (`account.manage`); bắt buộc lý do; sinh một dòng sổ cái đối ứng, phiếu `VOIDED` một chiều; hủy phiếu thu khác là chi ra, áp `BR-CASH-01` (chủ dự án chốt 2026-10-28, DC-1, DC-3) | MANAGER cũng hủy được; sửa hoặc xóa dòng sổ cái cũ |
| D20 | Thời điểm phiếu thu chi | Mặc định lúc tạo; lùi tối đa 30 ngày giờ Việt Nam; không cho tương lai, không dung sai (chủ dự án chốt 2026-10-28, DC-2) | Cho nhập tùy ý; cho phép tương lai |
| D21 | MANAGER xem báo cáo sổ quỹ mọi tài khoản | Chỉ xem, khớp quyền xem tài khoản của M1; STAFF không truy cập (chủ dự án chốt 2026-10-28, DC-4) | MANAGER không xem báo cáo |

### 0.2. Câu hỏi cần kế toán / nguồn pháp lý xác nhận (`[XÁC MINH]`)
1. Số hiệu và hiệu lực các văn bản đang được dẫn chiếu (xem mục 8) có còn đúng không.
2. Ngưỡng doanh thu và cách tính thuế GTGT/TNCN của hộ kinh doanh (năm, quý, lũy kế, xử lý khi vượt ngưỡng giữa năm).
3. Tên và mã các mẫu sổ kế toán hộ kinh doanh hiện hành (bản cũ ghi S1/S2/S3-HKD).
4. Ngày ghi nhận doanh thu: ngày bán hay ngày tiền về tài khoản (bản cũ ghi ngày giao dịch ngân hàng).
5. Đổi trả hàng khác kỳ: trừ vào kỳ phát sinh đổi trả hay điều chỉnh kỳ bán gốc.
6. Khoản "thu khác" (ngoài bán hàng) có tính vào doanh thu tính thuế không.
7. Thời hạn lưu trữ chứng từ, dữ liệu kế toán.
8. Tờ khai theo kỳ nào (tháng/quý) và định dạng nộp điện tử hiện hành.

### 0.3. Câu hỏi sản phẩm (kết quả chốt)
| # | Câu hỏi | Kết quả |
|---|---|---|
| 1 | Google Play Billing hay thu ngoài | **Tạm bỏ qua.** V1 thu ngoài (xem `D15`) |
| 2 | Mã hóa đơn offline | **Không áp dụng**: chỉ bán khi online (`BR-POS-10`), mã hóa đơn do máy chủ cấp |
| 3 | Trả một phần combo | **V1 không hỗ trợ**, trả nguyên gói (`BR-RET-05`) |
| 4 | Hạn mức hoàn tiền cần duyệt | `refundApprovalThreshold`, mặc định 0 (tắt); > 0 thì vượt ngưỡng cần MANAGER/ADMIN duyệt (`BR-RET-07`) |
| 5 | AI và dữ liệu khách hàng | Chỉ gửi dữ liệu tổng hợp, không gửi thông tin cá nhân (`BR-AI-04`) |
| 6 | Xác minh email khi đăng ký | **V1 bỏ OTP**, chỉ kiểm tra định dạng và chưa tồn tại |
| 7 | Nhân viên không có email | **Bắt buộc có email** |
| 8 | Token hết hạn khi offline quá 24 giờ | **Chỉ dùng app khi online**, không bán offline (đã chốt) |
| 9 | Thông báo đẩy | **Chưa làm.** Chưa có hướng lấy dữ liệu từ ngân hàng nên chưa có sự kiện để đẩy; ứng dụng tự hỏi máy chủ định kỳ. Khi làm cần thêm bảng lưu mã đẩy từng điện thoại |
| 10 | Khóa ứng dụng PIN/sinh trắc học | **Làm cục bộ**: nền quá 5 phút thì yêu cầu sinh trắc hoặc PIN 4 số (`BR-SEC-07`) |

**Tạm hoãn (`[HOÃN]`) — chỉ phần cần API ngân hàng:** nhận giao dịch tự động theo thời gian thực (webhook) và **đồng bộ số dư tài khoản** từ ngân hàng, vì chưa có API. **Không hoãn đối soát:** ADMIN nhập sao kê Excel/CSV thủ công, hệ thống tự khớp, xử lý lệch tiền và rà soát khoản xác nhận thủ công (mục 2.7, M10). Số dư tài khoản ngân hàng vẫn là **số dư sổ sách**, chỉ đổi bằng chứng từ trong hệ thống (`BR-REC-06`); số dư ghi trong sao kê chỉ để tham chiếu.

---

## 1. TỔNG QUAN, PHẠM VI & MÔ HÌNH KINH DOANH

### 1.1. Bối cảnh & mục tiêu
Hệ sinh thái quản lý cho **hộ kinh doanh cá thể** tại Việt Nam gồm:
* **Backend**: máy chủ API trung tâm (Python / FastAPI, PostgreSQL), xử lý nghiệp vụ, đối soát giao dịch ngân hàng, chuẩn bị số liệu kê khai thuế.
* **Frontend Mobile**: ứng dụng Android Native 100% Jetpack Compose, chạy trên **điện thoại Android thông thường**. Không yêu cầu máy POS hay phần cứng chuyên dụng (xem 1.5).

**Mục tiêu cốt lõi:**
1. Quản lý kho: danh mục, combo, bảo hành theo serial, hạn sử dụng (FEFO), kiểm kê.
2. Bán hàng tại quầy, quét mã vạch bằng camera, thanh toán 100%, **không cho khách nợ**. Ứng dụng chỉ dùng khi online.
3. Nhập hàng, theo dõi công nợ phải trả nhà cung cấp.
4. Nhập sao kê ngân hàng (Excel/CSV) để **đối soát** với các khoản thanh toán chuyển khoản, phát hiện lệch tiền, chưa khớp, và đối chiếu các khoản đã xác nhận thủ công. `[HOÃN]` nhận giao dịch tự động và đồng bộ số dư qua API ngân hàng.
5. Sổ quỹ, thu chi, báo cáo doanh thu và dòng tiền thực nhận, số liệu và tệp kê khai thuế hộ kinh doanh.
6. Trợ lý AI hỏi đáp số liệu kinh doanh, chỉ dựa trên dữ liệu thật của hệ thống.
7. Gói dịch vụ thuê bao theo cửa hàng (mục 1.4).

### 1.2. Người dùng
| Vai trò | Ai | Thiết bị điển hình |
|---|---|---|
| ADMIN | Chủ hộ kinh doanh | Điện thoại cá nhân |
| MANAGER | Quản lý cửa hàng, thủ kho | Điện thoại cá nhân |
| STAFF | Thu ngân, nhân viên bán hàng | Điện thoại cá nhân (hoặc điện thoại của cửa hàng cấp) |

### 1.3. Phạm vi phiên bản này
**Trong phạm vi:** bán lẻ tại quầy, nhập kho, nợ nhà cung cấp, đổi trả, kiểm kê, thu chi, đối soát chuyển khoản, báo cáo, hỗ trợ kê khai thuế, trợ lý AI chỉ đọc, thuê bao.

**Ngoài phạm vi (ghi rõ để không bị hiểu nhầm):**
* Bán hàng trên sàn thương mại điện tử (Shopee, TikTok, Lazada) và kho nhiều chi nhánh.
* Công nợ khách hàng (bán chịu) — **bị cấm theo nghiệp vụ**, không phải chưa làm.
* Trả hàng cho nhà cung cấp, đặt hàng nhà cung cấp (purchase order), lương nhân viên chi tiết.
* Tự động chuyển tiền hoàn trả vào tài khoản khách; tự nộp tờ khai lên cổng thuế.
* Xuất hóa đơn điện tử theo quy định hóa đơn (hệ thống lập biên lai bán hàng để chia sẻ dạng ảnh/PDF, không thay thế hóa đơn điện tử; không in qua máy in nhiệt ở phiên bản này). `[XÁC MINH]` nghĩa vụ hóa đơn điện tử với hộ kinh doanh.

### 1.4. Mô hình kinh doanh

**Mô hình: thuê bao theo cửa hàng (subscription) có dùng thử.** Không dùng quảng cáo, không bán đứt.

| Phương án | Kết luận | Lý do |
|---|---|---|
| Quảng cáo (AdMob...) | Không dùng | Màn hình thu ngân và dữ liệu tài chính, thuế là nơi quảng cáo làm giảm tin cậy và chậm quầy; doanh thu quảng cáo thấp, không bù được chi phí máy chủ |
| Mua đứt ứng dụng | Không dùng | Backend, webhook ngân hàng, AI có chi phí vận hành liên tục; quy định thuế và biểu mẫu thay đổi nên phải cập nhật liên tục |
| Thuê bao theo cửa hàng | **Chọn** | Doanh thu định kỳ khớp chi phí định kỳ; có thể phân gói theo giá trị |
| Mua trong ứng dụng (IAP) | Chỉ là một **kênh thu phí**, không phải mô hình | Xem dưới |

**Nguyên tắc thiết kế bắt buộc:**
1. **Tách "kênh thu tiền" khỏi "quyền sử dụng".** Ứng dụng và các module nghiệp vụ chỉ hỏi máy chủ cửa hàng này **đang có quyền gì** (`entitlement`). Kênh thu (chuyển khoản/VietQR thủ công, web, Google Play Billing, đại lý giới thiệu) ghi vào `StoreSubscription.source`; đổi hoặc thêm kênh không làm đổi nghiệp vụ.
2. **Khóa theo chi phí biến đổi hoặc giá trị gia tăng**, không khóa tính toàn vẹn: số nhân viên, đối soát tự động qua webhook, báo cáo và xuất tờ khai, AI.
3. **Không bao giờ khóa dữ liệu kế toán.** Hết hạn thì chuyển chế độ chỉ đọc và vẫn xuất được sổ sách, tệp thuế (`BR-SUB-03`).
4. **Chỉ dùng khi online:** ứng dụng không bán offline, không cache quyền sử dụng có hạn. Máy chủ kiểm tra `entitlement` ở mỗi request.
5. **Kênh Google Play chưa chốt (`D15`).** Nếu phát hành trên Google Play và bán gói thuê bao ngay trong app, Google có thể yêu cầu dùng Play Billing; điều này cần kiểm tra chính sách hiện hành `[XÁC MINH]`. Vì chỉ dùng điện thoại thông thường, **Google Play gần như là kênh phân phối chính** (không còn kịch bản cài riêng vào máy POS), nên câu hỏi này quan trọng hơn bản trước. Hai hướng: (a) thu thuê bao trong ứng dụng qua Play Billing; (b) thu ngoài ứng dụng (web, chuyển khoản/VietQR thủ công) rồi người dùng đăng nhập để dùng, với điều kiện ứng dụng không dẫn người dùng đi thanh toán ngoài Play nếu chính sách cấm `[XÁC MINH]`. Thiết kế ở nguyên tắc 1 chịu được cả hai.

**Nguồn thu phụ (để định hướng, chưa thiết kế):** đại lý giới thiệu, dịch vụ cài đặt và nhập dữ liệu ban đầu, phí thêm nhân viên.

Chi tiết gói, trạng thái, bảng dữ liệu: mục 3.4, `BR-SUB-*`, và nhóm bảng Subscription trong DATABASE_SPECIFICATION.

### 1.5. Nguyên tắc vận hành: một chiếc điện thoại, đủ cho mọi vai trò

Mục tiêu là **tiện lợi**: chỉ cần điện thoại Android và mạng di động, không máy POS, không máy in nhiệt, không máy quét chuyên dụng. Một ứng dụng duy nhất; màn hình và chức năng hiển thị theo vai trò và cờ quyền (mục 3).

| Vai trò | Làm gì trên điện thoại |
|---|---|
| ADMIN | Xem tổng quan trong ngày (doanh thu, tiền về, khoản chưa khớp); **duyệt từ xa** hoàn tiền, kiểm kê, xác nhận thủ công; tạo và khóa nhân viên, cấp quyền; xem sổ quỹ, báo cáo, số liệu thuế; hỏi trợ lý AI; quản lý gói dịch vụ |
| MANAGER | Nhập hàng, theo dõi kho, kiểm kê, quản lý sản phẩm, tiếp nhận và duyệt đổi trả (theo quyền), xử lý khoản chuyển khoản chưa khớp (theo quyền) |
| STAFF | Bán hàng, quét mã vạch bằng camera, hiển thị mã QR cho khách quét, nhận tiền mặt, tiếp nhận đổi trả, tra cứu bảo hành |

**Hệ quả thiết kế:**
1. **Không phụ thuộc phần cứng.** Quét mã bằng camera; mã QR thanh toán hiển thị trên màn hình điện thoại; **biên lai là ảnh/PDF** chia sẻ qua Zalo, tin nhắn hoặc email. In nhiệt qua Bluetooth `[HOÃN]`.
2. **Điện thoại cá nhân là thiết bị đăng nhập** (mục 5): mất máy thì khóa tài khoản từ xa.
3. **Kiểm soát từ xa là tính năng chính, không phải phụ:** ADMIN/MANAGER cần thấy và xử lý việc cần duyệt ngay trên điện thoại. Thông báo đẩy chưa làm ở V1 (mục 0.3, câu 9); ứng dụng tự hỏi máy chủ định kỳ khi đang mở.
4. **Chỉ dùng khi online.** Không bán offline (`BR-POS-10`).
5. **Màn hình dọc, thao tác một tay**, chữ và nút đủ lớn cho điều kiện quầy hàng đông.


---

## 2. QUY TẮC NGHIỆP VỤ CỐT LÕI

Mọi lập trình viên và AI Agent bắt buộc tuân thủ. Mỗi quy tắc có mã để dẫn chiếu trong đặc tả module, test và review. **Máy chủ là nơi quyết định cuối cùng về tiền, tồn kho, thuế; ứng dụng không bao giờ là nguồn tin cậy.**

### 2.1. Sản phẩm & tồn kho (`BR-PRD`)
* **BR-PRD-01 Loại sản phẩm.**
  * `GOODS`: hàng hóa; trừ tồn khi bán; có thể có bảo hành và hạn sử dụng.
  * `SERVICE`: dịch vụ; `isInventoryTracked = false` (bắt buộc); không nhập kho, không bảo hành, không hạn sử dụng.
  * `COMBO`: gói gồm ≥ 1 thành phần qua `ComboComponent`. Thành phần chỉ được là `GOODS` hoặc `SERVICE`, **không lồng combo**. Combo **không có tồn riêng**: tồn khả dụng = nhỏ nhất của (tồn thành phần ÷ số lượng cần). Không nhập kho trực tiếp cho combo.
* **BR-PRD-02 Khai báo sản phẩm mới.** Ô tồn kho mặc định 0 và **khóa cứng** ở màn hình danh mục. Tồn kho **chỉ thay đổi qua chứng từ**: phiếu nhập, hóa đơn bán, phiếu đổi trả, phiếu kiểm kê (gồm loại **nhập tồn đầu kỳ** cho cửa hàng đang có sẵn hàng). *(Bản cũ ghi "chỉ được tăng" là thiếu: bán hàng làm giảm.)*
  * *Thêm nhanh tại màn nhập hàng:* cho phép tạo sản phẩm mới ngay trong phiếu nhập, yêu cầu quyền `product.write` hoặc được ủy quyền.
* **BR-PRD-03 Sổ kho.** Mọi thay đổi tồn sinh một dòng `StockMovement` (số lượng có dấu, tồn sau, giá vốn đơn vị, chứng từ gốc). `Product.stockQuantity` luôn bằng tổng `StockMovement` của sản phẩm. Tồn `GOODS` **không âm** khi bán trực tuyến (ngoại lệ: `BR-POS-10`).
* **BR-PRD-04 Mã định danh.** SKU và barcode duy nhất trong phạm vi cửa hàng (chỉ xét sản phẩm chưa xóa), **không phân biệt hoa thường** (`ABC-1` và `abc-1` là cùng một mã). Barcode có thể trống.
* **BR-PRD-05 Thuế.** Mỗi sản phẩm thuộc một nhóm ngành tính thuế (`TaxCategory`); thuế suất lấy từ nhóm ngành tại thời điểm bán rồi **chụp snapshot** vào dòng hóa đơn. Mặc định lấy nhóm của cửa hàng. Không đặt thuế suất riêng trên sản phẩm.
* **BR-PRD-06 Giá vốn.** Bình quân gia quyền di động. Khi nhập: `giá vốn mới = (tồn cũ × giá vốn cũ + số lượng nhập × giá nhập) ÷ (tồn cũ + số lượng nhập)`, làm tròn nửa lên về VNĐ nguyên **một lần ở kết quả cuối (không dùng thành tiền dòng đã làm tròn)**; tồn cũ = 0 thì giá vốn = giá nhập. Mỗi dòng hóa đơn chụp `costPrice` tại lúc bán. Giá vốn combo = tổng giá vốn thành phần. Đổi trả cộng lại tồn theo giá vốn của dòng hóa đơn gốc.
* **BR-PRD-07 Lô và hạn sử dụng.** Sản phẩm `trackExpiry`: nhập hàng bắt buộc có số lô và hạn dùng; bán **tự động xuất theo FEFO** (hết hạn trước xuất trước); **không bán lô đã hết hạn**; tổng tồn các lô = `stockQuantity`; ngưỡng cảnh báo cận hạn lấy từ cấu hình cửa hàng.
* **BR-PRD-08 Xóa sản phẩm.** Chỉ xóa mềm. Ngừng kinh doanh (`STOP_SELLING`) thì ẩn khỏi POS nhưng vẫn hiện trong lịch sử. API tra cứu theo barcode vẫn **trả** sản phẩm `STOP_SELLING` kèm `business_status` để thu ngân biết lý do; máy chủ chặn bán ở bước chốt đơn (`PRODUCT_NOT_SELLABLE`).
* **BR-PRD-09 Bảo hành & serial.** Sản phẩm `trackWarranty`: bán bắt buộc nhập serial/IMEI; **một serial một đơn vị** (dòng có serial tách quantity = 1). Serial duy nhất trên các dòng đã bán chưa trả của cùng sản phẩm trong cửa hàng. Số ngày bảo hành chụp snapshot vào dòng hóa đơn; `warrantyEndDate = ngày bán + warrantyDays` (tính theo giờ Việt Nam). Tra cứu bảo hành (M6) tìm serial không phân biệt hoa thường, khớp chính xác, tối đa 100 ký tự; hai serial khác hoa thường được coi là khác nhau khi bán (M5) nhưng cùng khớp một lần tra.
* **BR-PRD-10 Cảnh báo tồn thấp.** `stockQuantity ≤ minStockAlert` thì hiện cảnh báo (chỉ cảnh báo, không chặn bán).
* **BR-PRD-11 Tra cứu bảo hành (M6).** Chỉ đọc; chỉ máy có serial của hóa đơn `COMPLETED`. Trạng thái tính lúc truy vấn theo ngày lịch giờ Việt Nam: `ACTIVE` (còn hơn 30 ngày), `EXPIRING` (còn từ 0 đến 30 ngày), `EXPIRED` (quá hạn), `RETURNED` (đã trả hết), `NO_WARRANTY` (`warrantyDays = 0`); ngưỡng 30 ngày là hằng trong mã. Mọi người có `sale.create` (kể cả STAFF) tra cứu toàn bộ máy đã bán của cửa hàng: ngoại lệ so với quy tắc "STAFF chỉ thấy hóa đơn của mình" của POS (M5), chỉ áp cho các API `/warranty*`. Không bao giờ trả giá nhập, giá vốn, tồn kho, thanh toán chi tiết (chủ dự án chốt 2026-10-30).

### 2.2. Bán hàng & thanh toán tại quầy (`BR-POS`, `BR-PAY`)
* **BR-POS-01 Giá do máy chủ quyết định.** Ứng dụng chỉ gửi `productId`, số lượng, serial. Đơn giá = `Product.sellingPrice` tại thời điểm chốt. Muốn sửa giá bán, người dùng phải có quyền `price.override`, gửi giá mới và lý do; việc sửa được ghi nhật ký. *(Bản cũ cho ứng dụng gửi `sellingPrice` tự do: sai.)*
* **BR-POS-02 Kiểm tồn thời gian thực.** `GOODS` không được thêm vào đơn hoặc chốt đơn vượt tồn. Kiểm tra và trừ tồn thực hiện nguyên tử trong một giao dịch cơ sở dữ liệu để tránh bán vượt khi nhiều máy cùng bán.
* **BR-POS-03 Khuyến mãi.** Tối đa một voucher mỗi hóa đơn. Máy chủ kiểm tra hạn dùng, giá trị đơn tối thiểu, giảm tối đa, giới hạn lượt dùng, rồi tự tính số tiền giảm. Giảm giá thủ công cần quyền `discount.manual` và không vượt mức tối đa trong cấu hình cửa hàng. Điểm tích lũy được dùng để giảm giá theo cấu hình cửa hàng.
* **BR-POS-04 Phân bổ giảm giá.** Tổng giảm giá của hóa đơn được **phân bổ cho từng dòng theo tỷ lệ thành tiền**; phần dư làm tròn cộng vào dòng có thành tiền lớn nhất. Doanh thu tính thuế và tiền hoàn trả đều dựa trên thành tiền **sau giảm** của từng dòng.
* **BR-POS-05 Bán combo.** Hóa đơn có một dòng cha (giá combo) và các dòng con (thành phần). Giá combo được **phân bổ cho dòng con theo tỷ lệ giá niêm yết thành phần**, phần dư vào dòng con lớn nhất. Trừ kho từng dòng con. Dòng cha chỉ để hiển thị và in; **doanh thu và thuế lấy từ dòng con** để không tính trùng.
* **BR-POS-06 Thanh toán đủ 100%, không nợ.** Tổng các khoản thanh toán đã xác nhận phải **bằng đúng** số tiền phải trả. Không có tùy chọn ghi nợ, không có hóa đơn thanh toán thiếu. Hỗ trợ chia thanh toán (tiền mặt + chuyển khoản...). Tiền mặt: nhập số khách đưa, hệ thống tính tiền thừa; số tiền ghi nhận cho hóa đơn là số **sau khi trừ tiền thừa**.
* **BR-POS-07 Trạng thái hóa đơn.**
  * Tạo hóa đơn: nếu mọi khoản thanh toán xác nhận tức thì (tiền mặt, thẻ, ví điện tử) → `COMPLETED` ngay.
  * Có khoản `VIETQR` hoặc `BANK_TRANSFER` → `PENDING_PAYMENT` cho đến khi các khoản đó được xác nhận (BR-REC, BR-POS-08).
  * Khi vào `PENDING_PAYMENT`, **giữ tồn** (trừ kho ngay). Hết hạn chờ (mặc định 15 phút, cấu hình được) → hóa đơn `CANCELLED`, hoàn tồn, các khoản chờ `EXPIRED`. Trong lúc chờ, thu ngân được đổi phương thức (hủy mã QR, thu tiền mặt thay thế).
  * Tiền về sau khi đã hết hạn: ghi nhận giao dịch ngân hàng là chưa khớp, lý do `EXPIRED_PAYMENT`, xử lý thủ công (hoàn tiền khách hoặc mở lại đơn).
* **BR-POS-08 Xác nhận thủ công.** Người có quyền `payment.confirm_manual` có thể xác nhận một khoản chuyển khoản khi chưa thấy webhook (khách xuất trình màn hình chuyển tiền). Khoản đó gắn dấu `MANUAL`, người xác nhận, thời điểm; khi ADMIN nhập sao kê có giao dịch thật thì hệ thống tự liên kết (`MANUAL_CONFIRMED`, `BR-REC-09`). **Trong V1 đây là đường xác nhận chuyển khoản chính.** Khoản xác nhận thủ công quá 48 giờ vẫn chưa có giao dịch ngân hàng được liệt kê vào danh sách "cần rà soát" (`BR-REC-09`).
* **BR-POS-09 Bất biến của hóa đơn.** Hóa đơn `COMPLETED` không sửa, không hủy. Sai sót xử lý bằng phiếu đổi trả (BR-RET). Mã hóa đơn do máy chủ cấp, tăng dần, không trùng trong cửa hàng.
* **BR-POS-10 Chỉ bán khi có mạng.** Chốt: ứng dụng **chỉ bán hàng khi online**; không có bán offline và không có mã hóa đơn tạm. UUID `invoiceId` do máy khách sinh vẫn dùng để chống tạo trùng khi gửi lại lúc mạng chập chờn (mục 4.7).
* **BR-PAY-01 Mã chuyển khoản.** Mỗi khoản thanh toán `VIETQR`/`BANK_TRANSFER` có **mã chuyển khoản riêng** (`transferCode`): chữ hoa và số, độ dài cố định, **không dấu gạch, không khoảng trắng** (ngân hàng thường loại ký tự đặc biệt khỏi nội dung). Mã này đi vào nội dung QR. Mã hóa đơn hiển thị cho người xem **không** được dùng làm nội dung chuyển khoản.
* **BR-PAY-02 Tài khoản nhận.** Tạo QR cần tài khoản `BANK` đang hoạt động có mã ngân hàng và số tài khoản. Số tài khoản ngân hàng đang hoạt động là **duy nhất toàn hệ thống** (để webhook xác định đúng cửa hàng).
* **BR-PAY-03 Phí thanh toán.** `paymentFee` tính theo cấu hình phí của tài khoản (ví dụ thẻ) tại lúc thanh toán; dùng cho công thức dòng tiền thực nhận.
* **BR-PAY-04 Phương thức & xác nhận.**

| Phương thức | Xác nhận | Đối soát ngân hàng |
|---|---|---|
| `CASH` | Tức thì | Không |
| `CARD`, `E_WALLET` | Tức thì (thu ngân xác nhận) | Không (đối chiếu ngoài hệ thống) |
| `VIETQR`, `BANK_TRANSFER` | Qua đối soát hoặc xác nhận thủ công | Có |

### 2.3. Mua hàng & nợ nhà cung cấp (`BR-PUR`)
* **BR-PUR-01 Phiếu nhập.** Có nhà cung cấp, ≥ 1 dòng; `tổng = Σ thành tiền`; `0 ≤ trả ngay ≤ tổng`. Trả ngay > 0 thì phải chọn tài khoản chi; tài khoản chi không được âm số dư trừ khi tài khoản cho phép âm (`BR-CASH-01`).
* **BR-PUR-02 Ghi nợ.** `còn nợ = tổng − trả ngay`. Còn nợ > 0 thì tự sinh **một** `SupplierDebt` (hạn trả tùy chọn) và cộng vào `Supplier.currentDebt`. Cửa hàng được mua gối đầu từ nhà cung cấp.
* **BR-PUR-03 Trả nợ.** Mỗi lần trả sinh `SupplierDebtPayment`, không vượt số còn nợ, giảm `remainAmount`, cập nhật trạng thái `UNPAID → PARTIAL → PAID`, giảm `Supplier.currentDebt`, chi từ tài khoản đã chọn. `Supplier.currentDebt` luôn bằng tổng còn nợ các khoản chưa tất toán của nhà cung cấp đó.
* **BR-PUR-04 Hiệu lực.** Phiếu nhập `COMPLETED` tăng tồn, cập nhật giá vốn (BR-PRD-06), tạo lô nếu có hạn dùng. Không sửa phiếu đã hoàn tất. Hủy phiếu chỉ cho phép khi chưa có khoản trả nợ nào và hàng của phiếu chưa bị tiêu thụ (chưa có bán/xuất từ các lô đó); ngoài ra xử lý bằng kiểm kê. `[CẦN DUYỆT]`

### 2.4. Đổi trả hàng (`BR-RET`)
* **BR-RET-01** Chỉ trả theo hóa đơn `COMPLETED` của cùng cửa hàng; mỗi dòng: số lượng trả ≤ đã bán − đã trả. Hàng có serial: xác định đúng serial trả.
* **BR-RET-02 Giá hoàn.** Đơn giá hoàn = thành tiền dòng sau giảm ÷ số lượng của dòng hóa đơn gốc; không vượt số đã thu. Điểm tích lũy được hoàn tỷ lệ. **Hóa đơn có voucher không được trả một phần:** phải trả toàn bộ số hàng còn lại của hóa đơn trong một phiếu (`RETURN_FULL_REQUIRED`); voucher được hoàn lại khi trả hết (chủ dự án chốt 2026-10-28).
* **BR-RET-03 Hoàn tiền.** Bằng tiền mặt hoặc chuyển khoản (chuyển khoản thực hiện thủ công, hệ thống chỉ ghi nhận), chi từ tài khoản đã chọn; áp dụng điều kiện số dư (`BR-CASH-01`).
* **BR-RET-04 Hồi kho.** Mỗi dòng trả có cờ `restock`: `true` → cộng lại tồn bán được (`RETURN_IN`); `false` (hàng lỗi, hỏng) → ghi nhận hủy hỏng (`WRITE_OFF`), **không** cộng tồn bán được. Quyết định `D16`.
* **BR-RET-05 Combo.** Trả theo nguyên dòng combo (các dòng con theo tỷ lệ); chưa hỗ trợ trả riêng một thành phần.
* **BR-RET-06 Ảnh hưởng thuế.** Tiền hoàn giảm doanh thu của kỳ **phát sinh việc trả hàng** (giờ Việt Nam). `[XÁC MINH]` cách xử lý khi trả khác kỳ.
* **BR-RET-07 Duyệt.** Mọi vai trò có quyền `return.create` được tiếp nhận trả hàng. ADMIN cấu hình `refundApprovalThreshold`: mặc định 0 (tắt, ai có quyền cũng hoàn được). Nếu > 0 (ví dụ 500.000 VNĐ), phiếu có số tiền hoàn vượt ngưỡng vào `PENDING_APPROVAL`, chỉ MANAGER hoặc ADMIN được duyệt chi.
* **BR-RET-08 Đổi hàng** = một phiếu trả + một hóa đơn bán mới; chênh lệch xử lý bằng thanh toán/hoàn tiền bình thường.

### 2.5. Kiểm kê (`BR-STK`)
* **BR-STK-01** Phiếu kiểm kê có hai loại: `COUNT` (đếm định kỳ) và `OPENING_BALANCE` (nhập tồn đầu kỳ). Trạng thái `DRAFT → APPROVED / CANCELLED`. Hàng theo dõi hạn dùng chưa có lô được nhập tồn đầu kỳ bằng cách khai báo lô mới ngay trên dòng phiếu `OPENING_BALANCE` (`new_batch`).
* **BR-STK-02** Người có quyền `stock.count` tạo phiếu và nhập số đếm; chỉ MANAGER/ADMIN duyệt (`stock.adjust.approve`).
* **BR-STK-03 Chênh lệch tính tại thời điểm đếm.** Mỗi dòng ghi `countedAt` và số tồn hệ thống tại thời điểm đó (lấy từ sổ kho). `chênh lệch = số đếm − tồn tại thời điểm đếm`. Duyệt phiếu ghi một bút toán chênh lệch (`ADJUST_IN`/`ADJUST_OUT`) vào sổ kho; **không ghi đè số tồn**, nên các lần bán diễn ra trong lúc đếm không bị mất.
* **BR-STK-04** Phần thiếu hụt được lưu lại làm căn cứ giải trình hao hụt.

### 2.6. Sổ quỹ & thu chi (`BR-CASH`)
* **BR-CASH-01 Sổ cái tiền.** Mọi thay đổi số dư tài khoản sinh một dòng `AccountTransaction` (số tiền có dấu, số dư sau, chứng từ gốc). `currentBalance = Σ AccountTransaction.signedAmount` (đã gồm dòng `OPENING`, `BR-CASH-02`). Tài khoản không được âm số dư trừ khi cấu hình `allowNegative` (mặc định: tiền mặt và ví không được âm; ADMIN bật được cho tài khoản ngân hàng).
* **BR-CASH-02 Số dư ban đầu** của tài khoản là một dòng `OPENING`.
* **BR-CASH-03 Điều chỉnh (kiểm kê quỹ).** Chỉ ADMIN; bắt buộc lý do; sinh giao dịch `ADJUSTMENT` bằng chênh lệch và ghi nhật ký.
* **BR-CASH-04 Chuyển quỹ** giữa hai tài khoản (ví dụ nộp tiền mặt vào ngân hàng): ADMIN/MANAGER, cần `cashbook.write` và `can_view_balances`; STAFF được cấp `cashbook.write` không chuyển quỹ (`403 PERMISSION_DENIED`). Sinh hai giao dịch `TRANSFER_OUT`/`TRANSFER_IN` trong cùng một giao dịch dữ liệu; chống ghi lặp theo `id` (cùng `id` cùng nội dung trả kết quả cũ, khác nội dung `409 DUPLICATE_REQUEST`); số tiền là số nguyên `1..MAX_MONEY_VND` (10.000.000.000.000) (chủ dự án chốt 2026-10-29).
* **BR-CASH-05 Đóng tài khoản.** Chỉ khi số dư bằng 0; tài khoản đã đóng không dùng cho chứng từ mới; không xóa vật lý.
* **BR-CASH-06 Tài khoản mặc định.** Mỗi cửa hàng luôn có ít nhất một tài khoản tiền mặt (tạo tự động khi đăng ký) và mỗi loại tài khoản có tối đa một tài khoản mặc định đang hoạt động.
* **BR-CASH-07 Thu chi.** Danh mục thu chi có loại `EXPENSE` hoặc `OTHER_INCOME` và cờ chi phí được trừ khi tính thuế. Chỉ ADMIN/MANAGER lập phiếu (STAFF được cấp `cashbook.write` cũng lập được, xem dưới). Chi phí nhập hàng không nhập lại ở thu chi (đã có phiếu nhập). Hủy phiếu: chỉ người có `account.manage` (ADMIN), bắt buộc lý do, sinh dòng sổ cái đối ứng, phiếu `VOIDED` không đảo ngược. Hủy phiếu thu khác là chi ra, áp `BR-CASH-01`. Thời điểm phiếu mặc định lúc tạo, lùi tối đa 30 ngày giờ Việt Nam, không tương lai (chủ dự án chốt 2026-10-28). STAFF được cấp `cashbook.write` lập phiếu, xem danh sách, không xem báo cáo, không thấy số dư, không hủy, không chuyển quỹ (chủ dự án chốt 2026-10-28, 2026-10-29). Quản lý danh mục thu chi (tạo, sửa, ngừng, kích hoạt lại): chỉ ADMIN hoặc MANAGER có `cashbook.write` (`can_manage_expense_categories`); STAFF được cấp chỉ xem danh mục và chọn khi lập phiếu (chủ dự án chốt 2026-10-29).

### 2.7. Đối soát ngân hàng (`BR-REC`)
> **Nguồn dữ liệu V1 là sao kê Excel/CSV do ADMIN nhập thủ công.** `[HOÃN]` chỉ phần cần API ngân hàng: webhook tự động (`BR-REC-07`) và đồng bộ số dư thật. Thuật toán khớp, kết quả và cách xử lý dưới đây áp dụng ngay cho dữ liệu nhập từ sao kê; khi có API chỉ thêm nguồn dữ liệu, không đổi quy tắc.

* **BR-REC-01 Nguồn dữ liệu.** V1: nhập sao kê Excel/CSV (và nhập tay một giao dịch lẻ), chuẩn hóa thành `BankTransaction`. `[HOÃN]` webhook của nhà cung cấp. Duy nhất theo (tài khoản, mã giao dịch nguồn) nên nhập lại hoặc nhập sao kê chồng lấn không tạo trùng; nếu sao kê không có mã thì sinh mã từ băm các trường của dòng (chi tiết ở M10). Nhập hai bước: xem trước rồi mới ghi; cả lần nhập ghi trong một giao dịch dữ liệu.
* **BR-REC-02 Thuật toán khớp (theo thứ tự).**
  1. Chỉ xét giao dịch **tiền vào** (`CREDIT`) của tài khoản ngân hàng thuộc cửa hàng.
  2. Tìm `transferCode` trong nội dung (không phân biệt hoa thường, bỏ khoảng trắng và dấu).
  3. Tìm khoản thanh toán (`Payment`) có mã đó. So sánh số tiền với số tiền cần thu của **khoản thanh toán đó** (không phải tổng hóa đơn, để chia thanh toán hoạt động đúng).
  4. Bằng nhau → `MATCHED`; khoản thanh toán `CONFIRMED`; hóa đơn hoàn tất nếu đủ 100%.
  5. Không có mã → gợi ý theo số tiền và thời gian cho người dùng chọn, **không tự khớp**.
* **BR-REC-03 Lệch tiền.**
  * Thiếu (`UNDERPAID`): khoản thanh toán vẫn chờ; thu ngân thu phần còn lại bằng cách khác hoặc ADMIN xử lý.
  * Thừa (`OVERPAID`): khoản thanh toán xác nhận đúng số cần thu; phần thừa chờ xử lý với các hướng: hoàn khách, ghi nhận thu khác, gán cho đơn khác.
  * Mọi xử lý thủ công là hành động có tên, có lý do, ghi nhật ký (chỉ ADMIN).
* **BR-REC-04 Tiền ra** (`DEBIT`): chỉ lưu để đối chiếu sổ quỹ, không tự khớp trong phiên bản này.
* **BR-REC-05 Bốn mốc thời gian.** (1) Thời gian giao dịch (ngân hàng ghi nhận); (2) Thời gian nhập dữ liệu (webhook về hoặc tải sao kê); (3) Thời gian đối soát (chạy khớp); (4) Thời gian xử lý sai lệch (người dùng can thiệp). Bốn mốc được lưu riêng. Ngày doanh thu tính thuế lấy theo **ngày bán** của hóa đơn (`BR-TAX-01`), không theo ngày giao dịch ngân hàng. `[XÁC MINH]`
* **BR-REC-06 Số dư sổ sách.** Số dư tài khoản (sổ sách) chỉ thay đổi bởi chứng từ trong hệ thống. Giao dịch ngân hàng chưa khớp không tự làm đổi số dư cho đến khi được xử lý thành chứng từ. Nhập sao kê **không** ghi đè số dư; số dư theo sao kê chỉ hiển thị để so sánh, sai lệch được sửa bằng điều chỉnh quỹ (`ADJUSTMENT`). `[HOÃN]` đồng bộ số dư tự động từ ngân hàng (cần API).
* **BR-REC-07 Bảo mật webhook** `[HOÃN]` (khi có API). Mỗi cửa hàng có khóa webhook riêng (nằm trong đường dẫn hoặc tiêu đề), xác thực bằng bí mật dùng chung, so sánh thời gian cố định, chống phát lại; cửa hàng xác định qua số tài khoản nhận. Không được có giá trị bí mật mặc định khi chạy thật. Route webhook cũ trong mã nguồn phải bị vô hiệu hóa khi triển khai (`BR-SEC-04`).
* **BR-REC-08 Dòng tiền thực nhận.** `Tiền thực nhận kỳ = Σ thanh toán đã xác nhận trong kỳ − Σ tiền hoàn trả đã chi trong kỳ − Σ phí thanh toán trong kỳ`. Hệ thống phân biệt rõ doanh thu bán hàng (từ hóa đơn) với dòng tiền thực nhận (từ thanh toán); chênh lệch giữa hai số là các khoản đang chờ.
* **BR-REC-09 Rà soát khoản xác nhận thủ công.** Khoản `CONFIRMED` bằng `MANUAL` mà sao kê nhập sau có giao dịch khớp (cùng `transferCode`) → kết quả `MANUAL_CONFIRMED`, **không** ghi thêm sổ cái (tiền đã vào sổ lúc xác nhận). Khoản `MANUAL` quá 48 giờ chưa có giao dịch khớp được liệt kê để ADMIN kiểm tra và đưa vào danh sách cần rà soát của dữ liệu thuế (`BR-TAX-04`).

### 2.8. Thuế & báo cáo (`BR-TAX`)
* **BR-TAX-01 Doanh thu tính thuế** = tổng thành tiền sau giảm của các dòng doanh thu (dòng thường và dòng con của combo) thuộc hóa đơn `COMPLETED` có thời điểm hoàn tất trong kỳ (giờ Việt Nam), **trừ** tiền hoàn trả phát sinh trong kỳ. **Không phụ thuộc** phương thức thanh toán hay trạng thái đối soát. `D11`
* **BR-TAX-02** Nhóm theo `TaxCategory` đã chụp snapshot ở dòng hóa đơn.
* **BR-TAX-03 Quy tắc là dữ liệu có phiên bản.** Thuế suất, ngưỡng, loại kỳ khai nằm trong **`TaxCategory` (có `effectiveFrom/To`) và cấu hình hệ thống (ngưỡng doanh thu, có ngày hiệu lực; không có bảng riêng, xem BR-TAX-08)**, căn cứ pháp lý, trạng thái đã xác minh; **không viết cứng trong mã**. Mỗi bản dữ liệu thuế lưu bản chụp quy tắc đã dùng để có thể tái hiện.
* **BR-TAX-04 Chất lượng dữ liệu.** Báo cáo thuế kèm danh sách "cần rà soát": giá trị chưa đối soát, lệch tiền, thanh toán xác nhận thủ công. Các khoản này **cảnh báo, không làm đổi doanh thu**.
* **BR-TAX-05 Chốt kỳ.** Bản dữ liệu thuế `DRAFT → FINALIZED` là bản chụp không sửa; chỉnh sau khi chốt tạo phiên bản mới, bản cũ `SUPERSEDED`. Tệp xuất từ bản nháp phải ghi "NHÁP".
* **BR-TAX-06 Làm tròn.** Tính thuế trên tổng của nhóm, làm tròn nửa lên về VNĐ.
* **BR-TAX-07 Hạn chế.** Chỉ ADMIN xem và xuất dữ liệu thuế.
* **BR-TAX-08 Ngưỡng doanh thu là cấu hình, không viết cứng trong logic.** Ngưỡng (ví dụ ngưỡng doanh thu chịu thuế theo năm) nằm trong cấu hình hệ thống, mỗi giá trị có ngày hiệu lực và căn cứ pháp lý; đổi hạn mức chỉ sửa cấu hình, không sửa logic tính thuế. Không có bảng cơ sở dữ liệu riêng cho ngưỡng. Giá trị chưa được kế toán xác nhận phải đánh dấu `[XÁC MINH]`.

### 2.9. Trợ lý AI (`BR-AI`)
* **BR-AI-01 Không suy đoán.** Mọi câu trả lời có số liệu phải đi qua **công cụ truy vấn có danh sách cho phép** (ví dụ: tổng quan ngày, doanh thu theo kỳ, thanh toán chưa khớp, hàng sắp hết, top sản phẩm, công nợ NCC). Không có dữ liệu thì trả lời đúng cụm "Không tìm thấy dữ liệu trong hệ thống".
* **BR-AI-02** Công cụ chỉ **đọc**, luôn bị giới hạn theo cửa hàng và theo quyền của người hỏi (ADMIN theo ma trận). AI không tạo, sửa, xóa dữ liệu.
* **BR-AI-03** Mọi lần gọi công cụ được ghi vào `OperationHistory` (tên công cụ, tham số, kết quả tóm tắt) để kiểm toán. Lịch sử chat giữ trên máy khách; chưa lưu hội thoại phía máy chủ `[HOÃN]`.
* **BR-AI-04 Dữ liệu cá nhân.** Khi gửi ngữ cảnh cho mô hình ngoài (OpenAI/Anthropic/Gemini...), chỉ gửi **dữ liệu thống kê tổng hợp** (tên sản phẩm, số lượng, doanh số). **Tuyệt đối không gửi thông tin định danh cá nhân**: họ tên, số điện thoại, địa chỉ, số tài khoản ngân hàng của khách hàng hay nhân viên. Việc ẩn danh thực hiện ở máy chủ trước khi gọi mô hình.
* **BR-AI-05** Hạn mức số lượt hỏi theo gói (`UsageCounter`).

### 2.10. Gói dịch vụ (`BR-SUB`)
* **BR-SUB-01** Mỗi cửa hàng luôn có đúng một thuê bao hiện hành. Cửa hàng mới vào `TRIAL` (số ngày `[NHÁP]` 14) với đầy đủ tính năng.
* **BR-SUB-02 Trạng thái:** `TRIAL → ACTIVE` (đã thanh toán) hoặc `TRIAL → EXPIRED`; `ACTIVE → GRACE` (quá hạn) `→ EXPIRED`; `EXPIRED → ACTIVE` khi thanh toán; `CANCELLED` = không gia hạn, dùng đến hết kỳ đã trả.
* **BR-SUB-03 Chế độ chỉ đọc khi `EXPIRED`.** Được xem, tra cứu (ví dụ tra cứu bảo hành, vẫn trả `200`), xuất sổ sách và tệp thuế của dữ liệu đã có; **không tạo chứng từ mới**. Dữ liệu không bị xóa. `[XÁC MINH]` thời hạn lưu trữ bắt buộc.
* **BR-SUB-04 Quyền sử dụng.** Máy chủ kiểm tra tính năng và hạn mức (số nhân viên, lượt AI) mỗi request. Vì ứng dụng chỉ dùng khi có mạng nên không cần bản `entitlement` cache có hạn dùng.
* **BR-SUB-05 Hạ gói.** Không xóa dữ liệu. Vượt hạn mức (ví dụ số nhân viên) thì chặn tạo mới; cách xử lý người dùng vượt hạn mức `[CẦN DUYỆT]`.
* **BR-SUB-06 Kênh thu.** Xem 1.4. Mọi giao dịch thu phí sinh `SubscriptionEvent` để truy vết.

### 2.11. Bảo mật & nhật ký (`BR-SEC`)
* **BR-SEC-01** Mọi API (trừ đăng ký, đăng nhập, webhook có xác thực riêng, kiểm tra sức khỏe) yêu cầu token hợp lệ. `storeId` **chỉ lấy từ token**, không bao giờ từ nội dung gửi lên.
* **BR-SEC-02** Mọi truy vấn dữ liệu nghiệp vụ phải lọc theo `storeId`; truy cập chéo cửa hàng trả về `404`, không phải `403`.
* **BR-SEC-03** Mật khẩu băm bcrypt hoặc argon2; chính sách tối thiểu 8 ký tự gồm chữ hoa, chữ thường, chữ số; khóa tạm sau nhiều lần sai; giới hạn tần suất đăng nhập.
* **BR-SEC-04** Không dùng bí mật mặc định ngoài môi trường phát triển; ứng dụng không khởi động ở môi trường thật nếu thiếu bí mật.
* **BR-SEC-05 Nhật ký thao tác** (`OperationHistory`, chỉ ghi thêm, không sửa xóa) bắt buộc cho: đăng nhập thất bại nhiều lần, tạo/khóa/đổi quyền người dùng, sửa giá sản phẩm, sửa giá khi bán, giảm giá thủ công, hủy hóa đơn chờ, đổi trả, điều chỉnh quỹ, lập phiếu thu chi, tạo/sửa/ngừng danh mục thu chi, hủy phiếu thu chi (chủ dự án chốt 2026-10-28), duyệt kiểm kê, xác nhận thanh toán thủ công, xử lý sai lệch đối soát, chốt kỳ thuế, đổi gói dịch vụ.
* **BR-SEC-07 Khóa ứng dụng cục bộ.** Ứng dụng chạy nền quá 5 phút thì yêu cầu vân tay/sinh trắc học hoặc mã PIN 4 số để mở lại (BiometricPrompt). PIN chỉ lưu cục bộ trên máy, không gửi lên máy chủ và không thay cho đăng nhập.
* **BR-SEC-06** Mọi API tạo chứng từ liên quan tiền chống tạo trùng bằng `uuid` chứng từ do máy khách sinh (mục 4.7).

---

## 3. VAI TRÒ, QUYỀN HẠN & GÓI DỊCH VỤ

### 3.1. Mô hình quyền
Quyền = **vai trò** (ADMIN, MANAGER, STAFF) **cộng** các **cờ quyền chi tiết** gắn từng người dùng. Vai trò quy định bộ cờ mặc định; ADMIN có thể cấp thêm hoặc thu hồi một số cờ cho từng người ("ủy quyền"). Máy chủ kiểm tra cờ, không kiểm tra tên vai trò rải rác. Quyền xem số dư theo hàm `can_view_balances` (có `account.manage`, hoặc MANAGER có `cashbook.write`); đây là chỗ duy nhất kiểm tên vai trò. Quyền quản lý danh mục thu chi theo hàm `can_manage_expense_categories` (ADMIN, hoặc MANAGER có `cashbook.write`); `/auth/me` trả cả hai cờ (chủ dự án chốt 2026-10-29).

| Cờ quyền | ADMIN | MANAGER | STAFF | Ghi chú |
|---|:---:|:---:|:---:|---|
| `sale.create` | ✅ | ✅ | ✅ | Bán hàng POS |
| `price.override` | ✅ | ✅ | ❌ | Sửa giá khi bán |
| `discount.manual` | ✅ | ✅ | ❌ | Giảm giá thủ công |
| `payment.confirm_manual` | ✅ | ✅ | ❌ | Xác nhận chuyển khoản thủ công |
| `return.create` | ✅ | ✅ | ✅ | Tiếp nhận đổi trả |
| `return.approve` | ✅ | ✅ | ❌ | Chỉ khi bật ngưỡng duyệt |
| `product.write` | ✅ | ✅ | ❌ | Tạo, sửa sản phẩm, combo, lô; **xem giá nhập, giá vốn, lô, sổ kho** (STAFF khi được ủy quyền cờ này thì thấy các mục đó) |
| `customer.manage` | ✅ | ✅ | ❌ | Xóa (mềm) khách hàng; STAFF vẫn tạo, sửa khách qua `sale.create` |
| `import.create` | ✅ | ✅ | ❌ | **STAFF chỉ khi được ủy quyền** |
| `debt.pay` | ✅ | ✅ | ❌ | Trả nợ nhà cung cấp |
| `stock.count` | ✅ | ✅ | ✅ | Đếm kiểm kê (STAFF chỉ nhập số đếm) |
| `stock.adjust.approve` | ✅ | ✅ | ❌ | Duyệt kiểm kê |
| `cashbook.write` | ✅ | ✅ | ❌ | Thu chi (xem danh mục, lập phiếu, xem phiếu). **Chuyển quỹ, xem báo cáo sổ quỹ và quản lý danh mục thu chi chỉ ADMIN, MANAGER** (`can_view_balances`, `can_manage_expense_categories`): STAFF được ADMIN cấp `cashbook.write` chỉ lập phiếu, xem phiếu, xem và chọn danh mục (chủ dự án chốt 2026-10-29) |
| `account.manage` | ✅ | ❌ | ❌ | Tạo, sửa, đóng, điều chỉnh tài khoản, hủy phiếu thu chi |
| `reconciliation.manage` | ✅ | ❌ | ❌ | Nhập sao kê, xử lý sai lệch |
| `report.view` | ✅ | ❌ | ❌ | Báo cáo doanh thu, dòng tiền |
| `tax.manage` | ✅ | ❌ | ❌ | Dữ liệu thuế, xuất tệp |
| `ai.use` | ✅ | ❌ | ❌ | Trợ lý AI |
| `user.manage` | ✅ | ❌ | ❌ | Nhân viên và phân quyền |

### 3.2. Ma trận theo tính năng (cho người đọc)
| Tính năng | ADMIN | MANAGER | STAFF |
|---|:---:|:---:|:---:|
| Đăng nhập, đổi mật khẩu | ✅ | ✅ | ✅ |
| Quản lý nhân viên, phân quyền | ✅ | ❌ | ❌ |
| Tạo, sửa, đóng, điều chỉnh tài khoản sổ quỹ và ngân hàng | ✅ | ❌ | ❌ |
| **Xem** danh sách tài khoản và số dư | ✅ | ✅ *(chỉ xem)* | ❌ *(kể cả STAFF được cấp `cashbook.write`)* |
| Chọn tài khoản nhận tiền khi bán (chỉ tên và loại, không số dư) | ✅ | ✅ | ✅ |
| Xem danh mục và giá bán | ✅ | ✅ | ✅ |
| Tạo, sửa sản phẩm, combo | ✅ | ✅ | ❌ |
| Bán hàng, lập và chia sẻ biên lai | ✅ | ✅ | ✅ |
| Tra cứu bảo hành (toàn bộ máy đã bán của cửa hàng, kể cả STAFF; chủ dự án chốt 2026-10-30) | ✅ | ✅ | ✅ *(toàn cửa hàng)* |
| Tiếp nhận đổi trả | ✅ | ✅ | ✅ |
| Lập phiếu nhập kho, nhà cung cấp | ✅ | ✅ | ❌ *(ủy quyền được)* |
| Nợ nhà cung cấp, trả nợ | ✅ | ✅ | ❌ |
| Kiểm kê: đếm | ✅ | ✅ | ✅ |
| Kiểm kê: duyệt | ✅ | ✅ | ❌ |
| Lập, xem phiếu thu chi | ✅ | ✅ | ❌ *(ủy quyền được qua `cashbook.write`; không thấy số dư)* |
| Chuyển quỹ | ✅ | ✅ | ❌ *(không ủy quyền được cho STAFF)* |
| Quản lý danh mục thu chi | ✅ | ✅ | ❌ *(không ủy quyền được cho STAFF; STAFF được cấp vẫn xem, chọn danh mục)* |
| Xem báo cáo sổ quỹ | ✅ | ✅ | ❌ |
| Hủy phiếu thu chi | ✅ | ❌ | ❌ |
| Nhập sao kê, đối soát, xử lý sai lệch | ✅ | ❌ | ❌ |
| Báo cáo doanh thu, tiền thực nhận | ✅ | ❌ | ❌ |
| Dữ liệu thuế, xuất tệp | ✅ | ❌ | ❌ |
| Trợ lý AI | ✅ | ❌ | ❌ |
| Quản lý gói dịch vụ | ✅ | ❌ | ❌ |

### 3.3. Trạng thái người dùng
`ACTIVE` ↔ `LOCKED`; có xóa mềm. Chỉ `ACTIVE` đăng nhập được. ADMIN tạo thẳng tài khoản nhân viên với email và mật khẩu ban đầu; cờ `mustChangePassword` buộc nhân viên đổi mật khẩu ở lần đăng nhập đầu. Không có bước mời – kích hoạt.

### 3.4. Gói dịch vụ `[NHÁP — toàn bộ con số và phân chia chỉ để minh họa]`
| Tính năng | TRIAL | BASIC | STANDARD | PRO |
|---|:---:|:---:|:---:|:---:|
| POS, sản phẩm, combo, HSD, bảo hành, khách hàng, voucher, nhập kho, nợ NCC, đổi trả, kiểm kê, thu chi, sổ quỹ | ✅ | ✅ | ✅ | ✅ |
| Số nhân viên tối đa | 10 | 3 | 10 | 30 |
| Đối soát ngân hàng bằng nhập sao kê Excel/CSV | ✅ | ❌ | ✅ | ✅ |
| Nhận giao dịch tự động, đồng bộ số dư qua API ngân hàng `[HOÃN]` | — | — | — | — |
| Báo cáo doanh thu, dòng tiền | ✅ | ❌ | ✅ | ✅ |
| Dữ liệu thuế, xuất tờ khai, sổ sách | ✅ | ❌ | ✅ | ✅ |
| Trợ lý AI | ✅ (hạn mức nhỏ) | ❌ | ❌ | ✅ |

Quy tắc: không khóa dữ liệu kế toán ở bất kỳ gói nào (`BR-SUB-03`). Gói và giá do bảng cấu hình quyết định, không viết cứng trong mã.

---

## 4. QUY ƯỚC KỸ THUẬT CHUNG

### 4.1. Kiểu dữ liệu (`D1`, `D2`, `D3`)
* **Khóa chính:** UUID, cho phép máy khách tự sinh cho các chứng từ phát sinh ở quầy (hóa đơn, thanh toán, dòng hóa đơn).
* **Tiền:** số nguyên VNĐ (`bigint`), không dùng số thực.
* **Số lượng:** `numeric(18,3)`. **Thuế suất:** `numeric(6,4)` dạng thập phân.
* **Thời gian:** lưu UTC (`timestamptz`), truyền ISO-8601 có múi giờ. Ngày nghiệp vụ (ngày, tháng, quý, năm, kỳ thuế, hạn bảo hành) tính theo `Asia/Ho_Chi_Minh`.
* **Tên:** JSON (thân và tham số truy vấn) dùng `snake_case`, trùng tên cột cơ sở dữ liệu (`D18`); tài liệu mô tả dùng `camelCase` logic, đổi sang `snake_case` khi cài đặt (quy tắc ở PROJECT_MODULES_ROADMAP mục 4.7). Tên khung phản hồi `success`, `data`, `message`, `error`, `request_id`.

### 4.2. Đa cửa hàng (multi-tenancy)
Mọi bảng nghiệp vụ có `storeId`; cách ly dữ liệu bắt buộc ở tầng truy vấn (`BR-SEC-02`). Một người dùng thuộc đúng một cửa hàng.

### 4.3. Định dạng phản hồi thống nhất
```json
{
  "success": true,
  "data": { },
  "message": "Thông báo cho người dùng",
  "error": null,
  "request_id": "…"
}
```
Lỗi:
```json
{
  "success": false,
  "data": null,
  "message": "Không đủ tồn kho cho sản phẩm Chuột Logitech G102",
  "error": { "code": "STOCK_INSUFFICIENT", "details": { "productId": "…", "available": "2.000" } },
  "request_id": "…"
}
```
* `error.code` là chuỗi cố định cho máy đọc (ví dụ `AUTH_INVALID_CREDENTIALS`, `AUTH_TOKEN_EXPIRED`, `PERMISSION_DENIED`, `ENTITLEMENT_REQUIRED`, `SUBSCRIPTION_READ_ONLY`, `VALIDATION_FAILED`, `STOCK_INSUFFICIENT`, `PAYMENT_NOT_FULL`, `INVOICE_NOT_PENDING`, `ACCOUNT_BALANCE_INSUFFICIENT`, `DUPLICATE_REQUEST`, `NOT_FOUND`). `message` bằng tiếng Việt cho người dùng.
* Trạng thái HTTP: `400` dữ liệu sai, `401` chưa xác thực, `403` thiếu quyền hoặc gói, `404` không thấy hoặc không thuộc cửa hàng, `409` xung đột trạng thái, `422` quy tắc nghiệp vụ không thỏa, `429` giới hạn tần suất.
* Danh mục mã lỗi đầy đủ được duy trì trong PROJECT_MODULES_ROADMAP, mỗi module bổ sung mã của mình.

### 4.4. Phân trang, lọc, sắp xếp
Danh sách lớn dùng `limit` (tối đa 200) và `cursor`; danh sách nhỏ có thể dùng `page`, `size`. Phản hồi gồm `items`, `nextCursor`, `total` (khi rẻ để tính). Bộ lọc dùng tên tham số `snake_case`.

### 4.5. Phiên bản API
Tiền tố `/api/v1`. Thay đổi phá vỡ tương thích phải tăng phiên bản chính.

### 4.6. Kết nối và bộ nhớ đệm
* Ứng dụng chỉ dùng khi online; không có bán offline.
* Danh mục sản phẩm tải theo bản thay đổi (`updatedSince`) và lưu đệm cục bộ chỉ để mở nhanh; mọi thao tác ghi đều đi qua máy chủ.
* Mỗi máy tự sinh một mã máy (chuỗi) và gửi qua tiêu đề `X-Device-Id` để đánh dấu nguồn hóa đơn và nhật ký; không có bảng thiết bị.

### 4.7. Chống lặp (idempotency)
* Hóa đơn: idempotent theo `invoiceId` do máy khách sinh (gửi lại khi mạng di động chập chờn không tạo hóa đơn thứ hai).
* Các chứng từ tiền khác (nhập kho, trả nợ, đổi trả, thu chi, chuyển quỹ, điều chỉnh quỹ, duyệt kiểm kê) cũng mang `uuid` do máy khách sinh làm khóa chính. Gửi lại cùng `uuid` và cùng nội dung trả lại kết quả cũ; cùng `uuid` khác nội dung trả `409`. Không cần bảng hay tiêu đề chống lặp riêng.
* Webhook: idempotent theo (tài khoản, mã giao dịch nguồn).

### 4.8. Giao dịch cơ sở dữ liệu
Mỗi chứng từ (bán, nhập, trả, trả nợ, chuyển quỹ, duyệt kiểm kê) ghi tất cả bảng liên quan **trong một giao dịch nguyên tử** (xem ma trận ghi bảng trong DATABASE_SPECIFICATION). Cập nhật tồn kho và số dư dùng khóa dòng hoặc cập nhật có điều kiện để chống đua.

### 4.9. Lưu trữ & xóa
Dữ liệu kế toán không xóa vật lý. Người dùng, sản phẩm, nhà cung cấp, khách hàng xóa mềm. Nhật ký thao tác chỉ ghi thêm.

---

## 5. XÁC THỰC & PHIÊN LÀM VIỆC

* **Định danh đăng nhập (`D7`):** email + mật khẩu. Đăng ký cửa hàng công khai (V1 **không xác minh OTP email**, chỉ kiểm tra định dạng và chưa tồn tại) sinh cửa hàng mới, tài khoản ADMIN, tài khoản tiền mặt mặc định, thuê bao `TRIAL`.
* **Token (`D8`):** access token (JWT, 24 giờ) chứa `sub` (userId), `storeId`, `role`, `deviceId`. Không có refresh token. Máy chủ kiểm tra trạng thái và `deletedAt` của người dùng trong cơ sở dữ liệu ở mỗi request nên khóa tài khoản có hiệu lực ngay. `tokenVersion` tăng khi khóa, xóa, đổi mật khẩu, đổi vai trò/quyền nên token cũ mất hiệu lực ngay (`D8`).
* **Tạo nhân viên:** ADMIN nhập họ tên, email, `username` (duy nhất trong cửa hàng), vai trò, mật khẩu ban đầu; hệ thống đặt `mustChangePassword = true`. Một email chỉ thuộc một người dùng trong toàn hệ thống.
* **Quyền và gói:** sau xác thực, kiểm tra cờ quyền (mục 3.1) rồi quyền sử dụng theo gói (mục 3.4).
* **Điện thoại cá nhân:** mỗi người đăng nhập trên điện thoại của mình, một người có thể dùng nhiều máy. Mất máy hoặc nhân viên nghỉ việc: ADMIN khóa tài khoản, có hiệu lực ngay (`D8`). Ứng dụng chỉ lưu cục bộ phần dữ liệu cần cho vai trò của người đó (đã lọc theo quyền) và khóa cục bộ theo `BR-SEC-07`.
* **Khóa tài khoản:** sau số lần sai quy định, khóa tạm; ADMIN mở khóa.
* **Mật khẩu quên:** `[CẦN DUYỆT]` (ADMIN đặt lại cho nhân viên; quy trình khôi phục cho chính ADMIN qua email/số điện thoại).

---

## 6. CHỈ MỤC API THEO MODULE

> **Đây là chỉ mục dự thảo để thống nhất tên, không phải hợp đồng cuối.** Hợp đồng đầy đủ (request, response, mã lỗi, quyền) nằm ở đặc tả từng module trong PROJECT_MODULES_ROADMAP và chỉ được xem là chính thức khi module đó được duyệt. Tất cả bắt đầu bằng `/api/v1`.

| Module | Nhóm đường dẫn dự thảo |
|---|---|
| M1 Xác thực, nhân sự, sổ quỹ | `/auth/register-store`, `/auth/login`, `/auth/me`, `/auth/change-password` · `/users` (danh sách, tạo, sửa, khóa, mở khóa, đặt lại mật khẩu, cấp quyền) · `/accounts` (danh sách, chi tiết, tạo, sửa, đóng, điều chỉnh, `summary`, `{id}/transactions`) · `/accounts/transfer` (chuyển quỹ) · `/store`, `/store/settings` |
| M2 Sản phẩm | `/categories` · `/products` (lọc, tìm theo barcode), `/products/{id}/combo`, `/products/{id}/batches`, `/products/{id}/stock-movements`, `/products/{id}/images` · `/sync/catalog` |
| M3 Nhập kho | `/suppliers` · `/import-receipts`, `/import-receipts/{id}/cancel` |
| M4 Khách hàng, voucher | `/customers` · `/vouchers`, `/vouchers/validate` |
| M5 POS | `/pos/checkout` · `/pos/invoices`, `/pos/invoices/{id}`, `/pos/invoices/{id}/payments`, `/pos/invoices/{id}/cancel-pending` · `/pos/payment-options` · `/pos/invoices/{id}/receipt` |
| M6 Bảo hành | `/warranty/search`, `/warranty`, `/warranty/{invoice_detail_id}` |
| M7 Nợ NCC | `/supplier-debts`, `/supplier-debts/{id}/payments` |
| M8 Đổi trả, kiểm kê | `/returns`, `/returns/{id}/approve` · `/stock-adjustments`, `/stock-adjustments/{id}/approve` |
| M9 Thu chi, sổ quỹ | `/expense-categories` · `/expenses` · `/cashbook/report` · `/cashbook/account-options` |
| M10 Đối soát (nhập sao kê) | `/reconciliation/imports` · `/reconciliation/import-mapping` · `/bank-transactions` · `/reconciliation`, `/reconciliation/{id}/resolve`, `/reconciliation/rematch`, `/reconciliation/unverified-payments`, `/reconciliation/dashboard` · `[HOÃN]` `/webhooks/bank/{provider}/{storeKey}` |
| M11 Báo cáo, thuế | `/reports/*` · `/tax/rules`, `/tax/periods/{period}/preview`, `/tax/data`, `/tax/data/{id}/finalize`, `/tax/data/{id}/export` |
| M12 Thuê bao | `/subscription`, `/subscription/plans`, `/subscription/events` · cổng nhận kết quả thu phí từ kênh thanh toán (nội bộ) |
| M13 AI | `/ai/conversations`, `/ai/chat` |
| Hệ thống | `/health` |

---

## 7. QUY TRÌNH NGHIỆP VỤ & SƠ ĐỒ

### 7.1. Bán hàng, chia thanh toán tiền mặt + VietQR, bảo hành theo serial
```mermaid
sequenceDiagram
    autonumber
    actor Cashier as Thu ngân (STAFF)
    participant POS as Ứng dụng trên điện thoại
    participant API as FastAPI Backend
    participant DB as PostgreSQL
    participant Bank as Ngân hàng / Cổng webhook

    Cashier->>POS: Quét barcode sản phẩm có bảo hành
    POS-->>Cashier: Yêu cầu nhập Serial / IMEI
    Cashier->>POS: Nhập "SN-889922", chọn: 100k tiền mặt + 279k VietQR
    POS->>API: POST /pos/checkout (invoiceId do máy sinh, productId, qty, serial, payments)
    API->>DB: [1 giao dịch] Kiểm tồn và trừ tồn (StockMovement SALE_OUT)
    API->>DB: Tạo Invoice (PENDING_PAYMENT), InvoiceDetail (giá do máy chủ tính, thuế snapshot, hạn bảo hành)
    API->>DB: Tạo Payment tiền mặt (CONFIRMED) + Payment VIETQR (PENDING, transferCode)
    API-->>POS: Hóa đơn chờ thanh toán + mã QR (số tiền 279k, nội dung = transferCode)
    POS-->>Cashier: Hiển thị QR cho khách
    Bank->>API: Webhook tiền vào 279.000đ, nội dung có transferCode
    API->>DB: Lưu BankTransaction, khớp Payment theo transferCode, số tiền bằng nhau → MATCHED
    API->>DB: Payment CONFIRMED, AccountTransaction (+) tài khoản ngân hàng và két tiền mặt
    API->>DB: Đủ 100% → Invoice COMPLETED
    API-->>POS: Thông báo hoàn tất (đẩy hoặc hỏi lại định kỳ)
    POS-->>Cashier: Chia sẻ biên lai (ảnh/PDF) kèm mốc bảo hành cho khách
```

### 7.2. Vòng đời hóa đơn
```mermaid
stateDiagram-v2
    [*] --> PENDING_PAYMENT: chốt đơn có khoản chuyển khoản
    [*] --> COMPLETED: chốt đơn chỉ tiền mặt/thẻ/ví
    PENDING_PAYMENT --> COMPLETED: các khoản chuyển khoản được xác nhận (đối soát hoặc thủ công)
    PENDING_PAYMENT --> CANCELLED: hết hạn chờ hoặc thu ngân hủy (hoàn tồn)
    COMPLETED --> COMPLETED: có phiếu đổi trả (returnStatus: NONE → PARTIAL → FULL)
```

### 7.3. Nhập hàng gối đầu & nợ nhà cung cấp
```mermaid
sequenceDiagram
    autonumber
    actor Manager as Quản lý (MANAGER)
    participant App as Android Client
    participant API as FastAPI Backend
    participant DB as PostgreSQL

    Manager->>App: Lập phiếu nhập 10tr, trả ngay 4tr từ két tiền mặt
    App->>API: POST /import-receipts (uuid do máy khách sinh)
    API->>DB: [1 giao dịch] ImportReceipt (total=10tr, paid=4tr, debt=6tr)
    API->>DB: ImportReceiptDetail, InventoryBatch (nếu có hạn dùng)
    API->>DB: StockMovement IMPORT_IN, cập nhật stockQuantity và giá vốn bình quân
    API->>DB: AccountTransaction (-4tr) két tiền mặt
    API->>DB: SupplierDebt (remain=6tr, UNPAID), Supplier.currentDebt += 6tr
    API-->>App: Thành công
    Note over Manager,DB: 15 ngày sau, trả nợ 6tr từ ngân hàng
    Manager->>App: Lập phiếu trả nợ
    App->>API: POST /supplier-debts/{id}/payments
    API->>DB: SupplierDebtPayment, SupplierDebt PAID, currentDebt -= 6tr, AccountTransaction (-6tr)
```

### 7.4. Đối soát khi có lệch tiền
```mermaid
flowchart TD
    A[Giao dịch tiền vào\nsao kê Excel/CSV, sau này webhook]
    B -- Không --> U[UNMATCHED\ngợi ý theo số tiền, thời gian\nADMIN chọn khớp tay]
    B -- Có --> C{Payment còn chờ?}
    C -- Đã hết hạn --> U2[UNMATCHED\nlý do EXPIRED_PAYMENT]
    C -- Còn chờ hoặc đã xác nhận thủ công --> D{So số tiền\ncủa Payment đó}
    D -- Bằng --> M[MATCHED\nPayment CONFIRMED\nđủ 100% thì Invoice COMPLETED]
    D -- Thiếu --> UP[UNDERPAID\nPayment vẫn chờ\nthu bổ sung hoặc xử lý]
    D -- Thừa --> OP[OVERPAID\nPayment xác nhận đúng số cần thu\nphần thừa chờ xử lý]
```

### 7.5. Đổi trả hàng
1. Tìm hóa đơn `COMPLETED` (mã, số điện thoại, serial); chọn dòng và số lượng trả.
2. Máy chủ tính tiền hoàn theo thành tiền sau giảm (BR-RET-02), kiểm số dư tài khoản chi.
3. Mỗi dòng chọn `restock`: có → `RETURN_IN`; không → `WRITE_OFF`.
4. Ghi `ReturnOrder`, `ReturnOrderDetail`, `StockMovement`, `AccountTransaction` (chi), cập nhật `Invoice.returnStatus` và `InvoiceDetail.returnedQuantity`, hoàn điểm tích lũy/voucher tỷ lệ — trong một giao dịch.

### 7.6. Kiểm kê
1. Người đếm tạo phiếu `DRAFT`, nhập số đếm từng sản phẩm (ghi `countedAt` và tồn hệ thống tại thời điểm đó).
2. MANAGER/ADMIN duyệt → ghi bút toán chênh lệch vào sổ kho (`ADJUST_IN`/`ADJUST_OUT`), phiếu `APPROVED`.
3. Loại `OPENING_BALANCE` dùng cùng luồng để nhập tồn đầu kỳ.

### 7.7. Vòng đời thuê bao
```mermaid
stateDiagram-v2
    [*] --> TRIAL: đăng ký cửa hàng
    TRIAL --> ACTIVE: thanh toán
    TRIAL --> EXPIRED: hết dùng thử
    ACTIVE --> GRACE: quá hạn gia hạn
    GRACE --> ACTIVE: thanh toán
    GRACE --> EXPIRED: hết ân hạn
    EXPIRED --> ACTIVE: thanh toán
    ACTIVE --> CANCELLED: không gia hạn
    CANCELLED --> EXPIRED: hết kỳ đã trả
    CANCELLED --> ACTIVE: đăng ký lại
```
`EXPIRED` = chỉ đọc + xuất sổ sách (`BR-SUB-03`).

---

## 8. CĂN CỨ PHÁP LÝ & QUY TẮC THUẾ

> **Phần này chưa được kiểm chứng với văn bản chính thức** (việc tra cứu trực tuyến không thực hiện được khi soạn). Mọi dòng dưới đây là `[XÁC MINH]` cho đến khi kế toán xác nhận. Các số liệu này **không viết cứng trong mã** mà nằm trong `TaxCategory` và cấu hình hệ thống có ngày hiệu lực (`BR-TAX-03`, `BR-TAX-08`).

| Nội dung đang được dẫn chiếu trong tài liệu và mã cũ | Dùng để | Trạng thái |
|---|---|---|
| Thông tư 40/2021/TT-BTC | Nhóm ngành và tỷ lệ GTGT, TNCN | `[XÁC MINH]` còn hiệu lực/được thay thế? |
| Thông tư 88/2021/TT-BTC | Chế độ kế toán, mẫu sổ hộ kinh doanh | `[XÁC MINH]` có thể đã bị thay thế |
| Nghị định 141/2026/NĐ-CP, Thông tư 50/2026/TT-BTC | Ngưỡng doanh thu 1 tỷ đồng/năm | `[XÁC MINH]` số hiệu và nội dung |
| Tỷ lệ theo nhóm ngành đang dùng thử (phân phối hàng hóa 1% GTGT / 0,5% TNCN; dịch vụ, xây dựng 5% / 2%; sản xuất, vận tải 3% / 1,5%; khác 2% / 1%) | Dữ liệu `TaxCategory` mẫu | `[XÁC MINH]` |
| Mẫu tờ khai 01/CNKD, định dạng XML | Xuất tệp | `[XÁC MINH]` mã chỉ tiêu và định dạng hiện hành |
| Mẫu sổ: sổ quỹ tiền mặt, sổ doanh thu bán hàng, sổ chi phí | Xuất sổ | `[XÁC MINH]` tên và mã mẫu hiện hành (bản cũ ghi S1/S2/S3-HKD) |

Việc chưa xác minh **không chặn** thiết kế nghiệp vụ và dữ liệu; chỉ chặn việc chốt số liệu mẫu và xuất tệp chính thức ở module thuế.

---


### 8.1. Ghi nhận do chủ dự án cung cấp (2026-10-02) — **chưa đối chiếu văn bản gốc**
Các điểm dưới đây được ghi nhận từ chủ dự án làm hướng thiết kế; người soạn **chưa tra cứu được văn bản chính thức**, nên tất cả vẫn là `[XÁC MINH]` với kế toán.

| Nội dung | Ghi nhận | Ảnh hưởng thiết kế |
|---|---|---|
| Chế độ kế toán, sổ hộ kinh doanh | TT 88/2021/TT-BTC; bộ sổ ghi nhận gồm S1-HKD (doanh thu), S2-HKD (chi phí), S3-HKD (quỹ tiền mặt), S4-HKD (tiền gửi ngân hàng), S5-HKD (hàng hóa), S6-HKD (thuế), S7-HKD (lương). **Lưu ý:** danh sách này khác ghi chú trong tài liệu cũ; cần đối chiếu danh mục và tên mẫu trước khi làm module xuất sổ | Tên, mã mẫu là dữ liệu cấu hình xuất, không viết cứng |
| Ngưỡng doanh thu | 1 tỷ đồng/năm theo NĐ 68/2026/NĐ-CP và NĐ 141/2026/NĐ-CP; dưới ngưỡng không nộp GTGT/TNCN nhưng vẫn kê khai doanh thu | Ngưỡng nằm trong cấu hình hệ thống có ngày hiệu lực (`BR-TAX-08`), không có bảng riêng |
| Ngày ghi nhận doanh thu | Ngày giao hàng/hoàn tất dịch vụ (hóa đơn `COMPLETED`), không phụ thuộc tiền về | Khớp `D11` |
| Đổi trả khác kỳ | Giảm trừ vào kỳ phát sinh đổi trả, không điều chỉnh hồi tố kỳ bán gốc | Khớp `BR-RET-06` |
| Thu khác (thanh lý, thưởng, bồi thường) | Là thu nhập khác, vẫn chịu thuế theo biểu riêng | `OTHER_INCOME` tách khỏi doanh thu bán hàng trong báo cáo thuế; cách tính thuế riêng `[XÁC MINH]` |
| Lưu trữ | Tối thiểu 5 năm cho chứng từ phục vụ quản lý và nghĩa vụ thuế | Không xóa vật lý dữ liệu kế toán (mục 4.9) |

## 9. THUẬT NGỮ
| Thuật ngữ | Nghĩa |
|---|---|
| Entitlement | Quyền sử dụng của cửa hàng theo gói: tính năng được bật, hạn mức, hạn dùng |
| Transfer code | Mã chuyển khoản riêng cho mỗi khoản thanh toán chuyển khoản, đi vào nội dung QR |
| StockMovement | Dòng sổ kho; nguồn gốc của số tồn |
| AccountTransaction | Dòng sổ cái tiền; nguồn gốc của số dư tài khoản |
| FEFO | Hết hạn trước, xuất trước |
| Chụp snapshot | Sao chép giá trị (thuế suất, giá vốn, ngày bảo hành) vào dòng chứng từ để không đổi khi dữ liệu gốc đổi sau này |
| Idempotent | Gửi lặp cùng yêu cầu không tạo thêm kết quả |

---

## 10. NHẬT KÝ THAY ĐỔI
| Phiên bản | Ngày | Thay đổi |
|---|---|---|
| 2.0 (nháp) | 2026-10-02 | Viết lại: thêm mô hình kinh doanh và gói dịch vụ; quy tắc đánh mã; mô hình quyền theo cờ; định nghĩa lại đối soát theo khoản thanh toán; hóa đơn chờ thanh toán; sổ kho và sổ cái tiền; doanh thu thuế từ hóa đơn; quy ước kỹ thuật chung (múi giờ, phản hồi, idempotency, offline); bỏ khối DBML (chuyển về DATABASE_SPECIFICATION); bỏ danh sách endpoint chi tiết cũ (chuyển về đặc tả module); tách rõ phần pháp lý chưa xác minh |
| 2.1 (nháp) | 2026-10-02 | Thu gọn theo góp ý: đăng nhập bằng email + mật khẩu (D7), `username` duy nhất theo cửa hàng; ADMIN tạo thẳng nhân viên, bỏ mời – kích hoạt; token 24 giờ, không refresh (D8, khớp mã nguồn); bỏ bảng thiết bị, chống lặp bằng `uuid` máy khách thay `Idempotency-Key`; chuyển quỹ ghi bằng hai dòng sổ cái; hoãn lưu hội thoại AI |
| 2.2 (nháp) | 2026-10-02 | Chỉ dùng điện thoại, không máy POS: thêm mục 1.5 (vận hành theo vai trò trên điện thoại); biên lai chia sẻ ảnh/PDF thay in K80; điện thoại cá nhân thay thiết bị dùng chung; Google Play trở thành kênh phân phối chính (câu hỏi D15 quan trọng hơn); thêm câu hỏi về thông báo đẩy và khóa ứng dụng |
| 2.3 (nháp) | 2026-10-02 | Chủ dự án chốt D1–D16 và 10 câu hỏi sản phẩm: UUIDv7; `tokenVersion` (D8); V1 thu phí ngoài (D15); V1 chỉ online, hoãn bán offline; bỏ OTP email; nhân viên bắt buộc email; hoàn tiền theo ngưỡng; AI chỉ nhận dữ liệu tổng hợp; khóa ứng dụng cục bộ; chưa làm thông báo đẩy; thêm `BR-TAX-08`, mục 8.1 |
| 2.4 (nháp) | 2026-10-02 | Chốt chỉ bán khi online (bỏ mã hóa đơn offline); bỏ bảng ngưỡng thuế, ngưỡng nằm trong cấu hình; hoãn kết nối API ngân hàng và đối soát tự động, V1 xác nhận chuyển khoản thủ công và số dư tài khoản ngân hàng là số dư sổ sách |
| 2.5 (nháp) | 2026-10-02 | Sửa phạm vi hoãn: đối soát ngân hàng **làm ở V1 bằng nhập sao kê Excel/CSV thủ công**; chỉ hoãn webhook và đồng bộ số dư qua API ngân hàng. Cập nhật D10, mục 1, 2.7 (thêm `BR-REC-09`), ma trận gói, chỉ mục API M10, sơ đồ 7.4 |
| 2.6 (nháp) | 2026-10-05 | Đối chiếu M1, M2 với mã nguồn: chốt `D17` (danh mục một cấp) và `D18` (tên trường API `snake_case`) |
| 2.7 (nháp) | 2026-10-28 | M9: sửa `BR-CASH-01` (số dư = Σ `signedAmount`), `BR-CASH-07` (hủy phiếu, thời điểm phiếu, quyền STAFF), `BR-SEC-05`, cờ `cashbook.write`/`account.manage`, ma trận 3.2 (báo cáo sổ quỹ, hủy phiếu, `can_view_balances`); thêm `D19`–`D21` |
| 2.7 (nháp) | 2026-10-29 | M9 vòng 2: `BR-CASH-04` (chuyển quỹ chỉ `cashbook.write` và `can_view_balances`, chống ghi lặp, cận số tiền), `BR-CASH-07` (quản lý danh mục chỉ ADMIN/MANAGER), cờ `cashbook.write`, mục 3.1 (`can_manage_expense_categories`), ma trận 3.2 tách hàng thu chi, chuyển quỹ, danh mục |
| 2.7 (nháp) | 2026-10-30 | M6: thêm `BR-PRD-11` (tra cứu bảo hành: năm trạng thái, ngưỡng 30 ngày, chỉ hóa đơn `COMPLETED`, chỉ đọc, STAFF tra cứu toàn cửa hàng); `BR-PRD-09` (tra cứu không phân biệt hoa thường, tối đa 100 ký tự); `BR-SUB-03` (ví dụ tra cứu bảo hành); ma trận 3.2 tách hàng tra cứu bảo hành; chỉ mục API M6 thêm `/warranty/{invoice_detail_id}` |
| 1.x | — | Bản gốc (đặc tả đầu tiên) |

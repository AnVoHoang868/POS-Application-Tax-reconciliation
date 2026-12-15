# CẨM NANG DÀNH CHO AI CODING AGENT — ANDROID JETPACK COMPOSE (AGENT_FRONTEND.md)

| Mục | Giá trị |
|---|---|
| Phiên bản | **2.0 — BẢN NHÁP CHỜ DUYỆT** (thay thế 1.x) |
| Ngày cập nhật | 2026-10-30 |
| Nguồn sự thật nghiệp vụ | [SYSTEM_SPECIFICATION.md](SYSTEM_SPECIFICATION.md) (quy tắc `BR-*`, quyết định `D*`), [DATABASE_SPECIFICATION.md](DATABASE_SPECIFICATION.md), [PROJECT_MODULES_ROADMAP.md](PROJECT_MODULES_ROADMAP.md) (API, màn hình, nghiệm thu từng module) |
| Vai trò file này | **Quy chuẩn kỹ thuật cho ứng dụng Android**: kiến trúc, quy ước mã, mẫu mã chuẩn, phân quyền giao diện, kiểm thử. **Không** lặp lại nghiệp vụ hay danh sách API: khi mâu thuẫn, ba file trên thắng, hãy sửa file này |

> **Ký hiệu:** `[CẦN DUYỆT]` chờ chủ dự án chốt; `[HOÃN]` đã thiết kế, V1 chưa làm.

---

## 1. BỐI CẢNH & CÔNG NGHỆ

### 1.1. Bối cảnh
* **Ứng dụng:** `com.pos.tax.reconciliation`, **một ứng dụng Android cho điện thoại**, dùng cho cả ba vai trò `ADMIN`, `MANAGER`, `STAFF`; màn hình và chức năng hiển thị theo **cờ quyền** (SYSTEM_SPECIFICATION mục 3).
* **Nguyên tắc vận hành (SYSTEM_SPECIFICATION 1.5):** chỉ cần một chiếc điện thoại và mạng di động. **Không** máy POS cầm tay, **không** máy in nhiệt, **không** máy quét phần cứng. Quét mã vạch bằng camera; mã QR thanh toán hiển thị trên màn hình; biên lai là ảnh/PDF chia sẻ qua Zalo, tin nhắn, email.
* **Chỉ dùng khi online** (`BR-POS-10`): không bán offline, không hàng đợi đồng bộ.
* **Màn hình dọc, thao tác một tay**, chữ và nút đủ lớn cho quầy đông.

### 1.2. Công nghệ cốt lõi
* **Ngôn ngữ:** Kotlin 100%, Coroutines, Flow, StateFlow, Channel.
* **Giao diện:** Jetpack Compose + Material Design 3 (không XML layout), Compose Navigation.
* **Kiến trúc:** Clean Architecture + MVI/UDF (mục 3).
* **DI:** Dagger Hilt.
* **Mạng:** Retrofit 2, OkHttp, Moshi. `AuthInterceptor` gắn `Authorization: Bearer <accessToken>` và `X-Device-Id`.
* **Quét mã vạch:** CameraX + Google ML Kit Barcode Scanning (chỉ camera).
* **Lưu trữ cục bộ:** Jetpack DataStore (token, thông tin phiên, cấu hình khóa ứng dụng, `deviceId`) và **Room chỉ để đệm danh mục sản phẩm** phục vụ tìm kiếm và quét nhanh (mục 5). Room **không** chứa giỏ hàng, hóa đơn hay tồn kho.
* **Khóa ứng dụng:** AndroidX Biometric + PIN 4 số lưu băm (mục 6).
* **Tải ảnh:** Coil. **Kiểm thử:** JUnit, MockK, Coroutines-Test, Turbine, Compose UI Testing.
* **Phiên bản thư viện và cấu hình Gradle:** nằm ở `gradle/libs.versions.toml` và các `build.gradle.kts` trong repo; **đó là nguồn sự thật**, file này không sao chép lại để khỏi lệch.

### 1.3. Danh sách phân hệ giao diện
Mỗi phân hệ ứng với một module trong PROJECT_MODULES_ROADMAP (màn hình chi tiết ở mục 8 của module đó). Thứ tự làm theo 6 giai đoạn ở roadmap mục 7.

| Phân hệ (`ui/feature/…`) | Module | Ghi chú chính |
|---|---|---|
| `auth` | M1 | Đăng nhập bằng **email + mật khẩu**; đổi mật khẩu bắt buộc lần đầu (`mustChangePassword`); khóa ứng dụng |
| `staff`, `accounts` | M1 | Nhân sự, phân quyền, tài khoản tiền mặt/ngân hàng, điều chỉnh quỹ |
| `subscription` | M12 | Trạng thái gói, hết hạn, nâng cấp (V1 thu phí ngoài ứng dụng) |
| `products` | M2 | Sản phẩm, combo, lô/hạn dùng, sổ kho. **Tồn kho chỉ xem, không nhập trực tiếp** (`BR-PRD-02`) |
| `suppliers`, `imports`, `supplier_debts` | M3, M7 | Nhà cung cấp, phiếu nhập, thêm nhanh sản phẩm trong phiếu nhập, công nợ và trả nợ |
| `customers` | M4 | Khách hàng, voucher, điểm tích lũy |
| `pos` | M5 | Bán hàng, thanh toán 100%, chia thanh toán, VietQR, xác nhận thủ công, biên lai |
| `warranty` | M6 | **Chỉ tra cứu** theo serial, số điện thoại, mã hóa đơn (không phiếu sửa chữa); đường vào từ menu Thêm, không có tab thanh dưới (chủ dự án chốt 2026-10-30); năm trạng thái `ACTIVE`/`EXPIRING`/`EXPIRED`/`RETURNED`/`NO_WARRANTY`, ba tab đầu; không bộ đệm Room |
| `returns`, `stock_count` | M8 | Đổi trả (combo trả nguyên bộ), kiểm kê |
| `cashbook` | M9 | Thu chi, chuyển quỹ, hủy phiếu |
| `reconciliation` | M10 | **Nhập sao kê Excel/CSV**, tự khớp, xử lý lệch (mục 7) |
| `reports`, `tax` | M11 | Báo cáo doanh thu và dòng tiền, dữ liệu thuế (biểu mẫu `[XÁC MINH]`) |
| `ai_chat` | M13 | Trợ lý AI chỉ đọc, chỉ ADMIN |

### 1.4. AndroidManifest chuẩn
Chỉ khai báo những gì điện thoại cần. **Không** có quyền Bluetooth, USB host (không có máy in, máy quét ngoài).

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools">

    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />

    <!-- Quét mã vạch bằng camera -->
    <uses-permission android:name="android.permission.CAMERA" />
    <uses-feature android:name="android.hardware.camera" android:required="false" />
    <uses-feature android:name="android.hardware.camera.autofocus" android:required="false" />

    <!-- Khóa ứng dụng bằng sinh trắc học (BR-SEC-07) -->
    <uses-permission android:name="android.permission.USE_BIOMETRIC" />

    <application
        android:name=".PosApplication"
        android:allowBackup="false"
        android:usesCleartextTraffic="false"
        android:theme="@style/Theme.PosTaxReconciliation"
        tools:targetApi="34">

        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:screenOrientation="portrait"
            android:windowSoftInputMode="adjustResize">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>

        <!-- Chia sẻ biên lai (ảnh/PDF) qua Zalo, tin nhắn, email -->
        <provider
            android:name="androidx.core.content.FileProvider"
            android:authorities="${applicationId}.fileprovider"
            android:exported="false"
            android:grantUriPermissions="true">
            <meta-data
                android:name="android.support.FILE_PROVIDER_PATHS"
                android:resource="@xml/file_paths" />
        </provider>
    </application>
</manifest>
```
Chọn tệp sao kê (M10) dùng bộ chọn tệp hệ thống (`ActivityResultContracts.OpenDocument`), **không cần** quyền đọc bộ nhớ.

---

## 2. QUY TẮC BẤT DI BẤT DỊCH

1. **Tồn kho không nhập tay.** Màn sản phẩm chỉ **hiển thị** tồn (tính từ sổ kho), không có ô nhập; chú thích: *"Tồn kho chỉ thay đổi khi lập phiếu nhập, bán hàng, đổi trả hoặc kiểm kê"*. Màn nhập kho có "Thêm nhanh sản phẩm" (cần `product.write`).
2. **Không nợ khách.** Thanh toán đủ 100% (`BR-POS-03`). **Cấm** nút "Ghi nợ"/"Cho nợ" và mọi đường để `remainAmount > 0`. Sản phẩm `trackWarranty` bắt buộc nhập/quét serial cho **từng đơn vị** trước khi thêm vào giỏ.
3. **Giá do máy chủ tính.** Ứng dụng chỉ gửi `productId`, số lượng, serial, mã voucher, giảm giá thủ công, thanh toán; số hiển thị lấy theo phản hồi (`BR-POS-01`). Không tự cộng trừ để quyết định số tiền ghi sổ.
4. **Phân quyền giao diện theo cờ quyền, không theo tên vai trò.** Ẩn/hiện mục theo `permissions` do `GET /auth/me` trả về (ví dụ `report.view`, `reconciliation.manage`, `ai.use`). Máy chủ luôn kiểm lại; giao diện chỉ để không làm người dùng bấm vào việc không được phép. Bảng điều hướng mẫu ở mục 4.
5. **Gói dịch vụ.** Thuê bao hết hạn: **giao diện chỉ đọc** (mục 6.2). Thiếu tính năng của gói: hiện màn nâng cấp, không để người dùng thấy lỗi thô.
6. **Chỉ online.** Bộ đệm sản phẩm chỉ để **mở nhanh và tra cứu**; không có giỏ hàng nháp, hóa đơn offline hay hàng đợi đồng bộ. Mất mạng: vẫn tìm/xem sản phẩm từ bộ đệm nhưng **chặn nút chốt đơn** và hiện thông báo rõ (mục 6.3). Mọi giá, tồn, giảm giá khi chốt đơn do máy chủ tính (`BR-POS-01`).
7. **Chống lặp bằng `id` máy khách.** Mọi chứng từ tạo từ ứng dụng mang `id` UUIDv7 do ứng dụng sinh **một lần khi mở màn hình**, giữ nguyên qua các lần bấm lại và gửi lại sau lỗi mạng (SYSTEM_SPECIFICATION 4.7). Đừng sinh `id` mới cho mỗi lần bấm nút.
8. **Tiền và số lượng.** Tiền là `Long` (VNĐ, không dấu phẩy động); số lượng là chuỗi thập phân 3 chữ số hoặc `BigDecimal`, **không** `Double`. Thời điểm nhận ISO-8601 UTC, hiển thị theo giờ Việt Nam.
9. **Mọi Repository/UseCase trả `AppResult<T>`**; không để ngoại lệ chưa bắt lên tầng Composable. Lỗi hiển thị bằng Snackbar hoặc trạng thái lỗi.
10. **Không chuỗi cứng.** 100% nhãn tiếng Việt trong `res/values/strings.xml`, tiền tố theo màn hình (`pos_checkout_btn`, `recon_import_title`).
11. **Dữ liệu nhạy cảm.** Token và PIN ở nơi lưu an toàn (DataStore mã hóa bằng Keystore); không ghi token, số tài khoản, số điện thoại vào log; bản phát hành tắt log HTTP body.

---

## 3. KIẾN TRÚC MÃ NGUỒN

```
[Composable]  ──UiEvent──►  [ViewModel]  ──►  [UseCase]  ──►  [Repository (interface)]
      ▲                         │                                      ▲
      └──────UiState────────────┘                       [Data: Retrofit + DataStore]
```

```text
com/pos/tax/reconciliation/
├── core/
│   ├── common/        # Composable dùng chung (AppButton, AppTextField, dialog, shimmer, MoneyText)
│   ├── di/            # Hilt modules (Network, DataStore, Repository)
│   ├── network/       # AuthInterceptor, safeApiCall, ConnectivityObserver
│   ├── result/        # AppResult, AppError, ApiEnvelope
│   ├── security/      # AppLockManager (PIN/sinh trắc), SecureStorage
│   ├── camera/        # CameraX + ML Kit BarcodeAnalyzer
│   └── share/         # Dựng biên lai ảnh/PDF và chia sẻ (FileProvider)
├── data/
│   ├── local/datastore/   # TokenStore, SessionStore, AppLockStore
│   ├── local/room/        # Bộ đệm danh mục sản phẩm (Entity, Dao, Database)
│   ├── sync/              # CatalogSyncManager (đồng bộ tăng dần)
│   ├── remote/            # DTO (Moshi) và Retrofit service theo module
│   └── repository/
├── domain/ {model, repository, usecase}
└── ui/
    ├── theme/  navigation/
    └── feature/ {auth, staff, accounts, subscription, products, suppliers, imports,
                  supplier_debts, customers, pos, warranty, returns, stock_count,
                  cashbook, reconciliation, reports, tax, ai_chat}
```

> **Quy tắc mỗi màn hình** (`ui/feature/<tên>/`): bốn thành phần tách bạch `Screen` (stateful: thu thập state, bắt effect, điều hướng) + `Content` (stateless), `UiState` (data class bất biến), `UiEvent` (sealed interface), `UiEffect` (sealed interface: Snackbar, điều hướng, chia sẻ tệp). Mẫu ở mục 9.

> **Đường dẫn API và DTO** theo PROJECT_MODULES_ROADMAP mục 6 của từng module; file này **không** liệt kê endpoint. Khi làm một module, đọc mục 6 (API), 7 (luồng), 8 (màn hình), 10 (nghiệm thu) của module đó.

---

## 4. ĐIỀU HƯỚNG & HIỂN THỊ THEO CỜ QUYỀN

Sau đăng nhập, `GET /auth/me` trả `user`, `permissions` (hiệu lực), `store`, `subscription`, `entitlements`. Lưu vào bộ nhớ phiên; làm mới khi mở lại ứng dụng và khi nhận `AUTH_TOKEN_REVOKED`.

**Thanh điều hướng dưới (đề xuất, roadmap 4.6):**

| Vai trò | Thanh dưới |
|---|---|
| ADMIN | Tổng quan · Bán hàng · Kho · Sổ quỹ · Thêm |
| MANAGER | Tổng quan · Bán hàng · Kho · Thu chi · Thêm |
| STAFF | Bán hàng · Đổi trả · Thêm |

Tra cứu bảo hành (M6) nằm trong menu Thêm cho mọi người có `sale.create`, không có tab "Bảo hành" ở thanh dưới (chủ dự án chốt 2026-10-30).

**Quy tắc ẩn/hiện (ví dụ, chi tiết ở từng module):**

| Mục giao diện | Điều kiện hiển thị |
|---|---|
| Đối soát ngân hàng, nhập sao kê | `reconciliation.manage` **và** tính năng `BANK_RECONCILIATION` |
| Báo cáo doanh thu, dòng tiền | `report.view` |
| Dữ liệu thuế, xuất tệp | `tax.manage` |
| Trợ lý AI | `ai.use` **và** tính năng `AI_ASSISTANT` |
| Nhân sự, phân quyền | `user.manage` |
| Tài khoản sổ quỹ (tạo, sửa, điều chỉnh) | `account.manage`; MANAGER chỉ **xem** |
| Nút "Xác nhận thủ công" chuyển khoản | `payment.confirm_manual` |
| Sửa giá, giảm giá thủ công | `price.override`, `discount.manual` |
| Nhập kho | `import.create` |
| Số dư tài khoản | Không bao giờ hiện cho STAFF; màn chọn tài khoản nhận tiền chỉ hiện tên và loại (`GET /pos/payment-options`) |

Dùng một hàm kiểm tra tập trung (ví dụ `PermissionChecker.has("report.view")`) thay vì rải `if (role == ...)` khắp nơi.

---

## 5. LƯU TRỮ CỤC BỘ

### 5.1. DataStore
Mã hóa giá trị nhạy cảm: `accessToken`, `expiresAt`, thông tin người dùng và quyền, `storeId`, `deviceId` (tự sinh một lần), cấu hình khóa ứng dụng (băm PIN, bật sinh trắc), `catalogLastSyncAt`. Ánh xạ cột sao kê (M10) lưu ở máy chủ (`Store.settings`), không lưu cục bộ. **Không có refresh token** (`D8`): hết hạn 24 giờ hoặc bị `tokenVersion` vô hiệu thì về đăng nhập. Đăng xuất: xóa token, phiên và **toàn bộ bộ đệm Room**.

### 5.2. Bộ đệm danh mục sản phẩm (Room)
**Mục đích:** tìm kiếm theo tên/SKU, quét mã vạch, và mở màn bán hàng **nhanh**, kể cả khi mạng chậm. Bộ đệm là **bản sao chỉ đọc để tra cứu**, không phải nguồn sự thật.

**Lưu:** `productId`, `sku`, `barcode`, `name`, `unit`, `productType` (thường/combo/dịch vụ), `sellingPrice` (giá niêm yết, chỉ để hiển thị tham khảo), cờ `trackWarranty`, `trackExpiry`, `businessStatus`, nhóm sản phẩm, ảnh (đường dẫn), `updatedAt`, `storeId`.
**Không lưu:** tồn kho, giá nhập, giá vốn, lô/hạn dùng, thành phần combo chi tiết (lấy trực tiếp từ máy chủ khi cần), bất kỳ dữ liệu khách hàng, hóa đơn, thanh toán.

```kotlin
@Entity(
    tableName = "product_cache",
    indices = [Index("barcode"), Index("sku"), Index("name"), Index("storeId")]
)
data class ProductCacheEntity(
    @PrimaryKey val productId: String,
    val storeId: String,
    val sku: String?,
    val barcode: String?,
    val name: String,
    val unit: String?,
    val productType: String,
    val sellingPrice: Long,          // tham khảo; giá chốt do máy chủ tính
    val trackWarranty: Boolean,
    val trackExpiry: Boolean,
    val businessStatus: String,      // ACTIVE | DISCONTINUED ...
    val updatedAt: String            // ISO-8601 UTC, dùng làm mốc đồng bộ tăng dần
)
```

**Đồng bộ (`CatalogSyncManager`, dùng `GET /sync/catalog`, roadmap M2):**
1. **Lần đầu** (chưa có `catalogLastSyncAt`): tải đầy đủ, ghi theo lô trong một giao dịch Room.
2. **Các lần sau:** gọi với `updatedSince = catalogLastSyncAt`; áp dụng sản phẩm đổi/mới (upsert) và danh sách **đã xóa/ngừng bán** (xóa hoặc đánh dấu khỏi bộ đệm). Chỉ cập nhật `catalogLastSyncAt` **sau khi** ghi Room thành công.
3. **Khi nào chạy:** sau đăng nhập; mỗi lần ứng dụng trở về nền trước; khi mở màn bán hàng/sản phẩm nếu quá 15 phút `[NHÁP]`; khi người dùng kéo để làm mới; sau khi **tạo/sửa sản phẩm** thành công (cập nhật dòng đó ngay).
4. **Lỗi mạng khi đồng bộ:** im lặng giữ bộ đệm cũ, thử lại lần sau; nếu quá 24 giờ chưa đồng bộ được, hiện chú thích nhỏ "Danh mục cập nhật lúc …".
5. **Lệch dữ liệu nghi ngờ** (ví dụ `PRODUCT_NOT_SELLABLE` khi chốt đơn, hoặc giá chốt khác giá hiển thị): làm mới sản phẩm đó từ máy chủ và báo người dùng.

**Quy tắc sử dụng:**
* **Quét mã vạch:** tra bộ đệm trước (tức thì); không thấy → gọi `GET /products/by-barcode/{barcode}` rồi ghi vào bộ đệm; vẫn không thấy → mở form thêm nhanh nếu có `product.write`.
* **Tìm kiếm:** truy vấn Room (tên, SKU, mã vạch), không gọi mạng mỗi lần gõ; "Xem thêm" hoặc kéo làm mới mới gọi `GET /products`.
* **Giá trong giỏ:** hiển thị theo bộ đệm là **tạm tính**; hóa đơn thật theo phản hồi `POST /pos/checkout`. Nếu khác, hiển thị số của máy chủ và nói rõ.
* **Tồn kho:** luôn lấy từ máy chủ, không lưu vào bộ đệm. Bảng chọn hàng và giỏ hàng hỏi `GET /pos/stock` (tồn bán được của các sản phẩm đang hiện / trong giỏ): hiện "Còn N", khóa dòng hết hàng, chặn thêm vượt tồn và kiểm lại cả giỏ khi bấm "Thanh toán". Lỗi mạng thì bỏ qua, chốt đơn ở máy chủ vẫn kiểm. Bộ đệm không trả lời "còn hàng không".
* **Quyền và cửa hàng:** bộ đệm gắn `storeId`; **xóa sạch** khi đăng xuất, đổi tài khoản hoặc đổi cửa hàng (điện thoại cá nhân có thể dùng chung, tránh lộ dữ liệu). Dữ liệu nhạy cảm theo quyền (giá nhập, giá vốn) không bao giờ vào bộ đệm.
* **Phiên bản Room:** đây là bộ đệm nên khi đổi lược đồ cho phép `fallbackToDestructiveMigration()` rồi tải lại; không viết migration phức tạp.
* **Mở rộng sau:** nếu muốn đệm thêm (khách hàng, voucher) phải bàn lại riêng, vì dữ liệu cá nhân và vì nguyên tắc chỉ online.

```kotlin
@Dao
interface ProductCacheDao {
    @Query("SELECT * FROM product_cache WHERE storeId = :storeId AND businessStatus = 'ACTIVE' " +
           "AND (name LIKE '%' || :q || '%' OR sku LIKE '%' || :q || '%' OR barcode = :q) " +
           "ORDER BY name LIMIT :limit")
    fun search(storeId: String, q: String, limit: Int = 50): Flow<List<ProductCacheEntity>>

    @Query("SELECT * FROM product_cache WHERE storeId = :storeId AND barcode = :barcode LIMIT 1")
    suspend fun findByBarcode(storeId: String, barcode: String): ProductCacheEntity?

    @Upsert suspend fun upsertAll(items: List<ProductCacheEntity>)
    @Query("DELETE FROM product_cache WHERE productId IN (:ids)") suspend fun deleteByIds(ids: List<String>)
    @Query("DELETE FROM product_cache") suspend fun clearAll()
}
```

## 6. PHIÊN, KHÓA ỨNG DỤNG, GÓI DỊCH VỤ, MẠNG

### 6.1. Khóa ứng dụng cục bộ (`BR-SEC-07`)
* Ứng dụng ở nền quá **5 phút** thì khi quay lại yêu cầu **sinh trắc hoặc PIN 4 số**. PIN đặt ở lần đầu sau đăng nhập; quên PIN thì đăng xuất và đăng nhập lại bằng email và mật khẩu.
* Đây là khóa **cục bộ**, không thay thế đăng nhập; token vẫn do máy chủ quản lý.

### 6.2. Gói dịch vụ và chế độ chỉ đọc (M12)
* `subscription.status`: `TRIAL`, `ACTIVE`, `GRACE` (vẫn ghi được), `EXPIRED`, `CANCELLED`.
* `EXPIRED`/`CANCELLED` hết kỳ: hiện **biểu ngữ cố định** "Gói đã hết hạn, chỉ xem được"; **vô hiệu hóa** mọi nút tạo/sửa/xác nhận; vẫn xem lịch sử và xuất dữ liệu. Gặp `403 SUBSCRIPTION_READ_ONLY` từ máy chủ: cập nhật trạng thái thuê bao và hiện cùng biểu ngữ.
* `403 ENTITLEMENT_REQUIRED` (thiếu tính năng của gói): màn "Tính năng thuộc gói cao hơn" kèm tên tính năng. `403 QUOTA_EXCEEDED`: nêu hạn mức và mức đã dùng.
* Biểu ngữ "sắp hết hạn" lấy từ `subscription` trong `GET /auth/me`.
* V1 thu phí ngoài ứng dụng (`D15`): **không** làm màn thanh toán trong ứng dụng, **không** tích hợp Google Play Billing.

### 6.3. Mạng
* `ConnectivityObserver` phát trạng thái mạng. **Mất mạng:** hiện biểu ngữ, **vô hiệu hóa nút chốt đơn và các thao tác ghi**; vẫn tìm và xem được sản phẩm từ bộ đệm (mục 5.2) và dữ liệu đã tải trong màn hình. Không chuyển sang chế độ offline, không xếp hàng đợi.
* Gặp lỗi mạng **sau khi bấm chốt** (không rõ máy chủ đã nhận chưa): giữ nguyên `id` chứng từ và cho **thử lại**; máy chủ trả lại đúng chứng từ cũ nếu đã tạo (không tạo trùng).
* Hóa đơn `PENDING_PAYMENT`: màn hình hỏi lại trạng thái định kỳ (ví dụ mỗi 3–5 giây khi đang hiển thị QR) và dừng khi rời màn hình.

### 6.4. Lỗi 401 / 403 toàn cục
| Mã lỗi | Hành vi |
|---|---|
| `AUTH_TOKEN_EXPIRED`, `AUTH_TOKEN_REVOKED` | Xóa phiên, về màn đăng nhập kèm thông báo |
| `AUTH_MUST_CHANGE_PASSWORD` | Chuyển thẳng tới màn đổi mật khẩu, chặn các màn khác |
| `AUTH_ACCOUNT_LOCKED` | Thông báo tài khoản bị khóa, về đăng nhập |
| `PERMISSION_DENIED` | Snackbar "Bạn không có quyền"; làm mới `permissions` |
| `SUBSCRIPTION_READ_ONLY`, `ENTITLEMENT_REQUIRED`, `QUOTA_EXCEEDED` | Như mục 6.2 |

---

## 7. NĂNG LỰC ĐẶC THÙ CỦA ĐIỆN THOẠI

### 7.1. Quét mã vạch bằng camera
Một bộ phân tích dùng chung (`core/camera/BarcodeAnalyzer`): ML Kit, các định dạng EAN-13, EAN-8, CODE-128, UPC-A, QR; **debounce 1000 ms** sau mỗi lần quét thành công để một lần quét chỉ thêm một món; xin quyền `CAMERA` lúc cần, bị từ chối thì hướng dẫn nhập tay (ô tìm kiếm luôn có). Dùng cho: tìm sản phẩm, quét serial (M5, M6), kiểm kê (M8).

```kotlin
class BarcodeAnalyzer(private val onBarcode: (String) -> Unit) : ImageAnalysis.Analyzer {
    private val scanner = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_CODE_128, Barcode.FORMAT_UPC_A, Barcode.FORMAT_QR_CODE
            ).build()
    )
    private var lastScanAt = 0L

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val media = imageProxy.image
        val now = System.currentTimeMillis()
        if (media == null || now - lastScanAt < 1000L) { imageProxy.close(); return }
        scanner.process(InputImage.fromMediaImage(media, imageProxy.imageInfo.rotationDegrees))
            .addOnSuccessListener { codes ->
                codes.firstNotNullOfOrNull { it.rawValue }?.let {
                    lastScanAt = now
                    onBarcode(it.trim())
                }
            }
            .addOnCompleteListener { imageProxy.close() }
    }
}
```

### 7.2. Biên lai: ảnh/PDF chia sẻ (M5, thay in nhiệt)
* Máy chủ trả **dữ liệu biên lai có cấu trúc** (`GET /pos/invoices/{id}/receipt`: cửa hàng, dòng hàng, giảm giá, thanh toán, serial, hạn bảo hành). Ứng dụng **vẽ** thành ảnh (bitmap) hoặc PDF, lưu vào vùng cache qua `FileProvider`, rồi mở bảng chia sẻ hệ thống (Zalo, tin nhắn, email).
* Không có chữ "hóa đơn điện tử" trên biên lai (đây không phải hóa đơn điện tử theo luật). In nhiệt Bluetooth `[HOÃN]`.

### 7.3. Mã QR thanh toán (M5)
* Hiển thị VietQR **toàn màn hình** với số tiền và nội dung chứa `transferCode` do máy chủ trả; **không tự sinh mã** từ mã hóa đơn (`BR-PAY-01`).
* Khoản chuyển khoản mà chủ cửa hàng thấy tiền đã về nhưng chưa có sao kê: người có `payment.confirm_manual` bấm xác nhận thủ công (đường chính ở V1, `BR-POS-08`); mọi xác nhận thủ công phải có xác nhận lại bằng hộp thoại.

### 7.4. Nhập sao kê ngân hàng (M10, chỉ ADMIN)
Luồng giao diện (hợp đồng API ở roadmap 6.10):
1. Chọn **tài khoản ngân hàng** đích (chỉ loại `BANK`) → chọn **tệp** `.xlsx`/`.csv` bằng bộ chọn tệp hệ thống (hoặc nhận tệp được chia sẻ từ ứng dụng khác).
2. Gọi `POST /reconciliation/imports` với `dryRun = true` và **hiển thị kết quả xem trước**: số dòng hợp lệ, trùng, lỗi (kèm số dòng, lý do), kết quả khớp dự kiến. Nếu `IMPORT_MAPPING_REQUIRED`: mở màn **chọn cột** (ngày giờ, tiền vào/ra, nội dung, số dư, mã tham chiếu) rồi lưu qua `PUT /reconciliation/import-mapping`.
3. Người dùng bấm "Ghi và đối soát": gọi lại với `dryRun = false` và **cùng `importBatchId`** (UUIDv7 sinh khi mở màn hình).
4. Màn **danh sách cần xử lý** (lệch tiền, chưa khớp) với gợi ý khớp; thao tác xử lý bắt buộc nhập lý do. Màn **"Chưa thấy tiền về"** liệt kê khoản xác nhận thủ công quá hạn.
5. Hiển thị **số dư sổ sách và số dư theo sao kê** cạnh nhau chỉ để tham chiếu; **không** có nút "đồng bộ số dư" (phần hoãn cần API ngân hàng).

Trạng thái và màu: `MATCHED` (xanh), `MANUAL_CONFIRMED` (xanh nhạt), `UNDERPAID`/`OVERPAID` (vàng), `UNMATCHED` (đỏ). Không dựa vào màu sắc là cách duy nhất phân biệt: luôn kèm nhãn chữ.

### 7.5. Kiểm soát từ xa cho ADMIN/MANAGER
Không có thông báo đẩy ở V1 (câu hỏi 9): màn **Tổng quan** tự làm mới định kỳ khi đang mở và có thẻ "việc cần xử lý" (khoản chờ duyệt hoàn tiền, kiểm kê chờ duyệt, khoản xác nhận thủ công chưa thấy tiền, chuyển khoản chưa khớp).

---

## 8. QUY CHUẨN MẠNG & DỮ LIỆU

### 8.1. Khung phản hồi và lỗi (SYSTEM_SPECIFICATION 4.3)
```kotlin
@JsonClass(generateAdapter = true)
data class ApiEnvelope<T>(
    val success: Boolean,
    val data: T?,
    val message: String?,
    val error: ApiError?,
    @Json(name = "request_id") val requestId: String?
)

@JsonClass(generateAdapter = true)
data class ApiError(val code: String, val details: Map<String, Any?>? = null)

@JsonClass(generateAdapter = true)
data class Page<T>(val items: List<T> = emptyList(), @Json(name = "next_cursor") val nextCursor: String? = null, val total: Long? = null)
```
**Tên trường (D18):** JSON và query param là `snake_case`; mọi DTO phải khai báo `@Json(name = "snake_case")` (hoặc cấu hình Moshi chung), không dùng camelCase trên dây. Danh mục một cấp (D17): sản phẩm chỉ có một `category_id`, entity cache lưu một `categoryId`.
Phân trang theo **`cursor`** (không dùng `page`/`page_size`). Tiền `Long`, số lượng `String` thập phân, id `String` UUID.

### 8.2. Kết quả và lỗi
```kotlin
sealed interface AppResult<out T> {
    data class Success<out T>(val data: T, val message: String? = null) : AppResult<T>
    data class Failure(val error: AppError) : AppResult<Nothing>
}

sealed class AppError(open val message: String) {
    /** Lỗi nghiệp vụ/xác thực từ máy chủ: giữ nguyên error.code và details */
    data class Api(val httpStatus: Int, val code: String,
                   override val message: String, val details: Map<String, Any?>? = null,
                   val requestId: String? = null) : AppError(message)
    data class Network(override val message: String = "Không có kết nối mạng") : AppError(message)
    data class Unknown(val throwable: Throwable) :
        AppError(throwable.localizedMessage ?: "Đã xảy ra lỗi không xác định")
}
```
`message` hiển thị cho người dùng là `message` tiếng Việt từ máy chủ; **logic dựa vào `code`**, không so chuỗi thông báo.

### 8.3. `safeApiCall`
```kotlin
suspend fun <T> safeApiCall(
    errorAdapter: JsonAdapter<ApiEnvelope<Any>>,
    call: suspend () -> Response<ApiEnvelope<T>>
): AppResult<T> = try {
    val res = call()
    val body = res.body()
    when {
        res.isSuccessful && body?.success == true && body.data != null ->
            AppResult.Success(body.data, body.message)
        else -> {
            // Lỗi: đọc error.code từ body (cả khi HTTP 4xx/5xx)
            val env = body ?: res.errorBody()?.string()?.let { errorAdapter.fromJson(it) }
            AppResult.Failure(
                AppError.Api(res.code(), env?.error?.code ?: "UNKNOWN",
                    env?.message ?: res.message(), env?.error?.details, env?.requestId)
            )
        }
    }
} catch (e: IOException) {
    AppResult.Failure(AppError.Network())
} catch (e: Exception) {
    AppResult.Failure(AppError.Unknown(e))
}
```
Một `ErrorHandler` toàn cục nhận `AppError.Api` và áp bảng ở mục 6.4 (đăng xuất, đổi mật khẩu, biểu ngữ gói). Các màn hình chỉ cần xử lý mã lỗi **riêng** của module mình (ví dụ `STOCK_INSUFFICIENT`, `PAYMENT_NOT_FULL`, `SERIAL_ALREADY_SOLD`).

### 8.4. Chống lặp
* Chứng từ tạo mới (hóa đơn, thanh toán, phiếu nhập, phiếu đổi trả, phiếu thu chi, lần nhập sao kê, …) mang `id` UUIDv7. Sinh `id` trong ViewModel khi mở màn hình, **giữ qua xoay màn hình và thử lại** (lưu trong `SavedStateHandle`).
* Nhận HTTP 200 với cùng `id` là kết quả cũ, xử lý như thành công.

---

## 9. MẪU MÀN HÌNH CHUẨN (UDF)

```kotlin
data class PosCheckoutUiState(
    val invoiceId: String,                 // UUIDv7, sinh một lần
    val isSubmitting: Boolean = false,
    val canCheckout: Boolean = false,      // false khi mất mạng, thanh toán chưa đủ 100%
    val errorMessage: String? = null
)

sealed interface PosCheckoutUiEvent {
    data object ConfirmClicked : PosCheckoutUiEvent
    data class PaymentAmountChanged(val paymentId: String, val amount: Long) : PosCheckoutUiEvent
}

sealed interface PosCheckoutUiEffect {
    data class ShowSnackbar(val message: String) : PosCheckoutUiEffect
    data class ShareReceipt(val invoiceId: String) : PosCheckoutUiEffect
    data object NavigateBack : PosCheckoutUiEffect
}

@HiltViewModel
class PosCheckoutViewModel @Inject constructor(
    private val checkout: CheckoutUseCase,
    savedState: SavedStateHandle
) : ViewModel() {

    private val _state = MutableStateFlow(
        PosCheckoutUiState(invoiceId = savedState["invoiceId"] ?: newUuidV7().also { savedState["invoiceId"] = it })
    )
    val uiState: StateFlow<PosCheckoutUiState> = _state.asStateFlow()

    private val _effects = Channel<PosCheckoutUiEffect>(Channel.BUFFERED)
    val uiEffect: Flow<PosCheckoutUiEffect> = _effects.receiveAsFlow()

    fun onEvent(e: PosCheckoutUiEvent) { /* xử lý, gọi checkout(...) rồi cập nhật state/effect */ }
}

@Composable
fun PosCheckoutScreen(viewModel: PosCheckoutViewModel = hiltViewModel(), onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { fx ->
            when (fx) {
                is PosCheckoutUiEffect.ShowSnackbar -> snackbar.showSnackbar(fx.message)
                PosCheckoutUiEffect.NavigateBack -> onBack()
                is PosCheckoutUiEffect.ShareReceipt -> { /* mở bảng chia sẻ */ }
            }
        }
    }
    PosCheckoutContent(state = state, onEvent = viewModel::onEvent, snackbarHostState = snackbar)
}
```
Quy tắc: danh sách `LazyColumn` luôn có `key` ổn định (id), không dùng chỉ số; I/O và ML Kit chạy trên dispatcher nền.

### 9.1. Hộp thoại serial/IMEI (M5)
Hiện **trước khi** thêm sản phẩm `trackWarranty` vào giỏ; nút xác nhận mờ khi chuỗi rỗng; có nút quét camera; số lượng > 1 thì hỏi **từng serial** (mỗi đơn vị một dòng, `quantity = 1`). Mã `SERIAL_ALREADY_SOLD` từ máy chủ hiển thị ngay trên ô nhập.

```kotlin
@Composable
fun SerialInputDialog(
    productName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    onScan: () -> Unit,
    serverError: String? = null
) {
    var serial by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pos_warranty_serial_title)) },
        text = {
            Column {
                Text(stringResource(R.string.pos_warranty_serial_prompt, productName))
                OutlinedTextField(
                    value = serial, onValueChange = { serial = it }, singleLine = true,
                    label = { Text(stringResource(R.string.pos_serial_imei_label)) },
                    isError = serverError != null, supportingText = { serverError?.let { Text(it) } },
                    trailingIcon = { IconButton(onClick = onScan) {
                        Icon(Icons.Default.QrCodeScanner, stringResource(R.string.pos_scan_serial_hint)) } }
                )
            }
        },
        confirmButton = { Button(onClick = { onConfirm(serial.trim()) }, enabled = serial.isNotBlank()) {
            Text(stringResource(R.string.common_confirm)) } },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } }
    )
}
```

---

## 10. CHUỖI VĂN BẢN (`res/values/strings.xml`) — BỘ MẪU

Chỉ liệt kê nhóm khóa dùng chung và vài khóa tiêu biểu; thêm theo từng màn hình khi làm module.

```xml
<resources>
    <string name="app_name">POS &amp; Đối Soát Thuế</string>

    <!-- Dùng chung -->
    <string name="common_confirm">Xác nhận</string>
    <string name="common_cancel">Hủy</string>
    <string name="common_save">Lưu</string>
    <string name="common_retry">Thử lại</string>
    <string name="common_no_network">Không có kết nối mạng. Bạn cần mạng để thực hiện thao tác này.</string>
    <string name="common_permission_denied">Bạn không có quyền thực hiện thao tác này.</string>
    <string name="common_read_only_banner">Gói đã hết hạn, hiện chỉ xem được dữ liệu.</string>
    <string name="common_entitlement_required">Tính năng này thuộc gói cao hơn.</string>

    <!-- Đăng nhập, khóa ứng dụng -->
    <string name="auth_login_title">Đăng nhập</string>
    <string name="auth_email_label">Email</string>
    <string name="auth_password_label">Mật khẩu</string>
    <string name="auth_btn_login">Đăng nhập</string>
    <string name="auth_error_invalid_credentials">Email hoặc mật khẩu không chính xác</string>
    <string name="auth_must_change_password">Bạn cần đổi mật khẩu trước khi sử dụng.</string>
    <string name="lock_unlock_title">Mở khóa ứng dụng</string>
    <string name="lock_pin_label">Mã PIN 4 số</string>

    <!-- Bán hàng -->
    <string name="pos_screen_title">Bán hàng</string>
    <string name="pos_cart_empty">Giỏ hàng đang trống</string>
    <string name="pos_checkout_button">Thanh toán (%s)</string>
    <string name="pos_warranty_serial_title">Sản phẩm có bảo hành</string>
    <string name="pos_warranty_serial_prompt">Sản phẩm \"%s\" cần ghi số Serial/IMEI để tra cứu bảo hành.</string>
    <string name="pos_serial_imei_label">Số Serial / IMEI</string>
    <string name="pos_scan_serial_hint">Quét mã Serial</string>
    <string name="pos_payment_method_cash">Tiền mặt</string>
    <string name="pos_payment_method_vietqr">Chuyển khoản (VietQR)</string>
    <string name="pos_payment_pending">Đang chờ khách chuyển khoản</string>
    <string name="pos_payment_confirm_manual">Xác nhận đã nhận tiền</string>
    <string name="pos_error_stock_insufficient">Không đủ tồn kho cho %s</string>
    <string name="pos_error_payment_not_full">Thanh toán chưa đủ 100%% giá trị hóa đơn</string>

    <!-- Sản phẩm -->
    <string name="product_stock_readonly_helper">Tồn kho chỉ thay đổi khi nhập hàng, bán hàng, đổi trả hoặc kiểm kê.</string>

    <!-- Nhập kho -->
    <string name="import_quick_add_btn">Thêm nhanh sản phẩm mới</string>

    <!-- Đối soát (nhập sao kê) -->
    <string name="recon_import_title">Nhập sao kê ngân hàng</string>
    <string name="recon_import_pick_file">Chọn tệp Excel hoặc CSV</string>
    <string name="recon_import_preview_title">Xem trước kết quả nhập</string>
    <string name="recon_import_confirm">Ghi và đối soát</string>
    <string name="recon_badge_matched">ĐÃ KHỚP</string>
    <string name="recon_badge_manual_confirmed">ĐÃ ĐỐI CHIẾU</string>
    <string name="recon_badge_underpaid">THIẾU TIỀN</string>
    <string name="recon_badge_overpaid">THỪA TIỀN</string>
    <string name="recon_badge_unmatched">CHƯA KHỚP</string>
    <string name="recon_balance_book">Số dư sổ sách</string>
    <string name="recon_balance_statement">Số dư theo sao kê (tham chiếu)</string>

    <!-- Trợ lý AI -->
    <string name="ai_screen_title">Trợ lý AI</string>
    <string name="ai_chip_today_revenue">Doanh thu hôm nay</string>
    <string name="ai_chip_low_stock">Hàng sắp hết</string>
</resources>
```

---

## 11. KIỂM THỬ

### 11.1. Chiến lược
* **Unit test ViewModel** bằng MockK + Turbine + Coroutines-Test: kiểm `UiState` sau mỗi `UiEvent`, kiểm `UiEffect` (Snackbar, điều hướng, chia sẻ).
* **Unit test thuần** cho: `PermissionChecker`, bộ xử lý `ErrorHandler` (mục 6.4), tính tiền thừa tiền mặt để **hiển thị**, bộ phân tích ánh xạ cột sao kê phía giao diện (nếu có).
* **Compose UI test** (`createComposeRule`) cho: hộp thoại serial, màn thanh toán (nút chốt mờ khi mất mạng/thiếu tiền), điều hướng ẩn/hiện theo quyền, biểu ngữ chỉ đọc.
* **Nghiệm thu theo module:** mỗi module có mục 10 (Tiêu chuẩn nghiệm thu) ở roadmap; ứng dụng phải đạt phần thuộc giao diện.

```kotlin
@Test
fun `checkout giữ nguyên invoiceId khi thử lại sau lỗi mạng`() = runTest {
    coEvery { checkout(any()) } returns AppResult.Failure(AppError.Network()) andThen AppResult.Success(invoice)
    val vm = PosCheckoutViewModel(checkout, SavedStateHandle())
    val firstId = vm.uiState.value.invoiceId
    vm.onEvent(PosCheckoutUiEvent.ConfirmClicked)
    vm.onEvent(PosCheckoutUiEvent.ConfirmClicked)
    coVerify(exactly = 2) { checkout(match { it.invoiceId == firstId }) }
}
```

### 11.2. Bảng kiểm QA (giao diện)

| Mã | Kịch bản | Hành vi kỳ vọng |
|---|---|---|
| UI-01 | Mất mạng khi đang ở màn thanh toán | Nút chốt đơn mờ, có biểu ngữ "cần mạng"; vẫn tìm được sản phẩm từ bộ đệm; không có chế độ offline, không lưu nháp ẩn |
| UI-02 | Mạng rớt sau khi bấm chốt, bấm thử lại | Gửi lại **cùng `invoiceId`**; chỉ một hóa đơn được tạo |
| UI-03 | Quét camera liên tục | Debounce 1000 ms, mỗi lần quét thêm đúng một món |
| UI-04 | Thêm sản phẩm có bảo hành | Hộp thoại serial hiện ngay; xác nhận mờ khi rỗng; số lượng > 1 hỏi từng serial |
| UI-05 | Thanh toán thiếu so với tổng | Nút hoàn tất mờ; **không** có nút ghi nợ ở bất kỳ màn hình nào |
| UI-06 | Đăng nhập STAFF | Thanh dưới chỉ có Bán hàng, Đổi trả, Thêm (không có tab Bảo hành; "Tra cứu bảo hành" nằm trong menu Thêm); **không** thấy đối soát, báo cáo, thuế, nhân sự, AI, số dư tài khoản |
| UI-07 | Đăng nhập MANAGER | Thấy kho, thu chi, xem (không sửa) danh sách tài khoản; không thấy báo cáo, thuế, AI nếu không có cờ |
| UI-08 | Màn sản phẩm | Không có ô nhập tồn kho; có chú thích |
| UI-09 | Thuê bao `EXPIRED` | Biểu ngữ chỉ đọc; mọi nút tạo/sửa/xác nhận bị vô hiệu; vẫn xem và xuất dữ liệu |
| UI-10 | Token hết hạn hoặc `tokenVersion` bị đổi (401) | Về màn đăng nhập kèm thông báo; không vòng lặp gọi lại |
| UI-11 | `mustChangePassword = true` | Chỉ vào được màn đổi mật khẩu |
| UI-12 | Nền quá 5 phút | Yêu cầu sinh trắc/PIN khi quay lại |
| UI-13 | Chia sẻ biên lai | Tạo ảnh/PDF, mở bảng chia sẻ; không có chữ "hóa đơn điện tử" |
| UI-14 | Nhập sao kê: xem trước | Hiển thị số dòng hợp lệ/trùng/lỗi, kết quả khớp dự kiến; **chưa ghi** cho đến khi bấm xác nhận |
| UI-15 | Nhập sao kê: nhập lại cùng tệp | Báo toàn bộ là dòng đã có; không đổi số dư sổ sách |
| UI-16 | Màn đối soát | Mỗi trạng thái có **nhãn chữ** kèm màu; số dư sổ sách và số dư sao kê hiển thị cạnh nhau, không có nút đồng bộ |
| UI-17 | Lỗi `STOCK_INSUFFICIENT` | Thông báo nêu tên sản phẩm và tồn hiện có; giỏ hàng giữ nguyên |
| UI-18 | Xoay màn hình khi đang thanh toán | Giữ nguyên `invoiceId` và dữ liệu đã nhập |
| UI-19 | Quét mã vạch sản phẩm đã đệm | Thêm vào giỏ tức thì, không gọi mạng; mã chưa đệm thì gọi `by-barcode` rồi đệm |
| UI-20 | Đồng bộ tăng dần danh mục | Sản phẩm đổi giá hiện giá mới sau đồng bộ; sản phẩm đã xóa/ngừng bán biến khỏi tìm kiếm; `catalogLastSyncAt` không đổi khi đồng bộ lỗi |
| UI-21 | Đăng xuất rồi đăng nhập tài khoản khác | Bộ đệm bị xóa sạch; STAFF không bao giờ thấy giá nhập/giá vốn trong bộ đệm |
| UI-22 | Giá đệm lệch giá máy chủ khi chốt | Hóa đơn hiển thị giá của máy chủ, có thông báo; sản phẩm được làm mới |
| UI-23 | Mở "Tra cứu bảo hành" từ menu Thêm (ADMIN, MANAGER, STAFF) | Hàng có ở cả ba vai trò (cờ `sale.create`), tới màn trong ≤ 2 lần chạm, Back về menu Thêm; thanh dưới không có tab Bảo hành (chủ dự án chốt 2026-10-30) |
| UI-24 | Tra cứu bảo hành: serial hoa/thường, SĐT `+84…`/`0…`, mã hóa đơn | Chỉ tìm khi bấm Tìm (không theo từng phím); nút Tìm mờ khi ô rỗng; tối đa 100 ký tự; nhiều kết quả hiện danh sách, chạm một thẻ vào chi tiết; không có kết quả hiện "Không tìm thấy máy với «q»", không phải lỗi |
| UI-25 | Ba tab Còn bảo hành / Sắp hết hạn / Hết bảo hành | Nhãn luôn là chữ, màu chỉ bổ trợ; trạng thái rỗng riêng từng tab; `RETURNED`, `NO_WARRANTY` chỉ ở kết quả tìm kiếm và chi tiết (chip riêng); mất mạng hiện lỗi kèm "Thử lại", không hiện dữ liệu cũ; trạng thái và số ngày theo máy chủ, không tự tính lại; về tiền cảnh khi đã sang ngày mới thì tự tải lại |
| UI-26 | Chi tiết bảo hành và chia sẻ ảnh | Hiện tên và SĐT khách trên màn hình, không có giá nhập, giá vốn, tồn kho, thanh toán; không liên kết sang hóa đơn hay phiếu trả; ảnh chia sẻ có tên khách, không SĐT, không giá (chủ dự án chốt 2026-10-30) |

---

## 12. BẢNG TRA NHANH DO / DO NOT

| NÊN LÀM | TUYỆT ĐỐI KHÔNG |
|---|---|
| Hiển thị tồn kho **chỉ đọc** | Cho nhập tồn ban đầu ở màn sản phẩm |
| Đòi thanh toán đủ 100% | Tạo nút hoặc tùy chọn ghi nợ khách |
| Ẩn/hiện theo **cờ quyền** từ `/auth/me` | Dựa vào tên vai trò rải rác, hoặc tin giao diện thay máy chủ |
| Sinh `id` UUIDv7 một lần, giữ khi thử lại | Sinh `id` mới mỗi lần bấm chốt |
| Dùng `transferCode` do máy chủ trả cho QR | Tự đặt nội dung chuyển khoản từ mã hóa đơn |
| Xử lý theo `error.code` | So khớp chuỗi thông báo tiếng Việt |
| Chặn thao tác ghi khi mất mạng hoặc thuê bao hết hạn | Làm bán offline, hàng đợi đồng bộ, giỏ nháp ẩn |
| Đệm **danh mục sản phẩm** (chỉ đọc, đồng bộ tăng dần) và xóa khi đăng xuất | Đệm tồn kho, giá vốn, khách hàng, hóa đơn; tin giá/tồn trong bộ đệm khi chốt đơn |
| Chia sẻ biên lai bằng ảnh/PDF | Thêm in nhiệt, Bluetooth, máy quét ngoài (V1) |
| Nhập sao kê hai bước (xem trước rồi ghi) | Ghi thẳng không xem trước; cho ghi đè số dư theo sao kê |
| Dùng `Long` cho tiền, chuỗi/`BigDecimal` cho số lượng | Dùng `Double`/`Float` cho tiền hoặc số lượng |
| Đưa mọi chuỗi vào `strings.xml` | Hardcode chuỗi trong Compose |
| Giữ token, PIN ở nơi lưu mã hóa; tắt log body ở bản phát hành | Ghi token, số tài khoản, số điện thoại vào log |
| Chuyển I/O nặng sang dispatcher nền; `key` ổn định cho `LazyColumn` | I/O trên Main thread; dùng chỉ số làm key |

---

## 13. NHẬT KÝ THAY ĐỔI

| Phiên bản | Ngày | Thay đổi |
|---|---|---|
| 1.x | trước 2026-10 | Bản đầu: theo hướng POS máy cầm tay, có in nhiệt, máy quét ngoài, bán offline bằng Room, refresh token |
| **2.0** | 2026-10-05 | Viết lại theo hướng **chỉ điện thoại, chỉ online**: bỏ máy POS, in nhiệt ESC/POS, máy quét phần cứng, bán offline và giỏ nháp, refresh token, chọn chi nhánh, in tem, phiếu tiếp nhận bảo hành; bỏ phần Gradle và catalog phiên bản (trỏ về file trong repo). Thêm: hiển thị theo cờ quyền, gói dịch vụ và chế độ chỉ đọc, khóa ứng dụng PIN/sinh trắc, chia sẻ biên lai ảnh/PDF, nhập sao kê Excel/CSV (M10), `id` UUIDv7 chống lặp, khung phản hồi và mã lỗi mới, danh sách phân hệ theo M1–M13, bảng QA giao diện mới |
| 2.0 (bổ sung) | 2026-10-05 | Theo chỉ đạo: **thêm bộ đệm danh mục sản phẩm bằng Room** (chỉ đọc, đồng bộ tăng dần qua `GET /sync/catalog`, xóa khi đăng xuất, không đệm tồn/giá vốn); cập nhật mục 1.2, 2, 3, 5, 6.3, QA UI-19..22, DO/DON'T |
| 2.1 (nháp) | 2026-10-05 | Đồng bộ `D17` (danh mục một cấp, một `categoryId`) và `D18` (JSON `snake_case`) |
| 2.1 (nháp) | 2026-10-30 | M6: danh sách phân hệ `warranty` (tra cứu theo serial, SĐT, mã hóa đơn; đường vào menu Thêm); thanh điều hướng STAFF bỏ tab Bảo hành; QA UI-06 sửa, thêm UI-23..UI-26 cho tra cứu bảo hành |

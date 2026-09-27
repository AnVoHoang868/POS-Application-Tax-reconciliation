**# 📄 CẨM NANG DÀNH CHO AI CODING AGENT - ANDROID JETPACK COMPOSE (AGENT_FRONTEND.md)

Chào mừng bạn đến với phân hệ Frontend của dự án **Hệ thống POS Bán Hàng, Đối Soát Doanh Thu & Kê Khai Thuế Hộ Kinh Doanh**. Tài liệu này đóng vai trò là **Hiến pháp kiến trúc, quy chuẩn kỹ thuật và cẩm nang hành vi bắt buộc** dành riêng cho mọi AI Coding Agent khi tham gia xây dựng, tối ưu hóa hoặc nâng cấp ứng dụng Android Native bằng **100% Jetpack Compose**. Bạn bắt buộc phải tuân thủ tuyệt đối các quy tắc và triển khai mã nguồn mẫu chuẩn hóa dưới đây.

---

## 1. PROJECT CONTEXT & TECH STACK

### 1.1. Bối cảnh & Mục tiêu
* **Tên ứng dụng**: POS & Tax Reconciliation Mobile Client (`com.pos.tax.reconciliation`).
* **Mục tiêu**: Ứng dụng di động chuyên nghiệp chạy trên điện thoại Android và máy POS cầm tay chuyên dụng (Sunmi V2/V2 Pro, iMin Swift 1, POS Android 80mm/58mm).
* **Đối tượng người dùng**: Chủ hộ kinh doanh cá thể (`ADMIN`), Quản lý cửa hàng (`MANAGER`), và Nhân viên thu ngân / bán hàng (`STAFF`).
* **Kết nối Backend**: RESTful API chuẩn hóa theo tài liệu [SYSTEM_SPECIFICATION.md](file:///d:/dowloads/tailieu/nam5/baocaodoan/apk/SYSTEM_SPECIFICATION.md) và [DATABASE_SPECIFICATION.md](file:///d:/dowloads/tailieu/nam5/baocaodoan/apk/DATABASE_SPECIFICATION.md).

### 1.2. Tech Stack cốt lõi
* **Ngôn ngữ**: Kotlin 100% (phiên bản 1.9.20+ hoặc 2.0+), tận dụng tối đa Coroutines, Flow, StateFlow, Channel.
* **Giao diện người dùng**: Jetpack Compose kết hợp Material Design 3 (**Zero XML Layouts**), Compose Navigation, Accompanist (Permissions).
* **Mô hình kiến trúc**: **Clean Architecture + MVI/MVVM** với luồng dữ liệu một chiều (Unidirectional Data Flow - UDF).
* **Dependency Injection (DI)**: Dagger Hilt (phiên bản 2.50+).
* **Mạng & API**: Retrofit 2, OkHttp 3 với `AuthInterceptor` (tự động đính kèm `Authorization: Bearer <token>`), Moshi JSON Converter với Kotlin Reflection/Codegen.
* **Quét mã vạch (Barcode Scanning)**:
   * Quét qua Camera: **CameraX 1.3+** kết hợp **Google ML Kit Barcode Scanning** (`play-services-mlkit-barcode-scanning`).
   * Quét qua máy quét phần cứng: Lắng nghe sự kiện bàn phím phần cứng (`KeyEvent.KEYCODE_ENTER`) từ cổng USB HID hoặc Bluetooth Scanner.
* **In hóa đơn nhiệt (Thermal Printing)**: Giao thức ESC/POS qua Bluetooth SPP (Serial Port Profile) hoặc USB Host (hỗ trợ khổ giấy 58mm và 80mm).
* **Lưu trữ cục bộ (Local Persistence)**:
   * **Room Database**: Cache danh mục sản phẩm phục vụ bán hàng ngoại tuyến (Offline Mode), lưu trữ giỏ hàng nháp (Draft Orders) khi mất kết nối mạng.
   * **Jetpack DataStore (Preferences)**: Quản lý Auth Tokens (AccessToken, RefreshToken), User Session, Store ID, và Cấu hình máy in.
* **Tải ảnh**: Coil for Compose (`io.coil-kt:coil-compose`).
* **Kiểm thử**: JUnit 5, MockK, Kotlinx-Coroutines-Test, Turbine (kiểm thử StateFlow), Compose UI Testing (`createComposeRule`).

### 1.3. Danh sách Phân hệ & Màn hình Trọng tâm
1. **Xác thực & Phiên làm việc (Auth)**: Đăng nhập tài khoản, ghi nhớ mật khẩu, chọn chi nhánh làm việc, refresh token tự động.
2. **Bán hàng POS (Point of Sale)**:
   * Tìm kiếm sản phẩm theo tên/SKU/mã vạch, quét Barcode siêu tốc.
   * Giỏ hàng linh hoạt: chỉnh sửa số lượng, áp mã giảm giá, ghi chú đơn.
   * Hộp thoại bắt buộc quét/nhập **Serial / IMEI** đối với sản phẩm có bảo hành (`trackWarranty == true`).
   * Modal thanh toán 100% không cho nợ: Tiền mặt (tự tính tiền thối), Quét VietQR động (gen mã QR kèm số tiền và mã hóa đơn), Thẻ ngân hàng, hoặc Chia thanh toán (Split Payment).
3. **Tra cứu & Quản lý Bảo hành (Warranty)**: Quét Serial/IMEI tra cứu lịch sử mua hàng, thời hạn bảo hành, tạo phiếu tiếp nhận bảo hành.
4. **Quản lý Sản phẩm (Catalog)**:
   * Xem danh sách, tìm kiếm, lọc theo danh mục.
   * Thêm mới / Cập nhật sản phẩm: **Trường tồn kho (`stockQuantity`) BẮT BUỘC BỊ KHÓA (= 0)**.
   * In tem nhãn mã vạch (Barcode printing).
5. **Nhập kho & Nợ Nhà Cung Cấp (Inventory & Supplier Debt)**:
   * Lập phiếu nhập kho: Tìm kiếm nhà cung cấp, nhập giá vốn, số lượng thực nhập, hạn dùng, số lô.
   * Nút *"Thêm nhanh sản phẩm mới"* ngay trong phiếu nhập nếu mặt hàng chưa có trong danh mục.
   * Quản lý Sổ nợ NCC (`SupplierDebt`) và Lập phiếu trả nợ NCC (`SupplierDebtPayment`).
6. **Đối soát Ngân hàng (Reconciliation)**:
   * Chế độ xem 2 cột: Cột trái (Giao dịch tài khoản ngân hàng / VietQR) vs Cột phải (Hóa đơn bán hàng hệ thống).
   * Bộ lọc theo trạng thái: Đã khớp (`MATCHED` - Xanh lá), Lệch tiền (`AMOUNT_DISCREPANCY` - Vàng), Chưa khớp (`UNRECONCILED` - Đỏ).
   * Dialog xử lý sai lệch: Chọn hóa đơn khớp bù thủ công hoặc nhập lý do giải trình.
7. **Báo cáo & Kê khai Thuế Hộ Kinh Doanh**:
   * Báo cáo Doanh thu ghi nhận vs Dòng tiền thực nhận (đối chiếu sai lệch).
   * Bảng kê hàng hóa dịch vụ theo Thông tư 40/2021/TT-BTC và Thông tư 88/2021/TT-BTC.
8. **Trợ lý Thông minh AI (AI Assistant)**:
   * Giao diện Chatbot đối thoại bằng ngôn ngữ tự nhiên.
   * Gợi ý câu hỏi nhanh (Prompt Chips): *"Doanh thu hôm nay", "Đơn hàng lệch tiền", "Sản phẩm sắp hết hàng"*.

### 1.4. Đặc tả AndroidManifest.xml Chuẩn
```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools">

    <!-- Mạng & Internet -->
    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />

    <!-- Quét mã vạch CameraX -->
    <uses-permission android:name="android.permission.CAMERA" />
    <uses-feature
        android:name="android.hardware.camera"
        android:required="false" />
    <uses-feature
        android:name="android.hardware.camera.autofocus"
        android:required="false" />

    <!-- In hóa đơn nhiệt qua Bluetooth -->
    <uses-permission
        android:name="android.permission.BLUETOOTH"
        android:maxSdkVersion="30" />
    <uses-permission
        android:name="android.permission.BLUETOOTH_ADMIN"
        android:maxSdkVersion="30" />
    <!-- Android 12+ (API 31+) Bluetooth Permissions -->
    <uses-permission
        android:name="android.permission.BLUETOOTH_SCAN"
        android:usesPermissionFlags="neverForLocation"
        tools:targetApi="s" />
    <uses-permission
        android:name="android.permission.BLUETOOTH_CONNECT"
        tools:targetApi="s" />

    <!-- Kết nối máy in / máy quét mã vạch qua cổng USB OTG -->
    <uses-feature
        android:name="android.hardware.usb.host"
        android:required="false" />

    <application
        android:name=".PosApplication"
        android:allowBackup="false"
        android:icon="@mipmap/ic_launcher"
        android:label="@string/app_name"
        android:roundIcon="@mipmap/ic_launcher_round"
        android:supportsRtl="true"
        android:theme="@style/Theme.PosTaxReconciliation"
        android:usesCleartextTraffic="false"
        tools:targetApi="34">

        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:configChanges="orientation|screenSize|screenLayout|keyboardHidden"
            android:windowSoftInputMode="adjustResize">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
```

### 1.5. Cấu hình Hệ thống Gradle & Thư viện (Version Catalog)

Hệ thống tuân thủ cấu hình **Gradle hiện đại với Kotlin 2.0+ (Compose Compiler Plugin tích hợp)** và quản lý toàn bộ thư viện thông qua **Version Catalog (`gradle/libs.versions.toml`)**:

#### 1.5.1. Top-Level `build.gradle.kts` (Project Root)
```kotlin
// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.hilt.android) apply false
    alias(libs.plugins.ksp) apply false
}

tasks.register<Delete>("clean") {
    delete(rootProject.layout.buildDirectory)
}
```

#### 1.5.2. File Quản Lý Phiên Bản Thư Viện (`gradle/libs.versions.toml`)
```toml
[versions]
# --- Core & Compose Plugins ---
agp = "9.0.1"
kotlin = "2.0.21"
ksp = "2.0.21-1.0.27"
composeBom = "2024.09.00"

# --- AndroidX & UI ---
coreKtx = "1.13.1"
lifecycleRuntimeKtx = "2.8.2"
activityCompose = "1.9.0"
navigationCompose = "2.8.0"
materialIcons = "1.6.8"
appcompat = "1.7.0"
constraintlayout = "2.1.4"
cardview = "1.0.0"
material = "1.12.0"

# --- Architecture & Local Storage ---
hilt = "2.58"
hiltNavigation = "1.2.0"
room = "2.8.5"
datastore = "1.1.1"

# --- Async & Image & Animations ---
coroutines = "1.8.1"
coil = "2.6.0"
lottie = "6.4.0"

# --- Network & Serialization (Retrofit, Moshi, OkHttp) ---
retrofit = "2.11.0"
moshi = "1.15.2"
okhttp = "4.12.0"

# --- POS Hardware & Barcode Scanning (CameraX, ML Kit) ---
camerax = "1.3.4"
mlkitBarcode = "17.2.0"

# --- Testing ---
junit = "4.13.2"
junitVersion = "1.2.1"
testRunner = "1.6.2"
mockk = "1.13.11"
turbine = "1.1.0"

[libraries]
# --- Core & UI ---
androidx-core-ktx = { group = "androidx.core", name = "core-ktx", version.ref = "coreKtx" }
androidx-appcompat = { group = "androidx.appcompat", name = "appcompat", version.ref = "appcompat" }
androidx-cardview = { group = "androidx.cardview", name = "cardview", version.ref = "cardview" }
androidx-constraintlayout = { group = "androidx.constraintlayout", name = "constraintlayout", version.ref = "constraintlayout" }
material = { group = "com.google.android.material", name = "material", version.ref = "material" }
androidx-lifecycle-runtime-ktx = { group = "androidx.lifecycle", name = "lifecycle-runtime-ktx", version.ref = "lifecycleRuntimeKtx" }
androidx-lifecycle-viewmodel-compose = { group = "androidx.lifecycle", name = "lifecycle-viewmodel-compose", version.ref = "lifecycleRuntimeKtx" }
androidx-lifecycle-runtime-compose = { group = "androidx.lifecycle", name = "lifecycle-runtime-compose", version.ref = "lifecycleRuntimeKtx" }
androidx-lifecycle-process = { group = "androidx.lifecycle", name = "lifecycle-process", version.ref = "lifecycleRuntimeKtx" }

# --- Jetpack Compose ---
androidx-activity-compose = { group = "androidx.activity", name = "activity-compose", version.ref = "activityCompose" }
androidx-compose-bom = { group = "androidx.compose", name = "compose-bom", version.ref = "composeBom" }
androidx-compose-ui = { group = "androidx.compose.ui", name = "ui" }
androidx-compose-ui-graphics = { group = "androidx.compose.ui", name = "ui-graphics" }
androidx-compose-ui-tooling = { group = "androidx.compose.ui", name = "ui-tooling" }
androidx-compose-ui-tooling-preview = { group = "androidx.compose.ui", name = "ui-tooling-preview" }
androidx-compose-material3 = { group = "androidx.compose.material3", name = "material3" }
androidx-compose-material-icons-extended = { group = "androidx.compose.material", name = "material-icons-extended", version.ref = "materialIcons" }
androidx-navigation-compose = { group = "androidx.navigation", name = "navigation-compose", version.ref = "navigationCompose" }

# --- Coroutines ---
kotlinx-coroutines-core = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-core", version.ref = "coroutines" }
kotlinx-coroutines-android = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-android", version.ref = "coroutines" }

# --- Dependency Injection (Hilt) ---
hilt-android = { group = "com.google.dagger", name = "hilt-android", version.ref = "hilt" }
hilt-compiler = { group = "com.google.dagger", name = "hilt-compiler", version.ref = "hilt" }
androidx-hilt-navigation-compose = { group = "androidx.hilt", name = "hilt-navigation-compose", version.ref = "hiltNavigation" }

# --- Database & Preferences ---
room-runtime = { group = "androidx.room", name = "room-runtime", version.ref = "room" }
room-ktx = { group = "androidx.room", name = "room-ktx", version.ref = "room" }
room-compiler = { group = "androidx.room", name = "room-compiler", version.ref = "room" }
room-testing = { group = "androidx.room", name = "room-testing", version.ref = "room" }
datastore-preferences = { group = "androidx.datastore", name = "datastore-preferences", version.ref = "datastore" }

# --- Network & Serialization (Retrofit, Moshi, OkHttp) ---
retrofit = { group = "com.squareup.retrofit2", name = "retrofit", version.ref = "retrofit" }
retrofit-converter-moshi = { group = "com.squareup.retrofit2", name = "converter-moshi", version.ref = "retrofit" }
moshi = { group = "com.squareup.moshi", name = "moshi", version.ref = "moshi" }
moshi-kotlin = { group = "com.squareup.moshi", name = "moshi-kotlin", version.ref = "moshi" }
moshi-kotlin-codegen = { group = "com.squareup.moshi", name = "moshi-kotlin-codegen", version.ref = "moshi" }
okhttp = { group = "com.squareup.okhttp3", name = "okhttp", version.ref = "okhttp" }
okhttp-logging-interceptor = { group = "com.squareup.okhttp3", name = "logging-interceptor", version.ref = "okhttp" }

# --- POS Hardware & Barcode Scanning (CameraX, ML Kit) ---
camera-core = { group = "androidx.camera", name = "camera-core", version.ref = "camerax" }
camera-camera2 = { group = "androidx.camera", name = "camera-camera2", version.ref = "camerax" }
camera-lifecycle = { group = "androidx.camera", name = "camera-lifecycle", version.ref = "camerax" }
camera-view = { group = "androidx.camera", name = "camera-view", version.ref = "camerax" }
mlkit-barcode-scanning = { group = "com.google.mlkit", name = "barcode-scanning", version.ref = "mlkitBarcode" }

# --- Utilities (Images, Animations) ---
coil-compose = { group = "io.coil-kt", name = "coil-compose", version.ref = "coil" }
lottie-compose = { group = "com.airbnb.android", name = "lottie-compose", version.ref = "lottie" }

# --- Testing ---
junit = { group = "junit", name = "junit", version.ref = "junit" }
mockk = { group = "io.mockk", name = "mockk", version.ref = "mockk" }
turbine = { group = "app.cash.turbine", name = "turbine", version.ref = "turbine" }
kotlinx-coroutines-test = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-test", version.ref = "coroutines" }
androidx-test-runner = { group = "androidx.test", name = "runner", version.ref = "testRunner" }
androidx-test-ext-junit = { group = "androidx.test.ext", name = "junit", version.ref = "junitVersion" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
kotlin-android = { id = "org.jetbrains.kotlin.android", version.ref = "kotlin" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
hilt-android = { id = "com.google.dagger.hilt.android", version.ref = "hilt" }
ksp = { id = "com.google.devtools.ksp", version.ref = "ksp" }
```

#### 1.5.3. Module `app/build.gradle.kts` Chuẩn
```kotlin
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.pos.tax.reconciliation"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.pos.tax.reconciliation"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            buildConfigField("String", "BASE_URL", "\"https://api.pos-tax.vn/api/v1/\"")
        }
        debug {
            isMinifyEnabled = false
            buildConfigField("String", "BASE_URL", "\"http://10.0.2.2:8000/api/v1/\"")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
            freeCompilerArgs.addAll(
                "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
                "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi"
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    // --- 1. CORE & ANDROIDX ---
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.cardview)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.material)
    implementation(libs.androidx.lifecycle.process)

    // --- 2. COMPOSE UI & NAVIGATION ---
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // --- 3. LIFECYCLE & COROUTINES ---
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    // --- 4. DEPENDENCY INJECTION (HILT) ---
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    // --- 5. LOCAL DATABASE & PREFERENCES (ROOM, DATASTORE) ---
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    androidTestImplementation(libs.room.testing)
    implementation(libs.datastore.preferences)

    // --- 6. NETWORK & REST API (RETROFIT, MOSHI, OKHTTP) ---
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.moshi)
    implementation(libs.moshi)
    implementation(libs.moshi.kotlin)
    ksp(libs.moshi.kotlin.codegen)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging.interceptor)

    // --- 7. POS HARDWARE & BARCODE SCANNING (CAMERAX, ML KIT) ---
    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.mlkit.barcode.scanning)

    // --- 8. UTILITIES (COIL, LOTTIE) ---
    implementation(libs.coil.compose)
    implementation(libs.lottie.compose)

    // --- 9. TESTING ---
    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.turbine)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
```

---

## 2. QUY TẮC BẤT DI BẤT DỊCH CỦA FRONTEND AGENT (ARCHITECTURAL INVARIANTS)

1. **Quy tắc Quản lý Sản phẩm (Không cho nhập tồn kho trực tiếp)**:
   * Tại màn hình **Quản lý danh mục sản phẩm**: Ô nhập `Số lượng tồn kho` (`stockQuantity`) **BẮT BUỘC BỊ KHÓA (Disabled, Read-Only, mặc định hiển thị bằng 0)** khi tạo mới.
   * Giải thích cho người dùng bằng Tooltip / Help Text: *"Tồn kho chỉ tăng khi lập Phiếu nhập hàng hoặc Phiếu kiểm kê kho"*.
   * Tại màn hình **Phiếu nhập kho**: Phải cung cấp modal *"Thêm nhanh sản phẩm"* để người dùng tạo tức thời nếu hàng về chưa có trong hệ thống.
2. **Quy tắc Bán hàng POS (Tuyệt đối không cho khách nợ)**:
   * Mọi giao dịch POS bắt buộc phải thanh toán đủ 100%: $\text{paidAmount} \ge \text{totalAmount}$.
   * **Nghiêm cấm** hiển thị nút "Ghi nợ", "Cho nợ", hoặc cho phép `remainAmount > 0` đối với khách lẻ.
   * Nếu mặt hàng có `trackWarranty == true`: Trước khi thêm vào giỏ hàng, ứng dụng **bắt buộc hiển thị Dialog** yêu cầu quét hoặc nhập mã Serial/IMEI. Không cho phép để trống trường này.
3. **Quy tắc Phân quyền Role trên UI (Role-Based Visibility)**:
   * Hệ thống chỉ có 3 Role: `ADMIN`, `MANAGER`, `STAFF`.
   * Khi tài khoản đăng nhập có `role == "STAFF"`:
      * **ẨN HOÀN TOÀN** các mục menu: *Đối soát ngân hàng*, *Báo cáo doanh thu & dòng tiền*, *Kê khai thuế*, *Quản lý nhân viên*, *Sổ nợ NCC*, *Trợ lý AI*.
      * Nhân viên `STAFF` chỉ thấy: *Bán hàng (POS)*, *Tra cứu bảo hành*, *Xem danh mục sản phẩm*.
4. **Quy tắc Xử lý Lỗi & Mạng (Network & Result Pattern)**:
   * Mọi Repository và UseCase BẮT BUỘC trả về `AppResult<T>` (`Success`, `Failure`, `NetworkError`).
   * **Tuyệt đối không để văng Unhandled Exception** lên tầng Composable. Mọi thông báo lỗi phải thể hiện qua Snackbar, Toast hoặc Error State trên UI.
5. **Quy tắc Chuỗi Văn Bản (Zero Hardcoded Strings)**:
   * 100% nhãn tiếng Việt phải nằm trong `res/values/strings.xml`. Đặt tiền tố rõ ràng theo từng màn hình (ví dụ: `pos_checkout_btn`, `recon_matched_badge`).

---

## 3. KIẾN TRÚC MÃ NGUỒN & CÂY THƯ MỤC CHUẨN

Hệ thống tuân thủ nghiêm ngặt **Clean Architecture** kết hợp luồng dữ liệu một chiều **UDF (Unidirectional Data Flow)**:

```
[UI Component (Compose)]
      ▲              │
(UiState)       (UiAction / Intent)
      │              ▼
[ViewModel (StateFlow)]
      │
 (Executes)
      ▼
[Domain UseCase]
      │
 (Calls)
      ▼
[Repository Interface]
      ▲
 (Implements)
      │
[Data Layer: Local (Room/DataStore) + Remote (Retrofit)]
```

### Cấu trúc Package Chuẩn Hóa Toàn Diện
> [!NOTE]
> Do phía Backend hiện tại đang trong quá trình phát triển và có thể sẽ điều chỉnh các API, phía Frontend chỉ cố định **khung cấu trúc các Package nghiệp vụ cốt lõi** dưới đây. Không liệt kê cứng toàn bộ các lớp con bên trong; các lớp DTO, Entity, Repository, UseCase sẽ được bổ sung linh hoạt và chuẩn hóa theo từng prompt tính năng cụ thể.

```text
android/app/src/main/java/com/pos/tax/reconciliation/
├── core/                                # Tiện ích và hạ tầng dùng chung toàn ứng dụng
│   ├── common/                          # Custom UI Composables dùng chung (AppButton, AppTextField, Dialogs, LoadingShimmer)
│   ├── di/                              # Dagger Hilt Dependency Injection Modules (Network, Database, Hardware, Repository)
│   ├── network/                         # Cấu hình mạng hạ tầng, AuthInterceptor, NetworkConnectivityObserver
│   ├── result/                          # Quy chuẩn Result Pattern (AppResult<T>, AppError, BaseApiResponse<T>)
│   └── hardware/                        # Module ngoại vi giao tiếp phần cứng POS
│       ├── camera/                      # CameraX Preview & ML Kit Barcode Analyzer (Quét mã qua Camera)
│       ├── scanner/                     # Lắng nghe máy quét mã vạch phần cứng (USB OTG / Bluetooth HID)
│       └── printer/                     # Giao thức in hóa đơn nhiệt ESC/POS (58mm / 80mm qua Bluetooth / USB)
├── data/                                # Tầng Dữ Liệu (Data Layer)
│   ├── local/                           # Lưu trữ cục bộ
│   │   ├── datastore/                   # Jetpack DataStore Preferences (Tokens, Session, AppConfig)
│   │   └── room/                        # Room Database (Entities, DAOs, Database, Migrations)
│   ├── remote/                          # Giao tiếp API từ xa (Moshi DTOs, Retrofit API Services)
│   └── repository/                      # Triển khai các Repository (Data Repository Implementations)
├── domain/                              # Tầng Nghiệp Vụ Cốt Lõi (Domain Layer - Pure Kotlin)
│   ├── model/                           # Domain Models thuần túy của ứng dụng
│   ├── repository/                      # Interface của các Repository (Repository Contracts)
│   └── usecase/                         # Các UseCase độc lập cho từng luồng nghiệp vụ
└── ui/                                  # Tầng Giao Diện Người Dùng (Presentation Layer - 100% Jetpack Compose)
    ├── theme/                           # Cấu hình Material Design 3 (Color, Typography, Shape, Theme)
    ├── navigation/                      # Cấu hình Điều hướng (AppNavGraph, Screen Destinations, BottomBar)
    └── feature/                         # Các phân hệ tính năng người dùng
        ├── auth/                        # Phân hệ Xác thực & Đăng nhập
        ├── pos/                         # Phân hệ Bán hàng POS & Giỏ hàng & Thanh toán
        ├── warranty/                    # Phân hệ Tra cứu & Tiếp nhận bảo hành
        ├── products/                    # Phân hệ Quản lý danh mục sản phẩm (Tồn kho = 0)
        ├── imports/                     # Phân hệ Lập phiếu nhập kho & Nợ Nhà cung cấp
        ├── supplier_debts/              # Phân hệ Quản lý sổ nợ NCC & Phiếu trả nợ
        ├── reconciliation/              # Phân hệ Đối soát dòng tiền ngân hàng vs Hóa đơn
        ├── reports/                     # Phân hệ Báo cáo doanh thu & Dòng tiền thực nhận
        ├── tax/                         # Phân hệ Bảng kê thuế Thông tư 40 & Thông tư 88
        └── ai_chat/                     # Phân hệ Trợ lý ảo AI thông minh
```

> [!IMPORTANT]
> **Quy tắc tổ chức mỗi màn hình tại `ui/feature/[feature_name]/`**:
> Mỗi màn hình tính năng BẮT BUỘC quản lý tách bạch thành 4 thành phần chuẩn hóa:
> 1. **Screen (`[Feature]Screen.kt`)**: Gồm Stateful Screen (thu thập state, bắt effect, điều hướng) và Stateless Content (nhận state, phát event lambda).
> 2. **UiState (`[Feature]UiState.kt`)**: Data class chứa trạng thái bất biến duy nhất của màn hình.
> 3. **UiEvent (`[Feature]UiEvent.kt`)**: Sealed interface biểu diễn toàn bộ tương tác/intent từ người dùng.
> 4. **UiEffect (`[Feature]UiEffect.kt`)**: Sealed interface biểu diễn các tác vụ phụ một lần (Single/One-off Side Effect: Toast, Snackbar, Navigation, Print).

---

## 4. TRIỂN KHAI CHI TIẾT CÁC HILT MODULES (DI)

### 4.1. NetworkModule.kt
```kotlin
package com.pos.tax.reconciliation.core.di

import android.content.Context
import com.pos.tax.reconciliation.BuildConfig
import com.pos.tax.reconciliation.core.network.AuthInterceptor
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.data.remote.service.*
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideMoshi(): Moshi {
        return Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    @Provides
    @Singleton
    fun provideAuthInterceptor(tokenManager: TokenManager): AuthInterceptor {
        return AuthInterceptor(tokenManager)
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(authInterceptor: AuthInterceptor): OkHttpClient {
        val loggingInterceptor = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BODY
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }

        return OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .addInterceptor(loggingInterceptor)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(okHttpClient: OkHttpClient, moshi: Moshi): Retrofit {
        return Retrofit.Builder()
            .baseUrl(BuildConfig.BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
    }

    // Ghi chú: Các ApiService cụ thể của từng phân hệ (Auth, POS, Inventory, Reconciliation,...)
    // sẽ được khai báo và provide bổ sung tại đây khi triển khai chi tiết từng tính năng theo prompt riêng.
}
```

### 4.2. DatabaseModule.kt
```kotlin
package com.pos.tax.reconciliation.core.di

import android.content.Context
import androidx.room.Room
import com.pos.tax.reconciliation.data.local.room.PosAppDatabase
import com.pos.tax.reconciliation.data.local.room.dao.DraftOrderDao
import com.pos.tax.reconciliation.data.local.room.dao.ProductCacheDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): PosAppDatabase {
        return Room.databaseBuilder(
            context,
            PosAppDatabase::class.java,
            "pos_tax_reconciliation.db"
        )
        .addMigrations(PosAppDatabase.MIGRATION_1_2)
        .fallbackToDestructiveMigrationOnDowngrade()
        .build()
    }

    @Provides
    fun provideProductCacheDao(database: PosAppDatabase): ProductCacheDao =
        database.productCacheDao()

    @Provides
    fun provideDraftOrderDao(database: PosAppDatabase): DraftOrderDao =
        database.draftOrderDao()
}
```

### 4.3. HardwareModule.kt
```kotlin
package com.pos.tax.reconciliation.core.di

import android.content.Context
import com.pos.tax.reconciliation.core.hardware.printer.EscPosPrinter
import com.pos.tax.reconciliation.core.hardware.scanner.HardwareBarcodeHandler
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object HardwareModule {

    @Provides
    @Singleton
    fun provideEscPosPrinter(@ApplicationContext context: Context): EscPosPrinter {
        return EscPosPrinter(context)
    }

    @Provides
    @Singleton
    fun provideHardwareBarcodeHandler(): HardwareBarcodeHandler {
        return HardwareBarcodeHandler()
    }
}
```

---

## 5. LOCAL DATABASE (ROOM) & OFFLINE CACHE

### 5.1. Entities Cốt Lõi
```kotlin
package com.pos.tax.reconciliation.data.local.room.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "product_cache",
    indices = [
        Index(value = ["barcode"], unique = false),
        Index(value = ["productCode"], unique = true)
    ]
)
data class ProductCacheEntity(
    @PrimaryKey
    val productId: String,
    val storeId: String,
    val productCode: String,
    val barcode: String?,
    val name: String,
    val categoryId: String?,
    val costPrice: Long,
    val sellingPrice: Long,
    val stockQuantity: Int, // Hiển thị số lượng khả dụng đã đồng bộ từ server
    val trackWarranty: Boolean,
    val warrantyMonths: Int,
    val imageUrl: String?,
    val isActive: Boolean,
    val lastSyncedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "draft_orders")
data class DraftOrderEntity(
    @PrimaryKey
    val draftOrderId: String,
    val storeId: String,
    val createdByUserId: String,
    val totalAmount: Long,
    val discountAmount: Long,
    val paymentAmount: Long,
    val paymentMethod: String, // CASH, VIETQR, CARD, SPLIT
    val note: String?,
    val isSynced: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "draft_order_items",
    foreignKeys = [
        ForeignKey(
            entity = DraftOrderEntity::class,
            parentColumns = ["draftOrderId"],
            childColumns = ["draftOrderId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["draftOrderId"])]
)
data class DraftOrderItemEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val draftOrderId: String,
    val productId: String,
    val productName: String,
    val quantity: Int,
    val unitPrice: Long,
    val serialNumbers: String? // Chuỗi JSON mảng số Serial/IMEI nếu có bảo hành
)
```

### 5.2. DAOs & Database Class
```kotlin
package com.pos.tax.reconciliation.data.local.room.dao

import androidx.room.*
import com.pos.tax.reconciliation.data.local.room.entity.DraftOrderEntity
import com.pos.tax.reconciliation.data.local.room.entity.DraftOrderItemEntity
import com.pos.tax.reconciliation.data.local.room.entity.ProductCacheEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ProductCacheDao {
    @Query("SELECT * FROM product_cache WHERE isActive = 1 ORDER BY name ASC")
    fun getAllActiveProducts(): Flow<List<ProductCacheEntity>>

    @Query("SELECT * FROM product_cache WHERE barcode = :barcode LIMIT 1")
    suspend fun getProductByBarcode(barcode: String): ProductCacheEntity?

    @Query("SELECT * FROM product_cache WHERE name LIKE '%' || :query || '%' OR productCode LIKE '%' || :query || '%'")
    suspend fun searchProducts(query: String): List<ProductCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProducts(products: List<ProductCacheEntity>)

    @Query("DELETE FROM product_cache")
    suspend fun clearProductCache()
}

@Dao
interface DraftOrderDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDraftOrder(order: DraftOrderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDraftOrderItems(items: List<DraftOrderItemEntity>)

    @Transaction
    suspend fun saveCompleteDraftOrder(order: DraftOrderEntity, items: List<DraftOrderItemEntity>) {
        insertDraftOrder(order)
        insertDraftOrderItems(items)
    }

    @Query("SELECT * FROM draft_orders WHERE isSynced = 0 ORDER BY createdAt ASC")
    suspend fun getUnsyncedOrders(): List<DraftOrderEntity>

    @Query("SELECT * FROM draft_order_items WHERE draftOrderId = :draftOrderId")
    suspend fun getItemsForDraftOrder(draftOrderId: String): List<DraftOrderItemEntity>

    @Query("UPDATE draft_orders SET isSynced = 1 WHERE draftOrderId = :draftOrderId")
    suspend fun markOrderAsSynced(draftOrderId: String)

    @Query("DELETE FROM draft_orders WHERE isSynced = 1")
    suspend fun deleteSyncedOrders()
}
```

```kotlin
package com.pos.tax.reconciliation.data.local.room

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.pos.tax.reconciliation.data.local.room.dao.DraftOrderDao
import com.pos.tax.reconciliation.data.local.room.dao.ProductCacheDao
import com.pos.tax.reconciliation.data.local.room.entity.DraftOrderEntity
import com.pos.tax.reconciliation.data.local.room.entity.DraftOrderItemEntity
import com.pos.tax.reconciliation.data.local.room.entity.ProductCacheEntity

@Database(
    entities = [
        ProductCacheEntity::class,
        DraftOrderEntity::class,
        DraftOrderItemEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class PosAppDatabase : RoomDatabase() {
    abstract fun productCacheDao(): ProductCacheDao
    abstract fun draftOrderDao(): DraftOrderDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Thêm cột trackWarranty và warrantyMonths nếu nâng cấp DB
                db.execSQL("ALTER TABLE product_cache ADD COLUMN trackWarranty INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE product_cache ADD COLUMN warrantyMonths INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
```

---

## 6. NETWORK DATA CONTRACTS & RETROFIT SERVICES

### 6.1. Result Pattern (`AppResult<T>`)
```kotlin
package com.pos.tax.reconciliation.core.result

sealed interface AppResult<out T> {
    data class Success<out T>(val data: T) : AppResult<T>
    data class Failure(val error: AppError) : AppResult<Nothing>
    data object Loading : AppResult<Nothing>
}

sealed class AppError(open val message: String) {
    data class HttpError(val code: Int, override val message: String) : AppError(message)
    data class NetworkError(override val message: String = "Không có kết nối mạng. Đã chuyển sang chế độ Offline.") : AppError(message)
    data class BusinessError(val errorCode: String, override val message: String) : AppError(message)
    data class UnknownError(val throwable: Throwable) : AppError(throwable.localizedMessage ?: "Đã xảy ra lỗi không xác định")
}

inline fun <T> AppResult<T>.onSuccess(action: (value: T) -> Unit): AppResult<T> {
    if (this is AppResult.Success) action(data)
    return this
}

inline fun <T> AppResult<T>.onFailure(action: (error: AppError) -> Unit): AppResult<T> {
    if (this is AppResult.Failure) action(error)
    return this
}
```

### 6.2. Hợp Đồng Dữ Liệu Chung (Generic Base Models)
```kotlin
package com.pos.tax.reconciliation.core.result

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/**
 * Cấu trúc Response chuẩn hóa từ máy chủ Backend
 */
@JsonClass(generateAdapter = true)
data class BaseApiResponse<T>(
    @Json(name = "success") val success: Boolean = true,
    @Json(name = "code") val code: Int = 200,
    @Json(name = "message") val message: String = "",
    @Json(name = "data") val data: T? = null,
    @Json(name = "timestamp") val timestamp: Long = System.currentTimeMillis()
)

/**
 * Cấu trúc phân trang chuẩn hóa cho mọi danh sách
 */
@JsonClass(generateAdapter = true)
data class PagedResponse<T>(
    @Json(name = "items") val items: List<T> = emptyList(),
    @Json(name = "page") val page: Int = 1,
    @Json(name = "page_size") val pageSize: Int = 20,
    @Json(name = "total_items") val totalItems: Long = 0,
    @Json(name = "total_pages") val totalPages: Int = 0
)
```

### 6.3. Mẫu Chuẩn Triển Khai Retrofit Service & Safe API Call (Template Mẫu)
> [!NOTE]
> Do Backend hiện tại chưa code xong các API cụ thể, tài liệu **không liệt kê các endpoint cứng** tại đây. Khi triển khai từng tính năng cụ thể qua prompt riêng, AI Agent BẮT BUỘC tuân thủ đúng template mẫu chuẩn hóa sau:

```kotlin
package com.pos.tax.reconciliation.core.network

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import retrofit2.Response
import java.io.IOException

/**
 * Helper hàm dùng chung để bọc an toàn mọi lời gọi mạng Retrofit sang AppResult<T>
 */
suspend fun <T> safeApiCall(apiCall: suspend () -> Response<T>): AppResult<T> {
    return try {
        val response = apiCall()
        val body = response.body()
        if (response.isSuccessful && body != null) {
            AppResult.Success(body)
        } else {
            val errorMsg = response.errorBody()?.string() ?: response.message()
            AppResult.Failure(AppError.HttpError(response.code(), errorMsg))
        }
    } catch (e: IOException) {
        AppResult.Failure(AppError.NetworkError("Lỗi kết nối mạng: ${e.localizedMessage}"))
    } catch (e: Exception) {
        AppResult.Failure(AppError.UnknownError(e))
    }
}
```

```kotlin
// Ví dụ: Template mẫu khai báo Service cho bất kỳ tính năng nào khi có prompt:
// interface ExampleFeatureApiService {
//     @GET("features")
//     suspend fun getItems(): Response<BaseApiResponse<List<ExampleDto>>>
// }
```

---

## 7. ĐIỀU KHIỂN PHẦN CỨNG POS & QUÉT MÃ VẠCH

### 7.1. Trình Phân Tích Mã Vạch Siêu Tốc (CameraX + ML Kit)
```kotlin
package com.pos.tax.reconciliation.core.hardware.camera

import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.atomic.AtomicBoolean

class BarcodeAnalyzer(
    private val onBarcodeDetected: (String) -> Unit
) : ImageAnalysis.Analyzer {

    private val options = BarcodeScannerOptions.Builder()
        .setBarcodeFormats(
            Barcode.FORMAT_EAN_13,
            Barcode.FORMAT_EAN_8,
            Barcode.FORMAT_CODE_128,
            Barcode.FORMAT_QR_CODE,
            Barcode.FORMAT_UPC_A
        )
        .build()

    private val scanner = BarcodeScanning.getClient(options)
    private val isThrottled = AtomicBoolean(false)
    private var lastScanTimestamp = 0L

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        val currentTime = System.currentTimeMillis()

        // Debounce: Chống bắn liên tục, tạm dừng 1000ms sau mỗi lần quét thành công
        if (mediaImage != null && (currentTime - lastScanTimestamp >= 1000L)) {
            val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)

            scanner.process(image)
                .addOnSuccessListener { barcodes ->
                    for (barcode in barcodes) {
                        barcode.rawValue?.let { rawValue ->
                            lastScanTimestamp = currentTime
                            onBarcodeDetected(rawValue.trim())
                            return@addOnSuccessListener
                        }
                    }
                }
                .addOnFailureListener {
                    // Log scanner error
                }
                .addOnCompleteListener {
                    imageProxy.close()
                }
        } else {
            imageProxy.close()
        }
    }
}
```

### 7.2. Lắng Nghe Sự Kiện Bàn Phím từ Máy Quét Mã Vạch Phần Cứng
```kotlin
package com.pos.tax.reconciliation.core.hardware.scanner

import android.view.KeyEvent

/**
 * Xử lý máy quét mã vạch gắn ngoài (qua cổng USB OTG hoặc Bluetooth HID).
 * Máy quét phần cứng hoạt động như bàn phím gõ nhanh các ký tự và kết thúc bằng phím ENTER.
 */
class HardwareBarcodeHandler {

    private val barcodeBuffer = StringBuilder()
    private var lastKeyTimestamp = 0L

    fun onKeyEvent(event: KeyEvent, onBarcodeScanned: (String) -> Unit): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return false

        val currentTime = System.currentTimeMillis()
        // Nếu khoảng cách giữa 2 phím > 100ms, coi như người dùng gõ tay thông thường, reset buffer
        if (currentTime - lastKeyTimestamp > 100L && barcodeBuffer.isNotEmpty()) {
            barcodeBuffer.clear()
        }
        lastKeyTimestamp = currentTime

        if (event.keyCode == KeyEvent.KEYCODE_ENTER) {
            if (barcodeBuffer.isNotEmpty()) {
                val barcode = barcodeBuffer.toString().trim()
                barcodeBuffer.clear()
                onBarcodeScanned(barcode)
                return true
            }
        } else {
            val unicodeChar = event.unicodeChar
            if (unicodeChar > 0) {
                barcodeBuffer.append(unicodeChar.toChar())
                return true
            }
        }
        return false
    }
}
```

### 7.3. Định Dạng In Hóa Đơn Nhiệt ESC/POS (Thermal Printing)
```kotlin
package com.pos.tax.reconciliation.core.hardware.printer

import android.content.Context
import java.io.ByteArrayOutputStream
import java.text.DecimalFormat

class ThermalReceiptBuilder(private val is80mm: Boolean = true) {

    private val stream = ByteArrayOutputStream()
    private val formatter = DecimalFormat("#,###")

    // Các lệnh ESC/POS chuẩn
    private val ESC: Byte = 0x1B
    private val GS: Byte = 0x1D
    private val CMD_INIT = byteArrayOf(ESC, '@'.code.toByte())
    private val CMD_ALIGN_LEFT = byteArrayOf(ESC, 'a'.code.toByte(), 0)
    private val CMD_ALIGN_CENTER = byteArrayOf(ESC, 'a'.code.toByte(), 1)
    private val CMD_ALIGN_RIGHT = byteArrayOf(ESC, 'a'.code.toByte(), 2)
    private val CMD_BOLD_ON = byteArrayOf(ESC, 'E'.code.toByte(), 1)
    private val CMD_BOLD_OFF = byteArrayOf(ESC, 'E'.code.toByte(), 0)
    private val CMD_FEED_CUT = byteArrayOf(GS, 'V'.code.toByte(), 66, 3)

    fun initialize(): ThermalReceiptBuilder {
        stream.write(CMD_INIT)
        return this
    }

    fun addHeader(storeName: String, address: String, phone: String): ThermalReceiptBuilder {
        stream.write(CMD_ALIGN_CENTER)
        stream.write(CMD_BOLD_ON)
        stream.write("${storeName.uppercase()}\n".toByteArray(Charsets.UTF_8))
        stream.write(CMD_BOLD_OFF)
        stream.write("Đ/c: $address\n".toByteArray(Charsets.UTF_8))
        stream.write("Hotline: $phone\n".toByteArray(Charsets.UTF_8))
        stream.write("--------------------------------\n".toByteArray(Charsets.UTF_8))
        return this
    }

    fun addInvoiceTitle(invoiceCode: String, dateStr: String): ThermalReceiptBuilder {
        stream.write(CMD_ALIGN_CENTER)
        stream.write(CMD_BOLD_ON)
        stream.write("HÓA ĐƠN BÁN HÀNG\n".toByteArray(Charsets.UTF_8))
        stream.write(CMD_BOLD_OFF)
        stream.write("Số: $invoiceCode | Ngày: $dateStr\n".toByteArray(Charsets.UTF_8))
        stream.write("--------------------------------\n".toByteArray(Charsets.UTF_8))
        return this
    }

    fun addLineItem(name: String, quantity: Int, price: Long, serial: String? = null): ThermalReceiptBuilder {
        stream.write(CMD_ALIGN_LEFT)
        stream.write("$name\n".toByteArray(Charsets.UTF_8))
        if (!serial.isNullOrBlank()) {
            stream.write("  S/N: $serial\n".toByteArray(Charsets.UTF_8))
        }
        val subtotal = quantity * price
        val line = "  $quantity x ${formatter.format(price)} = ${formatter.format(subtotal)} đ\n"
        stream.write(line.toByteArray(Charsets.UTF_8))
        return this
    }

    fun addTotal(total: Long, discount: Long, paymentMethod: String): ThermalReceiptBuilder {
        stream.write("--------------------------------\n".toByteArray(Charsets.UTF_8))
        stream.write(CMD_ALIGN_RIGHT)
        if (discount > 0) {
            stream.write("Giảm giá: -${formatter.format(discount)} đ\n".toByteArray(Charsets.UTF_8))
        }
        stream.write(CMD_BOLD_ON)
        stream.write("TỔNG THANH TOÁN: ${formatter.format(total - discount)} đ\n".toByteArray(Charsets.UTF_8))
        stream.write(CMD_BOLD_OFF)
        stream.write("Hình thức: $paymentMethod\n".toByteArray(Charsets.UTF_8))
        return this
    }

    fun addFooter(): ThermalReceiptBuilder {
        stream.write(CMD_ALIGN_CENTER)
        stream.write("\nCảm ơn quý khách & Hẹn gặp lại!\n".toByteArray(Charsets.UTF_8))
        stream.write("Hóa đơn khởi tạo từ hệ thống POS chuẩn thuế\n\n\n".toByteArray(Charsets.UTF_8))
        stream.write(CMD_FEED_CUT)
        return this
    }

    fun build(): ByteArray = stream.toByteArray()
}
```

---

## 8. TIÊU CHUẨN GIAO DIỆN JETPACK COMPOSE (UI/UX PATTERNS)

### 8.1. Quy Chuẩn Quản Lý 4 Lớp Cho Mỗi Màn Hình (Screen, UiState, UiEvent, UiEffect)
Mọi màn hình tính năng tại tầng Presentation (`ui/feature/[feature_name]/`) BẮT BUỘC phải tổ chức thành **4 lớp thành phần chuẩn hóa** theo kiến trúc Unidirectional Data Flow (MVI/UDF):

```
       ┌────────────────────────────────────────────────────────┐
       │                       ViewModel                        │
       │                                                        │
       │   fun onEvent(event: UiEvent)                          │
       │         │                                              │
       │         ▼                                              │
       │   val uiState: StateFlow<UiState>                      │
       │   val uiEffect: Flow<UiEffect> = _channel.asFlow()     │
       └───────────┬──────────────────────────────▲─────────────┘
          State    │                              │  Side Effects
        (Render)   ▼                              │  (1-off Event)
       ┌────────────────────────┐        ┌────────┴─────────────┐
       │   PosCheckoutContent   │        │  PosCheckoutScreen   │
       │   (Stateless UI)       │        │  (Stateful Host)     │
       │                        │        │                      │
       │   onEvent: (UiEvent)->Unit ────►│  LaunchedEffect:     │
       │                        │ User   │  xử lý Navigation,   │
       │                        │ Action │  Snackbar, Toast     │
       └────────────────────────┘        └──────────────────────┘
```

#### 1. Lớp UiState (`[Feature]UiState.kt`)
Là một `data class` bất biến (Immutable), đóng vai trò là Nguồn Chân Lý Duy Nhất (Single Source of Truth) đại diện cho toàn bộ trạng thái hiển thị của màn hình:
```kotlin
package com.pos.tax.reconciliation.ui.feature.pos

import com.pos.tax.reconciliation.domain.model.CartItem
import com.pos.tax.reconciliation.domain.model.Product

data class PosUiState(
    val isLoading: Boolean = false,
    val cartItems: List<CartItem> = emptyList(),
    val totalAmount: Long = 0L,
    val discountAmount: Long = 0L,
    val finalPaymentAmount: Long = 0L,
    val cashGiven: Long = 0L,
    val cashReturnAmount: Long = 0L,
    val isPaymentModalVisible: Boolean = false,
    val isSerialInputDialogVisible: Boolean = false,
    val pendingWarrantyProduct: Product? = null,
    val errorMessage: String? = null
)
```

#### 2. Lớp UiEvent (`[Feature]UiEvent.kt`)
Là một `sealed interface` gom nhóm toàn bộ các hành vi, tương tác (User Intent) mà người dùng có thể thực hiện trên màn hình:
```kotlin
package com.pos.tax.reconciliation.ui.feature.pos

sealed interface PosUiEvent {
    data class OnBarcodeScanned(val barcode: String) : PosUiEvent
    data class OnUpdateQuantity(val productId: String, val delta: Int) : PosUiEvent
    data class OnRemoveItem(val productId: String) : PosUiEvent
    data class OnSerialConfirmed(val serialNumber: String) : PosUiEvent
    data object OnDismissSerialDialog : PosUiEvent
    data object OnOpenPaymentModal : PosUiEvent
    data object OnDismissPaymentModal : PosUiEvent
    data class OnCashGivenChanged(val cash: Long) : PosUiEvent
    data class OnConfirmPayment(val paymentMethod: String) : PosUiEvent
}
```

#### 3. Lớp UiEffect (`[Feature]UiEffect.kt`)
Là một `sealed interface` biểu diễn các tác vụ phụ chỉ kích hoạt một lần duy nhất (Single / One-off Side Effect) như điều hướng màn hình, hiển thị Toast/Snackbar, hoặc lệnh in hóa đơn:
```kotlin
package com.pos.tax.reconciliation.ui.feature.pos

sealed interface PosUiEffect {
    data class NavigateToInvoiceDetail(val invoiceCode: String) : PosUiEffect
    data class ShowToast(val message: String) : PosUiEffect
    data class ShowSnackbar(val message: String) : PosUiEffect
    data class PrintThermalReceipt(val invoiceCode: String) : PosUiEffect
}
```

#### 4. Lớp Screen (`[Feature]Screen.kt`): Stateful Screen & Stateless Content
* **Stateful Host (`PosCheckoutScreen`)**: Thu thập `UiState`, lắng nghe `UiEffect` bằng `LaunchedEffect(Unit)`, xử lý điều hướng sang màn hình khác.
* **Stateless Content (`PosCheckoutContent`)**: Chỉ nhận dữ liệu `UiState` và phát `onEvent: (PosUiEvent) -> Unit`. Tuyệt đối không giữ logic nghiệp vụ, cực kỳ dễ viết `@Preview` và UI Tests.

```kotlin
package com.pos.tax.reconciliation.ui.feature.pos

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.collectLatest

@Composable
fun PosCheckoutScreen(
    viewModel: PosViewModel = hiltViewModel(),
    onNavigateToInvoiceDetail: (String) -> Unit,
    onOpenDrawer: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    // Lắng nghe các Single One-off Effects từ ViewModel
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collectLatest { effect ->
            when (effect) {
                is PosUiEffect.NavigateToInvoiceDetail -> {
                    onNavigateToInvoiceDetail(effect.invoiceCode)
                }
                is PosUiEffect.ShowSnackbar -> {
                    snackbarHostState.showSnackbar(effect.message)
                }
                is PosUiEffect.ShowToast -> {
                    // Hiển thị Toast Android
                }
                is PosUiEffect.PrintThermalReceipt -> {
                    // Kích hoạt máy in nhiệt ESC/POS
                }
            }
        }
    }

    PosCheckoutContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onEvent = viewModel::onEvent,
        onOpenDrawer = onOpenDrawer
    )
}

@Composable
fun PosCheckoutContent(
    uiState: PosUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (PosUiEvent) -> Unit,
    onOpenDrawer: () -> Unit
) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            // PosTopAppBar(onOpenDrawer = onOpenDrawer)
        }
    ) { paddingValues ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Cột Trái: Danh mục sản phẩm & Quét Barcode -> onEvent(PosUiEvent.OnBarcodeScanned(code))
            // Cột Phải: Giỏ hàng chi tiết & Nút Thanh Toán 100% -> onEvent(PosUiEvent.OnOpenPaymentModal)
        }
    }
}
```

### 8.2. Hộp Thoại Bắt Buộc Nhập Serial/IMEI Khi Có Bảo Hành
```kotlin
package com.pos.tax.reconciliation.ui.feature.pos.component

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R

@Composable
fun SerialInputDialog(
    productName: String,
    onDismissRequest: () -> Unit,
    onConfirm: (serialNumber: String) -> Unit,
    onOpenBarcodeScanner: () -> Unit
) {
    var serialText by remember { mutableStateOf("") }
    val isConfirmEnabled by remember { derivedStateOf { serialText.trim().isNotEmpty() } }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = {
            Text(text = stringResource(R.string.pos_warranty_serial_title))
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.pos_warranty_serial_prompt, productName),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedTextField(
                    value = serialText,
                    onValueChange = { serialText = it },
                    label = { Text(stringResource(R.string.pos_serial_imei_label)) },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = onOpenBarcodeScanner) {
                            Icon(
                                imageVector = Icons.Default.QrCodeScanner,
                                contentDescription = stringResource(R.string.pos_scan_serial_hint)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(serialText.trim()) },
                enabled = isConfirmEnabled
            ) {
                Text(text = stringResource(R.string.common_confirm))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismissRequest) {
                Text(text = stringResource(R.string.common_cancel))
            }
        }
    )
}
```

### 8.3. Chuỗi Văn Bản Chuẩn Hóa (`res/values/strings.xml`)
```xml
<resources>
    <!-- Tên ứng dụng -->
    <string name="app_name">POS &amp; Đối Soát Thuế</string>

    <!-- Thao tác dùng chung -->
    <string name="common_confirm">Xác nhận</string>
    <string name="common_cancel">Hủy</string>
    <string name="common_save">Lưu</string>
    <string name="common_search_hint">Tìm theo tên, mã sản phẩm hoặc quét mã...</string>
    <string name="common_offline_notice">Đang ở chế độ ngoại tuyến. Dữ liệu sẽ tự động đồng bộ khi có mạng.</string>

    <!-- Màn hình Đăng nhập -->
    <string name="auth_login_title">Đăng nhập hệ thống POS</string>
    <string name="auth_username_label">Tên đăng nhập hoặc Email</string>
    <string name="auth_password_label">Mật khẩu</string>
    <string name="auth_btn_login">Đăng nhập</string>
    <string name="auth_error_invalid_credentials">Tài khoản hoặc mật khẩu không chính xác</string>

    <!-- Màn hình Bán hàng (POS) -->
    <string name="pos_screen_title">Bán Hàng</string>
    <string name="pos_cart_empty">Giỏ hàng đang trống</string>
    <string name="pos_cart_total_amount">Tổng tiền hàng</string>
    <string name="pos_cart_discount">Giảm giá</string>
    <string name="pos_cart_final_amount">Khách phải trả</string>
    <string name="pos_checkout_button">Thanh toán (%s)</string>
    <string name="pos_warranty_serial_title">Sản phẩm có bảo hành</string>
    <string name="pos_warranty_serial_prompt">Sản phẩm \"%s\" yêu cầu ghi nhận Số Serial/IMEI để phục vụ tra cứu bảo hành.</string>
    <string name="pos_serial_imei_label">Số Serial / IMEI</string>
    <string name="pos_scan_serial_hint">Quét mã Serial trên thân máy</string>

    <!-- Modal Thanh toán (Tuyệt đối không cho nợ) -->
    <string name="pos_payment_modal_title">Thanh toán hóa đơn</string>
    <string name="pos_payment_method_cash">Tiền mặt</string>
    <string name="pos_payment_method_vietqr">Quét mã VietQR</string>
    <string name="pos_payment_method_card">Thẻ ngân hàng</string>
    <string name="pos_cash_given_label">Tiền khách đưa</string>
    <string name="pos_cash_return_label">Tiền thừa trả khách</string>
    <string name="pos_btn_complete_checkout">Hoàn tất thanh toán</string>

    <!-- Màn hình Quản lý Sản phẩm -->
    <string name="product_screen_title">Danh Mục Sản Phẩm</string>
    <string name="product_create_title">Thêm Sản Phẩm Mới</string>
    <string name="product_stock_locked_helper">Tồn kho ban đầu = 0. Tồn kho chỉ tăng khi lập Phiếu nhập hàng.</string>
    <string name="product_barcode_label">Mã vạch (Barcode)</string>
    <string name="product_cost_price_label">Giá vốn</string>
    <string name="product_selling_price_label">Giá bán</string>

    <!-- Màn hình Nhập kho & Nợ NCC -->
    <string name="import_screen_title">Nhập Kho Hàng Hóa</string>
    <string name="import_quick_add_btn">+ Thêm nhanh mặt hàng mới</string>
    <string name="supplier_debt_title">Sổ Nợ Nhà Cung Cấp</string>
    <string name="supplier_debt_remain_label">Còn nợ: %s đ</string>

    <!-- Màn hình Đối soát Ngân hàng -->
    <string name="recon_screen_title">Đối Soát Doanh Thu Ngân Hàng</string>
    <string name="recon_badge_matched">ĐÃ KHỚP</string>
    <string name="recon_badge_discrepancy">LỆCH TIỀN</string>
    <string name="recon_badge_unreconciled">CHƯA KHỚP ĐƠN</string>
    <string name="recon_btn_resolve">Xử lý lệch</string>
    <string name="recon_dialog_resolve_title">Giải trình chênh lệch</string>

    <!-- Trợ lý AI -->
    <string name="ai_screen_title">Trợ Lý Thông Minh Hộ Kinh Doanh</string>
    <string name="ai_chip_today_revenue">Doanh thu hôm nay</string>
    <string name="ai_chip_unmatched_orders">Đơn hàng bị lệch tiền</string>
    <string name="ai_chip_best_sellers">Mặt hàng bán chạy</string>
    <string name="ai_chip_low_stock">Hàng sắp hết tồn kho</string>
    <string name="ai_input_hint">Hỏi trợ lý AI về doanh thu, thuế, kho hàng...</string>
</resources>
```

---

## 9. CHIẾN LƯỢC KIỂM THỬ (TESTING STRATEGY)

### 9.1. Unit Test ViewModel & StateFlow với Turbine & MockK
```kotlin
package com.pos.tax.reconciliation.ui.feature.pos

import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.Product
import com.pos.tax.reconciliation.domain.usecase.pos.ProcessCheckoutUseCase
import com.pos.tax.reconciliation.domain.usecase.product.GetProductsUseCase
import io.mockk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PosViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val getProductsUseCase: GetProductsUseCase = mockk()
    private val processCheckoutUseCase: ProcessCheckoutUseCase = mockk()

    private lateinit var viewModel: PosViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `when adding product with warranty, should show SerialInputDialog`() = runTest {
        // Given
        val productWithWarranty = Product(
            productId = "P001",
            name = "Bàn phím cơ",
            barcode = "893123456789",
            sellingPrice = 1200000L,
            trackWarranty = true,
            warrantyMonths = 12
        )
        coEvery { getProductsUseCase.byBarcode("893123456789") } returns AppResult.Success(productWithWarranty)

        viewModel = PosViewModel(getProductsUseCase, processCheckoutUseCase)

        viewModel.uiState.test {
            val initialState = awaitItem()
            assertFalse(initialState.isSerialInputDialogVisible)

            // When
            viewModel.onEvent(PosUiEvent.OnBarcodeScanned("893123456789"))

            // Then
            val updatedState = awaitItem()
            assertTrue(updatedState.isSerialInputDialogVisible)
            assertEquals("P001", updatedState.pendingWarrantyProduct?.productId)
        }
    }

    @Test
    fun `when paying with cash, change return must be correctly calculated`() = runTest {
        viewModel = PosViewModel(getProductsUseCase, processCheckoutUseCase)
        
        // Giả lập tổng giỏ hàng là 500.000 đ
        viewModel.setCartTotalForTesting(500000L)

        // Khách đưa 600.000 đ -> Tiền thừa = 100.000 đ
        viewModel.onEvent(PosUiEvent.OnCashGivenChanged(600000L))

        assertEquals(100000L, viewModel.uiState.value.cashReturnAmount)
    }
}
```

---

## 10. BẢNG KIỂM TRA ĐẢM BẢO CHẤT LƯỢNG (QA CHECKLIST TC-01 -> TC-10)

Trước khi xác nhận hoàn thành bất kỳ module nào, AI Agent phải tự đối chiếu theo danh sách kịch bản kiểm thử bắt buộc sau:

| Mã Test | Kịch bản Kiểm Thử (Test Scenario) | Hành Vi Kỳ Vọng (Expected Behavior) | Kết Quả |
| :--- | :--- | :--- | :--- |
| **TC-01** | Bán hàng khi mất kết nối mạng (Offline Mode). | Ứng dụng tự động chuyển sang đọc cache từ Room Database, lưu hóa đơn vào bảng `draft_orders` và đồng bộ khi có mạng trở lại. | BẮT BUỘC |
| **TC-02** | Quét mã vạch sản phẩm bằng CameraX liên tục. | Cơ chế Debounce 1000ms hoạt động hoàn hảo, chỉ bắn 1 sản phẩm vào giỏ hàng mỗi lần quét, không bị duplicate. | BẮT BUỘC |
| **TC-03** | Thêm sản phẩm có `trackWarranty = true` vào giỏ hàng. | Dialog nhập Serial/IMEI lập tức hiển thị; Nút xác nhận bị mờ nếu chuỗi serial rỗng; Sau khi nhập mới đưa vào giỏ. | BẮT BUỘC |
| **TC-04** | Thanh toán POS với số tiền khách đưa nhỏ hơn tổng đơn. | Nút *"Hoàn tất thanh toán"* BẮT BUỘC BỊ DISABLE; Tuyệt đối không cho phép nợ tiền. | BẮT BUỘC |
| **TC-05** | Đăng nhập tài khoản với quyền `role == "STAFF"`. | Toàn bộ các thanh điều hướng Đối soát ngân hàng, Báo cáo thuế, Doanh thu, Trợ lý AI bị ẩn hoàn toàn khỏi UI. | BẮT BUỘC |
| **TC-06** | Màn hình Quản lý sản phẩm: Tạo sản phẩm mới. | Trường Số lượng tồn kho (`stockQuantity`) bị khóa (Disabled) và cố định ở giá trị 0; Có tooltip hướng dẫn. | BẮT BUỘC |
| **TC-07** | Màn hình Nhập kho: Sản phẩm mới về chưa có trong kho. | Nút *"Thêm nhanh mặt hàng mới"* hiển thị BottomSheet cho phép tạo sản phẩm và điền ngay số lượng nhập vào phiếu. | BẮT BUỘC |
| **TC-08** | Hiển thị 2 cột Đối soát Ngân hàng vs Hóa đơn POS. | Cột trái là biến động số dư VietQR, cột phải là hóa đơn; Các Badge màu Xanh (`MATCHED`), Vàng (`AMOUNT_DISCREPANCY`), Đỏ (`UNRECONCILED`) hiển thị đúng quy chuẩn. | BẮT BUỘC |
| **TC-09** | Trợ lý AI: Bấm vào Suggestion Chips nhanh. | Tin nhắn mẫu lập tức được điền vào ô chat và gửi đi; Hiển thị Shimmer loading trong lúc backend xử lý truy vấn DB. | BẮT BUỘC |
| **TC-10** | Quét mã vạch bằng máy quét phần cứng USB OTG / Bluetooth. | `HardwareBarcodeHandler` gom đúng chuỗi ký tự kết thúc bằng ENTER và tự động thêm món mà không mở bàn phím ảo. | BẮT BUỘC |

---

## 11. BẢNG TRA CỨU NHANH DO / DO NOT DÀNH CHO FRONTEND AGENT

| QUY TẮC NÊN LÀM (DO) | ĐIỀU NGHIÊM CẤM (DO NOT) |
| :--- | :--- |
| **BẮT BUỘC** khóa cứng trường tồn kho (= 0, disabled) tại màn hình Quản lý sản phẩm. | **TUYỆT ĐỐI KHÔNG** cho phép người dùng tự do nhập số lượng tồn ban đầu tại danh mục sản phẩm. |
| **BẮT BUỘC** yêu cầu thanh toán đủ 100% hóa đơn POS (Tiền mặt, VietQR, Thẻ). | **NGHIÊM CẤM** tạo tùy chọn hoặc nút bấm "Cho khách nợ / Ghi nợ sổ". |
| **BẮT BUỘC** tự động ẩn toàn bộ mục Đối soát, Báo cáo, Thuế, AI khi `role == "STAFF"`. | **TUYỆT ĐỐI KHÔNG** để lộ các API hoặc màn hình nhạy cảm về doanh thu cho nhân viên thu ngân. |
| **BẮT BUỘC** bọc mọi kết quả API trong `AppResult<T>` và xử lý lỗi lịch sự. | **TUYỆT ĐỐI KHÔNG** ném Unhandled Exception làm văng ứng dụng (App Crash). |
| **BẮT BUỘC** chỉ định `key` duy nhất cho mọi item trong `LazyColumn` / `LazyRow`. | **TUYỆT ĐỐI KHÔNG** dùng index mảng làm key trong danh sách có thêm/xóa phần tử. |
| **BẮT BUỘC** đưa 100% chuỗi văn bản tiếng Việt vào `res/values/strings.xml`. | **NGHIÊM CẤM** hardcode chuỗi text trực tiếp trong code Jetpack Compose. |
| **BẮT BUỘC** chuyển các tác vụ nặng (ML Kit Barcode, ESC/POS, Room) sang Background Dispatchers. | **TUYỆT ĐỐI KHÔNG** gọi các tác vụ I/O nặng trên Main Thread gây đơ giật giao diện (Jank/ANR). |

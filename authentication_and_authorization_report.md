# Báo Cáo Kiến Trúc Xác Thực (Authentication) & Phân Quyền (Authorization)

> **Mã dự án:** `kinden-me-monorepo / me-backend`  
> **Trọng tâm phân tích:** [routes.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/core/routes.py), hệ thống middleware, dependencies và RBAC service.  
> **Ngày lập báo cáo:** 2026-09-19  

---

## 1. Tổng Quan Kiến Trúc

Hệ thống xác thực (Authentication) và phân quyền (Authorization) của `me-backend` được xây dựng theo kiến trúc đa tầng (multi-layered architecture) trên nền tảng **FastAPI**, kết hợp với **Redis** (quản lý session & throttling) và **PostgreSQL** (lưu trữ người dùng, vai trò và phân quyền).

Toàn bộ quy trình từ lúc client gửi request tới khi endpoint handler được thực thi trải qua 4 lớp chính:

1. **HTTP Middlewares**: Hydrate định danh người dùng từ Cookie Session vào `request.state.user` (hoặc Bearer JWT đối với `/mcp`).
2. **Dynamic Routing Engine ([routes.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/core/routes.py))**: Tự động khám phá route theo cấu trúc thư mục và gắn các `dependencies` bảo vệ ở cấp độ module.
3. **Authentication Dependencies**: Kiểm tra sự tồn tại của session, trạng thái hoạt động của tài khoản (Active, Suspended, Inactive), và cập nhật thời gian hoạt động (`last_seen`).
4. **Authorization Engine (Dual-Scope RBAC)**: Tự động phân giải quyền dựa trên ngữ cảnh (**Global Scope** hoặc **Project Scope** thông qua path parameter `project_id`) cùng cơ chế phân cấp level của Role.

```mermaid
flowchart TD
    Client[Client Browser / API Client] -->|Request with Session Cookie / Bearer Token| MiddlewareLayer[Middlewares: Session / MCP Auth]
    
    subgraph "1. Hydration Phase (Middleware)"
        MiddlewareLayer -->|1. Read Cookie| Redis[Redis Session Store]
        Redis -->|2. Get Session Data| MiddlewareLayer
        MiddlewareLayer -->|3. Query User & Global Role| Postgres[(PostgreSQL DB)]
        Postgres -->|4. Return User Model| MiddlewareLayer
        MiddlewareLayer -->|5. Attach to request.state| ReqState["request.state (user, session, session_id)"]
    end

    ReqState --> RoutingLayer["2. Routing & Discovery (app/core/routes.py)"]

    subgraph "3. Verification & Guard Phase (Dependencies)"
        RoutingLayer -->|Module / Router Dependencies| AuthDep["SessionAuthentication / SessionAuthenticationDep"]
        AuthDep -->|Check Status != SUSPENDED / INACTIVE| AuthPass{Authenticated?}
        AuthPass -->|No / Expired| Err401["401 Unauthenticated"]
        AuthPass -->|Yes| RoleDep["PermissionRequiredDep(permissions)"]
        
        RoleDep --> ContextCheck{"Has {project_id} in path?"}
        ContextCheck -->|Yes| ProjectScopeCheck["RolePermissionService.require_project_access()"]
        ContextCheck -->|No| GlobalScopeCheck["RolePermissionService.get_global_permissions()"]
        
        ProjectScopeCheck --> PermVerify{Has Permissions?}
        GlobalScopeCheck --> PermVerify
        PermVerify -->|No| Err403["403 Unauthorized"]
        PermVerify -->|Yes| Handler["Controller Action Handler (Business Logic)"]
    end
```

---

## 2. Cơ Chế Routing & Tích Hợp Bảo Mật ([routes.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/core/routes.py))

Tệp [routes.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/core/routes.py) chịu trách nhiệm tự động quét và nạp toàn bộ API endpoints của hệ thống vào ứng dụng `FastAPI`.

### 2.1. Phân chia cấu trúc Route
Hàm `setup_routes(app: FastAPI)` chia việc nạp route thành hai nhóm:

1. **Global Routes (`setup_global_routes`)**:
   - Quét thư mục [app/controllers](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/controllers).
   - Nạp các file có đuôi `_controller.py` (ví dụ: [health_controller.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/controllers/health_controller.py)).
   - Đăng ký trực tiếp vào `app` không qua prefix module.

2. **Module Routes (`setup_module_routes`)**:
   - Quét từng thư mục con trong [app/modules](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/modules).
   - Xác định URL prefix động:
     - Nếu module định nghĩa `NO_AUTO_PREFIX = True` $\rightarrow$ prefix là rỗng `""`.
     - Nếu module có `API_PREFIX` $\rightarrow$ sử dụng `/{module.API_PREFIX}`.
     - Mặc định $\rightarrow$ `/{module_name}` (ví dụ: `/users`, `/projects`, `/chat`).
   - Tự động nạp tất cả controller bên trong thư mục `controllers/` của module và thiết lập tag Swagger theo cấu trúc phân tầng.

### 2.2. Điểm Cắm Bảo Mật Ở Cấp Độ Module (Module-Level Dependencies)
Trong `setup_module_routes`, [routes.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/core/routes.py#L90-L96) hỗ trợ cắm các dependency bảo mật xuyên suốt toàn bộ module:

```python
# Trích từ app/core/routes.py
dependencies = getattr(module, "dependencies", [])
router = APIRouter(
    prefix=prefix,
    dependencies=dependencies if isinstance(dependencies, list) else [],
)
import_controllers(router, m_name=module_name, folder=controller_folder)
app.include_router(router)
```

> [!NOTE]
> **Ví dụ ứng dụng thực tế**: Tại [app/modules/chat/__init__.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/modules/chat/__init__.py), module định nghĩa:
> ```python
> dependencies = [SessionAuthentication()]
> ```
> Khi `routes.py` nạp module `chat`, toàn bộ controller con bên trong (chat session, attachment draft, v.v.) tự động được bảo vệ bởi xác thực session mà không cần khai báo lặp lại ở từng endpoint.

---

## 3. Cơ Chế Xác Thực (Authentication)

Hệ thống sử dụng cơ chế **Stateful Session Authentication** qua HttpOnly Cookie làm phương thức chính cho ứng dụng web, đồng thời hỗ trợ **Bearer Token (JWT)** cho các dịch vụ MCP và socket.

### 3.1. Quy Trình Đăng Nhập & Khởi Tạo Phiên (Session Lifecycle)
- **Endpoint**: `POST /auth/login` tại [auth_controller.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/modules/auth/controllers/auth_controller.py).
- **Xác minh mật khẩu**: Sử dụng `bcrypt` ([app/utils/password.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/utils/password.py)) để so khớp mật khẩu gửi lên với `password_hash` trong PostgreSQL.
- **Xử lý kích hoạt tài khoản**:
  - Nếu `user.status == UserStatusEnum.INACTIVE`: Yêu cầu phải có `activation_token`. Token được kiểm tra qua [ActivationTokenService](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/services/activation_token_service.py). Nếu hợp lệ, phiên được đánh dấu cờ `activation_pending = True`.
  - Nếu `user.status == UserStatusEnum.SUSPENDED` hoặc đã bị xóa mềm (`deleted_at is not None`): Từ chối đăng nhập.
- **Tạo Session trong Redis**:
  - `SessionService.create_session` sinh một UUID ngẫu nhiên làm `session_id`.
  - Lưu trữ payload phiên vào Redis key `session:{session_id}` với thời gian sống `ttl_seconds` (mặc định cấu hình qua `settings.session_config`).
  - Ghi nhận `session:{session_id}:activity` để theo dõi idle timeout.
  - Cập nhật `user.last_login_at` trong PostgreSQL.
- **Set Cookie**: Ghi Cookie `session_id` về client với các thuộc tính bảo mật:
  - `HttpOnly = True` (chống đánh cắp qua XSS).
  - `SameSite = "lax"`.
  - `Secure = True` (trên môi trường production).
  - `Path = "/"`.

### 3.2. Tầng Hydration: [session_middleware.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/middlewares/session_middleware.py)
Trước khi request đi vào FastAPI router, `session_middleware` được kích hoạt cho mọi HTTP request:

1. Đọc cookie theo tên cấu hình (`session_cookie_name`). Nếu không có cookie, chuyển tiếp request sang middleware tiếp theo (`request.state.user = None`).
2. Truy vấn session payload từ Redis qua `SessionService.get_session(session_id)`. Nếu session đã hết hạn hoặc không tồn tại, bỏ qua.
3. Truy vấn thực thể `User` từ database PostgreSQL bằng UUID của `session.user_id`.
4. Truy vấn Role toàn cục (`RoleScopeEnum.GLOBAL`) của user thông qua bảng `user_roles` và gắn vào thuộc tính `user.role`.
5. Kiểm tra tính hợp lệ của tài khoản:
   - Nếu bị xóa mềm (`deleted_at is not None`) $\rightarrow$ Xóa session trên Redis.
   - Nếu trạng thái `SUSPENDED` $\rightarrow$ Xóa session trên Redis.
   - Nếu trạng thái `INACTIVE` mà không có cờ `activation_pending` $\rightarrow$ Xóa session trên Redis.
6. Kéo dài thời gian hoạt động của phiên trên Redis (`extend_session_activity`).
7. Gán thông tin vào context của request:
   - `request.state.session_id`
   - `request.state.session`
   - `request.state.user`

### 3.3. Tầng Rào Chắn: [by_session_auth.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/dependencies/authentication/by_session_auth.py)
Để bảo vệ endpoint hoặc controller, hệ thống cung cấp dependency `SessionAuthentication()` và alias type `SessionAuthenticationDep`:

```python
# Trích từ app/dependencies/authentication/by_session_auth.py
async def verify(self, request: Request) -> User:
    user = getattr(request.state, "user", None)
    if user is None:
        raise UnauthenticatedException()  # HTTP 401
    if user.status != UserStatusEnum.ACTIVE:
        session = getattr(request.state, "session", None)
        is_activation_pending = bool(
            session is not None and getattr(session, "activation_pending", False)
        )
        if not (self.allow_activation_pending and user.status == UserStatusEnum.INACTIVE and is_activation_pending):
            raise UserInactiveError()
    ...
    # Cập nhật last_seen trên Redis (throttled)
    await session_service.touch_user_last_seen_throttled(session.user_id)
    return user
```

### 3.4. Các Cơ Chế Xác Thực Bổ Trợ
Bên cạnh Session-based cookie, hệ thống còn hỗ trợ:
- **JWT Bearer Token ([by_jwt_auth.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/dependencies/authentication/by_jwt_auth.py))**: Xác thực qua header `Authorization: Bearer <token>`, sử dụng `JwtService.decode_token`.
- **MCP Keycloak Auth ([mcp/auth.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/modules/mcp/auth.py))**: Middleware chuyên biệt chặn các route bắt đầu bằng `/mcp`, yêu cầu Bearer JWT được cấp từ Keycloak, đồng thời phân giải ngữ cảnh phiên chat (`x-me-chat-session-id`).
- **Token cấp phát chuyên dụng ([keycloak_controller.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/modules/keycloak/controllers/keycloak_controller.py))**:
  - `POST /keycloak/browser-token`: Cấp browser JWT phục vụ kết nối tool host MCP.
  - `POST /keycloak/notification-token`: Cấp browser JWT kết nối websocket thông báo toàn hệ thống.

---

## 4. Cơ Chế Phân Quyền (Authorization & Dual-Scope RBAC)

Dự án áp dụng mô hình phân quyền **Dual-Scope Role-Based Access Control (RBAC)**: Tách bạch giữa quyền toàn tổ chức (**Global Scope**) và quyền trong phạm vi từng dự án cụ thể (**Project Scope**).

### 4.1. Cấu Trúc Dữ Liệu Phân Quyền (Database Schema)

Hệ thống phân quyền được định nghĩa trong [app/db/models.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/db/models.py):

```mermaid
erDiagram
    users ||--o{ user_roles : "has"
    roles ||--o{ user_roles : "assigned to"
    roles ||--o{ role_permissions : "contains"
    projects ||--o{ project_members : "includes"
    users ||--o{ project_members : "participates in"
    roles ||--o{ project_members : "has project role"
    project_members ||--o{ project_member_access_scopes : "access window"

    users {
        uuid id PK
        string username
        string email
        enum status "ACTIVE | INACTIVE | SUSPENDED"
        datetime deleted_at
    }

    roles {
        uuid id PK
        string name
        enum scope "GLOBAL | PROJECT"
        smallint level "0 to 100"
    }

    role_permissions {
        uuid id PK
        uuid role_id FK
        string permission
        enum scope "READ | WRITE | ADMIN"
    }

    user_roles {
        uuid id PK
        uuid user_id FK
        uuid role_id FK
    }

    project_members {
        uuid id PK
        uuid project_id FK
        uuid user_id FK
        uuid role_id FK
    }

    project_member_access_scopes {
        uuid project_id FK
        uuid user_id FK
        datetime start_date
        datetime exp_date
        datetime revoked_at
    }
```

### 4.2. Hệ Thống Quyền Chi Tiết (Fine-Grained Permissions)
Các quyền được quy định cụ thể dưới dạng chuỗi định dạng `<Resource>:<Action>` thông qua các StrEnum trong thư mục [app/core/permissions/](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/core/permissions/):

| Nhóm quyền | Tệp định nghĩa | Ví dụ các quyền tiêu biểu |
| :--- | :--- | :--- |
| **User** | [user_permissions.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/core/permissions/user_permissions.py) | `User:Create`, `User:List`, `User:Update`, `User:ChangePassword`, `User:AssignRole`, `User:ManageStatus`, `Role:Create`, `Role:List` |
| **Project** | [project_permissions.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/core/permissions/project_permissions.py) | `Project:Create`, `Project:List`, `Project:Update`, `Project:Delete`, `ProjectMember:Create`, `EstimationQuotation:Create`, `OutlineSpecs:Update` |
| **Document** | [document_permissions.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/core/permissions/document_permissions.py) | `Document:List`, `Document:Upload`, `Document:Delete`, `Document:ManageAccessGlobal` |
| **Client** | [client_permissions.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/core/permissions/client_permissions.py) | `Client:Create`, `Client:List`, `Client:Update`, `Client:Delete` |
| **Department**| [department_permissions.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/core/permissions/department_permissions.py) | `Department:Create`, `Department:List`, `Department:Update`, `Department:Delete` |
| **Equipment** | [equipment_permissions.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/core/permissions/equipment_permissions.py) | `Equipment:Create`, `Equipment:List`, `Equipment:Update`, `Equipment:Delete` |
| **System** | [system_permissions.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/core/permissions/system_permissions.py) | `GlobalSystem:Create`, `GlobalSystem:List`, `GlobalSystem:Delete` |

### 4.3. Các Vai Trò Mặc Định & Cấp Độ (Role Levels)
Dựa theo bộ dữ liệu khởi tạo trong [runtime_seeder.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/db/runtime_seeder.py):

#### A. Global Roles (Phạm vi toàn tổ chức)
1. **`admin` (Level 100)**:
   - Nắm giữ toàn bộ quyền (`ALL_PERMISSION_ENUMS`).
   - Có đặc quyền bypass kiểm tra thành viên dự án (`_is_global_admin(user_id) == True`).
   - Độc quyền quản trị tài khoản, gán vai trò, quản lý trạng thái, xóa dữ liệu nền tảng.
2. **`manager` (Level 60)**:
   - Bao gồm toàn bộ quyền của `employee` cộng thêm quyền giám sát toàn tổ chức: `Project:Update` (cho phép xem tất cả dự án), `User:Update`, và `Document:ManageAccessGlobal`.
3. **`employee` (Level 20)**:
   - Quyền thao tác nghiệp vụ cơ bản, không có các quyền quản trị nhạy cảm.

#### B. Project Roles (Phạm vi từng dự án cụ thể)
1. **`Project Manager` (Level 60)**:
   - Có toàn bộ quyền trong phạm vi dự án (`PROJECT_SCOPE_PERMISSIONS`): quản lý thành viên dự án, phân công vai trò trong dự án, phê duyệt spec và dự toán.
2. **`Designer` (Level 40)**:
   - Thực hiện công việc thiết kế, tải lên tài liệu, tạo đề xuất báo giá, chỉnh sửa dữ liệu do mình sở hữu.
   - **Bị giới hạn**: Không được xóa dự án, không được thêm/bớt thành viên, không được tự duyệt thay đổi Outline Specs hoặc chốt báo giá.
3. **`Viewer` (Level 20)**:
   - Chỉ có quyền đọc (Read-only) các tài nguyên trong dự án (`list`, `read`, `detail`).

### 4.4. Cơ Chế Thực Thi: `PermissionRequiredDep` & `RolePermissionService`

Việc kiểm tra quyền được trừu tượng hóa tinh tế qua dependency [PermissionRequiredDep](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/dependencies/role_permission.py):

```python
# Cách sử dụng trong Controller
@router.post("/", dependencies=[PermissionRequiredDep(UserPermission.CREATE)])
async def create_user(...):
    ...
```

Lớp `_PermissionAware` tự động kiểm tra xem route có tham số đường dẫn `{project_id}` hay không:
- **Nếu CÓ `project_id` trong URL**:
  1. Kiểm tra sự tồn tại của dự án trong cơ sở dữ liệu.
  2. Kiểm tra nếu user là `admin` toàn cục (Level 100) $\rightarrow$ Cấp quyền truy cập.
  3. Nếu không phải admin: kiểm tra người dùng có phải là thành viên hợp lệ của dự án (`is_project_member`) hay không qua bảng `project_members` và `project_member_access_scopes` (kiểm tra `start_date`, `exp_date` và `revoked_at is None`).
  4. Hợp nhất tập quyền: `permissions = global_permissions | project_permissions`.
  5. So khớp tập quyền yêu cầu (`has_permissions`). Nếu không đủ quyền $\rightarrow$ Bắn lỗi `403 UnauthorizedException`.
- **Nếu KHÔNG CÓ `project_id` trong URL**:
  1. Chỉ lấy quyền từ vai trò toàn cục: `global_permissions = get_global_permissions(user_id)`.
  2. Kiểm tra quyền yêu cầu. Nếu thiếu $\rightarrow$ Bắn lỗi `403 UnauthorizedException`.

### 4.5. Nguyên Tắc Phân Cấp Khi Gán Vai Trò (Hierarchical Role Assignment)
Trong [RolePermissionService](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/services/role_permission_service.py#L173-L225):
- **Gán Global Role (`can_assign_global_role`)**:
  - Người thực hiện chỉ có thể gán các role có `level < level_cua_minh`.
  - Không thể tự ý nâng quyền cho người khác ngang bằng hoặc cao hơn cấp bậc của bản thân.
- **Gán Project Role (`can_assign_project_role`)**:
  - Global Admin có quyền gán bất kỳ role dự án nào.
  - Các thành viên khác chỉ có thể gán role dự án có `level <= level_du_an_cua_minh`.

---

## 5. Tổng Hợp Ma Trận Điểm Kiểm Soát (Security Control Matrix)

| Tầng | Thành phần phụ trách | Cơ chế kiểm tra | Kết quả khi thất bại |
| :--- | :--- | :--- | :--- |
| **Network & Session Hydration** | [session_middleware.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/middlewares/session_middleware.py) | Kiểm tra session cookie, tra cứu Redis, đối chiếu trạng thái DB | Reset session, coi như khách vãng lai (`user = None`) |
| **API Module Routing** | [routes.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/core/routes.py) | Gắn dependencies cấp độ module từ `__init__.py` | Áp dụng đồng bộ cho toàn module |
| **Authentication Guard** | [by_session_auth.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/dependencies/authentication/by_session_auth.py) | Kiểm tra `request.state.user` và `user.status == ACTIVE` | `401 Unauthorized` / `UserInactiveError` |
| **Global Authorization** | [role_permission.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/dependencies/role_permission.py) | Kiểm tra quyền từ `UserRole` $\rightarrow$ `RolePermission` | `403 Forbidden` (`UnauthorizedException`) |
| **Project Authorization** | [role_permission_service.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/services/role_permission_service.py) | Kiểm tra `ProjectMember` active scope + gộp Global/Project Permissions | `403 Forbidden` ("Not a member" / "Insufficient permissions") |
| **Resource Ownership** | Ví dụ: [chat_session_access.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/dependencies/chat_session_access.py) | So sánh `chat_session.user_id == current_user.id` | `404 Not Found` (Data isolation) |

---

## 6. Đánh Giá & Kiến Nghị Hoàn Thiện

### Điểm sáng trong thiết kế:
1. **Kiến trúc phân tầng rành mạch**: Phân định rõ ràng giữa việc "nạp dữ liệu định danh" (Middleware Hydration) và "thực thi kiểm tra rào chắn" (FastAPI Dependency Injection).
2. **Nhận diện ngữ cảnh dự án thông minh**: `_PermissionAware` tự động dò tìm `project_id` trên route để chuyển đổi giữa Global RBAC và Project RBAC, lập trình viên không cần viết logic lặp lại.
3. **Quản lý phiên tối ưu**: Sử dụng Redis để quản lý TTL và idle timeout, kết hợp cơ chế `touch_user_last_seen_throttled` giúp hạn chế số lần ghi liên tục vào Redis.
4. **Hệ thống cấp bậc vai trò chặt chẽ**: Cơ chế `Role.level` ngăn chặn hiệu quả lỗ hổng leo thang đặc quyền (Privilege Escalation) khi gán quyền.

### Khuyến nghị hoàn thiện (Best Practice Suggestions):
1. **Caching danh sách quyền của User**: Hiện tại mỗi request đi qua `PermissionRequiredDep` đều query PostgreSQL để lấy danh sách quyền từ `role_permissions`. Khi lưu lượng tăng cao, nên cache danh sách quyền của `user_id` / `(user_id, project_id)` vào Redis với thời gian hết hạn ngắn (hoặc invalidate khi có sự kiện đổi role).
2. **Chuẩn hóa Module Dependencies**: Một số module đang đặt `SessionAuthentication()` tại `router = APIRouter(...)` của từng controller thay vì khai báo tại `__init__.py` của module. Nên tận dụng cơ chế `dependencies = [...]` của [routes.py](file:///home/anvo/KINDEN/kinden-me-monorepo/me-backend/app/core/routes.py) để quản lý tập trung và tránh bỏ sót endpoint công khai ngoài ý muốn.

# PosTax - Backend API & Tax Compliance Engine

Hệ thống Backend POS bán hàng di động tích hợp thanh toán VietQR động, đối soát dòng tiền tự động qua Webhook Ngân hàng (SePay), kế toán 2 sổ (Gross Tax Ledger & Net Settlement Ledger) và tự động hóa kê khai thuế **Mẫu 01/CNKD** theo Thông tư 40/2021/TT-BTC & Nghị định 141/2026/NĐ-CP (ngưỡng 1 tỷ VNĐ/năm).

---

## 1. Cấu trúc Dự án (Modular Architecture)

Dự án được tái cấu trúc theo mô hình module nghiệp vụ khép kín (Modular Architecture):

```text
PosTax-monorepo/
├── docker-compose.yml                # Docker Compose quản lý Postgres (5433) & Backend (8002)
├── dev.sh                            # Script quản lý Docker Multi-Project (PosTax + Kinden)
├── Makefile                          # Lệnh điều khiển nhanh (make up, make status,...)
└── backend/
    ├── Dockerfile                    # Containerization cho FastAPI Backend
    ├── entrypoint.sh                 # Tự động chạy Alembic upgrade head khi start
    ├── app/
    │   ├── controllers/              # Các controller cấp hệ thống (Health check, Root)
    │   ├── core/                     # Cấu hình lõi (Settings, Security, Verify webhook)
    │   ├── db/                       # Cơ sở dữ liệu & ORM Models
    │   ├── dependencies/             # FastAPI Dependencies (get_db AsyncSession)
    │   ├── modules/                  # Các module nghiệp vụ cốt lõi
    │   │   ├── products/             # Danh mục sản phẩm & nhóm thuế
    │   │   ├── orders/               # Đơn hàng POS & VietQR động
    │   │   ├── webhooks/             # Webhook ngân hàng SePay
    │   │   ├── reconciliation/       # Động cơ đối soát & xử lý tiền treo
    │   │   └── tax_compliance/       # Kế toán 2 sổ, kiểm tra ngưỡng 1 tỷ, Mẫu 01/CNKD & XML
    │   ├── services/                 # Shared Services (VietQR, XML Exporter)
    │   └── server.py                 # Khởi tạo FastAPI app
    ├── migrations/                   # Quản lý Database Migrations bằng Alembic
    ├── tests/                        # Toàn bộ Unit tests & Integration tests
    ├── alembic.ini                   # Cấu hình Alembic
    ├── requirements.txt              # Khai báo dependency
    └── main.py                       # Điểm chạy chính uvicorn
```

---

## 2. Giải pháp Quản lý Docker Multi-Project (PosTax & Kinden)

Hệ thống được thiết kế để chạy song song mượt mà với dự án **Kinden** mà không lo đụng độ tài nguyên:

### Bảng Phân bổ Port Máy Host (Localhost Matrix)

| Dịch vụ | Dự án **Kinden** | Dự án **PosTax** |
| :--- | :--- | :--- |
| **Backend API** | `http://localhost:8000` | `http://localhost:8002` |
| **Database (PostgreSQL)** | `localhost:5432` | `localhost:5433` |
| **Swagger UI Docs** | `http://localhost:8000/docs` | `http://localhost:8002/docs` |

---

## 3. Hướng dẫn Vận hành Quản lý Docker

Bạn có thể quản lý các Docker Service bằng script `./dev.sh` hoặc file `Makefile`:

### 3.1. Các lệnh điều khiển PosTax
```bash
./dev.sh up       # Hoặc: make up       (Khởi động PosTax Backend & Postgres)
./dev.sh status   # Hoặc: make status   (Xem trạng thái & bảng phân bổ port hiện tại)
./dev.sh stop     # Hoặc: make stop     (Dừng PosTax)
./dev.sh logs     # Hoặc: make logs     (Xem log live của Backend)
./dev.sh test     # Hoặc: make test     (Chạy pytest suite)
```

### 3.2. Quản lý Giải phóng Tài nguyên với Kinden
```bash
./dev.sh kinden-stop   # Hoặc: make kinden-stop  (Tạm dừng Kinden để giải phóng CPU/RAM)
./dev.sh kinden-start  # Hoặc: make kinden-start (Khôi phục lại Kinden)
./dev.sh clean         # Hoặc: make clean        (Dọn dẹp container Exited rác trên máy)
```

---

## 4. Truy cập Hệ thống
* **Swagger API Docs:** [http://localhost:8002/docs](http://localhost:8002/docs)
* **ReDoc:** [http://localhost:8002/redoc](http://localhost:8002/redoc)
* **Health Check:** [http://localhost:8002/health](http://localhost:8002/health)

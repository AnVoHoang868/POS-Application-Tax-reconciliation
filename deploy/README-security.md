# Triển khai an toàn (nhánh security/hardening)

## 1. Đặt mật khẩu cơ sở dữ liệu (bắt buộc ở prod)
`docker-compose.prod.yml` không còn dùng mật khẩu mặc định và không publish cổng 5433. Backend cũng từ chối khởi động
nếu `ENVIRONMENT` khác development/test mà `DATABASE_URL` còn mật khẩu `postax_password` hoặc để trống (BR-SEC-04).

```bash
echo "POSTGRES_PASSWORD=$(openssl rand -hex 24)" >> .env      # chỉ chữ và số, vì nằm trong DATABASE_URL
```

**Database đã tạo sẵn:** `POSTGRES_PASSWORD` chỉ có tác dụng lần đầu tạo thư mục dữ liệu. Phải đổi mật khẩu thật
trước khi khởi động lại bằng cấu hình mới:

```bash
docker exec -it postax-local-postgres psql -U postax_user -d postax_db \
  -c "ALTER USER postax_user WITH PASSWORD '<giá trị POSTGRES_PASSWORD>';"
docker compose -f docker-compose.yml -f docker-compose.prod.yml up -d --build
```

Cổng 5433 đóng ở prod: công cụ chạy từ host (sao lưu, psql) dùng `docker exec postax-local-postgres ...`.

## 2. Nginx
```bash
sudo cp deploy/nginx/postax.conf /etc/nginx/sites-available/postax && sudo nginx -t && sudo systemctl reload nginx
```
Nếu certbot đã sửa file trên server, hãy gộp tay các khối mới (zone `auth_strict`, `ai_chat`, hai location, `add_header`)
thay vì ghi đè.

## 3. Kiểm tra nhanh (dùng khi demo)
```bash
docker inspect postax-backend --format 'user={{.Config.User}} mem={{.HostConfig.Memory}} cap_drop={{.HostConfig.CapDrop}} ro={{.HostConfig.ReadonlyRootfs}}'
docker exec postax-backend whoami                                  # app, không phải root
curl -sI https://api.postax.app/api/v1/auth/me | grep -iE 'strict-transport|nosniff|cache-control'
for i in $(seq 1 40); do curl -s -o /dev/null -w "%{http_code} " -X POST https://api.postax.app/api/v1/auth/login \
  -H 'Content-Type: application/json' -d '{"email":"x@x.vn","password":"x"}'; done   # chuyển sang 429 sau khoảng 10-11 lần
nc -zv <ip-ec2> 5433                                               # phải bị từ chối
```

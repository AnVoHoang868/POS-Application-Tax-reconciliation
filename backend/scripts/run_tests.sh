#!/usr/bin/env bash
# Chạy pytest của backend trên DB tạm (m11_<timestamp>) nằm trong postax-test-postgres (pgvector, tmpfs).
# Không bao giờ chạm postax-local-postgres / postax_db.
# Dùng: backend/scripts/run_tests.sh [đối số pytest...]   ví dụ: tests/tax_compliance -q
# Postgres test KHÔNG publish cổng ra host (pytest chạy trong postax-network).
# Đường dẫn trong đối số là đường dẫn TRONG container (/app = backend/), ví dụ --cov-report json:/app/cov.json.
# Biến tùy chọn: KEEP_DB=1 (không DROP DB tạm), BACKEND_IMAGE (mặc định postax-backend).
set -u
export MSYS_NO_PATHCONV=1
if ! command -v docker >/dev/null 2>&1; then
  for d in "${LOCALAPPDATA:-}/Programs/DockerDesktop/resources/bin" "/c/Program Files/Docker/Docker/resources/bin"; do
    [ -d "$d" ] && PATH="$PATH:$d"
  done
  export PATH
fi
command -v docker >/dev/null 2>&1 || { echo "Không tìm thấy docker trong PATH" >&2; exit 2; }

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BACKEND_DIR="$(cd "$HERE/.." && pwd)"
ROOT_DIR="$(cd "$BACKEND_DIR/.." && pwd)"
PG=postax-test-postgres
NET=postax-network
PG_IMAGE=postax-postgres:16-pgvector
PG_USER=postax_test
IMAGE="${BACKEND_IMAGE:-postax-backend}"

ensure_pg() {
  if ! docker image inspect "$PG_IMAGE" >/dev/null 2>&1; then
    docker build -t "$PG_IMAGE" "$ROOT_DIR/docker/postgres" || return 1
  fi
  if [ -z "$(docker ps -aq -f "name=^${PG}$")" ]; then
    # Mật khẩu ngẫu nhiên, chỉ sống trong container (không ghi vào repo). tmpfs: dữ liệu mất khi container dừng.
    local pw; pw="$(head -c 18 /dev/urandom | od -An -tx1 | tr -d ' \n')"
    docker run -d --name "$PG" --network "$NET" --tmpfs /var/lib/postgresql/data \
      -e POSTGRES_USER="$PG_USER" -e POSTGRES_PASSWORD="$pw" -e POSTGRES_DB=postgres \
      --health-cmd "pg_isready -U $PG_USER" --health-interval 3s "$PG_IMAGE" >/dev/null || return 1
  else
    local img tmp
    img="$(docker inspect -f '{{.Config.Image}}' "$PG")"
    tmp="$(docker inspect -f '{{range $k,$v := .HostConfig.Tmpfs}}{{$k}} {{end}}' "$PG")"
    if [ "$img" != "$PG_IMAGE" ]; then
      echo "Lỗi: $PG dùng image '$img', cần '$PG_IMAGE'. Dừng để tránh chạy test trên DB lạ." >&2; return 1
    fi
    case " $tmp" in *" /var/lib/postgresql/data "*) ;; *)
      echo "Lỗi: $PG không có tmpfs ở /var/lib/postgresql/data (có thể đang dùng volume thật). Dừng." >&2; return 1;; esac
  fi
  if [ "$(docker inspect -f '{{.State.Running}}' "$PG")" != "true" ]; then
    docker start "$PG" >/dev/null || return 1
  fi
  for _ in $(seq 1 40); do
    [ "$(docker inspect -f '{{.State.Health.Status}}' "$PG")" = "healthy" ] && return 0
    sleep 2
  done
  echo "postax-test-postgres không healthy" >&2; return 1
}

for a in "$@"; do
  if [[ "$a" =~ [A-Za-z]:[\\/] ]]; then
    echo "Lỗi: đối số '$a' chứa đường dẫn Windows; pytest chạy trong container Linux nên sẽ tạo thư mục rác 'C:' trong backend/. Dùng đường dẫn /app/..." >&2
    exit 2
  fi
done

ensure_pg || exit 2
PW="$(docker exec "$PG" printenv POSTGRES_PASSWORD)"
DB="m11_$(date +%Y%m%d_%H%M%S)_$$"
case "$DB" in m11_*) ;; *) echo "tên DB không hợp lệ" >&2; exit 2;; esac

docker exec "$PG" psql -U "$PG_USER" -d postgres -v ON_ERROR_STOP=1 -c "CREATE DATABASE \"$DB\"" >/dev/null || exit 2
echo "== DB tạm: $DB (container $PG)"

cleanup() {
  if [ "${KEEP_DB:-0}" = "1" ]; then echo "== Giữ DB tạm $DB"; return; fi
  docker exec "$PG" psql -U "$PG_USER" -d postgres -c "DROP DATABASE IF EXISTS \"$DB\" WITH (FORCE)" >/dev/null \
    && echo "== Đã DROP $DB"
}
trap cleanup EXIT

ARGS=("$@"); [ ${#ARGS[@]} -eq 0 ] && ARGS=(tests -q)
START=$(date +%s)
# Mật khẩu đi qua biến môi trường đã export (không nằm trong dòng lệnh docker).
export DATABASE_URL="postgresql+asyncpg://$PG_USER:$PW@$PG:5432/$DB"
docker run --rm --network "$NET" -v "$BACKEND_DIR:/app" -v "$ROOT_DIR/einvoice-mock:/einvoice-mock:ro" -w /app \
  -e DATABASE_URL \
  -e ENVIRONMENT=development -e SEPAY_API_KEY=test_sepay_api_key -e SEPAY_WEBHOOK_TOKEN=test_sepay_token \
  -e PYTHONDONTWRITEBYTECODE=1 \
  -e SEPAY_SANDBOX_TESTS -e SEPAY_SANDBOX_CLIENT_ID -e SEPAY_SANDBOX_CLIENT_SECRET \
  -e SEPAY_SANDBOX_INVOICE_SERIES -e SEPAY_SANDBOX_ACCOUNT_ID -e SEPAY_SANDBOX_TEMPLATE_CODE \
  --entrypoint python "$IMAGE" -m pytest "${ARGS[@]}"
RC=$?
echo "== pytest exit=$RC, $(( $(date +%s) - START ))s, args: ${ARGS[*]}"
exit $RC

#!/usr/bin/env bash
# Thay toàn bộ dữ liệu prod (api.postax.app) bằng bộ dữ liệu mẫu mới của tools/seedgen, đến thời điểm chạy.
#
#   bash backend/scripts/reseed_prod.sh generate   # sinh DB postax_seed_demo trong postax-test-postgres (~10 phút)
#   bash backend/scripts/reseed_prod.sh swap       # sao lưu prod, dựng DB mới bên cạnh rồi đổi tên (API ngừng vài giây)
#   bash backend/scripts/reseed_prod.sh post <thư mục ảnh>   # gắn lại ảnh sản phẩm, lưu sẵn cấu hình cột sao kê
#
# Giữ lại từ DB cũ: kho tài liệu AI (ai_documents, ai_chunks, server không tự tạo lại được), tài khoản
# "VietinBank SePay sandbox" (số dư về 0) cùng webhook SePay, hồ sơ thuế, đăng nhập admin@postax.app.
# Bản sao lưu đầy đủ: ~/postax_backups/postax_db_<giờ>.dump trên server, chép thêm về db_backups/ ở máy.
# Biến: SSH_HOST (mặc định postax), POSTAX_PASSWORD (mật khẩu admin@postax.app, cho bước post).
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BACKEND_DIR="$(cd "$HERE/.." && pwd)"
ROOT="$(cd "$BACKEND_DIR/../.." && pwd)"  # thư mục chứa các repo (POSTAX/)
SSH_HOST="${SSH_HOST:-postax}"
PG=postax-test-postgres
DB=postax_seed_demo
DUMP="${TMPDIR:-/tmp}/$DB.dump"

pg_password() { docker inspect "$PG" --format '{{range .Config.Env}}{{println .}}{{end}}' | sed -n 's/^POSTGRES_PASSWORD=//p'; }

generate() {
  docker exec "$PG" psql -U postax_test -d postgres -c "DROP DATABASE IF EXISTS $DB" -c "CREATE DATABASE $DB"
  docker run --rm --name postax-seedgen --network postax-network -v "$BACKEND_DIR":/app -w /app \
    -e DATABASE_URL="postgresql+asyncpg://postax_test:$(pg_password)@$PG:5432/postgres" \
    -e JWT_SECRET_KEY="$(head -c 32 /dev/urandom | od -An -tx1 | tr -d ' \n')" \
    -e AI_LLM_PROVIDER=gemini -e AI_RETRIEVER=pgvector postax-backend \
    sh -c "pip install -q --root-user-action=ignore time-machine==2.16.0 && python -m tools.seedgen generate --profile full --db $DB --reset"
}

swap() {
  docker exec "$PG" pg_dump -U postax_test -Fc "$DB" > "$DUMP"
  scp -q "$DUMP" "$SSH_HOST:/tmp/$DB.dump"
  scp -q "$HERE/reseed_prod_remote.sh" "$SSH_HOST:/tmp/reseed_prod_remote.sh"
  ssh "$SSH_HOST" "bash /tmp/reseed_prod_remote.sh /tmp/$DB.dump; rc=\$?; rm -f /tmp/reseed_prod_remote.sh; exit \$rc"
  mkdir -p "$ROOT/db_backups"
  latest=$(ssh "$SSH_HOST" 'ls -t ~/postax_backups/postax_db_*.dump | head -1')
  scp -q "$SSH_HOST:$latest" "$ROOT/db_backups/"
  echo "Đã chép bản sao lưu về $ROOT/db_backups/$(basename "$latest")"
}

post() {
  local photos="${1:?thiếu thư mục ảnh sản phẩm}"
  cd "$BACKEND_DIR"
  export POSTAX_API="${POSTAX_API:-https://api.postax.app}" POSTAX_EMAIL="${POSTAX_EMAIL:-admin@postax.app}"
  : "${POSTAX_PASSWORD:?đặt POSTAX_PASSWORD}"
  "$ROOT/.venv/bin/python" -m tools.product_photos --dir "$photos"
  # Column setup of the VietinBank layout, saved for the seed bank account: the app fills step 3 by itself
  "$ROOT/.venv/bin/python" - <<'PY'
from tools.demo_statement import API, MAPPING
from tools.sepay_sandbox import ok, postax
client = postax()
account = next(a for a in ok(client.get(f"{API}/accounts")) if a["name"] == "Tài khoản VietinBank")
ok(client.put(f"{API}/reconciliation/import-mapping", json={"account_id": account["id"], "mapping": MAPPING}))
print("Đã lưu cấu hình cột sao kê VietinBank cho", account["name"])
PY
}

case "${1:-}" in
  generate) generate ;;
  swap) swap ;;
  post) shift; post "$@" ;;
  *) sed -n '2,12p' "$0"; exit 2 ;;
esac

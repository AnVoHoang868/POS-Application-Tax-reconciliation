#!/usr/bin/env bash
# Runs ON the prod server (copied there by reseed_prod.sh swap): bash reseed_prod_remote.sh /tmp/postax_seed_demo.dump
# The new data is restored into postax_db_new and checked while the API keeps serving postax_db; the API stops only
# for the rename. The previous database stays as postax_db_old_<stamp> (plus a pg_dump in ~/postax_backups).
# PG_CONTAINER / COMPOSE_DIR override the server defaults (used to rehearse against a throwaway Postgres).
set -euo pipefail
NEW_DUMP="$1"
PGX="${PG_CONTAINER:-postax-local-postgres}"
STAMP=$(date +%Y%m%d_%H%M); B=~/postax_backups; mkdir -p "$B"
psql_db() { docker exec -i "$PGX" sh -c 'psql -v ON_ERROR_STOP=1 -q -U "$POSTGRES_USER" -d "$0"' "$1"; }
pgc() { docker exec "$PGX" sh -c "$1" </dev/null; }
compose() { [ -n "${COMPOSE_DIR-~/postax}" ] || return 0; (cd "${COMPOSE_DIR:-$HOME/postax}" && docker compose -f docker-compose.yml -f docker-compose.prod.yml "$@" </dev/null); }

# 1. full backup, then the rows to keep and the AI corpus
pgc 'pg_dump -U "$POSTGRES_USER" -Fc postax_db' > "$B/postax_db_$STAMP.dump"
psql_db postax_db <<'SQL'
DROP SCHEMA IF EXISTS keep CASCADE; CREATE SCHEMA keep;
CREATE TABLE keep.accounts AS SELECT * FROM accounts WHERE name LIKE 'VietinBank SePay%';
CREATE TABLE keep.bank_webhooks AS SELECT * FROM bank_webhooks;
CREATE TABLE keep.tax_profiles AS SELECT * FROM tax_profiles;
CREATE TABLE keep.admin AS SELECT id, email, hashed_password FROM users WHERE email = 'admin@postax.app';
SQL
pgc 'pg_dump -U "$POSTGRES_USER" -Fc -n keep postax_db' > "$B/keep_$STAMP.dump"
pgc 'pg_dump -U "$POSTGRES_USER" -Fc --data-only -t ai_documents -t ai_chunks postax_db' > "$B/ai_$STAMP.dump"
psql_db postax_db <<< 'DROP SCHEMA keep CASCADE;'

# 2. build postax_db_new beside the live database
docker cp "$NEW_DUMP" "$PGX":/tmp/new.dump
docker cp "$B/keep_$STAMP.dump" "$PGX":/tmp/keep.dump
docker cp "$B/ai_$STAMP.dump" "$PGX":/tmp/ai.dump
pgc 'dropdb --if-exists -U "$POSTGRES_USER" postax_db_new && createdb -U "$POSTGRES_USER" postax_db_new'
pgc 'pg_restore -U "$POSTGRES_USER" --no-owner --no-privileges --exit-on-error -d postax_db_new /tmp/new.dump'
pgc 'pg_restore -U "$POSTGRES_USER" --no-owner --no-privileges --exit-on-error --data-only -d postax_db_new /tmp/ai.dump'
pgc 'pg_restore -U "$POSTGRES_USER" --no-owner --no-privileges --exit-on-error -d postax_db_new /tmp/keep.dump'
psql_db postax_db_new <<'SQL'
-- ids are new (the server makes them at register-store): kept rows move to the new store and its admin
UPDATE keep.accounts SET store_id = (SELECT id FROM stores WHERE name = 'Tạp hóa Minh An');
UPDATE keep.bank_webhooks SET store_id = (SELECT id FROM stores WHERE name = 'Tạp hóa Minh An'),
  created_by = (SELECT id FROM users WHERE email = 'chu.minhan@example.com');
UPDATE keep.tax_profiles SET store_id = (SELECT id FROM stores WHERE name = 'Tạp hóa Minh An'),
  updated_by = (SELECT id FROM users WHERE email = 'chu.minhan@example.com');
-- the seed admin logs in as admin@postax.app again
UPDATE users u SET email = k.email, hashed_password = k.hashed_password FROM keep.admin k
 WHERE u.email = 'chu.minhan@example.com';
-- by column name: the new DB comes from create_all, the old one from migrations, so column order may differ
DO $$ DECLARE t text; cols text; BEGIN
  FOREACH t IN ARRAY ARRAY['accounts', 'bank_webhooks', 'tax_profiles'] LOOP
    SELECT string_agg(quote_ident(column_name), ', ') INTO cols
      FROM information_schema.columns WHERE table_schema = 'keep' AND table_name = t;
    EXECUTE format('INSERT INTO public.%I (%s) SELECT %s FROM keep.%I', t, cols, cols, t);
  END LOOP;
END $$;
UPDATE accounts a SET current_balance = a.opening_balance FROM keep.accounts k WHERE a.id = k.id;  -- its test history is gone
DROP SCHEMA keep CASCADE;
SQL
pgc 'rm -f /tmp/new.dump /tmp/keep.dump /tmp/ai.dump'
psql_db postax_db_new <<'SQL'
DO $$ BEGIN
  IF (SELECT count(*) FROM users WHERE email = 'admin@postax.app') <> 1 THEN RAISE EXCEPTION 'admin login missing'; END IF;
  IF (SELECT count(*) FROM bank_webhooks) < 1 THEN RAISE EXCEPTION 'SePay webhook missing'; END IF;
  IF (SELECT count(*) FROM ai_chunks) < 1 THEN RAISE EXCEPTION 'AI corpus missing'; END IF;
END $$;
SQL

# 3. swap: the API is down only for the two renames
compose stop backend
pgc "psql -v ON_ERROR_STOP=1 -q -U \"\$POSTGRES_USER\" -d postgres \
  -c \"SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname IN ('postax_db', 'postax_db_new') AND pid <> pg_backend_pid()\" \
  -c 'ALTER DATABASE postax_db RENAME TO postax_db_old_$STAMP' -c 'ALTER DATABASE postax_db_new RENAME TO postax_db'"
compose start backend
rm -f "$NEW_DUMP"
echo "backup: $B/postax_db_$STAMP.dump; previous database kept as postax_db_old_$STAMP"

"""Pre-production check before turning SePay e-invoicing on (ADR-M11-0002 section 9 and checklist 8.3). READ ONLY.

    python -m app.scripts.einvoice_precheck [--allow-non-production]

It never writes: every database statement runs in one `READ ONLY` transaction, so it is safe against the production
database. Output carries counts and variable NAMES only, never a secret, a connection string or a store id. Exit code 0
when no check FAILS (warnings do not fail), 1 otherwise, 2 for bad arguments.

Checks:
- configuration: ENVIRONMENT is production, EINVOICE_PROVIDER is SEPAY or NONE (never MOCK), SePay base URL, master key
  and key ids, JWT/SePay webhook secrets are not development values, database credentials are not the development ones;
- database: Alembic head reached; no MOCK rows (documents, configs, live outbox); every stored credential decrypts
  with the configured keys; credentials still under an older key (warning); UNKNOWN documents waiting for a person (warning).
"""
from __future__ import annotations

import argparse
import asyncio
import sys
from dataclasses import dataclass
from pathlib import Path
from typing import Any, Optional

try:
    from app.core.config import settings
except RuntimeError as exc:  # unsafe configuration (BR-SEC-04): report it as a failed check, not as a traceback
    if __name__ == "__main__":
        print(f"[FAIL] Cấu hình ứng dụng: {exc}")
        raise SystemExit(1)
    raise

from alembic.config import Config
from alembic.script import ScriptDirectory
from sqlalchemy import text
from sqlalchemy.ext.asyncio import AsyncEngine, AsyncSession, create_async_engine
from sqlalchemy.pool import NullPool

from app.core.config import unsafe_secret_problems
from app.modules.tax.einvoice.codes import LIVE_STATES
from app.modules.tax.einvoice.factory import sepay_base_url
from app.modules.tax.einvoice.secrets import SecretConfigError, audit_keys, keyring_from_values

OK, WARN, FAIL = "OK", "WARN", "FAIL"
MIGRATIONS_DIR = Path(__file__).resolve().parents[2] / "migrations"
DEV_DATABASE_CREDENTIALS = "postax_user:postax_password"


@dataclass(frozen=True)
class Check:
    name: str
    status: str
    detail: str


def alembic_head() -> str:
    cfg = Config()
    cfg.set_main_option("script_location", str(MIGRATIONS_DIR))
    return ScriptDirectory.from_config(cfg).get_current_head()


# --- configuration (no database) ---------------------------------------------------------------------------------------

def config_checks(cfg: Any, *, require_production: bool = True) -> list[Check]:
    out: list[Check] = []
    environment = (cfg.ENVIRONMENT or "").strip().lower()
    if environment == "production":
        out.append(Check("ENVIRONMENT=production", OK, "đúng"))
    else:
        out.append(Check("ENVIRONMENT=production", FAIL if require_production else WARN,
                         f"ENVIRONMENT hiện là '{environment}'"))

    kind = (cfg.EINVOICE_PROVIDER or "").strip().upper()
    if kind == "MOCK":
        out.append(Check("EINVOICE_PROVIDER không phải MOCK", FAIL, "MOCK bị cấm ở production (D-0002-01)"))
    elif kind not in ("SEPAY", "NONE"):
        out.append(Check("EINVOICE_PROVIDER hợp lệ", FAIL, "giá trị phải là SEPAY hoặc NONE"))
    else:
        out.append(Check("EINVOICE_PROVIDER không phải MOCK", OK, kind))

    if kind == "SEPAY":
        name = "EINVOICE_SEPAY_BASE_URL (prod, https, không sandbox)"
        try:
            out.append(Check(name, OK, sepay_base_url("production", cfg.EINVOICE_SEPAY_BASE_URL)))
        except RuntimeError as exc:
            out.append(Check(name, FAIL, str(exc)))
        name = "EINVOICE_SECRET_KEY / KEY_ID / KEYS_OLD"
        try:
            ring = keyring_from_values("production", cfg.EINVOICE_SECRET_KEY, cfg.EINVOICE_SECRET_KEY_ID,
                                       cfg.EINVOICE_SECRET_KEYS_OLD)
            out.append(Check(name, OK, f"khóa hiện tại '{ring.current_id}', {len(ring.keys) - 1} khóa cũ chỉ để giải mã"))
        except SecretConfigError as exc:
            out.append(Check(name, FAIL, str(exc)))
        if int(cfg.EINVOICE_SEPAY_MAX_RPS) < 1:
            out.append(Check("EINVOICE_SEPAY_MAX_RPS", FAIL, "phải >= 1"))
        if not str(cfg.EINVOICE_SETUP_URL or "").lower().startswith("https://"):
            out.append(Check("EINVOICE_SETUP_URL", WARN, "nên là liên kết https cho app hiển thị"))
        if not cfg.EINVOICE_WORKER_ENABLED:
            out.append(Check("EINVOICE_WORKER_ENABLED", WARN, "worker đang tắt: hóa đơn sẽ không được gửi"))

    problems = unsafe_secret_problems(cfg.JWT_SECRET_KEY, cfg.SEPAY_API_KEY, cfg.SEPAY_WEBHOOK_TOKEN)
    out.append(Check("Bí mật JWT / webhook SePay không mặc định (BR-SEC-04)", FAIL if problems else OK,
                     "; ".join(problems) if problems else "đã đặt"))
    dev_db = DEV_DATABASE_CREDENTIALS in (cfg.DATABASE_URL or "")
    out.append(Check("DATABASE_URL không dùng tài khoản mặc định", FAIL if dev_db else OK,
                     "đang dùng tài khoản/mật khẩu phát triển" if dev_db else "đã đổi"))
    return out


# --- database (one READ ONLY transaction) ------------------------------------------------------------------------------

async def _count(conn, sql: str) -> int:
    return int((await conn.execute(text(sql))).scalar_one())


async def database_checks(engine: AsyncEngine, cfg: Any, *, expected_head: Optional[str] = None) -> list[Check]:
    out: list[Check] = []
    head = expected_head or alembic_head()
    live = ",".join(f"'{state}'" for state in LIVE_STATES)  # constants from codes.py, not user input
    async with engine.connect() as conn:
        await conn.execute(text("SET TRANSACTION READ ONLY"))  # first statement: the whole check cannot write
        has_table = await _count(conn, "SELECT count(*) FROM information_schema.tables "
                                       "WHERE table_schema = 'public' AND table_name = 'alembic_version'")
        versions = [r[0] for r in (await conn.execute(text("SELECT version_num FROM alembic_version"))).all()] if has_table else []
        if versions == [head]:
            out.append(Check("Migration ở head", OK, head))
        else:
            out.append(Check("Migration ở head", FAIL,
                             f"DB ở {versions or 'chưa có alembic_version'}, mã ở {head}: chạy alembic upgrade head"))
            await conn.rollback()
            return out  # the e-invoice tables may not exist: further counts would only error

        mock_docs = await _count(conn, "SELECT count(*) FROM invoice_einvoices WHERE provider_code = 'MOCK'")
        mock_cfgs = await _count(conn, "SELECT count(*) FROM einvoice_provider_configs WHERE provider_code = 'MOCK'")
        mock_live = await _count(
            conn, "SELECT count(*) FROM einvoice_outbox o JOIN invoice_einvoices e ON e.id = o.einvoice_id "
                  f"WHERE e.provider_code = 'MOCK' AND o.state IN ({live})")
        for label, n in (("chứng từ invoice_einvoices", mock_docs), ("cấu hình einvoice_provider_configs", mock_cfgs),
                         ("dòng outbox đang chạy", mock_live)):
            out.append(Check(f"Không có dòng MOCK: {label}", FAIL if n else OK,
                             f"{n} dòng MOCK: dừng việc bật SePay và báo chủ dự án (ADR mục 9.2)" if n else "0"))

        unknown = await _count(conn, "SELECT count(*) FROM einvoice_outbox WHERE state = 'UNKNOWN'")
        out.append(Check("Chứng từ UNKNOWN chờ người xử lý", WARN if unknown else OK,
                         f"{unknown} dòng: xử lý theo runbook mục 3" if unknown else "0"))

        try:
            ring = keyring_from_values("production", cfg.EINVOICE_SECRET_KEY, cfg.EINVOICE_SECRET_KEY_ID,
                                       cfg.EINVOICE_SECRET_KEYS_OLD)
        except SecretConfigError:
            ring = None  # already reported by config_checks
        if ring is not None:
            async with AsyncSession(bind=conn, expire_on_commit=False) as db:
                report = await audit_keys(db, ring)
            out.append(Check("Mọi khóa SePay đã lưu giải mã được", FAIL if report.undecryptable else OK,
                             f"{report.undecryptable}/{report.total} khóa không giải mã được: sai hoặc mất EINVOICE_SECRET_KEY"
                             if report.undecryptable else f"{report.total} khóa"))
            out.append(Check("Khóa SePay đã xoay hết sang khóa hiện tại", WARN if report.not_current else OK,
                             f"{report.not_current} bản ghi còn khóa cũ: chạy admin_cli rotate-keys"
                             if report.not_current else "đúng"))
        await conn.rollback()
    return out


async def run_checks(engine: AsyncEngine, cfg: Any = None, *, require_production: bool = True,
                     expected_head: Optional[str] = None) -> list[Check]:
    cfg = cfg or settings
    return config_checks(cfg, require_production=require_production) + await database_checks(
        engine, cfg, expected_head=expected_head)


def render(checks: list[Check]) -> str:
    return "\n".join(f"[{c.status:<4}] {c.name}: {c.detail}" for c in checks)


def exit_code(checks: list[Check]) -> int:
    return 1 if any(c.status == FAIL for c in checks) else 0


async def _main(require_production: bool) -> int:
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    try:
        checks = await run_checks(engine, require_production=require_production)
    except Exception as exc:  # connection or driver error: the type is enough, the message could carry the DSN
        print(f"[FAIL] Kết nối cơ sở dữ liệu: {type(exc).__name__}")
        return 1
    finally:
        await engine.dispose()
    print(render(checks))
    code = exit_code(checks)
    print("KẾT QUẢ: " + ("ĐẠT, có thể tiếp tục checklist" if code == 0 else "KHÔNG ĐẠT, chưa được bật SePay prod"))
    return code


def main(argv: Optional[list[str]] = None) -> int:
    parser = argparse.ArgumentParser(description="Kiểm tra chỉ đọc trước khi bật SePay ở production")
    parser.add_argument("--allow-non-production", action="store_true",
                        help="cho phép chạy ở môi trường khác production (chỉ để thử; ENVIRONMENT thành cảnh báo)")
    args = parser.parse_args(argv)
    return asyncio.run(_main(require_production=not args.allow_non_production))


if __name__ == "__main__":
    sys.exit(main())

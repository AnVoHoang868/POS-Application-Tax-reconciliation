"""account_transfer_once

SEC-M9-01: POST /accounts/transfer posted the same transfer id several times when requests ran in parallel
(each saw "no existing row" before the other committed). The service now looks the id up again after locking both
accounts; this revision adds the database guarantee: at most one ledger row per (ref_id, account) for
ref_type = 'ACCOUNT_TRANSFER' (partial unique index, so no other ledger rows are affected).

Stops (nothing changed) if existing data already contains the same transfer id twice on one account, listing the
groups, because the index cannot be built over duplicated money movements: the operator must review them first.
If the DB was built with create_all (index already present) the creation step is skipped.

Locking note: CREATE UNIQUE INDEX (not CONCURRENTLY) blocks writes to account_transactions while it builds.

Revision ID: j4f6b8d0e2a4
Revises: i3e5a7c9d1f3
Create Date: 2026-10-29 09:00:00.000000
"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


revision: str = "j4f6b8d0e2a4"
down_revision: Union[str, None] = "i3e5a7c9d1f3"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

INDEX = "uq_account_txn_transfer_once"

_DUPLICATES = """
SELECT ref_id::text AS ref_id, account_id::text AS account_id, count(*) AS n,
       array_agg(id::text ORDER BY occurred_at, id) AS ids
FROM account_transactions WHERE ref_type = 'ACCOUNT_TRANSFER'
GROUP BY ref_id, account_id HAVING count(*) > 1
ORDER BY n DESC, ref_id
"""


def upgrade() -> None:
    bind = op.get_bind()
    if "account_transactions" not in sa.inspect(bind).get_table_names():
        return
    exists = bind.execute(sa.text(
        "SELECT 1 FROM pg_indexes WHERE schemaname = current_schema() AND indexname = :n"), {"n": INDEX}).first()
    if exists:
        return
    dups = bind.execute(sa.text(_DUPLICATES)).fetchall()
    if dups:
        lines = [f"    transfer {r.ref_id}, account {r.account_id}: {r.n} rows ({', '.join(r.ids)})" for r in dups[:10]]
        raise RuntimeError(
            f"Không thể thêm chỉ mục chống ghi lặp chuyển quỹ: {len(dups)} nhóm đã bị ghi lặp trong sổ cái "
            "(cùng id chuyển quỹ, cùng tài khoản).\n" + "\n".join(lines) +
            "\nCần rà soát và điều chỉnh sổ quỹ (không tự xóa dòng sổ cái) rồi chạy lại. Chưa có thay đổi nào được áp dụng.")
    op.execute(f"CREATE UNIQUE INDEX {INDEX} ON account_transactions (ref_type, ref_id, account_id) "
               "WHERE ref_type = 'ACCOUNT_TRANSFER'")


def downgrade() -> None:
    op.execute(f"DROP INDEX IF EXISTS {INDEX}")

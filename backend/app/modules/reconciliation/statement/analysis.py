"""One pure, synchronous pass over an uploaded statement (no DB, no clock): read -> extract -> account check ->
normalise -> source ids -> integrity. Raises AppError for whole-file rejections (including rows whose money cannot
be read); row-level format problems that do not touch money stay in the rows."""
from __future__ import annotations

from dataclasses import dataclass, field
from enum import StrEnum
from typing import Optional

from app.modules.reconciliation.statement import dedup, engine, integrity, normalize, reader
from app.modules.reconciliation.statement.integrity import BalanceCheck
from app.modules.reconciliation.statement.normalize import NormalizedRow


class PreviewWarning(StrEnum):
    ACCOUNT_NUMBER_NOT_IN_FILE = "ACCOUNT_NUMBER_NOT_IN_FILE"
    BALANCE_CHECK_SKIPPED = "BALANCE_CHECK_SKIPPED"


@dataclass
class StatementAnalysis:
    profile_code: str
    provider: str
    rows: list[NormalizedRow]
    integrity: integrity.IntegrityResult
    warnings: list[PreviewWarning] = field(default_factory=list)


def analyze(data: bytes, account_number: Optional[str],
            override: Optional[engine.MappingOverride] = None,
            saved: Optional[engine.MappingOverride] = None) -> StatementAnalysis:
    """`override`: the mapping of the request; `saved`: the account configuration (used only when no profile is
    recognised and the request sent no mapping, D-02)."""
    grid = reader.read_grid(data)
    draft = engine.extract(grid, override, saved)
    in_file = integrity.check_account_number(draft, account_number)
    rows = normalize.normalize(draft)
    dedup.assign_source_ids(rows)
    result = integrity.check_balances(draft, rows)
    warnings: list[PreviewWarning] = []
    if not in_file:
        warnings.append(PreviewWarning.ACCOUNT_NUMBER_NOT_IN_FILE)
    if result.balance_check is BalanceCheck.SKIPPED:
        warnings.append(PreviewWarning.BALANCE_CHECK_SKIPPED)
    return StatementAnalysis(draft.profile.code, draft.profile.provider, rows, result, warnings)

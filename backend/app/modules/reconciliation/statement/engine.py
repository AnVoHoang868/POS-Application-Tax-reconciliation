"""Shared extraction engine: grid + profile -> StatementDraft (ADR-M10-0001 D-01, section 4).

Finds the header row by column NAMES (BR-M10-02), reads label rows (opening / closing balance, totals) by label text,
takes the account number with a profile regex, and splits the data region from header / footer noise. It does not
interpret money or time (see `normalize`) and knows nothing about any single bank: every bank difference is data in
a `BankProfile`.

Row classification (`_classify_row`) never drops a row that could be a transaction: a row without a usable date that
carries money and no text is only treated as an unlabeled totals line when no dated row follows it (otherwise it is
a data row with a bad date and shows up in `invalid_rows`, its money still feeding the integrity checks).
"""
from __future__ import annotations

import dataclasses
import re
from dataclasses import dataclass, field
from enum import Enum, auto
from functools import partial
from typing import Any, Optional

from app.modules.reconciliation.statement import profiles as registry
from app.modules.reconciliation.statement.amount_modes import AMOUNT_MODES
from app.modules.reconciliation.statement.errors import file_invalid, file_too_large, mapping_required
from app.modules.reconciliation.statement.profiles.base import (
    AmountMode, BankProfile, Field, LabelRule, ValuePlace, fold,
)
from app.modules.reconciliation.statement.reader import MAX_DATA_ROWS, Grid
from app.modules.reconciliation.statement.values import (
    DATE_FORMATS, MoneyError, is_blank, last_number_token, parse_datetime, parse_money,
)

SIGNATURE_SCAN_ROWS = 30
MAX_HEADER_LABELS = 30
MAX_HEADER_LABEL_CHARS = 60
HEADER_GUESS_FIRST_DATED_SCAN = 200   # rows searched for the first dated row
HEADER_GUESS_LOOKBACK_ROWS = 4        # header candidate rows right above the first dated row
HEADER_GUESS_FALLBACK_ROWS = 100      # without a dated row: candidate rows among the first rows
HEADER_GUESS_MIN_LABELS = 3           # fewer labels than this = not a header row
LABEL_CELL_CHARS = 200                 # only the first characters of a cell are folded for label matching (M10-3)
HEADER_LABEL_LONG_DIGITS = re.compile(r"\d{6,}")   # account / phone / reference numbers are never header labels


@dataclass(frozen=True)
class MappingOverride:
    """What the administrator may choose in `mapping` (ADR D-02). All parts optional."""
    profile_code: Optional[str] = None
    columns: dict[Field, str] = field(default_factory=dict)      # standard field -> header label
    date_formats: Optional[tuple[str, ...]] = None
    amount_mode: Optional[AmountMode] = None
    thousand_separator: Optional[str] = None


@dataclass
class DraftRow:
    row_no: int                       # 1-based sheet row
    cells: dict[Field, Any]


@dataclass
class StatementDraft:
    profile: BankProfile              # effective profile (mapping applied)
    header_row_no: int
    account_number: Optional[str]     # digits only, as found in the file
    opening_balance: Optional[int]
    closing_balance: Optional[int]
    total_debit: Optional[int]
    total_credit: Optional[int]
    rows: list[DraftRow]


@dataclass
class _LabelState:
    """Values found on label rows. The first value wins for each slot."""
    opening: Optional[int] = None
    closing: Optional[int] = None
    total_debit: Optional[int] = None
    total_credit: Optional[int] = None

    def set_totals(self, debit: Optional[int], credit: Optional[int]) -> None:
        if self.total_debit is not None or self.total_credit is not None:
            return
        if debit is None and credit is None:
            return
        self.total_debit, self.total_credit = debit or 0, credit or 0


@dataclass(frozen=True)
class _Layout:
    """Resolved header: the effective profile plus where its columns are."""
    profile: BankProfile
    cols: dict[Field, int]
    header_idx: int

    @property
    def sep(self) -> str:
        return self.profile.thousand_separator

    @property
    def date_idx(self) -> int:
        return self.cols[Field.DATE]

    @property
    def money_idx(self) -> list[int]:
        return [self.cols[f] for f in AMOUNT_MODES[self.profile.amount_mode].money_fields]


class _RowKind(Enum):
    SKIP = auto()          # header noise, label row (already recorded), note / signature line
    STOP = auto()          # footer: end of the data region
    DATA = auto()
    MAYBE_TOTALS = auto()  # no date, money only: totals line unless a dated row follows


def _fold_cell(cell: Any) -> str:
    """Folded label text of a cell, cut BEFORE folding so a 2,000-character cell never costs a full NFD pass."""
    return fold(cell[:LABEL_CELL_CHARS] if isinstance(cell, str) else cell)


def _row_text(row: list[Any]) -> str:
    return " ".join(t for t in (_fold_cell(c) for c in row) if t)


def recognize_profile(grid: Grid) -> Optional[BankProfile]:
    """Signature recognition: the first named profile whose every signature appears in the first 30 rows, else None."""
    text = " ".join(_row_text(r) for r in grid[:SIGNATURE_SCAN_ROWS])
    for profile in registry.PROFILES:
        if profile.signatures and all(sig in text for sig in profile.signatures):
            return profile
    return None


def detect_profile(grid: Grid) -> BankProfile:
    """Signature recognition with GENERIC as the fallback."""
    return recognize_profile(grid) or registry.GENERIC


def apply_override(profile: BankProfile, override: Optional[MappingOverride]) -> BankProfile:
    if override is None:
        return profile
    columns = dict(profile.columns)
    for fld, label in override.columns.items():
        columns[fld] = (fold(label),)
    changes: dict[str, Any] = {"columns": columns}
    if override.date_formats is not None:
        changes["date_formats"] = override.date_formats
    if override.amount_mode is not None:
        changes["amount_mode"] = override.amount_mode
    if override.thousand_separator is not None:
        changes["thousand_separator"] = override.thousand_separator
    return dataclasses.replace(profile, **changes)


def _alias_matches(alias: str, cell_text: str) -> bool:
    if alias.startswith("="):
        return cell_text == alias[1:]
    return cell_text == alias or alias in cell_text


def _match_columns(row: list[Any], profile: BankProfile) -> dict[Field, int]:
    folded = [_fold_cell(c) for c in row]
    wanted = set(AMOUNT_MODES[profile.amount_mode].header_fields)
    skip = {Field.DEBIT, Field.CREDIT, Field.AMOUNT, Field.DIRECTION} - wanted
    order = [f for f in Field if f not in skip]  # COUNTERPARTY_NAME precedes COUNTERPARTY_ACCOUNT (enum order)
    found: dict[Field, int] = {}
    used: set[int] = set()
    for fld in order:
        for alias in profile.columns.get(fld, ()):
            hit = next((i for i, t in enumerate(folded) if t and i not in used and _alias_matches(alias, t)), None)
            if hit is not None:
                found[fld] = hit
                used.add(hit)
                break
    return found


def _find_header(grid: Grid, profile: BankProfile) -> tuple[int, dict[Field, int]]:
    needed = tuple(profile.header.required) + AMOUNT_MODES[profile.amount_mode].header_fields
    for idx, row in enumerate(grid[: profile.header.max_scan_rows]):
        if not row:
            continue
        cols = _match_columns(row, profile)
        if all(f in cols for f in needed):
            return idx, cols
    raise mapping_required(profile.code, [f.value for f in needed], _guess_header_labels(grid))


def _is_header_label(cell: Any) -> bool:
    """A cell that may be shown to the administrator as a column name: short text that is not a number, a date or a
    long digit string (account / phone / reference numbers)."""
    if not isinstance(cell, str):
        return False
    text = cell.strip()
    if not text or len(text) > MAX_HEADER_LABEL_CHARS or HEADER_LABEL_LONG_DIGITS.search(text):
        return False
    if parse_datetime(text, tuple(DATE_FORMATS)) is not None:
        return False
    try:
        return parse_money(text) is None and any(ch.isalpha() for ch in text)
    except MoneyError:
        return any(ch.isalpha() for ch in text)


def _guess_header_labels(grid: Grid) -> list[str]:
    """Header LABELS only (never data values) so the administrator can map columns. Labels come from ONE row, the
    header candidate: the text-heavy row just above the first dated row, else the text-heavy row among the first
    rows. Numbers, dates and strings with 6+ consecutive digits are never returned."""
    all_formats = tuple(DATE_FORMATS)
    first_dated = next((i for i, row in enumerate(grid[:HEADER_GUESS_FIRST_DATED_SCAN])
                        if any(parse_datetime(c, all_formats) is not None for c in row)), None)
    if first_dated is not None:
        window = range(max(0, first_dated - HEADER_GUESS_LOOKBACK_ROWS), first_dated)
    else:
        window = range(min(len(grid), HEADER_GUESS_FALLBACK_ROWS))
    best: list[str] = []
    for i in window:
        candidate = [str(c).strip() for c in grid[i] if _is_header_label(c)]
        if len(candidate) > len(best):
            best = candidate
    if len(best) < HEADER_GUESS_MIN_LABELS:
        return []
    out: list[str] = []
    for label in best:
        label = re.sub(r"\s+", " ", label)
        if label not in out:
            out.append(label)
    return out[:MAX_HEADER_LABELS]


def _numeric_cell(cell: Any, sep: str) -> Optional[int]:
    try:
        return parse_money(cell, sep)
    except MoneyError:
        return None


def _cell(row: list[Any], idx: Optional[int]) -> Any:
    return row[idx] if idx is not None and idx < len(row) else None


def _has_label(rule: LabelRule, folded_text: str) -> bool:
    return any(lab in folded_text for lab in rule.labels)


def _same_cell_value(rule: LabelRule, row: list[Any], sep: str, excluded: tuple[str, ...] = ()) -> Optional[int]:
    """Number inside the cell that carries the rule's label ("Opening Balance: 1,409,651 VND"). Cells that also
    carry an `excluded` label are skipped (a cell holding both the opening and the closing label is ambiguous)."""
    for cell in row:
        if not isinstance(cell, str):
            continue
        folded = _fold_cell(cell)
        if not _has_label(rule, folded) or any(lab in folded for lab in excluded):
            continue
        token = last_number_token(cell)
        if token is not None:
            value = _numeric_cell(token, sep)
            if value is not None:
                return value
    return None


def _column_value(rule: LabelRule, row: list[Any], cols: dict[Field, int], sep: str) -> Optional[int]:
    idx = cols.get(rule.column_field) if rule.column_field is not None else None
    if idx is not None and idx < len(row):
        return _numeric_cell(row[idx], sep)
    return None


def _last_numeric_value(row: list[Any], sep: str) -> Optional[int]:
    for cell in reversed(row):
        if not isinstance(cell, str) and not is_blank(cell):
            value = _numeric_cell(cell, sep)
            if value is not None:
                return value
    return None


def _label_value(rule: LabelRule, row: list[Any], cols: dict[Field, int], sep: str) -> int:
    """Value of a label row: by the rule's primary place, then the other place, then the last numeric cell."""
    same_cell = partial(_same_cell_value, rule, row, sep)
    column = partial(_column_value, rule, row, cols, sep)
    order = (same_cell, column) if rule.place is ValuePlace.SAME_CELL_REGEX else (column, same_cell)
    for getter in (*order, partial(_last_numeric_value, row, sep)):
        value = getter()
        if value is not None:
            return value
    raise file_invalid("BALANCE_LABEL_UNREADABLE")


def _record_balance_labels(row: list[Any], text: str, layout: _Layout, state: _LabelState) -> bool:
    """Record opening / closing balance from a label row. True when the row is a balance label row.

    A row that carries BOTH labels needs two distinct values, each inside its own cell; anything else is
    ambiguous (the same number would be read twice) and rejects the file (BALANCE_LABEL_AMBIGUOUS)."""
    profile = layout.profile
    slots = [(name, rule) for name, rule in (("opening", profile.opening_balance), ("closing", profile.closing_balance))
             if rule is not None and _has_label(rule, text)]
    if not slots:
        return False
    for name, rule in slots:
        if len(slots) == 2:
            other = next(r for n, r in slots if n != name)
            value = _same_cell_value(rule, row, layout.sep, excluded=other.labels)
            if value is None:
                raise file_invalid("BALANCE_LABEL_AMBIGUOUS")
        else:
            value = _label_value(rule, row, layout.cols, layout.sep)
        if getattr(state, name) is None:
            setattr(state, name, value)
    return True


def _record_totals(row: list[Any], layout: _Layout, state: _LabelState) -> None:
    debit = _numeric_cell(_cell(row, layout.cols.get(Field.DEBIT)), layout.sep)
    credit = _numeric_cell(_cell(row, layout.cols.get(Field.CREDIT)), layout.sep)
    state.set_totals(debit, credit)


def _find_account_number(grid: Grid, profile: BankProfile, header_idx: int) -> Optional[str]:
    if profile.account_number is None:
        return None
    pattern = re.compile(profile.account_number.pattern)
    for row in grid[:header_idx]:
        match = pattern.search(_row_text(row))
        if match:
            return match.group(1)
    return None


def _scan_preamble(grid: Grid, layout: _Layout, state: _LabelState) -> None:
    """Rows above the header: opening / closing sentences can live there (MB: "Opening Balance: ... VND")."""
    for row in grid[:layout.header_idx]:
        if row:
            _record_balance_labels(row, _row_text(row), layout, state)


def _classify_row(row: list[Any], idx: int, layout: _Layout, state: _LabelState) -> _RowKind:
    profile = layout.profile
    date_cell = _cell(row, layout.date_idx)
    if parse_datetime(date_cell, profile.date_formats) is not None:
        return _RowKind.DATA  # a dated row is a transaction: no label text is needed (cheap on 5,000 rows)
    text = _row_text(row)
    has_money = any(not is_blank(_cell(row, i)) for i in layout.money_idx)
    header = profile.header
    if (idx - layout.header_idx <= header.subheader_window
            and sum(tok in text for tok in header.subheader_tokens) >= header.subheader_min_tokens):
        return _RowKind.SKIP  # bilingual second header line
    if any(stop in text for stop in profile.footer_stop):
        return _RowKind.STOP
    if _record_balance_labels(row, text, layout, state):
        return _RowKind.SKIP
    if profile.totals_row is not None and _has_label(profile.totals_row, text):
        _record_totals(row, layout, state)
        return _RowKind.SKIP
    content_blank = is_blank(_cell(row, layout.cols.get(Field.CONTENT)))
    source_blank = is_blank(_cell(row, layout.cols.get(Field.SOURCE_ID)))
    if has_money and content_blank and source_blank:
        return _RowKind.MAYBE_TOTALS
    if not has_money and (is_blank(date_cell) or source_blank):
        return _RowKind.SKIP  # signature / note line
    return _RowKind.DATA


def choose_mapping(grid: Grid, override: Optional[MappingOverride],
                   saved: Optional[MappingOverride]) -> tuple[Optional[BankProfile], Optional[MappingOverride]]:
    """ADR-M10-0001 D-02, in this order: the mapping of the request, the profile recognised by its signature, the
    configuration saved for the account (only when no signature is recognised), else GENERIC with its default names
    (which raises IMPORT_MAPPING_REQUIRED when the header is not found). Returns (base profile, override to apply)."""
    if override is not None:
        return (registry.get(override.profile_code) if override.profile_code else detect_profile(grid)), override
    recognised = recognize_profile(grid)
    if recognised is not None:
        return recognised, None
    if saved is not None:
        return (registry.get(saved.profile_code) if saved.profile_code else registry.GENERIC), saved
    return registry.GENERIC, None


def extract(grid: Grid, override: Optional[MappingOverride] = None,
            saved: Optional[MappingOverride] = None) -> StatementDraft:
    base, override = choose_mapping(grid, override, saved)
    profile = apply_override(base or registry.GENERIC, override)
    header_idx, cols = _find_header(grid, profile)
    layout = _Layout(profile, cols, header_idx)
    state = _LabelState()
    rows: list[DraftRow] = []
    pending: list[tuple[int, list[Any]]] = []   # undated money-only rows, decided when we know what follows

    def add(idx: int, row: list[Any]) -> None:
        rows.append(DraftRow(idx + 1, {f: _cell(row, i) for f, i in cols.items()}))
        if len(rows) > MAX_DATA_ROWS:
            raise file_too_large("ROW_COUNT", max_rows=MAX_DATA_ROWS)

    _scan_preamble(grid, layout, state)
    for idx in range(header_idx + 1, len(grid)):
        row = grid[idx]
        if not row:
            continue
        kind = _classify_row(row, idx, layout, state)
        if kind is _RowKind.STOP:
            break
        if kind is _RowKind.MAYBE_TOTALS:
            pending.append((idx, row))
        elif kind is _RowKind.DATA:
            for p_idx, p_row in pending:   # a transaction follows: those lines were data rows with a bad date
                add(p_idx, p_row)
            pending.clear()
            add(idx, row)
    if pending and profile.amount_mode is AmountMode.DEBIT_CREDIT_COLUMNS:
        _record_totals(pending[0][1], layout, state)   # unlabeled totals line at the end: amounts only

    return StatementDraft(
        profile=profile, header_row_no=header_idx + 1,
        account_number=_find_account_number(grid, profile, header_idx),
        opening_balance=state.opening, closing_balance=state.closing,
        total_debit=state.total_debit, total_credit=state.total_credit, rows=rows,
    )

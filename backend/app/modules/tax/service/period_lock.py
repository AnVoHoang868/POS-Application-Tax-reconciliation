"""Closed tax period guard: the implementation lives in the neutral `app.services.tax_period_lock` (also used by the
expenses module). Re-exported here for the tax service code."""
from app.services.tax_period_lock import ensure_quarter_open, ensure_year_open, is_quarter_locked, is_year_locked

__all__ = ["ensure_quarter_open", "ensure_year_open", "is_quarter_locked", "is_year_locked"]

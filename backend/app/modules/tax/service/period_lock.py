"""Closed tax period guard: the implementation lives in the neutral `app.services.tax_period_lock` (also used by the
expenses module). Re-exported here for the tax service code."""
from app.services.tax_period_lock import ensure_quarter_open, is_quarter_locked

__all__ = ["ensure_quarter_open", "is_quarter_locked"]

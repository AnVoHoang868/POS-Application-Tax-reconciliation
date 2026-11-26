"""Error type of the mock. Body shape: {"code", "message", ...extra}."""
from __future__ import annotations

from typing import Any


class MockError(Exception):
    def __init__(self, status_code: int, code: str, message: str, **extra: Any):
        self.status_code = status_code
        self.body = {"code": code, "message": message, **extra}
        super().__init__(message)

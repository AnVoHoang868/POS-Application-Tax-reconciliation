"""Runtime settings, read from the environment. The default key is a development value only."""
from __future__ import annotations

import os
from dataclasses import dataclass

DEV_API_KEY = "dev-einvoice-mock-key"
MAX_BODY_BYTES = 256 * 1024  # an invoice with hundreds of lines is far smaller; bigger bodies are refused with 413


@dataclass(frozen=True)
class Settings:
    api_key: str
    db_path: str


def load_settings() -> Settings:
    """Refuses to start with the development key unless `MOCK_ALLOW_DEV_KEY=1` (the dev compose file sets it), so a
    deployment that forgot `MOCK_API_KEY` fails loudly instead of running with a public key."""
    api_key = os.environ.get("MOCK_API_KEY") or DEV_API_KEY
    if api_key == DEV_API_KEY and os.environ.get("MOCK_ALLOW_DEV_KEY") != "1":
        raise RuntimeError("MOCK_API_KEY riêng bắt buộc (khóa dev chỉ dùng được khi đặt MOCK_ALLOW_DEV_KEY=1)")
    return Settings(api_key=api_key, db_path=os.environ.get("MOCK_DB_PATH") or "/data/mock.db")

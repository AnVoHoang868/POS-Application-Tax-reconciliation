"""Chặn chạy pytest vào DB dev: test tạo bảng, ghi dữ liệu và (một số test) tạo thêm DB."""
from __future__ import annotations

from sqlalchemy.engine import make_url

# DB tạm của scripts/run_tests.sh (m11_<timestamp>) và DB test thủ công của dự án (postax_test, tài liệu test).
SAFE_PREFIXES = ("m11_",)
SAFE_NAMES = frozenset({"postax_test"})


def database_name_is_test_safe(database_url: str) -> bool:
    """True chỉ khi tên DB là DB test. `postax_db` (DB dev) và tên rỗng bị từ chối."""
    name = make_url(database_url).database or ""
    return name in SAFE_NAMES or name.startswith(SAFE_PREFIXES)

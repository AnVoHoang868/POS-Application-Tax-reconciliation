"""Chuẩn hóa và lọc chuỗi nhập (SEC-M9-04): NFC, cắt khoảng trắng, từ chối ký tự điều khiển và ký tự bidi/ẩn."""
from __future__ import annotations

import unicodedata
from typing import Optional

# Ký tự định dạng ẩn / bidi dễ dùng để giả mạo tên hiển thị
_FORBIDDEN_RANGES = ((0x200B, 0x200F), (0x202A, 0x202E), (0x2066, 0x2069), (0xFEFF, 0xFEFF))


def _forbidden(ch: str, allow_newline: bool) -> bool:
    code = ord(ch)
    if any(lo <= code <= hi for lo, hi in _FORBIDDEN_RANGES):
        return True
    if unicodedata.category(ch) == "Cc":  # gồm NUL, tab, CR; chỉ cho phép "\n" khi allow_newline
        return not (allow_newline and ch == "\n")
    return False


def clean_text(value: Optional[str], *, allow_newline: bool = False) -> Optional[str]:
    """NFC + cắt khoảng trắng hai đầu; rỗng -> None. Ném ValueError (Pydantic -> 400 VALIDATION_FAILED)
    nếu có ký tự điều khiển (trừ xuống dòng khi được phép) hoặc ký tự bidi/ẩn."""
    if value is None:
        return None
    out = unicodedata.normalize("NFC", value)
    if allow_newline:
        # dán từ Windows: CRLF và CR đơn thành LF (M9-OBS-02)
        out = out.replace("\r\n", "\n").replace("\r", "\n")
    if any(_forbidden(ch, allow_newline) for ch in out):
        raise ValueError("contains control or invisible formatting characters")
    out = out.strip()
    return out or None

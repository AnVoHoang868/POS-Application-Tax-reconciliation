"""Tìm kiếm chuỗi con bằng ILIKE: ký tự đại diện trong từ khóa được hiểu theo nghĩa đen."""
import re

from sqlalchemy import func

LIKE_ESCAPE = "\\"


def contains_pattern(keyword: str) -> str:
    """'%từ khóa%' với %, _ và \\ đã escape; dùng kèm `.ilike(pattern, escape=LIKE_ESCAPE)`."""
    esc = keyword.strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
    return f"%{esc}%"


def unaccent_word_match(column, word: str):
    """True when some word of the column's text starts with `word`, ignoring case and Vietnamese diacritics:
    "sua" finds "Sữa tươi", while "an" does not find "nành".

    Looser than an exact match ("dau" finds both "dầu" and "đậu"), so use it as the fallback after an
    accent-sensitive match found nothing. Both sides go through Postgres `unaccent()` (extension created by
    migration c0e2a4b6d8f1), which handles precomposed and combining-mark text alike. Not index-backed: meant for
    per-store lists of a few thousand rows.
    """
    return func.unaccent(column).op("~*")(func.unaccent(r"\m" + re.escape(word.strip())))

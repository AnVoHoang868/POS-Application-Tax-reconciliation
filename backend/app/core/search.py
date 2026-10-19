"""Tìm kiếm chuỗi con bằng ILIKE: ký tự đại diện trong từ khóa được hiểu theo nghĩa đen."""

LIKE_ESCAPE = "\\"


def contains_pattern(keyword: str) -> str:
    """'%từ khóa%' với %, _ và \\ đã escape; dùng kèm `.ilike(pattern, escape=LIKE_ESCAPE)`."""
    esc = keyword.strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
    return f"%{esc}%"

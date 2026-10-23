package com.pos.tax.reconciliation.core.util

import java.text.Normalizer

private val COMBINING_MARKS = Regex("\\p{Mn}+")

/**
 * Khóa tìm kiếm: chữ thường, bỏ dấu tiếng Việt (đ → d), gọn khoảng trắng.
 * SQLite `LIKE` chỉ không phân biệt hoa thường với ASCII nên bộ đệm tìm trên khóa này.
 */
fun String.toSearchKey(): String =
    Normalizer.normalize(this.trim().lowercase(), Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .replace('đ', 'd')
        .replace(Regex("\\s+"), " ")

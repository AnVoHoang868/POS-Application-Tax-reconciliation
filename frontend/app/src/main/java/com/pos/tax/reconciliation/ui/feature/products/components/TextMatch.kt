package com.pos.tax.reconciliation.ui.feature.products.components

import java.text.Normalizer

private val COMBINING_MARKS = Regex("\\p{M}+")

/** Bỏ dấu tiếng Việt và hạ chữ thường để tìm kiếm "sac" vẫn khớp "Sạc". */
internal fun String.foldForSearch(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .replace('đ', 'd').replace('Đ', 'd')
        .lowercase()

/** Chuỗi này có chứa [query] (không phân biệt hoa thường và dấu) hay không. Truy vấn trống luôn khớp. */
internal fun String.matchesSearch(query: String): Boolean {
    val q = query.trim()
    return q.isEmpty() || foldForSearch().contains(q.foldForSearch())
}

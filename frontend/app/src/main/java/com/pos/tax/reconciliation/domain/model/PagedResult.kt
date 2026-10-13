package com.pos.tax.reconciliation.domain.model

/** Một trang kết quả phân trang theo cursor. */
data class PagedResult<T>(
    val items: List<T>,
    val nextCursor: String?,
    val total: Long?
)

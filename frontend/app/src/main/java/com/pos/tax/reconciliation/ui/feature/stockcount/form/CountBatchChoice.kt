package com.pos.tax.reconciliation.ui.feature.stockcount.form

/** Một lô để chọn khi đếm. Cố ý không có số tồn: người đếm không được thấy tồn hệ thống (đếm mù). */
data class CountBatchChoice(
    val id: String,
    val code: String,
    /** Ngày hết hạn dạng yyyy-MM-dd; null khi lô lấy từ dòng đã lưu (máy chủ không trả kèm hạn dùng). */
    val expiryDate: String?
)

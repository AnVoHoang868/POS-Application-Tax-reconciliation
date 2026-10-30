package com.pos.tax.reconciliation.core.share

/**
 * Tùy chọn vẽ ảnh bảo hành do tầng UI cấp (core/share không import ui): màu trạng thái dạng ARGB, tên cửa hàng nếu
 * có, thời điểm của dữ liệu và cờ "chỉ biết lúc xem" khi làm mới thất bại.
 */
data class WarrantyShareColors(val active: Int, val expiring: Int, val returned: Int, val neutral: Int)

data class WarrantyShareOptions(
    val colors: WarrantyShareColors,
    val asOfMillis: Long,
    val viewedOnly: Boolean = false,
    val storeName: String? = null
)

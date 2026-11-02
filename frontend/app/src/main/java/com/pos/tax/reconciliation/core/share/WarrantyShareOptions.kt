package com.pos.tax.reconciliation.core.share

/**
 * Tùy chọn vẽ ảnh bảo hành do tầng UI cấp (core/share không import ui): màu dạng ARGB lấy từ token bản sáng (ảnh luôn
 * nền sáng): chữ và nền tonal của huy hiệu từng trạng thái, chữ chính, chữ mờ, đường kẻ, nền ảnh. Kèm tên cửa hàng
 * nếu có, thời điểm của dữ liệu và cờ "chỉ biết lúc xem" khi làm mới thất bại.
 */
data class WarrantyShareColors(
    val active: Int,
    val expiring: Int,
    val returned: Int,
    val neutral: Int,
    val activeContainer: Int,
    val expiringContainer: Int,
    val returnedContainer: Int,
    val neutralContainer: Int,
    val ink: Int,
    val muted: Int,
    val rule: Int,
    val background: Int
)

data class WarrantyShareOptions(
    val colors: WarrantyShareColors,
    val asOfMillis: Long,
    val viewedOnly: Boolean = false,
    val storeName: String? = null
)

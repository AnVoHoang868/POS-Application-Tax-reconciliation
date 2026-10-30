package com.pos.tax.reconciliation.domain.model.warranty

/** Trạng thái bảo hành do máy chủ trả (m6-spec mục 4); ứng dụng không tự tính lại. */
enum class WarrantyStatus(val code: String) {
    ACTIVE("ACTIVE"), EXPIRING("EXPIRING"), EXPIRED("EXPIRED"), RETURNED("RETURNED"), NO_WARRANTY("NO_WARRANTY");

    companion object {
        /** Giá trị lạ (máy chủ thêm sau) rơi về NO_WARRANTY để không hiện "còn bảo hành" sai. */
        fun fromCode(code: String?): WarrantyStatus = entries.firstOrNull { it.code == code } ?: NO_WARRANTY
    }
}

enum class WarrantyMatchType {
    SERIAL, INVOICE_CODE, PHONE;

    companion object {
        fun fromCode(code: String?): WarrantyMatchType? = entries.firstOrNull { it.name == code }
    }
}

data class WarrantyCustomer(val id: String, val name: String, val phone: String?, val isDeleted: Boolean)

/**
 * Một máy đã bán. Chỉ mang các trường của allow-list (BR-M6-17); không có giá, tồn, thanh toán.
 * Ngày là chuỗi ISO UTC của máy chủ; hiển thị đổi sang ngày giờ Việt Nam.
 */
data class WarrantyItem(
    val invoiceDetailId: String,
    val invoiceCode: String,
    val soldAt: String,
    val productName: String,
    val serial: String,
    val comboParentProductName: String?,
    val warrantyDays: Int,
    val warrantyEndDate: String?,
    val status: WarrantyStatus,
    val daysRemaining: Int?,
    val customer: WarrantyCustomer?,
    val matchType: WarrantyMatchType? = null
)

/** Chế độ duyệt: một trạng thái (ba tab hoặc hai chip phụ). */
enum class WarrantyBrowse(val status: WarrantyStatus) {
    ACTIVE(WarrantyStatus.ACTIVE), EXPIRING(WarrantyStatus.EXPIRING), EXPIRED(WarrantyStatus.EXPIRED),
    RETURNED(WarrantyStatus.RETURNED), NO_WARRANTY(WarrantyStatus.NO_WARRANTY)
}

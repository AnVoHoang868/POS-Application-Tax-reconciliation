package com.pos.tax.reconciliation.domain.model.notification

/** Loại sự kiện thông báo (khớp `event_type` của máy chủ). Loại lạ từ bản máy chủ mới rơi vào [UNKNOWN]. */
enum class NotificationEvent(val code: String) {
    RETURN_PENDING("RETURN_PENDING"),
    RETURN_APPROVED("RETURN_APPROVED"),
    RETURN_REJECTED("RETURN_REJECTED"),
    STOCK_COUNT_PENDING("STOCK_COUNT_PENDING"),
    STOCK_COUNT_APPROVED("STOCK_COUNT_APPROVED"),
    STOCK_COUNT_CANCELLED("STOCK_COUNT_CANCELLED"),
    BANK_TRANSFER_REVIEW("BANK_TRANSFER_REVIEW"),
    TAX_NEAR_EXEMPT("TAX_NEAR_EXEMPT"),
    TAX_EXEMPT_EXCEEDED("TAX_EXEMPT_EXCEEDED"),
    TAX_EINVOICE_DUE_SOON("TAX_EINVOICE_DUE_SOON"),
    TAX_EINVOICE_OVERDUE("TAX_EINVOICE_OVERDUE"),
    TAX_REVENUE_BACK_UNDER("TAX_REVENUE_BACK_UNDER"),
    UNKNOWN("UNKNOWN");

    companion object {
        fun fromCode(code: String?): NotificationEvent = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

data class AppNotification(
    val id: String,
    val event: NotificationEvent,
    val entityType: String?,
    val entityId: String?,
    /** Tiêu đề và nội dung do máy chủ gửi: chỉ dùng khi loại sự kiện chưa biết (màn hình dịch cục bộ theo [event]). */
    val title: String,
    val body: String,
    /** ISO-8601 UTC. */
    val createdAt: String,
    val isRead: Boolean
)

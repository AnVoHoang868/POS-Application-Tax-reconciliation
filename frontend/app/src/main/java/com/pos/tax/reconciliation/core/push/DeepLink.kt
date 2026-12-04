package com.pos.tax.reconciliation.core.push

import com.pos.tax.reconciliation.domain.model.notification.NotificationEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Đích mở từ một thông báo đẩy của hệ thống (đọc từ extras của Intent). */
data class DeepLink(
    val event: NotificationEvent,
    val entityId: String?,
    val notificationId: String?
) {
    companion object {
        const val EXTRA_EVENT = "event"
        const val EXTRA_ENTITY_ID = "entity_id"
        const val EXTRA_NOTIFICATION_ID = "notification_id"

        /** Từ extras thô; null nếu Intent không phải từ thông báo của ứng dụng. Thuần Kotlin để kiểm thử. */
        fun fromExtras(extras: Map<String, String?>): DeepLink? {
            val event = extras[EXTRA_EVENT] ?: return null
            return DeepLink(
                event = NotificationEvent.fromCode(event),
                entityId = extras[EXTRA_ENTITY_ID]?.takeIf { it.isNotBlank() },
                notificationId = extras[EXTRA_NOTIFICATION_ID]?.takeIf { it.isNotBlank() }
            )
        }
    }
}

/**
 * Kho "liên kết chờ": [MainActivity] đặt vào khi bấm thông báo đẩy, đồ thị điều hướng lấy ra đúng một lần khi đã đăng
 * nhập. Chưa đăng nhập thì liên kết được giữ lại cho đến lúc vào được Dashboard.
 */
@Singleton
class PendingDeepLinkStore @Inject constructor() {
    private val _pending = MutableStateFlow<DeepLink?>(null)
    val pending: StateFlow<DeepLink?> = _pending.asStateFlow()

    fun post(link: DeepLink) {
        _pending.value = link
    }

    /** Trả liên kết đang chờ và xóa nó; lần gọi tiếp theo trả null. */
    fun consume(): DeepLink? {
        val link = _pending.value ?: return null
        _pending.value = null
        return link
    }
}

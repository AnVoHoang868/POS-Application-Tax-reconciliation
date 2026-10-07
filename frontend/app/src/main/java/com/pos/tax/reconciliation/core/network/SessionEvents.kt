package com.pos.tax.reconciliation.core.network

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Sự kiện toàn cục sinh từ lỗi 401/403 (AGENT_FRONTEND 6.4). */
sealed interface SessionEvent {
    /** Xóa phiên, về màn đăng nhập kèm thông báo. */
    data class SessionEnded(val code: String, val message: String?) : SessionEvent
    /** Chuyển tới màn đổi mật khẩu, chặn các màn khác. */
    data object MustChangePassword : SessionEvent
    data object PermissionDenied : SessionEvent
    data object SubscriptionReadOnly : SessionEvent
    data class EntitlementRequired(val details: Map<String, Any?>?) : SessionEvent
    data class QuotaExceeded(val details: Map<String, Any?>?) : SessionEvent
}

/** Bảng ánh xạ mã lỗi → sự kiện. Thuần Kotlin để kiểm thử. */
object GlobalErrorMapper {
    private val sessionEndCodes = setOf(
        "AUTH_TOKEN_EXPIRED", "AUTH_TOKEN_REVOKED", "AUTH_TOKEN_INVALID", "AUTH_ACCOUNT_LOCKED"
    )

    fun map(httpStatus: Int, code: String, message: String?, details: Map<String, Any?>?): SessionEvent? {
        if (httpStatus != 401 && httpStatus != 403) return null
        return when (code) {
            in sessionEndCodes -> SessionEvent.SessionEnded(code, message)
            "AUTH_MUST_CHANGE_PASSWORD" -> SessionEvent.MustChangePassword
            "PERMISSION_DENIED" -> SessionEvent.PermissionDenied
            "SUBSCRIPTION_READ_ONLY" -> SessionEvent.SubscriptionReadOnly
            "ENTITLEMENT_REQUIRED" -> SessionEvent.EntitlementRequired(details)
            "QUOTA_EXCEEDED" -> SessionEvent.QuotaExceeded(details)
            else -> null // ví dụ AUTH_INVALID_CREDENTIALS: màn đăng nhập tự xử lý
        }
    }
}

@Singleton
class SessionEventBus @Inject constructor() {
    private val _events = MutableSharedFlow<SessionEvent>(
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val events: SharedFlow<SessionEvent> = _events.asSharedFlow()

    fun emit(event: SessionEvent) {
        _events.tryEmit(event)
    }
}

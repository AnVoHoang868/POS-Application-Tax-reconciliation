package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.notification.AppNotification
import kotlinx.coroutines.flow.StateFlow

/** Thông báo của người dùng đang đăng nhập (chỉ thấy thông báo của chính mình). */
interface NotificationRepository {
    /** Số thông báo chưa đọc, dùng cho chấm đỏ trên chuông; cập nhật qua [refreshUnread] và các thao tác đọc. */
    val unreadCount: StateFlow<Int>

    suspend fun list(unreadOnly: Boolean, cursor: String?): AppResult<PagedResult<AppNotification>>

    /** Tải lại số chưa đọc từ máy chủ; lỗi mạng giữ nguyên số cũ. */
    suspend fun refreshUnread()

    /** Đánh dấu một thông báo đã đọc; số chưa đọc giảm ngay, lỗi thì hoàn lại bằng cách tải lại. */
    suspend fun markRead(id: String): AppResult<Unit>

    suspend fun markAllRead(): AppResult<Unit>

    /** Xóa số đếm khi đăng xuất (máy dùng chung không được hiện số của tài khoản trước). */
    fun clear()
}

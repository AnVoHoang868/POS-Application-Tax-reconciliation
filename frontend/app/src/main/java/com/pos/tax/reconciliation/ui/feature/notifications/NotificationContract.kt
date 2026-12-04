package com.pos.tax.reconciliation.ui.feature.notifications

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.domain.model.notification.AppNotification

enum class NotificationFilter { All, Unread }

data class NotificationUiState(
    val filter: NotificationFilter = NotificationFilter.All,
    val items: List<AppNotification> = emptyList(),
    val nextCursor: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    /** Lỗi tải trang đầu (chặn hiển thị, có nút Thử lại); null khi không lỗi. */
    val loadError: Boolean = false,
    /** Có thông báo chưa đọc trong danh sách đang hiện hoặc theo bộ đếm chung: bật nút "Đánh dấu tất cả". */
    val hasUnread: Boolean = false,
    /** Đang hỏi xác nhận trước khi đánh dấu tất cả đã đọc. */
    val showMarkAllConfirm: Boolean = false
)

sealed interface NotificationUiEvent {
    data object OnScreenResumed : NotificationUiEvent
    data object OnRefresh : NotificationUiEvent
    data class OnFilterSelected(val filter: NotificationFilter) : NotificationUiEvent
    data object OnLoadMore : NotificationUiEvent
    data class OnItemClicked(val item: AppNotification) : NotificationUiEvent
    /** Bấm nút đánh dấu tất cả: chỉ mở hộp thoại xác nhận, chưa đổi dữ liệu. */
    data object OnMarkAllClicked : NotificationUiEvent
    data object OnMarkAllConfirmed : NotificationUiEvent
    data object OnMarkAllDismissed : NotificationUiEvent
}

sealed interface NotificationUiEffect {
    /** Mở màn [route] (đã kiểm quyền). */
    data class Navigate(val route: String) : NotificationUiEffect

    data class ShowMessage(@StringRes val messageRes: Int) : NotificationUiEffect
}

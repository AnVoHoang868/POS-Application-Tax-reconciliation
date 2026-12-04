package com.pos.tax.reconciliation.ui.feature.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.domain.model.notification.AppNotification
import com.pos.tax.reconciliation.domain.usecase.notification.GetNotificationsUseCase
import com.pos.tax.reconciliation.domain.usecase.notification.MarkAllNotificationsReadUseCase
import com.pos.tax.reconciliation.domain.usecase.notification.MarkNotificationReadUseCase
import com.pos.tax.reconciliation.domain.usecase.notification.RefreshUnreadUseCase
import com.pos.tax.reconciliation.ui.navigation.NotificationRouter
import com.pos.tax.reconciliation.ui.navigation.NotificationTarget
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Danh sách thông báo của người dùng: lọc, đánh dấu đã đọc, bấm để mở màn liên quan (đã kiểm quyền). */
@HiltViewModel
class NotificationViewModel @Inject constructor(
    private val permissionChecker: PermissionChecker,
    private val getNotifications: GetNotificationsUseCase,
    private val markRead: MarkNotificationReadUseCase,
    private val markAllRead: MarkAllNotificationsReadUseCase,
    private val refreshUnread: RefreshUnreadUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(NotificationUiState())
    val uiState: StateFlow<NotificationUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<NotificationUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var firstLoadDone = false

    fun onEvent(event: NotificationUiEvent) {
        when (event) {
            // Quay lại từ màn chi tiết thì tải lại để thấy trạng thái mới; chỉ lần đầu mới hiện vòng tải toàn màn.
            NotificationUiEvent.OnScreenResumed -> {
                reload(showSpinner = !firstLoadDone)
                firstLoadDone = true
            }
            NotificationUiEvent.OnRefresh -> reload(showSpinner = true)
            is NotificationUiEvent.OnFilterSelected -> {
                if (event.filter == _uiState.value.filter) return
                _uiState.update { it.copy(filter = event.filter, items = emptyList(), nextCursor = null) }
                reload(showSpinner = true)
            }
            NotificationUiEvent.OnLoadMore -> loadMore()
            is NotificationUiEvent.OnItemClicked -> onItemClicked(event.item)
            NotificationUiEvent.OnMarkAllClicked -> _uiState.update { it.copy(showMarkAllConfirm = true) }
            NotificationUiEvent.OnMarkAllDismissed -> _uiState.update { it.copy(showMarkAllConfirm = false) }
            NotificationUiEvent.OnMarkAllConfirmed -> {
                _uiState.update { it.copy(showMarkAllConfirm = false) }
                onMarkAllRead()
            }
        }
    }

    private fun reload(showSpinner: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = showSpinner, isLoadingMore = false, loadError = false) }
            val unreadOnly = _uiState.value.filter == NotificationFilter.Unread
            when (val result = getNotifications(unreadOnly, null)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoading = false, items = result.data.items, nextCursor = result.data.nextCursor,
                        hasUnread = result.data.items.any { n -> !n.isRead }
                    )
                }
                is AppResult.Failure -> _uiState.update { it.copy(isLoading = false, loadError = true) }
                AppResult.Loading -> Unit
            }
            refreshUnread()
        }
    }

    private fun loadMore() {
        val state = _uiState.value
        val cursor = state.nextCursor ?: return
        if (state.isLoadingMore || state.isLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            val unreadOnly = state.filter == NotificationFilter.Unread
            when (val result = getNotifications(unreadOnly, cursor)) {
                is AppResult.Success -> _uiState.update {
                    val merged = it.items + result.data.items.filter { n -> it.items.none { old -> old.id == n.id } }
                    it.copy(
                        isLoadingMore = false, items = merged, nextCursor = result.data.nextCursor,
                        hasUnread = merged.any { n -> !n.isRead }
                    )
                }
                // Trang sau lỗi: giữ danh sách và con trỏ, người dùng cuộn lại sẽ thử lần nữa.
                else -> _uiState.update { it.copy(isLoadingMore = false) }
            }
        }
    }

    private fun onItemClicked(item: AppNotification) {
        if (!item.isRead) {
            _uiState.update { state ->
                val items = state.items.map { if (it.id == item.id) it.copy(isRead = true) else it }
                state.copy(items = items, hasUnread = items.any { n -> !n.isRead })
            }
            viewModelScope.launch { markRead(item.id) }
        }
        when (val target = NotificationRouter.targetFor(item.event, item.entityId, permissionChecker::has)) {
            is NotificationTarget.Open -> _uiEffect.trySend(NotificationUiEffect.Navigate(target.route))
            NotificationTarget.NoPermission -> _uiEffect.trySend(NotificationUiEffect.ShowMessage(R.string.noti_no_permission))
            NotificationTarget.None -> Unit
        }
    }

    private fun onMarkAllRead() {
        _uiState.update { state -> state.copy(items = state.items.map { it.copy(isRead = true) }, hasUnread = false) }
        viewModelScope.launch {
            when (markAllRead()) {
                is AppResult.Success -> _uiEffect.trySend(NotificationUiEffect.ShowMessage(R.string.noti_all_read_done))
                else -> {
                    _uiEffect.trySend(NotificationUiEffect.ShowMessage(R.string.noti_mark_failed))
                    reload(showSpinner = false)  // restore the real read state
                }
            }
        }
    }
}

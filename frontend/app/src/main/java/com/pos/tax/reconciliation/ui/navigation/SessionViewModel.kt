package com.pos.tax.reconciliation.ui.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.network.SessionEvent
import com.pos.tax.reconciliation.core.network.SessionEventBus
import com.pos.tax.reconciliation.core.push.DeepLink
import com.pos.tax.reconciliation.core.push.PendingDeepLinkStore
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.domain.usecase.auth.GetCurrentUserUseCase
import com.pos.tax.reconciliation.domain.usecase.auth.LogoutUseCase
import com.pos.tax.reconciliation.domain.usecase.notification.MarkNotificationReadUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Nhận sự kiện phiên toàn cục (401/403) cho điều hướng gốc. */
@HiltViewModel
class SessionViewModel @Inject constructor(
    eventBus: SessionEventBus,
    private val logoutUseCase: LogoutUseCase,
    private val getCurrentUserUseCase: GetCurrentUserUseCase,
    private val permissionChecker: PermissionChecker,
    private val tokenManager: com.pos.tax.reconciliation.data.local.datastore.TokenManager,
    private val linkStore: PendingDeepLinkStore,
    private val markNotificationRead: MarkNotificationReadUseCase
) : ViewModel() {

    val events: SharedFlow<SessionEvent> = eventBus.events

    /** Thông báo đẩy vừa được bấm (chờ mở màn đích) và việc cờ quyền đã nạp chưa (kiểm quyền cần đủ cờ). */
    val pendingLink: StateFlow<DeepLink?> = linkStore.pending
    val permissionsLoaded: StateFlow<Boolean> = permissionChecker.loaded

    fun consumePendingLink(): DeepLink? = linkStore.consume()

    fun hasPermission(flag: String): Boolean = permissionChecker.has(flag)

    /** Đánh dấu thông báo đã đọc khi mở từ thông báo đẩy (lỗi thì bỏ qua: danh sách sẽ đồng bộ lại). */
    fun markNotificationRead(id: String) {
        viewModelScope.launch { markNotificationRead.invoke(id) }
    }

    init {
        ensurePermissionsLoaded()
    }

    /**
     * Sau khi tiến trình bị thu hồi, ngăn xếp điều hướng được khôi phục thẳng vào màn đang mở và bỏ qua Splash nên cờ quyền
     * (chỉ nằm trong bộ nhớ) còn trống. Có token mà quyền chưa nạp thì nạp lại từ /auth/me; các màn chờ `loaded`.
     */
    fun ensurePermissionsLoaded() {
        viewModelScope.launch {
            if (!permissionChecker.loaded.value && tokenManager.getAccessToken() != null) getCurrentUserUseCase()
        }
    }

    /** Xóa token và cờ quyền cục bộ khi máy chủ báo phiên không còn hiệu lực. */
    fun endSession() {
        viewModelScope.launch { logoutUseCase() }
    }

    /** Làm mới cờ quyền sau PERMISSION_DENIED (quyền có thể vừa bị thu hồi). */
    fun refreshPermissions() {
        viewModelScope.launch { getCurrentUserUseCase() }
    }

    /**
     * Nhận 403 SUBSCRIPTION_READ_ONLY bất ngờ: làm mới /auth/me rồi chuyển cả phiên sang chế độ chỉ đọc
     * để các màn ghi hiện biểu ngữ và vô hiệu nút (thiết kế M9 mục 2.4).
     */
    fun onSubscriptionReadOnly() {
        viewModelScope.launch {
            getCurrentUserUseCase()
            permissionChecker.setSubscriptionReadOnly(true)
        }
    }
}

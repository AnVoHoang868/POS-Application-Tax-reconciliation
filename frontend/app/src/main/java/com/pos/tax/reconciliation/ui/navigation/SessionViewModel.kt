package com.pos.tax.reconciliation.ui.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.network.SessionEvent
import com.pos.tax.reconciliation.core.network.SessionEventBus
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.domain.usecase.auth.GetCurrentUserUseCase
import com.pos.tax.reconciliation.domain.usecase.auth.LogoutUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Nhận sự kiện phiên toàn cục (401/403) cho điều hướng gốc. */
@HiltViewModel
class SessionViewModel @Inject constructor(
    eventBus: SessionEventBus,
    private val logoutUseCase: LogoutUseCase,
    private val getCurrentUserUseCase: GetCurrentUserUseCase,
    private val permissionChecker: PermissionChecker
) : ViewModel() {

    val events: SharedFlow<SessionEvent> = eventBus.events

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

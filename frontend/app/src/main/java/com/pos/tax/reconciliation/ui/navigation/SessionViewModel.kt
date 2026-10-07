package com.pos.tax.reconciliation.ui.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.network.SessionEvent
import com.pos.tax.reconciliation.core.network.SessionEventBus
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
    private val getCurrentUserUseCase: GetCurrentUserUseCase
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
}

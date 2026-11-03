package com.pos.tax.reconciliation.ui.feature.reconciliation.unverified

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDashboard
import com.pos.tax.reconciliation.domain.usecase.reconciliation.GetReconDashboardUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.GetUnverifiedPaymentsUseCase
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconErrorMapper
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconIssue
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * M10-S4 "Chưa thấy tiền về": khoản xác nhận thủ công quá `grace_hours` mà chưa có giao dịch ngân hàng khớp. Chỉ đọc,
 * phân trang cursor (`total` luôn null). Không có hành động ghi. Không ghi tên người xác nhận hay mã hóa đơn vào log.
 */
@HiltViewModel
class UnverifiedViewModel @Inject constructor(
    private val permissionChecker: PermissionChecker,
    private val getUnverified: GetUnverifiedPaymentsUseCase,
    private val getDashboard: GetReconDashboardUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        UnverifiedUiState(
            permissionsLoaded = permissionChecker.loaded.value,
            canUse = permissionChecker.has(Permissions.RECONCILIATION_MANAGE),
            isReadOnly = permissionChecker.subscriptionReadOnly.value
        )
    )
    val uiState: StateFlow<UnverifiedUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<UnverifiedUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var moreJob: Job? = null
    private var importJob: Job? = null
    private var resumedOnce = false

    init {
        viewModelScope.launch {
            combine(
                permissionChecker.loaded,
                permissionChecker.permissions,
                permissionChecker.subscriptionReadOnly
            ) { loaded, perms, readOnly -> Triple(loaded, perms, readOnly) }
                .collect { (loaded, perms, readOnly) ->
                    _uiState.update {
                        it.copy(
                            permissionsLoaded = loaded,
                            canUse = Permissions.RECONCILIATION_MANAGE in perms,
                            isReadOnly = readOnly
                        )
                    }
                    val s = _uiState.value
                    // Quyền về sau lần ON_RESUME đầu (khởi động nguội): tải lần đầu khi đã biết quyền.
                    if (resumedOnce && loadJob == null && s.permissionsLoaded && s.canUse && s.items.isEmpty() && s.loadError == null) {
                        reload(showSkeleton = true)
                    }
                }
        }
    }

    fun onEvent(event: UnverifiedUiEvent) {
        when (event) {
            UnverifiedUiEvent.OnScreenResumed -> {
                resumedOnce = true
                reload(showSkeleton = false)
            }
            UnverifiedUiEvent.OnRetry -> reload(showSkeleton = true)
            UnverifiedUiEvent.OnLoadMore -> loadMore()
            UnverifiedUiEvent.OnRetryLoadMore -> {
                _uiState.update { it.copy(loadMoreError = false) }
                loadMore()
            }
            is UnverifiedUiEvent.OnOpenInvoice ->
                if (event.invoiceId.isNotBlank()) emit(UnverifiedUiEffect.NavigateToInvoice(event.invoiceId))
            UnverifiedUiEvent.OnImportClicked -> if (_uiState.value.importEnabled) emit(UnverifiedUiEffect.NavigateToImport)
            is UnverifiedUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
        }
    }

    private fun reload(showSkeleton: Boolean) {
        val s = _uiState.value
        if (!s.permissionsLoaded || !s.canUse) return
        loadJob?.cancel()
        moreJob?.cancel()
        _uiState.update {
            if (showSkeleton || s.items.isEmpty() || s.planUnsupported) {
                it.copy(loading = true, loadingMore = false, loadError = null, loadMoreError = false, items = emptyList(), nextCursor = null)
            } else {
                it.copy(loadingMore = false, loadError = null, loadMoreError = false)
            }
        }
        loadJob = viewModelScope.launch {
            when (val result = getUnverified(null)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            loading = false,
                            items = result.data.items,
                            nextCursor = result.data.nextCursor,
                            graceHours = result.data.graceHours,
                            loadError = null,
                            planUnsupported = false
                        )
                    }
                    loadLastImport()
                }
                is AppResult.Failure -> onLoadFailure(result)
                AppResult.Loading -> Unit
            }
        }
    }

    /** Dòng "Sao kê nhập gần nhất" lấy từ tổng quan; lỗi thì ẩn dòng này (không chặn danh sách). */
    private fun loadLastImport() {
        importJob?.cancel()
        importJob = viewModelScope.launch {
            when (val result = getDashboard(null, null)) {
                is AppResult.Success -> _uiState.update { it.copy(lastImport = lastImportOf(result.data)) }
                is AppResult.Failure -> _uiState.update { it.copy(lastImport = null) }
                AppResult.Loading -> Unit
            }
        }
    }

    private suspend fun onLoadFailure(result: AppResult.Failure) {
        val failure = ReconErrorMapper.map(result.error)
        when (failure.issue) {
            ReconIssue.ENTITLEMENT_REQUIRED ->
                _uiState.update { it.copy(loading = false, items = emptyList(), nextCursor = null, planUnsupported = true) }
            ReconIssue.PERMISSION_DENIED -> {
                _uiState.update { it.copy(loading = false) }
                _uiEffect.send(UnverifiedUiEffect.Close)
            }
            else -> _uiState.update {
                it.copy(loading = false, items = emptyList(), nextCursor = null, loadError = failure.issue, planUnsupported = false)
            }
        }
    }

    private fun loadMore() {
        val s = _uiState.value
        val cursor = s.nextCursor ?: return
        if (s.loadingMore || s.loading || s.loadMoreError) return
        moreJob = viewModelScope.launch {
            _uiState.update { it.copy(loadingMore = true) }
            when (val result = getUnverified(cursor)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        loadingMore = false,
                        items = it.items + result.data.items,
                        nextCursor = result.data.nextCursor,
                        graceHours = result.data.graceHours
                    )
                }
                is AppResult.Failure -> _uiState.update { it.copy(loadingMore = false, loadMoreError = true) }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun emit(effect: UnverifiedUiEffect) {
        _uiEffect.trySend(effect)
    }

    internal companion object {
        /** Lần nhập gần nhất trong mọi tài khoản BANK; cảnh báo nếu có tài khoản chưa nhập lần nào hoặc quá hạn cảnh báo. */
        fun lastImportOf(dashboard: ReconDashboard): LastImportInfo? {
            if (dashboard.accounts.isEmpty()) return null
            val latest = dashboard.accounts.mapNotNull { it.lastImportAtIso }
                .maxByOrNull { IsoDate.toMillis(it) ?: Long.MIN_VALUE }
            val stale = dashboard.accounts.any { it.importOverdue || it.lastImportAtIso == null }
            return LastImportInfo(latest, stale)
        }
    }
}

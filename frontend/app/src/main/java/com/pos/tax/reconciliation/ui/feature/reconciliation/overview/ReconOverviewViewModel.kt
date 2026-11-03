package com.pos.tax.reconciliation.ui.feature.reconciliation.overview

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.usecase.reconciliation.GetReconDashboardUseCase
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.PeriodDraft
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.PeriodFilter
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconErrorMapper
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconIssue
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconPeriod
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
 * M10-S2 Tổng quan (tab "Đối soát"): thẻ theo kết quả, tiền chờ xử lý, lần nhập gần nhất, số dư sổ sách cạnh số dư theo
 * sao kê. Chỉ đọc: dữ liệu lấy từ GET /reconciliation/dashboard (không có bộ đệm). Không ghi tên đối tác hay số dư vào log.
 */
@HiltViewModel
class ReconOverviewViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val clock: AppClock,
    private val getDashboard: GetReconDashboardUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ReconOverviewUiState(
            permissionsLoaded = permissionChecker.loaded.value,
            canUse = permissionChecker.has(Permissions.RECONCILIATION_MANAGE),
            canOpenAccounts = permissionChecker.has(Permissions.ACCOUNT_MANAGE),
            isReadOnly = permissionChecker.subscriptionReadOnly.value,
            period = savedStateHandle.get<PeriodFilter>(KEY_PERIOD) ?: PeriodFilter(),
            today = VnDate.fromMillis(clock.nowMillis()),
            nowMillis = clock.nowMillis()
        )
    )
    val uiState: StateFlow<ReconOverviewUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<ReconOverviewUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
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
                            canOpenAccounts = Permissions.ACCOUNT_MANAGE in perms,
                            isReadOnly = readOnly
                        )
                    }
                    // Quyền nạp muộn hơn lần hiện đầu tiên của tab (sau khi tiến trình bị thu hồi): tải ngay khi đủ quyền.
                    val s = _uiState.value
                    if (resumedOnce && loadJob == null && s.permissionsLoaded && s.canUse && s.dashboard == null && s.error == null) {
                        reload(showLoading = true)
                    }
                }
        }
    }

    fun onEvent(event: ReconOverviewUiEvent) {
        when (event) {
            ReconOverviewUiEvent.OnScreenResumed -> {
                resumedOnce = true
                reload(showLoading = _uiState.value.dashboard == null)
            }
            ReconOverviewUiEvent.OnRetry -> reload(showLoading = true)
            is ReconOverviewUiEvent.OnPeriodSelected -> selectPeriod(event.period)
            is ReconOverviewUiEvent.OnDraftFromPicked ->
                _uiState.update { it.copy(periodDraft = (it.periodDraft ?: PeriodDraft()).withFrom(event.date)) }
            is ReconOverviewUiEvent.OnDraftToPicked ->
                _uiState.update { it.copy(periodDraft = (it.periodDraft ?: PeriodDraft()).withTo(event.date)) }
            ReconOverviewUiEvent.OnApplyPeriod -> applyCustomRange()
            ReconOverviewUiEvent.OnDismissPeriodSheet -> _uiState.update { it.copy(periodDraft = null) }
            ReconOverviewUiEvent.OnClearFilter -> applyPeriod(PeriodFilter())
            ReconOverviewUiEvent.OnImportClicked ->
                if (_uiState.value.importEnabled) emit(ReconOverviewUiEffect.NavigateToImport(null))
            is ReconOverviewUiEvent.OnAccountImportClicked ->
                // Chỉ đọc hoặc mất mạng: chạm thẻ không làm gì (không có hiệu ứng gợn sóng ở giao diện).
                if (_uiState.value.importEnabled) emit(ReconOverviewUiEffect.NavigateToImport(event.accountId))
            // Màn "Chưa thấy tiền về" chỉ đọc nên mở được cả khi thuê bao hết hạn; cần quyền đối soát.
            ReconOverviewUiEvent.OnUnverifiedClicked ->
                if (_uiState.value.canUse && !_uiState.value.planUnsupported) emit(ReconOverviewUiEffect.NavigateToUnverified)
            // Nhập tay là thao tác ghi: mờ khi chỉ đọc hoặc mất mạng (cùng điều kiện với nhập sao kê).
            ReconOverviewUiEvent.OnManualClicked ->
                if (_uiState.value.importEnabled) emit(ReconOverviewUiEffect.NavigateToManual)
            is ReconOverviewUiEvent.OnTileClicked -> openTodo(event.tile)
            ReconOverviewUiEvent.OnAdjustFundClicked ->
                if (_uiState.value.canOpenAccounts) emit(ReconOverviewUiEffect.NavigateToAccounts)
            is ReconOverviewUiEvent.OnConnectivityChanged -> {
                val wasOffline = !_uiState.value.isOnline
                _uiState.update { it.copy(isOnline = event.online) }
                // Có mạng lại sau khi tải lỗi: thử tải lại ngay, người dùng khỏi bấm.
                if (event.online && wasOffline && _uiState.value.error == ReconIssue.NETWORK) reload(showLoading = true)
            }
        }
    }

    private fun selectPeriod(period: ReconPeriod) {
        if (period == ReconPeriod.CUSTOM) {
            // Mở bảng chọn ngày, chưa đổi kỳ cho đến khi "Áp dụng".
            val current = _uiState.value.period
            _uiState.update { it.copy(periodDraft = PeriodDraft(current.customFrom, current.customTo)) }
        } else {
            applyPeriod(PeriodFilter(period))
        }
    }

    private fun applyCustomRange() {
        val draft = _uiState.value.periodDraft ?: return
        if (!draft.canApply) return
        applyPeriod(PeriodFilter(ReconPeriod.CUSTOM, draft.from, draft.to))
    }

    private fun applyPeriod(filter: PeriodFilter) {
        _uiState.update { it.copy(period = filter, periodDraft = null) }
        savedStateHandle[KEY_PERIOD] = filter
        reload(showLoading = true)
    }

    private fun openTodo(tile: OverviewTile) {
        val s = _uiState.value
        val from = s.period.fromIso(s.today)
        val to = s.period.toIso(s.today)
        val launch = when (tile) {
            OverviewTile.DIFF -> TodoLaunch("UNDERPAID,OVERPAID", STATUS_UNHANDLED, from, to)
            OverviewTile.UNMATCHED -> TodoLaunch("UNMATCHED", STATUS_UNHANDLED, from, to)
            OverviewTile.PENDING -> TodoLaunch(null, STATUS_UNHANDLED, from, to)
        }
        emit(ReconOverviewUiEffect.NavigateToTodo(launch))
    }

    /**
     * Tải tổng quan. [showLoading] true thay số hiện tại bằng khung xương (đổi kỳ, thử lại, lần đầu): khi lỗi KHÔNG giữ số
     * cũ, để số cũ không trông như đang hiện hành. Làm mới khi quay lại (false) giữ số cũ đến khi có số mới.
     */
    private fun reload(showLoading: Boolean) {
        val s = _uiState.value
        // Không chặn khi planUnsupported: mỗi lần vào lại phải gọi lại, 200 thì xóa khóa (khóa không "dính").
        if (!s.permissionsLoaded || !s.canUse) return
        loadJob?.cancel()
        val now = clock.nowMillis()
        val today = VnDate.fromMillis(now)
        val period = s.period
        _uiState.update {
            it.copy(
                today = today,
                nowMillis = now,
                loading = showLoading || it.dashboard == null || it.planUnsupported,
                error = null,
                dashboard = if (showLoading || it.planUnsupported) null else it.dashboard
            )
        }
        loadJob = viewModelScope.launch {
            when (val result = getDashboard(period.fromIso(today), period.toIso(today))) {
                is AppResult.Success -> _uiState.update { it.copy(loading = false, dashboard = result.data, error = null, planUnsupported = false) }
                is AppResult.Failure -> {
                    val failure = ReconErrorMapper.map(result.error)
                    _uiState.update {
                        when (failure.issue) {
                            ReconIssue.ENTITLEMENT_REQUIRED -> it.copy(loading = false, dashboard = null, planUnsupported = true)
                            else -> it.copy(loading = false, dashboard = null, error = failure.issue, planUnsupported = false)
                        }
                    }
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun emit(effect: ReconOverviewUiEffect) {
        _uiEffect.trySend(effect)
    }

    private companion object {
        const val KEY_PERIOD = "recon_overview_period"
        const val STATUS_UNHANDLED = "UNHANDLED"
    }
}

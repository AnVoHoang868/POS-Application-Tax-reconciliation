package com.pos.tax.reconciliation.ui.feature.cashbook.report

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.apiCode
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookErrorCode
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetCashbookAccountOptionsUseCase
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetCashbookReportUseCase
import com.pos.tax.reconciliation.ui.feature.cashbook.LoadState
import com.pos.tax.reconciliation.ui.feature.cashbook.loadErrorRes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * M9-S6: báo cáo sổ quỹ (chỉ xem). Chỉ người có cashbook.write và can_view_balances (ADMIN, MANAGER) vào được;
 * người khác thấy màn "không có quyền" và KHÔNG có request nào được gửi (D-5, C-2).
 */
@HiltViewModel
class CashbookReportViewModel @Inject constructor(
    private val savedStateHandle: androidx.lifecycle.SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val clock: AppClock,
    private val getReport: GetCashbookReportUseCase,
    private val getAccountOptions: GetCashbookAccountOptionsUseCase
) : ViewModel() {



    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<CashbookReportUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<CashbookReportUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var moreJob: Job? = null
    private var firstLoadDone = false
    /** OnScreenResumed đến khi quyền chưa nạp xong (sau am kill): tải sau khi quyền loaded. */
    private var resumePending = false

    init {
        // Quyền theo cờ mới nhất của máy chủ (CR-M9-03): mất quyền thì bỏ dữ liệu, có lại quyền thì tải lại.
        viewModelScope.launch {
            // Chỉ kết luận quyền khi cờ đã nạp xong: sau am kill cờ còn trống, không được coi là "không có quyền".
            combine(permissionChecker.loaded, permissionChecker.permissions, permissionChecker.canViewBalances) { loaded, _, _ ->
                if (loaded) permissionChecker.canViewCashbookReport() else null
            }
                .filterNotNull()
                .distinctUntilChanged()
                .collect { allowed -> onAccessChanged(allowed) }
        }
    }

    private fun onAccessChanged(allowed: Boolean) {
        val denied = _uiState.value.noPermission
        if (allowed == !denied && !(allowed && resumePending)) return
        if (!allowed) {
            loadJob?.cancel()
            moreJob?.cancel()
            _uiState.update { it.copy(noPermission = true, report = null, lines = emptyList(), nextCursor = null, isLoading = false) }
        } else {
            _uiState.update { it.copy(noPermission = false) }
            // Màn đã vào (hoặc vừa mở lúc quyền chưa nạp xong) thì tải ngay khi quyền sẵn sàng.
            if (firstLoadDone || resumePending) {
                resumePending = false
                firstLoadDone = true
                reload()
                loadAccounts()
            }
        }
    }

    private fun initialState(): CashbookReportUiState {
        val today = VnDate.fromMillis(clock.nowMillis())
        val (from, to) = ReportPeriodRules.range(ReportPeriod.THIS_MONTH, today)!!
        val base = CashbookReportUiState(noPermission = permissionChecker.loaded.value && !permissionChecker.canViewCashbookReport(), from = from, to = to, today = today)
        // Kỳ và tài khoản giữ qua việc tiến trình bị thu hồi (CR-M9-01).
        val saved = savedStateHandle.get<ReportQuery>(KEY_QUERY) ?: return base
        return base.copy(period = saved.period, from = saved.from, to = saved.to, accountId = saved.accountId)
    }

    fun onEvent(event: CashbookReportUiEvent) {
        // Không đủ quyền: bỏ qua mọi sự kiện, không gọi API.
        if (_uiState.value.noPermission) return
        if (!permissionChecker.loaded.value) {
            // Quyền chưa nạp (sau am kill): nhớ yêu cầu tải, không gọi API trước khi biết quyền.
            if (event == CashbookReportUiEvent.OnScreenResumed || event == CashbookReportUiEvent.OnRetry) resumePending = true
            return
        }
        when (event) {
            CashbookReportUiEvent.OnScreenResumed -> {
                _uiState.update { it.copy(today = VnDate.fromMillis(clock.nowMillis())) }
                reload()
                if (!firstLoadDone) loadAccounts()
                firstLoadDone = true
            }
            CashbookReportUiEvent.OnRetry -> reload()
            CashbookReportUiEvent.OnRetryAccounts -> loadAccounts()
            is CashbookReportUiEvent.OnAccountSelected -> {
                _uiState.update { it.copy(sheet = null, accountId = event.accountId) }
                reload()
            }
            is CashbookReportUiEvent.OnPeriodSelected -> selectPeriod(event.period)
            is CashbookReportUiEvent.OnDraftFromChanged -> _uiState.update { state ->
                // Chọn "Từ" sau "Đến" thì "Đến" tự bằng "Từ".
                val to = state.draftTo?.let { if (it < event.date) event.date else it }
                state.copy(draftFrom = event.date, draftTo = to, periodError = draftError(event.date, to))
            }
            is CashbookReportUiEvent.OnDraftToChanged -> _uiState.update { state ->
                state.copy(draftTo = event.date, periodError = draftError(state.draftFrom, event.date))
            }
            CashbookReportUiEvent.OnApplyCustomRange -> applyCustomRange()
            is CashbookReportUiEvent.OnOpenSheet -> _uiState.update {
                it.copy(
                    sheet = event.sheet,
                    draftFrom = if (event.sheet == ReportSheet.PERIOD) it.from else it.draftFrom,
                    draftTo = if (event.sheet == ReportSheet.PERIOD) it.to else it.draftTo,
                    periodError = null
                )
            }
            CashbookReportUiEvent.OnDismissSheet -> _uiState.update { it.copy(sheet = null, periodError = null) }
            CashbookReportUiEvent.OnToggleBreakdown -> _uiState.update { it.copy(breakdownExpanded = !it.breakdownExpanded) }
            CashbookReportUiEvent.OnLoadMore -> loadMore()
            CashbookReportUiEvent.OnRetryLoadMore -> {
                _uiState.update { it.copy(loadMoreError = false) }
                loadMore()
            }
            is CashbookReportUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
        }
    }

    private fun draftError(from: VnDate?, to: VnDate?): Int? =
        if (from == null || to == null) null else ReportPeriodRules.validate(from, to)

    private fun selectPeriod(period: ReportPeriod) {
        if (period == ReportPeriod.CUSTOM) {
            _uiState.update { it.copy(sheet = ReportSheet.PERIOD, draftFrom = it.from, draftTo = it.to, periodError = null) }
            return
        }
        val today = VnDate.fromMillis(clock.nowMillis())
        val (from, to) = ReportPeriodRules.range(period, today) ?: return
        _uiState.update { it.copy(sheet = null, period = period, from = from, to = to, today = today, periodError = null) }
        reload()
    }

    private fun applyCustomRange() {
        val state = _uiState.value
        val error = ReportPeriodRules.validate(state.draftFrom, state.draftTo)
        if (error != null) {
            _uiState.update { it.copy(periodError = error) }
            return
        }
        val from = state.draftFrom ?: return
        val to = state.draftTo ?: return
        // Nhớ kỳ cũ để khôi phục nếu máy chủ vẫn từ chối (REPORT_RANGE_TOO_LARGE).
        previous = Triple(state.period, state.from, state.to)
        _uiState.update { it.copy(sheet = null, period = ReportPeriod.CUSTOM, from = from, to = to, periodError = null) }
        reload(rangeTried = true)
    }

    private var previous: Triple<ReportPeriod, VnDate, VnDate>? = null

    private fun loadAccounts() {
        viewModelScope.launch {
            _uiState.update { it.copy(accountsState = LoadState.Loading) }
            // Gồm cả tài khoản ngừng/đã đóng vì vẫn xem được báo cáo của chúng; không số dư (C-14).
            when (val result = getAccountOptions(includeInactive = true)) {
                is AppResult.Success -> _uiState.update { it.copy(accounts = result.data, accountsState = LoadState.Loaded) }
                is AppResult.Failure -> _uiState.update { it.copy(accountsState = LoadState.Error) }
                AppResult.Loading -> Unit
            }
        }
    }

    /**
     * Tải lại từ trang đầu. Lỗi thì THAY CẢ thẻ và danh sách bằng khối lỗi, không giữ số của lần tải trước
     * trông như số hiện hành (AC-M9-107).
     */
    private fun reload(rangeTried: Boolean = false) {
        loadJob?.cancel()
        moreJob?.cancel()
        val state = _uiState.value
        savedStateHandle[KEY_QUERY] = ReportQuery(state.period, state.from, state.to, state.accountId)
        loadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true, isLoadingMore = false, loadErrorRes = null, loadMoreError = false,
                    report = null, lines = emptyList(), nextCursor = null, total = null
                )
            }
            when (val result = getReport(state.accountId, state.from.toIso(), state.to.toIso(), null)) {
                is AppResult.Success -> {
                    previous = null
                    _uiState.update {
                        it.copy(
                            isLoading = false, report = result.data, lines = result.data.items,
                            nextCursor = result.data.nextCursor, total = result.data.total
                        )
                    }
                }
                is AppResult.Failure -> onLoadFailure(result, rangeTried)
                AppResult.Loading -> Unit
            }
        }
    }

    private suspend fun onLoadFailure(result: AppResult.Failure, rangeTried: Boolean) {
        when (result.error.apiCode) {
            CashbookErrorCode.REPORT_RANGE_TOO_LARGE, CashbookErrorCode.VALIDATION_FAILED -> {
                // UI đã ràng buộc nên hiếm: lỗi dưới ô "Đến ngày", giữ kỳ cũ.
                val prev = previous
                val tooLarge = result.error.apiCode == CashbookErrorCode.REPORT_RANGE_TOO_LARGE
                val error = if (tooLarge) R.string.m9_rpt_period_err_range else R.string.m9_rpt_period_err_order
                if (rangeTried && prev != null) {
                    val rejectedFrom = _uiState.value.from
                    val rejectedTo = _uiState.value.to
                    previous = null
                    _uiState.update {
                        it.copy(
                            period = prev.first, from = prev.second, to = prev.third,
                            sheet = ReportSheet.PERIOD, draftFrom = rejectedFrom, draftTo = rejectedTo, periodError = error
                        )
                    }
                    reload()
                } else {
                    _uiState.update { it.copy(isLoading = false, periodError = error, loadErrorRes = R.string.m9_rpt_load_error) }
                }
            }
            // Tài khoản không còn: về "Tất cả tài khoản".
            CashbookErrorCode.NOT_FOUND -> {
                _uiState.update { it.copy(isLoading = false, accountId = null) }
                _uiEffect.send(CashbookReportUiEffect.ShowMessage(R.string.m9_rpt_account_not_found))
                loadAccounts()
                reload()
            }
            CashbookErrorCode.PERMISSION_DENIED -> _uiState.update { it.copy(isLoading = false, noPermission = true) }
            else -> _uiState.update {
                it.copy(isLoading = false, loadErrorRes = result.error.loadErrorRes(R.string.m9_rpt_load_error))
            }
        }
    }

    private fun loadMore() {
        val state = _uiState.value
        val cursor = state.nextCursor ?: return
        if (state.isLoadingMore || state.isLoading || state.loadMoreError) return
        moreJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            // Cursor mờ chuyển nguyên của máy chủ; as_of nằm trong cursor nên tổng không đổi giữa các trang.
            when (val result = getReport(state.accountId, state.from.toIso(), state.to.toIso(), cursor)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(isLoadingMore = false, lines = it.lines + result.data.items, nextCursor = result.data.nextCursor)
                }
                is AppResult.Failure -> _uiState.update { it.copy(isLoadingMore = false, loadMoreError = true) }
                AppResult.Loading -> Unit
            }
        }
    }

    private companion object {
        const val KEY_QUERY = "cashbookReportQuery"
    }
}

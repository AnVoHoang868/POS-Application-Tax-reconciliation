package com.pos.tax.reconciliation.ui.feature.overview

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.AppFeature
import com.pos.tax.reconciliation.domain.model.isVisibleFor
import com.pos.tax.reconciliation.domain.model.reports.PaymentFilter
import com.pos.tax.reconciliation.domain.model.reports.ProductRank
import com.pos.tax.reconciliation.domain.model.reports.QuickRange
import com.pos.tax.reconciliation.domain.model.reports.ReportPeriodRules
import com.pos.tax.reconciliation.domain.model.reports.ReportRange
import com.pos.tax.reconciliation.domain.usecase.reports.GetOverviewUseCase
import com.pos.tax.reconciliation.domain.usecase.reports.GetProfitLossUseCase
import com.pos.tax.reconciliation.domain.usecase.reports.GetRevenueReportUseCase
import com.pos.tax.reconciliation.domain.usecase.reports.GetTopProductsUseCase
import com.pos.tax.reconciliation.domain.usecase.supplierdebt.GetDebtSummaryUseCase
import com.pos.tax.reconciliation.ui.feature.reports.ReportSection
import com.pos.tax.reconciliation.ui.feature.reports.SectionLoader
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
 * Overview tab. With `report.view` it loads, each on its own, the overview counters, the revenue series (plus the one of
 * the previous period), the profit report and the top products for the chosen period; again when the period changes,
 * the tab comes back, or the network returns. A block that fails or waits only affects itself. Without the permission
 * nothing from /reports is requested (it would be a 403) and only the shortcuts, plus the supplier debt card with
 * `debt.pay`, are shown. Nothing is decided before the permission flags are loaded.
 */
@HiltViewModel
class OverviewViewModel @Inject constructor(
    private val clock: AppClock,
    private val permissionChecker: PermissionChecker,
    private val getOverview: GetOverviewUseCase,
    private val getDebtSummary: GetDebtSummaryUseCase,
    private val getRevenue: GetRevenueReportUseCase,
    private val getTopProducts: GetTopProductsUseCase,
    private val getProfitLoss: GetProfitLossUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<OverviewUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<OverviewUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private val loader = SectionLoader(viewModelScope, _uiState) { _uiEffect.trySend(OverviewUiEffect.ShowRefreshFailed) }
    private val extras = SectionLoader(viewModelScope, _uiState) { }
    private var debtJob: Job? = null
    private var started = false

    init {
        observeAccess()
    }

    fun onEvent(event: OverviewUiEvent) {
        when (event) {
            is OverviewUiEvent.OnPeriodSelected -> onPeriod(event.quick)
            OverviewUiEvent.OnOpenRangePicker -> _uiState.update { it.copy(showRangePicker = true) }
            OverviewUiEvent.OnCloseRangePicker -> _uiState.update { it.copy(showRangePicker = false) }
            is OverviewUiEvent.OnCustomRange -> onCustomRange(event.from, event.to)
            OverviewUiEvent.OnScreenResumed -> if (started && !_uiState.value.overview.isLoading) reload()
            OverviewUiEvent.OnRefresh, OverviewUiEvent.OnRetry -> if (started) reload()
            is OverviewUiEvent.OnRetryBlock -> if (started && _uiState.value.access.canViewReport) loadBlock(event.block)
            is OverviewUiEvent.OnConnectivityChanged -> onConnectivity(event.online)
            is OverviewUiEvent.OnOpen -> onOpen(event.target)
        }
    }

    private fun today() = VnDate.fromMillis(clock.nowMillis())

    private fun rangeOf(quick: QuickRange) = ReportPeriodRules.quick(quick, today())

    private fun initialState(): OverviewUiState {
        val today = today()
        return OverviewUiState(range = ReportPeriodRules.quick(QuickRange.Last7Days, today), today = today)
    }

    private fun observeAccess() {
        viewModelScope.launch {
            combine(permissionChecker.loaded, permissionChecker.permissions, ::accessOf)
                .collect { access ->
                    _uiState.update { it.copy(access = access) }
                    if (access.loaded && !started) {
                        started = true
                        reload()
                    }
                }
        }
    }

    private fun accessOf(loaded: Boolean, flags: Set<String>) = OverviewAccess(
        loaded = loaded,
        canViewReport = Permissions.REPORT_VIEW in flags,
        canViewDebt = AppFeature.SUPPLIER_DEBTS.isVisibleFor(flags),
        canReconcile = AppFeature.RECONCILIATION.isVisibleFor(flags),
        canViewTax = AppFeature.TAX.isVisibleFor(flags)
    )

    private fun onPeriod(quick: QuickRange) {
        if (quick == _uiState.value.quick) return
        switchPeriod(quick, rangeOf(quick))
    }

    private fun onCustomRange(from: VnDate, to: VnDate) {
        val picked = pickPeriod(from, to, today())
        val state = _uiState.value
        if (picked == null || (picked.quick == state.quick && picked.range == state.range)) {
            _uiState.update { it.copy(showRangePicker = false) }
            return
        }
        switchPeriod(picked.quick, picked.range)
    }

    /** Forgets the old figures: they belong to another period and must not stay under the new chip. */
    private fun switchPeriod(quick: QuickRange?, range: ReportRange) {
        loader.cancel(KEY_OVERVIEW)
        extras.cancel(KEY_TREND, KEY_PREV, KEY_PROFIT, KEY_TOP)
        _uiState.update {
            it.copy(
                quick = quick, range = range, showRangePicker = false, overview = ReportSection(), trend = ReportSection(),
                prevTrend = ReportSection(), profit = ReportSection(), top = ReportSection()
            )
        }
        if (started) reload()
    }

    private fun onConnectivity(online: Boolean) {
        val was = _uiState.value.isOnline
        _uiState.update { it.copy(isOnline = online) }
        if (online && !was && started) reload()
    }

    /** Loads what the flags allow; a quick range is recomputed so a tab left open past midnight moves to the new day. */
    private fun reload() {
        val state = _uiState.value
        if (state.access.canViewReport) {
            _uiState.update { s -> s.copy(today = today(), range = s.quick?.let(::rangeOf) ?: s.range) }
            OverviewBlock.entries.forEach(::loadBlock)
        } else if (state.access.canViewDebt) {
            loadDebt()
        }
    }

    /** Only the overview block can raise the "reload failed" snackbar; the others keep quiet and show their own error. */
    private fun loadBlock(block: OverviewBlock) {
        when (block) {
            OverviewBlock.Overview -> loader.load(KEY_OVERVIEW, { it.overview }, { s, v -> s.copy(overview = v) }) { s -> getOverview(s.range) }
            OverviewBlock.Revenue -> {
                extras.load(KEY_TREND, { it.trend }, { s, v -> s.copy(trend = v) }) { s ->
                    getRevenue(s.range, ReportPeriodRules.defaultGroupBy(s.range), PaymentFilter.ALL)
                }
                extras.load(KEY_PREV, { it.prevTrend }, { s, v -> s.copy(prevTrend = v) }) { s ->
                    getRevenue(ReportPeriodRules.previous(s.range), ReportPeriodRules.defaultGroupBy(s.range), PaymentFilter.ALL)
                }
            }
            OverviewBlock.Profit -> extras.load(KEY_PROFIT, { it.profit }, { s, v -> s.copy(profit = v) }) { s -> getProfitLoss(s.range) }
            OverviewBlock.Top -> extras.load(KEY_TOP, { it.top }, { s, v -> s.copy(top = v) }) { s ->
                getTopProducts(s.range, ProductRank.REVENUE).map { it.take(OVERVIEW_TOP_COUNT) }
            }
        }
    }

    /** Debt card of people without `report.view`; a failure keeps the last figure (or "—" when there is none). */
    private fun loadDebt() {
        debtJob?.cancel()
        debtJob = viewModelScope.launch {
            val result = getDebtSummary()
            if (result is AppResult.Success) _uiState.update { it.copy(debtTotal = result.data.totalRemain) }
        }
    }

    private fun onOpen(target: OverviewTarget) {
        val access = _uiState.value.access
        // Every target is a view-only screen; the destination checks its own permission.
        if (access.loaded) _uiEffect.trySend(OverviewUiEffect.Navigate(target))
    }

    private companion object {
        const val KEY_OVERVIEW = "overview"
        const val KEY_TREND = "trend"
        const val KEY_PREV = "prev"
        const val KEY_PROFIT = "profit"
        const val KEY_TOP = "top"
    }
}

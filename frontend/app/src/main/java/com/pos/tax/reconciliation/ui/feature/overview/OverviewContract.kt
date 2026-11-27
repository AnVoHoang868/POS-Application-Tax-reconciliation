package com.pos.tax.reconciliation.ui.feature.overview

import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.reports.Overview
import com.pos.tax.reconciliation.domain.model.reports.ProfitLoss
import com.pos.tax.reconciliation.domain.model.reports.QuickRange
import com.pos.tax.reconciliation.domain.model.reports.ReportRange
import com.pos.tax.reconciliation.domain.model.reports.RevenueReport
import com.pos.tax.reconciliation.domain.model.reports.TopProduct
import com.pos.tax.reconciliation.ui.feature.reports.ReportCard
import com.pos.tax.reconciliation.ui.feature.reports.ReportSection

/** The quick period chips of the Overview tab; the fourth chip ("Tùy chọn") opens the date range dialog. */
val OVERVIEW_PERIODS = listOf(QuickRange.Today, QuickRange.Last7Days, QuickRange.ThisMonth)

/** How many best sellers the card shows. */
const val OVERVIEW_TOP_COUNT = 5

/** Where a tap on the Overview leads; the screen maps each to the navigation callback of the Dashboard. */
sealed interface OverviewTarget {
    data class Report(val card: ReportCard, val range: ReportRange) : OverviewTarget
    data object Reconciliation : OverviewTarget
    data object PendingInvoices : OverviewTarget
    data object FailedEinvoices : OverviewTarget
    data object Products : OverviewTarget
    data object SupplierDebts : OverviewTarget
}

/** The blocks that load on their own, so each can be retried on its own. */
enum class OverviewBlock { Overview, Revenue, Profit, Top }

/** Permission flags the tab depends on; nothing is decided before [loaded]. */
data class OverviewAccess(
    val loaded: Boolean = false,
    val canViewReport: Boolean = false,
    val canViewDebt: Boolean = false,
    val canReconcile: Boolean = false,
    val canViewTax: Boolean = false
)

data class OverviewUiState(
    val access: OverviewAccess = OverviewAccess(),
    val isOnline: Boolean = true,
    /** The chip in force; null means a custom range (the "Tùy chọn" chip). */
    val quick: QuickRange? = QuickRange.Last7Days,
    val range: ReportRange,
    val today: VnDate = range.to,
    val showRangePicker: Boolean = false,
    /** Warning counters, cash split and stock figures (one request). Feeds the attention strip, cash and stock cards. */
    val overview: ReportSection<Overview> = ReportSection(),
    /** Revenue per bucket of the period: the revenue card. */
    val trend: ReportSection<RevenueReport> = ReportSection(),
    /** The same series for the period before: only the faint line and the sentence use it; its failure just hides them. */
    val prevTrend: ReportSection<RevenueReport> = ReportSection(),
    val profit: ReportSection<ProfitLoss> = ReportSection(),
    val top: ReportSection<List<TopProduct>> = ReportSection(),
    /** Supplier debt of people without `report.view` (they only have the debt card); null while unknown or failed. */
    val debtTotal: Long? = null
) {
    val showDebtCard: Boolean get() = access.loaded && !access.canViewReport && access.canViewDebt
    val isReloading: Boolean get() = overview.isReloading
}

sealed interface OverviewUiEvent {
    data class OnPeriodSelected(val quick: QuickRange) : OverviewUiEvent
    data object OnOpenRangePicker : OverviewUiEvent
    data object OnCloseRangePicker : OverviewUiEvent
    data class OnCustomRange(val from: VnDate, val to: VnDate) : OverviewUiEvent
    /** The tab came on screen again (tab switch or back from another screen): refresh the figures. */
    data object OnScreenResumed : OverviewUiEvent
    data object OnRefresh : OverviewUiEvent
    data object OnRetry : OverviewUiEvent
    data class OnRetryBlock(val block: OverviewBlock) : OverviewUiEvent
    data class OnConnectivityChanged(val online: Boolean) : OverviewUiEvent
    data class OnOpen(val target: OverviewTarget) : OverviewUiEvent
}

sealed interface OverviewUiEffect {
    data class Navigate(val target: OverviewTarget) : OverviewUiEffect
    /** A reload failed while old figures stay on screen. */
    data object ShowRefreshFailed : OverviewUiEffect
}

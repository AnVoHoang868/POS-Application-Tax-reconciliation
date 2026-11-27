package com.pos.tax.reconciliation.ui.feature.reports

import androidx.lifecycle.SavedStateHandle
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.reports.QuickRange
import com.pos.tax.reconciliation.domain.model.reports.ReportPeriodRules
import com.pos.tax.reconciliation.domain.model.reports.ReportRange

/** The period of one report screen plus the state of its date range dialog. */
data class PeriodState(
    val today: VnDate,
    val range: ReportRange,
    /** The last picked range was refused on the device (longer than 366 days); the previous range stays. */
    val refused: Boolean = false,
    val showPicker: Boolean = false
) {
    /** The period chip that matches [range], or null for a custom range. */
    val quick: QuickRange? get() = ReportPeriodRules.matchQuick(range, today)
}

sealed interface PeriodEvent {
    data class OnQuick(val quick: QuickRange) : PeriodEvent
    data object OnOpenPicker : PeriodEvent
    data object OnClosePicker : PeriodEvent
    data class OnCustom(val from: VnDate, val to: VnDate) : PeriodEvent
}

/** Pure transition of the period; the ViewModel reloads when [PeriodState.range] differs afterwards. */
fun PeriodState.reduce(event: PeriodEvent): PeriodState = when (event) {
    is PeriodEvent.OnQuick -> withRange(ReportPeriodRules.quick(event.quick, today))
    PeriodEvent.OnOpenPicker -> copy(showPicker = true)
    PeriodEvent.OnClosePicker -> copy(showPicker = false)
    is PeriodEvent.OnCustom -> ReportRange(event.from, event.to).let { picked ->
        if (!picked.isOrdered || picked.exceedsLimit) copy(showPicker = false, refused = true) else withRange(picked)
    }
}

private fun PeriodState.withRange(range: ReportRange) = copy(range = range, refused = false, showPicker = false)

/** The period saved in [SavedStateHandle] (navigation arguments land there too), else this month. */
fun SavedStateHandle.initialPeriod(today: VnDate): PeriodState {
    val saved = get<String>(ARG_FROM)?.let(VnDate::parse)?.let { from ->
        get<String>(ARG_TO)?.let(VnDate::parse)?.let { to -> ReportRange(from, to) }
    }
    val range = saved?.takeIf { it.isOrdered && !it.exceedsLimit } ?: ReportPeriodRules.quick(QuickRange.ThisMonth, today)
    return PeriodState(today, range)
}

fun SavedStateHandle.savePeriod(range: ReportRange) {
    this[ARG_FROM] = range.from.toIso()
    this[ARG_TO] = range.to.toIso()
}

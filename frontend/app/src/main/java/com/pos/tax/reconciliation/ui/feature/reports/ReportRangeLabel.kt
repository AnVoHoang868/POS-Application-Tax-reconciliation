package com.pos.tax.reconciliation.ui.feature.reports

import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.reports.ReportRange

/** How the period line reads; the dates inside are already formatted, the words around them come from string resources. */
sealed interface RangeLabel {
    data class Today(val date: String) : RangeLabel
    data class Yesterday(val date: String) : RangeLabel
    data class Single(val date: String) : RangeLabel

    /** Two days or more: "dd/MM" when both ends share a year (the year follows on [to]), full dates otherwise. */
    data class Span(val from: String, val to: String) : RangeLabel
}

private const val SHORT_DATE_LENGTH = 5

/**
 * The period line of a report. One day is never written as a range: "Hôm nay"/"Hôm qua" when [today] is known and matches,
 * else the plain date. [today] null means the caller has no clock (empty-state hints) and gets no relative words.
 */
fun rangeLabel(range: ReportRange, today: VnDate? = null): RangeLabel {
    val from = range.from
    val to = range.to
    if (from == to) {
        return when {
            today != null && from == today -> RangeLabel.Today(from.toDisplay())
            today != null && from == today.plusDays(-1) -> RangeLabel.Yesterday(from.toDisplay())
            else -> RangeLabel.Single(from.toDisplay())
        }
    }
    val fromText = if (from.year == to.year) from.toDisplay().take(SHORT_DATE_LENGTH) else from.toDisplay()
    return RangeLabel.Span(fromText, to.toDisplay())
}

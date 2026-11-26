package com.pos.tax.reconciliation.domain.model.tax

import com.pos.tax.reconciliation.core.util.VnDate

/** Kind of a book column (server `columns[].kind`). Unknown kinds are shown as text. */
enum class BookColumnKind(val code: String) {
    TEXT("text"), MONEY("money"), QTY("qty");

    companion object {
        fun fromCode(code: String?): BookColumnKind = entries.firstOrNull { it.code == code } ?: TEXT
    }
}

/** Row type (server `row_type`). Unknown types are drawn like DATA but are not tappable. */
enum class BookRowType(val code: String) {
    DATA("DATA"), SECTION("SECTION"), SUBTOTAL("SUBTOTAL"), TOTAL("TOTAL"), UNKNOWN("");

    companion object {
        fun fromCode(code: String?): BookRowType = entries.firstOrNull { it.code == code && it != UNKNOWN } ?: UNKNOWN
    }
}

/** A typed cell. Money is an exact [Long] in VND (may be negative); quantity keeps the server string. */
sealed interface BookCell {
    data object Empty : BookCell
    data class Text(val value: String) : BookCell
    data class Money(val value: Long) : BookCell
    data class Qty(val value: String) : BookCell
}

data class BookColumn(
    val key: String,
    val label: String,
    val ref: String,
    val kind: BookColumnKind,
    /** True when the server marks the column layout as chosen by the system, not by the official form. */
    val assumed: Boolean
)

data class BookStore(val name: String, val taxCode: String?, val address: String?, val locationCode: String?)

data class BookRow(val type: BookRowType, val cells: Map<String, BookCell>) {
    fun cell(key: String): BookCell = cells[key] ?: BookCell.Empty
}

/** A book as served by `GET /tax/books/{code}`. Totals come from the server; nothing is summed on the device. */
data class Book(
    val code: String,
    val title: String,
    val formRef: String,
    val assumedLayout: Boolean,
    val periodFrom: VnDate?,
    val periodTo: VnDate?,
    val store: BookStore,
    val columns: List<BookColumn>,
    val rows: List<BookRow>,
    val notes: List<String>,
    val truncated: Boolean
) {
    /** Empty when there is no data row at all (only SECTION/TOTAL rows or nothing). */
    val isEmpty: Boolean get() = rows.none { it.type == BookRowType.DATA || it.type == BookRowType.UNKNOWN }
}

/** Server error codes of the books endpoints. */
object BookErrorCode {
    const val RATE_LIMITED = "RATE_LIMITED"
}

/** Period rules of the book screen: at most 366 days counting both ends (matches backend `check_period`). */
object BookPeriodRules {
    const val MAX_DAYS = 366L
    const val MIN_YEAR = 2000

    fun isTooLong(from: VnDate, to: VnDate): Boolean = VnDate.inclusiveDays(from, to) > MAX_DAYS

    /** Valid: end not before start and within [MAX_DAYS]. */
    fun isValid(from: VnDate, to: VnDate): Boolean = to >= from && !isTooLong(from, to)

    private fun quarterStart(year: Int, month: Int) = VnDate(year, (month - 1) / 3 * 3 + 1, 1)

    /** Current quarter up to today (future dates are not offered). */
    fun currentQuarter(today: VnDate): Pair<VnDate, VnDate> = quarterStart(today.year, today.month) to today

    /** The whole previous calendar quarter. */
    fun previousQuarter(today: VnDate): Pair<VnDate, VnDate> {
        val start = quarterStart(today.year, today.month)
        val end = start.plusDays(-1)
        return quarterStart(end.year, end.month) to end
    }

    fun currentMonth(today: VnDate): Pair<VnDate, VnDate> = today.firstOfMonth() to today

    fun currentYear(today: VnDate): Pair<VnDate, VnDate> = VnDate(today.year, 1, 1) to today
}

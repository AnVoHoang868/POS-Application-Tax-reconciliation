package com.pos.tax.reconciliation.ui.feature.tax.books.view

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.Book
import com.pos.tax.reconciliation.domain.model.tax.BookPeriodRules
import com.pos.tax.reconciliation.domain.model.tax.SharedTaxFile
import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError

/** Period error shown right under the "To" field. No API call while one is active. */
enum class BookRangeError { TooLong, Future, Server }

/** Quick period chips. */
enum class BookQuickRange { Quarter, PreviousQuarter, Month, Year }

/** Row limit sent with the JSON request (server default 1000, max 5000). Shown in the truncated warning. */
const val BOOK_ROW_LIMIT = 1000

/** After a 429 the export button stays disabled this long; there is no automatic retry. */
const val BOOK_EXPORT_COOLDOWN_MS = 3_000L

/** M11-B2: one book for a chosen period, read-only table plus Excel export. */
data class TaxBookUiState(
    val code: String = "",
    val today: VnDate = VnDate(BookPeriodRules.MIN_YEAR, 1, 1),
    /** Period currently in the two date fields. */
    val from: VnDate = VnDate(BookPeriodRules.MIN_YEAR, 1, 1),
    val to: VnDate = VnDate(BookPeriodRules.MIN_YEAR, 1, 1),
    /** Period of the book on screen (null before the first successful load). */
    val appliedFrom: VnDate? = null,
    val appliedTo: VnDate? = null,
    val access: TaxAccess = TaxAccess(),
    val isOnline: Boolean = true,
    val book: Book? = null,
    val isLoading: Boolean = false,
    /** Only meaningful while [book] is null. A failed refresh with a book on screen goes through a toast. */
    val loadError: TaxLoadError? = null,
    /** 403 PERMISSION_DENIED from the server: full-screen Forbidden state. */
    val forbidden: Boolean = false,
    /** Server rejected `to` (VALIDATION_FAILED); cleared when a date changes. */
    val serverRangeError: Boolean = false,
    val storeOpen: Boolean = false,
    val isExporting: Boolean = false,
    val exportCoolingDown: Boolean = false
) {
    val canView: Boolean get() = access.canView
    val noPermission: Boolean get() = access.permissionsLoaded && !access.canView

    val rangeError: BookRangeError?
        get() = when {
            to > today -> BookRangeError.Future
            BookPeriodRules.isTooLong(from, to) -> BookRangeError.TooLong
            serverRangeError -> BookRangeError.Server
            else -> null
        }

    /** The fields hold a period that is not the one on screen. */
    val isDirty: Boolean get() = from != appliedFrom || to != appliedTo

    /** Quick chip matching the chosen period, if any. */
    val selectedQuick: BookQuickRange?
        get() = BookQuickRange.entries.firstOrNull { quickRangeOf(it, today) == (from to to) }

    val isEmptyBook: Boolean get() = book?.isEmpty == true

    /**
     * Export needs the network, a valid period and the book of that same period on screen (so the file matches what the
     * user sees). Not blocked by an expired plan (BR-SUB-03).
     */
    val exportEnabled: Boolean
        get() = canView && isOnline && !forbidden && book != null && !isLoading && !isDirty && rangeError == null &&
            !isExporting && !exportCoolingDown
}

sealed interface TaxBookUiEvent {
    data object OnScreenResumed : TaxBookUiEvent
    data object OnRetry : TaxBookUiEvent
    data class OnConnectivityChanged(val online: Boolean) : TaxBookUiEvent
    data class OnFromPicked(val date: VnDate) : TaxBookUiEvent
    data class OnToPicked(val date: VnDate) : TaxBookUiEvent
    data class OnQuickRange(val range: BookQuickRange) : TaxBookUiEvent
    data object OnToggleStore : TaxBookUiEvent
    data object OnExport : TaxBookUiEvent
}

sealed interface TaxBookUiEffect {
    data class ShowMessage(@StringRes val messageRes: Int) : TaxBookUiEffect
    data class ShareFile(val file: SharedTaxFile) : TaxBookUiEffect
}

/** Period of a quick chip, by today (Vietnam time). */
fun quickRangeOf(range: BookQuickRange, today: VnDate): Pair<VnDate, VnDate> = when (range) {
    BookQuickRange.Quarter -> BookPeriodRules.currentQuarter(today)
    BookQuickRange.PreviousQuarter -> BookPeriodRules.previousQuarter(today)
    BookQuickRange.Month -> BookPeriodRules.currentMonth(today)
    BookQuickRange.Year -> BookPeriodRules.currentYear(today)
}

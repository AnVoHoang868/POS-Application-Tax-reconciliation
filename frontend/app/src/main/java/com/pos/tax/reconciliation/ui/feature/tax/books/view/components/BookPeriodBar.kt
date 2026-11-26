package com.pos.tax.reconciliation.ui.feature.tax.books.view.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.tax.BookPeriodRules
import com.pos.tax.reconciliation.ui.common.PillChip
import com.pos.tax.reconciliation.ui.common.VnDateField
import com.pos.tax.reconciliation.ui.feature.tax.books.view.BookQuickRange
import com.pos.tax.reconciliation.ui.feature.tax.books.view.BookRangeError
import com.pos.tax.reconciliation.ui.feature.tax.books.view.TaxBookUiEvent
import com.pos.tax.reconciliation.ui.feature.tax.books.view.TaxBookUiState
import com.pos.tax.reconciliation.ui.feature.tax.components.isLargeFont
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Pinned period block: quick chips and two date fields (picker only, no typing). Changing a date reloads by itself. */
@Composable
fun BookPeriodBar(uiState: TaxBookUiState, onEvent: (TaxBookUiEvent) -> Unit, modifier: Modifier = Modifier) {
    Column(
        verticalArrangement = Arrangement.spacedBy(PosSpacing.s),
        modifier = modifier.fillMaxWidth().padding(horizontal = PosSpacing.l, vertical = PosSpacing.s).testTag("book_period")
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        ) {
            QuickChip(R.string.m11_book_chip_quarter, BookQuickRange.Quarter, uiState, onEvent)
            QuickChip(R.string.m11_book_chip_prev_quarter, BookQuickRange.PreviousQuarter, uiState, onEvent)
            QuickChip(R.string.m11_book_chip_month, BookQuickRange.Month, uiState, onEvent)
            QuickChip(R.string.m11_book_chip_year, BookQuickRange.Year, uiState, onEvent)
        }
        val error = uiState.rangeError?.let {
            stringResource(
                when (it) {
                    BookRangeError.TooLong, BookRangeError.Server -> R.string.m11_book_err_range_max
                    BookRangeError.Future -> R.string.m11_book_err_range_future
                }
            )
        }
        // The "from" field may go up to today: picking a start after the end moves the end along (toast tells the user).
        val fromField: @Composable (Modifier) -> Unit = { m ->
            VnDateField(
                label = stringResource(R.string.m11_book_from), value = uiState.from, minDate = null, maxDate = uiState.today,
                onPicked = { onEvent(TaxBookUiEvent.OnFromPicked(it)) }, modifier = m.testTag("book_from"), minYear = BookPeriodRules.MIN_YEAR
            )
        }
        val toField: @Composable (Modifier) -> Unit = { m ->
            VnDateField(
                label = stringResource(R.string.m11_book_to), value = uiState.to, minDate = uiState.from, maxDate = uiState.today,
                onPicked = { onEvent(TaxBookUiEvent.OnToPicked(it)) }, modifier = m.testTag("book_to"), error = error, minYear = BookPeriodRules.MIN_YEAR
            )
        }
        if (isLargeFont()) {
            Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) { fromField(Modifier.fillMaxWidth()); toField(Modifier.fillMaxWidth()) }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.s), verticalAlignment = Alignment.Top) {
                fromField(Modifier.weight(1f)); toField(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun QuickChip(label: Int, range: BookQuickRange, uiState: TaxBookUiState, onEvent: (TaxBookUiEvent) -> Unit) {
    PillChip(
        stringResource(label), uiState.selectedQuick == range, { onEvent(TaxBookUiEvent.OnQuickRange(range)) },
        height = PosSize.touch, modifier = Modifier.testTag("book_chip_${range.name}")
    )
}

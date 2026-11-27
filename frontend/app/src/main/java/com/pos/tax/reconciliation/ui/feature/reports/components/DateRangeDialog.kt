package com.pos.tax.reconciliation.ui.feature.reports.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.reports.ReportRange
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

private const val YEARS_BACK = 5

/**
 * Material date range picker for the "custom" period. Future days cannot be picked and "Apply" stays dimmed until both
 * ends are chosen and the range is within [ReportRange.MAX_DAYS] days, so the server never sees an over-long range.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportRangeDialog(
    initial: ReportRange,
    today: VnDate,
    onApply: (from: VnDate, to: VnDate) -> Unit,
    onDismiss: () -> Unit
) {
    val lastPickable = today.toPickerMillis()
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initial.from.toPickerMillis(),
        initialSelectedEndDateMillis = initial.to.toPickerMillis(),
        yearRange = (today.year - YEARS_BACK)..today.year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis <= lastPickable
            override fun isSelectableYear(year: Int): Boolean = year <= today.year
        }
    )
    val picked = state.selectedStartDateMillis?.let { start ->
        state.selectedEndDateMillis?.let { end -> ReportRange(VnDate.fromPickerMillis(start), VnDate.fromPickerMillis(end)) }
    }
    val tooLong = picked?.exceedsLimit == true
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { picked?.let { onApply(it.from, it.to) } },
                enabled = picked != null && !tooLong,
                modifier = Modifier.heightIn(min = PosSize.touch)
            ) { Text(stringResource(R.string.rep_range_apply)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = PosSize.touch)) { Text(stringResource(R.string.common_cancel)) }
        }
    ) {
        Column {
            DateRangePicker(
                state = state,
                title = { Text(stringResource(R.string.rep_range_title), modifier = Modifier.padding(PosSpacing.l)) },
                modifier = Modifier.height(PosSize.reportRangePickerHeight)
            )
            if (tooLong) {
                Text(
                    stringResource(R.string.rep_range_too_long, ReportRange.MAX_DAYS.toInt()),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = PosSpacing.l, vertical = PosSpacing.s)
                )
            }
        }
    }
}


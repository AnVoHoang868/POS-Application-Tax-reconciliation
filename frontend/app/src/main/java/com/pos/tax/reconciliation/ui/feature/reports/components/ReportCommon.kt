package com.pos.tax.reconciliation.ui.feature.reports.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.domain.model.reports.ReportRange
import com.pos.tax.reconciliation.ui.common.RetryButton
import com.pos.tax.reconciliation.ui.common.keepCurrencyTogether
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing


/** Label on the left, value on the right; [emphasis] makes the value bold (totals). */
@Composable
fun ReportStatRow(label: String, value: String, modifier: Modifier = Modifier, emphasis: Boolean = false, valueColor: Color = Color.Unspecified) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.m),
        modifier = modifier.fillMaxWidth().heightIn(min = PosSize.iconTileM)
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(
            value.keepCurrencyTogether(),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (emphasis) FontWeight.Bold else FontWeight.Normal,
            color = valueColor,
            textAlign = TextAlign.End
        )
    }
}

/** Text color of an amount: red when negative, the normal text color otherwise. */
@Composable
fun amountColor(value: Long): Color =
    if (value < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface

/** Money for display ("1.500.000 đ", "-200.000 đ"). */
fun money(value: Long): String = MoneyInput.format(value)

/** Spinner row under a list while the next page loads, or a retry button when that page failed. */
@Composable
fun ReportListFooter(isLoadingMore: Boolean, hasError: Boolean, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val loadingText = stringResource(R.string.rep_loading_more)
    when {
        isLoadingMore -> Row(
            horizontalArrangement = Arrangement.Center,
            modifier = modifier.fillMaxWidth().semantics { contentDescription = loadingText }
        ) {
            CircularProgressIndicator(Modifier.padding(PosSpacing.xs))
        }
        hasError -> Row(horizontalArrangement = Arrangement.Center, modifier = modifier.fillMaxWidth()) {
            RetryButton(stringResource(R.string.rep_retry), onRetry)
        }
    }
}

/** "01/11/2026 – 26/11/2026" for the period line and the empty hints. */
@Composable
fun rangeText(range: ReportRange): String = stringResource(R.string.rep_period_range, range.from.toDisplay(), range.to.toDisplay())

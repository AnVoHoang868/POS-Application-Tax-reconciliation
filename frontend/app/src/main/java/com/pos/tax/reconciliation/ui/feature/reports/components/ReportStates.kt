package com.pos.tax.reconciliation.ui.feature.reports.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.ArtEmptyState
import com.pos.tax.reconciliation.ui.common.EmptyArt
import com.pos.tax.reconciliation.ui.common.RetryButton
import com.pos.tax.reconciliation.ui.common.SkeletonRows
import com.pos.tax.reconciliation.ui.feature.reports.ReportError
import com.pos.tax.reconciliation.ui.feature.reports.ReportSection
import com.pos.tax.reconciliation.ui.feature.reports.errorMessageRes
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.PosSpacing

private const val SKELETON_ROWS = 3

/**
 * The four states of one block inside a LazyColumn: skeleton (first load), blocking error with its way out, the empty
 * hint ([isEmpty] decides) or the data, which [content] adds as items. [key] keeps item keys unique between blocks.
 */
fun <T : Any> LazyListScope.sectionItems(
    key: String,
    section: ReportSection<T>,
    onRetry: () -> Unit,
    onPickRange: () -> Unit,
    isEmpty: (T) -> Boolean,
    @StringRes emptyTitle: Int,
    emptyMessage: @Composable () -> String = { "" },
    content: LazyListScope.(T) -> Unit
) {
    val data = section.data
    val error = section.error
    when {
        data != null && isEmpty(data) -> item(key = "${key}_empty") { ReportEmpty(emptyTitle, emptyMessage(), Modifier.testTag("rep_empty_$key")) }
        data != null -> content(data)
        error != null -> item(key = "${key}_error") { ReportErrorBlock(error, onRetry, onPickRange, Modifier.testTag("rep_error_$key")) }
        else -> item(key = "${key}_loading") {
            SkeletonRows(SKELETON_ROWS, tag = "rep_loading_$key", description = stringResource(R.string.rep_loading))
        }
    }
}

/** Empty block: icon, what is missing and what to try next. */
@Composable
fun ReportEmpty(@StringRes title: Int, message: String, modifier: Modifier = Modifier) {
    ArtEmptyState(
        art = { EmptyArt(Icons.Default.BarChart, CashflowKind.Neutral, badges = false) },
        title = stringResource(title),
        message = message,
        modifier = modifier
    )
}

/**
 * Blocking error that fits inside a LazyColumn. A plan without reports gets an explanation card (no retry will help);
 * a refused period offers to pick another one; everything else offers a retry.
 */
@Composable
fun ReportErrorBlock(error: ReportError, onRetry: () -> Unit, onPickRange: () -> Unit, modifier: Modifier = Modifier) {
    if (error == ReportError.Entitlement) {
        EntitlementCard(modifier)
        return
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(PosSpacing.s),
        modifier = modifier.fillMaxWidth().padding(vertical = PosSpacing.l)
    ) {
        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        Text(
            stringResource(errorMessageRes(error)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        when (error) {
            ReportError.RangeInvalid -> RetryButton(stringResource(R.string.rep_pick_range_again), onPickRange)
            ReportError.Permission -> Unit
            else -> RetryButton(stringResource(R.string.rep_retry), onRetry)
        }
    }
}

@Composable
private fun EntitlementCard(modifier: Modifier) {
    AppSurfaceCard(modifier = modifier) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(PosSpacing.s),
            modifier = Modifier.fillMaxWidth().padding(PosSpacing.l)
        ) {
            Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(
                stringResource(R.string.rep_entitlement_title),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
            )
            Text(
                stringResource(R.string.rep_entitlement_message),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center
            )
        }
    }
}

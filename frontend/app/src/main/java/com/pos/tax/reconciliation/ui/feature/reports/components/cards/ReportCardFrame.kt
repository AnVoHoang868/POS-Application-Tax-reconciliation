package com.pos.tax.reconciliation.ui.feature.reports.components.cards

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.RetryButton
import com.pos.tax.reconciliation.ui.common.ShimmerBlock
import com.pos.tax.reconciliation.ui.common.SkeletonScope
import com.pos.tax.reconciliation.ui.feature.reports.ReportError
import com.pos.tax.reconciliation.ui.feature.reports.ReportSection
import com.pos.tax.reconciliation.ui.feature.reports.errorMessageRes
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

private const val SKELETON_FIGURE_WIDTH = 0.5f
private const val SKELETON_LINE_WIDTH = 0.8f

/**
 * One card of the Reports tab with its own four states: skeleton while loading, a blocking error with its way out, the
 * empty hint ([isEmpty], names the period) or the figure that [content] draws (a big number and one supporting line).
 * The card is only tappable when it has data, so a sub screen never opens on top of a failure.
 */
@Composable
fun <T : Any> ReportCardFrame(
    @StringRes title: Int,
    section: ReportSection<T>,
    isEmpty: (T) -> Boolean,
    emptyMessage: String,
    onClick: () -> Unit,
    onRetry: () -> Unit,
    onPickRange: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.(T) -> Unit
) {
    val data = section.data
    val loadingText = stringResource(R.string.rep_loading)
    AppSurfaceCard(modifier = modifier.testTag(tag), raised = true, onClick = if (data != null) onClick else null) {
        Column(
            verticalArrangement = Arrangement.spacedBy(PosSpacing.xs),
            modifier = Modifier.fillMaxWidth().padding(PosSpacing.l)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(title),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (data != null) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            when {
                data != null && isEmpty(data) -> Text(
                    emptyMessage, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("${tag}_empty")
                )
                data != null -> content(data)
                section.error != null -> CardError(section.error, onRetry, onPickRange, Modifier.testTag("${tag}_error"))
                else -> SkeletonScope {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(PosSpacing.s),
                        modifier = Modifier.fillMaxWidth().testTag("${tag}_loading").semantics { contentDescription = loadingText }
                    ) {
                        ShimmerBlock(Modifier.fillMaxWidth(SKELETON_FIGURE_WIDTH).height(PosSize.iconTileM))
                        ShimmerBlock(Modifier.fillMaxWidth(SKELETON_LINE_WIDTH).height(PosSpacing.l))
                    }
                }
            }
        }
    }
}

/** What went wrong inside a card and the one thing that can help: retry, pick another period, or nothing (plan, permission). */
@Composable
private fun CardError(error: ReportError, onRetry: () -> Unit, onPickRange: () -> Unit, modifier: Modifier = Modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s), modifier = modifier.fillMaxWidth()) {
        Text(
            stringResource(errorMessageRes(error)),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Start
        )
        when (error) {
            ReportError.RangeInvalid -> RetryButton(stringResource(R.string.rep_pick_range_again), onPickRange)
            ReportError.Permission, ReportError.Entitlement -> Unit
            else -> RetryButton(stringResource(R.string.rep_retry), onRetry)
        }
    }
}

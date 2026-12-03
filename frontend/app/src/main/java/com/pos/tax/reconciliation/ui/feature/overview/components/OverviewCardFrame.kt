package com.pos.tax.reconciliation.ui.feature.overview.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.RetryButton
import com.pos.tax.reconciliation.ui.common.SkeletonRows
import com.pos.tax.reconciliation.ui.feature.reports.ReportError
import com.pos.tax.reconciliation.ui.feature.reports.ReportSection
import com.pos.tax.reconciliation.ui.feature.reports.errorMessageRes
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** One card of the Overview: title, the "Xem chi tiết ›" corner (opens the matching report) and the body of the card. */
@Composable
fun OverviewCard(
    title: String,
    tag: String,
    onDetail: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    AppSurfaceCard(modifier = modifier.fillMaxWidth().testTag(tag)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(PosSpacing.m),
            modifier = Modifier.fillMaxWidth().padding(horizontal = PosSpacing.l, vertical = PosSpacing.m)
        ) {
            val detailDescription = stringResource(R.string.ov_card_detail_desc, title)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().heightIn(min = PosSize.touch)
                    .clickable(role = Role.Button, onClick = onDetail)
                    .semantics { contentDescription = detailDescription }
                    .testTag("${tag}_detail")
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            content()
        }
    }
}

/**
 * Body of one block: a skeleton while it loads, an error with its own retry when it failed, or [content]. Only this
 * card is affected; the other blocks keep their own state.
 */
@Composable
fun <T : Any> ColumnScope.OverviewSectionBody(section: ReportSection<T>, onRetry: () -> Unit, content: @Composable ColumnScope.(T) -> Unit) {
    val data = section.data
    val error = section.error
    when {
        data != null -> content(data)
        error != null -> OverviewBlockError(error, onRetry)
        else -> SkeletonRows(1, tag = "ov_block_loading", description = stringResource(R.string.ov_block_loading))
    }
}

@Composable
private fun OverviewBlockError(error: ReportError, onRetry: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(PosSpacing.s),
        modifier = Modifier.fillMaxWidth().testTag("ov_block_error")
    ) {
        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        Text(
            stringResource(errorMessageRes(error)), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        // A plan without reports or a missing permission is not fixed by trying again.
        if (error != ReportError.Entitlement && error != ReportError.Permission) RetryButton(stringResource(R.string.ov_retry), onRetry)
    }
}

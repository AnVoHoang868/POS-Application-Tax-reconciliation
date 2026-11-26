package com.pos.tax.reconciliation.ui.feature.reconciliation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.RetryButton
import com.pos.tax.reconciliation.ui.feature.reconciliation.ReconLoadError
import com.pos.tax.reconciliation.ui.feature.reconciliation.loadErrorRes
import com.pos.tax.reconciliation.ui.feature.reconciliation.resultLabelRes
import com.pos.tax.reconciliation.ui.feature.reconciliation.resultTone
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Chip of a reconciliation result, colored by [resultTone]. */
@Composable
fun ReconResultChip(result: ReconResult?, modifier: Modifier = Modifier) {
    AppStatusChip(text = stringResource(resultLabelRes(result)), tone = resultTone(result), modifier = modifier, accessible = true)
}

/**
 * Small blocking error that fits inside a LazyColumn (the full-screen error states cannot): icon, message and a retry
 * button of at least 48dp. [title] names what failed (optional).
 */
@Composable
fun ReconInlineError(error: ReconLoadError, onRetry: () -> Unit, modifier: Modifier = Modifier, title: String? = null) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(PosSpacing.s),
        modifier = modifier.fillMaxWidth().padding(vertical = PosSpacing.l)
    ) {
        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        if (title != null) Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(
            stringResource(loadErrorRes(error)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        RetryButton(stringResource(R.string.m10_rec_retry), onRetry)
    }
}

/** Label on the left, value on the right; [emphasis] makes the value bold (totals, differences). */
@Composable
fun ReconLabelValueRow(label: String, value: String, modifier: Modifier = Modifier, emphasis: Boolean = false) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.m),
        modifier = modifier.fillMaxWidth().heightIn(min = PosSize.iconTileM)
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (emphasis) FontWeight.Bold else FontWeight.Normal,
            textAlign = TextAlign.End
        )
    }
}

package com.pos.tax.reconciliation.ui.feature.reconciliation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import com.pos.tax.reconciliation.ui.common.AppSegmentedControl
import com.pos.tax.reconciliation.ui.feature.reconciliation.ReconTab
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Title "Đối soát", a refresh button and the "Nhập sao kê" button (dimmed offline or on an expired plan). */
@Composable
fun ReconHeaderRow(canImport: Boolean, onImport: () -> Unit, onRefresh: () -> Unit, modifier: Modifier = Modifier) {
    val refreshLabel = stringResource(R.string.m10_rec_refresh)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
        modifier = modifier.fillMaxWidth()
    ) {
        Text(
            stringResource(R.string.m10_rec_title),
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onRefresh, modifier = Modifier.size(PosSize.touch).semantics { contentDescription = refreshLabel }.testTag("recon_refresh")) {
            Icon(Icons.Default.Refresh, contentDescription = null)
        }
        FilledTonalButton(
            onClick = onImport,
            enabled = canImport,
            modifier = Modifier.heightIn(min = PosSize.touch).testTag("recon_import_button")
        ) {
            Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(PosSize.iconSmall))
            Spacer(Modifier.width(PosSpacing.s))
            Text(stringResource(R.string.m10_rec_import_button), maxLines = 1)
        }
    }
}

/** The three lists as a segmented control. */
@Composable
fun ReconTabs(selected: ReconTab, onSelect: (ReconTab) -> Unit, modifier: Modifier = Modifier) {
    val options = listOf(
        ReconTab.Pending to stringResource(R.string.m10_rec_tab_pending),
        ReconTab.Done to stringResource(R.string.m10_rec_tab_done),
        ReconTab.Unverified to stringResource(R.string.m10_rec_tab_unverified)
    )
    val description = stringResource(R.string.m10_rec_tabs_desc)
    AppSegmentedControl(
        options = options,
        selected = selected,
        onSelect = onSelect,
        modifier = modifier.fillMaxWidth().semantics { contentDescription = description }.testTag("recon_tabs")
    )
}

/** "N khoản, tổng X đ" above the unverified list. */
@Composable
fun UnverifiedTotalLine(total: Long, totalAmount: Long, modifier: Modifier = Modifier) {
    Text(
        stringResource(R.string.m10_rec_unverified_total, total.toInt(), MoneyInput.format(totalAmount)),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.testTag("recon_unverified_total")
    )
}

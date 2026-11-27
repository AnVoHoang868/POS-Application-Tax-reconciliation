package com.pos.tax.reconciliation.ui.feature.reconciliation.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.ui.common.AppSegmentedControl
import com.pos.tax.reconciliation.ui.feature.reconciliation.ReconTab
import com.pos.tax.reconciliation.ui.theme.AppWhite

/** Round "Nhập sao kê" button of the tab header, same look as the bell and the AI button. The label is the accessibility text. */
@Composable
fun ReconImportHeaderButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.m10_rec_import_button)
    IconButton(
        onClick = onClick,
        colors = IconButtonDefaults.iconButtonColors(containerColor = Color.White.copy(alpha = 0.18f), contentColor = AppWhite),
        modifier = modifier
            .semantics { contentDescription = description }
            .testTag("recon_import_button")
    ) {
        Icon(Icons.Default.FileUpload, contentDescription = null)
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

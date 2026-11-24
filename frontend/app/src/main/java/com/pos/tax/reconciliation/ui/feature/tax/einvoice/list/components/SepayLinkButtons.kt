package com.pos.tax.reconciliation.ui.feature.tax.einvoice.list.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.list.TaxEinvoiceListUiEvent
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/**
 * Lối vào hai màn SePay: "Kết nối SePay" (chỉ người có tax.manage vì nhập khóa cần quyền quản lý) và "Đối chiếu theo quý"
 * (mọi người có quyền xem).
 */
@Composable
fun SepayLinkButtons(canManage: Boolean, onEvent: (TaxEinvoiceListUiEvent) -> Unit) {
    Column {
        if (canManage) {
            LinkRow(Icons.Default.VpnKey, R.string.m11_sepay_open_setup, "einv_open_setup") { onEvent(TaxEinvoiceListUiEvent.OnOpenSetup) }
        }
        LinkRow(Icons.Default.CompareArrows, R.string.m11_recon_open, "einv_open_reconcile") { onEvent(TaxEinvoiceListUiEvent.OnOpenReconcile) }
    }
}

@Composable
private fun LinkRow(icon: androidx.compose.ui.graphics.vector.ImageVector, labelRes: Int, tag: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.padding(horizontal = PosSpacing.s).heightIn(min = PosSize.touch).testTag(tag)
    ) {
        Icon(icon, contentDescription = null)
        Text(stringResource(labelRes), modifier = Modifier.padding(start = PosSpacing.s))
    }
}

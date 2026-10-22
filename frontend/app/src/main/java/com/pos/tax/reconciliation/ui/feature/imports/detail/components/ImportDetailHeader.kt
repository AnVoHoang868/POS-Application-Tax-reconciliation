package com.pos.tax.reconciliation.ui.feature.imports.detail.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.pos.tax.reconciliation.core.util.IsoDate
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceipt
import com.pos.tax.reconciliation.ui.feature.imports.components.ReceiptStatusChip

/** Mã phiếu, trạng thái và thời gian nhập, căn giữa dưới biểu tượng phiếu. */
@Composable
internal fun ImportDetailHeader(receipt: ImportReceipt, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Text(
            text = receipt.receiptCode,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        ReceiptStatusChip(receipt)
        Text(
            text = IsoDate.formatDateTime(receipt.importTime ?: receipt.createdAt),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

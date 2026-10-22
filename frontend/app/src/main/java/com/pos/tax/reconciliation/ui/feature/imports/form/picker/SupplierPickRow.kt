package com.pos.tax.reconciliation.ui.feature.imports.form.picker

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.supplier.Supplier
import com.pos.tax.reconciliation.ui.common.AppAvatar
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.imports.components.ImportTag

/** Một dòng nhà cung cấp trong bảng chọn: phẳng, viền mảnh; dòng đang chọn đổi viền và hiện dấu tick. */
@Composable
internal fun SupplierPickRow(
    supplier: Supplier,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) primary.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            if (selected) 1.5.dp else 1.dp,
            if (selected) primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.defaultMinSize(minHeight = 64.dp).padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            AppAvatar(name = supplier.name, size = 44.dp, muted = !supplier.isActive)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = supplier.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = supplier.phone ?: stringResource(R.string.m3_supplier_no_phone),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                if (supplier.hasDebt) {
                    ImportTag(
                        stringResource(R.string.m3_supplier_debt_chip, CurrencyFormatter.formatVnd(supplier.currentDebt)),
                        ChipTone.Warning
                    )
                }
            }
            if (selected) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = primary, modifier = Modifier.size(24.dp))
            }
        }
    }
}

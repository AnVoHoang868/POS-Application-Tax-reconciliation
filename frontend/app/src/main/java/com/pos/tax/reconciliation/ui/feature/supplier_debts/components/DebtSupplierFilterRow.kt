package com.pos.tax.reconciliation.ui.feature.supplier_debts.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.supplierdebt.TopSupplierDebt
import com.pos.tax.reconciliation.ui.feature.products.components.PillChip

private val CHIP_HEIGHT = 48.dp

/**
 * Lọc theo nhà cung cấp nợ nhiều nhất (từ tổng quan). Chip "Mọi nhà cung cấp" bỏ lọc; chạm lại chip đang chọn cũng bỏ lọc.
 * Nhà cung cấp đang lọc luôn hiện dù không còn nằm trong danh sách nợ nhiều nhất.
 */
@Composable
internal fun DebtSupplierFilterRow(
    suppliers: List<TopSupplierDebt>,
    selected: TopSupplierDebt?,
    onSelect: (TopSupplierDebt) -> Unit,
    onClear: () -> Unit
) {
    val options = if (selected != null && suppliers.none { it.supplierId == selected.supplierId }) {
        listOf(selected) + suppliers
    } else {
        suppliers
    }
    if (options.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.m7_supplier_filter_label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        ) {
            PillChip(
                label = stringResource(R.string.m7_supplier_filter_all),
                selected = selected == null,
                onClick = onClear,
                height = CHIP_HEIGHT
            )
            options.forEach { supplier ->
                val isSelected = selected?.supplierId == supplier.supplierId
                PillChip(
                    label = supplier.name,
                    selected = isSelected,
                    onClick = { if (isSelected) onClear() else onSelect(supplier) },
                    height = CHIP_HEIGHT
                )
            }
        }
    }
}

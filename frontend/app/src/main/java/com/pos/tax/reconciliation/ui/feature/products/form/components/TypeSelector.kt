package com.pos.tax.reconciliation.ui.feature.products.form.components

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.ui.feature.products.form.ProductFormUiEvent
import com.pos.tax.reconciliation.ui.feature.products.form.ProductFormUiState
import com.pos.tax.reconciliation.ui.feature.products.labelRes

/** Thẻ chọn loại sản phẩm (hàng hóa / combo; dịch vụ chỉ hiện với sản phẩm cũ) kèm mô tả ngắn. */
@Composable
internal fun TypeSelector(uiState: ProductFormUiState, onEvent: (ProductFormUiEvent) -> Unit) {
    val enabled = !uiState.isEdit && !uiState.isSaving
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            // Loại Dịch vụ không còn cho tạo mới; chỉ hiện khi đang xem sản phẩm cũ thuộc loại này.
            ProductType.entries.filter { it != ProductType.SERVICE || uiState.productType == ProductType.SERVICE }.forEach { type ->
                TypeTile(
                    type = type,
                    selected = uiState.productType == type,
                    enabled = enabled,
                    onClick = { onEvent(ProductFormUiEvent.OnTypeChanged(type)) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        if (uiState.isEdit) {
            Text(
                stringResource(R.string.m2_form_type_locked),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp)
            )
        }
    }
}

@Composable
private fun TypeTile(
    type: ProductType,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val icon: ImageVector = when (type) {
        ProductType.GOODS -> Icons.Default.Inventory2
        ProductType.SERVICE -> Icons.Default.Build
        ProductType.COMBO -> Icons.Default.Layers
    }
    val description = when (type) {
        ProductType.GOODS -> R.string.m2_form_type_goods_desc
        ProductType.SERVICE -> R.string.m2_form_type_service_desc
        ProductType.COMBO -> R.string.m2_form_type_combo_desc
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) primary.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .alpha(if (enabled || selected) 1f else 0.5f)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp)
        ) {
            androidx.compose.foundation.layout.Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(if (selected) primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Icon(
                    icon, null,
                    tint = if (selected) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
            Text(
                stringResource(type.labelRes()),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (selected) primary else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                stringResource(description),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

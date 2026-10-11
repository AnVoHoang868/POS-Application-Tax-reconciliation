package com.pos.tax.reconciliation.ui.feature.products.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppSearchField

/** Thanh tìm kiếm sản phẩm kèm nút quét mã vạch ngay bên cạnh. */
@Composable
internal fun ProductSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onScan: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        AppSearchField(
            query = query,
            onQueryChange = onQueryChange,
            placeholder = stringResource(R.string.m2_search_hint),
            clearDescription = stringResource(R.string.m2_search_clear),
            modifier = Modifier.weight(1f)
        )
        FilledTonalIconButton(onClick = onScan, modifier = Modifier.size(52.dp)) {
            Icon(Icons.Default.QrCodeScanner, stringResource(R.string.m2_btn_scan))
        }
    }
}

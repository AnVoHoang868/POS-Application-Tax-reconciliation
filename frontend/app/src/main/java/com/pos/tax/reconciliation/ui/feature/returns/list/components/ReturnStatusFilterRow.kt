package com.pos.tax.reconciliation.ui.feature.returns.list.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.returns.ReturnStatus
import com.pos.tax.reconciliation.ui.feature.products.components.PillChip
import com.pos.tax.reconciliation.ui.feature.returns.labelRes
import com.pos.tax.reconciliation.ui.feature.returns.statusIcon

/** Lọc theo trạng thái, mỗi chip có biểu tượng. Người có quyền duyệt thấy "Chờ duyệt" đứng đầu. */
@Composable
internal fun ReturnStatusFilterRow(
    selected: ReturnStatus?,
    canApprove: Boolean,
    onSelect: (ReturnStatus?) -> Unit,
    modifier: Modifier = Modifier
) {
    val statuses = if (canApprove) {
        listOf(ReturnStatus.PENDING_APPROVAL, ReturnStatus.COMPLETED, ReturnStatus.REJECTED)
    } else {
        listOf(ReturnStatus.COMPLETED, ReturnStatus.PENDING_APPROVAL, ReturnStatus.REJECTED)
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
    ) {
        PillChip(
            label = stringResource(R.string.returns_filter_all),
            selected = selected == null,
            onClick = { onSelect(null) },
            leadingIcon = Icons.Default.FilterList
        )
        statuses.forEach { status ->
            PillChip(
                label = stringResource(status.labelRes()),
                selected = selected == status,
                onClick = { onSelect(status) },
                leadingIcon = status.statusIcon()
            )
        }
    }
}

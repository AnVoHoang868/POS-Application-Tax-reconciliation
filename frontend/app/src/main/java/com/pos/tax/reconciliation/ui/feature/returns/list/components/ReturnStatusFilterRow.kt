package com.pos.tax.reconciliation.ui.feature.returns.list.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.returns.ReturnStatus
import com.pos.tax.reconciliation.ui.feature.products.components.PillChip
import com.pos.tax.reconciliation.ui.feature.returns.labelRes

/** Lọc theo trạng thái. Người có quyền duyệt thấy "Chờ duyệt" đứng đầu. */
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
        PillChip(stringResource(R.string.returns_filter_all), selected == null, { onSelect(null) })
        statuses.forEach { status ->
            PillChip(stringResource(status.labelRes()), selected == status, { onSelect(status) })
        }
    }
}

package com.pos.tax.reconciliation.ui.feature.stockcount.detail.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.toDisplayString
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipTone
import java.math.BigDecimal

/** Tổng số lượng thừa và tổng số lượng thiếu của cả phiếu (chỉ người duyệt thấy). */
@Composable
internal fun StockCountTotalsRow(
    surplus: BigDecimal,
    deficit: BigDecimal,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StockCountInfoRow(
                label = stringResource(R.string.stockcount_detail_total_surplus),
                trailing = {
                    AppStatusChip(
                        text = (if (surplus.signum() > 0) "+" else "") + surplus.toDisplayString(),
                        tone = if (surplus.signum() > 0) ChipTone.Success else ChipTone.Neutral
                    )
                }
            )
            StockCountInfoRow(
                label = stringResource(R.string.stockcount_detail_total_deficit),
                trailing = {
                    AppStatusChip(
                        text = (if (deficit.signum() > 0) "-" else "") + deficit.toDisplayString(),
                        tone = if (deficit.signum() > 0) ChipTone.Error else ChipTone.Neutral
                    )
                }
            )
        }
    }
}

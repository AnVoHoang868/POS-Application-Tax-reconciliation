package com.pos.tax.reconciliation.ui.feature.stockcount.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.toDisplayString
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipTone
import java.math.BigDecimal

/** Nhãn chênh lệch kiểm kê: thừa (xanh), thiếu (đỏ), khớp (xám); kèm dấu và nhãn chữ để không chỉ dựa vào màu. */
@Composable
internal fun DiffChip(diff: BigDecimal, modifier: Modifier = Modifier) {
    when {
        diff.signum() > 0 -> AppStatusChip(
            text = stringResource(R.string.stockcount_diff_surplus, "+" + diff.toDisplayString()),
            tone = ChipTone.Success,
            modifier = modifier
        )
        diff.signum() < 0 -> AppStatusChip(
            text = stringResource(R.string.stockcount_diff_deficit, "-" + diff.abs().toDisplayString()),
            tone = ChipTone.Error,
            modifier = modifier
        )
        else -> AppStatusChip(
            text = stringResource(R.string.stockcount_diff_equal),
            tone = ChipTone.Neutral,
            modifier = modifier
        )
    }
}

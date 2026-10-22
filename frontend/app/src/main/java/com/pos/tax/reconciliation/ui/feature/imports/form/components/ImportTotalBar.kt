package com.pos.tax.reconciliation.ui.feature.imports.form.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter

/** Thanh cố định cuối màn: tổng tiền hàng và nút "Xem lại & lưu" (mờ cho đến khi đủ điều kiện). */
@Composable
internal fun ImportTotalBar(
    total: Long,
    enabled: Boolean,
    onReview: () -> Unit,
    modifier: Modifier = Modifier
) {
    AppBottomActionBar(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.m3i_form_total_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    CurrencyFormatter.formatVnd(total),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            AppPrimaryButton(
                text = stringResource(R.string.m3i_form_review_btn),
                onClick = onReview,
                enabled = enabled,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

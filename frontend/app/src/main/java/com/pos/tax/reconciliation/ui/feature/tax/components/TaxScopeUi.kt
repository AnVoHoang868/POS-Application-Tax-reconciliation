package com.pos.tax.reconciliation.ui.feature.tax.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.tax.PitMethod
import com.pos.tax.reconciliation.domain.model.tax.ScopeReason
import com.pos.tax.reconciliation.domain.model.tax.TaxScope
import com.pos.tax.reconciliation.ui.common.AppIconTile
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.statusTone
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Câu giải thích ngoài phạm vi theo `scope_reason`; lý do lạ dùng câu chung. */
@StringRes
fun scopeMessageRes(reason: String?): Int = when (reason) {
    ScopeReason.FORCED_OVER_3B -> R.string.m11_prof_scope_out_message
    else -> R.string.m11_prof_scope_out_stored
}

/**
 * Thẻ trạng thái phạm vi của hồ sơ (đầu màn S2): phương pháp cố định "Theo % doanh thu", chip trong/ngoài phạm vi.
 * Không chạm được, không có điều khiển.
 */
@Composable
fun TaxProfileStatusCard(scope: TaxScope, storedMethod: PitMethod = PitMethod.REVENUE_PERCENT, modifier: Modifier = Modifier) {
    val tone = statusTone(if (scope.isOutOfScope) ChipTone.Warning else ChipTone.Success)
    AppSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(PosSpacing.l), verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
                AppIconTile(Icons.Default.Tune, tone.container, tone.onContainer, size = PosSize.iconTileM)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.m11_prof_method_fixed_title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(if (storedMethod == PitMethod.PROFIT_BASED) R.string.m11_method_profit else R.string.m11_method_percent), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
            AppStatusChip(
                    text = stringResource(if (scope.isOutOfScope) R.string.m11_prof_scope_out_chip else R.string.m11_prof_scope_ok),
                    tone = if (scope.isOutOfScope) ChipTone.Warning else ChipTone.Success,
                    icon = if (scope.isOutOfScope) Icons.Default.Block else Icons.Default.CheckCircle,
                    accessible = true
            )
            Text(stringResource(R.string.m11_prof_method_fixed_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Thẻ cảnh báo vàng "Ngoài phạm vi hỗ trợ" (không dùng đỏ vì người dùng không làm sai). [onOpenProfile] hiện nút nếu có. */
@Composable
fun TaxScopeAlert(scope: TaxScope, modifier: Modifier = Modifier, short: Boolean = false, onOpenProfile: (() -> Unit)? = null) {
    if (!scope.isOutOfScope) return
    TaxAlertCard(
        tone = ChipTone.Warning,
        icon = Icons.Default.Block,
        title = stringResource(R.string.m11_prof_scope_out_title),
        message = stringResource(if (short) R.string.m11_prof_scope_out_short else scopeMessageRes(scope.reason)),
        modifier = modifier,
        action = onOpenProfile?.let { open ->
            { TextButton(onClick = open, modifier = Modifier.heightIn(min = PosSize.touch)) { Text(stringResource(R.string.m11_ov_open_profile)) } }
        }
    )
}

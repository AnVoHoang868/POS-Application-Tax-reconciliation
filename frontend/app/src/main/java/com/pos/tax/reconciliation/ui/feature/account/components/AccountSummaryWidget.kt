package com.pos.tax.reconciliation.ui.feature.account.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountSummary
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.ui.theme.AppWhite
import com.pos.tax.reconciliation.ui.theme.OnBrandMuted

/** Khối tổng số dư đặt trong đầu trang teal: nhãn nhỏ, số lớn ở giữa, nút ẩn/hiện số dư. */
@Composable
fun AccountHeroTotal(
    totalBalance: Long,
    isBalanceHidden: Boolean,
    onToggleBalanceVisibility: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.account_total_balance_title),
            style = MaterialTheme.typography.bodyMedium,
            color = OnBrandMuted,
            textAlign = TextAlign.Center
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.size(48.dp))
            Text(
                text = CurrencyFormatter.formatMasked(totalBalance, isBalanceHidden),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = AppWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f, fill = false)
            )
            IconButton(onClick = onToggleBalanceVisibility, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = if (isBalanceHidden) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = stringResource(R.string.account_toggle_balance_visibility),
                    tint = AppWhite
                )
            }
        }
    }
}

/** Ba thẻ nhỏ theo loại tài khoản, đè lên mép dưới đầu trang; chạm để lọc danh sách. */
@Composable
fun AccountTypeCards(
    summary: AccountSummary?,
    isBalanceHidden: Boolean,
    selectedTypeFilter: AccountType?,
    onSelectTypeFilter: (AccountType?) -> Unit,
    modifier: Modifier = Modifier
) {
    val active = summary?.accounts.orEmpty().filter { it.status == AccountStatus.ACTIVE }
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(
            AccountType.CASH to (summary?.cashBalance ?: 0L),
            AccountType.BANK to (summary?.bankBalance ?: 0L),
            AccountType.E_WALLET to (summary?.eWalletBalance ?: 0L)
        ).forEach { (type, amount) ->
            val style = accountTypeStyle(type)
            val selected = selectedTypeFilter == type
            Surface(
                onClick = { onSelectTypeFilter(if (selected) null else type) },
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 3.dp,
                border = BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) style.tint else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier.weight(1f)
            ) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 12.dp)) {
                    Box(
                        modifier = Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(style.container),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(style.icon, null, tint = style.tint, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(style.labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isBalanceHidden) "••••" else CurrencyFormatter.formatCompact(amount),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.acc_ui_accounts_count, active.count { it.accountType == type }),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

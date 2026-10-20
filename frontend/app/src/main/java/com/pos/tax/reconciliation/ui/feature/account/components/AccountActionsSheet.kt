package com.pos.tax.reconciliation.ui.feature.account.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.ui.theme.SemanticError

/** Bảng thao tác của một tài khoản; hiện mục nào do cờ quyền quyết định (giống menu cũ). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountActionsSheet(
    account: Account,
    canManage: Boolean,
    canTransfer: Boolean,
    onDismiss: () -> Unit,
    onTransfer: (Account) -> Unit,
    onEdit: (Account) -> Unit,
    onAdjust: (Account) -> Unit,
    onClose: (Account) -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
            Text(
                text = account.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
            )
            Text(
                text = CurrencyFormatter.formatVnd(account.currentBalance),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
            )
            if (canTransfer) ActionRow(Icons.Default.SwapHoriz, stringResource(R.string.m1_acc_action_transfer), null) {
                onDismiss(); onTransfer(account)
            }
            if (canManage) {
                ActionRow(Icons.Default.Edit, stringResource(R.string.account_action_edit), null) {
                    onDismiss(); onEdit(account)
                }
                ActionRow(Icons.Default.Tune, stringResource(R.string.account_action_adjust), null) {
                    onDismiss(); onAdjust(account)
                }
                ActionRow(Icons.Default.DeleteOutline, stringResource(R.string.account_action_close), SemanticError) {
                    onDismiss(); onClose(account)
                }
            }
        }
    }
}

@Composable
private fun ActionRow(icon: ImageVector, label: String, danger: Color?, onClick: () -> Unit) {
    val tint = danger ?: MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp)) }
        Spacer(Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = danger ?: MaterialTheme.colorScheme.onSurface
        )
    }
}

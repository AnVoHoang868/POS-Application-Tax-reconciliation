package com.pos.tax.reconciliation.ui.feature.staff.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.ui.common.AppAvatar
import com.pos.tax.reconciliation.ui.feature.products.components.StatusBadge
import com.pos.tax.reconciliation.ui.feature.staff.StaffListUiEvent
import com.pos.tax.reconciliation.ui.feature.staff.roleLabelRes

/** Bảng thao tác với một nhân viên (thay cho menu thả xuống): sửa, khóa/mở khóa, đặt lại mật khẩu, xóa. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StaffActionsSheet(
    staff: UserProfile,
    onDismiss: () -> Unit,
    onEvent: (StaffListUiEvent) -> Unit
) {
    val isLocked = staff.status.equals("LOCKED", ignoreCase = true)
    val displayName = staff.fullName.ifEmpty { staff.username }
    val roleColor = when (staff.role) {
        UserRole.ADMIN -> MaterialTheme.colorScheme.error
        UserRole.MANAGER -> MaterialTheme.colorScheme.primary
        UserRole.STAFF -> MaterialTheme.colorScheme.secondary
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                AppAvatar(name = displayName, size = 52.dp, muted = isLocked, imageUrl = staff.avatar)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    StatusBadge(stringResource(roleLabelRes(staff.role)), roleColor)
                }
            }
            HorizontalDivider(modifier = Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)

            SheetAction(Icons.Default.Edit, stringResource(R.string.m1_staff_menu_edit)) {
                onDismiss(); onEvent(StaffListUiEvent.OnEditClick(staff))
            }
            SheetAction(
                icon = if (isLocked) Icons.Default.LockOpen else Icons.Default.Lock,
                label = stringResource(if (isLocked) R.string.m1_staff_menu_unlock else R.string.m1_staff_menu_lock)
            ) {
                onDismiss(); onEvent(StaffListUiEvent.OnLockClick(staff))
            }
            SheetAction(Icons.Default.LockReset, stringResource(R.string.m1_staff_menu_reset)) {
                onDismiss(); onEvent(StaffListUiEvent.OnResetPasswordClick(staff))
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
            SheetAction(Icons.Default.Delete, stringResource(R.string.m1_staff_menu_delete), destructive = true) {
                onDismiss(); onEvent(StaffListUiEvent.OnDeleteClick(staff))
            }
        }
    }
}

@Composable
private fun SheetAction(
    icon: ImageVector,
    label: String,
    destructive: Boolean = false,
    onClick: () -> Unit
) {
    val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp)
    ) {
        Icon(icon, contentDescription = null, tint = if (destructive) tint else MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = tint)
    }
}

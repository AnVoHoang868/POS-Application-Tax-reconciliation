package com.pos.tax.reconciliation.ui.feature.staff.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.ui.common.AppDropdownMenu
import com.pos.tax.reconciliation.ui.common.AppMenuItem
import com.pos.tax.reconciliation.ui.feature.products.components.StatusBadge
import com.pos.tax.reconciliation.ui.feature.staff.StaffListUiEvent
import com.pos.tax.reconciliation.ui.feature.staff.roleLabelRes
import com.pos.tax.reconciliation.ui.theme.SemanticSuccess
import com.pos.tax.reconciliation.ui.theme.SemanticWarning

/** Thẻ nhân viên: ảnh chữ cái đầu, tên, tài khoản, nhãn vai trò / trạng thái, menu thao tác. */
@Composable
internal fun StaffItemCard(
    staff: UserProfile,
    canAct: Boolean,
    onEvent: (StaffListUiEvent) -> Unit
) {
    val isLocked = staff.status.equals("LOCKED", ignoreCase = true)
    var menuOpen by remember { mutableStateOf(false) }
    val displayName = staff.fullName.ifEmpty { staff.username }
    val roleColor = when (staff.role) {
        UserRole.ADMIN -> MaterialTheme.colorScheme.error
        UserRole.MANAGER -> MaterialTheme.colorScheme.primary
        UserRole.STAFF -> MaterialTheme.colorScheme.secondary
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = if (canAct) 2.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(contentAlignment = Alignment.BottomEnd) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .background(roleColor.copy(alpha = 0.14f), CircleShape)
                ) {
                    Text(
                        text = displayName.trim().firstOrNull()?.uppercase() ?: "?",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = roleColor
                    )
                }
                Box(
                    modifier = Modifier
                        .size(13.dp)
                        .background(MaterialTheme.colorScheme.surface, CircleShape)
                        .padding(2.dp)
                        .background(if (isLocked) SemanticWarning else SemanticSuccess, CircleShape)
                )
            }

            Spacer(Modifier.width(12.dp))

            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = staff.email ?: staff.username,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 2.dp)) {
                    StatusBadge(stringResource(roleLabelRes(staff.role)), roleColor)
                    if (isLocked) {
                        StatusBadge(stringResource(R.string.m1_staff_badge_locked), SemanticWarning)
                    } else if (staff.mustChangePassword) {
                        StatusBadge(stringResource(R.string.m1_staff_badge_must_change), SemanticWarning)
                    }
                }
            }

            if (canAct) {
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Default.MoreVert, stringResource(R.string.m1_staff_menu_more))
                    }
                    AppDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        AppMenuItem(
                            text = stringResource(R.string.m1_staff_menu_edit),
                            icon = Icons.Default.Edit,
                            onClick = { menuOpen = false; onEvent(StaffListUiEvent.OnEditClick(staff)) }
                        )
                        AppMenuItem(
                            text = stringResource(if (isLocked) R.string.m1_staff_menu_unlock else R.string.m1_staff_menu_lock),
                            icon = if (isLocked) Icons.Default.LockOpen else Icons.Default.Lock,
                            onClick = { menuOpen = false; onEvent(StaffListUiEvent.OnLockClick(staff)) }
                        )
                        AppMenuItem(
                            text = stringResource(R.string.m1_staff_menu_reset),
                            icon = Icons.Default.LockReset,
                            onClick = { menuOpen = false; onEvent(StaffListUiEvent.OnResetPasswordClick(staff)) }
                        )
                        AppMenuItem(
                            text = stringResource(R.string.m1_staff_menu_delete),
                            icon = Icons.Default.Delete,
                            destructive = true,
                            onClick = { menuOpen = false; onEvent(StaffListUiEvent.OnDeleteClick(staff)) }
                        )
                    }
                }
            }
        }
    }
}

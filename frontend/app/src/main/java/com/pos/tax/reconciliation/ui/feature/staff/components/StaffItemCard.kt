package com.pos.tax.reconciliation.ui.feature.staff.components

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.ui.feature.staff.StaffListUiEvent
import com.pos.tax.reconciliation.ui.feature.staff.roleLabelRes
import com.pos.tax.reconciliation.ui.theme.SemanticSuccess
import com.pos.tax.reconciliation.ui.theme.SemanticWarning

@Composable
internal fun StaffItemCard(
    staff: UserProfile,
    canAct: Boolean,
    onEvent: (StaffListUiEvent) -> Unit
) {
    val isLocked = staff.status.equals("LOCKED", ignoreCase = true)
    var menuOpen by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = staff.fullName.ifEmpty { staff.username },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (isLocked) SemanticWarning else SemanticSuccess)
                    )
                }
                Text(
                    text = staff.email ?: staff.username,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                if (isLocked || staff.mustChangePassword) {
                    Text(
                        text = stringResource(
                            id = if (isLocked) R.string.m1_staff_badge_locked else R.string.m1_staff_badge_must_change
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = SemanticWarning
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = stringResource(id = roleLabelRes(staff.role)),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (canAct) {
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = stringResource(id = R.string.m1_staff_menu_more)
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(id = R.string.m1_staff_menu_edit)) },
                            onClick = { menuOpen = false; onEvent(StaffListUiEvent.OnEditClick(staff)) }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(stringResource(id = if (isLocked) R.string.m1_staff_menu_unlock else R.string.m1_staff_menu_lock))
                            },
                            onClick = { menuOpen = false; onEvent(StaffListUiEvent.OnLockClick(staff)) }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(id = R.string.m1_staff_menu_reset)) },
                            onClick = { menuOpen = false; onEvent(StaffListUiEvent.OnResetPasswordClick(staff)) }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(id = R.string.m1_staff_menu_delete),
                                    color = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = { menuOpen = false; onEvent(StaffListUiEvent.OnDeleteClick(staff)) }
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.width(12.dp))
            }
        }
    }
}

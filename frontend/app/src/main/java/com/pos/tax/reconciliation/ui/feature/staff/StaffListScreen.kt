package com.pos.tax.reconciliation.ui.feature.staff

import androidx.compose.foundation.layout.PaddingValues
import com.pos.tax.reconciliation.ui.common.LocalContentBottomInset
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.rememberSnackMessage
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.ui.theme.SemanticSuccess
import com.pos.tax.reconciliation.ui.theme.SemanticWarning

@Composable
fun StaffListScreen(
    viewModel: StaffListViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val showMessage = rememberSnackMessage()

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is StaffListUiEffect.ShowToast -> showMessage(effect.message)
            }
        }
    }

    StaffListContent(uiState = uiState, onEvent = viewModel::onEvent)
    StaffDialogs(uiState = uiState, onEvent = viewModel::onEvent)
}

@Composable
private fun StaffListContent(
    uiState: StaffListUiState,
    onEvent: (StaffListUiEvent) -> Unit
) {
    // Không dùng Scaffold: đây là tab con của DashboardScreen
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(id = R.string.staff_screen_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(id = R.string.m1_staff_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (uiState.canManage) {
                Button(
                    onClick = { onEvent(StaffListUiEvent.OnAddClick) },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(imageVector = Icons.Default.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = stringResource(id = R.string.m1_staff_btn_add))
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        when {
            uiState.isLoading && uiState.staffList.isEmpty() -> LoadingState()

            uiState.loadError != null && uiState.staffList.isEmpty() -> ErrorState(
                message = uiState.loadError,
                retryLabel = stringResource(id = R.string.m1_retry),
                onRetry = { onEvent(StaffListUiEvent.OnRefresh) }
            )

            !uiState.canManage -> EmptyState(
                icon = Icons.Default.Lock,
                title = stringResource(id = R.string.m1_staff_no_access)
            )

            uiState.staffList.isEmpty() -> EmptyState(
                icon = Icons.Default.Badge,
                title = stringResource(id = R.string.staff_empty_list),
                actionLabel = stringResource(id = R.string.m1_staff_btn_add),
                onAction = { onEvent(StaffListUiEvent.OnAddClick) }
            )

            else -> {
                StaffStatsRow(staffList = uiState.staffList)
                Spacer(modifier = Modifier.height(16.dp))
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = LocalContentBottomInset.current)
                ) {
                    items(uiState.staffList, key = { it.id }) { staff ->
                        StaffItemCard(
                            staff = staff,
                            canAct = uiState.canManage &&
                                staff.role != UserRole.ADMIN &&
                                staff.id != uiState.currentUserId,
                            onEvent = onEvent
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CenterBox(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun StaffStatsRow(staffList: List<UserProfile>) {
    val active = staffList.count { it.status.equals("ACTIVE", ignoreCase = true) }
    val locked = staffList.count { it.status.equals("LOCKED", ignoreCase = true) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StatMiniCard(stringResource(id = R.string.m1_staff_stat_total), staffList.size.toString(), Modifier.weight(1f))
        StatMiniCard(stringResource(id = R.string.m1_staff_stat_active), active.toString(), Modifier.weight(1f))
        StatMiniCard(stringResource(id = R.string.m1_staff_stat_locked), locked.toString(), Modifier.weight(1f))
    }
}

@Composable
private fun StatMiniCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun StaffItemCard(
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

fun roleLabelRes(role: UserRole): Int = when (role) {
    UserRole.ADMIN -> R.string.m1_staff_role_admin
    UserRole.MANAGER -> R.string.m1_staff_role_manager
    UserRole.STAFF -> R.string.m1_staff_role_staff
}

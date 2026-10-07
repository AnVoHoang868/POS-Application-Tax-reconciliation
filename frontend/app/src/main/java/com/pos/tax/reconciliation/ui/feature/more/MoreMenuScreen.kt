package com.pos.tax.reconciliation.ui.feature.more

import com.pos.tax.reconciliation.ui.common.LocalContentBottomInset
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.rememberSnackMessage
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import com.pos.tax.reconciliation.ui.feature.lock.AppLockSettingsDialog
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.AppFeature
import com.pos.tax.reconciliation.domain.model.isVisibleFor
import com.pos.tax.reconciliation.domain.model.UserRole

@Composable
fun MoreMenuScreen(
    viewModel: MoreMenuViewModel = hiltViewModel(),
    onNavigateToStaff: () -> Unit,
    onNavigateToWarranty: () -> Unit,
    onNavigateToProducts: () -> Unit,
    onNavigateToAiChat: () -> Unit,
    onNavigateToAccounts: () -> Unit = {},
    onNavigateToChangePassword: () -> Unit = {},
    onNavigateToStoreProfile: () -> Unit = {},
    onNavigateToLogin: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val showMessage = rememberSnackMessage()

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                MoreMenuUiEffect.NavigateToStaff -> onNavigateToStaff()
                MoreMenuUiEffect.NavigateToWarranty -> onNavigateToWarranty()
                MoreMenuUiEffect.NavigateToProducts -> onNavigateToProducts()
                MoreMenuUiEffect.NavigateToAiChat -> onNavigateToAiChat()
                MoreMenuUiEffect.NavigateToAccounts -> onNavigateToAccounts()
                MoreMenuUiEffect.NavigateToChangePassword -> onNavigateToChangePassword()
                MoreMenuUiEffect.NavigateToStoreProfile -> onNavigateToStoreProfile()
                MoreMenuUiEffect.NavigateToLogin -> onNavigateToLogin()
                is MoreMenuUiEffect.ShowToast -> showMessage(effect.message)
            }
        }
    }

    MoreMenuContent(
        uiState = uiState,
        onEvent = viewModel::onEvent
    )
}

@Composable
private fun MoreMenuContent(
    uiState: MoreMenuUiState,
    onEvent: (MoreMenuUiEvent) -> Unit
) {
    var showLockSettings by remember { mutableStateOf(false) }
    if (showLockSettings) {
        AppLockSettingsDialog(onDismiss = { showLockSettings = false })
    }

    // NO SCAFFOLD - Internal child tab inside DashboardScreen
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + LocalContentBottomInset.current)
    ) {
        // Top Banner Header Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary
                    )
                }

                Spacer(modifier = Modifier.width(16.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = uiState.userName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = uiState.storeName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }

                RoleBadge(role = uiState.role)
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // SECTION 1: Quản trị & Cửa hàng
        Text(
            text = stringResource(id = R.string.more_section_admin),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        Spacer(modifier = Modifier.height(8.dp))

        if (AppFeature.STAFF_MANAGEMENT.isVisibleFor(uiState.permissions)) {
            MenuTileItem(
                icon = Icons.Default.Badge,
                title = stringResource(id = R.string.nav_staff),
                description = stringResource(id = R.string.more_staff_desc),
                onClick = { onEvent(MoreMenuUiEvent.OnNavigateToStaff) }
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (AppFeature.ACCOUNTS_AND_CASHBOOK.isVisibleFor(uiState.permissions)) {
            MenuTileItem(
                icon = Icons.Default.AccountBalanceWallet,
                title = stringResource(id = R.string.nav_accounts),
                description = stringResource(id = R.string.nav_accounts_desc),
                onClick = { onEvent(MoreMenuUiEvent.OnNavigateToAccounts) }
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        MenuTileItem(
            icon = Icons.Default.Store,
            title = stringResource(id = R.string.more_store_profile_title),
            description = stringResource(id = R.string.more_store_profile_desc),
            onClick = { onEvent(MoreMenuUiEvent.OnNavigateToStoreProfile) }
        )

        Spacer(modifier = Modifier.height(20.dp))

        // SECTION 2: Tiện ích & Hàng hóa
        Text(
            text = stringResource(id = R.string.more_section_tools),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        Spacer(modifier = Modifier.height(8.dp))

        if (AppFeature.PRODUCTS.isVisibleFor(uiState.permissions)) {
            MenuTileItem(
                icon = Icons.Default.Inventory,
                title = stringResource(id = R.string.product_screen_title),
                description = stringResource(id = R.string.more_products_desc),
                onClick = { onEvent(MoreMenuUiEvent.OnNavigateToProducts) }
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (AppFeature.WARRANTY.isVisibleFor(uiState.permissions)) {
            MenuTileItem(
                icon = Icons.Default.Verified,
                title = stringResource(id = R.string.nav_warranty),
                description = stringResource(id = R.string.more_warranty_desc),
                onClick = { onEvent(MoreMenuUiEvent.OnNavigateToWarranty) }
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (AppFeature.AI_ASSISTANT.isVisibleFor(uiState.permissions)) {
            MenuTileItem(
                icon = Icons.Default.AutoAwesome,
                title = stringResource(id = R.string.ai_screen_title),
                description = stringResource(id = R.string.more_ai_desc),
                onClick = { onEvent(MoreMenuUiEvent.OnNavigateToAiChat) }
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        Spacer(modifier = Modifier.height(12.dp))

        // SECTION 3: Hệ thống & Đăng xuất
        Text(
            text = stringResource(id = R.string.more_section_system),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        Spacer(modifier = Modifier.height(8.dp))

        MenuTileItem(
            icon = Icons.Default.Fingerprint,
            title = stringResource(id = R.string.m1_lock_settings_title),
            description = stringResource(id = R.string.m1_more_lock_desc),
            onClick = { showLockSettings = true }
        )

        Spacer(modifier = Modifier.height(8.dp))

        MenuTileItem(
            icon = Icons.Default.Lock,
            title = stringResource(id = R.string.m1_cp_title),
            description = stringResource(id = R.string.m1_more_change_password_desc),
            onClick = { onEvent(MoreMenuUiEvent.OnNavigateToChangePassword) }
        )

        Spacer(modifier = Modifier.height(8.dp))

        MenuTileItem(
            icon = Icons.Default.Print,
            title = stringResource(id = R.string.more_printer_title),
            description = stringResource(id = R.string.more_printer_desc),
            onClick = { /* Open Printer Settings */ }
        )

        Spacer(modifier = Modifier.height(8.dp))

        MenuTileItem(
            icon = Icons.AutoMirrored.Filled.ExitToApp,
            title = "Đăng xuất",
            description = stringResource(id = R.string.more_logout_desc),
            iconTint = MaterialTheme.colorScheme.error,
            onClick = { onEvent(MoreMenuUiEvent.OnLogoutClick) }
        )
    }
}

@Composable
private fun MenuTileItem(
    icon: ImageVector,
    title: String,
    description: String,
    iconTint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(iconTint.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline
            )
        }
    }
}

@Composable
private fun RoleBadge(role: UserRole) {
    val (bgColor, textColor) = when (role) {
        UserRole.ADMIN -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        UserRole.MANAGER -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        UserRole.STAFF -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = role.name,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = textColor
        )
    }
}

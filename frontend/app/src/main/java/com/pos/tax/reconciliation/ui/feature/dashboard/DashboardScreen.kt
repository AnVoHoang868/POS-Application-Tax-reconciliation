package com.pos.tax.reconciliation.ui.feature.dashboard

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.ui.feature.ai_chat.AiChatScreen
import com.pos.tax.reconciliation.ui.feature.imports.ImportsScreen
import com.pos.tax.reconciliation.ui.feature.more.MoreMenuScreen
import com.pos.tax.reconciliation.ui.feature.overview.OverviewScreen
import com.pos.tax.reconciliation.ui.feature.pos.PosScreen
import com.pos.tax.reconciliation.ui.feature.products.ProductsScreen
import com.pos.tax.reconciliation.ui.feature.reconciliation.ReconciliationScreen
import com.pos.tax.reconciliation.ui.feature.reports.ReportsScreen
import com.pos.tax.reconciliation.ui.feature.staff.StaffListScreen
import com.pos.tax.reconciliation.ui.feature.supplier_debts.SupplierDebtsScreen
import com.pos.tax.reconciliation.ui.feature.tax.TaxScreen
import com.pos.tax.reconciliation.ui.feature.warranty.WarrantyScreen
import com.pos.tax.reconciliation.ui.navigation.ScreenDestination

@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel = hiltViewModel(),
    onNavigateToLogin: () -> Unit,
    onNavigateToAccounts: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                DashboardUiEffect.NavigateToLogin -> onNavigateToLogin()
                is DashboardUiEffect.ShowToast -> Toast.makeText(context, effect.message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    DashboardContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateToAccounts = onNavigateToAccounts
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DashboardContent(
    uiState: DashboardUiState,
    onEvent: (DashboardUiEvent) -> Unit,
    onNavigateToAccounts: () -> Unit = {}
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Store,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = uiState.storeName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = uiState.userName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        RoleBadge(role = uiState.currentRole)
                    }
                },
                actions = {
                    IconButton(onClick = { onEvent(DashboardUiEvent.OnLogoutClick) }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                            contentDescription = "Logout",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            if (uiState.availableNavItems.isNotEmpty()) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 8.dp
                ) {
                    uiState.availableNavItems.forEach { item ->
                        val selected = uiState.selectedRoute == item.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = { onEvent(DashboardUiEvent.OnTabSelected(item.route)) },
                            icon = { Icon(imageVector = item.icon, contentDescription = null) },
                            label = {
                                Text(
                                    text = stringResource(id = item.titleRes),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        )
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            when (uiState.selectedRoute) {
                ScreenDestination.Overview.route -> OverviewScreen(
                    onNavigateToPos = { onEvent(DashboardUiEvent.OnTabSelected(ScreenDestination.Pos.route)) },
                    onNavigateToImports = { onEvent(DashboardUiEvent.OnTabSelected(ScreenDestination.Imports.route)) }
                )
                ScreenDestination.Pos.route -> PosScreen()
                ScreenDestination.Reconciliation.route -> ReconciliationScreen()
                ScreenDestination.Reports.route -> ReportsScreen()
                ScreenDestination.MoreMenu.route -> MoreMenuScreen(
                    onNavigateToStaff = { onEvent(DashboardUiEvent.OnTabSelected(ScreenDestination.Staff.route)) },
                    onNavigateToWarranty = { onEvent(DashboardUiEvent.OnTabSelected(ScreenDestination.Warranty.route)) },
                    onNavigateToProducts = { onEvent(DashboardUiEvent.OnTabSelected(ScreenDestination.Products.route)) },
                    onNavigateToAiChat = { onEvent(DashboardUiEvent.OnTabSelected(ScreenDestination.AiChat.route)) },
                    onNavigateToAccounts = onNavigateToAccounts,
                    onNavigateToLogin = { onEvent(DashboardUiEvent.OnLogoutClick) }
                )
                ScreenDestination.Imports.route -> ImportsScreen()
                ScreenDestination.Warranty.route -> WarrantyScreen()
                ScreenDestination.Products.route -> ProductsScreen()
                ScreenDestination.SupplierDebts.route -> SupplierDebtsScreen()
                ScreenDestination.Tax.route -> TaxScreen()
                ScreenDestination.Staff.route -> StaffListScreen()
                ScreenDestination.AiChat.route -> AiChatScreen()
                else -> OverviewScreen(
                    onNavigateToPos = { onEvent(DashboardUiEvent.OnTabSelected(ScreenDestination.Pos.route)) },
                    onNavigateToImports = { onEvent(DashboardUiEvent.OnTabSelected(ScreenDestination.Imports.route)) }
                )
            }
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
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(
            text = role.name,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = textColor
        )
    }
}

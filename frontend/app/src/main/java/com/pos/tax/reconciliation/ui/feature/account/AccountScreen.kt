package com.pos.tax.reconciliation.ui.feature.account

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.ui.feature.account.components.AccountAdjustDialog
import com.pos.tax.reconciliation.ui.feature.account.components.AccountCloseConfirmDialog
import com.pos.tax.reconciliation.ui.feature.account.components.AccountFormDialog
import com.pos.tax.reconciliation.ui.feature.account.components.AccountItemCard
import com.pos.tax.reconciliation.ui.feature.account.components.AccountSkeletonLoading
import com.pos.tax.reconciliation.ui.feature.account.components.AccountSummaryWidget

@Composable
fun AccountScreen(
    viewModel: AccountViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is AccountUiEffect.ShowToast -> {
                    Toast.makeText(context, effect.message, Toast.LENGTH_SHORT).show()
                }
                AccountUiEffect.NavigateBack -> onNavigateBack()
            }
        }
    }

    AccountContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountContent(
    uiState: AccountUiState,
    onEvent: (AccountUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = stringResource(id = R.string.account_screen_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(id = R.string.account_back_content_description)
                        )
                    }
                },
//                actions = {
//                    IconButton(
//                        onClick = { onEvent(AccountUiEvent.OnRefresh) },
//                        modifier = Modifier.size(48.dp)
//                    ) {
//                        Icon(
//                            imageVector = Icons.Default.Refresh,
//                            contentDescription = null,
//                            tint = MaterialTheme.colorScheme.primary
//                        )
//                    }
//                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        floatingActionButton = {
            if (uiState.currentUserRole == UserRole.ADMIN) {
                ExtendedFloatingActionButton(
                    onClick = { onEvent(AccountUiEvent.OnOpenCreateDialog) },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(stringResource(id = R.string.account_btn_create_fab)) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        // Access Denied UI for STAFF
        if (uiState.currentUserRole == UserRole.STAFF) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.errorContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(36.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = stringResource(id = R.string.account_access_denied_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = stringResource(id = R.string.account_access_denied_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    Button(onClick = onNavigateBack) {
                        Text(stringResource(id = R.string.account_back_content_description))
                    }
                }
            }
            return@Scaffold
        }

        // Main Content for ADMIN & MANAGER
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                // Hero Summary Breakdown with privacy eye and interactive filters
                AccountSummaryWidget(
                    summary = uiState.summary,
                    isBalanceHidden = uiState.isBalanceHidden,
                    onToggleBalanceVisibility = { onEvent(AccountUiEvent.OnToggleBalanceVisibility) },
                    selectedTypeFilter = uiState.selectedTypeFilter,
                    onSelectTypeFilter = { onEvent(AccountUiEvent.OnFilterTypeSelected(it)) }
                )
            }

            // Filter Chips Section with Horizontal Scroll & Live Counts
            item {
                val allAccounts = (uiState.summary?.accounts ?: uiState.accounts)
                    .filter { it.status == AccountStatus.ACTIVE }
                val totalCount = allAccounts.size
                val cashCount = allAccounts.count { it.accountType == AccountType.CASH }
                val bankCount = allAccounts.count { it.accountType == AccountType.BANK }
                val walletCount = allAccounts.count { it.accountType == AccountType.E_WALLET }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = uiState.selectedTypeFilter == null,
                        onClick = { onEvent(AccountUiEvent.OnFilterTypeSelected(null)) },
                        label = { Text(stringResource(id = R.string.account_filter_count_all, totalCount)) }
                    )

                    FilterChip(
                        selected = uiState.selectedTypeFilter == AccountType.CASH,
                        onClick = { onEvent(AccountUiEvent.OnFilterTypeSelected(AccountType.CASH)) },
                        label = { Text(stringResource(id = R.string.account_filter_count_cash, cashCount)) }
                    )

                    FilterChip(
                        selected = uiState.selectedTypeFilter == AccountType.BANK,
                        onClick = { onEvent(AccountUiEvent.OnFilterTypeSelected(AccountType.BANK)) },
                        label = { Text(stringResource(id = R.string.account_filter_count_bank, bankCount)) }
                    )

                    FilterChip(
                        selected = uiState.selectedTypeFilter == AccountType.E_WALLET,
                        onClick = { onEvent(AccountUiEvent.OnFilterTypeSelected(AccountType.E_WALLET)) },
                        label = { Text(stringResource(id = R.string.account_filter_count_wallet, walletCount)) }
                    )
                }
            }

            // Accounts List or Empty State or Skeleton Loading
            if (uiState.isLoading && uiState.accounts.isEmpty()) {
                item {
                    AccountSkeletonLoading(itemCount = 3)
                }
            } else if (uiState.accounts.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp, horizontal = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountBalanceWallet,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Text(
                            text = stringResource(id = R.string.account_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = stringResource(id = R.string.account_empty_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )

                        if (uiState.currentUserRole == UserRole.ADMIN) {
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(onClick = { onEvent(AccountUiEvent.OnOpenCreateDialog) }) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(id = R.string.account_btn_create))
                            }
                        }
                    }
                }
            } else {
                items(
                    items = uiState.accounts,
                    key = { it.id }
                ) { account ->
                    AccountItemCard(
                        account = account,
                        currentUserRole = uiState.currentUserRole,
                        isBalanceHidden = uiState.isBalanceHidden,
                        onEdit = { onEvent(AccountUiEvent.OnOpenEditDialog(it)) },
                        onAdjust = { onEvent(AccountUiEvent.OnOpenAdjustDialog(it)) },
                        onClose = { onEvent(AccountUiEvent.OnOpenCloseConfirmDialog(it)) }
                    )
                }
            }

            // Bottom Spacing for FAB
            item {
                Spacer(modifier = Modifier.height(72.dp))
            }
        }
    }

    // Dialogs
    AccountFormDialog(uiState = uiState, onEvent = onEvent)
    AccountAdjustDialog(uiState = uiState, onEvent = onEvent)
    AccountCloseConfirmDialog(uiState = uiState, onEvent = onEvent)
}

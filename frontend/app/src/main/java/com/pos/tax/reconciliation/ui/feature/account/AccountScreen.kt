package com.pos.tax.reconciliation.ui.feature.account

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.feature.account.components.AccountActionsSheet
import com.pos.tax.reconciliation.ui.feature.account.components.AccountAdjustDialog
import com.pos.tax.reconciliation.ui.feature.account.components.AccountCloseConfirmDialog
import com.pos.tax.reconciliation.ui.feature.account.components.AccountFormScreen
import com.pos.tax.reconciliation.ui.feature.account.components.AccountHeroTotal
import com.pos.tax.reconciliation.ui.feature.account.components.AccountItemCard
import com.pos.tax.reconciliation.ui.feature.account.components.AccountSkeletonLoading
import com.pos.tax.reconciliation.ui.feature.account.components.AccountTransferScreen
import com.pos.tax.reconciliation.ui.feature.account.components.AccountTypeCards
import kotlinx.coroutines.launch

@Composable
fun AccountScreen(
    viewModel: AccountViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit,
    onNavigateToTransactions: (accountId: String, accountName: String) -> Unit = { _, _ -> }
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is AccountUiEffect.ShowToast -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(effect.message) }
                }
                AccountUiEffect.NavigateBack -> onNavigateBack()
            }
        }
    }

    // Giữ trạng thái cuối cùng của màn thêm/sửa và chuyển quỹ để nội dung còn nguyên lúc trượt ra.
    val lastForm = remember { arrayOfNulls<AccountUiState>(1) }
    val lastTransfer = remember { arrayOfNulls<AccountUiState>(1) }
    if (uiState.showCreateEditDialog) lastForm[0] = uiState
    if (uiState.showTransferDialog) lastTransfer[0] = uiState

    BackHandler(enabled = uiState.showCreateEditDialog && !uiState.isSubmittingForm) {
        viewModel.onEvent(AccountUiEvent.OnDismissCreateEditDialog)
    }
    BackHandler(enabled = uiState.showTransferDialog && !uiState.isSubmittingTransfer) {
        viewModel.onEvent(AccountUiEvent.OnDismissTransferDialog)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AccountContent(
            uiState = uiState,
            onEvent = viewModel::onEvent,
            onNavigateBack = onNavigateBack,
            onNavigateToTransactions = onNavigateToTransactions,
            snackbarHostState = snackbarHostState
        )
        FullScreenOverlay(visible = uiState.showCreateEditDialog) {
            lastForm[0]?.let { AccountFormScreen(it, viewModel::onEvent, snackbarHostState) }
        }
        FullScreenOverlay(visible = uiState.showTransferDialog) {
            lastTransfer[0]?.let { AccountTransferScreen(it, viewModel::onEvent, snackbarHostState) }
        }
    }
}

/** Màn phủ toàn màn hình trượt từ phải vào, chặn chạm xuống danh sách phía sau. */
@Composable
private fun FullScreenOverlay(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally { it } + fadeIn(),
        exit = slideOutHorizontally { it } + fadeOut()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
        ) { content() }
    }
}

@Composable
private fun AccountContent(
    uiState: AccountUiState,
    onEvent: (AccountUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onNavigateToTransactions: (String, String) -> Unit,
    snackbarHostState: SnackbarHostState
) {
    var actionTarget by remember { mutableStateOf<Account?>(null) }
    val showSummary = uiState.canView && (uiState.summary != null || uiState.accounts.isNotEmpty())

    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            Column {
                AppHero {
                    AppHeroTopBar(
                        title = stringResource(R.string.account_screen_title),
                        onBack = onNavigateBack,
                        bottomPadding = if (showSummary) 4.dp else 16.dp
                    )
                    if (showSummary) {
                        AccountHeroTotal(
                            totalBalance = uiState.summary?.totalBalance ?: 0L,
                            isBalanceHidden = uiState.isBalanceHidden,
                            onToggleBalanceVisibility = { onEvent(AccountUiEvent.OnToggleBalanceVisibility) }
                        )
                        // chừa chỗ để ba thẻ loại đè lên mép dưới đầu trang
                        Spacer(Modifier.height(52.dp))
                    }
                }
                if (showSummary) {
                    AccountTypeCards(
                        summary = uiState.summary,
                        isBalanceHidden = uiState.isBalanceHidden,
                        selectedTypeFilter = uiState.selectedTypeFilter,
                        onSelectTypeFilter = { onEvent(AccountUiEvent.OnFilterTypeSelected(it)) },
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints)
                                val pull = 38.dp.roundToPx()
                                layout(placeable.width, (placeable.height - pull).coerceAtLeast(0)) {
                                    placeable.placeRelative(0, -pull)
                                }
                            }
                    )
                }
            }
        },
        floatingActionButton = {
            if (uiState.canView && uiState.canManage) {
                ExtendedFloatingActionButton(
                    onClick = { onEvent(AccountUiEvent.OnOpenCreateDialog) },
                    shape = RoundedCornerShape(20.dp),
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.account_btn_create)) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        // Quyền truy cập bị hạn chế (giữ nguyên hành vi cũ)
        if (!uiState.canView) {
            Box(
                modifier = Modifier.fillMaxSize().padding(paddingValues).padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Box(
                        modifier = Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.errorContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Lock, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(36.dp))
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        stringResource(R.string.account_access_denied_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.account_access_denied_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(24.dp))
                    Button(onClick = onNavigateBack) { Text(stringResource(R.string.account_back_content_description)) }
                }
            }
            return@AppScreenScaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(paddingValues).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(top = 14.dp, bottom = 96.dp)
        ) {
            item {
                val all = (uiState.summary?.accounts ?: uiState.accounts).filter { it.status == AccountStatus.ACTIVE }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = uiState.selectedTypeFilter == null,
                        onClick = { onEvent(AccountUiEvent.OnFilterTypeSelected(null)) },
                        label = { Text(stringResource(R.string.account_filter_count_all, all.size)) }
                    )
                    FilterChip(
                        selected = uiState.selectedTypeFilter == AccountType.CASH,
                        onClick = { onEvent(AccountUiEvent.OnFilterTypeSelected(AccountType.CASH)) },
                        label = { Text(stringResource(R.string.account_filter_count_cash, all.count { it.accountType == AccountType.CASH })) }
                    )
                    FilterChip(
                        selected = uiState.selectedTypeFilter == AccountType.BANK,
                        onClick = { onEvent(AccountUiEvent.OnFilterTypeSelected(AccountType.BANK)) },
                        label = { Text(stringResource(R.string.account_filter_count_bank, all.count { it.accountType == AccountType.BANK })) }
                    )
                    FilterChip(
                        selected = uiState.selectedTypeFilter == AccountType.E_WALLET,
                        onClick = { onEvent(AccountUiEvent.OnFilterTypeSelected(AccountType.E_WALLET)) },
                        label = { Text(stringResource(R.string.account_filter_count_wallet, all.count { it.accountType == AccountType.E_WALLET })) }
                    )
                }
            }

            if (uiState.isLoading && uiState.accounts.isEmpty()) {
                item { AccountSkeletonLoading(itemCount = 3) }
            } else if (uiState.accounts.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Default.AccountBalanceWallet,
                        title = stringResource(R.string.account_empty_title),
                        message = stringResource(R.string.account_empty_desc),
                        actionLabel = if (uiState.canManage) stringResource(R.string.account_btn_create) else null,
                        onAction = if (uiState.canManage) { { onEvent(AccountUiEvent.OnOpenCreateDialog) } } else null,
                        modifier = Modifier.height(340.dp)
                    )
                }
            } else {
                items(items = uiState.accounts, key = { it.id }) { account ->
                    AccountItemCard(
                        account = account,
                        canAct = uiState.canManage || uiState.canTransfer,
                        isBalanceHidden = uiState.isBalanceHidden,
                        onOpen = { onNavigateToTransactions(it.id, it.name) },
                        onMore = { actionTarget = it }
                    )
                }
            }
        }
    }

    actionTarget?.let { target ->
        AccountActionsSheet(
            account = target,
            canManage = uiState.canManage,
            canTransfer = uiState.canTransfer,
            onDismiss = { actionTarget = null },
            onTransfer = { onEvent(AccountUiEvent.OnOpenTransferDialog(it)) },
            onEdit = { onEvent(AccountUiEvent.OnOpenEditDialog(it)) },
            onAdjust = { onEvent(AccountUiEvent.OnOpenAdjustDialog(it)) },
            onClose = { onEvent(AccountUiEvent.OnOpenCloseConfirmDialog(it)) }
        )
    }

    // Kiểm kê (bảng trượt lên) và xác nhận đóng; thêm/sửa và chuyển quỹ là màn phủ ở AccountScreen.
    AccountAdjustDialog(uiState = uiState, onEvent = onEvent)
    AccountCloseConfirmDialog(uiState = uiState, onEvent = onEvent)
}

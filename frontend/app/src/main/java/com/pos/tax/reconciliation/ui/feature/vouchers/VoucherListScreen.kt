package com.pos.tax.reconciliation.ui.feature.vouchers

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import androidx.compose.foundation.shape.RoundedCornerShape
import com.pos.tax.reconciliation.ui.feature.products.components.PillChip
import com.pos.tax.reconciliation.ui.common.AppHeroSearchHeader
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import com.pos.tax.reconciliation.domain.model.voucher.Voucher
import com.pos.tax.reconciliation.domain.model.voucher.VoucherStatus
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppSearchField
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.entrance
import com.pos.tax.reconciliation.ui.feature.vouchers.components.VoucherTicket
import com.pos.tax.reconciliation.ui.feature.vouchers.components.toTicketData
import kotlinx.coroutines.launch

private const val LOAD_MORE_THRESHOLD = 4
private const val ENTRANCE_ITEMS = 8

/** Quản lý voucher: chỉ người có discount.manual vào được (kiểm tra ở menu và ở máy chủ). */
@Composable
fun VoucherListScreen(
    viewModel: VoucherListViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit,
    onOpenVoucher: (String) -> Unit,
    onAddVoucher: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = androidx.compose.ui.platform.LocalContext.current.resources

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(VoucherListUiEvent.OnScreenResumed) }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            val message = when (effect) {
                is VoucherListUiEffect.ShowToast -> effect.message
                is VoucherListUiEffect.ShowMessage -> resources.getString(effect.id)
            }
            snackbarHostState.currentSnackbarData?.dismiss()
            launch { snackbarHostState.showSnackbar(message) }
        }
    }

    VoucherListContent(uiState, viewModel::onEvent, onNavigateBack, onOpenVoucher, onAddVoucher, snackbarHostState)
}

@Composable
private fun VoucherListContent(
    uiState: VoucherListUiState,
    onEvent: (VoucherListUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onOpenVoucher: (String) -> Unit,
    onAddVoucher: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    val listState = rememberLazyListState()

    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            AppHeroSearchHeader(
                title = stringResource(R.string.m4_vouchers_title),
                subtitle = stringResource(R.string.m4_vouchers_subtitle),
                onBack = onNavigateBack,
                query = uiState.query,
                onQueryChange = { onEvent(VoucherListUiEvent.OnQueryChanged(it)) },
                placeholder = stringResource(R.string.m4_vouchers_search_hint),
                clearDescription = stringResource(R.string.m4_customers_search_clear)
            )
        },
        floatingActionButton = {
            if (uiState.canManage && uiState.vouchers.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = onAddVoucher,
                    shape = RoundedCornerShape(20.dp),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.m4_vouchers_btn_add)) }
                )
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            ) {
                PillChip(
                    label = stringResource(R.string.m4_vouchers_filter_all),
                    selected = uiState.status == null,
                    onClick = { onEvent(VoucherListUiEvent.OnStatusSelected(null)) }
                )
                VoucherStatus.entries.forEach { status ->
                    PillChip(
                        label = stringResource(status.labelRes()),
                        selected = uiState.status == status,
                        onClick = { onEvent(VoucherListUiEvent.OnStatusSelected(status)) }
                    )
                }
            }
//            uiState.total?.let {
//                Text(
//                    text = stringResource(R.string.m4_vouchers_total_count, it.toInt()),
//                    style = MaterialTheme.typography.labelLarge,
//                    fontWeight = FontWeight.SemiBold,
//                    color = MaterialTheme.colorScheme.onSurfaceVariant,
//                    modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
//                )
//            } ?: Spacer(Modifier.height(8.dp))

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    uiState.isLoading && uiState.vouchers.isEmpty() -> LoadingState()
                    uiState.loadError != null && uiState.vouchers.isEmpty() -> ErrorState(
                        message = uiState.loadError,
                        retryLabel = stringResource(R.string.m1_retry),
                        onRetry = { onEvent(VoucherListUiEvent.OnRefresh) }
                    )
                    uiState.vouchers.isEmpty() -> if (uiState.hasActiveFilter) {
                        EmptyState(Icons.Default.SearchOff, stringResource(R.string.m4_vouchers_empty_search))
                    } else {
                        EmptyState(
                            icon = Icons.Default.LocalOffer,
                            title = stringResource(R.string.m4_vouchers_empty_title),
                            message = stringResource(R.string.m4_vouchers_empty_message),
                            actionLabel = if (uiState.canManage) stringResource(R.string.m4_vouchers_btn_add) else null,
                            onAction = if (uiState.canManage) onAddVoucher else null
                        )
                    }
                    else -> VoucherList(uiState, listState, onEvent, onOpenVoucher)
                }
            }
        }
    }
}

@Composable
private fun VoucherList(
    uiState: VoucherListUiState,
    listState: LazyListState,
    onEvent: (VoucherListUiEvent) -> Unit,
    onOpenVoucher: (String) -> Unit
) {
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= listState.layoutInfo.totalItemsCount - LOAD_MORE_THRESHOLD
        }
    }
    LaunchedEffect(nearEnd, uiState.nextCursor) {
        if (nearEnd && uiState.nextCursor != null) onEvent(VoucherListUiEvent.OnLoadMore)
    }

    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(top = 2.dp, bottom = 88.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        itemsIndexed(uiState.vouchers, key = { _, v -> v.id }) { index, voucher ->
            // Chỉ các thẻ đầu tiên có hiệu ứng xuất hiện, tránh nhấp nháy khi cuộn.
            val entrance = if (index < ENTRANCE_ITEMS) Modifier.entrance(delayMillis = index * 40) else Modifier
            VoucherCard(
                voucher = voucher,
                canManage = uiState.canManage,
                toggling = uiState.togglingId == voucher.id,
                onClick = { onOpenVoucher(voucher.id) },
                onToggle = { onEvent(VoucherListUiEvent.OnToggle(voucher)) },
                modifier = entrance
            )
        }
        if (uiState.isLoadingMore) {
            item(key = "loading_more") {
                Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
        }
    }
}

@Composable
private fun VoucherCard(
    voucher: Voucher,
    canManage: Boolean,
    toggling: Boolean,
    onClick: () -> Unit,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    VoucherTicket(
        data = voucher.toTicketData(),
        modifier = modifier.clickable(enabled = canManage, onClick = onClick),
        trailing = if (canManage) {
            {
                Switch(
                    checked = voucher.status == VoucherStatus.ACTIVE,
                    onCheckedChange = { onToggle() },
                    enabled = voucher.status != VoucherStatus.EXPIRED && !toggling
                )
            }
        } else null
    )
}

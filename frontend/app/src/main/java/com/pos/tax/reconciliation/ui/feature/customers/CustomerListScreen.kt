package com.pos.tax.reconciliation.ui.feature.customers

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Star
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
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.customer.Customer
import com.pos.tax.reconciliation.ui.common.AppAvatar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.entrance
import com.pos.tax.reconciliation.ui.common.AppSearchField
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import kotlinx.coroutines.launch

private const val LOAD_MORE_THRESHOLD = 4
private const val ENTRANCE_ITEMS = 8

/** Danh bạ khách hàng: route riêng, mở từ menu Thêm. */
@Composable
fun CustomerListScreen(
    viewModel: CustomerListViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit,
    onOpenCustomer: (String) -> Unit,
    onAddCustomer: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(CustomerListUiEvent.OnScreenResumed) }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is CustomerListUiEffect.ShowToast -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(effect.message) }
                }
            }
        }
    }

    CustomerListContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack,
        onOpenCustomer = onOpenCustomer,
        onAddCustomer = onAddCustomer,
        snackbarHostState = snackbarHostState
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomerListContent(
    uiState: CustomerListUiState,
    onEvent: (CustomerListUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onOpenCustomer: (String) -> Unit,
    onAddCustomer: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    val listState = rememberLazyListState()

    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.m4_customers_title), fontWeight = FontWeight.Bold)
                        uiState.total?.let {
                            Text(
                                stringResource(R.string.m4_customers_total_count, it.toInt()),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.m1_back))
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        floatingActionButton = {
            if (uiState.canCreate && uiState.customers.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = onAddCustomer,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.m4_customers_btn_add)) }
                )
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            AppSearchField(
                query = uiState.query,
                onQueryChange = { onEvent(CustomerListUiEvent.OnQueryChanged(it)) },
                placeholder = stringResource(R.string.m4_customers_search_hint),
                clearDescription = stringResource(R.string.m4_customers_search_clear),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            StatusFilterRow(uiState.status) { onEvent(CustomerListUiEvent.OnStatusSelected(it)) }
            Spacer(Modifier.height(8.dp))

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    uiState.isLoading && uiState.customers.isEmpty() -> LoadingState()
                    uiState.loadError != null && uiState.customers.isEmpty() -> ErrorState(
                        message = uiState.loadError,
                        retryLabel = stringResource(R.string.m1_retry),
                        onRetry = { onEvent(CustomerListUiEvent.OnRefresh) }
                    )
                    uiState.customers.isEmpty() -> if (uiState.hasActiveFilter) {
                        EmptyState(Icons.Default.SearchOff, stringResource(R.string.m4_customers_empty_search))
                    } else {
                        EmptyState(
                            icon = Icons.Default.People,
                            title = stringResource(R.string.m4_customers_empty_title),
                            message = stringResource(R.string.m4_customers_empty_message),
                            actionLabel = if (uiState.canCreate) stringResource(R.string.m4_customers_btn_add) else null,
                            onAction = if (uiState.canCreate) onAddCustomer else null
                        )
                    }
                    else -> CustomerList(uiState, listState, onEvent, onOpenCustomer)
                }
            }
        }
    }
}

@Composable
private fun StatusFilterRow(selected: String?, onSelect: (String?) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = selected == null,
            onClick = { onSelect(null) },
            label = { Text(stringResource(R.string.m4_customers_filter_all)) }
        )
        FilterChip(
            selected = selected == "ACTIVE",
            onClick = { onSelect("ACTIVE") },
            label = { Text(stringResource(R.string.m4_customers_filter_active)) }
        )
        FilterChip(
            selected = selected == "INACTIVE",
            onClick = { onSelect("INACTIVE") },
            label = { Text(stringResource(R.string.m4_customers_filter_inactive)) }
        )
    }
}

@Composable
private fun CustomerList(
    uiState: CustomerListUiState,
    listState: LazyListState,
    onEvent: (CustomerListUiEvent) -> Unit,
    onOpenCustomer: (String) -> Unit
) {
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= listState.layoutInfo.totalItemsCount - LOAD_MORE_THRESHOLD
        }
    }
    LaunchedEffect(nearEnd, uiState.nextCursor) {
        if (nearEnd && uiState.nextCursor != null) onEvent(CustomerListUiEvent.OnLoadMore)
    }

    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 4.dp, bottom = 88.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        itemsIndexed(uiState.customers, key = { _, c -> c.id }) { index, customer ->
            // Chỉ các thẻ đầu tiên có hiệu ứng xuất hiện, tránh nhấp nháy khi cuộn.
            val entrance = if (index < ENTRANCE_ITEMS) Modifier.entrance(delayMillis = index * 40) else Modifier
            CustomerCard(customer, uiState.loyaltyEnabled, entrance) { onOpenCustomer(customer.id) }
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

/** Thẻ khách hàng dùng ở danh sách và ở bảng chọn khách của màn bán hàng. */
@Composable
internal fun CustomerCard(
    customer: Customer,
    showPoints: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            AppAvatar(name = customer.name, size = 48.dp, muted = !customer.isActive)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = customer.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (customer.isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        Icons.Default.Phone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = customer.phone ?: stringResource(R.string.m4_customer_no_phone),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                if (!customer.isActive) {
                    AppStatusChip(stringResource(R.string.m4_customer_badge_inactive), ChipTone.Neutral)
                }
            }
            if (showPoints) {
                AppStatusChip(
                    text = customer.loyaltyPoints.toString(),
                    tone = ChipTone.Warning,
                    icon = Icons.Default.Star
                )
            } else {
                Icon(
                    Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

package com.pos.tax.reconciliation.ui.feature.products

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.feature.products.components.FilterRow
import com.pos.tax.reconciliation.ui.feature.products.components.ProductSearchBar
import com.pos.tax.reconciliation.ui.feature.products.components.ProductList
import kotlinx.coroutines.launch

/** Màn quản lý sản phẩm: route riêng, mở từ menu Thêm. */
@Composable
fun ProductsScreen(
    viewModel: ProductsViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit,
    onOpenProduct: (String) -> Unit,
    onAddProduct: () -> Unit,
    onScan: () -> Unit,
    onOpenCategories: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(ProductsUiEvent.OnScreenResumed) }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is ProductsUiEffect.ShowToast -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(effect.message) }
                }
            }
        }
    }

    ProductsContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack,
        onOpenProduct = onOpenProduct,
        onAddProduct = onAddProduct,
        onScan = onScan,
        onOpenCategories = onOpenCategories,
        snackbarHostState = snackbarHostState
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProductsContent(
    uiState: ProductsUiState,
    onEvent: (ProductsUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onOpenProduct: (String) -> Unit,
    onAddProduct: () -> Unit,
    onScan: () -> Unit,
    onOpenCategories: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    val listState = rememberLazyListState()
    var menuOpen by remember { mutableStateOf(false) }

    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.m2_products_title), fontWeight = FontWeight.Bold)
                        uiState.total?.let {
                            Text(
                                stringResource(R.string.m2_total_count, it),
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
                actions = {
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Default.MoreVert, stringResource(R.string.m1_staff_menu_more))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.m2_btn_categories)) },
                                leadingIcon = { Icon(Icons.Default.Category, null) },
                                onClick = { menuOpen = false; onOpenCategories() }
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        floatingActionButton = {
            if (uiState.canWrite && uiState.products.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = onAddProduct,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.m2_btn_add_product)) }
                )
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            ProductSearchBar(
                query = uiState.filter.query,
                onQueryChange = { onEvent(ProductsUiEvent.OnQueryChanged(it)) },
                onScan = onScan
            )
            Spacer(Modifier.height(10.dp))
            FilterRow(uiState, onEvent, onOpenCategories)
            Spacer(Modifier.height(8.dp))

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    uiState.isLoading && uiState.products.isEmpty() -> LoadingState()
                    uiState.loadError != null && uiState.products.isEmpty() -> ErrorState(
                        message = uiState.loadError,
                        retryLabel = stringResource(R.string.m1_retry),
                        onRetry = { onEvent(ProductsUiEvent.OnRefresh) }
                    )
                    uiState.products.isEmpty() -> if (uiState.hasActiveFilter) {
                        EmptyState(Icons.Default.SearchOff, stringResource(R.string.m2_empty_search))
                    } else {
                        EmptyState(
                            icon = Icons.Default.Inventory2,
                            title = stringResource(R.string.m2_empty_title),
                            message = stringResource(R.string.m2_empty_message),
                            actionLabel = if (uiState.canWrite) stringResource(R.string.m2_btn_add_product) else null,
                            onAction = if (uiState.canWrite) onAddProduct else null
                        )
                    }
                    else -> ProductList(uiState, listState, onEvent, onOpenProduct)
                }
            }
        }
    }
}

package com.pos.tax.reconciliation.ui.feature.products.detail

import com.pos.tax.reconciliation.ui.feature.products.detail.components.ComponentRow
import com.pos.tax.reconciliation.ui.common.AppDropdownMenu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import com.pos.tax.reconciliation.ui.feature.products.detail.components.ImageGallery
import com.pos.tax.reconciliation.ui.feature.products.detail.components.DetailHeader
import com.pos.tax.reconciliation.ui.feature.products.detail.components.StatTile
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.product.BusinessStatus
import com.pos.tax.reconciliation.domain.model.product.Product
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.DialogMessage
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.products.detail.components.InfoCard
import com.pos.tax.reconciliation.ui.feature.products.detail.components.InfoRow
import com.pos.tax.reconciliation.ui.feature.products.detail.components.MovementRow
import com.pos.tax.reconciliation.ui.feature.products.detail.components.SectionTitle
import com.pos.tax.reconciliation.ui.feature.products.formatQuantity
import com.pos.tax.reconciliation.ui.feature.products.labelRes
import com.pos.tax.reconciliation.ui.feature.products.taxGroupLabelRes
import com.pos.tax.reconciliation.ui.theme.SemanticSuccess
import kotlinx.coroutines.launch

@Composable
fun ProductDetailScreen(
    viewModel: ProductDetailViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit,
    onEdit: (String) -> Unit,
    onEditCombo: (String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(ProductDetailUiEvent.OnScreenResumed) }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is ProductDetailUiEffect.ShowToast -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(effect.message) }
                }
                ProductDetailUiEffect.Deleted -> onNavigateBack()
            }
        }
    }

    ProductDetailContent(uiState, viewModel::onEvent, onNavigateBack, onEdit, onEditCombo, snackbarHostState)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProductDetailContent(
    uiState: ProductDetailUiState,
    onEvent: (ProductDetailUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onEdit: (String) -> Unit,
    onEditCombo: (String) -> Unit,
    snackbarHostState: SnackbarHostState
) {
    val product = uiState.product
    var menuOpen by remember { mutableStateOf(false) }
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.m2_detail_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.m1_back))
                    }
                },
                actions = {
                    if (uiState.canWrite && product != null) {
                        IconButton(onClick = { onEdit(product.id) }) {
                            Icon(Icons.Default.Edit, stringResource(R.string.m2_detail_edit))
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Default.MoreVert, stringResource(R.string.m1_staff_menu_more))
                            }
                            AppDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.m2_detail_delete), color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                    onClick = { menuOpen = false; onEvent(ProductDetailUiEvent.OnDeleteClick) }
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                uiState.isLoading && product == null -> LoadingState()
                uiState.loadError != null && product == null -> ErrorState(
                    message = uiState.loadError,
                    retryLabel = stringResource(R.string.m1_retry),
                    onRetry = { onEvent(ProductDetailUiEvent.OnRetry) }
                )
                product != null -> DetailBody(uiState, product, onEvent, onEditCombo)
            }
        }
    }

    if (uiState.confirmDelete && product != null) {
        AppDialog(
            title = stringResource(R.string.m2_detail_delete_title),
            icon = Icons.Default.Delete,
            destructive = true,
            onDismiss = { onEvent(ProductDetailUiEvent.OnDismissDialog) },
            confirmLabel = stringResource(R.string.m1_btn_delete),
            dismissLabel = stringResource(R.string.m1_btn_cancel),
            onConfirm = { onEvent(ProductDetailUiEvent.OnConfirmDelete) },
            loading = uiState.isDeleting
        ) {
            DialogMessage(stringResource(R.string.m2_detail_delete_message, product.name))
        }
    }
}

@Composable
private fun DetailBody(
    uiState: ProductDetailUiState,
    product: Product,
    onEvent: (ProductDetailUiEvent) -> Unit,
    onEditCombo: (String) -> Unit
) {
    val unit = product.unit?.takeIf { it.isNotBlank() } ?: stringResource(R.string.m2_unit_default)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (product.images.isNotEmpty()) {
            ImageGallery(product.images.map { it.url })
        }
        DetailHeader(product)

        val cost = product.averageCost ?: product.purchasePrice
        if (product.sellableQuantity != null || cost != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                product.sellableQuantity?.let { qty ->
                    val warn = product.isLowStock || (product.productType == ProductType.GOODS && qty <= 0.0)
                    StatTile(
                        label = stringResource(if (product.productType == ProductType.COMBO) R.string.m2_detail_available_combo else R.string.m2_detail_stock),
                        value = "${formatQuantity(qty)} $unit",
                        valueColor = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                }
                cost?.let {
                    StatTile(
                        label = stringResource(R.string.m2_detail_stat_cost),
                        value = CurrencyFormatter.formatVnd(it),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        SectionTitle(stringResource(R.string.m2_detail_section_info))
        InfoCard {
            InfoRow(stringResource(R.string.m2_detail_sku), product.sku)
            product.barcode?.let { InfoRow(stringResource(R.string.m2_detail_barcode), it) }
            InfoRow(stringResource(R.string.m2_detail_tax), stringResource(taxGroupLabelRes(product.taxCategoryCode)))
            if (product.productType == ProductType.GOODS) {
                InfoRow(stringResource(R.string.m2_detail_min_stock), formatQuantity(product.minStockAlert))
                InfoRow(
                    stringResource(R.string.m2_detail_expiry),
                    stringResource(if (product.trackExpiry) R.string.m2_detail_tracked else R.string.m2_detail_no)
                )
            }
            InfoRow(
                stringResource(R.string.m2_detail_warranty),
                if (product.trackWarranty) stringResource(R.string.m2_detail_warranty_days, product.warrantyDays)
                else stringResource(R.string.m2_detail_no)
            )
            product.purchasePrice?.let { InfoRow(stringResource(R.string.m2_detail_purchase), CurrencyFormatter.formatVnd(it)) }
            product.averageCost?.let { InfoRow(stringResource(R.string.m2_detail_average_cost), CurrencyFormatter.formatVnd(it)) }
        }

        if (product.productType == ProductType.COMBO) {
            SectionTitle(stringResource(R.string.m2_detail_components))
            InfoCard {
                if (product.components.isEmpty()) {
                    Text(stringResource(R.string.m2_combo_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                product.components.forEachIndexed { index, c ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ComponentRow(c)
                }
            }
            if (uiState.canWrite) {
                OutlinedButton(
                    onClick = { onEditCombo(product.id) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text(stringResource(R.string.m2_detail_edit_components)) }
            }
        }

        if (uiState.canWrite && product.productType == ProductType.GOODS) {
            if (product.trackExpiry) {
                SectionTitle(stringResource(R.string.m2_detail_batches))
                InfoCard {
                    if (uiState.batches.isEmpty()) {
                        Text(stringResource(R.string.m2_detail_batches_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    uiState.batches.forEach { b ->
                        InfoRow(
                            "${b.batchCode} · ${stringResource(R.string.m2_detail_batch_line, b.expiryDate)}",
                            "${formatQuantity(b.quantity)} $unit"
                        )
                    }
                }
            }
            SectionTitle(stringResource(R.string.m2_detail_movements))
            InfoCard {
                if (uiState.movements.isEmpty() && !uiState.isLoadingMovements) {
                    Text(stringResource(R.string.m2_detail_movements_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                uiState.movements.forEachIndexed { index, m ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    MovementRow(m)
                }
                if (uiState.isLoadingMovements) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    }
                } else if (uiState.movementsCursor != null) {
                    TextButton(onClick = { onEvent(ProductDetailUiEvent.OnLoadMoreMovements) }) {
                        Text(stringResource(R.string.m2_detail_load_more_movements))
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

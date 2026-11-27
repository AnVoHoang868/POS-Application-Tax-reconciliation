package com.pos.tax.reconciliation.ui.feature.reports.products

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.ProductRank
import com.pos.tax.reconciliation.domain.model.reports.ReportRange
import com.pos.tax.reconciliation.domain.model.reports.TopProduct
import com.pos.tax.reconciliation.ui.common.AppSegmentedControl
import com.pos.tax.reconciliation.ui.feature.reports.PeriodEvent
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportDetailScaffold
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportScreenEffects
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportRankRow
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportStat
import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.feature.reports.formatQuantity
import com.pos.tax.reconciliation.ui.feature.reports.rankPercents
import com.pos.tax.reconciliation.ui.feature.reports.components.rangeText
import com.pos.tax.reconciliation.ui.feature.reports.components.sectionItems
import com.pos.tax.reconciliation.ui.feature.reports.rankLabelRes
import com.pos.tax.reconciliation.ui.feature.reports.rankShares

/** Top products sub screen (route `report_products`); a tap on a product opens the invoices that sold it in the period shown. */
@Composable
fun ProductsScreen(
    onNavigateBack: () -> Unit,
    onOpenProduct: (productId: String, name: String, range: ReportRange) -> Unit,
    viewModel: ProductsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    ReportScreenEffects(viewModel.uiEffect, snackbarHostState) { viewModel.onEvent(ProductsUiEvent.OnConnectivityChanged(it)) }
    ProductsContent(
        uiState, viewModel::onEvent, onNavigateBack,
        onOpenProduct = { id, name -> onOpenProduct(id, name, uiState.period.range) },
        snackbarHostState = snackbarHostState
    )
}

/** Ranking switch (segmented, profit only for `product.write`) and the top list with a bar relative to the leader. */
@Composable
fun ProductsContent(
    uiState: ProductsUiState,
    onEvent: (ProductsUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onOpenProduct: (productId: String, name: String) -> Unit,
    snackbarHostState: SnackbarHostState
) {
    val rankDescription = stringResource(R.string.rep_rank_desc)
    ReportDetailScaffold(
        title = stringResource(R.string.rep_card_products),
        access = uiState.access, isOnline = uiState.isOnline, isReloading = uiState.top.isReloading,
        onBack = onNavigateBack, snackbarHostState = snackbarHostState,
        period = uiState.period, onPeriod = { onEvent(ProductsUiEvent.OnPeriod(it)) }
    ) {
        item(key = "top_rank") {
            AppSegmentedControl(
                options = uiState.ranks.map { it to stringResource(rankLabelRes(it)) },
                selected = uiState.rank,
                onSelect = { onEvent(ProductsUiEvent.OnRankSelected(it)) },
                modifier = Modifier.semantics { contentDescription = rankDescription }.testTag("rep_rank_chips")
            )
        }
        sectionItems(
            key = "top", section = uiState.top,
            onRetry = { onEvent(ProductsUiEvent.OnRetry) }, onPickRange = { onEvent(ProductsUiEvent.OnPeriod(PeriodEvent.OnOpenPicker)) },
            isEmpty = { it.isEmpty() },
            emptyTitle = R.string.rep_empty_products_title,
            emptyMessage = { stringResource(R.string.rep_empty_products_message, rangeText(uiState.period.range)) }
        ) { products ->
            val shares = rankShares(products, uiState.rank)
            val percents = rankPercents(products, uiState.rank)
            products.forEachIndexed { index, product ->
                item(key = "top_${product.productId}") {
                    TopProductItem(
                        index + 1, product, uiState.rank, shares[index], percents[index],
                        onClick = { onOpenProduct(product.productId, product.name) }
                    )
                }
            }
        }
    }
}

/** The ranking in use shows bold; profit appears only when the server sent it (`product.write`). */
@Composable
private fun TopProductItem(position: Int, product: TopProduct, rank: ProductRank, share: Float, percent: Int, onClick: () -> Unit) {
    val stats = buildList {
        add(ReportStat(stringResource(R.string.rep_rank_quantity), formatQuantity(product.quantity), rank == ProductRank.QUANTITY))
        add(ReportStat(stringResource(R.string.rep_rank_revenue), money(product.revenue), rank == ProductRank.REVENUE))
        product.profit?.let { add(ReportStat(stringResource(R.string.rep_rank_profit), money(it), rank == ProductRank.PROFIT)) }
    }
    val metricName = stringResource(
        when (rank) {
            ProductRank.QUANTITY -> R.string.rep_rank_share_quantity
            ProductRank.REVENUE -> R.string.rep_rank_share_revenue
            ProductRank.PROFIT -> R.string.rep_rank_share_profit
        }
    )
    ReportRankRow(
        position = position, name = product.name, sku = product.sku, stats = stats, share = share,
        shareText = stringResource(R.string.rep_rank_share, percent, metricName),
        onClick = onClick, modifier = Modifier.testTag("rep_top_${product.productId}")
    )
}

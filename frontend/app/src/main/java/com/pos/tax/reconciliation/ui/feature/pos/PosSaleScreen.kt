package com.pos.tax.reconciliation.ui.feature.pos

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.feature.pos.cart.CartScreen

/** Màn bán hàng toàn màn hình (route riêng, không nằm trong khung Dashboard để có tối đa chỗ cho giỏ hàng). */
@Composable
fun PosSaleScreen(
    onNavigateBack: () -> Unit,
    onCheckout: () -> Unit,
    onOpenInvoices: () -> Unit,
    onScanBarcode: () -> Unit,
    scannedBarcode: String?,
    onScannedConsumed: () -> Unit
) {
    AppScreenScaffold(
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(title = stringResource(R.string.nav_pos), onBack = onNavigateBack, bottomPadding = 8.dp)
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding)) {
            CartScreen(
                onCheckout = onCheckout,
                onOpenInvoices = onOpenInvoices,
                onScanBarcode = onScanBarcode,
                scannedBarcode = scannedBarcode,
                onScannedConsumed = onScannedConsumed
            )
        }
    }
}

/** Nội dung tab "Bán hàng" của Dashboard: chỉ là lối vào màn bán hàng riêng. */
@Composable
fun PosLandingScreen(onOpenSale: () -> Unit) {
    EmptyState(
        icon = Icons.Default.PointOfSale,
        title = stringResource(R.string.pos_landing_title),
        message = stringResource(R.string.pos_landing_hint),
        actionLabel = stringResource(R.string.pos_landing_open),
        onAction = onOpenSale
    )
}

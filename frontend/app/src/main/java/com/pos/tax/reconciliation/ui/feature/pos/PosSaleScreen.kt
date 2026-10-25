package com.pos.tax.reconciliation.ui.feature.pos

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.EmptyState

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

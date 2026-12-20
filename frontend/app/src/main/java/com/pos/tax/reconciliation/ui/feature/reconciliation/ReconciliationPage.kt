package com.pos.tax.reconciliation.ui.feature.reconciliation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold

/**
 * Màn Đối soát độc lập (route riêng, có nút Back), giống cách tab Bán hàng mở màn bán hàng. Mở từ tab thanh dưới hoặc
 * từ thông báo. Thân màn và nút nhập sao kê dùng chung một ViewModel vì cùng nằm trong một đích điều hướng.
 */
@Composable
fun ReconciliationPage(onNavigateBack: () -> Unit, onOpenInvoice: (String) -> Unit) {
    AppScreenScaffold(
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.noti_recon_title),
                    onBack = onNavigateBack,
                    trailing = { ReconImportHeaderAction() }
                )
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) { ReconciliationScreen(onOpenInvoice = onOpenInvoice) }
    }
}

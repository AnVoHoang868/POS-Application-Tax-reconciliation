package com.pos.tax.reconciliation.ui.feature.pos.cart

import android.content.Context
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.pos.StockShortage
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.LocalContentBottomInset
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.common.rememberSnackMessage
import com.pos.tax.reconciliation.ui.feature.customers.picker.CustomerPickerSheet
import com.pos.tax.reconciliation.ui.feature.pos.cart.components.CartLineCard
import com.pos.tax.reconciliation.ui.feature.pos.cart.components.CartOptionsCard
import com.pos.tax.reconciliation.ui.feature.pos.cart.components.CartSearchBar
import com.pos.tax.reconciliation.ui.feature.pos.cart.components.CartSummaryBar
import com.pos.tax.reconciliation.ui.feature.pos.cart.components.ConfirmClearDialog
import com.pos.tax.reconciliation.ui.feature.pos.cart.components.ManualDiscountDialog
import com.pos.tax.reconciliation.ui.feature.pos.cart.components.PriceOverrideDialog
import com.pos.tax.reconciliation.ui.feature.pos.cart.components.SerialInputDialog
import com.pos.tax.reconciliation.ui.feature.pos.picker.PosProductPickerSheet
import com.pos.tax.reconciliation.ui.feature.pos.picker.stockText
import com.pos.tax.reconciliation.ui.theme.AppWhite

/**
 * Màn bán hàng toàn màn hình: thanh tiêu đề (Hóa đơn, menu Xóa giỏ), ô tìm/quét sản phẩm, danh sách giỏ,
 * thẻ khách + giảm giá và thanh Phải trả. Màn tự bọc Scaffold để thanh tiêu đề đọc được trạng thái giỏ.
 */
@Composable
fun CartScreen(
    onNavigateBack: () -> Unit,
    onCheckout: () -> Unit,
    onOpenInvoices: () -> Unit,
    onScanBarcode: () -> Unit,
    onOpenVoucherPicker: () -> Unit,
    scannedBarcode: String? = null,
    onScannedConsumed: () -> Unit = {},
    viewModel: CartViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isOnline by rememberIsOnline()

    AppScreenScaffold(
        drawBehindStatusBar = true,
        topBar = {
            CartTopBar(
                onBack = onNavigateBack,
                onInvoices = onOpenInvoices,
                hasItems = !uiState.isEmpty,
                onClear = { viewModel.onEvent(CartUiEvent.OnClearClick) }
            )
        }
    ) { padding ->
        Box(Modifier.padding(padding)) {
            CartEffects(viewModel, onCheckout, scannedBarcode, onScannedConsumed)
            CartContent(uiState, isOnline, viewModel::onEvent, onScanBarcode, onOpenVoucherPicker)
        }
    }
}

/** Nhận mã quét và hiệu ứng một lần của ViewModel; phải nằm trong Scaffold để dùng được snackbar. */
@Composable
private fun CartEffects(
    viewModel: CartViewModel,
    onCheckout: () -> Unit,
    scannedBarcode: String?,
    onScannedConsumed: () -> Unit
) {
    val showMessage = rememberSnackMessage()
    val context = LocalContext.current

    // Mã vừa quét ở màn camera: thành sản phẩm trong giỏ, hoặc serial nếu đang chờ nhập serial.
    LaunchedEffect(scannedBarcode) {
        scannedBarcode?.let {
            viewModel.onEvent(CartUiEvent.OnBarcodeScanned(it))
            onScannedConsumed()
        }
    }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is CartUiEffect.ShowMessage -> showMessage(effect.message)
                is CartUiEffect.ShowMessageRes -> showMessage(context.getString(effect.resId))
                is CartUiEffect.ShowShortages -> showMessage(shortageMessage(context, effect.shortages))
                CartUiEffect.NavigateToCheckout -> onCheckout()
            }
        }
    }
}

/** "Không đủ hàng: Sữa tươi chỉ còn 2 hộp; Bánh mì đã hết hàng". */
private fun shortageMessage(context: Context, shortages: List<StockShortage>): String =
    context.getString(R.string.pos_stock_short_message, shortages.joinToString("; ") {
        if (it.available.signum() > 0) {
            context.getString(R.string.pos_stock_short_left, it.product.name, stockText(it.available, it.product.unit))
        } else {
            context.getString(R.string.pos_stock_short_out, it.product.name)
        }
    })

/** Tiêu đề màn: nút Hóa đơn luôn có, menu ba chấm (Xóa giỏ) chỉ hiện khi giỏ có hàng. */
@Composable
private fun CartTopBar(
    onBack: () -> Unit,
    onInvoices: () -> Unit,
    hasItems: Boolean,
    onClear: () -> Unit
) {
    AppHero {
        AppHeroTopBar(
            title = stringResource(R.string.nav_pos),
            onBack = onBack,
            bottomPadding = 8.dp,
            // Luôn chừa 2 ô để tiêu đề không nhảy khi menu xuất hiện/biến mất.
            trailingSlots = 2,
            trailing = {
                Row {
                    IconButton(onClick = onInvoices) {
                        Icon(Icons.Default.Receipt, stringResource(R.string.pos_invoices_title), tint = AppWhite)
                    }
                    if (hasItems) CartMoreMenu(onClear = onClear)
                }
            }
        )
    }
}

/** Menu ba chấm: hiện chỉ có "Xóa giỏ hàng" (hộp thoại xác nhận mở ở bước sau). */
@Composable
private fun CartMoreMenu(onClear: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Default.MoreVert, stringResource(R.string.pos_more_options), tint = AppWhite)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.pos_clear_title)) },
                leadingIcon = { Icon(Icons.Default.DeleteSweep, contentDescription = null) },
                onClick = {
                    open = false
                    onClear()
                }
            )
        }
    }
}

@Composable
private fun CartContent(
    state: CartUiState,
    isOnline: Boolean,
    onEvent: (CartUiEvent) -> Unit,
    onScanBarcode: () -> Unit,
    onOpenVoucherPicker: () -> Unit
) {
    val bottomInset = LocalContentBottomInset.current
    Column(Modifier.fillMaxSize()) {
        CartSearchBar(
            onClick = { onEvent(CartUiEvent.OnOpenPicker) },
            onScan = onScanBarcode,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )
        if (state.isEmpty) {
            EmptyState(
                icon = Icons.Default.ShoppingCart,
                title = stringResource(R.string.pos_cart_empty),
                message = stringResource(R.string.pos_cart_empty_hint),
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.height(bottomInset))
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.items, key = { it.lineId }) { item ->
                    CartLineCard(
                        item = item,
                        onQuantityChange = { onEvent(CartUiEvent.OnQuantityChanged(item.lineId, it)) },
                        onRemove = { onEvent(CartUiEvent.OnRemoveLine(item.lineId)) },
                        shortage = state.shortages[item.product.id],
                        canOverridePrice = state.canOverridePrice,
                        onChangePrice = { onEvent(CartUiEvent.OnPriceOverrideClick(item.lineId)) },
                        onRestorePrice = { onEvent(CartUiEvent.OnPriceOverrideClear(item.lineId)) }
                    )
                }
                item(key = "options") {
                    CartOptionsCard(
                        state = state,
                        onCustomerClick = { onEvent(CartUiEvent.OnCustomerClick) },
                        onCustomerClear = { onEvent(CartUiEvent.OnCustomerPicked(null)) },
                        onVoucherClick = onOpenVoucherPicker,
                        onVoucherRemove = { onEvent(CartUiEvent.OnVoucherRemove) },
                        onManualClick = { onEvent(CartUiEvent.OnManualDiscountClick) },
                        onManualRemove = { onEvent(CartUiEvent.OnManualDiscountRemove) },
                        onPointsChange = { onEvent(CartUiEvent.OnLoyaltyPointsChanged(it)) }
                    )
                }
            }
            CartSummaryBar(
                estimate = state.estimate,
                enabled = !state.isEmpty && !state.isCheckingStock,
                isOnline = isOnline,
                onCheckout = { onEvent(CartUiEvent.OnCheckoutClick) },
                bottomInset = bottomInset
            )
        }
    }
    CartSheets(state, onEvent, onScanBarcode)
}

/** Các bảng và hộp thoại của màn bán hàng, chọn theo [CartSheet] đang mở. */
@Composable
private fun CartSheets(state: CartUiState, onEvent: (CartUiEvent) -> Unit, onScanBarcode: () -> Unit) {
    val dismiss = { onEvent(CartUiEvent.OnSheetDismiss) }
    when (val sheet = state.sheet) {
        CartSheet.None -> Unit
        CartSheet.Picker -> PosProductPickerSheet(
            onDismiss = dismiss,
            onPick = { product, stock -> onEvent(CartUiEvent.OnProductPicked(product, stock)) },
            onScan = {
                dismiss()
                onScanBarcode()
            }
        )
        CartSheet.CustomerPicker -> CustomerPickerSheet(
            onDismiss = dismiss,
            onPick = { onEvent(CartUiEvent.OnCustomerPicked(it)) }
        )
        CartSheet.ManualDiscountForm -> ManualDiscountDialog(
            initialAmount = state.manualDiscount?.amount,
            initialReason = state.manualDiscount?.reason,
            onSet = { amount, reason -> onEvent(CartUiEvent.OnManualDiscountSet(amount, reason)) },
            onDismiss = dismiss
        )
        CartSheet.ConfirmClear -> ConfirmClearDialog(onConfirm = { onEvent(CartUiEvent.OnConfirmClear) }, onDismiss = dismiss)
        is CartSheet.PriceOverride -> state.items.firstOrNull { it.lineId == sheet.lineId }?.let { line ->
            PriceOverrideDialog(
                productName = line.product.name,
                initialPrice = line.unitPrice,
                initialReason = line.priceOverride?.reason,
                onSet = { price, reason -> onEvent(CartUiEvent.OnPriceOverrideSet(line.lineId, price, reason)) },
                onDismiss = dismiss
            )
        }
        is CartSheet.Serial -> SerialInputDialog(
            productName = sheet.product.name,
            serial = sheet.draft,
            error = sheet.error,
            onSerialChange = { onEvent(CartUiEvent.OnSerialChanged(it)) },
            // Quét xong, mã quay về màn này và được điền vào ô serial (xem [CartViewModel]).
            onScan = onScanBarcode,
            onDismiss = dismiss,
            onConfirm = { onEvent(CartUiEvent.OnSerialConfirmed) }
        )
    }
}

package com.pos.tax.reconciliation.ui.feature.pos.cart

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.LocalContentBottomInset
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.common.rememberSnackMessage
import com.pos.tax.reconciliation.ui.feature.customers.picker.CustomerPickerSheet
import com.pos.tax.reconciliation.ui.feature.pos.cart.components.CartCustomerRow
import com.pos.tax.reconciliation.ui.feature.pos.cart.components.CartDiscountBlock
import com.pos.tax.reconciliation.ui.feature.pos.cart.components.CartLineCard
import com.pos.tax.reconciliation.ui.feature.pos.cart.components.CartSummaryBar
import com.pos.tax.reconciliation.ui.feature.pos.cart.components.ConfirmClearDialog
import com.pos.tax.reconciliation.ui.feature.pos.cart.components.ManualDiscountDialog
import com.pos.tax.reconciliation.ui.feature.pos.cart.components.PriceOverrideDialog
import com.pos.tax.reconciliation.ui.feature.pos.cart.components.SerialInputDialog
import com.pos.tax.reconciliation.ui.feature.pos.cart.components.VoucherDialog
import com.pos.tax.reconciliation.ui.feature.pos.picker.PosProductPickerSheet

/**
 * Tab bán hàng của Dashboard: giỏ hàng, khách, giảm giá. Không bọc Scaffold riêng vì đã nằm trong
 * Scaffold của Dashboard (snackbar dùng chung qua [rememberSnackMessage]).
 */
@Composable
fun CartScreen(
    onCheckout: () -> Unit,
    onOpenInvoices: () -> Unit,
    onScanBarcode: () -> Unit,
    scannedBarcode: String? = null,
    onScannedConsumed: () -> Unit = {},
    viewModel: CartViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val showMessage = rememberSnackMessage()
    val context = LocalContext.current
    val isOnline by rememberIsOnline()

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
                CartUiEffect.NavigateToCheckout -> onCheckout()
            }
        }
    }

    CartContent(uiState, isOnline, viewModel::onEvent, onOpenInvoices, onScanBarcode)
}

@Composable
private fun CartContent(
    state: CartUiState,
    isOnline: Boolean,
    onEvent: (CartUiEvent) -> Unit,
    onOpenInvoices: () -> Unit,
    onScanBarcode: () -> Unit
) {
    val bottomInset = LocalContentBottomInset.current
    Column(Modifier.fillMaxSize()) {
        CartToolbar(
            hasItems = !state.isEmpty,
            onSearch = { onEvent(CartUiEvent.OnOpenPicker) },
            onScan = onScanBarcode,
            onInvoices = onOpenInvoices,
            onClear = { onEvent(CartUiEvent.OnClearClick) }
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
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.items, key = { it.lineId }) { item ->
                    CartLineCard(
                        item = item,
                        canOverridePrice = state.canOverridePrice,
                        onQuantityChange = { onEvent(CartUiEvent.OnQuantityChanged(item.lineId, it)) },
                        onRemove = { onEvent(CartUiEvent.OnRemoveLine(item.lineId)) },
                        onOverridePrice = { onEvent(CartUiEvent.OnPriceOverrideClick(item.lineId)) },
                        onClearOverride = { onEvent(CartUiEvent.OnPriceOverrideRemove(item.lineId)) }
                    )
                }
                item(key = "customer") {
                    CartCustomerRow(
                        customer = state.customer,
                        showPoints = state.loyaltyConfig.isEnabled,
                        onClick = { onEvent(CartUiEvent.OnCustomerClick) },
                        onClear = { onEvent(CartUiEvent.OnCustomerPicked(null)) }
                    )
                }
                item(key = "discounts") {
                    CartDiscountBlock(
                        state = state,
                        onVoucherClick = { onEvent(CartUiEvent.OnVoucherClick) },
                        onVoucherRemove = { onEvent(CartUiEvent.OnVoucherRemove) },
                        onManualClick = { onEvent(CartUiEvent.OnManualDiscountClick) },
                        onManualRemove = { onEvent(CartUiEvent.OnManualDiscountRemove) },
                        onPointsChange = { onEvent(CartUiEvent.OnLoyaltyPointsChanged(it)) }
                    )
                }
            }
            CartSummaryBar(
                estimate = state.estimate,
                enabled = !state.isEmpty,
                isOnline = isOnline,
                onCheckout = { onEvent(CartUiEvent.OnCheckoutClick) },
                bottomInset = bottomInset
            )
        }
    }
    CartSheets(state, onEvent, onScanBarcode)
}

@Composable
private fun CartToolbar(
    hasItems: Boolean,
    onSearch: () -> Unit,
    onScan: () -> Unit,
    onInvoices: () -> Unit,
    onClear: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        OutlinedButton(onClick = onSearch, modifier = Modifier.weight(1f)) {
            Icon(Icons.Default.ShoppingCart, null)
            Text(
                text = stringResource(R.string.pos_search_or_scan),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
        IconButton(onClick = onScan) { Icon(Icons.Default.QrCodeScanner, stringResource(R.string.pos_picker_scan)) }
        IconButton(onClick = onInvoices) { Icon(Icons.Default.Receipt, stringResource(R.string.pos_invoices_title)) }
        if (hasItems) {
            IconButton(onClick = onClear) { Icon(Icons.Default.DeleteSweep, stringResource(R.string.pos_clear_title)) }
        }
    }
}

/** Các bảng và hộp thoại của màn bán hàng, chọn theo [CartSheet] đang mở. */
@Composable
private fun CartSheets(state: CartUiState, onEvent: (CartUiEvent) -> Unit, onScanBarcode: () -> Unit) {
    val dismiss = { onEvent(CartUiEvent.OnSheetDismiss) }
    when (val sheet = state.sheet) {
        CartSheet.None -> Unit
        CartSheet.Picker -> PosProductPickerSheet(
            onDismiss = dismiss,
            onPick = { onEvent(CartUiEvent.OnProductPicked(it)) },
            onScan = {
                dismiss()
                onScanBarcode()
            }
        )
        CartSheet.CustomerPicker -> CustomerPickerSheet(
            onDismiss = dismiss,
            onPick = { onEvent(CartUiEvent.OnCustomerPicked(it)) }
        )
        CartSheet.Voucher -> VoucherDialog(
            isValidating = state.isValidatingVoucher,
            error = state.voucherError,
            onApply = { onEvent(CartUiEvent.OnVoucherApply(it)) },
            onDismiss = dismiss
        )
        CartSheet.ManualDiscountForm -> ManualDiscountDialog(
            initialAmount = state.manualDiscount?.amount,
            initialReason = state.manualDiscount?.reason,
            onSet = { amount, reason -> onEvent(CartUiEvent.OnManualDiscountSet(amount, reason)) },
            onDismiss = dismiss
        )
        CartSheet.ConfirmClear -> ConfirmClearDialog(onConfirm = { onEvent(CartUiEvent.OnConfirmClear) }, onDismiss = dismiss)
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
        is CartSheet.PriceOverrideForm -> state.items.firstOrNull { it.lineId == sheet.lineId }?.let { item ->
            PriceOverrideDialog(
                productName = item.product.name,
                listPrice = item.product.sellingPrice,
                onSet = { price, reason -> onEvent(CartUiEvent.OnPriceOverrideSet(item.lineId, price, reason)) },
                onDismiss = dismiss
            )
        }
    }
}

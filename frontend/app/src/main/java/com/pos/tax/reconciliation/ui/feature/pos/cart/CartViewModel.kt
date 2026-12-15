package com.pos.tax.reconciliation.ui.feature.pos.cart

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.displayMessage
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.UuidV7
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.domain.model.pos.CartCalculator
import com.pos.tax.reconciliation.domain.model.pos.CartOps
import com.pos.tax.reconciliation.domain.model.pos.CartStock
import com.pos.tax.reconciliation.domain.model.pos.ManualDiscount
import com.pos.tax.reconciliation.domain.model.pos.PriceOverride
import com.pos.tax.reconciliation.domain.model.pos.StockLevel
import com.pos.tax.reconciliation.domain.model.product.CatalogProduct
import com.pos.tax.reconciliation.domain.model.store.LoyaltyConfig
import com.pos.tax.reconciliation.domain.usecase.pos.FindCatalogByBarcodeUseCase
import com.pos.tax.reconciliation.domain.usecase.pos.GetStockLevelsUseCase
import com.pos.tax.reconciliation.domain.usecase.pos.SyncCatalogUseCase
import com.pos.tax.reconciliation.domain.usecase.store.GetLoyaltyConfigUseCase
import com.pos.tax.reconciliation.domain.usecase.voucher.ValidateVoucherUseCase
import com.pos.tax.reconciliation.ui.common.FieldError
import com.pos.tax.reconciliation.ui.feature.vouchers.voucherReasonRes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

/** Phần trạng thái chỉ thuộc màn giỏ hàng (không chia sẻ với màn thanh toán). */
private data class CartLocal(
    val sheet: CartSheet = CartSheet.None,
    val loyaltyConfig: LoyaltyConfig = LoyaltyConfig.Disabled,
    val isValidatingVoucher: Boolean = false,
    /** Tồn bán được đã hỏi máy chủ, theo mã sản phẩm (bộ đệm danh mục không có tồn). */
    val stock: Map<String, StockLevel> = emptyMap(),
    val isCheckingStock: Boolean = false
)

@HiltViewModel
class CartViewModel @Inject constructor(
    private val store: PosCartStore,
    private val permissionChecker: PermissionChecker,
    private val tokenManager: TokenManager,
    private val findByBarcode: FindCatalogByBarcodeUseCase,
    private val validateVoucher: ValidateVoucherUseCase,
    private val getLoyaltyConfig: GetLoyaltyConfigUseCase,
    private val syncCatalog: SyncCatalogUseCase,
    private val getStockLevels: GetStockLevelsUseCase
) : ViewModel() {

    private val canManualDiscount get() = permissionChecker.has(Permissions.DISCOUNT_MANUAL)
    private val canOverridePrice get() = permissionChecker.has(Permissions.PRICE_OVERRIDE)

    private val local = MutableStateFlow(CartLocal())

    val uiState: StateFlow<CartUiState> = combine(store.state, local, permissionChecker.permissions) { cart, l, _ ->
        val withoutLoyalty = CartCalculator.estimate(cart.items, cart.voucherDiscount, cart.manualDiscount?.amount ?: 0L)
        val maxPoints = cart.customer?.let {
            CartCalculator.maxRedeemablePoints(it.loyaltyPoints, l.loyaltyConfig, withoutLoyalty.payable)
        } ?: 0
        val points = cart.loyaltyPoints.coerceIn(0, maxPoints)
        CartUiState(
            items = cart.items,
            estimate = CartCalculator.estimate(
                cart.items, cart.voucherDiscount, cart.manualDiscount?.amount ?: 0L,
                CartCalculator.loyaltyDiscount(points, l.loyaltyConfig)
            ),
            customer = cart.customer,
            voucherCode = cart.voucherCode,
            manualDiscount = cart.manualDiscount,
            loyaltyConfig = l.loyaltyConfig,
            loyaltyPoints = points,
            maxLoyaltyPoints = maxPoints,
            isValidatingVoucher = l.isValidatingVoucher,
            sheet = l.sheet,
            canManualDiscount = canManualDiscount,
            canOverridePrice = canOverridePrice,
            shortages = CartStock.shortages(cart.items, l.stock).associateBy { it.product.id },
            isCheckingStock = l.isCheckingStock
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), CartUiState())

    private val _uiEffect = Channel<CartUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var voucherJob: Job? = null

    init {
        viewModelScope.launch {
            store.ensureOwner(tokenManager.getUserId())
            when (val config = getLoyaltyConfig()) {
                is AppResult.Success -> local.update { it.copy(loyaltyConfig = config.data) }
                else -> Unit
            }
            syncCatalog() // im lặng: lỗi mạng thì dùng bộ đệm cũ
        }
    }

    fun onEvent(event: CartUiEvent) {
        when (event) {
            CartUiEvent.OnOpenPicker -> openSheet(CartSheet.Picker)
            is CartUiEvent.OnProductPicked -> addIfInStock(event.product, event.stock)
            is CartUiEvent.OnBarcodeScanned -> onBarcode(event.code)
            is CartUiEvent.OnQuantityChanged -> {
                store.update { it.copy(items = CartOps.setQuantity(it.items, event.lineId, event.quantity)) }
                afterCartChange()
            }
            is CartUiEvent.OnRemoveLine -> {
                store.update { it.copy(items = CartOps.remove(it.items, event.lineId)) }
                afterCartChange()
            }

            // Đổi giá bán: chỉ người có price.override; máy chủ kiểm lại và tự tính giá chốt (BR-POS-01).
            is CartUiEvent.OnPriceOverrideClick -> if (canOverridePrice) openSheet(CartSheet.PriceOverride(event.lineId))
            is CartUiEvent.OnPriceOverrideSet -> {
                if (canOverridePrice) {
                    val override = PriceOverride(event.price, event.reason.trim())
                    store.update { it.copy(items = CartOps.setPriceOverride(it.items, event.lineId, override)) }
                    afterCartChange()
                }
                closeSheet()
            }
            is CartUiEvent.OnPriceOverrideClear -> if (canOverridePrice) {
                store.update { it.copy(items = CartOps.setPriceOverride(it.items, event.lineId, null)) }
                afterCartChange()
            }

            is CartUiEvent.OnSerialChanged -> updateSerial { it.copy(draft = event.value.take(SERIAL_MAX), error = null) }
            CartUiEvent.OnSerialConfirmed -> confirmSerial()

            CartUiEvent.OnCustomerClick -> openSheet(CartSheet.CustomerPicker)
            is CartUiEvent.OnCustomerPicked -> {
                store.update { it.copy(customer = event.customer, loyaltyPoints = 0) }
                closeSheet()
                afterCartChange()
            }

            CartUiEvent.OnVoucherRemove -> {
                voucherJob?.cancel()
                store.update { it.copy(voucherCode = null, voucherDiscount = 0L) }
                local.update { it.copy(isValidatingVoucher = false) }
            }

            CartUiEvent.OnManualDiscountClick -> if (canManualDiscount) openSheet(CartSheet.ManualDiscountForm)
            is CartUiEvent.OnManualDiscountSet -> {
                if (canManualDiscount) {
                    store.update { it.copy(manualDiscount = ManualDiscount(event.amount, event.reason.trim())) }
                }
                closeSheet()
            }
            CartUiEvent.OnManualDiscountRemove -> store.update { it.copy(manualDiscount = null) }

            is CartUiEvent.OnLoyaltyPointsChanged ->
                store.update { it.copy(loyaltyPoints = event.points.coerceAtLeast(0)) }

            CartUiEvent.OnClearClick -> if (!uiState.value.isEmpty) openSheet(CartSheet.ConfirmClear)
            CartUiEvent.OnConfirmClear -> {
                voucherJob?.cancel()
                store.clear()
                local.update { it.copy(sheet = CartSheet.None, isValidatingVoucher = false) }
            }
            CartUiEvent.OnSheetDismiss -> closeSheet()
            CartUiEvent.OnCheckoutClick -> checkout()
        }
    }

    /**
     * Hỏi lại tồn của cả giỏ trước khi sang màn thanh toán, để thu ngân biết hết hàng trước khi chọn phương thức
     * thanh toán. Lỗi mạng thì vẫn cho đi tiếp: chốt đơn ở máy chủ kiểm lại tồn.
     */
    private fun checkout() {
        if (uiState.value.isEmpty) {
            emit(CartUiEffect.ShowMessageRes(R.string.pos_cart_empty_error))
            return
        }
        if (local.value.isCheckingStock) return
        viewModelScope.launch {
            local.update { it.copy(isCheckingStock = true) }
            val fresh = getStockLevels(store.current.items.map { it.product.id }.distinct())
            local.update { l ->
                l.copy(isCheckingStock = false, stock = if (fresh is AppResult.Success) l.stock + fresh.data else l.stock)
            }
            val shortages = CartStock.shortages(store.current.items, local.value.stock)
            emit(if (shortages.isEmpty()) CartUiEffect.NavigateToCheckout else CartUiEffect.ShowShortages(shortages))
        }
    }

    /** Thêm một đơn vị [product] nếu còn hàng; [known] là tồn bảng chọn đã có, null thì hỏi máy chủ. */
    private fun addIfInStock(product: CatalogProduct, known: StockLevel?) {
        viewModelScope.launch {
            val level = known ?: (getStockLevels(listOf(product.id)) as? AppResult.Success)?.data?.get(product.id)
            if (level != null) local.update { it.copy(stock = it.stock + (product.id to level)) }
            val shortage = CartStock.shortageIfAdded(store.current.items, product, BigDecimal.ONE, level)
            if (shortage == null) {
                addProduct(product)
            } else {
                closeSheet()
                emit(CartUiEffect.ShowShortages(listOf(shortage)))
            }
        }
    }

    private fun addProduct(product: CatalogProduct) {
        if (product.trackWarranty) {
            openSheet(CartSheet.Serial(product))
            return
        }
        store.update { it.copy(items = CartOps.addProduct(it.items, product, 1.0) { UuidV7.generate() }) }
        closeSheet()
        afterCartChange()
    }

    private fun onBarcode(code: String) {
        val sheet = local.value.sheet
        if (sheet is CartSheet.Serial) { // đang chờ serial: mã quét là serial, không phải sản phẩm
            updateSerial { it.copy(draft = code.trim().take(SERIAL_MAX), error = null) }
            return
        }
        viewModelScope.launch {
            when (val result = findByBarcode(code)) {
                is AppResult.Success -> addIfInStock(result.data, known = null)
                is AppResult.Failure -> emit(CartUiEffect.ShowMessage(result.error.displayMessage))
                AppResult.Loading -> Unit
            }
        }
    }

    private fun confirmSerial() {
        val sheet = local.value.sheet as? CartSheet.Serial ?: return
        val serial = sheet.draft.trim()
        val error = when {
            serial.isEmpty() -> FieldError.Res(R.string.pos_serial_required)
            CartOps.hasSerial(store.current.items, sheet.product.id, serial) -> FieldError.Res(R.string.pos_serial_duplicate)
            else -> null
        }
        if (error != null) {
            updateSerial { it.copy(error = error) }
            return
        }
        store.update { it.copy(items = CartOps.addSerialUnit(it.items, sheet.product, serial) { UuidV7.generate() }) }
        closeSheet()
        afterCartChange()
    }

    private fun updateSerial(transform: (CartSheet.Serial) -> CartSheet.Serial) {
        local.update { l -> (l.sheet as? CartSheet.Serial)?.let { l.copy(sheet = transform(it)) } ?: l }
    }

    /** Giỏ hoặc khách đổi thì số giảm của voucher có thể đổi: hỏi lại máy chủ. */
    private fun afterCartChange() {
        val code = store.current.voucherCode ?: return
        revalidateVoucher(code)
    }

    private fun revalidateVoucher(code: String) {
        voucherJob?.cancel()
        voucherJob = viewModelScope.launch {
            local.update { it.copy(isValidatingVoucher = true) }
            val cart = store.current
            val total = CartCalculator.estimate(cart.items).total
            when (val result = validateVoucher(code, total, cart.customer?.id)) {
                is AppResult.Success -> {
                    val check = result.data
                    if (check.valid) {
                        store.update { it.copy(voucherCode = check.code ?: code, voucherDiscount = check.discountAmount) }
                    } else {
                        store.update { it.copy(voucherCode = null, voucherDiscount = 0L) }
                        emit(CartUiEffect.ShowMessageRes(voucherReasonRes(check.reason)))
                    }
                }
                is AppResult.Failure -> emit(CartUiEffect.ShowMessage(result.error.displayMessage))
                AppResult.Loading -> Unit
            }
            local.update { it.copy(isValidatingVoucher = false) }
        }
    }

    private fun openSheet(sheet: CartSheet) = local.update { it.copy(sheet = sheet) }
    private fun closeSheet() = local.update { it.copy(sheet = CartSheet.None) }
    private fun emit(effect: CartUiEffect) {
        _uiEffect.trySend(effect)
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val SERIAL_MAX = 100
    }
}

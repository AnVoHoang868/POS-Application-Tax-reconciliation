package com.pos.tax.reconciliation.ui.feature.pos.checkout

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.apiCode
import com.pos.tax.reconciliation.core.result.displayMessage
import com.pos.tax.reconciliation.core.util.UuidV7
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.domain.model.pos.CartCalculator
import com.pos.tax.reconciliation.domain.model.pos.CheckoutItemParams
import com.pos.tax.reconciliation.domain.model.pos.CheckoutParams
import com.pos.tax.reconciliation.domain.model.pos.PaymentDraft
import com.pos.tax.reconciliation.domain.model.pos.PaymentMethod
import com.pos.tax.reconciliation.domain.model.pos.PaymentOption
import com.pos.tax.reconciliation.domain.model.pos.PaymentPlanner
import com.pos.tax.reconciliation.domain.model.store.LoyaltyConfig
import com.pos.tax.reconciliation.domain.usecase.pos.CheckoutUseCase
import com.pos.tax.reconciliation.domain.usecase.pos.GetPaymentOptionsUseCase
import com.pos.tax.reconciliation.domain.usecase.pos.SyncCatalogUseCase
import com.pos.tax.reconciliation.domain.usecase.store.GetLoyaltyConfigUseCase
import com.pos.tax.reconciliation.ui.feature.pos.cart.PosCartState
import com.pos.tax.reconciliation.ui.feature.pos.cart.PosCartStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val KEY_INVOICE_ID = "pos_invoice_id"

/**
 * Thanh toán đủ 100% (BR-POS-03). Giỏ lấy từ [PosCartStore]. Mã hóa đơn và mã từng khoản thanh toán là
 * UUIDv7 sinh một lần, giữ qua xoay màn hình và bấm lại (AGENT_FRONTEND 8.4).
 */
@HiltViewModel
class CheckoutViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val store: PosCartStore,
    private val tokenManager: TokenManager,
    private val getPaymentOptions: GetPaymentOptionsUseCase,
    private val getLoyaltyConfig: GetLoyaltyConfigUseCase,
    private val checkout: CheckoutUseCase,
    private val syncCatalog: SyncCatalogUseCase
) : ViewModel() {

    private val cart: PosCartState = store.current
    private var loyaltyConfig: LoyaltyConfig = LoyaltyConfig.Disabled

    private val _uiState = MutableStateFlow(CheckoutUiState(itemCount = cart.items.size, note = cart.note))
    val uiState: StateFlow<CheckoutUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<CheckoutUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var invoiceId: String = savedState[KEY_INVOICE_ID] ?: newInvoiceId()
    private var deviceId: String? = null

    /** Chữ ký nội dung lần gửi gần nhất và lần đó có lỗi mạng không: quyết định có phải đổi mã hóa đơn. */
    private var lastSignature: Int? = null
    private var lastFailureWasNetwork = false

    init {
        viewModelScope.launch { deviceId = tokenManager.getDeviceId() }
        if (cart.items.isEmpty()) {
            _uiEffect.trySend(CheckoutUiEffect.Close)
        } else {
            load()
        }
    }

    fun onEvent(event: CheckoutUiEvent) {
        when (event) {
            CheckoutUiEvent.OnRetryOptions -> load()
            CheckoutUiEvent.OnAddPayment -> addDraft()
            is CheckoutUiEvent.OnRemovePayment -> updateDrafts { list -> list.filterNot { it.id == event.id } }
            is CheckoutUiEvent.OnMethodChanged -> changeMethod(event.id, event.method)
            is CheckoutUiEvent.OnAccountChanged -> updateDraft(event.id) { it.copy(accountId = event.accountId) }
            is CheckoutUiEvent.OnAmountChanged -> updateDraft(event.id) {
                it.copy(amount = event.amount, tenderedAmount = it.tenderedAmount?.takeIf { t -> t >= event.amount })
            }
            is CheckoutUiEvent.OnFillRemaining -> fillRemaining(event.id)
            is CheckoutUiEvent.OnTenderedChanged -> updateDraft(event.id) { it.copy(tenderedAmount = event.tendered) }
            is CheckoutUiEvent.OnNoteChanged -> _uiState.update { it.copy(note = event.value.take(NOTE_MAX)) }
            is CheckoutUiEvent.OnBuyerToggled -> _uiState.update { it.copy(buyerEnabled = event.enabled) }
            is CheckoutUiEvent.OnBuyerTaxCodeChanged ->
                _uiState.update { it.copy(buyerTaxCode = event.value.filter { c -> c.isDigit() || c == '-' }.take(TAX_CODE_MAX)) }
            is CheckoutUiEvent.OnBuyerNameChanged -> _uiState.update { it.copy(buyerName = event.value.take(BUYER_NAME_MAX)) }
            is CheckoutUiEvent.OnBuyerAddressChanged ->
                _uiState.update { it.copy(buyerAddress = event.value.take(BUYER_ADDRESS_MAX)) }
            is CheckoutUiEvent.OnBuyerEmailChanged -> _uiState.update { it.copy(buyerEmail = event.value.take(BUYER_EMAIL_MAX)) }
            CheckoutUiEvent.OnSubmit -> submit()
        }
    }

    private fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingOptions = true, optionsError = null) }
            when (val config = getLoyaltyConfig()) {
                is AppResult.Success -> loyaltyConfig = config.data
                else -> Unit
            }
            val points = effectiveLoyaltyPoints()
            val estimate = CartCalculator.estimate(
                cart.items, cart.voucherDiscount, cart.manualDiscount?.amount ?: 0L,
                CartCalculator.loyaltyDiscount(points, loyaltyConfig)
            )
            when (val result = getPaymentOptions()) {
                is AppResult.Success -> {
                    _uiState.update {
                        val drafts = it.drafts.ifEmpty { defaultDrafts(result.data, estimate.payable) }
                        it.copy(estimate = estimate, options = result.data, drafts = drafts, isLoadingOptions = false)
                    }
                }
                is AppResult.Failure -> _uiState.update {
                    it.copy(estimate = estimate, isLoadingOptions = false, optionsError = result.error.displayMessage)
                }
                AppResult.Loading -> Unit
            }
        }
    }

    /** Điểm đổi hiệu lực: không vượt điểm khách có, và không vượt số tiền còn phải trả. */
    private fun effectiveLoyaltyPoints(): Int {
        val customer = cart.customer ?: return 0
        val before = CartCalculator.estimate(cart.items, cart.voucherDiscount, cart.manualDiscount?.amount ?: 0L)
        val max = CartCalculator.maxRedeemablePoints(customer.loyaltyPoints, loyaltyConfig, before.payable)
        return cart.loyaltyPoints.coerceIn(0, max)
    }

    /** Một khoản mặc định trả đủ: tiền mặt nếu có, nếu không thì phương thức đầu tiên khả dụng. */
    private fun defaultDrafts(options: List<PaymentOption>, payable: Long): List<PaymentDraft> {
        if (payable <= 0L) return emptyList()
        val method = if (options.any { PaymentMethod.CASH in it.methods }) PaymentMethod.CASH
        else options.flatMap { it.methods }.firstOrNull() ?: return emptyList()
        return listOf(newDraft(options, method, payable))
    }

    private fun newDraft(options: List<PaymentOption>, method: PaymentMethod, amount: Long) = PaymentDraft(
        id = UuidV7.generate(),
        method = method,
        accountId = options.firstOrNull { method in it.methods }?.id,
        amount = amount
    )

    private fun addDraft() {
        val state = _uiState.value
        val method = state.drafts.lastOrNull()?.method?.takeIf { it != PaymentMethod.CASH }
            ?: state.availableMethods.firstOrNull { it != PaymentMethod.CASH }
            ?: state.availableMethods.firstOrNull()
            ?: return
        updateDrafts { it + newDraft(state.options, method, state.remaining.coerceAtLeast(0L)) }
    }

    private fun changeMethod(id: String, method: PaymentMethod) {
        val options = _uiState.value.options
        updateDraft(id) { draft ->
            val keep = draft.accountId?.takeIf { acc -> options.any { it.id == acc && method in it.methods } }
            draft.copy(
                method = method,
                accountId = keep ?: options.firstOrNull { method in it.methods }?.id,
                tenderedAmount = draft.tenderedAmount.takeIf { method == PaymentMethod.CASH }
            )
        }
    }

    private fun fillRemaining(id: String) {
        val state = _uiState.value
        val others = state.drafts.filter { it.id != id }.sumOf { it.amount }
        updateDraft(id) { it.copy(amount = (state.payable - others).coerceAtLeast(0L)) }
    }

    private fun updateDraft(id: String, transform: (PaymentDraft) -> PaymentDraft) =
        updateDrafts { list -> list.map { if (it.id == id) transform(it) else it } }

    private fun updateDrafts(transform: (List<PaymentDraft>) -> List<PaymentDraft>) {
        _uiState.update { it.copy(drafts = transform(it.drafts), errorMessage = null) }
    }

    private fun submit() {
        val state = _uiState.value
        if (!state.canSubmit) return
        val params = buildParams(state)
        // Lần trước có thể đã tạo hóa đơn mà mất phản hồi (lỗi mạng): nội dung đổi thì phải đổi mã, nếu không
        // máy chủ báo DUPLICATE_REQUEST. Nội dung y nguyên thì giữ mã để nhận lại đúng hóa đơn cũ.
        val signature = signatureOf(params)
        if (lastFailureWasNetwork && lastSignature != null && lastSignature != signature) regenerateIds()
        val toSend = buildParams(_uiState.value)
        lastSignature = signature

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null) }
            when (val result = checkout(toSend)) {
                is AppResult.Success -> {
                    store.clear()
                    _uiState.update { it.copy(isSubmitting = false) }
                    _uiEffect.send(CheckoutUiEffect.OpenInvoice(result.data.id))
                }
                is AppResult.Failure -> onFailure(result.error)
                AppResult.Loading -> Unit
            }
        }
    }

    private fun onFailure(error: AppError) {
        lastFailureWasNetwork = error is AppError.Network || error is AppError.Unknown
        when (error.apiCode) {
            // Cùng mã nhưng khác nội dung: coi như đơn mới.
            "DUPLICATE_REQUEST" -> regenerateIds()
            // Hàng vừa ngừng bán hoặc đổi thông tin: làm mới danh mục để giỏ không còn dữ liệu cũ.
            "PRODUCT_NOT_SELLABLE" -> viewModelScope.launch { syncCatalog(force = true) }
        }
        _uiState.update { it.copy(isSubmitting = false, errorMessage = error.displayMessage) }
    }

    private fun buildParams(state: CheckoutUiState) = CheckoutParams(
        id = invoiceId,
        deviceId = deviceId,
        customerId = cart.customer?.id,
        voucherCode = cart.voucherCode,
        manualDiscount = cart.manualDiscount,
        loyaltyPointsToRedeem = effectiveLoyaltyPoints(),
        items = cart.items.map {
            CheckoutItemParams(it.product.id, it.quantity, it.serial, it.priceOverride)
        },
        payments = PaymentPlanner.toParams(state.drafts),
        note = state.note.trim().takeIf { it.isNotEmpty() },
        buyer = state.buyerParams()
    )

    /** Bỏ mã id (hóa đơn, từng khoản) để so nội dung giữa hai lần gửi. */
    private fun signatureOf(params: CheckoutParams): Int =
        params.copy(id = "", payments = params.payments.map { it.copy(id = "") }).hashCode()

    private fun regenerateIds() {
        invoiceId = newInvoiceId()
        _uiState.update { s -> s.copy(drafts = s.drafts.map { it.copy(id = UuidV7.generate()) }) }
        lastFailureWasNetwork = false
    }

    private fun newInvoiceId(): String = UuidV7.generate().also { savedState[KEY_INVOICE_ID] = it }

    private companion object {
        const val NOTE_MAX = 1000
        const val TAX_CODE_MAX = 14
        const val BUYER_NAME_MAX = 255
        const val BUYER_ADDRESS_MAX = 500
        const val BUYER_EMAIL_MAX = 255
    }
}

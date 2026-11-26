package com.pos.tax.reconciliation.ui.feature.pos.invoices.detail

import androidx.lifecycle.SavedStateHandle
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.share.ReceiptFormat
import com.pos.tax.reconciliation.core.share.ReceiptSharer
import com.pos.tax.reconciliation.domain.model.pos.Invoice
import com.pos.tax.reconciliation.domain.model.pos.InvoiceStatus
import com.pos.tax.reconciliation.domain.model.pos.InvoiceSummary
import com.pos.tax.reconciliation.domain.usecase.pos.AddPaymentUseCase
import com.pos.tax.reconciliation.domain.usecase.pos.CancelPaymentUseCase
import com.pos.tax.reconciliation.domain.usecase.pos.CancelPendingInvoiceUseCase
import com.pos.tax.reconciliation.domain.usecase.pos.ConfirmPaymentUseCase
import com.pos.tax.reconciliation.domain.usecase.pos.GetInvoiceUseCase
import com.pos.tax.reconciliation.domain.usecase.pos.GetPaymentOptionsUseCase
import com.pos.tax.reconciliation.domain.usecase.pos.GetReceiptUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Invoice detail in its two modes: the normal one acts, the read-only one (opened from the reports) ignores every action. */
@OptIn(ExperimentalCoroutinesApi::class)
class InvoiceDetailViewModelTest {

    private val getInvoice = mockk<GetInvoiceUseCase>()
    private val getReceipt = mockk<GetReceiptUseCase>()
    private val getPaymentOptions = mockk<GetPaymentOptionsUseCase>()
    private val addPayment = mockk<AddPaymentUseCase>()
    private val cancelPayment = mockk<CancelPaymentUseCase>()
    private val confirmPayment = mockk<ConfirmPaymentUseCase>()
    private val cancelPending = mockk<CancelPendingInvoiceUseCase>()
    private val receiptSharer = mockk<ReceiptSharer>(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun invoice(status: InvoiceStatus, remaining: Long = 0) = Invoice(
        summary = InvoiceSummary(
            id = "inv1", code = "HD-1", status = status, createdByName = null, customerName = null,
            totalAmount = 100_000, discountAmount = 0, paymentAmount = 100_000, paidAmount = 100_000 - remaining,
            createdTime = "2026-11-20T03:00:00Z", completedAt = null, pendingExpiresAt = null
        ),
        voucherCode = null, voucherDiscountAmount = 0, manualDiscountAmount = 0, loyaltyDiscountAmount = 0,
        remainingAmount = remaining, loyaltyPointsEarned = 0, loyaltyPointsRedeemed = 0,
        cancelReason = null, note = null, lines = emptyList(), payments = emptyList()
    )

    private fun vm(status: InvoiceStatus, readOnly: Boolean?, remaining: Long = 0): InvoiceDetailViewModel {
        coEvery { getInvoice("inv1") } returns AppResult.Success(invoice(status, remaining))
        val args = buildMap<String, Any?> {
            put(ARG_INVOICE_ID, "inv1")
            if (readOnly != null) put(ARG_READ_ONLY, readOnly)
        }
        return InvoiceDetailViewModel(
            SavedStateHandle(args), PermissionChecker(), getInvoice, getReceipt, getPaymentOptions,
            addPayment, cancelPayment, confirmPayment, cancelPending, receiptSharer
        ).also { it.onEvent(InvoiceDetailUiEvent.OnScreenStarted) }
    }

    // ---- normal mode keeps its behavior

    @Test
    fun `normal mode is the default and the actions work`() {
        val vm = vm(InvoiceStatus.PENDING_PAYMENT, readOnly = null, remaining = 40_000)
        assertFalse(vm.uiState.value.readOnly)
        assertNotNull(vm.uiState.value.invoice)

        vm.onEvent(InvoiceDetailUiEvent.OnCancelPendingClick)
        assertEquals(InvoiceDialog.CancelPending, vm.uiState.value.dialog)
        vm.onEvent(InvoiceDetailUiEvent.OnDialogDismiss)
        assertEquals(InvoiceDialog.None, vm.uiState.value.dialog)

        coEvery { cancelPending("inv1", "khách đổi ý") } returns AppResult.Success(invoice(InvoiceStatus.CANCELLED))
        vm.onEvent(InvoiceDetailUiEvent.OnCancelPending("khách đổi ý"))
        coVerify(exactly = 1) { cancelPending("inv1", "khách đổi ý") }
        assertEquals(InvoiceStatus.CANCELLED, vm.uiState.value.invoice?.status)
        vm.onEvent(InvoiceDetailUiEvent.OnScreenStopped)
    }

    @Test
    fun `normal mode shares the receipt of a completed invoice`() {
        val vm = vm(InvoiceStatus.COMPLETED, readOnly = false)
        coEvery { getReceipt("inv1") } returns AppResult.Failure(com.pos.tax.reconciliation.core.result.AppError.Network())
        vm.onEvent(InvoiceDetailUiEvent.OnShareReceipt(ReceiptFormat.PDF))
        coVerify(exactly = 1) { getReceipt("inv1") }
        vm.onEvent(InvoiceDetailUiEvent.OnScreenStopped)
    }

    // ---- read-only mode

    @Test
    fun `read only mode loads the invoice and is flagged in the state`() {
        val vm = vm(InvoiceStatus.COMPLETED, readOnly = true)
        assertTrue(vm.uiState.value.readOnly)
        assertEquals("inv1", vm.uiState.value.invoice?.id)
        coVerify(exactly = 1) { getInvoice("inv1") }
        vm.onEvent(InvoiceDetailUiEvent.OnScreenStopped)
    }

    @Test
    fun `read only mode can still be refreshed`() {
        val vm = vm(InvoiceStatus.COMPLETED, readOnly = true)
        vm.onEvent(InvoiceDetailUiEvent.OnRefresh)
        coVerify(exactly = 2) { getInvoice("inv1") }
        vm.onEvent(InvoiceDetailUiEvent.OnScreenStopped)
    }

    @Test
    fun `read only mode ignores every action`() {
        val vm = vm(InvoiceStatus.PENDING_PAYMENT, readOnly = true, remaining = 40_000)
        listOf(
            InvoiceDetailUiEvent.OnCancelPendingClick,
            InvoiceDetailUiEvent.OnAddPaymentClick,
            InvoiceDetailUiEvent.OnConfirmPaymentClick("pay1"),
            InvoiceDetailUiEvent.OnCancelPaymentClick("pay1"),
            InvoiceDetailUiEvent.OnConfirmPayment("pay1", "note"),
            InvoiceDetailUiEvent.OnCancelPayment("pay1"),
            InvoiceDetailUiEvent.OnCancelPending("lý do"),
            InvoiceDetailUiEvent.OnAddPaymentSubmit,
            InvoiceDetailUiEvent.OnAddFillRemaining,
            InvoiceDetailUiEvent.OnShareReceipt(ReceiptFormat.IMAGE)
        ).forEach { vm.onEvent(it) }

        assertEquals(InvoiceDialog.None, vm.uiState.value.dialog)
        assertFalse(vm.uiState.value.isActing)
        assertFalse(vm.uiState.value.isPreparingReceipt)
        assertEquals(InvoiceStatus.PENDING_PAYMENT, vm.uiState.value.invoice?.status)
        coVerify(exactly = 0) { cancelPending(any(), any()) }
        coVerify(exactly = 0) { cancelPayment(any(), any()) }
        coVerify(exactly = 0) { confirmPayment(any(), any(), any()) }
        coVerify(exactly = 0) { addPayment(any(), any()) }
        coVerify(exactly = 0) { getPaymentOptions() }
        coVerify(exactly = 0) { getReceipt(any()) }
        vm.onEvent(InvoiceDetailUiEvent.OnScreenStopped)
    }

    @Test
    fun `only loading and closing a dialog are free of changes`() {
        assertFalse(InvoiceDetailUiEvent.OnScreenStarted.changesInvoice())
        assertFalse(InvoiceDetailUiEvent.OnScreenStopped.changesInvoice())
        assertFalse(InvoiceDetailUiEvent.OnRefresh.changesInvoice())
        assertFalse(InvoiceDetailUiEvent.OnDialogDismiss.changesInvoice())
        assertTrue(InvoiceDetailUiEvent.OnCancelPendingClick.changesInvoice())
        assertTrue(InvoiceDetailUiEvent.OnShareReceipt(ReceiptFormat.PDF).changesInvoice())
        assertTrue(InvoiceDetailUiEvent.OnAddAmountChanged(5).changesInvoice())
    }
}

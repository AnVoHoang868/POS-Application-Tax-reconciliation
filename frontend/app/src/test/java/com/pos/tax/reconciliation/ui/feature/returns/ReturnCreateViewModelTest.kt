package com.pos.tax.reconciliation.ui.feature.returns

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.pos.InvoiceLineType
import com.pos.tax.reconciliation.domain.model.pos.PaymentMethod
import com.pos.tax.reconciliation.domain.model.pos.PaymentOption
import com.pos.tax.reconciliation.domain.model.returns.CreateReturnParams
import com.pos.tax.reconciliation.domain.model.returns.InvoiceReturnState
import com.pos.tax.reconciliation.domain.model.returns.RefundMethod
import com.pos.tax.reconciliation.domain.model.returns.ReturnOrder
import com.pos.tax.reconciliation.domain.model.returns.ReturnStatus
import com.pos.tax.reconciliation.domain.model.returns.ReturnSummary
import com.pos.tax.reconciliation.domain.model.returns.ReturnableInvoice
import com.pos.tax.reconciliation.domain.model.returns.ReturnableLine
import com.pos.tax.reconciliation.domain.usecase.returns.GetReturnRefundAccountsUseCase
import com.pos.tax.reconciliation.domain.usecase.returns.CreateReturnUseCase
import com.pos.tax.reconciliation.domain.usecase.returns.LookupReturnableInvoicesUseCase
import com.pos.tax.reconciliation.ui.feature.returns.create.ARG_INVOICE_CODE
import com.pos.tax.reconciliation.ui.feature.returns.create.ARG_INVOICE_ID
import com.pos.tax.reconciliation.ui.feature.returns.create.ReturnCreateUiEffect
import com.pos.tax.reconciliation.ui.feature.returns.create.ReturnCreateUiEvent
import com.pos.tax.reconciliation.ui.feature.returns.create.ReturnCreateViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** QA M8: `ReturnCreateViewModel` (chọn dòng, số lượng, tài khoản hoàn, idempotency, lỗi dưới ô). */
@OptIn(ExperimentalCoroutinesApi::class)
class ReturnCreateViewModelTest {

    private val lookup = mockk<LookupReturnableInvoicesUseCase>()
    private val getAccounts = mockk<GetReturnRefundAccountsUseCase>()
    private val createReturn = mockk<CreateReturnUseCase>()

    private fun line(
        id: String, qty: String = "3", returned: String = "0", returnable: String = "3", amount: Long = 300_000L,
        type: InvoiceLineType = InvoiceLineType.NORMAL, parent: String? = null, serial: String? = null
    ) = ReturnableLine(
        invoiceDetailId = id, lineType = type, parentId = parent, productId = "p-$id", productName = "SP $id", sku = "SKU$id",
        batchId = null, quantity = BigDecimal(qty), returnedQuantity = BigDecimal(returned),
        returnableQuantity = BigDecimal(returnable), amount = amount, serial = serial
    )

    private fun invoice(
        lines: List<ReturnableLine> = listOf(line("d1")), fullRequired: Boolean = false, pending: Boolean = false
    ) = ReturnableInvoice(
        invoiceId = "inv-1", invoiceCode = "HD-1", returnState = InvoiceReturnState.NONE, customerId = null, customerName = null,
        paymentAmount = 300_000L, completedAt = null, fullReturnRequired = fullRequired, hasPendingReturn = pending, lines = lines
    )

    private fun account(id: String, type: AccountType, default: Boolean = false) = PaymentOption(
        id = id, name = "TK $id", accountType = type.value, bankName = null, supportsQr = false,
        methods = listOf(PaymentMethod.CASH)
    )

    private val cash = account("cash", AccountType.CASH, default = true)
    private val bank = account("bank", AccountType.BANK)
    private val wallet = account("wallet", AccountType.E_WALLET)

    private fun order(id: String = "ret-1") = ReturnOrder(
        summary = ReturnSummary(id, "TH000001", "inv-1", "HD-1", ReturnStatus.COMPLETED, 100_000L, RefundMethod.CASH, "cash", "u", null, null, null),
        accountName = "TK", customerId = null, approvedBy = null, approvedAt = null, rejectedBy = null, rejectedAt = null,
        rejectReason = null, loyaltyPointsReversed = 0, loyaltyPointsRestored = 0, lines = emptyList()
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { lookup(any()) } returns AppResult.Success(listOf(invoice()))
        coEvery { getAccounts() } returns AppResult.Success(listOf(cash, bank, wallet))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(handle: SavedStateHandle = SavedStateHandle(mapOf(ARG_INVOICE_ID to "inv-1", ARG_INVOICE_CODE to "HD-1"))) =
        ReturnCreateViewModel(handle, lookup, getAccounts, createReturn)

    @Test
    fun `tai hoa don dung dong tra duoc, bo dong con combo va dong het so luong`() {
        coEvery { lookup(any()) } returns AppResult.Success(listOf(invoice(listOf(
            line("d1"), line("d2", returned = "3", returnable = "0"),
            line("cb", type = InvoiceLineType.COMBO_PARENT),
            line("k1", type = InvoiceLineType.COMBO_CHILD, parent = "cb", returnable = "0")
        ))))
        val s = vm().uiState.value
        assertEquals(listOf("d1", "cb"), s.drafts.map { it.line.invoiceDetailId })
        assertEquals(listOf("k1"), s.drafts.first { it.line.invoiceDetailId == "cb" }.children.map { it.invoiceDetailId })
        assertFalse(s.canSubmit)               // chua chon dong nao
        assertEquals(cash.id, s.accountId)     // CASH: chon tai khoan tien mat mac dinh
    }

    @Test
    fun `tra cuu loi thi hien loadError va thu lai duoc`() {
        coEvery { lookup(any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        assertTrue(vm.uiState.value.loadError != null && !vm.uiState.value.isLoading)
        coEvery { lookup(any()) } returns AppResult.Success(listOf(invoice()))
        vm.onEvent(ReturnCreateUiEvent.OnRetry)
        assertNull(vm.uiState.value.loadError)
        assertEquals(1, vm.uiState.value.drafts.size)
    }

    @Test
    fun `so luong bien tren duoi hien loi dung va chi chap nhan trong khoang 0 den con tra duoc`() {
        val vm = vm()
        vm.onEvent(ReturnCreateUiEvent.OnToggleLine("d1"))
        fun errOf(q: String): Int? {
            vm.onEvent(ReturnCreateUiEvent.OnQuantityChanged("d1", q))
            return vm.uiState.value.drafts.single().quantityErrorRes
        }
        assertEquals(R.string.returns_err_qty_invalid, errOf("0"))
        assertEquals(R.string.returns_err_qty_invalid, errOf(""))
        assertEquals(R.string.returns_err_qty_invalid, errOf("."))
        assertNull(errOf("0.001"))
        assertNull(errOf("2.999"))
        assertNull(errOf("3"))
        assertEquals(R.string.returns_err_qty_over, errOf("3.001"))
        assertFalse(vm.uiState.value.canSubmit)
    }

    @Test
    fun `ban phim so loc ky tu - dau am, chu, hai dau cham, dau phay va toi da 12 ky tu`() {
        val vm = vm()
        fun typed(raw: String): String {
            vm.onEvent(ReturnCreateUiEvent.OnQuantityChanged("d1", raw))
            return vm.uiState.value.drafts.single().quantityInput
        }
        assertEquals("12", typed("-12"))
        assertEquals("1.5", typed("1,5"))
        assertEquals("1.25", typed("1.2.5"))
        assertEquals("12", typed("a1b2"))
        assertTrue(typed("123456789012345").length <= 12)
    }

    @Test
    fun `hoa don co voucher chon san va khoa moi dong, khong doi so luong`() {
        coEvery { lookup(any()) } returns AppResult.Success(listOf(invoice(fullRequired = true)))
        val vm = vm()
        val s = vm.uiState.value
        assertTrue(s.fullReturnRequired && s.drafts.single().selected)
        vm.onEvent(ReturnCreateUiEvent.OnToggleLine("d1"))
        vm.onEvent(ReturnCreateUiEvent.OnQuantityChanged("d1", "1"))
        assertTrue(vm.uiState.value.drafts.single().selected)
        assertEquals("3", vm.uiState.value.drafts.single().quantityInput)
        assertTrue(vm.uiState.value.canSubmit)
    }

    @Test
    fun `hoa don con phieu cho duyet thi nut gui bi khoa`() {
        coEvery { lookup(any()) } returns AppResult.Success(listOf(invoice(pending = true)))
        val vm = vm()
        vm.onEvent(ReturnCreateUiEvent.OnToggleLine("d1"))
        assertTrue(vm.uiState.value.hasPendingReturn)
        assertFalse(vm.uiState.value.canSubmit)
    }

    @Test
    fun `QA OBS - submit khong tu chan khi hoa don con phieu cho duyet, may chu tra RETURN_PENDING_APPROVAL`() {
        coEvery { lookup(any()) } returns AppResult.Success(listOf(invoice(pending = true)))
        coEvery { createReturn(any()) } returns AppResult.Failure(AppError.Api(409, "RETURN_PENDING_APPROVAL", "x"))
        val vm = vm()
        vm.onEvent(ReturnCreateUiEvent.OnToggleLine("d1"))
        vm.onEvent(ReturnCreateUiEvent.OnSubmit)
        assertEquals(R.string.returns_err_pending_approval, vm.uiState.value.formErrorRes)
    }

    @Test
    fun `gui khi chua chon dong hoac so luong sai khong goi may chu`() {
        val vm = vm()
        vm.onEvent(ReturnCreateUiEvent.OnSubmit)
        assertEquals(R.string.returns_err_no_line, vm.uiState.value.formErrorRes)
        vm.onEvent(ReturnCreateUiEvent.OnToggleLine("d1"))
        vm.onEvent(ReturnCreateUiEvent.OnQuantityChanged("d1", "9"))
        vm.onEvent(ReturnCreateUiEvent.OnSubmit)
        coVerify(exactly = 0) { createReturn(any()) }
    }

    @Test
    fun `chua co tai khoan hop le thi bao thieu tai khoan`() {
        coEvery { getAccounts() } returns AppResult.Success(listOf(bank))   // chi ngan hang, hinh thuc CASH
        val vm = vm()
        vm.onEvent(ReturnCreateUiEvent.OnToggleLine("d1"))
        assertNull(vm.uiState.value.accountId)
        vm.onEvent(ReturnCreateUiEvent.OnSubmit)
        assertEquals(R.string.returns_err_no_account, vm.uiState.value.formErrorRes)
        coVerify(exactly = 0) { createReturn(any()) }
    }

    @Test
    fun `doi hinh thuc loc tai khoan theo loai va chon lai tai khoan hop le`() {
        val vm = vm()
        assertEquals(listOf("cash"), vm.uiState.value.visibleAccounts.map { it.id })
        vm.onEvent(ReturnCreateUiEvent.OnMethodSelected(RefundMethod.BANK_TRANSFER))
        assertEquals(listOf("bank", "wallet"), vm.uiState.value.visibleAccounts.map { it.id })
        assertEquals("bank", vm.uiState.value.accountId)
        vm.onEvent(ReturnCreateUiEvent.OnAccountSelected("wallet"))
        vm.onEvent(ReturnCreateUiEvent.OnMethodSelected(RefundMethod.CASH))
        assertEquals("cash", vm.uiState.value.accountId)
    }

    @Test
    fun `gui thanh cong dung tham so va phat sinh Created`() = runTest {
        val slot = slot<CreateReturnParams>()
        coEvery { createReturn(capture(slot)) } returns AppResult.Success(order("ret-9"))
        val vm = vm()
        vm.onEvent(ReturnCreateUiEvent.OnToggleLine("d1"))
        vm.onEvent(ReturnCreateUiEvent.OnQuantityChanged("d1", "2"))
        vm.onEvent(ReturnCreateUiEvent.OnRestockChanged("d1", false))
        vm.onEvent(ReturnCreateUiEvent.OnLineReasonChanged("d1", "  man hinh soc  "))
        vm.onEvent(ReturnCreateUiEvent.OnReasonChanged("  khach doi y "))
        assertEquals(200_000L, vm.uiState.value.estimateTotal)
        vm.uiEffect.test {
            vm.onEvent(ReturnCreateUiEvent.OnSubmit)
            assertEquals(ReturnCreateUiEffect.Created("ret-9"), awaitItem())
        }
        val p = slot.captured
        assertEquals("inv-1", p.invoiceId)
        assertEquals(RefundMethod.CASH, p.refundMethod)
        assertEquals("cash", p.accountId)
        assertEquals("khach doi y", p.reason)
        val l = p.lines.single()
        assertEquals(BigDecimal("2"), l.quantity)
        assertFalse(l.restock)
        assertEquals("man hinh soc", l.reason)
        assertEquals(7, p.id[14].digitToInt())      // UUIDv7
    }

    @Test
    fun `thu lai sau loi giu nguyen id, sua noi dung thi doi id (UI-02)`() {
        val ids = mutableListOf<String>()
        coEvery { createReturn(any()) } answers {
            ids += firstArg<CreateReturnParams>().id
            AppResult.Failure(AppError.Network())
        }
        val vm = vm()
        vm.onEvent(ReturnCreateUiEvent.OnToggleLine("d1"))
        vm.onEvent(ReturnCreateUiEvent.OnSubmit)
        vm.onEvent(ReturnCreateUiEvent.OnSubmit)
        assertEquals(2, ids.size)
        assertEquals(ids[0], ids[1])
        assertFalse(vm.uiState.value.isSubmitting)
        vm.onEvent(ReturnCreateUiEvent.OnQuantityChanged("d1", "1"))
        vm.onEvent(ReturnCreateUiEvent.OnSubmit)
        assertNotEquals(ids[1], ids[2])
    }

    @Test
    fun `id giu qua xoay man hinh nho SavedStateHandle`() {
        val handle = SavedStateHandle(mapOf(ARG_INVOICE_ID to "inv-1", ARG_INVOICE_CODE to "HD-1"))
        val ids = mutableListOf<String>()
        coEvery { createReturn(any()) } answers {
            ids += firstArg<CreateReturnParams>().id
            AppResult.Failure(AppError.Network())
        }
        val first = vm(handle)
        first.onEvent(ReturnCreateUiEvent.OnToggleLine("d1"))
        first.onEvent(ReturnCreateUiEvent.OnSubmit)
        val second = vm(handle)        // ViewModel moi sau khi xoay, cung SavedStateHandle
        second.onEvent(ReturnCreateUiEvent.OnToggleLine("d1"))
        second.onEvent(ReturnCreateUiEvent.OnSubmit)
        assertEquals(ids[0], ids[1])
    }

    @Test
    fun `ma loi RETURN_QUANTITY_EXCEEDED hien thong bao rieng, ma la hien message may chu`() {
        fun api(code: String, msg: String) = AppResult.Failure(AppError.Api(422, code, msg))
        coEvery { createReturn(any()) } returns api("RETURN_QUANTITY_EXCEEDED", "vuot")
        val vm = vm()
        vm.onEvent(ReturnCreateUiEvent.OnToggleLine("d1"))
        vm.onEvent(ReturnCreateUiEvent.OnSubmit)
        assertEquals(R.string.returns_err_quantity_exceeded, vm.uiState.value.formErrorRes)
        assertNull(vm.uiState.value.serverError)
        coEvery { createReturn(any()) } returns api("SOMETHING_ELSE", "Loi khac")
        vm.onEvent(ReturnCreateUiEvent.OnSubmit)
        assertNull(vm.uiState.value.formErrorRes)
        assertEquals("Loi khac", vm.uiState.value.serverError)
        coEvery { createReturn(any()) } returns api("ACCOUNT_BALANCE_INSUFFICIENT", "so du")
        vm.onEvent(ReturnCreateUiEvent.OnSubmit)
        assertEquals(R.string.returns_err_balance_insufficient, vm.uiState.value.formErrorRes)
    }

    @Test
    fun `bam dup khi dang gui chi goi may chu mot lan (bam dup ra mot phieu)`() {
        var calls = 0
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        coEvery { createReturn(any()) } coAnswers {
            calls++
            gate.await()
            AppResult.Success(order())
        }
        val vm = vm()
        vm.onEvent(ReturnCreateUiEvent.OnToggleLine("d1"))
        vm.onEvent(ReturnCreateUiEvent.OnSubmit)
        assertTrue(vm.uiState.value.isSubmitting)
        assertFalse(vm.uiState.value.canSubmit)
        vm.onEvent(ReturnCreateUiEvent.OnSubmit)
        vm.onEvent(ReturnCreateUiEvent.OnSubmit)
        gate.complete(Unit)
        assertEquals(1, calls)
        assertFalse(vm.uiState.value.isSubmitting)
    }

    @Test
    fun `M8-UI-BUG-01 loi tai danh sach tai khoan hien loadError co thu lai, khong phai chua co tai khoan`() {
        coEvery { getAccounts() } returns
            AppResult.Failure(AppError.Api(403, "PERMISSION_DENIED", "Khong co quyen"))
        val vm = vm()
        assertNotNull(vm.uiState.value.loadError)
        assertFalse(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.canSubmit)
        coEvery { getAccounts() } returns AppResult.Success(listOf(cash))
        vm.onEvent(ReturnCreateUiEvent.OnRetry)
        assertNull(vm.uiState.value.loadError)
        assertEquals("cash", vm.uiState.value.accountId)
    }

    @Test
    fun `M8-UI-BUG-01 STAFF lay tai khoan tu payment-options, khong goi GET accounts, lap duoc phieu`() = runTest {
        // payment-options chi co ten/loai, khong co so du; STAFF van chon duoc tai khoan va gui duoc.
        val slot = slot<CreateReturnParams>()
        coEvery { createReturn(capture(slot)) } returns AppResult.Success(order("ret-staff"))
        val vm = vm()
        vm.onEvent(ReturnCreateUiEvent.OnToggleLine("d1"))
        assertEquals(listOf("cash"), vm.uiState.value.visibleAccounts.map { it.id })
        assertTrue(vm.uiState.value.canSubmit)
        vm.uiEffect.test {
            vm.onEvent(ReturnCreateUiEvent.OnSubmit)
            assertEquals(ReturnCreateUiEffect.Created("ret-staff"), awaitItem())
        }
        assertEquals("cash", slot.captured.accountId)
        coVerify(exactly = 1) { getAccounts() }
    }

    @Test
    fun `chuyen khoan hien ca tai khoan ngan hang va vi dien tu`() {
        val vm = vm()
        vm.onEvent(ReturnCreateUiEvent.OnMethodSelected(RefundMethod.BANK_TRANSFER))
        assertEquals(listOf("bank", "wallet"), vm.uiState.value.visibleAccounts.map { it.id })
        assertTrue(vm.uiState.value.canSubmit.not()) // chua chon dong
    }
}

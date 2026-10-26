package com.pos.tax.reconciliation.ui.feature.supplier_debts.detail

import androidx.lifecycle.SavedStateHandle
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportSupplierRef
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtPayAccount
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtPayment
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtPaymentResult
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtReceiptRef
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtStatus
import com.pos.tax.reconciliation.domain.model.supplierdebt.PayDebtParams
import com.pos.tax.reconciliation.domain.model.supplierdebt.SupplierDebt
import com.pos.tax.reconciliation.domain.model.supplierdebt.SupplierDebtDetail
import com.pos.tax.reconciliation.domain.usecase.supplierdebt.GetDebtPayAccountsUseCase
import com.pos.tax.reconciliation.domain.usecase.supplierdebt.GetSupplierDebtUseCase
import com.pos.tax.reconciliation.domain.usecase.supplierdebt.PaySupplierDebtUseCase
import com.pos.tax.reconciliation.ui.feature.supplier_debts.ARG_DEBT_ID
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SupplierDebtDetailViewModelTest {

    private val getDebt = mockk<GetSupplierDebtUseCase>()
    private val getAccounts = mockk<GetDebtPayAccountsUseCase>()
    private val payDebt = mockk<PaySupplierDebtUseCase>()

    private val debt = SupplierDebt(
        id = "debt-1",
        supplier = ImportSupplierRef("sup-1", "Công ty An Phát"),
        receipt = DebtReceiptRef("rc-1", "PN000001", null, 5_000_000L, 0L),
        totalAmount = 5_000_000L, paidAmount = 0L, remainAmount = 5_000_000L,
        dueDate = null, status = DebtStatus.UNPAID, isOverdue = false, overdueDays = 0,
        note = null, createdAt = null
    )
    private val accounts = listOf(
        DebtPayAccount("acc-cash", "Tiền mặt", "CASH", null),
        DebtPayAccount("acc-bank", "Vietcombank", "BANK", "Vietcombank")
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getDebt("debt-1") } returns AppResult.Success(SupplierDebtDetail(debt, emptyList()))
        coEvery { getAccounts() } returns AppResult.Success(accounts)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun newVm() = SupplierDebtDetailViewModel(
        SavedStateHandle(mapOf(ARG_DEBT_ID to "debt-1")), getDebt, getAccounts, payDebt
    ).also {
        it.onEvent(SupplierDebtDetailUiEvent.OnScreenResumed)
        it.onEvent(SupplierDebtDetailUiEvent.OnPayClick)
    }

    /** Bấm nút rồi xác nhận ở hộp thoại. */
    private fun SupplierDebtDetailViewModel.submit() {
        onEvent(SupplierDebtDetailUiEvent.OnPaySubmit)
        onEvent(SupplierDebtDetailUiEvent.OnPayConfirm)
    }

    private fun result(params: PayDebtParams) = AppResult.Success(
        DebtPaymentResult(
            payment = DebtPayment(params.id, params.debtId, params.amount, "Tiền mặt", "CASH", "CASH", null, params.note),
            debt = debt.copy(
                paidAmount = params.amount,
                remainAmount = debt.remainAmount - params.amount,
                status = if (params.amount == debt.remainAmount) DebtStatus.PAID else DebtStatus.PARTIAL
            )
        )
    )

    @Test
    fun `mo bang tra no thi chon san tai khoan dau tien`() {
        val vm = newVm()
        val pay = vm.uiState.value.pay
        assertEquals("acc-cash", pay?.accountId)
        assertEquals(2, pay?.accounts?.size)
    }

    @Test
    fun `tra het dien so con no`() {
        val vm = newVm()
        vm.onEvent(SupplierDebtDetailUiEvent.OnFillAll)
        assertEquals("5000000", vm.uiState.value.pay?.amountText)
    }

    @Test
    fun `so tien vuot con no thi bao loi va khong goi may chu`() {
        val vm = newVm()
        vm.onEvent(SupplierDebtDetailUiEvent.OnAmountChanged("5000001"))
        vm.onEvent(SupplierDebtDetailUiEvent.OnPaySubmit)
        assertEquals(PayError.AmountExceeds(5_000_000L), vm.uiState.value.pay?.error)
        assertFalse(vm.uiState.value.pay?.confirming == true)
        coVerify(exactly = 0) { payDebt(any()) }
    }

    @Test
    fun `chua nhap so tien thi bao loi`() {
        val vm = newVm()
        vm.onEvent(SupplierDebtDetailUiEvent.OnPaySubmit)
        assertEquals(PayError.AmountRequired, vm.uiState.value.pay?.error)
    }

    @Test
    fun `du lieu hop le thi hoi xac nhan truoc khi gui`() {
        val vm = newVm()
        vm.onEvent(SupplierDebtDetailUiEvent.OnAmountChanged("1000000"))
        vm.onEvent(SupplierDebtDetailUiEvent.OnPaySubmit)
        assertTrue(vm.uiState.value.pay?.confirming == true)
        coVerify(exactly = 0) { payDebt(any()) }
        vm.onEvent(SupplierDebtDetailUiEvent.OnPayConfirmDismiss)
        assertFalse(vm.uiState.value.pay?.confirming == true)
    }

    @Test
    fun `nut xac nhan chi bat khi so tien hop le`() {
        val vm = newVm()
        assertFalse(vm.uiState.value.pay!!.canSubmit(5_000_000L))
        vm.onEvent(SupplierDebtDetailUiEvent.OnAmountChanged("5000000"))
        assertTrue(vm.uiState.value.pay!!.canSubmit(5_000_000L))
        vm.onEvent(SupplierDebtDetailUiEvent.OnAmountChanged("5000001"))
        assertFalse(vm.uiState.value.pay!!.canSubmit(5_000_000L))
    }

    @Test
    fun `tra thanh cong dong bang cap nhat khoan no va phat Paid`() = runTest {
        val vm = newVm()
        coEvery { payDebt(any()) } answers { result(firstArg()) }
        vm.onEvent(SupplierDebtDetailUiEvent.OnAmountChanged("2000000"))
        vm.submit()

        val state = vm.uiState.value
        assertNull(state.pay)
        assertEquals(1, state.detail?.payments?.size)
        assertEquals(DebtStatus.PARTIAL, state.detail?.debt?.status)
        assertEquals(SupplierDebtDetailUiEffect.Paid, vm.uiEffect.first())
    }

    @Test
    fun `loi mang gui lai cung noi dung thi giu nguyen id dot tra`() {
        val vm = newVm()
        val ids = mutableListOf<String>()
        coEvery { payDebt(any()) } answers {
            ids += firstArg<PayDebtParams>().id
            AppResult.Failure(AppError.Network())
        }
        vm.onEvent(SupplierDebtDetailUiEvent.OnAmountChanged("1000000"))
        vm.submit()
        vm.submit()

        assertEquals(2, ids.size)
        assertEquals(ids[0], ids[1])
        assertTrue(vm.uiState.value.pay?.error is PayError.Server)
    }

    @Test
    fun `doi so tien sau loi mang thi sinh id moi`() {
        val vm = newVm()
        val ids = mutableListOf<String>()
        coEvery { payDebt(any()) } answers {
            ids += firstArg<PayDebtParams>().id
            AppResult.Failure(AppError.Network())
        }
        vm.onEvent(SupplierDebtDetailUiEvent.OnAmountChanged("1000000"))
        vm.submit()
        vm.onEvent(SupplierDebtDetailUiEvent.OnAmountChanged("1500000"))
        vm.submit()

        assertNotEquals(ids[0], ids[1])
    }

    @Test
    fun `loi tu may chu thi lan sau dung id moi`() {
        val vm = newVm()
        val ids = mutableListOf<String>()
        coEvery { payDebt(any()) } answers {
            ids += firstArg<PayDebtParams>().id
            AppResult.Failure(AppError.Api(422, "ACCOUNT_BALANCE_INSUFFICIENT", "Số dư không đủ"))
        }
        vm.onEvent(SupplierDebtDetailUiEvent.OnAmountChanged("1000000"))
        vm.submit()
        vm.submit()

        assertNotEquals(ids[0], ids[1])
        assertEquals(PayError.Server("Số dư không đủ"), vm.uiState.value.pay?.error)
    }

    @Test
    fun `khoan no da tra du thi khong mo duoc bang tra no`() {
        val paid = debt.copy(remainAmount = 0L, status = DebtStatus.PAID)
        coEvery { getDebt("debt-1") } returns AppResult.Success(SupplierDebtDetail(paid, emptyList()))
        val vm = newVm()
        assertNull(vm.uiState.value.pay)
    }

    @Test
    fun `cung id slot kiem tra so tien va tai khoan gui di`() {
        val vm = newVm()
        val slot = slot<PayDebtParams>()
        coEvery { payDebt(capture(slot)) } answers { result(firstArg()) }
        vm.onEvent(SupplierDebtDetailUiEvent.OnAmountChanged("1.234"))
        vm.onEvent(SupplierDebtDetailUiEvent.OnAccountSelected("acc-bank"))
        vm.onEvent(SupplierDebtDetailUiEvent.OnNoteChanged("  Đợt 1 "))
        vm.submit()

        assertEquals(1234L, slot.captured.amount)
        assertEquals("acc-bank", slot.captured.accountId)
        assertEquals("Đợt 1", slot.captured.note)
        assertEquals("debt-1", slot.captured.debtId)
    }
}

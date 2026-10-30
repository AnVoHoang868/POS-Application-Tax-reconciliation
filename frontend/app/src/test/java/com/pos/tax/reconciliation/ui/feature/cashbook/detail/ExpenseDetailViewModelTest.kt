package com.pos.tax.reconciliation.ui.feature.cashbook.detail

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookErrorCode
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseStatus
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetExpenseUseCase
import com.pos.tax.reconciliation.domain.usecase.cashbook.VoidExpenseUseCase
import com.pos.tax.reconciliation.ui.feature.cashbook.ARG_EXPENSE_ID
import com.pos.tax.reconciliation.ui.feature.cashbook.apiError
import com.pos.tax.reconciliation.ui.feature.cashbook.expense
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** M9-S3 và M9-S4: chi tiết, VOIDED, hộp hủy phiếu (chỉ ADMIN), mọi lỗi hiện trong hộp. */
@OptIn(ExperimentalCoroutinesApi::class)
class ExpenseDetailViewModelTest {

    private val getExpense = mockk<GetExpenseUseCase>()
    private val voidExpense = mockk<VoidExpenseUseCase>()
    private val tokenManager = mockk<TokenManager>()

    private val admin = arrayOf(Permissions.CASHBOOK_WRITE, Permissions.ACCOUNT_MANAGE)
    private val manager = arrayOf(Permissions.CASHBOOK_WRITE)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getExpense("e1") } returns AppResult.Success(expense("e1", "PC000210"))
        coEvery { tokenManager.getUserId() } returns "me"
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun checker(vararg flags: String) = PermissionChecker().apply { update(flags.toList(), canViewBalances = true) }

    private fun vm(perms: PermissionChecker = checker(*admin)) =
        ExpenseDetailViewModel(SavedStateHandle(mapOf(ARG_EXPENSE_ID to "e1")), perms, tokenManager, getExpense, voidExpense)

    private fun ExpenseDetailViewModel.openVoidAndType(reason: String = "Nhập nhầm số tiền") {
        onEvent(ExpenseDetailUiEvent.OnVoidClicked)
        onEvent(ExpenseDetailUiEvent.OnVoidReasonChanged(reason))
    }

    // ---- Tải ----

    @Test
    fun `tai phieu thanh cong hien du lieu va dong so quy khong co so du`() {
        val s = vm().uiState.value
        assertFalse(s.isLoading)
        assertEquals("PC000210", s.expense?.code)
        assertEquals(1, s.expense?.ledgerEntries?.size)
    }

    @Test
    fun `khong tim thay 404 hien khoi khong tim thay phieu`() {
        coEvery { getExpense("e1") } returns AppResult.Failure(apiError(CashbookErrorCode.NOT_FOUND, 404))
        val s = vm().uiState.value
        assertTrue(s.notFound)
        assertNull(s.expense)
    }

    @Test
    fun `loi tai co nut thu lai va mat mang co thong bao rieng`() {
        coEvery { getExpense("e1") } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        assertEquals(R.string.m9_err_network, vm.uiState.value.loadErrorRes)
        coEvery { getExpense("e1") } returns AppResult.Success(expense("e1"))
        vm.onEvent(ExpenseDetailUiEvent.OnRetry)
        assertNull(vm.uiState.value.loadErrorRes)
        assertNotNull(vm.uiState.value.expense)
    }

    @Test
    fun `PERMISSION_DENIED hien man khong co quyen`() {
        coEvery { getExpense("e1") } returns AppResult.Failure(apiError(CashbookErrorCode.PERMISSION_DENIED, 403))
        assertTrue(vm().uiState.value.noPermission)
    }

    // ---- Nút Hủy phiếu chỉ ADMIN ----

    @Test
    fun `chi ADMIN thay nut Huy phieu, MANAGER va STAFF co cashbook write khong dung nut`() {
        assertTrue(vm(checker(*admin)).uiState.value.showVoidButton)
        assertFalse(vm(checker(*manager)).uiState.value.showVoidButton)
        assertFalse(vm(checker(Permissions.CASHBOOK_WRITE, Permissions.SALE_CREATE)).uiState.value.showVoidButton)
    }

    @Test
    fun `phieu da huy khong co nut Huy phieu ke ca ADMIN`() {
        coEvery { getExpense("e1") } returns AppResult.Success(
            expense("e1", status = ExpenseStatus.VOIDED, voidedBy = "u9", voidReason = "Nhập nhầm")
        )
        val s = vm().uiState.value
        assertTrue(s.expense!!.isVoided)
        assertEquals("Nhập nhầm", s.expense?.voidReason)
        assertEquals("Chủ", s.expense?.voidedBy?.fullName)
        assertFalse(s.showVoidButton)
    }

    @Test
    fun `chi doc hoac mat mang thi nut hien nhung mo kem dong giai thich va khong mo hop`() {
        val perms = checker(*admin)
        val vm = vm(perms)
        perms.setSubscriptionReadOnly(true)
        var s = vm.uiState.value
        assertTrue(s.showVoidButton)
        assertFalse(s.voidEnabled)
        assertEquals(R.string.m9_detail_helper_void_readonly, s.voidHelper)
        vm.onEvent(ExpenseDetailUiEvent.OnVoidClicked)
        assertNull(vm.uiState.value.voidDialog)

        perms.setSubscriptionReadOnly(false)
        vm.onEvent(ExpenseDetailUiEvent.OnConnectivityChanged(false))
        s = vm.uiState.value
        assertEquals(R.string.m9_detail_helper_void_offline, s.voidHelper)
        assertFalse(s.voidEnabled)
    }

    @Test
    fun `quyen bi thu hoi giua chung thi nut bien mat`() {
        val perms = checker(*admin)
        val vm = vm(perms)
        assertTrue(vm.uiState.value.showVoidButton)
        perms.update(manager.toList(), canViewBalances = true)
        assertFalse(vm.uiState.value.showVoidButton)
    }

    // ---- Hộp hủy ----

    @Test
    fun `ly do rong hoac chi khoang trang thi nut mo va khong goi API`() {
        val vm = vm()
        vm.openVoidAndType("   ")
        assertFalse(vm.uiState.value.voidDialog!!.reasonValid)
        vm.onEvent(ExpenseDetailUiEvent.OnVoidConfirm)
        assertEquals(R.string.m9_void_reason_err_required, vm.uiState.value.voidDialog?.reasonError)
        coVerify(exactly = 0) { voidExpense(any(), any()) }
    }

    @Test
    fun `ly do gioi han 500 ky tu va cat hai dau khi gui`() {
        coEvery { voidExpense("e1", any()) } returns AppResult.Success(expense("e1", status = ExpenseStatus.VOIDED, voidedBy = "me", voidReason = "x"))
        val vm = vm()
        vm.openVoidAndType("a".repeat(700))
        assertEquals(500, vm.uiState.value.voidDialog!!.reason.length)
        vm.onEvent(ExpenseDetailUiEvent.OnVoidReasonChanged("  Nhập nhầm  "))
        vm.onEvent(ExpenseDetailUiEvent.OnVoidConfirm)
        coVerify { voidExpense("e1", "Nhập nhầm") }
    }

    @Test
    fun `huy thanh cong doi sang VOIDED, dong hop va bao Snackbar`() = runTest {
        val voided = expense("e1", "PC000210", status = ExpenseStatus.VOIDED, voidedBy = "me", voidReason = "Nhập nhầm")
        coEvery { voidExpense("e1", "Nhập nhầm số tiền") } returns AppResult.Success(voided)
        val vm = vm()
        vm.uiEffect.test {
            vm.openVoidAndType()
            vm.onEvent(ExpenseDetailUiEvent.OnVoidConfirm)
            assertEquals(ExpenseDetailUiEffect.ShowVoided("PC000210"), awaitItem())
        }
        assertNull(vm.uiState.value.voidDialog)
        assertTrue(vm.uiState.value.expense!!.isVoided)
        assertFalse(vm.uiState.value.showVoidButton)
    }

    @Test
    fun `bam dup hai lan trong hop huy chi gui mot lan`() = runTest {
        coEvery { voidExpense("e1", any()) } coAnswers {
            delay(200)
            AppResult.Success(expense("e1", status = ExpenseStatus.VOIDED, voidedBy = "me", voidReason = "x"))
        }
        val vm = vm()
        vm.openVoidAndType()
        vm.onEvent(ExpenseDetailUiEvent.OnVoidConfirm)
        vm.onEvent(ExpenseDetailUiEvent.OnVoidConfirm)
        assertTrue(vm.uiState.value.voidDialog!!.isVoiding)
        // Đang gửi: không đóng được hộp, không sửa được lý do.
        vm.onEvent(ExpenseDetailUiEvent.OnVoidDismiss)
        assertNotNull(vm.uiState.value.voidDialog)
        advanceUntilIdle()
        coVerify(exactly = 1) { voidExpense(any(), any()) }
    }

    @Test
    fun `thieu so du khi huy phieu thu hien loi TRONG hop khong co con so, hop van mo va giu ly do`() {
        coEvery { voidExpense("e1", any()) } returns AppResult.Failure(
            apiError(CashbookErrorCode.BALANCE_INSUFFICIENT, details = mapOf("required" to 777_777.0), message = "Thiếu 777777")
        )
        val vm = vm()
        vm.openVoidAndType()
        vm.onEvent(ExpenseDetailUiEvent.OnVoidConfirm)
        val d = vm.uiState.value.voidDialog!!
        assertEquals(R.string.m9_void_err_balance, d.errorRes)
        assertFalse(d.isVoiding)
        assertFalse(d.blocked) // có thể thử lại khi số dư đủ
        assertEquals("Nhập nhầm số tiền", d.reason)
        assertFalse(vm.uiState.value.toString().contains("777777"))
    }

    @Test
    fun `tai khoan da dong hoac STATE_CONFLICT lam mo nut Huy phieu`() {
        val cases = listOf(
            CashbookErrorCode.ACCOUNT_CLOSED to R.string.m9_void_err_closed,
            CashbookErrorCode.STATE_CONFLICT to R.string.m9_void_err_conflict
        )
        cases.forEach { (code, res) ->
            io.mockk.clearMocks(voidExpense)
            coEvery { voidExpense("e1", any()) } returns AppResult.Failure(apiError(code, if (code == CashbookErrorCode.STATE_CONFLICT) 409 else 422))
            val vm = vm()
            vm.openVoidAndType()
            vm.onEvent(ExpenseDetailUiEvent.OnVoidConfirm)
            val d = vm.uiState.value.voidDialog!!
            assertEquals(res, d.errorRes)
            assertTrue(d.blocked)
            // Bấm thêm cũng không gửi lại.
            vm.onEvent(ExpenseDetailUiEvent.OnVoidConfirm)
            coVerify(exactly = 1) { voidExpense(any(), any()) }
        }
    }

    @Test
    fun `mat mang sau khi gui hien loi trong hop va Thu lai gui lai`() {
        coEvery { voidExpense("e1", any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.openVoidAndType()
        vm.onEvent(ExpenseDetailUiEvent.OnVoidConfirm)
        val d = vm.uiState.value.voidDialog!!
        assertEquals(R.string.m9_void_err_network, d.errorRes)
        assertTrue(d.networkError)
        assertEquals("Nhập nhầm số tiền", d.reason)

        coEvery { voidExpense("e1", any()) } returns AppResult.Success(expense("e1", status = ExpenseStatus.VOIDED, voidedBy = "me", voidReason = "x"))
        vm.onEvent(ExpenseDetailUiEvent.OnVoidConfirm)
        coVerify(exactly = 2) { voidExpense(any(), any()) }
        assertNull(vm.uiState.value.voidDialog)
    }

    @Test
    fun `da bi huy boi chinh minh thi coi la thanh cong`() = runTest {
        coEvery { voidExpense("e1", any()) } returns AppResult.Failure(apiError(CashbookErrorCode.ALREADY_VOIDED, 409))
        val vm = vm()
        vm.uiEffect.test {
            vm.openVoidAndType()
            coEvery { getExpense("e1") } returns AppResult.Success(
                expense("e1", "PC000210", status = ExpenseStatus.VOIDED, voidedBy = "me", voidReason = "x")
            )
            vm.onEvent(ExpenseDetailUiEvent.OnVoidConfirm)
            assertEquals(ExpenseDetailUiEffect.ShowVoided("PC000210"), awaitItem())
        }
        assertNull(vm.uiState.value.voidDialog)
        assertTrue(vm.uiState.value.expense!!.isVoided)
    }

    @Test
    fun `da bi nguoi khac huy thi bao trung tinh`() = runTest {
        coEvery { voidExpense("e1", any()) } returns AppResult.Failure(apiError(CashbookErrorCode.ALREADY_VOIDED, 409))
        val vm = vm()
        vm.uiEffect.test {
            vm.openVoidAndType()
            coEvery { getExpense("e1") } returns AppResult.Success(
                expense("e1", status = ExpenseStatus.VOIDED, voidedBy = "someone-else", voidReason = "x")
            )
            vm.onEvent(ExpenseDetailUiEvent.OnVoidConfirm)
            assertEquals(ExpenseDetailUiEffect.ShowMessage(R.string.m9_detail_already_voided_other), awaitItem())
        }
        assertNull(vm.uiState.value.voidDialog)
    }

    @Test
    fun `PERMISSION_DENIED dong hop va nut bien mat`() = runTest {
        coEvery { voidExpense("e1", any()) } returns AppResult.Failure(apiError(CashbookErrorCode.PERMISSION_DENIED, 403))
        val vm = vm()
        vm.openVoidAndType()
        vm.onEvent(ExpenseDetailUiEvent.OnVoidConfirm)
        assertNull(vm.uiState.value.voidDialog)
        assertFalse(vm.uiState.value.showVoidButton)
    }

    @Test
    fun `SUBSCRIPTION_READ_ONLY dong hop va bat co chi doc`() {
        val perms = checker(*admin)
        coEvery { voidExpense("e1", any()) } returns AppResult.Failure(apiError(CashbookErrorCode.SUBSCRIPTION_READ_ONLY, 403))
        val vm = vm(perms)
        vm.openVoidAndType()
        vm.onEvent(ExpenseDetailUiEvent.OnVoidConfirm)
        assertNull(vm.uiState.value.voidDialog)
        assertTrue(perms.subscriptionReadOnly.value)
        assertTrue(vm.uiState.value.isReadOnly)
    }

    @Test
    fun `NOT_FOUND khi huy dong hop va hien khong tim thay`() {
        coEvery { voidExpense("e1", any()) } returns AppResult.Failure(apiError(CashbookErrorCode.NOT_FOUND, 404))
        val vm = vm()
        vm.openVoidAndType()
        vm.onEvent(ExpenseDetailUiEvent.OnVoidConfirm)
        assertNull(vm.uiState.value.voidDialog)
        assertTrue(vm.uiState.value.notFound)
    }
}

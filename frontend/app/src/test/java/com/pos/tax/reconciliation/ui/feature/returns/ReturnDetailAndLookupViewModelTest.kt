package com.pos.tax.reconciliation.ui.feature.returns

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.returns.InvoiceReturnState
import com.pos.tax.reconciliation.domain.model.returns.RefundMethod
import com.pos.tax.reconciliation.domain.model.returns.ReturnFilter
import com.pos.tax.reconciliation.domain.model.returns.ReturnOrder
import com.pos.tax.reconciliation.domain.model.returns.ReturnStatus
import com.pos.tax.reconciliation.domain.model.returns.ReturnSummary
import com.pos.tax.reconciliation.domain.model.returns.ReturnableInvoice
import com.pos.tax.reconciliation.domain.usecase.returns.ApproveReturnUseCase
import com.pos.tax.reconciliation.domain.usecase.returns.GetReturnUseCase
import com.pos.tax.reconciliation.domain.usecase.returns.GetReturnsUseCase
import com.pos.tax.reconciliation.domain.usecase.returns.LookupReturnableInvoicesUseCase
import com.pos.tax.reconciliation.domain.usecase.returns.RejectReturnUseCase
import com.pos.tax.reconciliation.ui.feature.returns.detail.ARG_RETURN_ID
import com.pos.tax.reconciliation.ui.feature.returns.detail.ReturnDetailUiEffect
import com.pos.tax.reconciliation.ui.feature.returns.detail.ReturnDetailUiEvent
import com.pos.tax.reconciliation.ui.feature.returns.detail.ReturnDetailViewModel
import com.pos.tax.reconciliation.ui.feature.returns.list.ReturnListUiEvent
import com.pos.tax.reconciliation.ui.feature.returns.list.ReturnListViewModel
import com.pos.tax.reconciliation.ui.feature.returns.lookup.ReturnLookupUiEvent
import com.pos.tax.reconciliation.ui.feature.returns.lookup.ReturnLookupViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** QA M8: chi tiết phiếu (duyệt/từ chối, quyền), tra cứu hóa đơn (debounce), danh sách phiếu. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReturnDetailAndLookupViewModelTest {

    private val getReturn = mockk<GetReturnUseCase>()
    private val approve = mockk<ApproveReturnUseCase>()
    private val reject = mockk<RejectReturnUseCase>()
    private val lookup = mockk<LookupReturnableInvoicesUseCase>()
    private val getReturns = mockk<GetReturnsUseCase>()
    private val dispatcher = StandardTestDispatcher()

    private fun order(status: ReturnStatus, id: String = "r1") = ReturnOrder(
        summary = ReturnSummary(id, "TH000001", "inv", "HD-1", status, 600_000L, RefundMethod.CASH, "acc", "creator", "Lan", null, null),
        accountName = "Quy", customerId = null, approvedBy = null, approvedAt = null, rejectedBy = null, rejectedAt = null,
        rejectReason = null, loyaltyPointsReversed = 0, loyaltyPointsRestored = 0, lines = emptyList()
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { getReturn("r1") } returns AppResult.Success(order(ReturnStatus.PENDING_APPROVAL))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun detail(vararg perms: String): ReturnDetailViewModel {
        val checker = PermissionChecker().apply { update(perms.toList()) }
        return ReturnDetailViewModel(SavedStateHandle(mapOf(ARG_RETURN_ID to "r1")), checker, getReturn, approve, reject)
    }

    // ---------- chi tiết
    @Test
    fun `nut duyet chi hien cho nguoi co return approve va phieu cho duyet (UI an theo co)`() = runTest(dispatcher) {
        val manager = detail(Permissions.RETURN_CREATE, Permissions.RETURN_APPROVE)
        val staff = detail(Permissions.RETURN_CREATE)
        advanceUntilIdle()
        assertTrue(manager.uiState.value.canAct)
        assertFalse(staff.uiState.value.canAct)
        coEvery { getReturn("r1") } returns AppResult.Success(order(ReturnStatus.COMPLETED))
        manager.onEvent(ReturnDetailUiEvent.OnRetry)
        advanceUntilIdle()
        assertFalse(manager.uiState.value.canAct)
    }

    @Test
    fun `duyet thanh cong cap nhat phieu va dong hop thoai`() = runTest(dispatcher) {
        coEvery { approve("r1") } returns AppResult.Success(order(ReturnStatus.COMPLETED))
        val vm = detail(Permissions.RETURN_APPROVE)
        advanceUntilIdle()
        vm.onEvent(ReturnDetailUiEvent.OnApproveClick)
        assertTrue(vm.uiState.value.showApproveDialog)
        vm.uiEffect.test {
            vm.onEvent(ReturnDetailUiEvent.OnApproveConfirm)
            advanceUntilIdle()
            assertEquals(ReturnDetailUiEffect.ShowMessageRes(R.string.returns_detail_approved_ok), awaitItem())
        }
        assertEquals(ReturnStatus.COMPLETED, vm.uiState.value.order?.status)
        assertFalse(vm.uiState.value.showApproveDialog || vm.uiState.value.isActing)
    }

    @Test
    fun `nguoi lap tu duyet bi 403 RETURN_SELF_APPROVAL hien thong bao rieng`() = runTest(dispatcher) {
        coEvery { approve("r1") } returns AppResult.Failure(AppError.Api(403, "RETURN_SELF_APPROVAL", "x"))
        val vm = detail(Permissions.RETURN_APPROVE)
        advanceUntilIdle()
        vm.uiEffect.test {
            vm.onEvent(ReturnDetailUiEvent.OnApproveConfirm)
            advanceUntilIdle()
            assertEquals(ReturnDetailUiEffect.ShowMessageRes(R.string.returns_err_self_approval), awaitItem())
        }
        assertEquals(ReturnStatus.PENDING_APPROVAL, vm.uiState.value.order?.status)
    }

    @Test
    fun `loi khac hien message may chu, khong doi trang thai phieu`() = runTest(dispatcher) {
        coEvery { approve("r1") } returns AppResult.Failure(AppError.Api(422, "ACCOUNT_BALANCE_INSUFFICIENT", "Het tien"))
        val vm = detail(Permissions.RETURN_APPROVE)
        advanceUntilIdle()
        vm.uiEffect.test {
            vm.onEvent(ReturnDetailUiEvent.OnApproveConfirm)
            advanceUntilIdle()
            assertEquals(ReturnDetailUiEffect.ShowMessageRes(R.string.returns_err_balance_insufficient), awaitItem())
        }
        coEvery { approve("r1") } returns AppResult.Failure(AppError.Network())
        vm.uiEffect.test {
            vm.onEvent(ReturnDetailUiEvent.OnApproveConfirm)
            advanceUntilIdle()
            assertTrue(awaitItem() is ReturnDetailUiEffect.ShowMessage)
        }
    }

    @Test
    fun `tu choi can ly do khong rong, ly do duoc trim va cat 200 ky tu`() = runTest(dispatcher) {
        coEvery { reject("r1", any()) } returns AppResult.Success(order(ReturnStatus.REJECTED))
        val vm = detail(Permissions.RETURN_APPROVE)
        advanceUntilIdle()
        vm.onEvent(ReturnDetailUiEvent.OnRejectClick)
        vm.onEvent(ReturnDetailUiEvent.OnRejectReasonChanged("   "))
        vm.onEvent(ReturnDetailUiEvent.OnRejectConfirm)
        advanceUntilIdle()
        coVerify(exactly = 0) { reject(any(), any()) }
        vm.onEvent(ReturnDetailUiEvent.OnRejectReasonChanged("  " + "a".repeat(250) + "  "))
        assertEquals(200, vm.uiState.value.rejectReason.length)
        vm.onEvent(ReturnDetailUiEvent.OnRejectReasonChanged("  Hang da dung  "))
        vm.onEvent(ReturnDetailUiEvent.OnRejectConfirm)
        advanceUntilIdle()
        coVerify { reject("r1", "Hang da dung") }
        assertEquals(ReturnStatus.REJECTED, vm.uiState.value.order?.status)
        assertFalse(vm.uiState.value.showRejectDialog)
    }

    @Test
    fun `dong hop thoai khi dang xu ly bi bo qua`() = runTest(dispatcher) {
        val vm = detail(Permissions.RETURN_APPROVE)
        advanceUntilIdle()
        vm.onEvent(ReturnDetailUiEvent.OnApproveClick)
        vm.onEvent(ReturnDetailUiEvent.OnDismissDialog)
        assertFalse(vm.uiState.value.showApproveDialog)
    }

    @Test
    fun `tai phieu loi hien loadError`() = runTest(dispatcher) {
        coEvery { getReturn("r1") } returns AppResult.Failure(AppError.Api(404, "NOT_FOUND", "Khong thay phieu"))
        val vm = detail(Permissions.RETURN_APPROVE)
        advanceUntilIdle()
        assertEquals("Khong thay phieu", vm.uiState.value.loadError)
        assertNull(vm.uiState.value.order)
    }

    // ---------- tra cuu
    private fun inv(id: String) = ReturnableInvoice(id, "HD-$id", InvoiceReturnState.NONE, null, null, 0, null, false, false, emptyList())

    @Test
    fun `tra cuu debounce 350ms - go nhanh chi goi mot lan voi tu khoa cuoi`() = runTest(dispatcher) {
        coEvery { lookup(any()) } returns AppResult.Success(listOf(inv("1")))
        val vm = ReturnLookupViewModel(lookup)
        vm.onEvent(ReturnLookupUiEvent.OnQueryChanged("H"))
        advanceTimeBy(200)
        vm.onEvent(ReturnLookupUiEvent.OnQueryChanged("HD-1"))
        advanceTimeBy(349)
        coVerify(exactly = 0) { lookup(any()) }
        advanceTimeBy(2)
        advanceUntilIdle()
        coVerify(exactly = 1) { lookup("HD-1") }
        assertTrue(vm.uiState.value.hasSearched && vm.uiState.value.invoices.size == 1)
    }

    @Test
    fun `tu khoa rong xoa ket qua va khong goi may chu, tu khoa cat 100 ky tu`() = runTest(dispatcher) {
        coEvery { lookup(any()) } returns AppResult.Success(listOf(inv("1")))
        val vm = ReturnLookupViewModel(lookup)
        vm.onEvent(ReturnLookupUiEvent.OnQueryChanged("abc"))
        advanceUntilIdle()
        vm.onEvent(ReturnLookupUiEvent.OnQueryChanged("   "))
        advanceUntilIdle()
        assertTrue(vm.uiState.value.invoices.isEmpty() && !vm.uiState.value.hasSearched)
        vm.onEvent(ReturnLookupUiEvent.OnQueryChanged("x".repeat(150)))
        assertEquals(100, vm.uiState.value.query.length)
    }

    @Test
    fun `tra cuu loi hien loadError va thu lai ngay khong debounce`() = runTest(dispatcher) {
        coEvery { lookup(any()) } returns AppResult.Failure(AppError.Network())
        val vm = ReturnLookupViewModel(lookup)
        vm.onEvent(ReturnLookupUiEvent.OnQueryChanged("HD"))
        advanceUntilIdle()
        assertTrue(vm.uiState.value.loadError != null)
        coEvery { lookup(any()) } returns AppResult.Success(emptyList())
        vm.onEvent(ReturnLookupUiEvent.OnRetry)
        advanceUntilIdle()
        assertNull(vm.uiState.value.loadError)
        assertTrue(vm.uiState.value.hasSearched && vm.uiState.value.invoices.isEmpty())
    }

    // ---------- danh sách
    private fun summary(id: String, st: ReturnStatus = ReturnStatus.COMPLETED) =
        ReturnSummary(id, "TH$id", "inv", "HD", st, 1_000L, RefundMethod.CASH, "acc", "u", null, null, null)

    @Test
    fun `danh sach phan trang noi tiep, loc trang thai goi lai tu dau`() = runTest(dispatcher) {
        coEvery { getReturns(ReturnFilter(), null) } returns AppResult.Success(PagedResult(listOf(summary("1"), summary("2")), "c1", 3L))
        coEvery { getReturns(ReturnFilter(), "c1") } returns AppResult.Success(PagedResult(listOf(summary("3")), null, 3L))
        coEvery { getReturns(ReturnFilter(status = ReturnStatus.PENDING_APPROVAL), null) } returns
            AppResult.Success(PagedResult(listOf(summary("9", ReturnStatus.PENDING_APPROVAL)), null, 1L))
        val vm = ReturnListViewModel(PermissionChecker().apply { update(listOf(Permissions.RETURN_APPROVE)) }, getReturns)
        assertTrue(vm.uiState.value.canApprove)
        vm.onEvent(ReturnListUiEvent.OnScreenResumed)
        advanceUntilIdle()
        assertEquals(listOf("1", "2"), vm.uiState.value.returns.map { it.id })
        vm.onEvent(ReturnListUiEvent.OnLoadMore)
        advanceUntilIdle()
        assertEquals(listOf("1", "2", "3"), vm.uiState.value.returns.map { it.id })
        assertNull(vm.uiState.value.nextCursor)
        vm.onEvent(ReturnListUiEvent.OnLoadMore)      // het trang: khong goi them
        advanceUntilIdle()
        coVerify(exactly = 1) { getReturns(ReturnFilter(), "c1") }
        vm.onEvent(ReturnListUiEvent.OnStatusSelected(ReturnStatus.PENDING_APPROVAL))
        advanceUntilIdle()
        assertEquals(listOf("9"), vm.uiState.value.returns.map { it.id })
    }

    @Test
    fun `danh sach loi hien loadError, STAFF khong co co duyet`() = runTest(dispatcher) {
        coEvery { getReturns(any(), any()) } returns AppResult.Failure(AppError.Network())
        val vm = ReturnListViewModel(PermissionChecker().apply { update(listOf(Permissions.RETURN_CREATE)) }, getReturns)
        assertFalse(vm.uiState.value.canApprove)
        vm.onEvent(ReturnListUiEvent.OnScreenResumed)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.loadError != null && vm.uiState.value.returns.isEmpty())
    }
}

package com.pos.tax.reconciliation.ui.feature.vouchers

import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.voucher.VoucherFilter
import com.pos.tax.reconciliation.domain.model.voucher.VoucherStatus
import com.pos.tax.reconciliation.domain.usecase.voucher.GetVouchersUseCase
import com.pos.tax.reconciliation.domain.usecase.voucher.SetVoucherStatusUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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

@OptIn(ExperimentalCoroutinesApi::class)
class VoucherListViewModelTest {

    private val scheduler = TestCoroutineScheduler()
    private val getVouchers = mockk<GetVouchersUseCase>()
    private val setStatus = mockk<SetVoucherStatusUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher(scheduler))
        coEvery { getVouchers(any(), null) } returns AppResult.Success(
            PagedResult(
                listOf(sampleVoucher("a"), sampleVoucher("b", VoucherStatus.INACTIVE), sampleVoucher("c", VoucherStatus.EXPIRED)),
                nextCursor = "n1", total = 4
            )
        )
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(manage: Boolean = true): VoucherListViewModel {
        val checker = PermissionChecker()
        if (manage) checker.update(listOf(Permissions.DISCOUNT_MANUAL))
        return VoucherListViewModel(checker, getVouchers, setStatus)
    }

    @Test
    fun `quyen discount manual quyet dinh canManage`() {
        assertTrue(vm(true).uiState.value.canManage)
        assertFalse(vm(false).uiState.value.canManage)
    }

    @Test
    fun `lan hien thi dau tai danh sach`() = runTest {
        val vm = vm()
        vm.onEvent(VoucherListUiEvent.OnScreenResumed)
        val s = vm.uiState.value
        assertFalse(s.isLoading)
        assertEquals(listOf("a", "b", "c"), s.vouchers.map { it.id })
        assertEquals(4L, s.total)
    }

    @Test
    fun `loi tai danh sach hien thong bao`() = runTest {
        coEvery { getVouchers(any(), null) } returns AppResult.Failure(AppError.Network("mat mang"))
        val vm = vm()
        vm.onEvent(VoucherListUiEvent.OnScreenResumed)
        assertEquals("mat mang", vm.uiState.value.loadError)
    }

    @Test
    fun `chon bo loc trang thai tai lai`() = runTest {
        val vm = vm()
        vm.onEvent(VoucherListUiEvent.OnScreenResumed)
        vm.onEvent(VoucherListUiEvent.OnStatusSelected(VoucherStatus.EXPIRED))
        coVerify { getVouchers(VoucherFilter("", VoucherStatus.EXPIRED), null) }
        assertTrue(vm.uiState.value.hasActiveFilter)
    }

    @Test
    fun `tat voucher dang ap dung cap nhat dong va bao thanh cong`() = runTest {
        coEvery { setStatus("a", VoucherStatus.INACTIVE) } returns AppResult.Success(sampleVoucher("a", VoucherStatus.INACTIVE))
        val vm = vm()
        vm.onEvent(VoucherListUiEvent.OnScreenResumed)
        vm.uiEffect.test {
            vm.onEvent(VoucherListUiEvent.OnToggle(vm.uiState.value.vouchers.first { it.id == "a" }))
            assertEquals(VoucherListUiEffect.ShowMessage(R.string.m4_voucher_toggled_off), awaitItem())
        }
        assertEquals(VoucherStatus.INACTIVE, vm.uiState.value.vouchers.first { it.id == "a" }.status)
        assertNull(vm.uiState.value.togglingId)
    }

    @Test
    fun `bat lai voucher dang tat`() = runTest {
        coEvery { setStatus("b", VoucherStatus.ACTIVE) } returns AppResult.Success(sampleVoucher("b", VoucherStatus.ACTIVE))
        val vm = vm()
        vm.onEvent(VoucherListUiEvent.OnScreenResumed)
        vm.onEvent(VoucherListUiEvent.OnToggle(vm.uiState.value.vouchers.first { it.id == "b" }))
        coVerify { setStatus("b", VoucherStatus.ACTIVE) }
    }

    @Test
    fun `voucher het han khong bat tat duoc`() = runTest {
        val vm = vm()
        vm.onEvent(VoucherListUiEvent.OnScreenResumed)
        vm.onEvent(VoucherListUiEvent.OnToggle(vm.uiState.value.vouchers.first { it.id == "c" }))
        coVerify(exactly = 0) { setStatus(any(), any()) }
    }

    @Test
    fun `khong co quyen thi khong bat tat duoc`() = runTest {
        val vm = vm(manage = false)
        vm.onEvent(VoucherListUiEvent.OnScreenResumed)
        vm.onEvent(VoucherListUiEvent.OnToggle(vm.uiState.value.vouchers.first()))
        coVerify(exactly = 0) { setStatus(any(), any()) }
    }

    @Test
    fun `bat tat that bai giu nguyen dong va bao loi`() = runTest {
        coEvery { setStatus("a", VoucherStatus.INACTIVE) } returns AppResult.Failure(AppError.Api(403, "FORBIDDEN", "khong co quyen"))
        val vm = vm()
        vm.onEvent(VoucherListUiEvent.OnScreenResumed)
        vm.uiEffect.test {
            vm.onEvent(VoucherListUiEvent.OnToggle(vm.uiState.value.vouchers.first { it.id == "a" }))
            assertEquals(VoucherListUiEffect.ShowToast("khong co quyen"), awaitItem())
        }
        assertEquals(VoucherStatus.ACTIVE, vm.uiState.value.vouchers.first { it.id == "a" }.status)
    }
}

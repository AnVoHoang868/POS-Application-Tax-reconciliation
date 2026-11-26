package com.pos.tax.reconciliation.ui.feature.tax.overview

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.domain.usecase.tax.GetTaxSummaryUseCase
import com.pos.tax.reconciliation.ui.feature.cashbook.apiError
import com.pos.tax.reconciliation.ui.feature.cashbook.fakeClock
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError
import com.pos.tax.reconciliation.ui.feature.tax.summary
import com.pos.tax.reconciliation.ui.feature.tax.taxChecker
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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

/** M11-S1: quyền theo cờ, bốn trạng thái (tải, rỗng, lỗi, dữ liệu), đổi năm, làm mới giữ số cũ khi lỗi. */
@OptIn(ExperimentalCoroutinesApi::class)
class TaxOverviewViewModelTest {

    private val getSummary = mockk<GetTaxSummaryUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getSummary(any()) } returns AppResult.Success(summary())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(checker: PermissionChecker = taxChecker(view = true), handle: SavedStateHandle = SavedStateHandle()) =
        TaxOverviewViewModel(handle, checker, fakeClock(), getSummary)

    @Test
    fun `khong co co thue thi man khong co quyen va khong goi API`() {
        val vm = vm(taxChecker())
        vm.onEvent(TaxOverviewUiEvent.OnScreenResumed)
        vm.onEvent(TaxOverviewUiEvent.OnRetry)
        vm.onEvent(TaxOverviewUiEvent.OnYearSelected(2027))
        assertTrue(vm.uiState.value.noPermission)
        coVerify(exactly = 0) { getSummary(any()) }
    }

    @Test
    fun `quyen chua nap thi chua ket luan va chua goi API, nap xong co quyen thi tai`() {
        val checker = taxChecker(loaded = false)
        val vm = vm(checker)
        vm.onEvent(TaxOverviewUiEvent.OnScreenResumed)
        assertFalse(vm.uiState.value.noPermission)
        coVerify(exactly = 0) { getSummary(any()) }
        checker.update(listOf("tax.view"))
        assertNotNull(vm.uiState.value.summary)
        coVerify(exactly = 1) { getSummary(2026) }
    }

    @Test
    fun `tax view hoac tax manage deu xem duoc, tax manage moi ghi duoc`() {
        val viewer = vm(taxChecker(view = true))
        assertTrue(viewer.uiState.value.canView)
        assertFalse(viewer.uiState.value.canManage)
        assertFalse(viewer.uiState.value.writeEnabled)
        val manager = vm(taxChecker(manage = true))
        assertTrue(manager.uiState.value.canView)
        assertTrue(manager.uiState.value.writeEnabled)
    }

    @Test
    fun `thuoc het han hoac mat mang thi khong ghi duoc nhung van xem duoc`() {
        val vm = vm(taxChecker(manage = true, readOnly = true))
        assertTrue(vm.uiState.value.isReadOnly)
        assertFalse(vm.uiState.value.writeEnabled)
        assertTrue(vm.uiState.value.canView)
        val vm2 = vm(taxChecker(manage = true))
        vm2.onEvent(TaxOverviewUiEvent.OnConnectivityChanged(false))
        assertFalse(vm2.uiState.value.writeEnabled)
    }

    @Test
    fun `mo man tai tong quan nam hien tai theo gio Viet Nam`() {
        val vm = vm()
        vm.onEvent(TaxOverviewUiEvent.OnScreenResumed)
        val s = vm.uiState.value
        assertEquals(2026, s.year)
        assertNotNull(s.summary)
        assertFalse(s.isLoading)
        assertNull(s.loadError)
        coVerify { getSummary(2026) }
    }

    @Test
    fun `rong khi chua co ho so va chua co doanh thu, co doanh thu thi hien so lieu`() {
        coEvery { getSummary(2026) } returns AppResult.Success(summary(profileExists = false, revenue = 0))
        val vm = vm()
        vm.onEvent(TaxOverviewUiEvent.OnScreenResumed)
        assertTrue(vm.uiState.value.isEmpty)

        coEvery { getSummary(2026) } returns AppResult.Success(summary(profileExists = false, revenue = 5_000_000))
        vm.onEvent(TaxOverviewUiEvent.OnRetry)
        assertFalse(vm.uiState.value.isEmpty)
        assertNotNull(vm.uiState.value.summary)
    }

    @Test
    fun `loi mang lan dau thi chan hien thi co nut thu lai, thu lai thanh cong thi het loi`() {
        coEvery { getSummary(2026) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.onEvent(TaxOverviewUiEvent.OnScreenResumed)
        assertEquals(TaxLoadError.Network, vm.uiState.value.loadError)
        assertNull(vm.uiState.value.summary)

        coEvery { getSummary(2026) } returns AppResult.Success(summary())
        vm.onEvent(TaxOverviewUiEvent.OnRetry)
        assertNull(vm.uiState.value.loadError)
        assertNotNull(vm.uiState.value.summary)
    }

    @Test
    fun `thieu bo luat la loi rieng, thieu goi la Entitlement`() {
        coEvery { getSummary(2026) } returns AppResult.Failure(apiError("TAX_RULE_SET_MISSING", 500))
        val vm = vm()
        vm.onEvent(TaxOverviewUiEvent.OnScreenResumed)
        assertEquals(TaxLoadError.RuleSetMissing, vm.uiState.value.loadError)

        coEvery { getSummary(2026) } returns AppResult.Failure(apiError("ENTITLEMENT_REQUIRED", 403))
        vm.onEvent(TaxOverviewUiEvent.OnRetry)
        assertEquals(TaxLoadError.Entitlement, vm.uiState.value.loadError)
    }

    @Test
    fun `lam moi that bai khi da co du lieu thi giu so cu va bao nhe`() = runTest {
        val vm = vm()
        vm.onEvent(TaxOverviewUiEvent.OnScreenResumed)
        coEvery { getSummary(2026) } returns AppResult.Failure(AppError.Network())
        vm.uiEffect.test {
            vm.onEvent(TaxOverviewUiEvent.OnScreenResumed)
            assertEquals(TaxOverviewUiEffect.ShowMessage(R.string.m11_err_network), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        assertNotNull(vm.uiState.value.summary)
        assertNull(vm.uiState.value.loadError)
        assertFalse(vm.uiState.value.isRefreshing)
    }

    @Test
    fun `doi nam bo so nam truoc, tai nam moi va nho nam trong SavedStateHandle`() {
        val handle = SavedStateHandle()
        coEvery { getSummary(2027) } returns AppResult.Success(summary(year = 2027))
        val vm = vm(handle = handle)
        vm.onEvent(TaxOverviewUiEvent.OnScreenResumed)
        vm.onEvent(TaxOverviewUiEvent.OnYearSelected(2027))
        assertEquals(2027, vm.uiState.value.year)
        assertEquals(2027, vm.uiState.value.summary?.taxYear)
        assertEquals(2027, handle.get<Int>(KEY_OVERVIEW_YEAR))
        coVerify { getSummary(2027) }
        // Khôi phục sau khi tiến trình bị thu hồi.
        assertEquals(2027, vm(handle = handle).uiState.value.year)
    }

    @Test
    fun `chon lai dung nam dang xem thi khong goi lai`() {
        val vm = vm()
        vm.onEvent(TaxOverviewUiEvent.OnScreenResumed)
        vm.onEvent(TaxOverviewUiEvent.OnYearSelected(2026))
        coVerify(exactly = 1) { getSummary(any()) }
    }

    @Test
    fun `luu ho so xong thi hien thong bao kem nam, hai loi tat di den ho so va to khai theo nam dang xem`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(TaxOverviewUiEvent.OnProfileSaved(2026))
            assertEquals(TaxOverviewUiEffect.ShowMessage(R.string.m11_prof_saved, 2026), awaitItem())
            vm.onEvent(TaxOverviewUiEvent.OnOpenProfile)
            assertEquals(TaxOverviewUiEffect.NavigateToProfile(2026), awaitItem())
            vm.onEvent(TaxOverviewUiEvent.OnOpenDeclarations)
            assertEquals(TaxOverviewUiEffect.NavigateToDeclarations(2026), awaitItem())
        }
    }

    @Test
    fun `mat quyen giua chung thi bo du lieu`() {
        val checker = taxChecker(view = true)
        val vm = vm(checker)
        vm.onEvent(TaxOverviewUiEvent.OnScreenResumed)
        assertNotNull(vm.uiState.value.summary)
        checker.update(emptyList())
        assertNull(vm.uiState.value.summary)
        assertTrue(vm.uiState.value.noPermission)
    }
}

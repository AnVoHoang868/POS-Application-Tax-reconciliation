package com.pos.tax.reconciliation.ui.feature.reconciliation.overview

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.reconciliation.ResultCounts
import com.pos.tax.reconciliation.domain.usecase.reconciliation.GetReconDashboardUseCase
import com.pos.tax.reconciliation.ui.feature.reconciliation.apiErr
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.PeriodFilter
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconIssue
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconPeriod
import com.pos.tax.reconciliation.ui.feature.reconciliation.dashboard
import com.pos.tax.reconciliation.ui.feature.reconciliation.dashboardAccount
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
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

/** M10-S2 Tổng quan: bốn trạng thái (tải, rỗng, lỗi, có số), kỳ lọc, điều hướng từ thẻ, ẩn theo quyền, chỉ đọc, mất mạng. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReconOverviewViewModelTest {

    private val getDashboard = mockk<GetReconDashboardUseCase>()
    private val clock = mockk<AppClock>()
    private val checker = PermissionChecker()

    // 2026-11-03 05:00 giờ Việt Nam.
    private val now = IsoDate.toMillis("2026-11-02T22:00:00Z")!!

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { clock.nowMillis() } returns now
        checker.update(listOf(Permissions.RECONCILIATION_MANAGE, Permissions.ACCOUNT_MANAGE))
        coEvery { getDashboard(any(), any()) } returns AppResult.Success(dashboard())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(handle: SavedStateHandle = SavedStateHandle()) = ReconOverviewViewModel(handle, checker, clock, getDashboard)

    private fun ReconOverviewViewModel.resume() = onEvent(ReconOverviewUiEvent.OnScreenResumed)

    // ------------------------------------------------------------ bốn trạng thái

    @Test
    fun `trang thai tai roi co so`() = runTest {
        val gate = CompletableDeferred<AppResult<com.pos.tax.reconciliation.domain.model.reconciliation.ReconDashboard>>()
        coEvery { getDashboard(any(), any()) } coAnswers { gate.await() }
        val vm = vm()
        vm.resume()
        assertTrue(vm.uiState.value.loading)
        assertNull(vm.uiState.value.dashboard)
        gate.complete(AppResult.Success(dashboard()))
        val s = vm.uiState.value
        assertFalse(s.loading)
        assertNull(s.error)
        assertEquals(27, s.dashboard?.counts?.matched)
        assertEquals(859_000L, s.dashboard?.pendingAmount)
        assertFalse(s.showEmpty)
    }

    @Test
    fun `mac dinh ky la Tat ca va khong gui from to`() = runTest {
        val vm = vm()
        vm.resume()
        assertEquals(ReconPeriod.ALL, vm.uiState.value.period.period)
        coVerify { getDashboard(null, null) }
    }

    @Test
    fun `trang thai rong khi chua nhap sao ke nao va chua co ket qua`() = runTest {
        coEvery { getDashboard(any(), any()) } returns AppResult.Success(
            dashboard(counts = ResultCounts(), unhandled = 0, pendingAmount = 0, accounts = listOf(dashboardAccount(last = null, overdue = true, statement = null, diff = null)))
        )
        val vm = vm()
        vm.resume()
        assertTrue(vm.uiState.value.showEmpty)
        assertFalse(vm.uiState.value.showFilterEmpty)
    }

    @Test
    fun `co loc ky ma khong co so lieu thi khong phai trang thai rong ma la rong co loc`() = runTest {
        val vm = vm()
        vm.resume()
        coEvery { getDashboard(any(), any()) } returns AppResult.Success(
            dashboard(counts = ResultCounts(), unhandled = 0, pendingAmount = 0)
        )
        vm.onEvent(ReconOverviewUiEvent.OnPeriodSelected(ReconPeriod.THIS_MONTH))
        val s = vm.uiState.value
        assertFalse(s.showEmpty)
        assertTrue(s.showFilterEmpty)
        vm.onEvent(ReconOverviewUiEvent.OnClearFilter)
        assertEquals(ReconPeriod.ALL, vm.uiState.value.period.period)
    }

    @Test
    fun `loi tai thay toan bo so bang khoi loi, khong giu so cu`() = runTest {
        val vm = vm()
        vm.resume()
        assertNotNull(vm.uiState.value.dashboard)
        coEvery { getDashboard(any(), any()) } returns AppResult.Failure(AppError.Network())
        vm.onEvent(ReconOverviewUiEvent.OnPeriodSelected(ReconPeriod.THIS_MONTH))
        val s = vm.uiState.value
        assertNull(s.dashboard)
        assertEquals(ReconIssue.NETWORK, s.error)
        assertFalse(s.loading)
    }

    @Test
    fun `thu lai sau loi tai thanh cong`() = runTest {
        coEvery { getDashboard(any(), any()) } returns AppResult.Failure(apiErr("INTERNAL_ERROR", 500))
        val vm = vm()
        vm.resume()
        assertEquals(ReconIssue.GENERIC, vm.uiState.value.error)
        coEvery { getDashboard(any(), any()) } returns AppResult.Success(dashboard())
        vm.onEvent(ReconOverviewUiEvent.OnRetry)
        assertNull(vm.uiState.value.error)
        assertNotNull(vm.uiState.value.dashboard)
    }

    @Test
    fun `quay lai tab thi lam moi nhung giu so cu den khi co so moi`() = runTest {
        val vm = vm()
        vm.resume()
        val gate = CompletableDeferred<AppResult<com.pos.tax.reconciliation.domain.model.reconciliation.ReconDashboard>>()
        coEvery { getDashboard(any(), any()) } coAnswers { gate.await() }
        vm.resume()
        assertNotNull("so cu van hien khi dang lam moi", vm.uiState.value.dashboard)
        assertFalse(vm.uiState.value.loading)
        gate.complete(AppResult.Success(dashboard(unhandled = 9)))
        assertEquals(9, vm.uiState.value.dashboard?.pendingCount)
    }

    @Test
    fun `co mang lai sau loi mang thi tu thu lai`() = runTest {
        coEvery { getDashboard(any(), any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.onEvent(ReconOverviewUiEvent.OnConnectivityChanged(false))
        vm.resume()
        assertEquals(ReconIssue.NETWORK, vm.uiState.value.error)
        coEvery { getDashboard(any(), any()) } returns AppResult.Success(dashboard())
        vm.onEvent(ReconOverviewUiEvent.OnConnectivityChanged(true))
        assertNotNull(vm.uiState.value.dashboard)
    }

    // ------------------------------------------------------------ kỳ lọc

    @Test
    fun `chon thang nay gui from den dau thang va to la hom nay theo gio Viet Nam`() = runTest {
        val vm = vm()
        vm.resume()
        vm.onEvent(ReconOverviewUiEvent.OnPeriodSelected(ReconPeriod.THIS_MONTH))
        coVerify { getDashboard("2026-11-01", "2026-11-03") }
        vm.onEvent(ReconOverviewUiEvent.OnPeriodSelected(ReconPeriod.LAST_30_DAYS))
        coVerify { getDashboard("2026-10-05", "2026-11-03") }
        assertEquals(VnDate(2026, 11, 3), vm.uiState.value.today)
    }

    @Test
    fun `khoang ngay tuy chon dung bang chon, Ap dung chi khi hop le`() = runTest {
        val vm = vm()
        vm.resume()
        vm.onEvent(ReconOverviewUiEvent.OnPeriodSelected(ReconPeriod.CUSTOM))
        assertNotNull(vm.uiState.value.periodDraft)
        assertEquals(ReconPeriod.ALL, vm.uiState.value.period.period)
        vm.onEvent(ReconOverviewUiEvent.OnApplyPeriod)
        assertNotNull("chua du hai dau thi van mo", vm.uiState.value.periodDraft)
        vm.onEvent(ReconOverviewUiEvent.OnDraftFromPicked(VnDate(2026, 10, 1)))
        vm.onEvent(ReconOverviewUiEvent.OnDraftToPicked(VnDate(2026, 10, 31)))
        vm.onEvent(ReconOverviewUiEvent.OnApplyPeriod)
        assertNull(vm.uiState.value.periodDraft)
        assertEquals(ReconPeriod.CUSTOM, vm.uiState.value.period.period)
        coVerify { getDashboard("2026-10-01", "2026-10-31") }
    }

    @Test
    fun `Den truoc Tu thi Ap dung mo`() = runTest {
        val vm = vm()
        vm.onEvent(ReconOverviewUiEvent.OnPeriodSelected(ReconPeriod.CUSTOM))
        vm.onEvent(ReconOverviewUiEvent.OnDraftFromPicked(VnDate(2026, 10, 20)))
        vm.onEvent(ReconOverviewUiEvent.OnDraftToPicked(VnDate(2026, 10, 1)))
        assertTrue(vm.uiState.value.periodDraft!!.orderError)
        vm.onEvent(ReconOverviewUiEvent.OnApplyPeriod)
        assertNotNull(vm.uiState.value.periodDraft)
        assertEquals(ReconPeriod.ALL, vm.uiState.value.period.period)
    }

    @Test
    fun `dong bang chon khoang ngay khong doi ky`() = runTest {
        val vm = vm()
        vm.onEvent(ReconOverviewUiEvent.OnPeriodSelected(ReconPeriod.CUSTOM))
        vm.onEvent(ReconOverviewUiEvent.OnDismissPeriodSheet)
        assertNull(vm.uiState.value.periodDraft)
    }

    @Test
    fun `ky da chon duoc giu khi tien trinh bi thu hoi`() = runTest {
        val handle = SavedStateHandle()
        val first = vm(handle)
        first.onEvent(ReconOverviewUiEvent.OnPeriodSelected(ReconPeriod.THIS_MONTH))
        val restored = vm(handle)
        assertEquals(PeriodFilter(ReconPeriod.THIS_MONTH), restored.uiState.value.period)
    }

    // ------------------------------------------------------------ điều hướng từ thẻ

    @Test
    fun `the Lech tien Chua khop Cho xu ly mo danh sach da loc va giu cung ky`() = runTest {
        val vm = vm()
        vm.resume()
        vm.onEvent(ReconOverviewUiEvent.OnPeriodSelected(ReconPeriod.THIS_MONTH))
        vm.uiEffect.test {
            vm.onEvent(ReconOverviewUiEvent.OnTileClicked(OverviewTile.DIFF))
            assertEquals(
                ReconOverviewUiEffect.NavigateToTodo(TodoLaunch("UNDERPAID,OVERPAID", "UNHANDLED", "2026-11-01", "2026-11-03")),
                awaitItem()
            )
            vm.onEvent(ReconOverviewUiEvent.OnTileClicked(OverviewTile.UNMATCHED))
            assertEquals(
                ReconOverviewUiEffect.NavigateToTodo(TodoLaunch("UNMATCHED", "UNHANDLED", "2026-11-01", "2026-11-03")),
                awaitItem()
            )
            vm.onEvent(ReconOverviewUiEvent.OnTileClicked(OverviewTile.PENDING))
            assertEquals(
                ReconOverviewUiEffect.NavigateToTodo(TodoLaunch(null, "UNHANDLED", "2026-11-01", "2026-11-03")),
                awaitItem()
            )
        }
    }

    @Test
    fun `ky Tat ca thi the khong gui from to`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(ReconOverviewUiEvent.OnTileClicked(OverviewTile.UNMATCHED))
            assertEquals(ReconOverviewUiEffect.NavigateToTodo(TodoLaunch("UNMATCHED", "UNHANDLED", null, null)), awaitItem())
        }
    }

    @Test
    fun `nhap sao ke va the lan nhap gan nhat mo luong nhap, chon san tai khoan`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(ReconOverviewUiEvent.OnImportClicked)
            assertEquals(ReconOverviewUiEffect.NavigateToImport(null), awaitItem())
            vm.onEvent(ReconOverviewUiEvent.OnAccountImportClicked("acc-9"))
            assertEquals(ReconOverviewUiEffect.NavigateToImport("acc-9"), awaitItem())
        }
    }

    @Test
    fun `chi doc hoac mat mang thi khong mo luong nhap`() = runTest {
        val vm = vm()
        vm.onEvent(ReconOverviewUiEvent.OnConnectivityChanged(false))
        vm.uiEffect.test {
            vm.onEvent(ReconOverviewUiEvent.OnImportClicked)
            vm.onEvent(ReconOverviewUiEvent.OnAccountImportClicked("acc-1"))
            expectNoEvents()
        }
        assertFalse(vm.uiState.value.importEnabled)
        assertEquals(ImportHint.OFFLINE, vm.uiState.value.importHint)
        vm.onEvent(ReconOverviewUiEvent.OnConnectivityChanged(true))
        checker.setSubscriptionReadOnly(true)
        assertTrue(vm.uiState.value.isReadOnly)
        assertFalse(vm.uiState.value.importEnabled)
        assertEquals(ImportHint.EXPIRED, vm.uiState.value.importHint)
        vm.uiEffect.test {
            vm.onEvent(ReconOverviewUiEvent.OnImportClicked)
            expectNoEvents()
        }
    }

    @Test
    fun `hang Chua thay tien ve cham duoc mo S4, ca khi thue bao het han hoac mat mang`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(ReconOverviewUiEvent.OnUnverifiedClicked)
            assertEquals(ReconOverviewUiEffect.NavigateToUnverified, awaitItem())
            // S4 chỉ đọc: chỉ đọc hay mất mạng không chặn việc mở (màn tự báo lỗi tải nếu không có mạng).
            checker.setSubscriptionReadOnly(true)
            vm.onEvent(ReconOverviewUiEvent.OnConnectivityChanged(false))
            vm.onEvent(ReconOverviewUiEvent.OnUnverifiedClicked)
            assertEquals(ReconOverviewUiEffect.NavigateToUnverified, awaitItem())
        }
    }

    @Test
    fun `khong co quyen doi soat thi hang Chua thay tien ve khong mo`() = runTest {
        checker.update(emptyList())
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(ReconOverviewUiEvent.OnUnverifiedClicked)
            expectNoEvents()
        }
    }

    @Test
    fun `lien ket Nhap tay mo S5 khi du dieu kien, khong mo khi chi doc hoac mat mang`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(ReconOverviewUiEvent.OnManualClicked)
            assertEquals(ReconOverviewUiEffect.NavigateToManual, awaitItem())
            vm.onEvent(ReconOverviewUiEvent.OnConnectivityChanged(false))
            vm.onEvent(ReconOverviewUiEvent.OnManualClicked)
            vm.onEvent(ReconOverviewUiEvent.OnConnectivityChanged(true))
            checker.setSubscriptionReadOnly(true)
            vm.onEvent(ReconOverviewUiEvent.OnManualClicked)
            expectNoEvents()
        }
    }

    @Test
    fun `lien ket Dieu chinh quy chi mo khi co account manage`() = runTest {
        val vm = vm()
        assertTrue(vm.uiState.value.canOpenAccounts)
        vm.uiEffect.test {
            vm.onEvent(ReconOverviewUiEvent.OnAdjustFundClicked)
            assertEquals(ReconOverviewUiEffect.NavigateToAccounts, awaitItem())
        }
        checker.update(listOf(Permissions.RECONCILIATION_MANAGE))
        assertFalse(vm.uiState.value.canOpenAccounts)
        vm.uiEffect.test {
            vm.onEvent(ReconOverviewUiEvent.OnAdjustFundClicked)
            expectNoEvents()
        }
    }

    // ------------------------------------------------------------ quyền, gói

    @Test
    fun `khong co quyen thi khong goi API`() = runTest {
        checker.update(listOf(Permissions.SALE_CREATE))
        val vm = vm()
        vm.resume()
        assertFalse(vm.uiState.value.canUse)
        coVerify(exactly = 0) { getDashboard(any(), any()) }
    }

    @Test
    fun `quyen nap muon thi tai ngay khi du quyen`() = runTest {
        checker.clear()
        val vm = vm()
        vm.resume()
        coVerify(exactly = 0) { getDashboard(any(), any()) }
        checker.update(listOf(Permissions.RECONCILIATION_MANAGE))
        coVerify(exactly = 1) { getDashboard(any(), any()) }
        assertNotNull(vm.uiState.value.dashboard)
    }

    @Test
    fun `BASIC, ENTITLEMENT_REQUIRED hien khoi goi khong ho tro, moi lan vao lai van goi lai`() = runTest {
        coEvery { getDashboard(any(), any()) } returns AppResult.Failure(apiErr("ENTITLEMENT_REQUIRED", 403))
        val vm = vm()
        vm.resume()
        assertTrue(vm.uiState.value.planUnsupported)
        assertFalse(vm.uiState.value.importEnabled)
        vm.resume()
        vm.onEvent(ReconOverviewUiEvent.OnRetry)
        coVerify(exactly = 3) { getDashboard(any(), any()) }
        assertTrue(vm.uiState.value.planUnsupported)
    }

    @Test
    fun `tu BASIC len TRIAL, vao lai tab nhan 200 thi xoa khoa va hien so`() = runTest {
        coEvery { getDashboard(any(), any()) } returns AppResult.Failure(apiErr("ENTITLEMENT_REQUIRED", 403))
        val vm = vm()
        vm.resume()
        assertTrue(vm.uiState.value.planUnsupported)
        coEvery { getDashboard(any(), any()) } returns AppResult.Success(dashboard())
        vm.resume()
        val s = vm.uiState.value
        assertFalse(s.planUnsupported)
        assertNotNull(s.dashboard)
        assertFalse(s.loading)
        assertTrue(s.importEnabled)
    }

    @Test
    fun `khoa goi khong dinh khi lan goi sau loi khac`() = runTest {
        coEvery { getDashboard(any(), any()) } returns AppResult.Failure(apiErr("ENTITLEMENT_REQUIRED", 403))
        val vm = vm()
        vm.resume()
        coEvery { getDashboard(any(), any()) } returns AppResult.Failure(AppError.Network())
        vm.resume()
        assertFalse(vm.uiState.value.planUnsupported)
        assertEquals(ReconIssue.NETWORK, vm.uiState.value.error)
    }

    @Test
    fun `het han thue bao, chi doc, van co du lieu, khong hien khoi goi khong ho tro`() = runTest {
        checker.setSubscriptionReadOnly(true)
        val vm = vm()
        vm.resume()
        val s = vm.uiState.value
        assertTrue(s.isReadOnly)
        assertFalse(s.planUnsupported)
        assertNotNull(s.dashboard)
        assertFalse(s.importEnabled)
        assertEquals(ImportHint.EXPIRED, s.importHint)
    }

    @Test
    fun `het han roi khoi phuc, nut nhap bat lai sau khi may chu tra 200`() = runTest {
        checker.setSubscriptionReadOnly(true)
        val vm = vm()
        vm.resume()
        assertFalse(vm.uiState.value.importEnabled)
        checker.setSubscriptionReadOnly(false)
        vm.resume()
        assertTrue(vm.uiState.value.importEnabled)
        assertNotNull(vm.uiState.value.dashboard)
    }

    @Test
    fun `het han va BASIC cung luc, khoi goi khong ho tro chi do server tra ENTITLEMENT_REQUIRED`() = runTest {
        checker.setSubscriptionReadOnly(true)
        coEvery { getDashboard(any(), any()) } returns AppResult.Failure(apiErr("ENTITLEMENT_REQUIRED", 403))
        val vm = vm()
        vm.resume()
        assertTrue(vm.uiState.value.planUnsupported)
        coEvery { getDashboard(any(), any()) } returns AppResult.Success(dashboard())
        vm.resume()
        assertFalse(vm.uiState.value.planUnsupported)
        assertTrue(vm.uiState.value.isReadOnly)
        assertNotNull(vm.uiState.value.dashboard)
    }

    @Test
    fun `PERMISSION_DENIED khi tai hien loi, khong giu so`() = runTest {
        coEvery { getDashboard(any(), any()) } returns AppResult.Failure(apiErr("PERMISSION_DENIED", 403))
        val vm = vm()
        vm.resume()
        assertEquals(ReconIssue.PERMISSION_DENIED, vm.uiState.value.error)
        assertNull(vm.uiState.value.dashboard)
    }
}

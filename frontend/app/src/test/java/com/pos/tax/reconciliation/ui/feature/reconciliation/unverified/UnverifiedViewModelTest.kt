package com.pos.tax.reconciliation.ui.feature.reconciliation.unverified

import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDashboard
import com.pos.tax.reconciliation.domain.model.reconciliation.UnverifiedPage
import com.pos.tax.reconciliation.domain.usecase.reconciliation.GetReconDashboardUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.GetUnverifiedPaymentsUseCase
import com.pos.tax.reconciliation.ui.feature.reconciliation.apiErr
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconIssue
import com.pos.tax.reconciliation.ui.feature.reconciliation.dashboard
import com.pos.tax.reconciliation.ui.feature.reconciliation.dashboardAccount
import com.pos.tax.reconciliation.ui.feature.reconciliation.unverifiedPayment
import io.mockk.coEvery
import io.mockk.coVerify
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

/** M10-S4: bốn trạng thái (tải, rỗng, lỗi, có dữ liệu), phân trang cursor, chỉ đọc, ẩn theo quyền, mở hóa đơn. */
@OptIn(ExperimentalCoroutinesApi::class)
class UnverifiedViewModelTest {

    private val getUnverified = mockk<GetUnverifiedPaymentsUseCase>()
    private val getDashboard = mockk<GetReconDashboardUseCase>()
    private val checker = PermissionChecker()

    private val page1 = UnverifiedPage(48, listOf(unverifiedPayment("p1"), unverifiedPayment("p2")), nextCursor = "c2")
    private val page2 = UnverifiedPage(48, listOf(unverifiedPayment("p3")), nextCursor = null)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        checker.update(listOf(Permissions.RECONCILIATION_MANAGE))
        coEvery { getUnverified(any()) } answers { AppResult.Success(if (firstArg<String?>() == null) page1 else page2) }
        coEvery { getDashboard(any(), any()) } returns AppResult.Success(dashboard())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm() = UnverifiedViewModel(checker, getUnverified, getDashboard)

    private fun UnverifiedViewModel.resume() = onEvent(UnverifiedUiEvent.OnScreenResumed)

    // ------------------------------------------------------------ bốn trạng thái

    @Test
    fun `dang tai roi co du lieu va gio an han tu may chu`() = runTest {
        val gate = CompletableDeferred<AppResult<UnverifiedPage>>()
        coEvery { getUnverified(any()) } coAnswers { gate.await() }
        val vm = vm()
        vm.resume()
        assertTrue(vm.uiState.value.loading)
        assertTrue(vm.uiState.value.items.isEmpty())
        gate.complete(AppResult.Success(UnverifiedPage(72, page1.items, "c2")))
        val s = vm.uiState.value
        assertFalse(s.loading)
        assertEquals(2, s.items.size)
        assertEquals(72, s.graceHours)
        assertTrue(s.hasMore)
        assertFalse(s.isEmpty)
        assertNull(s.loadError)
    }

    @Test
    fun `rong thi hien trang thai rong, khong co hanh dong ghi`() = runTest {
        coEvery { getUnverified(any()) } returns AppResult.Success(UnverifiedPage(48, emptyList(), null))
        val vm = vm()
        vm.resume()
        val s = vm.uiState.value
        assertTrue(s.isEmpty)
        assertFalse(s.loading)
        assertFalse(s.hasMore)
    }

    @Test
    fun `loi mang hien khoi loi co Thu lai, Thu lai thanh cong thi co du lieu`() = runTest {
        coEvery { getUnverified(any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.resume()
        assertEquals(ReconIssue.NETWORK, vm.uiState.value.loadError)
        assertFalse(vm.uiState.value.loading)
        assertFalse(vm.uiState.value.isEmpty)
        coEvery { getUnverified(any()) } returns AppResult.Success(page1)
        vm.onEvent(UnverifiedUiEvent.OnRetry)
        assertNull(vm.uiState.value.loadError)
        assertEquals(2, vm.uiState.value.items.size)
    }

    @Test
    fun `loi 500 la loi chung co the thu lai`() = runTest {
        coEvery { getUnverified(any()) } returns AppResult.Failure(apiErr("INTERNAL_ERROR", 500))
        val vm = vm()
        vm.resume()
        assertEquals(ReconIssue.GENERIC, vm.uiState.value.loadError)
    }

    // ------------------------------------------------------------ phân trang

    @Test
    fun `tai trang sau noi them, het cursor thi dung`() = runTest {
        val vm = vm()
        vm.resume()
        vm.onEvent(UnverifiedUiEvent.OnLoadMore)
        val s = vm.uiState.value
        assertEquals(listOf("p1", "p2", "p3"), s.items.map { it.paymentId })
        assertFalse(s.hasMore)
        coVerify(exactly = 1) { getUnverified("c2") }
        vm.onEvent(UnverifiedUiEvent.OnLoadMore)
        coVerify(exactly = 1) { getUnverified("c2") }
    }

    @Test
    fun `trang sau loi thi giu du lieu va hien Thu lai o chan danh sach`() = runTest {
        val vm = vm()
        vm.resume()
        coEvery { getUnverified("c2") } returns AppResult.Failure(AppError.Network())
        vm.onEvent(UnverifiedUiEvent.OnLoadMore)
        var s = vm.uiState.value
        assertTrue(s.loadMoreError)
        assertEquals(2, s.items.size)
        assertFalse(s.loadingMore)
        // Không tự gọi lại khi đang ở trạng thái lỗi trang sau.
        vm.onEvent(UnverifiedUiEvent.OnLoadMore)
        coVerify(exactly = 1) { getUnverified("c2") }
        coEvery { getUnverified("c2") } returns AppResult.Success(page2)
        vm.onEvent(UnverifiedUiEvent.OnRetryLoadMore)
        s = vm.uiState.value
        assertFalse(s.loadMoreError)
        assertEquals(3, s.items.size)
    }

    @Test
    fun `quay lai man hinh thi tai lai ma khong nhay khung xuong`() = runTest {
        val vm = vm()
        vm.resume()
        coEvery { getUnverified(any()) } returns AppResult.Success(UnverifiedPage(48, listOf(unverifiedPayment("p9")), null))
        vm.resume()
        val s = vm.uiState.value
        assertFalse(s.loading)
        assertEquals(listOf("p9"), s.items.map { it.paymentId })
    }

    // ------------------------------------------------------------ quyền, gói

    @Test
    fun `khong co quyen doi soat thi khong goi API`() = runTest {
        checker.update(emptyList())
        val vm = vm()
        vm.resume()
        assertFalse(vm.uiState.value.canUse)
        coVerify(exactly = 0) { getUnverified(any()) }
    }

    @Test
    fun `quyen nap muon thi tai ngay khi du quyen`() = runTest {
        checker.clear()
        val vm = vm()
        vm.resume()
        assertFalse(vm.uiState.value.permissionsLoaded)
        coVerify(exactly = 0) { getUnverified(any()) }
        checker.update(listOf(Permissions.RECONCILIATION_MANAGE))
        assertEquals(2, vm.uiState.value.items.size)
    }

    @Test
    fun `ENTITLEMENT_REQUIRED thay toan man bang goi khong ho tro`() = runTest {
        coEvery { getUnverified(any()) } returns AppResult.Failure(apiErr("ENTITLEMENT_REQUIRED", 403))
        val vm = vm()
        vm.resume()
        val s = vm.uiState.value
        assertTrue(s.planUnsupported)
        assertFalse(s.loading)
        assertFalse(s.importEnabled)
    }

    @Test
    fun `khoa goi khong dinh, vao lai nhan 200 thi hien danh sach`() = runTest {
        coEvery { getUnverified(any()) } returns AppResult.Failure(apiErr("ENTITLEMENT_REQUIRED", 403))
        val vm = vm()
        vm.resume()
        assertTrue(vm.uiState.value.planUnsupported)
        coEvery { getUnverified(any()) } returns AppResult.Success(page2)
        vm.resume()
        assertFalse(vm.uiState.value.planUnsupported)
        assertFalse(vm.uiState.value.loading)
    }

    @Test
    fun `PERMISSION_DENIED dong man hinh`() = runTest {
        coEvery { getUnverified(any()) } returns AppResult.Failure(apiErr("PERMISSION_DENIED", 403))
        val vm = vm()
        vm.uiEffect.test {
            vm.resume()
            assertEquals(UnverifiedUiEffect.Close, awaitItem())
        }
        assertFalse(vm.uiState.value.loading)
    }

    // ------------------------------------------------------------ điều hướng

    @Test
    fun `mo hoa don di toi route hoa don M5, ma rong thi bo qua`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(UnverifiedUiEvent.OnOpenInvoice("inv-p1"))
            assertEquals(UnverifiedUiEffect.NavigateToInvoice("inv-p1"), awaitItem())
            vm.onEvent(UnverifiedUiEvent.OnOpenInvoice(""))
            expectNoEvents()
        }
    }

    @Test
    fun `nhap sao ke chi mo khi co quyen, co mang, thue bao con hieu luc`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(UnverifiedUiEvent.OnImportClicked)
            assertEquals(UnverifiedUiEffect.NavigateToImport, awaitItem())
            vm.onEvent(UnverifiedUiEvent.OnConnectivityChanged(false))
            vm.onEvent(UnverifiedUiEvent.OnImportClicked)
            vm.onEvent(UnverifiedUiEvent.OnConnectivityChanged(true))
            checker.setSubscriptionReadOnly(true)
            vm.onEvent(UnverifiedUiEvent.OnImportClicked)
            expectNoEvents()
        }
        assertFalse(vm.uiState.value.importEnabled)
    }

    @Test
    fun `xem van duoc khi thue bao het han hoac mat mang`() = runTest {
        checker.setSubscriptionReadOnly(true)
        val vm = vm()
        vm.onEvent(UnverifiedUiEvent.OnConnectivityChanged(false))
        vm.resume()
        assertTrue(vm.uiState.value.isReadOnly)
        assertFalse(vm.uiState.value.isOnline)
        assertEquals(2, vm.uiState.value.items.size)
    }

    // ------------------------------------------------------------ dòng "Sao kê nhập gần nhất"

    @Test
    fun `dong sao ke gan nhat lay tu tong quan, loi tong quan thi an dong nay`() = runTest {
        val vm = vm()
        vm.resume()
        assertNotNull(vm.uiState.value.lastImport)
        assertEquals("2026-11-01T08:00:00+07:00", vm.uiState.value.lastImport?.iso)
        assertFalse(vm.uiState.value.lastImport!!.stale)
        coEvery { getDashboard(any(), any()) } returns AppResult.Failure(AppError.Network())
        vm.resume()
        assertNull(vm.uiState.value.lastImport)
        assertEquals(2, vm.uiState.value.items.size)
    }

    @Test
    fun `lastImportOf chon lan nhap moi nhat va canh bao khi co tai khoan qua han hoac chua nhap`() {
        val d: ReconDashboard = dashboard(
            accounts = listOf(
                dashboardAccount("a", last = "2026-10-01T08:00:00+07:00", overdue = true),
                dashboardAccount("b", last = "2026-11-02T08:00:00+07:00")
            )
        )
        val info = UnverifiedViewModel.lastImportOf(d)!!
        assertEquals("2026-11-02T08:00:00+07:00", info.iso)
        assertTrue(info.stale)
        val never = UnverifiedViewModel.lastImportOf(dashboard(accounts = listOf(dashboardAccount("a", last = null))))!!
        assertNull(never.iso)
        assertTrue(never.stale)
        assertNull(UnverifiedViewModel.lastImportOf(dashboard(accounts = emptyList())))
    }

    // ------------------------------------------------------------ nhãn quá hạn

    @Test
    fun `nhan qua han - duoi 24 gio theo gio, tu 24 gio theo ngay lam tron xuong`() {
        assertEquals(OverdueLabel(0, inDays = false), OverdueLabel.of(0))
        assertEquals(OverdueLabel(6, inDays = false), OverdueLabel.of(6))
        assertEquals(OverdueLabel(23, inDays = false), OverdueLabel.of(23))
        assertEquals(OverdueLabel(1, inDays = true), OverdueLabel.of(24))
        assertEquals(OverdueLabel(2, inDays = true), OverdueLabel.of(71))
        assertEquals(OverdueLabel(0, inDays = false), OverdueLabel.of(-5))
    }
}

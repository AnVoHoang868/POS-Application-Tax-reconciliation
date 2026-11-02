package com.pos.tax.reconciliation.ui.feature.cashbook.report

import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookErrorCode
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetCashbookAccountOptionsUseCase
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetCashbookReportUseCase
import com.pos.tax.reconciliation.ui.feature.cashbook.LoadState
import com.pos.tax.reconciliation.ui.feature.cashbook.accountOption
import com.pos.tax.reconciliation.ui.feature.cashbook.apiError
import com.pos.tax.reconciliation.ui.feature.cashbook.fakeClock
import com.pos.tax.reconciliation.ui.feature.cashbook.report
import com.pos.tax.reconciliation.ui.feature.cashbook.reportLine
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

/** M9-S6: báo cáo sổ quỹ, quyền theo can_view_balances, kỳ tối đa 366 ngày, as_of và cursor. */
@OptIn(ExperimentalCoroutinesApi::class)
class CashbookReportViewModelTest {

    private val getReport = mockk<GetCashbookReportUseCase>()
    private val getAccounts = mockk<GetCashbookAccountOptionsUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getReport(any(), any(), any(), any()) } returns AppResult.Success(report(listOf(reportLine())))
        coEvery { getAccounts(any()) } returns AppResult.Success(listOf(accountOption("a1"), accountOption("a2", "VCB")))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun checker(viewer: Boolean, vararg flags: String = arrayOf(Permissions.CASHBOOK_WRITE)) =
        PermissionChecker().apply { update(flags.toList(), canViewBalances = viewer) }

    private fun vm(perms: PermissionChecker = checker(viewer = true), handle: androidx.lifecycle.SavedStateHandle = androidx.lifecycle.SavedStateHandle()) =
        CashbookReportViewModel(handle, perms, fakeClock(), getReport, getAccounts)

    @Test
    fun `STAFF duoc cap cashbook write nhung khong can_view_balances thi khong co quyen va khong goi API nao`() {
        val vm = vm(checker(viewer = false))
        assertTrue(vm.uiState.value.noPermission)
        vm.onEvent(CashbookReportUiEvent.OnScreenResumed)
        vm.onEvent(CashbookReportUiEvent.OnRetry)
        vm.onEvent(CashbookReportUiEvent.OnAccountSelected("a1"))
        vm.onEvent(CashbookReportUiEvent.OnPeriodSelected(ReportPeriod.TODAY))
        coVerify(exactly = 0) { getReport(any(), any(), any(), any()) }
        coVerify(exactly = 0) { getAccounts(any()) }
    }

    @Test
    fun `nguoi co can_view_balances nhung thieu cashbook write cung khong xem duoc`() {
        val vm = vm(checker(true, Permissions.SALE_CREATE))
        assertTrue(vm.uiState.value.noPermission)
    }

    @Test
    fun `MANAGER va ADMIN co can_view_balances tai bao cao Thang nay tat ca tai khoan`() {
        val vm = vm()
        vm.onEvent(CashbookReportUiEvent.OnScreenResumed)
        val s = vm.uiState.value
        assertFalse(s.noPermission)
        assertEquals(VnDate(2026, 10, 1), s.from)
        assertEquals(VnDate(2026, 10, 28), s.to)
        assertNull(s.accountId)
        coVerify { getReport(null, "2026-10-01", "2026-10-28", null) }
        // Bốn thẻ lấy nguyên từ phản hồi, không tự tính lại (cố ý số không khớp công thức để chắc chắn).
        assertEquals(5_000_000L, s.report?.openingBalance)
        assertEquals(300_000L, s.report?.totalIn)
        assertEquals(3_500_000L, s.report?.totalOut)
        assertEquals(1_800_000L, s.report?.closingBalance)
        assertEquals(LoadState.Loaded, s.accountsState)
        coVerify { getAccounts(true) }
    }

    @Test
    fun `ky khong co dong thi bon the van hien va co trang thai rong`() {
        coEvery { getReport(any(), any(), any(), any()) } returns AppResult.Success(
            report(emptyList(), opening = 1_000, totalIn = 0, totalOut = 0, closing = 1_000)
        )
        val vm = vm()
        vm.onEvent(CashbookReportUiEvent.OnScreenResumed)
        val s = vm.uiState.value
        assertTrue(s.isEmptyPeriod)
        assertEquals(1_000L, s.report?.openingBalance)
        assertEquals(1_000L, s.report?.closingBalance)
    }

    @Test
    fun `loi tai THAY ca the va danh sach, khong giu so cu`() {
        val vm = vm()
        vm.onEvent(CashbookReportUiEvent.OnScreenResumed)
        assertNotNull(vm.uiState.value.report)
        coEvery { getReport(any(), any(), any(), any()) } returns AppResult.Failure(AppError.Network())
        vm.onEvent(CashbookReportUiEvent.OnPeriodSelected(ReportPeriod.TODAY))
        val s = vm.uiState.value
        assertNull(s.report)
        assertTrue(s.lines.isEmpty())
        assertEquals(R.string.m9_err_network, s.loadErrorRes)
        assertFalse(s.isLoading)

        coEvery { getReport(any(), any(), any(), any()) } returns AppResult.Success(report(listOf(reportLine())))
        vm.onEvent(CashbookReportUiEvent.OnRetry)
        assertNotNull(vm.uiState.value.report)
        assertNull(vm.uiState.value.loadErrorRes)
    }

    @Test
    fun `doi tai khoan va ky goi API dung tham so`() {
        val vm = vm()
        vm.onEvent(CashbookReportUiEvent.OnScreenResumed)
        vm.onEvent(CashbookReportUiEvent.OnAccountSelected("a2"))
        coVerify { getReport("a2", "2026-10-01", "2026-10-28", null) }
        vm.onEvent(CashbookReportUiEvent.OnPeriodSelected(ReportPeriod.LAST_MONTH))
        coVerify { getReport("a2", "2026-09-01", "2026-09-30", null) }
        vm.onEvent(CashbookReportUiEvent.OnPeriodSelected(ReportPeriod.TODAY))
        coVerify { getReport("a2", "2026-10-28", "2026-10-28", null) }
        assertTrue(vm.uiState.value.showBalanceAfter) // một tài khoản mới hiện "Số dư sau"
        vm.onEvent(CashbookReportUiEvent.OnAccountSelected(null))
        assertFalse(vm.uiState.value.showBalanceAfter)
    }

    @Test
    fun `ky toi da 366 ngay, 367 ngay bi chan va khong goi API`() {
        val vm = vm()
        vm.onEvent(CashbookReportUiEvent.OnScreenResumed)
        vm.onEvent(CashbookReportUiEvent.OnPeriodSelected(ReportPeriod.CUSTOM))
        // 2025-10-28 .. 2026-10-28 = 366 ngày (2026-02 không nhuận): hợp lệ
        vm.onEvent(CashbookReportUiEvent.OnDraftFromChanged(VnDate(2025, 10, 28)))
        vm.onEvent(CashbookReportUiEvent.OnDraftToChanged(VnDate(2026, 10, 28)))
        assertEquals(365L + 1, VnDate.inclusiveDays(VnDate(2025, 10, 28), VnDate(2026, 10, 28)))
        assertNull(vm.uiState.value.periodError)

        // Lùi một ngày: 367 ngày, bị chặn dưới ô "Đến ngày".
        vm.onEvent(CashbookReportUiEvent.OnDraftFromChanged(VnDate(2025, 10, 27)))
        assertEquals(R.string.m9_rpt_period_err_range, vm.uiState.value.periodError)
        vm.onEvent(CashbookReportUiEvent.OnApplyCustomRange)
        assertEquals(ReportPeriod.THIS_MONTH, vm.uiState.value.period)
        coVerify(exactly = 1) { getReport(any(), any(), any(), any()) } // chỉ lần tải đầu
    }

    @Test
    fun `quy tac ky 366 ngay va ngay Den xa nhat`() {
        assertNull(ReportPeriodRules.validate(VnDate(2026, 1, 1), VnDate(2026, 1, 1)))
        assertNull(ReportPeriodRules.validate(VnDate(2026, 1, 1), VnDate(2026, 12, 31))) // 365 ngày
        assertNull(ReportPeriodRules.validate(VnDate(2024, 1, 1), VnDate(2024, 12, 31))) // 366 ngày (năm nhuận)
        assertEquals(R.string.m9_rpt_period_err_range, ReportPeriodRules.validate(VnDate(2024, 1, 1), VnDate(2025, 1, 1)))
        assertEquals(R.string.m9_rpt_period_err_order, ReportPeriodRules.validate(VnDate(2026, 5, 2), VnDate(2026, 5, 1)))
        assertEquals(R.string.m9_rpt_period_err_order, ReportPeriodRules.validate(null, VnDate(2026, 5, 1)))
        val today = VnDate(2026, 10, 28)
        assertEquals(VnDate(2026, 10, 28), ReportPeriodRules.latestTo(VnDate(2026, 1, 1), today)) // không vượt hôm nay
        assertEquals(VnDate(2026, 1, 1), ReportPeriodRules.latestTo(VnDate(2025, 1, 1), today)) // Từ + 365 ngày: kỳ đúng 366 ngày
    }

    @Test
    fun `ky hop le duoc ap dung`() {
        val vm = vm()
        vm.onEvent(CashbookReportUiEvent.OnScreenResumed)
        vm.onEvent(CashbookReportUiEvent.OnPeriodSelected(ReportPeriod.CUSTOM))
        vm.onEvent(CashbookReportUiEvent.OnDraftFromChanged(VnDate(2026, 3, 1)))
        vm.onEvent(CashbookReportUiEvent.OnDraftToChanged(VnDate(2026, 3, 31)))
        vm.onEvent(CashbookReportUiEvent.OnApplyCustomRange)
        assertEquals(ReportPeriod.CUSTOM, vm.uiState.value.period)
        coVerify { getReport(null, "2026-03-01", "2026-03-31", null) }
        assertNull(vm.uiState.value.sheet)
    }

    @Test
    fun `may chu van tra REPORT_RANGE_TOO_LARGE thi giu ky cu va bao duoi o Den ngay`() {
        val vm = vm()
        vm.onEvent(CashbookReportUiEvent.OnScreenResumed)
        vm.onEvent(CashbookReportUiEvent.OnPeriodSelected(ReportPeriod.CUSTOM))
        vm.onEvent(CashbookReportUiEvent.OnDraftFromChanged(VnDate(2026, 3, 1)))
        vm.onEvent(CashbookReportUiEvent.OnDraftToChanged(VnDate(2026, 3, 31)))
        coEvery { getReport(null, "2026-03-01", "2026-03-31", null) } returns AppResult.Failure(
            apiError(CashbookErrorCode.REPORT_RANGE_TOO_LARGE, 400, mapOf("max_days" to 366.0))
        )
        vm.onEvent(CashbookReportUiEvent.OnApplyCustomRange)
        val s = vm.uiState.value
        assertEquals(ReportPeriod.THIS_MONTH, s.period)
        assertEquals(VnDate(2026, 10, 1), s.from)
        assertEquals(R.string.m9_rpt_period_err_range, s.periodError)
        assertEquals(ReportSheet.PERIOD, s.sheet)
        assertNotNull(s.report) // đã tải lại kỳ cũ
    }

    @Test
    fun `phan trang cursor giu nguyen bon the, noi tiep dong, khong lap`() {
        coEvery { getReport(any(), any(), any(), null) } returns AppResult.Success(
            report(listOf(reportLine("r1"), reportLine("r2")), next = "cur-2", total = 3, totalIn = 111)
        )
        coEvery { getReport(any(), any(), any(), "cur-2") } returns AppResult.Success(
            report(listOf(reportLine("r3")), next = null, total = 3, totalIn = 999) // trang sau có số khác: phải bị bỏ qua
        )
        val vm = vm()
        vm.onEvent(CashbookReportUiEvent.OnScreenResumed)
        vm.onEvent(CashbookReportUiEvent.OnLoadMore)
        vm.onEvent(CashbookReportUiEvent.OnLoadMore)
        val s = vm.uiState.value
        assertEquals(listOf("r1", "r2", "r3"), s.lines.map { it.id })
        assertEquals(111L, s.report?.totalIn)
        assertNull(s.nextCursor)
        coVerify(exactly = 1) { getReport(any(), any(), any(), "cur-2") }
    }

    @Test
    fun `loi tai tiep giu dong da tai va thu lai duoc`() {
        coEvery { getReport(any(), any(), any(), null) } returns AppResult.Success(report(listOf(reportLine("r1")), next = "cur-2", total = 2))
        coEvery { getReport(any(), any(), any(), "cur-2") } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.onEvent(CashbookReportUiEvent.OnScreenResumed)
        vm.onEvent(CashbookReportUiEvent.OnLoadMore)
        assertTrue(vm.uiState.value.loadMoreError)
        assertEquals(1, vm.uiState.value.lines.size)
        coEvery { getReport(any(), any(), any(), "cur-2") } returns AppResult.Success(report(listOf(reportLine("r2")), next = null, total = 2))
        vm.onEvent(CashbookReportUiEvent.OnRetryLoadMore)
        assertEquals(2, vm.uiState.value.lines.size)
    }

    @Test
    fun `tai khoan khong con 404 thi ve tat ca tai khoan kem thong bao`() = runTest {
        val vm = vm()
        vm.onEvent(CashbookReportUiEvent.OnScreenResumed)
        coEvery { getReport("a9", any(), any(), any()) } returns AppResult.Failure(apiError(CashbookErrorCode.NOT_FOUND, 404))
        vm.uiEffect.test {
            vm.onEvent(CashbookReportUiEvent.OnAccountSelected("a9"))
            assertEquals(CashbookReportUiEffect.ShowMessage(R.string.m9_rpt_account_not_found), awaitItem())
        }
        assertNull(vm.uiState.value.accountId)
        assertNotNull(vm.uiState.value.report)
    }

    @Test
    fun `PERMISSION_DENIED tu may chu chuyen sang man khong co quyen`() {
        coEvery { getReport(any(), any(), any(), any()) } returns AppResult.Failure(apiError(CashbookErrorCode.PERMISSION_DENIED, 403))
        val vm = vm()
        vm.onEvent(CashbookReportUiEvent.OnScreenResumed)
        assertTrue(vm.uiState.value.noPermission)
    }

    @Test
    fun `chuyen quy chi hien chu thich khi xem tat ca tai khoan va co chuyen quy`() {
        val withTransfer = report(listOf(reportLine())).copy(
            breakdown = listOf(com.pos.tax.reconciliation.domain.model.cashbook.ReportBreakdown("TRANSFER_OUT", 0, 2_000_000, 1))
        )
        coEvery { getReport(any(), any(), any(), any()) } returns AppResult.Success(withTransfer)
        val vm = vm()
        vm.onEvent(CashbookReportUiEvent.OnScreenResumed)
        assertTrue(vm.uiState.value.showTransferNote)
        vm.onEvent(CashbookReportUiEvent.OnAccountSelected("a1"))
        assertFalse(vm.uiState.value.showTransferNote)
    }

    // ---- CR-M9-03: theo cờ quyền mới nhất ----

    @Test
    fun `co can_view_balances ve sau thi bo trang thai khong quyen va tai bao cao`() {
        val perms = checker(viewer = false)
        val vm = vm(perms)
        vm.onEvent(CashbookReportUiEvent.OnScreenResumed)
        assertTrue(vm.uiState.value.noPermission)
        coVerify(exactly = 0) { getReport(any(), any(), any(), any()) }

        perms.update(listOf(Permissions.CASHBOOK_WRITE), canViewBalances = true)
        assertFalse(vm.uiState.value.noPermission)
        vm.onEvent(CashbookReportUiEvent.OnScreenResumed)
        assertNotNull(vm.uiState.value.report)
        coVerify(exactly = 1) { getReport(any(), any(), any(), any()) }
    }

    @Test
    fun `mat can_view_balances giua chung thi xoa so lieu va khoa man hinh`() {
        val perms = checker(viewer = true)
        val vm = vm(perms)
        vm.onEvent(CashbookReportUiEvent.OnScreenResumed)
        assertNotNull(vm.uiState.value.report)
        perms.update(listOf(Permissions.CASHBOOK_WRITE), canViewBalances = false)
        val s = vm.uiState.value
        assertTrue(s.noPermission)
        assertNull(s.report)
        assertTrue(s.lines.isEmpty())
    }

    @Test
    fun `ky va tai khoan giu qua viec tien trinh bi thu hoi`() {
        val h = androidx.lifecycle.SavedStateHandle()
        val vm1 = vm(handle = h)
        vm1.onEvent(CashbookReportUiEvent.OnScreenResumed)
        vm1.onEvent(CashbookReportUiEvent.OnAccountSelected("a2"))
        vm1.onEvent(CashbookReportUiEvent.OnPeriodSelected(ReportPeriod.LAST_MONTH))
        val s = vm(handle = h).uiState.value
        assertEquals("a2", s.accountId)
        assertEquals(ReportPeriod.LAST_MONTH, s.period)
        assertEquals(VnDate(2026, 9, 1), s.from)
        assertEquals(VnDate(2026, 9, 30), s.to)
    }

    // ---- APP-BUG-01: am kill, quyền chưa nạp lúc mở màn ----

    @Test
    fun `quyen chua nap thi khong ket luan khong quyen, khong goi API, nap xong thi tai bao cao`() {
        val perms = PermissionChecker()
        val vm = vm(perms)
        assertFalse(vm.uiState.value.noPermission)
        vm.onEvent(CashbookReportUiEvent.OnScreenResumed)
        coVerify(exactly = 0) { getReport(any(), any(), any(), any()) }
        perms.update(listOf(Permissions.CASHBOOK_WRITE), canViewBalances = true)
        assertFalse(vm.uiState.value.noPermission)
        assertNotNull(vm.uiState.value.report)
        coVerify(exactly = 1) { getReport(null, "2026-10-01", "2026-10-28", null) }
        coVerify(exactly = 1) { getAccounts(true) }
    }

    @Test
    fun `quyen chua nap roi nap STAFF khong can_view_balances thi bao khong co quyen va khong goi API`() {
        val perms = PermissionChecker()
        val vm = vm(perms)
        vm.onEvent(CashbookReportUiEvent.OnScreenResumed)
        perms.update(listOf(Permissions.CASHBOOK_WRITE), canViewBalances = false)
        assertTrue(vm.uiState.value.noPermission)
        coVerify(exactly = 0) { getReport(any(), any(), any(), any()) }
    }
}

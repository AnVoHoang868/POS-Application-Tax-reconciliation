package com.pos.tax.reconciliation.ui.feature.reconciliation.todo

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.reconciliation.ProcessingStatus
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconFilter
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconPage
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.domain.usecase.reconciliation.GetReconListUseCase
import com.pos.tax.reconciliation.ui.feature.reconciliation.apiErr
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.PeriodFilter
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconIssue
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconPeriod
import com.pos.tax.reconciliation.ui.feature.reconciliation.listItem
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** M10-S3 danh sách: hai tab, lọc kết quả và kỳ, phân trang cursor, bốn trạng thái, bộ lọc ban đầu từ route. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReconTodoViewModelTest {

    private val getList = mockk<GetReconListUseCase>()
    private val clock = mockk<AppClock>()
    private val checker = PermissionChecker()
    private val calls = mutableListOf<Pair<ReconFilter, String?>>()

    private val now = IsoDate.toMillis("2026-11-02T22:00:00Z")!! // 2026-11-03 05:00 giờ Việt Nam

    private val page1 = ReconPage(listOf(listItem("r1"), listItem("r2")), nextCursor = "c2")
    private val page2 = ReconPage(listOf(listItem("r3")), nextCursor = null)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { clock.nowMillis() } returns now
        checker.update(listOf(Permissions.RECONCILIATION_MANAGE))
        coEvery { getList(any(), any()) } answers {
            calls += firstArg<ReconFilter>() to secondArg<String?>()
            AppResult.Success(if (secondArg<String?>() == null) page1 else page2)
        }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(handle: SavedStateHandle = SavedStateHandle()) = ReconTodoViewModel(handle, checker, clock, getList)

    private fun ReconTodoViewModel.resume() = onEvent(ReconTodoUiEvent.OnScreenResumed)

    // ------------------------------------------------------------ bộ lọc ban đầu

    @Test
    fun `mac dinh Chua xu ly, moi ket qua, ky Tat ca, gui processing_status UNHANDLED`() = runTest {
        val vm = vm()
        vm.resume()
        val f = calls.single().first
        assertEquals(setOf(ProcessingStatus.UNHANDLED), f.statuses)
        assertTrue(f.results.isEmpty())
        assertNull(f.fromIso)
        assertNull(f.toIso)
        assertEquals(TodoTab.PENDING, vm.uiState.value.filter.tab)
    }

    @Test
    fun `bo loc ban dau tu the tong quan trong route`() = runTest {
        val handle = SavedStateHandle(mapOf(ARG_TODO_RESULT to "UNDERPAID,OVERPAID", ARG_TODO_STATUS to "UNHANDLED", ARG_TODO_FROM to "2026-11-01", ARG_TODO_TO to "2026-11-03"))
        val vm = vm(handle)
        vm.resume()
        val f = calls.single().first
        assertEquals(setOf(ReconResult.UNDERPAID, ReconResult.OVERPAID), f.results)
        assertEquals("2026-11-01", f.fromIso)
        assertEquals("2026-11-03", f.toIso)
        assertEquals(ResultFilter.DIFF, vm.uiState.value.filter.result)
    }

    @Test
    fun `route dung thang tab Da xu ly gui RESOLVED va IGNORED`() = runTest {
        val vm = vm(SavedStateHandle(mapOf(ARG_TODO_STATUS to "RESOLVED")))
        vm.resume()
        assertEquals(setOf(ProcessingStatus.RESOLVED, ProcessingStatus.IGNORED), calls.single().first.statuses)
    }

    @Test
    fun `tham so route sai thi dung mac dinh, khong vo`() = runTest {
        val vm = vm(SavedStateHandle(mapOf(ARG_TODO_RESULT to "RAC", ARG_TODO_FROM to "khong-phai-ngay", ARG_TODO_TO to "2026-11-03")))
        vm.resume()
        val f = calls.single().first
        assertTrue(f.results.isEmpty())
        assertNull(f.fromIso)
    }

    @Test
    fun `ngay den truoc ngay tu trong route thi bo qua ky`() = runTest {
        val vm = vm(SavedStateHandle(mapOf(ARG_TODO_FROM to "2026-11-05", ARG_TODO_TO to "2026-11-01")))
        assertTrue(vm.uiState.value.filter.period.isDefault)
    }

    // ------------------------------------------------------------ bốn trạng thái

    @Test
    fun `dang tai roi co danh sach`() = runTest {
        val gate = CompletableDeferred<AppResult<ReconPage>>()
        coEvery { getList(any(), any()) } coAnswers { gate.await() }
        val vm = vm()
        vm.resume()
        assertTrue(vm.uiState.value.loading)
        assertTrue(vm.uiState.value.items.isEmpty())
        gate.complete(AppResult.Success(page1))
        val s = vm.uiState.value
        assertFalse(s.loading)
        assertEquals(2, s.items.size)
        assertTrue(s.hasMore)
        assertFalse(s.isEmpty)
    }

    @Test
    fun `rong chua loc tab Chua xu ly co huong dan nhap sao ke`() = runTest {
        coEvery { getList(any(), any()) } returns AppResult.Success(ReconPage(emptyList(), null))
        val vm = vm()
        vm.resume()
        val s = vm.uiState.value
        assertTrue(s.isEmpty)
        assertTrue(s.isEmptyPendingUnfiltered)
        assertFalse(s.isEmptyFiltered)
        assertFalse(s.isEmptyHandledUnfiltered)
    }

    @Test
    fun `rong co loc va rong tab Da xu ly la hai trang thai khac nhau`() = runTest {
        coEvery { getList(any(), any()) } returns AppResult.Success(ReconPage(emptyList(), null))
        val vm = vm()
        vm.resume()
        vm.onEvent(ReconTodoUiEvent.OnResultFilterSelected(ResultFilter.UNMATCHED))
        assertTrue(vm.uiState.value.isEmptyFiltered)
        vm.onEvent(ReconTodoUiEvent.OnClearFilters)
        vm.onEvent(ReconTodoUiEvent.OnTabSelected(TodoTab.HANDLED))
        assertTrue(vm.uiState.value.isEmptyHandledUnfiltered)
        assertFalse(vm.uiState.value.isEmptyPendingUnfiltered)
    }

    @Test
    fun `loi tai trang dau co khoi loi va thu lai duoc`() = runTest {
        coEvery { getList(any(), any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.resume()
        assertEquals(ReconIssue.NETWORK, vm.uiState.value.loadError)
        assertFalse(vm.uiState.value.isEmpty)
        coEvery { getList(any(), any()) } returns AppResult.Success(page1)
        vm.onEvent(ReconTodoUiEvent.OnRetry)
        assertNull(vm.uiState.value.loadError)
        assertEquals(2, vm.uiState.value.items.size)
    }

    @Test
    fun `quay lai tu chi tiet thi lam moi va the vua xu ly bien khoi tab Chua xu ly`() = runTest {
        val vm = vm()
        vm.resume()
        assertEquals(2, vm.uiState.value.items.size)
        coEvery { getList(any(), any()) } returns AppResult.Success(ReconPage(listOf(listItem("r2")), null))
        vm.resume()
        assertEquals(listOf("r2"), vm.uiState.value.items.map { it.id })
        assertFalse("khong hien khung xuong khi lam moi", vm.uiState.value.loading)
    }

    // ------------------------------------------------------------ lọc

    @Test
    fun `doi bo loc ve trang dau, bo du lieu cu va gui lai tham so`() = runTest {
        val vm = vm()
        vm.resume()
        vm.onEvent(ReconTodoUiEvent.OnLoadMore)
        assertEquals(3, vm.uiState.value.items.size)
        vm.onEvent(ReconTodoUiEvent.OnResultFilterSelected(ResultFilter.UNDERPAID))
        assertEquals(setOf(ReconResult.UNDERPAID), calls.last().first.results)
        assertNull("ve trang dau", calls.last().second)
        assertEquals(2, vm.uiState.value.items.size)
    }

    @Test
    fun `chuyen tab Da xu ly gui RESOLVED va IGNORED`() = runTest {
        val vm = vm()
        vm.resume()
        vm.onEvent(ReconTodoUiEvent.OnTabSelected(TodoTab.HANDLED))
        assertEquals(setOf(ProcessingStatus.RESOLVED, ProcessingStatus.IGNORED), calls.last().first.statuses)
        vm.onEvent(ReconTodoUiEvent.OnTabSelected(TodoTab.PENDING))
        assertEquals(setOf(ProcessingStatus.UNHANDLED), calls.last().first.statuses)
    }

    @Test
    fun `ky thang nay gui from den dau thang va to hom nay theo gio Viet Nam`() = runTest {
        val vm = vm()
        vm.resume()
        vm.onEvent(ReconTodoUiEvent.OnPeriodSelected(ReconPeriod.THIS_MONTH))
        assertEquals("2026-11-01", calls.last().first.fromIso)
        assertEquals("2026-11-03", calls.last().first.toIso)
        assertEquals(VnDate(2026, 11, 3), vm.uiState.value.today)
    }

    @Test
    fun `khoang ngay tuy chon qua bang chon, Den khong truoc Tu`() = runTest {
        val vm = vm()
        vm.resume()
        vm.onEvent(ReconTodoUiEvent.OnPeriodSelected(ReconPeriod.CUSTOM))
        assertTrue(vm.uiState.value.periodDraft != null)
        vm.onEvent(ReconTodoUiEvent.OnDraftFromPicked(VnDate(2026, 10, 20)))
        vm.onEvent(ReconTodoUiEvent.OnDraftToPicked(VnDate(2026, 10, 1)))
        vm.onEvent(ReconTodoUiEvent.OnApplyPeriod)
        assertTrue("sai thu tu thi khong ap dung", vm.uiState.value.periodDraft != null)
        vm.onEvent(ReconTodoUiEvent.OnDraftToPicked(VnDate(2026, 10, 25)))
        vm.onEvent(ReconTodoUiEvent.OnApplyPeriod)
        assertNull(vm.uiState.value.periodDraft)
        assertEquals("2026-10-20", calls.last().first.fromIso)
        assertEquals("2026-10-25", calls.last().first.toIso)
    }

    @Test
    fun `xoa bo loc ve ALL va ky Tat ca nhung giu tab`() = runTest {
        val vm = vm()
        vm.resume()
        vm.onEvent(ReconTodoUiEvent.OnTabSelected(TodoTab.HANDLED))
        vm.onEvent(ReconTodoUiEvent.OnResultFilterSelected(ResultFilter.OVERPAID))
        vm.onEvent(ReconTodoUiEvent.OnPeriodSelected(ReconPeriod.THIS_MONTH))
        assertFalse(vm.uiState.value.filter.isDefault)
        vm.onEvent(ReconTodoUiEvent.OnClearFilters)
        val f = vm.uiState.value.filter
        assertTrue(f.isDefault)
        assertEquals(TodoTab.HANDLED, f.tab)
    }

    @Test
    fun `bo loc duoc giu khi tien trinh bi thu hoi`() = runTest {
        val handle = SavedStateHandle()
        val first = vm(handle)
        first.resume()
        first.onEvent(ReconTodoUiEvent.OnResultFilterSelected(ResultFilter.UNMATCHED))
        first.onEvent(ReconTodoUiEvent.OnTabSelected(TodoTab.HANDLED))
        val restored = vm(handle)
        assertEquals(ResultFilter.UNMATCHED, restored.uiState.value.filter.result)
        assertEquals(TodoTab.HANDLED, restored.uiState.value.filter.tab)
        assertEquals(PeriodFilter(), restored.uiState.value.filter.period)
    }

    // ------------------------------------------------------------ phân trang

    @Test
    fun `tai them dung cursor va noi tiep, het trang thi dung`() = runTest {
        val vm = vm()
        vm.resume()
        vm.onEvent(ReconTodoUiEvent.OnLoadMore)
        assertEquals("c2", calls.last().second)
        assertEquals(listOf("r1", "r2", "r3"), vm.uiState.value.items.map { it.id })
        assertFalse(vm.uiState.value.hasMore)
        vm.onEvent(ReconTodoUiEvent.OnLoadMore)
        coVerify(exactly = 2) { getList(any(), any()) }
    }

    @Test
    fun `dang tai them thi bo qua yeu cau tai them thu hai`() = runTest {
        val vm = vm()
        vm.resume()
        val gate = CompletableDeferred<AppResult<ReconPage>>()
        coEvery { getList(any(), "c2") } coAnswers { gate.await() }
        vm.onEvent(ReconTodoUiEvent.OnLoadMore)
        assertTrue(vm.uiState.value.loadingMore)
        vm.onEvent(ReconTodoUiEvent.OnLoadMore)
        gate.complete(AppResult.Success(page2))
        coVerify(exactly = 1) { getList(any(), "c2") }
        assertEquals(3, vm.uiState.value.items.size)
    }

    @Test
    fun `loi tai trang sau giu du lieu, hien hang thu lai`() = runTest {
        val vm = vm()
        vm.resume()
        coEvery { getList(any(), "c2") } returns AppResult.Failure(AppError.Network())
        vm.onEvent(ReconTodoUiEvent.OnLoadMore)
        var s = vm.uiState.value
        assertTrue(s.loadMoreError)
        assertEquals(2, s.items.size)
        assertFalse(s.loadingMore)
        vm.onEvent(ReconTodoUiEvent.OnLoadMore)
        coVerify(exactly = 1) { getList(any(), "c2") }
        coEvery { getList(any(), "c2") } returns AppResult.Success(page2)
        vm.onEvent(ReconTodoUiEvent.OnRetryLoadMore)
        s = vm.uiState.value
        assertFalse(s.loadMoreError)
        assertEquals(3, s.items.size)
    }

    // ------------------------------------------------------------ điều hướng, quyền, gói

    @Test
    fun `cham the mo chi tiet va nut nhap sao ke mo luong nhap`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(ReconTodoUiEvent.OnItemClicked("r2"))
            assertEquals(ReconTodoUiEffect.NavigateToDetail("r2"), awaitItem())
            vm.onEvent(ReconTodoUiEvent.OnImportClicked)
            assertEquals(ReconTodoUiEffect.NavigateToImport, awaitItem())
        }
    }

    @Test
    fun `chi doc hoac mat mang thi nut nhap sao ke mo, khong dieu huong`() = runTest {
        val vm = vm()
        vm.onEvent(ReconTodoUiEvent.OnConnectivityChanged(false))
        assertFalse(vm.uiState.value.importEnabled)
        vm.uiEffect.test {
            vm.onEvent(ReconTodoUiEvent.OnImportClicked)
            expectNoEvents()
        }
        vm.onEvent(ReconTodoUiEvent.OnConnectivityChanged(true))
        checker.setSubscriptionReadOnly(true)
        assertFalse(vm.uiState.value.importEnabled)
        assertTrue("van xem duoc danh sach khi chi doc", vm.uiState.value.canUse)
    }

    @Test
    fun `khong co quyen thi khong goi API`() = runTest {
        checker.update(listOf(Permissions.SALE_CREATE))
        val vm = vm()
        vm.resume()
        assertFalse(vm.uiState.value.canUse)
        coVerify(exactly = 0) { getList(any(), any()) }
    }

    @Test
    fun `ENTITLEMENT_REQUIRED thay man bang goi khong ho tro`() = runTest {
        coEvery { getList(any(), any()) } returns AppResult.Failure(apiErr("ENTITLEMENT_REQUIRED", 403))
        val vm = vm()
        vm.resume()
        assertTrue(vm.uiState.value.planUnsupported)
        assertFalse(vm.uiState.value.loading)
    }

    @Test
    fun `khoa goi khong dinh, vao lai nhan 200 thi hien danh sach`() = runTest {
        coEvery { getList(any(), any()) } returns AppResult.Failure(apiErr("ENTITLEMENT_REQUIRED", 403))
        val vm = vm()
        vm.resume()
        assertTrue(vm.uiState.value.planUnsupported)
        coEvery { getList(any(), any()) } returns AppResult.Success(page1)
        vm.resume()
        assertFalse(vm.uiState.value.planUnsupported)
        assertFalse(vm.uiState.value.loading)
        assertEquals(2, vm.uiState.value.items.size)
    }

    @Test
    fun `het han, chi doc nhung van co danh sach, khong hien khoi goi khong ho tro`() = runTest {
        checker.setSubscriptionReadOnly(true)
        val vm = vm()
        vm.resume()
        assertTrue(vm.uiState.value.isReadOnly)
        assertFalse(vm.uiState.value.planUnsupported)
        assertEquals(2, vm.uiState.value.items.size)
        assertFalse(vm.uiState.value.importEnabled)
    }

    @Test
    fun `PERMISSION_DENIED khi tai thi dong man`() = runTest {
        coEvery { getList(any(), any()) } returns AppResult.Failure(apiErr("PERMISSION_DENIED", 403))
        val vm = vm()
        vm.uiEffect.test {
            vm.resume()
            assertEquals(ReconTodoUiEffect.Close, awaitItem())
        }
    }

    @Test
    fun `VALIDATION_FAILED dat lai bo loc va bao nhe`() = runTest {
        val vm = vm()
        vm.resume()
        vm.onEvent(ReconTodoUiEvent.OnResultFilterSelected(ResultFilter.UNMATCHED))
        coEvery { getList(any(), any()) } returnsMany listOf(
            AppResult.Failure(apiErr("VALIDATION_FAILED", 400, mapOf("fields" to listOf(mapOf("field" to "cursor"))))),
            AppResult.Success(page1)
        )
        vm.uiEffect.test {
            vm.onEvent(ReconTodoUiEvent.OnResultFilterSelected(ResultFilter.OVERPAID))
            assertEquals(ReconTodoUiEffect.ShowMessage(R.string.recon_err_validation), awaitItem())
        }
        assertEquals(ResultFilter.ALL, vm.uiState.value.filter.result)
        assertEquals(2, vm.uiState.value.items.size)
    }

    // ------------------------------------------------------------ bộ lọc và nhóm ngày (thuần)

    @Test
    fun `ResultFilter doc tu route va doi nguoc tu tap ket qua`() {
        assertEquals(ResultFilter.ALL, ResultFilter.parse(null))
        assertEquals(ResultFilter.UNMATCHED, ResultFilter.parse("UNMATCHED"))
        assertEquals(ResultFilter.DIFF, ResultFilter.parse("OVERPAID, UNDERPAID"))
        assertEquals(ResultFilter.OVERPAID, ResultFilter.parse("overpaid"))
        assertEquals(ResultFilter.ALL, ResultFilter.parse("MATCHED,UNMATCHED"))
        assertEquals(ResultFilter.ALL, ResultFilter.fromResults(emptySet()))
    }

    @Test
    fun `TodoTab doc tu route`() {
        assertEquals(TodoTab.PENDING, TodoTab.parse(null))
        assertEquals(TodoTab.PENDING, TodoTab.parse("UNHANDLED"))
        assertEquals(TodoTab.HANDLED, TodoTab.parse("RESOLVED"))
        assertEquals(TodoTab.HANDLED, TodoTab.parse("ignored"))
        assertEquals(TodoTab.PENDING, TodoTab.parse("RAC"))
    }

    @Test
    fun `nhom danh sach theo ngay giao dich gio Viet Nam, moi ngay mot tieu de`() {
        val items = listOf(
            listItem("a", time = "2026-11-03T10:00:00+07:00"),
            listItem("b", time = "2026-11-03T01:00:00+07:00"),
            listItem("c", time = "2026-11-02T23:30:00+07:00"),
            listItem("d", time = "2026-10-20T08:00:00+07:00")
        )
        val rows = TodoGrouping.rows(items)
        val headers = rows.filterIsInstance<TodoRow.Header>().map { it.date }
        assertEquals(listOf(VnDate(2026, 11, 3), VnDate(2026, 11, 2), VnDate(2026, 10, 20)), headers)
        assertEquals(7, rows.size)
        assertTrue(rows[0] is TodoRow.Header)
        assertEquals("a", (rows[1] as TodoRow.Item).item.id)
        assertEquals("b", (rows[2] as TodoRow.Item).item.id)
    }

    @Test
    fun `ngay 00h gio Viet Nam thuoc ngay moi chu khong phai ngay UTC`() {
        val rows = TodoGrouping.rows(listOf(listItem("a", time = "2026-11-02T17:30:00Z")))
        assertEquals(VnDate(2026, 11, 3), (rows[0] as TodoRow.Header).date)
    }

    @Test
    fun `goi ten ngay hom nay hom qua va ngay cu the`() {
        val today = VnDate(2026, 11, 3)
        assertEquals(DayLabel.TODAY, TodoGrouping.label(today, today))
        assertEquals(DayLabel.YESTERDAY, TodoGrouping.label(VnDate(2026, 11, 2), today))
        assertEquals(DayLabel.DATE, TodoGrouping.label(VnDate(2026, 11, 1), today))
        assertEquals(DayLabel.DATE, TodoGrouping.label(null, today))
        assertTrue(TodoGrouping.rows(emptyList()).isEmpty())
    }
}

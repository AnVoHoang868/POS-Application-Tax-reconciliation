package com.pos.tax.reconciliation.ui.feature.cashbook.list

import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookErrorCode
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseFilter
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseSummary
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetCashbookAccountOptionsUseCase
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetExpenseCategoriesUseCase
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetExpensesUseCase
import com.pos.tax.reconciliation.ui.feature.cashbook.LoadState
import com.pos.tax.reconciliation.ui.feature.cashbook.PostedNotice
import com.pos.tax.reconciliation.ui.feature.cashbook.accountOption
import com.pos.tax.reconciliation.ui.feature.cashbook.apiError
import com.pos.tax.reconciliation.ui.feature.cashbook.category
import com.pos.tax.reconciliation.ui.feature.cashbook.expense
import com.pos.tax.reconciliation.ui.feature.cashbook.fakeClock
import com.pos.tax.reconciliation.ui.feature.cashbook.page
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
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

/** M9-S1: tải, rỗng, lỗi, lọc, phân trang, thẻ tổng, quyền theo cờ. */
@OptIn(ExperimentalCoroutinesApi::class)
class ExpenseListViewModelTest {

    private val getExpenses = mockk<GetExpensesUseCase>()
    private val getCategories = mockk<GetExpenseCategoriesUseCase>()
    private val getAccounts = mockk<GetCashbookAccountOptionsUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getExpenses(any(), any()) } returns AppResult.Success(page(listOf(expense())))
        coEvery { getCategories(any(), any()) } returns AppResult.Success(listOf(category(), category("c2", "Thu thanh lý", ExpenseType.OTHER_INCOME)))
        coEvery { getAccounts(any()) } returns AppResult.Success(listOf(accountOption()))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun checker(vararg flags: String, viewer: Boolean = false) =
        PermissionChecker().apply { update(flags.toList(), canViewBalances = viewer) }

    private fun vm(perms: PermissionChecker = checker(Permissions.CASHBOOK_WRITE), handle: androidx.lifecycle.SavedStateHandle = androidx.lifecycle.SavedStateHandle()) =
        ExpenseListViewModel(handle, perms, fakeClock(), getExpenses, getCategories, getAccounts)

    @Test
    fun `tai lan dau mac dinh Thang nay theo gio Viet Nam va giu nguyen summary cua may chu`() {
        val filter = slot<ExpenseFilter>()
        coEvery { getExpenses(capture(filter), null) } returns AppResult.Success(
            page(listOf(expense()), summary = ExpenseSummary(1_500_000, 300_000, 2), total = 1)
        )
        val vm = vm()
        vm.onEvent(ExpenseListUiEvent.OnScreenResumed)

        assertEquals("2026-10-01", filter.captured.from)
        assertEquals("2026-10-28", filter.captured.to)
        val s = vm.uiState.value
        assertFalse(s.isLoading)
        assertEquals(1, s.items.size)
        // Thẻ tổng lấy nguyên từ máy chủ (2 phiếu), không tự cộng từ danh sách đã tải (1 phiếu).
        assertEquals(ExpenseSummary(1_500_000, 300_000, 2), s.summary)
        assertEquals(-1_200_000L, s.summary!!.net)
    }

    @Test
    fun `phan hoi chua co summary thi an the tong`() {
        coEvery { getExpenses(any(), any()) } returns AppResult.Success(page(listOf(expense()), summary = null))
        val vm = vm()
        vm.onEvent(ExpenseListUiEvent.OnScreenResumed)
        assertNull(vm.uiState.value.summary)
    }

    @Test
    fun `rong chua loc thi hien trang thai rong va an thanh nut day`() {
        coEvery { getExpenses(any(), any()) } returns AppResult.Success(page(emptyList()))
        val vm = vm()
        vm.onEvent(ExpenseListUiEvent.OnScreenResumed)
        val s = vm.uiState.value
        assertTrue(s.items.isEmpty())
        // Mặc định "Tháng này" không tính là đang lọc.
        assertFalse(s.hasActiveFilters)
        assertTrue(s.isEmptyUnfiltered)
        assertFalse(s.showBottomBar)
    }

    @Test
    fun `rong co loc thi van hien thanh nut day`() {
        coEvery { getExpenses(any(), any()) } returns AppResult.Success(page(emptyList()))
        val vm = vm()
        vm.onEvent(ExpenseListUiEvent.OnScreenResumed)
        vm.onEvent(ExpenseListUiEvent.OnTypeSelected(ExpenseType.EXPENSE))
        val s = vm.uiState.value
        assertTrue(s.hasActiveFilters)
        assertFalse(s.isEmptyUnfiltered)
        assertTrue(s.showBottomBar)
    }

    @Test
    fun `loi trang dau mat mang va loi khac co thong bao rieng va thu lai duoc`() {
        coEvery { getExpenses(any(), any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.onEvent(ExpenseListUiEvent.OnScreenResumed)
        assertEquals(R.string.m9_err_network, vm.uiState.value.loadErrorRes)
        assertFalse(vm.uiState.value.isLoading)

        coEvery { getExpenses(any(), any()) } returns AppResult.Failure(apiError("INTERNAL_ERROR", 500))
        vm.onEvent(ExpenseListUiEvent.OnRetry)
        assertEquals(R.string.m9_list_load_error, vm.uiState.value.loadErrorRes)

        coEvery { getExpenses(any(), any()) } returns AppResult.Success(page(listOf(expense())))
        vm.onEvent(ExpenseListUiEvent.OnRetry)
        assertNull(vm.uiState.value.loadErrorRes)
        assertEquals(1, vm.uiState.value.items.size)
    }

    @Test
    fun `loc theo loai thoi gian danh muc tai khoan gui dung tham so va ve trang dau`() {
        val vm = vm()
        vm.onEvent(ExpenseListUiEvent.OnScreenResumed)
        val filters = mutableListOf<ExpenseFilter>()
        coEvery { getExpenses(capture(filters), null) } returns AppResult.Success(page(listOf(expense())))

        vm.onEvent(ExpenseListUiEvent.OnTypeSelected(ExpenseType.OTHER_INCOME))
        vm.onEvent(ExpenseListUiEvent.OnPeriodSelected(ListPeriod.TODAY))
        vm.onEvent(ExpenseListUiEvent.OnCategorySelected("c2"))
        vm.onEvent(ExpenseListUiEvent.OnAccountSelected("a1"))

        val last = filters.last()
        assertEquals(ExpenseType.OTHER_INCOME, last.type)
        assertEquals("2026-10-28", last.from)
        assertEquals("2026-10-28", last.to)
        assertEquals("c2", last.categoryId)
        assertEquals("a1", last.accountId)
        assertNull(vm.uiState.value.nextCursor)
    }

    @Test
    fun `cac loi tat thoi gian tinh dung theo gio Viet Nam`() {
        val today = VnDate(2026, 10, 28)
        assertEquals("2026-10-22" to "2026-10-28", ListFilter(period = ListPeriod.LAST_7_DAYS).range(today).let { it.first!!.toIso() to it.second!!.toIso() })
        assertEquals("2026-09-01" to "2026-09-30", ListFilter(period = ListPeriod.LAST_MONTH).range(today).let { it.first!!.toIso() to it.second!!.toIso() })
        assertEquals(null to null, ListFilter(period = ListPeriod.ALL).range(today))
        // Tháng 1: tháng trước là tháng 12 năm trước.
        val jan = VnDate(2026, 1, 15)
        assertEquals("2025-12-01" to "2025-12-31", ListFilter(period = ListPeriod.LAST_MONTH).range(jan).let { it.first!!.toIso() to it.second!!.toIso() })
    }

    @Test
    fun `doi loai thi bo chon danh muc khong con hop le`() {
        val vm = vm()
        vm.onEvent(ExpenseListUiEvent.OnScreenResumed)
        vm.onEvent(ExpenseListUiEvent.OnOpenSheet(ListSheet.CATEGORY))
        vm.onEvent(ExpenseListUiEvent.OnCategorySelected("c1")) // c1 là danh mục chi
        assertEquals("c1", vm.uiState.value.filter.categoryId)
        vm.onEvent(ExpenseListUiEvent.OnTypeSelected(ExpenseType.OTHER_INCOME))
        assertNull(vm.uiState.value.filter.categoryId)
    }

    @Test
    fun `khoang ngay tuy chon Den khong truoc Tu va chi ap dung khi hop le`() {
        val vm = vm()
        vm.onEvent(ExpenseListUiEvent.OnScreenResumed)
        vm.onEvent(ExpenseListUiEvent.OnPeriodSelected(ListPeriod.CUSTOM))
        vm.onEvent(ExpenseListUiEvent.OnDraftFromChanged(VnDate(2026, 10, 10)))
        vm.onEvent(ExpenseListUiEvent.OnDraftToChanged(VnDate(2026, 10, 5)))
        assertEquals(R.string.m9_list_period_err_order, vm.uiState.value.draftError)
        coVerify(exactly = 1) { getExpenses(any(), null) } // chưa gọi thêm
        vm.onEvent(ExpenseListUiEvent.OnApplyCustomRange)
        assertEquals(ListPeriod.THIS_MONTH, vm.uiState.value.filter.period)

        vm.onEvent(ExpenseListUiEvent.OnDraftToChanged(VnDate(2026, 10, 12)))
        assertNull(vm.uiState.value.draftError)
        val filter = slot<ExpenseFilter>()
        coEvery { getExpenses(capture(filter), null) } returns AppResult.Success(page(listOf(expense())))
        vm.onEvent(ExpenseListUiEvent.OnApplyCustomRange)
        assertEquals(ListPeriod.CUSTOM, vm.uiState.value.filter.period)
        assertEquals("2026-10-10", filter.captured.from)
        assertEquals("2026-10-12", filter.captured.to)
    }

    @Test
    fun `chon Tu sau Den thi Den tu bang Tu`() {
        val vm = vm()
        vm.onEvent(ExpenseListUiEvent.OnPeriodSelected(ListPeriod.CUSTOM))
        vm.onEvent(ExpenseListUiEvent.OnDraftFromChanged(VnDate(2026, 10, 5)))
        vm.onEvent(ExpenseListUiEvent.OnDraftToChanged(VnDate(2026, 10, 8)))
        vm.onEvent(ExpenseListUiEvent.OnDraftFromChanged(VnDate(2026, 10, 20)))
        assertEquals(VnDate(2026, 10, 20), vm.uiState.value.draftTo)
        assertNull(vm.uiState.value.draftError)
    }

    @Test
    fun `xoa bo loc ve mac dinh`() {
        val vm = vm()
        vm.onEvent(ExpenseListUiEvent.OnScreenResumed)
        vm.onEvent(ExpenseListUiEvent.OnTypeSelected(ExpenseType.EXPENSE))
        vm.onEvent(ExpenseListUiEvent.OnPeriodSelected(ListPeriod.ALL))
        assertTrue(vm.uiState.value.hasActiveFilters)
        vm.onEvent(ExpenseListUiEvent.OnClearFilters)
        assertEquals(ListFilter(), vm.uiState.value.filter)
        assertFalse(vm.uiState.value.hasActiveFilters)
    }

    @Test
    fun `phan trang cursor noi tiep khong lap va summary giu cua trang dau`() {
        val first = page(listOf(expense("e1")), summary = ExpenseSummary(100, 0, 3), next = "cur-2", total = 3)
        val second = page(listOf(expense("e2"), expense("e3")), summary = ExpenseSummary(100, 0, 3), next = null, total = 3)
        coEvery { getExpenses(any(), null) } returns AppResult.Success(first)
        coEvery { getExpenses(any(), "cur-2") } returns AppResult.Success(second)
        val vm = vm()
        vm.onEvent(ExpenseListUiEvent.OnScreenResumed)

        vm.onEvent(ExpenseListUiEvent.OnLoadMore)
        vm.onEvent(ExpenseListUiEvent.OnLoadMore) // không còn cursor: bỏ qua

        val s = vm.uiState.value
        assertEquals(listOf("e1", "e2", "e3"), s.items.map { it.id })
        assertNull(s.nextCursor)
        assertEquals(ExpenseSummary(100, 0, 3), s.summary)
        assertEquals(3L, s.total)
        coVerify(exactly = 1) { getExpenses(any(), "cur-2") }
    }

    @Test
    fun `loi tai tiep giu cac phieu da tai va thu lai duoc`() {
        coEvery { getExpenses(any(), null) } returns AppResult.Success(page(listOf(expense("e1")), next = "cur-2", total = 2))
        coEvery { getExpenses(any(), "cur-2") } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.onEvent(ExpenseListUiEvent.OnScreenResumed)

        vm.onEvent(ExpenseListUiEvent.OnLoadMore)
        assertTrue(vm.uiState.value.loadMoreError)
        assertEquals(1, vm.uiState.value.items.size)
        // Có lỗi thì không tự tải lại liên tục.
        vm.onEvent(ExpenseListUiEvent.OnLoadMore)
        coVerify(exactly = 1) { getExpenses(any(), "cur-2") }

        coEvery { getExpenses(any(), "cur-2") } returns AppResult.Success(page(listOf(expense("e2")), next = null, total = 2))
        vm.onEvent(ExpenseListUiEvent.OnRetryLoadMore)
        assertFalse(vm.uiState.value.loadMoreError)
        assertEquals(listOf("e1", "e2"), vm.uiState.value.items.map { it.id })
    }

    @Test
    fun `thong bao ghi phieu tu form qua back stack hien Snackbar`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(ExpenseListUiEvent.OnPostedNotice(PostedNotice("e9", "PC000210", 1_500_000, ExpenseType.EXPENSE)))
            assertEquals(ExpenseListUiEffect.ShowPosted("e9", "PC000210", 1_500_000), awaitItem())
        }
    }

    @Test
    fun `bo loc giu qua viec tien trinh bi thu hoi`() {
        val h = androidx.lifecycle.SavedStateHandle()
        val vm1 = vm(handle = h)
        vm1.onEvent(ExpenseListUiEvent.OnScreenResumed)
        vm1.onEvent(ExpenseListUiEvent.OnTypeSelected(ExpenseType.EXPENSE))
        vm1.onEvent(ExpenseListUiEvent.OnPeriodSelected(ListPeriod.LAST_MONTH))
        vm1.onEvent(ExpenseListUiEvent.OnCategorySelected("c1"))
        val vm2 = vm(handle = h)
        assertEquals(ExpenseType.EXPENSE, vm2.uiState.value.filter.type)
        assertEquals(ListPeriod.LAST_MONTH, vm2.uiState.value.filter.period)
        assertEquals("c1", vm2.uiState.value.filter.categoryId)
    }

    @Test
    fun `khoang ngay tuy chon cung duoc khoi phuc`() {
        val h = androidx.lifecycle.SavedStateHandle()
        val vm1 = vm(handle = h)
        vm1.onEvent(ExpenseListUiEvent.OnPeriodSelected(ListPeriod.CUSTOM))
        vm1.onEvent(ExpenseListUiEvent.OnDraftFromChanged(VnDate(2026, 10, 3)))
        vm1.onEvent(ExpenseListUiEvent.OnDraftToChanged(VnDate(2026, 10, 9)))
        vm1.onEvent(ExpenseListUiEvent.OnApplyCustomRange)
        val f = vm(handle = h).uiState.value.filter
        assertEquals(VnDate(2026, 10, 3), f.customFrom)
        assertEquals(VnDate(2026, 10, 9), f.customTo)
    }

    @Test
    fun `STAFF co cashbook write khong thay loi tat bao cao so quy`() {
        assertFalse(vm(checker(Permissions.CASHBOOK_WRITE, viewer = false)).uiState.value.canReport)
        assertTrue(vm(checker(Permissions.CASHBOOK_WRITE, viewer = true)).uiState.value.canReport)
    }

    @Test
    fun `chi doc thue bao va mat mang vo hieu hoa Chi tien Thu tien`() {
        val perms = checker(Permissions.CASHBOOK_WRITE)
        val vm = vm(perms)
        assertTrue(vm.uiState.value.writeEnabled)
        perms.setSubscriptionReadOnly(true)
        assertFalse(vm.uiState.value.writeEnabled)
        perms.setSubscriptionReadOnly(false)
        vm.onEvent(ExpenseListUiEvent.OnConnectivityChanged(false))
        assertFalse(vm.uiState.value.writeEnabled)
    }

    @Test
    fun `mo bang chon tai khoan goi API khong so du va hien ten loai`() {
        val vm = vm()
        vm.onEvent(ExpenseListUiEvent.OnScreenResumed)
        vm.onEvent(ExpenseListUiEvent.OnOpenSheet(ListSheet.ACCOUNT))
        assertEquals(LoadState.Loaded, vm.uiState.value.accountsState)
        // Lọc theo tài khoản dùng account-options có cả tài khoản ngừng/đã đóng (include_inactive).
        coVerify { getAccounts(true) }
    }

    @Test
    fun `PERMISSION_DENIED tu may chu thoat man hinh`() = runTest {
        coEvery { getExpenses(any(), any()) } returns AppResult.Failure(apiError(CashbookErrorCode.PERMISSION_DENIED, 403))
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(ExpenseListUiEvent.OnScreenResumed)
            assertEquals(ExpenseListUiEffect.Close, awaitItem())
        }
    }

    @Test
    fun `loc theo danh muc khong con thi may chu tra 404 va app bo loc`() {
        val vm = vm()
        vm.onEvent(ExpenseListUiEvent.OnScreenResumed)
        vm.onEvent(ExpenseListUiEvent.OnCategorySelected("c-old"))
        coEvery { getExpenses(match { it.categoryId == "c-old" }, any()) } returns AppResult.Failure(apiError(CashbookErrorCode.NOT_FOUND, 404))
        vm.onEvent(ExpenseListUiEvent.OnScreenResumed)
        assertNull(vm.uiState.value.filter.categoryId)
        assertNull(vm.uiState.value.loadErrorRes)
    }

    @Test
    fun `SUBSCRIPTION_READ_ONLY bat co chi doc cho ca phien`() {
        val perms = checker(Permissions.CASHBOOK_WRITE)
        coEvery { getExpenses(any(), any()) } returns AppResult.Failure(apiError(CashbookErrorCode.SUBSCRIPTION_READ_ONLY, 403))
        val vm = vm(perms)
        vm.onEvent(ExpenseListUiEvent.OnScreenResumed)
        assertTrue(perms.subscriptionReadOnly.value)
        assertTrue(vm.uiState.value.isReadOnly)
    }

    @Test
    fun `thong bao ghi phieu danh dau hang moi va OnHighlightConsumed xoa danh dau`() = runTest {
        val vm = vm()
        vm.onEvent(ExpenseListUiEvent.OnPostedNotice(PostedNotice("e9", "PC000210", 1_500_000, ExpenseType.EXPENSE)))
        assertEquals("e9", vm.uiState.value.highlightId)
        vm.onEvent(ExpenseListUiEvent.OnHighlightConsumed)
        assertEquals(null, vm.uiState.value.highlightId)
    }
}

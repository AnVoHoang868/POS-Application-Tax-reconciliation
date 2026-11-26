package com.pos.tax.reconciliation.ui.feature.tax.declarations

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.domain.model.tax.DeclarationFilter
import com.pos.tax.reconciliation.domain.model.tax.DeclarationPage
import com.pos.tax.reconciliation.domain.model.tax.DeclarationSpecParams
import com.pos.tax.reconciliation.domain.model.tax.DeclarationStatus
import com.pos.tax.reconciliation.domain.model.tax.DraftResult
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import com.pos.tax.reconciliation.domain.usecase.tax.CreateTaxDeclarationUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetTaxDeclarationsUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetTaxSummaryUseCase
import com.pos.tax.reconciliation.ui.feature.tax.summary
import com.pos.tax.reconciliation.domain.model.tax.ScopeReason
import com.pos.tax.reconciliation.domain.model.tax.ScopeStatus
import com.pos.tax.reconciliation.domain.model.tax.TaxScope
import com.pos.tax.reconciliation.ui.feature.cashbook.apiError
import com.pos.tax.reconciliation.ui.feature.cashbook.fakeClock
import com.pos.tax.reconciliation.ui.feature.tax.ARG_TAX_YEAR
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError
import com.pos.tax.reconciliation.ui.feature.tax.declaration
import com.pos.tax.reconciliation.ui.feature.tax.detail
import com.pos.tax.reconciliation.ui.feature.tax.taxChecker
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

/** M11-S3 và S3b: danh sách phân trang theo cursor, bộ lọc, bốn trạng thái, bảng "Lập tờ khai" và lỗi theo mã. */
@OptIn(ExperimentalCoroutinesApi::class)
class TaxDeclarationListViewModelTest {

    private val getList = mockk<GetTaxDeclarationsUseCase>()
    private val getSummary = mockk<GetTaxSummaryUseCase>()
    private val create = mockk<CreateTaxDeclarationUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getList(any(), any()) } returns AppResult.Success(DeclarationPage(listOf(declaration("a"), declaration("b", no = 2)), null))
        coEvery { getSummary(any()) } returns AppResult.Success(summary())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(checker: PermissionChecker = taxChecker(manage = true), handle: SavedStateHandle = SavedStateHandle()) =
        TaxDeclarationListViewModel(handle, checker, fakeClock(), getList, getSummary, create)

    private fun started(checker: PermissionChecker = taxChecker(manage = true), handle: SavedStateHandle = SavedStateHandle()) =
        vm(checker, handle).also { it.onEvent(TaxDeclarationListUiEvent.OnScreenResumed) }

    private fun TaxDeclarationListViewModel.sheet(event: SheetEvent) = onEvent(TaxDeclarationListUiEvent.OnSheet(event))

    @Test
    fun `khong co co thue thi khong goi API`() {
        val vm = started(taxChecker())
        assertTrue(vm.uiState.value.noPermission)
        coVerify(exactly = 0) { getList(any(), any()) }
    }

    @Test
    fun `quyen nap muon, co quyen roi moi tai, mat quyen roi co lai thi tai lai`() {
        val checker = taxChecker(loaded = false)
        val vm = started(checker)
        coVerify(exactly = 0) { getList(any(), any()) }
        checker.update(listOf("tax.view"))
        coVerify(exactly = 1) { getList(any(), any()) }
        checker.update(emptyList())
        assertTrue(vm.uiState.value.items.isEmpty())
        checker.update(listOf("tax.view"))
        coVerify(exactly = 2) { getList(any(), any()) }
    }

    @Test
    fun `tai trang dau theo nam trong route, 0 hoac thieu la nam hien tai`() {
        started(handle = SavedStateHandle(mapOf(ARG_TAX_YEAR to 2027)))
        coVerify { getList(DeclarationFilter(2027), null) }
        val vm = started(handle = SavedStateHandle(mapOf(ARG_TAX_YEAR to 0)))
        assertEquals(2026, vm.uiState.value.year)
    }

    @Test
    fun `thanh cong co du lieu, dong khong co id bi bo`() {
        coEvery { getList(any(), any()) } returns AppResult.Success(DeclarationPage(listOf(declaration("a"), declaration(null)), null))
        val s = started().uiState.value
        assertTrue(s.loaded)
        assertEquals(listOf("a"), s.items.map { it.id })
        assertFalse(s.isEmptyUnfiltered)
    }

    @Test
    fun `rong khong loc la empty unfiltered, rong co loc la empty filtered`() {
        coEvery { getList(any(), any()) } returns AppResult.Success(DeclarationPage(emptyList(), null))
        val vm = started()
        assertTrue(vm.uiState.value.isEmptyUnfiltered)
        vm.onEvent(TaxDeclarationListUiEvent.OnStatusSelected(DeclarationStatus.SUBMITTED))
        assertTrue(vm.uiState.value.isEmptyFiltered)
        assertFalse(vm.uiState.value.isEmptyUnfiltered)
        vm.onEvent(TaxDeclarationListUiEvent.OnClearFilters)
        assertFalse(vm.uiState.value.hasFilter)
        coVerify { getList(DeclarationFilter(2026, null, DeclarationStatus.SUBMITTED), null) }
    }

    @Test
    fun `loi trang dau thay ca danh sach bang khoi loi, thu lai thanh cong`() {
        coEvery { getList(any(), any()) } returns AppResult.Failure(AppError.Network())
        val vm = started()
        assertEquals(TaxLoadError.Network, vm.uiState.value.loadError)
        assertTrue(vm.uiState.value.items.isEmpty())
        assertFalse(vm.uiState.value.loaded)
        coEvery { getList(any(), any()) } returns AppResult.Success(DeclarationPage(listOf(declaration()), null))
        vm.onEvent(TaxDeclarationListUiEvent.OnRetry)
        assertNull(vm.uiState.value.loadError)
        assertTrue(vm.uiState.value.loaded)
    }

    @Test
    fun `keo lam moi giu dong cu, loi khi keo khong thay bang khoi loi`() {
        val vm = started()
        coEvery { getList(any(), any()) } returns AppResult.Success(DeclarationPage(listOf(declaration("z")), null))
        vm.onEvent(TaxDeclarationListUiEvent.OnRefresh)
        assertEquals(listOf("z"), vm.uiState.value.items.map { it.id })
        assertFalse(vm.uiState.value.isRefreshing)
        coEvery { getList(any(), any()) } returns AppResult.Failure(AppError.Network())
        vm.onEvent(TaxDeclarationListUiEvent.OnRefresh)
        assertEquals(listOf("z"), vm.uiState.value.items.map { it.id })
        assertNull(vm.uiState.value.loadError)
        assertFalse(vm.uiState.value.isRefreshing)
    }

    @Test
    fun `doi bo loc dung loai va trang thai gui len may chu`() {
        val vm = started()
        vm.onEvent(TaxDeclarationListUiEvent.OnTypeSelected(TaxPeriodType.ANNUAL_NOTICE))
        coVerify { getList(DeclarationFilter(2026, TaxPeriodType.ANNUAL_NOTICE, null), null) }
        vm.onEvent(TaxDeclarationListUiEvent.OnYearSelected(2027))
        coVerify { getList(DeclarationFilter(2027, TaxPeriodType.ANNUAL_NOTICE, null), null) }
    }

    @Test
    fun `phan trang noi tiep bang cursor, loi tai them giu danh sach va cho thu lai`() {
        coEvery { getList(any(), null) } returns AppResult.Success(DeclarationPage(listOf(declaration("a")), "c1"))
        coEvery { getList(any(), "c1") } returns AppResult.Failure(AppError.Network())
        val vm = started()
        vm.onEvent(TaxDeclarationListUiEvent.OnLoadMore)
        assertTrue(vm.uiState.value.loadMoreError)
        assertEquals(1, vm.uiState.value.items.size)
        // Đang có lỗi tải thêm thì không tự gọi lại.
        vm.onEvent(TaxDeclarationListUiEvent.OnLoadMore)
        coVerify(exactly = 1) { getList(any(), "c1") }

        coEvery { getList(any(), "c1") } returns AppResult.Success(DeclarationPage(listOf(declaration("b")), null))
        vm.onEvent(TaxDeclarationListUiEvent.OnRetryLoadMore)
        assertEquals(listOf("a", "b"), vm.uiState.value.items.map { it.id })
        assertNull(vm.uiState.value.nextCursor)
    }

    @Test
    fun `ban cu la ban co ban bo sung moi hon cung ky, hoac is_latest false`() {
        val items = listOf(
            declaration("v0", amendment = 0), declaration("v1", amendment = 1), declaration("other", no = 2),
            declaration("x", no = 1, isLatest = false), declaration(null, no = 4)
        )
        assertEquals(setOf("v0", "x"), supersededIdsOf(items))
    }

    @Test
    fun `nut day, quan ly can quyen ghi, nguoi chi xem can mang`() {
        val manager = started(taxChecker(manage = true, readOnly = true))
        assertFalse(manager.uiState.value.bottomButtonEnabled)
        manager.sheet(SheetEvent.Open)
        assertNull(manager.uiState.value.sheet)

        val viewer = started(taxChecker(view = true, readOnly = true))
        assertTrue(viewer.uiState.value.bottomButtonEnabled)
        viewer.onEvent(TaxDeclarationListUiEvent.OnConnectivityChanged(false))
        assertFalse(viewer.uiState.value.bottomButtonEnabled)
    }

    @Test
    fun `bang lap to khai, quy phai chon quy, loai nam khong can quy, period_no 0`() {
        val vm = started()
        vm.sheet(SheetEvent.Open)
        assertFalse(vm.uiState.value.sheet!!.isComplete)
        vm.sheet(SheetEvent.TypeSelected(TaxPeriodType.QUARTER))
        assertFalse(vm.uiState.value.sheet!!.isComplete)
        vm.sheet(SheetEvent.QuarterSelected(3))
        assertTrue(vm.uiState.value.sheet!!.isComplete)
        assertEquals(3, vm.uiState.value.sheet!!.periodNo)
        vm.sheet(SheetEvent.TypeSelected(TaxPeriodType.ANNUAL_NOTICE))
        assertTrue(vm.uiState.value.sheet!!.isComplete)
        assertEquals(0, vm.uiState.value.sheet!!.periodNo)
    }

    @Test
    fun `chua chon du thi tao ban nhap va xem thu khong lam gi`() = runTest {
        val vm = started()
        vm.sheet(SheetEvent.Open)
        vm.sheet(SheetEvent.Create)
        vm.sheet(SheetEvent.Preview)
        coVerify(exactly = 0) { create(any(), any()) }
        assertNotNull(vm.uiState.value.sheet)
    }

    @Test
    fun `tao ban nhap 201 dong bang va mo to khai moi kem thong bao da tao, danh sach tai lai khi quay ve`() = runTest {
        val spec = DeclarationSpecParams(2026, TaxPeriodType.QUARTER, 3)
        coEvery { create(spec, any()) } returns AppResult.Success(DraftResult(detail("new"), created = true))
        val vm = started()
        vm.sheet(SheetEvent.Open)
        vm.sheet(SheetEvent.TypeSelected(TaxPeriodType.QUARTER))
        vm.sheet(SheetEvent.QuarterSelected(3))
        vm.uiEffect.test {
            vm.sheet(SheetEvent.Create)
            assertEquals(TaxDeclarationListUiEffect.NavigateToDeclaration("new", DeclarationNotice.CREATED), awaitItem())
        }
        assertNull(vm.uiState.value.sheet)
        vm.onEvent(TaxDeclarationListUiEvent.OnScreenResumed)
        coVerify(exactly = 2) { getList(any(), null) }
    }

    @Test
    fun `tao ban nhap 200 la tinh lai ban nhap co san`() = runTest {
        coEvery { create(any(), any()) } returns AppResult.Success(DraftResult(detail("old"), created = false))
        val vm = started()
        vm.sheet(SheetEvent.Open)
        vm.sheet(SheetEvent.TypeSelected(TaxPeriodType.ANNUAL_NOTICE))
        vm.uiEffect.test {
            vm.sheet(SheetEvent.Create)
            assertEquals(TaxDeclarationListUiEffect.NavigateToDeclaration("old", DeclarationNotice.RECOMPUTED), awaitItem())
        }
    }

    @Test
    fun `nut tao bi chan khi dang gui, bam doi chi goi mot lan`() {
        val gate = CompletableDeferred<AppResult<DraftResult>>()
        coEvery { create(any(), any()) } coAnswers { gate.await() }
        val vm = started()
        vm.sheet(SheetEvent.Open)
        vm.sheet(SheetEvent.TypeSelected(TaxPeriodType.ANNUAL_NOTICE))
        vm.sheet(SheetEvent.Create)
        assertEquals(NewDeclarationAction.Create, vm.uiState.value.sheet?.action)
        vm.sheet(SheetEvent.Create)
        vm.sheet(SheetEvent.Dismiss)
        assertNotNull(vm.uiState.value.sheet)
        coVerify(exactly = 1) { create(any(), any()) }
        gate.complete(AppResult.Success(DraftResult(detail("n"), true)))
    }

    @Test
    fun `het han thi khong tao duoc ban nhap, nguoi chi xem van xem thu, khong goi API xem thu`() = runTest {
        val viewer = started(taxChecker(view = true, readOnly = true))
        viewer.sheet(SheetEvent.Open)
        viewer.sheet(SheetEvent.TypeSelected(TaxPeriodType.ANNUAL_NOTICE))
        viewer.sheet(SheetEvent.Create)
        coVerify(exactly = 0) { create(any(), any()) }
        viewer.uiEffect.test {
            viewer.sheet(SheetEvent.Preview)
            assertEquals(TaxDeclarationListUiEffect.NavigateToPreview(2026, TaxPeriodType.ANNUAL_NOTICE, 0), awaitItem())
        }
        assertNull(viewer.uiState.value.sheet)
    }

    @Test
    fun `xem thu mo man xem thu voi ky da chon va khong goi API o danh sach`() = runTest {
        val vm = started()
        vm.sheet(SheetEvent.Open)
        vm.sheet(SheetEvent.TypeSelected(TaxPeriodType.QUARTER))
        vm.sheet(SheetEvent.QuarterSelected(2))
        vm.uiEffect.test {
            vm.sheet(SheetEvent.Preview)
            assertEquals(TaxDeclarationListUiEffect.NavigateToPreview(2026, TaxPeriodType.QUARTER, 2), awaitItem())
        }
        assertNull(vm.uiState.value.sheet)
        coVerify(exactly = 0) { create(any(), any()) }
    }

    private fun failCreate(code: String, status: Int = 422, details: Map<String, Any?>? = null): TaxDeclarationListViewModel {
        coEvery { create(any(), any()) } returns AppResult.Failure(apiError(code, status, details))
        val vm = started()
        vm.sheet(SheetEvent.Open)
        vm.sheet(SheetEvent.TypeSelected(TaxPeriodType.ANNUAL_NOTICE))
        vm.sheet(SheetEvent.Create)
        return vm
    }

    @Test
    fun `ky da chot kem declaration_id thi bang hien loi va nut mo to khai da chot`() {
        val vm = failCreate("TAX_DECLARATION_FINALIZED", 409, mapOf("declaration_id" to "fin1"))
        val sheet = vm.uiState.value.sheet!!
        assertEquals(NewDeclarationError.Finalized("fin1"), sheet.error)
        assertEquals(NewDeclarationAction.None, sheet.action)
    }

    @Test
    fun `da co ban nhap, backend chua tra id thi chi bao loi khong co nut mo`() {
        assertEquals(NewDeclarationError.DraftExists(null), failCreate("TAX_DRAFT_EXISTS", 409).uiState.value.sheet!!.error)
        val withId = failCreate("TAX_DRAFT_EXISTS", 409, mapOf("declaration_id" to "dr1"))
        assertEquals(NewDeclarationError.DraftExists("dr1"), withId.uiState.value.sheet!!.error)
    }

    @Test
    fun `chua co ho so thi bao nam va cho di lap ho so`() = runTest {
        val vm = failCreate("TAX_PROFILE_REQUIRED")
        assertEquals(NewDeclarationError.ProfileRequired(2026), vm.uiState.value.sheet!!.error)
        vm.uiEffect.test {
            vm.sheet(SheetEvent.OpenProfile(2026))
            assertEquals(TaxDeclarationListUiEffect.NavigateToProfile(2026), awaitItem())
        }
        assertNull(vm.uiState.value.sheet)
    }

    @Test
    fun `khong ap dung thi chon thong bao theo reason`() {
        val a = failCreate("TAX_DECLARATION_NOT_APPLICABLE", 422, mapOf("reason" to "NOT_PROFIT_BASED"))
        assertEquals(NewDeclarationError.NotApplicable(R.string.m11_new_err_not_profit), a.uiState.value.sheet!!.error)
        val b = failCreate("TAX_DECLARATION_NOT_APPLICABLE", 422, mapOf("reason" to "REVENUE_ABOVE_EXEMPT"))
        assertEquals(NewDeclarationError.NotApplicable(R.string.m11_new_err_above_exempt), b.uiState.value.sheet!!.error)
        val c = failCreate("TAX_DECLARATION_NOT_APPLICABLE", 422, mapOf("reason" to "OTHER"))
        assertEquals(NewDeclarationError.NotApplicable(R.string.m11_new_err_not_applicable), c.uiState.value.sheet!!.error)
    }

    @Test
    fun `PERMISSION_DENIED khi tao hien loi trong bang, khong bang Snackbar sau bang`() {
        val vm = failCreate("PERMISSION_DENIED", 403)
        assertEquals(NewDeclarationError.Message(R.string.m11_permission_denied_snack), vm.uiState.value.sheet!!.error)
    }

    @Test
    fun `mat mang khi tao thi loi trong bang, doi lua chon thi loi cu bien mat`() {
        coEvery { create(any(), any()) } returns AppResult.Failure(AppError.Network())
        val vm = started()
        vm.sheet(SheetEvent.Open)
        vm.sheet(SheetEvent.TypeSelected(TaxPeriodType.ANNUAL_NOTICE))
        vm.sheet(SheetEvent.Create)
        val sheet = vm.uiState.value.sheet!!
        assertEquals(NewDeclarationError.Message(R.string.m11_err_network), sheet.error)
        assertFalse(sheet.isBusy)
        vm.sheet(SheetEvent.TypeSelected(TaxPeriodType.ANNUAL_SETTLEMENT))
        assertNull(vm.uiState.value.sheet!!.error)
    }

    @Test
    fun `mo hang trong danh sach dieu huong theo id`() = runTest {
        val vm = started()
        vm.uiEffect.test {
            vm.onEvent(TaxDeclarationListUiEvent.OnOpenItem(declaration("a")))
            assertEquals(TaxDeclarationListUiEffect.NavigateToDeclaration("a"), awaitItem())
            vm.onEvent(TaxDeclarationListUiEvent.OnOpenItem(declaration(null)))
            expectNoEvents()
        }
    }
}

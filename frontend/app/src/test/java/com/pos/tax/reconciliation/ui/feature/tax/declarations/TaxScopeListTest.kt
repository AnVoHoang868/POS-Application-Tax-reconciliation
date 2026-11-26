package com.pos.tax.reconciliation.ui.feature.tax.declarations

import androidx.lifecycle.SavedStateHandle
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.tax.DeclarationPage
import com.pos.tax.reconciliation.domain.model.tax.DeclarationStatus
import com.pos.tax.reconciliation.domain.model.tax.DraftResult
import com.pos.tax.reconciliation.domain.model.tax.ScopeReason
import com.pos.tax.reconciliation.domain.model.tax.ScopeStatus
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import com.pos.tax.reconciliation.domain.model.tax.TaxScope
import com.pos.tax.reconciliation.domain.usecase.tax.CreateTaxDeclarationUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetTaxDeclarationsUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetTaxSummaryUseCase
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.feature.cashbook.apiError
import com.pos.tax.reconciliation.ui.feature.cashbook.fakeClock
import com.pos.tax.reconciliation.ui.feature.tax.declaration
import com.pos.tax.reconciliation.ui.feature.tax.declarations.components.NewDeclarationSheetEnv
import com.pos.tax.reconciliation.ui.feature.tax.declarations.components.SheetWhy
import com.pos.tax.reconciliation.ui.feature.tax.declarations.components.cardTone
import com.pos.tax.reconciliation.ui.feature.tax.declarations.components.sheetWhy
import com.pos.tax.reconciliation.ui.feature.tax.detail
import com.pos.tax.reconciliation.ui.feature.tax.summary
import com.pos.tax.reconciliation.ui.feature.tax.taxChecker
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Phạm vi hỗ trợ ở S3 và S3b: chặn tạo theo scope máy chủ, ánh xạ lỗi mới, thứ tự lý do nút, tông thẻ. */
@OptIn(ExperimentalCoroutinesApi::class)
class TaxScopeListTest {

    private val getList = mockk<GetTaxDeclarationsUseCase>()
    private val getSummary = mockk<GetTaxSummaryUseCase>()
    private val create = mockk<CreateTaxDeclarationUseCase>()
    private val outScope = TaxScope(ScopeStatus.OUT_OF_SCOPE, ScopeReason.FORCED_OVER_3B, emptyList())

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getList(any(), any()) } returns AppResult.Success(DeclarationPage(listOf(declaration("a")), null))
        coEvery { getSummary(any()) } returns AppResult.Success(summary())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun started() =
        TaxDeclarationListViewModel(SavedStateHandle(), taxChecker(manage = true), fakeClock(), getList, getSummary, create)
            .also { it.onEvent(TaxDeclarationListUiEvent.OnScreenResumed) }

    private fun TaxDeclarationListViewModel.sheet(e: SheetEvent) = onEvent(TaxDeclarationListUiEvent.OnSheet(e))

    @Test
    fun `scope cua nam lay tu tong quan va gioi han loai tu may chu`() {
        coEvery { getSummary(2026) } returns AppResult.Success(summary().copy(scope = TaxScope(availableTypes = listOf(TaxPeriodType.QUARTER))))
        val vm = started()
        vm.sheet(SheetEvent.Open)
        val scope = vm.uiState.value.scopeOf(2026)
        assertTrue(scope.offers(TaxPeriodType.QUARTER))
        assertFalse(scope.offers(TaxPeriodType.ANNUAL_NOTICE))
    }

    @Test
    fun `nam ngoai pham vi thi tao ban nhap khong goi API`() {
        coEvery { getSummary(2026) } returns AppResult.Success(summary().copy(scope = outScope))
        val vm = started()
        vm.sheet(SheetEvent.Open)
        vm.sheet(SheetEvent.TypeSelected(TaxPeriodType.ANNUAL_NOTICE))
        vm.sheet(SheetEvent.Create)
        coVerify(exactly = 0) { create(any(), any()) }
    }

    @Test
    fun `loai khong nam trong available_types thi khong tao`() {
        coEvery { getSummary(2026) } returns AppResult.Success(summary().copy(scope = TaxScope(availableTypes = listOf(TaxPeriodType.QUARTER))))
        val vm = started()
        vm.sheet(SheetEvent.Open)
        vm.sheet(SheetEvent.TypeSelected(TaxPeriodType.ANNUAL_NOTICE))
        vm.sheet(SheetEvent.Create)
        coVerify(exactly = 0) { create(any(), any()) }
    }

    @Test
    fun `loi tong quan khong chan tao, dung scope mac dinh`() {
        coEvery { getSummary(any()) } returns AppResult.Failure(apiError("INTERNAL", 500))
        coEvery { create(any(), any()) } returns AppResult.Success(DraftResult(detail("n1"), created = true))
        val vm = started()
        vm.sheet(SheetEvent.Open)
        vm.sheet(SheetEvent.TypeSelected(TaxPeriodType.ANNUAL_NOTICE))
        vm.sheet(SheetEvent.Create)
        coVerify(exactly = 1) { create(any(), any()) }
    }

    private fun failCreate(code: String, details: Map<String, Any?>? = null): TaxDeclarationListViewModel {
        coEvery { create(any(), any()) } returns AppResult.Failure(apiError(code, 422, details))
        val vm = started()
        vm.sheet(SheetEvent.Open)
        vm.sheet(SheetEvent.TypeSelected(TaxPeriodType.ANNUAL_NOTICE))
        vm.sheet(SheetEvent.Create)
        return vm
    }

    @Test
    fun `TAX_OUT_OF_SCOPE mang reason thanh ScopeOut`() {
        val vm = failCreate("TAX_OUT_OF_SCOPE", mapOf("reason" to "FORCED_OVER_3B"))
        assertEquals(NewDeclarationError.ScopeOut("FORCED_OVER_3B"), vm.uiState.value.sheet!!.error)
    }

    @Test
    fun `TAX_PROFIT_METHOD_UNSUPPORTED thanh ProfitUnsupported`() {
        val vm = failCreate("TAX_PROFIT_METHOD_UNSUPPORTED", mapOf("tax_year" to 2026, "supported_method" to "REVENUE_PERCENT"))
        assertEquals(NewDeclarationError.ProfitUnsupported, vm.uiState.value.sheet!!.error)
    }

    @Test
    fun `sheetWhy theo thu tu uu tien, ngoai pham vi thang moi ly do khac`() {
        val base = NewDeclarationSheetState(year = 2026)
        val env = NewDeclarationSheetEnv(listOf(2026), canManage = true, writeEnabled = true, isOnline = true)
        assertEquals(SheetWhy.PickType, sheetWhy(base, env))
        assertEquals(SheetWhy.PickQuarter, sheetWhy(base.copy(type = TaxPeriodType.QUARTER), env))
        assertNull(sheetWhy(base.copy(type = TaxPeriodType.QUARTER, quarter = 1), env))
        assertEquals(SheetWhy.Offline, sheetWhy(base, env.copy(isOnline = false)))
        assertEquals(SheetWhy.ReadOnly, sheetWhy(base, env.copy(isReadOnly = true, isOnline = false)))
        assertEquals(SheetWhy.OutOfScope, sheetWhy(base, env.copy(scope = outScope, isReadOnly = true, isOnline = false)))
    }

    @Test
    fun `nguoi chi xem khong bi chan boi goi het han`() {
        val base = NewDeclarationSheetState(year = 2026, type = TaxPeriodType.ANNUAL_NOTICE)
        val env = NewDeclarationSheetEnv(listOf(2026), canManage = false, writeEnabled = false, isOnline = true, isReadOnly = true)
        assertNull(sheetWhy(base, env))
    }

    @Test
    fun `cardTone qua han thang, con lai theo trang thai`() {
        val draft = declaration(status = DeclarationStatus.DRAFT)
        assertEquals(ChipTone.Error, cardTone(draft, overdue = true))
        assertEquals(ChipTone.Warning, cardTone(draft, overdue = false))
        assertEquals(ChipTone.Info, cardTone(declaration(status = DeclarationStatus.FINALIZED), false))
        assertEquals(ChipTone.Success, cardTone(declaration(status = DeclarationStatus.SUBMITTED), false))
        assertEquals(ChipTone.Neutral, cardTone(declaration(status = null), false))
    }
}

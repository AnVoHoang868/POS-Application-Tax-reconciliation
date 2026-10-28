package com.pos.tax.reconciliation.ui.feature.supplier_debts

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportSupplierRef
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtReceiptRef
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtStatus
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtSummary
import com.pos.tax.reconciliation.domain.model.supplierdebt.SupplierDebt
import com.pos.tax.reconciliation.domain.model.supplierdebt.SupplierDebtFilter
import com.pos.tax.reconciliation.domain.model.supplierdebt.TopSupplierDebt
import com.pos.tax.reconciliation.domain.usecase.supplierdebt.GetDebtSummaryUseCase
import com.pos.tax.reconciliation.domain.usecase.supplierdebt.GetSupplierDebtsUseCase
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** QA M7: khoảng trống `SupplierDebtsViewModel` (danh sách, bộ lọc, phân trang, lỗi). */
@OptIn(ExperimentalCoroutinesApi::class)
class SupplierDebtsViewModelTest {

    private val getDebts = mockk<GetSupplierDebtsUseCase>()
    private val getSummary = mockk<GetDebtSummaryUseCase>()

    private fun debt(id: String, status: DebtStatus = DebtStatus.UNPAID, remain: Long = 1_000L) = SupplierDebt(
        id = id, supplier = ImportSupplierRef("sup-1", "NCC"), receipt = DebtReceiptRef("r-$id", "PN$id", null, remain, 0L),
        totalAmount = remain, paidAmount = 0L, remainAmount = remain, dueDate = null, status = status,
        isOverdue = false, overdueDays = 0, note = null, createdAt = null
    )

    private val summary = DebtSummary(5_000L, 1_000L, 3, 1, 2, emptyList())
    private val top = TopSupplierDebt("sup-9", "NCC chín", 4_000L, 0L, 2)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getSummary() } returns AppResult.Success(summary)
        coEvery { getDebts(any(), null) } returns AppResult.Success(PagedResult(listOf(debt("d1"), debt("d2")), "c1", 3L))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun newVm() = SupplierDebtsViewModel(getDebts, getSummary)

    @Test
    fun `mo man hinh tai danh sach va tong quan`() {
        val vm = newVm()
        vm.onEvent(SupplierDebtsUiEvent.OnScreenResumed)
        val s = vm.uiState.value
        assertEquals(listOf("d1", "d2"), s.debts.map { it.id })
        assertEquals(summary, s.summary)
        assertEquals("c1", s.nextCursor)
        assertEquals(3L, s.total)
        assertFalse(s.isLoading)
        assertNull(s.loadError)
    }

    @Test
    fun `chon bo loc qua han goi may chu voi overdue true`() {
        coEvery { getDebts(SupplierDebtFilter(overdue = true), null) } returns
            AppResult.Success(PagedResult(listOf(debt("od")), null, 1L))
        val vm = newVm()
        vm.onEvent(SupplierDebtsUiEvent.OnFilterSelected(DebtQuickFilter.OVERDUE))
        assertEquals(listOf("od"), vm.uiState.value.debts.map { it.id })
        assertTrue(vm.uiState.value.hasActiveFilter)
        coVerify { getDebts(SupplierDebtFilter(supplierId = null, status = null, overdue = true), null) }
    }

    @Test
    fun `loc theo trang thai chua tra va tra mot phan`() {
        coEvery { getDebts(any(), null) } returns AppResult.Success(PagedResult(emptyList(), null, 0L))
        val vm = newVm()
        vm.onEvent(SupplierDebtsUiEvent.OnFilterSelected(DebtQuickFilter.UNPAID))
        coVerify { getDebts(SupplierDebtFilter(status = DebtStatus.UNPAID), null) }
        vm.onEvent(SupplierDebtsUiEvent.OnFilterSelected(DebtQuickFilter.PARTIAL))
        coVerify { getDebts(SupplierDebtFilter(status = DebtStatus.PARTIAL), null) }
        assertTrue(vm.uiState.value.debts.isEmpty())
    }

    @Test
    fun `loc theo nha cung cap van giu danh sach nha cung cap no nhieu nhat de doi lua chon`() {
        val withTop = summary.copy(topSuppliers = listOf(top))
        coEvery { getSummary() } returns AppResult.Success(withTop)
        val vm = newVm()
        vm.onEvent(SupplierDebtsUiEvent.OnScreenResumed)
        vm.onEvent(SupplierDebtsUiEvent.OnSupplierSelected(top))
        assertEquals(listOf(top), vm.uiState.value.summary?.topSuppliers)
        assertEquals(top, vm.uiState.value.supplierFilter)
    }

    @Test
    fun `chon roi bo nha cung cap thi loc theo supplierId roi bo loc`() {
        val vm = newVm()
        vm.onEvent(SupplierDebtsUiEvent.OnSupplierSelected(top))
        coVerify { getDebts(SupplierDebtFilter(supplierId = "sup-9"), null) }
        assertTrue(vm.uiState.value.hasActiveFilter)
        vm.onEvent(SupplierDebtsUiEvent.OnClearSupplier)
        assertNull(vm.uiState.value.supplierFilter)
        assertFalse(vm.uiState.value.hasActiveFilter)
    }

    @Test
    fun `tai them noi tiep danh sach bang cursor`() {
        coEvery { getDebts(any(), "c1") } returns AppResult.Success(PagedResult(listOf(debt("d3")), null, 3L))
        val vm = newVm()
        vm.onEvent(SupplierDebtsUiEvent.OnScreenResumed)
        vm.onEvent(SupplierDebtsUiEvent.OnLoadMore)
        assertEquals(listOf("d1", "d2", "d3"), vm.uiState.value.debts.map { it.id })
        assertNull(vm.uiState.value.nextCursor)
        // Het trang: tai them khong goi nua
        vm.onEvent(SupplierDebtsUiEvent.OnLoadMore)
        coVerify(exactly = 1) { getDebts(any(), "c1") }
    }

    @Test
    fun `loi tai danh sach hien thong bao va tong quan loi khong chan danh sach`() {
        coEvery { getSummary() } returns AppResult.Failure(AppError.Network())
        val ok = newVm().also { it.onEvent(SupplierDebtsUiEvent.OnScreenResumed) }
        assertEquals(2, ok.uiState.value.debts.size)
        assertNull(ok.uiState.value.summary)

        coEvery { getDebts(any(), null) } returns AppResult.Failure(AppError.Network())
        val bad = newVm().also { it.onEvent(SupplierDebtsUiEvent.OnRefresh) }
        assertNotNull(bad.uiState.value.loadError)
        assertFalse(bad.uiState.value.isLoading)
    }
}

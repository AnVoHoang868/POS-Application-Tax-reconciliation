package com.pos.tax.reconciliation.ui.feature.imports.form.picker

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.supplier.SupplierFilter
import com.pos.tax.reconciliation.domain.usecase.supplier.GetSuppliersUseCase
import com.pos.tax.reconciliation.ui.feature.imports.sampleSupplier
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
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SupplierPickerViewModelTest {

    private val scheduler = TestCoroutineScheduler()
    private val getSuppliers = mockk<GetSuppliersUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher(scheduler))
        coEvery { getSuppliers(any(), null) } returns AppResult.Success(
            PagedResult(listOf(sampleSupplier("sup-1"), sampleSupplier("sup-2")), "n1", 3)
        )
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `mo bang chon chi tai nha cung cap dang hop tac`() = runTest {
        val vm = SupplierPickerViewModel(getSuppliers)
        vm.onEvent(SupplierPickerUiEvent.OnShown)
        coVerify { getSuppliers(SupplierFilter(query = "", status = "ACTIVE"), null) }
        assertEquals(listOf("sup-1", "sup-2"), vm.uiState.value.suppliers.map { it.id })
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `tim kiem co debounce va bo khoang trang`() = runTest {
        val vm = SupplierPickerViewModel(getSuppliers)
        vm.onEvent(SupplierPickerUiEvent.OnQueryChanged("  An "))
        scheduler.advanceTimeBy(400)
        scheduler.runCurrent()
        coVerify(exactly = 1) { getSuppliers(SupplierFilter(query = "An", status = "ACTIVE"), null) }
    }

    @Test
    fun `tai them noi tiep va het trang thi dung`() = runTest {
        coEvery { getSuppliers(any(), "n1") } returns AppResult.Success(PagedResult(listOf(sampleSupplier("sup-3")), null, 3))
        val vm = SupplierPickerViewModel(getSuppliers)
        vm.onEvent(SupplierPickerUiEvent.OnShown)
        vm.onEvent(SupplierPickerUiEvent.OnLoadMore)
        assertEquals(3, vm.uiState.value.suppliers.size)
        assertNull(vm.uiState.value.nextCursor)
        vm.onEvent(SupplierPickerUiEvent.OnLoadMore)
        coVerify(exactly = 1) { getSuppliers(any(), "n1") }
    }

    @Test
    fun `loi tai thi luu loadError`() = runTest {
        coEvery { getSuppliers(any(), null) } returns AppResult.Failure(AppError.Network("Mất mạng"))
        val vm = SupplierPickerViewModel(getSuppliers)
        vm.onEvent(SupplierPickerUiEvent.OnShown)
        assertEquals("Mất mạng", vm.uiState.value.loadError)
    }
}

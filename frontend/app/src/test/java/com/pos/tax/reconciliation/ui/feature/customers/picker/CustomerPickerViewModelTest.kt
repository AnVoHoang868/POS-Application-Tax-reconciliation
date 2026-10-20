package com.pos.tax.reconciliation.ui.feature.customers.picker

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.customer.CustomerFilter
import com.pos.tax.reconciliation.domain.usecase.customer.GetCustomersUseCase
import com.pos.tax.reconciliation.ui.feature.customers.sampleCustomer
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
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CustomerPickerViewModelTest {

    private val scheduler = TestCoroutineScheduler()
    private val getCustomers = mockk<GetCustomersUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher(scheduler))
        coEvery { getCustomers(any(), null) } returns AppResult.Success(
            PagedResult(listOf(sampleCustomer("a"), sampleCustomer("b")), nextCursor = "n1", total = 3)
        )
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `chi tai khach dang hoat dong`() = runTest {
        val vm = CustomerPickerViewModel(getCustomers)
        vm.onEvent(CustomerPickerUiEvent.OnShown)
        coVerify { getCustomers(CustomerFilter("", "ACTIVE"), null) }
        assertEquals(listOf("a", "b"), vm.uiState.value.customers.map { it.id })
    }

    @Test
    fun `tim kiem co debounce`() = runTest {
        val vm = CustomerPickerViewModel(getCustomers)
        vm.onEvent(CustomerPickerUiEvent.OnShown)
        vm.onEvent(CustomerPickerUiEvent.OnQueryChanged("098"))
        coVerify(exactly = 0) { getCustomers(CustomerFilter("098", "ACTIVE"), null) }
        scheduler.advanceTimeBy(400)
        coVerify(exactly = 1) { getCustomers(CustomerFilter("098", "ACTIVE"), null) }
    }

    @Test
    fun `tai them noi tiep`() = runTest {
        coEvery { getCustomers(any(), "n1") } returns AppResult.Success(PagedResult(listOf(sampleCustomer("c")), null, 3))
        val vm = CustomerPickerViewModel(getCustomers)
        vm.onEvent(CustomerPickerUiEvent.OnShown)
        vm.onEvent(CustomerPickerUiEvent.OnLoadMore)
        assertEquals(listOf("a", "b", "c"), vm.uiState.value.customers.map { it.id })
        assertFalse(vm.uiState.value.isLoadingMore)
    }

    @Test
    fun `loi tai danh sach hien thong bao`() = runTest {
        coEvery { getCustomers(any(), null) } returns AppResult.Failure(AppError.Network("mat mang"))
        val vm = CustomerPickerViewModel(getCustomers)
        vm.onEvent(CustomerPickerUiEvent.OnShown)
        assertEquals("mat mang", vm.uiState.value.loadError)
    }
}

package com.pos.tax.reconciliation.ui.feature.customers

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.customer.CustomerFilter
import com.pos.tax.reconciliation.domain.model.store.LoyaltyConfig
import com.pos.tax.reconciliation.domain.usecase.customer.GetCustomersUseCase
import com.pos.tax.reconciliation.domain.usecase.store.GetLoyaltyConfigUseCase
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CustomerListViewModelTest {

    private val scheduler = TestCoroutineScheduler()
    private val getCustomers = mockk<GetCustomersUseCase>()
    private val getLoyalty = mockk<GetLoyaltyConfigUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher(scheduler))
        coEvery { getCustomers(any(), null) } returns AppResult.Success(
            PagedResult(listOf(sampleCustomer("a"), sampleCustomer("b")), nextCursor = "n1", total = 3)
        )
        coEvery { getLoyalty() } returns AppResult.Success(LoyaltyConfig(10_000, 1_000))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(create: Boolean = true): CustomerListViewModel {
        val checker = PermissionChecker()
        if (create) checker.update(listOf(Permissions.SALE_CREATE))
        return CustomerListViewModel(checker, getCustomers, getLoyalty)
    }

    @Test
    fun `quyen sale create quyet dinh canCreate`() {
        assertTrue(vm(true).uiState.value.canCreate)
        assertFalse(vm(false).uiState.value.canCreate)
    }

    @Test
    fun `lan hien thi dau tai danh sach va cau hinh tich diem`() = runTest {
        val vm = vm()
        vm.onEvent(CustomerListUiEvent.OnScreenResumed)
        val s = vm.uiState.value
        assertFalse(s.isLoading)
        assertEquals(listOf("a", "b"), s.customers.map { it.id })
        assertEquals(3L, s.total)
        assertEquals("n1", s.nextCursor)
        assertTrue(s.loyaltyEnabled)
    }

    @Test
    fun `loi doc cau hinh tich diem thi an diem va van hien danh sach`() = runTest {
        coEvery { getLoyalty() } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.onEvent(CustomerListUiEvent.OnScreenResumed)
        assertFalse(vm.uiState.value.loyaltyEnabled)
        assertEquals(2, vm.uiState.value.customers.size)
    }

    @Test
    fun `cau hinh tich diem tat thi an diem`() = runTest {
        coEvery { getLoyalty() } returns AppResult.Success(LoyaltyConfig.Disabled)
        val vm = vm()
        vm.onEvent(CustomerListUiEvent.OnScreenResumed)
        assertFalse(vm.uiState.value.loyaltyEnabled)
    }

    @Test
    fun `loi tai danh sach hien thong bao va nut thu lai`() = runTest {
        coEvery { getCustomers(any(), null) } returns AppResult.Failure(AppError.Network("mat mang"))
        val vm = vm()
        vm.onEvent(CustomerListUiEvent.OnScreenResumed)
        assertEquals("mat mang", vm.uiState.value.loadError)
        assertTrue(vm.uiState.value.customers.isEmpty())
    }

    @Test
    fun `tim kiem co debounce roi moi goi may chu`() = runTest {
        val vm = vm()
        vm.onEvent(CustomerListUiEvent.OnScreenResumed)
        vm.onEvent(CustomerListUiEvent.OnQueryChanged("098"))
        coVerify(exactly = 0) { getCustomers(CustomerFilter("098", null), null) }
        scheduler.advanceTimeBy(400)
        coVerify(exactly = 1) { getCustomers(CustomerFilter("098", null), null) }
    }

    @Test
    fun `chon bo loc trang thai tai lai ngay`() = runTest {
        val vm = vm()
        vm.onEvent(CustomerListUiEvent.OnScreenResumed)
        vm.onEvent(CustomerListUiEvent.OnStatusSelected("INACTIVE"))
        coVerify { getCustomers(CustomerFilter("", "INACTIVE"), null) }
        assertTrue(vm.uiState.value.hasActiveFilter)
    }

    @Test
    fun `tai them noi tiep theo cursor`() = runTest {
        coEvery { getCustomers(any(), "n1") } returns AppResult.Success(
            PagedResult(listOf(sampleCustomer("c")), nextCursor = null, total = 3)
        )
        val vm = vm()
        vm.onEvent(CustomerListUiEvent.OnScreenResumed)
        vm.onEvent(CustomerListUiEvent.OnLoadMore)
        val s = vm.uiState.value
        assertEquals(listOf("a", "b", "c"), s.customers.map { it.id })
        assertEquals(null, s.nextCursor)
        assertFalse(s.isLoadingMore)
    }

    @Test
    fun `het trang thi khong tai them`() = runTest {
        coEvery { getCustomers(any(), null) } returns AppResult.Success(PagedResult(listOf(sampleCustomer("a")), null, 1))
        val vm = vm()
        vm.onEvent(CustomerListUiEvent.OnScreenResumed)
        vm.onEvent(CustomerListUiEvent.OnLoadMore)
        coVerify(exactly = 1) { getCustomers(any(), any()) }
        assertNotNull(vm.uiState.value)
    }
}

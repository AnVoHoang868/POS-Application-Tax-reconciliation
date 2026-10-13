package com.pos.tax.reconciliation.ui.feature.customers

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.customer.CustomerDetail
import com.pos.tax.reconciliation.domain.model.customer.CustomerInvoice
import com.pos.tax.reconciliation.domain.model.store.LoyaltyConfig
import com.pos.tax.reconciliation.domain.usecase.customer.DeleteCustomerUseCase
import com.pos.tax.reconciliation.domain.usecase.customer.GetCustomerInvoicesUseCase
import com.pos.tax.reconciliation.domain.usecase.customer.GetCustomerUseCase
import com.pos.tax.reconciliation.domain.usecase.store.GetLoyaltyConfigUseCase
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CustomerDetailViewModelTest {

    private val getCustomer = mockk<GetCustomerUseCase>()
    private val getInvoices = mockk<GetCustomerInvoicesUseCase>()
    private val deleteCustomer = mockk<DeleteCustomerUseCase>()
    private val getLoyalty = mockk<GetLoyaltyConfigUseCase>()

    private val invoice = CustomerInvoice("i1", "HD001", 100_000L, "COMPLETED", null, null)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getCustomer("c1") } returns AppResult.Success(
            CustomerDetail(sampleCustomer("c1", "An"), orderCount = 2, totalSpent = 300_000L, createdAt = null)
        )
        coEvery { getInvoices("c1", null) } returns AppResult.Success(PagedResult(listOf(invoice), "n1", 5))
        coEvery { getLoyalty() } returns AppResult.Success(LoyaltyConfig(10_000, 1_000))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(vararg perms: String): CustomerDetailViewModel {
        val checker = PermissionChecker().apply { update(perms.toList()) }
        return CustomerDetailViewModel(
            SavedStateHandle(mapOf(ARG_CUSTOMER_ID to "c1")), checker, getCustomer, getInvoices, deleteCustomer, getLoyalty
        )
    }

    @Test
    fun `sua can sale create, xoa can customer manage`() {
        val onlySale = vm(Permissions.SALE_CREATE).uiState.value
        assertTrue(onlySale.canEdit)
        assertFalse(onlySale.canDelete)
        val manager = vm(Permissions.SALE_CREATE, Permissions.CUSTOMER_MANAGE).uiState.value
        assertTrue(manager.canDelete)
    }

    @Test
    fun `tai chi tiet, lich su mua va cau hinh tich diem`() = runTest {
        val vm = vm(Permissions.SALE_CREATE)
        vm.onEvent(CustomerDetailUiEvent.OnScreenResumed)
        val s = vm.uiState.value
        assertEquals("An", s.detail?.customer?.name)
        assertEquals(listOf("i1"), s.invoices.map { it.id })
        assertTrue(s.invoicesLoaded)
        assertTrue(s.loyalty.isEnabled)
    }

    @Test
    fun `loi tai chi tiet hien thong bao`() = runTest {
        coEvery { getCustomer("c1") } returns AppResult.Failure(AppError.Network("mat mang"))
        val vm = vm(Permissions.SALE_CREATE)
        vm.onEvent(CustomerDetailUiEvent.OnScreenResumed)
        assertEquals("mat mang", vm.uiState.value.loadError)
    }

    @Test
    fun `nguoi khong co customer manage khong mo duoc hop thoai xoa`() = runTest {
        val vm = vm(Permissions.SALE_CREATE)
        vm.onEvent(CustomerDetailUiEvent.OnDeleteClick)
        assertFalse(vm.uiState.value.confirmDelete)
        vm.onEvent(CustomerDetailUiEvent.OnConfirmDelete)
        coVerify(exactly = 0) { deleteCustomer(any()) }
    }

    @Test
    fun `xoa thanh cong phat Deleted`() = runTest {
        coEvery { deleteCustomer("c1") } returns AppResult.Success(Unit)
        val vm = vm(Permissions.SALE_CREATE, Permissions.CUSTOMER_MANAGE)
        vm.onEvent(CustomerDetailUiEvent.OnDeleteClick)
        assertTrue(vm.uiState.value.confirmDelete)
        vm.uiEffect.test {
            vm.onEvent(CustomerDetailUiEvent.OnConfirmDelete)
            assertEquals(CustomerDetailUiEffect.Deleted, awaitItem())
        }
        assertFalse(vm.uiState.value.confirmDelete)
    }

    @Test
    fun `xoa that bai dong hop thoai va bao loi`() = runTest {
        coEvery { deleteCustomer("c1") } returns AppResult.Failure(AppError.Api(403, "FORBIDDEN", "khong co quyen"))
        val vm = vm(Permissions.SALE_CREATE, Permissions.CUSTOMER_MANAGE)
        vm.onEvent(CustomerDetailUiEvent.OnDeleteClick)
        vm.uiEffect.test {
            vm.onEvent(CustomerDetailUiEvent.OnConfirmDelete)
            assertEquals(CustomerDetailUiEffect.ShowToast("khong co quyen"), awaitItem())
        }
        assertFalse(vm.uiState.value.isDeleting)
        assertFalse(vm.uiState.value.confirmDelete)
    }
}

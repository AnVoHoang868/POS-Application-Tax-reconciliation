package com.pos.tax.reconciliation.ui.feature.reports.inventory

import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.reports.InventoryPage
import com.pos.tax.reconciliation.domain.usecase.reports.GetInventoryValuationUseCase
import com.pos.tax.reconciliation.ui.feature.reports.ReportError
import com.pos.tax.reconciliation.ui.feature.reports.ReportMessage
import com.pos.tax.reconciliation.ui.feature.reports.ReportsUiEffect
import com.pos.tax.reconciliation.ui.feature.reports.inventoryPage
import com.pos.tax.reconciliation.ui.feature.reports.reportChecker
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

/** Stock sub screen: first page, cursor paging, the "include zero" switch and its errors. No period involved. */
@OptIn(ExperimentalCoroutinesApi::class)
class InventoryViewModelTest {

    private val getInventory = mockk<GetInventoryValuationUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getInventory(null, any()) } returns AppResult.Success(inventoryPage(listOf("i1", "i2"), cursor = null))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(flags: List<String> = listOf(Permissions.REPORT_VIEW)) = InventoryViewModel(reportChecker(flags), getInventory)

    private fun api(code: String, status: Int = 400) = AppError.Api(status, code, "message that must never be matched")

    @Test
    fun `it loads the first page`() {
        assertEquals(listOf("i1", "i2"), vm().uiState.value.inventory.data?.items?.map { it.productId })
        coVerify(exactly = 1) { getInventory(null, false) }
    }

    @Test
    fun `without report view nothing is requested`() {
        assertTrue(vm(listOf(Permissions.SALE_CREATE)).uiState.value.access.noPermission)
        coVerify(exactly = 0) { getInventory(any(), any()) }
    }

    @Test
    fun `load more follows the cursor, appends and stops at the last page`() {
        coEvery { getInventory(null, false) } returns AppResult.Success(inventoryPage(listOf("i1"), cursor = "c1"))
        coEvery { getInventory("c1", false) } returns AppResult.Success(inventoryPage(listOf("i2"), cursor = null, totalValue = 999))
        val vm = vm()
        assertTrue(vm.uiState.value.hasMore)

        vm.onEvent(InventoryUiEvent.OnLoadMore)
        val s = vm.uiState.value
        assertEquals(listOf("i1", "i2"), s.inventory.data?.items?.map { it.productId })
        assertEquals(999L, s.inventory.data?.totalValue)
        assertFalse(s.hasMore)
        assertFalse(s.loadingMore)

        vm.onEvent(InventoryUiEvent.OnLoadMore)
        coVerify(exactly = 1) { getInventory("c1", false) }
    }

    @Test
    fun `a second load more while one runs sends one request`() {
        coEvery { getInventory(null, false) } returns AppResult.Success(inventoryPage(listOf("i1"), cursor = "c1"))
        val gate = CompletableDeferred<AppResult<InventoryPage>>()
        coEvery { getInventory("c1", false) } coAnswers { gate.await() }
        val vm = vm()
        vm.onEvent(InventoryUiEvent.OnLoadMore)
        assertTrue(vm.uiState.value.loadingMore)
        vm.onEvent(InventoryUiEvent.OnLoadMore)
        gate.complete(AppResult.Success(inventoryPage(listOf("i2"), cursor = null)))
        coVerify(exactly = 1) { getInventory("c1", false) }
        assertEquals(2, vm.uiState.value.inventory.data?.items?.size)
    }

    @Test
    fun `a failed page keeps the items and marks the footer for retry`() {
        coEvery { getInventory(null, false) } returns AppResult.Success(inventoryPage(listOf("i1"), cursor = "c1"))
        coEvery { getInventory("c1", false) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.onEvent(InventoryUiEvent.OnLoadMore)
        val s = vm.uiState.value
        assertTrue(s.moreFailed)
        assertFalse(s.loadingMore)
        assertEquals(1, s.inventory.data?.items?.size)
        assertNull(s.inventory.error)

        coEvery { getInventory("c1", false) } returns AppResult.Success(inventoryPage(listOf("i2"), cursor = null))
        vm.onEvent(InventoryUiEvent.OnLoadMore)
        assertFalse(vm.uiState.value.moreFailed)
        assertEquals(2, vm.uiState.value.inventory.data?.items?.size)
    }

    @Test
    fun `include zero reloads from the first page`() {
        coEvery { getInventory(null, true) } returns AppResult.Success(inventoryPage(listOf("z1", "z2", "z3"), cursor = null))
        val vm = vm()
        vm.onEvent(InventoryUiEvent.OnIncludeZeroChanged(true))
        assertTrue(vm.uiState.value.includeZero)
        assertEquals(3, vm.uiState.value.inventory.data?.items?.size)
        coVerify(exactly = 1) { getInventory(null, true) }
    }

    @Test
    fun `first page failure is a blocking error and retry loads again`() {
        coEvery { getInventory(null, false) } returns AppResult.Failure(api("ENTITLEMENT_REQUIRED", 403))
        val vm = vm()
        assertEquals(ReportError.Entitlement, vm.uiState.value.inventory.error)
        assertNull(vm.uiState.value.inventory.data)

        coEvery { getInventory(null, false) } returns AppResult.Success(inventoryPage(listOf("i1"), cursor = null))
        vm.onEvent(InventoryUiEvent.OnRetry)
        assertNotNull(vm.uiState.value.inventory.data)
    }

    @Test
    fun `a failed reload with data on screen only warns`() = runTest {
        val vm = vm()
        coEvery { getInventory(null, false) } returns AppResult.Failure(AppError.Network())
        vm.uiEffect.test {
            vm.onEvent(InventoryUiEvent.OnRetry)
            assertEquals(ReportsUiEffect.ShowMessage(ReportMessage.RefreshFailed), awaitItem())
        }
        assertNotNull(vm.uiState.value.inventory.data)
        assertNull(vm.uiState.value.inventory.error)
    }

    @Test
    fun `back online retries a failed first page`() {
        coEvery { getInventory(null, false) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        coEvery { getInventory(null, false) } returns AppResult.Success(inventoryPage(listOf("i1"), cursor = null))
        vm.onEvent(InventoryUiEvent.OnConnectivityChanged(false))
        vm.onEvent(InventoryUiEvent.OnConnectivityChanged(true))
        assertNotNull(vm.uiState.value.inventory.data)
    }
}

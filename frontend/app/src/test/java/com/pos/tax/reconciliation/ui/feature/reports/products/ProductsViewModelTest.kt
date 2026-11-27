package com.pos.tax.reconciliation.ui.feature.reports.products

import androidx.lifecycle.SavedStateHandle
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.reports.ProductRank
import com.pos.tax.reconciliation.domain.model.reports.QuickRange
import com.pos.tax.reconciliation.domain.usecase.reports.GetTopProductsUseCase
import com.pos.tax.reconciliation.ui.feature.reports.PeriodEvent
import com.pos.tax.reconciliation.ui.feature.reports.ReportError
import com.pos.tax.reconciliation.ui.feature.reports.TEST_LAST_MONTH
import com.pos.tax.reconciliation.ui.feature.reports.TEST_THIS_MONTH
import com.pos.tax.reconciliation.ui.feature.reports.reportChecker
import com.pos.tax.reconciliation.ui.feature.reports.testClock
import com.pos.tax.reconciliation.ui.feature.reports.topProduct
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

/** Top products sub screen: ranking by quantity, revenue or (only with product.write) profit. */
@OptIn(ExperimentalCoroutinesApi::class)
class ProductsViewModelTest {

    private val getTop = mockk<GetTopProductsUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getTop(any(), any()) } returns AppResult.Success(listOf(topProduct("p1")))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(checker: PermissionChecker = reportChecker()) = ProductsViewModel(SavedStateHandle(), testClock, checker, getTop)

    @Test
    fun `it loads the top by quantity for this month`() {
        val s = vm().uiState.value
        assertEquals("p1", s.top.data?.single()?.productId)
        assertEquals(ProductRank.QUANTITY, s.rank)
        coVerify(exactly = 1) { getTop(TEST_THIS_MONTH, ProductRank.QUANTITY) }
    }

    @Test
    fun `without report view nothing is requested`() {
        assertTrue(vm(reportChecker(listOf(Permissions.SALE_CREATE))).uiState.value.access.noPermission)
        coVerify(exactly = 0) { getTop(any(), any()) }
    }

    @Test
    fun `the profit ranking is offered and accepted only with product write`() {
        val without = vm(reportChecker(listOf(Permissions.REPORT_VIEW)))
        assertEquals(listOf(ProductRank.QUANTITY, ProductRank.REVENUE), without.uiState.value.ranks)
        without.onEvent(ProductsUiEvent.OnRankSelected(ProductRank.PROFIT))
        assertEquals(ProductRank.QUANTITY, without.uiState.value.rank)
        coVerify(exactly = 0) { getTop(any(), ProductRank.PROFIT) }

        val with = vm(reportChecker(listOf(Permissions.REPORT_VIEW, Permissions.PRODUCT_WRITE)))
        assertTrue(ProductRank.PROFIT in with.uiState.value.ranks)
        with.onEvent(ProductsUiEvent.OnRankSelected(ProductRank.PROFIT))
        assertEquals(ProductRank.PROFIT, with.uiState.value.rank)
        coVerify(exactly = 1) { getTop(TEST_THIS_MONTH, ProductRank.PROFIT) }
    }

    @Test
    fun `choosing another ranking reloads the list`() {
        val vm = vm()
        vm.onEvent(ProductsUiEvent.OnRankSelected(ProductRank.REVENUE))
        coVerify(exactly = 1) { getTop(TEST_THIS_MONTH, ProductRank.REVENUE) }
        assertNotNull(vm.uiState.value.top.data)
    }

    @Test
    fun `changing the period reloads with the chosen ranking`() {
        val vm = vm()
        vm.onEvent(ProductsUiEvent.OnRankSelected(ProductRank.REVENUE))
        vm.onEvent(ProductsUiEvent.OnPeriod(PeriodEvent.OnQuick(QuickRange.LastMonth)))
        coVerify(exactly = 1) { getTop(TEST_LAST_MONTH, ProductRank.REVENUE) }
        assertEquals(TEST_LAST_MONTH, vm.uiState.value.period.range)
    }

    @Test
    fun `a failure is a blocking error, retry and coming back online load again`() {
        coEvery { getTop(any(), any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        assertEquals(ReportError.Network, vm.uiState.value.top.error)
        assertNull(vm.uiState.value.top.data)

        coEvery { getTop(any(), any()) } returns AppResult.Success(listOf(topProduct("p2")))
        vm.onEvent(ProductsUiEvent.OnConnectivityChanged(false))
        vm.onEvent(ProductsUiEvent.OnConnectivityChanged(true))
        assertEquals("p2", vm.uiState.value.top.data?.single()?.productId)
        assertFalse(vm.uiState.value.top.isLoading)
    }
}

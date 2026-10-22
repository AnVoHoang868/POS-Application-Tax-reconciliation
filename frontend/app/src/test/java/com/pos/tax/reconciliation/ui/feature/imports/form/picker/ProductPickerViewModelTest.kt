package com.pos.tax.reconciliation.ui.feature.imports.form.picker

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.product.ProductFilter
import com.pos.tax.reconciliation.domain.model.product.ProductPage
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.domain.usecase.product.GetProductsUseCase
import com.pos.tax.reconciliation.ui.feature.products.sampleProduct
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
class ProductPickerViewModelTest {

    private val scheduler = TestCoroutineScheduler()
    private val getProducts = mockk<GetProductsUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher(scheduler))
        coEvery { getProducts(any(), null) } returns
            AppResult.Success(ProductPage(listOf(sampleProduct("a"), sampleProduct("b")), "n1", 3))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `chi tim hang hoa GOODS`() = runTest {
        val vm = ProductPickerViewModel(getProducts)
        vm.onEvent(ProductPickerUiEvent.OnShown)
        coVerify { getProducts(ProductFilter(query = "", productType = ProductType.GOODS), null) }
        assertEquals(listOf("a", "b"), vm.uiState.value.products.map { it.id })
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `tim kiem co debounce va bo khoang trang`() = runTest {
        val vm = ProductPickerViewModel(getProducts)
        vm.onEvent(ProductPickerUiEvent.OnQueryChanged("  sua "))
        scheduler.advanceTimeBy(400)
        scheduler.runCurrent()
        coVerify(exactly = 1) { getProducts(ProductFilter(query = "sua", productType = ProductType.GOODS), null) }
    }

    @Test
    fun `tai them noi tiep va het trang thi dung`() = runTest {
        coEvery { getProducts(any(), "n1") } returns AppResult.Success(ProductPage(listOf(sampleProduct("c")), null, 3))
        val vm = ProductPickerViewModel(getProducts)
        vm.onEvent(ProductPickerUiEvent.OnShown)
        vm.onEvent(ProductPickerUiEvent.OnLoadMore)
        assertEquals(3, vm.uiState.value.products.size)
        assertNull(vm.uiState.value.nextCursor)
        vm.onEvent(ProductPickerUiEvent.OnLoadMore)
        coVerify(exactly = 1) { getProducts(any(), "n1") }
    }

    @Test
    fun `loi tai thi luu loadError`() = runTest {
        coEvery { getProducts(any(), null) } returns AppResult.Failure(AppError.Network("Mất mạng"))
        val vm = ProductPickerViewModel(getProducts)
        vm.onEvent(ProductPickerUiEvent.OnShown)
        assertEquals("Mất mạng", vm.uiState.value.loadError)
    }
}

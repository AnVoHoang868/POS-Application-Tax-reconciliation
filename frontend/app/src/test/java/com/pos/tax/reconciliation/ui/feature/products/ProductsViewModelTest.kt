package com.pos.tax.reconciliation.ui.feature.products

import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.product.Category
import com.pos.tax.reconciliation.domain.model.product.ProductFilter
import com.pos.tax.reconciliation.domain.model.product.ProductPage
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.domain.usecase.product.GetCategoriesUseCase
import com.pos.tax.reconciliation.domain.usecase.product.GetProductsUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProductsViewModelTest {

    private val scheduler = TestCoroutineScheduler()
    private val getProducts = mockk<GetProductsUseCase>()
    private val getCategories = mockk<GetCategoriesUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher(scheduler))
        coEvery { getCategories() } returns AppResult.Success(
            listOf(Category("c1", "Phụ kiện", null, true), Category("c2", "Đã ẩn", null, false))
        )
        coEvery { getProducts(any(), null) } returns AppResult.Success(
            ProductPage(listOf(sampleProduct("a"), sampleProduct("b")), nextCursor = "n1", total = 3)
        )
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(write: Boolean = true): ProductsViewModel {
        val checker = PermissionChecker()
        if (write) checker.update(listOf(Permissions.PRODUCT_WRITE))
        return ProductsViewModel(checker, getProducts, getCategories)
    }

    @Test
    fun `quyen product write quyet dinh canWrite`() {
        assertTrue(vm(true).uiState.value.canWrite)
        assertFalse(vm(false).uiState.value.canWrite)
    }

    @Test
    fun `lan hien thi dau tai san pham va danh muc dang hoat dong`() = runTest {
        val vm = vm()
        vm.onEvent(ProductsUiEvent.OnScreenResumed)
        val s = vm.uiState.value
        assertFalse(s.isLoading)
        assertEquals(listOf("a", "b"), s.products.map { it.id })
        assertEquals(3L, s.total)
        assertEquals("n1", s.nextCursor)
        assertEquals(listOf("c1"), s.categories.map { it.id })
    }

    @Test
    fun `loi tai danh sach hien loadError va cho thu lai`() = runTest {
        coEvery { getProducts(any(), null) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.onEvent(ProductsUiEvent.OnScreenResumed)
        assertTrue(vm.uiState.value.loadError != null)
        assertTrue(vm.uiState.value.products.isEmpty())

        coEvery { getProducts(any(), null) } returns AppResult.Success(ProductPage(listOf(sampleProduct("z")), null, 1))
        vm.onEvent(ProductsUiEvent.OnRefresh)
        assertNull(vm.uiState.value.loadError)
        assertEquals(1, vm.uiState.value.products.size)
    }

    @Test
    fun `tai them noi tiep theo cursor va dung khi het trang`() = runTest {
        coEvery { getProducts(any(), "n1") } returns AppResult.Success(
            ProductPage(listOf(sampleProduct("c")), nextCursor = null, total = 3)
        )
        val vm = vm()
        vm.onEvent(ProductsUiEvent.OnScreenResumed)
        vm.onEvent(ProductsUiEvent.OnLoadMore)
        assertEquals(listOf("a", "b", "c"), vm.uiState.value.products.map { it.id })
        assertNull(vm.uiState.value.nextCursor)

        vm.onEvent(ProductsUiEvent.OnLoadMore) // hết trang: không gọi thêm
        coVerify(exactly = 1) { getProducts(any(), "n1") }
    }

    @Test
    fun `chon bo loc tai lai tu dau voi bo loc moi`() = runTest {
        val filter = slot<ProductFilter>()
        coEvery { getProducts(capture(filter), null) } returns AppResult.Success(ProductPage(emptyList(), null, 0))
        val vm = vm()
        vm.onEvent(ProductsUiEvent.OnScreenResumed)

        vm.onEvent(ProductsUiEvent.OnCategorySelected("c1"))
        vm.onEvent(ProductsUiEvent.OnTypeSelected(ProductType.COMBO))
        vm.onEvent(ProductsUiEvent.OnToggleLowStock)

        assertEquals("c1", filter.captured.categoryId)
        assertEquals(ProductType.COMBO, filter.captured.productType)
        assertTrue(filter.captured.lowStock)
        assertTrue(vm.uiState.value.hasActiveFilter)
    }

    @Test
    fun `tim kiem cho 350ms moi goi may chu va gop cac lan go`() = runTest {
        val vm = vm()
        vm.onEvent(ProductsUiEvent.OnScreenResumed)
        vm.onEvent(ProductsUiEvent.OnQueryChanged("c"))
        vm.onEvent(ProductsUiEvent.OnQueryChanged("ch"))
        vm.onEvent(ProductsUiEvent.OnQueryChanged("chuot"))
        scheduler.advanceTimeBy(200); scheduler.runCurrent()
        coVerify(exactly = 1) { getProducts(any(), null) } // chỉ lần tải đầu

        scheduler.advanceTimeBy(300); scheduler.runCurrent()
        coVerify(exactly = 1) { getProducts(match { it.query == "chuot" }, null) }
    }

    @Test
    fun `loi khi tai them chi bao toast va giu danh sach`() = runTest {
        coEvery { getProducts(any(), "n1") } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.onEvent(ProductsUiEvent.OnScreenResumed)
        vm.uiEffect.test {
            vm.onEvent(ProductsUiEvent.OnLoadMore)
            assertTrue(awaitItem() is ProductsUiEffect.ShowToast)
        }
        assertEquals(2, vm.uiState.value.products.size)
        assertFalse(vm.uiState.value.isLoadingMore)
    }
}

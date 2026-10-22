package com.pos.tax.reconciliation.ui.feature.imports.form.picker

import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.product.Category
import com.pos.tax.reconciliation.domain.model.product.ProductForm
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.domain.usecase.product.GetCategoriesUseCase
import com.pos.tax.reconciliation.domain.usecase.product.SaveProductUseCase
import com.pos.tax.reconciliation.ui.common.FieldError
import com.pos.tax.reconciliation.ui.feature.products.sampleProduct
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class QuickAddProductViewModelTest {

    private val getCategories = mockk<GetCategoriesUseCase>()
    private val saveProduct = mockk<SaveProductUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getCategories() } returns AppResult.Success(
            listOf(Category("c1", "Đồ uống", null, true), Category("c2", "Cũ", null, false))
        )
        coEvery { saveProduct(any(), any()) } returns AppResult.Success(sampleProduct(id = "new1"))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun newVm() = QuickAddProductViewModel(getCategories, saveProduct)

    private fun QuickAddProductViewModel.fill(name: String = "Nước suối", price: String = "5000") {
        onEvent(QuickAddProductUiEvent.OnNameChanged(name))
        onEvent(QuickAddProductUiEvent.OnPriceChanged(price))
    }

    @Test
    fun `mo bang chi tai danh muc dang hoat dong`() = runTest {
        val vm = newVm()
        vm.onEvent(QuickAddProductUiEvent.OnShown)
        assertEquals(listOf("c1"), vm.uiState.value.categories.map { it.id })
    }

    @Test
    fun `loi tai danh muc thi bo qua va van tao duoc san pham`() = runTest {
        coEvery { getCategories() } returns AppResult.Failure(AppError.Network())
        val vm = newVm()
        vm.onEvent(QuickAddProductUiEvent.OnShown)
        assertTrue(vm.uiState.value.categories.isEmpty())
        vm.fill()
        assertTrue(vm.uiState.value.canSubmit)
    }

    @Test
    fun `gia ban chi giu chu so bo so 0 dau va toi da 12 chu so`() {
        val vm = newVm()
        vm.onEvent(QuickAddProductUiEvent.OnPriceChanged("00a12.500"))
        assertEquals("12500", vm.uiState.value.sellingPrice)
        vm.onEvent(QuickAddProductUiEvent.OnPriceChanged("1234567890123456"))
        assertEquals(12, vm.uiState.value.sellingPrice.length)
    }

    @Test
    fun `canSubmit can ten va gia`() {
        val vm = newVm()
        assertFalse(vm.uiState.value.canSubmit)
        vm.onEvent(QuickAddProductUiEvent.OnNameChanged("Bút"))
        assertFalse(vm.uiState.value.canSubmit)
        vm.onEvent(QuickAddProductUiEvent.OnPriceChanged("0"))
        assertFalse(vm.uiState.value.canSubmit)
        vm.onEvent(QuickAddProductUiEvent.OnPriceChanged("1"))
        assertTrue(vm.uiState.value.canSubmit)
    }

    @Test
    fun `gui voi gia ban 0 bao loi phai lon hon 0`() {
        val vm = newVm()
        vm.onEvent(QuickAddProductUiEvent.OnNameChanged("Bút"))
        vm.onEvent(QuickAddProductUiEvent.OnPriceChanged("0"))
        vm.onEvent(QuickAddProductUiEvent.OnSubmit)
        assertEquals(FieldError.Res(R.string.m3i_quick_price_positive), vm.uiState.value.priceError)
    }

    @Test
    fun `gui khi thieu ten hoac gia thi bao loi tung o va khong goi may chu`() = runTest {
        val vm = newVm()
        vm.onEvent(QuickAddProductUiEvent.OnSubmit)
        assertEquals(FieldError.Res(R.string.m3i_quick_name_required), vm.uiState.value.nameError)
        assertEquals(FieldError.Res(R.string.m3i_quick_price_required), vm.uiState.value.priceError)
        coVerify(exactly = 0) { saveProduct(any(), any()) }
    }

    @Test
    fun `go lai ten thi xoa loi ten`() {
        val vm = newVm()
        vm.onEvent(QuickAddProductUiEvent.OnSubmit)
        vm.onEvent(QuickAddProductUiEvent.OnNameChanged("A"))
        assertNull(vm.uiState.value.nameError)
    }

    @Test
    fun `tao thanh cong gui form hang hoa va bao Created`() = runTest {
        val forms = mutableListOf<ProductForm>()
        coEvery { saveProduct(capture(forms), any()) } returns AppResult.Success(sampleProduct(id = "new1"))
        val vm = newVm()
        vm.fill(name = "  Nước suối  ", price = "5000")
        vm.onEvent(QuickAddProductUiEvent.OnCategorySelected("c1"))
        vm.onEvent(QuickAddProductUiEvent.OnTrackExpiryChanged(true))
        vm.onEvent(QuickAddProductUiEvent.OnSubmit)

        val f = forms.single()
        assertNotNull(f.id)
        assertEquals("Nước suối", f.name)
        assertEquals(ProductType.GOODS, f.productType)
        assertEquals(5000L, f.sellingPrice)
        assertEquals("DISTRIBUTION_GOODS", f.taxCategoryCode)
        assertTrue(f.trackExpiry)
        assertEquals("c1", f.categoryId)
        coVerify { saveProduct(any(), false) }
        val effect = vm.uiEffect.first() as QuickAddProductUiEffect.Created
        assertEquals("new1", effect.product.id)
        assertFalse(vm.uiState.value.isSaving)
    }

    @Test
    fun `gui lai khi noi dung khong doi thi giu nguyen ma san pham`() = runTest {
        val ids = mutableListOf<String?>()
        coEvery { saveProduct(any(), any()) } answers {
            ids += firstArg<ProductForm>().id
            AppResult.Failure(AppError.Network("Mất mạng"))
        }
        val vm = newVm()
        vm.fill()
        vm.onEvent(QuickAddProductUiEvent.OnSubmit)
        vm.onEvent(QuickAddProductUiEvent.OnSubmit)
        assertEquals(2, ids.size)
        assertEquals(ids[0], ids[1])
    }

    @Test
    fun `doi noi dung sau khi that bai thi sinh ma san pham moi`() = runTest {
        val ids = mutableListOf<String?>()
        coEvery { saveProduct(any(), any()) } answers {
            ids += firstArg<ProductForm>().id
            AppResult.Failure(AppError.Network("Mất mạng"))
        }
        val vm = newVm()
        vm.fill()
        vm.onEvent(QuickAddProductUiEvent.OnSubmit)
        vm.onEvent(QuickAddProductUiEvent.OnNameChanged("Nước khoáng"))
        vm.onEvent(QuickAddProductUiEvent.OnSubmit)
        assertEquals(2, ids.size)
        assertNotEquals(ids[0], ids[1])
    }

    @Test
    fun `that bai bao toast va cho gui lai`() = runTest {
        coEvery { saveProduct(any(), any()) } returns AppResult.Failure(AppError.Network("Mất mạng"))
        val vm = newVm()
        vm.fill()
        vm.onEvent(QuickAddProductUiEvent.OnSubmit)
        assertEquals(QuickAddProductUiEffect.ShowToast("Mất mạng"), vm.uiEffect.first())
        assertFalse(vm.uiState.value.isSaving)
        assertTrue(vm.uiState.value.canSubmit)
    }
}

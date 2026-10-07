package com.pos.tax.reconciliation.ui.feature.products.categories

import android.content.Context
import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.product.Category
import com.pos.tax.reconciliation.domain.usecase.product.DeleteCategoryUseCase
import com.pos.tax.reconciliation.domain.usecase.product.GetCategoriesUseCase
import com.pos.tax.reconciliation.domain.usecase.product.SaveCategoryUseCase
import com.pos.tax.reconciliation.domain.usecase.product.SetCategoryActiveUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CategoriesViewModelTest {

    private val context = mockk<Context>()
    private val getCategories = mockk<GetCategoriesUseCase>()
    private val saveCategory = mockk<SaveCategoryUseCase>()
    private val setActive = mockk<SetCategoryActiveUseCase>()
    private val deleteCategory = mockk<DeleteCategoryUseCase>()

    private val cats = listOf(
        Category("c2", "Zebra", null, true),
        Category("c1", "apple", "Mô tả", true)
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { context.getString(any()) } returns "msg"
        coEvery { getCategories() } returns AppResult.Success(cats)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(write: Boolean = true): CategoriesViewModel {
        val checker = PermissionChecker()
        if (write) checker.update(listOf(Permissions.PRODUCT_WRITE))
        return CategoriesViewModel(context, checker, getCategories, saveCategory, setActive, deleteCategory)
    }

    @Test
    fun `tai danh sach va sap xep theo ten khong phan biet hoa thuong`() {
        val s = vm().uiState.value
        assertFalse(s.isLoading)
        assertEquals(listOf("c1", "c2"), s.categories.map { it.id })
    }

    @Test
    fun `nguoi khong co quyen khong sua duoc`() {
        assertFalse(vm(false).uiState.value.canWrite)
    }

    @Test
    fun `ten trong bi chan ngay o may khach`() = runTest {
        val vm = vm()
        vm.onEvent(CategoriesUiEvent.OnAddClick)
        vm.onEvent(CategoriesUiEvent.OnNameChanged("  "))
        vm.onEvent(CategoriesUiEvent.OnSubmitForm)
        assertNotNull(vm.uiState.value.form!!.nameError)
        coVerify(exactly = 0) { saveCategory(any(), any(), any()) }
    }

    @Test
    fun `luu thanh cong dong form va tai lai`() = runTest {
        coEvery { saveCategory(null, "Mới", "") } returns AppResult.Success(Category("c3", "Mới", null, true))
        val vm = vm()
        vm.onEvent(CategoriesUiEvent.OnAddClick)
        vm.onEvent(CategoriesUiEvent.OnNameChanged("Mới"))
        vm.uiEffect.test {
            vm.onEvent(CategoriesUiEvent.OnSubmitForm)
            assertTrue(awaitItem() is CategoriesUiEffect.ShowToast)
        }
        assertNull(vm.uiState.value.form)
        coVerify(atLeast = 2) { getCategories() }
    }

    @Test
    fun `trung ten hien loi ngay tai o nhap`() = runTest {
        coEvery { saveCategory(null, "Phụ kiện", "") } returns AppResult.Failure(
            AppError.Api(409, "CATEGORY_NAME_ALREADY_USED", "Tên đã dùng")
        )
        val vm = vm()
        vm.onEvent(CategoriesUiEvent.OnAddClick)
        vm.onEvent(CategoriesUiEvent.OnNameChanged("Phụ kiện"))
        vm.onEvent(CategoriesUiEvent.OnSubmitForm)
        assertEquals("Tên đã dùng", vm.uiState.value.form!!.nameError)
        assertFalse(vm.uiState.value.isSubmitting)
    }

    @Test
    fun `sua danh muc dien san du lieu cu`() {
        val vm = vm()
        vm.onEvent(CategoriesUiEvent.OnEditClick(cats[1]))
        val form = vm.uiState.value.form!!
        assertEquals("apple", form.name)
        assertEquals("Mô tả", form.description)
        assertEquals("c1", form.editing!!.id)
    }

    @Test
    fun `xoa danh muc con san pham bao loi va dong hop thoai`() = runTest {
        coEvery { deleteCategory("c1") } returns AppResult.Failure(
            AppError.Api(422, "CATEGORY_NOT_EMPTY", "Danh mục còn sản phẩm")
        )
        val vm = vm()
        vm.onEvent(CategoriesUiEvent.OnDeleteClick(cats[1]))
        vm.uiEffect.test {
            vm.onEvent(CategoriesUiEvent.OnConfirmDelete)
            val e = awaitItem() as CategoriesUiEffect.ShowToast
            assertEquals("Danh mục còn sản phẩm", e.message)
        }
        assertNull(vm.uiState.value.deleting)
    }

    @Test
    fun `an hien danh muc goi dung trang thai moi`() = runTest {
        coEvery { setActive("c1", false) } returns AppResult.Success(Category("c1", "apple", null, false))
        vm().onEvent(CategoriesUiEvent.OnToggleActive(cats[1]))
        coVerify { setActive("c1", false) }
    }
}

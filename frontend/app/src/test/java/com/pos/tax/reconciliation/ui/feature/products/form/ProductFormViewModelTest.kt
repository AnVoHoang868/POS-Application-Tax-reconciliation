package com.pos.tax.reconciliation.ui.feature.products.form

import com.pos.tax.reconciliation.domain.usecase.product.SaveCategoryUseCase
import com.pos.tax.reconciliation.domain.model.product.Category
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.product.BusinessStatus
import com.pos.tax.reconciliation.domain.model.product.ProductForm
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.domain.usecase.product.DeleteProductImageUseCase
import com.pos.tax.reconciliation.domain.usecase.product.GetCategoriesUseCase
import com.pos.tax.reconciliation.domain.usecase.product.GetProductUseCase
import com.pos.tax.reconciliation.domain.usecase.product.SaveProductUseCase
import com.pos.tax.reconciliation.domain.usecase.product.UploadProductImageUseCase
import com.pos.tax.reconciliation.ui.feature.products.sampleProduct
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
class ProductFormViewModelTest {

    private val context = mockk<Context>()
    private val getProduct = mockk<GetProductUseCase>()
    private val getCategories = mockk<GetCategoriesUseCase>()
    private val saveProduct = mockk<SaveProductUseCase>()
    private val saveCategory = mockk<SaveCategoryUseCase>()
    private val uploadImage = mockk<UploadProductImageUseCase>()
    private val deleteImage = mockk<DeleteProductImageUseCase>()
    private val imageProcessor = mockk<ProductImageProcessor>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { context.getString(any()) } returns "msg"
        coEvery { getCategories() } returns AppResult.Success(emptyList())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(
        write: Boolean = true,
        args: Map<String, Any?> = emptyMap(),
        handle: SavedStateHandle = SavedStateHandle(args)
    ): ProductFormViewModel {
        val checker = PermissionChecker()
        if (write) checker.update(listOf(Permissions.PRODUCT_WRITE))
        return ProductFormViewModel(
            handle, context, checker, getProduct, getCategories, saveCategory, saveProduct, uploadImage, deleteImage, imageProcessor
        )
    }

    private fun ProductFormViewModel.fillValid() {
        onEvent(ProductFormUiEvent.OnNameChanged("Chuột"))
        onEvent(ProductFormUiEvent.OnSellingPriceChanged("150000"))
    }

    @Test
    fun `ma vach quet tu man truoc duoc dien san`() {
        assertEquals("8934", vm(args = mapOf(ARG_BARCODE to "8934")).uiState.value.barcode)
    }

    @Test
    fun `ma vach quet tu man quet duoc dien qua su kien`() {
        val vm = vm()
        vm.onEvent(ProductFormUiEvent.OnBarcodeScanned(" 9999 "))
        assertEquals("9999", vm.uiState.value.barcode)
    }

    @Test
    fun `quet lai ma vach xoa loi ma vach cu`() = runTest {
        coEvery { saveProduct(any(), false) } returns AppResult.Failure(
            AppError.Api(409, "BARCODE_ALREADY_USED", "Mã vạch đã dùng")
        )
        val vm = vm()
        vm.fillValid()
        vm.onEvent(ProductFormUiEvent.OnSubmit)
        assertNotNull(vm.uiState.value.errors.barcode)
        vm.onEvent(ProductFormUiEvent.OnBarcodeScanned("123"))
        assertNull(vm.uiState.value.errors.barcode)
    }

    @Test
    fun `nguoi khong co quyen khong gui duoc form`() = runTest {
        val vm = vm(write = false)
        vm.fillValid()
        vm.onEvent(ProductFormUiEvent.OnSubmit)
        coVerify(exactly = 0) { saveProduct(any(), any()) }
    }

    @Test
    fun `thieu ten va gia ban bao loi tai tung o`() = runTest {
        val vm = vm()
        vm.onEvent(ProductFormUiEvent.OnSubmit)
        val e = vm.uiState.value.errors
        assertNotNull(e.name)
        assertNotNull(e.sellingPrice)
        coVerify(exactly = 0) { saveProduct(any(), any()) }
    }

    @Test
    fun `bao hanh bat thi so ngay phai lon hon 0`() = runTest {
        val vm = vm()
        vm.fillValid()
        vm.onEvent(ProductFormUiEvent.OnTrackWarrantyChanged(true))
        vm.onEvent(ProductFormUiEvent.OnSubmit)
        assertNotNull(vm.uiState.value.errors.warrantyDays)
    }

    @Test
    fun `o gia chi nhan chu so`() {
        val vm = vm()
        vm.onEvent(ProductFormUiEvent.OnSellingPriceChanged("1a5.0,0"))
        assertEquals("1500", vm.uiState.value.sellingPrice)
    }

    @Test
    fun `tao moi dung id co dinh khi gui lai sau loi mang`() = runTest {
        val ids = mutableListOf<String?>()
        coEvery { saveProduct(any(), false) } answers {
            ids += (firstArg<ProductForm>()).id
            if (ids.size == 1) AppResult.Failure(AppError.Network()) else AppResult.Success(sampleProduct())
        }
        val vm = vm()
        vm.fillValid()
        vm.onEvent(ProductFormUiEvent.OnSubmit)
        assertFalse(vm.uiState.value.isSaving)
        vm.onEvent(ProductFormUiEvent.OnSubmit)
        assertEquals(2, ids.size)
        assertNotNull(ids[0])
        assertEquals(ids[0], ids[1])
    }

    @Test
    fun `form gui di khong co truong ton kho va sku bo trong la null`() = runTest {
        val form = io.mockk.slot<ProductForm>()
        coEvery { saveProduct(capture(form), false) } returns AppResult.Success(sampleProduct())
        val vm = vm()
        vm.fillValid()
        vm.onEvent(ProductFormUiEvent.OnSubmit)
        assertNull(form.captured.sku)
        assertNull(form.captured.barcode)
        assertEquals(150_000L, form.captured.sellingPrice)
        assertEquals("DISTRIBUTION_GOODS", form.captured.taxCategoryCode)
        assertEquals(BusinessStatus.ON_SALE, form.captured.businessStatus)
    }

    @Test
    fun `ma vach trung hien loi tai o ma vach`() = runTest {
        coEvery { saveProduct(any(), false) } returns AppResult.Failure(
            AppError.Api(409, "BARCODE_ALREADY_USED", "Mã vạch đã dùng")
        )
        val vm = vm()
        vm.fillValid()
        vm.onEvent(ProductFormUiEvent.OnSubmit)
        assertEquals("Mã vạch đã dùng", vm.uiState.value.errors.barcode)
    }

    @Test
    fun `tao combo xong chuyen sang buoc chon thanh phan`() = runTest {
        coEvery { saveProduct(any(), false) } returns AppResult.Success(sampleProduct("cb", type = ProductType.COMBO))
        val vm = vm()
        vm.onEvent(ProductFormUiEvent.OnTypeChanged(ProductType.COMBO))
        vm.fillValid()
        vm.uiEffect.test {
            vm.onEvent(ProductFormUiEvent.OnSubmit)
            val e = awaitItem() as ProductFormUiEffect.Saved
            assertEquals("cb", e.productId)
            assertTrue(e.openComboEditor)
        }
    }

    @Test
    fun `tao hang thuong xong quay lai khong mo bo chon combo`() = runTest {
        coEvery { saveProduct(any(), false) } returns AppResult.Success(sampleProduct("g1"))
        val vm = vm()
        vm.fillValid()
        vm.uiEffect.test {
            vm.onEvent(ProductFormUiEvent.OnSubmit)
            assertFalse((awaitItem() as ProductFormUiEffect.Saved).openComboEditor)
        }
    }

    @Test
    fun `doi sang dich vu dat nhom thue dich vu va bo truong chi dung cho hang hoa`() {
        val vm = vm()
        vm.onEvent(ProductFormUiEvent.OnPurchasePriceChanged("100"))
        vm.onEvent(ProductFormUiEvent.OnTrackExpiryChanged(true))
        vm.onEvent(ProductFormUiEvent.OnTypeChanged(ProductType.SERVICE))
        val s = vm.uiState.value
        assertEquals("SERVICES_CONSTRUCTION", s.taxCode)
        assertEquals("", s.purchasePrice)
        assertFalse(s.trackExpiry)
    }

    @Test
    fun `doi sang combo tat bao hanh va khong gui bao hanh len may chu`() = runTest {
        val form = io.mockk.slot<ProductForm>()
        coEvery { saveProduct(capture(form), false) } returns AppResult.Success(sampleProduct("cb", type = ProductType.COMBO))
        val vm = vm()
        vm.fillValid()
        vm.onEvent(ProductFormUiEvent.OnTrackWarrantyChanged(true))
        vm.onEvent(ProductFormUiEvent.OnWarrantyDaysChanged("12"))
        vm.onEvent(ProductFormUiEvent.OnTypeChanged(ProductType.COMBO))
        assertFalse(vm.uiState.value.trackWarranty)
        vm.onEvent(ProductFormUiEvent.OnSubmit)
        assertFalse(form.captured.trackWarranty)
        assertEquals(0, form.captured.warrantyDays)
        assertFalse(form.captured.trackExpiry)
    }

    @Test
    fun `them nhanh danh muc thanh cong thi chon luon cho san pham`() = runTest {
        coEvery { saveCategory(null, "Phụ kiện", null) } returns AppResult.Success(Category("c9", "Phụ kiện", null, true))
        val vm = vm()
        vm.onEvent(ProductFormUiEvent.OnAddCategoryClick)
        vm.onEvent(ProductFormUiEvent.OnNewCategoryNameChanged("  Phụ kiện "))
        vm.onEvent(ProductFormUiEvent.OnSubmitNewCategory)
        val s = vm.uiState.value
        assertEquals("c9", s.categoryId)
        assertEquals(listOf("c9"), s.categories.map { it.id })
        assertNull(s.newCategory)
    }

    @Test
    fun `them nhanh danh muc bo trong ten thi bao loi va khong goi may chu`() = runTest {
        val vm = vm()
        vm.onEvent(ProductFormUiEvent.OnAddCategoryClick)
        vm.onEvent(ProductFormUiEvent.OnSubmitNewCategory)
        assertEquals("msg", vm.uiState.value.newCategory?.error)
        coVerify(exactly = 0) { saveCategory(any(), any(), any()) }
    }

    @Test
    fun `them nhanh danh muc trung ten hien loi trong hop thoai va giu hop thoai`() = runTest {
        coEvery { saveCategory(null, "Đồ uống", null) } returns AppResult.Failure(
            AppError.Api(400, "CATEGORY_NAME_ALREADY_USED", "Tên đã dùng")
        )
        val vm = vm()
        vm.onEvent(ProductFormUiEvent.OnAddCategoryClick)
        vm.onEvent(ProductFormUiEvent.OnNewCategoryNameChanged("Đồ uống"))
        vm.onEvent(ProductFormUiEvent.OnSubmitNewCategory)
        val draft = vm.uiState.value.newCategory
        assertEquals("Tên đã dùng", draft?.error)
        assertFalse(draft?.isSaving == true)
        assertNull(vm.uiState.value.categoryId)
    }

    @Test
    fun `che do sua nap du lieu va khoa loai san pham`() = runTest {
        coEvery { getProduct("p1") } returns AppResult.Success(sampleProduct("p1", name = "Chuột cũ"))
        val vm = vm(args = mapOf(ARG_PRODUCT_ID to "p1"))
        val s = vm.uiState.value
        assertTrue(s.isEdit)
        assertEquals("Chuột cũ", s.name)
        assertEquals("150000", s.sellingPrice)

        vm.onEvent(ProductFormUiEvent.OnTypeChanged(ProductType.COMBO))
        assertEquals(ProductType.GOODS, vm.uiState.value.productType)
    }

    @Test
    fun `luu che do sua goi update voi id dung`() = runTest {
        coEvery { getProduct("p1") } returns AppResult.Success(sampleProduct("p1"))
        val form = io.mockk.slot<ProductForm>()
        coEvery { saveProduct(capture(form), true) } returns AppResult.Success(sampleProduct("p1"))
        val vm = vm(args = mapOf(ARG_PRODUCT_ID to "p1"))
        vm.onEvent(ProductFormUiEvent.OnBarcodeChanged(""))
        vm.onEvent(ProductFormUiEvent.OnSubmit)
        assertEquals("p1", form.captured.id)
        assertNull(form.captured.barcode) // rỗng = xóa mã vạch
    }

    @Test
    fun `loi tai san pham hien loadError`() = runTest {
        coEvery { getProduct("p1") } returns AppResult.Failure(AppError.Network())
        val vm = vm(args = mapOf(ARG_PRODUCT_ID to "p1"))
        assertNotNull(vm.uiState.value.loadError)
        assertFalse(vm.uiState.value.isLoading)
    }
}

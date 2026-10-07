package com.pos.tax.reconciliation.ui.feature.products.scanner

import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.usecase.product.GetProductByBarcodeUseCase
import com.pos.tax.reconciliation.ui.feature.products.sampleProduct
import io.mockk.coEvery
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ScannerViewModelTest {

    private val getByBarcode = mockk<GetProductByBarcodeUseCase>()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(write: Boolean = true): ScannerViewModel {
        val checker = PermissionChecker()
        if (write) checker.update(listOf(Permissions.PRODUCT_WRITE))
        return ScannerViewModel(checker, getByBarcode)
    }

    @Test
    fun `ma da co mo san pham`() = runTest {
        coEvery { getByBarcode("893") } returns AppResult.Success(sampleProduct("p9"))
        val vm = vm()
        vm.uiEffect.test {
            vm.lookup("893")
            assertEquals("p9", (awaitItem() as ScannerUiEffect.OpenProduct).productId)
        }
    }

    @Test
    fun `ma chua co bao khong tim thay de goi y them moi`() = runTest {
        coEvery { getByBarcode("000") } returns AppResult.Failure(AppError.Api(404, "PRODUCT_NOT_FOUND", "Không có"))
        val vm = vm()
        vm.lookup("000")
        assertEquals("000", vm.uiState.value.notFoundBarcode)
        assertNull(vm.uiState.value.errorMessage)
        assertFalse(vm.uiState.value.isSearching)
    }

    @Test
    fun `loi khac khong bi hieu nham la chua co hang`() = runTest {
        coEvery { getByBarcode("111") } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.lookup("111")
        assertNull(vm.uiState.value.notFoundBarcode)
        assertTrue(vm.uiState.value.errorMessage != null)
    }

    @Test
    fun `quet lai xoa trang thai bao`() = runTest {
        coEvery { getByBarcode("000") } returns AppResult.Failure(AppError.Api(404, "PRODUCT_NOT_FOUND", "x"))
        val vm = vm()
        vm.lookup("000")
        vm.resetScan()
        assertNull(vm.uiState.value.notFoundBarcode)
    }

    @Test
    fun `chi nguoi co quyen moi duoc goi y them san pham`() {
        assertTrue(vm(true).uiState.value.canWrite)
        assertFalse(vm(false).uiState.value.canWrite)
    }
}

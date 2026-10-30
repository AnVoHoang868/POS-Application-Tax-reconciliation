package com.pos.tax.reconciliation.ui.feature.suppliers.detail

import androidx.lifecycle.SavedStateHandle
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.supplier.SupplierDetail
import com.pos.tax.reconciliation.domain.usecase.supplier.DeleteSupplierUseCase
import com.pos.tax.reconciliation.domain.usecase.supplier.GetSupplierUseCase
import com.pos.tax.reconciliation.ui.feature.imports.sampleSupplier
import com.pos.tax.reconciliation.ui.feature.suppliers.ARG_SUPPLIER_ID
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SupplierDetailViewModelTest {

    private val getSupplier = mockk<GetSupplierUseCase>()
    private val deleteSupplier = mockk<DeleteSupplierUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getSupplier("sup-3") } returns AppResult.Success(SupplierDetail(sampleSupplier("sup-3"), emptyList(), emptyList()))
        coEvery { deleteSupplier("sup-3") } returns AppResult.Success(Unit)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun newVm(write: Boolean = true): SupplierDetailViewModel {
        val checker = PermissionChecker()
        if (write) checker.update(listOf(Permissions.IMPORT_CREATE))
        return SupplierDetailViewModel(SavedStateHandle(mapOf(ARG_SUPPLIER_ID to "sup-3")), checker, getSupplier, deleteSupplier)
    }

    @Test
    fun `quyen import create quyet dinh sua va xoa`() {
        assertTrue(newVm(true).uiState.value.canEdit)
        assertTrue(newVm(true).uiState.value.canDelete)
        assertFalse(newVm(false).uiState.value.canEdit)
        assertFalse(newVm(false).uiState.value.canDelete)
    }

    @Test
    fun `tai chi tiet khi hien thi`() = runTest {
        val vm = newVm()
        vm.onEvent(SupplierDetailUiEvent.OnScreenResumed)
        assertEquals("sup-3", vm.uiState.value.detail?.supplier?.id)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `loi tai lan dau thi hien loadError`() = runTest {
        coEvery { getSupplier("sup-3") } returns AppResult.Failure(AppError.Network("Mất mạng"))
        val vm = newVm()
        vm.onEvent(SupplierDetailUiEvent.OnScreenResumed)
        assertEquals("Mất mạng", vm.uiState.value.loadError)
    }

    @Test
    fun `bam xoa mo hop thoai xac nhan va huy thi dong lai`() = runTest {
        val vm = newVm()
        vm.onEvent(SupplierDetailUiEvent.OnDeleteClick)
        assertTrue(vm.uiState.value.confirmDelete)
        vm.onEvent(SupplierDetailUiEvent.OnDismissDialog)
        assertFalse(vm.uiState.value.confirmDelete)
        coVerify(exactly = 0) { deleteSupplier(any()) }
    }

    @Test
    fun `khong co quyen thi bam xoa khong lam gi`() = runTest {
        val vm = newVm(write = false)
        vm.onEvent(SupplierDetailUiEvent.OnDeleteClick)
        assertFalse(vm.uiState.value.confirmDelete)
        vm.onEvent(SupplierDetailUiEvent.OnConfirmDelete)
        coVerify(exactly = 0) { deleteSupplier(any()) }
    }

    @Test
    fun `xoa thanh cong bao Deleted`() = runTest {
        val vm = newVm()
        vm.onEvent(SupplierDetailUiEvent.OnDeleteClick)
        vm.onEvent(SupplierDetailUiEvent.OnConfirmDelete)
        assertEquals(SupplierDetailUiEffect.Deleted, vm.uiEffect.first())
        assertFalse(vm.uiState.value.confirmDelete)
        assertFalse(vm.uiState.value.isDeleting)
    }

    @Test
    fun `xoa bi may chu tu choi thi bao ly do bang toast`() = runTest {
        coEvery { deleteSupplier("sup-3") } returns
            AppResult.Failure(AppError.Api(409, "SUPPLIER_HAS_DEBT", "Nhà cung cấp còn nợ"))
        val vm = newVm()
        vm.onEvent(SupplierDetailUiEvent.OnDeleteClick)
        vm.onEvent(SupplierDetailUiEvent.OnConfirmDelete)
        assertEquals(SupplierDetailUiEffect.ShowToast("Nhà cung cấp còn nợ"), vm.uiEffect.first())
        assertFalse(vm.uiState.value.confirmDelete)
        assertNull(vm.uiState.value.loadError)
    }
}

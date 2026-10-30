package com.pos.tax.reconciliation.ui.feature.suppliers.form

import androidx.lifecycle.SavedStateHandle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.supplier.CreateSupplierParams
import com.pos.tax.reconciliation.domain.model.supplier.SupplierDetail
import com.pos.tax.reconciliation.domain.model.supplier.UpdateSupplierParams
import com.pos.tax.reconciliation.domain.usecase.supplier.CreateSupplierUseCase
import com.pos.tax.reconciliation.domain.usecase.supplier.GetSupplierUseCase
import com.pos.tax.reconciliation.domain.usecase.supplier.UpdateSupplierUseCase
import com.pos.tax.reconciliation.ui.common.FieldError
import com.pos.tax.reconciliation.ui.feature.imports.sampleSupplier
import com.pos.tax.reconciliation.ui.feature.suppliers.ARG_SUPPLIER_ID
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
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
class SupplierFormViewModelTest {

    private val getSupplier = mockk<GetSupplierUseCase>()
    private val createSupplier = mockk<CreateSupplierUseCase>()
    private val updateSupplier = mockk<UpdateSupplierUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { createSupplier(any()) } returns AppResult.Success(sampleSupplier("sup-9"))
        coEvery { updateSupplier(any(), any()) } returns AppResult.Success(sampleSupplier("sup-5"))
        coEvery { getSupplier("sup-5") } returns AppResult.Success(
            SupplierDetail(sampleSupplier("sup-5", name = "Cũ").copy(isActive = false), emptyList(), emptyList())
        )
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun newVm(editId: String? = null, write: Boolean = true): SupplierFormViewModel {
        val checker = PermissionChecker()
        if (write) checker.update(listOf(Permissions.IMPORT_CREATE))
        val handle = SavedStateHandle(if (editId != null) mapOf(ARG_SUPPLIER_ID to editId) else emptyMap())
        return SupplierFormViewModel(handle, checker, getSupplier, createSupplier, updateSupplier)
    }

    @Test
    fun `form moi chua hop le cho den khi co ten`() {
        val vm = newVm()
        assertFalse(vm.uiState.value.canSubmit)
        vm.onEvent(SupplierFormUiEvent.OnNameChanged("An Phát"))
        assertTrue(vm.uiState.value.canSubmit)
    }

    @Test
    fun `khong co quyen thi khong luu duoc`() {
        val vm = newVm(write = false)
        vm.onEvent(SupplierFormUiEvent.OnNameChanged("An"))
        assertFalse(vm.uiState.value.canSubmit)
        vm.onEvent(SupplierFormUiEvent.OnSubmit)
        coVerify(exactly = 0) { createSupplier(any()) }
    }

    @Test
    fun `so dien thoai chi giu chu so dau cong va khoang trang`() {
        val vm = newVm()
        vm.onEvent(SupplierFormUiEvent.OnPhoneChanged("+84 28-1234 567abc"))
        assertEquals("+84 281234 567", vm.uiState.value.phone)
    }

    @Test
    fun `so dien thoai sai do dai thi bao loi dung 8 den 15 chu so thi het loi`() {
        val vm = newVm()
        vm.onEvent(SupplierFormUiEvent.OnPhoneChanged("1234567"))
        assertEquals(FieldError.Res(R.string.m3_supplier_error_phone_invalid), vm.uiState.value.phoneError)
        assertFalse(vm.uiState.value.canSubmit)
        vm.onEvent(SupplierFormUiEvent.OnPhoneChanged("12345678"))
        assertNull(vm.uiState.value.phoneError)
        vm.onEvent(SupplierFormUiEvent.OnPhoneChanged("1234567890123456"))
        assertEquals(FieldError.Res(R.string.m3_supplier_error_phone_invalid), vm.uiState.value.phoneError)
        vm.onEvent(SupplierFormUiEvent.OnPhoneChanged(""))
        assertNull(vm.uiState.value.phoneError)
    }

    @Test
    fun `email sai dinh dang thi bao loi con de trong thi hop le`() {
        val vm = newVm()
        vm.onEvent(SupplierFormUiEvent.OnEmailChanged("khong-phai-email"))
        assertNull(vm.uiState.value.phoneError)
        assertEquals(FieldError.Res(R.string.m1_login_error_email_invalid), vm.uiState.value.emailError)
        vm.onEvent(SupplierFormUiEvent.OnEmailChanged("a@b.vn"))
        assertNull(vm.uiState.value.emailError)
        vm.onEvent(SupplierFormUiEvent.OnEmailChanged(""))
        assertNull(vm.uiState.value.emailError)
    }

    @Test
    fun `gui khi ten trong thi bao loi ten va khong goi may chu`() = runTest {
        val vm = newVm()
        vm.onEvent(SupplierFormUiEvent.OnSubmit)
        assertEquals(FieldError.Res(R.string.m3_supplier_error_name_required), vm.uiState.value.nameError)
        coVerify(exactly = 0) { createSupplier(any()) }
    }

    @Test
    fun `tao moi thanh cong bao Saved voi ma may chu cap`() = runTest {
        val slot = slot<CreateSupplierParams>()
        coEvery { createSupplier(capture(slot)) } returns AppResult.Success(sampleSupplier("sup-9"))
        val vm = newVm()
        vm.onEvent(SupplierFormUiEvent.OnNameChanged("An Phát"))
        vm.onEvent(SupplierFormUiEvent.OnPhoneChanged("0281234567"))
        vm.onEvent(SupplierFormUiEvent.OnSubmit)

        assertEquals("An Phát", slot.captured.name)
        assertEquals("0281234567", slot.captured.phone)
        assertEquals(SupplierFormUiEffect.Saved("sup-9"), vm.uiEffect.first())
        assertFalse(vm.uiState.value.isSaving)
    }

    @Test
    fun `tao moi that bai thi bao toast`() = runTest {
        coEvery { createSupplier(any()) } returns AppResult.Failure(AppError.Network("Mất mạng"))
        val vm = newVm()
        vm.onEvent(SupplierFormUiEvent.OnNameChanged("An"))
        vm.onEvent(SupplierFormUiEvent.OnSubmit)
        assertEquals(SupplierFormUiEffect.ShowToast("Mất mạng"), vm.uiEffect.first())
        assertFalse(vm.uiState.value.isSaving)
    }

    @Test
    fun `che do sua nap du lieu hien co va gui cap nhat kem trang thai`() = runTest {
        val slot = slot<UpdateSupplierParams>()
        coEvery { updateSupplier("sup-5", capture(slot)) } returns AppResult.Success(sampleSupplier("sup-5"))
        val vm = newVm(editId = "sup-5")
        val s = vm.uiState.value
        assertTrue(s.isEdit)
        assertEquals("Cũ", s.name)
        assertFalse(s.isActive)

        vm.onEvent(SupplierFormUiEvent.OnActiveChanged(true))
        vm.onEvent(SupplierFormUiEvent.OnSubmit)
        assertTrue(slot.captured.isActive)
        assertEquals(SupplierFormUiEffect.Saved("sup-5"), vm.uiEffect.first())
        coVerify(exactly = 0) { createSupplier(any()) }
    }

    @Test
    fun `loi nap du lieu khi sua thi luu loadError`() {
        coEvery { getSupplier("sup-5") } returns AppResult.Failure(AppError.Network("Mất mạng"))
        val vm = newVm(editId = "sup-5")
        assertEquals("Mất mạng", vm.uiState.value.loadError)
        assertFalse(vm.uiState.value.canSubmit)
    }
}

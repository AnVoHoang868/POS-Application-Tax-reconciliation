package com.pos.tax.reconciliation.ui.feature.customers

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.customer.CreateCustomerParams
import com.pos.tax.reconciliation.domain.model.customer.CustomerDetail
import com.pos.tax.reconciliation.domain.model.customer.UpdateCustomerParams
import com.pos.tax.reconciliation.domain.usecase.customer.CreateCustomerUseCase
import com.pos.tax.reconciliation.domain.usecase.customer.GetCustomerUseCase
import com.pos.tax.reconciliation.domain.usecase.customer.UpdateCustomerUseCase
import com.pos.tax.reconciliation.ui.common.FieldError
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CustomerFormViewModelTest {

    private val getCustomer = mockk<GetCustomerUseCase>()
    private val createCustomer = mockk<CreateCustomerUseCase>()
    private val updateCustomer = mockk<UpdateCustomerUseCase>()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(
        editingId: String? = null,
        write: Boolean = true,
        handle: SavedStateHandle = SavedStateHandle(editingId?.let { mapOf(ARG_CUSTOMER_ID to it) } ?: emptyMap())
    ): CustomerFormViewModel {
        val checker = PermissionChecker()
        if (write) checker.update(listOf(Permissions.SALE_CREATE))
        return CustomerFormViewModel(handle, checker, getCustomer, createCustomer, updateCustomer)
    }

    @Test
    fun `nut luu tat cho den khi nhap ten`() {
        val vm = vm()
        assertFalse(vm.uiState.value.canSubmit)
        vm.onEvent(CustomerFormUiEvent.OnNameChanged("An"))
        assertTrue(vm.uiState.value.canSubmit)
    }

    @Test
    fun `khong co quyen sale create thi khong luu duoc`() {
        val vm = vm(write = false)
        vm.onEvent(CustomerFormUiEvent.OnNameChanged("An"))
        assertFalse(vm.uiState.value.canSubmit)
        vm.onEvent(CustomerFormUiEvent.OnSubmit)
        coVerify(exactly = 0) { createCustomer(any()) }
    }

    @Test
    fun `so dien thoai sai dinh dang bao loi duoi o va khoa nut luu`() {
        val vm = vm()
        vm.onEvent(CustomerFormUiEvent.OnNameChanged("An"))
        vm.onEvent(CustomerFormUiEvent.OnPhoneChanged("123"))
        assertEquals(FieldError.Res(R.string.m1_error_phone_invalid), vm.uiState.value.phoneError)
        assertFalse(vm.uiState.value.canSubmit)
        vm.onEvent(CustomerFormUiEvent.OnPhoneChanged("0981234567"))
        assertNull(vm.uiState.value.phoneError)
        assertTrue(vm.uiState.value.canSubmit)
    }

    @Test
    fun `o so dien thoai chi nhan so, dau cong va khoang trang`() {
        val vm = vm()
        vm.onEvent(CustomerFormUiEvent.OnPhoneChanged("09a8-1b2"))
        assertEquals("09812", vm.uiState.value.phone)
    }

    @Test
    fun `email sai dinh dang bao loi`() {
        val vm = vm()
        vm.onEvent(CustomerFormUiEvent.OnEmailChanged("abc"))
        assertEquals(FieldError.Res(R.string.m1_login_error_email_invalid), vm.uiState.value.emailError)
    }

    @Test
    fun `tao moi gui id uuid va phat Saved`() = runTest {
        val params = slot<CreateCustomerParams>()
        coEvery { createCustomer(capture(params)) } returns AppResult.Success(sampleCustomer("new"))
        val vm = vm()
        vm.onEvent(CustomerFormUiEvent.OnNameChanged("An"))
        vm.uiEffect.test {
            vm.onEvent(CustomerFormUiEvent.OnSubmit)
            assertEquals(CustomerFormUiEffect.Saved("new"), awaitItem())
        }
        assertTrue(params.captured.id.isNotBlank())
        assertEquals("An", params.captured.name)
        assertFalse(vm.uiState.value.isSaving)
    }

    @Test
    fun `gui lai sau loi mang van dung cung id`() = runTest {
        val ids = mutableListOf<String>()
        coEvery { createCustomer(any()) } coAnswers {
            ids += firstArg<CreateCustomerParams>().id
            if (ids.size == 1) AppResult.Failure(AppError.Network()) else AppResult.Success(sampleCustomer("new"))
        }
        val vm = vm()
        vm.onEvent(CustomerFormUiEvent.OnNameChanged("An"))
        vm.onEvent(CustomerFormUiEvent.OnSubmit)
        vm.onEvent(CustomerFormUiEvent.OnSubmit)
        assertEquals(2, ids.size)
        assertEquals(ids[0], ids[1])
    }

    @Test
    fun `id duoc giu trong SavedStateHandle qua lan tao lai ViewModel`() = runTest {
        val ids = mutableListOf<String>()
        coEvery { createCustomer(any()) } coAnswers {
            ids += firstArg<CreateCustomerParams>().id
            AppResult.Failure(AppError.Network())
        }
        val handle = SavedStateHandle()
        val first = vm(handle = handle)
        first.onEvent(CustomerFormUiEvent.OnNameChanged("An"))
        first.onEvent(CustomerFormUiEvent.OnSubmit)
        val second = vm(handle = handle)
        second.onEvent(CustomerFormUiEvent.OnNameChanged("An"))
        second.onEvent(CustomerFormUiEvent.OnSubmit)
        assertEquals(ids[0], ids[1])
    }

    @Test
    fun `trung so dien thoai hien loi duoi o so dien thoai`() = runTest {
        coEvery { createCustomer(any()) } returns AppResult.Failure(
            AppError.Api(409, "CUSTOMER_PHONE_USED", "trung")
        )
        val vm = vm()
        vm.onEvent(CustomerFormUiEvent.OnNameChanged("An"))
        vm.onEvent(CustomerFormUiEvent.OnPhoneChanged("0981234567"))
        vm.onEvent(CustomerFormUiEvent.OnSubmit)
        assertEquals(FieldError.Res(R.string.m4_customer_error_phone_used), vm.uiState.value.phoneError)
        assertFalse(vm.uiState.value.isSaving)
        // Sửa lại số thì lỗi biến mất.
        vm.onEvent(CustomerFormUiEvent.OnPhoneChanged("0981234568"))
        assertNull(vm.uiState.value.phoneError)
    }

    @Test
    fun `DUPLICATE_REQUEST sinh id moi cho lan luu sau`() = runTest {
        val ids = mutableListOf<String>()
        coEvery { createCustomer(any()) } coAnswers {
            ids += firstArg<CreateCustomerParams>().id
            if (ids.size == 1) AppResult.Failure(AppError.Api(409, "DUPLICATE_REQUEST", "trung yeu cau"))
            else AppResult.Success(sampleCustomer("new"))
        }
        val vm = vm()
        vm.onEvent(CustomerFormUiEvent.OnNameChanged("An"))
        vm.onEvent(CustomerFormUiEvent.OnSubmit)
        vm.onEvent(CustomerFormUiEvent.OnSubmit)
        assertNotEquals(ids[0], ids[1])
    }

    @Test
    fun `sua tai du lieu cu va gui chuoi rong khi xoa truong`() = runTest {
        coEvery { getCustomer("c1") } returns AppResult.Success(
            CustomerDetail(sampleCustomer("c1", "An"), orderCount = 1, totalSpent = 10, createdAt = null)
        )
        val params = slot<UpdateCustomerParams>()
        coEvery { updateCustomer("c1", capture(params)) } returns AppResult.Success(sampleCustomer("c1"))

        val vm = vm(editingId = "c1")
        assertEquals("An", vm.uiState.value.name)
        assertEquals("0981234567", vm.uiState.value.phone)
        assertFalse(vm.uiState.value.isLoading)

        vm.onEvent(CustomerFormUiEvent.OnPhoneChanged(""))
        vm.onEvent(CustomerFormUiEvent.OnActiveChanged(false))
        vm.onEvent(CustomerFormUiEvent.OnSubmit)

        assertEquals("", params.captured.phone)
        assertFalse(params.captured.isActive)
        coVerify(exactly = 0) { createCustomer(any()) }
    }

    @Test
    fun `loi tai du lieu khi sua hien nut thu lai`() = runTest {
        coEvery { getCustomer("c1") } returns AppResult.Failure(AppError.Network("mat mang"))
        val vm = vm(editingId = "c1")
        assertEquals("mat mang", vm.uiState.value.loadError)
    }
}

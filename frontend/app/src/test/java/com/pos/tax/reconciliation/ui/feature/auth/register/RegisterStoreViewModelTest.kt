package com.pos.tax.reconciliation.ui.feature.auth.register

import android.content.Context
import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.domain.model.auth.UserSession
import com.pos.tax.reconciliation.domain.usecase.auth.RegisterStoreUseCase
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RegisterStoreViewModelTest {

    private val registerStoreUseCase = mockk<RegisterStoreUseCase>()
    private val context = mockk<Context>()
    private lateinit var vm: RegisterStoreViewModel

    private val session = UserSession(
        accessToken = "jwt-token",
        user = UserProfile(
            id = "u1", storeId = "s1", fullName = "Admin A", username = "admina",
            email = "admin.a@test.vn", role = UserRole.ADMIN, status = "ACTIVE"
        )
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { context.getString(any()) } returns "Lỗi thông tin"
        vm = RegisterStoreViewModel(registerStoreUseCase, context)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `bo trong ten cua hang email mat khau thi bao loi va khong goi api`() = runTest {
        vm.onEvent(RegisterStoreUiEvent.OnSubmitClick)

        val state = vm.uiState.value
        assertNotNull(state.storeNameError)
        assertNotNull(state.adminEmailError)
        assertNotNull(state.passwordError)
        coVerify(exactly = 0) { registerStoreUseCase(any()) }
    }

    @Test
    fun `email sai dinh dang thi bao loi`() = runTest {
        vm.onEvent(RegisterStoreUiEvent.OnStoreNameChanged("Cửa hàng A"))
        vm.onEvent(RegisterStoreUiEvent.OnAdminEmailChanged("email-sai-dinh-dang"))
        vm.onEvent(RegisterStoreUiEvent.OnPasswordChanged("ValidPassword123"))
        vm.onEvent(RegisterStoreUiEvent.OnSubmitClick)

        assertNotNull(vm.uiState.value.adminEmailError)
        assertNull(vm.uiState.value.storeNameError)
        assertNull(vm.uiState.value.passwordError)
        coVerify(exactly = 0) { registerStoreUseCase(any()) }
    }

    @Test
    fun `mat khau yeu thi bao loi`() = runTest {
        vm.onEvent(RegisterStoreUiEvent.OnStoreNameChanged("Cửa hàng A"))
        vm.onEvent(RegisterStoreUiEvent.OnAdminEmailChanged("admin.a@test.vn"))
        vm.onEvent(RegisterStoreUiEvent.OnPasswordChanged("123456")) // yếu, thiếu chữ hoa, thường
        vm.onEvent(RegisterStoreUiEvent.OnSubmitClick)

        assertNotNull(vm.uiState.value.passwordError)
        coVerify(exactly = 0) { registerStoreUseCase(any()) }
    }

    @Test
    fun `so dien thoai sai dinh dang thi hien loi duoi o khong goi api`() = runTest {
        vm.onEvent(RegisterStoreUiEvent.OnStoreNameChanged("Cửa hàng A"))
        vm.onEvent(RegisterStoreUiEvent.OnAdminEmailChanged("admin.a@test.vn"))
        vm.onEvent(RegisterStoreUiEvent.OnPasswordChanged("ValidPassword123"))
        vm.onEvent(RegisterStoreUiEvent.OnPhoneChanged("12345")) // SĐT sai

        vm.onEvent(RegisterStoreUiEvent.OnSubmitClick)
        assertNotNull(vm.uiState.value.phoneError)
        coVerify(exactly = 0) { registerStoreUseCase(any()) }
    }

    @Test
    fun `dang ky thanh cong phat effect Success`() = runTest {
        coEvery { registerStoreUseCase(any()) } returns AppResult.Success(session)

        vm.onEvent(RegisterStoreUiEvent.OnStoreNameChanged("Cửa hàng A"))
        vm.onEvent(RegisterStoreUiEvent.OnAdminEmailChanged("admin.a@test.vn"))
        vm.onEvent(RegisterStoreUiEvent.OnPasswordChanged("ValidPassword123"))
        vm.onEvent(RegisterStoreUiEvent.OnPhoneChanged("0901234567"))

        vm.uiEffect.test {
            vm.onEvent(RegisterStoreUiEvent.OnSubmitClick)
            val effect = awaitItem()
            assertTrue(effect is RegisterStoreUiEffect.Success)
        }
        coVerify(exactly = 1) { registerStoreUseCase(any()) }
        assertEquals(false, vm.uiState.value.isLoading)
    }

    @Test
    fun `dang ky trung email hien loi tai o adminEmailError`() = runTest {
        coEvery { registerStoreUseCase(any()) } returns AppResult.Failure(
            AppError.Api(409, "EMAIL_ALREADY_USED", "Email đã được sử dụng")
        )

        vm.onEvent(RegisterStoreUiEvent.OnStoreNameChanged("Cửa hàng A"))
        vm.onEvent(RegisterStoreUiEvent.OnAdminEmailChanged("admin.a@test.vn"))
        vm.onEvent(RegisterStoreUiEvent.OnPasswordChanged("ValidPassword123"))

        vm.onEvent(RegisterStoreUiEvent.OnSubmitClick)

        assertEquals("Email đã được sử dụng", vm.uiState.value.adminEmailError)
        assertEquals(false, vm.uiState.value.isLoading)
    }

    @Test
    fun `toggle mat khau thay doi isPasswordVisible`() {
        assertEquals(false, vm.uiState.value.isPasswordVisible)
        vm.onEvent(RegisterStoreUiEvent.OnTogglePasswordVisibility)
        assertEquals(true, vm.uiState.value.isPasswordVisible)
    }
}

package com.pos.tax.reconciliation.ui.feature.auth.login

import android.content.Context
import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.auth.LoginParams
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.domain.model.auth.UserSession
import com.pos.tax.reconciliation.domain.usecase.auth.LoginUseCase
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
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {

    private val loginUseCase = mockk<LoginUseCase>()
    private val context = mockk<Context>()
    private lateinit var vm: LoginViewModel

    private val session = UserSession(
        accessToken = "t",
        user = UserProfile(
            id = "u1", storeId = "s1", fullName = "A", username = "a", role = UserRole.ADMIN,
            status = "ACTIVE", mustChangePassword = true
        )
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { context.getString(any()) } returns "loi"
        vm = LoginViewModel(loginUseCase, context)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `email rong hoac sai dinh dang thi bao loi va khong goi may chu`() = runTest {
        vm.onEvent(LoginUiEvent.OnPasswordChanged("x"))
        vm.onEvent(LoginUiEvent.OnLoginClick)
        assertNotNull(vm.uiState.value.emailError)

        vm.onEvent(LoginUiEvent.OnEmailChanged("khong-phai-email"))
        assertNull(vm.uiState.value.emailError)
        vm.onEvent(LoginUiEvent.OnLoginClick)
        assertNotNull(vm.uiState.value.emailError)
        coVerify(exactly = 0) { loginUseCase(any()) }
    }

    @Test
    fun `mat khau rong bi chan`() = runTest {
        vm.onEvent(LoginUiEvent.OnEmailChanged("a@b.vn"))
        vm.onEvent(LoginUiEvent.OnLoginClick)
        assertNotNull(vm.uiState.value.passwordError)
        coVerify(exactly = 0) { loginUseCase(any()) }
    }

    @Test
    fun `dang nhap thanh cong gui email da cat khoang trang va phat hieu ung Success`() = runTest {
        coEvery { loginUseCase(any()) } returns AppResult.Success(session)
        vm.onEvent(LoginUiEvent.OnEmailChanged("  A@B.vn "))
        vm.onEvent(LoginUiEvent.OnPasswordChanged("Secret123"))

        vm.uiEffect.test {
            vm.onEvent(LoginUiEvent.OnLoginClick)
            val effect = awaitItem()
            assertEquals(true, (effect as LoginUiEffect.Success).userSession.user.mustChangePassword)
        }
        coVerify { loginUseCase(LoginParams(email = "A@B.vn", password = "Secret123")) }
        assertEquals(false, vm.uiState.value.isLoading)
    }

    @Test
    fun `sai mat khau hien thong bao tu may chu`() = runTest {
        coEvery { loginUseCase(any()) } returns AppResult.Failure(
            AppError.Api(401, "AUTH_INVALID_CREDENTIALS", "Sai email hoặc mật khẩu")
        )
        vm.onEvent(LoginUiEvent.OnEmailChanged("a@b.vn"))
        vm.onEvent(LoginUiEvent.OnPasswordChanged("sai"))

        vm.onEvent(LoginUiEvent.OnLoginClick)
        assertEquals("Sai email hoặc mật khẩu", vm.uiState.value.formError)
        assertEquals(false, vm.uiState.value.isLoading)

        // Sửa lại ô nhập thì lỗi cấp biểu mẫu biến mất
        vm.onEvent(LoginUiEvent.OnPasswordChanged("moi"))
        assertEquals(null, vm.uiState.value.formError)
    }

    @Test
    fun `an hien mat khau`() {
        assertEquals(false, vm.uiState.value.isPasswordVisible)
        vm.onEvent(LoginUiEvent.OnTogglePasswordVisibility)
        assertEquals(true, vm.uiState.value.isPasswordVisible)
    }
}

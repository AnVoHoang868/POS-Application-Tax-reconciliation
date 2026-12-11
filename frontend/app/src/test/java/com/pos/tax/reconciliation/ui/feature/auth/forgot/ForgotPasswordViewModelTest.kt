package com.pos.tax.reconciliation.ui.feature.auth.forgot

import android.content.Context
import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.usecase.auth.RequestPasswordResetUseCase
import com.pos.tax.reconciliation.domain.usecase.auth.ResetPasswordUseCase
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
class ForgotPasswordViewModelTest {

    private val requestReset = mockk<RequestPasswordResetUseCase>()
    private val reset = mockk<ResetPasswordUseCase>()
    private val context = mockk<Context>()
    private lateinit var vm: ForgotPasswordViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { context.getString(any()) } returns "Thong bao"
        vm = ForgotPasswordViewModel(requestReset, reset, context)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun apiError(code: String) = AppResult.Failure(AppError.Api(400, code, "Loi tu may chu"))

    /** Đưa màn sang bước nhập mã với email hợp lệ. */
    private fun toCodeStep() {
        coEvery { requestReset(any()) } returns AppResult.Success(Unit)
        vm.onEvent(ForgotPasswordUiEvent.OnEmailChanged("chu@test.vn"))
        vm.onEvent(ForgotPasswordUiEvent.OnSubmitClick)
    }

    private fun fillResetForm(code: String = "123456", password: String = "NewPass123", confirm: String = password) {
        vm.onEvent(ForgotPasswordUiEvent.OnCodeChanged(code))
        vm.onEvent(ForgotPasswordUiEvent.OnNewPasswordChanged(password))
        vm.onEvent(ForgotPasswordUiEvent.OnConfirmChanged(confirm))
    }

    @Test
    fun `email sai dinh dang bi chan khong goi mang`() = runTest {
        vm.onEvent(ForgotPasswordUiEvent.OnEmailChanged("khong-phai-email"))
        vm.onEvent(ForgotPasswordUiEvent.OnSubmitClick)

        assertNotNull(vm.uiState.value.emailError)
        assertEquals(ForgotStep.EMAIL, vm.uiState.value.step)
        coVerify(exactly = 0) { requestReset(any()) }
    }

    @Test
    fun `xin ma thanh cong chuyen sang buoc nhap ma va bat dem nguoc 60 giay`() = runTest {
        toCodeStep()

        val s = vm.uiState.value
        assertEquals(ForgotStep.CODE, s.step)
        assertEquals(RESEND_COOLDOWN_SECONDS, s.resendSeconds)
        assertTrue(!s.canResend)
    }

    @Test
    fun `ma chi nhan chu so va toi da 6 ky tu`() = runTest {
        toCodeStep()
        vm.onEvent(ForgotPasswordUiEvent.OnCodeChanged("12a3-45678"))

        assertEquals("123456", vm.uiState.value.code)
    }

    @Test
    fun `mat khau yeu hoac nhap lai khong khop bi chan khong goi mang`() = runTest {
        toCodeStep()
        fillResetForm(password = "abc", confirm = "xyz")
        vm.onEvent(ForgotPasswordUiEvent.OnSubmitClick)

        val s = vm.uiState.value
        assertNotNull(s.newPasswordError)
        assertNotNull(s.confirmError)
        coVerify(exactly = 0) { reset(any(), any(), any()) }
    }

    @Test
    fun `ma sai hien loi o o ma va van o buoc nhap ma`() = runTest {
        toCodeStep()
        coEvery { reset(any(), any(), any()) } returns apiError("AUTH_RESET_CODE_INVALID")
        fillResetForm()
        vm.onEvent(ForgotPasswordUiEvent.OnSubmitClick)

        val s = vm.uiState.value
        assertEquals("Loi tu may chu", s.codeError)
        assertEquals(ForgotStep.CODE, s.step)
        assertTrue(!s.isLoading)
    }

    @Test
    fun `dat lai thanh cong phat hieu ung ResetDone va gui dung email ma mat khau`() = runTest {
        toCodeStep()
        coEvery { reset(any(), any(), any()) } returns AppResult.Success(Unit)
        fillResetForm()

        vm.uiEffect.test {
            vm.onEvent(ForgotPasswordUiEvent.OnSubmitClick)
            assertTrue(awaitItem() is ForgotPasswordUiEffect.ResetDone)
        }
        coVerify { reset("chu@test.vn", "123456", "NewPass123") }
    }

    @Test
    fun `doi email quay ve buoc email giu lai email da nhap`() = runTest {
        toCodeStep()
        vm.onEvent(ForgotPasswordUiEvent.OnChangeEmailClick)

        val s = vm.uiState.value
        assertEquals(ForgotStep.EMAIL, s.step)
        assertEquals("chu@test.vn", s.email)
        assertNull(s.codeError)
        assertEquals(0, s.resendSeconds)
    }
}

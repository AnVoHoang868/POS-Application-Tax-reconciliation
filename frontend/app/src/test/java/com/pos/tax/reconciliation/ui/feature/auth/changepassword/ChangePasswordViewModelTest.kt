package com.pos.tax.reconciliation.ui.feature.auth.changepassword

import android.content.Context
import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.domain.model.auth.UserSession
import com.pos.tax.reconciliation.domain.usecase.auth.ChangePasswordUseCase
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChangePasswordViewModelTest {

    private val changePasswordUseCase = mockk<ChangePasswordUseCase>()
    private val context = mockk<Context>()
    private lateinit var vm: ChangePasswordViewModel

    private val session = UserSession(
        accessToken = "new-jwt-token",
        user = UserProfile(
            id = "u1", storeId = "s1", fullName = "Staff A", username = "staffa",
            email = "staff.a@test.vn", role = UserRole.STAFF, status = "ACTIVE",
            mustChangePassword = false
        )
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { context.getString(any()) } returns "Lỗi mật khẩu"
        vm = ChangePasswordViewModel(changePasswordUseCase, context)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `bo trong mat khau hien tai bi chan khong goi mang`() = runTest {
        vm.onEvent(ChangePasswordUiEvent.OnNewChanged("NewPass123"))
        vm.onEvent(ChangePasswordUiEvent.OnConfirmChanged("NewPass123"))
        vm.onEvent(ChangePasswordUiEvent.OnSubmit)

        assertNotNull(vm.uiState.value.currentError)
        coVerify(exactly = 0) { changePasswordUseCase(any()) }
    }

    @Test
    fun `mat khau moi yeu bi chan khong goi mang`() = runTest {
        vm.onEvent(ChangePasswordUiEvent.OnCurrentChanged("OldPass123"))
        vm.onEvent(ChangePasswordUiEvent.OnNewChanged("123456")) // Mật khẩu yếu
        vm.onEvent(ChangePasswordUiEvent.OnConfirmChanged("123456"))
        vm.onEvent(ChangePasswordUiEvent.OnSubmit)

        assertNotNull(vm.uiState.value.newError)
        coVerify(exactly = 0) { changePasswordUseCase(any()) }
    }

    @Test
    fun `mat khau moi trung mat khau cu bi chan`() = runTest {
        vm.onEvent(ChangePasswordUiEvent.OnCurrentChanged("OldPass123"))
        vm.onEvent(ChangePasswordUiEvent.OnNewChanged("OldPass123"))
        vm.onEvent(ChangePasswordUiEvent.OnConfirmChanged("OldPass123"))
        vm.onEvent(ChangePasswordUiEvent.OnSubmit)

        assertNotNull(vm.uiState.value.newError)
        coVerify(exactly = 0) { changePasswordUseCase(any()) }
    }

    @Test
    fun `xac nhan mat khau khong khop bi chan`() = runTest {
        vm.onEvent(ChangePasswordUiEvent.OnCurrentChanged("OldPass123"))
        vm.onEvent(ChangePasswordUiEvent.OnNewChanged("NewPass123"))
        vm.onEvent(ChangePasswordUiEvent.OnConfirmChanged("NewPass456")) // không khớp
        vm.onEvent(ChangePasswordUiEvent.OnSubmit)

        assertNotNull(vm.uiState.value.confirmError)
        coVerify(exactly = 0) { changePasswordUseCase(any()) }
    }

    @Test
    fun `mat khau hien tai sai tren server hien loi tai o currentError`() = runTest {
        coEvery { changePasswordUseCase(any()) } returns AppResult.Failure(
            AppError.Api(401, "AUTH_INVALID_CREDENTIALS", "Mật khẩu hiện tại không chính xác")
        )

        vm.onEvent(ChangePasswordUiEvent.OnCurrentChanged("WrongOldPass123"))
        vm.onEvent(ChangePasswordUiEvent.OnNewChanged("NewPass123"))
        vm.onEvent(ChangePasswordUiEvent.OnConfirmChanged("NewPass123"))
        vm.onEvent(ChangePasswordUiEvent.OnSubmit)

        assertEquals("Mật khẩu hiện tại không chính xác", vm.uiState.value.currentError)
        assertEquals(false, vm.uiState.value.isLoading)
    }

    @Test
    fun `doi mat khau thanh cong phat effect Success`() = runTest {
        coEvery { changePasswordUseCase(any()) } returns AppResult.Success(session)

        vm.onEvent(ChangePasswordUiEvent.OnCurrentChanged("OldPass123"))
        vm.onEvent(ChangePasswordUiEvent.OnNewChanged("NewPass123"))
        vm.onEvent(ChangePasswordUiEvent.OnConfirmChanged("NewPass123"))

        vm.uiEffect.test {
            vm.onEvent(ChangePasswordUiEvent.OnSubmit)
            val effect = awaitItem()
            assertTrue(effect is ChangePasswordUiEffect.Success)
        }
        coVerify(exactly = 1) { changePasswordUseCase(any()) }
        assertEquals(false, vm.uiState.value.isLoading)
    }
}

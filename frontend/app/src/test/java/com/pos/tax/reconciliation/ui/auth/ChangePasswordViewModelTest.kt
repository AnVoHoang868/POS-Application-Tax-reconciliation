package com.pos.tax.reconciliation.ui.auth

import android.content.Context
import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.auth.ChangePasswordParams
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.domain.model.auth.UserSession
import com.pos.tax.reconciliation.domain.usecase.auth.ChangePasswordUseCase
import com.pos.tax.reconciliation.ui.feature.auth.changepassword.ChangePasswordUiEffect
import com.pos.tax.reconciliation.ui.feature.auth.changepassword.ChangePasswordUiEvent
import com.pos.tax.reconciliation.ui.feature.auth.changepassword.ChangePasswordViewModel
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

/** Phủ các case đổi mật khẩu (PW-xx) trong kịch bản test thủ công M1. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChangePasswordViewModelTest {

    private val useCase = mockk<ChangePasswordUseCase>()
    private val context = mockk<Context>()
    private lateinit var vm: ChangePasswordViewModel

    private val session = UserSession(
        accessToken = "t2",
        user = UserProfile(
            id = "u1", storeId = "s1", fullName = "A", username = "a", role = UserRole.STAFF, status = "ACTIVE"
        )
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { context.getString(any()) } returns "loi"
        vm = ChangePasswordViewModel(useCase, context)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun fill(current: String = "Temp12345", new: String = "Final12345", confirm: String = new) {
        vm.onEvent(ChangePasswordUiEvent.OnCurrentChanged(current))
        vm.onEvent(ChangePasswordUiEvent.OnNewChanged(new))
        vm.onEvent(ChangePasswordUiEvent.OnConfirmChanged(confirm))
    }

    @Test
    fun `de trong mat khau hien tai bi chan`() = runTest {
        fill(current = "")
        vm.onEvent(ChangePasswordUiEvent.OnSubmit)
        assertNotNull(vm.uiState.value.currentError)
        coVerify(exactly = 0) { useCase(any()) }
    }

    @Test
    fun `mat khau moi yeu bi chan`() = runTest {
        for (weak in listOf("short1A", "alllowercase1", "ALLUPPERCASE1", "NoDigitsHere")) {
            fill(new = weak)
            vm.onEvent(ChangePasswordUiEvent.OnSubmit)
            assertNotNull(weak, vm.uiState.value.newError)
        }
        coVerify(exactly = 0) { useCase(any()) }
    }

    @Test
    fun `mat khau moi trung mat khau hien tai bi chan`() = runTest {
        fill(current = "Same12345", new = "Same12345")
        vm.onEvent(ChangePasswordUiEvent.OnSubmit)
        assertNotNull(vm.uiState.value.newError)
        coVerify(exactly = 0) { useCase(any()) }
    }

    @Test
    fun `xac nhan khong khop bi chan`() = runTest {
        fill(confirm = "Other12345")
        vm.onEvent(ChangePasswordUiEvent.OnSubmit)
        assertNotNull(vm.uiState.value.confirmError)
        assertNull(vm.uiState.value.newError)
        coVerify(exactly = 0) { useCase(any()) }
    }

    @Test
    fun `sua truong thi xoa loi tuong ung`() = runTest {
        vm.onEvent(ChangePasswordUiEvent.OnSubmit)
        assertNotNull(vm.uiState.value.currentError)
        vm.onEvent(ChangePasswordUiEvent.OnCurrentChanged("x"))
        assertNull(vm.uiState.value.currentError)
        vm.onEvent(ChangePasswordUiEvent.OnNewChanged("x"))
        assertNull(vm.uiState.value.newError)
        vm.onEvent(ChangePasswordUiEvent.OnConfirmChanged("x"))
        assertNull(vm.uiState.value.confirmError)
    }

    @Test
    fun `doi mat khau thanh cong goi dung tham so va phat hieu ung Success`() = runTest {
        coEvery { useCase(any()) } returns AppResult.Success(session)
        fill()
        vm.uiEffect.test {
            vm.onEvent(ChangePasswordUiEvent.OnSubmit)
            assertEquals(ChangePasswordUiEffect.Success, awaitItem())
        }
        coVerify { useCase(ChangePasswordParams("Temp12345", "Final12345")) }
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `sai mat khau hien tai hien loi tai o do va khong bat toast`() = runTest {
        coEvery { useCase(any()) } returns AppResult.Failure(
            AppError.Api(401, "AUTH_INVALID_CREDENTIALS", "Mật khẩu hiện tại không chính xác")
        )
        fill()
        vm.uiEffect.test {
            vm.onEvent(ChangePasswordUiEvent.OnSubmit)
            expectNoEvents()
        }
        assertEquals("Mật khẩu hiện tại không chính xác", vm.uiState.value.currentError)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `may chu bao mat khau yeu hien loi tai o mat khau moi`() = runTest {
        coEvery { useCase(any()) } returns AppResult.Failure(AppError.Api(400, "PASSWORD_WEAK", "Yếu"))
        fill()
        vm.uiEffect.test {
            vm.onEvent(ChangePasswordUiEvent.OnSubmit)
            expectNoEvents()
        }
        assertEquals("Yếu", vm.uiState.value.newError)
    }

    @Test
    fun `loi khac hien toast`() = runTest {
        coEvery { useCase(any()) } returns AppResult.Failure(AppError.Network())
        fill()
        vm.uiEffect.test {
            vm.onEvent(ChangePasswordUiEvent.OnSubmit)
            assertTrue(awaitItem() is ChangePasswordUiEffect.ShowToast)
        }
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `bat tat hien mat khau`() = runTest {
        vm.onEvent(ChangePasswordUiEvent.OnToggleVisibility)
        assertTrue(vm.uiState.value.isPasswordVisible)
    }
}

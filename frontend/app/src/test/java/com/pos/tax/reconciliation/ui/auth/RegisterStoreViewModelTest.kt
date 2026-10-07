package com.pos.tax.reconciliation.ui.auth

import android.content.Context
import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.auth.RegisterStoreParams
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.domain.model.auth.UserSession
import com.pos.tax.reconciliation.domain.usecase.auth.RegisterStoreUseCase
import com.pos.tax.reconciliation.ui.feature.auth.register.RegisterStoreUiEffect
import com.pos.tax.reconciliation.ui.feature.auth.register.RegisterStoreUiEvent
import com.pos.tax.reconciliation.ui.feature.auth.register.RegisterStoreViewModel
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

/** Phủ các case đăng ký cửa hàng trong kịch bản test thủ công M1 (mục 2). */
@OptIn(ExperimentalCoroutinesApi::class)
class RegisterStoreViewModelTest {

    private val useCase = mockk<RegisterStoreUseCase>()
    private val context = mockk<Context>()
    private lateinit var vm: RegisterStoreViewModel

    private val session = UserSession(
        accessToken = "t",
        user = UserProfile(
            id = "u1", storeId = "s1", fullName = "A", username = "a", role = UserRole.ADMIN, status = "ACTIVE"
        )
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { context.getString(any()) } returns "loi"
        vm = RegisterStoreViewModel(useCase, context)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun fillValid() {
        vm.onEvent(RegisterStoreUiEvent.OnStoreNameChanged("  Tạp hóa An  "))
        vm.onEvent(RegisterStoreUiEvent.OnAdminEmailChanged("  Chu@Shop.VN "))
        vm.onEvent(RegisterStoreUiEvent.OnPasswordChanged("Password123"))
    }

    @Test
    fun `ten cua hang va email rong bi chan khong goi may chu`() = runTest {
        vm.onEvent(RegisterStoreUiEvent.OnPasswordChanged("Password123"))
        vm.onEvent(RegisterStoreUiEvent.OnSubmitClick)
        assertNotNull(vm.uiState.value.storeNameError)
        assertNotNull(vm.uiState.value.adminEmailError)
        assertNull(vm.uiState.value.passwordError)
        coVerify(exactly = 0) { useCase(any()) }
    }

    @Test
    fun `email sai dinh dang bi chan`() = runTest {
        fillValid()
        vm.onEvent(RegisterStoreUiEvent.OnAdminEmailChanged("khong-hop-le"))
        vm.onEvent(RegisterStoreUiEvent.OnSubmitClick)
        assertNotNull(vm.uiState.value.adminEmailError)
        coVerify(exactly = 0) { useCase(any()) }
    }

    @Test
    fun `mat khau yeu bi chan o moi truong hop thieu chu hoa thuong so hoac ngan`() = runTest {
        for (weak in listOf("short1A", "alllowercase1", "ALLUPPERCASE1", "NoDigitsHere")) {
            fillValid()
            vm.onEvent(RegisterStoreUiEvent.OnPasswordChanged(weak))
            vm.onEvent(RegisterStoreUiEvent.OnSubmitClick)
            assertNotNull(weak, vm.uiState.value.passwordError)
        }
        coVerify(exactly = 0) { useCase(any()) }
    }

    @Test
    fun `sua truong thi xoa loi cua truong do`() = runTest {
        vm.onEvent(RegisterStoreUiEvent.OnSubmitClick)
        assertNotNull(vm.uiState.value.storeNameError)
        vm.onEvent(RegisterStoreUiEvent.OnStoreNameChanged("A"))
        assertNull(vm.uiState.value.storeNameError)
        vm.onEvent(RegisterStoreUiEvent.OnAdminEmailChanged("a@b.vn"))
        assertNull(vm.uiState.value.adminEmailError)
        vm.onEvent(RegisterStoreUiEvent.OnPasswordChanged("x"))
        assertNull(vm.uiState.value.passwordError)
    }

    @Test
    fun `so dien thoai sai dinh dang hien loi ngay duoi o va khong goi may chu`() = runTest {
        fillValid()
        vm.onEvent(RegisterStoreUiEvent.OnPhoneChanged("12345"))
        vm.onEvent(RegisterStoreUiEvent.OnSubmitClick)
        assertEquals("loi", vm.uiState.value.phoneError)
        vm.onEvent(RegisterStoreUiEvent.OnPhoneChanged("0901234567"))
        assertNull(vm.uiState.value.phoneError)
        coVerify(exactly = 0) { useCase(any()) }
    }

    @Test
    fun `dang ky thanh cong cat khoang trang va chap nhan hai dang so dien thoai`() = runTest {
        for (phone in listOf("0901234567", "+84901234567")) {
            coEvery { useCase(any()) } returns AppResult.Success(session)
            fillValid()
            vm.onEvent(RegisterStoreUiEvent.OnPhoneChanged(phone))
            vm.onEvent(RegisterStoreUiEvent.OnTaxCodeChanged(" 0312345678 "))
            vm.uiEffect.test {
                vm.onEvent(RegisterStoreUiEvent.OnSubmitClick)
                assertEquals(RegisterStoreUiEffect.Success, awaitItem())
            }
            coVerify {
                useCase(
                    RegisterStoreParams(
                        storeName = "Tạp hóa An",
                        adminName = "Tạp hóa An", // để trống thì lấy tên cửa hàng
                        email = "Chu@Shop.VN",
                        password = "Password123",
                        taxCode = "0312345678",
                        phone = phone
                    )
                )
            }
        }
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `truong tuy chon de trong thi gui null`() = runTest {
        coEvery { useCase(any()) } returns AppResult.Success(session)
        fillValid()
        vm.uiEffect.test {
            vm.onEvent(RegisterStoreUiEvent.OnSubmitClick)
            awaitItem()
        }
        coVerify {
            useCase(match { it.taxCode == null && it.phone == null && it.businessType == null })
        }
    }

    @Test
    fun `email da dung hien loi ngay tai o email va khong bat toast`() = runTest {
        coEvery { useCase(any()) } returns AppResult.Failure(
            AppError.Api(409, "EMAIL_ALREADY_USED", "Email đã được sử dụng")
        )
        fillValid()
        vm.uiEffect.test {
            vm.onEvent(RegisterStoreUiEvent.OnSubmitClick)
            expectNoEvents()
        }
        assertEquals("Email đã được sử dụng", vm.uiState.value.adminEmailError)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `mat khau yeu tu may chu hien loi tai o mat khau`() = runTest {
        coEvery { useCase(any()) } returns AppResult.Failure(AppError.Api(400, "PASSWORD_WEAK", "Mật khẩu yếu"))
        fillValid()
        vm.uiEffect.test {
            vm.onEvent(RegisterStoreUiEvent.OnSubmitClick)
            expectNoEvents()
        }
        assertEquals("Mật khẩu yếu", vm.uiState.value.passwordError)
    }

    @Test
    fun `loi mang hien toast va tat loading`() = runTest {
        coEvery { useCase(any()) } returns AppResult.Failure(AppError.Network())
        fillValid()
        vm.uiEffect.test {
            vm.onEvent(RegisterStoreUiEvent.OnSubmitClick)
            assertTrue(awaitItem() is RegisterStoreUiEffect.ShowToast)
        }
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `bam di den dang nhap phat hieu ung dieu huong`() = runTest {
        vm.uiEffect.test {
            vm.onEvent(RegisterStoreUiEvent.OnNavigateToLogin)
            assertEquals(RegisterStoreUiEffect.NavigateToLogin, awaitItem())
        }
    }

    @Test
    fun `bat tat hien mat khau`() = runTest {
        assertFalse(vm.uiState.value.isPasswordVisible)
        vm.onEvent(RegisterStoreUiEvent.OnTogglePasswordVisibility)
        assertTrue(vm.uiState.value.isPasswordVisible)
    }
}

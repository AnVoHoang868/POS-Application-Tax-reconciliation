package com.pos.tax.reconciliation.ui.auth

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.domain.usecase.auth.GetCurrentUserUseCase
import com.pos.tax.reconciliation.ui.feature.splash.SplashUiEffect
import com.pos.tax.reconciliation.ui.feature.splash.SplashViewModel
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Phủ luồng khởi động: còn phiên, phải đổi mật khẩu, hết hạn/không có phiên (SES-xx). */
@OptIn(ExperimentalCoroutinesApi::class)
class SplashViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val useCase = mockk<GetCurrentUserUseCase>()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun profile(mustChange: Boolean) = UserProfile(
        id = "u", storeId = "s", fullName = "A", username = "a", role = UserRole.STAFF,
        status = "ACTIVE", mustChangePassword = mustChange
    )

    private suspend fun TestScope.runSplash(result: AppResult<UserProfile>): List<SplashUiEffect> {
        coEvery { useCase() } returns result
        val vm = SplashViewModel(useCase)
        val effects = mutableListOf<SplashUiEffect>()
        val job = launch { vm.uiEffect.toList(effects) }
        advanceUntilIdle()
        job.cancel()
        return effects
    }

    @Test
    fun `phien con hieu luc di thang vao dashboard`() = runTest(dispatcher) {
        assertEquals(listOf(SplashUiEffect.NavigateToDashboard), runSplash(AppResult.Success(profile(false))))
    }

    @Test
    fun `phien con nhung bat buoc doi mat khau thi vao man hinh doi mat khau`() = runTest(dispatcher) {
        assertEquals(listOf(SplashUiEffect.NavigateToChangePassword), runSplash(AppResult.Success(profile(true))))
    }

    @Test
    fun `token het han hoac bi thu hoi (401) thi ve dang nhap`() = runTest(dispatcher) {
        val effects = runSplash(AppResult.Failure(AppError.Api(401, "AUTH_TOKEN_INVALID", "het han")))
        assertEquals(listOf(SplashUiEffect.NavigateToLogin), effects)
    }

    @Test
    fun `khong co mang thi ve dang nhap`() = runTest(dispatcher) {
        assertEquals(listOf(SplashUiEffect.NavigateToLogin), runSplash(AppResult.Failure(AppError.Network())))
    }

    @Test
    fun `chua dieu huong truoc khi het thoi gian splash`() = runTest(dispatcher) {
        coEvery { useCase() } returns AppResult.Success(profile(false))
        val vm = SplashViewModel(useCase)
        val effects = mutableListOf<SplashUiEffect>()
        val job = launch { vm.uiEffect.toList(effects) }
        advanceTimeBy(500)
        assertTrue(effects.isEmpty())
        advanceUntilIdle()
        job.cancel()
        assertEquals(1, effects.size)
    }
}

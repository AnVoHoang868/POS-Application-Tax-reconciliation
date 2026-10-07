package com.pos.tax.reconciliation.ui.feature.lock

import com.pos.tax.reconciliation.core.security.AppLockManager
import com.pos.tax.reconciliation.core.security.AppLockState
import com.pos.tax.reconciliation.core.security.PinCheck
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.domain.usecase.auth.LogoutUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Phủ luồng khóa ứng dụng ở tầng ViewModel (LK-xx): đổi/tắt PIN phải xác nhận PIN hiện tại. */
@OptIn(ExperimentalCoroutinesApi::class)
class AppLockViewModelTest {

    private val manager = mockk<AppLockManager>()
    private val tokenManager = mockk<TokenManager>()
    private val logout = mockk<LogoutUseCase>()
    private val state = MutableStateFlow(AppLockState(loaded = true, pinSet = true))

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { manager.state } returns state
        every { tokenManager.accessTokenFlow } returns flowOf("token")
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm() = AppLockViewModel(manager, tokenManager, logout)

    @Test
    fun `da dang nhap khi co token`() = runTest {
        assertTrue(vm().isLoggedIn.value)
    }

    @Test
    fun `chua dang nhap khi khong co token`() = runTest {
        every { tokenManager.accessTokenFlow } returns flowOf(null)
        assertFalse(vm().isLoggedIn.value)
    }

    @Test
    fun `verifyPin tra ket qua cua manager`() = runTest {
        coEvery { manager.verifyPin("1234") } returns PinCheck.OK
        coEvery { manager.verifyPin("0000") } returns PinCheck.WRONG
        coEvery { manager.verifyPin("9999") } returns PinCheck.TOO_MANY_ATTEMPTS
        val v = vm()
        val results = mutableListOf<PinCheck>()
        v.verifyPin("1234") { results += it }
        v.verifyPin("0000") { results += it }
        v.verifyPin("9999") { results += it }
        assertEquals(listOf(PinCheck.OK, PinCheck.WRONG, PinCheck.TOO_MANY_ATTEMPTS), results)
    }

    @Test
    fun `sinh trac hoc thanh cong mo khoa`() = runTest {
        every { manager.unlockWithBiometric() } returns Unit
        vm().onBiometricSuccess()
        verify(exactly = 1) { manager.unlockWithBiometric() }
    }

    @Test
    fun `dat PIN chuyen tiep PIN va co sinh trac cho manager`() = runTest {
        coEvery { manager.setPin("1234", true) } returns true
        coEvery { manager.setPin("12", false) } returns false
        val v = vm()
        var ok: Boolean? = null
        v.setPin("1234", true) { ok = it }
        assertEquals(true, ok)
        v.setPin("12", false) { ok = it }
        assertEquals(false, ok)
    }

    @Test
    fun `tat khoa chi thuc hien khi PIN hien tai dung`() = runTest {
        coEvery { manager.disable() } returns Unit
        coEvery { manager.verifyPin("1234") } returns PinCheck.OK
        coEvery { manager.verifyPin("0000") } returns PinCheck.WRONG
        val v = vm()
        var check: PinCheck? = null
        v.disable("0000") { check = it }
        assertEquals(PinCheck.WRONG, check)
        coVerify(exactly = 0) { manager.disable() }
        v.disable("1234") { check = it }
        assertEquals(PinCheck.OK, check)
        coVerify(exactly = 1) { manager.disable() }
    }

    @Test
    fun `doi PIN chi thuc hien khi PIN hien tai dung`() = runTest {
        coEvery { manager.setPin(any(), any()) } returns true
        coEvery { manager.verifyPin("1234") } returns PinCheck.OK
        coEvery { manager.verifyPin("0000") } returns PinCheck.WRONG
        val v = vm()
        var check: PinCheck? = null
        v.changePin("0000", "5678", false) { check = it }
        assertEquals(PinCheck.WRONG, check)
        coVerify(exactly = 0) { manager.setPin(any(), any()) }
        v.changePin("1234", "5678", true) { check = it }
        assertEquals(PinCheck.OK, check)
        coVerify(exactly = 1) { manager.setPin("5678", true) }
    }

    @Test
    fun `bat tat sinh trac hoc chuyen xuong manager`() = runTest {
        coEvery { manager.setBiometricEnabled(any()) } returns Unit
        vm().setBiometric(true)
        coVerify { manager.setBiometricEnabled(true) }
    }

    @Test
    fun `de sau chi dong loi nhac trong phien hien tai`() = runTest {
        val v = vm()
        assertFalse(v.setupDismissed.value)
        v.dismissSetup()
        assertTrue(v.setupDismissed.value)
    }

    @Test
    fun `quen PIN dang xuat qua use case`() = runTest {
        coEvery { logout() } returns Unit
        vm().logout()
        coVerify(exactly = 1) { logout() }
    }
}

package com.pos.tax.reconciliation.ui.feature.tax.einvoice.setup

import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.domain.model.tax.AccountSelection
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceRegistration
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceUsage
import com.pos.tax.reconciliation.domain.model.tax.ProviderAccount
import com.pos.tax.reconciliation.domain.model.tax.ProviderAccounts
import com.pos.tax.reconciliation.domain.model.tax.ProviderTemplate
import com.pos.tax.reconciliation.domain.model.tax.SepaySetup
import com.pos.tax.reconciliation.domain.model.tax.SetupStatus
import com.pos.tax.reconciliation.domain.model.tax.SuspendedReason
import com.pos.tax.reconciliation.domain.usecase.tax.DeleteEinvoiceCredentialsUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetEinvoiceProviderAccountsUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetEinvoiceRegistrationUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetEinvoiceUsageUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.SaveEinvoiceCredentialsUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.SelectEinvoiceAccountUseCase
import com.pos.tax.reconciliation.ui.feature.cashbook.apiError
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.SetupError
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.registration
import com.pos.tax.reconciliation.ui.feature.tax.taxChecker
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

/** M11 SePay: màn kết nối. Trạng thái theo setup_status, nhập/xóa khóa, chọn tài khoản, lỗi theo mã, khóa bí mật bị xóa khỏi state. */
@OptIn(ExperimentalCoroutinesApi::class)
class TaxEinvoiceSetupViewModelTest {

    private val getReg = mockk<GetEinvoiceRegistrationUseCase>()
    private val save = mockk<SaveEinvoiceCredentialsUseCase>()
    private val delete = mockk<DeleteEinvoiceCredentialsUseCase>()
    private val select = mockk<SelectEinvoiceAccountUseCase>()
    private val accountsUc = mockk<GetEinvoiceProviderAccountsUseCase>()
    private val usage = mockk<GetEinvoiceUsageUseCase>()

    private fun reg(setup: SepaySetup): EinvoiceRegistration = registration().copy(providerCode = "SEPAY", setup = setup)

    private val account = ProviderAccount("acc-1", "SEPAY", true, null, listOf(ProviderTemplate("1", "C26TAA", "GTGT")))

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getReg() } returns AppResult.Success(reg(SepaySetup()))
        coEvery { usage() } returns AppResult.Success(EinvoiceUsage(7, null))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(checker: PermissionChecker = taxChecker(view = true, manage = true)) =
        TaxEinvoiceSetupViewModel(checker, getReg, save, delete, select, accountsUc, usage)

    private fun TaxEinvoiceSetupViewModel.type(id: String = "cid", secret: String = "sec") {
        onEvent(TaxEinvoiceSetupUiEvent.OnClientIdChanged(id))
        onEvent(TaxEinvoiceSetupUiEvent.OnSecretChanged(secret))
    }

    @Test
    fun `khong co quyen xem thi khong goi API`() {
        val v = vm(taxChecker())
        assertTrue(v.uiState.value.noPermission)
        coVerify(exactly = 0) { getReg() }
    }

    @Test
    fun `chua ket noi hien o nhap khoa cho nguoi quan ly, nguoi chi xem khong co o nhap`() {
        val s = vm().uiState.value
        assertEquals(SetupStatus.NOT_CONNECTED, s.status)
        assertTrue(s.showCredentialForm)
        assertFalse(s.canDelete)
        assertFalse(vm(taxChecker(view = true)).uiState.value.showCredentialForm)
    }

    @Test
    fun `loi tai la khoi loi co thu lai, thu lai thanh cong thi het loi`() {
        coEvery { getReg() } returns AppResult.Failure(AppError.Network())
        val v = vm()
        assertEquals(TaxLoadError.Network, v.uiState.value.loadError)
        assertNull(v.uiState.value.registration)
        coEvery { getReg() } returns AppResult.Success(reg(SepaySetup()))
        v.onEvent(TaxEinvoiceSetupUiEvent.OnRefresh)
        assertNull(v.uiState.value.loadError)
        assertFalse(v.uiState.value.isLoading)
    }

    @Test
    fun `nut luu chi mo khi du hai truong va co mang`() {
        val v = vm()
        assertFalse(v.uiState.value.canSave)
        v.onEvent(TaxEinvoiceSetupUiEvent.OnClientIdChanged("cid"))
        assertFalse(v.uiState.value.canSave)
        v.onEvent(TaxEinvoiceSetupUiEvent.OnSecretChanged("sec"))
        assertTrue(v.uiState.value.canSave)
        v.onEvent(TaxEinvoiceSetupUiEvent.OnConnectivityChanged(false))
        assertFalse(v.uiState.value.canSave)
    }

    @Test
    fun `nhap khoa thanh cong xoa khoa bi mat khoi state, bao da ket noi, lay han ngach`() = runTest {
        val ready = reg(SepaySetup(SetupStatus.READY, credentialsSaved = true, clientIdMasked = "ci***"))
        coEvery { save("cid", "sec") } returns AppResult.Success(ready)
        val v = vm()
        v.type()
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceSetupUiEvent.OnSaveCredentials)
            assertEquals(TaxEinvoiceSetupUiEffect.ShowMessage(R.string.m11_sepay_saved_ready), awaitItem())
        }
        val s = v.uiState.value
        assertEquals("", s.clientSecret)
        assertEquals("", s.clientId)
        assertEquals("ci***", s.setup!!.clientIdMasked)
        assertEquals(SetupStatus.READY, s.status)
        assertEquals(7, s.quotaRemaining)
        assertFalse(s.isSaving)
        assertFalse(s.showCredentialForm)
        assertTrue(s.canDelete)
    }

    @Test
    fun `khoa bi mat bi xoa khoi state ngay khi gui, ca khi loi`() = runTest {
        val gate = CompletableDeferred<AppResult<EinvoiceRegistration>>()
        coEvery { save(any(), any()) } coAnswers { gate.await() }
        val v = vm()
        v.type()
        v.onEvent(TaxEinvoiceSetupUiEvent.OnSaveCredentials)
        assertTrue(v.uiState.value.isSaving)
        assertEquals("", v.uiState.value.clientSecret)
        v.onEvent(TaxEinvoiceSetupUiEvent.OnSaveCredentials)
        coVerify(exactly = 1) { save(any(), any()) }
        gate.complete(AppResult.Failure(apiError("EINVOICE_CREDENTIALS_INVALID", 422)))
        assertEquals(SetupError.CredentialsInvalid, v.uiState.value.formError)
        assertEquals("", v.uiState.value.clientSecret)
        assertEquals("cid", v.uiState.value.clientId)
        assertFalse(v.uiState.value.isSaving)
    }

    @Test
    fun `moi ma loi nhap khoa cho thong bao dung`() {
        val cases = mapOf(
            "EINVOICE_CREDENTIALS_INVALID" to SetupError.CredentialsInvalid,
            "EINVOICE_PROVIDER_ACCOUNT_TAKEN" to SetupError.AccountTaken,
            "EINVOICE_CREDENTIALS_REQUIRED" to SetupError.CredentialsRequired,
            "EINVOICE_PROVIDER_NOT_SEPAY" to SetupError.NotSepay,
            "EINVOICE_HTTPS_REQUIRED" to SetupError.HttpsRequired
        )
        cases.forEach { (code, expected) ->
            coEvery { save(any(), any()) } returns AppResult.Failure(apiError(code, 422))
            val v = vm()
            v.type()
            v.onEvent(TaxEinvoiceSetupUiEvent.OnSaveCredentials)
            assertEquals(code, expected, v.uiState.value.formError)
        }
    }

    @Test
    fun `go lai sau loi thi xoa thong bao loi`() {
        coEvery { save(any(), any()) } returns AppResult.Failure(AppError.Network())
        val v = vm()
        v.type()
        v.onEvent(TaxEinvoiceSetupUiEvent.OnSaveCredentials)
        assertEquals(SetupError.Network, v.uiState.value.formError)
        v.onEvent(TaxEinvoiceSetupUiEvent.OnSecretChanged("x"))
        assertNull(v.uiState.value.formError)
    }

    @Test
    fun `can chon tai khoan thi PUT tra danh sach, tu chon khi chi co mot lua chon`() {
        val needs = reg(SepaySetup(SetupStatus.NEEDS_SELECTION, credentialsSaved = true, accounts = listOf(account)))
        coEvery { save(any(), any()) } returns AppResult.Success(needs)
        val v = vm()
        v.type()
        v.onEvent(TaxEinvoiceSetupUiEvent.OnSaveCredentials)
        val s = v.uiState.value
        assertTrue(s.showSelection)
        assertEquals(AccountSelection("acc-1", "1", "C26TAA"), s.selection)
        assertTrue(s.canConfirmSelection)
    }

    @Test
    fun `can chon ma GET dang ky khong co tai khoan thi goi provider-accounts`() {
        coEvery { getReg() } returns AppResult.Success(reg(SepaySetup(SetupStatus.NEEDS_SELECTION, credentialsSaved = true)))
        coEvery { accountsUc() } returns AppResult.Success(ProviderAccounts(listOf(account), 12))
        val v = vm()
        assertEquals(1, v.uiState.value.accounts.size)
        assertEquals(12, v.uiState.value.quotaRemaining)
    }

    @Test
    fun `nhieu tai khoan thi phai chon du moi bam xac nhan duoc`() = runTest {
        val two = listOf(account, account.copy(id = "acc-2", templates = listOf(ProviderTemplate("1", "C26TBB", "A"), ProviderTemplate("2", "C26TCC", "B"))))
        coEvery { getReg() } returns AppResult.Success(reg(SepaySetup(SetupStatus.NEEDS_SELECTION, credentialsSaved = true, accounts = two)))
        val done = reg(SepaySetup(SetupStatus.READY, credentialsSaved = true))
        coEvery { select(AccountSelection("acc-2", "2", "C26TCC")) } returns AppResult.Success(done)
        val v = vm()
        assertFalse(v.uiState.value.canConfirmSelection)
        v.onEvent(TaxEinvoiceSetupUiEvent.OnSelectAccount("acc-2"))
        assertFalse(v.uiState.value.canConfirmSelection)
        v.onEvent(TaxEinvoiceSetupUiEvent.OnSelectTemplate("2|C26TCC"))
        assertTrue(v.uiState.value.canConfirmSelection)
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceSetupUiEvent.OnConfirmSelection)
            assertEquals(TaxEinvoiceSetupUiEffect.ShowMessage(R.string.m11_sepay_selection_saved), awaitItem())
        }
        assertEquals(SetupStatus.READY, v.uiState.value.status)
        assertTrue(v.uiState.value.accounts.isEmpty())
    }

    @Test
    fun `tai khoan dang gan cua hang khac khi chon thi bao loi trong man`() {
        coEvery { getReg() } returns AppResult.Success(reg(SepaySetup(SetupStatus.NEEDS_SELECTION, credentialsSaved = true, accounts = listOf(account))))
        coEvery { select(any()) } returns AppResult.Failure(apiError("EINVOICE_PROVIDER_ACCOUNT_TAKEN", 409))
        val v = vm()
        v.onEvent(TaxEinvoiceSetupUiEvent.OnConfirmSelection)
        assertEquals(SetupError.AccountTaken, v.uiState.value.formError)
        assertFalse(v.uiState.value.isSelecting)
    }

    @Test
    fun `tam ngung do het han ngach khong cho nhap khoa moi, khoa sai thi cho nhap lai`() {
        coEvery { getReg() } returns AppResult.Success(reg(SepaySetup(SetupStatus.SUSPENDED, SuspendedReason.QUOTA_EXHAUSTED, credentialsSaved = true)))
        assertFalse(vm().uiState.value.showCredentialForm)
        assertEquals(7, vm().uiState.value.quotaRemaining)
        coEvery { getReg() } returns AppResult.Success(reg(SepaySetup(SetupStatus.SUSPENDED, SuspendedReason.INVALID_CREDENTIALS, credentialsSaved = true)))
        assertTrue(vm().uiState.value.showCredentialForm)
    }

    @Test
    fun `xoa khoa can xac nhan roi ve chua ket noi`() = runTest {
        coEvery { getReg() } returns AppResult.Success(reg(SepaySetup(SetupStatus.READY, credentialsSaved = true, clientIdMasked = "ci***")))
        coEvery { delete() } returns AppResult.Success(reg(SepaySetup()))
        val v = vm()
        v.onEvent(TaxEinvoiceSetupUiEvent.OnAskDelete)
        assertTrue(v.uiState.value.confirmDelete)
        v.onEvent(TaxEinvoiceSetupUiEvent.OnDismissDelete)
        coVerify(exactly = 0) { delete() }
        v.onEvent(TaxEinvoiceSetupUiEvent.OnAskDelete)
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceSetupUiEvent.OnConfirmDelete)
            assertEquals(TaxEinvoiceSetupUiEffect.ShowMessage(R.string.m11_sepay_deleted), awaitItem())
        }
        assertEquals(SetupStatus.NOT_CONNECTED, v.uiState.value.status)
        assertNull(v.uiState.value.quotaRemaining)
        assertFalse(v.uiState.value.confirmDelete)
    }

    @Test
    fun `mat mang khong cho xoa khoa`() {
        coEvery { getReg() } returns AppResult.Success(reg(SepaySetup(SetupStatus.READY, credentialsSaved = true)))
        val v = vm()
        v.onEvent(TaxEinvoiceSetupUiEvent.OnConnectivityChanged(false))
        v.onEvent(TaxEinvoiceSetupUiEvent.OnAskDelete)
        assertFalse(v.uiState.value.confirmDelete)
        coVerify(exactly = 0) { delete() }
    }

    @Test
    fun `chi mo lien ket https cua may chu`() = runTest {
        coEvery { getReg() } returns AppResult.Success(reg(SepaySetup(setupUrl = "https://sepay.vn/dang-ky")))
        val v = vm()
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceSetupUiEvent.OnOpenSetupUrl)
            assertEquals(TaxEinvoiceSetupUiEffect.OpenUrl("https://sepay.vn/dang-ky"), awaitItem())
        }
        coEvery { getReg() } returns AppResult.Success(reg(SepaySetup(setupUrl = "http://evil.example/")))
        val bad = vm()
        bad.uiEffect.test {
            bad.onEvent(TaxEinvoiceSetupUiEvent.OnOpenSetupUrl)
            expectNoEvents()
        }
    }

    @Test
    fun `do dai o nhap bi gioi han va hien an khoa bat tat`() {
        val v = vm()
        v.onEvent(TaxEinvoiceSetupUiEvent.OnSecretChanged("x".repeat(CLIENT_SECRET_MAX + 50)))
        v.onEvent(TaxEinvoiceSetupUiEvent.OnClientIdChanged("y".repeat(CLIENT_ID_MAX + 5)))
        assertEquals(CLIENT_SECRET_MAX, v.uiState.value.clientSecret.length)
        assertEquals(CLIENT_ID_MAX, v.uiState.value.clientId.length)
        assertFalse(v.uiState.value.secretVisible)
        v.onEvent(TaxEinvoiceSetupUiEvent.OnToggleSecretVisible)
        assertTrue(v.uiState.value.secretVisible)
    }
}

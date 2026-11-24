package com.pos.tax.reconciliation.ui.feature.tax.einvoice.list

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceDocStatus
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceFilter
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceKind
import com.pos.tax.reconciliation.domain.model.tax.EinvoicePage
import com.pos.tax.reconciliation.domain.model.tax.RegistrationStatus
import com.pos.tax.reconciliation.domain.usecase.tax.GetEinvoiceRegistrationUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetEinvoicesUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.RegisterEinvoiceUseCase
import com.pos.tax.reconciliation.ui.feature.cashbook.apiError
import com.pos.tax.reconciliation.ui.feature.cashbook.fakeClock
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.RegisterError
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.einvoice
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

/** M11-E1: danh sách hóa đơn điện tử: quyền, bộ lọc, phân trang, bốn trạng thái, thẻ nghĩa vụ và đăng ký (W-E6). */
@OptIn(ExperimentalCoroutinesApi::class)
class TaxEinvoiceListViewModelTest {

    private val getList = mockk<GetEinvoicesUseCase>()
    private val getRegistration = mockk<GetEinvoiceRegistrationUseCase>()
    private val register = mockk<RegisterEinvoiceUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getList(any(), any()) } returns AppResult.Success(EinvoicePage(listOf(einvoice("a"), einvoice("b")), null))
        coEvery { getRegistration() } returns AppResult.Success(registration())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(checker: PermissionChecker = taxChecker(manage = true), handle: SavedStateHandle = SavedStateHandle()) =
        TaxEinvoiceListViewModel(handle, checker, fakeClock(), getList, getRegistration, register)

    private fun started(checker: PermissionChecker = taxChecker(manage = true), handle: SavedStateHandle = SavedStateHandle()) =
        vm(checker, handle).also { it.onEvent(TaxEinvoiceListUiEvent.OnScreenResumed) }

    @Test
    fun `khong co co thue thi khong goi API va hien khong co quyen`() {
        val v = started(taxChecker())
        assertTrue(v.uiState.value.noPermission)
        coVerify(exactly = 0) { getList(any(), any()) }
        coVerify(exactly = 0) { getRegistration() }
    }

    @Test
    fun `quyen nap muon, co quyen roi moi tai`() {
        val checker = taxChecker(loaded = false)
        val v = started(checker)
        assertFalse(v.uiState.value.noPermission)
        coVerify(exactly = 0) { getList(any(), any()) }
        checker.update(listOf("tax.view"), subscriptionReadOnly = false)
        assertEquals(2, v.uiState.value.items.size)
    }

    @Test
    fun `tai thanh cong co du lieu va the dang ky`() {
        val v = started()
        val s = v.uiState.value
        assertTrue(s.loaded)
        assertEquals(listOf("a", "b"), s.items.map { it.id })
        assertTrue(s.registration is RegistrationState.Loaded)
        assertFalse(s.isEmptyUnfiltered)
    }

    @Test
    fun `tham so status cua route dat bo loc va goi dung status`() {
        val v = started(handle = SavedStateHandle(mapOf("status" to "FAILED")))
        assertEquals(EinvoiceDocStatus.FAILED, v.uiState.value.statusFilter)
        coVerify { getList(EinvoiceFilter(EinvoiceDocStatus.FAILED, null), null) }
    }

    @Test
    fun `status la hoac rong cua route la tat ca`() {
        assertNull(started(handle = SavedStateHandle(mapOf("status" to "BOGUS"))).uiState.value.statusFilter)
        assertNull(started(handle = SavedStateHandle(mapOf("status" to ""))).uiState.value.statusFilter)
    }

    @Test
    fun `chon loc trang thai va loai gui len may chu, xoa loc ve tat ca`() {
        val v = started()
        v.onEvent(TaxEinvoiceListUiEvent.OnStatusSelected(EinvoiceDocStatus.FAILED))
        coVerify { getList(EinvoiceFilter(EinvoiceDocStatus.FAILED, null), null) }
        v.onEvent(TaxEinvoiceListUiEvent.OnKindSelected(EinvoiceKind.ADJUSTMENT))
        coVerify { getList(EinvoiceFilter(EinvoiceDocStatus.FAILED, EinvoiceKind.ADJUSTMENT), null) }
        assertTrue(v.uiState.value.hasFilter)
        v.onEvent(TaxEinvoiceListUiEvent.OnClearFilters)
        assertFalse(v.uiState.value.hasFilter)
        coVerify { getList(EinvoiceFilter(), null) }
    }

    @Test
    fun `chon lai cung bo loc khong tai lai`() {
        val v = started()
        v.onEvent(TaxEinvoiceListUiEvent.OnStatusSelected(null))
        coVerify(exactly = 1) { getList(any(), any()) }
    }

    @Test
    fun `rong khong loc la empty unfiltered, rong co loc la empty filtered`() {
        coEvery { getList(any(), any()) } returns AppResult.Success(EinvoicePage(emptyList(), null))
        val v = started()
        assertTrue(v.uiState.value.isEmptyUnfiltered)
        v.onEvent(TaxEinvoiceListUiEvent.OnStatusSelected(EinvoiceDocStatus.ISSUED))
        assertTrue(v.uiState.value.isEmptyFiltered)
        assertFalse(v.uiState.value.isEmptyUnfiltered)
    }

    @Test
    fun `loi trang dau thay danh sach bang khoi loi, thu lai thanh cong`() {
        coEvery { getList(any(), any()) } returns AppResult.Failure(AppError.Network())
        val v = started()
        assertEquals(TaxLoadError.Network, v.uiState.value.loadError)
        assertTrue(v.uiState.value.items.isEmpty())
        coEvery { getList(any(), any()) } returns AppResult.Success(EinvoicePage(listOf(einvoice("a")), null))
        v.onEvent(TaxEinvoiceListUiEvent.OnRetry)
        assertNull(v.uiState.value.loadError)
        assertEquals(1, v.uiState.value.items.size)
    }

    @Test
    fun `keo lam moi loi giu dong cu`() {
        val v = started()
        coEvery { getList(any(), any()) } returns AppResult.Failure(apiError("INTERNAL", 500))
        v.onEvent(TaxEinvoiceListUiEvent.OnRefresh)
        assertEquals(2, v.uiState.value.items.size)
        assertNull(v.uiState.value.loadError)
        assertFalse(v.uiState.value.isRefreshing)
    }

    @Test
    fun `phan trang noi tiep bang cursor va bo dong trung`() {
        coEvery { getList(any(), null) } returns AppResult.Success(EinvoicePage(listOf(einvoice("a"), einvoice("b")), "c1"))
        coEvery { getList(any(), "c1") } returns AppResult.Success(EinvoicePage(listOf(einvoice("b"), einvoice("c")), null))
        val v = started()
        v.onEvent(TaxEinvoiceListUiEvent.OnLoadMore)
        assertEquals(listOf("a", "b", "c"), v.uiState.value.items.map { it.id })
        assertNull(v.uiState.value.nextCursor)
    }

    @Test
    fun `loi tai them giu danh sach va cho thu lai`() {
        coEvery { getList(any(), null) } returns AppResult.Success(EinvoicePage(listOf(einvoice("a")), "c1"))
        coEvery { getList(any(), "c1") } returns AppResult.Failure(AppError.Network())
        val v = started()
        v.onEvent(TaxEinvoiceListUiEvent.OnLoadMore)
        assertTrue(v.uiState.value.loadMoreError)
        assertEquals(1, v.uiState.value.items.size)
        v.onEvent(TaxEinvoiceListUiEvent.OnLoadMore)
        coVerify(exactly = 1) { getList(any(), "c1") }
        coEvery { getList(any(), "c1") } returns AppResult.Success(EinvoicePage(listOf(einvoice("z")), null))
        v.onEvent(TaxEinvoiceListUiEvent.OnRetryLoadMore)
        assertEquals(listOf("a", "z"), v.uiState.value.items.map { it.id })
    }

    @Test
    fun `mo mot hang va nut thieu hoa don dieu huong dung`() = runTest {
        val v = started()
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceListUiEvent.OnOpenItem(einvoice("b")))
            assertEquals(TaxEinvoiceListUiEffect.NavigateToEinvoice("b"), awaitItem())
            v.onEvent(TaxEinvoiceListUiEvent.OnOpenMissing)
            assertEquals(TaxEinvoiceListUiEffect.NavigateToMissing, awaitItem())
            v.onEvent(TaxEinvoiceListUiEvent.OnOpenSetup)
            assertEquals(TaxEinvoiceListUiEffect.NavigateToSetup, awaitItem())
            v.onEvent(TaxEinvoiceListUiEvent.OnOpenReconcile)
            assertEquals(TaxEinvoiceListUiEffect.NavigateToReconcile, awaitItem())
        }
    }

    @Test
    fun `quay ve tu chi tiet thi lam moi em khong hien khung xuong`() {
        val v = started()
        v.onEvent(TaxEinvoiceListUiEvent.OnOpenItem(einvoice("a")))
        coEvery { getList(any(), any()) } returns AppResult.Success(EinvoicePage(listOf(einvoice("a", status = EinvoiceDocStatus.ISSUED)), null))
        v.onEvent(TaxEinvoiceListUiEvent.OnScreenResumed)
        assertEquals(EinvoiceDocStatus.ISSUED, v.uiState.value.items.single().status)
        assertTrue(v.uiState.value.loaded)
    }

    @Test
    fun `loi rieng cua the nghia vu khong chan danh sach, thu lai tai duoc`() {
        coEvery { getRegistration() } returns AppResult.Failure(apiError("INTERNAL", 500))
        val v = started()
        assertEquals(RegistrationState.Error, v.uiState.value.registration)
        assertEquals(2, v.uiState.value.items.size)
        coEvery { getRegistration() } returns AppResult.Success(registration(overdue = true))
        v.onEvent(TaxEinvoiceListUiEvent.OnRetryRegistration)
        assertTrue((v.uiState.value.registration as RegistrationState.Loaded).registration.overdue)
    }

    @Test
    fun `nut ghi chi cho quan ly, het han hoac mat mang thi khong mo hop dang ky`() {
        val viewer = started(taxChecker(view = true))
        assertFalse(viewer.uiState.value.canManage)
        viewer.onEvent(TaxEinvoiceListUiEvent.OnOpenRegisterDialog)
        // viewer không có quyền ghi nên writeEnabled false
        assertNull(viewer.uiState.value.registerDialog)
        val expired = started(taxChecker(manage = true, readOnly = true))
        expired.onEvent(TaxEinvoiceListUiEvent.OnOpenRegisterDialog)
        assertNull(expired.uiState.value.registerDialog)
        val offline = started()
        offline.onEvent(TaxEinvoiceListUiEvent.OnConnectivityChanged(false))
        offline.onEvent(TaxEinvoiceListUiEvent.OnOpenRegisterDialog)
        assertNull(offline.uiState.value.registerDialog)
    }

    @Test
    fun `dang ky thanh cong cap nhat the, dong hop va tai lai danh sach`() = runTest {
        val after = registration(RegistrationStatus.ACCEPTED)
        coEvery { register() } returns AppResult.Success(after)
        val v = started()
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceListUiEvent.OnOpenRegisterDialog)
            assertEquals(RegisterDialogState(), v.uiState.value.registerDialog)
            v.onEvent(TaxEinvoiceListUiEvent.OnConfirmRegister)
            assertEquals(TaxEinvoiceListUiEffect.ShowMessage(R.string.m11_einv_reg_done), awaitItem())
        }
        assertNull(v.uiState.value.registerDialog)
        assertEquals(RegistrationState.Loaded(after), v.uiState.value.registration)
        coVerify(atLeast = 2) { getList(any(), any()) }
    }

    @Test
    fun `dang ky loi hien trong hop theo ma, khong dong hop`() {
        fun failWith(code: String, status: Int) = started().also {
            coEvery { register() } returns AppResult.Failure(apiError(code, status))
            it.onEvent(TaxEinvoiceListUiEvent.OnOpenRegisterDialog)
            it.onEvent(TaxEinvoiceListUiEvent.OnConfirmRegister)
        }.uiState.value.registerDialog
        assertEquals(RegisterError.TaxCodeRequired, failWith("TAX_CODE_REQUIRED", 422)!!.error)
        assertEquals(RegisterError.TaxCodeTaken, failWith("TAX_CODE_TAKEN", 409)!!.error)
        assertEquals(RegisterError.ProviderUnavailable, failWith("EINVOICE_PROVIDER_UNAVAILABLE", 503)!!.error)
        assertEquals(RegisterError.InvalidFormat, failWith("VALIDATION_FAILED", 400)!!.error)
        assertFalse(failWith("TAX_CODE_REQUIRED", 422)!!.loading)
    }

    @Test
    fun `bam dang ky hai lan chi gui mot yeu cau`() = runTest {
        val gate = CompletableDeferred<AppResult<com.pos.tax.reconciliation.domain.model.tax.EinvoiceRegistration>>()
        coEvery { register() } coAnswers { gate.await() }
        val v = started()
        v.onEvent(TaxEinvoiceListUiEvent.OnOpenRegisterDialog)
        v.onEvent(TaxEinvoiceListUiEvent.OnConfirmRegister)
        v.onEvent(TaxEinvoiceListUiEvent.OnConfirmRegister)
        assertTrue(v.uiState.value.registerDialog!!.loading)
        // đang gửi thì không đóng được hộp
        v.onEvent(TaxEinvoiceListUiEvent.OnDismissRegisterDialog)
        assertTrue(v.uiState.value.registerDialog != null)
        gate.complete(AppResult.Success(registration(RegistrationStatus.ACCEPTED)))
        coVerify(exactly = 1) { register() }
    }
}

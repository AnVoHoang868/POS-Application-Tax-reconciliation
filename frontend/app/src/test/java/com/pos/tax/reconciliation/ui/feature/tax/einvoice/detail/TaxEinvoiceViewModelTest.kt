package com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.share.EinvoiceFileSharer
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceDocStatus
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceFile
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceFileKind
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceKind
import com.pos.tax.reconciliation.domain.model.tax.OutboxState
import com.pos.tax.reconciliation.domain.model.tax.RetryAction
import com.pos.tax.reconciliation.domain.model.tax.SharedTaxFile
import com.pos.tax.reconciliation.domain.usecase.tax.DownloadEinvoiceFileUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetEinvoiceUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.RetryEinvoiceUseCase
import com.pos.tax.reconciliation.ui.feature.cashbook.apiError
import com.pos.tax.reconciliation.ui.feature.cashbook.fakeClock
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.RetryError
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.einvoice
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.einvoiceDetail
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.outbox
import com.pos.tax.reconciliation.ui.feature.tax.taxChecker
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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

/** M11-E2: chi tiết hóa đơn điện tử và thử lại gửi (quyền, trạng thái, phản hồi REQUEUED/DUE_NOW/NONE, lỗi theo mã). */
@OptIn(ExperimentalCoroutinesApi::class)
class TaxEinvoiceViewModelTest {

    private val getOne = mockk<GetEinvoiceUseCase>()
    private val retry = mockk<RetryEinvoiceUseCase>()
    private val download = mockk<DownloadEinvoiceFileUseCase>()
    private val sharer = mockk<EinvoiceFileSharer>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getOne("e1") } returns AppResult.Success(einvoiceDetail())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(checker: PermissionChecker = taxChecker(manage = true), id: String = "e1") =
        TaxEinvoiceViewModel(SavedStateHandle(mapOf("einvoiceId" to id)), checker, fakeClock(), getOne, retry, download, sharer)

    @Test
    fun `khong co co thue thi khong goi API`() {
        val v = vm(taxChecker())
        assertTrue(v.uiState.value.noPermission)
        coVerify(exactly = 0) { getOne(any()) }
    }

    @Test
    fun `tai chi tiet thanh cong`() {
        val s = vm().uiState.value
        assertEquals("e1", s.detail!!.einvoice.id)
        assertFalse(s.isLoading)
        assertNull(s.loadError)
    }

    @Test
    fun `404 la khong tim thay, loi khac la khoi loi co thu lai`() {
        coEvery { getOne("e1") } returns AppResult.Failure(apiError("NOT_FOUND", 404))
        val notFound = vm().uiState.value
        assertTrue(notFound.notFound)
        assertNull(notFound.loadError)
        coEvery { getOne("e1") } returns AppResult.Failure(AppError.Network())
        val v = vm()
        assertEquals(TaxLoadError.Network, v.uiState.value.loadError)
        coEvery { getOne("e1") } returns AppResult.Success(einvoiceDetail())
        v.onEvent(TaxEinvoiceUiEvent.OnRetryLoad)
        assertNull(v.uiState.value.loadError)
        assertTrue(v.uiState.value.detail != null)
    }

    @Test
    fun `thanh nut chi voi quan ly va hoa don cho hoac loi`() {
        assertTrue(vm().uiState.value.showRetryBar)
        assertFalse(vm(taxChecker(view = true)).uiState.value.showRetryBar)
        coEvery { getOne("e1") } returns AppResult.Success(einvoiceDetail(einvoice(status = EinvoiceDocStatus.ISSUED)))
        assertFalse(vm().uiState.value.showRetryBar)
        coEvery { getOne("e1") } returns AppResult.Success(einvoiceDetail(einvoice(status = EinvoiceDocStatus.CANCELLED)))
        assertFalse(vm().uiState.value.showRetryBar)
        coEvery { getOne("e1") } returns AppResult.Success(einvoiceDetail(einvoice(status = EinvoiceDocStatus.FAILED, outboxState = null)))
        assertTrue(vm().uiState.value.showRetryBar)
    }

    @Test
    fun `ly do nut mo theo thu tu het han, mat mang, dang gui`() {
        val expired = vm(taxChecker(manage = true, readOnly = true)).uiState.value
        assertEquals(RetryWhy.ReadOnly, expired.retryWhy)
        assertFalse(expired.retryEnabled)
        val v = vm()
        assertNull(v.uiState.value.retryWhy)
        assertTrue(v.uiState.value.retryEnabled)
        v.onEvent(TaxEinvoiceUiEvent.OnConnectivityChanged(false))
        assertEquals(RetryWhy.Offline, v.uiState.value.retryWhy)
        coEvery { getOne("e1") } returns AppResult.Success(einvoiceDetail(einvoice(outboxState = OutboxState.SENDING)))
        val sending = vm().uiState.value
        assertEquals(RetryWhy.Sending, sending.retryWhy)
        assertFalse(sending.retryEnabled)
        assertEquals(RetryWhy.ReadOnly, vm(taxChecker(manage = true, readOnly = true)).uiState.value.retryWhy)
    }

    @Test
    fun `thu lai khi het han hoac mat mang khong goi API`() {
        val expired = vm(taxChecker(manage = true, readOnly = true))
        expired.onEvent(TaxEinvoiceUiEvent.OnRetrySend)
        val offline = vm().also { it.onEvent(TaxEinvoiceUiEvent.OnConnectivityChanged(false)) }
        offline.onEvent(TaxEinvoiceUiEvent.OnRetrySend)
        val viewer = vm(taxChecker(view = true))
        viewer.onEvent(TaxEinvoiceUiEvent.OnRetrySend)
        coVerify(exactly = 0) { retry(any()) }
    }

    @Test
    fun `REQUEUED bao da dua vao hang doi va tai lai chi tiet`() = runTest {
        coEvery { retry("e1") } returns AppResult.Success(RetryAction.REQUEUED)
        val v = vm()
        coEvery { getOne("e1") } returns AppResult.Success(einvoiceDetail(einvoice(status = EinvoiceDocStatus.PENDING, attempt = 0)))
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceUiEvent.OnRetrySend)
            assertEquals(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_retry_requeued), awaitItem())
        }
        assertFalse(v.uiState.value.isRetrying)
        assertEquals(0, v.uiState.value.detail!!.einvoice.attempt)
        coVerify(exactly = 2) { getOne("e1") }
    }

    @Test
    fun `DUE_NOW bao se gui ngay va tai lai chi tiet`() = runTest {
        coEvery { retry("e1") } returns AppResult.Success(RetryAction.DUE_NOW)
        val v = vm()
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceUiEvent.OnRetrySend)
            assertEquals(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_retry_due_now), awaitItem())
        }
        coVerify(exactly = 2) { getOne("e1") }
    }

    @Test
    fun `NONE hien giai thich, khoa nut 3 giay roi bam lai duoc`() = runTest {
        coEvery { retry("e1") } returns AppResult.Success(RetryAction.NONE)
        val v = vm()
        v.onEvent(TaxEinvoiceUiEvent.OnRetrySend)
        assertTrue(v.uiState.value.retryNone)
        assertTrue(v.uiState.value.retryCooldown)
        assertFalse(v.uiState.value.retryEnabled)
        v.onEvent(TaxEinvoiceUiEvent.OnRetrySend)
        coVerify(exactly = 1) { retry("e1") }
        kotlinx.coroutines.delay(3_100)
        assertTrue(v.uiState.value.retryEnabled)
    }

    @Test
    fun `bam hai lan chi gui mot yeu cau`() = runTest {
        val gate = CompletableDeferred<AppResult<RetryAction>>()
        coEvery { retry("e1") } coAnswers { gate.await() }
        val v = vm()
        v.onEvent(TaxEinvoiceUiEvent.OnRetrySend)
        v.onEvent(TaxEinvoiceUiEvent.OnRetrySend)
        assertTrue(v.uiState.value.isRetrying)
        gate.complete(AppResult.Success(RetryAction.NONE))
        coVerify(exactly = 1) { retry("e1") }
    }

    @Test
    fun `chua dang ky hien the canh bao trong man`() {
        coEvery { retry("e1") } returns AppResult.Failure(apiError("EINVOICE_NOT_REGISTERED", 422))
        val v = vm()
        v.onEvent(TaxEinvoiceUiEvent.OnRetrySend)
        assertEquals(RetryError.NotRegistered, v.uiState.value.retryError)
        assertFalse(v.uiState.value.isRetrying)
    }

    @Test
    fun `khong cho thu lai 409 thi bao va tai lai de nut bien mat`() = runTest {
        coEvery { retry("e1") } returns AppResult.Failure(apiError("EINVOICE_RETRY_NOT_ALLOWED", 409))
        val v = vm()
        coEvery { getOne("e1") } returns AppResult.Success(einvoiceDetail(einvoice(status = EinvoiceDocStatus.ISSUED)))
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceUiEvent.OnRetrySend)
            assertEquals(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_err_not_allowed), awaitItem())
        }
        assertFalse(v.uiState.value.showRetryBar)
    }

    @Test
    fun `loi mang va quyen khi thu lai la toast, nut bam lai duoc`() = runTest {
        val v = vm()
        v.uiEffect.test {
            coEvery { retry("e1") } returns AppResult.Failure(AppError.Network())
            v.onEvent(TaxEinvoiceUiEvent.OnRetrySend)
            assertEquals(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_err_network), awaitItem())
            coEvery { retry("e1") } returns AppResult.Failure(apiError("PERMISSION_DENIED", 403))
            v.onEvent(TaxEinvoiceUiEvent.OnRetrySend)
            assertEquals(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_permission_denied_snack), awaitItem())
        }
        assertTrue(v.uiState.value.retryEnabled)
    }

    @Test
    fun `lich su gui ba dong cuoi, xem them mo het`() {
        val rows = (1..5).map { outbox("o$it", "2026-10-2${it}T03:00:00Z") }
        coEvery { getOne("e1") } returns AppResult.Success(einvoiceDetail(outbox = rows))
        val v = vm()
        assertEquals(listOf("o3", "o4", "o5"), v.uiState.value.visibleOutbox().map { it.id })
        assertTrue(v.uiState.value.hasHiddenHistory)
        v.onEvent(TaxEinvoiceUiEvent.OnToggleHistory)
        assertEquals(5, v.uiState.value.visibleOutbox().size)
        assertFalse(v.uiState.value.hasHiddenHistory)
    }

    @Test
    fun `hoa don dieu chinh mo hoa don goc dung original_id, sao chep phat effect`() = runTest {
        coEvery { getOne("e1") } returns AppResult.Success(
            einvoiceDetail(einvoice(kind = EinvoiceKind.ADJUSTMENT, amount = -50_000, originalId = "orig", returnOrderId = "ret1"))
        )
        val v = vm()
        assertEquals(-50_000L, v.uiState.value.detail!!.einvoice.amountTotal)
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceUiEvent.OnOpenOriginal)
            assertEquals(TaxEinvoiceUiEffect.NavigateToEinvoice("orig"), awaitItem())
            v.onEvent(TaxEinvoiceUiEvent.OnOpenReturn)
            assertEquals(TaxEinvoiceUiEffect.NavigateToReturn("ret1"), awaitItem())
            v.onEvent(TaxEinvoiceUiEvent.OnOpenInvoice)
            assertEquals(TaxEinvoiceUiEffect.NavigateToInvoice("inv-e1"), awaitItem())
            v.onEvent(TaxEinvoiceUiEvent.OnCopy("ABC"))
            assertEquals(TaxEinvoiceUiEffect.CopyText("ABC"), awaitItem())
            v.onEvent(TaxEinvoiceUiEvent.OnBack)
            assertEquals(TaxEinvoiceUiEffect.NavigateBack, awaitItem())
        }
    }

    // ---- M11 SePay ----

    private val issuedWithFiles = einvoiceDetail(
        einvoice(status = EinvoiceDocStatus.ISSUED, outboxState = null).copy(filesAvailable = true, providerCode = "SEPAY")
    )

    @Test
    fun `RECOVERED bao Da phat hanh va tai lai chi tiet`() = runTest {
        coEvery { retry("e1") } returns AppResult.Success(RetryAction.RECOVERED)
        val v = vm()
        coEvery { getOne("e1") } returns AppResult.Success(einvoiceDetail(einvoice(status = EinvoiceDocStatus.ISSUED, outboxState = null)))
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceUiEvent.OnRetrySend)
            assertEquals(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_retry_recovered), awaitItem())
        }
        assertEquals(EinvoiceDocStatus.ISSUED, v.uiState.value.detail!!.einvoice.status)
        assertFalse(v.uiState.value.showRetryBar)
    }

    @Test
    fun `chua xac nhan ket qua thi nut gui lai mo voi ly do rieng va khong goi API`() {
        coEvery { getOne("e1") } returns AppResult.Success(einvoiceDetail(einvoice(outboxState = OutboxState.UNKNOWN)))
        val v = vm()
        assertEquals(RetryWhy.OutcomeUnknown, v.uiState.value.retryWhy)
        assertFalse(v.uiState.value.retryEnabled)
        v.onEvent(TaxEinvoiceUiEvent.OnRetrySend)
        coVerify(exactly = 0) { retry(any()) }
    }

    @Test
    fun `409 EINVOICE_OUTCOME_UNKNOWN bao va tai lai`() = runTest {
        coEvery { retry("e1") } returns AppResult.Failure(apiError("EINVOICE_OUTCOME_UNKNOWN", 409))
        val v = vm()
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceUiEvent.OnRetrySend)
            assertEquals(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_err_outcome_unknown), awaitItem())
        }
        coVerify(exactly = 2) { getOne("e1") }
        assertFalse(v.uiState.value.isRetrying)
    }

    @Test
    fun `503 EINVOICE_PROVIDER_UNAVAILABLE bao SePay chua phan hoi va cho bam lai`() = runTest {
        coEvery { retry("e1") } returns AppResult.Failure(apiError("EINVOICE_PROVIDER_UNAVAILABLE", 503))
        val v = vm()
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceUiEvent.OnRetrySend)
            assertEquals(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_err_provider_unavailable), awaitItem())
        }
        assertTrue(v.uiState.value.retryEnabled)
    }

    @Test
    fun `nut tai tep chi hien khi files_available`() {
        assertFalse(vm().uiState.value.showFiles)
        coEvery { getOne("e1") } returns AppResult.Success(issuedWithFiles)
        assertTrue(vm().uiState.value.showFiles)
        assertFalse(vm(taxChecker()).uiState.value.showFiles)
    }

    @Test
    fun `tai PDF thanh cong ghi tep roi phat effect chia se`() = runTest {
        coEvery { getOne("e1") } returns AppResult.Success(issuedWithFiles)
        val file = EinvoiceFile(EinvoiceFileKind.PDF, "HD-001.pdf", byteArrayOf(1, 2, 3))
        val shared = SharedTaxFile("content://x/HD-001.pdf", "application/pdf")
        coEvery { download("e1", EinvoiceFileKind.PDF) } returns AppResult.Success(file)
        coEvery { sharer.save(file) } returns shared
        val v = vm()
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceUiEvent.OnDownloadFile(EinvoiceFileKind.PDF))
            assertEquals(TaxEinvoiceUiEffect.ShareFile(shared), awaitItem())
        }
        assertNull(v.uiState.value.downloadingKind)
    }

    @Test
    fun `dang tai thi bam them khong goi lan hai, mat mang thi khong tai`() = runTest {
        coEvery { getOne("e1") } returns AppResult.Success(issuedWithFiles)
        val gate = CompletableDeferred<AppResult<EinvoiceFile>>()
        coEvery { download("e1", any()) } coAnswers { gate.await() }
        val v = vm()
        v.onEvent(TaxEinvoiceUiEvent.OnDownloadFile(EinvoiceFileKind.PDF))
        assertEquals(EinvoiceFileKind.PDF, v.uiState.value.downloadingKind)
        v.onEvent(TaxEinvoiceUiEvent.OnDownloadFile(EinvoiceFileKind.XML))
        coVerify(exactly = 1) { download("e1", any()) }
        gate.complete(AppResult.Failure(AppError.Network()))
        val offline = vm().also { it.onEvent(TaxEinvoiceUiEvent.OnConnectivityChanged(false)) }
        offline.onEvent(TaxEinvoiceUiEvent.OnDownloadFile(EinvoiceFileKind.XML))
        coVerify(exactly = 1) { download(any(), any()) }
    }

    @Test
    fun `EINVOICE_FILE_UNAVAILABLE bao loi va tai lai de nut bien mat`() = runTest {
        coEvery { getOne("e1") } returns AppResult.Success(issuedWithFiles)
        coEvery { download("e1", EinvoiceFileKind.XML) } returns AppResult.Failure(apiError("EINVOICE_FILE_UNAVAILABLE", 409))
        val v = vm()
        coEvery { getOne("e1") } returns AppResult.Success(einvoiceDetail(einvoice(status = EinvoiceDocStatus.ISSUED, outboxState = null)))
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceUiEvent.OnDownloadFile(EinvoiceFileKind.XML))
            assertEquals(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_file_err_unavailable), awaitItem())
        }
        assertFalse(v.uiState.value.showFiles)
        assertNull(v.uiState.value.downloadingKind)
    }

    @Test
    fun `tai tep loi mang hoac khong ghi duoc tep thi bao loi nhe`() = runTest {
        coEvery { getOne("e1") } returns AppResult.Success(issuedWithFiles)
        coEvery { download("e1", EinvoiceFileKind.PDF) } returns AppResult.Failure(AppError.Network())
        val v = vm()
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceUiEvent.OnDownloadFile(EinvoiceFileKind.PDF))
            assertEquals(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_err_network), awaitItem())
        }
        val file = EinvoiceFile(EinvoiceFileKind.PDF, null, byteArrayOf(1))
        coEvery { download("e1", EinvoiceFileKind.PDF) } returns AppResult.Success(file)
        coEvery { sharer.save(file) } throws java.io.IOException("disk full")
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceUiEvent.OnDownloadFile(EinvoiceFileKind.PDF))
            assertEquals(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_file_err_generic), awaitItem())
        }
        assertNull(v.uiState.value.downloadingKind)
    }
}

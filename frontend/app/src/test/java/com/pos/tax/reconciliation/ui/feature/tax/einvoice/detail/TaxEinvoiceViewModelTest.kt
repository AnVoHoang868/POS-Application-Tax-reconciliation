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
import com.pos.tax.reconciliation.domain.model.pos.BuyerParams
import io.mockk.slot
import com.pos.tax.reconciliation.domain.model.tax.OutboxState
import com.pos.tax.reconciliation.domain.model.tax.RetryAction
import com.pos.tax.reconciliation.domain.model.tax.SharedTaxFile
import com.pos.tax.reconciliation.domain.usecase.tax.AdjustInfoEinvoiceUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.DownloadEinvoiceFileUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetEinvoiceUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.ReplaceEinvoiceUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.RetryEinvoiceUseCase
import com.pos.tax.reconciliation.ui.feature.cashbook.apiError
import com.pos.tax.reconciliation.ui.feature.cashbook.fakeClock
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.ReplaceError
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
    private val replace = mockk<ReplaceEinvoiceUseCase>()
    private val adjust = mockk<AdjustInfoEinvoiceUseCase>()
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
        TaxEinvoiceViewModel(SavedStateHandle(mapOf("einvoiceId" to id)), checker, fakeClock(), getOne, retry, replace, adjust, download, sharer)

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

    private val issued = einvoiceDetail(einvoice(status = EinvoiceDocStatus.ISSUED, outboxState = OutboxState.DONE))

    @Test
    fun `nut thay the chi hien voi hoa don ban da phat hanh va co tax manage`() {
        coEvery { getOne("e1") } returns AppResult.Success(issued)
        assertTrue(vm().uiState.value.showReplace)
        assertFalse(vm(taxChecker(view = true)).uiState.value.showReplace)
        for (status in listOf(EinvoiceDocStatus.PENDING, EinvoiceDocStatus.FAILED, EinvoiceDocStatus.CANCELLED)) {
            coEvery { getOne("e1") } returns AppResult.Success(einvoiceDetail(einvoice(status = status)))
            assertFalse(status.name, vm().uiState.value.showReplace)
        }
        coEvery { getOne("e1") } returns AppResult.Success(
            einvoiceDetail(einvoice(status = EinvoiceDocStatus.ISSUED, kind = EinvoiceKind.ADJUSTMENT, originalId = "o1"))
        )
        assertFalse(vm().uiState.value.showReplace)
    }

    @Test
    fun `nguoi mua nhap do dang thi khong gui duoc`() {
        coEvery { getOne("e1") } returns AppResult.Success(issued)
        val v = vm()
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceOpen)
        assertTrue(v.uiState.value.replaceEnabled) // blank buyer keeps the POS buyer

        v.onEvent(TaxEinvoiceUiEvent.OnReplaceNameChanged("Cong ty A"))
        assertTrue(v.uiState.value.buyerIncomplete && !v.uiState.value.replaceEnabled)
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceTaxCodeChanged("12345"))
        assertTrue(v.uiState.value.buyerTaxCodeInvalid && !v.uiState.value.replaceEnabled)
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceTaxCodeChanged("0101234567"))
        assertTrue(v.uiState.value.replaceEnabled)
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceEmailChanged("sai email"))
        assertTrue(v.uiState.value.buyerEmailInvalid && !v.uiState.value.replaceEnabled)
    }

    @Test
    fun `thay the thanh cong gui nguoi mua va mo hoa don moi`() = runTest {
        coEvery { getOne("e1") } returns AppResult.Success(issued)
        val buyer = slot<BuyerParams?>()
        val idSlot = slot<String>()
        coEvery { replace("e1", capture(idSlot), captureNullable(buyer)) } returns
            AppResult.Success(einvoiceDetail(einvoice(id = "e2", kind = EinvoiceKind.REPLACEMENT, originalId = "e1")))
        val v = vm()
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceOpen)
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceTaxCodeChanged("0101234567"))
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceNameChanged("  Cong ty A "))
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceUiEvent.OnReplaceConfirm)
            assertEquals(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_replace_done), awaitItem())
            assertEquals(TaxEinvoiceUiEffect.NavigateToEinvoice("e2"), awaitItem())
        }
        assertEquals("Cong ty A", buyer.captured!!.name)
        assertEquals("0101234567", buyer.captured!!.taxCode)
        assertEquals('7', idSlot.captured[14]) // UUIDv7: the client id is the idempotency key
        assertFalse(v.uiState.value.replaceOpen)
        assertEquals("", v.uiState.value.buyerName)
    }

    @Test
    fun `mat mang thi giu ma yeu cau, bam lai gui cung ma`() = runTest {
        coEvery { getOne("e1") } returns AppResult.Success(issued)
        val ids = mutableListOf<String>()
        coEvery { replace("e1", capture(ids), any()) } returns AppResult.Failure(AppError.Network())
        val v = vm()
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceOpen)
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceConfirm)
        assertEquals(ReplaceError.Network, v.uiState.value.replaceError)
        assertTrue(v.uiState.value.replaceOpen && !v.uiState.value.isReplacing)
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceConfirm)
        assertEquals(2, ids.size)
        assertEquals(ids[0], ids[1])
    }

    @Test
    fun `EINVOICE_REPLACE_NOT_ALLOWED dong bang, bao va tai lai chi tiet`() = runTest {
        coEvery { getOne("e1") } returns AppResult.Success(issued)
        coEvery { replace("e1", any(), any()) } returns AppResult.Failure(apiError("EINVOICE_REPLACE_NOT_ALLOWED", 409))
        val v = vm()
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceOpen)
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceUiEvent.OnReplaceConfirm)
            assertEquals(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_replace_err_not_allowed), awaitItem())
        }
        assertFalse(v.uiState.value.replaceOpen)
        coVerify(exactly = 2) { getOne("e1") }
    }

    @Test
    fun `DUPLICATE_REQUEST sinh ma moi cho lan sau`() = runTest {
        coEvery { getOne("e1") } returns AppResult.Success(issued)
        coEvery { replace("e1", any(), any()) } returns AppResult.Failure(apiError("DUPLICATE_REQUEST", 409))
        val v = vm()
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceOpen)
        val first = v.uiState.value.replaceId
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceConfirm)
        assertEquals(ReplaceError.Duplicate, v.uiState.value.replaceError)
        assertTrue(v.uiState.value.replaceId != first)
    }

    @Test
    fun `the info adjustment card shows only for an issued original with tax manage`() {
        coEvery { getOne("e1") } returns AppResult.Success(issued)
        assertTrue(vm().uiState.value.showAdjustInfo)
        assertFalse(vm(taxChecker(view = true)).uiState.value.showAdjustInfo)
        coEvery { getOne("e1") } returns AppResult.Success(
            einvoiceDetail(einvoice(status = EinvoiceDocStatus.ISSUED, kind = EinvoiceKind.REPLACEMENT, originalId = "o1"))
        )
        assertFalse(vm().uiState.value.showAdjustInfo) // SePay does not adjust a replacement
        coEvery { getOne("e1") } returns AppResult.Success(einvoiceDetail(einvoice(status = EinvoiceDocStatus.CANCELLED)))
        assertFalse(vm().uiState.value.showAdjustInfo)
    }

    @Test
    fun `the info adjustment needs the whole buyer and a note`() {
        coEvery { getOne("e1") } returns AppResult.Success(issued)
        val v = vm()
        v.onEvent(TaxEinvoiceUiEvent.OnAdjustOpen)
        assertEquals(DEFAULT_ADJUST_NOTE, v.uiState.value.adjustNote)
        assertFalse(v.uiState.value.adjustEnabled) // no buyer: unlike a replacement, there is nothing to keep

        v.onEvent(TaxEinvoiceUiEvent.OnReplaceNameChanged("Cong ty A"))
        assertFalse(v.uiState.value.adjustEnabled)
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceTaxCodeChanged("0101234567"))
        assertTrue(v.uiState.value.adjustEnabled)
        v.onEvent(TaxEinvoiceUiEvent.OnAdjustNoteChanged("   "))
        assertFalse(v.uiState.value.adjustEnabled)
    }

    @Test
    fun `info adjustment success sends the buyer and the note with a UUIDv7 and opens the new document`() = runTest {
        coEvery { getOne("e1") } returns AppResult.Success(issued)
        val buyer = slot<BuyerParams>()
        val note = slot<String>()
        val idSlot = slot<String>()
        coEvery { adjust("e1", capture(idSlot), capture(buyer), capture(note)) } returns
            AppResult.Success(einvoiceDetail(einvoice(id = "e3", kind = EinvoiceKind.INFO_ADJUSTMENT, originalId = "e1")))
        val v = vm()
        v.onEvent(TaxEinvoiceUiEvent.OnAdjustOpen)
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceTaxCodeChanged("0101234567"))
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceNameChanged("  Cong ty A "))
        v.onEvent(TaxEinvoiceUiEvent.OnAdjustNoteChanged(" Doi ten "))
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceUiEvent.OnAdjustConfirm)
            assertEquals(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_adjust_done), awaitItem())
            assertEquals(TaxEinvoiceUiEffect.NavigateToEinvoice("e3"), awaitItem())
        }
        assertEquals("Cong ty A", buyer.captured.name)
        assertEquals("Doi ten", note.captured)
        assertEquals('7', idSlot.captured[14])
        assertFalse(v.uiState.value.adjustOpen)
        assertEquals("", v.uiState.value.buyerName)
    }

    @Test
    fun `a lost connection keeps the info adjustment id so the retry sends the same one`() = runTest {
        coEvery { getOne("e1") } returns AppResult.Success(issued)
        val ids = mutableListOf<String>()
        coEvery { adjust("e1", capture(ids), any(), any()) } returns AppResult.Failure(AppError.Network())
        val v = vm()
        v.onEvent(TaxEinvoiceUiEvent.OnAdjustOpen)
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceTaxCodeChanged("0101234567"))
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceNameChanged("Cong ty A"))
        v.onEvent(TaxEinvoiceUiEvent.OnAdjustConfirm)
        assertEquals(ReplaceError.Network, v.uiState.value.adjustError)
        assertTrue(v.uiState.value.adjustOpen && !v.uiState.value.isAdjusting)
        v.onEvent(TaxEinvoiceUiEvent.OnAdjustConfirm)
        assertEquals(2, ids.size)
        assertEquals(ids[0], ids[1])
    }

    @Test
    fun `EINVOICE_ADJUST_NOT_ALLOWED closes the sheet, says why and reloads the document`() = runTest {
        coEvery { getOne("e1") } returns AppResult.Success(issued)
        coEvery { adjust("e1", any(), any(), any()) } returns AppResult.Failure(apiError("EINVOICE_ADJUST_NOT_ALLOWED", 409))
        val v = vm()
        v.onEvent(TaxEinvoiceUiEvent.OnAdjustOpen)
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceTaxCodeChanged("0101234567"))
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceNameChanged("Cong ty A"))
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceUiEvent.OnAdjustConfirm)
            assertEquals(TaxEinvoiceUiEffect.ShowMessage(R.string.m11_einv_adjust_err_not_allowed), awaitItem())
        }
        assertFalse(v.uiState.value.adjustOpen)
        coVerify(exactly = 2) { getOne("e1") }
    }

    @Test
    fun `the buyer of the document is filled into the form when it opens`() {
        val buyer = BuyerParams("company", "CONG TY A", "0101234567", "1 Le Loi", "a@x.vn", "Nguyen Van B", "0901234567")
        coEvery { getOne("e1") } returns AppResult.Success(einvoiceDetail(issued.einvoice, buyer = buyer))
        val v = vm()
        v.onEvent(TaxEinvoiceUiEvent.OnAdjustOpen)

        val s = v.uiState.value
        assertEquals("CONG TY A", s.buyerName)
        assertEquals("Nguyen Van B", s.buyerContactName)
        assertEquals("0101234567", s.buyerTaxCode)
        assertEquals("0901234567", s.buyerPhone)
        assertTrue(s.buyerIsCompany && s.adjustEnabled) // already complete: only the wrong box needs typing

        v.onEvent(TaxEinvoiceUiEvent.OnReplaceNameChanged("CONG TY DUNG"))
        v.onEvent(TaxEinvoiceUiEvent.OnAdjustDismiss)
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceOpen)
        assertEquals("CONG TY DUNG", v.uiState.value.buyerName) // a reopened form keeps what was typed
    }

    @Test
    fun `a retail sale leaves the form empty`() {
        coEvery { getOne("e1") } returns AppResult.Success(issued)
        val v = vm()
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceOpen)

        assertTrue(v.uiState.value.buyerBlank && v.uiState.value.replaceBuyer() == null)
    }

    @Test
    fun `a personal buyer needs only a name and sends no contact name`() = runTest {
        coEvery { getOne("e1") } returns AppResult.Success(issued)
        val buyer = slot<BuyerParams>()
        coEvery { adjust("e1", any(), capture(buyer), any()) } returns
            AppResult.Success(einvoiceDetail(einvoice(id = "e3", kind = EinvoiceKind.INFO_ADJUSTMENT, originalId = "e1")))
        val v = vm()
        v.onEvent(TaxEinvoiceUiEvent.OnAdjustOpen)
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceContactNameChanged("Se bi bo qua"))
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceTypeChanged(BUYER_PERSONAL))
        assertFalse(v.uiState.value.adjustEnabled) // no name yet
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceNameChanged("Nguyen Van A"))
        v.onEvent(TaxEinvoiceUiEvent.OnReplacePhoneChanged("0901234567"))
        assertTrue(v.uiState.value.adjustEnabled)
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceTaxCodeChanged("123"))
        assertTrue(v.uiState.value.buyerTaxCodeInvalid && !v.uiState.value.adjustEnabled) // optional, but must be right
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceTaxCodeChanged(""))

        v.uiEffect.test {
            v.onEvent(TaxEinvoiceUiEvent.OnAdjustConfirm)
            awaitItem(); awaitItem()
        }
        assertEquals("personal", buyer.captured.type)
        assertEquals("Nguyen Van A", buyer.captured.name)
        assertEquals(null, buyer.captured.taxCode)
        assertEquals(null, buyer.captured.contactName)
        assertEquals("0901234567", buyer.captured.phone)
    }

    @Test
    fun `a bad phone number blocks the form`() {
        coEvery { getOne("e1") } returns AppResult.Success(issued)
        val v = vm()
        v.onEvent(TaxEinvoiceUiEvent.OnReplaceOpen)
        v.onEvent(TaxEinvoiceUiEvent.OnReplacePhoneChanged("abc"))
        assertTrue(v.uiState.value.buyerPhoneInvalid)
        assertFalse(v.uiState.value.replaceEnabled)
        v.onEvent(TaxEinvoiceUiEvent.OnReplacePhoneChanged("+84901234567"))
        assertFalse(v.uiState.value.buyerPhoneInvalid)
    }
}

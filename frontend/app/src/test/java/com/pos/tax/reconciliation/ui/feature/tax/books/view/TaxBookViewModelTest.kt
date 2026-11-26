package com.pos.tax.reconciliation.ui.feature.tax.books.view

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.share.TaxExportSharer
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.Book
import com.pos.tax.reconciliation.domain.model.tax.BookCell
import com.pos.tax.reconciliation.domain.model.tax.BookColumn
import com.pos.tax.reconciliation.domain.model.tax.BookColumnKind
import com.pos.tax.reconciliation.domain.model.tax.BookRow
import com.pos.tax.reconciliation.domain.model.tax.BookRowType
import com.pos.tax.reconciliation.domain.model.tax.BookStore
import com.pos.tax.reconciliation.domain.model.tax.ExportedTaxFile
import com.pos.tax.reconciliation.domain.model.tax.SharedTaxFile
import com.pos.tax.reconciliation.domain.usecase.tax.ExportBookUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetBookUseCase
import com.pos.tax.reconciliation.ui.feature.cashbook.apiError
import com.pos.tax.reconciliation.ui.feature.cashbook.fakeClock
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError
import com.pos.tax.reconciliation.ui.feature.tax.books.list.ARG_BOOK_CODE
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** M11-B2: read a book for a period, four states, 403, 429 cooldown, one export at a time. */
@OptIn(ExperimentalCoroutinesApi::class)
class TaxBookViewModelTest {

    private val getBook = mockk<GetBookUseCase>()
    private val exportBook = mockk<ExportBookUseCase>()
    private val sharer = mockk<TaxExportSharer>()

    // fakeClock: 28/10/2026 10:00 Vietnam time, so the current quarter is 01/10 to 28/10.
    private val today = VnDate(2026, 10, 28)
    private val q4 = VnDate(2026, 10, 1) to today

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getBook(any(), any(), any(), any()) } returns AppResult.Success(book())
        coEvery { exportBook(any(), any(), any()) } returns AppResult.Success(ExportedTaxFile("s1a.xlsx", byteArrayOf(1)))
        coEvery { sharer.save(any()) } returns SharedTaxFile("content://x/s1a.xlsx", "application/xlsx")
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun book(withData: Boolean = true, truncated: Boolean = false) = Book(
        code = "S1A", title = "S1a", formRef = "S1a-HKD", assumedLayout = false, periodFrom = null, periodTo = null,
        store = BookStore("Cua hang", null, null, null),
        columns = listOf(
            BookColumn("date", "Ngay", "A", BookColumnKind.TEXT, false),
            BookColumn("amount", "So tien", "1", BookColumnKind.MONEY, false)
        ),
        rows = buildList {
            if (withData) add(BookRow(BookRowType.DATA, mapOf("date" to BookCell.Text("2026-10-03"), "amount" to BookCell.Money(100))))
            add(BookRow(BookRowType.TOTAL, mapOf("amount" to BookCell.Money(if (withData) 100 else 0))))
        },
        notes = emptyList(), truncated = truncated
    )

    private fun handle() = SavedStateHandle(mapOf(ARG_BOOK_CODE to "S1A"))

    private fun vm(checker: PermissionChecker = taxChecker(view = true), handle: SavedStateHandle = handle()) =
        TaxBookViewModel(handle, checker, fakeClock(), getBook, exportBook, sharer)

    private fun started(checker: PermissionChecker = taxChecker(view = true), handle: SavedStateHandle = handle()) =
        vm(checker, handle).also { it.onEvent(TaxBookUiEvent.OnScreenResumed) }

    // ---- load ----

    @Test
    fun `khong co co thue thi khong goi API`() {
        val v = started(taxChecker())
        assertTrue(v.uiState.value.noPermission)
        coVerify(exactly = 0) { getBook(any(), any(), any(), any()) }
    }

    @Test
    fun `mac dinh quy hien tai va tai sach voi limit`() {
        val v = started()
        assertEquals(q4.first, v.uiState.value.from)
        assertEquals(q4.second, v.uiState.value.to)
        assertEquals(BookQuickRange.Quarter, v.uiState.value.selectedQuick)
        coVerify(exactly = 1) { getBook("S1A", q4.first, q4.second, BOOK_ROW_LIMIT) }
        assertNotNull(v.uiState.value.book)
        assertFalse(v.uiState.value.isLoading)
        assertEquals(q4.first, v.uiState.value.appliedFrom)
    }

    @Test
    fun `khong goi API khi chua bat dau, chi goi mot lan khi resume lai`() {
        val v = vm()
        coVerify(exactly = 0) { getBook(any(), any(), any(), any()) }
        v.onEvent(TaxBookUiEvent.OnScreenResumed)
        v.onEvent(TaxBookUiEvent.OnScreenResumed)
        coVerify(exactly = 1) { getBook(any(), any(), any(), any()) }
    }

    @Test
    fun `ky da chon song qua xoay man hinh`() {
        val h = handle()
        started(handle = h).onEvent(TaxBookUiEvent.OnQuickRange(BookQuickRange.Year))
        val again = vm(handle = h)
        assertEquals(VnDate(2026, 1, 1), again.uiState.value.from)
        assertEquals(today, again.uiState.value.to)
    }

    @Test
    fun `chip nhanh dat dung ngay va tai lai`() {
        val v = started()
        v.onEvent(TaxBookUiEvent.OnQuickRange(BookQuickRange.PreviousQuarter))
        assertEquals(VnDate(2026, 7, 1), v.uiState.value.from)
        assertEquals(VnDate(2026, 9, 30), v.uiState.value.to)
        coVerify { getBook("S1A", VnDate(2026, 7, 1), VnDate(2026, 9, 30), any()) }
        v.onEvent(TaxBookUiEvent.OnQuickRange(BookQuickRange.Year))
        coVerify { getBook("S1A", VnDate(2026, 1, 1), today, any()) }
        assertEquals(BookQuickRange.Year, v.uiState.value.selectedQuick)
    }

    @Test
    fun `chon lai cung ky khong goi API them`() {
        val v = started()
        v.onEvent(TaxBookUiEvent.OnQuickRange(BookQuickRange.Quarter))
        coVerify(exactly = 1) { getBook(any(), any(), any(), any()) }
    }

    @Test
    fun `ky vuot 366 ngay hoac tuong lai bao loi duoi o va khong goi API`() {
        val v = started()
        v.onEvent(TaxBookUiEvent.OnFromPicked(VnDate(2025, 10, 28)))   // 2025-10-28..2026-10-28 is 366 inclusive days
        assertNull(v.uiState.value.rangeError)
        coVerify(exactly = 2) { getBook(any(), any(), any(), any()) }
        v.onEvent(TaxBookUiEvent.OnFromPicked(VnDate(2025, 10, 27)))   // 367 days
        assertEquals(BookRangeError.TooLong, v.uiState.value.rangeError)
        coVerify(exactly = 2) { getBook(any(), any(), any(), any()) }
        v.onEvent(TaxBookUiEvent.OnToPicked(today.plusDays(1)))
        assertEquals(BookRangeError.Future, v.uiState.value.rangeError)
        coVerify(exactly = 2) { getBook(any(), any(), any(), any()) }
        assertFalse(v.uiState.value.exportEnabled)
    }

    @Test
    fun `tu ngay vuot den ngay keo den ngay theo va bao bang toast`() = runTest {
        val v = started()
        v.uiEffect.test {
            v.onEvent(TaxBookUiEvent.OnFromPicked(VnDate(2026, 10, 10)))
            v.onEvent(TaxBookUiEvent.OnToPicked(VnDate(2026, 10, 12)))
            v.onEvent(TaxBookUiEvent.OnFromPicked(VnDate(2026, 10, 20)))
            assertEquals(TaxBookUiEffect.ShowMessage(R.string.m11_book_to_adjusted), awaitItem())
        }
        assertEquals(VnDate(2026, 10, 20), v.uiState.value.from)
        assertEquals(VnDate(2026, 10, 20), v.uiState.value.to)
        // Defensive guard: an end before the start never reaches the state.
        v.onEvent(TaxBookUiEvent.OnToPicked(VnDate(2026, 10, 1)))
        assertEquals(v.uiState.value.from, v.uiState.value.to)
    }

    @Test
    fun `mat mang doi ky khong goi API, co mang lai thi tai ky chua tai`() {
        val v = started()
        v.onEvent(TaxBookUiEvent.OnConnectivityChanged(false))
        v.onEvent(TaxBookUiEvent.OnQuickRange(BookQuickRange.Year))
        coVerify(exactly = 1) { getBook(any(), any(), any(), any()) }
        assertTrue(v.uiState.value.isDirty)
        assertFalse(v.uiState.value.exportEnabled)
        v.onEvent(TaxBookUiEvent.OnConnectivityChanged(true))
        coVerify { getBook("S1A", VnDate(2026, 1, 1), today, any()) }
        assertFalse(v.uiState.value.isDirty)
    }

    @Test
    fun `thong bao co mang luc dau khong gay tai them`() {
        val v = started()
        v.onEvent(TaxBookUiEvent.OnConnectivityChanged(true))
        coVerify(exactly = 1) { getBook(any(), any(), any(), any()) }
    }

    // ---- states ----

    @Test
    fun `dang tai chua co sach thi isLoading, chua co loi`() {
        val gate = CompletableDeferred<AppResult<Book>>()
        coEvery { getBook(any(), any(), any(), any()) } coAnswers { gate.await() }
        val v = started()
        assertTrue(v.uiState.value.isLoading)
        assertNull(v.uiState.value.book)
        assertNull(v.uiState.value.loadError)
        gate.complete(AppResult.Success(book()))
        assertFalse(v.uiState.value.isLoading)
    }

    @Test
    fun `rong khi chi co TOTAL, van cho xuat`() {
        coEvery { getBook(any(), any(), any(), any()) } returns AppResult.Success(book(withData = false))
        val v = started()
        assertTrue(v.uiState.value.isEmptyBook)
        assertTrue(v.uiState.value.exportEnabled)
    }

    @Test
    fun `loi mang lan dau co loadError, thu lai tai duoc`() {
        coEvery { getBook(any(), any(), any(), any()) } returns AppResult.Failure(AppError.Network())
        val v = started()
        assertEquals(TaxLoadError.Network, v.uiState.value.loadError)
        assertNull(v.uiState.value.book)
        coEvery { getBook(any(), any(), any(), any()) } returns AppResult.Success(book())
        v.onEvent(TaxBookUiEvent.OnRetry)
        assertNull(v.uiState.value.loadError)
        assertNotNull(v.uiState.value.book)
    }

    @Test
    fun `loi 500 lan dau la loi chung`() {
        coEvery { getBook(any(), any(), any(), any()) } returns AppResult.Failure(apiError("INTERNAL", 500))
        assertEquals(TaxLoadError.Generic, started().uiState.value.loadError)
    }

    @Test
    fun `doi ky that bai bo bang cu va hien loi co thu lai giu ky dang chon`() {
        val v = started()
        coEvery { getBook(any(), any(), any(), any()) } returns AppResult.Failure(AppError.Network())
        v.onEvent(TaxBookUiEvent.OnQuickRange(BookQuickRange.Year))
        assertNull(v.uiState.value.book)
        assertEquals(TaxLoadError.Network, v.uiState.value.loadError)
        assertEquals(VnDate(2026, 1, 1), v.uiState.value.from)
    }

    @Test
    fun `lam moi cung ky that bai giu bang va bao bang toast`() = runTest {
        val v = started()
        coEvery { getBook(any(), any(), any(), any()) } returns AppResult.Failure(AppError.Network())
        v.uiEffect.test {
            v.onEvent(TaxBookUiEvent.OnRetry)
            assertTrue(awaitItem() is TaxBookUiEffect.ShowMessage)
        }
        assertNotNull(v.uiState.value.book)
        assertNull(v.uiState.value.loadError)
    }

    @Test
    fun `403 PERMISSION_DENIED hien man Forbidden va khong co nut xuat`() {
        coEvery { getBook(any(), any(), any(), any()) } returns AppResult.Failure(apiError("PERMISSION_DENIED", 403, mapOf("book" to "S1A")))
        val v = started()
        assertTrue(v.uiState.value.forbidden)
        assertNull(v.uiState.value.book)
        assertFalse(v.uiState.value.exportEnabled)
    }

    @Test
    fun `VALIDATION_FAILED tren to hien loi duoi o va khong xoa sach`() {
        val v = started()
        val details = mapOf("fields" to listOf(mapOf("field" to "query.to", "message" to "x")))
        coEvery { getBook(any(), any(), any(), any()) } returns AppResult.Failure(apiError("VALIDATION_FAILED", 400, details))
        v.onEvent(TaxBookUiEvent.OnRetry)
        assertEquals(BookRangeError.Server, v.uiState.value.rangeError)
        assertNotNull(v.uiState.value.book)
        coEvery { getBook(any(), any(), any(), any()) } returns AppResult.Success(book())
        v.onEvent(TaxBookUiEvent.OnQuickRange(BookQuickRange.Year))
        assertNull(v.uiState.value.rangeError)
    }

    @Test
    fun `cua hang gap mo bang OnToggleStore`() {
        val v = started()
        assertFalse(v.uiState.value.storeOpen)
        v.onEvent(TaxBookUiEvent.OnToggleStore)
        assertTrue(v.uiState.value.storeOpen)
    }

    // ---- export ----

    @Test
    fun `xuat thanh cong luu tep qua sharer roi mo bang chia se, dung ky dang xem`() = runTest {
        val v = started()
        v.onEvent(TaxBookUiEvent.OnQuickRange(BookQuickRange.PreviousQuarter))
        v.uiEffect.test {
            v.onEvent(TaxBookUiEvent.OnExport)
            assertEquals(TaxBookUiEffect.ShareFile(SharedTaxFile("content://x/s1a.xlsx", "application/xlsx")), awaitItem())
        }
        coVerify(exactly = 1) { exportBook("S1A", VnDate(2026, 7, 1), VnDate(2026, 9, 30)) }
        assertFalse(v.uiState.value.isExporting)
    }

    @Test
    fun `bam xuat hai lan khi dang xuat chi gui mot yeu cau`() {
        val gate = CompletableDeferred<AppResult<ExportedTaxFile>>()
        coEvery { exportBook(any(), any(), any()) } coAnswers { gate.await() }
        val v = started()
        v.onEvent(TaxBookUiEvent.OnExport)
        assertTrue(v.uiState.value.isExporting)
        v.onEvent(TaxBookUiEvent.OnExport)
        coVerify(exactly = 1) { exportBook(any(), any(), any()) }
        gate.complete(AppResult.Success(ExportedTaxFile("a.xlsx", byteArrayOf(1))))
        assertFalse(v.uiState.value.isExporting)
    }

    @Test
    fun `xuat duoc khi thue bao het han, khong xuat khi mat mang hoac chua co sach`() {
        val expired = started(taxChecker(view = true, readOnly = true))
        expired.onEvent(TaxBookUiEvent.OnExport)
        coVerify(exactly = 1) { exportBook(any(), any(), any()) }

        val offline = started()
        offline.onEvent(TaxBookUiEvent.OnConnectivityChanged(false))
        offline.onEvent(TaxBookUiEvent.OnExport)
        coVerify(exactly = 1) { exportBook(any(), any(), any()) }

        coEvery { getBook(any(), any(), any(), any()) } returns AppResult.Failure(AppError.Network())
        started().onEvent(TaxBookUiEvent.OnExport)
        coVerify(exactly = 1) { exportBook(any(), any(), any()) }
    }

    @Test
    fun `429 hien toast, khoa nut 3 giay, khong tu thu lai`() = runTest {
        coEvery { exportBook(any(), any(), any()) } returns AppResult.Failure(apiError("RATE_LIMITED", 429))
        val v = started()
        v.uiEffect.test {
            v.onEvent(TaxBookUiEvent.OnExport)
            assertEquals(TaxBookUiEffect.ShowMessage(R.string.m11_book_err_rate), awaitItem())
        }
        assertTrue(v.uiState.value.exportCoolingDown)
        assertFalse(v.uiState.value.exportEnabled)
        v.onEvent(TaxBookUiEvent.OnExport)
        coVerify(exactly = 1) { exportBook(any(), any(), any()) }
        advanceTimeBy(BOOK_EXPORT_COOLDOWN_MS - 100)
        assertTrue(v.uiState.value.exportCoolingDown)
        advanceTimeBy(200)
        assertFalse(v.uiState.value.exportCoolingDown)
        assertTrue(v.uiState.value.exportEnabled)
        coVerify(exactly = 1) { exportBook(any(), any(), any()) }
    }

    @Test
    fun `loi xuat khac, mat mang, 500, 403 chuyen sang Forbidden`() = runTest {
        suspend fun case(error: AppError, expected: Int): TaxBookViewModel {
            coEvery { exportBook(any(), any(), any()) } returns AppResult.Failure(error)
            val v = started()
            v.uiEffect.test {
                v.onEvent(TaxBookUiEvent.OnExport)
                assertEquals(TaxBookUiEffect.ShowMessage(expected), awaitItem())
            }
            assertFalse(v.uiState.value.isExporting)
            return v
        }
        case(AppError.Network(), R.string.m11_book_err_network)
        case(apiError("INTERNAL", 500), R.string.m11_book_err_server)
        assertTrue(case(apiError("PERMISSION_DENIED", 403), R.string.m11_book_err_permission_export).uiState.value.forbidden)
    }

    @Test
    fun `ghi tep that bai bao loi may chu, khong mo bang chia se`() = runTest {
        coEvery { sharer.save(any()) } throws java.io.IOException("disk")
        val v = started()
        v.uiEffect.test {
            v.onEvent(TaxBookUiEvent.OnExport)
            assertEquals(TaxBookUiEffect.ShowMessage(R.string.m11_book_err_server), awaitItem())
        }
        assertFalse(v.uiState.value.isExporting)
    }
}

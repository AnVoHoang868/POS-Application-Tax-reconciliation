package com.pos.tax.reconciliation.ui.feature.tax.einvoice.missing

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.MissingReason
import com.pos.tax.reconciliation.domain.usecase.tax.GetMissingEinvoicesUseCase
import com.pos.tax.reconciliation.ui.feature.cashbook.apiError
import com.pos.tax.reconciliation.ui.feature.cashbook.fakeClock
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.missingItem
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.missingReport
import com.pos.tax.reconciliation.ui.feature.tax.taxChecker
import io.mockk.coEvery
import io.mockk.coVerify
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** M11-E3: hóa đơn bán thiếu hóa đơn điện tử: khoảng ngày (366 ngày, không tương lai), bốn trạng thái, hàng chạm được. */
@OptIn(ExperimentalCoroutinesApi::class)
class TaxEinvoiceMissingViewModelTest {

    private val getMissing = mockk<GetMissingEinvoicesUseCase>()
    // fakeClock: 28/10/2026 10:00 giờ Việt Nam.
    private val today = VnDate(2026, 10, 28)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getMissing(any(), any()) } returns AppResult.Success(missingReport())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(checker: PermissionChecker = taxChecker(view = true), handle: SavedStateHandle = SavedStateHandle()) =
        TaxEinvoiceMissingViewModel(handle, checker, fakeClock(), getMissing)

    private fun started(checker: PermissionChecker = taxChecker(view = true), handle: SavedStateHandle = SavedStateHandle()) =
        vm(checker, handle).also { it.onEvent(TaxEinvoiceMissingUiEvent.OnScreenResumed) }

    @Test
    fun `khong co co thue thi khong goi API`() {
        val v = started(taxChecker())
        assertTrue(v.uiState.value.noPermission)
        coVerify(exactly = 0) { getMissing(any(), any()) }
    }

    @Test
    fun `mac dinh 01 01 den hom nay va goi API voi khoang do`() {
        val v = started()
        assertEquals(VnDate(2026, 1, 1), v.uiState.value.from)
        assertEquals(today, v.uiState.value.to)
        coVerify { getMissing(VnDate(2026, 1, 1), today) }
        assertEquals(VnDate(2026, 1, 1), v.uiState.value.appliedFrom)
        assertFalse(v.uiState.value.periodOpen)
    }

    @Test
    fun `khoang nam cu tu route`() {
        started(handle = SavedStateHandle(mapOf("year" to 2025)))
        coVerify { getMissing(VnDate(2025, 1, 1), VnDate(2025, 12, 31)) }
    }

    @Test
    fun `khoang tren 366 ngay bi chan ngay duoi o va khong goi API`() {
        val v = started()
        v.onEvent(TaxEinvoiceMissingUiEvent.OnFromPicked(VnDate(2025, 10, 26)))
        assertEquals(RangeError.TooLong, v.uiState.value.rangeError)
        assertFalse(v.uiState.value.applyEnabled)
        v.onEvent(TaxEinvoiceMissingUiEvent.OnApply)
        coVerify(exactly = 1) { getMissing(any(), any()) }
        v.onEvent(TaxEinvoiceMissingUiEvent.OnFromPicked(VnDate(2025, 10, 28)))
        assertNull(v.uiState.value.rangeError)
        assertTrue(v.uiState.value.applyEnabled)
    }

    @Test
    fun `367 ngay chan, 366 ngay duoc theo may chu`() {
        val v = started()
        v.onEvent(TaxEinvoiceMissingUiEvent.OnFromPicked(today.plusDays(-366)))
        assertNull(v.uiState.value.rangeError)
        v.onEvent(TaxEinvoiceMissingUiEvent.OnFromPicked(today.plusDays(-367)))
        assertEquals(RangeError.TooLong, v.uiState.value.rangeError)
    }

    @Test
    fun `ngay tuong lai bi chan`() {
        val v = started()
        v.onEvent(TaxEinvoiceMissingUiEvent.OnToPicked(today.plusDays(1)))
        assertEquals(RangeError.Future, v.uiState.value.rangeError)
        assertFalse(v.uiState.value.applyEnabled)
    }

    @Test
    fun `ngay bat dau vuot ngay ket thuc keo ngay ket thuc theo, khong dao nguoc`() {
        val v = started()
        v.onEvent(TaxEinvoiceMissingUiEvent.OnToPicked(VnDate(2026, 3, 1)))
        v.onEvent(TaxEinvoiceMissingUiEvent.OnFromPicked(VnDate(2026, 5, 1)))
        assertEquals(VnDate(2026, 5, 1), v.uiState.value.to)
    }

    @Test
    fun `ap dung mo khi co thay doi, co mang va khoang hop le`() {
        val v = started()
        assertFalse(v.uiState.value.applyEnabled)
        v.onEvent(TaxEinvoiceMissingUiEvent.OnFromPicked(VnDate(2026, 6, 1)))
        assertTrue(v.uiState.value.applyEnabled)
        v.onEvent(TaxEinvoiceMissingUiEvent.OnConnectivityChanged(false))
        assertFalse(v.uiState.value.applyEnabled)
        v.onEvent(TaxEinvoiceMissingUiEvent.OnConnectivityChanged(true))
        v.onEvent(TaxEinvoiceMissingUiEvent.OnApply)
        coVerify { getMissing(VnDate(2026, 6, 1), today) }
        assertFalse(v.uiState.value.isDirty)
    }

    @Test
    fun `chip nhanh dat ngay va ap dung ngay`() {
        val v = started()
        v.onEvent(TaxEinvoiceMissingUiEvent.OnQuickRange(QuickRange.Quarter))
        coVerify { getMissing(VnDate(2026, 10, 1), today) }
        v.onEvent(TaxEinvoiceMissingUiEvent.OnQuickRange(QuickRange.Last30Days))
        coVerify { getMissing(VnDate(2026, 9, 29), today) }
    }

    @Test
    fun `rong la count 0, hien trang thai xanh`() {
        coEvery { getMissing(any(), any()) } returns AppResult.Success(missingReport(emptyList(), count = 0))
        val s = started().uiState.value
        assertTrue(s.isEmptyReport)
        assertEquals(0, s.count)
    }

    @Test
    fun `bi cat thi co co truncated va count la so da tai`() {
        coEvery { getMissing(any(), any()) } returns AppResult.Success(missingReport(listOf(missingItem("1"), missingItem("2")), truncated = true))
        val s = started().uiState.value
        assertTrue(s.report!!.truncated)
        assertEquals(2, s.count)
    }

    @Test
    fun `loi mang o lan dau la khoi loi, thu lai thanh cong`() {
        coEvery { getMissing(any(), any()) } returns AppResult.Failure(AppError.Network())
        val v = started()
        assertEquals(TaxLoadError.Network, v.uiState.value.loadError)
        assertNull(v.uiState.value.report)
        coEvery { getMissing(any(), any()) } returns AppResult.Success(missingReport())
        v.onEvent(TaxEinvoiceMissingUiEvent.OnRetry)
        assertNull(v.uiState.value.loadError)
        assertTrue(v.uiState.value.report != null)
    }

    @Test
    fun `lam moi loi giu du lieu cu`() {
        val v = started()
        coEvery { getMissing(any(), any()) } returns AppResult.Failure(apiError("INTERNAL", 500))
        v.onEvent(TaxEinvoiceMissingUiEvent.OnRefresh)
        assertTrue(v.uiState.value.report != null)
        assertNull(v.uiState.value.loadError)
        assertFalse(v.uiState.value.isRefreshing)
    }

    @Test
    fun `VALIDATION_FAILED o truong to hien loi duoi o den ngay, mo the chon ky`() {
        val details = mapOf<String, Any?>("fields" to listOf(mapOf("field" to "query.to", "message" to "x")))
        coEvery { getMissing(any(), any()) } returns AppResult.Failure(apiError("VALIDATION_FAILED", 400, details))
        val v = started()
        assertEquals(RangeError.Server, v.uiState.value.rangeError)
        assertNull(v.uiState.value.loadError)
        assertTrue(v.uiState.value.periodOpen)
        // đổi ngày thì lỗi máy chủ biến mất
        v.onEvent(TaxEinvoiceMissingUiEvent.OnFromPicked(VnDate(2026, 2, 1)))
        assertNull(v.uiState.value.rangeError)
    }

    @Test
    fun `chi hang co einvoice_id moi mo duoc chi tiet`() = runTest {
        val open = missingItem("a", MissingReason.FAILED, einvoiceId = "e9")
        val closed = missingItem("b", MissingReason.NO_EINVOICE)
        coEvery { getMissing(any(), any()) } returns AppResult.Success(missingReport(listOf(open, closed)))
        val v = started()
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceMissingUiEvent.OnOpenItem(closed))
            v.onEvent(TaxEinvoiceMissingUiEvent.OnOpenItem(open))
            assertEquals(TaxEinvoiceMissingUiEffect.NavigateToEinvoice("e9"), awaitItem())
            expectNoEvents()
        }
        assertFalse(closed.canOpen)
    }

    @Test
    fun `xoay man hinh giu khoang ngay da chon`() {
        val handle = SavedStateHandle()
        val v = started(handle = handle)
        v.onEvent(TaxEinvoiceMissingUiEvent.OnFromPicked(VnDate(2026, 4, 1)))
        v.onEvent(TaxEinvoiceMissingUiEvent.OnToPicked(VnDate(2026, 6, 30)))
        val again = vm(handle = handle)
        assertEquals(VnDate(2026, 4, 1), again.uiState.value.from)
        assertEquals(VnDate(2026, 6, 30), again.uiState.value.to)
    }
}

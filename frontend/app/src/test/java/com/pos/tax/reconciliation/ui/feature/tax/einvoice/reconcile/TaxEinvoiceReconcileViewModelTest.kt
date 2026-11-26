package com.pos.tax.reconciliation.ui.feature.tax.einvoice.reconcile

import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.tax.MismatchItem
import com.pos.tax.reconciliation.domain.model.tax.MismatchReason
import com.pos.tax.reconciliation.domain.model.tax.ReconciliationReport
import com.pos.tax.reconciliation.domain.usecase.tax.GetEinvoiceReconciliationUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetEinvoiceRegistrationUseCase
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.registration
import com.pos.tax.reconciliation.ui.feature.cashbook.fakeClock
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError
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

/** M11 SePay: đối chiếu theo quý (kỳ mặc định, chọn kỳ, bốn trạng thái, tổng chưa biết khi danh sách bị cắt). */
@OptIn(ExperimentalCoroutinesApi::class)
class TaxEinvoiceReconcileViewModelTest {

    private val getRecon = mockk<GetEinvoiceReconciliationUseCase>()
    private val getReg = mockk<GetEinvoiceRegistrationUseCase>()

    private fun report(items: List<MismatchItem> = emptyList(), truncated: Boolean = false) = ReconciliationReport(
        taxYear = 2026, quarter = 4, posRevenue = 1_000_000,
        einvoiceTotal = if (truncated) null else 900_000, difference = if (truncated) null else 100_000,
        truncated = truncated, itemCount = items.size, items = items
    )

    private val late = MismatchItem(MismatchReason.LATE_ISSUED, "LATE_ISSUED", "i1", "HD-1", "ref", 500_000, 500_000)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getRecon(any(), any()) } returns AppResult.Success(report())
        coEvery { getReg() } returns AppResult.Success(registration().copy(providerCode = "SEPAY"))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** Giờ giả là một ngày cuối tháng 11/2026 theo giờ Việt Nam nên kỳ mặc định là quý 4/2026. */
    private fun vm(manage: Boolean = false, view: Boolean = true) =
        TaxEinvoiceReconcileViewModel(taxChecker(view = view, manage = manage), fakeClock(), getRecon, getReg)

    @Test
    fun `khong co quyen xem thi khong goi API`() {
        val v = vm(view = false)
        assertTrue(v.uiState.value.noPermission)
        coVerify(exactly = 0) { getRecon(any(), any()) }
    }

    @Test
    fun `ky mac dinh la quy hien tai va tai ngay`() {
        val v = vm()
        val s = v.uiState.value
        assertTrue(s.year >= 2026)
        assertTrue(s.quarter in 1..4)
        assertFalse(s.isLoading)
        assertEquals(100_000L, s.report!!.difference)
        coVerify(exactly = 1) { getRecon(s.year, s.quarter) }
    }

    @Test
    fun `chon quy khac thi tai lai dung ky, chon lai ky dang xem thi khong goi them`() {
        val v = vm()
        val year = v.uiState.value.year
        val other = if (v.uiState.value.quarter == 1) 2 else 1
        v.onEvent(TaxEinvoiceReconcileUiEvent.OnSelectQuarter(other))
        coVerify(exactly = 1) { getRecon(year, other) }
        v.onEvent(TaxEinvoiceReconcileUiEvent.OnSelectQuarter(other))
        coVerify(exactly = 1) { getRecon(year, other) }
        v.onEvent(TaxEinvoiceReconcileUiEvent.OnSelectQuarter(9))
        assertEquals(other, v.uiState.value.quarter)
    }

    @Test
    fun `danh sach bi cat thi tong va chenh lech chua xac dinh`() {
        coEvery { getRecon(any(), any()) } returns AppResult.Success(report(listOf(late), truncated = true))
        val s = vm().uiState.value
        assertTrue(s.totalsUnknown)
        assertNull(s.report!!.einvoiceTotal)
        assertNull(s.report!!.difference)
        assertEquals(MismatchReason.LATE_ISSUED, s.report!!.items.single().reason)
    }

    @Test
    fun `khop hoan toan la rong, khong bi coi la cat`() {
        val s = vm().uiState.value
        assertTrue(s.report!!.items.isEmpty())
        assertFalse(s.totalsUnknown)
    }

    @Test
    fun `loi tai la khoi loi co thu lai`() = runTest {
        coEvery { getRecon(any(), any()) } returns AppResult.Failure(AppError.Network())
        val v = vm()
        assertEquals(TaxLoadError.Network, v.uiState.value.loadError)
        assertNull(v.uiState.value.report)
        coEvery { getRecon(any(), any()) } returns AppResult.Success(report())
        coEvery { getReg() } returns AppResult.Success(registration().copy(providerCode = "SEPAY"))
        v.onEvent(TaxEinvoiceReconcileUiEvent.OnRetryLoad)
        assertNull(v.uiState.value.loadError)
        assertTrue(v.uiState.value.report != null)
        v.uiEffect.test {
            v.onEvent(TaxEinvoiceReconcileUiEvent.OnBack)
            assertEquals(TaxEinvoiceReconcileUiEffect.NavigateBack, awaitItem())
        }
    }

    @Test
    fun `nha cung cap lay tu dang ky, loi dang ky thi de trong va van tai bao cao`() {
        assertEquals("SEPAY", vm().uiState.value.providerCode)
        coEvery { getReg() } returns AppResult.Failure(AppError.Network())
        val s = vm().uiState.value
        assertNull(s.providerCode)
        assertTrue(s.report != null)
    }
}

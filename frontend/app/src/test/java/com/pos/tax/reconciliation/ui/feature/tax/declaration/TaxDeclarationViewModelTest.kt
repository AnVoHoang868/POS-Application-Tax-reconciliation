package com.pos.tax.reconciliation.ui.feature.tax.declaration

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.share.TaxExportSharer
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.DeclarationSpecParams
import com.pos.tax.reconciliation.domain.model.tax.DeclarationStatus
import com.pos.tax.reconciliation.domain.model.tax.DraftResult
import com.pos.tax.reconciliation.domain.model.tax.ExportedTaxFile
import com.pos.tax.reconciliation.domain.model.tax.ManualInputs
import com.pos.tax.reconciliation.domain.model.tax.SharedTaxFile
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import com.pos.tax.reconciliation.domain.model.tax.TaxWarning
import com.pos.tax.reconciliation.domain.model.tax.WarningSeverity
import com.pos.tax.reconciliation.domain.usecase.tax.AmendTaxDeclarationUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.CreateTaxDeclarationUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.ExportTaxDeclarationUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetDeclarationOverpaidUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetNoticeHalvesUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetTaxProfileUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.FinalizeTaxDeclarationUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetTaxDeclarationUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.MarkTaxDeclarationSubmittedUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.PreviewTaxDeclarationUseCase
import com.pos.tax.reconciliation.ui.feature.cashbook.apiError
import com.pos.tax.reconciliation.ui.feature.cashbook.fakeClock
import com.pos.tax.reconciliation.ui.feature.tax.ARG_TAX_DECLARATION_ID
import com.pos.tax.reconciliation.ui.feature.tax.ARG_TAX_NOTICE
import com.pos.tax.reconciliation.ui.feature.tax.ARG_TAX_PREVIEW_NO
import com.pos.tax.reconciliation.ui.feature.tax.ARG_TAX_PREVIEW_TYPE
import com.pos.tax.reconciliation.ui.feature.tax.ARG_TAX_YEAR
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError
import com.pos.tax.reconciliation.ui.feature.tax.declarations.DeclarationNotice
import com.pos.tax.reconciliation.ui.feature.tax.detail
import com.pos.tax.reconciliation.ui.feature.tax.profile
import com.pos.tax.reconciliation.ui.feature.tax.settlement
import com.pos.tax.reconciliation.ui.feature.tax.taxChecker
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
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

/**
 * M11-S4: bốn biến thể, nút chốt theo ngày cuối kỳ, hai ô quyết toán, D1 chốt (mọi lỗi trong hộp), D2 nộp,
 * D3 bổ sung, X1 xuất Excel. Hôm nay trong test là 28/10/2026 (giờ Việt Nam).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TaxDeclarationViewModelTest {

    private val getDecl = mockk<GetTaxDeclarationUseCase>()
    private val preview = mockk<PreviewTaxDeclarationUseCase>()
    private val create = mockk<CreateTaxDeclarationUseCase>()
    private val finalize = mockk<FinalizeTaxDeclarationUseCase>()
    private val amend = mockk<AmendTaxDeclarationUseCase>()
    private val submit = mockk<MarkTaxDeclarationSubmittedUseCase>()
    private val export = mockk<ExportTaxDeclarationUseCase>()
    private val sharer = mockk<TaxExportSharer>()
    private val overpaid = mockk<GetDeclarationOverpaidUseCase>()
    private val getProfile = mockk<GetTaxProfileUseCase>()
    private val noticeHalves = mockk<GetNoticeHalvesUseCase>().also { coEvery { it(any()) } returns AppResult.Success(emptyList()) }

    /** Quý 3/2026 đã kết thúc (30/09) nên chốt được vào ngày 28/10. */
    private val draftQ3 = detail(id = "d1", no = 3, status = DeclarationStatus.DRAFT)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getDecl("d1") } returns AppResult.Success(draftQ3)
        coEvery { overpaid(any()) } returns AppResult.Success(0L)
        coEvery { getProfile(any()) } returns AppResult.Success(profile(location = "00001"))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(
        checker: PermissionChecker = taxChecker(manage = true),
        handle: SavedStateHandle = SavedStateHandle(mapOf(ARG_TAX_DECLARATION_ID to "d1"))
    ) = TaxDeclarationViewModel(handle, checker, fakeClock(), getDecl, preview, create, finalize, amend, submit, export, sharer, overpaid, noticeHalves, getProfile, mockk(relaxed = true))

    private fun TaxDeclarationViewModel.send(event: TaxDeclarationUiEvent) = onEvent(event)

    // ---- Tải, quyền, bốn biến thể ----

    @Test
    fun `khong co co thue thi khong goi API`() {
        val vm = vm(taxChecker())
        assertTrue(vm.uiState.value.noPermission)
        coVerify(exactly = 0) { getDecl(any()) }
        coVerify(exactly = 0) { preview(any(), any()) }
    }

    @Test
    fun `mo theo id tai chi tiet, xem thu goi preview dung mot lan voi ky trong tham so`() {
        val v = vm()
        assertEquals("d1", v.uiState.value.declaration?.id)
        assertTrue(v.uiState.value.isDraft)
        val spec = DeclarationSpecParams(2026, TaxPeriodType.QUARTER, 3)
        coEvery { preview(spec, null) } returns AppResult.Success(detail(id = null, status = null))
        val p = vm(handle = SavedStateHandle(mapOf(ARG_TAX_YEAR to 2026, ARG_TAX_PREVIEW_TYPE to "QUARTER", ARG_TAX_PREVIEW_NO to 3)))
        assertTrue(p.uiState.value.isPreview)
        assertNull(p.uiState.value.declaration?.id)
        coVerify(exactly = 1) { preview(spec, null) }
    }

    @Test
    fun `404 la khong tim thay, loi mang la loi chan co thu lai`() {
        coEvery { getDecl("d1") } returns AppResult.Failure(apiError("NOT_FOUND", 404))
        assertTrue(vm().uiState.value.notFound)
        coEvery { getDecl("d1") } returns AppResult.Failure(AppError.Network())
        val v = vm()
        assertEquals(TaxLoadError.Network, v.uiState.value.loadError)
        coEvery { getDecl("d1") } returns AppResult.Success(draftQ3)
        v.send(TaxDeclarationUiEvent.OnRetry)
        assertNull(v.uiState.value.loadError)
        assertNotNull(v.uiState.value.declaration)
    }

    @Test
    fun `xem thu bi tu choi, khong ap dung va thieu ho so co thong bao rieng`() {
        val handle = { SavedStateHandle(mapOf(ARG_TAX_YEAR to 2026, ARG_TAX_PREVIEW_TYPE to "ANNUAL_NOTICE", ARG_TAX_PREVIEW_NO to 0)) }
        coEvery { preview(any(), any()) } returns AppResult.Failure(apiError("TAX_DECLARATION_NOT_APPLICABLE", 422, mapOf("reason" to "REVENUE_ABOVE_EXEMPT")))
        assertEquals(PreviewError.NotApplicable(R.string.m11_new_err_above_exempt), vm(handle = handle()).uiState.value.previewError)
        coEvery { preview(any(), any()) } returns AppResult.Failure(apiError("TAX_PROFILE_REQUIRED", 422))
        assertEquals(PreviewError.ProfileRequired(2026), vm(handle = handle()).uiState.value.previewError)
    }

    @Test
    fun `thong bao da tao ban nhap chi hien mot lan`() = runTest {
        val handle = SavedStateHandle(mapOf(ARG_TAX_DECLARATION_ID to "d1", ARG_TAX_NOTICE to "created"))
        val v = vm(handle = handle)
        v.uiEffect.test { assertEquals(TaxDeclarationUiEffect.ShowMessage(R.string.m11_new_created), awaitItem()) }
        v.send(TaxDeclarationUiEvent.OnRetry)
        v.uiEffect.test { expectNoEvents() }
    }

    // ---- Nút chốt theo ngày cuối kỳ và lý do ----

    @Test
    fun `quy da ket thuc thi chot duoc, quy chua ket thuc thi mo kem chot duoc tu ngay`() {
        assertTrue(vm().uiState.value.canFinalize)
        coEvery { getDecl("d1") } returns AppResult.Success(detail(no = 4))
        val s = vm().uiState.value
        assertFalse(s.canFinalize)
        assertEquals(DisabledReason.PeriodNotEnded(VnDate(2027, 1, 1)), s.finalizeDisabledReason)
    }

    @Test
    fun `ly do mo theo thu tu, het han, mat mang, phan chan, so nhap chua tinh lai`() {
        assertEquals(DisabledReason.ReadOnly, vm(taxChecker(manage = true, readOnly = true)).uiState.value.finalizeDisabledReason)
        val v = vm()
        v.send(TaxDeclarationUiEvent.OnConnectivityChanged(false))
        assertEquals(DisabledReason.Offline, v.uiState.value.finalizeDisabledReason)
        coEvery { getDecl("d1") } returns AppResult.Success(detail(blocked = true))
        assertEquals(DisabledReason.Blocked, vm().uiState.value.finalizeDisabledReason)
    }

    @Test
    fun `chi tax view thi khong co quyen chot va hai o chi doc`() {
        coEvery { getDecl("d1") } returns AppResult.Success(detail(type = TaxPeriodType.ANNUAL_SETTLEMENT, no = 0, settlement = settlement()))
        val v = vm(taxChecker(view = true))
        assertFalse(v.uiState.value.canManage)
        assertFalse(v.uiState.value.canFinalize)
        assertTrue(v.uiState.value.showInputs)
        assertFalse(v.uiState.value.inputsEditable)
        v.send(TaxDeclarationUiEvent.OnInput15Changed("5"))
        assertEquals("", v.uiState.value.input15)
        v.send(TaxDeclarationUiEvent.OnOpenFinalize)
        assertNull(v.uiState.value.dialog)
    }

    // ---- Hai ô [15], [16] ----

    private val settlementDraft = detail(
        type = TaxPeriodType.ANNUAL_SETTLEMENT, no = 0, settlement = settlement(),
        warnings = listOf(TaxWarning("PROVISIONAL_PAID_REQUIRED", WarningSeverity.BLOCKING, 4, emptyMap())), blocked = true
    )

    @Test
    fun `15 khong dien san so goi y, thieu thi bao loi o 15, 16 mac dinh 0`() {
        coEvery { getDecl("d1") } returns AppResult.Success(settlementDraft)
        val s = vm().uiState.value
        assertEquals("", s.input15)
        assertEquals("0", s.input16)
        assertTrue(s.input15Missing)
        assertFalse(s.inputsDirty)
    }

    @Test
    fun `nhap so lam nut chot mo cho toi khi tinh lai, tinh lai gui dung manual_inputs`() {
        coEvery { getDecl("d1") } returns AppResult.Success(settlementDraft)
        var manual: ManualInputs? = null
        val recomputed = settlementDraft.copy(
            blocked = false, warnings = emptyList(), manualInputs = ManualInputs(50_000_000, 0), inputsHash = "b".repeat(64)
        )
        coEvery { create(any(), any()) } answers { manual = secondArg(); AppResult.Success(DraftResult(recomputed, created = false)) }
        val v = vm()
        v.send(TaxDeclarationUiEvent.OnInput15Changed("50.000.000abc"))
        assertEquals("50000000", v.uiState.value.input15)
        assertTrue(v.uiState.value.inputsDirty)
        v.send(TaxDeclarationUiEvent.OnRecompute)
        assertEquals(ManualInputs(50_000_000, 0), manual)
        assertFalse(v.uiState.value.inputsDirty)
        assertFalse(v.uiState.value.declaration!!.blocked)
        assertEquals("b".repeat(64), v.uiState.value.declaration!!.inputsHash)
    }

    @Test
    fun `chua tinh lai thi ly do la so nhap chua tinh lai va khong mo duoc hop chot`() {
        coEvery { getDecl("d1") } returns AppResult.Success(settlementDraft.copy(blocked = false, warnings = emptyList()))
        val v = vm()
        v.send(TaxDeclarationUiEvent.OnInput16Changed("3"))
        assertEquals(DisabledReason.UnsavedInputs, v.uiState.value.finalizeDisabledReason)
        v.send(TaxDeclarationUiEvent.OnOpenFinalize)
        assertNull(v.uiState.value.dialog)
    }

    @Test
    fun `o nhap vuot tran bao loi va khong tinh lai`() {
        coEvery { getDecl("d1") } returns AppResult.Success(settlementDraft)
        val v = vm()
        v.send(TaxDeclarationUiEvent.OnInput15Changed("99999999999999"))
        assertEquals(R.string.m11_decl_in_err_max, v.uiState.value.input15ErrorRes)
        v.send(TaxDeclarationUiEvent.OnRecompute)
        coVerify(exactly = 0) { create(any(), any()) }
    }

    @Test
    fun `loi validation tinh lai gan vao o 15`() {
        coEvery { getDecl("d1") } returns AppResult.Success(settlementDraft)
        val details = mapOf<String, Any?>("fields" to listOf(mapOf("field" to "body.manual_inputs.pit_provisional_paid", "message" to "x")))
        coEvery { create(any(), any()) } returns AppResult.Failure(apiError("VALIDATION_FAILED", 400, details))
        val v = vm()
        v.send(TaxDeclarationUiEvent.OnInput15Changed("5"))
        v.send(TaxDeclarationUiEvent.OnRecompute)
        assertEquals(R.string.m11_decl_in_err_max, v.uiState.value.input15ErrorRes)
        assertFalse(v.uiState.value.isRecomputing)
    }

    // ---- D1: chốt ----

    @Test
    fun `chot thanh cong gui dung hash cua ban dang xem va chuyen sang da chot`() = runTest {
        val hash = slot<String>()
        coEvery { finalize("d1", capture(hash)) } returns AppResult.Success(detail(status = DeclarationStatus.FINALIZED))
        val v = vm()
        v.uiEffect.test {
            v.send(TaxDeclarationUiEvent.OnOpenFinalize)
            assertTrue(v.uiState.value.dialog is DeclarationDialog.Finalize)
            v.send(TaxDeclarationUiEvent.OnConfirmFinalize)
            assertEquals(TaxDeclarationUiEffect.ShowMessage(R.string.m11_decl_finalized_done), awaitItem())
        }
        assertEquals("a".repeat(64), hash.captured)
        assertTrue(v.uiState.value.isFinalized)
        assertNull(v.uiState.value.dialog)
    }

    private fun failFinalize(error: AppError): TaxDeclarationViewModel {
        coEvery { finalize(any(), any()) } returns AppResult.Failure(error)
        val v = vm()
        v.send(TaxDeclarationUiEvent.OnOpenFinalize)
        v.send(TaxDeclarationUiEvent.OnConfirmFinalize)
        return v
    }

    private fun TaxDeclarationViewModel.finalizeError() = (uiState.value.dialog as DeclarationDialog.Finalize).error

    @Test
    fun `loi chot hien trong hop, ky chua ket thuc dung ngay sau period_last_day`() {
        val v = failFinalize(apiError("TAX_PERIOD_NOT_ENDED", 422, mapOf("period_last_day" to "2026-12-31")))
        assertEquals(FinalizeError.PeriodNotEnded(VnDate(2027, 1, 1)), v.finalizeError())
        assertFalse((v.uiState.value.dialog as DeclarationDialog.Finalize).loading)
    }

    @Test
    fun `so lieu nguon da doi thi bao stale, tinh lai va xem khong tu chot`() {
        val v = failFinalize(apiError("TAX_DRAFT_STALE", 409, mapOf("current_inputs_hash" to "z")))
        assertEquals(FinalizeError.Stale, v.finalizeError())
        val fresh = draftQ3.copy(inputsHash = "c".repeat(64))
        coEvery { create(any(), any()) } returns AppResult.Success(DraftResult(fresh, created = false))
        v.send(TaxDeclarationUiEvent.OnFinalizeRecompute)
        assertNull(v.uiState.value.dialog)
        assertEquals("c".repeat(64), v.uiState.value.declaration!!.inputsHash)
        assertTrue(v.uiState.value.isDraft)
        coVerify(exactly = 1) { finalize(any(), any()) }
    }

    @Test
    fun `TAX_OUT_OF_SCOPE co reason la nam ngoai pham vi, khong danh dau bi chan`() {
        val v = failFinalize(apiError("TAX_OUT_OF_SCOPE", 422, mapOf("reason" to "FORCED_OVER_3B")))
        assertEquals(FinalizeError.ScopeOut("FORCED_OVER_3B"), v.finalizeError())
        assertFalse(v.uiState.value.declaration!!.blocked)
    }

    @Test
    fun `TAX_PROFIT_METHOD_UNSUPPORTED khi chot hien trong hop`() {
        val v = failFinalize(apiError("TAX_PROFIT_METHOD_UNSUPPORTED", 422, mapOf("tax_year" to 2026, "supported_method" to "REVENUE_PERCENT")))
        assertEquals(FinalizeError.ProfitUnsupported, v.finalizeError())
    }

    @Test
    fun `xem thu bi tu choi vi ngoai pham vi hoac phuong phap loi nhuan`() {
        val handle = { SavedStateHandle(mapOf(ARG_TAX_YEAR to 2026, ARG_TAX_PREVIEW_TYPE to "ANNUAL_NOTICE", ARG_TAX_PREVIEW_NO to 0)) }
        coEvery { preview(any(), any()) } returns AppResult.Failure(apiError("TAX_OUT_OF_SCOPE", 422, mapOf("reason" to "FORCED_OVER_3B")))
        assertEquals(PreviewError.OutOfScope("FORCED_OVER_3B"), vm(handle = handle()).uiState.value.previewError)
        coEvery { preview(any(), any()) } returns AppResult.Failure(apiError("TAX_PROFIT_METHOD_UNSUPPORTED", 422))
        assertEquals(PreviewError.ProfitUnsupported, vm(handle = handle()).uiState.value.previewError)
    }

    @Test
    fun `ngoai pham vi liet ke canh bao chan va toi da san pham, man nen duoc danh dau bi chan`() {
        val details = mapOf<String, Any?>(
            "warnings" to listOf(mapOf("code" to "UNSUPPORTED_INDUSTRY", "severity" to "BLOCKING", "quarter" to 3, "params" to mapOf("industry_code" to "OTHER", "revenue" to "5"))),
            "unsupported_products" to listOf(mapOf("product_id" to "p1", "name" to "Hàng A", "industry_code" to "OTHER"))
        )
        val v = failFinalize(apiError("TAX_OUT_OF_SCOPE", 422, details))
        val err = v.finalizeError() as FinalizeError.OutOfScope
        assertEquals("UNSUPPORTED_INDUSTRY", err.warnings.single().code)
        assertEquals("Hàng A", err.products.single().name)
        assertTrue(v.uiState.value.declaration!!.blocked)
    }

    @Test
    fun `da chot truoc do, mat mang, thieu ho so, khong ap dung, 404 deu hien trong hop`() {
        coEvery { getDecl("d1") } returns AppResult.Success(draftQ3)
        assertEquals(FinalizeError.AlreadyFinalized, failFinalize(apiError("TAX_DECLARATION_FINALIZED", 409)).finalizeError())
        assertEquals(FinalizeError.Network, failFinalize(AppError.Network()).finalizeError())
        assertEquals(FinalizeError.ProfileRequired(2026), failFinalize(apiError("TAX_PROFILE_REQUIRED", 422)).finalizeError())
        assertEquals(FinalizeError.NotApplicable, failFinalize(apiError("TAX_DECLARATION_NOT_APPLICABLE", 422)).finalizeError())
        assertEquals(FinalizeError.NotFound, failFinalize(apiError("NOT_FOUND", 404)).finalizeError())
    }

    @Test
    fun `hop chot dang gui thi khong dong duoc va bam doi chi goi mot lan`() {
        val gate = kotlinx.coroutines.CompletableDeferred<AppResult<com.pos.tax.reconciliation.domain.model.tax.TaxDeclaration>>()
        coEvery { finalize(any(), any()) } coAnswers { gate.await() }
        val v = vm()
        v.send(TaxDeclarationUiEvent.OnOpenFinalize)
        v.send(TaxDeclarationUiEvent.OnConfirmFinalize)
        v.send(TaxDeclarationUiEvent.OnConfirmFinalize)
        v.send(TaxDeclarationUiEvent.OnDismissDialog)
        assertNotNull(v.uiState.value.dialog)
        coVerify(exactly = 1) { finalize(any(), any()) }
        gate.complete(AppResult.Success(detail(status = DeclarationStatus.FINALIZED)))
    }

    // ---- D2: ghi nhận đã nộp ----

    private val finalized = detail(status = DeclarationStatus.FINALIZED, finalizedAt = "2026-10-20T03:00:00Z")

    @Test
    fun `nop thanh cong gui ma tiep nhan da cat khoang trang va ngay hom nay`() = runTest {
        coEvery { getDecl("d1") } returns AppResult.Success(finalized)
        val iso = slot<String>()
        val ref = slot<String>()
        coEvery { submit("d1", capture(iso), capture(ref)) } returns AppResult.Success(detail(status = DeclarationStatus.SUBMITTED))
        val v = vm()
        v.uiEffect.test {
            v.send(TaxDeclarationUiEvent.OnOpenSubmit)
            assertEquals(v.uiState.value.today, (v.uiState.value.dialog as DeclarationDialog.Submit).date)
            v.send(TaxDeclarationUiEvent.OnSubmitRefChanged("  REF-123 "))
            v.send(TaxDeclarationUiEvent.OnConfirmSubmit)
            assertEquals(TaxDeclarationUiEffect.ShowMessage(R.string.m11_sub_done), awaitItem())
        }
        assertEquals("REF-123", ref.captured)
        assertEquals("2026-10-28T03:00:00Z", iso.captured)
        assertTrue(v.uiState.value.isSubmitted)
    }

    @Test
    fun `ma tiep nhan rong va ngay truoc ngay chot bao loi duoi o, khong goi API`() {
        coEvery { getDecl("d1") } returns AppResult.Success(finalized)
        val v = vm()
        v.send(TaxDeclarationUiEvent.OnOpenSubmit)
        v.send(TaxDeclarationUiEvent.OnSubmitRefChanged("   "))
        v.send(TaxDeclarationUiEvent.OnConfirmSubmit)
        assertEquals(R.string.m11_sub_err_ref, (v.uiState.value.dialog as DeclarationDialog.Submit).refErrorRes)
        v.send(TaxDeclarationUiEvent.OnSubmitDateChanged(VnDate(2026, 10, 1)))
        v.send(TaxDeclarationUiEvent.OnSubmitRefChanged("R"))
        v.send(TaxDeclarationUiEvent.OnConfirmSubmit)
        assertEquals(R.string.m11_sub_err_date, (v.uiState.value.dialog as DeclarationDialog.Submit).dateErrorRes)
        coVerify(exactly = 0) { submit(any(), any(), any()) }
    }

    private fun failSubmit(error: AppError): DeclarationDialog.Submit {
        coEvery { getDecl("d1") } returns AppResult.Success(finalized)
        coEvery { submit(any(), any(), any()) } returns AppResult.Failure(error)
        val v = vm()
        v.send(TaxDeclarationUiEvent.OnOpenSubmit)
        v.send(TaxDeclarationUiEvent.OnSubmitRefChanged("R"))
        v.send(TaxDeclarationUiEvent.OnConfirmSubmit)
        return v.uiState.value.dialog as DeclarationDialog.Submit
    }

    @Test
    fun `loi nop theo ma, khong phai ban moi nhat, chua chot, da nop khac, mat mang`() {
        assertEquals(SubmitError.NotLatest, failSubmit(apiError("TAX_NOT_LATEST_AMENDMENT", 409)).error)
        assertEquals(SubmitError.NotFinalized, failSubmit(apiError("TAX_DECLARATION_NOT_FINALIZED", 409)).error)
        assertEquals(SubmitError.AlreadySubmittedDifferently, failSubmit(apiError("TAX_DECLARATION_FINALIZED", 409)).error)
        assertEquals(SubmitError.Network, failSubmit(AppError.Network()).error)
    }

    @Test
    fun `validation submission_ref hien duoi o ma`() {
        val details = mapOf<String, Any?>("fields" to listOf(mapOf("field" to "body.submission_ref", "message" to "x")))
        val d = failSubmit(apiError("VALIDATION_FAILED", 400, details))
        assertEquals(R.string.m11_sub_err_ref, d.refErrorRes)
        assertNull(d.dateErrorRes)
    }

    // ---- D3: bổ sung ----

    @Test
    fun `bo sung thanh cong thay man bang ban nhap moi kem thong bao`() = runTest {
        coEvery { getDecl("d1") } returns AppResult.Success(finalized)
        coEvery { amend("d1") } returns AppResult.Success(detail(id = "d2", amendment = 1))
        val v = vm()
        v.uiEffect.test {
            v.send(TaxDeclarationUiEvent.OnOpenAmend)
            v.send(TaxDeclarationUiEvent.OnConfirmAmend)
            assertEquals(TaxDeclarationUiEffect.ReplaceWithDeclaration("d2", DeclarationNotice.AMENDED), awaitItem())
        }
        assertNull(v.uiState.value.dialog)
    }

    private fun failAmend(error: AppError): DeclarationDialog.Amend {
        coEvery { getDecl("d1") } returns AppResult.Success(finalized)
        coEvery { amend(any()) } returns AppResult.Failure(error)
        val v = vm()
        v.send(TaxDeclarationUiEvent.OnOpenAmend)
        v.send(TaxDeclarationUiEvent.OnConfirmAmend)
        return v.uiState.value.dialog as DeclarationDialog.Amend
    }

    @Test
    fun `loi bo sung, da co ban nhap, co ban moi hon kem id, thieu ho so, mat mang`() {
        assertEquals(AmendError.DraftExists, failAmend(apiError("TAX_DRAFT_EXISTS", 409)).error)
        val newer = failAmend(apiError("TAX_NOT_LATEST_AMENDMENT", 409, mapOf("latest_id" to "d9", "latest_amendment_no" to 2)))
        assertEquals(AmendError.NotLatest("d9", 2), newer.error)
        assertEquals(AmendError.ProfileRequired(2026), failAmend(apiError("TAX_PROFILE_REQUIRED", 422)).error)
        assertEquals(AmendError.Network, failAmend(AppError.Network()).error)
    }

    @Test
    fun `ban khong phai moi nhat thi an nut bo sung va nop, nhung ban nhap thi van tinh lai duoc`() {
        coEvery { getDecl("d1") } returns AppResult.Success(finalized.copy(item = finalized.item.copy(isLatest = false)))
        val v = vm()
        assertTrue(v.uiState.value.isNotLatest)
        v.send(TaxDeclarationUiEvent.OnOpenAmend)
        v.send(TaxDeclarationUiEvent.OnOpenSubmit)
        assertNull(v.uiState.value.dialog)
    }

    @Test
    fun `mo ban moi nhat va ve danh sach tu hop thoai dieu huong dung`() = runTest {
        val v = vm()
        v.uiEffect.test {
            v.send(TaxDeclarationUiEvent.OnDialogOpenLatest("d9"))
            assertEquals(TaxDeclarationUiEffect.ReplaceWithDeclaration("d9"), awaitItem())
            v.send(TaxDeclarationUiEvent.OnDialogBackToList)
            assertEquals(TaxDeclarationUiEffect.NavigateBack, awaitItem())
            v.send(TaxDeclarationUiEvent.OnDialogOpenProfile(2026))
            assertEquals(TaxDeclarationUiEffect.NavigateToProfile(2026), awaitItem())
        }
    }

    // ---- Xem thử: lưu thành bản nháp ----

    @Test
    fun `luu xem thu thanh ban nhap thay man kem thong bao da tao, het han thi khong luu`() = runTest {
        val handle = { SavedStateHandle(mapOf(ARG_TAX_YEAR to 2026, ARG_TAX_PREVIEW_TYPE to "QUARTER", ARG_TAX_PREVIEW_NO to 3)) }
        coEvery { preview(any(), any()) } returns AppResult.Success(detail(id = null, status = null))
        coEvery { create(any(), any()) } returns AppResult.Success(DraftResult(detail(id = "new"), created = true))
        val v = vm(handle = handle())
        v.uiEffect.test {
            v.send(TaxDeclarationUiEvent.OnSaveDraft)
            assertEquals(TaxDeclarationUiEffect.ReplaceWithDeclaration("new", DeclarationNotice.CREATED), awaitItem())
        }
        val expired = vm(taxChecker(manage = true, readOnly = true), handle())
        expired.send(TaxDeclarationUiEvent.OnSaveDraft)
        coVerify(exactly = 1) { create(any(), any()) }
    }

    // ---- X1: xuất Excel ----

    @Test
    fun `xuat thanh cong luu tep qua sharer roi mo bang chia se`() = runTest {
        coEvery { export("d1", true) } returns AppResult.Success(ExportedTaxFile("a.xlsx", byteArrayOf(1)))
        coEvery { sharer.save(any()) } returns SharedTaxFile("content://x/a.xlsx", "application/xlsx")
        val v = vm()
        v.uiEffect.test {
            v.send(TaxDeclarationUiEvent.OnExport)
            assertEquals(TaxDeclarationUiEffect.ShareFile(SharedTaxFile("content://x/a.xlsx", "application/xlsx")), awaitItem())
        }
        // A Word export also opens the success dialog explaining how to file the form.
        assertTrue(v.uiState.value.dialog is DeclarationDialog.ExportDone)
        assertFalse(v.uiState.value.isExporting)
    }

    @Test
    fun `thong bao nam co thue nop thua thi hien lua chon va gui cach xu ly khi xuat`() = runTest {
        val notice = detail(id = "n1", type = TaxPeriodType.ANNUAL_NOTICE, no = 1, status = DeclarationStatus.FINALIZED)
        coEvery { getDecl("n1") } returns AppResult.Success(notice)
        coEvery { overpaid("n1") } returns AppResult.Success(11_350_000L)
        coEvery { export(any(), any(), any(), any()) } returns AppResult.Success(ExportedTaxFile("a", byteArrayOf(1)))
        coEvery { sharer.save(any()) } returns SharedTaxFile("u", "m")
        val v = vm(handle = SavedStateHandle(mapOf(ARG_TAX_DECLARATION_ID to "n1")))

        assertTrue(v.uiState.value.showsOverpaidChoice)
        assertEquals(OverpaidAction.REFUND, v.uiState.value.overpaidAction)
        v.send(TaxDeclarationUiEvent.OnOverpaidActionChanged(OverpaidAction.OFFSET))
        v.send(TaxDeclarationUiEvent.OnExport)

        coVerify(exactly = 1) { export("n1", true, false, "offset") }
    }

    @Test
    fun `thong bao nam khong thua thue thi khong hien lua chon va khong gui cach xu ly`() = runTest {
        val notice = detail(id = "n1", type = TaxPeriodType.ANNUAL_NOTICE, no = 1, status = DeclarationStatus.FINALIZED)
        coEvery { getDecl("n1") } returns AppResult.Success(notice)
        coEvery { overpaid("n1") } returns AppResult.Success(0L)
        coEvery { export(any(), any(), any(), any()) } returns AppResult.Success(ExportedTaxFile("a", byteArrayOf(1)))
        coEvery { sharer.save(any()) } returns SharedTaxFile("u", "m")
        val v = vm(handle = SavedStateHandle(mapOf(ARG_TAX_DECLARATION_ID to "n1")))

        assertFalse(v.uiState.value.showsOverpaidChoice)
        v.send(TaxDeclarationUiEvent.OnExport)

        coVerify(exactly = 1) { export("n1", true, false, null) }
    }

    @Test
    fun `to khai quy khong goi API thue nop thua`() = runTest {
        vm()
        coVerify(exactly = 0) { overpaid(any()) }
    }

    @Test
    fun `to khai quy va thong bao nam xuat Word, quyet toan van xuat Excel doi chieu`() {
        coEvery { export(any(), any()) } returns AppResult.Success(ExportedTaxFile("a", byteArrayOf(1)))
        coEvery { sharer.save(any()) } returns SharedTaxFile("u", "m")
        val quarter = vm()
        assertTrue(quarter.uiState.value.exportsAsWord)
        quarter.send(TaxDeclarationUiEvent.OnExport)
        coVerify(exactly = 1) { export("d1", true) }

        for ((type, word) in listOf(TaxPeriodType.ANNUAL_NOTICE to true, TaxPeriodType.ANNUAL_SETTLEMENT to false)) {
            coEvery { getDecl("d2") } returns AppResult.Success(detail(id = "d2", type = type, no = 0, status = DeclarationStatus.DRAFT))
            val other = vm(handle = SavedStateHandle(mapOf(ARG_TAX_DECLARATION_ID to "d2")))
            assertEquals(word, other.uiState.value.exportsAsWord)
            other.send(TaxDeclarationUiEvent.OnExport)
        }
        coVerify(exactly = 1) { export("d2", true) }
        coVerify(exactly = 1) { export("d2", false) }
    }

    @Test
    fun `bam xuat Word mo bang truoc khi xuat va bao thieu ma dia diem, chua xuat cho den khi xac nhan`() = runTest {
        coEvery { getProfile(any()) } returns AppResult.Success(profile(location = null))
        coEvery { export(any(), any()) } returns AppResult.Success(ExportedTaxFile("a.docx", byteArrayOf(1)))
        coEvery { sharer.save(any()) } returns SharedTaxFile("u", "m")
        val v = vm()
        v.send(TaxDeclarationUiEvent.OnOpenExport)
        assertEquals(DeclarationDialog.ExportCheck(locationMissing = true), v.uiState.value.dialog)
        coVerify(exactly = 0) { export(any(), any()) }

        v.send(TaxDeclarationUiEvent.OnConfirmExport)
        assertNull(v.uiState.value.dialog)
        coVerify(exactly = 1) { export("d1", true) }
    }

    @Test
    fun `co ma dia diem thi bang khong bao thieu, quyet toan Excel xuat thang khong qua bang`() = runTest {
        coEvery { export(any(), any()) } returns AppResult.Success(ExportedTaxFile("a", byteArrayOf(1)))
        coEvery { sharer.save(any()) } returns SharedTaxFile("u", "m")
        val quarter = vm()
        quarter.send(TaxDeclarationUiEvent.OnOpenExport)
        assertEquals(DeclarationDialog.ExportCheck(locationMissing = false), quarter.uiState.value.dialog)

        coEvery { getDecl("d2") } returns AppResult.Success(detail(id = "d2", type = TaxPeriodType.ANNUAL_SETTLEMENT, no = 0, status = DeclarationStatus.DRAFT))
        val settlement = vm(handle = SavedStateHandle(mapOf(ARG_TAX_DECLARATION_ID to "d2")))
        settlement.send(TaxDeclarationUiEvent.OnOpenExport)
        assertNull(settlement.uiState.value.dialog)
        coVerify(exactly = 1) { export("d2", false) }
    }

    @Test
    fun `xuat dung duoc khi thue bao het han nhung khong khi mat mang hoac xem thu`() {
        coEvery { export("d1", true) } returns AppResult.Success(ExportedTaxFile("a.xlsx", byteArrayOf(1)))
        coEvery { sharer.save(any()) } returns SharedTaxFile("u", "m")
        vm(taxChecker(view = true, readOnly = true)).send(TaxDeclarationUiEvent.OnExport)
        coVerify(exactly = 1) { export("d1", true) }
        val offline = vm()
        offline.send(TaxDeclarationUiEvent.OnConnectivityChanged(false))
        offline.send(TaxDeclarationUiEvent.OnExport)
        coVerify(exactly = 1) { export("d1", true) }
        coEvery { preview(any(), any()) } returns AppResult.Success(detail(id = null, status = null))
        vm(handle = SavedStateHandle(mapOf(ARG_TAX_YEAR to 2026, ARG_TAX_PREVIEW_TYPE to "QUARTER", ARG_TAX_PREVIEW_NO to 3))).send(TaxDeclarationUiEvent.OnExport)
        coVerify(exactly = 1) { export(any(), any()) }
    }

    @Test
    fun `429 hien snackbar thu lai, nut mo 3 giay roi bam lai duoc`() = runTest {
        coEvery { export("d1", true) } returns AppResult.Failure(apiError("RATE_LIMITED", 429))
        val v = vm()
        v.uiEffect.test {
            v.send(TaxDeclarationUiEvent.OnExport)
            assertEquals(TaxDeclarationUiEffect.ExportRateLimited, awaitItem())
        }
        assertTrue(v.uiState.value.exportCoolingDown)
        v.send(TaxDeclarationUiEvent.OnExport)
        coVerify(exactly = 1) { export("d1", true) }
        advanceTimeBy(EXPORT_COOLDOWN_MS + 100)
        assertFalse(v.uiState.value.exportCoolingDown)
    }

    @Test
    fun `loi xuat khac, 403 quyen, thieu goi, 404, mat mang, 500`() = runTest {
        suspend fun case(error: AppError, expected: TaxDeclarationUiEffect?): TaxDeclarationViewModel {
            coEvery { export("d1", true) } returns AppResult.Failure(error)
            val v = vm()
            if (expected == null) {
                v.send(TaxDeclarationUiEvent.OnExport)
            } else v.uiEffect.test {
                v.send(TaxDeclarationUiEvent.OnExport)
                assertEquals(expected, awaitItem())
            }
            return v
        }
        case(apiError("PERMISSION_DENIED", 403), TaxDeclarationUiEffect.ShowMessage(R.string.m11_exp_err_permission))
        case(apiError("NOT_FOUND", 404), TaxDeclarationUiEffect.ShowMessage(R.string.m11_exp_err_not_found))
        case(AppError.Network(), TaxDeclarationUiEffect.ShowMessage(R.string.m11_exp_err_network))
        case(apiError("INTERNAL", 500), TaxDeclarationUiEffect.ShowMessage(R.string.m11_exp_err_server))
        assertTrue(case(apiError("ENTITLEMENT_REQUIRED", 403), null).uiState.value.exportNeedsUpgrade)
    }

    @Test
    fun `mat quyen roi co lai thi tai lai chi tiet`() {
        val checker = taxChecker(manage = true)
        val v = vm(checker)
        coVerify(exactly = 1) { getDecl("d1") }
        checker.update(emptyList())
        assertNull(v.uiState.value.declaration)
        checker.update(listOf("tax.manage"))
        coVerify(exactly = 2) { getDecl("d1") }
    }
}

package com.pos.tax.reconciliation.ui.feature.stockcount

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.product.BusinessStatus
import com.pos.tax.reconciliation.domain.model.product.InventoryBatch
import com.pos.tax.reconciliation.domain.model.product.Product
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentFilter
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentLine
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentStatus
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentSummary
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentType
import com.pos.tax.reconciliation.domain.model.stockcount.CreateAdjustmentParams
import com.pos.tax.reconciliation.domain.model.stockcount.NewBatchParams
import com.pos.tax.reconciliation.domain.model.stockcount.LineKey
import com.pos.tax.reconciliation.domain.model.stockcount.StockAdjustment
import com.pos.tax.reconciliation.domain.model.stockcount.UpdateAdjustmentParams
import com.pos.tax.reconciliation.domain.usecase.product.GetBatchesUseCase
import com.pos.tax.reconciliation.domain.usecase.product.GetProductByBarcodeUseCase
import com.pos.tax.reconciliation.domain.usecase.stockcount.ApproveStockAdjustmentUseCase
import com.pos.tax.reconciliation.domain.usecase.stockcount.CancelStockAdjustmentUseCase
import com.pos.tax.reconciliation.domain.usecase.stockcount.CreateStockAdjustmentUseCase
import com.pos.tax.reconciliation.domain.usecase.stockcount.GetStockAdjustmentUseCase
import com.pos.tax.reconciliation.domain.usecase.stockcount.GetStockAdjustmentsUseCase
import com.pos.tax.reconciliation.domain.usecase.stockcount.UpdateStockAdjustmentUseCase
import com.pos.tax.reconciliation.ui.feature.stockcount.detail.StockCountDetailDialog
import com.pos.tax.reconciliation.ui.feature.stockcount.detail.StockCountDetailUiEffect
import com.pos.tax.reconciliation.ui.feature.stockcount.detail.StockCountDetailUiEvent
import com.pos.tax.reconciliation.ui.feature.stockcount.detail.StockCountDetailViewModel
import com.pos.tax.reconciliation.ui.feature.stockcount.form.CountQuantityResult
import com.pos.tax.reconciliation.ui.feature.stockcount.form.CountQuantityRules
import com.pos.tax.reconciliation.ui.feature.stockcount.form.StockCountFormSheet
import com.pos.tax.reconciliation.ui.feature.stockcount.form.StockCountFormUiEffect
import com.pos.tax.reconciliation.ui.feature.stockcount.form.StockCountFormUiEvent
import com.pos.tax.reconciliation.ui.feature.stockcount.form.StockCountFormViewModel
import com.pos.tax.reconciliation.ui.feature.stockcount.list.StockCountListUiEvent
import com.pos.tax.reconciliation.ui.feature.stockcount.list.StockCountListViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** QA M8 kiểm kê: quy tắc số đếm, chi tiết (duyệt/hủy, đếm mù), danh sách, form lập/sửa phiếu nháp. */
@OptIn(ExperimentalCoroutinesApi::class)
class StockCountViewModelsTest {

    private val getOne = mockk<GetStockAdjustmentUseCase>()
    private val approve = mockk<ApproveStockAdjustmentUseCase>()
    private val cancel = mockk<CancelStockAdjustmentUseCase>()
    private val getList = mockk<GetStockAdjustmentsUseCase>()
    private val create = mockk<CreateStockAdjustmentUseCase>()
    private val update = mockk<UpdateStockAdjustmentUseCase>()
    private val barcode = mockk<GetProductByBarcodeUseCase>()
    private val batches = mockk<GetBatchesUseCase>()
    private val tokens = mockk<TokenManager>()

    private fun line(diff: String? = "-2", sys: String? = "10", batch: String? = null) = AdjustmentLine(
        1, 1, "p1", "SP", "SKU", batch, batch?.let { "L1" }, null, BigDecimal("8"),
        sys?.let { BigDecimal(it) }, diff?.let { BigDecimal(it) }, null
    )

    private fun adj(
        status: AdjustmentStatus = AdjustmentStatus.DRAFT, createdBy: String = "creator", lines: List<AdjustmentLine> = listOf(line()),
        type: AdjustmentType = AdjustmentType.COUNT, reason: String? = "dem"
    ) = StockAdjustment(
        AdjustmentSummary("a1", "KK000001", type, status, reason, createdBy, "Lan", null, null, lines.size),
        null, null, null, null, lines
    )

    private fun product(
        id: String = "p1", type: ProductType = ProductType.GOODS, tracked: Boolean = true, expiry: Boolean = false
    ) = Product(
        id, "SKU", null, "SP", "cai", type, tracked, 1000, 0.0, null, 0.0, "TAX", false, 0, expiry, null,
        BusinessStatus.ON_SALE, emptyList(), emptyList(), null, null
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { tokens.getUserId() } returns "creator"
        coEvery { getOne("a1") } returns AppResult.Success(adj())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun perms(vararg p: String) = PermissionChecker().apply { update(p.toList()) }

    // ---------- CountQuantityRules (phân vùng + biên)
    @Test
    fun `so dem - loc ky tu, dau phay thanh dau cham, mot dau cham`() {
        assertEquals("12.5", CountQuantityRules.sanitize("1a2,5"))
        assertEquals("1.25", CountQuantityRules.sanitize("1.2.5"))
        assertEquals("5", CountQuantityRules.sanitize("-5"))
        assertEquals("", CountQuantityRules.sanitize("abc"))
    }

    @Test
    fun `so dem - bien 0, 3 chu so thap phan, 4 chu so, toi da 999999999,999`() {
        fun ok(s: String) = CountQuantityRules.parse(s) is CountQuantityResult.Valid
        fun res(s: String) = (CountQuantityRules.parse(s) as? CountQuantityResult.Invalid)?.messageRes
        assertTrue(ok("0"))
        assertTrue(ok("0.001"))
        assertTrue(ok("1.000"))
        assertTrue(ok("1.2340"))         // so 0 cuoi khong tinh la chu so thap phan
        assertEquals(R.string.stockcount_error_qty_decimals, res("1.0004"))
        assertTrue(ok("999999999.999"))
        assertEquals(R.string.stockcount_error_qty_too_large, res("1000000000"))
        assertEquals(R.string.stockcount_error_qty_required, res("  "))
        assertEquals(R.string.stockcount_error_qty_invalid, res("1.2.3"))
        assertEquals(R.string.stockcount_error_qty_invalid, res("."))
    }

    // ---------- chi tiết
    private fun detail(perm: PermissionChecker, user: String? = "creator") = run {
        coEvery { tokens.getUserId() } returns user
        StockCountDetailViewModel(SavedStateHandle(mapOf(ARG_ADJUSTMENT_ID to "a1")), perm, tokens, getOne, approve, cancel)
    }

    @Test
    fun `dem mu - nguoi khong co quyen duyet khong thay chenh lech, nguoi duyet thay tong thua va thieu`() {
        val staff = detail(perms(Permissions.STOCK_COUNT))
        staff.onEvent(StockCountDetailUiEvent.OnScreenResumed)
        assertFalse(staff.uiState.value.showDiff)
        val mgr = detail(perms(Permissions.STOCK_COUNT, Permissions.STOCK_ADJUST_APPROVE), user = "mgr")
        coEvery { getOne("a1") } returns AppResult.Success(adj(lines = listOf(line("-2"), line("3"), line("-1"))))
        mgr.onEvent(StockCountDetailUiEvent.OnScreenResumed)
        val s = mgr.uiState.value
        assertTrue(s.showDiff && s.hasDiffData)
        assertEquals(BigDecimal("3"), s.totalSurplus)
        assertEquals(BigDecimal("3"), s.totalDeficit)
    }

    @Test
    fun `quyen thao tac - STAFF lap phieu sua va huy, khong duyet - STAFF khac khong thao tac duoc`() {
        val creator = detail(perms(Permissions.STOCK_COUNT), user = "creator")
        creator.onEvent(StockCountDetailUiEvent.OnScreenResumed)
        creator.uiState.value.let { assertTrue(it.canEdit && it.canCancel && !it.canApproveNow) }
        val other = detail(perms(Permissions.STOCK_COUNT), user = "someone-else")
        other.onEvent(StockCountDetailUiEvent.OnScreenResumed)
        other.uiState.value.let { assertFalse(it.hasActions) }
        val approver = detail(perms(Permissions.STOCK_COUNT, Permissions.STOCK_ADJUST_APPROVE), user = "x")
        approver.onEvent(StockCountDetailUiEvent.OnScreenResumed)
        approver.uiState.value.let { assertTrue(it.canApproveNow && it.canEdit && it.canCancel) }
    }

    @Test
    fun `phieu da duyet hoac da huy khong con nut hanh dong`() {
        for (st in listOf(AdjustmentStatus.APPROVED, AdjustmentStatus.CANCELLED)) {
            coEvery { getOne("a1") } returns AppResult.Success(adj(status = st))
            val vm = detail(perms(Permissions.STOCK_COUNT, Permissions.STOCK_ADJUST_APPROVE))
            vm.onEvent(StockCountDetailUiEvent.OnScreenResumed)
            assertFalse(vm.uiState.value.hasActions)
            vm.onEvent(StockCountDetailUiEvent.OnApproveClick)
            assertEquals(StockCountDetailDialog.None, vm.uiState.value.dialog)
        }
    }

    @Test
    fun `duyet thanh cong cap nhat phieu va dong hop thoai`() = runTest {
        coEvery { approve("a1") } returns AppResult.Success(adj(status = AdjustmentStatus.APPROVED))
        val vm = detail(perms(Permissions.STOCK_ADJUST_APPROVE))
        vm.onEvent(StockCountDetailUiEvent.OnScreenResumed)
        vm.onEvent(StockCountDetailUiEvent.OnApproveClick)
        assertEquals(StockCountDetailDialog.Approve, vm.uiState.value.dialog)
        vm.uiEffect.test {
            vm.onEvent(StockCountDetailUiEvent.OnConfirmApprove)
            assertEquals(StockCountDetailUiEffect.ShowMessageRes(R.string.stockcount_detail_approved_done), awaitItem())
        }
        assertEquals(AdjustmentStatus.APPROVED, vm.uiState.value.adjustment?.status)
        assertEquals(StockCountDetailDialog.None, vm.uiState.value.dialog)
    }

    @Test
    fun `duyet lan 2 (ADJUSTMENT_NOT_DRAFT) thong bao, dong hop thoai va tai lai phieu`() = runTest {
        coEvery { approve("a1") } returns AppResult.Failure(AppError.Api(409, "ADJUSTMENT_NOT_DRAFT", "x"))
        val vm = detail(perms(Permissions.STOCK_ADJUST_APPROVE))
        vm.onEvent(StockCountDetailUiEvent.OnScreenResumed)
        vm.onEvent(StockCountDetailUiEvent.OnApproveClick)
        coEvery { getOne("a1") } returns AppResult.Success(adj(status = AdjustmentStatus.APPROVED))
        vm.uiEffect.test {
            vm.onEvent(StockCountDetailUiEvent.OnConfirmApprove)
            assertEquals(StockCountDetailUiEffect.ShowMessageRes(R.string.stockcount_error_not_draft), awaitItem())
        }
        assertEquals(StockCountDetailDialog.None, vm.uiState.value.dialog)
        assertEquals(AdjustmentStatus.APPROVED, vm.uiState.value.adjustment?.status)
    }

    @Test
    fun `huy - ly do rong gui null, ly do duoc trim`() = runTest {
        coEvery { cancel("a1", any()) } returns AppResult.Success(adj(status = AdjustmentStatus.CANCELLED))
        val vm = detail(perms(Permissions.STOCK_COUNT))
        vm.onEvent(StockCountDetailUiEvent.OnScreenResumed)
        vm.onEvent(StockCountDetailUiEvent.OnCancelClick)
        assertEquals(StockCountDetailDialog.Cancel, vm.uiState.value.dialog)
        vm.onEvent(StockCountDetailUiEvent.OnConfirmCancel("   "))
        coVerify { cancel("a1", null) }
        vm.onEvent(StockCountDetailUiEvent.OnConfirmCancel("  dem nham  "))
        coVerify { cancel("a1", "dem nham") }
    }

    @Test
    fun `tai phieu loi hien loadError`() {
        coEvery { getOne("a1") } returns AppResult.Failure(AppError.Network())
        val vm = detail(perms(Permissions.STOCK_COUNT))
        vm.onEvent(StockCountDetailUiEvent.OnScreenResumed)
        assertTrue(vm.uiState.value.loadError != null && vm.uiState.value.adjustment == null)
    }

    // ---------- danh sách
    private fun summary(id: String, st: AdjustmentStatus = AdjustmentStatus.DRAFT) =
        AdjustmentSummary(id, "KK$id", AdjustmentType.COUNT, st, null, "u", null, null, null, 1)

    @Test
    fun `danh sach - quyen, phan trang, loc trang thai`() = runTest {
        coEvery { getList(AdjustmentFilter(), null) } returns AppResult.Success(PagedResult(listOf(summary("1")), "c", 2L))
        coEvery { getList(AdjustmentFilter(), "c") } returns AppResult.Success(PagedResult(listOf(summary("2")), null, 2L))
        coEvery { getList(AdjustmentFilter(status = AdjustmentStatus.APPROVED), null) } returns
            AppResult.Success(PagedResult(listOf(summary("9", AdjustmentStatus.APPROVED)), null, 1L))
        val vm = StockCountListViewModel(perms(Permissions.STOCK_COUNT), getList)
        assertTrue(vm.uiState.value.canCreate && !vm.uiState.value.canApprove)
        vm.onEvent(StockCountListUiEvent.OnScreenResumed)
        vm.onEvent(StockCountListUiEvent.OnLoadMore)
        assertEquals(listOf("1", "2"), vm.uiState.value.items.map { it.id })
        vm.onEvent(StockCountListUiEvent.OnStatusSelected(AdjustmentStatus.APPROVED))
        assertEquals(listOf("9"), vm.uiState.value.items.map { it.id })
    }

    @Test
    fun `danh sach loi mang hien loadError`() {
        coEvery { getList(any(), any()) } returns AppResult.Failure(AppError.Network())
        val vm = StockCountListViewModel(perms(Permissions.STOCK_COUNT), getList)
        vm.onEvent(StockCountListUiEvent.OnScreenResumed)
        assertTrue(vm.uiState.value.loadError != null)
    }

    // ---------- form lập / sửa phiếu nháp
    private fun form(handle: SavedStateHandle = SavedStateHandle(), perm: PermissionChecker = perms(Permissions.STOCK_COUNT)) =
        StockCountFormViewModel(handle, perm, tokens, getOne, create, update, barcode, batches)

    @Test
    fun `chon san pham dich vu hoac combo khong mo bang dem, bao khong kiem ke duoc`() = runTest {
        val vm = form()
        vm.uiEffect.test {
            vm.onEvent(StockCountFormUiEvent.OnProductPicked(product(type = ProductType.SERVICE, tracked = false)))
            assertEquals(StockCountFormUiEffect.ShowMessageRes(R.string.stockcount_error_not_tracked), awaitItem())
        }
        assertEquals(StockCountFormSheet.None, vm.uiState.value.sheet)
    }

    @Test
    fun `them dong khong theo lo, sua cung san pham thay vi tao dong thu hai, 0 la hop le`() {
        val vm = form()
        vm.onEvent(StockCountFormUiEvent.OnProductPicked(product()))
        vm.onEvent(StockCountFormUiEvent.OnEditorQuantityChanged("0"))
        vm.onEvent(StockCountFormUiEvent.OnEditorConfirm)
        assertEquals(1, vm.uiState.value.lines.size)
        assertEquals(0, vm.uiState.value.lines.single().quantity.signum())
        assertTrue(vm.uiState.value.isDirty && vm.uiState.value.canSave)
        vm.onEvent(StockCountFormUiEvent.OnProductPicked(product()))
        assertTrue((vm.uiState.value.sheet as StockCountFormSheet.Editor).editor.isEdit)
        vm.onEvent(StockCountFormUiEvent.OnEditorQuantityChanged("7,5"))
        vm.onEvent(StockCountFormUiEvent.OnEditorConfirm)
        assertEquals(1, vm.uiState.value.lines.size)
        assertEquals(BigDecimal("7.5"), vm.uiState.value.lines.single().quantity)
    }

    @Test
    fun `so dem sai khong xac nhan duoc (4 chu so thap phan, rong)`() {
        val vm = form()
        vm.onEvent(StockCountFormUiEvent.OnProductPicked(product()))
        vm.onEvent(StockCountFormUiEvent.OnEditorConfirm)
        assertTrue(vm.uiState.value.lines.isEmpty())
        vm.onEvent(StockCountFormUiEvent.OnEditorQuantityChanged("1.0004"))
        vm.onEvent(StockCountFormUiEvent.OnEditorConfirm)
        assertTrue(vm.uiState.value.lines.isEmpty())
        assertEquals(R.string.stockcount_error_qty_decimals,
            (vm.uiState.value.sheet as StockCountFormSheet.Editor).editor.quantityErrorRes())
    }

    @Test
    fun `hang theo lo bat buoc chon lo moi xac nhan duoc`() {
        coEvery { batches("p1") } returns AppResult.Success(
            listOf(InventoryBatch("b1", "L1", "2027-01-01", 5.0), InventoryBatch("b2", "L2", "2027-06-01", 5.0))
        )
        val vm = form()
        vm.onEvent(StockCountFormUiEvent.OnProductPicked(product(expiry = true)))
        vm.onEvent(StockCountFormUiEvent.OnEditorQuantityChanged("3"))
        vm.onEvent(StockCountFormUiEvent.OnEditorConfirm)
        assertTrue(vm.uiState.value.lines.isEmpty())            // chua chon lo
        vm.onEvent(StockCountFormUiEvent.OnEditorBatchSelected("b2"))
        vm.onEvent(StockCountFormUiEvent.OnEditorConfirm)
        assertEquals("b2", vm.uiState.value.lines.single().batchId)
    }

    private fun pickMillis(iso: String): Long =
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.parse(iso)!!.time

    @Test
    fun `ton dau ky hang theo lo chua co lo thi tao lo moi va gui kem new batch`() {
        coEvery { batches("p1") } returns AppResult.Success(emptyList())
        val slot = slot<CreateAdjustmentParams>()
        coEvery { create(capture(slot)) } returns AppResult.Success(adj())
        val vm = form()
        vm.onEvent(StockCountFormUiEvent.OnTypeSelected(AdjustmentType.OPENING_BALANCE))
        vm.onEvent(StockCountFormUiEvent.OnProductPicked(product(expiry = true)))
        val editor = (vm.uiState.value.sheet as StockCountFormSheet.Editor).editor
        assertTrue(editor.allowNewBatch && editor.isNewBatch)       // chua co lo nao: mac dinh tao lo moi
        vm.onEvent(StockCountFormUiEvent.OnEditorQuantityChanged("20"))
        vm.onEvent(StockCountFormUiEvent.OnEditorConfirm)
        assertTrue(vm.uiState.value.lines.isEmpty())                // thieu ma lo va han dung
        vm.onEvent(StockCountFormUiEvent.OnEditorNewBatchCodeChanged("LA"))
        vm.onEvent(StockCountFormUiEvent.OnEditorConfirm)
        assertTrue(vm.uiState.value.lines.isEmpty())                // chua chon han dung
        vm.onEvent(StockCountFormUiEvent.OnEditorNewBatchExpiryPicked(pickMillis("2027-12-31")))
        vm.onEvent(StockCountFormUiEvent.OnEditorConfirm)
        val line = vm.uiState.value.lines.single()
        assertNull(line.batchId)
        assertEquals("LA", line.batchCode)
        assertEquals("2027-12-31", line.newBatchExpiry)
        vm.onEvent(StockCountFormUiEvent.OnSaveClick)
        val sent = slot.captured.lines.single()
        assertNull(sent.batchId)
        assertEquals(NewBatchParams("LA", "2027-12-31"), sent.newBatch)
    }

    @Test
    fun `chi phieu ton dau ky moi cho tao lo, doi ve dem dinh ky thi bo dong lo moi`() {
        coEvery { batches("p1") } returns AppResult.Success(listOf(InventoryBatch("b1", "L1", "2027-01-01", 5.0)))
        val vm = form()
        vm.onEvent(StockCountFormUiEvent.OnProductPicked(product(expiry = true)))
        assertFalse((vm.uiState.value.sheet as StockCountFormSheet.Editor).editor.allowNewBatch)   // dem dinh ky
        vm.onEvent(StockCountFormUiEvent.OnTypeSelected(AdjustmentType.OPENING_BALANCE))
        vm.onEvent(StockCountFormUiEvent.OnProductPicked(product(expiry = true)))
        val editor = (vm.uiState.value.sheet as StockCountFormSheet.Editor).editor
        assertTrue(editor.allowNewBatch)
        assertFalse(editor.isNewBatch)                              // da co lo: mac dinh chon lo co san
        vm.onEvent(StockCountFormUiEvent.OnEditorNewBatchToggled(true))
        vm.onEvent(StockCountFormUiEvent.OnEditorNewBatchCodeChanged("LN"))
        vm.onEvent(StockCountFormUiEvent.OnEditorNewBatchExpiryPicked(pickMillis("2028-02-01")))
        vm.onEvent(StockCountFormUiEvent.OnEditorQuantityChanged("4"))
        vm.onEvent(StockCountFormUiEvent.OnEditorConfirm)
        assertEquals("2028-02-01", vm.uiState.value.lines.single().newBatchExpiry)
        vm.onEvent(StockCountFormUiEvent.OnTypeSelected(AdjustmentType.COUNT))
        assertTrue(vm.uiState.value.lines.isEmpty())
    }

    @Test
    fun `chon lo co san thi tat che do tao lo moi`() {
        coEvery { batches("p1") } returns AppResult.Success(listOf(InventoryBatch("b1", "L1", "2027-01-01", 5.0)))
        val vm = form()
        vm.onEvent(StockCountFormUiEvent.OnTypeSelected(AdjustmentType.OPENING_BALANCE))
        vm.onEvent(StockCountFormUiEvent.OnProductPicked(product(expiry = true)))
        vm.onEvent(StockCountFormUiEvent.OnEditorNewBatchToggled(true))
        vm.onEvent(StockCountFormUiEvent.OnEditorBatchSelected("b1"))
        assertFalse((vm.uiState.value.sheet as StockCountFormSheet.Editor).editor.isNewBatch)
        vm.onEvent(StockCountFormUiEvent.OnEditorQuantityChanged("3"))
        vm.onEvent(StockCountFormUiEvent.OnEditorConfirm)
        val line = vm.uiState.value.lines.single()
        assertEquals("b1", line.batchId)
        assertNull(line.newBatchExpiry)
    }

    @Test
    fun `loi tai lo cho phep thu lai`() {
        coEvery { batches("p1") } returns AppResult.Failure(AppError.Network())
        val vm = form()
        vm.onEvent(StockCountFormUiEvent.OnProductPicked(product(expiry = true)))
        assertTrue((vm.uiState.value.sheet as StockCountFormSheet.Editor).editor.batchLoadError != null)
        coEvery { batches("p1") } returns AppResult.Success(listOf(InventoryBatch("b1", "L1", "2027-01-01", 5.0)))
        vm.onEvent(StockCountFormUiEvent.OnEditorBatchesRetry)
        val editor = (vm.uiState.value.sheet as StockCountFormSheet.Editor).editor
        assertNull(editor.batchLoadError)
        assertEquals(1, editor.batches.size)
    }

    @Test
    fun `quet ma vach - tim thay mo bang dem, khong thay (404) ve bang chon san pham`() = runTest {
        coEvery { barcode("123") } returns AppResult.Success(product())
        val vm = form()
        vm.onEvent(StockCountFormUiEvent.OnBarcodeScanned("123"))
        assertTrue(vm.uiState.value.sheet is StockCountFormSheet.Editor)
        coEvery { barcode("999") } returns AppResult.Failure(AppError.Api(404, "NOT_FOUND", "x"))
        vm.uiEffect.test {
            vm.onEvent(StockCountFormUiEvent.OnBarcodeScanned("999"))
            assertEquals(StockCountFormUiEffect.ShowMessageRes(R.string.stockcount_error_barcode_not_found), awaitItem())
        }
        assertEquals(StockCountFormSheet.ProductPicker, vm.uiState.value.sheet)
    }

    @Test
    fun `luu phieu moi dung tham so - thu lai sau loi mang giu id, loi 4xx doi id (UI-02)`() = runTest {
        val ids = mutableListOf<String>()
        val slot = slot<CreateAdjustmentParams>()
        var result: AppResult<StockAdjustment> = AppResult.Failure(AppError.Network())
        coEvery { create(capture(slot)) } answers {
            ids += slot.captured.id
            result
        }
        val vm = form()
        vm.onEvent(StockCountFormUiEvent.OnTypeSelected(AdjustmentType.OPENING_BALANCE))
        vm.onEvent(StockCountFormUiEvent.OnReasonChanged("  ton dau ky  "))
        vm.onEvent(StockCountFormUiEvent.OnProductPicked(product()))
        vm.onEvent(StockCountFormUiEvent.OnEditorQuantityChanged("12"))
        vm.onEvent(StockCountFormUiEvent.OnEditorConfirm)
        vm.onEvent(StockCountFormUiEvent.OnSaveClick)
        vm.onEvent(StockCountFormUiEvent.OnSaveClick)
        assertEquals(ids[0], ids[1])                                   // mat mang: giu id
        assertEquals(AdjustmentType.OPENING_BALANCE, slot.captured.type)
        assertEquals("ton dau ky", slot.captured.reason)
        assertEquals(BigDecimal("12"), slot.captured.lines.single().actualQuantity)
        result = AppResult.Failure(AppError.Api(422, "ADJUSTMENT_OPENING_BALANCE_NOT_ALLOWED", "x"))
        vm.uiEffect.test {
            awaitItem()   // thong bao mat mang cua 2 lan luu truoc
            awaitItem()
            vm.onEvent(StockCountFormUiEvent.OnSaveClick)
            assertEquals(StockCountFormUiEffect.ShowMessageRes(R.string.stockcount_error_opening_not_allowed), awaitItem())
        }
        vm.onEvent(StockCountFormUiEvent.OnSaveClick)
        assertNotEquals(ids[2], ids[3])                                // 4xx: phieu chua tao, lan sau id moi
    }

    @Test
    fun `luu thanh cong phat Saved, khong luu khi chua co dong`() = runTest {
        coEvery { create(any()) } returns AppResult.Success(adj())
        val vm = form()
        vm.onEvent(StockCountFormUiEvent.OnSaveClick)
        coVerify(exactly = 0) { create(any()) }
        vm.onEvent(StockCountFormUiEvent.OnProductPicked(product()))
        vm.onEvent(StockCountFormUiEvent.OnEditorQuantityChanged("8"))
        vm.onEvent(StockCountFormUiEvent.OnEditorConfirm)
        vm.uiEffect.test {
            vm.onEvent(StockCountFormUiEvent.OnSaveClick)
            assertEquals(StockCountFormUiEffect.Saved("a1"), awaitItem())
        }
        assertFalse(vm.uiState.value.isDirty)
    }

    @Test
    fun `sua phieu nhap chi gui dong doi, dong them va dong bo`() = runTest {
        val two = listOf(line(batch = null), AdjustmentLine(2, 2, "p2", "SP2", "S2", null, null, null, BigDecimal("4"), null, null, null))
        coEvery { getOne("a1") } returns AppResult.Success(adj(lines = two))
        val slot = slot<UpdateAdjustmentParams>()
        coEvery { update("a1", capture(slot)) } returns AppResult.Success(adj())
        val vm = form(SavedStateHandle(mapOf(ARG_ADJUSTMENT_ID to "a1")))
        assertEquals(2, vm.uiState.value.lines.size)
        assertFalse(vm.uiState.value.isDirty)
        vm.onEvent(StockCountFormUiEvent.OnRemoveLineClick(LineKey("p2", null)))
        vm.onEvent(StockCountFormUiEvent.OnConfirmRemoveLine)
        vm.onEvent(StockCountFormUiEvent.OnEditLine(LineKey("p1", null)))
        vm.onEvent(StockCountFormUiEvent.OnEditorQuantityChanged("9"))
        vm.onEvent(StockCountFormUiEvent.OnEditorConfirm)
        vm.uiEffect.test {
            vm.onEvent(StockCountFormUiEvent.OnSaveClick)
            assertTrue(awaitItem() is StockCountFormUiEffect.Saved)
        }
        assertEquals(listOf(LineKey("p2", null)), slot.captured.removeLines)
        assertEquals(BigDecimal("9"), slot.captured.lines.single().actualQuantity)
    }

    @Test
    fun `sua phieu khong doi gi thi khong goi may chu`() = runTest {
        coEvery { update(any(), any()) } returns AppResult.Success(adj())
        val vm = form(SavedStateHandle(mapOf(ARG_ADJUSTMENT_ID to "a1")))
        vm.uiEffect.test {
            vm.onEvent(StockCountFormUiEvent.OnSaveClick)
            assertTrue(awaitItem() is StockCountFormUiEffect.Saved)
        }
        coVerify(exactly = 0) { update(any(), any()) }
    }

    @Test
    fun `khong cho sua phieu da duyet hoac nguoi khong phai nguoi lap khong co quyen duyet`() {
        coEvery { getOne("a1") } returns AppResult.Success(adj(status = AdjustmentStatus.APPROVED))
        val approved = form(SavedStateHandle(mapOf(ARG_ADJUSTMENT_ID to "a1")))
        assertTrue(approved.uiState.value.loadError != null && !approved.uiState.value.canSave)
        coEvery { getOne("a1") } returns AppResult.Success(adj(createdBy = "other"))
        val foreign = form(SavedStateHandle(mapOf(ARG_ADJUSTMENT_ID to "a1")))
        assertTrue(foreign.uiState.value.loadError != null)
    }

    @Test
    fun `loai phieu khong doi duoc khi dang sua`() {
        val vm = form(SavedStateHandle(mapOf(ARG_ADJUSTMENT_ID to "a1")))
        vm.onEvent(StockCountFormUiEvent.OnTypeSelected(AdjustmentType.OPENING_BALANCE))
        assertEquals(AdjustmentType.COUNT, vm.uiState.value.type)
    }

    @Test
    fun `ly do cat 500 ky tu, khong co quyen stock count thi canWrite false`() {
        val vm = form(perm = perms(Permissions.RETURN_CREATE))
        assertFalse(vm.uiState.value.canWrite)
        val ok = form()
        ok.onEvent(StockCountFormUiEvent.OnReasonChanged("a".repeat(600)))
        assertEquals(500, ok.uiState.value.reason.length)
    }

    // ---------- APP-BUG-01: quyền nạp muộn sau am kill
    @Test
    fun `danh sach tao truoc khi quyen nap thi hien nut Lap phieu khi quyen loaded`() {
        coEvery { getList(any(), any()) } returns AppResult.Success(PagedResult(emptyList(), null, 0L))
        val checker = PermissionChecker() // chưa nạp (sau am kill)
        val vm = StockCountListViewModel(checker, getList)
        assertTrue(!vm.uiState.value.canCreate)
        checker.update(listOf(Permissions.STOCK_COUNT, Permissions.STOCK_ADJUST_APPROVE))
        assertTrue(vm.uiState.value.canCreate && vm.uiState.value.canApprove)
    }

    @Test
    fun `form kiem ke tao truoc khi quyen nap thi canWrite bat khi quyen loaded`() {
        val checker = PermissionChecker()
        val vm = form(perm = checker)
        assertTrue(!vm.uiState.value.canWrite)
        checker.update(listOf(Permissions.STOCK_COUNT))
        assertTrue(vm.uiState.value.canWrite)
    }
}

package com.pos.tax.reconciliation.ui.feature.imports.form

import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.importreceipt.CreateImportReceiptParams
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountsUseCase
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.domain.model.supplier.SupplierDetail
import com.pos.tax.reconciliation.domain.usecase.importreceipt.CreateImportReceiptUseCase
import com.pos.tax.reconciliation.domain.usecase.product.GetProductByBarcodeUseCase
import com.pos.tax.reconciliation.domain.usecase.supplier.GetSupplierUseCase
import com.pos.tax.reconciliation.ui.common.FieldError
import com.pos.tax.reconciliation.ui.feature.imports.IMPORT_MAX_LINES
import com.pos.tax.reconciliation.ui.feature.imports.IMPORT_NOTE_MAX_LENGTH
import com.pos.tax.reconciliation.ui.feature.imports.sampleAccount
import com.pos.tax.reconciliation.ui.feature.imports.sampleReceipt
import com.pos.tax.reconciliation.ui.feature.imports.sampleSupplier
import com.pos.tax.reconciliation.ui.feature.products.sampleProduct
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ImportFormViewModelTest {

    private val getAccounts = mockk<GetAccountsUseCase>()
    private val createReceipt = mockk<CreateImportReceiptUseCase>()
    private val getSupplier = mockk<GetSupplierUseCase>()
    private val getProductByBarcode = mockk<GetProductByBarcodeUseCase>()
    private val day = 24L * 60 * 60 * 1000

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getAccounts(any(), any()) } returns AppResult.Success(
            listOf(sampleAccount("a1"), sampleAccount("a2", isDefault = true))
        )
        coEvery { createReceipt(any()) } returns AppResult.Success(sampleReceipt(code = "PN-0009"))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun newVm(write: Boolean = true, productWrite: Boolean = false): ImportFormViewModel {
        val checker = PermissionChecker()
        val perms = buildList {
            if (write) add(Permissions.IMPORT_CREATE)
            if (productWrite) add(Permissions.PRODUCT_WRITE)
        }
        checker.update(perms)
        return ImportFormViewModel(checker, getAccounts, createReceipt, getSupplier, getProductByBarcode)
    }

    /** Thêm một dòng: [qty] x [price]. */
    private fun ImportFormViewModel.addLine(qty: Double = 2.0, price: Long = 50_000, key: String? = null) {
        onEvent(ImportFormUiEvent.OnProductPicked(sampleProduct()))
        val draft = (uiState.value.sheet as ImportFormSheet.Line).draft
        onEvent(ImportFormUiEvent.OnLineConfirmed(draft.copy(key = key ?: draft.key, quantity = qty, unitPrice = price)))
    }

    private fun ImportFormViewModel.ready(): ImportFormViewModel = apply {
        onEvent(ImportFormUiEvent.OnSupplierPicked(sampleSupplier()))
        addLine()
    }

    private fun ImportFormViewModel.save() {
        onEvent(ImportFormUiEvent.OnReviewClick)
        onEvent(ImportFormUiEvent.OnConfirmSave)
    }

    private fun failure(code: String, message: String = "Lỗi") =
        AppResult.Failure(AppError.Api(422, code, message))

    @Test
    fun `quyen import create quyet dinh canWrite va product write quyet dinh canQuickAdd`() {
        assertTrue(newVm(write = true).uiState.value.canWrite)
        assertFalse(newVm(write = false).uiState.value.canWrite)
        assertTrue(newVm(productWrite = true).uiState.value.canQuickAdd)
        assertFalse(newVm(productWrite = false).uiState.value.canQuickAdd)
    }

    @Test
    fun `tai khoan mac dinh duoc chon san va chi lay tai khoan dang hoat dong`() {
        coEvery { getAccounts(any(), any()) } returns AppResult.Success(
            listOf(sampleAccount("a1"), sampleAccount("a2", isDefault = true), sampleAccount("a3", status = AccountStatus.CLOSED))
        )
        val s = newVm().uiState.value
        assertEquals(listOf("a1", "a2"), s.accounts.map { it.id })
        assertEquals("a2", s.accountId)
    }

    @Test
    fun `khong co tai khoan mac dinh thi chon tai khoan dau tien`() {
        coEvery { getAccounts(any(), any()) } returns AppResult.Success(listOf(sampleAccount("a1"), sampleAccount("a2")))
        assertEquals("a1", newVm().uiState.value.accountId)
    }

    @Test
    fun `chua co nha cung cap va hang thi chua xem lai duoc`() {
        val vm = newVm()
        assertFalse(vm.uiState.value.canReview)
        vm.onEvent(ImportFormUiEvent.OnSupplierPicked(sampleSupplier()))
        assertFalse(vm.uiState.value.canReview)
        vm.addLine()
        assertTrue(vm.uiState.value.canReview)
    }

    @Test
    fun `khong co quyen ghi thi khong xem lai duoc`() {
        assertFalse(newVm(write = false).ready().uiState.value.canReview)
    }

    @Test
    fun `chon nha cung cap dong bang phu va xoa loi`() {
        val vm = newVm()
        vm.onEvent(ImportFormUiEvent.OnSupplierClick)
        assertEquals(ImportFormSheet.Supplier, vm.uiState.value.sheet)
        vm.onEvent(ImportFormUiEvent.OnSupplierPicked(sampleSupplier("sup-7")))
        assertEquals(ImportFormSheet.None, vm.uiState.value.sheet)
        assertEquals("sup-7", vm.uiState.value.supplier?.id)
    }

    @Test
    fun `chon san pham mo bang dong hang moi voi so luong 1 va gia 0`() {
        val vm = newVm()
        vm.onEvent(ImportFormUiEvent.OnProductPicked(sampleProduct(id = "p5")))
        val sheet = vm.uiState.value.sheet as ImportFormSheet.Line
        assertFalse(sheet.isEdit)
        assertEquals("p5", sheet.draft.productId)
        assertEquals(0L, sheet.draft.unitPrice)
    }

    @Test
    fun `them dong thi tinh tong tien va dong bang phu`() {
        val vm = newVm()
        vm.addLine(qty = 2.0, price = 50_000)
        assertEquals(100_000L, vm.uiState.value.totalAmount)
        assertEquals(ImportFormSheet.None, vm.uiState.value.sheet)
        assertEquals(1, vm.uiState.value.lines.size)
    }

    @Test
    fun `sua dong da co thi thay the dong do`() {
        val vm = newVm()
        vm.addLine(key = "k1")
        vm.onEvent(ImportFormUiEvent.OnEditLine("k1"))
        val sheet = vm.uiState.value.sheet as ImportFormSheet.Line
        assertTrue(sheet.isEdit)
        vm.onEvent(ImportFormUiEvent.OnLineConfirmed(sheet.draft.copy(quantity = 3.0)))
        assertEquals(1, vm.uiState.value.lines.size)
        assertEquals(150_000L, vm.uiState.value.totalAmount)
    }

    @Test
    fun `xoa dong can xac nhan va dua che do tra ve chua tra khi het hang`() {
        val vm = newVm()
        vm.addLine(key = "k1")
        vm.onEvent(ImportFormUiEvent.OnPayModeSelected(PayMode.FULL))
        vm.onEvent(ImportFormUiEvent.OnRemoveLineClick("k1"))
        assertEquals("k1", vm.uiState.value.confirmRemoveKey)
        assertEquals(1, vm.uiState.value.lines.size)

        vm.onEvent(ImportFormUiEvent.OnConfirmRemoveLine)
        assertTrue(vm.uiState.value.lines.isEmpty())
        assertNull(vm.uiState.value.confirmRemoveKey)
        assertEquals(PayMode.NONE, vm.uiState.value.payMode)
    }

    @Test
    fun `huy xoa dong thi giu nguyen`() {
        val vm = newVm()
        vm.addLine(key = "k1")
        vm.onEvent(ImportFormUiEvent.OnRemoveLineClick("k1"))
        vm.onEvent(ImportFormUiEvent.OnDismissRemoveLine)
        assertEquals(1, vm.uiState.value.lines.size)
        assertNull(vm.uiState.value.confirmRemoveKey)
    }

    @Test
    fun `toi da 200 dong thi bao loi thay vi mo bang chon san pham`() = runTest {
        val vm = newVm()
        repeat(IMPORT_MAX_LINES) { vm.addLine(key = "k$it") }
        vm.onEvent(ImportFormUiEvent.OnAddLineClick)
        assertEquals(ImportFormSheet.None, vm.uiState.value.sheet)
        assertEquals(ImportFormUiEffect.ShowMessageRes(R.string.m3i_err_max_lines), vm.uiEffect.first())
    }

    @Test
    fun `them dong khi chua day thi mo bang chon san pham`() {
        val vm = newVm()
        vm.onEvent(ImportFormUiEvent.OnAddLineClick)
        assertEquals(ImportFormSheet.Product, vm.uiState.value.sheet)
    }

    @Test
    fun `them nhanh san pham chi mo khi co quyen product write`() {
        val no = newVm(productWrite = false)
        no.onEvent(ImportFormUiEvent.OnQuickAddClick)
        assertEquals(ImportFormSheet.None, no.uiState.value.sheet)

        val yes = newVm(productWrite = true)
        yes.onEvent(ImportFormUiEvent.OnQuickAddClick)
        assertEquals(ImportFormSheet.QuickAdd, yes.uiState.value.sheet)
    }

    @Test
    fun `san pham vua tao nhanh di thang vao bang nhap so luong va gia`() {
        val vm = newVm(productWrite = true)
        vm.onEvent(ImportFormUiEvent.OnQuickAddCreated(sampleProduct(id = "new1")))
        val sheet = vm.uiState.value.sheet as ImportFormSheet.Line
        assertEquals("new1", sheet.draft.productId)
    }

    @Test
    fun `che do tra mot nua va tra du bam theo tong tien`() {
        val vm = newVm().ready()
        vm.onEvent(ImportFormUiEvent.OnPayModeSelected(PayMode.HALF))
        assertEquals(50_000L, vm.uiState.value.paidAmount)
        assertEquals(50_000L, vm.uiState.value.debtAmount)
        vm.onEvent(ImportFormUiEvent.OnPayModeSelected(PayMode.FULL))
        assertEquals(100_000L, vm.uiState.value.paidAmount)
        assertEquals(0L, vm.uiState.value.debtAmount)
        vm.onEvent(ImportFormUiEvent.OnPayModeSelected(PayMode.NONE))
        assertEquals(0L, vm.uiState.value.paidAmount)
        assertEquals(100_000L, vm.uiState.value.debtAmount)
    }

    @Test
    fun `nhap so tien tra thi chuyen sang che do tuy chon va bo so 0 dau`() {
        val vm = newVm().ready()
        vm.onEvent(ImportFormUiEvent.OnPaidChanged("0070.000"))
        assertEquals(PayMode.CUSTOM, vm.uiState.value.payMode)
        assertEquals("70000", vm.uiState.value.customPaid)
        assertEquals(70_000L, vm.uiState.value.paidAmount)
        assertEquals(30_000L, vm.uiState.value.debtAmount)
    }

    @Test
    fun `tra vuot tong tien thi khong xem lai duoc`() {
        val vm = newVm().ready()
        vm.onEvent(ImportFormUiEvent.OnPaidChanged("100001"))
        assertTrue(vm.uiState.value.paidExceedsTotal)
        assertFalse(vm.uiState.value.canReview)
        vm.onEvent(ImportFormUiEvent.OnPaidChanged("100000"))
        assertTrue(vm.uiState.value.canReview)
    }

    @Test
    fun `so tien tra toi da 12 chu so`() {
        val vm = newVm().ready()
        vm.onEvent(ImportFormUiEvent.OnPaidChanged("1234567890123456"))
        assertEquals(12, vm.uiState.value.customPaid.length)
    }

    @Test
    fun `tai khoan khong du so du thi chan xem lai tru khi cho phep am`() {
        coEvery { getAccounts(any(), any()) } returns AppResult.Success(
            listOf(sampleAccount("low", balance = 10_000, isDefault = true), sampleAccount("neg", balance = 10_000, allowNegative = true))
        )
        val vm = newVm().ready()
        vm.onEvent(ImportFormUiEvent.OnPayModeSelected(PayMode.FULL))
        assertTrue(vm.uiState.value.insufficientBalance)
        assertFalse(vm.uiState.value.canReview)

        vm.onEvent(ImportFormUiEvent.OnAccountSelected("neg"))
        assertFalse(vm.uiState.value.insufficientBalance)
        assertTrue(vm.uiState.value.canReview)
    }

    @Test
    fun `khong tra ngay thi khong can tai khoan`() {
        coEvery { getAccounts(any(), any()) } returns AppResult.Success(emptyList())
        val vm = newVm().ready()
        assertFalse(vm.uiState.value.needsAccount)
        assertTrue(vm.uiState.value.canReview)
        vm.onEvent(ImportFormUiEvent.OnPayModeSelected(PayMode.FULL))
        assertTrue(vm.uiState.value.needsAccount)
        assertFalse(vm.uiState.value.canReview)
    }

    @Test
    fun `ngay hen tra o qua khu bao loi va chan xem lai`() {
        val vm = newVm().ready()
        val today = ImportDates.todayPickerMillis()
        vm.onEvent(ImportFormUiEvent.OnDueDatePicked(today - day))
        assertEquals(FieldError.Res(R.string.m3i_err_due_past), vm.uiState.value.dueDateError)
        assertFalse(vm.uiState.value.canReview)
        vm.onEvent(ImportFormUiEvent.OnDueDateCleared)
        assertNull(vm.uiState.value.dueDateError)
        assertTrue(vm.uiState.value.canReview)
    }

    @Test
    fun `ngay nhap o tuong lai hoac lui qua 30 ngay bao loi`() {
        val vm = newVm().ready()
        val today = ImportDates.todayPickerMillis()
        vm.onEvent(ImportFormUiEvent.OnImportDatePicked(today + day))
        assertEquals(FieldError.Res(R.string.m3i_err_import_future), vm.uiState.value.importDateError)
        assertFalse(vm.uiState.value.canReview)
        vm.onEvent(ImportFormUiEvent.OnImportDatePicked(today - 31 * day))
        assertEquals(FieldError.Res(R.string.m3i_err_import_old), vm.uiState.value.importDateError)
        vm.onEvent(ImportFormUiEvent.OnImportDatePicked(today - 5 * day))
        assertNull(vm.uiState.value.importDateError)
        assertTrue(vm.uiState.value.canReview)
    }

    @Test
    fun `ghi chu bi cat o 1000 ky tu`() {
        val vm = newVm()
        vm.onEvent(ImportFormUiEvent.OnNoteChanged("a".repeat(IMPORT_NOTE_MAX_LENGTH + 50)))
        assertEquals(IMPORT_NOTE_MAX_LENGTH, vm.uiState.value.note.length)
    }

    @Test
    fun `bam xem lai chi mo hop thoai khi hop le`() {
        val vm = newVm()
        vm.onEvent(ImportFormUiEvent.OnReviewClick)
        assertFalse(vm.uiState.value.showReview)
        vm.ready()
        vm.onEvent(ImportFormUiEvent.OnReviewClick)
        assertTrue(vm.uiState.value.showReview)
        vm.onEvent(ImportFormUiEvent.OnDismissReview)
        assertFalse(vm.uiState.value.showReview)
    }

    @Test
    fun `luu thanh cong gui dung tham so khong tra thi khong gui tai khoan va han no`() = runTest {
        val slot = slot<CreateImportReceiptParams>()
        coEvery { createReceipt(capture(slot)) } returns AppResult.Success(sampleReceipt(code = "PN-0009"))
        val vm = newVm().ready()
        vm.onEvent(ImportFormUiEvent.OnDueDatePicked(ImportDates.todayPickerMillis() + 3 * day))
        vm.onEvent(ImportFormUiEvent.OnNoteChanged("  giao sớm  "))
        vm.save()

        val p = slot.captured
        assertEquals("sup-1", p.supplierId)
        assertEquals(100_000L, p.totalAmount)
        assertEquals(0L, p.paidAmount)
        assertNull(p.accountId)
        assertNotNull(p.dueDate)
        assertEquals("giao sớm", p.note)
        assertNull(p.importTime)
        assertEquals(ImportFormUiEffect.Saved("PN-0009"), vm.uiEffect.first())
        assertFalse(vm.uiState.value.isSaving)
    }

    @Test
    fun `tra du thi gui tai khoan va bo han no`() {
        val slot = slot<CreateImportReceiptParams>()
        coEvery { createReceipt(capture(slot)) } returns AppResult.Success(sampleReceipt())
        val vm = newVm().ready()
        vm.onEvent(ImportFormUiEvent.OnDueDatePicked(ImportDates.todayPickerMillis() + 3 * day))
        vm.onEvent(ImportFormUiEvent.OnPayModeSelected(PayMode.FULL))
        vm.save()
        assertEquals("a2", slot.captured.accountId)
        assertEquals(100_000L, slot.captured.paidAmount)
        assertNull(slot.captured.dueDate)
    }

    @Test
    fun `ngay nhap la hom nay thi khong gui import time con ngay cu thi gui`() {
        val slot = slot<CreateImportReceiptParams>()
        coEvery { createReceipt(capture(slot)) } returns AppResult.Success(sampleReceipt())
        val vm = newVm().ready()
        vm.onEvent(ImportFormUiEvent.OnImportDatePicked(ImportDates.todayPickerMillis()))
        vm.save()
        assertNull(slot.captured.importTime)

        val vm2 = newVm().ready()
        vm2.onEvent(ImportFormUiEvent.OnImportDatePicked(ImportDates.todayPickerMillis() - 2 * day))
        vm2.save()
        assertNotNull(slot.captured.importTime)
    }

    @Test
    fun `gui lai khi noi dung khong doi thi giu nguyen ma phieu`() {
        val ids = mutableListOf<String>()
        coEvery { createReceipt(any()) } answers {
            ids += firstArg<CreateImportReceiptParams>().id
            failure("INTERNAL_ERROR")
        }
        val vm = newVm().ready()
        vm.save()
        vm.save()
        assertEquals(2, ids.size)
        assertEquals(ids[0], ids[1])
    }

    @Test
    fun `noi dung doi sau khi gui that bai thi sinh ma phieu moi`() {
        val ids = mutableListOf<String>()
        coEvery { createReceipt(any()) } answers {
            ids += firstArg<CreateImportReceiptParams>().id
            failure("INTERNAL_ERROR")
        }
        val vm = newVm().ready()
        vm.save()
        vm.onEvent(ImportFormUiEvent.OnNoteChanged("đổi"))
        vm.save()
        assertEquals(2, ids.size)
        assertNotEquals(ids[0], ids[1])
    }

    @Test
    fun `loi so du tai khoan khong du hien duoi o tai khoan va dong hop thoai`() {
        coEvery { createReceipt(any()) } returns failure("ACCOUNT_BALANCE_INSUFFICIENT", "Số dư không đủ")
        val vm = newVm().ready()
        vm.onEvent(ImportFormUiEvent.OnPayModeSelected(PayMode.FULL))
        vm.save()
        assertEquals(FieldError.Text("Số dư không đủ"), vm.uiState.value.accountError)
        assertFalse(vm.uiState.value.showReview)
        assertFalse(vm.uiState.value.isSaving)
    }

    @Test
    fun `nha cung cap ngung hop tac hien loi o o nha cung cap`() {
        coEvery { createReceipt(any()) } returns failure("SUPPLIER_INACTIVE", "Nhà cung cấp đã ngừng")
        val vm = newVm().ready()
        vm.save()
        assertEquals(FieldError.Text("Nhà cung cấp đã ngừng"), vm.uiState.value.supplierError)
    }

    @Test
    fun `loi khac hien toast va giu nguyen du lieu`() = runTest {
        coEvery { createReceipt(any()) } returns failure("INTERNAL_ERROR", "Máy chủ bận")
        val vm = newVm().ready()
        vm.save()
        assertEquals(ImportFormUiEffect.ShowToast("Máy chủ bận"), vm.uiEffect.first())
        assertEquals(1, vm.uiState.value.lines.size)
        assertFalse(vm.uiState.value.showReview)
    }

    @Test
    fun `dang luu thi bam xac nhan lan nua khong gui them`() {
        val vm = newVm().ready()
        vm.save()
        coVerify(exactly = 1) { createReceipt(any()) }
    }

    @Test
    fun `chon lai nha cung cap xoa loi nha cung cap`() {
        coEvery { createReceipt(any()) } returns failure("SUPPLIER_INACTIVE", "x")
        val vm = newVm().ready()
        vm.save()
        vm.onEvent(ImportFormUiEvent.OnSupplierPicked(sampleSupplier("sup-2")))
        assertNull(vm.uiState.value.supplierError)
    }

    @Test
    fun `thu lai tai khoan khi lan dau that bai`() {
        coEvery { getAccounts(any(), any()) } returnsMany listOf(
            AppResult.Failure(AppError.Network()),
            AppResult.Success(listOf(sampleAccount("a1", isDefault = true)))
        )
        val vm = newVm()
        assertTrue(vm.uiState.value.accounts.isEmpty())
        vm.onEvent(ImportFormUiEvent.OnRetryAccounts)
        assertEquals("a1", vm.uiState.value.accountId)
    }

    @Test
    fun `nha cung cap vua them duoc chon san`() {
        coEvery { getSupplier("sup-7") } returns AppResult.Success(
            SupplierDetail(sampleSupplier("sup-7", "Công ty Mới"), emptyList(), emptyList())
        )
        val vm = newVm()
        vm.onEvent(ImportFormUiEvent.OnSupplierClick)
        vm.onEvent(ImportFormUiEvent.OnSupplierCreated("sup-7"))
        assertEquals("sup-7", vm.uiState.value.supplier?.id)
        assertEquals(ImportFormSheet.None, vm.uiState.value.sheet)
        assertNull(vm.uiState.value.supplierError)
    }

    @Test
    fun `quet ma vach hang hoa mo thang bang nhap so luong`() {
        coEvery { getProductByBarcode("8934563") } returns AppResult.Success(sampleProduct())
        val vm = newVm()
        vm.onEvent(ImportFormUiEvent.OnBarcodeScanned("8934563"))
        val sheet = vm.uiState.value.sheet
        assertTrue(sheet is ImportFormSheet.Line)
        assertEquals("p1", (sheet as ImportFormSheet.Line).draft.productId)
    }

    @Test
    fun `quet ma vach khong phai hang hoa thi khong mo bang`() {
        coEvery { getProductByBarcode("123") } returns AppResult.Success(sampleProduct(type = ProductType.SERVICE))
        val vm = newVm()
        vm.onEvent(ImportFormUiEvent.OnBarcodeScanned("123"))
        assertEquals(ImportFormSheet.None, vm.uiState.value.sheet)
    }

    @Test
    fun `quet ma vach khong thay thi quay lai bang chon hang`() {
        coEvery { getProductByBarcode("000") } returns AppResult.Failure(AppError.Api(404, "PRODUCT_NOT_FOUND", "Không thấy"))
        val vm = newVm()
        vm.onEvent(ImportFormUiEvent.OnBarcodeScanned("000"))
        assertEquals(ImportFormSheet.Product, vm.uiState.value.sheet)
    }

    private fun batchLine(key: String, expiry: String) =
        ImportFormLine(key, "p1", "Sữa", "SP", true, 1.0, 10_000, "L1", expiry)

    @Test
    fun `cung lo khac han dung bi chan khong them dong`() {
        val vm = newVm()
        vm.onEvent(ImportFormUiEvent.OnLineConfirmed(batchLine("a", "2027-01-01")))
        vm.onEvent(ImportFormUiEvent.OnLineConfirmed(batchLine("b", "2027-06-06")))
        assertEquals(1, vm.uiState.value.lines.size)
    }

    @Test
    fun `cung lo cung han duoc them`() {
        val vm = newVm()
        vm.onEvent(ImportFormUiEvent.OnLineConfirmed(batchLine("a", "2027-01-01")))
        vm.onEvent(ImportFormUiEvent.OnLineConfirmed(batchLine("b", "2027-01-01")))
        assertEquals(2, vm.uiState.value.lines.size)
    }

    @Test
    fun `loi lo tu may chu to do dung dong`() {
        coEvery { createReceipt(any()) } returns AppResult.Failure(
            AppError.Api(
                422, "IMPORT_BATCH_EXPIRY_MISMATCH", "Số lô đã tồn tại với hạn dùng khác.",
                mapOf("line_no" to 2.0, "batch_code" to "L1", "existing_expiry_date" to "2027-01-01")
            )
        )
        val vm = newVm().ready()
        vm.onEvent(ImportFormUiEvent.OnLineConfirmed(batchLine("b", "2027-01-01")))
        vm.save()
        val err = vm.uiState.value.lineError
        assertNotNull(err)
        assertEquals("b", err!!.key)
        assertEquals(R.string.m3i_line_err_mismatch, err.resId)
        assertFalse(vm.uiState.value.showReview)
        assertFalse(vm.uiState.value.isSaving)
    }

    @Test
    fun `loi dong duoc xoa khi nguoi dung sua phieu`() {
        coEvery { createReceipt(any()) } returns AppResult.Failure(
            AppError.Api(422, "IMPORT_LINE_INVALID_PRODUCT", "x", mapOf("line_no" to 1.0))
        )
        val vm = newVm().ready()
        vm.save()
        assertNotNull(vm.uiState.value.lineError)
        vm.onEvent(ImportFormUiEvent.OnNoteChanged("ghi chú"))
        assertNull(vm.uiState.value.lineError)
    }

    @Test
    fun `loi dong khong co line_no thi chi bao thong thuong`() {
        coEvery { createReceipt(any()) } returns AppResult.Failure(AppError.Api(422, "IMPORT_BATCH_REQUIRED", "Thiếu lô"))
        val vm = newVm().ready()
        vm.save()
        assertNull(vm.uiState.value.lineError)
        assertFalse(vm.uiState.value.isSaving)
    }
}

package com.pos.tax.reconciliation.ui.feature.cashbook.form

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookErrorCode
import com.pos.tax.reconciliation.domain.model.cashbook.CreateExpenseParams
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.domain.usecase.cashbook.CreateExpenseUseCase
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetCashbookAccountOptionsUseCase
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetExpenseCategoriesUseCase
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetExpenseUseCase
import com.pos.tax.reconciliation.ui.feature.cashbook.ARG_EXPENSE_TYPE
import com.pos.tax.reconciliation.ui.feature.cashbook.LoadState
import com.pos.tax.reconciliation.ui.feature.cashbook.NOW
import com.pos.tax.reconciliation.ui.feature.cashbook.PostedNotice
import com.pos.tax.reconciliation.ui.feature.cashbook.accountOption
import com.pos.tax.reconciliation.ui.feature.cashbook.apiError
import com.pos.tax.reconciliation.ui.feature.cashbook.category
import com.pos.tax.reconciliation.ui.feature.cashbook.expense
import com.pos.tax.reconciliation.ui.feature.cashbook.fakeClock
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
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

/** M9-S2: validate, id UUIDv7 giữ qua thử lại, bấm đúp ra một lần gửi, mất mạng giữ dữ liệu, lỗi không lộ số dư. */
@OptIn(ExperimentalCoroutinesApi::class)
class ExpenseFormViewModelTest {

    private val getCategories = mockk<GetExpenseCategoriesUseCase>()
    private val getAccounts = mockk<GetCashbookAccountOptionsUseCase>()
    private val createExpense = mockk<CreateExpenseUseCase>()
    private val getExpense = mockk<GetExpenseUseCase>()
    private var now = NOW

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        now = NOW
        coEvery { getCategories(any(), any()) } returns AppResult.Success(listOf(category(), category("c9", "Mặt bằng")))
        coEvery { getAccounts(any()) } returns AppResult.Success(listOf(accountOption("a1", "Tiền mặt"), accountOption("a2", "VCB")))
        coEvery { createExpense(any()) } returns AppResult.Success(expense("e1", "PC000210"))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun handle(type: String = "EXPENSE") = SavedStateHandle(mapOf(ARG_EXPENSE_TYPE to type))

    private fun checker(vararg flags: String = arrayOf(Permissions.CASHBOOK_WRITE)) =
        PermissionChecker().apply { update(flags.toList(), canViewBalances = false, canManageExpenseCategories = false) }

    private fun vm(h: SavedStateHandle = handle(), perms: PermissionChecker = checker()) =
        ExpenseFormViewModel(h, perms, fakeClock { now }, getCategories, getAccounts, createExpense, getExpense)

    /** Điền đủ amount, danh mục, tài khoản. */
    private fun ExpenseFormViewModel.fill(amount: String = "1500000") {
        onEvent(ExpenseFormUiEvent.OnAmountChanged(amount))
        onEvent(ExpenseFormUiEvent.OnCategorySelected("c1"))
        onEvent(ExpenseFormUiEvent.OnAccountSelected("a1"))
    }

    private fun ExpenseFormViewModel.confirm() {
        onEvent(ExpenseFormUiEvent.OnSubmitClicked)
        onEvent(ExpenseFormUiEvent.OnConfirmSubmit)
    }

    // ---- Tải, rỗng, lỗi ----

    @Test
    fun `mo man hinh tai danh muc dung loai va tai khoan ACTIVE khong chon san khi co nhieu tai khoan`() {
        val vm = vm()
        val s = vm.uiState.value
        assertEquals(ExpenseType.EXPENSE, s.type)
        assertEquals(LoadState.Loaded, s.categoriesState)
        assertEquals(LoadState.Loaded, s.accountsState)
        assertEquals(2, s.categories.size)
        // Không đoán tài khoản mặc định khi chi tiền.
        assertNull(s.account)
        assertNull(s.category)
    }

    @Test
    fun `chi co mot tai khoan ACTIVE thi chon san`() {
        coEvery { getAccounts(any()) } returns AppResult.Success(listOf(accountOption("a1"), accountOption("a3", status = com.pos.tax.reconciliation.domain.model.account.AccountStatus.CLOSED)))
        assertEquals("a1", vm().uiState.value.account?.id)
    }

    @Test
    fun `phieu thu khac chi hien danh muc thu khac`() {
        coEvery { getCategories(ExpenseType.OTHER_INCOME, any()) } returns AppResult.Success(
            listOf(category("c5", "Thanh lý", ExpenseType.OTHER_INCOME), category("cx", "Lẫn loại chi"))
        )
        val s = vm(handle("OTHER_INCOME")).uiState.value
        assertEquals(ExpenseType.OTHER_INCOME, s.type)
        assertEquals(listOf("c5"), s.categories.map { it.id })
    }

    @Test
    fun `chua co danh muc thi rong kem CTA tao danh muc dung loai`() = runTest {
        coEvery { getCategories(any(), any()) } returns AppResult.Success(emptyList())
        val vm = vm(perms = PermissionChecker().apply { update(listOf(Permissions.CASHBOOK_WRITE), canViewBalances = true, canManageExpenseCategories = true) })
        assertEquals(LoadState.Loaded, vm.uiState.value.categoriesState)
        assertTrue(vm.uiState.value.categories.isEmpty())
        vm.uiEffect.test {
            vm.onEvent(ExpenseFormUiEvent.OnCreateCategoryClicked)
            assertEquals(ExpenseFormUiEffect.NavigateToCreateCategory(ExpenseType.EXPENSE), awaitItem())
        }
    }

    @Test
    fun `tai danh sach loi thi co trang thai loi va thu lai duoc`() {
        coEvery { getCategories(any(), any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        assertEquals(LoadState.Error, vm.uiState.value.categoriesState)
        assertFalse(vm.uiState.value.canSubmit)
        coEvery { getCategories(any(), any()) } returns AppResult.Success(listOf(category()))
        vm.onEvent(ExpenseFormUiEvent.OnRetryLoad)
        assertEquals(LoadState.Loaded, vm.uiState.value.categoriesState)
    }

    @Test
    fun `danh muc vua tao o man danh muc duoc tai lai va chon san`() {
        val vm = vm()
        coEvery { getCategories(any(), any()) } returns AppResult.Success(listOf(category(), category("c-new", "Vừa tạo")))
        vm.onEvent(ExpenseFormUiEvent.OnCategoryCreated("c-new"))
        assertEquals("c-new", vm.uiState.value.category?.id)
    }

    // ---- Nhập liệu ----

    @Test
    fun `so tien chi giu chu so bo so 0 dau va toi da 14 chu so`() {
        val vm = vm()
        vm.onEvent(ExpenseFormUiEvent.OnAmountChanged("1.500.000 đ"))
        assertEquals("1500000", vm.uiState.value.amountInput)
        vm.onEvent(ExpenseFormUiEvent.OnAmountChanged("abc"))
        assertEquals("", vm.uiState.value.amountInput)
        vm.onEvent(ExpenseFormUiEvent.OnAmountChanged("-5"))
        assertEquals("5", vm.uiState.value.amountInput)
        vm.onEvent(ExpenseFormUiEvent.OnAmountChanged("1,5"))
        assertEquals("15", vm.uiState.value.amountInput)
        vm.onEvent(ExpenseFormUiEvent.OnAmountChanged("000123"))
        assertEquals("123", vm.uiState.value.amountInput)
        vm.onEvent(ExpenseFormUiEvent.OnAmountChanged("123456789012345"))
        assertEquals(14, vm.uiState.value.amountInput.length)
    }

    @Test
    fun `vuot tran 10 nghin ty khoa Luu va 0 hoac rong cung khoa`() {
        val vm = vm()
        vm.onEvent(ExpenseFormUiEvent.OnCategorySelected("c1"))
        vm.onEvent(ExpenseFormUiEvent.OnAccountSelected("a1"))
        vm.onEvent(ExpenseFormUiEvent.OnAmountChanged("99999999999999"))
        assertTrue(vm.uiState.value.amountOverMax)
        assertFalse(vm.uiState.value.canSubmit)
        vm.onEvent(ExpenseFormUiEvent.OnAmountChanged("10000000000000"))
        assertFalse(vm.uiState.value.amountOverMax)
        assertTrue(vm.uiState.value.canSubmit)
        vm.onEvent(ExpenseFormUiEvent.OnAmountChanged("0"))
        assertFalse(vm.uiState.value.canSubmit)
        vm.onEvent(ExpenseFormUiEvent.OnAmountChanged(""))
        assertFalse(vm.uiState.value.canSubmit)
    }

    @Test
    fun `dong goi y neu ra viec con thieu dau tien`() {
        val vm = vm()
        assertEquals(R.string.m9_form_need_amount, vm.uiState.value.missingHint)
        vm.onEvent(ExpenseFormUiEvent.OnAmountChanged("1000"))
        assertEquals(R.string.m9_form_need_category, vm.uiState.value.missingHint)
        vm.onEvent(ExpenseFormUiEvent.OnCategorySelected("c1"))
        assertEquals(R.string.m9_form_need_account, vm.uiState.value.missingHint)
        vm.onEvent(ExpenseFormUiEvent.OnAccountSelected("a1"))
        assertNull(vm.uiState.value.missingHint)
    }

    @Test
    fun `nguoi nhan va ghi chu loc ky tu va gioi han do dai`() {
        val vm = vm()
        vm.onEvent(ExpenseFormUiEvent.OnRecipientChanged("EVN <Hà Nội> {x} \"y\"\n😀 & Co."))
        assertEquals("EVN Hà Nội x y & Co.", vm.uiState.value.recipient)
        vm.onEvent(ExpenseFormUiEvent.OnRecipientChanged("a".repeat(300)))
        assertEquals(255, vm.uiState.value.recipient.length)
        vm.onEvent(ExpenseFormUiEvent.OnNoteChanged("b".repeat(1200)))
        assertEquals(1000, vm.uiState.value.note.length)
    }

    // ---- Thời điểm ----

    @Test
    fun `thoi diem duoi 5 phut coi nhu Bay gio va khong gui expense_time`() = runTest {
        val vm = vm()
        vm.fill()
        vm.onEvent(ExpenseFormUiEvent.OnTimePicked(NOW - 4 * 60_000))
        vm.confirm()
        coVerify { createExpense(match { it.expenseTime == null }) }
    }

    @Test
    fun `thoi diem tu 5 phut tro len gui expense_time ISO`() = runTest {
        val picked = NOW - 6 * 60_000
        val vm = vm()
        vm.fill()
        vm.onEvent(ExpenseFormUiEvent.OnTimePicked(picked))
        vm.confirm()
        coVerify { createExpense(match { it.expenseTime == IsoDate.fromMillis(picked) }) }
    }

    @Test
    fun `thoi diem tuong lai hoac qua 30 ngay bi tu choi`() {
        val vm = vm()
        vm.onEvent(ExpenseFormUiEvent.OnTimePicked(NOW + 60_000))
        assertEquals(R.string.m9_form_time_err_future, vm.uiState.value.timeError)
        assertNull(vm.uiState.value.timeMillis)
        // 30 ngày lịch: 00:00 giờ VN của (hôm nay − 30) là mốc sớm nhất.
        val earliest = ExpenseTimeRules.earliestMillis(NOW)
        vm.onEvent(ExpenseFormUiEvent.OnTimePicked(earliest - 1))
        assertEquals(R.string.m9_form_err_time_range, vm.uiState.value.timeError)
        vm.onEvent(ExpenseFormUiEvent.OnTimePicked(earliest))
        assertEquals(earliest, vm.uiState.value.timeMillis)
        assertNull(vm.uiState.value.timeError)
        vm.onEvent(ExpenseFormUiEvent.OnResetTime)
        assertNull(vm.uiState.value.timeMillis)
    }

    @Test
    fun `moc som nhat la 0h giờ Viet Nam cua hom nay tru 30 ngay`() {
        // Hôm nay VN 2026-10-28 -> 2026-09-28 00:00 +07 = 2026-09-27T17:00:00Z
        assertEquals(IsoDate.toMillis("2026-09-27T17:00:00Z"), ExpenseTimeRules.earliestMillis(NOW))
        assertNull(ExpenseTimeRules.payloadTime(null, NOW))
        assertNull(ExpenseTimeRules.payloadTime(NOW - 299_999, NOW))
        assertNotNull(ExpenseTimeRules.payloadTime(NOW - 300_000, NOW))
    }

    // ---- Gửi, id, chống bấm đúp ----

    @Test
    fun `id UUIDv7 sinh mot lan va nam trong SavedStateHandle`() {
        val h = handle()
        val vm1 = vm(h)
        val id = h.get<String>("expenseRequestId")
        assertNotNull(id)
        assertEquals('7', id!![14])
        // Xoay màn hình: ViewModel mới với cùng SavedStateHandle dùng cùng id.
        vm(h)
        assertEquals(id, h.get<String>("expenseRequestId"))
        assertNotNull(vm1)
    }

    @Test
    fun `gui thanh cong dung payload cung id, bao Created va dat thong bao cho danh sach`() = runTest {
        val h = handle()
        val vm = vm(h)
        vm.fill()
        vm.onEvent(ExpenseFormUiEvent.OnRecipientChanged("  EVN   Hà Nội "))
        vm.onEvent(ExpenseFormUiEvent.OnNoteChanged("  Tiền điện tháng 10 \n"))
        vm.uiEffect.test {
            vm.confirm()
            assertEquals(ExpenseFormUiEffect.Created(PostedNotice("e1", "PC000210", 1_500_000, ExpenseType.EXPENSE)), awaitItem())
        }
        coVerify {
            createExpense(
                CreateExpenseParams(
                    id = h.get<String>("expenseRequestId")!!, categoryId = "c1", accountId = "a1", amount = 1_500_000,
                    expenseTime = null, recipientName = "EVN Hà Nội", description = "Tiền điện tháng 10"
                )
            )
        }
        assertFalse(vm.uiState.value.isSubmitting)
    }

    @Test
    fun `bam dup ra dung mot lan gui`() = runTest {
        coEvery { createExpense(any()) } coAnswers { delay(200); AppResult.Success(expense("e1", "PC000210")) }
        val vm = vm()
        vm.fill()
        vm.onEvent(ExpenseFormUiEvent.OnSubmitClicked)
        vm.onEvent(ExpenseFormUiEvent.OnConfirmSubmit)
        vm.onEvent(ExpenseFormUiEvent.OnConfirmSubmit)
        vm.onEvent(ExpenseFormUiEvent.OnConfirmSubmit)
        assertTrue(vm.uiState.value.isSubmitting)
        advanceUntilIdle()
        coVerify(exactly = 1) { createExpense(any()) }
    }

    @Test
    fun `mat mang truoc khi bam thi khong mo hop xac nhan va khong gui`() {
        val vm = vm()
        vm.fill()
        vm.onEvent(ExpenseFormUiEvent.OnConnectivityChanged(false))
        assertFalse(vm.uiState.value.canSubmit)
        vm.onEvent(ExpenseFormUiEvent.OnSubmitClicked)
        assertFalse(vm.uiState.value.showConfirm)
        assertEquals(R.string.m9_banner_offline, vm.uiState.value.blockHint)
        coVerify(exactly = 0) { createExpense(any()) }
        assertEquals("1500000", vm.uiState.value.amountInput) // dữ liệu giữ nguyên
    }

    @Test
    fun `thue bao chi doc khoa nut Luu kem goi y`() {
        val perms = checker()
        val vm = vm(perms = perms)
        vm.fill()
        assertTrue(vm.uiState.value.canSubmit)
        perms.setSubscriptionReadOnly(true)
        assertFalse(vm.uiState.value.canSubmit)
        assertEquals(R.string.m9_banner_read_only, vm.uiState.value.blockHint)
    }

    @Test
    fun `mat mang sau khi gui khoa o nhap, Thu lai gui dung payload va dung id`() = runTest {
        val sent = mutableListOf<CreateExpenseParams>()
        coEvery { createExpense(capture(sent)) } returns AppResult.Failure(AppError.Network())
        val h = handle()
        val vm = vm(h)
        vm.fill()
        // Thời điểm 4 phút trước: lần đầu coi là Bây giờ (không gửi expense_time).
        vm.onEvent(ExpenseFormUiEvent.OnTimePicked(NOW - 4 * 60_000))
        vm.confirm()
        val s = vm.uiState.value
        assertTrue(s.netError && s.inputsLocked && !s.isSubmitting && !s.showConfirm)
        assertEquals("1500000", s.amountInput) // giữ dữ liệu

        // Ô khóa: sửa nội dung bị bỏ qua.
        vm.onEvent(ExpenseFormUiEvent.OnAmountChanged("999"))
        assertEquals("1500000", vm.uiState.value.amountInput)

        // Đồng hồ trôi: nếu dựng lại payload thì lần này sẽ thành 7 phút và gửi expense_time. Payload phải giữ nguyên.
        now = NOW + 3 * 60_000
        coEvery { createExpense(capture(sent)) } returns AppResult.Success(expense("e1", "PC000210"))
        vm.uiEffect.test {
            vm.onEvent(ExpenseFormUiEvent.OnRetrySend)
            assertEquals(ExpenseFormUiEffect.Created(PostedNotice("e1", "PC000210", 1_500_000, ExpenseType.EXPENSE)), awaitItem())
        }
        assertEquals(2, sent.size)
        assertEquals(sent[0], sent[1])
        assertNull(sent[1].expenseTime)
        assertEquals(h.get<String>("expenseRequestId"), sent[1].id)
    }


    @Test
    fun `Sua noi dung sau mat mang ma phieu da duoc ghi thi hien nhu thanh cong`() = runTest {
        coEvery { createExpense(any()) } returns AppResult.Failure(AppError.Network())
        coEvery { getExpense(any()) } returns AppResult.Success(expense("e1", "PC000210"))
        val vm = vm()
        vm.fill()
        vm.confirm()
        vm.uiEffect.test {
            vm.onEvent(ExpenseFormUiEvent.OnEditAfterNetError)
            assertEquals(ExpenseFormUiEffect.Created(PostedNotice("e1", "PC000210", 1_500_000, ExpenseType.EXPENSE)), awaitItem())
        }
    }

    @Test
    fun `kiem tra phieu khi van mat mang giu khoi loi va bao can mang`() {
        coEvery { createExpense(any()) } returns AppResult.Failure(AppError.Network())
        coEvery { getExpense(any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.fill()
        vm.confirm()
        vm.onEvent(ExpenseFormUiEvent.OnEditAfterNetError)
        val s = vm.uiState.value
        assertTrue(s.netError && s.inputsLocked && s.checkOffline && !s.isChecking)
    }

    @Test
    fun `loi may chu 5xx coi la ket qua khong xac dinh nhu mat mang`() {
        coEvery { createExpense(any()) } returns AppResult.Failure(apiError("INTERNAL_ERROR", 500))
        val vm = vm()
        vm.fill()
        vm.confirm()
        assertTrue(vm.uiState.value.netError && vm.uiState.value.inputsLocked)
    }

    @Test
    fun `sau loi 4xx doi noi dung sinh id moi, khong doi thi giu id`() {
        coEvery { createExpense(any()) } returns AppResult.Failure(apiError(CashbookErrorCode.BALANCE_INSUFFICIENT))
        val h = handle()
        val vm = vm(h)
        vm.fill()
        val firstId = h.get<String>("expenseRequestId")
        vm.confirm()
        assertEquals(firstId, h.get<String>("expenseRequestId"))
        vm.onEvent(ExpenseFormUiEvent.OnAmountChanged("1000000"))
        assertNotEquals(firstId, h.get<String>("expenseRequestId"))
    }

    // ---- Mã lỗi → vị trí ----

    @Test
    fun `thieu so du bao duoi o So tien khong co con so nao va giu nguyen du lieu`() = runTest {
        coEvery { createExpense(any()) } returns AppResult.Failure(
            apiError(CashbookErrorCode.BALANCE_INSUFFICIENT, details = mapOf("required" to 5_000_001.0), message = "Số dư không đủ, thiếu 5000001")
        )
        val vm = vm()
        vm.fill()
        vm.uiEffect.test {
            vm.confirm()
            assertEquals(ExpenseFormUiEffect.FocusField(FormField.AMOUNT), awaitItem())
        }
        val s = vm.uiState.value
        assertEquals(R.string.m9_form_err_balance, s.amountError)
        assertTrue(s.accountHighlight)
        assertFalse(s.showConfirm) // lỗi hiện dưới ô, hộp xác nhận đã đóng
        assertNull(s.formErrorRes)
        assertEquals("1500000", s.amountInput)
        assertEquals("c1", s.category?.id)
        assertEquals("a1", s.account?.id)
        // Trạng thái chỉ chứa mã chuỗi cố định, không có số dư hay phần thiếu.
        assertFalse(s.toString().contains("5000001"))
        assertFalse(s.toString().contains("5.000.001"))
    }

    @Test
    fun `cac ma loi theo o`() {
        val cases = listOf(
            CashbookErrorCode.AMOUNT_INVALID to { s: ExpenseFormUiState -> s.amountError == R.string.m9_form_err_amount_invalid },
            CashbookErrorCode.TIME_OUT_OF_RANGE to { s: ExpenseFormUiState -> s.timeError == R.string.m9_form_err_time_range },
            CashbookErrorCode.CATEGORY_INACTIVE to { s: ExpenseFormUiState -> s.categoryError == R.string.m9_form_err_category_inactive && s.category == null },
            CashbookErrorCode.ACCOUNT_CLOSED to { s: ExpenseFormUiState -> s.accountError == R.string.m9_form_err_account_closed && s.account == null },
            CashbookErrorCode.NOT_FOUND to { s: ExpenseFormUiState -> s.formErrorRes == R.string.m9_form_err_not_found }
        )
        cases.forEach { (code, check) ->
            coEvery { createExpense(any()) } returns AppResult.Failure(apiError(code))
            val vm = vm()
            vm.fill()
            vm.confirm()
            assertTrue("mã $code", check(vm.uiState.value))
            assertFalse(vm.uiState.value.showConfirm)
            assertFalse(vm.uiState.value.isSubmitting)
        }
    }

    @Test
    fun `VALIDATION_FAILED chi vao dung o va tieu diem o dau tien`() = runTest {
        val details = mapOf("fields" to listOf(mapOf("field" to "recipient_name", "message" to "x"), mapOf("field" to "amount", "message" to "y")))
        coEvery { createExpense(any()) } returns AppResult.Failure(apiError(CashbookErrorCode.VALIDATION_FAILED, 400, details))
        val vm = vm()
        vm.fill()
        vm.uiEffect.test {
            vm.confirm()
            assertEquals(ExpenseFormUiEffect.FocusField(FormField.AMOUNT), awaitItem())
        }
        assertNotNull(vm.uiState.value.amountError)
        assertNotNull(vm.uiState.value.recipientError)
        assertNull(vm.uiState.value.formErrorRes)
    }

    @Test
    fun `DUPLICATE_REQUEST hien khoi loi, sinh id moi va co lien ket xem danh sach`() {
        coEvery { createExpense(any()) } returns AppResult.Failure(apiError(CashbookErrorCode.DUPLICATE_REQUEST, 409))
        val h = handle()
        val vm = vm(h)
        vm.fill()
        val firstId = h.get<String>("expenseRequestId")
        vm.confirm()
        assertEquals(R.string.m9_form_err_duplicate, vm.uiState.value.formErrorRes)
        assertTrue(vm.uiState.value.showDuplicateAction)
        assertNotEquals(firstId, h.get<String>("expenseRequestId"))
    }

    @Test
    fun `SUBSCRIPTION_READ_ONLY bat co chi doc, giu du lieu`() {
        val perms = checker()
        coEvery { createExpense(any()) } returns AppResult.Failure(apiError(CashbookErrorCode.SUBSCRIPTION_READ_ONLY, 403))
        val vm = vm(perms = perms)
        vm.fill()
        vm.confirm()
        assertTrue(perms.subscriptionReadOnly.value)
        assertTrue(vm.uiState.value.isReadOnly)
        assertEquals("1500000", vm.uiState.value.amountInput)
    }

    @Test
    fun `PERMISSION_DENIED thoat form`() = runTest {
        coEvery { createExpense(any()) } returns AppResult.Failure(apiError(CashbookErrorCode.PERMISSION_DENIED, 403))
        val vm = vm()
        vm.fill()
        vm.uiEffect.test {
            vm.confirm()
            assertEquals(ExpenseFormUiEffect.Close, awaitItem())
        }
    }

    // ---- Back ----

    @Test
    fun `Back khi da nhap hoi bo phieu, chua nhap thoat thang, dang gui thi bo qua`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(ExpenseFormUiEvent.OnBackPressed)
            assertEquals(ExpenseFormUiEffect.Close, awaitItem())
        }
        vm.onEvent(ExpenseFormUiEvent.OnAmountChanged("100"))
        vm.onEvent(ExpenseFormUiEvent.OnBackPressed)
        assertTrue(vm.uiState.value.showDiscard)
        vm.onEvent(ExpenseFormUiEvent.OnDiscardDismiss)
        assertFalse(vm.uiState.value.showDiscard)
    }

    @Test
    fun `Back khi dang gui bi bo qua`() {
        coEvery { createExpense(any()) } coAnswers { delay(500); AppResult.Success(expense()) }
        val vm = vm()
        vm.fill()
        vm.onEvent(ExpenseFormUiEvent.OnSubmitClicked)
        vm.onEvent(ExpenseFormUiEvent.OnConfirmSubmit)
        vm.onEvent(ExpenseFormUiEvent.OnBackPressed)
        assertFalse(vm.uiState.value.showDiscard)
        assertTrue(vm.uiState.value.isSubmitting)
    }

    // ---- CR-M9: không tạo hai phiếu khi yêu cầu gốc commit muộn ----

    @Test
    fun `404 mot lan chua du ket luan, hoi lai co gioi han roi mo khoa NHUNG GIU id`() = runTest {
        coEvery { createExpense(any()) } returns AppResult.Failure(AppError.Network())
        coEvery { getExpense(any()) } returns AppResult.Failure(apiError(CashbookErrorCode.NOT_FOUND, 404))
        val h = handle()
        val vm = vm(h)
        vm.fill()
        vm.confirm()
        val firstId = h.get<String>("expenseRequestId")

        vm.onEvent(ExpenseFormUiEvent.OnEditAfterNetError)
        // Lần kiểm tra đầu 404: vẫn khóa, đang chờ kiểm tra lại (chưa cho sửa ngay).
        assertTrue(vm.uiState.value.inputsLocked)
        assertTrue(vm.uiState.value.isChecking)
        advanceUntilIdle()
        coVerify(exactly = ExpenseFormViewModel.CHECK_ATTEMPTS) { getExpense(firstId!!) }
        assertFalse(vm.uiState.value.inputsLocked)
        assertFalse(vm.uiState.value.isChecking)

        // Đổi nội dung sau lần gửi không rõ kết quả: GIỮ id, để yêu cầu gốc commit muộn thì máy chủ trả 409.
        vm.onEvent(ExpenseFormUiEvent.OnAmountChanged("2000000"))
        assertEquals(firstId, h.get<String>("expenseRequestId"))
    }

    @Test
    fun `yeu cau goc commit muon, lan kiem tra thu hai thay phieu thi hien thanh cong, khong cho tao phieu thu hai`() = runTest {
        coEvery { createExpense(any()) } returns AppResult.Failure(AppError.Network())
        coEvery { getExpense(any()) } returnsMany listOf(
            AppResult.Failure(apiError(CashbookErrorCode.NOT_FOUND, 404)),
            AppResult.Success(expense("e1", "PC000210"))
        )
        val vm = vm()
        vm.fill()
        vm.confirm()
        vm.uiEffect.test {
            vm.onEvent(ExpenseFormUiEvent.OnEditAfterNetError)
            advanceUntilIdle()
            assertEquals(ExpenseFormUiEffect.Created(PostedNotice("e1", "PC000210", 1_500_000, ExpenseType.EXPENSE)), awaitItem())
        }
        coVerify(exactly = 1) { createExpense(any()) }
    }

    @Test
    fun `sua noi dung roi gui lai cung id bi 409 thi sinh id moi va bao xem danh sach`() = runTest {
        coEvery { createExpense(any()) } returns AppResult.Failure(AppError.Network())
        coEvery { getExpense(any()) } returns AppResult.Failure(apiError(CashbookErrorCode.NOT_FOUND, 404))
        val h = handle()
        val vm = vm(h)
        vm.fill()
        vm.confirm()
        val firstId = h.get<String>("expenseRequestId")
        vm.onEvent(ExpenseFormUiEvent.OnEditAfterNetError)
        advanceUntilIdle()
        vm.onEvent(ExpenseFormUiEvent.OnAmountChanged("2000000"))
        val sent = mutableListOf<CreateExpenseParams>()
        coEvery { createExpense(capture(sent)) } returns AppResult.Failure(apiError(CashbookErrorCode.DUPLICATE_REQUEST, 409))
        vm.confirm()
        assertEquals(firstId, sent.single().id) // cùng id: nhờ vậy máy chủ mới chặn được phiếu thứ hai
        assertEquals(R.string.m9_form_err_duplicate, vm.uiState.value.formErrorRes)
        assertTrue(vm.uiState.value.showDuplicateAction)
        assertNotEquals(firstId, h.get<String>("expenseRequestId"))
    }

    // ---- CR-M9-01: giữ bản nháp khi tiến trình bị thu hồi ----

    @Test
    fun `ban nhap luu trong SavedStateHandle va khoi phuc o ViewModel moi`() {
        val h = handle()
        val vm1 = vm(h)
        vm1.fill("1500000")
        vm1.onEvent(ExpenseFormUiEvent.OnRecipientChanged("EVN"))
        vm1.onEvent(ExpenseFormUiEvent.OnNoteChanged("Tháng 10"))
        vm1.onEvent(ExpenseFormUiEvent.OnTimePicked(NOW - 10 * 60_000))
        val draft = h.get<ExpenseFormDraft>(ExpenseFormViewModel.KEY_DRAFT)!!
        assertEquals("1500000", draft.amountInput)
        assertEquals("c1", draft.categoryId)
        assertEquals("a1", draft.accountId)

        // Tiến trình bị thu hồi: ViewModel mới dựng lại từ cùng SavedStateHandle.
        val s = vm(h).uiState.value
        assertEquals("1500000", s.amountInput)
        assertEquals("c1", s.category?.id)
        assertEquals("a1", s.account?.id)
        assertEquals(NOW - 10 * 60_000, s.timeMillis)
        assertEquals("EVN", s.recipient)
        assertEquals("Tháng 10", s.note)
    }

    @Test
    fun `thu hoi tien trinh khi dang o trang thai mat mang giu khoa va Thu lai gui dung payload cung id`() = runTest {
        val sent = mutableListOf<CreateExpenseParams>()
        coEvery { createExpense(capture(sent)) } returns AppResult.Failure(AppError.Network())
        val h = handle()
        val vm1 = vm(h)
        vm1.fill()
        vm1.confirm()
        assertTrue(vm1.uiState.value.netError)

        val vm2 = vm(h) // tiến trình mới
        assertTrue(vm2.uiState.value.netError && vm2.uiState.value.inputsLocked)
        coEvery { createExpense(capture(sent)) } returns AppResult.Success(expense("e1", "PC000210"))
        vm2.uiEffect.test {
            vm2.onEvent(ExpenseFormUiEvent.OnRetrySend)
            awaitItem()
        }
        assertEquals(2, sent.size)
        assertEquals(sent[0], sent[1])
    }

    @Test
    fun `thu hoi tien trinh giua luc dang gui coi nhu ket qua khong xac dinh`() {
        val h = handle()
        h[ExpenseFormViewModel.KEY_DRAFT] = ExpenseFormDraft(
            amountInput = "1500000", categoryId = "c1", accountId = "a1", inFlight = true,
            lastPayload = DraftPayload("c1", "a1", 1_500_000, null, null, null)
        )
        val s = vm(h).uiState.value
        assertTrue(s.netError && s.inputsLocked)
        assertFalse(s.isSubmitting)
    }

    @Test
    fun `ghi xong thi xoa ban nhap`() = runTest {
        val h = handle()
        val vm = vm(h)
        vm.fill()
        vm.uiEffect.test {
            vm.confirm()
            awaitItem()
        }
        assertNull(h.get<ExpenseFormDraft>(ExpenseFormViewModel.KEY_DRAFT))
    }

    // ---- Quyền gợi ý ----

    @Test
    fun `CTA tao danh muc chi cho nguoi co can_manage_expense_categories`() = runTest {
        coEvery { getCategories(any(), any()) } returns AppResult.Success(emptyList())
        val staff = vm()
        assertFalse(staff.uiState.value.canManageCategories)
        staff.uiEffect.test {
            staff.onEvent(ExpenseFormUiEvent.OnCreateCategoryClicked)
            expectNoEvents() // STAFF được cấp không tạo được danh mục
        }
        val manager = PermissionChecker().apply {
            update(listOf(Permissions.CASHBOOK_WRITE), canViewBalances = true, canManageExpenseCategories = true)
        }
        val vm = vm(perms = manager)
        assertTrue(vm.uiState.value.canManageCategories)
        vm.uiEffect.test {
            vm.onEvent(ExpenseFormUiEvent.OnCreateCategoryClicked)
            assertEquals(ExpenseFormUiEffect.NavigateToCreateCategory(ExpenseType.EXPENSE), awaitItem())
        }
    }

    @Test
    fun `goi y tao tai khoan chi cho ADMIN account manage`() {
        assertFalse(vm().uiState.value.canManageAccounts)
        val admin = PermissionChecker().apply { update(listOf(Permissions.CASHBOOK_WRITE, Permissions.ACCOUNT_MANAGE)) }
        assertTrue(vm(perms = admin).uiState.value.canManageAccounts)
    }

    // ---- Nâng cấp thị giác: chip "Hôm qua" ----

    @Test
    fun `chip Hom qua dat thoi diem bang hom qua cung gio phut va nam trong 30 ngay`() {
        val vm = vm()
        vm.onEvent(ExpenseFormUiEvent.OnPickYesterday)
        val picked = vm.uiState.value.timeMillis
        assertEquals(ExpenseTimeRules.yesterdayAtNow(NOW), picked)
        assertTrue(ExpenseTimeRules.isInRange(picked!!, NOW))
        assertEquals(null, vm.uiState.value.timeError)
    }

    @Test
    fun `yesterdayAtNow cat ve phut va lui dung mot ngay`() {
        val now = 1_800_000_123_456L
        val y = ExpenseTimeRules.yesterdayAtNow(now)
        assertEquals(0L, y % 60_000L)
        assertTrue(now - y in 86_400_000L..(86_400_000L + 60_000L))
    }
}

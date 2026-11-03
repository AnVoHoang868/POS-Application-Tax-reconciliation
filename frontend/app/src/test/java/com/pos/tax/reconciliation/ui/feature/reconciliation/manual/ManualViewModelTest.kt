package com.pos.tax.reconciliation.ui.feature.reconciliation.manual

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnParams
import com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnResult
import com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnType
import com.pos.tax.reconciliation.domain.model.reconciliation.ProcessingStatus
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.domain.model.reconciliation.RelatedPayment
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountsUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.CreateManualBankTransactionUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.GetReconDetailUseCase
import com.pos.tax.reconciliation.ui.feature.reconciliation.apiErr
import com.pos.tax.reconciliation.ui.feature.reconciliation.bankAccount
import com.pos.tax.reconciliation.ui.feature.reconciliation.manualResult
import com.pos.tax.reconciliation.ui.feature.reconciliation.reconDetail
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.AccountsLoad
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * M10-S5 nhập tay: kiểm hợp lệ tại chỗ, hộp xác nhận, id UUIDv7 giữ qua thử lại và xoay màn, kết quả khớp, replayed, các mã
 * lỗi, mất mạng giữa chừng, chống bấm đúp, ẩn theo quyền, chỉ đọc, mất mạng.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ManualViewModelTest {

    private val getAccounts = mockk<GetAccountsUseCase>()
    private val create = mockk<CreateManualBankTransactionUseCase>()
    private val getDetail = mockk<GetReconDetailUseCase>()
    private val clock = mockk<AppClock>()
    private val checker = PermissionChecker()
    private val calls = mutableListOf<ManualTxnParams>()

    // 2026-11-03 05:00:00 giờ Việt Nam
    private val now = IsoDate.toMillis("2026-11-02T22:00:00Z")!!

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { clock.nowMillis() } returns now
        checker.update(listOf(Permissions.RECONCILIATION_MANAGE, Permissions.ACCOUNT_MANAGE))
        coEvery { getAccounts(any(), any()) } returns AppResult.Success(listOf(bankAccount("acc-1")))
        coEvery { create(any()) } answers {
            calls += firstArg<ManualTxnParams>()
            AppResult.Success(manualResult())
        }
        coEvery { getDetail(any()) } returns AppResult.Success(
            reconDetail(related = RelatedPayment("pay-1", "inv-1", "HD-0001", "COMPLETED", "PTK", 279_000L, "CONFIRMED"))
        )
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(handle: SavedStateHandle = SavedStateHandle()) =
        ManualViewModel(handle, checker, clock, getAccounts, create, getDetail)

    private fun ManualViewModel.fillCredit(amount: String = "279000", desc: String = "PTK7M2Q9XR thanh toan") {
        onEvent(ManualUiEvent.OnAmountChanged(amount))
        onEvent(ManualUiEvent.OnDescriptionChanged(desc))
    }

    private fun ManualViewModel.save() {
        onEvent(ManualUiEvent.OnSubmitClicked)
        onEvent(ManualUiEvent.OnConfirmSubmit)
    }

    private val ManualViewModel.s get() = uiState.value

    // ------------------------------------------------------------ tải tài khoản và điều kiện gửi

    @Test
    fun `chi co mot tai khoan BANK thi chon san, co nhieu thi de trong`() = runTest {
        val one = vm()
        assertEquals(AccountsLoad.READY, one.s.accountsLoad)
        assertEquals("acc-1", one.s.selectedAccountId)

        coEvery { getAccounts(any(), any()) } returns AppResult.Success(listOf(bankAccount("a"), bankAccount("b", "Vietcombank")))
        val two = vm()
        assertNull(two.s.selectedAccountId)
        two.onEvent(ManualUiEvent.OnAmountChanged("1000"))
        assertEquals(ManualHint.ACCOUNT, two.s.hint)
        two.onEvent(ManualUiEvent.OnOpenAccountSheet)
        assertEquals(ManualSheet.ACCOUNT, two.s.sheet)
        two.onEvent(ManualUiEvent.OnAccountSelected("b"))
        assertEquals("b", two.s.selectedAccountId)
        assertNull(two.s.sheet)
    }

    @Test
    fun `dang tai tai khoan, loi tai, khong co tai khoan BANK`() = runTest {
        val gate = CompletableDeferred<AppResult<List<Account>>>()
        coEvery { getAccounts(any(), any()) } coAnswers { gate.await() }
        val loading = vm()
        assertEquals(AccountsLoad.LOADING, loading.s.accountsLoad)
        assertEquals(ManualHint.LOADING_ACCOUNTS, loading.s.hint)
        gate.complete(AppResult.Success(emptyList()))
        assertEquals(AccountsLoad.READY, loading.s.accountsLoad)
        assertEquals(ManualHint.NO_ACCOUNT, loading.s.hint)
        assertFalse(loading.s.canSubmit)

        coEvery { getAccounts(any(), any()) } returns AppResult.Failure(AppError.Network())
        val failed = vm()
        assertEquals(AccountsLoad.ERROR, failed.s.accountsLoad)
        coEvery { getAccounts(any(), any()) } returns AppResult.Success(listOf(bankAccount()))
        failed.onEvent(ManualUiEvent.OnRetryAccounts)
        assertEquals(AccountsLoad.READY, failed.s.accountsLoad)
        assertEquals("acc-1", failed.s.selectedAccountId)
    }

    @Test
    fun `nut luu mo khi thieu so tien, noi dung (tien vao), khong can noi dung khi tien ra`() = runTest {
        val vm = vm()
        assertEquals(ManualHint.AMOUNT, vm.s.hint)
        assertFalse(vm.s.canSubmit)
        vm.onEvent(ManualUiEvent.OnAmountChanged("0"))
        assertEquals(ManualHint.AMOUNT, vm.s.hint)
        vm.onEvent(ManualUiEvent.OnAmountChanged("279000"))
        assertEquals(ManualHint.DESCRIPTION, vm.s.hint)
        vm.onEvent(ManualUiEvent.OnDescriptionChanged("   "))
        assertFalse(vm.s.canSubmit)
        vm.onEvent(ManualUiEvent.OnDescriptionChanged("PTK7M2Q9XR"))
        assertNull(vm.s.hint)
        assertTrue(vm.s.canSubmit)
        vm.onEvent(ManualUiEvent.OnDescriptionChanged(""))
        vm.onEvent(ManualUiEvent.OnTypeSelected(ManualTxnType.DEBIT))
        assertTrue(vm.s.canSubmit)
    }

    @Test
    fun `so tien chi chu so, tran 10 nghin ty chan nut luu va hien loi`() = runTest {
        val vm = vm()
        vm.onEvent(ManualUiEvent.OnAmountChanged("-1.5abc0"))
        assertEquals("150", vm.s.amountInput)
        vm.onEvent(ManualUiEvent.OnAmountChanged("10000000000001"))
        assertTrue(vm.s.amountOverMax)
        assertEquals(ManualHint.AMOUNT, vm.s.hint)
        vm.onEvent(ManualUiEvent.OnAmountChanged("10000000000000"))
        assertFalse(vm.s.amountOverMax)
        assertEquals(10_000_000_000_000L, vm.s.amount)
        vm.onEvent(ManualUiEvent.OnAmountChanged("9".repeat(20)))
        assertEquals(14, vm.s.amountInput.length)
    }

    @Test
    fun `thoi diem truoc 2020 hoac qua now cong 5 phut bi chan, hop le thi nhan`() = runTest {
        val vm = vm()
        vm.onEvent(ManualUiEvent.OnOpenTimePicker)
        assertEquals(ManualSheet.DATE_TIME, vm.s.sheet)
        vm.onEvent(ManualUiEvent.OnTimePicked(ManualTxnRules.MIN_TIME_MILLIS - 1))
        assertEquals(R.string.recon_man_time_err_old, vm.s.errors[ManualField.TIME])
        assertNull(vm.s.timeMillis)
        vm.onEvent(ManualUiEvent.OnTimePicked(now + 5 * 60_000L + 1))
        assertEquals(R.string.recon_man_time_err_future, vm.s.errors[ManualField.TIME])
        val ok = now - 3_600_000L
        vm.onEvent(ManualUiEvent.OnTimePicked(ok))
        assertEquals(ok, vm.s.timeMillis)
        assertNull(vm.s.errors[ManualField.TIME])
        assertNull(vm.s.sheet)
        vm.onEvent(ManualUiEvent.OnResetTime)
        assertNull(vm.s.timeMillis)
    }

    // ------------------------------------------------------------ gửi thành công

    @Test
    fun `bam Luu chi mo hop xac nhan, chua goi may chu`() = runTest {
        val vm = vm()
        vm.fillCredit()
        vm.onEvent(ManualUiEvent.OnSubmitClicked)
        assertTrue(vm.s.showConfirm)
        coVerify(exactly = 0) { create(any()) }
        vm.onEvent(ManualUiEvent.OnConfirmDismiss)
        assertFalse(vm.s.showConfirm)
        coVerify(exactly = 0) { create(any()) }
    }

    @Test
    fun `tien vao thanh cong - payload dung, id UUIDv7, ket qua da khop co ma hoa don, xoa du lieu doi tac`() = runTest {
        val handle = SavedStateHandle()
        val vm = vm(handle)
        vm.fillCredit(desc = "  PTK7M2Q9XR thanh toan  ")
        vm.onEvent(ManualUiEvent.OnSourceIdChanged(" FT 2603 "))
        vm.onEvent(ManualUiEvent.OnCounterpartyNameChanged("  Nguyen   Van A "))
        vm.onEvent(ManualUiEvent.OnCounterpartyAccountChanged("0123-456 789"))
        vm.save()

        val p = calls.single()
        assertEquals(handle.get<String>(ManualViewModel.KEY_REQUEST_ID), p.id)
        assertTrue(Regex("^[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$").matches(p.id))
        assertEquals("acc-1", p.accountId)
        assertEquals("2026-11-03T05:00:00+07:00", p.transactionTimeIso)
        assertEquals(279_000L, p.amount)
        assertEquals(ManualTxnType.CREDIT, p.type)
        assertEquals("PTK7M2Q9XR thanh toan", p.description)
        assertEquals("FT2603", p.sourceTransactionId)
        assertEquals("Nguyen Van A", p.counterpartyName)
        assertEquals("0123456789", p.counterpartyAccount)

        val s = vm.s
        assertFalse(s.isSubmitting)
        assertFalse(s.showConfirm)
        val result = s.result!!
        assertEquals(ReconResult.MATCHED, result.result.reconciliation?.result)
        assertEquals("HD-0001", result.invoiceCode)
        // Không hiển thị lại: số tài khoản đối tác, tên và nội dung bị xóa khỏi trạng thái sau khi gửi.
        assertEquals("", s.counterpartyAccount)
        assertEquals("", s.counterpartyName)
        assertEquals("", s.description)
        assertNull(handle.get<ManualDraft>(ManualViewModel.KEY_DRAFT))
    }

    @Test
    fun `tien ra thanh cong - khong doi soat, khong tra hoa don`() = runTest {
        coEvery { create(any()) } answers {
            calls += firstArg<ManualTxnParams>()
            AppResult.Success(manualResult(type = ManualTxnType.DEBIT, result = null))
        }
        val vm = vm()
        vm.onEvent(ManualUiEvent.OnTypeSelected(ManualTxnType.DEBIT))
        vm.onEvent(ManualUiEvent.OnAmountChanged("50000"))
        vm.save()
        val result = vm.s.result!!
        assertEquals(ManualTxnType.DEBIT, result.result.type)
        assertNull(result.result.reconciliation)
        assertNull(result.invoiceCode)
        coVerify(exactly = 0) { getDetail(any()) }
        assertNull(calls.single().description)
    }

    @Test
    fun `chua khop, thieu, thua tien - can xu ly, khong tra hoa don khi chua khop`() = runTest {
        coEvery { create(any()) } returns AppResult.Success(
            manualResult(result = ReconResult.UNMATCHED, status = ProcessingStatus.UNHANDLED)
        )
        val vm = vm()
        vm.fillCredit()
        vm.save()
        assertTrue(vm.s.result!!.result.reconciliation!!.needsAction)
        assertNull(vm.s.result!!.invoiceCode)
        coVerify(exactly = 0) { getDetail(any()) }
        vm.uiEffect.test {
            vm.onEvent(ManualUiEvent.OnResultResolve)
            assertEquals(ManualUiEffect.NavigateToDetail("rec-1"), awaitItem())
        }
    }

    @Test
    fun `da khop tu dong thi khong can xu ly`() {
        val matched = manualResult(result = ReconResult.MATCHED, status = ProcessingStatus.RESOLVED).reconciliation!!
        assertFalse(matched.needsAction)
        assertTrue(manualResult(result = ReconResult.UNDERPAID, status = ProcessingStatus.UNHANDLED).reconciliation!!.needsAction)
        assertTrue(manualResult(result = ReconResult.OVERPAID, status = ProcessingStatus.UNHANDLED).reconciliation!!.needsAction)
    }

    @Test
    fun `replayed true - hien ket qua va co co replayed`() = runTest {
        coEvery { create(any()) } returns AppResult.Success(manualResult(replayed = true))
        val vm = vm()
        vm.fillCredit()
        vm.save()
        assertTrue(vm.s.result!!.result.replayed)
    }

    @Test
    fun `tra cuu hoa don loi thi van hien ket qua, chi khong co ma hoa don`() = runTest {
        coEvery { getDetail(any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.fillCredit()
        vm.save()
        assertNotNull(vm.s.result)
        assertNull(vm.s.result!!.invoiceCode)
    }

    // ------------------------------------------------------------ chống gửi lặp

    @Test
    fun `bam dup khi dang gui chi goi mot lan`() = runTest {
        val gate = CompletableDeferred<AppResult<ManualTxnResult>>()
        coEvery { create(any()) } coAnswers { calls += firstArg<ManualTxnParams>(); gate.await() }
        val vm = vm()
        vm.fillCredit()
        vm.onEvent(ManualUiEvent.OnSubmitClicked)
        vm.onEvent(ManualUiEvent.OnConfirmSubmit)
        assertTrue(vm.s.isSubmitting)
        vm.onEvent(ManualUiEvent.OnConfirmSubmit)
        vm.onEvent(ManualUiEvent.OnSubmitClicked)
        vm.onEvent(ManualUiEvent.OnRetrySend)
        assertEquals(1, calls.size)
        // Đang gửi: ô khóa, Back bị bỏ qua, nút lưu ở trạng thái đang tải.
        vm.onEvent(ManualUiEvent.OnAmountChanged("1"))
        assertEquals("279000", vm.s.amountInput)
        vm.onEvent(ManualUiEvent.OnBackPressed)
        assertFalse(vm.s.showDiscard)
        gate.complete(AppResult.Success(manualResult()))
        assertNotNull(vm.s.result)
        assertEquals(1, calls.size)
    }

    @Test
    fun `mat mang giua chung - chua ro da ghi chua, khoa o, Thu lai dung cung id va cung payload`() = runTest {
        val handle = SavedStateHandle()
        var attempt = 0
        coEvery { create(any()) } answers {
            calls += firstArg<ManualTxnParams>()
            if (++attempt == 1) AppResult.Failure(AppError.Network()) else AppResult.Success(manualResult(replayed = true))
        }
        val vm = vm(handle)
        vm.fillCredit()
        vm.save()
        assertEquals(ManualIssue.UNKNOWN_OUTCOME, vm.s.formIssue)
        assertTrue(vm.s.inputsLocked)
        assertTrue(vm.s.canRetry)
        assertFalse(vm.s.canSubmit)
        assertFalse(vm.s.showConfirm)
        // Ô bị khóa: sửa nội dung không có tác dụng.
        vm.onEvent(ManualUiEvent.OnAmountChanged("1"))
        assertEquals("279000", vm.s.amountInput)

        vm.onEvent(ManualUiEvent.OnRetrySend)
        assertEquals(2, calls.size)
        assertEquals(calls[0], calls[1])
        assertEquals(calls[0].id, handle.get<String>(ManualViewModel.KEY_REQUEST_ID))
        assertTrue(vm.s.result!!.result.replayed)
        assertFalse(vm.s.inputsLocked)
        assertNull(vm.s.formIssue)
    }

    @Test
    fun `thu lai giu nguyen gio Bay gio cua lan gui dau du dong ho da tien`() = runTest {
        var attempt = 0
        coEvery { create(any()) } answers {
            calls += firstArg<ManualTxnParams>()
            if (++attempt == 1) AppResult.Failure(apiErr("INTERNAL_ERROR", 500)) else AppResult.Success(manualResult())
        }
        val vm = vm()
        vm.fillCredit()
        vm.save()
        every { clock.nowMillis() } returns now + 120_000L
        vm.onEvent(ManualUiEvent.OnRetrySend)
        assertEquals("2026-11-03T05:00:00+07:00", calls[1].transactionTimeIso)
        assertEquals(calls[0], calls[1])
    }

    @Test
    fun `xoay man hinh va tien trinh bi thu hoi - giu id, du lieu va trang thai khoa, khong khoi phuc tai khoan doi tac`() = runTest {
        val handle = SavedStateHandle()
        coEvery { create(any()) } answers {
            calls += firstArg<ManualTxnParams>()
            AppResult.Failure(AppError.Network())
        }
        val first = vm(handle)
        first.fillCredit()
        first.onEvent(ManualUiEvent.OnCounterpartyNameChanged("Tran B"))
        first.onEvent(ManualUiEvent.OnCounterpartyAccountChanged("9876543210"))
        first.save()
        val id = handle.get<String>(ManualViewModel.KEY_REQUEST_ID)!!
        assertEquals(id, calls[0].id)

        val restored = vm(handle)
        val s = restored.s
        assertEquals("279000", s.amountInput)
        assertEquals("PTK7M2Q9XR thanh toan", s.description)
        assertEquals("Tran B", s.counterpartyName)
        assertEquals("", s.counterpartyAccount)
        assertTrue(s.inputsLocked)
        assertEquals(ManualIssue.UNKNOWN_OUTCOME, s.formIssue)
        assertEquals("acc-1", s.selectedAccountId)

        coEvery { create(any()) } answers {
            calls += firstArg<ManualTxnParams>()
            AppResult.Success(manualResult(replayed = true))
        }
        restored.onEvent(ManualUiEvent.OnRetrySend)
        assertEquals(id, calls.last().id)
        assertEquals(calls[0].amount, calls.last().amount)
        assertEquals(calls[0].transactionTimeIso, calls.last().transactionTimeIso)
        assertNotNull(restored.s.result)
    }

    @Test
    fun `id chi sinh mot lan khi mo man, moi lan mo man la id khac`() = runTest {
        val h1 = SavedStateHandle()
        val h2 = SavedStateHandle()
        vm(h1)
        vm(h2)
        val id1 = h1.get<String>(ManualViewModel.KEY_REQUEST_ID)
        assertNotNull(id1)
        assertNotEquals(id1, h2.get<String>(ManualViewModel.KEY_REQUEST_ID))
        vm(h1)
        assertEquals(id1, h1.get<String>(ManualViewModel.KEY_REQUEST_ID))
    }

    // ------------------------------------------------------------ các mã lỗi

    private fun failWith(error: AppError) {
        coEvery { create(any()) } answers {
            calls += firstArg<ManualTxnParams>()
            AppResult.Failure(error)
        }
    }

    @Test
    fun `409 SOURCE_ID_EXISTS - loi duoi o Ma giao dich, con tro ve o do, sua thi sinh id moi`() = runTest {
        val handle = SavedStateHandle()
        failWith(apiErr("DUPLICATE_REQUEST", 409, mapOf("reason" to "SOURCE_ID_EXISTS")))
        val vm = vm(handle)
        vm.fillCredit()
        vm.onEvent(ManualUiEvent.OnSourceIdChanged("FT1"))
        val firstId = handle.get<String>(ManualViewModel.KEY_REQUEST_ID)
        vm.uiEffect.test {
            vm.save()
            assertEquals(ManualUiEffect.FocusField(ManualField.SOURCE_ID), awaitItem())
        }
        assertEquals(R.string.recon_man_err_srcid_exists, vm.s.errors[ManualField.SOURCE_ID])
        assertFalse(vm.s.inputsLocked)
        assertFalse(vm.s.showConfirm)
        assertEquals("FT1", vm.s.sourceId)

        coEvery { create(any()) } answers { calls += firstArg<ManualTxnParams>(); AppResult.Success(manualResult()) }
        vm.onEvent(ManualUiEvent.OnSourceIdChanged("FT2"))
        assertNull(vm.s.errors[ManualField.SOURCE_ID])
        vm.save()
        assertEquals(2, calls.size)
        assertEquals(firstId, calls[0].id)
        assertNotEquals(firstId, calls[1].id)
        assertEquals("FT2", calls[1].sourceTransactionId)
    }

    @Test
    fun `409 IMPORT_IN_PROGRESS - khoi loi co Thu lai, thu lai dung cung id`() = runTest {
        failWith(apiErr("IMPORT_IN_PROGRESS", 409))
        val vm = vm()
        vm.fillCredit()
        vm.save()
        assertEquals(ManualIssue.IMPORT_IN_PROGRESS, vm.s.formIssue)
        assertTrue(vm.s.canRetry)
        assertFalse(vm.s.inputsLocked)
        coEvery { create(any()) } answers { calls += firstArg<ManualTxnParams>(); AppResult.Success(manualResult()) }
        vm.onEvent(ManualUiEvent.OnRetrySend)
        assertEquals(calls[0], calls[1])
        assertNotNull(vm.s.result)
    }

    @Test
    fun `503 OPERATION_TIMEOUT va ma la 429 409 503 deu co thong bao chung kem Thu lai`() = runTest {
        failWith(apiErr("OPERATION_TIMEOUT", 503))
        val a = vm()
        a.fillCredit()
        a.save()
        assertEquals(ManualIssue.TIMEOUT, a.s.formIssue)
        assertTrue(a.s.canRetry)

        failWith(apiErr("IMPORT_STORE_BUSY", 429))
        val b = vm()
        b.fillCredit()
        b.save()
        assertEquals(ManualIssue.BUSY, b.s.formIssue)
        assertTrue(b.s.canRetry)
        assertFalse(b.s.inputsLocked)

        failWith(apiErr("SOMETHING_NEW", 409))
        val c = vm()
        c.fillCredit()
        c.save()
        assertEquals(ManualIssue.BUSY, c.s.formIssue)
        assertTrue(c.s.canRetry)
    }

    @Test
    fun `409 DUPLICATE_REQUEST cung id khac noi dung - khoi loi, khong Thu lai, sinh id moi`() = runTest {
        val handle = SavedStateHandle()
        failWith(apiErr("DUPLICATE_REQUEST", 409, mapOf("id" to "x")))
        val vm = vm(handle)
        vm.fillCredit()
        val before = handle.get<String>(ManualViewModel.KEY_REQUEST_ID)
        vm.save()
        assertEquals(ManualIssue.DUPLICATE_ID, vm.s.formIssue)
        assertFalse(vm.s.canRetry)
        assertNotEquals(before, handle.get<String>(ManualViewModel.KEY_REQUEST_ID))
        vm.uiEffect.test {
            vm.onEvent(ManualUiEvent.OnGoHubClicked)
            assertEquals(ManualUiEffect.Close, awaitItem())
        }
    }

    @Test
    fun `400 VALIDATION_FAILED - loi duoi tung o, con tro ve o dau tien theo thu tu man hinh`() = runTest {
        failWith(
            apiErr(
                "VALIDATION_FAILED", 400,
                mapOf("fields" to listOf(mapOf("field" to "body.description"), mapOf("field" to "body.amount")))
            )
        )
        val vm = vm()
        vm.fillCredit()
        vm.uiEffect.test {
            vm.save()
            assertEquals(ManualUiEffect.FocusField(ManualField.AMOUNT), awaitItem())
        }
        assertEquals(setOf(ManualField.AMOUNT, ManualField.DESCRIPTION), vm.s.errors.keys)
        assertNull(vm.s.formIssue)
        assertEquals("279000", vm.s.amountInput)
    }

    @Test
    fun `422 IMPORT_ACCOUNT_NOT_BANK - loi duoi o Tai khoan, bo chon, tai lai danh sach`() = runTest {
        failWith(apiErr("IMPORT_ACCOUNT_NOT_BANK", 422))
        val vm = vm()
        vm.fillCredit()
        coEvery { getAccounts(any(), any()) } returns AppResult.Success(listOf(bankAccount("a"), bankAccount("b")))
        vm.uiEffect.test {
            vm.save()
            assertEquals(ManualUiEffect.FocusField(ManualField.ACCOUNT), awaitItem())
        }
        assertEquals(R.string.recon_man_err_account_not_bank, vm.s.errors[ManualField.ACCOUNT])
        assertNull(vm.s.selectedAccountId)
        assertEquals(2, vm.s.accounts.size)
    }

    @Test
    fun `404 tai khoan - khoi loi khong tim thay, tai lai danh sach`() = runTest {
        failWith(apiErr("NOT_FOUND", 404))
        val vm = vm()
        vm.fillCredit()
        vm.save()
        assertEquals(ManualIssue.NOT_FOUND, vm.s.formIssue)
        assertFalse(vm.s.canRetry)
        coVerify(exactly = 2) { getAccounts(any(), any()) }
    }

    @Test
    fun `403 SUBSCRIPTION_READ_ONLY bat bieu ngu chi doc va khoa nut luu`() = runTest {
        failWith(apiErr("SUBSCRIPTION_READ_ONLY", 403))
        val vm = vm()
        vm.fillCredit()
        vm.save()
        assertTrue(vm.s.isReadOnly)
        assertTrue(checker.subscriptionReadOnly.value)
        assertFalse(vm.s.canSubmit)
        assertEquals(ManualHint.EXPIRED, vm.s.hint)
    }

    @Test
    fun `403 ENTITLEMENT_REQUIRED thay man bang goi khong ho tro, PERMISSION_DENIED dong man`() = runTest {
        failWith(apiErr("ENTITLEMENT_REQUIRED", 403))
        val a = vm()
        a.fillCredit()
        a.save()
        assertTrue(a.s.planUnsupported)
        assertFalse(a.s.canSubmit)

        failWith(apiErr("PERMISSION_DENIED", 403))
        val b = vm()
        b.fillCredit()
        b.uiEffect.test {
            b.save()
            assertEquals(ManualUiEffect.Close, awaitItem())
        }
    }

    // ------------------------------------------------------------ quyền, chỉ đọc, mất mạng

    @Test
    fun `khong co reconciliation manage thi khong goi API tai khoan va khong gui duoc`() = runTest {
        checker.update(emptyList())
        val vm = vm()
        assertFalse(vm.s.canUse)
        coVerify(exactly = 0) { getAccounts(any(), any()) }
        vm.onEvent(ManualUiEvent.OnAmountChanged("1000"))
        vm.onEvent(ManualUiEvent.OnSubmitClicked)
        assertFalse(vm.s.showConfirm)
    }

    @Test
    fun `mat mang hoac chi doc thi khong mo hop xac nhan`() = runTest {
        val vm = vm()
        vm.fillCredit()
        vm.onEvent(ManualUiEvent.OnConnectivityChanged(false))
        assertEquals(ManualHint.OFFLINE, vm.s.hint)
        vm.onEvent(ManualUiEvent.OnSubmitClicked)
        assertFalse(vm.s.showConfirm)
        vm.onEvent(ManualUiEvent.OnConnectivityChanged(true))
        checker.setSubscriptionReadOnly(true)
        assertEquals(ManualHint.EXPIRED, vm.s.hint)
        vm.onEvent(ManualUiEvent.OnSubmitClicked)
        assertFalse(vm.s.showConfirm)
        coVerify(exactly = 0) { create(any()) }
    }

    @Test
    fun `mat mang sau khi mo hop xac nhan thi OnConfirmSubmit khong gui`() = runTest {
        val vm = vm()
        vm.fillCredit()
        vm.onEvent(ManualUiEvent.OnSubmitClicked)
        vm.onEvent(ManualUiEvent.OnConnectivityChanged(false))
        vm.onEvent(ManualUiEvent.OnConfirmSubmit)
        coVerify(exactly = 0) { create(any()) }
    }

    @Test
    fun `gio da chon qua now cong 5 phut luc xac nhan thi dong hop va bao loi o Thoi diem`() = runTest {
        val vm = vm()
        vm.fillCredit()
        vm.onEvent(ManualUiEvent.OnTimePicked(now))
        vm.onEvent(ManualUiEvent.OnSubmitClicked)
        // Đồng hồ máy lùi lại (người dùng chỉnh giờ): thời điểm đã chọn thành tương lai.
        every { clock.nowMillis() } returns now - 10 * 60_000L
        vm.uiEffect.test {
            vm.onEvent(ManualUiEvent.OnConfirmSubmit)
            assertEquals(ManualUiEffect.FocusField(ManualField.TIME), awaitItem())
        }
        assertEquals(R.string.recon_man_time_err_future, vm.s.errors[ManualField.TIME])
        assertFalse(vm.s.showConfirm)
        coVerify(exactly = 0) { create(any()) }
    }

    // ------------------------------------------------------------ Back, bỏ, nhập tiếp

    @Test
    fun `Back - chua nhap gi thi thoat, da nhap thi hoi bo, Tiep tuc nhap giu nguyen, Bo thi thoat va xoa nhap`() = runTest {
        val handle = SavedStateHandle()
        val vm = vm(handle)
        vm.uiEffect.test {
            vm.onEvent(ManualUiEvent.OnBackPressed)
            assertEquals(ManualUiEffect.Close, awaitItem())
            vm.onEvent(ManualUiEvent.OnAmountChanged("5000"))
            vm.onEvent(ManualUiEvent.OnBackPressed)
            assertTrue(vm.s.showDiscard)
            expectNoEvents()
            vm.onEvent(ManualUiEvent.OnDiscardDismiss)
            assertFalse(vm.s.showDiscard)
            assertEquals("5000", vm.s.amountInput)
            vm.onEvent(ManualUiEvent.OnBackPressed)
            vm.onEvent(ManualUiEvent.OnDiscardConfirm)
            assertEquals(ManualUiEffect.Close, awaitItem())
        }
        assertNull(handle.get<ManualDraft>(ManualViewModel.KEY_DRAFT))
    }

    @Test
    fun `Back dong hop xac nhan va bang chon truoc, o man ket qua thi ve tong quan`() = runTest {
        val vm = vm()
        vm.fillCredit()
        vm.onEvent(ManualUiEvent.OnSubmitClicked)
        vm.onEvent(ManualUiEvent.OnBackPressed)
        assertFalse(vm.s.showConfirm)
        assertFalse(vm.s.showDiscard)
        vm.onEvent(ManualUiEvent.OnOpenTimePicker)
        vm.onEvent(ManualUiEvent.OnBackPressed)
        assertNull(vm.s.sheet)
        vm.save()
        assertNotNull(vm.s.result)
        vm.uiEffect.test {
            vm.onEvent(ManualUiEvent.OnBackPressed)
            assertEquals(ManualUiEffect.Close, awaitItem())
        }
    }

    @Test
    fun `Nhap tiep - bieu mau moi, id moi, giu loai va tai khoan, tien vao tien ra khong lan`() = runTest {
        val handle = SavedStateHandle()
        val vm = vm(handle)
        vm.onEvent(ManualUiEvent.OnTypeSelected(ManualTxnType.DEBIT))
        vm.onEvent(ManualUiEvent.OnAmountChanged("1000"))
        vm.save()
        val firstId = handle.get<String>(ManualViewModel.KEY_REQUEST_ID)
        assertNotNull(vm.s.result)
        vm.uiEffect.test {
            vm.onEvent(ManualUiEvent.OnResultAgain)
            assertEquals(ManualUiEffect.FocusField(ManualField.AMOUNT), awaitItem())
        }
        val s = vm.s
        assertNull(s.result)
        assertEquals("", s.amountInput)
        assertEquals(ManualTxnType.DEBIT, s.type)
        assertEquals("acc-1", s.selectedAccountId)
        assertFalse(s.hasAnyInput)
        assertNotEquals(firstId, handle.get<String>(ManualViewModel.KEY_REQUEST_ID))
        // Lần nhập tiếp gửi với id mới.
        vm.onEvent(ManualUiEvent.OnAmountChanged("2000"))
        vm.save()
        assertEquals(2, calls.size)
        assertNotEquals(calls[0].id, calls[1].id)
    }

    @Test
    fun `man ket qua ve tong quan phat hieu ung Close`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(ManualUiEvent.OnGoHubClicked)
            assertEquals(ManualUiEffect.Close, awaitItem())
        }
    }

    @Test
    fun `mo S3 tu ket qua khi khong co ket qua doi soat thi khong lam gi`() = runTest {
        coEvery { create(any()) } returns AppResult.Success(manualResult(type = ManualTxnType.DEBIT, result = null))
        val vm = vm()
        vm.onEvent(ManualUiEvent.OnTypeSelected(ManualTxnType.DEBIT))
        vm.onEvent(ManualUiEvent.OnAmountChanged("1000"))
        vm.save()
        vm.uiEffect.test {
            vm.onEvent(ManualUiEvent.OnResultResolve)
            expectNoEvents()
        }
    }

    @Test
    fun `mo tai khoan va ghi chu hieu ung dieu huong`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(ManualUiEvent.OnOpenAccountsClicked)
            assertEquals(ManualUiEffect.NavigateToAccounts, awaitItem())
        }
    }
}

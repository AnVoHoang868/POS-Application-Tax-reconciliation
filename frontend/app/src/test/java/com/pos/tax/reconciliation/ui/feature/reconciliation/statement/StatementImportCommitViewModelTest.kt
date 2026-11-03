package com.pos.tax.reconciliation.ui.feature.reconciliation.statement

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.reconciliation.BalanceCheck
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportPreview
import com.pos.tax.reconciliation.domain.model.reconciliation.InvalidStatementRow
import com.pos.tax.reconciliation.domain.model.reconciliation.PendingStatementShare
import com.pos.tax.reconciliation.domain.model.reconciliation.PreviewImportParams
import com.pos.tax.reconciliation.domain.model.reconciliation.ResultCounts
import com.pos.tax.reconciliation.domain.model.reconciliation.StageResult
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountsUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.CommitStatementImportUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.ConsumePendingStatementShareUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.DiscardPendingStatementShareUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.DiscardStatementFileUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.ObservePendingStatementShareUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.PreviewStatementImportUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.StageStatementFileUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.StatementFileExistsUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
 * M10-S1 pha 2: bước GHI và đối soát. `import_batch_id` bất biến khi thử lại, chống bấm đúp, hộp xác nhận hai bước,
 * `replayed`, ánh xạ mã lỗi ghi, xóa bản sao tệp sau khi ghi xong, màn kết quả.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StatementImportCommitViewModelTest {

    private val getAccounts = mockk<GetAccountsUseCase>()
    private val previewImport = mockk<PreviewStatementImportUseCase>()
    private val commitImport = mockk<CommitStatementImportUseCase>()
    private val stageFile = mockk<StageStatementFileUseCase>()
    private val fileExists = mockk<StatementFileExistsUseCase>()
    private val discardFile = mockk<DiscardStatementFileUseCase>(relaxed = true)
    private val observePending = mockk<ObservePendingStatementShareUseCase>()
    private val consumePending = mockk<ConsumePendingStatementShareUseCase>()
    private val discardPending = mockk<DiscardPendingStatementShareUseCase>(relaxed = true)
    private val getSavedMapping = mockk<com.pos.tax.reconciliation.domain.usecase.reconciliation.GetSavedStatementMappingUseCase>().also {
        coEvery { it(any()) } returns AppResult.Success(null)
    }
    private val saveMapping = mockk<com.pos.tax.reconciliation.domain.usecase.reconciliation.SaveStatementMappingUseCase>()
    private val pending = MutableStateFlow<PendingStatementShare?>(null)
    private val checker = PermissionChecker()
    private val previewCalls = mutableListOf<PreviewImportParams>()
    private val commitCalls = mutableListOf<PreviewImportParams>()

    private val written = importPreview(
        total = 42, credit = 30, debit = 11, new = 38, duplicate = 3,
        invalid = listOf(InvalidStatementRow(7, "DATE_INVALID")),
        results = ResultCounts(matched = 27, manualConfirmed = 2, unmatched = 1)
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        checker.update(listOf(Permissions.RECONCILIATION_MANAGE, Permissions.ACCOUNT_MANAGE))
        coEvery { getAccounts(AccountType.BANK, AccountStatus.ACTIVE) } returns AppResult.Success(listOf(bankAccount()))
        coEvery { previewImport(any()) } answers {
            previewCalls += firstArg<PreviewImportParams>()
            AppResult.Success(importPreview())
        }
        coEvery { commitImport(any()) } answers {
            commitCalls += firstArg<PreviewImportParams>()
            AppResult.Success(written)
        }
        coEvery { stageFile(any()) } returns StageResult.Staged(stagedFile())
        every { fileExists(any()) } returns true
        every { observePending() } returns pending
        every { consumePending() } answers { pending.value.also { pending.value = null } }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(handle: SavedStateHandle = SavedStateHandle()) = StatementImportViewModel(
        handle, checker, getAccounts, previewImport, stageFile, fileExists, discardFile,
        observePending, consumePending, discardPending, commitImport, getSavedMapping, saveMapping
    )

    /** ViewModel đã có tệp, đã xem trước thành công (chưa tích gì). */
    private suspend fun previewedVm(handle: SavedStateHandle = SavedStateHandle()): StatementImportViewModel {
        val vm = vm(handle)
        vm.onEvent(StatementImportUiEvent.OnFilePicked("content://provider/doc/1"))
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        vm.uiEffect.test { cancelAndIgnoreRemainingEvents() }
        return vm
    }

    private fun StatementImportViewModel.confirmCommit() {
        onEvent(StatementImportUiEvent.OnCommitClicked)
        onEvent(StatementImportUiEvent.OnCommitConfirmed)
    }

    private fun failCommit(error: AppError) {
        coEvery { commitImport(any()) } answers {
            commitCalls += firstArg<PreviewImportParams>()
            AppResult.Failure(error)
        }
    }

    // ------------------------------------------------------------ hộp xác nhận hai bước

    @Test
    fun `bam Ghi va doi soat chi mo hop xac nhan, chua gui gi`() = runTest {
        val vm = previewedVm()
        assertTrue(vm.uiState.value.canCommit)
        vm.onEvent(StatementImportUiEvent.OnCommitClicked)
        assertTrue(vm.uiState.value.commitConfirmOpen)
        assertFalse(vm.uiState.value.committing)
        coVerify(exactly = 0) { commitImport(any()) }
    }

    @Test
    fun `dong hop xac nhan thi khong ghi`() = runTest {
        val vm = previewedVm()
        vm.onEvent(StatementImportUiEvent.OnCommitClicked)
        vm.onEvent(StatementImportUiEvent.OnCommitConfirmDismissed)
        assertFalse(vm.uiState.value.commitConfirmOpen)
        coVerify(exactly = 0) { commitImport(any()) }
    }

    @Test
    fun `chua du dieu kien thi bam Ghi khong mo hop`() = runTest {
        coEvery { previewImport(any()) } returns AppResult.Success(importPreview(check = BalanceCheck.SKIPPED))
        val vm = previewedVm()
        vm.onEvent(StatementImportUiEvent.OnCommitClicked)
        assertFalse(vm.uiState.value.commitConfirmOpen)
        vm.onEvent(StatementImportUiEvent.OnBalanceConfirmToggled(true))
        vm.onEvent(StatementImportUiEvent.OnCommitClicked)
        assertTrue(vm.uiState.value.commitConfirmOpen)
    }

    @Test
    fun `xac nhan khi chua mo hop thi khong gui`() = runTest {
        val vm = previewedVm()
        vm.onEvent(StatementImportUiEvent.OnCommitConfirmed)
        coVerify(exactly = 0) { commitImport(any()) }
    }

    // ------------------------------------------------------------ ghi thành công

    @Test
    fun `ghi gui dung import_batch_id cua xem truoc va cung tep`() = runTest {
        val vm = previewedVm()
        vm.confirmCommit()
        assertEquals(1, commitCalls.size)
        assertEquals(previewCalls.single().importBatchId, commitCalls.single().importBatchId)
        assertEquals("acc-1", commitCalls.single().accountId)
        assertEquals(stagedFile().path, commitCalls.single().file.path)
    }

    @Test
    fun `ghi thanh cong luu ket qua, xoa ban sao tep va phat hieu ung sang man ket qua`() = runTest {
        val handle = SavedStateHandle()
        val vm = previewedVm(handle)
        vm.uiEffect.test {
            vm.confirmCommit()
            assertEquals(StatementImportUiEffect.NavigateToResult, awaitItem())
        }
        val s = vm.uiState.value
        val result = s.result
        assertNotNull(result)
        assertEquals(27, result!!.matched)
        assertEquals(2, result.manualConfirmed)
        assertEquals(1, result.unmatched)
        assertEquals(38, result.newRows)
        assertEquals(3, result.duplicateRows)
        assertEquals(1, result.invalidRows)
        assertEquals("MB Bank chính", result.accountName)
        assertEquals(1, result.needAction)
        assertFalse(result.replayed)
        assertFalse(s.committing)
        assertFalse(s.commitConfirmOpen)
        verify { discardFile(stagedFile().path) }
        // Bản sao đã xóa nên không còn được ghi nhớ để khôi phục.
        assertNull(handle.get<String>("recon_import_file_path"))
        assertNotNull(handle.get<ImportResultSummary>("recon_import_result"))
    }

    @Test
    fun `da ghi xong thi khong ghi hay xem truoc lai duoc`() = runTest {
        val vm = previewedVm()
        vm.confirmCommit()
        vm.onEvent(StatementImportUiEvent.OnCommitClicked)
        assertFalse(vm.uiState.value.commitConfirmOpen)
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        vm.onEvent(StatementImportUiEvent.OnFilePicked("content://x"))
        coVerify(exactly = 1) { commitImport(any()) }
        coVerify(exactly = 1) { previewImport(any()) }
    }

    @Test
    fun `replayed true hien ket qua cu`() = runTest {
        coEvery { commitImport(any()) } returns AppResult.Success(written.copy(replayed = true))
        val vm = previewedVm()
        vm.confirmCommit()
        assertTrue(vm.uiState.value.result!!.replayed)
    }

    @Test
    fun `gui xem truoc nhung may chu tra ket qua cu cua lan ghi truoc thi vao thang man ket qua`() = runTest {
        coEvery { previewImport(any()) } returns AppResult.Success(written.copy(replayed = true))
        val vm = vm()
        vm.onEvent(StatementImportUiEvent.OnFilePicked("content://provider/doc/1"))
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
            assertEquals(StatementImportUiEffect.NavigateToPreview, awaitItem())
            assertEquals(StatementImportUiEffect.NavigateToResult, awaitItem())
        }
        assertTrue(vm.uiState.value.result!!.replayed)
        assertNull(vm.uiState.value.preview)
        coVerify(exactly = 0) { commitImport(any()) }
    }

    @Test
    fun `bam xac nhan hai lan lien tiep chi gui mot yeu cau`() = runTest {
        val gate = CompletableDeferred<Unit>()
        coEvery { commitImport(any()) } coAnswers {
            commitCalls += firstArg<PreviewImportParams>()
            gate.await()
            AppResult.Success(written)
        }
        val vm = previewedVm()
        vm.onEvent(StatementImportUiEvent.OnCommitClicked)
        vm.onEvent(StatementImportUiEvent.OnCommitConfirmed)
        assertTrue(vm.uiState.value.committing)
        vm.onEvent(StatementImportUiEvent.OnCommitConfirmed)
        vm.onEvent(StatementImportUiEvent.OnRetryCommit)
        gate.complete(Unit)
        assertEquals(1, commitCalls.size)
        assertNotNull(vm.uiState.value.result)
    }

    @Test
    fun `dang ghi thi khoa o tich, doi tai khoan, bo tep va quay lai`() = runTest {
        val gate = CompletableDeferred<Unit>()
        coEvery { commitImport(any()) } coAnswers { gate.await(); AppResult.Success(written) }
        coEvery { previewImport(any()) } returns AppResult.Success(
            importPreview(check = BalanceCheck.SKIPPED, invalid = listOf(InvalidStatementRow(1, "DATE_INVALID")))
        )
        val vm = previewedVm()
        vm.onEvent(StatementImportUiEvent.OnBalanceConfirmToggled(true))
        vm.onEvent(StatementImportUiEvent.OnInvalidConfirmToggled(true))
        vm.confirmCommit()
        assertTrue(vm.uiState.value.committing)
        vm.onEvent(StatementImportUiEvent.OnBalanceConfirmToggled(false))
        vm.onEvent(StatementImportUiEvent.OnInvalidConfirmToggled(false))
        vm.onEvent(StatementImportUiEvent.OnRemoveFileClicked)
        vm.onEvent(StatementImportUiEvent.OnFilePicked("content://other"))
        vm.onEvent(StatementImportUiEvent.OnOpenAccountSheet)
        vm.onEvent(StatementImportUiEvent.OnCommitConfirmDismissed)
        val s = vm.uiState.value
        assertTrue(s.balanceConfirmed)
        assertTrue(s.invalidConfirmed)
        assertNotNull(s.file)
        assertFalse(s.accountSheetOpen)
        assertTrue("hop khong dong duoc khi dang gui", s.commitConfirmOpen)
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnBackToPickClicked)
            expectNoEvents()
        }
        gate.complete(Unit)
    }

    // ------------------------------------------------------------ lỗi khi ghi

    @Test
    fun `IMPORT_IN_PROGRESS giu ban xem truoc, thu lai gui cung import_batch_id`() = runTest {
        failCommit(apiError("IMPORT_IN_PROGRESS", 409))
        val vm = previewedVm()
        vm.confirmCommit()
        var s = vm.uiState.value
        assertEquals(ImportIssue.IN_PROGRESS, s.commitFailure?.issue)
        assertNotNull(s.preview)
        assertNotNull(s.file)
        assertFalse(s.committing)
        assertFalse(s.commitConfirmOpen)
        assertTrue(s.canRetryCommit)
        coEvery { commitImport(any()) } answers {
            commitCalls += firstArg<PreviewImportParams>()
            AppResult.Success(written)
        }
        vm.onEvent(StatementImportUiEvent.OnRetryCommit)
        s = vm.uiState.value
        assertNull(s.commitFailure)
        assertNotNull(s.result)
        assertEquals(2, commitCalls.size)
        assertEquals(commitCalls[0].importBatchId, commitCalls[1].importBatchId)
        assertEquals(previewCalls.single().importBatchId, commitCalls[0].importBatchId)
    }

    @Test
    fun `mat mang giua chung thi thu lai cung import_batch_id, khong sinh id moi`() = runTest {
        failCommit(AppError.Network())
        val vm = previewedVm()
        vm.confirmCommit()
        assertEquals(ImportIssue.NETWORK, vm.uiState.value.commitFailure?.issue)
        coEvery { commitImport(any()) } answers {
            commitCalls += firstArg<PreviewImportParams>()
            AppResult.Success(written.copy(replayed = true))
        }
        vm.onEvent(StatementImportUiEvent.OnRetryCommit)
        assertEquals(commitCalls[0].importBatchId, commitCalls[1].importBatchId)
        assertTrue(vm.uiState.value.result!!.replayed)
        coVerify(exactly = 1) { previewImport(any()) }
    }

    @Test
    fun `thu lai sau loi ghi khi tien trinh khoi phuc van dung batch id da luu`() = runTest {
        val handle = SavedStateHandle()
        failCommit(AppError.Unknown(IOException("timeout")))
        val vm = previewedVm(handle)
        vm.confirmCommit()
        assertEquals(ImportIssue.GENERIC, vm.uiState.value.commitFailure?.issue)
        val id = commitCalls.single().importBatchId
        assertEquals(id, handle.get<String>("recon_import_batch_id"))
    }

    @Test
    fun `429 RATE_LIMITED la loi tam thoi co thu lai, moi reason mot loai`() = runTest {
        val expected = listOf(
            apiError("RATE_LIMITED", 429, mapOf("reason" to "IMPORT_QUEUE_FULL")) to ImportIssue.QUEUE_FULL,
            apiError("RATE_LIMITED", 429, mapOf("reason" to "IMPORT_STORE_BUSY")) to ImportIssue.STORE_BUSY,
            apiError("RATE_LIMITED", 429) to ImportIssue.RATE_LIMITED,
            apiError("UNKNOWN", 429) to ImportIssue.RATE_LIMITED
        )
        expected.forEach { (error, issue) ->
            failCommit(error)
            val vm = previewedVm()
            vm.confirmCommit()
            assertEquals(issue, vm.uiState.value.commitFailure?.issue)
            assertTrue(vm.uiState.value.canRetryCommit)
        }
    }

    @Test
    fun `409 khoa va 503 OPERATION_TIMEOUT khi ghi giu ban xem truoc, thu lai cung import_batch_id`() = runTest {
        val expected = listOf(
            apiError("IMPORT_IN_PROGRESS", 409, mapOf("reason" to "LOCK_TIMEOUT")) to ImportIssue.LOCK_CONFLICT,
            apiError("IMPORT_IN_PROGRESS", 409, mapOf("reason" to "DEADLOCK")) to ImportIssue.LOCK_CONFLICT,
            apiError("IMPORT_IN_PROGRESS", 409, mapOf("reason" to "SERIALIZATION_FAILURE")) to ImportIssue.LOCK_CONFLICT,
            apiError("STATE_CONFLICT", 409, mapOf("reason" to "PAYMENT_ALREADY_SETTLED")) to ImportIssue.STATE_CONFLICT,
            apiError("OPERATION_TIMEOUT", 503, mapOf("reason" to "STATEMENT_TIMEOUT")) to ImportIssue.TIMEOUT
        )
        expected.forEach { (error, issue) ->
            commitCalls.clear()
            failCommit(error)
            val vm = previewedVm()
            vm.confirmCommit()
            val s = vm.uiState.value
            assertEquals(issue, s.commitFailure?.issue)
            assertNotNull(s.preview)
            assertNotNull(s.file)
            assertFalse(s.committing)
            assertTrue(s.canRetryCommit)
            coEvery { commitImport(any()) } answers {
                commitCalls += firstArg<PreviewImportParams>()
                AppResult.Success(written)
            }
            vm.onEvent(StatementImportUiEvent.OnRetryCommit)
            assertNotNull(vm.uiState.value.result)
            assertEquals(2, commitCalls.size)
            assertEquals(commitCalls[0].importBatchId, commitCalls[1].importBatchId)
        }
    }

    @Test
    fun `401 khi ghi khong hien loi M10, chi nha trang thai dang gui`() = runTest {
        failCommit(apiError("AUTH_TOKEN_INVALID", 401))
        val vm = previewedVm()
        vm.confirmCommit()
        val s = vm.uiState.value
        assertNull(s.commitFailure)
        assertNull(s.previewFailure)
        assertNull(s.fileFailure)
        assertFalse(s.committing)
        assertFalse(s.previewLoading)
    }

    @Test
    fun `loi 5xx va ma la khi ghi la loi chung co thu lai`() = runTest {
        failCommit(apiError("INTERNAL_ERROR", 500))
        val vm = previewedVm()
        vm.confirmCommit()
        assertEquals(ImportIssue.GENERIC, vm.uiState.value.commitFailure?.issue)
    }

    @Test
    fun `DUPLICATE_REQUEST khi ghi sinh batch moi, chay lai xem truoc va bat xac nhan lai`() = runTest {
        failCommit(apiError("DUPLICATE_REQUEST", 409))
        val vm = previewedVm()
        val first = previewCalls.single().importBatchId
        vm.onEvent(StatementImportUiEvent.OnBalanceConfirmToggled(true))
        vm.uiEffect.test {
            vm.confirmCommit()
            assertEquals(
                StatementImportUiEffect.ShowMessage(com.pos.tax.reconciliation.R.string.recon_err_duplicate_request),
                awaitItem()
            )
        }
        assertEquals(2, previewCalls.size)
        assertNotEquals(first, previewCalls[1].importBatchId)
        val s = vm.uiState.value
        assertNotNull(s.preview)
        assertNull(s.result)
        assertNull(s.commitFailure)
        assertFalse(s.balanceConfirmed)
        // Chưa ghi gì bằng id mới: người dùng phải bấm Ghi lại.
        assertEquals(1, commitCalls.size)
    }

    @Test
    fun `SUBSCRIPTION_READ_ONLY khi ghi bat bieu ngu, giu du lieu, nut ghi mo`() = runTest {
        failCommit(apiError("SUBSCRIPTION_READ_ONLY", 403))
        val vm = previewedVm()
        vm.uiEffect.test {
            vm.confirmCommit()
            expectNoEvents()
        }
        val s = vm.uiState.value
        assertTrue(s.isReadOnly)
        assertTrue(checker.subscriptionReadOnly.value)
        assertNotNull(s.preview)
        assertNotNull(s.file)
        assertFalse(s.canCommit)
        assertEquals(CommitHint.EXPIRED, s.commitHint)
        assertNull(s.commitFailure)
    }

    @Test
    fun `ENTITLEMENT_REQUIRED khi ghi thay toan man bang goi khong ho tro va xoa tep`() = runTest {
        failCommit(apiError("ENTITLEMENT_REQUIRED", 403))
        val vm = previewedVm()
        vm.confirmCommit()
        assertTrue(vm.uiState.value.planUnsupported)
        assertNull(vm.uiState.value.file)
        verify { discardFile(stagedFile().path) }
    }

    @Test
    fun `PERMISSION_DENIED khi ghi xoa tep va roi luong`() = runTest {
        failCommit(apiError("PERMISSION_DENIED", 403))
        val vm = previewedVm()
        vm.uiEffect.test {
            vm.confirmCommit()
            assertEquals(StatementImportUiEffect.ExitFlow, awaitItem())
        }
        assertNull(vm.uiState.value.file)
    }

    @Test
    fun `IMPORT_ACCOUNT_MISMATCH va IMPORT_BALANCE_MISMATCH khi ghi la khoi chan o xem truoc`() = runTest {
        failCommit(apiError("IMPORT_BALANCE_MISMATCH", 422, mapOf("row" to 42)))
        val vm = previewedVm()
        vm.confirmCommit()
        var s = vm.uiState.value
        assertEquals(ImportIssue.BALANCE_MISMATCH, s.previewFailure?.issue)
        assertEquals(42, s.previewFailure?.row)
        assertFalse(s.canCommit)
        assertNull(s.commitFailure)
        val vm2 = previewedVm()
        failCommit(apiError("IMPORT_ACCOUNT_MISMATCH", 422))
        vm2.confirmCommit()
        s = vm2.uiState.value
        assertEquals(ImportIssue.ACCOUNT_MISMATCH, s.previewFailure?.issue)
    }

    @Test
    fun `tep hong khi ghi quay ve buoc chon tep va bo ket qua xem truoc`() = runTest {
        failCommit(apiError("IMPORT_FILE_INVALID", 422, mapOf("reason" to "ROW_MONEY_UNREADABLE")))
        val vm = previewedVm()
        vm.uiEffect.test {
            vm.confirmCommit()
            assertEquals(StatementImportUiEffect.NavigateBackToPick, awaitItem())
        }
        val s = vm.uiState.value
        assertEquals(ImportIssue.FILE_INVALID, s.fileFailure?.issue)
        assertEquals("ROW_MONEY_UNREADABLE", s.fileFailure?.reasonCode)
        assertNull(s.preview)
    }

    @Test
    fun `mat file giua luc ghi bao FILE_LOST va khong goi may chu`() = runTest {
        val vm = previewedVm()
        vm.onEvent(StatementImportUiEvent.OnCommitClicked)
        every { fileExists(any()) } returns false
        vm.onEvent(StatementImportUiEvent.OnCommitConfirmed)
        assertEquals(ImportIssue.FILE_LOST, vm.uiState.value.fileFailure?.issue)
        assertFalse(vm.uiState.value.commitConfirmOpen)
        coVerify(exactly = 0) { commitImport(any()) }
    }

    // ------------------------------------------------------------ màn kết quả và khôi phục

    @Test
    fun `ket qua duoc khoi phuc sau khi tien trinh bi thu hoi`() = runTest {
        val handle = SavedStateHandle()
        handle["recon_import_result"] = resultSummary(unmatched = 3)
        val vm = vm(handle)
        assertEquals(3, vm.uiState.value.result?.unmatched)
        assertNull(vm.uiState.value.file)
    }

    @Test
    fun `mo man ket qua ma khong co ket qua thi roi luong, co ket qua thi o lai`() = runTest {
        val empty = vm()
        empty.uiEffect.test {
            empty.onEvent(StatementImportUiEvent.OnResultScreenOpened)
            assertEquals(StatementImportUiEffect.ExitFlow, awaitItem())
        }
        val handle = SavedStateHandle()
        handle["recon_import_result"] = resultSummary()
        val filled = vm(handle)
        filled.uiEffect.test {
            filled.onEvent(StatementImportUiEvent.OnResultScreenOpened)
            expectNoEvents()
        }
    }

    @Test
    fun `nut xem viec can xu ly va ve tong quan phat hieu ung`() = runTest {
        val handle = SavedStateHandle()
        handle["recon_import_result"] = resultSummary()
        val vm = vm(handle)
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnResultTodoClicked)
            assertEquals(StatementImportUiEffect.NavigateToTodo, awaitItem())
            vm.onEvent(StatementImportUiEvent.OnLeaveFlowClicked)
            assertEquals(StatementImportUiEffect.ExitFlow, awaitItem())
        }
    }

    @Test
    fun `tom tat ket qua chi co so dem va cong dung viec can xu ly`() {
        val s = resultSummary(unmatched = 1, underpaid = 2, overpaid = 3, matched = 10, manual = 4)
        assertEquals(6, s.needAction)
        assertEquals(ResultCounts(10, 4, 2, 3, 1), s.counts)
        assertEquals(0, resultSummary(unmatched = 0).needAction)
    }

    @Test
    fun `tep chia se den luc dang o man ket qua thi de cho, khong xen vao`() = runTest {
        val handle = SavedStateHandle()
        handle["recon_import_result"] = resultSummary()
        val vm = vm(handle)
        pending.value = PendingStatementShare(stagedFile(path = "/cache/new.xlsx"), null, "new.xlsx", false)
        assertNull(vm.uiState.value.file)
        assertNull(vm.uiState.value.replacePrompt)
        assertNotNull(pending.value)
    }

    // ------------------------------------------------------------ chọn sẵn tài khoản từ thẻ tổng quan

    @Test
    fun `chon san tai khoan tu the lan nhap gan nhat, mot lan`() = runTest {
        coEvery { getAccounts(AccountType.BANK, AccountStatus.ACTIVE) } returns AppResult.Success(
            listOf(bankAccount("acc-1", "MB"), bankAccount("acc-2", "VietinBank"))
        )
        val handle = SavedStateHandle()
        val vm = vm(handle)
        assertNull(vm.uiState.value.selectedAccountId)
        vm.onEvent(StatementImportUiEvent.OnPreselectAccount("acc-2"))
        assertEquals("acc-2", vm.uiState.value.selectedAccountId)
        // Người dùng đổi sang tài khoản khác; xoay màn hình gửi lại cùng tham số thì không ghi đè lựa chọn.
        vm.onEvent(StatementImportUiEvent.OnAccountSelected("acc-1"))
        vm.onEvent(StatementImportUiEvent.OnPreselectAccount("acc-2"))
        assertEquals("acc-1", vm.uiState.value.selectedAccountId)
    }

    @Test
    fun `chon san tai khoan khi danh sach chua tai thi ap dung sau khi tai xong`() = runTest {
        val gate = CompletableDeferred<Unit>()
        coEvery { getAccounts(AccountType.BANK, AccountStatus.ACTIVE) } coAnswers {
            gate.await()
            AppResult.Success(listOf(bankAccount("acc-1", "MB"), bankAccount("acc-2", "VietinBank")))
        }
        val vm = vm()
        vm.onEvent(StatementImportUiEvent.OnPreselectAccount("acc-2"))
        assertNull(vm.uiState.value.selectedAccountId)
        gate.complete(Unit)
        assertEquals("acc-2", vm.uiState.value.selectedAccountId)
    }

    @Test
    fun `chon san tai khoan khong co trong danh sach thi bo qua`() = runTest {
        coEvery { getAccounts(AccountType.BANK, AccountStatus.ACTIVE) } returns AppResult.Success(
            listOf(bankAccount("acc-1", "MB"), bankAccount("acc-2", "VietinBank"))
        )
        val vm = vm()
        vm.onEvent(StatementImportUiEvent.OnPreselectAccount("acc-khong-co"))
        assertNull(vm.uiState.value.selectedAccountId)
    }
}

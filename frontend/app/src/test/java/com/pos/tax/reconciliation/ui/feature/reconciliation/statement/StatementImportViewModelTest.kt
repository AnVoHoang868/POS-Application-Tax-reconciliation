package com.pos.tax.reconciliation.ui.feature.reconciliation.statement

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.reconciliation.BalanceCheck
import com.pos.tax.reconciliation.domain.model.reconciliation.FileCheckError
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportPreview
import com.pos.tax.reconciliation.domain.model.reconciliation.InvalidStatementRow
import com.pos.tax.reconciliation.domain.model.reconciliation.PendingStatementShare
import com.pos.tax.reconciliation.domain.model.reconciliation.PreviewImportParams
import com.pos.tax.reconciliation.domain.model.reconciliation.StageResult
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountsUseCase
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
 * M10-S1 (pha 1): UiState và UiEffect của luồng chọn tài khoản, chọn tệp, xem trước (dry-run); import_batch_id bất biến
 * khi thử lại; chống bấm đúp; ánh xạ mã lỗi; nhận tệp chia sẻ; dọn bản sao tạm.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StatementImportViewModelTest {

    private val getAccounts = mockk<GetAccountsUseCase>()
    private val previewImport = mockk<PreviewStatementImportUseCase>()
    private val stageFile = mockk<StageStatementFileUseCase>()
    private val fileExists = mockk<StatementFileExistsUseCase>()
    private val discardFile = mockk<DiscardStatementFileUseCase>(relaxed = true)
    private val observePending = mockk<ObservePendingStatementShareUseCase>()
    private val consumePending = mockk<ConsumePendingStatementShareUseCase>()
    private val discardPending = mockk<DiscardPendingStatementShareUseCase>(relaxed = true)
    private val commitImport = mockk<com.pos.tax.reconciliation.domain.usecase.reconciliation.CommitStatementImportUseCase>()
    private val getSavedMapping = mockk<com.pos.tax.reconciliation.domain.usecase.reconciliation.GetSavedStatementMappingUseCase>().also {
        coEvery { it(any()) } returns AppResult.Success(null)
    }
    private val saveMapping = mockk<com.pos.tax.reconciliation.domain.usecase.reconciliation.SaveStatementMappingUseCase>()
    private val pending = MutableStateFlow<PendingStatementShare?>(null)
    private val checker = PermissionChecker()
    private val captured = mutableListOf<PreviewImportParams>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        checker.update(listOf(Permissions.RECONCILIATION_MANAGE, Permissions.ACCOUNT_MANAGE))
        coEvery { getAccounts(AccountType.BANK, AccountStatus.ACTIVE) } returns AppResult.Success(listOf(bankAccount()))
        coEvery { previewImport(any()) } answers {
            captured += firstArg<PreviewImportParams>()
            AppResult.Success(importPreview())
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

    /** ViewModel đã có tài khoản (tự chọn vì chỉ có một) và tệp. */
    private fun readyVm(handle: SavedStateHandle = SavedStateHandle()): StatementImportViewModel {
        val vm = vm(handle)
        vm.onEvent(StatementImportUiEvent.OnFilePicked("content://provider/doc/1"))
        return vm
    }

    private fun failWith(error: AppError) {
        coEvery { previewImport(any()) } answers {
            captured += firstArg<PreviewImportParams>()
            AppResult.Failure(error)
        }
    }

    // ------------------------------------------------------------ tài khoản

    @Test
    fun `co quyen va chi mot tai khoan BANK thi tu chon`() = runTest {
        val vm = vm()
        val s = vm.uiState.value
        assertTrue(s.permissionsLoaded)
        assertTrue(s.canUse)
        assertTrue(s.canOpenAccounts)
        assertEquals(AccountsLoad.READY, s.accountsLoad)
        assertEquals("acc-1", s.selectedAccountId)
        assertEquals("6789", s.selectedAccount?.last4)
        coVerify(exactly = 1) { getAccounts(AccountType.BANK, AccountStatus.ACTIVE) }
    }

    @Test
    fun `chi lay tai khoan BANK dang hoat dong va chi giu bon so cuoi`() = runTest {
        coEvery { getAccounts(any(), any()) } returns AppResult.Success(
            listOf(
                bankAccount("a1", "Ngân hàng A"),
                bankAccount("a2", "Két tiền", type = AccountType.CASH),
                bankAccount("a3", "Đã đóng", status = AccountStatus.CLOSED),
                bankAccount("a4", "Ngân hàng B")
            )
        )
        val vm = vm()
        assertEquals(listOf("a1", "a4"), vm.uiState.value.accounts.map { it.id })
        // Nhiều tài khoản thì không tự chọn (không đoán).
        assertNull(vm.uiState.value.selectedAccountId)
        assertEquals("6789", vm.uiState.value.accounts.first().last4)
    }

    @Test
    fun `khong co quyen thi khong goi API tai khoan`() = runTest {
        checker.update(listOf(Permissions.SALE_CREATE))
        val vm = vm()
        assertTrue(vm.uiState.value.permissionsLoaded)
        assertFalse(vm.uiState.value.canUse)
        coVerify(exactly = 0) { getAccounts(any(), any()) }
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnPickFileClicked)
            vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
            expectNoEvents()
        }
    }

    @Test
    fun `quyen nap muon sau khi mo man hinh thi moi tai tai khoan`() = runTest {
        checker.clear()
        val vm = vm()
        assertFalse(vm.uiState.value.permissionsLoaded)
        coVerify(exactly = 0) { getAccounts(any(), any()) }
        checker.update(listOf(Permissions.RECONCILIATION_MANAGE))
        assertTrue(vm.uiState.value.canUse)
        assertEquals(AccountsLoad.READY, vm.uiState.value.accountsLoad)
        coVerify(exactly = 1) { getAccounts(any(), any()) }
    }

    @Test
    fun `chua co tai khoan BANK thi trang thai rong`() = runTest {
        coEvery { getAccounts(any(), any()) } returns AppResult.Success(emptyList())
        val vm = vm()
        assertEquals(AccountsLoad.READY, vm.uiState.value.accountsLoad)
        assertTrue(vm.uiState.value.accounts.isEmpty())
        assertNull(vm.uiState.value.selectedAccountId)
    }

    @Test
    fun `tai tai khoan loi thi hien loi va thu lai duoc`() = runTest {
        coEvery { getAccounts(any(), any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        assertEquals(AccountsLoad.ERROR, vm.uiState.value.accountsLoad)
        coEvery { getAccounts(any(), any()) } returns AppResult.Success(listOf(bankAccount()))
        vm.onEvent(StatementImportUiEvent.OnRetryAccounts)
        assertEquals(AccountsLoad.READY, vm.uiState.value.accountsLoad)
        assertEquals("acc-1", vm.uiState.value.selectedAccountId)
    }

    @Test
    fun `dang tai tai khoan thi trang thai LOADING`() = runTest {
        val gate = CompletableDeferred<AppResult<List<com.pos.tax.reconciliation.domain.model.account.Account>>>()
        coEvery { getAccounts(any(), any()) } coAnswers { gate.await() }
        val vm = vm()
        assertEquals(AccountsLoad.LOADING, vm.uiState.value.accountsLoad)
        gate.complete(AppResult.Success(listOf(bankAccount())))
        assertEquals(AccountsLoad.READY, vm.uiState.value.accountsLoad)
    }

    @Test
    fun `goi ENTITLEMENT_REQUIRED khi tai tai khoan thi hien goi khong ho tro`() = runTest {
        coEvery { getAccounts(any(), any()) } returns AppResult.Failure(apiError("ENTITLEMENT_REQUIRED", 403))
        val vm = vm()
        assertTrue(vm.uiState.value.planUnsupported)
        verify { discardPending() }
    }

    @Test
    fun `mo bang chon tai khoan va chon doi tai khoan huy ket qua xem truoc va sinh batch moi`() = runTest {
        coEvery { getAccounts(any(), any()) } returns AppResult.Success(listOf(bankAccount("a1"), bankAccount("a2", "Ngân hàng B")))
        val vm = readyVm()
        vm.onEvent(StatementImportUiEvent.OnAccountSelected("a1"))
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        assertNotNull(vm.uiState.value.preview)
        vm.onEvent(StatementImportUiEvent.OnOpenAccountSheet)
        assertTrue(vm.uiState.value.accountSheetOpen)
        vm.onEvent(StatementImportUiEvent.OnAccountSelected("a2"))
        assertFalse(vm.uiState.value.accountSheetOpen)
        assertEquals("a2", vm.uiState.value.selectedAccountId)
        assertNull(vm.uiState.value.preview)
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        assertEquals(2, captured.size)
        assertNotEquals(captured[0].importBatchId, captured[1].importBatchId)
        assertEquals("a2", captured[1].accountId)
    }

    @Test
    fun `chon tai khoan khong co trong danh sach bi bo qua`() = runTest {
        val vm = vm()
        vm.onEvent(StatementImportUiEvent.OnAccountSelected("la"))
        assertEquals("acc-1", vm.uiState.value.selectedAccountId)
    }

    @Test
    fun `dong bang chon tai khoan`() = runTest {
        val vm = vm()
        vm.onEvent(StatementImportUiEvent.OnOpenAccountSheet)
        assertTrue(vm.uiState.value.accountSheetOpen)
        vm.onEvent(StatementImportUiEvent.OnDismissAccountSheet)
        assertFalse(vm.uiState.value.accountSheetOpen)
    }

    @Test
    fun `mo man tai khoan va so quy phat hieu ung`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnOpenAccountsClicked)
            assertEquals(StatementImportUiEffect.NavigateToAccounts, awaitItem())
        }
    }

    // ------------------------------------------------------------ chọn tệp

    @Test
    fun `bam chon tep phat hieu ung mo bo chon tep he thong`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnPickFileClicked)
            assertEquals(StatementImportUiEffect.LaunchFilePicker, awaitItem())
        }
    }

    @Test
    fun `mat mang hoac chi doc thi khong mo bo chon tep`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnConnectivityChanged(false))
            vm.onEvent(StatementImportUiEvent.OnPickFileClicked)
            expectNoEvents()
            vm.onEvent(StatementImportUiEvent.OnConnectivityChanged(true))
            checker.setSubscriptionReadOnly(true)
            vm.onEvent(StatementImportUiEvent.OnPickFileClicked)
            expectNoEvents()
        }
    }

    @Test
    fun `chon tep hop le thi luu ban sao tam va sinh batch id`() = runTest {
        val handle = SavedStateHandle()
        val vm = vm(handle)
        vm.onEvent(StatementImportUiEvent.OnFilePicked("content://provider/doc/1"))
        val s = vm.uiState.value
        assertEquals("saoke.xlsx", s.file?.displayName)
        assertFalse(s.stagingFile)
        assertNull(s.fileFailure)
        assertNotNull(handle.get<String>("recon_import_batch_id"))
        assertEquals("/cache/recon_import/f1.xlsx", handle.get<String>("recon_import_file_path"))
    }

    @Test
    fun `nguoi dung dong bo chon tep ma khong chon thi khong doi gi`() = runTest {
        val vm = vm()
        vm.onEvent(StatementImportUiEvent.OnFilePicked(null))
        assertNull(vm.uiState.value.file)
        coVerify(exactly = 0) { stageFile(any()) }
    }

    @Test
    fun `tep sai duoi hoac qua lon hien loi ngay khong goi may chu`() = runTest {
        val cases = mapOf(
            FileCheckError.TYPE to ImportIssue.FILE_TYPE,
            FileCheckError.SIZE to ImportIssue.FILE_SIZE,
            FileCheckError.EMPTY to ImportIssue.FILE_EMPTY,
            FileCheckError.UNREADABLE to ImportIssue.FILE_UNREADABLE
        )
        cases.forEach { (check, issue) ->
            coEvery { stageFile(any()) } returns StageResult.Rejected(check, "saoke.pdf")
            val vm = vm()
            vm.onEvent(StatementImportUiEvent.OnFilePicked("content://provider/doc/1"))
            assertEquals(issue, vm.uiState.value.fileFailure?.issue)
            assertNull(vm.uiState.value.file)
            vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
            assertFalse(vm.uiState.value.previewLoading)
        }
        coVerify(exactly = 0) { previewImport(any()) }
    }

    @Test
    fun `doi tep xoa ban sao cu va huy ket qua xem truoc`() = runTest {
        val vm = readyVm()
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        assertNotNull(vm.uiState.value.preview)
        coEvery { stageFile(any()) } returns StageResult.Staged(stagedFile("/cache/recon_import/f2.csv", "moi.csv"))
        vm.onEvent(StatementImportUiEvent.OnFilePicked("content://provider/doc/2"))
        verify { discardFile("/cache/recon_import/f1.xlsx") }
        assertEquals("moi.csv", vm.uiState.value.file?.displayName)
        assertNull(vm.uiState.value.preview)
    }

    @Test
    fun `bo tep xoa ban sao tam va ket qua xem truoc`() = runTest {
        val handle = SavedStateHandle()
        val vm = readyVm(handle)
        vm.onEvent(StatementImportUiEvent.OnRemoveFileClicked)
        verify { discardFile("/cache/recon_import/f1.xlsx") }
        assertNull(vm.uiState.value.file)
        assertNull(handle.get<String>("recon_import_file_path"))
        assertEquals(PreviewHint.FILE, vm.uiState.value.previewHint)
    }

    @Test
    fun `roi luong thi xoa ban sao tam`() = runTest {
        val vm = readyVm()
        val onCleared = StatementImportViewModel::class.java.getDeclaredMethod("onCleared")
        onCleared.isAccessible = true
        onCleared.invoke(vm)
        verify { discardFile("/cache/recon_import/f1.xlsx") }
    }

    @Test
    fun `khoi phuc sau khi tien trinh bi thu hoi giu tai khoan va tep neu ban sao con`() = runTest {
        val handle = SavedStateHandle()
        val first = readyVm(handle)
        val batch = handle.get<String>("recon_import_batch_id")
        val second = vm(handle)
        assertEquals("saoke.xlsx", second.uiState.value.file?.displayName)
        assertEquals("acc-1", second.uiState.value.selectedAccountId)
        assertEquals(batch, handle.get<String>("recon_import_batch_id"))
        assertNull(second.uiState.value.fileFailure)
        assertNotNull(first)
    }

    @Test
    fun `ban sao tam bi mat thi bao chon lai tep`() = runTest {
        val handle = SavedStateHandle()
        readyVm(handle)
        every { fileExists(any()) } returns false
        val restored = vm(handle)
        assertNull(restored.uiState.value.file)
        assertEquals(ImportIssue.FILE_LOST, restored.uiState.value.fileFailure?.issue)
        assertNull(handle.get<String>("recon_import_file_path"))
    }

    @Test
    fun `ban sao mat luc bam xem truoc thi bao FILE_LOST va khong goi may chu`() = runTest {
        val vm = readyVm()
        every { fileExists(any()) } returns false
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        assertEquals(ImportIssue.FILE_LOST, vm.uiState.value.fileFailure?.issue)
        assertNull(vm.uiState.value.file)
        coVerify(exactly = 0) { previewImport(any()) }
    }

    // ------------------------------------------------------------ xem trước

    @Test
    fun `chua du tai khoan va tep thi bam xem truoc khong lam gi`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
            expectNoEvents()
        }
        coVerify(exactly = 0) { previewImport(any()) }
    }

    @Test
    fun `xem truoc thanh cong chuyen man, luu ket qua va chua ghi gi (nut ghi bat nhung chua bam)`() = runTest {
        val vm = readyVm()
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
            assertEquals(StatementImportUiEffect.NavigateToPreview, awaitItem())
        }
        val s = vm.uiState.value
        assertFalse(s.previewLoading)
        assertEquals(importPreview(), s.preview)
        assertNull(s.previewFailure)
        assertEquals("acc-1", captured.single().accountId)
        assertEquals("saoke.xlsx", captured.single().file.displayName)
        // Pha 2: đủ điều kiện thì nút ghi bật, nhưng xem trước tuyệt đối không gửi dry_run = false.
        assertTrue(s.canCommit)
        coVerify(exactly = 0) { commitImport(any()) }
    }

    @Test
    fun `dang doc tep thi previewLoading va co the huy`() = runTest {
        val gate = CompletableDeferred<AppResult<ImportPreview>>()
        coEvery { previewImport(any()) } coAnswers { gate.await() }
        val vm = readyVm()
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        assertTrue(vm.uiState.value.previewLoading)
        vm.uiEffect.test {
            awaitItem() // NavigateToPreview
            vm.onEvent(StatementImportUiEvent.OnCancelPreview)
            assertEquals(StatementImportUiEffect.NavigateBackToPick, awaitItem())
        }
        assertFalse(vm.uiState.value.previewLoading)
        // Kết quả đến muộn sau khi hủy không được hiện.
        gate.complete(AppResult.Success(importPreview()))
        assertNull(vm.uiState.value.preview)
    }

    @Test
    fun `bam xem truoc hai lan lien tiep chi gui mot yeu cau`() = runTest {
        val gate = CompletableDeferred<AppResult<ImportPreview>>()
        coEvery { previewImport(any()) } coAnswers { captured += firstArg<PreviewImportParams>(); gate.await() }
        val vm = readyVm()
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        vm.onEvent(StatementImportUiEvent.OnRetryPreview)
        gate.complete(AppResult.Success(importPreview()))
        assertEquals(1, captured.size)
        coVerify(exactly = 1) { previewImport(any()) }
    }

    @Test
    fun `thu lai sau loi mang gui lai dung cung import_batch_id va cung tep`() = runTest {
        failWith(AppError.Network())
        val vm = readyVm()
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        assertEquals(ImportIssue.NETWORK, vm.uiState.value.previewFailure?.issue)
        assertFalse(vm.uiState.value.previewLoading)
        coEvery { previewImport(any()) } answers {
            captured += firstArg<PreviewImportParams>()
            AppResult.Success(importPreview())
        }
        vm.onEvent(StatementImportUiEvent.OnRetryPreview)
        assertNotNull(vm.uiState.value.preview)
        assertNull(vm.uiState.value.previewFailure)
        assertEquals(2, captured.size)
        assertEquals(captured[0].importBatchId, captured[1].importBatchId)
        assertEquals(captured[0].file, captured[1].file)
        assertTrue(captured[0].importBatchId.isNotBlank())
    }

    @Test
    fun `xoay man hinh khong sinh batch id moi`() = runTest {
        val handle = SavedStateHandle()
        val vm1 = readyVm(handle)
        vm1.onEvent(StatementImportUiEvent.OnPreviewClicked)
        val vm2 = vm(handle) // ViewModel tạo lại với cùng SavedStateHandle
        vm2.onEvent(StatementImportUiEvent.OnPreviewClicked)
        assertEquals(captured[0].importBatchId, captured[1].importBatchId)
    }

    @Test
    fun `doi tep sinh batch id moi`() = runTest {
        val vm = readyVm()
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        coEvery { stageFile(any()) } returns StageResult.Staged(stagedFile("/cache/recon_import/f2.csv", "b.csv"))
        vm.onEvent(StatementImportUiEvent.OnFilePicked("content://provider/doc/2"))
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        assertNotEquals(captured[0].importBatchId, captured[1].importBatchId)
    }

    @Test
    fun `IMPORT_MAPPING_REQUIRED mo buoc chon cot kem nhan cot cua may chu`() = runTest {
        failWith(apiError("IMPORT_MAPPING_REQUIRED", details = mapOf("headers" to listOf("A", "B"))))
        val vm = readyVm()
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
            assertEquals(StatementImportUiEffect.NavigateToPreview, awaitItem())
            assertEquals(StatementImportUiEffect.NavigateToMapping, awaitItem())
        }
        val s = vm.uiState.value
        assertEquals(listOf("A", "B"), s.mapping.draft?.headers)
        assertNull("không còn báo lỗi ở bước chọn tệp", s.fileFailure)
        assertNull(s.previewFailure)
        assertFalse(s.previewLoading)
        assertNotNull("giữ tệp để chọn cột rồi gửi lại cùng tệp", s.file)
        assertEquals(R.string.recon_imp_err_mapping_required, ImportLabels.pickIssueRes(ImportFailure(ImportIssue.MAPPING_REQUIRED)))
    }

    @Test
    fun `tep khong hop le hoac qua lon tu may chu hien o buoc chon tep`() = runTest {
        failWith(apiError("IMPORT_FILE_INVALID", details = mapOf("reason" to "UNSUPPORTED_FORMAT")))
        val vm = readyVm()
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        assertEquals(ImportIssue.FILE_INVALID, vm.uiState.value.fileFailure?.issue)
        assertEquals("UNSUPPORTED_FORMAT", vm.uiState.value.fileFailure?.reasonCode)

        failWith(apiError("IMPORT_FILE_TOO_LARGE", 413))
        val vm2 = readyVm()
        vm2.onEvent(StatementImportUiEvent.OnPreviewClicked)
        assertEquals(ImportIssue.FILE_TOO_LARGE, vm2.uiState.value.fileFailure?.issue)
    }

    @Test
    fun `tai khoan khong phai BANK thi bo chon va tai lai danh sach`() = runTest {
        failWith(apiError("IMPORT_ACCOUNT_NOT_BANK"))
        val vm = readyVm()
        // Danh sách tải lại không còn tài khoản vừa bị từ chối (và có hai tài khoản khác nên không tự chọn).
        coEvery { getAccounts(any(), any()) } returns AppResult.Success(
            listOf(bankAccount("o1", "Ngân hàng khác 1"), bankAccount("o2", "Ngân hàng khác 2"))
        )
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
            assertEquals(StatementImportUiEffect.NavigateToPreview, awaitItem())
            assertEquals(StatementImportUiEffect.NavigateBackToPick, awaitItem())
        }
        assertEquals(ImportIssue.ACCOUNT_NOT_BANK, vm.uiState.value.fileFailure?.issue)
        assertNull(vm.uiState.value.selectedAccountId)
        assertEquals(listOf("o1", "o2"), vm.uiState.value.accounts.map { it.id })
        coVerify(atLeast = 2) { getAccounts(any(), any()) }
        assertFalse(vm.uiState.value.previewLoading)
    }

    @Test
    fun `tep cua tai khoan khac la khoi chan o man xem truoc va khong lo so tai khoan`() = runTest {
        failWith(apiError("IMPORT_ACCOUNT_MISMATCH"))
        val vm = readyVm()
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        val s = vm.uiState.value
        assertEquals(ImportIssue.ACCOUNT_MISMATCH, s.previewFailure?.issue)
        assertNull(s.preview)
        assertNull(s.fileFailure)
        assertFalse(s.canCommit)
        assertEquals("acc-1", s.selectedAccountId)
    }

    @Test
    fun `lech so du la khoi chan va chi nem so dong dau tien lech`() = runTest {
        failWith(apiError("IMPORT_BALANCE_MISMATCH", details = mapOf("row" to 42.0, "check" to "CHAIN", "expected" to 100.0)))
        val vm = readyVm()
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        val failure = vm.uiState.value.previewFailure
        assertEquals(ImportIssue.BALANCE_MISMATCH, failure?.issue)
        assertEquals(42, failure?.row)
        assertNull(vm.uiState.value.preview)
    }

    @Test
    fun `dang co lan nhap khac va loi chung deu o man xem truoc co thu lai`() = runTest {
        failWith(apiError("IMPORT_IN_PROGRESS", 409))
        val vm = readyVm()
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        assertEquals(ImportIssue.IN_PROGRESS, vm.uiState.value.previewFailure?.issue)
        failWith(apiError("INTERNAL_ERROR", 500))
        vm.onEvent(StatementImportUiEvent.OnRetryPreview)
        assertEquals(ImportIssue.GENERIC, vm.uiState.value.previewFailure?.issue)
        assertEquals(captured[0].importBatchId, captured[1].importBatchId)
    }

    @Test
    fun `xem truoc gap 429 tach reason, 503 OPERATION_TIMEOUT, 409 khoa, deu o man xem truoc co thu lai cung id`() = runTest {
        val expected = listOf(
            apiError("RATE_LIMITED", 429, mapOf("reason" to "IMPORT_QUEUE_FULL")) to ImportIssue.QUEUE_FULL,
            apiError("RATE_LIMITED", 429, mapOf("reason" to "IMPORT_STORE_BUSY")) to ImportIssue.STORE_BUSY,
            apiError("UNKNOWN", 429) to ImportIssue.RATE_LIMITED,
            apiError("OPERATION_TIMEOUT", 503, mapOf("reason" to "STATEMENT_TIMEOUT")) to ImportIssue.TIMEOUT,
            apiError("IMPORT_IN_PROGRESS", 409, mapOf("reason" to "DEADLOCK")) to ImportIssue.LOCK_CONFLICT
        )
        expected.forEach { (error, issue) ->
            captured.clear()
            failWith(error)
            val vm = readyVm()
            vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
            assertEquals(issue, vm.uiState.value.previewFailure?.issue)
            assertNotNull("giữ tệp để thử lại", vm.uiState.value.file)
            vm.onEvent(StatementImportUiEvent.OnRetryPreview)
            assertEquals(captured[0].importBatchId, captured[1].importBatchId)
        }
    }

    @Test
    fun `413 cua nginx khong phai JSON ve buoc chon tep voi cau Tep qua lon, 413 phuc tap dung nhom rieng`() = runTest {
        failWith(apiError("UNKNOWN", 413))
        val vm = readyVm()
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        val failure = vm.uiState.value.fileFailure!!
        assertEquals(ImportIssue.FILE_TOO_LARGE, failure.issue)
        assertEquals(R.string.recon_imp_err_too_large_plain, ImportLabels.pickIssueRes(failure))

        failWith(apiError("IMPORT_FILE_TOO_LARGE", 413, mapOf("reason" to "SHEET_DIMENSION", "max_rows" to 5000.0)))
        val vm2 = readyVm()
        vm2.onEvent(StatementImportUiEvent.OnPreviewClicked)
        assertEquals(R.string.recon_imp_err_too_complex, ImportLabels.pickIssueRes(vm2.uiState.value.fileFailure!!))
    }

    @Test
    fun `401 AUTH_TOKEN_INVALID khi xem truoc khong hien loi M10`() = runTest {
        failWith(apiError("AUTH_TOKEN_INVALID", 401))
        val vm = readyVm()
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        val s = vm.uiState.value
        assertNull(s.previewFailure)
        assertNull(s.fileFailure)
        assertFalse(s.previewLoading)
    }

    @Test
    fun `dong tien hong 422 ve buoc chon tep kem so dong va ly do, khong co noi dung o`() = runTest {
        failWith(
            apiError(
                "IMPORT_FILE_INVALID",
                details = mapOf(
                    "reason" to "ROW_MONEY_UNREADABLE", "total_bad_rows" to 2.0,
                    "rows" to listOf(mapOf("row" to 17.0, "reason" to "AMOUNT_INVALID"), mapOf("row" to 63.0, "reason" to "BOTH_SIDES_SET"))
                )
            )
        )
        val vm = readyVm()
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        val failure = vm.uiState.value.fileFailure!!
        assertEquals(ImportIssue.FILE_INVALID, failure.issue)
        assertEquals(listOf(ImportBadRow(17, "AMOUNT_INVALID"), ImportBadRow(63, "BOTH_SIDES_SET")), failure.badRows)
        assertEquals(R.string.recon_imp_err_invalid_money_rows, ImportLabels.pickIssueRes(failure))
    }

    @Test
    fun `DUPLICATE_REQUEST sinh batch moi chay lai mot lan va bao bang thong bao`() = runTest {
        var calls = 0
        coEvery { previewImport(any()) } answers {
            captured += firstArg<PreviewImportParams>()
            if (++calls == 1) AppResult.Failure(apiError("DUPLICATE_REQUEST", 409)) else AppResult.Success(importPreview())
        }
        val vm = readyVm()
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
            assertEquals(StatementImportUiEffect.NavigateToPreview, awaitItem())
            assertEquals(StatementImportUiEffect.ShowMessage(R.string.recon_err_duplicate_request), awaitItem())
        }
        assertEquals(2, captured.size)
        assertNotEquals(captured[0].importBatchId, captured[1].importBatchId)
        assertNotNull(vm.uiState.value.preview)
    }

    @Test
    fun `DUPLICATE_REQUEST lap lai thi dung lai o loi chung, khong vong lap`() = runTest {
        failWith(apiError("DUPLICATE_REQUEST", 409))
        val vm = readyVm()
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        assertEquals(2, captured.size)
        assertEquals(ImportIssue.GENERIC, vm.uiState.value.previewFailure?.issue)
        assertFalse(vm.uiState.value.previewLoading)
    }

    @Test
    fun `goi khong ho tro thay toan man, xoa ban sao tep`() = runTest {
        failWith(apiError("ENTITLEMENT_REQUIRED", 403))
        val vm = readyVm()
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        assertTrue(vm.uiState.value.planUnsupported)
        assertNull(vm.uiState.value.file)
        verify { discardFile("/cache/recon_import/f1.xlsx") }
        assertFalse(vm.uiState.value.canPreview)
        vm.uiEffect.test {
            assertEquals(StatementImportUiEffect.NavigateToPreview, awaitItem())
            vm.onEvent(StatementImportUiEvent.OnLeaveFlowClicked)
            assertEquals(StatementImportUiEffect.ExitFlow, awaitItem())
        }
    }

    @Test
    fun `mat quyen giua chung thi xoa tep va roi luong`() = runTest {
        failWith(apiError("PERMISSION_DENIED", 403))
        val vm = readyVm()
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
            assertEquals(StatementImportUiEffect.NavigateToPreview, awaitItem())
            assertEquals(StatementImportUiEffect.ExitFlow, awaitItem())
        }
        verify { discardFile("/cache/recon_import/f1.xlsx") }
        assertNull(vm.uiState.value.file)
    }

    @Test
    fun `thue bao het han giua chung thi bat bieu ngu chi doc, giu tep va quay lai buoc chon`() = runTest {
        failWith(apiError("SUBSCRIPTION_READ_ONLY", 403))
        val vm = readyVm()
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
            assertEquals(StatementImportUiEffect.NavigateToPreview, awaitItem())
            assertEquals(StatementImportUiEffect.NavigateBackToPick, awaitItem())
        }
        assertTrue(vm.uiState.value.isReadOnly)
        assertNotNull(vm.uiState.value.file)
        assertEquals(PreviewHint.EXPIRED, vm.uiState.value.previewHint)
        assertFalse(vm.uiState.value.canPreview)
    }

    @Test
    fun `thue bao chi doc hoac mat mang thi khong bam xem truoc duoc`() = runTest {
        val vm = readyVm()
        vm.onEvent(StatementImportUiEvent.OnConnectivityChanged(false))
        assertEquals(PreviewHint.OFFLINE, vm.uiState.value.previewHint)
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        coVerify(exactly = 0) { previewImport(any()) }
        vm.onEvent(StatementImportUiEvent.OnConnectivityChanged(true))
        checker.setSubscriptionReadOnly(true)
        assertTrue(vm.uiState.value.isReadOnly)
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        coVerify(exactly = 0) { previewImport(any()) }
    }

    @Test
    fun `mo man xem truoc ma chua co ket qua thi tu chay lai neu du du lieu`() = runTest {
        val vm = readyVm()
        vm.onEvent(StatementImportUiEvent.OnPreviewScreenOpened)
        assertNotNull(vm.uiState.value.preview)
        coVerify(exactly = 1) { previewImport(any()) }
        // Đã có kết quả thì không gọi lại.
        vm.onEvent(StatementImportUiEvent.OnPreviewScreenOpened)
        coVerify(exactly = 1) { previewImport(any()) }
    }

    @Test
    fun `mo man xem truoc ma khong con tep thi quay ve buoc chon tep`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnPreviewScreenOpened)
            assertEquals(StatementImportUiEffect.NavigateBackToPick, awaitItem())
        }
    }

    @Test
    fun `nut quay lai buoc chon tep phat hieu ung`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnBackToPickClicked)
            assertEquals(StatementImportUiEffect.NavigateBackToPick, awaitItem())
        }
    }

    // ------------------------------------------------------------ ô tích xác nhận, dòng lỗi

    @Test
    fun `o tich xac nhan so du va dong loi duoc luu trong state`() = runTest {
        coEvery { previewImport(any()) } returns AppResult.Success(
            importPreview(check = BalanceCheck.SKIPPED, invalid = listOf(InvalidStatementRow(42, "DATE_INVALID")))
        )
        val vm = readyVm()
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        val s = vm.uiState.value
        assertTrue(s.needsBalanceConfirm)
        assertTrue(s.needsInvalidConfirm)
        assertFalse(s.balanceConfirmed)
        assertFalse(s.invalidConfirmed)
        vm.onEvent(StatementImportUiEvent.OnBalanceConfirmToggled(true))
        vm.onEvent(StatementImportUiEvent.OnInvalidConfirmToggled(true))
        assertTrue(vm.uiState.value.balanceConfirmed)
        assertTrue(vm.uiState.value.invalidConfirmed)
        assertTrue("pha 2: đã tích hết thì ghi được", vm.uiState.value.canCommit)
        // Xem trước lại thì các ô tích phải tích lại.
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        assertFalse(vm.uiState.value.balanceConfirmed)
        assertFalse(vm.uiState.value.invalidConfirmed)
    }

    @Test
    fun `mo va dong bang tat ca dong loi`() = runTest {
        val vm = vm()
        vm.onEvent(StatementImportUiEvent.OnShowAllInvalidRows)
        assertTrue(vm.uiState.value.invalidSheetOpen)
        vm.onEvent(StatementImportUiEvent.OnDismissAllInvalidRows)
        assertFalse(vm.uiState.value.invalidSheetOpen)
    }

    // ------------------------------------------------------------ tệp chia sẻ từ ứng dụng khác

    private fun share(file: com.pos.tax.reconciliation.domain.model.reconciliation.StagedStatementFile? = stagedFile(), multiple: Boolean = false, error: FileCheckError? = null) =
        PendingStatementShare(file = file, error = error, displayName = file?.displayName, multipleFiles = multiple)

    @Test
    fun `tep chia se khi da co quyen thi chon san tep, van phai chon tai khoan neu co nhieu`() = runTest {
        coEvery { getAccounts(any(), any()) } returns AppResult.Success(listOf(bankAccount("a1"), bankAccount("a2", "B")))
        pending.value = share()
        val vm = vm()
        assertEquals("saoke.xlsx", vm.uiState.value.file?.displayName)
        assertNull(vm.uiState.value.selectedAccountId)
        assertNull("đã lấy khỏi hộp chờ", pending.value)
        assertEquals(PreviewHint.ACCOUNT, vm.uiState.value.previewHint)
    }

    @Test
    fun `tep chia se chi co mot tai khoan BANK thi tu chon san`() = runTest {
        pending.value = share()
        val vm = vm()
        assertEquals("acc-1", vm.uiState.value.selectedAccountId)
        assertNull(vm.uiState.value.previewHint)
        assertTrue(vm.uiState.value.canPreview)
    }

    @Test
    fun `tep chia se den khi dang mo luong thi nhan ngay`() = runTest {
        val vm = vm()
        assertNull(vm.uiState.value.file)
        pending.value = share()
        assertEquals("saoke.xlsx", vm.uiState.value.file?.displayName)
        assertNull(pending.value)
    }

    @Test
    fun `nhieu tep cung luc dung tep dau tien va bao bang thong bao`() = runTest {
        pending.value = share(multiple = true)
        val vm = vm()
        vm.uiEffect.test {
            assertEquals(StatementImportUiEffect.ShowMessage(R.string.recon_imp_multi_file), awaitItem())
        }
        assertNotNull(vm.uiState.value.file)
    }

    @Test
    fun `tep chia se sai duoi hoac qua lon hien loi trong the tep`() = runTest {
        pending.value = share(file = null, error = FileCheckError.TYPE)
        val vm = vm()
        assertNull(vm.uiState.value.file)
        assertEquals(ImportIssue.FILE_TYPE, vm.uiState.value.fileFailure?.issue)
    }

    @Test
    fun `khong co quyen thi khong lay tep chia se, de man dieu huong xoa ban sao`() = runTest {
        checker.update(listOf(Permissions.SALE_CREATE))
        pending.value = share()
        val vm = vm()
        assertNull(vm.uiState.value.file)
        assertNotNull("giữ nguyên để NavGraph hủy", pending.value)
        coVerify(exactly = 0) { getAccounts(any(), any()) }
    }

    @Test
    fun `chua nap quyen thi cho, nap xong moi nhan tep chia se`() = runTest {
        checker.clear()
        pending.value = share()
        val vm = vm()
        assertNull(vm.uiState.value.file)
        assertNotNull(pending.value)
        checker.update(listOf(Permissions.RECONCILIATION_MANAGE))
        assertNotNull(vm.uiState.value.file)
        assertNull(pending.value)
    }

    @Test
    fun `goi khong ho tro thi huy tep chia se`() = runTest {
        coEvery { getAccounts(any(), any()) } returns AppResult.Failure(apiError("ENTITLEMENT_REQUIRED", 403))
        pending.value = share()
        val vm = vm()
        assertTrue(vm.uiState.value.planUnsupported)
        verify(atLeast = 1) { discardPending() }
    }

    @Test
    fun `nhan tep moi khi buoc xem truoc dang mo thi hoi truoc khi thay`() = runTest {
        val vm = readyVm()
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        coEvery { stageFile(any()) } returns StageResult.Staged(stagedFile("/cache/recon_import/f2.csv", "moi.csv"))
        val newer = share(stagedFile("/cache/recon_import/f2.csv", "moi.csv"))
        pending.value = newer
        assertEquals(newer, vm.uiState.value.replacePrompt)
        assertEquals("saoke.xlsx", vm.uiState.value.file?.displayName)
        assertNotNull(vm.uiState.value.preview)

        vm.uiEffect.test {
            assertEquals(StatementImportUiEffect.NavigateToPreview, awaitItem())
            vm.onEvent(StatementImportUiEvent.OnReplaceShareConfirmed)
            assertEquals(StatementImportUiEffect.NavigateBackToPick, awaitItem())
        }
        assertNull(vm.uiState.value.replacePrompt)
        assertEquals("moi.csv", vm.uiState.value.file?.displayName)
        assertNull(vm.uiState.value.preview)
        verify { discardFile("/cache/recon_import/f1.xlsx") }
    }

    @Test
    fun `giu tep cu thi xoa ban sao cua tep moi nhan`() = runTest {
        val vm = readyVm()
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        pending.value = share(stagedFile("/cache/recon_import/f2.csv", "moi.csv"))
        vm.onEvent(StatementImportUiEvent.OnReplaceShareDismissed)
        verify { discardFile("/cache/recon_import/f2.csv") }
        assertNull(vm.uiState.value.replacePrompt)
        assertEquals("saoke.xlsx", vm.uiState.value.file?.displayName)
        assertNotNull(vm.uiState.value.preview)
    }

    // ------------------------------------------------------------ kết nối

    @Test
    fun `doi trang thai mang cap nhat state`() = runTest {
        val vm = vm()
        assertTrue(vm.uiState.value.isOnline)
        vm.onEvent(StatementImportUiEvent.OnConnectivityChanged(false))
        assertFalse(vm.uiState.value.isOnline)
        vm.onEvent(StatementImportUiEvent.OnConnectivityChanged(true))
        assertTrue(vm.uiState.value.isOnline)
    }

    @Test
    fun `loi khong xac dinh duoc cung la khoi loi co thu lai`() = runTest {
        failWith(AppError.Unknown(IOException("boom")))
        val vm = readyVm()
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        assertEquals(ImportIssue.GENERIC, vm.uiState.value.previewFailure?.issue)
        assertFalse(vm.uiState.value.previewLoading)
    }
}

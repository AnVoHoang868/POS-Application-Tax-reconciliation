package com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.reconciliation.ColumnMapping
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportRequest
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportSummary
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconErrorCode
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementLimits
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountsUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.GetImportMappingUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.ImportStatementUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.SaveImportMappingUseCase
import com.pos.tax.reconciliation.ui.feature.reconciliation.apiErr
import com.pos.tax.reconciliation.ui.feature.reconciliation.bankAccount
import com.pos.tax.reconciliation.ui.feature.reconciliation.importSummary
import com.pos.tax.reconciliation.ui.feature.reconciliation.mapping
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** M10 import: bank accounts, saved mapping, file limits, preview then write with one batch id, errors. */
@OptIn(ExperimentalCoroutinesApi::class)
class StatementImportViewModelTest {

    private val getAccounts = mockk<GetAccountsUseCase>()
    private val getMapping = mockk<GetImportMappingUseCase>()
    private val saveMapping = mockk<SaveImportMappingUseCase>()
    private val importStatement = mockk<ImportStatementUseCase>()
    private val requests = mutableListOf<ImportRequest>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getAccounts(any(), any()) } returns AppResult.Success(listOf(bankAccount("a1")))
        coEvery { getMapping(any()) } returns AppResult.Success(null)
        coEvery { saveMapping(any(), any()) } returns AppResult.Success(mapping())
        coEvery { importStatement(any()) } coAnswers {
            val r = firstArg<ImportRequest>()
            requests += r
            AppResult.Success(importSummary(dryRun = r.dryRun))
        }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(handle: SavedStateHandle = SavedStateHandle(), readOnly: Boolean = false) = StatementImportViewModel(
        handle, PermissionChecker().apply { update(emptyList(), subscriptionReadOnly = readOnly) },
        getAccounts, getMapping, saveMapping, importStatement
    )

    private fun StatementImportViewModel.send(vararg events: StatementImportUiEvent) = events.forEach(::onEvent)

    private fun StatementImportViewModel.fillColumns() = send(
        StatementImportUiEvent.OnFieldChanged(MappingField.HeaderRow, "2"),
        StatementImportUiEvent.OnFieldChanged(MappingField.Date, "1"),
        StatementImportUiEvent.OnFieldChanged(MappingField.Description, "4"),
        StatementImportUiEvent.OnFieldChanged(MappingField.Credit, "5")
    )

    private fun StatementImportViewModel.pickOk(name: String = "sao_ke.xlsx") =
        onEvent(StatementImportUiEvent.OnFilePicked(name, 1000, ByteArray(10)))

    /** Opened, one account selected, file picked, columns filled: ready to preview. */
    private fun ready(): StatementImportViewModel = vm().also {
        it.onEvent(StatementImportUiEvent.OnOpen)
        it.pickOk()
        it.fillColumns()
    }

    @Test
    fun `open loads only active bank accounts and a single one is selected`() {
        coEvery { getAccounts(any(), any()) } returns AppResult.Success(
            listOf(bankAccount("a1"), bankAccount("cash", AccountType.CASH), bankAccount("old", status = AccountStatus.INACTIVE))
        )
        val vm = vm()
        vm.onEvent(StatementImportUiEvent.OnOpen)
        assertEquals(listOf("a1"), vm.uiState.value.accounts.map { it.id })
        assertEquals("a1", vm.uiState.value.accountId)
        coVerify { getAccounts(AccountType.BANK, AccountStatus.ACTIVE) }
    }

    @Test
    fun `several accounts need a choice and no bank account is an empty list`() {
        coEvery { getAccounts(any(), any()) } returns AppResult.Success(listOf(bankAccount("a1"), bankAccount("a2")))
        val vm = vm()
        vm.onEvent(StatementImportUiEvent.OnOpen)
        assertNull(vm.uiState.value.accountId)
        coEvery { getAccounts(any(), any()) } returns AppResult.Success(emptyList())
        vm.onEvent(StatementImportUiEvent.OnOpen)
        assertTrue(vm.uiState.value.accounts.isEmpty())
        assertFalse(vm.uiState.value.accountsError)
    }

    @Test
    fun `account load failure is an error with retry`() {
        coEvery { getAccounts(any(), any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.onEvent(StatementImportUiEvent.OnOpen)
        assertTrue(vm.uiState.value.accountsError)
        coEvery { getAccounts(any(), any()) } returns AppResult.Success(listOf(bankAccount("a1")))
        vm.onEvent(StatementImportUiEvent.OnRetryAccounts)
        assertFalse(vm.uiState.value.accountsError)
        assertEquals(1, vm.uiState.value.accounts.size)
    }

    @Test
    fun `saved mapping fills the form with one based numbers`() {
        coEvery { getMapping("a1") } returns AppResult.Success(ColumnMapping(2, 0, 3, credit = 4, debit = 5))
        val vm = vm()
        vm.onEvent(StatementImportUiEvent.OnOpen)
        val s = vm.uiState.value
        assertTrue(s.mappingFromSaved)
        assertFalse(s.mappingLoading)
        assertEquals("2", s.draft.headerRow)
        assertEquals("1", s.draft.date)
        assertEquals("5", s.draft.credit)
    }

    @Test
    fun `no saved mapping keeps what the user typed`() {
        val vm = vm()
        vm.onEvent(StatementImportUiEvent.OnOpen)
        assertFalse(vm.uiState.value.mappingFromSaved)
        assertEquals("1", vm.uiState.value.draft.headerRow)
    }

    @Test
    fun `file over 5 MB is refused on the phone and never sent`() {
        val vm = vm()
        vm.onEvent(StatementImportUiEvent.OnOpen)
        vm.onEvent(StatementImportUiEvent.OnFilePicked("big.xlsx", StatementLimits.MAX_FILE_BYTES + 1, null))
        assertEquals(FileProblem.TooLarge, vm.uiState.value.fileProblem)
        assertFalse(vm.uiState.value.hasFile)
        vm.fillColumns()
        assertFalse(vm.uiState.value.canPreview)
        vm.onEvent(StatementImportUiEvent.OnPreview)
        coVerify(exactly = 0) { importStatement(any()) }
    }

    @Test
    fun `exactly 5 MB is accepted`() {
        val vm = vm()
        vm.onEvent(StatementImportUiEvent.OnOpen)
        vm.onEvent(StatementImportUiEvent.OnFilePicked("a.csv", StatementLimits.MAX_FILE_BYTES, ByteArray(1)))
        assertNull(vm.uiState.value.fileProblem)
        assertTrue(vm.uiState.value.hasFile)
    }

    @Test
    fun `wrong extension and unreadable file are problems`() {
        val vm = vm()
        vm.onEvent(StatementImportUiEvent.OnOpen)
        vm.onEvent(StatementImportUiEvent.OnFilePicked("a.pdf", 10, ByteArray(10)))
        assertEquals(FileProblem.BadType, vm.uiState.value.fileProblem)
        vm.onEvent(StatementImportUiEvent.OnFilePicked("a.csv", 10, null))
        assertEquals(FileProblem.Unreadable, vm.uiState.value.fileProblem)
        vm.pickOk()
        assertNull(vm.uiState.value.fileProblem)
    }

    @Test
    fun `preview sends a dry run with 0 based columns, then write uses the same batch id`() {
        val vm = ready()
        val batch = vm.uiState.value.batchId
        assertTrue(vm.uiState.value.canPreview)
        vm.onEvent(StatementImportUiEvent.OnPreview)
        assertEquals(3, vm.uiState.value.preview?.newRows)
        assertTrue(vm.uiState.value.canCommit)
        vm.onEvent(StatementImportUiEvent.OnCommit)

        assertEquals(listOf(true, false), requests.map { it.dryRun })
        assertEquals(listOf(batch, batch), requests.map { it.importBatchId })
        assertEquals(ColumnMapping(2, 0, 3, credit = 4), requests.first().mapping)
        assertEquals("a1", requests.first().accountId)
        assertEquals(false, vm.uiState.value.result?.dryRun)
        assertNull(vm.uiState.value.preview)
    }

    @Test
    fun `write is not possible before a preview`() {
        val vm = ready()
        assertFalse(vm.uiState.value.canCommit)
        vm.onEvent(StatementImportUiEvent.OnCommit)
        coVerify(exactly = 0) { importStatement(any()) }
    }

    @Test
    fun `nothing new to write blocks the write button`() {
        coEvery { importStatement(any()) } returns AppResult.Success(importSummary(dryRun = true, newRows = 0))
        val vm = ready()
        vm.onEvent(StatementImportUiEvent.OnPreview)
        assertFalse(vm.uiState.value.canCommit)
    }

    @Test
    fun `invalid columns show errors on preview and send nothing`() {
        val vm = vm()
        vm.onEvent(StatementImportUiEvent.OnOpen)
        vm.pickOk()
        assertFalse(vm.uiState.value.showErrors)
        vm.onEvent(StatementImportUiEvent.OnPreview)
        assertTrue(vm.uiState.value.showErrors)
        assertFalse(vm.uiState.value.validation.valid)
        coVerify(exactly = 0) { importStatement(any()) }
    }

    @Test
    fun `editing after a preview drops the preview`() {
        val vm = ready()
        vm.onEvent(StatementImportUiEvent.OnPreview)
        vm.onEvent(StatementImportUiEvent.OnFieldChanged(MappingField.Credit, "6"))
        assertNull(vm.uiState.value.preview)
        assertFalse(vm.uiState.value.canCommit)
    }

    @Test
    fun `write saves the mapping when the switch is on and imported effect fires`() = runTest {
        val vm = ready()
        vm.onEvent(StatementImportUiEvent.OnPreview)
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnCommit)
            assertEquals(StatementImportUiEffect.Imported, awaitItem())
        }
        coVerifyOrder {
            importStatement(match { !it.dryRun })
            saveMapping("a1", ColumnMapping(2, 0, 3, credit = 4))
        }
        assertFalse(vm.uiState.value.mappingSaveFailed)
    }

    @Test
    fun `write does not save the mapping when the switch is off`() {
        val vm = ready()
        vm.onEvent(StatementImportUiEvent.OnRememberChanged(false))
        vm.onEvent(StatementImportUiEvent.OnPreview)
        vm.onEvent(StatementImportUiEvent.OnCommit)
        coVerify(exactly = 0) { saveMapping(any(), any()) }
        assertTrue(vm.uiState.value.result != null)
    }

    @Test
    fun `a failed mapping save leaves the result valid and raises a light notice`() {
        coEvery { saveMapping(any(), any()) } returns AppResult.Failure(AppError.Network())
        val vm = ready()
        vm.onEvent(StatementImportUiEvent.OnPreview)
        vm.onEvent(StatementImportUiEvent.OnCommit)
        assertTrue(vm.uiState.value.result != null)
        assertTrue(vm.uiState.value.mappingSaveFailed)
    }

    @Test
    fun `a second commit while one is running sends one request`() {
        val vm = ready()
        vm.onEvent(StatementImportUiEvent.OnPreview)
        val gate = CompletableDeferred<AppResult<ImportSummary>>()
        coEvery { importStatement(match { !it.dryRun }) } coAnswers { gate.await() }
        vm.onEvent(StatementImportUiEvent.OnCommit)
        assertEquals(ImportStep.Commit, vm.uiState.value.working)
        vm.onEvent(StatementImportUiEvent.OnCommit)
        gate.complete(AppResult.Success(importSummary(dryRun = false)))
        coVerify(exactly = 1) { importStatement(match { !it.dryRun }) }
        assertNull(vm.uiState.value.working)
    }

    @Test
    fun `error codes map to their own messages`() {
        val cases = mapOf(
            apiErr(ReconErrorCode.FILE_TOO_LARGE, 413) to ImportError.FileTooLarge,
            apiErr(ReconErrorCode.FILE_INVALID, 422) to ImportError.FileInvalid,
            apiErr(ReconErrorCode.MAPPING_REQUIRED, 422) to ImportError.MappingRequired,
            apiErr(ReconErrorCode.ACCOUNT_NOT_BANK, 422) to ImportError.NotBankAccount,
            apiErr(ReconErrorCode.VALIDATION_FAILED, 400) to ImportError.Invalid
        )
        cases.forEach { (error, expected) ->
            coEvery { importStatement(any()) } returns AppResult.Failure(error)
            val vm = ready()
            vm.onEvent(StatementImportUiEvent.OnPreview)
            assertEquals(expected, vm.uiState.value.error)
            assertNull(vm.uiState.value.preview)
            assertNull(vm.uiState.value.working)
        }
        coEvery { importStatement(any()) } returns AppResult.Failure(AppError.Network(isTimeout = true))
        val t = ready()
        t.onEvent(StatementImportUiEvent.OnPreview)
        assertEquals(ImportError.Timeout, t.uiState.value.error)
        coEvery { importStatement(any()) } returns AppResult.Failure(AppError.Network())
        val n = ready()
        n.onEvent(StatementImportUiEvent.OnPreview)
        assertEquals(ImportError.Network, n.uiState.value.error)
    }

    @Test
    fun `after a failed write the batch id changes when the content changes`() {
        val vm = ready()
        vm.onEvent(StatementImportUiEvent.OnPreview)
        val first = vm.uiState.value.batchId
        coEvery { importStatement(match { !it.dryRun }) } returns AppResult.Failure(AppError.Network(isTimeout = true))
        vm.onEvent(StatementImportUiEvent.OnCommit)
        assertEquals("a retry keeps the id", first, vm.uiState.value.batchId)
        vm.onEvent(StatementImportUiEvent.OnFieldChanged(MappingField.Credit, "6"))
        assertNotEquals(first, vm.uiState.value.batchId)
    }

    @Test
    fun `start over gives a clean session with a new batch id`() {
        val vm = ready()
        val first = vm.uiState.value.batchId
        vm.onEvent(StatementImportUiEvent.OnPreview)
        vm.onEvent(StatementImportUiEvent.OnCommit)
        vm.onEvent(StatementImportUiEvent.OnStartOver)
        val s = vm.uiState.value
        assertNotEquals(first, s.batchId)
        assertNull(s.result)
        assertNull(s.fileName)
        assertEquals("", s.draft.date)
    }

    @Test
    fun `batch id lives in the saved state handle and is reused`() {
        val handle = SavedStateHandle()
        val id = vm(handle).uiState.value.batchId
        assertEquals(id, handle.get<String>("recon_import_batch_id"))
        assertEquals(id, vm(handle).uiState.value.batchId)
    }

    @Test
    fun `offline or expired plan cannot preview`() {
        val vm = ready()
        vm.onEvent(StatementImportUiEvent.OnConnectivityChanged(false))
        assertFalse(vm.uiState.value.canPreview)
        vm.onEvent(StatementImportUiEvent.OnPreview)
        coVerify(exactly = 0) { importStatement(any()) }

        val ro = vm(readOnly = true)
        ro.onEvent(StatementImportUiEvent.OnOpen)
        ro.pickOk()
        ro.fillColumns()
        assertFalse(ro.uiState.value.canPreview)
    }
}

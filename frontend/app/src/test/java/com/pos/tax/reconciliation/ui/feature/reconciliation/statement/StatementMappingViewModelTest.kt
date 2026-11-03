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
import com.pos.tax.reconciliation.domain.model.reconciliation.PendingStatementShare
import com.pos.tax.reconciliation.domain.model.reconciliation.PreviewImportParams
import com.pos.tax.reconciliation.domain.model.reconciliation.ResultCounts
import com.pos.tax.reconciliation.domain.model.reconciliation.SaveMappingParams
import com.pos.tax.reconciliation.domain.model.reconciliation.SavedColumnMapping
import com.pos.tax.reconciliation.domain.model.reconciliation.StageResult
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementAmountMode
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementColumnField
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementDateFormat
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountsUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.CommitStatementImportUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.ConsumePendingStatementShareUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.DiscardPendingStatementShareUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.DiscardStatementFileUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.GetSavedStatementMappingUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.ObservePendingStatementShareUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.PreviewStatementImportUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.SaveStatementMappingUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.StageStatementFileUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.StatementFileExistsUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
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
 * M10-S1 bước 2 (pha 3a): IMPORT_MAPPING_REQUIRED mở bước chọn cột, kiểm hợp lệ phía máy khách, gửi lại xem trước với `mapping`
 * cùng tệp và cùng `import_batch_id`, lưu cấu hình (PUT) sau xem trước thành công, các nhánh lỗi, xoay màn hình.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StatementMappingViewModelTest {

    private val getAccounts = mockk<GetAccountsUseCase>()
    private val previewImport = mockk<PreviewStatementImportUseCase>()
    private val commitImport = mockk<CommitStatementImportUseCase>()
    private val stageFile = mockk<StageStatementFileUseCase>()
    private val fileExists = mockk<StatementFileExistsUseCase>()
    private val discardFile = mockk<DiscardStatementFileUseCase>(relaxed = true)
    private val observePending = mockk<ObservePendingStatementShareUseCase>()
    private val consumePending = mockk<ConsumePendingStatementShareUseCase>()
    private val discardPending = mockk<DiscardPendingStatementShareUseCase>(relaxed = true)
    private val getSavedMapping = mockk<GetSavedStatementMappingUseCase>()
    private val saveMapping = mockk<SaveStatementMappingUseCase>()
    private val pending = MutableStateFlow<PendingStatementShare?>(null)
    private val checker = PermissionChecker()
    private val previewCalls = mutableListOf<PreviewImportParams>()
    private val commitCalls = mutableListOf<PreviewImportParams>()
    private val saveCalls = mutableListOf<SaveMappingParams>()

    private val headers = listOf("Ngày GD", "Diễn giải", "Số tiền", "Có", "Nợ", "Số dư", "Mã GD")
    private val requiredDetails: Map<String, Any?> = mapOf(
        "profile_code" to "GENERIC",
        "required_fields" to listOf("date", "content", "debit", "credit"),
        "headers" to headers
    )

    /** Xem trước lần đầu (không `mapping`) báo cần chọn cột; có `mapping` thì thành công. */
    private fun previewNeedsMappingFirst() {
        coEvery { previewImport(any()) } answers {
            val params = firstArg<PreviewImportParams>()
            previewCalls += params
            if (params.mappingJson == null) AppResult.Failure(apiError("IMPORT_MAPPING_REQUIRED", details = requiredDetails))
            else AppResult.Success(importPreview())
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        checker.update(listOf(Permissions.RECONCILIATION_MANAGE, Permissions.ACCOUNT_MANAGE))
        coEvery { getAccounts(AccountType.BANK, AccountStatus.ACTIVE) } returns AppResult.Success(listOf(bankAccount()))
        previewNeedsMappingFirst()
        coEvery { commitImport(any()) } answers {
            commitCalls += firstArg<PreviewImportParams>()
            AppResult.Success(importPreview(results = ResultCounts(matched = 1)))
        }
        coEvery { getSavedMapping(any()) } returns AppResult.Success(null)
        coEvery { saveMapping(any()) } answers {
            saveCalls += firstArg<SaveMappingParams>()
            AppResult.Success(savedMapping())
        }
        coEvery { stageFile(any()) } returns StageResult.Staged(stagedFile())
        every { fileExists(any()) } returns true
        every { observePending() } returns pending
        every { consumePending() } answers { pending.value.also { pending.value = null } }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun savedMapping() = SavedColumnMapping(
        accountId = "acc-1", profile = "GENERIC", columns = emptyMap(), amountMode = null, dateFormat = null, thousandSeparator = null
    )

    private fun newVm(handle: SavedStateHandle = SavedStateHandle()) = StatementImportViewModel(
        handle, checker, getAccounts, previewImport, stageFile, fileExists, discardFile,
        observePending, consumePending, discardPending, commitImport, getSavedMapping, saveMapping
    )

    /** Đã chọn tệp, đã xem trước và máy chủ báo cần chọn cột (đang ở bước chọn cột). */
    private fun mappingVm(handle: SavedStateHandle = SavedStateHandle()): StatementImportViewModel {
        val vm = newVm(handle)
        vm.onEvent(StatementImportUiEvent.OnFilePicked("content://provider/doc/1"))
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        // Bỏ NavigateToPreview và NavigateToMapping đã xếp hàng để từng test chỉ thấy hiệu ứng của chính nó.
        runBlocking { vm.uiEffect.test { cancelAndIgnoreRemainingEvents() } }
        return vm
    }

    private fun select(vm: StatementImportViewModel, field: StatementColumnField, label: String?) =
        vm.onEvent(StatementImportUiEvent.OnMappingColumnSelected(field, label))

    /** Chọn đủ trường bắt buộc của cách ghi hai cột Có/Nợ và định dạng ngày. */
    private fun fillRequired(vm: StatementImportViewModel) {
        select(vm, StatementColumnField.DATE, "Ngày GD")
        select(vm, StatementColumnField.CONTENT, "Diễn giải")
        select(vm, StatementColumnField.CREDIT, "Có")
        select(vm, StatementColumnField.DEBIT, "Nợ")
        vm.onEvent(StatementImportUiEvent.OnMappingDateFormatSelected(StatementDateFormat.DMY_SLASH_TIME))
    }

    private val expectedJson =
        """{"profile":"GENERIC","columns":{"date":"Ngày GD","debit":"Nợ","credit":"Có","content":"Diễn giải"},""" +
            """"date_formats":["dd/MM/yyyy HH:mm:ss"],"amount_mode":"DEBIT_CREDIT_COLUMNS","thousand_separator":","}"""

    // ------------------------------------------------------------ mở bước chọn cột

    @Test
    fun `IMPORT_MAPPING_REQUIRED mo buoc chon cot voi nhan cot va cach ghi tien goi y`() = runTest {
        val vm = newVm()
        vm.onEvent(StatementImportUiEvent.OnFilePicked("content://provider/doc/1"))
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
            assertEquals(StatementImportUiEffect.NavigateToPreview, awaitItem())
            assertEquals(StatementImportUiEffect.NavigateToMapping, awaitItem())
        }
        val s = vm.uiState.value
        assertEquals(headers, s.mapping.draft?.headers)
        assertEquals(StatementAmountMode.DEBIT_CREDIT_COLUMNS, s.mapping.draft?.amountMode)
        assertEquals("GENERIC", s.mapping.draft?.profileCode)
        assertTrue("lần đầu chưa gửi mapping nên chưa có lỗi", s.mapping.failure == null)
        assertFalse(s.previewLoading)
        assertEquals(3, s.totalSteps)
        assertNull(s.fileFailure)
        coVerify(exactly = 1) { getSavedMapping("acc-1") }
    }

    @Test
    fun `required_fields co direction thi goi y mot cot kem cot chieu`() = runTest {
        coEvery { previewImport(any()) } returns AppResult.Failure(
            apiError(
                "IMPORT_MAPPING_REQUIRED",
                details = mapOf("required_fields" to listOf("date", "content", "amount", "direction"), "headers" to headers)
            )
        )
        val vm = mappingVm()
        assertEquals(StatementAmountMode.AMOUNT_WITH_DIRECTION, vm.uiState.value.mapping.draft?.amountMode)
    }

    @Test
    fun `nhan cot qua dai hoac trong bi bo, nhan trung chi giu mot`() = runTest {
        val long = "x".repeat(101)
        coEvery { previewImport(any()) } returns AppResult.Failure(
            apiError("IMPORT_MAPPING_REQUIRED", details = mapOf("headers" to listOf("Ngày", "  ", long, "Ngày", "Số tiền")))
        )
        val vm = mappingVm()
        assertEquals(listOf("Ngày", "Số tiền"), vm.uiState.value.mapping.draft?.headers)
    }

    @Test
    fun `khong co nhan cot thi trang thai rong, khong lay goi y`() = runTest {
        coEvery { previewImport(any()) } returns AppResult.Failure(
            apiError("IMPORT_MAPPING_REQUIRED", details = mapOf("profile_code" to "GENERIC"))
        )
        val vm = mappingVm()
        val s = vm.uiState.value
        assertEquals(emptyList<String>(), s.mapping.draft?.headers)
        assertFalse(s.mapping.prefillLoading)
        assertFalse(s.canSubmitMapping)
        coVerify(exactly = 0) { getSavedMapping(any()) }
    }

    @Test
    fun `goi y tu cau hinh da luu chi nhan cot co nhan trong tep nay`() = runTest {
        coEvery { getSavedMapping("acc-1") } returns AppResult.Success(
            SavedColumnMapping(
                accountId = "acc-1", profile = "GENERIC",
                columns = mapOf(
                    StatementColumnField.DATE to "Ngày GD",
                    StatementColumnField.CONTENT to "Mô tả cũ không còn trong tệp",
                    StatementColumnField.AMOUNT to "Số tiền"
                ),
                amountMode = StatementAmountMode.SIGNED,
                dateFormat = StatementDateFormat.DMY_SLASH,
                thousandSeparator = null
            )
        )
        val vm = mappingVm()
        val draft = vm.uiState.value.mapping.draft!!
        assertEquals(StatementAmountMode.SIGNED, draft.amountMode)
        assertEquals("Ngày GD", draft.labelOf(StatementColumnField.DATE))
        assertEquals("Số tiền", draft.labelOf(StatementColumnField.AMOUNT))
        assertNull("nhãn không có trong tệp bị bỏ", draft.labelOf(StatementColumnField.CONTENT))
        assertEquals(StatementDateFormat.DMY_SLASH, draft.dateFormat)
        assertFalse(vm.uiState.value.mapping.prefillLoading)
    }

    @Test
    fun `lay goi y loi thi bo qua, khong chan viec chon cot`() = runTest {
        coEvery { getSavedMapping(any()) } returns AppResult.Failure(AppError.Network())
        val vm = mappingVm()
        val s = vm.uiState.value
        assertFalse(s.mapping.prefillLoading)
        assertNotNull(s.mapping.draft)
        assertTrue(s.canEditMapping)
    }

    @Test
    fun `dang lay goi y thi khoa cac o va nut tiep tuc`() = runTest {
        val gate = CompletableDeferred<AppResult<SavedColumnMapping?>>()
        coEvery { getSavedMapping(any()) } coAnswers { gate.await() }
        val vm = mappingVm()
        assertTrue(vm.uiState.value.mapping.prefillLoading)
        assertFalse(vm.uiState.value.canEditMapping)
        select(vm, StatementColumnField.DATE, "Ngày GD")
        assertNull("không sửa được khi đang tải gợi ý", vm.uiState.value.mapping.draft?.labelOf(StatementColumnField.DATE))
        gate.complete(AppResult.Success(null))
        assertFalse(vm.uiState.value.mapping.prefillLoading)
        assertTrue(vm.uiState.value.canEditMapping)
    }

    // ------------------------------------------------------------ kiểm hợp lệ phía máy khách

    @Test
    fun `thieu truong bat buoc thi nut tiep tuc mo va hint theo thu tu`() = runTest {
        val vm = mappingVm()
        assertFalse(vm.uiState.value.canSubmitMapping)
        assertEquals(MappingHint.MISSING_REQUIRED, vm.uiState.value.mappingHint)
        select(vm, StatementColumnField.DATE, "Ngày GD")
        select(vm, StatementColumnField.CONTENT, "Diễn giải")
        select(vm, StatementColumnField.CREDIT, "Có")
        assertEquals(MappingHint.MISSING_REQUIRED, vm.uiState.value.mappingHint)
        select(vm, StatementColumnField.DEBIT, "Nợ")
        assertEquals(MappingHint.DATE_FORMAT, vm.uiState.value.mappingHint)
        vm.onEvent(StatementImportUiEvent.OnMappingDateFormatSelected(StatementDateFormat.DMY_SLASH_TIME))
        assertNull(vm.uiState.value.mappingHint)
        assertTrue(vm.uiState.value.canSubmitMapping)
    }

    @Test
    fun `mot cot gan cho hai truong thi bao trung va khong gui`() = runTest {
        val vm = mappingVm()
        fillRequired(vm)
        select(vm, StatementColumnField.DEBIT, "Có")
        val s = vm.uiState.value
        assertEquals(MappingFieldError.DUPLICATE, s.mapping.draft?.fieldErrors?.get(StatementColumnField.DEBIT))
        assertEquals(MappingHint.DUPLICATE, s.mappingHint)
        assertFalse(s.canSubmitMapping)
        vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        assertEquals("chỉ lần xem trước đầu tiên", 1, previewCalls.size)
        select(vm, StatementColumnField.DEBIT, "Nợ")
        assertTrue(vm.uiState.value.canSubmitMapping)
    }

    @Test
    fun `doi cach ghi tien bo cac cot khong con thuoc cach moi`() = runTest {
        val vm = mappingVm()
        fillRequired(vm)
        vm.onEvent(StatementImportUiEvent.OnMappingAmountModeSelected(StatementAmountMode.SIGNED))
        val draft = vm.uiState.value.mapping.draft!!
        assertNull(draft.labelOf(StatementColumnField.CREDIT))
        assertNull(draft.labelOf(StatementColumnField.DEBIT))
        assertEquals("Ngày GD", draft.labelOf(StatementColumnField.DATE))
        assertEquals(MappingHint.MISSING_REQUIRED, vm.uiState.value.mappingHint)
        select(vm, StatementColumnField.AMOUNT, "Số tiền")
        assertNull(vm.uiState.value.mappingHint)
        // Ô không hiện ở cách ghi này thì bỏ qua.
        select(vm, StatementColumnField.CREDIT, "Có")
        assertNull(vm.uiState.value.mapping.draft?.labelOf(StatementColumnField.CREDIT))
    }

    @Test
    fun `nhan khong co trong tep bi tu choi`() = runTest {
        val vm = mappingVm()
        select(vm, StatementColumnField.DATE, "Cột không có trong tệp")
        assertNull(vm.uiState.value.mapping.draft?.labelOf(StatementColumnField.DATE))
    }

    @Test
    fun `o tuy chon chon Khong co thi xoa lua chon, o bat buoc van chon duoc`() = runTest {
        val vm = mappingVm()
        select(vm, StatementColumnField.BALANCE, "Số dư")
        assertEquals("Số dư", vm.uiState.value.mapping.draft?.labelOf(StatementColumnField.BALANCE))
        select(vm, StatementColumnField.BALANCE, null)
        assertNull(vm.uiState.value.mapping.draft?.labelOf(StatementColumnField.BALANCE))
    }

    @Test
    fun `mat mang hoac het han thi nut tiep tuc mo kem hint rieng`() = runTest {
        val vm = mappingVm()
        fillRequired(vm)
        assertTrue(vm.uiState.value.canSubmitMapping)
        vm.onEvent(StatementImportUiEvent.OnConnectivityChanged(false))
        assertFalse(vm.uiState.value.canSubmitMapping)
        assertEquals(MappingHint.OFFLINE, vm.uiState.value.mappingHint)
        vm.onEvent(StatementImportUiEvent.OnConnectivityChanged(true))
        checker.setSubscriptionReadOnly(true)
        assertFalse(vm.uiState.value.canSubmitMapping)
        assertEquals(MappingHint.EXPIRED, vm.uiState.value.mappingHint)
        vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        assertEquals(1, previewCalls.size)
    }

    @Test
    fun `bang chon cot mo va dong qua su kien`() = runTest {
        val vm = mappingVm()
        vm.onEvent(StatementImportUiEvent.OnMappingSheetOpened(MappingSheet.Column(StatementColumnField.DATE)))
        assertEquals(MappingSheet.Column(StatementColumnField.DATE), vm.uiState.value.mapping.sheet)
        select(vm, StatementColumnField.DATE, "Ngày GD")
        assertNull("chọn xong thì đóng bảng", vm.uiState.value.mapping.sheet)
        vm.onEvent(StatementImportUiEvent.OnMappingSheetOpened(MappingSheet.DateFormat))
        assertEquals(MappingSheet.DateFormat, vm.uiState.value.mapping.sheet)
        vm.onEvent(StatementImportUiEvent.OnMappingSheetDismissed)
        assertNull(vm.uiState.value.mapping.sheet)
    }

    // ------------------------------------------------------------ gửi lại xem trước và lưu cấu hình

    @Test
    fun `tiep tuc gui lai xem truoc voi mapping, cung tep va cung import_batch_id`() = runTest {
        val vm = mappingVm()
        fillRequired(vm)
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
            assertEquals(StatementImportUiEffect.NavigateToPreview, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(2, previewCalls.size)
        val first = previewCalls[0]
        val second = previewCalls[1]
        assertNull(first.mappingJson)
        assertEquals(expectedJson, second.mappingJson)
        assertEquals(first.importBatchId, second.importBatchId)
        assertEquals(first.file, second.file)
        assertEquals(first.accountId, second.accountId)
        val s = vm.uiState.value
        assertNotNull(s.preview)
        assertEquals(expectedJson, s.mapping.activeJson)
        assertFalse(s.mapping.submitting)
        assertTrue(s.usesManualMapping)
    }

    @Test
    fun `xem truoc thanh cong thi luu cau hinh voi cung chuoi mapping`() = runTest {
        val vm = mappingVm()
        fillRequired(vm)
        vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        assertEquals(listOf(SaveMappingParams("acc-1", expectedJson)), saveCalls)
        assertEquals(MappingSaveStatus.SAVED, vm.uiState.value.mapping.saveStatus)
    }

    @Test
    fun `tat cong tac luu thi khong goi PUT`() = runTest {
        val vm = mappingVm()
        fillRequired(vm)
        vm.onEvent(StatementImportUiEvent.OnMappingSaveToggled(false))
        vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        assertTrue(saveCalls.isEmpty())
        assertEquals(MappingSaveStatus.IDLE, vm.uiState.value.mapping.saveStatus)
        assertNotNull(vm.uiState.value.preview)
    }

    @Test
    fun `luu cau hinh chi sau khi xem truoc thanh cong, xem truoc loi thi khong luu`() = runTest {
        val vm = mappingVm()
        fillRequired(vm)
        coEvery { previewImport(any()) } returns AppResult.Failure(apiError("IMPORT_MAPPING_REQUIRED", details = requiredDetails))
        vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        assertTrue(saveCalls.isEmpty())
        coVerify(exactly = 0) { saveMapping(any()) }
    }

    @Test
    fun `PUT loi mang khong chan xem truoc va ghi, cho thu lai`() = runTest {
        coEvery { saveMapping(any()) } returns AppResult.Failure(AppError.Network())
        val vm = mappingVm()
        fillRequired(vm)
        vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        val failed = vm.uiState.value
        assertEquals(MappingSaveStatus.FAILED, failed.mapping.saveStatus)
        assertEquals(ImportIssue.NETWORK, failed.mapping.saveFailure?.issue)
        assertNotNull("xem trước vẫn còn", failed.preview)
        assertTrue("vẫn ghi được", ImportCommitPolicy.canAttemptCommit(failed))
        assertTrue(failed.canRetrySaveMapping)

        coEvery { saveMapping(any()) } answers {
            saveCalls += firstArg<SaveMappingParams>()
            AppResult.Success(savedMapping())
        }
        vm.onEvent(StatementImportUiEvent.OnRetrySaveMapping)
        assertEquals(MappingSaveStatus.SAVED, vm.uiState.value.mapping.saveStatus)
        assertEquals(listOf(SaveMappingParams("acc-1", expectedJson)), saveCalls)
    }

    @Test
    fun `PUT bi 403 het han thi cap nhat bieu ngu chi doc va khong cho thu lai`() = runTest {
        coEvery { saveMapping(any()) } returns AppResult.Failure(apiError("SUBSCRIPTION_READ_ONLY", 403))
        val vm = mappingVm()
        fillRequired(vm)
        vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        val s = vm.uiState.value
        assertEquals(MappingSaveStatus.FAILED, s.mapping.saveStatus)
        assertEquals(ImportIssue.SUBSCRIPTION_READ_ONLY, s.mapping.saveFailure?.issue)
        assertTrue(s.isReadOnly)
        assertTrue(checker.subscriptionReadOnly.value)
        assertFalse(s.canRetrySaveMapping)
        assertNotNull(s.preview)
    }

    @Test
    fun `PUT cac loi 403 404 422 400 duoc anh xa va co chuoi rieng`() = runTest {
        val cases = mapOf(
            apiError("PERMISSION_DENIED", 403) to ImportIssue.PERMISSION_DENIED,
            apiError("NOT_FOUND", 404) to ImportIssue.ACCOUNT_UNAVAILABLE,
            apiError("IMPORT_ACCOUNT_NOT_BANK", 422) to ImportIssue.ACCOUNT_NOT_BANK,
            apiError("VALIDATION_FAILED", 400) to ImportIssue.INVALID_MAPPING
        )
        cases.forEach { (error, issue) ->
            coEvery { saveMapping(any()) } returns AppResult.Failure(error)
            val vm = mappingVm()
            fillRequired(vm)
            vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
            val s = vm.uiState.value
            assertEquals(issue, s.mapping.saveFailure?.issue)
            assertEquals(MappingSaveStatus.FAILED, s.mapping.saveStatus)
            assertNotNull("lỗi PUT không làm mất bản xem trước", s.preview)
            assertTrue(ImportLabels.saveFailureRes(s.mapping.saveFailure) != 0)
        }
    }

    @Test
    fun `chon lai dung cau hinh da luu thi khong goi PUT lan hai`() = runTest {
        val vm = mappingVm()
        fillRequired(vm)
        vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        assertEquals(1, saveCalls.size)
        assertEquals(MappingSaveStatus.SAVED, vm.uiState.value.mapping.saveStatus)
    }

    // ------------------------------------------------------------ lỗi khi gửi lại

    @Test
    fun `IMPORT_MAPPING_REQUIRED lap lai o lai buoc chon cot kem loi, khong tu gui lai`() = runTest {
        val vm = mappingVm()
        fillRequired(vm)
        coEvery { previewImport(any()) } answers {
            previewCalls += firstArg<PreviewImportParams>()
            AppResult.Failure(apiError("IMPORT_MAPPING_REQUIRED", details = requiredDetails))
        }
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
            expectNoEvents()
        }
        val s = vm.uiState.value
        assertEquals(ImportIssue.MAPPING_REQUIRED, s.mapping.failure?.issue)
        assertEquals(R.string.recon_map_err_still_required, ImportLabels.mappingFailureRes(s.mapping.failure!!))
        assertFalse(s.mapping.submitting)
        assertEquals("giữ nguyên lựa chọn để sửa", "Ngày GD", s.mapping.draft?.labelOf(StatementColumnField.DATE))
        assertNull(s.mapping.activeJson)
        assertEquals("đúng một lần gửi lại, không vòng lặp", 2, previewCalls.size)
        assertTrue(saveCalls.isEmpty())
    }

    @Test
    fun `sua lua chon thi xoa loi cu va gui lai duoc`() = runTest {
        val vm = mappingVm()
        fillRequired(vm)
        coEvery { previewImport(any()) } returns AppResult.Failure(apiError("IMPORT_MAPPING_REQUIRED", details = requiredDetails))
        vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        assertNotNull(vm.uiState.value.mapping.failure)
        select(vm, StatementColumnField.CONTENT, "Mã GD")
        assertNull(vm.uiState.value.mapping.failure)
        assertTrue(vm.uiState.value.canSubmitMapping)
    }

    @Test
    fun `mat mang khi gui lai thi o lai buoc chon cot, bam lai duoc voi cung import_batch_id`() = runTest {
        val vm = mappingVm()
        fillRequired(vm)
        coEvery { previewImport(any()) } answers {
            previewCalls += firstArg<PreviewImportParams>()
            AppResult.Failure(AppError.Network())
        }
        vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        assertEquals(ImportIssue.NETWORK, vm.uiState.value.mapping.failure?.issue)
        assertEquals(R.string.recon_map_err_network, ImportLabels.mappingFailureRes(vm.uiState.value.mapping.failure!!))
        assertTrue(vm.uiState.value.canSubmitMapping)

        coEvery { previewImport(any()) } answers {
            previewCalls += firstArg<PreviewImportParams>()
            AppResult.Success(importPreview())
        }
        vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        assertNotNull(vm.uiState.value.preview)
        assertEquals(previewCalls[1].importBatchId, previewCalls[2].importBatchId)
        assertEquals(previewCalls[1].mappingJson, previewCalls[2].mappingJson)
    }

    @Test
    fun `IMPORT_FILE_INVALID khi gui lai hien ly do cua may chu ngay tren man chon cot`() = runTest {
        val vm = mappingVm()
        fillRequired(vm)
        coEvery { previewImport(any()) } returns AppResult.Failure(
            apiError("IMPORT_FILE_INVALID", details = mapOf("reason" to "ROW_MONEY_UNREADABLE", "rows" to listOf(mapOf("row" to 3))))
        )
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
            expectNoEvents()
        }
        val failure = vm.uiState.value.mapping.failure!!
        assertEquals(ImportIssue.FILE_INVALID, failure.issue)
        assertEquals("ROW_MONEY_UNREADABLE", failure.reasonCode)
        assertEquals(R.string.recon_imp_err_invalid_money_rows, ImportLabels.mappingFailureRes(failure))
        assertNull("không đẩy lỗi về bước chọn tệp", vm.uiState.value.fileFailure)
    }

    @Test
    fun `400 VALIDATION_FAILED tren mapping hien loi cach chon cot khong hop le`() = runTest {
        val vm = mappingVm()
        fillRequired(vm)
        coEvery { previewImport(any()) } returns AppResult.Failure(apiError("VALIDATION_FAILED", 400))
        vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        assertEquals(ImportIssue.INVALID_MAPPING, vm.uiState.value.mapping.failure?.issue)
        assertEquals(R.string.recon_map_err_invalid, ImportLabels.mappingFailureRes(vm.uiState.value.mapping.failure!!))
    }

    @Test
    fun `DUPLICATE_REQUEST khi gui lai sinh batch id moi va gui lai dung mot lan voi cung mapping`() = runTest {
        val vm = mappingVm()
        fillRequired(vm)
        var n = 0
        coEvery { previewImport(any()) } answers {
            previewCalls += firstArg<PreviewImportParams>()
            if (n++ == 0) AppResult.Failure(apiError("DUPLICATE_REQUEST", 409)) else AppResult.Success(importPreview())
        }
        vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        assertEquals(3, previewCalls.size)
        assertNotEquals(previewCalls[1].importBatchId, previewCalls[2].importBatchId)
        assertEquals(previewCalls[1].mappingJson, previewCalls[2].mappingJson)
        assertNotNull(vm.uiState.value.preview)

        // Lần hai vẫn trùng thì dừng, không lặp vô hạn.
        previewNeedsMappingFirst()
        val vm2 = mappingVm()
        fillRequired(vm2)
        coEvery { previewImport(any()) } returns AppResult.Failure(apiError("DUPLICATE_REQUEST", 409))
        vm2.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        assertEquals(ImportIssue.GENERIC, vm2.uiState.value.mapping.failure?.issue)
        assertFalse(vm2.uiState.value.mapping.submitting)
    }

    @Test
    fun `loi duot khoat khac duoc xu ly nhu xem truoc thuong`() = runTest {
        val vm = mappingVm()
        fillRequired(vm)
        coEvery { previewImport(any()) } returns AppResult.Failure(apiError("ENTITLEMENT_REQUIRED", 403))
        vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        assertTrue(vm.uiState.value.planUnsupported)
        assertFalse(vm.uiState.value.mapping.submitting)
        assertNull("tệp bị bỏ nên bản nháp bị xóa", vm.uiState.value.mapping.draft)

        previewNeedsMappingFirst()
        val vm2 = mappingVm()
        fillRequired(vm2)
        coEvery { previewImport(any()) } returns AppResult.Failure(apiError("SUBSCRIPTION_READ_ONLY", 403))
        vm2.uiEffect.test {
            vm2.onEvent(StatementImportUiEvent.OnMappingNextClicked)
            assertEquals(StatementImportUiEffect.NavigateBackToPick, awaitItem())
        }
        assertTrue(vm2.uiState.value.isReadOnly)
        assertFalse(vm2.uiState.value.mapping.submitting)

        checker.setSubscriptionReadOnly(false)
        previewNeedsMappingFirst()
        val vm3 = mappingVm()
        fillRequired(vm3)
        coEvery { previewImport(any()) } returns AppResult.Failure(apiError("IMPORT_FILE_TOO_LARGE", 413))
        vm3.uiEffect.test {
            vm3.onEvent(StatementImportUiEvent.OnMappingNextClicked)
            assertEquals(StatementImportUiEffect.NavigateBackToPick, awaitItem())
        }
        assertEquals(ImportIssue.FILE_TOO_LARGE, vm3.uiState.value.fileFailure?.issue)
    }

    @Test
    fun `dang gui khoa o, bo qua bam dup, huy duoc`() = runTest {
        val vm = mappingVm()
        fillRequired(vm)
        val gate = CompletableDeferred<AppResult<com.pos.tax.reconciliation.domain.model.reconciliation.ImportPreview>>()
        coEvery { previewImport(any()) } coAnswers {
            previewCalls += firstArg<PreviewImportParams>()
            gate.await()
        }
        vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        assertEquals("hai cú chạm ra đúng một yêu cầu", 2, previewCalls.size)
        assertTrue(vm.uiState.value.mapping.submitting)
        assertFalse(vm.uiState.value.canEditMapping)
        select(vm, StatementColumnField.CONTENT, "Mã GD")
        assertEquals("Diễn giải", vm.uiState.value.mapping.draft?.labelOf(StatementColumnField.CONTENT))

        vm.onEvent(StatementImportUiEvent.OnMappingCancelSubmit)
        assertFalse(vm.uiState.value.mapping.submitting)
        assertNull(vm.uiState.value.mapping.activeJson)
        assertTrue(saveCalls.isEmpty())
    }

    // ------------------------------------------------------------ xem trước, ghi, chọn lại

    @Test
    fun `ghi gui cung chuoi mapping va cung import_batch_id voi xem truoc`() = runTest {
        val vm = mappingVm()
        fillRequired(vm)
        vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        vm.onEvent(StatementImportUiEvent.OnCommitClicked)
        vm.onEvent(StatementImportUiEvent.OnCommitConfirmed)
        assertEquals(1, commitCalls.size)
        assertEquals(expectedJson, commitCalls[0].mappingJson)
        assertEquals(previewCalls[1].importBatchId, commitCalls[0].importBatchId)
        assertNotNull(vm.uiState.value.result)
    }

    @Test
    fun `thu lai xem truoc sau khi chon cot van gui mapping`() = runTest {
        val vm = mappingVm()
        fillRequired(vm)
        vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        vm.onEvent(StatementImportUiEvent.OnRetryPreview)
        assertEquals(3, previewCalls.size)
        assertEquals(expectedJson, previewCalls[2].mappingJson)
        assertEquals(previewCalls[1].importBatchId, previewCalls[2].importBatchId)
    }

    @Test
    fun `xem truoc dung mapping nhung may chu lai doi chon cot thi quay lai buoc chon cot co loi`() = runTest {
        val vm = mappingVm()
        fillRequired(vm)
        vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        coEvery { previewImport(any()) } returns AppResult.Failure(apiError("IMPORT_MAPPING_REQUIRED", details = requiredDetails))
        vm.uiEffect.test {
            skipItems(1) // NavigateToPreview của lần gửi lại thành công
            vm.onEvent(StatementImportUiEvent.OnRetryPreview)
            assertEquals(StatementImportUiEffect.NavigateToMapping, awaitItem())
        }
        val s = vm.uiState.value
        assertEquals(ImportIssue.MAPPING_REQUIRED, s.mapping.failure?.issue)
        assertNull(s.preview)
        assertNull(s.mapping.activeJson)
        assertEquals("giữ lựa chọn cũ khi nhãn không đổi", "Ngày GD", s.mapping.draft?.labelOf(StatementColumnField.DATE))
    }

    @Test
    fun `chon lai cot tu man xem truoc phat NavigateToMapping, khong khi dang ghi`() = runTest {
        val vm = mappingVm()
        fillRequired(vm)
        vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        vm.uiEffect.test {
            skipItems(1) // NavigateToPreview
            vm.onEvent(StatementImportUiEvent.OnMappingReselectClicked)
            assertEquals(StatementImportUiEffect.NavigateToMapping, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        // Chưa có bản nháp (chưa qua bước chọn cột): bỏ qua.
        val plain = newVm()
        plain.uiEffect.test {
            plain.onEvent(StatementImportUiEvent.OnMappingReselectClicked)
            expectNoEvents()
        }
    }

    @Test
    fun `mo man chon cot khi khong con ban nhap thi quay ve buoc chon tep`() = runTest {
        val plain = newVm()
        plain.uiEffect.test {
            plain.onEvent(StatementImportUiEvent.OnMappingScreenOpened)
            assertEquals(StatementImportUiEffect.NavigateBackToPick, awaitItem())
        }
        val vm = mappingVm()
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnMappingScreenOpened)
            expectNoEvents()
        }
    }

    // ------------------------------------------------------------ xoay màn hình, đổi tệp, quyền

    @Test
    fun `xoay man hinh giu ban nhap, chuoi mapping va batch id`() = runTest {
        val handle = SavedStateHandle()
        val vm = mappingVm(handle)
        fillRequired(vm)
        vm.onEvent(StatementImportUiEvent.OnMappingSaveToggled(false))
        val before = vm.uiState.value.mapping.draft

        val rotated = newVm(handle)
        assertEquals(before, rotated.uiState.value.mapping.draft)
        assertTrue(rotated.uiState.value.canSubmitMapping)

        rotated.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        assertEquals(previewCalls[0].importBatchId, previewCalls.last().importBatchId)

        val rotatedAgain = newVm(handle)
        assertEquals(expectedJson, rotatedAgain.uiState.value.mapping.activeJson)
        // Mở lại màn xem trước sau khi tiến trình bị thu hồi: chạy lại với đúng mapping.
        rotatedAgain.onEvent(StatementImportUiEvent.OnPreviewScreenOpened)
        assertEquals(expectedJson, previewCalls.last().mappingJson)
    }

    @Test
    fun `doi tep hoac tai khoan bo ban nhap, chuoi mapping va sinh batch id moi`() = runTest {
        val vm = mappingVm()
        fillRequired(vm)
        vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
        val oldBatch = previewCalls.last().importBatchId
        coEvery { stageFile(any()) } returns StageResult.Staged(stagedFile("/cache/recon_import/f2.csv", "b.csv"))
        vm.onEvent(StatementImportUiEvent.OnFilePicked("content://provider/doc/2"))
        val s = vm.uiState.value
        assertNull(s.mapping.draft)
        assertNull(s.mapping.activeJson)
        assertNull(s.preview)
        assertEquals(MappingSaveStatus.IDLE, s.mapping.saveStatus)
        assertEquals(2, s.totalSteps)
        vm.onEvent(StatementImportUiEvent.OnPreviewClicked)
        assertNull("tệp mới không dùng lại mapping cũ", previewCalls.last().mappingJson)
        assertNotEquals(oldBatch, previewCalls.last().importBatchId)
    }

    @Test
    fun `bo tep thi xoa ban nhap`() = runTest {
        val vm = mappingVm()
        assertNotNull(vm.uiState.value.mapping.draft)
        vm.onEvent(StatementImportUiEvent.OnRemoveFileClicked)
        assertNull(vm.uiState.value.mapping.draft)
    }

    @Test
    fun `khong co quyen thi cac su kien chon cot bi bo qua`() = runTest {
        checker.update(listOf(Permissions.SALE_CREATE))
        val vm = newVm()
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
            vm.onEvent(StatementImportUiEvent.OnMappingSheetOpened(MappingSheet.DateFormat))
            vm.onEvent(StatementImportUiEvent.OnMappingReselectClicked)
            expectNoEvents()
        }
        assertNull(vm.uiState.value.mapping.sheet)
        assertEquals(0, previewCalls.size)
    }

    @Test
    fun `phan hoi xem truoc co mapping thanh ket qua ghi thi sang man ket qua va khong luu`() = runTest {
        val vm = mappingVm()
        fillRequired(vm)
        coEvery { previewImport(any()) } returns AppResult.Success(
            importPreview(results = ResultCounts(matched = 1), replayed = true)
        )
        vm.uiEffect.test {
            vm.onEvent(StatementImportUiEvent.OnMappingNextClicked)
            assertEquals(StatementImportUiEffect.NavigateToResult, awaitItem())
        }
        assertNotNull(vm.uiState.value.result)
        assertFalse(vm.uiState.value.mapping.submitting)
        assertTrue(saveCalls.isEmpty())
    }
}

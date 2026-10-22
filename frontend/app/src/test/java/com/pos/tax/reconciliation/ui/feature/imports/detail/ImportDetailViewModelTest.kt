package com.pos.tax.reconciliation.ui.feature.imports.detail

import androidx.lifecycle.SavedStateHandle
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptStatus
import com.pos.tax.reconciliation.domain.usecase.importreceipt.CancelImportReceiptUseCase
import com.pos.tax.reconciliation.domain.usecase.importreceipt.GetImportReceiptUseCase
import com.pos.tax.reconciliation.ui.feature.imports.ARG_RECEIPT_ID
import com.pos.tax.reconciliation.ui.feature.imports.IMPORT_CANCEL_REASON_MAX_LENGTH
import com.pos.tax.reconciliation.ui.feature.imports.sampleReceipt
import com.pos.tax.reconciliation.ui.feature.imports.sampleReceiptDetail
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ImportDetailViewModelTest {

    private val getReceipt = mockk<GetImportReceiptUseCase>()
    private val cancelReceipt = mockk<CancelImportReceiptUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getReceipt("r1") } returns AppResult.Success(sampleReceiptDetail())
        coEvery { cancelReceipt(any(), any()) } returns
            AppResult.Success(sampleReceipt(status = ImportReceiptStatus.CANCELLED))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun newVm(cancel: Boolean = true): ImportDetailViewModel {
        val checker = PermissionChecker()
        if (cancel) checker.update(listOf(Permissions.IMPORT_CREATE))
        return ImportDetailViewModel(SavedStateHandle(mapOf(ARG_RECEIPT_ID to "r1")), checker, getReceipt, cancelReceipt)
    }

    private fun ImportDetailViewModel.openCancelWith(reason: String = "Nhập nhầm") {
        onEvent(ImportDetailUiEvent.OnScreenResumed)
        onEvent(ImportDetailUiEvent.OnCancelClick)
        onEvent(ImportDetailUiEvent.OnReasonChanged(reason))
    }

    private fun apiFailure(code: String, details: Map<String, Any?>? = null) =
        AppResult.Failure(AppError.Api(422, code, "Lỗi $code", details))

    @Test
    fun `tai chi tiet phieu khi hien thi`() = runTest {
        val vm = newVm()
        vm.onEvent(ImportDetailUiEvent.OnScreenResumed)
        assertEquals("r1", vm.uiState.value.detail?.receipt?.id)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `loi tai lan dau thi hien loadError va thu lai duoc`() = runTest {
        coEvery { getReceipt("r1") } returnsMany listOf(
            AppResult.Failure(AppError.Network("Mất mạng")),
            AppResult.Success(sampleReceiptDetail())
        )
        val vm = newVm()
        vm.onEvent(ImportDetailUiEvent.OnScreenResumed)
        assertEquals("Mất mạng", vm.uiState.value.loadError)
        vm.onEvent(ImportDetailUiEvent.OnRetry)
        assertNull(vm.uiState.value.loadError)
        assertEquals("r1", vm.uiState.value.detail?.receipt?.id)
    }

    @Test
    fun `loi khi tai lai nhung da co du lieu thi giu du lieu cu`() = runTest {
        val vm = newVm()
        vm.onEvent(ImportDetailUiEvent.OnScreenResumed)
        coEvery { getReceipt("r1") } returns AppResult.Failure(AppError.Network("Mất mạng"))
        vm.onEvent(ImportDetailUiEvent.OnScreenResumed)
        assertEquals("r1", vm.uiState.value.detail?.receipt?.id)
        assertNull(vm.uiState.value.loadError)
    }

    @Test
    fun `nut huy chi hien khi co quyen va phieu chua huy`() = runTest {
        val vm = newVm()
        vm.onEvent(ImportDetailUiEvent.OnScreenResumed)
        assertTrue(vm.uiState.value.canShowCancelButton)

        val noPerm = newVm(cancel = false)
        noPerm.onEvent(ImportDetailUiEvent.OnScreenResumed)
        assertFalse(noPerm.uiState.value.canShowCancelButton)
    }

    @Test
    fun `phieu da huy thi khong mo hop thoai huy`() = runTest {
        coEvery { getReceipt("r1") } returns AppResult.Success(
            sampleReceiptDetail(sampleReceipt(status = ImportReceiptStatus.CANCELLED))
        )
        val vm = newVm()
        vm.onEvent(ImportDetailUiEvent.OnScreenResumed)
        vm.onEvent(ImportDetailUiEvent.OnCancelClick)
        assertFalse(vm.uiState.value.showCancelDialog)
    }

    @Test
    fun `mo hop thoai huy xoa ly do cu`() = runTest {
        val vm = newVm()
        vm.openCancelWith("abc")
        assertTrue(vm.uiState.value.showCancelDialog)
        vm.onEvent(ImportDetailUiEvent.OnDismissCancel)
        vm.onEvent(ImportDetailUiEvent.OnCancelClick)
        assertEquals("", vm.uiState.value.cancelReason)
    }

    @Test
    fun `ly do huy bi cat o 500 ky tu`() = runTest {
        val vm = newVm()
        vm.openCancelWith("x".repeat(IMPORT_CANCEL_REASON_MAX_LENGTH + 20))
        assertEquals(IMPORT_CANCEL_REASON_MAX_LENGTH, vm.uiState.value.cancelReason.length)
    }

    @Test
    fun `ly do trong thi khong xac nhan huy duoc`() = runTest {
        val vm = newVm()
        vm.openCancelWith("   ")
        assertFalse(vm.uiState.value.canConfirmCancel)
        vm.onEvent(ImportDetailUiEvent.OnConfirmCancel)
        coVerify(exactly = 0) { cancelReceipt(any(), any()) }
    }

    @Test
    fun `huy thanh cong gui ly do da bo khoang trang bao Cancelled va tai lai`() = runTest {
        val vm = newVm()
        vm.openCancelWith("  Nhập nhầm  ")
        vm.onEvent(ImportDetailUiEvent.OnConfirmCancel)

        coVerify { cancelReceipt("r1", "Nhập nhầm") }
        coVerify(exactly = 2) { getReceipt("r1") }
        assertEquals(ImportDetailUiEffect.Cancelled, vm.uiEffect.first())
        assertFalse(vm.uiState.value.showCancelDialog)
        assertFalse(vm.uiState.value.isCancelling)
    }

    @Test
    fun `IMPORT_CANNOT_CANCEL hien hop thoai ly do thay vi toast`() = runTest {
        coEvery { cancelReceipt(any(), any()) } returns
            apiFailure("IMPORT_CANNOT_CANCEL", mapOf("reason" to "DEBT_PAID"))
        val vm = newVm()
        vm.openCancelWith()
        vm.onEvent(ImportDetailUiEvent.OnConfirmCancel)

        assertEquals(ImportCancelBlock.DEBT_PAID, vm.uiState.value.cancelBlock)
        assertFalse(vm.uiState.value.showCancelDialog)
        assertFalse(vm.uiState.value.isCancelling)
        vm.onEvent(ImportDetailUiEvent.OnDismissBlocked)
        assertNull(vm.uiState.value.cancelBlock)
    }

    @Test
    fun `IMPORT_CANNOT_CANCEL ly do la thi dung OTHER`() = runTest {
        coEvery { cancelReceipt(any(), any()) } returns apiFailure("IMPORT_CANNOT_CANCEL", mapOf("reason" to "LA"))
        val vm = newVm()
        vm.openCancelWith()
        vm.onEvent(ImportDetailUiEvent.OnConfirmCancel)
        assertEquals(ImportCancelBlock.OTHER, vm.uiState.value.cancelBlock)
    }

    @Test
    fun `STATE_CONFLICT bao toast va tai lai phieu`() = runTest {
        coEvery { cancelReceipt(any(), any()) } returns apiFailure("STATE_CONFLICT")
        val vm = newVm()
        vm.openCancelWith()
        vm.onEvent(ImportDetailUiEvent.OnConfirmCancel)

        assertEquals(ImportDetailUiEffect.ShowToast("Lỗi STATE_CONFLICT"), vm.uiEffect.first())
        assertFalse(vm.uiState.value.showCancelDialog)
        coVerify(exactly = 2) { getReceipt("r1") }
    }

    @Test
    fun `loi khac bao toast va giu hop thoai de thu lai`() = runTest {
        coEvery { cancelReceipt(any(), any()) } returns AppResult.Failure(AppError.Network("Mất mạng"))
        val vm = newVm()
        vm.openCancelWith()
        vm.onEvent(ImportDetailUiEvent.OnConfirmCancel)

        assertEquals(ImportDetailUiEffect.ShowToast("Mất mạng"), vm.uiEffect.first())
        assertTrue(vm.uiState.value.showCancelDialog)
        assertFalse(vm.uiState.value.isCancelling)
    }
}

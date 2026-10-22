package com.pos.tax.reconciliation.ui.feature.imports.list

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptFilter
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptStatus
import com.pos.tax.reconciliation.domain.usecase.importreceipt.GetImportReceiptsUseCase
import com.pos.tax.reconciliation.ui.feature.imports.sampleReceipt
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestCoroutineScheduler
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
class ImportListViewModelTest {

    private val scheduler = TestCoroutineScheduler()
    private val getReceipts = mockk<GetImportReceiptsUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher(scheduler))
        coEvery { getReceipts(any(), null) } returns AppResult.Success(
            PagedResult(listOf(sampleReceipt("a"), sampleReceipt("b")), nextCursor = "n1", total = 3)
        )
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun newVm(create: Boolean = true): ImportListViewModel {
        val checker = PermissionChecker()
        if (create) checker.update(listOf(Permissions.IMPORT_CREATE))
        return ImportListViewModel(checker, getReceipts)
    }

    @Test
    fun `quyen import create quyet dinh canCreate`() {
        assertTrue(newVm(true).uiState.value.canCreate)
        assertFalse(newVm(false).uiState.value.canCreate)
    }

    @Test
    fun `lan hien thi dau tai danh sach phieu`() = runTest {
        val vm = newVm()
        vm.onEvent(ImportListUiEvent.OnScreenResumed)
        val s = vm.uiState.value
        assertFalse(s.isLoading)
        assertEquals(listOf("a", "b"), s.receipts.map { it.id })
        assertEquals(3L, s.total)
        assertEquals("n1", s.nextCursor)
    }

    @Test
    fun `loi tai danh sach thi luu loadError`() = runTest {
        coEvery { getReceipts(any(), null) } returns AppResult.Failure(AppError.Network("Mất mạng"))
        val vm = newVm()
        vm.onEvent(ImportListUiEvent.OnScreenResumed)
        assertEquals("Mất mạng", vm.uiState.value.loadError)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `chon bo loc nhanh tai lai voi trang thai tuong ung`() = runTest {
        val vm = newVm()
        vm.onEvent(ImportListUiEvent.OnFilterSelected(ImportQuickFilter.CANCELLED))
        coVerify { getReceipts(ImportReceiptFilter(query = "", status = ImportReceiptStatus.CANCELLED), null) }
        assertTrue(vm.uiState.value.hasActiveFilter)
    }

    @Test
    fun `go tim kiem cho 350ms roi moi tai va bo khoang trang`() = runTest {
        val vm = newVm()
        vm.onEvent(ImportListUiEvent.OnQueryChanged("  PN-01 "))
        coVerify(exactly = 0) { getReceipts(any(), any()) }
        scheduler.advanceTimeBy(400)
        scheduler.runCurrent()
        coVerify(exactly = 1) { getReceipts(ImportReceiptFilter(query = "PN-01"), null) }
    }

    @Test
    fun `go lien tuc chi tai mot lan voi tu khoa cuoi`() = runTest {
        val vm = newVm()
        vm.onEvent(ImportListUiEvent.OnQueryChanged("P"))
        scheduler.advanceTimeBy(100)
        vm.onEvent(ImportListUiEvent.OnQueryChanged("PN"))
        scheduler.advanceTimeBy(400)
        scheduler.runCurrent()
        coVerify(exactly = 1) { getReceipts(any(), any()) }
        coVerify { getReceipts(ImportReceiptFilter(query = "PN"), null) }
    }

    @Test
    fun `tai them noi tiep danh sach theo con tro`() = runTest {
        coEvery { getReceipts(any(), "n1") } returns AppResult.Success(
            PagedResult(listOf(sampleReceipt("c")), nextCursor = null, total = 3)
        )
        val vm = newVm()
        vm.onEvent(ImportListUiEvent.OnScreenResumed)
        vm.onEvent(ImportListUiEvent.OnLoadMore)
        assertEquals(listOf("a", "b", "c"), vm.uiState.value.receipts.map { it.id })
        assertNull(vm.uiState.value.nextCursor)
        assertFalse(vm.uiState.value.isLoadingMore)
    }

    @Test
    fun `het trang thi tai them khong goi nua`() = runTest {
        coEvery { getReceipts(any(), null) } returns AppResult.Success(PagedResult(listOf(sampleReceipt("a")), null, 1))
        val vm = newVm()
        vm.onEvent(ImportListUiEvent.OnScreenResumed)
        vm.onEvent(ImportListUiEvent.OnLoadMore)
        coVerify(exactly = 1) { getReceipts(any(), any()) }
    }

    @Test
    fun `loi khi tai them thi bao toast va giu danh sach`() = runTest {
        coEvery { getReceipts(any(), "n1") } returns AppResult.Failure(AppError.Network("Mất mạng"))
        val vm = newVm()
        vm.onEvent(ImportListUiEvent.OnScreenResumed)
        vm.onEvent(ImportListUiEvent.OnLoadMore)
        assertEquals(ImportListUiEffect.ShowToast("Mất mạng"), vm.uiEffect.first())
        assertEquals(2, vm.uiState.value.receipts.size)
        assertFalse(vm.uiState.value.isLoadingMore)
    }

    @Test
    fun `ImportQuickFilter toFilter map trang thai`() {
        assertNull(ImportQuickFilter.ALL.toFilter("x").status)
        assertEquals(ImportReceiptStatus.COMPLETED, ImportQuickFilter.COMPLETED.toFilter("").status)
        assertEquals("abc", ImportQuickFilter.ALL.toFilter("  abc ").query)
    }
}

package com.pos.tax.reconciliation.ui.feature.reconciliation

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.reconciliation.BankTransaction
import com.pos.tax.reconciliation.domain.model.reconciliation.ProcessingStatus
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconListFilter
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.domain.usecase.reconciliation.GetReconDashboardUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.ListReconTransactionsUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.ListUnverifiedPaymentsUseCase
import app.cash.turbine.test
import io.mockk.coEvery
import io.mockk.coVerify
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** M10 tab: load by permission, filter per tab, cursor paging, errors with retry, reload after changes. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReconciliationViewModelTest {

    private val getDashboard = mockk<GetReconDashboardUseCase>()
    private val listTxn = mockk<ListReconTransactionsUseCase>()
    private val listUnverified = mockk<ListUnverifiedPaymentsUseCase>()
    private val pendingFilter = ReconListFilter(processingStatus = ProcessingStatus.UNHANDLED)
    private val doneFilter = ReconListFilter(processingStatus = ProcessingStatus.RESOLVED)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getDashboard() } returns AppResult.Success(dashboard())
        coEvery { listTxn(pendingFilter, null) } returns AppResult.Success(PagedResult(listOf(bankTxn("t1")), null, null))
        coEvery { listTxn(doneFilter, null) } returns AppResult.Success(PagedResult(listOf(bankTxn("d1")), null, null))
        coEvery { listUnverified(null) } returns AppResult.Success(unverifiedPage())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun checker(flags: List<String> = listOf(Permissions.RECONCILIATION_MANAGE), readOnly: Boolean = false) =
        PermissionChecker().apply { update(flags, subscriptionReadOnly = readOnly) }

    private fun vm(checker: PermissionChecker = checker()) = ReconciliationViewModel(checker, getDashboard, listTxn, listUnverified)

    @Test
    fun `loads summary and the pending list when the permission is there`() {
        val vm = vm()
        val s = vm.uiState.value
        assertTrue(s.permissionsLoaded && s.canManage)
        assertEquals(7, s.dashboard?.countOf(ReconResult.MATCHED, ReconResult.MANUAL_CONFIRMED))
        assertEquals(listOf("t1"), s.pending.items.map { it.id })
        assertTrue(s.pending.loaded)
        coVerify(exactly = 1) { listTxn(pendingFilter, null) }
        coVerify(exactly = 0) { listTxn(doneFilter, any()) }
    }

    @Test
    fun `without the permission nothing is requested`() {
        val vm = vm(checker(flags = listOf(Permissions.SALE_CREATE)))
        assertTrue(vm.uiState.value.noPermission)
        coVerify(exactly = 0) { getDashboard() }
        coVerify(exactly = 0) { listTxn(any(), any()) }
    }

    @Test
    fun `permission flags not loaded yet is not shown as no permission`() {
        val vm = vm(PermissionChecker())
        assertFalse(vm.uiState.value.permissionsLoaded)
        assertFalse(vm.uiState.value.noPermission)
    }

    @Test
    fun `done tab loads resolved lines once and the unverified tab fills the totals`() {
        val vm = vm()
        vm.onEvent(ReconciliationUiEvent.OnTabSelected(ReconTab.Done))
        vm.onEvent(ReconciliationUiEvent.OnTabSelected(ReconTab.Pending))
        vm.onEvent(ReconciliationUiEvent.OnTabSelected(ReconTab.Done))
        assertEquals(listOf("d1"), vm.uiState.value.done.items.map { it.id })
        coVerify(exactly = 1) { listTxn(doneFilter, null) }

        vm.onEvent(ReconciliationUiEvent.OnTabSelected(ReconTab.Unverified))
        val s = vm.uiState.value
        assertEquals(1, s.unverified.items.size)
        assertEquals(1L, s.unverifiedTotal)
        assertEquals(300_000L, s.unverifiedTotalAmount)
    }

    @Test
    fun `load more follows the cursor and appends, and stops at the last page`() {
        coEvery { listTxn(pendingFilter, null) } returns AppResult.Success(PagedResult(listOf(bankTxn("t1")), "c1", null))
        coEvery { listTxn(pendingFilter, "c1") } returns AppResult.Success(PagedResult(listOf(bankTxn("t2")), null, null))
        val vm = vm()
        assertTrue(vm.uiState.value.pending.hasMore)
        vm.onEvent(ReconciliationUiEvent.OnLoadMore)
        assertEquals(listOf("t1", "t2"), vm.uiState.value.pending.items.map { it.id })
        assertFalse(vm.uiState.value.pending.hasMore)
        vm.onEvent(ReconciliationUiEvent.OnLoadMore)
        coVerify(exactly = 1) { listTxn(pendingFilter, "c1") }
    }

    @Test
    fun `a second load more while one is running sends one request`() {
        coEvery { listTxn(pendingFilter, null) } returns AppResult.Success(PagedResult(listOf(bankTxn("t1")), "c1", null))
        val gate = CompletableDeferred<AppResult<PagedResult<BankTransaction>>>()
        coEvery { listTxn(pendingFilter, "c1") } coAnswers { gate.await() }
        val vm = vm()
        vm.onEvent(ReconciliationUiEvent.OnLoadMore)
        assertTrue(vm.uiState.value.pending.isLoadingMore)
        vm.onEvent(ReconciliationUiEvent.OnLoadMore)
        gate.complete(AppResult.Success(PagedResult(listOf(bankTxn("t2")), null, null)))
        coVerify(exactly = 1) { listTxn(pendingFilter, "c1") }
        assertEquals(2, vm.uiState.value.pending.items.size)
    }

    @Test
    fun `first page failure is a blocking error and retry recovers`() {
        coEvery { listTxn(pendingFilter, null) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        assertEquals(ReconLoadError.Network, vm.uiState.value.pending.blockingError)
        assertTrue(vm.uiState.value.pending.items.isEmpty())

        coEvery { listTxn(pendingFilter, null) } returns AppResult.Success(PagedResult(listOf(bankTxn("t1")), null, null))
        vm.onEvent(ReconciliationUiEvent.OnRetryList)
        assertNull(vm.uiState.value.pending.error)
        assertEquals(1, vm.uiState.value.pending.items.size)
    }

    @Test
    fun `a failed later page keeps the items and a retry loads it`() {
        coEvery { listTxn(pendingFilter, null) } returns AppResult.Success(PagedResult(listOf(bankTxn("t1")), "c1", null))
        coEvery { listTxn(pendingFilter, "c1") } returns AppResult.Failure(AppError.Network(isTimeout = true))
        val vm = vm()
        vm.onEvent(ReconciliationUiEvent.OnLoadMore)
        val s = vm.uiState.value.pending
        assertEquals(ReconLoadError.Timeout, s.error)
        assertNull(s.blockingError) // items are on screen, so the error is only a retry row
        assertEquals(1, s.items.size)
        assertFalse(s.isLoadingMore)

        coEvery { listTxn(pendingFilter, "c1") } returns AppResult.Success(PagedResult(listOf(bankTxn("t2")), null, null))
        vm.onEvent(ReconciliationUiEvent.OnLoadMore)
        assertEquals(2, vm.uiState.value.pending.items.size)
        assertNull(vm.uiState.value.pending.error)
    }

    @Test
    fun `empty first page is the empty state`() {
        coEvery { listTxn(pendingFilter, null) } returns AppResult.Success(PagedResult(emptyList(), null, null))
        assertTrue(vm().uiState.value.pending.isEmpty)
    }

    @Test
    fun `summary failure shows an error without touching the list, retry loads it`() {
        coEvery { getDashboard() } returns AppResult.Failure(AppError.Unknown(RuntimeException("x")))
        val vm = vm()
        assertEquals(ReconLoadError.Generic, vm.uiState.value.dashboardError)
        assertEquals(1, vm.uiState.value.pending.items.size)
        coEvery { getDashboard() } returns AppResult.Success(dashboard())
        vm.onEvent(ReconciliationUiEvent.OnRetryDashboard)
        assertNull(vm.uiState.value.dashboardError)
        assertEquals(1, vm.uiState.value.dashboard?.pendingCount)
    }

    @Test
    fun `data changed reloads the summary and the current list`() {
        val vm = vm()
        vm.onEvent(ReconciliationUiEvent.OnDataChanged)
        coVerify(exactly = 2) { getDashboard() }
        coVerify(exactly = 2) { listTxn(pendingFilter, null) }
    }

    @Test
    fun `coming back online retries only what failed`() {
        coEvery { listTxn(pendingFilter, null) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.onEvent(ReconciliationUiEvent.OnConnectivityChanged(false))
        coEvery { listTxn(pendingFilter, null) } returns AppResult.Success(PagedResult(listOf(bankTxn("t1")), null, null))
        vm.onEvent(ReconciliationUiEvent.OnConnectivityChanged(true))
        assertEquals(1, vm.uiState.value.pending.items.size)
        coVerify(exactly = 1) { getDashboard() } // the summary had loaded, so it is not requested again
    }

    @Test
    fun `import opens only when writing is possible`() {
        val vm = vm()
        vm.onEvent(ReconciliationUiEvent.OnConnectivityChanged(false))
        vm.onEvent(ReconciliationUiEvent.OnOpenImport)
        assertFalse(vm.uiState.value.showImport)
        vm.onEvent(ReconciliationUiEvent.OnConnectivityChanged(true))
        vm.onEvent(ReconciliationUiEvent.OnOpenImport)
        assertTrue(vm.uiState.value.showImport)
        vm.onEvent(ReconciliationUiEvent.OnCloseImport)
        assertFalse(vm.uiState.value.showImport)
    }

    @Test
    fun `the plan state does not block writes on this tab`() {
        val vm = vm(checker(readOnly = true))
        vm.onEvent(ReconciliationUiEvent.OnConnectivityChanged(true))
        assertTrue(vm.uiState.value.canWrite)
        vm.onEvent(ReconciliationUiEvent.OnOpenImport)
        assertTrue(vm.uiState.value.showImport)
    }

    @Test
    fun `detail sheet opens and closes by id`() {
        val vm = vm()
        vm.onEvent(ReconciliationUiEvent.OnOpenDetail("t1"))
        assertEquals("t1", vm.uiState.value.detailId)
        vm.onEvent(ReconciliationUiEvent.OnCloseDetail)
        assertNull(vm.uiState.value.detailId)
    }

    @Test
    fun `unverified row asks the screen to open its invoice`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(ReconciliationUiEvent.OnOpenInvoice("inv-9"))
            assertEquals(ReconciliationUiEffect.OpenInvoice("inv-9"), awaitItem())
        }
        assertNull(vm.uiState.value.detailId) // the reconciliation detail sheet stays closed
    }

    @Test
    fun `message effect reaches the screen`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.showMessage(ReconMessage.Resolved)
            assertEquals(ReconciliationUiEffect.ShowMessage(ReconMessage.Resolved), awaitItem())
        }
    }
}

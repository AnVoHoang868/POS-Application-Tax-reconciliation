package com.pos.tax.reconciliation.ui.feature.reconciliation.detail

import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategory
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategoryStatus
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.domain.model.reconciliation.NonRevenueReason
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDetail
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconErrorCode
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolutionAction
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolveParams
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetExpenseCategoriesUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.GetReconDetailUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.ResolveReconUseCase
import com.pos.tax.reconciliation.ui.feature.reconciliation.ReconLoadError
import com.pos.tax.reconciliation.ui.feature.reconciliation.apiErr
import com.pos.tax.reconciliation.ui.feature.reconciliation.detail
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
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

/** M10 detail sheet: load, action form, note rules, confirm, one request at a time, server error codes. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReconDetailViewModelTest {

    private val getDetail = mockk<GetReconDetailUseCase>()
    private val resolve = mockk<ResolveReconUseCase>()
    private val getCategories = mockk<GetExpenseCategoriesUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getDetail("t1") } returns AppResult.Success(detail())
        coEvery { resolve(any(), any()) } returns AppResult.Success(detail(allowed = emptyList()))
        coEvery { getCategories(any(), any()) } returns AppResult.Success(listOf(category("c1"), category("c2", ExpenseType.EXPENSE)))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun category(id: String, type: ExpenseType = ExpenseType.OTHER_INCOME) =
        ExpenseCategory(id, "Danh muc $id", type, isTaxDeductible = false, status = ExpenseCategoryStatus.ACTIVE)

    private fun vm(readOnly: Boolean = false) =
        ReconDetailViewModel(PermissionChecker().apply { update(emptyList(), subscriptionReadOnly = readOnly) }, getDetail, resolve, getCategories)

    private fun opened(readOnly: Boolean = false) = vm(readOnly).also { it.onEvent(ReconDetailUiEvent.OnOpen("t1")) }

    private fun ReconDetailViewModel.fillMatch(note: String = "Khach chuyen khoan") {
        onEvent(ReconDetailUiEvent.OnSelectAction(ResolutionAction.MATCH_TO_PAYMENT))
        onEvent(ReconDetailUiEvent.OnPickPayment("p1"))
        onEvent(ReconDetailUiEvent.OnNoteChanged(note))
    }

    @Test
    fun `open loads the detail`() {
        val s = opened().uiState.value
        assertEquals("t1", s.id)
        assertFalse(s.isLoading)
        assertEquals(3, s.detail?.allowedActions?.size)
    }

    @Test
    fun `load failure is a blocking error and retry loads it`() {
        coEvery { getDetail("t1") } returns AppResult.Failure(AppError.Network())
        val vm = opened()
        assertEquals(ReconLoadError.Network, vm.uiState.value.loadError)
        assertNull(vm.uiState.value.detail)
        coEvery { getDetail("t1") } returns AppResult.Success(detail())
        vm.onEvent(ReconDetailUiEvent.OnRetry)
        assertNull(vm.uiState.value.loadError)
        assertTrue(vm.uiState.value.detail != null)
    }

    @Test
    fun `opening another line forgets the form of the previous one`() {
        coEvery { getDetail("t2") } returns AppResult.Success(detail())
        val vm = opened()
        vm.fillMatch()
        vm.onEvent(ReconDetailUiEvent.OnOpen("t2"))
        val s = vm.uiState.value
        assertEquals("t2", s.id)
        assertEquals("", s.note)
        assertNull(s.action)
        assertNull(s.paymentId)
    }

    @Test
    fun `only actions the server allows can be selected`() {
        val vm = opened()
        vm.onEvent(ReconDetailUiEvent.OnSelectAction(ResolutionAction.REFUND_CUSTOMER))
        assertNull(vm.uiState.value.action)
        vm.onEvent(ReconDetailUiEvent.OnSelectAction(ResolutionAction.MATCH_TO_PAYMENT))
        assertEquals(ResolutionAction.MATCH_TO_PAYMENT, vm.uiState.value.action)
    }

    @Test
    fun `submit needs a note of 1 to 500 characters and the choice of the action`() {
        val vm = opened()
        vm.onEvent(ReconDetailUiEvent.OnSelectAction(ResolutionAction.MATCH_TO_PAYMENT))
        assertFalse(vm.uiState.value.canSubmit)
        vm.onEvent(ReconDetailUiEvent.OnNoteChanged("   "))
        vm.onEvent(ReconDetailUiEvent.OnPickPayment("p1"))
        assertFalse("blank note", vm.uiState.value.canSubmit)
        vm.onEvent(ReconDetailUiEvent.OnNoteChanged("x".repeat(600)))
        assertEquals(500, vm.uiState.value.note.length)
        assertTrue(vm.uiState.value.canSubmit)
        vm.onEvent(ReconDetailUiEvent.OnSelectAction(ResolutionAction.RECORD_OTHER_INCOME))
        vm.onEvent(ReconDetailUiEvent.OnNoteChanged("ok"))
        assertFalse("category not chosen", vm.uiState.value.canSubmit)
    }

    @Test
    fun `match without a payment pick is not submittable`() {
        val vm = opened()
        vm.onEvent(ReconDetailUiEvent.OnSelectAction(ResolutionAction.MATCH_TO_PAYMENT))
        vm.onEvent(ReconDetailUiEvent.OnNoteChanged("ghi chu"))
        assertFalse(vm.uiState.value.selectionValid)
        vm.onEvent(ReconDetailUiEvent.OnSubmit)
        assertFalse(vm.uiState.value.showConfirm)
    }

    @Test
    fun `other income loads only OTHER_INCOME categories`() {
        val vm = opened()
        vm.onEvent(ReconDetailUiEvent.OnSelectAction(ResolutionAction.RECORD_OTHER_INCOME))
        assertEquals(listOf("c1"), vm.uiState.value.categories.map { it.id })
        coVerify { getCategories(ExpenseType.OTHER_INCOME, ExpenseCategoryStatus.ACTIVE) }
    }

    @Test
    fun `category load failure can be retried`() {
        coEvery { getCategories(any(), any()) } returns AppResult.Failure(AppError.Network())
        val vm = opened()
        vm.onEvent(ReconDetailUiEvent.OnSelectAction(ResolutionAction.RECORD_OTHER_INCOME))
        assertTrue(vm.uiState.value.categoriesError)
        coEvery { getCategories(any(), any()) } returns AppResult.Success(listOf(category("c1")))
        vm.onEvent(ReconDetailUiEvent.OnRetryCategories)
        assertFalse(vm.uiState.value.categoriesError)
        assertEquals(1, vm.uiState.value.categories.size)
    }

    @Test
    fun `submit asks for confirmation first and sends nothing until confirmed`() {
        val vm = opened()
        vm.fillMatch()
        vm.onEvent(ReconDetailUiEvent.OnSubmit)
        assertTrue(vm.uiState.value.showConfirm)
        coVerify(exactly = 0) { resolve(any(), any()) }
        vm.onEvent(ReconDetailUiEvent.OnDismissConfirm)
        assertFalse(vm.uiState.value.showConfirm)
        coVerify(exactly = 0) { resolve(any(), any()) }
    }

    @Test
    fun `confirm sends the trimmed note and only the field of the action, then emits Resolved`() = runTest {
        val params = slot<ResolveParams>()
        coEvery { resolve("t1", capture(params)) } returns AppResult.Success(detail(allowed = emptyList()))
        val vm = opened()
        vm.fillMatch("  Khach chuyen khoan  ")
        vm.onEvent(ReconDetailUiEvent.OnSubmit)
        vm.uiEffect.test {
            vm.onEvent(ReconDetailUiEvent.OnConfirm)
            assertEquals(ReconDetailUiEffect.Resolved, awaitItem())
        }
        assertEquals(ResolutionAction.MATCH_TO_PAYMENT, params.captured.action)
        assertEquals("Khach chuyen khoan", params.captured.note)
        assertEquals("p1", params.captured.paymentId)
        assertNull(params.captured.categoryId)
        assertNull(params.captured.nonRevenueReason)
        assertFalse(vm.uiState.value.submitting)
    }

    @Test
    fun `classify sends the reason`() {
        val params = slot<ResolveParams>()
        coEvery { resolve("t1", capture(params)) } returns AppResult.Success(detail(allowed = emptyList()))
        val vm = opened()
        vm.onEvent(ReconDetailUiEvent.OnSelectAction(ResolutionAction.CLASSIFY_NON_REVENUE))
        vm.onEvent(ReconDetailUiEvent.OnPickReason(NonRevenueReason.LOAN))
        vm.onEvent(ReconDetailUiEvent.OnNoteChanged("Vay von"))
        vm.onEvent(ReconDetailUiEvent.OnSubmit)
        vm.onEvent(ReconDetailUiEvent.OnConfirm)
        assertEquals(NonRevenueReason.LOAN, params.captured.nonRevenueReason)
        assertNull(params.captured.paymentId)
    }

    @Test
    fun `a double confirm sends one request`() {
        val gate = CompletableDeferred<AppResult<ReconDetail>>()
        coEvery { resolve("t1", any()) } coAnswers { gate.await() }
        val vm = opened()
        vm.fillMatch()
        vm.onEvent(ReconDetailUiEvent.OnSubmit)
        vm.onEvent(ReconDetailUiEvent.OnConfirm)
        assertTrue(vm.uiState.value.submitting)
        assertFalse(vm.uiState.value.canSubmit)
        vm.onEvent(ReconDetailUiEvent.OnConfirm)
        vm.onEvent(ReconDetailUiEvent.OnSubmit)
        gate.complete(AppResult.Success(detail(allowed = emptyList())))
        coVerify(exactly = 1) { resolve("t1", any()) }
        assertFalse(vm.uiState.value.submitting)
    }

    @Test
    fun `409 already resolved reloads the detail and tells the lists`() = runTest {
        coEvery { resolve("t1", any()) } returns AppResult.Failure(apiErr(ReconErrorCode.ALREADY_RESOLVED))
        val vm = opened()
        vm.fillMatch()
        vm.onEvent(ReconDetailUiEvent.OnSubmit)
        vm.uiEffect.test {
            vm.onEvent(ReconDetailUiEvent.OnConfirm)
            assertEquals(ReconDetailUiEffect.Stale, awaitItem())
        }
        assertEquals(ResolveError.AlreadyResolved, vm.uiState.value.submitError)
        assertNull(vm.uiState.value.action)
        coVerify(exactly = 2) { getDetail("t1") }
    }

    @Test
    fun `422 not allowed reloads the allowed actions`() = runTest {
        coEvery { resolve("t1", any()) } returns AppResult.Failure(apiErr(ReconErrorCode.NOT_ALLOWED, 422))
        val vm = opened()
        vm.fillMatch()
        vm.onEvent(ReconDetailUiEvent.OnSubmit)
        vm.uiEffect.test {
            vm.onEvent(ReconDetailUiEvent.OnConfirm)
            assertEquals(ReconDetailUiEffect.Stale, awaitItem())
        }
        assertEquals(ResolveError.NotAllowed, vm.uiState.value.submitError)
        coVerify(exactly = 2) { getDetail("t1") }
    }

    @Test
    fun `validation and network errors keep the form for another try`() {
        coEvery { resolve("t1", any()) } returns AppResult.Failure(apiErr(ReconErrorCode.VALIDATION_FAILED, 400))
        val vm = opened()
        vm.fillMatch()
        vm.onEvent(ReconDetailUiEvent.OnSubmit)
        vm.onEvent(ReconDetailUiEvent.OnConfirm)
        assertEquals(ResolveError.Invalid, vm.uiState.value.submitError)
        assertEquals(ResolutionAction.MATCH_TO_PAYMENT, vm.uiState.value.action)
        assertEquals("Khach chuyen khoan", vm.uiState.value.note)

        coEvery { resolve("t1", any()) } returns AppResult.Failure(AppError.Network())
        vm.onEvent(ReconDetailUiEvent.OnSubmit)
        vm.onEvent(ReconDetailUiEvent.OnConfirm)
        assertEquals(ResolveError.Network, vm.uiState.value.submitError)
        assertTrue(vm.uiState.value.canSubmit)
        // typing clears the old error
        vm.onEvent(ReconDetailUiEvent.OnNoteChanged("sua"))
        assertNull(vm.uiState.value.submitError)
    }

    @Test
    fun `offline or expired plan cannot submit`() {
        val vm = opened()
        vm.fillMatch()
        vm.onEvent(ReconDetailUiEvent.OnConnectivityChanged(false))
        assertFalse(vm.uiState.value.canSubmit)
        vm.onEvent(ReconDetailUiEvent.OnSubmit)
        assertFalse(vm.uiState.value.showConfirm)

        val ro = opened(readOnly = true)
        ro.fillMatch()
        assertFalse(ro.uiState.value.canSubmit)
    }

    @Test
    fun `back to the action list clears the form`() {
        val vm = opened()
        vm.fillMatch()
        vm.onEvent(ReconDetailUiEvent.OnSelectAction(null))
        assertNull(vm.uiState.value.action)
        assertNull(vm.uiState.value.paymentId)
    }
}

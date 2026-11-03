package com.pos.tax.reconciliation.ui.feature.reconciliation.detail

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategory
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategoryStatus
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.domain.model.reconciliation.ProcessingStatus
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDetail
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.domain.model.reconciliation.RelatedPayment
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolutionInfo
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolveAction
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolveParams
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetExpenseCategoriesUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.GetReconDetailUseCase
import com.pos.tax.reconciliation.domain.usecase.reconciliation.ResolveReconUseCase
import com.pos.tax.reconciliation.ui.feature.reconciliation.apiErr
import com.pos.tax.reconciliation.ui.feature.reconciliation.common.ReconIssue
import com.pos.tax.reconciliation.ui.feature.reconciliation.reconDetail
import com.pos.tax.reconciliation.ui.feature.reconciliation.suggestion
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * M10-S3 chi tiết và xử lý sai lệch: hành động chỉ theo allowed_actions, lý do >= 5 ký tự, hộp xác nhận, mọi mã lỗi resolve,
 * không tự gửi lại, kiểm tra lại bằng GET sau lỗi mạng.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReconDetailViewModelTest {

    private val getDetail = mockk<GetReconDetailUseCase>()
    private val resolveRecon = mockk<ResolveReconUseCase>()
    private val getCategories = mockk<GetExpenseCategoriesUseCase>()
    private val checker = PermissionChecker()
    private val resolveCalls = mutableListOf<Pair<String, ResolveParams>>()

    private val incomeCategory = ExpenseCategory("cat-1", "Thu khác", ExpenseType.OTHER_INCOME, false, ExpenseCategoryStatus.ACTIVE)
    private val note = "Khách chuyển nhầm"

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        checker.update(listOf(Permissions.RECONCILIATION_MANAGE, Permissions.CASHBOOK_WRITE), canManageExpenseCategories = true)
        coEvery { getDetail(any()) } returns AppResult.Success(reconDetail())
        coEvery { getCategories(ExpenseType.OTHER_INCOME, ExpenseCategoryStatus.ACTIVE) } returns AppResult.Success(listOf(incomeCategory))
        coEvery { resolveRecon(any(), any()) } answers {
            resolveCalls += firstArg<String>() to secondArg<ResolveParams>()
            AppResult.Success(
                reconDetail(
                    status = ProcessingStatus.RESOLVED, allowed = emptyList(), suggestions = emptyList(),
                    resolution = ResolutionInfo(ResolveAction.IGNORE, note, "2026-11-03T09:00:00+07:00", "Admin")
                )
            )
        }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(handle: SavedStateHandle = SavedStateHandle(mapOf(ARG_RECON_ID to "rec-1"))) =
        ReconDetailViewModel(handle, checker, getDetail, resolveRecon, getCategories)

    /** Chọn hành động và nhập lý do; bỏ hiệu ứng FocusNote đã phát để các kiểm tra hiệu ứng sau đó không bị lẫn. */
    private suspend fun ReconDetailViewModel.fill(action: ResolveAction, text: String = note) {
        onEvent(ReconDetailUiEvent.OnActionSelected(action))
        onEvent(ReconDetailUiEvent.OnNoteChanged(text))
        uiEffect.test { cancelAndIgnoreRemainingEvents() }
    }

    private fun ReconDetailViewModel.confirm() {
        onEvent(ReconDetailUiEvent.OnResolveClicked)
        onEvent(ReconDetailUiEvent.OnConfirmed)
    }

    private fun failResolve(error: AppError) {
        coEvery { resolveRecon(any(), any()) } answers {
            resolveCalls += firstArg<String>() to secondArg<ResolveParams>()
            AppResult.Failure(error)
        }
    }

    // ------------------------------------------------------------ bốn trạng thái của chi tiết

    @Test
    fun `dang tai roi co chi tiet, hanh dong dung theo allowed_actions cua may chu`() = runTest {
        val gate = CompletableDeferred<AppResult<ReconDetail>>()
        coEvery { getDetail(any()) } coAnswers { gate.await() }
        val vm = vm()
        assertEquals(DetailLoad.LOADING, vm.uiState.value.load)
        gate.complete(AppResult.Success(reconDetail()))
        val s = vm.uiState.value
        assertEquals(DetailLoad.LOADED, s.load)
        assertEquals(
            listOf(ResolveAction.MATCH_TO_PAYMENT, ResolveAction.RECORD_OTHER_INCOME, ResolveAction.IGNORE),
            s.actions
        )
    }

    @Test
    fun `chi dung hanh dong may chu cho phep - OVERPAID khong co MATCH_TO_PAYMENT`() = runTest {
        coEvery { getDetail(any()) } returns AppResult.Success(
            reconDetail(
                result = ReconResult.OVERPAID,
                allowed = listOf(ResolveAction.REFUND_CUSTOMER, ResolveAction.RECORD_OTHER_INCOME, ResolveAction.IGNORE),
                suggestions = emptyList()
            )
        )
        val vm = vm()
        assertFalse(ResolveAction.MATCH_TO_PAYMENT in vm.uiState.value.actions)
        vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.MATCH_TO_PAYMENT))
        assertNull("chon hanh dong ngoai danh sach bi bo qua", vm.uiState.value.selectedAction)
    }

    @Test
    fun `UNDERPAID khong co COLLECT_REMAINDER thi giai thich thay vi moi chon`() = runTest {
        coEvery { getDetail(any()) } returns AppResult.Success(
            reconDetail(result = ReconResult.UNDERPAID, allowed = listOf(ResolveAction.IGNORE), suggestions = emptyList(), reason = null)
        )
        val vm = vm()
        assertTrue(vm.uiState.value.collectUnavailable)
        assertEquals(listOf(ResolveAction.IGNORE), vm.uiState.value.actions)
        vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.COLLECT_REMAINDER))
        assertNull(vm.uiState.value.selectedAction)
    }

    @Test
    fun `UNDERPAID con COLLECT_REMAINDER thi dung nut va khong giai thich`() = runTest {
        coEvery { getDetail(any()) } returns AppResult.Success(
            reconDetail(
                result = ReconResult.UNDERPAID, reason = null, suggestions = emptyList(),
                allowed = listOf(ResolveAction.COLLECT_REMAINDER, ResolveAction.IGNORE)
            )
        )
        val vm = vm()
        assertFalse(vm.uiState.value.collectUnavailable)
        assertTrue(ResolveAction.COLLECT_REMAINDER in vm.uiState.value.actions)
    }

    @Test
    fun `da xu ly thi khong co hanh dong, chi xem`() = runTest {
        coEvery { getDetail(any()) } returns AppResult.Success(
            reconDetail(
                status = ProcessingStatus.IGNORED, allowed = emptyList(),
                resolution = ResolutionInfo(ResolveAction.IGNORE, "khong lien quan", "2026-11-03T09:00:00+07:00", null)
            )
        )
        val vm = vm()
        assertTrue(vm.uiState.value.isHandled)
        assertTrue(vm.uiState.value.actions.isEmpty())
        assertFalse(vm.uiState.value.collectUnavailable)
        vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.IGNORE))
        assertNull(vm.uiState.value.selectedAction)
    }

    @Test
    fun `da khop hoac doi chieu thu cong khong co hanh dong`() = runTest {
        coEvery { getDetail(any()) } returns AppResult.Success(
            reconDetail(result = ReconResult.MATCHED, status = ProcessingStatus.RESOLVED, allowed = emptyList(), suggestions = emptyList())
        )
        val vm = vm()
        assertTrue(vm.uiState.value.actions.isEmpty())
    }

    @Test
    fun `404 NOT_FOUND hien man khong tim thay`() = runTest {
        coEvery { getDetail(any()) } returns AppResult.Failure(apiErr("NOT_FOUND", 404))
        val vm = vm()
        assertEquals(DetailLoad.NOT_FOUND, vm.uiState.value.load)
    }

    @Test
    fun `loi tai co khoi loi va thu lai duoc`() = runTest {
        coEvery { getDetail(any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        assertEquals(DetailLoad.ERROR, vm.uiState.value.load)
        assertEquals(ReconIssue.NETWORK, vm.uiState.value.loadIssue)
        coEvery { getDetail(any()) } returns AppResult.Success(reconDetail())
        vm.onEvent(ReconDetailUiEvent.OnRetry)
        assertEquals(DetailLoad.LOADED, vm.uiState.value.load)
    }

    @Test
    fun `khong co quyen thi khong goi API`() = runTest {
        checker.update(listOf(Permissions.SALE_CREATE))
        val vm = vm()
        assertFalse(vm.uiState.value.canUse)
        coVerify(exactly = 0) { getDetail(any()) }
    }

    @Test
    fun `ENTITLEMENT_REQUIRED khi tai thay toan man bang goi khong ho tro`() = runTest {
        coEvery { getDetail(any()) } returns AppResult.Failure(apiErr("ENTITLEMENT_REQUIRED", 403))
        assertTrue(vm().uiState.value.planUnsupported)
    }

    @Test
    fun `khoa goi khong dinh, thu lai nhan 200 thi xoa khoa`() = runTest {
        coEvery { getDetail(any()) } returns AppResult.Failure(apiErr("ENTITLEMENT_REQUIRED", 403))
        val vm = vm()
        assertTrue(vm.uiState.value.planUnsupported)
        coEvery { getDetail(any()) } returns AppResult.Success(reconDetail())
        vm.onEvent(ReconDetailUiEvent.OnRetry)
        assertFalse(vm.uiState.value.planUnsupported)
        assertNotNull(vm.uiState.value.detail)
    }

    @Test
    fun `PERMISSION_DENIED khi tai thi quay lai`() = runTest {
        coEvery { getDetail(any()) } returns AppResult.Failure(apiErr("PERMISSION_DENIED", 403))
        val vm = vm()
        vm.uiEffect.test { assertEquals(ReconDetailUiEffect.NavigateBack, awaitItem()) }
    }

    // ------------------------------------------------------------ chọn hành động, lý do, điều kiện bật nút

    @Test
    fun `chua chon hanh dong thi nut mo, goi y dau tien la chon cach xu ly`() = runTest {
        val vm = vm()
        assertEquals(ResolveHint.ACTION, vm.uiState.value.resolveHint)
        assertFalse(vm.uiState.value.canResolve)
    }

    @Test
    fun `thu tu ly do mo - goi y, danh muc, ly do, mang, het han`() = runTest {
        val vm = vm()
        vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.MATCH_TO_PAYMENT))
        assertEquals(ResolveHint.SUGGESTION, vm.uiState.value.resolveHint)
        vm.onEvent(ReconDetailUiEvent.OnSuggestionSelected("pay-1"))
        assertEquals(ResolveHint.NOTE, vm.uiState.value.resolveHint)
        vm.onEvent(ReconDetailUiEvent.OnNoteChanged(note))
        assertNull(vm.uiState.value.resolveHint)
        assertTrue(vm.uiState.value.canResolve)
        vm.onEvent(ReconDetailUiEvent.OnConnectivityChanged(false))
        assertEquals(ResolveHint.OFFLINE, vm.uiState.value.resolveHint)
        vm.onEvent(ReconDetailUiEvent.OnConnectivityChanged(true))
        checker.setSubscriptionReadOnly(true)
        assertEquals(ResolveHint.EXPIRED, vm.uiState.value.resolveHint)
        assertFalse(vm.uiState.value.canResolve)
        val other = vm()
        other.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.RECORD_OTHER_INCOME))
        assertEquals(ResolveHint.CATEGORY, other.uiState.value.resolveHint)
    }

    @Test
    fun `ly do toi thieu 5 ky tu sau khi cat hai dau`() = runTest {
        val vm = vm()
        vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.IGNORE))
        listOf("", "    ", "abcd", "  abcd  ", "ab c").forEach {
            vm.onEvent(ReconDetailUiEvent.OnNoteChanged(it))
            assertFalse("'$it' chua hop le", vm.uiState.value.canResolve)
        }
        vm.onEvent(ReconDetailUiEvent.OnNoteChanged("abcde"))
        assertTrue(vm.uiState.value.canResolve)
        vm.onEvent(ReconDetailUiEvent.OnNoteChanged("  abcde  "))
        assertTrue(vm.uiState.value.canResolve)
        vm.onEvent(ReconDetailUiEvent.OnNoteChanged("a".repeat(500)))
        assertTrue(vm.uiState.value.canResolve)
        vm.onEvent(ReconDetailUiEvent.OnNoteChanged("a".repeat(501)))
        assertEquals("cat con 500 ky tu khi go", 500, vm.uiState.value.noteLength)
    }

    @Test
    fun `quy tac ly do thuan tuy`() {
        assertFalse(NoteRules.isValid(""))
        assertFalse(NoteRules.isValid("abcd"))
        assertTrue(NoteRules.isValid("abcde"))
        assertTrue(NoteRules.isValid(" abcde "))
        assertEquals("abc", NoteRules.normalized("  abc "))
        assertFalse(NoteRules.isValid("a".repeat(501)))
        assertEquals("ab\ncd", NoteRules.sanitize("ab\n\u0007cd"))
        assertEquals(500, NoteRules.sanitize("x".repeat(600)).length)
    }

    @Test
    fun `loi ly do chi hien khi da cham o roi roi di`() = runTest {
        val vm = vm()
        vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.IGNORE))
        vm.onEvent(ReconDetailUiEvent.OnNoteChanged("ab"))
        assertFalse("chua cham thi chua bao loi", vm.uiState.value.showNoteError)
        vm.onEvent(ReconDetailUiEvent.OnNoteFocusLost)
        assertTrue(vm.uiState.value.showNoteError)
        vm.onEvent(ReconDetailUiEvent.OnNoteChanged("abcdef"))
        assertFalse(vm.uiState.value.showNoteError)
    }

    @Test
    fun `chon hanh dong phat hieu ung dat tieu diem vao o ly do`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.IGNORE))
            assertEquals(ReconDetailUiEffect.FocusNote, awaitItem())
        }
    }

    @Test
    fun `moi hanh dong chi giu du lieu cua chinh no`() = runTest {
        val vm = vm()
        vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.MATCH_TO_PAYMENT))
        vm.onEvent(ReconDetailUiEvent.OnSuggestionSelected("pay-1"))
        vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.RECORD_OTHER_INCOME))
        assertNull(vm.uiState.value.selectedPaymentId)
        vm.onEvent(ReconDetailUiEvent.OnCategorySelected("cat-1"))
        vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.IGNORE))
        assertNull(vm.uiState.value.selectedCategoryId)
    }

    @Test
    fun `chon khoan khong nam trong goi y bi bo qua`() = runTest {
        val vm = vm()
        vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.MATCH_TO_PAYMENT))
        vm.onEvent(ReconDetailUiEvent.OnSuggestionSelected("pay-khong-co"))
        assertNull(vm.uiState.value.selectedPaymentId)
    }

    @Test
    fun `canh bao so tien chuyen khac so can thu cua khoan da chon`() = runTest {
        coEvery { getDetail(any()) } returns AppResult.Success(
            reconDetail(amount = 300_000, suggestions = listOf(suggestion("pay-1", amount = 310_000, same = false, bp = 322)))
        )
        val vm = vm()
        vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.MATCH_TO_PAYMENT))
        assertNull(vm.uiState.value.amountMismatch)
        vm.onEvent(ReconDetailUiEvent.OnSuggestionSelected("pay-1"))
        assertEquals(300_000L to 310_000L, vm.uiState.value.amountMismatch)
        // Chỉ cảnh báo, không tự chặn (máy chủ quyết định).
        vm.onEvent(ReconDetailUiEvent.OnNoteChanged(note))
        assertTrue(vm.uiState.value.canResolve)
    }

    // ------------------------------------------------------------ danh mục thu khác

    @Test
    fun `chon thu khac tai danh muc OTHER_INCOME dang hoat dong`() = runTest {
        val vm = vm()
        vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.RECORD_OTHER_INCOME))
        coVerify(exactly = 1) { getCategories(ExpenseType.OTHER_INCOME, ExpenseCategoryStatus.ACTIVE) }
        assertEquals(CategoriesLoad.LOADED, vm.uiState.value.categoriesLoad)
        assertEquals(listOf(IncomeCategoryOption("cat-1", "Thu khác")), vm.uiState.value.categories)
    }

    @Test
    fun `danh muc ngung dung hoac sai loai bi loc bo`() = runTest {
        coEvery { getCategories(any(), any()) } returns AppResult.Success(
            listOf(
                incomeCategory,
                ExpenseCategory("cat-2", "Ngừng", ExpenseType.OTHER_INCOME, false, ExpenseCategoryStatus.INACTIVE),
                ExpenseCategory("cat-3", "Chi phí", ExpenseType.EXPENSE, false, ExpenseCategoryStatus.ACTIVE)
            )
        )
        val vm = vm()
        vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.RECORD_OTHER_INCOME))
        assertEquals(listOf("cat-1"), vm.uiState.value.categories.map { it.id })
    }

    @Test
    fun `bang chon danh muc mo, chon, dong, loi tai co thu lai`() = runTest {
        coEvery { getCategories(any(), any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.RECORD_OTHER_INCOME))
        vm.onEvent(ReconDetailUiEvent.OnCategoryFieldClicked)
        assertTrue(vm.uiState.value.categorySheetOpen)
        assertEquals(CategoriesLoad.ERROR, vm.uiState.value.categoriesLoad)
        coEvery { getCategories(any(), any()) } returns AppResult.Success(listOf(incomeCategory))
        vm.onEvent(ReconDetailUiEvent.OnRetryCategories)
        assertEquals(CategoriesLoad.LOADED, vm.uiState.value.categoriesLoad)
        vm.onEvent(ReconDetailUiEvent.OnCategorySelected("cat-1"))
        assertFalse(vm.uiState.value.categorySheetOpen)
        assertEquals("Thu khác", vm.uiState.value.selectedCategory?.name)
    }

    @Test
    fun `chua co danh muc thi hien tao danh muc chi khi co quyen, mo man M9`() = runTest {
        coEvery { getCategories(any(), any()) } returns AppResult.Success(emptyList())
        val vm = vm()
        assertTrue(vm.uiState.value.canCreateCategory)
        vm.uiEffect.test {
            vm.onEvent(ReconDetailUiEvent.OnCreateCategoryClicked)
            assertEquals(ReconDetailUiEffect.OpenCreateCategory, awaitItem())
        }
        checker.update(listOf(Permissions.RECONCILIATION_MANAGE, Permissions.CASHBOOK_WRITE), canManageExpenseCategories = false)
        assertFalse(vm.uiState.value.canCreateCategory)
        vm.uiEffect.test {
            vm.onEvent(ReconDetailUiEvent.OnCreateCategoryClicked)
            expectNoEvents()
        }
    }

    @Test
    fun `danh muc vua tao o M9 duoc chon san va nap lai danh sach`() = runTest {
        val vm = vm()
        vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.RECORD_OTHER_INCOME))
        val created = ExpenseCategory("cat-9", "Thu mới", ExpenseType.OTHER_INCOME, false, ExpenseCategoryStatus.ACTIVE)
        coEvery { getCategories(any(), any()) } returns AppResult.Success(listOf(incomeCategory, created))
        vm.onEvent(ReconDetailUiEvent.OnCategoryCreated("cat-9"))
        assertEquals("Thu mới", vm.uiState.value.selectedCategory?.name)
    }

    // ------------------------------------------------------------ hộp xác nhận và gửi

    @Test
    fun `bam Xu ly chi mo hop xac nhan, chua gui`() = runTest {
        val vm = vm()
        vm.fill(ResolveAction.IGNORE)
        vm.onEvent(ReconDetailUiEvent.OnResolveClicked)
        assertTrue(vm.uiState.value.confirmOpen)
        assertTrue(resolveCalls.isEmpty())
    }

    @Test
    fun `nut mo thi bam Xu ly khong mo hop, hien loi ly do`() = runTest {
        val vm = vm()
        vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.IGNORE))
        vm.onEvent(ReconDetailUiEvent.OnResolveClicked)
        assertFalse(vm.uiState.value.confirmOpen)
        assertTrue(vm.uiState.value.showNoteError)
    }

    @Test
    fun `xac nhan khi chua mo hop thi khong gui`() = runTest {
        val vm = vm()
        vm.fill(ResolveAction.IGNORE)
        vm.onEvent(ReconDetailUiEvent.OnConfirmed)
        assertTrue(resolveCalls.isEmpty())
    }

    @Test
    fun `gui IGNORE chi co action va note, khong co payment_id hay category_id`() = runTest {
        val vm = vm()
        vm.fill(ResolveAction.IGNORE, "  Chuyển nội bộ  ")
        vm.confirm()
        val (id, params) = resolveCalls.single()
        assertEquals("rec-1", id)
        assertEquals(ResolveAction.IGNORE, params.action)
        assertEquals("Chuyển nội bộ", params.note)
        assertNull(params.paymentId)
        assertNull(params.categoryId)
    }

    @Test
    fun `gui MATCH_TO_PAYMENT kem payment_id, RECORD_OTHER_INCOME kem category_id`() = runTest {
        val vm = vm()
        vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.MATCH_TO_PAYMENT))
        vm.onEvent(ReconDetailUiEvent.OnSuggestionSelected("pay-1"))
        vm.onEvent(ReconDetailUiEvent.OnNoteChanged(note))
        vm.confirm()
        assertEquals("pay-1", resolveCalls.single().second.paymentId)
        assertNull(resolveCalls.single().second.categoryId)

        val vm2 = vm()
        vm2.fill(ResolveAction.RECORD_OTHER_INCOME)
        vm2.onEvent(ReconDetailUiEvent.OnCategorySelected("cat-1"))
        vm2.confirm()
        assertEquals("cat-1", resolveCalls.last().second.categoryId)
        assertNull(resolveCalls.last().second.paymentId)
    }

    @Test
    fun `xu ly thanh cong cap nhat chi tiet, xoa lua chon, bao thanh cong`() = runTest {
        val vm = vm()
        vm.fill(ResolveAction.IGNORE)
        vm.uiEffect.test {
            vm.confirm()
            assertEquals(ReconDetailUiEffect.ShowMessage(R.string.recon_det_resolved_ok), awaitItem())
        }
        val s = vm.uiState.value
        assertTrue(s.isHandled)
        assertNull(s.selectedAction)
        assertEquals("", s.note)
        assertFalse(s.confirmOpen)
        assertFalse(s.submitting)
        assertTrue(s.actions.isEmpty())
        assertEquals(ResolveAction.IGNORE, s.detail?.resolution?.action)
    }

    @Test
    fun `bam xac nhan hai lan lien tiep chi gui mot yeu cau`() = runTest {
        val gate = CompletableDeferred<Unit>()
        coEvery { resolveRecon(any(), any()) } coAnswers {
            resolveCalls += firstArg<String>() to secondArg<ResolveParams>()
            gate.await()
            AppResult.Success(reconDetail(status = ProcessingStatus.RESOLVED, allowed = emptyList()))
        }
        val vm = vm()
        vm.fill(ResolveAction.IGNORE)
        vm.onEvent(ReconDetailUiEvent.OnResolveClicked)
        vm.onEvent(ReconDetailUiEvent.OnConfirmed)
        assertTrue(vm.uiState.value.submitting)
        vm.onEvent(ReconDetailUiEvent.OnConfirmed)
        vm.onEvent(ReconDetailUiEvent.OnResolveClicked)
        // Dang gui: khong dong duoc hop, khong doi lua chon, Back bi bo qua.
        vm.onEvent(ReconDetailUiEvent.OnConfirmDismissed)
        vm.onEvent(ReconDetailUiEvent.OnNoteChanged("doi ly do"))
        vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.RECORD_OTHER_INCOME))
        assertTrue(vm.uiState.value.confirmOpen)
        assertEquals(note, vm.uiState.value.note)
        assertEquals(ResolveAction.IGNORE, vm.uiState.value.selectedAction)
        vm.uiEffect.test {
            vm.onEvent(ReconDetailUiEvent.OnBackClicked)
            expectNoEvents()
        }
        gate.complete(Unit)
        assertEquals(1, resolveCalls.size)
        assertTrue(vm.uiState.value.isHandled)
    }

    // ------------------------------------------------------------ mã lỗi resolve

    @Test
    fun `400 VALIDATION_FAILED truong note hien loi duoi o ly do va dong hop`() = runTest {
        failResolve(apiErr("VALIDATION_FAILED", 400, mapOf("fields" to listOf(mapOf("field" to "note", "message" to "x")))))
        val vm = vm()
        vm.fill(ResolveAction.IGNORE)
        vm.confirm()
        val s = vm.uiState.value
        assertTrue(s.noteServerError)
        assertTrue(s.showNoteError)
        assertFalse(s.confirmOpen)
        assertEquals(ResolveAction.IGNORE, s.selectedAction)
        assertEquals(note, s.note)
    }

    @Test
    fun `VALIDATION_FAILED payment_id bo chon goi y, category_id bo chon danh muc`() = runTest {
        failResolve(apiErr("VALIDATION_FAILED", 400, mapOf("fields" to listOf(mapOf("field" to "payment_id")))))
        val vm = vm()
        vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.MATCH_TO_PAYMENT))
        vm.onEvent(ReconDetailUiEvent.OnSuggestionSelected("pay-1"))
        vm.onEvent(ReconDetailUiEvent.OnNoteChanged(note))
        vm.confirm()
        assertNull(vm.uiState.value.selectedPaymentId)
        assertEquals(ReconIssue.VALIDATION_PAYMENT, vm.uiState.value.suggestionIssue)

        failResolve(apiErr("VALIDATION_FAILED", 400, mapOf("fields" to listOf(mapOf("field" to "category_id")))))
        val vm2 = vm()
        vm2.fill(ResolveAction.RECORD_OTHER_INCOME)
        vm2.onEvent(ReconDetailUiEvent.OnCategorySelected("cat-1"))
        vm2.confirm()
        assertNull(vm2.uiState.value.selectedCategoryId)
        assertEquals(ReconIssue.VALIDATION_CATEGORY, vm2.uiState.value.categoryIssue)
    }

    @Test
    fun `409 RECONCILIATION_ALREADY_RESOLVED lam moi chi tiet, bao da xu ly, mat khoi chon hanh dong`() = runTest {
        failResolve(apiErr("RECONCILIATION_ALREADY_RESOLVED", 409))
        val vm = vm()
        vm.fill(ResolveAction.IGNORE)
        coEvery { getDetail(any()) } returns AppResult.Success(
            reconDetail(
                status = ProcessingStatus.RESOLVED, allowed = emptyList(),
                resolution = ResolutionInfo(ResolveAction.REFUND_CUSTOMER, "ai do da xu ly", "2026-11-03T09:00:00+07:00", "Admin 2")
            )
        )
        vm.uiEffect.test {
            vm.confirm()
            assertEquals(ReconDetailUiEffect.ShowMessage(R.string.recon_err_already_resolved), awaitItem())
        }
        val s = vm.uiState.value
        assertTrue(s.isHandled)
        assertNull(s.selectedAction)
        assertTrue(s.actions.isEmpty())
        assertEquals(ResolveAction.REFUND_CUSTOMER, s.detail?.resolution?.action)
        assertFalse(s.confirmOpen)
    }

    @Test
    fun `422 RESOLUTION_NOT_ALLOWED bo chon hanh dong, hien khoi loi dau man va lam moi`() = runTest {
        failResolve(apiErr("RESOLUTION_NOT_ALLOWED", 422, mapOf("reason" to "ACTION_NOT_ALLOWED_FOR_RESULT")))
        val vm = vm()
        vm.fill(ResolveAction.IGNORE)
        vm.confirm()
        val s = vm.uiState.value
        assertEquals(ReconIssue.NOT_ALLOWED, s.blockFailure?.issue)
        assertNull(s.selectedAction)
        assertFalse(s.confirmOpen)
        coVerify(exactly = 2) { getDetail("rec-1") }
    }

    @Test
    fun `422 AMOUNT_MISMATCH kem so tien may chu tra`() = runTest {
        failResolve(apiErr("RESOLUTION_NOT_ALLOWED", 422, mapOf("reason" to "AMOUNT_MISMATCH", "expected" to 310000, "actual" to 300000)))
        val vm = vm()
        vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.MATCH_TO_PAYMENT))
        vm.onEvent(ReconDetailUiEvent.OnSuggestionSelected("pay-1"))
        vm.onEvent(ReconDetailUiEvent.OnNoteChanged(note))
        vm.confirm()
        val failure = vm.uiState.value.blockFailure
        assertEquals(ReconIssue.AMOUNT_MISMATCH, failure?.issue)
        assertEquals(310_000L, failure?.expected)
        assertEquals(300_000L, failure?.actual)
    }

    @Test
    fun `422 INVOICE_NOT_PENDING hien khoi loi rieng`() = runTest {
        coEvery { getDetail(any()) } returns AppResult.Success(
            reconDetail(
                result = ReconResult.UNDERPAID, reason = null, suggestions = emptyList(),
                allowed = listOf(ResolveAction.COLLECT_REMAINDER, ResolveAction.IGNORE)
            )
        )
        failResolve(apiErr("RESOLUTION_NOT_ALLOWED", 422, mapOf("reason" to "INVOICE_NOT_PENDING")))
        val vm = vm()
        vm.fill(ResolveAction.COLLECT_REMAINDER)
        vm.confirm()
        assertEquals(ReconIssue.INVOICE_NOT_PENDING, vm.uiState.value.blockFailure?.issue)
    }

    @Test
    fun `409 PAYMENT_NOT_PENDING hien duoi goi y, bo chon, lam moi goi y`() = runTest {
        failResolve(apiErr("PAYMENT_NOT_PENDING", 409))
        val vm = vm()
        vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.MATCH_TO_PAYMENT))
        vm.onEvent(ReconDetailUiEvent.OnSuggestionSelected("pay-1"))
        vm.onEvent(ReconDetailUiEvent.OnNoteChanged(note))
        coEvery { getDetail(any()) } returns AppResult.Success(reconDetail(suggestions = emptyList()))
        vm.confirm()
        val s = vm.uiState.value
        assertEquals(ReconIssue.PAYMENT_NOT_PENDING, s.suggestionIssue)
        assertNull(s.selectedPaymentId)
        assertTrue(s.detail!!.suggestions.isEmpty())
        assertEquals(ResolveAction.MATCH_TO_PAYMENT, s.selectedAction)
    }

    @Test
    fun `422 PAYMENT_ACCOUNT_MISMATCH (ma rieng hoac ly do) hien duoi goi y va bo chon`() = runTest {
        failResolve(apiErr("PAYMENT_ACCOUNT_MISMATCH", 422))
        val vm = vm()
        vm.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.MATCH_TO_PAYMENT))
        vm.onEvent(ReconDetailUiEvent.OnSuggestionSelected("pay-1"))
        vm.onEvent(ReconDetailUiEvent.OnNoteChanged(note))
        vm.confirm()
        assertEquals(ReconIssue.PAYMENT_ACCOUNT_MISMATCH, vm.uiState.value.suggestionIssue)
        assertNull(vm.uiState.value.selectedPaymentId)

        failResolve(apiErr("RESOLUTION_NOT_ALLOWED", 422, mapOf("reason" to "PAYMENT_ACCOUNT_MISMATCH")))
        val vm2 = vm()
        vm2.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.MATCH_TO_PAYMENT))
        vm2.onEvent(ReconDetailUiEvent.OnSuggestionSelected("pay-1"))
        vm2.onEvent(ReconDetailUiEvent.OnNoteChanged(note))
        vm2.confirm()
        assertEquals(ReconIssue.PAYMENT_ACCOUNT_MISMATCH, vm2.uiState.value.suggestionIssue)
    }

    @Test
    fun `409 STATE_CONFLICT LOCK_TIMEOUT chua ghi gi, giu lua chon de bam lai`() = runTest {
        failResolve(apiErr("STATE_CONFLICT", 409, mapOf("reason" to "LOCK_TIMEOUT")))
        val vm = vm()
        vm.fill(ResolveAction.IGNORE)
        vm.confirm()
        val s = vm.uiState.value
        assertEquals(ReconIssue.LOCK_TIMEOUT, s.blockFailure?.issue)
        assertEquals(ResolveAction.IGNORE, s.selectedAction)
        assertEquals(note, s.note)
        assertTrue(s.canResolve)
        assertFalse(s.unknownOutcome)
        assertEquals("khong tu gui lai", 1, resolveCalls.size)
    }

    @Test
    fun `422 EXPENSE_CATEGORY_INACTIVE bo chon danh muc va nap lai`() = runTest {
        failResolve(apiErr("EXPENSE_CATEGORY_INACTIVE", 422))
        val vm = vm()
        vm.fill(ResolveAction.RECORD_OTHER_INCOME)
        vm.onEvent(ReconDetailUiEvent.OnCategorySelected("cat-1"))
        vm.confirm()
        assertEquals(ReconIssue.CATEGORY_INACTIVE, vm.uiState.value.categoryIssue)
        coVerify(exactly = 2) { getCategories(ExpenseType.OTHER_INCOME, ExpenseCategoryStatus.ACTIVE) }
    }

    @Test
    fun `404 NOT_FOUND khi xu ly lam moi chi tiet`() = runTest {
        failResolve(apiErr("NOT_FOUND", 404))
        val vm = vm()
        vm.fill(ResolveAction.IGNORE)
        coEvery { getDetail(any()) } returns AppResult.Failure(apiErr("NOT_FOUND", 404))
        vm.confirm()
        assertEquals(DetailLoad.NOT_FOUND, vm.uiState.value.load)
    }

    @Test
    fun `403 SUBSCRIPTION_READ_ONLY bat bieu ngu va giu du lieu`() = runTest {
        failResolve(apiErr("SUBSCRIPTION_READ_ONLY", 403))
        val vm = vm()
        vm.fill(ResolveAction.IGNORE)
        vm.confirm()
        val s = vm.uiState.value
        assertTrue(s.isReadOnly)
        assertTrue(checker.subscriptionReadOnly.value)
        assertEquals(ResolveAction.IGNORE, s.selectedAction)
        assertEquals(note, s.note)
        assertFalse(s.canResolve)
        assertEquals(ResolveHint.EXPIRED, s.resolveHint)
    }

    @Test
    fun `403 ENTITLEMENT_REQUIRED thay toan man`() = runTest {
        failResolve(apiErr("ENTITLEMENT_REQUIRED", 403))
        val vm = vm()
        vm.fill(ResolveAction.IGNORE)
        vm.confirm()
        assertTrue(vm.uiState.value.planUnsupported)
    }

    @Test
    fun `403 PERMISSION_DENIED quay lai`() = runTest {
        failResolve(apiErr("PERMISSION_DENIED", 403))
        val vm = vm()
        vm.fill(ResolveAction.IGNORE)
        vm.uiEffect.test {
            vm.confirm()
            assertEquals(ReconDetailUiEffect.NavigateBack, awaitItem())
        }
    }

    // ------------------------------------------------------------ mất mạng sau khi gửi

    @Test
    fun `mat mang sau khi gui la chua ro ket qua, khong tu gui lai`() = runTest {
        failResolve(AppError.Network())
        val vm = vm()
        vm.fill(ResolveAction.IGNORE)
        vm.confirm()
        val s = vm.uiState.value
        assertTrue(s.unknownOutcome)
        assertFalse(s.canResolve)
        assertFalse(s.confirmOpen)
        assertEquals(1, resolveCalls.size)
        vm.onEvent(ReconDetailUiEvent.OnResolveClicked)
        vm.onEvent(ReconDetailUiEvent.OnConfirmed)
        assertEquals(1, resolveCalls.size)
    }

    @Test
    fun `503 OPERATION_TIMEOUT khi resolve la chac chua ghi gi, khong bat Kiem tra lai, giu lua chon de bam lai`() = runTest {
        failResolve(apiErr("OPERATION_TIMEOUT", 503, mapOf("reason" to "STATEMENT_TIMEOUT")))
        val vm = vm()
        vm.fill(ResolveAction.IGNORE)
        vm.confirm()
        val s = vm.uiState.value
        assertEquals(ReconIssue.TIMEOUT, s.blockFailure?.issue)
        assertFalse(s.unknownOutcome)
        assertEquals(ResolveAction.IGNORE, s.selectedAction)
        assertEquals(note, s.note)
        assertTrue(s.canResolve)
        assertEquals("khong tu gui lai", 1, resolveCalls.size)
    }

    @Test
    fun `409 STATE_CONFLICT khoa DEADLOCK va SERIALIZATION_FAILURE thu lai duoc, giu lua chon`() = runTest {
        listOf("DEADLOCK", "SERIALIZATION_FAILURE").forEach { reason ->
            failResolve(apiErr("STATE_CONFLICT", 409, mapOf("reason" to reason)))
            val vm = vm()
            vm.fill(ResolveAction.IGNORE)
            vm.confirm()
            val s = vm.uiState.value
            assertEquals(reason, ReconIssue.LOCK_TIMEOUT, s.blockFailure?.issue)
            assertEquals(ResolveAction.IGNORE, s.selectedAction)
            assertTrue(s.canResolve)
            assertFalse(s.unknownOutcome)
        }
    }

    @Test
    fun `409 STATE_CONFLICT trang thai da doi lam moi chi tiet va hien cau xu ly o noi khac`() = runTest {
        listOf("PAYMENT_ALREADY_SETTLED", "UNIQUE_CONFLICT", "REFERENCE_CONFLICT").forEach { reason ->
            failResolve(apiErr("STATE_CONFLICT", 409, mapOf("reason" to reason)))
            val vm = vm()
            vm.fill(ResolveAction.IGNORE)
            vm.confirm()
            val s = vm.uiState.value
            assertEquals(reason, ReconIssue.STATE_CHANGED, s.blockFailure?.issue)
            assertNull(reason, s.selectedAction)
            assertFalse(s.confirmOpen)
            assertFalse(s.unknownOutcome)
        }
        coVerify(atLeast = 6) { getDetail("rec-1") }
    }

    @Test
    fun `loi 5xx khi ghi cung la chua ro ket qua`() = runTest {
        failResolve(apiErr("INTERNAL_ERROR", 500))
        val vm = vm()
        vm.fill(ResolveAction.IGNORE)
        vm.confirm()
        assertTrue(vm.uiState.value.unknownOutcome)
    }

    @Test
    fun `kiem tra lai - da xu ly thi hien thanh cong, khong gui lai resolve`() = runTest {
        failResolve(AppError.Network())
        val vm = vm()
        vm.fill(ResolveAction.IGNORE)
        vm.confirm()
        coEvery { getDetail(any()) } returns AppResult.Success(
            reconDetail(
                status = ProcessingStatus.IGNORED, allowed = emptyList(),
                resolution = ResolutionInfo(ResolveAction.IGNORE, note, "2026-11-03T09:00:00+07:00", "Admin")
            )
        )
        vm.uiEffect.test {
            vm.onEvent(ReconDetailUiEvent.OnRecheck)
            assertEquals(ReconDetailUiEffect.ShowMessage(R.string.recon_det_resolved_ok), awaitItem())
        }
        val s = vm.uiState.value
        assertFalse(s.unknownOutcome)
        assertTrue(s.isHandled)
        assertEquals(1, resolveCalls.size)
    }

    @Test
    fun `kiem tra lai - chua xu ly thi mo lai nut Xu ly, giu lua chon`() = runTest {
        failResolve(AppError.Network())
        val vm = vm()
        vm.fill(ResolveAction.IGNORE)
        vm.confirm()
        vm.onEvent(ReconDetailUiEvent.OnRecheck)
        val s = vm.uiState.value
        assertFalse(s.unknownOutcome)
        assertFalse(s.isHandled)
        assertEquals(ResolveAction.IGNORE, s.selectedAction)
        assertTrue(s.canResolve)
        assertEquals(1, resolveCalls.size)
    }

    @Test
    fun `kiem tra lai that bai van o trang thai chua ro va bao nhe`() = runTest {
        failResolve(AppError.Network())
        val vm = vm()
        vm.fill(ResolveAction.IGNORE)
        vm.confirm()
        coEvery { getDetail(any()) } returns AppResult.Failure(AppError.Network())
        vm.uiEffect.test {
            vm.onEvent(ReconDetailUiEvent.OnRecheck)
            assertEquals(ReconDetailUiEffect.ShowMessage(R.string.recon_err_network), awaitItem())
        }
        assertTrue(vm.uiState.value.unknownOutcome)
        assertFalse(vm.uiState.value.rechecking)
    }

    // ------------------------------------------------------------ quay lại, khôi phục, mở hóa đơn

    @Test
    fun `Back khi da chon hanh dong hoac nhap ly do thi hoi bo thay doi`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(ReconDetailUiEvent.OnBackClicked)
            assertEquals(ReconDetailUiEffect.NavigateBack, awaitItem())
        }
        vm.fill(ResolveAction.IGNORE)
        vm.uiEffect.test {
            vm.onEvent(ReconDetailUiEvent.OnBackClicked)
            expectNoEvents()
        }
        assertTrue(vm.uiState.value.discardPromptOpen)
        vm.onEvent(ReconDetailUiEvent.OnDiscardDismissed)
        assertFalse(vm.uiState.value.discardPromptOpen)
        vm.onEvent(ReconDetailUiEvent.OnBackClicked)
        vm.uiEffect.test {
            vm.onEvent(ReconDetailUiEvent.OnDiscardConfirmed)
            assertEquals(ReconDetailUiEffect.NavigateBack, awaitItem())
        }
    }

    @Test
    fun `lua chon va ly do duoc giu khi tien trinh bi thu hoi`() = runTest {
        val handle = SavedStateHandle(mapOf(ARG_RECON_ID to "rec-1"))
        val first = vm(handle)
        first.onEvent(ReconDetailUiEvent.OnActionSelected(ResolveAction.MATCH_TO_PAYMENT))
        first.onEvent(ReconDetailUiEvent.OnSuggestionSelected("pay-1"))
        first.onEvent(ReconDetailUiEvent.OnNoteChanged(note))
        val restored = vm(handle)
        val s = restored.uiState.value
        assertEquals(ResolveAction.MATCH_TO_PAYMENT, s.selectedAction)
        assertEquals("pay-1", s.selectedPaymentId)
        assertEquals(note, s.note)
        assertTrue(s.canResolve)
    }

    @Test
    fun `lua chon khong con hop le sau khi lam moi thi bi bo`() = runTest {
        val handle = SavedStateHandle(mapOf(ARG_RECON_ID to "rec-1", "recon_detail_action" to "COLLECT_REMAINDER"))
        val vm = vm(handle)
        assertNull(vm.uiState.value.selectedAction)
    }

    @Test
    fun `mo hoa don lien quan`() = runTest {
        coEvery { getDetail(any()) } returns AppResult.Success(
            reconDetail(
                related = RelatedPayment("pay-1", "inv-1", "HD-1", "PENDING_PAYMENT", "PTK7M2Q9XR", 300_000, "PENDING"),
                allowed = emptyList(), status = ProcessingStatus.RESOLVED
            )
        )
        val vm = vm()
        assertNotNull(vm.uiState.value.detail?.relatedPayment)
        vm.uiEffect.test {
            vm.onEvent(ReconDetailUiEvent.OnOpenInvoice("inv-1"))
            assertEquals(ReconDetailUiEffect.OpenInvoice("inv-1"), awaitItem())
        }
    }

    @Test
    fun `chi doc hoac mat mang thi khong bam Xu ly duoc nhung van xem duoc`() = runTest {
        val vm = vm()
        vm.fill(ResolveAction.IGNORE)
        checker.setSubscriptionReadOnly(true)
        assertFalse(vm.uiState.value.canResolve)
        assertEquals(DetailLoad.LOADED, vm.uiState.value.load)
        vm.onEvent(ReconDetailUiEvent.OnResolveClicked)
        assertFalse(vm.uiState.value.confirmOpen)
    }
}

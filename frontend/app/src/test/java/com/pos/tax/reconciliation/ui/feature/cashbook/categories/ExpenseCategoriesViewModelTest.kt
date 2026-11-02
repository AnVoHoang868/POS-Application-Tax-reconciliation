package com.pos.tax.reconciliation.ui.feature.cashbook.categories

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookErrorCode
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategoryStatus
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.domain.usecase.cashbook.CreateExpenseCategoryUseCase
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetExpenseCategoriesUseCase
import com.pos.tax.reconciliation.domain.usecase.cashbook.UpdateExpenseCategoryUseCase
import com.pos.tax.reconciliation.ui.feature.cashbook.ARG_CREATE_TYPE
import com.pos.tax.reconciliation.ui.feature.cashbook.apiError
import com.pos.tax.reconciliation.ui.feature.cashbook.category
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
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

/** M9-S5: danh mục thu chi (tải/rỗng/lỗi, thêm, sửa, ngừng dùng, createType từ form lập phiếu). */
@OptIn(ExperimentalCoroutinesApi::class)
class ExpenseCategoriesViewModelTest {

    private val getCategories = mockk<GetExpenseCategoriesUseCase>()
    private val createCategory = mockk<CreateExpenseCategoryUseCase>()
    private val updateCategory = mockk<UpdateExpenseCategoryUseCase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { getCategories(any(), any()) } returns AppResult.Success(listOf(category("c1", "Tiền điện")))
        coEvery { createCategory(any(), any(), any()) } answers { AppResult.Success(category("new", firstArg())) }
        coEvery { updateCategory(any(), any(), any(), any()) } returns AppResult.Success(category("c1", "Điện nước"))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun checker() = PermissionChecker().apply { update(listOf(Permissions.CASHBOOK_WRITE), canViewBalances = true, canManageExpenseCategories = true) }

    private fun vm(createType: String? = null, perms: PermissionChecker = checker()) =
        ExpenseCategoriesViewModel(
            SavedStateHandle(if (createType == null) emptyMap() else mapOf(ARG_CREATE_TYPE to createType)),
            perms, getCategories, createCategory, updateCategory
        )

    @Test
    fun `tai mac dinh loai Chi dang dung`() {
        val vm = vm()
        coVerify { getCategories(ExpenseType.EXPENSE, ExpenseCategoryStatus.ACTIVE) }
        assertEquals(1, vm.uiState.value.items.size)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `rong theo loai va trang thai, khong seed danh muc`() {
        coEvery { getCategories(any(), any()) } returns AppResult.Success(emptyList())
        val vm = vm()
        assertTrue(vm.uiState.value.items.isEmpty())
        assertNull(vm.uiState.value.loadErrorRes)
        assertTrue(vm.uiState.value.writeEnabled) // CTA "Tạo danh mục" bấm được
    }

    @Test
    fun `loi tai co thong bao va thu lai duoc`() {
        coEvery { getCategories(any(), any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        assertEquals(R.string.m9_err_network, vm.uiState.value.loadErrorRes)
        coEvery { getCategories(any(), any()) } returns AppResult.Success(listOf(category()))
        vm.onEvent(ExpenseCategoriesUiEvent.OnRetry)
        assertNull(vm.uiState.value.loadErrorRes)
        assertEquals(1, vm.uiState.value.items.size)
    }

    @Test
    fun `chuyen loai va trang thai goi API dung tham so`() {
        val vm = vm()
        vm.onEvent(ExpenseCategoriesUiEvent.OnTypeSelected(ExpenseType.OTHER_INCOME))
        vm.onEvent(ExpenseCategoriesUiEvent.OnStatusSelected(ExpenseCategoryStatus.INACTIVE))
        coVerify { getCategories(ExpenseType.OTHER_INCOME, ExpenseCategoryStatus.ACTIVE) }
        coVerify { getCategories(ExpenseType.OTHER_INCOME, ExpenseCategoryStatus.INACTIVE) }
    }

    @Test
    fun `them danh muc chi mac dinh khong tru thue, ten duoc cat va gop khoang trang, tai lai danh sach`() = runTest {
        val vm = vm()
        vm.uiEffect.test {
            vm.onEvent(ExpenseCategoriesUiEvent.OnAddClicked())
            vm.onEvent(ExpenseCategoriesUiEvent.OnNameChanged("  Tiền   điện <x> "))
            assertFalse(vm.uiState.value.sheet!!.isTaxDeductible)
            assertEquals("  Tiền   điện x ", vm.uiState.value.sheet!!.name) // không cắt khi đang gõ
            vm.onEvent(ExpenseCategoriesUiEvent.OnTaxChanged(true))
            vm.onEvent(ExpenseCategoriesUiEvent.OnSave)
            assertEquals(ExpenseCategoriesUiEffect.ShowMessage(R.string.m9_cat_added_ok, "Tiền điện x"), awaitItem())
        }
        coVerify { createCategory("Tiền điện x", ExpenseType.EXPENSE, true) }
        assertNull(vm.uiState.value.sheet)
        coVerify(atLeast = 2) { getCategories(any(), any()) }
    }

    @Test
    fun `danh muc thu khac khong gui co thue`() {
        val vm = vm()
        vm.onEvent(ExpenseCategoriesUiEvent.OnAddClicked(ExpenseType.OTHER_INCOME))
        vm.onEvent(ExpenseCategoriesUiEvent.OnNameChanged("Thanh lý"))
        vm.onEvent(ExpenseCategoriesUiEvent.OnTaxChanged(true)) // bị bỏ qua với loại thu khác
        vm.onEvent(ExpenseCategoriesUiEvent.OnSave)
        coVerify { createCategory("Thanh lý", ExpenseType.OTHER_INCOME, false) }
    }

    @Test
    fun `ten rong thi nut mo va khong goi API, ten 255 ky tu va loc ky tu la`() {
        val vm = vm()
        vm.onEvent(ExpenseCategoriesUiEvent.OnAddClicked())
        assertFalse(vm.uiState.value.sheet!!.canSave)
        vm.onEvent(ExpenseCategoriesUiEvent.OnNameChanged("   "))
        assertFalse(vm.uiState.value.sheet!!.canSave)
        vm.onEvent(ExpenseCategoriesUiEvent.OnSave)
        assertEquals(R.string.m9_cat_name_err_required, vm.uiState.value.sheet?.nameError)
        coVerify(exactly = 0) { createCategory(any(), any(), any()) }
        vm.onEvent(ExpenseCategoriesUiEvent.OnNameChanged("a".repeat(300)))
        assertEquals(255, vm.uiState.value.sheet!!.name.length)
    }

    @Test
    fun `trung ten hien loi duoi o Ten va giu bang`() {
        coEvery { createCategory(any(), any(), any()) } returns AppResult.Failure(apiError(CashbookErrorCode.CATEGORY_NAME_USED, 409))
        val vm = vm()
        vm.onEvent(ExpenseCategoriesUiEvent.OnAddClicked())
        vm.onEvent(ExpenseCategoriesUiEvent.OnNameChanged("Tiền điện"))
        vm.onEvent(ExpenseCategoriesUiEvent.OnSave)
        val sheet = vm.uiState.value.sheet!!
        assertEquals(R.string.m9_cat_name_err_duplicate, sheet.nameError)
        assertFalse(sheet.isSaving)
        assertEquals("Tiền điện", sheet.name)
    }

    @Test
    fun `bam dup Luu chi gui mot lan`() = runTest {
        coEvery { createCategory(any(), any(), any()) } coAnswers { delay(200); AppResult.Success(category("new")) }
        val vm = vm()
        vm.onEvent(ExpenseCategoriesUiEvent.OnAddClicked())
        vm.onEvent(ExpenseCategoriesUiEvent.OnNameChanged("Mặt bằng"))
        vm.onEvent(ExpenseCategoriesUiEvent.OnSave)
        vm.onEvent(ExpenseCategoriesUiEvent.OnSave)
        assertTrue(vm.uiState.value.sheet!!.isSaving)
        advanceUntilIdle()
        coVerify(exactly = 1) { createCategory(any(), any(), any()) }
    }

    @Test
    fun `mat mang khi luu hien loi trong bang va giu du lieu`() {
        coEvery { createCategory(any(), any(), any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.onEvent(ExpenseCategoriesUiEvent.OnAddClicked())
        vm.onEvent(ExpenseCategoriesUiEvent.OnNameChanged("Mặt bằng"))
        vm.onEvent(ExpenseCategoriesUiEvent.OnSave)
        val sheet = vm.uiState.value.sheet!!
        assertEquals(R.string.m9_cat_err_network, sheet.errorRes)
        assertEquals("Mặt bằng", sheet.name)
        assertFalse(sheet.isSaving)
    }

    @Test
    fun `mo tu form lap phieu voi createType mo san bang them dung loai va tra id ve form`() = runTest {
        val vm = vm(createType = "OTHER_INCOME")
        val sheet = vm.uiState.value.sheet
        assertNotNull(sheet)
        assertEquals(ExpenseType.OTHER_INCOME, sheet!!.type)
        assertEquals(ExpenseType.OTHER_INCOME, vm.uiState.value.type)
        vm.onEvent(ExpenseCategoriesUiEvent.OnNameChanged("Thanh lý"))
        vm.uiEffect.test {
            vm.onEvent(ExpenseCategoriesUiEvent.OnSave)
            assertEquals(ExpenseCategoriesUiEffect.ReturnCreated("new"), awaitItem())
        }
    }

    @Test
    fun `sua danh muc chi gui truong da doi, khong gui type, nut Luu mo khi khong doi gi`() {
        val vm = vm()
        val c = category("c1", "Tiền điện", tax = true)
        vm.onEvent(ExpenseCategoriesUiEvent.OnItemClicked(c))
        assertFalse(vm.uiState.value.sheet!!.canSave)
        assertEquals(ExpenseType.EXPENSE, vm.uiState.value.sheet!!.type)
        vm.onEvent(ExpenseCategoriesUiEvent.OnTaxChanged(false))
        assertTrue(vm.uiState.value.sheet!!.canSave)
        vm.onEvent(ExpenseCategoriesUiEvent.OnSave)
        coVerify { updateCategory("c1", null, false, null) }
    }

    @Test
    fun `loai khong doi duoc khi sua`() {
        val vm = vm()
        vm.onEvent(ExpenseCategoriesUiEvent.OnItemClicked(category("c1")))
        vm.onEvent(ExpenseCategoriesUiEvent.OnSheetTypeChanged(ExpenseType.OTHER_INCOME))
        assertEquals(ExpenseType.EXPENSE, vm.uiState.value.sheet!!.type)
    }

    @Test
    fun `ngung dung phai qua hop xac nhan roi goi PATCH status INACTIVE`() = runTest {
        val vm = vm()
        vm.onEvent(ExpenseCategoriesUiEvent.OnItemClicked(category("c1", "Tiền điện")))
        vm.onEvent(ExpenseCategoriesUiEvent.OnDeactivateClicked)
        assertEquals("c1", vm.uiState.value.deactivating?.id)
        coVerify(exactly = 0) { updateCategory(any(), any(), any(), any()) }
        vm.uiEffect.test {
            vm.onEvent(ExpenseCategoriesUiEvent.OnDeactivateConfirm)
            assertEquals(ExpenseCategoriesUiEffect.ShowMessage(R.string.m9_cat_deactivated_ok, "Tiền điện"), awaitItem())
        }
        coVerify { updateCategory("c1", null, null, ExpenseCategoryStatus.INACTIVE) }
        assertNull(vm.uiState.value.deactivating)
        assertNull(vm.uiState.value.sheet)
    }

    @Test
    fun `loi khi ngung dung hien trong hop xac nhan`() {
        coEvery { updateCategory(any(), any(), any(), any()) } returns AppResult.Failure(AppError.Network())
        val vm = vm()
        vm.onEvent(ExpenseCategoriesUiEvent.OnItemClicked(category("c1")))
        vm.onEvent(ExpenseCategoriesUiEvent.OnDeactivateClicked)
        vm.onEvent(ExpenseCategoriesUiEvent.OnDeactivateConfirm)
        assertEquals(R.string.m9_cat_err_network, vm.uiState.value.deactivateErrorRes)
        assertNotNull(vm.uiState.value.deactivating)
    }

    @Test
    fun `dung lai danh muc khong can hop xac nhan`() = runTest {
        val vm = vm()
        vm.onEvent(ExpenseCategoriesUiEvent.OnItemClicked(category("c1", "Tiền điện", status = ExpenseCategoryStatus.INACTIVE)))
        vm.uiEffect.test {
            vm.onEvent(ExpenseCategoriesUiEvent.OnReactivate)
            assertEquals(ExpenseCategoriesUiEffect.ShowMessage(R.string.m9_cat_reactivated_ok, "Tiền điện"), awaitItem())
        }
        coVerify { updateCategory("c1", null, null, ExpenseCategoryStatus.ACTIVE) }
    }

    @Test
    fun `NOT_FOUND khi luu dong bang va lam moi`() = runTest {
        coEvery { updateCategory(any(), any(), any(), any()) } returns AppResult.Failure(apiError(CashbookErrorCode.NOT_FOUND, 404))
        val vm = vm()
        vm.onEvent(ExpenseCategoriesUiEvent.OnItemClicked(category("c1", "Tiền điện")))
        vm.onEvent(ExpenseCategoriesUiEvent.OnNameChanged("Điện nước"))
        vm.uiEffect.test {
            vm.onEvent(ExpenseCategoriesUiEvent.OnSave)
            assertEquals(ExpenseCategoriesUiEffect.ShowMessage(R.string.m9_cat_not_found), awaitItem())
        }
        assertNull(vm.uiState.value.sheet)
    }

    @Test
    fun `chi doc hoac mat mang thi them luu ngung dung bi vo hieu`() {
        val perms = checker()
        val vm = vm(perms = perms)
        perms.setSubscriptionReadOnly(true)
        vm.onEvent(ExpenseCategoriesUiEvent.OnAddClicked())
        assertNull(vm.uiState.value.sheet)
        perms.setSubscriptionReadOnly(false)
        vm.onEvent(ExpenseCategoriesUiEvent.OnConnectivityChanged(false))
        vm.onEvent(ExpenseCategoriesUiEvent.OnAddClicked())
        assertNull(vm.uiState.value.sheet)
        vm.onEvent(ExpenseCategoriesUiEvent.OnConnectivityChanged(true))
        vm.onEvent(ExpenseCategoriesUiEvent.OnAddClicked())
        vm.onEvent(ExpenseCategoriesUiEvent.OnNameChanged("X"))
        vm.onEvent(ExpenseCategoriesUiEvent.OnConnectivityChanged(false))
        vm.onEvent(ExpenseCategoriesUiEvent.OnSave)
        coVerify(exactly = 0) { createCategory(any(), any(), any()) }
        // vẫn xem được danh sách và mở bảng sửa ở chế độ chỉ xem
        vm.onEvent(ExpenseCategoriesUiEvent.OnItemClicked(category()))
        assertNotNull(vm.uiState.value.sheet)
    }

    @Test
    fun `SUBSCRIPTION_READ_ONLY khi luu bat co chi doc`() {
        val perms = checker()
        coEvery { createCategory(any(), any(), any()) } returns AppResult.Failure(apiError(CashbookErrorCode.SUBSCRIPTION_READ_ONLY, 403))
        val vm = vm(perms = perms)
        vm.onEvent(ExpenseCategoriesUiEvent.OnAddClicked())
        vm.onEvent(ExpenseCategoriesUiEvent.OnNameChanged("X"))
        vm.onEvent(ExpenseCategoriesUiEvent.OnSave)
        assertTrue(perms.subscriptionReadOnly.value)
        assertTrue(vm.uiState.value.isReadOnly)
    }

    // ---- Quyền quản lý danh mục (can_manage_expense_categories) ----

    private fun viewerOnly() = PermissionChecker().apply {
        update(listOf(Permissions.CASHBOOK_WRITE), canViewBalances = false, canManageExpenseCategories = false)
    }

    @Test
    fun `STAFF duoc cap chi xem danh sach, khong them sua hay ngung dung`() {
        val vm = vm(perms = viewerOnly())
        assertFalse(vm.uiState.value.canManage)
        assertFalse(vm.uiState.value.writeEnabled)
        assertEquals(1, vm.uiState.value.items.size) // vẫn xem được danh sách
        vm.onEvent(ExpenseCategoriesUiEvent.OnAddClicked())
        assertNull(vm.uiState.value.sheet)
        vm.onEvent(ExpenseCategoriesUiEvent.OnItemClicked(category()))
        assertNull(vm.uiState.value.sheet)
        coVerify(exactly = 0) { createCategory(any(), any(), any()) }
        coVerify(exactly = 0) { updateCategory(any(), any(), any(), any()) }
    }

    @Test
    fun `mo voi createType nhung khong co quyen thi khong mo bang them`() {
        assertNull(vm(createType = "EXPENSE", perms = viewerOnly()).uiState.value.sheet)
    }

    @Test
    fun `quyen quan ly mat giua chung thi dong bang dang mo, co lai thi bat lai`() {
        val perms = checker()
        val vm = vm(perms = perms)
        vm.onEvent(ExpenseCategoriesUiEvent.OnAddClicked())
        assertNotNull(vm.uiState.value.sheet)
        perms.update(listOf(Permissions.CASHBOOK_WRITE), canViewBalances = false, canManageExpenseCategories = false)
        assertFalse(vm.uiState.value.canManage)
        assertNull(vm.uiState.value.sheet)
        perms.update(listOf(Permissions.CASHBOOK_WRITE), canViewBalances = false, canManageExpenseCategories = true)
        assertTrue(vm.uiState.value.canManage)
    }
}

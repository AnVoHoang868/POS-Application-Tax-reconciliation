package com.pos.tax.reconciliation.ui.feature.staff

import android.content.Context
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.domain.model.staff.CreateStaffParams
import com.pos.tax.reconciliation.domain.model.staff.PermissionCatalog
import com.pos.tax.reconciliation.domain.usecase.auth.GetCurrentUserUseCase
import com.pos.tax.reconciliation.domain.usecase.staff.CreateStaffUseCase
import com.pos.tax.reconciliation.domain.usecase.staff.DeleteStaffUseCase
import com.pos.tax.reconciliation.domain.usecase.staff.GetPermissionCatalogUseCase
import com.pos.tax.reconciliation.domain.usecase.staff.GetStaffUseCase
import com.pos.tax.reconciliation.domain.usecase.staff.ResetStaffPasswordUseCase
import com.pos.tax.reconciliation.domain.usecase.staff.SetStaffLockedUseCase
import com.pos.tax.reconciliation.domain.usecase.staff.UpdateStaffUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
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

@OptIn(ExperimentalCoroutinesApi::class)
class StaffListViewModelTest {

    private val getCurrentUser = mockk<GetCurrentUserUseCase>()
    private val getStaff = mockk<GetStaffUseCase>()
    private val getCatalog = mockk<GetPermissionCatalogUseCase>()
    private val createStaff = mockk<CreateStaffUseCase>()
    private val updateStaff = mockk<UpdateStaffUseCase>(relaxed = true)
    private val setLocked = mockk<SetStaffLockedUseCase>()
    private val resetPassword = mockk<ResetStaffPasswordUseCase>(relaxed = true)
    private val deleteStaff = mockk<DeleteStaffUseCase>(relaxed = true)
    private val context = mockk<Context>()

    private val catalog = PermissionCatalog(
        flags = listOf("sale.create", "price.override", "product.write", "user.manage"),
        adminOnly = setOf("user.manage"),
        roleDefaults = mapOf(
            "STAFF" to setOf("sale.create"),
            "MANAGER" to setOf("sale.create", "price.override", "product.write")
        )
    )

    private fun profile(id: String, role: UserRole, status: String = "ACTIVE", perms: Set<String> = emptySet()) =
        UserProfile(
            id = id, storeId = "s", fullName = "Name $id", username = id, email = "$id@x.vn",
            role = role, status = status, permissions = perms
        )

    private val admin = profile("admin", UserRole.ADMIN, perms = setOf("user.manage", "sale.create"))
    private val staff1 = profile("st1", UserRole.STAFF, perms = setOf("sale.create"))

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { context.getString(any()) } returns "loi"
        every { context.getString(any(), *anyVararg()) } returns "loi"
        coEvery { getCurrentUser() } returns AppResult.Success(admin)
        coEvery { getCatalog() } returns AppResult.Success(catalog)
        coEvery { getStaff() } returns AppResult.Success(listOf(admin, staff1))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm() = StaffListViewModel(
        getCurrentUser, getStaff, getCatalog, createStaff, updateStaff, setLocked, resetPassword, deleteStaff, context
    )

    @Test
    fun `ADMIN tai danh sach va danh muc quyen`() = runTest {
        val vm = vm()
        val s = vm.uiState.value
        assertTrue(s.canManage)
        assertEquals(2, s.staffList.size)
        assertEquals(catalog, s.catalog)
        assertEquals("admin", s.currentUserId)
    }

    @Test
    fun `nguoi khong co user manage khong goi danh sach`() = runTest {
        coEvery { getCurrentUser() } returns AppResult.Success(staff1)
        val vm = vm()
        assertFalse(vm.uiState.value.canManage)
        coVerify(exactly = 0) { getStaff() }
    }

    @Test
    fun `tao nhan vien voi quyen bat them thi gui grant`() = runTest {
        val captured = slot<CreateStaffParams>()
        coEvery { createStaff(capture(captured)) } returns AppResult.Success(staff1)
        val vm = vm()

        vm.onEvent(StaffListUiEvent.OnAddClick)
        vm.onEvent(StaffListUiEvent.OnFullNameChanged("Tran Thi B"))
        vm.onEvent(StaffListUiEvent.OnEmailChanged("bb@shop.vn"))
        vm.onEvent(StaffListUiEvent.OnPasswordChanged("Password123"))
        vm.onEvent(StaffListUiEvent.OnPermissionToggled("price.override"))
        vm.onEvent(StaffListUiEvent.OnSubmitForm)

        assertEquals("bb", captured.captured.username) // goi y tu email
        assertEquals(UserRole.STAFF, captured.captured.role)
        assertEquals(setOf("price.override"), captured.captured.permissions?.grant)
        assertTrue(captured.captured.permissions?.revoke.isNullOrEmpty())
        assertNull(vm.uiState.value.dialog)
    }

    @Test
    fun `khong doi quyen mac dinh thi khong gui permissions`() = runTest {
        val captured = slot<CreateStaffParams>()
        coEvery { createStaff(capture(captured)) } returns AppResult.Success(staff1)
        val vm = vm()
        vm.onEvent(StaffListUiEvent.OnAddClick)
        vm.onEvent(StaffListUiEvent.OnFullNameChanged("Tran Thi B"))
        vm.onEvent(StaffListUiEvent.OnEmailChanged("bb@shop.vn"))
        vm.onEvent(StaffListUiEvent.OnPasswordChanged("Password123"))
        vm.onEvent(StaffListUiEvent.OnSubmitForm)
        assertNull(captured.captured.permissions)
    }

    @Test
    fun `doi vai tro dat lai co quyen ve mac dinh cua vai tro moi`() = runTest {
        val vm = vm()
        vm.onEvent(StaffListUiEvent.OnAddClick)
        vm.onEvent(StaffListUiEvent.OnRoleChanged(UserRole.MANAGER))
        val form = vm.uiState.value.dialog as StaffDialog.Form
        assertEquals(setOf("sale.create", "price.override", "product.write"), form.permissions)
    }

    @Test
    fun `form khong hop le thi hien loi va khong goi may chu`() = runTest {
        val vm = vm()
        vm.onEvent(StaffListUiEvent.OnAddClick)
        vm.onEvent(StaffListUiEvent.OnEmailChanged("sai"))
        vm.onEvent(StaffListUiEvent.OnPasswordChanged("yeu"))
        vm.onEvent(StaffListUiEvent.OnSubmitForm)
        val errors = (vm.uiState.value.dialog as StaffDialog.Form).errors
        assertNotNull(errors.fullName)
        assertNotNull(errors.email)
        assertNotNull(errors.password)
        coVerify(exactly = 0) { createStaff(any()) }
    }

    @Test
    fun `email trung hien loi tai o email va giu hop thoai`() = runTest {
        coEvery { createStaff(any()) } returns AppResult.Failure(
            AppError.Api(409, "EMAIL_ALREADY_USED", "Email đã được sử dụng")
        )
        val vm = vm()
        vm.onEvent(StaffListUiEvent.OnAddClick)
        vm.onEvent(StaffListUiEvent.OnFullNameChanged("Tran Thi B"))
        vm.onEvent(StaffListUiEvent.OnEmailChanged("bb@shop.vn"))
        vm.onEvent(StaffListUiEvent.OnPasswordChanged("Password123"))
        vm.onEvent(StaffListUiEvent.OnSubmitForm)

        val form = vm.uiState.value.dialog as StaffDialog.Form
        assertEquals("Email đã được sử dụng", form.errors.email)
        assertFalse(vm.uiState.value.isSubmitting)
    }

    @Test
    fun `khoa nhan vien dang hoat dong goi setLocked true`() = runTest {
        coEvery { setLocked(any(), any(), any()) } returns AppResult.Success(staff1.copy(status = "LOCKED"))
        val vm = vm()
        vm.onEvent(StaffListUiEvent.OnLockClick(staff1))
        vm.onEvent(StaffListUiEvent.OnConfirmLock)
        coVerify { setLocked("st1", true, null) }
    }

    @Test
    fun `dat lai mat khau yeu bi chan`() = runTest {
        val vm = vm()
        vm.onEvent(StaffListUiEvent.OnResetPasswordClick(staff1))
        vm.onEvent(StaffListUiEvent.OnResetPasswordChanged("123"))
        vm.onEvent(StaffListUiEvent.OnConfirmResetPassword)
        assertNotNull((vm.uiState.value.dialog as StaffDialog.ResetPassword).error)
        coVerify(exactly = 0) { resetPassword(any(), any()) }
    }
}

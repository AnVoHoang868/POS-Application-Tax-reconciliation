package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.api.UsersApiService
import com.pos.tax.reconciliation.data.remote.dto.auth.UserProfileDto
import com.pos.tax.reconciliation.data.remote.dto.staff.CreateUserRequestDto
import com.pos.tax.reconciliation.data.remote.dto.staff.LockRequestDto
import com.pos.tax.reconciliation.data.remote.dto.staff.PermissionCatalogDto
import com.pos.tax.reconciliation.data.remote.dto.staff.ResetPasswordRequestDto
import com.pos.tax.reconciliation.data.remote.dto.staff.UpdateUserRequestDto
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.staff.CreateStaffParams
import com.pos.tax.reconciliation.domain.model.staff.PermissionOverrides
import com.pos.tax.reconciliation.domain.model.staff.UpdateStaffParams
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class StaffRepositoryImplTest {

    private val api = mockk<UsersApiService>()
    private val repo = StaffRepositoryImpl(api)

    private fun <T> ok(data: T) = Response.success(ApiEnvelope(success = true, data = data))

    private fun userDto(id: String, role: String = "STAFF", status: String = "ACTIVE") = UserProfileDto(
        id = id,
        storeId = "s-1",
        fullName = "User $id",
        username = "user_$id",
        email = "$id@test.vn",
        role = role,
        status = status
    )

    @Test
    fun `getStaff xu ly phan trang cursor do while cho den khi nextCursor null`() = runTest {
        val page1 = Page(items = listOf(userDto("1"), userDto("2")), nextCursor = "cur-1")
        val page2 = Page(items = listOf(userDto("3")), nextCursor = null)

        coEvery { api.listUsers(cursor = null) } returns ok(page1)
        coEvery { api.listUsers(cursor = "cur-1") } returns ok(page2)

        val result = repo.getStaff()

        assertTrue(result is AppResult.Success)
        val list = (result as AppResult.Success).data
        assertEquals(3, list.size)
        assertEquals(listOf("1", "2", "3"), list.map { it.id })
    }

    @Test
    fun `createStaff map tham so sang DTO va goi createUser`() = runTest {
        val captured = slot<CreateUserRequestDto>()
        coEvery { api.createUser(capture(captured)) } returns ok(userDto("new-1"))

        val params = CreateStaffParams(
            fullName = "  Le Thi C  ",
            email = "  C@Test.VN  ",
            username = "  lethic  ",
            role = UserRole.STAFF,
            password = "Password123",
            phone = "  0909000111  ",
            permissions = PermissionOverrides(grant = setOf("price.override"))
        )
        val result = repo.createStaff(params)

        assertTrue(result is AppResult.Success)
        assertEquals("Le Thi C", captured.captured.fullName)
        assertEquals("c@test.vn", captured.captured.email)
        assertEquals("lethic", captured.captured.username)
        assertEquals("STAFF", captured.captured.role)
        assertEquals(listOf("price.override"), captured.captured.permissions?.grant)
    }

    @Test
    fun `updateStaff gui UpdateUserRequestDto`() = runTest {
        val captured = slot<UpdateUserRequestDto>()
        coEvery { api.updateUser("u-1", capture(captured)) } returns ok(userDto("u-1"))

        val params = UpdateStaffParams(
            fullName = "Le Thi C Updated",
            phone = "0988888888"
        )
        val result = repo.updateStaff("u-1", params)

        assertTrue(result is AppResult.Success)
        assertEquals("Le Thi C Updated", captured.captured.fullName)
        assertEquals("0988888888", captured.captured.phone)
    }

    @Test
    fun `setLocked voi locked=true goi lockUser`() = runTest {
        val captured = slot<LockRequestDto>()
        coEvery { api.lockUser("u-1", capture(captured)) } returns ok(userDto("u-1", status = "LOCKED"))

        val result = repo.setLocked("u-1", locked = true, reason = "Tam nghi viec")

        assertTrue(result is AppResult.Success)
        assertEquals("LOCKED", (result as AppResult.Success).data.status)
        assertEquals("Tam nghi viec", captured.captured.reason)
        coVerify(exactly = 1) { api.lockUser("u-1", any()) }
    }

    @Test
    fun `setLocked voi locked=false goi unlockUser`() = runTest {
        coEvery { api.unlockUser("u-1", any()) } returns ok(userDto("u-1", status = "ACTIVE"))

        val result = repo.setLocked("u-1", locked = false, reason = null)

        assertTrue(result is AppResult.Success)
        assertEquals("ACTIVE", (result as AppResult.Success).data.status)
        coVerify(exactly = 1) { api.unlockUser("u-1", any()) }
    }

    @Test
    fun `resetPassword gui ResetPasswordRequestDto`() = runTest {
        val captured = slot<ResetPasswordRequestDto>()
        coEvery { api.resetPassword("u-1", capture(captured)) } returns ok(userDto("u-1"))

        val result = repo.resetPassword("u-1", "NewSecret123")

        assertTrue(result is AppResult.Success)
        assertEquals("NewSecret123", captured.captured.newPassword)
    }

    @Test
    fun `getPermissionCatalog map sang domain`() = runTest {
        val catalogDto = PermissionCatalogDto(
            flags = listOf("sale.create"),
            adminOnly = listOf("user.manage"),
            roleDefaults = mapOf("STAFF" to listOf("sale.create"))
        )
        coEvery { api.getPermissionCatalog() } returns ok(catalogDto)

        val result = repo.getPermissionCatalog()

        assertTrue(result is AppResult.Success)
        val catalog = (result as AppResult.Success).data
        assertEquals(listOf("sale.create"), catalog.flags)
        assertEquals(setOf("user.manage"), catalog.adminOnly)
    }
}

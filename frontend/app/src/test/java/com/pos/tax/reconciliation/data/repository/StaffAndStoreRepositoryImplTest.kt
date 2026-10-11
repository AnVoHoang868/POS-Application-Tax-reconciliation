package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.api.StoreApiService
import com.pos.tax.reconciliation.data.remote.api.UsersApiService
import com.pos.tax.reconciliation.data.remote.dto.auth.UserProfileDto
import com.pos.tax.reconciliation.data.remote.dto.staff.CreateUserRequestDto
import com.pos.tax.reconciliation.data.remote.dto.staff.LockRequestDto
import com.pos.tax.reconciliation.data.remote.dto.staff.PermissionCatalogDto
import com.pos.tax.reconciliation.data.remote.dto.staff.ResetPasswordRequestDto
import com.pos.tax.reconciliation.data.remote.dto.staff.UpdateUserRequestDto
import com.pos.tax.reconciliation.data.remote.dto.store.StoreDto
import com.pos.tax.reconciliation.data.remote.dto.store.StoreUpdateRequestDto
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.staff.CreateStaffParams
import com.pos.tax.reconciliation.domain.model.staff.PermissionOverrides
import com.pos.tax.reconciliation.domain.model.staff.UpdateStaffParams
import com.pos.tax.reconciliation.domain.model.store.UpdateStoreParams
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

/** Phủ repository nhân viên (ST-xx) và thông tin cửa hàng (SP-xx). */
class StaffAndStoreRepositoryImplTest {

    private val users = mockk<UsersApiService>()
    private val storeApi = mockk<StoreApiService>()
    private val staffRepo = StaffRepositoryImpl(users)
    private val storeRepo = StoreRepositoryImpl(storeApi)

    private fun <T> ok(data: T) = Response.success(ApiEnvelope(success = true, data = data))

    private fun user(id: String, role: String = "STAFF", status: String = "ACTIVE") = UserProfileDto(
        id = id, storeId = "s1", fullName = "NV $id", username = "u$id", email = "$id@shop.vn", role = role, status = status
    )

    // ---------------------------------------------------------------- staff
    @Test
    fun `danh sach nhan vien di het cac trang theo cursor`() = runTest {
        coEvery { users.listUsers(cursor = null) } returns ok(Page(listOf(user("1"), user("2")), "c2", 3))
        coEvery { users.listUsers(cursor = "c2") } returns ok(Page(listOf(user("3")), null, 3))
        val res = staffRepo.getStaff() as AppResult.Success
        assertEquals(listOf("1", "2", "3"), res.data.map { it.id })
    }

    @Test
    fun `danh sach nhan vien loi giua chung thi tra loi`() = runTest {
        coEvery { users.listUsers(cursor = null) } returns ok(Page(listOf(user("1")), "c2", 2))
        coEvery { users.listUsers(cursor = "c2") } throws java.io.IOException()
        assertTrue(staffRepo.getStaff() is AppResult.Failure)
    }

    @Test
    fun `tao nhan vien cat khoang trang chuan hoa email va gui co quyen da sap xep`() = runTest {
        val body = slot<CreateUserRequestDto>()
        coEvery { users.createUser(capture(body)) } returns ok(user("9", "MANAGER"))
        val res = staffRepo.createStaff(
            CreateStaffParams(
                fullName = " Lan ", email = " LAN@Shop.VN ", username = " lan ", role = UserRole.MANAGER,
                password = "Temp12345", phone = "  ",
                permissions = PermissionOverrides(grant = setOf("b.flag", "a.flag"), revoke = setOf("z.flag"))
            )
        )
        assertTrue(res is AppResult.Success)
        with(body.captured) {
            assertEquals("Lan", fullName)
            assertEquals("lan@shop.vn", email)
            assertEquals("lan", username)
            assertEquals("MANAGER", role)
            assertNull(phone)
            assertEquals(listOf("a.flag", "b.flag"), permissions?.grant)
            assertEquals(listOf("z.flag"), permissions?.revoke)
        }
    }

    @Test
    fun `cap nhat nhan vien chi gui truong duoc dat`() = runTest {
        val body = slot<UpdateUserRequestDto>()
        coEvery { users.updateUser("9", capture(body)) } returns ok(user("9"))
        staffRepo.updateStaff("9", UpdateStaffParams(role = UserRole.MANAGER))
        assertEquals("MANAGER", body.captured.role)
        assertNull(body.captured.fullName)
        assertNull(body.captured.email)
        assertNull(body.captured.permissions)
    }

    @Test
    fun `khoa va mo khoa goi dung endpoint voi ly do da cat`() = runTest {
        val lockBody = slot<LockRequestDto>()
        coEvery { users.lockUser("9", capture(lockBody)) } returns ok(user("9", status = "LOCKED"))
        coEvery { users.unlockUser("9", any()) } returns ok(user("9"))
        val locked = staffRepo.setLocked("9", true, "  nghỉ việc ") as AppResult.Success
        assertEquals("nghỉ việc", lockBody.captured.reason)
        assertEquals("LOCKED", locked.data.status)
        staffRepo.setLocked("9", false, null)
        coVerify(exactly = 1) { users.lockUser("9", any()) }
        coVerify(exactly = 1) { users.unlockUser("9", any()) }
    }

    @Test
    fun `dat lai mat khau gui mat khau moi`() = runTest {
        val body = slot<ResetPasswordRequestDto>()
        coEvery { users.resetPassword("9", capture(body)) } returns ok(user("9"))
        staffRepo.resetPassword("9", "Reset12345")
        assertEquals("Reset12345", body.captured.newPassword)
    }

    @Test
    fun `xoa nhan vien tra Success Unit`() = runTest {
        coEvery { users.deleteUser("9") } returns Response.success(ApiEnvelope(success = true, data = Any()))
        assertTrue(staffRepo.deleteStaff("9") is AppResult.Success)
    }

    @Test
    fun `danh muc quyen anh xa dung`() = runTest {
        coEvery { users.getPermissionCatalog() } returns ok(
            PermissionCatalogDto(
                flags = listOf("a", "b", "user.manage"), adminOnly = listOf("user.manage"),
                roleDefaults = mapOf("STAFF" to listOf("a"))
            )
        )
        val cat = (staffRepo.getPermissionCatalog() as AppResult.Success).data
        assertEquals(listOf("a", "b"), cat.delegableFlags)
        assertEquals(setOf("a"), cat.defaultsFor(UserRole.STAFF))
        assertEquals(emptySet<String>(), cat.defaultsFor(UserRole.MANAGER))
    }

    // ---------------------------------------------------------------- store
    @Test
    fun `lay thong tin cua hang anh xa sang domain`() = runTest {
        coEvery { storeApi.getStore() } returns ok(
            StoreDto(id = "s1", name = "An", taxFilingPeriod = "MONTH", phone = "0901234567")
        )
        val s = (storeRepo.getStore() as AppResult.Success).data
        assertEquals("An", s.name)
        assertEquals("MONTH", s.taxFilingPeriod)
        assertNull(s.email)
    }

    @Test
    fun `cap nhat cua hang gui du cac truong`() = runTest {
        val body = slot<StoreUpdateRequestDto>()
        coEvery { storeApi.updateStore(capture(body)) } returns ok(StoreDto(id = "s1", name = "Lan"))
        storeRepo.updateStore(
            UpdateStoreParams(
                name = "Lan", taxCode = "0312345678", businessType = "RETAIL", taxFilingPeriod = "QUARTER",
                phone = "0901234567", email = "lan@shop.vn", address = "1 Lê Lợi"
            )
        )
        with(body.captured) {
            assertEquals("Lan", name)
            assertEquals("QUARTER", taxFilingPeriod)
            assertEquals("lan@shop.vn", email)
            assertEquals("1 Lê Lợi", address)
        }
    }
}

package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.data.remote.api.AuthApiService
import com.pos.tax.reconciliation.data.remote.dto.auth.ChangePasswordRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.LoginRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.MeResponseDto
import com.pos.tax.reconciliation.data.remote.dto.auth.RegisterStoreRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.TokenResponseDto
import com.pos.tax.reconciliation.data.remote.dto.auth.UpdateProfileRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.UserProfileDto
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.auth.ChangePasswordParams
import com.pos.tax.reconciliation.domain.model.auth.LoginParams
import com.pos.tax.reconciliation.domain.model.auth.RegisterStoreParams
import com.pos.tax.reconciliation.domain.model.auth.UpdateProfileParams
import com.pos.tax.reconciliation.domain.repository.CatalogRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import okhttp3.MultipartBody
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response
import java.io.File
import java.io.IOException

/** Phủ đăng nhập/đăng ký/đổi mật khẩu/me/đăng xuất ở tầng repository (AUTH, PW, SES). */
class AuthRepositoryImplTest {

    private val api = mockk<AuthApiService>()
    private val tokens = mockk<TokenManager>()
    private val checker = PermissionChecker()
    private val catalog = mockk<CatalogRepository>(relaxed = true)
    private val warranty = mockk<com.pos.tax.reconciliation.data.local.memory.WarrantyLocalData>(relaxed = true)
    private val statementFiles = mockk<com.pos.tax.reconciliation.domain.repository.StatementFileRepository>(relaxed = true)
    private val repo = AuthRepositoryImpl(api, tokens, checker, catalog, warranty, statementFiles)

    private fun <T> ok(data: T) = Response.success(ApiEnvelope(success = true, data = data))

    private fun userDto(
        role: String = "ADMIN",
        mustChange: Boolean = false,
        perms: List<String> = listOf(Permissions.USER_MANAGE, Permissions.CASHBOOK_WRITE)
    ) = UserProfileDto(
        id = "u1", storeId = "s1", fullName = "Chủ", username = "chu", email = "chu@shop.vn",
        role = role, status = "ACTIVE", mustChangePassword = mustChange, permissions = perms
    )

    private fun tokenDto(user: UserProfileDto = userDto(), mustChange: Boolean = false) =
        TokenResponseDto(accessToken = "tok", mustChangePassword = mustChange, user = user)

    @Before
    fun setUp() {
        coEvery { tokens.getDeviceId() } returns "dev-1"
        coEvery { tokens.saveSession(any(), any(), any(), any()) } returns Unit
        coEvery { tokens.clearSession() } returns Unit
    }

    @Test
    fun `dang nhap chuan hoa email luu phien va cap nhat co quyen`() = runTest {
        val body = slot<LoginRequestDto>()
        coEvery { api.login(capture(body)) } returns ok(tokenDto())
        val res = repo.login(LoginParams("  Chu@Shop.VN ", "Secret123"))
        assertTrue(res is AppResult.Success)
        assertEquals("chu@shop.vn", body.captured.email)
        assertEquals("Secret123", body.captured.password)
        assertEquals("dev-1", body.captured.deviceId)
        coVerify { tokens.saveSession("tok", "ADMIN", "s1", "u1") }
        assertTrue(checker.has(Permissions.USER_MANAGE))
        assertEquals(UserRole.ADMIN, (res as AppResult.Success).data.user.role)
    }

    @Test
    fun `nhan vien moi bi buoc doi mat khau duoc phan anh tu token hoac user`() = runTest {
        coEvery { api.login(any()) } returns ok(tokenDto(userDto("STAFF"), mustChange = true))
        val res = repo.login(LoginParams("a@b.vn", "x")) as AppResult.Success
        assertTrue(res.data.user.mustChangePassword)

        coEvery { api.login(any()) } returns ok(tokenDto(userDto("STAFF", mustChange = true), mustChange = false))
        assertTrue((repo.login(LoginParams("a@b.vn", "x")) as AppResult.Success).data.user.mustChangePassword)
    }

    @Test
    fun `dang nhap that bai khong luu phien va khong doi co quyen`() = runTest {
        coEvery { api.login(any()) } throws IOException("offline")
        val res = repo.login(LoginParams("a@b.vn", "x"))
        assertTrue(res is AppResult.Failure)
        assertTrue((res as AppResult.Failure).error is AppError.Network)
        coVerify(exactly = 0) { tokens.saveSession(any(), any(), any(), any()) }
        assertTrue(checker.permissions.value.isEmpty())
    }

    @Test
    fun `dang ky cat khoang trang chuan hoa email va bo truong tuy chon rong`() = runTest {
        val body = slot<RegisterStoreRequestDto>()
        coEvery { api.registerStore(capture(body)) } returns ok(tokenDto())
        repo.registerStore(
            RegisterStoreParams(
                storeName = "  Tạp hóa An ", adminName = " Chủ ", email = " A@B.VN ", password = "Password123",
                taxCode = "  ", phone = "", businessType = null
            )
        )
        assertEquals("Tạp hóa An", body.captured.storeName)
        assertEquals("Chủ", body.captured.adminName)
        assertEquals("a@b.vn", body.captured.email)
        assertNull(body.captured.taxCode)
        assertNull(body.captured.phone)
        assertNull(body.captured.businessType)
        coVerify { tokens.saveSession("tok", "ADMIN", "s1", "u1") }
    }

    @Test
    fun `doi mat khau luu token moi thay cho token cu`() = runTest {
        val body = slot<ChangePasswordRequestDto>()
        coEvery { api.changePassword(capture(body)) } returns ok(
            TokenResponseDto(accessToken = "tok-new", user = userDto("STAFF", perms = listOf(Permissions.SALE_CREATE)))
        )
        val res = repo.changePassword(ChangePasswordParams("Temp12345", "Final12345"))
        assertTrue(res is AppResult.Success)
        assertEquals("Temp12345", body.captured.currentPassword)
        assertEquals("Final12345", body.captured.newPassword)
        coVerify { tokens.saveSession("tok-new", "STAFF", "s1", "u1") }
        assertTrue(checker.has(Permissions.SALE_CREATE))
        assertFalse(checker.has(Permissions.USER_MANAGE))
    }

    @Test
    fun `me cap nhat co quyen tu danh sach permissions cua may chu`() = runTest {
        coEvery { api.getCurrentUserProfile() } returns ok(
            MeResponseDto(user = userDto("MANAGER", perms = emptyList()), permissions = listOf(Permissions.CASHBOOK_WRITE))
        )
        val res = repo.getCurrentUserProfile() as AppResult.Success
        assertEquals(setOf(Permissions.CASHBOOK_WRITE), res.data.permissions)
        assertTrue(checker.has(Permissions.CASHBOOK_WRITE))
    }

    @Test
    fun `me that bai khong xoa co quyen dang co`() = runTest {
        checker.update(listOf(Permissions.USER_MANAGE))
        coEvery { api.getCurrentUserProfile() } throws IOException()
        assertTrue(repo.getCurrentUserProfile() is AppResult.Failure)
        assertTrue(checker.has(Permissions.USER_MANAGE))
    }

    @Test
    fun `dang xuat xoa phien va co quyen`() = runTest {
        checker.update(listOf(Permissions.USER_MANAGE))
        repo.logout()
        coVerify(exactly = 1) { tokens.clearSession() }
        coVerify(exactly = 1) { catalog.clear() }
        // M6: bỏ kho dữ liệu khách/serial và ảnh chia sẻ khi đăng xuất (cả khi phiên bị thu hồi qua endSession).
        coVerify(exactly = 1) { warranty.clear() }
        // M10: xóa bản sao tạm tệp sao kê và tệp chờ nhận khi đăng xuất.
        coVerify(exactly = 1) { statementFiles.clearAll() }
        assertTrue(checker.permissions.value.isEmpty())
    }

    @Test
    fun `sua ho so chi gui email khi doi, cat khoang trang, phone rong de xoa so`() = runTest {
        val body = slot<UpdateProfileRequestDto>()
        coEvery { api.updateProfile(capture(body)) } returns ok(userDto())
        val res = repo.updateProfile(UpdateProfileParams(fullName = "  An Nguyen ", phone = " "))
        assertTrue(res is AppResult.Success)
        assertEquals("An Nguyen", body.captured.fullName)
        assertEquals("", body.captured.phone)
        assertNull(body.captured.email)
        assertNull(body.captured.currentPassword)
    }

    @Test
    fun `doi email gui kem mat khau hien tai va chuan hoa chu thuong`() = runTest {
        val body = slot<UpdateProfileRequestDto>()
        coEvery { api.updateProfile(capture(body)) } returns ok(userDto())
        repo.updateProfile(
            UpdateProfileParams("An", "0901 234 567", email = " New@Shop.VN ", currentPassword = "Secret123")
        )
        assertEquals("0901234567", body.captured.phone)
        assertEquals("new@shop.vn", body.captured.email)
        assertEquals("Secret123", body.captured.currentPassword)
    }

    @Test
    fun `sua ho so that bai tra loi tu may chu`() = runTest {
        coEvery { api.updateProfile(any()) } throws IOException()
        assertTrue(repo.updateProfile(UpdateProfileParams("An", "")) is AppResult.Failure)
    }

    @Test
    fun `tai anh dai dien gui multipart va ghep duong dan tuong doi thanh day du`() = runTest {
        coEvery { api.uploadAvatar(any<MultipartBody.Part>()) } returns ok(userDto().copy(avatar = "/media/avatars/s1/u1/a.webp"))
        val file = File.createTempFile("avatar", ".jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val res = repo.uploadAvatar(file) as AppResult.Success
        file.delete()
        assertTrue(res.data.avatar!!.startsWith("http"))
        assertTrue(res.data.avatar!!.endsWith("/media/avatars/s1/u1/a.webp"))
    }

    @Test
    fun `duong dan anh da day du giu nguyen`() = runTest {
        coEvery { api.uploadAvatar(any<MultipartBody.Part>()) } returns ok(userDto().copy(avatar = "https://cdn.x/a.webp"))
        val file = File.createTempFile("avatar", ".jpg")
        val res = repo.uploadAvatar(file) as AppResult.Success
        file.delete()
        assertEquals("https://cdn.x/a.webp", res.data.avatar)
    }
}

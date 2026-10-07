package com.pos.tax.reconciliation.data.remote.dto

import com.pos.tax.reconciliation.data.remote.dto.auth.LoginRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.RegisterStoreRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.TokenResponseDto
import com.pos.tax.reconciliation.data.remote.dto.auth.toDomain
import com.pos.tax.reconciliation.data.remote.dto.staff.CreateUserRequestDto
import com.pos.tax.reconciliation.data.remote.dto.staff.UpdateUserRequestDto
import com.pos.tax.reconciliation.data.remote.dto.store.StoreDto
import com.pos.tax.reconciliation.data.remote.dto.store.StoreUpdateRequestDto
import com.pos.tax.reconciliation.domain.model.UserRole
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hợp đồng JSON giữa app và backend: snake_case, trường null không được gửi (PATCH giữ nguyên giá trị cũ).
 * Dùng adapter sinh bởi Moshi codegen (KSP) của chính các DTO.
 */
class ApiContractJsonTest {

    private val moshi = Moshi.Builder().build()

    private inline fun <reified T> toJson(value: T): String = moshi.adapter(T::class.java).toJson(value)
    private inline fun <reified T> fromJson(json: String): T = moshi.adapter(T::class.java).fromJson(json)!!

    @Test
    fun `dang nhap gui email password va device_id theo snake_case`() {
        val json = toJson(LoginRequestDto(email = "a@b.vn", password = "x", deviceId = "d1"))
        assertTrue(json.contains("\"email\":\"a@b.vn\""))
        assertTrue(json.contains("\"device_id\":\"d1\""))
    }

    @Test
    fun `dang ky khong gui truong tuy chon null`() {
        val json = toJson(
            RegisterStoreRequestDto(
                storeName = "An", adminName = "Chu", email = "a@b.vn", password = "Password123",
                taxCode = null, phone = null, businessType = null
            )
        )
        assertTrue(json.contains("\"store_name\":\"An\""))
        assertTrue(json.contains("\"admin_name\":\"Chu\""))
        assertFalse(json.contains("tax_code"))
        assertFalse(json.contains("phone"))
    }

    @Test
    fun `PATCH nhan vien chi chua truong duoc dat`() {
        val json = toJson(UpdateUserRequestDto(role = "MANAGER"))
        assertEquals("{\"role\":\"MANAGER\"}", json)
    }

    @Test
    fun `tao nhan vien dung ten truong may chu yeu cau`() {
        val json = toJson(
            CreateUserRequestDto(fullName = "Lan", email = "l@s.vn", username = "lan", role = "STAFF", password = "Temp12345")
        )
        for (key in listOf("full_name", "email", "username", "role", "password")) {
            assertTrue(key, json.contains("\"$key\""))
        }
    }

    @Test
    fun `PATCH cua hang chi gui truong duoc dat va dung snake_case`() {
        val json = toJson(StoreUpdateRequestDto(taxFilingPeriod = "MONTH"))
        assertEquals("{\"tax_filing_period\":\"MONTH\"}", json)
    }

    @Test
    fun `doc phan hoi dang nhap cua backend roi anh xa sang domain`() {
        val body = """
            {"access_token":"tok","token_type":"bearer","expires_at":"2026-10-08T00:00:00Z",
             "must_change_password":true,
             "user":{"id":"u1","store_id":"s1","full_name":"NV","username":"nv","email":"nv@s.vn",
                     "role":"MANAGER","status":"ACTIVE","must_change_password":false,
                     "permissions":["sale.create","cashbook.write"],"unknown_field":123}}
        """.trimIndent()
        val session = fromJson<TokenResponseDto>(body).toDomain()
        assertEquals("tok", session.accessToken)
        assertEquals(UserRole.MANAGER, session.user.role)
        assertTrue(session.user.mustChangePassword) // lấy từ cờ ở cấp token
        assertEquals(setOf("sale.create", "cashbook.write"), session.user.permissions)
    }

    @Test
    fun `vai tro la gia tri la thi mac dinh STAFF`() {
        assertEquals(UserRole.STAFF, UserRole.fromString("SUPERHERO"))
        assertEquals(UserRole.ADMIN, UserRole.fromString("admin"))
        assertEquals(UserRole.STAFF, UserRole.fromString(null))
    }

    @Test
    fun `doc thong tin cua hang co gia tri mac dinh khi may chu bo truong`() {
        val s = fromJson<StoreDto>("""{"id":"s1","name":"An"}""")
        assertEquals("QUARTER", s.taxFilingPeriod)
        assertEquals("Asia/Ho_Chi_Minh", s.timezone)
        assertEquals("ACTIVE", s.status)
        assertEquals("An", s.toDomain().name)
    }
}

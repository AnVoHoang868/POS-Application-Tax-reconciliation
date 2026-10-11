package com.pos.tax.reconciliation.data.remote.dto.auth

import com.pos.tax.reconciliation.domain.model.UserRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserMappersTest {

    @Test
    fun `UserProfileDto maps to domain UserProfile correctly`() {
        val dto = UserProfileDto(
            id = "u-01",
            storeId = "s-01",
            fullName = "Nguyen Van A",
            username = "nguyenvana",
            phoneNumber = "0901234567",
            email = "a@test.vn",
            role = "ADMIN",
            status = "ACTIVE",
            avatar = "https://img.vn/avatar.jpg",
            lastLoginAt = "2026-10-06T10:00:00Z",
            permissions = listOf("sale.create", "user.manage"),
            mustChangePassword = false
        )

        val domain = dto.toDomain()

        assertEquals("u-01", domain.id)
        assertEquals("s-01", domain.storeId)
        assertEquals("Nguyen Van A", domain.fullName)
        assertEquals(UserRole.ADMIN, domain.role)
        assertEquals("ACTIVE", domain.status)
        assertEquals(setOf("sale.create", "user.manage"), domain.permissions)
        assertFalse(domain.mustChangePassword)
    }

    @Test
    fun `TokenResponseDto maps to domain UserSession combining mustChangePassword`() {
        val userDto = UserProfileDto(
            id = "u-02",
            storeId = "s-01",
            fullName = "Staff B",
            username = "staffb",
            role = "STAFF",
            status = "ACTIVE",
            mustChangePassword = false
        )
        val tokenDto = TokenResponseDto(
            accessToken = "jwt-access-token",
            tokenType = "Bearer",
            user = userDto,
            mustChangePassword = true
        )

        val session = tokenDto.toDomain()

        assertEquals("jwt-access-token", session.accessToken)
        assertEquals("Bearer", session.tokenType)
        assertEquals("u-02", session.user.id)
        assertEquals(UserRole.STAFF, session.user.role)
        assertTrue(session.user.mustChangePassword)
    }
}

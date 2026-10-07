package com.pos.tax.reconciliation.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlobalErrorMapperTest {

    @Test
    fun `token het han hoac bi thu hoi hoac tai khoan khoa thi ket thuc phien`() {
        listOf("AUTH_TOKEN_EXPIRED", "AUTH_TOKEN_REVOKED", "AUTH_TOKEN_INVALID", "AUTH_ACCOUNT_LOCKED").forEach {
            val e = GlobalErrorMapper.map(401, it, "m", null)
            assertTrue(it, e is SessionEvent.SessionEnded)
            assertEquals(it, (e as SessionEvent.SessionEnded).code)
        }
    }

    @Test
    fun `buoc doi mat khau`() {
        assertEquals(SessionEvent.MustChangePassword, GlobalErrorMapper.map(403, "AUTH_MUST_CHANGE_PASSWORD", null, null))
    }

    @Test
    fun `thieu quyen`() {
        assertEquals(SessionEvent.PermissionDenied, GlobalErrorMapper.map(403, "PERMISSION_DENIED", null, null))
    }

    @Test
    fun `goi dich vu giu nguyen details`() {
        val d = mapOf<String, Any?>("limit" to 500.0)
        assertEquals(SessionEvent.QuotaExceeded(d), GlobalErrorMapper.map(403, "QUOTA_EXCEEDED", null, d))
        assertEquals(SessionEvent.EntitlementRequired(d), GlobalErrorMapper.map(403, "ENTITLEMENT_REQUIRED", null, d))
        assertEquals(SessionEvent.SubscriptionReadOnly, GlobalErrorMapper.map(403, "SUBSCRIPTION_READ_ONLY", null, null))
    }

    @Test
    fun `sai mat khau do man dang nhap tu xu ly`() {
        assertNull(GlobalErrorMapper.map(401, "AUTH_INVALID_CREDENTIALS", null, null))
    }

    @Test
    fun `ma khong phai 401 403 bi bo qua`() {
        assertNull(GlobalErrorMapper.map(409, "PERMISSION_DENIED", null, null))
    }
}

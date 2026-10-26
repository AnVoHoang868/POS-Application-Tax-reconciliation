package com.pos.tax.reconciliation.core.security

import com.pos.tax.reconciliation.domain.model.AppFeature
import com.pos.tax.reconciliation.domain.model.isVisibleFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionCheckerTest {

    private val staff = setOf(Permissions.SALE_CREATE, Permissions.RETURN_CREATE, Permissions.STOCK_COUNT)
    private val manager = staff + setOf(Permissions.PRODUCT_WRITE, Permissions.IMPORT_CREATE, Permissions.DEBT_PAY, Permissions.CASHBOOK_WRITE)

    @Test
    fun `chua dang nhap khong co quyen nao`() {
        val c = PermissionChecker()
        assertFalse(c.has(Permissions.SALE_CREATE))
        assertTrue(c.permissions.value.isEmpty())
    }

    @Test
    fun `update va clear`() {
        val c = PermissionChecker()
        c.update(staff)
        assertTrue(c.has(Permissions.SALE_CREATE))
        assertTrue(c.hasAny(Permissions.USER_MANAGE, Permissions.STOCK_COUNT))
        assertFalse(c.hasAll(Permissions.SALE_CREATE, Permissions.USER_MANAGE))
        c.clear()
        assertFalse(c.has(Permissions.SALE_CREATE))
    }

    @Test
    fun `STAFF chi thay ban hang va san pham`() {
        val visible = AppFeature.entries.filter { it.isVisibleFor(staff) }.toSet()
        assertEquals(
            setOf(AppFeature.MORE_MENU, AppFeature.POS, AppFeature.WARRANTY, AppFeature.PRODUCTS, AppFeature.CUSTOMERS, AppFeature.RETURNS, AppFeature.STOCK_COUNT),
            visible
        )
    }

    @Test
    fun `MANAGER khong thay bao cao doi soat thue AI nhan vien`() {
        val visible = AppFeature.entries.filter { it.isVisibleFor(manager) }.toSet()
        assertFalse(AppFeature.REPORTS in visible)
        assertFalse(AppFeature.RECONCILIATION in visible)
        assertFalse(AppFeature.TAX in visible)
        assertFalse(AppFeature.AI_ASSISTANT in visible)
        assertFalse(AppFeature.STAFF_MANAGEMENT in visible)
        assertTrue(AppFeature.IMPORTS in visible)
        assertTrue(AppFeature.ACCOUNTS_AND_CASHBOOK in visible)
    }

    @Test
    fun `STAFF duoc uy quyen nhap kho thi thay muc nhap kho`() {
        assertTrue(AppFeature.IMPORTS.isVisibleFor(staff + Permissions.IMPORT_CREATE))
    }
}

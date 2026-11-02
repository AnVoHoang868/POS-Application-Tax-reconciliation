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
        val visible = AppFeature.entries.filter { it.isVisibleFor(manager, canViewBalances = true) }.toSet()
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

    // ---- M9: thu chi và sổ quỹ ----

    @Test
    fun `STAFF duoc cap cashbook write thay thu chi nhung khong thay bao cao so quy va tai khoan`() {
        val staffWithCash = staff + Permissions.CASHBOOK_WRITE
        assertTrue(AppFeature.CASHBOOK_EXPENSES.isVisibleFor(staffWithCash, canViewBalances = false))
        assertFalse(AppFeature.CASHBOOK_REPORT.isVisibleFor(staffWithCash, canViewBalances = false))
        assertFalse(AppFeature.ACCOUNTS_AND_CASHBOOK.isVisibleFor(staffWithCash, canViewBalances = false))
    }

    @Test
    fun `STAFF khong co co cashbook write khong thay nhom thu chi du can_view_balances sai lech`() {
        assertFalse(AppFeature.CASHBOOK_EXPENSES.isVisibleFor(staff))
        assertFalse(AppFeature.CASHBOOK_REPORT.isVisibleFor(staff, canViewBalances = true))
    }

    @Test
    fun `MANAGER va ADMIN co can_view_balances thay bao cao so quy va tai khoan`() {
        val admin = manager + Permissions.ACCOUNT_MANAGE
        for (perms in listOf(manager, admin)) {
            assertTrue(AppFeature.CASHBOOK_EXPENSES.isVisibleFor(perms, canViewBalances = true))
            assertTrue(AppFeature.CASHBOOK_REPORT.isVisibleFor(perms, canViewBalances = true))
            assertTrue(AppFeature.ACCOUNTS_AND_CASHBOOK.isVisibleFor(perms, canViewBalances = true))
        }
    }

    @Test
    fun `mac dinh khong co can_view_balances thi an hang Tai khoan va So quy`() {
        assertFalse(AppFeature.ACCOUNTS_AND_CASHBOOK.isVisibleFor(manager))
    }

    @Test
    fun `can_view_balances do may chu tra va update khong ghi de khi null`() {
        val c = PermissionChecker()
        c.update(manager, canViewBalances = true)
        assertTrue(c.canViewBalances.value)
        c.update(manager) // đăng nhập chưa có thông tin số dư: giữ nguyên
        assertTrue(c.canViewBalances.value)
        c.update(manager, canViewBalances = false)
        assertFalse(c.canViewBalances.value)
    }

    @Test
    fun `bao cao so quy can ca cashbook write va can_view_balances`() {
        val c = PermissionChecker()
        c.update(setOf(Permissions.CASHBOOK_WRITE), canViewBalances = false)
        assertFalse(c.canViewCashbookReport())
        c.update(setOf(Permissions.CASHBOOK_WRITE), canViewBalances = true)
        assertTrue(c.canViewCashbookReport())
        c.update(setOf(Permissions.SALE_CREATE), canViewBalances = true)
        assertFalse(c.canViewCashbookReport())
    }

    @Test
    fun `chi ADMIN voi account manage huy duoc phieu`() {
        val c = PermissionChecker()
        c.update(manager)
        assertFalse(c.canVoidExpense())
        c.update(manager + Permissions.ACCOUNT_MANAGE)
        assertTrue(c.canVoidExpense())
    }

    @Test
    fun `chi doc theo thue bao va clear dat lai moi co`() {
        val c = PermissionChecker()
        c.update(manager, canViewBalances = true, subscriptionReadOnly = true)
        assertTrue(c.subscriptionReadOnly.value)
        c.setSubscriptionReadOnly(false)
        assertFalse(c.subscriptionReadOnly.value)
        c.setSubscriptionReadOnly(true)
        c.clear()
        assertFalse(c.subscriptionReadOnly.value)
        assertFalse(c.canViewBalances.value)
    }
}

class PermissionCheckerLoadedTest {
    @org.junit.Test
    fun `loaded false khi moi khoi dong, true sau update, false sau clear`() {
        val c = PermissionChecker()
        org.junit.Assert.assertFalse(c.loaded.value)
        c.update(listOf(Permissions.SALE_CREATE))
        org.junit.Assert.assertTrue(c.loaded.value)
        c.clear()
        org.junit.Assert.assertFalse(c.loaded.value)
    }
}

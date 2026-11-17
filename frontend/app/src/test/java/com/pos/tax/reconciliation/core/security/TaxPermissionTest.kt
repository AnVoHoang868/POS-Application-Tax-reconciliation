package com.pos.tax.reconciliation.core.security

import com.pos.tax.reconciliation.domain.model.AppFeature
import com.pos.tax.reconciliation.domain.model.isVisibleFor
import com.pos.tax.reconciliation.domain.model.canSee
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** M11: hai cờ thuế (ADR 7.1). Xem cần tax.view hoặc tax.manage; ghi chỉ tax.manage; hàng menu theo cờ, không theo vai trò. */
class TaxPermissionTest {

    private fun checker(vararg flags: String) = PermissionChecker().apply { update(flags.toList()) }

    @Test
    fun `tax view xem duoc nhung khong ghi duoc`() {
        val c = checker(Permissions.TAX_VIEW)
        assertTrue(c.canViewTax())
        assertFalse(c.canManageTax())
    }

    @Test
    fun `tax manage xem va ghi duoc ke ca khong co tax view`() {
        val c = checker(Permissions.TAX_MANAGE)
        assertTrue(c.canViewTax())
        assertTrue(c.canManageTax())
    }

    @Test
    fun `khong co co thue thi khong xem khong ghi`() {
        val c = checker(Permissions.SALE_CREATE, Permissions.REPORT_VIEW)
        assertFalse(c.canViewTax())
        assertFalse(c.canManageTax())
    }

    @Test
    fun `hang Ke khai thue hien voi tax view hoac tax manage, an voi nguoi khac`() {
        assertTrue(AppFeature.TAX.isVisibleFor(setOf(Permissions.TAX_VIEW)))
        assertTrue(AppFeature.TAX.isVisibleFor(setOf(Permissions.TAX_MANAGE)))
        assertFalse(AppFeature.TAX.isVisibleFor(setOf(Permissions.SALE_CREATE, Permissions.REPORT_VIEW)))
        assertFalse(AppFeature.TAX.isVisibleFor(emptySet()))
        assertTrue(checker(Permissions.TAX_VIEW).canSee(AppFeature.TAX))
        assertFalse(checker(Permissions.SALE_CREATE).canSee(AppFeature.TAX))
    }
}

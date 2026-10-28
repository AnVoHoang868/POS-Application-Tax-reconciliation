package com.pos.tax.reconciliation.domain

import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.AppFeature
import com.pos.tax.reconciliation.domain.model.isVisibleFor
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sổ nợ nhà cung cấp chỉ hiện với người có cờ debt.pay (không dựa vào tên vai trò). */
class AppFeatureVisibilityTest {

    @Test
    fun `co debt pay thi thay so no ncc`() {
        assertTrue(AppFeature.SUPPLIER_DEBTS.isVisibleFor(setOf(Permissions.DEBT_PAY)))
    }

    @Test
    fun `thieu debt pay thi khong thay so no ncc`() {
        assertFalse(AppFeature.SUPPLIER_DEBTS.isVisibleFor(emptySet()))
        assertFalse(AppFeature.SUPPLIER_DEBTS.isVisibleFor(setOf("sale.create", "import.create", Permissions.DISCOUNT_MANUAL)))
    }
}

package com.pos.tax.reconciliation

import com.pos.tax.reconciliation.domain.model.AppFeature
import com.pos.tax.reconciliation.domain.model.RoleAccessPolicy
import com.pos.tax.reconciliation.domain.model.UserRole
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoleAccessPolicyTest {

    @Test
    fun `staff role should only see POS, Warranty, and Products`() {
        assertTrue(RoleAccessPolicy.isFeatureVisible(AppFeature.POS, UserRole.STAFF))
        assertTrue(RoleAccessPolicy.isFeatureVisible(AppFeature.WARRANTY, UserRole.STAFF))
        assertTrue(RoleAccessPolicy.isFeatureVisible(AppFeature.PRODUCTS, UserRole.STAFF))

        assertFalse(RoleAccessPolicy.isFeatureVisible(AppFeature.RECONCILIATION, UserRole.STAFF))
        assertFalse(RoleAccessPolicy.isFeatureVisible(AppFeature.REPORTS, UserRole.STAFF))
        assertFalse(RoleAccessPolicy.isFeatureVisible(AppFeature.TAX, UserRole.STAFF))
        assertFalse(RoleAccessPolicy.isFeatureVisible(AppFeature.STAFF_MANAGEMENT, UserRole.STAFF))
        assertFalse(RoleAccessPolicy.isFeatureVisible(AppFeature.SUPPLIER_DEBTS, UserRole.STAFF))
        assertFalse(RoleAccessPolicy.isFeatureVisible(AppFeature.AI_ASSISTANT, UserRole.STAFF))
        assertFalse(RoleAccessPolicy.isFeatureVisible(AppFeature.ACCOUNTS_AND_CASHBOOK, UserRole.STAFF))
    }

    @Test
    fun `manager role should have access to accounts and cashbook`() {
        assertTrue(RoleAccessPolicy.isFeatureVisible(AppFeature.ACCOUNTS_AND_CASHBOOK, UserRole.MANAGER))
    }

    @Test
    fun `admin role should have access to all features`() {
        AppFeature.entries.forEach { feature ->
            assertTrue(RoleAccessPolicy.isFeatureVisible(feature, UserRole.ADMIN))
        }
    }
}

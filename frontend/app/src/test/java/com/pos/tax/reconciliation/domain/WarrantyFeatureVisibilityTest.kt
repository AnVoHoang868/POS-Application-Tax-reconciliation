package com.pos.tax.reconciliation.domain

import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.AppFeature
import com.pos.tax.reconciliation.domain.model.isVisibleFor
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** M6: hàng "Tra cứu bảo hành" hiện với mọi người có sale.create (kể cả STAFF), ẩn khi thiếu cờ. */
class WarrantyFeatureVisibilityTest {
    @Test
    fun `hien voi sale create, an khi thieu`() {
        assertTrue(AppFeature.WARRANTY.isVisibleFor(setOf(Permissions.SALE_CREATE)))
        assertFalse(AppFeature.WARRANTY.isVisibleFor(setOf(Permissions.REPORT_VIEW)))
        assertFalse(AppFeature.WARRANTY.isVisibleFor(emptySet()))
    }

    @Test
    fun `hang bao hanh khong can xem so du`() {
        assertTrue(AppFeature.WARRANTY.isVisibleFor(setOf(Permissions.SALE_CREATE), canViewBalances = false))
    }
}

package com.pos.tax.reconciliation.ui.feature.dashboard

import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.navigation.ScreenDestination
import org.junit.Assert.assertEquals
import org.junit.Test

class DashboardHeaderKindTest {
    @Test
    fun `only the More tab keeps the greeting header`() {
        assertEquals(DashboardHeaderKind.Greeting, dashboardHeaderKind(ScreenDestination.MoreMenu.route))
    }

    @Test
    fun `every other tab shows its own title`() {
        assertEquals(DashboardHeaderKind.Tab(R.string.nav_overview), dashboardHeaderKind(ScreenDestination.Overview.route))
        assertEquals(DashboardHeaderKind.Tab(R.string.nav_pos), dashboardHeaderKind(ScreenDestination.Pos.route))
        assertEquals(DashboardHeaderKind.Tab(R.string.nav_reconciliation), dashboardHeaderKind(ScreenDestination.Reconciliation.route))
    }

    @Test
    fun `an unknown or empty route falls back to the Overview title like the tab switch does`() {
        assertEquals(DashboardHeaderKind.Tab(R.string.nav_overview), dashboardHeaderKind(""))
    }
}

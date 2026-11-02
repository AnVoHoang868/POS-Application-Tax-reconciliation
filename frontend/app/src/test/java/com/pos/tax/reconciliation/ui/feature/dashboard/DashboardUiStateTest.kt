package com.pos.tax.reconciliation.ui.feature.dashboard

import com.pos.tax.reconciliation.ui.navigation.ScreenDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Màn con mở từ menu Thêm: tab "xem thêm" vẫn sáng và Back quay về menu Thêm. */
class DashboardUiStateTest {

    private fun state(route: String) = DashboardUiState(selectedRoute = route)

    @Test
    fun `so no ncc la route rieng nen khong thuoc man con cua menu them`() {
        // Sổ nợ NCC là một route riêng trong NavGraph, không hiển thị trong khung Dashboard.
        val s = state(ScreenDestination.SupplierDebts.route)
        assertFalse(s.isMoreSubScreen)
        assertEquals(ScreenDestination.SupplierDebts.route, s.bottomBarSelectedRoute)
    }

    @Test
    fun `tro ly ai la man con cua menu them, bao hanh da tach route rieng (M6)`() {
        assertFalse(state(ScreenDestination.Warranty.route).isMoreSubScreen)
        listOf(ScreenDestination.AiChat.route).forEach {
            assertTrue(it, state(it).isMoreSubScreen)
            assertEquals(ScreenDestination.MoreMenu.route, state(it).bottomBarSelectedRoute)
        }
    }

    @Test
    fun `cac tab chinh giu nguyen khi chon`() {
        listOf(
            ScreenDestination.Overview.route, ScreenDestination.Pos.route,
            ScreenDestination.Reconciliation.route, ScreenDestination.Reports.route,
            ScreenDestination.MoreMenu.route
        ).forEach {
            assertFalse(it, state(it).isMoreSubScreen)
            assertEquals(it, state(it).bottomBarSelectedRoute)
        }
    }
}

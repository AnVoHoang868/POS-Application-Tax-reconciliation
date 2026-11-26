package com.pos.tax.reconciliation.ui.navigation

import com.pos.tax.reconciliation.domain.model.reports.ReportRange
import com.pos.tax.reconciliation.ui.feature.reports.ARG_FROM
import com.pos.tax.reconciliation.ui.feature.reports.ARG_PRODUCT_ID
import com.pos.tax.reconciliation.ui.feature.reports.ARG_PRODUCT_NAME
import com.pos.tax.reconciliation.ui.feature.reports.ARG_TO
import com.pos.tax.reconciliation.ui.feature.reports.ReportCard
import com.pos.tax.reconciliation.ui.feature.reports.TEST_LAST_MONTH
import com.pos.tax.reconciliation.ui.feature.pos.invoices.detail.ARG_INVOICE_ID
import com.pos.tax.reconciliation.ui.feature.pos.invoices.detail.ARG_READ_ONLY
import android.net.Uri
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.net.URLEncoder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The routes of the report screens: the period travels as `from`/`to`, and the placeholders match the argument names. */
class ReportRoutesTest {

    private val range: ReportRange = TEST_LAST_MONTH

    // android.net.Uri is not available in plain unit tests: stand in with the same percent-encoding.
    @Before
    fun encodeLikeAndroid() {
        mockkStatic(Uri::class)
        every { Uri.encode(any()) } answers { URLEncoder.encode(firstArg<String>(), "UTF-8").replace("+", "%20") }
    }

    @After
    fun restoreUri() = unmockkStatic(Uri::class)

    @Test
    fun `each card opens its own screen with the period in the query`() {
        val query = "from=2026-10-01&to=2026-10-31"
        assertEquals("report_revenue?$query", reportRoute(ReportCard.Revenue, range))
        assertEquals("report_profit_loss?$query", reportRoute(ReportCard.ProfitLoss, range))
        assertEquals("report_cashflow?$query", reportRoute(ReportCard.Cashflow, range))
        assertEquals("report_products?$query", reportRoute(ReportCard.Products, range))
    }

    @Test
    fun `the stock card has no period`() {
        assertEquals("report_inventory", reportRoute(ReportCard.Inventory, range))
    }

    @Test
    fun `the product drill-down carries the product, its name and the period`() {
        val route = ScreenDestination.ReportProductInvoices.createRoute("p 1", "Sữa & bánh", range)
        assertTrue(route.startsWith("report_product_invoices/p%201?productName=S"))
        assertTrue(route.endsWith("&from=2026-10-01&to=2026-10-31"))
        assertTrue("&" !in route.substringAfter("productName=").substringBefore("&from"))
    }

    @Test
    fun `route templates use the argument names the screens read`() {
        listOf(
            ScreenDestination.ReportRevenue, ScreenDestination.ReportProfitLoss,
            ScreenDestination.ReportCashflow, ScreenDestination.ReportProducts
        ).forEach {
            assertTrue(it.route, "$ARG_FROM={$ARG_FROM}" in it.route && "$ARG_TO={$ARG_TO}" in it.route)
        }
        val drill = ScreenDestination.ReportProductInvoices.route
        assertTrue("{$ARG_PRODUCT_ID}" in drill && "$ARG_PRODUCT_NAME={$ARG_PRODUCT_NAME}" in drill)
    }

    @Test
    fun `the invoice detail is read only only when asked`() {
        assertEquals("pos_invoices/i1", ScreenDestination.PosInvoiceDetail.createRoute("i1"))
        assertEquals("pos_invoices/i1?readOnly=true", ScreenDestination.PosInvoiceDetail.createRoute("i1", readOnly = true))
        assertTrue("{$ARG_INVOICE_ID}" in ScreenDestination.PosInvoiceDetail.route)
        assertTrue("$ARG_READ_ONLY={$ARG_READ_ONLY}" in ScreenDestination.PosInvoiceDetail.route)
    }
}

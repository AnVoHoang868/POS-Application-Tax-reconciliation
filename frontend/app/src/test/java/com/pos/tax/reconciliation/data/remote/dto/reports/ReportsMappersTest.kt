package com.pos.tax.reconciliation.data.remote.dto.reports

import com.pos.tax.reconciliation.domain.model.reports.RevenueGroupBy
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Report DTOs parsed with Moshi like Retrofit does: `from`/`to` keys, quantity strings, null profit, negative net. */
class ReportsMappersTest {

    private val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    private inline fun <reified T> parse(json: String): T = moshi.adapter(T::class.java).fromJson(json)!!

    @Test
    fun `revenue keeps the from and to keys, maps group_by and a negative net`() {
        val dto = parse<RevenueReportDto>(
            """{"from":"2026-03-10","to":"2026-03-12","group_by":"week","total_revenue":0,"total_orders":0,
            "total_refund_amount":500000,"total_net_revenue":-500000,
            "points":[{"bucket_start":"2026-03-09","bucket_end":"2026-03-12","label":"Tuần từ 09/03/2026","revenue":0,
            "order_count":0,"refund_amount":500000,"net_revenue":-500000}]}"""
        )
        val report = dto.toDomain()
        assertEquals("2026-03-10", report.from)
        assertEquals("2026-03-12", report.to)
        assertEquals(RevenueGroupBy.WEEK, report.groupBy)
        assertEquals(-500_000L, report.totalNetRevenue)
        assertEquals(-500_000L, report.points.single().netRevenue)
        assertEquals("Tuần từ 09/03/2026", report.points.single().label)
    }

    @Test
    fun `an unknown group_by falls back to day and money keeps ten to the thirteen exactly`() {
        val report = parse<RevenueReportDto>("""{"group_by":"year","total_revenue":10000000000000}""").toDomain()
        assertEquals(RevenueGroupBy.DAY, report.groupBy)
        assertEquals(10_000_000_000_000L, report.totalRevenue)
        assertEquals(emptyList<Any>(), report.points)
    }

    @Test
    fun `top products parse quantity as BigDecimal and keep a null profit null`() {
        val items = parse<TopProductsDto>(
            """{"items":[{"product_id":"p1","name":"Hàng A","sku":"SKU-A","quantity":"3.000","revenue":300000,"profit":270000},
            {"product_id":"p2","name":"Hàng B","sku":null,"quantity":"12.500","revenue":100000,"profit":null}]}"""
        ).items.map { it.toDomain() }
        assertEquals(0, BigDecimal("3").compareTo(items[0].quantity))
        assertEquals(270_000L, items[0].profit)
        assertEquals(0, BigDecimal("12.5").compareTo(items[1].quantity))
        assertNull(items[1].profit)
        assertNull(items[1].sku)
    }

    @Test
    fun `an unreadable quantity becomes zero instead of crashing`() {
        val item = parse<TopProductDto>("""{"product_id":"p","name":"A","quantity":"abc","revenue":1}""").toDomain()
        assertEquals(BigDecimal.ZERO, item.quantity)
    }

    @Test
    fun `profit and loss maps every line`() {
        val pl = parse<ProfitLossDto>(
            """{"from":"2026-03-10","to":"2026-03-20","sales_amount":3500000,"refund_amount":500000,"net_revenue":3000000,
            "cost_of_goods":1800000,"gross_profit":1200000,"operating_expense":100,"payment_fees":20,"shrinkage":30,"net_profit":1049850}"""
        ).toDomain()
        assertEquals(3_500_000L, pl.salesAmount)
        assertEquals(3_000_000L, pl.netRevenue)
        assertEquals(1_800_000L, pl.costOfGoods)
        assertEquals(1_200_000L, pl.grossProfit)
        assertEquals(100L, pl.operatingExpense)
        assertEquals(20L, pl.paymentFees)
        assertEquals(30L, pl.shrinkage)
        assertEquals(1_049_850L, pl.netProfit)
    }

    @Test
    fun `cashflow maps totals and every day`() {
        val report = parse<CashflowDto>(
            """{"from":"2026-05-04","to":"2026-05-05","total_received":500000,"total_cash":300000,"total_transfer":200000,
            "total_fees":5000,"total_refunded":0,"net":495000,
            "by_day":[{"date":"2026-05-04","cash":300000,"transfer":0,"fees":0,"refunded":0,"net":300000},
            {"date":"2026-05-05","cash":0,"transfer":200000,"fees":5000,"refunded":0,"net":195000}]}"""
        ).toDomain()
        assertEquals(500_000L, report.totalReceived)
        assertEquals(495_000L, report.net)
        assertEquals(listOf("2026-05-04", "2026-05-05"), report.byDay.map { it.date })
        assertEquals(5_000L, report.byDay[1].fees)
    }

    @Test
    fun `inventory page keeps totals, quantity strings and the cursor`() {
        val page = parse<InventoryValuationDto>(
            """{"total_value":280000,"total_quantity":"8.000","product_count":3,
            "items":[{"product_id":"p1","name":"Hàng A","sku":"SKU-A","quantity":"2.000","average_cost":100000,"value":200000}],
            "next_cursor":"eyJvIjoyfQ=="}"""
        ).toDomain()
        assertEquals(280_000L, page.totalValue)
        assertEquals(0, BigDecimal("8").compareTo(page.totalQuantity))
        assertEquals(3, page.productCount)
        assertEquals(200_000L, page.items.single().value)
        assertEquals("eyJvIjoyfQ==", page.nextCursor)
    }

    @Test
    fun `the last inventory page has no cursor`() {
        assertNull(parse<InventoryValuationDto>("""{"total_value":0,"total_quantity":"0.000","product_count":0,"items":[],"next_cursor":null}""").toDomain().nextCursor)
    }
}

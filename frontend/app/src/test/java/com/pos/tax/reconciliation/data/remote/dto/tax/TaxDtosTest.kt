package com.pos.tax.reconciliation.data.remote.dto.tax

import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.DeclarationStatus
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceStatus
import com.pos.tax.reconciliation.domain.model.tax.MethodSource
import com.pos.tax.reconciliation.domain.model.tax.PitMethod
import com.pos.tax.reconciliation.domain.model.tax.RevenueGroup
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import com.pos.tax.reconciliation.domain.model.tax.WarningSeverity
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ánh xạ DTO sang domain, đọc bằng Moshi như Retrofit (chuỗi Decimal, trường lạ, trường tùy chọn). */
class TaxDtosTest {

    private val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()

    private val summaryJson = """
        {"tax_year":2026,"as_of_date":"2026-10-28","through_quarter":3,"rule_set_code":"VN-2026","engine_version":"1",
         "revenue_cumulative":1500000000,"exempt_threshold":1000000000,"pct_method_max":3000000000,
         "exempt_ratio":"1.5000","pct_max_ratio":"0.5000","revenue_group":"ABOVE_EXEMPT","pit_method":"PROFIT_BASED",
         "profile_exists":true,
         "current_quarter":{"quarter":3,"computed":true,"partial":true,"revenue_cum":1500000000,"revenue_period":500000000,
            "vat_cum":null,"vat_period":null,"pit_before_reduction_cum":null,"pit_cum":null,"pit_period":-1200},
         "quarters":[{"quarter":1,"computed":false,"partial":false,"revenue_cum":0,"revenue_period":0,"vat_cum":null,
            "vat_period":null,"pit_before_reduction_cum":null,"pit_cum":null,"pit_period":null}],
         "einvoice_status":"REQUIRED_PENDING_REGISTRATION","einvoice_deadline":"2026-12-31","blocked":true,
         "warnings":[{"code":"NEAR_PCT_MAX","severity":"BLOCKING","quarter":3,"params":{"a":"b"}},
                     {"code":"X","severity":"UNKNOWN","quarter":null,"params":{}}],
         "unsupported_products":[{"product_id":"p1","name":"Hàng A","industry_code":"OTHER"}]}
    """.trimIndent()

    @Test
    fun `tong quan doc ty le dang chuoi va giu null la chua tinh`() {
        val s = moshi.adapter(TaxSummaryDto::class.java).fromJson(summaryJson)!!.toDomain()
        assertEquals(BigDecimal("1.5000"), s.exemptRatio)
        assertEquals(1_500_000_000L, s.revenueCumulative)
        assertEquals(RevenueGroup.ABOVE_EXEMPT, s.revenueGroup)
        assertEquals(PitMethod.PROFIT_BASED, s.pitMethod)
        assertEquals(EinvoiceStatus.REQUIRED_PENDING_REGISTRATION, s.einvoiceStatus)
        assertEquals(VnDate(2026, 12, 31), s.einvoiceDeadline)
        assertTrue(s.blocked)
        assertNull(s.currentQuarter.vatPeriod)
        assertEquals(-1200L, s.currentQuarter.pitPeriod)
        assertTrue(s.currentQuarter.partial)
        assertEquals(false, s.quarters.single().computed)
        assertEquals(WarningSeverity.BLOCKING, s.warnings[0].severity)
        assertEquals(mapOf("a" to "b"), s.warnings[0].params)
        assertEquals(WarningSeverity.INFO, s.warnings[1].severity)
        assertEquals("Hàng A", s.unsupportedProducts.single().name)
    }

    @Test
    fun `ho so doc cac truong tuy chon va ma la co gia tri an toan`() {
        val json = """{"tax_year":2026,"exists":false,"pit_method":"WHATEVER","method_locked_until_year":null,
            "method_source":"FORCED_OVER_3B","prior_year_revenue":null,"prior_year_revenue_effective":3500000000,
            "prior_year_revenue_source":"DATA","business_start_date":"2019-05-06","location_code":null,
            "provisional_mode":"NONE","vat_reduction_enabled":true,"pit_reduction_enabled":false,
            "einvoice_status":"REGISTERED","einvoice_deadline":null,"warnings":[]}"""
        val p = moshi.adapter(TaxProfileDto::class.java).fromJson(json)!!.toDomain()
        assertEquals(false, p.exists)
        assertEquals(PitMethod.UNKNOWN, p.pitMethod)
        assertEquals(MethodSource.FORCED_OVER_3B, p.methodSource)
        assertEquals(3_500_000_000L, p.priorYearRevenueEffective)
        assertEquals(VnDate(2019, 5, 6), p.businessStartDate)
        assertEquals(true, p.vatReductionEnabled)
    }

    @Test
    fun `to khai bo qua truong la, id va status null la xem thu, co qua han hoac is_latest tuy chon`() {
        val preview = """{"id":null,"tax_year":2026,"period_type":"QUARTER","period_no":3,"form_code":"01/CNKD",
            "amendment_no":null,"status":null,"due_date":"2026-10-30","revenue_total":10,"vat_payable":1,
            "pit_payable":2,"pit_reduction_amount":0,"result":{"quarters":[]},"lines":[],"period_ended":false}"""
        val d = moshi.adapter(DeclarationItemDto::class.java).fromJson(preview)!!.toDomain()
        assertNull(d.id)
        assertNull(d.status)
        assertEquals(TaxPeriodType.QUARTER, d.periodType)
        assertEquals(VnDate(2026, 10, 30), d.dueDate)
        assertNull(d.serverOverdue)
        assertNull(d.isLatest)

        val withFlags = """{"id":"x","tax_year":2026,"period_type":"ANNUAL_SETTLEMENT","status":"SUBMITTED",
            "is_overdue":false,"is_latest":true,"pit_overpaid":300}"""
        val e = moshi.adapter(DeclarationItemDto::class.java).fromJson(withFlags)!!.toDomain()
        assertEquals(DeclarationStatus.SUBMITTED, e.status)
        assertEquals(false, e.serverOverdue)
        assertEquals(true, e.isLatest)
        assertEquals(300L, e.pitOverpaid)
    }

    @Test
    fun `yeu cau luu ho so dung ten truong snake_case`() {
        val json = moshi.adapter(TaxProfileUpdateRequestDto::class.java).toJson(
            TaxProfileUpdateRequestDto("PROFIT_BASED", 5, "2020-01-02", "HN-01", "NONE", false, true)
        )
        assertTrue(json.contains("\"pit_method\":\"PROFIT_BASED\""))
        assertTrue(json.contains("\"prior_year_revenue\":5"))
        assertTrue(json.contains("\"vat_reduction_enabled\":false"))
    }

    @Test
    fun `chi tiet quyet toan doc ket qua, ty le thue suat dang chuoi, tong khong co l15`() {
        val json = """{"id":"x","tax_year":2026,"period_type":"ANNUAL_SETTLEMENT","period_no":0,"form_code":"02/CNKD-TNCN-QTT",
            "amendment_no":0,"status":"DRAFT","due_date":"2027-03-31","inputs_hash":"h","revenue_total":1200,"vat_payable":0,
            "pit_payable":0,"pit_reduction_amount":54,"pit_method":"PROFIT_BASED","through_quarter":4,
            "manual_inputs":{"pit_provisional_paid":null,"disaster_reduction":0},"blocked":true,
            "warnings":[{"code":"PROVISIONAL_PAID_REQUIRED","severity":"BLOCKING","quarter":4,"params":{}}],
            "result":{"quarters":[{"quarter":4,"computed":true,"revenue_cum":1200,"revenue_period":1200,"vat_cum":12,
              "lines":[{"industry_code":"DISTRIBUTION","is_vat_reduced_20":false,"revenue_cum":1200,"vat_cum":12,"pit_cum":0}]}],
              "settlement":{"l09":1200,"l10":0,"l10_groups":{"A":0,"DD":5},"l11":1200,"l12":"0.150000","l13":180,"l13a":54,
                "l14":0,"l15":null,"l16":0,"l17":null,"l18":null,"l19":null,"l20":null}},
            "lines":[],"source_changed":null,"period_ended":null}"""
        val d = moshi.adapter(TaxDeclarationDto::class.java).fromJson(json)!!.toDomain()
        assertEquals("x", d.id)
        assertTrue(d.blocked)
        assertTrue(d.hasProvisionalPaidRequired)
        assertEquals(BigDecimal("0.150000"), d.settlement?.l12)
        assertNull(d.settlement?.l15)
        assertEquals(5L, d.settlement?.l10Groups?.get("DD"))
        assertEquals("DISTRIBUTION", d.currentQuarter?.lines?.single()?.industryCode)
        assertEquals(PitMethod.PROFIT_BASED, d.pitMethod)
        assertNull(d.manualInputs.pitProvisionalPaid)
    }

    @Test
    fun `yeu cau tao ban nhap chi gui manual_inputs khi co, truong null bi bo`() {
        val adapter = moshi.adapter(DeclarationRequestDto::class.java)
        assertTrue(!adapter.toJson(DeclarationRequestDto(2026, "QUARTER", 1)).contains("manual_inputs"))
        val withManual = adapter.toJson(DeclarationRequestDto(2026, "ANNUAL_SETTLEMENT", 0, ManualInputsDto(10, 2)))
        assertTrue(withManual.contains("\"pit_provisional_paid\":10"))
        assertTrue(withManual.contains("\"disaster_reduction\":2"))
    }
}

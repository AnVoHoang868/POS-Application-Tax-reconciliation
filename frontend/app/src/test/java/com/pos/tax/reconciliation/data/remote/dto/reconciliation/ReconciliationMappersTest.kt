package com.pos.tax.reconciliation.data.remote.dto.reconciliation

import com.pos.tax.reconciliation.domain.model.reconciliation.ColumnMapping
import com.pos.tax.reconciliation.domain.model.reconciliation.NonRevenueReason
import com.pos.tax.reconciliation.domain.model.reconciliation.ProcessingStatus
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolutionAction
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolveParams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** DTO to domain mapping of M10, including codes the app does not know. */
class ReconciliationMappersTest {

    @Test
    fun `dashboard maps counts, drops unknown results and finds mismatched accounts`() {
        val dto = ReconDashboardDto(
            counts = listOf(
                ResultCountDto("MATCHED", "RESOLVED", 5, 1_000),
                ResultCountDto("MANUAL_CONFIRMED", "RESOLVED", 1, 200),
                ResultCountDto("UNDERPAID", "UNHANDLED", 2, 300),
                ResultCountDto("FROM_THE_FUTURE", "UNHANDLED", 9, 9)
            ),
            pendingCount = 2, pendingAmount = 300, unverifiedPaymentCount = 4,
            accounts = listOf(
                AccountBalanceCheckDto("a1", "VCB", 1_000, 1_000, null, 0, null),
                AccountBalanceCheckDto("a2", "ACB", 1_000, 1_500, "2026-11-20T00:00:00Z", 500, null),
                AccountBalanceCheckDto("a3", "TCB", 1_000, null, null, null, null)
            )
        )
        val d = dto.toDomain()
        assertEquals(3, d.counts.size)
        assertEquals(6, d.countOf(ReconResult.MATCHED, ReconResult.MANUAL_CONFIRMED))
        assertEquals(2, d.countOf(ReconResult.UNDERPAID))
        assertEquals(0, d.countOf(ReconResult.OVERPAID))
        assertEquals(listOf("a2"), d.mismatchedAccounts.map { it.accountId })
        assertEquals(4, d.unverifiedPaymentCount)
    }

    @Test
    fun `bank transaction keeps money as Long and maps the reconciliation`() {
        val dto = BankTransactionDto(
            id = "t1", accountId = "a1", transactionTime = "2026-11-20T02:00:00Z", amount = 1_500_000, description = "CK",
            reconciliation = ReconciliationDto(
                id = "r1", result = "OVERPAID", processingStatus = "RESOLVED", expectedAmount = 1_000_000, actualAmount = 1_500_000,
                differenceAmount = 500_000, resolutionAction = "REFUND_CUSTOMER", nonRevenueReason = "LOAN", resolutionNote = "ghi chu"
            )
        )
        val t = dto.toDomain()
        assertEquals(1_500_000L, t.amount)
        val r = t.reconciliation!!
        assertEquals(ReconResult.OVERPAID, r.result)
        assertEquals(ProcessingStatus.RESOLVED, r.status)
        assertEquals(ResolutionAction.REFUND_CUSTOMER, r.resolutionAction)
        assertEquals(NonRevenueReason.LOAN, r.nonRevenueReason)
        assertEquals(500_000L, r.differenceAmount)
    }

    @Test
    fun `money out line has no reconciliation and unknown result is null`() {
        assertNull(BankTransactionDto(id = "t2").toDomain().reconciliation)
        val r = ReconciliationDto(id = "r", result = "NEW_RESULT", processingStatus = "UNHANDLED").toDomain()
        assertNull(r.result)
        assertEquals(ProcessingStatus.UNHANDLED, r.status)
    }

    @Test
    fun `detail keeps only the allowed actions the app knows`() {
        val dto = ReconDetailDto(
            id = "t1", amount = 10,
            payment = PaymentBriefDto(id = "p1", invoiceCode = "HD1", paymentAmount = 10),
            suggestions = listOf(PaymentBriefDto(id = "p2", invoiceCode = "HD2", paymentAmount = 10)),
            allowedActions = listOf("MATCH_TO_PAYMENT", "SOMETHING_NEW", "CLASSIFY_NON_REVENUE")
        )
        val d = dto.toDomain()
        assertEquals(listOf(ResolutionAction.MATCH_TO_PAYMENT, ResolutionAction.CLASSIFY_NON_REVENUE), d.allowedActions)
        assertEquals("HD1", d.payment?.invoiceCode)
        assertEquals(listOf("p2"), d.suggestions.map { it.id })
        assertEquals("t1", d.transaction.id)
    }

    @Test
    fun `unverified page maps totals`() {
        val page = UnverifiedPageDto(
            items = listOf(UnverifiedPaymentDto(paymentId = "p1", invoiceCode = "HD1", accountName = "VCB", paymentAmount = 300_000, hoursWaiting = 30)),
            nextCursor = "c", total = 7, totalAmount = 2_100_000
        ).toDomain()
        assertEquals("p1", page.items.single().paymentId)
        assertEquals(7L, page.total)
        assertEquals(2_100_000L, page.totalAmount)
        assertEquals("c", page.nextCursor)
    }

    @Test
    fun `resolve request carries only what the action needs`() {
        val dto = ResolveParams(ResolutionAction.CLASSIFY_NON_REVENUE, "ghi chu", nonRevenueReason = NonRevenueReason.OWNER_CAPITAL).toDto()
        assertEquals("CLASSIFY_NON_REVENUE", dto.action)
        assertEquals("OWNER_CAPITAL", dto.nonRevenueReason)
        assertNull(dto.paymentId)
        assertNull(dto.categoryId)
    }

    @Test
    fun `column mapping round trips between dto and domain`() {
        val m = ColumnMapping(2, 0, 3, credit = 4, debit = 5, amount = null, balance = 6, reference = 1)
        assertEquals(m, m.toDto().toDomain())
    }

    @Test
    fun `import summary maps counts, invalid rows and the nested mapping`() {
        val dto = ImportSummaryDto(
            importBatchId = "b1", dryRun = true, accountId = "a1",
            mapping = ColumnMappingDto(1, 0, 1, credit = 2),
            totalRows = 10, creditRows = 8, debitRows = 2, newRows = 6, duplicateRows = 3, invalidCount = 1,
            invalidRows = listOf(InvalidRowDto(7, "bad date")),
            results = MatchCountsDto(matched = 2, underpaid = 1, unmatched = 3), statementEndBalance = 5_000_000
        )
        val s = dto.toDomain()
        assertTrue(s.dryRun)
        assertEquals(6, s.newRows)
        assertEquals(3, s.duplicateRows)
        assertEquals(7, s.invalidRows.single().row)
        assertEquals(6, s.results.total)
        assertEquals(5_000_000L, s.statementEndBalance)
        assertEquals(2, s.mapping.credit)
    }
}

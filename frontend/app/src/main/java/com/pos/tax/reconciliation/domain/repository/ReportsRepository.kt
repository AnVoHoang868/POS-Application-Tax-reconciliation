package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.reports.CashflowReport
import com.pos.tax.reconciliation.domain.model.reports.InventoryFilter
import com.pos.tax.reconciliation.domain.model.reports.InventoryPage
import com.pos.tax.reconciliation.domain.model.reports.Overview
import com.pos.tax.reconciliation.domain.model.reports.PaymentFilter
import com.pos.tax.reconciliation.domain.model.reports.ProductRank
import com.pos.tax.reconciliation.domain.model.reports.ProfitLoss
import com.pos.tax.reconciliation.domain.model.reports.ReportRange
import com.pos.tax.reconciliation.domain.model.reports.RevenueGroupBy
import com.pos.tax.reconciliation.domain.model.reports.RevenueReport
import com.pos.tax.reconciliation.domain.model.reports.TopProduct

/** M11 management reports (read only). Every call needs the `report.view` flag. */
interface ReportsRepository {
    suspend fun overview(range: ReportRange): AppResult<Overview>
    suspend fun revenue(range: ReportRange, groupBy: RevenueGroupBy, payment: PaymentFilter): AppResult<RevenueReport>
    suspend fun profitLoss(range: ReportRange): AppResult<ProfitLoss>
    suspend fun cashflow(range: ReportRange): AppResult<CashflowReport>
    suspend fun topProducts(range: ReportRange, rank: ProductRank, limit: Int = TOP_LIMIT): AppResult<List<TopProduct>>
    suspend fun inventory(cursor: String?, filter: InventoryFilter, search: String, limit: Int = INVENTORY_PAGE_SIZE): AppResult<InventoryPage>

    companion object {
        const val TOP_LIMIT = 10
        const val INVENTORY_PAGE_SIZE = 50
    }
}

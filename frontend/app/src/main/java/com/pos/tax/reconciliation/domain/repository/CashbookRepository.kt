package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookAccountOption
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookReport
import com.pos.tax.reconciliation.domain.model.cashbook.CreateExpenseParams
import com.pos.tax.reconciliation.domain.model.cashbook.Expense
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategory
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategoryStatus
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseFilter
import com.pos.tax.reconciliation.domain.model.cashbook.ExpensePage
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType

/** M9 thu chi và sổ quỹ (ADR-M9-0001). Chỉ online, không đệm Room. */
interface CashbookRepository {
    /** Danh mục (E1). Không phân trang ở giao diện: repository tự đọc hết các trang. */
    suspend fun categories(type: ExpenseType?, status: ExpenseCategoryStatus?): AppResult<List<ExpenseCategory>>

    suspend fun createCategory(name: String, type: ExpenseType, isTaxDeductible: Boolean): AppResult<ExpenseCategory>

    /** Chỉ gửi trường khác null (E3). */
    suspend fun updateCategory(
        id: String,
        name: String? = null,
        isTaxDeductible: Boolean? = null,
        status: ExpenseCategoryStatus? = null
    ): AppResult<ExpenseCategory>

    /** Tài khoản để chọn, không số dư (E4). */
    suspend fun accountOptions(includeInactive: Boolean): AppResult<List<CashbookAccountOption>>

    /** 201 khi lập mới, 200 khi gửi lại cùng id và cùng nội dung: cả hai là thành công (E5). */
    suspend fun createExpense(params: CreateExpenseParams): AppResult<Expense>

    suspend fun expenses(filter: ExpenseFilter, cursor: String?): AppResult<ExpensePage>

    suspend fun expense(id: String): AppResult<Expense>

    suspend fun voidExpense(id: String, reason: String): AppResult<Expense>

    /** Báo cáo sổ quỹ (E9); `cursor` chuyển nguyên chuỗi mờ của máy chủ. */
    suspend fun report(accountId: String?, from: String, to: String, cursor: String?): AppResult<CashbookReport>
}


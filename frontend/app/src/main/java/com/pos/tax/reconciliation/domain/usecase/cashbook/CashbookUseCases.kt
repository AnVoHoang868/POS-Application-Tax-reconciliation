package com.pos.tax.reconciliation.domain.usecase.cashbook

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
import com.pos.tax.reconciliation.domain.repository.CashbookRepository
import javax.inject.Inject

class GetExpenseCategoriesUseCase @Inject constructor(private val repository: CashbookRepository) {
    suspend operator fun invoke(
        type: ExpenseType? = null,
        status: ExpenseCategoryStatus? = null
    ): AppResult<List<ExpenseCategory>> = repository.categories(type, status)
}

class CreateExpenseCategoryUseCase @Inject constructor(private val repository: CashbookRepository) {
    suspend operator fun invoke(name: String, type: ExpenseType, isTaxDeductible: Boolean): AppResult<ExpenseCategory> =
        repository.createCategory(name, type, isTaxDeductible)
}

class UpdateExpenseCategoryUseCase @Inject constructor(private val repository: CashbookRepository) {
    suspend operator fun invoke(
        id: String,
        name: String? = null,
        isTaxDeductible: Boolean? = null,
        status: ExpenseCategoryStatus? = null
    ): AppResult<ExpenseCategory> = repository.updateCategory(id, name, isTaxDeductible, status)
}

class GetCashbookAccountOptionsUseCase @Inject constructor(private val repository: CashbookRepository) {
    suspend operator fun invoke(includeInactive: Boolean = false): AppResult<List<CashbookAccountOption>> =
        repository.accountOptions(includeInactive)
}

class CreateExpenseUseCase @Inject constructor(private val repository: CashbookRepository) {
    suspend operator fun invoke(params: CreateExpenseParams): AppResult<Expense> = repository.createExpense(params)
}

class GetExpensesUseCase @Inject constructor(private val repository: CashbookRepository) {
    suspend operator fun invoke(filter: ExpenseFilter, cursor: String? = null): AppResult<ExpensePage> =
        repository.expenses(filter, cursor)
}

class GetExpenseUseCase @Inject constructor(private val repository: CashbookRepository) {
    suspend operator fun invoke(id: String): AppResult<Expense> = repository.expense(id)
}

class VoidExpenseUseCase @Inject constructor(private val repository: CashbookRepository) {
    suspend operator fun invoke(id: String, reason: String): AppResult<Expense> = repository.voidExpense(id, reason)
}

class GetCashbookReportUseCase @Inject constructor(private val repository: CashbookRepository) {
    suspend operator fun invoke(accountId: String?, from: String, to: String, cursor: String? = null): AppResult<CashbookReport> =
        repository.report(accountId, from, to, cursor)
}

package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.data.remote.api.CashbookApiService
import com.pos.tax.reconciliation.data.remote.dto.cashbook.CreateExpenseCategoryRequestDto
import com.pos.tax.reconciliation.data.remote.dto.cashbook.CreateExpenseRequestDto
import com.pos.tax.reconciliation.data.remote.dto.cashbook.UpdateExpenseCategoryRequestDto
import com.pos.tax.reconciliation.data.remote.dto.cashbook.VoidExpenseRequestDto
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
import javax.inject.Singleton

@Singleton
class CashbookRepositoryImpl @Inject constructor(
    private val api: CashbookApiService
) : CashbookRepository {

    override suspend fun categories(
        type: ExpenseType?,
        status: ExpenseCategoryStatus?
    ): AppResult<List<ExpenseCategory>> {
        val all = mutableListOf<ExpenseCategory>()
        var cursor: String? = null
        var pages = 0
        // Danh mục mỗi cửa hàng vài chục dòng; đọc hết các trang (tối đa MAX_CATEGORY_PAGES) để giao diện không phân trang.
        do {
            when (val result = safeApiCall { api.categories(type?.code, status?.code, cursor = cursor) }) {
                is AppResult.Success -> {
                    all += result.data.items.map { it.toDomain() }
                    cursor = result.data.nextCursor
                }
                is AppResult.Failure -> return result
                AppResult.Loading -> return AppResult.Loading
            }
            pages++
        } while (cursor != null && pages < MAX_CATEGORY_PAGES)
        return AppResult.Success(all)
    }

    override suspend fun createCategory(
        name: String,
        type: ExpenseType,
        isTaxDeductible: Boolean
    ): AppResult<ExpenseCategory> =
        safeApiCall { api.createCategory(CreateExpenseCategoryRequestDto(name, type.code, isTaxDeductible)) }
            .map { it.toDomain() }

    override suspend fun updateCategory(
        id: String,
        name: String?,
        isTaxDeductible: Boolean?,
        status: ExpenseCategoryStatus?
    ): AppResult<ExpenseCategory> =
        safeApiCall { api.updateCategory(id, UpdateExpenseCategoryRequestDto(name, isTaxDeductible, status?.code)) }
            .map { it.toDomain() }

    override suspend fun accountOptions(includeInactive: Boolean): AppResult<List<CashbookAccountOption>> =
        safeApiCall { api.accountOptions(includeInactive) }.map { list -> list.map { it.toDomain() } }

    override suspend fun createExpense(params: CreateExpenseParams): AppResult<Expense> =
        safeApiCall {
            api.createExpense(
                CreateExpenseRequestDto(
                    id = params.id,
                    categoryId = params.categoryId,
                    accountId = params.accountId,
                    amount = params.amount,
                    expenseTime = params.expenseTime,
                    recipientName = params.recipientName,
                    description = params.description
                )
            )
        }.map { it.toDomain() }

    override suspend fun expenses(filter: ExpenseFilter, cursor: String?): AppResult<ExpensePage> =
        safeApiCall {
            api.expenses(
                from = filter.from,
                to = filter.to,
                categoryId = filter.categoryId,
                accountId = filter.accountId,
                type = filter.type?.code,
                status = filter.status?.code,
                cursor = cursor
            )
        }.map { it.toDomain() }

    override suspend fun expense(id: String): AppResult<Expense> =
        safeApiCall { api.expense(id) }.map { it.toDomain() }

    override suspend fun voidExpense(id: String, reason: String): AppResult<Expense> =
        safeApiCall { api.voidExpense(id, VoidExpenseRequestDto(reason.trim())) }.map { it.toDomain() }

    override suspend fun report(
        accountId: String?,
        from: String,
        to: String,
        cursor: String?
    ): AppResult<CashbookReport> =
        safeApiCall { api.report(from = from, to = to, accountId = accountId, cursor = cursor) }
            .map { it.toDomain() }

    private companion object {
        const val MAX_CATEGORY_PAGES = 5
    }
}

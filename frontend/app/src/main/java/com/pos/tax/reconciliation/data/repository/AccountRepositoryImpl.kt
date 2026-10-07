package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.data.remote.api.AccountApiService
import com.pos.tax.reconciliation.data.remote.dto.account.AccountAdjustBalanceRequestDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountCreateRequestDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountTransferRequestDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountUpdateRequestDto
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountSummary
import com.pos.tax.reconciliation.domain.model.account.AccountTransaction
import com.pos.tax.reconciliation.domain.model.account.AccountTransactionPage
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.account.AdjustAccountBalanceParams
import com.pos.tax.reconciliation.domain.model.account.CreateAccountParams
import com.pos.tax.reconciliation.domain.model.account.TransferParams
import com.pos.tax.reconciliation.domain.model.account.UpdateAccountParams
import com.pos.tax.reconciliation.domain.repository.AccountRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AccountRepositoryImpl @Inject constructor(
    private val api: AccountApiService
) : AccountRepository {

    override suspend fun getAccounts(accountType: AccountType?, status: AccountStatus?): AppResult<List<Account>> =
        safeApiCall { api.listAccounts(accountType?.value, status?.value) }.map { list -> list.map { it.toDomain() } }

    override suspend fun getAccountSummary(): AppResult<AccountSummary> =
        safeApiCall { api.getAccountsSummary() }.map { it.toDomain() }

    override suspend fun getAccountById(accountId: String): AppResult<Account> =
        safeApiCall { api.getAccount(accountId) }.map { it.toDomain() }

    override suspend fun createAccount(params: CreateAccountParams): AppResult<Account> {
        val dto = AccountCreateRequestDto(
            name = params.name,
            accountType = params.accountType.value,
            openingBalance = params.initialBalance,
            isDefault = params.isDefault,
            allowNegative = params.allowNegative,
            bankCode = params.bankCode,
            bankName = params.bankName,
            accountNumber = params.accountNumber,
            accountHolder = params.accountHolderName,
            branch = params.branch
        )
        return safeApiCall { api.createAccount(dto) }.map { it.toDomain() }
    }

    override suspend fun updateAccount(accountId: String, params: UpdateAccountParams): AppResult<Account> {
        val dto = AccountUpdateRequestDto(
            name = params.name,
            bankCode = params.bankCode,
            bankName = params.bankName,
            accountNumber = params.accountNumber,
            accountHolder = params.accountHolderName,
            branch = params.branch,
            isDefault = params.isDefault,
            allowNegative = params.allowNegative,
            status = params.status?.value
        )
        return safeApiCall { api.patchAccount(accountId, dto) }.map { it.toDomain() }
    }

    override suspend fun adjustAccountBalance(
        accountId: String,
        params: AdjustAccountBalanceParams
    ): AppResult<AccountTransaction> {
        val dto = AccountAdjustBalanceRequestDto(params.requestId, params.actualBalance, params.reason)
        return safeApiCall { api.adjustAccountBalance(accountId, dto) }.map { it.toDomain() }
    }

    override suspend fun closeAccount(accountId: String): AppResult<Account> =
        safeApiCall { api.closeAccount(accountId) }.map { it.toDomain() }

    override suspend fun transfer(params: TransferParams): AppResult<List<AccountTransaction>> {
        val dto = AccountTransferRequestDto(
            id = params.requestId,
            fromAccountId = params.fromAccountId,
            toAccountId = params.toAccountId,
            amount = params.amount,
            note = params.note
        )
        return safeApiCall { api.transfer(dto) }.map { res -> res.transactions.map { it.toDomain() } }
    }

    override suspend fun getTransactions(
        accountId: String,
        cursor: String?,
        limit: Int
    ): AppResult<AccountTransactionPage> =
        safeApiCall { api.listTransactions(accountId, null, limit, cursor) }.map { page ->
            AccountTransactionPage(page.items.map { it.toDomain() }, page.nextCursor)
        }
}

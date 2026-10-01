package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.data.remote.api.AccountApiService
import com.pos.tax.reconciliation.data.remote.dto.account.AccountAdjustBalanceRequestDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountCreateRequestDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountUpdateRequestDto
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountDeleteResult
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountSummary
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.account.AdjustAccountBalanceParams
import com.pos.tax.reconciliation.domain.model.account.CreateAccountParams
import com.pos.tax.reconciliation.domain.model.account.UpdateAccountParams
import com.pos.tax.reconciliation.domain.repository.AccountRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AccountRepositoryImpl @Inject constructor(
    private val apiService: AccountApiService
) : AccountRepository {

    override suspend fun getAccounts(
        accountType: AccountType?,
        status: AccountStatus?
    ): AppResult<List<Account>> {
        val result = safeApiCall {
            apiService.listAccounts(
                accountType = accountType?.value,
                status = status?.value
            )
        }
        return when (result) {
            is AppResult.Success -> AppResult.Success(result.data.map { it.toDomain() })
            is AppResult.Failure -> AppResult.Failure(result.error)
            is AppResult.Loading -> AppResult.Loading
        }
    }

    override suspend fun getAccountSummary(): AppResult<AccountSummary> {
        val result = safeApiCall { apiService.getAccountsSummary() }
        return when (result) {
            is AppResult.Success -> AppResult.Success(result.data.toDomain())
            is AppResult.Failure -> AppResult.Failure(result.error)
            is AppResult.Loading -> AppResult.Loading
        }
    }

    override suspend fun getAccountById(accountId: Long): AppResult<Account> {
        val result = safeApiCall { apiService.getAccount(accountId) }
        return when (result) {
            is AppResult.Success -> AppResult.Success(result.data.toDomain())
            is AppResult.Failure -> AppResult.Failure(result.error)
            is AppResult.Loading -> AppResult.Loading
        }
    }

    override suspend fun createAccount(params: CreateAccountParams): AppResult<Account> {
        val dto = AccountCreateRequestDto(
            name = params.name,
            accountType = params.accountType.value,
            accountNumber = params.accountNumber,
            bankName = params.bankName,
            branch = params.branch,
            accountHolderName = params.accountHolderName,
            initialBalance = params.initialBalance,
            currency = params.currency,
            isDefault = params.isDefault,
            description = params.description
        )
        val result = safeApiCall { apiService.createAccount(dto) }
        return when (result) {
            is AppResult.Success -> AppResult.Success(result.data.toDomain())
            is AppResult.Failure -> AppResult.Failure(result.error)
            is AppResult.Loading -> AppResult.Loading
        }
    }

    override suspend fun updateAccount(
        accountId: Long,
        params: UpdateAccountParams
    ): AppResult<Account> {
        val dto = AccountUpdateRequestDto(
            name = params.name,
            accountNumber = params.accountNumber,
            bankName = params.bankName,
            branch = params.branch,
            accountHolderName = params.accountHolderName,
            isDefault = params.isDefault,
            status = params.status?.value,
            description = params.description
        )
        val result = safeApiCall { apiService.patchAccount(accountId, dto) }
        return when (result) {
            is AppResult.Success -> AppResult.Success(result.data.toDomain())
            is AppResult.Failure -> AppResult.Failure(result.error)
            is AppResult.Loading -> AppResult.Loading
        }
    }

    override suspend fun adjustAccountBalance(
        accountId: Long,
        params: AdjustAccountBalanceParams
    ): AppResult<Account> {
        val dto = AccountAdjustBalanceRequestDto(
            adjustedBalance = params.adjustedBalance,
            reason = params.reason
        )
        val result = safeApiCall { apiService.adjustAccountBalance(accountId, dto) }
        return when (result) {
            is AppResult.Success -> AppResult.Success(result.data.toDomain())
            is AppResult.Failure -> AppResult.Failure(result.error)
            is AppResult.Loading -> AppResult.Loading
        }
    }

    override suspend fun closeAccount(accountId: Long): AppResult<AccountDeleteResult> {
        val result = safeApiCall { apiService.closeAccount(accountId) }
        return when (result) {
            is AppResult.Success -> AppResult.Success(result.data.toDomain())
            is AppResult.Failure -> AppResult.Failure(result.error)
            is AppResult.Loading -> AppResult.Loading
        }
    }
}

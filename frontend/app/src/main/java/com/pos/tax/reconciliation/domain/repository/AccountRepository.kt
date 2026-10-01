package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountDeleteResult
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountSummary
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.account.AdjustAccountBalanceParams
import com.pos.tax.reconciliation.domain.model.account.CreateAccountParams
import com.pos.tax.reconciliation.domain.model.account.UpdateAccountParams

/**
 * Domain repository contract for managing store cash drawers, bank accounts, and e-wallets.
 */
interface AccountRepository {

    /**
     * Retrieves all accounts of the store with optional filtering by type and status.
     */
    suspend fun getAccounts(
        accountType: AccountType? = null,
        status: AccountStatus? = null
    ): AppResult<List<Account>>

    /**
     * Retrieves aggregated balance summary across cash drawers, bank accounts, and e-wallets.
     */
    suspend fun getAccountSummary(): AppResult<AccountSummary>

    /**
     * Retrieves detailed information of a specific account by ID.
     */
    suspend fun getAccountById(accountId: Long): AppResult<Account>

    /**
     * Creates a new account with initial balance. Requires ADMIN permission.
     */
    suspend fun createAccount(params: CreateAccountParams): AppResult<Account>

    /**
     * Updates account information. Requires ADMIN permission.
     */
    suspend fun updateAccount(
        accountId: Long,
        params: UpdateAccountParams
    ): AppResult<Account>

    /**
     * Adjusts the current balance of an account after physical cash count/audit. Requires ADMIN permission.
     */
    suspend fun adjustAccountBalance(
        accountId: Long,
        params: AdjustAccountBalanceParams
    ): AppResult<Account>

    /**
     * Soft-closes an account setting its status to CLOSED. Requires ADMIN permission.
     */
    suspend fun closeAccount(accountId: Long): AppResult<AccountDeleteResult>
}

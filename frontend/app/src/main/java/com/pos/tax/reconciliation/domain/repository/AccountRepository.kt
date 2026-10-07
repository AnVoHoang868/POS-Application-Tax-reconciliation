package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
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

interface AccountRepository {
    suspend fun getAccounts(accountType: AccountType? = null, status: AccountStatus? = null): AppResult<List<Account>>
    suspend fun getAccountSummary(): AppResult<AccountSummary>
    suspend fun getAccountById(accountId: String): AppResult<Account>
    /** Cần cờ account.manage. */
    suspend fun createAccount(params: CreateAccountParams): AppResult<Account>
    suspend fun updateAccount(accountId: String, params: UpdateAccountParams): AppResult<Account>
    /** Kiểm kê: đặt số dư thực tế, sinh một dòng ADJUSTMENT. Cần account.manage. */
    suspend fun adjustAccountBalance(accountId: String, params: AdjustAccountBalanceParams): AppResult<AccountTransaction>
    /** Chỉ đóng được khi số dư bằng 0. Cần account.manage. */
    suspend fun closeAccount(accountId: String): AppResult<Account>
    /** Chuyển quỹ giữa hai tài khoản. Cần cashbook.write. */
    suspend fun transfer(params: TransferParams): AppResult<List<AccountTransaction>>
    suspend fun getTransactions(accountId: String, cursor: String? = null, limit: Int = 50): AppResult<AccountTransactionPage>
}

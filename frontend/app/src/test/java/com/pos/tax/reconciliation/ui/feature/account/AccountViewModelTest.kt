package com.pos.tax.reconciliation.ui.feature.account

import android.content.Context
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountSummary
import com.pos.tax.reconciliation.domain.model.account.AccountTransaction
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.account.TransferParams
import com.pos.tax.reconciliation.domain.usecase.account.AdjustAccountBalanceUseCase
import com.pos.tax.reconciliation.domain.usecase.account.CloseAccountUseCase
import com.pos.tax.reconciliation.domain.usecase.account.CreateAccountUseCase
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountSummaryUseCase
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountsUseCase
import com.pos.tax.reconciliation.domain.usecase.account.TransferBetweenAccountsUseCase
import com.pos.tax.reconciliation.domain.usecase.account.UpdateAccountUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccountViewModelTest {

    private val context = mockk<Context>()
    private val getAccounts = mockk<GetAccountsUseCase>()
    private val getSummary = mockk<GetAccountSummaryUseCase>()
    private val create = mockk<CreateAccountUseCase>(relaxed = true)
    private val update = mockk<UpdateAccountUseCase>(relaxed = true)
    private val adjust = mockk<AdjustAccountBalanceUseCase>(relaxed = true)
    private val transfer = mockk<TransferBetweenAccountsUseCase>()
    private val close = mockk<CloseAccountUseCase>()

    private fun account(id: String, name: String, balance: Long = 1_000, type: AccountType = AccountType.CASH) = Account(
        id = id, storeId = "s", name = name, accountType = type, bankName = null, accountNumber = null,
        accountHolderName = null, branch = null, initialBalance = 0, currentBalance = balance, currency = "VND",
        isDefault = false, status = AccountStatus.ACTIVE, createdAt = "t", updatedAt = null
    )

    private val cash = account("a1", "Két 1")
    private val bank = account("a2", "MB", 5_000, AccountType.BANK)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { context.getString(any()) } returns "msg"
        coEvery { getSummary() } returns AppResult.Success(AccountSummary(6_000, 1_000, 5_000, 0, 2, listOf(cash, bank)))
        coEvery { getAccounts(any(), any()) } returns AppResult.Success(listOf(cash, bank))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** [viewer] là cờ can_view_balances do máy chủ trả (ADR-M9-0001 D-08), tách khỏi cờ cashbook.write. */
    private fun vm(vararg flags: String, viewer: Boolean = true) = AccountViewModel(
        context, PermissionChecker().apply { update(flags.toList(), canViewBalances = viewer) },
        getAccounts, getSummary, create, update, adjust, transfer, close
    )

    @Test
    fun withoutAnyCashFlagTheScreenIsDeniedAndNothingIsLoaded() {
        val v = vm(Permissions.SALE_CREATE, viewer = false)
        assertFalse(v.uiState.value.canView)
        coVerify(exactly = 0) { getSummary() }
    }

    @Test
    fun staffWithCashbookWriteButWithoutBalanceViewCannotSeeAccountsAndNothingIsLoaded() {
        val v = vm(Permissions.CASHBOOK_WRITE, viewer = false)
        assertFalse(v.uiState.value.canView)
        coVerify(exactly = 0) { getSummary() }
        coVerify(exactly = 0) { getAccounts(any(), any()) }
    }

    @Test
    fun managerWithCashbookWriteCanTransferButNotManage() {
        val v = vm(Permissions.CASHBOOK_WRITE)
        assertTrue(v.uiState.value.canView)
        assertTrue(v.uiState.value.canTransfer)
        assertFalse(v.uiState.value.canManage)
    }

    @Test
    fun adminCanManage() {
        val v = vm(Permissions.ACCOUNT_MANAGE, Permissions.CASHBOOK_WRITE)
        assertTrue(v.uiState.value.canManage)
        assertEquals(2, v.uiState.value.accounts.size)
    }

    @Test
    fun transferTargetsExcludeTheSourceAccount() {
        val v = vm(Permissions.CASHBOOK_WRITE)
        v.onEvent(AccountUiEvent.OnOpenTransferDialog(cash))
        assertEquals(listOf("a2"), v.uiState.value.transferTargets.map { it.id })
    }

    @Test
    fun transferRequiresDestinationAndPositiveAmount() {
        val v = vm(Permissions.CASHBOOK_WRITE)
        v.onEvent(AccountUiEvent.OnOpenTransferDialog(cash))
        v.onEvent(AccountUiEvent.OnSubmitTransfer)
        assertNotNull(v.uiState.value.transferToError)

        v.onEvent(AccountUiEvent.OnTransferToSelected("a2"))
        v.onEvent(AccountUiEvent.OnTransferAmountChanged("0"))
        v.onEvent(AccountUiEvent.OnSubmitTransfer)
        assertNotNull(v.uiState.value.transferAmountError)
        coVerify(exactly = 0) { transfer(any()) }
    }

    @Test
    fun transferSendsClientRequestIdAndReloadsOnSuccess() {
        val params = slot<TransferParams>()
        coEvery { transfer(capture(params)) } returns AppResult.Success(emptyList<AccountTransaction>())
        val v = vm(Permissions.CASHBOOK_WRITE)
        v.onEvent(AccountUiEvent.OnOpenTransferDialog(cash))
        v.onEvent(AccountUiEvent.OnTransferToSelected("a2"))
        v.onEvent(AccountUiEvent.OnTransferAmountChanged("250000"))
        v.onEvent(AccountUiEvent.OnSubmitTransfer)

        assertEquals("a1", params.captured.fromAccountId)
        assertEquals("a2", params.captured.toAccountId)
        assertEquals(250_000L, params.captured.amount)
        assertTrue(params.captured.requestId.isNotBlank())
        assertFalse(v.uiState.value.showTransferDialog)
        coVerify(atLeast = 2) { getSummary() }
    }

    @Test
    fun changingTransferInputsGeneratesNewRequestId() {
        val v = vm(Permissions.CASHBOOK_WRITE)
        v.onEvent(AccountUiEvent.OnOpenTransferDialog(cash))
        val first = v.uiState.value.transferRequestId
        v.onEvent(AccountUiEvent.OnTransferAmountChanged("10"))
        assertNotEquals(first, v.uiState.value.transferRequestId)
    }

    @Test
    fun adjustValidatesReasonLength() {
        val v = vm(Permissions.ACCOUNT_MANAGE)
        v.onEvent(AccountUiEvent.OnOpenAdjustDialog(cash))
        v.onEvent(AccountUiEvent.OnAdjustReasonChanged("a"))
        v.onEvent(AccountUiEvent.OnSubmitAdjust)
        assertNotNull(v.uiState.value.adjustReasonError)
        assertTrue(v.uiState.value.showAdjustDialog)
    }

    @Test
    fun bankAccountNeedsBankCodeAndNumber() {
        val v = vm(Permissions.ACCOUNT_MANAGE)
        v.onEvent(AccountUiEvent.OnOpenCreateDialog)
        v.onEvent(AccountUiEvent.OnFormNameChanged("MB"))
        v.onEvent(AccountUiEvent.OnFormTypeChanged(AccountType.BANK))
        v.onEvent(AccountUiEvent.OnSubmitForm)
        assertNotNull(v.uiState.value.formBankError)
        coVerify(exactly = 0) { create(any()) }
    }

    @Test
    fun closeFailureKeepsListAndDismissesDialog() {
        coEvery { close("a1") } returns AppResult.Failure(AppError.Api(422, "ACCOUNT_NOT_EMPTY", "còn số dư"))
        val v = vm(Permissions.ACCOUNT_MANAGE)
        v.onEvent(AccountUiEvent.OnOpenCloseConfirmDialog(cash))
        v.onEvent(AccountUiEvent.OnConfirmCloseAccount)
        assertFalse(v.uiState.value.showCloseConfirmDialog)
        assertNull(v.uiState.value.closingAccount)
        assertEquals(2, v.uiState.value.accounts.size)
    }

    @Test
    fun canViewBalancesArrivingLaterRevealsAccountsAndLoads() {
        val checker = PermissionChecker().apply { update(listOf(Permissions.CASHBOOK_WRITE), canViewBalances = false) }
        val v = AccountViewModel(context, checker, getAccounts, getSummary, create, update, adjust, transfer, close)
        assertFalse(v.uiState.value.canView)
        coVerify(exactly = 0) { getSummary() }
        checker.update(listOf(Permissions.CASHBOOK_WRITE), canViewBalances = true)
        assertTrue(v.uiState.value.canView)
        assertTrue(v.uiState.value.canTransfer)
        coVerify(exactly = 1) { getSummary() }
    }

    @Test
    fun losingCanViewBalancesClearsBalancesAndTransferRight() {
        val checker = PermissionChecker().apply { update(listOf(Permissions.CASHBOOK_WRITE), canViewBalances = true) }
        val v = AccountViewModel(context, checker, getAccounts, getSummary, create, update, adjust, transfer, close)
        assertEquals(2, v.uiState.value.accounts.size)
        checker.update(listOf(Permissions.CASHBOOK_WRITE), canViewBalances = false)
        assertFalse(v.uiState.value.canView)
        assertFalse(v.uiState.value.canTransfer)
        assertTrue(v.uiState.value.accounts.isEmpty())
        assertNull(v.uiState.value.summary)
    }

    @Test
    fun transferRightNeedsBalanceViewEvenWithCashbookWrite() {
        assertFalse(vm(Permissions.CASHBOOK_WRITE, viewer = false).uiState.value.canTransfer)
        assertTrue(vm(Permissions.CASHBOOK_WRITE, viewer = true).uiState.value.canTransfer)
    }
}

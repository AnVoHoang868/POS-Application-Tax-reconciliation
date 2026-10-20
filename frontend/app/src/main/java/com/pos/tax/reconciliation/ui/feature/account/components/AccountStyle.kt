package com.pos.tax.reconciliation.ui.feature.account.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CallMade
import androidx.compose.material.icons.filled.CallReceived
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.account.AccountType

/** Màu, biểu tượng và nhãn theo loại tài khoản (chỉ là phần trình bày). */
data class AccountTypeStyle(
    val icon: ImageVector,
    val tint: Color,
    val container: Color,
    val labelRes: Int
)

fun accountTypeStyle(type: AccountType): AccountTypeStyle = when (type) {
    AccountType.CASH -> AccountTypeStyle(Icons.Default.Payments, Color(0xFF0A5C3D), Color(0xFFDDF3E8), R.string.account_summary_cash)
    AccountType.BANK -> AccountTypeStyle(Icons.Default.AccountBalance, Color(0xFF2F6FB5), Color(0xFFE4EFFB), R.string.account_summary_bank)
    AccountType.E_WALLET -> AccountTypeStyle(Icons.Default.AccountBalanceWallet, Color(0xFF6A4BB0), Color(0xFFEDE7F8), R.string.account_summary_wallet)
}

private val InTint = Color(0xFF0A5C3D)
private val InContainer = Color(0xFFDDF3E8)
private val OutTint = Color(0xFFC0392B)
private val OutContainer = Color(0xFFFBE9E7)

/** Kiểu hiển thị một dòng sổ cái: nhãn, biểu tượng; màu theo chiều tiền vào/ra. */
data class TxnStyle(
    val labelRes: Int,
    val icon: ImageVector,
    val tint: Color,
    val container: Color
)

/**
 * Chín loại giao dịch của backend. Loại lạ (backend thêm sau) dùng nhãn chung, chiều lấy theo dấu số tiền.
 */
fun txnStyle(txnType: String, signedAmount: Long): TxnStyle {
    val isIn = signedAmount >= 0
    val tint = if (isIn) InTint else OutTint
    val container = if (isIn) InContainer else OutContainer
    val (label, icon) = when (txnType) {
        "OPENING" -> R.string.m1_acc_txn_opening to Icons.Default.Flag
        "ADJUSTMENT" -> R.string.m1_acc_txn_adjustment to Icons.Default.Tune
        "TRANSFER_IN" -> R.string.m1_acc_txn_transfer_in to Icons.Default.CallReceived
        "TRANSFER_OUT" -> R.string.m1_acc_txn_transfer_out to Icons.Default.CallMade
        "PAYMENT_IN" -> R.string.m1_acc_txn_payment_in to Icons.Default.Receipt
        "REFUND_OUT" -> R.string.m1_acc_txn_refund_out to Icons.Default.Replay
        "EXPENSE_OUT" -> R.string.m1_acc_txn_expense_out to Icons.Default.Payments
        "SUPPLIER_PAYMENT_OUT" -> R.string.m1_acc_txn_supplier_payment_out to Icons.Default.LocalShipping
        "INCOME_IN" -> R.string.m1_acc_txn_income_in to Icons.Default.Savings
        else -> R.string.acc_ui_ledger_unknown_type to (if (isIn) Icons.Default.CallReceived else Icons.Default.CallMade)
    }
    return TxnStyle(label, icon, tint, container)
}

@Composable
fun accountTypeLabel(type: AccountType): String = stringResource(accountTypeStyle(type).labelRes)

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
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.ui.theme.SemanticSuccess
import com.pos.tax.reconciliation.ui.theme.SemanticWarning
import com.pos.tax.reconciliation.ui.theme.successContent
import com.pos.tax.reconciliation.ui.theme.warningContent

/** Màu, biểu tượng và nhãn theo loại tài khoản (chỉ là phần trình bày). */
data class AccountTypeStyle(
    val icon: ImageVector,
    val tint: Color,
    val container: Color,
    val labelRes: Int
)

@Composable
fun accountTypeStyle(type: AccountType): AccountTypeStyle {
    // Màu từ token theme, không hex cứng (CR-M9-12): nền là màu nhấn pha loãng.
    val (icon, tint, label) = when (type) {
        AccountType.CASH -> Triple(Icons.Default.Payments, successContent(), R.string.account_summary_cash)
        AccountType.BANK -> Triple(Icons.Default.AccountBalance, MaterialTheme.colorScheme.secondary, R.string.account_summary_bank)
        AccountType.E_WALLET -> Triple(Icons.Default.AccountBalanceWallet, MaterialTheme.colorScheme.primary, R.string.account_summary_wallet)
    }
    return AccountTypeStyle(icon, tint, tint.copy(alpha = 0.13f), label)
}

/**
 * Sắc thái ngữ nghĩa của một dòng sổ cái (thiết kế M9 mục 2.6, ADR-M9-0001 D-02):
 * tiền vào = xanh, tiền ra = trung tính (đỏ chỉ dành cho lỗi, xóa, hủy), dòng đối ứng hủy phiếu = cảnh báo.
 */
enum class TxnTone { In, Out, Reversal, Neutral }

/** Thông tin trình bày thuần (không phụ thuộc Compose) của một dòng sổ cái, để kiểm thử được. */
/** Loại nghiệp vụ của dòng sổ cái cho giao diện (không so chuỗi txn_type trong UI). */
enum class TxnKind { EXPENSE_OUT, INCOME_IN, REVERSAL, OTHER }

data class TxnPresentation(val labelRes: Int, val tone: TxnTone, val kind: TxnKind = TxnKind.OTHER)

private const val REF_EXPENSE_VOID = "EXPENSE_VOID"

/**
 * Chín loại giao dịch của backend và hai loại của M9. Loại lạ (backend thêm sau) dùng nhãn chung,
 * chiều lấy theo dấu số tiền. Dòng đối ứng hủy phiếu giữ `txn_type` gốc nhưng `ref_type = EXPENSE_VOID`.
 * Chấp nhận cả tên DB `EXPENSE`/`OTHER_INCOME` lẫn tên sổ cái `EXPENSE_OUT`/`INCOME_IN`.
 */
fun txnPresentation(txnType: String, signedAmount: Long, refType: String? = null): TxnPresentation {
    if (refType == REF_EXPENSE_VOID) return TxnPresentation(R.string.m9_txn_reversal, TxnTone.Reversal, TxnKind.REVERSAL)
    val isIn = signedAmount >= 0
    val tone = if (isIn) TxnTone.In else TxnTone.Out
    return when (txnType) {
        "OPENING" -> TxnPresentation(R.string.m1_acc_txn_opening, tone)
        "ADJUSTMENT" -> TxnPresentation(R.string.m1_acc_txn_adjustment, tone)
        "TRANSFER_IN" -> TxnPresentation(R.string.m1_acc_txn_transfer_in, tone)
        "TRANSFER_OUT" -> TxnPresentation(R.string.m1_acc_txn_transfer_out, tone)
        "PAYMENT_IN" -> TxnPresentation(R.string.m1_acc_txn_payment_in, tone)
        "REFUND_OUT" -> TxnPresentation(R.string.m1_acc_txn_refund_out, tone)
        "EXPENSE_OUT", "EXPENSE" -> TxnPresentation(R.string.m1_acc_txn_expense_out, tone, TxnKind.EXPENSE_OUT)
        "SUPPLIER_PAYMENT_OUT" -> TxnPresentation(R.string.m1_acc_txn_supplier_payment_out, tone)
        "INCOME_IN", "OTHER_INCOME" -> TxnPresentation(R.string.m1_acc_txn_income_in, tone, TxnKind.INCOME_IN)
        else -> TxnPresentation(R.string.acc_ui_ledger_unknown_type, if (isIn) TxnTone.In else TxnTone.Out)
    }
}

private fun txnIcon(txnType: String, signedAmount: Long, refType: String?): ImageVector {
    if (refType == REF_EXPENSE_VOID) return Icons.Default.Undo
    return when (txnType) {
        "OPENING" -> Icons.Default.Flag
        "ADJUSTMENT" -> Icons.Default.Tune
        "TRANSFER_IN" -> Icons.Default.CallReceived
        "TRANSFER_OUT" -> Icons.Default.CallMade
        "PAYMENT_IN" -> Icons.Default.Receipt
        "REFUND_OUT" -> Icons.Default.Replay
        "EXPENSE_OUT", "EXPENSE" -> Icons.Default.Payments
        "SUPPLIER_PAYMENT_OUT" -> Icons.Default.LocalShipping
        "INCOME_IN", "OTHER_INCOME" -> Icons.Default.Savings
        else -> if (signedAmount >= 0) Icons.Default.CallReceived else Icons.Default.CallMade
    }
}

/** Kiểu hiển thị một dòng sổ cái: nhãn, biểu tượng và màu lấy từ theme (không dùng màu hex cứng). */
data class TxnStyle(
    val labelRes: Int,
    val icon: ImageVector,
    val tone: TxnTone,
    val tint: Color,
    val container: Color
)

@Composable
fun txnStyle(txnType: String, signedAmount: Long, refType: String? = null): TxnStyle {
    val presentation = txnPresentation(txnType, signedAmount, refType)
    val scheme = MaterialTheme.colorScheme
    val tint = when (presentation.tone) {
        TxnTone.In -> successContent()
        TxnTone.Out -> scheme.onSurface
        TxnTone.Reversal -> warningContent()
        TxnTone.Neutral -> scheme.onSurfaceVariant
    }
    val container = when (presentation.tone) {
        TxnTone.In, TxnTone.Reversal -> tint.copy(alpha = 0.13f)
        TxnTone.Out, TxnTone.Neutral -> scheme.surfaceVariant
    }
    return TxnStyle(presentation.labelRes, txnIcon(txnType, signedAmount, refType), presentation.tone, tint, container)
}

@Composable
fun accountTypeLabel(type: AccountType): String = stringResource(accountTypeStyle(type).labelRes)

package com.pos.tax.reconciliation.ui.feature.reconciliation.manual

import android.os.Parcelable
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnResult
import com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnType
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.AccountsLoad
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.BankAccountOption
import kotlinx.parcelize.Parcelize

enum class ManualSheet { ACCOUNT, DATE_TIME }

/** Lý do đầu tiên khiến nút "Lưu giao dịch" mờ (dòng gợi ý trên thanh đáy). */
enum class ManualHint { OFFLINE, EXPIRED, LOADING_ACCOUNTS, NO_ACCOUNT, AMOUNT, ACCOUNT, DESCRIPTION, TIME }

/** Kết quả hiển thị tại chỗ sau khi lưu. [invoiceCode] tra thêm từ chi tiết đối soát (không bắt buộc, có thể không có). */
@Immutable
data class ManualResultState(val result: ManualTxnResult, val invoiceCode: String? = null)

@Immutable
data class ManualUiState(
    val permissionsLoaded: Boolean = false,
    /** reconciliation.manage; không có thì không gọi API. */
    val canUse: Boolean = false,
    /** account.manage: hiện nút "Mở Tài khoản & Sổ quỹ" khi chưa có tài khoản BANK. */
    val canOpenAccounts: Boolean = false,
    val isReadOnly: Boolean = false,
    val isOnline: Boolean = true,
    val planUnsupported: Boolean = false,

    val accountsLoad: AccountsLoad = AccountsLoad.LOADING,
    val accounts: List<BankAccountOption> = emptyList(),
    val selectedAccountId: String? = null,

    val type: ManualTxnType = ManualTxnType.CREDIT,
    val amountInput: String = "",
    /** null = "Bây giờ" (giờ lúc gửi). */
    val timeMillis: Long? = null,
    val nowMillis: Long = 0L,
    val description: String = "",
    val sourceId: String = "",
    val counterpartyName: String = "",
    /** Chỉ nằm trong ô nhập và payload gửi đi; không bao giờ hiển thị lại sau khi gửi và không lưu vào SavedStateHandle. */
    val counterpartyAccount: String = "",

    val sheet: ManualSheet? = null,
    /** Lỗi dưới từng ô (id chuỗi). */
    val errors: Map<ManualField, Int> = emptyMap(),
    val formIssue: ManualIssue? = null,
    /** "Thử lại" gửi lại cùng id được phép cho [formIssue] hiện tại. */
    val formRetryable: Boolean = false,

    val showConfirm: Boolean = false,
    val showDiscard: Boolean = false,
    val isSubmitting: Boolean = false,
    /** Sau lỗi chưa rõ kết quả: ô chỉ đọc, chỉ "Thử lại". */
    val inputsLocked: Boolean = false,
    val result: ManualResultState? = null
) {
    val selectedAccount: BankAccountOption? get() = accounts.firstOrNull { it.id == selectedAccountId }
    val isCredit: Boolean get() = type == ManualTxnType.CREDIT
    val amount: Long? get() = MoneyInput.parseValid(amountInput)
    val amountOverMax: Boolean get() = MoneyInput.isOverMax(amountInput)
    val descriptionOk: Boolean get() = !isCredit || description.isNotBlank()

    /** Thời điểm đã chọn có hợp lệ theo giờ máy hiện biết ([nowMillis]); "Bây giờ" luôn hợp lệ. */
    val timeCheck: TimeCheck
        get() = timeMillis?.let { ManualTxnRules.checkTime(it, if (nowMillis > 0) nowMillis else it) } ?: TimeCheck.OK

    val hasAnyInput: Boolean
        get() = amountInput.isNotEmpty() || description.isNotBlank() || sourceId.isNotEmpty() ||
            counterpartyName.isNotBlank() || counterpartyAccount.isNotEmpty() || timeMillis != null

    /** Việc còn thiếu hoặc lý do chặn, theo thứ tự ưu tiên; null = đủ điều kiện. */
    val hint: ManualHint?
        get() = when {
            !isOnline -> ManualHint.OFFLINE
            isReadOnly -> ManualHint.EXPIRED
            accountsLoad == AccountsLoad.LOADING -> ManualHint.LOADING_ACCOUNTS
            accountsLoad == AccountsLoad.READY && accounts.isEmpty() -> ManualHint.NO_ACCOUNT
            amount == null || amountOverMax -> ManualHint.AMOUNT
            selectedAccount == null -> ManualHint.ACCOUNT
            !descriptionOk -> ManualHint.DESCRIPTION
            timeCheck != TimeCheck.OK -> ManualHint.TIME
            else -> null
        }

    /** Nút "Lưu giao dịch" bấm được. */
    val canSubmit: Boolean
        get() = canUse && !planUnsupported && result == null && hint == null && !isSubmitting && !inputsLocked

    /** Có nút "Thử lại" cùng id trong khối lỗi gửi. */
    val canRetry: Boolean get() = formIssue != null && (formIssue == ManualIssue.UNKNOWN_OUTCOME || formRetryable)
}

/** Payload đã gửi (không gồm id và không gồm tài khoản đối tác) để sống sót khi tiến trình bị thu hồi. */
@Parcelize
data class ManualDraftPayload(
    val accountId: String,
    val timeIso: String,
    val amount: Long,
    val type: String,
    val description: String?,
    val sourceId: String?,
    val counterpartyName: String?
) : Parcelable

/**
 * Bản nháp lưu trong SavedStateHandle: sống sót khi tiến trình bị thu hồi. KHÔNG có số tài khoản đối tác (nhạy cảm).
 * [inFlight] = đang gửi lúc bị thu hồi: kết quả không xác định nên coi như mất kết nối khi gửi.
 */
@Parcelize
data class ManualDraft(
    val type: String = ManualTxnType.CREDIT.code,
    val amountInput: String = "",
    val accountId: String? = null,
    val timeMillis: Long? = null,
    val description: String = "",
    val sourceId: String = "",
    val counterpartyName: String = "",
    val inputsLocked: Boolean = false,
    val inFlight: Boolean = false,
    val uncertain: Boolean = false,
    val lastPayload: ManualDraftPayload? = null
) : Parcelable

sealed interface ManualUiEvent {
    data class OnTypeSelected(val type: ManualTxnType) : ManualUiEvent
    data class OnAmountChanged(val raw: String) : ManualUiEvent
    data object OnOpenAccountSheet : ManualUiEvent
    data object OnDismissSheet : ManualUiEvent
    data class OnAccountSelected(val accountId: String) : ManualUiEvent
    data object OnRetryAccounts : ManualUiEvent
    data object OnOpenAccountsClicked : ManualUiEvent
    data object OnOpenTimePicker : ManualUiEvent
    data class OnTimePicked(val millis: Long) : ManualUiEvent
    data object OnResetTime : ManualUiEvent
    data class OnDescriptionChanged(val raw: String) : ManualUiEvent
    data class OnSourceIdChanged(val raw: String) : ManualUiEvent
    data class OnCounterpartyNameChanged(val raw: String) : ManualUiEvent
    data class OnCounterpartyAccountChanged(val raw: String) : ManualUiEvent

    data object OnSubmitClicked : ManualUiEvent
    data object OnConfirmDismiss : ManualUiEvent
    data object OnConfirmSubmit : ManualUiEvent
    data object OnRetrySend : ManualUiEvent
    data object OnBackPressed : ManualUiEvent
    data object OnDiscardConfirm : ManualUiEvent
    data object OnDiscardDismiss : ManualUiEvent
    data class OnConnectivityChanged(val online: Boolean) : ManualUiEvent

    data object OnResultResolve : ManualUiEvent
    data object OnResultAgain : ManualUiEvent
    data object OnGoHubClicked : ManualUiEvent
}

sealed interface ManualUiEffect {
    data object Close : ManualUiEffect
    data object NavigateToAccounts : ManualUiEffect

    /** Mở S3 chi tiết của kết quả đối soát vừa tạo (cần xử lý). */
    data class NavigateToDetail(val reconciliationId: String) : ManualUiEffect
    data class FocusField(val field: ManualField) : ManualUiEffect
    data class ShowMessage(@StringRes val messageRes: Int) : ManualUiEffect
}

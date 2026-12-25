package com.pos.tax.reconciliation.ui.feature.tax.declaration

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.core.guides.EtaxGuide
import com.pos.tax.reconciliation.domain.model.tax.DeclarationSpecParams
import com.pos.tax.reconciliation.domain.model.tax.DeclarationStatus
import com.pos.tax.reconciliation.domain.model.tax.ManualInputs
import com.pos.tax.reconciliation.domain.model.tax.NoticeHalf
import com.pos.tax.reconciliation.domain.model.tax.SharedTaxFile
import com.pos.tax.reconciliation.domain.model.tax.TaxDeclaration
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodRules
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import com.pos.tax.reconciliation.domain.model.tax.TaxWarning
import com.pos.tax.reconciliation.domain.model.tax.UnsupportedProduct
import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError
import com.pos.tax.reconciliation.ui.feature.tax.declarations.DeclarationNotice

/** Màn S4 mở theo id (tờ khai đã lưu) hoặc theo kỳ (xem thử, chưa lưu). */
sealed interface DeclarationSource {
    data class Saved(val id: String) : DeclarationSource
    data class Preview(val spec: DeclarationSpecParams) : DeclarationSource
}

/** Lỗi chặn khi xem thử (hiện thay cả màn, kèm đường đi tiếp). */
sealed interface PreviewError {
    data class NotApplicable(@StringRes val messageRes: Int) : PreviewError
    data class ProfileRequired(val year: Int) : PreviewError
    /** 422 TAX_OUT_OF_SCOPE có `details.reason`: năm ngoài phạm vi hỗ trợ. */
    data class OutOfScope(val reason: String?) : PreviewError
    /** 422 TAX_PROFIT_METHOD_UNSUPPORTED: chỉ tính TNCN theo doanh thu. */
    data object ProfitUnsupported : PreviewError
}

// ---- Hộp thoại D1, D2, D3: mọi lỗi hiện trong hộp ----

sealed interface FinalizeError {
    /** `period_last_day` do máy chủ trả; null nếu thiếu thì tính theo ngày cuối kỳ ở máy. */
    data class PeriodNotEnded(val firstDay: VnDate?) : FinalizeError
    data object Stale : FinalizeError
    data class OutOfScope(val warnings: List<TaxWarning>, val products: List<UnsupportedProduct>) : FinalizeError
    data object AlreadyFinalized : FinalizeError
    data object NotApplicable : FinalizeError
    data class ProfileRequired(val year: Int) : FinalizeError
    /** TAX_OUT_OF_SCOPE có `details.reason` (khác nhánh sản phẩm ngành chưa hỗ trợ): năm ngoài phạm vi hỗ trợ. */
    data class ScopeOut(val reason: String?) : FinalizeError
    data object ProfitUnsupported : FinalizeError
    data object Network : FinalizeError
    data object NotFound : FinalizeError
    data class Generic(@StringRes val messageRes: Int) : FinalizeError
}

sealed interface SubmitError {
    data object NotLatest : SubmitError
    data object NotFinalized : SubmitError
    data object AlreadySubmittedDifferently : SubmitError
    data object Network : SubmitError
    data class Generic(@StringRes val messageRes: Int) : SubmitError
}

sealed interface AmendError {
    data object DraftExists : AmendError
    data class NotLatest(val latestId: String?, val latestAmendmentNo: Int?) : AmendError
    data class ProfileRequired(val year: Int) : AmendError
    data object Network : AmendError
    data class Generic(@StringRes val messageRes: Int) : AmendError
}

sealed interface DeclarationDialog {
    data class Finalize(val loading: Boolean = false, val error: FinalizeError? = null) : DeclarationDialog

    data class Submit(
        val date: VnDate,
        val ref: String = "",
        val loading: Boolean = false,
        @StringRes val dateErrorRes: Int? = null,
        @StringRes val refErrorRes: Int? = null,
        val error: SubmitError? = null
    ) : DeclarationDialog

    data class Amend(val loading: Boolean = false, val error: AmendError? = null) : DeclarationDialog

    /** Bảng "Trước khi xuất" cho tệp Word: tóm tắt tệp, cảnh báo hồ sơ thiếu mã địa điểm, việc người dùng phải tự làm sau khi in. */
    data class ExportCheck(val locationMissing: Boolean = false) : DeclarationDialog
    /** Shown after a Word export: tells the user how to file the exported form. */
    data class ExportDone(val finalized: Boolean) : DeclarationDialog
    /** The eTax Mobile how-to articles, the ones for this form first. */
    data class Guides(val guides: List<EtaxGuide>) : DeclarationDialog
}

/** Lý do duy nhất khiến nút chính đang mờ, theo thứ tự ưu tiên (spec mục 7.3). */
sealed interface DisabledReason {
    data object ReadOnly : DisabledReason
    data object Offline : DisabledReason
    data object Blocked : DisabledReason
    data object UnsavedInputs : DisabledReason
    data class PeriodNotEnded(val firstDay: VnDate) : DisabledReason
}

/** Quy tắc nhập hai ô quyết toán và ngày nộp, thuần Kotlin để kiểm thử. */
object DeclarationRules {
    const val MAX_SUBMISSION_REF = 100
    private const val DAY_MS = VnDate.DAY_MS
    private const val ONE_SECOND_MS = 1000L

    /** Chỉ chữ số, tối đa 14 chữ số, giữ "0" (nhập 0 là hợp lệ). Khác [MoneyInput.sanitize] ở chỗ cho phép 0. */
    fun sanitizeAmount(raw: String): String {
        val digits = raw.filter { it in '0'..'9' }.take(MoneyInput.MAX_DIGITS)
        return if (digits.isEmpty()) "" else digits.trimStart('0').ifEmpty { "0" }
    }

    /** [15]: rỗng = chưa nhập (null); vượt trần = null kèm cờ lỗi do [isOverMax]. */
    fun parsePaid(text: String): Long? = text.toLongOrNull()?.takeIf { it in 0..MoneyInput.MAX_AMOUNT }

    /** [16]: rỗng = 0. */
    fun parseDisaster(text: String): Long = text.toLongOrNull()?.takeIf { it in 0..MoneyInput.MAX_AMOUNT } ?: 0L

    fun isOverMax(text: String): Boolean = (text.toLongOrNull() ?: 0L) > MoneyInput.MAX_AMOUNT

    /** Mã tiếp nhận: bỏ ký tự điều khiển, cắt còn 100 ký tự (khoảng trắng hai đầu cắt khi gửi). */
    fun sanitizeRef(raw: String): String = raw.filter { !it.isISOControl() }.take(MAX_SUBMISSION_REF)

    /**
     * `submitted_at` gửi lên (ISO-8601 UTC): hôm nay thì thời điểm hiện tại (không sớm hơn [finalizedAtMillis]), ngày
     * trước thì 23:59:59 giờ Việt Nam của ngày đó (luôn từ ngày chốt trở đi và không ở tương lai; máy chủ dung sai 5 phút).
     */
    fun submittedAtIso(date: VnDate, today: VnDate, nowMillis: Long, finalizedAtMillis: Long? = null): String =
        if (date >= today) IsoDate.fromMillis(maxOf(nowMillis, finalizedAtMillis ?: nowMillis))
        else IsoDate.fromMillis(date.startMillis() + DAY_MS - ONE_SECOND_MS)

    /**
     * Ngày chọn được trong khoảng [ngày chốt, hôm nay]. Đồng hồ máy chậm hơn máy chủ (ngày chốt của máy chủ đã sau
     * "hôm nay" của máy) thì cho phép đúng ngày chốt, nếu không sẽ không có ngày nào hợp lệ. Giờ gửi lên được nâng
     * lên không sớm hơn lúc chốt ([submittedAtIso]) nên máy chủ không từ chối vì lệch vài phút.
     */
    fun isSubmitDateValid(date: VnDate, finalizedDate: VnDate?, today: VnDate): Boolean {
        val latest = if (finalizedDate != null && finalizedDate > today) finalizedDate else today
        return date <= latest && (finalizedDate == null || date >= finalizedDate)
    }
}

data class TaxDeclarationUiState(
    val source: DeclarationSource,
    val access: TaxAccess = TaxAccess(),
    val isOnline: Boolean = true,
    val today: VnDate = VnDate(TaxPeriodRules.FIRST_YEAR, 1, 1),
    val declaration: TaxDeclaration? = null,
    val isLoading: Boolean = true,
    val loadError: TaxLoadError? = null,
    val notFound: Boolean = false,
    val previewError: PreviewError? = null,
    /** Hai ô của quyết toán: chỉ chữ số. [15] rỗng = chưa nhập; [16] rỗng = 0. */
    val input15: String = "",
    val input16: String = "0",
    @StringRes val input15ErrorRes: Int? = null,
    @StringRes val input16ErrorRes: Int? = null,
    val isRecomputing: Boolean = false,
    val isSavingDraft: Boolean = false,
    val dialog: DeclarationDialog? = null,
    val isExporting: Boolean = false,
    /** 3 giây sau 429: nút xuất mờ, không tự lặp. */
    val exportCoolingDown: Boolean = false,
    /** 403 ENTITLEMENT_REQUIRED khi xuất: thay khối "Xuất tệp" bằng báo gói cao hơn. */
    val exportNeedsUpgrade: Boolean = false,
    /** Số thuế nộp thừa của năm (đồng), chỉ có nghĩa với thông báo năm đã lưu; 0 thì không hiện lựa chọn. */
    val overpaidTotal: Long = 0,
    val overpaidAction: OverpaidAction = OverpaidAction.REFUND,
    /** Thông báo nửa năm của hộ mới ra kinh doanh (rỗng với hộ khác): mỗi nửa năm xuất một tờ 01/TKN-CNKD riêng. */
    val noticeHalves: List<NoticeHalf> = emptyList()
) {
    /** Thông báo năm có số nộp thừa: hộ chọn hoàn trả hay bù trừ trước khi xuất. */
    val showsOverpaidChoice: Boolean get() = exportsNoticeForm && overpaidTotal > 0
    /** Tờ khai quý xuất Word theo mẫu 01/CNKD, thông báo năm theo mẫu 01/TKN-CNKD; quyết toán chưa có mẫu Word nên vẫn xuất bảng đối chiếu Excel. */
    val exportsAsWord: Boolean
        get() = declaration?.periodType.let { it == TaxPeriodType.QUARTER || it == TaxPeriodType.ANNUAL_NOTICE }
    val exportsNoticeForm: Boolean get() = declaration?.periodType == TaxPeriodType.ANNUAL_NOTICE
    /** Mẫu số 01 giảm thuế TNCN chỉ có cho quý đã có số thuế được giảm. */
    val exportsPitReductionForm: Boolean
        get() = declaration?.let { it.periodType == TaxPeriodType.QUARTER && it.item.pitReductionAmount > 0 } == true
    val canView: Boolean get() = access.canView
    val canManage: Boolean get() = access.canManage
    val isReadOnly: Boolean get() = access.isReadOnly
    val noPermission: Boolean get() = access.permissionsLoaded && !access.canView

    val writeEnabled: Boolean get() = canManage && !isReadOnly && isOnline

    val status: DeclarationStatus? get() = declaration?.status
    val isPreview: Boolean get() = source is DeclarationSource.Preview
    val isDraft: Boolean get() = status == DeclarationStatus.DRAFT
    val isFinalized: Boolean get() = status == DeclarationStatus.FINALIZED
    val isSubmitted: Boolean get() = status == DeclarationStatus.SUBMITTED

    /** Máy chủ báo đây không phải bản mới nhất của kỳ (khi đã có cờ): ẩn nút bổ sung và ghi nhận đã nộp. */
    val isNotLatest: Boolean get() = declaration?.item?.isLatest == false

    /** Hai ô [15], [16] chỉ có ở quyết toán DRAFT; người chỉ xem thấy chỉ đọc. */
    val showInputs: Boolean get() = declaration?.settlement != null && declaration.periodType == TaxPeriodType.ANNUAL_SETTLEMENT && isDraft
    val inputsEditable: Boolean get() = showInputs && canManage && !isRecomputing

    /** Số nhập đã đổi mà chưa bấm "Tính lại". */
    val inputsDirty: Boolean
        get() {
            val d = declaration ?: return false
            if (!showInputs) return false
            return DeclarationRules.parsePaid(input15) != d.manualInputs.pitProvisionalPaid ||
                DeclarationRules.parseDisaster(input16) != d.manualInputs.disasterReduction
        }

    /** Ô [15] báo thiếu khi máy chủ yêu cầu và ô còn trống. */
    val input15Missing: Boolean get() = showInputs && declaration?.hasProvisionalPaidRequired == true && input15.isBlank()

    val manualInputs: ManualInputs? get() = if (showInputs) ManualInputs(DeclarationRules.parsePaid(input15), DeclarationRules.parseDisaster(input16)) else null

    /** Lý do nút "Chốt tờ khai" đang mờ (null = chốt được). */
    val finalizeDisabledReason: DisabledReason?
        get() {
            val d = declaration ?: return DisabledReason.Offline
            return when {
                isReadOnly -> DisabledReason.ReadOnly
                !isOnline -> DisabledReason.Offline
                d.blocked -> DisabledReason.Blocked
                inputsDirty -> DisabledReason.UnsavedInputs
                !TaxPeriodRules.isEnded(d.item.taxYear, d.periodType, d.item.periodNo, today) ->
                    DisabledReason.PeriodNotEnded(TaxPeriodRules.firstFinalizableDay(d.item.taxYear, d.periodType, d.item.periodNo))
                else -> null
            }
        }

    val canFinalize: Boolean get() = canManage && isDraft && finalizeDisabledReason == null && !isRecomputing && dialog == null
}

/** Cách xử lý số nộp thừa trên thông báo năm: hoàn trả điền vào [49], bù trừ vào [50]. `code` là giá trị gửi lên máy chủ. */
enum class OverpaidAction(val code: String) { REFUND("refund"), OFFSET("offset") }

sealed interface TaxDeclarationUiEvent {
    data class OnOverpaidActionChanged(val action: OverpaidAction) : TaxDeclarationUiEvent
    data object OnRetry : TaxDeclarationUiEvent
    data class OnConnectivityChanged(val online: Boolean) : TaxDeclarationUiEvent
    data class OnInput15Changed(val value: String) : TaxDeclarationUiEvent
    data class OnInput16Changed(val value: String) : TaxDeclarationUiEvent
    data object OnRecompute : TaxDeclarationUiEvent
    data object OnSaveDraft : TaxDeclarationUiEvent

    data object OnOpenFinalize : TaxDeclarationUiEvent
    data object OnConfirmFinalize : TaxDeclarationUiEvent
    data object OnFinalizeRecompute : TaxDeclarationUiEvent
    data object OnOpenSubmit : TaxDeclarationUiEvent
    data class OnSubmitDateChanged(val date: VnDate) : TaxDeclarationUiEvent
    data class OnSubmitRefChanged(val value: String) : TaxDeclarationUiEvent
    data object OnConfirmSubmit : TaxDeclarationUiEvent
    data object OnOpenAmend : TaxDeclarationUiEvent
    data object OnConfirmAmend : TaxDeclarationUiEvent
    data object OnDismissDialog : TaxDeclarationUiEvent

    /** Nút phụ trong hộp: về danh sách, mở bản mới nhất, mở hồ sơ thuế. */
    data object OnDialogBackToList : TaxDeclarationUiEvent
    data class OnDialogOpenLatest(val id: String) : TaxDeclarationUiEvent
    data class OnDialogOpenProfile(val year: Int) : TaxDeclarationUiEvent

    /** Bấm nút xuất: tệp Word mở bảng "Trước khi xuất", Excel đối chiếu xuất ngay. */
    data object OnOpenExport : TaxDeclarationUiEvent
    data object OnOpenGuides : TaxDeclarationUiEvent
    data class OnOpenGuide(val url: String) : TaxDeclarationUiEvent
    data object OnConfirmExport : TaxDeclarationUiEvent
    data object OnConfirmExportBoth : TaxDeclarationUiEvent
    data object OnExport : TaxDeclarationUiEvent
    data object OnExportPitReduction : TaxDeclarationUiEvent
    data class OnExportHalf(val half: Int) : TaxDeclarationUiEvent
    data object OnBack : TaxDeclarationUiEvent
    data object OnOpenProfile : TaxDeclarationUiEvent
}

sealed interface TaxDeclarationUiEffect {
    data class ShowMessage(@StringRes val messageRes: Int, val intArg: Int? = null) : TaxDeclarationUiEffect
    /** 429 khi xuất: Snackbar kèm hành động "Thử lại". */
    data object ExportRateLimited : TaxDeclarationUiEffect
    data class ShareFile(val file: SharedTaxFile) : TaxDeclarationUiEffect
    /** Xuất cả hai tệp (01/CNKD và Mẫu số 01) trong một lần chia sẻ. */
    data class ShareFiles(val files: List<SharedTaxFile>) : TaxDeclarationUiEffect
    data object NavigateBack : TaxDeclarationUiEffect
    /** Open an article in the browser. */
    data class OpenLink(val url: String) : TaxDeclarationUiEffect
    /** Thay màn hiện tại bằng một tờ khai đã lưu (lưu nháp từ xem thử, lập bản bổ sung, mở bản mới nhất). */
    data class ReplaceWithDeclaration(val id: String, val notice: DeclarationNotice? = null) : TaxDeclarationUiEffect
    data class NavigateToProfile(val year: Int) : TaxDeclarationUiEffect
}

internal const val KEY_NOTICE_CONSUMED = "taxDeclarationNoticeConsumed"
internal const val EXPORT_COOLDOWN_MS = 3_000L

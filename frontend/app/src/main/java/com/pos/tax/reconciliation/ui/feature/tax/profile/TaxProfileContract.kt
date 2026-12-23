package com.pos.tax.reconciliation.ui.feature.tax.profile

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.PitMethod
import com.pos.tax.reconciliation.domain.model.tax.ProvisionalMode
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodRules
import com.pos.tax.reconciliation.domain.model.tax.TaxProfile
import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError
import kotlinx.parcelize.Parcelize

/**
 * Phần người dùng đang sửa của hồ sơ; Parcelable để sống sót khi tiến trình bị thu hồi. [pitMethod] và [provisionalMode]
 * không còn điều khiển trên giao diện (chỉ tính TNCN theo doanh thu) nhưng PUT thay toàn bộ nên giữ nguyên giá trị đã lưu.
 */
@Parcelize
data class ProfileDraft(
    val pitMethod: PitMethod,
    /** Chỉ chữ số, rỗng = chưa nhập. */
    val priorYearRevenue: String,
    val businessStartDate: VnDate?,
    val locationCode: String,
    val provisionalMode: ProvisionalMode,
    /** 30% PIT cut (ND398); the household turns it off when it is not eligible. */
    val pitReductionEnabled: Boolean
) : android.os.Parcelable

/** Quy tắc nhập hồ sơ thuần Kotlin để kiểm thử (spec mục 5.3). */
object TaxProfileRules {
    const val MAX_LOCATION_LENGTH = 20
    /** Ngày bắt đầu kinh doanh chọn được từ mốc này. */
    val EARLIEST_START_DATE = VnDate(2000, 1, 1)

    /** Chỉ chữ số, tối đa 14 chữ số, bỏ số 0 đầu nhưng giữ "0" (cho phép nhập 0). */
    fun sanitizeAmount(raw: String): String {
        val digits = raw.filter { it in '0'..'9' }.take(MoneyInput.MAX_DIGITS)
        if (digits.isEmpty()) return ""
        return digits.trimStart('0').ifEmpty { "0" }
    }

    fun isOverMax(amount: String): Boolean = (amount.toLongOrNull() ?: 0L) > MoneyInput.MAX_AMOUNT

    /** Số tiền gửi lên: null khi rỗng hoặc vượt trần. */
    fun parseAmount(amount: String): Long? = amount.toLongOrNull()?.takeIf { it in 0..MoneyInput.MAX_AMOUNT }

    /** Chữ, số, khoảng trắng và `- _ / .`; cắt còn [MAX_LOCATION_LENGTH] ký tự; bỏ ký tự điều khiển và biểu tượng. */
    fun sanitizeLocation(raw: String): String =
        raw.filter { it.isLetterOrDigit() || it == ' ' || it in "-_/." }.take(MAX_LOCATION_LENGTH)

    /** Giá trị gửi lên: cắt khoảng trắng hai đầu, rỗng = null. */
    fun locationForSubmit(raw: String): String? = raw.trim().ifEmpty { null }

    /**
     * Dạng nháp ban đầu từ hồ sơ đã tải. Hồ sơ cũ lưu phương pháp lợi nhuận được đưa sẵn về doanh thu (chủ cửa hàng chốt
     * chỉ tính theo doanh thu): nháp khác bản đã lưu nên nút Lưu mở, bấm Lưu là chuyển đổi rõ ràng.
     */
    fun draftOf(profile: TaxProfile): ProfileDraft = ProfileDraft(
        pitMethod = if (profile.pitMethod == PitMethod.PROFIT_BASED) PitMethod.REVENUE_PERCENT else profile.pitMethod,
        priorYearRevenue = profile.priorYearRevenue?.toString().orEmpty(),
        businessStartDate = profile.businessStartDate,
        locationCode = profile.locationCode.orEmpty(),
        provisionalMode = if (profile.provisionalMode == ProvisionalMode.PROFIT_RATE_ON_REVENUE) ProvisionalMode.INDUSTRY_RATE_ON_REVENUE else profile.provisionalMode,
        pitReductionEnabled = profile.pitReductionEnabled
    )

    /**
     * Có giá trị lạ từ máy chủ ở phần sẽ được ghi lại (phương pháp, kiểu tạm nộp). Không được lưu: PUT thay toàn bộ
     * nên sẽ ghi đè giá trị thật bằng một giá trị đoán.
     */
    fun hasUnknownEnum(profile: TaxProfile, draft: ProfileDraft): Boolean =
        profile.pitMethod == PitMethod.UNKNOWN || draft.pitMethod == PitMethod.UNKNOWN ||
            draft.provisionalMode == ProvisionalMode.UNKNOWN
}

/** Ô có thể nhận con trỏ khi báo lỗi (thứ tự trên màn hình). */
enum class ProfileField { PRIOR_REVENUE, START_DATE, LOCATION }

/** Lý do duy nhất khiến nút "Lưu hồ sơ" mờ, theo thứ tự ưu tiên. */
enum class SaveBlock { ReadOnly, Offline, FieldError, UnknownValue, NoChange }

data class TaxProfileUiState(
    val year: Int = TaxPeriodRules.FIRST_YEAR,
    val today: VnDate = VnDate(TaxPeriodRules.FIRST_YEAR, 1, 1),
    val access: TaxAccess = TaxAccess(),
    val isOnline: Boolean = true,
    val isLoading: Boolean = true,
    val loadError: TaxLoadError? = null,
    /** Hồ sơ đã tải từ máy chủ (so sánh để biết có thay đổi, lấy cờ chỉ đọc). */
    val profile: TaxProfile? = null,
    val draft: ProfileDraft? = null,
    @StringRes val priorErrorRes: Int? = null,
    @StringRes val locationErrorRes: Int? = null,
    @StringRes val startDateErrorRes: Int? = null,
    /** Lỗi không gắn được vào ô nào (ví dụ phương pháp lợi nhuận chưa hỗ trợ): hiện thẻ cảnh báo trong form. */
    @StringRes val formErrorRes: Int? = null,
    val isSaving: Boolean = false,
    val showDiscardConfirm: Boolean = false
) {
    val canView: Boolean get() = access.canView
    val canManage: Boolean get() = access.canManage
    val isReadOnly: Boolean get() = access.isReadOnly
    val noPermission: Boolean get() = access.permissionsLoaded && !access.canView

    val writeEnabled: Boolean get() = canManage && !isReadOnly && isOnline

    /** Chỉ người có tax.manage sửa được; tax.view thấy mọi ô khóa. */
    val editable: Boolean get() = canManage

    /** Có thay đổi so với bản đã tải. */
    val isDirty: Boolean
        get() {
            val p = profile ?: return false
            val d = draft ?: return false
            // Hồ sơ cũ lưu lợi nhuận: lưu để chuyển sang doanh thu dù chưa sửa ô nào.
            return d != TaxProfileRules.draftOf(p) || p.pitMethod == PitMethod.PROFIT_BASED
        }

    val hasFieldError: Boolean
        get() = priorErrorRes != null || locationErrorRes != null || startDateErrorRes != null

    /** Giá trị lạ từ máy chủ: chặn nút Lưu (xem [TaxProfileRules.hasUnknownEnum]). */
    val hasUnknownEnum: Boolean
        get() {
            val p = profile ?: return false
            val d = draft ?: return false
            return TaxProfileRules.hasUnknownEnum(p, d)
        }

    /** Lý do nút Lưu đang mờ; null = lưu được. */
    val saveBlock: SaveBlock?
        get() = when {
            isReadOnly -> SaveBlock.ReadOnly
            !isOnline -> SaveBlock.Offline
            hasFieldError -> SaveBlock.FieldError
            hasUnknownEnum -> SaveBlock.UnknownValue
            !isDirty -> SaveBlock.NoChange
            else -> null
        }

    val canSave: Boolean get() = editable && saveBlock == null && !isSaving

    /** Người chỉ có tax.view và hồ sơ chưa lập: hiện dòng "chưa có hồ sơ" thay form. */
    val viewOnlyEmpty: Boolean get() = !canManage && profile?.exists == false
}

sealed interface TaxProfileUiEvent {
    data object OnRetry : TaxProfileUiEvent
    data class OnConnectivityChanged(val online: Boolean) : TaxProfileUiEvent
    data class OnPriorRevenueChanged(val value: String) : TaxProfileUiEvent
    data class OnStartDateChanged(val date: VnDate?) : TaxProfileUiEvent
    data class OnLocationChanged(val value: String) : TaxProfileUiEvent
    data class OnPitReductionChanged(val enabled: Boolean) : TaxProfileUiEvent
    data object OnSaveClick : TaxProfileUiEvent
    data object OnBackClick : TaxProfileUiEvent
    data object OnDiscardConfirm : TaxProfileUiEvent
    data object OnDiscardStay : TaxProfileUiEvent
}

sealed interface TaxProfileUiEffect {
    data class ShowMessage(@StringRes val messageRes: Int) : TaxProfileUiEffect
    /** Lưu xong: về S1 kèm năm để hiện toast. */
    data class Saved(val year: Int) : TaxProfileUiEffect
    data object Close : TaxProfileUiEffect
    /** Đưa con trỏ về ô lỗi đầu tiên sau khi máy chủ từ chối (spec mục 5.2). */
    data class FocusField(val field: ProfileField) : TaxProfileUiEffect
}

internal const val KEY_PROFILE_DRAFT = "taxProfileDraft"

package com.pos.tax.reconciliation.ui.feature.tax.profile

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.MethodSource
import com.pos.tax.reconciliation.domain.model.tax.PitMethod
import com.pos.tax.reconciliation.domain.model.tax.ProvisionalMode
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodRules
import com.pos.tax.reconciliation.domain.model.tax.TaxProfile
import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.TaxLoadError
import kotlinx.parcelize.Parcelize

/** Phần người dùng đang sửa của hồ sơ; Parcelable để sống sót khi tiến trình bị thu hồi. */
@Parcelize
data class ProfileDraft(
    val pitMethod: PitMethod,
    /** Chỉ chữ số, rỗng = chưa nhập. */
    val priorYearRevenue: String,
    val businessStartDate: VnDate?,
    val locationCode: String,
    val provisionalMode: ProvisionalMode,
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

    /** Dạng nháp ban đầu từ hồ sơ đã tải. */
    fun draftOf(profile: TaxProfile): ProfileDraft = ProfileDraft(
        pitMethod = if (profile.methodSource == MethodSource.FORCED_OVER_3B) PitMethod.PROFIT_BASED else profile.pitMethod,
        priorYearRevenue = profile.priorYearRevenue?.toString().orEmpty(),
        businessStartDate = profile.businessStartDate,
        locationCode = profile.locationCode.orEmpty(),
        provisionalMode = profile.provisionalMode,
        pitReductionEnabled = profile.pitReductionEnabled
    )

    /** Bị ép theo lợi nhuận (doanh thu năm trước trên 3 tỷ). */
    fun isForced(profile: TaxProfile): Boolean = profile.methodSource == MethodSource.FORCED_OVER_3B

    /** Đã chọn "Theo lợi nhuận" và còn trong thời gian khóa 2 năm. */
    fun isLockedByChoice(profile: TaxProfile, year: Int): Boolean =
        profile.methodSource == MethodSource.CHOSEN &&
            profile.pitMethod == PitMethod.PROFIT_BASED &&
            (profile.methodLockedUntilYear ?: 0) >= year

    /** Không đổi được phương pháp: bị ép hoặc đang khóa. */
    fun isMethodFixed(profile: TaxProfile, year: Int): Boolean = isForced(profile) || isLockedByChoice(profile, year)

    /** Đổi từ "Theo %" sang "Theo lợi nhuận" mới phải xác nhận (khóa hai năm). */
    fun needsSwitchConfirm(original: PitMethod, chosen: PitMethod): Boolean =
        original == PitMethod.REVENUE_PERCENT && chosen == PitMethod.PROFIT_BASED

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
    @StringRes val methodErrorRes: Int? = null,
    @StringRes val priorErrorRes: Int? = null,
    @StringRes val locationErrorRes: Int? = null,
    @StringRes val startDateErrorRes: Int? = null,
    val isSaving: Boolean = false,
    val showSwitchConfirm: Boolean = false,
    val showDiscardConfirm: Boolean = false
) {
    val canView: Boolean get() = access.canView
    val canManage: Boolean get() = access.canManage
    val isReadOnly: Boolean get() = access.isReadOnly
    val noPermission: Boolean get() = access.permissionsLoaded && !access.canView

    val writeEnabled: Boolean get() = canManage && !isReadOnly && isOnline

    /** Chỉ người có tax.manage sửa được; tax.view thấy mọi ô khóa. */
    val editable: Boolean get() = canManage

    val methodFixed: Boolean get() = profile?.let { TaxProfileRules.isMethodFixed(it, year) } == true

    /** Có thay đổi so với bản đã tải; hồ sơ bị ép theo lợi nhuận mà đang lưu "Theo %" cũng tính là cần lưu (METHOD_CONFLICT). */
    val isDirty: Boolean
        get() {
            val p = profile ?: return false
            val d = draft ?: return false
            val conflict = TaxProfileRules.isForced(p) && p.pitMethod != PitMethod.PROFIT_BASED
            return conflict || d != TaxProfileRules.draftOf(p)
        }

    val hasFieldError: Boolean
        get() = methodErrorRes != null || priorErrorRes != null || locationErrorRes != null || startDateErrorRes != null

    /** Giá trị lạ từ máy chủ: chặn nút Lưu (xem [TaxProfileRules.hasUnknownEnum]). */
    val hasUnknownEnum: Boolean
        get() {
            val p = profile ?: return false
            val d = draft ?: return false
            return TaxProfileRules.hasUnknownEnum(p, d)
        }

    val canSave: Boolean get() = editable && writeEnabled && isDirty && !hasFieldError && !hasUnknownEnum && !isSaving

    /** Thẻ tạm nộp chỉ có nghĩa khi tính theo lợi nhuận. */
    val showProvisional: Boolean get() = draft?.pitMethod == PitMethod.PROFIT_BASED

    /** Người chỉ có tax.view và hồ sơ chưa lập: hiện dòng "chưa có hồ sơ" thay form. */
    val viewOnlyEmpty: Boolean get() = !canManage && profile?.exists == false
}

sealed interface TaxProfileUiEvent {
    data object OnRetry : TaxProfileUiEvent
    data class OnConnectivityChanged(val online: Boolean) : TaxProfileUiEvent
    data class OnMethodSelected(val method: PitMethod) : TaxProfileUiEvent
    data class OnPriorRevenueChanged(val value: String) : TaxProfileUiEvent
    data class OnStartDateChanged(val date: VnDate?) : TaxProfileUiEvent
    data class OnLocationChanged(val value: String) : TaxProfileUiEvent
    data class OnProvisionalModeSelected(val mode: ProvisionalMode) : TaxProfileUiEvent
    data class OnPitReductionChanged(val enabled: Boolean) : TaxProfileUiEvent
    data object OnSaveClick : TaxProfileUiEvent
    data object OnConfirmSwitch : TaxProfileUiEvent
    data object OnDismissSwitch : TaxProfileUiEvent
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

package com.pos.tax.reconciliation.ui.feature.tax.einvoice

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceDocStatus
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceMissingRules
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceStatus
import com.pos.tax.reconciliation.domain.model.tax.OutboxState
import com.pos.tax.reconciliation.domain.model.tax.RegistrationStatus
import com.pos.tax.reconciliation.domain.model.tax.TaxWarning
import com.pos.tax.reconciliation.domain.model.tax.WarningSeverity
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.feature.cashbook.apiError
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.missing.QuickRange
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.missing.defaultRange
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.missing.quickRangeOf
import com.pos.tax.reconciliation.ui.feature.tax.overview.TaxOverviewUiEvent
import com.pos.tax.reconciliation.ui.feature.tax.overview.einvoiceWarningEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hàm thuần của màn hóa đơn điện tử: rút gọn mã, lần thử tiếp theo, thẻ nghĩa vụ, ánh xạ lỗi, khoảng ngày. */
class EinvoiceSupportTest {

    private val now = IsoDate.toMillis("2026-10-28T03:00:00Z")!!

    @Test
    fun `rut gon giua chi ap dung voi chuoi dai hon gioi han`() {
        assertEquals("ABC", shortenMiddle("ABC"))
        val long = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        val short = shortenMiddle(long)
        assertEquals(TECH_CODE_MAX, short.length)
        assertTrue(short.startsWith("0123456789AB"))
        assertTrue(short.endsWith("XYZ"))
        assertTrue(short.contains("…"))
    }

    @Test
    fun `tong mau trang thai theo nghia, trang thai la la trung tinh`() {
        assertEquals(ChipTone.Warning, einvoiceTone(EinvoiceDocStatus.PENDING))
        assertEquals(ChipTone.Success, einvoiceTone(EinvoiceDocStatus.ISSUED))
        assertEquals(ChipTone.Error, einvoiceTone(EinvoiceDocStatus.FAILED))
        assertEquals(ChipTone.Neutral, einvoiceTone(EinvoiceDocStatus.CANCELLED))
        assertEquals(ChipTone.Neutral, einvoiceTone(EinvoiceDocStatus.fromCode("SOMETHING_NEW")))
    }

    @Test
    fun `lan thu tiep theo trong tuong lai thi hien gio, qua khu thi sap thu lai`() {
        assertEquals(NextAttempt.At("2026-10-28T04:00:00Z"), nextAttemptOf(einvoice(nextAttemptAt = "2026-10-28T04:00:00Z"), now))
        assertEquals(NextAttempt.Soon, nextAttemptOf(einvoice(nextAttemptAt = "2026-10-28T02:00:00Z"), now))
        assertEquals(NextAttempt.Soon, nextAttemptOf(einvoice(nextAttemptAt = null), now))
    }

    @Test
    fun `dang gui thi khong hien gio, khong co luot gui thi khong co lan thu tiep`() {
        assertEquals(NextAttempt.Sending, nextAttemptOf(einvoice(outboxState = OutboxState.SENDING), now))
        assertEquals(NextAttempt.None, nextAttemptOf(einvoice(status = EinvoiceDocStatus.FAILED, outboxState = null, nextAttemptAt = null), now))
    }

    @Test
    fun `the nghia vu chon theo overdue cua may chu, khong tu so ngay`() {
        // Hạn đã qua nhưng máy chủ nói chưa quá hạn: vẫn chỉ là "cần đăng ký".
        val late = registration(overdue = false, deadline = VnDate(2020, 1, 1))
        assertEquals(RegistrationNotice.Required(VnDate(2020, 1, 1)), registrationNoticeOf(late))
        assertEquals(RegistrationNotice.Overdue(VnDate(2027, 1, 30)), registrationNoticeOf(registration(overdue = true)))
    }

    @Test
    fun `the nghia vu theo trang thai dang ky`() {
        assertEquals(RegistrationNotice.Rejected("Sai MST"), registrationNoticeOf(registration(RegistrationStatus.REJECTED, message = "Sai MST")))
        assertEquals(RegistrationNotice.Accepted, registrationNoticeOf(registration(RegistrationStatus.ACCEPTED, obligation = EinvoiceStatus.REGISTERED)))
        assertEquals(RegistrationNotice.None, registrationNoticeOf(registration(obligation = EinvoiceStatus.NOT_REQUIRED)))
        assertEquals(RegistrationNotice.None, registrationNoticeOf(registration(obligation = null)))
        assertTrue(RegistrationNotice.Overdue(null).needsAction())
        assertFalse(RegistrationNotice.Accepted.needsAction())
        assertFalse(RegistrationNotice.None.needsAction())
    }

    @Test
    fun `loi thu lai anh xa theo ma may chu`() {
        assertEquals(RetryError.NotRegistered, apiError("EINVOICE_NOT_REGISTERED", 422).toRetryError())
        assertEquals(RetryError.NotAllowed, apiError("EINVOICE_RETRY_NOT_ALLOWED", 409).toRetryError())
        assertEquals(RetryError.NotFound, apiError("NOT_FOUND", 404).toRetryError())
        assertEquals(RetryError.PermissionDenied, apiError("PERMISSION_DENIED", 403).toRetryError())
        assertEquals(RetryError.Network, AppError.Network().toRetryError())
        assertEquals(RetryError.Generic, apiError("INTERNAL", 500).toRetryError())
    }

    @Test
    fun `loi dang ky anh xa theo ma may chu`() {
        assertEquals(RegisterError.TaxCodeRequired, apiError("TAX_CODE_REQUIRED", 422).toRegisterError())
        assertEquals(RegisterError.TaxCodeTaken, apiError("TAX_CODE_TAKEN", 409).toRegisterError())
        assertEquals(RegisterError.ProviderUnavailable, apiError("EINVOICE_PROVIDER_UNAVAILABLE", 503).toRegisterError())
        assertEquals(RegisterError.InvalidFormat, apiError("VALIDATION_FAILED", 400).toRegisterError())
        assertEquals(RegisterError.Network, AppError.Network().toRegisterError())
        assertEquals(RegisterError.Generic, apiError("X", 500).toRegisterError())
    }

    @Test
    fun `khoang ngay toi da 366 ngay theo may chu va khong dao nguoc`() {
        val from = VnDate(2026, 1, 1)
        assertTrue(EinvoiceMissingRules.isValid(from, from))
        assertTrue(EinvoiceMissingRules.isValid(from, from.plusDays(366)))
        assertFalse(EinvoiceMissingRules.isValid(from, from.plusDays(367)))
        assertTrue(EinvoiceMissingRules.isTooLong(from, from.plusDays(367)))
        assertFalse(EinvoiceMissingRules.isValid(from.plusDays(1), from))
    }

    @Test
    fun `khoang ngay nhanh theo hom nay gio Viet Nam`() {
        val today = VnDate(2026, 11, 19)
        assertEquals(VnDate(2026, 1, 1) to today, quickRangeOf(QuickRange.Year, today))
        assertEquals(VnDate(2026, 10, 1) to today, quickRangeOf(QuickRange.Quarter, today))
        assertEquals(VnDate(2026, 10, 21) to today, quickRangeOf(QuickRange.Last30Days, today))
        assertEquals(VnDate(2026, 1, 1) to VnDate(2026, 2, 10), quickRangeOf(QuickRange.Year, VnDate(2026, 2, 10)))
    }

    @Test
    fun `khoang ngay mac dinh la 01 01 den hom nay, nam cu den 31 12`() {
        val today = VnDate(2026, 11, 19)
        assertEquals(VnDate(2026, 1, 1) to today, defaultRange(null, today))
        assertEquals(VnDate(2026, 1, 1) to today, defaultRange(0, today))
        assertEquals(VnDate(2025, 1, 1) to VnDate(2025, 12, 31), defaultRange(2025, today))
        // Năm tương lai: khoảng không được vượt hôm nay nên thu về đúng một ngày.
        assertEquals(today to today, defaultRange(2027, today))
    }

    @Test
    fun `canh bao cua S1 dan toi man dung, ma khac khong cham duoc`() {
        assertEquals(TaxOverviewUiEvent.OnOpenEinvoiceMissing, einvoiceWarningEvent("EINVOICE_MISSING"))
        assertEquals(TaxOverviewUiEvent.OnOpenEinvoices(), einvoiceWarningEvent("EINVOICE_REGISTRATION_REQUIRED"))
        assertEquals(TaxOverviewUiEvent.OnOpenEinvoices(), einvoiceWarningEvent("EINVOICE_REGISTRATION_OVERDUE"))
        assertNull(einvoiceWarningEvent("NEAR_PCT_MAX"))
    }

    @Test
    fun `so hoa don chua phat hanh lay tu params count cua canh bao`() {
        val w = TaxWarning("EINVOICE_MISSING", WarningSeverity.WARNING, null, mapOf("count" to "3"))
        assertEquals(3, missingCountOf(listOf(w)))
        assertNull(missingCountOf(emptyList()))
        assertNull(missingCountOf(listOf(w.copy(params = emptyMap()))))
    }
}

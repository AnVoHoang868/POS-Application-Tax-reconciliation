package com.pos.tax.reconciliation.ui.feature.tax.einvoice

import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.share.safeEinvoiceFileName
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceDocStatus
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceFileKind
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceOutbox
import com.pos.tax.reconciliation.domain.model.tax.MismatchReason
import com.pos.tax.reconciliation.domain.model.tax.OutboxState
import com.pos.tax.reconciliation.domain.model.tax.SepaySetup
import com.pos.tax.reconciliation.domain.model.tax.SetupStatus
import com.pos.tax.reconciliation.domain.model.tax.SuspendedReason
import com.pos.tax.reconciliation.ui.feature.cashbook.apiError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hàm thuần của luồng SePay: giai đoạn hóa đơn, ánh xạ lỗi theo mã, quy tắc hiện ô nhập khóa, tên tệp an toàn. */
class EinvoiceSepaySupportTest {

    @Test
    fun `POLLING la dang cho SePay, status van la PENDING`() {
        val e = einvoice(outboxState = OutboxState.POLLING)
        assertEquals(EinvoiceStage.Polling, einvoiceStageOf(e))
        assertEquals(EinvoiceDocStatus.PENDING, e.status)
        assertEquals(R.string.m11_einv_stage_polling, EinvoiceStage.Polling.labelRes())
    }

    @Test
    fun `UNKNOWN hoac OUTCOME_UNKNOWN la chua xac nhan duoc ket qua`() {
        assertEquals(EinvoiceStage.OutcomeUnknown, einvoiceStageOf(einvoice(outboxState = OutboxState.UNKNOWN)))
        val byCode = einvoice(status = EinvoiceDocStatus.PENDING, outboxState = null).copy(errorCode = "OUTCOME_UNKNOWN")
        assertEquals(EinvoiceStage.OutcomeUnknown, einvoiceStageOf(byCode))
        // Đã phát hành thì không còn là "chưa xác nhận" dù mã lỗi cũ còn đó.
        assertNull(einvoiceStageOf(byCode.copy(status = EinvoiceDocStatus.ISSUED)))
    }

    @Test
    fun `FAILED kem PROVIDER_FAILED la SePay bao loi, FAILED thuong khong co giai doan`() {
        val failed = einvoice(status = EinvoiceDocStatus.FAILED, outboxState = null)
        assertNull(einvoiceStageOf(failed))
        assertEquals(EinvoiceStage.ProviderFailed, einvoiceStageOf(failed.copy(errorCode = "PROVIDER_FAILED")))
    }

    @Test
    fun `nhan trang thai hang doi cho moi gia tri, ma la ve khong co luot gui`() {
        assertEquals(R.string.m11_einv_outbox_polling, outboxStateRes(OutboxState.POLLING))
        assertEquals(R.string.m11_einv_outbox_unknown, outboxStateRes(OutboxState.UNKNOWN))
        assertEquals(R.string.m11_einv_outbox_done, outboxStateRes(OutboxState.DONE))
        assertEquals(R.string.m11_einv_outbox_dead, outboxStateRes(OutboxState.DEAD))
        assertEquals(R.string.m11_einv_outbox_none, outboxStateRes("NEW_STATE"))
        assertEquals(R.string.m11_einv_outbox_none, outboxStateRes(null))
    }

    @Test
    fun `chua xac nhan ket qua thi khong co lan thu tiep theo`() {
        val e = einvoice(outboxState = OutboxState.UNKNOWN)
        assertEquals(NextAttempt.None, nextAttemptOf(e, 0))
    }

    @Test
    fun `loi nhap khoa anh xa theo ma may chu`() {
        fun map(code: String, status: Int = 422) = apiError(code, status).toSetupError()
        assertEquals(SetupError.CredentialsInvalid, map("EINVOICE_CREDENTIALS_INVALID"))
        assertEquals(SetupError.AccountTaken, map("EINVOICE_PROVIDER_ACCOUNT_TAKEN", 409))
        assertEquals(SetupError.CredentialsRequired, map("EINVOICE_CREDENTIALS_REQUIRED"))
        assertEquals(SetupError.NotSepay, map("EINVOICE_PROVIDER_NOT_SEPAY"))
        assertEquals(SetupError.TaxCodeRequired, map("TAX_CODE_REQUIRED"))
        assertEquals(SetupError.HttpsRequired, map("EINVOICE_HTTPS_REQUIRED", 400))
        assertEquals(SetupError.ProviderUnavailable, map("EINVOICE_PROVIDER_UNAVAILABLE", 503))
        assertEquals(SetupError.Generic, map("SOMETHING_ELSE"))
        assertEquals(SetupError.Network, AppError.Network().toSetupError())
        assertEquals(R.string.m11_sepay_err_credentials_invalid, SetupError.CredentialsInvalid.messageRes())
        assertEquals(R.string.m11_sepay_err_https, SetupError.HttpsRequired.messageRes())
    }

    @Test
    fun `loi gui lai va tai tep anh xa theo ma`() {
        assertEquals(RetryError.OutcomeUnknown, apiError("EINVOICE_OUTCOME_UNKNOWN", 409).toRetryError())
        assertEquals(RetryError.ProviderUnavailable, apiError("EINVOICE_PROVIDER_UNAVAILABLE", 503).toRetryError())
        assertEquals(RetryError.NotAllowed, apiError("EINVOICE_RETRY_NOT_ALLOWED", 409).toRetryError())
        assertEquals(FileError.Unavailable, apiError("EINVOICE_FILE_UNAVAILABLE", 409).toFileError())
        assertEquals(FileError.ProviderUnavailable, apiError("EINVOICE_PROVIDER_UNAVAILABLE", 503).toFileError())
        assertEquals(FileError.Network, AppError.Network().toFileError())
        assertEquals(FileError.Timeout, AppError.Network(isTimeout = true).toFileError())
        assertEquals(R.string.m11_einv_err_timeout, FileError.Timeout.messageRes())
        assertEquals(R.string.m11_einv_err_network, FileError.Network.messageRes())
        assertEquals(FileError.Generic, apiError("X", 500).toFileError())
    }

    @Test
    fun `o nhap khoa chi hien khi chua ket noi, bi tu choi hoac khoa bi thu hoi`() {
        assertTrue(SepaySetup(SetupStatus.NOT_CONNECTED).allowsCredentialEntry())
        assertTrue(SepaySetup(SetupStatus.REJECTED, credentialsSaved = true).allowsCredentialEntry())
        assertTrue(SepaySetup(SetupStatus.SUSPENDED, SuspendedReason.INVALID_CREDENTIALS, credentialsSaved = true).allowsCredentialEntry())
        assertFalse(SepaySetup(SetupStatus.SUSPENDED, SuspendedReason.QUOTA_EXHAUSTED, credentialsSaved = true).allowsCredentialEntry())
        assertFalse(SepaySetup(SetupStatus.READY, credentialsSaved = true).allowsCredentialEntry())
        assertFalse(SepaySetup(SetupStatus.WAITING_TAX_APPROVAL, credentialsSaved = true).allowsCredentialEntry())
        assertFalse(SepaySetup(SetupStatus.NEEDS_SELECTION, credentialsSaved = true).allowsCredentialEntry())
    }

    @Test
    fun `chi mo lien ket https`() {
        assertEquals("https://sepay.vn/a", safeSetupUrl(" https://sepay.vn/a "))
        assertNull(safeSetupUrl("http://sepay.vn/a"))
        assertNull(safeSetupUrl("javascript:alert(1)"))
        assertNull(safeSetupUrl("intent://x#Intent;end"))
        assertNull(safeSetupUrl(null))
    }

    @Test
    fun `moi ly do tam ngung co huong dan rieng, thieu thi dung cau chung`() {
        assertEquals(R.string.m11_sepay_susp_quota, SuspendedReason.QUOTA_EXHAUSTED.messageRes())
        assertEquals(R.string.m11_sepay_susp_tax_code_mismatch, SuspendedReason.TAX_CODE_MISMATCH.messageRes())
        assertEquals(R.string.m11_sepay_susp_unknown, (null as SuspendedReason?).messageRes())
        assertEquals(R.string.m11_sepay_susp_unknown, SuspendedReason.UNKNOWN.messageRes())
    }

    @Test
    fun `ten tep tai ve bi lam sach va dung duoi`() {
        assertEquals("HD-001.pdf", safeEinvoiceFileName("HD-001.pdf", EinvoiceFileKind.PDF))
        assertEquals("hoadon.xml", safeEinvoiceFileName(null, EinvoiceFileKind.XML))
        assertEquals("passwd.pdf", safeEinvoiceFileName("../../etc/passwd", EinvoiceFileKind.PDF))
        assertEquals("a_b.xml", safeEinvoiceFileName("a b", EinvoiceFileKind.XML))
        assertEquals("x.pdf", safeEinvoiceFileName("C:\\tmp\\x", EinvoiceFileKind.PDF))
        assertTrue(safeEinvoiceFileName("a".repeat(500), EinvoiceFileKind.PDF).length <= 84)
    }

    @Test
    fun `tam ngung co du tam ma backend that, moi ma mot chuoi rieng, ma la roi ve cau chung`() {
        val codes = listOf(
            "QUOTA_EXHAUSTED", "BILLING_UNPAID", "REGISTRATION_INCOMPLETE", "NOT_TAX_APPROVED",
            "INVALID_CREDENTIALS", "SERIES_EXPIRED", "ACCOUNT_NOT_FOUND", "TAX_CODE_MISMATCH"
        )
        val resources = codes.map { code ->
            val reason = SuspendedReason.fromCode(code)
            assertEquals(code, reason.code)
            reason.messageRes()
        }
        assertEquals(codes.size, resources.toSet().size)
        assertFalse(resources.contains(R.string.m11_sepay_susp_unknown))
        assertEquals(SuspendedReason.UNKNOWN, SuspendedReason.fromCode("QUOTA"))
        assertEquals(SuspendedReason.UNKNOWN, SuspendedReason.fromCode("SOMETHING_NEW"))
        assertEquals(SuspendedReason.UNKNOWN, SuspendedReason.fromCode(null))
        assertEquals(R.string.m11_sepay_susp_unknown, SuspendedReason.fromCode("SOMETHING_NEW").messageRes())
    }

    @Test
    fun `UNKNOWN chi hien banner khong tu gui lai, bo goi y tu thu va canh bao qua han`() {
        val e = einvoice(outboxState = OutboxState.UNKNOWN, warning = "EINVOICE_MISSING")
        val n = retryNoticesOf(e, 0L)
        assertTrue(n.outcomeUnknown)
        assertFalse(n.autoRetryHint)
        assertFalse(n.overdue)
    }

    @Test
    fun `FAILED con luot tu thu thi hien goi y tu thu, het luot thi khong hien`() {
        val scheduled = einvoice(status = EinvoiceDocStatus.FAILED, outboxState = OutboxState.PENDING, nextAttemptAt = "2999-01-01T00:00:00Z")
        val a = retryNoticesOf(scheduled, 0L)
        assertTrue(a.autoRetryHint)
        assertFalse(a.outcomeUnknown)
        assertTrue(nextAttemptOf(scheduled, 0L) is NextAttempt.At)

        val dead = einvoice(status = EinvoiceDocStatus.FAILED, outboxState = OutboxState.DEAD, warning = "EINVOICE_MISSING")
        val b = retryNoticesOf(dead, 0L)
        assertFalse(b.autoRetryHint)
        assertFalse(b.outcomeUnknown)
        assertTrue(b.overdue)
        assertEquals(NextAttempt.None, nextAttemptOf(dead, 0L))

        assertFalse(retryNoticesOf(einvoice(status = EinvoiceDocStatus.FAILED, outboxState = null), 0L).autoRetryHint)
    }

    @Test
    fun `lich su gui co nhan tieng Viet, ma la tra null de hien nguyen ma`() {
        assertEquals(R.string.m11_einv_op_issue, outboxOperationRes("ISSUE"))
        assertEquals(R.string.m11_einv_op_adjust, outboxOperationRes("ADJUST"))
        assertNull(outboxOperationRes("FUTURE_OP"))
        assertEquals(R.string.m11_einv_outbox_polling, outboxHistoryStateRes("POLLING"))
        assertEquals(R.string.m11_einv_outbox_done, outboxHistoryStateRes("DONE"))
        assertNull(outboxHistoryStateRes("FUTURE_STATE"))
    }

    @Test
    fun `nhan SePay chi khi nha cung cap la SEPAY`() {
        assertTrue(isSepayProvider("SEPAY"))
        assertFalse(isSepayProvider("MOCK"))
        assertFalse(isSepayProvider(null))
        assertFalse(isSepayProvider(""))
        assertEquals(R.string.m11_recon_provider_amount, providerAmountLabelRes("SEPAY"))
        assertEquals(R.string.m11_recon_provider_amount_neutral, providerAmountLabelRes("MOCK"))
        assertEquals(R.string.m11_recon_provider_amount_neutral, providerAmountLabelRes(null))
        assertEquals(R.string.m11_sepay_msg_ready, SetupStatus.READY.messageRes("SEPAY"))
        assertEquals(R.string.m11_sepay_msg_ready_neutral, SetupStatus.READY.messageRes("MOCK"))
        assertEquals(R.string.m11_sepay_msg_waiting, SetupStatus.WAITING_TAX_APPROVAL.messageRes("MOCK"))
    }

    @Test
    fun `O-1 chip qua han an khi UNKNOWN, van hien khi FAILED het luot`() {
        val unknown = einvoice(outboxState = OutboxState.UNKNOWN, warning = "EINVOICE_MISSING")
        assertTrue(unknown.isOverdueIssue)
        assertFalse(showOverdueChip(unknown))
        val byCode = einvoice(status = EinvoiceDocStatus.FAILED, outboxState = null, warning = "EINVOICE_MISSING").copy(errorCode = "OUTCOME_UNKNOWN")
        assertFalse(showOverdueChip(byCode))
        val dead = einvoice(status = EinvoiceDocStatus.FAILED, outboxState = OutboxState.DEAD, warning = "EINVOICE_MISSING")
        assertTrue(showOverdueChip(dead))
        assertFalse(showOverdueChip(einvoice(outboxState = OutboxState.PENDING)))
    }

    @Test
    fun `O-2 so lan thu hien thi khong nho hon so luot trong lich su`() {
        fun row(n: Int) = EinvoiceOutbox("o$n", "ISSUE", "DEAD", n, null, null, null)
        val failed = einvoice(status = EinvoiceDocStatus.FAILED, outboxState = OutboxState.DEAD).copy(attempt = 0)
        assertEquals(1, displayAttemptOf(failed, listOf(row(1))))
        assertEquals(0, displayAttemptOf(failed, emptyList()))
        assertEquals(5, displayAttemptOf(failed.copy(attempt = 5), listOf(row(1), row(2))))
    }

    @Test
    fun `O-3 chip chi co tren SePay theo nha cung cap`() {
        assertEquals(R.string.m11_recon_reason_provider_only, MismatchReason.PROVIDER_ONLY.labelRes("SEPAY"))
        assertEquals(R.string.m11_recon_reason_provider_only_neutral, MismatchReason.PROVIDER_ONLY.labelRes("MOCK"))
        assertEquals(R.string.m11_recon_reason_provider_only_neutral, MismatchReason.PROVIDER_ONLY.labelRes(null))
        assertEquals(R.string.m11_recon_reason_amount, MismatchReason.AMOUNT_MISMATCH.labelRes("MOCK"))
    }
}

package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.tax.DeclarationFilter
import com.pos.tax.reconciliation.domain.model.tax.DeclarationPage
import com.pos.tax.reconciliation.domain.model.tax.DeclarationSpecParams
import com.pos.tax.reconciliation.domain.model.tax.DraftResult
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceDetail
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceFilter
import com.pos.tax.reconciliation.domain.model.tax.EinvoicePage
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceRegistration
import com.pos.tax.reconciliation.domain.model.tax.MissingReport
import com.pos.tax.reconciliation.domain.model.tax.RetryAction
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.ExportedTaxFile
import com.pos.tax.reconciliation.domain.model.tax.ManualInputs
import com.pos.tax.reconciliation.domain.model.tax.TaxDeclaration
import com.pos.tax.reconciliation.domain.model.tax.TaxProfile
import com.pos.tax.reconciliation.domain.model.tax.TaxProfileUpdate
import com.pos.tax.reconciliation.domain.model.tax.TaxSummary

/** M11 thuế hộ kinh doanh. Chỉ online, không đệm Room (tiền, tờ khai không được đệm). */
interface TaxRepository {
    suspend fun summary(year: Int): AppResult<TaxSummary>

    suspend fun profile(year: Int): AppResult<TaxProfile>

    /** PUT thay toàn bộ hồ sơ (cần tax.manage). */
    suspend fun saveProfile(year: Int, update: TaxProfileUpdate): AppResult<TaxProfile>

    /** `cursor` là chuỗi mờ của máy chủ. */
    suspend fun declarations(filter: DeclarationFilter, cursor: String?): AppResult<DeclarationPage>

    suspend fun declaration(id: String): AppResult<TaxDeclaration>

    /** Tính thử, không lưu (cần tax.view hoặc tax.manage). `manual` chỉ có nghĩa với quyết toán. */
    suspend fun previewDeclaration(spec: DeclarationSpecParams, manual: ManualInputs?): AppResult<TaxDeclaration>

    /** Tạo bản nháp (201) hoặc tính lại bản nháp đang có (200); cần tax.manage. */
    suspend fun createDeclaration(spec: DeclarationSpecParams, manual: ManualInputs?): AppResult<DraftResult>

    /** Chốt bản nháp với `inputs_hash` của bản đang xem; gửi lại cùng hash là an toàn (máy chủ trả kết quả cũ). */
    suspend fun finalizeDeclaration(id: String, inputsHash: String): AppResult<TaxDeclaration>

    /** Lập bản bổ sung (bản nháp amendment_no + 1) từ bản mới nhất đã chốt. */
    suspend fun amendDeclaration(id: String): AppResult<TaxDeclaration>

    /** Ghi nhận đã nộp; `submittedAtIso` là ISO-8601 UTC. */
    suspend fun markSubmitted(id: String, submittedAtIso: String, submissionRef: String): AppResult<TaxDeclaration>

    /** Bảng đối chiếu .xlsx (không phải mẫu nộp thuế). */
    suspend fun exportDeclaration(id: String): AppResult<ExportedTaxFile>
    /** Danh sách hóa đơn điện tử theo bộ lọc; `cursor` là chuỗi mờ của máy chủ. */
    suspend fun einvoices(filter: EinvoiceFilter, cursor: String?): AppResult<EinvoicePage>

    suspend fun einvoice(id: String): AppResult<EinvoiceDetail>

    /** Gửi lại hóa đơn chờ hoặc lỗi; cần tax.manage. */
    suspend fun retryEinvoice(id: String): AppResult<RetryAction>

    suspend fun missingEinvoices(from: VnDate, to: VnDate): AppResult<MissingReport>

    suspend fun einvoiceRegistration(): AppResult<EinvoiceRegistration>

    /** Đăng ký hóa đơn điện tử với nhà cung cấp; cần tax.manage. */
    suspend fun registerEinvoice(): AppResult<EinvoiceRegistration>
}

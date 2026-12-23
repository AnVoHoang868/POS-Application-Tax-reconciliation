package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.tax.AccountSelection
import com.pos.tax.reconciliation.domain.model.tax.Book
import com.pos.tax.reconciliation.domain.model.tax.NoticeHalf
import com.pos.tax.reconciliation.domain.model.tax.DeclarationFilter
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceFile
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceFileKind
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceUsage
import com.pos.tax.reconciliation.domain.model.tax.ProviderAccounts
import com.pos.tax.reconciliation.domain.model.tax.ReconciliationReport
import com.pos.tax.reconciliation.domain.model.tax.DeclarationPage
import com.pos.tax.reconciliation.domain.model.tax.DeclarationSpecParams
import com.pos.tax.reconciliation.domain.model.tax.DraftResult
import com.pos.tax.reconciliation.domain.model.pos.BuyerParams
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

    /** `word` = true: tờ khai quý theo mẫu 01/CNKD (.docx); false: bảng đối chiếu .xlsx (không phải mẫu nộp thuế); `pitReduction` = true: Mẫu số 01 giảm thuế TNCN của quý (.docx). */
    suspend fun exportDeclaration(
        id: String, word: Boolean, pitReduction: Boolean = false, overpaidAction: String? = null, half: Int? = null
    ): AppResult<ExportedTaxFile>

    /** Tổng số thuế nộp thừa của năm (đồng) cho thông báo năm; 0 nếu không có. */
    suspend fun declarationOverpaid(id: String): AppResult<Long>
    /** Các thông báo nửa năm của hộ mới ra kinh doanh (Nghị định 68 Điều 9 khoản 1); rỗng nếu không áp dụng. */
    suspend fun noticeHalves(id: String): AppResult<List<NoticeHalf>>
    /** Danh sách hóa đơn điện tử theo bộ lọc; `cursor` là chuỗi mờ của máy chủ. */
    suspend fun einvoices(filter: EinvoiceFilter, cursor: String?): AppResult<EinvoicePage>

    suspend fun einvoice(id: String): AppResult<EinvoiceDetail>

    /** Gửi lại hóa đơn chờ hoặc lỗi; cần tax.manage. */
    suspend fun retryEinvoice(id: String): AppResult<RetryAction>

    /** Lập hóa đơn thay thế [id] bằng hóa đơn mới [replacementId] (UUIDv7); [buyer] null là giữ người mua của đơn bán. */
    suspend fun replaceEinvoice(id: String, replacementId: String, buyer: BuyerParams?): AppResult<EinvoiceDetail>

    /** Lập hóa đơn điều chỉnh thông tin người mua (số tiền 0); [adjustmentId] là mã chống lặp do máy khách sinh. */
    suspend fun adjustInfoEinvoice(id: String, adjustmentId: String, buyer: BuyerParams, note: String): AppResult<EinvoiceDetail>

    suspend fun missingEinvoices(from: VnDate, to: VnDate): AppResult<MissingReport>

    suspend fun einvoiceRegistration(): AppResult<EinvoiceRegistration>

    /** Đăng ký hóa đơn điện tử với nhà cung cấp; cần tax.manage. */
    suspend fun registerEinvoice(): AppResult<EinvoiceRegistration>

    /** SePay: nhập khóa (cần tax.manage). Khóa chỉ đi qua lời gọi này, không lưu ở đâu. */
    suspend fun saveEinvoiceCredentials(clientId: String, clientSecret: String): AppResult<EinvoiceRegistration>

    suspend fun deleteEinvoiceCredentials(): AppResult<EinvoiceRegistration>

    /** SePay: chọn tài khoản, mẫu và ký hiệu. */
    suspend fun selectEinvoiceAccount(selection: AccountSelection): AppResult<EinvoiceRegistration>

    suspend fun einvoiceProviderAccounts(): AppResult<ProviderAccounts>

    suspend fun einvoiceUsage(): AppResult<EinvoiceUsage>

    suspend fun einvoiceReconciliation(taxYear: Int, quarter: Int): AppResult<ReconciliationReport>

    /** Tải PDF hoặc XML của hóa đơn đã phát hành. */
    suspend fun downloadEinvoiceFile(id: String, kind: EinvoiceFileKind): AppResult<EinvoiceFile>

    /** A book (S1A, S2A) for the period; `limit` caps the JSON rows. */
    suspend fun book(code: String, from: VnDate, to: VnDate, limit: Int): AppResult<Book>

    /** The same book as an .xlsx file. */
    suspend fun exportBook(code: String, from: VnDate, to: VnDate): AppResult<ExportedTaxFile>
}

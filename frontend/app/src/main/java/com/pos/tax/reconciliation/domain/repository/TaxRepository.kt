package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.tax.DeclarationFilter
import com.pos.tax.reconciliation.domain.model.tax.DeclarationPage
import com.pos.tax.reconciliation.domain.model.tax.DeclarationSpecParams
import com.pos.tax.reconciliation.domain.model.tax.DraftResult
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
}

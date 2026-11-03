package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.LongReadTimeout
import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.network.safeApiCallOptional
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.SaveMappingRequestDto
import com.pos.tax.reconciliation.domain.model.reconciliation.SaveMappingParams
import com.pos.tax.reconciliation.domain.model.reconciliation.SavedColumnMapping
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementMappingJson
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.data.remote.api.OneShotRequestBody
import com.pos.tax.reconciliation.data.remote.api.ReconciliationApiService
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportPreview
import com.pos.tax.reconciliation.domain.model.reconciliation.PreviewImportParams
import com.pos.tax.reconciliation.domain.repository.StatementImportRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StatementImportRepositoryImpl @Inject constructor(
    private val api: ReconciliationApiService
) : StatementImportRepository {

    override suspend fun preview(params: PreviewImportParams): AppResult<ImportPreview> = send(params, dryRun = true)

    override suspend fun commit(params: PreviewImportParams): AppResult<ImportPreview> = send(params, dryRun = false)

    override suspend fun savedMapping(accountId: String): AppResult<SavedColumnMapping?> =
        safeApiCallOptional { api.importMapping(accountId) }.map { it?.toDomain() }

    override suspend fun saveMapping(params: SaveMappingParams): AppResult<SavedColumnMapping> =
        safeApiCall {
            api.saveImportMapping(SaveMappingRequestDto(params.accountId, StatementMappingJson.toMap(params.mappingJson)))
        }.map { it.toDomain() }

    private suspend fun send(params: PreviewImportParams, dryRun: Boolean): AppResult<ImportPreview> {
        val file = File(params.file.path)
        if (!file.isFile) return AppResult.Failure(AppError.Unknown(java.io.FileNotFoundException()))
        val body = withContext(Dispatchers.IO) { buildBody(params, file, dryRun) }
        return safeApiCall { api.importStatement(body, LongReadTimeout.Import) }
            .map { it.toDomain(params.importBatchId, params.accountId) }
    }

    /**
     * Tên phần tệp là tên trung tính (`statement.xlsx`/`statement.csv`): máy chủ nhận dạng theo nội dung, còn tên thật của
     * tệp có thể chứa tên người nên không gửi đi. `dry_run` luôn được đặt tường minh. `import_batch_id` giữ nguyên cho
     * xem trước, ghi và mọi lần thử lại.
     */
    private fun buildBody(params: PreviewImportParams, file: File, dryRun: Boolean): OneShotRequestBody {
        val format = params.file.format
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", "statement.${format.extension}", file.asRequestBody(format.mimeType.toMediaType()))
            .addFormDataPart("account_id", params.accountId)
            .addFormDataPart("import_batch_id", params.importBatchId)
            .addFormDataPart("dry_run", dryRun.toString())
            .apply { params.mappingJson?.let { addFormDataPart("mapping", it) } }
            .build()
        return OneShotRequestBody(multipart)
    }
}

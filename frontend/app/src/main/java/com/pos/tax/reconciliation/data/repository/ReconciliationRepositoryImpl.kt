package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.network.safeApiCallNullable
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.data.remote.api.ReconciliationApiService
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ColumnMappingDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ImportMappingRequestDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.toDomain
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.toDto
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.reconciliation.BankTransaction
import com.pos.tax.reconciliation.domain.model.reconciliation.ColumnMapping
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportRequest
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportSummary
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDashboard
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDetail
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconListFilter
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolveParams
import com.pos.tax.reconciliation.domain.model.reconciliation.UnverifiedPage
import com.pos.tax.reconciliation.domain.repository.ReconciliationRepository
import com.squareup.moshi.Moshi
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReconciliationRepositoryImpl @Inject constructor(
    private val api: ReconciliationApiService,
    private val moshi: Moshi
) : ReconciliationRepository {

    override suspend fun dashboard(): AppResult<ReconDashboard> =
        safeApiCall { api.dashboard() }.map { it.toDomain() }

    override suspend fun list(filter: ReconListFilter, cursor: String?, limit: Int): AppResult<PagedResult<BankTransaction>> =
        safeApiCall {
            api.list(filter.processingStatus?.code, filter.result?.code, filter.accountId, limit, cursor)
        }.map { page -> PagedResult(page.items.map { it.toDomain() }, page.nextCursor, null) }

    override suspend fun unverified(cursor: String?, limit: Int): AppResult<UnverifiedPage> =
        safeApiCall { api.unverified(limit, cursor) }.map { it.toDomain() }

    override suspend fun detail(id: String): AppResult<ReconDetail> =
        safeApiCall { api.detail(id) }.map { it.toDomain() }

    override suspend fun resolve(id: String, params: ResolveParams): AppResult<ReconDetail> =
        safeApiCall { api.resolve(id, params.toDto()) }.map { it.toDomain() }

    override suspend fun importStatement(request: ImportRequest): AppResult<ImportSummary> {
        val text = "text/plain".toMediaType()
        val mappingJson = moshi.adapter(ColumnMappingDto::class.java).toJson(request.mapping.toDto())
        val file = MultipartBody.Part.createFormData(
            "file", request.fileName, request.fileBytes.toRequestBody("application/octet-stream".toMediaType())
        )
        return safeApiCall {
            api.importStatement(
                file = file,
                importBatchId = request.importBatchId.toRequestBody(text),
                accountId = request.accountId.toRequestBody(text),
                mapping = mappingJson.toRequestBody(text),
                dryRun = request.dryRun.toString().toRequestBody(text)
            )
        }.map { it.toDomain() }
    }

    override suspend fun getMapping(accountId: String): AppResult<ColumnMapping?> =
        safeApiCallNullable { api.getMapping(accountId) }.map { it?.toDomain() }

    override suspend fun saveMapping(accountId: String, mapping: ColumnMapping): AppResult<ColumnMapping> =
        safeApiCall { api.saveMapping(ImportMappingRequestDto(accountId, mapping.toDto())) }.map { it.toDomain() }
}

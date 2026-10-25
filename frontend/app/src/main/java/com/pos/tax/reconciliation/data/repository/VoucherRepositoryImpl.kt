package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.network.safeApiCallNoContent
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.data.remote.api.VoucherApiService
import com.pos.tax.reconciliation.data.remote.dto.voucher.VoucherCreateDto
import com.pos.tax.reconciliation.data.remote.dto.voucher.VoucherValidateRequestDto
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.voucher.AvailableVoucher
import com.pos.tax.reconciliation.domain.model.voucher.DiscountType
import com.pos.tax.reconciliation.domain.model.voucher.Voucher
import com.pos.tax.reconciliation.domain.model.voucher.VoucherCheck
import com.pos.tax.reconciliation.domain.model.voucher.VoucherFilter
import com.pos.tax.reconciliation.domain.model.voucher.VoucherForm
import com.pos.tax.reconciliation.domain.model.voucher.VoucherStatus
import com.pos.tax.reconciliation.domain.repository.VoucherRepository
import com.squareup.moshi.Moshi
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody

@Singleton
class VoucherRepositoryImpl @Inject constructor(
    private val api: VoucherApiService,
    private val moshi: Moshi
) : VoucherRepository {

    /** PATCH gửi đủ các trường của form, kể cả null: null nghĩa là bỏ giới hạn đó. */
    private fun jsonBody(fields: Map<String, Any?>): RequestBody =
        moshi.adapter(Map::class.java).serializeNulls().toJson(fields)
            .toRequestBody("application/json; charset=utf-8".toMediaType())


    override suspend fun list(filter: VoucherFilter, cursor: String?): AppResult<PagedResult<Voucher>> =
        safeApiCall {
            api.list(
                status = filter.status?.code,
                query = filter.query.trim().takeIf { it.isNotEmpty() },
                cursor = cursor
            )
        }.map { page -> PagedResult(page.items.map { it.toDomain() }, page.nextCursor, page.total) }

    override suspend fun get(id: String): AppResult<Voucher> =
        safeApiCall { api.get(id) }.map { it.toDomain() }

    override suspend fun create(form: VoucherForm): AppResult<Voucher> {
        val dto = VoucherCreateDto(
            code = form.code.trim().uppercase(),
            name = form.name?.trim()?.takeIf { it.isNotEmpty() },
            discountType = form.discountType.code,
            discountValue = form.discountValue,
            maxDiscountAmount = if (form.discountType == DiscountType.PERCENT) form.maxDiscountAmount else null,
            minOrderAmount = form.minOrderAmount,
            usageLimit = form.usageLimit,
            perCustomerLimit = form.perCustomerLimit,
            startDate = form.startDate,
            endDate = form.endDate
        )
        return safeApiCall { api.create(dto) }.map { it.toDomain() }
    }

    override suspend fun update(id: String, form: VoucherForm): AppResult<Voucher> {
        val percent = form.discountType == DiscountType.PERCENT
        val body = jsonBody(
            mapOf(
                "code" to form.code.trim().uppercase(),
                "name" to form.name?.trim()?.takeIf { it.isNotEmpty() },
                "discount_type" to form.discountType.code,
                "discount_value" to form.discountValue,
                "max_discount_amount" to if (percent) form.maxDiscountAmount else null,
                "min_order_amount" to form.minOrderAmount,
                "usage_limit" to form.usageLimit,
                "per_customer_limit" to form.perCustomerLimit,
                "start_date" to form.startDate,
                "end_date" to form.endDate
            )
        )
        return safeApiCall { api.update(id, body) }.map { it.toDomain() }
    }

    override suspend fun setStatus(id: String, status: VoucherStatus): AppResult<Voucher> {
        require(status != VoucherStatus.EXPIRED) { "EXPIRED được tính từ ngày kết thúc, không đặt thủ công" }
        return safeApiCall { api.update(id, jsonBody(mapOf("status" to status.code))) }.map { it.toDomain() }
    }

    override suspend fun delete(id: String): AppResult<Unit> = safeApiCallNoContent { api.delete(id) }

    override suspend fun available(orderAmount: Long, customerId: String?): AppResult<List<AvailableVoucher>> =
        safeApiCall { api.available(orderAmount, customerId) }.map { list -> list.map { it.toDomain() } }

    override suspend fun validate(
        code: String,
        orderAmount: Long,
        customerId: String?
    ): AppResult<VoucherCheck> =
        safeApiCall {
            api.validate(VoucherValidateRequestDto(code.trim().uppercase(), orderAmount, customerId))
        }.map { it.toDomain() }
}

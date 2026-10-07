package com.pos.tax.reconciliation.data.remote.dto.product

import com.pos.tax.reconciliation.domain.model.product.ProductForm
import com.squareup.moshi.JsonWriter
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer

/**
 * Thân PATCH /products/{id} dựng tay: máy chủ chỉ xóa mã vạch / danh mục khi nhận `null` tường minh,
 * còn Moshi mặc định bỏ trường null nên không dùng DTO ở đây.
 * Không gửi product_type (bị khóa sau khi tạo) và không gửi tồn kho.
 */
object ProductPatchBody {

    fun fromForm(form: ProductForm): RequestBody = build(
        linkedMapOf(
            "sku" to form.sku,
            "barcode" to form.barcode,
            "name" to form.name,
            "unit" to form.unit,
            "selling_price" to form.sellingPrice,
            "purchase_price" to form.purchasePrice,
            "min_stock_alert" to form.minStockAlert,
            "tax_category_code" to form.taxCategoryCode,
            "track_warranty" to form.trackWarranty,
            "warranty_days" to form.warrantyDays,
            "track_expiry" to form.trackExpiry,
            "category_id" to form.categoryId,
            "business_status" to form.businessStatus.value
        ).filter { (key, value) ->
            // sku / unit / tax_category_code null = không đổi; barcode và category_id null = xóa.
            value != null || key == "barcode" || key == "category_id"
        }
    )

    fun build(fields: Map<String, Any?>): RequestBody {
        val buffer = Buffer()
        JsonWriter.of(buffer).use { writer ->
            writer.serializeNulls = true
            writer.beginObject()
            for ((key, value) in fields) {
                writer.name(key)
                when (value) {
                    null -> writer.nullValue()
                    is Boolean -> writer.value(value)
                    is Int -> writer.value(value.toLong())
                    is Long -> writer.value(value)
                    is Double -> writer.value(value)
                    is Number -> writer.value(value)
                    else -> writer.value(value.toString())
                }
            }
            writer.endObject()
        }
        return buffer.readUtf8().toRequestBody("application/json; charset=utf-8".toMediaType())
    }
}

package com.pos.tax.reconciliation.ui.feature.tax.declaration

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R

/**
 * Tên ngành theo mã của engine thuế (DISTRIBUTION...) hoặc mã nhóm ngành của sản phẩm (DISTRIBUTION_GOODS...),
 * dùng lại chuỗi `m2_tax_*`. Mã lạ trả null để giao diện hiện nguyên mã, không đoán.
 */
@StringRes
fun industryNameRes(code: String): Int? = when (code) {
    "DISTRIBUTION", "DISTRIBUTION_GOODS" -> R.string.m2_tax_distribution_goods
    "SERVICES_CONSTRUCTION" -> R.string.m2_tax_services_construction
    "MANUFACTURING_TRANSPORT" -> R.string.m2_tax_manufacturing_transport
    "OTHER_ACTIVITIES" -> R.string.m2_tax_other_activities
    else -> null
}

package com.pos.tax.reconciliation.ui.feature.products

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R

/**
 * Nhóm ngành thuế cố định theo TT40/2021 (khớp bảng tax_categories của máy chủ). `supported = false`: máy chủ chưa tính thuế
 * tự động cho nhóm này (khớp `supported_v1` của bộ luật thuế), nên form tạo sản phẩm không cho chọn.
 */
data class TaxGroup(val code: String, @StringRes val labelRes: Int, val supported: Boolean = true)

val TaxGroups = listOf(
    TaxGroup("DISTRIBUTION_GOODS", R.string.m2_tax_distribution_goods),
    TaxGroup("SERVICES_CONSTRUCTION", R.string.m2_tax_services_construction, supported = false),
    TaxGroup("MANUFACTURING_TRANSPORT", R.string.m2_tax_manufacturing_transport, supported = false),
    TaxGroup("OTHER_ACTIVITIES", R.string.m2_tax_other_activities, supported = false)
)

@StringRes
fun taxGroupLabelRes(code: String): Int =
    TaxGroups.firstOrNull { it.code == code }?.labelRes ?: R.string.m2_tax_other_activities

package com.pos.tax.reconciliation.ui.feature.products

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R

/** Nhóm ngành thuế cố định theo TT40/2021 (khớp bảng tax_categories của máy chủ). */
data class TaxGroup(val code: String, @StringRes val labelRes: Int)

val TaxGroups = listOf(
    TaxGroup("DISTRIBUTION_GOODS", R.string.m2_tax_distribution_goods),
    TaxGroup("SERVICES_CONSTRUCTION", R.string.m2_tax_services_construction),
    TaxGroup("MANUFACTURING_TRANSPORT", R.string.m2_tax_manufacturing_transport),
    TaxGroup("OTHER_ACTIVITIES", R.string.m2_tax_other_activities)
)

@StringRes
fun taxGroupLabelRes(code: String): Int =
    TaxGroups.firstOrNull { it.code == code }?.labelRes ?: R.string.m2_tax_other_activities

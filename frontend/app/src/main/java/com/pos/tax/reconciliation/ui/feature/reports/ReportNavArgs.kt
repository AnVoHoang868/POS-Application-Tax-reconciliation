package com.pos.tax.reconciliation.ui.feature.reports

// Navigation arguments of the report sub screens. They land in the screen's SavedStateHandle under the same names.

/** The period (`yyyy-MM-dd`, Vietnam time); also the keys the screen saves a changed period under. */
const val ARG_FROM = "from"
const val ARG_TO = "to"

/** The product behind the invoice list of the product drill-down, and its name for the title. */
const val ARG_PRODUCT_ID = "productId"
const val ARG_PRODUCT_NAME = "productName"

package com.pos.tax.reconciliation.domain.model.returns

data class ReturnFilter(
    val status: ReturnStatus? = null,
    val invoiceId: String? = null,
    /** YYYY-MM-DD theo giờ Việt Nam. */
    val fromDate: String? = null,
    val toDate: String? = null
)

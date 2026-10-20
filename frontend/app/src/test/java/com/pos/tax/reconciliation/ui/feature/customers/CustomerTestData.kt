package com.pos.tax.reconciliation.ui.feature.customers

import com.pos.tax.reconciliation.domain.model.customer.Customer

fun sampleCustomer(id: String, name: String = "Khách $id", active: Boolean = true) = Customer(
    id = id, name = name, phone = "0981234567", email = null, address = null, note = null,
    loyaltyPoints = 5, isActive = active
)

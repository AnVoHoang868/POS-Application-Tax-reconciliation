package com.pos.tax.reconciliation.data.remote.dto.store

import org.junit.Assert.assertEquals
import org.junit.Test

class StoreDtosMappingTest {

    @Test
    fun `StoreDto maps to domain Store correctly`() {
        val dto = StoreDto(
            id = "store-100",
            name = "Cửa hàng A",
            taxCode = "0101234567",
            businessType = "RETAIL",
            defaultTaxCategoryCode = "V08",
            taxFilingPeriod = "QUARTER",
            phone = "0901234567",
            email = "admin@store.vn",
            address = "123 Hang Bong, Ha Noi",
            status = "ACTIVE"
        )

        val store = dto.toDomain()

        assertEquals("store-100", store.id)
        assertEquals("Cửa hàng A", store.name)
        assertEquals("0101234567", store.taxCode)
        assertEquals("RETAIL", store.businessType)
        assertEquals("QUARTER", store.taxFilingPeriod)
        assertEquals("0901234567", store.phone)
        assertEquals("admin@store.vn", store.email)
        assertEquals("123 Hang Bong, Ha Noi", store.address)
    }
}

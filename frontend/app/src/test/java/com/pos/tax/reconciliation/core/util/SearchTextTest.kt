package com.pos.tax.reconciliation.core.util

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchTextTest {
    @Test fun `bo dau va chu thuong`() = assertEquals("dien thoai samsung", "Điện Thoại SAMSUNG".toSearchKey())
    @Test fun `chu d gach ngang thanh d`() = assertEquals("duong", "Đường".toSearchKey())
    @Test fun `gon khoang trang`() = assertEquals("a b", "  a   b ".toSearchKey())
}

package com.pos.tax.reconciliation.domain.model.pos

import com.pos.tax.reconciliation.domain.model.product.CatalogProduct

/** Thao tác thuần trên giỏ hàng, không đổi danh sách gốc. */
object CartOps {

    /**
     * Thêm hàng không cần serial: cộng dồn vào dòng cùng sản phẩm (chưa sửa giá). Hàng có bảo hành phải
     * qua [addSerialUnit] vì mỗi đơn vị một dòng.
     */
    fun addProduct(items: List<CartItem>, product: CatalogProduct, quantity: Double, newLineId: () -> String): List<CartItem> {
        require(!product.trackWarranty) { "Hàng có bảo hành phải thêm từng đơn vị kèm serial." }
        val index = items.indexOfFirst { it.product.id == product.id && it.priceOverride == null }
        return if (index >= 0) {
            items.toMutableList().also { it[index] = it[index].copy(quantity = it[index].quantity + quantity) }
        } else {
            items + CartItem(newLineId(), product, quantity)
        }
    }

    /** Thêm một đơn vị hàng có bảo hành với [serial] (đã cắt khoảng trắng). */
    fun addSerialUnit(items: List<CartItem>, product: CatalogProduct, serial: String, newLineId: () -> String): List<CartItem> =
        items + CartItem(newLineId(), product, quantity = 1.0, serial = serial.trim())

    /** Serial đã có trong giỏ cho cùng sản phẩm (không phân biệt hoa thường). */
    fun hasSerial(items: List<CartItem>, productId: String, serial: String): Boolean =
        items.any { it.product.id == productId && it.serial.equals(serial.trim(), ignoreCase = true) }

    fun setQuantity(items: List<CartItem>, lineId: String, quantity: Double): List<CartItem> =
        if (quantity <= 0.0) remove(items, lineId)
        else items.map { if (it.lineId == lineId && !it.requiresSerial) it.copy(quantity = quantity) else it }

    fun remove(items: List<CartItem>, lineId: String): List<CartItem> = items.filterNot { it.lineId == lineId }

    fun setPriceOverride(items: List<CartItem>, lineId: String, override: PriceOverride?): List<CartItem> =
        items.map { if (it.lineId == lineId) it.copy(priceOverride = override) else it }
}

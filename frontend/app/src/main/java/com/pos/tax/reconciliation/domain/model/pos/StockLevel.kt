package com.pos.tax.reconciliation.domain.model.pos

import com.pos.tax.reconciliation.domain.model.product.CatalogProduct
import java.math.BigDecimal

/**
 * Tồn bán được của một sản phẩm theo máy chủ (`GET /pos/stock`): đã trừ lô hết hạn, combo tính theo số bộ trọn.
 * `sellable = null` là không giới hạn (dịch vụ). Chỉ để hiển thị và chặn sớm; chốt đơn vẫn do máy chủ kiểm.
 */
data class StockLevel(val productId: String, val sellable: BigDecimal?) {
    val isOut: Boolean get() = sellable != null && sellable.signum() <= 0
}

/** Một sản phẩm trong giỏ cần nhiều hơn số còn bán được. */
data class StockShortage(val product: CatalogProduct, val requested: BigDecimal, val available: BigDecimal)

/** Phép so giỏ hàng với tồn bán được, thuần (không gọi mạng). */
object CartStock {

    /** Tổng số lượng của từng sản phẩm trong giỏ (hàng có serial là nhiều dòng một đơn vị). */
    fun requested(items: List<CartItem>): Map<String, BigDecimal> =
        items.groupBy { it.product.id }.mapValues { (_, lines) ->
            lines.fold(BigDecimal.ZERO) { sum, line -> sum + BigDecimal.valueOf(line.quantity) }
        }

    /**
     * Sản phẩm trong giỏ vượt tồn bán được; sản phẩm chưa có số tồn thì không xét (chốt đơn kiểm).
     * shortcut: combo và một thành phần của nó cùng trong giỏ dùng chung tồn mà chỉ máy chủ biết; trường hợp đó
     * chốt đơn vẫn từ chối, nâng cấp khi máy chủ có API kiểm cả giỏ.
     */
    fun shortages(items: List<CartItem>, levels: Map<String, StockLevel>): List<StockShortage> {
        val products = items.associate { it.product.id to it.product }
        return requested(items).mapNotNull { (productId, quantity) ->
            val available = levels[productId]?.sellable ?: return@mapNotNull null
            if (quantity > available) StockShortage(products.getValue(productId), quantity, available) else null
        }
    }

    /** Thiếu hụt nếu thêm [quantity] [product] vào giỏ; null khi đủ hàng hoặc chưa biết tồn. */
    fun shortageIfAdded(
        items: List<CartItem>,
        product: CatalogProduct,
        quantity: BigDecimal,
        level: StockLevel?
    ): StockShortage? {
        val available = level?.sellable ?: return null
        val total = (requested(items)[product.id] ?: BigDecimal.ZERO) + quantity
        return if (total > available) StockShortage(product, total, available) else null
    }
}

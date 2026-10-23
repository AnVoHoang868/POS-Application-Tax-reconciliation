package com.pos.tax.reconciliation.domain.model.pos

/** Khoản thanh toán đang soạn trên màn thanh toán. */
data class PaymentDraft(
    val id: String,
    val method: PaymentMethod,
    val accountId: String?,
    /** Số ghi nhận vào hóa đơn. */
    val amount: Long,
    /** Chỉ tiền mặt: số khách đưa. */
    val tenderedAmount: Long? = null
) {
    /** Tiền thừa trả khách (chỉ tiền mặt có nhập số khách đưa). */
    val change: Long
        get() = if (method == PaymentMethod.CASH && tenderedAmount != null) maxOf(0L, tenderedAmount - amount) else 0L
}

/** Quy tắc chia thanh toán đủ 100% (BR-POS-03). Không có đường nào để còn thiếu tiền. */
object PaymentPlanner {

    fun remaining(payable: Long, drafts: List<PaymentDraft>): Long = payable - drafts.sumOf { it.amount }

    /** Đủ khi tổng các khoản bằng đúng số phải trả, mọi khoản > 0 và đã chọn tài khoản. */
    fun isComplete(payable: Long, drafts: List<PaymentDraft>): Boolean =
        remaining(payable, drafts) == 0L && drafts.all { it.amount > 0 && it.accountId != null && isTenderedValid(it) } &&
            (payable == 0L || drafts.isNotEmpty())

    /** Tiền khách đưa (nếu nhập) phải không nhỏ hơn số ghi nhận. */
    fun isTenderedValid(draft: PaymentDraft): Boolean =
        draft.tenderedAmount == null || (draft.method == PaymentMethod.CASH && draft.tenderedAmount >= draft.amount)

    /** Có khoản chuyển khoản không: hóa đơn sẽ ở trạng thái chờ thanh toán (M5-R7). */
    fun willBePending(drafts: List<PaymentDraft>): Boolean = drafts.any { it.method.isTransfer }

    fun toParams(drafts: List<PaymentDraft>): List<PaymentParams> = drafts.map {
        PaymentParams(
            id = it.id,
            method = it.method,
            accountId = requireNotNull(it.accountId) { "Chưa chọn tài khoản nhận tiền." },
            amount = it.amount,
            tenderedAmount = it.tenderedAmount.takeIf { _ -> it.method == PaymentMethod.CASH }
        )
    }

    private val CASH_DENOMINATIONS = listOf(10_000L, 20_000L, 50_000L, 100_000L, 200_000L, 500_000L)
    private const val MAX_SUGGESTIONS = 4

    /** Gợi ý số tiền khách đưa: vừa đủ, rồi làm tròn lên theo các mệnh giá thường gặp. */
    fun cashSuggestions(amount: Long): List<Long> {
        if (amount <= 0) return emptyList()
        val rounded = CASH_DENOMINATIONS.map { d -> (amount + d - 1) / d * d }
        return (listOf(amount) + rounded).distinct().take(MAX_SUGGESTIONS)
    }
}

package com.pos.tax.reconciliation.ui.feature.vouchers

import com.pos.tax.reconciliation.domain.model.voucher.DiscountType
import com.pos.tax.reconciliation.domain.model.voucher.Voucher
import com.pos.tax.reconciliation.domain.model.voucher.VoucherStatus

fun sampleVoucher(
    id: String,
    status: VoucherStatus = VoucherStatus.ACTIVE,
    usedCount: Int = 0,
    type: DiscountType = DiscountType.PERCENT
) = Voucher(
    id = id, code = "CODE_$id", name = null, discountType = type,
    discountValue = 10, maxDiscountAmount = 50_000L, minOrderAmount = 100_000L,
    usageLimit = 100, perCustomerLimit = 1, usedCount = usedCount,
    startDate = "2026-10-01T00:00:00Z", endDate = "2026-12-31T16:59:59Z", status = status
)

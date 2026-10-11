package com.pos.tax.reconciliation.domain.usecase.product

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.util.UuidV7
import com.pos.tax.reconciliation.domain.model.product.Product
import com.pos.tax.reconciliation.domain.model.product.ProductForm
import com.pos.tax.reconciliation.domain.repository.ProductRepository
import javax.inject.Inject

class SaveProductUseCase @Inject constructor(private val repo: ProductRepository) {
    /** Tạo mới (id client UUIDv7, chống tạo trùng khi gửi lại) hoặc cập nhật theo [ProductForm.id]. */
    suspend operator fun invoke(form: ProductForm, isEdit: Boolean): AppResult<Product> =
        if (isEdit) repo.updateProduct(requireNotNull(form.id), form)
        else repo.createProduct(form.copy(id = form.id ?: UuidV7.generate()))
}

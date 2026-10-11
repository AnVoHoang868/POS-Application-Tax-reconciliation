package com.pos.tax.reconciliation.domain.usecase.product

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.product.ProductImage
import com.pos.tax.reconciliation.domain.repository.ProductRepository
import java.io.File
import javax.inject.Inject

class UploadProductImageUseCase @Inject constructor(private val repo: ProductRepository) {
    suspend operator fun invoke(productId: String, file: File): AppResult<ProductImage> =
        repo.uploadImage(productId, file)
}

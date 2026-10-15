package com.pos.tax.reconciliation.ui.feature.products.form

import android.net.Uri
import com.pos.tax.reconciliation.domain.model.product.Category
import com.pos.tax.reconciliation.domain.model.product.ProductType

const val MAX_PRODUCT_IMAGES = 5

/** Ảnh trong biểu mẫu: [model] là URL (đã có trên máy chủ) hoặc File (chờ tải lên khi tạo mới). */
data class FormImage(
    val key: String,
    val model: Any,
    val remoteId: String? = null,
    val isPrimary: Boolean = false
)

data class ProductFormErrors(
    val name: String? = null,
    val barcode: String? = null,
    val sellingPrice: String? = null,
    val purchasePrice: String? = null,
    val minStock: String? = null,
    val warrantyDays: String? = null
)

/** Hộp thoại thêm nhanh danh mục ngay trong form sản phẩm. */
data class NewCategoryDraft(
    val name: String = "",
    val error: String? = null,
    val isSaving: Boolean = false
)

data class ProductFormUiState(
    val isEdit: Boolean = false,
    val isLoading: Boolean = false,
    val loadError: String? = null,
    val canWrite: Boolean = false,
    val name: String = "",
    val barcode: String = "",
    val unit: String = "",
    val productType: ProductType = ProductType.GOODS,
    val categoryId: String? = null,
    val sellingPrice: String = "",
    val purchasePrice: String = "",
    val minStock: String = "",
    val taxCode: String = "DISTRIBUTION_GOODS",
    val trackWarranty: Boolean = false,
    val warrantyDays: String = "",
    val trackExpiry: Boolean = false,
    /** Tồn kho hiện tại và việc sản phẩm đã quản lý hạn dùng từ trước: chỉ để hiển thị khóa/xác nhận, không đổi logic lưu. */
    val stockQuantity: Double = 0.0,
    val hadTrackExpiry: Boolean = false,
    val onSale: Boolean = true,
    val categories: List<Category> = emptyList(),
    val images: List<FormImage> = emptyList(),
    val isSaving: Boolean = false,
    val isUploadingImage: Boolean = false,
    val errors: ProductFormErrors = ProductFormErrors(),
    val newCategory: NewCategoryDraft? = null
) {
    val isGoods: Boolean get() = productType == ProductType.GOODS
    val canAddImage: Boolean get() = images.size < MAX_PRODUCT_IMAGES && !isUploadingImage
}

sealed interface ProductFormUiEvent {
    data object OnRetryLoad : ProductFormUiEvent
    data class OnNameChanged(val value: String) : ProductFormUiEvent
    data class OnBarcodeScanned(val value: String) : ProductFormUiEvent
    data class OnBarcodeChanged(val value: String) : ProductFormUiEvent
    data class OnUnitChanged(val value: String) : ProductFormUiEvent
    data class OnTypeChanged(val type: ProductType) : ProductFormUiEvent
    data class OnCategoryChanged(val categoryId: String?) : ProductFormUiEvent
    data class OnSellingPriceChanged(val value: String) : ProductFormUiEvent
    data class OnPurchasePriceChanged(val value: String) : ProductFormUiEvent
    data class OnMinStockChanged(val value: String) : ProductFormUiEvent
    data class OnTaxCodeChanged(val code: String) : ProductFormUiEvent
    data class OnTrackWarrantyChanged(val value: Boolean) : ProductFormUiEvent
    data class OnWarrantyDaysChanged(val value: String) : ProductFormUiEvent
    data class OnTrackExpiryChanged(val value: Boolean) : ProductFormUiEvent
    data class OnOnSaleChanged(val value: Boolean) : ProductFormUiEvent
    data class OnImagePicked(val uri: Uri) : ProductFormUiEvent
    data class OnRemoveImage(val image: FormImage) : ProductFormUiEvent
    data object OnAddCategoryClick : ProductFormUiEvent
    data class OnNewCategoryNameChanged(val value: String) : ProductFormUiEvent
    data object OnSubmitNewCategory : ProductFormUiEvent
    data object OnDismissNewCategory : ProductFormUiEvent
    data object OnSubmit : ProductFormUiEvent
}

sealed interface ProductFormUiEffect {
    data class ShowToast(val message: String) : ProductFormUiEffect
    /** [openComboEditor] = true khi vừa tạo combo: chuyển sang bước chọn thành phần. */
    data class Saved(val productId: String, val openComboEditor: Boolean) : ProductFormUiEffect
}

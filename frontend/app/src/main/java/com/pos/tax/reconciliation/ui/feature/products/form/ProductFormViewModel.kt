package com.pos.tax.reconciliation.ui.feature.products.form

import com.pos.tax.reconciliation.domain.usecase.product.SaveCategoryUseCase
import com.pos.tax.reconciliation.core.result.displayMessage
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.apiCode
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.UuidV7
import com.pos.tax.reconciliation.domain.model.product.BusinessStatus
import com.pos.tax.reconciliation.domain.model.product.Product
import com.pos.tax.reconciliation.domain.model.product.ProductForm
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.domain.usecase.product.DeleteProductImageUseCase
import com.pos.tax.reconciliation.domain.usecase.product.GetCategoriesUseCase
import com.pos.tax.reconciliation.domain.usecase.product.GetProductUseCase
import com.pos.tax.reconciliation.domain.usecase.product.SaveProductUseCase
import com.pos.tax.reconciliation.domain.usecase.product.UploadProductImageUseCase
import com.pos.tax.reconciliation.ui.feature.products.formatQuantity
import com.pos.tax.reconciliation.ui.feature.products.parseQuantity
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

const val ARG_PRODUCT_ID = "productId"
const val ARG_BARCODE = "barcode"
const val KEY_SCANNED_BARCODE = "scanned_barcode"

@HiltViewModel
class ProductFormViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val permissionChecker: PermissionChecker,
    private val getProduct: GetProductUseCase,
    private val getCategories: GetCategoriesUseCase,
    private val saveCategory: SaveCategoryUseCase,
    private val saveProduct: SaveProductUseCase,
    private val uploadImage: UploadProductImageUseCase,
    private val deleteImage: DeleteProductImageUseCase,
    private val imageProcessor: ProductImageProcessor
) : ViewModel() {

    private val editingId: String? = savedStateHandle.get<String>(ARG_PRODUCT_ID)?.takeIf { it.isNotBlank() }

    /** Id tạo sẵn một lần ở máy khách: gửi lại sau lỗi mạng không tạo ra sản phẩm thứ hai. */
    private val newId: String = UuidV7.generate()

    private val _uiState = MutableStateFlow(
        ProductFormUiState(
            isEdit = editingId != null,
            isLoading = editingId != null,
            canWrite = permissionChecker.has(Permissions.PRODUCT_WRITE),
            barcode = savedStateHandle.get<String>(ARG_BARCODE).orEmpty()
        )
    )
    val uiState: StateFlow<ProductFormUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canWrite = permissionChecker.has(Permissions.PRODUCT_WRITE)) }
    }

    private val _uiEffect = Channel<ProductFormUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        loadCategories()
        editingId?.let { loadProduct(it) }
    }

    fun onEvent(event: ProductFormUiEvent) {
        when (event) {
            ProductFormUiEvent.OnRetryLoad -> editingId?.let { loadProduct(it) }
            is ProductFormUiEvent.OnNameChanged -> change { it.copy(name = event.value, errors = it.errors.copy(name = null)) }
            is ProductFormUiEvent.OnBarcodeScanned -> change { it.copy(barcode = event.value.trim(), errors = it.errors.copy(barcode = null)) }
            is ProductFormUiEvent.OnBarcodeChanged -> change { it.copy(barcode = event.value, errors = it.errors.copy(barcode = null)) }
            is ProductFormUiEvent.OnUnitChanged -> change { it.copy(unit = event.value) }
            is ProductFormUiEvent.OnTypeChanged -> changeType(event.type)
            is ProductFormUiEvent.OnCategoryChanged -> change { it.copy(categoryId = event.categoryId) }
            is ProductFormUiEvent.OnSellingPriceChanged -> change {
                it.copy(sellingPrice = event.value.filter(Char::isDigit), errors = it.errors.copy(sellingPrice = null))
            }
            is ProductFormUiEvent.OnPurchasePriceChanged -> change {
                it.copy(purchasePrice = event.value.filter(Char::isDigit), errors = it.errors.copy(purchasePrice = null))
            }
            is ProductFormUiEvent.OnMinStockChanged -> change {
                it.copy(minStock = event.value.filter { c -> c.isDigit() || c == '.' || c == ',' }, errors = it.errors.copy(minStock = null))
            }
            is ProductFormUiEvent.OnTaxCodeChanged -> change { it.copy(taxCode = event.code) }
            is ProductFormUiEvent.OnTrackWarrantyChanged -> change {
                it.copy(trackWarranty = event.value, errors = it.errors.copy(warrantyDays = null))
            }
            is ProductFormUiEvent.OnWarrantyDaysChanged -> change {
                it.copy(warrantyDays = event.value.filter(Char::isDigit), errors = it.errors.copy(warrantyDays = null))
            }
            is ProductFormUiEvent.OnTrackExpiryChanged -> change { it.copy(trackExpiry = event.value) }
            is ProductFormUiEvent.OnOnSaleChanged -> change { it.copy(onSale = event.value) }
            is ProductFormUiEvent.OnImagePicked -> handleImagePicked(event)
            is ProductFormUiEvent.OnRemoveImage -> removeImage(event.image)
            ProductFormUiEvent.OnAddCategoryClick -> change { it.copy(newCategory = NewCategoryDraft()) }
            is ProductFormUiEvent.OnNewCategoryNameChanged ->
                change { s -> s.newCategory?.let { s.copy(newCategory = it.copy(name = event.value, error = null)) } ?: s }
            ProductFormUiEvent.OnSubmitNewCategory -> submitNewCategory()
            ProductFormUiEvent.OnDismissNewCategory ->
                change { if (it.newCategory?.isSaving == true) it else it.copy(newCategory = null) }
            ProductFormUiEvent.OnSubmit -> submit()
        }
    }

    private fun change(transform: (ProductFormUiState) -> ProductFormUiState) = _uiState.update(transform)

    private fun changeType(type: ProductType) {
        if (_uiState.value.isEdit) return // loại bị khóa sau khi tạo (PRODUCT_TYPE_LOCKED)
        change {
            it.copy(
                productType = type,
                taxCode = if (type == ProductType.SERVICE) "SERVICES_CONSTRUCTION" else "DISTRIBUTION_GOODS",
                trackExpiry = if (type == ProductType.GOODS) it.trackExpiry else false,
                trackWarranty = if (type == ProductType.GOODS) it.trackWarranty else false,
                warrantyDays = if (type == ProductType.GOODS) it.warrantyDays else "",
                purchasePrice = if (type == ProductType.GOODS) it.purchasePrice else "",
                minStock = if (type == ProductType.GOODS) it.minStock else ""
            )
        }
    }

    /** Tạo danh mục ngay trong form: thành công thì thêm vào danh sách và chọn luôn cho sản phẩm đang nhập. */
    private fun submitNewCategory() {
        val draft = _uiState.value.newCategory ?: return
        if (draft.isSaving) return
        val name = draft.name.trim()
        if (name.isEmpty()) {
            change { it.copy(newCategory = draft.copy(error = context.getString(R.string.m2_cat_name_required))) }
            return
        }
        viewModelScope.launch {
            change { it.copy(newCategory = draft.copy(isSaving = true, error = null)) }
            when (val result = saveCategory(null, name, null)) {
                is AppResult.Success -> {
                    val created = result.data
                    change {
                        it.copy(
                            categories = (it.categories + created).sortedBy { c -> c.name.lowercase() },
                            categoryId = created.id,
                            newCategory = null
                        )
                    }
                    toast(context.getString(R.string.ux_cat_created))
                }
                is AppResult.Failure -> {
                    val message = result.error.displayMessage
                    change { it.copy(newCategory = draft.copy(isSaving = false, error = message)) }
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun loadCategories() {
        viewModelScope.launch {
            val result = getCategories()
            if (result is AppResult.Success) {
                _uiState.update { it.copy(categories = result.data.filter { c -> c.isActive }) }
            }
        }
    }

    private fun loadProduct(id: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            when (val result = getProduct(id)) {
                is AppResult.Success -> _uiState.update { fill(it, result.data).copy(isLoading = false) }
                is AppResult.Failure -> _uiState.update { it.copy(isLoading = false, loadError = result.error.message) }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun fill(state: ProductFormUiState, p: Product) = state.copy(
        name = p.name,
        barcode = p.barcode.orEmpty(),
        unit = p.unit.orEmpty(),
        productType = p.productType,
        categoryId = p.categoryId,
        sellingPrice = p.sellingPrice.toString(),
        purchasePrice = p.purchasePrice?.toString().orEmpty(),
        minStock = if (p.minStockAlert > 0) formatQuantity(p.minStockAlert) else "",
        taxCode = p.taxCategoryCode.ifBlank { "DISTRIBUTION_GOODS" },
        trackWarranty = p.trackWarranty,
        warrantyDays = if (p.warrantyDays > 0) p.warrantyDays.toString() else "",
        trackExpiry = p.trackExpiry,
        stockQuantity = p.stockQuantity,
        hadTrackExpiry = p.trackExpiry,
        onSale = p.businessStatus == BusinessStatus.ON_SALE,
        images = p.images.map { FormImage(key = it.id, model = it.url, remoteId = it.id, isPrimary = it.isPrimary) }
    )

    // ---- Ảnh
    fun newCaptureUri(): android.net.Uri = imageProcessor.newCaptureUri()

    private fun handleImagePicked(event: ProductFormUiEvent.OnImagePicked) {
        if (!_uiState.value.canAddImage) {
            toast(context.getString(R.string.m2_image_limit))
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isUploadingImage = true) }
            val file = imageProcessor.prepare(event.uri)
            if (file == null) {
                _uiState.update { it.copy(isUploadingImage = false) }
                toast(context.getString(R.string.m2_image_failed))
                return@launch
            }
            val id = editingId
            if (id == null) {
                // Tạo mới: giữ ảnh tại máy, tải lên sau khi sản phẩm được tạo.
                _uiState.update {
                    it.copy(isUploadingImage = false, images = it.images + FormImage(key = file.name, model = file))
                }
            } else {
                when (val result = uploadImage(id, file)) {
                    is AppResult.Success -> {
                        val img = result.data
                        _uiState.update {
                            it.copy(
                                isUploadingImage = false,
                                images = it.images + FormImage(img.id, img.url, img.id, img.isPrimary)
                            )
                        }
                        toast(context.getString(R.string.m2_image_uploaded))
                    }
                    is AppResult.Failure -> {
                        _uiState.update { it.copy(isUploadingImage = false) }
                        toast(result.error.message)
                    }
                    AppResult.Loading -> Unit
                }
                file.delete()
            }
        }
    }

    private fun removeImage(image: FormImage) {
        val remote = image.remoteId
        val id = editingId
        if (remote == null || id == null) {
            (image.model as? File)?.delete()
            _uiState.update { s -> s.copy(images = s.images.filterNot { it.key == image.key }) }
            return
        }
        viewModelScope.launch {
            when (val result = deleteImage(id, remote)) {
                is AppResult.Success -> {
                    _uiState.update { s -> s.copy(images = s.images.filterNot { it.key == image.key }) }
                    toast(context.getString(R.string.m2_image_deleted))
                }
                is AppResult.Failure -> toast(result.error.message)
                AppResult.Loading -> Unit
            }
        }
    }

    // ---- Lưu
    private fun validate(s: ProductFormUiState): ProductFormErrors {
        val sell = s.sellingPrice.toLongOrNull()
        val purchase = s.purchasePrice.takeIf { it.isNotBlank() }?.toLongOrNull()
        return ProductFormErrors(
            name = if (s.name.isBlank()) context.getString(R.string.m2_form_error_name) else null,
            sellingPrice = if (sell == null) context.getString(R.string.m2_form_error_price) else if (sell <= 0) context.getString(R.string.m2_form_error_price_positive) else null,
            purchasePrice = if (s.purchasePrice.isNotBlank() && purchase == null) context.getString(R.string.m2_form_error_purchase_price) else null,
            minStock = if (s.minStock.isNotBlank() && parseQuantity(s.minStock) == null) context.getString(R.string.m2_form_error_min_stock) else null,
            warrantyDays = if (s.isGoods && s.trackWarranty && (s.warrantyDays.toIntOrNull() ?: 0) <= 0) context.getString(R.string.m2_form_error_warranty) else null
        )
    }

    private fun ProductFormErrors.hasError() =
        listOfNotNull(name, barcode, sellingPrice, purchasePrice, minStock, warrantyDays).isNotEmpty()

    private fun submit() {
        val s = _uiState.value
        if (s.isSaving || !s.canWrite) return
        val errors = validate(s)
        if (errors.hasError()) {
            _uiState.update { it.copy(errors = errors) }
            return
        }
        val form = ProductForm(
            id = if (s.isEdit) editingId else newId,
            barcode = s.barcode.trim().ifEmpty { null },
            name = s.name.trim(),
            unit = s.unit.trim().ifEmpty { null },
            productType = s.productType,
            sellingPrice = s.sellingPrice.toLong(),
            purchasePrice = s.purchasePrice.toLongOrNull() ?: 0L,
            minStockAlert = parseQuantity(s.minStock) ?: 0.0,
            taxCategoryCode = s.taxCode,
            // Dịch vụ và combo không có bảo hành / hạn dùng (BR-PRD-01); máy chủ từ chối nếu gửi bật.
            trackWarranty = s.isGoods && s.trackWarranty,
            warrantyDays = if (s.isGoods && s.trackWarranty) s.warrantyDays.toInt() else 0,
            trackExpiry = s.isGoods && s.trackExpiry,
            categoryId = s.categoryId,
            businessStatus = if (s.onSale) BusinessStatus.ON_SALE else BusinessStatus.STOP_SELLING
        )
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, errors = ProductFormErrors()) }
            when (val result = saveProduct(form, s.isEdit)) {
                is AppResult.Success -> onSaved(result.data, s)
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isSaving = false) }
                    when (result.error.apiCode) {
                        "BARCODE_ALREADY_USED" -> _uiState.update { it.copy(errors = it.errors.copy(barcode = result.error.message)) }
                        else -> toast(result.error.displayMessage)
                    }
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private suspend fun onSaved(product: Product, s: ProductFormUiState) {
        // Tạo mới: tải các ảnh đã chọn lên. Lỗi ảnh không làm mất sản phẩm vừa tạo.
        if (!s.isEdit) {
            var failure: String? = null
            s.images.mapNotNull { it.model as? File }.forEach { file ->
                val result = uploadImage(product.id, file)
                if (result is AppResult.Failure && failure == null) failure = result.error.message
                file.delete()
            }
            failure?.let { toast(it) }
        }
        _uiState.update { it.copy(isSaving = false) }
        _uiEffect.send(ProductFormUiEffect.Saved(product.id, openComboEditor = !s.isEdit && product.productType == ProductType.COMBO))
    }

    private fun toast(message: String) {
        _uiEffect.trySend(ProductFormUiEffect.ShowToast(message))
    }
}

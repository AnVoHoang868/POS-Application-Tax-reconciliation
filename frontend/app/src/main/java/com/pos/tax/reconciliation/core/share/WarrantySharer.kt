package com.pos.tax.reconciliation.core.share

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyItem
import com.pos.tax.reconciliation.domain.model.warranty.warrantyFileName
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Tạo ảnh thông tin bảo hành trong cache `warranty/` qua FileProvider và dựng intent chia sẻ (chỉ ảnh, không PDF). */
@Singleton
class WarrantySharer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val renderer: WarrantyCardRenderer
) {
    private val dir: File get() = File(context.cacheDir, "warranty").apply { mkdirs() }

    suspend fun create(item: WarrantyItem, options: WarrantyShareOptions): ReceiptFile = withContext(Dispatchers.IO) {
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, warrantyFileName(item.serial))
        renderer.writePng(item, options, file)
        ReceiptFile(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file), "image/png")
    }

    /** Xóa ảnh đã tạo (khi rời màn chi tiết hoặc đăng xuất). */
    fun clearFiles() {
        runCatching { File(context.cacheDir, "warranty").deleteRecursively() }
    }

    fun chooser(file: ReceiptFile): Intent = shareChooser(file, context.getString(R.string.m6_share_chooser_title))
}

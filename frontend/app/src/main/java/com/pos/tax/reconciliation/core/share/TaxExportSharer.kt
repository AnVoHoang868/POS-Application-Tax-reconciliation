package com.pos.tax.reconciliation.core.share

import android.content.Context
import androidx.core.content.FileProvider
import com.pos.tax.reconciliation.domain.model.tax.ExportedTaxFile
import com.pos.tax.reconciliation.domain.model.tax.SharedTaxFile
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Ghi bảng đối chiếu thuế vào `cacheDir/tax_export/` và mở bảng chia sẻ hệ thống (FileProvider). Không dùng
 * [ReceiptSharer] vì nó xóa sạch thư mục biên lai. Không ghi nội dung tệp ra log.
 */
@Singleton
open class TaxExportSharer @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val dir: File get() = File(context.cacheDir, DIR_NAME).apply { mkdirs() }

    /** Xóa các lần xuất cũ rồi ghi tệp mới; trả về URI dùng cho bảng chia sẻ (shareChooser). */
    open suspend fun save(file: ExportedTaxFile): SharedTaxFile = withContext(Dispatchers.IO) {
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, safeTaxExportFileName(file.fileName))
        target.writeBytes(file.bytes)
        SharedTaxFile(
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target).toString(),
            XLSX_MIME
        )
    }


    companion object {
        const val DIR_NAME = "tax_export"
        const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    }
}

/** Tên tệp an toàn: chỉ chữ, số và `-_.`, đuôi .xlsx, tối đa 80 ký tự; không cho `..` hay đường dẫn. */
fun safeTaxExportFileName(raw: String): String {
    val base = raw.substringAfterLast('/').substringAfterLast('\\')
        .map { if (it.isLetterOrDigit() || it == '-' || it == '_' || it == '.') it else '_' }
        .joinToString("")
        .replace("..", "_")
        .trim('.', '_')
        .take(80)
    val name = base.ifEmpty { "tokhai" }
    return if (name.endsWith(".xlsx", ignoreCase = true)) name else "$name.xlsx"
}

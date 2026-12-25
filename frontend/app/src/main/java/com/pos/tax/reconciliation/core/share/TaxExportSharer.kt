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
 * Ghi tệp thuế đã xuất (tờ khai Word hoặc bảng đối chiếu/sổ Excel) vào `cacheDir/tax_export/` và mở bảng chia sẻ hệ thống (FileProvider). Không dùng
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
            mimeOfTaxExport(target.name)
        )
    }


    /** Như [save] nhưng cho nhiều tệp một lần: chỉ xóa các lần xuất cũ một lần, rồi ghi tất cả. */
    open suspend fun saveAll(files: List<ExportedTaxFile>): List<SharedTaxFile> = withContext(Dispatchers.IO) {
        dir.listFiles()?.forEach { it.delete() }
        val used = mutableSetOf<String>()
        files.mapIndexed { index, file ->
            val name = safeTaxExportFileName(file.fileName).let { if (used.add(it)) it else "${index + 1}_$it" }
            val target = File(dir, name)
            target.writeBytes(file.bytes)
            SharedTaxFile(
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target).toString(),
                mimeOfTaxExport(target.name)
            )
        }
    }

    companion object {
        const val DIR_NAME = "tax_export"
        const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        const val DOCX_MIME = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    }
}

/** Loại MIME theo đuôi tệp đã làm sạch: .docx là Word, còn lại là Excel. */
fun mimeOfTaxExport(fileName: String): String =
    if (fileName.endsWith(".docx", ignoreCase = true)) TaxExportSharer.DOCX_MIME else TaxExportSharer.XLSX_MIME

/** Tên tệp an toàn: chỉ chữ, số và `-_.`, đuôi .docx hoặc .xlsx (mặc định .xlsx), tối đa 80 ký tự; không cho `..` hay đường dẫn. */
fun safeTaxExportFileName(raw: String): String {
    val base = raw.substringAfterLast('/').substringAfterLast('\\')
        .map { if (it.isLetterOrDigit() || it == '-' || it == '_' || it == '.') it else '_' }
        .joinToString("")
        .replace("..", "_")
        .trim('.', '_')
        .take(80)
    val name = base.ifEmpty { "tokhai" }
    return if (name.endsWith(".xlsx", ignoreCase = true) || name.endsWith(".docx", ignoreCase = true)) name else "$name.xlsx"
}

package com.pos.tax.reconciliation.core.share

import android.content.Context
import androidx.core.content.FileProvider
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceFile
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceFileKind
import com.pos.tax.reconciliation.domain.model.tax.SharedTaxFile
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Ghi PDF/XML hóa đơn điện tử vào `cacheDir/einvoice_files/` và trả URI FileProvider để mở bảng chia sẻ hệ thống.
 * Chỉ tệp lần tải gần nhất được giữ; thư mục bị xóa khi đăng xuất. Không ghi nội dung tệp ra log.
 */
@Singleton
open class EinvoiceFileSharer @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val dir: File get() = File(context.cacheDir, DIR_NAME).apply { mkdirs() }

    open suspend fun save(file: EinvoiceFile): SharedTaxFile = withContext(Dispatchers.IO) {
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, safeEinvoiceFileName(file.fileName, file.kind))
        target.writeBytes(file.bytes)
        SharedTaxFile(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target).toString(), file.kind.mime)
    }

    companion object {
        const val DIR_NAME = "einvoice_files"
    }
}

/**
 * Tên tệp an toàn: chỉ chữ, số và `-_.`, đuôi đúng loại tệp, tối đa 80 ký tự; không cho `..` hay đường dẫn.
 * Tên máy chủ trả là dữ liệu ngoài nên luôn được làm sạch.
 */
fun safeEinvoiceFileName(raw: String?, kind: EinvoiceFileKind): String {
    val base = (raw ?: "").substringAfterLast('/').substringAfterLast('\\')
        .map { if (it.isLetterOrDigit() || it == '-' || it == '_' || it == '.') it else '_' }
        .joinToString("")
        .replace("..", "_")
        .trim('.', '_')
        .take(80)
    val name = base.ifEmpty { "hoadon" }
    val suffix = ".${kind.extension}"
    return if (name.endsWith(suffix, ignoreCase = true)) name else name + suffix
}

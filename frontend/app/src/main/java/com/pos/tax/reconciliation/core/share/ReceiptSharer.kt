package com.pos.tax.reconciliation.core.share

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.pos.tax.reconciliation.domain.model.pos.Receipt
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

enum class ReceiptFormat(val extension: String, val mime: String) {
    IMAGE("png", "image/png"),
    PDF("pdf", "application/pdf")
}

/** Tệp biên lai đã tạo trong cache, kèm Uri để chia sẻ. */
data class ReceiptFile(val uri: Uri, val mime: String)

/** Tạo tệp biên lai (ảnh/PDF) trong thư mục cache và dựng intent chia sẻ. */
@Singleton
class ReceiptSharer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val renderer: ReceiptRenderer
) {
    private val dir: File get() = File(context.cacheDir, "receipts").apply { mkdirs() }

    suspend fun create(receipt: Receipt, format: ReceiptFormat): ReceiptFile = withContext(Dispatchers.IO) {
        // Dọn biên lai cũ để cache không phình ra.
        dir.listFiles()?.forEach { it.delete() }
        val safeCode = receipt.invoiceCode.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val file = File(dir, "$safeCode.${format.extension}")
        when (format) {
            ReceiptFormat.IMAGE -> renderer.writePng(receipt, file)
            ReceiptFormat.PDF -> renderer.writePdf(receipt, file)
        }
        ReceiptFile(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file), format.mime)
    }

    fun chooser(file: ReceiptFile, title: CharSequence?): Intent {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = file.mime
            putExtra(Intent.EXTRA_STREAM, file.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

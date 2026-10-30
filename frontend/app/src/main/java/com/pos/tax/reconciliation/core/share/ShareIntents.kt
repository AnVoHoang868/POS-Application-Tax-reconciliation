package com.pos.tax.reconciliation.core.share

import android.content.Intent

/** Bảng chia sẻ một tệp qua FileProvider, dùng chung cho biên lai và ảnh bảo hành. */
fun shareChooser(file: ReceiptFile, title: CharSequence?): Intent {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = file.mime
        putExtra(Intent.EXTRA_STREAM, file.uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

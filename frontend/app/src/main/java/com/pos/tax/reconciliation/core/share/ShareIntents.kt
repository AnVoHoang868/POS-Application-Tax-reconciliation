package com.pos.tax.reconciliation.core.share

import android.content.ClipData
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

/** Bảng chia sẻ nhiều tệp một lần (ví dụ tờ khai quý và Mẫu số 01 nộp kèm nhau). */
fun shareChooserMulti(files: List<ReceiptFile>, title: CharSequence?): Intent {
    val uris = ArrayList(files.map { it.uri })
    val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = "*/*"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        // The chooser only passes the read grant on for URIs that are also in the clip data.
        clipData = ClipData.newRawUri(null, uris.first()).also { clip -> uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) } }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

package com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport

import com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport.components.formatFileSize
import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Test

class StatementFileReaderTest {

    @Test
    fun `reads a small stream fully`() {
        val data = ByteArray(1000) { it.toByte() }
        assertEquals(1000, StatementFileReader.readLimited(ByteArrayInputStream(data), 5_000).size)
    }

    @Test
    fun `stops one byte past the limit so the caller can tell it is too large`() {
        val data = ByteArray(10_000)
        val read = StatementFileReader.readLimited(ByteArrayInputStream(data), 1_000)
        assertEquals(1_001, read.size)
    }

    @Test
    fun `a stream of exactly the limit is not flagged`() {
        val read = StatementFileReader.readLimited(ByteArrayInputStream(ByteArray(1_000)), 1_000)
        assertEquals(1_000, read.size)
    }

    @Test
    fun `file size text`() {
        assertEquals("800 B", formatFileSize(800))
        assertEquals("320 KB", formatFileSize(320L * 1024))
        assertEquals("1.5 MB", formatFileSize(1_572_864))
        assertEquals("5.0 MB", formatFileSize(5L * 1024 * 1024))
    }
}

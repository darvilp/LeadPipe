package org.schabi.newpipe.local.subscription.services

import org.junit.Assert.*
import org.junit.Test
import org.schabi.newpipe.extractor.subscription.SubscriptionItem
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream

class SubscriptionExportTest {
    private val items = listOf(SubscriptionItem(0, "https://www.youtube.com/@waves", "海の音"))

    @Test fun returnOnlyAfterFlushAndCloseWithReadableJson() {
        val bytes = ByteArrayOutputStream()
        var flushed = false
        var closed = false
        val stream = object : OutputStream() {
            override fun write(b: Int) = bytes.write(b)
            override fun flush() { flushed = true }
            override fun close() { assertTrue(flushed); closed = true }
        }
        ImportExportJsonHelper.writeAndClose(items, stream, null)
        assertTrue(closed)
        val item = ImportExportJsonHelper.readFrom(bytes.toByteArray().inputStream(), null).single()
        assertEquals(items.single().url, item.url)
        assertEquals(items.single().name, item.name)
        assertEquals(items.single().serviceId, item.serviceId)
    }

    @Test fun failedOpenWriteFlushOrCloseCannotSignalCompletion() {
        assertThrows(IOException::class.java) {
            ImportExportJsonHelper.writeAndClose(items, null, null)
        }
        for (failure in listOf("write", "flush", "close")) {
            var closed = false
            val stream = object : OutputStream() {
                override fun write(b: Int) { if (failure == "write") throw IOException(failure) }
                override fun flush() { if (failure == "flush") throw IOException(failure) }
                override fun close() {
                    closed = true
                    if (failure == "close") throw IOException(failure)
                }
            }
            val error = assertThrows(Exception::class.java) {
                ImportExportJsonHelper.writeAndClose(items, stream, null)
            }
            assertTrue(closed)
            assertEquals(failure, generateSequence<Throwable>(error) { it.cause }.last().message)
        }
    }
}

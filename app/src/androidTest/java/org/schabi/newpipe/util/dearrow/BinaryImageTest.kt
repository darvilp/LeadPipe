package org.schabi.newpipe.util.dearrow

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.DownloaderImpl
import org.schabi.newpipe.extractor.downloader.Response
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
class BinaryImageTest {
    @Test
    fun textIsCachedAndEmptyBodyContractIsPreserved() {
        val bytes = "héllo 世界".toByteArray()
        val response = Response(200, "OK", null, bytes, "")
        assertEquals("héllo 世界", response.responseBody())
        assertSame(response.responseBody(), response.responseBody())
        assertEquals("", Response(204, "", null, null, "").responseBody())
        assertEquals("", Response(204, "", null, ByteArray(0), "").responseBody())
        assertEquals("", Response(200, "OK", null, null, bytes, "").responseBody())
        assertEquals("explicit", Response(200, "OK", null, "explicit", bytes, "").responseBody())
    }

    @Test
    fun bufferedHttpPathsKeepBinaryDataWithoutAllocatingText() {
        val bytes = ByteArray(65_536) { it.toByte() }
        val responses = LinkedBlockingQueue<Response>()
        val downloader = DownloaderImpl.getInstance()
        ServerSocket(0, 2, InetAddress.getByName("127.0.0.1")).use { server ->
            val url = "http://127.0.0.1:${server.localPort}/binary"
            thread(isDaemon = true) {
                repeat(2) {
                    server.accept().use { socket ->
                        val input = socket.getInputStream().bufferedReader()
                        while (!input.readLine().isNullOrEmpty()) Unit
                        val output = socket.getOutputStream()
                        output.write(("HTTP/1.1 200 OK\r\nConnection: close\r\n" +
                            "Content-Length: ${bytes.size}\r\n\r\n").toByteArray())
                        output.write(bytes)
                    }
                }
            }
            responses.add(downloader.get(url))
            downloader.getAsync(url, null) { responses.add(it) }
            val text = Response::class.java.getDeclaredField("responseBody").apply { isAccessible = true }
            repeat(2) {
                val response = checkNotNull(responses.poll(15, TimeUnit.SECONDS))
                assertArrayEquals(bytes, response.rawResponseBody())
                assertNull(text.get(response))
                assertEquals(String(bytes, Charsets.UTF_8), response.responseBody())
            }
        }
    }

    @Test
    fun rowImagesDecodeAtReducedSizeWhileDetailImagesKeepFullResolution() {
        val source = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        val output = ByteArrayOutputStream()
        assertTrue(source.compress(Bitmap.CompressFormat.PNG, 100, output))
        val bytes = output.toByteArray()
        source.recycle()
        val row = checkNotNull(DeArrowImages.decodeSampled(bytes, 320))
        assertEquals(320, row.width)
        assertEquals(180, row.height)
        val detail = checkNotNull(DeArrowImages.decodeSampled(bytes, 1920))
        assertEquals(1280, detail.width)
        assertTrue(row.allocationByteCount <= detail.allocationByteCount / 16)
        assertNull(DeArrowImages.decodeSampled(byteArrayOf(1, 2), 320))
    }
}

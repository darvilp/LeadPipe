package us.shandian.giga.hls.transfer

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.streams.io.StoredFileHelper
import us.shandian.giga.get.DownloadMission
import us.shandian.giga.hls.state.HlsResourceCheckpoint
import us.shandian.giga.service.DownloadManagerService
import java.io.File
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
class HlsTransferTest {
    private val pool = Executors.newFixedThreadPool(5)
    private lateinit var server: ServerSocket
    private lateinit var target: File
    private val url get() = "http://127.0.0.1:${server.localPort}/index.m3u8"

    @Before
    fun setup() {
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        target = File.createTempFile("hls-test", ".ts", cache)
        server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
    }

    @After
    fun close() {
        server.close()
        pool.shutdownNow()
        target.delete()
    }

    private fun serve(playlist: String, segment: (String) -> ByteArray?) {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = try {
                    server.accept()
                } catch (_: SocketException) {
                    break
                }
                pool.execute {
                    socket.use {
                        val input = it.getInputStream().bufferedReader()
                        val request = input.readLine()?.split(' ') ?: return@use
                        val path = request[1].removePrefix("/")
                        var range = false
                        while (true) {
                            val header = input.readLine() ?: break
                            if (header.isEmpty()) break
                            if (header.startsWith("Range:", true)) range = true
                        }
                        val body = if (path == "index.m3u8") playlist.toByteArray() else segment(path)
                        val status = when {
                            body == null -> "503 Unavailable"
                            range && !path.endsWith(".bin") -> "206 Partial Content"
                            else -> "200 OK"
                        }
                        try {
                            val output = it.getOutputStream()
                            output.write(("HTTP/1.1 $status\r\nConnection: close\r\n" +
                                "Content-Length: ${body?.size ?: 0}\r\n\r\n").toByteArray())
                            if (body != null && request[0] != "HEAD") output.write(body)
                        } catch (_: SocketException) {
                            // The initializer may close its range probe after reading the headers.
                            // The transfer still has to produce the exact expected file.
                            return@use
                        }
                    }
                }
            }
        }
    }

    @Test
    fun directDownloadHandsOffFromInitializerForEachResource() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val first = ByteArray(64) { it.toByte() }
        val second = ByteArray(32) { (it + 64).toByte() }
        serve("") { path -> if (path == "a.bin") first else second }
        val urls = arrayOf("a.bin", "b.bin").map { url.substringBeforeLast('/') + "/" + it }
        val storage = StoredFileHelper(context, null, Uri.fromFile(target), "video")
        val mission = DownloadMission(urls.toTypedArray(), storage, 'v', null, context)
        val metadata = File.createTempFile("mission-test", ".meta", context.cacheDir)
        mission.metadata = metadata
        val terminal = CountDownLatch(1)
        mission.mHandler = Handler(Looper.getMainLooper()) { message ->
            if (message.what == DownloadManagerService.MESSAGE_ERROR ||
                message.what == DownloadManagerService.MESSAGE_FINISHED) terminal.countDown()
            true
        }
        try {
            mission.start()
            assertTrue(terminal.await(30, TimeUnit.SECONDS))
            assertEquals(DownloadMission.ERROR_NOTHING, mission.errCode)
            assertTrue(mission.isFinished)
            assertArrayEquals(first + second, target.readBytes())
        } finally {
            mission.pause()
            metadata.delete()
        }
    }

    @Test
    fun delayedSegmentsHoldTheirSlotsAcrossRetryAndResume() {
        val playlist = buildString {
            append("#EXTM3U\n#EXT-X-TARGETDURATION:1\n")
            repeat(12) {
                append("#EXTINF:1,\n")
                if (it == 11) append("#EXT-X-BYTERANGE:2@0\n")
                append("$it\n")
            }
            append("#EXT-X-ENDLIST\n")
        }
        val first = CountDownLatch(1)
        val firstWindow = CountDownLatch(2)
        val tooFar = CountDownLatch(1)
        val middle = CountDownLatch(1)
        val middleWindow = CountDownLatch(2)
        val tooFarAgain = CountDownLatch(1)
        val retry = AtomicBoolean(true)
        serve(playlist) { path ->
            val index = path.toInt()
            if (index > 2 && first.count != 0L) tooFar.countDown()
            if (index > 8 && middle.count != 0L) tooFarAgain.countDown()
            when (index) {
                0 -> first.await(20, TimeUnit.SECONDS)
                1, 2 -> firstWindow.countDown()
                6 -> middle.await(20, TimeUnit.SECONDS)
                7, 8 -> middleWindow.countDown()
                9 -> if (retry.getAndSet(false)) return@serve null
            }
            byteArrayOf(index.toByte(), 42)
        }
        val config = HttpTransferConfig(parallelism = 3, bufferSize = 128)
        var checkpoint: HlsResourceCheckpoint? = null
        val running = AtomicBoolean(true)
        val controller = object : TransferController {
            override fun isRunning() = running.get()
        }
        val estimates = mutableListOf<Long>()
        val listener = object : TransferProgressListener {
            override fun onProgress(progress: TransferProgress) { estimates.add(progress.expectedBytes) }
        }
        val partial = pool.submit<Boolean> {
            try {
                HlsSegmentFileTransferEngine(config, controller).transfer(0, url, target, null, listener, {
                    checkpoint = it
                    if (it.nextSegmentIndex == 4) running.set(false)
                })
                false
            } catch (_: TransferInterruptedException) {
                true
            }
        }
        assertTrue(firstWindow.await(20, TimeUnit.SECONDS))
        assertFalse(tooFar.await(1, TimeUnit.SECONDS))
        first.countDown()
        assertTrue(partial.get(20, TimeUnit.SECONDS))
        assertEquals(4, checkpoint!!.nextSegmentIndex)
        assertEquals(8L, checkpoint.bytesWritten)
        target.appendBytes(byteArrayOf(-1, -1))
        val resumed = pool.submit<TransferResult> {
            HlsSegmentFileTransferEngine(config).transfer(0, url, target, checkpoint, listener, { checkpoint = it })
        }
        assertTrue(middleWindow.await(20, TimeUnit.SECONDS))
        assertFalse(tooFarAgain.await(1, TimeUnit.SECONDS))
        middle.countDown()
        assertEquals(24L, resumed.get(30, TimeUnit.SECONDS).bytesWritten)
        assertFalse(retry.get())
        assertEquals(12, checkpoint!!.nextSegmentIndex)
        assertEquals(24L, checkpoint.bytesWritten)
        assertEquals(List(12) { 24L }, estimates)
        assertArrayEquals(ByteArray(24) { if (it % 2 == 0) (it / 2).toByte() else 42 }, target.readBytes())
    }

    @Test
    fun oversizedSlotResetsAfterPartialResponseAndReusesSpillFile() {
        HlsSegmentBuffer(target.parentFile!!, 7).use { slot ->
            RandomAccessFile(target, "rw").use { file ->
                slot.write(ByteArray(128), 128)
                slot.reset()
                slot.write(ByteArray(13) { it.toByte() }, 13)
                slot.appendTo(file, ByteArray(4)) {}
                slot.reset()
                slot.write(byteArrayOf(13), 1)
                slot.appendTo(file, ByteArray(4)) {}
            }
        }
        assertArrayEquals(ByteArray(14) { it.toByte() }, target.readBytes())
    }

    @Test
    fun encryptedInitAndMediaAreDecryptedAcrossChunkBoundaries() {
        val key = ByteArray(16) { it.toByte() }
        val plain = ByteArray(203) { it.toByte() }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(ByteArray(16)))
        val encrypted = cipher.doFinal(plain)
        serve("""#EXTM3U
#EXT-X-TARGETDURATION:1
#EXT-X-KEY:METHOD=AES-128,URI="key",IV=0x00000000000000000000000000000000
#EXT-X-MAP:URI="init"
#EXTINF:1,
media
#EXT-X-ENDLIST
""") { path -> if (path == "key") key else encrypted }
        HlsSegmentFileTransferEngine(HttpTransferConfig(bufferSize = 19)).transfer(0, url, target, null)
        assertArrayEquals(plain + plain, target.readBytes())
    }
}

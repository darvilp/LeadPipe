package us.shandian.giga.hls.transfer

import android.util.Log
import us.shandian.giga.hls.manifest.HlsManifestResolver
import us.shandian.giga.hls.manifest.HlsMasterPlaylist
import us.shandian.giga.hls.manifest.HlsMediaPlaylist
import us.shandian.giga.hls.manifest.HlsPlaylist
import us.shandian.giga.hls.manifest.HlsPlaylistSelector
import us.shandian.giga.hls.manifest.HlsSegment
import us.shandian.giga.hls.manifest.HlsByteRange
import us.shandian.giga.hls.manifest.HlsEncryptionKey
import us.shandian.giga.hls.manifest.UnsupportedHlsPlaylistException
import us.shandian.giga.hls.state.HlsResourceCheckpoint
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.URI
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class HlsSegmentFileTransferEngine(
    private val config: HttpTransferConfig = HttpTransferConfig(),
    private val controller: TransferController = AlwaysRunningTransferController,
    requestHeaders: Map<String, String>? = null,
) {
    private val connectionFactory = HttpTransferConnectionFactory(config, requestHeaders)
    private val manifestResolver = HlsManifestResolver(config, requestHeaders)
    private val retryPolicy = TransferRetryPolicy(config.maxRetries)

    @Throws(IOException::class)
    fun transfer(
        resourceIndex: Int,
        manifestUrl: String,
        targetFile: File,
        checkpoint: HlsResourceCheckpoint?,
        listener: TransferProgressListener? = null,
        onCheckpoint: (HlsResourceCheckpoint) -> Unit = {},
        onRestart: () -> Unit = {},
    ): TransferResult {
        val resolved = resolveMediaPlaylist(manifestUrl)
        val playlist = resolved.playlist
        validatePlaylist(playlist)
        val keyCache = mutableMapOf<String, ByteArray>()

        val fingerprint = fingerprint(playlist)
        val target = targetFile.absoluteFile
        val parent = target.parentFile ?: throw IOException("HLS target has no parent: $target")
        if (!parent.exists() && !parent.mkdirs()) {
            throw IOException("Cannot create HLS target parent: $parent")
        }

        val canResume = checkpoint != null &&
            checkpoint.playlistFingerprint == fingerprint &&
            checkpoint.tempFilePath == target.absolutePath &&
            target.exists()

        val startedAt = System.currentTimeMillis()
        var outputPosition = if (canResume) checkpoint!!.bytesWritten else 0L
        var startSegmentIndex = if (canResume) {
            checkpoint!!.nextSegmentIndex.coerceIn(0, playlist.segments.size)
        } else {
            0
        }
        Log.d(
            TAG,
            "resourceIndex=$resourceIndex segments=${playlist.segments.size} " +
                "init=${playlist.initSegment != null} byteranges=${playlist.segments.count { it.byteRange != null }} " +
                "resume=$canResume startSegment=$startSegmentIndex parallelism=${config.parallelism}"
        )
        if (!canResume && checkpoint != null) {
            onRestart()
            onCheckpoint(
                checkpointFor(
                    resourceIndex = resourceIndex,
                    manifestUrl = manifestUrl,
                    playlist = playlist,
                    rawMediaPlaylistUrl = resolved.rawMediaPlaylistUrl,
                    target = target,
                    nextSegmentIndex = 0,
                    bytesWritten = 0,
                    fingerprint = fingerprint,
                )
            )
        }
        var lastStatusCode = 0
        var lastFinalUrl = resolved.rawMediaPlaylistUrl

        RandomAccessFile(target, "rw").use { output ->
            output.setLength(outputPosition)

            if (!canResume && playlist.initSegment != null) {
                val init = playlist.initSegment
                val url = withManifestCookie(init.url, resolved.rawMediaPlaylistUrl)
                val result = retryPolicy.withRetries {
                    output.seek(outputPosition)
                    output.setLength(outputPosition)
                    val cipher = decryptionCipher(
                        init.encryptionKey, playlist.mediaSequence, resolved.rawMediaPlaylistUrl, keyCache
                    )
                    downloadPart(url, init.byteRange, 0L, cipher) { bytes, count, total, expected ->
                        output.write(bytes, 0, count)
                        listener?.onProgress(TransferProgress(
                            outputPosition + total, if (expected > 0) outputPosition + expected else -1, url
                        ))
                    }
                }
                outputPosition += result.bytesWritten
                lastStatusCode = result.statusCode
                lastFinalUrl = result.finalUrl
                onCheckpoint(
                    checkpointFor(
                        resourceIndex = resourceIndex,
                        manifestUrl = manifestUrl,
                        playlist = playlist,
                        rawMediaPlaylistUrl = resolved.rawMediaPlaylistUrl,
                        target = target,
                        nextSegmentIndex = 0,
                        bytesWritten = outputPosition,
                        fingerprint = fingerprint,
                    )
                )
            }

            val result = downloadSegmentsInParallel(
                resourceIndex = resourceIndex,
                manifestUrl = manifestUrl,
                rawMediaPlaylistUrl = resolved.rawMediaPlaylistUrl,
                playlist = playlist,
                keyCache = keyCache,
                target = target,
                output = output,
                startSegmentIndex = startSegmentIndex,
                outputPosition = outputPosition,
                fingerprint = fingerprint,
                listener = listener,
                onCheckpoint = onCheckpoint,
            )
            outputPosition = result.bytesWritten
            lastStatusCode = result.statusCode
            lastFinalUrl = result.finalUrl
            output.fd.sync()
        }

        Log.d(
            TAG,
            "resourceIndex=$resourceIndex bytes=$outputPosition segments=${playlist.segments.size} " +
                "status=$lastStatusCode elapsedMs=${System.currentTimeMillis() - startedAt}"
        )
        return TransferResult(
            bytesWritten = outputPosition,
            expectedBytes = -1,
            statusCode = lastStatusCode,
            finalUrl = lastFinalUrl,
        )
    }

    @Throws(IOException::class)
    private fun downloadSegmentsInParallel(
        resourceIndex: Int,
        manifestUrl: String,
        rawMediaPlaylistUrl: String,
        playlist: HlsMediaPlaylist,
        keyCache: MutableMap<String, ByteArray>,
        target: File,
        output: RandomAccessFile,
        startSegmentIndex: Int,
        outputPosition: Long,
        fingerprint: String,
        listener: TransferProgressListener?,
        onCheckpoint: (HlsResourceCheckpoint) -> Unit,
    ): TransferResult {
        val remainingSegments = playlist.segments.size - startSegmentIndex
        if (remainingSegments <= 0) {
            return TransferResult(outputPosition, -1, 0, rawMediaPlaylistUrl)
        }

        val byteRangeStarts = byteRangeStarts(playlist.segments)
        var knownBytes = 0L
        var knownCount = 0
        for (index in startSegmentIndex until playlist.segments.size) {
            val length = playlist.segments[index].byteRange?.length ?: continue
            if (length > 0) {
                knownBytes += length
                knownCount++
            }
        }
        val parallelism = config.parallelism.coerceIn(1, remainingSegments)
        val buffers = List(parallelism) {
            HlsSegmentBuffer(target.parentFile!!, SEGMENT_MEMORY_BUDGET / parallelism)
        }
        val scratch = ByteArray(config.bufferSize)
        val executor = Executors.newFixedThreadPool(parallelism)
        val completion = ExecutorCompletionService<DownloadedSegment>(executor)
        val downloadedSegments = mutableMapOf<Int, DownloadedSegment>()
        var nextToSubmit = startSegmentIndex
        var nextToAppend = startSegmentIndex
        var currentOutputPosition = outputPosition
        var lastStatusCode = 0
        var lastFinalUrl = rawMediaPlaylistUrl

        fun submitNextSegment() {
            val segmentIndex = nextToSubmit++
            val segment = playlist.segments[segmentIndex]
            completion.submit(Callable {
                val buffer = buffers[segmentIndex % parallelism]
                val result = retryPolicy.withRetries {
                    ensureRunning()
                    buffer.reset()
                    val cipher = decryptionCipher(
                        segment.encryptionKey, playlist.mediaSequence + segmentIndex, rawMediaPlaylistUrl, keyCache
                    )
                    downloadPart(
                        withManifestCookie(segment.url, rawMediaPlaylistUrl),
                        segment.byteRange,
                        byteRangeStarts[segmentIndex],
                        cipher,
                    ) { bytes, count, _, _ -> buffer.write(bytes, count) }
                }
                DownloadedSegment(segmentIndex, result)
            })
        }

        fun estimatedOutputBytes(): Long {
            if (knownCount == 0) return -1
            return outputPosition + knownBytes + (knownBytes / knownCount) * (remainingSegments - knownCount)
        }

        try {
            repeat(parallelism) { submitNextSegment() }

            while (nextToAppend < playlist.segments.size) {
                ensureRunning()
                val future = try {
                    completion.poll(250, TimeUnit.MILLISECONDS)
                } catch (error: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw TransferInterruptedException()
                } ?: continue

                val downloaded = try {
                    future.get()
                } catch (error: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw TransferInterruptedException()
                } catch (error: ExecutionException) {
                    throw unwrapExecutionException(error)
                }

                val previous = playlist.segments[downloaded.segmentIndex].byteRange?.length ?: 0L
                if (previous > 0) {
                    knownBytes -= previous
                    knownCount--
                }
                val size = downloaded.result.run { expectedBytes.takeIf { it > 0 } ?: bytesWritten }
                if (size > 0) {
                    knownBytes += size
                    knownCount++
                }
                downloadedSegments[downloaded.segmentIndex] = downloaded

                while (true) {
                    val next = downloadedSegments.remove(nextToAppend)?.result ?: break
                    output.seek(currentOutputPosition)
                    buffers[nextToAppend % parallelism].appendTo(output, scratch, ::ensureRunning)
                    currentOutputPosition += next.bytesWritten
                    listener?.onProgress(TransferProgress(currentOutputPosition, estimatedOutputBytes(), next.finalUrl))
                    lastStatusCode = next.statusCode
                    lastFinalUrl = next.finalUrl
                    nextToAppend++
                    onCheckpoint(
                        checkpointFor(
                            resourceIndex = resourceIndex,
                            manifestUrl = manifestUrl,
                            playlist = playlist,
                            rawMediaPlaylistUrl = rawMediaPlaylistUrl,
                            target = target,
                            nextSegmentIndex = nextToAppend,
                            bytesWritten = currentOutputPosition,
                            fingerprint = fingerprint,
                        )
                    )
                }

                // A completed segment still owns its slot until it has been appended in order.
                while (nextToSubmit < playlist.segments.size && nextToSubmit - nextToAppend < parallelism) {
                    submitNextSegment()
                }
            }
        } finally {
            executor.shutdownNow()
            buffers.forEach { it.close() }
        }

        return TransferResult(
            bytesWritten = currentOutputPosition,
            expectedBytes = -1,
            statusCode = lastStatusCode,
            finalUrl = lastFinalUrl,
        )
    }

    @Throws(IOException::class)
    private fun resolveMediaPlaylist(manifestUrl: String): ResolvedMediaPlaylist {
        return when (val playlist = resolvePlaylistWithRetries(manifestUrl)) {
            is HlsMediaPlaylist -> ResolvedMediaPlaylist(playlist, manifestUrl)
            is HlsMasterPlaylist -> {
                val variant = HlsPlaylistSelector.selectVariant(playlist)
                    ?: throw UnsupportedHlsPlaylistException("HLS master playlist has no variants")
                val variantUrl = withManifestCookie(variant.url, manifestUrl)
                when (val selected: HlsPlaylist = resolvePlaylistWithRetries(variantUrl)) {
                    is HlsMediaPlaylist -> ResolvedMediaPlaylist(selected, variantUrl)
                    is HlsMasterPlaylist -> throw UnsupportedHlsPlaylistException(
                        "Nested HLS master playlists are not supported yet"
                    )
                }
            }
        }
    }

    @Throws(IOException::class)
    private fun resolvePlaylistWithRetries(url: String): HlsPlaylist {
        return retryPolicy.withRetries { manifestResolver.resolve(url) }
    }

    @Throws(IOException::class)
    private fun validatePlaylist(playlist: HlsMediaPlaylist) {
        val initSegment = playlist.initSegment
        val initEncryptionKey = initSegment?.encryptionKey
        if (!playlist.isEndList) {
            throw UnsupportedHlsPlaylistException("Live HLS playlists are not supported yet")
        }
        if (playlist.hasUnsupportedEncryption) {
            throw UnsupportedHlsPlaylistException("Only AES-128 HLS encryption is supported")
        }
        if (initEncryptionKey?.url == null && initEncryptionKey != null) {
            throw UnsupportedHlsPlaylistException("HLS init encryption key URI is missing")
        }
        if (initEncryptionKey != null && initEncryptionKey.iv == null) {
            throw UnsupportedHlsPlaylistException("Encrypted HLS init segments require an explicit IV")
        }
        if (initEncryptionKey != null && initSegment.byteRange != null) {
            throw UnsupportedHlsPlaylistException("Encrypted HLS init byte ranges are not supported yet")
        }
        if (playlist.segments.any { it.encryptionKey?.url == null && it.encryptionKey != null }) {
            throw UnsupportedHlsPlaylistException("HLS encryption key URI is missing")
        }
        if (playlist.segments.any { it.encryptionKey != null && it.byteRange != null }) {
            throw UnsupportedHlsPlaylistException("Encrypted HLS byte ranges are not supported yet")
        }
    }

    @Throws(IOException::class)
    private fun downloadPart(
        url: String,
        byteRange: HlsByteRange?,
        defaultByteRangeStart: Long,
        cipher: Cipher?,
        write: (ByteArray, Int, Long, Long) -> Unit,
    ): TransferResult {
        val rangeStart = byteRange?.offset ?: if (byteRange == null) null else defaultByteRangeStart
        val rangeEnd = byteRange?.let { rangeStart!! + it.length - 1 }

        connectionFactory.open(url, "GET", rangeStart, rangeEnd)
            .useTransferConnection { connection ->
                val statusCode = connection.responseCode
                if (statusCode < 200 || statusCode > 299) {
                    throw TransferHttpException(statusCode)
                }
                if (byteRange != null && statusCode != java.net.HttpURLConnection.HTTP_PARTIAL) {
                    throw TransferHttpException(statusCode)
                }

                val expectedBytes = expectedBytes(byteRange, connection.contentLengthLong)
                var total = 0L
                fun emit(bytes: ByteArray, count: Int) {
                    total += count
                    write(bytes, count, total, expectedBytes)
                }
                connection.inputStream.use { input ->
                    val buffer = ByteArray(config.bufferSize)
                    while (true) {
                        ensureRunning()
                        val count = input.read(buffer)
                        if (count == -1) break
                        if (cipher == null) {
                            emit(buffer, count)
                        } else {
                            cipher.update(buffer, 0, count)?.let { emit(it, it.size) }
                        }
                    }
                    if (cipher != null) {
                        val tail = try {
                            cipher.doFinal()
                        } catch (error: java.security.GeneralSecurityException) {
                            throw IOException("HLS AES-128 decrypt failed", error)
                        }
                        emit(tail, tail.size)
                    }
                }
                return TransferResult(total, expectedBytes, statusCode, connection.url.toString())
            }
    }

    private fun expectedBytes(byteRange: HlsByteRange?, contentLength: Long): Long {
        return byteRange?.length ?: contentLength.takeIf { it > 0 } ?: -1
    }

    @Throws(IOException::class)
    private fun decryptionCipher(
        encryptionKey: HlsEncryptionKey?,
        sequenceNumber: Long,
        rawMediaPlaylistUrl: String,
        keyCache: MutableMap<String, ByteArray>,
    ): Cipher? {
        if (encryptionKey == null) return null
        if (!encryptionKey.method.equals("AES-128", ignoreCase = true)) {
            throw UnsupportedHlsPlaylistException("Unsupported HLS encryption: ${encryptionKey.method}")
        }
        val keyUrl = encryptionKey.url
            ?: throw UnsupportedHlsPlaylistException("HLS encryption key URI is missing")
        val key = synchronized(keyCache) {
            keyCache[keyUrl] ?: downloadEncryptionKey(withManifestCookie(keyUrl, rawMediaPlaylistUrl))
                .also { keyCache[keyUrl] = it }
        }
        val iv = encryptionKey.iv?.let { parseIv(it) } ?: ivFromSequence(sequenceNumber)

        return try {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            cipher
        } catch (error: Exception) {
            throw IOException("HLS AES-128 decrypt failed", error)
        }
    }

    @Throws(IOException::class)
    private fun downloadEncryptionKey(rawKeyUrl: String): ByteArray {
        return retryPolicy.withRetries {
            connectionFactory.open(rawKeyUrl, "GET", null, null).useTransferConnection { connection ->
                val statusCode = connection.responseCode
                if (statusCode < 200 || statusCode > 299) {
                    throw TransferHttpException(statusCode)
                }
                val key = ByteArray(AES_128_KEY_BYTES)
                DataInputStream(connection.inputStream).use { input ->
                    input.readFully(key)
                    if (input.read() != -1) throw IOException("Invalid HLS AES-128 key size")
                }
                key
            }
        }
    }

    @Throws(IOException::class)
    private fun parseIv(value: String): ByteArray {
        val hex = value.removePrefix("0x").removePrefix("0X")
        if (hex.length > AES_128_IV_BYTES * 2) {
            throw IOException("HLS IV is too large")
        }
        val padded = hex.padStart(AES_128_IV_BYTES * 2, '0')
        return try {
            ByteArray(AES_128_IV_BYTES) { index ->
                padded.substring(index * 2, index * 2 + 2).toInt(16).toByte()
            }
        } catch (error: NumberFormatException) {
            throw IOException("Invalid HLS IV", error)
        }
    }

    private fun ivFromSequence(sequenceNumber: Long): ByteArray {
        val iv = ByteArray(AES_128_IV_BYTES)
        var value = sequenceNumber
        for (index in AES_128_IV_BYTES - 1 downTo AES_128_IV_BYTES - LONG_BYTES) {
            iv[index] = (value and 0xff).toByte()
            value = value ushr 8
        }
        return iv
    }

    private fun unwrapExecutionException(error: ExecutionException): IOException {
        return when (val cause = error.cause) {
            is IOException -> cause
            is InterruptedException -> {
                Thread.currentThread().interrupt()
                TransferInterruptedException()
            }
            else -> IOException(cause)
        }
    }

    private fun checkpointFor(
        resourceIndex: Int,
        manifestUrl: String,
        playlist: HlsMediaPlaylist,
        rawMediaPlaylistUrl: String,
        target: File,
        nextSegmentIndex: Int,
        bytesWritten: Long,
        fingerprint: String,
    ): HlsResourceCheckpoint {
        return HlsResourceCheckpoint(
            resourceIndex = resourceIndex,
            manifestUrl = manifestUrl,
            mediaPlaylistUrl = rawMediaPlaylistUrl,
            tempFilePath = target.absolutePath,
            nextSegmentIndex = nextSegmentIndex,
            segmentByteOffset = 0,
            bytesWritten = bytesWritten,
            mediaSequence = playlist.mediaSequence,
            playlistFingerprint = fingerprint,
        )
    }

    private fun byteRangeStarts(segments: List<HlsSegment>): LongArray {
        val starts = LongArray(segments.size)
        val nextOffsets = mutableMapOf<String, Long>()
        for ((index, segment) in segments.withIndex()) {
            val byteRange = segment.byteRange
            if (byteRange != null) {
                val start = byteRange.offset ?: nextOffsets[segment.url] ?: 0L
                starts[index] = start
                nextOffsets[segment.url] = start + byteRange.length
            }
        }
        return starts
    }

    private fun fingerprint(playlist: HlsMediaPlaylist): String {
        return buildString {
            append(playlist.mediaSequence)
            append('|').append(playlist.segments.size)
            append('|').append(playlist.initSegment != null)
            append('@').append(stableUrlIdentity(playlist.initSegment?.url))
            append('@').append(playlist.initSegment?.byteRange)
            appendKey(playlist.initSegment?.encryptionKey)
            for (segment in playlist.segments) {
                append('|').append(stableUrlIdentity(segment.url))
                append('@').append(segment.byteRange)
                append('@').append(segment.durationSeconds)
                appendKey(segment.encryptionKey)
            }
        }
    }

    private fun StringBuilder.appendKey(encryptionKey: HlsEncryptionKey?) {
        append('@').append(encryptionKey?.method)
        append('@').append(stableUrlIdentity(encryptionKey?.url))
        append('@').append(encryptionKey?.iv)
    }

    private fun stableUrlIdentity(url: String?): String {
        if (url.isNullOrBlank()) {
            return ""
        }

        val withoutCookie = url.substringBefore("#cookie=")
        return try {
            val uri = URI(withoutCookie)
            buildString {
                append(uri.rawPath ?: "")
                stableQuery(uri.rawQuery)?.let { append('?').append(it) }
            }
        } catch (error: Exception) {
            withoutCookie.substringBefore('#').substringBefore('?')
        }
    }

    private fun stableQuery(rawQuery: String?): String? {
        if (rawQuery.isNullOrBlank()) {
            return null
        }

        return rawQuery.split('&')
            .mapNotNull { part ->
                val key = part.substringBefore('=').lowercase()
                part.takeIf { key in STABLE_URL_QUERY_KEYS }
            }
            .takeIf { it.isNotEmpty() }
            ?.joinToString("&")
    }

    private fun withManifestCookie(url: String, manifestUrl: String): String {
        if (url.contains("#cookie=") || url.contains('#')) {
            return url
        }
        val cookieIndex = manifestUrl.indexOf("#cookie=")
        return if (cookieIndex < 0) url else url + manifestUrl.substring(cookieIndex)
    }

    @Throws(TransferInterruptedException::class)
    private fun ensureRunning() {
        if (!controller.isRunning() || Thread.currentThread().isInterrupted) {
            throw TransferInterruptedException()
        }
    }

    private data class ResolvedMediaPlaylist(
        val playlist: HlsMediaPlaylist,
        val rawMediaPlaylistUrl: String,
    )

    private data class DownloadedSegment(val segmentIndex: Int, val result: TransferResult)

    private companion object {
        const val TAG = "HlsSegmentTransfer"
        const val SEGMENT_MEMORY_BUDGET = 16 * 1024 * 1024
        const val AES_128_KEY_BYTES = 16
        const val AES_128_IV_BYTES = 16
        const val LONG_BYTES = 8
        val STABLE_URL_QUERY_KEYS = setOf("clen", "dur", "gir", "itag", "lmt", "mime", "sq")

        val AlwaysRunningTransferController = object : TransferController {
            override fun isRunning(): Boolean = true
        }
    }
}

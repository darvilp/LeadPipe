package us.shandian.giga.hls.transfer

import okio.Buffer
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile

/** One reserved slot per in-flight segment. Oversized responses spill only their tail. */
internal class HlsSegmentBuffer(private val directory: File, private val memoryLimit: Int) : Closeable {
    private val memory = Buffer()
    private var spill: RandomAccessFile? = null
    private var spillFile: File? = null
    private var closed = false

    // Cancellation can close the slot while a worker is blocked in a network read.
    @Synchronized
    fun reset() {
        if (closed) throw TransferInterruptedException()
        memory.clear()
        spill?.setLength(0)
    }

    @Synchronized
    fun write(bytes: ByteArray, count: Int) {
        if (closed) throw TransferInterruptedException()
        val inMemory = minOf(count, memoryLimit - memory.size.toInt())
        memory.write(bytes, 0, inMemory)
        if (count > inMemory) {
            val file = spill ?: openSpillFile()
            file.write(bytes, inMemory, count - inMemory)
        }
    }

    private fun openSpillFile(): RandomAccessFile {
        val path = File.createTempFile("hls-", ".part", directory)
        spillFile = path
        return RandomAccessFile(path, "rw").also {
            spill = it
            // Android keeps the open descriptor valid and frees it even after process death.
            if (path.delete()) spillFile = null
        }
    }

    // Called only by the writer after the worker's Future has completed.
    fun appendTo(output: RandomAccessFile, scratch: ByteArray, ensureRunning: () -> Unit) {
        spill?.seek(0)
        while (true) {
            ensureRunning()
            val count = if (!memory.exhausted()) memory.read(scratch) else spill?.read(scratch) ?: break
            if (count == -1) break
            output.write(scratch, 0, count)
        }
    }

    @Synchronized
    override fun close() {
        closed = true
        memory.clear()
        try {
            spill?.close()
        } finally {
            spillFile?.delete()
        }
    }
}

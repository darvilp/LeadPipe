package org.schabi.newpipe

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.CancellationException

class LeadPipeUpdateTest {
    private fun accepts(
        name: String = "app", version: String? = "5.7.1.84", code: Long = 119204,
        signers: Set<String>? = setOf("original"), installed: Set<String>? = setOf("original")
    ) = LeadPipeUpdate.matches(name, "app", version, "5.7.1.84", code, 119104, signers, installed)

    @Test fun requiresTheExpectedReleaseAndAnActualUpgrade() {
        assertTrue(accepts())
        assertFalse(accepts(name = "other"))
        assertFalse(accepts(version = "5.7.1.83"))
        assertFalse(accepts(version = null))
        assertFalse(accepts(code = 119104))
        assertFalse(accepts(code = 119004))
    }

    @Test fun requiresTheSameNonemptySignerSet() {
        assertFalse(accepts(signers = null))
        assertFalse(accepts(installed = null))
        assertFalse(accepts(signers = setOf("other")))
        assertFalse(accepts(signers = setOf("original", "other")))
        assertFalse(accepts(signers = emptySet(), installed = emptySet()))
        assertTrue(accepts(signers = setOf("a", "b"), installed = setOf("b", "a")))
    }

    @Test fun streamsFixedAndUnknownLengthsWithProgressOnlyForKnownSizes() {
        val data = ByteArray(128 * 1024) { it.toByte() }
        for (length in listOf(data.size.toLong(), -1L)) {
            val output = ByteArrayOutputStream()
            val progress = mutableListOf<Int>()
            LeadPipeUpdate.copyApk(data.inputStream(), length, output, {}) { progress.add(it) }
            assertArrayEquals(data, output.toByteArray())
            assertEquals(if (length > 0) listOf(50) else emptyList(), progress)
        }
    }

    @Test fun refusesTruncationOversizedAndEmptyResponses() {
        for (length in listOf(0L, 4L, Long.MAX_VALUE)) {
            assertThrows(IOException::class.java) {
                LeadPipeUpdate.copyApk(byteArrayOf(1, 2).inputStream(), length, ByteArrayOutputStream(), {}) {}
            }
        }
        assertThrows(IOException::class.java) {
            LeadPipeUpdate.copyApk(byteArrayOf().inputStream(), -1, ByteArrayOutputStream(), {}) {}
        }
    }

    @Test fun cancellationStopsTheNextRead() {
        val output = ByteArrayOutputStream()
        assertThrows(CancellationException::class.java) {
            LeadPipeUpdate.copyApk(ByteArray(128 * 1024).inputStream(), -1, output, {
                if (output.size() > 0) throw CancellationException()
            }) {}
        }
        assertEquals(64 * 1024, output.size())
    }
}

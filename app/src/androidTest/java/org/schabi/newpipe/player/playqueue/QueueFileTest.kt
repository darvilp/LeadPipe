package org.schabi.newpipe.player.playqueue

import android.util.AtomicFile
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.QuickQueueCorrection
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import java.io.File

@RunWith(AndroidJUnit4::class)
class QueueFileTest {
    @Test
    fun correctionCommitsTheDestinationBeforeRemovingTheOriginal() = inDirectory { directory ->
        val files = QueueFiles(directory)
        val slot = item("quick")
        val source = QueueSnapshot(listOf(item("a"), slot), "a", 3600, 1, null, null)
        val target = QueueSnapshot(listOf(item("song"), item("later")), "song", 4500, 2,
            listOf("later", "song"), null, true)
        assertTrue(files.write(false, source))
        assertTrue(files.write(true, target))
        val correction = QuickQueueCorrection(slot, fromMusic = false, next = true)
        assertFalse(correction.removeSaved(files, slot))
        assertEquals(source, files.read(false))
        assertTrue(correction.saveDestination(files))
        val updated = checkNotNull(files.read(true))
        assertEquals(slot.url, updated.entries[1].url)
        assertEquals("song", updated.selectedId)
        assertEquals(4500L, updated.positionMs)
        assertEquals(2, updated.repeatMode)
        assertEquals(listOf("later", "song", updated.entries[1].uuid), updated.originalOrder)
        assertTrue(correction.removeSaved(files, updated.entries[1]))
        assertEquals(source.copy(entries = listOf(item("a"))), files.read(false))
        assertTrue(correction.saveDestination(files))
        assertEquals(updated, files.read(true))
    }

    @Test
    fun correctionCanEmptyAnInactiveQueueWithoutStartingPlayback() = inDirectory { directory ->
        val files = QueueFiles(directory)
        val slot = item("quick")
        val correction = QuickQueueCorrection(slot, fromMusic = true, next = false)
        assertTrue(files.write(true, QueueSnapshot(listOf(slot), slot.uuid, 0, 0, null, null, true)))
        assertTrue(correction.saveDestination(files))
        val accepted = checkNotNull(files.read(false)).entries.single()
        assertTrue(correction.removeSaved(files, accepted))
        assertEquals(QueueSnapshot.EMPTY, files.read(true))
    }

    @Test
    fun interruptedWriteLeavesPriorSnapshotAndClearSurvivesReopen() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val path = File.createTempFile("queue-checkpoint-", ".json", context.cacheDir)
        val atomic = AtomicFile(path)
        try {
            assertNull(QueueFile(path).read())
            val entry = PlayerMediaItem.Builder().uuid("a").url("https://example.com/video")
                .streamType(StreamType.VIDEO_STREAM).build()
            val saved = QueueSnapshot(listOf(entry), "a", 5000, 0, null, null)
            assertTrue(QueueFile(path).write(saved))
            atomic.startWrite().use { it.write("{interrupted".toByteArray()) }

            assertEquals(saved, QueueFile(path).read())
            assertTrue(QueueFile(path).write(QueueSnapshot.EMPTY))
            assertEquals(QueueSnapshot.EMPTY, QueueFile(path).read())
        } finally {
            atomic.delete()
        }
    }

    private fun item(id: String) = PlayerMediaItem.Builder().uuid(id)
        .url("https://example.com/$id").streamType(StreamType.VIDEO_STREAM).build()

    private fun inDirectory(test: (File) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "queue-test-" + PlayerMediaItem.newUuid())
        assertTrue(directory.mkdir())
        try {
            test(directory)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun legacyMusicSurvivesFirstVideoWriteAndClearingOnlyOneQueue() = inDirectory { directory ->
        val music = QueueSnapshot(listOf(item("a"), item("b")), "b", 4800, 1,
            listOf("b", "a"), null, true)
        val video = QueueSnapshot(listOf(item("v")), "v", 3500, 0, null, null)
        val legacy = QueueFile(File(directory, "active-play-queue.json"))
        assertTrue(legacy.write(music))
        assertTrue(QueueFiles(directory).write(false, video))
        val reopened = QueueFiles(directory)
        assertEquals(video, reopened.read(false))
        assertEquals(music, reopened.read(true))
        assertTrue(reopened.write(true, QueueSnapshot.EMPTY))
        assertEquals(video, reopened.read(false))
        assertEquals(QueueSnapshot.EMPTY, reopened.read(true))
    }

    @Test
    fun interruptedMigrationCannotResurrectOldMusicInEitherQueue() = inDirectory { directory ->
        val old = QueueSnapshot(listOf(item("a")), "a", 4800, 1, null, null, true)
        val current = old.copy(positionMs = 8600)
        assertTrue(QueueFile(File(directory, "active-play-queue.json")).write(old))
        assertTrue(QueueFile(File(directory, "music-play-queue.json")).write(current))
        val files = QueueFiles(directory)
        assertNull(files.read(false))
        assertEquals(current, files.read(true))
        assertTrue(files.write(true, QueueSnapshot.EMPTY))
        assertEquals(QueueSnapshot.EMPTY, files.read(true))
        assertNull(files.read(false))
    }

    @Test
    fun shuffleSavedMusicKeepsSelectionAndRestoresTheExactOrder() = inDirectory { directory ->
        val files = QueueFiles(directory)
        val video = QueueSnapshot(listOf(item("v")), "v", 3500, 0, null, null)
        val music = QueueSnapshot(listOf(item("a"), item("b"), item("c")), "b", 4800, 1,
            null, null, true)
        assertTrue(files.write(false, video))
        assertTrue(files.write(true, music))
        assertTrue(files.shuffleMusic(null))
        val shuffled = checkNotNull(files.read(true))
        assertEquals("b", shuffled.entries.first().uuid)
        assertEquals(music.selectedId, shuffled.selectedId)
        assertEquals(music.positionMs, shuffled.positionMs)
        assertEquals(music.repeatMode, shuffled.repeatMode)
        assertEquals(listOf("a", "b", "c"), shuffled.originalOrder)
        assertTrue(files.shuffleMusic(true))
        assertEquals(shuffled, files.read(true))
        assertTrue(files.shuffleMusic(false))
        assertEquals(music, files.read(true))
        assertEquals(video, files.read(false))
    }

    @Test
    fun offlineEnqueueNextPreservesShuffleProgressAndUnreadMusic() = inDirectory { directory ->
        val video = QueueSnapshot(listOf(item("v")), "v", 3500, 0, null, null)
        val music = QueueSnapshot(listOf(item("a"), item("b")), "a", 4800, 1,
            listOf("b", "a"), null, true)
        assertTrue(QueueFile(File(directory, "active-play-queue.json")).write(video))
        val files = QueueFiles(directory)
        assertTrue(files.write(true, music))
        val progress = AllMusicProgress(listOf(MusicCursor.Local(2, 32)), setOf("seen"))
        val incoming = AllMusicPlayQueue(0, listOf(item("c"), item("d")), progress).withMusicMode()
        assertTrue(files.enqueue(incoming, next = true, ordered = true))
        assertTrue(files.enqueue(SinglePlayQueue(item("v"), false), next = false, ordered = false))
        val reopened = QueueFiles(directory)
        val updated = checkNotNull(reopened.read(true))
        assertEquals(listOf("a", "c", "d", "b"), updated.entries.map { it.uuid })
        assertEquals(listOf("b", "a", "c", "d"), updated.originalOrder)
        assertEquals("a", updated.selectedId)
        assertEquals(4800L, updated.positionMs)
        assertEquals(1, updated.repeatMode)
        assertEquals(progress, updated.musicSections.single().progress)
        assertEquals(3, updated.musicSections.single().end)
        val other = checkNotNull(reopened.read(false))
        assertEquals(2, other.entries.map { it.uuid }.distinct().size)
        assertEquals("v", other.selectedId)
        assertEquals(3500L, other.positionMs)
        assertTrue(reopened.write(false, QueueSnapshot.EMPTY))
        assertEquals(updated, reopened.read(true))
    }
}

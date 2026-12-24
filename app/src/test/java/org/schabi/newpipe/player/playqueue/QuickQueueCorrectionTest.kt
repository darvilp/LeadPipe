package org.schabi.newpipe.player.playqueue

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.schabi.newpipe.player.QuickQueueCorrection
import org.schabi.newpipe.player.QuickQueueCorrection.Result
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem

class QuickQueueCorrectionTest {
    private fun item(id: String, url: String = "https://example.com/$id") =
        PlayerMediaItem.Builder().serviceId(0).uuid(id).url(url).build()

    @Test
    fun moveOnlyTouchesTheAddedSlotEvenAfterAnotherTapAndReordering() {
        val original = item("first")
        val added = item("second", original.url)
        val later = item("third")
        val source = SinglePlayQueue(0, listOf(original, added, later))
        val correction = QuickQueueCorrection(added, fromMusic = false, next = false)
        source.move(1, 2)
        assertEquals(Result.MOVED, correction.removePending(source))
        assertEquals(listOf(original, later), source.streams)
        assertSame(original, source.item)
        assertEquals(Result.COPIED, correction.removePending(source))
        assertEquals(listOf(original, later), source.streams)
    }

    @Test
    fun neverRemovesAnItemThatStartedPlaying() {
        val added = item("added")
        val queue = SinglePlayQueue(0, listOf(item("playing"), added)).withMusicMode()
        val correction = QuickQueueCorrection(added, fromMusic = true, next = true)
        queue.index = 1
        assertEquals(Result.COPIED, correction.removePending(queue))
        assertSame(added, queue.item)
        assertEquals(2, queue.size())
    }

    @Test
    fun bothDirectionsPreserveNextOrAppendAndKeepTheDestinationSelection() {
        for (music in listOf(true, false)) {
            for (next in listOf(true, false)) {
                val playing = item("playing")
                val later = item("later")
                val target = SinglePlayQueue(0, listOf(playing, later))
                if (music) target.withMusicMode()
                val added = item("added")
                val accepted = QuickQueueCorrection(added, !music, next).addTo(target)
                assertNotEquals(accepted.uuid, added.uuid)
                assertEquals(added.url, accepted.url)
                assertEquals(if (next) 1 else 2, target.indexOf(accepted))
                assertSame(playing, target.item)
            }
        }
    }

    @Test
    fun aMatchingAutomaticSuggestionBecomesAStableManualAddition() {
        val target = SinglePlayQueue(0, listOf(item("playing"))).withMusicMode()
        val automatic = item("auto")
        target.appendAutoQueued(listOf(automatic))
        val slot = item("added", automatic.url)
        val accepted = QuickQueueCorrection(slot, false, false).addTo(target)
        target.append(item("later"))
        assertNotEquals(automatic.uuid, accepted.uuid)
        assertEquals(listOf("playing", accepted.uuid, "later"), target.streams.map { it.uuid })
    }

    @Test
    fun equivalentYoutubeLinksDoNotDuplicateTheTarget() {
        val alreadyQueued = item("first", "https://music.youtube.com/watch?v=aaaaAAAAaaa")
        val added = item("second", "https://www.youtube.com/watch?v=aaaaAAAAaaa")
        val target = SinglePlayQueue(0, listOf(alreadyQueued)).withMusicMode()
        assertSame(alreadyQueued, QuickQueueCorrection(added, false, true).addTo(target))
        assertEquals(1, target.size())
    }
}

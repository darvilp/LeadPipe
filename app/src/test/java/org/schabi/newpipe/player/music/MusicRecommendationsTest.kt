package org.schabi.newpipe.player.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.player.playqueue.QueueRecommendations
import org.schabi.newpipe.player.playqueue.QueueSnapshot
import org.schabi.newpipe.player.playqueue.SinglePlayQueue

class MusicRecommendationsTest {
    @Test
    fun cachedZuluTopicNamesStillMatchTheArtist() {
        val cached = song("aaaaAAAAaaa", "Cartoons - Isihloko")
        assertEquals("Cartoons", MusicRecommendations.artistName(cached.uploaderName))
        assertEquals(listOf(cached), MusicRecommendations.songsFromArtist(
            listOf(cached), "Cartoons - Topic", null,
        ))
        assertEquals("Isihloko", MusicRecommendations.artistName("Isihloko"))
        assertEquals("Cartoons - Isihloko Live", MusicRecommendations.artistName("Cartoons - Isihloko Live"))
    }

    @Test
    fun artistSongsUseTheArtistIdWithANameFallbackAndKeepSearchOrder() {
        val artistId = "UC-artist"
        val differentArtist = song("aaaaAAAAaaa", "Smile.dk").apply { uploaderId = "UC-other" }
        val first = song("bbbbBBBBbbb", "Credited Display Name").apply { uploaderId = artistId }
        val duplicate = StreamInfoItem(0, "https://www.youtube.com/watch?v=bbbbBBBBbbb", "Duplicate",
            StreamType.VIDEO_STREAM).apply { uploaderId = artistId }
        val fallback = song("ccccCCCCccc", "SMILE.DK - Topic")
        val cover = song("ddddDDDDddd", "Other Artist")

        assertEquals(
            listOf(first, fallback),
            MusicRecommendations.songsFromArtist(
                listOf(differentArtist, first, duplicate, cover, fallback), "Smile.dk", artistId,
            ),
        )
    }

    @Test
    fun artistSongsApplyTheLimitAfterFilteringAndDeduplicating() {
        val unrelated = (0..26).map { song("other%06d".format(it), "Other Artist") }
        val artistSongs = (0..28).map { song("track%06d".format(it), "Artist") }
        val items = unrelated + List(26) { artistSongs.first() } + artistSongs.drop(1)

        assertEquals(artistSongs.take(25), MusicRecommendations.songsFromArtist(items, "Artist", null))
    }

    @Test
    fun picksTheFirstUnqueuedSongEvenWhenItIsByADifferentArtist() {
        val duplicate = song("SbROFJzWNpc", "Smile.dk")
        val next = song("bbbbBBBBbbb", "Other Artist")
        val sameArtist = song("ccccCCCCccc", "Smile.dk")
        val queued = listOf(PlayerMediaItem.forStreamInfoItem(
            duplicate, "https://www.youtube.com/watch?v=SbROFJzWNpc",
        ))

        val songs = MusicRecommendations.songsFromSearch(listOf(duplicate, next, sameArtist))
        assertEquals(next, QueueRecommendations.nextAutomatic(songs.asSequence(), queued))
        assertNull(QueueRecommendations.nextAutomatic(sequenceOf(duplicate), queued))
    }

    @Test
    fun musicBatchAddsSongsByDifferentArtistsAndSkipsDuplicatesAndOtherResults() {
        val current = song("SbROFJzWNpc", "Smile.dk")
        val queue = SinglePlayQueue(current, "https://www.youtube.com/watch?v=SbROFJzWNpc")
            .withMusicMode()
        val first = song("bbbbBBBBbbb", "Other Artist")
        val second = song("ccccCCCCccc", "Two Collaborators")
        val playlist = PlaylistInfoItem(0, "https://music.youtube.com/playlist?list=PLexample", "Mix")
        val live = StreamInfoItem(0, "https://www.youtube.com/watch?v=ddddDDDDddd", "Live", StreamType.LIVE_STREAM)
        val otherService = StreamInfoItem(
            ServiceList.BiliBili.serviceId, "https://example.invalid/track", "Track", StreamType.VIDEO_STREAM,
        )
        val songs = MusicRecommendations.songsFromSearch(
            listOf(playlist, live, otherService, current, first, second),
        )

        assertEquals(listOf(current, first, second), songs)
        assertEquals(2, QueueRecommendations.appendUpNext(queue, listOf(songs)))
        assertEquals(0, QueueRecommendations.appendUpNext(queue, listOf(songs)))
        assertEquals(listOf("Smile.dk", "Other Artist", "Two Collaborators"), queue.streams.map { it.uploader })
    }

    @Test
    fun musicQueueRestoresWithTheCanonicalYoutubeUrl() {
        val track = song("aaaaAAAAaaa", "The Artist")
        val queue = MusicMode.queueFor(track)
        val payload = queue.snapshot(1200, 0).encode()
        val restored = checkNotNull(PlayQueue.restore(checkNotNull(QueueSnapshot.decode(payload))))

        assertEquals(true, restored.isMusicMode)
        assertEquals("https://www.youtube.com/watch?v=aaaaAAAAaaa", restored.item?.url)
        assertEquals(1200L, restored.getRecoveryPosition(restored.index))
        val legacy = payload.replace("\"musicMode\":true,", "")
        assertEquals(false, QueueSnapshot.decode(legacy)?.musicMode)
    }

    @Test
    fun togglingModeKeepsTheSelectedTrackAndManualEntriesAndDropsThePendingSuggestion() {
        val current = song("aaaaAAAAaaa", "Artist")
        val later = song("bbbbBBBBbbb", "Artist")
        val suggestion = song("ccccCCCCccc", "Artist")
        val queue = SinglePlayQueue(listOf(later, current, later), 1)
        queue.appendAutoQueued(listOf(PlayerMediaItem.forStreamInfoItem(suggestion)))
        val original = queue.streams.take(3)
        queue.setRecovery(1, 4200L)

        assertEquals(true, queue.changeMusicMode(true))
        assertEquals(original, queue.streams)
        assertEquals(1, queue.index)
        assertEquals(4200L, queue.getRecoveryPosition(queue.item!!))
        assertEquals(true, queue.snapshot(4200L, 0).musicMode)

        queue.appendAutoQueued(listOf(PlayerMediaItem.forStreamInfoItem(suggestion)))
        queue.index = 3
        assertEquals(true, queue.changeMusicMode(false))
        assertEquals(suggestion.url, queue.item?.url)
        assertEquals(4, queue.size())
        assertEquals(false, queue.snapshot(4200L, 0).musicMode)
    }

    @Test
    fun wholeQueueSearchesOnlyDistinctYoutubeArtistsWithinTheLimit() {
        val queue = listOf(
            song("aaaaAAAAaaa", "the artist - Topic"),
            song("bbbbBBBBbbb", "DJ Two"),
            song("ccccCCCCccc", "DJ TWO"),
            song("ddddDDDDddd", " "),
            song("eeeeEEEEeee", "Third"),
            song("ffffFFFFfff", "Fourth"),
            song("ggggGGGGggg", "Fifth"),
            song("hhhhHHHHhhh", "Sixth"),
        ).map { PlayerMediaItem.forStreamInfoItem(it) }

        assertEquals(
            listOf("The Artist", "DJ Two", "Third", "Fourth", "Fifth"),
            MusicRecommendations.artistsForBatch("The Artist", queue),
        )
    }

    private fun song(id: String, artist: String) = StreamInfoItem(
        0, "https://music.youtube.com/watch?v=$id", id, StreamType.AUDIO_STREAM,
    ).apply { uploaderName = artist }
}

package org.schabi.newpipe.database.stream.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.core.Flowable
import org.schabi.newpipe.database.BasicDAO
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.extractor.stream.StreamType.AUDIO_LIVE_STREAM
import org.schabi.newpipe.extractor.stream.StreamType.LIVE_STREAM

@Dao
abstract class StreamDAO : BasicDAO<StreamEntity> {
    @Query("SELECT * FROM streams")
    abstract override fun getAll(): Flowable<List<StreamEntity>>

    @Query("DELETE FROM streams")
    abstract override fun deleteAll(): Int

    @Query("SELECT * FROM streams WHERE service_id = :serviceId")
    abstract override fun listByService(serviceId: Int): Flowable<List<StreamEntity>>

    @Query("SELECT * FROM streams WHERE url = :url AND service_id = :serviceId LIMIT 1")
    abstract fun findStored(serviceId: Int, url: String): StreamEntity?

    @Query("SELECT * FROM streams WHERE url = :url AND service_id = :serviceId")
    abstract fun getStream(serviceId: Long, url: String): Flowable<List<StreamEntity>>

    @Query("UPDATE streams SET uploader_url = :uploaderUrl WHERE url = :url AND service_id = :serviceId")
    abstract fun setUploaderUrl(serviceId: Long, url: String, uploaderUrl: String): Completable

    @Query("SELECT * FROM streams WHERE service_id = :serviceId AND url IN (:urls)")
    internal abstract fun getByUrls(serviceId: Int, urls: List<String>): List<StreamEntity>

    @Query("SELECT url FROM streams WHERE service_id = :serviceId AND url IN (:urls)")
    internal abstract fun existingUrls(serviceId: Int, urls: List<String>): List<String>

    @Transaction
    open fun upsert(newerStream: StreamEntity): Long {
        val previous = getByUrls(newerStream.serviceId, listOf(newerStream.url)).singleOrNull()
        if (previous == null) {
            newerStream.uid = insert(newerStream)
        } else {
            mergeMetadata(newerStream, previous)
            if (newerStream != previous) update(newerStream)
        }
        return newerStream.uid
    }

    @Transaction
    open fun upsertAll(streams: List<StreamEntity>): List<Long> {
        val inserts = ArrayList<StreamEntity>()
        val updates = ArrayList<StreamEntity>()
        val duplicates = ArrayList<List<StreamEntity>>()

        for ((serviceId, group) in streams.groupBy { it.serviceId }) {
            val byUrl = group.groupBy { it.url }
            for (urls in byUrl.keys.chunked(500)) {
                val stored = getByUrls(serviceId, urls).associateBy { it.url }
                for (url in urls) {
                    val matches = byUrl.getValue(url)
                    val previous = stored[url]
                    if (matches.size > 1) duplicates.add(matches)
                    // Duplicate entries share an ID. Preserve their order and let the final
                    // entry supply the metadata, just as sequential upserts would.
                    var current = previous
                    for (stream in matches) {
                        if (current != null) mergeMetadata(stream, current)
                        current = stream
                    }
                    val latest = matches.last()
                    if (previous == null) inserts.add(latest)
                    else if (previous != latest) updates.add(latest)
                }
            }
        }

        val insertedIds = if (inserts.isEmpty()) emptyList() else insertAll(inserts)
        insertedIds.forEachIndexed { index, id -> inserts[index].uid = id }
        if (updates.isNotEmpty()) update(updates)

        for (matches in duplicates) {
            val id = matches.last().uid
            matches.forEach { it.uid = id }
        }
        return streams.map { it.uid }
    }

    private fun mergeMetadata(newerStream: StreamEntity, existing: StreamEntity) {
        newerStream.uid = existing.uid
        // Room stores dates as UTC epoch milliseconds. Equivalent instants need no write.
        if (newerStream.uploadDate?.toInstant()?.toEpochMilli() == existing.uploadDate?.toInstant()?.toEpochMilli()) {
            newerStream.uploadDate = existing.uploadDate
        }

        val isNewerStreamLive = newerStream.streamType == AUDIO_LIVE_STREAM || newerStream.streamType == LIVE_STREAM
        if (!isNewerStreamLive) {

            // Use the existent upload date if the newer stream does not have a better precision
            // (i.e. is an approximation). This is done to prevent unnecessary changes.
            val hasBetterPrecision =
                newerStream.uploadDate != null && newerStream.isUploadDateApproximation != true
            // An archive's publication time may differ from the start of the live broadcast.
            val wasLive = existing.streamType == LIVE_STREAM ||
                existing.streamType == AUDIO_LIVE_STREAM
            if (existing.uploadDate != null && !hasBetterPrecision &&
                (!wasLive || newerStream.uploadDate == null)
            ) {
                newerStream.uploadDate = existing.uploadDate
                newerStream.textualUploadDate = existing.textualUploadDate
                newerStream.isUploadDateApproximation = existing.isUploadDateApproximation
            }

            if (existing.duration > 0 && newerStream.duration < 0) {
                newerStream.duration = existing.duration
            }
        }
    }

    @Query(
        """
        DELETE FROM streams WHERE

        NOT EXISTS (SELECT 1 FROM stream_history sh
        WHERE sh.stream_id = streams.uid)

        AND NOT EXISTS (SELECT 1 FROM playlist_stream_join ps
        WHERE ps.stream_id = streams.uid)

        AND NOT EXISTS (SELECT 1 FROM feed f
        WHERE f.stream_id = streams.uid)
        """
    )
    abstract fun deleteOrphans(): Int
}

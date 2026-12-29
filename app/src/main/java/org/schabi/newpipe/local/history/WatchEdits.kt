package org.schabi.newpipe.local.history

import androidx.fragment.app.Fragment
import androidx.preference.PreferenceManager
import com.google.android.material.snackbar.Snackbar
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.R
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.history.model.StreamHistoryEntity
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.database.stream.model.StreamStateEntity
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.util.ExtractorHelper
import org.schabi.newpipe.util.StreamTypeUtil
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.concurrent.Callable

/** Change shared resume positions without seeking the player or rewriting real views. */
object WatchEdits {
    internal data class Edit(
        val id: Long, val before: Long?, val after: Long,
        val history: StreamHistoryEntity?, val addedHistory: Boolean
    )

    internal data class Batch(val edits: List<Edit>, val skipped: Int)

    internal fun apply(db: AppDatabase, items: List<StreamEntity>, watched: Boolean): Batch {
        val streams = db.streamDAO()
        val states = db.streamStateDAO()
        val history = db.streamHistoryDAO()
        val unique = items.distinctBy { it.serviceId to it.url }
        return db.runInTransaction(Callable {
            var skipped = 0
            val edits = unique.mapNotNull { item ->
                val existing = streams.findStored(item.serviceId, item.url)
                val duration = existing?.duration?.takeIf { it > 0 } ?: item.duration
                if (StreamTypeUtil.isLiveStream(item.streamType) || (watched && duration <= 0)) {
                    skipped++
                    return@mapNotNull null
                }
                if (!watched && existing == null) return@mapNotNull null
                val id = if (existing == null || existing.duration <= 0 && watched) {
                    streams.upsert(item)
                } else existing.uid
                val before = states.current(id)?.progressMillis
                val target = if (watched) duration * 1000 else 0L
                val previous = history.getLatestEntry(id)
                val add = watched && previous == null
                if (!add && before == target) return@mapNotNull null
                if (!watched && before == null && previous == null) return@mapNotNull null
                if (add) history.insert(StreamHistoryEntity(id, OffsetDateTime.now(ZoneOffset.UTC), 0))
                // A zero state distinguishes a reset from legacy history with no stored state.
                states.upsert(StreamStateEntity(id, target))
                Edit(id, before, target, if (add) history.getLatestEntry(id) else previous, add)
            }
            Batch(edits, skipped)
        })
    }

    // A metadata request must never hold Room's writer while playback updates progress.
    internal fun resolveAndApply(
        db: AppDatabase,
        items: List<StreamEntity>,
        watched: Boolean,
        enabled: () -> Boolean,
        resolve: (StreamEntity) -> StreamEntity
    ): Batch {
        val item = items.singleOrNull()
        val resolved = if (watched && item != null && item.duration < 0 &&
            !StreamTypeUtil.isLiveStream(item.streamType) &&
            (db.streamDAO().findStored(item.serviceId, item.url)?.duration ?: 0) <= 0
        ) listOf(resolve(item)) else items
        return if (enabled()) apply(db, resolved, watched) else Batch(emptyList(), 0)
    }

    internal fun undo(db: AppDatabase, batch: Batch): Int = db.runInTransaction(Callable {
        val states = db.streamStateDAO()
        val history = db.streamHistoryDAO()
        batch.edits.count { change ->
            val latest = history.getLatestEntry(change.id)
            if (states.current(change.id)?.progressMillis != change.after ||
                latest?.accessDate != change.history?.accessDate ||
                latest?.repeatCount != change.history?.repeatCount
            ) return@count false
            if (change.before == null) states.deleteState(change.id)
            else states.upsert(StreamStateEntity(change.id, change.before))
            if (change.addedHistory && latest != null) history.delete(latest)
            true
        }
    })

    @JvmStatic
    fun mark(fragment: Fragment, item: StreamInfoItem, watched: Boolean) =
        mark(fragment, listOf(StreamEntity(item)), watched)

    @JvmStatic
    fun mark(fragment: Fragment, items: List<StreamEntity>, watched: Boolean) {
        val context = fragment.context?.applicationContext ?: return
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val key = context.getString(R.string.enable_watch_history_key)
        if (!prefs.getBoolean(key, true) || items.isEmpty()) return
        val db = NewPipeDatabase.getInstance(context)
        fun message(text: String): Snackbar? = fragment.view?.let {
            Snackbar.make(it, text, Snackbar.LENGTH_LONG)
        }
        fun failed() = message(context.getString(R.string.watch_edit_failed))?.show()

        Single.fromCallable {
            resolveAndApply(db, items, watched, { prefs.getBoolean(key, true) }) { item ->
                StreamEntity(ExtractorHelper.getStreamInfo(item.serviceId, item.url, false).blockingGet())
            }
        }.subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread()).subscribe({ batch ->
            val label = if (watched) R.string.watch_marked_count else R.string.watch_reset_count
            val changed = batch.edits.size
            val result = if (changed > 0) context.getString(label, changed)
                else context.getString(R.string.watch_no_changes)
            val bar = message(if (batch.skipped > 0) context.getString(
                R.string.watch_edit_skipped, result, batch.skipped) else result) ?: return@subscribe
            if (changed > 0) bar.setAction(R.string.undo) {
                Single.fromCallable { undo(db, batch) }.subscribeOn(Schedulers.io())
                    .observeOn(AndroidSchedulers.mainThread()).subscribe({ restored ->
                        if (restored != changed) message(context.getString(R.string.watch_edit_updated))?.show()
                    }, { failed() })
            }
            bar.show()
        }, { failed() })
    }
}

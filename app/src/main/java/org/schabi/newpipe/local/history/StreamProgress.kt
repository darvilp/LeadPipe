package org.schabi.newpipe.local.history

import android.util.Log
import androidx.annotation.MainThread
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.disposables.Disposable
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.database.stream.dao.StreamStateDAO

/** Collect rows attached in the same UI turn and keep each query only while it has listeners. */
class StreamProgress(private val table: StreamStateDAO) {
    private class Row(val serviceId: Int, val url: String, val render: (Long?) -> Unit) {
        var progress: Long? = null
        var loaded = false
        var cancel: () -> Unit = {}
    }

    private val pending = mutableSetOf<Row>()

    @MainThread
    fun observe(serviceId: Int, url: String, render: (Long?) -> Unit): Disposable {
        val row = Row(serviceId, url, render)
        row.cancel = { pending.remove(row) }
        pending.add(row)
        if (pending.size == 1) AndroidSchedulers.mainThread().scheduleDirect(::flush)
        return Disposable.fromAction { row.cancel() }
    }

    private fun flush() {
        val groups = pending.groupBy { it.serviceId }
        pending.clear()
        groups.forEach { (serviceId, rows) ->
            rows.chunked(500).forEach { batch ->
                val active = batch.toMutableSet()
                val updates = table.observeProgress(serviceId, batch.map { it.url }.distinct())
                    .subscribeOn(Schedulers.io())
                    .map { results -> results.associate { it.url to it.progressMillis } }
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe({ snapshot ->
                        for (row in active) {
                            val progress = snapshot[row.url]
                            if (!row.loaded || row.progress != progress) {
                                row.loaded = true
                                row.progress = progress
                                row.render(progress)
                            }
                        }
                    }, { Log.e("StreamProgress", "Could not load playback progress", it) })

                for (row in active) {
                    row.cancel = {
                        active.remove(row)
                        if (active.isEmpty()) updates.dispose()
                    }
                }
            }
        }
    }
}

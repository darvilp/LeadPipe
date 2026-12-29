package org.schabi.newpipe.info_list.holder

import android.view.View
import io.reactivex.rxjava3.disposables.Disposable
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.local.history.HistoryRecordManager
import org.schabi.newpipe.views.AnimatedProgressBar
import java.util.concurrent.TimeUnit

internal class StreamProgressBinding(private val view: View) : View.OnAttachStateChangeListener {
    private var subscribe: (() -> Disposable)? = null
    private var updates: Disposable? = null

    init {
        view.addOnAttachStateChangeListener(this)
    }

    fun bind(item: StreamInfoItem, history: HistoryRecordManager?, bar: AnimatedProgressBar) {
        bind(item, history) { seconds ->
            bar.visibility = if (seconds == null) View.GONE else View.VISIBLE
            if (seconds != null) {
                bar.max = item.duration.toInt()
                bar.progress = seconds.toInt()
            }
        }
    }

    fun bind(item: StreamInfoItem?, history: HistoryRecordManager?, render: (Long?) -> Unit) {
        updates?.dispose()
        updates = null
        subscribe = null
        render(null)
        if (history == null || item == null || item.duration <= 0 || item.url.isNullOrEmpty()) return
        subscribe = {
            history.streamProgress.observe(item.serviceId, item.url) { millis ->
                render(millis?.let { TimeUnit.MILLISECONDS.toSeconds(it) })
            }
        }
        if (view.isAttachedToWindow) onViewAttachedToWindow(view)
    }

    override fun onViewAttachedToWindow(v: View) {
        updates = subscribe?.invoke()
    }

    override fun onViewDetachedFromWindow(v: View) {
        updates?.dispose()
        updates = null
    }
}

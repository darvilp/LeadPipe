package org.schabi.newpipe.player.mediasource

import android.os.Handler
import android.os.HandlerThread
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.exoplayer2.analytics.PlayerId
import com.google.android.exoplayer2.source.MediaSource
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class ManagedMediaSourcePlaylistTest {
    @Test
    fun preparingNextQueueDoesNotRequireThePreviousPlayerToFinishReleasing() {
        val first = ManagedMediaSourcePlaylist().apply { expand() }.parentMediaSource
        val next = ManagedMediaSourcePlaylist().apply { insertPlaceholders(0, 2) }.parentMediaSource
        val caller = MediaSource.MediaSourceCaller { _, _ -> }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val thread = HandlerThread("next-playback").apply { start() }
        try {
            instrumentation.runOnMainSync { first.prepareSource(caller, null, PlayerId.UNSET) }
            try {
                val task = FutureTask {
                    next.prepareSource(caller, null, PlayerId.UNSET)
                    next.releaseSource(caller)
                }
                Handler(thread.looper).post(task)
                task.get(5, TimeUnit.SECONDS)
            } finally {
                instrumentation.runOnMainSync { first.releaseSource(caller) }
            }
        } finally {
            thread.quitSafely()
        }
    }
}

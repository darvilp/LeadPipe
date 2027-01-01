package org.schabi.newpipe

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.TrafficStats
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.io.File

/** Only registered in the opt-in profiling APK. The ADB shell holds DUMP. */
internal class BatteryProfiler : BroadcastReceiver() {
    private var recording = false

    fun register(app: Application) {
        ContextCompat.registerReceiver(
            app, this, IntentFilter("${app.packageName}.PROFILE"),
            "android.permission.DUMP", null, ContextCompat.RECEIVER_EXPORTED
        )
    }

    override fun onReceive(context: Context, intent: Intent) {
        val seconds = intent.getIntExtra("seconds", 0)
        val sample = intent.getBooleanExtra("sample", false)
        val token = intent.getStringExtra("token") ?: return
        if (!token.matches(Regex("[0-9a-f]{16}")) || seconds !in 5..1800 ||
            (sample && seconds > 60) || recording
        ) return

        val summary = File(context.cacheDir, "battery.json")
        val trace = File(context.cacheDir, "battery.trace")
        summary.delete()
        trace.delete()
        if (sample) {
            try {
                Debug.startMethodTracingSampling(trace.path, 8 * 1024 * 1024, 10_000)
            } catch (_: RuntimeException) {
                setResultData("sampling unavailable")
                return
            }
        }
        recording = true
        val before = counters()
        // No polling, wake lock or screen changes. Deep sleep can extend the elapsed interval.
        Handler(Looper.getMainLooper()).postDelayed({
            val after = counters()
            recording = false
            val traceReady = sample && runCatching { Debug.stopMethodTracing() }.isSuccess
            val result = JSONObject().put("token", token).put("sampled", traceReady)
            for ((key, end) in after) {
                val start = before[key] ?: continue
                if (end >= start && start >= 0) result.put(key, end - start)
            }
            // An evicted cache or failed write simply ends the capture without a report.
            runCatching { summary.writeText(result.toString()) }
        }, seconds * 1000L)
        setResultData(token)
    }

    private fun counters(): Map<String, Long> = buildMap {
        put("elapsed_ms", SystemClock.elapsedRealtime())
        put("awake_ms", SystemClock.uptimeMillis())
        put("process_cpu_ms", Process.getElapsedCpuTime())
        put("main_cpu_ns", Debug.threadCpuTimeNanos())
        put("uid_rx_bytes", TrafficStats.getUidRxBytes(Process.myUid()))
        put("uid_tx_bytes", TrafficStats.getUidTxBytes(Process.myUid()))
        val stats = Debug.getRuntimeStats()
        stats["art.gc.bytes-allocated"]?.toLongOrNull()?.let { put("allocated_bytes", it) }
        stats["art.gc.gc-count"]?.toLongOrNull()?.let { put("gc_count", it) }
        stats["art.gc.gc-time"]?.toLongOrNull()?.let { put("gc_ms", it) }
        // These are process counters. wchar also includes writes to sockets and pipes.
        runCatching {
            File("/proc/self/io").forEachLine { line ->
                val key = line.substringBefore(':')
                if (key in listOf("wchar", "syscw", "write_bytes")) {
                    line.substringAfter(':').trim().toLongOrNull()?.let { put(key, it) }
                }
            }
        }
    }
}

# Profiling battery-related work

LeadPipe Energy is a separate debug app with its own data. It does not open the stable app’s queues or settings. Record comparable workloads on the same device. These counters can explain CPU use, allocation pressure, writes and network activity. They cannot establish battery life or energy in mAh.

## Build and capture

Use the pinned client and extractor together. Enable the same buffer-ahead setting as the distributed app.

```sh
./gradlew -PbatteryProfiling=true -PbufferAheadPrototype=true :app:assembleDebug
adb devices
adb -s SERIAL install -r app/build/outputs/apk/debug/*-arm64-v8a-debug.apk
```

Choose the APK matching the device ABI. Open **LeadPipe Energy** and get to the state to measure. Use Python 3 and ADB from the host.

```sh
python3 tools/profiling/battery.py --serial SERIAL --seconds 180 > music.json
python3 tools/profiling/battery.py --serial SERIAL --seconds 20 --trace music.trace > sampled.json
python3 -B -m unittest discover -s tools/profiling
```

The first command takes two readings. It never polls during the interval, resets battery history, holds a wake lock or changes the display. The app uses Android uptime for its stop callback. Sleep can extend the window. Check the actual elapsed and awake times and keep the app process alive. If the phone sleeps through the end of an idle test, wake it before the host times out.

Run the second command separately during a reproducible spike. It starts a bounded 10 ms ART method sample. Tracing changes CPU and allocation costs. Compare ordinary captures for improvements. Use sampled captures for attribution. The script ranks the deepest LeadPipe or extractor method on each observed stack, including time spent in libraries called from that method. The ranking uses differences in per-thread CPU timestamps between stack changes. It can miss short methods and the start or end of a thread. Totals need not match process CPU. Open the trace in Android Studio for caller stacks or unsupported formats.

## Interpreting a run

| Reading | Meaning |
| --- | --- |
| `process_cpu_ms`, `cpu_ms_per_minute` | CPU across app threads, raw and normalized by elapsed time. Separate WebView renderer and media services are outside the process. |
| `main_cpu_ns` | CPU consumed on the UI thread. Compare within the same scenario. |
| `allocated_bytes`, `gc_count`, `gc_ms` | Managed heap allocation and garbage collection deltas. |
| `syscw`, `wchar`, `write_bytes` | Process write calls, bytes sent to write calls including sockets, and kernel storage accounting. These are different measures. |
| `uid_rx_bytes`, `uid_tx_bytes` | All traffic for the app UID, including thumbnails, refreshes and playback. |
| `elapsed_ms`, `awake_ms` | Elapsed and device uptime deltas. Awake time includes work by the rest of the system. |

Unavailable counters are omitted. Allow the app and network to settle, keep brightness, radio, resolution, queue and cache state comparable, and repeat each run at least three times. Compare medians. For actual energy use, repeat on a physical device with Android Studio Power Profiler or a supported power monitor and verify the result on the normal client. Emulators cannot measure battery savings.

## Useful comparisons

| Workload | What to compare |
| --- | --- |
| Paused player vs empty home screen | Look for recurring playback work after buffering finishes. |
| Audio with the screen off | Keep the same track, codec and network. Compare a short queue and a shuffled queue with hundreds of entries. Check resume position afterwards. |
| Feed refresh and scrolling | Compare the same subscriptions with full fetch and RSS separately. Look at bytes, allocations and extractor CPU. Keep notification settings fixed. |
| Playback with chat or timed comments | Use the same source and compare visible and hidden overlays. Check subtitle timing. |
| Phone controlling a TV | Reopen the remote rapidly. State updates should stay at one periodic update per second while watching and stop when the last observer leaves. |

## Scope and privacy

Only the profiling APK registers the receiver. It requires Android’s DUMP permission, and the script reads private cache files through `run-as`. The aggregate report contains no URLs, queries, media titles, credentials or stack traces. The optional raw trace can contain sensitive thread names. Keep it local and out of version control. The next capture replaces the app’s cached report and removes the previous trace. The script never targets the stable package. Standard debug diagnostics and ART itself can affect results. The profiling build skips Stetho.

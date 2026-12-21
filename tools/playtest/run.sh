#!/usr/bin/env bash
# This runner requires a fresh, disposable Actions emulator. Never clear an existing install.
set -euo pipefail
cd "$(dirname "$0")/../.."
[[ "${GITHUB_ACTIONS:-}" == true && $(adb get-serialno) == emulator-* ]]
[[ $(adb shell getprop ro.kernel.qemu | tr -d '\r') == 1 ]]
pkg=InfinityLoop1309.NewPipeEnhanced.debug.allfeatures
if adb shell pm path "$pkg" | grep -q '^package:'; then
    echo "Refusing to overwrite a pre-existing install"
    exit 1
fi
adb install app/build/outputs/apk/debug/*-x86_64-debug.apk
adb install -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell svc power stayon true
adb shell wm dismiss-keyguard
# Exercise both the phone and large-landscape resources.
if [[ "$ANIMATIONS" == true ]]; then
    adb shell wm size 480x960
    layout=grid
else
    adb shell wm size 400x840
    layout=list
fi
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell settings put system screen_off_timeout 900000
export ADB
ADB="$(command -v adb)"
mkdir -p evidence
git rev-parse HEAD > evidence/source.txt
adb shell getprop ro.build.fingerprint >> evidence/source.txt
adb shell wm size >> evidence/source.txt
echo "Layout $layout · Animations $ANIMATIONS" >> evidence/source.txt
results=0
flows=(playNow enqueueNext coveredVideoControl)
if [[ "${BASELINE:-}" != true ]]; then
    flows+=(musicHome miniFullscreen queueRotation playlistDrag androidAuto)
    if [[ "${ROUTINE:-}" != true ]]; then
        flows+=(playNow-{2..5} enqueueNext-{2..5})
    fi
fi
for flow in "${flows[@]}"; do
    dest="evidence/$flow"
    mkdir -p "$dest"
    adb logcat -c
    # Each journey starts on its own empty disposable installation.
    adb shell pm clear "$pkg" >/dev/null
    adb shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS
    if [[ "${ROUTINE:-}" != true ]]; then
        # Duplicate playback on the synthetic emulator. No microphone, raw media or
        # application data is uploaded. Missing audio is reported independently.
        wav="$RUNNER_TEMP/$flow.wav"
        "$RUNNER_TEMP/scrcpy-linux-x86_64-v3.3.4/scrcpy" --no-window --no-video --no-control \
            --no-playback --audio-source=playback --audio-dup --audio-codec=raw \
            --record="$wav" > "$dest/monitor.txt" 2>&1 &
        recorder=$!
    fi
    timeout 100 adb shell am instrument -w -r -e disposablePlaytest true -e layout "$layout" \
        -e class "org.schabi.newpipe.player.PlaybackPlaytest#${flow%%-*}" \
        "$pkg.test/androidx.test.runner.AndroidJUnitRunner" > "$dest/test.txt" 2>&1 || true
    if [[ "${ROUTINE:-}" != true ]]; then
        kill -INT "$recorder" || true
        for _ in {1..20}; do
            kill -0 "$recorder" 2>/dev/null || break
            sleep 0.1
        done
        if kill -0 "$recorder" 2>/dev/null; then kill -KILL "$recorder" || true; fi
        wait "$recorder" || true
        if ffmpeg -loglevel error -i "$wav" -ac 1 -ar 16000 -f s16le - | \
                python3 tools/playtest/audio.py > "$dest/tones.txt"; then
            cat "$dest/tones.txt"
        else
            echo "Monitor unavailable. Output measurement inconclusive." > "$dest/tones.txt"
            tail -10 "$dest/monitor.txt"
        fi
    fi
    adb pull "/sdcard/Android/data/$pkg/files/playtest/." "$dest" || true
    adb logcat -d -v monotonic -s Playtest:I PlaybackStartup:I LeadPipeAudio:D AndroidRuntime:E > "$dest/log.txt"
    cat "$dest/steps.txt" || true
    if [[ "${BASELINE:-}" == true && $flow == playNow* ]]; then
        if grep -q 'IllegalStateException: NO_VISIBLE_MOTION_B' "$dest/test.txt" &&
           grep -q 'selected-B.png' "$dest/steps.txt"; then
            echo Reproduced > "$dest/result.txt"
            echo "Reproduced the hidden video on .75"
            continue
        fi
    elif grep -q 'OK (1 test)' "$dest/test.txt" && [[ -s "$dest/steps.txt" ]]; then
        echo Passed > "$dest/result.txt"
        echo "$flow passed"
        continue
    fi
    if grep -q 'IllegalStateException: NO_VISIBLE_MOTION_A' "$dest/test.txt" &&
       ! grep -q 'display calibrated' "$dest/steps.txt"; then
        echo 'Inconclusive (display calibration)' > "$dest/result.txt"
    else
        echo Failed > "$dest/result.txt"
    fi
    tail -55 "$dest/test.txt"
    echo "::error::$flow did not produce the expected result"
    results=1
done
exit "$results"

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
adb shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS
adb shell svc power stayon true
adb shell wm dismiss-keyguard
mkdir -p evidence
git rev-parse HEAD > evidence/source.txt
adb shell getprop ro.build.fingerprint >> evidence/source.txt
results=0
for flow in "$@"; do
    dest="evidence/$flow"
    mkdir -p "$dest"
    adb logcat -c
    # Each journey starts on its own empty disposable installation.
    adb shell pm clear "$pkg" >/dev/null
    adb shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS
    timeout 100 adb shell am instrument -w -r -e disposablePlaytest true \
        -e class "org.schabi.newpipe.player.PlaybackPlaytest#${flow%%-*}" \
        "$pkg.test/androidx.test.runner.AndroidJUnitRunner" > "$dest/test.txt" 2>&1 || true
    adb pull "/sdcard/Android/data/$pkg/files/playtest/." "$dest" || true
    adb logcat -d -v monotonic -s Playtest:I PlaybackStartup:I AndroidRuntime:E > "$dest/log.txt"
    cat "$dest/steps.txt" || true
    if [[ "${BASELINE:-}" == true && $flow == playNow* ]]; then
        if grep -q 'IllegalStateException: NO_VISIBLE_MOTION_B' "$dest/test.txt" &&
           grep -q 'selected-B.png' "$dest/steps.txt"; then
            echo "Reproduced the hidden video on .75"
            continue
        fi
    elif grep -q 'OK (1 test)' "$dest/test.txt" && [[ -s "$dest/steps.txt" ]]; then
        echo "$flow passed"
        continue
    fi
    tail -55 "$dest/test.txt"
    echo "::error::$flow did not produce the expected result"
    results=1
done
exit "$results"

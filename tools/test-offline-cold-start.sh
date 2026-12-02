#!/usr/bin/env bash
# Run against an offline emulator with the app installed. ANDROID_SERIAL selects the device.
set -euo pipefail

package=${1:-InfinityLoop1309.NewPipeEnhanced.debug.allfeatures}
if ! adb shell dumpsys connectivity | grep -E 'Active default network: (none|null)' >/dev/null; then
    echo 'Disconnect the test device from all networks before running the offline launch test.' >&2
    exit 2
fi

adb shell am force-stop "$package"
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER \
    -n "$package/org.schabi.newpipe.MainActivity"
pid=$(adb shell pidof -s "$package")
hierarchy=$(adb shell mktemp /data/local/tmp/pipepipe-offline-ui.XXXXXX)
trap 'adb shell rm -f "$hierarchy"' EXIT
for attempt in {1..5}; do
    adb shell uiautomator dump "$hierarchy" >/dev/null
    window=$(adb shell cat "$hierarchy")
    if [[ $window == *'android:id/aerr_close'* ]]; then
        echo 'Android displayed an application error dialog after offline launch.' >&2
        exit 1
    fi
    if [[ $window == *"package=\"$package\""* ]]; then
        break
    fi
    if [[ $attempt == 5 ]]; then
        echo 'The app did not present an accessible foreground window after offline launch.' >&2
        exit 1
    fi
    sleep 1
done
# The optional decoder startup is posted one second after the activity resumes.
sleep 2
if adb logcat -d --pid="$pid" -s SharedWebViewRuntime:I | grep -F 'creating WebView' >/dev/null; then
    echo 'Offline launch initialized the playback WebView.' >&2
    exit 1
fi
echo 'Offline launch displayed the app without initializing the playback WebView.'

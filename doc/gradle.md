# LeadPipe Gradle options

Use the [maintained client branch](https://github.com/darvilp/LeadPipe/tree/unofficial/all-features) and put the matching `PipePipeExtractor` checkout beside the client. [Recreate the source](../release/README.md#recreate-the-source) explains how to select the exact revisions. The client’s [settings.gradle](../settings.gradle) includes the extractor as a composite build.

## Development checks

From the client directory, these tasks run JVM tests and compile Android instrumentation tests. They leave any connected device alone.

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebugAndroidTest
```

`assembleDebugAndroidTest` compiles the instrumentation APK. The [playback workflow](../release/README.md#playback-checks-in-ci) generates media fixtures and explicitly enables the playback tests on a disposable emulator. Its [runner](../tools/playtest/run.sh) clears the test app’s data between scenarios.

## Debug and test options

Pass `-Pname=value` to Gradle for a single run. These properties in [app/build.gradle](../app/build.gradle) default to `false`.

| Property | Effect |
| --- | --- |
| `-PbufferAheadPrototype=true` | Enables preloading for eligible queue items. See the [buffer probe](../release/README.md#buffer-ahead-prototype) for the local playback test. |
| `-PandroidAutoDiagnostics=true` | Gives the debug app the separate `.aadiag` package suffix and the label **LeadPipe AA Debug**. It has its own settings and data. See the [diagnostic workflow](../.github/workflows/android-auto-diagnostics.yaml). |
| `-PleadPipeSyncTest=true` | Builds **LeadPipe Sync Test** with the `.synctest` suffix and its own data. Produces one `LeadPipe-Sync-Test-<version>.apk` with ABI splits and the release variant disabled. Takes precedence over the Android Auto diagnostics option. |
| `-PunofficialUpgradeProbe=true` | Selects the special upgrade-test runner. Reserve it for the [controlled upgrade probe](../release/README.md#repeat-the-controlled-upgrade-probe) on a disposable device. Omit it for ordinary Android tests. |

The normal debug build shares the release application ID but uses a debug signing key. Use a separate test device for the normal debug build. The Android Auto diagnostics and sync test variants can coexist with a release install. Uninstalling your regular copy can erase its data.

## Signed builds

Use [the release entry point](../release/README.md#one-entry-point-for-local-and-ci-releases) for distributable candidates. Run `python3 tools/release.py --check` for preflight or `python3 tools/release.py` for a signed build. To match CI, check the [release workflow](../.github/workflows/publish-all-features.yaml) for the Buffer ahead setting on the relevant branch or tag.

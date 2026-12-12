# LeadPipe Gradle options

Use the [maintained client branch](https://github.com/darvilp/LeadPipe/tree/unofficial/all-features) and put the matching `PipePipeExtractor` checkout beside the client. [Recreate the source](../release/README.md#recreate-the-source) explains how to select the exact revisions. The client’s [settings.gradle](../settings.gradle) includes the extractor as a composite build.

## Development checks

From the client directory, these tasks run JVM tests and compile Android instrumentation tests. They leave any connected device alone.

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebugAndroidTest
```

Use `-Pname=value` to set one of the project properties read by [app/build.gradle](../app/build.gradle) for a single run. All three default to `false`.

| Property | Effect |
| --- | --- |
| `-PbufferAheadPrototype=true` | Enables preloading for eligible queue items. See the [buffer probe](../release/README.md#buffer-ahead-prototype) for the local playback test. |
| `-PandroidAutoDiagnostics=true` | Gives the debug app the separate `.aadiag` package suffix and the label **LeadPipe AA Debug**. It has its own settings and data. See the [diagnostic workflow](../.github/workflows/android-auto-diagnostics.yaml). |
| `-PunofficialUpgradeProbe=true` | Selects the special upgrade-test runner. Reserve it for the [controlled upgrade probe](../release/README.md#repeat-the-controlled-upgrade-probe) on a disposable device. Omit it for ordinary Android tests. |

The normal debug build shares the release application ID but uses a debug signing key. Use a separate test device or the Android Auto diagnostics variant for side-by-side testing. Uninstalling your regular copy can erase its data.

## Signed builds

Use [the release entry point](../release/README.md#one-entry-point-for-local-and-ci-releases) for distributable candidates. Run `python3 tools/release.py --check` for preflight or `python3 tools/release.py` for a signed build. To match CI, check the [release workflow](../.github/workflows/publish-all-features.yaml) for the Buffer ahead setting on the relevant branch or tag.

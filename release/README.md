# LeadPipe release channel

Download APKs from [LeadPipe Releases](https://github.com/darvilp/LeadPipe/releases). The release branch is [`unofficial/all-features`](https://github.com/darvilp/LeadPipe/tree/unofficial/all-features). Push the exact client and extractor revisions and verify their availability before publishing.

The release application ID is `InfinityLoop1309.NewPipeEnhanced.debug.allfeatures`, matching existing installations. The release variant is **not debuggable** and its display label is **LeadPipe**. LeadPipe checks the fork’s published regular releases when update notifications are enabled or when the user chooses **Check for updates**. Update notifications open the compatible APK download or the release page in the browser.

The welcome and upgrade messages are bundled with the app in [Android string resources](../app/src/main/res/values/strings.xml). The upgrade dialog links to the fork’s tag for the installed version. Put version-specific details in [RELEASE_NOTES.md](RELEASE_NOTES.md) before building a release.

## User documentation

Use **Features** for new user capabilities or controls and **Fixes** for repaired or restored behavior. Keep both comparison tables in the README and the wiki. Mark the difference between a fix shipped in PipePipe and one still on its development branch. Give a feature a wiki walkthrough when users need setup steps, several controls, or an explanation of how the behavior changes across screens. Use a comparison row or a section in an existing guide for a small control or automatic improvement.

The source copies of the public [wiki](https://github.com/darvilp/LeadPipe/wiki) pages live in [docs/wiki](../docs/wiki). Publish updates to the wiki's own Git repository and verify its page links. The landing README on `dev` and the maintained release branch README should match on user-visible features and fixes. The published tag remains the exact source for that APK. Link version-specific summaries to their published release pages. The branch’s `RELEASE_NOTES.md` can already describe a newer candidate.

Write release notes for someone deciding whether to install the update. Explain what changed, who benefits, any action required and any compatibility risks. Link to a wiki walkthrough for longer tasks. Keep unchanged feature defaults, build flags, test results, database version numbers and branch or merge instructions in contributor documentation. When editing published notes, leave signed downloads, checksummed files and tags intact.

For a documentation update, compare the release page with the candidate’s notes and the English labels in the app. Keep the comparison tables scoped to the published build. Mark test-build steps with their version and identify features still in development. Check the links in [Home](../docs/wiki/Home.md) and the [wiki sidebar](../docs/wiki/_Sidebar.md), including any screenshots. Use sample data for illustrations.

The wiki has its own remote at `https://github.com/darvilp/LeadPipe.wiki.git`. Compare its current pages with `docs/wiki` before copying changes, preserving edits made on GitHub. After updating both copies, compare the Markdown files and open the published links. A documentation-only commit can use `[skip ci]` to avoid triggering an APK build.

## Upstream sync decisions

### Browsing the feed during refresh

During the next upstream sync that includes the fix for [PipePipe #2730](https://github.com/InfinityLoop1308/PipePipe/issues/2730), retain LeadPipe's feed behavior. Keep the visible list interactive, load saved items when the feed is opened or recreated during a refresh, and update the snapshot if the watched-items filter changes. Keep the header progress and retain visible items with a snackbar when the refresh fails. Test these cases with a populated feed and check the first refresh of an empty feed separately. Upstream's [UI change](https://github.com/InfinityLoop1308/PipePipeClient/commit/7cdb1ff77b96b98e3e4bd141a46cc1b7ba91648a) and the refresh worker and database changes can be evaluated independently.

## Versioning

Use a four-part LeadPipe version `major.minor.patch.release`. The first three numbers match the PipePipe base. Increase the fourth number for each new LeadPipe release and carry it across upstream syncs, for example `5.6.0.24`, `5.6.0.25`, then `5.7.0.26`. Record the exact PipePipe tag and commit in the source manifest, including a beta suffix if the base is a beta. Mention the exact base in the release notes.

Use the four-part value in Android `versionName` and the GitHub release title. Increase Android's separate base version code for each release and keep it in sync between Gradle and the source manifest. APK version codes are `100 * baseVersionCode + ABI code`. The package ID and signing certificate identify the installed app.

From `5.6.0.25` onward, use tag `leadpipe/v<version_name>` and assets named `LeadPipe-<version_name>-<commit>-<UTC timestamp>-<abi>.apk`. The updater compares the LeadPipe release counter and chooses the APK for the device ABI.

The `5.6.0.24` bridge used `legacy_release_tag` set to `all-features/v5.6.0-unofficial.24`. Its four-part app version and release title introduced the current scheme. The published APK names kept the form `PipePipe-all-features-5.6.0-unofficial.24-<commit>-<UTC timestamp>-<abi>.apk` so `.23` could find and download them. The bridge looks up release notes at that legacy tag. Users who skipped the bridge can install the compatible current APK directly over `.23`.

## Recreate the source

Download the candidate's `source-manifest.json` alongside its APK. That generated manifest includes the exact `client_commit`; the tracked manifest records the integration basis instead, avoiding a self-referencing commit hash.

From the directory containing the downloaded manifest:

```bash
git clone https://github.com/darvilp/LeadPipe.git PipePipeClient
extractor_repository=$(python3 -c 'import json; print(json.load(open("source-manifest.json"))["extractor_repository"])')
git clone "$extractor_repository" PipePipeExtractor
client_revision=$(python3 -c 'import json; print(json.load(open("source-manifest.json"))["client_commit"])')
extractor_revision=$(python3 -c 'import json; print(json.load(open("source-manifest.json"))["extractor_commit"])')
git -C PipePipeClient checkout --detach "$client_revision"
git -C PipePipeExtractor checkout --detach "$extractor_revision"
```

Both checkouts must be clean. The sibling extractor layout is required by `settings.gradle`. The build script checks the extractor revision, the client integration ancestry and the tracked `ffmpeg/ffmpeg-kit.aar` SHA-256. Retain the project licenses and dependency notices when distributing corresponding source and binaries.

## One entry point for local and CI releases

From the client checkout, run:

```bash
python3 tools/release.py --check  # preflight only; no build or export
python3 tools/release.py          # signed local test-drive candidate
```

GitHub Actions calls this same entry point with `--output`. `tools/build-unofficial-release.sh` is its internal build backend; do not create per-release wrappers or invoke Gradle directly to produce a distributable APK. The entry point never pushes, tags, creates a release or publishes anything.

Use JDK 25, Python 3.11 or later, and the Android SDK versions in `source-manifest.json`. The script honors `JAVA_HOME` and `ANDROID_HOME`/`ANDROID_SDK_ROOT`. On this WSL host it can discover the installed JDK 25 and `~/Android/Sdk`; CI provisions the manifest toolchain explicitly. The backend uses two Gradle workers by default, Kotlin compilation in-process, a 4 GiB JVM heap and no configuration cache. Set `UNOFFICIAL_MAX_WORKERS` only when needed.

### Private signing configuration

The standard local configuration is `${XDG_CONFIG_HOME:-$HOME/.config}/pipepipe/release.env`. This host has a private link there to the existing signing setup. `PIPEPIPE_RELEASE_ENV` may select a different private file. No chat-history search or temporary credential reconstruction should be needed again.

The file contains literal `NAME=value` assignments, optionally with `export`, shell quoting and comments. It is parsed as data, never sourced as shell code. Use absolute paths or `~`; shell substitutions and variable expansion are not performed. Keep the file private, outside Git. The accepted settings are:

- `KEY_PATH`, `KEY_STORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
- Existing `KEYSTORE_FILE` and `KEYSTORE_PASSWORD` are accepted as aliases for `KEY_PATH` and `KEY_STORE_PASSWORD`.
- Optional `JAVA_HOME`, `ANDROID_HOME`, `ANDROID_SDK_ROOT`, `UNOFFICIAL_MAX_WORKERS`, `PIPEPIPE_RELEASE_OUTPUT`.

Nonempty process environment values override the file, including legacy aliases. Canonical names take precedence over legacy names within each source. CI skips automatic local-file loading and uses its four GitHub secrets; an explicitly selected file is still honored. Never print or commit a keystore, alias, password, base64 payload or actual private setup path. Never generate a substitute key. Preflight checks the selected private-key certificate against `signer_sha256` before Gradle runs. Build output masks the loaded signing values.

The GitHub workflow maps `PIPEPIPE_ALL_FEATURES_KEYSTORE_BASE64`, `PIPEPIPE_ALL_FEATURES_KEYSTORE_PASSWORD`, `PIPEPIPE_ALL_FEATURES_KEY_ALIAS`, and `PIPEPIPE_ALL_FEATURES_KEY_PASSWORD` to the same signing inputs. Check their names with `gh secret list --repo darvilp/LeadPipe` if diagnosing CI setup; their presence does not replace the local private key file.

### What each run verifies and exports

Both modes require clean client and sibling extractor checkouts and check source pins, integration ancestry, FFmpeg hash, Gradle/version metadata, toolchain and signer. Build mode additionally runs JVM tests, release assembly and the unchanged lint baseline, then verifies every ABI APK's package, version, non-debuggable manifest, SDK range, native ABI, 16 KB ZIP alignment and certificate.

Each successful build writes four APKs, `SHA256SUMS`, per-ABI manifests, the exact source manifest and release notes into a new timestamped directory. Local WSL exports default to `E:\apks\pipepipe-all-features` when `/mnt/e/apks` exists; otherwise they use `build/unofficial`. Override with `--output <directory>` or `PIPEPIPE_RELEASE_OUTPUT`. The script refuses an existing candidate directory. Report the exact arm64 filename, SHA-256 and signer to the tester.

Before every newly distributed app build, increment the fork counter and base version code in `app/build.gradle` and match `source-manifest.json`. Do not automatically modify versions or commit source during a release run. Do not overwrite old APKs or reuse a public tag. Documentation/tooling changes alone do not replace an already tested APK; retain its original source commit and hash.

Run `python3 tools/test_release.py` when changing the entry point; CI runs the same checks before loading signing secrets.

### Playback checks in CI

The [release workflow](../.github/workflows/publish-all-features.yaml) runs the signed build and [playback checks](../.github/workflows/playtest.yaml) in parallel. The signed ARM64 artifact can appear while tests are still running. Check both jobs before accepting a candidate. On a tag, the draft release waits for both jobs to pass. Branch builds with Buffer ahead enabled also run the Android regression tests in the build job.

- **Every release workflow run** uses a fresh Android 15 emulator with grid layout and animations enabled. Eight checks cover Play now, Enqueue next, detection of a covered video, Music playback across Home, mini-player and fullscreen transitions, queue rotation, playlist dragging and Android Auto media controls. The tests use a debug build and generated clips. They check for visible motion so audio playing behind a thumbnail can fail the test.
- **For a major change such as an upstream merge**, push the revision to `ci/leadpipe-playtests`. This runs both the animated grid and a list with animations off. Each configuration runs Play now and Enqueue next five times apiece and each of the other six checks once. The longer run also measures tones from emulator playback. An unavailable audio monitor leaves that measurement inconclusive.
- **To investigate a failure**, download `playtest-animations` or, for the list layout, `playtest-current` from the Actions run. Extract the archive and open `index.html` to compare the screenshots, steps and logs. GitHub keeps these artifacts for seven days. Raw audio stays on the runner.

The Android Auto check simulates a media controller and a disconnect. Confirm audio routing on a real head unit when testing changes to car playback.

## Validation limits and lint baseline

The original integration source `76cd32aa3` reports 1,237 lint error/fatal findings, including 1,132 `ExtraTranslation` findings. Current counts are reported by the release gate. Passing the baseline is **not a clean lint result**. `lint-errors-baseline.json` records the original findings by issue, message, relative path and count. The release script rejects additional error/fatal findings and reports the remaining existing findings. Do not regenerate that baseline from a failing candidate to make the check pass.

Android callback, database and continuous-drag regressions accompany the fixes. These tests do not replace testing the signed, minified candidate on a device. Before publishing, record the candidate source commit, hash and device acceptance and verify an in-place upgrade, preserved subscriptions/playlists/settings, queue gestures in both queue screens, explicit playlist replacement and Next, browsing-overlay advancement, fullscreen/orientation, speed/pitch, and hidden playback. The earlier SABR diagnostic was unproven and is removed on this release branch; its removal is not a claim that the reported hidden-playback failure is solved.

See [Gradle options](../doc/gradle.md) for the isolated Android Auto diagnostics build.

## Publication

### Device testing and promotion

1. **Build only.** Push a configured candidate branch for signed CI artifacts. Increase both counters for every new build. Keep the hidden `<!-- leadpipe-room: N -->` line in the notes in sync with the Room schema. The signed build checks it. The updater blocks newer releases without compatible metadata.
2. **Experimental.** After approval to distribute for testing, push the pinned sources and a fresh `leadpipe/v<version_name>` tag on the tested candidate commit. The tag workflow verifies the assets and creates a draft prerelease. Verify the tag, both source pins, downloaded SHA256SUMS, signer and four APKs. Publish with **Pre-release** on and **Latest** off. Verify the previous stable tag still resolves at /releases/latest. Share the signed APK and hashes for device testing.
3. **Stable.** Wait for device acceptance and explicit promotion approval. Fast-forward the maintained branch to the accepted source when possible. Verify that the prerelease still has exactly the accepted tag, commit and asset hashes. Edit that same release, clear **Pre-release** and mark it **Latest**. Preserve the schema marker. Verify /releases/latest and the asset hashes again. Promotion needs no build or new tag.

An explicit device choice wins. Otherwise the updater infers the channel on the first successful lookup of the installed tag. Experimental considers both channels. Switching to Stable never installs an older build.

Keep previous releases and local APK copies. A safe rollback may require rebuilding corrected source with a higher version code; do not assume an older APK can downgrade newer database state. Runtime acceptance remains device-specific even though every ABI split receives the same structural verification.

## Repository rename

LeadPipe `5.6.0.25` shipped before the repository rename. Starting with `.25`, the updater looks up releases by GitHub repository ID `1316188248` and checks that returned release and download URLs match the expected owner, repository, tag and asset.

The client repository is now [`darvilp/LeadPipe`](https://github.com/darvilp/LeadPipe). Keep the old `darvilp/PipePipeClient` slug available for GitHub redirects used by existing links and older updater builds. Use the current URL in new documentation and source manifests.

## Repeat the controlled upgrade probe

`UnofficialReleaseUpgradeProbe` is separate from ordinary test runs. It uses Android framework instrumentation so test-library references do not conflict with the minified app. Use it only on a disposable acceptance device: it adds one clearly named subscription and local playlist and sets speed, pitch and theme preferences.

1. Install and launch the older all-features APK with the established signer.
2. Build the probe APK with `./gradlew :app:assembleDebugAndroidTest -PunofficialUpgradeProbe=true` and sign a separate copy with that same signer. Ordinary test builds omit that property and use AndroidJUnitRunner. Install the test APK on the acceptance device.
3. Run `adb -s <device> shell am instrument -w -e releaseUpgradePhase seed InfinityLoop1309.NewPipeEnhanced.debug.allfeatures.test/org.schabi.newpipe.release.UnofficialReleaseUpgradeProbe`. Require `Release upgrade seed: PASS` in the result.
4. Install the verified release APK with `adb install -r`, without uninstalling or clearing the target app. Launch the upgraded app.
5. Run the same instrument with `-e releaseUpgradePhase verify` and require `Release upgrade verify: PASS`. It checks the non-debuggable release version, retained subscription, playlist, speed, pitch and theme, and the legacy worker's public constructor through the release class loader.

The test checks controlled persisted records; it does not establish playback quality, queue touch behavior on hardware, or preservation of every possible user configuration. Always target the intended device explicitly with `adb -s`.

## Repeat the live queue regression

The ordinary queue tests cover deferred adapter notifications, viewport offsets, gesture cancellation and continuous dragging. `PlayQueueActivityGestureTest` adds an opt-in online test using the real player service, separate queue activity and Android touch injection. It starts a synthetic queue of public sample videos and stops its service and activities afterward. Run only on a disposable test device with the debug app and test APK installed:

```bash
adb -s <device> shell am instrument -w -e queueActivityProbe true \
  -e class org.schabi.newpipe.player.PlayQueueActivityGestureTest \
  InfinityLoop1309.NewPipeEnhanced.debug.allfeatures.test/androidx.test.runner.AndroidJUnitRunner
```

Require both cases to pass: the dragged first row is playing, and another row is playing. Each one-row drag must reorder once and leave the viewport at position 0. This debug regression does not replace acceptance of the signed release APK on the target phone.

## Buffer ahead prototype

Buffer ahead ships enabled in [5.7.1.80](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.7.1.80). The Gradle property defaults to off. The [release workflow](../.github/workflows/publish-all-features.yaml) enables it on `unofficial/all-features` and on specific candidates and tags, including `candidate/leadpipe-5.7.1.80` and `leadpipe/v5.7.1.80`. Check both the candidate branch and the matching tag when preparing a new version. To match this configuration in a local signed build, set `ORG_GRADLE_PROJECT_bufferAheadPrototype=true` in the environment of `python3 tools/release.py`.

For a local debug playback probe with the feature enabled, use a disposable emulator or test device.

```bash
./gradlew :app:testDebugUnitTest :app:connectedDebugAndroidTest \
  -PbufferAheadPrototype=true \
  -Pandroid.testInstrumentationRunnerArguments.class=org.schabi.newpipe.player.BufferAheadPlaybackTest
```

The probe uses two local media endpoints with unique cache keys. It requires the second item to be cached while the first is playing. It then rejects requests for the second item and requires a fresh player to advance ten seconds without issuing another request. Run the JVM suite with the flag omitted as the baseline.

For YouTube SABR acceptance, queue two finite videos and repeat in video and screen-off audio. Watch `BufferAhead` in logcat for completion of the current item's buffer and bytes stored for the next item. Interrupt the connection after preloading and confirm the second item starts and advances. Record the buffered lead, bytes preloaded, and bytes subsequently read from cache. Keep the flag off in normal distribution until the device check passes.

# LeadPipe

LeadPipe is an independently maintained Android streaming app based on PipePipe. Search YouTube Music, keep separate Video and Music queues, and choose which uploads appear in each subscription group.

**[Download LeadPipe](https://github.com/darvilp/LeadPipe/releases/latest)** · [User guides](https://github.com/darvilp/LeadPipe/wiki) · [Report an issue](https://github.com/darvilp/LeadPipe/issues)

## Install or update

- **First install** — LeadPipe runs on Android 7.0 or later. Open the release’s **Assets** and select the APK for your device. Most recent Android phones use `arm64-v8a`. The release also includes `armeabi-v7a`, `x86` and `x86_64` APKs, checksums and source manifests.
- **Already installed** — Check for updates in **About** or **Settings → Updates**. Install over your existing LeadPipe app to keep your settings and playlists. The updater follows published releases.
- **Version numbers** — In [5.7.1.80](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.7.1.80), `5.7.1` is the PipePipe base and `80` is the LeadPipe release number. The last number keeps increasing across PipePipe updates. See the [versioning policy](https://github.com/darvilp/LeadPipe/blob/unofficial/all-features/release/README.md#versioning).

**Before upgrading**, use **Settings → Backup → Export database**. [Keep the ZIP](https://github.com/darvilp/LeadPipe/wiki/Backup-and-Restore#before-updating-or-changing-apps) if you might go back. LeadPipe .80 uses Room 907, the same database version as the .79 test build. Builds before .79 cannot open the upgraded database.

**Moving to PipePipe?** A regular LeadPipe backup can overwrite PipePipe’s library and leave it unable to open. [Choose a safe transfer file](https://github.com/darvilp/LeadPipe/wiki/Backup-and-Restore#move-from-leadpipe-to-pipepipe).

## What’s new in [LeadPipe 5.7.1.80](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.7.1.80)

- **Skip channels without unsubscribing.** Tap the refresh icon beside a channel in **Subscriptions**. To change a group or all matching search results, open [Manage → Refresh](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#choose-which-channels-refresh), choose **Pause all** or **Include all**, then tap **Save**. See [feature request #13](https://github.com/darvilp/LeadPipe/issues/13).
- **Set notification bells in the same place.** Switch to [Notifications](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#choose-which-channels-send-notifications) to adjust alerts. Paused channels keep their bell settings.
- **[Restore from NewPipe or PipePipe](https://github.com/darvilp/LeadPipe/wiki/Backup-and-Restore).** LeadPipe checks a copy of the database before replacing your library. You can also import just the settings from a backup ZIP.
- **Smoother fullscreen playback.** Hidden comments stop loading extra pages while the video is fullscreen. This reduces lag when rotating or adjusting brightness and volume.

## User guides

**Short demos** · [Resume a channel or pause a group](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#choose-which-channels-refresh) · [Pin playlists for Android Auto](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#pin-playlists-for-music-and-android-auto) · [Transfer to PipePipe (preview)](https://github.com/darvilp/LeadPipe/wiki/Backup-and-Restore#move-from-leadpipe-to-pipepipe)

- **Browse while a video plays.** Tap [Now playing](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#now-playing) to return to the current video. For a shared link, [compare all four playback choices](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#playlist-and-video-controls) to play the video now or save it for later.
- **Switch between video and music.** Open [Play queue](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#video-and-music-queues), preview the other tab and tap **Resume Music** or **Resume Video** when you’re ready.
- **Organize your music.** [Pin playlists or choose a queue for one visit](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#tell-which-queue-you-are-using), [reorder tracks](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#reorder-a-saved-playlist), play [All Music](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#all-music) or start [Artist radio](https://github.com/darvilp/LeadPipe/wiki/My-Artists#artist-radio).
- **Listen in the car.** In [Android Auto](https://github.com/darvilp/LeadPipe/wiki/Android-Auto), choose **Music → Resume Music**. If the timer advances silently, check [car audio focus and source selection](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#if-the-timer-moves-but-you-hear-nothing).
- **Customize your feed and playback.** [Group subscriptions](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups), [sync them between devices](https://github.com/darvilp/LeadPipe/wiki/Subscription-Sync) or [choose which segments to skip](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock).

### Earlier releases

[5.7.0.77](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.7.0.77) added [YouTube AI labels and auto-enqueue filtering](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#keep-disclosed-ai-content-out-of-auto-enqueue) and [SponsorBlock channel exceptions](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock#turn-off-skipping-for-one-channel). It also fixed playback from shared links and an empty panel in landscape.

[5.7.0.74](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.7.0.74) includes [My Artists and Artist radio](https://github.com/darvilp/LeadPipe/wiki/My-Artists), [feed filters and retry](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups), [experimental subscription sync](https://github.com/darvilp/LeadPipe/wiki/Subscription-Sync), Music search improvements and **Enqueue next**. It adds [independent Stable volume controls](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#stable-volume), download metadata and optional [SponsorBlock chapters](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock#add-chapters-to-downloaded-videos).

If a network outage interrupts playback, reconnect and press **Play** to retry the current item. This works in LeadPipe, in Android Auto and from phone media controls.

## LeadPipe and PipePipe

These tables compare [LeadPipe 5.7.1.80](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.7.1.80) with [PipePipe 5.7.1](https://github.com/InfinityLoop1308/PipePipe/releases/tag/v5.7.1).

### Features

| Feature | LeadPipe | PipePipe 5.7.1 |
| --- | --- | --- |
| [Video and Music queues](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#video-and-music-queues) | Keep your place, playback speed, shuffle and repeat separately. Browse and edit one queue while the other plays. | One active queue. |
| [Music search](https://github.com/darvilp/LeadPipe/wiki/Music-Mode) | Play YouTube Music songs in the background and get song suggestions in the Music queue. | YouTube Music search filters and background playback are available separately. |
| [Music playlists](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#pin-playlists-for-music-and-android-auto) | Tap the TV or note on a saved playlist to switch modes. Filter by **All**, **Music & Auto** or **Video**. | Browse saved playlists without a Music filter. |
| [All Music](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#how-the-queue-fills) | Combine pinned playlists and play them in order or on shuffle. Enqueue and Enqueue next also load tracks in batches and skip repeats across pins. | Play playlists individually. |
| [Android Auto](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#music-shortcuts-and-search) | Resume the Music queue, start pinned playlists or All Music, and search YouTube Music songs. | Browse playlists and history. Search uses the service’s default filter. |
| [Audio focus in Android Auto](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#audio-focus-and-media-buttons) | Request media focus in the car while leaving phone audio focus off. | General audio focus applies to both phone and car. |
| [Artist albums](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#play-an-artists-albums) | Open the selected artist’s channel. Play or enqueue the albums in order or shuffle whole albums. Topic channels can show a Featured tab. | Search for artists and open albums individually. |
| [My Artists](https://github.com/darvilp/LeadPipe/wiki/My-Artists) | Follow artists separately from channel subscriptions. Play groups or start Artist radio on the phone or in Android Auto. | Use channel subscriptions and playlists. |
| [Stable volume](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#stable-volume) | Choose separate defaults for Music and Video. Both start off. | One YouTube playback preference. |
| [Import settings](https://github.com/darvilp/LeadPipe/wiki/Backup-and-Restore#copy-settings-only) | Read a settings JSON file or take just the settings from a full ZIP. | Import a standalone settings JSON file, or restore settings with the database. |
| [Subscription sync](https://github.com/darvilp/LeadPipe/wiki/Subscription-Sync) | Exchange supported channel lists manually over a local network or through a shared folder. Off by default. | Import or export subscriptions. |
| [Browsing while playing](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#playlist-and-video-controls) | Browse other videos while the active queue keeps playing. Play now and keep the queue, enqueue next, add to the end or replace the queue. | Opening or playing another video can replace the active queue. |
| Add to queue from playback buttons | Long-press Background or Popup on video details, or a playback button in a list header, to append and keep the active player mode. | Use the queue actions in item menus or the detail view. |
| Quick Enqueue | Tap to append or hold to put a selection next. A message identifies the destination queue. Long-press a track to add it to the other queue. | Enqueue and Enqueue next are available in item menus. |
| [YouTube AI disclosures](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#keep-disclosed-ai-content-out-of-auto-enqueue) | See available disclosures in Description and search results. Optionally exclude labeled items from automatic suggestions in both queues. | No disclosure filter for auto-enqueue. |
| [SponsorBlock channel exceptions](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock#turn-off-skipping-for-one-channel) | Keep every segment on selected channels while retaining your usual skip settings elsewhere. | No per-channel toggle in the player. |
| [Add from Up Next](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#add-a-batch-of-suggestions) | Append a batch of related items. Hold to include suggestions based on other queued entries. Suggestions skip entries already in the queue. | Auto-enqueue extends the queue during playback. |
| Switch playback modes | Move the active session between main, background and popup playback while keeping the queue, position and play/pause state. | Mode switching is available from some player controls, such as background to main or popup. |
| [Now playing](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#now-playing) | Tap the bar above another video’s tabs, the mini-player title or thumbnail, or **Now playing** in the drawer to return to the current track. In fullscreen or Play queue, tap the title bar. | Expand the mini-player or open Details from a queue row. |
| Queue playtime | Tap to switch between elapsed and remaining media time. Partially loaded queues show a subtotal, and a plus sign marks a lower bound when a duration is unknown. | The play queue shows individual entries and their durations. |
| Remaining playback time | Tap the timer to see remaining time. The player and fully loaded queue can estimate your finish time using playback speed. | The player shows the current position and total duration. |
| Restore a queue | Tap **×** to stop. Open **Play queue** from the drawer, choose the saved tab and tap **Resume Music** or **Resume Video**. Hold **×** and confirm to clear the active queue. | The active queue is kept for the player session. |
| Undo a queue removal | Tap **Undo** after swiping away an entry or choosing **Remove** to put it back beside its previous neighbors. | Swipe or use the item menu to remove an entry. |
| Remove before current | Use the Play Queue menu to remove every entry before the current one after confirming the count. | Swipe or use the item menu to remove individual entries. |
| Move to play next | Long-press an existing queue entry and choose **Move to play next**. | Drag a queued entry to change its position. |
| [Buffer ahead](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#buffer-ahead) | LeadPipe can preload the next track once the current one is fully buffered. A bar on the next thumbnail estimates how much has loaded. | Uses its regular playback buffer. |
| [Selective refresh](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#choose-which-channels-refresh) | Pause individual channels across feeds on this device. Use a group or search to edit several channels together. | Refresh all subscriptions or refresh a group. |
| [Channel notifications](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#choose-which-channels-send-notifications) | Edit bells and refresh choices together in **Manage**. Bulk bell changes skip paused channels. | Select channels in notification settings. |
| [Sort subscriptions](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#sort-subscriptions) | Sort the main list and group channel lists by name, subscriber count or when you added the channel. | Channels are listed alphabetically. |
| [Subscription-group content](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups) | Choose videos, Shorts and live streams for each group, with per-channel overrides. | Subscription groups organize channels. |
| [SponsorBlock editing](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock#edit-a-segment) | Edit exact segment times and keep unfinished drafts tied to their video while browsing. | Enter exact segment times in the editor for the current video. |
| [Hook/Greetings](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock#mark-or-skip-hooks-and-greetings) | Mark, skip or submit YouTube greetings and opening hooks. Detection starts off. | No separate Hook/Greetings category. |
| [SponsorBlock servers](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock#choose-a-server) | Set separate HTTPS server URLs for YouTube and BiliBili in SponsorBlock settings. Clearing the YouTube field restores its default. BiliBili requires an explicit server. | YouTube uses its default server. BiliBili support was removed. |
| Check for updates | Check from **About** or **Settings → Updates**. | Check from **Settings → Updates**. |
| Error reports | Copy a formatted report with the device make and model, build details and report orientation, or open the LeadPipe bug form to add reproduction steps. | Reports include app and Android versions, request details and the stack trace. |

### Fixes

| Fix | What changed | Upstream status |
| --- | --- | --- |
| [Backup compatibility](https://github.com/darvilp/LeadPipe/wiki/Backup-and-Restore#replace-your-library) | Migrate and check a temporary copy before restoring. Keep bookmarked playlist order from NewPipe and reject subscription files in **Import settings**. | LeadPipe fix. |
| Fullscreen lag | Keep hidden comment tabs from loading extra pages when adjusting volume, brightness or orientation. | Includes the [PipePipe 5.7.1 fullscreen fix](https://github.com/InfinityLoop1308/PipePipeClient/commit/3bcf7302033bcce1be45be9d9cc9569f3e1d5ba0). |
| [YouTube feed updates](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#choose-how-to-fetch-updates) | Fetch full channel pages by default. Keep an existing choice to use RSS. | [PipePipe 5.7.1](https://github.com/InfinityLoop1308/PipePipeClient/commit/d36318c1194f09342ee7ac3c23cabe6a2cc51a0f) also defaults to full pages and resets its previous RSS override. |
| [Android Auto disconnect](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#connect-and-play) | Stops the active car session and saves the queue position when projection disconnects, so audio stays off the phone speaker. | LeadPipe fix. |
| [Audio focus](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#audio-focus-and-media-buttons) | Android 8 and later manage ducking. Fallback Play and Pause commands reach the active session with **Require audio focus** off. | PipePipe also uses Android-managed ducking. |
| [Play now and keep queue](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#playlist-and-video-controls) | The new video replaces its thumbnail when playback starts, including from a shared link. | LeadPipe queue control. |
| Landscape fullscreen | Hides the empty Related panel when the tab is disabled or unavailable. | LeadPipe fix. |
| [Playback while browsing](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#keep-listening-when-you-press-home) | Both queues can keep the current video buffered when you press Home or browse another video’s details. Keeping a combined audio and video file open can use extra data and battery. | Builds on [PipePipe’s background quality fix](https://github.com/InfinityLoop1308/PipePipeClient/commit/2fdb6a9f6cdb403dd41610e10177f11a15f56af4). |
| Android Auto playback | Requests media focus before starting or resuming audio when enabled. Follows a selected track after a reorder, reports removed items and refreshes Now Playing when artwork arrives. | LeadPipe fix. |
| [Playlist reordering](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#reorder-a-saved-playlist) | Drag beside Quick Enqueue in list view or below it in grid view. In list view the handle spans the row height. | LeadPipe fix. |
| Play queue in landscape | You can open the queue in landscape or rotate the phone with the queue open without a crash. Elapsed and total playtime appear above the list. | LeadPipe fix. |
| Next tab after Android restores a screen | Reopens the tab even if the cached recommendations are missing. | LeadPipe fix. |
| Channel search | Reads more YouTube layouts and checks recent upload titles when a search returns nothing and a public uploads list is available. | LeadPipe fix. |
| Interrupted downloads | Retries interrupted transfers, preserves completed tracks on restart and retains file sizes over 2 GB in older histories. | LeadPipe fix. |
| Comment replies after rotation | Restores one parent comment and one reply list. Back returns to the original comments. | LeadPipe fix. |
| Browse the feed during refresh | Scroll and open saved items while the feed refreshes. Cached items also remain available when you open the feed mid-refresh or when a refresh fails. | [PipePipe 5.7.0](https://github.com/InfinityLoop1308/PipePipeClient/commit/7cdb1ff77b96b98e3e4bd141a46cc1b7ba91648a) also keeps the feed visible during refresh. |
| Comment sorting | Restores the available YouTube and BiliBili comment orders in a compact dropdown. | Upstream restored sorting in [5.7.0](https://github.com/InfinityLoop1308/PipePipeClient/commit/497efcf48b60e42f40a0bd0796add0e52a511c30). |
| Mini-player track details | The title and thumbnail follow skips. Tapping either opens the current track’s details, even in Background mode. | LeadPipe fix. |
| YouTube labels | Corrects generated Zulu labels for Mixes, albums, Topic channels and saved Favorites. Custom playlist names stay unchanged. | LeadPipe fix. |
| Playback after a network failure | Press Play to retry the current item after automatic recovery stops. Phone and Android Auto controls use the same recovery path. | LeadPipe fix. |
| Older plugins | Restores APIs used by existing 1.x plugins and preserves service IDs when upgrading. | LeadPipe fix. |
| Plugin withdrawals | Prevents one plugin repository from withdrawing a version installed from a different repository. | LeadPipe fix. |
| Experimental UI thumbnails | Fixes thumbnails that could stay blank in search and other lists until you scrolled away and back. | [#136](https://github.com/InfinityLoop1308/PipePipeClient/pull/136) closed without merging. Upstream later [removed the experimental UI in 5.7.0](https://github.com/InfinityLoop1308/PipePipeClient/commit/d76e6800da4903bca40c583a08916690ef0952a6). |
| Crash when pressing Home during playback | Keeps video-detail tabs from crashing when leaving the app mid-playback. | LeadPipe [PR #131](https://github.com/InfinityLoop1308/PipePipeClient/pull/131) closed without merging. Upstream addressed it in its [details refactor revert](https://github.com/InfinityLoop1308/PipePipeClient/commit/efde5863b6b5c429c3ebb3232a847225d0b7062f). |
| Queue and playlist dragging | Keeps the list steady and prevents extra reorders when dragging near the edges. | **Merged upstream** in PipePipe 5.6.0 [#118](https://github.com/InfinityLoop1308/PipePipeClient/pull/118). |
| Long comments with links | Tap the text to collapse a long comment, including replies. Links remain tappable. | LeadPipe fix. |
| Rapid swipe and Undo | Fixes a crash in the queue list during rapid removals and Undo. | LeadPipe fix. |
| DNS failures while loading a video | Retries temporary DNS failures when loading video details. The queue can keep the upcoming video pending through a short outage and resume when its stream becomes available. | [PipePipe 5.7.0](https://github.com/InfinityLoop1308/PipePipeClient/commit/1b1dafec286f98a6f97130e8137de55ee7721c15) also retries failed DNS lookups for asynchronous requests. |
| YouTube Shorts uploaders | Shows the channel name when available and looks up missing bylines on visible Shorts search results. | LeadPipe fix. |

## Build and release

Use the [maintained client branch](https://github.com/darvilp/LeadPipe/tree/unofficial/all-features) for development. To reproduce a particular APK, use the exact client and extractor commits from the release’s `source-manifest.json`. See the [Gradle options](https://github.com/darvilp/LeadPipe/blob/unofficial/all-features/doc/gradle.md) for debug builds and the [release runbook](https://github.com/darvilp/LeadPipe/blob/unofficial/all-features/release/README.md) for signed candidates. The release entry point is `python3 tools/release.py`. Add `--check` to run preflight only.

## Upstream projects and license

LeadPipe syncs changes from [PipePipe](https://github.com/InfinityLoop1308/PipePipe) and contributes fixes upstream. PipePipe builds on [NewPipe](https://github.com/TeamNewPipe/NewPipe). See the [GNU General Public License](LICENSE).

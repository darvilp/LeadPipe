# LeadPipe

LeadPipe is an independently maintained Android streaming app based on PipePipe. Search YouTube Music, keep separate Video and Music queues, and choose which uploads appear in each subscription group.

**[Download LeadPipe](https://github.com/darvilp/LeadPipe/releases/latest)** · [User guides](https://github.com/darvilp/LeadPipe/wiki) · [Report an issue](https://github.com/darvilp/LeadPipe/issues)

## Install or update

- **First install** — LeadPipe runs on Android 7.0 or later. Open the release’s **Assets** and select the APK for your device. Most recent Android phones use `arm64-v8a`. The release also includes `armeabi-v7a`, `x86` and `x86_64` APKs, checksums and source manifests.
- **Already installed** — Check for updates in **About** or **Settings → Updates**. Install over your existing LeadPipe app to keep your settings and playlists. The updater follows published releases.
- **Version numbers** — In [5.6.2.67](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.6.2.67), `5.6.2` is the PipePipe base and `67` is the LeadPipe release number. The last number keeps increasing across PipePipe updates. See the [versioning policy](release/README.md#versioning).

## User guides

[Music Mode](https://github.com/darvilp/LeadPipe/wiki/Music-Mode) · [Android Auto](https://github.com/darvilp/LeadPipe/wiki/Android-Auto) · [Play Queue and Playback](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback) · [Subscription Groups](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups) · [SponsorBlock](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock)

**New in [5.6.2.67](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.6.2.67)** — Keep your place in a video while you listen to music in the car. Open [Play queue](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#video-and-music-queues) to switch between **Video** and **Music**. In Android Auto, choose **Music → Resume Music**. [Car audio focus](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#audio-focus-and-media-buttons) now defaults to on when there’s no saved setting. Phone settings stay unchanged.

### My Artists (in development)

Open **Music → Artists**, find an artist, then tap **Follow artist**. Your library lives under **Music → My Artists**. Following is separate from subscribing. To copy existing Topic subscriptions, open the My Artists menu and choose **Import Topic subscriptions**. Select the ones you want to follow. Their original subscriptions stay in place.

- Tap **Play** for page order, shuffled songs, album order or shuffled albums. Page order follows the artist page and expands releases where they appear. Album shuffle keeps each release in track order.
- Tap **Enqueue** to append, or hold it to play next. Choose 10 or 25 songs, one or three albums, or everything. LeadPipe loads the rest as playback approaches it.
- Use **Select artists** for a temporary mix, or **Create artist group** in the menu to save a selection. Within a group, use each artist’s menu to change the order.
- Tap the shuffle icon on a group or **All Artists** for **Artist radio**. Each available artist gets one random song per round. Repeated track IDs are skipped. When the selection runs out, playback stops unless you’ve queued more music or enabled repeat.
- In a group’s menu, choose **Pin to Android Auto**. Select the group or **All Artists** under Music in the car to start Artist radio. **All Music** still uses only your pinned playlists.

## LeadPipe and PipePipe

These tables compare [LeadPipe 5.6.2.67](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.6.2.67) with [PipePipe 5.6.2](https://github.com/InfinityLoop1308/PipePipe/releases/tag/v5.6.2). The [wiki comparison](https://github.com/darvilp/LeadPipe/wiki/LeadPipe-vs-PipePipe) also covers related changes on PipePipe’s development branch.

### Features

| Feature | LeadPipe | PipePipe 5.6.2 |
| --- | --- | --- |
| [Video and Music queues](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#video-and-music-queues) | Keep your place, playback speed, shuffle and repeat separately. Browse and edit one queue while the other plays. | One active queue. |
| [Music search](https://github.com/darvilp/LeadPipe/wiki/Music-Mode) | Play YouTube Music songs in the background and get song suggestions in the Music queue. | YouTube Music search filters and background playback are available separately. |
| [Music playlists](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#pin-playlists-for-music-and-android-auto) | Tap the TV or note on a saved playlist to switch modes. Filter by **All**, **Music & Auto** or **Video**. | Browse saved playlists without a Music filter. |
| [All Music](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#how-the-queue-fills) | Combine pinned playlists and play them in order or on shuffle. Enqueue and Enqueue next also load tracks in batches and skip repeats across pins. | Play playlists individually. |
| [Android Auto](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#music-shortcuts-and-search) | Resume the Music queue, start pinned playlists or All Music, and search YouTube Music songs. | Browse playlists and history. Search uses the service’s default filter. |
| [Audio focus in Android Auto](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#audio-focus-and-media-buttons) | Request media focus in the car while leaving phone audio focus off. | General audio focus applies to both phone and car. |
| [Artist albums](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#play-an-artists-albums) | Open the selected artist’s channel. Play or enqueue the albums in order or shuffle whole albums. Topic channels can show a Featured tab. | Search for artists and open albums individually. |
| Browsing while playing | Browse other videos while the active queue keeps playing. Choose whether to play now and keep the queue, add to the end, or replace it. | Opening or playing another video can replace the active queue. |
| Add to queue from playback buttons | Long-press Background or Popup on video details, or a playback button in a list header, to append and keep the active player mode. | Use the queue actions in item menus or the detail view. |
| Quick Enqueue | Tap to append or hold to put a selection next. A message identifies the destination queue. Long-press a track to add it to the other queue. | Enqueue and Enqueue next are available in item menus. |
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
| [Sort subscriptions](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#sort-subscriptions) | Sort the main list and group channel lists by name, subscriber count or when you added the channel. | Channels are listed alphabetically. |
| [Subscription-group content](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups) | Choose videos, Shorts and live streams for each group, with per-channel overrides. | Subscription groups organize channels. |
| [SponsorBlock editing](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock#edit-a-segment) | Edit exact segment times and keep unfinished drafts tied to their video while browsing. | Enter exact segment times in the editor for the current video. |
| [Hook/Greetings](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock#mark-or-skip-hooks-and-greetings) | Mark, skip or submit YouTube greetings and opening hooks. Detection starts off. | No separate Hook/Greetings category. |
| [SponsorBlock servers](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock#choose-a-server) | Set separate HTTPS server URLs for YouTube and BiliBili in SponsorBlock settings. Leave either field blank to use its default server. | Each service uses its default SponsorBlock server. |
| Check for updates | Check from **About** or **Settings → Updates**. | Check from **Settings → Updates**. |
| Error reports | Copy a formatted report with the device make and model, build details and report orientation, or open the LeadPipe bug form to add reproduction steps. | Reports include app and Android versions, request details and the stack trace. |

### Fixes

| Fix | What changed | Upstream status |
| --- | --- | --- |
| [Android Auto disconnect](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#connect-and-play) | Stops the active car session and saves the queue position when projection disconnects, so audio stays off the phone speaker. | LeadPipe fix. |
| [Audio focus](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#audio-focus-and-media-buttons) | Restores the previous volume after temporary ducking and preserves a deliberate mute. Fallback Play and Pause commands reach the active session with **Require audio focus** off. | LeadPipe fix. |
| [Music playback while browsing](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#keep-listening-when-you-press-home) | The main player can keep a song buffered while you browse other videos or leave and return to the app. Combined audio and video files can use extra data until the song ends. | LeadPipe also adapts a [quality fix from upstream dev](https://github.com/InfinityLoop1308/PipePipeClient/commit/2fdb6a9f6cdb403dd41610e10177f11a15f56af4). |
| Android Auto playback | Requests media focus before starting or resuming audio when enabled. Follows a selected track after a reorder, reports removed items and refreshes Now Playing when artwork arrives. | LeadPipe fix. |
| Playlist reordering | The drag handle has a full-height touch area separate from Quick Enqueue. | LeadPipe fix. |
| Play queue in landscape | Opening the queue or rotating the phone with the queue open no longer causes a crash. | LeadPipe fix. |
| Next tab after Android restores a screen | Reopens the tab even if the cached recommendations are missing. | LeadPipe fix. |
| Channel search | Reads more YouTube layouts and checks recent upload titles when a search returns nothing and a public uploads list is available. | LeadPipe fix. |
| Interrupted downloads | Retries interrupted transfers, preserves completed tracks on restart and retains file sizes over 2 GB in older histories. | LeadPipe fix. |
| Comment replies after rotation | Restores one parent comment and one reply list. Back returns to the original comments. | LeadPipe fix. |
| Browse the feed during refresh | Scroll and open saved items while the feed refreshes. Cached items also remain available when you open the feed mid-refresh or when a refresh fails. | [Upstream dev](https://github.com/InfinityLoop1308/PipePipeClient/commit/7cdb1ff77b96b98e3e4bd141a46cc1b7ba91648a) also keeps the feed visible during refresh. |
| Comment sorting | Restores the available YouTube and BiliBili comment orders in a compact dropdown. | Upstream restored sorting on [dev](https://github.com/InfinityLoop1308/PipePipeClient/commit/497efcf48b60e42f40a0bd0796add0e52a511c30). |
| Mini-player track details | The title and thumbnail follow skips. Tapping either opens the current track’s details, even in Background mode. | LeadPipe fix. |
| YouTube labels | Corrects generated Zulu labels for Mixes, albums, Topic channels and saved Favorites. Custom playlist names stay unchanged. | LeadPipe fix. |
| Plugin withdrawals | Prevents one plugin repository from withdrawing a version installed from a different repository. | LeadPipe fix. |
| Experimental UI thumbnails | Fixes thumbnails that could stay blank in search and other lists until you scrolled away and back. | [#136](https://github.com/InfinityLoop1308/PipePipeClient/pull/136) closed without merging. Upstream later [removed the experimental UI on dev](https://github.com/InfinityLoop1308/PipePipeClient/commit/d76e6800da4903bca40c583a08916690ef0952a6). |
| Crash when pressing Home during playback | Keeps video-detail tabs from crashing when leaving the app mid-playback. | LeadPipe [PR #131](https://github.com/InfinityLoop1308/PipePipeClient/pull/131) closed without merging. Upstream addressed it in its [details refactor revert](https://github.com/InfinityLoop1308/PipePipeClient/commit/efde5863b6b5c429c3ebb3232a847225d0b7062f). |
| Queue and playlist dragging | Keeps the list steady and prevents extra reorders when dragging near the edges. | **Merged upstream** in PipePipe 5.6.0 [#118](https://github.com/InfinityLoop1308/PipePipeClient/pull/118). |
| Long comments with links | Tap the text to collapse a long comment, including replies. Links remain tappable. | LeadPipe fix. |
| Play Queue in landscape | Fixes a crash opening the full queue in landscape and shows elapsed and total playtime above the list. | LeadPipe fix. |
| Rapid swipe and Undo | Fixes a crash in the queue list during rapid removals and Undo. | LeadPipe fix. |
| DNS failures while loading a video | Retries temporary DNS failures when loading video details. The queue can keep the upcoming video pending through a short outage and resume when its stream becomes available. | [Upstream dev](https://github.com/InfinityLoop1308/PipePipeClient/commit/1b1dafec286f98a6f97130e8137de55ee7721c15) also retries failed DNS lookups for asynchronous requests. |
| YouTube Shorts uploaders | Shows the channel name when available and looks up missing bylines on visible Shorts search results. | LeadPipe fix. |

## Build and release

Use the [maintained client branch](https://github.com/darvilp/LeadPipe/tree/unofficial/all-features) for development. To reproduce a particular APK, use the exact client and extractor commits from the release’s `source-manifest.json`. See the [Gradle options](doc/gradle.md) for debug builds and the [release runbook](release/README.md) for signed candidates. The release entry point is `python3 tools/release.py`. Add `--check` to run preflight only.

## Upstream projects and license

LeadPipe syncs changes from [PipePipe](https://github.com/InfinityLoop1308/PipePipe) and contributes fixes upstream. PipePipe builds on [NewPipe](https://github.com/TeamNewPipe/NewPipe). See the [GNU General Public License](LICENSE).

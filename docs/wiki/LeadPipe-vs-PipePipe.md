These tables compare [LeadPipe 5.7.1.82](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.7.1.82) with [PipePipe 5.7.1](https://github.com/InfinityLoop1308/PipePipe/releases/tag/v5.7.1). See the [wiki home](https://github.com/darvilp/LeadPipe/wiki) for walkthroughs.

For the new phone remote, queue transfers, sync options and update channels in **Experimental 5.7.1.84**, see the [phone and Android TV demos](https://github.com/darvilp/LeadPipe/wiki/Quick-Demos#phone-and-android-tv).

**Moving back to PipePipe?** A normal LeadPipe backup can overwrite PipePipe’s library and leave the app unable to open. [Check which file to use before importing](https://github.com/darvilp/LeadPipe/wiki/Backup-and-Restore#move-from-leadpipe-to-pipepipe).

[Feature comparison](#features) · [Playback and other fixes](#fixes) · [Install LeadPipe](https://github.com/darvilp/LeadPipe/wiki/Getting-Started)

## Features

| Feature | LeadPipe | PipePipe 5.7.1 |
| --- | --- | --- |
| [Video and Music queues](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#video-and-music-queues) | Keep your place, playback speed, shuffle and repeat separately. Browse and edit one queue while the other plays. | One active queue. |
| [Music search](https://github.com/darvilp/LeadPipe/wiki/Music-Mode) | Play YouTube Music songs in the background and get song suggestions in the Music queue. | YouTube Music search filters and background playback are available separately. |
| [Music playlists](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#pin-playlists-for-music-and-android-auto) | Tap the TV or note on a saved playlist to switch modes. [Reorder playlists](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#reorder-bookmarked-playlists) in **All**, **Music & Auto** or **Video**. | Browse saved playlists without a Music filter. |
| [All Music](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#how-the-queue-fills) | Combine pinned playlists and play them in order or on shuffle. Enqueue and Enqueue next also load tracks in batches and skip repeats across pins. | Play playlists individually. |
| [Android Auto](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#music-shortcuts-and-search) | Resume the saved track from the playback screen, [prioritize Shuffle](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#shuffle-on-the-compact-card), start pinned playlists or search YouTube Music. | Browse playlists and history. Search uses the service’s default filter. |
| [Audio focus in Android Auto](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#audio-focus-and-media-buttons) | Request media focus in the car while leaving phone audio focus off. | General audio focus applies to both phone and car. |
| [Artist albums](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#play-an-artists-albums) | Open the selected artist’s channel. Play or enqueue the albums in order or shuffle whole albums. Topic channels can show a Featured tab. | Search for artists and open albums individually. |
| [My Artists](https://github.com/darvilp/LeadPipe/wiki/My-Artists) | Follow artists separately from channel subscriptions. Play groups or start Artist radio on the phone or in Android Auto. | Use channel subscriptions and playlists. |
| [Stable volume](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#stable-volume) | Choose separate defaults for Music and Video. Both start off. | One YouTube playback preference. |
| [Export for PipePipe](https://github.com/darvilp/LeadPipe/wiki/Backup-and-Restore#move-from-leadpipe-to-pipepipe) | Make a transfer ZIP with playlists, subscriptions and history for PipePipe 5.7.1. | Restore the transfer ZIP using **Import database**. |
| [Import settings](https://github.com/darvilp/LeadPipe/wiki/Backup-and-Restore#copy-settings-only) | Read a settings JSON file or take just the settings from a full ZIP. | Import a standalone settings JSON file, or restore settings with the database. |
| [Subscription sync](https://github.com/darvilp/LeadPipe/wiki/Subscription-Sync) | Exchange supported channel lists manually over a local network or through a shared folder. Off by default. | Import or export subscriptions. |
| [Return to a home tab](https://github.com/darvilp/LeadPipe/wiki/Getting-Started#return-to-your-last-tab) | Hold the toolbar back arrow to go back to your last main tab. | Tap Back to retrace your steps. |
| [Browsing while playing](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#playlist-and-video-controls) | Browse other videos while the active queue keeps playing. Play now and keep the queue, enqueue next, add to the end or replace the queue. | Opening or playing another video can replace the active queue. |
| [Video details](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#add-a-video-to-music) | Tap **Music** to add the video to Music, or hold to put it next. Hold **Background** or **Popup** to append using the usual destination. | Use the queue actions in item menus or the detail view. |
| [Quick Enqueue](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#choose-a-queue-in-search) | Tap to append or hold to put a selection next. Switch the destination in search and correct a single addition from the confirmation message. | Enqueue and Enqueue next are available in item menus. |
| [YouTube AI disclosures](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#keep-disclosed-ai-content-out-of-auto-enqueue) | See available disclosures in Description and search results. Optionally exclude labeled items from automatic suggestions in both queues. | No disclosure filter for auto-enqueue. |
| [SponsorBlock channel exceptions](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock#turn-off-skipping-for-one-channel) | Keep every segment on selected channels while retaining your usual skip settings elsewhere. | No per-channel toggle in the player. |
| [Add from Up Next](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#add-a-batch-of-suggestions) | Append a batch of related items. Hold to include suggestions based on other queued entries. Suggestions skip entries already in the queue. | Auto-enqueue extends the queue during playback. |
| Switch playback modes | Move the active session between main, background and popup playback while keeping the queue, position and play/pause state. | Mode switching is available from some player controls, such as background to main or popup. |
| [Now playing](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#now-playing) | Tap the bar above another video’s tabs, the mini-player title or thumbnail, or **Now playing** in the drawer to return to the current track. In fullscreen or Play queue, tap the title bar. | Expand the mini-player or open Details from a queue row. |
| Queue playtime | Tap to switch between elapsed and remaining media time. Partially loaded queues show a subtotal, and a plus sign marks a lower bound when a duration is unknown. | The play queue shows individual entries and their durations. |
| Remaining playback time | Tap the timer to see remaining time. The player and fully loaded queue can estimate your finish time using playback speed. | The player shows the current position and total duration. |
| Restore a queue | Tap **×** to stop. Open **Play queue** from the drawer, choose the saved tab and tap **Resume Music** or **Resume Video**. Hold **×** and confirm to clear the active queue. | The active queue is kept for the player session. |
| Undo a queue removal | Tap **Undo** after swiping away an entry or choosing **Remove** to put it back beside its previous neighbors. | Swipe or use the item menu to remove an entry. |
| Remove before current | Use the Play queue menu to remove every entry before the current one after confirming the count. | Swipe or use the item menu to remove individual entries. |
| Move to play next | Long-press an existing queue entry and choose **Move to play next**. | Drag a queued entry to change its position. |
| [Buffer ahead](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#buffer-ahead) | LeadPipe can preload the next track once the current one is fully buffered. A bar on the next thumbnail estimates how much has loaded. | Uses its regular playback buffer. |
| [Live streams in What’s New](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#where-live-streams-appear) | Sort ongoing streams by start time, using the first sighting if needed. | Live streams can stay above newer uploads. |
| [Selective refresh](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#choose-which-channels-refresh) | Pause individual channels across feeds on this device. Use a group or search to edit several channels together. | Refresh all subscriptions or refresh a group. |
| [Channel notifications](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#choose-which-channels-send-notifications) | Edit bells and refresh choices together in **Manage**. Bulk bell changes skip paused channels. | Select channels in notification settings. |
| [Sort subscriptions](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#sort-subscriptions) | Sort the main list and group channel lists by name, subscriber count or when you added the channel. | Channels are listed alphabetically. |
| [Subscription-group content](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups) | Choose videos, Shorts and live streams for each group, with per-channel overrides. | Subscription groups organize channels. |
| [SponsorBlock editing](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock#edit-a-segment) | Edit exact segment times and keep unfinished drafts tied to their video while browsing. | Enter exact segment times in the editor for the current video. |
| [Hook/Greetings](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock#mark-or-skip-hooks-and-greetings) | Mark, skip or submit YouTube greetings and opening hooks. Detection starts off. | No separate Hook/Greetings category. |
| [SponsorBlock servers](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock#choose-a-server) | Set separate HTTPS server URLs for YouTube and BiliBili in SponsorBlock settings. Clearing the YouTube field restores its default. BiliBili requires an explicit server. | YouTube uses its default server. BiliBili support was removed. |
| Check for updates | Check from **About** or **Settings → Updates**. | Check from **Settings → Updates**. |
| Error reports | [Copy an error report](https://github.com/darvilp/LeadPipe/wiki/Getting-Started#find-help-or-report-a-problem) with your device, app version and screen orientation, or open the LeadPipe bug form. | Reports include app and Android versions, request details and the stack trace. |

## Fixes

| Fix | What changed | Also in PipePipe? |
| --- | --- | --- |
| [Unavailable download folders](https://github.com/darvilp/LeadPipe/wiki/Getting-Started#download-a-video-or-song) | Downloads can open when an individual saved file or folder is unavailable. | LeadPipe only. |
| Blocklist search | You can add entries while searching. New entries appear when they match the search. | LeadPipe only. |
| Feed errors in fullscreen | Rotating the phone no longer repeats a feed error over the video. | LeadPipe only. |
| [Backup compatibility](https://github.com/darvilp/LeadPipe/wiki/Backup-and-Restore#replace-your-library) | Checks a copy before replacing your library. Keeps bookmarked playlists in order and catches subscription files selected in **Import settings**. | LeadPipe only. |
| Fullscreen lag | Keep hidden comment tabs from loading extra pages when adjusting volume, brightness or orientation. | Includes the [PipePipe 5.7.1 fullscreen fix](https://github.com/InfinityLoop1308/PipePipeClient/commit/3bcf7302033bcce1be45be9d9cc9569f3e1d5ba0). |
| [YouTube feed updates](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#choose-how-to-fetch-updates) | Fetch full channel pages by default. Keep an existing choice to use RSS. | [PipePipe 5.7.1](https://github.com/InfinityLoop1308/PipePipeClient/commit/d36318c1194f09342ee7ac3c23cabe6a2cc51a0f) also defaults to full pages and resets its previous RSS override. |
| [Android Auto disconnect](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#connect-and-play) | Stops the active car session and saves the queue position when projection disconnects, so audio stays off the phone speaker. | LeadPipe only. |
| [Audio focus](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#audio-focus-and-media-buttons) | Android 8 and later manage ducking. Fallback Play and Pause commands reach the active session with **Require audio focus** off. | PipePipe also uses Android-managed ducking. |
| [Play now and keep queue](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#playlist-and-video-controls) | The new video replaces its thumbnail when playback starts, including from a shared link. | LeadPipe only. |
| Landscape fullscreen | Hides the empty Related panel when the tab is disabled or unavailable. | LeadPipe only. |
| [Playback while browsing](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#keep-listening-when-you-press-home) | Both queues can keep the current video buffered when you press Home or browse another video’s details. Keeping a combined audio and video file open can use extra data and battery. | Builds on [PipePipe’s background quality fix](https://github.com/InfinityLoop1308/PipePipeClient/commit/2fdb6a9f6cdb403dd41610e10177f11a15f56af4). |
| Android Auto playback | Requests media focus before starting or resuming audio when enabled. Follows a selected track after a reorder, reports removed items and refreshes Now Playing when artwork arrives. | LeadPipe only. |
| [Playlist reordering](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#reorder-a-saved-playlist) | Drag beside Quick Enqueue in list view or below it in grid view. In list view the handle spans the row height. | LeadPipe only. |
| Play queue in landscape | You can open the queue in landscape or rotate the phone with the queue open without a crash. Elapsed and total playtime appear above the list. | LeadPipe only. |
| Next tab after Android restores a screen | Reopens the tab even if the cached recommendations are missing. | LeadPipe only. |
| Channel search | Reads more YouTube layouts and checks recent upload titles when a search returns nothing and a public uploads list is available. | LeadPipe only. |
| Interrupted downloads | Retries interrupted transfers, preserves completed tracks on restart and retains file sizes over 2 GB in older histories. | LeadPipe only. |
| Comment replies after rotation | Restores one parent comment and one reply list. Back returns to the original comments. | LeadPipe only. |
| Browse the feed during refresh | Scroll and open saved items while the feed refreshes. Cached items also remain available when you open the feed mid-refresh or when a refresh fails. | [PipePipe 5.7.0](https://github.com/InfinityLoop1308/PipePipeClient/commit/7cdb1ff77b96b98e3e4bd141a46cc1b7ba91648a) also keeps the feed visible during refresh. |
| Comment sorting | Restores the available YouTube and BiliBili comment orders in a compact dropdown. | Upstream restored sorting in [5.7.0](https://github.com/InfinityLoop1308/PipePipeClient/commit/497efcf48b60e42f40a0bd0796add0e52a511c30). |
| Mini-player track details | The title and thumbnail follow skips. Tapping either opens the current track’s details, even in Background mode. | LeadPipe only. |
| YouTube labels | Corrects generated Zulu labels for Mixes, albums, Topic channels and saved Favorites. Custom playlist names stay unchanged. | LeadPipe only. |
| Playback after a network failure | Press Play to retry the current item after automatic recovery stops. Phone and Android Auto controls use the same recovery path. | LeadPipe only. |
| Older plugins | Restores APIs used by existing 1.x plugins and preserves service IDs when upgrading. | LeadPipe only. |
| Plugin withdrawals | Prevents one plugin repository from withdrawing a version installed from a different repository. | LeadPipe only. |
| Experimental UI thumbnails | Fixes search and list thumbnails that stayed blank until you scrolled. | PipePipe removed this layout in 5.7.0. |
| Crash when pressing Home during playback | Keeps video details from crashing when you leave the app during playback. | Fixed in PipePipe too. |
| Queue and playlist dragging | Keeps the list steady and prevents extra reorders when dragging near the edges. | Also included in PipePipe since 5.6.0. |
| Long comments with links | Tap the text to collapse a long comment, including replies. Links remain tappable. | LeadPipe only. |
| Rapid swipe and Undo | Fixes a crash in the queue list during rapid removals and Undo. | LeadPipe only. |
| DNS failures while loading a video | Retries temporary DNS failures when loading video details. The queue can keep the upcoming video pending through a short outage and resume when its stream becomes available. | [PipePipe 5.7.0](https://github.com/InfinityLoop1308/PipePipeClient/commit/1b1dafec286f98a6f97130e8137de55ee7721c15) also retries failed DNS lookups for asynchronous requests. |
| Shorts in search | Shows the channel and view count when available. | LeadPipe only. |

## Related playback fixes in PipePipe

LeadPipe includes PipePipe 5.7’s fixes for [audio replay when switching players](https://github.com/InfinityLoop1308/PipePipeClient/commit/1f3084d017ad5ce2dc5969831976329d095795a2) and [video quality after a track advances in the background](https://github.com/InfinityLoop1308/PipePipeClient/commit/2fdb6a9f6cdb403dd41610e10177f11a15f56af4). It also keeps combined audio and video files open while browsing in either queue. See [background playback and data use](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#keep-listening-when-you-press-home).

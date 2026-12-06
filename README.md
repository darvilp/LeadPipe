# LeadPipe

LeadPipe is an independently maintained Android streaming app based on PipePipe. It adds playback queue controls, subscription feed filters, and other features described below.

- [Download LeadPipe](https://github.com/darvilp/LeadPipe/releases/latest) for the latest APKs, release notes, and exact source manifests. Installed copies can check for updates from **About** or **Settings → Updates**.
- [Read the LeadPipe wiki](https://github.com/darvilp/LeadPipe/wiki), including the [Subscription Groups walkthrough](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups) with screenshots.
- [Report a LeadPipe issue](https://github.com/darvilp/LeadPipe/issues) on the fork's issue tracker.

LeadPipe uses four-part versions. In `5.6.2.46`, `5.6.2` is the PipePipe base and `46` is the LeadPipe release number. The counter keeps increasing across PipePipe updates. See the [versioning policy](https://github.com/darvilp/LeadPipe/blob/unofficial/all-features/release/README.md#versioning).

## LeadPipe and PipePipe

The [wiki comparison](https://github.com/darvilp/LeadPipe/wiki/LeadPipe-vs-PipePipe) also lists these features and fixes from the published release line.

### Features

| Feature | LeadPipe | PipePipe 5.6.2 |
| --- | --- | --- |
| Browsing while playing | Browse other videos while the active queue keeps playing. Choose whether to play now and keep the queue, add to the end, or replace it. | Opening or playing another video can replace the active queue. |
| Add to queue from playback buttons | Long-press Background or Popup on video details, or a playback button in a list header, to append and keep the active player mode. | Use the queue actions in item menus or the detail view. |
| Quick Enqueue | Tap the enqueue button on a video row to add it to the end. Hold it to play the video next. With an empty queue, playback starts in the mini-player on the current screen. | Enqueue and Enqueue next are available in item menus. |
| Switch playback modes | Move the active session between main, background and popup playback while keeping the queue, position and play/pause state. | Mode switching is available from some player controls, such as background to main or popup. |
| Open details from the title bar | Tap the title bar in fullscreen or on the Play Queue screen to open the current video's details while keeping the queue and playback position. | Expand the mini-player or open Details from a queue row. |
| Queue playtime | See elapsed and total media time in the full queue and in the player's queue panel. Queues with more pages show a subtotal for the loaded entries. A plus sign marks a lower bound when a duration is unknown. | The play queue shows individual entries and their durations. |
| Remaining queue time | Tap the playtime summary in either queue view to switch between elapsed and remaining media time. | The play queue shows individual entries and their durations. |
| Remaining playback time | Tap the timer on the right of the player to switch between total duration and remaining media time for the current video. | The player shows the current position and total duration. |
| Restore the play queue | Reopen LeadPipe to restore the active queue paused at the saved position. Use **Clear queue** in the Play Queue menu to discard it. | The active queue is kept for the player session. |
| Undo a queue removal | Tap **Undo** after swiping away an entry or choosing **Remove** to put it back beside its previous neighbors. | Swipe or use the item menu to remove an entry. |
| Remove before current | Use the Play Queue menu to remove every entry before the current one after confirming the count. | Swipe or use the item menu to remove individual entries. |
| Move to play next | Long-press an existing queue entry and choose **Move to play next**. | Drag a queued entry to change its position. |
| Subscription-group content | Choose videos, Shorts and live streams for each group, with per-channel overrides. | Subscription groups organize channels. |
| Feed refresh | Keep browsing the existing feed while newer items load. | The feed list is hidden while refresh is in progress. |
| SponsorBlock editing | Edit exact segment times and keep unfinished drafts tied to their video while browsing. | Enter exact segment times in the editor for the current video. |
| SponsorBlock servers | Set separate HTTPS server URLs for YouTube and BiliBili in SponsorBlock settings. Leave either field blank to use its default server. | Each service uses its default SponsorBlock server. |
| Comment sorting | Use the dropdown above YouTube and BiliBili comments to switch between the available orders. | The app's sort controls were removed in PipePipe 5.6.2. |
| Plugin withdrawals | Only the repository that supplied a plugin can withdraw its installed version. | The official and community repositories can also withdraw versions installed from other sources. |
| Check for updates | Check from **About** or **Settings → Updates**. | Check from **Settings → Updates**. |
| Error reports | Copy a formatted report with the device make and model, build details and report orientation, or open the LeadPipe bug form to add reproduction steps. | Reports include app and Android versions, request details and the stack trace. |

### Fixes

| Fix | What changed | Upstream status |
| --- | --- | --- |
| Experimental UI thumbnails | Fixes thumbnails that could stay blank in search and other lists until you scrolled away and back. | LeadPipe fix. Upstream PR [#136](https://github.com/InfinityLoop1308/PipePipeClient/pull/136) closed without merging. |
| SponsorBlock crash | Fixes a crash that could occur when pressing Android Home during playback. | LeadPipe fix. Upstream PR [#131](https://github.com/InfinityLoop1308/PipePipeClient/pull/131) closed without merging. |
| Queue and playlist dragging | Keeps the list steady and prevents extra reorders when dragging near the edges. | **Merged upstream** in PipePipe 5.6.0 [#118](https://github.com/InfinityLoop1308/PipePipeClient/pull/118) |
| Long comments with links | Tap the text to collapse a long comment, including replies. Links remain tappable. | LeadPipe fix |
| Play Queue in landscape | Fixes a crash opening the full queue in landscape and shows elapsed and total playtime above the list. | LeadPipe fix |
| Rapid swipe and Undo | Fixes a crash in the queue list during rapid removals and Undo. | LeadPipe fix |
| DNS failures while loading a video | Retries temporary DNS failures when loading video details. The queue can keep the upcoming video pending through a short outage and resume when its stream becomes available. | LeadPipe fix |
| YouTube Shorts uploaders | Shows the channel name when available and looks up missing bylines on visible Shorts search results. | LeadPipe fix |
| YouTube Mix labels | Normalizes generated Zulu Mix labels in search, related items, and opened Mixes. | LeadPipe fix |

## Build and release

The [release branch](https://github.com/darvilp/LeadPipe/tree/unofficial/all-features) holds the maintained LeadPipe client. Use the source manifest attached to a release to check out its exact client and extractor revisions. From the release checkout, run `python3 tools/release.py --check` to verify signing, toolchain and source pins, then `python3 tools/release.py` to build a signed candidate. See the [release runbook](https://github.com/darvilp/LeadPipe/blob/unofficial/all-features/release/README.md) for details.

## Upstream projects and license

LeadPipe syncs changes from [PipePipe](https://github.com/InfinityLoop1308/PipePipe) and contributes fixes upstream. PipePipe builds on [NewPipe](https://github.com/TeamNewPipe/NewPipe). See the [GNU General Public License](LICENSE).

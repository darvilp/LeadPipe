LeadPipe is an Android streaming app based on PipePipe and NewPipe. It adds separate Video and Music queues, playback controls and filters for subscription feeds.

[Download LeadPipe](https://github.com/darvilp/LeadPipe/releases/latest) · [Compare LeadPipe and PipePipe](https://github.com/darvilp/LeadPipe/wiki/LeadPipe-vs-PipePipe) · [Report an issue](https://github.com/darvilp/LeadPipe/issues)

## Which build do I have?

Check **About** for your four-part version. The public release is [LeadPipe 5.6.2.67](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.6.2.67). The in-app updater follows public releases.

## What would you like to do?

| Task | Guide |
| --- | --- |
| Return to the current video or pause while browsing another one | [Now playing](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#now-playing) |
| Find a song, play an artist’s albums or combine playlists with All Music | [Music Mode](https://github.com/darvilp/LeadPipe/wiki/Music-Mode) |
| Set up the car, choose a playlist or troubleshoot competing audio | [Android Auto](https://github.com/darvilp/LeadPipe/wiki/Android-Auto) |
| Fix silent playback when the car’s timer keeps moving | [Android Auto audio settings](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#if-the-timer-moves-but-you-hear-nothing) |
| Keep a video for later while listening in the car | [Video and Music queues](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#video-and-music-queues) |
| Add tracks without interrupting playback, restore a queue or read the buffer bar | [Play Queue and Playback](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback) |
| Sort subscriptions or choose which channels show Shorts and live streams | [Subscription Groups](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups) |
| Mark or skip a greeting, edit timestamps or choose a server | [SponsorBlock](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock) |

For installation help, see [choosing an APK](https://github.com/darvilp/LeadPipe#install-or-update).

## Test builds

**Before installing a test build**, open **Settings → Backup → Export database** and keep a copy of the export. These builds update the same app. Opening a build with a newer database version upgrades your data, even if you leave experimental features off. Older builds cannot open the upgraded database.

The latest [successful CI build, 5.6.2.71](https://github.com/darvilp/LeadPipe/actions/runs/50394881892), includes the changes in all four rows. The public release remains **5.6.2.67**.

| First test build | What changed | Room database version |
| --- | --- | --- |
| 5.6.2.68 | [Follow artists, create groups and choose a play order](https://github.com/darvilp/LeadPipe/wiki/My-Artists). Start [Artist radio in Android Auto](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#artist-radio). | 904 |
| 5.6.2.69 | Fixes a startup error when switching between Video and Music while the previous player is closing. | 904 |
| 5.6.2.70 | [Feed alerts and retry](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#feed-alerts-and-retry) reduce repeated notifications and let you retry a feed after a DNS failure. | 905 |
| 5.6.2.71 | [Experimental subscription sync](https://github.com/darvilp/LeadPipe/wiki/Subscription-Sync) lets you exchange channel lists manually over a local network or a shared folder. | 906 |

## In development

The following changes came after 5.6.2.71 and haven’t shipped in a release or test build yet.

- YouTube Music search results use sharper artwork and show play counts when available. Android Auto receives the counts too, though the car decides which details to display.
- [Choose Video or Music for an open playlist and enqueue next from video details](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#playlist-and-video-controls-in-development).
